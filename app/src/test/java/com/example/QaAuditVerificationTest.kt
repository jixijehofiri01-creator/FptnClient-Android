package com.example

import com.example.core.logging.AppLogStore
import com.example.data.repository.BackupCodec
import com.example.data.repository.BackupFormat
import com.example.domain.adaway.AdAwayDnsAction
import com.example.domain.model.FptnServer
import com.example.domain.model.GlowBarMode
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnSettings
import com.example.feature.settings.SettingsSearchIndex
import com.example.vpn.adaway.AdAwayRuntimeIndex
import com.example.vpn.adaway.AdAwayTunnelDnsFilter
import com.example.vpn.service.VpnNotificationManager
import com.example.vpn.service.VpnStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QaAuditVerificationTest {

    @Test
    fun serverNotificationTitleResolvesFlagWithoutEmojiAndStripsClutter() {
        val usPlain = FptnServer(
            id = 1L,
            profileId = 1L,
            name = "USA New York",
            host = "us.example.com",
            port = 443,
            md5Fingerprint = "abc",
        )
        assertEquals("🇺🇸", usPlain.flagEmoji)
        assertEquals("🇺🇸 USA New York", usPlain.notificationTitle)
        assertFalse(usPlain.notificationTitle.contains("FPTN", ignoreCase = true))

        val alreadyFlagged = FptnServer(
            id = 2L,
            profileId = 1L,
            name = "🇩🇪 Germany Frankfurt",
            host = "de.example.com",
            port = 443,
            md5Fingerprint = "def",
        )
        // Must not duplicate emoji if server name already starts with one
        assertEquals("🇩🇪 Germany Frankfurt", alreadyFlagged.notificationTitle)

        val unknownCountry = FptnServer(
            id = 3L,
            profileId = 1L,
            name = "Custom Node",
            host = "custom.example.com",
            port = 443,
            md5Fingerprint = "ghi",
        )
        assertEquals("🌐", unknownCountry.flagEmoji)
        assertEquals("🌐 Custom Node", unknownCountry.notificationTitle)
    }

    @Test
    fun notificationSwitchArrowTitleAndConciseReasonsAreFactual() {
        val from = FptnServer(
            id = 1L,
            profileId = 1L,
            name = "USA",
            host = "us.example.com",
            port = 443,
            md5Fingerprint = "a",
        )
        val to = FptnServer(
            id = 2L,
            profileId = 1L,
            name = "Germany",
            host = "de.example.com",
            port = 443,
            md5Fingerprint = "b",
        )
        assertEquals("🇺🇸 USA → 🇩🇪 Germany", VpnNotificationManager.formatServerSwitchArrowTitle(from, to))
        assertEquals("Зависание сигнала", VpnNotificationManager.formatConciseReason("Tunnel stall detected after 12s", isEn = false))
        assertEquals("Signal stalled", VpnNotificationManager.formatConciseReason("Зависание канала", isEn = true))
        assertEquals("Сервер не отвечает", VpnNotificationManager.formatConciseReason("Socket timeout", isEn = false))
        assertEquals("Сбой рукопожатия TLS", VpnNotificationManager.formatConciseReason("TLS handshake error", isEn = false))
        assertEquals("Потеря сигнала сети", VpnNotificationManager.formatConciseReason("Network offline", isEn = false))
    }

    @Test
    fun vpnSettingsDefaultsKeepGlowBarAndLiveActivityMinimal() {
        val defaults = VpnSettings()
        assertEquals(GlowBarMode.OFF, defaults.glowBarMode)
        assertFalse(defaults.showLiveActivityPill)
        assertFalse(defaults.showSpeedInLiveActivityPill)
        assertTrue(defaults.captivePortalBypassPromptEnabled)
    }

    @Test
    fun backupCodecV17PreservesCaptivePortalAndAllHotspotFields() {
        val original = VpnSettings(
            captivePortalBypassPromptEnabled = false,
            hotspotUseSystemConfig = false,
            hotspotCustomSsid = "MySecureVpnAP",
            hotspotCustomPassword = "StrongPassword123!",
            hotspotBand = HotspotBand.BAND_5_GHZ,
            hotspotSecurity = HotspotSecurity.WPA3,
            hotspotManualInterfaces = setOf("wlan2", "ap0"),
            glowBarMode = GlowBarMode.OFF,
            showLiveActivityPill = true,
            showSpeedInLiveActivityPill = false,
        )
        val profiles = listOf(
            TokenProfile(
                id = 1L,
                name = "Primary",
                rawToken = "fptn://test",
                serviceName = "PrimaryService",
                username = "user",
                password = "pw",
                enabled = true,
            ),
        )
        // Default unencrypted export MUST redact plaintext tokens and hotspot password
        val redactedJson = BackupCodec.encode(profiles, original)
        val redactedObj = org.json.JSONObject(redactedJson)
        assertEquals(18, redactedObj.getInt("schema_version"))
        assertTrue(redactedObj.getBoolean("secrets_redacted"))
        assertFalse(redactedJson.contains("fptn://test"))
        assertFalse(redactedJson.contains("StrongPassword123!"))

        val decodedRedacted = BackupCodec.decode(redactedJson).getOrThrow()
        assertTrue(decodedRedacted.profiles.isEmpty())
        assertEquals("", decodedRedacted.settings.hotspotCustomPassword)
        assertEquals(false, decodedRedacted.settings.captivePortalBypassPromptEnabled)
        assertEquals(false, decodedRedacted.settings.hotspotUseSystemConfig)
        assertEquals("MySecureVpnAP", decodedRedacted.settings.hotspotCustomSsid)
        assertEquals(HotspotBand.BAND_5_GHZ, decodedRedacted.settings.hotspotBand)
        assertEquals(HotspotSecurity.WPA3, decodedRedacted.settings.hotspotSecurity)
        assertEquals(setOf("wlan2", "ap0"), decodedRedacted.settings.hotspotManualInterfaces)
        assertEquals(GlowBarMode.OFF, decodedRedacted.settings.glowBarMode)
        assertTrue(decodedRedacted.settings.showLiveActivityPill)
        assertFalse(decodedRedacted.settings.showSpeedInLiveActivityPill)

        // Password-encrypted AES-256-GCM export hides secrets in ciphertext and restores everything
        val encrypted = BackupCodec.encodeEncrypted(profiles, original, passphrase = "AuditPass!2026")
        assertTrue(BackupCodec.isEncryptedBackup(encrypted))
        assertFalse(encrypted.contains("fptn://test"))
        assertFalse(encrypted.contains("StrongPassword123!"))
        assertTrue(BackupCodec.decode(encrypted, passphrase = null).isFailure)
        assertTrue(BackupCodec.decode(encrypted, passphrase = "WrongPassword").isFailure)

        val decodedEncrypted = BackupCodec.decode(encrypted, passphrase = "AuditPass!2026").getOrThrow()
        assertEquals(BackupFormat.ENCRYPTED_FULL, decodedEncrypted.detectedFormat)
        assertEquals(1, decodedEncrypted.profiles.size)
        assertEquals("fptn://test", decodedEncrypted.profiles.first().rawToken)
        assertEquals("StrongPassword123!", decodedEncrypted.settings.hotspotCustomPassword)
    }

    @Test
    fun settingsSearchIndexFindsCaptivePortalInRussianAndEnglish() {
        val ruMatches = SettingsSearchIndex.search("открытый wi-fi")
        assertTrue(ruMatches.any { it.id == "stability_captive_portal" })

        val hotelMatches = SettingsSearchIndex.search("отель")
        assertTrue(hotelMatches.any { it.id == "stability_captive_portal" })

        val enMatches = SettingsSearchIndex.search("captive portal")
        assertTrue(enMatches.any { it.id == "stability_captive_portal" })
    }

    @Test
    fun adAwayFilterIsIdleByDefaultAndSyncsBufferedQueriesOnDemand() {
        AdAwayTunnelDnsFilter.clearRuntimeForTest()
        assertFalse("AdAway must NOT inspect packets when disabled & logging off", AdAwayTunnelDnsFilter.shouldInspectDnsPackets())

        // Simulate active blocking with > 12 distinct TLS SNI domains while no UI subscriber is attached
        AdAwayTunnelDnsFilter.installIndex(
            index = AdAwayRuntimeIndex(
                blockedHosts = setOf("ad15.example.net"),
                allowExact = emptySet(),
                allowRegexes = emptyList(),
                redirects = emptyMap(),
            ),
            enabled = true,
            loggingEnabled = true,
        )
        val tcpPkt = ByteArray(40).apply {
            this[0] = 0x45.toByte()
            this[3] = 40.toByte()
            this[8] = 64.toByte()
            this[9] = 6.toByte()
            this[12] = 10; this[13] = 0; this[14] = 0; this[15] = 2
            this[16] = 1; this[17] = 1; this[18] = 1; this[19] = 1
            this[20] = 0xC0.toByte(); this[21] = 0x01
            this[22] = 0x01; this[23] = 0xBB.toByte()
            this[32] = 0x50.toByte()
            this[33] = 0x18.toByte()
        }
        for (i in 1..16) {
            AdAwayTunnelDnsFilter.tryInterceptTlsSniPacket("domain$i.example.net", tcpPkt, tcpPkt.size)
        }
        val rst = AdAwayTunnelDnsFilter.tryInterceptTlsSniPacket("ad15.example.net", tcpPkt, tcpPkt.size)
        assertNotNull(rst)

        // Unobserved flow avoids per-packet copying past 12 entries until UI explicitly syncs
        assertTrue(AdAwayTunnelDnsFilter.recentQueries.value.size <= 12)
        val synced = AdAwayTunnelDnsFilter.syncRecentQueriesSnapshot()
        assertEquals(17, synced.size)
        assertTrue(synced.any { it.domain == "ad15.example.net" && it.action == AdAwayDnsAction.BLOCKED })

        AdAwayTunnelDnsFilter.clearRuntimeForTest()
    }

    @Test
    fun vpnStateHolderActiveSessionTracksConnectedAndInFlightStates() {
        val server = FptnServer(
            id = 99L,
            profileId = 1L,
            name = "Germany",
            host = "de.example.com",
            port = 443,
            md5Fingerprint = "xyz",
        )
        VpnStateHolder.updateState(VpnConnectionState.Disconnected)
        assertFalse(VpnStateHolder.isActiveSession)

        VpnStateHolder.updateState(VpnConnectionState.Connecting(server))
        assertTrue(VpnStateHolder.isActiveSession)

        VpnStateHolder.updateState(
            VpnConnectionState.Connected(
                server = server,
                isRootMode = false,
                assignedIp = "10.10.0.2",
                dnsServer = "1.1.1.1",
                connectedAtMillis = 1_000L,
            ),
        )
        assertTrue(VpnStateHolder.isActiveSession)

        VpnStateHolder.updateState(VpnConnectionState.Disconnected)
        assertFalse(VpnStateHolder.isActiveSession)
    }

    @Test
    fun appLogStoreSuppressesBackgroundDebugLogcatWhileKeepingDiagnosticRing() {
        AppLogStore.clear()
        assertFalse(AppLogStore.shouldEmitDebugLogcat())
        AppLogStore.debug("BgTest", "diagnostic background trace")
        AppLogStore.info("BgTest", "important session event")
        // Flow stays idle when unobserved, while explicit diagnostic sync still captures both entries
        assertTrue(AppLogStore.logs.value.isEmpty())
        val snapshot = AppLogStore.syncLogsSnapshot()
        assertTrue(snapshot.any { it.message == "diagnostic background trace" })
        assertTrue(snapshot.any { it.message == "important session event" })
        AppLogStore.clear()
    }
}
