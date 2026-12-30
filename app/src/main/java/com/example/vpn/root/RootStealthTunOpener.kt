package com.example.vpn.root

import android.content.Context
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import com.example.core.logging.AppLogStore
import com.example.domain.root.SafeRootRulePlanner
import com.sun.jna.LastErrorException
import com.sun.jna.Library
import com.sun.jna.Native
import com.topjohnwu.superuser.Shell
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * True Stealth Root TUN opener:
 * 1. Primary path (Android 14/15/16 Magisk/KernelSU compatible):
 *    Spawns [RootTunFdHelper] under `su` (`/system/bin/app_process`) with UID 0 + `CAP_NET_ADMIN`
 *    to open `/dev/tun` + `ioctl(TUNSETIFF, "fptn0")` directly in the kernel (no `ip tuntap` needed)
 *    and receives the live `fptn0` FileDescriptor via `SCM_RIGHTS` over an abstract `LocalServerSocket`.
 * 2. Fallback path:
 *    Live SELinux policy + `ip tuntap add` + direct JNA `open("/dev/tun")`.
 *
 * Because `VpnService.Builder.establish()` is NEVER called:
 * - Android shows NO VPN key icon in the status bar.
 * - `ConnectivityManager` registers NO `TRANSPORT_VPN` network (invisible to VPN-detecting apps).
 */
object RootStealthTunOpener {

    private const val O_RDWR = 2
    private const val IFF_TUN: Short = 0x0001
    private const val IFF_NO_PI: Short = 0x1000
    private const val TUNSETIFF: Long = 0x400454caL

    private interface LibC : Library {
        @Throws(LastErrorException::class)
        fun open(path: String, flags: Int): Int

        @Throws(LastErrorException::class)
        fun ioctl(fd: Int, request: Long, arg: ByteArray): Int

        fun close(fd: Int): Int
    }

    private val libc: LibC? by lazy {
        runCatching { Native.load("c", LibC::class.java) }
            .onFailure { ex ->
                AppLogStore.error("RootTun", "Не удалось загрузить JNA libc: ${ex.message}")
            }
            .getOrNull()
    }

    @Volatile
    private var lastPatchedSelinuxKey: String? = null

    @Volatile
    private var cachedTunDevicePath: String? = null

    @Volatile
    private var cachedSuSelinuxType: String? = null

    /**
     * Minimal live SELinux rules required for SCM_RIGHTS FD passing from the root helper.
     * Deliberately omits `tun_device chr_file open` so the app SELinux domain cannot open `/dev/tun` directly.
     */
    fun buildSelinuxPolicyRules(appSelinuxType: String, suSelinuxType: String): List<String> = listOf(
        "allow $appSelinuxType $suSelinuxType fd use",
        "allow $suSelinuxType $appSelinuxType fd use",
        "allow $appSelinuxType $suSelinuxType unix_stream_socket { connectto read write getattr sendto recvfrom }",
        "allow $suSelinuxType $appSelinuxType unix_stream_socket { connectto read write getattr sendto recvfrom }",
        "allow $appSelinuxType $suSelinuxType tun_socket { read write getattr setattr attach_queue relabelfrom relabelto }",
        "allow $appSelinuxType $appSelinuxType tun_socket { create attach_queue read write getattr setattr }",
    )

    private fun buildFallbackTunDeviceSelinuxRules(appSelinuxType: String): List<String> = listOf(
        "allow $appSelinuxType tun_device chr_file { open read write ioctl getattr }",
    )

