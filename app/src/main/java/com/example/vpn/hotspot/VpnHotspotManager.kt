package com.example.vpn.hotspot

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import com.example.core.logging.AppLogStore
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.root.SafeRootRulePlanner
import com.example.vpn.root.RootShellManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Runtime controller for `Mygod/VPNHotspot` sharing + Wi-Fi Direct Repeater:
 * - Root Mode: discovers active downstream tethering interfaces (Wi-Fi AP, USB, BT, P2P) and active
 *   VPN upstream (`fptn0` / `tun0`), applies `vpnhotspot_fwd`, `vpnhotspot_masquerade`, optional
 *   `vpnhotspot_ttl` (TTL=64 carrier tethering bypass), and `ip rule ... pref 17900`, and monitors
 *   connected clients via `ip neigh show`.
 * - Non-Root / Universal Mode: operates an authentic Wi-Fi Direct Group Owner Repeater
 *   (`WifiP2pManager.createGroup`) with live SSID / passphrase display and client counter.
 */
object VpnHotspotManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opLock = ReentrantLock()

    private val _state = MutableStateFlow(VpnHotspotUiState())
    val state: StateFlow<VpnHotspotUiState> = _state.asStateFlow()

    @Volatile
    private var monitorJob: Job? = null

    @Volatile
    private var p2pManager: WifiP2pManager? = null

    @Volatile
    private var p2pChannel: WifiP2pManager.Channel? = null

    @Volatile
    private var p2pReceiver: BroadcastReceiver? = null

    @Volatile
    private var p2pAppContext: Context? = null

    @Volatile
    private var lastManualInterfaces: Set<String> = emptySet()

    /**
     * Refreshes detected downstream tethering interfaces, all UP candidate interfaces,
     * active upstream VPN interface, and live connected clients without spawning redundant `su` popups.
     */
    suspend fun refreshStatus(
        manualInterfaces: Set<String> = lastManualInterfaces,
    ): VpnHotspotUiState = withContext(Dispatchers.IO) {
        lastManualInterfaces = manualInterfaces
        val rootAlive = RootShellManager.isCachedRootSessionAlive() || RootShellManager.isRootAvailable.value
        val activeShared = _state.value.activeSharedInterfaces

        val snapshot = if (rootAlive && RootShellManager.getActiveRootShellOrNull() != null) {
            probeViaRootShell(activeShared, manualInterfaces)
        } else {
            probeWithoutRoot(activeShared, manualInterfaces)
        }

        val updated = _state.value.copy(
            isRootAvailable = rootAlive,
            detectedInterfaces = snapshot.detected,
            allCandidateInterfaces = snapshot.allCandidates,
            connectedClients = snapshot.clients,
            upstreamInterface = snapshot.upstreamIface,
            upstreamTable = snapshot.upstreamTable,
        )
        _state.value = updated
        updated
    }

    private data class ProbeSnapshot(
        val detected: List<HotspotDownstreamInterface>,
        val allCandidates: List<HotspotDownstreamInterface>,
        val clients: List<HotspotNeighbour>,
        val upstreamIface: String,
        val upstreamTable: String,
    )

    private fun probeViaRootShell(
        activeShared: Set<String>,
        manualInterfaces: Set<String> = lastManualInterfaces,
    ): ProbeSnapshot {
        val addrOut = runCatching { RootShellManager.execOnActiveRootShell("ip -4 -o addr show up")?.out?.joinToString("\n").orEmpty() }.getOrDefault("")
        val linkOut = runCatching { RootShellManager.execOnActiveRootShell("ip -o link show up")?.out?.joinToString("\n").orEmpty() }.getOrDefault("")
        val ruleOut = runCatching { RootShellManager.execOnActiveRootShell("ip rule show")?.out?.joinToString("\n").orEmpty() }.getOrDefault("")

        val upstreamIface = detectActiveUpstreamInterface(addrOut)
        val tetheringRuleIfaces = VpnHotspotRoutingPlanner.parseTetheringRuleInterfaces(ruleOut)
        val detected = VpnHotspotRoutingPlanner.parseIpAddrInterfaces(
            output = addrOut,
            activeSharedNames = activeShared,
            tetheringRuleIfaces = tetheringRuleIfaces,
            manualInterfaces = manualInterfaces,
            excludeUpstreamName = upstreamIface,
        )
        val allCandidates = VpnHotspotRoutingPlanner.parseAllCandidateInterfaces(
            ipAddrOutput = addrOut,
            ipLinkOutput = linkOut,
            activeSharedNames = activeShared,
            manualInterfaces = manualInterfaces,
            excludeUpstreamName = upstreamIface,
        )

        val neighOut = runCatching { RootShellManager.execOnActiveRootShell("ip neigh show")?.out?.joinToString("\n").orEmpty() }.getOrDefault("")
        val downstreamNames = (detected.map { it.name } + activeShared).toSet()
        val clients = VpnHotspotRoutingPlanner.parseIpNeighbours(neighOut, downstreamNames)

        val upstreamTable = if (upstreamIface.isNotEmpty()) {
            val routeAllOut = runCatching { RootShellManager.execOnActiveRootShell("ip route show table all")?.out?.joinToString("\n").orEmpty() }.getOrDefault("")
            VpnHotspotRoutingPlanner.parseUpstreamTable(
                ipRouteAllOutput = routeAllOut,
                ipRuleOutput = ruleOut,
                upstreamInterface = upstreamIface,
                activeRootTunName = RootShellManager.currentActiveTunName(),
                ipLinkOutput = linkOut,
            ).orEmpty()
        } else {
            ""
        }
        return ProbeSnapshot(detected, allCandidates, clients, upstreamIface, upstreamTable)
    }

    private fun probeWithoutRoot(
        activeShared: Set<String>,
        manualInterfaces: Set<String> = lastManualInterfaces,
    ): ProbeSnapshot {
        val detected = mutableListOf<HotspotDownstreamInterface>()
        var upstreamIface = ""
        runCatching {
            val netIfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (ni in netIfaces) {
                val name = VpnHotspotRoutingPlanner.sanitizeInterfaceName(ni.name) ?: continue
                if (!ni.isUp) continue
                if (name.startsWith("fptn") || name.startsWith("tun")) {
                    if (upstreamIface.isEmpty() || name.startsWith("fptn")) {
                        upstreamIface = name
                    }
                    continue
                }
                if (VpnHotspotRoutingPlanner.isExcludedNonDownstreamInterface(name)) continue
                val ipv4Addr = ni.interfaceAddresses.firstOrNull { it.address is Inet4Address } ?: continue
                val ip = ipv4Addr.address.hostAddress ?: continue
                val prefix = ipv4Addr.networkPrefixLength.toInt().coerceIn(8, 32)
                if (name == "wlan0" && !ip.startsWith("192.168.43.") && !ip.startsWith("192.168.49.") && name !in activeShared) {
                    continue
                }
                val subnet = runCatching {
                    com.example.domain.routing.CidrBlock.parse("$ip/$prefix").toCidrString()
                }.getOrNull()
                detected.add(
                    HotspotDownstreamInterface(
                        name = name,
                        ipv4Address = ip,
                        prefixLength = prefix,
                        subnetCidr = subnet,
                        kind = if (name == "wlan0") HotspotInterfaceKind.WIFI_AP else VpnHotspotRoutingPlanner.classifyInterfaceKind(name),
                        isUp = true,
                        isSharedViaVpn = name in activeShared,
                    ),
                )
            }
        }
        val repeaterIface = _state.value.repeaterState.interfaceName
        if (repeaterIface.isNotBlank() && detected.none { it.name == repeaterIface }) {
            detected.add(
                HotspotDownstreamInterface(
                    name = repeaterIface,
                    ipv4Address = _state.value.repeaterState.groupOwnerIp,
                    prefixLength = 24,
                    subnetCidr = "192.168.49.0/24",
                    kind = HotspotInterfaceKind.WIFI_P2P_REPEATER,
                    isUp = true,
                    isSharedViaVpn = repeaterIface in activeShared,
                ),
            )
        }
        for (manual in manualInterfaces) {
            val safe = VpnHotspotRoutingPlanner.sanitizeInterfaceName(manual) ?: continue
            if (detected.none { it.name == safe }) {
                detected.add(
                    HotspotDownstreamInterface(
                        name = safe,
                        kind = VpnHotspotRoutingPlanner.classifyInterfaceKind(safe),
                        isUp = true,
                        isSharedViaVpn = safe in activeShared,
                    ),
                )
            }
        }
        val sortedDetected = detected.sortedBy { it.kind.ordinal }
        val activeRootTun = RootShellManager.currentActiveTunName()
        return ProbeSnapshot(
            detected = sortedDetected,
            allCandidates = sortedDetected,
            clients = emptyList(),
            upstreamIface = upstreamIface,
            upstreamTable = if (upstreamIface.startsWith("fptn") || upstreamIface == activeRootTun) {
                SafeRootRulePlanner.ROUTING_TABLE_ID.toString()
            } else {
                upstreamIface
            },
        )
    }

    private fun detectActiveUpstreamInterface(ipAddrOutput: String): String {
        val activeStealthTun = RootShellManager.currentActiveTunName()
        if (RootShellManager.areRulesActive.value && File("/sys/class/net/$activeStealthTun").exists()) {
            return activeStealthTun
        }
        val tunRegex = Regex("""^\d+:\s+(fptn[a-z0-9_]*|tun[0-9]+)\s+inet\s+""", RegexOption.MULTILINE)
        val matches = tunRegex.findAll(ipAddrOutput).map { it.groupValues[1] }.toList()
        matches.firstOrNull { it.startsWith("fptn") }?.let { return it }
        matches.firstOrNull { it.startsWith("tun") }?.let { return it }
        if (File("/sys/class/net/tun0").exists()) return "tun0"
        return ""
    }

    /**
     * Enables Mygod/VPNHotspot forwarding + NAT masquerade + optional TTL=64 carrier bypass
     * for [targetInterfaces] (or all currently detected tethering interfaces if empty).
     */
    suspend fun startVpnSharing(
        targetInterfaceNames: Set<String> = emptySet(),
        bypassCarrierTtl: Boolean = true,
        ttlValue: Int = VpnHotspotRoutingPlanner.DEFAULT_BYPASS_TTL,
        killSwitchEnabled: Boolean = false,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        _state.update { it.copy(isBusy = true, lastErrorMessage = null) }
        try {
            if (!RootShellManager.isCachedRootSessionAlive() && !RootShellManager.verifyRootNow()) {
                val msg = "Для прозрачной раздачи VPN через точку доступа и обхода TTL 64 требуются права Root (Magisk / KernelSU). Без Root доступен режим «Wi-Fi Повторитель (P2P)»."
                _state.update {
                    it.copy(
                        isBusy = false,
                        isRootAvailable = false,
                        lastErrorMessage = msg,
                    )
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val snapshot = probeViaRootShell(_state.value.activeSharedInterfaces, lastManualInterfaces)
            val upstream = snapshot.upstreamIface
            if (upstream.isBlank()) {
                val msg = "Сначала подключите VPN (активный интерфейс tun0 или ${RootShellManager.currentActiveTunName()} не найден)."
                _state.update {
                    it.copy(
                        isBusy = false,
                        isRootAvailable = true,
                        detectedInterfaces = snapshot.detected,
                        allCandidateInterfaces = snapshot.allCandidates,
                        lastErrorMessage = msg,
                    )
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val combinedPool = (snapshot.detected + snapshot.allCandidates).distinctBy { it.name }
            val selected = if (targetInterfaceNames.isNotEmpty()) {
                val matched = combinedPool.filter { it.name in targetInterfaceNames }.toMutableList()
                // Allow binding any valid manually specified interface even if not yet reporting IPv4
                for (name in targetInterfaceNames) {
                    val safe = VpnHotspotRoutingPlanner.sanitizeInterfaceName(name) ?: continue
                    if (safe != upstream && matched.none { it.name == safe }) {
                        matched.add(
                            HotspotDownstreamInterface(
                                name = safe,
                                kind = VpnHotspotRoutingPlanner.classifyInterfaceKind(safe),
                                isUp = true,
                                isSharedViaVpn = false,
                            ),
                        )
                    }
                }
                matched
            } else {
                snapshot.detected
            }
            if (selected.isEmpty()) {
                val msg = "Активная точка доступа, USB-модем или интерфейс раздачи не обнаружены. Включите точку доступа или выберите интерфейс вручную ниже."
                _state.update {
                    it.copy(
                        isBusy = false,
                        isRootAvailable = true,
                        upstreamInterface = upstream,
                        upstreamTable = snapshot.upstreamTable,
                        detectedInterfaces = snapshot.detected,
                        allCandidateInterfaces = snapshot.allCandidates,
                        lastErrorMessage = msg,
                    )
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val table = snapshot.upstreamTable.ifBlank { upstream }
            val activeConnected = com.example.vpn.service.VpnStateHolder.connectionState.value as? com.example.domain.model.VpnConnectionState.Connected
            val vpnDns = SafeRootRulePlanner.sanitizeIpv4OrNull(activeConnected?.dnsServer)
                ?: VpnHotspotRoutingPlanner.DEFAULT_HOTSPOT_DNS_IPV4
            val cmds = VpnHotspotRoutingPlanner.buildStartCommands(
                downstreamInterfaces = selected,
                upstreamInterface = upstream,
                upstreamTable = table,
                bypassCarrierTtl = bypassCarrierTtl,
                ttlValue = ttlValue,
                killSwitchEnabled = killSwitchEnabled,
                disableTetherOffload = true,
                redirectDnsToVpn = true,
                vpnDnsIpv4 = vpnDns,
                blockIpv6Leak = true,
            )

            val execResult = opLock.withLock {
                runCatching { RootShellManager.execOnActiveRootShell(*cmds.toTypedArray()) }.getOrNull()
            }
            if (execResult == null || !execResult.isSuccess) {
                val err = execResult?.err?.joinToString(" | ")?.ifBlank { "exit=${execResult.code}" }
                    ?: "Ошибка выполнения root-команд"
                AppLogStore.error("VpnHotspot", "Сбой запуска раздачи VPN: $err")
                stopVpnSharingInternal()
                _state.update { it.copy(isBusy = false, lastErrorMessage = "Сбой раздачи VPN: $err") }
                return@withContext Result.failure(IllegalStateException(err))
            }

            val sharedNames = selected.map { it.name }.toSet()
            val refreshed = probeViaRootShell(sharedNames, lastManualInterfaces)
            val ttlBadge = if (bypassCarrierTtl) " | TTL=${VpnHotspotRoutingPlanner.clampTtl(ttlValue)}" else ""
            val statusMsg = "Раздача VPN активна: ${sharedNames.joinToString(", ")} → $upstream (table $table, DNS $vpnDns)$ttlBadge"
            AppLogStore.info("VpnHotspot", "$statusMsg | offload=off | ipv6Guard=on | killSwitch=$killSwitchEnabled")

            _state.update {
                it.copy(
                    isRootAvailable = true,
                    isSharingActive = true,
                    isBusy = false,
                    upstreamInterface = upstream,
                    upstreamTable = table,
                    activeSharedInterfaces = sharedNames,
                    detectedInterfaces = refreshed.detected,
                    allCandidateInterfaces = refreshed.allCandidates,
                    connectedClients = refreshed.clients,
                    bypassCarrierTtl = bypassCarrierTtl,
                    ttlValue = VpnHotspotRoutingPlanner.clampTtl(ttlValue),
                    killSwitchEnabled = killSwitchEnabled,
                    lastStatusMessage = statusMsg,
                    lastErrorMessage = null,
                )
            }
            startMonitorLoop()
            Result.success(Unit)
        } catch (ex: Exception) {
            _state.update { it.copy(isBusy = false, lastErrorMessage = ex.message ?: ex.javaClass.simpleName) }
            Result.failure(ex)
        }
    }

    /**
     * Toggles a single downstream interface in or out of active VPN sharing (Mygod/VPNHotspot UX).
     */
    suspend fun toggleInterfaceSharing(
        interfaceName: String,
        bypassCarrierTtl: Boolean,
        ttlValue: Int,
        killSwitchEnabled: Boolean,
    ): Result<Unit> {
        val current = _state.value.activeSharedInterfaces
        val next = if (interfaceName in current) current - interfaceName else current + interfaceName
        return if (next.isEmpty()) {
            stopVpnSharing()
            Result.success(Unit)
        } else {
            startVpnSharing(
                targetInterfaceNames = next,
                bypassCarrierTtl = bypassCarrierTtl,
                ttlValue = ttlValue,
                killSwitchEnabled = killSwitchEnabled,
            )
        }
    }

    /**
     * Stops VPN Hotspot Netfilter & policy routing rules cleanly.
     */
    suspend fun stopVpnSharing() = withContext(Dispatchers.IO) {
        _state.update { it.copy(isBusy = true) }
        stopVpnSharingInternal()
        val refreshed = refreshStatus()
        _state.value = refreshed.copy(
            isSharingActive = false,
            isBusy = false,
            activeSharedInterfaces = emptySet(),
            lastStatusMessage = "Раздача VPN остановлена",
            lastErrorMessage = null,
        )
    }

    /**
     * Root-only 1-tap toggle that directly starts or stops Android's system Wi-Fi Hotspot (SoftAP)
     * AND immediately routes it through the active VPN tunnel - without opening system settings.
     * notification shade.
     */
    suspend fun toggleDirectRootHotspotAndVpnSharing(
        bypassCarrierTtl: Boolean = true,
        ttlValue: Int = VpnHotspotRoutingPlanner.DEFAULT_BYPASS_TTL,
        killSwitchEnabled: Boolean = false,
        useSystemConfig: Boolean = true,
        customSsid: String = "",
        customPassword: String = "",
        band: HotspotBand = HotspotBand.AUTO,
        security: HotspotSecurity = HotspotSecurity.WPA2,
        manualInterfaces: Set<String> = lastManualInterfaces,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        lastManualInterfaces = manualInterfaces
        _state.update { it.copy(isBusy = true, lastErrorMessage = null) }
        try {
            if (!RootShellManager.isCachedRootSessionAlive() && !RootShellManager.verifyRootNow(forceFreshProbe = false)) {
                val msg = "Запуск точки доступа с VPN доступен только с правами Root."
                _state.update { it.copy(isBusy = false, isRootAvailable = false, lastErrorMessage = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (_state.value.isSharingActive) {
                stopVpnSharingInternal()
                opLock.withLock {
                    runCatching {
                        RootShellManager.execOnActiveRootShell(
                            "cmd wifi stop-softap 2>/dev/null || true",
                            "cmd connectivity tether wifi off 2>/dev/null || true",
                            "cmd tethering stop-tethering wifi 2>/dev/null || true",
                        )
                    }
                }
                val refreshed = refreshStatus(manualInterfaces)
                _state.value = refreshed.copy(
                    isSharingActive = false,
                    isBusy = false,
                    activeSharedInterfaces = emptySet(),
                    lastStatusMessage = "Точка доступа и раздача VPN остановлены",
                    lastErrorMessage = null,
                )
                return@withContext Result.success(false)
            }

            // Ensure hotspot interface is up: if none detected yet, start SoftAP using user's configured mode
            var snapshot = probeViaRootShell(_state.value.activeSharedInterfaces, manualInterfaces)
            if (snapshot.detected.isEmpty()) {
                val softApCmdResult = VpnHotspotRoutingPlanner.buildSoftApStartCommand(
                    useSystemConfig = useSystemConfig,
                    customSsid = customSsid,
                    customPassword = customPassword,
                    band = band,
                    security = security,
                )
                if (softApCmdResult.isFailure) {
                    val msg = softApCmdResult.exceptionOrNull()?.message ?: "Проверьте имя и пароль точки доступа"
                    _state.update { it.copy(isBusy = false, isRootAvailable = true, lastErrorMessage = msg) }
                    return@withContext Result.failure(IllegalArgumentException(msg))
                }
                val softApCmd = softApCmdResult.getOrThrow()
                opLock.withLock {
                    runCatching { RootShellManager.execOnActiveRootShell(softApCmd) }
                }
                // Wait briefly for ap0/ap_br_*/wlan1/wlan2/swlan0 to come up with an IPv4 subnet
                repeat(9) {
                    delay(350L)
                    snapshot = probeViaRootShell(_state.value.activeSharedInterfaces, manualInterfaces)
                    if (snapshot.detected.isNotEmpty()) return@repeat
                }
            }

            if (snapshot.detected.isEmpty()) {
                val msg = if (useSystemConfig) {
                    "Эта прошивка не дала запустить системную точку доступа из консоли — включите точку доступа в шторке Android или переключитесь на режим «Своё имя и пароль»."
                } else {
                    "Не удалось поднять SoftAP с заданными параметрами — включите точку доступа в системе и выберите её интерфейс в списке."
                }
                _state.update {
                    it.copy(
                        isBusy = false,
                        isRootAvailable = true,
                        allCandidateInterfaces = snapshot.allCandidates,
                        lastErrorMessage = msg,
                    )
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val startRes = startVpnSharing(
                targetInterfaceNames = snapshot.detected.map { it.name }.toSet(),
                bypassCarrierTtl = bypassCarrierTtl,
                ttlValue = ttlValue,
                killSwitchEnabled = killSwitchEnabled,
            )
            if (startRes.isSuccess) {
                Result.success(true)
            } else {
                Result.failure(startRes.exceptionOrNull() ?: IllegalStateException("Сбой запуска раздачи VPN"))
            }
        } catch (ex: Exception) {
            _state.update { it.copy(isBusy = false, lastErrorMessage = ex.message ?: ex.javaClass.simpleName) }
            Result.failure(ex)
        }
    }

    fun stopVpnSharingSynchronously() {
        stopVpnSharingInternal()
        _state.update {
            it.copy(
                isSharingActive = false,
                isBusy = false,
                activeSharedInterfaces = emptySet(),
            )
        }
    }

    private fun stopVpnSharingInternal() {
        monitorJob?.cancel()
        monitorJob = null
        val activeIfaces = _state.value.activeSharedInterfaces
        val cmds = VpnHotspotRoutingPlanner.buildStopCommands(activeIfaces)
        opLock.withLock {
            runCatching {
                RootShellManager.execOnActiveRootShell(*cmds.toTypedArray())
            }
        }
        AppLogStore.info("VpnHotspot", "Правила vpnhotspot_fwd / vpnhotspot_masquerade / TTL очищены")
    }

    private fun startMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive && _state.value.isSharingActive) {
                // Zero wakeups in background: suspend until user actually opens the app.
                if (!com.example.core.lifecycle.AppForegroundTracker.isForeground) {
                    com.example.core.lifecycle.AppForegroundTracker.isForegroundFlow.first { it }
                    if (!_state.value.isSharingActive) break
                }
                val ctx = p2pAppContext
                val screenOn = ctx == null || com.example.core.lifecycle.AppForegroundTracker.isScreenInteractive(ctx)
                if (screenOn && com.example.core.lifecycle.AppForegroundTracker.isForeground) {
                    runCatching { refreshStatus() }
                }
                delay(10_000L)
            }
        }
    }

    /**
     * Starts an authentic Wi-Fi Direct Group Owner Repeater (`WifiP2pManager.createGroup`)
     * modeled on Mygod/VPNHotspot `RepeaterService.kt`. Works even without Root!
     */
    @SuppressLint("MissingPermission")
    fun startWifiDirectRepeater(
        context: Context,
        autoBridgeWithRootVpn: Boolean = true,
        bypassCarrierTtl: Boolean = true,
        ttlValue: Int = VpnHotspotRoutingPlanner.DEFAULT_BYPASS_TTL,
        killSwitchEnabled: Boolean = false,
    ) {
        val appCtx = context.applicationContext
        p2pAppContext = appCtx
        val manager = appCtx.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        if (manager == null) {
            _state.update {
                it.copy(
                    repeaterState = it.repeaterState.copy(
                        isStarting = false,
                        isActive = false,
                        errorMessage = "Wi-Fi Direct (P2P) не поддерживается устройством.",
                    ),
                )
            }
            return
        }

        _state.update {
            it.copy(
                repeaterState = it.repeaterState.copy(
                    isStarting = true,
                    errorMessage = null,
                ),
            )
        }

        p2pManager = manager
        val channel = p2pChannel ?: manager.initialize(appCtx, Looper.getMainLooper()) {
            _state.update {
                it.copy(repeaterState = HotspotRepeaterState(errorMessage = "Канал Wi-Fi Direct был закрыт системой"))
            }
        }
        p2pChannel = channel
        registerP2pReceiver(appCtx, manager, channel, autoBridgeWithRootVpn, bypassCarrierTtl, ttlValue, killSwitchEnabled)

        try {
            manager.createGroup(
                channel,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        AppLogStore.info("VpnHotspot", "Wi-Fi Direct Повторитель запущен - запрос SSID и пароля…")
                        requestP2pGroupDetails(
                            manager = manager,
                            channel = channel,
                            autoBridgeWithRootVpn = autoBridgeWithRootVpn,
                            bypassCarrierTtl = bypassCarrierTtl,
                            ttlValue = ttlValue,
                            killSwitchEnabled = killSwitchEnabled,
                        )
                    }

                    override fun onFailure(reason: Int) {
                        val reasonText = when (reason) {
                            WifiP2pManager.BUSY -> "Wi-Fi занят - включите Wi-Fi и попробуйте снова"
                            WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct не поддерживается"
                            else -> "Код ошибки Wi-Fi Direct: $reason (убедитесь, что Wi-Fi включён)"
                        }
                        AppLogStore.warn("VpnHotspot", "Сбой запуска Wi-Fi Повторителя: $reasonText")
                        _state.update {
                            it.copy(
                                repeaterState = it.repeaterState.copy(
                                    isStarting = false,
                                    isActive = false,
                                    errorMessage = reasonText,
                                ),
                            )
                        }
                    }
                },
            )
        } catch (se: SecurityException) {
            _state.update {
                it.copy(
                    repeaterState = it.repeaterState.copy(
                        isStarting = false,
                        isActive = false,
                        errorMessage = "Требуется разрешение «Устройства поблизости» (Wi-Fi Direct).",
                    ),
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopWifiDirectRepeater() {
        val manager = p2pManager
        val channel = p2pChannel
        val repeaterIface = _state.value.repeaterState.interfaceName
        unregisterP2pReceiver()
        if (manager != null && channel != null) {
            runCatching {
                manager.removeGroup(
                    channel,
                    object : WifiP2pManager.ActionListener {
                        override fun onSuccess() {
                            AppLogStore.info("VpnHotspot", "Wi-Fi Direct Повторитель остановлен")
                        }

                        override fun onFailure(reason: Int) {
                            AppLogStore.warn("VpnHotspot", "removeGroup завершился с кодом $reason")
                        }
                    },
                )
            }
        }
        _state.update { it.copy(repeaterState = HotspotRepeaterState()) }
        if (repeaterIface.isNotBlank() && repeaterIface in _state.value.activeSharedInterfaces) {
            scope.launch {
                val cur = _state.value
                toggleInterfaceSharing(
                    interfaceName = repeaterIface,
                    bypassCarrierTtl = cur.bypassCarrierTtl,
                    ttlValue = cur.ttlValue,
                    killSwitchEnabled = cur.killSwitchEnabled,
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestP2pGroupDetails(
        manager: WifiP2pManager,
        channel: WifiP2pManager.Channel,
        autoBridgeWithRootVpn: Boolean,
        bypassCarrierTtl: Boolean,
        ttlValue: Int,
        killSwitchEnabled: Boolean,
    ) {
        runCatching {
            manager.requestGroupInfo(channel) { group: WifiP2pGroup? ->
                if (group == null) return@requestGroupInfo
                val ssid = group.networkName.orEmpty()
                val pass = group.passphrase.orEmpty()
                val iface = group.`interface`.orEmpty()
                val clients = group.clientList?.size ?: 0
                _state.update {
                    it.copy(
                        repeaterState = HotspotRepeaterState(
                            isStarting = false,
                            isActive = true,
                            ssid = ssid,
                            passphrase = pass,
                            groupOwnerIp = "192.168.49.1",
                            interfaceName = iface,
                            clientCount = clients,
                            errorMessage = null,
                        ),
                    )
                }
                AppLogStore.info("VpnHotspot", "Wi-Fi Повторитель готов: SSID=$ssid | iface=$iface | клиентов=$clients")
                scope.launch {
                    val snap = refreshStatus()
                    if (autoBridgeWithRootVpn && iface.isNotBlank() && snap.isRootAvailable && snap.upstreamInterface.isNotBlank()) {
                        val targets = _state.value.activeSharedInterfaces + iface
                        startVpnSharing(
                            targetInterfaceNames = targets,
                            bypassCarrierTtl = bypassCarrierTtl,
                            ttlValue = ttlValue,
                            killSwitchEnabled = killSwitchEnabled,
                        )
                    }
                }
            }
        }
    }

    private fun registerP2pReceiver(
        appCtx: Context,
        manager: WifiP2pManager,
        channel: WifiP2pManager.Channel,
        autoBridgeWithRootVpn: Boolean,
        bypassCarrierTtl: Boolean,
        ttlValue: Int,
        killSwitchEnabled: Boolean,
    ) {
        unregisterP2pReceiver()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) {
                    requestP2pGroupDetails(
                        manager = manager,
                        channel = channel,
                        autoBridgeWithRootVpn = autoBridgeWithRootVpn,
                        bypassCarrierTtl = bypassCarrierTtl,
                        ttlValue = ttlValue,
                        killSwitchEnabled = killSwitchEnabled,
                    )
                }
            }
        }
        p2pReceiver = receiver
        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
        }
    }

    private fun unregisterP2pReceiver() {
        val ctx = p2pAppContext
        val rec = p2pReceiver
        p2pReceiver = null
        if (ctx != null && rec != null) {
            runCatching { ctx.unregisterReceiver(rec) }
        }
    }
}
