package com.example.domain.routing

import com.example.domain.model.ServerRoutingRule

enum class MultiServerDecisionReason {
    MAIN_DEFAULT,
    GLOBAL_EXCLUDED_TO_MAIN,
    RULE_EXCLUDED_TO_MAIN,
    RULE_DOMAIN_DIRECT,
    RULE_DOMAIN_SUBDOMAIN,
    RULE_DOMAIN_ECOSYSTEM,
    RULE_APP_PINNED,
}

data class MultiServerDecision(
    /** `null` means route through the currently connected Main VPN server. */
    val targetServerId: Long?,
    val matchedRuleId: String? = null,
    val matchedRuleName: String? = null,
    val matchedPattern: String? = null,
    val reason: MultiServerDecisionReason = MultiServerDecisionReason.MAIN_DEFAULT,
)

/**
 * Deterministic multi-server split-tunneling route evaluator.
 *
 * Precedence order:
 * 1. Global exclusions (`globalExcludedDomains`): ALWAYS route to the currently selected Main VPN server.
 * 2. Domain rules across all enabled [ServerRoutingRule]s using **longest-suffix specificity**:
 *    - Exact / longer domain match ALWAYS beats a broader parent or ecosystem match
 *      (e.g., Rule B `drive.google.com` beats Rule A `google.com`).
 *    - Entering a root/apex domain (e.g. `google.com`, `openai.com`, `discord.com`) automatically
 *      matches all its subdomains (`*.google.com`) PLUS related ecosystem domains when
 *      `includeRelatedDomains = true`.
 *    - Entering a specific subdomain (e.g. `gemini.google.com`) matches ONLY `gemini.google.com`
 *      and `*.gemini.google.com`, never sibling services.
 *    - Per-rule exclusions (`rule.excludedDomains` / `rule.excludedAppPackages`) remove that rule
 *      from matching, allowing either another matching rule to take over or falling back to Main VPN.
 * 3. Per-app pinning (`rule.appPackages`): forces traffic from selected Android apps to the rule's
 *    server unless overridden by a domain rule or excluded by that rule's exclusions.
 * 4. Default: currently connected Main VPN server.
 */
object MultiServerRoutingEngine {

    private data class DomainMatchCandidate(
        val rule: ServerRoutingRule,
        val matchedPattern: String,
        val specificity: Int,
        val isDirectEntry: Boolean,
        val isExactMatch: Boolean,
        val reason: MultiServerDecisionReason,
    )