    fun openStealthTun(
        context: Context,
        appUid: Int,
        tunName: String = SafeRootRulePlanner.DEFAULT_TUN_NAME,
        clientIpv4: String = SafeRootRulePlanner.DEFAULT_CLIENT_IPV4,
        mtu: Int = 1500,
    ): Result<ParcelFileDescriptor> {
        val safeTunName = SafeRootRulePlanner.sanitizeTunName(tunName)
        val appSelinuxType = readSelfSelinuxType() ?: "untrusted_app"
        var tunDevicePath = cachedTunDevicePath
        var suSelinuxType = cachedSuSelinuxType
        if (tunDevicePath.isNullOrBlank() || suSelinuxType.isNullOrBlank()) {
            val probe = RootShellManager.execOnActiveRootShell(
                "if [ -c /dev/tun ]; then echo /dev/tun; elif [ -c /dev/net/tun ]; then echo /dev/net/tun; else echo MISSING; fi",
                "cat /proc/self/attr/current 2>/dev/null | cut -d: -f3 || echo magisk",
                "getenforce 2>/dev/null || echo unknown",
            ) ?: Shell.cmd(
                "if [ -c /dev/tun ]; then echo /dev/tun; elif [ -c /dev/net/tun ]; then echo /dev/net/tun; else echo MISSING; fi",
                "cat /proc/self/attr/current 2>/dev/null | cut -d: -f3 || echo magisk",
                "getenforce 2>/dev/null || echo unknown",
            ).exec()
            tunDevicePath = probe.out.getOrNull(0)?.trim().orEmpty()
            val enforceMode = probe.out.getOrNull(2)?.trim().orEmpty().ifBlank { "unknown" }
            if (tunDevicePath.isBlank() || tunDevicePath == "MISSING") {
                AppLogStore.error("RootTun", "Kernel TUN device missing! probeCode=${probe.code} | out=${probe.out} | err=${probe.err}")
                return Result.failure(IllegalStateException("Ядро устройства не содержит /dev/tun или /dev/net/tun."))
            }
            suSelinuxType = probe.out.getOrNull(1)?.trim()
                ?.takeIf { it.matches(Regex("[a-zA-Z0-9_]+")) }
                ?: "magisk"
            cachedTunDevicePath = tunDevicePath
            cachedSuSelinuxType = suSelinuxType
            AppLogStore.debug("RootTun", "Probe: dev=$tunDevicePath | appSE=$appSelinuxType | suSE=$suSelinuxType | selinux=$enforceMode | 64bit=${Process.is64Bit()}")
        }

        AppLogStore.info(
            "RootTun",
            "Подготовка Root TUN ($safeTunName, ip=$clientIpv4, mtu=$mtu, uid=$appUid, appSE=$appSelinuxType, suSE=$suSelinuxType, dev=$tunDevicePath)…",
        )

        // Apply minimal live SELinux policy for SCM_RIGHTS ONCE per process
        val selinuxKey = "$appSelinuxType|$suSelinuxType"
        if (lastPatchedSelinuxKey != selinuxKey) {
            val seRules = buildSelinuxPolicyRules(appSelinuxType, suSelinuxType)
            if (applyLiveSelinuxPolicy(seRules)) {
                lastPatchedSelinuxKey = selinuxKey
            }
        }

        // Primary path: Root app_process helper + SCM_RIGHTS FD passing (works on Android 14/15/16!)
        val scmResult = openViaRootScmRightsHelper(
            context = context,
            tunName = safeTunName,
            clientIpv4 = clientIpv4,
            mtu = mtu,
        )
        if (scmResult.isSuccess) {
            return scmResult
        }

        val scmErr = scmResult.exceptionOrNull()?.message ?: "unknown"
        AppLogStore.warn("RootTun", "SCM_RIGHTS helper не сработал ($scmErr) - пробуем прямой fallback…")

        // Fallback path: direct open("/dev/tun") + ioctl(TUNSETIFF)
        return openDirectFallback(
            appUid = appUid,
            tunDevicePath = tunDevicePath,
            tunName = safeTunName,
            clientIpv4 = clientIpv4,
            mtu = mtu,
            primaryError = scmErr,
        )
    }

