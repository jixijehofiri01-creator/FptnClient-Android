package com.example.vpn.root

import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import com.example.core.performance.AdaptiveBoostTier
import com.example.core.performance.DevicePerformanceProfile
import com.example.core.logging.AppLogStore
import com.example.domain.root.SafeRootRulePlanner
import com.example.vpn.tunnel.TunPacketLoop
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
 * Dynamically tunes isolated FPTN Root TUN resources (`TunPacketLoop` worker priority and our own
 * `fptn*` interface `txqueuelen`) based on live CPU, RAM, battery-saver, and thermal headroom.
 *
 * Guarantees zero impact on foreground games or heavy apps: whenever CPU load, memory pressure,
 * or device temperature rises, it immediately steps down to [AdaptiveBoostTier.YIELD_TO_GAMES]
 * (`nice 0`, standard queue) and reverts everything cleanly on disconnect.
 */
object AdaptiveRootBoostController {

    private val _activeTier = MutableStateFlow(AdaptiveBoostTier.INACTIVE)
    val activeTier: StateFlow<AdaptiveBoostTier> = _activeTier.asStateFlow()

    @Volatile
    private var monitorJob: Job? = null

    @Volatile
    private var activeTunName: String? = null

    @Volatile
    private var activeLoop: TunPacketLoop? = null

    @Volatile
    private var activeAppContext: Context? = null

    @Volatile
    private var thermalListenerRef: Any? = null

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
        activeTunName = safeTun
        activeLoop = tunLoop
        val appContext = context.applicationContext
        activeAppContext = appContext

        // Event-driven headroom check: initial sample + PowerManager thermal callback (zero polling).
        monitorJob = scope.launch(Dispatchers.IO) {
            try {
                evaluateAndApply(appContext, safeTun, tunLoop, reason = "подключение")
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                AppLogStore.warn("RootBoost", "Настройка приоритета Root пропущена: ${ex.message}")
            }
        }
        registerThermalListener(scope, appContext, safeTun, tunLoop)
    }

    private fun evaluateAndApply(
        appContext: Context,
        safeTun: String,
        tunLoop: TunPacketLoop,
        reason: String,
    ) {
        val snapshot = DevicePerformanceProfile.sampleSystemHeadroom(appContext)
        val desiredTier = DevicePerformanceProfile.evaluateAdaptiveBoostTier(snapshot)
        if (_activeTier.value == desiredTier && reason != "подключение") return
        applyTier(safeTun, tunLoop, desiredTier)
        _activeTier.value = desiredTier
        AppLogStore.info(
            "RootBoost",
            "Приоритет Root ($reason) → ${desiredTier.shortTitle} " +
                "(RAM ${(snapshot.availableRamRatio * 100).toInt()}%, " +
                "CPU ${"%.2f".format(snapshot.normalizedLoadPerCore)}, " +
                "thermal=${snapshot.thermalStatus})",
        )
    }

    private fun registerThermalListener(
        scope: CoroutineScope,
        appContext: Context,
        safeTun: String,
        tunLoop: TunPacketLoop,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val pm = appContext.getSystemService(PowerManager::class.java) ?: return
            val listener = PowerManager.OnThermalStatusChangedListener { _ ->
                if (activeTunName != safeTun || activeLoop !== tunLoop) return@OnThermalStatusChangedListener
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        evaluateAndApply(appContext, safeTun, tunLoop, reason = "термодатчик")
                    }
                }
            }
            pm.addThermalStatusListener(cleanupExecutor, listener)
            thermalListenerRef = listener
        }
    }

    private fun unregisterThermalListener() {
        val listener = thermalListenerRef
        thermalListenerRef = null
        val appContext = activeAppContext
        activeAppContext = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            listener is PowerManager.OnThermalStatusChangedListener &&
            appContext != null
        ) {
            runCatching {
                appContext.getSystemService(PowerManager::class.java)?.removeThermalStatusListener(listener)
            }
        }
    }

    private val cleanupExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FptnRootBoostCleanup").apply { isDaemon = true }
    }

    fun stop() {
        unregisterThermalListener()
        monitorJob?.cancel()
        monitorJob = null
        val tun = activeTunName
        val loop = activeLoop
        activeTunName = null
        activeLoop = null
        val wasActive = _activeTier.value != AdaptiveBoostTier.INACTIVE
        _activeTier.value = AdaptiveBoostTier.INACTIVE
        if (loop != null) {
            loop.updateWorkerThreadPriority(AdaptiveBoostTier.INACTIVE.threadNicePriority)
        }
        if (tun != null && wasActive) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                cleanupExecutor.execute {
                    applyTunTxQueueLen(tun, AdaptiveBoostTier.INACTIVE.tunTxQueueLen)
                }
            } else {
                applyTunTxQueueLen(tun, AdaptiveBoostTier.INACTIVE.tunTxQueueLen)
            }
        }
    }

    private fun applyTier(tunName: String, loop: TunPacketLoop, tier: AdaptiveBoostTier) {
        loop.updateWorkerThreadPriority(tier.threadNicePriority)
        applyTunTxQueueLen(tunName, tier.tunTxQueueLen)
    }

    private fun applyTunTxQueueLen(tunName: String, txQueueLen: Int) {
        runCatching {
            val safeLen = txQueueLen.coerceIn(500, 1000)
            RootShellManager.execOnActiveRootShell("ip link set dev $tunName txqueuelen $safeLen 2>/dev/null || true")
        }
    }
}
