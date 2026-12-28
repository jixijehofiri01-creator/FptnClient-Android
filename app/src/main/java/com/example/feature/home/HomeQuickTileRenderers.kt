package com.example.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.localization.localizedName
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedSubtitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.LocalIsOledTheme
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.core.ui.theme.rememberExpressiveShape
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.HomeQuickTileId
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.VpnSettings
import com.example.domain.model.WeatherEffectMode
import com.example.feature.hotspot.openSystemTetheringSettings
import com.example.vpn.hotspot.VpnHotspotManager

@Composable
internal fun RenderQuickTile(
    tileId: HomeQuickTileId,
    settings: VpnSettings,
    isRootAvailable: Boolean,
    isLocked: Boolean,
    showLiveBadge: Boolean,
    onLockedAttempt: () -> Unit,
    onSelectSlidingTunnel: (SlidingTunnelMode) -> Unit,
    onSelectBypassMethod: (BypassMethod) -> Unit,
    onApplyPreset: (String) -> Unit,
    onSelectDnsMode: (DnsMode) -> Unit,
    onSelectDnsEntry: (SavedDnsEntry) -> Unit,
    onSelectBypassRegion: (BypassRegion) -> Unit,
    onToggleAutoFailover: (Boolean) -> Unit,
    onToggleRootMode: (Boolean) -> Unit,
    onToggleStallWatchdog: (Boolean) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onToggleSmartRf: (Boolean) -> Unit,
    onToggleAutoSwitchPreset: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onOpenPresetsSettings: () -> Unit,
    onOpenBypassSettings: () -> Unit,
    onOpenDnsSettings: () -> Unit,
    onOpenTunnelingSettings: () -> Unit,
    onOpenManualOverrides: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onOpenServerRoutingSettings: () -> Unit = {},
    onOpenRootSettings: () -> Unit = {},
    onOpenAppearanceSettings: () -> Unit = {},
    onOpenAdditionalSettings: () -> Unit = {},
    onToggleHotspotSharing: () -> Unit,
    onToggleHotspotTtl: (Boolean) -> Unit,
    onToggleWifiRepeater: () -> Unit,
    onToggleKillSwitch: (Boolean) -> Unit = {},
    onToggleKeepAlive: (Boolean) -> Unit = {},
    onToggleSpeedGraph: (Boolean) -> Unit = {},
    onSelectAutoServerQuick: () -> Unit = {},
    onToggleIpv6: (Boolean) -> Unit = {},
    onSelectWeatherMode: (WeatherEffectMode) -> Unit = {},
    onToggleSolarGlass: (Boolean) -> Unit = {},
) {
    when (tileId) {
        HomeQuickTileId.PRESET -> {
            var presetSheetOpen by remember { mutableStateOf(false) }
            val activePreset = settings.networkPresets.firstOrNull { it.id == settings.activePresetId }
            val basePresetName = activePreset?.localizedName() ?: tr("Свой режим", "Custom")
            val activePresetName = if (ManualOverrideKey.PRESET in settings.manualOverrides) {
                "$basePresetName • ${tr("вручную", "manual")}"
            } else {
                basePresetName
            }
            QuickDropdownTile(
                icon = Icons.Rounded.Tune,
                title = tr("Пресет сети", "Network preset"),
                subtitle = activePresetName,
                testTag = "quick_preset_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else presetSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (presetSheetOpen && !isLocked) {
                val forceBadge = tr("Поверх замков", "Force override")
                val flexibleFallback = tr("Гибкий пользовательский профиль", "Flexible custom profile")
                QuickOptionPickerDialog(
                    title = tr("Пресет сети", "Network preset"),
                    subtitle = tr("Применяется мгновенно с мягким переподключением", "Applies immediately with smooth tunnel reconnect"),
                    options = settings.networkPresets.map { preset ->
                        val bypassShort = if (preset.overrideBypass) preset.bypassMethod.localizedShortTitle() else null
                        val slidingShort = if (preset.overrideSlidingTunnel) preset.slidingTunnelMode.localizedShortTitle() else null
                        val dnsShort = preset.effectiveDnsModeOverride()?.localizedShortTitle()
                        val summary = buildString {
                            if (bypassShort != null) append(bypassShort)
                            if (slidingShort != null) {
                                if (isNotEmpty()) append(" • ")
                                append(slidingShort)
                            }
                            if (preset.overrideMtu) {
                                if (isNotEmpty()) append(" • ")
                                append("MTU ${preset.tunMtu}")
                            }
                            if (dnsShort != null) {
                                if (isNotEmpty()) append(" • ")
                                append("DNS: $dnsShort")
                            }
                        }.ifBlank { flexibleFallback }
                        QuickSheetOption(
                            key = "preset_${preset.id}",
                            title = preset.localizedName(),
                            subtitle = summary,
                            selected = preset.id == settings.activePresetId,
                            badge = if (preset.forceOverrideManualLocks) forceBadge else null,
                            testTag = "quick_preset_option_${preset.id}",
                            onClick = { onApplyPreset(preset.id) },
                        )
                    },
                    enableSearch = settings.networkPresets.size > 6,
                    footerActionLabel = tr("Управлять и создавать пресеты…", "Manage & create presets…"),
                    footerActionTestTag = "quick_preset_manage_option",
                    onFooterAction = onOpenPresetsSettings,
                    onDismiss = { presetSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.SLIDING_TUNNEL -> {
            var tunnelSheetOpen by remember { mutableStateOf(false) }
            QuickDropdownTile(
                icon = Icons.Rounded.Sync,
                title = tr("Туннель", "Tunnel"),
                subtitle = settings.slidingTunnelMode.localizedShortTitle(),
                testTag = "quick_sliding_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else tunnelSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (tunnelSheetOpen && !isLocked) {
                QuickOptionPickerDialog(
                    title = tr("Скользящий туннель", "Rolling tunnel"),
                    subtitle = tr("Выберите количество параллельных скользящих каналов", "Choose number of parallel rolling channels"),
                    options = SlidingTunnelMode.entries.map { mode ->
                        QuickSheetOption(
                            key = "sliding_${mode.name}",
                            title = mode.localizedTitle(),
                            subtitle = mode.nativeStrategyName,
                            monospaceSubtitle = true,
                            selected = settings.slidingTunnelMode == mode,
                            testTag = "quick_sliding_option_${mode.name}",
                            onClick = { onSelectSlidingTunnel(mode) },
                        )
                    },
                    onDismiss = { tunnelSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.BYPASS_METHOD -> {
            var bypassSheetOpen by remember { mutableStateOf(false) }
            QuickDropdownTile(
                icon = Icons.Rounded.Security,
                title = settings.bypassMethod.localizedShortTitle(),
                subtitle = "SNI: ${settings.customSni}",
                testTag = "quick_bypass_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else bypassSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (bypassSheetOpen && !isLocked) {
                QuickOptionPickerDialog(
                    title = tr("Метод обхода блокировок", "Censorship bypass method"),
                    subtitle = tr("Активный SNI: ${settings.customSni}", "Active SNI: ${settings.customSni}"),
                    options = BypassMethod.entries.map { method ->
                        QuickSheetOption(
                            key = "bypass_${method.name}",
                            title = method.localizedTitle(),
                            subtitle = method.localizedSubtitle(),
                            selected = settings.bypassMethod == method,
                            testTag = "quick_bypass_option_${method.name}",
                            onClick = { onSelectBypassMethod(method) },
                        )
                    },
                    footerActionLabel = tr("Настроить SNI и профили браузеров…", "Configure SNI & browser profiles…"),
                    footerActionTestTag = "quick_bypass_more_option",
                    onFooterAction = onOpenBypassSettings,
                    onDismiss = { bypassSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.SMART_DNS -> {
            var dnsSheetOpen by remember { mutableStateOf(false) }
            val autoVpnLabel = tr("Авто (сервер FPTN)", "Auto (FPTN server)")
            val manualSuffix = tr("вручную", "manual")
            val dnsSubtitle = remember(settings.dnsMode, settings.customDnsUrl, settings.dnsPrimary, settings.manualOverrides, autoVpnLabel, manualSuffix) {
                val base = when (settings.dnsMode) {
                    DnsMode.AUTO_VPN -> autoVpnLabel
                    DnsMode.SMART_DNS_DOH -> settings.customDnsUrl.removePrefix("https://").substringBefore("/").ifBlank { "Smart DNS" }
                    DnsMode.ADBLOCK_DNS -> "AdGuard DoH"
                    DnsMode.CUSTOM_IPV4 -> settings.dnsPrimary
                }
                if (ManualOverrideKey.DNS in settings.manualOverrides) "$base • $manualSuffix" else base
            }
            QuickDropdownTile(
                icon = Icons.Rounded.Dns,
                title = "DNS: ${settings.dnsMode.localizedShortTitle()}",
                subtitle = dnsSubtitle,
                testTag = "quick_smart_dns_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else dnsSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (dnsSheetOpen && !isLocked) {
                val orderedSavedDns = remember(settings.savedDnsEntries) {
                    val custom = settings.savedDnsEntries.filter { !it.isBuiltIn }
                    val builtIn = settings.savedDnsEntries.filter { it.isBuiltIn }
                    custom + builtIn
                }
                val customBadge = tr("Свой", "Custom")
                QuickOptionPickerDialog(
                    title = tr("Режим DNS и Smart DNS", "DNS & Smart DNS mode"),
                    subtitle = tr("Выбор фиксируется вручную и не сбрасывается авто-пресетами", "Selection is locked manually and preserved across auto-presets"),
                    options = DnsMode.entries.map { mode ->
                        QuickSheetOption(
                            key = "dns_mode_${mode.name}",
                            title = mode.localizedShortTitle(),
                            subtitle = mode.localizedTitle(),
                            selected = settings.dnsMode == mode,
                            testTag = "quick_dns_option_${mode.name}",
                            onClick = { onSelectDnsMode(mode) },
                        )
                    },
                    secondarySectionTitle = tr(
                        "Сохранённые Smart DNS (все: ${orderedSavedDns.size})",
                        "Saved Smart DNS (total: ${orderedSavedDns.size})",
                    ),
                    secondaryOptions = orderedSavedDns.map { entry ->
                        val isEntrySelected = settings.dnsMode == DnsMode.SMART_DNS_DOH &&
                            settings.customDnsUrl.equals(entry.urlOrHost, ignoreCase = true)
                        QuickSheetOption(
                            key = "dns_entry_${entry.id}",
                            title = entry.localizedTitle(),
                            subtitle = entry.urlOrHost,
                            monospaceSubtitle = true,
                            selected = isEntrySelected,
                            badge = if (!entry.isBuiltIn) customBadge else null,
                            testTag = "quick_dns_entry_${entry.id}",
                            onClick = { onSelectDnsEntry(entry) },
                        )
                    },
                    enableSearch = orderedSavedDns.size > 6,
                    footerActionLabel = tr("Открыть полный каталог и добавить свой DNS…", "Open full catalog & add custom DNS…"),
                    footerActionTestTag = "quick_dns_manage_option",
                    onFooterAction = onOpenDnsSettings,
                    onDismiss = { dnsSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.STALL_WATCHDOG -> {
            QuickToggleTile(
                icon = Icons.Rounded.MonitorHeart,
                title = tr("Стабильность подключения", "Connection stability"),
                subtitle = if (settings.enableStallWatchdog) {
                    tr(
                        "Пинг ${settings.watchdogProbeSec}с / Сброс ${settings.watchdogStallSec}с",
                        "Probe ${settings.watchdogProbeSec}s / Reset ${settings.watchdogStallSec}s",
                    )
                } else {
                    tr("Выключен", "Off")
                },
                checked = settings.enableStallWatchdog,
                testTag = "quick_watchdog_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { if (isLocked) onLockedAttempt() else onToggleStallWatchdog(it) },
                onOpenSettings = onOpenAdditionalSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.MTU -> {
            var mtuSheetOpen by remember { mutableStateOf(false) }
            QuickDropdownTile(
                icon = Icons.Rounded.Speed,
                title = tr("MTU туннеля", "Tunnel MTU"),
                subtitle = tr("${settings.tunMtu} байт", "${settings.tunMtu} bytes"),
                testTag = "quick_mtu_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else mtuSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (mtuSheetOpen && !isLocked) {
                QuickOptionPickerDialog(
                    title = tr("Размер MTU туннеля", "Tunnel MTU size"),
                    subtitle = tr("Меньший MTU помогает при фрагментации пакетов в 4G/5G и под ТСПУ", "Lower MTU avoids packet fragmentation on 4G/5G and strict DPI"),
                    options = VpnSettings.MTU_PRESETS.map { mtuValue ->
                        val desc = when (mtuValue) {
                            1500 -> tr("Стандартный (Wi-Fi)", "Standard (Wi-Fi)")
                            1450 -> tr("Увеличенный (Wi-Fi)", "Extended (Wi-Fi)")
                            1400 -> tr("Сбалансированный (по умолчанию)", "Balanced (default)")
                            1360 -> tr("Против фрагментации ТСПУ", "Anti-fragmentation (4G/DPI)")
                            else -> tr("Минимальный безопасный", "Minimum safe")
                        }
                        QuickSheetOption(
                            key = "mtu_$mtuValue",
                            title = tr("MTU $mtuValue байт", "MTU $mtuValue bytes"),
                            subtitle = desc,
                            selected = settings.tunMtu == mtuValue,
                            testTag = "quick_mtu_option_$mtuValue",
                            onClick = { onSelectMtu(mtuValue) },
                        )
                    },
                    onDismiss = { mtuSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.ROOT_STEALTH -> {
            QuickToggleTile(
                icon = Icons.Rounded.AdminPanelSettings,
                title = "Root",
                subtitle = if (settings.useRootMode) {
                    settings.rootTunInterfaceName
                } else {
                    tr("Выключен", "Off")
                },
                checked = settings.useRootMode,
                testTag = "quick_root_stealth_tile",
                isLocked = isLocked,
                showLiveBadge = false,
                onToggle = { if (isLocked) onLockedAttempt() else onToggleRootMode(it) },
                onOpenSettings = onOpenRootSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.SMART_RF -> {
            QuickToggleTile(
                icon = Icons.Rounded.Public,
                title = tr("Обход: ${settings.bypassRegion.localizedShortTitle()}", "Bypass: ${settings.bypassRegion.localizedShortTitle()}"),
                subtitle = if (settings.smartRfRouting) tr("Регион напрямую", "Region direct") else tr("Весь трафик", "All traffic"),
                checked = settings.smartRfRouting,
                testTag = "quick_smart_rf_tile",
                isLocked = isLocked,
                showLiveBadge = false,
                onToggle = { if (isLocked) onLockedAttempt() else onToggleSmartRf(it) },
                onOpenSettings = onOpenTunnelingSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.AUTO_SWITCH_PRESET -> {
            QuickToggleTile(
                icon = Icons.Rounded.SwapHoriz,
                title = tr("Авто-пресет", "Auto preset"),
                subtitle = if (settings.autoSwitchPresetsByNetwork) "Wi-Fi ↔ 4G/5G" else tr("Вручную", "Manual"),
                checked = settings.autoSwitchPresetsByNetwork,
                testTag = "quick_auto_preset_tile",
                isLocked = isLocked,
                showLiveBadge = false,
                onToggle = { if (isLocked) onLockedAttempt() else onToggleAutoSwitchPreset(it) },
                onOpenSettings = onOpenPresetsSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.SPLIT_APPS -> {
            QuickNavTile(
                icon = Icons.Rounded.Apps,
                title = tr("Приложения", "Apps"),
                subtitle = settings.splitTunnelMode.localizedTitle(),
                testTag = "quick_tunneling_tile",
                isLocked = isLocked,
                showLiveBadge = false,
                onClick = { if (isLocked) onLockedAttempt() else onOpenTunnelingSettings() },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.HAPTICS -> {
            QuickToggleTile(
                icon = Icons.Rounded.Vibration,
                title = tr("Виброотклик", "Haptics"),
                subtitle = if (settings.enableHaptics) tr("Включён", "On") else tr("Выключен", "Off"),
                checked = settings.enableHaptics,
                testTag = "quick_haptics_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleHaptics(it) },
                onOpenSettings = onOpenAppearanceSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.LOGS -> {
            QuickNavTile(
                icon = Icons.Rounded.BugReport,
                title = tr("Журнал", "Logs"),
                subtitle = tr("Логи и статус", "Logs & status"),
                testTag = "quick_logs_tile",
                isLocked = false,
                showLiveBadge = showLiveBadge,
                onClick = onOpenLogs,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.BYPASS_REGION -> {
            var regionSheetOpen by remember { mutableStateOf(false) }
            QuickDropdownTile(
                icon = Icons.Rounded.Public,
                title = tr("Регион обхода", "Bypass region"),
                subtitle = settings.bypassRegion.localizedShortTitle(),
                testTag = "quick_region_tile",
                isLocked = isLocked,
                onClick = { if (isLocked) onLockedAttempt() else regionSheetOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
            if (regionSheetOpen && !isLocked) {
                QuickOptionPickerDialog(
                    title = tr("Регион прямого обхода", "Direct bypass region"),
                    subtitle = tr("Местные банки, сервисы и госсайты идут напрямую без VPN", "Local banks, services, and gov sites connect directly"),
                    options = BypassRegion.selectableEntries.map { region ->
                        QuickSheetOption(
                            key = "region_${region.name}",
                            title = region.localizedTitle(),
                            subtitle = region.localizedSubtitle(),
                            selected = settings.bypassRegion == region,
                            badge = if (region.requiresRoot && !isRootAvailable) "Root" else null,
                            testTag = "quick_region_option_${region.name}",
                            onClick = { onSelectBypassRegion(region) },
                        )
                    },
                    onDismiss = { regionSheetOpen = false },
                )
            }
        }

        HomeQuickTileId.MANUAL_OVERRIDES -> {
            val count = settings.manualOverrides.size
            QuickNavTile(
                icon = Icons.Rounded.PushPin,
                title = tr("Ручные фиксации", "Manual locks"),
                subtitle = if (count > 0) tr("Зафиксировано: $count", "Locked: $count") else tr("Всё на автомате", "All automatic"),
                testTag = "quick_manual_overrides_tile",
                isLocked = false,
                showLiveBadge = showLiveBadge,
                onClick = onOpenManualOverrides,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.AUTO_FAILOVER -> {
            val active = settings.autoFailoverServer
            QuickToggleTile(
                icon = Icons.Rounded.Shield,
                title = tr("Автосмена сервера", "Auto failover"),
                subtitle = if (active) tr("При крит. сбое", "On critical drop") else tr("Держать выбранный", "Hold selected"),
                checked = active,
                testTag = "quick_auto_failover_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleAutoFailover(it) },
                onOpenSettings = onOpenAdditionalSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.VPN_HOTSPOT -> {
            VpnHotspotQuickTile(
                settings = settings,
                isRootAvailable = isRootAvailable,
                showLiveBadge = showLiveBadge,
                onToggleHotspotSharing = onToggleHotspotSharing,
                onToggleHotspotTtl = onToggleHotspotTtl,
                onToggleWifiRepeater = onToggleWifiRepeater,
                onOpenHotspotSettings = onOpenHotspotSettings,
            )
        }

        HomeQuickTileId.SERVER_ROUTING -> {
            val activeRulesCount = settings.serverRoutingRules.count { it.enabled }
            val subtitleText = when {
                activeRulesCount > 0 -> tr(
                    "Активно правил: $activeRulesCount",
                    "Active rules: $activeRulesCount",
                )
                settings.serverRoutingRules.isNotEmpty() -> tr(
                    "Настроено: ${settings.serverRoutingRules.size} (выкл.)",
                    "Saved: ${settings.serverRoutingRules.size} (off)",
                )
                else -> tr("Домены и приложения", "Domains & apps")
            }
            QuickNavTile(
                icon = Icons.Rounded.Router,
                title = tr("Серверы по доменам", "Server routing"),
                subtitle = subtitleText,
                testTag = "quick_server_routing_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge && activeRulesCount > 0,
                highlighted = activeRulesCount > 0,
                onClick = { onOpenServerRoutingSettings() },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.KILL_SWITCH -> {
            QuickToggleTile(
                icon = Icons.Rounded.Shield,
                title = "Kill Switch",
                subtitle = if (settings.enableKillSwitch) {
                    tr("Блокировка утечек вкл.", "Leak protection on")
                } else {
                    tr("Выключено", "Off")
                },
                checked = settings.enableKillSwitch,
                testTag = "quick_kill_switch_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleKillSwitch(it) },
                onOpenSettings = onOpenAdditionalSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.KEEP_ALIVE -> {
            QuickToggleTile(
                icon = Icons.Rounded.BatteryChargingFull,
                title = tr("Работа в фоне", "Keep alive"),
                subtitle = if (settings.keepAliveOnTaskRemoved) {
                    tr("Не отключать при смахивании", "Stays on when swiped")
                } else {
                    tr("Обычное закрытие", "Standard stop")
                },
                checked = settings.keepAliveOnTaskRemoved,
                testTag = "quick_keep_alive_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleKeepAlive(it) },
                onOpenSettings = onOpenAdditionalSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.SPEED_GRAPH -> {
            QuickToggleTile(
                icon = Icons.Rounded.Speed,
                title = tr("График скорости", "Speed graph"),
                subtitle = if (settings.showSpeedGraph) {
                    tr("Показан на главной", "Shown on Home")
                } else {
                    tr("Скрыт", "Hidden")
                },
                checked = settings.showSpeedGraph,
                testTag = "quick_speed_graph_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleSpeedGraph(it) },
                onOpenSettings = onOpenAppearanceSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.ADBLOCK_DNS -> {
            val isAdBlockOn = settings.dnsMode == DnsMode.ADBLOCK_DNS
            QuickToggleTile(
                icon = Icons.Rounded.Block,
                title = tr("Блок рекламы", "AdBlock DNS"),
                subtitle = if (isAdBlockOn) {
                    "AdGuard DNS (вкл.)"
                } else {
                    tr("Выкл. • ${settings.dnsMode.localizedShortTitle()}", "Off • ${settings.dnsMode.localizedShortTitle()}")
                },
                checked = isAdBlockOn,
                testTag = "quick_adblock_dns_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { enabled ->
                    onSelectDnsMode(if (enabled) DnsMode.ADBLOCK_DNS else DnsMode.AUTO_VPN)
                },
                onOpenSettings = onOpenDnsSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.AUTO_SERVER -> {
            val isAuto = settings.autoSelectBestServer
            QuickNavTile(
                icon = Icons.Rounded.AutoAwesome,
                title = tr("Автовыбор сервера", "Auto server"),
                subtitle = if (isAuto) {
                    tr("Активен • лучший пинг", "Active • best ping")
                } else {
                    tr("Нажмите для автовыбора", "Tap to pick fastest")
                },
                testTag = "quick_auto_server_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge && isAuto,
                highlighted = isAuto,
                onClick = { onSelectAutoServerQuick() },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.IPV6_TUNNEL -> {
            QuickToggleTile(
                icon = Icons.Rounded.Public,
                title = tr("IPv6 в туннеле", "IPv6 tunnel"),
                subtitle = if (settings.allowIpv6) {
                    tr("Разрешён (Dual-Stack)", "Allowed (Dual-Stack)")
                } else {
                    tr("Только IPv4", "IPv4 only")
                },
                checked = settings.allowIpv6,
                testTag = "quick_ipv6_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleIpv6(it) },
                onOpenSettings = onOpenTunnelingSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.WEATHER_EFFECT -> {
            val weatherOn = settings.weatherEffectMode != WeatherEffectMode.OFF
            QuickToggleTile(
                icon = Icons.Rounded.Cloud,
                title = tr("Погода на фоне", "Weather"),
                subtitle = when (settings.weatherEffectMode) {
                    WeatherEffectMode.OFF -> tr("Выключено", "Off")
                    WeatherEffectMode.AUTO_LOCATION -> tr("Авто по GPS", "Auto GPS")
                    else -> settings.weatherEffectMode.localizedTitle()
                },
                checked = weatherOn,
                testTag = "quick_weather_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { enabled ->
                    onSelectWeatherMode(if (enabled) WeatherEffectMode.AUTO_LOCATION else WeatherEffectMode.OFF)
                },
                onOpenSettings = onOpenAppearanceSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HomeQuickTileId.SOLAR_GLASS -> {
            QuickToggleTile(
                icon = Icons.Rounded.WbSunny,
                title = tr("Стекло и день", "Solar glass"),
                subtitle = if (settings.enableSolarAtmosphere) {
                    tr("Оттенок времени суток", "Time-of-day tint")
                } else {
                    tr("Нейтральное стекло", "Neutral glass")
                },
                checked = settings.enableSolarAtmosphere,
                testTag = "quick_solar_glass_tile",
                isLocked = isLocked,
                showLiveBadge = showLiveBadge,
                onToggle = { onToggleSolarGlass(it) },
                onOpenSettings = onOpenAppearanceSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun VpnHotspotQuickTile(
    settings: VpnSettings,
    isRootAvailable: Boolean,
    showLiveBadge: Boolean,
    onToggleHotspotSharing: () -> Unit,
    onToggleHotspotTtl: (Boolean) -> Unit,
    onToggleWifiRepeater: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
) {
    // Isolated state collection so 4-second client refreshes only recompose this tile.
    val hotspotState by VpnHotspotManager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hotspotSheetOpen by remember { mutableStateOf(false) }

    val isHotspotOn = isRootAvailable && (hotspotState.isSharingActive || hotspotState.repeaterState.isActive)
    val subtitleText = when {
        !isRootAvailable -> tr("Нужны Root-права", "Root required")
        hotspotState.isSharingActive -> {
            val clients = hotspotState.activeClientCount
            if (clients > 0) {
                tr("Активна • $clients устр.", "Active • $clients dev.")
            } else {
                tr("Активна • TTL ${settings.hotspotTtlValue}", "Active • TTL ${settings.hotspotTtlValue}")
            }
        }
        hotspotState.repeaterState.isActive -> tr("Повторитель активен", "Repeater active")
        settings.hotspotBypassCarrierTtl -> tr("TTL ${settings.hotspotTtlValue} • Выкл", "TTL ${settings.hotspotTtlValue} • Off")
        else -> tr("Раздача выкл.", "Sharing off")
    }

    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val oledHotspotBorder = if (isPureOled) {
        BorderStroke(
            width = 1.dp,
            color = if (isHotspotOn) cs.primary.copy(alpha = 0.42f) else cs.outlineVariant.copy(alpha = 0.55f),
        )
    } else {
        null
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(QUICK_TILE_HEIGHT)
            .testTag("quick_vpn_hotspot_tile")
            .glassSurfaceEffect(
                cornerRadius = 28.dp,
                tier = if (isHotspotOn) GlassTier.ELEVATED else GlassTier.CARD,
                variantSeed = "quick_vpn_hotspot_tile".hashCode(),
            )
            .clickable { onOpenHotspotSettings() },
        shape = MaterialTheme.shapes.large,
        border = glassBorderStroke(tier = if (isHotspotOn) GlassTier.ELEVATED else GlassTier.CARD) ?: oledHotspotBorder,
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(
                if (isHotspotOn) {
                    if (isPureOled) cs.primaryContainer.copy(alpha = 0.30f) else cs.secondaryContainer.copy(alpha = 0.72f)
                } else {
                    cs.surfaceContainerLow
                },
                tier = if (isHotspotOn) GlassTier.ELEVATED else GlassTier.CARD,
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .let { if (!isRootAvailable) it.alpha(0.65f) else it }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (isRootAvailable) Icons.Rounded.WifiTethering else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = when {
                            !isRootAvailable -> MaterialTheme.colorScheme.onSurfaceVariant
                            isHotspotOn -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
                Switch(
                    checked = isHotspotOn,
                    enabled = isRootAvailable,
                    onCheckedChange = {
                        if (isRootAvailable) {
                            onToggleHotspotSharing()
                        }
                    },
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = 0.84f
                            scaleY = 0.84f
                        }
                        .testTag("quick_vpn_hotspot_switch"),
                )
            }
            Column {
                Text(
                    text = tr("Раздача VPN", "VPN Hotspot"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (hotspotSheetOpen && isRootAvailable) {
        val shareTitle = if (hotspotState.isSharingActive) {
            tr("Остановить раздачу VPN", "Stop VPN sharing")
        } else {
            tr("Раздать VPN через точку доступа", "Share VPN over Hotspot")
        }
        val shareSubtitle = if (hotspotState.isSharingActive) {
            tr(
                "Туннель ${hotspotState.upstreamInterface.ifBlank { "VPN" }} • Подключено: ${hotspotState.activeClientCount}",
                "Tunnel ${hotspotState.upstreamInterface.ifBlank { "VPN" }} • Connected: ${hotspotState.activeClientCount}",
            )
        } else if (!isRootAvailable) {
            tr(
                "Для раздачи через системную точку доступа (NAT + TTL 64) нужен Root",
                "Requires Root for system hotspot NAT + TTL 64 carrier bypass",
            )
        } else {
            tr(
                "Проброс VPN в Wi-Fi / USB / Bluetooth модем (Mygod/VPNHotspot)",
                "Route Wi-Fi / USB / Bluetooth tethering through VPN (Mygod/VPNHotspot)",
            )
        }

        QuickOptionPickerDialog(
            title = tr("Раздача VPN (Hotspot)", "VPN Hotspot"),
            subtitle = tr(
                "Раздавайте VPN на другие устройства с обходом ограничений оператора",
                "Share VPN to other devices and bypass carrier tethering limits",
            ),
            options = listOf(
                QuickSheetOption(
                    key = "hotspot_toggle_root_share",
                    title = shareTitle,
                    subtitle = shareSubtitle,
                    selected = hotspotState.isSharingActive,
                    badge = if (!isRootAvailable) "Root" else if (hotspotState.isSharingActive) "ON" else null,
                    testTag = "quick_hotspot_toggle_share_option",
                    onClick = {
                        if (isRootAvailable) onToggleHotspotSharing() else onOpenHotspotSettings()
                    },
                ),
                QuickSheetOption(
                    key = "hotspot_toggle_ttl",
                    title = tr("Обход оператора (TTL ${settings.hotspotTtlValue})", "Carrier bypass (TTL ${settings.hotspotTtlValue})"),
                    subtitle = if (settings.hotspotBypassCarrierTtl) {
                        tr("Включено - оператор видит трафик как с телефона", "Enabled - carrier sees normal phone traffic")
                    } else {
                        tr("Выключено - нажмите, чтобы включить TTL 64", "Disabled - tap to enable TTL 64 spoofing")
                    },
                    selected = settings.hotspotBypassCarrierTtl,
                    badge = "TTL ${settings.hotspotTtlValue}",
                    testTag = "quick_hotspot_ttl_option",
                    onClick = { onToggleHotspotTtl(!settings.hotspotBypassCarrierTtl) },
                ),
                QuickSheetOption(
                    key = "hotspot_toggle_repeater",
                    title = if (hotspotState.repeaterState.isActive) {
                        tr("Остановить Wi-Fi Повторитель", "Stop Wi-Fi Repeater")
                    } else {
                        tr("Wi-Fi Повторитель (без Root)", "Wi-Fi Direct Repeater (no Root)")
                    },
                    subtitle = if (hotspotState.repeaterState.isActive && hotspotState.repeaterState.ssid.isNotBlank()) {
                        "SSID: ${hotspotState.repeaterState.ssid}"
                    } else {
                        tr("Создать отдельную точку доступа Wi-Fi Direct", "Create dedicated Wi-Fi Direct hotspot")
                    },
                    selected = hotspotState.repeaterState.isActive,
                    badge = if (hotspotState.repeaterState.isActive) "ON" else tr("Без Root", "No Root"),
                    testTag = "quick_hotspot_repeater_option",
                    onClick = {
                        if (hotspotState.repeaterState.isActive) {
                            onToggleWifiRepeater()
                        } else {
                            onOpenHotspotSettings()
                        }
                    },
                ),
                QuickSheetOption(
                    key = "hotspot_open_android_tether",
                    title = tr("Открыть «Точку доступа» Android", "Open Android Hotspot settings"),
                    subtitle = tr("Включить раздачу Wi-Fi или USB-модем в системе", "Enable system Wi-Fi Hotspot or USB tethering"),
                    testTag = "quick_hotspot_android_settings_option",
                    onClick = { openSystemTetheringSettings(context) },
                ),
            ),
            footerActionLabel = tr("Все настройки раздачи VPN и устройства…", "All VPN Hotspot settings & devices…"),
            footerActionTestTag = "quick_hotspot_open_full_settings",
            onFooterAction = onOpenHotspotSettings,
            onDismiss = { hotspotSheetOpen = false },
        )
    }
}

@Composable
internal fun QuickAddPlaceholderTile(
    availableCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .height(QUICK_TILE_HEIGHT)
            .testTag("quick_add_module_tile")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier.height(32.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column {
                Text(
                    text = tr("Добавить модуль", "Add tile"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tr("Ещё доступно: $availableCount", "Available: $availableCount"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun QuickAddPlaceholderBanner(
    availableCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_add_module_banner")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Добавить плитку", "Add quick tile"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tr("Ещё доступно модулей: $availableCount", "More tiles available: $availableCount"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun QuickDropdownTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    isLocked: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileInteraction = rememberExpressiveInteractionSource()
    val tileShape = rememberExpressiveShape(
        interactionSource = tileInteraction,
        restingRadius = 28.dp,
        pressedRadius = 16.dp,
    )
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val oledTileBorder = if (isPureOled) {
        BorderStroke(width = 1.dp, color = cs.outlineVariant.copy(alpha = 0.55f))
    } else {
        null
    }
    Card(
        modifier = modifier
            .height(QUICK_TILE_HEIGHT)
            .expressiveBounce(tileInteraction, pressedScale = 0.965f)
            .testTag(testTag)
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.CARD, variantSeed = testTag.hashCode())
            .clickable(interactionSource = tileInteraction, indication = null, onClick = onClick)
            .let { if (isLocked) it.alpha(0.56f) else it },
        shape = tileShape,
        border = glassBorderStroke(tier = GlassTier.CARD) ?: oledTileBorder,
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(cs.surfaceContainerLow, tier = GlassTier.CARD),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Icon(
                    imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isLocked) tr("Заблокировано при активном VPN", "Locked while VPN is active") else null,
                    tint = if (isLocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (isLocked) 16.dp else 20.dp),
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickToggleTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    isLocked: Boolean = false,
    showLiveBadge: Boolean = false,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val toggleTier = if (checked) GlassTier.ELEVATED else GlassTier.CARD
    val tileInteraction = rememberExpressiveInteractionSource()
    val tileShape = rememberExpressiveShape(
        interactionSource = tileInteraction,
        selected = checked,
        restingRadius = 28.dp,
        selectedRadius = 22.dp,
        pressedRadius = 16.dp,
    )
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val oledToggleBorder = if (isPureOled) {
        BorderStroke(
            width = 1.dp,
            color = if (checked) cs.primary.copy(alpha = 0.42f) else cs.outlineVariant.copy(alpha = 0.55f),
        )
    } else {
        null
    }
    Card(
        modifier = modifier
            .height(QUICK_TILE_HEIGHT)
            .expressiveBounce(tileInteraction, pressedScale = 0.965f)
            .testTag(testTag)
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = toggleTier, variantSeed = testTag.hashCode())
            .clickable(interactionSource = tileInteraction, indication = null) {
                if (onOpenSettings != null) {
                    onOpenSettings()
                } else {
                    onToggle(!checked)
                }
            }
            .let { if (isLocked) it.alpha(0.56f) else it },
        shape = tileShape,
        border = glassBorderStroke(tier = toggleTier) ?: oledToggleBorder,
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(
                if (checked) {
                    if (isPureOled) cs.primaryContainer.copy(alpha = 0.30f) else cs.secondaryContainer.copy(alpha = 0.7f)
                } else {
                    cs.surfaceContainerLow
                },
                tier = toggleTier,
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = when {
                            isLocked -> MaterialTheme.colorScheme.onSurfaceVariant
                            checked -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (isLocked) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = tr("Заблокировано при активном VPN", "Locked while VPN is active"),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Switch(
                        checked = checked,
                        onCheckedChange = onToggle,
                        modifier = Modifier.graphicsLayer {
                            scaleX = 0.84f
                            scaleY = 0.84f
                        },
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickNavTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    isLocked: Boolean = false,
    showLiveBadge: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navTier = if (highlighted) GlassTier.ELEVATED else GlassTier.PILL
    val tileInteraction = rememberExpressiveInteractionSource()
    val tileShape = rememberExpressiveShape(
        interactionSource = tileInteraction,
        selected = highlighted,
        restingRadius = 28.dp,
        selectedRadius = 22.dp,
        pressedRadius = 16.dp,
    )
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val oledNavBorder = if (isPureOled) {
        BorderStroke(
            width = 1.dp,
            color = if (highlighted) cs.primary.copy(alpha = 0.42f) else cs.outlineVariant.copy(alpha = 0.55f),
        )
    } else {
        null
    }
    Card(
        modifier = modifier
            .height(QUICK_TILE_HEIGHT)
            .expressiveBounce(tileInteraction, pressedScale = 0.965f)
            .testTag(testTag)
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = navTier, variantSeed = testTag.hashCode())
            .clickable(interactionSource = tileInteraction, indication = null, onClick = onClick)
            .let { if (isLocked) it.alpha(0.56f) else it },
        shape = tileShape,
        border = glassBorderStroke(tier = navTier) ?: oledNavBorder,
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(
                if (highlighted) {
                    if (isPureOled) cs.primaryContainer.copy(alpha = 0.30f) else cs.secondaryContainer.copy(alpha = 0.65f)
                } else {
                    cs.surfaceContainerLow
                },
                tier = navTier,
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                if (isLocked) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = tr("Заблокировано при активном VPN", "Locked while VPN is active"),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
