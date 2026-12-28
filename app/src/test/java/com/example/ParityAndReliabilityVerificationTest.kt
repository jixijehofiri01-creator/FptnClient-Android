package com.example

import com.example.domain.model.BypassRegion
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.model.VpnSettings
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.RouteDecision
import com.example.domain.routing.SmartRfRouter
import com.example.vpn.hotspot.VpnHotspotRoutingPlanner
import com.example.vpn.service.PowerLockCoordinator
import com.example.vpn.service.PowerWakeLockHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies upstream parity, server sovereignty, session WakeLock safety,
 * Root DNS/TTL & VPN-chaining rules, universal Hotspot interface discovery & SoftAP credentials,
 * МЭШ/mos.ru direct routing, and clean notification labels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParityAndReliabilityVerificationTest {

    @Test
    fun serverSovereignty_autoFailoverDisabledByDefaultAndNeverOverriddenByPresets() {
        val defaults = VpnSettings()
        assertFalse("autoFailoverServer must be OFF by default", defaults.autoFailoverServer)
        assertFalse("canAutoFailoverOnCriticalOutage must be false by default", defaults.canAutoFailoverOnCriticalOutage())

        // Applying any built-in network preset MUST preserve autoFailoverServer == false
        for (preset in VpnSettings.DEFAULT_NETWORK_PRESETS) {
            val afterPreset = defaults.applyPreset(preset)
            assertFalse(
                "applyPreset(${preset.id}) must NEVER silently turn ON autoFailoverServer",
                afterPreset.autoFailoverServer,
            )
            assertFalse(afterPreset.canAutoFailoverOnCriticalOutage())
        }

        // When user explicitly enables autoFailoverServer, critical-outage failover is permitted
        val explicitlyEnabled = defaults.copy(autoFailoverServer = true)
        assertTrue(explicitlyEnabled.canAutoFailoverOnCriticalOutage())
        assertTrue(
            "applyPreset must also preserve explicitly enabled autoFailoverServer",
            explicitlyEnabled.applyPreset(VpnSettings.DEFAULT_NETWORK_PRESETS.first()).autoFailoverServer,
        )
    }

    @Test
    fun powerLockCoordinator_sessionWakeLockSurvivesTransientOperationRelease() {
        var held = false
        var indefiniteAcquireCount = 0
        var releaseCount = 0
        val fakeHandle = object : PowerWakeLockHandle {
            override val isHeld: Boolean get() = held
            override fun acquire(timeoutMs: Long) {
                held = true
            }
            override fun acquireIndefinite() {
                held = true
                indefiniteAcquireCount++
            }
            override fun release() {
                if (held) {
                    held = false
                    releaseCount++
                }
            }
        }

        val coordinator = PowerLockCoordinator(fakeHandle)
        coordinator.acquireSession()
        assertTrue(coordinator.isSessionHeld())
        assertTrue(held)
        assertEquals(1, indefiniteAcquireCount)

        // Transient operation acquires and releases; must NOT drop the active VPN session WakeLock
        val transientToken = coordinator.acquire(10_000L)
        assertTrue(coordinator.releaseIfOwner(transientToken))
        assertTrue("WakeLock must remain held while VPN session is active", held)
        assertEquals(0, releaseCount)

        // Explicit session release drops WakeLock cleanly
        coordinator.releaseSession()
        assertFalse(coordinator.isSessionHeld())
        assertFalse(held)
        assertEquals(1, releaseCount)
    }

    @Test
    fun safeRootRulePlanner_supportsDnsToggleTtlMangleFakeIpBypassAndNeutralTunNames() {
        assertTrue(
            "All preset TUN names must be neutral (no tun/wg/ppp prefixes)",
            SafeRootRulePlanner.PRESET_TUN_NAMES.none {
                it.startsWith("tun") || it.startsWith("wg") || it.startsWith("ppp")
            },
        )

        val cmds = SafeRootRulePlanner.buildApplyCommands(
            appUid = 10420,
            vpnServerIpv4 = "198.51.100.42",
            tunInterfaceName = "fptn0",
            smartRfEnabled = true,
            dnsRedirectEnabled = false,
            globalTtlEnabled = true,
            globalTtlValue = 64,
        )

        val violations = SafeRootRulePlanner.validateSafety(cmds)
        assertTrue("Safe Root commands must pass validateSafety, got: $violations", violations.isEmpty())

        // FakeIP & CGNAT bypass for secondary VPN chaining
        assertTrue(cmds.any { it.contains("-d 198.18.0.0/15 -j RETURN") })
        assertTrue(cmds.any { it.contains("-d 100.64.0.0/10 -j RETURN") })

        // DNS redirect disabled -> must NOT attach CHAIN_DNS_NAT
        assertFalse(
            "dnsRedirectEnabled=false must not attach FPTN_DNS_NAT",
            cmds.any { it.contains("-A OUTPUT -j ${SafeRootRulePlanner.CHAIN_DNS_NAT}") },
        )

        // Global TTL enabled -> must emit both IPv4 TTL and IPv6 HL inside isolated CHAIN_TTL_MANGLE
        assertTrue(cmds.any { it.contains("iptables") && it.contains(SafeRootRulePlanner.CHAIN_TTL_MANGLE) && it.contains("--ttl-set 64") })
        assertTrue(cmds.any { it.contains("ip6tables") && it.contains(SafeRootRulePlanner.CHAIN_TTL_MANGLE) && it.contains("--hl-set 64") })

        // Non-isolated ip6tables commands MUST still be rejected by validateSafety
        val unsafeViolations = SafeRootRulePlanner.validateSafety(listOf("ip6tables -t filter -F OUTPUT"))
        assertTrue("Unsafe global ip6tables flush must be rejected", unsafeViolations.isNotEmpty())

        // Physical bypass table sync checks UP + active IPv4 state before copying routes
        val syncCmds = SafeRootRulePlanner.buildPhysicalBypassTableSyncCommands("fptn0")
        assertTrue(syncCmds.any { it.contains("addr show dev") && it.contains(" up ") && it.contains("inet ") })
    }

    @Test
    fun hotspotPlanner_discoversUniversalInterfacesAndNeverHardcodesCredentials() {
        val ipRuleSample = """
            0:	from all lookup local
            18000:	from all iif ap_br_wlan2 lookup 1024
            18000:	from all iif swlan0 lookup 1024
            18000:	from all iif custom_tether0 lookup 1024
            32766:	from all lookup main
        """.trimIndent()

        val ruleIfaces = VpnHotspotRoutingPlanner.parseTetheringRuleInterfaces(ipRuleSample)
        assertTrue(ruleIfaces.contains("ap_br_wlan2"))
        assertTrue(ruleIfaces.contains("swlan0"))
        assertTrue(ruleIfaces.contains("custom_tether0"))

        val ipLinkSample = """
            1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 state UNKNOWN
            12: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 state UP
            18: ap_br_wlan2: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 state UP
            22: oem_bridge9: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 state UP
        """.trimIndent()
        val ipAddrSample = """
            12: wlan0    inet 192.168.1.44/24 scope global wlan0
            18: ap_br_wlan2    inet 192.168.43.1/24 scope global ap_br_wlan2
            22: oem_bridge9    inet 10.42.0.1/24 scope global oem_bridge9
        """.trimIndent()

        val discovered = VpnHotspotRoutingPlanner.parseIpAddrInterfaces(
            output = ipAddrSample,
            tetheringRuleIfaces = ruleIfaces,
            manualInterfaces = setOf("oem_bridge9"),
        )
        assertTrue("OEM bridge ap_br_wlan2 must be discovered", discovered.any { it.name == "ap_br_wlan2" })
        assertTrue("Manual interface oem_bridge9 must be discovered", discovered.any { it.name == "oem_bridge9" })
        assertTrue("Tethering rule interface custom_tether0 must be discovered", discovered.any { it.name == "custom_tether0" })

        val allCandidates = VpnHotspotRoutingPlanner.parseAllCandidateInterfaces(
            ipAddrOutput = ipAddrSample,
            ipLinkOutput = ipLinkSample,
        )
        assertTrue(allCandidates.any { it.name == "oem_bridge9" })
        assertFalse("Loopback lo must never be a hotspot candidate", allCandidates.any { it.name == "lo" })

        // SoftAP command with system config MUST NOT hardcode FPTN-Hotspot / fptn12345
        val sysCmd = VpnHotspotRoutingPlanner.buildSoftApStartCommand(
            useSystemConfig = true,
            customSsid = "",
            customPassword = "",
            band = HotspotBand.AUTO,
            security = HotspotSecurity.WPA2,
        ).getOrThrow()
        assertFalse(sysCmd.contains("FPTN-Hotspot"))
        assertFalse(sysCmd.contains("fptn12345"))

        // SoftAP command with custom credentials must sanitize shell metacharacters
        val customCmd = VpnHotspotRoutingPlanner.buildSoftApStartCommand(
            useSystemConfig = false,
            customSsid = "MyHotspot;rm -rf /",
            customPassword = "StrongPass1234`id`",
            band = HotspotBand.BAND_5_GHZ,
            security = HotspotSecurity.WPA3,
        ).getOrThrow()
        assertFalse(customCmd.contains(";"))
        assertFalse(customCmd.contains("`"))
        assertTrue(customCmd.contains("MyHotspot"))
        assertTrue(customCmd.contains("StrongPass1234"))
        assertTrue(customCmd.contains("-b 5"))
        assertTrue(customCmd.contains("wpa3"))
    }

    @Test
    fun smartRfRouter_alwaysRoutesMeshAndMosRuDirectAndNotificationLabelsAreReadable() {
        val mandatory = SmartRfRouter.mandatoryMeshAndGovDirectDomains
        assertTrue(mandatory.contains("mos.ru"))
        assertTrue(mandatory.contains("school.mos.ru"))
        assertTrue(mandatory.contains("dnevnik.mos.ru"))
        assertTrue(mandatory.contains("uchebnik.mos.ru"))
        assertTrue(mandatory.contains("login.mos.ru"))

        assertEquals(
            RouteDecision.DIRECT_RF,
            SmartRfRouter.decideForDomain("school.mos.ru", smartRfEnabled = true, bypassRegion = BypassRegion.RUSSIA),
        )
        assertEquals(
            RouteDecision.DIRECT_RF,
            SmartRfRouter.decideForDomain("dnevnik.mos.ru", smartRfEnabled = true, bypassRegion = BypassRegion.RUSSIA),
        )
        assertEquals(
            RouteDecision.DIRECT_RF,
            SmartRfRouter.decideForDomain("sub.uchebnik.mos.ru", smartRfEnabled = true, bypassRegion = BypassRegion.RUSSIA),
        )

        NotificationDisplayMode.entries.forEach { mode ->
            assertFalse(
                "Notification titleRu must be human-readable without raw debug labels: ${mode.titleRu}",
                mode.titleRu.contains("ULTRA", ignoreCase = true) || mode.titleRu.contains("STEALTH", ignoreCase = true),
            )
        }
    }

    @Test
    fun backupCodecOfficialParityAndNewFields_roundTripCleanly() {
        val custom = VpnSettings(
            bypassMethod = com.example.domain.model.BypassMethod.SNI_REALITY,
            sniSpoofingMode = com.example.domain.model.SniSpoofingMode.SNI_REALITY_CHROME_149,
            customSni = "www.google.com",
            rootDnsRedirectEnabled = false,
            rootGlobalTtlEnabled = true,
            rootGlobalTtlValue = 65,
            glowBarMode = com.example.domain.model.GlowBarMode.SLIDER_TRACK,
        )

        val fullJson = com.example.data.repository.BackupCodec.encode(emptyList(), custom)
        val decodedFull = com.example.data.repository.BackupCodec.decode(fullJson).getOrThrow().settings
        assertFalse(decodedFull.rootDnsRedirectEnabled)
        assertTrue(decodedFull.rootGlobalTtlEnabled)
        assertEquals(65, decodedFull.rootGlobalTtlValue)
        assertEquals(com.example.domain.model.GlowBarMode.SLIDER_TRACK, decodedFull.glowBarMode)

        val officialJson = com.example.data.repository.BackupCodec.encodeOfficialCompatible(emptyList(), custom)
        assertTrue(officialJson.contains("bypass_censorship_method"))
        assertTrue(officialJson.contains("sni_spoofing_mode"))
        val decodedOfficial = com.example.data.repository.BackupCodec.decode(officialJson).getOrThrow().settings
        assertEquals(com.example.domain.model.BypassMethod.SNI_REALITY, decodedOfficial.bypassMethod)
        assertEquals(com.example.domain.model.SniSpoofingMode.SNI_REALITY_CHROME_149, decodedOfficial.sniSpoofingMode)
        assertEquals("www.google.com", decodedOfficial.customSni)

        // Official fptnb:// base64 token embedded in plain text must import cleanly via BackupCodec.decode
        val samplePayloadJson =
            """{"version":1,"service_name":"FPTN","username":"u","password":"p","servers":[{"name":"NL","host":"1.2.3.4","port":443,"md5_fingerprint":"0123456789abcdef0123456789abcdef"}]}"""
        val b64 = java.util.Base64.getEncoder().encodeToString(samplePayloadJson.toByteArray(Charsets.UTF_8))
        val decodedFromFptnbText = com.example.data.repository.BackupCodec.decode(
            "Here is my official token fptnb://$b64 thanks!",
        ).getOrThrow()
        assertEquals(1, decodedFromFptnbText.profiles.size)
        assertTrue(decodedFromFptnbText.profiles.first().rawToken.startsWith("fptnb://"))
    }

    @Test
    fun waterWaveController_updatesActionRippleAndWaveTelemetry() {
        val controller = com.example.core.ui.effects.WaterWaveController()
        assertEquals(0, controller.waveId)
        assertEquals(0, controller.actionPulseId)

        controller.triggerActionRipple(isConnect = true)
        assertEquals(0, controller.waveId)
        assertEquals(1, controller.actionPulseId)
        assertTrue(controller.isConnectWave)

        controller.triggerWave(androidx.compose.ui.geometry.Offset(120f, 340f), isConnect = false)
        assertEquals(1, controller.waveId)
        assertEquals(2, controller.actionPulseId)
        assertFalse(controller.isConnectWave)
    }

    @Test
    fun vpnHotspotRoutingPlanner_enforcesOffloadDisableDnsDnatIpv6GuardKillSwitchAndAospTable() {
        val downstream = listOf(
            com.example.vpn.hotspot.HotspotDownstreamInterface(
                name = "ap_br_wlan2",
                ipv4Address = "192.168.43.1",
                prefixLength = 24,
                subnetCidr = "192.168.43.0/24",
                kind = com.example.vpn.hotspot.HotspotInterfaceKind.WIFI_AP,
            ),
        )
        val startCmds = com.example.vpn.hotspot.VpnHotspotRoutingPlanner.buildStartCommands(
            downstreamInterfaces = downstream,
            upstreamInterface = "tun0",
            upstreamTable = "1025",
            bypassCarrierTtl = true,
            ttlValue = 64,
            killSwitchEnabled = true,
            disableTetherOffload = true,
            redirectDnsToVpn = true,
            vpnDnsIpv4 = "172.20.0.1",
            blockIpv6Leak = true,
        )
        assertTrue(startCmds.any { it.contains("tether_offload_disabled 1") })
        assertTrue(startCmds.any { it.contains("ndc ipfwd enable vpnhotspot") })
        assertTrue(startCmds.any { it.contains("-A vpnhotspot_dns -i ap_br_wlan2 -p udp --dport 53 -j DNAT --to-destination 172.20.0.1:53") })
        assertTrue(startCmds.any { it.contains("-A vpnhotspot_dns -i ap_br_wlan2 -p tcp --dport 53 -j DNAT --to-destination 172.20.0.1:53") })
        assertTrue(startCmds.any { it.contains("ip6tables -w -t filter -A vpnhotspot_fwd6 -i ap_br_wlan2 -j REJECT") })
        assertTrue(startCmds.any { it.contains("ip -6 rule add iif ap_br_wlan2 unreachable pref 17901") })
        assertTrue(startCmds.any { it.contains("ip rule add iif ap_br_wlan2 lookup 1025 pref 17900") })
        assertTrue(startCmds.any { it.contains("ip rule add iif ap_br_wlan2 unreachable pref 17905") })

        val stopCmds = com.example.vpn.hotspot.VpnHotspotRoutingPlanner.buildStopCommands(listOf("ap_br_wlan2"))
        assertTrue(stopCmds.any { it.contains("ip rule del iif ap_br_wlan2 pref 17905") })
        assertTrue(stopCmds.any { it.contains("ip -6 rule del iif ap_br_wlan2 pref 17901") })
        assertTrue(stopCmds.any { it.contains("-X vpnhotspot_dns") })
        assertTrue(stopCmds.any { it.contains("-X vpnhotspot_fwd6") })
        assertTrue(stopCmds.any { it.contains("ndc ipfwd disable vpnhotspot") })

        // Verify AOSP Netd (1000 + ifindex) table ID fallback from `ip -o link show`
        val aospTable = com.example.vpn.hotspot.VpnHotspotRoutingPlanner.parseUpstreamTable(
            ipRouteAllOutput = "",
            ipRuleOutput = "",
            upstreamInterface = "tun0",
            ipLinkOutput = "27: tun0: <POINTOPOINT,MULTICAST,NOARP,UP,LOWER_UP> mtu 1400",
        )
        assertEquals("1027", aospTable)
    }

    @Test
    fun multiServerRoutingEngine_allowsMainCurrentServerRuleToOverrideBroaderSecondaryRule() {
        val broadSecondary = com.example.domain.model.ServerRoutingRule(
            id = "r_google_us",
            name = "Google via US",
            targetServerId = 20L,
            domains = setOf("google.com"),
            includeRelatedDomains = false,
        )
        val specificMain = com.example.domain.model.ServerRoutingRule(
            id = "r_drive_main",
            name = "Drive via Main",
            targetServerId = com.example.domain.model.ServerRoutingRule.TARGET_MAIN_SERVER,
            domains = setOf("drive.google.com"),
            includeRelatedDomains = false,
        )
        val rules = listOf(broadSecondary, specificMain)
        val compiled = com.example.domain.routing.MultiServerRoutingEngine.compile(rules)

        val dBroad = com.example.domain.routing.MultiServerRoutingEngine.decide(domain = "mail.google.com", rules = rules)
        assertEquals(20L, dBroad.targetServerId)
        assertEquals(dBroad, compiled.decide(domain = "mail.google.com"))

        // More specific rule targeting TARGET_MAIN_SERVER (0L) wins and routes via Main server (targetServerId = null)
        val dSpecific = com.example.domain.routing.MultiServerRoutingEngine.decide(domain = "drive.google.com", rules = rules)
        assertEquals(null, dSpecific.targetServerId)
        assertEquals("r_drive_main", dSpecific.matchedRuleId)
        assertEquals(dSpecific, compiled.decide(domain = "drive.google.com"))
    }

    @Test
    fun oledThemeMode_roundTripsCleanlyThroughBackupCodec() {
        val custom = VpnSettings(themeMode = com.example.domain.model.ThemeMode.OLED)
        val json = com.example.data.repository.BackupCodec.encode(emptyList(), custom)
        val decoded = com.example.data.repository.BackupCodec.decode(json).getOrThrow().settings
        assertEquals(com.example.domain.model.ThemeMode.OLED, decoded.themeMode)
    }

    @Test
    fun materialPaletteAndOriginalFptnSettingsMode_defaultAndRoundTrip() {
        val defaults = VpnSettings()
        assertEquals(com.example.domain.model.MaterialPalettePreset.DYNAMIC, defaults.materialPalette)
        assertFalse(defaults.originalFptnSettingsOnly)

        val custom = VpnSettings(
            materialPalette = com.example.domain.model.MaterialPalettePreset.LAVENDER,
            originalFptnSettingsOnly = true,
            dynamicColor = false,
        )
        val json = com.example.data.repository.BackupCodec.encode(emptyList(), custom)
        val decoded = com.example.data.repository.BackupCodec.decode(json).getOrThrow().settings
        assertEquals(com.example.domain.model.MaterialPalettePreset.LAVENDER, decoded.materialPalette)
        assertTrue(decoded.originalFptnSettingsOnly)
        assertFalse(decoded.dynamicColor)
    }

    @Test
    fun originalFptnTutorialPreset_resolvesAllTopics() {
        val ids = com.example.feature.onboarding.TutorialCatalog.originalFptnTopicIds
        assertTrue(ids.isNotEmpty())
        assertTrue("original_fptn_mode" in ids)
        ids.forEach { id ->
            val topic = com.example.feature.onboarding.TutorialCatalog.findById(id)
            assertTrue("Missing TutorialTopic for id=$id", topic != null)
        }
    }

    @Test
    fun networkPresetSwitchGuard_rejectsCaptivePortalAndRechecksNewWifiOrPostLogin() {
        val guard = com.example.domain.vpn.NetworkPresetSwitchGuard()

        // 1. Working validated 4G cellular uplink
        val cellDecision = guard.onNetworkObserved(
            networkKey = "net_cell_1",
            linkSignature = "10.128.0.5",
            transport = com.example.domain.model.NetworkPresetTrigger.MOBILE,
            isValidated = true,
            isCaptivePortal = false,
        )
        assertEquals(com.example.domain.vpn.PresetProbeDecision.SHOULD_PROBE, cellDecision)
        assertTrue(
            guard.recordProbeVerdict(
                networkKey = "net_cell_1",
                linkSignature = "10.128.0.5",
                transport = com.example.domain.model.NetworkPresetTrigger.MOBILE,
                verdict = com.example.domain.vpn.NetworkProbeVerdict.USABLE,
            ),
        )

        // 2. Phone joins an open Wi-Fi #1 with captive portal login page -> MUST be rejected, 4G stays active!
        val captiveDecision = guard.onNetworkObserved(
            networkKey = "net_wifi_captive",
            linkSignature = "192.168.100.22",
            transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
            isValidated = false,
            isCaptivePortal = true,
        )
        assertEquals(com.example.domain.vpn.PresetProbeDecision.SKIP_KNOWN_UNUSABLE, captiveDecision)
        assertTrue(guard.isKnownUnusable("net_wifi_captive"))
        assertEquals("net_cell_1", guard.selectBestUsableNetwork()?.networkKey)

        // 3. Unvalidated Wi-Fi #2 appears (no captive flag yet) -> guard asks to probe -> probe fails -> stays on 4G!
        val unvalDecision = guard.onNetworkObserved(
            networkKey = "net_wifi_broken",
            linkSignature = "172.16.40.8",
            transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
            isValidated = false,
            isCaptivePortal = false,
        )
        assertEquals(com.example.domain.vpn.PresetProbeDecision.SHOULD_PROBE, unvalDecision)
        assertFalse(
            guard.recordProbeVerdict(
                networkKey = "net_wifi_broken",
                linkSignature = "172.16.40.8",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                verdict = com.example.domain.vpn.NetworkProbeVerdict.CAPTIVE_PORTAL,
            ),
        )
        assertEquals("net_cell_1", guard.selectBestUsableNetwork()?.networkKey)
        // Re-observing same broken Wi-Fi without validation stays skipped (no thrashing)
        assertEquals(
            com.example.domain.vpn.PresetProbeDecision.SKIP_KNOWN_UNUSABLE,
            guard.onNetworkObserved(
                networkKey = "net_wifi_broken",
                linkSignature = "172.16.40.8",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                isValidated = false,
                isCaptivePortal = false,
            ),
        )

        // 4. User finishes captive-portal login on Wi-Fi #2 -> Android reports isValidated=true -> auto re-check triggers!
        assertEquals(
            com.example.domain.vpn.PresetProbeDecision.SHOULD_PROBE,
            guard.onNetworkObserved(
                networkKey = "net_wifi_broken",
                linkSignature = "172.16.40.8",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                isValidated = true,
                isCaptivePortal = false,
            ),
        )
        assertTrue(
            guard.recordProbeVerdict(
                networkKey = "net_wifi_broken",
                linkSignature = "172.16.40.8",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                verdict = com.example.domain.vpn.NetworkProbeVerdict.USABLE,
            ),
        )
        assertEquals("net_wifi_broken", guard.selectBestUsableNetwork()?.networkKey)

        // 5. User switches to a DIFFERENT Wi-Fi #3 -> fresh probe runs automatically!
        guard.onNetworkLost("net_wifi_broken")
        assertEquals(
            com.example.domain.vpn.PresetProbeDecision.SHOULD_PROBE,
            guard.onNetworkObserved(
                networkKey = "net_wifi_good",
                linkSignature = "192.168.1.55",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                isValidated = true,
                isCaptivePortal = false,
            ),
        )
        assertTrue(
            guard.recordProbeVerdict(
                networkKey = "net_wifi_good",
                linkSignature = "192.168.1.55",
                transport = com.example.domain.model.NetworkPresetTrigger.WIFI,
                verdict = com.example.domain.vpn.NetworkProbeVerdict.USABLE,
            ),
        )
        assertEquals("net_wifi_good", guard.selectBestUsableNetwork()?.networkKey)
    }

    @Test
    fun safeRootRulePlanner_zeroDropRefreshAndValidatedPhysicalInterfacePreference() {
        val refreshCmds = SafeRootRulePlanner.buildNetworkRefreshCommands(
            tunInterfaceName = "fptn0",
            clientTunIpv4 = "10.10.0.1",
            mtu = 1360,
            allowSecondaryVpnChaining = true,
            appUid = 10420,
            preferredPhysicalInterface = "rmnet_data0",
        )
        assertTrue(
            "Zero-drop refresh commands must pass strict safety validator",
            SafeRootRulePlanner.validateSafety(refreshCmds).isEmpty(),
        )
        // Must NEVER unconditionally delete active pref 14500 policy rule during refresh
        assertFalse(
            "Must NOT unconditionally delete active fwmark rule during network refresh (causes packet gap)",
            refreshCmds.any { it.trim() == "ip rule del fwmark ${SafeRootRulePlanner.FWMARK_MASK} table ${SafeRootRulePlanner.ROUTING_TABLE_ID} 2>/dev/null || true" },
        )
        // Must idempotently ensure pref 14500 rule exists
        assertTrue(
            refreshCmds.any { it.contains("ip -4 rule show") && it.contains("pref ${SafeRootRulePlanner.RULE_PREF}") },
        )
        // Must honor preferredPhysicalInterface (e.g. validated 4G rmnet_data0 over captive-portal wlan0)
        assertTrue(
            refreshCmds.any { it.contains("_want_dev=\"rmnet_data0\"") && it.contains("_pref_dev") },
        )
        // Must sanitize unsafe physical interface names
        org.junit.Assert.assertNull(SafeRootRulePlanner.sanitizePhysicalInterfaceName("rmnet0;rm -rf /", "fptn0"))
        org.junit.Assert.assertNull(SafeRootRulePlanner.sanitizePhysicalInterfaceName("fptn0", "fptn0"))
        assertEquals("v4-rmnet_data0", SafeRootRulePlanner.sanitizePhysicalInterfaceName("v4-rmnet_data0", "fptn0"))

        val applyCmds = SafeRootRulePlanner.buildApplyCommands(
            appUid = 10420,
            vpnServerIpv4 = "198.51.100.24",
            tunInterfaceName = "fptn0",
            smartRfEnabled = true,
            preferredPhysicalInterface = "v4-rmnet_data0",
        )
        assertTrue(SafeRootRulePlanner.validateSafety(applyCmds).isEmpty())
        assertTrue(
            "FPTN_OUTPUT must immediately RETURN traffic already headed out fptn0",
            applyCmds.any { it.contains("-A ${SafeRootRulePlanner.CHAIN_OUTPUT} -o fptn0 -j RETURN") },
        )
    }

    @Test
    fun errorClassifier_distinguishesFatalAuthFromRetryableTransientErrors() {
        assertTrue(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(401))
        assertTrue(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(403))
        assertFalse(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(0))
        assertFalse(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(600))
        assertFalse(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(609))
        assertFalse(com.example.domain.vpn.VpnErrorClassifier.isFatalAuthError(503))
    }
}
