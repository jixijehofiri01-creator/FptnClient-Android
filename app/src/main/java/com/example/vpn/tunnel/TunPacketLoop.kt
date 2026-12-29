package com.example.vpn.tunnel

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import com.example.core.logging.AppLogStore
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-throughput Layer-3 TUN packet loop driven by Os.poll() + Os.pipe() wakeup pipe:
 * - Batch inbound writes (`writeInboundBatch`) acquire the write lock and update `rxBytesTotal`
 *   ONCE per native WebSocket packet batch (matching official `FptnConnection.onMessageReceived`).
 * - Dedicated `writeLock` prevents contention with shutdown/resource teardown.
 * - Direct `FileInputStream.read` with batched TX counter flushes minimizes per-packet overhead.
 * - Detects fatal/revoked TUN write failures so the service can recover instead of blackholing silently.
 */
class TunPacketLoop(
    private val tunInterface: ParcelFileDescriptor,
    private val onOutboundPacket: (ByteArray, Int) -> Unit,
    private val onStopped: () -> Unit,
    private val onTunWriteFailure: ((Exception) -> Unit)? = null,
) {
    private val running = AtomicBoolean(false)
    private val resourcesClosed = AtomicBoolean(false)
    private val rxBytesTotal = AtomicLong(0L)
    private val txBytesTotal = AtomicLong(0L)
    private val consecutiveWriteErrors = AtomicInteger(0)

    private val writeLock = Any()
    private val closeLock = Any()

    @Volatile
    private var wakeupReadFd: FileDescriptor? = null
    @Volatile
    private var wakeupWriteFd: FileDescriptor? = null
    @Volatile
    private var tunInStream: FileInputStream? = null
    @Volatile
    private var tunOutStream: FileOutputStream? = null
    @Volatile
    private var workerTid: Int = -1
    @Volatile
    private var desiredNicePriority: Int = android.os.Process.THREAD_PRIORITY_DEFAULT
    @Volatile
    private var readerThread: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return

        try {
            val pipeFds = Os.pipe()
            wakeupReadFd = pipeFds[0]
            wakeupWriteFd = pipeFds[1]
            tunOutStream = FileOutputStream(tunInterface.fileDescriptor)
            consecutiveWriteErrors.set(0)

            readerThread = Thread({
                runPollLoop()
            }, "FptnTunPollLoop").apply {
                priority = Thread.NORM_PRIORITY
                isDaemon = true
                start()
            }
        } catch (ex: Exception) {
            running.set(false)
            closeResources()
            throw ex
        }
    }

    /**
     * Dynamically adjusts the TUN packet reader thread's Linux nice priority without interrupting I/O.
     * Used by [com.example.vpn.root.AdaptiveRootBoostController] to boost throughput when the
     * phone is idle and yield immediately when foreground games or thermal throttling appear.
     */
    fun updateWorkerThreadPriority(nicePriority: Int) {
        val clamped = nicePriority.coerceIn(
            android.os.Process.THREAD_PRIORITY_DISPLAY,
            android.os.Process.THREAD_PRIORITY_BACKGROUND,
        )
        desiredNicePriority = clamped
        val tid = workerTid
        if (tid > 0 && running.get()) {
            runCatching { android.os.Process.setThreadPriority(tid, clamped) }
        }
    }

    private fun runPollLoop() {
        workerTid = android.os.Process.myTid()
        runCatching { android.os.Process.setThreadPriority(desiredNicePriority) }
        val tunFd = tunInterface.fileDescriptor
        val wakeFd = wakeupReadFd ?: return
        val inputStream = FileInputStream(tunFd).also { tunInStream = it }
        val packetBuffer = ByteArray(MTU_BUFFER_BYTES)
        val rawFdNum = runCatching { tunInterface.fd }.getOrDefault(-1)
        AppLogStore.debug("TunLoop", "started fd=$rawFdNum | tid=$workerTid | nice=$desiredNicePriority | buf=${MTU_BUFFER_BYTES}B")

        val pollFds = arrayOf(
            StructPollfd().apply {
                fd = tunFd
                events = OsConstants.POLLIN.toShort()
            },
            StructPollfd().apply {
                fd = wakeFd
                events = OsConstants.POLLIN.toShort()
            },
        )

        var exitReason = "running=false"
        var localTxBytes = txBytesTotal.get()

        try {
            while (running.get()) {
                pollFds[0].revents = 0
                pollFds[1].revents = 0

                // Always block indefinitely (-1) when idle so the TUN thread produces 0 CPU wakeups/sec;
                // stop() writes to wakeupWriteFd which interrupts Os.poll immediately.
                val ready = Os.poll(pollFds, -1)
                if (!running.get()) {
                    exitReason = "stopped"
                    break
                }
                if (ready <= 0) continue

                // Wakeup pipe triggered -> exit loop immediately.
                if ((pollFds[1].revents.toInt() and OsConstants.POLLIN) != 0) {
                    exitReason = "wakeup_pipe"
                    break
                }

                val tunRevents = pollFds[0].revents.toInt()
                if ((tunRevents and (OsConstants.POLLERR or OsConstants.POLLHUP)) != 0) {
                    exitReason = "poll_err_hup(revents=0x${tunRevents.toString(16)})"
                    AppLogStore.warn("TunLoop", "TUN poll terminated: $exitReason | fd=$rawFdNum")
                    break
                }

                if ((tunRevents and OsConstants.POLLIN) != 0) {
                    val bytesRead = inputStream.read(packetBuffer)
                    if (bytesRead > 0) {
                        localTxBytes += bytesRead.toLong()
                        txBytesTotal.lazySet(localTxBytes)
                        onOutboundPacket(packetBuffer, bytesRead)
                    } else if (bytesRead < 0) {
                        exitReason = "read_eof($bytesRead)"
                        AppLogStore.warn("TunLoop", "TUN read returned EOF ($bytesRead) | fd=$rawFdNum")
                        break
                    }
                }
            }
        } catch (ex: Exception) {
            exitReason = "exception(${ex.javaClass.simpleName})"
            if (running.get()) {
                val errnoDetail = extractErrnoDetail(ex)
                AppLogStore.warn("TunLoop", "Цикл чтения TUN прерван (fd=$rawFdNum$errnoDetail)", ex)
            }
        } finally {
            AppLogStore.debug(
                "TunLoop",
                "exited reason=$exitReason | fd=$rawFdNum | totalRx=${rxBytesTotal.get()}B | totalTx=${txBytesTotal.get()}B | writeErrors=${consecutiveWriteErrors.get()}",
            )
            closeResources()
            onStopped()
        }
    }

    /**
     * Writes an entire native WebSocket packet batch to the TUN interface under a single lock
     * and updates `rxBytesTotal` once per batch - matching official `FptnConnection.onMessageReceived`.
     */
    fun writeInboundBatch(packets: Array<ByteArray>): Long {
        if (!running.get() || packets.isEmpty()) return 0L
        var writtenBytes = 0L
        try {
            synchronized(writeLock) {
                if (!running.get()) return 0L
                val out = tunOutStream ?: return 0L
                for (pkt in packets) {
                    if (pkt.isNotEmpty()) {
                        out.write(pkt)
                        writtenBytes += pkt.size.toLong()
                    }
                }
            }
            if (writtenBytes > 0L) {
                rxBytesTotal.addAndGet(writtenBytes)
                consecutiveWriteErrors.set(0)
            }
        } catch (ex: Exception) {
            if (running.get()) {
                val errCount = consecutiveWriteErrors.incrementAndGet()
                if (errCount == 1 || errCount % 10 == 0) {
                    val errnoDetail = extractErrnoDetail(ex)
                    AppLogStore.warn("TunLoop", "Ошибка пакетной записи в TUN (#$errCount, batch=${packets.size}$errnoDetail)", ex)
                }
                if (errCount == FATAL_WRITE_ERROR_THRESHOLD) {
                    onTunWriteFailure?.invoke(ex)
                }
            }
        }
        return writtenBytes
    }

    fun writeInboundPacket(packet: ByteArray) {
        if (!running.get() || packet.isEmpty()) return
        try {
            synchronized(writeLock) {
                if (!running.get()) return
                tunOutStream?.write(packet)
            }
            rxBytesTotal.addAndGet(packet.size.toLong())
            consecutiveWriteErrors.set(0)
        } catch (ex: Exception) {
            if (running.get()) {
                val errCount = consecutiveWriteErrors.incrementAndGet()
                if (errCount == 1 || errCount % 10 == 0) {
                    val errnoDetail = extractErrnoDetail(ex)
                    AppLogStore.warn("TunLoop", "Ошибка записи в TUN (#$errCount, size=${packet.size}B$errnoDetail)", ex)
                }
                if (errCount == FATAL_WRITE_ERROR_THRESHOLD) {
                    onTunWriteFailure?.invoke(ex)
                }
            }
        }
    }

    private fun extractErrnoDetail(ex: Throwable): String {
        var cur: Throwable? = ex
        while (cur != null) {
            if (cur is android.system.ErrnoException) {
                val name = runCatching { OsConstants.errnoName(cur.errno) }.getOrNull() ?: "errno=${cur.errno}"
                return ", errno=${cur.errno}($name)"
            }
            cur = cur.cause
        }
        return ""
    }

    fun snapshotCounters(): Pair<Long, Long> = rxBytesTotal.get() to txBytesTotal.get()

    fun stop() {
        val wasRunning = running.compareAndSet(true, false)
        if (wasRunning) {
            // Trigger immediate wakeup of Os.poll()
            runCatching {
                wakeupWriteFd?.let { fd ->
                    Os.write(fd, byteArrayOf(1), 0, 1)
                }
            }
        }
        val worker = readerThread
        if (worker == null) {
            closeResources()
            return
        }
        if (Thread.currentThread() !== worker) {
            runCatching { worker.join(WORKER_STOP_JOIN_TIMEOUT_MS) }
            if (worker.isAlive) {
                // Worker is still finishing an in-flight callback/read; interrupt and let its
                // finally block close the TUN FD safely instead of closing an active FD under it.
                worker.interrupt()
                runCatching { worker.join(500L) }
            }
            if (!worker.isAlive) {
                closeResources()
            }
        }
    }

    private fun closeResources() {
        synchronized(closeLock) {
            if (!resourcesClosed.compareAndSet(false, true)) return
            synchronized(writeLock) {
                runCatching { tunOutStream?.close() }
                tunOutStream = null
            }
            runCatching { tunInStream?.close() }
            tunInStream = null
            runCatching { tunInterface.close() }
            runCatching { wakeupReadFd?.let { Os.close(it) } }
            wakeupReadFd = null
            runCatching { wakeupWriteFd?.let { Os.close(it) } }
            wakeupWriteFd = null
        }
    }

    companion object {
        private const val MTU_BUFFER_BYTES = 32767
        private const val POLL_TIMEOUT_MS = 1000
        private const val TX_COUNTER_FLUSH_BATCH = 8
        private const val FATAL_WRITE_ERROR_THRESHOLD = 5
        private const val WORKER_STOP_JOIN_TIMEOUT_MS = 2_000L
    }
}
