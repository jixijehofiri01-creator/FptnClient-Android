package com.example.domain.root

import com.example.domain.routing.CidrBlock
import com.example.domain.routing.SmartRfRouter

/**
 * Generates strictly isolated Netfilter / policy-routing scripts for Stealth Safe Root Mode
 * (Magisk / KernelSU / APatch + kernel TUN fptn0 without Android VpnService):
 *
 * Safety & Stealth invariants:
 * 1. Uses ONLY dedicated custom chains:
 *    - mangle: FPTN_OUTPUT / FPTN_PREROUTING
 *    - nat:    FPTN_POSTROUTING (SNAT -> 10.10.0.1 on fptn0) / FPTN_DNS_NAT (UDP/53 -> tunnel DNS)
 * 2. Policy rule at pref 12600 (after AOSP RULE_PRIORITY_SECURE_VPN 12000, before default routes).
 * 3. NEVER modifies system netd chains, NEVER installs global ip6tables DROP on wlan+, NEVER alters rp_filter.
 * 4. Always bypasses our own app UID (--uid-owner), uid 0 (root), AID_NETWORK_STACK (1073), VPN server IP, loopback, and RFC1918 LAN.
 * 5. Forces Telegram DC CIDRs through the tunnel mark BEFORE any Smart RF bypass rules.
 * 6. Synchronous idempotent cleanup tears down all custom chains, ip rule, table 198, and fptn0.
 */
object SafeRootRulePlanner {

    const val CHAIN_SELF_OUTPUT = "FPTN_SELF_OUT"
    const val CHAIN_OUTPUT = "FPTN_OUTPUT"
    const val CHAIN_DYNAMIC_DIRECT = "FPTN_DIRECT_DYN"
    const val CHAIN_PREROUTING = "FPTN_PREROUTING"
    const val CHAIN_POSTROUTING = "FPTN_POSTROUTING"
    const val CHAIN_POSTROUTING_MSS = "FPTN_MSS"
    const val CHAIN_TTL_MANGLE = "FPTN_TTL_MANGLE"
    const val CHAIN_DNS_NAT = "FPTN_DNS_NAT"
    const val CHAIN_DNS_GUARD = "FPTN_DNS_GUARD"
    const val IPSET_DIRECT_NET = "fptn_direct_net"
    const val ROUTING_TABLE_ID = 198
    /**
     * Dedicated physical-uplink routing table (197) used strictly by FPTN's own UID sockets
     * (`FPTN_SELF_BYPASS_MARK = 0x47000000/0xFF000000`) at priority `11500` - strictly BEFORE
     * AOSP `RULE_PRIORITY_VPN_OUTPUT_TO_LOCAL` (12000) and `RULE_PRIORITY_SECURE_VPN` (13000).
     * Guarantees FPTN's upstream tunnel NEVER routes into a secondary VPN (`tun0`) and NEVER
     * fails with ENETUNREACH even when another Android VpnService becomes the system default network!
     */
    const val PHYSICAL_BYPASS_TABLE_ID = 197
    const val SELF_UID_RULE_PREF = 11400
    const val SELF_BYPASS_RULE_PREF = 11500
    /**
     * Upper-byte fwmark (bits 24..31 = 0x46000000/0xFF000000).
     * Preserves AOSP Fwmark lower 24 bits (netId 0..15, explicitlySelected bit 16,
     * protectedFromVpn bit 17 = 0x20000, permission bits 18..19) so Google Play Services,
     * NetworkStack, and secondary non-Root VpnService apps NEVER break or loop!
     */
    const val FWMARK_HEX = "0x46000000"
    const val FWMARK_MASK = "0x46000000/0xFF000000"
    const val LEGACY_FWMARK_HEX = "0x4650"

    /**
     * Policy routing priority 14500: strictly AFTER AOSP `RULE_PRIORITY_SECURE_VPN` (13000) &
     * `RULE_PRIORITY_PROHIBIT_NON_VPN` (14000), and strictly BEFORE `RULE_PRIORITY_EXPLICIT_NETWORK`
     * (15000), `RULE_PRIORITY_BYPASSABLE_VPN` (23000), and `RULE_PRIORITY_DEFAULT_NETWORK` (28000).
     *
     * Enables deadlock-free chaining with ANY secondary Android VPN:
     * - Regular apps routed into a Secure/Always-On secondary VPN hit 13000 -> `tun0` directly;
     * - Regular apps routed into a Bypassable secondary VPN (`23000 -> tun0`) have `oif = tun0`,
     *   bypass `FPTN_OUTPUT` via `-o tun+ -j RETURN`, and stay unmarked;
     * - The secondary VPN app's own `VpnService.protect()`ed upstream socket (bit `0x20000` set,
     *   `oif = wlan0/rmnet0`) skips `13000`/`23000`, receives `0x46000000` in `FPTN_OUTPUT`, and
     *   hits `14500 -> table 198 (fptn0)` BEFORE `15000 EXPLICIT_NETWORK`!
     */
    const val RULE_PREF = 14500
    const val LEGACY_RULE_PREF = 12600
    const val DEFAULT_TUN_NAME = "fptn0"
    const val DEFAULT_CLIENT_IPV4 = "10.10.0.1"

    /**
     * Linux `root` UID (0): bypassing uid 0 guarantees `netd`, kernel helpers, and Magisk/KernelSU
     * root daemons NEVER loop through the FPTN tunnel.
     */
    const val AID_ROOT = 0

    /**
     * Android `AID_NETWORK_STACK` (1073): runs `NetworkMonitor` HTTP 204 / DNS connectivity validation
     * on Google Pixel & AOSP Android 10-16. Bypassing this UID prevents false "!" ("No Internet")
     * indicators and physical network demotion during Wi-Fi <-> Cellular / cell-tower handovers.
     */
    const val AID_NETWORK_STACK = 1073
    val DEFAULT_SYSTEM_BYPASS_UIDS: Set<Int> = setOf(AID_ROOT, AID_NETWORK_STACK)

    /**
     * Clears AOSP Fwmark lower 17 bits (`netId` bits 0..15 + `explicitlySelected` bit 16 = 0x0001FFFF)
     * while preserving permission bits (18..19) and upper-byte policy mark.
     * CRITICAL for VPN chaining: when another Android VpnService (`tun0`) is active, Android stamps
     * newly created sockets with `tun0`'s `netId`. Clearing bits 0..16 alongside setting bit 17
     * (`0x20000`) and `0x47000000` ensures `ip_route_me_harder()` ALWAYS hits `pref 11500 -> table 197`
     * and NEVER bounces FPTN's own sockets back into `tun0` via `EXPLICIT_NETWORK` (15000) or
     * `IMPLICIT_NETWORK` (22000)!
     */
    const val ANDROID_CLEAR_EXPLICIT_NETID_MARK = "0x0/0x0001FFFF"

