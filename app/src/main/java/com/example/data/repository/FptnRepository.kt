package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.config.FptnConstants
import com.example.core.logging.AppLogStore
import com.example.data.local.ServerEntity
import com.example.data.local.SettingsDataStore
import com.example.data.local.TokenDao
import com.example.data.local.TokenProfileEntity
import com.example.data.local.TokenSecretCipher
import com.example.domain.model.FptnServer
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnSettings
import com.example.domain.token.FptnTokenParser
import com.example.domain.token.TokenParseResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class FptnRepository(
    private val context: Context,
    private val tokenDao: TokenDao,
    private val settingsDataStore: SettingsDataStore,
) {
    val profilesFlow: Flow<List<TokenProfile>> = tokenDao.observeAllProfilesWithServers()
        .map { rows -> rows.map { it.toDomain() } }

    val settingsFlow: Flow<VpnSettings> = settingsDataStore.settingsFlow

    suspend fun getSettings(): VpnSettings = settingsDataStore.getCurrentSettings()

    suspend fun updateSettings(transform: (VpnSettings) -> VpnSettings) {
        settingsDataStore.updateSettings(transform)
    }

    suspend fun addTokenProfile(
        customName: String,
        rawToken: String,
    ): Result<TokenProfile> = withContext(Dispatchers.IO) {
        when (val parsed = FptnTokenParser.parse(rawToken)) {
            is TokenParseResult.Failure -> {
                AppLogStore.warn("TokenParser", "Ошибка добавления токена: ${parsed.reason}")
                Result.failure(IllegalArgumentException(parsed.reason))
            }
            is TokenParseResult.Success -> {
                val token = parsed.token
                val profileName = customName.trim().ifBlank { token.serviceName }
                val encryptedRawToken: String
                val encryptedUsername: String
                val encryptedPassword: String
                try {
                    encryptedRawToken = TokenSecretCipher.encrypt(token.normalizedRawToken)
                    encryptedUsername = TokenSecretCipher.encrypt(token.username)
                    encryptedPassword = TokenSecretCipher.encrypt(token.password)
                } catch (ex: Exception) {
                    AppLogStore.error("TokenManager", "Ошибка шифрования токена: ${ex.message}")
                    return@withContext Result.failure(ex)
                }
                val profileId = tokenDao.insertProfileWithServers(
                    profile = TokenProfileEntity(
                        name = profileName,
                        rawToken = encryptedRawToken,
                        serviceName = token.serviceName,
                        username = encryptedUsername,
                        password = encryptedPassword,
                        version = token.version,
                        enabled = true,
                    ),
                    serversFactory = { id ->
                        token.servers.map { srv ->
                            ServerEntity(
                                profileId = id,
                                name = srv.name,
                                host = srv.host,
                                port = srv.port,
                                md5Fingerprint = srv.md5Fingerprint,
                                isCensoredZone = srv.isCensoredZone,
                            )
                        }
                    },
                )
                AppLogStore.info(
                    "TokenManager",
                    "Добавлен профиль «$profileName» (${token.servers.size} серверов)",
                )
                val all = tokenDao.getAllProfilesWithServers()
                val created = all.firstOrNull { it.profile.id == profileId }?.toDomain()
                if (created != null) {
                    Result.success(created)
                } else {
                    Result.failure(IllegalStateException("Профиль сохранён, но не найден при чтении."))
                }
            }
        }
    }

    suspend fun renameProfile(profileId: Long, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return
        tokenDao.renameProfile(profileId, cleaned)
        AppLogStore.info("TokenManager", "Профиль #$profileId переименован в «$cleaned»")
    }

    suspend fun setProfileEnabled(profileId: Long, enabled: Boolean) {
        tokenDao.setProfileEnabled(profileId, enabled)
        AppLogStore.info(
            "TokenManager",
            "Профиль #$profileId ${if (enabled) "включён" else "отключён"}",
        )
    }

    suspend fun deleteProfile(profileId: Long) {
        tokenDao.deleteProfile(profileId)
        AppLogStore.info("TokenManager", "Профиль #$profileId удалён")
    }

    suspend fun getAllProfiles(): List<TokenProfile> = withContext(Dispatchers.IO) {
        tokenDao.getAllProfilesWithServers().map { it.toDomain() }
    }

    /**
     * Two-stage resilient server ping:
     * 1) Fast TCP connect bound to the active physical (non-VPN) network when available,
     *    preferring IPv4 with bounded concurrency and multi-IP fallback.
     * 2) Automatic fallback to official native BoringSSL HTTPS probe (`/api/v1/test/file.bin`)
     *    using the active SNI & censorship strategy for servers where raw TCP failed or was
     *    DPI-dropped, avoiding false `-1`/offline results.
     */
    suspend fun pingServers(
        servers: List<FptnServer>,
        timeoutMs: Int = FptnConstants.DEFAULT_PING_TIMEOUT_MS,
        sniHost: String? = null,
        censorshipStrategy: String? = null,
    ): Map<Long, Int?> =
        withContext(Dispatchers.IO) {
            if (servers.isEmpty()) return@withContext emptyMap()
            val tcpLimiter = kotlinx.coroutines.sync.Semaphore(permits = 10)
            val effectiveTcpTimeoutMs = timeoutMs.coerceIn(700, 1_800)
            val physicalNetwork = com.example.vpn.service.VpnPhysicalNetworkHelper.resolvePhysicalNetwork(
                context = context,
                activePhysicalNetworks = emptyMap(),
            )

            suspend fun runTcpPass(
                targets: List<FptnServer>,
                passTimeoutMs: Int,
                net: android.net.Network?,
            ): Map<Long, Int?> =
                coroutineScope {
                    targets.map { server ->
                        async {
                            tcpLimiter.withPermit {
                                val rtt = measureTcpPingCancellable(
                                    host = server.host,
                                    port = server.port,
                                    timeoutMs = passTimeoutMs,
                                    physicalNetwork = net,
                                )
                                server.id to rtt
                            }
                        }
                    }.awaitAll().toMap()
                }

            val mergedResults = linkedMapOf<Long, Int?>()
            mergedResults.putAll(runTcpPass(servers, effectiveTcpTimeoutMs, physicalNetwork))

            // If ZERO servers responded on pass 1 (often cellular radio wakeup or transient route switch),
            // pause briefly and do one focused TCP retry without binding (in case physicalNetwork went stale).
            if (mergedResults.values.all { it == null } && servers.isNotEmpty()) {
                kotlinx.coroutines.delay(180L)
                val retryResults = runTcpPass(
                    targets = servers,
                    passTimeoutMs = (effectiveTcpTimeoutMs + 500).coerceAtMost(FptnConstants.RETRY_PING_TIMEOUT_MAX_MS),
                    net = null,
                )
                for ((id, rtt) in retryResults) {
                    if (rtt != null) mergedResults[id] = rtt
                }
            }

            // Persist Stage 1 TCP results in a single transaction to avoid per-server Room emissions
            val stage1Now = System.currentTimeMillis()
            val stage1Batch = mergedResults.filterKeys { it > 0L }
            if (stage1Batch.isNotEmpty()) {
                tokenDao.updateServerPings(stage1Batch, stage1Now)
            }

            // Stage 2: Bounded Native BoringSSL HTTPS fallback probe for servers that failed plain TCP.
            // Bounded to avoid dead/unreachable servers holding the Ping spinner open for 5-10+ seconds:
            // if some servers already answered TCP, only probe up to 3 failed servers under a 2.3s ceiling.
            val failedServers = servers.filter { mergedResults[it.id] == null }
            val allFailedTcp = failedServers.size == servers.size
            val fallbackTargets = if (allFailedTcp) failedServers.take(6) else failedServers.take(3)
            if (fallbackTargets.isNotEmpty() && org.fptn.vpn.services.websocket.FptnNativeLoader.ensureLoaded()) {
                val settings = runCatching { settingsDataStore.getCurrentSettings() }.getOrNull()
                val effectiveSni = sniHost?.trim()?.takeIf { it.isNotEmpty() }
                    ?: settings?.customSni?.trim()?.takeIf { it.isNotEmpty() }
                    ?: VpnSettings.DEFAULT_SNI_DOMAIN
                val effectiveStrategy = censorshipStrategy?.trim()?.takeIf { it.isNotEmpty() }
                    ?: settings?.effectiveCensorshipStrategyName()
                    ?: "SNI"

                val nativeLimiter = kotlinx.coroutines.sync.Semaphore(permits = 4)
                val nativeResults = kotlinx.coroutines.withTimeoutOrNull(2_300L) {
                    coroutineScope {
                        fallbackTargets.map { server ->
                            async {
                                nativeLimiter.withPermit {
                                    val rtt = measureNativeHttpsPingCancellable(
                                        server = server,
                                        sniHost = effectiveSni,
                                        censorshipStrategy = effectiveStrategy,
                                        timeoutSec = 2,
                                    )
                                    server.id to rtt
                                }
                            }
                        }.awaitAll().toMap()
                    }
                }.orEmpty()
                val stage2Now = System.currentTimeMillis()
                val stage2Updates = LinkedHashMap<Long, Int?>()
                for ((id, rtt) in nativeResults) {
                    if (rtt != null) {
                        mergedResults[id] = rtt
                        if (id > 0L) {
                            stage2Updates[id] = rtt
                        }
                    }
                }
                if (stage2Updates.isNotEmpty()) {
                    tokenDao.updateServerPings(stage2Updates, stage2Now)
                }
            }

            mergedResults
        }

    private suspend fun measureNativeHttpsPingCancellable(
        server: FptnServer,
        sniHost: String,
        censorshipStrategy: String,
        timeoutSec: Int = 5,
    ): Int? {
        if (server.host.isBlank() || server.port !in 1..65535) return null
        val client = runCatching {
            org.fptn.vpn.services.websocket.NativeHttpsClientImpl(
                server.host,
                server.port,
                server.md5Fingerprint,
                sniHost,
                censorshipStrategy,
            )
        }.getOrNull() ?: return null

        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { client.release() }
        }
        return try {
            val start = System.nanoTime()
            val response = client.get("/api/v1/test/file.bin", timeoutSec)
            if (response != null && response.code in 200..499) {
                ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            } else {
                null
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        } finally {
            cancelHandle?.dispose()
            runCatching { client.release() }
        }
    }

    private suspend fun measureTcpPingCancellable(
        host: String,
        port: Int,
        timeoutMs: Int = FptnConstants.DEFAULT_PING_TIMEOUT_MS,
        physicalNetwork: android.net.Network? = null,
    ): Int? {
        val candidates = resolvePreferredAddresses(host, physicalNetwork, dnsTimeoutMs = timeoutMs.coerceAtMost(2_000).toLong())
        if (candidates.isEmpty()) return null

        for (targetAddr in candidates.take(2)) {
            val socket = runCatching {
                physicalNetwork?.socketFactory?.createSocket()
            }.getOrNull() ?: Socket()
            val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { socket.close() }
            }
            val rtt = try {
                val start = System.nanoTime()
                socket.use { sock ->
                    sock.tcpNoDelay = true
                    runCatching { sock.setSoLinger(true, 0) }
                    sock.connect(InetSocketAddress(targetAddr, port), timeoutMs)
                }
                ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            } finally {
                cancelHandle?.dispose()
                runCatching { socket.close() }
            }
            if (rtt != null) return rtt
        }
        return null
    }

    fun measureTcpPingMs(host: String, port: Int, timeoutMs: Int = FptnConstants.DEFAULT_PING_TIMEOUT_MS): Int? {
        return try {
            // Prefer IPv4 address when resolving hostnames so broken carrier IPv6 doesn't stall TCP SYN!
            val targetAddr = resolvePreferredIpv4OrFirst(host) ?: return null
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.tcpNoDelay = true
                runCatching { socket.setSoLinger(true, 0) }
                socket.connect(InetSocketAddress(targetAddr, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolvePreferredAddresses(
        host: String,
        physicalNetwork: android.net.Network?,
        dnsTimeoutMs: Long,
    ): List<java.net.InetAddress> {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) return emptyList()
        val resolved = kotlinx.coroutines.withTimeoutOrNull(dnsTimeoutMs) {
            runCatching {
                val all = runCatching {
                    physicalNetwork?.getAllByName(trimmed)
                }.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?: java.net.InetAddress.getAllByName(trimmed)
                val v4 = all.filterIsInstance<java.net.Inet4Address>()
                val others = all.filterNot { it is java.net.Inet4Address }
                v4 + others
            }.getOrDefault(emptyList())
        }
        return resolved ?: emptyList()
    }

    private fun resolvePreferredIpv4OrFirst(host: String): java.net.InetAddress? = runCatching {
        val all = java.net.InetAddress.getAllByName(host)
        all.firstOrNull { it is java.net.Inet4Address } ?: all.firstOrNull()
    }.getOrNull()

    /**
     * Discovers launchable user apps via standard LAUNCHER intent query without QUERY_ALL_PACKAGES.
     */
    suspend fun loadLaunchableApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val selfPkg = context.packageName
        resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == selfPkg) return@mapNotNull null
                val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
                InstalledAppInfo(
                    packageName = pkg,
                    appName = label,
                    isMandatoryRuBypass = com.example.domain.routing.ProtectedRuApps.isProtected(context, pkg),
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    suspend fun ensureInstallSeedInitialized() {
        settingsDataStore.ensureInstallSeedInitialized()
    }

    suspend fun pingDnsEntries(
        entries: List<com.example.domain.model.SavedDnsEntry>,
        timeoutMs: Int = FptnConstants.DEFAULT_DNS_PING_TIMEOUT_MS,
    ): Map<String, Int?> = withContext(Dispatchers.IO) {
        coroutineScope {
            entries.map { entry ->
                async {
                    val parsed = com.example.domain.dns.DnsEndpointParser.parse(entry.urlOrHost).getOrNull()
                    val host = parsed?.host ?: entry.fallbackIpv4
                    val port = if (parsed?.type == com.example.domain.dns.DnsEndpointType.IPV4) 53 else 443
                    val rtt = if (!host.isNullOrBlank()) {
                        measureTcpPingCancellable(host, port, timeoutMs)
                    } else {
                        null
                    }
                    entry.id to rtt
                }
            }.awaitAll().toMap()
        }
    }

    suspend fun exportBackupJson(passphrase: String? = null): String = withContext(Dispatchers.IO) {
        val profiles = tokenDao.getAllProfilesWithServers().map { it.toDomain() }
        val settings = settingsDataStore.getCurrentSettings()
        val pass = passphrase?.trim().orEmpty()
        if (pass.isNotEmpty()) {
            BackupCodec.encodeEncrypted(profiles, settings, pass)
        } else {
            BackupCodec.encode(profiles, settings, includeSensitiveSecrets = false)
        }
    }

    suspend fun exportOfficialCompatibleBackupJson(): String = withContext(Dispatchers.IO) {
        val profiles = tokenDao.getAllProfilesWithServers().map { it.toDomain() }
        val settings = settingsDataStore.getCurrentSettings()
        BackupCodec.encodeOfficialCompatible(profiles, settings)
    }

    suspend fun importBackupJson(
        jsonText: String,
        passphrase: String? = null,
    ): Result<Pair<Int, BackupFormat>> = withContext(Dispatchers.IO) {
        val currentSettings = settingsDataStore.getCurrentSettings()
        val decoded = BackupCodec.decode(
            rawText = jsonText,
            baseSettings = currentSettings,
            passphrase = passphrase,
        ).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        var importedCount = 0
        for (entry in decoded.profiles) {
            val res = addTokenProfile(entry.name, entry.rawToken)
            val created = res.getOrNull()
            if (created != null) {
                if (!entry.enabled) {
                    tokenDao.setProfileEnabled(created.id, false)
                }
                importedCount++
            }
        }
        if (decoded.detectedFormat != BackupFormat.RAW_TOKENS) {
            settingsDataStore.saveSettings(decoded.settings)
        }
        AppLogStore.info(
            "Backup",
            "Импорт (${decoded.detectedFormat.title}): восстановлено профилей=$importedCount",
        )
        Result.success(importedCount to decoded.detectedFormat)
    }
}
