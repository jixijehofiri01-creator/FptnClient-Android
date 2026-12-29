package com.example.domain.routing

import android.content.Context
import android.content.pm.PackageManager
import com.example.R

/**
 * Mandatory built-in Russian app exclusion protection (silently embedded at runtime, no external updater UI):
 * - Ensures Moscow/regional school apps (МЭШ / Дневник МЭШ / Сферум / Моя Школа), Russian banks,
 *   government services (Госуслуги / Налоги / Госключ), carriers, marketplaces, RuStore, MAX (oneme),
 *   and domestic utilities ALWAYS bypass VPN automatically.
 * - Always unions `R.array.always_excluded_apps` with the baked-in mandatory RU prefix catalog so
 *   newly added RU apps (like `ru.mes.*`, `ru.mos.*`, `ru.oneme.*`, `ru.vk.store`) are NEVER missed!
 * - Telegram (`org.telegram.*`, `tw.nekomimi.*`, `com.exteragram.*`, `app.nicegram.*`, etc.) is NEVER
 *   included here so Telegram traffic always stays inside the encrypted VPN tunnel.
 */
object ProtectedRuApps {

    /**
     * Comprehensive baked-in Russian app package prefixes (silent, automatic, zero user config needed).
     * Always merged with `R.array.always_excluded_apps`!
     */
    val extraMandatoryRuPrefixes: Set<String> = linkedSetOf(
        // Education & Moscow / Regional portals (МЭШ, Дневник МЭШ, Моя Школа, Сферум)
        "ru.mes",
        "ru.mes.dnevnik",
        "ru.mes.dnevnik.fgis",
        "ru.mes.library",
        "ru.mos",
        "ru.mos.dnevnik",
        "ru.mos.mesh",
        "ru.mos.school",
        "ru.mos.emk",
        "ru.mos.app",
        "ru.mos.dit",
        "ru.mos.parking",
        "ru.mos.transport",
        "ru.mosreg",
        "ru.dnevnik",
        "ru.edu",
        "ru.sferum",
        "ru.uchi",
        "ru.foxford",
        "ru.netcity",
        "ru.eljur",
        // Government, Tax, Post, Transport, Signatures
        "ru.rostel",
        "ru.gosuslugi",
        "ru.goskey",
        "ru.nalog",
        "ru.fns",
        "ru.fssp",
        "ru.pfrf",
        "ru.sfr",
        "ru.gibdd",
        "ru.mvd",
        "ru.mchs",
        "ru.pochta",
        "ru.russianpost",
        "ru.rzd",
        "ru.tutu",
        "ru.aeroflot",
        "ru.s7",
        "ru.pobeda",
        "ru.uralairlines",
        "ru.aviasales",
        "ru.ostrovok",
        "ru.yandex.taxi",
        "ru.yandex.go",
        "ru.yandex.metro",
        "ru.yandex.maps",
        "ru.yandex.navigator",
        "ru.dublgis",
        "ru.2gis",
        // Domestic App Stores, Messengers (MAX / VK / OK / Mail)
        "ru.vk.store",
        "ru.rustore",
        "ru.oneme",
        "ru.oneme.app",
        "ru.max.messenger",
        "ru.vk",
        "com.vkontakte",
        "ru.ok",
        "ru.mail",
        "ru.my.mail",
        // Russian Banks & Payment Systems (Сбер, Т-Банк, ВТБ, Альфа, ГПБ, ПСБ, МИР, СБП, Домклик)
        "ru.sberbank",
        "ru.sberbankmobile",
        "ru.sber",
        "ru.sberdevices",
        "ru.domclick",
        "ru.tbank",
        "ru.tinkoff",
        "com.idamob.tinkoff",
        "ru.vtb",
        "ru.vtb24",
        "ru.alfabank",
        "ru.gazprombank",
        "ru.raiffeisen",
        "ru.raiffeisennews",
        "ru.pochtabank",
        "ru.psbank",
        "ru.mtsbank",
        "ru.open.bank",
        "com.openbank",
        "ru.sovcombank",
        "ru.rosbank",
        "ru.rshb",
        "ru.mkb",
        "ru.unicredit",
        "ru.uralsib",
        "ru.otpbank",
        "ru.rencredit",
        "ru.homecredit",
        "ru.akbars",
        "ru.ubrr",
        "ru.bspb",
        "ru.yoomoney",
        "ru.mirpay",
        "ru.nspk",
        "ru.sbp",
        "ru.qiwi",
        "ru.bcs",
        "ru.finam",
        // Marketplaces, Retail, Food & Delivery
        "ru.ozon",
        "ru.wildberries",
        "com.wildberries",
        "ru.avito",
        "com.avito",
        "ru.yandex.market",
        "ru.megamarket",
        "ru.sbermarket",
        "ru.kuper",
        "ru.samokat",
        "ru.vkusvill",
        "ru.magnit",
        "ru.lenta",
        "ru.pyaterochka",
        "ru.perekrestok",
        "ru.x5",
        "ru.dixy",
        "ru.okey",
        "ru.auchan",
        "ru.metrocc",
        "ru.mosmetro",
        "ru.fixprice",
        "ru.dns",
        "ru.mvideo",
        "ru.eldorado",
        "ru.citilink",
        "ru.lamoda",
        "ru.detmir",
        "ru.goldapple",
        "ru.letu",
        "ru.rivegauche",
        "ru.sportmaster",
        "ru.lemanapro",
        "ru.leroymerlin",
        "ru.petrovich",
        "ru.vseinstrumenti",
        "ru.cdek",
        "ru.boxberry",
        "ru.dodo",
        "ru.burgerking",
        "ru.vkusnoitochka",
        "ru.deliveryclub",
        "ru.eda",
        "ru.apteka",
        "ru.eapteka",
        "ru.zdravcity",
        // Carriers & ISPs
        "ru.mts",
        "ru.megafon",
        "ru.beeline",
        "ru.tele2",
        "ru.t2",
        "ru.yota",
        "ru.rt",
        "ru.rostelecom",
        "ru.domru",
        "ru.mgts",
        "ru.tinkoff.mobile",
        "ru.sbermobile",
        // Russian Media, Classifieds, Job, Auto, Security, Utilities
        "ru.yandex",
        "com.yandex",
        "ru.kinopoisk",
        "ru.rutube",
        "ru.ivi",
        "ru.okko",
        "ru.wink",
        "ru.kion",
        "ru.premier",
        "ru.start.android",
        "ru.litres",
        "ru.litnet",
        "ru.hh",
        "ru.superjob",
        "ru.rabota",
        "ru.cian",
        "ru.domofond",
        "ru.auto.ara",
        "ru.drom",
        "ru.drive2",
        "ru.gismeteo",
        "ru.kaspersky",
        "ru.drweb",
        "ru.lesta",
        "ru.astrum",
    )

