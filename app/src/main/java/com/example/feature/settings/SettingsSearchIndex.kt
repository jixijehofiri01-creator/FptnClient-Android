package com.example.feature.settings

import com.example.navigation.FptnRoutes

/**
 * Icon category key for [SettingsSearchItem] so the index stays pure Kotlin (unit-testable without Compose).
 */
enum class SettingsSearchIcon {
    TOKENS,
    PRESETS,
    OVERRIDES,
    BYPASS,
    DNS,
    TUNNELING,
    SERVER_ROUTING,
    ADAWAY,
    ROOT,
    HOTSPOT,
    STABILITY,
    APPEARANCE,
    PERMISSIONS,
    LOGS,
    BACKUP,
    HELP,
}

/**
 * A single searchable setting entry spanning all sub-screens.
 * Always indexed in BOTH Russian and English + colloquial/technical aliases regardless of active app language.
 */
data class SettingsSearchItem(
    val id: String,
    val route: String,
    val icon: SettingsSearchIcon,
    val titleRu: String,
    val titleEn: String,
    val subtitleRu: String,
    val subtitleEn: String,
    val sectionRu: String,
    val sectionEn: String,
    val keywords: List<String>,
    val requiresDisconnectedVpn: Boolean = false,
) {
    fun localizedTitle(isRu: Boolean): String = if (isRu) titleRu else titleEn
    fun localizedSubtitle(isRu: Boolean): String = if (isRu) subtitleRu else subtitleEn
    fun localizedSection(isRu: Boolean): String = if (isRu) sectionRu else sectionEn
}

/**
 * Multilingual Android System Settings–style index across every settings screen in the app.
 * Typing Russian, English, or transliterated technical terms finds the right setting regardless of active UI locale.
 */
object SettingsSearchIndex {

