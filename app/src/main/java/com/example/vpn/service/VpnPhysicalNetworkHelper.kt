package com.example.vpn.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import com.example.domain.model.NetworkPresetTrigger
import com.example.domain.routing.CidrBlock
import com.example.domain.vpn.NetworkPresetSwitchGuard
import com.example.domain.vpn.NetworkProbeVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.URL

/**
 * Helper functions for inspecting active non-VPN physical networks (Wi-Fi / Cellular),
 * filtering out captive-portal / unvalidated networks, actively probing candidate uplinks
 * before switching presets, resolving physical DNS / interface names, and telemetry formatting.
 */
internal object VpnPhysicalNetworkHelper {

    fun networkKey(network: Network): String = network.networkHandle.toString()

    fun isCaptivePortalCapabilities(caps: NetworkCapabilities): Boolean =
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

    fun isValidatedPhysicalCapabilities(caps: NetworkCapabilities): Boolean =
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    fun isUsablePhysicalCapabilities(caps: NetworkCapabilities): Boolean =
        NetworkPresetSwitchGuard.isCapabilitiesUsable(
            hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            isCaptivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        )

    fun extractIpv4LinkSignature(linkProperties: LinkProperties): String {
        return linkProperties.linkAddresses
            .mapNotNull { la ->
                val addr = la.address as? Inet4Address ?: return@mapNotNull null
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress) return@mapNotNull null
                addr.hostAddress
            }
            .sorted()
            .joinToString(",")
    }

    fun resolvePhysicalInterfaceName(
        context: Context,
        network: Network?,
    ): String? {
        if (network == null) return null
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            cm.getLinkProperties(network)?.interfaceName?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun hasActivePhysicalNetwork(
        context: Context,
        hasRegisteredCallback: Boolean,
        activePhysicalNetworks: Map<Network, NetworkPresetTrigger>,
        rejectedNetworks: Set<Network> = emptySet(),
    ): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
            if (hasRegisteredCallback && activePhysicalNetworks.isNotEmpty()) {
                val anyTrackedUsable = activePhysicalNetworks.keys.any { net ->
                    if (net in rejectedNetworks) return@any false
                    val caps = cm.getNetworkCapabilities(net) ?: return@any false
                    isUsablePhysicalCapabilities(caps)
                }
                if (anyTrackedUsable) return true
            }
            val active = cm.activeNetwork
            val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
            if (active != null && active !in rejectedNetworks && activeCaps != null &&
                !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                if (isUsablePhysicalCapabilities(activeCaps)) return true
            }
            @Suppress("DEPRECATION")
            cm.allNetworks.any { net ->
                if (net in rejectedNetworks) return@any false
                val caps = cm.getNetworkCapabilities(net) ?: return@any false
                isUsablePhysicalCapabilities(caps) &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }
        }.getOrDefault(true)
    }

    /**
     * Classifies a physical non-VPN network transport without requiring dangerous phone-state
     * permissions. Detects true 2G / heavily throttled cellular links (`downstream <= 128 kbps` AND
     * `upstream <= 64 kbps`) as [NetworkPresetTrigger.WEAK_2G] without falsely flapping during
     * normal LTE/5G RRC idle bandwidth dips.
     */
    fun classifyPhysicalTransport(caps: NetworkCapabilities): NetworkPresetTrigger? {
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkPresetTrigger.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                val downKbps = caps.linkDownstreamBandwidthKbps
                val upKbps = caps.linkUpstreamBandwidthKbps
                val isWeak2g = (downKbps in 1..128) && (upKbps in 1..64)
                if (isWeak2g) NetworkPresetTrigger.WEAK_2G else NetworkPresetTrigger.MOBILE
            }
            else -> null
        }
    }

    fun detectCurrentPhysicalTransport(
        context: Context,
        preferredTrackedTransport: NetworkPresetTrigger?,
        rejectedNetworks: Set<Network> = emptySet(),
    ): NetworkPresetTrigger? {
        preferredTrackedTransport?.let { return it }
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val active = cm.activeNetwork
            val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
            if (active != null && active !in rejectedNetworks && activeCaps != null &&
                isValidatedPhysicalCapabilities(activeCaps)
            ) {
                classifyPhysicalTransport(activeCaps)?.let { return it }
            }

            var validatedMobile: NetworkPresetTrigger? = null
            var unvalidatedWifi: NetworkPresetTrigger? = null
            var unvalidatedMobile: NetworkPresetTrigger? = null

            @Suppress("DEPRECATION")
            for (net in cm.allNetworks) {
                if (net in rejectedNetworks) continue
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!isUsablePhysicalCapabilities(caps)) continue
                val classified = classifyPhysicalTransport(caps) ?: continue
                val validated = isValidatedPhysicalCapabilities(caps)
                if (validated) {
                    if (classified == NetworkPresetTrigger.WIFI) {
                        return NetworkPresetTrigger.WIFI
                    }
                    if (validatedMobile == null) {
                        validatedMobile = classified
                    }
                } else {
                    if (classified == NetworkPresetTrigger.WIFI && unvalidatedWifi == null) {
                        unvalidatedWifi = classified
                    } else if (unvalidatedMobile == null) {
                        unvalidatedMobile = classified
                    }
                }
            }
            validatedMobile ?: unvalidatedWifi ?: unvalidatedMobile
        }.getOrNull()
    }

    fun resolvePhysicalNetwork(
        context: Context,
        activePhysicalNetworks: Map<Network, NetworkPresetTrigger>,
        rejectedNetworks: Set<Network> = emptySet(),
    ): Network? {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            fun isUsable(net: Network): Boolean {
                if (net in rejectedNetworks) return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                return isUsablePhysicalCapabilities(caps)
            }
            fun isValidated(net: Network): Boolean {
                if (net in rejectedNetworks) return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                return isValidatedPhysicalCapabilities(caps)
            }

            // Tier 1: Validated tracked Wi-Fi / Ethernet
            activePhysicalNetworks.entries.firstOrNull { (net, trigger) ->
                trigger == NetworkPresetTrigger.WIFI && isValidated(net)
            }?.key?.let { return it }

            // Tier 2: Validated tracked Mobile / 2G (ALWAYS beats an unvalidated / captive-portal Wi-Fi!)
            activePhysicalNetworks.entries.firstOrNull { (net, trigger) ->
                (trigger == NetworkPresetTrigger.MOBILE || trigger == NetworkPresetTrigger.WEAK_2G) &&
                    isValidated(net)
            }?.key?.let { return it }

            // Tier 3: System validated active physical network
            val active = cm.activeNetwork
            if (active != null && isValidated(active)) {
                return active
            }

            // Tier 4: Any validated physical network on the system (Wi-Fi before Mobile)
            @Suppress("DEPRECATION")
            val allNetworks = cm.allNetworks
            val allValidated = allNetworks.filter { isValidated(it) }
            allValidated.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    )
            }?.let { return it }
            allValidated.firstOrNull()?.let { return it }

            // Tier 5: Fallback to unvalidated non-captive-portal physical networks ONLY when no validated one exists
            activePhysicalNetworks.entries.firstOrNull { (net, trigger) ->
                trigger == NetworkPresetTrigger.WIFI && isUsable(net)
            }?.key?.let { return it }
            activePhysicalNetworks.entries.firstOrNull { (net, trigger) ->
                (trigger == NetworkPresetTrigger.MOBILE || trigger == NetworkPresetTrigger.WEAK_2G) &&
                    isUsable(net)
            }?.key?.let { return it }
            if (active != null && isUsable(active)) {
                return active
            }
            val allUsable = allNetworks.filter { isUsable(it) }
            allUsable.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    )
            } ?: allUsable.firstOrNull()
        }.getOrNull()
    }

    /**
     * Actively probes a candidate physical [network] strictly bound to that network's socket factory
     * (NEVER disrupting an active VPN tunnel) to confirm that:
     * 1. It is NOT flagged by Android as `NET_CAPABILITY_CAPTIVE_PORTAL`.
     * 2. If Android has not marked it `NET_CAPABILITY_VALIDATED`, an HTTP 204 captive-portal check
     *    does NOT return a login-portal redirect (3xx) or HTML splash page (200).
     * 3. A real TCP connection to the active FPTN server (`serverHost:serverPort`) succeeds on this network.
     */
    suspend fun probeCandidateNetworkConnectivity(
        context: Context,
        network: Network,
        serverHost: String?,
        serverPort: Int,
        timeoutMs: Int = 2_500,
    ): NetworkProbeVerdict = withContext(Dispatchers.IO) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return@withContext NetworkProbeVerdict.USABLE
        val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
            ?: return@withContext NetworkProbeVerdict.UNREACHABLE

        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return@withContext NetworkProbeVerdict.UNREACHABLE
        }
        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
            return@withContext NetworkProbeVerdict.CAPTIVE_PORTAL
        }
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return@withContext NetworkProbeVerdict.UNREACHABLE
        }

        val androidValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        // When Android hasn't validated this network yet (e.g. freshly joined public Wi-Fi),
        // actively detect captive-portal HTTP redirects (302/307/200 login splash) before switching!
        if (!androidValidated) {
            val portalCheck = runCatching {
                val url = URL("http://connectivitycheck.gstatic.com/generate_204")
                val conn = (network.openConnection(url) as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    useCaches = false
                    connectTimeout = minOf(timeoutMs, 2_000)
                    readTimeout = minOf(timeoutMs, 2_000)
                    requestMethod = "GET"
                }
                try {
                    val code = conn.responseCode
                    when {
                        code == 204 -> 204
                        code in 300..399 -> 302 // Explicit captive portal redirect!
                        code == 200 -> 200      // Splash/login HTML returned instead of 204!
                        else -> code
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()

            if (portalCheck == 302 || portalCheck == 200) {
                return@withContext NetworkProbeVerdict.CAPTIVE_PORTAL
            }
        }

        // Re-check capabilities in case Android's NetworkMonitor just flagged CAPTIVE_PORTAL
        val refreshedCaps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
        if (refreshedCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true) {
            return@withContext NetworkProbeVerdict.CAPTIVE_PORTAL
        }

        // Verify real TCP reachability directly to the user's active FPTN server on this candidate network
        val host = serverHost?.trim().orEmpty()
        val port = serverPort.takeIf { it in 1..65535 } ?: 443
        if (host.isNotEmpty()) {
            val tcpReachable = runCatching {
                val addrs = network.getAllByName(host)
                val targetAddr = addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull()
                    ?: return@runCatching false
                network.socketFactory.createSocket().use { sock ->
                    sock.soTimeout = timeoutMs
                    sock.connect(InetSocketAddress(targetAddr, port), timeoutMs)
                    true
                }
            }.getOrDefault(false)

            if (!tcpReachable) {
                return@withContext if (refreshedCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true) {
                    NetworkProbeVerdict.CAPTIVE_PORTAL
                } else {
                    NetworkProbeVerdict.UNREACHABLE
                }
            }
        } else if (!androidValidated && refreshedCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true) {
            // No server host to test and Android still hasn't validated -> test generic 443 reachability
            val genericReachable = runCatching {
                network.socketFactory.createSocket().use { sock ->
                    sock.soTimeout = timeoutMs
                    sock.connect(InetSocketAddress("1.1.1.1", 443), timeoutMs)
                    true
                }
            }.getOrDefault(false)
            if (!genericReachable) return@withContext NetworkProbeVerdict.UNREACHABLE
        }

        NetworkProbeVerdict.USABLE
    }

    /**
     * Collects the Linux interface names of ALL currently active Android `TRANSPORT_VPN` networks
     * (including stacked links), regardless of what interface name the VPN app chose.
     */
    fun collectActiveVpnInterfaceNames(context: Context): Set<String> {
        val result = linkedSetOf<String>()
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return result
            @Suppress("DEPRECATION")
            for (net in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val lp = cm.getLinkProperties(net) ?: continue
                lp.interfaceName?.trim()?.takeIf { it.isNotEmpty() }?.let { result.add(it) }
            }
        }
        return result
    }

    fun resolvePhysicalDnsIpv4s(
        context: Context,
        physicalNetwork: Network?,
    ): List<String> {
        val result = linkedSetOf<String>()
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val lp = physicalNetwork?.let { cm?.getLinkProperties(it) }
            lp?.dnsServers?.forEach { addr ->
                if (addr is Inet4Address) {
                    val host = addr.hostAddress
                    if (!host.isNullOrBlank() && !addr.isLoopbackAddress) {
                        result.add(host)
                    }
                }
            }
        }
        // Reliable domestic & global fallback DNS resolvers for direct Split-DNS queries
        result.add("77.88.8.8")
        result.add("1.1.1.1")
        return result.toList()
    }

    fun selectProbeTargetIpv4(
        seq: Int,
        activeServerDnsIpv4: String,
        officialTunIpv4: String,
    ): String {
        val serverDns = activeServerDnsIpv4.trim()
        val hasValidServerDns = serverDns.isNotEmpty() &&
            serverDns != officialTunIpv4 &&
            CidrBlock.parseIpv4(serverDns) != null
        return when {
            seq % 2 == 0 && hasValidServerDns -> serverDns
            seq % 3 == 0 -> "8.8.8.8"
            else -> "1.1.1.1"
        }
    }

    fun formatRate(bytesPerSec: Long): String = when {
        bytesPerSec >= 1_048_576L -> "%.1f МБ/с".format(bytesPerSec / 1_048_576f)
        bytesPerSec >= 1_024L -> "%.1f КБ/с".format(bytesPerSec / 1_024f)
        else -> "$bytesPerSec Б/с"
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_073_741_824L -> "%.2f ГБ".format(bytes / 1_073_741_824f)
        bytes >= 1_048_576L -> "%.1f МБ".format(bytes / 1_048_576f)
        bytes >= 1_024L -> "%.0f КБ".format(bytes / 1_024f)
        else -> "$bytes Б"
    }
}
