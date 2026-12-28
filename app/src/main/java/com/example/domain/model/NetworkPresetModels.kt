package com.example.domain.model

import androidx.compose.runtime.Immutable
import com.example.domain.vpn.WatchdogSensitivity

enum class NetworkPresetTrigger(val title: String) {
    MANUAL("Вручную"),
    MOBILE("Мобильная сеть"),
    WEAK_2G("Слабая сеть / 2G"),
    WIFI("Wi-Fi"),
}

/** User-locked parameters preserved when auto-presets or network switches apply. */
enum class ManualOverrideKey(
    val title: String,
    val autoDescription: String,
    val category: String,
) {
    SERVER(
        title = "Сервер подключения",
        autoDescription = "Автовыбор сервера по минимальному пингу",
        category = "Подключение",
    ),
    PRESET(
        title = "Пресет сети",
        autoDescription = "Автоподбор пресета под Wi-Fi или 4G/5G",
        category = "Подключение",
    ),
    DNS(
        title = "DNS и Smart DNS",
        autoDescription = "Стандартный DNS сервера FPTN",
        category = "DNS и сеть",
    ),
    BYPASS_METHOD(
        title = "Метод обхода и TLS",
        autoDescription = "SNI / Reality из активного пресета",
        category = "Обход блокировок",
    ),
    CUSTOM_SNI(
        title = "SNI-домен",
        autoDescription = "Автоматический SNI пресета или региона",
        category = "Обход блокировок",
    ),
    SLIDING_TUNNEL(
        title = "Скользящий туннель",
        autoDescription = "Режим туннеля из активного пресета",
        category = "Обход блокировок",
    ),
    TUN_MTU(
        title = "MTU туннеля",
        autoDescription = "1400 байт (1360 на 4G/5G)",
        category = "DNS и сеть",
    ),
    WATCHDOG(
        title = "Стабильность подключения",
        autoDescription = "Автоматическая проверка и восстановление туннеля",
        category = "Стабильность",
    ),
    RECONNECT(
        title = "Переподключение",
        autoDescription = "Автовосстановление при обрыве и смене сети",
        category = "Стабильность",
    ),
    ROUTING_REGION(
        title = "Регион обхода",
        autoDescription = "Россия (.ru / .рф / .su) напрямую, Telegram в VPN",
        category = "Маршрутизация",
    ),
}

/** Modular quick-action tiles displayed on the Home screen. */
enum class HomeQuickTileId(
    val title: String,
    val description: String,
    val requiresRoot: Boolean = false,
    val liveEditableWhenConnected: Boolean = true,
) {
    PRESET("Пресет сети", "Профиль под Wi-Fi, 4G/5G или ТСПУ"),
    SLIDING_TUNNEL("Скользящий туннель", "Одиночный / Двойной / Тройной"),
    BYPASS_METHOD("Метод обхода и SNI", "Обфускация / SNI / Reality"),
    SMART_DNS("DNS / Smart DNS", "Авто / Smart DNS / AdGuard / IPv4"),
    STALL_WATCHDOG(
        "Стабильность подключения",
        "Автовосстановление при обрыве или зависании",
        liveEditableWhenConnected = true,
    ),
    MTU("Размер MTU", "1400 / 1360 / 1280 / 1500"),
    ROOT_STEALTH("Root-режим", "Системный TUN без значка VPN", requiresRoot = true),
    SMART_RF("Обход РФ", "РФ-подсети напрямую, Telegram в VPN"),
    AUTO_SWITCH_PRESET("Авто-пресет", "Смена профиля при переходе Wi-Fi ↔ 4G/5G"),
    SPLIT_APPS("Приложения", "Раздельное туннелирование"),
    HAPTICS(
        "Виброотклик",
        "Тактильная отдача интерфейса",
        liveEditableWhenConnected = true,
    ),
    LOGS(
        "Журнал",
        "Просмотр логов подключения",
        liveEditableWhenConnected = true,
    ),
    BYPASS_REGION(
        "Регион обхода",
        "Выбор региона маршрутизации",
        liveEditableWhenConnected = true,
    ),
    MANUAL_OVERRIDES(
        "Ручные фиксации",
        "Закреплённые параметры и сброс на авто",
        liveEditableWhenConnected = true,
    ),
    AUTO_FAILOVER(
        "Авто-резерв и SNI",
        "Смена сервера и SNI при сбое",
        liveEditableWhenConnected = true,
    ),
    VPN_HOTSPOT(
        "Раздача VPN (Hotspot)",
        "Точка доступа, TTL 64 и Wi-Fi Повторитель",
        requiresRoot = false,
        liveEditableWhenConnected = true,
    ),
    SERVER_ROUTING(
        "Серверы по доменам",
        "Раздельное туннелирование по серверам",
        liveEditableWhenConnected = true,
    ),
    KILL_SWITCH(
        "Kill Switch",
        "Блокировка утечек при обрыве VPN",
        liveEditableWhenConnected = true,
    ),
    KEEP_ALIVE(
        "Работа в фоне",
        "Не отключать при смахивании приложения",
        liveEditableWhenConnected = true,
    ),
    SPEED_GRAPH(
        "График скорости",
        "Полоса трафика на главном экране",
        liveEditableWhenConnected = true,
    ),
    ADBLOCK_DNS(
        "Блокировка рекламы",
        "Быстрое переключение AdGuard DNS",
        liveEditableWhenConnected = true,
    ),
    AUTO_SERVER(
        "Автовыбор сервера",
        "Переключение на самый быстрый узел",
        liveEditableWhenConnected = true,
    ),
    IPV6_TUNNEL(
        "IPv6 в туннеле",
        "Пропускать или блокировать IPv6",
        liveEditableWhenConnected = true,
    ),
    WEATHER_EFFECT(
        "Погода на фоне",
        "Авто по геолокации или выключить",
        liveEditableWhenConnected = true,
    ),
    SOLAR_GLASS(
        "Стекло и время суток",
        "Мягкое стекло и оттенок времени суток",
        liveEditableWhenConnected = true,
    ),
}