    fun decide(
        domain: String? = null,
        appPackage: String? = null,
        rules: List<ServerRoutingRule>,
        globalExcludedDomains: Set<String> = emptySet(),
    ): MultiServerDecision {
        val enabledRules = rules.filter { it.enabled && it.targetServerId >= ServerRoutingRule.TARGET_MAIN_SERVER }
        if (enabledRules.isEmpty()) {
            return MultiServerDecision(targetServerId = null, reason = MultiServerDecisionReason.MAIN_DEFAULT)
        }

        val normalizedDomain = domain?.let(DomainEcosystemRegistry::normalizeDomain)
        val normalizedPkg = appPackage?.trim()?.takeIf { it.isNotEmpty() }

        // 1. Global exclusions ALWAYS route to the active Main VPN server
        if (normalizedDomain != null && matchesAnyExclusion(normalizedDomain, globalExcludedDomains)) {
            val matchedGlobal = findMatchingExclusion(normalizedDomain, globalExcludedDomains)
            return MultiServerDecision(
                targetServerId = null,
                matchedPattern = matchedGlobal,
                reason = MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN,
            )
        }

        // 2. Domain / Subdomain / Ecosystem matching with Longest-Suffix Specificity
        var excludedRuleHit: ServerRoutingRule? = null
        var excludedPatternHit: String? = null

        if (normalizedDomain != null) {
            var bestCandidate: DomainMatchCandidate? = null

            for (rule in enabledRules) {
                if (normalizedPkg != null && normalizedPkg in rule.excludedAppPackages) {
                    continue
                }
                val match = matchRuleDomains(normalizedDomain, rule) ?: continue

                // Check per-rule domain exclusions
                val excludedBy = findMatchingExclusion(normalizedDomain, rule.excludedDomains)
                if (excludedBy != null) {
                    if (excludedRuleHit == null) {
                        excludedRuleHit = rule
                        excludedPatternHit = excludedBy
                    }
                    continue
                }

                if (bestCandidate == null || isBetterCandidate(match, bestCandidate)) {
                    bestCandidate = match
                }
            }

            if (bestCandidate != null) {
                return MultiServerDecision(
                    targetServerId = bestCandidate.rule.targetServerId.takeIf { it > ServerRoutingRule.TARGET_MAIN_SERVER },
                    matchedRuleId = bestCandidate.rule.id,
                    matchedRuleName = bestCandidate.rule.name.ifBlank { bestCandidate.rule.targetServerLabel },
                    matchedPattern = bestCandidate.matchedPattern,
                    reason = bestCandidate.reason,
                )
            }
        }

        // 3. Per-App Server Pinning
        if (normalizedPkg != null) {
            for (rule in enabledRules) {
                if (normalizedPkg !in rule.appPackages) continue
                if (normalizedPkg in rule.excludedAppPackages) continue
                if (normalizedDomain != null && matchesAnyExclusion(normalizedDomain, rule.excludedDomains)) {
                    if (excludedRuleHit == null) {
                        excludedRuleHit = rule
                        excludedPatternHit = findMatchingExclusion(normalizedDomain, rule.excludedDomains)
                    }
                    continue
                }
                return MultiServerDecision(
                    targetServerId = rule.targetServerId.takeIf { it > ServerRoutingRule.TARGET_MAIN_SERVER },
                    matchedRuleId = rule.id,
                    matchedRuleName = rule.name.ifBlank { rule.targetServerLabel },
                    matchedPattern = normalizedPkg,
                    reason = MultiServerDecisionReason.RULE_APP_PINNED,
                )
            }
        }

        // 4. Fallback to Main VPN Server
        if (excludedRuleHit != null) {
            return MultiServerDecision(
                targetServerId = null,
                matchedRuleId = excludedRuleHit.id,
                matchedRuleName = excludedRuleHit.name.ifBlank { excludedRuleHit.targetServerLabel },
                matchedPattern = excludedPatternHit,
                reason = MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN,
            )
        }

        return MultiServerDecision(targetServerId = null, reason = MultiServerDecisionReason.MAIN_DEFAULT)
    }

    /**
     * Resolves the highest-priority enabled [ServerRoutingRule] that specifies a per-rule custom
     * DNS (IPv4 or DoH) for [domain] and/or [appPackage]. Works BOTH for standalone Main-Server
     * DNS rules (`targetServerId == 0L`) AND for rules that also route traffic to a secondary server!
     */
    fun findCustomDnsRule(
        domain: String? = null,
        appPackage: String? = null,
        rules: List<ServerRoutingRule>,
        globalExcludedDomains: Set<String> = emptySet(),
    ): ServerRoutingRule? {
        val dnsRules = rules.filter { it.enabled && it.hasCustomDns }
        if (dnsRules.isEmpty()) return null

        val normalizedDomain = domain?.let(DomainEcosystemRegistry::normalizeDomain)
        val normalizedPkg = appPackage?.trim()?.takeIf { it.isNotEmpty() }

        if (normalizedDomain != null && matchesAnyExclusion(normalizedDomain, globalExcludedDomains)) {
            return null
        }

        if (normalizedDomain != null) {
            var bestCandidate: DomainMatchCandidate? = null
            for (rule in dnsRules) {
                if (normalizedPkg != null && normalizedPkg in rule.excludedAppPackages) continue
                val match = matchRuleDomains(normalizedDomain, rule) ?: continue
                if (findMatchingExclusion(normalizedDomain, rule.excludedDomains) != null) continue
                if (bestCandidate == null || isBetterCandidate(match, bestCandidate)) {
                    bestCandidate = match
                }
            }
            if (bestCandidate != null) return bestCandidate.rule
        }

        if (normalizedPkg != null) {
            for (rule in dnsRules) {
                if (normalizedPkg !in rule.appPackages) continue
                if (normalizedPkg in rule.excludedAppPackages) continue
                if (normalizedDomain != null && matchesAnyExclusion(normalizedDomain, rule.excludedDomains)) continue
                return rule
            }
        }
        return null
    }

