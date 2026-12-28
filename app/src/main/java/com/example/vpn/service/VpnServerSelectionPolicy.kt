package com.example.vpn.service

import com.example.domain.model.FptnServer
import com.example.domain.model.VpnSettings

/**
 * Deterministic server-selection and server-sovereignty policy used by [FptnVpnService].
 *
 * Guarantees that reconnects, Always-On restarts, and network handovers NEVER silently jump
 * away from the user's currently active or manually selected server unless [VpnSettings.autoFailoverServer]
 * is explicitly enabled by the user.
 */
object VpnServerSelectionPolicy {

    /**
     * Resolves which server should be dialed for a connect or reconnect request.
     *
     * Resolution order:
     * 1. Explicit [requestedServerId] (> 0) if present in [allServers].
     * 2. User-pinned [VpnSettings.selectedServerId] if present in [allServers].
     * 3. Current [activeServer] (if still in [allServers]) whenever [!isServerSwitch] — keeps
     *    the exact node across reconnects, waiting-for-network recoveries, and network switches
     *    even when [VpnSettings.autoSelectBestServer] is true.
     * 4. [lastRequestedServerId] (> 0) when [preserveLastRequested] is true (e.g. process restore).
     * 5. Fastest server by measured ping (initial Auto-Select bootstrap).
     */
    fun resolveTargetServer(
        allServers: List<FptnServer>,
        settings: VpnSettings,
        requestedServerId: Long,
        activeServer: FptnServer? = null,
        lastRequestedServerId: Long = -1L,
        isServerSwitch: Boolean = false,
        preserveLastRequested: Boolean = false,
    ): FptnServer? {
        if (allServers.isEmpty()) return null

        if (requestedServerId > 0L) {
            allServers.firstOrNull { it.id == requestedServerId }?.let { return it }
        }

        val pinnedId = settings.selectedServerId
        if (pinnedId != null && pinnedId > 0L) {
            allServers.firstOrNull { it.id == pinnedId }?.let { return it }
        }

        if (!isServerSwitch && activeServer != null) {
            allServers.firstOrNull { it.id == activeServer.id }?.let { return it }
        }

        if (preserveLastRequested && lastRequestedServerId > 0L) {
            allServers.firstOrNull { it.id == lastRequestedServerId }?.let { return it }
        }

        return allServers.minByOrNull { it.pingMs ?: Int.MAX_VALUE }
    }

    /**
     * Returns whether automatic failover to a different server is permitted during a critical outage.
     * Always false when [VpnSettings.autoFailoverServer] is disabled (the default).
     */
    fun shouldAutoFailover(settings: VpnSettings): Boolean =
        settings.canAutoFailoverOnCriticalOutage()
}
