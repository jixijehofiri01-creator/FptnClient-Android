package com.example.vpn.root

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.VisibleForTesting
import com.example.core.logging.AppLogStore
import com.example.core.performance.AdaptiveBoostTier
import com.example.core.performance.DevicePerformanceProfile
import com.example.domain.root.SafeRootRulePlanner
import com.example.vpn.tunnel.TunPacketLoop
import com.topjohnwu.superuser.Shell
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Adjusts isolated Root TUN resources (`TunPacketLoop` worker priority and `fptn*` `txqueuelen`)
 * using event-driven thermal and power-save listeners without background polling.
 *
 * When thermal status reaches MODERATE or higher, battery saver turns on, or system headroom
 * drops, the controller steps down to [AdaptiveBoostTier.YIELD_TO_GAMES] (`nice 0`, standard
 * queue) and restores defaults on [stop].
 */
object AdaptiveRootBoostController {

    private val _activeTier = MutableStateFlow(AdaptiveBoostTier.INACTIVE)
    val activeTier: StateFlow<AdaptiveBoostTier> = _activeTier.asStateFlow()

    private val stateLock = Any()

    @Volatile
    private var monitorJob: Job? = null

    @Volatile
    private var activeTunName: String? = null

    @Volatile
    private var activeLoop: TunPacketLoop? = null

    @Volatile
    private var activeContext: Context? = null

    @Volatile
    private var thermalListener: Any? = null

    @Volatile
    private var powerSaveReceiver: BroadcastReceiver? = null

    private val workerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FptnRootBoostWorker").apply { isDaemon = true }
    }

    fun start(
        scope: CoroutineScope,
        context: Context,
        tunInterfaceName: String,
        tunLoop: TunPacketLoop,
        enabled: Boolean,
    ) {
        stop()
        if (!enabled) {
            _activeTier.value = AdaptiveBoostTier.INACTIVE
            return
        }
        val safeTun = SafeRootRulePlanner.sanitizeTunName(tunInterfaceName)
        val appContext = context.applicationContext
        synchronized(stateLock) {
            activeTunName = safeTun
            activeLoop = tunLoop
            activeContext = appContext
        }

        registerEventListeners(appContext)

        // Initial evaluation on connect; subsequent transitions are driven by OS thermal/power events.
        monitorJob = scope.launch(Dispatchers.IO) {
            try {
                reevaluateHeadroom(
                    context = appContext,
                    thermalStatusOverride = null,
                    reason = "connect",
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                AppLogStore.warn("RootBoost", "Настройка приоритета Root пропущена: ${ex.message}")
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null

        val tun: String?
        val loop: TunPacketLoop?
        val ctx: Context?
        synchronized(stateLock) {
            tun = activeTunName
            loop = activeLoop
            ctx = activeContext
            activeTunName = null
            activeLoop = null
            activeContext = null
        }

        unregisterEventListeners(ctx)

        val wasActive = _activeTier.value != AdaptiveBoostTier.INACTIVE
        _activeTier.value = AdaptiveBoostTier.INACTIVE
        if (loop != null) {
            loop.updateWorkerThreadPriority(AdaptiveBoostTier.INACTIVE.threadNicePriority)
        }
        if (tun != null && wasActive) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                workerExecutor.execute {
                    applyTunTxQueueLen(tun, AdaptiveBoostTier.INACTIVE.tunTxQueueLen)
                }
            } else {
                applyTunTxQueueLen(tun, AdaptiveBoostTier.INACTIVE.tunTxQueueLen)
            }
        }
    }

    private fun registerEventListeners(appContext: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null) {
                    val listener = PowerManager.OnThermalStatusChangedListener { status ->
                        reevaluateHeadroom(
                            context = appContext,
                            thermalStatusOverride = status,
                            reason = "thermal=$status",
                        )
                    }
                    pm.addThermalStatusListener(workerExecutor, listener)
                    synchronized(stateLock) {
                        thermalListener = listener
                    }
                }
            }
        }

        runCatching {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                        workerExecutor.execute {
                            reevaluateHeadroom(
                                context = appContext,
                                thermalStatusOverride = null,
                                reason = "power_save",
                            )
                        }
                    }
                }
            }
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
            synchronized(stateLock) {
                powerSaveReceiver = receiver
            }
        }
    }

    private fun unregisterEventListeners(appContext: Context?) {
        val listener: Any?
        val receiver: BroadcastReceiver?
        synchronized(stateLock) {
            listener = thermalListener
            receiver = powerSaveReceiver
            thermalListener = null
            powerSaveReceiver = null
        }

        if (appContext != null && listener != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null && listener is PowerManager.OnThermalStatusChangedListener) {
                    pm.removeThermalStatusListener(listener)
                }
            }
        }

        if (appContext != null && receiver != null) {
            runCatching {
                appContext.unregisterReceiver(receiver)
            }
        }
    }

    @VisibleForTesting
    internal fun reevaluateHeadroom(
        context: Context,
        thermalStatusOverride: Int? = null,
        reason: String = "event",
    ) {
        val tun: String
        val loop: TunPacketLoop
        synchronized(stateLock) {
            tun = activeTunName ?: return
            loop = activeLoop ?: return
        }
        val sampled = DevicePerformanceProfile.sampleSystemHeadroom(context)
        val snapshot = if (thermalStatusOverride != null) {
            sampled.copy(thermalStatus = thermalStatusOverride)
        } else {
            sampled
        }
        val desiredTier = DevicePerformanceProfile.evaluateAdaptiveBoostTier(snapshot)
        val previousTier = _activeTier.value
        if (reason != "connect" && desiredTier == previousTier) {
            return
        }
        applyTier(tun, loop, desiredTier)
        _activeTier.value = desiredTier
        AppLogStore.info(
            "RootBoost",
            "Приоритет Root ($reason) → ${desiredTier.shortTitle} " +
                "(RAM ${(snapshot.availableRamRatio * 100).toInt()}%, " +
                "CPU ${"%.2f".format(snapshot.normalizedLoadPerCore)}, " +
                "thermal=${snapshot.thermalStatus})",
        )
    }

    private fun applyTier(tunName: String, loop: TunPacketLoop, tier: AdaptiveBoostTier) {
        loop.updateWorkerThreadPriority(tier.threadNicePriority)
        applyTunTxQueueLen(tunName, tier.tunTxQueueLen)
    }

    private fun applyTunTxQueueLen(tunName: String, txQueueLen: Int) {
        runCatching {
            val shell = Shell.getCachedShell()
            if (shell != null && shell.isRoot) {
                val safeLen = txQueueLen.coerceIn(500, 1000)
                Shell.cmd("ip link set dev $tunName txqueuelen $safeLen 2>/dev/null || true").exec()
            }
        }
    }
}