    /**
     * Collects all unique secondary server IDs referenced by enabled rules that differ from [mainServerId].
     */
    fun requiredSecondaryServerIds(
        rules: List<ServerRoutingRule>,
        mainServerId: Long?,
    ): List<Long> = rules
        .asSequence()
        .filter { it.enabled && it.targetServerId > 0L && it.targetServerId != mainServerId }
        .filter { it.domains.isNotEmpty() || it.appPackages.isNotEmpty() }
        .map { it.targetServerId }
        .distinct()
        .toList()

    /**
     * Collects explicit hostnames (non-wildcard) from enabled rules pointing to [serverId]
     * for optional fast DNS pre-warming right after tunnel connect.
     */
    fun prewarmDomainsForServer(
        rules: List<ServerRoutingRule>,
        serverId: Long,
        maxCount: Int = 24,
    ): List<String> {
        val out = linkedSetOf<String>()
        for (rule in rules) {
            if (!rule.enabled || rule.targetServerId != serverId) continue
            for (raw in rule.domains) {
                val clean = DomainEcosystemRegistry.normalizeDomain(raw) ?: continue
                if (!matchesAnyExclusion(clean, rule.excludedDomains)) {
                    out.add(clean)
                    if (out.size >= maxCount) return out.toList()
                }
            }
        }
        return out.toList()
    }

    private fun matchRuleDomains(
        normalizedDomain: String,
        rule: ServerRoutingRule,
    ): DomainMatchCandidate? {
        var best: DomainMatchCandidate? = null
        for (rawEntry in rule.domains) {
            val entry = DomainEcosystemRegistry.normalizeDomain(rawEntry) ?: continue

            // Direct match (exact or subdomain)
            if (DomainEcosystemRegistry.matchesDomainOrSubdomain(normalizedDomain, entry)) {
                val isExact = normalizedDomain == entry
                val candidate = DomainMatchCandidate(
                    rule = rule,
                    matchedPattern = entry,
                    specificity = entry.length,
                    isDirectEntry = true,
                    isExactMatch = isExact,
                    reason = if (isExact) {
                        MultiServerDecisionReason.RULE_DOMAIN_DIRECT
                    } else {
                        MultiServerDecisionReason.RULE_DOMAIN_SUBDOMAIN
                    },
                )
                if (best == null || isBetterCandidate(candidate, best)) {
                    best = candidate
                }
            }

            // Related ecosystem sibling domains ONLY when entry is an apex domain and option is enabled
            if (rule.includeRelatedDomains && DomainEcosystemRegistry.isApexDomain(entry)) {
                val siblings = DomainEcosystemRegistry.relatedDomainsForApex(entry)
                for (sib in siblings) {
                    if (DomainEcosystemRegistry.matchesDomainOrSubdomain(normalizedDomain, sib)) {
                        val candidate = DomainMatchCandidate(
                            rule = rule,
                            matchedPattern = "$entry → $sib",
                            specificity = sib.length,
                            isDirectEntry = false,
                            isExactMatch = normalizedDomain == sib,
                            reason = MultiServerDecisionReason.RULE_DOMAIN_ECOSYSTEM,
                        )
                        if (best == null || isBetterCandidate(candidate, best)) {
                            best = candidate
                        }
                    }
                }
            }
        }
        return best
    }

    private fun isBetterCandidate(
        candidate: DomainMatchCandidate,
        currentBest: DomainMatchCandidate,
    ): Boolean {
        // 1. Direct explicit subdomain rule ALWAYS beats an ecosystem sibling expansion if candidate is more specific
        //    OR has equal/longer suffix; longest matched suffix wins overall!
        if (candidate.specificity != currentBest.specificity) {
            return candidate.specificity > currentBest.specificity
        }
        // 2. Direct user entry beats auto-expanded ecosystem sibling on tie
        if (candidate.isDirectEntry != currentBest.isDirectEntry) {
            return candidate.isDirectEntry
        }
        // 3. Exact match beats wildcard subdomain match on tie
        if (candidate.isExactMatch != currentBest.isExactMatch) {
            return candidate.isExactMatch
        }
        return false
    }

    private fun matchesAnyExclusion(normalizedDomain: String, exclusions: Set<String>): Boolean =
        findMatchingExclusion(normalizedDomain, exclusions) != null

