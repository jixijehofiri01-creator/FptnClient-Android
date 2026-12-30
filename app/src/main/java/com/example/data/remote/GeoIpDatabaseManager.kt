package com.example.data.remote

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.core.logging.AppLogStore
import com.example.domain.model.BypassRegion
import com.example.domain.routing.CidrAggregator
import com.example.domain.routing.CidrBlock
import com.example.domain.routing.SmartRfRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class GeoIpRegionMeta(
    val region: BypassRegion,
    val cidrCount: Int = 0,
    val updatedAtMillis: Long = 0L,
    val sourceLabel: String = "",
    val isBuiltInFallback: Boolean = true,
)

@Immutable
data class GeoIpDatabaseUiState(
    val regions: Map<BypassRegion, GeoIpRegionMeta> = emptyMap(),
    val isUpdating: Boolean = false,
    val lastError: String? = null,
    val learnedDirectIpCount: Int = 0,
) {
    fun metaFor(region: BypassRegion): GeoIpRegionMeta {
        return regions[region] ?: GeoIpRegionMeta(
            region = region,
            cidrCount = SmartRfRouter.exactCidrCountForRegion(region),
            updatedAtMillis = 0L,
            sourceLabel = "Встроенная база",
            isBuiltInFallback = true,
        )
    }
}

/**
 * Real auto-updating GeoIP IPv4 database manager + persistent learned-direct IPv4 cache.
 *
 * Features:
 * - Downloads fresh aggregated country IPv4 CIDR zones (RU, CN, IR, VN) from reliable open-source
 *   plain-text mirrors (`ipdeny.com` -> `herrbischoff/country-ip-blocks` -> `ebrasha/cidr-ip-ranges-by-country`).
 * - Strips Telegram DC ranges & reserved blocks, performs exact lossless CIDR aggregation, writes
 *   atomically to `filesDir/geoip/{cc}.cidr`, and installs immediately into [SmartRfRouter] for
 *   O(log N) binary-search matching + optimal kernel route budgeting.
 * - Automatically refreshes stale regional databases in the background according to the user's
 *   interval (`3 / 7 / 14 / 30` days), rate-limited so it never wastes battery or bandwidth.
 * - Persists session-learned `.ru` / custom-direct CDN IPv4 addresses (`learned_direct_ips.json`,
 *   14-day TTL, max 384 IPs) so Standard VPN mode excludes discovered CDN IPs from packet #1 on
 *   subsequent connects/reconnects.
 */
object GeoIpDatabaseManager {

    private const val DIR_NAME = "geoip"
    private const val META_FILE = "geoip_meta.json"
    private const val LEARNED_IPS_FILE = "learned_direct_ips.json"
    private const val MAX_LEARNED_IPS = 384
    private const val LEARNED_IP_TTL_MS = 14L * 24L * 60L * 60L * 1000L
    private const val MIN_AUTO_CHECK_COOLDOWN_MS = 30L * 60L * 1000L // Never retry auto-check faster than 30 min

    private val initialized = AtomicBoolean(false)
    private val updateMutex = Mutex()
    private val learnedIpsLock = Any()

    @Volatile
    private var lastAutoCheckAttemptMs: Long = 0L

    private val learnedIpsMap = LinkedHashMap<String, Long>()

    private val _state = MutableStateFlow(GeoIpDatabaseUiState())
    val state: StateFlow<GeoIpDatabaseUiState> = _state.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun countryCodeFor(region: BypassRegion): String? = when (region) {
        BypassRegion.RUSSIA -> "ru"
        BypassRegion.CHINA -> "cn"
        BypassRegion.IRAN -> "ir"
        BypassRegion.VIETNAM -> "vn"
        BypassRegion.NONE -> null
    }

    private fun minimumValidCidrsFor(region: BypassRegion): Int = when (region) {
        BypassRegion.RUSSIA -> 200
        BypassRegion.CHINA -> 100
        BypassRegion.IRAN -> 40
        BypassRegion.VIETNAM -> 25
        BypassRegion.NONE -> Int.MAX_VALUE
    }

