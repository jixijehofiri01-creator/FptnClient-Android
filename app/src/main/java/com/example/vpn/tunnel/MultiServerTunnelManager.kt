package com.example.vpn.tunnel

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.system.OsConstants
import com.example.core.logging.AppLogStore
import com.example.domain.model.FptnServer
import com.example.domain.model.SecondaryTunnelState
import com.example.domain.model.SecondaryTunnelStatus
import com.example.domain.model.ServerRoutingRule
import com.example.domain.model.TokenProfile
import com.example.domain.model.VpnSettings
import com.example.domain.routing.MultiServerDecisionReason
import com.example.domain.routing.MultiServerRoutingEngine
import com.example.vpn.service.VpnStateHolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.fptn.vpn.services.websocket.NativeWebSocketClientImpl
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Login credentials and effective transport parameters returned for a secondary server tunnel.
 */
data class SecondaryLoginInfo(
    val accessToken: String,
    val dnsIpv4: String,
    val usedSni: String,
    val usedStrategy: String,
)

/**
 * High-reliability Layer-3 Multi-Server Split-Tunneling engine supporting BOTH Standard
 * (non-Root VpnService) and Stealth Root (`fptn0`) modes:
 *
 * - Non-blocking per-server bounded TX queues + dedicated sender threads guarantee that secondary
 *   server lag or failure can NEVER block or stall the main VPN `TunPacketLoop`.
 * - Full IPv4 UDP/53 DNS destination NAT rewrite (`mainDnsIp <-> secondaryServerDnsIp`) with
 *   RFC 791/768 checksum recomputation so secondary-routed domains resolve cleanly via each
 *   secondary server's own DNS without timeouts.
 * - Live TLS ClientHello SNI sniffing runs even on flows initially pinned to Main VPN on TCP SYN,
 *   ensuring apps using cached IPs or in-app DoH learn target server routes automatically.
 * - Zero-blocking UID lookup cache (no `/proc/net` reads on the TUN reader thread).
 * - Automatic bounded reconnect with exponential backoff if a secondary channel drops.
 */
