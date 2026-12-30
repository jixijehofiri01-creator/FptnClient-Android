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
    private data class CachedEntry(
        val accessToken: String,
        val serverId: Long,
        val sni: String,
        val strategy: String,
        val dnsIpv4: String,
        val dnsIpv6: String?,
        val cachedAtMillis: Long,
    )

    @Volatile
    private var snapshot: CachedEntry? = null

    fun put(
        token: String,
        serverId: Long,
        sni: String,
        strategy: String,
        dnsIpv4: String = snapshot?.dnsIpv4.orEmpty(),
        dnsIpv6: String? = snapshot?.dnsIpv6,
    ) {
        val prev = snapshot
        snapshot = CachedEntry(
            accessToken = token,
            serverId = serverId,
            sni = sni,
            strategy = strategy,
            dnsIpv4 = dnsIpv4.ifBlank { prev?.takeIf { it.serverId == serverId }?.dnsIpv4.orEmpty() },
            dnsIpv6 = dnsIpv6 ?: prev?.takeIf { it.serverId == serverId }?.dnsIpv6,
            cachedAtMillis = System.currentTimeMillis(),
        )
    }

    fun getReusableToken(serverId: Long, sni: String, strategy: String): String? {
        val current = snapshot ?: return null
        val ageMs = System.currentTimeMillis() - current.cachedAtMillis
        return if (
            current.accessToken.isNotBlank() &&
            ageMs in 0..ttlMs &&
            current.serverId == serverId &&
            current.sni.equals(sni, ignoreCase = true) &&
            current.strategy.equals(strategy, ignoreCase = true)
        ) {
            current.accessToken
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
        val current = snapshot ?: return null
        val ageMs = System.currentTimeMillis() - current.cachedAtMillis
        val matches = current.accessToken.isNotBlank() &&
            ageMs in 0..ttlMs &&
            current.serverId == serverId &&
            current.sni.equals(sni, ignoreCase = true) &&
            current.strategy.equals(strategy, ignoreCase = true)
        if (!matches) return null
        val resolvedDns = current.dnsIpv4.ifBlank {
            if (needsServerDns) return null else FptnProtocolClient.resolveSafeDns(fallbackDnsIpv4, officialTunIpv4)
        }
        return NativeLoginResult(
            accessToken = current.accessToken,
            dnsIpv4 = resolvedDns,
            dnsIpv6 = current.dnsIpv6,
            usedSni = sni,
            usedStrategy = strategy,
        )
    }

    fun invalidate() {
        snapshot = null
    }
}
