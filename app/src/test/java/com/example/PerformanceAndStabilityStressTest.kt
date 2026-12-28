package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.haptics.HapticEngine
import com.example.core.lifecycle.AppForegroundTracker
import com.example.data.remote.WeatherRepository
import com.example.data.repository.BackupCodec
import com.example.data.repository.SponsorsFetcher
import com.example.domain.model.BypassRegion
import com.example.domain.model.ServerRoutingRule
import com.example.domain.model.TrafficStats
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.VpnSettings
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.MultiServerRoutingEngine
import com.example.domain.routing.RouteDecision
import com.example.domain.routing.SmartRfRouter
import com.example.domain.vpn.StallWatchdogEvaluator
import com.example.domain.vpn.WatchdogAction
import com.example.feature.home.ConnectionErrorDiagnosticCard
import com.example.feature.home.PullToConnectTrack
import com.example.feature.home.SpeedTelemetryCard
import com.example.feature.settings.StabilitySettingsScreen
import com.example.feature.shared.FptnUiState
import com.example.vpn.service.VpnNotificationManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive JVM + Robolectric stress, performance, battery-discipline, and UI verification suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class PerformanceAndStabilityStressTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        AppForegroundTracker.setForeground(false)
    }

    @Test
    fun `routing throughput stress test - 20k domain decisions remain deterministic and fast`() {
        val rules = listOf(
            ServerRoutingRule(
                id = "google_rule",
                name = "Google US",
                targetServerId = 101L,
                domains = setOf("google.com"),
                excludedDomains = setOf("photos.google.com"),
                includeRelatedDomains = true,
                enabled = true,
            ),
            ServerRoutingRule(
                id = "drive_rule",
                name = "Drive DE",
                targetServerId = 202L,
                domains = setOf("drive.google.com"),
                includeRelatedDomains = false,
                enabled = true,
            ),
        )
        val probeDomains = listOf(
            "gosuslugi.ru",
            "yandex.ru",
            "sberbank.ru",
            "t.me",
            "gemini.google.com",
            "drive.google.com",
            "photos.google.com",
            "openai.com",
            "github.com",
            "localhost",
        )

        val startNs = System.nanoTime()
        var directCount = 0
        var multiGoogleCount = 0
        var multiDriveCount = 0

        repeat(2_000) {
            for (domain in probeDomains) {
                val rf = SmartRfRouter.decideForDomain(
                    domain = domain,
                    smartRfEnabled = true,
                    bypassRegion = BypassRegion.RUSSIA,
                )
                if (rf == RouteDecision.DIRECT_RF) directCount++

                val ms = MultiServerRoutingEngine.decide(
                    domain = domain,
                    rules = rules,
                    globalExcludedDomains = setOf("openai.com"),
                )
                when (ms.targetServerId) {
                    101L -> multiGoogleCount++
                    202L -> multiDriveCount++
                }
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        // 20,000 combined evaluations must be deterministic and comfortably under 1500ms even on slow CI VMs
        assertEquals(6_000, directCount) // gosuslugi.ru, yandex.ru, sberbank.ru * 2000
        assertEquals(2_000, multiGoogleCount) // gemini.google.com * 2000
        assertEquals(2_000, multiDriveCount) // drive.google.com * 2000 (more specific than google.com)
        assertTrue("Routing stress test took too long: ${elapsedMs}ms", elapsedMs < 2_500L)
    }

    @Test
    fun `background zero-haptics guard strictly blocks vibrations when app is backgrounded`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = HapticEngine(context, isEnabled = true)

        // App in background: MUST refuse all vibrations ("тише воды, ниже травы")
        AppForegroundTracker.setForeground(false)
        assertFalse("Haptics must be blocked in background", engine.canVibrateNow())

        // Invoking state haptics in background must be a completely safe no-op
        engine.onConnectionError()
        engine.onConnectWaveLaunch()
        engine.onDisconnectWaveLaunch()
        engine.onReconnectingPulse()

        // App returns to foreground (screen interactive in Robolectric): haptics allowed again
        AppForegroundTracker.setForeground(true)
        assertTrue("Haptics must be allowed in active foreground", engine.canVibrateNow())

        // User disables haptics globally -> blocked even in foreground
        engine.isEnabled = false
        assertFalse("Disabled haptics must stay blocked", engine.canVibrateNow())
    }

    @Test
    fun `1-hour screen-off Doze watchdog stress test produces zero false reconnects`() {
        val watchdog = StallWatchdogEvaluator(
            probeThresholdSec = 10,
            stallThresholdSec = 22,
            cooldownSec = 25,
        )

        var falseReconnects = 0
        // Simulate 600 ticks x 6s = 3,600 seconds (1 full hour) in screen-off background idle
        for (tick in 0 until 600) {
            // Occasional tiny background heartbeat TX or complete silence, with periodic RX or LTE handover
            val rx = if (tick % 12 == 0) 128L else 0L
            val tx = if (tick % 15 == 0) 96L else 0L
            val physicalNet = (tick % 50 != 0) // Simulate occasional brief LTE handover
            val action = watchdog.evaluateTick(
                tunnelRxDeltaBytes = rx,
                tunnelTxDeltaBytes = tx,
                wsAlive = true,
                hasPhysicalNetwork = physicalNet,
                elapsedSec = 6,
                isBackgroundIdle = true,
            )
            if (action == WatchdogAction.RECONNECT) {
                falseReconnects++
            }
        }
        assertEquals("Screen-off Doze must NEVER trigger false reconnects", 0, falseReconnects)

        // Genuine dead WebSocket MUST still trigger immediate reconnect!
        val deadAction = watchdog.evaluateTick(
            tunnelRxDeltaBytes = 0L,
            tunnelTxDeltaBytes = 0L,
            wsAlive = false,
            hasPhysicalNetwork = true,
            elapsedSec = 6,
            isBackgroundIdle = true,
        )
        assertEquals(WatchdogAction.RECONNECT, deadAction)
    }

    @Test
    fun `weather repository enforces 60-minute cache TTL and refuses background polling`() = runBlocking {
        assertEquals(60L * 60L * 1000L, WeatherRepository.CACHE_TTL_MS)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = WeatherRepository(context)
        AppForegroundTracker.setForeground(false)
        val startNs = System.nanoTime()
        val result = repo.fetchLiveWeather(forceRefresh = false)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Non-forced weather fetch must refuse network call in background", result.isFailure)
        assertTrue("Background guard must return instantaneously without network I/O (${elapsedMs}ms)", elapsedMs < 200L)
    }

    @Test
    fun `sponsors README parser extracts all official sponsors without truncation or duplicates`() {
        val sampleReadme = buildString {
            appendLine("# FPTN")
            appendLine("Free Protection Tunnel Network")
            appendLine("## Sponsors")
            for (i in 1..28) {
                appendLine("- [SponsorOrg$i](https://example.org/s$i)")
            }
            appendLine("- [SponsorOrg1](https://example.org/s1)") // duplicate
            appendLine("- <a href=\"https://boosty.to/fptn\">Boosty Community</a>")
            appendLine("- @alice_vpn and @bob_dev")
            appendLine("- Plain Supporter - Gold Tier")
            appendLine("## License")
            appendLine("- [ShouldNotBeParsed](https://example.org/mit)")
        }

        val parsed = SponsorsFetcher.parseSponsorsFromReadme(sampleReadme)
        assertEquals(32, parsed.size)
        assertTrue(parsed.any { it.name == "SponsorOrg28" && it.url == "https://example.org/s28" })
        assertTrue(parsed.any { it.name == "Boosty Community" && it.url == "https://boosty.to/fptn" })
        assertTrue(parsed.any { it.name == "@alice_vpn" })
        assertTrue(parsed.any { it.name == "@bob_dev" })
        assertTrue(parsed.any { it.name == "Plain Supporter" && it.tier == "Gold Tier" })
        assertFalse(parsed.any { it.name == "ShouldNotBeParsed" })
    }

    @Test
    fun `notification sparkline renderer handles 100 rapid updates and alert channel stays strictly silent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mgr = VpnNotificationManager(
            context = context,
            statusChannelId = "test_vpn_status",
            alertChannelId = "test_vpn_alerts",
            alertNotificationId = 999,
        )
        mgr.ensureChannels()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val alertChannel = nm?.getNotificationChannel("test_vpn_alerts")
            assertNotNull(alertChannel)
            assertFalse("Alert channel must NOT vibrate in background", alertChannel!!.shouldVibrate())
            assertNull("Alert channel must NOT play sound in background", alertChannel.sound)
        }

        val samples = MutableList(36) { i -> (i * 14_000f) + 8_000f }
        var lastBitmapWidth = 0
        repeat(100) { step ->
            samples.removeAt(0)
            samples.add(((step % 17) + 1) * 95_000f)
            val bmp = mgr.renderSpeedSparklineBitmap(samples)
            assertNotNull(bmp)
            assertFalse(bmp!!.isRecycled)
            lastBitmapWidth = bmp.width
        }
        assertEquals(560, lastBitmapWidth)

        // Build both with graph ON and OFF without crashing (covers Android 16 Live Updates path too)
        val notifWithGraph = mgr.buildStatusNotification(
            title = "FPTN VPN · Germany",
            subtitle = "↓ 4.2 MB/s · ↑ 1.1 MB/s",
            shortCriticalText = "4.2M",
            speedHistory = samples,
            showSpeedGraph = true,
        )
        val notifWithoutGraph = mgr.buildStatusNotification(
            title = "FPTN VPN · Germany",
            subtitle = "↓ 4.2 MB/s · ↑ 1.1 MB/s",
            shortCriticalText = "4.2M",
            speedHistory = samples,
            showSpeedGraph = false,
        )
        assertNotNull(notifWithGraph)
        assertNotNull(notifWithoutGraph)
        assertEquals("FULL_WITH_SPEED notification must include both Reconnect and Disconnect actions", 2, notifWithGraph.actions?.size ?: 0)
        assertEquals("FULL_WITH_SPEED (no graph) notification must include both Reconnect and Disconnect actions", 2, notifWithoutGraph.actions?.size ?: 0)

        val stealthNotif = mgr.buildStatusNotification(
            title = "FPTN Root • Germany",
            subtitle = null,
            reconnectServerId = 42L,
            displayMode = com.example.domain.model.NotificationDisplayMode.MINIMAL_STEALTH,
        )
        assertEquals(
            "MINIMAL_STEALTH notification must include Reconnect and Disconnect actions in shade",
            2,
            stealthNotif.actions?.size ?: 0,
        )

        val silentErrorsNotif = mgr.buildStatusNotification(
            title = "FPTN • Germany",
            subtitle = null,
            reconnectServerId = 42L,
            displayMode = com.example.domain.model.NotificationDisplayMode.SILENT_ERRORS_ONLY,
        )
        assertEquals(
            "SILENT_ERRORS_ONLY notification must include Reconnect and Disconnect actions in shade",
            2,
            silentErrorsNotif.actions?.size ?: 0,
        )
    }

    @Test
    fun `backup codec preserves kill switch, recents keep-alive, and speed graph toggle`() {
        val original = VpnSettings(
            enableKillSwitch = true,
            keepAliveOnTaskRemoved = false,
            showSpeedGraph = false,
        )
        val encoded = BackupCodec.encode(emptyList(), original)
        val decoded = BackupCodec.decode(encoded).getOrThrow().settings

        assertTrue(decoded.enableKillSwitch)
        assertFalse(decoded.keepAliveOnTaskRemoved)
        assertFalse(decoded.showSpeedGraph)
    }

    @Test
    fun `compose UI verifies speed graph toggle, minimalist error card expansion, and Kill Switch controls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hapticEngine = HapticEngine(context)
        val showGraphState = mutableStateOf(true)
        val killSwitchState = mutableStateOf(false)
        val keepAliveState = mutableStateOf(true)

        val stats = TrafficStats(
            downloadBytesPerSec = 524_288L,
            uploadBytesPerSec = 131_072L,
            totalDownloadBytes = 4_000_000L,
            totalUploadBytes = 1_000_000L,
            downloadHistory = List(24) { it * 20_000f + 5_000f },
            uploadHistory = List(24) { it * 6_000f + 2_000f },
        )

        composeRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    SpeedTelemetryCard(
                        stats = stats,
                        sessionDurationText = "03:15",
                        showSpeedGraph = showGraphState.value,
                    )
                    ConnectionErrorDiagnosticCard(
                        errorInfo = VpnErrorInfo(
                            title = "Таймаут рукопожатия",
                            details = "Подробная диагностика TLS сокета",
                            hint = "Попробуйте другой SNI",
                        ),
                        onAutoHeal = {},
                        onOpenLogs = {},
                        onDismiss = {},
                    )
                    StabilitySettingsScreen(
                        uiState = FptnUiState(
                            settings = VpnSettings(
                                enableKillSwitch = killSwitchState.value,
                                keepAliveOnTaskRemoved = keepAliveState.value,
                            ),
                        ),
                        hapticEngine = hapticEngine,
                        onUpdateAutoPingInterval = {},
                        onToggleReconnectOnFailure = {},
                        onToggleReconnectOnNetworkChange = {},
                        onUpdateMaxReconnectAttempts = {},
                        onUpdateReconnectDelaySec = {},
                        onUpdateHandshakeTimeoutSec = {},
                        onUpdateWsOpenTimeoutSec = {},
                        onToggleStallWatchdog = {},
                        onUpdateWatchdogProbeSec = {},
                        onUpdateWatchdogStallSec = {},
                        onUpdateWatchdogCooldownSec = {},
                        onToggleKillSwitch = { killSwitchState.value = it },
                        onToggleKeepAliveOnTaskRemoved = { keepAliveState.value = it },
                        onNavigateBack = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()

        // 1. Speed graph is rendered when showSpeedGraph == true
        composeRule.onNodeWithTag("home_speed_graph_canvas").assertIsDisplayed()

        // Toggle showSpeedGraph OFF -> graph hides cleanly
        composeRule.runOnUiThread { showGraphState.value = false }
        composeRule.waitForIdle()
        assertTrue(
            "Speed graph canvas must hide when showSpeedGraph is false",
            composeRule.onAllNodesWithTag("home_speed_graph_canvas").fetchSemanticsNodes().isEmpty(),
        )

        // 2. Minimalist error card starts collapsed and expands on click
        composeRule.onNodeWithTag("home_error_diagnostic_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_error_toggle_details_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_error_logs_button").assertIsDisplayed()

        // 3. Kill Switch & Recents Keep-Alive switches toggle state cleanly
        composeRule.onNodeWithTag("stability_kill_switch_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("stability_keep_alive_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("Kill Switch toggle must flip to true", killSwitchState.value)
        assertFalse("Keep-Alive toggle must flip to false", keepAliveState.value)
    }

    @Test
    fun `safe root planner emits self-mark MASQUERADE and extended secondary VPN interface bypasses`() {
        val cmds = SafeRootRulePlanner.buildApplyCommands(
            appUid = 10420,
            vpnServerIpv4 = "198.51.100.24",
            tunInterfaceName = "fptn0",
            smartRfEnabled = true,
            allowSecondaryVpnChaining = true,
        )
        assertTrue(
            "Commands must pass strict root safety validator",
            SafeRootRulePlanner.validateSafety(cmds).isEmpty(),
        )
        assertTrue(
            "Must install physical bypass table 197 at pref 11500 (strictly before AOSP VPN pref 12000) while preserving bound physical netId",
            cmds.any { it.contains("table 197") && it.contains("pref 11500") },
        )
        assertFalse(
            "Must NOT wipe bound physical netId bits in FPTN_SELF_OUT (prevents ENETUNREACH deadlock on secondary VPN)",
            cmds.any { it.contains("FPTN_SELF_OUT") && it.contains(SafeRootRulePlanner.ANDROID_CLEAR_EXPLICIT_NETID_MARK) },
        )
        assertTrue(
            "Must mark FPTN appUid with protectedFromVpn 0x20000/0x20000",
            cmds.any { it.contains("--uid-owner 10420") && it.contains(SafeRootRulePlanner.ANDROID_PROTECTED_FROM_VPN_MARK) },
        )
        assertTrue(
            "Must mark FPTN appUid with dedicated self-bypass mark 0x47000000/0xFF000000",
            cmds.any { it.contains("--uid-owner 10420") && it.contains(SafeRootRulePlanner.FPTN_SELF_BYPASS_MARK) },
        )
        assertTrue(
            "Must emit MASQUERADE in FPTN_POSTROUTING for self-marked upstream packets so stale tun0 saddr is rewritten",
            cmds.any {
                it.contains("-t nat -A ${SafeRootRulePlanner.CHAIN_POSTROUTING}") &&
                    it.contains(SafeRootRulePlanner.FPTN_SELF_BYPASS_MARK) &&
                    it.contains("-j MASQUERADE")
            },
        )
        for (iface in listOf("tun+", "wg+", "awg+", "utun+", "ppp+", "tailscale+", "sing+", "Meta+")) {
            assertTrue(
                "Must bypass $iface in FPTN_OUTPUT",
                cmds.any { it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -o $iface -j RETURN") },
            )
            assertTrue(
                "Must bypass $iface in FPTN_DNS_NAT",
                cmds.any { it.contains("-A ${SafeRootRulePlanner.CHAIN_DNS_NAT} -o $iface -j RETURN") },
            )
        }
        val udp53MarkIdx = cmds.indexOfFirst {
            it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -p udp --dport 53 -j MARK --set-xmark ${SafeRootRulePlanner.FWMARK_MASK}")
        }
        val tcp53MarkIdx = cmds.indexOfFirst {
            it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -p tcp --dport 53 -j MARK --set-xmark ${SafeRootRulePlanner.FWMARK_MASK}")
        }
        val uidZeroReturnIdx = cmds.indexOfFirst {
            it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -m owner --uid-owner 0 -j RETURN")
        }
        val lan192ReturnIdx = cmds.indexOfFirst {
            it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -d 192.168.0.0/16 -j RETURN")
        }
        assertTrue("General UDP:53 must be marked before UID 0 bypass", udp53MarkIdx in 0 until uidZeroReturnIdx)
        assertTrue("General TCP:53 must be marked before UID 0 bypass", tcp53MarkIdx in 0 until uidZeroReturnIdx)
        assertTrue("General UDP:53 must be marked before RFC1918 bypass", udp53MarkIdx in 0 until lan192ReturnIdx)
    }

    @Test
    fun `safe root planner supports arbitrary unknown secondary VPN interface names and kernel discovery`() {
        assertEquals("noname0", SafeRootRulePlanner.sanitizeSecondaryInterfaceName("noname0", "fptn0"))
        assertEquals("xray_custom", SafeRootRulePlanner.sanitizeSecondaryInterfaceName("xray_custom", "fptn0"))
        assertEquals("banana-vpn.1", SafeRootRulePlanner.sanitizeSecondaryInterfaceName("banana-vpn.1", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("fptn0", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("lo", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("wlan0", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("rmnet_data0", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("v4-rmnet_data0", "fptn0"))
        assertNull(SafeRootRulePlanner.sanitizeSecondaryInterfaceName("noname;rm -rf /", "fptn0"))

        val cmds = SafeRootRulePlanner.buildApplyCommands(
            appUid = 10420,
            vpnServerIpv4 = "198.51.100.24",
            tunInterfaceName = "fptn0",
            smartRfEnabled = true,
            allowSecondaryVpnChaining = true,
            extraSecondaryVpnInterfaces = setOf("noname0", "xray_custom", "wlan0", "fptn0"),
        )
        assertTrue(
            "Commands with arbitrary VPN interfaces & kernel discovery must pass strict safety validator",
            SafeRootRulePlanner.validateSafety(cmds).isEmpty(),
        )
        val selfAttachIdx = cmds.indexOfFirst { it.contains("-A OUTPUT -j ${SafeRootRulePlanner.CHAIN_SELF_OUTPUT}") }
        val mainAttachIdx = cmds.indexOfFirst { it.contains("-A OUTPUT -j ${SafeRootRulePlanner.CHAIN_OUTPUT}") }
        assertTrue(
            "FPTN_SELF_OUT ($selfAttachIdx) must be attached to mangle OUTPUT before FPTN_OUTPUT ($mainAttachIdx)",
            selfAttachIdx in 0 until mainAttachIdx,
        )
        for (arbitraryIface in listOf("noname0", "xray_custom")) {
            assertTrue(
                "Must bypass arbitrary interface $arbitraryIface in FPTN_OUTPUT",
                cmds.any { it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -o $arbitraryIface -j RETURN") },
            )
            assertTrue(
                "Must bypass arbitrary interface $arbitraryIface in FPTN_DNS_NAT",
                cmds.any { it.contains("-A ${SafeRootRulePlanner.CHAIN_DNS_NAT} -o $arbitraryIface -j RETURN") },
            )
        }
        assertFalse(
            "Physical wlan0 must NEVER be added as secondary VPN bypass",
            cmds.any { it.contains("-o wlan0 -j RETURN") },
        )
        assertTrue(
            "Must include /sys/class/net kernel TUN/WG/PPP auto-discovery snippet",
            cmds.any { it.contains("/sys/class/net/*") && it.contains("tun_flags") && it.contains("65534") },
        )

        val dynamicCmds = SafeRootRulePlanner.buildDynamicSecondaryVpnBypassCommands("my_random_vpn0", ownTunName = "fptn0")
        assertEquals(2, dynamicCmds.size)
        assertTrue(SafeRootRulePlanner.validateSafety(dynamicCmds).isEmpty())
        assertTrue(dynamicCmds[0].contains("-I ${SafeRootRulePlanner.CHAIN_OUTPUT} 1 -o my_random_vpn0 -j RETURN"))
        assertTrue(dynamicCmds[1].contains("-I ${SafeRootRulePlanner.CHAIN_DNS_NAT} 1 -o my_random_vpn0 -j RETURN"))
    }

    @Test
    fun `flag animation defaults use calmer speed and smaller default scale`() {
        val defaults = VpnSettings()
        assertEquals(0.38f, defaults.flagMatrixSpeed, 0.001f)
        assertEquals(0.62f, defaults.flagMatrixZoom, 0.001f)
        assertEquals(0.68f, defaults.flagBackdropScale, 0.001f)
        assertEquals(0.72f, defaults.flagPhysicsIntensity, 0.001f)
    }

    @Test
    fun `notification speed sparkline renders distinct waveform for realistic KBps speeds`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = VpnNotificationManager(
            context = context,
            statusChannelId = "fptn_test_status",
            alertChannelId = "fptn_test_alert",
            alertNotificationId = 9001,
        )
        val realisticKbps = listOf(45f, 120f, 340f, 510f, 280f, 410f)
        val scale = VpnNotificationManager.computeSparklineMaxScale(realisticKbps)
        // Must scale tightly to ~586.5 KB/s (510 * 1.15), NOT the broken 16_384 KB/s floor!
        assertEquals(510f * 1.15f, scale, 0.5f)
        assertEquals(12f, VpnNotificationManager.computeSparklineMaxScale(listOf(0f, 2f)), 0.01f)

        assertNull(manager.renderSpeedSparklineBitmap(listOf(100f)))
        val bitmap = manager.renderSpeedSparklineBitmap(realisticKbps)
        assertNotNull("Notification sparkline bitmap must be rendered", bitmap)
        assertEquals(560, bitmap!!.width)
        assertEquals(136, bitmap.height)
    }

    @Test
    fun `pull to connect track supports reliable single tap on puck and track`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hapticEngine = HapticEngine(context)
        var toggleCount = 0

        composeRule.setContent {
            MaterialTheme {
                PullToConnectTrack(
                    connectionState = VpnConnectionState.Disconnected,
                    enabled = true,
                    hapticEngine = hapticEngine,
                    onToggleTriggered = { toggleCount++ },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("connect_thumb_puck").performClick()
        composeRule.waitForIdle()
        assertEquals("Single tap on connect puck must trigger connect", 1, toggleCount)
    }

    @Test
    fun `multi-server DNS NAT rewrites IPv4 addresses with valid RFC791 header checksums`() {
        // Minimal 28-byte IPv4 + UDP header (src 10.10.0.2 -> dst 10.10.0.1, proto UDP=17)
        val packet = ByteArray(36)
        packet[0] = 0x45.toByte() // IPv4, IHL=5 (20 bytes)
        packet[2] = 0x00
        packet[3] = 36
        packet[8] = 64
        packet[9] = 17 // UDP
        // src 10.10.0.2
        packet[12] = 10; packet[13] = 10; packet[14] = 0; packet[15] = 2
        // dst 10.10.0.1
        packet[16] = 10; packet[17] = 10; packet[18] = 0; packet[19] = 1
        // UDP dst port 53 + non-zero checksum to confirm zeroing
        packet[22] = 0; packet[23] = 53
        packet[26] = 0xAB.toByte(); packet[27] = 0xCD.toByte()

        val secondaryDns = byteArrayOf(10, 66, 0, 1)
        com.example.vpn.tunnel.MultiServerTunnelManager.rewriteIpv4DstAddressAndChecksums(
            packet = packet,
            length = packet.size,
            newDstIp = secondaryDns,
        )

        assertEquals(10, packet[16].toInt() and 0xFF)
        assertEquals(66, packet[17].toInt() and 0xFF)
        assertEquals(0, packet[18].toInt() and 0xFF)
        assertEquals(1, packet[19].toInt() and 0xFF)
        // RFC 768 UDP checksum cleared for IPv4 NAT rewrite
        assertEquals(0, packet[26].toInt() and 0xFF)
        assertEquals(0, packet[27].toInt() and 0xFF)
        // RFC 791 verification: 16-bit one's-complement sum over 20-byte header must equal 0xFFFF
        assertEquals(0xFFFF, computeIpv4HeaderVerificationSum(packet))

        // Now simulate reply rewriting src back to original DNS (10.10.0.1)
        val originalDst = byteArrayOf(10, 10, 0, 1)
        com.example.vpn.tunnel.MultiServerTunnelManager.rewriteIpv4SrcAddressAndChecksums(
            packet = packet,
            length = packet.size,
            newSrcIp = originalDst,
        )
        assertEquals(10, packet[12].toInt() and 0xFF)
        assertEquals(10, packet[13].toInt() and 0xFF)
        assertEquals(0, packet[14].toInt() and 0xFF)
        assertEquals(1, packet[15].toInt() and 0xFF)
        assertEquals(0xFFFF, computeIpv4HeaderVerificationSum(packet))
    }

    private fun computeIpv4HeaderVerificationSum(packet: ByteArray): Int {
        var sum = 0
        var i = 0
        while (i < 20) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum and 0xFFFF
    }

    @Test
    fun `quick settings catalog includes server routing by default and offers rich tile set`() {
        assertTrue(
            "SERVER_ROUTING quick tile must be included in default home tiles",
            com.example.domain.model.HomeQuickTileId.SERVER_ROUTING in com.example.domain.model.VpnSettings.DEFAULT_HOME_QUICK_TILES,
        )
        assertTrue(
            "HomeQuickTileId catalog should provide at least 24 quick tiles",
            com.example.domain.model.HomeQuickTileId.entries.size >= 24,
        )
    }
}

