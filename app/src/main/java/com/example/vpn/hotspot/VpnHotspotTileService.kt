package com.example.vpn.hotspot

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.FptnApplication
import com.example.MainActivity
import com.example.R
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android System Quick Settings Tile for instant one-tap VPN Hotspot sharing toggle
 * (Mygod/VPNHotspot NAT + TTL 64 carrier bypass).
 */
class VpnHotspotTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tileIcon by lazy { Icon.createWithResource(this, R.drawable.ic_qs_hotspot) }
    private var stateObserverJob: Job? = null
    private var clickJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
        stateObserverJob?.cancel()
        stateObserverJob = tileScope.launch {
            VpnHotspotManager.state.collect {
                syncTileState()
            }
        }
    }

    override fun onStopListening() {
        stateObserverJob?.cancel()
        stateObserverJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        clickJob?.cancel()
        stateObserverJob?.cancel()
        tileScope.cancel()
        super.onDestroy()
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (clickJob?.isActive == true) return
        clickJob = tileScope.launch {
            val current = VpnHotspotManager.state.value
            if (current.isSharingActive) {
                VpnHotspotManager.stopVpnSharing()
                syncTileState()
                return@launch
            }
            if (current.repeaterState.isActive) {
                VpnHotspotManager.stopWifiDirectRepeater()
                syncTileState()
                return@launch
            }

            val rootReady = withContext(Dispatchers.IO) {
                RootShellManager.isRootAvailable.value || RootShellManager.detectRootAvailability()
            }
            if (!rootReady) {
                // Open app so user can grant Root or start Wi-Fi Direct Repeater with runtime permission
                val launch = Intent(this@VpnHotspotTileService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pending = PendingIntent.getActivity(
                        this@VpnHotspotTileService,
                        REQUEST_CODE_OPEN_HOTSPOT,
                        launch,
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                    startActivityAndCollapse(pending)
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(launch)
                }
                syncTileState()
                return@launch
            }

            val settings = withContext(Dispatchers.IO) {
                runCatching { (application as? FptnApplication)?.container?.repository?.getSettings() }.getOrNull()
            }
            VpnHotspotManager.startVpnSharing(
                bypassCarrierTtl = settings?.hotspotBypassCarrierTtl ?: true,
                ttlValue = settings?.hotspotTtlValue ?: VpnHotspotRoutingPlanner.DEFAULT_BYPASS_TTL,
                killSwitchEnabled = settings?.hotspotKillSwitch ?: false,
            )
            syncTileState()
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        tile.icon = tileIcon
        val st = VpnHotspotManager.state.value
        val active = st.isSharingActive || st.repeaterState.isActive
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                st.isSharingActive -> {
                    val clients = st.activeClientCount
                    if (clients > 0) "Активна • $clients устр." else "Активна • VPN"
                }
                st.repeaterState.isActive -> "Повторитель Wi-Fi"
                else -> "Выкл."
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val REQUEST_CODE_OPEN_HOTSPOT = 204
    }
}
