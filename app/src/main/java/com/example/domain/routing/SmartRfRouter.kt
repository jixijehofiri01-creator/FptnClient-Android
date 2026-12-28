package com.example.domain.routing

import com.example.domain.model.BypassRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress

enum class RouteDecision {
    VPN_TUNNEL,
    DIRECT_RF,
    DIRECT_LOCAL,
}

data class CidrBlock(
    val networkAddress: Long,
    val prefixLength: Int,
) {
    init {
        require(prefixLength in 0..32) { "Invalid IPv4 prefix length: $prefixLength" }
    }

    val mask: Long = if (prefixLength == 0) 0L else (0xFFFFFFFFL shl (32 - prefixLength)) and 0xFFFFFFFFL
    val startIp: Long = networkAddress and mask
    val endIp: Long = startIp or (mask.inv() and 0xFFFFFFFFL)

    fun contains(ip: Long): Boolean = (ip and mask) == startIp

    fun toCidrString(): String = "${formatIpv4(startIp)}/$prefixLength"

    fun addressString(): String = formatIpv4(startIp)

    companion object {
        fun parse(cidr: String): CidrBlock {
            val parts = cidr.trim().split("/")
            require(parts.size == 2) { "Invalid CIDR: $cidr" }
            val ip = parseIpv4(parts[0]) ?: throw IllegalArgumentException("Invalid IPv4: ${parts[0]}")
            val prefix = parts[1].toInt()
            return CidrBlock(ip, prefix)
        }

        fun parseIpv4(ip: String): Long? {
            val parts = ip.trim().split(".")
            if (parts.size != 4) return null
            var result = 0L
            for (part in parts) {
                val octet = part.toIntOrNull() ?: return null
                if (octet !in 0..255) return null
                result = (result shl 8) or octet.toLong()
            }
            return result
        }

        fun formatIpv4(ip: Long): String {
            return "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"
        }
    }
}

/**
 * Smart Regional & Custom Domain routing engine (v1.8):
 * - Enforces regional direct bypass for Russia, China, Iran, Vietnam (TLDs, domestic domains, GeoIP CIDRs).
 * - Strictly guarantees Telegram Data Center subnets and domains ALWAYS pass via VPN.
 * - Strictly prevents adding `.ru`/`.рф`/`.su`, FPTN/RU protected services, active region's bypass domains,
 *   or regional GeoIP-resolved domains to Force-VPN unless live-verified Root unlock (`allowOverrideRu`) is ON.
 * - Disabling regional bypass (`BypassRegion.NONE` or `smartRfEnabled = false`) also requires `allowOverrideRu`.
 */
object SmartRfRouter {

    /**
     * Mandatory Telegram DC IPv4 subnets that MUST NEVER bypass the VPN tunnel.
     */
    val telegramDcCidrs: List<CidrBlock> = listOf(
        "91.108.0.0/16",
        "91.105.192.0/23",
        "95.161.64.0/20",
        "149.154.160.0/20",
        "185.76.151.0/24",
    ).map(CidrBlock::parse)

    val telegramDomains: Set<String> = setOf(
        "telegram.org",
        "telegram.me",
        "t.me",
        "tdesktop.com",
        "telegra.ph",
        "telesco.pe",
        "cdn-telegram.org",
        "fragment.com",
    )

    val localBypassCidrs: List<CidrBlock> = listOf(
        "127.0.0.0/8",
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "169.254.0.0/16",
        "224.0.0.0/4",
    ).map(CidrBlock::parse)

    /**
     * Exact official FPTN reserved IPv4 subnets (matching ConnectionSubnets.java) plus loopback/link-local/multicast.
     * Excludes 10.10.0.0/16 (TUN), 172.16.0.0/12 (FPTN server NAT), and 192.168.0.0/16 (LAN/Wi-Fi router)
     * so local devices & FPTN server internal NAT never collide with VPN routes.
     */
    val officialReservedIpv4Cidrs: List<CidrBlock> = listOf(
        "10.10.0.0/16",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "224.0.0.0/4",
    ).map(CidrBlock::parse)

    /**
     * Exact official FPTN reserved IPv6 subnets (matching ConnectionSubnets.java):
     * local TUN (fd00::/64), FPTN server NAT (fc00:1::/64), and link-local (fe80::/10).
     */
    val officialReservedIpv6Cidrs: List<Pair<String, Int>> = listOf(
        "fd00::" to 64,
        "fc00:1::" to 64,
        "fe80::" to 10,
    )

    /**
     * Russian TLD suffixes and Punycode equivalents for .рф (xn--p1ai) and .москва (xn--80adxhks).
     */
    val russianTlds: Set<String> = setOf(".ru", ".su", ".рф", ".xn--p1ai", ".moscow", ".москва", ".xn--80adxhks")

    /**
     * Strictly non-.ru mixed/international community or hosting sites that default to DIRECT_RF
     * under [BypassRegion.RUSSIA], yet may still be explicitly overridden by the user into
     * `customVpnDomains` if desired (without risking FPTN server abuse on gov/banking/RU zones).
     */
    val userOverridableNonRuDomains: Set<String> = setOf(
        "habr.com",
        "boosty.to",
        "stepik.org",
        "championat.com",
        "timeweb.com",
        "beget.com",
        "2gis.com",
        "okko.tv",
        "premier.one",
        "more.tv",
    )

