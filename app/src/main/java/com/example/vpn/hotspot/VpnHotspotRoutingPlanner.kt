package com.example.vpn.hotspot

import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.CidrBlock

/**
 * Authentic open-source `Mygod/VPNHotspot` Netfilter & iproute2 policy-routing planner
 * (adapted from `Routing.kt`, `IpNeighbour.kt`, and `RoutingManager.kt` in github.com/Mygod/VPNHotspot):
 *
 * - Isolated Netfilter chains:
 *   - `filter` / `vpnhotspot_fwd`: permits forwarding between downstream tethering interfaces
 *     (Wi-Fi AP, USB RNDIS, Bluetooth PAN, Wi-Fi Direct P2P) and the active VPN upstream (`tun0` / `fptn0`),
 *     with optional Kill-Switch rejecting non-VPN upstream leaks.
 *   - `nat` / `vpnhotspot_masquerade`: NAT MASQUERADE for downstream subnets leaving the VPN tunnel.
 *   - `mangle` / `vpnhotspot_ttl`: optional carrier tethering-limit bypass (`TTL --ttl-set 64` + guarded IPv6 `HL`).
 * - Policy routing (`ip rule`):
 *   - Inserts `ip rule add iif <downstream> lookup <upstreamTable> pref 17900` (strictly before Android's
 *     AOSP `RULE_PRIORITY_TETHERING = 18000` so hotspot clients route through the VPN table instead of `rmnet`).
 * - All inputs (interface names, CIDRs, routing tables, TTL values) are strictly validated against
 *   shell metacharacters prior to generating any command.
 */
object VpnHotspotRoutingPlanner {

    const val CHAIN_FORWARD = "vpnhotspot_fwd"
    const val CHAIN_FORWARD6 = "vpnhotspot_fwd6"
    const val CHAIN_MASQUERADE = "vpnhotspot_masquerade"
    const val CHAIN_DNS = "vpnhotspot_dns"
    const val CHAIN_TTL = "vpnhotspot_ttl"

    /**
     * Policy routing priority 17900: matches Mygod/VPNHotspot placement strictly BEFORE Android's
     * default tethering rule (`RULE_PRIORITY_TETHERING = 18000`) so tethered packets use the VPN table.
     */
    const val RULE_PRIORITY_TETHERING = 17900
    const val RULE_PRIORITY_IPV6_BLOCK = 17901
    const val RULE_PRIORITY_KILLSWITCH = 17905
    const val DEFAULT_BYPASS_TTL = 64
    const val DEFAULT_HOTSPOT_DNS_IPV4 = "1.1.1.1"
    private const val AOSP_NETD_TABLE_OFFSET = 1000

    private val SAFE_IFACE_REGEX = Regex("^[a-zA-Z0-9._-]{1,15}$")
    private val SAFE_TABLE_REGEX = Regex("^[a-zA-Z0-9_-]{1,24}$")

