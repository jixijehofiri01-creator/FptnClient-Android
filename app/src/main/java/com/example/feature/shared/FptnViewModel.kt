package com.example.feature.shared

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.FptnApplication
import com.example.core.performance.AdaptiveBoostTier
import com.example.core.logging.AppLogStore
import com.example.core.ui.localization.tr
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateStatus
import com.example.data.repository.FptnProjectMeta
import com.example.data.repository.SponsorsFetcher
import com.example.domain.dns.DnsEndpointParser
import com.example.domain.model.AppLanguage
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.CountryDpiProfile
import com.example.domain.model.CriticalFailoverSuggestion
import com.example.domain.model.DnsCategory
import com.example.domain.model.DnsMode
import com.example.domain.model.FlagMatrixDirection
import com.example.domain.model.FptnServer
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.LiveWeatherState
import com.example.domain.model.LogEntry
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.NetworkPresetTrigger
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.SecondaryTunnelStatus
import com.example.domain.model.ServerRoutingRule
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.SniScanProgress
import com.example.domain.model.SniScanResult
import com.example.domain.model.SniSpoofingMode
import com.example.domain.model.SplitTunnelMode
import com.example.domain.routing.DomainEcosystemRegistry
import com.example.domain.model.ThemeMode
import com.example.domain.model.TokenProfile
import com.example.domain.model.TrafficStats
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnSettings
import com.example.domain.model.WavePhysicsPreset
import com.example.domain.model.WeatherEffectMode
import com.example.domain.routing.ProtectedRuApps
import com.example.domain.routing.SmartRfRouter
import com.example.domain.vpn.WatchdogSensitivity
import com.example.vpn.hotspot.VpnHotspotManager
import com.example.vpn.hotspot.VpnHotspotUiState
import com.example.vpn.root.AdaptiveRootBoostController
import com.example.vpn.root.RootShellManager
import com.example.vpn.service.FptnVpnService
import com.example.vpn.service.VpnStateHolder
import com.example.vpn.sni.SniAutoScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class FptnViewModel(application: Application) : AndroidViewModel(application) {

    private val appContainer = (application as FptnApplication).container
    private val repository = appContainer.repository
    private val weatherRepository = appContainer.weatherRepository
    private var sniScanJob: Job? = null
    private val sniScanInFlight = AtomicBoolean(false)
    private val reconnectDebounceLock = Any()
    private var liveReconnectDebounceJob: Job? = null
    private var pendingLiveReconnectIsServerSwitch: Boolean = false

    @Volatile
    private var lastDisconnectRequestElapsedMs: Long = 0L

    @Volatile
    private var lastDisconnectedAtElapsedMs: Long = 0L

    @Volatile
    private var isAppInForeground: Boolean = true

    private val rootActionInFlight = AtomicBoolean(false)

    // Held in ViewModel (never in Activity SavedInstanceState Bundle) to survive SAF picker recreation
    // without losing passphrase or triggering TransactionTooLargeException on large backups.
    private val backupExportPassphraseFlow = MutableStateFlow("")
    private val pendingEncryptedImportTextFlow = MutableStateFlow<String?>(null)
    private val pendingBackupFilePayloadRef = java.util.concurrent.atomic.AtomicReference<String?>(null)
    val backupExportPassphrase: StateFlow<String> = backupExportPassphraseFlow.asStateFlow()
    val pendingEncryptedImportText: StateFlow<String?> = pendingEncryptedImportTextFlow.asStateFlow()

    private val isPingingFlow = MutableStateFlow(false)
    private val isRootActionBusyFlow = MutableStateFlow(false)
    private val isPingingDnsFlow = MutableStateFlow(false)
    private val dnsPingResultsFlow = MutableStateFlow<Map<String, Int?>>(emptyMap())
    private val sniCatalogFlow = MutableStateFlow(SniAutoScanner.fallbackDomains)
    private val sniScanProgressFlow = MutableStateFlow(SniScanProgress())
    private val sniScanResultsFlow = MutableStateFlow<List<SniScanResult>>(emptyList())
    private val isSavingTokenFlow = MutableStateFlow(false)
    private val installedAppsFlow = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingAppsFlow = MutableStateFlow(false)
    private val projectMetaFlow = MutableStateFlow(SponsorsFetcher.fallbackMeta)
    private val isLoadingProjectMetaFlow = MutableStateFlow(false)
    private val liveWeatherFlow = MutableStateFlow(LiveWeatherState())
    private val snackbarFlow = MutableStateFlow<String?>(null)
    private val tokenErrorFlow = MutableStateFlow<String?>(null)
    private val permissionHealthFlow = MutableStateFlow(PermissionHealthState())

    private val appUpdateStatusFlow = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)

    // High-frequency telemetry, logs, and Hotspot client refreshes are exposed as dedicated flows so
    // background ticks NEVER recompose the root NavHost, HomeScreen, Flag Backdrop, or Weather Overlay!
    val trafficStatsFlow: StateFlow<TrafficStats> = VpnStateHolder.trafficStats
    val logsFlow: StateFlow<List<LogEntry>> = AppLogStore.logs
    val appUpdateStatus: StateFlow<AppUpdateStatus> = appUpdateStatusFlow
    val hotspotStateFlow: StateFlow<VpnHotspotUiState> = VpnHotspotManager.state
    val secondaryTunnelStatusesFlow: StateFlow<List<SecondaryTunnelStatus>> = VpnStateHolder.secondaryTunnelStatuses
    val geoIpStateFlow: StateFlow<com.example.data.remote.GeoIpDatabaseUiState> =
        com.example.data.remote.GeoIpDatabaseManager.state

    private val coreDataFlow = combine(
        repository.profilesFlow,
        repository.settingsFlow,
        VpnStateHolder.connectionState,
        VpnStateHolder.disconnectedAtMillis,
        VpnStateHolder.criticalFailoverSuggestion,
    ) { profiles, settings, connState, disconnectedAt, failoverSuggestion ->
        CoreBundle(profiles, settings, connState, disconnectedAt, failoverSuggestion)
    }

    private val metaDataFlow = combine(
        RootShellManager.isRootAvailable,
        RootShellManager.areRulesActive,
        RootShellManager.lastProbeDetail,
        isPingingFlow,
        AdaptiveRootBoostController.activeTier,
    ) { rootAvail, rootActive, rootDetail, pinging, boostTier ->
        MetaBundle(rootAvail, rootActive, rootDetail, pinging, emptyList(), boostTier)
    }

    private val scanAndProjectFlow = combine(
        sniCatalogFlow,
        sniScanProgressFlow,
        sniScanResultsFlow,
        projectMetaFlow,
        isLoadingProjectMetaFlow,
    ) { catalog, progress, sniResults, projectMeta, loadingMeta ->
        ScanProjectBundle(catalog, progress, sniResults, projectMeta, loadingMeta)
    }

    private val auxFlow = combine(
        installedAppsFlow,
        isLoadingAppsFlow,
        isSavingTokenFlow,
        snackbarFlow,
        tokenErrorFlow,
    ) { apps, loadingApps, savingToken, snack, tokenErr ->
        AuxBundle(apps, loadingApps, savingToken, snack, tokenErr)
    }

    private val dnsPingBundleFlow = combine(
        isPingingDnsFlow,
        dnsPingResultsFlow,
        permissionHealthFlow,
        liveWeatherFlow,
        isRootActionBusyFlow,
    ) { pingingDns, dnsPings, permHealth, weather, rootActionBusy ->
        DnsWeatherBundle(pingingDns, dnsPings, permHealth, weather, rootActionBusy)
    }

    val uiState: StateFlow<FptnUiState> = combine(
        coreDataFlow,
        metaDataFlow,
        scanAndProjectFlow,
        auxFlow,
        dnsPingBundleFlow,
    ) { core, meta, sp, aux, dnsWeather ->
        val orderedProfiles = VpnSettings.applyTokenProfileOrder(
            profiles = core.profiles,
            order = core.settings.tokenProfileOrder,
        )
        val enabledServers = orderedProfiles
            .filter { it.enabled }
            .flatMap { it.servers }

        val liveSessionServer = when (val st = core.connectionState) {
            is VpnConnectionState.Connected -> st.server
            is VpnConnectionState.Connecting -> st.server
            is VpnConnectionState.Reconnecting -> st.server
            is VpnConnectionState.WaitingForNetwork -> st.server
            is VpnConnectionState.SwitchingServer -> st.toServer
            else -> null
        }?.let { live ->
            enabledServers.firstOrNull { it.id == live.id } ?: live
        }

        val activeServer = liveSessionServer ?: if (core.settings.autoSelectBestServer && core.settings.selectedServerId == null) {
            enabledServers.minByOrNull { it.pingMs ?: Int.MAX_VALUE }
        } else {
            enabledServers.firstOrNull { it.id == core.settings.selectedServerId }
                ?: enabledServers.firstOrNull()
        }

        FptnUiState(
            profiles = orderedProfiles,
            enabledServers = enabledServers,
            activeServer = activeServer,
            settings = core.settings,
            connectionState = core.connectionState,
            disconnectedAtMillis = core.disconnectedAtMillis,
            criticalFailoverSuggestion = core.criticalFailoverSuggestion,
            trafficStats = TrafficStats(),
            isRootAvailable = meta.rootAvailable,
            areRootRulesActive = meta.rootRulesActive,
            rootProbeDetail = meta.rootProbeDetail,
            rootBoostTier = meta.rootBoostTier,
            isRootActionBusy = dnsWeather.isRootActionBusy,
            permissionHealth = dnsWeather.permissionHealth,
            isPinging = meta.isPinging,
            isPingingDns = dnsWeather.isPingingDns,
            dnsPingResults = dnsWeather.dnsPingResults,
            sniCatalog = sp.sniCatalog,
            sniScanProgress = sp.sniScanProgress,
            sniScanResults = sp.sniScanResults,
            logs = meta.logs,
            installedApps = aux.installedApps,
            isLoadingApps = aux.isLoadingApps,
            isSavingToken = aux.isSavingToken,
            projectMeta = sp.projectMeta,
            isLoadingProjectMeta = sp.isLoadingProjectMeta,
            liveWeather = dnsWeather.liveWeather,
            snackbarMessage = aux.snackbarMessage,
            tokenErrorMessage = aux.tokenErrorMessage,
            isSettingsLoaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = FptnUiState(),
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.ensureInstallSeedInitialized()
            val current = repository.getSettings()
            val catalog = SniAutoScanner.loadCatalogForRegion(getApplication(), current.bypassRegion)
            val eval = com.example.vpn.service.VpnDailySniController.evaluate(
                settings = current,
                catalog = catalog,
            )
            if (eval.shouldUpdate) {
                repository.updateSettings { s ->
                    if (!s.autoRotateSniDaily || ManualOverrideKey.CUSTOM_SNI in s.manualOverrides) {
                        s
                    } else {
                        s.copy(
                            customSni = eval.nextSni,
                            lastDailySniRotationMillis = eval.nextRotationTimestampMillis,
                        )
                    }
                }
                if (eval.rotatedSniValue) {
                    AppLogStore.info("SNI", "Автосмена SNI каждые 24ч: ${eval.nextSni}")
                }
            }
        }
        viewModelScope.launch {
            var prevState: VpnConnectionState = VpnStateHolder.connectionState.value
            VpnStateHolder.connectionState.collect { nextState ->
                if (nextState is VpnConnectionState.Disconnected && prevState !is VpnConnectionState.Disconnected) {
                    lastDisconnectedAtElapsedMs = SystemClock.elapsedRealtime()
                }
                prevState = nextState
            }
        }
        loadOfficialSniCatalogAsync()
        startAutoPingScheduler()
        startBackgroundHealthMonitor()
        refreshProjectMetaIfNeeded()
        checkForAppUpdates(manual = false)
    }

    private fun loadOfficialSniCatalogAsync(region: BypassRegion = BypassRegion.RUSSIA) {
        viewModelScope.launch(Dispatchers.IO) {
            val catalog = SniAutoScanner.loadCatalogForRegion(getApplication(), region)
            sniCatalogFlow.value = catalog
        }
    }

    private fun startBackgroundHealthMonitor() {
        viewModelScope.launch {
            RootShellManager.rootRevokedEvents.collect {
                handleRootRevokedTransition()
            }
        }
        // Zero periodic polling: permissions are refreshed strictly on app startup and ON_RESUME
        // via onAppForegroundChanged(true), and Root access is only checked on startup or explicit user tap.
        viewModelScope.launch {
            val s = repository.getSettings()
            if (isAppInForeground && s.weatherEffectMode == WeatherEffectMode.AUTO_LOCATION && weatherRepository.hasCoarseLocationPermission()) {
                refreshLiveWeather(force = false)
            }
        }
    }

    fun refreshPermissionsAndRootHealth(verifyRoot: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val settings = repository.getSettings()
            val missingNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
            val missingBattery = runCatching {
                val pm = app.getSystemService(PowerManager::class.java)
                pm != null && !pm.isIgnoringBatteryOptimizations(app.packageName)
            }.getOrDefault(false)
            val missingVpn = if (settings.useRootMode && RootShellManager.isRootAvailable.value) {
                false
            } else {
                runCatching { VpnService.prepare(app) != null }.getOrDefault(false)
            }

            permissionHealthFlow.update {
                it.copy(
                    missingNotifications = missingNotif,
                    missingBatteryUnrestricted = missingBattery,
                    missingVpnConsent = missingVpn,
                )
            }

            // Only invoke `su` when explicitly requested by user action (toggle/button)
            if (verifyRoot) {
                val alive = RootShellManager.verifyRootNow()
                if (alive) {
                    permissionHealthFlow.update { it.copy(rootRevokedWarning = false) }
                } else if (settings.useRootMode) {
                    handleRootRevokedTransition()
                }
            }
        }
    }

    private suspend fun handleRootRevokedTransition() {
        val currentSettings = repository.getSettings()
        if (currentSettings.useRootMode || currentSettings.unlockProtectedRuWithRoot || currentSettings.bypassRegion == BypassRegion.NONE || !currentSettings.smartRfRouting) {
            repository.updateSettings {
                it.copy(
                    useRootMode = false,
                    unlockProtectedRuWithRoot = false,
                    smartRfRouting = true,
                    bypassRegion = BypassRegion.sanitize(it.bypassRegion),
                )
            }
        }
        val activeConn = VpnStateHolder.connectionState.value
        if (activeConn is VpnConnectionState.Connected && activeConn.isRootMode) {
            FptnVpnService.stopDisconnect(getApplication())
        }
        permissionHealthFlow.update { it.copy(rootRevokedWarning = true) }
        snackbarFlow.value = "Root-доступ отключён в Magisk/KernelSU - скрытый туннель деактивирован"
    }

    fun dismissRootRevokedWarning() {
        permissionHealthFlow.update { it.copy(rootRevokedWarning = false) }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        val wasForeground = isAppInForeground
        isAppInForeground = inForeground
        if (inForeground && !wasForeground) {
            refreshPermissionsAndRootHealth(verifyRoot = false)
            val s = uiState.value.settings
            if (s.weatherEffectMode == WeatherEffectMode.AUTO_LOCATION && weatherRepository.hasCoarseLocationPermission()) {
                refreshLiveWeather(force = false)
            }
        }
    }

    private fun startAutoPingScheduler() {
        viewModelScope.launch {
            while (isActive) {
                // True zero-wakeup sleep whenever the app is in background or VPN is active.
                if (!com.example.core.lifecycle.AppForegroundTracker.isForeground) {
                    com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow.first { it }
                }
                val connState = VpnStateHolder.connectionState.value
                val vpnIdle = connState is VpnConnectionState.Disconnected || connState is VpnConnectionState.Error
                if (!vpnIdle) {
                    VpnStateHolder.connectionState.first {
                        it is VpnConnectionState.Disconnected || it is VpnConnectionState.Error
                    }
                    continue
                }
                val intervalSec = uiState.value.settings.autoPingIntervalSec
                val uiActive = isAppInForeground &&
                    com.example.core.lifecycle.AppForegroundTracker.isUiActivelyVisible(getApplication())
                if (uiActive && intervalSec > 0 && uiState.value.enabledServers.isNotEmpty() && !isPingingFlow.value) {
                    refreshPings(onSonarPulse = null)
                }
                delay(intervalSec.coerceAtLeast(30) * 1000L)
            }
        }
    }

    fun refreshProjectMetaIfNeeded(force: Boolean = false) {
        if (isLoadingProjectMetaFlow.value) return
        if (!force && projectMetaFlow.value.isLiveLoaded) return
        viewModelScope.launch {
            isLoadingProjectMetaFlow.value = true
            try {
                projectMetaFlow.value = SponsorsFetcher.fetchLive()
            } finally {
                isLoadingProjectMetaFlow.value = false
            }
        }
    }

    fun checkForAppUpdates(manual: Boolean = false) {
        if (appUpdateStatusFlow.value is AppUpdateStatus.Checking) return
        viewModelScope.launch {
            if (manual) {
                appUpdateStatusFlow.value = AppUpdateStatus.Checking
            }
            val result = AppUpdateChecker.checkLatestRelease()
            appUpdateStatusFlow.value = result
            if (manual) {
                val isRu = when (uiState.value.settings.appLanguage) {
                    AppLanguage.RU -> true
                    AppLanguage.EN -> false
                    AppLanguage.SYSTEM -> Locale.getDefault().language.equals("ru", ignoreCase = true)
                }
                when (result) {
                    is AppUpdateStatus.UpToDate -> showMessage(
                        tr(isRu, "Установлена актуальная версия v${result.currentVersion}", "You are on the latest version v${result.currentVersion}"),
                    )
                    is AppUpdateStatus.NoReleasesYet -> showMessage(
                        tr(isRu, "На GitHub пока нет опубликованных релизов", "No GitHub releases published yet"),
                    )
                    is AppUpdateStatus.Error -> showMessage(
                        tr(isRu, "Не удалось проверить обновления", "Could not check for updates"),
                    )
                    else -> Unit
                }
            }
        }
    }

    fun refreshPings(onSonarPulse: (() -> Unit)? = null) {
        val servers = uiState.value.enabledServers
        if (servers.isEmpty() || isPingingFlow.value) return
        val settings = uiState.value.settings
        viewModelScope.launch {
            isPingingFlow.value = true
            try {
                val results = repository.pingServers(
                    servers = servers,
                    sniHost = settings.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN },
                    censorshipStrategy = settings.effectiveCensorshipStrategyName(),
                )
                val reachableCount = results.values.count { it != null }
                AppLogStore.info("Ping", "Проверка завершена: доступно $reachableCount из ${servers.size} узлов")
                onSonarPulse?.invoke()
            } finally {
                isPingingFlow.value = false
            }
        }
    }

    fun startSniAutoScan(onDone: (String?) -> Unit = {}) {
        if (sniScanProgressFlow.value.isScanning) return
        val region = uiState.value.settings.bypassRegion
        val activeServer = uiState.value.activeServer
        val strategy = uiState.value.settings.effectiveCensorshipStrategyName()

        sniScanJob?.cancel()
        sniScanJob = viewModelScope.launch {
            val catalog = withContext(Dispatchers.IO) {
                SniAutoScanner.loadCatalogForRegion(getApplication(), region)
            }
            sniCatalogFlow.value = catalog
            sniScanProgressFlow.value = SniScanProgress(
                isScanning = true,
                checkedCount = 0,
                totalCount = catalog.size,
                currentDomain = catalog.firstOrNull().orEmpty(),
            )
            try {
                val results = SniAutoScanner.autoScanForWorkingSni(
                    domains = catalog,
                    server = activeServer,
                    censorshipStrategyName = strategy,
                    onProgress = { checked, total, current ->
                        sniScanProgressFlow.value = SniScanProgress(
                            isScanning = true,
                            checkedCount = checked,
                            totalCount = total,
                            currentDomain = current,
                        )
                    },
                )
                sniScanResultsFlow.value = results
                val best = results.firstOrNull { it.reachable }
                if (best != null) {
                    repository.updateSettings { it.copy(customSni = best.domain) }
                    sniScanProgressFlow.value = SniScanProgress(
                        isScanning = false,
                        checkedCount = sniScanProgressFlow.value.checkedCount,
                        totalCount = sniScanProgressFlow.value.totalCount,
                        currentDomain = best.domain,
                        foundDomain = best.domain,
                    )
                    snackbarFlow.value = "Рабочий SNI найден и применён: ${best.domain} (${best.rttMs} мс)"
                    onDone(best.domain)
                } else {
                    sniScanProgressFlow.value = SniScanProgress(isScanning = false)
                    snackbarFlow.value = "Рабочий SNI не найден. Попробуйте метод «Маскировка трафика» или другой сервер."
                    onDone(null)
                }
            } catch (ce: CancellationException) {
                sniScanProgressFlow.value = SniScanProgress(isScanning = false)
                throw ce
            } catch (ex: Exception) {
                sniScanProgressFlow.value = SniScanProgress(isScanning = false)
                snackbarFlow.value = "Ошибка автоподбора SNI: ${ex.message}"
            }
        }
    }

    fun stopSniAutoScan() {
        sniScanJob?.cancel()
        sniScanJob = null
        sniScanProgressFlow.value = SniScanProgress(isScanning = false)
        snackbarFlow.value = "Автоподбор SNI остановлен"
    }

    fun addTokenProfile(name: String, rawToken: String, onSuccess: () -> Unit = {}) {
        if (isSavingTokenFlow.value) return
        viewModelScope.launch {
            isSavingTokenFlow.value = true
            tokenErrorFlow.value = null
            try {
                val res = repository.addTokenProfile(name, rawToken)
                res.onSuccess { created ->
                    onSuccess()
                    snackbarFlow.value = "Профиль «${created.name}» добавлен (${created.servers.size} серв.)"
                    refreshPings()
                }.onFailure { err ->
                    tokenErrorFlow.value = err.message ?: "Не удалось распознать токен."
                }
            } finally {
                isSavingTokenFlow.value = false
            }
        }
    }

    fun clearTokenError() {
        tokenErrorFlow.value = null
    }

    fun dismissConnectionError() {
        if (VpnStateHolder.connectionState.value is VpnConnectionState.Error) {
            VpnStateHolder.updateState(VpnConnectionState.Disconnected)
        }
    }

    fun renameTokenProfile(profileId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameProfile(profileId, newName)
            snackbarFlow.value = "Название профиля обновлено"
        }
    }

    fun setTokenProfileEnabled(profileId: Long, enabled: Boolean) {
        viewModelScope.launch {
            repository.setProfileEnabled(profileId, enabled)
        }
    }

    fun deleteTokenProfile(profileId: Long) {
        viewModelScope.launch {
            repository.deleteProfile(profileId)
            snackbarFlow.value = "Профиль удалён"
        }
    }

    private fun triggerLiveReconnectIfVpnActive(
        isServerSwitch: Boolean = false,
        debounceMs: Long = 650L,
    ): Boolean {
        val currentState = VpnStateHolder.connectionState.value
        if (!currentState.isTunnelBusyOrActive || currentState is VpnConnectionState.Disconnecting) {
            return false
        }
        val targetServerId = (currentState as? VpnConnectionState.Connected)?.server?.id
            ?: (currentState as? VpnConnectionState.Connecting)?.server?.id
            ?: (currentState as? VpnConnectionState.Reconnecting)?.server?.id
            ?: (currentState as? VpnConnectionState.SwitchingServer)?.toServer?.id
            ?: uiState.value.activeServer?.id
            ?: return false

        synchronized(reconnectDebounceLock) {
            liveReconnectDebounceJob?.cancel()
            val effectiveIsServerSwitch = isServerSwitch || pendingLiveReconnectIsServerSwitch
            if (debounceMs <= 0L) {
                pendingLiveReconnectIsServerSwitch = false
                liveReconnectDebounceJob = null
                FptnVpnService.startConnect(getApplication(), targetServerId, isServerSwitch = effectiveIsServerSwitch)
            } else {
                pendingLiveReconnectIsServerSwitch = effectiveIsServerSwitch
                liveReconnectDebounceJob = viewModelScope.launch {
                    delay(debounceMs)
                    val stickySwitch = synchronized(reconnectDebounceLock) {
                        val flag = pendingLiveReconnectIsServerSwitch
                        pendingLiveReconnectIsServerSwitch = false
                        flag
                    }
                    val latest = VpnStateHolder.connectionState.value
                    if (latest.isTunnelBusyOrActive && latest !is VpnConnectionState.Disconnecting) {
                        val freshTargetId = (latest as? VpnConnectionState.Connected)?.server?.id
                            ?: uiState.value.activeServer?.id
                            ?: targetServerId
                        FptnVpnService.startConnect(getApplication(), freshTargetId, isServerSwitch = stickySwitch)
                    }
                }
            }
        }
        return true
    }

    fun selectAutoServer() {
        val wasActive = uiState.value.isVpnActive
        val bestServer = uiState.value.enabledServers.minByOrNull { it.pingMs ?: Int.MAX_VALUE }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    autoSelectBestServer = true,
                    selectedServerId = null,
                    manualOverrides = it.manualOverrides - ManualOverrideKey.SERVER,
                )
            }
            if (wasActive && bestServer != null) {
                snackbarFlow.value = "Переключение на лучший узел: ${bestServer.cleanName}…"
                FptnVpnService.startConnect(getApplication(), bestServer.id, isServerSwitch = true)
            }
        }
    }

    fun selectServer(server: FptnServer) {
        val wasActive = uiState.value.isVpnActive
        val currentConnectedId = (uiState.value.connectionState as? VpnConnectionState.Connected)?.server?.id
        VpnStateHolder.dismissCriticalFailoverSuggestion()
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    autoSelectBestServer = false,
                    selectedServerId = server.id,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.SERVER,
                )
            }
            if (wasActive && currentConnectedId != server.id) {
                snackbarFlow.value = "Переключение на ${server.cleanName}…"
                FptnVpnService.startConnect(getApplication(), server.id, isServerSwitch = true)
            }
        }
    }

    fun acceptCriticalFailoverSuggestion() {
        val suggestion = VpnStateHolder.criticalFailoverSuggestion.value ?: return
        val target = suggestion.suggestedServer
        VpnStateHolder.dismissCriticalFailoverSuggestion()
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    autoSelectBestServer = false,
                    selectedServerId = target.id,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.SERVER,
                )
            }
            snackbarFlow.value = "Переключаемся на ${target.cleanName}…"
            FptnVpnService.startConnect(getApplication(), target.id, isServerSwitch = true)
        }
    }

    fun dismissCriticalFailoverSuggestion() {
        VpnStateHolder.dismissCriticalFailoverSuggestion()
    }

    fun updateServerSortOrder(order: com.example.domain.model.ServerSortOrder) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(serverSortOrder = order) }
        }
    }

    private fun manualOverrideKeysCoveredByPreset(
        preset: com.example.domain.model.NetworkPreset,
    ): Set<ManualOverrideKey> = buildSet {
        if (preset.overrideBypass) {
            add(ManualOverrideKey.BYPASS_METHOD)
            add(ManualOverrideKey.CUSTOM_SNI)
        }
        if (preset.overrideSlidingTunnel) add(ManualOverrideKey.SLIDING_TUNNEL)
        if (preset.overrideMtu) add(ManualOverrideKey.TUN_MTU)
        if (preset.overrideWatchdog) add(ManualOverrideKey.WATCHDOG)
        if (preset.overrideReconnect) add(ManualOverrideKey.RECONNECT)
        if (preset.effectiveDnsModeOverride() != null) add(ManualOverrideKey.DNS)
        if (preset.bypassRegionOverride != null) add(ManualOverrideKey.ROUTING_REGION)
        if (preset.preferredServerId != null) add(ManualOverrideKey.SERVER)
    }

    fun applyNetworkPreset(presetId: String) {
        viewModelScope.launch {
            var appliedName: String? = null
            var changedServer = false
            val currentTransport = com.example.vpn.service.VpnPhysicalNetworkHelper.detectCurrentPhysicalTransport(
                context = getApplication(),
                preferredTrackedTransport = null,
            )
            repository.updateSettings { current ->
                val preset = current.networkPresets.firstOrNull { it.id == presetId }
                if (preset != null) {
                    appliedName = preset.name
                    val coveredKeys = manualOverrideKeysCoveredByPreset(preset)
                    val baseClearedOverrides = if (preset.forceOverrideManualLocks) {
                        emptySet()
                    } else {
                        current.manualOverrides - coveredKeys
                    }
                    // Pin ManualOverrideKey.PRESET whenever user manually picks a MANUAL preset OR
                    // overrides the current network transport (e.g. choosing Mobile preset while on Wi-Fi),
                    // so auto-switch never clobbers the user's explicit choice on reconnect.
                    val shouldPinPreset = preset.trigger == NetworkPresetTrigger.MANUAL ||
                        (current.autoSwitchPresetsByNetwork && currentTransport != null && preset.trigger != currentTransport)
                    val finalOverrides = if (shouldPinPreset) {
                        baseClearedOverrides + ManualOverrideKey.PRESET
                    } else {
                        baseClearedOverrides - ManualOverrideKey.PRESET
                    }
                    val effectiveRegionForPreset = preset.bypassRegionOverride ?: current.bypassRegion
                    val dailySni = if ((current.autoRotateSniDaily || preset.autoRotateSniDaily) && ManualOverrideKey.CUSTOM_SNI !in finalOverrides) {
                        com.example.domain.model.DailySniRotator.resolveForPreset(
                            preset = preset,
                            region = effectiveRegionForPreset,
                            catalog = sniCatalogFlow.value,
                        )
                    } else {
                        null
                    }
                    val applied = current.copy(manualOverrides = finalOverrides).applyPreset(
                        preset = preset,
                        respectManualOverrides = false,
                        dailySniOverride = dailySni,
                    )
                    changedServer = applied.selectedServerId != current.selectedServerId ||
                        applied.autoSelectBestServer != current.autoSelectBestServer
                    val stamped = if (dailySni != null && !dailySni.equals(current.customSni, ignoreCase = true)) {
                        applied.copy(lastDailySniRotationMillis = System.currentTimeMillis())
                    } else {
                        applied
                    }
                    stamped.copy(manualOverrides = finalOverrides)
                } else {
                    current
                }
            }
            appliedName?.let { name ->
                val reconnected = triggerLiveReconnectIfVpnActive(isServerSwitch = changedServer, debounceMs = 0L)
                AppLogStore.info("Preset", "Применён пресет «$name»${if (reconnected) " (переподключение)" else ""}")
                snackbarFlow.value = if (reconnected) {
                    "Пресет «$name» применён - переподключение…"
                } else {
                    "Пресет «$name» применён"
                }
            }
        }
    }

    fun duplicateNetworkPreset(presetId: String) {
        viewModelScope.launch {
            var clonedName: String? = null
            repository.updateSettings { current ->
                val source = current.networkPresets.firstOrNull { it.id == presetId } ?: return@updateSettings current
                val copyName = "${source.name} (копия)"
                clonedName = copyName
                val copyPreset = source.copy(
                    id = "preset_${UUID.randomUUID().toString().take(8)}",
                    name = copyName,
                    trigger = NetworkPresetTrigger.MANUAL,
                    isBuiltIn = false,
                )
                current.copy(networkPresets = current.networkPresets + copyPreset)
            }
            clonedName?.let { name ->
                snackbarFlow.value = "Создана копия пресета: «$name»"
            }
        }
    }

    fun saveNetworkPreset(preset: com.example.domain.model.NetworkPreset) {
        val cleanedName = preset.name.trim()
        if (cleanedName.isEmpty()) {
            snackbarFlow.value = "Введите название пресета"
            return
        }
        val normalized = preset.copy(
            id = preset.id.ifBlank { "preset_${UUID.randomUUID().toString().take(8)}" },
            name = cleanedName,
            customSni = preset.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN },
        )
        viewModelScope.launch {
            var editedActivePreset = false
            repository.updateSettings { current ->
                val existingIdx = current.networkPresets.indexOfFirst { it.id == normalized.id }
                val nextList = if (existingIdx >= 0) {
                    current.networkPresets.toMutableList().apply { set(existingIdx, normalized) }
                } else {
                    current.networkPresets + normalized
                }
                val updated = current.copy(networkPresets = nextList)
                editedActivePreset = current.activePresetId == normalized.id
                if (editedActivePreset) {
                    val coveredKeys = manualOverrideKeysCoveredByPreset(normalized)
                    val clearedOverrides = if (normalized.forceOverrideManualLocks) {
                        emptySet()
                    } else {
                        updated.manualOverrides - coveredKeys
                    }
                    val dailySni = if (normalized.autoRotateSniDaily && ManualOverrideKey.CUSTOM_SNI !in clearedOverrides) {
                        com.example.domain.model.DailySniRotator.resolveForPreset(
                            preset = normalized,
                            region = normalized.bypassRegionOverride ?: updated.bypassRegion,
                            catalog = sniCatalogFlow.value,
                        )
                    } else {
                        null
                    }
                    updated.copy(manualOverrides = clearedOverrides)
                        .applyPreset(normalized, respectManualOverrides = false, dailySniOverride = dailySni)
                        .copy(manualOverrides = clearedOverrides)
                } else {
                    updated
                }
            }
            val reconnected = if (editedActivePreset) triggerLiveReconnectIfVpnActive() else false
            snackbarFlow.value = if (reconnected) {
                "Пресет «${normalized.name}» сохранён • Применяется в туннеле…"
            } else {
                "Пресет «${normalized.name}» сохранён"
            }
        }
    }

    fun deleteNetworkPreset(presetId: String) {
        viewModelScope.launch {
            var deletedName = ""
            repository.updateSettings { current ->
                val target = current.networkPresets.firstOrNull { it.id == presetId }
                deletedName = target?.name.orEmpty()
                val remaining = current.networkPresets.filterNot { it.id == presetId }
                val wasActive = current.activePresetId == presetId
                current.copy(
                    networkPresets = remaining,
                    activePresetId = if (wasActive) null else current.activePresetId,
                    manualOverrides = if (wasActive) {
                        current.manualOverrides - ManualOverrideKey.PRESET
                    } else {
                        current.manualOverrides
                    },
                )
            }
            if (deletedName.isNotEmpty()) {
                snackbarFlow.value = "Пресет «$deletedName» удалён"
            }
        }
    }

    fun restoreDefaultNetworkPresets() {
        viewModelScope.launch {
            val catalog = sniCatalogFlow.value
            val defaults = VpnSettings.generateRandomizedDefaultPresets(
                sniPool = catalog,
                seed = System.nanoTime(),
            )
            repository.updateSettings { current ->
                val existingIds = current.networkPresets.map { it.id }.toSet()
                val missing = defaults.filterNot { it.id in existingIds }
                current.copy(networkPresets = missing + current.networkPresets)
            }
            snackbarFlow.value = "Базовые пресеты восстановлены с индивидуальными SNI"
        }
    }

    fun regenerateRandomizedPresetSnis() {
        viewModelScope.launch {
            val catalog = sniCatalogFlow.value
            val fresh = VpnSettings.generateRandomizedDefaultPresets(
                sniPool = catalog,
                seed = System.nanoTime(),
            )
            val byId = fresh.associateBy { it.id }
            repository.updateSettings { current ->
                val updated = current.networkPresets.map { preset ->
                    byId[preset.id]?.let { sample ->
                        preset.copy(
                            customSni = sample.customSni,
                            sniSpoofingMode = sample.sniSpoofingMode,
                        )
                    } ?: preset
                }
                current.copy(networkPresets = updated)
            }
            snackbarFlow.value = "Для базовых пресетов подобраны новые случайные SNI и TLS-профили"
        }
    }

    fun setAutoSwitchPresetsByNetwork(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    autoSwitchPresetsByNetwork = enabled,
                    manualOverrides = if (enabled) it.manualOverrides - ManualOverrideKey.PRESET else it.manualOverrides,
                )
            }
        }
    }

    fun startVpnConnection() {
        val currentState = VpnStateHolder.connectionState.value
        val nowMs = SystemClock.elapsedRealtime()
        // Prevent accidental double-tap on Disconnect from triggering an unwanted reconnect!
        if (isConnectBlockedByDisconnectCooldown(
                state = currentState,
                nowElapsedMs = nowMs,
                lastDisconnectRequestElapsedMs = lastDisconnectRequestElapsedMs,
                lastDisconnectedAtElapsedMs = lastDisconnectedAtElapsedMs,
            )
        ) {
            return
        }
        val server = uiState.value.activeServer
        if (server == null) {
            snackbarFlow.value = "Сначала добавьте реальный токен FPTN"
            return
        }
        synchronized(reconnectDebounceLock) {
            liveReconnectDebounceJob?.cancel()
            liveReconnectDebounceJob = null
            pendingLiveReconnectIsServerSwitch = false
        }
        FptnVpnService.startConnect(getApplication(), server.id)
    }

    fun stopVpnConnection() {
        val currentState = VpnStateHolder.connectionState.value
        if (currentState is VpnConnectionState.Disconnecting || currentState is VpnConnectionState.Disconnected) {
            return
        }
        lastDisconnectRequestElapsedMs = SystemClock.elapsedRealtime()
        synchronized(reconnectDebounceLock) {
            liveReconnectDebounceJob?.cancel()
            liveReconnectDebounceJob = null
            pendingLiveReconnectIsServerSwitch = false
        }
        // Emit Disconnecting synchronously BEFORE starting service teardown so the UI & haptics
        // respond on the very next frame (<16ms) with zero perceived lag!
        VpnStateHolder.updateState(VpnConnectionState.Disconnecting("Отключение туннеля…"))
        FptnVpnService.stopDisconnect(getApplication())
    }

    fun updateBypassMethod(method: BypassMethod) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    bypassMethod = method,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.BYPASS_METHOD,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Метод «${method.shortTitle}» применён - переподключение…"
            }
        }
    }

    fun updateSniSpoofingMode(mode: SniSpoofingMode) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    bypassMethod = BypassMethod.SNI_REALITY,
                    sniSpoofingMode = mode,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.BYPASS_METHOD,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Профиль ${mode.title} применён - переподключение…"
            }
        }
    }

    fun updateSlidingTunnelMode(mode: SlidingTunnelMode) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    slidingTunnelMode = mode,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.SLIDING_TUNNEL,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Туннель «${mode.shortTitle}» применён - переподключение…"
            }
        }
    }

    fun cycleSlidingTunnelQuick() {
        viewModelScope.launch {
            var nextMode = SlidingTunnelMode.ROLLING_TUNNEL
            repository.updateSettings { current ->
                val modes = SlidingTunnelMode.entries
                val nextIndex = (modes.indexOf(current.slidingTunnelMode) + 1) % modes.size
                nextMode = modes[nextIndex]
                current.copy(
                    slidingTunnelMode = nextMode,
                    manualOverrides = current.manualOverrides + ManualOverrideKey.SLIDING_TUNNEL,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Туннель «${nextMode.shortTitle}» - переподключение…"
            }
        }
    }

    fun updateCustomSni(sni: String) {
        val cleaned = sni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    customSni = cleaned,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.CUSTOM_SNI,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "SNI $cleaned применён - переподключение…"
            }
        }
    }

    fun setAutoRotateSniDaily(enabled: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.updateSettings { current ->
                current.copy(
                    autoRotateSniDaily = enabled,
                    lastDailySniRotationMillis = if (enabled && current.lastDailySniRotationMillis <= 0L) now else current.lastDailySniRotationMillis,
                    manualOverrides = if (enabled) current.manualOverrides - ManualOverrideKey.CUSTOM_SNI else current.manualOverrides,
                )
            }
            AppLogStore.info("SNI", "Автосмена SNI каждые 24 часа: ${if (enabled) "включена" else "выключена"}")
            snackbarFlow.value = if (enabled) {
                "Автосмена SNI каждые 24 часа включена"
            } else {
                "Автосмена SNI каждые 24 часа выключена"
            }
        }
    }

    fun rotateSniNow() {
        viewModelScope.launch {
            val current = repository.getSettings()
            val eval = com.example.vpn.service.VpnDailySniController.rotateImmediately(
                settings = current,
                catalog = sniCatalogFlow.value,
            )
            repository.updateSettings { s ->
                s.copy(
                    customSni = eval.nextSni,
                    lastDailySniRotationMillis = eval.nextRotationTimestampMillis,
                    manualOverrides = if (s.autoRotateSniDaily) s.manualOverrides - ManualOverrideKey.CUSTOM_SNI else s.manualOverrides,
                )
            }
            AppLogStore.info("SNI", "Ручная ротация SNI: ${eval.nextSni}")
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Новый SNI: ${eval.nextSni} — переподключение…"
            } else {
                "Новый SNI выбран: ${eval.nextSni}"
            }
        }
    }

    fun resetDefaultSni() {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    customSni = VpnSettings.DEFAULT_SNI_DOMAIN,
                    manualOverrides = it.manualOverrides - ManualOverrideKey.CUSTOM_SNI,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "SNI сброшен на автомат (${VpnSettings.DEFAULT_SNI_DOMAIN}) - переподключение…"
            } else {
                "SNI сброшен на официальный (${VpnSettings.DEFAULT_SNI_DOMAIN})"
            }
        }
    }

    /**
     * Rolls a fresh random SNI distinct from the current one - either from the active region's
     * priority list or from the full official SNI catalog.
     */
    fun pickRandomSni(regionOnly: Boolean = true) {
        viewModelScope.launch {
            val current = repository.getSettings()
            val pool = if (regionOnly && current.bypassRegion.recommendedSnis.isNotEmpty()) {
                current.bypassRegion.recommendedSnis
            } else {
                (current.bypassRegion.recommendedSnis + sniCatalogFlow.value)
            }.map { it.trim().lowercase() }
                .filter { it.contains('.') && !it.contains(' ') }
                .distinct()
            val candidates = pool.filterNot { it.equals(current.customSni, ignoreCase = true) }
                .ifEmpty { pool }
            val chosen = candidates.randomOrNull() ?: VpnSettings.DEFAULT_SNI_DOMAIN
            repository.updateSettings {
                it.copy(
                    customSni = chosen,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.CUSTOM_SNI,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Выбран SNI: $chosen - переподключение…"
            } else {
                "Выбран случайный SNI: $chosen"
            }
        }
    }

    /**
     * Applies a complete country anti-DPI preset (Russia TSPU, China GFW, Iran Filternet, Vietnam,
     * Turkmenistan, or Global Stealth) in a single atomic transaction: bypass method, uTLS Reality
     * fingerprint, sliding tunnel mode, MTU, primary SNI, and matching regional bypass zone.
     */
    fun applyCountryDpiProfile(profileId: String) {
        val profile = CountryDpiProfile.byId(profileId) ?: return
        viewModelScope.launch {
            repository.updateSettings { current ->
                val nextRegion = profile.bypassRegion ?: current.bypassRegion
                current.copy(
                    bypassMethod = profile.bypassMethod,
                    sniSpoofingMode = profile.sniSpoofingMode,
                    slidingTunnelMode = profile.slidingTunnelMode,
                    tunMtu = profile.recommendedMtu,
                    customSni = profile.primarySni,
                    bypassRegion = nextRegion,
                    manualOverrides = current.manualOverrides + setOf(
                        ManualOverrideKey.BYPASS_METHOD,
                        ManualOverrideKey.SLIDING_TUNNEL,
                        ManualOverrideKey.TUN_MTU,
                        ManualOverrideKey.CUSTOM_SNI,
                    ),
                )
            }
            val updatedCatalog = withContext(Dispatchers.IO) {
                SniAutoScanner.loadCatalogForCountryProfile(getApplication(), profile)
            }
            sniCatalogFlow.value = updatedCatalog
            AppLogStore.info(
                "Bypass",
                "Применён профиль обхода ${profile.flagEmoji} ${profile.titleRu} (${profile.dpiBadgeRu}): " +
                    "${profile.bypassMethod.shortTitle}, ${profile.sniSpoofingMode.nativeStrategyName()}, " +
                    "${profile.slidingTunnelMode.shortTitle}, MTU=${profile.recommendedMtu}, SNI=${profile.primarySni}",
            )
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "${profile.flagEmoji} Профиль «${profile.titleRu}» применён - переподключение…"
            } else {
                "${profile.flagEmoji} Профиль «${profile.titleRu}» (${profile.dpiBadgeRu}) применён"
            }
        }
    }

    /**
     * Runs native SniChecker scan prioritizing high-survival SNI candidates for the selected
     * country DPI profile (China GFW, Iran Filternet, Vietnam, Turkmenistan, Russia TSPU).
     */
    fun scanSniForCountryProfile(profileId: String) {
        if (!sniScanInFlight.compareAndSet(false, true)) return
        val profile = CountryDpiProfile.byId(profileId) ?: run {
            sniScanInFlight.set(false)
            startSniAutoScan()
            return
        }
        val activeServer = uiState.value.activeServer
        val strategy = when (profile.bypassMethod) {
            BypassMethod.TLS_OBFUSCATION -> "OBFUSCATION"
            BypassMethod.SNI_REALITY -> profile.sniSpoofingMode.nativeStrategyName()
        }

        sniScanJob?.cancel()
        sniScanJob = viewModelScope.launch {
            try {
                val catalog = withContext(Dispatchers.IO) {
                    SniAutoScanner.loadCatalogForCountryProfile(getApplication(), profile)
                }
                sniCatalogFlow.value = catalog
                sniScanProgressFlow.value = SniScanProgress(
                    isScanning = true,
                    checkedCount = 0,
                    totalCount = catalog.size,
                    currentDomain = catalog.firstOrNull().orEmpty(),
                )
                val results = SniAutoScanner.autoScanForWorkingSni(
                    domains = catalog,
                    server = activeServer,
                    censorshipStrategyName = strategy,
                    onProgress = { checked, total, current ->
                        sniScanProgressFlow.value = SniScanProgress(
                            isScanning = true,
                            checkedCount = checked,
                            totalCount = total,
                            currentDomain = current,
                        )
                    },
                )
                sniScanResultsFlow.value = results
                val best = results.firstOrNull { it.reachable }
                if (best != null) {
                    repository.updateSettings {
                        it.copy(
                            customSni = best.domain,
                            manualOverrides = it.manualOverrides + ManualOverrideKey.CUSTOM_SNI,
                        )
                    }
                    sniScanProgressFlow.value = SniScanProgress(
                        isScanning = false,
                        checkedCount = sniScanProgressFlow.value.checkedCount,
                        totalCount = sniScanProgressFlow.value.totalCount,
                        currentDomain = best.domain,
                        foundDomain = best.domain,
                    )
                    snackbarFlow.value = "${profile.flagEmoji} Найден рабочий SNI: ${best.domain} (${best.rttMs} мс)"
                } else {
                    sniScanProgressFlow.value = SniScanProgress(isScanning = false)
                    snackbarFlow.value = "${profile.flagEmoji} Рабочий SNI не найден - попробуйте сменить метод или сервер"
                }
            } catch (_: CancellationException) {
                sniScanProgressFlow.value = SniScanProgress(isScanning = false)
            } catch (ex: Exception) {
                sniScanProgressFlow.value = SniScanProgress(isScanning = false)
                snackbarFlow.value = "Ошибка сканирования SNI: ${ex.message ?: ex.javaClass.simpleName}"
            } finally {
                if (sniScanProgressFlow.value.isScanning) {
                    sniScanProgressFlow.value = sniScanProgressFlow.value.copy(isScanning = false)
                }
                sniScanInFlight.set(false)
            }
        }
    }

    /**
     * One-tap smart connection doctor invoked from the Error diagnostic card:
     * rotates SNI to a fresh regional domain, switches strategy between OBFUSCATION/SNI,
     * selects an alternative healthy server if available, and reconnects immediately.
     */
    fun autoHealConnection() {
        viewModelScope.launch {
            val state = uiState.value
            val current = state.settings
            val failedServerId = (state.connectionState as? VpnConnectionState.Error)?.server?.id
                ?: state.activeServer?.id

            val nextMethod = if (current.bypassMethod == BypassMethod.SNI_REALITY) {
                BypassMethod.TLS_OBFUSCATION
            } else {
                BypassMethod.SNI_REALITY
            }
            val nextSpoof = if (nextMethod == BypassMethod.SNI_REALITY) SniSpoofingMode.SNI else current.sniSpoofingMode
            val regionalPool = (current.bypassRegion.recommendedSnis + sniCatalogFlow.value)
                .map { it.trim().lowercase() }
                .filter { it.contains('.') && !it.equals(current.customSni, ignoreCase = true) }
                .distinct()
            val nextSni = regionalPool.randomOrNull() ?: current.customSni

            val isServerPinnedByUser = !current.autoSelectBestServer ||
                current.selectedServerId != null ||
                ManualOverrideKey.SERVER in current.manualOverrides
            val targetServer = if (isServerPinnedByUser) {
                state.enabledServers.firstOrNull { it.id == current.selectedServerId }
                    ?: state.activeServer
            } else {
                state.enabledServers
                    .filter { it.id != failedServerId }
                    .minByOrNull { it.pingMs ?: Int.MAX_VALUE }
                    ?: state.activeServer
            }

            repository.updateSettings {
                it.copy(
                    bypassMethod = nextMethod,
                    sniSpoofingMode = nextSpoof,
                    customSni = nextSni,
                )
            }
            if (targetServer != null) {
                snackbarFlow.value = "Подбор SNI: ${nextMethod.shortTitle} • $nextSni → ${targetServer.cleanName}"
                FptnVpnService.startConnect(getApplication(), targetServer.id, isServerSwitch = false)
            } else {
                snackbarFlow.value = "Подбор SNI: обновлён метод и SNI ($nextSni)"
            }
        }
    }

    fun reorderTokenProfiles(orderedIds: List<Long>) {
        val cleaned = orderedIds.distinct()
        viewModelScope.launch {
            repository.updateSettings { it.copy(tokenProfileOrder = cleaned) }
        }
    }

    fun setRootModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                val alive = RootShellManager.isCachedRootSessionAlive() || RootShellManager.verifyRootNow()
                if (!alive) {
                    repository.updateSettings { it.copy(useRootMode = false, unlockProtectedRuWithRoot = false) }
                    snackbarFlow.value = "Root-права отозваны или недоступны - выдайте доступ в Magisk/KernelSU"
                    return@launch
                }
                permissionHealthFlow.update { it.copy(rootRevokedWarning = false) }
            }
            repository.updateSettings { it.copy(useRootMode = enabled) }
            AppLogStore.info("RootMode", "Безопасный Root-режим ${if (enabled) "включён" else "выключен"}")
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Root-режим ${if (enabled) "включён" else "выключен"} — переподключение…"
            }
        }
    }

    fun setAllowSecondaryVpnChaining(enabled: Boolean) {
        viewModelScope.launch {
            var useRootNow = false
            repository.updateSettings {
                useRootNow = it.useRootMode
                it.copy(allowSecondaryVpnChaining = enabled)
            }
            AppLogStore.info(
                "RootMode",
                "Совместимость с другим VPN (chaining поверх Stealth Root): ${if (enabled) "включена" else "выключена"}",
            )
            if (useRootNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Цепочка VPN обновлена - переподключение Root-туннеля…"
            }
        }
    }

    fun updateRootTunInterfaceName(rawName: String) {
        viewModelScope.launch {
            val sanitized = com.example.domain.root.SafeRootRulePlanner.sanitizeTunName(rawName)
            var useRootNow = false
            repository.updateSettings {
                useRootNow = it.useRootMode
                it.copy(rootTunInterfaceName = sanitized)
            }
            AppLogStore.info("RootMode", "Имя скрытого TUN-интерфейса задано: $sanitized")
            if (useRootNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Интерфейс $sanitized сохранён - переподключение…"
            } else {
                snackbarFlow.value = "Интерфейс скрытого TUN: $sanitized"
            }
        }
    }

    fun setRootAdaptiveBoostEnabled(enabled: Boolean) {
        viewModelScope.launch {
            var useRootNow = false
            repository.updateSettings {
                useRootNow = it.useRootMode
                it.copy(rootAdaptiveBoostEnabled = enabled)
            }
            AppLogStore.info(
                "RootBoost",
                "Адаптивное ускорение Root TUN: ${if (enabled) "включено" else "выключено"}",
            )
            if (useRootNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = if (enabled) {
                    "Адаптивное ускорение включено - применяется к Root-туннелю…"
                } else {
                    "Адаптивное ускорение выключено - стандартный режим"
                }
            } else {
                snackbarFlow.value = if (enabled) {
                    "Адаптивное ускорение Root TUN включено (уступает ресурсы играм)"
                } else {
                    "Адаптивное ускорение Root TUN выключено"
                }
            }
        }
    }

    fun setRootDnsRedirectEnabled(enabled: Boolean) {
        viewModelScope.launch {
            var useRootNow = false
            repository.updateSettings {
                useRootNow = it.useRootMode
                it.copy(rootDnsRedirectEnabled = enabled)
            }
            AppLogStore.info("RootMode", "DNS-перенаправление через iptables: ${if (enabled) "включено" else "выключено"}")
            if (useRootNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Правила DNS iptables обновлены — переподключение…"
            } else {
                snackbarFlow.value = if (enabled) {
                    "DNS-перенаправление через iptables включено"
                } else {
                    "DNS-перенаправление через iptables выключено"
                }
            }
        }
    }

    fun setRootGlobalTtlEnabled(enabled: Boolean) {
        viewModelScope.launch {
            var useRootNow = false
            var ttl = 64
            repository.updateSettings {
                useRootNow = it.useRootMode
                ttl = it.rootGlobalTtlValue
                it.copy(rootGlobalTtlEnabled = enabled)
            }
            AppLogStore.info("RootMode", "Фиксация TTL через iptables (TTL=$ttl): ${if (enabled) "включена" else "выключена"}")
            if (useRootNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = if (enabled) {
                    "TTL=$ttl применён через iptables — переподключение…"
                } else {
                    "Фиксация TTL отключена — переподключение…"
                }
            } else {
                snackbarFlow.value = if (enabled) {
                    "Глобальная фиксация TTL=$ttl (IPv4/IPv6) включена"
                } else {
                    "Глобальная фиксация TTL выключена"
                }
            }
        }
    }

    fun updateRootGlobalTtlValue(ttl: Int) {
        val clamped = ttl.coerceIn(32, 255)
        viewModelScope.launch {
            var useRootNow = false
            var ttlEnabledNow = false
            repository.updateSettings {
                useRootNow = it.useRootMode
                ttlEnabledNow = it.rootGlobalTtlEnabled
                it.copy(rootGlobalTtlValue = clamped)
            }
            if (useRootNow && ttlEnabledNow && triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "TTL обновлён на $clamped — переподключение…"
            } else {
                snackbarFlow.value = "Значение TTL: $clamped"
            }
        }
    }

    /**
     * Explicit user-initiated Root re-verification: ALWAYS runs a fresh `su -c id` check off the
     * Main thread with single-flight deduplication so rapid taps never block navigation or UI.
     */
    fun verifyRootAccessLive() {
        if (!rootActionInFlight.compareAndSet(false, true)) return
        isRootActionBusyFlow.value = true
        viewModelScope.launch {
            try {
                val (granted, detail) = withContext(Dispatchers.IO) {
                    RootShellManager.requestRootAccessExplicitly()
                }
                if (granted) {
                    permissionHealthFlow.update { it.copy(rootRevokedWarning = false) }
                    refreshPermissionsAndRootHealth(verifyRoot = false)
                    snackbarFlow.value = "Root-доступ подтверждён. Раздел Root-режима доступен."
                } else {
                    snackbarFlow.value = detail
                }
            } finally {
                isRootActionBusyFlow.value = false
                rootActionInFlight.set(false)
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setUnlockProtectedRuWithRoot(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    unlockProtectedRuWithRoot = false,
                    smartRfRouting = true,
                    bypassRegion = BypassRegion.sanitize(it.bypassRegion),
                )
            }
            snackbarFlow.value = "Встроенная защита РФ-приложений закреплена постоянно для сохранности серверов FPTN (браузеры и VPN не блокируются)"
        }
    }

    fun requestRootAccessManually() {
        verifyRootAccessLive()
    }

    fun cleanupRootRulesNow() {
        if (!rootActionInFlight.compareAndSet(false, true)) return
        isRootActionBusyFlow.value = true
        viewModelScope.launch {
            try {
                val ok = withContext(Dispatchers.IO) {
                    AdaptiveRootBoostController.stop()
                    RootShellManager.cleanupRulesSynchronously()
                }
                snackbarFlow.value = if (ok) {
                    "Все изолированные Root-правила очищены"
                } else {
                    "Очистка завершена (нет активного Root-сеанса)"
                }
            } finally {
                isRootActionBusyFlow.value = false
                rootActionInFlight.set(false)
            }
        }
    }

    fun updateSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(splitTunnelMode = mode) }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Режим приложений «${mode.title}» сохранён • Применяется в туннеле…"
            }
        }
    }

    fun togglePackageSelection(packageName: String) {
        if (ProtectedRuApps.isProtected(getApplication(), packageName)) {
            val category = ProtectedRuApps.categorizePackage(packageName).titleRu
            snackbarFlow.value = "Защита РФ ($category): приложение всегда работает напрямую для сохранности серверов FPTN"
            return
        }
        viewModelScope.launch {
            repository.updateSettings { current ->
                val next = current.selectedPackages.toMutableSet()
                if (!next.add(packageName)) {
                    next.remove(packageName)
                }
                current.copy(selectedPackages = next)
            }
            if (triggerLiveReconnectIfVpnActive(debounceMs = 900L)) {
                snackbarFlow.value = "Список приложений сохранён • Применяется в туннеле…"
            }
        }
    }

    fun addManualPackage(packageName: String) {
        val cleaned = packageName.trim()
        if (cleaned.isEmpty() || !cleaned.contains('.')) {
            snackbarFlow.value = "Введите корректное имя пакета (например, org.telegram.messenger)"
            return
        }
        if (ProtectedRuApps.isProtected(getApplication(), cleaned)) {
            val category = ProtectedRuApps.categorizePackage(cleaned).titleRu
            snackbarFlow.value = "$cleaned входит во встроенную защиту РФ ($category) и всегда работает напрямую"
            return
        }
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(selectedPackages = current.selectedPackages + cleaned)
            }
            val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 800L)
            snackbarFlow.value = if (reconnected) {
                "Пакет $cleaned добавлен • Применяется в туннеле…"
            } else {
                "Пакет $cleaned добавлен"
            }
        }
    }

    fun updateBypassRegion(region: BypassRegion) {
        viewModelScope.launch {
            val hasRoot = RootShellManager.isRootAvailable.value
            if (region == BypassRegion.NONE && !hasRoot) {
                snackbarFlow.value = "Отключение обхода зон .ru / .рф / .su доступно только при наличии Root"
                return@launch
            }
            repository.updateSettings {
                it.copy(
                    bypassRegion = region,
                    smartRfRouting = region != BypassRegion.NONE,
                    unlockProtectedRuWithRoot = false,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.ROUTING_REGION,
                )
            }
            loadOfficialSniCatalogAsync(region)
            val reconnected = triggerLiveReconnectIfVpnActive()
            if (region.recommendedSnis.isNotEmpty() || reconnected) {
                snackbarFlow.value = if (reconnected) {
                    "Регион «${region.title}» применён - переподключение…"
                } else {
                    "Регион «${region.title}»: база GeoIP и приоритетные SNI обновлены"
                }
            }
            if (region != BypassRegion.NONE && repository.getSettings().geoIpAutoUpdateEnabled) {
                viewModelScope.launch(Dispatchers.IO) {
                    com.example.data.remote.GeoIpDatabaseManager.autoUpdateIfDue(
                        context = getApplication(),
                        activeRegion = region,
                        autoUpdateEnabled = true,
                        intervalDays = repository.getSettings().geoIpUpdateIntervalDays,
                    )
                }
            }
        }
    }

    fun setGeoIpAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(geoIpAutoUpdateEnabled = enabled) }
            if (enabled) {
                val cur = repository.getSettings()
                launch(Dispatchers.IO) {
                    com.example.data.remote.GeoIpDatabaseManager.autoUpdateIfDue(
                        context = getApplication(),
                        activeRegion = cur.bypassRegion,
                        autoUpdateEnabled = true,
                        intervalDays = cur.geoIpUpdateIntervalDays,
                    )
                }
            }
        }
    }

    fun setGeoIpUpdateIntervalDays(days: Int) {
        val safeDays = days.coerceIn(1, 90)
        viewModelScope.launch {
            repository.updateSettings { it.copy(geoIpUpdateIntervalDays = safeDays) }
        }
    }

    fun refreshGeoIpDatabaseNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val cur = repository.getSettings()
            val targetRegion = BypassRegion.sanitize(cur.bypassRegion, allowRootNone = false)
            val allResults = com.example.data.remote.GeoIpDatabaseManager.refreshAllRegionsNow(
                context = getApplication(),
                priorityRegion = targetRegion,
                isAutomatic = false,
            )
            val succeeded = allResults.values.count { it.isSuccess }
            val total = allResults.size
            val activeMeta = allResults[targetRegion]?.getOrNull()
            if (succeeded > 0) {
                val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 600L)
                val activeCount = activeMeta?.cidrCount
                    ?: com.example.domain.routing.SmartRfRouter.exactCidrCountForRegion(targetRegion)
                snackbarFlow.value = if (reconnected) {
                    "GeoIP обновлён для $succeeded/$total стран (${targetRegion.title}: $activeCount подсетей) • Применяется…"
                } else {
                    "GeoIP обновлён для $succeeded/$total стран (${targetRegion.title}: $activeCount подсетей)"
                }
            } else {
                val firstErr = allResults.values.firstOrNull { it.isFailure }?.exceptionOrNull()?.message
                snackbarFlow.value = "Не удалось обновить GeoIP: ${firstErr ?: "проверьте сеть"}"
            }
        }
    }

    fun addCustomDirectDomain(raw: String) {
        val domain = SmartRfRouter.normalizeDomainRule(raw)
        if (domain == null) {
            snackbarFlow.value = "Введите корректный домен (например, example.com)"
            return
        }
        if (SmartRfRouter.isTelegramDomain(domain)) {
            snackbarFlow.value = "Домены Telegram всегда идут через VPN для стабильной работы"
            return
        }
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    customDirectDomains = current.customDirectDomains + domain,
                    customVpnDomains = current.customVpnDomains - domain,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 800L)
            snackbarFlow.value = if (reconnected) {
                "Домен $domain добавлен (напрямую) • Применяется в туннеле…"
            } else {
                "Домен $domain добавлен в «Напрямую без VPN»"
            }
        }
    }

    fun removeCustomDirectDomain(domain: String) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(customDirectDomains = current.customDirectDomains - domain)
            }
            if (triggerLiveReconnectIfVpnActive(debounceMs = 800L)) {
                snackbarFlow.value = "Правило для $domain удалено • Применяется в туннеле…"
            }
        }
    }

    fun replaceCustomDirectDomains(rawDomains: Set<String>) {
        val cleaned = rawDomains.mapNotNull { SmartRfRouter.normalizeDomainRule(it) }
            .filterNot { SmartRfRouter.isTelegramDomain(it) }
            .toSet()
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    customDirectDomains = cleaned,
                    customVpnDomains = current.customVpnDomains - cleaned,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 800L)
            snackbarFlow.value = if (reconnected) {
                "Список доменов обновлён (${cleaned.size}) • Применяется в туннеле…"
            } else {
                "Список доменов сохранён (${cleaned.size})"
            }
        }
    }

    fun replaceCustomVpnDomains(rawDomains: Set<String>) {
        val cleaned = rawDomains.mapNotNull { SmartRfRouter.normalizeDomainRule(it) }.toSet()
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    customVpnDomains = cleaned,
                    customDirectDomains = current.customDirectDomains - cleaned,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 800L)
            snackbarFlow.value = if (reconnected) {
                "Список VPN-доменов обновлён (${cleaned.size}) • Применяется в туннеле…"
            } else {
                "Список VPN-доменов сохранён (${cleaned.size})"
            }
        }
    }

    fun resetOriginalExperimentalDefaults() {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    enableKillSwitch = false,
                    dnsMode = DnsMode.AUTO_VPN,
                    dnsPrimary = "1.1.1.1",
                    showTrafficInNotification = true,
                    showSpeedGraph = true,
                    blockAdsDns = false,
                    smartRfRouting = true,
                    reconnectOnNetworkChange = true,
                    reconnectOnFailure = true,
                    maxReconnectAttempts = 15,
                    reconnectDelaySec = 2,
                    autoFailoverServer = false,
                )
            }
            snackbarFlow.value = "Экспериментальные настройки сброшены по умолчанию"
        }
    }

    fun addCustomVpnDomain(raw: String) {
        val domain = SmartRfRouter.normalizeDomainRule(raw)
        if (domain == null) {
            snackbarFlow.value = "Введите корректный домен (например, example.com)"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val currentSettings = repository.getSettings()
            // Strictly bounded DNS probe so adding a domain NEVER stalls while VPN is active
            val resolvedIps = withTimeoutOrNull(1_800L) {
                SmartRfRouter.resolveDomainsToIpv4s(setOf(domain), maxDomains = 1)
            } ?: emptySet()
            val blockError = SmartRfRouter.checkDomainVpnOverrideError(
                rawDomain = domain,
                bypassRegion = currentSettings.bypassRegion,
                resolvedIpv4s = resolvedIps,
                allowRootOverride = false,
            )
            if (blockError != null) {
                snackbarFlow.value = blockError
                return@launch
            }
            repository.updateSettings { current ->
                current.copy(
                    customVpnDomains = current.customVpnDomains + domain,
                    customDirectDomains = current.customDirectDomains - domain,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive(debounceMs = 800L)
            snackbarFlow.value = if (reconnected) {
                "Домен $domain добавлен (через VPN) • Применяется в туннеле…"
            } else {
                "Домен $domain добавлен в «Принудительно через VPN»"
            }
        }
    }

    fun removeCustomVpnDomain(domain: String) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(customVpnDomains = current.customVpnDomains - domain)
            }
            if (triggerLiveReconnectIfVpnActive(debounceMs = 800L)) {
                snackbarFlow.value = "Правило для $domain удалено • Применяется в туннеле…"
            }
        }
    }

    fun loadInstalledAppsIfNeeded() {
        if (installedAppsFlow.value.isNotEmpty() || isLoadingAppsFlow.value) return
        viewModelScope.launch {
            isLoadingAppsFlow.value = true
            try {
                installedAppsFlow.value = repository.loadLaunchableApps()
            } finally {
                isLoadingAppsFlow.value = false
            }
        }
    }

    fun selectDnsMode(mode: DnsMode) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                val targetUrl = if (mode == DnsMode.SMART_DNS_DOH && current.customDnsUrl.isBlank()) {
                    current.savedDnsEntries.firstOrNull()?.urlOrHost ?: VpnSettings.DEFAULT_SMART_DNS_URL
                } else {
                    current.customDnsUrl
                }
                val nextOverrides = if (mode == DnsMode.AUTO_VPN) {
                    current.manualOverrides - ManualOverrideKey.DNS
                } else {
                    current.manualOverrides + ManualOverrideKey.DNS
                }
                current.withDnsMode(mode, smartDnsUrl = targetUrl).copy(
                    manualOverrides = nextOverrides,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "DNS: ${mode.shortTitle} - переподключение…"
            } else {
                "Режим DNS: ${mode.shortTitle}${if (mode != DnsMode.AUTO_VPN) " (зафиксирован вручную)" else ""}"
            }
        }
    }

    fun cycleDnsModeQuick() {
        val current = uiState.value.settings.dnsMode
        val next = when (current) {
            DnsMode.AUTO_VPN -> DnsMode.SMART_DNS_DOH
            DnsMode.SMART_DNS_DOH -> DnsMode.ADBLOCK_DNS
            DnsMode.ADBLOCK_DNS -> DnsMode.AUTO_VPN
            DnsMode.CUSTOM_IPV4 -> DnsMode.AUTO_VPN
        }
        selectDnsMode(next)
    }

    fun pingSmartDnsEntries(autoPickFastest: Boolean = false) {
        if (isPingingDnsFlow.value) return
        val entries = uiState.value.settings.savedDnsEntries
        if (entries.isEmpty()) return
        viewModelScope.launch {
            isPingingDnsFlow.value = true
            try {
                val results = repository.pingDnsEntries(entries)
                dnsPingResultsFlow.value = results
                val fastest = entries
                    .filter { it.category == DnsCategory.INTERNATIONAL_SMART || it.category == DnsCategory.RU_ZONE_SMART }
                    .ifEmpty { entries }
                    .mapNotNull { entry -> results[entry.id]?.let { rtt -> entry to rtt } }
                    .minByOrNull { it.second }
                if (autoPickFastest && fastest != null) {
                    selectDnsEntry(fastest.first)
                    snackbarFlow.value = "Выбран самый быстрый Smart DNS: ${fastest.first.title} (${fastest.second} мс)"
                } else if (fastest != null) {
                    snackbarFlow.value = "Проверка DNS завершена. Быстрее всех: ${fastest.first.title} (${fastest.second} мс)"
                } else {
                    snackbarFlow.value = "Не удалось измерить пинг Smart DNS - проверьте интернет"
                }
            } finally {
                isPingingDnsFlow.value = false
            }
        }
    }

    fun updateDnsServers(primary: String, secondary: String) {
        viewModelScope.launch {
            repository.updateSettings {
                it.withDnsMode(DnsMode.CUSTOM_IPV4).copy(
                    dnsPrimary = primary.trim().ifBlank { "1.1.1.1" },
                    dnsSecondary = secondary.trim().ifBlank { "8.8.8.8" },
                    manualOverrides = it.manualOverrides + ManualOverrideKey.DNS,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Ручной IPv4 DNS применён - переподключение…"
            } else {
                "Ручной IPv4 DNS сохранён и зафиксирован"
            }
        }
    }

    fun addCustomDnsEntry(title: String, urlOrHost: String) {
        val trimmedUrl = urlOrHost.trim()
        val parsed = DnsEndpointParser.parse(trimmedUrl)
        if (parsed.isFailure) {
            snackbarFlow.value = parsed.exceptionOrNull()?.message ?: "Некорректный адрес DNS"
            return
        }
        val endpoint = parsed.getOrThrow()
        val canonicalUrl = endpoint.dohUrl ?: endpoint.rawInput
        val displayTitle = title.trim().ifBlank { "DNS ${endpoint.host}" }
        val newEntry = SavedDnsEntry(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            title = displayTitle,
            urlOrHost = canonicalUrl,
            subtitle = when {
                endpoint.dohUrl != null -> "Пользовательский DoH / DoT внутри VPN"
                else -> "Пользовательский IPv4 DNS внутри VPN"
            },
            fallbackIpv4 = endpoint.ipv4Fallback,
            isBuiltIn = false,
            category = DnsCategory.CUSTOM,
        )
        viewModelScope.launch {
            repository.updateSettings { current ->
                val withoutDup = current.savedDnsEntries.filterNot {
                    it.urlOrHost.equals(canonicalUrl, ignoreCase = true)
                }
                current.withDnsMode(DnsMode.SMART_DNS_DOH, smartDnsUrl = canonicalUrl).copy(
                    savedDnsEntries = withoutDup + newEntry,
                    dnsPrimary = endpoint.ipv4Fallback ?: current.dnsPrimary,
                    manualOverrides = current.manualOverrides + ManualOverrideKey.DNS,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Smart DNS «$displayTitle» активирован - переподключение…"
            } else {
                "DNS «$displayTitle» добавлен и зафиксирован (работает только внутри VPN)"
            }
        }
    }

    fun selectDnsEntry(entry: SavedDnsEntry) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.withDnsMode(DnsMode.SMART_DNS_DOH, smartDnsUrl = entry.urlOrHost).copy(
                    dnsPrimary = entry.fallbackIpv4 ?: current.dnsPrimary,
                    manualOverrides = current.manualOverrides + ManualOverrideKey.DNS,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Smart DNS «${entry.title}» применён - переподключение…"
            } else {
                "Выбран и зафиксирован Smart DNS: ${entry.title}"
            }
        }
    }

    fun deleteDnsEntry(entryId: String) {
        viewModelScope.launch {
            var deletedTitle = ""
            var deletedWasActive = false
            repository.updateSettings { current ->
                val target = current.savedDnsEntries.firstOrNull { it.id == entryId }
                deletedTitle = target?.title.orEmpty()
                val remaining = current.savedDnsEntries.filterNot { it.id == entryId }
                val wasActive = target != null &&
                    current.dnsMode == DnsMode.SMART_DNS_DOH &&
                    current.customDnsUrl.equals(target.urlOrHost, ignoreCase = true)
                deletedWasActive = wasActive
                val nextMode = if (wasActive && remaining.isEmpty()) DnsMode.AUTO_VPN else current.dnsMode
                current.withDnsMode(
                    nextMode,
                    smartDnsUrl = if (wasActive) remaining.firstOrNull()?.urlOrHost.orEmpty() else current.customDnsUrl,
                ).copy(savedDnsEntries = remaining)
            }
            if (deletedWasActive) {
                triggerLiveReconnectIfVpnActive()
            }
            if (deletedTitle.isNotEmpty()) {
                snackbarFlow.value = if (deletedWasActive) {
                    "DNS «$deletedTitle» удалён • Применяется новый DNS…"
                } else {
                    "DNS «$deletedTitle» удалён из списка"
                }
            }
        }
    }

    fun restoreDefaultDnsEntries() {
        viewModelScope.launch {
            repository.updateSettings { current ->
                val existingUrls = current.savedDnsEntries.map { it.urlOrHost.lowercase() }.toSet()
                val missingDefaults = VpnSettings.DEFAULT_DNS_ENTRIES.filterNot {
                    it.urlOrHost.lowercase() in existingUrls
                }
                current.copy(savedDnsEntries = missingDefaults + current.savedDnsEntries)
            }
            snackbarFlow.value = "Полная база Smart DNS (17 серверов) восстановлена"
        }
    }

    fun setCustomDnsUrlEnabled(enabled: Boolean) {
        selectDnsMode(if (enabled) DnsMode.SMART_DNS_DOH else DnsMode.AUTO_VPN)
    }

    fun setBlockAdsDns(enabled: Boolean) {
        selectDnsMode(if (enabled) DnsMode.ADBLOCK_DNS else DnsMode.AUTO_VPN)
    }

    fun setAllowIpv6(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(allowIpv6 = enabled) }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "IPv6 ${if (enabled) "включён" else "отключён"} • Применяется в туннеле…"
            }
        }
    }

    fun setSmartRfRouting(enabled: Boolean) {
        viewModelScope.launch {
            if (!enabled) {
                snackbarFlow.value = "Умный обход РФ закреплён постоянно (включая Root) для защиты серверов FPTN"
                return@launch
            }
            repository.updateSettings {
                it.copy(
                    smartRfRouting = true,
                    unlockProtectedRuWithRoot = false,
                    bypassRegion = BypassRegion.sanitize(it.bypassRegion),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.ROUTING_REGION,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "Маршрутизация обновлена - переподключение…"
            }
        }
    }

    fun updateTunMtu(mtu: Int) {
        val clamped = mtu.coerceIn(1280, 1500)
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    tunMtu = clamped,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.TUN_MTU,
                )
            }
            if (triggerLiveReconnectIfVpnActive()) {
                snackbarFlow.value = "MTU $clamped применён - переподключение…"
            }
        }
    }

    fun updateAutoPingInterval(seconds: Int) {
        viewModelScope.launch { repository.updateSettings { it.copy(autoPingIntervalSec = seconds) } }
    }

    fun setShowTrafficNotification(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showTrafficInNotification = enabled) } }
    }

    fun setShowLiveActivityPill(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showLiveActivityPill = enabled) } }
    }

    fun setShowSpeedInLiveActivityPill(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showSpeedInLiveActivityPill = enabled) } }
    }

    fun setNotificationDisplayMode(mode: com.example.domain.model.NotificationDisplayMode) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    notificationDisplayMode = mode,
                    showTrafficInNotification = mode == com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED,
                )
            }
            snackbarFlow.value = when (mode) {
                com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED ->
                    "Уведомления: полные со скоростью и графиком"
                com.example.domain.model.NotificationDisplayMode.MINIMAL_STEALTH ->
                    "Уведомления: минимальный скрытый режим (применено)"
                com.example.domain.model.NotificationDisplayMode.SILENT_ERRORS_ONLY ->
                    "Уведомления: только тихие ошибки в шторке (применено)"
                com.example.domain.model.NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN ->
                    "Root-невидимка: все уведомления VPN скрыты для бесшовной работы"
            }
        }
    }

    fun setEnableGlassDesign(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(enableGlassDesign = enabled) }
        }
    }

    fun updateGlassBlurStrength(value: Float) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassBlurStrength = value.coerceIn(0f, 1f)) }
        }
    }

    fun updateGlassTintOpacity(value: Float) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassTintOpacity = value.coerceIn(0f, 1f)) }
        }
    }

    fun updateGlassBorderHighlight(value: Float) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassBorderHighlight = value.coerceIn(0f, 1f)) }
        }
    }

    fun setGlassRefractionShader(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassRefractionShader = enabled) }
        }
    }

    fun selectGlassMaterialStyle(style: com.example.domain.model.GlassMaterialStyle) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassMaterialStyle = style) }
        }
    }

    fun setGlassTiltSpecular(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glassTiltSpecular = enabled) }
        }
    }

    fun selectGlowBarMode(mode: com.example.domain.model.GlowBarMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glowBarMode = mode) }
        }
    }

    fun updateGlowBarIntensity(value: Float) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glowBarIntensity = value.coerceIn(0.20f, 1.30f)) }
        }
    }

    fun setGlowBarReactToVpn(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glowBarReactToVpn = enabled) }
        }
    }

    fun setGlowBarRootSystemHook(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(glowBarRootSystemHook = enabled) }
        }
    }

    fun markWelcomeShowcaseSeen() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hasSeenWelcomeShowcase = true) }
        }
    }

    fun replayWelcomeShowcase() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hasSeenWelcomeShowcase = false) }
        }
    }

    fun dismissHint(hintId: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(dismissedHintIds = it.dismissedHintIds + hintId) }
        }
    }

    fun setSkipAllHints(skip: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    skipAllHints = skip,
                    dismissedHintIds = if (skip) it.dismissedHintIds else emptySet(),
                )
            }
            snackbarFlow.value = if (skip) {
                "Все обучающие подсказки скрыты (можно вернуть в «Помощь и обучение»)"
            } else {
                "Обучающие подсказки снова включены"
            }
        }
    }

    fun recordEasterEggScore(score: Int) {
        if (score <= 0) return
        viewModelScope.launch {
            repository.updateSettings { current ->
                if (score > current.easterEggBestScore) {
                    current.copy(easterEggBestScore = score)
                } else {
                    current
                }
            }
        }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(autoStartOnBoot = enabled) }
            snackbarFlow.value = if (enabled) {
                "Автозапуск VPN после перезагрузки включён"
            } else {
                "Автозапуск VPN отключён"
            }
        }
    }

    fun setShowSpeedGraph(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(showSpeedGraph = enabled) } }
    }

    fun setEnableKillSwitch(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(enableKillSwitch = enabled) }
            snackbarFlow.value = if (enabled) {
                "Kill Switch включён - туннель защищён от утечек при обрывах"
            } else {
                "Kill Switch отключён"
            }
        }
    }

    fun setKeepAliveOnTaskRemoved(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(keepAliveOnTaskRemoved = enabled) }
        }
    }

    fun setEnableHaptics(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableHaptics = enabled) } }
    }

    fun setEnableWaterWaveEffect(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableWaterWaveEffect = enabled) } }
    }

    fun updateWaveSpeed(speed: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveSpeed = speed.coerceIn(0.35f, 1.8f)) } }
    }

    fun updateWaveStrength(strength: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveStrength = strength.coerceIn(0.25f, 1.8f)) } }
    }

    fun updateWaveSmoothness(smoothness: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveSmoothness = smoothness.coerceIn(0.25f, 1.6f)) } }
    }

    fun updateWaveElasticity(elasticity: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveElasticity = elasticity.coerceIn(0.15f, 1.5f)) } }
    }

    fun updateWaveTintStrength(tint: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveTintStrength = tint.coerceIn(0.05f, 1.0f)) } }
    }

    fun updateWaveDispersion(dispersion: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveDispersion = dispersion.coerceIn(0.0f, 1.8f)) } }
    }

    fun updateWaveRingWidth(ringWidth: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(waveRingWidth = ringWidth.coerceIn(0.55f, 1.65f)) } }
    }

    fun applyWavePreset(preset: WavePhysicsPreset) {
        viewModelScope.launch {
            val c = preset.config
            repository.updateSettings {
                it.copy(
                    waveSpeed = c.speed,
                    waveStrength = c.strength,
                    waveSmoothness = c.smoothness,
                    waveElasticity = c.elasticity,
                    waveTintStrength = c.tintStrength,
                    waveDispersion = c.dispersion,
                    waveRingWidth = c.ringWidth,
                )
            }
            snackbarFlow.value = "Пресет волны «${preset.title}» применён"
        }
    }

    fun resetWaveDefaults() {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    waveSpeed = 0.72f,
                    waveStrength = 0.85f,
                    waveSmoothness = 0.75f,
                    waveElasticity = 0.65f,
                    waveTintStrength = 0.30f,
                    waveDispersion = 0.85f,
                    waveRingWidth = 1.0f,
                )
            }
            snackbarFlow.value = "Параметры стеклянной волны сброшены по умолчанию"
        }
    }

    fun setEnableFlagBackdrop(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableFlagBackdrop = enabled) } }
    }

    fun setEnableFlagMatrixTransition(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableFlagMatrixTransition = enabled) } }
    }

    fun updateFlagMatrixDirection(direction: FlagMatrixDirection) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    flagMatrixDirection = direction,
                    flagMatrixAngleDegrees = direction.toClockDegrees(),
                    flagMatrixRandomAngle = direction == FlagMatrixDirection.RANDOM_EACH_TIME,
                )
            }
        }
    }

    fun updateFlagMatrixAngleDegrees(degrees: Float) {
        val norm = com.example.data.local.SettingsDataStore.normalizeAngle360(degrees)
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    flagMatrixAngleDegrees = norm,
                    flagMatrixRandomAngle = false,
                )
            }
        }
    }

    fun setFlagMatrixRandomAngle(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagMatrixRandomAngle = enabled) } }
    }

    fun setFlagAngleSnapToTicks(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagAngleSnapToTicks = enabled) } }
    }

    fun updateFlagMatrixSpeed(speed: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagMatrixSpeed = speed.coerceIn(0.15f, 2.20f)) } }
    }

    fun updateFlagMatrixZoom(zoom: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagMatrixZoom = zoom.coerceIn(0.40f, 1.45f)) } }
    }

    fun setFlagMatrixHighlightServers(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagMatrixHighlightServers = enabled) } }
    }

    fun updateFlagBackdropScale(scale: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagBackdropScale = scale.coerceIn(0.40f, 1.65f)) } }
    }

    fun updateFlagBackdropDim(dim: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagBackdropDim = dim.coerceIn(0.10f, 0.78f)) } }
    }

    fun setFlagShowCoatOfArms(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagShowCoatOfArms = enabled) } }
    }

    fun updateFlagPhysicsIntensity(intensity: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(flagPhysicsIntensity = intensity.coerceIn(0.0f, 1.6f)) } }
    }

    fun updateBackgroundGradientStyle(style: BackgroundGradientStyle) {
        viewModelScope.launch { repository.updateSettings { it.copy(backgroundGradientStyle = style) } }
    }

    fun setEnableSolarAtmosphere(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableSolarAtmosphere = enabled) } }
    }

    fun updateSolarAtmosphereIntensity(intensity: Float) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(solarAtmosphereIntensity = intensity.coerceIn(0.25f, 2.0f))
            }
        }
    }

    fun setWeatherEffectMode(mode: WeatherEffectMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(weatherEffectMode = mode) }
            if (mode == WeatherEffectMode.AUTO_LOCATION) {
                refreshLiveWeather(force = true)
            }
        }
    }

    fun setEnableWeatherHaptics(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(enableWeatherHaptics = enabled) } }
    }

    fun updateWeatherIntensity(intensity: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(weatherIntensity = intensity.coerceIn(0.25f, 1.5f)) } }
    }

    fun updateWeatherWindStrength(windStrength: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(weatherWindStrength = windStrength.coerceIn(0.0f, 1.5f)) } }
    }

    fun updateWeatherFogDepth(fogDepth: Float) {
        viewModelScope.launch { repository.updateSettings { it.copy(weatherFogDepth = fogDepth.coerceIn(0.25f, 1.5f)) } }
    }

    fun refreshLiveWeather(force: Boolean = true) {
        viewModelScope.launch {
            val res = weatherRepository.fetchLiveWeather(forceRefresh = force)
            res.onSuccess { live ->
                liveWeatherFlow.value = live
                if (force) {
                    val tempStr = live.temperatureC?.let { " • %.1f°C".format(it) }.orEmpty()
                    val srcStr = live.sourceName.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                    snackbarFlow.value = "Погода (${live.locationLabel}): ${live.condition.shortTitle}$tempStr$srcStr"
                }
            }.onFailure { err ->
                if (force) {
                    snackbarFlow.value = err.message ?: "Не удалось получить погоду"
                }
            }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    dynamicColor = enabled,
                    materialPalette = if (enabled) {
                        com.example.domain.model.MaterialPalettePreset.DYNAMIC
                    } else if (current.materialPalette == com.example.domain.model.MaterialPalettePreset.DYNAMIC) {
                        com.example.domain.model.MaterialPalettePreset.OCEAN
                    } else {
                        current.materialPalette
                    },
                )
            }
        }
    }

    fun selectMaterialPalette(palette: com.example.domain.model.MaterialPalettePreset) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    materialPalette = palette,
                    dynamicColor = palette == com.example.domain.model.MaterialPalettePreset.DYNAMIC,
                )
            }
        }
    }

    fun setOriginalFptnSettingsOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(originalFptnSettingsOnly = enabled) }
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.updateSettings { it.copy(themeMode = mode) } }
    }

    fun updateAppLanguage(language: com.example.domain.model.AppLanguage) {
        viewModelScope.launch { repository.updateSettings { it.copy(appLanguage = language) } }
    }

    fun setReconnectOnFailure(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    reconnectOnFailure = enabled,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun setReconnectOnNetworkChange(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    reconnectOnNetworkChange = enabled,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun setCaptivePortalBypassPromptEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(captivePortalBypassPromptEnabled = enabled) }
        }
    }

    fun setAutoRotateSniOnFail(enabled: Boolean) {
        viewModelScope.launch { repository.updateSettings { it.copy(autoRotateSniOnFail = enabled) } }
    }

    fun setAutoFailoverServer(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(autoFailoverServer = enabled) }
            snackbarFlow.value = if (enabled) {
                "Автопереключение сервера при критическом сбое включено"
            } else {
                "Выбранный сервер закреплён — автосмена отключена"
            }
        }
    }

    fun updateMaxReconnectAttempts(attempts: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    maxReconnectAttempts = attempts.coerceIn(3, 50),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun updateReconnectDelaySec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    reconnectDelaySec = seconds.coerceIn(1, 10),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun updateHandshakeTimeoutSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    handshakeTimeoutSec = seconds.coerceIn(4, 25),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun updateWsOpenTimeoutSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    wsOpenTimeoutSec = seconds.coerceIn(5, 35),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun updateKeepaliveIntervalSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    keepaliveIntervalSec = seconds.coerceIn(0, 60),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun updateNetworkSwitchDebounceSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    networkSwitchDebounceSec = seconds.coerceIn(1, 10),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.RECONNECT,
                )
            }
        }
    }

    fun setStallWatchdogEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    enableStallWatchdog = enabled,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.WATCHDOG,
                )
            }
        }
    }

    fun updateWatchdogSensitivity(sensitivity: WatchdogSensitivity) {
        viewModelScope.launch {
            val (defaultProbe, defaultStall, defaultCooldown) = when (sensitivity) {
                WatchdogSensitivity.GENTLE -> Triple(10, 24, 35)
                WatchdogSensitivity.BALANCED -> Triple(7, 16, 30)
                WatchdogSensitivity.AGGRESSIVE -> Triple(4, 10, 20)
            }
            repository.updateSettings {
                it.copy(
                    watchdogSensitivity = sensitivity,
                    watchdogProbeSec = defaultProbe,
                    watchdogStallSec = defaultStall,
                    watchdogCooldownSec = defaultCooldown,
                    manualOverrides = it.manualOverrides + ManualOverrideKey.WATCHDOG,
                )
            }
        }
    }

    fun updateWatchdogProbeSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                val probe = seconds.coerceIn(2, 25)
                val stall = current.watchdogStallSec.coerceAtLeast(probe + 2)
                current.copy(
                    watchdogProbeSec = probe,
                    watchdogStallSec = stall,
                    manualOverrides = current.manualOverrides + ManualOverrideKey.WATCHDOG,
                )
            }
        }
    }

    fun updateWatchdogStallSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                val stall = seconds.coerceIn(4, 55)
                val probe = current.watchdogProbeSec.coerceAtMost((stall - 2).coerceAtLeast(2))
                current.copy(
                    watchdogProbeSec = probe,
                    watchdogStallSec = stall,
                    manualOverrides = current.manualOverrides + ManualOverrideKey.WATCHDOG,
                )
            }
        }
    }

    fun updateWatchdogCooldownSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    watchdogCooldownSec = seconds.coerceIn(10, 90),
                    manualOverrides = it.manualOverrides + ManualOverrideKey.WATCHDOG,
                )
            }
        }
    }

    /**
     * Restores a single manually forced setting back to Automatic / active-preset behavior.
     */
    fun resetManualOverride(key: ManualOverrideKey) {
        viewModelScope.launch {
            repository.updateSettings { cur ->
                val nextOverrides = cur.manualOverrides - key
                val activePreset = cur.networkPresets.firstOrNull { it.id == cur.activePresetId }
                when (key) {
                    ManualOverrideKey.SERVER -> cur.copy(
                        autoSelectBestServer = true,
                        selectedServerId = null,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.PRESET -> cur.copy(
                        activePresetId = null,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.DNS -> cur.withDnsMode(DnsMode.AUTO_VPN).copy(
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.BYPASS_METHOD -> cur.copy(
                        bypassMethod = activePreset?.bypassMethod ?: BypassMethod.SNI_REALITY,
                        sniSpoofingMode = activePreset?.sniSpoofingMode ?: SniSpoofingMode.SNI,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.CUSTOM_SNI -> cur.copy(
                        customSni = activePreset?.customSni ?: VpnSettings.DEFAULT_SNI_DOMAIN,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.SLIDING_TUNNEL -> cur.copy(
                        slidingTunnelMode = activePreset?.slidingTunnelMode ?: SlidingTunnelMode.ROLLING_TUNNEL,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.TUN_MTU -> cur.copy(
                        tunMtu = activePreset?.tunMtu ?: 1400,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.WATCHDOG -> cur.copy(
                        enableStallWatchdog = activePreset?.enableStallWatchdog ?: false,
                        watchdogSensitivity = activePreset?.watchdogSensitivity ?: WatchdogSensitivity.GENTLE,
                        watchdogProbeSec = activePreset?.watchdogProbeSec ?: 12,
                        watchdogStallSec = activePreset?.watchdogStallSec ?: 28,
                        watchdogCooldownSec = activePreset?.watchdogCooldownSec ?: 45,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.RECONNECT -> cur.copy(
                        reconnectOnFailure = activePreset?.reconnectOnFailure ?: true,
                        reconnectOnNetworkChange = activePreset?.reconnectOnNetworkChange ?: true,
                        maxReconnectAttempts = activePreset?.maxReconnectAttempts ?: 15,
                        reconnectDelaySec = activePreset?.reconnectDelaySec ?: 2,
                        handshakeTimeoutSec = activePreset?.handshakeTimeoutSec ?: 8,
                        wsOpenTimeoutSec = activePreset?.wsOpenTimeoutSec ?: 15,
                        keepaliveIntervalSec = activePreset?.keepaliveIntervalSecOverride ?: 0,
                        networkSwitchDebounceSec = activePreset?.networkSwitchDebounceSecOverride ?: 3,
                        manualOverrides = nextOverrides,
                    )
                    ManualOverrideKey.ROUTING_REGION -> cur.copy(
                        bypassRegion = activePreset?.bypassRegionOverride ?: BypassRegion.RUSSIA,
                        smartRfRouting = activePreset?.smartRfRoutingOverride ?: true,
                        manualOverrides = nextOverrides,
                    )
                }
            }
            val needsReconnect = key in setOf(
                ManualOverrideKey.SERVER,
                ManualOverrideKey.PRESET,
                ManualOverrideKey.DNS,
                ManualOverrideKey.BYPASS_METHOD,
                ManualOverrideKey.CUSTOM_SNI,
                ManualOverrideKey.SLIDING_TUNNEL,
                ManualOverrideKey.TUN_MTU,
                ManualOverrideKey.ROUTING_REGION,
            )
            val reconnected = if (needsReconnect) {
                triggerLiveReconnectIfVpnActive(isServerSwitch = key == ManualOverrideKey.SERVER)
            } else {
                false
            }
            snackbarFlow.value = if (reconnected) {
                "«${key.title}» возвращено на автомат - переподключение…"
            } else {
                "«${key.title}» возвращено на автомат"
            }
        }
    }

    /**
     * Resets ALL manually forced overrides back to automatic mode in a single tap.
     */
    fun resetAllManualOverrides() {
        viewModelScope.launch {
            repository.updateSettings { cur ->
                cur.withDnsMode(DnsMode.AUTO_VPN).copy(
                    autoSelectBestServer = true,
                    selectedServerId = null,
                    activePresetId = null,
                    bypassMethod = BypassMethod.SNI_REALITY,
                    sniSpoofingMode = SniSpoofingMode.SNI,
                    customSni = VpnSettings.DEFAULT_SNI_DOMAIN,
                    slidingTunnelMode = SlidingTunnelMode.ROLLING_TUNNEL,
                    tunMtu = 1400,
                    enableStallWatchdog = false,
                    watchdogSensitivity = WatchdogSensitivity.GENTLE,
                    watchdogProbeSec = 12,
                    watchdogStallSec = 28,
                    watchdogCooldownSec = 45,
                    reconnectOnFailure = true,
                    reconnectOnNetworkChange = true,
                    maxReconnectAttempts = 15,
                    reconnectDelaySec = 2,
                    handshakeTimeoutSec = 8,
                    wsOpenTimeoutSec = 15,
                    keepaliveIntervalSec = 0,
                    networkSwitchDebounceSec = 3,
                    bypassRegion = BypassRegion.RUSSIA,
                    smartRfRouting = true,
                    manualOverrides = emptySet(),
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Все принудительные настройки возвращены на автомат - переподключение…"
            } else {
                "Все принудительные настройки возвращены на автомат"
            }
        }
    }

    fun addHomeQuickTile(tileId: com.example.domain.model.HomeQuickTileId) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                if (tileId in current.homeQuickTiles) current
                else current.copy(homeQuickTiles = current.homeQuickTiles + tileId)
            }
        }
    }

    fun removeHomeQuickTile(tileId: com.example.domain.model.HomeQuickTileId) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(homeQuickTiles = current.homeQuickTiles.filterNot { it == tileId })
            }
        }
    }

    fun moveHomeQuickTile(tileId: com.example.domain.model.HomeQuickTileId, delta: Int) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                val list = current.homeQuickTiles.toMutableList()
                if (list.size <= 1) return@updateSettings current
                val idx = list.indexOf(tileId)
                if (idx < 0) return@updateSettings current
                val target = (idx + delta).coerceIn(0, list.lastIndex)
                if (target != idx) {
                    val item = list.removeAt(idx)
                    list.add(target, item)
                }
                current.copy(homeQuickTiles = list)
            }
        }
    }

    fun reorderHomeQuickTiles(newVisibleOrder: List<com.example.domain.model.HomeQuickTileId>) {
        val cleanedVisible = newVisibleOrder.distinct()
        viewModelScope.launch {
            repository.updateSettings { current ->
                // Preserve any hidden tiles (e.g. root-only tiles when root is temporarily unavailable)
                val visibleSet = cleanedVisible.toSet()
                val hiddenPreserved = current.homeQuickTiles.filter { it !in visibleSet && it.requiresRoot }
                val merged = (cleanedVisible + hiddenPreserved).distinct()
                if (merged == current.homeQuickTiles) current
                else current.copy(homeQuickTiles = merged)
            }
        }
    }

    fun resetHomeQuickTiles() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(homeQuickTiles = VpnSettings.DEFAULT_HOME_QUICK_TILES) }
            snackbarFlow.value = "Быстрые модули сброшены на стандартный набор"
        }
    }

    fun clearLogs() {
        AppLogStore.clear()
        snackbarFlow.value = "Журнал очищен"
    }

    fun exportLogsText(): String {
        val state = uiState.value
        val s = state.settings
        val srv = state.activeServer
        val traffic = VpnStateHolder.trafficStats.value
        val hotspot = com.example.vpn.hotspot.VpnHotspotManager.state.value
        val liveNetSummary = runCatching {
            val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
            val activeNet = cm?.activeNetwork
            val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
            val lp = activeNet?.let { cm.getLinkProperties(it) }
            val transports = buildList {
                if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true) add("WIFI")
                if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("CELL")
                if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
                if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("ETH")
            }.joinToString("+").ifBlank { "NONE" }
            val validated = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val dnsList = lp?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(",").orEmpty().ifBlank { "none" }
            val ifaceName = lp?.interfaceName ?: "none"
            val linkMtu = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) lp?.mtu ?: 0 else 0
            "iface=$ifaceName | transports=$transports | validated=$validated | linkMtu=$linkMtu | sysDns=[$dnsList]"
        }.getOrElse { "unavailable(${it.javaClass.simpleName})" }
        val connectedMeta = state.connectionState as? VpnConnectionState.Connected
        val header = buildString {
            appendLine("=== FPTN CLIENT TECHNICAL DIAGNOSTICS ===")
            appendLine("App: v${com.example.BuildConfig.VERSION_NAME} (build ${com.example.BuildConfig.VERSION_CODE}) | buildType=${com.example.BuildConfig.BUILD_TYPE}")
            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (${android.os.Build.DEVICE})")
            appendLine("Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}) | 64bit=${android.os.Process.is64Bit()} | ABIs=${android.os.Build.SUPPORTED_ABIS.joinToString(",")}")
            appendLine("Process: pid=${android.os.Process.myPid()} | uid=${android.os.Process.myUid()}")
            appendLine("VPN State: ${state.connectionState::class.simpleName} | assignedIp=${connectedMeta?.assignedIp ?: "-"} | activeDns=${connectedMeta?.dnsServer ?: "-"} | doh=${connectedMeta?.activeDohUrl ?: "-"}")
            appendLine("Traffic: rxTotal=${traffic.totalDownloadBytes}B | txTotal=${traffic.totalUploadBytes}B | rxRate=${traffic.downloadBytesPerSec}B/s | txRate=${traffic.uploadBytesPerSec}B/s")
            appendLine("LiveLink: $liveNetSummary")
            if (srv != null) {
                appendLine("Server: ${srv.cleanName} (${srv.host}:${srv.port}) | md5=${srv.md5Fingerprint.take(8)}... | ping=${srv.pingMs ?: -1}ms")
            } else {
                appendLine("Server: none")
            }
            appendLine("Bypass: method=${s.bypassMethod.name} | spoof=${s.sniSpoofingMode.name} | nativeStrategy=${s.effectiveCensorshipStrategyName()} | sni=${s.customSni} | tunnel=${s.slidingTunnelMode.nativeStrategyName}")
            appendLine("Network: mtu=${s.tunMtu} | ipv6=${s.allowIpv6} | dnsMode=${s.dnsMode.name} | doh=${s.customDnsUrl} | region=${s.bypassRegion.name} | killSwitch=${s.enableKillSwitch}")
            appendLine("Stability: reconnectOnFail=${s.reconnectOnFailure} | reconnectOnNetChange=${s.reconnectOnNetworkChange} | autoRotateSni=${s.autoRotateSniOnFail} | autoFailoverServer=${s.autoFailoverServer} | maxAttempts=${s.maxReconnectAttempts} | ka=${s.keepaliveIntervalSec}s | watchdog=${s.enableStallWatchdog}(${s.watchdogSensitivity.name},${s.watchdogProbeSec}s/${s.watchdogStallSec}s/${s.watchdogCooldownSec}s)")
            appendLine("Root: available=${state.isRootAvailable} | useRootMode=${s.useRootMode} | rulesActive=${state.areRootRulesActive} | tun=${s.rootTunInterfaceName} | chaining=${s.allowSecondaryVpnChaining} | dnsNat=${s.rootDnsRedirectEnabled} | ttl=${s.rootGlobalTtlEnabled}(${s.rootGlobalTtlValue}) | boost=${s.rootAdaptiveBoostEnabled} | detail=${state.rootProbeDetail}")
            appendLine("Hotspot: sharing=${hotspot.isSharingActive} | up=${hotspot.upstreamInterface.ifBlank { "-" }}(tbl=${hotspot.upstreamTable.ifBlank { "-" }}) | shared=[${hotspot.activeSharedInterfaces.joinToString(",")}] | detected=[${hotspot.detectedInterfaces.joinToString(",") { it.name }}] | clients=${hotspot.activeClientCount} | ttl=${s.hotspotBypassCarrierTtl}(${s.hotspotTtlValue}) | ks=${s.hotspotKillSwitch}")
            appendLine("Routing: multiServerRules=${s.serverRoutingRules.size} (enabled=${s.serverRoutingRules.count { it.enabled }}) | globalExcl=${s.serverRoutingGlobalExcludedDomains.size} | theme=${s.themeMode.name}")
            appendLine("Profiles: total=${state.profiles.size} | enabledServers=${state.enabledServers.size} | logEntries=${AppLogStore.logs.value.size}")
        }
        return AppLogStore.exportAsText(diagnosticHeader = header)
    }

    fun updateBackupExportPassphrase(passphrase: String) {
        backupExportPassphraseFlow.value = passphrase
    }

    fun setPendingEncryptedImportText(rawText: String?) {
        pendingEncryptedImportTextFlow.value = rawText
    }

    fun storePendingBackupFilePayload(payload: String?) {
        pendingBackupFilePayloadRef.set(payload)
    }

    fun consumePendingBackupFilePayload(): String? =
        pendingBackupFilePayloadRef.getAndSet(null)

    fun exportBackup(passphrase: String? = null, onReady: (String) -> Unit) {
        val effectivePassphrase = passphrase ?: backupExportPassphraseFlow.value
        viewModelScope.launch {
            val json = repository.exportBackupJson(passphrase = effectivePassphrase.trim().ifBlank { null })
            onReady(json)
        }
    }

    fun exportOfficialCompatibleBackup(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val json = repository.exportOfficialCompatibleBackupJson()
            onReady(json)
        }
    }

    fun exportRawTokensText(onReady: (String) -> Unit) {
        viewModelScope.launch {
            val text = uiState.value.profiles
                .filter { it.rawToken.isNotBlank() }
                .joinToString("\n\n") { "# ${it.name}\n${it.rawToken.trim()}" }
            onReady(text)
        }
    }

    fun importBackup(
        jsonText: String,
        passphrase: String? = null,
        onRequiresPassphrase: (() -> Unit)? = null,
    ) {
        viewModelScope.launch {
            if (passphrase.isNullOrBlank() && com.example.data.repository.BackupCodec.isEncryptedBackup(jsonText)) {
                pendingEncryptedImportTextFlow.value = jsonText
                onRequiresPassphrase?.invoke()
                return@launch
            }
            val res = repository.importBackupJson(jsonText, passphrase = passphrase)
            res.onSuccess { (count, format) ->
                pendingEncryptedImportTextFlow.value = null
                snackbarFlow.value = "${format.title}: импортировано профилей - $count"
            }.onFailure { err ->
                if (err is com.example.data.repository.EncryptedBackupRequiresPassphraseException) {
                    pendingEncryptedImportTextFlow.value = jsonText
                    onRequiresPassphrase?.invoke()
                } else {
                    snackbarFlow.value = "Ошибка импорта бэкапа: ${err.message}"
                }
            }
        }
    }

    fun saveServerRoutingRule(rule: ServerRoutingRule) {
        val cleanedDomains = rule.domains.mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }.toSet()
        val cleanedExclusions = rule.excludedDomains.mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }.toSet()
        val cleanedDnsValue = rule.customDnsValue.trim()
        val cleanedAppPackages = rule.appPackages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val cleanedExcludedApps = rule.excludedAppPackages.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (rule.targetServerId < ServerRoutingRule.TARGET_MAIN_SERVER) {
            snackbarFlow.value = "Выберите целевой сервер"
            return
        }
        if (cleanedDomains.isEmpty() && cleanedAppPackages.isEmpty()) {
            snackbarFlow.value = "Укажите хотя бы один домен или приложение"
            return
        }
        val protectedApp = cleanedAppPackages.firstOrNull { pkg ->
            ProtectedRuApps.isProtected(getApplication(), pkg)
        }
        if (protectedApp != null) {
            val category = ProtectedRuApps.categorizePackage(protectedApp).titleRu
            snackbarFlow.value = "Защита РФ ($category): приложение $protectedApp всегда работает напрямую и не может быть направлено в VPN"
            return
        }
        val activeRegion = uiState.value.settings.bypassRegion
        val blockedDomainError = cleanedDomains.firstNotNullOfOrNull { dom ->
            SmartRfRouter.checkDomainVpnOverrideError(
                rawDomain = dom,
                bypassRegion = activeRegion,
                allowRootOverride = false,
            )
        }
        if (blockedDomainError != null) {
            snackbarFlow.value = blockedDomainError
            return
        }
        val normalized = rule.copy(
            id = rule.id.ifBlank { "srule_${UUID.randomUUID().toString().take(8)}" },
            name = rule.name.trim(),
            domains = cleanedDomains,
            excludedDomains = cleanedExclusions,
            appPackages = cleanedAppPackages,
            excludedAppPackages = cleanedExcludedApps,
            customDnsValue = cleanedDnsValue,
            customDnsFallbackIpv4 = rule.customDnsFallbackIpv4.trim(),
        )
        viewModelScope.launch {
            repository.updateSettings { current ->
                val idx = current.serverRoutingRules.indexOfFirst { it.id == normalized.id }
                val updated = if (idx >= 0) {
                    current.serverRoutingRules.toMutableList().apply { set(idx, normalized) }
                } else {
                    current.serverRoutingRules + normalized
                }
                current.copy(serverRoutingRules = updated)
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            val label = normalized.name.ifBlank {
                cleanedDomains.firstOrNull() ?: "${normalized.appPackages.size} прил."
            }
            snackbarFlow.value = if (reconnected) {
                "Правило «$label» сохранено - применяется в туннеле…"
            } else {
                "Правило «$label» сохранено"
            }
        }
    }

    fun toggleServerRoutingRuleEnabled(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    serverRoutingRules = current.serverRoutingRules.map { rule ->
                        if (rule.id == ruleId) rule.copy(enabled = enabled) else rule
                    },
                )
            }
            triggerLiveReconnectIfVpnActive()
        }
    }

    fun deleteServerRoutingRule(ruleId: String) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    serverRoutingRules = current.serverRoutingRules.filterNot { it.id == ruleId },
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Правило маршрутизации удалено - туннель обновляется…"
            } else {
                "Правило маршрутизации удалено"
            }
        }
    }

    fun addServerRoutingGlobalExclusion(rawDomain: String) {
        val cleaned = DomainEcosystemRegistry.normalizeDomain(rawDomain)
        if (cleaned == null) {
            snackbarFlow.value = "Введите корректный домен (например, drive.google.com)"
            return
        }
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    serverRoutingGlobalExcludedDomains = current.serverRoutingGlobalExcludedDomains + cleaned,
                )
            }
            val reconnected = triggerLiveReconnectIfVpnActive()
            snackbarFlow.value = if (reconnected) {
                "Исключение $cleaned добавлено - туннель обновляется…"
            } else {
                "Исключение $cleaned всегда пойдёт через основной сервер"
            }
        }
    }

    fun removeServerRoutingGlobalExclusion(domain: String) {
        viewModelScope.launch {
            repository.updateSettings { current ->
                current.copy(
                    serverRoutingGlobalExcludedDomains = current.serverRoutingGlobalExcludedDomains - domain,
                )
            }
            triggerLiveReconnectIfVpnActive()
        }
    }

    fun refreshHotspotStatus() {
        viewModelScope.launch {
            val settings = repository.getSettings()
            VpnHotspotManager.refreshStatus(manualInterfaces = settings.hotspotManualInterfaces)
        }
    }

    fun toggleDirectRootHotspotWithVpn() {
        viewModelScope.launch {
            val settings = repository.getSettings()
            val res = VpnHotspotManager.toggleDirectRootHotspotAndVpnSharing(
                bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                ttlValue = settings.hotspotTtlValue,
                killSwitchEnabled = settings.hotspotKillSwitch,
                useSystemConfig = settings.hotspotUseSystemConfig,
                customSsid = settings.hotspotCustomSsid,
                customPassword = settings.hotspotCustomPassword,
                band = settings.hotspotBand,
                security = settings.hotspotSecurity,
                manualInterfaces = settings.hotspotManualInterfaces,
            )
            res.onSuccess { active ->
                snackbarFlow.value = if (active) {
                    "Точка доступа и раздача VPN запущены напрямую (Root)"
                } else {
                    "Точка доступа и раздача VPN остановлены"
                }
            }.onFailure { err ->
                snackbarFlow.value = err.message ?: "Не удалось переключить раздачу с VPN"
            }
        }
    }

    fun toggleVpnHotspotSharing() {
        viewModelScope.launch {
            val current = VpnHotspotManager.state.value
            if (current.isSharingActive) {
                VpnHotspotManager.stopVpnSharing()
                snackbarFlow.value = "Раздача VPN (Hotspot) остановлена"
            } else {
                val settings = repository.getSettings()
                val res = VpnHotspotManager.startVpnSharing(
                    bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                    ttlValue = settings.hotspotTtlValue,
                    killSwitchEnabled = settings.hotspotKillSwitch,
                )
                res.onSuccess {
                    snackbarFlow.value = VpnHotspotManager.state.value.lastStatusMessage.ifBlank {
                        "Раздача VPN (Hotspot) активирована"
                    }
                }.onFailure { err ->
                    snackbarFlow.value = err.message ?: "Не удалось запустить раздачу VPN"
                }
            }
        }
    }

    fun setHotspotUseSystemConfig(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hotspotUseSystemConfig = enabled) }
            snackbarFlow.value = if (enabled) {
                "Точка доступа будет использовать системные имя и пароль Android"
            } else {
                "Включён ручной профиль точки доступа (свои имя, пароль и диапазон)"
            }
        }
    }

    fun updateHotspotCustomConfig(
        ssid: String,
        password: String,
        band: HotspotBand,
        security: HotspotSecurity,
    ) {
        val cleanSsid = ssid.trim().take(32)
        val cleanPass = password.trim().take(63)
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    hotspotCustomSsid = cleanSsid,
                    hotspotCustomPassword = cleanPass,
                    hotspotBand = band,
                    hotspotSecurity = security,
                )
            }
            snackbarFlow.value = "Настройки точки доступа сохранены"
        }
    }

    fun addHotspotManualInterface(rawName: String) {
        val clean = rawName.trim()
        if (clean.isEmpty() || !clean.matches(Regex("^[a-zA-Z0-9._-]{1,15}$"))) {
            snackbarFlow.value = "Некорректное имя интерфейса (допустимы a-z, 0-9, _, -, . до 15 символов)"
            return
        }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(hotspotManualInterfaces = it.hotspotManualInterfaces + clean)
            }
            VpnHotspotManager.refreshStatus(manualInterfaces = uiState.value.settings.hotspotManualInterfaces + clean)
            snackbarFlow.value = "Интерфейс $clean добавлен в список раздачи"
        }
    }

    fun removeHotspotManualInterface(interfaceName: String) {
        viewModelScope.launch {
            val next = uiState.value.settings.hotspotManualInterfaces - interfaceName
            repository.updateSettings {
                it.copy(hotspotManualInterfaces = next)
            }
            VpnHotspotManager.refreshStatus(manualInterfaces = next)
        }
    }

    fun toggleHotspotInterface(interfaceName: String) {
        viewModelScope.launch {
            val settings = repository.getSettings()
            val res = VpnHotspotManager.toggleInterfaceSharing(
                interfaceName = interfaceName,
                bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                ttlValue = settings.hotspotTtlValue,
                killSwitchEnabled = settings.hotspotKillSwitch,
            )
            res.onSuccess {
                snackbarFlow.value = VpnHotspotManager.state.value.lastStatusMessage.ifBlank {
                    "Интерфейс $interfaceName обновлён"
                }
            }.onFailure { err ->
                snackbarFlow.value = err.message ?: "Не удалось переключить интерфейс $interfaceName"
            }
        }
    }

    fun setHotspotBypassCarrierTtl(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hotspotBypassCarrierTtl = enabled) }
            val settings = repository.getSettings()
            val current = VpnHotspotManager.state.value
            if (current.isSharingActive) {
                VpnHotspotManager.startVpnSharing(
                    targetInterfaceNames = current.activeSharedInterfaces,
                    bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                    ttlValue = settings.hotspotTtlValue,
                    killSwitchEnabled = settings.hotspotKillSwitch,
                )
            }
            snackbarFlow.value = if (enabled) {
                "Обход ограничения раздачи оператора (TTL ${settings.hotspotTtlValue}) включён"
            } else {
                "Подмена TTL раздачи выключена"
            }
        }
    }

    fun setHotspotTtlValue(ttl: Int) {
        val safeTtl = ttl.coerceIn(1, 255)
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    hotspotTtlValue = safeTtl,
                    hotspotBypassCarrierTtl = true,
                )
            }
            val settings = repository.getSettings()
            val current = VpnHotspotManager.state.value
            if (current.isSharingActive) {
                VpnHotspotManager.startVpnSharing(
                    targetInterfaceNames = current.activeSharedInterfaces,
                    bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                    ttlValue = settings.hotspotTtlValue,
                    killSwitchEnabled = settings.hotspotKillSwitch,
                )
            }
            snackbarFlow.value = "TTL раздачи установлен: $safeTtl"
        }
    }

    fun setHotspotKillSwitch(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hotspotKillSwitch = enabled) }
            val settings = repository.getSettings()
            val current = VpnHotspotManager.state.value
            if (current.isSharingActive) {
                VpnHotspotManager.startVpnSharing(
                    targetInterfaceNames = current.activeSharedInterfaces,
                    bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                    ttlValue = settings.hotspotTtlValue,
                    killSwitchEnabled = settings.hotspotKillSwitch,
                )
            }
        }
    }

    fun setHotspotAutoShareWithVpn(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(hotspotAutoShareWithVpn = enabled) }
        }
    }

    fun startWifiDirectRepeater() {
        viewModelScope.launch {
            val settings = repository.getSettings()
            VpnHotspotManager.startWifiDirectRepeater(
                context = getApplication(),
                autoBridgeWithRootVpn = RootShellManager.isRootAvailable.value,
                bypassCarrierTtl = settings.hotspotBypassCarrierTtl,
                ttlValue = settings.hotspotTtlValue,
                killSwitchEnabled = settings.hotspotKillSwitch,
            )
        }
    }

    fun stopWifiDirectRepeater() {
        viewModelScope.launch {
            VpnHotspotManager.stopWifiDirectRepeater()
            snackbarFlow.value = "Wi-Fi Повторитель остановлен"
        }
    }

    fun toggleWifiDirectRepeater() {
        if (VpnHotspotManager.state.value.repeaterState.isActive) {
            stopWifiDirectRepeater()
        } else {
            startWifiDirectRepeater()
        }
    }

    fun safeShutdownBeforeExit(onCleanupComplete: (() -> Unit)? = null) {
        val shouldCleanupRoot = RootShellManager.areRulesActive.value ||
            uiState.value.isRootAvailable ||
            VpnHotspotManager.state.value.isSharingActive
        VpnHotspotManager.stopWifiDirectRepeater()
        FptnVpnService.stopDisconnect(getApplication())
        if (shouldCleanupRoot) {
            val worker = Thread({
                runCatching { VpnHotspotManager.stopVpnSharingSynchronously() }
                runCatching { RootShellManager.cleanupRulesSynchronously() }
            }, "FptnExitRootCleanup").apply {
                isDaemon = false
                start()
            }
            if (onCleanupComplete != null) {
                viewModelScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { worker.join(1_200L) }
                    }
                    onCleanupComplete()
                }
            } else {
                runCatching { worker.join(1_200L) }
            }
        } else {
            onCleanupComplete?.invoke()
        }
    }

    fun showMessage(msg: String) {
        snackbarFlow.value = msg
    }

    fun consumeSnackbar() {
        snackbarFlow.value = null
    }

    private data class CoreBundle(
        val profiles: List<TokenProfile>,
        val settings: VpnSettings,
        val connectionState: VpnConnectionState,
        val disconnectedAtMillis: Long,
        val criticalFailoverSuggestion: CriticalFailoverSuggestion?,
    )

    private data class MetaBundle(
        val rootAvailable: Boolean,
        val rootRulesActive: Boolean,
        val rootProbeDetail: String,
        val isPinging: Boolean,
        val logs: List<LogEntry>,
        val rootBoostTier: AdaptiveBoostTier,
    )

    private data class ScanProjectBundle(
        val sniCatalog: List<String>,
        val sniScanProgress: SniScanProgress,
        val sniScanResults: List<SniScanResult>,
        val projectMeta: FptnProjectMeta,
        val isLoadingProjectMeta: Boolean,
    )

    private data class AuxBundle(
        val installedApps: List<InstalledAppInfo>,
        val isLoadingApps: Boolean,
        val isSavingToken: Boolean,
        val snackbarMessage: String?,
        val tokenErrorMessage: String?,
    )

    private data class DnsWeatherBundle(
        val isPingingDns: Boolean,
        val dnsPingResults: Map<String, Int?>,
        val permissionHealth: PermissionHealthState,
        val liveWeather: LiveWeatherState,
        val isRootActionBusy: Boolean,
    )

    companion object {
        const val DISCONNECT_RECONNECT_COOLDOWN_MS: Long = 950L

        /**
         * Guards against accidental double-taps on Disconnect immediately launching a fresh VPN
         * connection right as teardown finishes.
         */
        fun isConnectBlockedByDisconnectCooldown(
            state: VpnConnectionState,
            nowElapsedMs: Long,
            lastDisconnectRequestElapsedMs: Long,
            lastDisconnectedAtElapsedMs: Long,
            cooldownMs: Long = DISCONNECT_RECONNECT_COOLDOWN_MS,
        ): Boolean {
            if (state is VpnConnectionState.Disconnecting) return true
            if (lastDisconnectRequestElapsedMs > 0L && (nowElapsedMs - lastDisconnectRequestElapsedMs) in 0L until cooldownMs) {
                return true
            }
            if (lastDisconnectedAtElapsedMs > 0L && (nowElapsedMs - lastDisconnectedAtElapsedMs) in 0L until cooldownMs) {
                return true
            }
            return false
        }
    }
}