    /**
     * Protected RU & FPTN compliance service roots that stay direct for server safety
     * (all .ru/.рф/.su TLDs, FPTN project domains, banks, gov services, VK/Yandex/Ozon/WB/Mail).
     */
    val protectedFptnAndRuDomainRoots: Set<String> = (BypassRegion.RUSSIA.directDomainRoots - userOverridableNonRuDomains) + setOf(
        "fptn.org",
        "fptn.io",
        "batch.yandex.net",
        "vk-portal.net",
        "vkuser.net",
        "vkuseraudio.net",
        "vkuserlive.net",
        "vkuservideo.net",
        "sberdevices.ru",
        "sbermarket.ru",
        "kuper.ru",
        "magnit.ru",
        "perekrestok.ru",
        "pyaterochka.ru",
        "wildberries.by",
        "ozon.by",
        "mos.ru",
        "login.mos.ru",
        "school.mos.ru",
        "dnevnik.mos.ru",
        "mes.mos.ru",
        "uchebnik.mos.ru",
        "library.mos.ru",
        "auth.mos.ru",
        "esia.gosuslugi.ru",
    )

    /**
     * Critical Moscow education (МЭШ) & Russian SSO auth domains that apps open inside Chrome
     * Custom Tabs / WebView. Pre-resolving and bypassing these ensures МЭШ never sees a foreign IP.
     */
    val mandatoryMeshAndGovDirectDomains: Set<String> = linkedSetOf(
        "mos.ru",
        "login.mos.ru",
        "school.mos.ru",
        "dnevnik.mos.ru",
        "mes.mos.ru",
        "uchebnik.mos.ru",
        "library.mos.ru",
        "auth.mos.ru",
        "gosuslugi.ru",
        "esia.gosuslugi.ru",
        "emias.info",
    )