    private fun findMatchingExclusion(normalizedDomain: String, exclusions: Set<String>): String? {
        for (rawExcl in exclusions) {
            val excl = DomainEcosystemRegistry.normalizeDomain(rawExcl) ?: continue
            if (DomainEcosystemRegistry.matchesDomainOrSubdomain(normalizedDomain, excl)) {
                return excl
            }
            val aliases = DomainEcosystemRegistry.exclusionAliasesFor(excl)
            for (alias in aliases) {
                if (DomainEcosystemRegistry.matchesDomainOrSubdomain(normalizedDomain, alias)) {
                    return "$excl ($alias)"
                }
            }
        }
        return null
    }

    /**
     * Pre-compiled O(labels)/O(1) lookup index over a snapshot of [ServerRoutingRule]s and
     * `globalExcludedDomains`. Produces identical routing decisions to [decide] and
     * [findCustomDnsRule] without per-packet `rules.filter` or per-rule domain normalization,
     * keeping CPU & battery overhead constant even with 100+ rules.
     */
    class CompiledRules internal constructor(
        private val globalExclusionsBySuffix: Map<String, String>,
        private val serverDomainIndex: Map<String, List<IndexedDomainEntry>>,
        private val serverAppIndex: Map<String, List<CompiledRuleEntry>>,
        private val dnsDomainIndex: Map<String, List<IndexedDomainEntry>>,
        private val dnsAppIndex: Map<String, List<CompiledRuleEntry>>,
        val hasServerRules: Boolean,
        val hasCustomDnsRules: Boolean,
    ) {
        internal data class CompiledRuleEntry(
            val rule: ServerRoutingRule,
            val order: Int,
            val excludedDomainSuffixes: Map<String, String>,
        )

        internal data class IndexedDomainEntry(
            val entry: CompiledRuleEntry,
            val pattern: String,
            val matchedLabel: String,
            val specificity: Int,
            val isDirectEntry: Boolean,
        )

        fun decide(
            domain: String? = null,
            appPackage: String? = null,
            appPackagesForUid: Set<String>? = null,
        ): MultiServerDecision {
            if (!hasServerRules) {
                return MultiServerDecision(targetServerId = null, reason = MultiServerDecisionReason.MAIN_DEFAULT)
            }
            val normalizedDomain = domain?.let(DomainEcosystemRegistry::normalizeDomain)
            val normalizedPkg = appPackage?.trim()?.takeIf { it.isNotEmpty() }

            // 1. Global exclusions (O(labels) suffix walk)
            if (normalizedDomain != null && globalExclusionsBySuffix.isNotEmpty()) {
                val matchedGlobal = lookupSuffixLabel(normalizedDomain, globalExclusionsBySuffix)
                if (matchedGlobal != null) {
                    return MultiServerDecision(
                        targetServerId = null,
                        matchedPattern = matchedGlobal,
                        reason = MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN,
                    )
                }
            }

            var excludedRuleHit: CompiledRuleEntry? = null
            var excludedPatternHit: String? = null

            // 2. Domain / Subdomain / Ecosystem matching with Longest-Suffix Specificity (O(labels))
            if (normalizedDomain != null && serverDomainIndex.isNotEmpty()) {
                var bestCandidate: DomainMatchCandidate? = null
                var bestOrder = Int.MAX_VALUE

                walkDomainSuffixes(normalizedDomain) { suffix ->
                    val hits = serverDomainIndex[suffix] ?: return@walkDomainSuffixes
                    for (hit in hits) {
                        val rule = hit.entry.rule
                        if (isPkgExcluded(rule, normalizedPkg, appPackagesForUid)) continue
                        val excludedBy = lookupSuffixLabel(normalizedDomain, hit.entry.excludedDomainSuffixes)
                        if (excludedBy != null) {
                            val currentExcluded = excludedRuleHit
                            if (currentExcluded == null || hit.entry.order < currentExcluded.order) {
                                excludedRuleHit = hit.entry
                                excludedPatternHit = excludedBy
                            }
                            continue
                        }
                        val isExact = normalizedDomain == hit.pattern
                        val reason = when {
                            !hit.isDirectEntry -> MultiServerDecisionReason.RULE_DOMAIN_ECOSYSTEM
                            isExact -> MultiServerDecisionReason.RULE_DOMAIN_DIRECT
                            else -> MultiServerDecisionReason.RULE_DOMAIN_SUBDOMAIN
                        }
                        val candidate = DomainMatchCandidate(
                            rule = rule,
                            matchedPattern = hit.matchedLabel,
                            specificity = hit.specificity,
                            isDirectEntry = hit.isDirectEntry,
                            isExactMatch = isExact,
                            reason = reason,
                        )
                        val currentBest = bestCandidate
                        if (currentBest == null ||
                            isBetterCandidate(candidate, currentBest) ||
                            (isTieCandidate(candidate, currentBest) && hit.entry.order < bestOrder)
                        ) {
                            bestCandidate = candidate
                            bestOrder = hit.entry.order
                        }
                    }
                }

                bestCandidate?.let { winner ->
                    return MultiServerDecision(
                        targetServerId = winner.rule.targetServerId.takeIf { it > ServerRoutingRule.TARGET_MAIN_SERVER },
                        matchedRuleId = winner.rule.id,
                        matchedRuleName = winner.rule.name.ifBlank { winner.rule.targetServerLabel },
                        matchedPattern = winner.matchedPattern,
                        reason = winner.reason,
                    )
                }
            }

            // 3. Per-App Server Pinning (O(1) HashMap lookup; supports multi-package shared UIDs)
            val candidatePkgs = when {
                !appPackagesForUid.isNullOrEmpty() -> appPackagesForUid
                normalizedPkg != null -> setOf(normalizedPkg)
                else -> emptySet()
            }
            if (candidatePkgs.isNotEmpty() && serverAppIndex.isNotEmpty()) {
                var bestAppEntry: CompiledRuleEntry? = null
                var bestAppPkg: String? = null
                for (pkg in candidatePkgs) {
                    val entries = serverAppIndex[pkg] ?: continue
                    for (entry in entries) {
                        if (pkg in entry.rule.excludedAppPackages) continue
                        if (normalizedDomain != null) {
                            val excl = lookupSuffixLabel(normalizedDomain, entry.excludedDomainSuffixes)
                            if (excl != null) {
                                val currentExcluded = excludedRuleHit
                                if (currentExcluded == null || entry.order < currentExcluded.order) {
                                    excludedRuleHit = entry
                                    excludedPatternHit = excl
                                }
                                continue
                            }
                        }
                        if (bestAppEntry == null || entry.order < bestAppEntry.order) {
                            bestAppEntry = entry
                            bestAppPkg = pkg
                        }
                    }
                }
                if (bestAppEntry != null) {
                    val r = bestAppEntry.rule
                    return MultiServerDecision(
                        targetServerId = r.targetServerId.takeIf { it > ServerRoutingRule.TARGET_MAIN_SERVER },
                        matchedRuleId = r.id,
                        matchedRuleName = r.name.ifBlank { r.targetServerLabel },
                        matchedPattern = bestAppPkg,
                        reason = MultiServerDecisionReason.RULE_APP_PINNED,
                    )
                }
            }

            // 4. Fallback to Main VPN Server
            excludedRuleHit?.let { exclEntry ->
                val r = exclEntry.rule
                return MultiServerDecision(
                    targetServerId = null,
                    matchedRuleId = r.id,
                    matchedRuleName = r.name.ifBlank { r.targetServerLabel },
                    matchedPattern = excludedPatternHit,
                    reason = MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN,
                )
            }

            return MultiServerDecision(targetServerId = null, reason = MultiServerDecisionReason.MAIN_DEFAULT)
        }

        fun findCustomDnsRule(
            domain: String? = null,
            appPackage: String? = null,
            appPackagesForUid: Set<String>? = null,
        ): ServerRoutingRule? {
            if (!hasCustomDnsRules) return null
            val normalizedDomain = domain?.let(DomainEcosystemRegistry::normalizeDomain)
            val normalizedPkg = appPackage?.trim()?.takeIf { it.isNotEmpty() }

            if (normalizedDomain != null && globalExclusionsBySuffix.isNotEmpty()) {
                if (lookupSuffixLabel(normalizedDomain, globalExclusionsBySuffix) != null) return null
            }

            if (normalizedDomain != null && dnsDomainIndex.isNotEmpty()) {
                var bestCandidate: DomainMatchCandidate? = null
                var bestOrder = Int.MAX_VALUE

                walkDomainSuffixes(normalizedDomain) { suffix ->
                    val hits = dnsDomainIndex[suffix] ?: return@walkDomainSuffixes
                    for (hit in hits) {
                        val rule = hit.entry.rule
                        if (isPkgExcluded(rule, normalizedPkg, appPackagesForUid)) continue
                        if (lookupSuffixLabel(normalizedDomain, hit.entry.excludedDomainSuffixes) != null) continue
                        val isExact = normalizedDomain == hit.pattern
                        val reason = when {
                            !hit.isDirectEntry -> MultiServerDecisionReason.RULE_DOMAIN_ECOSYSTEM
                            isExact -> MultiServerDecisionReason.RULE_DOMAIN_DIRECT
                            else -> MultiServerDecisionReason.RULE_DOMAIN_SUBDOMAIN
                        }
                        val candidate = DomainMatchCandidate(
                            rule = rule,
                            matchedPattern = hit.matchedLabel,
                            specificity = hit.specificity,
                            isDirectEntry = hit.isDirectEntry,
                            isExactMatch = isExact,
                            reason = reason,
                        )
                        val currentBest = bestCandidate
                        if (currentBest == null ||
                            isBetterCandidate(candidate, currentBest) ||
                            (isTieCandidate(candidate, currentBest) && hit.entry.order < bestOrder)
                        ) {
                            bestCandidate = candidate
                            bestOrder = hit.entry.order
                        }
                    }
                }
                bestCandidate?.let { return it.rule }
            }

            val candidatePkgs = when {
                !appPackagesForUid.isNullOrEmpty() -> appPackagesForUid
                normalizedPkg != null -> setOf(normalizedPkg)
                else -> emptySet()
            }
            if (candidatePkgs.isNotEmpty() && dnsAppIndex.isNotEmpty()) {
                var bestEntry: CompiledRuleEntry? = null
                for (pkg in candidatePkgs) {
                    val entries = dnsAppIndex[pkg] ?: continue
                    for (entry in entries) {
                        if (pkg in entry.rule.excludedAppPackages) continue
                        if (normalizedDomain != null &&
                            lookupSuffixLabel(normalizedDomain, entry.excludedDomainSuffixes) != null
                        ) {
                            continue
                        }
                        if (bestEntry == null || entry.order < bestEntry.order) {
                            bestEntry = entry
                        }
                    }
                }
                if (bestEntry != null) return bestEntry.rule
            }
            return null
        }

        private fun isPkgExcluded(
            rule: ServerRoutingRule,
            singlePkg: String?,
            uidPkgs: Set<String>?,
        ): Boolean {
            if (rule.excludedAppPackages.isEmpty()) return false
            if (singlePkg != null && singlePkg in rule.excludedAppPackages) return true
            if (!uidPkgs.isNullOrEmpty() && uidPkgs.any { it in rule.excludedAppPackages }) return true
            return false
        }

        private fun isTieCandidate(a: DomainMatchCandidate, b: DomainMatchCandidate): Boolean {
            return a.specificity == b.specificity &&
                a.isDirectEntry == b.isDirectEntry &&
                a.isExactMatch == b.isExactMatch
        }

        private fun lookupSuffixLabel(normalizedDomain: String, suffixMap: Map<String, String>): String? {
            if (suffixMap.isEmpty()) return null
            suffixMap[normalizedDomain]?.let { return it }
            var dotIdx = normalizedDomain.indexOf('.')
            while (dotIdx >= 0 && dotIdx + 1 < normalizedDomain.length) {
                val suffix = normalizedDomain.substring(dotIdx + 1)
                suffixMap[suffix]?.let { return it }
                dotIdx = normalizedDomain.indexOf('.', dotIdx + 1)
            }
            return null
        }

        private inline fun walkDomainSuffixes(normalizedDomain: String, onSuffix: (String) -> Unit) {
            onSuffix(normalizedDomain)
            var dotIdx = normalizedDomain.indexOf('.')
            while (dotIdx >= 0 && dotIdx + 1 < normalizedDomain.length) {
                onSuffix(normalizedDomain.substring(dotIdx + 1))
                dotIdx = normalizedDomain.indexOf('.', dotIdx + 1)
            }
        }
    }