    val allItems: List<SettingsSearchItem> = listOf(
        // ── Tokens & Servers ─────────────────────────────────────────────────
        SettingsSearchItem(
            id = "tokens_profiles",
            route = FptnRoutes.SETTINGS_TOKENS,
            icon = SettingsSearchIcon.TOKENS,
            titleRu = "Токены и профили серверов",
            titleEn = "Tokens & server profiles",
            subtitleRu = "Добавление fptn:// и fptnb:// токенов, QR-код, список серверов",
            subtitleEn = "Add fptn:// & fptnb:// tokens, QR scanner, manage servers",
            sectionRu = "Подключение",
            sectionEn = "Connection",
            keywords = listOf(
                "токен", "токены", "ключ", "ключи", "профиль", "профили", "подписка",
                "сервер", "серверы", "импорт", "qr", "кьюар", "fptn", "fptnb",
                "token", "tokens", "key", "keys", "profile", "profiles", "server", "servers", "import", "scan",
            ),
        ),
        // ── Network Presets & Manual Overrides ───────────────────────────────
        SettingsSearchItem(
            id = "network_presets",
            route = FptnRoutes.SETTINGS_PRESETS,
            icon = SettingsSearchIcon.PRESETS,
            titleRu = "Пресеты сетей (Wi-Fi / 4G / 5G)",
            titleEn = "Network presets (Wi-Fi / Cellular)",
            subtitleRu = "Автопрофили обхода и параметров для Wi-Fi и мобильной сети",
            subtitleEn = "Auto-applied bypass & stability profiles for Wi-Fi and cellular",
            sectionRu = "Автоматизация",
            sectionEn = "Automation",
            keywords = listOf(
                "пресет", "пресеты", "профиль сети", "вайфай", "вай фай", "мобильная сеть",
                "lte", "4g", "5g", "wifi", "wi-fi", "cellular", "mobile", "preset", "presets",
                "автопереключение", "auto switch", "network profile",
            ),
        ),
        SettingsSearchItem(
            id = "manual_overrides",
            route = FptnRoutes.SETTINGS_OVERRIDES,
            icon = SettingsSearchIcon.OVERRIDES,
            titleRu = "Ручные фиксации настроек",
            titleEn = "Manual setting locks",
            subtitleRu = "Закреплённые вручную SNI, DNS и методы, защищённые от автоперезаписи",
            subtitleEn = "Parameters locked manually so presets and rotation will not overwrite them",
            sectionRu = "Автоматизация",
            sectionEn = "Automation",
            keywords = listOf(
                "ручные", "фиксация", "закреплено", "замок", "переопределение", "сброс ручных",
                "override", "overrides", "manual", "lock", "locked", "pin", "pinned", "reset manual",
            ),
        ),
        // ── Bypass, Camouflage & Daily 24h SNI Rotation ──────────────────────
        SettingsSearchItem(
            id = "bypass_sni_host",
            route = FptnRoutes.SETTINGS_BYPASS,
            icon = SettingsSearchIcon.BYPASS,
            titleRu = "SNI маскировка (домен прикрытия)",
            titleEn = "SNI camouflage domain",
            subtitleRu = "Выбор домена для маскировки TLS-рукопожатия от DPI",
            subtitleEn = "Choose decoy domain to disguise TLS handshake from DPI",
            sectionRu = "Обход блокировок",
            sectionEn = "Bypass & Camouflage",
            keywords = listOf(
                "sni", "сни", "маскировка", "домен", "прикрытие", "обход", "дпи", "dpi",
                "тспу", "tspu", "ркн", "rkn", "camouflage", "decoy", "tls", "utls", "handshake",
                "bypass", "цензура", "censorship", "белый список", "whitelist",
            ),
            requiresDisconnectedVpn = false,
        ),
        SettingsSearchItem(
            id = "bypass_daily_sni_rotation",
            route = FptnRoutes.SETTINGS_BYPASS,
            icon = SettingsSearchIcon.BYPASS,
            titleRu = "Автосмена SNI каждые 24 часа",
            titleEn = "Auto-rotate SNI every 24 hours",
            subtitleRu = "Ежедневная автоматическая ротация SNI-маскировки (вкл. по умолчанию)",
            subtitleEn = "Automatic daily SNI camouflage rotation every 24h (enabled by default)",
            sectionRu = "Обход блокировок",
            sectionEn = "Bypass & Camouflage",
            keywords = listOf(
                "24", "24ч", "24h", "сутки", "ежедневно", "ротация", "автосмена", "смена sni",
                "daily", "rotate", "rotation", "auto rotate", "auto-rotate", "sni", "сни", "маскировка",
            ),
        ),
        SettingsSearchItem(
            id = "bypass_method",
            route = FptnRoutes.SETTINGS_BYPASS,
            icon = SettingsSearchIcon.BYPASS,
            titleRu = "Метод обхода (OBFUSCATION / SNI / REALITY)",
            titleEn = "Bypass method (OBFUSCATION / SNI / REALITY)",
            subtitleRu = "Протокол обхода блокировок, совместимый с оригинальным FPTN",
            subtitleEn = "Anti-censorship handshake protocol compatible with official FPTN",
            sectionRu = "Обход блокировок",
            sectionEn = "Bypass & Camouflage",
            keywords = listOf(
                "метод", "обфускация", "obfuscation", "reality", "реалити", "sni", "сни",
                "sni_reality", "протокол", "protocol", "bypass", "обход", "dpi", "дпи",
                "chrome", "firefox", "safari", "fingerprint", "отпечаток", "utls",
            ),
            requiresDisconnectedVpn = false,
        ),
        SettingsSearchItem(
            id = "bypass_sliding_tunnel",
            route = FptnRoutes.SETTINGS_BYPASS,
            icon = SettingsSearchIcon.BYPASS,
            titleRu = "Скользящий туннель (Sliding Tunnel)",
            titleEn = "Sliding Tunnel (TCP/WebSocket)",
            subtitleRu = "Оптимизация фрагментации и устойчивости туннеля под ТСПУ",
            subtitleEn = "Anti-throttling tunnel framing and fragmentation resilience",
            sectionRu = "Обход блокировок",
            sectionEn = "Bypass & Camouflage",
            keywords = listOf(
                "скользящий", "туннель", "sliding", "tunnel", "фрагментация", "fragment",
                "websocket", "ws", "wss", "тспу", "throttling", "замедление",
            ),
            requiresDisconnectedVpn = false,
        ),
        SettingsSearchItem(
            id = "bypass_mtu_ipv6",
            route = FptnRoutes.SETTINGS_BYPASS,
            icon = SettingsSearchIcon.BYPASS,
            titleRu = "MTU туннеля и поддержка IPv6",
            titleEn = "Tunnel MTU & IPv6 support",
            subtitleRu = "Размер пакета TUN (1280–1500) и маршрутизация IPv6",
            subtitleEn = "TUN packet size (1280–1500) and IPv6 routing inside VPN",
            sectionRu = "Обход блокировок",
            sectionEn = "Bypass & Camouflage",
            keywords = listOf(
                "mtu", "мту", "пакет", "размер пакета", "ipv6", "ипв6", "ip6", "tun", "туннель",
                "packet", "size", "фрагментация",
            ),
            requiresDisconnectedVpn = false,
        ),
        // ── DNS ──────────────────────────────────────────────────────────────
        SettingsSearchItem(
            id = "dns_mode_doh",
            route = FptnRoutes.SETTINGS_DNS,
            icon = SettingsSearchIcon.DNS,
            titleRu = "DNS, DoH / DoT и Smart DNS",
            titleEn = "DNS, DoH / DoT & Smart DNS",
            subtitleRu = "DNS сервера VPN, AdGuard DNS, Cloudflare, свой DoH / IPv4",
            subtitleEn = "VPN DNS, AdGuard DNS, Cloudflare, custom DoH / DoT / IPv4",
            sectionRu = "DNS и адресация",
            sectionEn = "DNS & Naming",
            keywords = listOf(
                "dns", "днс", "doh", "dot", "doq", "adguard", "адгард", "cloudflare", "1.1.1.1",
                "8.8.8.8", "google dns", "smart dns", "умный днс", "резолвер", "resolver",
                "custom dns", "свой днс", "ipv4", "квад9", "quad9", "nextdns",
            ),
            requiresDisconnectedVpn = false,
        ),
        // ── Split Tunneling ──────────────────────────────────────────────────
        SettingsSearchItem(
            id = "split_tunneling_apps",
            route = FptnRoutes.SETTINGS_TUNNELING,
            icon = SettingsSearchIcon.TUNNELING,
            titleRu = "Раздельное туннелирование приложений",
            titleEn = "Per-app split tunneling",
            subtitleRu = "Белый и чёрный список приложений в обход или через VPN",
            subtitleEn = "Include or exclude specific Android apps from the VPN tunnel",
            sectionRu = "Маршрутизация",
            sectionEn = "Routing",
            keywords = listOf(
                "раздельное", "туннелирование", "приложения", "исключения", "список приложений",
                "split", "tunneling", "per-app", "per app", "apps", "exclude", "include",
                "whitelist", "blacklist", "белый список", "чёрный список", "банки", "госуслуги",
            ),
            requiresDisconnectedVpn = false,
        ),
        SettingsSearchItem(
            id = "split_tunneling_domains",
            route = FptnRoutes.SETTINGS_TUNNELING,
            icon = SettingsSearchIcon.TUNNELING,
            titleRu = "Исключения доменов и локальных сетей",
            titleEn = "Domain & LAN bypass rules",
            subtitleRu = "Прямой доступ к сайтам .ru, локальной сети и подсетям",
            subtitleEn = "Direct bypass for regional domains, local LAN, and custom CIDRs",
            sectionRu = "Маршрутизация",
            sectionEn = "Routing",
            keywords = listOf(
                "домены", "сайты", "ру", "ru", "lan", "локальная сеть", "подсети", "cidr",
                "domain", "domains", "bypass", "direct", "напрямую", "исключения сайтов",
            ),
            requiresDisconnectedVpn = false,
        ),
        // ── Per-Server Routing ───────────────────────────────────────────────
        SettingsSearchItem(
            id = "per_server_routing",
            route = FptnRoutes.SETTINGS_SERVER_ROUTING,
            icon = SettingsSearchIcon.SERVER_ROUTING,
            titleRu = "Маршрутизация по серверам",
            titleEn = "Per-server routing rules",
            subtitleRu = "Отдельные серверы для выбранных сайтов, экосистем и приложений",
            subtitleEn = "Route specific domains, ecosystems, and apps via dedicated servers",
            sectionRu = "Маршрутизация",
            sectionEn = "Routing",
            keywords = listOf(
                "маршрутизация", "правила", "экосистемы", "youtube", "discord", "github", "сервер для сайта",
                "server routing", "per-server", "multi-server", "routing", "rules", "domains",
            ),
        ),
        // ── AdAway Ad Blocker & DNS Log ──────────────────────────────────────
        SettingsSearchItem(
            id = "adaway_blocker",
            route = FptnRoutes.SETTINGS_ADAWAY,
            icon = SettingsSearchIcon.ADAWAY,
            titleRu = "AdAway блокировка рекламы (VPN и Root)",
            titleEn = "AdAway ad blocker (VPN & Root)",
            subtitleRu = "Фильтрация рекламы и трекеров без Root через VPN или через /etc/hosts",
            subtitleEn = "Block ads & trackers without Root via VPN DNS or via Root hosts file",
            sectionRu = "Блокировка рекламы",
            sectionEn = "Ad Blocking",
            keywords = listOf(
                "adaway", "адавей", "адэвей", "реклама", "блокировщик", "блокировка рекламы",
                "трекеры", "баннеры", "hosts", "хостс", "adblock", "ad block", "ads", "tracker",
                "trackers", "telemetry", "телеметрия", "списки", "фильтры",
            ),
        ),
        SettingsSearchItem(
            id = "adaway_dns_log",
            route = FptnRoutes.SETTINGS_ADAWAY,
            icon = SettingsSearchIcon.ADAWAY,
            titleRu = "Журнал DNS-запросов (AdAway)",
            titleEn = "AdAway DNS request log",
            subtitleRu = "Живой лог обращений к доменам, блокировка и разрешение в 1 клик",
            subtitleEn = "Live DNS query monitor with 1-tap block, allow, wildcard & redirect",
            sectionRu = "Блокировка рекламы",
            sectionEn = "Ad Blocking",
            keywords = listOf(
                "dns лог", "днс лог", "запросы", "журнал dns", "монитор dns", "dns log",
                "dns queries", "blocked", "allowed", "wildcard", "redirect", "adaway", "реклама",
            ),
        ),
        // ── Root Mode ────────────────────────────────────────────────────────
        SettingsSearchItem(
            id = "root_mode",
            route = FptnRoutes.SETTINGS_ROOT,
            icon = SettingsSearchIcon.ROOT,
            titleRu = "Root-режим (Magisk / KernelSU / APatch)",
            titleEn = "Root mode (Magisk / KernelSU / APatch)",
            subtitleRu = "Системный TUN, iptables, обход ограничений Android и цепочка VPN",
            subtitleEn = "System TUN, iptables routing, bypass Android limits & VPN chaining",
            sectionRu = "Root и раздача",
            sectionEn = "Root & Tethering",
            keywords = listOf(
                "root", "рут", "su", "су", "magisk", "магиск", "kernelsu", "ksu", "apatch",
                "iptables", "nftables", "tun", "цепочка", "chaining",
                "скрытие vpn", "hide vpn",
            ),
        ),
        SettingsSearchItem(
            id = "root_ttl_bypass",
            route = FptnRoutes.SETTINGS_ROOT,
            icon = SettingsSearchIcon.ROOT,
            titleRu = "Фиксация TTL (обход ограничений оператора)",
            titleEn = "TTL spoofing (carrier tethering bypass)",
            subtitleRu = "Подмена TTL=64 для обхода лимитов мобильных операторов",
            subtitleEn = "Lock TTL=64 to bypass carrier tethering throttling",
            sectionRu = "Root и раздача",
            sectionEn = "Root & Tethering",
            keywords = listOf(
                "ttl", "ттл", "64", "оператор", "лимит", "модем", "раздача", "tethering",
                "carrier", "spoof", "мтс", "билайн", "мегафон", "теле2", "йота", "yota",
            ),
        ),
        // ── VPN Hotspot ──────────────────────────────────────────────────────
        SettingsSearchItem(
            id = "vpn_hotspot",
            route = FptnRoutes.SETTINGS_HOTSPOT,
            icon = SettingsSearchIcon.HOTSPOT,
            titleRu = "Раздача VPN (Hotspot & Wi-Fi репитер)",
            titleEn = "VPN Hotspot & Wi-Fi Repeater",
            subtitleRu = "Раздача защищённого VPN по Wi-Fi, USB, Bluetooth и Wi-Fi Direct",
            subtitleEn = "Share VPN connection over Wi-Fi hotspot, USB, Bluetooth & Wi-Fi Direct",
            sectionRu = "Root и раздача",
            sectionEn = "Root & Tethering",
            keywords = listOf(
                "hotspot", "хотспот", "раздача", "раздать", "точка доступа", "модем", "tethering",
                "репитер", "repeater", "wi-fi direct", "usb", "bluetooth", "ethernet", "proxy",
                "прокси", "socks", "http proxy", "поделиться интернетом", "share vpn",
            ),
        ),
        // ── Stability, Recovery & Notifications ──────────────────────────────
        SettingsSearchItem(
            id = "stability_reconnect",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Автопереподключение и смена сети",
            titleEn = "Auto-reconnect & network handover",
            subtitleRu = "Восстановление при обрыве, переходе Wi-Fi ↔ LTE и captive portal",
            subtitleEn = "Automatic recovery on drop, Wi-Fi ↔ LTE handover & captive portal",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "переподключение", "обрывы", "разрыв", "автоповтор", "сеть", "смена сети",
                "reconnect", "auto reconnect", "handover", "network change", "retry", "retries",
                "стабильность", "stability", "попытки", "таймаут", "timeout",
            ),
        ),
        SettingsSearchItem(
            id = "stability_captive_portal",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Вход в открытый Wi-Fi (Captive Portal)",
            titleEn = "Public Wi-Fi sign-in (Captive Portal)",
            subtitleRu = "Уведомление с входом в обход VPN для отелей, кафе, метро и аэропортов",
            subtitleEn = "Notification offering one-tap VPN bypass for hotel, cafe, and airport Wi-Fi portals",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "captive", "portal", "каптив", "портал", "открытая сеть", "открытый wifi", "открытый wi-fi",
                "вход в сеть", "страница входа", "авторизация wifi", "отель", "кафе", "метро", "аэропорт",
                "обход vpn", "войти в обход", "public wifi", "hotel", "airport", "sign in", "login page",
            ),
        ),
        SettingsSearchItem(
            id = "stability_failover",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Автопереключение сервера при отказе",
            titleEn = "Auto-failover to another server",
            subtitleRu = "Переход на другой сервер только если опция явно включена",
            subtitleEn = "Switch to backup server on failure (disabled by default to keep your server)",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "failover", "фейловер", "резервный сервер", "автосмена сервера", "переключение сервера",
                "backup server", "switch server", "auto failover", "меняет сервер",
            ),
        ),
        SettingsSearchItem(
            id = "stability_watchdog",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Контроль зависаний (Watchdog) и Keepalive",
            titleEn = "Stall Watchdog & CGNAT Keepalive",
            subtitleRu = "Обнаружение зависшего туннеля и поддержание NAT-сессии",
            subtitleEn = "Detect stalled tunnel connections and keep cellular NAT mappings alive",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "watchdog", "вотчдог", "зависание", "зависает", "stall", "keepalive", "кипалайв",
                "cgnat", "nat", "тайминги", "timings", "ping", "пинг", "мониторинг",
            ),
        ),
        SettingsSearchItem(
            id = "stability_kill_switch",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Kill Switch и защита от утечек",
            titleEn = "Kill Switch & leak protection",
            subtitleRu = "Блокировка трафика вне VPN и защита фонового процесса",
            subtitleEn = "Block non-VPN traffic on drop & keep service alive in background",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "kill switch", "килл свитч", "killswitch", "утечка", "утечки", "leak", "защита",
                "автозапуск", "autostart", "boot", "keep alive", "фон", "background", "always on",
            ),
        ),
        SettingsSearchItem(
            id = "stability_notifications_live_activity",
            route = FptnRoutes.SETTINGS_ADDITIONAL,
            icon = SettingsSearchIcon.STABILITY,
            titleRu = "Уведомления, шторка и Live Activity",
            titleEn = "Notifications, shade & Live Activity",
            subtitleRu = "Скорость трафика в шторке, компактная плашка Live Activity и график",
            subtitleEn = "Live speed notification, Live Activity pill, and home speed graph",
            sectionRu = "Стабильность и защита",
            sectionEn = "Stability & Protection",
            keywords = listOf(
                "уведомления", "шторка", "live activity", "лайв активити", "плашка", "островок",
                "island", "динамический", "скорость", "трафик", "график", "notification",
                "speed", "graph", "traffic", "status bar",
            ),
        ),
        // ── Appearance, Theme, Glow & Effects ────────────────────────────────
        SettingsSearchItem(
            id = "appearance_theme_amoled",
            route = FptnRoutes.SETTINGS_APPEARANCE,
            icon = SettingsSearchIcon.APPEARANCE,
            titleRu = "Тема, AMOLED и цвета Material You",
            titleEn = "Theme, AMOLED & Material You colors",
            subtitleRu = "Тёмная, светлая, чистый чёрный AMOLED и динамическая палитра",
            subtitleEn = "Dark, light, pure black AMOLED, and dynamic Material You palette",
            sectionRu = "Оформление",
            sectionEn = "Appearance",
            keywords = listOf(
                "тема", "тёмная", "темная", "светлая", "amoled", "амолед", "чёрный", "черный",
                "material you", "материал", "цвета", "палитра", "обои", "динамические цвета",
                "theme", "dark", "light", "black", "oled", "color", "colors", "dynamic", "palette",
                "внешний вид", "дизайн", "оформление", "appearance",
            ),
        ),
        SettingsSearchItem(
            id = "appearance_glow_glass",
            route = FptnRoutes.SETTINGS_APPEARANCE,
            icon = SettingsSearchIcon.APPEARANCE,
            titleRu = "Нижняя подсветка, стекло и эффекты",
            titleEn = "Bottom ambient glow, glass & effects",
            subtitleRu = "Мягкое свечение снизу, прозрачное стекло, погода и анимация флагов",
            subtitleEn = "Diffused bottom glow, glass cards, weather atmosphere & flag matrix",
            sectionRu = "Оформление",
            sectionEn = "Appearance",
            keywords = listOf(
                "подсветка", "свечение", "градиент", "полоска", "glow", "aurora", "ambient",
                "стекло", "glass", "blur", "размытие", "погода", "weather", "дождь", "снег",
                "солнце", "флаги", "флаг", "матрица", "flag", "matrix", "анимация", "animation",
                "вибрация", "отклик", "haptics", "хаптика", "reduced motion",
            ),
        ),
        // ── Permissions, Battery & Diagnostics ───────────────────────────────
        SettingsSearchItem(
            id = "permissions_battery",
            route = FptnRoutes.SETTINGS_PERMISSIONS,
            icon = SettingsSearchIcon.PERMISSIONS,
            titleRu = "Разрешения и оптимизация батареи",
            titleEn = "Permissions & battery optimization",
            subtitleRu = "VPN-профиль, уведомления, работа в фоне без ограничений сна",
            subtitleEn = "VPN permission, notifications, unrestricted background battery mode",
            sectionRu = "Система и диагностика",
            sectionEn = "System & Diagnostics",
            keywords = listOf(
                "разрешения", "права", "батарея", "аккумулятор", "энергосбережение", "сон",
                "doze", "фон", "permissions", "battery", "unrestricted", "optimization", "vpn",
            ),
        ),
        SettingsSearchItem(
            id = "diagnostics_logs",
            route = FptnRoutes.SETTINGS_LOGS,
            icon = SettingsSearchIcon.LOGS,
            titleRu = "Журнал событий и диагностика (Логи)",
            titleEn = "Diagnostic logs & events",
            subtitleRu = "Просмотр, копирование и экспорт логов подключения и ошибок",
            subtitleEn = "Inspect, copy, and export connection events and error logs",
            sectionRu = "Система и диагностика",
            sectionEn = "System & Diagnostics",
            keywords = listOf(
                "логи", "лог", "журнал", "ошибки", "диагностика", "отладка", "консоль",
                "log", "logs", "debug", "diagnostics", "console", "errors", "trace", "export",
            ),
        ),
        SettingsSearchItem(
            id = "backup_export_import",
            route = FptnRoutes.SETTINGS_BACKUP,
            icon = SettingsSearchIcon.BACKUP,
            titleRu = "Резервная копия (Экспорт / Импорт)",
            titleEn = "Backup & restore (Export / Import)",
            subtitleRu = "Сохранение и перенос всех настроек, токенов, пресетов и правил",
            subtitleEn = "Export or restore all settings, tokens, presets, and routing rules",
            sectionRu = "Система и диагностика",
            sectionEn = "System & Diagnostics",
            keywords = listOf(
                "бэкап", "бекап", "резервная копия", "экспорт", "импорт", "перенос", "сохранить",
                "восстановить", "backup", "restore", "export", "import", "json", "file",
            ),
        ),
        SettingsSearchItem(
            id = "help_guide",
            route = FptnRoutes.SETTINGS_HELP_GUIDE,
            icon = SettingsSearchIcon.HELP,
            titleRu = "Справка, FAQ и руководство",
            titleEn = "Help, FAQ & user guide",
            subtitleRu = "Ответы на частые вопросы, настройка обхода и обучение интерфейсу",
            subtitleEn = "Troubleshooting FAQ, bypass tips, and interactive interface guide",
            sectionRu = "Справка",
            sectionEn = "Help",
            keywords = listOf(
                "справка", "помощь", "faq", "гайд", "руководство", "обучение", "инструкция",
                "вопросы", "help", "guide", "tutorial", "docs", "support",
            ),
        ),
    )

    /**
     * Quick popular search chips shown when the search field has no matches or for rapid discovery.
     */
    val suggestedQueries: List<String> = listOf(
        "SNI",
        "AdAway",
        "AMOLED",
        "Hotspot",
        "DNS",
        "Kill Switch",
    )

    /**
     * Multi-token, language-agnostic ranked search across Russian, English, and technical/slang aliases.
     */
    fun search(rawQuery: String): List<SettingsSearchItem> {
        val normalized = normalize(rawQuery)
        if (normalized.isEmpty()) return emptyList()

        val tokens = normalized.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return allItems.mapNotNull { item ->
            val score = scoreItem(item, normalized, tokens)
            if (score > 0) item to score else null
        }
            .sortedWith(compareByDescending<Pair<SettingsSearchItem, Int>> { it.second }.thenBy { it.first.id })
            .map { it.first }
    }

    private fun scoreItem(
        item: SettingsSearchItem,
        fullQuery: String,
        tokens: List<String>,
    ): Int {
        val titleRu = normalize(item.titleRu)
        val titleEn = normalize(item.titleEn)
        val subtitleRu = normalize(item.subtitleRu)
        val subtitleEn = normalize(item.subtitleEn)
        val sectionRu = normalize(item.sectionRu)
        val sectionEn = normalize(item.sectionEn)
        val keywords = item.keywords.map(::normalize)

        var totalScore = 0

        // Bonus for full-phrase match in either language title or exact keyword
        if (titleRu == fullQuery || titleEn == fullQuery) totalScore += 120
        else if (titleRu.startsWith(fullQuery) || titleEn.startsWith(fullQuery)) totalScore += 80
        else if (titleRu.contains(fullQuery) || titleEn.contains(fullQuery)) totalScore += 55
        if (keywords.any { it == fullQuery }) totalScore += 90

        // Every query token must match at least one indexed field
        for (token in tokens) {
            val tokenScore = when {
                titleRu.startsWith(token) || titleEn.startsWith(token) -> 42
                titleRu.split(' ').any { it.startsWith(token) } ||
                    titleEn.split(' ').any { it.startsWith(token) } -> 36
                keywords.any { it == token } -> 38
                keywords.any { it.startsWith(token) } -> 30
                titleRu.contains(token) || titleEn.contains(token) -> 24
                keywords.any { it.contains(token) } -> 20
                sectionRu.contains(token) || sectionEn.contains(token) -> 16
                subtitleRu.contains(token) || subtitleEn.contains(token) -> 12
                else -> 0
            }
            if (tokenScore == 0) return 0
            totalScore += tokenScore
        }

        return totalScore
    }

    private fun normalize(value: String): String {
        val sb = StringBuilder(value.length)
        var lastWasSpace = true
        for (ch in value.lowercase()) {
            val mapped = when (ch) {
                'ё' -> 'е'
                '-', '_', '/', '.', ',', '(', ')', '•', ':' -> ' '
                else -> ch
            }
            if (mapped.isWhitespace()) {
                if (!lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(mapped)
                lastWasSpace = false
            }
        }
        return sb.toString().trim()
    }
}
