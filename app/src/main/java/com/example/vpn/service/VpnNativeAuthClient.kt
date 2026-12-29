package com.example.vpn.service

import com.example.core.logging.AppLogStore
import com.example.domain.model.FptnServer
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.VpnSettings
import com.example.domain.vpn.VpnErrorClassifier
import com.example.vpn.tunnel.FptnConnectionException
import com.example.vpn.tunnel.FptnProtocolClient
import kotlinx.coroutines.delay
import org.fptn.vpn.services.websocket.NativeHttpsClientImpl
import org.fptn.vpn.services.websocket.NativeResponse
import org.json.JSONObject

/**
 * Performs native libfptn HTTPS authentication (/api/v1/login and optional /api/v1/dns) with
 * transient retry and optional TLS strategy/SNI self-healing fallback.
 */
internal object VpnNativeAuthClient {

    suspend fun performLoginWithSelfHealing(
        server: FptnServer,
        ownerProfile: TokenProfile,
        initialSni: String,
        initialStrategy: String,
        settings: VpnSettings,
        fallbackDnsIpv4: String,
        preferServerDns: Boolean,
        timeoutSec: Int,
        officialTunIpv4: String,
        maxTransientRetries: Int,
        isShuttingDown: () -> Boolean,
        hasActivePhysicalNetwork: () -> Boolean,
        onStageUpdate: (String) -> Unit,
    ): Result<NativeLoginResult> {
        val firstAttempt = performLogin(
            server = server,
            ownerProfile = ownerProfile,
            sniHost = initialSni,
            censorshipStrategy = initialStrategy,
            fallbackDnsIpv4 = fallbackDnsIpv4,
            preferServerDns = preferServerDns,
            timeoutSec = timeoutSec,
            officialTunIpv4 = officialTunIpv4,
            maxTransientRetries = maxTransientRetries,
            isShuttingDown = isShuttingDown,
            hasActivePhysicalNetwork = hasActivePhysicalNetwork,
        )
        if (firstAttempt.isSuccess || !settings.autoRotateSniOnFail || isShuttingDown()) {
            return firstAttempt
        }

        val firstEx = firstAttempt.exceptionOrNull() as? FptnConnectionException
        val firstDetails = firstEx?.errorInfo?.details.orEmpty()
        val firstTitle = firstEx?.errorInfo?.title.orEmpty()
        val canHeal = VpnErrorClassifier.isHealableConnectionError(
            code = firstEx?.nativeCode ?: -1,
            errorMessage = "${firstEx?.rawError.orEmpty()} $firstTitle $firstDetails",
        )
        if (!canHeal) return firstAttempt

        AppLogStore.warn(
            "SelfHeal",
            "TLS/сессия сброшена (code=${firstEx?.nativeCode ?: -1}, $firstTitle) - авто-восстановление стратегии/SNI…",
        )

        val universalSnis = listOf("ads.x5.ru", "ya.ru", "vk.com", "ozon.ru", "gosuslugi.ru")
        val regionalSnis = (settings.bypassRegion.recommendedSnis + universalSnis)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && !it.equals(initialSni, ignoreCase = true) }
            .distinct()

        val fallbacks = buildList<Pair<String, String>> {
            if (initialStrategy.startsWith("SNI-REALITY", ignoreCase = true)) {
                add("SNI" to initialSni)
            }
            if (!initialStrategy.equals("OBFUSCATION", ignoreCase = true)) {
                add("OBFUSCATION" to initialSni)
            } else {
                add("SNI" to initialSni)
            }
            regionalSnis.take(3).forEachIndexed { index, altSni ->
                val strat = if (index % 2 == 0) "SNI" else "OBFUSCATION"
                add(strat to altSni)
            }
        }.distinct().take(5)