/** Reusable network profile overriding selected tunnel, bypass, DNS, and stability blocks. */
@Immutable
data class NetworkPreset(
    val id: String,
    val name: String,
    val trigger: NetworkPresetTrigger = NetworkPresetTrigger.MANUAL,
    // Per-block toggle: false keeps the user's current value unchanged.
    val overrideBypass: Boolean = true,
    val bypassMethod: BypassMethod = BypassMethod.SNI_REALITY,
    val sniSpoofingMode: SniSpoofingMode = SniSpoofingMode.SNI,
    val customSni: String = VpnSettings.DEFAULT_SNI_DOMAIN,
    /**
     * Automatically rotates SNI once per calendar day based on the active [BypassRegion]
     * whenever this preset is active (unless the user manually locked [ManualOverrideKey.CUSTOM_SNI]).
     */
    val autoRotateSniDaily: Boolean = true,
    val overrideSlidingTunnel: Boolean = true,
    val slidingTunnelMode: SlidingTunnelMode = SlidingTunnelMode.ROLLING_TUNNEL,
    val dnsModeOverride: DnsMode? = null,
    val enableCustomDnsUrl: Boolean = false,
    val customDnsUrl: String = "",
    val dnsPrimaryOverride: String = "",
    val dnsSecondaryOverride: String = "",
    val overrideWatchdog: Boolean = true,
    val enableStallWatchdog: Boolean = true,
    val watchdogSensitivity: WatchdogSensitivity? = null,
    val watchdogProbeSec: Int = 10,
    val watchdogStallSec: Int = 24,
    val watchdogCooldownSec: Int = 35,
    val overrideReconnect: Boolean = true,
    val reconnectOnFailure: Boolean = true,
    val reconnectOnNetworkChange: Boolean = true,
    val maxReconnectAttempts: Int = 15,
    val reconnectDelaySec: Int = 2,
    val handshakeTimeoutSec: Int = 8,
    val wsOpenTimeoutSec: Int = 15,
    val keepaliveIntervalSecOverride: Int? = null,
    val networkSwitchDebounceSecOverride: Int? = null,
    val autoRotateSniOnFail: Boolean? = null,
    val autoFailoverServer: Boolean? = null,
    val overrideMtu: Boolean = true,
    val tunMtu: Int = 1400,
    val smartRfRouting: Boolean = true,
    val smartRfRoutingOverride: Boolean? = null,
    val bypassRegionOverride: BypassRegion? = null,
    val splitTunnelModeOverride: SplitTunnelMode? = null,
    val autoPingIntervalSecOverride: Int? = null,
    val serverSortOrderOverride: ServerSortOrder? = null,
    val allowIpv6Override: Boolean? = null,
    val useRootModeOverride: Boolean? = null,
    // null = keep current server; -1L = auto best ping; >0L = specific server ID.
    val preferredServerId: Long? = null,
    val forceOverrideManualLocks: Boolean = false,
    val isBuiltIn: Boolean = false,
) {
    fun effectiveDnsModeOverride(): DnsMode? =
        dnsModeOverride ?: if (enableCustomDnsUrl) DnsMode.SMART_DNS_DOH else null
}

/**
 * Deterministic daily regional SNI rotator for [NetworkPreset].
 * Picks a fresh region-appropriate SNI domain once per calendar day per preset + device seed,
 * guaranteed not to repeat yesterday's SNI when the pool has >= 2 domains.
 */