    private fun mirrorUrlsFor(countryCode: String): List<Pair<String, String>> = listOf(
        "ipdeny.com" to "https://www.ipdeny.com/ipblocks/data/aggregated/$countryCode-aggregated.zone",
        "GitHub (country-ip-blocks)" to "https://raw.githubusercontent.com/herrbischoff/country-ip-blocks/master/ipv4/$countryCode.cidr",
        "GitHub (cidr-ip-ranges)" to "https://raw.githubusercontent.com/ebrasha/cidr-ip-ranges-by-country/master/CIDR/$countryCode-ipv4-Merged.txt",
    )

    /**
     * Loads cached GeoIP databases and persisted learned-direct IPv4s from disk into [SmartRfRouter].
     * Safe and fast to call on startup (idempotent).
     */
    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val dir = geoIpDir(context)
        val metaMap = readMetaFile(File(dir, META_FILE))
        val loadedRegions = LinkedHashMap<BypassRegion, GeoIpRegionMeta>()

        for (region in BypassRegion.entries) {
            val cc = countryCodeFor(region) ?: continue
            val cidrFile = File(dir, "$cc.cidr")
            val storedMeta = metaMap[region]
            var loadedDynamic = false
            if (cidrFile.exists() && cidrFile.length() in 64L..4_000_000L) {
                val parsed = runCatching { CidrAggregator.parseCidrText(cidrFile.readText()) }.getOrDefault(emptyList())
                if (parsed.size >= minimumValidCidrsFor(region)) {
                    SmartRfRouter.installDynamicRegionCidrs(region, parsed)
                    loadedRegions[region] = GeoIpRegionMeta(
                        region = region,
                        cidrCount = SmartRfRouter.exactCidrCountForRegion(region),
                        updatedAtMillis = storedMeta?.updatedAtMillis ?: cidrFile.lastModified(),
                        sourceLabel = storedMeta?.sourceLabel?.ifBlank { "Локальный кэш GeoIP" } ?: "Локальный кэш GeoIP",
                        isBuiltInFallback = false,
                    )
                    loadedDynamic = true
                }
            }
            if (!loadedDynamic) {
                loadedRegions[region] = GeoIpRegionMeta(
                    region = region,
                    cidrCount = SmartRfRouter.exactCidrCountForRegion(region),
                    updatedAtMillis = 0L,
                    sourceLabel = "Встроенная база",
                    isBuiltInFallback = true,
                )
            }
        }

