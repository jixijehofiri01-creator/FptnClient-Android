package com.example.domain.model

import androidx.compose.runtime.Immutable

/** Mutually exclusive DNS strategy active inside the VPN tunnel. */
enum class DnsMode(
    val title: String,
    val shortTitle: String,
    val subtitle: String,
) {
    AUTO_VPN(
        title = "Стандартный DNS сервера FPTN",
        shortTitle = "Авто (FPTN)",
        subtitle = "DNS сервера FPTN с минимальной задержкой",
    ),
    SMART_DNS_DOH(
        title = "Smart DNS (DoH)",
        shortTitle = "Smart DNS",
        subtitle = "Доступ к ИИ-сервисам через DoH внутри туннеля",
    ),
    ADBLOCK_DNS(
        title = "AdGuard DoH (блокировка рекламы)",
        shortTitle = "AdGuard",
        subtitle = "Фильтрация рекламы и трекеров через dns.adguard-dns.com",
    ),
    CUSTOM_IPV4(
        title = "Ручной IPv4 DNS",
        shortTitle = "IPv4 вручную",
        subtitle = "Основной и резервный IPv4-серверы без DoH-прокси",
    ),
}

enum class DnsCategory(
    val title: String,
    val description: String,
) {
    INTERNATIONAL_AI(
        title = "Международные домены",
        description = "Резолверы вне зоны .ru для ИИ-сервисов",
    ),
    RU_ZONE_AI(
        title = "Доменная зона .ru",
        description = "Серверы в зоне .ru с низким откликом из РФ",
    ),
    PUBLIC_RESERVE(
        title = "Базовые и резервные",
        description = "Глобальные DoH-резолверы (Cloudflare, Google, AdGuard)",
    ),
    CUSTOM(
        title = "Пользовательские",
        description = "Добавленные вручную DoH, DoT или IPv4 серверы",
    ),
}

@Immutable
data class SavedDnsEntry(
    val id: String,
    val title: String,
    val urlOrHost: String,
    val subtitle: String = "",
    val fallbackIpv4: String? = null,
    val isBuiltIn: Boolean = false,
    val category: DnsCategory = DnsCategory.CUSTOM,
)

/**
 * Regional direct-bypass profiles (TLDs, domestic domain roots, and curated SNI candidates).
 * Disabling regional bypass (`NONE`) requires live-verified Root access.
 */
