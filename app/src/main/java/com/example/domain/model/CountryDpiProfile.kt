package com.example.domain.model

/**
 * Curated regional anti-DPI bypass presets modeled on real-world Xray-core / v2rayNG / Happ
 * field strategies and mapped directly to FPTN's native BoringSSL engine.
 *
 * Each preset coordinates four parameters that must work together against a specific censor:
 * - [bypassMethod] + [sniSpoofingMode] (uTLS Reality fingerprint vs TLS obfuscation)
 * - [slidingTunnelMode] (rolling multi-channel session rotation against long-flow throttling)
 * - [recommendedMtu] (avoids PPPoE / mobile IPv6 fragmentation signatures)
 * - [curatedSnis] (high-survival TLS 1.3 domains accepted by that region's ISP / DPI)
 */
data class CountryDpiProfile(
    val id: String,
    val flagEmoji: String,
    val titleRu: String,
    val titleEn: String,
    val dpiBadgeRu: String,
    val dpiBadgeEn: String,
    val descriptionRu: String,
    val descriptionEn: String,
    val bypassMethod: BypassMethod,
    val sniSpoofingMode: SniSpoofingMode,
    val slidingTunnelMode: SlidingTunnelMode,
    val recommendedMtu: Int,
    val bypassRegion: BypassRegion?,
    val curatedSnis: List<String>,
) {
    val primarySni: String
        get() = curatedSnis.firstOrNull() ?: VpnSettings.DEFAULT_SNI_DOMAIN

    companion object {
        val ALL: List<CountryDpiProfile> = listOf(
            CountryDpiProfile(
                id = "russia_tspu",
                flagEmoji = "🇷🇺",
                titleRu = "Россия",
                titleEn = "Russia",
                dpiBadgeRu = "ТСПУ / Мобильные",
                dpiBadgeEn = "TSPU / Mobile",
                descriptionRu = "ТСПУ замедляет долгие TLS-сессии и режет иностранные SNI в мобильных сетях. Двойной скользящий туннель + отпечаток Яндекс Браузера и российские SNI обходят фильтрацию.",
                descriptionEn = "TSPU throttles long TLS streams and filters foreign SNIs on mobile carriers. Dual rolling tunnel + Yandex Reality fingerprint and domestic SNIs sustain full throughput.",
                bypassMethod = BypassMethod.SNI_REALITY,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_YANDEX_26_4,
                slidingTunnelMode = SlidingTunnelMode.DUAL_TUNNEL,
                recommendedMtu = 1380,
                bypassRegion = BypassRegion.RUSSIA,
                curatedSnis = listOf(
                    "ads.x5.ru",
                    "ya.ru",
                    "vk.com",
                    "ozon.ru",
                    "gosuslugi.ru",
                    "sberbank.ru",
                    "wildberries.ru",
                    "dzen.ru",
                    "tbank.ru",
                    "mts.ru",
                    "avito.ru",
                    "rbc.ru",
                    "kinopoisk.ru",
                ),
            ),
            CountryDpiProfile(
                id = "china_gfw",
                flagEmoji = "🇨🇳",
                titleRu = "Китай",
                titleEn = "China",
                dpiBadgeRu = "GFW / Active Probe",
                dpiBadgeEn = "GFW / Active Probe",
                descriptionRu = "GFW проверяет TLS-отпечатки (JA3/JA4), применяет активное зондирование и троттлинг China Telecom/Unicom/CMCC. Включает Chrome 149 Reality, двойной канал, MTU 1360 и устойчивые локальные CN/Bing/Aliyun SNI.",
                descriptionEn = "GFW enforces JA3/JA4 TLS fingerprinting, active probing, and long-flow QoS throttling on CT/CU/CMCC. Applies Chrome 149 Reality, dual rolling channels, MTU 1360, and resilient domestic CN/Bing/Aliyun SNIs.",
                bypassMethod = BypassMethod.SNI_REALITY,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_CHROME_149,
                slidingTunnelMode = SlidingTunnelMode.DUAL_TUNNEL,
                recommendedMtu = 1360,
                bypassRegion = BypassRegion.CHINA,
                curatedSnis = listOf(
                    "cn.bing.com",
                    "mirrors.tuna.tsinghua.edu.cn",
                    "www.aliyun.com",
                    "res.wx.qq.com",
                    "www.bilibili.com",
                    "www.baidu.com",
                    "www.jd.com",
                    "www.zhihu.com",
                    "www.huawei.com",
                    "www.mi.com",
                    "www.163.com",
                    "www.tencent.com",
                    "www.bing.com",
                ),
            ),
            CountryDpiProfile(
                id = "iran_filternet",
                flagEmoji = "🇮🇷",
                titleRu = "Иран",
                titleEn = "Iran",
                dpiBadgeRu = "Filternet / NIN",
                dpiBadgeEn = "Filternet / NIN",
                descriptionRu = "Filternet/NIN жёстко фильтрует ClientHello и рвёт соединения у MCI/Irancell/Shatel. Включает TLS-обфускацию, тройной скользящий туннель, компактный MTU 1320 и проверенные белые домены NIN (.ir).",
                descriptionEn = "Filternet/NIN inspects ClientHello tightly and drops flows on MCI/Irancell/Shatel. Applies TLS obfuscation, triple rolling tunnel, compact MTU 1320, and verified NIN-whitelisted .ir domestic SNIs.",
                bypassMethod = BypassMethod.TLS_OBFUSCATION,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_CHROME_149,
                slidingTunnelMode = SlidingTunnelMode.TRIPLE_TUNNEL,
                recommendedMtu = 1320,
                bypassRegion = BypassRegion.IRAN,
                curatedSnis = listOf(
                    "www.digikala.com",
                    "www.aparat.com",
                    "arvancloud.ir",
                    "shaparak.ir",
                    "snapp.ir",
                    "divar.ir",
                    "www.varzesh3.com",
                    "www.cafebazaar.ir",
                    "myket.ir",
                    "torob.com",
                    "filimo.com",
                    "namava.ir",
                    "rubika.ir",
                    "eitaa.com",
                    "telewebion.com",
                    "mci.ir",
                    "irancell.ir",
                ),
            ),
            CountryDpiProfile(
                id = "vietnam_isp",
                flagEmoji = "🇻🇳",
                titleRu = "Вьетнам",
                titleEn = "Vietnam",
                dpiBadgeRu = "Viettel / VNPT / FPT",
                dpiBadgeEn = "Viettel / VNPT / FPT",
                descriptionRu = "Вьетнамские операторы применяют выборочную SNI-фильтрацию и шейпинг международных каналов. Включает Chrome 149 Reality, скользящий туннель, MTU 1400 и приоритетные .vn SNI.",
                descriptionEn = "Vietnamese ISPs apply selective SNI filtering and international gateway shaping. Applies Chrome 149 Reality, rolling tunnel, MTU 1400, and priority .vn SNIs.",
                bypassMethod = BypassMethod.SNI_REALITY,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_CHROME_149,
                slidingTunnelMode = SlidingTunnelMode.ROLLING_TUNNEL,
                recommendedMtu = 1400,
                bypassRegion = BypassRegion.VIETNAM,
                curatedSnis = listOf(
                    "zalo.me",
                    "vnexpress.net",
                    "fpt.vn",
                    "viettel.vn",
                    "shopee.vn",
                    "tiki.vn",
                    "vnpt.vn",
                    "www.cloudflare.com",
                    "www.google.com",
                    "www.microsoft.com",
                ),
            ),
            CountryDpiProfile(
                id = "turkmenistan_strict",
                flagEmoji = "🇹🇲",
                titleRu = "Туркменистан",
                titleEn = "Turkmenistan",
                dpiBadgeRu = "Жёсткий DPI",
                dpiBadgeEn = "Strict DPI",
                descriptionRu = "Агрессивная фильтрация протоколов с частыми обрывами одиночных потоков. Включает TLS-обфускацию, тройной канал и сниженный MTU 1320 для максимальной выживаемости.",
                descriptionEn = "Aggressive protocol filtering with frequent single-stream drops. Applies TLS obfuscation, triple rolling tunnel, and reduced MTU 1320 for maximum resilience.",
                bypassMethod = BypassMethod.TLS_OBFUSCATION,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_SAFARI_26_5,
                slidingTunnelMode = SlidingTunnelMode.TRIPLE_TUNNEL,
                recommendedMtu = 1320,
                bypassRegion = null,
                curatedSnis = listOf(
                    "www.apple.com",
                    "www.microsoft.com",
                    "cdn.jsdelivr.net",
                    "www.cloudflare.com",
                    "turkmentelecom.tm",
                    "tmcell.tm",
                    "ya.ru",
                    "vk.com",
                ),
            ),
            CountryDpiProfile(
                id = "global_stealth",
                flagEmoji = "🌐",
                titleRu = "Максимум (поездки)",
                titleEn = "Global Standard",
                dpiBadgeRu = "Safari Reality ×3",
                dpiBadgeEn = "Safari Reality ×3",
                descriptionRu = "Универсальный профиль для сложных отельных и корпоративных Wi-Fi и роуминга: отпечаток Safari Reality, 3 скользящих канала и MTU 1360 без изменения вашего региона.",
                descriptionEn = "All-terrain preset for strict hotel/corporate Wi-Fi and roaming: Safari Reality fingerprint, 3 rolling channels, and MTU 1360 while preserving your routing region.",
                bypassMethod = BypassMethod.SNI_REALITY,
                sniSpoofingMode = SniSpoofingMode.SNI_REALITY_SAFARI_26_5,
                slidingTunnelMode = SlidingTunnelMode.TRIPLE_TUNNEL,
                recommendedMtu = 1360,
                bypassRegion = null,
                curatedSnis = listOf(
                    "www.apple.com",
                    "www.icloud.com",
                    "www.microsoft.com",
                    "www.cloudflare.com",
                    "cdn.jsdelivr.net",
                    "www.bing.com",
                ),
            ),
        )

        fun byId(id: String): CountryDpiProfile? = ALL.firstOrNull { it.id == id }

        fun defaultForRegion(region: BypassRegion): CountryDpiProfile = when (region) {
            BypassRegion.CHINA -> byId("china_gfw") ?: ALL.first()
            BypassRegion.IRAN -> byId("iran_filternet") ?: ALL.first()
            BypassRegion.VIETNAM -> byId("vietnam_isp") ?: ALL.first()
            BypassRegion.RUSSIA, BypassRegion.NONE -> byId("russia_tspu") ?: ALL.first()
        }
    }
}
