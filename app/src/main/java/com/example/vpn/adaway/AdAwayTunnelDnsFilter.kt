package com.example.vpn.adaway

import com.example.domain.adaway.AdAwayDnsAction
import com.example.domain.adaway.AdAwayDnsQueryEntry
import com.example.domain.adaway.AdAwayHostsEngine
import com.example.vpn.dns.TunnelDohResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Immutable O(1) lookup snapshot for real-time in-tunnel VPN DNS AdAway filtering.
 */
data class AdAwayRuntimeIndex(
    val blockedHosts: Set<String>,
    val allowExact: Set<String>,
    val allowRegexes: List<Regex>,
    val redirects: Map<String, ByteArray>,
    val blockIpv4Bytes: ByteArray = byteArrayOf(0, 0, 0, 0),
    val enableIpv6: Boolean = true,
) {
    fun evaluate(rawDomain: String): Pair<AdAwayDnsAction, ByteArray?> {
        val domain = AdAwayHostsEngine.normalizeHostname(rawDomain)
        if (domain.isEmpty()) return AdAwayDnsAction.ALLOWED to null

        // 1. User redirects take top priority (matches AdAway DnsPacketProxy)
        redirects[domain]?.let { ipBytes ->
            return AdAwayDnsAction.REDIRECTED to ipBytes
        }

        // 2. User / source allowlist overrides blocklists (exact + wildcard * / ?)
        if (domain in allowExact) {
            return AdAwayDnsAction.ALLOWED to null
        }
        for (rx in allowRegexes) {
            if (rx.matches(domain)) {
                return AdAwayDnsAction.ALLOWED to null
            }
        }

        // 3. Exact match against compiled blocklist (hosts sources + user block rules)
        if (domain in blockedHosts) {
            return AdAwayDnsAction.BLOCKED to blockIpv4Bytes
        }

        return AdAwayDnsAction.ALLOWED to null
    }
}

/**
 * High-speed in-tunnel UDP:53 DNS AdAway interceptor integrated directly inside `FptnVpnService`.
 *
 * Works across the ENTIRE VPN tunnel on both non-Root and Root devices without conflicting with
 * Android's single-VpnService limit:
 * - Zero allocations on non-DNS packets.
 * - O(1) HashSet domain lookup against compiled hosts + wildcard allowlists + custom IPv4 redirects.
 * - Synthesizes RFC-1035 / RFC-768 compliant IPv4+UDP+DNS replies (`0.0.0.0` / `::` / custom redirect IP
 *   with short TTL=5s on blocks so unblocking from the live log takes effect almost immediately).
 * - Maintains a live bounded DNS Query Log (`recentQueries`) for 1-tap Block / Allow right in the UI.
 */
object AdAwayTunnelDnsFilter {

    private const val DNS_QTYPE_A = 1
    private const val DNS_QTYPE_AAAA = 28
    const val QTYPE_TLS_SNI = 443
    private const val MAX_LOG_ENTRIES = 100
    private const val BLOCK_TTL_SECONDS = 5
    private const val REDIRECT_TTL_SECONDS = 60

    @Volatile
    private var activeIndex: AdAwayRuntimeIndex? = null

    @Volatile
    private var filterEnabled: Boolean = false

    @Volatile
    private var queryLogEnabled: Boolean = false

    private val queryIdGen = AtomicLong(1L)
    private val blockedCounter = AtomicLong(0L)
    private val logLock = Any()
    private val queryRing = ArrayDeque<AdAwayDnsQueryEntry>(MAX_LOG_ENTRIES + 4)

    private val _sessionBlockedCount = MutableStateFlow(0L)
    val sessionBlockedCount: StateFlow<Long> = _sessionBlockedCount.asStateFlow()

    private val _recentQueries = MutableStateFlow<List<AdAwayDnsQueryEntry>>(emptyList())
    val recentQueries: StateFlow<List<AdAwayDnsQueryEntry>> = _recentQueries.asStateFlow()

    fun isActive(): Boolean = filterEnabled && activeIndex != null

    /**
     * True whenever TUN UDP:53 packets should be inspected either for active blocking/redirection
     * OR for live DNS query logging (including Root hosts mode).
     */
    fun shouldInspectDnsPackets(): Boolean = isActive() || queryLogEnabled