    fun compile(
        rules: List<ServerRoutingRule>,
        globalExcludedDomains: Set<String> = emptySet(),
    ): CompiledRules {
        val globalExclMap = buildExclusionSuffixMap(globalExcludedDomains)
        val serverDomainIdx = HashMap<String, MutableList<CompiledRules.IndexedDomainEntry>>()
        val serverAppIdx = HashMap<String, MutableList<CompiledRules.CompiledRuleEntry>>()
        val dnsDomainIdx = HashMap<String, MutableList<CompiledRules.IndexedDomainEntry>>()
        val dnsAppIdx = HashMap<String, MutableList<CompiledRules.CompiledRuleEntry>>()

        var hasServerRules = false
        var hasCustomDnsRules = false

        rules.forEachIndexed { idx, rule ->
            if (!rule.enabled) return@forEachIndexed
            val isServerRule = rule.targetServerId >= ServerRoutingRule.TARGET_MAIN_SERVER
            val isDnsRule = rule.hasCustomDns
            if (!isServerRule && !isDnsRule) return@forEachIndexed

            val compiledEntry = CompiledRules.CompiledRuleEntry(
                rule = rule,
                order = idx,
                excludedDomainSuffixes = buildExclusionSuffixMap(rule.excludedDomains),
            )

            if (isServerRule) {
                hasServerRules = true
                indexRuleDomains(compiledEntry, serverDomainIdx)
                for (pkg in rule.appPackages) {
                    val cleanPkg = pkg.trim()
                    if (cleanPkg.isNotEmpty()) {
                        serverAppIdx.getOrPut(cleanPkg) { ArrayList(2) }.add(compiledEntry)
                    }
                }
            }

            if (isDnsRule) {
                hasCustomDnsRules = true
                indexRuleDomains(compiledEntry, dnsDomainIdx)
                for (pkg in rule.appPackages) {
                    val cleanPkg = pkg.trim()
                    if (cleanPkg.isNotEmpty()) {
                        dnsAppIdx.getOrPut(cleanPkg) { ArrayList(2) }.add(compiledEntry)
                    }
                }
            }
        }

        return CompiledRules(
            globalExclusionsBySuffix = globalExclMap,
            serverDomainIndex = serverDomainIdx,
            serverAppIndex = serverAppIdx,
            dnsDomainIndex = dnsDomainIdx,
            dnsAppIndex = dnsAppIdx,
            hasServerRules = hasServerRules,
            hasCustomDnsRules = hasCustomDnsRules,
        )
    }

