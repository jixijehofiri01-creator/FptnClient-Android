package com.example.vpn.adaway

import android.content.Context
import android.os.Build
import com.example.core.logging.AppLogStore
import com.example.domain.adaway.AdAwayBlockingMode
import com.example.domain.adaway.AdAwayConfig
import com.example.domain.adaway.AdAwayHostsEngine
import com.example.domain.adaway.AdAwayHostsSource
import com.example.domain.adaway.AdAwayListType
import com.example.domain.adaway.AdAwayTargetMode
import com.example.domain.adaway.AdAwayUiState
import com.example.domain.adaway.AdAwayUserRule
import com.example.vpn.root.RootShellManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Unified AdAway controller supporting BOTH:
 * 1. **In-Tunnel VPN DNS Filtering (No Root required)** — filters UDP:53 DNS across the entire
 *    FPTN tunnel via [AdAwayTunnelDnsFilter] with hosts sources, wildcard allowlists, custom IPv4
 *    redirects, and a live DNS query log with 1-tap Block/Allow.
 * 2. **System Hosts Mode (Root)** — installs compiled hosts to Magisk/KernelSU/APatch systemless
 *    path (`/data/adb/modules/hosts/system/etc/hosts`) or `/system/etc/hosts` so blocking works
 *    even when VPN is disconnected.
 *
 * In `AdAwayBlockingMode.AUTO`, VPN-tunnel filtering activates immediately on every device, and
 * system `hosts` is additionally written whenever Root access is granted.
 */
object RootAdAwayManager {

    private val opMutex = Mutex()
    private val _uiState = MutableStateFlow(AdAwayUiState())
    val uiState: StateFlow<AdAwayUiState> = _uiState.asStateFlow()

    @Volatile
    private var lastCompiledBlocked: Set<String> = emptySet()

    @Volatile
    private var lastCompiledSourceAllowed: Set<String> = emptySet()

    private fun isRobolectricJvm(): Boolean =
        runCatching { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }.getOrDefault(false)

    private fun adawayDir(context: Context): File =
        File(context.filesDir, "adaway").apply { mkdirs() }

    private fun sourcesDir(context: Context): File =
        File(adawayDir(context), "sources").apply { mkdirs() }

    private fun configFile(context: Context): File =
        File(adawayDir(context), "config.json")

    private fun appendLog(line: String) {
        AppLogStore.info("AdAway", line)
        _uiState.update { state ->
            state.copy(recentLogs = (state.recentLogs + line).takeLast(40))
        }
    }

    private const val PERSISTENT_BIND_HOSTS_PRIMARY_DIR = "/data/adb"
    private const val PERSISTENT_BIND_HOSTS_FALLBACK_DIR = "/data"
    private const val PERSISTENT_BIND_HOSTS_FILENAME = "fptn_adaway_hosts"
    private const val PERSISTENT_BACKUP_HOSTS_FILENAME = "fptn_adaway_hosts.orig"
    private const val LEGACY_TMP_BIND_HOSTS_PATH = "/data/local/tmp/fptn_adaway_hosts"

    private val SYSTEMLESS_MODULE_PATHS = listOf(
        AdAwayHostsEngine.MAGISK_SYSTEMLESS_HOSTS_PATH,
        "/data/adb/modules/bindhosts/system/etc/hosts",
        "/data/adb/modules/systemless-hosts/system/etc/hosts",
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Lightweight boot loader invoked by `FptnVpnService.onCreate()` so VPN-tunnel ad blocking
     * and live DNS query logging activate from the very first packet without opening the AdAway UI.
     */
    suspend fun ensureLoadedForService(context: Context) {
        val state = _uiState.value
        if (state.isInitialized && (AdAwayTunnelDnsFilter.isActive() || !state.config.enabled)) return
        initialize(context)
    }

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        val loadedConfig = loadConfig(context)
        val (targetPath, systemlessDetected) = detectTargetHostsPath(loadedConfig.targetMode)
        val (rootApplied, rootBlockedCount) = inspectInstalledHosts(targetPath)

        var vpnActive = false
        var compiledCount = rootBlockedCount
        AdAwayTunnelDnsFilter.setLoggingEnabled(loadedConfig.enabled && loadedConfig.enableDnsQueryLog)

        // Keep in-tunnel VPN DNS filter + live DNS query log active whenever AdAway is enabled —
        // including ROOT_HOSTS mode — so Chrome/WebView/apps bypassing /system/etc/hosts are still
        // blocked AND live DNS queries always appear in the DNS Log tab.
        if (loadedConfig.enabled) {
            val compiled = rebuildRuntimeIndexFromCacheLocked(context, loadedConfig, activateFilter = true)
            vpnActive = AdAwayTunnelDnsFilter.isActive()
            if (compiled != null && compiled.blockedCount > 0) {
                compiledCount = compiled.blockedCount
            }
        } else {
            AdAwayTunnelDnsFilter.disable()
        }

        val isAnyApplied = vpnActive || rootApplied
        _uiState.update { state ->
            state.copy(
                isInitialized = true,
                config = loadedConfig,
                activeTargetPath = targetPath,
                systemlessDetected = systemlessDetected,
                isVpnFilterActive = vpnActive,
                isRootHostsApplied = rootApplied,
                isApplied = isAnyApplied,
                blockedHostsCount = if (isAnyApplied) compiledCount else state.blockedHostsCount,
                allowedRulesCount = loadedConfig.userRules.count { it.enabled && it.type == AdAwayListType.ALLOWED },
                redirectedRulesCount = loadedConfig.userRules.count { it.enabled && it.type == AdAwayListType.REDIRECTED },
                sessionBlockedCount = AdAwayTunnelDnsFilter.sessionBlockedCount.value,
                recentDnsQueries = AdAwayTunnelDnsFilter.recentQueries.value,
            )
        }
    }