    /**
     * Android AOSP Fwmark `protectedFromVpn` bit (bit 17 = 0x20000).
     * Marking FPTN's own UID sockets with 0x20000/0x20000 makes them bypass any secondary non-Root
     * Android `VpnService` (`tun0` at netd pref 13000 / 23000), allowing seamless VPN chaining:
     * `Apps -> Other non-Root VPN (tun0) -> FPTN Stealth Root (fptn0) -> Internet` with ZERO deadlock!
     */
    const val ANDROID_PROTECTED_FROM_VPN_MARK = "0x20000/0x20000"

    /**
     * Dedicated upper-byte fwmark (0x47 != 0x46 tunnel mark) placed on FPTN's own UID sockets
     * whenever secondary VPN chaining is enabled. Combined with `0x20000/0x20000`, this lets
     * `nat FPTN_POSTROUTING` apply `MASQUERADE` on physical egress interfaces (`! -o lo`),
     * rewriting any stale `tun0` source IP stamped during Linux's pre-mangle route lookup
     * back to the real `wlan0`/`rmnet0` address so FPTN never stalls when another VPN starts!
     */
    const val FPTN_SELF_BYPASS_MARK = "0x47000000/0xFF000000"

    val SECONDARY_VPN_INTERFACES: List<String> = listOf(
        "tun+",
        "wg+",
        "awg+",
        "amnezia+",
        "utun+",
        "ppp+",
        "tailscale+",
        "sing+",
        "Meta+",
        "clash+",
        "mihomo+",
        "xray+",
        "v2ray+",
        "zt+",
        "outline+",
    )

    private val SAFE_DYNAMIC_IFACE_REGEX = Regex("^[a-zA-Z0-9_.-]{1,15}$")
    private val NON_VPN_INTERFACE_PREFIXES = listOf(
        "lo",
        "dummy",
        "ifb",
        "ip6tnl",
        "ip_vti",
        "ip6_vti",
        "sit",
        "gre",
        "erspan",
        "v4-",
        "clat",
        "rmnet",
        "ccmni",
        "seth",
        "pdp",
        "wwan",
        "rndis",
        "usb",
        "ncm",
        "eth",
        "p2p",
        "ap",
        "swlan",
        "softap",
        "bt-",
        "wlan",
    )

    val PRESET_TUN_NAMES = listOf("fptn0", "rmnet_data9", "ccmni9", "eth_local0")
    private val SAFE_TUN_REGEX = Regex("^[a-z][a-z0-9_]{1,11}$")

    fun sanitizeTunName(raw: String?): String {
        val candidate = raw?.trim()?.lowercase().orEmpty()
        if (candidate.isBlank()) return DEFAULT_TUN_NAME
        // Never collide with Android's own VpnService `tun0..tun9` naming!
        if (candidate.startsWith("tun") && candidate.length <= 5) return DEFAULT_TUN_NAME
        return if (SAFE_TUN_REGEX.matches(candidate)) candidate else DEFAULT_TUN_NAME
    }

