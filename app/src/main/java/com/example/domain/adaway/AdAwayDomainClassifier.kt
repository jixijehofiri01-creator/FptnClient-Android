package com.example.domain.adaway

enum class AdAwayDomainCategory {
    AD,
    TRACKER,
    TELEMETRY,
    CLEAN,
}

/**
 * Lightweight, allocation-free heuristic domain classifier for the live AdAway DNS log.
 * Helps users quickly spot advertising networks, cross-app trackers, and telemetry endpoints
 * even when they were allowed through current blocklists.
 */
object AdAwayDomainClassifier {

    private val AD_SUBSTRINGS = listOf(
        "doubleclick",
        "googlesyndication",
        "googleadservices",
        "adservice",
        "adsystem",
        "adnxs.",
        "criteo.",
        "taboola.",
        "outbrain.",
        "pubmatic.",
        "rubiconproject.",
        "openx.",
        "adsrvr.",
        "an.yandex.",
        "yabs.yandex.",
        "bs.yandex.",
        "ads.vk.",
        "target.my.com",
        "r.mail.ru",
        "top-fwz1.mail.ru",
        "applovin.",
        "unityads.",
        "vungle.",
        "ironsrc.",
        "chartboost.",
        "mopub.",
        "inmobi.",
        "fyber.",
        "startappservice.",
        "admob.",
        "adcolony.",
        "pagead",
        "adserver",
        "adclick",
        "adtech",
        "advertising.",
        "sponsored.",
        "banners.",
    )

    private val AD_LABEL_PREFIXES = listOf(
        "ads.",
        "ad.",
        "ad1.",
        "ad2.",
        "ads1.",
        "ads2.",
        "adx.",
        "banner.",
        "promo.",
        "click.",
        "clicks.",
    )

    private val TRACKER_SUBSTRINGS = listOf(
        "mc.yandex.",
        "appmetrica.",
        "metrica.",
        "app-measurement.",
        "google-analytics.",
        "googletagmanager.",
        "appsflyer.",
        "adjust.com",
        "adjust.io",
        "branch.io",
        "amplitude.",
        "mixpanel.",
        "segment.io",
        "segment.com",
        "flurry.",
        "kochava.",
        "singular.net",
        "tracker-api.my.com",
        "mytracker.",
        "scorecardresearch.",
        "quantserve.",
        "hotjar.",
        "fullstory.",
        "facebook.net",
        "graph.facebook.",
        "pixel.",
        "track.",
        "tracker.",
        "tracking.",
        "analytics.",
        "stat.",
        "stats.",
    )

    private val TELEMETRY_SUBSTRINGS = listOf(
        "telemetry.",
        "crashlytics.",
        "firebaselogging",
        "firebaseinstallations",
        "sentry.io",
        "bugsnag.",
        "datadoghq.",
        "events.data.microsoft.",
        "vortex.data.microsoft.",
        "watson.telemetry.",
        "metrics.",
        "metric.",
        "diag.",
        "diagnostics.",
        "log-ingestion.",
        "logs.",
        "beacon.",
        "beacons.",
        "collector.",
    )

    private fun matchesTokenAtLabelBoundary(domain: String, token: String): Boolean {
        return when {
            token.endsWith('.') -> domain.startsWith(token) || domain.contains(".$token")
            token.contains('.') -> domain == token || domain.endsWith(".$token")
            else -> domain.contains(token)
        }
    }

    fun classify(rawDomain: String): AdAwayDomainCategory {
        val domain = rawDomain.trim().lowercase().trimEnd('.')
        if (domain.isEmpty() || !domain.contains('.')) return AdAwayDomainCategory.CLEAN

        for (prefix in AD_LABEL_PREFIXES) {
            if (domain.startsWith(prefix) || domain.contains(".$prefix")) {
                return AdAwayDomainCategory.AD
            }
        }
        for (token in AD_SUBSTRINGS) {
            if (matchesTokenAtLabelBoundary(domain, token)) return AdAwayDomainCategory.AD
        }
        for (token in TRACKER_SUBSTRINGS) {
            if (matchesTokenAtLabelBoundary(domain, token)) return AdAwayDomainCategory.TRACKER
        }
        for (token in TELEMETRY_SUBSTRINGS) {
            if (matchesTokenAtLabelBoundary(domain, token)) return AdAwayDomainCategory.TELEMETRY
        }
        return AdAwayDomainCategory.CLEAN
    }

    fun isSuspicious(rawDomain: String): Boolean = classify(rawDomain) != AdAwayDomainCategory.CLEAN

    /**
     * Extracts the registrable-style 2-label root domain for grouping and wildcard allow rules
     * (e.g. `cdn.ads.example.com` -> `example.com`).
     */
    fun extractRootDomain(rawDomain: String): String {
        val clean = rawDomain.trim().lowercase().trimEnd('.')
        val parts = clean.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return clean
        val secondLast = parts[parts.lastIndex - 1]
        val last = parts.last()
        val isTwoPartTld = last.length == 2 && secondLast in setOf("co", "com", "org", "net", "gov", "ac", "edu", "ne", "or")
        return if (isTwoPartTld && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    /** Produces a clean AdAway wildcard allow pattern (`*.example.com`) for any queried host. */
    fun wildcardAllowPattern(rawDomain: String): String {
        val root = extractRootDomain(rawDomain)
        return if (root.isEmpty()) "" else "*.$root"
    }
}