    private fun openViaRootScmRightsHelper(
        context: Context,
        tunName: String,
        clientIpv4: String,
        mtu: Int,
    ): Result<ParcelFileDescriptor> {
        val apkPath = context.applicationInfo.sourceDir
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        if (apkPath.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Не найден путь к APK (sourceDir пуст)"))
        }

        val socketName = "fptn_stealth_tun_${Process.myPid()}_${UUID.randomUUID().toString().take(8)}"
        val receivedPfd = AtomicReference<ParcelFileDescriptor?>(null)
        val serverErr = AtomicReference<String?>(null)
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val doneLatch = CountDownLatch(1)

        val serverSocket = try {
            LocalServerSocket(socketName)
        } catch (ex: Throwable) {
            return Result.failure(IllegalStateException("LocalServerSocket($socketName) failed: ${ex.message}", ex))
        }

        val acceptThread = Thread({
            var client: LocalSocket? = null
            try {
                client = serverSocket.accept()
                client.soTimeout = 5000
                // Strictly verify SO_PEERCRED UID == 0 so no non-root local process can inject arbitrary FDs.
                val peerUid = runCatching { client.peerCredentials?.uid }.getOrDefault(-1)
                if (peerUid != 0) {
                    serverErr.set("Отклонён неавторизованный peer UID=$peerUid на сокете Root TUN")
                    return@Thread
                }
                val marker = client.inputStream.read()
                val fds = client.ancillaryFileDescriptors
                if (marker == 0x4F && !fds.isNullOrEmpty()) {
                    try {
                        val dupPfd = ParcelFileDescriptor.dup(fds[0])
                        if (timedOut.get() || !receivedPfd.compareAndSet(null, dupPfd)) {
                            runCatching { dupPfd.close() }
                        }
                    } finally {
                        // CRITICAL: close all raw SCM_RIGHTS FDs received on the LocalSocket right away!
                        // Otherwise fds[0] stays open forever in our process and locks kernel `fptn0` (EBUSY=16)
                        // on every subsequent reconnect even after TunPacketLoop closes dupPfd.
                        for (fd in fds) {
                            runCatching { Os.close(fd) }
                        }
                    }
                    // Send ACK byte so root helper exits cleanly
                    runCatching {
                        client.outputStream.write(byteArrayOf(0x41))
                        client.outputStream.flush()
                    }
                } else if (marker == 0x45) {
                    fds?.forEach { fd -> runCatching { Os.close(fd) } }
                    val errBuf = ByteArray(512)
                    val readLen = runCatching { client.inputStream.read(errBuf) }.getOrDefault(0)
                    val helperMsg = if (readLen > 0) String(errBuf, 0, readLen, Charsets.UTF_8).trim() else "unknown error"
                    serverErr.set("RootTunFdHelper: $helperMsg")
                } else {
                    fds?.forEach { fd -> runCatching { Os.close(fd) } }
                    serverErr.set("Root helper вернул пустой FD (marker=$marker, fds=${fds?.size ?: 0})")
                }
            } catch (ex: Throwable) {
                serverErr.set("${ex.javaClass.simpleName}: ${ex.message}")
            } finally {
                runCatching { client?.close() }
                runCatching { serverSocket.close() }
                doneLatch.countDown()
            }
        }, "FptnStealthFdAccept").apply {
            isDaemon = true
            start()
        }

        val appProcessBin = when {
            Process.is64Bit() && File("/system/bin/app_process64").exists() -> "/system/bin/app_process64"
            !Process.is64Bit() && File("/system/bin/app_process32").exists() -> "/system/bin/app_process32"
            File("/system/bin/app_process64").exists() -> "/system/bin/app_process64"
            else -> "/system/bin/app_process"
        }
        val jnaSoExists = !nativeLibDir.isNullOrBlank() && File(nativeLibDir, "libjnidispatch.so").exists()
        AppLogStore.debug(
            "RootTun",
            "SCM_RIGHTS launch: bin=$appProcessBin | 64bit=${Process.is64Bit()} | apkExists=${File(apkPath).exists()} | nativeLibDir=${nativeLibDir ?: "null"} | libjnidispatch=$jnaSoExists | socket=$socketName",
        )
        val escapedApk = apkPath.replace("'", "'\\''")
        val escapedLib = nativeLibDir.orEmpty().replace("'", "'\\''")
        val helperLogFile = File(context.cacheDir, "fptn_root_tun_helper.log")
        runCatching { helperLogFile.delete() }
        val escapedLogPath = helperLogFile.absolutePath.replace("'", "'\\''")
        val helperCmd = buildString {
            append("CLASSPATH='$escapedApk' ")
            if (escapedLib.isNotBlank()) {
                append("LD_LIBRARY_PATH='$escapedLib' ")
            }
            append("$appProcessBin ")
            if (escapedLib.isNotBlank()) {
                append("-Djna.boot.library.path='$escapedLib' -Djna.nosys=false ")
            }
            append("/system/bin ")
            append("${RootTunFdHelper::class.java.name} ")
            append("'$socketName' '$tunName' '$clientIpv4' '$mtu' '$escapedLib'")
        }

        val t0 = System.currentTimeMillis()
        // Launch detached in background so libsu's single persistent root shell returns in <5ms
        // while still capturing real stderr into a temp file for exact failure diagnostics!
        val spawnRes = RootShellManager.execOnActiveRootShell("($helperCmd) </dev/null >'$escapedLogPath' 2>&1 &")
            ?: Shell.cmd("($helperCmd) </dev/null >'$escapedLogPath' 2>&1 &").exec()

        val received = doneLatch.await(7, TimeUnit.SECONDS)
        val elapsedMs = System.currentTimeMillis() - t0
        if (!received) {
            timedOut.set(true)
            runCatching { serverSocket.close() }
        }

        val pfd = receivedPfd.getAndSet(null)
        if (pfd != null && !timedOut.get()) {
            runCatching { helperLogFile.delete() }
            AppLogStore.info(
                "RootTun",
                "Интерфейс $tunName ($clientIpv4, mtu=$mtu) открыт через Root SCM_RIGHTS за ${elapsedMs}ms (fd=${pfd.fd})",
            )
            return Result.success(pfd)
        } else if (pfd != null) {
            runCatching { pfd.close() }
        }

        runCatching { acceptThread.join(300) }

        val capturedStderr = runCatching {
            if (helperLogFile.exists()) {
                helperLogFile.readText().trim().take(1500)
            } else {
                ""
            }
        }.getOrDefault("")
        runCatching { helperLogFile.delete() }

        val helperLog = buildString {
            append("elapsed=${elapsedMs}ms, timedOut=${!received}, spawnCode=${spawnRes.code}")
            val err = spawnRes.err.joinToString(" | ").trim()
            if (err.isNotBlank()) append(" | spawnErr=$err")
            val sErr = serverErr.get()
            if (!sErr.isNullOrBlank()) append(" | $sErr")
            if (capturedStderr.isNotBlank()) append(" | helperOut=$capturedStderr")
        }
        AppLogStore.warn("RootTun", "SCM_RIGHTS failed: $helperLog")
        return Result.failure(IllegalStateException(helperLog))
    }