    /**
     * Explicit exceptions that MUST NEVER be trapped by vendor prefixes (e.g., `com.yandex` must
     * NEVER lock out Yandex Browser, and no browser, VPN client, or Telegram fork may ever be
     * forced out of the VPN tunnel!). Merged with `R.array.app_exclusion_exceptions`.
     */
    val hardcodedExceptions: Set<String> = linkedSetOf(
        // Browsers (critical: com.yandex.browser* must bypass the com.yandex prefix!)
        "com.yandex.browser",
        "com.yandex.browser.beta",
        "com.yandex.browser.alpha",
        "com.yandex.browser.lite",
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "com.opera.browser",
        "com.opera.gx",
        "com.brave.browser",
        "com.vivaldi.browser",
        "mark.via.gp",
        "mark.via",
        "com.microsoft.emmx",
        "com.duckduckgo.mobile.android",
        "org.torproject.torbrowser",
        "com.kiwibrowser.browser",
        "com.sec.android.app.sbrowser",
        "com.mi.globalbrowser",
        "com.mycompany.app.soulbrowser",
        // Secondary VPN / Proxy clients (never block chaining!)
        "org.amnezia.vpn",
        "com.wireguard.android",
        "com.v2ray.ang",
        "moe.nb4a",
        "app.hiddify.com",
        "io.nekohasekai.sfa",
        "com.github.kr328.clash",
        "com.github.metacubex.clash.meta",
        "de.blinkt.openvpn",
        "org.outline.android.client",
        "com.cloudflare.onedotonedotonedotone",
        "com.adguard.vpn",
        "net.mullvad.mullvadvpn",
        "ch.protonvpn.android",
        // Telegram & official exceptions
        "org.telegram",
        "tw.nekomimi",
        "com.exteragram",
        "app.nicegram",
        "com.radolyn.ayugram",
        "com.perm.kate_new_6",
        "io.github",
        "ru.radioplayer",
    )