enum class BypassRegion(
    val title: String,
    val subtitle: String,
    val tlds: Set<String>,
    val directDomainRoots: Set<String>,
    val recommendedSnis: List<String>,
    val requiresRoot: Boolean = false,
) {
    RUSSIA(
        title = "Россия (.ru / .рф / .su)",
        subtitle = "РФ-сайты, банки и госуслуги напрямую; Telegram через VPN",
        tlds = setOf(".ru", ".su", ".рф", ".xn--p1ai"),
        directDomainRoots = setOf(
            "ya.ru", "yandex.ru", "yandex.com", "yandex.net", "yandex.st", "yastatic.net", "yandexcloud.net", "go.yandex",
            "vk.com", "vk.ru", "vk.me", "vkvideo.ru", "vkplay.ru", "vk-cdn.net", "vkcdnservice.com",
            "vk-portal.net", "vkuser.net", "vkuservideo.net", "vkuseraudio.net", "vkuserlive.net", "vk.company",
            "userapi.com", "ok.ru", "ok.me", "okcdn.ru", "mycdn.me", "mail.ru", "imgsmail.ru", "mradx.net",
            "rustore.ru", "max.ru", "oneme.ru",
            "ozon.ru", "ozone.ru", "ozon.by", "ozonusercontent.com",
            "wildberries.ru", "wildberries.by", "wb.ru", "wbstatic.net", "wbbasket.ru", "wbcontent.net",
            "avito.ru", "avito.st", "megamarket.ru", "market.yandex.ru", "youla.ru", "farpost.ru",
            "gosuslugi.ru", "nalog.gov.ru", "nalog.ru", "fssp.gov.ru", "cbr.ru", "mos.ru", "mes.mos.ru",
            "school.mos.ru", "dnevnik.mos.ru", "mosreg.ru", "gu-st.ru", "esia.gosuslugi.ru",
            "sberbank.ru", "sberbank.com", "sber.ru", "sberdevices.ru", "online.sberbank.ru", "sbercloud.ru", "cloud.ru",
            "tbank.ru", "t-bank.ru", "tinkoff.ru", "tinkoff.com", "tcsbank.ru", "cdn-tinkoff.ru",
            "vtb.ru", "vtb.com", "alfabank.ru", "alfabank.com", "gazprombank.ru", "rshb.ru", "psbank.ru",
            "sovcombank.ru", "raiffeisen.ru", "mtsbank.ru", "open.ru", "nspk.ru", "sbp.nspk.ru", "mirpayonline.ru",
            "mts.ru", "beeline.ru", "megafon.ru", "t2.ru", "tele2.ru", "rostelecom.ru", "rt.ru", "dom.ru", "ertelecom.ru",
            "2gis.com", "2gis.ru", "kinopoisk.ru", "rutube.ru", "rutube.pl", "rtbcdn.ru", "dzen.ru", "dzeninfra.ru",
            "ivi.ru", "okko.tv", "wink.ru", "kion.ru", "premier.one", "start.ru", "more.tv", "smotrim.ru",
            "1tv.ru", "ntv.ru", "vgtrk.com",
            "pochta.ru", "rzd.ru", "aeroflot.ru", "tutu.ru", "aviasales.ru", "ostrovok.ru", "cdek.ru", "boxberry.ru",
            "hh.ru", "hhcdn.ru", "rbc.ru", "rambler.ru", "lenta.ru", "kp.ru", "ria.ru", "tass.ru",
            "auto.ru", "cian.ru", "domclick.ru", "drom.ru",
            "dns-shop.ru", "mvideo.ru", "eldorado.ru", "citilink.ru", "lamoda.ru", "detmir.ru",
            "goldapple.ru", "letu.ru", "x5.ru", "x5static.net", "magnit.ru", "samokat.ru", "kuper.ru",
            "habr.com", "pikabu.ru", "vc.ru", "dtf.ru", "sports.ru", "championat.com", "boosty.to",
            "gismeteo.ru", "litres.ru", "stepik.org", "dnevnik.ru", "sferum.ru",
            "reg.ru", "selectel.ru", "timeweb.com", "beget.com",
        ),
        recommendedSnis = listOf(
            "ads.x5.ru", "ya.ru", "vk.com", "gosuslugi.ru", "ozon.ru",
            "sberbank.ru", "wildberries.ru", "dzen.ru", "tbank.ru", "mts.ru", "avito.ru", "rbc.ru",
        ),
    ),
    CHINA(
        title = "Китай (.cn / GFW)",
        subtitle = "Китайские сайты, банки и CN-подсети напрямую; остальное в VPN",
        tlds = setOf(".cn", ".xn--fiqs8s", ".xn--fiqz9s"),
        directDomainRoots = setOf(
            "baidu.com", "bdstatic.com", "bcebos.com", "qq.com", "weixin.qq.com", "res.wx.qq.com",
            "wechat.com", "gtimg.com", "myqcloud.com", "tencent.com", "taobao.com", "tmall.com",
            "alibaba.com", "alicdn.com", "aliyun.com", "aliyuncs.com", "alipay.com", "alipayobjects.com",
            "jd.com", "360buyimg.com", "bilibili.com", "hdslb.com", "bilivideo.com", "zhihu.com",
            "zhimg.com", "weibo.com", "sinaimg.cn", "douyin.com", "bytedance.com", "byteimg.com",
            "toutiao.com", "163.com", "126.com", "netease.com", "ctrip.com", "meituan.com",
            "dianping.com", "pinduoduo.com", "yangkeduo.com", "xiaohongshu.com", "xhscdn.com",
            "mi.com", "xiaomi.com", "huawei.com", "hicloud.com", "oppo.com", "vivo.com",
            "didiglobal.com", "amap.com", "iqiyi.com", "youku.com", "douban.com", "csdn.net",
            "icbc.com.cn", "cmbchina.com", "boc.cn", "abchina.com", "ccb.com", "12306.cn",
            "cn.bing.com", "mirrors.tuna.tsinghua.edu.cn",
        ),
        recommendedSnis = listOf(
            "cn.bing.com", "mirrors.tuna.tsinghua.edu.cn", "www.aliyun.com", "res.wx.qq.com",
            "www.bilibili.com", "www.baidu.com", "www.jd.com", "www.zhihu.com",
            "www.huawei.com", "www.mi.com", "www.163.com", "www.tencent.com",
        ),
    ),
    IRAN(
        title = "Иран (.ir / NIN)",
        subtitle = "Иранские сайты, банки и IR-подсети напрямую; остальное в VPN",
        tlds = setOf(".ir", ".xn--mgba3a4f16a"),
        directDomainRoots = setOf(
            "digikala.com", "aparat.com", "arvancloud.ir", "arvancloud.com", "snapp.ir", "snappfood.ir",
            "divar.ir", "shaparak.ir", "cafebazaar.ir", "myket.ir", "rubika.ir", "eitaa.com",
            "bale.ai", "soroush-app.ir", "varzesh3.com", "telewebion.com", "namasha.com",
            "filimo.com", "namava.ir", "torob.com", "sheypoor.com", "basalam.com", "alibaba.ir",
            "tapsi.ir", "soft98.ir", "bankmellat.ir", "bmi.ir", "bsi.ir", "tejaratbank.ir",
            "refah-bank.ir", "sb24.ir", "blu.bank", "parsian-bank.ir", "mci.ir", "irancell.ir",
            "shatel.ir", "tci.ir", "rightel.ir",
        ),
        recommendedSnis = listOf(
            "www.digikala.com", "www.aparat.com", "arvancloud.ir", "shaparak.ir", "snapp.ir",
            "divar.ir", "www.varzesh3.com", "www.cafebazaar.ir", "myket.ir", "torob.com",
            "filimo.com", "namava.ir", "rubika.ir", "mci.ir",
        ),
    ),
    VIETNAM(
        title = "Вьетнам (.vn)",
        subtitle = "Вьетнамские сайты и VN-подсети напрямую без VPN",
        tlds = setOf(".vn"),
        directDomainRoots = setOf(
            "zalo.me", "zingnews.vn", "vnexpress.net", "dantri.com.vn", "thanhnien.vn",
            "tuoitre.vn", "vietnamnet.vn", "shopee.vn", "tiki.vn", "lazada.vn",
            "thegioididong.com", "fpt.vn", "viettel.vn", "vnpt.vn", "vietcombank.com.vn",
            "momo.vn", "zalopay.vn",
        ),
        recommendedSnis = listOf(
            "zalo.me", "vnexpress.net", "fpt.vn", "viettel.vn", "shopee.vn",
            "tiki.vn", "vnpt.vn", "www.cloudflare.com", "www.google.com", "www.microsoft.com",
        ),
    ),
    NONE(
        title = "Без обхода зон (Root)",
        subtitle = "Домены .ru / .рф / .su и GeoIP идут через VPN (банки и госуслуги в приложениях остаются напрямую)",
        tlds = emptySet(),
        directDomainRoots = emptySet(),
        recommendedSnis = listOf("ads.x5.ru", "ya.ru", "vk.com"),
        requiresRoot = true,
    ),
    ;

    companion object {
        /** Regions selectable for standard (non-Root) users - NONE requires verified Root access. */
        val selectableEntries: List<BypassRegion>
            get() = entries.filter { it != NONE }

        /** Regions selectable in UI given current Root availability. */
        fun selectableEntriesFor(isRootAvailable: Boolean): List<BypassRegion> =
            if (isRootAvailable) entries.toList() else selectableEntries

        fun sanitize(region: BypassRegion?, allowRootNone: Boolean = false): BypassRegion =
            when {
                region == null -> RUSSIA
                region == NONE && !allowRootNone -> RUSSIA
                else -> region
            }
    }
}

