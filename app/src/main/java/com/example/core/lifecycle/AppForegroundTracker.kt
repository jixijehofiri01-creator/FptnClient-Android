package com.example.core.lifecycle

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight process-wide tracker of whether FPTN VPN's UI is currently visible in the foreground
 * and the device screen is interactive.
 *
 * Uses a started-activity reference count so Activity recreation (configuration changes, theme
 * switches, system VPN consent dialogs, split-screen) NEVER leaves `isForeground` stuck at `false`
 * (which would otherwise pause live speed telemetry updates in [com.example.vpn.service.FptnVpnService]).
 */
object AppForegroundTracker {
    private val startedActivities = AtomicInteger(0)
    private val _isForegroundFlow = MutableStateFlow(false)
    val isForegroundFlow: StateFlow<Boolean> = _isForegroundFlow.asStateFlow()

    @Volatile
    var lastResumedAtMillis: Long = 0L
        private set

    val isForeground: Boolean
        get() = startedActivities.get() > 0

    fun onActivityStarted() {
        val prev = startedActivities.getAndIncrement()
        if (prev <= 0) {
            if (prev < 0) startedActivities.set(1)
            lastResumedAtMillis = System.currentTimeMillis()
            _isForegroundFlow.value = true
        }
    }

    fun onActivityResumed() {
        if (startedActivities.get() <= 0) {
            startedActivities.set(1)
            lastResumedAtMillis = System.currentTimeMillis()
            _isForegroundFlow.value = true
        }
    }

    fun onActivityStopped() {
        val remaining = startedActivities.decrementAndGet()
        if (remaining <= 0) {
            if (remaining < 0) startedActivities.set(0)
            _isForegroundFlow.value = false
        }
    }

    fun setForeground(inForeground: Boolean) {
        if (inForeground) {
            val prev = startedActivities.getAndSet(1)
            if (prev <= 0) {
                lastResumedAtMillis = System.currentTimeMillis()
            }
            _isForegroundFlow.value = true
        } else {
            startedActivities.set(0)
            _isForegroundFlow.value = false
        }
    }

    fun isScreenInteractive(context: Context): Boolean {
        val pm = runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        return pm?.isInteractive ?: true
    }

    /**
     * Returns true ONLY when the app UI is actively visible in the foreground AND the screen is on.
     */
    fun isUiActivelyVisible(context: Context): Boolean =
        isForeground && isScreenInteractive(context)
}