    suspend fun refreshSystemStatus(context: Context) = withContext(Dispatchers.IO) {
        val cfg = _uiState.value.config
        val (targetPath, systemlessDetected) = detectTargetHostsPath(cfg.targetMode)
        val (rootApplied, rootBlockedCount) = inspectInstalledHosts(targetPath)
        val vpnActive = AdAwayTunnelDnsFilter.isActive()
        val isAnyApplied = vpnActive || rootApplied
        _uiState.update { state ->
            state.copy(
                activeTargetPath = targetPath,
                systemlessDetected = systemlessDetected,
                isVpnFilterActive = vpnActive,
                isRootHostsApplied = rootApplied,
                isApplied = isAnyApplied,
                blockedHostsCount = when {
                    vpnActive && state.blockedHostsCount > 0 -> state.blockedHostsCount
                    rootApplied -> rootBlockedCount
                    else -> 0
                },
                allowedRulesCount = cfg.userRules.count { it.enabled && it.type == AdAwayListType.ALLOWED },
                redirectedRulesCount = cfg.userRules.count { it.enabled && it.type == AdAwayListType.REDIRECTED },
                sessionBlockedCount = AdAwayTunnelDnsFilter.sessionBlockedCount.value,
                recentDnsQueries = AdAwayTunnelDnsFilter.recentQueries.value,
                errorMessage = null,
            )
        }
    }

