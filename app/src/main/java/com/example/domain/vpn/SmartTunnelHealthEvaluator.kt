package com.example.domain.vpn

/**
 * Result of evaluating a live HTTP 204 tunnel vs physical-network reachability check.
 */
enum class SmartHealthAction {
    /** Tunnel loaded real web traffic cleanly; keep session untouched. */
    HEALTHY,
    /** Single failed probe while physical internet is online; re-verify once after a brief pause. */
    CONFIRM_RETRY,
    /** Tunnel is confirmed frozen at 0 B/s while physical internet works; trigger silent auto-heal reconnect. */
    HEAL_RECONNECT,
    /** Physical network itself has no internet (ISP outage / dead Wi-Fi); park in WaitingForNetwork cleanly. */
    WAIT_FOR_NETWORK,
}

/**
 * Zero-config automatic tunnel health monitor that detects silent dead-tunnel freezes
 * (e.g., overnight CGNAT timeout or ISP glitch where VPN shows "Connected" at 0 B/s and sites
 * refuse to load) without causing false disconnects when the user is idle or ISP internet is down.
 *
 * Pure deterministic state machine — fully testable on JVM without Android framework dependencies.
 */
class SmartTunnelHealthEvaluator(
    private val txStallTriggerSec: Int = 5,
    private val wakeIdleTriggerSec: Int = 25,
    private val periodicIdleTriggerSec: Int = 300,
    private val healthyProbeCooldownMs: Long = 45_000L,
    private val failureProbeCooldownMs: Long = 10_000L,
) {
    private var txWithoutRxSec: Int = 0
    private var silentConnectedSec: Int = 0
    private var consecutiveTunnelFailures: Int = 0
    private var lastProbeAtMs: Long = 0L
    private var lastProbeWasHealthy: Boolean = true

    fun reset() {
        txWithoutRxSec = 0
        silentConnectedSec = 0
        consecutiveTunnelFailures = 0
        lastProbeAtMs = 0L
        lastProbeWasHealthy = true
    }

    /**
     * Evaluates a monitoring tick and returns `true` when the service should run a lightweight
     * HTTP 204 reachability check through the active VPN tunnel.
     */
    fun shouldProbeTunnel(
        nowMs: Long,
        stepSec: Int,
        wsRxDeltaBytes: Long,
        wsTxDeltaBytes: Long,
        screenOn: Boolean,
        justWokeUp: Boolean,
        justResumedForeground: Boolean,
        settledAfterConnect: Boolean,
    ): Boolean {
        if (!settledAfterConnect) return false

        if (wsRxDeltaBytes > 0L) {
            txWithoutRxSec = 0
            silentConnectedSec = 0
            consecutiveTunnelFailures = 0
            return false
        }

        val clampedStep = stepSec.coerceAtLeast(1)
        silentConnectedSec += clampedStep
        if (wsTxDeltaBytes > 0L) {
            txWithoutRxSec += clampedStep
        }

        // Never wake radio for probes while screen is OFF unless user just woke the device
        if (!screenOn && !justWokeUp && !justResumedForeground) {
            return false
        }

        val cooldownMs = if (lastProbeWasHealthy) healthyProbeCooldownMs else failureProbeCooldownMs
        if (lastProbeAtMs > 0L && (nowMs - lastProbeAtMs) < cooldownMs) {
            return false
        }

        val triggeredByActiveDemand = screenOn && txWithoutRxSec >= txStallTriggerSec
        val triggeredByWakeOrReturn = (justWokeUp || justResumedForeground) && silentConnectedSec >= wakeIdleTriggerSec
        val triggeredByPeriodicIdle = screenOn && silentConnectedSec >= periodicIdleTriggerSec

        return triggeredByActiveDemand || triggeredByWakeOrReturn || triggeredByPeriodicIdle
    }

    /**
     * Records the result of a real HTTP 204 probe through the tunnel (and, when that failed,
     * through the underlying physical network) and returns the exact recovery action to take.
     */
    fun evaluateProbeOutcome(
        tunnelHttpOk: Boolean,
        physicalInternetOk: Boolean,
        nowMs: Long,
    ): SmartHealthAction {
        lastProbeAtMs = nowMs
        if (tunnelHttpOk) {
            lastProbeWasHealthy = true
            txWithoutRxSec = 0
            silentConnectedSec = 0
            consecutiveTunnelFailures = 0
            return SmartHealthAction.HEALTHY
        }

        lastProbeWasHealthy = false
        if (!physicalInternetOk) {
            // Real ISP/Wi-Fi has no internet at all — do NOT thrash reconnects!
            txWithoutRxSec = 0
            consecutiveTunnelFailures = 0
            return SmartHealthAction.WAIT_FOR_NETWORK
        }

        consecutiveTunnelFailures += 1
        return if (consecutiveTunnelFailures >= 2) {
            consecutiveTunnelFailures = 0
            txWithoutRxSec = 0
            silentConnectedSec = 0
            SmartHealthAction.HEAL_RECONNECT
        } else {
            SmartHealthAction.CONFIRM_RETRY
        }
    }
}
