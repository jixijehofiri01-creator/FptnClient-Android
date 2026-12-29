package com.example.vpn.service

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.FptnApplication
import com.example.MainActivity
import com.example.R
import com.example.domain.model.VpnConnectionState
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Quick Settings Tile for one-tap FPTN VPN toggle.
 *
 * Uses a lifecycle-scoped [CoroutineScope] so `onClick()` never blocks the Main Thread with
 * `runBlocking`, and live-observes [VpnStateHolder.connectionState] while the shade is open.
 */
class FptnTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tileIcon by lazy { Icon.createWithResource(this, R.drawable.ic_qs_fptn) }
    private var stateObserverJob: Job? = null
    private var prefetchJob: Job? = null

    @Volatile
    private var cachedUseRootMode: Boolean = false

    @Volatile
    private var cachedPreferredServerId: Long? = null

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
        prefetchJob?.cancel()
        prefetchJob = tileScope.launch(Dispatchers.IO) {
            runCatching {
                val app = application as? FptnApplication ?: return@launch
                val settings = app.container.repository.getSettings()
                cachedUseRootMode = settings.useRootMode
                cachedPreferredServerId = settings.selectedServerId
            }
        }
        stateObserverJob?.cancel()
        stateObserverJob = tileScope.launch {
            VpnStateHolder.connectionState.collect {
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
        prefetchJob?.cancel()
        stateObserverJob?.cancel()
        tileScope.cancel()
        super.onDestroy()
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        when (VpnStateHolder.connectionState.value) {
            is VpnConnectionState.Connected,
            is VpnConnectionState.Connecting,
            is VpnConnectionState.SwitchingServer,
            is VpnConnectionState.Reconnecting,
            is VpnConnectionState.WaitingForNetwork,
            -> {
                FptnVpnService.stopDisconnect(this)
                syncTileState()
            }
            is VpnConnectionState.Disconnecting -> {
                // Ignore rapid double-tap while teardown is in progress.
                syncTileState()
            }
            else -> {
                // Call startForegroundService synchronously inside onClick() so Android 14+ preserves
                // the Quick Settings FGS launch exemption without async coroutine hop latency.
                val useRoot = cachedUseRootMode && RootShellManager.isRootAvailable.value
                val prepare = if (useRoot) null else VpnService.prepare(this)
                if (prepare == null) {
                    FptnVpnService.startConnect(this, cachedPreferredServerId)
                } else {
                    val launch = Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pending = PendingIntent.getActivity(
                            this,
                            REQUEST_CODE_OPEN_APP,
                            launch,
                            PendingIntent.FLAG_IMMUTABLE,
                        )
                        startActivityAndCollapse(pending)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(launch)
                    }
                }
                syncTileState()
            }
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        tile.icon = tileIcon
        when (val state = VpnStateHolder.connectionState.value) {
            is VpnConnectionState.Connected -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = if (state.isRootMode) {
                        "Root • ${state.server.cleanName}"
                    } else {
                        state.server.cleanName
                    }
                }
            }
            is VpnConnectionState.Connecting -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Подключение…"
                }
            }
            is VpnConnectionState.SwitchingServer -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Смена узла…"
                }
            }
            is VpnConnectionState.Reconnecting -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Переподключение (${state.attempt}/${state.maxAttempts})"
                }
            }
            is VpnConnectionState.WaitingForNetwork -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Ожидание сети…"
                }
            }
            is VpnConnectionState.Disconnecting -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Отключение…"
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Отключено"
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val REQUEST_CODE_OPEN_APP = 202
    }
}