    fun sanitizeInterfaceName(raw: String?): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return null
        return if (SAFE_IFACE_REGEX.matches(candidate)) candidate else null
    }

    fun sanitizeTableId(raw: String?): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return null
        return if (SAFE_TABLE_REGEX.matches(candidate)) candidate else null
    }

    fun sanitizeCidr(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split('/')
        if (parts.size != 2) return null
        val safeIp = SafeRootRulePlanner.sanitizeIpv4OrNull(parts[0]) ?: return null
        val prefix = parts[1].toIntOrNull() ?: return null
        if (prefix !in 0..32) return null
        val block = CidrBlock.parse("$safeIp/$prefix")
        return block.toCidrString()
    }

    fun clampTtl(ttl: Int): Int = ttl.coerceIn(32, 255)

    fun classifyInterfaceKind(name: String): HotspotInterfaceKind {
        val lower = name.lowercase()
        return when {
            lower.startsWith("p2p-") -> HotspotInterfaceKind.WIFI_P2P_REPEATER
            lower.startsWith("ap_br") || lower.startsWith("ap") || lower.startsWith("softap") ||
                lower.startsWith("swlan") || lower.startsWith("wlan_ap") || lower.startsWith("tether") ||
                lower == "wlan1" || lower == "wlan2" || lower.startsWith("sap") -> HotspotInterfaceKind.WIFI_AP
            lower.startsWith("rndis") || lower.startsWith("ncm") || lower.startsWith("usb") ->
                HotspotInterfaceKind.USB_TETHER
            lower.startsWith("bt-pan") || lower.startsWith("bnep") -> HotspotInterfaceKind.BLUETOOTH_PAN
            lower.startsWith("eth") || lower.startsWith("enx") -> HotspotInterfaceKind.ETHERNET_TETHER
            else -> HotspotInterfaceKind.OTHER
        }
    }

    /**
     * Returns true if an interface is a known cellular/loopback/VPN/internal interface that
     * must NOT be treated as an auto-detected downstream hotspot interface.
     */
    fun isExcludedNonDownstreamInterface(name: String, excludeUpstreamName: String = ""): Boolean {
        val lower = name.lowercase()
        if (excludeUpstreamName.isNotBlank() && lower == excludeUpstreamName.lowercase()) return true
        return lower == "lo" ||
            lower.startsWith("rmnet") ||
            lower.startsWith("ccmni") ||
            lower.startsWith("r_rmnet") ||
            lower.startsWith("v4-rmnet") ||
            lower.startsWith("clat") ||
            lower.startsWith("tun") ||
            lower.startsWith("fptn") ||
            lower.startsWith("wg") ||
            lower.startsWith("dummy") ||
            lower.startsWith("ifb") ||
            lower.startsWith("sit") ||
            lower.startsWith("ip6tnl") ||
            lower.startsWith("ip_vti") ||
            lower.startsWith("ip6_vti") ||
            lower.startsWith("p2p0")
    }

    /**
     * Extracts downstream interface names from Android's `ip rule show` tethering rules
     * (e.g. `18000: from all iif ap_br_wlan2 lookup ...`), discovering ANY OEM/bridge interface name.
     */
    fun parseTetheringRuleInterfaces(ipRuleOutput: String): Set<String> {
        val found = linkedSetOf<String>()
        val ruleRegex = Regex("""^\s*(1[78]\d{3}):.*\biif\s+([a-zA-Z0-9._-]+)\b""")
        for (line in ipRuleOutput.lineSequence()) {
            val match = ruleRegex.find(line) ?: continue
            val iface = sanitizeInterfaceName(match.groupValues[2]) ?: continue
            if (iface != "lo") found.add(iface)
        }
        return found
    }

    /**
     * Sanitizes a SoftAP SSID or passphrase against shell metacharacters, newlines, and quotes.
     */
    fun sanitizeSoftApCredential(raw: String, maxLen: Int): String =
        raw.trim()
            .replace(Regex("""[\r\n\t'"`$\\;|&<>]"""), "")
            .take(maxLen)

    /**
     * Builds a shell-safe Root command to start Wi-Fi SoftAP:
     * - When [useSystemConfig] is true: uses Android's configured hotspot credentials via
     *   `cmd connectivity tether wifi on` / `cmd tethering start-tethering wifi` (NEVER invents fake SSID/passwords!).
     * - When [useSystemConfig] is false: validates user SSID + password and invokes `cmd wifi start-softap`
     *   with exact user credentials, security mode, and frequency band.
     */
    fun buildSoftApStartCommand(
        useSystemConfig: Boolean,
        customSsid: String = "",
        customPassword: String = "",
        band: HotspotBand = HotspotBand.AUTO,
        security: HotspotSecurity = HotspotSecurity.WPA2,
    ): Result<String> {
        if (useSystemConfig) {
            return Result.success(
                "cmd connectivity tether wifi on 2>/dev/null || cmd tethering start-tethering wifi 2>/dev/null || false",
            )
        }
        val cleanSsid = sanitizeSoftApCredential(customSsid, 32)
        if (cleanSsid.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Укажите имя сети (SSID) точки доступа в настройках ниже."),
            )
        }
        val cleanPass = sanitizeSoftApCredential(customPassword, 63)
        if (security != HotspotSecurity.OPEN && cleanPass.length < 8) {
            return Result.failure(
                IllegalArgumentException("Пароль точки доступа для ${security.cliValue.uppercase()} должен содержать минимум 8 символов."),
            )
        }
        val bandFlag = band.cliFlag?.let { " -b $it" }.orEmpty()
        val cmd = if (security == HotspotSecurity.OPEN) {
            "cmd wifi start-softap '$cleanSsid' open$bandFlag"
        } else {
            "cmd wifi start-softap '$cleanSsid' ${security.cliValue} '$cleanPass'$bandFlag"
        }
        return Result.success(cmd)
    }

    /**
     * Generates idempotent root shell commands implementing Mygod/VPNHotspot forwarding,
     * NAT masquerading, ip-rule policy routing, and optional carrier TTL bypass.
     */
    fun buildStartCommands(
        downstreamInterfaces: List<HotspotDownstreamInterface>,
        upstreamInterface: String,
        upstreamTable: String,
        bypassCarrierTtl: Boolean = true,
        ttlValue: Int = DEFAULT_BYPASS_TTL,
        killSwitchEnabled: Boolean = false,
        disableTetherOffload: Boolean = true,
        redirectDnsToVpn: Boolean = true,
        vpnDnsIpv4: String = DEFAULT_HOTSPOT_DNS_IPV4,
        blockIpv6Leak: Boolean = true,
    ): List<String> {
        val safeUpstream = sanitizeInterfaceName(upstreamInterface)
            ?: throw IllegalArgumentException("Invalid upstream interface: '$upstreamInterface'")
        val safeTable = sanitizeTableId(upstreamTable)
            ?: throw IllegalArgumentException("Invalid upstream routing table: '$upstreamTable'")
        val validDownstreams = downstreamInterfaces.mapNotNull { iface ->
            val safeName = sanitizeInterfaceName(iface.name) ?: return@mapNotNull null
            if (safeName == safeUpstream) return@mapNotNull null
            iface.copy(
                name = safeName,
                subnetCidr = sanitizeCidr(iface.subnetCidr),
            )
        }.distinctBy { it.name }

        require(validDownstreams.isNotEmpty()) { "At least one valid downstream interface is required" }

        val safeTtl = clampTtl(ttlValue)
        val safeDns = SafeRootRulePlanner.sanitizeIpv4OrNull(vpnDnsIpv4) ?: DEFAULT_HOTSPOT_DNS_IPV4
        val cmds = mutableListOf<String>()

        // Always start from a clean slate
        cmds.addAll(buildStopCommands(validDownstreams.map { it.name }))

        // 0. Disable hardware tether offload (Mygod/VPNHotspot TetherOffloadManager):
        //    Qualcomm/MediaTek HW offload bypasses iptables/ip-rule completely unless disabled.
        if (disableTetherOffload) {
            cmds.add("settings put global tether_offload_disabled 1 2>/dev/null || true")
        }

        // 1. Enable Android netd & kernel IPv4 forwarding
        cmds.add("ndc ipfwd enable vpnhotspot 2>/dev/null || true")
        cmds.add("sysctl -w net.ipv4.ip_forward=1 2>/dev/null || echo 1 > /proc/sys/net/ipv4/ip_forward")

        // 2. Ensure upstream routing table has a default route via the active VPN interface
        if (safeTable == SafeRootRulePlanner.ROUTING_TABLE_ID.toString()) {
            cmds.add(
                "ip route replace default dev $safeUpstream src ${SafeRootRulePlanner.DEFAULT_CLIENT_IPV4} table $safeTable 2>/dev/null || true",
            )
        } else {
            cmds.add("ip route show table $safeTable | grep -q default || ip route replace default dev $safeUpstream table $safeTable 2>/dev/null || true")
        }

        // 3. Mygod/VPNHotspot isolated FORWARD chain (`vpnhotspot_fwd`)
        cmds.add("iptables -w -t filter -N $CHAIN_FORWARD")
        for (down in validDownstreams) {
            cmds.add("iptables -w -t filter -A $CHAIN_FORWARD -i ${down.name} -o $safeUpstream -j ACCEPT")
            cmds.add(
                "iptables -w -t filter -A $CHAIN_FORWARD -i $safeUpstream -o ${down.name} -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT 2>/dev/null || " +
                    "iptables -w -t filter -A $CHAIN_FORWARD -i $safeUpstream -o ${down.name} -m state --state ESTABLISHED,RELATED -j ACCEPT",
            )
            if (killSwitchEnabled) {
                cmds.add(
                    "iptables -w -t filter -A $CHAIN_FORWARD -i ${down.name} ! -o $safeUpstream -j REJECT --reject-with icmp-net-prohibited",
                )
            }
        }
        cmds.add("iptables -w -t filter -I FORWARD 1 -j $CHAIN_FORWARD")

        // 3b. Block IPv6 tethering leaks when VPN tunnels IPv4 (prevents carrier IPv6 bypass)
        if (blockIpv6Leak) {
            cmds.add("ip6tables -w -t filter -N $CHAIN_FORWARD6 2>/dev/null || true")
            cmds.add("ip6tables -w -t filter -F $CHAIN_FORWARD6 2>/dev/null || true")
            for (down in validDownstreams) {
                cmds.add(
                    "ip6tables -w -t filter -A $CHAIN_FORWARD6 -i ${down.name} -j REJECT 2>/dev/null || true",
                )
                cmds.add("ip -6 rule add iif ${down.name} unreachable pref $RULE_PRIORITY_IPV6_BLOCK 2>/dev/null || true")
            }
            cmds.add("ip6tables -w -t filter -I FORWARD 1 -j $CHAIN_FORWARD6 2>/dev/null || true")
        }

        // 4. Mygod/VPNHotspot isolated NAT MASQUERADE chain (`vpnhotspot_masquerade`)
        cmds.add("iptables -w -t nat -N $CHAIN_MASQUERADE")
        val addedSubnets = linkedSetOf<String>()
        for (down in validDownstreams) {
            val cidr = down.subnetCidr
            if (cidr != null && addedSubnets.add(cidr)) {
                cmds.add("iptables -w -t nat -A $CHAIN_MASQUERADE -s $cidr -o $safeUpstream -j MASQUERADE")
            }
        }
        if (addedSubnets.isEmpty()) {
            cmds.add("iptables -w -t nat -A $CHAIN_MASQUERADE -o $safeUpstream -j MASQUERADE")
        }
        cmds.add("iptables -w -t nat -I POSTROUTING 1 -j $CHAIN_MASQUERADE")

        // 4b. Redirect tethered client DNS queries (UDP/TCP 53) through the VPN DNS server
        //     so Android's local dnsmasq never leaks DNS onto cellular or fails behind ISP filtering.
        if (redirectDnsToVpn) {
            cmds.add("iptables -w -t nat -N $CHAIN_DNS 2>/dev/null || true")
            cmds.add("iptables -w -t nat -F $CHAIN_DNS 2>/dev/null || true")
            for (down in validDownstreams) {
                cmds.add(
                    "iptables -w -t nat -A $CHAIN_DNS -i ${down.name} -p udp --dport 53 -j DNAT --to-destination $safeDns:53 2>/dev/null || true",
                )
                cmds.add(
                    "iptables -w -t nat -A $CHAIN_DNS -i ${down.name} -p tcp --dport 53 -j DNAT --to-destination $safeDns:53 2>/dev/null || true",
                )
            }
            cmds.add("iptables -w -t nat -I PREROUTING 1 -j $CHAIN_DNS 2>/dev/null || true")
        }

        // 5. Optional Carrier Tethering Restriction Bypass (TTL = 64 / IPv6 HL = 64)
        //    Normalizes tethered client TTL so mobile carriers cannot detect tethering hops.
        if (bypassCarrierTtl) {
            cmds.add("iptables -w -t mangle -N $CHAIN_TTL 2>/dev/null || true")
            cmds.add("iptables -w -t mangle -F $CHAIN_TTL 2>/dev/null || true")
            cmds.add("iptables -w -t mangle -A $CHAIN_TTL -o $safeUpstream -j TTL --ttl-set $safeTtl 2>/dev/null || true")
            cmds.add("iptables -w -t mangle -I POSTROUTING 1 -j $CHAIN_TTL 2>/dev/null || true")
            // Also clamp TCP MSS on forwarded hotspot traffic to prevent MTU fragmentation stalls over VPN
            cmds.add(
                "iptables -w -t mangle -A $CHAIN_TTL -o $safeUpstream -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu 2>/dev/null || true",
            )
            cmds.add("ip6tables -w -t mangle -N $CHAIN_TTL 2>/dev/null || true")
            cmds.add("ip6tables -w -t mangle -F $CHAIN_TTL 2>/dev/null || true")
            cmds.add("ip6tables -w -t mangle -A $CHAIN_TTL -o $safeUpstream -j HL --hl-set $safeTtl 2>/dev/null || true")
            cmds.add("ip6tables -w -t mangle -I POSTROUTING 1 -j $CHAIN_TTL 2>/dev/null || true")
        }

        // 6. Mygod/VPNHotspot policy routing (`ip rule` per downstream interface at pref 17900)
        //    When Kill-Switch is enabled, add `unreachable` at pref 17905 (strictly before AOSP 18000)
        //    so traffic never falls back to direct mobile carrier if the VPN routing table empties.
        for (down in validDownstreams) {
            cmds.add("ip rule add iif ${down.name} lookup $safeTable pref $RULE_PRIORITY_TETHERING")
            if (killSwitchEnabled) {
                cmds.add("ip rule add iif ${down.name} unreachable pref $RULE_PRIORITY_KILLSWITCH 2>/dev/null || true")
            }
        }
        cmds.add("ip route flush cache 2>/dev/null || true")

        return cmds
    }

    /**
     * Generates idempotent cleanup commands removing all `vpnhotspot_*` chains and `pref 17900` rules.
     */
    fun buildStopCommands(downstreamInterfaceNames: Collection<String> = emptyList()): List<String> {
        val cmds = mutableListOf<String>()
        // Remove all priority 17900 / 17901 / 17905 policy rules cleanly
        for (raw in downstreamInterfaceNames) {
            val safe = sanitizeInterfaceName(raw) ?: continue
            cmds.add("ip rule del iif $safe pref $RULE_PRIORITY_TETHERING 2>/dev/null || true")
            cmds.add("ip rule del iif $safe pref $RULE_PRIORITY_KILLSWITCH 2>/dev/null || true")
            cmds.add("ip -6 rule del iif $safe pref $RULE_PRIORITY_IPV6_BLOCK 2>/dev/null || true")
        }
        cmds.add("while ip rule del pref $RULE_PRIORITY_TETHERING 2>/dev/null; do :; done")
        cmds.add("while ip rule del pref $RULE_PRIORITY_KILLSWITCH 2>/dev/null; do :; done")
        cmds.add("while ip -6 rule del pref $RULE_PRIORITY_IPV6_BLOCK 2>/dev/null; do :; done")

        cmds.add("iptables -w -t filter -D FORWARD -j $CHAIN_FORWARD 2>/dev/null || true")
        cmds.add("iptables -w -t filter -F $CHAIN_FORWARD 2>/dev/null || true")
        cmds.add("iptables -w -t filter -X $CHAIN_FORWARD 2>/dev/null || true")

        cmds.add("ip6tables -w -t filter -D FORWARD -j $CHAIN_FORWARD6 2>/dev/null || true")
        cmds.add("ip6tables -w -t filter -F $CHAIN_FORWARD6 2>/dev/null || true")
        cmds.add("ip6tables -w -t filter -X $CHAIN_FORWARD6 2>/dev/null || true")

        cmds.add("iptables -w -t nat -D POSTROUTING -j $CHAIN_MASQUERADE 2>/dev/null || true")
        cmds.add("iptables -w -t nat -F $CHAIN_MASQUERADE 2>/dev/null || true")
        cmds.add("iptables -w -t nat -X $CHAIN_MASQUERADE 2>/dev/null || true")

        cmds.add("iptables -w -t nat -D PREROUTING -j $CHAIN_DNS 2>/dev/null || true")
        cmds.add("iptables -w -t nat -F $CHAIN_DNS 2>/dev/null || true")
        cmds.add("iptables -w -t nat -X $CHAIN_DNS 2>/dev/null || true")

        cmds.add("iptables -w -t mangle -D POSTROUTING -j $CHAIN_TTL 2>/dev/null || true")
        cmds.add("iptables -w -t mangle -F $CHAIN_TTL 2>/dev/null || true")
        cmds.add("iptables -w -t mangle -X $CHAIN_TTL 2>/dev/null || true")

        cmds.add("ip6tables -w -t mangle -D POSTROUTING -j $CHAIN_TTL 2>/dev/null || true")
        cmds.add("ip6tables -w -t mangle -F $CHAIN_TTL 2>/dev/null || true")
        cmds.add("ip6tables -w -t mangle -X $CHAIN_TTL 2>/dev/null || true")

        cmds.add("ndc ipfwd disable vpnhotspot 2>/dev/null || true")
        cmds.add("settings delete global tether_offload_disabled 2>/dev/null || settings put global tether_offload_disabled 0 2>/dev/null || true")
        cmds.add("ip route flush cache 2>/dev/null || true")
        return cmds
    }

    /**
     * Parses `ip -4 -o addr show` output to detect candidate downstream tethering interfaces
     * (including OEM bridges like `ap_br_*`, `swlan*`, `softap*`, `wlan_ap*`, `rndis*`, `ncm*`,
     * `usb*`, `bt-pan`, `bnep*`, `eth*`, `p2p-*`, interfaces from `ip rule pref 18000`, and user
     * manual interfaces) along with their IPv4 subnets.
     */
    fun parseIpAddrInterfaces(
        output: String,
        activeSharedNames: Set<String> = emptySet(),
        tetheringRuleIfaces: Set<String> = emptySet(),
        manualInterfaces: Set<String> = emptySet(),
        excludeUpstreamName: String = "",
    ): List<HotspotDownstreamInterface> {
        val result = linkedMapOf<String, HotspotDownstreamInterface>()
        val lineRegex = Regex("""^\d+:\s+([a-zA-Z0-9._-]+)\s+inet\s+(\d+\.\d+\.\d+\.\d+)/(\d+)""")
        for (rawLine in output.lineSequence()) {
            val match = lineRegex.find(rawLine.trim()) ?: continue
            val iface = sanitizeInterfaceName(match.groupValues[1]) ?: continue
            val isExplicit = iface in activeSharedNames || iface in tetheringRuleIfaces || iface in manualInterfaces
            if (!isExplicit && isExcludedNonDownstreamInterface(iface, excludeUpstreamName)) continue
            if (excludeUpstreamName.isNotBlank() && iface.equals(excludeUpstreamName, ignoreCase = true)) continue
            val ip = SafeRootRulePlanner.sanitizeIpv4OrNull(match.groupValues[2]) ?: continue
            val prefix = match.groupValues[3].toIntOrNull()?.coerceIn(8, 32) ?: 24
            val kind = classifyInterfaceKind(iface)
            // Only include wlan0 if it is hosting a tethering subnet, listed in tethering ip rules, or explicitly selected
            if (iface == "wlan0" && !isLikelyTetheringGatewayIp(ip) && !isExplicit) {
                continue
            }
            val subnet = CidrBlock.parse("$ip/$prefix").toCidrString()
            result[iface] = HotspotDownstreamInterface(
                name = iface,
                ipv4Address = ip,
                prefixLength = prefix,
                subnetCidr = subnet,
                kind = if (iface == "wlan0" || iface in tetheringRuleIfaces && kind == HotspotInterfaceKind.OTHER) {
                    HotspotInterfaceKind.WIFI_AP
                } else {
                    kind
                },
                isUp = true,
                isSharedViaVpn = iface in activeSharedNames,
            )
        }
        // Include any explicitly discovered tethering-rule or manual interface even if its IPv4 wasn't assigned yet
        for (extra in (tetheringRuleIfaces + manualInterfaces)) {
            val safe = sanitizeInterfaceName(extra) ?: continue
            if (safe == "lo" || (excludeUpstreamName.isNotBlank() && safe.equals(excludeUpstreamName, ignoreCase = true))) continue
            if (safe !in result) {
                result[safe] = HotspotDownstreamInterface(
                    name = safe,
                    ipv4Address = null,
                    prefixLength = 24,
                    subnetCidr = null,
                    kind = classifyInterfaceKind(safe),
                    isUp = true,
                    isSharedViaVpn = safe in activeSharedNames,
                )
            }
        }
        return result.values.sortedWith(
            compareByDescending<HotspotDownstreamInterface> { it.isSharedViaVpn }
                .thenBy { it.kind.ordinal }
                .thenBy { it.name },
        )
    }

    /**
     * Parses ALL non-loopback UP interfaces from `ip -4 -o addr show up` + `ip -o link show up`
     * so users on exotic OEM firmware can manually select ANY downstream interface name.
     */
    fun parseAllCandidateInterfaces(
        ipAddrOutput: String,
        ipLinkOutput: String = "",
        activeSharedNames: Set<String> = emptySet(),
        manualInterfaces: Set<String> = emptySet(),
        excludeUpstreamName: String = "",
    ): List<HotspotDownstreamInterface> {
        val result = linkedMapOf<String, HotspotDownstreamInterface>()
        val addrRegex = Regex("""^\d+:\s+([a-zA-Z0-9._-]+)\s+inet\s+(\d+\.\d+\.\d+\.\d+)/(\d+)""")
        for (rawLine in ipAddrOutput.lineSequence()) {
            val match = addrRegex.find(rawLine.trim()) ?: continue
            val iface = sanitizeInterfaceName(match.groupValues[1]) ?: continue
            if (iface == "lo" || (excludeUpstreamName.isNotBlank() && iface.equals(excludeUpstreamName, ignoreCase = true))) continue
            val ip = SafeRootRulePlanner.sanitizeIpv4OrNull(match.groupValues[2]) ?: continue
            val prefix = match.groupValues[3].toIntOrNull()?.coerceIn(8, 32) ?: 24
            val subnet = CidrBlock.parse("$ip/$prefix").toCidrString()
            result[iface] = HotspotDownstreamInterface(
                name = iface,
                ipv4Address = ip,
                prefixLength = prefix,
                subnetCidr = subnet,
                kind = classifyInterfaceKind(iface),
                isUp = true,
                isSharedViaVpn = iface in activeSharedNames,
            )
        }
        val linkRegex = Regex("""^\d+:\s+([a-zA-Z0-9._-]+)(?:@[^:]+)?:\s+<[^>]*UP[^>]*>""")
        for (rawLine in ipLinkOutput.lineSequence()) {
            val match = linkRegex.find(rawLine.trim()) ?: continue
            val iface = sanitizeInterfaceName(match.groupValues[1]) ?: continue
            if (iface == "lo" || iface in result || (excludeUpstreamName.isNotBlank() && iface.equals(excludeUpstreamName, ignoreCase = true))) continue
            if (iface.startsWith("dummy") || iface.startsWith("ifb") || iface.startsWith("ip6tnl") || iface.startsWith("sit")) continue
            result[iface] = HotspotDownstreamInterface(
                name = iface,
                ipv4Address = null,
                prefixLength = 24,
                subnetCidr = null,
                kind = classifyInterfaceKind(iface),
                isUp = true,
                isSharedViaVpn = iface in activeSharedNames,
            )
        }
        for (manual in manualInterfaces) {
            val safe = sanitizeInterfaceName(manual) ?: continue
            if (safe == "lo" || safe in result) continue
            result[safe] = HotspotDownstreamInterface(
                name = safe,
                ipv4Address = null,
                prefixLength = 24,
                subnetCidr = null,
                kind = classifyInterfaceKind(safe),
                isUp = true,
                isSharedViaVpn = safe in activeSharedNames,
            )
        }
        return result.values.sortedWith(
            compareByDescending<HotspotDownstreamInterface> { it.isSharedViaVpn }
                .thenBy { it.kind.ordinal }
                .thenBy { it.name },
        )
    }

    private fun isLikelyTetheringGatewayIp(ip: String): Boolean {
        return ip.startsWith("192.168.43.") ||
            ip.startsWith("192.168.49.") ||
            ip.startsWith("192.168.42.") ||
            ip.startsWith("192.168.44.") ||
            ip.startsWith("192.168.137.") ||
            ip.startsWith("10.119.") ||
            ip.startsWith("172.20.10.")
    }

    /**
     * Parses `ip neigh show` output into structured [HotspotNeighbour] client records
     * (exact Mygod/VPNHotspot `IpNeighbourMonitor` format: `<ip> dev <iface> lladdr <mac> <STATE>`).
     */
    fun parseIpNeighbours(
        output: String,
        filterInterfaces: Set<String> = emptySet(),
    ): List<HotspotNeighbour> {
        val clients = mutableListOf<HotspotNeighbour>()
        for (rawLine in output.lineSequence()) {
            val parts = rawLine.trim().split(Regex("\\s+"))
            if (parts.size < 4) continue
            val ip = SafeRootRulePlanner.sanitizeIpv4OrNull(parts[0]) ?: continue
            val devIdx = parts.indexOf("dev")
            if (devIdx < 0 || devIdx + 1 >= parts.size) continue
            val iface = sanitizeInterfaceName(parts[devIdx + 1]) ?: continue
            if (isExcludedNonDownstreamInterface(iface)) continue
            if (filterInterfaces.isNotEmpty() && iface !in filterInterfaces) continue

            val lladdrIdx = parts.indexOf("lladdr")
            val mac = if (lladdrIdx >= 0 && lladdrIdx + 1 < parts.size) {
                parts[lladdrIdx + 1].lowercase()
            } else {
                ""
            }
            val rawState = parts.last().uppercase()
            val state = when (rawState) {
                "REACHABLE" -> NeighbourReachability.REACHABLE
                "STALE" -> NeighbourReachability.STALE
                "DELAY" -> NeighbourReachability.DELAY
                "PROBE" -> NeighbourReachability.PROBE
                "PERMANENT" -> NeighbourReachability.PERMANENT
                "FAILED" -> NeighbourReachability.FAILED
                "INCOMPLETE" -> NeighbourReachability.INCOMPLETE
                else -> NeighbourReachability.UNKNOWN
            }
            if (state == NeighbourReachability.FAILED || state == NeighbourReachability.INCOMPLETE) {
                continue
            }
            clients.add(
                HotspotNeighbour(
                    ip = ip,
                    mac = mac,
                    interfaceName = iface,
                    state = state,
                ),
            )
        }
        return clients.distinctBy { "${it.interfaceName}|${it.ip}" }
            .sortedWith(compareByDescending<HotspotNeighbour> { it.isActive }.thenBy { it.ip })
    }

    /**
     * Discovers the Linux routing table ID associated with [upstreamInterface] from `ip route show table all`
     * or `ip rule show` (handles both Android VpnService `tun0` tables like `tun0`/`1025` and Root `fptn0` table `198`).
     */
    fun parseUpstreamTable(
        ipRouteAllOutput: String,
        ipRuleOutput: String,
        upstreamInterface: String,
        activeRootTunName: String = SafeRootRulePlanner.DEFAULT_TUN_NAME,
        ipLinkOutput: String = "",
    ): String? {
        val safeUpstream = sanitizeInterfaceName(upstreamInterface) ?: return null
        if (safeUpstream.startsWith("fptn") ||
            safeUpstream == SafeRootRulePlanner.DEFAULT_TUN_NAME ||
            (activeRootTunName.isNotBlank() && safeUpstream == activeRootTunName)
        ) {
            return SafeRootRulePlanner.ROUTING_TABLE_ID.toString()
        }
        // Look for `default dev tun0 table <tableId>` in `ip route show table all`
        val routeRegex = Regex("""\bdev\s+${Regex.escape(safeUpstream)}\b.*\btable\s+([a-zA-Z0-9_-]+)""")
        for (line in ipRouteAllOutput.lineSequence()) {
            val match = routeRegex.find(line)
            if (match != null) {
                val table = sanitizeTableId(match.groupValues[1])
                if (table != null && table != "local" && table != "main") {
                    return table
                }
            }
        }
        // Fallback 1: look for `lookup <safeUpstream>` in `ip rule show`
        val ruleRegex = Regex("""\blookup\s+(${Regex.escape(safeUpstream)}|[0-9]+)\b""")
        for (line in ipRuleOutput.lineSequence()) {
            if (line.contains(safeUpstream)) {
                val match = ruleRegex.find(line)
                if (match != null) {
                    val table = sanitizeTableId(match.groupValues[1])
                    if (table != null && table != "local" && table != "main") {
                        return table
                    }
                }
            }
        }
        // Fallback 2: AOSP Netd derives interface table ID as (1000 + ifindex) from `ip -o link show`
        if (ipLinkOutput.isNotBlank()) {
            val linkRegex = Regex("""^\s*(\d+):\s+${Regex.escape(safeUpstream)}(?:@[^:]+)?:\s+""")
            for (line in ipLinkOutput.lineSequence()) {
                val match = linkRegex.find(line)
                val ifIndex = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (ifIndex != null && ifIndex > 0) {
                    return (AOSP_NETD_TABLE_OFFSET + ifIndex).toString()
                }
            }
        }
        return safeUpstream
    }
}
