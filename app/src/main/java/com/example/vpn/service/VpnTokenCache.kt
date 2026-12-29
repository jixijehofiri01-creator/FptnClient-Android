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
 *
 * Uses a single immutable [Snapshot] stored behind a `@Volatile` reference so readers always
 * observe a consistent tuple of `(token, serverId, sni, strategy, dnsIpv4, dnsIpv6, timestamp)`.
 */
internal class VpnTokenCache(
    private val ttlMs: Long,
    private val officialTunIpv4: String,
) {
    private data class Snapshot(
        val accessToken: String,
        val serverId: Long,
        val sni: String,
        val strategy: String,
        val dnsIpv4: String,
        val dnsIpv6: String?,
        val storedAtMillis: Long,
    )

    @Volatile
    private var snapshot: Snapshot? = null

    @Synchronized
    fun put(
        token: String,
        serverId: Long,
        sni: String,
        strategy: String,
        dnsIpv4: String? = null,
        dnsIpv6: String? = null,
    ) {
        val prev = snapshot?.takeIf { it.serverId == serverId }
        val resolvedDns4 = dnsIpv4?.takeIf { it.isNotBlank() } ?: prev?.dnsIpv4.orEmpty()
        val resolvedDns6 = dnsIpv6 ?: prev?.dnsIpv6
        snapshot = Snapshot(
            accessToken = token,
            serverId = serverId,
            sni = sni,
            strategy = strategy,
            dnsIpv4 = resolvedDns4,
            dnsIpv6 = resolvedDns6,
            storedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun getMatchingSnapshot(serverId: Long, sni: String, strategy: String): Snapshot? {
        val current = snapshot ?: return null
        val ageMs = System.currentTimeMillis() - current.storedAtMillis
        return current.takeIf {
            it.accessToken.isNotBlank() &&
                ageMs in 0..ttlMs &&
                it.serverId == serverId &&
                it.sni.equals(sni, ignoreCase = true) &&
                it.strategy.equals(strategy, ignoreCase = true)
        }
    }

    fun getReusableToken(serverId: Long, sni: String, strategy: String): String? =
        getMatchingSnapshot(serverId, sni, strategy)?.accessToken

    fun getReusableLoginResult(
        serverId: Long,
        sni: String,
        strategy: String,
        fallbackDnsIpv4: String,
        needsServerDns: Boolean,
    ): NativeLoginResult? {
        val current = getMatchingSnapshot(serverId, sni, strategy) ?: return null
        val resolvedDns = current.dnsIpv4.ifBlank {
            if (needsServerDns) return null else FptnProtocolClient.resolveSafeDns(fallbackDnsIpv4, officialTunIpv4)
        }
        return NativeLoginResult(
            accessToken = current.accessToken,
            dnsIpv4 = resolvedDns,
            dnsIpv6 = current.dnsIpv6,
            usedSni = current.sni,
            usedStrategy = current.strategy,
        )
    }

    @Synchronized
    fun invalidate() {
        snapshot = null
    }
}
