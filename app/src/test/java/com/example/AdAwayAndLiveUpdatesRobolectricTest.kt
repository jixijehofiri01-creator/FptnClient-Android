package com.example

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.core.haptics.HapticEngine
import com.example.core.ui.theme.FptnTheme
import com.example.domain.adaway.AdAwayBlockingMode
import com.example.domain.adaway.AdAwayListType
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.model.ThemeMode
import com.example.feature.adaway.AdAwaySettingsScreen
import com.example.vpn.adaway.AdAwayTunnelDnsFilter
import com.example.vpn.adaway.RootAdAwayManager
import com.example.vpn.service.VpnNotificationManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdAwayAndLiveUpdatesRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun android16LiveUpdatesChannelAndNotificationBuildCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = VpnNotificationManager(
            context = context,
            statusChannelId = "fptn_vpn_status",
            alertChannelId = "fptn_vpn_alerts",
            alertNotificationId = 2002,
        )
        manager.ensureChannels()

        val nm = context.getSystemService(NotificationManager::class.java)
        val liveChannel = nm.getNotificationChannel("fptn_vpn_status_live_v1")
        assertNotNull(liveChannel)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, liveChannel.importance)

        val notif = manager.buildStatusNotification(
            title = "FPTN • Frankfurt",
            subtitle = "↓ 2.4 МБ/с  ↑ 410 КБ/с",
            shortCriticalText = "↓2.4M",
            allowLiveActivityPill = true,
            displayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        )
        assertNotNull(notif)
        assertEquals("fptn_vpn_status_live_v1", notif.channelId)

        // When user disables Live Activity toggle -> falls back to standard low-importance status channel
        val disabledPillNotif = manager.buildStatusNotification(
            title = "FPTN • Frankfurt",
            subtitle = "↓ 2.4 МБ/с  ↑ 410 КБ/с",
            shortCriticalText = "↓2.4M",
            allowLiveActivityPill = false,
            displayMode = NotificationDisplayMode.FULL_WITH_SPEED,
        )
        assertEquals("fptn_vpn_status", disabledPillNotif.channelId)

        // During cellular OR VoIP calls (Telegram/WhatsApp) -> Live Activity MUST automatically hide!
        val audioManager = context.getSystemService(AudioManager::class.java)
        try {
            audioManager.mode = AudioManager.MODE_IN_CALL
            assertTrue(manager.isActiveCallInProgress())
            val duringCellularCall = manager.buildStatusNotification(
                title = "FPTN • Frankfurt",
                subtitle = "↓ 2.4 МБ/с  ↑ 410 КБ/с",
                shortCriticalText = "↓2.4M",
                allowLiveActivityPill = true,
                displayMode = NotificationDisplayMode.FULL_WITH_SPEED,
            )
            assertEquals("fptn_vpn_status", duringCellularCall.channelId)

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            assertTrue(manager.isActiveCallInProgress())
            val duringVoipCall = manager.buildStatusNotification(
                title = "FPTN • Frankfurt",
                subtitle = "↓ 2.4 МБ/с  ↑ 410 КБ/с",
                shortCriticalText = "↓2.4M",
                allowLiveActivityPill = true,
                displayMode = NotificationDisplayMode.FULL_WITH_SPEED,
            )
            assertEquals("fptn_vpn_status", duringVoipCall.channelId)
        } finally {
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        assertFalse(manager.isActiveCallInProgress())

        // Live Activity pill: short server name by default (showSpeed = false), opt-in localized speed when showSpeed = true
        assertEquals(
            "Сеть",
            VpnNotificationManager.formatSmartLivePill(0L, 0L, 0L, "DE", 45, isReconnecting = true, isRussian = true, serverName = "Germany 3"),
        )
        assertEquals(
            "Ожид.",
            VpnNotificationManager.formatSmartLivePill(0L, 0L, 0L, "DE", 45, isWaitingForNetwork = true, isRussian = true, serverName = "Germany 3"),
        )
        // Default (showSpeed = false): always shows short <= 7-char server name even during active transfer
        assertEquals(
            "Germany",
            VpnNotificationManager.formatSmartLivePill(2_621_440L, 128_000L, 10L, "DE", 45, isRussian = true, serverName = "Germany 3", showSpeed = false),
        )
        assertEquals(
            "Nether…",
            VpnNotificationManager.formatSmartLivePill(2_621_440L, 128_000L, 10L, "NL", 45, isRussian = true, serverName = "Netherlands (Fast)", showSpeed = false),
        )
        assertEquals(
            "NL-1",
            VpnNotificationManager.formatSmartLivePill(0L, 0L, 0L, "NL", 45, isRussian = true, serverName = "NL-1", showSpeed = false),
        )
        val fallbackCountryPill = VpnNotificationManager.formatSmartLivePill(4_096L, 512L, 42L, "DE", 45, isRussian = true, serverName = null, showSpeed = false)
        assertEquals("DE", fallbackCountryPill)
        assertFalse("Live Activity pill must not contain shield emoji", fallbackCountryPill.contains("🛡"))
        assertEquals(
            "VPN",
            VpnNotificationManager.formatSmartLivePill(0L, 0L, 0L, null, 45, isRussian = true, serverName = null, showSpeed = false),
        )
        // Opt-in speed mode (showSpeed = true): shows explicit localized speed when >= 16 KB/s, else short server name
        assertEquals(
            "2.5 МБ",
            VpnNotificationManager.formatSmartLivePill(2_621_440L, 128_000L, 10L, "DE", 45, isRussian = true, serverName = "Germany 3", showSpeed = true),
        )
        assertEquals(
            "1.0 MB",
            VpnNotificationManager.formatSmartLivePill(16_384L, 1_048_576L, 10L, "DE", 45, isRussian = false, serverName = "Germany 3", showSpeed = true),
        )
        assertEquals(
            "320 КБ",
            VpnNotificationManager.formatSmartLivePill(327_680L, 1_024L, 10L, "DE", 45, isRussian = true, serverName = "Germany 3", showSpeed = true),
        )
        assertEquals(
            "Germany",
            VpnNotificationManager.formatSmartLivePill(4_096L, 512L, 42L, "DE", 45, isRussian = true, serverName = "Germany 3", showSpeed = true),
        )
    }

    @Test
    fun rootRulePlannerBlocksIpv6DnsLeaksAndCapturesIpv4DotBeforeUid0() {
        val cmds = com.example.domain.root.SafeRootRulePlanner.buildApplyCommands(
            appUid = 10420,
            vpnServerIpv4 = "198.51.100.10",
            dnsServerIpv4 = "1.1.1.1",
            smartRfEnabled = true,
            dnsRedirectEnabled = true,
            allowIpv6 = false,
            blockDotTcp853 = true,
        )
        assertEquals(
            emptyList<String>(),
            com.example.domain.root.SafeRootRulePlanner.validateSafety(cmds),
        )
        val dotMarkIdx = cmds.indexOfFirst {
            it.contains("-A ${com.example.domain.root.SafeRootRulePlanner.CHAIN_OUTPUT} -p tcp --dport 853 -j MARK")
        }
        val uid0Idx = cmds.indexOfFirst {
            it.contains("-A ${com.example.domain.root.SafeRootRulePlanner.CHAIN_OUTPUT} -m owner --uid-owner 0 -j RETURN")
        }
        assertTrue("IPv4 TCP:853 must be marked before UID 0 bypass", dotMarkIdx in 0 until uid0Idx)
        assertTrue(
            "Isolated ip6tables DNS guard must block IPv6 UDP:53 when allowIpv6=false",
            cmds.any { it.contains("ip6tables") && it.contains(com.example.domain.root.SafeRootRulePlanner.CHAIN_DNS_GUARD) && it.contains("--dport 53") },
        )
        assertTrue(
            "Isolated ip6tables DNS guard must block IPv6 TCP:853 when blockDotTcp853=true",
            cmds.any { it.contains("ip6tables") && it.contains(com.example.domain.root.SafeRootRulePlanner.CHAIN_DNS_GUARD) && it.contains("--dport 853") },
        )

        val cleanup = com.example.domain.root.SafeRootRulePlanner.buildCleanupCommands()
        assertEquals(
            emptyList<String>(),
            com.example.domain.root.SafeRootRulePlanner.validateSafety(cleanup),
        )
        assertTrue(
            cleanup.any { it.contains("ip6tables") && it.contains("-X ${com.example.domain.root.SafeRootRulePlanner.CHAIN_DNS_GUARD}") },
        )
    }

    @Test
    fun adAwayTlsSniInterceptorLogsAndBlocksDoHResistantDomains() {
        AdAwayTunnelDnsFilter.clearRuntimeForTest()
        AdAwayTunnelDnsFilter.installIndex(
            index = com.example.vpn.adaway.AdAwayRuntimeIndex(
                blockedHosts = setOf("ads.doubleclick.net"),
                allowExact = emptySet(),
                allowRegexes = emptyList(),
                redirects = emptyMap(),
            ),
            enabled = true,
            loggingEnabled = true,
        )
        // Minimal valid IPv4 + TCP SYN/PSH packet header (40 bytes)
        val tcpPkt = ByteArray(40)
        tcpPkt[0] = 0x45.toByte()
        tcpPkt[3] = 40.toByte()
        tcpPkt[8] = 64.toByte()
        tcpPkt[9] = 6.toByte() // TCP
        tcpPkt[12] = 10; tcpPkt[13] = 10; tcpPkt[14] = 0; tcpPkt[15] = 1
        tcpPkt[16] = 142.toByte(); tcpPkt[17] = 250.toByte(); tcpPkt[18] = 74; tcpPkt[19] = 14
        tcpPkt[20] = 0xC0.toByte(); tcpPkt[21] = 0x01 // srcPort
        tcpPkt[22] = 0x01; tcpPkt[23] = 0xBB.toByte() // dstPort 443
        tcpPkt[32] = 0x50.toByte() // data offset 20 bytes
        tcpPkt[33] = 0x18.toByte() // PSH+ACK

        val allowedReply = AdAwayTunnelDnsFilter.tryInterceptTlsSniPacket("example.com", tcpPkt, tcpPkt.size)
        assertEquals(null, allowedReply)
        assertTrue(AdAwayTunnelDnsFilter.recentQueries.value.any { it.domain == "example.com" && it.qType == AdAwayTunnelDnsFilter.QTYPE_TLS_SNI })

        val blockedReply = AdAwayTunnelDnsFilter.tryInterceptTlsSniPacket("ads.doubleclick.net", tcpPkt, tcpPkt.size)
        assertNotNull("Blocked TLS SNI domain must synthesize TCP RST", blockedReply)
        assertEquals(1L, AdAwayTunnelDnsFilter.sessionBlockedCount.value)
        assertTrue(
            AdAwayTunnelDnsFilter.recentQueries.value.any {
                it.domain == "ads.doubleclick.net" && it.action == com.example.domain.adaway.AdAwayDnsAction.BLOCKED
            },
        )
    }

    @Test
    fun adAwayWorksWithoutRootInVpnTunnelModeAndSupportsQuickLogActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AdAwayTunnelDnsFilter.clearRuntimeForTest()
        runBlocking {
            RootAdAwayManager.initialize(context)
            RootAdAwayManager.updateBlockingMode(context, AdAwayBlockingMode.VPN_TUNNEL)
            val addRes = RootAdAwayManager.addUserRule(
                context = context,
                rawHost = "tracker.example.org",
                type = AdAwayListType.BLOCKED,
            )
            assertTrue(addRes.isSuccess)

            // Sync & apply MUST succeed without Root in VPN_TUNNEL mode!
            val applyRes = RootAdAwayManager.syncAndApply(context)
            assertTrue(applyRes.isSuccess)
            assertTrue(AdAwayTunnelDnsFilter.isActive())
            assertTrue(RootAdAwayManager.uiState.value.isVpnFilterActive)
            assertTrue(RootAdAwayManager.uiState.value.isApplied)

            // Quick 1-tap allow overrides blocked host immediately
            val allowRes = RootAdAwayManager.quickAllowDomainFromLog(context, "tracker.example.org")
            assertTrue(allowRes.isSuccess)
            assertTrue(
                RootAdAwayManager.uiState.value.config.userRules.any {
                    it.host == "tracker.example.org" && it.type == AdAwayListType.ALLOWED
                },
            )

            // Clean disable without Root error
            val disableRes = RootAdAwayManager.disableBlocking(context)
            assertTrue(disableRes.isSuccess)
            assertFalse(AdAwayTunnelDnsFilter.isActive())
        }
    }

    @Test
    fun adAwayUnifiedScreenRendersModesAndAllFourTabs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AdAwayTunnelDnsFilter.clearRuntimeForTest()
        runBlocking {
            RootAdAwayManager.initialize(context)
            RootAdAwayManager.updateBlockingMode(context, AdAwayBlockingMode.AUTO)
            RootAdAwayManager.addUserRule(context, "ads.sample.org", AdAwayListType.BLOCKED)
            RootAdAwayManager.syncAndApply(context)
        }

        composeRule.setContent {
            FptnTheme(themeMode = ThemeMode.DARK) {
                AdAwaySettingsScreen(
                    isRootAvailable = false,
                    isRootActionBusy = false,
                    hapticEngine = HapticEngine(context),
                    onVerifyRootLive = {},
                    onNavigateBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("adaway_mode_auto").assertIsDisplayed()
        composeRule.onNodeWithTag("adaway_mode_vpn_tunnel").assertIsDisplayed()
        composeRule.onNodeWithTag("adaway_mode_root_hosts").assertIsDisplayed()
        composeRule.onNodeWithTag("adaway_sync_apply_button").assertIsDisplayed()
        composeRule.onNodeWithTag("adaway_revert_button").assertIsDisplayed()

        // Scroll to segmented tabs in LazyColumn and verify Lists, DNS Log, Options, and Attribution banner
        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_section_tabs")
        composeRule.onNodeWithTag("adaway_tab_1").performClick()
        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_rules_controls")
        composeRule.onNodeWithTag("adaway_add_rule_button").assertIsDisplayed()

        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_section_tabs")
        composeRule.onNodeWithTag("adaway_tab_2").performClick()

        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_section_tabs")
        composeRule.onNodeWithTag("adaway_tab_3").performClick()
        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_options_panel")
        composeRule.onNodeWithTag("adaway_dns_log_switch").assertExists()
        composeRule.onNodeWithTag("adaway_ipv6_switch").assertExists()

        composeRule.onNodeWithTag("adaway_lazy_column").performScrollToKey("adaway_attribution_card")
        composeRule.onNodeWithTag("adaway_attribution_card").assertIsDisplayed()
    }
}
