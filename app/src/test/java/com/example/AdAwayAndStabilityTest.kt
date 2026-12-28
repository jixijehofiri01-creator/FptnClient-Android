package com.example

import com.example.domain.adaway.AdAwayConfig
import com.example.domain.adaway.AdAwayHostsEngine
import com.example.domain.adaway.AdAwayListType
import com.example.domain.adaway.AdAwayUserRule
import com.example.domain.vpn.SmartHealthAction
import com.example.domain.vpn.SmartTunnelHealthEvaluator
import com.example.vpn.service.VpnStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdAwayAndStabilityTest {

    @Test
    fun adAwayDefaultSourcesMatchUpstream() {
        val sources = AdAwayHostsEngine.defaultSources()
        assertEquals(3, sources.size)
        assertTrue(sources.any { it.url == "https://adaway.org/hosts.txt" })
        assertTrue(sources.any { it.url.contains("StevenBlack/hosts") })
        assertTrue(sources.any { it.url.contains("pgl.yoyo.org") })
    }

    @Test
    fun adAwayParserHandlesHostsAndPlainDomainsAndSkipsLocalhost() {
        val raw = """
            # Comment line
            127.0.0.1 localhost
            ::1 localhost
            0.0.0.0 ads.example.com # inline comment
            127.0.0.1 tracker.analytics.net
            plain.adserver.org
            999.999.999.999 invalid.entry.net
            0.0.0.0 broadcasthost
        """.trimIndent()

        val parsed = AdAwayHostsEngine.parseHostsContent(raw)
        assertTrue("ads.example.com" in parsed.hosts)
        assertTrue("tracker.analytics.net" in parsed.hosts)
        assertTrue("plain.adserver.org" in parsed.hosts)
        assertFalse("localhost" in parsed.hosts)
        assertFalse("broadcasthost" in parsed.hosts)
        assertFalse("invalid.entry.net" in parsed.hosts)
        assertEquals(3, parsed.hosts.size)
    }

    @Test
    fun adAwayCompilerAppliesWildcardAllowlistAndRedirectsAndIpv6() {
        val sourcesBlocked = setOf(
            "ads.example.com",
            "api.goodservice.org",
            "cdn.goodservice.org",
            "override.local.test",
        )
        val userRules = listOf(
            AdAwayUserRule(id = "1", host = "custom.blocked.net", type = AdAwayListType.BLOCKED),
            AdAwayUserRule(id = "2", host = "*.goodservice.org", type = AdAwayListType.ALLOWED),
            AdAwayUserRule(id = "3", host = "override.local.test", type = AdAwayListType.REDIRECTED, redirection = "192.168.1.50"),
        )
        val cfg = AdAwayConfig(enableIpv6 = true, redirectionIpv4 = "0.0.0.0")
        val compiled = AdAwayHostsEngine.compileHostsFile(
            sourceBlockedHosts = sourcesBlocked,
            userRules = userRules,
            config = cfg,
            generatedAtMillis = 1_700_000_000_000L,
        )

        assertEquals(2, compiled.blockedCount) // ads.example.com + custom.blocked.net
        assertEquals(1, compiled.redirectedCount)
        assertEquals(2, compiled.allowedMatchesCount)
        assertTrue(compiled.content.contains(AdAwayHostsEngine.HEADER_SIGNATURE))
        assertTrue(compiled.content.contains("127.0.0.1 localhost"))
        assertTrue(compiled.content.contains("192.168.1.50 override.local.test"))
        assertTrue(compiled.content.contains("0.0.0.0 ads.example.com"))
        assertTrue(compiled.content.contains(":: ads.example.com"))
        assertTrue(compiled.content.contains("0.0.0.0 custom.blocked.net"))
        assertFalse(compiled.content.contains("api.goodservice.org"))
        assertFalse(compiled.content.contains("cdn.goodservice.org"))

        val (detected, count) = AdAwayHostsEngine.inspectHostsHeader(
            compiled.content.lines().take(10),
            compiled.content.lines().size,
        )
        assertTrue(detected)
        assertEquals(2, count)
    }

    @Test
    fun smartTunnelHealthEvaluatorDetectsSilentFreezeVsIspOutage() {
        val evaluator = SmartTunnelHealthEvaluator(
            txStallTriggerSec = 7,
            wakeIdleTriggerSec = 25,
            periodicIdleTriggerSec = 90,
            healthyProbeCooldownMs = 35_000L,
            failureProbeCooldownMs = 12_000L,
        )

        // Active traffic never triggers probe
        assertFalse(
            evaluator.shouldProbeTunnel(
                nowMs = 10_000L,
                stepSec = 1,
                wsRxDeltaBytes = 512L,
                wsTxDeltaBytes = 128L,
                screenOn = true,
                justWokeUp = false,
                justResumedForeground = false,
                settledAfterConnect = true,
            ),
        )

        // 7 seconds of outbound TX with 0 RX while screen ON triggers probe
        var shouldProbe = false
        for (sec in 1..7) {
            shouldProbe = evaluator.shouldProbeTunnel(
                nowMs = 20_000L + sec * 1_000L,
                stepSec = 1,
                wsRxDeltaBytes = 0L,
                wsTxDeltaBytes = 256L,
                screenOn = true,
                justWokeUp = false,
                justResumedForeground = false,
                settledAfterConnect = true,
            )
        }
        assertTrue(shouldProbe)

        // Case 1: Physical network ALSO failed (night ISP outage) -> WAIT_FOR_NETWORK, no panic reconnect
        val ispDownAction = evaluator.evaluateProbeOutcome(
            tunnelHttpOk = false,
            physicalInternetOk = false,
            nowMs = 27_500L,
        )
        assertEquals(SmartHealthAction.WAIT_FOR_NETWORK, ispDownAction)

        // Case 2: Tunnel dead while physical internet OK -> first failure confirms retry, second heals
        val firstFail = evaluator.evaluateProbeOutcome(
            tunnelHttpOk = false,
            physicalInternetOk = true,
            nowMs = 45_000L,
        )
        assertEquals(SmartHealthAction.CONFIRM_RETRY, firstFail)

        val secondFail = evaluator.evaluateProbeOutcome(
            tunnelHttpOk = false,
            physicalInternetOk = true,
            nowMs = 47_500L,
        )
        assertEquals(SmartHealthAction.HEAL_RECONNECT, secondFail)

        // Case 3: Healthy tunnel probe resets cleanly
        val okAction = evaluator.evaluateProbeOutcome(
            tunnelHttpOk = true,
            physicalInternetOk = true,
            nowMs = 90_000L,
        )
        assertEquals(SmartHealthAction.HEALTHY, okAction)
    }

    @Test
    fun backgroundReturnSuppressesAnimationsAndHaptics() {
        // Transition happened in background -> user returns 500ms later -> NEVER animate
        assertFalse(
            VpnStateHolder.shouldAnimateTransition(
                isForegroundNow = true,
                transitionedInForeground = false,
                transitionAtMillis = 10_000L,
                lastResumedAtMillis = 10_500L,
                nowMs = 10_600L,
            ),
        )

        // Transition happened in an earlier foreground session BEFORE app resumed -> NEVER animate
        assertFalse(
            VpnStateHolder.shouldAnimateTransition(
                isForegroundNow = true,
                transitionedInForeground = true,
                transitionAtMillis = 9_500L,
                lastResumedAtMillis = 10_500L,
                nowMs = 10_600L,
            ),
        )

        // Transition happened actively in current foreground session -> ANIMATE
        assertTrue(
            VpnStateHolder.shouldAnimateTransition(
                isForegroundNow = true,
                transitionedInForeground = true,
                transitionAtMillis = 11_000L,
                lastResumedAtMillis = 10_500L,
                nowMs = 11_200L,
            ),
        )
    }

    @Test
    fun adAwayTunnelDnsFilterBlocksRedirectsAllowsAndLogsRawUdp53Packets() {
        com.example.vpn.adaway.AdAwayTunnelDnsFilter.clearRuntimeForTest()
        val index = com.example.vpn.adaway.AdAwayRuntimeIndex(
            blockedHosts = setOf("ads.tracker.net", "cdn.goodservice.org"),
            allowExact = emptySet(),
            allowRegexes = listOf(AdAwayHostsEngine.wildcardToRegex("*.goodservice.org")),
            redirects = mapOf("local.dev.test" to byteArrayOf(192.toByte(), 168.toByte(), 1, 50)),
            blockIpv4Bytes = byteArrayOf(0, 0, 0, 0),
            enableIpv6 = true,
        )
        com.example.vpn.adaway.AdAwayTunnelDnsFilter.installIndex(index, enabled = true, loggingEnabled = true)

        // 1. Blocked A query -> synthesized valid IPv4+UDP+DNS response with 0.0.0.0 answer
        val blockedQueryA = buildIpv4UdpDnsQueryPacket("ads.tracker.net", qType = 1, txId = 0x1234)
        val blockedReplyA = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(blockedQueryA, blockedQueryA.size)
        org.junit.Assert.assertNotNull(blockedReplyA)
        blockedReplyA!!
        // Src/Dst IPs swapped: 10.0.0.2 -> 1.1.1.1 becomes 1.1.1.1 -> 10.0.0.2
        assertEquals(1, blockedReplyA[12].toInt() and 0xFF)
        assertEquals(10, blockedReplyA[16].toInt() and 0xFF)
        // DNS QR=1, ANCOUNT=1, RDATA=0.0.0.0
        assertEquals(0x12, blockedReplyA[28].toInt() and 0xFF)
        assertEquals(0x34, blockedReplyA[29].toInt() and 0xFF)
        assertTrue((blockedReplyA[30].toInt() and 0x80) != 0)
        assertEquals(1, blockedReplyA[35].toInt() and 0xFF)
        assertEquals(0, blockedReplyA[blockedReplyA.size - 4].toInt() and 0xFF)
        assertEquals(0, blockedReplyA[blockedReplyA.size - 1].toInt() and 0xFF)
        assertEquals(1L, com.example.vpn.adaway.AdAwayTunnelDnsFilter.sessionBlockedCount.value)

        // 2. Blocked AAAA query -> synthesized :: (16 zero bytes) answer
        val blockedQueryAaaa = buildIpv4UdpDnsQueryPacket("ads.tracker.net", qType = 28, txId = 0x5678)
        val blockedReplyAaaa = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(blockedQueryAaaa, blockedQueryAaaa.size)
        org.junit.Assert.assertNotNull(blockedReplyAaaa)
        assertEquals(2L, com.example.vpn.adaway.AdAwayTunnelDnsFilter.sessionBlockedCount.value)

        // 3. Redirected A query -> synthesized 192.168.1.50 answer
        val redirectQuery = buildIpv4UdpDnsQueryPacket("local.dev.test", qType = 1, txId = 0x2222)
        val redirectReply = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(redirectQuery, redirectQuery.size)
        org.junit.Assert.assertNotNull(redirectReply)
        redirectReply!!
        assertEquals(192, redirectReply[redirectReply.size - 4].toInt() and 0xFF)
        assertEquals(168, redirectReply[redirectReply.size - 3].toInt() and 0xFF)
        assertEquals(1, redirectReply[redirectReply.size - 2].toInt() and 0xFF)
        assertEquals(50, redirectReply[redirectReply.size - 1].toInt() and 0xFF)

        // 4. Wildcard-allowed domain -> returns null (passes through to upstream DNS) and records ALLOWED
        val allowedQuery = buildIpv4UdpDnsQueryPacket("cdn.goodservice.org", qType = 1, txId = 0x3333)
        val allowedReply = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(allowedQuery, allowedQuery.size)
        org.junit.Assert.assertNull(allowedReply)

        // 5. Non-DNS packet (UDP port 443) -> ignored instantly
        val nonDns = blockedQueryA.copyOf()
        nonDns[22] = 0x01
        nonDns[23] = 0xBB.toByte()
        org.junit.Assert.assertNull(com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(nonDns, nonDns.size))

        val logs = com.example.vpn.adaway.AdAwayTunnelDnsFilter.recentQueries.value
        assertTrue(logs.any { it.domain == "ads.tracker.net" && it.action == com.example.domain.adaway.AdAwayDnsAction.BLOCKED })
        assertTrue(logs.any { it.domain == "local.dev.test" && it.action == com.example.domain.adaway.AdAwayDnsAction.REDIRECTED })
        assertTrue(logs.any { it.domain == "cdn.goodservice.org" && it.action == com.example.domain.adaway.AdAwayDnsAction.ALLOWED })

        com.example.vpn.adaway.AdAwayTunnelDnsFilter.clearRuntimeForTest()
    }

    @Test
    fun adAwayTunnelDnsFilterLogsQueriesEvenWhenBlockingDisabled() {
        com.example.vpn.adaway.AdAwayTunnelDnsFilter.clearRuntimeForTest()
        com.example.vpn.adaway.AdAwayTunnelDnsFilter.setLoggingEnabled(true)
        assertFalse(com.example.vpn.adaway.AdAwayTunnelDnsFilter.isActive())
        assertTrue(com.example.vpn.adaway.AdAwayTunnelDnsFilter.shouldInspectDnsPackets())

        val query = buildIpv4UdpDnsQueryPacket("api.telegram.org", qType = 1, txId = 0x7777)
        val reply = com.example.vpn.adaway.AdAwayTunnelDnsFilter.tryInterceptDnsPacket(query, query.size)
        org.junit.Assert.assertNull(reply)

        val logs = com.example.vpn.adaway.AdAwayTunnelDnsFilter.recentQueries.value
        assertTrue(logs.any { it.domain == "api.telegram.org" && it.action == com.example.domain.adaway.AdAwayDnsAction.ALLOWED })

        com.example.vpn.adaway.AdAwayTunnelDnsFilter.clearRuntimeForTest()
    }

    @Test
    fun smartTunnelHealthEvaluatorDefaultTriggersProbeAfterFiveSecondsOfSilentTx() {
        val evaluator = SmartTunnelHealthEvaluator()
        var triggered = false
        for (sec in 1..5) {
            triggered = evaluator.shouldProbeTunnel(
                nowMs = 10_000L + sec * 1_000L,
                stepSec = 1,
                wsRxDeltaBytes = 0L,
                wsTxDeltaBytes = 128L,
                screenOn = true,
                justWokeUp = false,
                justResumedForeground = false,
                settledAfterConnect = true,
            )
        }
        assertTrue(triggered)
    }

    private fun buildIpv4UdpDnsQueryPacket(domain: String, qType: Int, txId: Int): ByteArray {
        val qNameBytes = java.io.ByteArrayOutputStream()
        domain.split('.').forEach { label ->
            qNameBytes.write(label.length)
            qNameBytes.write(label.toByteArray(Charsets.US_ASCII))
        }
        qNameBytes.write(0)
        val qName = qNameBytes.toByteArray()
        val dnsLen = 12 + qName.size + 4
        val udpLen = 8 + dnsLen
        val totalLen = 20 + udpLen
        val pkt = ByteArray(totalLen)
        // IPv4 header: 10.0.0.2 -> 1.1.1.1, proto UDP (17)
        pkt[0] = 0x45.toByte()
        pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[8] = 64.toByte()
        pkt[9] = 17.toByte()
        pkt[12] = 10; pkt[13] = 0; pkt[14] = 0; pkt[15] = 2
        pkt[16] = 1; pkt[17] = 1; pkt[18] = 1; pkt[19] = 1
        // UDP header: srcPort 54321 -> dstPort 53
        pkt[20] = 0xD4.toByte(); pkt[21] = 0x31.toByte()
        pkt[22] = 0x00; pkt[23] = 53.toByte()
        pkt[24] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        // DNS header: TXID, RD=1, QDCOUNT=1
        pkt[28] = ((txId ushr 8) and 0xFF).toByte()
        pkt[29] = (txId and 0xFF).toByte()
        pkt[30] = 0x01 // RD
        pkt[32] = 0x00; pkt[33] = 0x01 // QDCOUNT = 1
        System.arraycopy(qName, 0, pkt, 40, qName.size)
        val qtOff = 40 + qName.size
        pkt[qtOff] = ((qType ushr 8) and 0xFF).toByte()
        pkt[qtOff + 1] = (qType and 0xFF).toByte()
        pkt[qtOff + 2] = 0x00; pkt[qtOff + 3] = 0x01 // IN
        return pkt
    }
}