        val quickTimeout = if (timeoutSec >= 15) timeoutSec.coerceAtMost(14) else timeoutSec.coerceAtMost(7)
        for ((fallbackStrategy, fallbackSni) in fallbacks) {
            if (isShuttingDown()) break
            onStageUpdate("Подбор SNI ($fallbackStrategy • $fallbackSni)…")
            AppLogStore.info("SelfHeal", "Попытка обхода: strategy=$fallbackStrategy | SNI=$fallbackSni")
            val attempt = performLogin(
                server = server,
                ownerProfile = ownerProfile,
                sniHost = fallbackSni,
                censorshipStrategy = fallbackStrategy,
                fallbackDnsIpv4 = fallbackDnsIpv4,
                preferServerDns = preferServerDns,
                timeoutSec = quickTimeout,
                officialTunIpv4 = officialTunIpv4,
                maxTransientRetries = maxTransientRetries,
                isShuttingDown = isShuttingDown,
                hasActivePhysicalNetwork = hasActivePhysicalNetwork,
            )
            if (attempt.isSuccess) {
                return attempt
            }
        }
        return firstAttempt
    }

    suspend fun performLogin(
        server: FptnServer,
        ownerProfile: TokenProfile,
        sniHost: String,
        censorshipStrategy: String,
        fallbackDnsIpv4: String,
        preferServerDns: Boolean,
        timeoutSec: Int,
        officialTunIpv4: String,
        maxTransientRetries: Int,
        isShuttingDown: () -> Boolean,
        hasActivePhysicalNetwork: () -> Boolean,
    ): Result<NativeLoginResult> {
        var serverDnsIpv4 = FptnProtocolClient.resolveSafeDns(fallbackDnsIpv4, officialTunIpv4)
        var serverDnsIpv6: String? = null
        val md5Prefix = server.md5Fingerprint.take(8)
        AppLogStore.debug(
            "Auth",
            "init NativeHttpsClient -> ${server.host}:${server.port} | md5=${md5Prefix}... | sni=$sniHost | strategy=$censorshipStrategy | timeout=${timeoutSec}s | preferServerDns=$preferServerDns | physNet=${hasActivePhysicalNetwork()}",
        )

        val httpsClient = try {
            NativeHttpsClientImpl(
                server.host,
                server.port,
                server.md5Fingerprint,
                sniHost,
                censorshipStrategy,
            )
        } catch (ex: Exception) {
            AppLogStore.error("Auth", "NativeHttpsClientImpl init failed (${server.host}:${server.port}, sni=$sniHost, strategy=$censorshipStrategy)", ex)
            return Result.failure(
                FptnConnectionException(
                    VpnErrorInfo(
                        title = "Сбой инициализации нативного HTTPS",
                        details = ex.message ?: ex.javaClass.simpleName,
                        hint = "Проверьте параметры сервера и метода обхода.",
                    ),
                    ex,
                ),
            )
        }

        return try {
            val loginPayload = JSONObject().apply {
                put("username", ownerProfile.username)
                put("password", ownerProfile.password)
            }.toString()

            var loginResp: NativeResponse? = null
            for (apiAttempt in 1..maxTransientRetries) {
                if (isShuttingDown()) break
                val t0 = System.currentTimeMillis()
                loginResp = httpsClient.post("/api/v1/login", loginPayload, timeoutSec)
                val elapsedMs = System.currentTimeMillis() - t0
                val code = loginResp?.code ?: 0
                val rawErr = loginResp?.errorMessage?.trim().orEmpty()
                val bodyLen = loginResp?.body?.length ?: 0
                AppLogStore.debug(
                    "Auth",
                    "POST /api/v1/login attempt=$apiAttempt/$maxTransientRetries -> code=$code | elapsed=${elapsedMs}ms | bodyLen=$bodyLen | err=${rawErr.ifEmpty { "none" }} | physNet=${hasActivePhysicalNetwork()}",
                )
                if (code == 200 || code == 401 || code == 403) break
                if (apiAttempt < maxTransientRetries) {
                    AppLogStore.warn(
                        "Auth",
                        "Временный сбой /api/v1/login (code=$code, ${elapsedMs}ms, err=${rawErr.ifEmpty { "none" }}, попытка $apiAttempt/$maxTransientRetries) — повтор через 300ms",
                    )
                    delay(300L)
                }
            }

            if (loginResp == null || loginResp.code != 200) {
                val nativeCode = loginResp?.code ?: 0
                val rawErr = loginResp?.errorMessage.orEmpty()
                val safeBodyPreview = sanitizeBodyForLog(loginResp?.body, maxLen = 220)
                val info = VpnErrorClassifier.classifyNativeHttpFailure(
                    code = nativeCode,
                    errorMessage = loginResp?.errorMessage,
                    body = loginResp?.body,
                    endpoint = server.endpoint,
                    censorshipStrategy = censorshipStrategy,
                    sniHost = sniHost,
                    hasPhysicalNetwork = hasActivePhysicalNetwork(),
                )
                AppLogStore.error(
                    "Auth",
                    "Login FAILED: endpoint=${server.endpoint} | code=$nativeCode | strategy=$censorshipStrategy | sni=$sniHost | rawErr=${rawErr.ifBlank { "none" }} | body=${safeBodyPreview.ifBlank { "empty" }} | classified='${info.title}' (${info.details})",
                )
                return Result.failure(
                    FptnConnectionException(
                        errorInfo = info,
                        nativeCode = nativeCode,
                        rawError = rawErr,
                    ),
                )
            }

            val loginJson = runCatching { JSONObject(loginResp.body.orEmpty()) }.getOrNull()
            val accessToken = loginJson?.optString("access_token", "").orEmpty()
                .ifBlank { loginJson?.optString("token", "").orEmpty() }
            if (accessToken.isBlank()) {
                val safeBody = sanitizeBodyForLog(loginResp.body, maxLen = 140)
                AppLogStore.error("Auth", "Login HTTP 200 without access_token | bodyLen=${loginResp.body?.length ?: 0} | preview=${safeBody.ifBlank { "empty" }}")
                return Result.failure(
                    FptnConnectionException(
                        VpnErrorInfo(
                            title = "Сервер не выдал access_token",
                            details = "Ответ /api/v1/login (HTTP 200): ${safeBody.ifBlank { "пустой ответ" }}",
                            hint = "Проверьте актуальность токена или выберите другой сервер.",
                        ),
                    ),
                )
            }

            // Skip /api/v1/dns when server DNS is not needed (Smart DNS / AdGuard / Custom IPv4 / Soft Reconnect)
            if (preferServerDns) {
                AppLogStore.info("Auth", "Авторизация успешна (tokenLen=${accessToken.length}) — запрос /api/v1/dns…")
                for (dnsAttempt in 1..2) {
                    if (isShuttingDown()) break
                    val dnsT0 = System.currentTimeMillis()
                    val dnsResp = runCatching { httpsClient.get("/api/v1/dns", timeoutSec) }.getOrNull()
                    val dnsMs = System.currentTimeMillis() - dnsT0
                    AppLogStore.debug(
                        "Auth",
                        "GET /api/v1/dns attempt=$dnsAttempt/2 -> code=${dnsResp?.code ?: 0} | elapsed=${dnsMs}ms | bodyLen=${dnsResp?.body?.length ?: 0} | err=${dnsResp?.errorMessage?.ifBlank { "none" } ?: "null"}",
                    )
                    if (dnsResp != null && dnsResp.code == 200 && !dnsResp.body.isNullOrBlank()) {
                        runCatching {
                            val dnsJson = JSONObject(dnsResp.body)
                            val d4 = dnsJson.optString("dns", "").trim()
                            val d6 = dnsJson.optString("dns_ipv6", "").trim()
                            if (d4.isNotEmpty()) {
                                serverDnsIpv4 = FptnProtocolClient.resolveSafeDns(d4, officialTunIpv4)
                            }
                            if (d6.isNotEmpty()) {
                                serverDnsIpv6 = d6
                            }
                            AppLogStore.debug("Auth", "Parsed server DNS: ipv4=$serverDnsIpv4 (raw='$d4'), ipv6=${serverDnsIpv6 ?: "none"}")
                        }.onFailure { ex ->
                            AppLogStore.warn("Auth", "Failed to parse /api/v1/dns JSON", ex)
                        }
                        break
                    }
                    if (dnsAttempt < 2) {
                        delay(250L)
                    }
                }
            } else {
                AppLogStore.info("Auth", "Авторизация успешна (tokenLen=${accessToken.length}, локальный DNS=$serverDnsIpv4)")
            }

            Result.success(
                NativeLoginResult(
                    accessToken = accessToken,
                    dnsIpv4 = serverDnsIpv4,
                    dnsIpv6 = serverDnsIpv6,
                    usedSni = sniHost,
                    usedStrategy = censorshipStrategy,
                ),
            )
        } finally {
            httpsClient.release()
        }
    }

    private fun sanitizeBodyForLog(raw: String?, maxLen: Int): String = raw
        ?.replace(
            Regex(""""(access_token|refresh_token|token|password|secret|authorization)"\s*:\s*"[^"]*"""", RegexOption.IGNORE_CASE),
            "\"$1\":\"<redacted>\"",
        )
        ?.replace(Regex("""Bearer\s+[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE), "Bearer <redacted>")
        ?.take(maxLen)
        ?.trim()
        .orEmpty()
}