enum class BypassMethod(
    val title: String,
    val shortTitle: String,
    val subtitle: String,
) {
    SNI_REALITY(
        title = "Подмена домена (SNI / Reality)",
        shortTitle = "SNI / Reality",
        subtitle = "Маскировка TLS под домен с отпечатком браузера",
    ),
    TLS_OBFUSCATION(
        title = "Маскировка трафика (обфускация)",
        shortTitle = "Обфускация",
        subtitle = "Обфускация туннеля поверх SNI против DPI",
    ),
}

enum class SniSpoofingMode(
    val title: String,
    val group: String,
) {
    SNI("Подмена домена (базовый)", "Базовый"),
    SNI_REALITY_CHROME_149("Chrome 149 (Reality)", "Chrome"),
    SNI_REALITY_CHROME_148("Chrome 148 (Reality)", "Chrome"),
    SNI_REALITY_CHROME_147("Chrome 147 (Reality)", "Chrome"),
    SNI_REALITY_CHROME_146("Chrome 146 (Reality)", "Chrome"),
    SNI_REALITY_CHROME_145("Chrome 145 (Reality)", "Chrome"),
    SNI_REALITY_FIREFOX_151("Firefox 151 (Reality)", "Firefox"),
    SNI_REALITY_FIREFOX_150("Firefox 150 (Reality)", "Firefox"),
    SNI_REALITY_FIREFOX_149("Firefox 149 (Reality)", "Firefox"),
    SNI_REALITY_YANDEX_26_4("Яндекс Браузер 26.4 (Reality)", "Яндекс"),
    SNI_REALITY_YANDEX_26_3("Яндекс Браузер 26.3 (Reality)", "Яндекс"),
    SNI_REALITY_YANDEX_25("Яндекс Браузер 25 (Reality)", "Яндекс"),
    SNI_REALITY_YANDEX_24("Яндекс Браузер 24 (Reality)", "Яндекс"),
    SNI_REALITY_SAFARI_26_5("Safari 26.5 (Reality)", "Safari"),
    SNI_REALITY_SAFARI_26_4("Safari 26.4 (Reality)", "Safari");

    fun nativeStrategyName(): String = when (this) {
        SNI -> "SNI"
        // Verified against prebuilt libfptn_native_lib.so: Chrome 145/146/149 are compiled in,
        // while 147/148 are absent and would silently fall back to plain SNI in C++.
        SNI_REALITY_CHROME_148 -> "SNI-REALITY-CHROME-149"
        SNI_REALITY_CHROME_147 -> "SNI-REALITY-CHROME-146"
        else -> name.replace('_', '-')
    }
}