    fun setLoggingEnabled(enabled: Boolean) {
        queryLogEnabled = enabled
    }

    fun installIndex(index: AdAwayRuntimeIndex, enabled: Boolean, loggingEnabled: Boolean = queryLogEnabled) {
        activeIndex = index
        filterEnabled = enabled
        queryLogEnabled = loggingEnabled
    }

    fun disable() {
        filterEnabled = false
    }

    fun clearRuntimeForTest() {
        filterEnabled = false
        activeIndex = null
        queryLogEnabled = false
        blockedCounter.set(0L)
        _sessionBlockedCount.value = 0L
        clearQueryLog()
    }

    fun resetSessionCounter() {
        blockedCounter.set(0L)
        _sessionBlockedCount.value = 0L
    }

    fun syncRecentQueriesSnapshot(): List<AdAwayDnsQueryEntry> {
        val snapshot = synchronized(logLock) { queryRing.toList() }
        _recentQueries.value = snapshot
        return snapshot
    }

    fun clearQueryLog() {
        synchronized(logLock) {
            queryRing.clear()
        }
        _recentQueries.value = emptyList()
    }

    fun parseIpv4Bytes(ip: String): ByteArray? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v.toByte()
        }
        return out
    }

    private fun formatIpv4(bytes: ByteArray?): String {
        if (bytes == null || bytes.size != 4) return ""
        return "${bytes[0].toInt() and 0xFF}.${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}.${bytes[3].toInt() and 0xFF}"
    }

    /**
     * Inspects an outbound IPv4 packet from `TunPacketLoop`.
     * - Returns a ready-to-inject IPv4+UDP+DNS reply packet when the queried domain is BLOCKED or REDIRECTED.
     * - Returns `null` for non-DNS packets or ALLOWED domains so they continue normally through the tunnel.
     */
    fun tryInterceptDnsPacket(packet: ByteArray, length: Int): ByteArray? {
        val index = activeIndex
        val blockingNow = filterEnabled && index != null
        val loggingNow = queryLogEnabled
        if (!blockingNow && !loggingNow) return null
        if (!TunnelDohResolver.isIpv4UdpDnsQuery(packet, length)) return null

        val ihl = (packet[0].toInt() and 0x0F) * 4
        val udpOffset = ihl
        val udpLen = ((packet[udpOffset + 4].toInt() and 0xFF) shl 8) or (packet[udpOffset + 5].toInt() and 0xFF)
        val dnsOffset = udpOffset + 8
        val dnsLen = (udpLen - 8).coerceAtMost(length - dnsOffset)
        if (dnsLen < 17) return null

        val qdCount = ((packet[dnsOffset + 4].toInt() and 0xFF) shl 8) or (packet[dnsOffset + 5].toInt() and 0xFF)
        if (qdCount < 1) return null

        // Parse QNAME + QTYPE + QCLASS directly from packet bytes
        val sb = StringBuilder(64)
        var pos = dnsOffset + 12
        val dnsEnd = dnsOffset + dnsLen
        var labels = 0
        while (pos < dnsEnd && labels < 64) {
            val labelLen = packet[pos].toInt() and 0xFF
            if (labelLen == 0) {
                pos++
                break
            }
            if ((labelLen and 0xC0) != 0) return null
            pos++
            if (pos + labelLen > dnsEnd) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (j in 0 until labelLen) {
                sb.append((packet[pos + j].toInt() and 0xFF).toChar())
            }
            pos += labelLen
            labels++
        }
        if (sb.isEmpty() || pos + 4 > dnsEnd) return null

        val domain = sb.toString().lowercase(Locale.ROOT).trimEnd('.')
        val qType = ((packet[pos].toInt() and 0xFF) shl 8) or (packet[pos + 1].toInt() and 0xFF)
        val qClass = ((packet[pos + 2].toInt() and 0xFF) shl 8) or (packet[pos + 3].toInt() and 0xFF)
        val questionEndRel = (pos + 4) - dnsOffset

        val (action, targetIpv4) = if (blockingNow) {
            index.evaluate(domain)
        } else {
            AdAwayDnsAction.ALLOWED to null
        }

        if (loggingNow) {
            recordQuery(
                domain = domain,
                qType = qType,
                action = action,
                resolvedTo = when (action) {
                    AdAwayDnsAction.REDIRECTED -> formatIpv4(targetIpv4)
                    AdAwayDnsAction.BLOCKED -> if (qType == DNS_QTYPE_AAAA) "::" else formatIpv4(targetIpv4)
                    AdAwayDnsAction.ALLOWED -> ""
                },
            )
        }

        if (!blockingNow || action == AdAwayDnsAction.ALLOWED) {
            return null
        }

        if (action == AdAwayDnsAction.BLOCKED) {
            val count = blockedCounter.incrementAndGet()
            _sessionBlockedCount.value = count
        }

        val dnsQueryPrefix = packet.copyOfRange(dnsOffset, dnsOffset + questionEndRel)
        val replyDnsPayload = when (action) {
            AdAwayDnsAction.BLOCKED -> {
                when {
                    qType == DNS_QTYPE_A && qClass == 1 -> buildAddressReply(
                        questionPrefix = dnsQueryPrefix,
                        rType = DNS_QTYPE_A,
                        ttlSeconds = BLOCK_TTL_SECONDS,
                        rData = targetIpv4 ?: byteArrayOf(0, 0, 0, 0),
                    )
                    qType == DNS_QTYPE_AAAA && qClass == 1 && index.enableIpv6 -> buildAddressReply(
                        questionPrefix = dnsQueryPrefix,
                        rType = DNS_QTYPE_AAAA,
                        ttlSeconds = BLOCK_TTL_SECONDS,
                        rData = ByteArray(16), // "::"
                    )
                    else -> buildEmptyNoDataReply(dnsQueryPrefix)
                }
            }
            AdAwayDnsAction.REDIRECTED -> {
                when {
                    qType == DNS_QTYPE_A && qClass == 1 && targetIpv4 != null -> buildAddressReply(
                        questionPrefix = dnsQueryPrefix,
                        rType = DNS_QTYPE_A,
                        ttlSeconds = REDIRECT_TTL_SECONDS,
                        rData = targetIpv4,
                    )
                    qType == DNS_QTYPE_AAAA && qClass == 1 -> buildEmptyNoDataReply(dnsQueryPrefix)
                    else -> return null
                }
            }
            AdAwayDnsAction.ALLOWED -> return null
        }

        return TunnelDohResolver.buildIpv4UdpReplyPacket(
            originalQueryPacket = packet,
            originalIhl = ihl,
            dnsPayload = replyDnsPayload,
        )
    }

    /**
     * Inspects an outbound IPv4 TLS ClientHello SNI hostname inside `TunPacketLoop`.
     * Acts as a seamless companion to UDP:53 DNS filtering when browsers use Chrome Secure DNS (DoH),
     * Android Strict Private DNS (DoT), or cached `/system/etc/hosts`:
     * - Records the domain in the live DNS/Domain query log (deduped against recent UDP:53 lookups).
     * - If the domain is BLOCKED by AdAway, increments the session blocked counter and returns a
     *   synthesized TCP RST packet to immediately drop the ad/tracker connection.
     */
    fun tryInterceptTlsSniPacket(sniHost: String, packet: ByteArray, length: Int): ByteArray? {
        val index = activeIndex
        val blockingNow = filterEnabled && index != null
        val loggingNow = queryLogEnabled
        if (!blockingNow && !loggingNow) return null

        val domain = AdAwayHostsEngine.normalizeHostname(sniHost)
        if (domain.isEmpty()) return null

        val (action, _) = if (blockingNow) {
            index.evaluate(domain)
        } else {
            AdAwayDnsAction.ALLOWED to null
        }

        // Only log ALLOWED/BLOCKED SNI (IP redirects only apply at DNS layer)
        val effectiveAction = if (action == AdAwayDnsAction.BLOCKED) {
            AdAwayDnsAction.BLOCKED
        } else {
            AdAwayDnsAction.ALLOWED
        }

        if (loggingNow) {
            recordQuery(
                domain = domain,
                qType = QTYPE_TLS_SNI,
                action = effectiveAction,
                resolvedTo = if (effectiveAction == AdAwayDnsAction.BLOCKED) "RST" else "",
            )
        }

        if (!blockingNow || effectiveAction != AdAwayDnsAction.BLOCKED) {
            return null
        }

        val count = blockedCounter.incrementAndGet()
        _sessionBlockedCount.value = count
        return TunnelDohResolver.trySynthesizeIpv4TcpRst(packet, length)
    }

    private fun recordQuery(
        domain: String,
        qType: Int,
        action: AdAwayDnsAction,
        resolvedTo: String,
    ) {
        val now = System.currentTimeMillis()
        val snapshot = synchronized(logLock) {
            // Coalesce repeated DNS & TLS SNI lookups for the same domain to avoid background GC churn
            val dedupWindowMs = if (qType == QTYPE_TLS_SNI) 15_000L else 5_000L
            for (existing in queryRing) {
                if ((now - existing.timestampMillis) >= dedupWindowMs) break
                if (existing.domain == domain && existing.action == action) {
                    return
                }
            }
            queryRing.addFirst(
                AdAwayDnsQueryEntry(
                    id = queryIdGen.getAndIncrement(),
                    domain = domain,
                    qType = qType,
                    action = action,
                    timestampMillis = now,
                    resolvedTo = resolvedTo,
                ),
            )
            while (queryRing.size > MAX_LOG_ENTRIES) {
                queryRing.removeLast()
            }
            // Avoid allocating a fresh 100-item List on every packet in background
            // when the DNS Log screen is not observing recentQueries.
            if (_recentQueries.subscriptionCount.value > 0 || queryRing.size <= 12) {
                queryRing.toList()
            } else {
                null
            }
        }
        if (snapshot != null) {
            _recentQueries.value = snapshot
        }
    }

    private fun buildEmptyNoDataReply(questionPrefix: ByteArray): ByteArray {
        val out = questionPrefix.copyOf()
        val rdBit = questionPrefix[2].toInt() and 0x01
        out[2] = (0x80 or rdBit).toByte() // QR=1, Opcode=0, AA=0, TC=0, RD copied
        out[3] = 0x80.toByte()            // RA=1, RCODE=0 (NOERROR)
        out[4] = 0x00; out[5] = 0x01      // QDCOUNT = 1
        out[6] = 0x00; out[7] = 0x00      // ANCOUNT = 0
        out[8] = 0x00; out[9] = 0x00      // NSCOUNT = 0
        out[10] = 0x00; out[11] = 0x00    // ARCOUNT = 0
        return out
    }

    private fun buildAddressReply(
        questionPrefix: ByteArray,
        rType: Int,
        ttlSeconds: Int,
        rData: ByteArray,
    ): ByteArray {
        val answerLen = 12 + rData.size // 2B ptr + 2B type + 2B class + 4B ttl + 2B rdlen + rdata
        val out = ByteArray(questionPrefix.size + answerLen)
        System.arraycopy(questionPrefix, 0, out, 0, questionPrefix.size)

        val rdBit = questionPrefix[2].toInt() and 0x01
        out[2] = (0x80 or rdBit).toByte() // QR=1, RD copied
        out[3] = 0x80.toByte()            // RA=1, RCODE=0 (NOERROR)
        out[4] = 0x00; out[5] = 0x01      // QDCOUNT = 1
        out[6] = 0x00; out[7] = 0x01      // ANCOUNT = 1
        out[8] = 0x00; out[9] = 0x00      // NSCOUNT = 0
        out[10] = 0x00; out[11] = 0x00    // ARCOUNT = 0

        var p = questionPrefix.size
        // Compression pointer to QNAME at offset 12 (0xC00C)
        out[p++] = 0xC0.toByte()
        out[p++] = 0x0C.toByte()
        // TYPE
        out[p++] = ((rType ushr 8) and 0xFF).toByte()
        out[p++] = (rType and 0xFF).toByte()
        // CLASS = IN (1)
        out[p++] = 0x00
        out[p++] = 0x01
        // TTL (32-bit unsigned)
        out[p++] = ((ttlSeconds ushr 24) and 0xFF).toByte()
        out[p++] = ((ttlSeconds ushr 16) and 0xFF).toByte()
        out[p++] = ((ttlSeconds ushr 8) and 0xFF).toByte()
        out[p++] = (ttlSeconds and 0xFF).toByte()
        // RDLENGTH
        out[p++] = ((rData.size ushr 8) and 0xFF).toByte()
        out[p++] = (rData.size and 0xFF).toByte()
        // RDATA
        System.arraycopy(rData, 0, out, p, rData.size)

        return out
    }
}