    /**
     * Comprehensive RF GeoIP allocations covering Yandex (+ Yandex Cloud), VK / Mail.ru / OK / VK Cloud,
     * Sberbank / Cloud.ru, Gosuslugi / Rostelecom, T-Bank, VTB, Alfa-Bank, Ozon, Wildberries, Avito,
     * Selectel, Reg.ru, Timeweb, Beget, DDoS-Guard, Qrator, MTS, Megafon, Beeline, and major RU hosting.
     * Strictly verified to have ZERO overlap with [telegramDcCidrs].
     */
    val russianBypassCidrs: List<CidrBlock> = listOf(
        // Yandex Core, Yandex Cloud & Yango (AS13238, AS200350, AS208722)
        "5.45.192.0/18",
        "5.255.192.0/18",
        "37.9.64.0/18",
        "37.140.128.0/18",
        "51.250.0.0/16",
        "62.84.112.0/20",
        "77.88.0.0/18",
        "84.201.128.0/18",
        "87.250.224.0/19",
        "89.169.128.0/18",
        "93.158.128.0/18",
        "95.108.128.0/17",
        "130.193.32.0/19",
        "141.8.128.0/18",
        "158.160.0.0/16",
        "178.154.128.0/17",
        "213.180.192.0/19",
        // VK / Mail.ru / OK / Dzen / VK Cloud (AS47764, AS47541, AS47542, AS28709)
        "5.61.16.0/21",
        "5.61.232.0/21",
        "79.137.128.0/17",
        "87.240.128.0/18",
        "94.100.176.0/20",
        "95.163.0.0/16",
        "95.213.0.0/16",
        "128.140.168.0/21",
        "178.22.88.0/21",
        "185.5.136.0/22",
        "185.16.148.0/22",
        "185.32.184.0/22",
        "185.241.192.0/22",
        "188.93.56.0/21",
        "195.211.20.0/22",
        "217.20.144.0/20",
        "217.69.128.0/20",
        // Sberbank / SberCloud / Cloud.ru / Domclick / Kuper (AS35237, AS202611, AS210756)
        "37.230.128.0/18",
        "84.252.128.0/18",
        "91.194.252.0/22",
        "176.108.240.0/20",
        "185.157.96.0/22",
        "185.203.240.0/22",
        "194.54.12.0/22",
        "194.186.0.0/16",
        "195.43.144.0/22",
        "213.24.128.0/18",
        "213.171.32.0/19",
        // Gosuslugi / Rostelecom / State Services / Nalog / Mos.ru / RZD / Pochta (AS12389, AS42610, AS50923)
        "46.61.128.0/17",
        "77.37.128.0/17",
        "78.107.0.0/16",
        "79.139.128.0/17",
        "82.138.0.0/18",
        "85.140.0.0/15",
        "87.226.0.0/16",
        "89.175.0.0/16",
        "90.150.0.0/15",
        "90.154.0.0/16",
        "92.36.0.0/14",
        "94.25.0.0/16",
        "95.167.0.0/16",
        "109.207.0.0/16",
        "176.192.0.0/14",
        "178.34.0.0/15",
        "178.44.0.0/14",
        "178.176.0.0/14",
        "185.14.32.0/22",
        "185.170.2.0/23",
        "188.162.0.0/15",
        "188.254.0.0/16",
        "194.84.0.0/16",
        "195.161.0.0/16",
        "195.208.0.0/16",
        "212.11.128.0/18",
        "212.19.0.0/19",
        "213.59.0.0/16",
        "213.87.0.0/16",
        "217.107.0.0/16",
        // T-Bank (Tinkoff), VTB, Alfa-Bank, Gazprombank, Raiffeisen, Sovcombank, PSB, NSPK / SBP
        "91.194.226.0/23",
        "91.213.144.0/22",
        "91.218.132.0/22",
        "91.221.60.0/22",
        "91.230.196.0/22",
        "178.130.128.0/19",
        "178.248.232.0/21",
        "185.15.208.0/22",
        "185.147.80.0/22",
        "193.0.200.0/22",
        "193.104.76.0/22",
        "193.200.10.0/23",
        "193.232.0.0/16",
        "194.15.44.0/22",
        "194.67.0.0/16",
        "195.14.32.0/19",
        "195.16.32.0/19",
        "195.128.0.0/16",
        "212.44.128.0/19",
        "217.12.96.0/20",
        // Ozon, Wildberries, Avito, Rambler, Kinopoisk, Rutube, IVI, 2GIS, HH, Retail & Classifieds
        "45.134.12.0/22",
        "46.17.40.0/21",
        "81.19.64.0/19",
        "89.208.192.0/18",
        "91.215.136.0/22",
        "178.237.16.0/20",
        "185.71.64.0/22",
        "185.73.192.0/22",
        "185.178.208.0/22",
        "185.215.4.0/22",
        "185.246.116.0/22",
        "193.32.16.0/20",
        "195.34.32.0/19",
        "195.93.184.0/21",
        "212.49.96.0/19",
        "217.112.32.0/20",
        // Major RU Anti-DDoS & Media CDNs (DDoS-Guard, StormWall, Qrator, NGENIX, CDNvideo, EdgeCenter, ServicePipe)
        "5.188.0.0/16",
        "31.184.192.0/18",
        "45.10.240.0/22",
        "45.136.204.0/22",
        "45.147.200.0/22",
        "46.148.192.0/18",
        "89.111.128.0/18",
        "91.218.228.0/22",
        "95.142.192.0/19",
        "178.248.232.0/21",
        "185.40.152.0/22",
        "185.71.76.0/22",
        "185.178.208.0/22",
        "185.222.24.0/22",
        "186.2.160.0/20",
        "190.115.16.0/20",
        "193.106.168.0/22",
        "194.26.132.0/22",
        "195.133.0.0/16",
        // Major RU Hosting & Cloud Providers (Selectel, Reg.ru, Timeweb, Beget, FirstVDS, Ru-Center, DataLine, MTS/Megafon/Beeline/ER-Telecom)
        "5.3.0.0/16",
        "5.101.152.0/21",
        "5.181.252.0/22",
        "5.200.32.0/19",
        "31.31.196.0/22",
        "31.173.0.0/16",
        "37.140.192.0/21",
        "37.143.0.0/18",
        "37.204.0.0/16",
        "45.130.40.0/22",
        "46.160.0.0/16",
        "46.188.0.0/16",
        "62.109.0.0/19",
        "77.222.40.0/21",
        "77.244.208.0/20",
        "78.24.216.0/21",
        "79.174.64.0/18",
        "80.78.240.0/20",
        "81.177.0.0/16",
        "82.202.128.0/17",
        "83.220.160.0/19",
        "85.192.32.0/19",
        "87.236.16.0/21",
        "89.108.64.0/18",
        "90.156.128.0/17",
        "91.210.168.0/22",
        "91.226.136.0/22",
        "92.53.96.0/20",
        "92.255.192.0/18",
        "94.228.192.0/19",
        "95.31.0.0/16",
        "95.79.0.0/16",
        "95.84.128.0/17",
        "109.120.128.0/18",
        "109.194.0.0/15",
        "109.234.32.0/19",
        "176.53.160.0/20",
        "176.59.0.0/16",
        "176.99.0.0/18",
        "176.119.144.0/20",
        "178.208.64.0/18",
        "185.11.244.0/22",
        "185.20.224.0/22",
        "185.50.24.0/22",
        "185.84.108.0/22",
        "185.104.248.0/22",
        "185.119.56.0/22",
        "185.129.100.0/22",
        "185.137.232.0/22",
        "185.154.12.0/22",
        "185.177.92.0/22",
        "185.209.20.0/22",
        "188.120.224.0/19",
        "188.225.0.0/17",
        "194.58.88.0/21",
        "194.87.0.0/16",
        "195.2.64.0/19",
        "195.210.46.0/23",
        "212.193.96.0/19",
        "213.189.192.0/19",
        "217.16.16.0/20",
        "217.106.0.0/16",
    ).distinct().map(CidrBlock::parse)

    /**
     * Major mainland China ISP / domestic cloud GeoIP blocks (China Telecom, Unicom, Mobile, Alibaba, Tencent, Baidu)
     * - none overlap Telegram DC subnets.
     */
    val chinaBypassCidrs: List<CidrBlock> = listOf(
        "1.0.1.0/24",
        "14.0.0.0/11",
        "27.0.0.0/11",
        "36.0.0.0/10",
        "42.80.0.0/13",
        "47.92.0.0/14",
        "58.14.0.0/15",
        "59.32.0.0/12",
        "60.0.0.0/11",
        "61.128.0.0/10",
        "101.0.0.0/10",
        "106.0.0.0/10",
        "110.0.0.0/9",
        "112.0.0.0/9",
        "114.0.0.0/9",
        "116.0.0.0/9",
        "118.0.0.0/9",
        "120.0.0.0/9",
        "122.0.0.0/9",
        "124.0.0.0/10",
        "180.148.0.0/14",
        "182.0.0.0/10",
        "183.0.0.0/10",
        "218.0.0.0/10",
        "220.160.0.0/11",
        "221.0.0.0/10",
        "222.0.0.0/10",
        "223.64.0.0/10",
    ).map(CidrBlock::parse)

