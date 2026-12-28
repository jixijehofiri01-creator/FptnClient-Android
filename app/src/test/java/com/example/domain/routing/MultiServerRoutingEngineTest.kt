package com.example.domain.routing

import com.example.domain.model.ServerRoutingRule
import com.example.domain.model.ServerRoutingRuleCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiServerRoutingEngineTest {

    @Test
    fun apexDomainMatchesSubdomainsAndEcosystemSiblings() {
        val rule = ServerRoutingRule(
            id = "r_google",
            name = "Google to US",
            targetServerId = 20L,
            includeRelatedDomains = true,
            domains = setOf("google.com"),
        )

        val dRoot = MultiServerRoutingEngine.decide(domain = "google.com", rules = listOf(rule))
        val dSub = MultiServerRoutingEngine.decide(domain = "gemini.google.com", rules = listOf(rule))
        val dDeepSub = MultiServerRoutingEngine.decide(domain = "a.b.gemini.google.com", rules = listOf(rule))
        val dGmail = MultiServerRoutingEngine.decide(domain = "mail.gmail.com", rules = listOf(rule))
        val dYoutube = MultiServerRoutingEngine.decide(domain = "www.youtube.com", rules = listOf(rule))
        val dUnrelated = MultiServerRoutingEngine.decide(domain = "example.org", rules = listOf(rule))

        assertEquals(20L, dRoot.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_DOMAIN_DIRECT, dRoot.reason)
        assertEquals(20L, dSub.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_DOMAIN_SUBDOMAIN, dSub.reason)
        assertEquals(20L, dDeepSub.targetServerId)
        assertEquals(20L, dGmail.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_DOMAIN_ECOSYSTEM, dGmail.reason)
        assertEquals(20L, dYoutube.targetServerId)
        assertNull(dUnrelated.targetServerId)
        assertEquals(MultiServerDecisionReason.MAIN_DEFAULT, dUnrelated.reason)
    }

    @Test
    fun genericNonGoogleEcosystemsAndArbitraryDomainsWork() {
        val openaiRule = ServerRoutingRule(
            id = "r_openai",
            targetServerId = 30L,
            includeRelatedDomains = true,
            domains = setOf("openai.com"),
        )
        val discordRule = ServerRoutingRule(
            id = "r_discord",
            targetServerId = 40L,
            includeRelatedDomains = true,
            domains = setOf("discord.com"),
        )
        val customRule = ServerRoutingRule(
            id = "r_custom",
            targetServerId = 50L,
            includeRelatedDomains = true,
            domains = setOf("mycustomsite.io"),
        )
        val rules = listOf(openaiRule, discordRule, customRule)

        assertEquals(30L, MultiServerRoutingEngine.decide(domain = "chatgpt.com", rules = rules).targetServerId)
        assertEquals(30L, MultiServerRoutingEngine.decide(domain = "cdn.oaistatic.com", rules = rules).targetServerId)
        assertEquals(40L, MultiServerRoutingEngine.decide(domain = "discord.gg", rules = rules).targetServerId)
        assertEquals(50L, MultiServerRoutingEngine.decide(domain = "api.v2.mycustomsite.io", rules = rules).targetServerId)
        assertNull(MultiServerRoutingEngine.decide(domain = "othercustomsite.io", rules = rules).targetServerId)
    }

    @Test
    fun specificSubdomainStrictlyScopesToOwnBranchOnly() {
        val geminiOnly = ServerRoutingRule(
            id = "r_gemini",
            targetServerId = 25L,
            includeRelatedDomains = true,
            domains = setOf("gemini.google.com"),
        )

        val dExact = MultiServerRoutingEngine.decide(domain = "gemini.google.com", rules = listOf(geminiOnly))
        val dChild = MultiServerRoutingEngine.decide(domain = "api.gemini.google.com", rules = listOf(geminiOnly))
        val dDrive = MultiServerRoutingEngine.decide(domain = "drive.google.com", rules = listOf(geminiOnly))
        val dRoot = MultiServerRoutingEngine.decide(domain = "google.com", rules = listOf(geminiOnly))
        val dGmail = MultiServerRoutingEngine.decide(domain = "gmail.com", rules = listOf(geminiOnly))

        assertEquals(25L, dExact.targetServerId)
        assertEquals(25L, dChild.targetServerId)
        assertNull(dDrive.targetServerId)
        assertNull(dRoot.targetServerId)
        assertNull(dGmail.targetServerId)
        assertFalse(DomainEcosystemRegistry.isApexDomain("gemini.google.com"))
        assertTrue(DomainEcosystemRegistry.isApexDomain("example.co.uk"))
    }

    @Test
    fun perRuleExclusionFallsBackToMainServer() {
        val rule = ServerRoutingRule(
            id = "r_google",
            name = "Google US",
            targetServerId = 20L,
            includeRelatedDomains = true,
            domains = setOf("google.com"),
            excludedDomains = setOf("drive.google.com", "photos.google.com"),
        )

        val dGemini = MultiServerRoutingEngine.decide(domain = "gemini.google.com", rules = listOf(rule))
        val dDrive = MultiServerRoutingEngine.decide(domain = "drive.google.com", rules = listOf(rule))
        val dDriveSub = MultiServerRoutingEngine.decide(domain = "clients6.drive.google.com", rules = listOf(rule))
        val dPhotos = MultiServerRoutingEngine.decide(domain = "photos.google.com", rules = listOf(rule))

        assertEquals(20L, dGemini.targetServerId)
        assertNull(dDrive.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN, dDrive.reason)
        assertNull(dDriveSub.targetServerId)
        assertNull(dPhotos.targetServerId)
    }

    @Test
    fun crossServerOverrideLongestSuffixWins() {
        val googleToServerB = ServerRoutingRule(
            id = "r_google_b",
            targetServerId = 20L,
            includeRelatedDomains = true,
            domains = setOf("google.com"),
        )
        val driveToServerC = ServerRoutingRule(
            id = "r_drive_c",
            targetServerId = 30L,
            includeRelatedDomains = true,
            domains = setOf("drive.google.com"),
        )
        val rules = listOf(googleToServerB, driveToServerC)

        assertEquals(20L, MultiServerRoutingEngine.decide(domain = "gemini.google.com", rules = rules).targetServerId)
        assertEquals(20L, MultiServerRoutingEngine.decide(domain = "gmail.com", rules = rules).targetServerId)
        assertEquals(30L, MultiServerRoutingEngine.decide(domain = "drive.google.com", rules = rules).targetServerId)
        assertEquals(30L, MultiServerRoutingEngine.decide(domain = "upload.drive.google.com", rules = rules).targetServerId)
    }

    @Test
    fun globalExclusionOverridesAllSecondaryRules() {
        val googleRule = ServerRoutingRule(
            id = "r_google",
            targetServerId = 20L,
            domains = setOf("google.com"),
        )
        val driveRule = ServerRoutingRule(
            id = "r_drive",
            targetServerId = 30L,
            domains = setOf("drive.google.com"),
        )

        val decision = MultiServerRoutingEngine.decide(
            domain = "drive.google.com",
            rules = listOf(googleRule, driveRule),
            globalExcludedDomains = setOf("drive.google.com"),
        )

        assertNull(decision.targetServerId)
        assertEquals(MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN, decision.reason)
    }

    @Test
    fun perAppPinningAndDomainExclusionsInteractCleanly() {
        val discordAppRule = ServerRoutingRule(
            id = "r_app_discord",
            targetServerId = 42L,
            appPackages = setOf("com.discord"),
            excludedDomains = setOf("status.discord.com"),
        )

        val pinned = MultiServerRoutingEngine.decide(
            domain = "gateway.discord.gg",
            appPackage = "com.discord",
            rules = listOf(discordAppRule),
        )
        val excludedDomain = MultiServerRoutingEngine.decide(
            domain = "status.discord.com",
            appPackage = "com.discord",
            rules = listOf(discordAppRule),
        )
        val otherApp = MultiServerRoutingEngine.decide(
            domain = "example.com",
            appPackage = "org.mozilla.firefox",
            rules = listOf(discordAppRule),
        )

        assertEquals(42L, pinned.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_APP_PINNED, pinned.reason)
        assertNull(excludedDomain.targetServerId)
        assertEquals(MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN, excludedDomain.reason)
        assertNull(otherApp.targetServerId)
    }

    @Test
    fun codecRoundTripsRulesLosslessly() {
        val original = listOf(
            ServerRoutingRule(
                id = "r1",
                name = "AI Services",
                targetServerId = 101L,
                targetServerLabel = "USA-1",
                enabled = true,
                includeRelatedDomains = true,
                domains = setOf("openai.com", "gemini.google.com"),
                excludedDomains = setOf("drive.google.com"),
                appPackages = setOf("com.openai.chatgpt"),
                excludedAppPackages = setOf("com.android.chrome"),
            ),
        )
        val json = ServerRoutingRuleCodec.encode(original)
        val decoded = ServerRoutingRuleCodec.decode(json)

        assertEquals(original, decoded)
    }
}