    // Backwards-compatible alias for unit tests and direct inspection
    val fallbackPrefixes: Set<String> = extraMandatoryRuPrefixes

    enum class ProtectedRuleCategory(
        val titleRu: String,
        val titleEn: String,
    ) {
        GOV_EDUCATION("Госуслуги и образование", "Gov & Education"),
        BANKS_PAYMENTS("Банки и платежи", "Banks & Payments"),
        MARKETPLACES_RETAIL("Маркетплейсы и магазины", "Marketplaces & Retail"),
        CARRIERS_TRANSIT("Операторы и транспорт", "Carriers & Transit"),
        SERVICES_MEDIA("Российские сервисы и медиа", "RU Services & Media"),
    }

    @Volatile
    private var cachedExcludedPrefixes: Set<String>? = null

    @Volatile
    private var cachedExceptionPrefixes: Set<String>? = null

    private fun matchesPrefixSet(pkg: String, prefixes: Collection<String>): Boolean {
        return prefixes.any { rawRule ->
            val rule = rawRule.trim().lowercase()
            if (rule.isEmpty()) return@any false
            val cleanPrefix = rule.removeSuffix(".*").removeSuffix(".")
            pkg == cleanPrefix || pkg.startsWith("$cleanPrefix.")
        }
    }

    private val telegramClientPrefixes = setOf(
        "org.telegram.messenger",
        "org.telegram.plus",
        "org.thunderdog.challegram",
        "tw.nekomimi.nekogram",
        "nekox.messenger",
        "com.exteragram.messenger",
        "com.radolyn.ayugram",
        "uz.unnarsx.cherrygram",
        "org.vidogram.messenger",
        "app.nicegram",
        "xyz.nextalone.nagram",
        "org.forkclient.messenger",
        "it.owlgram.android",
        "com.ime.android",
        "org.telegram.biftogram",
    )

    /**
     * Checks whether [packageName] is explicitly exempted (browsers like Yandex Browser,
     * secondary VPN apps, Telegram clients, or `app_exclusion_exceptions.xml`).
     */
    fun isExplicitlyExempted(
        packageName: String,
        exceptionPrefixes: Collection<String> = hardcodedExceptions,
    ): Boolean {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return false
        if (matchesPrefixSet(pkg, telegramClientPrefixes)) {
            return true
        }
        return matchesPrefixSet(pkg, exceptionPrefixes)
    }

    /**
     * Exact package matches and wildcard prefixes that are ALWAYS considered Russian protected apps
     * (never matching browsers, secondary VPN apps, Telegram, or foreign apps).
     */
    fun isProtectedPackage(
        packageName: String,
        excludedPrefixes: Collection<String> = extraMandatoryRuPrefixes,
        exceptionPrefixes: Collection<String> = hardcodedExceptions,
    ): Boolean {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return false
        if (isExplicitlyExempted(pkg, exceptionPrefixes)) return false
        return matchesPrefixSet(pkg, excludedPrefixes)
    }