    /**
     * Major Iran domestic ISP / NIN GeoIP blocks (TCI, MCI, Irancell, Shatel, ParsOnline, Arvan, Shaparak)
     * - none overlap Telegram DC subnets.
     */
    val iranBypassCidrs: List<CidrBlock> = listOf(
        "2.144.0.0/14",
        "2.176.0.0/12",
        "5.22.0.0/17",
        "5.52.0.0/14",
        "5.112.0.0/12",
        "5.200.0.0/14",
        "31.2.128.0/17",
        "31.56.0.0/14",
        "37.98.0.0/15",
        "37.156.0.0/16",
        "37.254.0.0/15",
        "46.32.0.0/17",
        "46.100.0.0/15",
        "46.209.0.0/16",
        "78.38.0.0/15",
        "79.127.0.0/17",
        "80.191.0.0/16",
        "85.15.0.0/17",
        "89.165.0.0/16",
        "91.98.0.0/15",
        "94.182.0.0/15",
        "151.232.0.0/13",
        "185.143.232.0/22",
        "188.158.0.0/15",
        "217.218.0.0/15",
    ).map(CidrBlock::parse)

    /**
     * Major Vietnam ISP GeoIP blocks (VNPT, Viettel, FPT Telecom) - none overlap Telegram DC subnets.
     */
    val vietnamBypassCidrs: List<CidrBlock> = listOf(
        "14.160.0.0/11",
        "27.64.0.0/12",
        "42.112.0.0/12",
        "58.186.0.0/15",
        "103.1.236.0/22",
        "113.160.0.0/11",
        "115.72.0.0/13",
        "116.96.0.0/12",
        "117.0.0.0/13",
        "118.68.0.0/14",
        "123.16.0.0/12",
        "125.212.128.0/17",
        "171.224.0.0/11",
        "203.113.128.0/18",
        "210.245.0.0/16",
        "222.252.0.0/14",
    ).map(CidrBlock::parse)

    private val dynamicRegionCidrs = java.util.concurrent.ConcurrentHashMap<BypassRegion, List<CidrBlock>>()
    private val dynamicRegionIndexes = java.util.concurrent.ConcurrentHashMap<BypassRegion, CidrIndex>()
    private val kernelRoutesCache = java.util.concurrent.ConcurrentHashMap<Pair<BypassRegion, Int>, List<CidrBlock>>()

    private val telegramDcIndex: CidrIndex by lazy { CidrIndex.fromCidrs(telegramDcCidrs) }
    private val localBypassIndex: CidrIndex by lazy { CidrIndex.fromCidrs(localBypassCidrs) }
    private val builtInRegionIndexes: Map<BypassRegion, CidrIndex> by lazy {
        mapOf(
            BypassRegion.RUSSIA to CidrIndex.fromCidrs(russianBypassCidrs),
            BypassRegion.CHINA to CidrIndex.fromCidrs(chinaBypassCidrs),
            BypassRegion.IRAN to CidrIndex.fromCidrs(iranBypassCidrs),
            BypassRegion.VIETNAM to CidrIndex.fromCidrs(vietnamBypassCidrs),
            BypassRegion.NONE to CidrIndex.EMPTY,
        )
    }

    private val normalizedProtectedRuRoots: Set<String> by lazy {
        protectedFptnAndRuDomainRoots.mapNotNullTo(HashSet(protectedFptnAndRuDomainRoots.size * 2)) {
            normalizeDomainRule(it)
        }
    }

    private val normalizedRegionRoots: Map<BypassRegion, Set<String>> by lazy {
        BypassRegion.entries.associateWith { region ->
            region.directDomainRoots.mapNotNullTo(HashSet(region.directDomainRoots.size * 2)) {
                normalizeDomainRule(it)
            }
        }
    }

    fun builtInCidrsForRegion(region: BypassRegion): List<CidrBlock> = when (region) {
        BypassRegion.RUSSIA -> russianBypassCidrs
        BypassRegion.CHINA -> chinaBypassCidrs
        BypassRegion.IRAN -> iranBypassCidrs
        BypassRegion.VIETNAM -> vietnamBypassCidrs
        BypassRegion.NONE -> emptyList()
    }

    /**
     * Atomically installs an updated GeoIP CIDR dataset for [region] (e.g. downloaded by
     * `GeoIpDatabaseManager`), guaranteeing Telegram DCs and reserved ranges are excluded and
     * rebuilding the O(log N) binary-search [CidrIndex].
     */
    fun installDynamicRegionCidrs(region: BypassRegion, cidrs: List<CidrBlock>) {
        if (region == BypassRegion.NONE || cidrs.isEmpty()) return
        val sanitized = CidrAggregator.subtractAndAggregate(
            source = cidrs,
            excluded = telegramDcCidrs + officialReservedIpv4Cidrs,
        )
        if (sanitized.isEmpty()) return
        dynamicRegionCidrs[region] = sanitized
        dynamicRegionIndexes[region] = CidrIndex.fromCidrs(sanitized)
        kernelRoutesCache.clear()
    }

