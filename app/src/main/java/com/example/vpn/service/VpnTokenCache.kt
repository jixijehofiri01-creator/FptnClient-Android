package com.example.vpn.service

import com.example.vpn.tunnel.FptnProtocolClient

internal data class NativeLoginResult(
    val accessToken: String,
    val dnsIpv4: String,
    val dnsIpv6: String?,
    val usedSni: String,
    val usedStrategy: String,
)

/**
 * Thread-safe short-lived cache for FPTN access tokens and resolved server DNS addresses so
 * soft and rapid reconnects skip redundant /api/v1/login round-trips.
 */
internal class VpnTokenCache(
    private val ttlMs: Long,
    private val officialTunIpv4: String,
) {
    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var cachedTokenServerId: Long = -1L

    @Volatile
    private var cachedTokenSni: String = ""

    @Volatile
    private var cachedTokenStrategy: String = ""

    @Volatile
    private var cachedTokenDnsIpv4: String = ""

    @Volatile
    private var cachedTokenDnsIpv6: String? = null

    @Volatile
    private var cachedTokenAtMillis: Long = 0L

    fun put(
        token: String,
        serverId: Long,
        sni: String,
        strategy: String,
        dnsIpv4: String = cachedTokenDnsIpv4,
        dnsIpv6: String? = cachedTokenDnsIpv6,
    ) {
        cachedAccessToken = token
        cachedTokenServerId = serverId
        cachedTokenSni = sni
        cachedTokenStrategy = strategy
        if (dnsIpv4.isNotBlank()) cachedTokenDnsIpv4 = dnsIpv4
        if (dnsIpv6 != null) cachedTokenDnsIpv6 = dnsIpv6
        cachedTokenAtMillis = System.currentTimeMillis()
    }

    fun getReusableToken(serverId: Long, sni: String, strategy: String): String? {
        val token = cachedAccessToken ?: return null
        val ageMs = System.currentTimeMillis() - cachedTokenAtMillis
        return if (
            token.isNotBlank() &&
            ageMs in 0..ttlMs &&
            cachedTokenServerId == serverId &&
            cachedTokenSni.equals(sni, ignoreCase = true) &&
            cachedTokenStrategy.equals(strategy, ignoreCase = true)
        ) {
            token
        } else {
            null
        }
    }

    fun getReusableLoginResult(
        serverId: Long,
        sni: String,
        strategy: String,
        fallbackDnsIpv4: String,
        needsServerDns: Boolean,
    ): NativeLoginResult? {
        val token = getReusableToken(serverId, sni, strategy) ?: return null
        val resolvedDns = cachedTokenDnsIpv4.ifBlank {
            if (needsServerDns) return null else FptnProtocolClient.resolveSafeDns(fallbackDnsIpv4, officialTunIpv4)
        }
        return NativeLoginResult(
            accessToken = token,
            dnsIpv4 = resolvedDns,
            dnsIpv6 = cachedTokenDnsIpv6,
            usedSni = sni,
            usedStrategy = strategy,
        )
    }

    fun invalidate() {
        cachedAccessToken = null
        cachedTokenServerId = -1L
        cachedTokenSni = ""
        cachedTokenStrategy = ""
        cachedTokenDnsIpv4 = ""
        cachedTokenDnsIpv6 = null
        cachedTokenAtMillis = 0L
    }
}
