package com.example

import com.example.domain.model.BypassRegion
import com.example.domain.model.DailySniRotator
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.NetworkPreset
import com.example.domain.model.NetworkPresetCodec
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.model.RuleCustomDnsMode
import com.example.domain.model.ServerRoutingRule
import com.example.domain.model.ServerRoutingRuleCodec
import com.example.domain.model.VpnSettings
import com.example.domain.routing.MultiServerRoutingEngine
import com.example.domain.routing.ProtectedRuApps
import com.example.domain.routing.SmartRfRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NewFeaturesVerificationTest {

    @Test
    fun dailySniRotator_isDeterministicPerDayAndRotatesNextDay() {
        val preset = NetworkPreset(
            id = "preset_ru_mobile",
            name = "Mobile",
            autoRotateSniDaily = true,
        )
        val day1a = DailySniRotator.resolveForPreset(preset, BypassRegion.RUSSIA, epochDay = 20500L)
        val day1b = DailySniRotator.resolveForPreset(preset, BypassRegion.RUSSIA, epochDay = 20500L)
        val day2 = DailySniRotator.resolveForPreset(preset, BypassRegion.RUSSIA, epochDay = 20501L)

        assertTrue(day1a.isNotBlank())
        assertEquals(day1a, day1b)
        assertNotEquals("Daily SNI must rotate to a different domain the next day", day1a, day2)
    }

    @Test
    fun applyPreset_manualSniOverrideAlwaysWinsOverDailyRotation() {
        val preset = NetworkPreset(
            id = "preset_wifi",
            name = "Wi-Fi",
            overrideBypass = true,
            customSni = "vk.com",
            autoRotateSniDaily = true,
        )
        val lockedSettings = VpnSettings(
            customSni = "my-manual.example.org",
            manualOverrides = setOf(ManualOverrideKey.CUSTOM_SNI),
        )
        val appliedLocked = lockedSettings.applyPreset(
            preset = preset,
            respectManualOverrides = true,
            dailySniOverride = "rotated.ru",
        )
        assertEquals("my-manual.example.org", appliedLocked.customSni)

        val unlockedSettings = VpnSettings(customSni = "old.ru")
        val appliedUnlocked = unlockedSettings.applyPreset(
            preset = preset,
            respectManualOverrides = true,
            dailySniOverride = "rotated.ru",
        )
        assertEquals("rotated.ru", appliedUnlocked.customSni)
    }

    @Test
    fun networkPresetCodec_persistsAutoRotateSniDaily() {
        val presets = listOf(
            NetworkPreset(id = "p1", name = "Auto", autoRotateSniDaily = true),
            NetworkPreset(id = "p2", name = "Fixed", autoRotateSniDaily = false),
        )
        val decoded = requireNotNull(NetworkPresetCodec.decode(NetworkPresetCodec.encode(presets)))
        assertEquals(2, decoded.size)
        assertTrue(decoded[0].autoRotateSniDaily)
        assertFalse(decoded[1].autoRotateSniDaily)
    }

    @Test
    fun serverRoutingRuleCodec_roundTripsCustomDnsAndMainServerTarget() {
        val rules = listOf(
            ServerRoutingRule(
                id = "dns_only",
                name = "Main Server DoH",
                targetServerId = ServerRoutingRule.TARGET_MAIN_SERVER,
                domains = setOf("example.com"),
                appPackages = setOf("com.app.one"),
                customDnsMode = RuleCustomDnsMode.DOH,
                customDnsValue = "https://dns.quad9.net/dns-query",
                customDnsFallbackIpv4 = "9.9.9.9",
            ),
            ServerRoutingRule(
                id = "layered_server_dns",
                name = "DE + Custom IPv4 DNS",
                targetServerId = 42L,
                domains = setOf("youtube.com"),
                customDnsMode = RuleCustomDnsMode.IPV4,
                customDnsValue = "1.1.1.1",
            ),
        )
        val decoded = ServerRoutingRuleCodec.decode(ServerRoutingRuleCodec.encode(rules))
        assertEquals(2, decoded.size)

        assertEquals(ServerRoutingRule.TARGET_MAIN_SERVER, decoded[0].targetServerId)
        assertFalse(decoded[0].routesToSecondaryServer)
        assertTrue(decoded[0].hasCustomDns)
        assertEquals(RuleCustomDnsMode.DOH, decoded[0].customDnsMode)
        assertEquals("https://dns.quad9.net/dns-query", decoded[0].customDnsValue)
        assertEquals("9.9.9.9", decoded[0].customDnsFallbackIpv4)

        assertEquals(42L, decoded[1].targetServerId)
        assertTrue(decoded[1].routesToSecondaryServer)
        assertTrue(decoded[1].hasCustomDns)
        assertEquals(RuleCustomDnsMode.IPV4, decoded[1].customDnsMode)
        assertEquals("1.1.1.1", decoded[1].customDnsValue)
    }

    @Test
    fun multiServerRoutingEngine_resolvesCustomDnsForBothMainAndSecondaryRules() {
        val dnsOnlyRule = ServerRoutingRule(
            id = "r_main_dns",
            name = "Main DoH",
            targetServerId = ServerRoutingRule.TARGET_MAIN_SERVER,
            domains = setOf("news.example.com"),
            appPackages = setOf("com.test.browser"),
            customDnsMode = RuleCustomDnsMode.DOH,
            customDnsValue = "https://cloudflare-dns.com/dns-query",
        )
        val layeredRule = ServerRoutingRule(
            id = "r_sec_dns",
            name = "Secondary + IPv4",
            targetServerId = 99L,
            domains = setOf("video.example.org"),
            customDnsMode = RuleCustomDnsMode.IPV4,
            customDnsValue = "8.8.8.8",
        )
        val rules = listOf(dnsOnlyRule, layeredRule)
        val globalExcluded = setOf("blocked.example.com")

        val matchedMain = MultiServerRoutingEngine.findCustomDnsRule(
            domain = "sub.news.example.com",
            rules = rules,
            globalExcludedDomains = globalExcluded,
        )
        assertNotNull(matchedMain)
        assertEquals("r_main_dns", matchedMain?.id)

        val matchedApp = MultiServerRoutingEngine.findCustomDnsRule(
            domain = "random.site.net",
            appPackage = "com.test.browser",
            rules = rules,
            globalExcludedDomains = globalExcluded,
        )
        assertNotNull(matchedApp)
        assertEquals("r_main_dns", matchedApp?.id)

        val matchedLayered = MultiServerRoutingEngine.findCustomDnsRule(
            domain = "cdn.video.example.org",
            rules = rules,
            globalExcludedDomains = globalExcluded,
        )
        assertNotNull(matchedLayered)
        assertEquals("r_sec_dns", matchedLayered?.id)

        assertNull(
            MultiServerRoutingEngine.findCustomDnsRule(
                domain = "blocked.example.com",
                rules = rules,
                globalExcludedDomains = globalExcluded,
            ),
        )
        assertNull(
            MultiServerRoutingEngine.findCustomDnsRule(
                domain = "unmatched.net",
                rules = rules,
                globalExcludedDomains = globalExcluded,
            ),
        )
    }

    @Test
    fun protectedRuApps_includesRuStoreAndMeshPackages() {
        assertTrue("RuStore ru.vk.store must be protected", ProtectedRuApps.isProtected("ru.vk.store"))
        assertTrue("RuStore ru.rustore.app must be protected", ProtectedRuApps.isProtected("ru.rustore.app"))
        assertTrue("MESH ru.mos.dnevnik must be protected", ProtectedRuApps.isProtected("ru.mos.dnevnik"))
        assertTrue("MESH ru.mos.mesh must be protected", ProtectedRuApps.isProtected("ru.mos.mesh"))
        assertTrue("MESH ru.mos.school must be protected", ProtectedRuApps.isProtected("ru.mos.school"))
        assertTrue("Sferum ru.sferum must be protected", ProtectedRuApps.isProtected("ru.sferum"))
    }

    @Test
    fun defaultVpnSettings_preservesFullNotificationsAndFlagScale() {
        val defaults = VpnSettings()
        assertEquals(NotificationDisplayMode.FULL_WITH_SPEED, defaults.notificationDisplayMode)
        assertTrue(defaults.showTrafficInNotification)
        assertTrue(defaults.showSpeedGraph)
        assertEquals(0.68f, defaults.flagBackdropScale, 0.0001f)
        assertEquals(0.62f, defaults.flagMatrixZoom, 0.0001f)
    }

    @Test
    fun stallWatchdog_catchesLowByteBlackholeAfterTwoUnansweredProbesOnBackgroundTicks() {
        val watchdog = com.example.domain.vpn.StallWatchdogEvaluator.forSensitivity(
            sensitivity = com.example.domain.vpn.WatchdogSensitivity.GENTLE,
            baseProbeSec = 10,
            baseStallSec = 24,
            baseCooldownSec = 40,
            isCellular = true,
        )
        // Simulate a dead tunnel with genuine sustained outbound app traffic (well above idle noise) and 0 RX.
        var probes = 0
        var reconnected = false
        for (tick in 1..25) {
            val txBytes = if (tick <= 6) 750L else 0L
            val txPkts = if (tick <= 6) 4 else 0
            when (
                watchdog.evaluateTick(
                    tunnelRxDeltaBytes = 0L,
                    tunnelTxDeltaBytes = txBytes,
                    tunnelTxDeltaPackets = txPkts,
                    wsAlive = true,
                    hasPhysicalNetwork = true,
                    elapsedSec = 2,
                    isBackgroundIdle = false,
                )
            ) {
                com.example.domain.vpn.WatchdogAction.SEND_PROBE -> probes++
                com.example.domain.vpn.WatchdogAction.RECONNECT -> {
                    reconnected = true
                    break
                }
                com.example.domain.vpn.WatchdogAction.NONE -> Unit
            }
        }
        assertEquals("Expected 2 active probes before reconnect", 2, probes)
        assertTrue("Expected RECONNECT on sustained silent blackhole", reconnected)
    }

    @Test
    fun ultraSlow2gPreset_isBuiltInAndAppliesLowOverheadConfig() {
        val builtIn = VpnSettings.DEFAULT_NETWORK_PRESETS.firstOrNull {
            it.id == VpnSettings.PRESET_ULTRA_SLOW_2G_ID
        }
        assertNotNull("Built-in 2G preset must exist", builtIn)
        val randomized = VpnSettings.generateRandomizedDefaultPresets(
            sniPool = listOf("ads.x5.ru", "ya.ru", "vk.com", "ozon.ru", "gosuslugi.ru"),
            seed = 123456L,
        ).first { it.id == VpnSettings.PRESET_ULTRA_SLOW_2G_ID }
        assertEquals(
            "2G preset must preserve compact base SNI for single-packet ClientHello",
            com.example.domain.model.SniSpoofingMode.SNI,
            randomized.sniSpoofingMode,
        )

        assertEquals(com.example.domain.model.NetworkPresetTrigger.WEAK_2G, builtIn!!.trigger)
        val applied = VpnSettings().applyPreset(randomized, respectManualOverrides = false)
        assertEquals(1280, applied.tunMtu)
        assertEquals(com.example.domain.model.SlidingTunnelMode.ROLLING_TUNNEL, applied.slidingTunnelMode)
        assertEquals(com.example.domain.model.DnsMode.AUTO_VPN, applied.dnsMode)
        assertEquals(25, applied.handshakeTimeoutSec)
        assertEquals(35, applied.wsOpenTimeoutSec)
        assertEquals(0, applied.autoPingIntervalSec)
        assertFalse(applied.allowIpv6)
        assertEquals(com.example.domain.vpn.WatchdogSensitivity.GENTLE, applied.watchdogSensitivity)
    }

    @Test
    fun cidrAggregator_parsesMergesAndNeverOverlapsTelegramDcs() {
        val rawFeed = """
            # ipdeny ru sample
            185.10.10.0/24
            185.10.11.0/24 # adjacent -> merges into /23
            149.154.160.0/20 # Telegram DC - MUST be stripped!
            10.0.0.0/8 # RFC1918 - MUST be stripped!
            2001:db8::/32 # IPv6 - MUST be ignored
            invalid-line
            91.108.4.0/22 # Telegram DC - MUST be stripped!
            87.250.250.0/24
        """.trimIndent()

        val parsed = com.example.domain.routing.CidrAggregator.parseCidrText(rawFeed)
        assertEquals(5, parsed.size) // 185.10.10/24, 185.10.11/24, 149.154.160/20, 91.108.4/22, 87.250.250/24

        val compacted = com.example.domain.routing.CidrAggregator.compactForKernelRoutes(
            cidrs = parsed,
            excludedProtected = SmartRfRouter.telegramDcCidrs + SmartRfRouter.officialReservedIpv4Cidrs,
            maxRoutes = 50,
        )
        val index = com.example.domain.routing.CidrIndex.fromCidrs(compacted)
        assertTrue("185.10.10.0/24 + .11.0/24 should merge into 185.10.10.0/23", compacted.any { it.toCidrString() == "185.10.10.0/23" })
        assertTrue(index.containsIpv4("185.10.10.42"))
        assertTrue(index.containsIpv4("185.10.11.99"))
        assertTrue(index.containsIpv4("87.250.250.242"))
        assertFalse("Telegram DC IP must NEVER be in bypassed GeoIP index", index.containsIpv4("149.154.167.50"))
        assertFalse("Telegram DC IP must NEVER be in bypassed GeoIP index", index.containsIpv4("91.108.4.12"))
    }

    @Test
    fun smartRfRouter_handlesPunycodeExpandedRuCdnsAndDynamicGeoIp() {
        try {
            // Punycode & Cyrillic .рф domains both bypass VPN
            assertEquals(
                com.example.domain.routing.RouteDecision.DIRECT_RF,
                SmartRfRouter.decideForDomain("госуслуги.рф", smartRfEnabled = true),
            )
            assertEquals(
                com.example.domain.routing.RouteDecision.DIRECT_RF,
                SmartRfRouter.decideForDomain("xn--c1aaceme9acfqh.xn--p1ai", smartRfEnabled = true),
            )
            // Expanded RU CDN domains bypass VPN
            listOf("ozonusercontent.com", "cdn.wbstatic.net", "img.vk-cdn.net", "s3.yandexcloud.net", "video.rtbcdn.ru")
                .forEach { host ->
                    assertEquals(
                        "Russian CDN $host must route DIRECT_RF",
                        com.example.domain.routing.RouteDecision.DIRECT_RF,
                        SmartRfRouter.decideForDomain(host, smartRfEnabled = true),
                    )
                }

            // Install dynamic GeoIP CIDR (e.g. fresh Russian hoster block 45.130.40.0/22 + fake Telegram overlap)
            val dynamicFeed = listOf(
                com.example.domain.routing.CidrBlock.parse("45.130.40.0/22"),
                com.example.domain.routing.CidrBlock.parse("149.154.167.0/24"),
            )
            SmartRfRouter.installDynamicRegionCidrs(BypassRegion.RUSSIA, dynamicFeed)
            assertEquals(
                com.example.domain.routing.RouteDecision.DIRECT_RF,
                SmartRfRouter.decideForIpv4("45.130.41.55", smartRfEnabled = true),
            )
            assertEquals(
                "Telegram DC must ALWAYS stay VPN_TUNNEL even if dynamic GeoIP feed contained it",
                com.example.domain.routing.RouteDecision.VPN_TUNNEL,
                SmartRfRouter.decideForIpv4("149.154.167.50", smartRfEnabled = true),
            )
        } finally {
            SmartRfRouter.clearDynamicRegionCidrs()
        }
    }

    @Test
    fun multiServerCompiledRules_matchesReferenceEngineAcross60RulesAndSharedUid() {
        val rules = buildList {
            add(
                ServerRoutingRule(
                    id = "r_google",
                    name = "Google NL",
                    targetServerId = 10L,
                    domains = setOf("google.com"),
                    includeRelatedDomains = true,
                    excludedDomains = setOf("maps.google.com"),
                ),
            )
            add(
                ServerRoutingRule(
                    id = "r_drive",
                    name = "Drive US",
                    targetServerId = 20L,
                    domains = setOf("drive.google.com"),
                    customDnsMode = RuleCustomDnsMode.DOH,
                    customDnsValue = "https://dns.quad9.net/dns-query",
                ),
            )
            add(
                ServerRoutingRule(
                    id = "r_app",
                    name = "Spotify DE",
                    targetServerId = 30L,
                    appPackages = setOf("com.spotify.music"),
                    customDnsMode = RuleCustomDnsMode.IPV4,
                    customDnsValue = "1.1.1.1",
                ),
            )
            // Add 60 extra rules to simulate heavy user configuration
            for (i in 1..60) {
                add(
                    ServerRoutingRule(
                        id = "r_bulk_$i",
                        name = "Bulk $i",
                        targetServerId = (i % 4 + 1).toLong() * 10L,
                        domains = setOf("service$i.example.org", "cdn$i.test.net"),
                    ),
                )
            }
        }
        val globalExclusions = setOf("accounts.google.com")
        val compiled = MultiServerRoutingEngine.compile(rules, globalExclusions)

        val testCases = listOf(
            "www.google.com" to null,
            "drive.google.com" to null,
            "sub.drive.google.com" to null,
            "maps.google.com" to null,
            "accounts.google.com" to null,
            "youtube.com" to null, // ecosystem expansion of google.com
            "service42.example.org" to null,
            "api.cdn59.test.net" to null,
            "unrelated.io" to "com.spotify.music",
            "unrelated.io" to null,
        )
        for ((domain, pkg) in testCases) {
            val expected = MultiServerRoutingEngine.decide(
                domain = domain,
                appPackage = pkg,
                rules = rules,
                globalExcludedDomains = globalExclusions,
            )
            val actual = compiled.decide(domain = domain, appPackage = pkg)
            assertEquals("Mismatch for ($domain, $pkg)", expected, actual)

            val expectedDns = MultiServerRoutingEngine.findCustomDnsRule(
                domain = domain,
                appPackage = pkg,
                rules = rules,
                globalExcludedDomains = globalExclusions,
            )
            val actualDns = compiled.findCustomDnsRule(domain = domain, appPackage = pkg)
            assertEquals("Custom DNS mismatch for ($domain, $pkg)", expectedDns?.id, actualDns?.id)
        }

        // Verify multi-package shared-UID matching finds com.spotify.music even when it isn't first
        val sharedUidDecision = compiled.decide(
            domain = "unrelated.io",
            appPackagesForUid = setOf("com.vendor.shared", "com.spotify.music"),
        )
        assertEquals(30L, sharedUidDecision.targetServerId)
    }

    @Test
    fun safeRootRulePlanner_preservesPhysicalNetIdAndUsesTable197AtPref11500ForSecondaryVpnChaining() {
        val cmds = com.example.domain.root.SafeRootRulePlanner.buildApplyCommands(
            appUid = 10200,
            vpnServerIpv4 = "1.2.3.4",
            tunInterfaceName = "fptn0",
            smartRfEnabled = true,
            excludedUids = setOf(10100),
            allowSecondaryVpnChaining = true,
            bypassCidrs = listOf(com.example.domain.routing.CidrBlock.parse("185.10.10.0/24")),
        )
        assertTrue(
            "Root apply commands must pass safety validator",
            com.example.domain.root.SafeRootRulePlanner.validateSafety(cmds).isEmpty(),
        )
        assertTrue(
            "Must configure dedicated table 197 for FPTN self-bypass",
            cmds.any { it.contains("table 197") },
        )
        assertTrue(
            "Must install self-bypass ip rule at pref 11500 (before AOSP VPN pref 12000)",
            cmds.any { it.contains("pref 11500") && it.contains("table 197") },
        )
        assertFalse(
            "Must NEVER wipe lower 17 netId bits in FPTN_SELF_OUT",
            cmds.any { it.contains("FPTN_SELF_OUT") && it.contains("0x0/0x0001FFFF") },
        )

        val cleanupCmds = com.example.domain.root.SafeRootRulePlanner.buildRulesOnlyCleanupCommands()
        assertTrue(
            "Cleanup must remove table 197 ip rule and flush table 197",
            cleanupCmds.any { it.contains("ip rule del fwmark") && it.contains("table 197") } &&
                cleanupCmds.any { it.contains("ip route flush table 197") },
        )
    }

    @Test
    fun protectedRuApps_coversMeshBanksMaxAndNeverProtectsTelegram() {
        listOf(
            "ru.mes.dnevnik",
            "ru.mes.dnevnik.fgis",
            "ru.mos.mesh",
            "ru.mos.dnevnik",
            "ru.oneme.app",
            "ru.vk.store",
            "ru.sberbankmobile",
            "ru.ozon.app.android",
        ).forEach { pkg ->
            assertTrue("Expected $pkg to be silently protected", ProtectedRuApps.isProtected(pkg))
        }
        listOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "tw.nekomimi.nekogram",
            "com.exteragram.messenger",
        ).forEach { tg ->
            assertFalse("Telegram package $tg must NEVER be in protected RU bypass", ProtectedRuApps.isProtected(tg))
        }
    }

    @Test
    fun newDefaults_glassDesignOffByDefault_expandedDnsCatalog_andAll4GeoIpRegions() {
        val defaults = VpnSettings()
        assertFalse("Frosted Glass design MUST be OFF by default", defaults.enableGlassDesign)
        assertTrue(
            "Expanded Smart DNS catalog should have at least 25 built-in servers",
            VpnSettings.DEFAULT_DNS_ENTRIES.size >= 25,
        )
        assertEquals(
            setOf(BypassRegion.RUSSIA, BypassRegion.CHINA, BypassRegion.IRAN, BypassRegion.VIETNAM),
            com.example.data.remote.GeoIpDatabaseManager.allSupportedRegions.toSet(),
        )

        // Verify BackupCodec round-trips Glass Design settings
        val custom = defaults.copy(
            enableGlassDesign = true,
            glassBlurStrength = 0.80f,
            glassTintOpacity = 0.55f,
            glassBorderHighlight = 0.72f,
            glassRefractionShader = false,
        )
        val encoded = com.example.data.repository.BackupCodec.encode(emptyList(), custom)
        val decoded = com.example.data.repository.BackupCodec.decode(encoded).getOrThrow().settings
        assertTrue(decoded.enableGlassDesign)
        assertEquals(0.80f, decoded.glassBlurStrength, 0.01f)
        assertEquals(0.55f, decoded.glassTintOpacity, 0.01f)
        assertEquals(0.72f, decoded.glassBorderHighlight, 0.01f)
        assertFalse(decoded.glassRefractionShader)
    }

    @Test
    fun tutorialCatalog_listsOnlyFptnGratitudeAndProvidesAll14InteractiveSections() {
        val projects = com.example.feature.onboarding.TutorialCatalog.inspiredProjects
        assertEquals("Only FPTN gratitude should be shown", 1, projects.size)
        val first = projects.first()
        assertTrue("FPTN must be marked as primary origin", first.isPrimaryOrigin)
        assertTrue("Credit must be FPTN", first.name.contains("FPTN", ignoreCase = true))
        assertTrue("FPTN credit must mention FPTN", first.descriptionRu.contains("FPTN"))
        assertFalse("FPTN credit must not contain em-dash", first.descriptionRu.contains("—"))

        val defaults = com.example.domain.model.VpnSettings()
        assertTrue("Auto preset switching must be enabled by default", defaults.autoSwitchPresetsByNetwork)
        assertFalse("Glass design must remain off by default", defaults.enableGlassDesign)

        val topics = com.example.feature.onboarding.TutorialCatalog.topics
        assertEquals(15, topics.size)
        assertEquals(15, topics.map { it.id }.toSet().size)
        topics.forEach { topic ->
            assertTrue("Topic ${topic.id} must have a valid navRoute", topic.navRoute.isNotBlank())
            assertTrue("Topic ${topic.id} must have at least one step", topic.steps.isNotEmpty())
            assertTrue("Topic ${topic.id} RU title must be non-blank", topic.titleRu.isNotBlank())
            assertTrue("Topic ${topic.id} EN title must be non-blank", topic.titleEn.isNotBlank())
            assertFalse("Topic ${topic.id} must not use em-dash", topic.summaryRu.contains("—") || topic.adviceNoteRu.contains("—"))
            assertFalse("Topic ${topic.id} must not use Watchdog jargon", topic.summaryRu.contains("Watchdog", ignoreCase = true) || topic.titleRu.contains("Watchdog", ignoreCase = true))
            topic.steps.forEach { step ->
                assertTrue(
                    "Step ${step.labelEn} anchorY must be within live screen bounds",
                    step.anchorY in 0.10f..0.85f,
                )
                assertTrue(
                    "Step ${step.labelEn} spotlightHeightFraction must be positive",
                    step.spotlightHeightFraction in 0.10f..0.40f,
                )
                assertFalse("Step ${step.labelEn} must not use em-dash", step.textRu.contains("—") || step.textEn.contains("—"))
            }
        }
    }

    @Test
    fun stallWatchdog_ignoresTwoTinyStrayPacketsButCatchesSustainedLowByteDeadTunnel() {
        val watchdog = com.example.domain.vpn.StallWatchdogEvaluator.forSensitivity(
            sensitivity = com.example.domain.vpn.WatchdogSensitivity.BALANCED,
            baseProbeSec = 8,
            baseStallSec = 18,
            baseCooldownSec = 35,
            isCellular = false,
        )
        // 1) Tiny stray background packets (even 3x110B = 330B) must NOT false-drop a live tunnel!
        var falseReconnect = false
        for (tick in 1..25) {
            val txBytes = if (tick in 1..3) 110L else 0L
            val txPkts = if (tick in 1..3) 1 else 0
            val action = watchdog.evaluateTick(
                tunnelRxDeltaBytes = 0L,
                tunnelTxDeltaBytes = txBytes,
                tunnelTxDeltaPackets = txPkts,
                wsAlive = true,
                hasPhysicalNetwork = true,
                elapsedSec = 1,
                isBackgroundIdle = false,
            )
            if (action == com.example.domain.vpn.WatchdogAction.RECONNECT) {
                falseReconnect = true
            }
        }
        assertFalse("Tiny stray packets must NEVER trigger a false reconnect", falseReconnect)

        // 2) Genuine dead tunnel with sustained outbound app traffic (>= 1600B, >= 8 pkts, >= 3 ticks) + 0 RX MUST recover!
        watchdog.reset()
        var probes = 0
        var reconnected = false
        for (tick in 1..25) {
            val txBytes = if (tick in 1..4) 500L else 0L
            val txPkts = if (tick in 1..4) 3 else 0
            when (
                watchdog.evaluateTick(
                    tunnelRxDeltaBytes = 0L,
                    tunnelTxDeltaBytes = txBytes,
                    tunnelTxDeltaPackets = txPkts,
                    wsAlive = true,
                    hasPhysicalNetwork = true,
                    elapsedSec = 1,
                    isBackgroundIdle = false,
                )
            ) {
                com.example.domain.vpn.WatchdogAction.SEND_PROBE -> probes++
                com.example.domain.vpn.WatchdogAction.RECONNECT -> {
                    reconnected = true
                    break
                }
                com.example.domain.vpn.WatchdogAction.NONE -> Unit
            }
        }
        assertEquals("Expected 2 active probes before reconnect", 2, probes)
        assertTrue("Watchdog must recover genuine silent 0 B/s tunnel on sustained traffic", reconnected)
    }

    @Test
    fun backupCodec_roundTripsGlassMaterialsTiltAndPixelGlowBarSettings() {
        val defaults = VpnSettings()
        assertFalse(defaults.enableGlassDesign)
        assertFalse(defaults.enableSolarAtmosphere)
        assertEquals(com.example.domain.model.WeatherEffectMode.OFF, defaults.weatherEffectMode)
        assertEquals(com.example.domain.model.GlassMaterialStyle.CLEAR_LENS, defaults.glassMaterialStyle)
        assertFalse(defaults.glassTiltSpecular)
        assertEquals(com.example.domain.model.GlowBarMode.OFF, defaults.glowBarMode)
        assertEquals(0.26f, defaults.glowBarIntensity, 0.001f)
        assertTrue(defaults.glowBarReactToVpn)
        assertFalse(defaults.glowBarRootSystemHook)

        // Legacy preference migration compatibility
        assertEquals(
            com.example.domain.model.GlowBarMode.SLIDER_TRACK,
            com.example.domain.model.GlowBarMode.fromStoredName("BOTTOM_AURORA"),
        )
        assertEquals(
            com.example.domain.model.GlowBarMode.SLIDER_AND_CAMERA,
            com.example.domain.model.GlowBarMode.fromStoredName("BOTH"),
        )
        assertEquals(
            com.example.domain.model.GlowBarMode.OFF,
            com.example.domain.model.GlowBarMode.fromStoredName(null),
        )

        val custom = defaults.copy(
            enableGlassDesign = true,
            glassMaterialStyle = com.example.domain.model.GlassMaterialStyle.AURORA_VEIL,
            glassTiltSpecular = true,
            glowBarMode = com.example.domain.model.GlowBarMode.SLIDER_AND_CAMERA,
            glowBarIntensity = 1.15f,
            glowBarReactToVpn = true,
            glowBarRootSystemHook = true,
            hotspotBypassCarrierTtl = false,
            hotspotTtlValue = 65,
            hotspotKillSwitch = false,
            hotspotAutoShareWithVpn = true,
            skipAllHints = true,
            dismissedHintIds = setOf("hint_home", "hint_bypass"),
            hasSeenWelcomeShowcase = true,
            easterEggBestScore = 42,
        )
        val encoded = com.example.data.repository.BackupCodec.encode(emptyList(), custom)
        val decoded = com.example.data.repository.BackupCodec.decode(encoded).getOrThrow().settings
        assertEquals(com.example.domain.model.GlassMaterialStyle.AURORA_VEIL, decoded.glassMaterialStyle)
        assertTrue(decoded.glassTiltSpecular)
        assertEquals(com.example.domain.model.GlowBarMode.SLIDER_AND_CAMERA, decoded.glowBarMode)
        assertEquals(1.15f, decoded.glowBarIntensity, 0.01f)
        assertTrue(decoded.glowBarReactToVpn)
        assertTrue(decoded.glowBarRootSystemHook)
        assertFalse(decoded.hotspotBypassCarrierTtl)
        assertEquals(65, decoded.hotspotTtlValue)
        assertFalse(decoded.hotspotKillSwitch)
        assertTrue(decoded.hotspotAutoShareWithVpn)
        assertTrue(decoded.skipAllHints)
        assertEquals(setOf("hint_home", "hint_bypass"), decoded.dismissedHintIds)
        assertTrue(decoded.hasSeenWelcomeShowcase)
        assertEquals(42, decoded.easterEggBestScore)
    }

    @Test
    fun flagGlowPalette_adaptsToConnectedCountryFlagsAndHarmonizesWithSurface() {
        val darkSurface = androidx.compose.ui.graphics.Color(0xFF121318)
        val lightSurface = androidx.compose.ui.graphics.Color(0xFFF6F7FB)

        val de = com.example.core.ui.effects.resolveFlagGlowPalette(
            countryCode = "DE",
            surfaceColor = darkSurface,
        )
        val ua = com.example.core.ui.effects.resolveFlagGlowPalette(
            countryCode = "UA",
            surfaceColor = darkSurface,
        )
        val jp = com.example.core.ui.effects.resolveFlagGlowPalette(
            countryCode = "JP",
            surfaceColor = darkSurface,
        )
        val unknown = com.example.core.ui.effects.resolveFlagGlowPalette(
            countryCode = "ZZ",
            surfaceColor = darkSurface,
        )
        val deLight = com.example.core.ui.effects.resolveFlagGlowPalette(
            countryCode = "DE",
            surfaceColor = lightSurface,
        )

        assertNotEquals("Germany and Ukraine flag palettes must differ", de, ua)
        assertNotEquals("Japan and Germany flag palettes must differ", jp, de)
        assertNotEquals("Known flag palette must differ from generic fallback", de, unknown)
        assertNotEquals("Dark and light surface harmonization must adjust colors", de, deLight)
        assertTrue("Harmonized palette colors must remain opaque", de.a.alpha == 1f && ua.c.alpha == 1f)
    }

    @Test
    fun chinaAndIranProfiles_haveAuthenticDomesticSnisAndExpandedDirectDomains() {
        val china = com.example.domain.model.CountryDpiProfile.byId("china_gfw")
        assertNotNull(china)
        assertFalse(china!!.curatedSnis.contains("www.apple.com"))
        assertFalse(china.curatedSnis.contains("itunes.apple.com"))
        assertEquals("cn.bing.com", china.primarySni)
        assertTrue(com.example.domain.model.BypassRegion.CHINA.directDomainRoots.size >= 50)
        assertTrue("icbc.com.cn" in com.example.domain.model.BypassRegion.CHINA.directDomainRoots)

        val iran = com.example.domain.model.CountryDpiProfile.byId("iran_filternet")
        assertNotNull(iran)
        assertEquals(1320, iran!!.recommendedMtu)
        assertTrue("arvancloud.ir" in iran.curatedSnis)
        assertTrue(com.example.domain.model.BypassRegion.IRAN.directDomainRoots.size >= 35)
        assertTrue("blu.bank" in com.example.domain.model.BypassRegion.IRAN.directDomainRoots)
    }

    @Test
    fun serverSovereignty_neverAutoFailoversManuallyPinnedServerAndDefaultsOff() {
        val defaults = VpnSettings()
        assertFalse("autoFailoverServer must be OFF by default", defaults.autoFailoverServer)
        assertFalse("Default settings must not allow automatic server failover", defaults.canAutoFailoverServer())

        // Even if autoFailoverServer was enabled from an older config, selecting a specific server
        // MUST strictly block silent switching to another server (e.g. Netherlands Premium).
        val pinnedWithLegacyFailover = defaults.copy(
            autoFailoverServer = true,
            autoSelectBestServer = false,
            selectedServerId = 77L,
            manualOverrides = setOf(com.example.domain.model.ManualOverrideKey.SERVER),
        )
        assertFalse(
            "Pinned server must NEVER auto-failover to another server",
            pinnedWithLegacyFailover.canAutoFailoverServer(),
        )

        // Even if manualOverrides wasn't populated yet, selectedServerId != null still blocks failover
        val selectedOnly = defaults.copy(
            autoFailoverServer = true,
            autoSelectBestServer = true,
            selectedServerId = 77L,
        )
        assertFalse(selectedOnly.canAutoFailoverServer())

        // Failover is allowed ONLY when BOTH Auto-Select Best Server AND Auto-Failover are explicitly ON
        val autoModeWithFailover = defaults.copy(
            autoFailoverServer = true,
            autoSelectBestServer = true,
            selectedServerId = null,
            manualOverrides = emptySet(),
        )
        assertTrue(autoModeWithFailover.canAutoFailoverServer())

        // Built-in 2G preset must NOT silently force autoFailoverServer = true
        val weak2g = VpnSettings.DEFAULT_NETWORK_PRESETS.first { it.id == VpnSettings.PRESET_ULTRA_SLOW_2G_ID }
        assertNull("Built-in 2G preset must not force autoFailoverServer", weak2g.autoFailoverServer)
    }

    @Test
    fun tlsSniInspector_handlesNon443PortsFragmentedClientHelloAndFastRejectsAppData() {
        fun buildTlsClientHelloRecord(sniHost: String): ByteArray {
            val hostBytes = sniHost.toByteArray(Charsets.US_ASCII)
            val sniListLen = 1 + 2 + hostBytes.size
            val sniExtLen = 2 + sniListLen
            // Add a dummy 64-byte extension before SNI so we can test mid-extensions splitting cleanly
            val dummyExtDataLen = 64
            val totalExtLen = (4 + dummyExtDataLen) + (4 + sniExtLen)
            val bodyLen = 2 + 32 + 1 + 2 + 2 + 1 + 1 + 2 + totalExtLen
            val handshakeLen = 4 + bodyLen
            val record = ByteArray(5 + handshakeLen)
            var p = 0
            // TLS Record header: Handshake (0x16), TLS 1.0 (0x03 0x01), length
            record[p++] = 0x16
            record[p++] = 0x03
            record[p++] = 0x01
            record[p++] = ((handshakeLen ushr 8) and 0xFF).toByte()
            record[p++] = (handshakeLen and 0xFF).toByte()
            // Handshake header: ClientHello (0x01), 3-byte length
            record[p++] = 0x01
            record[p++] = ((bodyLen ushr 16) and 0xFF).toByte()
            record[p++] = ((bodyLen ushr 8) and 0xFF).toByte()
            record[p++] = (bodyLen and 0xFF).toByte()
            // ClientVersion TLS 1.2 + 32 bytes Random
            record[p++] = 0x03
            record[p++] = 0x03
            p += 32
            // Session ID len = 0
            record[p++] = 0x00
            // Cipher Suites len = 2, single suite TLS_AES_128_GCM_SHA256 (0x13 0x01)
            record[p++] = 0x00
            record[p++] = 0x02
            record[p++] = 0x13
            record[p++] = 0x01
            // Compression methods len = 1, null (0x00)
            record[p++] = 0x01
            record[p++] = 0x00
            // Extensions total length
            record[p++] = ((totalExtLen ushr 8) and 0xFF).toByte()
            record[p++] = (totalExtLen and 0xFF).toByte()
            // Dummy extension 0x0015 (padding)
            record[p++] = 0x00
            record[p++] = 0x15
            record[p++] = ((dummyExtDataLen ushr 8) and 0xFF).toByte()
            record[p++] = (dummyExtDataLen and 0xFF).toByte()
            p += dummyExtDataLen
            // server_name extension (0x0000)
            record[p++] = 0x00
            record[p++] = 0x00
            record[p++] = ((sniExtLen ushr 8) and 0xFF).toByte()
            record[p++] = (sniExtLen and 0xFF).toByte()
            record[p++] = ((sniListLen ushr 8) and 0xFF).toByte()
            record[p++] = (sniListLen and 0xFF).toByte()
            record[p++] = 0x00 // host_name
            record[p++] = ((hostBytes.size ushr 8) and 0xFF).toByte()
            record[p++] = (hostBytes.size and 0xFF).toByte()
            System.arraycopy(hostBytes, 0, record, p, hostBytes.size)
            return record
        }

        fun buildIpv4TcpPacket(
            srcPort: Int,
            dstPort: Int,
            seq: Long,
            payload: ByteArray,
            flags: Int = 0x18,
        ): ByteArray {
            val totalLen = 20 + 20 + payload.size
            val pkt = ByteArray(totalLen)
            pkt[0] = 0x45 // IPv4, IHL=5 (20B)
            pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
            pkt[3] = (totalLen and 0xFF).toByte()
            pkt[9] = 6 // TCP
            // src IP 10.0.0.2, dst IP 93.184.216.34
            pkt[12] = 10; pkt[15] = 2
            pkt[16] = 93; pkt[17] = 184.toByte(); pkt[18] = 216.toByte(); pkt[19] = 34
            // TCP ports
            pkt[20] = ((srcPort ushr 8) and 0xFF).toByte()
            pkt[21] = (srcPort and 0xFF).toByte()
            pkt[22] = ((dstPort ushr 8) and 0xFF).toByte()
            pkt[23] = (dstPort and 0xFF).toByte()
            // TCP seq
            pkt[24] = ((seq ushr 24) and 0xFF).toByte()
            pkt[25] = ((seq ushr 16) and 0xFF).toByte()
            pkt[26] = ((seq ushr 8) and 0xFF).toByte()
            pkt[27] = (seq and 0xFF).toByte()
            // Data offset = 5 (20B)
            pkt[32] = 0x50
            pkt[33] = (flags and 0xFF).toByte()
            System.arraycopy(payload, 0, pkt, 40, payload.size)
            return pkt
        }

        val reassembler = com.example.vpn.tunnel.TlsClientHelloReassembler()
        val fullRecord = buildTlsClientHelloRecord("custom-tls.example.org")

        // 1. Non-443 port (8443) single-packet ClientHello must extract SNI cleanly
        val non443Packet = buildIpv4TcpPacket(srcPort = 51001, dstPort = 8443, seq = 1000L, payload = fullRecord)
        assertTrue(com.example.vpn.tunnel.TlsSniInspector.looksLikeTlsClientHelloStart(non443Packet, non443Packet.size, 20))
        assertEquals(
            "custom-tls.example.org",
            com.example.vpn.tunnel.TlsSniInspector.extractSniFromIpv4TcpPacket(non443Packet, non443Packet.size),
        )
        assertEquals(
            "custom-tls.example.org",
            reassembler.inspectIpv4TcpPacket(non443Packet, non443Packet.size, nowMs = 1_000L),
        )

        // 2. Fragmented ClientHello split at 3 bytes (DPI record-header split) on non-443 port 2083
        val seg1Early = buildIpv4TcpPacket(
            srcPort = 51002,
            dstPort = 2083,
            seq = 2000L,
            payload = fullRecord.copyOfRange(0, 3),
        )
        val seg2Early = buildIpv4TcpPacket(
            srcPort = 51002,
            dstPort = 2083,
            seq = 2003L,
            payload = fullRecord.copyOfRange(3, fullRecord.size),
        )
        assertTrue(com.example.vpn.tunnel.TlsSniInspector.looksLikeTlsClientHelloStart(seg1Early, seg1Early.size, 20))
        assertNull(reassembler.inspectIpv4TcpPacket(seg1Early, seg1Early.size, nowMs = 2_000L))
        assertTrue(reassembler.hasPendingFlow(seg2Early, seg2Early.size, 20))
        assertEquals(
            "custom-tls.example.org",
            reassembler.inspectIpv4TcpPacket(seg2Early, seg2Early.size, nowMs = 2_010L),
        )
        assertFalse(reassembler.hasPendingFlow(seg2Early, seg2Early.size, 20))

        // 3. Fragmented ClientHello split mid-extensions (e.g. ML-KEM/Kyber 2-segment split) on port 443
        val splitAt = 75
        val seg1Mid = buildIpv4TcpPacket(
            srcPort = 51003,
            dstPort = 443,
            seq = 3000L,
            payload = fullRecord.copyOfRange(0, splitAt),
        )
        val seg2Mid = buildIpv4TcpPacket(
            srcPort = 51003,
            dstPort = 443,
            seq = 3000L + splitAt,
            payload = fullRecord.copyOfRange(splitAt, fullRecord.size),
        )
        assertNull(reassembler.inspectIpv4TcpPacket(seg1Mid, seg1Mid.size, nowMs = 3_000L))
        assertEquals(
            "custom-tls.example.org",
            reassembler.inspectIpv4TcpPacket(seg2Mid, seg2Mid.size, nowMs = 3_020L),
        )

        // 4. Steady-state TLS Application Data (0x17) must be rejected immediately on fast path
        val appData = byteArrayOf(0x17, 0x03, 0x03, 0x00, 0x10) + ByteArray(16) { 0x42 }
        val appDataPkt = buildIpv4TcpPacket(srcPort = 51004, dstPort = 443, seq = 4000L, payload = appData)
        assertFalse(com.example.vpn.tunnel.TlsSniInspector.looksLikeTlsClientHelloStart(appDataPkt, appDataPkt.size, 20))
        assertNull(reassembler.inspectIpv4TcpPacket(appDataPkt, appDataPkt.size, nowMs = 4_000L))
    }

    @Test
    fun settingsSearchIndex_unlocksAllSettingsConsistentWithMainMenu() {
        val previouslyLockedIds = setOf(
            "bypass_method",
            "bypass_sliding_tunnel",
            "bypass_mtu_ipv6",
            "dns_mode_doh",
            "split_tunneling_apps",
            "split_tunneling_domains",
        )
        val itemsById = com.example.feature.settings.SettingsSearchIndex.allItems.associateBy { it.id }
        previouslyLockedIds.forEach { id ->
            val item = itemsById[id]
            assertNotNull("Expected search item $id to exist", item)
            assertFalse(
                "Search item $id must not be blocked while VPN is connected",
                item!!.requiresDisconnectedVpn,
            )
        }
        assertTrue(
            "No search entry should be locked when SettingsScreen allows opening all screens during active VPN",
            com.example.feature.settings.SettingsSearchIndex.allItems.none { it.requiresDisconnectedVpn },
        )
    }
}