    /**
     * Clears dynamically loaded GeoIP datasets (falls back to built-in CIDR tables). Useful for tests.
     */
    fun clearDynamicRegionCidrs() {
        dynamicRegionCidrs.clear()
        dynamicRegionIndexes.clear()
        kernelRoutesCache.clear()
    }

    fun cidrsForRegion(region: BypassRegion): List<CidrBlock> {
        if (region == BypassRegion.NONE) return emptyList()
        return dynamicRegionCidrs[region] ?: builtInCidrsForRegion(region)
    }

    fun exactCidrCountForRegion(region: BypassRegion): Int = cidrsForRegion(region).size

    private fun indexForRegion(region: BypassRegion): CidrIndex {
        if (region == BypassRegion.NONE) return CidrIndex.EMPTY
        return dynamicRegionIndexes[region] ?: builtInRegionIndexes[region] ?: CidrIndex.EMPTY
    }

    /**
     * Returns Telegram-safe, compacted GeoIP bypass CIDRs sized strictly for kernel/TUN/iptables
     * route tables (always includes mandatory Russia protection alongside [region]).
     */
    fun kernelBypassCidrsForRegion(
        region: BypassRegion,
        maxRoutes: Int = 850,
    ): List<CidrBlock> {
        if (region == BypassRegion.NONE) return emptyList()
        val cacheKey = region to maxRoutes
        kernelRoutesCache[cacheKey]?.let { return it }

        val combinedSource = if (region == BypassRegion.RUSSIA) {
            cidrsForRegion(BypassRegion.RUSSIA)
        } else {
            cidrsForRegion(BypassRegion.RUSSIA) + cidrsForRegion(region)
        }
        val compacted = CidrAggregator.compactForKernelRoutes(
            cidrs = combinedSource,
            excludedProtected = telegramDcCidrs + officialReservedIpv4Cidrs,
            maxRoutes = maxRoutes,
            priorityCidrs = russianBypassCidrs,
        )
        kernelRoutesCache[cacheKey] = compacted
        return compacted
    }

    fun isTelegramIpv4Long(ip: Long): Boolean = telegramDcIndex.contains(ip)

    fun isLocalOrReservedIpv4Long(ip: Long): Boolean = localBypassIndex.contains(ip)

    fun isProtectedGeoIpv4Long(ip: Long, bypassRegion: BypassRegion = BypassRegion.RUSSIA): Boolean {
        if (telegramDcIndex.contains(ip)) return false
        if (indexForRegion(BypassRegion.RUSSIA).contains(ip)) return true
        return bypassRegion != BypassRegion.NONE &&
            bypassRegion != BypassRegion.RUSSIA &&
            indexForRegion(bypassRegion).contains(ip)
    }

    private fun toAsciiDomain(domain: String): String {
        for (i in domain.indices) {
            if (domain[i].code > 127) {
                return runCatching {
                    java.net.IDN.toASCII(domain, java.net.IDN.ALLOW_UNASSIGNED).lowercase()
                }.getOrDefault(domain)
            }
        }
        return domain
    }

    fun normalizeDomainRule(raw: String): String? {
        val cleaned = raw.trim()
            .lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore(":")
            .trimStart('.', '*')
            .trimEnd('.')
        if (cleaned.isEmpty() || !cleaned.contains('.') || cleaned.contains(' ')) return null
        return toAsciiDomain(cleaned)
    }

    private fun matchesNormalizedSuffixSet(domain: String, normalizedRules: Set<String>): Boolean {
        if (normalizedRules.isEmpty() || domain.isEmpty()) return false
        if (domain in normalizedRules) return true
        var dotIdx = domain.indexOf('.')
        while (dotIdx >= 0 && dotIdx + 1 < domain.length) {
            val suffix = domain.substring(dotIdx + 1)
            if (suffix in normalizedRules) return true
            dotIdx = domain.indexOf('.', dotIdx + 1)
        }
        return false
    }

    private fun matchesDomainSet(domain: String, rules: Set<String>): Boolean {
        if (rules.isEmpty() || domain.isEmpty()) return false
        val asciiDomain = toAsciiDomain(domain)
        return rules.any { rawRule ->
            val rule = normalizeDomainRule(rawRule) ?: rawRule.trim().lowercase().trimStart('.', '*').trimEnd('.')
            rule.isNotEmpty() && (
                asciiDomain == rule ||
                    asciiDomain.endsWith(".$rule") ||
                    domain == rule ||
                    domain.endsWith(".$rule")
                )
        }
    }

    /**
     * Returns true if [domain] belongs to protected RU/FPTN domains or the active [bypassRegion]'s
     * mandatory direct zones (excluding Telegram, which is always allowed via VPN).
     */
    fun isProtectedDomainForVpnOverride(
        domain: String,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
    ): Boolean {
        val rawLower = domain.trim().lowercase().trimEnd('.')
        val normalized = normalizeDomainRule(rawLower) ?: rawLower
        if (normalized.isEmpty() || isTelegramDomain(normalized)) return false

        // Always protect Russian TLDs (both Cyrillic .рф and Punycode .xn--p1ai) & FPTN/RU core domains
        if (russianTlds.any { normalized.endsWith(it) || rawLower.endsWith(it) }) return true
        if (matchesNormalizedSuffixSet(normalized, normalizedProtectedRuRoots)) return true

        // Also protect active region's TLDs & domestic service roots (excluding user-overridable non-.ru sites)
        if (bypassRegion != BypassRegion.NONE) {
            if (bypassRegion.tlds.any { normalized.endsWith(it) || rawLower.endsWith(it) }) return true
            if (normalized !in userOverridableNonRuDomains) {
                val regionSet = normalizedRegionRoots[bypassRegion].orEmpty()
                if (matchesNormalizedSuffixSet(normalized, regionSet)) return true
            }
        }
        return false
    }

