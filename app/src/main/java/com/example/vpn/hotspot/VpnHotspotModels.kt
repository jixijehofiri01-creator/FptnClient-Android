package com.example.vpn.hotspot

import androidx.compose.runtime.Immutable

/**
 * Downstream tethering interface categories matching Mygod/VPNHotspot.
 */
enum class HotspotInterfaceKind(
    val titleRu: String,
    val titleEn: String,
) {
    WIFI_AP("Точка доступа Wi-Fi", "Wi-Fi Hotspot"),
    WIFI_P2P_REPEATER("Wi-Fi Повторитель (P2P)", "Wi-Fi Repeater (P2P)"),
    USB_TETHER("USB-модем", "USB Tethering"),
    BLUETOOTH_PAN("Bluetooth-модем", "Bluetooth Tethering"),
    ETHERNET_TETHER("Ethernet-раздача", "Ethernet Tethering"),
    OTHER("Сетевой интерфейс", "Network Interface");

    fun title(isEn: Boolean): String = if (isEn) titleEn else titleRu
}

/**
 * A detected downstream tethering interface eligible for VPN Hotspot forwarding.
 */
@Immutable
data class HotspotDownstreamInterface(
    val name: String,
    val ipv4Address: String? = null,
    val prefixLength: Int = 24,
    val subnetCidr: String? = null,
    val kind: HotspotInterfaceKind = HotspotInterfaceKind.OTHER,
    val isUp: Boolean = true,
    val isSharedViaVpn: Boolean = false,
)

/**
 * Neighbor state parsed from `ip neigh show` (exact Mygod/VPNHotspot IpNeighbour model).
 */
enum class NeighbourReachability {
    REACHABLE,
    STALE,
    DELAY,
    PROBE,
    PERMANENT,
    FAILED,
    INCOMPLETE,
    UNKNOWN,
}

@Immutable
data class HotspotNeighbour(
    val ip: String,
    val mac: String,
    val interfaceName: String,
    val state: NeighbourReachability,
) {
    val isActive: Boolean
        get() = state == NeighbourReachability.REACHABLE ||
            state == NeighbourReachability.DELAY ||
            state == NeighbourReachability.PROBE ||
            state == NeighbourReachability.PERMANENT
}

/**
 * Wi-Fi Direct Group Owner Repeater state (Mygod/VPNHotspot RepeaterService pattern).
 */
@Immutable
data class HotspotRepeaterState(
    val isStarting: Boolean = false,
    val isActive: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val groupOwnerIp: String = "192.168.49.1",
    val interfaceName: String = "",
    val clientCount: Int = 0,
    val errorMessage: String? = null,
)

/**
 * Immutable UI snapshot exposed by [VpnHotspotManager] for VpnHotspotScreen & Home quick tile.
 */
@Immutable
data class VpnHotspotUiState(
    val isRootAvailable: Boolean = false,
    val isSharingActive: Boolean = false,
    val isBusy: Boolean = false,
    val upstreamInterface: String = "",
    val upstreamTable: String = "",
    val activeSharedInterfaces: Set<String> = emptySet(),
    val detectedInterfaces: List<HotspotDownstreamInterface> = emptyList(),
    val allCandidateInterfaces: List<HotspotDownstreamInterface> = emptyList(),
    val connectedClients: List<HotspotNeighbour> = emptyList(),
    val repeaterState: HotspotRepeaterState = HotspotRepeaterState(),
    val bypassCarrierTtl: Boolean = true,
    val ttlValue: Int = 64,
    val killSwitchEnabled: Boolean = false,
    val lastStatusMessage: String = "",
    val lastErrorMessage: String? = null,
) {
    val activeClientCount: Int
        get() = maxOf(connectedClients.count { it.isActive }, repeaterState.clientCount)
}