    private fun openDirectFallback(
        appUid: Int,
        tunDevicePath: String,
        tunName: String,
        clientIpv4: String,
        mtu: Int,
        primaryError: String,
    ): Result<ParcelFileDescriptor> {
        val cLib = libc ?: return Result.failure(
            IllegalStateException("Сбой Root TUN: $primaryError (JNA libc недоступна)"),
        )

        // Only grant tun_device chr_file SELinux rule if SCM_RIGHTS failed and direct fallback is entered.
        readSelfSelinuxType()?.let { appSe ->
            applyLiveSelinuxPolicy(buildFallbackTunDeviceSelinuxRules(appSe))
        }

        // Strictly scoped temporary access for this appUid only (never world-writable 0666).
        val prepCmds = arrayOf(
            "ip link set dev $tunName down 2>/dev/null || true",
            "ip link del dev $tunName 2>/dev/null || true",
            "ip tuntap del dev $tunName mode tun 2>/dev/null || true",
            "ip tuntap add dev $tunName mode tun user $appUid 2>/dev/null || true",
            "chown $appUid $tunDevicePath 2>/dev/null && chmod 0660 $tunDevicePath 2>/dev/null || true",
        )
        RootShellManager.execOnActiveRootShell(*prepCmds) ?: Shell.cmd(*prepCmds).exec()

        var rawFd = -1
        try {
            rawFd = cLib.open(tunDevicePath, O_RDWR)
            if (rawFd < 0) {
                throw IllegalStateException("open($tunDevicePath) вернул $rawFd")
            }

            val ifr = ByteArray(40)
            val nameBytes = tunName.toByteArray(Charsets.US_ASCII)
            System.arraycopy(nameBytes, 0, ifr, 0, nameBytes.size.coerceAtMost(15))
            val flags = (IFF_TUN.toInt() or IFF_NO_PI.toInt()).toShort()
            ByteBuffer.wrap(ifr, 16, 2).order(ByteOrder.nativeOrder()).putShort(flags)

            val rc = cLib.ioctl(rawFd, TUNSETIFF, ifr)
            if (rc < 0) {
                throw IllegalStateException("ioctl(TUNSETIFF, $tunName) вернул $rc")
            }

            val upCmds = arrayOf(
                "ip addr replace $clientIpv4/32 dev $tunName",
                "ip link set dev $tunName mtu $mtu txqueuelen 1000 up 2>/dev/null || ip link set dev $tunName mtu $mtu up",
            )
            val upRes = RootShellManager.execOnActiveRootShell(*upCmds) ?: Shell.cmd(*upCmds).exec()
            if (!upRes.isSuccess) {
                val upErr = (upRes.err + upRes.out).joinToString(" | ").trim()
                throw IllegalStateException("ip addr/link up ($tunName): $upErr")
            }
            val pfd = ParcelFileDescriptor.adoptFd(rawFd)
            rawFd = -1
            AppLogStore.info(
                "RootTun",
                "Интерфейс $tunName ($clientIpv4, mtu=$mtu) открыт через прямой fallback (fd=${pfd.fd})",
            )
            return Result.success(pfd)
        } catch (ex: Throwable) {
            if (rawFd >= 0) {
                runCatching { cLib.close(rawFd) }
            }
            val rollbackCmds = arrayOf(
                "ip link set dev $tunName down 2>/dev/null || true",
                "ip tuntap del dev $tunName mode tun 2>/dev/null || true",
            )
            RootShellManager.execOnActiveRootShell(*rollbackCmds) ?: Shell.cmd(*rollbackCmds).exec()
            val errnoStr = (ex as? LastErrorException)?.let { " [errno=${it.errorCode}]" }.orEmpty()
            val detail = "${ex.javaClass.simpleName}$errnoStr: ${ex.message}"
            AppLogStore.error("RootTun", "Fallback open($tunDevicePath) не удался: $detail | Основная ошибка: $primaryError", ex)
            return Result.failure(
                IllegalStateException("Не удалось открыть Root TUN ($tunName): $primaryError | fallback: $detail", ex),
            )
        } finally {
            // Always restore strict root:vpn / 0660 ownership & permissions on /dev/tun
            val restoreCmds = arrayOf(
                "chown root:vpn $tunDevicePath 2>/dev/null || chown 0:1016 $tunDevicePath 2>/dev/null || chown 0:0 $tunDevicePath 2>/dev/null || true",
                "chmod 0660 $tunDevicePath 2>/dev/null || true",
            )
            runCatching {
                RootShellManager.execOnActiveRootShell(*restoreCmds) ?: Shell.cmd(*restoreCmds).exec()
            }
        }
    }

