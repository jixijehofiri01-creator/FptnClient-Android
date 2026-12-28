package com.example.domain.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Per-rule DNS override mode allowing any routed domain or Android app
 * (even when already routed to a secondary VPN server, OR staying on the main server)
 * to use a dedicated IPv4 or DNS-over-HTTPS (DoH) resolver.
 */
enum class RuleCustomDnsMode(val titleRu: String, val titleEn: String) {
    INHERIT("Стандартный DNS", "Default DNS"),
    IPV4("Свой IPv4 DNS", "Custom IPv4 DNS"),
    DOH("Свой DoH (HTTPS)", "Custom DoH (HTTPS)"),
}

/**
 * Per-server & per-DNS split-tunneling rule assigning specific domains/ecosystems and/or Android apps
 * to a dedicated FPTN server (when [targetServerId] > 0) OR keeping them on the main VPN server
 * ([targetServerId] == [TARGET_MAIN_SERVER]) while optionally overriding their DNS resolver (IPv4 or DoH).
 */
@Immutable
data class ServerRoutingRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    /** Server ID (> 0) for secondary server routing, or [TARGET_MAIN_SERVER] (0L) for main server + custom DNS. */
    val targetServerId: Long = TARGET_MAIN_SERVER,
    val targetServerLabel: String = "",
    val enabled: Boolean = true,
    /**
     * When true, entering an apex/root domain (e.g. `google.com`, `openai.com`, `discord.com`)
     * automatically includes its subdomains AND related sibling/CDN ecosystem domains.
     * Specific subdomains (e.g. `gemini.google.com`) NEVER expand to sibling services.
     */
    val includeRelatedDomains: Boolean = true,
    val domains: Set<String> = emptySet(),
    /**
     * Domains excluded from this rule. Matching requests ignore this rule and fall back to
     * either a more-specific rule for another server or the currently connected main VPN server.
     */
    val excludedDomains: Set<String> = emptySet(),
    /** Android package names pinned to [targetServerId] and/or custom DNS. */
    val appPackages: Set<String> = emptySet(),
    /** Android package names excluded from this rule. */
    val excludedAppPackages: Set<String> = emptySet(),
    /** Optional per-rule DNS override (works both on secondary servers and on the main server). */
    val customDnsMode: RuleCustomDnsMode = RuleCustomDnsMode.INHERIT,
    /** IPv4 address (e.g. `1.1.1.1`) when [RuleCustomDnsMode.IPV4], or DoH URL (`https://...`) when [RuleCustomDnsMode.DOH]. */
    val customDnsValue: String = "",
    /** Optional fallback IPv4 address for DoH rules when hostname needs bootstrapping. */
    val customDnsFallbackIpv4: String = "",
) {
    val hasCustomDns: Boolean
        get() = customDnsMode != RuleCustomDnsMode.INHERIT && customDnsValue.isNotBlank()

    val routesToSecondaryServer: Boolean
        get() = targetServerId > TARGET_MAIN_SERVER

    companion object {
        const val TARGET_MAIN_SERVER: Long = 0L
    }
}

enum class SecondaryTunnelState {
    CONNECTING,
    CONNECTED,
    DEGRADED_FALLBACK,
    DISCONNECTED,
}

@Immutable
data class SecondaryTunnelStatus(
    val serverId: Long,
    val serverName: String,
    val countryCode: String,
    val state: SecondaryTunnelState,
    val routedPackets: Long = 0L,
    val lastError: String? = null,
)

object ServerRoutingRuleCodec {

    fun encode(rules: List<ServerRoutingRule>): String {
        val arr = JSONArray()
        for (rule in rules) {
            val obj = JSONObject()
            obj.put("id", rule.id)
            obj.put("name", rule.name)
            obj.put("targetServerId", rule.targetServerId)
            obj.put("targetServerLabel", rule.targetServerLabel)
            obj.put("enabled", rule.enabled)
            obj.put("includeRelatedDomains", rule.includeRelatedDomains)
            obj.put("domains", JSONArray(rule.domains.sorted()))
            obj.put("excludedDomains", JSONArray(rule.excludedDomains.sorted()))
            obj.put("appPackages", JSONArray(rule.appPackages.sorted()))
            obj.put("excludedAppPackages", JSONArray(rule.excludedAppPackages.sorted()))
            obj.put("customDnsMode", rule.customDnsMode.name)
            obj.put("customDnsValue", rule.customDnsValue)
            obj.put("customDnsFallbackIpv4", rule.customDnsFallbackIpv4)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(rawJson: String?): List<ServerRoutingRule> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val targetId = obj.optLong("targetServerId", -1L)
                    if (targetId < 0L) continue
                    val id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                    val dnsMode = RuleCustomDnsMode.entries.firstOrNull {
                        it.name == obj.optString("customDnsMode", "")
                    } ?: RuleCustomDnsMode.INHERIT
                    val dnsValue = obj.optString("customDnsValue", "").trim()
                    val dnsFallback = obj.optString("customDnsFallbackIpv4", "").trim()
                    // Ignore degenerate rules that neither target a secondary server nor have custom DNS
                    if (targetId == ServerRoutingRule.TARGET_MAIN_SERVER && (dnsMode == RuleCustomDnsMode.INHERIT || dnsValue.isBlank())) {
                        continue
                    }
                    add(
                        ServerRoutingRule(
                            id = id,
                            name = obj.optString("name", ""),
                            targetServerId = targetId,
                            targetServerLabel = obj.optString("targetServerLabel", ""),
                            enabled = obj.optBoolean("enabled", true),
                            includeRelatedDomains = obj.optBoolean("includeRelatedDomains", true),
                            domains = decodeStringSet(obj.optJSONArray("domains")),
                            excludedDomains = decodeStringSet(obj.optJSONArray("excludedDomains")),
                            appPackages = decodeStringSet(obj.optJSONArray("appPackages")),
                            excludedAppPackages = decodeStringSet(obj.optJSONArray("excludedAppPackages")),
                            customDnsMode = dnsMode,
                            customDnsValue = dnsValue,
                            customDnsFallbackIpv4 = dnsFallback,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeStringSet(arr: JSONArray?): Set<String> {
        if (arr == null || arr.length() == 0) return emptySet()
        val out = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim().lowercase()
            if (item.isNotEmpty()) out.add(item)
        }
        return out
    }
}