object DailySniRotator {
    const val MILLIS_PER_DAY: Long = 86_400_000L

    fun currentEpochDay(nowMillis: Long = System.currentTimeMillis()): Long = nowMillis / MILLIS_PER_DAY

    fun resolveForPreset(
        preset: NetworkPreset,
        region: BypassRegion,
        catalog: List<String> = emptyList(),
        epochDay: Long = currentEpochDay(),
        deviceSalt: Long = 0L,
    ): String {
        val effectiveRegion = preset.bypassRegionOverride ?: region
        val pool = buildRegionPool(effectiveRegion, catalog)
        if (pool.isEmpty()) return preset.customSni.trim().ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
        if (pool.size == 1) return pool[0]

        val baseSalt = preset.id.hashCode().toLong() * 31L xor deviceSalt
        val todayIdx = positiveMod(mixHash(baseSalt, epochDay), pool.size)
        val yesterdayIdx = positiveMod(mixHash(baseSalt, epochDay - 1L), pool.size)
        val finalIdx = if (todayIdx == yesterdayIdx) (todayIdx + 1) % pool.size else todayIdx
        return pool[finalIdx]
    }

    /**
     * Global 24-hour regional SNI rotation independent of any specific preset.
     * Guarantees a fresh SNI distinct from [currentSni] whenever the regional pool has >= 2 domains.
     */
    fun resolveGlobalDaily(
        region: BypassRegion,
        catalog: List<String> = emptyList(),
        epochDay: Long = currentEpochDay(),
        deviceSalt: Long = 0L,
        currentSni: String? = null,
    ): String {
        val pool = buildRegionPool(region, catalog)
        if (pool.isEmpty()) {
            return currentSni?.trim()?.ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
                ?: VpnSettings.DEFAULT_SNI_DOMAIN
        }
        if (pool.size == 1) return pool[0]

        val baseSalt = region.name.hashCode().toLong() * 131L xor deviceSalt xor 0x243F6A8885A308D3L
        val todayIdx = positiveMod(mixHash(baseSalt, epochDay), pool.size)
        val yesterdayIdx = positiveMod(mixHash(baseSalt, epochDay - 1L), pool.size)
        var finalIdx = if (todayIdx == yesterdayIdx) (todayIdx + 1) % pool.size else todayIdx
        val cur = currentSni?.trim()?.lowercase()
        if (!cur.isNullOrEmpty() && pool[finalIdx].equals(cur, ignoreCase = true)) {
            finalIdx = (finalIdx + 1) % pool.size
        }
        return pool[finalIdx]
    }

    /** Picks a fresh regional SNI different from [currentSni] for immediate user-triggered rotation. */
    fun pickNextDistinctSni(
        region: BypassRegion,
        catalog: List<String> = emptyList(),
        currentSni: String?,
        salt: Long = System.nanoTime(),
    ): String {
        val pool = buildRegionPool(region, catalog)
        if (pool.isEmpty()) {
            return currentSni?.trim()?.ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN }
                ?: VpnSettings.DEFAULT_SNI_DOMAIN
        }
        if (pool.size == 1) return pool[0]
        val cur = currentSni?.trim()?.lowercase()
        val idx = positiveMod(mixHash(salt, currentEpochDay()), pool.size)
        return if (!cur.isNullOrEmpty() && pool[idx].equals(cur, ignoreCase = true)) {
            pool[(idx + 1) % pool.size]
        } else {
            pool[idx]
        }
    }

    private fun buildRegionPool(region: BypassRegion, catalog: List<String>): List<String> {
        val ordered = linkedSetOf<String>()
        region.recommendedSnis.forEach { raw ->
            val clean = raw.trim().lowercase()
            if (clean.contains('.') && !clean.contains(' ')) ordered.add(clean)
        }
        // Only pull additional entries from the full catalog when region has a small pool
        if (ordered.size < 16) {
            catalog.forEach { raw ->
                val clean = raw.trim().lowercase()
                if (clean.contains('.') && !clean.contains(' ')) ordered.add(clean)
                if (ordered.size >= 48) return@forEach
            }
        }
        return ordered.toList()
    }

    private fun mixHash(salt: Long, day: Long): Long {
        var x = salt xor (day * -7046029254386353131L)
        x = (x xor (x ushr 30)) * -4658895280553007687L
        x = (x xor (x ushr 27)) * -7723592293110705685L
        return x xor (x ushr 31)
    }

    private fun positiveMod(value: Long, mod: Int): Int {
        val r = (value % mod.toLong()).toInt()
        return if (r < 0) r + mod else r
    }
}