class MultiServerTunnelManager(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val isRootMode: Boolean,
    private val mainServerId: Long,
    private val rules: List<ServerRoutingRule>,
    private val globalExcludedDomains: Set<String>,
    private val protectSocketFd: (Int) -> Boolean,
    private val loginForServer: suspend (FptnServer, TokenProfile) -> Result<SecondaryLoginInfo>,
    private val writeInboundToTun: (Array<ByteArray>) -> Long,
    private val onSecondaryTxBytes: (Long) -> Unit = {},
    private val releaseNativeWsAsync: (NativeWebSocketClientImpl) -> Unit,
) {
    private inner class SecondaryChannel(
        val server: FptnServer,
        val ws: NativeWebSocketClientImpl,
        val dnsIpv4Bytes: ByteArray,
        private val onChannelStalled: () -> Unit = {},
    ) {
        val routedPackets = AtomicLong(0L)
        @Volatile var isConnected: Boolean = false
        private val stopped = AtomicBoolean(false)
        private val txQueue = ArrayBlockingQueue<ByteArray>(TX_QUEUE_CAPACITY)
        private val senderThread: Thread = Thread({
            var consecutiveSendFailures = 0
            while (!stopped.get() && !closed.get()) {
                val pkt = try {
                    // Blocking take() -> ZERO idle CPU wakeups in Doze/standby (interrupted cleanly on shutdown!)
                    txQueue.take()
                } catch (_: InterruptedException) {
                    break
                }
                if (!isConnected || stopped.get() || closed.get()) continue
                val ok = runCatching { ws.send(pkt, pkt.size.toLong()) }.getOrDefault(false)
                if (ok) {
                    consecutiveSendFailures = 0
                    routedPackets.incrementAndGet()
                    onSecondaryTxBytes(pkt.size.toLong())
                } else {
                    consecutiveSendFailures++
                    if (consecutiveSendFailures >= MAX_CONSECUTIVE_SEND_FAILURES && !stopped.get() && !closed.get()) {
                        AppLogStore.warn(
                            "MultiServer",
                            "Доп. туннель ${server.cleanName} перестал принимать пакеты ($consecutiveSendFailures подряд) - переподключение",
                        )
                        onChannelStalled()
                        break
                    }
                }
            }
        }, "FptnSecTx-${server.id}").apply {
            isDaemon = true
            start()
        }

        fun enqueuePacket(packet: ByteArray, length: Int): Boolean {
            if (!isConnected || stopped.get() || closed.get() || length <= 0) return false
            val copy = packet.copyOf(length)
            return txQueue.offer(copy)
        }

        fun enqueueOwnedPacket(ownedPacket: ByteArray): Boolean {
            if (!isConnected || stopped.get() || closed.get() || ownedPacket.isEmpty()) return false
            return txQueue.offer(ownedPacket)
        }

        fun shutdown() {
            if (!stopped.compareAndSet(false, true)) return
            isConnected = false
            txQueue.clear()
            senderThread.interrupt()
        }
    }

    private data class IpRouteEntry(
        val targetServerId: Long?, // null = explicitly forced back to Main VPN
        val domain: String,
        val isExplicitExclusion: Boolean,
        val updatedAtMs: Long,
    )

    private class FlowEntry(
        val targetServerId: Long, // MAIN_SERVER_SENTINEL = Main VPN
        @Volatile var lastSeenAtMs: Long,
        @Volatile var sniInspected: Boolean = false,
    )

    private data class PendingDnsQuery(
        val domain: String,
        val targetServerId: Long?,
        val isExplicitExclusion: Boolean,
        val originalDstIpv4: ByteArray?,
        val createdAtMs: Long,
    )

    private val closed = AtomicBoolean(false)
    private val channels = ConcurrentHashMap<Long, SecondaryChannel>()
    private val statusMap = ConcurrentHashMap<Long, SecondaryTunnelStatus>()
    private val reconnectAttempts = ConcurrentHashMap<Long, AtomicInteger>()

    // Dynamic IPv4/IPv6 -> target server learned from live DNS responses & TLS SNI
    private val ipRouteCache = ConcurrentHashMap<String, IpRouteEntry>()
    // Sticky 5-tuple flow table: prevents established TCP/UDP flows from flapping mid-stream
    private val flowTable = ConcurrentHashMap<Long, FlowEntry>()
    // Pending UDP DNS queries keyed by (txId << 16 | clientSrcPort) for accurate IP learning & NAT restore
    private val pendingDnsByKey = ConcurrentHashMap<Int, PendingDnsQuery>()
    // Bounded TCP ClientHello reassembler for fragmented / non-443 TLS SNI inspection
    private val tlsReassembler = TlsClientHelloReassembler()

    // Fast non-blocking UID caches so TUN loop never touches /proc/net synchronously
    private val procNetPortUidCache = ConcurrentHashMap<Long, Int>()
    private val lastProcNetRefreshMs = AtomicLong(0L)
    private val procNetRefreshInFlight = AtomicBoolean(false)
    private val cmFlowUidCache = ConcurrentHashMap<Long, Int>()

    private val relevantUidToPackages: Map<Int, Set<String>>
    private val hasAppRules: Boolean
    private val hasDomainRules: Boolean
    private val enabledRules: List<ServerRoutingRule> = rules.filter { it.enabled && (it.targetServerId > 0L || it.hasCustomDns) }
    private val customDnsRules: List<ServerRoutingRule> = enabledRules.filter { it.hasCustomDns }
    private val compiledRules: MultiServerRoutingEngine.CompiledRules = MultiServerRoutingEngine.compile(
        rules = enabledRules,
        globalExcludedDomains = globalExcludedDomains,
    )
    private val customDohResolvers = ConcurrentHashMap<String, com.example.vpn.dns.TunnelDohResolver>()
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var startupJob: Job? = null

    init {
        val referencedPkgs = enabledRules
            .flatMap { it.appPackages + it.excludedAppPackages }
            .toSet()
        hasAppRules = referencedPkgs.isNotEmpty()
        hasDomainRules = enabledRules.any { it.domains.isNotEmpty() }
        relevantUidToPackages = if (hasAppRules) {
            resolveRelevantUidMap(context.packageManager, referencedPkgs)
        } else {
            emptyMap()
        }
    }

    val isActiveForAnyRule: Boolean
        get() = enabledRules.any {
            (it.targetServerId > 0L && it.targetServerId != mainServerId || it.hasCustomDns) &&
                (it.domains.isNotEmpty() || it.appPackages.isNotEmpty())
        }

    fun startSecondaryTunnelsAsync(
        profiles: List<TokenProfile>,
        settings: VpnSettings,
        sniHost: String,
        censorshipStrategy: String,
        connectionStrategy: String,
        clientTunIpv4: String,
        clientTunIpv6: String,
        clientVersion: String,
        openTimeoutSec: Long,
    ) {
        if (closed.get()) return
        val neededIds = MultiServerRoutingEngine
            .requiredSecondaryServerIds(enabledRules, mainServerId)
            .take(MAX_SECONDARY_TUNNELS)

        if (neededIds.isEmpty()) {
            VpnStateHolder.updateSecondaryTunnels(emptyList())
            return
        }

        val serverById = mutableMapOf<Long, Pair<FptnServer, TokenProfile>>()
        for (profile in profiles) {
            if (!profile.enabled) continue
            for (srv in profile.servers) {
                if (srv.id in neededIds) {
                    serverById[srv.id] = srv to profile
                }
            }
        }

        if (serverById.isEmpty()) {
            VpnStateHolder.updateSecondaryTunnels(emptyList())
            return
        }

        for (srvId in neededIds) {
            val (srv, _) = serverById[srvId] ?: continue
            statusMap[srvId] = SecondaryTunnelStatus(
                serverId = srv.id,
                serverName = srv.cleanName,
                countryCode = srv.countryCode.orEmpty(),
                state = SecondaryTunnelState.CONNECTING,
            )
        }
        publishStatuses()

        if (hasAppRules) {
            scheduleProcNetRefreshAsync()
        }

        startupJob = serviceScope.launch(Dispatchers.IO) {
            if (hasDomainRules) {
                launch { warmDomainRouteCacheAsync() }
            }
            for (srvId in neededIds) {
                if (closed.get()) break
                val pair = serverById[srvId] ?: continue
                val (server, ownerProfile) = pair
                launch {
                    connectSecondaryServer(
                        server = server,
                        ownerProfile = ownerProfile,
                        defaultSniHost = sniHost,
                        defaultCensorshipStrategy = censorshipStrategy,
                        connectionStrategy = connectionStrategy,
                        clientTunIpv4 = clientTunIpv4,
                        clientTunIpv6 = clientTunIpv6,
                        clientVersion = clientVersion,
                        openTimeoutSec = openTimeoutSec.coerceIn(6L, 16L),
                    )
                }
            }
        }
    }

    /**
     * Asynchronously pre-resolves configured domain rules (bounded) so `ipRouteCache` is warm even
     * when browsers/apps already had cached DNS before VPN connected. Never blocks TUN startup.
     */
    private fun warmDomainRouteCacheAsync() {
        val rulesWithDomains = enabledRules.filter {
            it.targetServerId != mainServerId && it.domains.isNotEmpty() && !it.hasCustomDns
        }
        if (rulesWithDomains.isEmpty()) return
        val now = System.currentTimeMillis()
        var resolvedCount = 0
        outer@ for (rule in rulesWithDomains) {
            for (domain in rule.domains) {
                if (closed.get() || resolvedCount >= 24) break@outer
                val host = domain.trim().lowercase().removePrefix("*.").removePrefix(".")
                if (host.isEmpty() || host.contains('*')) continue
                val decision = compiledRules.decide(domain = host)
                val targetId = decision.targetServerId?.takeIf { it != mainServerId } ?: continue
                val addrs = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: continue
                for (addr in addrs) {
                    val ip = addr.hostAddress ?: continue
                    if (!ipRouteCache.containsKey(ip)) {
                        putIpRouteEntry(
                            ip = ip,
                            entry = IpRouteEntry(
                                targetServerId = targetId,
                                domain = host,
                                isExplicitExclusion = false,
                                updatedAtMs = now,
                            ),
                            now = now,
                        )
                    }
                }
                resolvedCount++
            }
        }
    }

    private suspend fun connectSecondaryServer(
        server: FptnServer,
        ownerProfile: TokenProfile,
        defaultSniHost: String,
        defaultCensorshipStrategy: String,
        connectionStrategy: String,
        clientTunIpv4: String,
        clientTunIpv6: String,
        clientVersion: String,
        openTimeoutSec: Long,
    ) {
        if (closed.get()) return
        AppLogStore.info("MultiServer", "Запуск доп. туннеля для правил -> ${server.displayTitle}")

        val loginRes = loginForServer(server, ownerProfile)
        if (closed.get()) return
        val loginInfo = loginRes.getOrNull()
        if (loginInfo == null || loginInfo.accessToken.isBlank()) {
            val err = loginRes.exceptionOrNull()?.message ?: "Не удалось авторизоваться на доп. сервере"
            AppLogStore.warn("MultiServer", "Доп. сервер ${server.cleanName} недоступен ($err) - резерв на основной сервер")
            statusMap[server.id] = SecondaryTunnelStatus(
                serverId = server.id,
                serverName = server.cleanName,
                countryCode = server.countryCode.orEmpty(),
                state = SecondaryTunnelState.DEGRADED_FALLBACK,
                lastError = err,
            )
            publishStatuses()
            return
        }

        val effectiveSni = loginInfo.usedSni.ifBlank { defaultSniHost }
        val effectiveStrategy = loginInfo.usedStrategy.ifBlank { defaultCensorshipStrategy }
        val secondaryDnsBytes = parseIpv4Bytes(loginInfo.dnsIpv4) ?: DEFAULT_FALLBACK_DNS_BYTES

        val strategiesToTry = buildList {
            add(effectiveStrategy)
            if (effectiveStrategy.startsWith("SNI-REALITY", ignoreCase = true)) add("SNI")
            if (!effectiveStrategy.equals("OBFUSCATION", ignoreCase = true)) add("OBFUSCATION")
        }.distinct()

        // Use lightweight rolling/single tunnel for secondary channels so memory & socket count stay low
        val secondaryConnStrategy = when (connectionStrategy) {
            "triple-rolling-tunnel", "dual-rolling-tunnel" -> "rolling-tunnel"
            else -> connectionStrategy
        }

        for (strategy in strategiesToTry) {
            if (closed.get()) return
            val openDeferred = CompletableDeferred<Boolean>()
            val wsOpened = AtomicBoolean(false)
            lateinit var channel: SecondaryChannel

            val nativeWs = try {
                NativeWebSocketClientImpl(
                    server.host,
                    server.port,
                    clientTunIpv4,
                    clientTunIpv6,
                    loginInfo.accessToken,
                    server.md5Fingerprint,
                    effectiveSni,
                    clientVersion,
                    strategy,
                    secondaryConnStrategy,
                    object : NativeWebSocketClientImpl.Callbacks {
                        override fun onSocketOpened(fd: Int) {
                            protectSocketFd(fd)
                        }

                        override fun onOpen() {
                            wsOpened.set(true)
                            channel.isConnected = true
                            openDeferred.complete(true)
                        }

                        override fun onMessageReceived(packets: Array<ByteArray>) {
                            if (closed.get()) return
                            for (pkt in packets) {
                                processInboundSecondaryDnsReply(pkt, pkt.size, serverId = server.id)
                            }
                            writeInboundToTun(packets)
                        }

                        override fun onFailure() {
                            openDeferred.complete(false)
                            if (closed.get()) return
                            if (wsOpened.get()) {
                                channel.shutdown()
                                channels.remove(server.id, channel)
                                // Evict flows pinned to this dropped channel so new connections recover immediately
                                flowTable.entries.removeIf { it.value.targetServerId == server.id }
                                statusMap[server.id] = SecondaryTunnelStatus(
                                    serverId = server.id,
                                    serverName = server.cleanName,
                                    countryCode = server.countryCode.orEmpty(),
                                    state = SecondaryTunnelState.DEGRADED_FALLBACK,
                                    routedPackets = channel.routedPackets.get(),
                                    lastError = "Переподключение доп. туннеля…",
                                )
                                publishStatuses()
                                AppLogStore.warn("MultiServer", "Доп. туннель ${server.cleanName} прервался - запуск переподключения")
                                scheduleSecondaryReconnect(
                                    server = server,
                                    ownerProfile = ownerProfile,
                                    defaultSniHost = effectiveSni,
                                    defaultCensorshipStrategy = strategy,
                                    connectionStrategy = secondaryConnStrategy,
                                    clientTunIpv4 = clientTunIpv4,
                                    clientTunIpv6 = clientTunIpv6,
                                    clientVersion = clientVersion,
                                    openTimeoutSec = openTimeoutSec,
                                )
                            }
                        }
                    },
                )
            } catch (ex: Exception) {
                AppLogStore.warn("MultiServer", "Ошибка создания доп. WebSocket (${server.cleanName}, $strategy): ${ex.message}")
                continue
            }

            channel = SecondaryChannel(
                server = server,
                ws = nativeWs,
                dnsIpv4Bytes = secondaryDnsBytes,
                onChannelStalled = {
                    if (!closed.get()) {
                        channel.shutdown()
                        channels.remove(server.id, channel)
                        releaseNativeWsAsync(nativeWs)
                        flowTable.entries.removeIf { it.value.targetServerId == server.id }
                        statusMap[server.id] = SecondaryTunnelStatus(
                            serverId = server.id,
                            serverName = server.cleanName,
                            countryCode = server.countryCode.orEmpty(),
                            state = SecondaryTunnelState.DEGRADED_FALLBACK,
                            routedPackets = channel.routedPackets.get(),
                            lastError = "Переподключение доп. туннеля…",
                        )
                        publishStatuses()
                        scheduleSecondaryReconnect(
                            server = server,
                            ownerProfile = ownerProfile,
                            defaultSniHost = effectiveSni,
                            defaultCensorshipStrategy = strategy,
                            connectionStrategy = secondaryConnStrategy,
                            clientTunIpv4 = clientTunIpv4,
                            clientTunIpv6 = clientTunIpv6,
                            clientVersion = clientVersion,
                            openTimeoutSec = openTimeoutSec,
                        )
                    }
                },
            )
            nativeWs.start()

            val ok = withTimeoutOrNull(openTimeoutSec * 1000L) { openDeferred.await() } == true
            if (closed.get()) {
                channel.shutdown()
                releaseNativeWsAsync(nativeWs)
                return
            }
            if (ok && wsOpened.get()) {
                reconnectAttempts.remove(server.id)
                val prev = channels.put(server.id, channel)
                if (prev != null) {
                    prev.shutdown()
                    releaseNativeWsAsync(prev.ws)
                }
                // Evict stale Main-pinned flows created while this secondary server was still connecting
                flowTable.entries.removeIf { it.value.targetServerId == MAIN_SERVER_SENTINEL }
                statusMap[server.id] = SecondaryTunnelStatus(
                    serverId = server.id,
                    serverName = server.cleanName,
                    countryCode = server.countryCode.orEmpty(),
                    state = SecondaryTunnelState.CONNECTED,
                )
                publishStatuses()
                AppLogStore.info(
                    "MultiServer",
                    "Доп. туннель активен: ${server.displayTitle} ($strategy, DNS=${loginInfo.dnsIpv4})",
                )
                return
            } else {
                channel.shutdown()
                releaseNativeWsAsync(nativeWs)
            }
        }

        statusMap[server.id] = SecondaryTunnelStatus(
            serverId = server.id,
            serverName = server.cleanName,
            countryCode = server.countryCode.orEmpty(),
            state = SecondaryTunnelState.DEGRADED_FALLBACK,
            lastError = "Не удалось установить WebSocket",
        )
        publishStatuses()
    }

    private fun scheduleSecondaryReconnect(
        server: FptnServer,
        ownerProfile: TokenProfile,
        defaultSniHost: String,
        defaultCensorshipStrategy: String,
        connectionStrategy: String,
        clientTunIpv4: String,
        clientTunIpv6: String,
        clientVersion: String,
        openTimeoutSec: Long,
    ) {
        if (closed.get()) return
        val attempt = reconnectAttempts.computeIfAbsent(server.id) { AtomicInteger(0) }.incrementAndGet()
        if (attempt > MAX_SECONDARY_RECONNECT_ATTEMPTS) return
        val backoffMs = when (attempt) {
            1 -> 2_500L
            2 -> 6_000L
            else -> 12_000L
        }
        serviceScope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (closed.get() || isSecondaryConnected(server.id)) return@launch
            statusMap[server.id] = SecondaryTunnelStatus(
                serverId = server.id,
                serverName = server.cleanName,
                countryCode = server.countryCode.orEmpty(),
                state = SecondaryTunnelState.CONNECTING,
            )
            publishStatuses()
            connectSecondaryServer(
                server = server,
                ownerProfile = ownerProfile,
                defaultSniHost = defaultSniHost,
                defaultCensorshipStrategy = defaultCensorshipStrategy,
                connectionStrategy = connectionStrategy,
                clientTunIpv4 = clientTunIpv4,
                clientTunIpv6 = clientTunIpv6,
                clientVersion = clientVersion,
                openTimeoutSec = openTimeoutSec,
            )
        }
    }

    /**
     * Evaluates an outbound UDP:53 DNS query for [queriedDomain] and records its pending key
     * `(txId, clientSrcPort)` so the DNS answer's IPs are mapped to the exact decided server.
     *
     * Returns the target secondary server ID if this DNS query should be forwarded directly through
     * that secondary server's tunnel (with automatic IPv4 destination NAT to that server's DNS).
     */
    fun onOutboundDnsQuery(packet: ByteArray, length: Int, queriedDomain: String): Long? {
        if (closed.get() || !compiledRules.hasServerRules) return null
        val uidPkgs = if (hasAppRules) lookupAppPackagesNonBlocking(packet, length) else null
        val decision = compiledRules.decide(
            domain = queriedDomain,
            appPackagesForUid = uidPkgs,
        )
        val isExplicitExclusion = decision.reason == MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN ||
            decision.reason == MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN
        val effectiveSecondaryId = decision.targetServerId?.takeIf { it != mainServerId }

        if (effectiveSecondaryId != null || isExplicitExclusion) {
            val dnsKey = extractOutboundDnsKey(packet, length)
            if (dnsKey != null) {
                if (pendingDnsByKey.size > 512) {
                    val cutoff = System.currentTimeMillis() - 12_000L
                    pendingDnsByKey.entries.removeIf { it.value.createdAtMs < cutoff }
                }
                val origDstIp = if (length >= 20 && ((packet[0].toInt() ushr 4) and 0x0F) == 4) {
                    packet.copyOfRange(16, 20)
                } else {
                    null
                }
                pendingDnsByKey[dnsKey] = PendingDnsQuery(
                    domain = queriedDomain,
                    targetServerId = effectiveSecondaryId,
                    isExplicitExclusion = isExplicitExclusion,
                    originalDstIpv4 = origDstIp,
                    createdAtMs = System.currentTimeMillis(),
                )
            }
        }

        return effectiveSecondaryId?.takeIf { isSecondaryConnected(it) }
    }

    /**
     * Checks if an outbound DNS query matches any enabled per-app or per-domain Custom DNS rule
     * (either standalone on Main VPN or layered on top of a secondary server rule).
     */
    fun findCustomDnsRuleForOutboundQuery(
        packet: ByteArray,
        length: Int,
        queriedDomain: String,
    ): ServerRoutingRule? {
        if (closed.get() || !compiledRules.hasCustomDnsRules) return null
        val uidPkgs = if (hasAppRules) lookupAppPackagesNonBlocking(packet, length) else null
        return compiledRules.findCustomDnsRule(
            domain = queriedDomain,
            appPackagesForUid = uidPkgs,
        )
    }

    /**
     * Resolves an IPv4 UDP:53 DNS query packet using the matched rule's Custom DNS (IPv4 or DoH).
     * Returns a ready-to-inject IPv4+UDP DNS reply packet, or null to fall back cleanly.
     */
    fun resolveCustomDnsPacket(
        rule: ServerRoutingRule,
        packet: ByteArray,
        length: Int,
        protectTcpSocket: (java.net.Socket) -> Boolean,
        protectUdpSocket: (java.net.DatagramSocket) -> Boolean,
        bindUdpSocket: (java.net.DatagramSocket) -> Unit,
        blockAaaa: Boolean,
    ): ByteArray? {
        if (closed.get() || !rule.hasCustomDns) return null
        val dnsEndpoint = rule.customDnsValue.trim()
        return when (rule.customDnsMode) {
            com.example.domain.model.RuleCustomDnsMode.DOH -> {
                val resolver = customDohResolvers.computeIfAbsent(dnsEndpoint) { url ->
                    com.example.vpn.dns.TunnelDohResolver(
                        dohUrl = url,
                        protectSocket = protectTcpSocket,
                        bootstrapIpv4 = rule.customDnsFallbackIpv4.takeIf { it.isNotBlank() },
                        blockAaaa = blockAaaa,
                    )
                }
                resolver.tryHandleDnsPacket(packet, length)
            }
            com.example.domain.model.RuleCustomDnsMode.IPV4 -> {
                val res = com.example.vpn.dns.TunnelDohResolver.forwardUdpDnsDirectly(
                    packet = packet,
                    length = length,
                    upstreamDnsIpv4s = listOf(dnsEndpoint),
                    protectDatagramSocket = protectUdpSocket,
                    bindDatagramSocket = bindUdpSocket,
                    fallbackHostResolver = null,
                )
                res?.first
            }
            com.example.domain.model.RuleCustomDnsMode.INHERIT -> null
        }
    }

    /**
     * Forwards an outbound IPv4 UDP:53 DNS query through the secondary server's tunnel after
     * rewriting `dstIp` to that secondary server's own DNS IP (recomputing IPv4 checksum and
     * zeroing UDP checksum per RFC 768).
     */
    fun sendDnsQueryToSecondaryServer(serverId: Long, packet: ByteArray, length: Int): Boolean {
        val ch = channels[serverId] ?: return false
        if (!ch.isConnected || length < 28) return false
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return ch.enqueuePacket(packet, length)
        val copy = packet.copyOf(length)
        rewriteIpv4DstAddressAndChecksums(copy, length, ch.dnsIpv4Bytes)
        return ch.enqueueOwnedPacket(copy)
    }

    /**
     * Handles an inbound packet from a secondary server:
     * 1. If it is a UDP:53 DNS reply, learns all returned A/AAAA IPs into [ipRouteCache].
     * 2. Restores IPv4 `srcIp` back to the client's original queried DNS IP (recomputing checksums)
     *    so Android's DNS resolver accepts the reply seamlessly!
     */
    private fun processInboundSecondaryDnsReply(packet: ByteArray, length: Int, serverId: Long) {
        if (!isIpv4UdpDnsReply(packet, length)) return
        val dnsKey = extractInboundDnsReplyKey(packet, length) ?: return
        val pending = pendingDnsByKey.remove(dnsKey)
        // Restore original DNS server source IP before injecting back into TUN
        val origDst = pending?.originalDstIpv4
        if (origDst != null && origDst.size == 4) {
            rewriteIpv4SrcAddressAndChecksums(packet, length, origDst)
        }
        recordLearnedIpsFromDnsReply(packet, length, pending, fallbackServerId = serverId)
    }

    /**
     * Records IP answers from an inbound DNS reply arriving via Main VPN or local Smart DNS (DoH).
     */
    fun inspectInboundDnsReplyPacket(
        packet: ByteArray,
        length: Int,
        fallbackServerId: Long? = null,
    ) {
        if (closed.get() || enabledRules.isEmpty()) return
        if (!isIpv4UdpDnsReply(packet, length)) return
        val dnsKey = extractInboundDnsReplyKey(packet, length) ?: return
        val pending = pendingDnsByKey.remove(dnsKey) ?: return
        recordLearnedIpsFromDnsReply(packet, length, pending, fallbackServerId)
    }

    private fun recordLearnedIpsFromDnsReply(
        packet: ByteArray,
        length: Int,
        pending: PendingDnsQuery?,
        fallbackServerId: Long?,
    ) {
        val ips = extractDnsAnswerIps(packet, length)
        if (ips.isEmpty()) return

        val now = System.currentTimeMillis()
        val isExclusion = pending?.isExplicitExclusion == true
        val targetId = if (isExclusion) {
            null
        } else {
            pending?.targetServerId ?: fallbackServerId?.takeIf { it != mainServerId }
        }
        val domainLabel = pending?.domain.orEmpty()
        for (ip in ips) {
            putIpRouteEntry(
                ip = ip,
                entry = IpRouteEntry(
                    targetServerId = targetId,
                    domain = domainLabel,
                    isExplicitExclusion = isExclusion,
                    updatedAtMs = now,
                ),
                now = now,
            )
        }
    }

    private fun putIpRouteEntry(ip: String, entry: IpRouteEntry, now: Long) {
        if (ipRouteCache.size >= MAX_IP_CACHE_ENTRIES && !ipRouteCache.containsKey(ip)) {
            val cutoff = now - IP_CACHE_TTL_MS
            ipRouteCache.entries.removeIf { it.value.updatedAtMs < cutoff }
            if (ipRouteCache.size >= MAX_IP_CACHE_ENTRIES) {
                val targetDrop = (MAX_IP_CACHE_ENTRIES / 4).coerceAtLeast(1)
                ipRouteCache.entries
                    .sortedBy { it.value.updatedAtMs }
                    .take(targetDrop)
                    .forEach { ipRouteCache.remove(it.key, it.value) }
            }
        }
        ipRouteCache[ip] = entry
    }

    private fun evictFlowTableIfNeeded(now: Long) {
        if (flowTable.size < MAX_FLOW_ENTRIES) return
        val cutoff = now - FLOW_TTL_MS
        flowTable.entries.removeIf { it.value.lastSeenAtMs < cutoff }
        if (flowTable.size >= MAX_FLOW_ENTRIES) {
            val targetDrop = (MAX_FLOW_ENTRIES / 4).coerceAtLeast(1)
            flowTable.entries
                .sortedBy { it.value.lastSeenAtMs }
                .take(targetDrop)
                .forEach { flowTable.remove(it.key, it.value) }
        }
    }

    /**
     * Non-blocking O(1) outbound packet classifier and router.
     * Returns `true` if enqueued onto a secondary server channel (caller skips Main VPN),
     * or `false` if the packet should go through Main VPN.
     */
    fun tryRouteOutboundPacket(packet: ByteArray, length: Int): Boolean {
        if (closed.get() || channels.isEmpty() || length < 20) return false
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4 && version != 6) return false

        val flowKey = computeFlowKey(packet, length, version)
        val now = System.currentTimeMillis()

        // 1. Fast O(1) sticky flow lookup
        if (flowKey != 0L) {
            val existingFlow = flowTable[flowKey]
            if (existingFlow != null && (now - existingFlow.lastSeenAtMs) < FLOW_TTL_MS) {
                existingFlow.lastSeenAtMs = now
                if (existingFlow.targetServerId == MAIN_SERVER_SENTINEL) {
                    // Opportunistically inspect TLS ClientHello (any TCP port, including fragmented
                    // 2-segment handshakes) on flows pinned at SYN time so subsequent connections
                    // to this IP route to the secondary server!
                    if (hasDomainRules && !existingFlow.sniInspected && version == 4 && length >= 41) {
                        sniffTlsSniAndLearnIp(packet, length, now, existingFlow)
                    }
                    return false
                }
                val ch = channels[existingFlow.targetServerId]
                if (ch != null && ch.isConnected) {
                    // Always return true for a live pinned secondary flow: if txQueue is briefly full,
                    // drop the single packet cleanly for TCP congestion control rather than leaking a
                    // mid-stream segment into the wrong (Main) VPN server!
                    ch.enqueuePacket(packet, length)
                    return true
                }
                // Secondary channel dropped mid-stream: clear stale flow entry cleanly
                flowTable.remove(flowKey)
                return false
            }
        }

        // 2. Classify new flow using DNS/SNI-learned IP table + non-blocking App UID lookup
        val dstIp = extractDstIpString(packet, length, version) ?: return false
        val ipEntry = ipRouteCache[dstIp]
        val uidPkgs = if (hasAppRules) lookupAppPackagesNonBlocking(packet, length) else null

        var decidedServerId: Long? = when {
            ipEntry != null && uidPkgs.isNullOrEmpty() -> {
                if (ipEntry.isExplicitExclusion) null else ipEntry.targetServerId
            }
            ipEntry != null || !uidPkgs.isNullOrEmpty() -> {
                val decision = compiledRules.decide(
                    domain = ipEntry?.domain,
                    appPackagesForUid = uidPkgs,
                )
                decision.targetServerId?.takeIf { it != mainServerId }
            }
            else -> null
        }

        // Also check TLS ClientHello SNI (any TCP port, including fragmented handshakes)
        var sniAlreadyChecked = false
        if (ipEntry == null && hasDomainRules && version == 4 && length >= 41) {
            val sni = tlsReassembler.inspectIpv4TcpPacket(packet, length, nowMs = now)
            if (sni != null) {
                sniAlreadyChecked = true
                val sniDecision = compiledRules.decide(
                    domain = sni,
                    appPackagesForUid = uidPkgs,
                )
                val sniExcluded = sniDecision.reason == MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN ||
                    sniDecision.reason == MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN
                val sniTarget = sniDecision.targetServerId?.takeIf { it != mainServerId }
                if (sniTarget != null || sniExcluded) {
                    putIpRouteEntry(
                        ip = dstIp,
                        entry = IpRouteEntry(
                            targetServerId = if (sniExcluded) null else sniTarget,
                            domain = sni,
                            isExplicitExclusion = sniExcluded,
                            updatedAtMs = now,
                        ),
                        now = now,
                    )
                    if (decidedServerId == null && !sniExcluded) {
                        decidedServerId = sniTarget
                    }
                }
            }
        }

        val pinnedTarget = if (decidedServerId != null && isSecondaryConnected(decidedServerId)) {
            decidedServerId
        } else {
            MAIN_SERVER_SENTINEL
        }
        if (flowKey != 0L) {
            evictFlowTableIfNeeded(now)
            flowTable[flowKey] = FlowEntry(
                targetServerId = pinnedTarget,
                lastSeenAtMs = now,
                sniInspected = sniAlreadyChecked || pinnedTarget != MAIN_SERVER_SENTINEL,
            )
        }

        if (pinnedTarget == MAIN_SERVER_SENTINEL) return false
        val ch = channels[pinnedTarget] ?: return false
        return ch.enqueuePacket(packet, length)
    }

    private fun sniffTlsSniAndLearnIp(
        packet: ByteArray,
        length: Int,
        now: Long,
        flow: FlowEntry,
    ) {
        val sni = tlsReassembler.inspectIpv4TcpPacket(packet, length, nowMs = now) ?: return
        flow.sniInspected = true
        val dstIp = extractDstIpString(packet, length, 4) ?: return
        val decision = compiledRules.decide(domain = sni)
        val excluded = decision.reason == MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN ||
            decision.reason == MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN
        val target = decision.targetServerId?.takeIf { it != mainServerId }
        if (target != null || excluded) {
            putIpRouteEntry(
                ip = dstIp,
                entry = IpRouteEntry(
                    targetServerId = if (excluded) null else target,
                    domain = sni,
                    isExplicitExclusion = excluded,
                    updatedAtMs = now,
                ),
                now = now,
            )
        }
    }

    fun isSecondaryConnected(serverId: Long): Boolean = channels[serverId]?.isConnected == true

    fun refreshStatusTelemetry() {
        if (closed.get() || statusMap.isEmpty()) return
        for ((id, ch) in channels) {
            val prev = statusMap[id] ?: continue
            val count = ch.routedPackets.get()
            if (prev.routedPackets != count) {
                statusMap[id] = prev.copy(routedPackets = count)
            }
        }
        publishStatuses()
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        startupJob?.cancel()
        startupJob = null
        val toRelease = channels.values.toList()
        channels.clear()
        statusMap.clear()
        reconnectAttempts.clear()
        ipRouteCache.clear()
        flowTable.clear()
        pendingDnsByKey.clear()
        tlsReassembler.clear()
        procNetPortUidCache.clear()
        cmFlowUidCache.clear()
        val resolversToClose = customDohResolvers.values.toList()
        customDohResolvers.clear()
        for (resolver in resolversToClose) {
            runCatching { resolver.close() }
        }
        VpnStateHolder.updateSecondaryTunnels(emptyList())
        for (ch in toRelease) {
            ch.shutdown()
            releaseNativeWsAsync(ch.ws)
        }
    }

    private fun publishStatuses() {
        VpnStateHolder.updateSecondaryTunnels(statusMap.values.sortedBy { it.serverName })
    }

    private fun lookupAppPackagesNonBlocking(packet: ByteArray, length: Int): Set<String>? {
        if (relevantUidToPackages.isEmpty() || length < 20) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        val proto: Int
        val headerLen: Int

        if (version == 4) {
            headerLen = (packet[0].toInt() and 0x0F) * 4
            if (length < headerLen + 4) return null
            proto = packet[9].toInt() and 0xFF
            if (proto != OsConstants.IPPROTO_TCP && proto != OsConstants.IPPROTO_UDP) return null
        } else if (version == 6) {
            headerLen = 40
            if (length < headerLen + 4) return null
            proto = packet[6].toInt() and 0xFF
            if (proto != OsConstants.IPPROTO_TCP && proto != OsConstants.IPPROTO_UDP) return null
        } else {
            return null
        }

        val srcPort = ((packet[headerLen].toInt() and 0xFF) shl 8) or (packet[headerLen + 1].toInt() and 0xFF)
        val dstPort = ((packet[headerLen + 2].toInt() and 0xFF) shl 8) or (packet[headerLen + 3].toInt() and 0xFF)
        val portKey = ((proto.toLong() and 0xFFL) shl 24) or ((if (version == 6) 1L else 0L) shl 16) or srcPort.toLong()

        // 1. Check cached UID from background /proc/net snapshot (O(1), zero allocations!)
        var uid = procNetPortUidCache[portKey] ?: INVALID_UID

        // 2. Non-Root Standard VpnService on API 29+: fast cached ConnectivityManager API
        //    Only allocate src/dst IP ByteArrays on cache miss!
        val cm = connectivityManager
        if (uid == INVALID_UID && !isRootMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cm != null) {
            val flowUidKey = (portKey shl 16) xor dstPort.toLong()
            val cached = cmFlowUidCache[flowUidKey]
            if (cached != null) {
                uid = cached
            } else {
                val srcAddrBytes = if (version == 4) packet.copyOfRange(12, 16) else packet.copyOfRange(8, 24)
                val dstAddrBytes = if (version == 4) packet.copyOfRange(16, 20) else packet.copyOfRange(24, 40)
                uid = runCatching {
                    cm.getConnectionOwnerUid(
                        proto,
                        InetSocketAddress(InetAddress.getByAddress(srcAddrBytes), srcPort),
                        InetSocketAddress(InetAddress.getByAddress(dstAddrBytes), dstPort),
                    )
                }.getOrDefault(INVALID_UID)
                if (cmFlowUidCache.size > 2048) cmFlowUidCache.clear()
                cmFlowUidCache[flowUidKey] = uid
            }
        }

        // 3. Trigger async /proc/net refresh in background (NEVER block TUN reader thread!)
        if (uid == INVALID_UID && isRootMode) {
            scheduleProcNetRefreshAsync()
        }

        if (uid == INVALID_UID) return null
        return relevantUidToPackages[uid]?.takeIf { it.isNotEmpty() }
    }

    private fun scheduleProcNetRefreshAsync() {
        val now = System.currentTimeMillis()
        if (now - lastProcNetRefreshMs.get() < 350L) return
        if (!procNetRefreshInFlight.compareAndSet(false, true)) return
        lastProcNetRefreshMs.set(now)
        serviceScope.launch(Dispatchers.IO) {
            try {
                val snapshot = HashMap<Long, Int>(128)
                readProcNetTable("/proc/net/tcp", OsConstants.IPPROTO_TCP, isIpv6 = false, out = snapshot)
                readProcNetTable("/proc/net/udp", OsConstants.IPPROTO_UDP, isIpv6 = false, out = snapshot)
                readProcNetTable("/proc/net/tcp6", OsConstants.IPPROTO_TCP, isIpv6 = true, out = snapshot)
                readProcNetTable("/proc/net/udp6", OsConstants.IPPROTO_UDP, isIpv6 = true, out = snapshot)
                if (snapshot.isNotEmpty()) {
                    procNetPortUidCache.clear()
                    procNetPortUidCache.putAll(snapshot)
                }
            } finally {
                procNetRefreshInFlight.set(false)
            }
        }
    }

    private fun readProcNetTable(path: String, proto: Int, isIpv6: Boolean, out: MutableMap<Long, Int>) {
        runCatching {
            val file = File(path)
            if (!file.canRead()) return
            val relevantUids = relevantUidToPackages.keys
            file.useLines { lines ->
                for (line in lines.drop(1)) {
                    val colonIdx = line.indexOf(':')
                    if (colonIdx < 0) continue
                    val parts = line.trim().split(WHITESPACE_REGEX)
                    if (parts.size < 8) continue
                    val uid = parts[7].toIntOrNull() ?: continue
                    if (uid !in relevantUids) continue
                    val localEndpoint = parts[1]
                    val portIdx = localEndpoint.lastIndexOf(':')
                    if (portIdx < 0 || portIdx + 1 >= localEndpoint.length) continue
                    val port = localEndpoint.substring(portIdx + 1).toIntOrNull(16) ?: continue
                    val key = ((proto.toLong() and 0xFFL) shl 24) or ((if (isIpv6) 1L else 0L) shl 16) or port.toLong()
                    out[key] = uid
                }
            }
        }
    }

    companion object {
        private const val MAX_SECONDARY_TUNNELS = 4
        private const val MAX_SECONDARY_RECONNECT_ATTEMPTS = 4
        private const val MAX_CONSECUTIVE_SEND_FAILURES = 16
        private const val TX_QUEUE_CAPACITY = 512
        private const val MAIN_SERVER_SENTINEL = -1L
        private const val MAX_FLOW_ENTRIES = 4096
        private const val MAX_IP_CACHE_ENTRIES = 2048
        private const val FLOW_TTL_MS = 180_000L
        private const val IP_CACHE_TTL_MS = 600_000L
        private val DEFAULT_FALLBACK_DNS_BYTES = byteArrayOf(1, 1, 1, 1)
        private val WHITESPACE_REGEX = Regex("\\s+")

        internal fun parseIpv4Bytes(raw: String?): ByteArray? {
            val trimmed = raw?.trim().orEmpty()
            val parts = trimmed.split('.')
            if (parts.size != 4) return null
            val out = ByteArray(4)
            for (i in 0 until 4) {
                val v = parts[i].toIntOrNull() ?: return null
                if (v !in 0..255) return null
                out[i] = v.toByte()
            }
            return out
        }

        /**
         * Rewrites the IPv4 destination address (bytes 16..19), recomputes the IPv4 header
         * checksum (bytes 10..11), and zeroes the UDP checksum (bytes ihl+6..ihl+7, RFC 768 valid).
         */
        internal fun rewriteIpv4DstAddressAndChecksums(packet: ByteArray, length: Int, newDstIp: ByteArray) {
            if (length < 28 || newDstIp.size != 4) return
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 8) return
            packet[16] = newDstIp[0]
            packet[17] = newDstIp[1]
            packet[18] = newDstIp[2]
            packet[19] = newDstIp[3]
            recomputeIpv4HeaderChecksum(packet, ihl)
            if ((packet[9].toInt() and 0xFF) == 17) {
                packet[ihl + 6] = 0
                packet[ihl + 7] = 0
            }
        }

        /**
         * Rewrites the IPv4 source address (bytes 12..15), recomputes the IPv4 header checksum,
         * and zeroes the UDP checksum so the client socket accepts the NAT-translated DNS reply.
         */
        internal fun rewriteIpv4SrcAddressAndChecksums(packet: ByteArray, length: Int, newSrcIp: ByteArray) {
            if (length < 28 || newSrcIp.size != 4) return
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 8) return
            packet[12] = newSrcIp[0]
            packet[13] = newSrcIp[1]
            packet[14] = newSrcIp[2]
            packet[15] = newSrcIp[3]
            recomputeIpv4HeaderChecksum(packet, ihl)
            if ((packet[9].toInt() and 0xFF) == 17) {
                packet[ihl + 6] = 0
                packet[ihl + 7] = 0
            }
        }

        internal fun recomputeIpv4HeaderChecksum(packet: ByteArray, ihl: Int) {
            packet[10] = 0
            packet[11] = 0
            var sum = 0
            var i = 0
            while (i + 1 < ihl) {
                val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
                sum += word
                i += 2
            }
            while ((sum ushr 16) != 0) {
                sum = (sum and 0xFFFF) + (sum ushr 16)
            }
            val checksum = sum.inv() and 0xFFFF
            packet[10] = ((checksum ushr 8) and 0xFF).toByte()
            packet[11] = (checksum and 0xFF).toByte()
        }

        private fun resolveRelevantUidMap(
            pm: PackageManager,
            packages: Set<String>,
        ): Map<Int, Set<String>> {
            val map = HashMap<Int, MutableSet<String>>()
            for (pkg in packages) {
                val uid = runCatching { pm.getApplicationInfo(pkg, 0).uid }.getOrNull() ?: continue
                if (uid > 0) {
                    map.getOrPut(uid) { linkedSetOf() }.add(pkg)
                }
            }
            return map
        }

        private fun mix64(value: Long): Long {
            var z = value
            z = (z xor (z ushr 33)) * -0xae502812aa7333L
            z = (z xor (z ushr 33)) * -0x3b314601e57a13adL
            return z xor (z ushr 33)
        }

        internal fun computeFlowKey(packet: ByteArray, length: Int, version: Int): Long {
            var proto: Int
            var headerLen: Int
            var dstHashLo: Long
            var dstHashHi = 0L
            if (version == 4) {
                headerLen = (packet[0].toInt() and 0x0F) * 4
                if (headerLen < 20 || length < headerLen + 4) return 0L
                proto = packet[9].toInt() and 0xFF
                dstHashLo = ((packet[16].toLong() and 0xFF) shl 24) or
                    ((packet[17].toLong() and 0xFF) shl 16) or
                    ((packet[18].toLong() and 0xFF) shl 8) or
                    (packet[19].toLong() and 0xFF)
            } else {
                headerLen = 40
                if (length < headerLen + 4) return 0L
                proto = packet[6].toInt() and 0xFF
                var hops = 0
                while (hops < 4 && (proto == 0 || proto == 43 || proto == 44 || proto == 60)) {
                    if (proto == 44) {
                        if (length < headerLen + 8) return 0L
                        proto = packet[headerLen].toInt() and 0xFF
                        headerLen += 8
                    } else {
                        if (length < headerLen + 2) return 0L
                        val nextHdr = packet[headerLen].toInt() and 0xFF
                        val extLen = ((packet[headerLen + 1].toInt() and 0xFF) + 1) * 8
                        if (extLen <= 0 || length < headerLen + extLen) return 0L
                        proto = nextHdr
                        headerLen += extLen
                    }
                    hops++
                }
                if (length < headerLen + 4) return 0L
                dstHashHi = 0L
                for (i in 24 until 32) {
                    dstHashHi = (dstHashHi shl 8) or (packet[i].toLong() and 0xFF)
                }
                dstHashLo = 0L
                for (i in 32 until 40) {
                    dstHashLo = (dstHashLo shl 8) or (packet[i].toLong() and 0xFF)
                }
            }
            if (proto != OsConstants.IPPROTO_TCP && proto != OsConstants.IPPROTO_UDP) return 0L
            val srcPort = ((packet[headerLen].toInt() and 0xFF) shl 8) or (packet[headerLen + 1].toInt() and 0xFF)
            val dstPort = ((packet[headerLen + 2].toInt() and 0xFF) shl 8) or (packet[headerLen + 3].toInt() and 0xFF)
            val tupleWord = (version.toLong() shl 48) or
                (proto.toLong() shl 32) or
                (srcPort.toLong() shl 16) or
                (dstPort.toLong() and 0xFFFFL)
            val mixed = mix64(tupleWord) xor
                mix64(dstHashLo xor -0x61c8864680b583ebL) xor
                if (dstHashHi != 0L) mix64(dstHashHi xor 0x2545F4914F6CDD1DL) else 0L
            return if (mixed == 0L) 1L else mixed
        }

        private fun extractDstIpString(packet: ByteArray, length: Int, version: Int): String? {
            if (version == 4 && length >= 20) {
                return "${packet[16].toInt() and 0xFF}.${packet[17].toInt() and 0xFF}.${packet[18].toInt() and 0xFF}.${packet[19].toInt() and 0xFF}"
            }
            if (version == 6 && length >= 40) {
                return runCatching { InetAddress.getByAddress(packet.copyOfRange(24, 40)).hostAddress }.getOrNull()
            }
            return null
        }

        private fun isIpv4UdpDnsReply(packet: ByteArray, length: Int): Boolean {
            if (length < 40) return false
            val version = (packet[0].toInt() ushr 4) and 0x0F
            if (version != 4) return false
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 20) return false
            if ((packet[9].toInt() and 0xFF) != 17) return false
            val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
            return srcPort == 53
        }

        private fun extractOutboundDnsKey(packet: ByteArray, length: Int): Int? {
            if (length < 40) return null
            val ihl = (packet[0].toInt() and 0x0F) * 4
            val dnsOffset = ihl + 8
            if (dnsOffset + 12 > length) return null
            val clientSrcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
            val txId = ((packet[dnsOffset].toInt() and 0xFF) shl 8) or (packet[dnsOffset + 1].toInt() and 0xFF)
            return (txId shl 16) or (clientSrcPort and 0xFFFF)
        }

        private fun extractInboundDnsReplyKey(packet: ByteArray, length: Int): Int? {
            if (length < 40) return null
            val ihl = (packet[0].toInt() and 0x0F) * 4
            val dnsOffset = ihl + 8
            if (dnsOffset + 12 > length) return null
            val clientDstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
            val txId = ((packet[dnsOffset].toInt() and 0xFF) shl 8) or (packet[dnsOffset + 1].toInt() and 0xFF)
            return (txId shl 16) or (clientDstPort and 0xFFFF)
        }

        /**
         * Parses A (IPv4) and AAAA (IPv6) answer records from a raw IPv4/UDP DNS reply packet.
         */
        internal fun extractDnsAnswerIps(packet: ByteArray, length: Int): List<String> {
            val ihl = (packet[0].toInt() and 0x0F) * 4
            val dnsStart = ihl + 8
            if (dnsStart + 12 > length) return emptyList()

            val qdCount = ((packet[dnsStart + 4].toInt() and 0xFF) shl 8) or (packet[dnsStart + 5].toInt() and 0xFF)
            val anCount = ((packet[dnsStart + 6].toInt() and 0xFF) shl 8) or (packet[dnsStart + 7].toInt() and 0xFF)
            if (anCount <= 0 || anCount > 64) return emptyList()

            var pos = dnsStart + 12
            for (q in 0 until qdCount) {
                pos = skipDnsName(packet, pos, length) ?: return emptyList()
                pos += 4
                if (pos > length) return emptyList()
            }

            val ips = mutableListOf<String>()
            for (a in 0 until anCount) {
                pos = skipDnsName(packet, pos, length) ?: break
                if (pos + 10 > length) break
                val rtype = ((packet[pos].toInt() and 0xFF) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                val rdLength = ((packet[pos + 8].toInt() and 0xFF) shl 8) or (packet[pos + 9].toInt() and 0xFF)
                pos += 10
                if (pos + rdLength > length) break
                if (rtype == 1 && rdLength == 4) {
                    val ip = "${packet[pos].toInt() and 0xFF}.${packet[pos + 1].toInt() and 0xFF}.${packet[pos + 2].toInt() and 0xFF}.${packet[pos + 3].toInt() and 0xFF}"
                    ips.add(ip)
                } else if (rtype == 28 && rdLength == 16) {
                    runCatching {
                        InetAddress.getByAddress(packet.copyOfRange(pos, pos + 16)).hostAddress
                    }.getOrNull()?.let { ips.add(it) }
                }
                pos += rdLength
            }
            return ips
        }

        private fun skipDnsName(packet: ByteArray, startPos: Int, length: Int): Int? {
            var pos = startPos
            var safety = 0
            while (pos < length && safety++ < 64) {
                val lenByte = packet[pos].toInt() and 0xFF
                if (lenByte == 0) return pos + 1
                if ((lenByte and 0xC0) == 0xC0) return pos + 2
                pos += 1 + lenByte
            }
            return null
        }

        /**
         * Lightweight zero-dependency TLS ClientHello SNI extractor for IPv4 TCP packets on any port.
         */
        internal fun extractTlsClientHelloSniIpv4(packet: ByteArray, length: Int): String? =
            TlsSniInspector.extractSniFromIpv4TcpPacket(packet, length)

        private const val INVALID_UID = -1
    }
}