    /**
     * Checks whether adding [rawDomain] to Force-VPN (`customVpnDomains`) is blocked.
     * RU TLD zones (`.ru`/`.рф`/`.su`), core RU banking/gov/ecosystem services, FPTN project domains,
     * and active regional GeoIP blocks remain protected so FPTN servers stay safe from abuse/blocks.
     * Mixed non-.ru sites in [userOverridableNonRuDomains] (e.g. habr.com, boosty.to, stepik.org)
     * are allowed in `customVpnDomains` when explicitly requested by the user.
     * Returns null if allowed, or a concise Russian error message explaining why it is blocked.
     */
    @Suppress("UNUSED_PARAMETER")
    fun checkDomainVpnOverrideError(
        rawDomain: String,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
        resolvedIpv4s: Set<String> = emptySet(),
        allowRootOverride: Boolean = false,
    ): String? {
        val normalized = normalizeDomainRule(rawDomain)
            ?: return "Введите корректный домен, например example.com"
        if (isTelegramDomain(normalized)) return null
        if (matchesNormalizedSuffixSet(normalized, userOverridableNonRuDomains)) return null

        val rawLower = rawDomain.trim().lowercase().trimEnd('.')
        if (russianTlds.any { normalized.endsWith(it) || rawLower.endsWith(it) }) {
            return "Домен $normalized (.ru / .рф / .su) защищён встроенными правилами и всегда идёт напрямую."
        }
        if (matchesNormalizedSuffixSet(normalized, normalizedProtectedRuRoots)) {
            return "Домен $normalized входит во встроенный список защиты РФ-сервисов и всегда идёт напрямую."
        }
        val activeRegion = BypassRegion.sanitize(bypassRegion)
        if (activeRegion.tlds.any { normalized.endsWith(it) || rawLower.endsWith(it) } ||
            matchesNormalizedSuffixSet(normalized, normalizedRegionRoots[activeRegion].orEmpty())
        ) {
            return "Домен $normalized относится к защищённой региональной зоне (${activeRegion.title}) и идёт напрямую."
        }

        // O(log N) GeoIP check against full RU + active region bypass index (excluding Telegram DCs)
        val matchedIp = resolvedIpv4s.firstOrNull { ipStr ->
            val ip = CidrBlock.parseIpv4(ipStr) ?: return@firstOrNull false
            isProtectedGeoIpv4Long(ip, activeRegion)
        }
        if (matchedIp != null) {
            return "Домен $normalized указывает на защищённый РФ/региональный IP ($matchedIp) и всегда идёт напрямую."
        }
        return null
    }

    /**
     * Resolves the effective regional bypass profile.
     * Disabling `.ru / .рф / .su` TLD and GeoIP bypass ([BypassRegion.NONE]) is permitted
     * strictly when [allowOverrideRu] is true (live-verified Root access).
     */
    fun effectiveRegion(
        smartRfEnabled: Boolean,
        bypassRegion: BypassRegion,
        allowOverrideRu: Boolean = false,
    ): BypassRegion {
        if (allowOverrideRu && (!smartRfEnabled || bypassRegion == BypassRegion.NONE)) {
            return BypassRegion.NONE
        }
        return BypassRegion.sanitize(bypassRegion, allowRootNone = allowOverrideRu)
    }

    fun decideForDomain(
        domain: String,
        smartRfEnabled: Boolean,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
        customDirectDomains: Set<String> = emptySet(),
        customVpnDomains: Set<String> = emptySet(),
        allowOverrideRu: Boolean = false,
    ): RouteDecision {
        val rawLower = domain.trim().lowercase().trimEnd('.')
        if (rawLower.isEmpty()) return RouteDecision.VPN_TUNNEL
        val normalized = toAsciiDomain(rawLower)

        // 1. Telegram domains ALWAYS go via VPN
        if (isTelegramDomain(normalized)) {
            return RouteDecision.VPN_TUNNEL
        }

        // 2. Local network hosts never enter external tunnel
        if (normalized == "localhost" || normalized.endsWith(".local") || normalized.endsWith(".lan")) {
            return RouteDecision.DIRECT_LOCAL
        }

        val activeRegion = effectiveRegion(smartRfEnabled, bypassRegion, allowOverrideRu = allowOverrideRu)
        if (allowOverrideRu && activeRegion == BypassRegion.NONE) {
            if (matchesDomainSet(normalized, customDirectDomains)) {
                return RouteDecision.DIRECT_RF
            }
            return RouteDecision.VPN_TUNNEL
        }
        val isProtected = isProtectedDomainForVpnOverride(normalized, activeRegion)

        // 3. Protected RU/FPTN and regional bypass domains are ALWAYS direct (even with Root)
        if (isProtected) {
            return RouteDecision.DIRECT_RF
        }

        // 4. Explicit user Force-VPN domains (only non-protected domains)
        if (matchesDomainSet(normalized, customVpnDomains)) {
            return RouteDecision.VPN_TUNNEL
        }

        // 5. Explicit user Direct-Bypass domains
        if (matchesDomainSet(normalized, customDirectDomains)) {
            return RouteDecision.DIRECT_RF
        }

        // 6. Regional Smart Bypass (Russia / China / Iran / Vietnam)
        if (activeRegion.tlds.any { normalized.endsWith(it) || rawLower.endsWith(it) } ||
            matchesNormalizedSuffixSet(normalized, normalizedRegionRoots[activeRegion].orEmpty())
        ) {
            return RouteDecision.DIRECT_RF
        }

        return RouteDecision.VPN_TUNNEL
    }