enum class SlidingTunnelMode(
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val nativeStrategyName: String,
) {
    ROLLING_TUNNEL(
        title = "Скользящий туннель",
        shortTitle = "Одиночный",
        subtitle = "Один канал с фоновым обновлением сессии",
        nativeStrategyName = "rolling-tunnel",
    ),
    DUAL_TUNNEL(
        title = "Двойной скользящий туннель",
        shortTitle = "Двойной",
        subtitle = "Два параллельных канала для стабильности",
        nativeStrategyName = "dual-rolling-tunnel",
    ),
    TRIPLE_TUNNEL(
        title = "Тройной скользящий туннель",
        shortTitle = "Тройной",
        subtitle = "Три канала для нестабильных мобильных сетей",
        nativeStrategyName = "triple-rolling-tunnel",
    ),
}

enum class SplitTunnelMode(val title: String, val subtitle: String) {
    ALL_APPS("Все приложения", "Весь трафик (кроме РФ-исключений) идёт через VPN"),
    EXCLUDE_SELECTED("Исключить выбранные", "Выбранные приложения работают напрямую"),
    INCLUDE_SELECTED("Только выбранные", "Через VPN работают только отмеченные приложения"),
}

data class SniScanResult(
    val domain: String,
    val rttMs: Int?,
    val reachable: Boolean,
)

data class SniScanProgress(
    val isScanning: Boolean = false,
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    val currentDomain: String = "",
    val foundDomain: String? = null,
)