        loadLearnedIpsFromDisk(context)
        _state.value = GeoIpDatabaseUiState(
            regions = loadedRegions,
            isUpdating = false,
            lastError = null,
            learnedDirectIpCount = synchronized(learnedIpsLock) { learnedIpsMap.size },
        )
    }

    /**
     * Returns true if [region] needs an automatic GeoIP refresh based on [intervalDays].
     */
    fun isUpdateDue(region: BypassRegion, intervalDays: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (countryCodeFor(region) == null) return false
        val safeDays = intervalDays.coerceIn(1, 90)
        val meta = _state.value.regions[region]
        if (meta == null || meta.isBuiltInFallback || meta.updatedAtMillis <= 0L) return true
        val maxAgeMs = safeDays * 24L * 60L * 60L * 1000L
        return (nowMillis - meta.updatedAtMillis) >= maxAgeMs
    }

    /** All supported bypass countries whose GeoIP databases are kept fresh automatically. */
    val allSupportedRegions: List<BypassRegion> = listOf(
        BypassRegion.RUSSIA,
        BypassRegion.CHINA,
        BypassRegion.IRAN,
        BypassRegion.VIETNAM,
    )

    /**
     * Checks ALL 4 bypass countries (RU, CN, IR, VN) and refreshes any stale regional databases
     * in the background if [autoUpdateEnabled] is true.
     */
    suspend fun autoUpdateIfDue(
        context: Context,
        activeRegion: BypassRegion,
        autoUpdateEnabled: Boolean,
        intervalDays: Int,
    ): Boolean {
        initialize(context)
        if (!autoUpdateEnabled) return false

        val now = System.currentTimeMillis()
        // Prioritize activeRegion first, then cover all remaining bypass countries (RU, CN, IR, VN)
        val regionsToCheck = buildList {
            if (countryCodeFor(activeRegion) != null) add(activeRegion)
            for (r in allSupportedRegions) {
                if (r !in this) add(r)
            }
        }
        val staleRegions = regionsToCheck.filter { isUpdateDue(it, intervalDays, now) }
        if (staleRegions.isEmpty()) return false

        if (now - lastAutoCheckAttemptMs < MIN_AUTO_CHECK_COOLDOWN_MS) {
            return false
        }
        lastAutoCheckAttemptMs = now

        var anyUpdated = false
        for (region in staleRegions) {
            val res = refreshRegionNow(context = context, region = region, isAutomatic = true)
            if (res.isSuccess) {
                anyUpdated = true
            }
        }
        return anyUpdated
    }

    /**
     * Refreshes GeoIP CIDR databases for ALL 4 bypass countries (RU, CN, IR, VN) in sequence,
     * starting with [priorityRegion] if specified.
     */
    suspend fun refreshAllRegionsNow(
        context: Context,
        priorityRegion: BypassRegion = BypassRegion.RUSSIA,
        isAutomatic: Boolean = false,
    ): Map<BypassRegion, Result<GeoIpRegionMeta>> {
        initialize(context)
        val ordered = buildList {
            if (countryCodeFor(priorityRegion) != null) add(priorityRegion)
            for (r in allSupportedRegions) {
                if (r !in this) add(r)
            }
        }
        val results = LinkedHashMap<BypassRegion, Result<GeoIpRegionMeta>>()
        for (region in ordered) {
            results[region] = refreshRegionNow(
                context = context,
                region = region,
                isAutomatic = isAutomatic,
            )
        }
        return results
    }

    /**
     * Downloads, validates, aggregates, persists, and hot-activates the latest GeoIP CIDR list for [region].
     */
    suspend fun refreshRegionNow(
        context: Context,
        region: BypassRegion,
        isAutomatic: Boolean = false,
    ): Result<GeoIpRegionMeta> = withContext(Dispatchers.IO) {
        initialize(context)
        val cc = countryCodeFor(region)
            ?: return@withContext Result.failure(IllegalArgumentException("Для региона «${region.title}» база GeoIP не требуется"))

        updateMutex.withLock {
            _state.value = _state.value.copy(isUpdating = true, lastError = null)
            try {
                val minRequired = minimumValidCidrsFor(region)
                var lastFailureMsg = "Зеркала GeoIP недоступны"

                for ((sourceLabel, url) in mirrorUrlsFor(cc)) {
                    val fetchedText = runCatching {
                        val request = Request.Builder()
                            .url(url)
                            .header("User-Agent", "FPTN-Android/GeoIP-Updater")
                            .get()
                            .build()
                        httpClient.newCall(request).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                lastFailureMsg = "$sourceLabel: HTTP ${resp.code}"
                                null
                            } else {
                                val body = resp.body ?: return@use null
                                val declaredLen = body.contentLength()
                                if (declaredLen > 4_000_000L) {
                                    lastFailureMsg = "$sourceLabel: ответ превышает лимит 4 МБ"
                                    return@use null
                                }
                                val out = java.io.ByteArrayOutputStream()
                                val buf = ByteArray(8192)
                                var total = 0L
                                var overflow = false
                                body.byteStream().use { input ->
                                    while (true) {
                                        val read = input.read(buf)
                                        if (read <= 0) break
                                        total += read
                                        if (total > 4_000_000L) {
                                            overflow = true
                                            break
                                        }
                                        out.write(buf, 0, read)
                                    }
                                }
                                if (overflow) {
                                    lastFailureMsg = "$sourceLabel: ответ превышает лимит 4 МБ"
                                    null
                                } else {
                                    out.toString(Charsets.UTF_8.name())
                                }
                            }
                        }
                    }.onFailure { ex ->
                        lastFailureMsg = "$sourceLabel: ${ex.message ?: ex.javaClass.simpleName}"
                    }.getOrNull() ?: continue

                    val parsed = CidrAggregator.parseCidrText(fetchedText)
                    if (parsed.size < minRequired) {
                        lastFailureMsg = "$sourceLabel: получено слишком мало подсетей (${parsed.size})"
                        continue
                    }

                    // Exact lossless aggregation + strict Telegram DC / reserved exclusion!
                    val cleanAggregated = CidrAggregator.subtractAndAggregate(
                        source = parsed + SmartRfRouter.builtInCidrsForRegion(region),
                        excluded = SmartRfRouter.telegramDcCidrs + SmartRfRouter.officialReservedIpv4Cidrs,
                    )
                    if (cleanAggregated.size < minRequired) {
                        lastFailureMsg = "$sourceLabel: ошибка агрегации (${cleanAggregated.size})"
                        continue
                    }

                    // Persist atomically to disk
                    val dir = geoIpDir(context)
                    val targetFile = File(dir, "$cc.cidr")
                    val tmpFile = File(dir, "$cc.cidr.tmp")
                    tmpFile.writeText(cleanAggregated.joinToString("\n") { it.toCidrString() })
                    if (!tmpFile.renameTo(targetFile)) {
                        targetFile.writeText(tmpFile.readText())
                        tmpFile.delete()
                    }

                    // Hot-install into SmartRfRouter (rebuilds O(log N) CidrIndex atomically)
                    SmartRfRouter.installDynamicRegionCidrs(region, cleanAggregated)

                    val now = System.currentTimeMillis()
                    val newMeta = GeoIpRegionMeta(
                        region = region,
                        cidrCount = SmartRfRouter.exactCidrCountForRegion(region),
                        updatedAtMillis = now,
                        sourceLabel = sourceLabel,
                        isBuiltInFallback = false,
                    )
                    val updatedRegions = _state.value.regions.toMutableMap().apply {
                        put(region, newMeta)
                    }
                    writeMetaFile(File(dir, META_FILE), updatedRegions)
                    _state.value = _state.value.copy(
                        regions = updatedRegions,
                        isUpdating = false,
                        lastError = null,
                    )

                    val modeTag = if (isAutomatic) "Автообновление" else "Обновление"
                    AppLogStore.info(
                        "GeoIP",
                        "$modeTag базы ${region.title} завершено: ${newMeta.cidrCount} точных IPv4-подсетей (источник: $sourceLabel)",
                    )
                    return@withLock Result.success(newMeta)
                }

                _state.value = _state.value.copy(isUpdating = false, lastError = lastFailureMsg)
                AppLogStore.warn("GeoIP", "Не удалось обновить базу ${region.title}: $lastFailureMsg")
                Result.failure(IllegalStateException(lastFailureMsg))
            } catch (e: Exception) {
                val msg = e.message ?: "Ошибка обновления GeoIP"
                _state.value = _state.value.copy(isUpdating = false, lastError = msg)
                Result.failure(e)
            }
        }
    }

    /**
     * Returns all non-expired session-learned direct bypass IPv4s (excluding Telegram DCs).
     */
    fun getLearnedDirectIps(context: Context): Set<String> {
        initialize(context)
        val now = System.currentTimeMillis()
        synchronized(learnedIpsLock) {
            learnedIpsMap.entries.removeIf { (_, ts) -> (now - ts) > LEARNED_IP_TTL_MS }
            return learnedIpsMap.keys.toSet()
        }
    }

    /**
     * Records newly discovered direct-bypass IPv4s (from Live Split-DNS or TLS SNI sniffing)
     * and persists them cleanly to disk so Standard VPN mode excludes them on connect/reconnect.
     */
    fun recordLearnedDirectIps(context: Context, ipv4s: Collection<String>) {
        if (ipv4s.isEmpty()) return
        initialize(context)
        val now = System.currentTimeMillis()
        var changed = false
        val snapshot: Map<String, Long>
        synchronized(learnedIpsLock) {
            for (raw in ipv4s) {
                val ipLong = CidrBlock.parseIpv4(raw) ?: continue
                if (SmartRfRouter.isTelegramIpv4Long(ipLong)) continue
                if (SmartRfRouter.isLocalOrReservedIpv4Long(ipLong)) continue
                val existing = learnedIpsMap[raw]
                // Refresh timestamp only if new or > 1 hour old to minimize disk writes
                if (existing == null || (now - existing) > 3_600_000L) {
                    learnedIpsMap.remove(raw)
                    learnedIpsMap[raw] = now
                    changed = true
                }
            }
            while (learnedIpsMap.size > MAX_LEARNED_IPS) {
                val oldestKey = learnedIpsMap.entries.firstOrNull()?.key ?: break
                learnedIpsMap.remove(oldestKey)
                changed = true
            }
            snapshot = if (changed) LinkedHashMap(learnedIpsMap) else emptyMap()
        }
        if (changed) {
            _state.value = _state.value.copy(learnedDirectIpCount = snapshot.size)
            runCatching { persistLearnedIpsToDisk(context, snapshot) }
        }
    }

    private fun geoIpDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun readMetaFile(file: File): Map<BypassRegion, GeoIpRegionMeta> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            val map = LinkedHashMap<BypassRegion, GeoIpRegionMeta>()
            for (region in BypassRegion.entries) {
                val obj = root.optJSONObject(region.name) ?: continue
                map[region] = GeoIpRegionMeta(
                    region = region,
                    cidrCount = obj.optInt("cidr_count", 0),
                    updatedAtMillis = obj.optLong("updated_at_ms", 0L),
                    sourceLabel = obj.optString("source", ""),
                    isBuiltInFallback = false,
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun writeMetaFile(file: File, regions: Map<BypassRegion, GeoIpRegionMeta>) {
        runCatching {
            val root = JSONObject()
            for ((region, meta) in regions) {
                if (meta.isBuiltInFallback) continue
                root.put(
                    region.name,
                    JSONObject().apply {
                        put("cidr_count", meta.cidrCount)
                        put("updated_at_ms", meta.updatedAtMillis)
                        put("source", meta.sourceLabel)
                    },
                )
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    private fun loadLearnedIpsFromDisk(context: Context) {
        val file = File(geoIpDir(context), LEARNED_IPS_FILE)
        if (!file.exists()) return
        val now = System.currentTimeMillis()
        runCatching {
            val arr = JSONArray(file.readText())
            synchronized(learnedIpsLock) {
                learnedIpsMap.clear()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val ip = item.optString("ip", "").trim()
                    val ts = item.optLong("ts", 0L)
                    if (ip.isEmpty() || (now - ts) > LEARNED_IP_TTL_MS) continue
                    val ipLong = CidrBlock.parseIpv4(ip) ?: continue
                    if (SmartRfRouter.isTelegramIpv4Long(ipLong)) continue
                    learnedIpsMap[ip] = ts
                    if (learnedIpsMap.size >= MAX_LEARNED_IPS) break
                }
            }
        }
    }

    private fun persistLearnedIpsToDisk(context: Context, snapshot: Map<String, Long>) {
        val dir = geoIpDir(context)
        val file = File(dir, LEARNED_IPS_FILE)
        val arr = JSONArray()
        for ((ip, ts) in snapshot) {
            arr.put(
                JSONObject().apply {
                    put("ip", ip)
                    put("ts", ts)
                },
            )
        }
        val tmp = File(dir, "$LEARNED_IPS_FILE.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }
}