    /**
     * Validates an arbitrary runtime-discovered secondary VPN interface name (e.g., `noname0`,
     * `xray_vpn`, `hiddify0`, `tun0`, `wg0`). Rejects shell metacharacters, FPTN's own TUN,
     * loopback, and physical/system interfaces so ANY no-name VPN interface can be safely bypassed.
     */
    fun sanitizeSecondaryInterfaceName(
        raw: String?,
        ownTunName: String = DEFAULT_TUN_NAME,
    ): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty() || !SAFE_DYNAMIC_IFACE_REGEX.matches(candidate)) return null
        val safeOwn = sanitizeTunName(ownTunName)
        if (candidate.equals(safeOwn, ignoreCase = true)) return null
        val lower = candidate.lowercase()
        if (lower == "lo") return null
        if (NON_VPN_INTERFACE_PREFIXES.any { prefix ->
                if (prefix == "lo" || prefix == "ap") {
                    lower == prefix || (prefix == "ap" && lower.length > 2 && lower[2].isDigit())
                } else {
                    lower.startsWith(prefix)
                }
            }
        ) {
            return null
        }
        return candidate
    }

    private val FORBIDDEN_PATTERNS = listOf(
        "rp_filter",
        "oem_out",
        "bw_",
        "st_",
        "netd",
        "wlan+",
    )

    fun buildApplyCommands(
        appUid: Int,
        vpnServerIpv4: String,
        tunInterfaceName: String = DEFAULT_TUN_NAME,
        clientTunIpv4: String = DEFAULT_CLIENT_IPV4,
        dnsServerIpv4: String = "1.1.1.1",
        smartRfEnabled: Boolean,
        excludedUids: Set<Int> = emptySet(),
        includedUids: Set<Int> = emptySet(),
        systemBypassUids: Set<Int> = DEFAULT_SYSTEM_BYPASS_UIDS,
        allowSecondaryVpnChaining: Boolean = true,
        bypassCidrs: List<CidrBlock> = SmartRfRouter.russianBypassCidrs,
        extraDirectIpv4s: Set<String> = emptySet(),
        extraVpnIpv4s: Set<String> = emptySet(),
        extraSecondaryVpnInterfaces: Set<String> = emptySet(),
        dnsRedirectEnabled: Boolean = true,
        globalTtlEnabled: Boolean = false,
        globalTtlValue: Int = 64,
        preferredPhysicalInterface: String? = null,
        allowIpv6: Boolean = false,
        blockDotTcp853: Boolean = true,
    ): List<String> {
        val safeTunName = sanitizeTunName(tunInterfaceName)
        val commands = mutableListOf<String>()
        val combinedBypassUids = (excludedUids + systemBypassUids)
            .filter { it >= 0 && it != appUid }
            .sorted()
        val effectiveIncludedUids = includedUids
            .filter { it >= 0 && it != appUid && it !in combinedBypassUids }
            .sorted()
        val isIncludeOnlyMode = effectiveIncludedUids.isNotEmpty()
        val sanitizedExtraSecondaryIfaces = extraSecondaryVpnInterfaces
            .mapNotNull { sanitizeSecondaryInterfaceName(it, safeTunName) }
            .distinct()

        // Start from a clean slate (without destroying the freshly-opened kernel TUN interface).
        commands.addAll(buildRulesOnlyCleanupCommands())

        // 1. Dedicated isolated chains in mangle table.
        require(appUid >= 0) { "Invalid appUid: $appUid" }
        val safeServerIp = sanitizeIpv4OrNull(vpnServerIpv4)
            ?: throw IllegalArgumentException("Invalid vpnServerIpv4 for root routing: '$vpnServerIpv4'")
        val safeClientIp = sanitizeIpv4OrNull(clientTunIpv4) ?: DEFAULT_CLIENT_IPV4
        val safeDnsIp = sanitizeIpv4OrNull(dnsServerIpv4)

        commands.add("iptables -w -t mangle -N $CHAIN_SELF_OUTPUT")
        commands.add("iptables -w -t mangle -N $CHAIN_OUTPUT")
        commands.add("iptables -w -t mangle -N $CHAIN_DYNAMIC_DIRECT")
        commands.add("iptables -w -t mangle -N $CHAIN_PREROUTING")
        commands.add("iptables -w -t mangle -N $CHAIN_POSTROUTING_MSS")

        // Mandatory self-protection chain executed BEFORE FPTN_OUTPUT:
        // Preserves bound physical `netId` bits (preventing ENETUNREACH during handovers), sets
        // `protectedFromVpn` (0x20000), and sets `FPTN_SELF_BYPASS_MARK` (0x47000000/0xFF000000 ->
        // pref 11500 -> physical uplink table 197 with `scope link` + `onlink`), so FPTN's own sockets
        // ALWAYS exit via the physical interface and NEVER deadlock into a secondary VPN (`tun0`)!
        if (allowSecondaryVpnChaining) {
            commands.add("iptables -w -t mangle -A $CHAIN_SELF_OUTPUT -d 127.0.0.0/8 -j RETURN")
            commands.add(
                "iptables -w -t mangle -A $CHAIN_SELF_OUTPUT -m owner --uid-owner $appUid -j MARK --set-xmark $ANDROID_PROTECTED_FROM_VPN_MARK",
            )
            commands.add(
                "iptables -w -t mangle -A $CHAIN_SELF_OUTPUT -m owner --uid-owner $appUid -j MARK --set-xmark $FPTN_SELF_BYPASS_MARK",
            )
        }
        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -m owner --uid-owner $appUid -j RETURN")
        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -o $safeTunName -j RETURN")

        // Coexistence with ANY secondary VPN (both known prefixes AND runtime-discovered arbitrary interface names):
        // Regular app packets headed into ANY secondary VPN exit untouched, while that VPN app's
        // `protect()`ed upstream socket (bit 0x20000 set, exiting physical network) receives upper-byte
        // mark `0x46000000/0xFF000000` and tunnels cleanly through `$safeTunName`!
        if (allowSecondaryVpnChaining) {
            for (iface in SECONDARY_VPN_INTERFACES) {
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -o $iface -j RETURN")
            }
            for (iface in sanitizedExtraSecondaryIfaces) {
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -o $iface -j RETURN")
            }
        }

        // Mandatory bypass: Android NetworkStack / CaptivePortal + Per-App excluded UIDs
        // (prevents Google Pixel "!" No-Internet badge & preserves protected RU apps).
        // NOTE: Keep AID_ROOT (0) AFTER the tunnel DNS mark below so Android's system DNS resolver
        // daemon (UID 0) routes DNS into $safeTunName for Live Split-DNS (.ru direct bypass)!
        val nonRootBypassUids = combinedBypassUids.filter { it != AID_ROOT }
        val hasRootBypass = AID_ROOT in combinedBypassUids
        for (uid in nonRootBypassUids) {
            if (uid >= 0) {
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -m owner --uid-owner $uid -j RETURN")
            }
        }

        // Mandatory bypass: loopback BEFORE port-53 DNS marking so local 127.0.0.1/127.0.0.53 stubs stay local.
        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d 127.0.0.0/8 -j RETURN")

        // Mandatory bypass: VPN server endpoint itself.
        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d $safeServerIp/32 -j RETURN")

        // CRITICAL: explicitly mark tunnel DNS AND general UDP/TCP port-53 queries BEFORE AID_ROOT (0)
        // and RFC1918 localCidrs bypass!
        // Because `mangle OUTPUT` runs BEFORE `nat OUTPUT` (FPTN_DNS_NAT DNAT -> $safeDnsIp:53),
        // marking port 53 here guarantees:
        // 1. Android's system DNS resolver (UID 0 -> 192.168.1.1:53 / 8.8.8.8:53) enters $safeTunName
        //    instead of getting DNAT'd to $safeDnsIp without fwmark 0x46000000 and blackholed on Wi-Fi!
        // 2. A secondary VPN app's `protect()`ed DNS lookups (resolving its own server hostname) route
        //    cleanly through $safeTunName, while traffic already bound to `-o tun+` already RETURNed above.
        if (safeDnsIp != null && safeDnsIp != safeServerIp) {
            commands.add(
                "iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -d $safeDnsIp/32 -j MARK --set-xmark $FWMARK_MASK",
            )
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -d $safeDnsIp/32 -j RETURN")
            commands.add(
                "iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -d $safeDnsIp/32 -j MARK --set-xmark $FWMARK_MASK",
            )
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -d $safeDnsIp/32 -j RETURN")
            if (dnsRedirectEnabled) {
                if (allowSecondaryVpnChaining) {
                    // Never hijack secondary VPN FakeDNS / CGNAT resolvers (Clash, sing-box, Tailscale, Hiddify)
                    commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -d 198.18.0.0/15 -j RETURN")
                    commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -d 198.18.0.0/15 -j RETURN")
                    commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -d 100.64.0.0/10 -j RETURN")
                    commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -d 100.64.0.0/10 -j RETURN")
                }
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -j MARK --set-xmark $FWMARK_MASK",
                )
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p udp --dport 53 -j RETURN")
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -j MARK --set-xmark $FWMARK_MASK",
                )
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 53 -j RETURN")
                if (blockDotTcp853) {
                    if (allowSecondaryVpnChaining) {
                        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 853 -d 198.18.0.0/15 -j RETURN")
                        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 853 -d 100.64.0.0/10 -j RETURN")
                    }
                    // Capture Android netd (UID 0) opportunistic DoT TCP:853 into $safeTunName so
                    // TunPacketLoop sends an immediate TCP RST and netd falls back cleanly to
                    // in-tunnel IPv4 UDP:53 (zero DoT DNS leaks & full AdAway / Split-DNS visibility).
                    commands.add(
                        "iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 853 -j MARK --set-xmark $FWMARK_MASK",
                    )
                    commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -p tcp --dport 853 -j RETURN")
                }
            }
        }

        // Bypass non-DNS UID 0 traffic (kernel helpers, Magisk/KernelSU daemons, su shells)
        if (hasRootBypass) {
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -m owner --uid-owner $AID_ROOT -j RETURN")
        }

        // Also mark any non-port-53 traffic addressed directly to internal tunnel DNS (e.g., ICMP probes)
        if (safeDnsIp != null && safeDnsIp != safeServerIp) {
            commands.add(
                "iptables -w -t mangle -A $CHAIN_OUTPUT -d $safeDnsIp/32 -j MARK --set-xmark $FWMARK_MASK",
            )
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d $safeDnsIp/32 -j RETURN")
        }

        // Mandatory bypass: loopback, RFC1918 LAN, link-local, multicast, broadcast.
        val localCidrs = listOf(
            "127.0.0.0/8",
            "10.0.0.0/8",
            "172.16.0.0/12",
            "192.168.0.0/16",
            "169.254.0.0/16",
            "224.0.0.0/4",
            "255.255.255.255/32",
        )
        for (cidr in localCidrs) {
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d $cidr -j RETURN")
            commands.add("iptables -w -t mangle -A $CHAIN_PREROUTING -d $cidr -j RETURN")
        }
        if (allowSecondaryVpnChaining) {
            // Bypass secondary VPN FakeIP (Clash/sing-box/Hiddify) and CGNAT (Tailscale/WireGuard) ranges
            for (chainingCidr in listOf("198.18.0.0/15", "100.64.0.0/10")) {
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d $chainingCidr -j RETURN")
                commands.add("iptables -w -t mangle -A $CHAIN_PREROUTING -d $chainingCidr -j RETURN")
            }
        }

        // Mandatory rule: Telegram DC subnets ALWAYS get tunnel fwmark before RF bypass (unless excluded/include-only).
        if (!isIncludeOnlyMode) {
            for (tgCidr in SmartRfRouter.telegramDcCidrs) {
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -d ${tgCidr.toCidrString()} -j MARK --set-xmark $FWMARK_MASK",
                )
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -d ${tgCidr.toCidrString()} -j RETURN",
                )
            }
        }

        // Regional + mandatory RU bypass CIDRs:
        // - Full list (up to 8,192 CIDRs, zero truncation!) for O(1) kernel `ipset` when available;
        // - Cleanly compacted fallback list (up to 480 CIDRs) for older kernels without `ipset`/`xt_set`.
        val protectedSubnets = SmartRfRouter.telegramDcCidrs + SmartRfRouter.officialReservedIpv4Cidrs
        val fullBypassCidrs = if (smartRfEnabled && bypassCidrs.isNotEmpty()) {
            com.example.domain.routing.CidrAggregator.compactForKernelRoutes(
                cidrs = bypassCidrs,
                excludedProtected = protectedSubnets,
                maxRoutes = 8192,
                priorityCidrs = SmartRfRouter.russianBypassCidrs,
            )
        } else {
            emptyList()
        }
        val fallbackBypassCidrs = if (fullBypassCidrs.size > 720) {
            com.example.domain.routing.CidrAggregator.compactForKernelRoutes(
                cidrs = fullBypassCidrs,
                excludedProtected = protectedSubnets,
                maxRoutes = 720,
                priorityCidrs = SmartRfRouter.russianBypassCidrs,
            )
        } else {
            fullBypassCidrs
        }
        val effectiveBypassIndex = com.example.domain.routing.CidrIndex.fromCidrs(fallbackBypassCidrs)

        // Explicit user Force-VPN IPv4s (never overriding VPN server IP or protected RU/regional GeoIP when smartRfEnabled)
        for (rawVpnIp in extraVpnIpv4s) {
            val safeVpnIp = sanitizeIpv4OrNull(rawVpnIp) ?: continue
            if (safeVpnIp == safeServerIp || safeVpnIp == safeDnsIp) continue
            val ipLong = CidrBlock.parseIpv4(safeVpnIp) ?: continue
            val isProtectedGeo = smartRfEnabled &&
                !SmartRfRouter.isTelegramIpv4Long(ipLong) &&
                effectiveBypassIndex.contains(ipLong)
            if (!isProtectedGeo) {
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -d $safeVpnIp/32 -j MARK --set-xmark $FWMARK_MASK",
                )
                commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -d $safeVpnIp/32 -j RETURN")
            }
        }

        // Smart RF & Regional bypass:
        // 1. Try O(1) kernel `ipset` first (covers 100% of all RU GeoIP subnets with 1 single iptables rule in ~10ms).
        // 2. Fallback on kernels without `xt_set` (e.g. stock Pixel kernels): apply ALL compacted rules in ONE single
        //    atomic `iptables-restore --noflush` syscall (~15ms instead of 10 seconds of 480 sequential `iptables` forks!).
        if (fullBypassCidrs.isNotEmpty()) {
            val ipsetChunks = fullBypassCidrs.chunked(96).map { chunk ->
                val entries = chunk.joinToString(" ") { "'add $IPSET_DIRECT_NET ${it.toCidrString()}'" }
                "printf '%s\\n' $entries | ipset restore -! 2>/dev/null || true"
            }
            val restoreChunks = fallbackBypassCidrs.chunked(128).map { chunk ->
                val args = chunk.joinToString(" ") { "'-A $CHAIN_OUTPUT -d ${it.toCidrString()} -j RETURN'" }
                "printf '%s\\n' '*mangle' $args 'COMMIT' | iptables-restore -w --noflush 2>/dev/null || true"
            }
            val geoBypassScript =
                "if command -v ipset >/dev/null 2>&1 && " +
                    "ipset create $IPSET_DIRECT_NET hash:net maxelem 16384 -exist 2>/dev/null && " +
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -m set --match-set $IPSET_DIRECT_NET dst -j RETURN 2>/dev/null; then " +
                    "ipset flush $IPSET_DIRECT_NET 2>/dev/null || true; " +
                    ipsetChunks.joinToString("; ") +
                    "; else " +
                    "ipset destroy $IPSET_DIRECT_NET 2>/dev/null || true; " +
                    restoreChunks.joinToString("; ") +
                    "; fi"
            commands.add(geoBypassScript)
        }

        // Explicit Direct-Bypass IPv4s (pre-resolved core RU services + user customDirectDomains, excluding Telegram DCs)
        // Placed in dedicated CHAIN_DYNAMIC_DIRECT so live Split-DNS additions NEVER corrupt top-of-chain ordering!
        val fullBypassIndex = com.example.domain.routing.CidrIndex.fromCidrs(fullBypassCidrs)
        for (rawDirectIp in extraDirectIpv4s) {
            val safeDirectIp = sanitizeIpv4OrNull(rawDirectIp) ?: continue
            if (safeDirectIp == safeServerIp || safeDirectIp == safeDnsIp) continue
            val ipLong = CidrBlock.parseIpv4(safeDirectIp) ?: continue
            if (!SmartRfRouter.isTelegramIpv4Long(ipLong) &&
                !fullBypassIndex.contains(ipLong)
            ) {
                commands.add("iptables -w -t mangle -A $CHAIN_DYNAMIC_DIRECT -d $safeDirectIp/32 -j RETURN")
            }
        }
        commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -j $CHAIN_DYNAMIC_DIRECT")

        // Non-destructively set ONLY upper byte 0x46000000/0xFF000000 so AOSP netId & protectedFromVpn stay intact!
        if (isIncludeOnlyMode) {
            // SplitTunnelMode.INCLUDE_SELECTED: ONLY mark traffic from explicitly selected app UIDs!
            for (uid in effectiveIncludedUids) {
                commands.add(
                    "iptables -w -t mangle -A $CHAIN_OUTPUT -m owner --uid-owner $uid -j MARK --set-xmark $FWMARK_MASK",
                )
            }
        } else {
            commands.add("iptables -w -t mangle -A $CHAIN_OUTPUT -j MARK --set-xmark $FWMARK_MASK")
        }

        // Clamp TCP SYN MSS to $safeTunName PMTU so large images/media/Play Store payloads & nested VPNs never blackhole!
        commands.add(
            "iptables -w -t mangle -A $CHAIN_POSTROUTING_MSS -o $safeTunName -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu",
        )

        // Attach our isolated chains to OUTPUT / PREROUTING / POSTROUTING.
        // FPTN_SELF_OUT ALWAYS precedes FPTN_OUTPUT so appUid marks are applied even after dynamic `-I FPTN_OUTPUT 1` rules.
        commands.add("iptables -w -t mangle -A OUTPUT -j $CHAIN_SELF_OUTPUT")
        commands.add("iptables -w -t mangle -A OUTPUT -j $CHAIN_OUTPUT")
        commands.add("iptables -w -t mangle -A PREROUTING -j $CHAIN_PREROUTING")
        commands.add("iptables -w -t mangle -A POSTROUTING -j $CHAIN_POSTROUTING_MSS")

        if (globalTtlEnabled) {
            val safeTtl = globalTtlValue.coerceIn(32, 255)
            commands.add("iptables -w -t mangle -N $CHAIN_TTL_MANGLE 2>/dev/null || true")
            commands.add("iptables -w -t mangle -A $CHAIN_TTL_MANGLE ! -o lo -j TTL --ttl-set $safeTtl 2>/dev/null || true")
            commands.add("iptables -w -t mangle -A POSTROUTING -j $CHAIN_TTL_MANGLE 2>/dev/null || true")
            commands.add("ip6tables -w -t mangle -N $CHAIN_TTL_MANGLE 2>/dev/null || true")
            commands.add("ip6tables -w -t mangle -A $CHAIN_TTL_MANGLE ! -o lo -j HL --hl-set $safeTtl 2>/dev/null || true")
            commands.add("ip6tables -w -t mangle -A POSTROUTING -j $CHAIN_TTL_MANGLE 2>/dev/null || true")
        }

        // 2. Dedicated isolated NAT chains:
        //    - FPTN_POSTROUTING: SNAT packets leaving $safeTunName to 10.10.0.1 so FPTN server accepts & routes replies back!
        //    - FPTN_DNS_NAT: redirect non-excluded UDP/53 + TCP/53 queries (including system resolver UID 0)
        //      to tunnel DNS so Live Split-DNS works in Root mode and DNS leaks are eliminated (configurable via dnsRedirectEnabled).
        commands.add("iptables -w -t nat -N $CHAIN_POSTROUTING")
        commands.add("iptables -w -t nat -A $CHAIN_POSTROUTING -o $safeTunName -j SNAT --to-source $safeClientIp")
        if (allowSecondaryVpnChaining) {
            // Rewrites stale secondary-VPN source IP on FPTN's own rerouted upstream packets
            // back to the active physical wlan0/rmnet0 address!
            commands.add(
                "iptables -w -t nat -A $CHAIN_POSTROUTING -m mark --mark $FPTN_SELF_BYPASS_MARK ! -o lo -j MASQUERADE",
            )
        }
        commands.add("iptables -w -t nat -A POSTROUTING -j $CHAIN_POSTROUTING")

        if (dnsRedirectEnabled && safeDnsIp != null) {
            commands.add("iptables -w -t nat -N $CHAIN_DNS_NAT")
            commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -m owner --uid-owner $appUid -j RETURN")
            commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -d 127.0.0.0/8 -j RETURN")
            commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -d $safeServerIp/32 -j RETURN")
            if (allowSecondaryVpnChaining) {
                // Skip secondary VPN FakeIP / CGNAT DNS endpoints so chained VPN DNS stays intact
                commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -d 198.18.0.0/15 -j RETURN")
                commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -d 100.64.0.0/10 -j RETURN")
                for (iface in SECONDARY_VPN_INTERFACES) {
                    commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -o $iface -j RETURN")
                }
                for (iface in sanitizedExtraSecondaryIfaces) {
                    commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -o $iface -j RETURN")
                }
            }
            for (uid in nonRootBypassUids) {
                if (uid >= 0) {
                    commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -m owner --uid-owner $uid -j RETURN")
                }
            }
            commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -p udp --dport 53 -j DNAT --to-destination $safeDnsIp:53")
            commands.add("iptables -w -t nat -A $CHAIN_DNS_NAT -p tcp --dport 53 -j DNAT --to-destination $safeDnsIp:53")
            commands.add("iptables -w -t nat -A OUTPUT -j $CHAIN_DNS_NAT")
        }

        // Isolated IPv6 leak guard when IPv6 tunneling is disabled in Root mode:
        // Blocks both IPv6 DNS/DoT and global unicast IPv6 (2000::/3) leaks while exempting
        // loopback, our own UID, and split-tunnel bypassed UIDs.
        if (!allowIpv6) {
            commands.add("ip6tables -w -t filter -N $CHAIN_DNS_GUARD 2>/dev/null || true")
            commands.add("ip6tables -w -t filter -F $CHAIN_DNS_GUARD 2>/dev/null || true")
            commands.add("ip6tables -w -t filter -A $CHAIN_DNS_GUARD -o lo -j RETURN 2>/dev/null || true")
            commands.add("ip6tables -w -t filter -A $CHAIN_DNS_GUARD -d ::1/128 -j RETURN 2>/dev/null || true")
            commands.add("ip6tables -w -t filter -A $CHAIN_DNS_GUARD -m owner --uid-owner $appUid -j RETURN 2>/dev/null || true")
            for (uid in nonRootBypassUids) {
                if (uid >= 0) {
                    commands.add("ip6tables -w -t filter -A $CHAIN_DNS_GUARD -m owner --uid-owner $uid -j RETURN 2>/dev/null || true")
                }
            }
            if (dnsRedirectEnabled) {
                commands.add(
                    "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p udp --dport 53 -j REJECT --reject-with icmp6-adm-prohibited 2>/dev/null || " +
                        "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p udp --dport 53 -j DROP 2>/dev/null || true",
                )
                commands.add(
                    "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p tcp --dport 53 -j REJECT --reject-with tcp-reset 2>/dev/null || " +
                        "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p tcp --dport 53 -j DROP 2>/dev/null || true",
                )
                if (blockDotTcp853) {
                    commands.add(
                        "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p tcp --dport 853 -j REJECT --reject-with tcp-reset 2>/dev/null || " +
                            "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -p tcp --dport 853 -j DROP 2>/dev/null || true",
                    )
                }
            }
            // Reject global unicast IPv6 traffic so apps fail over immediately to tunneled IPv4 (no IPv6 leak)
            commands.add(
                "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -d 2000::/3 -j REJECT --reject-with icmp6-adm-prohibited 2>/dev/null || " +
                    "ip6tables -w -t filter -A $CHAIN_DNS_GUARD -d 2000::/3 -j DROP 2>/dev/null || true",
            )
            commands.add("ip6tables -w -t filter -A OUTPUT -j $CHAIN_DNS_GUARD 2>/dev/null || true")
        }

        // Auto-discover ANY already-present kernel TUN / TAP / WireGuard / PPP / L3-VPN interface
        // regardless of its name (covers unknown/no-name VPNs and root-only tunnels).
        if (allowSecondaryVpnChaining) {
            commands.addAll(
                buildKernelSecondaryVpnDiscoveryCommands(
                    ownTunName = safeTunName,
                    hasDnsNat = dnsRedirectEnabled && safeDnsIp != null,
                ),
            )
        }

        // 3. Install isolated policy routing table directing marked packets to $safeTunName at pref 14500,
        //    plus physical-uplink bypass table 197 at pref 11400 (uidrange) & pref 11500 (fwmark) for FPTN's own UID sockets!
        if (allowSecondaryVpnChaining) {
            commands.addAll(
                buildPhysicalBypassTableSyncCommands(
                    ownTunName = safeTunName,
                    appUid = appUid,
                    preferredPhysicalInterface = preferredPhysicalInterface,
                ),
            )
        }
        commands.add("ip route replace default dev $safeTunName src $safeClientIp table $ROUTING_TABLE_ID")
        commands.add(
            "ip -4 rule show | grep -q \"^$RULE_PREF:.*table $ROUTING_TABLE_ID\\|^$RULE_PREF:.*lookup $ROUTING_TABLE_ID\" || " +
                "ip rule add fwmark $FWMARK_MASK table $ROUTING_TABLE_ID pref $RULE_PREF",
        )
        commands.add("ip route flush cache 2>/dev/null || true")

        return commands
    }

    /**
     * Strictly validates an IPv4 literal (4 decimal octets 0..255, zero shell metacharacters).
     */
    fun sanitizeIpv4OrNull(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 15) return null
        val parts = trimmed.split('.')
        if (parts.size != 4) return null
        val normalized = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
            val v = part.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            normalized[i] = v
        }
        return "${normalized[0]}.${normalized[1]}.${normalized[2]}.${normalized[3]}"
    }

    /**
     * Generates a single safe command to dynamically bypass a newly DNS-resolved `.ru` / custom-direct
     * IPv4 address during an active Root session:
     * - Adds into O(1) kernel `ipset fptn_direct_net` if present, AND
     * - Adds into dedicated `CHAIN_DYNAMIC_DIRECT` (preserving top-of-chain ordering for `appUid`,
     *   secondary VPN `-o` bypasses, DNS rules, and Telegram DC rules!).
     * Returns null for invalid, Telegram, loopback/RFC1918, server, or DNS IPs.
     */
    fun buildDynamicDirectBypassCommand(
        ipv4: String,
        vpnServerIpv4: String? = null,
        dnsServerIpv4: String? = null,
    ): String? {
        val safeIp = sanitizeIpv4OrNull(ipv4) ?: return null
        if (safeIp == vpnServerIpv4 || safeIp == dnsServerIpv4) return null
        val ipLong = CidrBlock.parseIpv4(safeIp) ?: return null
        if (SmartRfRouter.telegramDcCidrs.any { it.contains(ipLong) }) return null
        if (SmartRfRouter.localBypassCidrs.any { it.contains(ipLong) }) return null
        return "ipset -exist add $IPSET_DIRECT_NET $safeIp/32 2>/dev/null || " +
            "(iptables -w -t mangle -C $CHAIN_DYNAMIC_DIRECT -d $safeIp/32 -j RETURN 2>/dev/null || " +
            "iptables -w -t mangle -A $CHAIN_DYNAMIC_DIRECT -d $safeIp/32 -j RETURN)"
    }

    /**
     * Generates idempotent iptables commands to bypass ANY runtime-discovered secondary VPN
     * interface (regardless of its name, e.g. `noname0`, `xray_vpn`, `hiddify0`, `tun0`) in both
     * `mangle FPTN_OUTPUT` and `nat FPTN_DNS_NAT`. Safe at index 1 because `FPTN_SELF_OUT` runs first!
     */
    fun buildDynamicSecondaryVpnBypassCommands(
        interfaceName: String,
        ownTunName: String = DEFAULT_TUN_NAME,
        hasDnsNat: Boolean = true,
    ): List<String> {
        val safeIface = sanitizeSecondaryInterfaceName(interfaceName, ownTunName) ?: return emptyList()
        val cmds = mutableListOf(
            "iptables -w -t mangle -C $CHAIN_OUTPUT -o $safeIface -j RETURN 2>/dev/null || " +
                "iptables -w -t mangle -I $CHAIN_OUTPUT 1 -o $safeIface -j RETURN",
        )
        if (hasDnsNat) {
            cmds.add(
                "iptables -w -t nat -C $CHAIN_DNS_NAT -o $safeIface -j RETURN 2>/dev/null || " +
                    "iptables -w -t nat -I $CHAIN_DNS_NAT 1 -o $safeIface -j RETURN",
            )
        }
        return cmds
    }

    /**
     * Generates a self-contained POSIX shell snippet that scans `/sys/class/net` in the Linux kernel
     * and automatically bypasses EVERY virtual TUN/TAP/WireGuard/AmneziaWG/PPP/L3-VPN interface
     * regardless of its interface name (zero hardcoded app/name dependency!).
     */
    fun buildKernelSecondaryVpnDiscoveryCommands(
        ownTunName: String = DEFAULT_TUN_NAME,
        hasDnsNat: Boolean = true,
    ): List<String> {
        val safeOwn = sanitizeTunName(ownTunName)
        val dnsNatClause = if (hasDnsNat) {
            "; iptables -w -t nat -C $CHAIN_DNS_NAT -o \"\$_if\" -j RETURN 2>/dev/null || iptables -w -t nat -I $CHAIN_DNS_NAT 1 -o \"\$_if\" -j RETURN 2>/dev/null || true"
        } else {
            ""
        }
        val script =
            "for _d in /sys/class/net/*; do " +
                "_if=\"\${_d##*/}\"; " +
                "case \"\$_if\" in \"\"|lo|$safeOwn|dummy*|ifb*|ip6tnl*|ip_vti*|ip6_vti*|sit*|gre*|gretap*|erspan*|v4-*|clat*|rmnet*|ccmni*|seth*|pdp*|wwan*|rndis*|usb*|ncm*|eth*|p2p*|ap[0-9]*|swlan*|softap*|bt-*|wla*) continue ;; esac; " +
                "_t=\$(cat \"\$_d/type\" 2>/dev/null || echo 0); " +
                "if [ -e \"\$_d/tun_flags\" ] || [ \"\$_t\" = \"65534\" ] || [ \"\$_t\" = \"512\" ] || grep -Eq \"DEVTYPE=(wireguard|ppp|tun)\" \"\$_d/uevent\" 2>/dev/null; then " +
                "iptables -w -t mangle -C $CHAIN_OUTPUT -o \"\$_if\" -j RETURN 2>/dev/null || iptables -w -t mangle -I $CHAIN_OUTPUT 1 -o \"\$_if\" -j RETURN 2>/dev/null || true" +
                dnsNatClause +
                "; fi; " +
                "done"
        return listOf(script)
    }

    /**
     * Discovers the active physical non-VPN IPv4 default route (preferring Wi-Fi / Ethernet over Cellular)
     * and installs BOTH its direct `scope link` subnet routes AND `default via <gw> dev <dev> onlink`
     * into dedicated `table 197` with `ip rule pref 11500` for [FPTN_SELF_BYPASS_MARK].
     *
     * CRITICAL:
     * 1. Using `onlink` + copying connected `scope link` routes fixes `RTNETLINK: Network is unreachable`
     *    that previously left `table 197` EMPTY on Wi-Fi and caused an instant deadlock when a secondary
     *    VPN (`tun0`) became the default network!
     * 2. Inspects `/sys/class/net/$_dev/tun_flags` & `type` in addition to name prefixes so no-name
     *    secondary VPN interfaces can NEVER be mistaken for a physical uplink.
     */
    fun sanitizePhysicalInterfaceName(
        raw: String?,
        ownTunName: String = DEFAULT_TUN_NAME,
    ): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty() || !SAFE_DYNAMIC_IFACE_REGEX.matches(candidate)) return null
        val safeOwn = sanitizeTunName(ownTunName)
        if (candidate.equals(safeOwn, ignoreCase = true) || candidate.equals("lo", ignoreCase = true)) return null
        return candidate
    }

    fun buildPhysicalBypassTableSyncCommands(
        ownTunName: String = DEFAULT_TUN_NAME,
        appUid: Int? = null,
        preferredPhysicalInterface: String? = null,
    ): List<String> {
        val safeOwn = sanitizeTunName(ownTunName)
        val safePreferred = sanitizePhysicalInterfaceName(preferredPhysicalInterface, safeOwn).orEmpty()
        val uidRuleEnsure = if (appUid != null && appUid >= 0) {
            "ip -4 rule show | grep -q \"^$SELF_UID_RULE_PREF:\" || " +
                "ip rule add uidrange $appUid-$appUid table $PHYSICAL_BYPASS_TABLE_ID pref $SELF_UID_RULE_PREF 2>/dev/null || true; "
        } else {
            ""
        }
        val markRuleEnsure =
            "ip -4 rule show | grep -q \"^$SELF_BYPASS_RULE_PREF:\" || " +
                "ip rule add fwmark $FPTN_SELF_BYPASS_MARK table $PHYSICAL_BYPASS_TABLE_ID pref $SELF_BYPASS_RULE_PREF 2>/dev/null || true; "
        // Zero-drop BoxForRoot-grade physical uplink sync:
        // 1. Honors Android ConnectivityManager's validated `preferredPhysicalInterface` first so a
        //    captive-portal / dead Wi-Fi NEVER hijacks FPTN's upstream bypass table 197 away from 4G/5G!
        // 2. Updates table 197 atomically via `ip route replace` WITHOUT flushing routes or deleting
        //    live ip rules mid-stream (zero ENETUNREACH packet gap during handovers!).
        val script =
            "_want_dev=\"$safePreferred\"; _pref_dev=\"\"; _pref_via=\"\"; _wifi_dev=\"\"; _wifi_via=\"\"; _cell_dev=\"\"; _cell_via=\"\"; " +
                "ip -4 route show table all 2>/dev/null | { " +
                "while read -r _w1 _rest; do " +
                "[ \"\$_w1\" = \"default\" ] || continue; " +
                "_dev=\"\"; _via=\"\"; _tbl=\"\"; _prev=\"\"; " +
                "for _tok in \$_rest; do " +
                "case \"\$_prev\" in dev) _dev=\"\$_tok\" ;; via) _via=\"\$_tok\" ;; table) _tbl=\"\$_tok\" ;; esac; " +
                "_prev=\"\$_tok\"; " +
                "done; " +
                "case \"\$_tbl\" in $PHYSICAL_BYPASS_TABLE_ID|$ROUTING_TABLE_ID) continue ;; esac; " +
                "case \"\$_dev\" in \"\"|lo|dummy*|$safeOwn|tun*|wg*|awg*|amnezia*|utun*|ppp*|tailscale*|sing*|Meta*|clash*|mihomo*|xray*|v2ray*|zt*|outline*|vpn*) continue ;; esac; " +
                "if [ -e \"/sys/class/net/\$_dev/tun_flags\" ]; then continue; fi; " +
                "_dt=\$(cat \"/sys/class/net/\$_dev/type\" 2>/dev/null || echo 1); " +
                "if [ \"\$_dt\" = \"65534\" ] || [ \"\$_dt\" = \"512\" ]; then continue; fi; " +
                "ip -4 -o addr show dev \"\$_dev\" up 2>/dev/null | grep -q 'inet ' || continue; " +
                "if [ -n \"\$_want_dev\" ] && [ \"\$_dev\" = \"\$_want_dev\" ]; then _pref_dev=\"\$_dev\"; _pref_via=\"\$_via\"; break; fi; " +
                "case \"\$_dev\" in wla*|eth*) if [ -z \"\$_wifi_dev\" ]; then _wifi_dev=\"\$_dev\"; _wifi_via=\"\$_via\"; fi ;; *) if [ -z \"\$_cell_dev\" ]; then _cell_dev=\"\$_dev\"; _cell_via=\"\$_via\"; fi ;; esac; " +
                "done; " +
                "if [ -n \"\$_pref_dev\" ]; then _p_dev=\"\$_pref_dev\"; _p_via=\"\$_pref_via\"; " +
                "elif [ -n \"\$_wifi_dev\" ]; then _p_dev=\"\$_wifi_dev\"; _p_via=\"\$_wifi_via\"; " +
                "else _p_dev=\"\$_cell_dev\"; _p_via=\"\$_cell_via\"; fi; " +
                "if [ -n \"\$_p_dev\" ]; then " +
                "ip -4 route show dev \"\$_p_dev\" scope link table all 2>/dev/null | while read -r _dst _lrest; do " +
                "[ -n \"\$_dst\" ] || continue; " +
                "ip route replace \"\$_dst\" dev \"\$_p_dev\" scope link table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true; " +
                "done; " +
                "if [ -n \"\$_p_via\" ]; then " +
                "ip route replace default via \"\$_p_via\" dev \"\$_p_dev\" onlink table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || " +
                "ip route replace default via \"\$_p_via\" dev \"\$_p_dev\" table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true; " +
                "else " +
                "ip route replace default dev \"\$_p_dev\" table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true; " +
                "fi; " +
                uidRuleEnsure +
                markRuleEnsure +
                "else " +
                "ip rule del pref $SELF_UID_RULE_PREF 2>/dev/null || true; " +
                "ip rule del fwmark $FPTN_SELF_BYPASS_MARK table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true; " +
                "ip route flush table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true; " +
                "fi; " +
                "}"
        return listOf(script)
    }

    /**
     * Atomic zero-downtime route/MTU refresh executed after Wi-Fi <-> Cellular or cell-tower handovers.
     * NEVER deletes active policy routing rules (pref 14500 / 11400 / 11500) mid-stream so live
     * TCP/QUIC sockets and the FPTN WebSocket experience zero packet blackholing during handover!
     */
    fun buildNetworkRefreshCommands(
        tunInterfaceName: String = DEFAULT_TUN_NAME,
        clientTunIpv4: String = DEFAULT_CLIENT_IPV4,
        mtu: Int = 1360,
        allowSecondaryVpnChaining: Boolean = true,
        appUid: Int? = null,
        preferredPhysicalInterface: String? = null,
    ): List<String> {
        val safeTunName = sanitizeTunName(tunInterfaceName)
        val safeClientIp = sanitizeIpv4OrNull(clientTunIpv4) ?: DEFAULT_CLIENT_IPV4
        val cmds = mutableListOf(
            "ip link set dev $safeTunName mtu ${mtu.coerceIn(1280, 1500)} up 2>/dev/null || true",
            "ip route replace default dev $safeTunName src $safeClientIp table $ROUTING_TABLE_ID 2>/dev/null || true",
            "ip rule del fwmark $FWMARK_MASK table $ROUTING_TABLE_ID pref $LEGACY_RULE_PREF 2>/dev/null || true",
            "ip rule del fwmark $LEGACY_FWMARK_HEX table $ROUTING_TABLE_ID 2>/dev/null || true",
            "ip -4 rule show | grep -q \"^$RULE_PREF:.*table $ROUTING_TABLE_ID\\|^$RULE_PREF:.*lookup $ROUTING_TABLE_ID\" || " +
                "ip rule add fwmark $FWMARK_MASK table $ROUTING_TABLE_ID pref $RULE_PREF",
        )
        if (allowSecondaryVpnChaining) {
            cmds.addAll(
                buildPhysicalBypassTableSyncCommands(
                    ownTunName = safeTunName,
                    appUid = appUid,
                    preferredPhysicalInterface = preferredPhysicalInterface,
                ),
            )
        }
        cmds.add("ip route flush cache 2>/dev/null || true")
        return cmds
    }

    /**
     * Cleans up routing rules (both current masked fwmark, self-bypass pref 11400/11500, legacy pref 12600,
     * and legacy 0x4650), ipset, and iptables chains without deleting the TUN interface.
     */
    fun buildRulesOnlyCleanupCommands(): List<String> = listOf(
        "while ip rule del pref $SELF_UID_RULE_PREF 2>/dev/null; do :; done",
        "while ip rule del fwmark $FPTN_SELF_BYPASS_MARK table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null; do :; done",
        "ip route flush table $PHYSICAL_BYPASS_TABLE_ID 2>/dev/null || true",
        "while ip rule del fwmark $FWMARK_MASK table $ROUTING_TABLE_ID pref $LEGACY_RULE_PREF 2>/dev/null; do :; done",
        "while ip rule del fwmark $FWMARK_MASK table $ROUTING_TABLE_ID 2>/dev/null; do :; done",
        "while ip rule del fwmark $LEGACY_FWMARK_HEX table $ROUTING_TABLE_ID 2>/dev/null; do :; done",
        "ip route flush table $ROUTING_TABLE_ID 2>/dev/null || true",
        "iptables -w -t mangle -D OUTPUT -j $CHAIN_SELF_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -D OUTPUT -j $CHAIN_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -D PREROUTING -j $CHAIN_PREROUTING 2>/dev/null || true",
        "iptables -w -t mangle -D POSTROUTING -j $CHAIN_POSTROUTING_MSS 2>/dev/null || true",
        "iptables -w -t mangle -D POSTROUTING -j $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "ip6tables -w -t mangle -D POSTROUTING -j $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "ip6tables -w -t mangle -F $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "ip6tables -w -t mangle -X $CHAIN_TTL_MANGLE 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_SELF_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_SELF_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_OUTPUT 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_DYNAMIC_DIRECT 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_DYNAMIC_DIRECT 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_PREROUTING 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_PREROUTING 2>/dev/null || true",
        "iptables -w -t mangle -F $CHAIN_POSTROUTING_MSS 2>/dev/null || true",
        "iptables -w -t mangle -X $CHAIN_POSTROUTING_MSS 2>/dev/null || true",
        "iptables -w -t nat -D POSTROUTING -j $CHAIN_POSTROUTING 2>/dev/null || true",
        "iptables -w -t nat -F $CHAIN_POSTROUTING 2>/dev/null || true",
        "iptables -w -t nat -X $CHAIN_POSTROUTING 2>/dev/null || true",
        "iptables -w -t nat -D OUTPUT -j $CHAIN_DNS_NAT 2>/dev/null || true",
        "iptables -w -t nat -F $CHAIN_DNS_NAT 2>/dev/null || true",
        "iptables -w -t nat -X $CHAIN_DNS_NAT 2>/dev/null || true",
        "ip6tables -w -t filter -D OUTPUT -j $CHAIN_DNS_GUARD 2>/dev/null || true",
        "ip6tables -w -t filter -F $CHAIN_DNS_GUARD 2>/dev/null || true",
        "ip6tables -w -t filter -X $CHAIN_DNS_GUARD 2>/dev/null || true",
        "ipset destroy $IPSET_DIRECT_NET 2>/dev/null || true",
        "ip route flush cache 2>/dev/null || true",
    )

    fun buildTunCleanupCommands(tunInterfaceName: String = DEFAULT_TUN_NAME): List<String> = listOf(
        "ip link set dev $tunInterfaceName down 2>/dev/null || true",
        "ip link del dev $tunInterfaceName 2>/dev/null || true",
        "ip tuntap del dev $tunInterfaceName mode tun 2>/dev/null || true",
    )

    /**
     * Full synchronous rollback script executed on disconnect, onDestroy, onTaskRemoved, and app startup.
     */
    fun buildCleanupCommands(tunInterfaceName: String = DEFAULT_TUN_NAME): List<String> =
        buildRulesOnlyCleanupCommands() + buildTunCleanupCommands(tunInterfaceName)

    /**
     * Verifies that generated commands never violate root-safety invariants.
     * Note: `ip6tables` is permitted ONLY when targeting our isolated [CHAIN_TTL_MANGLE] chain.
     */
    fun validateSafety(commands: List<String>): List<String> {
        val violations = mutableListOf<String>()
        for (cmd in commands) {
            val lower = cmd.lowercase()
            for (forbidden in FORBIDDEN_PATTERNS) {
                if (lower.contains(forbidden)) {
                    violations.add("Forbidden pattern '$forbidden' found in command: $cmd")
                }
            }
            if (lower.contains("ip6tables") &&
                !cmd.contains(CHAIN_TTL_MANGLE) &&
                !cmd.contains(CHAIN_DNS_GUARD)
            ) {
                violations.add("Forbidden non-isolated ip6tables command: $cmd")
            }
        }
        return violations
    }
}
