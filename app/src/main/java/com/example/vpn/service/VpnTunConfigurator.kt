package com.example.vpn.service

import android.content.pm.PackageManager
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.example.domain.model.DnsMode
import com.example.domain.model.FptnServer
import com.example.domain.model.NetworkPresetTrigger
import com.example.domain.model.SplitTunnelMode
import com.example.domain.model.VpnSettings
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.CidrBlock
import com.example.domain.routing.SmartRfRouter
import com.example.vpn.tunnel.FptnProtocolClient
import java.net.InetAddress

/**
 * Configures the Android [VpnService.Builder] TUN interface (IPv4/IPv6 routes, DNS servers,
 * per-app split tunneling) and resolves excluded/system bypass UIDs for Root Stealth mode.
 */
internal object VpnTunConfigurator {

    private const val OFFICIAL_TUN_IPV6 = "fd00::1"

    private val GOOGLE_SERVICE_PACKAGES = listOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
    )

    private val SYSTEM_CONNECTIVITY_PACKAGES = listOf(
        "com.google.android.networkstack",
        "com.android.networkstack",
        "com.google.android.captiveportallogin",
        "com.android.captiveportallogin",
        "com.google.android.networkstack.tethering",
    )

    fun establishTunInterface(
        builder: VpnService.Builder,
        ownPackageName: String,
        server: FptnServer,
        settings: VpnSettings,
        effectiveMtu: Int,
        @Suppress("UNUSED_PARAMETER") currentTransport: NetworkPresetTrigger?,
        clientTunIp: String,
        dnsServer: String,
        fallbackServerDnsIpv4: String? = null,
        dnsServerIpv6: String?,
        resolvedServerIpv4: String?,
        protectedPackages: Set<String>,
        extraDirectIpv4s: Set<String> = emptySet(),
        extraVpnIpv4s: Set<String> = emptySet(),
        allowOverrideRu: Boolean = false,
        precomputedRegionBypassCidrs: List<CidrBlock>? = null,
    ): ParcelFileDescriptor? {
        builder
            .setSession("FPTN • ${server.cleanName}")
            .setMtu(effectiveMtu.coerceIn(1280, 1500))
            .setBlocking(true)
            .addAddress(clientTunIp, 32)
            .addDnsServer(dnsServer)

        // Official FptnConnection parity: setMetered(false) so Google Play Services,
        // Play Store, Telegram, and media streams are never throttled on mobile VPN.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val configuredDnsIpv4s = linkedSetOf(dnsServer)
        when (settings.dnsMode) {
            DnsMode.ADBLOCK_DNS -> {
                val adguardSecondary = "94.140.15.15"
                if (adguardSecondary != dnsServer) {
                    builder.addDnsServer(adguardSecondary)
                    configuredDnsIpv4s.add(adguardSecondary)
                }
            }
            DnsMode.CUSTOM_IPV4 -> {
                val secondaryDns = FptnProtocolClient.resolveSafeDns(settings.dnsSecondary, clientTunIp)
                if (secondaryDns != dnsServer) {
                    builder.addDnsServer(secondaryDns)
                    configuredDnsIpv4s.add(secondaryDns)
                }
                val serverFallback = fallbackServerDnsIpv4?.takeIf { it.isNotBlank() && it !in configuredDnsIpv4s }
                if (serverFallback != null) {
                    builder.addDnsServer(serverFallback)
                    configuredDnsIpv4s.add(serverFallback)
                }
            }
            DnsMode.AUTO_VPN, DnsMode.SMART_DNS_DOH -> Unit
        }

        val activeRegion = SmartRfRouter.effectiveRegion(
            smartRfEnabled = settings.smartRfRouting,
            bypassRegion = settings.bypassRegion,
            allowOverrideRu = allowOverrideRu,
        )
        val regionBypassCidrs = if (allowOverrideRu && activeRegion == com.example.domain.model.BypassRegion.NONE) {
            emptyList()
        } else {
            precomputedRegionBypassCidrs ?: SmartRfRouter.kernelBypassCidrsForRegion(
                region = activeRegion,
                maxRoutes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 1800 else 240,
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.addRoute("0.0.0.0", 0)
            for (reserved in SmartRfRouter.officialReservedIpv4Cidrs) {
                runCatching {
                    val addr = InetAddress.getByName(reserved.addressString())
                    builder.excludeRoute(IpPrefix(addr, reserved.prefixLength))
                }
            }
            for (cidr in regionBypassCidrs) {
                runCatching {
                    val addr = InetAddress.getByName(cidr.addressString())
                    builder.excludeRoute(IpPrefix(addr, cidr.prefixLength))
                }
            }
            val regionIndex = com.example.domain.routing.CidrIndex.fromCidrs(regionBypassCidrs)
            val reservedIndex = com.example.domain.routing.CidrIndex.fromCidrs(SmartRfRouter.officialReservedIpv4Cidrs)
            var addedExtraDirect = 0
            for (directIp in extraDirectIpv4s) {
                if (addedExtraDirect >= 384) break
                if (directIp == resolvedServerIpv4 || SmartRfRouter.isTelegramIp(directIp)) continue
                val ipLong = CidrBlock.parseIpv4(directIp) ?: continue
                if (regionIndex.contains(ipLong) || reservedIndex.contains(ipLong)) continue
                runCatching {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(directIp), 32))
                    addedExtraDirect++
                }
            }
            if (!resolvedServerIpv4.isNullOrBlank()) {
                runCatching {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(resolvedServerIpv4), 32))
                }
            }
            for (dnsIp in configuredDnsIpv4s) {
                if (dnsIp != resolvedServerIpv4) {
                    runCatching { builder.addRoute(dnsIp, 32) }
                }
            }
            for (tg in SmartRfRouter.telegramDcCidrs) {
                builder.addRoute(tg.addressString(), tg.prefixLength)
            }
            for (vpnIp in extraVpnIpv4s) {
                if (vpnIp != resolvedServerIpv4) {
                    val ipLong = CidrBlock.parseIpv4(vpnIp)
                    val blockedGeo = !allowOverrideRu &&
                        ipLong != null &&
                        !SmartRfRouter.isTelegramIpv4Long(ipLong) &&
                        SmartRfRouter.isProtectedGeoIpv4Long(ipLong, activeRegion)
                    if (!blockedGeo) {
                        runCatching { builder.addRoute(vpnIp, 32) }
                    }
                }
            }
        } else {
            val routes = SmartRfRouter.computeEffectiveVpnRoutes(
                smartRfEnabled = settings.smartRfRouting,
                vpnServerIpv4 = resolvedServerIpv4,
                bypassRegion = settings.bypassRegion,
                extraDirectIpv4s = extraDirectIpv4s,
                extraVpnIpv4s = extraVpnIpv4s,
                allowOverrideRu = allowOverrideRu,
                vpnDnsIpv4s = configuredDnsIpv4s,
            )
            for (route in routes) {
                builder.addRoute(route.addressString(), route.prefixLength)
            }
        }

        // Capture global IPv6 inside TUN to prevent IPv6 leaks while preserving link-local/multicast on all API levels.
        runCatching {
            builder.addAddress(OFFICIAL_TUN_IPV6, 128)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                for ((v6Addr, v6Prefix) in SmartRfRouter.officialReservedIpv6Cidrs) {
                    runCatching {
                        builder.excludeRoute(IpPrefix(InetAddress.getByName(v6Addr), v6Prefix))
                    }
                }
                builder.addRoute("::", 0)
            } else {
                // API < 33 lacks excludeRoute(); routing 2000::/3 prevents global IPv6 leaks
                // without hijacking fe80::/10 link-local or ff00::/8 multicast traffic.
                builder.addRoute("2000::", 3)
            }
            if (settings.allowIpv6 && !dnsServerIpv6.isNullOrBlank()) {
                builder.addDnsServer(dnsServerIpv6)
                runCatching { builder.addRoute(dnsServerIpv6, 128) }
            }
        }

        val mandatoryBypass = protectedPackages + ownPackageName
        when (settings.splitTunnelMode) {
            SplitTunnelMode.ALL_APPS -> {
                for (pkg in mandatoryBypass) {
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            SplitTunnelMode.EXCLUDE_SELECTED -> {
                for (pkg in mandatoryBypass + settings.selectedPackages) {
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            SplitTunnelMode.INCLUDE_SELECTED -> {
                val allowed = settings.selectedPackages.filterNot { it in mandatoryBypass }
                if (allowed.isNotEmpty()) {
                    for (gmsPkg in GOOGLE_SERVICE_PACKAGES) {
                        if (gmsPkg !in mandatoryBypass) {
                            runCatching { builder.addAllowedApplication(gmsPkg) }
                        }
                    }
                    for (pkg in allowed) {
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                } else {
                    for (pkg in mandatoryBypass) {
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }
                }
            }
        }

        return builder.establish()
    }

    fun resolveExcludedUids(
        packageManager: PackageManager,
        settings: VpnSettings,
        protectedPackages: Set<String>,
    ): Set<Int> {
        val pkgs = buildSet {
            addAll(protectedPackages)
            if (settings.splitTunnelMode == SplitTunnelMode.EXCLUDE_SELECTED) {
                addAll(settings.selectedPackages)
            }
        }
        return pkgs.mapNotNull { pkg ->
            runCatching { packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()
        }.toSet()
    }

    /**
     * Resolves included app UIDs when [SplitTunnelMode.INCLUDE_SELECTED] is active in Root Stealth mode
     * (matching Standard VpnService `addAllowedApplication` behavior, including Google Services).
     */
    fun resolveIncludedUids(
        packageManager: PackageManager,
        settings: VpnSettings,
        protectedPackages: Set<String>,
    ): Set<Int> {
        if (settings.splitTunnelMode != SplitTunnelMode.INCLUDE_SELECTED) return emptySet()
        val allowedPkgs = settings.selectedPackages.filterNot { it in protectedPackages }
        if (allowedPkgs.isEmpty()) return emptySet()
        val pkgs = buildSet {
            addAll(allowedPkgs)
            GOOGLE_SERVICE_PACKAGES.filterNotTo(this) { it in protectedPackages }
        }
        return pkgs.mapNotNull { pkg ->
            runCatching { packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()
        }.toSet()
    }

    /**
     * Resolves Android NetworkStack / CaptivePortalLogin UIDs (including AOSP AID_NETWORK_STACK=1073)
     * so connectivity probes always succeed without false "!" badges in Root Stealth mode.
     */
    fun resolveSystemConnectivityBypassUids(packageManager: PackageManager): Set<Int> {
        val uids = LinkedHashSet<Int>(SafeRootRulePlanner.DEFAULT_SYSTEM_BYPASS_UIDS)
        for (pkg in SYSTEM_CONNECTIVITY_PACKAGES) {
            runCatching { packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()?.let { uid ->
                if (uid > 0) uids.add(uid)
            }
        }
        return uids
    }
}