    /**
     * Downloads enabled sources (falling back to local cache when offline), compiles the unified
     * rule set, activates in-tunnel VPN DNS filtering (no Root needed) and/or writes system hosts
     * via Root depending on [AdAwayConfig.blockingMode].
     */
    suspend fun syncAndApply(context: Context): Result<Int> = opMutex.withLock {
        withContext(Dispatchers.IO) {
            var cfg = _uiState.value.config
            val mode = cfg.blockingMode

            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "Подготовка списков AdAway…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                val rootOk = if (mode == AdAwayBlockingMode.VPN_TUNNEL) {
                    false
                } else {
                    RootShellManager.isCachedRootSessionAlive() ||
                        (mode == AdAwayBlockingMode.ROOT_HOSTS && RootShellManager.verifyRootNow(forceFreshProbe = true))
                }

                if (mode == AdAwayBlockingMode.ROOT_HOSTS && !rootOk) {
                    val err = "Для режима системного hosts нужен Root. Переключите режим на «Авто» или «VPN-туннель»."
                    appendLog(err)
                    _uiState.update { it.copy(isBusy = false, progressText = null, errorMessage = err) }
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val enabledSources = cfg.sources.filter { it.enabled }
                if (enabledSources.isEmpty() && cfg.userRules.none { it.enabled }) {
                    val err = "Включите хотя бы один источник списков или добавьте своё правило."
                    _uiState.update { it.copy(isBusy = false, progressText = null, errorMessage = err) }
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val updatedSources = cfg.sources.toMutableList()
                val allBlocked = LinkedHashSet<String>(65_536)
                val allAllowed = LinkedHashSet<String>(256)
                var downloadedAny = false

                enabledSources.forEachIndexed { idx, source ->
                    _uiState.update {
                        it.copy(progressText = "Загрузка (${idx + 1}/${enabledSources.size}): ${source.label}…")
                    }
                    val cacheFile = File(sourcesDir(context), "${source.id}.txt")
                    val downloadResult = if (isRobolectricJvm()) {
                        Result.failure(IllegalStateException("offline test env"))
                    } else {
                        downloadHostsUrl(source.url, cacheFile)
                    }
                    val contentToParse = if (downloadResult.isSuccess) {
                        downloadedAny = true
                        downloadResult.getOrNull().orEmpty()
                    } else if (cacheFile.exists() && cacheFile.length() > 0L) {
                        appendLog("Кэш использован для ${source.label}")
                        cacheFile.readText()
                    } else {
                        appendLog("Ошибка загрузки ${source.label}: ${downloadResult.exceptionOrNull()?.message}")
                        val pos = updatedSources.indexOfFirst { it.id == source.id }
                        if (pos >= 0) {
                            updatedSources[pos] = source.copy(
                                lastError = downloadResult.exceptionOrNull()?.message ?: "Ошибка сети",
                            )
                        }
                        return@forEachIndexed
                    }

                    val parsed = AdAwayHostsEngine.parseHostsContent(contentToParse, isAllowSource = source.isAllowSource)
                    if (source.isAllowSource) {
                        allAllowed.addAll(parsed.hosts)
                    } else {
                        allBlocked.addAll(parsed.hosts)
                    }
                    val pos = updatedSources.indexOfFirst { it.id == source.id }
                    if (pos >= 0) {
                        updatedSources[pos] = source.copy(
                            lastUpdatedMillis = if (downloadResult.isSuccess) System.currentTimeMillis() else source.lastUpdatedMillis,
                            entryCount = parsed.hosts.size,
                            lastError = if (downloadResult.isSuccess) null else "Использован кэш",
                        )
                    }
                    appendLog("${source.label}: ${parsed.hosts.size} доменов")
                }

                cfg = cfg.copy(enabled = true, sources = updatedSources)
                saveConfig(context, cfg)

                _uiState.update { it.copy(progressText = "Компиляция фильтра…", config = cfg) }
                lastCompiledBlocked = allBlocked
                lastCompiledSourceAllowed = allAllowed
                val compiled = AdAwayHostsEngine.compileHostsFile(
                    sourceBlockedHosts = allBlocked,
                    sourceAllowedPatterns = allAllowed,
                    userRules = cfg.userRules,
                    config = cfg,
                )

                if (compiled.blockedCount == 0 && compiled.redirectedCount == 0) {
                    val err = "Не удалось загрузить ни одного списка хостов (0 доменов). Проверьте интернет или источники."
                    appendLog(err)
                    _uiState.update { it.copy(isBusy = false, progressText = null, errorMessage = err, config = cfg) }
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val generatedFile = File(adawayDir(context), "hosts_generated")
                generatedFile.writeText(compiled.content)

                // Always keep the in-tunnel VPN DNS filter + live DNS query log active alongside
                // Root hosts so apps/browsers bypassing /system/etc/hosts are blocked AND DNS queries show up live.
                installCompiledRuntimeIndex(compiled, cfg, enableFilter = true)

                val (targetPath, systemlessDetected) = detectTargetHostsPath(cfg.targetMode)
                var rootHostsInstalled = _uiState.value.isRootHostsApplied
                var rootWriteWarning: String? = null

                val shouldWriteRootHosts = (mode == AdAwayBlockingMode.ROOT_HOSTS) ||
                    (mode == AdAwayBlockingMode.AUTO && rootOk)

                if (shouldWriteRootHosts) {
                    _uiState.update { it.copy(progressText = "Запись и проверка системного hosts…") }
                    val installResult = installHostsFileWithRoot(
                        sourceFile = generatedFile,
                        targetPath = targetPath,
                        expectAdAwayHeader = true,
                    )
                    if (installResult.isSuccess) {
                        rootHostsInstalled = true
                    } else {
                        val err = installResult.exceptionOrNull()?.message ?: "Не удалось записать hosts"
                        appendLog("Предупреждение hosts: $err")
                        if (mode == AdAwayBlockingMode.ROOT_HOSTS) {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    progressText = null,
                                    errorMessage = err,
                                    activeTargetPath = targetPath,
                                    systemlessDetected = systemlessDetected,
                                )
                            }
                            return@withContext Result.failure(IllegalStateException(err))
                        } else {
                            rootWriteWarning = "VPN-фильтр активен (системный hosts недоступен для записи)"
                        }
                    }
                }

                val now = System.currentTimeMillis()
                val vpnActiveNow = AdAwayTunnelDnsFilter.isActive()
                val modeSummary = when {
                    vpnActiveNow && rootHostsInstalled -> "Root hosts + VPN-туннель"
                    vpnActiveNow -> "VPN-туннель (без Root)"
                    rootHostsInstalled -> "Root hosts ($targetPath)"
                    else -> "Локальный фильтр"
                }
                val msg = rootWriteWarning ?: if (downloadedAny) {
                    "Активен: ${compiled.blockedCount} доменов • $modeSummary"
                } else {
                    "Применено из кэша: ${compiled.blockedCount} доменов • $modeSummary"
                }
                appendLog(msg)

                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isApplied = vpnActiveNow || rootHostsInstalled,
                        isVpnFilterActive = vpnActiveNow,
                        isRootHostsApplied = rootHostsInstalled,
                        progressText = null,
                        statusMessage = msg,
                        errorMessage = null,
                        activeTargetPath = targetPath,
                        systemlessDetected = systemlessDetected,
                        blockedHostsCount = compiled.blockedCount,
                        allowedRulesCount = cfg.userRules.count { r -> r.enabled && r.type == AdAwayListType.ALLOWED },
                        redirectedRulesCount = compiled.redirectedCount,
                        lastAppliedMillis = now,
                        config = cfg,
                    )
                }
                Result.success(compiled.blockedCount)
            } catch (t: Throwable) {
                val err = t.message ?: "Ошибка применения AdAway"
                appendLog("Исключение: $err")
                _uiState.update { it.copy(isBusy = false, progressText = null, errorMessage = err) }
                Result.failure(t)
            }
        }
    }

    /**
     * Disables VPN-tunnel DNS filtering immediately and reverts system `hosts` back to localhost
     * if Root hosts were previously applied. Works cleanly with or without Root.
     */
    suspend fun disableBlocking(context: Context): Result<Unit> = opMutex.withLock {
        withContext(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    progressText = "Отключение блокировщика…",
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                AdAwayTunnelDnsFilter.disable()
                AdAwayTunnelDnsFilter.setLoggingEnabled(false)
                val cfg = _uiState.value.config.copy(enabled = false)
                saveConfig(context, cfg)

                val (targetPath, systemlessDetected) = detectTargetHostsPath(cfg.targetMode)
                var rootStillApplied = _uiState.value.isRootHostsApplied
                if (rootStillApplied) {
                    val rootOk = RootShellManager.isCachedRootSessionAlive() ||
                        RootShellManager.verifyRootNow(forceFreshProbe = true)
                    if (rootOk) {
                        val defaultFile = File(adawayDir(context), "hosts_default")
                        defaultFile.writeText(AdAwayHostsEngine.buildDefaultHostsFile())
                        val res = installHostsFileWithRoot(
                            sourceFile = defaultFile,
                            targetPath = targetPath,
                            expectAdAwayHeader = false,
                        )
                        if (res.isSuccess) {
                            rootStillApplied = false
                            appendLog("Файл hosts сброшен на стандартный ($targetPath)")
                        } else {
                            val err = res.exceptionOrNull()?.message ?: "Не удалось сбросить hosts"
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    isVpnFilterActive = false,
                                    isRootHostsApplied = true,
                                    isApplied = true,
                                    progressText = null,
                                    errorMessage = err,
                                    config = cfg,
                                )
                            }
                            return@withContext Result.failure(IllegalStateException(err))
                        }
                    } else {
                        rootStillApplied = false
                    }
                }

                appendLog("Блокировщик AdAway отключён")
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isApplied = rootStillApplied,
                        isVpnFilterActive = false,
                        isRootHostsApplied = rootStillApplied,
                        progressText = null,
                        statusMessage = "Блокировка рекламы отключена",
                        errorMessage = null,
                        activeTargetPath = targetPath,
                        systemlessDetected = systemlessDetected,
                        blockedHostsCount = 0,
                        config = cfg,
                    )
                }
                Result.success(Unit)
            } catch (t: Throwable) {
                val err = t.message ?: "Ошибка отключения блокировщика"
                _uiState.update { it.copy(isBusy = false, progressText = null, errorMessage = err) }
                Result.failure(t)
            }
        }
    }

    /** Backwards-compatible alias for disabling/reverting AdAway. */
    suspend fun revertToDefaultHosts(context: Context): Result<Unit> = disableBlocking(context)

    /**
     * 1-tap Block from the live DNS query log: adds domain to Blocked list, removes any conflicting
     * Allow rule for that exact domain, and hot-reloads the in-tunnel VPN DNS filter immediately.
     */
    suspend fun quickBlockDomainFromLog(context: Context, rawDomain: String): Result<Unit> {
        val host = AdAwayHostsEngine.normalizeHostname(rawDomain)
        if (!AdAwayHostsEngine.isValidHostname(host)) {
            return Result.failure(IllegalArgumentException("Некорректный домен: $rawDomain"))
        }
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            val cleaned = cfg.userRules.filterNot {
                it.host.equals(host, ignoreCase = true) &&
                    (it.type == AdAwayListType.BLOCKED || it.type == AdAwayListType.ALLOWED)
            }
            val next = AdAwayUserRule(
                id = "rule_${UUID.randomUUID().toString().take(8)}",
                host = host,
                type = AdAwayListType.BLOCKED,
                enabled = true,
            )
            cfg.copy(enabled = true, userRules = listOf(next) + cleaned)
        }
        appendLog("Заблокирован из DNS-журнала: $host")
        return Result.success(Unit)
    }

    /**
     * 1-tap Allow from the live DNS query log: adds domain to Allowed exceptions, removes any exact
     * user Block rule for it, and hot-reloads the in-tunnel VPN DNS filter immediately.
     */
    suspend fun quickAllowDomainFromLog(context: Context, rawDomain: String): Result<Unit> {
        val host = AdAwayHostsEngine.normalizeHostname(rawDomain)
        if (!AdAwayHostsEngine.isValidAllowPattern(host)) {
            return Result.failure(IllegalArgumentException("Некорректный домен: $rawDomain"))
        }
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            val cleaned = cfg.userRules.filterNot {
                it.host.equals(host, ignoreCase = true) &&
                    (it.type == AdAwayListType.BLOCKED || it.type == AdAwayListType.ALLOWED)
            }
            val next = AdAwayUserRule(
                id = "rule_${UUID.randomUUID().toString().take(8)}",
                host = host,
                type = AdAwayListType.ALLOWED,
                enabled = true,
            )
            cfg.copy(userRules = listOf(next) + cleaned)
        }
        appendLog("Добавлен в исключения из DNS-журнала: $host")
        return Result.success(Unit)
    }

    /**
     * 1-tap Wildcard Allow from the live DNS query log (e.g. `*.example.com`), hot-reloading the
     * in-tunnel DNS filter immediately.
     */
    suspend fun quickAllowWildcardFromLog(context: Context, rawDomain: String): Result<String> {
        val pattern = com.example.domain.adaway.AdAwayDomainClassifier.wildcardAllowPattern(rawDomain)
        if (!AdAwayHostsEngine.isValidAllowPattern(pattern)) {
            return Result.failure(IllegalArgumentException("Некорректная маска домена: $rawDomain"))
        }
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            val cleaned = cfg.userRules.filterNot {
                it.host.equals(pattern, ignoreCase = true) && it.type == AdAwayListType.ALLOWED
            }
            val next = AdAwayUserRule(
                id = "rule_${UUID.randomUUID().toString().take(8)}",
                host = pattern,
                type = AdAwayListType.ALLOWED,
                enabled = true,
            )
            cfg.copy(userRules = listOf(next) + cleaned)
        }
        appendLog("Добавлена маска исключений из DNS-журнала: $pattern")
        return Result.success(pattern)
    }

    /**
     * 1-tap Redirect from the live DNS query log: resolves [rawDomain] to [targetIpv4] inside the tunnel.
     */
    suspend fun quickRedirectDomainFromLog(
        context: Context,
        rawDomain: String,
        targetIpv4: String,
    ): Result<Unit> {
        val res = addUserRule(
            context = context,
            rawHost = rawDomain,
            type = AdAwayListType.REDIRECTED,
            redirection = targetIpv4,
        )
        if (res.isSuccess) {
            appendLog("Редирект из DNS-журнала: ${AdAwayHostsEngine.normalizeHostname(rawDomain)} → ${targetIpv4.trim()}")
        }
        return res
    }

    fun clearDnsQueryLog() {
        AdAwayTunnelDnsFilter.clearQueryLog()
        _uiState.update { it.copy(recentDnsQueries = emptyList()) }
    }

    suspend fun toggleSource(context: Context, sourceId: String, enabled: Boolean) = mutateConfig(context) { cfg ->
        cfg.copy(sources = cfg.sources.map { if (it.id == sourceId) it.copy(enabled = enabled) else it })
    }

    suspend fun addSource(
        context: Context,
        label: String,
        url: String,
        isAllowSource: Boolean,
    ): Result<Unit> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) && !cleanUrl.startsWith("http://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("URL должен начинаться с https:// или http://"))
        }
        val cleanLabel = label.trim().ifEmpty { cleanUrl.substringAfter("://").substringBefore('/') }
        mutateConfig(context) { cfg ->
            val next = AdAwayHostsSource(
                id = "custom_${UUID.randomUUID().toString().take(8)}",
                label = cleanLabel,
                url = cleanUrl,
                enabled = true,
                isAllowSource = isAllowSource,
                isBuiltIn = false,
            )
            cfg.copy(sources = cfg.sources + next)
        }
        return Result.success(Unit)
    }

    suspend fun removeSource(context: Context, sourceId: String) = mutateConfig(context) { cfg ->
        runCatching { File(sourcesDir(context), "$sourceId.txt").delete() }
        cfg.copy(sources = cfg.sources.filterNot { it.id == sourceId })
    }

    suspend fun resetDefaultSources(context: Context) = mutateConfig(context) { cfg ->
        cfg.copy(sources = AdAwayHostsEngine.defaultSources())
    }

    suspend fun addUserRule(
        context: Context,
        rawHost: String,
        type: AdAwayListType,
        redirection: String = "",
    ): Result<Unit> {
        val host = AdAwayHostsEngine.normalizeHostname(rawHost)
        val hostValid = if (type == AdAwayListType.ALLOWED) {
            AdAwayHostsEngine.isValidAllowPattern(host)
        } else {
            AdAwayHostsEngine.isValidHostname(host)
        }
        if (!hostValid) {
            return Result.failure(IllegalArgumentException("Некорректный домен: $rawHost"))
        }
        val cleanIp = redirection.trim()
        if (type == AdAwayListType.REDIRECTED && !AdAwayHostsEngine.isValidIpv4(cleanIp)) {
            return Result.failure(IllegalArgumentException("Укажите корректный IPv4 адрес (например, 127.0.0.1)"))
        }
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            val deduped = cfg.userRules.filterNot { it.host.equals(host, ignoreCase = true) && it.type == type }
            val next = AdAwayUserRule(
                id = "rule_${UUID.randomUUID().toString().take(8)}",
                host = host,
                type = type,
                redirection = if (type == AdAwayListType.REDIRECTED) cleanIp else "",
                enabled = true,
            )
            cfg.copy(userRules = listOf(next) + deduped)
        }
        return Result.success(Unit)
    }

    suspend fun toggleUserRule(context: Context, ruleId: String, enabled: Boolean) =
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            cfg.copy(userRules = cfg.userRules.map { if (it.id == ruleId) it.copy(enabled = enabled) else it })
        }

    suspend fun removeUserRule(context: Context, ruleId: String) =
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            cfg.copy(userRules = cfg.userRules.filterNot { it.id == ruleId })
        }

    suspend fun updateBlockingMode(context: Context, mode: AdAwayBlockingMode) =
        mutateConfig(context, hotReloadFilter = true) { cfg ->
            cfg.copy(blockingMode = mode)
        }

    suspend fun updateSettings(
        context: Context,
        enableIpv6: Boolean? = null,
        redirectionIpv4: String? = null,
        targetMode: AdAwayTargetMode? = null,
        blockingMode: AdAwayBlockingMode? = null,
        enableDnsQueryLog: Boolean? = null,
    ) = mutateConfig(context, hotReloadFilter = true) { cfg ->
        cfg.copy(
            enableIpv6 = enableIpv6 ?: cfg.enableIpv6,
            redirectionIpv4 = redirectionIpv4?.takeIf { AdAwayHostsEngine.isValidIpv4(it) } ?: cfg.redirectionIpv4,
            targetMode = targetMode ?: cfg.targetMode,
            blockingMode = blockingMode ?: cfg.blockingMode,
            enableDnsQueryLog = enableDnsQueryLog ?: cfg.enableDnsQueryLog,
        )
    }

    private suspend fun mutateConfig(
        context: Context,
        hotReloadFilter: Boolean = false,
        transform: (AdAwayConfig) -> AdAwayConfig,
    ) = withContext(Dispatchers.IO) {
        val next = transform(_uiState.value.config)
        saveConfig(context, next)
        AdAwayTunnelDnsFilter.setLoggingEnabled(next.enabled && next.enableDnsQueryLog)

        var vpnActive = AdAwayTunnelDnsFilter.isActive()
        var nextBlockedCount = _uiState.value.blockedHostsCount
        if (hotReloadFilter) {
            if (next.enabled) {
                val compiled = rebuildRuntimeIndexFromCacheLocked(context, next, activateFilter = true)
                vpnActive = AdAwayTunnelDnsFilter.isActive()
                if (compiled != null && compiled.blockedCount > 0) {
                    nextBlockedCount = compiled.blockedCount
                }
            } else {
                AdAwayTunnelDnsFilter.disable()
                vpnActive = false
            }
        }

        val (targetPath, systemlessDetected) = detectTargetHostsPath(next.targetMode)
        val rootApplied = _uiState.value.isRootHostsApplied
        _uiState.update { state ->
            state.copy(
                config = next,
                activeTargetPath = targetPath,
                systemlessDetected = systemlessDetected,
                isVpnFilterActive = vpnActive,
                isApplied = vpnActive || rootApplied,
                blockedHostsCount = if (vpnActive || rootApplied) nextBlockedCount else state.blockedHostsCount,
                allowedRulesCount = next.userRules.count { it.enabled && it.type == AdAwayListType.ALLOWED },
                redirectedRulesCount = next.userRules.count { it.enabled && it.type == AdAwayListType.REDIRECTED },
            )
        }
    }

    private fun rebuildRuntimeIndexFromCacheLocked(
        context: Context,
        cfg: AdAwayConfig,
        activateFilter: Boolean,
    ): com.example.domain.adaway.CompiledHostsOutput? {
        val sourceBlocked = if (lastCompiledBlocked.isNotEmpty()) {
            lastCompiledBlocked
        } else {
            val loaded = LinkedHashSet<String>(32_768)
            val loadedAllow = LinkedHashSet<String>(128)
            cfg.sources.filter { it.enabled }.forEach { source ->
                val cacheFile = File(sourcesDir(context), "${source.id}.txt")
                if (cacheFile.exists() && cacheFile.length() > 0L) {
                    val parsed = AdAwayHostsEngine.parseHostsContent(
                        content = cacheFile.readText(),
                        isAllowSource = source.isAllowSource,
                    )
                    if (source.isAllowSource) loadedAllow.addAll(parsed.hosts) else loaded.addAll(parsed.hosts)
                }
            }
            lastCompiledBlocked = loaded
            lastCompiledSourceAllowed = loadedAllow
            loaded
        }

        val compiled = AdAwayHostsEngine.compileHostsFile(
            sourceBlockedHosts = sourceBlocked,
            sourceAllowedPatterns = lastCompiledSourceAllowed,
            userRules = cfg.userRules,
            config = cfg,
        )
        installCompiledRuntimeIndex(compiled, cfg, enableFilter = activateFilter)
        return compiled
    }

    private fun installCompiledRuntimeIndex(
        compiled: com.example.domain.adaway.CompiledHostsOutput,
        cfg: AdAwayConfig,
        enableFilter: Boolean,
    ) {
        val redirectBytes = LinkedHashMap<String, ByteArray>(compiled.redirects.size)
        for ((host, ipStr) in compiled.redirects) {
            AdAwayTunnelDnsFilter.parseIpv4Bytes(ipStr)?.let { bytes ->
                redirectBytes[host] = bytes
            }
        }
        val blockIpv4 = AdAwayTunnelDnsFilter.parseIpv4Bytes(cfg.redirectionIpv4) ?: byteArrayOf(0, 0, 0, 0)
        val index = AdAwayRuntimeIndex(
            blockedHosts = compiled.blockedHosts,
            allowExact = compiled.allowExact,
            allowRegexes = compiled.allowRegexes,
            redirects = redirectBytes,
            blockIpv4Bytes = blockIpv4,
            enableIpv6 = cfg.enableIpv6,
        )
        AdAwayTunnelDnsFilter.installIndex(
            index = index,
            enabled = enableFilter,
            loggingEnabled = cfg.enableDnsQueryLog,
        )
    }

    private fun loadConfig(context: Context): AdAwayConfig {
        val file = configFile(context)
        if (!file.exists()) return AdAwayConfig()
        return runCatching {
            val root = JSONObject(file.readText())
            val sourcesArr = root.optJSONArray("sources")
            val sources = if (sourcesArr != null && sourcesArr.length() > 0) {
                buildList(sourcesArr.length()) {
                    for (i in 0 until sourcesArr.length()) {
                        val o = sourcesArr.optJSONObject(i) ?: continue
                        val url = o.optString("url", "")
                        if (url.isBlank()) continue
                        add(
                            AdAwayHostsSource(
                                id = o.optString("id", "src_$i"),
                                label = o.optString("label", url),
                                url = url,
                                enabled = o.optBoolean("enabled", true),
                                isAllowSource = o.optBoolean("isAllowSource", false),
                                isBuiltIn = o.optBoolean("isBuiltIn", false),
                                lastUpdatedMillis = o.optLong("lastUpdatedMillis", 0L),
                                entryCount = o.optInt("entryCount", 0),
                                lastError = o.optString("lastError", "").ifBlank { null },
                            ),
                        )
                    }
                }
            } else {
                AdAwayHostsEngine.defaultSources()
            }

            val rulesArr = root.optJSONArray("userRules")
            val userRules = if (rulesArr != null) {
                buildList(rulesArr.length()) {
                    for (i in 0 until rulesArr.length()) {
                        val o = rulesArr.optJSONObject(i) ?: continue
                        val host = o.optString("host", "")
                        if (host.isBlank()) continue
                        val type = runCatching {
                            AdAwayListType.valueOf(o.optString("type", AdAwayListType.BLOCKED.name))
                        }.getOrDefault(AdAwayListType.BLOCKED)
                        add(
                            AdAwayUserRule(
                                id = o.optString("id", "rule_$i"),
                                host = host,
                                type = type,
                                redirection = o.optString("redirection", ""),
                                enabled = o.optBoolean("enabled", true),
                            ),
                        )
                    }
                }
            } else {
                emptyList()
            }

            val targetMode = runCatching {
                AdAwayTargetMode.valueOf(root.optString("targetMode", AdAwayTargetMode.AUTO.name))
            }.getOrDefault(AdAwayTargetMode.AUTO)

            val blockingMode = runCatching {
                AdAwayBlockingMode.valueOf(root.optString("blockingMode", AdAwayBlockingMode.AUTO.name))
            }.getOrDefault(AdAwayBlockingMode.AUTO)

            AdAwayConfig(
                enabled = root.optBoolean("enabled", false),
                blockingMode = blockingMode,
                enableDnsQueryLog = root.optBoolean("enableDnsQueryLog", true),
                enableIpv6 = root.optBoolean("enableIpv6", true),
                redirectionIpv4 = root.optString("redirectionIpv4", AdAwayHostsEngine.BOGUS_IPV4),
                redirectionIpv6 = root.optString("redirectionIpv6", "::"),
                targetMode = targetMode,
                sources = sources,
                userRules = userRules,
            )
        }.getOrElse { AdAwayConfig() }
    }

    private fun saveConfig(context: Context, config: AdAwayConfig) {
        runCatching {
            val root = JSONObject().apply {
                put("enabled", config.enabled)
                put("blockingMode", config.blockingMode.name)
                put("enableDnsQueryLog", config.enableDnsQueryLog)
                put("enableIpv6", config.enableIpv6)
                put("redirectionIpv4", config.redirectionIpv4)
                put("redirectionIpv6", config.redirectionIpv6)
                put("targetMode", config.targetMode.name)
                put(
                    "sources",
                    JSONArray().apply {
                        config.sources.forEach { src ->
                            put(
                                JSONObject().apply {
                                    put("id", src.id)
                                    put("label", src.label)
                                    put("url", src.url)
                                    put("enabled", src.enabled)
                                    put("isAllowSource", src.isAllowSource)
                                    put("isBuiltIn", src.isBuiltIn)
                                    put("lastUpdatedMillis", src.lastUpdatedMillis)
                                    put("entryCount", src.entryCount)
                                    if (src.lastError != null) put("lastError", src.lastError)
                                },
                            )
                        }
                    },
                )
                put(
                    "userRules",
                    JSONArray().apply {
                        config.userRules.forEach { rule ->
                            put(
                                JSONObject().apply {
                                    put("id", rule.id)
                                    put("host", rule.host)
                                    put("type", rule.type.name)
                                    put("redirection", rule.redirection)
                                    put("enabled", rule.enabled)
                                },
                            )
                        }
                    },
                )
            }
            configFile(context).writeText(root.toString())
        }
    }

    private fun downloadHostsUrl(rawUrl: String, cacheFile: File): Result<String> {
        return try {
            val req = Request.Builder()
                .url(rawUrl)
                .header("User-Agent", "FPTN-AdAway/2.1")
                .header("Accept", "text/plain,*/*")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val bodyStream = resp.body?.charStream()
                    ?: return Result.failure(IllegalStateException("Пустой ответ сервера"))
                val sb = StringBuilder(65_536)
                bodyStream.buffered().use { reader ->
                    var line = reader.readLine()
                    var lineCount = 0
                    while (line != null && lineCount < 450_000) {
                        sb.append(line).append('\n')
                        line = reader.readLine()
                        lineCount++
                    }
                }
                val body = sb.toString()
                if (body.isBlank()) {
                    return Result.failure(IllegalStateException("Пустой список хостов"))
                }
                cacheFile.writeText(body)
                Result.success(body)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun detectTargetHostsPath(mode: AdAwayTargetMode): Pair<String, Boolean> {
        if (isRobolectricJvm()) {
            return when (mode) {
                AdAwayTargetMode.MAGISK_SYSTEMLESS -> AdAwayHostsEngine.MAGISK_SYSTEMLESS_HOSTS_PATH to true
                else -> AdAwayHostsEngine.DEFAULT_HOSTS_PATH to false
            }
        }
        val detectedSystemlessPath = runCatching {
            val probeCmd = SYSTEMLESS_MODULE_PATHS.joinToString("; ") { p ->
                "[ -e '$p' ] && echo '$p' && exit 0"
            }
            val res = RootShellManager.execOnActiveRootShell(probeCmd) ?: Shell.cmd(probeCmd).exec()
            res.out.firstOrNull()?.trim()?.takeIf { it.startsWith("/") }
        }.getOrNull()
        val systemlessExists = detectedSystemlessPath != null

        val resolved = when (mode) {
            AdAwayTargetMode.MAGISK_SYSTEMLESS ->
                detectedSystemlessPath ?: AdAwayHostsEngine.MAGISK_SYSTEMLESS_HOSTS_PATH
            AdAwayTargetMode.SYSTEM_ETC_HOSTS -> AdAwayHostsEngine.DEFAULT_HOSTS_PATH
            AdAwayTargetMode.AUTO ->
                detectedSystemlessPath ?: AdAwayHostsEngine.DEFAULT_HOSTS_PATH
        }
        return resolved to systemlessExists
    }

    private fun inspectInstalledHosts(targetPath: String): Pair<Boolean, Int> {
        if (isRobolectricJvm()) return false to 0
        // Always inspect the LIVE effective `/system/etc/hosts` first (captures bind-mounts too),
        // then fall back to `targetPath` if needed.
        val pathsToCheck = listOf(AdAwayHostsEngine.DEFAULT_HOSTS_PATH, targetPath).distinct()
        for (path in pathsToCheck) {
            val directRead = runCatching {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    val head = f.bufferedReader().useLines { it.take(12).toList() }
                    val applied = head.any { it.contains(AdAwayHostsEngine.HEADER_SIGNATURE, ignoreCase = true) }
                    if (applied) {
                        val count = f.bufferedReader().useLines { it.count() }
                        AdAwayHostsEngine.inspectHostsHeader(head, count)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }.getOrNull()
            if (directRead != null && directRead.first) return directRead
        }

        if (!RootShellManager.isCachedRootSessionAlive()) return false to 0
        return runCatching {
            val headRes = RootShellManager.execOnActiveRootShell("head -n 10 '${AdAwayHostsEngine.DEFAULT_HOSTS_PATH}' 2>/dev/null")
                ?: return false to 0
            val linesRes = RootShellManager.execOnActiveRootShell("wc -l < '${AdAwayHostsEngine.DEFAULT_HOSTS_PATH}' 2>/dev/null || echo 0")
                ?: return false to 0
            val totalLines = linesRes.out.firstOrNull()?.trim()?.toIntOrNull() ?: 0
            AdAwayHostsEngine.inspectHostsHeader(headRes.out, totalLines)
        }.getOrDefault(false to 0)
    }

    private fun installHostsFileWithRoot(
        sourceFile: File,
        targetPath: String,
        expectAdAwayHeader: Boolean,
    ): Result<Unit> {
        if (isRobolectricJvm()) return Result.success(Unit)
        val src = sourceFile.absolutePath.replace("'", "'\\''")
        val dst = targetPath.replace("'", "'\\''")
        val parentDir = File(targetPath).parent?.replace("'", "'\\''") ?: "/system/etc"
        val liveHosts = AdAwayHostsEngine.DEFAULT_HOSTS_PATH
        val sig = AdAwayHostsEngine.HEADER_SIGNATURE

        val script = if (expectAdAwayHeader) {
            """
            STAGE_DIR='$PERSISTENT_BIND_HOSTS_PRIMARY_DIR'
            if [ ! -d "${'$'}STAGE_DIR" ]; then
                STAGE_DIR='$PERSISTENT_BIND_HOSTS_FALLBACK_DIR'
            fi
            STAGED_HOSTS="${'$'}STAGE_DIR/$PERSISTENT_BIND_HOSTS_FILENAME"
            BACKUP_HOSTS="${'$'}STAGE_DIR/$PERSISTENT_BACKUP_HOSTS_FILENAME"

            # Clean up any legacy world-writable /data/local/tmp staging file
            rm -f '$LEGACY_TMP_BIND_HOSTS_PATH' 2>/dev/null || true

            # Refuse symlink attacks and write staged hosts atomically inside root-only storage
            rm -f "${'$'}STAGED_HOSTS" 2>/dev/null || true
            cp -f '$src' "${'$'}STAGED_HOSTS"
            chown 0:0 "${'$'}STAGED_HOSTS" 2>/dev/null || true
            chmod 644 "${'$'}STAGED_HOSTS"
            chcon u:object_r:system_file:s0 "${'$'}STAGED_HOSTS" 2>/dev/null || true

            # Back up original non-AdAway hosts file once so Disable restores it verbatim
            if [ ! -f "${'$'}BACKUP_HOSTS" ] && [ -f '$liveHosts' ] && ! head -n 8 '$liveHosts' 2>/dev/null | grep -q "$sig"; then
                rm -f "${'$'}BACKUP_HOSTS" 2>/dev/null || true
                cp -f '$liveHosts' "${'$'}BACKUP_HOSTS" 2>/dev/null || true
                chown 0:0 "${'$'}BACKUP_HOSTS" 2>/dev/null || true
                chmod 600 "${'$'}BACKUP_HOSTS" 2>/dev/null || true
            fi

            # 1. Try writing to the detected target path (Magisk/KernelSU/APatch systemless or writable /system/etc/hosts)
            mkdir -p '$parentDir' 2>/dev/null || true
            WAS_RO=0
            cleanup_remount() {
                if [ "${'$'}WAS_RO" = "1" ]; then
                    mount -o ro,remount '$parentDir' 2>/dev/null || mount -o ro,remount /system 2>/dev/null || mount -o ro,remount / 2>/dev/null || true
                    WAS_RO=0
                fi
            }
            trap cleanup_remount EXIT
            if ! ( : >> '$dst' ) 2>/dev/null; then
                WAS_RO=1
                mount -o rw,remount '$parentDir' 2>/dev/null || mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null || true
            fi
            (dd if="${'$'}STAGED_HOSTS" of='$dst' bs=65536 2>/dev/null || cp -f "${'$'}STAGED_HOSTS" '$dst') 2>/dev/null || true
            chown 0:0 '$dst' 2>/dev/null || true
            chmod 644 '$dst' 2>/dev/null || true
            chcon u:object_r:system_file:s0 '$dst' 2>/dev/null || true
            cleanup_remount

            # 2. Verify live /system/etc/hosts actually reflects our AdAway file;
            # on Android 11-16 EROFS read-only partitions (or without a mounted systemless module),
            # automatically bind-mount the root-only staged file onto /system/etc/hosts!
            if ! head -n 8 '$liveHosts' 2>/dev/null | grep -q "$sig"; then
                umount '$liveHosts' 2>/dev/null || true
                mount --bind "${'$'}STAGED_HOSTS" '$liveHosts'
                chcon u:object_r:system_file:s0 '$liveHosts' 2>/dev/null || true
            fi

            # 3. Verify live /system/etc/hosts now contains our generated AdAway header
            if ! head -n 8 '$liveHosts' 2>/dev/null | grep -q "$sig"; then
                echo "VERIFY_FAILED" >&2
                exit 1
            fi

            # 4. Flush Android netd DNS cache so newly blocked domains take effect immediately
            ndc resolver flushdefaultif 2>/dev/null || true
            ndc resolver flushnet 0 2>/dev/null || true
            """.trimIndent()
        } else {
            """
            STAGE_DIR='$PERSISTENT_BIND_HOSTS_PRIMARY_DIR'
            if [ ! -d "${'$'}STAGE_DIR" ]; then
                STAGE_DIR='$PERSISTENT_BIND_HOSTS_FALLBACK_DIR'
            fi
            STAGED_HOSTS="${'$'}STAGE_DIR/$PERSISTENT_BIND_HOSTS_FILENAME"
            BACKUP_HOSTS="${'$'}STAGE_DIR/$PERSISTENT_BACKUP_HOSTS_FILENAME"

            # Unmount any bind-mount first so stock /system/etc/hosts is restored cleanly
            umount '$liveHosts' 2>/dev/null || true
            rm -f "${'$'}STAGED_HOSTS" '$LEGACY_TMP_BIND_HOSTS_PATH' 2>/dev/null || true

            # Prefer the original hosts backup if available; otherwise use the generated localhost file
            RESTORE_SRC='$src'
            if [ -f "${'$'}BACKUP_HOSTS" ] && [ ! -L "${'$'}BACKUP_HOSTS" ]; then
                RESTORE_SRC="${'$'}BACKUP_HOSTS"
            fi

            # If /system/etc/hosts or targetPath still has AdAway entries (e.g. Magisk systemless module), restore cleanly
            if head -n 8 '$dst' 2>/dev/null | grep -q "$sig"; then
                WAS_RO=0
                cleanup_remount() {
                    if [ "${'$'}WAS_RO" = "1" ]; then
                        mount -o ro,remount '$parentDir' 2>/dev/null || mount -o ro,remount /system 2>/dev/null || mount -o ro,remount / 2>/dev/null || true
                        WAS_RO=0
                    fi
                }
                trap cleanup_remount EXIT
                if ! ( : >> '$dst' ) 2>/dev/null; then
                    WAS_RO=1
                    mount -o rw,remount '$parentDir' 2>/dev/null || mount -o rw,remount /system 2>/dev/null || mount -o rw,remount / 2>/dev/null || true
                fi
                (dd if="${'$'}RESTORE_SRC" of='$dst' bs=65536 2>/dev/null || cp -f "${'$'}RESTORE_SRC" '$dst') 2>/dev/null || true
                chown 0:0 '$dst' 2>/dev/null || true
                chmod 644 '$dst' 2>/dev/null || true
                cleanup_remount
            fi

            ndc resolver flushdefaultif 2>/dev/null || true
            ndc resolver flushnet 0 2>/dev/null || true
            """.trimIndent()
        }

        val result = RootShellManager.execOnActiveRootShell(script) ?: Shell.cmd(script).exec()
        return if (result.isSuccess) {
            Result.success(Unit)
        } else {
            val errMsg = (result.err + result.out).joinToString(" ").trim()
                .ifEmpty { "Не удалось применить /system/etc/hosts. Включите Systemless Hosts / bindhosts в Magisk/KernelSU или используйте режим «Авто»." }
            Result.failure(IllegalStateException(errMsg))
        }
    }
}