    private fun buildExclusionSuffixMap(exclusions: Set<String>): Map<String, String> {
        if (exclusions.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>(exclusions.size * 2)
        for (rawExcl in exclusions) {
            val excl = DomainEcosystemRegistry.normalizeDomain(rawExcl) ?: continue
            map.putIfAbsent(excl, excl)
            for (alias in DomainEcosystemRegistry.exclusionAliasesFor(excl)) {
                map.putIfAbsent(alias, "$excl ($alias)")
            }
        }
        return map
    }

    private fun indexRuleDomains(
        compiledEntry: CompiledRules.CompiledRuleEntry,
        targetIndex: MutableMap<String, MutableList<CompiledRules.IndexedDomainEntry>>,
    ) {
        val rule = compiledEntry.rule
        for (rawEntry in rule.domains) {
            val entry = DomainEcosystemRegistry.normalizeDomain(rawEntry) ?: continue
            targetIndex.getOrPut(entry) { ArrayList(2) }.add(
                CompiledRules.IndexedDomainEntry(
                    entry = compiledEntry,
                    pattern = entry,
                    matchedLabel = entry,
                    specificity = entry.length,
                    isDirectEntry = true,
                ),
            )
            if (rule.includeRelatedDomains && DomainEcosystemRegistry.isApexDomain(entry)) {
                for (sib in DomainEcosystemRegistry.relatedDomainsForApex(entry)) {
                    targetIndex.getOrPut(sib) { ArrayList(2) }.add(
                        CompiledRules.IndexedDomainEntry(
                            entry = compiledEntry,
                            pattern = sib,
                            matchedLabel = "$entry → $sib",
                            specificity = sib.length,
                            isDirectEntry = false,
                        ),
                    )
                }
            }
        }
    }
}
