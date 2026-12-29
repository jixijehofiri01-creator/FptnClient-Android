package com.example

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.core.performance.AdaptiveBoostTier
import com.example.data.repository.BackupCodec
import com.example.domain.model.NetworkPresetCodec
import com.example.domain.model.VpnSettings
import com.example.domain.root.SafeRootRulePlanner
import com.example.feature.easteregg.EntityKind
import com.example.feature.easteregg.GameEvent
import com.example.feature.easteregg.GamePhase
import com.example.feature.easteregg.InterceptionCause
import com.example.feature.easteregg.PacketEscapeEngine
import com.example.feature.easteregg.RouteEntity
import com.example.feature.easteregg.RouteStage
import com.example.vpn.dns.TunnelDohResolver
import com.example.vpn.hotspot.HotspotDownstreamInterface
import com.example.vpn.hotspot.VpnHotspotRoutingPlanner
import com.example.vpn.root.AdaptiveRootBoostController
import com.example.vpn.tunnel.FptnProtocolClient
import com.example.vpn.tunnel.MultiServerTunnelManager
import com.example.vpn.tunnel.TunPacketLoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RootBoostAndMiniGameTest {

    @Test
    fun `adaptive root boost yields dynamically on thermal moderate event and recovers when cool`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val pipe = ParcelFileDescriptor.createPipe()
        val loop = TunPacketLoop(
            tunInterface = pipe[0],
            onOutboundPacket = { _, _ -> },
            onStopped = {},
        )

        try {
            AdaptiveRootBoostController.start(
                scope = scope,
                context = context,
                tunInterfaceName = "fptn0",
                tunLoop = loop,
                enabled = true,
            )

            // Cool state: should not stay INACTIVE.
            AdaptiveRootBoostController.reevaluateHeadroom(
                context = context,
                thermalStatusOverride = PowerManager.THERMAL_STATUS_NONE,
                reason = "test_cool",
            )
            assertTrue(AdaptiveRootBoostController.activeTier.value != AdaptiveBoostTier.INACTIVE)

            // Heavy game warms device to MODERATE -> must immediately yield to games.
            AdaptiveRootBoostController.reevaluateHeadroom(
                context = context,
                thermalStatusOverride = PowerManager.THERMAL_STATUS_MODERATE,
                reason = "test_warm",
            )
            assertEquals(AdaptiveBoostTier.YIELD_TO_GAMES, AdaptiveRootBoostController.activeTier.value)

            // Stop cleans up and resets to INACTIVE; further events must be ignored.
            AdaptiveRootBoostController.stop()
            assertEquals(AdaptiveBoostTier.INACTIVE, AdaptiveRootBoostController.activeTier.value)

            AdaptiveRootBoostController.reevaluateHeadroom(
                context = context,
                thermalStatusOverride = PowerManager.THERMAL_STATUS_NONE,
                reason = "test_after_stop",
            )
            assertEquals(AdaptiveBoostTier.INACTIVE, AdaptiveRootBoostController.activeTier.value)
        } finally {
            AdaptiveRootBoostController.stop()
            scope.cancel()
            runCatching { pipe[0].close() }
            runCatching { pipe[1].close() }
        }
    }

    @Test
    fun `packet escape engine supports sni cloak phase-through, shield absorption, and lore causes`() {
        val engine = PacketEscapeEngine(initialBest = 100)
        assertEquals(GamePhase.BRIEFING, engine.phase.value)

        engine.startNewRun()
        assertEquals(GamePhase.RUNNING, engine.phase.value)
        assertEquals(RouteStage.GATEWAY, engine.stage.value)

        val events = mutableListOf<GameEvent>()

        // Collect 3 SNI keys to charge SNI Cloak.
        repeat(PacketEscapeEngine.CLOAK_REQUIRED_KEYS) {
            engine.entities.add(
                RouteEntity(
                    xNorm = engine.playerXNorm.floatValue,
                    yNorm = PacketEscapeEngine.PLAYER_Y,
                    kind = EntityKind.SNI_KEY,
                ),
            )
            engine.step(0.016f, events::add) {}
        }
        assertTrue(engine.isCloakReady)
        assertTrue(engine.activateSniCloak(events::add))
        assertTrue(engine.isCloakActive)

        // While SNI Cloak is active, colliding with a DPI gate awards bonus points instead of ending the run.
        val scoreBeforeBypass = engine.score.intValue
        engine.entities.add(
            RouteEntity(
                xNorm = engine.playerXNorm.floatValue,
                yNorm = PacketEscapeEngine.PLAYER_Y,
                kind = EntityKind.DPI_GATE,
            ),
        )
        engine.step(0.016f, events::add) {}
        assertEquals(GamePhase.RUNNING, engine.phase.value)
        assertTrue(engine.score.intValue >= scoreBeforeBypass + 25)
        assertTrue(GameEvent.CLOAK_BYPASS in events)

        // Expire cloak, pick up shield, absorb one RST scanner hit cleanly.
        engine.cloakRemainingSec.floatValue = 0f
        engine.hasShield.value = true
        engine.entities.add(
            RouteEntity(
                xNorm = engine.playerXNorm.floatValue,
                yNorm = PacketEscapeEngine.PLAYER_Y,
                kind = EntityKind.RST_SCANNER,
            ),
        )
        engine.step(0.016f, events::add) {}
        assertEquals(GamePhase.RUNNING, engine.phase.value)
        assertFalse(engine.hasShield.value)
        assertTrue(engine.invulnerableSec.floatValue > 0f)

        // After invulnerability ends, RST scanner intercepts and records the exact lore cause.
        engine.invulnerableSec.floatValue = 0f
        engine.entities.add(
            RouteEntity(
                xNorm = engine.playerXNorm.floatValue,
                yNorm = PacketEscapeEngine.PLAYER_Y,
                kind = EntityKind.RST_SCANNER,
            ),
        )
        engine.step(0.016f, events::add) {}
        assertEquals(GamePhase.INTERCEPTED, engine.phase.value)
        assertEquals(InterceptionCause.RST_SCANNER, engine.interceptionCause.value)
    }

    @Test
    fun `tcp rst synthesis follows rfc 793 seq and ack numbers for established and syn packets`() {
        // Build an IPv4 TCP established packet (ACK flag = 0x10) with 12 bytes of payload.
        val payloadLen = 12
        val totalLen = 20 + 20 + payloadLen
        val established = ByteArray(totalLen)
        established[0] = 0x45.toByte()
        established[2] = ((totalLen ushr 8) and 0xFF).toByte()
        established[3] = (totalLen and 0xFF).toByte()
        established[8] = 64.toByte()
        established[9] = 6.toByte() // TCP
        established[12] = 10; established[13] = 10; established[14] = 0; established[15] = 2
        established[16] = 93; established[17] = 184.toByte(); established[18] = 216.toByte(); established[19] = 34
        // srcPort=54321, dstPort=443
        established[20] = (54321 ushr 8).toByte(); established[21] = (54321 and 0xFF).toByte()
        established[22] = (443 ushr 8).toByte(); established[23] = (443 and 0xFF).toByte()
        // SEQ = 0x11223344
        established[24] = 0x11; established[25] = 0x22; established[26] = 0x33; established[27] = 0x44
        // ACK = 0x55667788
        established[28] = 0x55; established[29] = 0x66; established[30] = 0x77; established[31] = 0x88.toByte()
        established[32] = 0x50.toByte() // data offset = 20 bytes
        established[33] = 0x18.toByte() // PSH + ACK

        val rstEst = TunnelDohResolver.trySynthesizeIpv4TcpRst(established, totalLen)
        assertNotNull(rstEst)
        rstEst!!
        val respSeq = ((rstEst[24].toLong() and 0xFF) shl 24) or
            ((rstEst[25].toLong() and 0xFF) shl 16) or
            ((rstEst[26].toLong() and 0xFF) shl 8) or
            (rstEst[27].toLong() and 0xFF)
        val respAck = ((rstEst[28].toLong() and 0xFF) shl 24) or
            ((rstEst[29].toLong() and 0xFF) shl 16) or
            ((rstEst[30].toLong() and 0xFF) shl 8) or
            (rstEst[31].toLong() and 0xFF)
        assertEquals(0x55667788L, respSeq)
        assertEquals(0x11223344L + payloadLen.toLong(), respAck)
        assertEquals(0x14, rstEst[33].toInt() and 0xFF) // RST + ACK

        // Pure SYN packet (no ACK flag, 0 payload) -> SEQ must be 0, ACK = origSeq + 1.
        val syn = ByteArray(40)
        syn[0] = 0x45.toByte()
        syn[2] = 0; syn[3] = 40
        syn[8] = 64; syn[9] = 6
        syn[12] = 10; syn[13] = 10; syn[14] = 0; syn[15] = 2
        syn[16] = 1; syn[17] = 1; syn[18] = 1; syn[19] = 1
        syn[20] = 0x10; syn[21] = 0x00; syn[22] = 0x01; syn[23] = 0xBB.toByte()
        syn[24] = 0x00; syn[25] = 0x00; syn[26] = 0x01; syn[27] = 0x00
        syn[32] = 0x50.toByte()
        syn[33] = 0x02.toByte() // SYN
        val rstSyn = TunnelDohResolver.trySynthesizeIpv4TcpRst(syn, 40)
        assertNotNull(rstSyn)
        rstSyn!!
        val synRespSeq = ((rstSyn[24].toLong() and 0xFF) shl 24) or
            ((rstSyn[25].toLong() and 0xFF) shl 16) or
            ((rstSyn[26].toLong() and 0xFF) shl 8) or
            (rstSyn[27].toLong() and 0xFF)
        val synRespAck = ((rstSyn[28].toLong() and 0xFF) shl 24) or
            ((rstSyn[29].toLong() and 0xFF) shl 16) or
            ((rstSyn[30].toLong() and 0xFF) shl 8) or
            (rstSyn[31].toLong() and 0xFF)
        assertEquals(0L, synRespSeq)
        assertEquals(0x101L, synRespAck)
    }

    @Test
    fun `safe root rule planner blocks public ipv6 leaks when ipv6 disabled and loops ip rule cleanup`() {
        val applyCmds = SafeRootRulePlanner.buildApplyCommands(
            appUid = 10250,
            vpnServerIpv4 = "198.51.100.10",
            tunInterfaceName = "fptn0",
            clientTunIpv4 = "10.10.0.2",
            dnsServerIpv4 = "10.10.0.1",
            smartRfEnabled = true,
            allowIpv6 = false,
            dnsRedirectEnabled = true,
        )
        assertTrue(applyCmds.any { it.contains("ip6tables") && it.contains("2000::/3") && it.contains("REJECT") })

        val cleanupCmds = SafeRootRulePlanner.buildRulesOnlyCleanupCommands()
        assertTrue(cleanupCmds.any { it.startsWith("while ip rule del fwmark") && it.contains("table ${SafeRootRulePlanner.ROUTING_TABLE_ID}") })
        assertTrue(cleanupCmds.any { it.startsWith("while ip rule del pref ${SafeRootRulePlanner.SELF_UID_RULE_PREF}") })
    }

    @Test
    fun `hotspot planner scopes ttl mangle to upstream and restores tether offload on stop`() {
        val apply = VpnHotspotRoutingPlanner.buildStartCommands(
            downstreamInterfaces = listOf(HotspotDownstreamInterface(name = "wlan2", subnetCidr = "192.168.43.0/24")),
            upstreamInterface = "fptn0",
            upstreamTable = "198",
            bypassCarrierTtl = true,
            ttlValue = 64,
            killSwitchEnabled = true,
        )
        assertTrue(apply.any { it.contains("-A ${VpnHotspotRoutingPlanner.CHAIN_TTL} -o fptn0 -j TTL --ttl-set 64") })
        assertTrue(apply.any { it.contains("-A ${VpnHotspotRoutingPlanner.CHAIN_TTL} -o fptn0 -j HL --hl-set 64") })

        val stop = VpnHotspotRoutingPlanner.buildStopCommands()
        assertTrue(stop.any { it.contains("settings put global tether_offload_disabled 0") })
    }

    @Test
    fun `protobuf packet decoder rejects malformed frames and flow key separates overlapping bit patterns`() {
        val malformed = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x01)
        assertEquals(0, FptnProtocolClient.decodeProtobufIpPacket(malformed).size)

        // Two IPv4 flows whose dstPort low byte and dstIp first octet would have collided under naive XOR shift.
        fun ipv4Tcp(dstFirstOctet: Int, dstPort: Int): ByteArray = ByteArray(40).apply {
            this[0] = 0x45.toByte()
            this[9] = 6.toByte()
            this[16] = dstFirstOctet.toByte(); this[17] = 2; this[18] = 3; this[19] = 4
            this[20] = 0x10; this[21] = 0x20
            this[22] = ((dstPort ushr 8) and 0xFF).toByte()
            this[23] = (dstPort and 0xFF).toByte()
        }
        val k1 = MultiServerTunnelManager.computeFlowKey(ipv4Tcp(0x10, 0x0100), 40, 4)
        val k2 = MultiServerTunnelManager.computeFlowKey(ipv4Tcp(0x11, 0x0101), 40, 4)
        assertNotEquals(0L, k1)
        assertNotEquals(0L, k2)
        assertNotEquals(k1, k2)

        // IPv6 packet with an 8-byte Hop-by-Hop (0) extension header before TCP (6).
        val ipv6WithExt = ByteArray(40 + 8 + 20)
        ipv6WithExt[0] = 0x60.toByte()
        ipv6WithExt[6] = 0.toByte() // Hop-by-Hop extension header
        ipv6WithExt[39] = 1.toByte()
        ipv6WithExt[40] = 6.toByte() // Next header = TCP
        ipv6WithExt[41] = 0.toByte() // Ext len = (0 + 1) * 8 = 8 bytes
        ipv6WithExt[48] = 0x12; ipv6WithExt[49] = 0x34 // srcPort
        ipv6WithExt[50] = 0x01; ipv6WithExt[51] = 0xBB.toByte() // dstPort 443
        val v6Key = MultiServerTunnelManager.computeFlowKey(ipv6WithExt, ipv6WithExt.size, 6)
        assertNotEquals(0L, v6Key)
    }

    @Test
    fun `backup codec decode preserves existing fork settings when importing official json`() {
        val base = VpnSettings(
            enableHaptics = false,
            customSni = "preserved.example.org",
            hotspotTtlValue = 65,
        )
        val officialJson = """{"format":"fptn_official_compatible","tokens":[],"sni_host":"official.example.com"}"""
        val decoded = BackupCodec.decode(officialJson, baseSettings = base).getOrThrow()
        assertFalse("Existing haptics setting must be preserved when importing official backup", decoded.settings.enableHaptics)
        assertEquals(65, decoded.settings.hotspotTtlValue)
        assertEquals("official.example.com", decoded.settings.customSni)
    }

    @Test
    fun `network preset codec preserves 2g preset timeouts without clipping`() {
        val defaults = VpnSettings.DEFAULT_NETWORK_PRESETS
        val encoded = NetworkPresetCodec.encode(defaults)
        val decoded = NetworkPresetCodec.decode(encoded)
        assertNotNull(decoded)
        val weak2g = decoded!!.first { it.id == VpnSettings.PRESET_ULTRA_SLOW_2G_ID }
        assertEquals(25, weak2g.handshakeTimeoutSec)
        assertEquals(35, weak2g.wsOpenTimeoutSec)
        assertTrue(weak2g.watchdogStallSec >= weak2g.watchdogProbeSec + 2)
    }
}