    fun decideForIpv4(
        ipAddress: String,
        smartRfEnabled: Boolean,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
        allowOverrideRu: Boolean = false,
    ): RouteDecision {
        val ip = CidrBlock.parseIpv4(ipAddress) ?: return RouteDecision.VPN_TUNNEL
        return decideForIpv4Long(ip, smartRfEnabled, bypassRegion, allowOverrideRu)
    }

    fun decideForIpv4Long(
        ip: Long,
        smartRfEnabled: Boolean,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
        allowOverrideRu: Boolean = false,
    ): RouteDecision {
        // 1. Telegram DC subnets ALWAYS go through the VPN tunnel.
        if (telegramDcIndex.contains(ip)) {
            return RouteDecision.VPN_TUNNEL
        }

        // 2. Local RFC1918 & loopback never enter external tunnel.
        if (localBypassIndex.contains(ip)) {
            return RouteDecision.DIRECT_LOCAL
        }

        // 3. Regional GeoIP bypass (O(log N) against full exact auto-updated GeoIP database!)
        val activeRegion = effectiveRegion(smartRfEnabled, bypassRegion, allowOverrideRu = allowOverrideRu)
        if (allowOverrideRu && activeRegion == BypassRegion.NONE) {
            return RouteDecision.VPN_TUNNEL
        }
        if (indexForRegion(activeRegion).contains(ip)) {
            return RouteDecision.DIRECT_RF
        }
        if (activeRegion != BypassRegion.RUSSIA && indexForRegion(BypassRegion.RUSSIA).contains(ip)) {
            return RouteDecision.DIRECT_RF
        }

        return RouteDecision.VPN_TUNNEL
    }

    fun isTelegramIp(ipAddress: String): Boolean {
        val ip = CidrBlock.parseIpv4(ipAddress) ?: return false
        return telegramDcIndex.contains(ip)
    }

    fun isTelegramDomain(domain: String): Boolean {
        val normalized = domain.trim().lowercase().trimEnd('.')
        return matchesNormalizedSuffixSet(normalized, telegramDomains)
    }

    /**
     * Computes exact IPv4 routes to install into VpnService.Builder (Android <= 12 inverse routes):
     * Starts from 0.0.0.0/0, subtracts active regional GeoIP bypass CIDRs (safely compacted),
     * server IP, and user custom direct IPs, then explicitly re-ensures all Telegram DC CIDRs
     * and permitted user Force-VPN IPs are routed through VPN with longest-prefix priority.
     */
    fun computeEffectiveVpnRoutes(
        smartRfEnabled: Boolean,
        vpnServerIpv4: String? = null,
        bypassRegion: BypassRegion = BypassRegion.RUSSIA,
        extraDirectIpv4s: Set<String> = emptySet(),
        extraVpnIpv4s: Set<String> = emptySet(),
        allowOverrideRu: Boolean = false,
        vpnDnsIpv4s: Set<String> = emptySet(),
    ): List<CidrBlock> {
        val activeRegion = effectiveRegion(smartRfEnabled, bypassRegion, allowOverrideRu = allowOverrideRu)
        val disableGeoBypass = allowOverrideRu && activeRegion == BypassRegion.NONE
        val protectedGeoCidrs = if (disableGeoBypass) {
            emptyList()
        } else {
            kernelBypassCidrsForRegion(activeRegion, maxRoutes = 240)
        }

        val excludes = mutableListOf<CidrBlock>()
        // Always exclude official FPTN reserved subnets (LAN, TUN, server NAT) to prevent routing conflicts.
        excludes.addAll(officialReservedIpv4Cidrs)
        if (vpnServerIpv4 != null) {
            CidrBlock.parseIpv4(vpnServerIpv4)?.let { serverIp ->
                excludes.add(CidrBlock(serverIp, 32))
            }
        }
        excludes.addAll(protectedGeoCidrs)
        extraDirectIpv4s.forEach { ipStr ->
            val ip = CidrBlock.parseIpv4(ipStr) ?: return@forEach
            if (!telegramDcIndex.contains(ip) && ipStr != vpnServerIpv4) {
                excludes.add(CidrBlock(ip, 32))
            }
        }

        val routed = subtractCidrs(
            base = listOf(CidrBlock(0L, 0)),
            excludes = excludes.distinct(),
        ).toMutableList()

        // Always append explicit /32 routes for configured VPN DNS servers (critical when server DNS is in 172.16.0.0/12 or 10.10.0.0/16!)
        vpnDnsIpv4s.forEach { dnsIp ->
            if (dnsIp != vpnServerIpv4) {
                CidrBlock.parseIpv4(dnsIp)?.let { ip ->
                    routed.add(CidrBlock(ip, 32))
                }
            }
        }

        // Always append explicit Telegram DC routes to guarantee longest-prefix tunnel routing.
        routed.addAll(telegramDcCidrs)

        // Append user Force-VPN IPv4s with /32 longest-prefix priority (never routing VPN server IP or protected RU/regional GeoIP)
        extraVpnIpv4s.forEach { ipStr ->
            if (ipStr != vpnServerIpv4) {
                CidrBlock.parseIpv4(ipStr)?.let { ip ->
                    val isBlockedGeo = !disableGeoBypass && isProtectedGeoIpv4Long(ip, activeRegion)
                    if (!isBlockedGeo) {
                        routed.add(CidrBlock(ip, 32))
                    }
                }
            }
        }
        return routed
    }

