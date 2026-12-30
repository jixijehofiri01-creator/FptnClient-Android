package com.example.vpn.root

import android.os.Build
import com.example.core.logging.AppLogStore
import com.example.domain.root.SafeRootRulePlanner
import com.example.domain.routing.CidrBlock
import com.example.domain.routing.SmartRfRouter
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object RootShellManager {

    /**
     * Reentrant mutex serializing all Netfilter / ip-rule mutations and teardowns so rapid
     * Connect/Disconnect toggles or network handovers can NEVER interleave iptables commands.
     */
    private val rootOpLock = ReentrantLock()

    private val _isRootAvailable = MutableStateFlow(false)
    val isRootAvailable: StateFlow<Boolean> = _isRootAvailable.asStateFlow()

    private val _areRulesActive = MutableStateFlow(false)
    val areRulesActive: StateFlow<Boolean> = _areRulesActive.asStateFlow()

    private val _lastProbeDetail = MutableStateFlow("Root не проверялся")
    val lastProbeDetail: StateFlow<String> = _lastProbeDetail.asStateFlow()

    private val _rootRevokedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val rootRevokedEvents: SharedFlow<Unit> = _rootRevokedEvents.asSharedFlow()

    private val _isPersistentSessionAlive = MutableStateFlow(false)
    val isPersistentSessionAlive: StateFlow<Boolean> = _isPersistentSessionAlive.asStateFlow()

    @Volatile
    private var activeTunInterfaceName: String = SafeRootRulePlanner.DEFAULT_TUN_NAME

    @Volatile
    private var activeRootServerIpv4: String? = null

    @Volatile
    private var activeRootDnsIpv4: String? = null

    @Volatile
    private var activeDnsRedirectEnabled: Boolean = true

    @Volatile
    private var activeAllowSecondaryVpnChaining: Boolean = true

    @Volatile
    private var activeAppUid: Int? = null

    @Volatile
    private var activeBypassCidrIndex: com.example.domain.routing.CidrIndex? = null

    private val dynamicDirectBypassedIps = java.util.Collections.synchronizedSet(linkedSetOf<String>())
    private val dynamicSecondaryVpnIfaces = java.util.Collections.synchronizedSet(linkedSetOf<String>())

    @Volatile
    private var customVerifiedRootShell: Shell? = null

    private fun verifyShellUidZero(shell: Shell?): Pair<Boolean, String> {
        if (shell == null || !shell.isAlive) return false to "shell not alive"
        return runCatching {
            val idRes = shell.newJob().add("id").exec()
            val out = idRes.out.joinToString(" ").trim()
            val ok = idRes.isSuccess && out.contains("uid=0")
            ok to out.ifBlank { "exit=${idRes.code}" }
        }.getOrElse { ex ->
            false to (ex.message ?: ex.javaClass.simpleName)
        }
    }

    /**
     * Returns an active, verified UID=0 shell (either libsu's default cached shell or a verified
     * custom su shell opened for KernelSU / APatch / non-standard su binaries).
     */
    fun getActiveRootShellOrNull(): Shell? {
        if (isRobolectricJvm()) return null
        val cached = runCatching { Shell.getCachedShell() }.getOrNull()
        if (cached != null && cached.isAlive && cached.isRoot) {
            return cached
        }
        val custom = customVerifiedRootShell
        if (custom != null && custom.isAlive) {
            return custom
        }
        return null
    }

    /**
     * Executes commands on the active persistent verified root shell without spawning new `su` processes.
     */
    fun execOnActiveRootShell(vararg commands: String): Shell.Result? {
        if (isRobolectricJvm() || commands.isEmpty()) return null
        val active = getActiveRootShellOrNull()
        if (active != null) {
            return runCatching { active.newJob().add(*commands).exec() }.getOrNull()
        }
        if (_isRootAvailable.value) {
            val cached = runCatching { Shell.getCachedShell() }.getOrNull()
            if (cached != null && cached.isRoot) {
                return runCatching { cached.newJob().add(*commands).exec() }.getOrNull()
            }
        }
        return null
    }

    /**
     * Zero-process fast check: returns true when Root was already confirmed and a persistent
     * root shell is alive, avoiding redundant `su -c id` spawns and Magisk toast spam on every connect!
     */
    fun isCachedRootSessionAlive(): Boolean {
        if (isRobolectricJvm()) return false
        val alive = _isRootAvailable.value && getActiveRootShellOrNull() != null
        _isPersistentSessionAlive.value = alive
        return alive
    }

    /**
     * Reads active secondary VPN interfaces via the already-open persistent root shell (zero new `su` spawns).
     */
    fun detectSecondaryVpnInterfacesNow(ownTunName: String = activeTunInterfaceName): List<String> {
        if (!isCachedRootSessionAlive()) return emptyList()
        val safeOwn = SafeRootRulePlanner.sanitizeTunName(ownTunName)
        return runCatching {
            val res = execOnActiveRootShell(
                "for _d in /sys/class/net/*; do " +
                    "_if=\"\${_d##*/}\"; " +
                    "_t=\$(cat \"\$_d/type\" 2>/dev/null || echo 0); " +
                    "if [ -e \"\$_d/tun_flags\" ] || [ \"\$_t\" = \"65534\" ] || [ \"\$_t\" = \"512\" ] || grep -Eq \"DEVTYPE=(wireguard|ppp|tun)\" \"\$_d/uevent\" 2>/dev/null; then " +
                    "echo \"\$_if\"; " +
                    "fi; done",
            ) ?: return emptyList()
            res.out.mapNotNull { SafeRootRulePlanner.sanitizeSecondaryInterfaceName(it, safeOwn) }.distinct()
        }.getOrDefault(emptyList())
    }

    fun currentActiveTunName(): String = activeTunInterfaceName

    private val knownSuExecutables = listOf(
        "/debug_ramdisk/su",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/vendor/bin/su",
        "/su/bin/su",
        "/product/bin/su",
        "/odm/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su",
    )

    private val knownRootIndicators = knownSuExecutables + listOf(
        "/data/adb/magisk/magisk",
        "/data/adb/ksu/bin/ksud",
        "/data/adb/ap/bin/apd",
    )

    private fun isRobolectricJvm(): Boolean =
        runCatching { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun configureShellFactory() {
        if (isRobolectricJvm()) return
        runCatching {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_REDIRECT_STDERR)
                    .setTimeout(25),
            )
        }
    }

    fun hasSuBinaryOnDevice(): Boolean = !isRobolectricJvm() && hasSuInEnvironmentOrCommonPaths()

    private fun hasSuInEnvironmentOrCommonPaths(): Boolean {
        val pathEnv = runCatching { System.getenv("PATH").orEmpty() }.getOrDefault("")
        val pathHit = pathEnv.split(':')
            .filter { it.isNotBlank() && !it.startsWith("/usr") }
            .any { dir -> runCatching { File(dir, "su").exists() }.getOrDefault(false) }
        if (pathHit) return true
        return knownRootIndicators.any { path -> runCatching { File(path).exists() }.getOrDefault(false) }
    }

    /**
     * Spawns a BRAND-NEW `su -c id` child process (bypassing libsu's persistent cached su daemon!).
     * This is critical because revoking Root in Magisk/KernelSU/APatch does NOT kill an already-open
     * libsu shell process - it only rejects NEW `su` invocations.
     */
    private fun probeFreshSuProcess(timeoutMs: Long = 22_000L): Triple<Boolean, String, String?> {
        val candidates = buildList {
            add("su")
            knownSuExecutables.forEach { path ->
                if (runCatching { File(path).exists() }.getOrDefault(false)) {
                    add(path)
                }
            }
        }.distinct()

        var lastReason = "su отклонил запрос"
        for (suBin in candidates) {
            var process: Process? = null
            try {
                process = ProcessBuilder(suBin, "-c", "id")
                    .redirectErrorStream(true)
                    .start()
                val outputBuilder = StringBuilder()
                val readerThread = Thread({
                    runCatching {
                        process.inputStream.bufferedReader().use { reader ->
                            val buf = CharArray(512)
                            var read = reader.read(buf)
                            while (read > 0 && outputBuilder.length < 4096) {
                                outputBuilder.append(buf, 0, read)
                                read = reader.read(buf)
                            }
                        }
                    }
                }, "fptn-su-probe-reader").apply {
                    isDaemon = true
                    start()
                }
                val finished = waitForProcessCompat(process, timeoutMs)
                if (!finished) {
                    destroyProcessCompat(process)
                    runCatching { readerThread.join(150L) }
                    lastReason = "Таймаут ответа su ($suBin)"
                    // Stop after first real su binary timed out instead of spamming sequential dialogs
                    break
                }
                runCatching { readerThread.join(300L) }
                val output = outputBuilder.toString().trim()
                val exitCode = process.exitValue()
                if (exitCode == 0 && output.contains("uid=0")) {
                    return Triple(true, output, suBin)
                }
                if (output.isNotBlank()) {
                    lastReason = output.take(120)
                }
                // Stop if `su` responded with explicit denial rather than ENOENT/not-found
                if (exitCode != 127 && output.contains("denied", ignoreCase = true)) {
                    break
                }
            } catch (ex: Exception) {
                lastReason = ex.message?.take(120) ?: ex.javaClass.simpleName
            } finally {
                runCatching { process?.destroy() }
            }
        }
        return Triple(false, lastReason, null)
    }

    private fun waitForProcessCompat(process: Process, timeoutMs: Long): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        }
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (true) {
            try {
                process.exitValue()
                return true
            } catch (_: IllegalThreadStateException) {
                if (System.nanoTime() >= deadlineNanos) return false
                Thread.sleep(25L)
            }
        }
    }

    private fun destroyProcessCompat(process: Process) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.destroyForcibly()
        } else {
            process.destroy()
        }
    }

    private fun closeCachedLibsuShell() {
        runCatching { Shell.getCachedShell()?.close() }
        val custom = customVerifiedRootShell
        customVerifiedRootShell = null
        runCatching { custom?.close() }
        _isPersistentSessionAlive.value = false
    }

    /**
     * Startup root detection compatible with Magisk, KernelSU, KernelSU-Next, and APatch.
     * Reuses an active root shell or opens a verified shell when `su` is present on the device
     * (note: `Shell.isAppGrantedRoot()` returns `null` before the first shell is opened in libsu,
     * so we probe cleanly when `su` exists instead of wrongly reporting Root unavailable).
     */
    suspend fun detectRootAvailability(): Boolean = withContext(Dispatchers.IO) {
        if (isRobolectricJvm()) {
            _isRootAvailable.value = false
            _isPersistentSessionAlive.value = false
            _lastProbeDetail.value = "Root недоступен в тестовой среде Robolectric"
            return@withContext false
        }

        val existing = getActiveRootShellOrNull()
        if (existing != null) {
            val (ok, detail) = verifyShellUidZero(existing)
            if (ok) {
                _isRootAvailable.value = true
                _isPersistentSessionAlive.value = true
                _lastProbeDetail.value = "Root активен ($detail)"
                return@withContext true
            }
        }

        val suVisible = hasSuInEnvironmentOrCommonPaths()
        val grantedState = runCatching { Shell.isAppGrantedRoot() }.getOrNull()
        // In libsu, isAppGrantedRoot() is null until the first shell is constructed.
        // If Root was already granted or an su binary is present, verify cleanly without blocking forever.
        if (grantedState == true || (grantedState == null && suVisible)) {
            val shell = runCatching { Shell.getShell() }.getOrNull()
            if (shell != null && shell.isRoot) {
                val (ok, detail) = verifyShellUidZero(shell)
                if (ok) {
                    _isRootAvailable.value = true
                    _isPersistentSessionAlive.value = true
                    _lastProbeDetail.value = "Root активен ($detail)"
                    return@withContext true
                }
            }
            if (shell != null && !shell.isRoot) {
                runCatching { shell.close() }
            }
        }

        _isRootAvailable.value = false
        _isPersistentSessionAlive.value = false
        _lastProbeDetail.value = if (suVisible) {
            "Root-права ещё не выданы — нажмите «Запросить права Root»"
        } else {
            "Бинарный файл su не обнаружен в PATH — если используется Magisk/KernelSU/APatch, нажмите «Запросить права Root»"
        }
        false
    }

    /**
     * Explicit user-initiated Root request (compatible with Magisk, KernelSU, KernelSU-Next, and APatch).
     * Uses fresh explicit builders + raw `su` fallback with a generous 25s interactive timeout so
     * the superuser manager prompt is ALWAYS triggered cleanly even if libsu cached a non-root shell earlier.
     */
    @Suppress("DEPRECATION")
    suspend fun requestRootAccessExplicitly(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (isRobolectricJvm()) {
            val msg = "Root-проверка недоступна в тестовой среде"
            _lastProbeDetail.value = msg
            return@withContext false to msg
        }
        _lastProbeDetail.value = "Запрос прав суперпользователя (Magisk / KernelSU / APatch)…"
        AppLogStore.info("RootMode", "Пользователь запросил выдачу прав Root (Magisk / KernelSU / APatch)...")
        closeCachedLibsuShell()
        configureShellFactory()

        // Step 1: Fresh explicit Shell.Builder (immune to stale/locked libsu default builder!)
        val mountMasterShell = runCatching {
            Shell.Builder.create()
                .setFlags(Shell.FLAG_REDIRECT_STDERR or Shell.FLAG_MOUNT_MASTER)
                .setTimeout(25)
                .build()
        }.getOrNull()
        if (mountMasterShell != null) {
            val (ok, idOut) = verifyShellUidZero(mountMasterShell)
            if (ok) {
                customVerifiedRootShell = mountMasterShell
                _lastProbeDetail.value = "Root активен ($idOut)"
                AppLogStore.info("RootMode", "Подтверждён Root-доступ (MOUNT_MASTER): $idOut")
                _isRootAvailable.value = true
                _isPersistentSessionAlive.value = true
                return@withContext true to _lastProbeDetail.value
            } else {
                runCatching { mountMasterShell.close() }
            }
        }

        // Step 2: Standard libsu default Shell.getShell()
        val primaryShell = runCatching { Shell.getShell() }.getOrNull()
        if (primaryShell != null && primaryShell.isRoot) {
            val (ok, idOut) = verifyShellUidZero(primaryShell)
            if (ok) {
                _lastProbeDetail.value = "Root активен ($idOut)"
                AppLogStore.info("RootMode", "Подтверждён Root-доступ через libsu: $idOut")
                _isRootAvailable.value = true
                _isPersistentSessionAlive.value = true
                return@withContext true to _lastProbeDetail.value
            }
        }
        runCatching { Shell.getCachedShell()?.close() }

        // Step 3: Direct raw `su -c id` invocation (reliably pops Magisk/KSU/APatch dialog on custom setups)
        val (freshOk, freshOut, workingSuBin) = probeFreshSuProcess(timeoutMs = 22_000L)
        if (freshOk) {
            val suCmd = workingSuBin ?: "su"
            val persistentShell = runCatching {
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_REDIRECT_STDERR)
                    .setTimeout(25)
                    .build(suCmd)
            }.getOrNull()
            if (persistentShell != null && verifyShellUidZero(persistentShell).first) {
                customVerifiedRootShell = persistentShell
            } else {
                runCatching { persistentShell?.close() }
                ensureLibsuRootShell()
            }
            val persistent = getActiveRootShellOrNull() != null
            if (persistent) {
                _lastProbeDetail.value = "Root активен ($freshOut)"
                AppLogStore.info("RootMode", "Подтверждён Root-доступ через $suCmd: $freshOut")
                _isRootAvailable.value = true
                _isPersistentSessionAlive.value = true
                return@withContext true to _lastProbeDetail.value
            }
        }

        // Step 4: Direct persistent su binaries verified strictly via `id` containing uid=0
        val directCandidates = buildList {
            add("su")
            knownSuExecutables.forEach { path ->
                if (runCatching { File(path).exists() }.getOrDefault(false)) add(path)
            }
        }.distinct()
        for (suCmd in directCandidates) {
            val directShell = runCatching {
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_REDIRECT_STDERR)
                    .setTimeout(25)
                    .build(suCmd)
            }.getOrNull()
            if (directShell != null) {
                val (ok, idOut) = verifyShellUidZero(directShell)
                if (ok) {
                    customVerifiedRootShell = directShell
                    _lastProbeDetail.value = "Root активен ($idOut)"
                    AppLogStore.info("RootMode", "Подтверждён Root-доступ через $suCmd: $idOut")
                    _isRootAvailable.value = true
                    _isPersistentSessionAlive.value = true
                    return@withContext true to _lastProbeDetail.value
                } else {
                    runCatching { directShell.close() }
                }
            }
        }

        closeCachedLibsuShell()
        val hint = "Root не выдан ($freshOut). В Magisk разрешите запрос su и убедитесь, что приложение не в DenyList; в KernelSU/APatch выдайте суперпользователя вручную в менеджере."
        _lastProbeDetail.value = hint
        AppLogStore.warn("RootMode", hint)
        _isRootAvailable.value = false
        _isPersistentSessionAlive.value = false
        false to hint
    }

    /**
     * Verifies Root access.
     * - Default (`forceFreshProbe = false`): reuses the SINGLE persistent root shell with ZERO extra `su` spawns.
     * - Explicit (`forceFreshProbe = true`): spawns a fresh `su -c id` check when an actual root command fails.
     */
    suspend fun verifyRootNow(forceFreshProbe: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (isRobolectricJvm()) {
            _isRootAvailable.value = false
            _isPersistentSessionAlive.value = false
            return@withContext false
        }
        val wasAvailable = _isRootAvailable.value

        if (!forceFreshProbe) {
            val existing = getActiveRootShellOrNull()
            if (existing != null) {
                val (ok, out) = verifyShellUidZero(existing)
                if (ok) {
                    _isRootAvailable.value = true
                    _isPersistentSessionAlive.value = true
                    _lastProbeDetail.value = "Root активен ($out)"
                    return@withContext true
                }
            }
            val cachedOrNew = runCatching { Shell.getShell() }.getOrNull()
            if (cachedOrNew != null && cachedOrNew.isRoot) {
                val (ok, out) = verifyShellUidZero(cachedOrNew)
                if (ok) {
                    _isRootAvailable.value = true
                    _isPersistentSessionAlive.value = true
                    _lastProbeDetail.value = "Root активен ($out)"
                    return@withContext true
                }
            }
        }

        val (freshOk, freshDetail, workingSuBin) = probeFreshSuProcess(timeoutMs = 15_000L)
        if (freshOk) {
            ensureLibsuRootShell()
            if (getActiveRootShellOrNull() == null) {
                val alt = runCatching {
                    Shell.Builder.create()
                        .setFlags(Shell.FLAG_REDIRECT_STDERR)
                        .setTimeout(25)
                        .build(workingSuBin ?: "su")
                }.getOrNull()
                if (verifyShellUidZero(alt).first) {
                    customVerifiedRootShell = alt
                } else {
                    runCatching { alt?.close() }
                }
            }
            val alive = getActiveRootShellOrNull() != null
            _isRootAvailable.value = alive
            _isPersistentSessionAlive.value = alive
            _lastProbeDetail.value = "Root подтверждён ($freshDetail)"
            return@withContext alive
        }

        // Fresh su denied -> Root was revoked or is unavailable!
        if (_areRulesActive.value) {
            cleanupRulesSynchronously()
        }
        closeCachedLibsuShell()
        _isRootAvailable.value = false
        _isPersistentSessionAlive.value = false
        _lastProbeDetail.value = "Root-права отозваны или недоступны ($freshDetail)"
        if (wasAvailable) {
            AppLogStore.warn("RootMode", "Живая проверка su: Root-доступ отозван в Magisk/KernelSU ($freshDetail)")
            _rootRevokedEvents.tryEmit(Unit)
        }
        false
    }

    private fun ensureLibsuRootShell() {
        runCatching {
            val cached = Shell.getCachedShell()
            if (cached == null || !cached.isRoot) {
                Shell.getShell()
            }
            _isPersistentSessionAlive.value = getActiveRootShellOrNull() != null
        }
    }

    /**
     * Applies strictly isolated Netfilter chains (FPTN_OUTPUT / FPTN_PREROUTING, table 198,
     * AOSP-safe upper-byte fwmark 0x46000000/0xFF000000 at pref 12600).
     * Reuses the already-open cached libsu root shell (ZERO extra `su -c id` toast spam on reconnect!),
     * and only triggers a fresh live `verifyRootNow()` if the cached shell is absent or fails.
     */
    suspend fun applyIsolatedRouting(
        appUid: Int,
        vpnServerIpv4: String,
        tunInterfaceName: String = SafeRootRulePlanner.DEFAULT_TUN_NAME,
        clientTunIpv4: String = SafeRootRulePlanner.DEFAULT_CLIENT_IPV4,
        dnsServerIpv4: String = "1.1.1.1",
        smartRfEnabled: Boolean,
        excludedUids: Set<Int> = emptySet(),
        includedUids: Set<Int> = emptySet(),
        systemBypassUids: Set<Int> = SafeRootRulePlanner.DEFAULT_SYSTEM_BYPASS_UIDS,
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
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isCachedRootSessionAlive() && !verifyRootNow(forceFreshProbe = false)) {
            return@withContext Result.failure(IllegalStateException("Root-доступ не выдан или отозван в Magisk/KernelSU."))
        }

        var needsReverify = false
        val applyResult = rootOpLock.withLock {
            val safeTunName = SafeRootRulePlanner.sanitizeTunName(tunInterfaceName)
            activeTunInterfaceName = safeTunName
            activeRootServerIpv4 = SafeRootRulePlanner.sanitizeIpv4OrNull(vpnServerIpv4)
            activeRootDnsIpv4 = SafeRootRulePlanner.sanitizeIpv4OrNull(dnsServerIpv4)
            activeDnsRedirectEnabled = dnsRedirectEnabled
            activeAllowSecondaryVpnChaining = allowSecondaryVpnChaining
            activeAppUid = appUid
            activeBypassCidrIndex = if (smartRfEnabled && bypassCidrs.isNotEmpty()) {
                com.example.domain.routing.CidrIndex.fromCidrs(bypassCidrs)
            } else {
                null
            }
            dynamicDirectBypassedIps.clear()
            dynamicDirectBypassedIps.addAll(extraDirectIpv4s)
            dynamicSecondaryVpnIfaces.clear()
            extraSecondaryVpnInterfaces.mapNotNullTo(dynamicSecondaryVpnIfaces) {
                SafeRootRulePlanner.sanitizeSecondaryInterfaceName(it, safeTunName)
            }

            val commands = SafeRootRulePlanner.buildApplyCommands(
                appUid = appUid,
                vpnServerIpv4 = vpnServerIpv4,
                tunInterfaceName = safeTunName,
                clientTunIpv4 = clientTunIpv4,
                dnsServerIpv4 = dnsServerIpv4,
                smartRfEnabled = smartRfEnabled,
                excludedUids = excludedUids,
                includedUids = includedUids,
                systemBypassUids = systemBypassUids,
                allowSecondaryVpnChaining = allowSecondaryVpnChaining,
                bypassCidrs = bypassCidrs,
                extraDirectIpv4s = extraDirectIpv4s,
                extraVpnIpv4s = extraVpnIpv4s,
                extraSecondaryVpnInterfaces = extraSecondaryVpnInterfaces,
                dnsRedirectEnabled = dnsRedirectEnabled,
                globalTtlEnabled = globalTtlEnabled,
                globalTtlValue = globalTtlValue,
                preferredPhysicalInterface = preferredPhysicalInterface,
                allowIpv6 = allowIpv6,
                blockDotTcp853 = blockDotTcp853,
            )

            val violations = SafeRootRulePlanner.validateSafety(commands)
            if (violations.isNotEmpty()) {
                val errorMsg = "Блокировка небезопасных Root-правил: ${violations.joinToString("; ")}"
                AppLogStore.error("RootMode", errorMsg)
                return@withLock Result.failure(SecurityException(errorMsg))
            }

            val t0 = System.currentTimeMillis()
            val result = runCatching {
                execOnActiveRootShell(*commands.toTypedArray())
                    ?: throw IllegalStateException("Активная Root-сессия отсутствует")
            }.getOrElse { ex ->
                AppLogStore.error("RootMode", "Exception while executing ${commands.size} root routing commands", ex)
                cleanupRulesSynchronously(safeTunName)
                return@withLock Result.failure(ex)
            }
            val elapsedMs = System.currentTimeMillis() - t0

            if (result.isSuccess) {
                _areRulesActive.value = true
                val chainLabel = if (allowSecondaryVpnChaining) " | VPN-chaining=ON" else ""
                val ttlLabel = if (globalTtlEnabled) " | TTL=${globalTtlValue.coerceIn(32, 255)}" else ""
                val dnsLabel = if (dnsRedirectEnabled) " | DNS-NAT=ON" else " | DNS-NAT=OFF"
                AppLogStore.info(
                    "RootMode",
                    "Изолированные цепочки ${SafeRootRulePlanner.CHAIN_OUTPUT} + ${SafeRootRulePlanner.CHAIN_POSTROUTING_MSS} активированы за ${elapsedMs}ms (cmds=${commands.size}, dev=$safeTunName, server=$vpnServerIpv4, dns=$dnsServerIpv4, UID=$appUid + sys=${systemBypassUids.size}, CIDRs=${bypassCidrs.size}, directIPs=${extraDirectIpv4s.size}, table=${SafeRootRulePlanner.ROUTING_TABLE_ID}$chainLabel$ttlLabel$dnsLabel)",
                )
                val diagSnap = runCatching {
                    execOnActiveRootShell(
                        "ip -4 rule show | grep -E '12600|14500|198|46000000' || true",
                        "ip -4 route show table ${SafeRootRulePlanner.ROUTING_TABLE_ID} 2>/dev/null || true",
                    )?.out?.joinToString(" ; ")?.take(600).orEmpty()
                }.getOrDefault("")
                if (diagSnap.isNotBlank()) {
                    AppLogStore.debug("RootMode", "Kernel policy verify: $diagSnap")
                }
                Result.success(Unit)
            } else {
                val errOutput = (result.err + result.out).joinToString(" | ").trim().ifBlank { "exit=${result.code}" }
                AppLogStore.error(
                    "RootMode",
                    "Сбой применения Root-правил (exit=${result.code}, elapsed=${elapsedMs}ms, cmds=${commands.size}): ${errOutput.take(1200)}. Выполняется откат.",
                )
                cleanupRulesSynchronously(safeTunName)
                needsReverify = true
                Result.failure(IllegalStateException("Не удалось применить Root-правила (exit=${result.code}): $errOutput"))
            }
        }

        if (needsReverify) {
            verifyRootNow(forceFreshProbe = true)
        }
        applyResult
    }

    /**
     * Lightweight handover route/MTU refresh using the already-open cached root shell
     * (zero Magisk toast spam, <40ms) to keep kernel TUN policy routing seamless across
     * Wi-Fi <-> Cellular and cell-tower handovers.
     */
    suspend fun refreshRoutingOnNetworkChange(
        tunInterfaceName: String = activeTunInterfaceName,
        clientTunIpv4: String = SafeRootRulePlanner.DEFAULT_CLIENT_IPV4,
        mtu: Int = 1360,
        preferredPhysicalInterface: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        rootOpLock.withLock {
            if (!_areRulesActive.value) return@withLock false
            val safeTunName = SafeRootRulePlanner.sanitizeTunName(tunInterfaceName)
            val cmds = buildList {
                addAll(
                    SafeRootRulePlanner.buildNetworkRefreshCommands(
                        tunInterfaceName = safeTunName,
                        clientTunIpv4 = clientTunIpv4,
                        mtu = mtu,
                        allowSecondaryVpnChaining = activeAllowSecondaryVpnChaining,
                        appUid = activeAppUid,
                        preferredPhysicalInterface = preferredPhysicalInterface,
                    ),
                )
                if (activeAllowSecondaryVpnChaining) {
                    addAll(
                        SafeRootRulePlanner.buildKernelSecondaryVpnDiscoveryCommands(
                            ownTunName = safeTunName,
                            hasDnsNat = activeDnsRedirectEnabled && activeRootDnsIpv4 != null,
                        ),
                    )
                }
            }
            runCatching {
                val res = execOnActiveRootShell(*cmds.toTypedArray())
                if (res != null) {
                    _isPersistentSessionAlive.value = true
                    if (res.isSuccess) {
                        val ifaceLabel = preferredPhysicalInterface?.let { ", uplink=$it" }.orEmpty()
                        AppLogStore.info("RootMode", "Маршруты $safeTunName атомарно обновлены (MTU=$mtu$ifaceLabel)")
                    }
                    res.isSuccess
                } else {
                    false
                }
            }.getOrDefault(false)
        }
    }

    /**
     * Dynamically bypasses ANY runtime-discovered secondary VPN interface (regardless of its name,
     * e.g., `noname0`, `xray_vpn`, `hiddify0`, `tun0`) using the already-open cached root shell.
     */
    fun addDynamicSecondaryVpnInterfaces(interfaceNames: Collection<String>): Int {
        if (!_areRulesActive.value || !activeAllowSecondaryVpnChaining || interfaceNames.isEmpty()) return 0
        val ownTun = activeTunInterfaceName
        val hasDnsNat = activeDnsRedirectEnabled && activeRootDnsIpv4 != null
        val newlyAdded = mutableListOf<String>()
        val cmds = mutableListOf<String>()
        for (raw in interfaceNames) {
            val safeIface = SafeRootRulePlanner.sanitizeSecondaryInterfaceName(raw, ownTun) ?: continue
            if (dynamicSecondaryVpnIfaces.size >= 64) break
            if (!dynamicSecondaryVpnIfaces.add(safeIface)) continue
            val ifaceCmds = SafeRootRulePlanner.buildDynamicSecondaryVpnBypassCommands(
                interfaceName = safeIface,
                ownTunName = ownTun,
                hasDnsNat = hasDnsNat,
            )
            if (ifaceCmds.isNotEmpty() && SafeRootRulePlanner.validateSafety(ifaceCmds).isEmpty()) {
                newlyAdded.add(safeIface)
                cmds.addAll(ifaceCmds)
            }
        }
        if (cmds.isEmpty()) return 0
        return rootOpLock.withLock {
            if (!_areRulesActive.value) return@withLock 0
            runCatching {
                val res = execOnActiveRootShell(*cmds.toTypedArray())
                if (res != null && res.isSuccess) {
                    AppLogStore.info(
                        "RootMode",
                        "Авто-обход интерфейса стороннего VPN активирован: ${newlyAdded.joinToString(", ")}",
                    )
                    newlyAdded.size
                } else {
                    0
                }
            }.getOrDefault(0)
        }
    }

    /**
     * Scans `/sys/class/net` via the cached root shell to catch ANY kernel TUN/TAP/WireGuard/PPP/L3
     * VPN interface (including Root-only VPNs that do not use Android VpnService) regardless of name.
     */
    fun syncKernelSecondaryVpnInterfaces(preferredPhysicalInterface: String? = null): Boolean {
        if (!_areRulesActive.value || !activeAllowSecondaryVpnChaining) return false
        val ownTun = activeTunInterfaceName
        val hasDnsNat = activeDnsRedirectEnabled && activeRootDnsIpv4 != null
        val cmds = SafeRootRulePlanner.buildKernelSecondaryVpnDiscoveryCommands(
            ownTunName = ownTun,
            hasDnsNat = hasDnsNat,
        ) + SafeRootRulePlanner.buildPhysicalBypassTableSyncCommands(
            ownTunName = ownTun,
            appUid = activeAppUid,
            preferredPhysicalInterface = preferredPhysicalInterface,
        ) + listOf("ip route flush cache 2>/dev/null || true")
        if (SafeRootRulePlanner.validateSafety(cmds).isNotEmpty()) return false
        return rootOpLock.withLock {
            if (!_areRulesActive.value) return@withLock false
            runCatching {
                execOnActiveRootShell(*cmds.toTypedArray())?.isSuccess == true
            }.getOrDefault(false)
        }
    }

    /**
     * Dynamically installs a `/32 RETURN` rule in `FPTN_OUTPUT` for newly DNS-resolved `.ru` / custom-direct
     * IPv4 addresses during an active Root Stealth session so browsers immediately bypass VPN on the first SYN.
     */
    fun addDynamicDirectBypassIps(ipv4s: Collection<String>): Int {
        if (!_areRulesActive.value || ipv4s.isEmpty()) return 0
        val geoIndex = activeBypassCidrIndex
        val cmds = mutableListOf<String>()
        for (rawIp in ipv4s) {
            val safeIp = SafeRootRulePlanner.sanitizeIpv4OrNull(rawIp) ?: continue
            val ipLong = CidrBlock.parseIpv4(safeIp) ?: continue
            if (geoIndex != null && geoIndex.contains(ipLong)) continue
            if (dynamicDirectBypassedIps.size >= 512) break
            if (!dynamicDirectBypassedIps.add(safeIp)) continue
            val cmd = SafeRootRulePlanner.buildDynamicDirectBypassCommand(
                ipv4 = safeIp,
                vpnServerIpv4 = activeRootServerIpv4,
                dnsServerIpv4 = activeRootDnsIpv4,
            ) ?: continue
            cmds.add(cmd)
        }
        if (cmds.isEmpty()) return 0
        return rootOpLock.withLock {
            if (!_areRulesActive.value) return@withLock 0
            runCatching {
                if (execOnActiveRootShell(*cmds.toTypedArray()) != null) cmds.size else 0
            }.getOrDefault(0)
        }
    }

    /**
     * Removes iptables chains and policy routing rules immediately (before closing TUN FD)
     * so normal traffic resumes instantly.
     */
    fun cleanupRulesOnlySynchronously(): Boolean = rootOpLock.withLock {
        activeBypassCidrIndex = null
        dynamicDirectBypassedIps.clear()
        dynamicSecondaryVpnIfaces.clear()
        val cleanupCommands = SafeRootRulePlanner.buildRulesOnlyCleanupCommands()
        val executed = runCatching {
            val active = getActiveRootShellOrNull()
            if (active != null) {
                active.newJob().add(*cleanupCommands.toTypedArray()).exec().isSuccess
            } else {
                true
            }
        }.getOrDefault(false)
        _areRulesActive.value = false
        executed
    }

    /**
     * Tears down any residual kernel TUN interface after our TUN FileDescriptor is closed.
     */
    fun cleanupTunOnlySynchronously(tunName: String = activeTunInterfaceName): Boolean = rootOpLock.withLock {
        val namesToClean = linkedSetOf(
            SafeRootRulePlanner.sanitizeTunName(tunName),
            SafeRootRulePlanner.sanitizeTunName(activeTunInterfaceName),
        )
        val cleanupCommands = namesToClean.flatMap { SafeRootRulePlanner.buildTunCleanupCommands(it) }
        runCatching {
            val active = getActiveRootShellOrNull()
            if (active != null) {
                active.newJob().add(*cleanupCommands.toTypedArray()).exec().isSuccess
            } else {
                true
            }
        }.getOrDefault(false)
    }

    /**
     * Synchronously removes all FPTN Netfilter chains, policy routing rules, and kernel TUN interface.
     */
    fun cleanupRulesSynchronously(tunName: String = activeTunInterfaceName): Boolean = rootOpLock.withLock {
        dynamicDirectBypassedIps.clear()
        dynamicSecondaryVpnIfaces.clear()
        val safeTunName = SafeRootRulePlanner.sanitizeTunName(tunName)
        val namesToClean = linkedSetOf(
            safeTunName,
            SafeRootRulePlanner.sanitizeTunName(activeTunInterfaceName),
            SafeRootRulePlanner.DEFAULT_TUN_NAME,
        )
        val cleanupCommands = SafeRootRulePlanner.buildRulesOnlyCleanupCommands() +
            namesToClean.flatMap { SafeRootRulePlanner.buildTunCleanupCommands(it) }
        val executed = runCatching {
            val active = getActiveRootShellOrNull()
            if (active != null) {
                active.newJob().add(*cleanupCommands.toTypedArray()).exec().isSuccess
            } else {
                true
            }
        }.getOrDefault(false)

        if (_areRulesActive.value || executed) {
            AppLogStore.info(
                "RootMode",
                "Синхронная очистка изолированных Root-цепочек (${SafeRootRulePlanner.CHAIN_OUTPUT}) и $safeTunName завершена",
            )
        }
        _areRulesActive.value = false
        executed
    }

    suspend fun sweepOrphanRulesOnStartup() = withContext(Dispatchers.IO) {
        val rootAvailable = detectRootAvailability()
        if (rootAvailable) {
            cleanupRulesSynchronously()
        }
    }
}
