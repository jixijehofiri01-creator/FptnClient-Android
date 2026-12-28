package com.example.domain.routing

import java.util.Locale

data class ExpandedDomainPreview(
    val normalized: String,
    val isApex: Boolean,
    val relatedDomains: List<String>,
)

/**
 * Generic domain normalization, apex-vs-subdomain classifier, and global platform ecosystem graph.
 *
 * Rules:
 * - ANY domain `example.org` always matches `example.org` AND all subdomains `*.example.org`.
 * - When the user enters an apex/root domain (e.g., `google.com`, `openai.com`, `discord.com`,
 *   `meta.com`, `apple.com`, `netflix.com`, etc.) with ecosystem expansion enabled, related sibling
 *   and CDN domains of that platform are automatically included.
 * - When the user enters a specific subdomain (e.g., `gemini.google.com`, `drive.google.com`,
 *   `api.example.com`), it is STRICTLY scoped to that subdomain and its children (`*.gemini.google.com`)
 *   without pulling in sibling services.
 */
object DomainEcosystemRegistry {

    /** Common multi-label public suffixes so `example.co.uk` is recognized as an apex domain. */
    private val multiPartPublicSuffixes = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "co.jp", "ne.jp", "or.jp", "go.jp", "ac.jp",
        "co.kr", "or.kr", "go.kr", "ne.kr",
        "com.br", "net.br", "org.br", "gov.br",
        "com.ua", "org.ua", "net.ua", "kiev.ua",
        "com.tr", "org.tr", "net.tr", "gov.tr",
        "co.in", "org.in", "net.in", "gov.in",
        "com.cn", "net.cn", "org.cn", "gov.cn",
        "com.tw", "org.tw", "net.tw",
        "com.hk", "org.hk", "net.hk",
        "com.sg", "org.sg", "net.sg",
        "com.mx", "org.mx", "gob.mx",
        "com.ar", "org.ar", "gob.ar",
        "co.nz", "org.nz", "net.nz",
        "co.za", "org.za", "net.za",
        "co.il", "org.il", "net.il",
        "com.pl", "net.pl", "org.pl",
        "com.es", "org.es", "nom.es",
        "com.de", "co.id", "or.id",
        "com.vn", "net.vn", "org.vn",
        "com.my", "net.my", "org.my",
        "com.ph", "net.ph", "org.ph",
        "com.pk", "net.pk", "org.pk",
        "com.eg", "com.sa", "com.ae",
    )

    /**
     * Curated global platform ecosystems indexed by apex domain.
     * Note: These are generic ecosystem mappings for major services worldwide (not tied to any single vendor).
     */
    private val apexEcosystems: Map<String, Set<String>> = mapOf(
        "google.com" to setOf(
            "gmail.com", "googlemail.com", "googleapis.com", "gstatic.com",
            "googleusercontent.com", "ggpht.com", "gvt1.com", "gvt2.com", "gvt3.com",
            "withgoogle.com", "youtube.com", "youtu.be", "ytimg.com", "googlevideo.com",
            "android.com", "g.co", "goo.gl", "googleblog.com", "chromium.org",
            "firebaseio.com", "firebaseapp.com", "web.app", "recaptcha.net",
            "blogger.com", "blogspot.com", "deepmind.com", "kaggle.com", "waze.com",
            "googlesource.com", "google.dev", "google.ai", "abc.xyz",
            "googleadservices.com", "googlesyndication.com", "google-analytics.com",
        ),
        "youtube.com" to setOf(
            "youtu.be", "ytimg.com", "googlevideo.com", "ggpht.com",
            "youtube-nocookie.com", "youtubekids.com", "yt.be",
        ),
        "gmail.com" to setOf(
            "mail.google.com", "googlemail.com", "gstatic.com", "googleusercontent.com",
        ),
        "openai.com" to setOf(
            "chatgpt.com", "oaistatic.com", "oaiusercontent.com", "sora.com", "ai.com",
        ),
        "chatgpt.com" to setOf(
            "openai.com", "oaistatic.com", "oaiusercontent.com", "sora.com",
        ),
        "anthropic.com" to setOf(
            "claude.ai", "claude.com", "clau.de",
        ),
        "claude.ai" to setOf(
            "anthropic.com", "claude.com", "clau.de",
        ),
        "perplexity.ai" to setOf(
            "pplx.ai", "perplexity.com",
        ),
        "deepseek.com" to setOf(
            "deepseek.ai",
        ),
        "midjourney.com" to setOf(
            "mj.run",
        ),
        "huggingface.co" to setOf(
            "hf.co", "hf.space", "huggingface.com",
        ),
        "discord.com" to setOf(
            "discord.gg", "discordapp.com", "discordapp.net", "discord.media",
            "discordcdn.com", "discordstatus.com", "discord.co", "discord.new",
        ),
        "meta.com" to setOf(
            "facebook.com", "fb.com", "fbcdn.net", "fbsbx.com", "messenger.com",
            "instagram.com", "cdninstagram.com", "ig.me",
            "whatsapp.com", "whatsapp.net", "wa.me",
            "threads.net", "threads.com", "oculus.com",
        ),
        "facebook.com" to setOf(
            "fb.com", "fbcdn.net", "fbsbx.com", "messenger.com", "m.me", "meta.com",
        ),
        "instagram.com" to setOf(
            "cdninstagram.com", "ig.me", "instagr.am", "fbcdn.net",
        ),
        "whatsapp.com" to setOf(
            "whatsapp.net", "wa.me",
        ),
        "x.com" to setOf(
            "twitter.com", "twimg.com", "t.co", "x.ai", "grok.com",
        ),
        "twitter.com" to setOf(
            "x.com", "twimg.com", "t.co",
        ),
        "microsoft.com" to setOf(
            "live.com", "outlook.com", "office.com", "office365.com", "msn.com",
            "bing.com", "skype.com", "xbox.com", "xboxlive.com", "onedrive.com",
            "1drv.ms", "sharepoint.com", "azure.com", "visualstudio.com",
            "windows.com", "windowsupdate.com", "msftconnecttest.com", "aka.ms",
            "github.com", "linkedin.com", "copilot.microsoft.com",
        ),
        "github.com" to setOf(
            "githubusercontent.com", "githubassets.com", "github.io",
            "github.dev", "ghcr.io", "githubstatus.com", "git.io",
        ),
        "apple.com" to setOf(
            "icloud.com", "icloud-content.com", "mzstatic.com", "cdn-apple.com",
            "apple-cloudkit.com", "apple-dns.net", "me.com", "mac.com",
            "itunes.com", "apple.news", "aaplimg.com",
        ),
        "icloud.com" to setOf(
            "icloud-content.com", "apple-cloudkit.com", "cdn-apple.com", "me.com",
        ),
        "amazon.com" to setOf(
            "amazonaws.com", "cloudfront.net", "media-amazon.com", "ssl-images-amazon.com",
            "primevideo.com", "a2z.com", "amzn.to", "amzn.eu", "audible.com",
            "twitch.tv", "imdb.com",
        ),
        "netflix.com" to setOf(
            "nflxvideo.net", "nflxso.net", "nflximg.net", "nflximg.com",
            "nflxext.com", "fast.com",
        ),
        "spotify.com" to setOf(
            "scdn.co", "spotifycdn.com", "spoti.fi", "spotify.link", "pscdn.co",
        ),
        "twitch.tv" to setOf(
            "ttvnw.net", "jtvnw.net", "twitchcdn.net", "ext-twitch.tv",
        ),
        "reddit.com" to setOf(
            "redd.it", "redditmedia.com", "redditstatic.com", "redditinc.com",
        ),
        "tiktok.com" to setOf(
            "tiktokcdn.com", "tiktokcdn-us.com", "tiktokv.com", "musical.ly",
            "byteoversea.com", "ibytedtos.com", "ttwstatic.com",
        ),
        "steampowered.com" to setOf(
            "steamcommunity.com", "steamstatic.com", "steamcontent.com",
            "steamgames.com", "steam-chat.com", "s.team", "valvesoftware.com",
        ),
        "steam.com" to setOf(
            "steampowered.com", "steamcommunity.com", "steamstatic.com",
            "steamcontent.com", "steamgames.com", "valvesoftware.com",
        ),
        "epicgames.com" to setOf(
            "unrealengine.com", "epicgames.dev", "ol.epicgames.com", "fortnite.com",
        ),
        "roblox.com" to setOf(
            "rbxcdn.com", "rbx.com", "roblox.qq.com",
        ),
        "playstation.com" to setOf(
            "playstation.net", "sonyentertainmentnetwork.com",
        ),
        "xbox.com" to setOf(
            "xboxlive.com", "live.com", "microsoft.com",
        ),
        "ea.com" to setOf(
            "origin.com", "easports.com",
        ),
        "telegram.org" to setOf(
            "t.me", "telegram.me", "tdesktop.com", "telegra.ph",
            "telesco.pe", "cdn-telegram.org", "fragment.com",
        ),
        "cloudflare.com" to setOf(
            "cloudflare-dns.com", "cloudflareinsights.com", "cloudflareclient.com",
            "cf-ipfs.com", "workers.dev", "pages.dev", "r2.dev", "one.one.one.one",
        ),
        "proton.me" to setOf(
            "protonmail.com", "protonmail.ch", "protonvpn.com", "protonstatus.com", "pm.me",
        ),
        "dropbox.com" to setOf(
            "dropboxusercontent.com", "dropboxstatic.com", "db.tt",
        ),
        "adobe.com" to setOf(
            "adobelogin.com", "adobe.io", "adobedc.net", "typekit.net",
            "behance.net", "creativecloud.com",
        ),
        "notion.so" to setOf(
            "notion.site", "notion.com", "notion-static.com",
        ),
        "figma.com" to setOf(
            "figma.site", "fig.ma",
        ),
        "slack.com" to setOf(
            "slack-edge.com", "slack-imgs.com", "slack-msgs.com", "slackb.com",
        ),
        "zoom.us" to setOf(
            "zoom.com", "zoomgov.com", "zoomcdn.com",
        ),
        "linkedin.com" to setOf(
            "licdn.com", "lnkd.in",
        ),
        "pinterest.com" to setOf(
            "pinimg.com", "pin.it",
        ),
        "wikipedia.org" to setOf(
            "wikimedia.org", "wiktionary.org", "wikidata.org", "mediawiki.org",
        ),
        "vimeo.com" to setOf(
            "vimeocdn.com", "vhx.tv",
        ),
        "soundcloud.com" to setOf(
            "sndcdn.com",
        ),
        "deezer.com" to setOf(
            "dzcdn.net",
        ),
        "patreon.com" to setOf(
            "patreonusercontent.com",
        ),
        "canva.com" to setOf(
            "canva.site", "canva-static.com",
        ),
        "nvidia.com" to setOf(
            "geforce.com", "nvidiagrid.net",
        ),
    )

    /**
     * Dedicated service-level aliases used for precise service exclusions or specific subdomain targeting
     * (e.g. excluding `drive.google.com` also excludes Drive's dedicated API host, without affecting Gemini).
     */
    private val serviceSpecificAliases: Map<String, Set<String>> = mapOf(
        "drive.google.com" to setOf(
            "drivefrontend-pa.clients6.google.com",
            "drive-thirdparty.googleusercontent.com",
            "apidata.googleusercontent.com",
            "docs.google.com",
        ),
        "photos.google.com" to setOf(
            "photosdata-pa.googleapis.com",
            "photoslibrary.googleapis.com",
            "photos-ugc.l.googleusercontent.com",
        ),
        "mail.google.com" to setOf("gmail.com", "googlemail.com"),
        "gmail.com" to setOf("mail.google.com", "googlemail.com"),
        "gemini.google.com" to setOf(
            "aistudio.google.com",
            "generativelanguage.googleapis.com",
            "alkalimakersuite-pa.clients6.google.com",
        ),
        "youtube.com" to setOf("youtu.be", "ytimg.com", "googlevideo.com", "yt.be"),
        "chatgpt.com" to setOf("oaistatic.com", "oaiusercontent.com"),
        "claude.ai" to setOf("claude.com"),
    )

    /**
     * Normalizes user-entered URLs, wildcards, or hostnames into a clean lowercase domain string.
     * Returns `null` if invalid.
     */
    fun normalizeDomain(raw: String): String? {
        var s = raw.trim().lowercase(Locale.ROOT)
        if (s.isEmpty()) return null
        if (s.contains("://")) {
            s = s.substringAfter("://")
        }
        s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        s = s.removePrefix("*.").removePrefix(".")
        s = s.trimEnd('.')
        if (s.isEmpty() || !s.contains('.') || s.length > 253) return null
        if (s.any { ch -> !(ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '.') }) {
            return null
        }
        val labels = s.split('.')
        if (labels.any { it.isEmpty() || it.startsWith('-') || it.endsWith('-') || it.length > 63 }) {
            return null
        }
        return s
    }

    /**
     * Returns true when [normalizedDomain] is an apex/root domain (e.g. `google.com`, `bbc.co.uk`,
     * `example.org`) and false when it is a specific subdomain (e.g. `gemini.google.com`,
     * `drive.google.com`, `api.example.co.uk`).
     */
    fun isApexDomain(normalizedDomain: String): Boolean {
        val clean = normalizeDomain(normalizedDomain) ?: return false
        val labels = clean.split('.')
        if (labels.size <= 2) return true
        if (labels.size == 3) {
            val lastTwo = "${labels[1]}.${labels[2]}"
            if (lastTwo in multiPartPublicSuffixes) return true
        }
        return false
    }

    /**
     * Returns related ecosystem sibling/CDN domains for an apex domain.
     * Always returns an empty set for subdomains so subdomain rules remain strictly scoped.
     */
    fun relatedDomainsForApex(domain: String): Set<String> {
        val clean = normalizeDomain(domain) ?: return emptySet()
        if (!isApexDomain(clean)) return emptySet()
        return apexEcosystems[clean] ?: emptySet()
    }

    /**
     * Returns dedicated service-specific alias hosts for a domain/subdomain when used in an exclusion.
     */
    fun exclusionAliasesFor(domain: String): Set<String> {
        val clean = normalizeDomain(domain) ?: return emptySet()
        return serviceSpecificAliases[clean] ?: emptySet()
    }

    /**
     * Returns true when [candidateHost] is equal to [pattern] or a subdomain (`*.pattern`).
     */
    fun matchesDomainOrSubdomain(candidateHost: String, pattern: String): Boolean {
        if (candidateHost == pattern) return true
        return candidateHost.length > pattern.length &&
            candidateHost[candidateHost.length - pattern.length - 1] == '.' &&
            candidateHost.endsWith(pattern)
    }

    /**
     * Produces a transparent preview for the UI showing what a single typed domain entry will cover.
     */
    fun previewForInput(rawInput: String, includeRelated: Boolean): ExpandedDomainPreview? {
        val clean = normalizeDomain(rawInput) ?: return null
        val apex = isApexDomain(clean)
        val related = if (apex && includeRelated) {
            relatedDomainsForApex(clean).sorted()
        } else {
            emptyList()
        }
        return ExpandedDomainPreview(
            normalized = clean,
            isApex = apex,
            relatedDomains = related,
        )
    }
}
