package com.example.vpn.service

import com.example.core.lifecycle.AppForegroundTracker
import com.example.domain.model.CriticalFailoverSuggestion
import com.example.domain.model.SecondaryTunnelStatus
import com.example.domain.model.TrafficStats
import com.example.domain.model.VpnConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object VpnStateHolder {

    private const val SPEED_HISTORY_POINTS = 30

    private val _connectionState = MutableStateFlow<VpnConnectionState>(VpnConnectionState.Disconnected)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _trafficStats = MutableStateFlow(TrafficStats())
    val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

    private val _secondaryTunnelStatuses = MutableStateFlow<List<SecondaryTunnelStatus>>(emptyList())
    val secondaryTunnelStatuses: StateFlow<List<SecondaryTunnelStatus>> = _secondaryTunnelStatuses.asStateFlow()

    private val _disconnectedAtMillis = MutableStateFlow(0L)
    val disconnectedAtMillis: StateFlow<Long> = _disconnectedAtMillis.asStateFlow()

    private val _criticalFailoverSuggestion = MutableStateFlow<CriticalFailoverSuggestion?>(null)
    val criticalFailoverSuggestion: StateFlow<CriticalFailoverSuggestion?> = _criticalFailoverSuggestion.asStateFlow()

    @Volatile
    var lastTransitionInForeground: Boolean = false
        private set

    @Volatile
    var lastTransitionAtMillis: Long = 0L
        private set

    private val transitionCycleId = java.util.concurrent.atomic.AtomicLong(0L)
    private val lastZoomOutPlayedCycleId = java.util.concurrent.atomic.AtomicLong(-1L)

    fun isInFlightState(state: VpnConnectionState): Boolean =
        state is VpnConnectionState.Connecting ||
            state is VpnConnectionState.Reconnecting ||
            state is VpnConnectionState.WaitingForNetwork ||
            state is VpnConnectionState.SwitchingServer

    val isActiveSession: Boolean
        get() {
            val state = _connectionState.value
            return state is VpnConnectionState.Connected || isInFlightState(state)
        }

    fun currentTransitionCycleId(): Long = transitionCycleId.get()

    /**
     * Returns true when the zoom-out transition for the active Connecting/Reconnecting/Switching
     * cycle has already been played on screen. Prevents replaying zoom-out when navigating away
     * from Home (e.g. to Settings) and returning while reconnection is still in progress.
     */
    fun hasPlayedZoomOutForCurrentCycle(): Boolean {
        val cycle = transitionCycleId.get()
        return cycle > 0L && lastZoomOutPlayedCycleId.get() == cycle
    }

    fun markZoomOutPlayedForCurrentCycle() {
        val cycle = transitionCycleId.get()
        if (cycle > 0L) {
            lastZoomOutPlayedCycleId.set(cycle)
        }
    }

    /**
     * Pure evaluator: returns true ONLY if the latest VPN connection state transition happened
     * actively in the foreground AFTER the app most recently returned from background and is fresh.
     * Prevents replaying connect/disconnect/error animations or haptics when returning to the app.
     */
    fun shouldAnimateTransition(
        isForegroundNow: Boolean,
        transitionedInForeground: Boolean,
        transitionAtMillis: Long,
        lastResumedAtMillis: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!isForegroundNow || !transitionedInForeground) return false
        if (transitionAtMillis <= 0L) return false
        if (transitionAtMillis < lastResumedAtMillis) return false
        return (nowMs - transitionAtMillis) in 0L..2_500L
    }

    fun shouldAnimateCurrentTransition(nowMs: Long = System.currentTimeMillis()): Boolean =
        shouldAnimateTransition(
            isForegroundNow = AppForegroundTracker.isForeground,
            transitionedInForeground = lastTransitionInForeground,
            transitionAtMillis = lastTransitionAtMillis,
            lastResumedAtMillis = AppForegroundTracker.lastResumedAtMillis,
            nowMs = nowMs,
        )

    fun updateState(newState: VpnConnectionState) {
        val prev = _connectionState.value
        val stateChanged = newState::class != prev::class ||
            (newState is VpnConnectionState.Connected && prev is VpnConnectionState.Connected && newState.server.id != prev.server.id)
        if (stateChanged) {
            lastTransitionInForeground = AppForegroundTracker.isForeground
            lastTransitionAtMillis = System.currentTimeMillis()
        }
        val startedNewFlightCycle = (!isInFlightState(prev) && isInFlightState(newState)) ||
            (newState is VpnConnectionState.SwitchingServer &&
                prev is VpnConnectionState.SwitchingServer &&
                newState.toServer.id != prev.toServer.id)
        if (startedNewFlightCycle) {
            transitionCycleId.incrementAndGet()
        }
        _connectionState.value = newState
        if (newState is VpnConnectionState.Disconnected || newState is VpnConnectionState.Error) {
            if (prev !is VpnConnectionState.Disconnected && prev !is VpnConnectionState.Error) {
                _disconnectedAtMillis.value = System.currentTimeMillis()
            }
            _trafficStats.value = TrafficStats()
            _secondaryTunnelStatuses.value = emptyList()
        } else if (newState is VpnConnectionState.Connected) {
            _disconnectedAtMillis.value = 0L
            _criticalFailoverSuggestion.value = null
        } else if (newState is VpnConnectionState.Connecting || newState is VpnConnectionState.SwitchingServer) {
            _criticalFailoverSuggestion.value = null
        }
    }

    fun postCriticalFailoverSuggestion(suggestion: CriticalFailoverSuggestion?) {
        _criticalFailoverSuggestion.value = suggestion
    }

    fun dismissCriticalFailoverSuggestion() {
        _criticalFailoverSuggestion.value = null
    }

    fun updateSecondaryTunnels(statuses: List<SecondaryTunnelStatus>) {
        _secondaryTunnelStatuses.value = statuses
    }

    fun recordTrafficSample(
        downloadBytesPerSec: Long,
        uploadBytesPerSec: Long,
        totalDownloadBytes: Long,
        totalUploadBytes: Long,
    ) {
        _trafficStats.update { prev ->
            val downKb = (downloadBytesPerSec / 1024f).coerceAtLeast(0f)
            val upKb = (uploadBytesPerSec / 1024f).coerceAtLeast(0f)
            val nextDown = (prev.downloadHistory + downKb).takeLast(SPEED_HISTORY_POINTS)
            val nextUp = (prev.uploadHistory + upKb).takeLast(SPEED_HISTORY_POINTS)
            TrafficStats(
                downloadBytesPerSec = downloadBytesPerSec,
                uploadBytesPerSec = uploadBytesPerSec,
                totalDownloadBytes = totalDownloadBytes,
                totalUploadBytes = totalUploadBytes,
                downloadHistory = nextDown,
                uploadHistory = nextUp,
            )
        }
    }
}
