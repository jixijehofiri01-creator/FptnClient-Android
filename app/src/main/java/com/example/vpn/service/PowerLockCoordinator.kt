package com.example.vpn.service

import android.content.Context
import android.os.PowerManager

/**
 * Abstraction over Android [PowerManager.WakeLock] so ownership rules can be unit-tested
 * deterministically without mocking Android framework internals.
 */
internal interface PowerWakeLockHandle {
    val isHeld: Boolean
    fun acquire(timeoutMs: Long)
    fun acquireIndefinite()
    fun release()
}

internal class AndroidWakeLockHandle(
    private val context: Context,
    private val tag: String,
) : PowerWakeLockHandle {
    private var wakeLock: PowerManager.WakeLock? = null

    override val isHeld: Boolean
        get() = wakeLock?.isHeld == true

    private fun ensureWakeLock(): PowerManager.WakeLock? {
        if (wakeLock == null) {
            val pm = context.getSystemService(PowerManager::class.java) ?: return null
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply {
                setReferenceCounted(false)
            }
        }
        return wakeLock
    }

    override fun acquire(timeoutMs: Long) {
        ensureWakeLock()?.acquire(timeoutMs)
    }

    @android.annotation.SuppressLint("WakelockTimeout")
    override fun acquireIndefinite() {
        val wl = ensureWakeLock() ?: return
        if (!wl.isHeld) {
            wl.acquire()
        }
    }

    override fun release() {
        val wl = wakeLock
        if (wl != null && wl.isHeld) {
            wl.release()
        }
    }
}

/**
 * Generation-scoped owner for VPN WakeLocks.
 *
 * Matches official upstream `FptnService::POWER_LOCK` by supporting a session-long
 * `PARTIAL_WAKE_LOCK` while the tunnel is actively connected (preventing Android Doze from
 * suspending the TUN loop and letting the 60s server idle timeout kill the WebSocket), while
 * still protecting transient connect/reconnect handoffs via generation tokens.
 */
internal class PowerLockCoordinator(
    private val handle: PowerWakeLockHandle,
) {
    private val lock = Any()
    private var currentToken: Long = 0L
    private var sessionWakeLockHeld: Boolean = false

    fun acquire(timeoutMs: Long = 12_000L): Long = synchronized(lock) {
        val token = ++currentToken
        if (!sessionWakeLockHeld) {
            runCatching {
                handle.acquire(timeoutMs.coerceIn(5_000L, 30_000L))
            }
        }
        token
    }

    fun acquireSession(): Boolean = synchronized(lock) {
        sessionWakeLockHeld = true
        runCatching {
            handle.acquireIndefinite()
        }.isSuccess
    }

    fun releaseSession() {
        synchronized(lock) {
            sessionWakeLockHeld = false
            runCatching {
                if (handle.isHeld) {
                    handle.release()
                }
            }
        }
    }

    fun isSessionHeld(): Boolean = synchronized(lock) { sessionWakeLockHeld }

    fun releaseIfOwner(expectedToken: Long): Boolean = synchronized(lock) {
        if (expectedToken <= 0L || expectedToken != currentToken) {
            return@synchronized false
        }
        if (sessionWakeLockHeld) {
            // Keep WakeLock alive for active VPN session; released on disconnect/WaitingForNetwork.
            return@synchronized true
        }
        runCatching {
            if (handle.isHeld) {
                handle.release()
            }
        }
        true
    }

    fun forceRelease() {
        synchronized(lock) {
            sessionWakeLockHeld = false
            currentToken++
            runCatching {
                if (handle.isHeld) {
                    handle.release()
                }
            }
        }
    }
}
