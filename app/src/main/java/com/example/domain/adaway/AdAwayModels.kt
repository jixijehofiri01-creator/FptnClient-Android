package com.example.domain.adaway

enum class AdAwayListType {
    BLOCKED,
    ALLOWED,
    REDIRECTED,
}

enum class AdAwayBlockingMode {
    /** Automatically uses Root hosts + VPN DNS when Root is available, or VPN DNS without Root. */
    AUTO,

    /** Filters DNS queries directly inside FPTN's VPN tunnel (works on every device without Root). */
    VPN_TUNNEL,

    /** Writes system hosts file via Magisk / KernelSU / APatch Root (blocks even when VPN is off). */
    ROOT_HOSTS,
}

enum class AdAwayTargetMode {
    AUTO,
    MAGISK_SYSTEMLESS,
    SYSTEM_ETC_HOSTS,
}

enum class AdAwayDnsAction {
    ALLOWED,
    BLOCKED,
    REDIRECTED,
}

data class AdAwayDnsQueryEntry(
    val id: Long,
    val domain: String,
    val qType: Int,
    val action: AdAwayDnsAction,
    val timestampMillis: Long,
    val resolvedTo: String = "",
)

data class AdAwayHostsSource(
    val id: String,
    val label: String,
    val url: String,
    val enabled: Boolean = true,
    val isAllowSource: Boolean = false,
    val isBuiltIn: Boolean = false,
    val lastUpdatedMillis: Long = 0L,
    val entryCount: Int = 0,
    val lastError: String? = null,
)

data class AdAwayUserRule(
    val id: String,
    val host: String,
    val type: AdAwayListType,
    val redirection: String = "",
    val enabled: Boolean = true,
)

data class AdAwayConfig(
    val enabled: Boolean = false,
    val blockingMode: AdAwayBlockingMode = AdAwayBlockingMode.AUTO,
    val enableDnsQueryLog: Boolean = true,
    val enableIpv6: Boolean = true,
    val redirectionIpv4: String = "0.0.0.0",
    val redirectionIpv6: String = "::",
    val targetMode: AdAwayTargetMode = AdAwayTargetMode.AUTO,
    val sources: List<AdAwayHostsSource> = AdAwayHostsEngine.defaultSources(),
    val userRules: List<AdAwayUserRule> = emptyList(),
)

data class AdAwayUiState(
    val isInitialized: Boolean = false,
    val isApplied: Boolean = false,
    val isVpnFilterActive: Boolean = false,
    val isRootHostsApplied: Boolean = false,
    val isBusy: Boolean = false,
    val progressText: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val activeTargetPath: String = "/system/etc/hosts",
    val systemlessDetected: Boolean = false,
    val blockedHostsCount: Int = 0,
    val allowedRulesCount: Int = 0,
    val redirectedRulesCount: Int = 0,
    val sessionBlockedCount: Long = 0L,
    val lastAppliedMillis: Long = 0L,
    val config: AdAwayConfig = AdAwayConfig(),
    val recentDnsQueries: List<AdAwayDnsQueryEntry> = emptyList(),
    val recentLogs: List<String> = emptyList(),
)