    /**
     * Classifies a protected Russian app package into a human-readable category for transparent UI display.
     */
    fun categorizePackage(packageName: String): ProtectedRuleCategory {
        val pkg = packageName.trim().lowercase()
        return when {
            pkg.contains("gosuslugi") || pkg.contains("goskey") || pkg.contains("nalog") ||
                pkg.contains("fns") || pkg.contains("fssp") || pkg.contains("gibdd") ||
                pkg.contains("mvd") || pkg.contains("mes.") || pkg.startsWith("ru.mes") ||
                pkg.contains("mos.") || pkg.startsWith("ru.mos") || pkg.contains("dnevnik") ||
                pkg.contains("sferum") || pkg.contains("school") || pkg.contains("edu") ||
                pkg.contains("emias") || pkg.contains("rostel") || pkg.contains("rosreestr") ||
                pkg.contains("eljur") || pkg.contains("uchi") || pkg.contains("foxford") ->
                ProtectedRuleCategory.GOV_EDUCATION

            pkg.contains("bank") || pkg.contains("sber") || pkg.contains("tinkoff") ||
                pkg.contains("tbank") || pkg.contains("vtb") || pkg.contains("alfa") ||
                pkg.contains("raiffeisen") || pkg.contains("yoomoney") || pkg.contains("yoo.money") ||
                pkg.contains("mirpay") || pkg.contains("nspk") || pkg.contains("sbp") ||
                pkg.contains("qiwi") || pkg.contains("domclick") || pkg.contains("bcs") ||
                pkg.contains("finam") || pkg.contains("credit") || pkg.contains("pay") ||
                pkg.contains("zaim") || pkg.contains("zaym") || pkg.contains("insur") ->
                ProtectedRuleCategory.BANKS_PAYMENTS

            pkg.contains("ozon") || pkg.contains("wildberries") || pkg.contains("wb.") ||
                pkg.startsWith("ru.wb") || pkg.contains("avito") || pkg.contains("market") ||
                pkg.contains("magnit") || pkg.contains("lenta") || pkg.contains("pyaterochka") ||
                pkg.contains("perekrestok") || pkg.contains("x5") || pkg.contains("dixy") ||
                pkg.contains("vkusvill") || pkg.contains("samokat") || pkg.contains("kuper") ||
                pkg.contains("lamoda") || pkg.contains("detmir") || pkg.contains("mvideo") ||
                pkg.contains("dns") || pkg.contains("citilink") || pkg.contains("eldorado") ||
                pkg.contains("apteka") || pkg.contains("goldapple") || pkg.contains("sportmaster") ||
                pkg.contains("dodo") || pkg.contains("eda") || pkg.contains("delivery") ->
                ProtectedRuleCategory.MARKETPLACES_RETAIL

            pkg.contains("mts") || pkg.contains("megafon") || pkg.contains("beeline") ||
                pkg.contains("tele2") || pkg.startsWith("ru.t2") || pkg.contains("yota") ||
                pkg.contains("rostelecom") || pkg.startsWith("ru.rt") || pkg.contains("domru") ||
                pkg.contains("mgts") || pkg.contains("rzd") || pkg.contains("pochta") ||
                pkg.contains("russianpost") || pkg.contains("cdek") || pkg.contains("boxberry") ||
                pkg.contains("aeroflot") || pkg.contains("pobeda") || pkg.contains("s7") ||
                pkg.contains("taxi") || pkg.contains("metro") || pkg.contains("tutu") ||
                pkg.contains("aviasales") || pkg.contains("2gis") || pkg.contains("dublgis") ||
                pkg.contains("navigator") || pkg.contains("maps") ->
                ProtectedRuleCategory.CARRIERS_TRANSIT

            else -> ProtectedRuleCategory.SERVICES_MEDIA
        }
    }