    private fun readSelfSelinuxType(): String? {
        return runCatching {
            val raw = File("/proc/self/attr/current").readText().trim().trimEnd('\u0000')
            val parts = raw.split(':')
            parts.getOrNull(2)?.takeIf { it.matches(Regex("[a-zA-Z0-9_]+")) }
        }.getOrNull()
    }

    private fun applyLiveSelinuxPolicy(rules: List<String>): Boolean {
        val script = buildString {
            appendLine("MPATH=\"\"")
            appendLine("if command -v magisk >/dev/null 2>&1; then")
            appendLine("  MPDIR=\$(magisk --path 2>/dev/null)")
            appendLine("  if [ -n \"\$MPDIR\" ] && [ -x \"\$MPDIR/magiskpolicy\" ]; then MPATH=\"\$MPDIR/magiskpolicy\"; fi")
            appendLine("fi")
            appendLine("if [ -z \"\$MPATH\" ]; then")
            appendLine("  for cand in /debug_ramdisk/magiskpolicy /sbin/magiskpolicy /data/adb/magisk/magiskpolicy /data/adb/ap/bin/magiskpolicy \$(command -v magiskpolicy 2>/dev/null) \$(command -v supolicy 2>/dev/null); do")
            appendLine("    if [ -n \"\$cand\" ] && [ -x \"\$cand\" ]; then MPATH=\"\$cand\"; break; fi")
            appendLine("  done")
            appendLine("fi")
            appendLine("if [ -n \"\$MPATH\" ]; then")
            appendLine("  echo \"POLICY_BIN=\$MPATH\"")
            for (r in rules) {
                appendLine("  \"\$MPATH\" --live \"$r\" 2>&1 || true")
            }
            appendLine("elif [ -x /data/adb/ksu/bin/ksud ]; then")
            appendLine("  echo \"POLICY_BIN=/data/adb/ksu/bin/ksud\"")
            for (r in rules) {
                appendLine("  /data/adb/ksu/bin/ksud sepolicy patch \"$r\" 2>&1 || true")
            }
            appendLine("elif [ -x /data/adb/ap/bin/apd ]; then")
            appendLine("  echo \"POLICY_BIN=/data/adb/ap/bin/apd\"")
            for (r in rules) {
                appendLine("  /data/adb/ap/bin/apd sepolicy patch \"$r\" 2>&1 || true")
            }
            appendLine("else")
            appendLine("  echo \"POLICY_BIN=NONE\"")
            appendLine("fi")
        }
        val res = RootShellManager.execOnActiveRootShell(script) ?: Shell.cmd(script).exec()
        val lines = (res.out + res.err).map { it.trim() }.filter { it.isNotEmpty() }
        val summary = lines.joinToString(" | ").take(1200)
        AppLogStore.debug("RootTun", "SELinux live-политика (exit=${res.code}, rules=${rules.size}): $summary")
        val hasNoBinary = lines.any { it.contains("POLICY_BIN=NONE") }
        return !hasNoBinary
    }
}
