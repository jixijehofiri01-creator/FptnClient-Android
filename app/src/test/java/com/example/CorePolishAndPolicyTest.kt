package com.example

import com.example.domain.adaway.AdAwayDomainCategory
import com.example.domain.adaway.AdAwayDomainClassifier
import com.example.domain.model.DailySniRotator
import com.example.domain.model.FptnServer
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnSettings
import com.example.feature.settings.SettingsSearchIndex
import com.example.navigation.FptnRoutes
import com.example.vpn.service.VpnDailySniController
import com.example.vpn.service.VpnServerSelectionPolicy
import com.example.vpn.service.VpnStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CorePolishAndPolicyTest {

    private val serverDe = FptnServer(
        id = 1L,
        profileId = 1L,
        profileName = "Main",
        name = "🇩🇪 Frankfurt",
        host = "de.example.net",
        port = 443,
        md5Fingerprint = "1111",
        pingMs = 180,
    )

    private val serverNl = FptnServer(
        id = 2L,
        profileId = 1L,
        profileName = "Main",
        name = "🇳🇱 Amsterdam",
        host = "nl.example.net",
        port = 443,
        md5Fingerprint = "2222",
        pingMs = 45,
    )

    @Test
    fun settingsSearch_matchesBothRussianAndEnglishRegardlessOfLocale() {
        val queriesAndExpectedRoutes = listOf(
            "sni" to FptnRoutes.SETTINGS_BYPASS,
            "сни" to FptnRoutes.SETTINGS_BYPASS,
            "маскировка" to FptnRoutes.SETTINGS_BYPASS,
            "24" to FptnRoutes.SETTINGS_BYPASS,
            "adaway" to FptnRoutes.SETTINGS_ADAWAY,
            "реклама" to FptnRoutes.SETTINGS_ADAWAY,
            "kill switch" to FptnRoutes.SETTINGS_ADDITIONAL,
            "amoled" to FptnRoutes.SETTINGS_APPEARANCE,
            "амолед" to FptnRoutes.SETTINGS_APPEARANCE,
            "hotspot" to FptnRoutes.SETTINGS_HOTSPOT,
            "раздача" to FptnRoutes.SETTINGS_HOTSPOT,
            "mtu" to FptnRoutes.SETTINGS_BYPASS,
            "бэкап" to FptnRoutes.SETTINGS_BACKUP,
            "dns log" to FptnRoutes.SETTINGS_ADAWAY,
        )
        for ((query, expectedRoute) in queriesAndExpectedRoutes) {
            val results = SettingsSearchIndex.search(query)
            assertTrue("Expected non-empty results for '$query'", results.isNotEmpty())
            assertTrue(
                "Expected route $expectedRoute in results for '$query', got ${results.map { it.route }}",
                results.any { it.route == expectedRoute },
            )
        }
        assertTrue(SettingsSearchIndex.search("   ").isEmpty())
    }

    @Test
    fun dailySniController_rotatesAfter24HoursAndRespectsManualLock() {
        val baseTime = 1_700_000_000_000L
        val defaults = VpnSettings()
        assertTrue("Global 24h SNI rotation must be ON by default", defaults.autoRotateSniDaily)

        // Before 24h elapsed -> no rotation
        val freshSettings = defaults.copy(
            customSni = "vk.com",
            lastDailySniRotationMillis = baseTime,
        )
        val before24h = VpnDailySniController.evaluate(
            settings = freshSettings,
            nowMillis = baseTime + DailySniRotator.MILLIS_PER_DAY - 10_000L,
        )
        assertFalse(before24h.shouldUpdate)
        assertEquals("vk.com", before24h.nextSni)

        // After 24h elapsed -> rotates to a distinct SNI
        val after24h = VpnDailySniController.evaluate(
            settings = freshSettings,
            nowMillis = baseTime + DailySniRotator.MILLIS_PER_DAY + 1_000L,
        )
        assertTrue(after24h.shouldUpdate)
        assertTrue(after24h.rotatedSniValue)
        assertNotEquals("vk.com", after24h.nextSni)

        // Locked manual SNI -> never overwritten
        val lockedSettings = freshSettings.copy(
            manualOverrides = setOf(ManualOverrideKey.CUSTOM_SNI),
        )
        val lockedEval = VpnDailySniController.evaluate(
            settings = lockedSettings,
            nowMillis = baseTime + DailySniRotator.MILLIS_PER_DAY * 3L,
        )
        assertFalse(lockedEval.shouldUpdate)
        assertEquals("vk.com", lockedEval.nextSni)

        // Explicit immediate rotation picks distinct SNI
        val immediate = VpnDailySniController.rotateImmediately(
            settings = freshSettings,
            nowMillis = baseTime + 5_000L,
            salt = 42L,
        )
        assertTrue(immediate.shouldUpdate)
        assertNotEquals("vk.com", immediate.nextSni)
    }

    @Test
    fun serverSelectionPolicy_holdsActiveServerOnReconnectAndBlocksSilentFailover() {
        val autoSettings = VpnSettings(
            selectedServerId = null,
            autoSelectBestServer = true,
            autoFailoverServer = false,
        )
        assertFalse(VpnServerSelectionPolicy.shouldAutoFailover(autoSettings))

        // Even though serverNl has much lower ping (45ms vs 180ms), reconnect keeps active serverDe
        val chosenOnReconnect = VpnServerSelectionPolicy.resolveTargetServer(
            allServers = listOf(serverDe, serverNl),
            settings = autoSettings,
            requestedServerId = -1L,
            activeServer = serverDe,
            isServerSwitch = false,
        )
        assertEquals(serverDe.id, chosenOnReconnect?.id)

        // Initial fresh connect with no active server picks fastest ping (serverNl)
        val chosenInitial = VpnServerSelectionPolicy.resolveTargetServer(
            allServers = listOf(serverDe, serverNl),
            settings = autoSettings,
            requestedServerId = -1L,
            activeServer = null,
            isServerSwitch = false,
        )
        assertEquals(serverNl.id, chosenInitial?.id)
    }

    @Test
    fun adAwayDomainClassifier_classifiesAndBuildsWildcardsAccurately() {
        assertEquals(AdAwayDomainCategory.AD, AdAwayDomainClassifier.classify("googleads.g.doubleclick.net"))
        assertEquals(AdAwayDomainCategory.AD, AdAwayDomainClassifier.classify("an.yandex.ru"))
        assertEquals(AdAwayDomainCategory.TRACKER, AdAwayDomainClassifier.classify("mc.yandex.ru"))
        assertEquals(AdAwayDomainCategory.TRACKER, AdAwayDomainClassifier.classify("inapps.appsflyer.com"))
        assertEquals(AdAwayDomainCategory.TELEMETRY, AdAwayDomainClassifier.classify("reports.crashlytics.com"))
        assertEquals(AdAwayDomainCategory.CLEAN, AdAwayDomainClassifier.classify("api.github.com"))

        assertEquals("*.example.com", AdAwayDomainClassifier.wildcardAllowPattern("cdn.ads.example.com"))
        assertEquals("*.example.co.uk", AdAwayDomainClassifier.wildcardAllowPattern("sub.example.co.uk"))
    }

    @Test
    fun vpnStateHolder_preservesTransitionCycleAcrossReconnectAttempts() {
        VpnStateHolder.updateState(VpnConnectionState.Disconnected)
        VpnStateHolder.updateState(VpnConnectionState.Connecting(serverDe))
        val cycle1 = VpnStateHolder.currentTransitionCycleId()
        assertFalse(VpnStateHolder.hasPlayedZoomOutForCurrentCycle())

        VpnStateHolder.markZoomOutPlayedForCurrentCycle()
        assertTrue(VpnStateHolder.hasPlayedZoomOutForCurrentCycle())

        // Reconnect attempts within the same in-flight cycle must NOT reset zoom-out flag
        VpnStateHolder.updateState(VpnConnectionState.Reconnecting(serverDe, attempt = 1, maxAttempts = 15, reason = "timeout"))
        VpnStateHolder.updateState(VpnConnectionState.Reconnecting(serverDe, attempt = 2, maxAttempts = 15, reason = "timeout"))
        VpnStateHolder.updateState(VpnConnectionState.WaitingForNetwork(serverDe))
        assertEquals(cycle1, VpnStateHolder.currentTransitionCycleId())
        assertTrue(VpnStateHolder.hasPlayedZoomOutForCurrentCycle())

        // Leaving flight (Disconnected) and starting a brand-new connection increments cycle
        VpnStateHolder.updateState(VpnConnectionState.Disconnected)
        VpnStateHolder.updateState(VpnConnectionState.Connecting(serverNl))
        assertTrue(VpnStateHolder.currentTransitionCycleId() > cycle1)
        assertFalse(VpnStateHolder.hasPlayedZoomOutForCurrentCycle())
    }
}