    /**
     * Loads exception prefixes by combining `R.array.app_exclusion_exceptions` with [hardcodedExceptions].
     */
    fun loadExceptionPrefixes(context: Context): Set<String> {
        cachedExceptionPrefixes?.let { return it }
        val fromXml = runCatching {
            context.resources.getStringArray(R.array.app_exclusion_exceptions)
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
        return LinkedHashSet<String>(fromXml.size + hardcodedExceptions.size).apply {
            addAll(hardcodedExceptions)
            addAll(fromXml)
        }.also { cachedExceptionPrefixes = it }
    }

    /**
     * Loads the mandatory Russian exclusion rules by ALWAYS combining `R.array.always_excluded_apps`
     * with our baked-in [extraMandatoryRuPrefixes] so newly added RU apps (МЭШ, MAX, RuStore, banks,
     * marketplaces, gov) are protected immediately without any manual database updates.
     */
    fun loadExcludedPrefixes(context: Context): Set<String> {
        cachedExcludedPrefixes?.let { return it }
        val fromXml = runCatching {
            context.resources.getStringArray(R.array.always_excluded_apps)
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
        return LinkedHashSet<String>(fromXml.size + extraMandatoryRuPrefixes.size).apply {
            addAll(fromXml)
            addAll(extraMandatoryRuPrefixes)
        }.also { cachedExcludedPrefixes = it }
    }

    private const val INSTALLED_CACHE_TTL_MS = 60_000L

    @Volatile
    private var cachedInstalledProtected: Set<String>? = null

    @Volatile
    private var cachedInstalledProtectedAtMs: Long = 0L

    fun invalidateInstalledCache() {
        cachedInstalledProtected = null
        cachedInstalledProtectedAtMs = 0L
    }

    /**
     * Resolves all currently installed packages on the device that match the mandatory protected
     * Russian exclusion list (for VpnService.Builder.addDisallowedApplication & Root UID bypass).
     * Uses flag `0` (skipping heavy manifest metadata deserialization) + a 60s in-memory cache so
     * VPN connects and server switches never stall on PackageManager Binder IPC.
     */
    fun resolveInstalledProtectedPackages(context: Context, forceRefresh: Boolean = false): Set<String> {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = cachedInstalledProtected
            if (cached != null && (now - cachedInstalledProtectedAtMs) < INSTALLED_CACHE_TTL_MS) {
                return cached
            }
        }
        val prefixes = loadExcludedPrefixes(context)
        val exceptions = loadExceptionPrefixes(context)
        val result = linkedSetOf<String>()
        runCatching {
            val pm = context.packageManager
            val installed = pm.getInstalledApplications(0)
            for (appInfo in installed) {
                val pkg = appInfo.packageName ?: continue
                if (isProtectedPackage(pkg, prefixes, exceptions)) {
                    result.add(pkg)
                }
            }
        }
        // Also explicitly probe key exact package IDs (e.g. МЭШ / MAX / RuStore / Gosuslugi) in case
        // package visibility filters omit them from bulk enumeration on non-Root Android 11+!
        val explicitProbePackages = listOf(
            "ru.mes.dnevnik",
            "ru.mes.dnevnik.fgis",
            "ru.mes.library",
            "ru.mos.dnevnik",
            "ru.mos.mesh",
            "ru.mos.school",
            "ru.mos.edu",
            "ru.mos.library",
            "ru.mos.student",
            "ru.mos.parent",
            "ru.mos.teacher",
            "ru.mos.app",
            "ru.mos.emk",
            "ru.dit.mesh",
            "ru.dit.dnevnik",
            "ru.dit.mos",
            "ru.school.mos",
            "ru.oneme.app",
            "ru.vk.store",
            "ru.rostel",
            "ru.goskey",
            "ru.sberbankmobile",
            "com.idamob.tinkoff.android",
            "ru.vtb24.mobilebanking.android",
            "ru.alfabank.mobile.android",
            "ru.ozon.app.android",
            "com.wildberries.ru",
            "com.avito.android",
        )
        val pm = context.packageManager
        for (pkg in explicitProbePackages) {
            if (pkg in result) continue
            val exists = runCatching {
                pm.getApplicationInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (exists && isProtectedPackage(pkg, prefixes, exceptions)) {
                result.add(pkg)
            }
        }
        val snapshot = result.toSet()
        cachedInstalledProtected = snapshot
        cachedInstalledProtectedAtMs = now
        return snapshot
    }

    /** Backwards-compatible alias delegating to [resolveInstalledProtectedPackages]. */
    fun resolveProtectedPackagesOnDevice(context: Context): Set<String> =
        resolveInstalledProtectedPackages(context)

    /** Returns the total number of merged mandatory RU exclusion rules (XML + baked-in). */
    fun getRuleCount(context: Context): Int = loadExcludedPrefixes(context).size

    /** Checks whether [packageName] matches the built-in mandatory RU prefixes (respecting exceptions). */
    fun isProtected(packageName: String): Boolean =
        isProtectedPackage(packageName, extraMandatoryRuPrefixes, hardcodedExceptions)

    /** Checks whether [packageName] matches the merged XML + built-in mandatory RU prefixes (respecting exceptions). */
    fun isProtected(context: Context, packageName: String): Boolean =
        isProtectedPackage(packageName, loadExcludedPrefixes(context), loadExceptionPrefixes(context))
}