    /**
     * Expands user/regional domain rules with `www.` variants so entering `example.ru`
     * also excludes `www.example.ru` when browsers redirect.
     * Always emits ALL bare root domains FIRST before appending `www.` variants so truncation
     * by [maxDomains] NEVER drops core root domains!
     */
    fun expandDomainVariants(domains: Set<String>, includeWww: Boolean = true): List<String> {
        val bareDomains = linkedSetOf<String>()
        domains.forEach { raw ->
            val clean = normalizeDomainRule(raw) ?: return@forEach
            bareDomains.add(clean)
        }
        if (!includeWww) return bareDomains.toList()
        val result = linkedSetOf<String>()
        result.addAll(bareDomains)
        bareDomains.forEach { clean ->
            if (!clean.startsWith("www.") && clean.count { it == '.' } == 1) {
                result.add("www.$clean")
            }
        }
        return result.toList()
    }

    fun resolveDomainsToIpv4s(domains: Set<String>, maxDomains: Int = 48): Set<String> {
        if (domains.isEmpty()) return emptySet()
        val resolved = linkedSetOf<String>()
        expandDomainVariants(domains, includeWww = true).take(maxDomains).forEach { clean ->
            try {
                InetAddress.getAllByName(clean)
                    .filterIsInstance<Inet4Address>()
                    .take(4)
                    .forEach { addr ->
                        addr.hostAddress?.let { ip ->
                            if (CidrBlock.parseIpv4(ip) != null) resolved.add(ip)
                        }
                    }
            } catch (_: Exception) {
                // Ignore unresolvable domains gracefully
            }
        }
        return resolved
    }

    /**
     * Fast bounded parallel DNS resolution for pre-populating direct/VPN routes on tunnel startup.
     * Supports injecting a physical-network resolver (`network.getAllByName`) so Russian/local GeoDNS
     * returns true local IPv4s before the TUN interface activates.
     */
    suspend fun resolveDomainsToIpv4sParallel(
        domains: Set<String>,
        includeWww: Boolean = true,
        maxDomains: Int = 220,
        totalTimeoutMs: Long = 2_200L,
        maxConcurrency: Int = 24,
        hostResolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
    ): Set<String> {
        if (domains.isEmpty()) return emptySet()
        val targets = expandDomainVariants(domains, includeWww = includeWww).take(maxDomains)
        if (targets.isEmpty()) return emptySet()

        val resolved = java.util.Collections.synchronizedSet(linkedSetOf<String>())
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 32))
        withTimeoutOrNull(totalTimeoutMs) {
            coroutineScope {
                targets.map { host ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            try {
                                hostResolver(host)
                                    .filterIsInstance<Inet4Address>()
                                    .take(4)
                                    .forEach { addr ->
                                        addr.hostAddress?.let { ip ->
                                            if (CidrBlock.parseIpv4(ip) != null) resolved.add(ip)
                                        }
                                    }
                            } catch (_: Exception) {
                                // Ignore individual DNS timeouts/NXDOMAIN
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        return synchronized(resolved) { resolved.toSet() }
    }

    /**
     * Exact binary prefix subtraction on IPv4 CIDR space.
     */
    fun subtractCidrs(base: List<CidrBlock>, excludes: List<CidrBlock>): List<CidrBlock> {
        var current = base
        for (exclude in excludes) {
            val next = mutableListOf<CidrBlock>()
            for (block in current) {
                next.addAll(subtractSingle(block, exclude))
            }
            current = next
        }
        return current
    }

    private fun subtractSingle(block: CidrBlock, exclude: CidrBlock): List<CidrBlock> {
        if (exclude.endIp < block.startIp || exclude.startIp > block.endIp) {
            return listOf(block)
        }
        if (exclude.startIp <= block.startIp && exclude.endIp >= block.endIp) {
            return emptyList()
        }
        if (block.prefixLength >= 32) {
            return emptyList()
        }

        val nextPrefix = block.prefixLength + 1
        val bit = 1L shl (32 - nextPrefix)
        val left = CidrBlock(block.startIp, nextPrefix)
        val right = CidrBlock(block.startIp or bit, nextPrefix)
        return subtractSingle(left, exclude) + subtractSingle(right, exclude)
    }

    fun resolveHostToIpv4(host: String): String? {
        if (CidrBlock.parseIpv4(host) != null) return host
        return try {
            InetAddress.getAllByName(host)
                .firstOrNull { it is Inet4Address }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }
}
