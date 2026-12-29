package com.example.vpn.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.FptnApplication
import com.example.MainActivity
import com.example.R
import com.example.core.logging.AppLogStore
import com.example.domain.dns.DnsEndpointParser
import com.example.domain.model.AppLanguage
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.FptnServer
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.NetworkPresetTrigger
import com.example.domain.model.SniSpoofingMode
import com.example.domain.model.SplitTunnelMode
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.VpnSettings
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.CidrBlock
import com.example.domain.routing.ProtectedRuApps
import com.example.domain.routing.SmartRfRouter
import com.example.domain.vpn.NetworkPresetSwitchGuard
import com.example.domain.vpn.NetworkProbeVerdict
import com.example.domain.vpn.PresetProbeDecision
import com.example.domain.vpn.StallWatchdogEvaluator
import com.example.domain.vpn.VpnErrorClassifier
import com.example.vpn.dns.TunnelDohResolver
import com.example.vpn.hotspot.VpnHotspotManager
import com.example.vpn.root.AdaptiveRootBoostController
import com.example.vpn.root.RootShellManager
import com.example.vpn.root.RootStealthTunOpener
import com.example.vpn.tunnel.FptnConnectionException
import com.example.vpn.tunnel.FptnProtocolClient
import com.example.vpn.tunnel.MultiServerTunnelManager
import com.example.vpn.tunnel.TunPacketLoop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import org.fptn.vpn.services.websocket.FptnNativeLoader
import org.fptn.vpn.services.websocket.NativeHttpsClientImpl
import org.fptn.vpn.services.websocket.NativeWebSocketClientImpl
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * FPTN Android VPN Service powered directly by the official C++ BoringSSL engine
 * (`libfptn_native_lib.so` 1.3.28.0) via exact JNI bindings (`NativeHttpsClientImpl` +
 * `NativeWebSocketClientImpl`):
 * - Real BoringSSL SNI / Reality browser fingerprint spoofing & OBFUSCATION
 * - Native Rolling / Dual / Triple Sliding Tunnel
 * - True Stealth Root Mode (kernel `fptn0` via ip tuntap + JNA TUNSETIFF - NO `VpnService`, NO VPN key icon!)
 * - Automatic Reconnect on failure & network switch (`WIFI <-> CELLULAR` with optional Network Preset auto-switch)
 * - Active Stall Watchdog (heals silent TSPU/NAT 0 B/s blackholes via in-place soft WebSocket reconnect)
 * - Exact 507-rule official Russian apps protection (`always_excluded_apps.xml` incl. 2GIS)
 * - Optional in-tunnel Smart DNS (DoH) active strictly inside VPN
 */
class FptnVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var dohInFlightSemaphore = Semaphore(MAX_CONCURRENT_DOH_PACKETS)
    @Volatile
    private var connectJob: Job? = null
    @Volatile
    private var reconnectJob: Job? = null
    @Volatile
    private var telemetryJob: Job? = null
    @Volatile
    private var shutdownJob: Job? = null

    private val activeNativeWsRef = AtomicReference<NativeWebSocketClientImpl?>(null)
    private val activeSessionGeneration = AtomicLong(0L)
    @Volatile
    private var tunLoop: TunPacketLoop? = null
    @Volatile
    private var dohResolver: TunnelDohResolver? = null
    @Volatile
    private var multiServerManager: MultiServerTunnelManager? = null

    @Volatile
    private var activeServer: FptnServer? = null
    @Volatile
    private var activeOwnerProfile: TokenProfile? = null
    @Volatile
    private var activeServerDnsIpv4: String = "1.1.1.1"
    @Volatile
    private var activeInternalServerDnsIpv4: String = ""
    @Volatile
    private var activeDohUrl: String? = null
    @Volatile
    private var connectedAtMillis: Long = 0L
    @Volatile
    private var isRootSessionActive: Boolean = false
    @Volatile
    private var activeSessionMtu: Int = OFFICIAL_MTU

    private val tokenCache = VpnTokenCache(
        ttlMs = TOKEN_CACHE_TTL_MS,
        officialTunIpv4 = OFFICIAL_TUN_IPV4,
    )

    private val isShuttingDown = AtomicBoolean(false)
    private val connectEpoch = AtomicLong(0L)
    private val lastTunWriteFailureReconnectMs = AtomicLong(0L)
    private val isReconnectingFlag = AtomicBoolean(false)
    private val reconnectGeneration = AtomicLong(0L)
    @Volatile
    private var stallWatchdog = StallWatchdogEvaluator()

    // Separate counters strictly for the real Native WebSocket channel (unpolluted by local DoH replies)
    private val nativeWsRxBytes = AtomicLong(0L)
    private val nativeWsTxBytes = AtomicLong(0L)
    private val nativeWsTxPackets = AtomicLong(0L)
    private val nativeWsSendFailures = AtomicLong(0L)
    private val icmpProbeSeq = AtomicLong(1L)

    @Volatile
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var secondaryVpnCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var secondaryKernelIfaceWatchJob: Job? = null
    private val seenKernelSecondaryIfaces = java.util.Collections.synchronizedSet(linkedSetOf<String>())
    @Volatile
    private var networkDebounceJob: Job? = null
    @Volatile
    private var linkChangeDebounceJob: Job? = null
    @Volatile
    private var networkLossGraceJob: Job? = null
    @Volatile
    private var persistentRecoveryJob: Job? = null
    private val activePhysicalNetworks = ConcurrentHashMap<Network, NetworkPresetTrigger>()
    private val activePhysicalLinkSignatures = ConcurrentHashMap<Network, String>()
    private val rejectedPhysicalNetworks: MutableSet<Network> = ConcurrentHashMap.newKeySet()
    private val promptedCaptivePortalNetworks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val activeSecondaryVpnNetworks: MutableSet<Network> = ConcurrentHashMap.newKeySet()
    private val presetSwitchGuard = NetworkPresetSwitchGuard()
    private val hadTotalPhysicalNetworkLoss = AtomicBoolean(false)
    private val lastActivePhysicalNetwork = java.util.concurrent.atomic.AtomicReference<Network?>(null)
    private val lastActivePhysicalIpv4Sig = java.util.concurrent.atomic.AtomicReference<String>("")
    private val activeAssignedTunIpv4 = java.util.concurrent.atomic.AtomicReference<String>(OFFICIAL_TUN_IPV4)
    private val recentStallReconnectCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val lastStallReconnectAtMillis = AtomicLong(0L)
    private val lastConnectedOrReconnectedAtMillis = AtomicLong(0L)
    @Volatile
    private var lastTransportType: NetworkPresetTrigger? = null
    @Volatile
    private var isStrictPrivateDnsActive: Boolean = false

    private fun refreshStrictPrivateDnsFlag(linkProperties: LinkProperties? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            isStrictPrivateDnsActive = false
            return
        }
        val lp = linkProperties ?: runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            val physNet = resolvePhysicalNetwork() ?: cm?.activeNetwork
            if (physNet != null) cm?.getLinkProperties(physNet) else null
        }.getOrNull()
        if (lp != null) {
            isStrictPrivateDnsActive = lp.isPrivateDnsActive && !lp.privateDnsServerName.isNullOrBlank()
        }
    }

    // Session-learned direct IPv4s from live Split-DNS queries for .ru / custom-direct domains
    private val learnedDirectBypassIps = java.util.Collections.synchronizedSet(linkedSetOf<String>())
    private val installedStandardDirectIps = java.util.Collections.synchronizedSet(linkedSetOf<String>())

    private fun snapshotLearnedDirectBypassIps(): Set<String> =
        synchronized(learnedDirectBypassIps) { learnedDirectBypassIps.toSet() }

    private fun replaceInstalledStandardDirectIps(ips: Set<String>) {
        synchronized(installedStandardDirectIps) {
            installedStandardDirectIps.clear()
            installedStandardDirectIps.addAll(ips)
        }
    }
    @Volatile
    private var standardTunRefreshJob: Job? = null
    private val lastStandardTunRefreshAtMillis = AtomicLong(0L)
    @Volatile
    private var activeStandardTunParams: StandardTunSessionParams? = null
    private val latestSettingsRef = java.util.concurrent.atomic.AtomicReference<VpnSettings?>(null)
    @Volatile
    private var settingsObserverJob: Job? = null
    private val screenInteractiveFlow = MutableStateFlow(true)
    private val telemetryWakeSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    @Volatile
    private var screenStateReceiver: BroadcastReceiver? = null
    private val lastWsRxAtMillis = AtomicLong(0L)
    private val lastRequestedServerId = AtomicLong(-1L)

    private data class StandardTunSessionParams(
        val server: FptnServer,
        val settings: VpnSettings,
        val effectiveMtu: Int,
        val currentTransport: NetworkPresetTrigger?,
        val clientTunIp: String,
        val dnsServer: String,
        val fallbackServerDnsIpv4: String?,
        val dnsServerIpv6: String?,
        val resolvedServerIpv4: String?,
        val allServerIpv4s: Set<String> = listOfNotNull(resolvedServerIpv4).toSet(),
        val protectedPackages: Set<String>,
        val baseDirectIpv4s: Set<String>,
        val extraVpnIpv4s: Set<String>,
        val allowOverrideRu: Boolean,
        val effectiveRegion: BypassRegion,
        val regionBypassCidrs: List<CidrBlock>,
        val permittedCustomVpnDomains: Set<String>,
        val allowIpv6Session: Boolean,
        val physicalUpstreamDnsIpv4s: List<String>,
        val physicalHostResolver: (String) -> Array<InetAddress>,
        val regionBypassCidrIndex: com.example.domain.routing.CidrIndex =
            com.example.domain.routing.CidrIndex.fromCidrs(regionBypassCidrs),
    )

    private val powerLockCoordinator by lazy {
        PowerLockCoordinator(AndroidWakeLockHandle(applicationContext, WAKE_LOCK_TAG))
    }
    private val notificationManager by lazy {
        VpnNotificationManager(
            context = applicationContext,
            statusChannelId = CHANNEL_ID,
            alertChannelId = ALERT_CHANNEL_ID,
            alertNotificationId = ALERT_NOTIFICATION_ID,
        )
    }

    private fun updateNotificationLocale(appLanguage: AppLanguage) {
        notificationManager.setAppLanguage(appLanguage)
    }

    private fun launchBoundedDnsTask(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        onOverload: () -> Unit,
        block: suspend () -> Unit,
    ) {
        val semaphore = dohInFlightSemaphore
        if (!semaphore.tryAcquire()) {
            onOverload()
            return
        }
        val released = AtomicBoolean(false)
        val releaseOnce = {
            if (released.compareAndSet(false, true)) {
                semaphore.release()
            }
        }
        try {
            val job = serviceScope.launch(dispatcher) {
                try {
                    block()
                } finally {
                    releaseOnce()
                }
            }
            job.invokeOnCompletion { releaseOnce() }
        } catch (t: Throwable) {
            releaseOnce()
            throw t
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        screenInteractiveFlow.value = com.example.core.lifecycle.AppForegroundTracker.isScreenInteractive(this)
        val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        screenInteractiveFlow.value = true
                        telemetryWakeSignal.tryEmit(Unit)
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        screenInteractiveFlow.value = false
                    }
                }
            }
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            screenStateReceiver = screenReceiver
        }
        com.example.data.remote.GeoIpDatabaseManager.initialize(applicationContext)
        serviceScope.launch(Dispatchers.IO) {
            com.example.vpn.adaway.RootAdAwayManager.ensureLoadedForService(applicationContext)
        }
        val persistedDirectIps = com.example.data.remote.GeoIpDatabaseManager.getLearnedDirectIps(applicationContext)
        if (persistedDirectIps.isNotEmpty()) {
            synchronized(learnedDirectBypassIps) {
                learnedDirectBypassIps.addAll(persistedDirectIps)
            }
        }
        val container = (application as? FptnApplication)?.container
        if (container != null) {
            settingsObserverJob?.cancel()
            settingsObserverJob = serviceScope.launch {
                var prevDirectDomains: Set<String> = emptySet()
                var prevNotifMode: com.example.domain.model.NotificationDisplayMode? = null
                var prevShowTraffic: Boolean? = null
                var prevShowLivePill: Boolean? = null
                var prevShowSpeedInLivePill: Boolean? = null
                var prevShowGraph: Boolean? = null
                var prevWatchdogEnabled: Boolean? = null
                var prevKeepaliveSec: Int? = null
                container.repository.settingsFlow.collect { updated ->
                    latestSettingsRef.set(updated)
                    val notifChanged = prevNotifMode != null && (
                        prevNotifMode != updated.notificationDisplayMode ||
                            prevShowTraffic != updated.showTrafficInNotification ||
                            prevShowLivePill != updated.showLiveActivityPill ||
                            prevShowSpeedInLivePill != updated.showSpeedInLiveActivityPill ||
                            prevShowGraph != updated.showSpeedGraph
                        )
                    val watchdogChanged = prevWatchdogEnabled != null && (
                        prevWatchdogEnabled != updated.enableStallWatchdog ||
                            prevKeepaliveSec != updated.keepaliveIntervalSec
                        )
                    prevNotifMode = updated.notificationDisplayMode
                    prevShowTraffic = updated.showTrafficInNotification
                    prevShowLivePill = updated.showLiveActivityPill
                    prevShowSpeedInLivePill = updated.showSpeedInLiveActivityPill
                    prevShowGraph = updated.showSpeedGraph
                    prevWatchdogEnabled = updated.enableStallWatchdog
                    prevKeepaliveSec = updated.keepaliveIntervalSec
                    if (notifChanged && !isShuttingDown.get()) {
                        applyLiveNotificationMode(updated)
                    }
                    if ((notifChanged || watchdogChanged) && !isShuttingDown.get()) {
                        telemetryWakeSignal.tryEmit(Unit)
                    }
                    val newlyAddedDirect = updated.customDirectDomains - prevDirectDomains
                    prevDirectDomains = updated.customDirectDomains
                    if (newlyAddedDirect.isNotEmpty() && isRootSessionActive && !isShuttingDown.get()) {
                        serviceScope.launch(Dispatchers.IO) {
                            val physNet = resolvePhysicalNetwork()
                            val resolver: (String) -> Array<InetAddress> = { host ->
                                if (physNet != null) {
                                    runCatching { physNet.getAllByName(host) }.getOrElse { InetAddress.getAllByName(host) }
                                } else {
                                    InetAddress.getAllByName(host)
                                }
                            }
                            val resolved = SmartRfRouter.resolveDomainsToIpv4sParallel(
                                domains = newlyAddedDirect,
                                includeWww = true,
                                maxDomains = 24,
                                totalTimeoutMs = 1_500L,
                                hostResolver = resolver,
                            )
                            if (resolved.isNotEmpty()) {
                                synchronized(learnedDirectBypassIps) {
                                    if (learnedDirectBypassIps.size < 384) {
                                        learnedDirectBypassIps.addAll(resolved)
                                    }
                                }
                                com.example.data.remote.GeoIpDatabaseManager.recordLearnedDirectIps(
                                    applicationContext,
                                    resolved,
                                )
                                RootShellManager.addDynamicDirectBypassIps(resolved)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                cancelDisconnectAlertNotification()
                notificationManager.cancelCaptivePortalAlert()
                stopTunnelAndService("Отключено пользователем", preserveError = false, asyncCleanup = true)
                return START_NOT_STICKY
            }
            ACTION_CAPTIVE_PORTAL_DISMISS -> {
                notificationManager.cancelCaptivePortalAlert()
                return START_STICKY
            }
            ACTION_CAPTIVE_PORTAL_DISABLE_FOREVER -> {
                notificationManager.cancelCaptivePortalAlert()
                serviceScope.launch(Dispatchers.IO) {
                    runCatching {
                        (application as FptnApplication).container.repository.updateSettings {
                            it.copy(captivePortalBypassPromptEnabled = false)
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_CAPTIVE_PORTAL_LOGIN -> {
                notificationManager.cancelCaptivePortalAlert()
                AppLogStore.info("NetWatch", "Вход в открытую сеть (Captive Portal) в обход VPN")
                stopTunnelAndService("Вход в открытую сеть (Captive Portal)", preserveError = false, asyncCleanup = true)
                runCatching {
                    val browserIntent = Intent(
                        Intent.ACTION_VIEW,
                        android.net.Uri.parse("http://connectivitycheck.gstatic.com/generate_204"),
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(browserIntent)
                }.onFailure { ex ->
                    AppLogStore.warn("NetWatch", "Не удалось открыть страницу входа Captive Portal: ${ex.message}")
                }
                return START_NOT_STICKY
            }
            ACTION_CONNECT, ACTION_RECONNECT, ACTION_SWITCH_TO_BACKUP_SERVER -> {
                val serverId = intent.getLongExtra(EXTRA_SERVER_ID, -1L)
                lastRequestedServerId.set(serverId)
                val isBackupSwitch = intent.action == ACTION_SWITCH_TO_BACKUP_SERVER
                val isServerSwitch = isBackupSwitch || intent.getBooleanExtra(EXTRA_IS_SERVER_SWITCH, false)
                val isReconnectAction = intent.action == ACTION_RECONNECT
                VpnStateHolder.dismissCriticalFailoverSuggestion()
                cancelDisconnectAlertNotification()
                if (isBackupSwitch && serverId > 0L) {
                    serviceScope.launch(Dispatchers.IO) {
                        runCatching {
                            (application as FptnApplication).container.repository.updateSettings {
                                it.copy(selectedServerId = serverId, autoSelectBestServer = false)
                            }
                        }
                    }
                }
                val currentActive = activeServer
                val canSoftReconnectInPlace = isReconnectAction &&
                    !isServerSwitch &&
                    shutdownJob?.isActive != true &&
                    !isShuttingDown.get() &&
                    tunLoop != null &&
                    currentActive != null &&
                    (serverId <= 0L || serverId == currentActive.id)

                startForegroundSafe(
                    buildNotification(
                        title = when {
                            isServerSwitch -> notificationManager.getString(R.string.vpn_notif_switching)
                            isReconnectAction -> notificationManager.getString(R.string.vpn_notif_reconnecting)
                            else -> notificationManager.getString(R.string.vpn_notif_connecting)
                        },
                        subtitle = null,
                        showReconnectAction = true,
                        reconnectServerId = serverId.takeIf { it > 0L } ?: currentActive?.id,
                    ),
                )
                if (canSoftReconnectInPlace) {
                    AppLogStore.info("VpnService", "Мгновенное переподключение из шторки без разрыва TUN…")
                    rejectedPhysicalNetworks.clear()
                    presetSwitchGuard.clear()
                    invalidateAccessTokenCache()
                    persistentRecoveryJob?.cancel()
                    persistentRecoveryJob = null
                    networkDebounceJob?.cancel()
                    linkChangeDebounceJob?.cancel()
                    networkLossGraceJob?.cancel()
                    triggerSoftReconnect("Переподключение из шторки", forceImmediate = true)
                } else {
                    rejectedPhysicalNetworks.clear()
                    presetSwitchGuard.clear()
                    beginConnect(serverId, isServerSwitch)
                }
                return START_STICKY
            }
            VpnService.SERVICE_INTERFACE -> {
                // Triggered explicitly by Android's Always-On VPN framework.
                cancelDisconnectAlertNotification()
                startForegroundSafe(
                    buildNotification(
                        notificationManager.getString(R.string.vpn_notif_auto_connecting),
                        null,
                    ),
                )
                beginConnect(lastRequestedServerId.get(), isServerSwitch = false)
                return START_STICKY
            }
            null -> {
                // Process was restarted by Android via START_STICKY (e.g. after low-memory kill or swipe):
                // seamlessly restore tunnel if user didn't explicitly disconnect.
                val cached = latestSettingsRef.get()
                if (cached == null || cached.keepAliveOnTaskRemoved || cached.enableKillSwitch) {
                    startForegroundSafe(
                        buildNotification(
                            notificationManager.getString(R.string.vpn_notif_reconnecting),
                            null,
                        ),
                    )
                    beginConnect(lastRequestedServerId.get(), isServerSwitch = false)
                    return START_STICKY
                }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
    }

    private fun beginConnect(requestedServerId: Long, isServerSwitch: Boolean = false) {
        val myEpoch = connectEpoch.incrementAndGet()
        connectJob?.cancel()
        reconnectJob?.cancel()
        persistentRecoveryJob?.cancel()
        persistentRecoveryJob = null
        isReconnectingFlag.set(false)
        dohInFlightSemaphore = Semaphore(MAX_CONCURRENT_DOH_PACKETS)
        nativeWsRxBytes.set(0L)
        nativeWsTxBytes.set(0L)
        nativeWsTxPackets.set(0L)
        nativeWsSendFailures.set(0L)

        connectJob = serviceScope.launch {
            var connectLockToken = 0L
            try {
            // Ensure AdAway filter & live DNS/SNI query log are loaded before the first tunnel packet
            runCatching { com.example.vpn.adaway.RootAdAwayManager.ensureLoadedForService(applicationContext) }
            // Wait cleanly if a prior async disconnect cleanup is still flushing iptables / fptn0
            shutdownJob?.join()
            if (!isActive || connectEpoch.get() != myEpoch) return@launch
            isShuttingDown.set(false)
            val container = (application as FptnApplication).container
            var settings = container.repository.getSettings()
            updateNotificationLocale(settings.appLanguage)
            val profiles = container.repository.getAllProfiles()
            val enabledProfiles = profiles.filter { it.enabled }
            val allServers = enabledProfiles.flatMap { it.servers }

            var targetServer: FptnServer = VpnServerSelectionPolicy.resolveTargetServer(
                allServers = allServers,
                settings = settings,
                requestedServerId = requestedServerId,
                activeServer = activeServer,
                lastRequestedServerId = lastRequestedServerId.get(),
                isServerSwitch = isServerSwitch,
                preserveLastRequested = !isServerSwitch && activeServer != null,
            ) ?: run {
                failAndStop(
                    server = null,
                    errorInfo = VpnErrorInfo(
                        title = "Нет доступных серверов",
                        details = "В списке нет активных серверов FPTN.",
                        hint = "Добавьте токен FPTN в разделе «Управление токенами».",
                    ),
                )
                return@launch
            }
            lastRequestedServerId.set(targetServer.id)

            var ownerProfile: TokenProfile = enabledProfiles.firstOrNull { it.id == targetServer.profileId }
                ?: run {
                    failAndStop(
                        server = targetServer,
                        errorInfo = VpnErrorInfo(
                            title = "Профиль токена отключён",
                            details = "Не найден активный профиль для сервера ${targetServer.displayTitle}.",
                            hint = "Включите профиль в «Управлении токенами».",
                        ),
                    )
                    return@launch
                }

            if (!FptnNativeLoader.ensureLoaded()) {
                failAndStop(
                    server = targetServer,
                    errorInfo = VpnErrorInfo(
                        title = "Нативное ядро FPTN недоступно",
                        details = FptnNativeLoader.getLastLoadError() ?: "libfptn_native_lib.so не загружена",
                        hint = "Убедитесь, что приложение установлено на поддерживаемую архитектуру (arm64-v8a / armeabi-v7a / x86_64).",
                    ),
                )
                return@launch
            }

            // Detect current physical transport and VERIFY candidate network before applying any Network Preset!
            // If an open Wi-Fi requires captive-portal login or cannot reach the server, we reject it
            // and fall back to validated Cellular without switching presets.
            val prevTransport = lastTransportType
            var candidateNet = resolvePhysicalNetwork()
            var currentTransport = detectCurrentPhysicalTransport()
            if (settings.autoSwitchPresetsByNetwork && candidateNet != null && currentTransport != null) {
                val cm = getSystemService(ConnectivityManager::class.java)
                val candCaps = runCatching { cm?.getNetworkCapabilities(candidateNet) }.getOrNull()
                val needsInitialProbe = candCaps != null &&
                    !VpnPhysicalNetworkHelper.isValidatedPhysicalCapabilities(candCaps)
                if (needsInitialProbe) {
                    val verdict = VpnPhysicalNetworkHelper.probeCandidateNetworkConnectivity(
                        context = this@FptnVpnService,
                        network = candidateNet,
                        serverHost = targetServer.host,
                        serverPort = targetServer.port,
                        timeoutMs = 2_200,
                    )
                    val lpSig = runCatching { cm?.getLinkProperties(candidateNet) }.getOrNull()
                        ?.let { extractIpv4LinkSignature(it) }.orEmpty()
                    presetSwitchGuard.recordProbeVerdict(
                        networkKey = VpnPhysicalNetworkHelper.networkKey(candidateNet),
                        linkSignature = lpSig,
                        transport = currentTransport,
                        verdict = verdict,
                    )
                    if (verdict != NetworkProbeVerdict.USABLE) {
                        rejectedPhysicalNetworks.add(candidateNet)
                        AppLogStore.warn(
                            "Preset",
                            "Сеть ${currentTransport.title} не прошла проверку при старте ($verdict) — пресет не переключаем, ищем рабочую сеть…",
                        )
                        candidateNet = resolvePhysicalNetwork()
                        currentTransport = detectCurrentPhysicalTransport()
                    }
                }
            }
            lastTransportType = currentTransport
            val sniCatalog = com.example.vpn.sni.SniAutoScanner.loadOfficialSniCatalog(applicationContext)
            val autoPresetResult = VpnPresetAutoSwitchHelper.evaluateAutoSwitch(
                currentSettings = settings,
                previousTransport = prevTransport,
                confirmedTransport = currentTransport,
                sniCatalog = sniCatalog,
                allowMatchWhenActiveMismatches = true,
            )
            if (autoPresetResult.applied && autoPresetResult.matchedPreset != null) {
                val matched = autoPresetResult.matchedPreset
                val dailySni = autoPresetResult.dailySniApplied
                settings = autoPresetResult.updatedSettings
                latestSettingsRef.set(settings)
                container.repository.updateSettings { current ->
                    current.applyPreset(matched, respectManualOverrides = true, dailySniOverride = dailySni).let { next ->
                        if (dailySni != null && !dailySni.equals(current.customSni, ignoreCase = true)) {
                            next.copy(lastDailySniRotationMillis = autoPresetResult.updatedSettings.lastDailySniRotationMillis)
                        } else {
                            next
                        }
                    }
                }
                AppLogStore.info(
                    "Preset",
                    "Автоприменение пресета «${matched.name}» для проверенной сети ${currentTransport?.title ?: ""} (ручные параметры сохранены)",
                )
            }
            // Global 24-hour regional SNI camouflage rotation (ON by default; honors manual SNI lock)
            val dailySniEval = VpnDailySniController.evaluate(
                settings = settings,
                catalog = sniCatalog,
            )
            if (dailySniEval.shouldUpdate) {
                settings = settings.copy(
                    customSni = dailySniEval.nextSni,
                    lastDailySniRotationMillis = dailySniEval.nextRotationTimestampMillis,
                )
                container.repository.updateSettings { current ->
                    if (!current.autoRotateSniDaily || ManualOverrideKey.CUSTOM_SNI in current.manualOverrides) {
                        current
                    } else {
                        current.copy(
                            customSni = dailySniEval.nextSni,
                            lastDailySniRotationMillis = dailySniEval.nextRotationTimestampMillis,
                        )
                    }
                }
                if (dailySniEval.rotatedSniValue) {
                    AppLogStore.info("SNI", "Автосмена SNI каждые 24ч (${settings.bypassRegion.title}): ${dailySniEval.nextSni}")
                }
            }

            val previousServer = activeServer
            val switchingActiveNode = isServerSwitch || (previousServer != null && previousServer.id != targetServer.id)

            // Cleanly tear down any prior active session (e.g. seamless server switch while VPN is active!)
            telemetryJob?.cancel()
            telemetryJob = null
            activeSessionGeneration.incrementAndGet()
            activeNativeWsRef.getAndSet(null)?.let { oldWs -> releaseNativeWsAsync(oldWs) }
            multiServerManager?.close()
            multiServerManager = null
            dohResolver?.close()
            dohResolver = null
            val hadRootSession = isRootSessionActive || RootShellManager.areRulesActive.value
            if (hadRootSession) {
                runCatching { AdaptiveRootBoostController.stop() }
                if (!settings.useRootMode && VpnHotspotManager.state.value.isSharingActive) {
                    runCatching { VpnHotspotManager.stopVpnSharingSynchronously() }
                }
                bindProcessToPhysicalNetworkSafe(null)
                RootShellManager.cleanupRulesOnlySynchronously()
                isRootSessionActive = false
            }
            tunLoop?.stop()
            tunLoop = null
            if (hadRootSession) {
                RootShellManager.cleanupTunOnlySynchronously()
            }

            // Zero-spam Root check: reuse live cached libsu root shell if already verified!
            // Only invoke fresh `su -c id` when Root hasn't been confirmed yet (eliminates Magisk toast spam & 3s delay).
            val needsRootCheck = settings.useRootMode || settings.bypassRegion == BypassRegion.NONE
            val liveRootGranted = if (needsRootCheck) {
                RootShellManager.isCachedRootSessionAlive() || RootShellManager.verifyRootNow()
            } else {
                RootShellManager.isRootAvailable.value
            }

            // 507 protected RU apps remain strictly locked even with Root.
            // Disabling .ru / .рф / .su TLD & GeoIP direct bypass (BypassRegion.NONE) is allowed ONLY with live Root.
            val effectiveSanitizedRegion = BypassRegion.sanitize(
                settings.bypassRegion,
                allowRootNone = liveRootGranted,
            )
            if (settings.unlockProtectedRuWithRoot || effectiveSanitizedRegion != settings.bypassRegion) {
                settings = settings.copy(
                    unlockProtectedRuWithRoot = false,
                    smartRfRouting = effectiveSanitizedRegion != BypassRegion.NONE,
                    bypassRegion = effectiveSanitizedRegion,
                )
                container.repository.updateSettings {
                    it.copy(
                        unlockProtectedRuWithRoot = false,
                        smartRfRouting = effectiveSanitizedRegion != BypassRegion.NONE,
                        bypassRegion = effectiveSanitizedRegion,
                    )
                }
            }

            if (!liveRootGranted && settings.useRootMode) {
                AppLogStore.warn(
                    "RootMode",
                    "Root не подтверждён (отозван в Magisk/KernelSU) - отключаем Root Stealth и возвращаемся к стандартному VPN",
                )
                settings = settings.copy(
                    useRootMode = false,
                    unlockProtectedRuWithRoot = false,
                    smartRfRouting = true,
                    bypassRegion = BypassRegion.sanitize(settings.bypassRegion, allowRootNone = false),
                )
                container.repository.updateSettings {
                    it.copy(
                        useRootMode = false,
                        unlockProtectedRuWithRoot = false,
                        smartRfRouting = true,
                        bypassRegion = BypassRegion.sanitize(it.bypassRegion, allowRootNone = false),
                    )
                }
            }

            val rootTunName = SafeRootRulePlanner.sanitizeTunName(settings.rootTunInterfaceName)
            if (settings.useRootMode && liveRootGranted) {
                val hasResidualRootState = RootShellManager.areRulesActive.value ||
                    java.io.File("/sys/class/net/$rootTunName").exists() ||
                    java.io.File("/sys/class/net/${RootShellManager.currentActiveTunName()}").exists()
                if (hasResidualRootState) {
                    RootShellManager.cleanupRulesSynchronously(rootTunName)
                }
            }

            var sniHost = settings.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
            var censorshipStrategy = settings.effectiveCensorshipStrategyName()
            val connectionStrategy = settings.slidingTunnelMode.nativeStrategyName
            val rawMtu = settings.tunMtu.coerceIn(1280, 1500)
            // Official FPTN server default MTU_SIZE is 1400 (1360 on LTE/5G CGNAT avoids PMTUD blackholing on YouTube/QUIC).
            // Auto-clamp non-manual MTU so existing v2.2 users with 1500 heal automatically without manual intervention.
            val effectiveMtu = if (ManualOverrideKey.TUN_MTU in settings.manualOverrides) {
                rawMtu
            } else if (currentTransport == NetworkPresetTrigger.MOBILE) {
                minOf(rawMtu, 1360)
            } else {
                minOf(rawMtu, OFFICIAL_MTU)
            }
            activeSessionMtu = effectiveMtu
            val allowIpv6Session = settings.allowIpv6
            val baseHandshakeTimeout = settings.handshakeTimeoutSec.coerceIn(4, 20)
            val handshakeTimeout = if (currentTransport == NetworkPresetTrigger.MOBILE) {
                baseHandshakeTimeout.coerceAtLeast(10)
            } else {
                baseHandshakeTimeout
            }
            val wsTimeout = settings.wsOpenTimeoutSec.coerceIn(5, 30).toLong()

            fun emitProgressStage(stage: String) {
                if (switchingActiveNode) {
                    VpnStateHolder.updateState(
                        VpnConnectionState.SwitchingServer(
                            fromServer = previousServer,
                            toServer = targetServer,
                            stage = stage,
                        ),
                    )
                    if (previousServer != null) {
                        val arrowTitle = VpnNotificationManager.formatServerSwitchArrowTitle(previousServer, targetServer)
                        runCatching {
                            getSystemService(NotificationManager::class.java)?.notify(
                                NOTIFICATION_ID,
                                buildNotification(
                                    title = arrowTitle,
                                    subtitle = stage,
                                    showReconnectAction = false,
                                    reconnectServerId = targetServer.id,
                                ),
                            )
                        }
                    }
                } else {
                    VpnStateHolder.updateState(VpnConnectionState.Connecting(targetServer, stage))
                }
            }

            emitProgressStage(
                if (switchingActiveNode) {
                    "Переключение на ${targetServer.cleanName} ($censorshipStrategy • $sniHost)…"
                } else {
                    "Авторизация BoringSSL ($censorshipStrategy • SNI $sniHost)…"
                },
            )
            AppLogStore.info(
                "VpnService",
                "Подключение (native 1.3.28.0) к ${targetServer.cleanDisplayTitle} (${targetServer.endpoint}) | strategy=$censorshipStrategy | tunnel=$connectionStrategy | SNI=$sniHost | MTU=$effectiveMtu | DNS=${settings.dnsMode.shortTitle}",
            )

            // Fast client-side network check: if offline or only behind a captive portal,
            // park cleanly in WaitingForNetwork (auto-connecting when internet returns) instead of dying!
            if (!hasActivePhysicalNetwork()) {
                if (settings.reconnectOnFailure) {
                    activeServer = targetServer
                    activeOwnerProfile = ownerProfile
                    registerNetworkWatcher()
                    enterWaitingForNetwork(
                        server = targetServer,
                        reason = "Нет рабочего интернета — подключимся автоматически…",
                        startRecoveryLoop = true,
                    )
                } else {
                    failAndStop(
                        server = targetServer,
                        errorInfo = VpnErrorInfo(
                            title = "Нет доступа к сети на устройстве",
                            details = "Wi-Fi и мобильная передача данных недоступны при подключении к ${targetServer.endpoint}.",
                            hint = "Включите интернет на устройстве (Wi-Fi или 4G/5G) и повторите подключение.",
                        ),
                    )
                }
                return@launch
            }

            // Resolve mutually exclusive DNS strategy for this session:
            // - AUTO_VPN: internal server DNS IPv4/IPv6 returned by /api/v1/dns.
            // - ADBLOCK_DNS: AdGuard UDP:53 (94.140.14.14 / 94.140.15.15) routed strictly inside the tunnel.
            // - CUSTOM_IPV4: user-configured primary/secondary IPv4 DNS routed /32 inside the tunnel.
            // - SMART_DNS_DOH: uses internal server DNS on TUN so Private DNS does not bypass via DoT:853,
            //   while UDP:53 queries are intercepted in-tunnel and forwarded over DoH.
            val parsedSmartDns = when (settings.dnsMode) {
                DnsMode.SMART_DNS_DOH -> {
                    val targetUrl = settings.customDnsUrl.ifBlank { VpnSettings.DEFAULT_SMART_DNS_URL }
                    DnsEndpointParser.parse(targetUrl).getOrNull()
                }
                DnsMode.AUTO_VPN, DnsMode.ADBLOCK_DNS, DnsMode.CUSTOM_IPV4 -> null
            }
            val dohUrl = if (parsedSmartDns?.type != com.example.domain.dns.DnsEndpointType.IPV4) {
                parsedSmartDns?.dohUrl
            } else {
                null
            }
            val matchingSavedDns = if (settings.dnsMode == DnsMode.SMART_DNS_DOH) {
                settings.savedDnsEntries.firstOrNull {
                    it.urlOrHost.equals(settings.customDnsUrl, ignoreCase = true)
                }
            } else {
                null
            }
            val dohBootstrapIpv4 = if (settings.dnsMode == DnsMode.SMART_DNS_DOH) {
                matchingSavedDns?.fallbackIpv4 ?: parsedSmartDns?.ipv4Fallback
            } else {
                null
            }
            val fallbackDnsIpv4 = when (settings.dnsMode) {
                DnsMode.AUTO_VPN -> "1.1.1.1"
                DnsMode.ADBLOCK_DNS -> VpnSettings.ADGUARD_IPV4
                DnsMode.CUSTOM_IPV4 -> settings.dnsPrimary.ifBlank { "1.1.1.1" }
                DnsMode.SMART_DNS_DOH -> if (parsedSmartDns?.type == com.example.domain.dns.DnsEndpointType.IPV4) {
                    parsedSmartDns.host
                } else {
                    "1.1.1.1"
                }
            }

            // Acquire generation-scoped partial WakeLock during handshake/connect
            connectLockToken = powerLockCoordinator.acquire(12_000L)

            val useStealthRoot = settings.useRootMode && liveRootGranted
            val needsServerDns = settings.dnsMode == DnsMode.AUTO_VPN || settings.dnsMode == DnsMode.SMART_DNS_DOH

            // Fast parallel connect pipeline:
            // Run physical network resolution, protected RU apps lookup (cached), GeoIP CIDR slicing,
            // custom domain pre-resolution, AND (in Root Stealth mode) /dev/tun opening IN PARALLEL
            // with BoringSSL HTTPS login so total connect latency drops by 50-70%
            val physicalNetwork = resolvePhysicalNetwork()
            val physicalUpstreamDnsIpv4s = resolvePhysicalDnsIpv4s(physicalNetwork)
            val physicalHostResolver: (String) -> Array<InetAddress> = { host ->
                if (physicalNetwork != null) {
                    runCatching { physicalNetwork.getAllByName(host) }.getOrElse { InetAddress.getAllByName(host) }
                } else {
                    InetAddress.getAllByName(host)
                }
            }
            val allowRootBypassDisable = liveRootGranted && settings.bypassRegion == BypassRegion.NONE
            val effectiveRegion = SmartRfRouter.effectiveRegion(
                smartRfEnabled = !allowRootBypassDisable,
                bypassRegion = settings.bypassRegion,
                allowOverrideRu = allowRootBypassDisable,
            )
            TunnelDohResolver.clearDirectSplitDnsCache()
            val kernelGeoRouteBudget = when {
                useStealthRoot -> 8192
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> 1800
                else -> 240
            }
            val permittedCustomVpnDomains = if (effectiveRegion == BypassRegion.NONE) {
                settings.customVpnDomains
            } else {
                settings.customVpnDomains.filterNot {
                    SmartRfRouter.isProtectedDomainForVpnOverride(it, effectiveRegion)
                }.toSet()
            }

            // Launch local routing prep asynchronously while login runs
            val protectedPackagesDeferred = serviceScope.async(Dispatchers.IO) {
                if (targetServer.isCensoredZone) {
                    emptySet()
                } else {
                    ProtectedRuApps.resolveProtectedPackagesOnDevice(this@FptnVpnService)
                }
            }
            val regionCidrsDeferred = serviceScope.async(Dispatchers.IO) {
                if (effectiveRegion == BypassRegion.NONE) {
                    emptyList()
                } else {
                    SmartRfRouter.kernelBypassCidrsForRegion(effectiveRegion, maxRoutes = kernelGeoRouteBudget)
                }
            }
            val customDirectIpsDeferred = serviceScope.async(Dispatchers.IO) {
                val directDomainsToPreResolve = linkedSetOf<String>().apply {
                    addAll(settings.customDirectDomains)
                    if (effectiveRegion != BypassRegion.NONE) {
                        addAll(SmartRfRouter.mandatoryMeshAndGovDirectDomains)
                    }
                }
                if (directDomainsToPreResolve.isNotEmpty()) {
                    SmartRfRouter.resolveDomainsToIpv4sParallel(
                        domains = directDomainsToPreResolve,
                        includeWww = true,
                        maxDomains = 36,
                        totalTimeoutMs = 450L,
                        hostResolver = physicalHostResolver,
                    )
                } else {
                    emptySet()
                }
            }
            val customVpnIpsDeferred = serviceScope.async(Dispatchers.IO) {
                if (permittedCustomVpnDomains.isNotEmpty()) {
                    SmartRfRouter.resolveDomainsToIpv4sParallel(
                        domains = permittedCustomVpnDomains,
                        includeWww = true,
                        maxDomains = 24,
                        totalTimeoutMs = 350L,
                        hostResolver = physicalHostResolver,
                    )
                } else {
                    emptySet()
                }
            }
            val preOpenedStealthTunDeferred = if (useStealthRoot) {
                serviceScope.async(Dispatchers.IO) {
                    RootStealthTunOpener.openStealthTun(
                        context = this@FptnVpnService,
                        appUid = Process.myUid(),
                        tunName = rootTunName,
                        clientIpv4 = OFFICIAL_TUN_IPV4,
                        mtu = effectiveMtu,
                    )
                }
            } else {
                null
            }

            fun cancelAndCleanPreOpenedTun() {
                protectedPackagesDeferred.cancel()
                regionCidrsDeferred.cancel()
                customDirectIpsDeferred.cancel()
                customVpnIpsDeferred.cancel()
                preOpenedStealthTunDeferred?.let { deferred ->
                    serviceScope.launch(Dispatchers.IO) {
                        val opened = runCatching { withTimeoutOrNull(1_500L) { deferred.await() }?.getOrNull() }.getOrNull()
                        if (opened != null) {
                            runCatching { opened.close() }
                            RootShellManager.cleanupTunOnlySynchronously(rootTunName)
                        }
                    }
                }
            }

            // Fast-path: reuse fresh JWT + server DNS cached within last 8 min for exact (server, SNI, strategy)
            var usedCachedLogin = false
            val cachedFastLogin = getReusableLoginResult(
                serverId = targetServer.id,
                sni = sniHost,
                strategy = censorshipStrategy,
                fallbackDnsIpv4 = fallbackDnsIpv4,
                needsServerDns = needsServerDns,
            )
            var handshake: Result<NativeLoginResult> = if (cachedFastLogin != null) {
                usedCachedLogin = true
                AppLogStore.info("VpnService", "Мгновенный старт по кэшированному access_token (пропуск /api/v1/login)")
                Result.success(cachedFastLogin)
            } else {
                // Authenticate via native HTTPS (and fetch /api/v1/dns ONLY when server DNS is actually needed)
                performNativeLoginWithSelfHealing(
                    server = targetServer,
                    ownerProfile = ownerProfile,
                    initialSni = sniHost,
                    initialStrategy = censorshipStrategy,
                    settings = settings,
                    fallbackDnsIpv4 = fallbackDnsIpv4,
                    preferServerDns = needsServerDns,
                    timeoutSec = handshakeTimeout,
                    onStageUpdate = { stage -> emitProgressStage(stage) },
                )
            }
            if (handshake.isFailure && !isShuttingDown.get()) {
                val firstEx = handshake.exceptionOrNull() as? FptnConnectionException
                val isFatalAuth = VpnErrorClassifier.isFatalAuthError(firstEx?.nativeCode ?: -1)
                val isCriticalUnreachable = VpnErrorClassifier.shouldAutoFailoverServer(
                    code = firstEx?.nativeCode ?: -1,
                    errorMessage = firstEx?.rawError ?: firstEx?.errorInfo?.details,
                )
                val backupCandidates = if (isCriticalUnreachable && hasActivePhysicalNetwork()) {
                    allServers
                        .filter { it.id != targetServer.id }
                        .sortedBy { it.pingMs ?: Int.MAX_VALUE }
                        .take(2)
                } else {
                    emptyList()
                }
                if (!isFatalAuth && settings.canAutoFailoverOnCriticalOutage() && backupCandidates.isNotEmpty()) {
                    for (backupSrv in backupCandidates) {
                        if (!isActive || isShuttingDown.get()) break
                        val backupOwner = enabledProfiles.firstOrNull { it.id == backupSrv.profileId } ?: continue
                        emitProgressStage("Узел недоступен — автопереход на ${backupSrv.cleanName}…")
                        AppLogStore.warn(
                            "Failover",
                            "Критический сбой ${targetServer.cleanName} (${firstEx?.nativeCode ?: -1}) — автопереход на ${backupSrv.cleanName} (${backupSrv.endpoint})",
                        )
                        val backupHandshake = performNativeLoginWithSelfHealing(
                            server = backupSrv,
                            ownerProfile = backupOwner,
                            initialSni = sniHost,
                            initialStrategy = censorshipStrategy,
                            settings = settings,
                            fallbackDnsIpv4 = fallbackDnsIpv4,
                            preferServerDns = needsServerDns,
                            timeoutSec = handshakeTimeout.coerceAtMost(7),
                            onStageUpdate = { stage -> emitProgressStage(stage) },
                        )
                        if (backupHandshake.isSuccess) {
                            targetServer = backupSrv
                            ownerProfile = backupOwner
                            lastRequestedServerId.set(backupSrv.id)
                            handshake = backupHandshake
                            break
                        }
                    }
                } else if (!isFatalAuth && backupCandidates.isNotEmpty() && !settings.reconnectOnFailure) {
                    // Server sovereignty: NEVER switch automatically when autoFailoverServer is OFF
                    // and do not nag during automatic reconnect retries on the user's chosen server.
                    val suggested = backupCandidates.first()
                    VpnStateHolder.postCriticalFailoverSuggestion(
                        com.example.domain.model.CriticalFailoverSuggestion(
                            failedServer = targetServer,
                            suggestedServer = suggested,
                            reason = firstEx?.errorInfo?.title ?: "Сервер не отвечает",
                        ),
                    )
                }

                // Honor `reconnectOnFailure` + `maxReconnectAttempts` right on initial connect too!
                // Never give up permanently on attempt #1 for transient network / TLS / timeout errors.
                if (handshake.isFailure && !isFatalAuth && settings.reconnectOnFailure && !isShuttingDown.get()) {
                    val maxAttempts = settings.maxReconnectAttempts.coerceIn(3, 50)
                    val baseDelayMs = settings.reconnectDelaySec.coerceIn(1, 10) * 1000L
                    for (attempt in 2..maxAttempts) {
                        if (!isActive || isShuttingDown.get()) break
                        if (!hasActivePhysicalNetwork()) {
                            cancelAndCleanPreOpenedTun()
                            activeServer = targetServer
                            activeOwnerProfile = ownerProfile
                            registerNetworkWatcher()
                            enterWaitingForNetwork(
                                server = targetServer,
                                reason = "Нет рабочей сети — ждём восстановления…",
                                startRecoveryLoop = true,
                            )
                            return@launch
                        }
                        val attemptSni = if (settings.autoRotateSniOnFail && attempt >= 3) {
                            val altPool = (settings.bypassRegion.recommendedSnis + listOf("ads.x5.ru", "ya.ru", "vk.com", "ozon.ru", "gosuslugi.ru"))
                                .map { it.trim().lowercase() }
                                .filter { it.isNotEmpty() && !it.equals(sniHost, ignoreCase = true) }
                                .distinct()
                            if (altPool.isNotEmpty()) altPool[(attempt - 3) % altPool.size] else sniHost
                        } else {
                            sniHost
                        }
                        VpnStateHolder.updateState(
                            VpnConnectionState.Reconnecting(
                                server = targetServer,
                                attempt = attempt,
                                maxAttempts = maxAttempts,
                                reason = "Повтор подключения к ${targetServer.cleanName}",
                            ),
                        )
                        getSystemService(NotificationManager::class.java)?.notify(
                            NOTIFICATION_ID,
                            buildNotification(
                                title = notificationManager.getString(
                                    R.string.vpn_notif_reconnecting_attempt,
                                    attempt,
                                    maxAttempts,
                                ),
                                subtitle = targetServer.cleanName,
                                showReconnectAction = true,
                                reconnectServerId = targetServer.id,
                            ),
                        )
                        AppLogStore.info(
                            "Reconnect",
                            "Автоповтор старта $attempt/$maxAttempts -> ${targetServer.endpoint} | $censorshipStrategy | SNI=$attemptSni",
                        )
                        val backoffMs = (baseDelayMs + (attempt - 2) * 900L).coerceAtMost(7_000L)
                        delay(backoffMs)
                        if (!isActive || isShuttingDown.get()) break
                        val retryHandshake = performNativeLoginWithSelfHealing(
                            server = targetServer,
                            ownerProfile = ownerProfile,
                            initialSni = attemptSni,
                            initialStrategy = censorshipStrategy,
                            settings = settings,
                            fallbackDnsIpv4 = fallbackDnsIpv4,
                            preferServerDns = needsServerDns,
                            timeoutSec = handshakeTimeout,
                            onStageUpdate = { stage -> emitProgressStage(stage) },
                        )
                        if (retryHandshake.isSuccess) {
                            handshake = retryHandshake
                            break
                        }
                        val retryEx = retryHandshake.exceptionOrNull() as? FptnConnectionException
                        handshake = retryHandshake
                        if (VpnErrorClassifier.isFatalAuthError(retryEx?.nativeCode ?: -1)) {
                            break
                        }
                    }
                }
            }
            if (handshake.isFailure) {
                cancelAndCleanPreOpenedTun()
                val fptnEx = handshake.exceptionOrNull() as? FptnConnectionException
                val isFatalAuth = VpnErrorClassifier.isFatalAuthError(fptnEx?.nativeCode ?: -1)
                val errInfo = fptnEx?.errorInfo
                    ?: VpnErrorInfo(
                        title = "Сбой авторизации",
                        details = handshake.exceptionOrNull()?.message ?: "Неизвестная ошибка",
                        hint = "Попробуйте «Автоподбор SNI» или выберите другой сервер.",
                    )
                val suggestedBackup = allServers
                    .filter { it.id != targetServer.id }
                    .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
                if (!isFatalAuth && settings.reconnectOnFailure && !isShuttingDown.get()) {
                    activeServer = targetServer
                    activeOwnerProfile = ownerProfile
                    registerNetworkWatcher()
                    enterWaitingForNetwork(
                        server = targetServer,
                        reason = "${errInfo.title} — автоповтор при появлении связи…",
                        startRecoveryLoop = true,
                    )
                } else {
                    failAndStop(targetServer, errInfo, suggestedBackupServer = suggestedBackup)
                }
                return@launch
            }
            var loginResult = handshake.getOrThrow()

            // Effective primary DNS IPv4 configured on TUN / Root NAT:
            // - AUTO_VPN: FPTN server internal DNS (e.g. 172.20.0.1)
            // - ADBLOCK_DNS: AdGuard 94.140.14.14 inside the VPN tunnel
            // - CUSTOM_IPV4: user-provided primary IPv4 inside the tunnel (with server DNS as fallback)
            // - SMART_DNS_DOH: plain IPv4 if configured, otherwise internal FPTN server DNS
            //   (private IP avoids Android Private DNS bypassing UDP:53 via DoT TCP:853)
            val effectiveSessionDnsIpv4 = when (settings.dnsMode) {
                DnsMode.AUTO_VPN -> loginResult.dnsIpv4
                DnsMode.ADBLOCK_DNS -> VpnSettings.ADGUARD_IPV4
                DnsMode.CUSTOM_IPV4 -> FptnProtocolClient.resolveSafeDns(
                    settings.dnsPrimary.ifBlank { loginResult.dnsIpv4 },
                    OFFICIAL_TUN_IPV4,
                )
                DnsMode.SMART_DNS_DOH -> if (parsedSmartDns?.type == com.example.domain.dns.DnsEndpointType.IPV4) {
                    FptnProtocolClient.resolveSafeDns(parsedSmartDns.host, OFFICIAL_TUN_IPV4)
                } else {
                    loginResult.dnsIpv4
                }
            }
            val effectiveSessionDnsIpv6 = when (settings.dnsMode) {
                DnsMode.AUTO_VPN -> loginResult.dnsIpv6
                DnsMode.ADBLOCK_DNS -> "2a10:50c0::ad1:ff"
                DnsMode.CUSTOM_IPV4, DnsMode.SMART_DNS_DOH -> null
            }
            if (loginResult.usedSni != sniHost || loginResult.usedStrategy != censorshipStrategy) {
                sniHost = loginResult.usedSni
                censorshipStrategy = loginResult.usedStrategy
                AppLogStore.info(
                    "SelfHeal",
                    "Авто-восстановление после сбоя TLS: стратегия=$censorshipStrategy, SNI=$sniHost",
                )
                container.repository.updateSettings { cur ->
                    // Never silently overwrite SNI/bypass inside DataStore while a preset is active!
                    if (cur.activePresetId != null) return@updateSettings cur
                    val allowSniPersist = ManualOverrideKey.CUSTOM_SNI !in cur.manualOverrides
                    val allowBypassPersist = ManualOverrideKey.BYPASS_METHOD !in cur.manualOverrides
                    val nextMethod = if (censorshipStrategy.equals("OBFUSCATION", ignoreCase = true)) {
                        BypassMethod.TLS_OBFUSCATION
                    } else {
                        BypassMethod.SNI_REALITY
                    }
                    val nextSpoof = if (censorshipStrategy.equals("SNI", ignoreCase = true)) {
                        SniSpoofingMode.SNI
                    } else {
                        cur.sniSpoofingMode
                    }
                    cur.copy(
                        customSni = if (allowSniPersist) sniHost else cur.customSni,
                        bypassMethod = if (allowBypassPersist) nextMethod else cur.bypassMethod,
                        sniSpoofingMode = if (allowBypassPersist) nextSpoof else cur.sniSpoofingMode,
                    )
                }
            }

            if (!isActive || isShuttingDown.get()) {
                cancelAndCleanPreOpenedTun()
                return@launch
            }

            // RU protection is permanently locked even with Root to keep FPTN servers safe.
            val rootUnlockRu = false
            emitProgressStage(
                if (useStealthRoot) {
                    "Запуск Root-туннеля ($rootTunName)…"
                } else {
                    "Настройка TUN, маршрутов и запуск туннеля…"
                },
            )

            // STEP 2: Collect parallel prep results (already hot/complete!)
            val allResolvedServerIpv4s = runCatching {
                physicalHostResolver(targetServer.host)
                    .filterIsInstance<Inet4Address>()
                    .mapNotNull { it.hostAddress?.trim() }
                    .distinct()
            }.getOrDefault(emptyList())
            val resolvedServerIpv4 = allResolvedServerIpv4s.firstOrNull()
                ?: SmartRfRouter.resolveHostToIpv4(targetServer.host)
            val extraServerIpv4s = allResolvedServerIpv4s.drop(1)
            val protectedPackagesOnDevice = if (targetServer.isCensoredZone) {
                emptySet()
            } else {
                protectedPackagesDeferred.await()
            }
            val regionBypassCidrs = regionCidrsDeferred.await()
            // Background non-blocking GeoIP auto-update check (never delays VPN connect!)
            if (settings.geoIpAutoUpdateEnabled && effectiveRegion != BypassRegion.NONE) {
                serviceScope.launch(Dispatchers.IO) {
                    runCatching {
                        com.example.data.remote.GeoIpDatabaseManager.autoUpdateIfDue(
                            context = applicationContext,
                            activeRegion = effectiveRegion,
                            autoUpdateEnabled = settings.geoIpAutoUpdateEnabled,
                            intervalDays = settings.geoIpUpdateIntervalDays,
                        )
                    }
                }
            }
            val preResolvedCustomDirectIpv4s = customDirectIpsDeferred.await()
            val persistedDirectIps = com.example.data.remote.GeoIpDatabaseManager.getLearnedDirectIps(applicationContext)
            val extraDirectIpv4s = buildSet {
                addAll(extraServerIpv4s)
                addAll(preResolvedCustomDirectIpv4s)
                addAll(persistedDirectIps)
                addAll(snapshotLearnedDirectBypassIps())
            }
            val extraVpnIpv4s = customVpnIpsDeferred.await()
            AppLogStore.info(
                "AppExclusion",
                "Защита РФ-приложений активна (закреплена постоянно): исключено ${protectedPackagesOnDevice.size} пакетов (база ${ProtectedRuApps.getRuleCount(this@FptnVpnService)} правил)",
            )
            AppLogStore.info(
                "Routing",
                "Маршрутизация сайтов: регион=${effectiveRegion.title}, GeoIP=${regionBypassCidrs.size}/${SmartRfRouter.exactCidrCountForRegion(effectiveRegion)} подсетей, напрямую=${extraDirectIpv4s.size} IP, через VPN=${extraVpnIpv4s.size} IP, Split-DNS=${physicalUpstreamDnsIpv4s.joinToString(",")}",
            )

            val tunFd: ParcelFileDescriptor?
            if (useStealthRoot) {
                if (!isActive || isShuttingDown.get()) {
                    cancelAndCleanPreOpenedTun()
                    return@launch
                }
                val stealthResult = preOpenedStealthTunDeferred?.await()
                    ?: RootStealthTunOpener.openStealthTun(
                        context = this@FptnVpnService,
                        appUid = Process.myUid(),
                        tunName = rootTunName,
                        clientIpv4 = OFFICIAL_TUN_IPV4,
                        mtu = effectiveMtu,
                    )
                if (stealthResult.isFailure) {
                    if (!isActive || isShuttingDown.get()) return@launch
                    failAndStop(
                        server = targetServer,
                        errorInfo = VpnErrorInfo(
                            title = "Ошибка Root-туннеля ($rootTunName)",
                            details = stealthResult.exceptionOrNull()?.message ?: "Не удалось открыть /dev/tun",
                            hint = "Проверьте права Root в Magisk/KernelSU (не в DenyList) или отключите Root-режим для стандартного VpnService.",
                        ),
                    )
                    return@launch
                }
                val openedFd = stealthResult.getOrThrow()
                // Critical race guard: if user pressed Disconnect while openStealthTun was running,
                // close the freshly opened FD & tear down kernel TUN immediately so nothing leaks!
                if (!isActive || isShuttingDown.get()) {
                    runCatching { openedFd.close() }
                    RootShellManager.cleanupTunOnlySynchronously(rootTunName)
                    return@launch
                }
                isRootSessionActive = true
                tunFd = openedFd
            } else {
                isRootSessionActive = false
                bindProcessToPhysicalNetworkSafe(null)
                tunFd = establishTunInterface(
                    server = targetServer,
                    settings = settings,
                    effectiveMtu = effectiveMtu,
                    currentTransport = currentTransport,
                    clientTunIp = OFFICIAL_TUN_IPV4,
                    dnsServer = effectiveSessionDnsIpv4,
                    fallbackServerDnsIpv4 = loginResult.dnsIpv4,
                    dnsServerIpv6 = effectiveSessionDnsIpv6,
                    resolvedServerIpv4 = resolvedServerIpv4,
                    protectedPackages = protectedPackagesOnDevice,
                    extraDirectIpv4s = extraDirectIpv4s,
                    extraVpnIpv4s = extraVpnIpv4s,
                    allowOverrideRu = allowRootBypassDisable,
                    precomputedRegionBypassCidrs = regionBypassCidrs,
                )
            }

            if (tunFd == null) {
                failAndStop(
                    server = targetServer,
                    errorInfo = VpnErrorInfo(
                        title = "Нет системного VPN-разрешения",
                        details = "Android не позволил создать виртуальный TUN-интерфейс (Builder.establish вернул null).",
                        hint = "Подтвердите системный запрос VPN в диалоге Android или в разделе «Разрешения».",
                    ),
                )
                return@launch
            }

            if (!isRootSessionActive) {
                runCatching { setUnderlyingNetworks(null) }
            }

            // STEP 3: Optional in-tunnel Smart DNS (DoH) active strictly inside active VPN
            dohResolver?.close()
            dohResolver = dohUrl?.let { url ->
                AppLogStore.info(
                    "SmartDNS",
                    "Внутритуннельный Smart DNS (DoH) активен: $url${dohBootstrapIpv4?.let { " (bootstrap $it)" }.orEmpty()}",
                )
                TunnelDohResolver(
                    dohUrl = url,
                    protectSocket = { socket ->
                        if (isRootSessionActive) {
                            bindSocketToPhysicalNetwork(socket)
                            true
                        } else {
                            protect(socket)
                        }
                    },
                    bootstrapIpv4 = dohBootstrapIpv4,
                    blockAaaa = !allowIpv6Session,
                )
            }

            // STEP 4: Wire TUN packet loop <-> Official Native WebSocket Engine
            val sessionParams = StandardTunSessionParams(
                server = targetServer,
                settings = settings,
                effectiveMtu = effectiveMtu,
                currentTransport = currentTransport,
                clientTunIp = OFFICIAL_TUN_IPV4,
                dnsServer = effectiveSessionDnsIpv4,
                fallbackServerDnsIpv4 = loginResult.dnsIpv4,
                dnsServerIpv6 = effectiveSessionDnsIpv6,
                resolvedServerIpv4 = resolvedServerIpv4,
                allServerIpv4s = allResolvedServerIpv4s.toSet(),
                protectedPackages = protectedPackagesOnDevice,
                baseDirectIpv4s = preResolvedCustomDirectIpv4s,
                extraVpnIpv4s = extraVpnIpv4s,
                allowOverrideRu = allowRootBypassDisable,
                effectiveRegion = effectiveRegion,
                regionBypassCidrs = regionBypassCidrs,
                permittedCustomVpnDomains = permittedCustomVpnDomains,
                allowIpv6Session = allowIpv6Session,
                physicalUpstreamDnsIpv4s = physicalUpstreamDnsIpv4s,
                physicalHostResolver = physicalHostResolver,
            )
            activeStandardTunParams = if (isRootSessionActive) null else sessionParams
            replaceInstalledStandardDirectIps(extraDirectIpv4s)
            val loop = createConfiguredTunLoop(tunFd = tunFd, params = sessionParams)
            tunLoop = loop

            activeServer = targetServer
            activeOwnerProfile = ownerProfile
            activeServerDnsIpv4 = effectiveSessionDnsIpv4
            activeInternalServerDnsIpv4 = loginResult.dnsIpv4
            activeDohUrl = dohUrl
            if (!usedCachedLogin) {
                cacheAccessToken(
                    token = loginResult.accessToken,
                    serverId = targetServer.id,
                    sni = sniHost,
                    strategy = censorshipStrategy,
                    dnsIpv4 = loginResult.dnsIpv4,
                    dnsIpv6 = loginResult.dnsIpv6,
                )
            }
            connectedAtMillis = System.currentTimeMillis()
            lastConnectedOrReconnectedAtMillis.set(connectedAtMillis)
            stallWatchdog = createWatchdogForSettings(settings, currentTransport)

            // STEP 5: Open initial Native WebSocket with automatic strategy fallback (Reality -> SNI -> OBFUSCATION)
            var openRes = openNativeWebSocketWithFallback(
                server = targetServer,
                accessToken = loginResult.accessToken,
                sniHost = sniHost,
                initialStrategy = censorshipStrategy,
                connectionStrategy = connectionStrategy,
                settings = settings,
                loop = loop,
                openTimeoutSec = if (usedCachedLogin) wsTimeout.coerceAtMost(8L) else wsTimeout,
                onStageUpdate = { stage -> emitProgressStage(stage) },
            )
            // If fast cached token was rejected/expired by server, seamlessly refresh JWT once and reopen WebSocket!
            if (openRes.isFailure && usedCachedLogin && !isShuttingDown.get()) {
                AppLogStore.info("VpnService", "Кэшированный access_token истёк - обновляем авторизацию…")
                invalidateAccessTokenCache()
                val freshLogin = performNativeLoginWithSelfHealing(
                    server = targetServer,
                    ownerProfile = ownerProfile,
                    initialSni = sniHost,
                    initialStrategy = censorshipStrategy,
                    settings = settings,
                    fallbackDnsIpv4 = fallbackDnsIpv4,
                    preferServerDns = false,
                    timeoutSec = handshakeTimeout,
                    onStageUpdate = { stage -> emitProgressStage(stage) },
                )
                if (freshLogin.isSuccess) {
                    loginResult = freshLogin.getOrThrow()
                    sniHost = loginResult.usedSni
                    censorshipStrategy = loginResult.usedStrategy
                    cacheAccessToken(
                        token = loginResult.accessToken,
                        serverId = targetServer.id,
                        sni = sniHost,
                        strategy = censorshipStrategy,
                        dnsIpv4 = loginResult.dnsIpv4,
                        dnsIpv6 = loginResult.dnsIpv6,
                    )
                    openRes = openNativeWebSocketWithFallback(
                        server = targetServer,
                        accessToken = loginResult.accessToken,
                        sniHost = sniHost,
                        initialStrategy = censorshipStrategy,
                        connectionStrategy = connectionStrategy,
                        settings = settings,
                        loop = loop,
                        openTimeoutSec = wsTimeout,
                        onStageUpdate = { stage -> emitProgressStage(stage) },
                    )
                }
            }
            // Helper that installs Stealth Root iptables/ip rules ONLY AFTER WebSocket is open and
            // TunPacketLoop is actively polling `fptn0`, eliminating startup packet drops / 0 B/s stalls.
            var rootRoutingApplied = false
            suspend fun installRootRoutingIfNeeded(): Boolean {
                if (!isRootSessionActive || rootRoutingApplied) return true
                val excludedUids = resolveExcludedUids(settings, protectedPackagesOnDevice)
                val includedUids = resolveIncludedUids(settings, protectedPackagesOnDevice)
                val systemBypassUids = resolveSystemConnectivityBypassUids()
                val activeSecondaryVpnIfaces = if (settings.allowSecondaryVpnChaining) {
                    VpnPhysicalNetworkHelper.collectActiveVpnInterfaceNames(applicationContext)
                } else {
                    emptySet()
                }
                val validatedPhysicalIface = resolveValidatedPhysicalInterfaceName(physicalNetwork)
                val rootRouteRes = RootShellManager.applyIsolatedRouting(
                    appUid = Process.myUid(),
                    vpnServerIpv4 = resolvedServerIpv4.orEmpty(),
                    tunInterfaceName = rootTunName,
                    clientTunIpv4 = OFFICIAL_TUN_IPV4,
                    dnsServerIpv4 = effectiveSessionDnsIpv4,
                    smartRfEnabled = !allowRootBypassDisable,
                    excludedUids = excludedUids,
                    includedUids = includedUids,
                    systemBypassUids = systemBypassUids,
                    allowSecondaryVpnChaining = settings.allowSecondaryVpnChaining,
                    bypassCidrs = regionBypassCidrs,
                    extraDirectIpv4s = extraDirectIpv4s,
                    extraVpnIpv4s = extraVpnIpv4s,
                    extraSecondaryVpnInterfaces = activeSecondaryVpnIfaces,
                    dnsRedirectEnabled = settings.rootDnsRedirectEnabled,
                    globalTtlEnabled = settings.rootGlobalTtlEnabled,
                    globalTtlValue = settings.rootGlobalTtlValue,
                    preferredPhysicalInterface = validatedPhysicalIface,
                    allowIpv6 = allowIpv6Session,
                    blockDotTcp853 = !isStrictPrivateDnsActive,
                )
                if (!isActive || isShuttingDown.get()) {
                    RootShellManager.cleanupRulesSynchronously(rootTunName)
                    return false
                }
                if (rootRouteRes.isFailure) {
                    RootShellManager.cleanupRulesSynchronously(rootTunName)
                    failAndStop(
                        server = targetServer,
                        errorInfo = VpnErrorInfo(
                            title = "Ошибка Root-маршрутизации",
                            details = rootRouteRes.exceptionOrNull()?.message ?: "Сбой применения iptables/ip rule",
                            hint = "Все правила автоматически откатились. Проверьте права su в Magisk/KernelSU или отключите Root-режим.",
                        ),
                    )
                    return false
                }
                bindProcessToPhysicalNetworkSafe(
                    if (activeSecondaryVpnIfaces.isNotEmpty()) physicalNetwork else null,
                )
                rootRoutingApplied = true
                return true
            }

            if (openRes.isFailure) {
                val errInfo = (openRes.exceptionOrNull() as? FptnConnectionException)?.errorInfo
                    ?: VpnErrorInfo(
                        title = "Туннель отклонён сервером",
                        details = openRes.exceptionOrNull()?.message ?: "Не удалось открыть нативный WebSocket",
                        hint = "Попробуйте «Автоподбор SNI», метод «Обфускация» или другой сервер.",
                    )
                if (settings.reconnectOnFailure && !isShuttingDown.get()) {
                    AppLogStore.warn(
                        "VpnService",
                        "Начальный WebSocket не открылся (${errInfo.title}) — запускаем автоповторы на активном TUN…",
                    )
                    loop.start()
                    if (!installRootRoutingIfNeeded()) return@launch
                    registerNetworkWatcher()
                    startTelemetryAndWatchdogLoop(targetServer, settings)
                    triggerSoftReconnect("Повторное открытие туннеля", forceImmediate = true)
                } else {
                    failAndStop(targetServer, errInfo)
                }
                return@launch
            }

            val (nativeWs, usedWsStrategy) = openRes.getOrThrow()
            if (usedWsStrategy != censorshipStrategy) {
                censorshipStrategy = usedWsStrategy
            }
            loop.start()
            if (!installRootRoutingIfNeeded()) return@launch
            if (isRootSessionActive) {
                AdaptiveRootBoostController.start(
                    scope = serviceScope,
                    context = applicationContext,
                    tunInterfaceName = SafeRootRulePlanner.sanitizeTunName(settings.rootTunInterfaceName),
                    tunLoop = loop,
                    enabled = settings.rootAdaptiveBoostEnabled,
                )
            } else {
                AdaptiveRootBoostController.stop()
            }

            // STEP 6: Launch concurrent secondary tunnels for Multi-Server Split Tunneling rules (both Root & non-Root!)
            val multiMgr = MultiServerTunnelManager(
                context = applicationContext,
                serviceScope = serviceScope,
                isRootMode = isRootSessionActive,
                mainServerId = targetServer.id,
                rules = settings.serverRoutingRules,
                globalExcludedDomains = settings.serverRoutingGlobalExcludedDomains,
                protectSocketFd = { fd ->
                    if (isRootSessionActive) {
                        bindRawSocketFdToPhysicalNetwork(fd)
                        true
                    } else {
                        protect(fd)
                    }
                },
                loginForServer = { secServer, secProfile ->
                    performNativeLoginWithSelfHealing(
                        server = secServer,
                        ownerProfile = secProfile,
                        initialSni = sniHost,
                        initialStrategy = censorshipStrategy,
                        settings = settings,
                        fallbackDnsIpv4 = "1.1.1.1",
                        preferServerDns = true,
                        timeoutSec = handshakeTimeout.coerceIn(5, 10),
                        onStageUpdate = {},
                    ).map { res ->
                        com.example.vpn.tunnel.SecondaryLoginInfo(
                            accessToken = res.accessToken,
                            dnsIpv4 = res.dnsIpv4,
                            usedSni = res.usedSni,
                            usedStrategy = res.usedStrategy,
                        )
                    }
                },
                writeInboundToTun = { packets ->
                    val bytes = (tunLoop ?: loop).writeInboundBatch(packets)
                    if (bytes > 0L) nativeWsRxBytes.addAndGet(bytes)
                    bytes
                },
                onSecondaryTxBytes = { bytes ->
                    if (bytes > 0L) {
                        nativeWsTxBytes.addAndGet(bytes)
                        nativeWsTxPackets.incrementAndGet()
                    }
                },
                releaseNativeWsAsync = ::releaseNativeWsAsync,
            )
            multiServerManager = if (multiMgr.isActiveForAnyRule) {
                multiMgr.startSecondaryTunnelsAsync(
                    profiles = enabledProfiles,
                    settings = settings,
                    sniHost = sniHost,
                    censorshipStrategy = censorshipStrategy,
                    connectionStrategy = connectionStrategy,
                    clientTunIpv4 = OFFICIAL_TUN_IPV4,
                    clientTunIpv6 = OFFICIAL_TUN_IPV6,
                    clientVersion = OFFICIAL_CLIENT_VERSION,
                    openTimeoutSec = wsTimeout,
                )
                multiMgr
            } else {
                multiMgr.close()
                null
            }

            val assignedIp = VpnErrorClassifier.normalizeAssignedIp(nativeWs.getIPv4Address(), OFFICIAL_TUN_IPV4)
            activeAssignedTunIpv4.set(assignedIp)
            recentStallReconnectCount.set(0)
            hadTotalPhysicalNetworkLoss.set(false)
            cancelDisconnectAlertNotification()
            VpnStateHolder.updateState(
                VpnConnectionState.Connected(
                    server = targetServer,
                    isRootMode = isRootSessionActive,
                    assignedIp = assignedIp,
                    dnsServer = loginResult.dnsIpv4,
                    connectedAtMillis = connectedAtMillis,
                    activeDohUrl = dohUrl,
                ),
            )
            AppLogStore.info(
                "VpnService",
                "Подключено к ${targetServer.displayTitle} | IP=$assignedIp | DNS=${dohUrl ?: loginResult.dnsIpv4} | $censorshipStrategy | $connectionStrategy | StealthRoot=$isRootSessionActive",
            )
            // Release transient handshake WakeLock immediately once connected so Android can
            // enter deep sleep normally instead of draining battery with an indefinite WakeLock.
            powerLockCoordinator.releaseSession()
            powerLockCoordinator.releaseIfOwner(connectLockToken)
            connectLockToken = 0L
            applyLiveNotificationMode(settings)
            registerNetworkWatcher()
            startTelemetryAndWatchdogLoop(targetServer, settings)
            // Warm regional direct IPv4 cache asynchronously in background (zero connect delay!)
            if (effectiveRegion != BypassRegion.NONE) {
                serviceScope.launch(Dispatchers.IO) {
                    val regionalDomains = linkedSetOf<String>().apply {
                        addAll(effectiveRegion.directDomainRoots)
                        if (effectiveRegion != BypassRegion.RUSSIA) {
                            addAll(BypassRegion.RUSSIA.directDomainRoots)
                        }
                    }
                    val bgIps = SmartRfRouter.resolveDomainsToIpv4sParallel(
                        domains = regionalDomains,
                        includeWww = true,
                        maxDomains = 140,
                        totalTimeoutMs = 2_500L,
                        hostResolver = physicalHostResolver,
                    )
                    if (bgIps.isNotEmpty() && !isShuttingDown.get()) {
                        handleNewlyLearnedDirectIps(bgIps, sessionParams)
                    }
                }
            }
            if (settings.hotspotAutoShareWithVpn || VpnHotspotManager.state.value.isSharingActive) {
                serviceScope.launch {
                    val prevIfaces = VpnHotspotManager.state.value.activeSharedInterfaces
                    VpnHotspotManager.startVpnSharing(
                        targetInterfaceNames = prevIfaces,
                        bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                        ttlValue = settings.hotspotTtlValue,
                        killSwitchEnabled = settings.hotspotKillSwitch,
                    )
                }
            }
            } finally {
                if (connectLockToken != 0L) {
                    powerLockCoordinator.releaseIfOwner(connectLockToken)
                }
            }
        }
    }

    private suspend fun performNativeLoginWithSelfHealing(
        server: FptnServer,
        ownerProfile: TokenProfile,
        initialSni: String,
        initialStrategy: String,
        settings: VpnSettings,
        fallbackDnsIpv4: String,
        preferServerDns: Boolean,
        timeoutSec: Int,
        onStageUpdate: (String) -> Unit,
    ): Result<NativeLoginResult> = VpnNativeAuthClient.performLoginWithSelfHealing(
        server = server,
        ownerProfile = ownerProfile,
        initialSni = initialSni,
        initialStrategy = initialStrategy,
        settings = settings,
        fallbackDnsIpv4 = fallbackDnsIpv4,
        preferServerDns = preferServerDns,
        timeoutSec = timeoutSec,
        officialTunIpv4 = OFFICIAL_TUN_IPV4,
        maxTransientRetries = MAX_TRANSIENT_LOGIN_RETRIES,
        isShuttingDown = { isShuttingDown.get() },
        hasActivePhysicalNetwork = ::hasActivePhysicalNetwork,
        onStageUpdate = onStageUpdate,
    )

    private fun createWatchdogForSettings(
        settings: VpnSettings,
        transport: NetworkPresetTrigger? = lastTransportType,
    ): StallWatchdogEvaluator {
        val isCellular = transport == NetworkPresetTrigger.MOBILE
        return StallWatchdogEvaluator.forSensitivity(
            sensitivity = settings.watchdogSensitivity,
            baseProbeSec = settings.watchdogProbeSec,
            baseStallSec = settings.watchdogStallSec,
            baseCooldownSec = settings.watchdogCooldownSec,
            isCellular = isCellular,
        )
    }

    private suspend fun openNativeWebSocket(
        server: FptnServer,
        accessToken: String,
        sniHost: String,
        censorshipStrategy: String,
        connectionStrategy: String,
        loop: TunPacketLoop,
        openTimeoutSec: Long = WS_OPEN_TIMEOUT_SEC,
    ): Result<NativeWebSocketClientImpl> {
        val generation = activeSessionGeneration.incrementAndGet()
        val openOutcome = CompletableDeferred<Boolean>()
        val wsOpened = AtomicBoolean(false)
        val wsFailed = AtomicBoolean(false)
        val wsStartMs = System.currentTimeMillis()
        val wsOpenedAtMs = AtomicLong(0L)

        AppLogStore.debug(
            "NativeWS",
            "gen=$generation init -> ${server.host}:${server.port} | tun4=$OFFICIAL_TUN_IPV4 | tun6=$OFFICIAL_TUN_IPV6 | sni=$sniHost | strategy=$censorshipStrategy | conn=$connectionStrategy | timeout=${openTimeoutSec}s | root=$isRootSessionActive | physNet=${hasActivePhysicalNetwork()}",
        )

        val nativeWs = try {
            NativeWebSocketClientImpl(
                server.host,
                server.port,
                OFFICIAL_TUN_IPV4,
                OFFICIAL_TUN_IPV6,
                accessToken,
                server.md5Fingerprint,
                sniHost,
                OFFICIAL_CLIENT_VERSION,
                censorshipStrategy,
                connectionStrategy,
                object : NativeWebSocketClientImpl.Callbacks {
                    override fun onSocketOpened(fd: Int) {
                        if (isRootSessionActive) {
                            if (hasActiveSecondaryVpn()) {
                                bindRawSocketFdToPhysicalNetwork(fd)
                                AppLogStore.debug("NativeWS", "gen=$generation onSocketOpened(fd=$fd, mode=root, boundToPhysicalNet=true)")
                            } else {
                                // BoxForRoot zero-drop pattern: without a secondary VPN, let kernel
                                // UID bypass + netd validated routing steer the socket cleanly!
                                AppLogStore.debug("NativeWS", "gen=$generation onSocketOpened(fd=$fd, mode=root, nativeNetdRouting)")
                            }
                        } else {
                            val ok = protect(fd)
                            if (!ok) {
                                AppLogStore.warn("NativeWS", "gen=$generation protect(fd=$fd) вернул false!")
                            } else {
                                AppLogStore.debug("NativeWS", "gen=$generation onSocketOpened(fd=$fd, mode=standard, protect=true)")
                            }
                        }
                    }

                    override fun onOpen() {
                        val now = System.currentTimeMillis()
                        wsOpenedAtMs.set(now)
                        val elapsed = now - wsStartMs
                        AppLogStore.info(
                            "NativeWS",
                            "gen=$generation OPENED in ${elapsed}ms | ${server.host}:${server.port} | strategy=$censorshipStrategy | sni=$sniHost | conn=$connectionStrategy",
                        )
                        wsOpened.set(true)
                        openOutcome.complete(true)
                    }

                    override fun onMessageReceived(packets: Array<ByteArray>) {
                        if (activeSessionGeneration.get() != generation) return
                        multiServerManager?.let { mgr ->
                            for (pkt in packets) {
                                mgr.inspectInboundDnsReplyPacket(pkt, pkt.size)
                            }
                        }
                        val batchBytes = (tunLoop ?: loop).writeInboundBatch(packets)
                        if (batchBytes > 0L) {
                            nativeWsRxBytes.addAndGet(batchBytes)
                            lastWsRxAtMillis.set(System.currentTimeMillis())
                        }
                    }

                    override fun onFailure() {
                        wsFailed.set(true)
                        openOutcome.complete(false)
                        val now = System.currentTimeMillis()
                        val uptimeMs = wsOpenedAtMs.get().let { if (it > 0L) now - it else -1L }
                        val sinceLastRxMs = lastWsRxAtMillis.get().let { if (it > 0L) now - it else -1L }
                        AppLogStore.warn(
                            "NativeWS",
                            "gen=$generation onFailure | activeGen=${activeSessionGeneration.get()} | wasOpened=${wsOpened.get()} | uptime=${uptimeMs}ms | sinceLastRx=${sinceLastRxMs}ms | rx=${nativeWsRxBytes.get()}B | tx=${nativeWsTxBytes.get()}B | sendFail=${nativeWsSendFailures.get()} | physNet=${hasActivePhysicalNetwork()} | shuttingDown=${isShuttingDown.get()}",
                        )
                        // Ignore failures from superseded WebSocket instances during soft reconnect
                        if (activeSessionGeneration.get() != generation) return
                        if (wsOpened.get() && !isShuttingDown.get()) {
                            AppLogStore.warn("NativeWS", "Нативный канал FPTN оборвался — запуск автоматического переподключения…")
                            triggerSoftReconnect("Обрыв канала сервера")
                        }
                    }
                },
            )
        } catch (ex: Exception) {
            AppLogStore.error("NativeWS", "gen=$generation NativeWebSocketClientImpl constructor failed", ex)
            return Result.failure(
                FptnConnectionException(
                    VpnErrorInfo(
                        title = "Сбой запуска нативного туннеля",
                        details = ex.message ?: ex.javaClass.simpleName,
                        hint = "Откройте «Журнал» для подробностей.",
                    ),
                    ex,
                ),
            )
        }

        nativeWs.start()

        val outcome = try {
            withTimeoutOrNull(openTimeoutSec * 1000L) {
                openOutcome.await()
            }
        } catch (ce: CancellationException) {
            AppLogStore.debug("NativeWS", "gen=$generation open cancelled after ${System.currentTimeMillis() - wsStartMs}ms")
            releaseNativeWsAsync(nativeWs)
            throw ce
        }
        val signaled = outcome != null
        val totalWaitMs = System.currentTimeMillis() - wsStartMs
        if (!signaled || outcome != true || wsFailed.get() || !wsOpened.get()) {
            AppLogStore.error(
                "NativeWS",
                "gen=$generation OPEN FAILED after ${totalWaitMs}ms | signaled=$signaled | outcome=$outcome | wsOpened=${wsOpened.get()} | wsFailed=${wsFailed.get()} | endpoint=${server.endpoint} | strategy=$censorshipStrategy | sni=$sniHost | conn=$connectionStrategy | physNet=${hasActivePhysicalNetwork()}",
            )
            releaseNativeWsAsync(nativeWs)
            return Result.failure(
                FptnConnectionException(
                    VpnErrorInfo(
                        title = if (!signaled) "Таймаут открытия туннеля" else "Туннель отклонён сервером",
                        details = "Не удалось открыть нативный WebSocket на ${server.endpoint} ($censorshipStrategy, SNI=$sniHost, $connectionStrategy).",
                        hint = "Попробуйте «Подобрать SNI», переключите метод на «Обфускация» или выберите другой сервер.",
                    ),
                ),
            )
        }

        if (isShuttingDown.get() || activeSessionGeneration.get() != generation) {
            releaseNativeWsAsync(nativeWs)
            return Result.failure(CancellationException("Session superseded before WebSocket activation"))
        }

        // Publish only after handshake succeeds so outbound packets never hit an unopened socket.
        val previousWs = activeNativeWsRef.getAndSet(nativeWs)
        if (previousWs != null && previousWs !== nativeWs) {
            releaseNativeWsAsync(previousWs)
        }

        val assignedV4 = runCatching { nativeWs.getIPv4Address() }.getOrNull().orEmpty()
        AppLogStore.debug("NativeWS", "gen=$generation ready | assignedIpv4='$assignedV4' | isStarted=${nativeWs.isStarted()} | wait=${totalWaitMs}ms")
        return Result.success(nativeWs)
    }

    /**
     * Opens the native FPTN WebSocket tunnel and automatically falls back from `SNI-REALITY-*`
     * to universally supported `SNI` and `OBFUSCATION` strategies using the already-acquired
     * access token if the initial strategy times out or is rejected at the WebSocket upgrade stage.
     */
    private suspend fun openNativeWebSocketWithFallback(
        server: FptnServer,
        accessToken: String,
        sniHost: String,
        initialStrategy: String,
        connectionStrategy: String,
        settings: VpnSettings,
        loop: TunPacketLoop,
        openTimeoutSec: Long,
        onStageUpdate: (String) -> Unit,
    ): Result<Pair<NativeWebSocketClientImpl, String>> {
        val first = openNativeWebSocket(
            server = server,
            accessToken = accessToken,
            sniHost = sniHost,
            censorshipStrategy = initialStrategy,
            connectionStrategy = connectionStrategy,
            loop = loop,
            openTimeoutSec = openTimeoutSec,
        )
        if (first.isSuccess || !settings.autoRotateSniOnFail || isShuttingDown.get()) {
            return first.map { it to initialStrategy }
        }

        val fallbacks = buildList {
            if (initialStrategy.startsWith("SNI-REALITY", ignoreCase = true)) {
                add("SNI")
            }
            if (!initialStrategy.equals("OBFUSCATION", ignoreCase = true)) {
                add("OBFUSCATION")
            } else {
                add("SNI")
            }
        }.distinct()

        val quickWsTimeout = if (openTimeoutSec >= 18L) openTimeoutSec.coerceAtMost(20L) else openTimeoutSec.coerceAtMost(10L)
        for (fbStrategy in fallbacks) {
            if (isShuttingDown.get()) break
            onStageUpdate("Резервный канал WebSocket ($fbStrategy)…")
            AppLogStore.warn(
                "SelfHeal",
                "WebSocket не открылся на $initialStrategy - повтор с $fbStrategy (SNI=$sniHost)…",
            )
            val retry = openNativeWebSocket(
                server = server,
                accessToken = accessToken,
                sniHost = sniHost,
                censorshipStrategy = fbStrategy,
                connectionStrategy = connectionStrategy,
                loop = loop,
                openTimeoutSec = quickWsTimeout,
            )
            if (retry.isSuccess) {
                AppLogStore.info("SelfHeal", "WebSocket успешно открыт на резервной стратегии $fbStrategy")
                return retry.map { it to fbStrategy }
            }
        }
        return first.map { it to initialStrategy }
    }

    /**
     * In-place soft reconnect: keeps TUN (`tun0` or Stealth `fptn0`) alive while re-establishing
     * the BoringSSL HTTPS token + WebSocket tunnel (matching official FPTN reconnect behavior + Stall Watchdog healing).
     */
    private fun triggerSoftReconnect(
        reason: String,
        isWatchdogStall: Boolean = false,
        forceImmediate: Boolean = false,
    ) {
        if (isShuttingDown.get()) return
        val server = activeServer ?: return
        val ownerProfile = activeOwnerProfile ?: return
        val loop = tunLoop ?: return
        val myReconnectGen: Long
        if (forceImmediate) {
            myReconnectGen = reconnectGeneration.incrementAndGet()
            reconnectJob?.cancel()
            persistentRecoveryJob?.cancel()
            persistentRecoveryJob = null
            isReconnectingFlag.set(true)
        } else {
            if (!isReconnectingFlag.compareAndSet(false, true)) {
                return
            }
            myReconnectGen = reconnectGeneration.incrementAndGet()
        }

        val stallCount = if (isWatchdogStall) {
            val nowMs = System.currentTimeMillis()
            val prevAt = lastStallReconnectAtMillis.getAndSet(nowMs)
            if (prevAt > 0L && (nowMs - prevAt) < 120_000L) {
                recentStallReconnectCount.incrementAndGet()
            } else {
                recentStallReconnectCount.set(1)
                1
            }
        } else {
            recentStallReconnectCount.set(0)
            0
        }

        persistentRecoveryJob?.cancel()
        persistentRecoveryJob = null
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            val reconnectLockToken = powerLockCoordinator.acquire(15_000L)
            try {
                val container = (application as FptnApplication).container
                val initialSettings = container.repository.getSettings()
                updateNotificationLocale(initialSettings.appLanguage)
                if (!initialSettings.reconnectOnFailure && !forceImmediate && !reason.startsWith("Смена сети")) {
                    failAndStop(
                        server = server,
                        errorInfo = VpnErrorInfo(
                            title = "Соединение с сервером разорвано",
                            details = "$reason (${server.endpoint})",
                            hint = "Включите «Автопереподключение при обрыве» в Дополнительных настройках.",
                        ),
                    )
                    return@launch
                }

                // Tear down dead WebSocket socket asynchronously so a frozen C++ socket NEVER blocks reconnect
                activeSessionGeneration.incrementAndGet()
                activeNativeWsRef.getAndSet(null)?.let { oldWs ->
                    releaseNativeWsAsync(oldWs)
                }

                // On confirmed watchdog stall, invalidate cached JWT so reconnect gets a fresh session
                // without silently mutating the user's chosen SNI or server!
                if (isWatchdogStall) {
                    invalidateAccessTokenCache()
                    AppLogStore.warn(
                        "Reconnect",
                        "Зависание сессии без входящего трафика (#$stallCount) — обновление подключения к ${server.cleanName}…",
                    )
                }

                // In Root Stealth mode, atomically refresh kernel fptn0 table 198 & validated physical table 197
                if (isRootSessionActive) {
                    val handoverTransport = detectCurrentPhysicalTransport()
                    val refreshMtu = if (handoverTransport == NetworkPresetTrigger.MOBILE) {
                        minOf(activeSessionMtu, 1360)
                    } else {
                        activeSessionMtu
                    }
                    val validatedNet = resolvePhysicalNetwork()
                    bindProcessToPhysicalNetworkSafe(if (hasActiveSecondaryVpn()) validatedNet else null)
                    RootShellManager.refreshRoutingOnNetworkChange(
                        mtu = refreshMtu,
                        preferredPhysicalInterface = resolveValidatedPhysicalInterfaceName(validatedNet),
                    )
                } else {
                    runCatching { setUnderlyingNetworks(null) }
                }

                val baseMaxAttempts = initialSettings.maxReconnectAttempts.coerceIn(3, 50)
                val maxAttempts = if (initialSettings.enableKillSwitch) baseMaxAttempts.coerceAtLeast(35) else baseMaxAttempts
                val baseDelayMs = initialSettings.reconnectDelaySec.coerceIn(1, 10) * 1000L

                var lastError: VpnErrorInfo? = null
                var encounteredFatalAuth = false
                for (attempt in 1..maxAttempts) {
                    if (!isActive || isShuttingDown.get()) return@launch

                    // If physical internet disappeared completely, pause in WaitingForNetwork instead
                    // of burning all reconnect attempts and silently tearing down the VPN!
                    if (!hasActivePhysicalNetwork()) {
                        var waitedMs = 0L
                        while (waitedMs < 4_000L && isActive && !isShuttingDown.get() && !hasActivePhysicalNetwork()) {
                            delay(500L)
                            waitedMs += 500L
                        }
                        if (!isActive || isShuttingDown.get()) return@launch
                        if (!hasActivePhysicalNetwork()) {
                            enterWaitingForNetwork(
                                server = server,
                                reason = "Нет рабочей сети — ждём восстановления…",
                                startRecoveryLoop = true,
                            )
                            return@launch
                        }
                    }

                    val currentSettings = latestSettingsRef.get() ?: container.repository.getSettings()
                    val currentTransport = detectCurrentPhysicalTransport()
                    val baseSniHost = currentSettings.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
                    val sniHost = if (currentSettings.autoRotateSniOnFail && attempt >= 3) {
                        val altPool = (currentSettings.bypassRegion.recommendedSnis + listOf("ads.x5.ru", "ya.ru", "vk.com", "ozon.ru", "gosuslugi.ru"))
                            .map { it.trim().lowercase() }
                            .filter { it.isNotEmpty() && !it.equals(baseSniHost, ignoreCase = true) }
                            .distinct()
                        if (altPool.isNotEmpty()) {
                            altPool[(attempt - 3).coerceAtLeast(0) % altPool.size]
                        } else {
                            baseSniHost
                        }
                    } else {
                        baseSniHost
                    }
                    val censorshipStrategy = currentSettings.effectiveCensorshipStrategyName()
                    val connectionStrategy = currentSettings.slidingTunnelMode.nativeStrategyName
                    val baseHandshakeTimeout = currentSettings.handshakeTimeoutSec.coerceIn(4, 20)
                    val handshakeTimeout = if (currentTransport == NetworkPresetTrigger.MOBILE) {
                        baseHandshakeTimeout.coerceAtLeast(10)
                    } else {
                        baseHandshakeTimeout
                    }
                    val wsTimeout = currentSettings.wsOpenTimeoutSec.coerceIn(5, 30).toLong()

                    updateNotificationLocale(currentSettings.appLanguage)
                    VpnStateHolder.updateState(
                        VpnConnectionState.Reconnecting(
                            server = server,
                            attempt = attempt,
                            maxAttempts = maxAttempts,
                            reason = reason,
                        ),
                    )
                    val hiddenRootMode = isRootSessionActive &&
                        currentSettings.notificationDisplayMode == com.example.domain.model.NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN
                    if (!hiddenRootMode) {
                        getSystemService(NotificationManager::class.java)?.notify(
                            NOTIFICATION_ID,
                            buildNotification(
                                title = notificationManager.getString(
                                    R.string.vpn_notif_reconnecting_attempt,
                                    attempt,
                                    maxAttempts,
                                ),
                                subtitle = reason,
                                showReconnectAction = true,
                                reconnectServerId = server.id,
                            ),
                        )
                    }
                    // Only show a silent minimalist alert if a drop genuinely persists past 3 attempts
                    if (attempt == 3) {
                        showServerDropProgressAlertNotification(server = server, reason = reason)
                    }
                    AppLogStore.info(
                        "Reconnect",
                        "Попытка $attempt/$maxAttempts ($reason) | $censorshipStrategy | SNI=$sniHost | $connectionStrategy",
                    )

                    // Official WebSocketClientWrapper optimization: on first attempt, reuse cached JWT token
                    // directly to open WebSocket immediately without a redundant /api/v1/login HTTPS round-trip!
                    val reusableToken = if (attempt == 1 && !isWatchdogStall) {
                        getReusableAccessToken(server.id, sniHost, censorshipStrategy)
                    } else {
                        null
                    }
                    if (reusableToken != null) {
                        AppLogStore.info("Reconnect", "Быстрое восстановление по кэшированному access_token…")
                        val fastWsOpenTimeout = if (wsTimeout >= 18L) wsTimeout else wsTimeout.coerceAtMost(10L)
                        val fastWsRes = openNativeWebSocket(
                            server = server,
                            accessToken = reusableToken,
                            sniHost = sniHost,
                            censorshipStrategy = censorshipStrategy,
                            connectionStrategy = connectionStrategy,
                            loop = loop,
                            openTimeoutSec = fastWsOpenTimeout,
                        )
                        if (fastWsRes.isSuccess) {
                            val reconnectedWs = fastWsRes.getOrThrow()
                            val assignedIp = VpnErrorClassifier.normalizeAssignedIp(
                                reconnectedWs.getIPv4Address(),
                                OFFICIAL_TUN_IPV4,
                            )
                            activeAssignedTunIpv4.set(assignedIp)
                            lastConnectedOrReconnectedAtMillis.set(System.currentTimeMillis())
                            stallWatchdog = createWatchdogForSettings(currentSettings, currentTransport)
                            cancelDisconnectAlertNotification()
                            powerLockCoordinator.releaseSession()
                            VpnStateHolder.updateState(
                                VpnConnectionState.Connected(
                                    server = server,
                                    isRootMode = isRootSessionActive,
                                    assignedIp = assignedIp,
                                    dnsServer = activeServerDnsIpv4,
                                    connectedAtMillis = connectedAtMillis,
                                    activeDohUrl = activeDohUrl,
                                ),
                            )
                            AppLogStore.info(
                                "Reconnect",
                                "Туннель мгновенно восстановлен без повторного логина ($reason) | IP=$assignedIp",
                            )
                            applyLiveNotificationMode(currentSettings)
                            return@launch
                        } else {
                            // Token may have expired or strategy needs healing - invalidate cache & proceed to full login
                            invalidateAccessTokenCache()
                        }
                    }

                    val loginRes = performNativeLoginWithSelfHealing(
                        server = server,
                        ownerProfile = ownerProfile,
                        initialSni = sniHost,
                        initialStrategy = censorshipStrategy,
                        settings = currentSettings,
                        fallbackDnsIpv4 = activeServerDnsIpv4,
                        preferServerDns = false,
                        timeoutSec = handshakeTimeout,
                        onStageUpdate = { },
                    )
                    if (loginRes.isSuccess) {
                        val lr = loginRes.getOrThrow()
                        cacheAccessToken(lr.accessToken, server.id, lr.usedSni, lr.usedStrategy)
                        val wsRes = openNativeWebSocketWithFallback(
                            server = server,
                            accessToken = lr.accessToken,
                            sniHost = lr.usedSni,
                            initialStrategy = lr.usedStrategy,
                            connectionStrategy = connectionStrategy,
                            settings = currentSettings,
                            loop = loop,
                            openTimeoutSec = wsTimeout,
                            onStageUpdate = { },
                        )
                        if (wsRes.isSuccess) {
                            val (reconnectedWs, usedStrategy) = wsRes.getOrThrow()
                            // After repeated stalls on the same server, verify the reopened socket actually
                            // passes live traffic before declaring Connected — prevents broken servers that
                            // accept handshake (onOpen) yet blackhole traffic (0 B/s) from staying stuck forever!
                            val verifiedAfterStall = if (isWatchdogStall && stallCount >= 2 && hasActivePhysicalNetwork()) {
                                val rtOk = verifyLiveTunnelRoundTrip(timeoutMs = 2_800L)
                                if (!rtOk) {
                                    val physOk = probePhysicalInternetHttp204(server, timeoutMs = 2_500)
                                    !physOk
                                } else {
                                    true
                                }
                            } else {
                                true
                            }
                            if (!verifiedAfterStall) {
                                activeSessionGeneration.incrementAndGet()
                                activeNativeWsRef.compareAndSet(reconnectedWs, null)
                                releaseNativeWsAsync(reconnectedWs)
                                invalidateAccessTokenCache()
                                lastError = VpnErrorInfo(
                                    title = "Сервер не пропускает трафик (0 Б/с)",
                                    details = "Сервер ${server.cleanName} открывает туннель, но входящие пакеты не приходят.",
                                    hint = "Переключитесь на другой сервер или проверьте маршрутизацию на своём сервере.",
                                )
                                AppLogStore.warn(
                                    "AutoHeal",
                                    "Попытка #$attempt: сервер ${server.cleanName} открыл WS, но не пропускает трафик (0 Б/с) при работающей физ. сети",
                                )
                            } else {
                                val assignedIp = VpnErrorClassifier.normalizeAssignedIp(
                                    reconnectedWs.getIPv4Address(),
                                    OFFICIAL_TUN_IPV4,
                                )
                                activeAssignedTunIpv4.set(assignedIp)
                                lastConnectedOrReconnectedAtMillis.set(System.currentTimeMillis())
                                stallWatchdog = createWatchdogForSettings(currentSettings, currentTransport)
                                cancelDisconnectAlertNotification()
                                powerLockCoordinator.releaseSession()
                                VpnStateHolder.updateState(
                                    VpnConnectionState.Connected(
                                        server = server,
                                        isRootMode = isRootSessionActive,
                                        assignedIp = assignedIp,
                                        dnsServer = activeServerDnsIpv4,
                                        connectedAtMillis = connectedAtMillis,
                                        activeDohUrl = activeDohUrl,
                                    ),
                                )
                                AppLogStore.info(
                                    "Reconnect",
                                    "Туннель восстановлен с попытки #$attempt ($reason) | IP=$assignedIp | SNI=${lr.usedSni} | $usedStrategy",
                                )
                                applyLiveNotificationMode(currentSettings)
                                return@launch
                            }
                        } else {
                            invalidateAccessTokenCache()
                            val ex = wsRes.exceptionOrNull()
                            lastError = (ex as? FptnConnectionException)?.errorInfo
                            AppLogStore.warn(
                                "Reconnect",
                                "Попытка #$attempt WS failed: ${lastError?.title ?: ex?.javaClass?.simpleName} | ${lastError?.details ?: ex?.message}",
                            )
                        }
                    } else {
                        invalidateAccessTokenCache()
                        val ex = loginRes.exceptionOrNull()
                        val fptnEx = ex as? FptnConnectionException
                        lastError = fptnEx?.errorInfo
                        AppLogStore.warn(
                            "Reconnect",
                            "Попытка #$attempt Login failed: code=${fptnEx?.nativeCode ?: -1} | ${lastError?.title ?: ex?.javaClass?.simpleName} | raw=${fptnEx?.rawError?.ifBlank { "none" } ?: ex?.message}",
                        )
                        if (VpnErrorClassifier.isFatalAuthError(fptnEx?.nativeCode ?: -1)) {
                            encounteredFatalAuth = true
                            break
                        }
                    }

                    // Server sovereignty & critical-outage failover:
                    // - Default (autoFailoverServer == false): NEVER switch away from user's server!
                    //   Instead, propose a 1-tap switch via UI banner + notification action.
                    // - Opt-in (autoFailoverServer == true): switch ONLY after confirmed critical outage
                    //   with physical internet online.
                    val failoverAtAttempt = if (isWatchdogStall && stallCount >= 2) 2 else 3
                    if (attempt == failoverAtAttempt && hasActivePhysicalNetwork() && !isShuttingDown.get()) {
                        val allServers = container.repository.getAllProfiles()
                            .filter { it.enabled }
                            .flatMap { it.servers }
                        val altServer = allServers
                            .filter { it.id != server.id }
                            .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
                        if (altServer != null) {
                            if (currentSettings.canAutoFailoverOnCriticalOutage()) {
                                AppLogStore.warn(
                                    "Failover",
                                    "Критический сбой ${server.cleanName} ($attempt попыток) — автопереход на ${altServer.cleanName}…",
                                )
                                lastRequestedServerId.set(altServer.id)
                                reconnectGeneration.incrementAndGet()
                                isReconnectingFlag.set(false)
                                beginConnect(altServer.id, isServerSwitch = true)
                                return@launch
                            } else {
                                // Server sovereignty: keep retrying the user's selected server quietly
                                // without switching or spamming failover alerts mid-reconnect.
                                AppLogStore.info(
                                    "Reconnect",
                                    "Удерживаем выбранный сервер ${server.cleanName} (попытка #$attempt)",
                                )
                            }
                        }
                    }

                    val backoffMs = (baseDelayMs + (attempt - 1) * 1100L + (attempt % 3) * 350L).coerceAtMost(10_000L)
                    delay(backoffMs)
                }

                if (!isShuttingDown.get()) {
                    val suggestedBackup = container.repository.getAllProfiles()
                        .filter { it.enabled }
                        .flatMap { it.servers }
                        .filter { it.id != server.id }
                        .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
                    if (suggestedBackup != null && !encounteredFatalAuth) {
                        VpnStateHolder.postCriticalFailoverSuggestion(
                            com.example.domain.model.CriticalFailoverSuggestion(
                                failedServer = server,
                                suggestedServer = suggestedBackup,
                                reason = lastError?.title ?: reason,
                            ),
                        )
                    }
                    if (!encounteredFatalAuth && initialSettings.reconnectOnFailure) {
                        // Never permanently kill the VPN service on transient network / server outages!
                        // Park cleanly in WaitingForNetwork + calm 25s background auto-recovery so the
                        // tunnel heals automatically as soon as connectivity returns (or via 1-tap Reconnect in shade).
                        AppLogStore.warn(
                            "Reconnect",
                            "Серия из $maxAttempts попыток исчерпана ($reason) — переходим в фоновый режим ожидания и автоповтора (туннель не закрываем)",
                        )
                        enterWaitingForNetwork(
                            server = server,
                            reason = "${lastError?.title ?: "Нет связи с сервером"} — автоповтор…",
                            startRecoveryLoop = true,
                            fromStall = isWatchdogStall,
                        )
                    } else {
                        failAndStop(
                            server = server,
                            errorInfo = lastError ?: VpnErrorInfo(
                                title = "Не удалось восстановить соединение",
                                details = "Исчерпаны все $maxAttempts попыток переподключения ($reason).",
                                hint = "Проверьте интернет, смените сервер или подберите рабочий SNI.",
                            ),
                            suggestedBackupServer = suggestedBackup,
                        )
                    }
                }
            } finally {
                // Only releases if no newer connect/failover attempt has taken WakeLock ownership
                powerLockCoordinator.releaseIfOwner(reconnectLockToken)
                if (reconnectGeneration.get() == myReconnectGen) {
                    isReconnectingFlag.set(false)
                }
            }
        }
    }

    private fun registerNetworkWatcher() {
        unregisterNetworkWatcher()
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        activePhysicalNetworks.clear()
        activePhysicalLinkSignatures.clear()

        // Official NetworkUtils parity + Pixel/Mobile tower handover resilience:
        // track physical Wi-Fi/Cellular/Ethernet networks AND their IPv4 LinkProperties explicitly
        // (excluding TRANSPORT_VPN!) so both Wi-Fi<->Mobile AND cell-tower CGNAT IP changes heal seamlessly.
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (isShuttingDown.get()) return
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: return
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                val transport = VpnPhysicalNetworkHelper.classifyPhysicalTransport(caps) ?: return
                val lpSig = runCatching { cm.getLinkProperties(network) }.getOrNull()
                    ?.let { extractIpv4LinkSignature(it) }
                    .orEmpty()
                if (lpSig.isNotEmpty()) {
                    activePhysicalLinkSignatures[network] = lpSig
                }
                if (VpnPhysicalNetworkHelper.isCaptivePortalCapabilities(caps)) {
                    rejectedPhysicalNetworks.add(network)
                    val netKey = VpnPhysicalNetworkHelper.networkKey(network)
                    presetSwitchGuard.onNetworkObserved(
                        networkKey = netKey,
                        linkSignature = lpSig,
                        transport = transport,
                        isValidated = false,
                        isCaptivePortal = true,
                    )
                    notifyCaptivePortalIfNeeded(netKey, transport)
                    AppLogStore.info(
                        "NetWatch",
                        "Сеть ${transport.title} требует авторизации (captive portal) — пресет и текущее подключение сохранены",
                    )
                    return
                }
                handlePhysicalNetworkUpdate(network, caps, isNewAvailability = true, knownIpv4Sig = lpSig)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (isShuttingDown.get()) return
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                val transport = VpnPhysicalNetworkHelper.classifyPhysicalTransport(caps) ?: return
                val lpSig = activePhysicalLinkSignatures[network].orEmpty()
                val netKey = VpnPhysicalNetworkHelper.networkKey(network)
                if (VpnPhysicalNetworkHelper.isCaptivePortalCapabilities(caps)) {
                    rejectedPhysicalNetworks.add(network)
                    activePhysicalNetworks.remove(network)
                    presetSwitchGuard.onNetworkObserved(
                        networkKey = netKey,
                        linkSignature = lpSig,
                        transport = transport,
                        isValidated = false,
                        isCaptivePortal = true,
                    )
                    notifyCaptivePortalIfNeeded(netKey, transport)
                    return
                }
                if (VpnPhysicalNetworkHelper.isValidatedPhysicalCapabilities(caps)) {
                    if (promptedCaptivePortalNetworks.remove(netKey)) {
                        notificationManager.cancelCaptivePortalAlert()
                    }
                    if (rejectedPhysicalNetworks.remove(network)) {
                        AppLogStore.info(
                            "NetWatch",
                            "Сеть ${transport.title} прошла валидацию (авторизация завершена) — запускаем проверку переключения",
                        )
                    }
                }
                handlePhysicalNetworkUpdate(network, caps, isNewAvailability = false, knownIpv4Sig = lpSig)
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (isShuttingDown.get()) return
                val newSig = extractIpv4LinkSignature(linkProperties)
                if (newSig.isEmpty()) return
                val prevSig = activePhysicalLinkSignatures.put(network, newSig)
                if (network in rejectedPhysicalNetworks) {
                    // If the same Network handle got a brand-new IPv4 subnet (e.g. different Wi-Fi AP),
                    // re-evaluate it automatically; otherwise stay quiet and don't disturb active VPN!
                    if (prevSig != null && prevSig != newSig) {
                        rejectedPhysicalNetworks.remove(network)
                        val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                        if (caps != null && VpnPhysicalNetworkHelper.isUsablePhysicalCapabilities(caps)) {
                            handlePhysicalNetworkUpdate(network, caps, isNewAvailability = true, knownIpv4Sig = newSig)
                        }
                    }
                    return
                }
                val transport = activePhysicalNetworks[network] ?: return
                // CRITICAL: Only react when the CURRENTLY ACTIVE physical network's own IPv4 actually changed!
                // Never compare against secondary background networks (e.g., standby Cellular while on Wi-Fi),
                // and ignore routine IPv6 SLAAC/RA or DNS-only LinkProperties updates.
                val trackedActiveNet = lastActivePhysicalNetwork.get()
                if (trackedActiveNet != null && trackedActiveNet != network) return
                refreshStrictPrivateDnsFlag(linkProperties)
                val preferred = resolvePreferredPhysicalTransport()
                if (preferred == null || preferred == transport) {
                    lastActivePhysicalIpv4Sig.set(newSig)
                    val sameNetworkIpv4Changed = prevSig != null && prevSig != newSig
                    if (sameNetworkIpv4Changed) {
                        scheduleLinkChangeRefresh(
                            transport = transport,
                            oldIpSig = prevSig,
                            newIpSig = newSig,
                            afterFullLoss = false,
                        )
                    }
                }
            }

            override fun onLost(network: Network) {
                activePhysicalNetworks.remove(network)
                activePhysicalLinkSignatures.remove(network)
                rejectedPhysicalNetworks.remove(network)
                val lostNetKey = VpnPhysicalNetworkHelper.networkKey(network)
                promptedCaptivePortalNetworks.remove(lostNetKey)
                presetSwitchGuard.onNetworkLost(lostNetKey)
                if (isShuttingDown.get()) return
                if (isRootSessionActive) {
                    val nextNet = resolvePhysicalNetwork()
                    bindProcessToPhysicalNetworkSafe(if (hasActiveSecondaryVpn()) nextNet else null)
                    if (nextNet != null) {
                        val nextIface = resolveValidatedPhysicalInterfaceName(nextNet)
                        serviceScope.launch(Dispatchers.IO) {
                            if (isShuttingDown.get() || !isRootSessionActive) return@launch
                            RootShellManager.refreshRoutingOnNetworkChange(
                                mtu = activeSessionMtu,
                                preferredPhysicalInterface = nextIface,
                            )
                        }
                    }
                }
                if (activePhysicalNetworks.isEmpty() || !hasActivePhysicalNetwork()) {
                    hadTotalPhysicalNetworkLoss.set(true)
                    scheduleNetworkLossGraceCheck()
                }
                val remaining = resolvePreferredPhysicalTransport()
                if (remaining != null && remaining != lastTransportType) {
                    networkLossGraceJob?.cancel()
                    scheduleTransportChangeDebounce(
                        candidateNetwork = resolvePhysicalNetwork(),
                        candidateTransport = remaining,
                    )
                }
            }
        }
        runCatching {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }
        registerSecondaryVpnWatcher(cm)
    }

    /**
     * Watches for ANY secondary VPN (standard Android VpnService OR root-only kernel TUN/WireGuard/PPP
     * with ANY arbitrary interface name) started before or during a Root Stealth session and immediately
     * installs idempotent bypass rules into `FPTN_OUTPUT` and `FPTN_DNS_NAT`.
     */
    private fun registerSecondaryVpnWatcher(cm: ConnectivityManager) {
        unregisterSecondaryVpnWatcher()
        seenKernelSecondaryIfaces.clear()

        val vpnRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val vpnCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (isShuttingDown.get() || !isRootSessionActive) return
                activeSecondaryVpnNetworks.add(network)
                val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
                handleSecondaryVpnLinkProperties(lp)
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (isShuttingDown.get() || !isRootSessionActive) return
                activeSecondaryVpnNetworks.add(network)
                handleSecondaryVpnLinkProperties(linkProperties)
            }

            override fun onLost(network: Network) {
                activeSecondaryVpnNetworks.remove(network)
                serviceScope.launch(Dispatchers.IO) {
                    scanKernelSecondaryInterfacesOnce()
                    if (isRootSessionActive && !hasActiveSecondaryVpn()) {
                        // Secondary VPN stopped -> unpin process so Android netd routes natively again!
                        bindProcessToPhysicalNetworkSafe(null)
                    }
                }
            }
        }
        runCatching {
            cm.registerNetworkCallback(vpnRequest, vpnCb)
            secondaryVpnCallback = vpnCb
        }

        // Purely event-driven secondary VPN discovery: ConnectivityManager.NetworkCallback reacts
        // instantaneously to new Android VPNs, and this single one-shot scan catches any pre-existing
        // kernel TUN/WireGuard interface at connect time with ZERO background polling loops.
        secondaryKernelIfaceWatchJob = serviceScope.launch(Dispatchers.IO) {
            scanKernelSecondaryInterfacesOnce()
        }
    }

    private fun scanKernelSecondaryInterfacesOnce() {
        if (isShuttingDown.get() || !isRootSessionActive) return
        val settings = latestSettingsRef.get()
        if (settings != null && !settings.allowSecondaryVpnChaining) return
        val sysClassNet = java.io.File("/sys/class/net")
        val ownTun = RootShellManager.currentActiveTunName()
        val newlyFound = mutableListOf<String>()
        val currentlyPresentVirtual = hashSetOf<String>()
        runCatching {
            val names = sysClassNet.list() ?: return@runCatching
            for (rawName in names) {
                val safeName = SafeRootRulePlanner.sanitizeSecondaryInterfaceName(rawName, ownTun) ?: continue
                val tunFlagsFile = java.io.File(sysClassNet, "$rawName/tun_flags")
                val ifaceType = runCatching {
                    java.io.File(sysClassNet, "$rawName/type").readText().trim().toIntOrNull()
                }.getOrNull()
                // ARPHRD_NONE (65534) or ARPHRD_TUNNEL/PPP (768/512) or explicit tun_flags node
                val looksVirtual = tunFlagsFile.exists() || ifaceType == 65534 || ifaceType == 512 || ifaceType == 768
                if (looksVirtual) {
                    currentlyPresentVirtual.add(safeName)
                    if (seenKernelSecondaryIfaces.add(safeName)) {
                        newlyFound.add(safeName)
                    }
                }
            }
            // Evict vanished secondary interfaces so hasActiveSecondaryVpn() never stays stuck at true
            seenKernelSecondaryIfaces.retainAll(currentlyPresentVirtual)
        }
        if (newlyFound.isNotEmpty()) {
            RootShellManager.addDynamicSecondaryVpnInterfaces(newlyFound)
            RootShellManager.syncKernelSecondaryVpnInterfaces(resolveValidatedPhysicalInterfaceName())
        }
    }

    private fun handleSecondaryVpnLinkProperties(linkProperties: LinkProperties?) {
        val settings = latestSettingsRef.get()
        if (settings != null && !settings.allowSecondaryVpnChaining) return
        val discovered = linkedSetOf<String>()
        linkProperties?.interfaceName?.trim()?.takeIf { it.isNotEmpty() }?.let { discovered.add(it) }
        serviceScope.launch(Dispatchers.IO) {
            if (isShuttingDown.get() || !isRootSessionActive) return@launch
            val physNet = resolvePhysicalNetwork()
            // Keep FPTN process strictly anchored to the validated physical Wi-Fi/Cellular when a secondary VPN arrives!
            bindProcessToPhysicalNetworkSafe(physNet)
            if (discovered.isNotEmpty()) {
                RootShellManager.addDynamicSecondaryVpnInterfaces(discovered)
            }
            scanKernelSecondaryInterfacesOnce()
            RootShellManager.syncKernelSecondaryVpnInterfaces(resolveValidatedPhysicalInterfaceName(physNet))
        }
    }

    private fun unregisterSecondaryVpnWatcher() {
        secondaryKernelIfaceWatchJob?.cancel()
        secondaryKernelIfaceWatchJob = null
        seenKernelSecondaryIfaces.clear()
        val cb = secondaryVpnCallback ?: return
        secondaryVpnCallback = null
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.unregisterNetworkCallback(cb)
        }
    }

    private fun extractIpv4LinkSignature(linkProperties: LinkProperties): String =
        VpnPhysicalNetworkHelper.extractIpv4LinkSignature(linkProperties)

    private fun sendActiveDualProbe(logLabel: String = "Watchdog"): String {
        val seq = icmpProbeSeq.getAndIncrement().toInt() and 0xFFFF
        val probeDest = selectProbeTargetIpv4(seq)
        val internalDns = activeInternalServerDnsIpv4.trim()
        val hasSeparateInternalDns = internalDns.isNotEmpty() &&
            internalDns != probeDest &&
            internalDns != OFFICIAL_TUN_IPV4 &&
            CidrBlock.parseIpv4(internalDns) != null
        // CRITICAL: libfptn_native_lib.so expects outbound TUN packets to originate from
        // OFFICIAL_TUN_IPV4 (10.10.0.1) — matching tun_ipv4 passed to NativeWebSocketClientImpl!
        val sourceIp = OFFICIAL_TUN_IPV4
        val icmpPkt = StallWatchdogEvaluator.buildIpv4IcmpEchoRequest(
            sourceIpv4 = sourceIp,
            destIpv4 = probeDest,
            sequence = seq,
        )
        val dnsPkt = StallWatchdogEvaluator.buildIpv4UdpDnsKeepalivePacket(
            sourceIpv4 = sourceIp,
            destIpv4 = probeDest,
            txId = seq,
        )
        val internalDnsPkt = if (hasSeparateInternalDns) {
            StallWatchdogEvaluator.buildIpv4UdpDnsKeepalivePacket(
                sourceIpv4 = sourceIp,
                destIpv4 = internalDns,
                txId = (seq xor 0x2A55) and 0xFFFF,
            )
        } else {
            null
        }
        AppLogStore.info(logLabel, "Проверка канала ($probeDest)…")
        if (internalDnsPkt != null) {
            sendPacketToActiveWs(internalDnsPkt, internalDnsPkt.size, countAsTraffic = false)
        }
        if (dnsPkt != null) {
            sendPacketToActiveWs(dnsPkt, dnsPkt.size, countAsTraffic = false)
        }
        if (icmpPkt != null) {
            sendPacketToActiveWs(icmpPkt, icmpPkt.size, countAsTraffic = false)
        }
        return probeDest
    }

    /**
     * Sends a live dual-protocol (UDP:53 DNS + ICMP Echo) probe through the freshly opened
     * WebSocket and waits up to [timeoutMs] for real inbound bytes to confirm the link isn't
     * silently blackholed at 0 B/s by DPI/TSPU immediately after TLS handshake.
     */
    private suspend fun verifyLiveTunnelRoundTrip(timeoutMs: Long = 3_500L): Boolean {
        val rxBefore = nativeWsRxBytes.get()
        sendActiveDualProbe(logLabel = "Verify")
        var elapsed = 0L
        while (elapsed < timeoutMs && !isShuttingDown.get()) {
            delay(200L)
            elapsed += 200L
            if (nativeWsRxBytes.get() > rxBefore) {
                return true
            }
            if (activeNativeWsRef.get()?.isStarted() != true) {
                return false
            }
            if (elapsed == 1_600L) {
                sendActiveDualProbe(logLabel = "Verify")
            }
        }
        return nativeWsRxBytes.get() > rxBefore
    }

    private fun scheduleLinkChangeRefresh(
        transport: NetworkPresetTrigger,
        oldIpSig: String,
        newIpSig: String,
        afterFullLoss: Boolean = false,
    ) {
        linkChangeDebounceJob?.cancel()
        linkChangeDebounceJob = serviceScope.launch {
            val rxBytesAtStart = nativeWsRxBytes.get()
            delay(if (afterFullLoss) 1_100L else 1_800L)
            if (isShuttingDown.get()) return@launch
            // Skip if a full transport-change debounce is already handling Wi-Fi <-> Mobile switch
            if (networkDebounceJob?.isActive == true) return@launch
            if (isRootSessionActive) {
                val refreshMtu = if (transport == NetworkPresetTrigger.MOBILE) {
                    minOf(activeSessionMtu, 1360)
                } else {
                    activeSessionMtu
                }
                val physNet = resolvePhysicalNetwork()
                bindProcessToPhysicalNetworkSafe(if (hasActiveSecondaryVpn()) physNet else null)
                TunnelDohResolver.clearDirectSplitDnsCache()
                RootShellManager.refreshRoutingOnNetworkChange(
                    mtu = refreshMtu,
                    preferredPhysicalInterface = resolveValidatedPhysicalInterfaceName(physNet),
                )
            } else {
                TunnelDohResolver.clearDirectSplitDnsCache()
                runCatching { setUnderlyingNetworks(null) }
            }

            // Official FPTN parity: never kill a live native WebSocket just because Android fired
            // LinkPropertiesChanged (IPv6 RA / DNS update / noisy tower). Only reconnect when the
            // socket actually stopped, after total network loss, or when the physical IPv4 address
            // truly changed AND our active probe confirmed the old TCP flow is dead.
            val wsAlive = activeNativeWsRef.get()?.isStarted() == true
            val rxDelta = nativeWsRxBytes.get() - rxBytesAtStart
            if (wsAlive && rxDelta > 0L) {
                AppLogStore.debug("NetWatch", "Link update ignored (live traffic rxDelta=${rxDelta}B, $oldIpSig -> $newIpSig, transport=${transport.title})")
                return@launch
            }

            val realIpChanged = oldIpSig.isNotEmpty() &&
                newIpSig.isNotEmpty() &&
                oldIpSig != newIpSig &&
                oldIpSig != "old" &&
                newIpSig != "new"

            if (wsAlive && !afterFullLoss && !realIpChanged) {
                AppLogStore.debug("NetWatch", "Link update skipped (wsAlive=true, afterFullLoss=false, ipUnchanged: $oldIpSig -> $newIpSig)")
                return@launch
            }

            if (wsAlive) {
                val rxBytesBeforeProbe = nativeWsRxBytes.get()
                sendActiveDualProbe(logLabel = "NetWatch")
                var waitedMs = 0L
                while (waitedMs < 5_000L && !isShuttingDown.get() && networkDebounceJob?.isActive != true) {
                    delay(250L)
                    waitedMs += 250L
                    if (nativeWsRxBytes.get() > rxBytesBeforeProbe && activeNativeWsRef.get()?.isStarted() == true) {
                        AppLogStore.info(
                            "NetWatch",
                            "Туннель подтвердил живость после обновления сети (${transport.title}) — разрыв не требуется",
                        )
                        return@launch
                    }
                    if (waitedMs == 2_000L) {
                        sendActiveDualProbe(logLabel = "NetWatch")
                    }
                }
                if (isShuttingDown.get() || networkDebounceJob?.isActive == true) return@launch
            }

            val desc = if (afterFullLoss) {
                "Восстановление сети после обрыва (${transport.title})"
            } else {
                "Смена IP-адреса сети (${transport.title})"
            }
            val currentSettings = latestSettingsRef.get()
                ?: (application as FptnApplication).container.repository.getSettings()
            val stillWsAlive = activeNativeWsRef.get()?.isStarted() == true
            if ((currentSettings.reconnectOnNetworkChange && realIpChanged) || afterFullLoss || !stillWsAlive) {
                AppLogStore.info(
                    "NetWatch",
                    "$desc ($oldIpSig → $newIpSig) — мягкое переподключение…",
                )
                triggerSoftReconnect(desc)
            } else {
                AppLogStore.debug(
                    "NetWatch",
                    "Обновление сети проигнорировано (wsAlive=$stillWsAlive, reconnectOnNetworkChange=${currentSettings.reconnectOnNetworkChange})",
                )
            }
        }
    }

    private fun handlePhysicalNetworkUpdate(
        network: Network,
        caps: NetworkCapabilities,
        isNewAvailability: Boolean = false,
        knownIpv4Sig: String = "",
    ) {
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
        val transport = VpnPhysicalNetworkHelper.classifyPhysicalTransport(caps) ?: return
        val isCaptive = VpnPhysicalNetworkHelper.isCaptivePortalCapabilities(caps)
        val isValidated = VpnPhysicalNetworkHelper.isValidatedPhysicalCapabilities(caps)
        val netKey = VpnPhysicalNetworkHelper.networkKey(network)
        val effectiveSig = knownIpv4Sig.ifEmpty { activePhysicalLinkSignatures[network].orEmpty() }

        val probeDecision = presetSwitchGuard.onNetworkObserved(
            networkKey = netKey,
            linkSignature = effectiveSig,
            transport = transport,
            isValidated = isValidated,
            isCaptivePortal = isCaptive,
        )
        if (probeDecision == PresetProbeDecision.SKIP_KNOWN_UNUSABLE) {
            rejectedPhysicalNetworks.add(network)
            activePhysicalNetworks.remove(network)
            return
        }

        networkLossGraceJob?.cancel()
        activePhysicalNetworks[network] = transport
        val wasWaitingForNetwork = VpnStateHolder.connectionState.value is VpnConnectionState.WaitingForNetwork
        val effective = resolvePreferredPhysicalTransport() ?: transport
        val prev = lastTransportType

        fun triggerRecoveryFromWaiting(targetTransport: NetworkPresetTrigger) {
            persistentRecoveryJob?.cancel()
            persistentRecoveryJob = null
            if (tunLoop != null) {
                triggerSoftReconnect("Сеть восстановлена (${targetTransport.title})")
            } else {
                val srvId = activeServer?.id ?: lastRequestedServerId.get()
                beginConnect(srvId, isServerSwitch = false)
            }
        }

        if (prev == null) {
            lastTransportType = effective
            lastActivePhysicalNetwork.set(network)
            if (effectiveSig.isNotEmpty()) lastActivePhysicalIpv4Sig.set(effectiveSig)
            hadTotalPhysicalNetworkLoss.set(false)
            if (wasWaitingForNetwork) {
                triggerRecoveryFromWaiting(transport)
            }
            return
        }
        val isSameCellularFlap =
            (prev == NetworkPresetTrigger.MOBILE && effective == NetworkPresetTrigger.WEAK_2G) ||
                (prev == NetworkPresetTrigger.WEAK_2G && effective == NetworkPresetTrigger.MOBILE)
        if (isSameCellularFlap && !wasWaitingForNetwork) {
            // Android cellular bandwidth estimates fluctuate constantly (MOBILE <-> WEAK_2G):
            // NEVER trigger a network probe or reconnect on bandwidth estimate noise!
            return
        }

        // Only probe an unvalidated candidate network if it has HIGHER priority than our current transport
        // (e.g., new Wi-Fi while currently on Cellular) — NEVER probe a standby Cellular network while
        // already connected on validated Wi-Fi (prevents Wi-Fi <-> Cellular reconnect ping-pong loops!).
        val isHigherPriorityWifiCandidate =
            transport == NetworkPresetTrigger.WIFI &&
                prev != NetworkPresetTrigger.WIFI &&
                probeDecision == PresetProbeDecision.SHOULD_PROBE
        if (prev != effective || isHigherPriorityWifiCandidate) {
            hadTotalPhysicalNetworkLoss.set(false)
            if (wasWaitingForNetwork) {
                // Even when recovering from WaitingForNetwork, verify unvalidated Wi-Fi before switching!
                if (isValidated || probeDecision == PresetProbeDecision.ALREADY_VERIFIED_USABLE) {
                    lastTransportType = effective
                    lastActivePhysicalNetwork.set(network)
                    if (effectiveSig.isNotEmpty()) lastActivePhysicalIpv4Sig.set(effectiveSig)
                    triggerRecoveryFromWaiting(effective)
                } else {
                    scheduleTransportChangeDebounce(
                        candidateNetwork = network,
                        candidateTransport = transport,
                        resumeFromWaiting = true,
                    )
                }
            } else {
                scheduleTransportChangeDebounce(
                    candidateNetwork = network,
                    candidateTransport = if (isHigherPriorityWifiCandidate) transport else effective,
                )
            }
            return
        }

        // Same transport (e.g., MOBILE -> brief dead spot/handover -> MOBILE, or WIFI AP swap):
        // ONLY react when recovering from genuine total network loss OR when the previously active
        // network actually disappeared and got replaced with a new IPv4 address!
        val recoveredFromFullLoss = hadTotalPhysicalNetworkLoss.compareAndSet(true, false) || wasWaitingForNetwork
        val isPreferredTransport = (effective == transport)
        if (isPreferredTransport && (recoveredFromFullLoss || isNewAvailability)) {
            val prevNet = lastActivePhysicalNetwork.get()
            val prevNetStillAlive = prevNet != null && activePhysicalNetworks.containsKey(prevNet)
            if (prevNet == null || !prevNetStillAlive || recoveredFromFullLoss) {
                lastActivePhysicalNetwork.set(network)
            }
            val prevSig = lastActivePhysicalIpv4Sig.get()
            if (effectiveSig.isNotEmpty() && (prevNet == null || prevNet == network || !prevNetStillAlive || recoveredFromFullLoss)) {
                lastActivePhysicalIpv4Sig.set(effectiveSig)
            }
            val previousNetReplaced = prevNet != null && prevNet != network && !prevNetStillAlive
            val ipSigChanged = prevSig.isNotEmpty() && effectiveSig.isNotEmpty() && prevSig != effectiveSig && (prevNet == network || previousNetReplaced)
            if (wasWaitingForNetwork) {
                triggerRecoveryFromWaiting(transport)
            } else if (recoveredFromFullLoss || (previousNetReplaced && ipSigChanged)) {
                scheduleLinkChangeRefresh(
                    transport = transport,
                    oldIpSig = prevSig.ifEmpty { "old" },
                    newIpSig = effectiveSig.ifEmpty { "new" },
                    afterFullLoss = recoveredFromFullLoss,
                )
            }
        }
    }

    /**
     * Upstream FptnService parity: waits 2s after total physical network loss before switching to
     * [VpnConnectionState.WaitingForNetwork] and releasing the session WakeLock so the phone saves
     * battery while offline and auto-resumes the exact same server when internet returns.
     */
    private fun scheduleNetworkLossGraceCheck() {
        networkLossGraceJob?.cancel()
        networkLossGraceJob = serviceScope.launch {
            delay(2_000L)
            if (isShuttingDown.get() || hasActivePhysicalNetwork()) return@launch
            val srv = activeServer ?: return@launch
            if (VpnStateHolder.connectionState.value is VpnConnectionState.Connected ||
                VpnStateHolder.connectionState.value is VpnConnectionState.Reconnecting
            ) {
                enterWaitingForNetwork(srv, "Нет сети — ждём восстановления…", startRecoveryLoop = true)
            }
        }
    }

    private fun enterWaitingForNetwork(
        server: FptnServer,
        reason: String,
        startRecoveryLoop: Boolean = true,
        fromStall: Boolean = false,
    ) {
        if (isShuttingDown.get()) return
        reconnectGeneration.incrementAndGet()
        reconnectJob?.cancel()
        isReconnectingFlag.set(false)
        powerLockCoordinator.releaseSession()
        VpnStateHolder.updateState(VpnConnectionState.WaitingForNetwork(server = server, reason = reason))
        AppLogStore.info("NetWatch", "Переходим в режим ожидания и автоповтора: $reason (сервер ${server.cleanName} сохранён)")
        val liveSettings = latestSettingsRef.get()
        val hiddenRootMode = isRootSessionActive &&
            liveSettings?.notificationDisplayMode == com.example.domain.model.NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN
        if (!hiddenRootMode) {
            getSystemService(NotificationManager::class.java)?.notify(
                NOTIFICATION_ID,
                buildNotification(
                    title = "Ожидание сети • ${server.cleanName}",
                    subtitle = reason,
                    showReconnectAction = true,
                    reconnectServerId = server.id,
                ),
            )
        }
        if (startRecoveryLoop) {
            startPersistentRecoveryLoop(server, fromStall = fromStall)
        }
    }

    /**
     * Calm, battery-friendly persistent auto-recovery loop while parked in [VpnConnectionState.WaitingForNetwork]:
     * checks periodically if a usable physical network can reach the server and automatically resumes the VPN
     * (in addition to instant wakeups from ConnectivityManager.NetworkCallback when Wi-Fi/4G changes!).
     */
    private fun startPersistentRecoveryLoop(server: FptnServer, fromStall: Boolean = false) {
        persistentRecoveryJob?.cancel()
        persistentRecoveryJob = serviceScope.launch {
            var backoffMs = if (fromStall) 45_000L else 30_000L
            var consecutiveBlackholeProbes = 0
            val maxBlackholeProbes = 8
            while (isActive && !isShuttingDown.get()) {
                // Zero wakeups when screen is OFF and no physical/captive network is attached:
                // ConnectivityManager.NetworkCallback wakes recovery instantaneously when a network returns.
                if (!screenInteractiveFlow.value && activePhysicalNetworks.isEmpty() && rejectedPhysicalNetworks.isEmpty()) {
                    merge(
                        screenInteractiveFlow,
                        com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow,
                        telemetryWakeSignal,
                    ).first {
                        isShuttingDown.get() ||
                            screenInteractiveFlow.value ||
                            com.example.core.lifecycle.AppForegroundTracker.isForeground ||
                            activePhysicalNetworks.isNotEmpty() ||
                            rejectedPhysicalNetworks.isNotEmpty()
                    }
                    if (!isActive || isShuttingDown.get()) break
                    backoffMs = if (fromStall) 45_000L else 30_000L
                    consecutiveBlackholeProbes = 0
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(240_000L)
                if (!isActive || isShuttingDown.get()) break
                if (VpnStateHolder.connectionState.value !is VpnConnectionState.WaitingForNetwork) break
                val liveSettings = latestSettingsRef.get()
                if (liveSettings != null && !liveSettings.reconnectOnFailure) break

                // Prevent unbounded probing on a persistent 0 B/s blackhole while the screen stays on.
                if (fromStall) {
                    consecutiveBlackholeProbes++
                    if (consecutiveBlackholeProbes > maxBlackholeProbes) {
                        AppLogStore.warn(
                            "Reconnect",
                            "Достигнут лимит фоновых проверок ($maxBlackholeProbes) после зависания 0 Б/с — останавливаем цикл автоповтора.",
                        )
                        failAndStop(
                            server = server,
                            errorInfo = VpnErrorInfo(
                                title = "Связь не восстановилась (0 Б/с)",
                                details = "После $maxBlackholeProbes проверок сервер ${server.cleanName} остаётся недоступным на текущей сети.",
                                hint = "Переключите сеть, выберите другой сервер или нажмите «Подключиться» вручную.",
                            ),
                        )
                        break
                    }
                }

                // Periodically re-check rejected networks in case captive portal sign-in completed silently
                val cm = getSystemService(ConnectivityManager::class.java)
                val iter = rejectedPhysicalNetworks.iterator()
                while (iter.hasNext()) {
                    val net = iter.next()
                    val caps = runCatching { cm?.getNetworkCapabilities(net) }.getOrNull()
                    if (caps != null && VpnPhysicalNetworkHelper.isValidatedPhysicalCapabilities(caps)) {
                        iter.remove()
                    }
                }

                val candidateNet = resolvePhysicalNetwork()
                if (candidateNet == null || !hasActivePhysicalNetwork()) continue

                val verdict = VpnPhysicalNetworkHelper.probeCandidateNetworkConnectivity(
                    context = this@FptnVpnService,
                    network = candidateNet,
                    serverHost = server.host,
                    serverPort = server.port,
                    timeoutMs = 2_500,
                )
                if (verdict == NetworkProbeVerdict.USABLE && !isShuttingDown.get()) {
                    AppLogStore.info(
                        "Reconnect",
                        "Фоновая проверка подтвердила связь с ${server.cleanName} — возобновляем туннель…",
                    )
                    if (tunLoop != null) {
                        triggerSoftReconnect("Автовосстановление связи", isWatchdogStall = fromStall)
                    } else {
                        beginConnect(server.id, isServerSwitch = false)
                    }
                    break
                }
            }
        }
    }

    private fun resolvePreferredPhysicalTransport(): NetworkPresetTrigger? {
        if (activePhysicalNetworks.isEmpty()) return null
        val cm = getSystemService(ConnectivityManager::class.java)
        val usableEntries = activePhysicalNetworks.entries.filter { (net, _) ->
            if (net in rejectedPhysicalNetworks) return@filter false
            val caps = runCatching { cm?.getNetworkCapabilities(net) }.getOrNull()
            caps == null || VpnPhysicalNetworkHelper.isUsablePhysicalCapabilities(caps)
        }
        if (usableEntries.isEmpty()) return null

        // Strictly prefer Android-validated networks over unvalidated (e.g. open captive-portal Wi-Fi)
        val validatedEntries = usableEntries.filter { (net, _) ->
            val caps = runCatching { cm?.getNetworkCapabilities(net) }.getOrNull()
            caps != null && VpnPhysicalNetworkHelper.isValidatedPhysicalCapabilities(caps)
        }
        val pool = validatedEntries.ifEmpty { usableEntries }.map { it.value }
        return when {
            NetworkPresetTrigger.WIFI in pool -> NetworkPresetTrigger.WIFI
            NetworkPresetTrigger.MOBILE in pool -> NetworkPresetTrigger.MOBILE
            NetworkPresetTrigger.WEAK_2G in pool -> NetworkPresetTrigger.WEAK_2G
            else -> null
        }
    }

    private fun scheduleTransportChangeDebounce(
        candidateNetwork: Network?,
        candidateTransport: NetworkPresetTrigger,
        resumeFromWaiting: Boolean = false,
    ) {
        // Debounce brief Wi-Fi <-> 4G/5G flickers (configurable settle window) AND actively verify
        // that the new network actually works (not a captive portal / registration page!) BEFORE
        // changing the active Network Preset or touching a live VPN tunnel!
        linkChangeDebounceJob?.cancel()
        networkDebounceJob?.cancel()
        networkDebounceJob = serviceScope.launch {
            val container = (application as FptnApplication).container
            val debounceSec = container.repository.getSettings().networkSwitchDebounceSec.coerceIn(1, 10)
            delay(debounceSec * 1000L)
            if (isShuttingDown.get()) return@launch

            val targetNet = candidateNetwork?.takeIf {
                activePhysicalNetworks.containsKey(it) || it !in rejectedPhysicalNetworks
            } ?: resolvePhysicalNetwork()
            val cm = getSystemService(ConnectivityManager::class.java)
            if (targetNet != null) {
                val netKey = VpnPhysicalNetworkHelper.networkKey(targetNet)
                val lpSig = activePhysicalLinkSignatures[targetNet]
                    ?: runCatching { cm?.getLinkProperties(targetNet) }.getOrNull()
                        ?.let { extractIpv4LinkSignature(it) }.orEmpty()
                val srv = activeServer
                val verdict = VpnPhysicalNetworkHelper.probeCandidateNetworkConnectivity(
                    context = this@FptnVpnService,
                    network = targetNet,
                    serverHost = srv?.host,
                    serverPort = srv?.port ?: 443,
                    timeoutMs = 2_500,
                )
                presetSwitchGuard.recordProbeVerdict(
                    networkKey = netKey,
                    linkSignature = lpSig,
                    transport = candidateTransport,
                    verdict = verdict,
                )
                if (verdict != NetworkProbeVerdict.USABLE) {
                    rejectedPhysicalNetworks.add(targetNet)
                    val reasonText = if (verdict == NetworkProbeVerdict.CAPTIVE_PORTAL) {
                        "требуется авторизация (captive portal)"
                    } else {
                        "нет доступа к интернету/серверу"
                    }
                    AppLogStore.warn(
                        "Preset",
                        "Автопроверка сети ${candidateTransport.title} не пройдена ($reasonText) — пресет НЕ меняем, текущее соединение сохранено",
                    )
                    return@launch
                } else {
                    rejectedPhysicalNetworks.remove(targetNet)
                    lastActivePhysicalNetwork.set(targetNet)
                    if (lpSig.isNotEmpty()) lastActivePhysicalIpv4Sig.set(lpSig)
                    AppLogStore.info(
                        "Preset",
                        "Автопроверка сети ${candidateTransport.title} пройдена — сеть рабочая, применяем переход",
                    )
                }
            }

            val livePreferredAfterDelay = resolvePreferredPhysicalTransport()
            if (!resumeFromWaiting &&
                livePreferredAfterDelay == NetworkPresetTrigger.WIFI &&
                candidateTransport != NetworkPresetTrigger.WIFI
            ) {
                // Wi-Fi is active and validated; never downgrade to standby Cellular!
                return@launch
            }
            val confirmed = candidateTransport
            if (!resumeFromWaiting && confirmed == lastTransportType) return@launch
            val oldTransport = lastTransportType
            val isCellularBandwidthOnly =
                (oldTransport == NetworkPresetTrigger.MOBILE && confirmed == NetworkPresetTrigger.WEAK_2G) ||
                    (oldTransport == NetworkPresetTrigger.WEAK_2G && confirmed == NetworkPresetTrigger.MOBILE)
            if (!resumeFromWaiting && isCellularBandwidthOnly) {
                return@launch
            }
            lastTransportType = confirmed
            AppLogStore.info("NetWatch", "Смена проверенной сети: ${oldTransport?.title ?: "?"} → ${confirmed.title} (выдержка ${debounceSec}с)")
            val currentSettings = container.repository.getSettings()
            var reason = "Смена сети (${confirmed.title})"
            var presetChangedTunnelParams = false
            // Always honor Wi-Fi <-> Mobile auto-switch triggers when enabled, while keeping
            // every manually edited parameter and active server untouchable!
            val netSwitchPreset = VpnPresetAutoSwitchHelper.evaluateAutoSwitch(
                currentSettings = currentSettings,
                previousTransport = oldTransport,
                confirmedTransport = confirmed,
                sniCatalog = com.example.vpn.sni.SniAutoScanner.loadOfficialSniCatalog(applicationContext),
                allowMatchWhenActiveMismatches = false,
            )
            if (netSwitchPreset.applied && netSwitchPreset.matchedPreset != null) {
                val matched = netSwitchPreset.matchedPreset
                val dailySni = netSwitchPreset.dailySniApplied
                latestSettingsRef.set(netSwitchPreset.updatedSettings)
                container.repository.updateSettings { current ->
                    current.applyPreset(matched, respectManualOverrides = true, dailySniOverride = dailySni).let { next ->
                        if (dailySni != null && !dailySni.equals(current.customSni, ignoreCase = true)) {
                            next.copy(lastDailySniRotationMillis = netSwitchPreset.updatedSettings.lastDailySniRotationMillis)
                        } else {
                            next
                        }
                    }
                }
                reason = "Смена сети → пресет «${matched.name}»"
                presetChangedTunnelParams = netSwitchPreset.tunnelParamsChanged
                AppLogStore.info("Preset", "$reason (ручные настройки сохранены)")
            }
            if (isRootSessionActive) {
                val handoverMtu = when (confirmed) {
                    NetworkPresetTrigger.WEAK_2G -> 1280
                    NetworkPresetTrigger.MOBILE -> minOf(activeSessionMtu, 1360)
                    else -> activeSessionMtu
                }
                val validatedNet = targetNet ?: resolvePhysicalNetwork()
                bindProcessToPhysicalNetworkSafe(if (hasActiveSecondaryVpn()) validatedNet else null)
                RootShellManager.refreshRoutingOnNetworkChange(
                    mtu = handoverMtu,
                    preferredPhysicalInterface = resolveValidatedPhysicalInterfaceName(validatedNet),
                )
            } else {
                runCatching { setUnderlyingNetworks(null) }
            }
            if (resumeFromWaiting) {
                persistentRecoveryJob?.cancel()
                persistentRecoveryJob = null
                if (tunLoop != null) {
                    triggerSoftReconnect(reason)
                } else {
                    val srvId = activeServer?.id ?: lastRequestedServerId.get()
                    beginConnect(srvId, isServerSwitch = false)
                }
                return@launch
            }
            // Same underlying cellular interface (MOBILE <-> WEAK_2G bandwidth estimate fluctuation):
            // NEVER tear down an active live WebSocket! Just update watchdog thresholds smoothly in-place.
            val isSameCellularTransport =
                (oldTransport == NetworkPresetTrigger.MOBILE && confirmed == NetworkPresetTrigger.WEAK_2G) ||
                    (oldTransport == NetworkPresetTrigger.WEAK_2G && confirmed == NetworkPresetTrigger.MOBILE)
            val wsCurrentlyAlive = activeNativeWsRef.get()?.isStarted() == true
            if (isSameCellularTransport && wsCurrentlyAlive) {
                stallWatchdog = createWatchdogForSettings(currentSettings, confirmed)
                AppLogStore.info(
                    "NetWatch",
                    "Адаптация параметров мобильной сети (${oldTransport.title} → ${confirmed.title}) без разрыва туннеля",
                )
            } else if (currentSettings.reconnectOnNetworkChange || presetChangedTunnelParams) {
                triggerSoftReconnect(reason)
            } else {
                // Even without reconnect, adapt watchdog thresholds to the new transport
                stallWatchdog = createWatchdogForSettings(currentSettings, confirmed)
            }
        }
    }

    private fun unregisterNetworkWatcher() {
        unregisterSecondaryVpnWatcher()
        networkDebounceJob?.cancel()
        networkDebounceJob = null
        linkChangeDebounceJob?.cancel()
        linkChangeDebounceJob = null
        networkLossGraceJob?.cancel()
        networkLossGraceJob = null
        activePhysicalNetworks.clear()
        activePhysicalLinkSignatures.clear()
        rejectedPhysicalNetworks.clear()
        activeSecondaryVpnNetworks.clear()
        presetSwitchGuard.clear()
        hadTotalPhysicalNetworkLoss.set(false)
        lastActivePhysicalNetwork.set(null)
        lastActivePhysicalIpv4Sig.set("")
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.unregisterNetworkCallback(cb)
        }
    }

    private fun hasActiveSecondaryVpn(): Boolean =
        activeSecondaryVpnNetworks.isNotEmpty() ||
            seenKernelSecondaryIfaces.isNotEmpty() ||
            (isRootSessionActive && VpnPhysicalNetworkHelper.collectActiveVpnInterfaceNames(applicationContext).isNotEmpty())

    private fun resolveValidatedPhysicalInterfaceName(physNet: Network? = resolvePhysicalNetwork()): String? =
        VpnPhysicalNetworkHelper.resolvePhysicalInterfaceName(applicationContext, physNet)

    private fun hasActivePhysicalNetwork(): Boolean =
        VpnPhysicalNetworkHelper.hasActivePhysicalNetwork(
            context = this,
            hasRegisteredCallback = networkCallback != null,
            activePhysicalNetworks = activePhysicalNetworks,
            rejectedNetworks = rejectedPhysicalNetworks,
        )

    private fun detectCurrentPhysicalTransport(): NetworkPresetTrigger? =
        VpnPhysicalNetworkHelper.detectCurrentPhysicalTransport(
            context = this,
            preferredTrackedTransport = resolvePreferredPhysicalTransport(),
            rejectedNetworks = rejectedPhysicalNetworks,
        )

    /**
     * Anchors a native socket FD directly to the active non-VPN physical network (Wi-Fi/Cellular)
     * in Root Stealth mode via a short-lived dup FD so `SO_MARK` gets the real physical netId and
     * source IP from packet #1, preventing routing deadlocks when another Android VPN (`tun0`) runs on top.
     */
    private fun bindRawSocketFdToPhysicalNetwork(rawFd: Int) {
        if (rawFd < 0) return
        val physNet = resolvePhysicalNetwork() ?: return
        runCatching {
            ParcelFileDescriptor.fromFd(rawFd).use { dupPfd ->
                physNet.bindSocket(dupPfd.fileDescriptor)
            }
        }
    }

    private fun bindSocketToPhysicalNetwork(socket: java.net.Socket) {
        val physNet = resolvePhysicalNetwork() ?: return
        runCatching {
            physNet.bindSocket(socket)
        }
    }

    /**
     * Binds (or clears with `null`) FPTN's process-wide default network to the physical non-VPN
     * network in Root Stealth mode so native C++ `NativeHttpsClient`, `NativeWebSocket`, and
     * `getaddrinfo()` NEVER route into a secondary Android `VpnService` (`tun0`)!
     */
    private fun bindProcessToPhysicalNetworkSafe(network: Network?) {
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return
            cm.bindProcessToNetwork(network)
        }
    }

    private fun failAndStop(
        server: FptnServer?,
        errorInfo: VpnErrorInfo,
        suggestedBackupServer: FptnServer? = null,
    ) {
        AppLogStore.error("VpnService", "${errorInfo.title}: ${errorInfo.details}")
        VpnStateHolder.updateState(
            VpnConnectionState.Error(
                message = errorInfo.details,
                server = server,
                errorInfo = errorInfo,
            ),
        )
        showDisconnectAlertNotification(
            server = server,
            errorInfo = errorInfo,
            suggestedBackupServer = suggestedBackupServer,
        )
        stopTunnelAndService(errorInfo.details, preserveError = true)
    }

    private fun establishTunInterface(
        server: FptnServer,
        settings: VpnSettings,
        effectiveMtu: Int,
        currentTransport: NetworkPresetTrigger?,
        clientTunIp: String,
        dnsServer: String,
        fallbackServerDnsIpv4: String? = null,
        dnsServerIpv6: String?,
        resolvedServerIpv4: String?,
        protectedPackages: Set<String>,
        extraDirectIpv4s: Set<String> = emptySet(),
        extraVpnIpv4s: Set<String> = emptySet(),
        allowOverrideRu: Boolean = false,
        precomputedRegionBypassCidrs: List<CidrBlock>? = null,
    ): ParcelFileDescriptor? = VpnTunConfigurator.establishTunInterface(
        builder = Builder(),
        ownPackageName = packageName,
        server = server,
        settings = settings,
        effectiveMtu = effectiveMtu,
        currentTransport = currentTransport,
        clientTunIp = clientTunIp,
        dnsServer = dnsServer,
        fallbackServerDnsIpv4 = fallbackServerDnsIpv4,
        dnsServerIpv6 = dnsServerIpv6,
        resolvedServerIpv4 = resolvedServerIpv4,
        protectedPackages = protectedPackages,
        extraDirectIpv4s = extraDirectIpv4s,
        extraVpnIpv4s = extraVpnIpv4s,
        allowOverrideRu = allowOverrideRu,
        precomputedRegionBypassCidrs = precomputedRegionBypassCidrs,
    )

    private fun createConfiguredTunLoop(
        tunFd: ParcelFileDescriptor,
        params: StandardTunSessionParams,
    ): TunPacketLoop {
        refreshStrictPrivateDnsFlag()
        val tlsReassembler = com.example.vpn.tunnel.TlsClientHelloReassembler()
        lateinit var loop: TunPacketLoop
        loop = TunPacketLoop(
            tunInterface = tunFd,
            onOutboundPacket = { packet, len ->
                val ipVersion = TunnelDohResolver.getIpVersion(packet, len)
                if (ipVersion == 6 && !params.allowIpv6Session) {
                    TunnelDohResolver.trySynthesizeIcmpv6AdminProhibited(packet, len)?.let { icmpErr ->
                        loop.writeInboundPacket(icmpErr)
                    }
                    return@TunPacketLoop
                }
                // Ultra-fast hot path for 99%+ of regular streaming/download packets:
                // IPv4 non-DNS, non-DoT(853), non-TLS-ClientHello (any port, incl. 2-segment fragments)
                // skip settings/AdAway/DNS inspection completely.
                if (ipVersion == 4 && len >= 24) {
                    val protoFast = packet[9].toInt() and 0xFF
                    val ihlCheck = (packet[0].toInt() and 0x0F) * 4
                    val dstPortFast = if (ihlCheck >= 20 && len >= ihlCheck + 4) {
                        ((packet[ihlCheck + 2].toInt() and 0xFF) shl 8) or (packet[ihlCheck + 3].toInt() and 0xFF)
                    } else {
                        -1
                    }
                    val isTlsClientHelloOrFragment = protoFast == 6 && (
                        tlsReassembler.hasPendingFlow(packet, len, ihlCheck) ||
                            com.example.vpn.tunnel.TlsSniInspector.looksLikeTlsClientHelloStart(packet, len, ihlCheck)
                        )
                    val needsPacketInspection = (protoFast == 17 && dstPortFast == 53) ||
                        (protoFast == 6 && dstPortFast == 853) ||
                        isTlsClientHelloOrFragment
                    if (!needsPacketInspection) {
                        if (multiServerManager?.tryRouteOutboundPacket(packet, len) != true) {
                            sendPacketToActiveWs(packet, len)
                        }
                        return@TunPacketLoop
                    }
                }
                val liveSettingsSnapshot = latestSettingsRef.get() ?: params.settings
                val adAwayInspecting = com.example.vpn.adaway.AdAwayTunnelDnsFilter.shouldInspectDnsPackets()
                val needsSplitDnsInterception = dohResolver != null ||
                    adAwayInspecting ||
                    params.effectiveRegion != BypassRegion.NONE ||
                    liveSettingsSnapshot.customDirectDomains.isNotEmpty() ||
                    liveSettingsSnapshot.customVpnDomains.isNotEmpty()
                // Force Opportunistic Android Private DNS (DoT TCP:853) to fall back cleanly to
                // in-tunnel UDP:53 so Split-DNS, AdAway, and DNS Query Log work reliably.
                // NEVER reset TCP:853 when user explicitly enabled Strict Private DNS hostname mode!
                if (!isStrictPrivateDnsActive && needsSplitDnsInterception && TunnelDohResolver.isIpv4TcpPort853(packet, len)) {
                    TunnelDohResolver.trySynthesizeIpv4TcpRst(packet, len)?.let { rst ->
                        loop.writeInboundPacket(rst)
                    }
                    return@TunPacketLoop
                }
                val isDnsUdp = TunnelDohResolver.isIpv4UdpDnsQuery(packet, len)
                var queriedDomain: String? = null
                if (isDnsUdp) {
                    queriedDomain = TunnelDohResolver.extractDnsQueryDomain(packet, len)
                    val isVpnServerDomain = queriedDomain != null &&
                        queriedDomain.equals(params.server.host.trim(), ignoreCase = true)

                    // Unified AdAway in-tunnel DNS blocker & live DNS query logger (works in ALL modes,
                    // including Root hosts mode). Never blocks the active VPN server's own hostname.
                    if (adAwayInspecting && !isVpnServerDomain) {
                        val adAwayReply = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(packet, len)
                        if (adAwayReply != null) {
                            loop.writeInboundPacket(adAwayReply)
                            return@TunPacketLoop
                        }
                    }
                    val isDirectDomain = isVpnServerDomain || (
                        queriedDomain != null && SmartRfRouter.decideForDomain(
                            domain = queriedDomain,
                            smartRfEnabled = !params.allowOverrideRu,
                            bypassRegion = params.effectiveRegion,
                            customDirectDomains = liveSettingsSnapshot.customDirectDomains,
                            customVpnDomains = params.permittedCustomVpnDomains,
                            allowOverrideRu = params.allowOverrideRu,
                        ) == com.example.domain.routing.RouteDecision.DIRECT_RF
                    )

                    // For direct (.ru / regional / custom-direct) domains OR when IPv6 is disabled,
                    // return empty AAAA & HTTPS/SVCB NODATA immediately so Chrome/Android 13+ never
                    // follows `ipv6hint` into `::/0` VPN instead of IPv4 bypass routes!
                    if (isDirectDomain || !params.allowIpv6Session) {
                        val aaaaNodata = TunnelDohResolver.trySynthesizeEmptyAaaaReply(
                            packet = packet,
                            length = len,
                            includeHttpsSvcb = isDirectDomain || !params.allowIpv6Session,
                        )
                        if (aaaaNodata != null) {
                            loop.writeInboundPacket(aaaaNodata)
                            return@TunPacketLoop
                        }
                    }

                    // Live Split-DNS for DIRECT_RF domains (.ru/.рф/RU banks/customDirectDomains):
                    // 1. Check zero-latency lock-free cache first so burst page loads never saturate coroutines.
                    // 2. On cache miss, resolve directly via physical network so Russian GeoDNS returns true
                    //    local IPv4s, install dynamic /32 bypass in Root OR refresh Standard TUN excludeRoutes!
                    if (isDirectDomain) {
                        val cachedDirect = TunnelDohResolver.tryDirectSplitDnsCacheLookup(packet, len)
                        if (cachedDirect != null) {
                            val (replyPacket, cachedIps) = cachedDirect
                            if (cachedIps.isNotEmpty() && !isVpnServerDomain) {
                                handleNewlyLearnedDirectIps(cachedIps, params)
                            }
                            loop.writeInboundPacket(replyPacket)
                            return@TunPacketLoop
                        }
                        val copy = packet.copyOf(len)
                        launchBoundedDnsTask(
                            dispatcher = Dispatchers.IO,
                            onOverload = { sendPacketToActiveWs(copy, len) },
                        ) {
                            val livePhysNet = resolvePhysicalNetwork()
                            val livePhysDns = if (livePhysNet != null) {
                                resolvePhysicalDnsIpv4s(livePhysNet)
                            } else {
                                params.physicalUpstreamDnsIpv4s
                            }
                            val liveHostResolver: (String) -> Array<InetAddress> = { host ->
                                if (livePhysNet != null) {
                                    runCatching { livePhysNet.getAllByName(host) }
                                        .getOrElse { InetAddress.getAllByName(host) }
                                } else {
                                    params.physicalHostResolver(host)
                                }
                            }
                            val directRes = TunnelDohResolver.forwardUdpDnsDirectly(
                                packet = copy,
                                length = len,
                                upstreamDnsIpv4s = livePhysDns,
                                protectDatagramSocket = { sock ->
                                    if (isRootSessionActive) true else protect(sock)
                                },
                                bindDatagramSocket = { sock ->
                                    livePhysNet?.bindSocket(sock)
                                },
                                fallbackHostResolver = liveHostResolver,
                            )
                            if (directRes != null) {
                                val (replyPacket, resolvedIps) = directRes
                                if (resolvedIps.isNotEmpty() && !isVpnServerDomain) {
                                    handleNewlyLearnedDirectIps(resolvedIps, params)
                                }
                                (tunLoop ?: loop).writeInboundPacket(replyPacket)
                            } else {
                                sendPacketToActiveWs(copy, len)
                            }
                        }
                        return@TunPacketLoop
                    }
                } else if (ipVersion == 4 &&
                    len >= 41 &&
                    (packet[9].toInt() and 0xFF) == 6 &&
                    (adAwayInspecting || params.effectiveRegion != BypassRegion.NONE || liveSettingsSnapshot.customDirectDomains.isNotEmpty())
                ) {
                    // Inspect TLS ClientHello SNI on any TCP port, including 2-segment fragmented handshakes.
                    val sniHost = tlsReassembler.inspectIpv4TcpPacket(packet, len)
                    if (sniHost != null) {
                        val isVpnServerSni = sniHost.equals(params.server.host.trim(), ignoreCase = true)
                        if (adAwayInspecting && !isVpnServerSni) {
                            val rstReply = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptTlsSniPacket(
                                sniHost = sniHost,
                                packet = packet,
                                length = len,
                            )
                            if (rstReply != null) {
                                loop.writeInboundPacket(rstReply)
                                return@TunPacketLoop
                            }
                        }
                        if (SmartRfRouter.decideForDomain(
                                domain = sniHost,
                                smartRfEnabled = !params.allowOverrideRu,
                                bypassRegion = params.effectiveRegion,
                                customDirectDomains = liveSettingsSnapshot.customDirectDomains,
                                customVpnDomains = params.permittedCustomVpnDomains,
                                allowOverrideRu = params.allowOverrideRu,
                            ) == com.example.domain.routing.RouteDecision.DIRECT_RF
                        ) {
                            val dstIp = "${packet[16].toInt() and 0xFF}.${packet[17].toInt() and 0xFF}.${packet[18].toInt() and 0xFF}.${packet[19].toInt() and 0xFF}"
                            val alreadyKnown = synchronized(learnedDirectBypassIps) { dstIp in learnedDirectBypassIps }
                            if (!alreadyKnown && !SmartRfRouter.isTelegramIp(dstIp) && dstIp !in params.allServerIpv4s) {
                                launchBoundedDnsTask(
                                    dispatcher = Dispatchers.IO,
                                    onOverload = {},
                                ) {
                                    handleNewlyLearnedDirectIps(listOf(dstIp), params)
                                }
                            }
                        }
                    }
                }

                val secondaryDnsTargetId = if (isDnsUdp && queriedDomain != null) {
                    multiServerManager?.onOutboundDnsQuery(packet, len, queriedDomain)
                } else {
                    null
                }

                // Per-App / Per-Domain Custom DNS (IPv4 or DoH) - works standalone on Main VPN
                // AND layered on top of apps/domains routed to a secondary server!
                val customDnsRule = if (isDnsUdp && queriedDomain != null) {
                    multiServerManager?.findCustomDnsRuleForOutboundQuery(packet, len, queriedDomain)
                } else {
                    null
                }
                if (customDnsRule != null) {
                    val copy = packet.copyOf(len)
                    val mgrSnapshot = multiServerManager
                    launchBoundedDnsTask(
                        dispatcher = Dispatchers.IO,
                        onOverload = { sendPacketToActiveWs(copy, len) },
                    ) {
                        val livePhysNet = resolvePhysicalNetwork()
                        val customReply = mgrSnapshot?.resolveCustomDnsPacket(
                            rule = customDnsRule,
                            packet = copy,
                            length = len,
                            protectTcpSocket = { sock ->
                                if (isRootSessionActive) {
                                    livePhysNet?.bindSocket(sock)
                                    true
                                } else {
                                    protect(sock)
                                }
                            },
                            protectUdpSocket = { sock ->
                                if (isRootSessionActive) true else protect(sock)
                            },
                            bindUdpSocket = { sock ->
                                livePhysNet?.bindSocket(sock)
                            },
                            blockAaaa = !params.allowIpv6Session,
                        )
                        if (customReply != null) {
                            // Feed resolved IPs into MultiServer cache so if this rule also targets
                            // a secondary VPN server, subsequent flows route seamlessly to that server!
                            mgrSnapshot.inspectInboundDnsReplyPacket(customReply, customReply.size)
                            (tunLoop ?: loop).writeInboundPacket(customReply)
                        } else if (secondaryDnsTargetId != null &&
                            mgrSnapshot?.sendDnsQueryToSecondaryServer(secondaryDnsTargetId, copy, len) == true
                        ) {
                            // Fallback cleanly to secondary server's DNS
                        } else {
                            sendPacketToActiveWs(copy, len)
                        }
                    }
                    return@TunPacketLoop
                }

                val resolver = dohResolver
                if (resolver != null && isDnsUdp) {
                    // When Smart DNS (DoH) is active, let DoH resolve cleanly (never send virtual DoH
                    // dstIp raw into a secondary server!) and learn returned IPs into MultiServer cache.
                    val copy = packet.copyOf(len)
                    launchBoundedDnsTask(
                        dispatcher = Dispatchers.IO,
                        onOverload = { sendPacketToActiveWs(copy, len) },
                    ) {
                        val reply = resolver.tryHandleDnsPacket(copy, len)
                        if (reply != null) {
                            multiServerManager?.inspectInboundDnsReplyPacket(reply, reply.size)
                            (tunLoop ?: loop).writeInboundPacket(reply)
                        } else {
                            sendPacketToActiveWs(copy, len)
                        }
                    }
                } else if (isDnsUdp && secondaryDnsTargetId != null &&
                    multiServerManager?.sendDnsQueryToSecondaryServer(secondaryDnsTargetId, packet, len) == true
                ) {
                    // DNS query NAT-rewritten to secondary server's own DNS IP and sent over secondary tunnel
                    return@TunPacketLoop
                } else {
                    if (multiServerManager?.tryRouteOutboundPacket(packet, len) != true) {
                        sendPacketToActiveWs(packet, len)
                    }
                }
            },
            onStopped = {
                AppLogStore.info("TunLoop", "TUN-интерфейс закрыт и освобождён")
            },
            onTunWriteFailure = { ex ->
                // Ignore expected write failures from superseded TUN loops during seamless route refresh
                if (tunLoop !== loop) return@TunPacketLoop
                if (!isShuttingDown.get()) {
                    val now = System.currentTimeMillis()
                    val prev = lastTunWriteFailureReconnectMs.get()
                    if (now - prev >= 5_000L && lastTunWriteFailureReconnectMs.compareAndSet(prev, now)) {
                        AppLogStore.warn("TunLoop", "Сбой записи в TUN (${ex.message}, root=$isRootSessionActive) — переподключение сессии…")
                        activeServer?.id?.let { srvId ->
                            serviceScope.launch { beginConnect(srvId, isServerSwitch = false) }
                        }
                    }
                }
            },
        )
        return loop
    }

    /**
     * Newly learned direct IPv4s in Standard VpnService mode are persisted via GeoIpDatabaseManager
     * and take effect cleanly on the next connect without calling `VpnService.Builder.establish()`
     * mid-session (which swaps the TUN FD and causes active TCP connections to reset).
     */
    private fun scheduleStandardTunRouteRefresh(newIps: List<String>) {
        if (newIps.isEmpty() || isShuttingDown.get() || isRootSessionActive) return
        AppLogStore.info(
            "Routing",
            "Сохранено прямых IP-адресов (+${newIps.size}); будут применены при следующем подключении без разрыва текущей сессии",
        )
    }

    /**
     * Filters newly discovered direct IPv4s against Telegram/server/already-covered GeoIP CIDRs,
     * persists them to disk, installs instant zero-disruption kernel bypass in Root mode, and
     * batches Standard VpnService TUN route refreshes cleanly without disrupting active page loads.
     */
    private fun handleNewlyLearnedDirectIps(
        candidates: Collection<String>,
        params: StandardTunSessionParams,
    ) {
        if (candidates.isEmpty()) return
        val uncoveredDirectIps = ArrayList<String>(candidates.size)
        for (rawIp in candidates) {
            val ip = rawIp.trim()
            if (ip.isEmpty() || ip in params.allServerIpv4s || ip == params.dnsServer) continue
            val ipLong = CidrBlock.parseIpv4(ip) ?: continue
            if (SmartRfRouter.isTelegramIpv4Long(ipLong)) continue
            if (params.regionBypassCidrIndex.contains(ipLong)) continue
            uncoveredDirectIps.add(ip)
        }
        if (uncoveredDirectIps.isEmpty()) return

        val newlyLearned = mutableListOf<String>()
        synchronized(learnedDirectBypassIps) {
            for (ip in uncoveredDirectIps) {
                if (ip in learnedDirectBypassIps) continue
                while (learnedDirectBypassIps.size >= 512) {
                    val oldest = learnedDirectBypassIps.iterator()
                    if (oldest.hasNext()) {
                        oldest.next()
                        oldest.remove()
                    } else {
                        break
                    }
                }
                if (learnedDirectBypassIps.add(ip)) {
                    newlyLearned.add(ip)
                }
            }
        }
        if (newlyLearned.isEmpty()) return

        com.example.data.remote.GeoIpDatabaseManager.recordLearnedDirectIps(
            applicationContext,
            newlyLearned,
        )
        if (isRootSessionActive) {
            RootShellManager.addDynamicDirectBypassIps(newlyLearned)
        } else {
            val pendingCount = synchronized(installedStandardDirectIps) {
                synchronized(learnedDirectBypassIps) {
                    learnedDirectBypassIps.count { it !in installedStandardDirectIps }
                }
            }
            // Batch >= 24 uncovered IPs before swapping Standard TUN FD so active TCP streams
            // aren't periodically reset by VpnService.Builder.establish() while browsing.
            if (pendingCount >= 24) {
                scheduleStandardTunRouteRefresh(newlyLearned)
            }
        }
    }

    private fun resolveExcludedUids(settings: VpnSettings, protectedPackages: Set<String>): Set<Int> =
        VpnTunConfigurator.resolveExcludedUids(packageManager, settings, protectedPackages)

    private fun resolveIncludedUids(settings: VpnSettings, protectedPackages: Set<String>): Set<Int> =
        VpnTunConfigurator.resolveIncludedUids(packageManager, settings, protectedPackages)

    private fun resolveSystemConnectivityBypassUids(): Set<Int> =
        VpnTunConfigurator.resolveSystemConnectivityBypassUids(packageManager)

    private fun sendPacketToActiveWs(packet: ByteArray, len: Int, countAsTraffic: Boolean = true) {
        val ws = activeNativeWsRef.get()
        if (ws == null) {
            if (countAsTraffic && !isReconnectingFlag.get()) {
                nativeWsSendFailures.incrementAndGet()
            }
            return
        }
        val sent = ws.send(packet, len.toLong())
        if (sent) {
            if (countAsTraffic) {
                nativeWsTxBytes.addAndGet(len.toLong())
                nativeWsTxPackets.incrementAndGet()
            }
        } else if (countAsTraffic && !isReconnectingFlag.get() && ws.isStarted()) {
            // Official FptnConnection parity: when C++ is doing its 200ms internal reconnect,
            // isStarted() is briefly false and send() silently drops packets without counting as fatal failure.
            nativeWsSendFailures.incrementAndGet()
        }
    }

    private fun releaseNativeWsAsync(ws: NativeWebSocketClientImpl) {
        wsCleanupExecutor.execute {
            runCatching { ws.stop() }
            runCatching { ws.release() }
        }
    }

    private fun startTelemetryAndWatchdogLoop(server: FptnServer, initialSettings: VpnSettings) {
        telemetryJob?.cancel()
        latestSettingsRef.set(initialSettings)
        lastWsRxAtMillis.set(System.currentTimeMillis())
        telemetryJob = serviceScope.launch {
            val container = (application as FptnApplication).container
            var prevRx = 0L
            var prevTx = 0L
            var prevWsRx = nativeWsRxBytes.get()
            var prevWsTx = nativeWsTxBytes.get()
            var prevWsTxPkts = nativeWsTxPackets.get()
            var prevWsFail = nativeWsSendFailures.get()
            var lastSensitivity = initialSettings.watchdogSensitivity
            var lastProbeSec = initialSettings.watchdogProbeSec
            var lastStallSec = initialSettings.watchdogStallSec
            var lastCooldownSec = initialSettings.watchdogCooldownSec
            var idleSecondsWithoutWsTraffic = 0
            var consecutiveUnansweredKeepalives = 0
            var consecutiveWsNotStartedSec = 0
            screenInteractiveFlow.value = com.example.core.lifecycle.AppForegroundTracker.isScreenInteractive(this@FptnVpnService)
            var wasScreenOn = screenInteractiveFlow.value
            var wasForeground = com.example.core.lifecycle.AppForegroundTracker.isForeground
            var wakeProbePendingUntilMs = 0L
            var elapsedSinceHealthLogSec = 0
            var lastNotificationUpdateAtMs = 0L
            var lastNotificationRenderKey = ""
            var lastTickElapsedMs = SystemClock.elapsedRealtime()
            var prevHadActiveTransfer = false
            val cachedNotificationManager = getSystemService(NotificationManager::class.java)
            val smartHealthEvaluator = com.example.domain.vpn.SmartTunnelHealthEvaluator()
            val smartHealthProbeInFlight = AtomicBoolean(false)

            while (isActive && !isShuttingDown.get()) {
                val actualScreenOn = com.example.core.lifecycle.AppForegroundTracker.isScreenInteractive(this@FptnVpnService)
                if (screenInteractiveFlow.value != actualScreenOn) {
                    screenInteractiveFlow.value = actualScreenOn
                }
                val preScreenOn = actualScreenOn
                val preForeground = com.example.core.lifecycle.AppForegroundTracker.isForeground
                val preUiVisible = preForeground && preScreenOn
                val preSettings = latestSettingsRef.get() ?: initialSettings
                val preNeedsBgSpeedNotif = preSettings.notificationDisplayMode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
                    preSettings.showTrafficInNotification
                val preWatchingStall = preScreenOn && (stallWatchdog.isTrackingSilence() || wakeProbePendingUntilMs > 0L)
                val needsKeepaliveWhileScreenOff = preSettings.enableStallWatchdog && preSettings.keepaliveIntervalSec > 0

                // ZERO-WAKEUP EVENT-DRIVEN SLEEP:
                // 1) Screen OFF (and user didn't explicitly request UDP keepalive): suspend indefinitely
                //    until ACTION_SCREEN_ON / app foreground / settings change -> 0 CPU wakeups/hour!
                // 2) Screen ON in background with live speed notification & watchdog OFF: suspend
                //    indefinitely until user returns to the app or changes settings -> 0 background wakeups!
                var wokeFromIndefiniteSleep = false
                if (!preScreenOn && !needsKeepaliveWhileScreenOff) {
                    merge(
                        screenInteractiveFlow,
                        com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow,
                        telemetryWakeSignal,
                    ).first {
                        isShuttingDown.get() ||
                            screenInteractiveFlow.value ||
                            com.example.core.lifecycle.AppForegroundTracker.isForeground ||
                            run {
                                val s = latestSettingsRef.get() ?: initialSettings
                                s.enableStallWatchdog && s.keepaliveIntervalSec > 0
                            }
                    }
                    if (!isActive || isShuttingDown.get()) break
                    wokeFromIndefiniteSleep = true
                } else if (preScreenOn && !preUiVisible && !preNeedsBgSpeedNotif && !preSettings.enableStallWatchdog && !preWatchingStall) {
                    merge(
                        screenInteractiveFlow,
                        com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow,
                        telemetryWakeSignal,
                    ).first {
                        isShuttingDown.get() ||
                            !screenInteractiveFlow.value ||
                            com.example.core.lifecycle.AppForegroundTracker.isForeground ||
                            run {
                                val s = latestSettingsRef.get() ?: initialSettings
                                s.enableStallWatchdog ||
                                    (s.notificationDisplayMode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED && s.showTrafficInNotification)
                            }
                    }
                    if (!isActive || isShuttingDown.get()) break
                    wokeFromIndefiniteSleep = true
                } else {
                    // Responsive yet ultra-low-power cadence:
                    // - App UI visible: 1s (smooth live graph & timer)
                    // - Background + Screen ON + live speed notification: 4s active / 6s idle (matches 4s minNotifIntervalMs, 0 wasted wakes)
                    // - Active stall confirmation: 2s
                    // - Background + Screen ON + explicit Stall Watchdog only: 12s
                    // - Screen OFF: 0 wakeups/hr (unless user explicitly opted into UDP keepalive)
                    val targetStepSec = when {
                        preUiVisible -> 1
                        preWatchingStall -> 2
                        preScreenOn && preNeedsBgSpeedNotif -> if (prevHadActiveTransfer) 4 else 6
                        preScreenOn -> 12
                        else -> preSettings.keepaliveIntervalSec.coerceIn(25, 45)
                    }
                    if (targetStepSec == 1) {
                        delay(1_000L)
                    } else {
                        // Wake instantaneously if user opens the app or turns the screen on/off
                        withTimeoutOrNull(targetStepSec * 1_000L) {
                            merge(
                                com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow,
                                screenInteractiveFlow,
                                telemetryWakeSignal,
                            ).first {
                                isShuttingDown.get() ||
                                    com.example.core.lifecycle.AppForegroundTracker.isForeground != preForeground ||
                                    screenInteractiveFlow.value != preScreenOn
                            }
                        }
                    }
                    if (!isActive || isShuttingDown.get()) break
                }

                // After waking from an indefinite sleep, re-baseline counters and wait 1s so we measure
                // genuine live bytes/sec instead of dividing a fresh burst by minutes of sleep duration.
                if (wokeFromIndefiniteSleep) {
                    prevWsRx = nativeWsRxBytes.get()
                    prevWsTx = nativeWsTxBytes.get()
                    prevWsTxPkts = nativeWsTxPackets.get()
                    prevWsFail = nativeWsSendFailures.get()
                    lastTickElapsedMs = SystemClock.elapsedRealtime()
                    delay(1_000L)
                    if (!isActive || isShuttingDown.get()) break
                }

                val nowElapsedMs = SystemClock.elapsedRealtime()
                val elapsedMs = (nowElapsedMs - lastTickElapsedMs).coerceAtLeast(250L)
                val stepSec = (elapsedMs / 1_000L).coerceAtLeast(1L).toInt()
                lastTickElapsedMs = nowElapsedMs

                val screenOn = com.example.core.lifecycle.AppForegroundTracker.isScreenInteractive(this@FptnVpnService)
                if (screenInteractiveFlow.value != screenOn) {
                    screenInteractiveFlow.value = screenOn
                }
                val inForegroundNow = com.example.core.lifecycle.AppForegroundTracker.isForeground
                val uiVisible = inForegroundNow && screenOn

                val liveSettings = latestSettingsRef.get() ?: initialSettings
                if (
                    liveSettings.watchdogSensitivity != lastSensitivity ||
                    liveSettings.watchdogProbeSec != lastProbeSec ||
                    liveSettings.watchdogStallSec != lastStallSec ||
                    liveSettings.watchdogCooldownSec != lastCooldownSec
                ) {
                    lastSensitivity = liveSettings.watchdogSensitivity
                    lastProbeSec = liveSettings.watchdogProbeSec
                    lastStallSec = liveSettings.watchdogStallSec
                    lastCooldownSec = liveSettings.watchdogCooldownSec
                    stallWatchdog = createWatchdogForSettings(liveSettings)
                }

                // Only record periodic Health debug snapshots while UI is actually open (never wake/allocate in background)
                if (uiVisible) {
                    elapsedSinceHealthLogSec += stepSec
                    if (elapsedSinceHealthLogSec >= 300) {
                        elapsedSinceHealthLogSec = 0
                        val uptimeSec = ((System.currentTimeMillis() - connectedAtMillis) / 1000L).coerceAtLeast(0L)
                        val wsAliveSnap = activeNativeWsRef.get()?.isStarted() == true
                        val physSnap = hasActivePhysicalNetwork()
                        val transportSnap = lastTransportType?.name ?: "UNKNOWN"
                        val (snapRx, snapTx) = tunLoop?.snapshotCounters() ?: (0L to 0L)
                        AppLogStore.debug(
                            "Health",
                            "uptime=${uptimeSec}s | wsAlive=$wsAliveSnap | tunRx=${snapRx}B | tunTx=${snapTx}B | wsRx=${nativeWsRxBytes.get()}B | wsTx=${nativeWsTxBytes.get()}B | sendFail=${nativeWsSendFailures.get()} | transport=$transportSnap | phys=$physSnap | screen=$screenOn | root=$isRootSessionActive",
                        )
                    }
                }

                // ZERO periodic Root/TUN polling: if Root or kernel TUN is revoked mid-session,
                // TunPacketLoop receives POLLHUP/POLLERR/EOF immediately and triggers error/recovery.
                val (tunRx, tunTx) = tunLoop?.snapshotCounters() ?: break
                prevRx = tunRx
                prevTx = tunTx

                val curWsRx = nativeWsRxBytes.get()
                val curWsTx = nativeWsTxBytes.get()
                val curWsTxPkts = nativeWsTxPackets.get()
                val curWsFail = nativeWsSendFailures.get()
                val wsRxDelta = (curWsRx - prevWsRx).coerceAtLeast(0L)
                val wsTxDelta = (curWsTx - prevWsTx).coerceAtLeast(0L)
                val wsTxPktsDelta = (curWsTxPkts - prevWsTxPkts).coerceAtLeast(0L).toInt()
                val wsFailDelta = (curWsFail - prevWsFail).coerceAtLeast(0L).toInt()
                prevWsRx = curWsRx
                prevWsTx = curWsTx
                prevWsTxPkts = curWsTxPkts
                prevWsFail = curWsFail

                // Compute honest VPN tunnel speeds strictly from real encrypted WebSocket traffic,
                // using exact elapsed milliseconds so sub-second foreground transitions never under-report speed!
                val downBps = (wsRxDelta * 1_000L) / elapsedMs
                val upBps = (wsTxDelta * 1_000L) / elapsedMs

                if (wsRxDelta > 0L) {
                    lastWsRxAtMillis.set(System.currentTimeMillis())
                    consecutiveUnansweredKeepalives = 0
                    wakeProbePendingUntilMs = 0L
                }

                // Always keep VpnStateHolder.trafficStats fresh while UI is visible OR active transfer is
                // occurring (loop is already asleep when screen is OFF, so this adds 0 wakeups and ensures
                // Home & notification shade never display stale 0 B/s when opened).
                val hasActiveTransfer = downBps > 0L || upBps > 0L
                val isPromotedLivePillActive = liveSettings.showLiveActivityPill &&
                    notificationManager.isLiveUpdatesPromotionAvailable()
                val needsLegacyBgSparkline = screenOn &&
                    hasActiveTransfer &&
                    liveSettings.notificationDisplayMode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
                    liveSettings.showTrafficInNotification &&
                    liveSettings.showSpeedGraph &&
                    !isPromotedLivePillActive
                if (uiVisible || needsLegacyBgSparkline) {
                    VpnStateHolder.recordTrafficSample(
                        downloadBytesPerSec = downBps,
                        uploadBytesPerSec = upBps,
                        totalDownloadBytes = curWsRx,
                        totalUploadBytes = curWsTx,
                    )
                    if (uiVisible) {
                        multiServerManager?.refreshStatusTelemetry()
                    }
                }
                prevHadActiveTransfer = hasActiveTransfer

                val wsAlive = activeNativeWsRef.get()?.isStarted() == true
                val physicalOnline = hasActivePhysicalNetwork()
                val isConnectedState = !isReconnectingFlag.get() &&
                    VpnStateHolder.connectionState.value is VpnConnectionState.Connected
                val nowLoopMs = System.currentTimeMillis()

                // Official FPTN parity: Boost.Beast WebSocket natively runs RFC-6455 control-frame
                // Ping/Pong keepalives (client idle_timeout=15s, server idle_timeout=60s) AND
                // WrapperWebsocketClient::Run() performs seamless internal reconnects (kMaxReconnectionAttempts_=2)
                // during which nativeIsStarted() briefly returns false for 0.2s–8s.
                // NEVER prematurely kill C++ on a single `!wsAlive` poll! Give C++ a full 15s grace
                // window to finish its internal reconnect or invoke onFailure() cleanly on its own.
                if (wsAlive || !isConnectedState || !physicalOnline) {
                    consecutiveWsNotStartedSec = 0
                } else {
                    consecutiveWsNotStartedSec += stepSec
                    AppLogStore.debug(
                        "NativeWS",
                        "wsAlive=false for ${consecutiveWsNotStartedSec}s (giving C++ internal recovery up to 15s)",
                    )
                }

                val justWokeUp = !wasScreenOn && screenOn
                val justResumedForeground = !wasForeground && inForegroundNow
                wasScreenOn = screenOn
                wasForeground = inForegroundNow
                if (justWokeUp && isConnectedState && physicalOnline) {
                    val sinceRxMs = nowLoopMs - lastWsRxAtMillis.get()
                    AppLogStore.debug(
                        "WakeCheck",
                        "Screen ON: wsAlive=$wsAlive | wsDownSec=$consecutiveWsNotStartedSec | sinceLastRx=${sinceRxMs}ms | physOnline=$physicalOnline | rx=${curWsRx}B | tx=${curWsTx}B",
                    )
                }
                wakeProbePendingUntilMs = 0L

                // Optional synthetic UDP:53 keepalive ONLY when the user explicitly opted into
                // BOTH Stall Watchdog and a positive keepaliveIntervalSec (default is 0 = trust
                // Boost.Beast's native RFC-6455 Ping/Pong keepalive with zero unsolicited TUN packets).
                if (wsRxDelta > 0L) {
                    idleSecondsWithoutWsTraffic = 0
                    consecutiveUnansweredKeepalives = 0
                } else if (liveSettings.enableStallWatchdog && isConnectedState && wsAlive && physicalOnline) {
                    idleSecondsWithoutWsTraffic += stepSec
                    val rawKa = liveSettings.keepaliveIntervalSec
                    val effectiveKaInterval = when {
                        rawKa <= 0 -> 0
                        !screenOn -> rawKa.coerceIn(25, 45)
                        else -> rawKa.coerceIn(20, 40)
                    }
                    if (effectiveKaInterval > 0 && idleSecondsWithoutWsTraffic >= effectiveKaInterval) {
                        idleSecondsWithoutWsTraffic = 0
                        val seq = icmpProbeSeq.getAndIncrement().toInt() and 0xFFFF
                        val kaDest = activeInternalServerDnsIpv4.trim()
                            .takeIf { it.isNotEmpty() && it != OFFICIAL_TUN_IPV4 && CidrBlock.parseIpv4(it) != null }
                            ?: selectProbeTargetIpv4(seq)
                        val dnsKa = StallWatchdogEvaluator.buildIpv4UdpDnsKeepalivePacket(
                            sourceIpv4 = OFFICIAL_TUN_IPV4,
                            destIpv4 = kaDest,
                            txId = seq,
                        )
                        if (dnsKa != null) {
                            sendPacketToActiveWs(dnsKa, dnsKa.size, countAsTraffic = false)
                            AppLogStore.debug(
                                "Keepalive",
                                "UDP:53 $OFFICIAL_TUN_IPV4->$kaDest seq=$seq | interval=${effectiveKaInterval}s | screenOn=$screenOn",
                            )
                        }
                    }
                }

                // Safety net ONLY if native C++ handle stayed wedged (!wsAlive) for >= 15 continuous seconds
                // without recovering internally or firing onFailure().
                if (consecutiveWsNotStartedSec >= 15 && isConnectedState && physicalOnline) {
                    consecutiveWsNotStartedSec = 0
                    AppLogStore.warn(
                        "NativeWS",
                        "Канал FPTN не восстановился сам за 15с (wsAlive=false) — запуск мягкого переподключения…",
                    )
                    triggerSoftReconnect("Канал FPTN остановился")
                } else {
                    val settleWindowMs = when {
                        curWsRx == 0L && curWsTx > 0L -> 3_500L
                        lastTransportType == NetworkPresetTrigger.MOBILE -> 8_000L
                        else -> 5_000L
                    }
                    val settledAfterConnect =
                        (System.currentTimeMillis() - lastConnectedOrReconnectedAtMillis.get()) >= settleWindowMs
                    // Zero-config automatic dead-tunnel health check:
                    // Detects both dead-on-startup sessions (0 B/s RX right after connect) and overnight
                    // NAT/ISP silent freezes without false reconnects when physical internet itself is down.
                    if (isConnectedState &&
                        wsAlive &&
                        smartHealthEvaluator.shouldProbeTunnel(
                            nowMs = nowLoopMs,
                            stepSec = stepSec,
                            wsRxDeltaBytes = wsRxDelta,
                            wsTxDeltaBytes = wsTxDelta,
                            screenOn = screenOn,
                            justWokeUp = justWokeUp,
                            justResumedForeground = justResumedForeground,
                            settledAfterConnect = settledAfterConnect,
                        ) &&
                        smartHealthProbeInFlight.compareAndSet(false, true)
                    ) {
                        serviceScope.launch(Dispatchers.IO) {
                            try {
                                // CRITICAL: FptnVpnService's own UID is excluded from VPN routing, so
                                // direct URL().openConnection() bypasses the tunnel over Wi-Fi!
                                // Use verifyLiveTunnelRoundTrip() to inject real UDP:53 + ICMP probes
                                // directly into the active FPTN WebSocket and verify real inbound RX bytes.
                                val tunnelOk = verifyLiveTunnelRoundTrip(timeoutMs = 3_000L)
                                val physicalOk = if (tunnelOk) true else probePhysicalInternetHttp204(server, timeoutMs = 3_000)
                                val action = smartHealthEvaluator.evaluateProbeOutcome(
                                    tunnelHttpOk = tunnelOk,
                                    physicalInternetOk = physicalOk,
                                    nowMs = System.currentTimeMillis(),
                                )
                                when (action) {
                                    com.example.domain.vpn.SmartHealthAction.HEALTHY -> Unit
                                    com.example.domain.vpn.SmartHealthAction.CONFIRM_RETRY -> {
                                        AppLogStore.debug(
                                            "AutoHeal",
                                            "Первичная проверка внутри туннеля не прошла (физ. сеть ОК) — перепроверка через 1.5с…",
                                        )
                                        delay(1_500L)
                                        if (!isShuttingDown.get() && !isReconnectingFlag.get()) {
                                            val retryTunnelOk = verifyLiveTunnelRoundTrip(timeoutMs = 2_500L)
                                            val retryPhysicalOk = if (retryTunnelOk) true else probePhysicalInternetHttp204(server, timeoutMs = 3_000)
                                            when (
                                                smartHealthEvaluator.evaluateProbeOutcome(
                                                    tunnelHttpOk = retryTunnelOk,
                                                    physicalInternetOk = retryPhysicalOk,
                                                    nowMs = System.currentTimeMillis(),
                                                )
                                            ) {
                                                com.example.domain.vpn.SmartHealthAction.HEAL_RECONNECT -> {
                                                    if (nativeWsRxBytes.get() == 0L) {
                                                        invalidateAccessTokenCache()
                                                    }
                                                    AppLogStore.warn(
                                                        "AutoHeal",
                                                        "Туннель перестал открывать сайты (0 Б/с), физический интернет работает — автовосстановление…",
                                                    )
                                                    triggerSoftReconnect(
                                                        reason = "Туннель перестал загружать сайты — автовосстановление",
                                                        isWatchdogStall = true,
                                                    )
                                                }
                                                com.example.domain.vpn.SmartHealthAction.WAIT_FOR_NETWORK -> {
                                                    AppLogStore.warn(
                                                        "AutoHeal",
                                                        "На физической сети пропал интернет — переводим VPN в режим ожидания сети…",
                                                    )
                                                    enterWaitingForNetwork(
                                                        server = server,
                                                        reason = "На сети пропал интернет — ждём восстановления…",
                                                        startRecoveryLoop = true,
                                                    )
                                                }
                                                else -> Unit
                                            }
                                        }
                                    }
                                    com.example.domain.vpn.SmartHealthAction.HEAL_RECONNECT -> {
                                        AppLogStore.warn(
                                            "AutoHeal",
                                            "Подтверждено зависание туннеля без трафика — автоматическое переподключение…",
                                        )
                                        triggerSoftReconnect(
                                            reason = "Туннель перестал загружать сайты — автовосстановление",
                                            isWatchdogStall = true,
                                        )
                                    }
                                    com.example.domain.vpn.SmartHealthAction.WAIT_FOR_NETWORK -> {
                                        AppLogStore.warn(
                                            "AutoHeal",
                                            "Физическая сеть без выхода в интернет — паркуем сессию в ожидание восстановления…",
                                        )
                                        enterWaitingForNetwork(
                                            server = server,
                                            reason = "Нет выхода в интернет — автовосстановление…",
                                            startRecoveryLoop = true,
                                        )
                                    }
                                }
                            } catch (t: Throwable) {
                                AppLogStore.debug("AutoHeal", "Ошибка проверки туннеля: ${t.message}")
                            } finally {
                                smartHealthProbeInFlight.set(false)
                            }
                        }
                    }

                    // Stall Watchdog runs ONLY when explicitly enabled by user (OFF by default like official FPTN)
                    // AND never interrupts a healthy socket while C++ is within its internal-recovery grace window.
                    if (settledAfterConnect && liveSettings.enableStallWatchdog && isConnectedState) {
                        when (
                            stallWatchdog.evaluateTick(
                                tunnelRxDeltaBytes = wsRxDelta,
                                tunnelTxDeltaBytes = wsTxDelta,
                                tunnelTxDeltaPackets = wsTxPktsDelta,
                                sendFailureDelta = wsFailDelta,
                                wsAlive = wsAlive || consecutiveWsNotStartedSec < 15,
                                hasPhysicalNetwork = physicalOnline,
                                elapsedSec = stepSec,
                                isBackgroundIdle = !screenOn,
                            )
                        ) {
                            com.example.domain.vpn.WatchdogAction.SEND_PROBE -> {
                                AppLogStore.debug(
                                    "Watchdog",
                                    "SEND_PROBE | wsAlive=$wsAlive | rxDelta=${wsRxDelta}B | txDelta=${wsTxDelta}B/${wsTxPktsDelta}pkt | failDelta=$wsFailDelta | phys=$physicalOnline | screen=$screenOn",
                                )
                                sendActiveDualProbe(logLabel = "Watchdog")
                            }
                            com.example.domain.vpn.WatchdogAction.RECONNECT -> {
                                val reason = "Зависание сессии без скорости (Стабильность)"
                                AppLogStore.warn(
                                    "Watchdog",
                                    "$reason | wsAlive=$wsAlive | rxDelta=${wsRxDelta}B | txDelta=${wsTxDelta}B/${wsTxPktsDelta}pkt | failDelta=$wsFailDelta | totalRx=${curWsRx}B | totalTx=${curWsTx}B | totalFail=${curWsFail} | phys=$physicalOnline | screen=$screenOn",
                                )
                                triggerSoftReconnect(reason, isWatchdogStall = true)
                            }
                            com.example.domain.vpn.WatchdogAction.NONE -> Unit
                        }
                    }
                }

                // Never hammer NotificationManager while screen is OFF or while speed/totals are unchanged!
                // Throttle background shade updates to 4s (1s only when app is in foreground)
                // and avoid heavy bitmap redraws in background so system_server and SystemUI stay cool.
                val nowMs = System.currentTimeMillis()
                val notifMode = liveSettings.notificationDisplayMode
                val wantsLiveSpeedNotif = notifMode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
                    liveSettings.showTrafficInNotification
                val minNotifIntervalMs = if (uiVisible) 950L else 4_000L
                if (screenOn &&
                    wantsLiveSpeedNotif &&
                    !isReconnectingFlag.get() &&
                    (lastNotificationUpdateAtMs == 0L || (nowMs - lastNotificationUpdateAtMs) >= minNotifIntervalMs)
                ) {
                    val adAwayBlocked = com.example.vpn.adaway.AdAwayTunnelDnsFilter.sessionBlockedCount.value
                    val isRuLocale = liveSettings.appLanguage == AppLanguage.RU ||
                        (liveSettings.appLanguage == AppLanguage.SYSTEM && java.util.Locale.getDefault().language != "en")
                    val speedText = "↓ ${formatRate(downBps)}  ↑ ${formatRate(upBps)}"
                    val totalText = "↓ ${formatBytes(curWsRx)} • ↑ ${formatBytes(curWsTx)}"
                    val subtitleText = "$speedText  |  $totalText"
                    val shortLivePill = VpnNotificationManager.formatSmartLivePill(
                        downBps = downBps,
                        upBps = upBps,
                        adAwayBlockedCount = adAwayBlocked,
                        countryCode = server.countryCode,
                        pingMs = server.pingMs,
                        isRussian = isRuLocale,
                        serverName = server.cleanName,
                        showSpeed = liveSettings.showSpeedInLiveActivityPill,
                    )
                    val callActive = if (liveSettings.showLiveActivityPill) {
                        notificationManager.isActiveCallInProgress()
                    } else {
                        false
                    }
                    val renderKey = "${liveSettings.showLiveActivityPill}|${liveSettings.showSpeedInLiveActivityPill}|${liveSettings.showSpeedGraph}|$callActive|$shortLivePill|$subtitleText"
                    if (renderKey != lastNotificationRenderKey) {
                        lastNotificationUpdateAtMs = nowMs
                        lastNotificationRenderKey = renderKey
                        val renderGraphNow = liveSettings.showSpeedGraph && (uiVisible || (downBps + upBps) >= 16_384L)
                        val statsSnapshot = if (renderGraphNow) VpnStateHolder.trafficStats.value else null
                        cachedNotificationManager?.notify(
                            NOTIFICATION_ID,
                            notificationManager.buildStatusNotification(
                                title = server.notificationTitle,
                                subtitle = subtitleText,
                                showReconnectAction = true,
                                reconnectServerId = server.id,
                                shortCriticalText = shortLivePill,
                                speedHistory = statsSnapshot?.downloadHistory,
                                uploadSpeedHistory = statsSnapshot?.uploadHistory,
                                showSpeedGraph = renderGraphNow,
                                allowLiveActivityPill = liveSettings.showLiveActivityPill,
                                displayMode = notifMode,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun notifyCaptivePortalIfNeeded(netKey: String, transport: NetworkPresetTrigger) {
        val settings = latestSettingsRef.get() ?: return
        if (!settings.captivePortalBypassPromptEnabled) return
        if (!VpnStateHolder.isActiveSession) return
        if (promptedCaptivePortalNetworks.add(netKey)) {
            notificationManager.showCaptivePortalDetectedAlert(
                networkName = transport.title,
                displayMode = settings.notificationDisplayMode,
                isRootSession = isRootSessionActive,
            )
        }
    }

    /**
     * Tests real internet reachability directly over the underlying physical network (bypassing VPN)
     * so the auto-healer knows whether the VPN froze vs the user's Wi-Fi/ISP went offline.
     */
    private suspend fun probePhysicalInternetHttp204(
        server: FptnServer,
        timeoutMs: Int = 3_500,
    ): Boolean {
        val physNet = resolvePhysicalNetwork() ?: return false
        var conn: java.net.HttpURLConnection? = null
        try {
            conn = (physNet.openConnection(java.net.URL("https://connectivitycheck.gstatic.com/generate_204")) as java.net.HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
            }
            if (conn.responseCode in 200..299) return true
        } catch (_: Throwable) {
            // Fall back to direct server TCP/TLS probe on physical network
        } finally {
            runCatching { conn?.disconnect() }
        }
        val verdict = VpnPhysicalNetworkHelper.probeCandidateNetworkConnectivity(
            context = this@FptnVpnService,
            network = physNet,
            serverHost = server.host,
            serverPort = server.port,
            timeoutMs = timeoutMs,
        )
        return verdict == NetworkProbeVerdict.USABLE
    }

    private fun stopTunnelAndService(
        reason: String,
        preserveError: Boolean,
        asyncCleanup: Boolean = true,
    ) {
        val teardownEpoch = connectEpoch.incrementAndGet()
        if (!isShuttingDown.compareAndSet(false, true)) {
            if (!preserveError &&
                VpnStateHolder.connectionState.value !is VpnConnectionState.Error &&
                VpnStateHolder.connectionState.value !is VpnConnectionState.Disconnecting
            ) {
                VpnStateHolder.updateState(VpnConnectionState.Disconnected)
            }
            return
        }

        val keepError = preserveError || VpnStateHolder.connectionState.value is VpnConnectionState.Error
        if (!keepError) {
            VpnStateHolder.updateState(VpnConnectionState.Disconnecting("Отключение туннеля…"))
        }

        unregisterNetworkWatcher()
        activeSessionGeneration.incrementAndGet()

        // Cancel coroutine loops immediately on the caller thread (non-blocking)
        standardTunRefreshJob?.cancel()
        standardTunRefreshJob = null
        activeStandardTunParams = null
        telemetryJob?.cancel()
        telemetryJob = null
        persistentRecoveryJob?.cancel()
        persistentRecoveryJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        connectJob?.cancel()
        connectJob = null
        isReconnectingFlag.set(false)
        stallWatchdog.reset()

        val wasRoot = isRootSessionActive || RootShellManager.areRulesActive.value
        isRootSessionActive = false
        val localMulti = multiServerManager
        multiServerManager = null
        val localDoh = dohResolver
        dohResolver = null
        val localTun = tunLoop
        tunLoop = null
        val localWs = activeNativeWsRef.getAndSet(null)
        invalidateAccessTokenCache()
        activeInternalServerDnsIpv4 = ""
        activeServer = null
        activeOwnerProfile = null

        val performBlockingTeardown = {
            // STEP 0: Stop adaptive root resource boost, secondary tunnels & VPN Hotspot rules first
            runCatching { AdaptiveRootBoostController.stop() }
            runCatching { localMulti?.close() }
            if (VpnHotspotManager.state.value.isSharingActive) {
                runCatching { VpnHotspotManager.stopVpnSharingSynchronously() }
            }

            // STEP 1: Unbind process network & remove iptables / policy routing rules FIRST so normal internet restores immediately
            bindProcessToPhysicalNetworkSafe(null)
            if (wasRoot) {
                RootShellManager.cleanupRulesOnlySynchronously()
            }

            // STEP 2: Close Smart DNS pool & STOP TunPacketLoop so kernel TUN FD closes completely
            runCatching { localDoh?.close() }
            runCatching { localTun?.stop() }

            // STEP 3: Now that TUN FD is closed, destroy any residual kernel fptn0 interface cleanly (prevents EBUSY=16!)
            if (wasRoot) {
                RootShellManager.cleanupTunOnlySynchronously()
            }

            // STEP 4: Stop & release official native WebSocket engine cleanly (non-blocking)
            localWs?.let { ws -> releaseNativeWsAsync(ws) }

            powerLockCoordinator.forceRelease()

            AppLogStore.info("VpnService", "Туннель остановлен: $reason")
            // Do not clobber state or stop the service if a newer connect request arrived during teardown.
            if (connectEpoch.get() == teardownEpoch) {
                if (!keepError) {
                    VpnStateHolder.updateState(VpnConnectionState.Disconnected)
                }
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                runCatching { stopSelf() }
            }
        }

        if (asyncCleanup) {
            // Run blocking shell/TUN teardown off the Main thread on an independent executor
            // so serviceScope cancellation in onDestroy() can NEVER abort iptables / fptn0 cleanup!
            val completion = CompletableDeferred<Unit>()
            shutdownJob = completion
            teardownExecutor.execute {
                try {
                    performBlockingTeardown()
                } finally {
                    completion.complete(Unit)
                }
            }
        } else {
            // Execute teardown on dedicated executor and wait synchronously with a bounded timeout
            // so Netfilter rules & fptn0 are guaranteed rolled back before onDestroy/onTaskRemoved returns (no ANR).
            val future = teardownExecutor.submit {
                performBlockingTeardown()
            }
            runCatching { future.get(1_500L, TimeUnit.MILLISECONDS) }
        }
    }

    private fun cacheAccessToken(
        token: String,
        serverId: Long,
        sni: String,
        strategy: String,
        dnsIpv4: String = "",
        dnsIpv6: String? = null,
    ) = tokenCache.put(token, serverId, sni, strategy, dnsIpv4, dnsIpv6)

    private fun getReusableAccessToken(serverId: Long, sni: String, strategy: String): String? =
        tokenCache.getReusableToken(serverId, sni, strategy)

    private fun getReusableLoginResult(
        serverId: Long,
        sni: String,
        strategy: String,
        fallbackDnsIpv4: String,
        needsServerDns: Boolean,
    ): NativeLoginResult? = tokenCache.getReusableLoginResult(
        serverId = serverId,
        sni = sni,
        strategy = strategy,
        fallbackDnsIpv4 = fallbackDnsIpv4,
        needsServerDns = needsServerDns,
    )

    private fun invalidateAccessTokenCache() = tokenCache.invalidate()

    private fun selectProbeTargetIpv4(seq: Int): String =
        VpnPhysicalNetworkHelper.selectProbeTargetIpv4(
            seq = seq,
            activeServerDnsIpv4 = activeInternalServerDnsIpv4.ifBlank { activeServerDnsIpv4 },
            officialTunIpv4 = OFFICIAL_TUN_IPV4,
        )

    // Power lock ownership is delegated to PowerLockCoordinator above.

    override fun onRevoke() {
        if (isRootSessionActive) {
            AppLogStore.info(
                "RootMode",
                "Системный onRevoke проигнорирован в Root-режиме (совместимость со вторым VPN)",
            )
            return
        }
        stopTunnelAndService("Системный отзыв VPN-разрешения", preserveError = false)
        super.onRevoke()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val settings = latestSettingsRef.get()
        val keepAlive = settings?.keepAliveOnTaskRemoved ?: true
        val killSwitch = settings?.enableKillSwitch ?: false
        if (keepAlive || killSwitch) {
            // Keep BOTH Standard and Stealth Root VPN tunnels alive cleanly when swiped from Recents!
            AppLogStore.info(
                "VpnService",
                "Окно приложения смахнуто из недавних - туннель продолжает шифровать трафик в фоне",
            )
        } else {
            AppLogStore.info("VpnService", "Приложение закрыто из недавних - остановка туннеля по настройке")
            stopTunnelAndService("Закрытие приложения из недавних", preserveError = false, asyncCleanup = false)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        screenStateReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        screenStateReceiver = null
        settingsObserverJob?.cancel()
        val isError = VpnStateHolder.connectionState.value is VpnConnectionState.Error
        stopTunnelAndService("Завершение сервиса", preserveError = isError, asyncCleanup = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { ex ->
            AppLogStore.error("VpnService", "Не удалось запустить Foreground Service: ${ex.javaClass.simpleName}: ${ex.message}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ex is android.app.ForegroundServiceStartNotAllowedException
            ) {
                VpnStateHolder.updateState(
                    VpnConnectionState.Error(
                        message = "Система ограничила запуск VPN в фоне",
                        errorInfo = VpnErrorInfo(
                            title = "Не удалось запустить VPN-сервис",
                            details = ex.message ?: ex.javaClass.simpleName,
                            hint = "Откройте приложение и запустите подключение повторно.",
                        ),
                    ),
                )
                stopTunnelAndService("ForegroundServiceStartNotAllowedException", preserveError = true, asyncCleanup = true)
            }
        }
    }

    private fun ensureNotificationChannel() {
        notificationManager.ensureChannels()
    }

    private fun buildNotification(
        title: String,
        subtitle: String?,
        showReconnectAction: Boolean = true,
        reconnectServerId: Long? = activeServer?.id,
    ): Notification {
        val currentSettings = latestSettingsRef.get()
        val state = VpnStateHolder.connectionState.value
        val isRuLocale = currentSettings?.appLanguage == AppLanguage.RU ||
            ((currentSettings?.appLanguage ?: AppLanguage.SYSTEM) == AppLanguage.SYSTEM &&
                java.util.Locale.getDefault().language != "en")
        val shortPill = when (state) {
            is VpnConnectionState.Connected -> VpnNotificationManager.formatSmartLivePill(
                downBps = VpnStateHolder.trafficStats.value.downloadBytesPerSec,
                upBps = VpnStateHolder.trafficStats.value.uploadBytesPerSec,
                adAwayBlockedCount = 0L,
                countryCode = state.server.countryCode,
                pingMs = state.server.pingMs,
                isRussian = isRuLocale,
                serverName = state.server.cleanName,
                showSpeed = currentSettings?.showSpeedInLiveActivityPill ?: false,
            )
            is VpnConnectionState.Reconnecting -> VpnNotificationManager.formatSmartLivePill(
                downBps = 0L,
                upBps = 0L,
                adAwayBlockedCount = 0L,
                countryCode = state.server.countryCode,
                pingMs = state.server.pingMs,
                isReconnecting = true,
                isRussian = isRuLocale,
                serverName = state.server.cleanName,
            )
            is VpnConnectionState.WaitingForNetwork -> VpnNotificationManager.formatSmartLivePill(
                downBps = 0L,
                upBps = 0L,
                adAwayBlockedCount = 0L,
                countryCode = state.server.countryCode,
                pingMs = state.server.pingMs,
                isWaitingForNetwork = true,
                isRussian = isRuLocale,
                serverName = state.server.cleanName,
            )
            else -> null
        }
        return notificationManager.buildStatusNotification(
            title = title,
            subtitle = subtitle,
            showReconnectAction = showReconnectAction,
            reconnectServerId = reconnectServerId,
            shortCriticalText = shortPill,
            allowLiveActivityPill = currentSettings?.showLiveActivityPill ?: false,
            displayMode = currentSettings?.notificationDisplayMode
                ?: com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED,
        )
    }

    /**
     * Immediately applies notification display mode changes while VPN is running:
     * - In Root Stealth + `ROOT_ULTRA_STEALTH_HIDDEN`: removes the foreground notification completely
     *   (`STOP_FOREGROUND_REMOVE`) and cancels all status/alert entries so Root mode runs 100% invisibly.
     * - When switching to `MINIMAL_STEALTH` / `SILENT_ERRORS_ONLY` / `FULL_WITH_SPEED`: immediately
     *   dismisses any stale speed/alert notification and posts the newly selected channel & layout!
     */
    private fun applyLiveNotificationMode(settings: VpnSettings) {
        val state = VpnStateHolder.connectionState.value
        val isActiveSession = state is VpnConnectionState.Connected ||
            state is VpnConnectionState.Connecting ||
            state is VpnConnectionState.Reconnecting ||
            state is VpnConnectionState.WaitingForNetwork ||
            state is VpnConnectionState.SwitchingServer
        if (!isActiveSession) return

        val nm = getSystemService(NotificationManager::class.java)
        val mode = settings.notificationDisplayMode

        if (isRootSessionActive && mode == com.example.domain.model.NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            }
            runCatching { nm?.cancel(NOTIFICATION_ID) }
            cancelDisconnectAlertNotification()
            return
        }

        if (mode != com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED) {
            cancelDisconnectAlertNotification()
        }

        val connectedServer = (state as? VpnConnectionState.Connected)?.server
        val title = connectedServer?.notificationTitle
            ?: notificationManager.getString(R.string.vpn_notif_tunnel_active)
        val stats = VpnStateHolder.trafficStats.value
        val subtitle = if (mode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
            settings.showTrafficInNotification
        ) {
            val speedText = "↓ ${formatRate(stats.downloadBytesPerSec)}  ↑ ${formatRate(stats.uploadBytesPerSec)}"
            val totalText = "↓ ${formatBytes(nativeWsRxBytes.get())} • ↑ ${formatBytes(nativeWsTxBytes.get())}"
            "$speedText  |  $totalText"
        } else {
            null
        }
        val isRuLocale = settings.appLanguage == AppLanguage.RU ||
            (settings.appLanguage == AppLanguage.SYSTEM && java.util.Locale.getDefault().language != "en")
        val shortPill = if (mode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
            settings.showLiveActivityPill &&
            connectedServer != null
        ) {
            VpnNotificationManager.formatSmartLivePill(
                downBps = stats.downloadBytesPerSec,
                upBps = stats.uploadBytesPerSec,
                adAwayBlockedCount = com.example.vpn.adaway.AdAwayTunnelDnsFilter.sessionBlockedCount.value,
                countryCode = connectedServer.countryCode,
                pingMs = connectedServer.pingMs,
                isRussian = isRuLocale,
                serverName = connectedServer.cleanName,
                showSpeed = settings.showSpeedInLiveActivityPill,
            )
        } else {
            null
        }
        val updatedNotif = notificationManager.buildStatusNotification(
            title = title,
            subtitle = subtitle,
            showReconnectAction = true,
            reconnectServerId = connectedServer?.id ?: activeServer?.id,
            shortCriticalText = shortPill,
            speedHistory = if (settings.showSpeedGraph) stats.downloadHistory else null,
            uploadSpeedHistory = if (settings.showSpeedGraph) stats.uploadHistory else null,
            showSpeedGraph = mode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED &&
                settings.showSpeedGraph,
            allowLiveActivityPill = settings.showLiveActivityPill,
            displayMode = mode,
        )
        startForegroundSafe(updatedNotif)
    }

    private fun showServerDropProgressAlertNotification(server: FptnServer, reason: String) {
        notificationManager.showServerDropProgressAlert(
            server = server,
            reason = reason,
            displayMode = latestSettingsRef.get()?.notificationDisplayMode
                ?: com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED,
            isRootSession = isRootSessionActive,
        )
    }

    private fun showDisconnectAlertNotification(
        server: FptnServer?,
        errorInfo: VpnErrorInfo,
        suggestedBackupServer: FptnServer? = null,
    ) {
        notificationManager.showDisconnectAlert(
            server = server,
            errorInfo = errorInfo,
            displayMode = latestSettingsRef.get()?.notificationDisplayMode
                ?: com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED,
            isRootSession = isRootSessionActive,
            suggestedBackupServer = suggestedBackupServer,
        )
    }

    private fun cancelDisconnectAlertNotification() {
        notificationManager.cancelDisconnectAlert()
    }

    private fun formatRate(bytesPerSec: Long): String =
        VpnPhysicalNetworkHelper.formatRate(bytesPerSec)

    private fun formatCompactRate(bytesPerSec: Long): String {
        val kb = bytesPerSec / 1024.0
        return when {
            kb < 1.0 -> "0K"
            kb < 1000.0 -> "${kb.toInt()}K"
            else -> String.format(java.util.Locale.US, "%.1fM", kb / 1024.0)
        }
    }

    private fun formatBytes(bytes: Long): String =
        VpnPhysicalNetworkHelper.formatBytes(bytes)

    private fun resolvePhysicalNetwork(): Network? =
        VpnPhysicalNetworkHelper.resolvePhysicalNetwork(this, activePhysicalNetworks, rejectedPhysicalNetworks)

    private fun resolvePhysicalDnsIpv4s(physicalNetwork: Network?): List<String> =
        VpnPhysicalNetworkHelper.resolvePhysicalDnsIpv4s(this, physicalNetwork)

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_RECONNECT = "com.example.vpn.ACTION_RECONNECT"
        const val ACTION_SWITCH_TO_BACKUP_SERVER = "com.example.vpn.ACTION_SWITCH_TO_BACKUP_SERVER"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"
        const val ACTION_CAPTIVE_PORTAL_LOGIN = "com.example.vpn.ACTION_CAPTIVE_PORTAL_LOGIN"
        const val ACTION_CAPTIVE_PORTAL_DISMISS = "com.example.vpn.ACTION_CAPTIVE_PORTAL_DISMISS"
        const val ACTION_CAPTIVE_PORTAL_DISABLE_FOREVER = "com.example.vpn.ACTION_CAPTIVE_PORTAL_DISABLE_FOREVER"
        const val EXTRA_SERVER_ID = "extra_server_id"
        const val EXTRA_IS_SERVER_SWITCH = "extra_is_server_switch"
        private const val CHANNEL_ID = "fptn_vpn_channel"
        private const val ALERT_CHANNEL_ID = "fptn_vpn_alerts"
        private const val NOTIFICATION_ID = 4650
        private const val ALERT_NOTIFICATION_ID = 4651

        private const val OFFICIAL_CLIENT_VERSION = "1.3.28.0"
        private const val OFFICIAL_TUN_IPV4 = "10.10.0.1"
        private const val OFFICIAL_TUN_IPV6 = "fd00::1"
        private const val OFFICIAL_MTU = 1400
        private const val HANDSHAKE_TIMEOUT_SEC = 8
        private const val WS_OPEN_TIMEOUT_SEC = 15L
        private const val TOKEN_CACHE_TTL_MS = 8L * 60_000L
        private const val MAX_TRANSIENT_LOGIN_RETRIES = 3
        private const val MAX_CONCURRENT_DOH_PACKETS = 64
        private const val WAKE_LOCK_TAG = "FptnVpnService::POWER_LOCK"

        private val wsCleanupExecutor = Executors.newFixedThreadPool(3) { r ->
            Thread(r, "FptnWsCleanup").apply { isDaemon = true }
        }
        private val teardownExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "FptnVpnTeardown").apply { isDaemon = true }
        }

        private val GOOGLE_SERVICE_PACKAGES = listOf(
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.vending",
        )

        fun startConnect(context: Context, serverId: Long?, isServerSwitch: Boolean = false) {
            val intent = Intent(context, FptnVpnService::class.java).apply {
                action = ACTION_CONNECT
                if (serverId != null) putExtra(EXTRA_SERVER_ID, serverId)
                putExtra(EXTRA_IS_SERVER_SWITCH, isServerSwitch)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { ex ->
                AppLogStore.error("VpnService", "Система заблокировала запуск VPN-сервиса: ${ex.javaClass.simpleName}: ${ex.message}")
                VpnStateHolder.updateState(
                    VpnConnectionState.Error(
                        message = "Не удалось запустить VPN-сервис",
                        errorInfo = VpnErrorInfo(
                            title = "Не удалось запустить VPN-сервис",
                            details = ex.message ?: ex.javaClass.simpleName,
                            hint = "Система ограничила фоновый запуск сервиса. Откройте приложение и подключитесь повторно.",
                        ),
                    ),
                )
            }
        }

        fun stopDisconnect(context: Context) {
            val intent = Intent(context, FptnVpnService::class.java).setAction(ACTION_DISCONNECT)
            runCatching {
                context.startService(intent)
            }.onFailure { ex ->
                AppLogStore.warn("VpnService", "Не удалось отправить ACTION_DISCONNECT напрямую: ${ex.message}")
            }
        }
    }
}
