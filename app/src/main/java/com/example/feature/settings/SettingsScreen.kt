package com.example.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.ForkRight
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.widget.Toast
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.core.config.FptnConstants
import com.example.core.haptics.HapticEngine
import com.example.core.logging.AppLogStore
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSectionHeader
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedBannerTone
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedInfoBanner
import com.example.core.ui.components.UnifiedPopupDialog
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.localizedName
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.data.remote.AppUpdateStatus
import com.example.data.repository.FptnProjectMeta
import com.example.domain.dns.DnsEndpointParser
import com.example.domain.model.AppLanguage
import com.example.domain.model.DnsMode
import com.example.domain.model.VpnSettings
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState
import com.example.vpn.hotspot.VpnHotspotManager
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    bottomNavInset: androidx.compose.ui.unit.Dp,
    onOpenTokens: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenManualOverrides: () -> Unit,
    onOpenBypass: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenTunneling: () -> Unit,
    onOpenServerRouting: () -> Unit = {},
    onOpenHotspot: () -> Unit = {},
    onOpenAdAway: () -> Unit = {},
    onOpenRoot: () -> Unit,
    onOpenAdditional: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenOrigBypass: () -> Unit = onOpenBypass,
    onOpenOrigPerApp: () -> Unit = onOpenTunneling,
    onOpenOrigExperimental: () -> Unit = onOpenAdditional,
    onOpenHelpGuide: () -> Unit = {},
    onOpenFptnTribute: () -> Unit = {},
    onReplayWelcomeShowcase: () -> Unit = {},
    onOpenLiveTutorialPicker: () -> Unit = {},
    onLaunchEasterEgg: () -> Unit = {},
    onRefreshProjectMeta: () -> Unit,
    appUpdateStatus: AppUpdateStatus = AppUpdateStatus.Idle,
    onCheckForUpdates: () -> Unit = {},
    onVerifyRootLive: () -> Unit = {},
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onToggleOriginalFptnSettingsOnly: (Boolean) -> Unit = {},
    onClearLogs: () -> Unit = {},
    onShowLockedMessage: () -> Unit,
    onConfirmExit: () -> Unit,
    onNavigateToRoute: (String) -> Unit = {},
    applyNavBarsInset: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val isRu = LocalIsRussian.current
    val isVpnActive = uiState.isVpnActive
    val settings = uiState.settings
    val isTwoColumn = applyNavBarsInset

    var showExitDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchResults = remember(searchQuery) { SettingsSearchIndex.search(searchQuery) }
    val isSearching = searchQuery.isNotBlank()

    val hasSuBinary by produceState(initialValue = false, key1 = uiState.isRootAvailable) {
        value = if (uiState.isRootAvailable) {
            true
        } else {
            withContext(Dispatchers.IO) { RootShellManager.hasSuBinaryOnDevice() }
        }
    }

    val dnsAutoLabel = stringResource(R.string.settings_dns_auto)
    val dnsAdguardLabel = stringResource(R.string.settings_dns_adguard)
    val dnsCustomLabel = tr("Свой DNS", "Custom DNS")
    val activeDnsSummary = remember(
        settings.dnsMode,
        settings.customDnsUrl,
        settings.dnsPrimary,
        dnsAutoLabel,
        dnsAdguardLabel,
        dnsCustomLabel,
    ) {
        when (settings.dnsMode) {
            DnsMode.AUTO_VPN -> dnsAutoLabel
            DnsMode.SMART_DNS_DOH -> {
                val host = DnsEndpointParser.parse(settings.customDnsUrl).getOrNull()?.host
                    ?: settings.customDnsUrl
                "$dnsCustomLabel • $host"
            }
            DnsMode.ADBLOCK_DNS -> dnsAdguardLabel
            DnsMode.CUSTOM_IPV4 -> "IPv4 ${settings.dnsPrimary}"
        }
    }

    val openAction = remember(hapticEngine, view, onShowLockedMessage) {
        { locked: Boolean, action: () -> Unit ->
            if (locked) {
                hapticEngine.performLockedReject(view)
                onShowLockedMessage()
            } else {
                hapticEngine.performNavigationClick(view)
                action()
            }
        }
    }

    val maxContentWidth = if (isTwoColumn) 1040.dp else 600.dp

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .let { m -> if (applyNavBarsInset) m.navigationBarsPadding() else m }
            .testTag("settings_lazy_column"),
        contentPadding = PaddingValues(
            start = if (isTwoColumn) 28.dp else 20.dp,
            end = if (isTwoColumn) 28.dp else 20.dp,
            top = 16.dp,
            bottom = bottomNavInset + 56.dp,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        com.example.feature.onboarding.InteractiveExpressiveShape(
                            petals = 8,
                            waveDepth = 0.13f,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            size = 48.dp,
                            rotationDurationMs = 16_000,
                            hapticEngine = hapticEngine,
                            modifier = Modifier.testTag("settings_expressive_shape_emblem"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = tr("Настройки", "Settings"),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val fptnPillInteraction = rememberExpressiveInteractionSource()
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (MaterialTheme.colorScheme.surface.luminance() < 0.45f) {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
                            },
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .expressiveBounce(fptnPillInteraction, pressedScale = 0.90f)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = fptnPillInteraction,
                                    indication = androidx.compose.material3.ripple(),
                                ) {
                                    hapticEngine.performNavigationClick(view)
                                    onOpenFptnTribute()
                                }
                                .testTag("settings_replay_welcome_chip"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = tr("О проекте FPTN", "About FPTN"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "FPTN",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        CompactLanguageToggle(
                            isRussianActive = LocalIsRussian.current,
                            onSelectLanguage = { lang ->
                                hapticEngine.performSegmentTick(view)
                                onSelectAppLanguage(lang)
                            },
                        )
                    }
                }
            }
        }

        item(key = "settings_global_search_bar") {
            val cs = MaterialTheme.colorScheme
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .testTag("settings_search_input"),
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                placeholder = {
                    Text(
                        text = tr(
                            "Поиск настроек (SNI, AdAway, DNS, AMOLED…)",
                            "Search settings (SNI, AdAway, DNS, AMOLED…)",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = tr("Поиск по настройкам", "Search settings"),
                        tint = cs.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (isSearching) {
                        IconButton(
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                searchQuery = ""
                            },
                            modifier = Modifier.testTag("settings_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr("Очистить поиск", "Clear search"),
                                tint = cs.onSurfaceVariant,
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cs.surfaceContainerHigh,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                    focusedBorderColor = cs.primary.copy(alpha = 0.65f),
                    unfocusedBorderColor = cs.outlineVariant.copy(alpha = 0.45f),
                ),
            )
        }

        if (isSearching) {
            item(key = "settings_search_results_block") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth),
                ) {
                    if (searchResults.isEmpty()) {
                        SettingsCardGroup {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = tr(
                                        "Ничего не найдено по запросу «$searchQuery»",
                                        "No settings found for \"$searchQuery\"",
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = tr(
                                        "Попробуйте ввести название на русском или английском — поиск работает на обоих языках:",
                                        "Try Russian or English keywords — search works in both languages:",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SettingsSearchIndex.suggestedQueries.forEach { chipQuery ->
                                        AssistChip(
                                            onClick = {
                                                hapticEngine.performSegmentTick(view)
                                                searchQuery = chipQuery
                                            },
                                            label = { Text(chipQuery) },
                                            modifier = Modifier.testTag("settings_search_suggestion_$chipQuery"),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        SettingsCardGroup {
                            searchResults.forEachIndexed { idx, item ->
                                val locked = item.requiresDisconnectedVpn && isVpnActive
                                val rowIcon = when (item.icon) {
                                    SettingsSearchIcon.TOKENS -> Icons.Rounded.VpnKey
                                    SettingsSearchIcon.PRESETS -> Icons.Rounded.Hub
                                    SettingsSearchIcon.OVERRIDES -> Icons.Rounded.Tune
                                    SettingsSearchIcon.BYPASS -> Icons.Rounded.Security
                                    SettingsSearchIcon.DNS -> Icons.Rounded.Dns
                                    SettingsSearchIcon.TUNNELING -> Icons.AutoMirrored.Rounded.AltRoute
                                    SettingsSearchIcon.SERVER_ROUTING -> Icons.AutoMirrored.Rounded.AltRoute
                                    SettingsSearchIcon.ADAWAY -> Icons.Rounded.Block
                                    SettingsSearchIcon.ROOT -> Icons.Rounded.AdminPanelSettings
                                    SettingsSearchIcon.HOTSPOT -> Icons.Rounded.WifiTethering
                                    SettingsSearchIcon.STABILITY -> Icons.Rounded.MonitorHeart
                                    SettingsSearchIcon.APPEARANCE -> Icons.Rounded.Palette
                                    SettingsSearchIcon.PERMISSIONS -> Icons.Rounded.Shield
                                    SettingsSearchIcon.LOGS -> Icons.Rounded.BugReport
                                    SettingsSearchIcon.BACKUP -> Icons.Rounded.Backup
                                    SettingsSearchIcon.HELP -> Icons.Rounded.HelpOutline
                                }
                                SettingsRowItem(
                                    icon = rowIcon,
                                    title = item.localizedTitle(isRu),
                                    subtitle = "${item.localizedSection(isRu)} · ${item.localizedSubtitle(isRu)}",
                                    testTag = "settings_search_result_${item.id}",
                                    isLocked = locked,
                                    onClick = {
                                        openAction(locked) {
                                            onNavigateToRoute(item.route)
                                        }
                                    },
                                )
                                if (idx < searchResults.lastIndex) {
                                    SettingsDivider()
                                }
                            }
                        }
                    }
                }
            }
        } else {
        if (isVpnActive && !settings.originalFptnSettingsOnly) {
            item(key = "settings_vpn_active_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth),
                ) {
                    UnifiedInfoBanner(
                        icon = Icons.Rounded.Sync,
                        title = tr("VPN активен", "VPN is active"),
                        subtitle = stringResource(R.string.settings_vpn_active_banner),
                        tone = UnifiedBannerTone.WARNING,
                        modifier = Modifier.testTag("settings_vpn_locked_banner"),
                    )
                }
            }
        }

        val availableUpdate = (appUpdateStatus as? AppUpdateStatus.UpdateAvailable)?.info
        if (availableUpdate != null) {
            item(key = "settings_update_available_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxContentWidth),
                ) {
                    UnifiedInfoBanner(
                        icon = Icons.Rounded.SystemUpdate,
                        title = stringResource(
                            R.string.settings_updates_banner_title,
                            availableUpdate.latestVersion,
                        ),
                        subtitle = stringResource(R.string.settings_updates_banner_subtitle),
                        badge = "v${availableUpdate.latestVersion}",
                        tone = UnifiedBannerTone.SUCCESS,
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            showUpdateDialog = true
                        },
                        modifier = Modifier.testTag("settings_update_available_banner"),
                    )
                }
            }
        }

        item(key = "settings_original_fptn_only_toggle") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxContentWidth)
                    .tourAnchor("settings_original_fptn_only_switch"),
            ) {
                SettingsCardGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable {
                                val next = !settings.originalFptnSettingsOnly
                                hapticEngine.performToggle(view, next)
                                onToggleOriginalFptnSettingsOnly(next)
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Только настройки ориг. FPTN", "Original FPTN settings only"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (settings.originalFptnSettingsOnly) {
                                    tr(
                                        "Показано только классическое меню оригинального FPTN",
                                        "Showing only the classic original FPTN menu",
                                    )
                                } else {
                                    tr(
                                        "Скрыть расширенные разделы и оставить только меню ориг. FPTN",
                                        "Hide extended sections and show only the original FPTN menu",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.originalFptnSettingsOnly,
                            onCheckedChange = { enabled ->
                                hapticEngine.performToggle(view, enabled)
                                onToggleOriginalFptnSettingsOnly(enabled)
                            },
                            modifier = Modifier.testTag("settings_original_fptn_only_switch"),
                        )
                    }
                }
            }
        }

        if (settings.originalFptnSettingsOnly) {
            item(key = "settings_original_fptn_block") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    OriginalFptnSettingsSection(
                        isVpnActive = isVpnActive,
                        profilesCount = uiState.profiles.size,
                        projectMeta = uiState.projectMeta,
                        isLoadingProjectMeta = uiState.isLoadingProjectMeta,
                        hapticEngine = hapticEngine,
                        openAction = openAction,
                        onOpenTokens = onOpenTokens,
                        onOpenBypass = onOpenOrigBypass,
                        onOpenTunneling = onOpenOrigPerApp,
                        onOpenAdditional = onOpenOrigExperimental,
                        onOpenPermissions = onOpenPermissions,
                        onOpenLogs = onOpenLogs,
                        onClearLogs = onClearLogs,
                        onOpenBackup = onOpenBackup,
                        onOpenFptnTribute = onOpenFptnTribute,
                        onRefreshProjectMeta = onRefreshProjectMeta,
                        onRequestExitDialog = { showExitDialog = true },
                        appUpdateStatus = appUpdateStatus,
                        onCheckForUpdates = onCheckForUpdates,
                        onShowUpdateDialog = { showUpdateDialog = true },
                    )
                }
            }
        } else if (isTwoColumn) {
            item(key = "settings_two_col_body") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1040.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsSectionHeader(stringResource(R.string.settings_section_connection))
                        ConnectionSettingsCard(
                            profilesCount = uiState.profiles.size,
                            settings = settings,
                            openAction = openAction,
                            onOpenTokens = onOpenTokens,
                            onOpenPresets = onOpenPresets,
                            onOpenBypass = onOpenBypass,
                        )
                        SettingsSectionHeader(stringResource(R.string.settings_section_network))
                        NetworkSettingsCard(
                            settings = settings,
                            activeDnsSummary = activeDnsSummary,
                            openAction = openAction,
                            onOpenDns = onOpenDns,
                            onOpenTunneling = onOpenTunneling,
                            onOpenServerRouting = onOpenServerRouting,
                            onOpenAdAway = onOpenAdAway,
                        )
                        SettingsSectionHeader(tr("Root и раздача VPN", "Root & VPN Hotspot"))
                        RootAndHotspotSettingsCard(
                            settings = settings,
                            isRootAvailable = uiState.isRootAvailable,
                            hasSuBinary = hasSuBinary,
                            isRootActionBusy = uiState.isRootActionBusy,
                            hapticEngine = hapticEngine,
                            openAction = openAction,
                            onOpenRoot = onOpenRoot,
                            onOpenHotspot = onOpenHotspot,
                            onVerifyRootLive = onVerifyRootLive,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsSectionHeader(stringResource(R.string.settings_section_stability))
                        StabilitySettingsCard(
                            settings = settings,
                            openAction = openAction,
                            onOpenAdditional = onOpenAdditional,
                            onOpenManualOverrides = onOpenManualOverrides,
                        )
                        SettingsSectionHeader(tr("Внешний вид", "Appearance"))
                        PersonalizationSettingsCard(
                            settings = settings,
                            openAction = openAction,
                            onOpenAppearance = onOpenAppearance,
                        )
                        SettingsSectionHeader(stringResource(R.string.settings_section_system))
                        SystemSettingsCard(
                            appUpdateStatus = appUpdateStatus,
                            projectMeta = uiState.projectMeta,
                            isLoadingProjectMeta = uiState.isLoadingProjectMeta,
                            hapticEngine = hapticEngine,
                            openAction = openAction,
                            onOpenHelpGuide = onOpenHelpGuide,
                            onOpenPermissions = onOpenPermissions,
                            onOpenLogs = onOpenLogs,
                            onOpenBackup = onOpenBackup,
                            onCheckForUpdates = onCheckForUpdates,
                            onShowUpdateDialog = { showUpdateDialog = true },
                            onRefreshProjectMeta = onRefreshProjectMeta,
                            onOpenFptnTribute = onOpenFptnTribute,
                            onRequestExitDialog = { showExitDialog = true },
                        )
                        EasterEggVersionFooter(
                            hapticEngine = hapticEngine,
                            bestScore = settings.easterEggBestScore,
                            onLaunchEasterEgg = onLaunchEasterEgg,
                        )
                    }
                }
            }
        } else {
            // Granular keyed LazyColumn items on phones organized in clear functional groups
            item(key = "section_connection_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(stringResource(R.string.settings_section_connection))
                }
            }
            item(key = "card_connection") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    ConnectionSettingsCard(
                        profilesCount = uiState.profiles.size,
                        settings = settings,
                        openAction = openAction,
                        onOpenTokens = onOpenTokens,
                        onOpenPresets = onOpenPresets,
                        onOpenBypass = onOpenBypass,
                    )
                }
            }
            item(key = "section_network_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(stringResource(R.string.settings_section_network))
                }
            }
            item(key = "card_network") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    NetworkSettingsCard(
                        settings = settings,
                        activeDnsSummary = activeDnsSummary,
                        openAction = openAction,
                        onOpenDns = onOpenDns,
                        onOpenTunneling = onOpenTunneling,
                        onOpenServerRouting = onOpenServerRouting,
                        onOpenAdAway = onOpenAdAway,
                    )
                }
            }
            item(key = "section_stability_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(stringResource(R.string.settings_section_stability))
                }
            }
            item(key = "card_stability") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    StabilitySettingsCard(
                        settings = settings,
                        openAction = openAction,
                        onOpenAdditional = onOpenAdditional,
                        onOpenManualOverrides = onOpenManualOverrides,
                    )
                }
            }
            item(key = "section_root_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(tr("Root и раздача VPN", "Root & VPN Hotspot"))
                }
            }
            item(key = "card_root_hotspot") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    RootAndHotspotSettingsCard(
                        settings = settings,
                        isRootAvailable = uiState.isRootAvailable,
                        hasSuBinary = hasSuBinary,
                        isRootActionBusy = uiState.isRootActionBusy,
                        hapticEngine = hapticEngine,
                        openAction = openAction,
                        onOpenRoot = onOpenRoot,
                        onOpenHotspot = onOpenHotspot,
                        onVerifyRootLive = onVerifyRootLive,
                    )
                }
            }
            item(key = "section_personalization_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(tr("Внешний вид", "Appearance"))
                }
            }
            item(key = "card_personalization") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    PersonalizationSettingsCard(
                        settings = settings,
                        openAction = openAction,
                        onOpenAppearance = onOpenAppearance,
                    )
                }
            }
            item(key = "section_system_header") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SettingsSectionHeader(stringResource(R.string.settings_section_system))
                }
            }
            item(key = "card_system") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    SystemSettingsCard(
                        appUpdateStatus = appUpdateStatus,
                        projectMeta = uiState.projectMeta,
                        isLoadingProjectMeta = uiState.isLoadingProjectMeta,
                        hapticEngine = hapticEngine,
                        openAction = openAction,
                        onOpenHelpGuide = onOpenHelpGuide,
                        onOpenPermissions = onOpenPermissions,
                        onOpenLogs = onOpenLogs,
                        onOpenBackup = onOpenBackup,
                        onCheckForUpdates = onCheckForUpdates,
                        onShowUpdateDialog = { showUpdateDialog = true },
                        onRefreshProjectMeta = onRefreshProjectMeta,
                        onOpenFptnTribute = onOpenFptnTribute,
                        onRequestExitDialog = { showExitDialog = true },
                    )
                }
            }
            item(key = "settings_version_easter_egg") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    EasterEggVersionFooter(
                        hapticEngine = hapticEngine,
                        bestScore = settings.easterEggBestScore,
                        onLaunchEasterEgg = onLaunchEasterEgg,
                    )
                }
            }
        }
        }
    }

    val updateInfo = (appUpdateStatus as? AppUpdateStatus.UpdateAvailable)?.info
    if (showUpdateDialog && updateInfo != null) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text(stringResource(R.string.settings_updates_dialog_title, updateInfo.latestVersion)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            R.string.settings_updates_dialog_current,
                            updateInfo.currentVersion,
                            updateInfo.latestVersion,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (updateInfo.releaseNotes.isNotBlank()) {
                        Text(
                            text = updateInfo.releaseNotes.take(600),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                val targetUrl = updateInfo.recommendedAsset?.downloadUrl ?: updateInfo.releaseUrl
                val confirmLabel = if (updateInfo.recommendedAsset != null) {
                    stringResource(
                        R.string.settings_updates_download_abi,
                        updateInfo.devicePrimaryAbi ?: "APK",
                    )
                } else {
                    stringResource(R.string.settings_updates_open_releases)
                }
                UnifiedActionButton(
                    label = confirmLabel,
                    style = UnifiedButtonStyle.PRIMARY,
                    testTag = "update_download_confirm_button",
                    onClick = {
                        hapticEngine.performConfirm(view)
                        showUpdateDialog = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                        }
                    },
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (updateInfo.recommendedAsset != null) {
                        TextButton(
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                showUpdateDialog = false
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(updateInfo.releaseUrl)),
                                    )
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("GitHub")
                        }
                    }
                    TextButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            showUpdateDialog = false
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("update_dialog_cancel_button"),
                    ) {
                        Text(stringResource(R.string.tokens_cancel_button))
                    }
                }
            },
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text(stringResource(R.string.settings_exit_dialog_title)) },
            text = {
                Text(stringResource(R.string.settings_exit_dialog_message))
            },
            confirmButton = {
                UnifiedActionButton(
                    label = stringResource(R.string.settings_exit_confirm),
                    style = UnifiedButtonStyle.DESTRUCTIVE,
                    testTag = "exit_confirm_button",
                    onClick = {
                        hapticEngine.performDestructiveAction(view)
                        showExitDialog = false
                        onConfirmExit()
                    },
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        showExitDialog = false
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("exit_cancel_button"),
                ) {
                    Text(stringResource(R.string.tokens_cancel_button))
                }
            },
        )
    }
}

@Composable
private fun ConnectionSettingsCard(
    profilesCount: Int,
    settings: VpnSettings,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenTokens: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenBypass: () -> Unit,
) {
    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.HERO, variantSeed = 0) {
        SettingsRowItem(
            icon = Icons.Rounded.VpnKey,
            title = stringResource(R.string.settings_tokens_title),
            subtitle = stringResource(R.string.settings_tokens_subtitle),
            testTag = "settings_tokens_row",
            isLocked = false,
            trailingBadge = {
                SettingsDarkBadgePill(
                    text = "$profilesCount",
                    highlighted = profilesCount > 0,
                )
            },
            onClick = { openAction(false, onOpenTokens) },
        )
        SettingsDivider()
        SettingsRowItem(
            icon = Icons.Rounded.Security,
            title = stringResource(R.string.settings_bypass_title),
            subtitle = "${settings.bypassMethod.localizedShortTitle()} • SNI ${settings.customSni}",
            testTag = "settings_bypass_row",
            isLocked = false,
            onClick = { openAction(false, onOpenBypass) },
        )
        SettingsDivider()
        val activePresetLabel = settings.networkPresets
            .firstOrNull { it.id == settings.activePresetId }?.localizedName()
        val presetsCountLabel = stringResource(R.string.settings_presets_count, settings.networkPresets.size)
        val presetsAutoSuffix = stringResource(R.string.settings_presets_auto_suffix)
        val presetsSubtitle = remember(activePresetLabel, presetsCountLabel, settings.autoSwitchPresetsByNetwork, presetsAutoSuffix) {
            buildString {
                append(activePresetLabel ?: presetsCountLabel)
                if (settings.autoSwitchPresetsByNetwork) {
                    append(" • $presetsAutoSuffix")
                }
            }
        }
        SettingsRowItem(
            icon = Icons.Rounded.Tune,
            title = stringResource(R.string.settings_presets_title),
            subtitle = presetsSubtitle,
            testTag = "settings_presets_row",
            isLocked = false,
            onClick = { openAction(false, onOpenPresets) },
        )
    }
}

@Composable
private fun NetworkSettingsCard(
    settings: VpnSettings,
    activeDnsSummary: String,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenDns: () -> Unit,
    onOpenTunneling: () -> Unit,
    onOpenServerRouting: () -> Unit,
    onOpenAdAway: () -> Unit,
) {
    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.CARD, variantSeed = 1) {
        SettingsRowItem(
            icon = Icons.Rounded.Dns,
            title = stringResource(R.string.settings_dns_title),
            subtitle = activeDnsSummary,
            testTag = "settings_dns_row",
            isLocked = false,
            onClick = { openAction(false, onOpenDns) },
        )
        SettingsDivider()
        val customRulesCount = settings.customDirectDomains.size + settings.customVpnDomains.size
        val domainsCountLabel = stringResource(R.string.settings_domains_count, customRulesCount)
        val regionShortTitle = settings.bypassRegion.localizedShortTitle()
        val splitModeTitle = settings.splitTunnelMode.localizedTitle()
        val tunnelingSubtitle = remember(regionShortTitle, splitModeTitle, customRulesCount, domainsCountLabel) {
            buildString {
                append(regionShortTitle)
                append(" • ")
                append(splitModeTitle)
                if (customRulesCount > 0) append(" • $domainsCountLabel")
            }
        }
        SettingsRowItem(
            icon = Icons.AutoMirrored.Rounded.AltRoute,
            title = stringResource(R.string.settings_tunneling_title),
            subtitle = tunnelingSubtitle,
            testTag = "settings_tunneling_row",
            isLocked = false,
            onClick = { openAction(false, onOpenTunneling) },
        )
        SettingsDivider()
        val activeServerRulesCount = settings.serverRoutingRules.count { it.enabled }
        SettingsRowItem(
            icon = Icons.Rounded.Hub,
            title = tr("Маршрутизация по серверам", "Per-Server Routing"),
            subtitle = if (activeServerRulesCount > 0) {
                tr(
                    "Активных правил: $activeServerRulesCount • Домены, поддомены и приложения",
                    "Active rules: $activeServerRulesCount • Domains, subdomains & apps",
                )
            } else {
                tr(
                    "Разные серверы для доменов, сервисов и приложений (без Root и с Root)",
                    "Dedicated servers per domain, ecosystem & app (non-Root & Root)",
                )
            },
            testTag = "settings_server_routing_row",
            isLocked = false,
            trailingBadge = if (activeServerRulesCount > 0) {
                { SettingsDarkBadgePill(text = "$activeServerRulesCount", highlighted = true) }
            } else {
                null
            },
            onClick = { openAction(false, onOpenServerRouting) },
        )
        SettingsDivider()
        AdAwaySettingsRowItem(
            onClick = { openAction(false, onOpenAdAway) },
        )
    }
}

@Composable
private fun RootAndHotspotSettingsCard(
    settings: VpnSettings,
    isRootAvailable: Boolean,
    hasSuBinary: Boolean,
    isRootActionBusy: Boolean,
    hapticEngine: HapticEngine,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenRoot: () -> Unit,
    onOpenHotspot: () -> Unit,
    onVerifyRootLive: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    val rootSubtitle = when {
        isRootAvailable && settings.useRootMode -> stringResource(R.string.settings_root_active_subtitle)
        isRootAvailable -> stringResource(R.string.settings_root_subtitle)
        isRootActionBusy -> tr("Запрос прав у Magisk / KernelSU / APatch…", "Waiting for Magisk / KernelSU / APatch…")
        hasSuBinary -> tr(
            "Обнаружен su • Нажмите, чтобы открыть раздел и проверить права Root",
            "su detected • Tap to open and grant or verify Root permissions",
        )
        else -> tr(
            "Проверить права Magisk / KernelSU / APatch, TUN, DNS, TTL и цепочку VPN",
            "Verify Magisk / KernelSU / APatch rights, TUN, DNS, TTL & VPN chaining",
        )
    }
    val rootBadgeLabel = when {
        isRootActionBusy -> tr("Проверка…", "Checking…")
        isRootAvailable && settings.useRootMode -> tr("Активен", "Active")
        isRootAvailable -> tr("Готов", "Ready")
        hasSuBinary -> tr("Нужен доступ", "Grant")
        else -> tr("Проверить", "Check")
    }

    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.ELEVATED, variantSeed = 5) {
        SettingsRowItem(
            icon = Icons.Rounded.AdminPanelSettings,
            title = stringResource(R.string.settings_root_title),
            subtitle = rootSubtitle,
            testTag = "settings_root_row",
            isLocked = false,
            trailingBadge = {
                SettingsDarkBadgePill(
                    text = rootBadgeLabel,
                    highlighted = isRootAvailable && settings.useRootMode,
                    busy = isRootActionBusy,
                )
            },
            onClick = { openAction(false, onOpenRoot) },
        )

        if (!isRootAvailable) {
            SettingsDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("settings_restore_root_row")
                    .clickable(enabled = !isRootActionBusy) {
                        hapticEngine.performSuccess(view)
                        onVerifyRootLive()
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer.copy(alpha = if (isDark) 0.34f else 0.52f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isRootActionBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = cs.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Проверить права Root прямо сейчас", "Check Root permissions now"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                    )
                    Text(
                        text = tr(
                            "Полезно для KernelSU, APatch и скрытого Magisk/Zygisk",
                            "Useful for KernelSU, APatch & Zygisk-hidden Magisk",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                SettingsDarkBadgePill(
                    text = tr("Запрос", "Test"),
                    highlighted = true,
                    busy = isRootActionBusy,
                )
            }
        }

        SettingsDivider()
        HotspotSettingsRowItem(
            ttlEnabled = settings.hotspotBypassCarrierTtl,
            ttlValue = settings.hotspotTtlValue,
            onClick = { openAction(false, onOpenHotspot) },
        )
    }
}

@Composable
private fun AdAwaySettingsRowItem(
    onClick: () -> Unit,
) {
    val adAwayState by com.example.vpn.adaway.RootAdAwayManager.uiState.collectAsStateWithLifecycle()
    val subtitle = when {
        adAwayState.isVpnFilterActive && adAwayState.isRootHostsApplied -> tr(
            "Активен · VPN-туннель и Root hosts · ${adAwayState.blockedHostsCount} доменов",
            "Active · VPN tunnel & Root hosts · ${adAwayState.blockedHostsCount} domains",
        )
        adAwayState.isVpnFilterActive -> tr(
            "Активен · VPN-туннель (без Root) · ${adAwayState.blockedHostsCount} доменов",
            "Active · VPN tunnel (no Root) · ${adAwayState.blockedHostsCount} domains",
        )
        adAwayState.isRootHostsApplied -> tr(
            "Активен · Системный hosts (Root) · ${adAwayState.blockedHostsCount} доменов",
            "Active · System hosts (Root) · ${adAwayState.blockedHostsCount} domains",
        )
        else -> tr(
            "Без Root внутри VPN-туннеля и через системный hosts с Root",
            "Works without Root inside VPN tunnel or via Root system hosts",
        )
    }
    SettingsRowItem(
        icon = Icons.Rounded.Security,
        title = tr("Блокировщик рекламы (AdAway)", "Ad-Blocker (AdAway)"),
        subtitle = subtitle,
        testTag = "settings_adaway_row",
        isLocked = false,
        trailingBadge = if (adAwayState.isApplied) {
            { SettingsDarkBadgePill(text = tr("Активен", "On"), highlighted = true) }
        } else {
            null
        },
        onClick = onClick,
    )
}

@Composable
private fun StabilitySettingsCard(
    settings: VpnSettings,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenAdditional: () -> Unit,
    onOpenManualOverrides: () -> Unit,
) {
    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.ELEVATED, variantSeed = 2) {
        val notifSummary = when (settings.notificationDisplayMode) {
            com.example.domain.model.NotificationDisplayMode.FULL_WITH_SPEED -> tr("Подробные уведомления", "Detailed notifications")
            com.example.domain.model.NotificationDisplayMode.MINIMAL_STEALTH -> tr("Минимальные (только статус)", "Minimal (status only)")
            com.example.domain.model.NotificationDisplayMode.SILENT_ERRORS_ONLY -> tr("Только ошибки (без звука)", "Errors only (silent)")
            com.example.domain.model.NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN -> tr("Без уведомлений (Root)", "No notifications (Root)")
        }
        val failoverSummary = if (settings.autoFailoverServer) {
            tr("Автосмена сервера: вкл.", "Auto-failover: on")
        } else {
            tr("Автосмена сервера: выкл.", "Auto-failover: off")
        }
        SettingsRowItem(
            icon = Icons.Rounded.MonitorHeart,
            title = stringResource(R.string.settings_additional_title),
            subtitle = "$failoverSummary • $notifSummary",
            testTag = "settings_additional_row",
            isLocked = false,
            onClick = { openAction(false, onOpenAdditional) },
        )
        SettingsDivider()
        val overridesCount = settings.manualOverrides.size
        SettingsRowItem(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.settings_overrides_title),
            subtitle = if (overridesCount > 0) {
                stringResource(R.string.settings_overrides_active, overridesCount)
            } else {
                stringResource(R.string.settings_overrides_auto)
            },
            testTag = "settings_overrides_row",
            isLocked = false,
            onClick = { openAction(false, onOpenManualOverrides) },
        )
    }
}

@Composable
private fun PersonalizationSettingsCard(
    settings: VpnSettings,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenAppearance: () -> Unit,
) {
    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.CARD, variantSeed = 4) {
        val hapticsLabel = stringResource(
            if (settings.enableHaptics) R.string.settings_appearance_haptics_on else R.string.settings_appearance_haptics_off,
        )
        val glassLabel = if (settings.enableGlassDesign) {
            tr("Стекло", "Glass")
        } else {
            "Material 3"
        }
        SettingsRowItem(
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.settings_appearance_title),
            subtitle = "${settings.themeMode.localizedTitle()} • $glassLabel • $hapticsLabel",
            testTag = "settings_appearance_row",
            isLocked = false,
            onClick = { openAction(false, onOpenAppearance) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemSettingsCard(
    appUpdateStatus: AppUpdateStatus,
    projectMeta: FptnProjectMeta,
    isLoadingProjectMeta: Boolean,
    hapticEngine: HapticEngine,
    openAction: (Boolean, () -> Unit) -> Unit,
    onOpenHelpGuide: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenBackup: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onShowUpdateDialog: () -> Unit,
    onRefreshProjectMeta: () -> Unit,
    onOpenFptnTribute: () -> Unit = {},
    onRequestExitDialog: () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    var sponsorsExpanded by remember { mutableStateOf(false) }
    val arrowRotationState = animateFloatAsState(
        targetValue = if (sponsorsExpanded) 180f else 0f,
        label = "sponsorsArrow",
    )

    SettingsCardGroup(tier = com.example.core.ui.effects.GlassTier.CARD, variantSeed = 3) {
        SettingsRowItem(
            icon = Icons.Rounded.Backup,
            title = stringResource(R.string.settings_backup_title),
            subtitle = stringResource(R.string.settings_backup_subtitle),
            testTag = "settings_backup_row",
            isLocked = false,
            onClick = { openAction(false, onOpenBackup) },
        )
        SettingsDivider()
        SettingsRowItem(
            icon = Icons.Rounded.Shield,
            title = stringResource(R.string.settings_permissions_title),
            subtitle = stringResource(R.string.settings_permissions_subtitle),
            testTag = "settings_permissions_row",
            isLocked = false,
            onClick = { openAction(false, onOpenPermissions) },
        )
        SettingsDivider()
        LogsSettingsRowItem(
            onClick = { openAction(false, onOpenLogs) },
        )
        SettingsDivider()
        SettingsRowItem(
            icon = Icons.Rounded.School,
            title = tr("Помощь и обучение", "Help & Settings Guide"),
            subtitle = tr(
                "Шпаргалка по настройкам, интерактивное обучение и подсказки",
                "What each setting does, live interactive lessons & hints",
            ),
            testTag = "settings_help_guide_row",
            isLocked = false,
            onClick = { openAction(false, onOpenHelpGuide) },
        )
        SettingsDivider()
        val updateSubtitle = when (appUpdateStatus) {
            is AppUpdateStatus.Checking -> stringResource(R.string.settings_updates_checking_subtitle)
            is AppUpdateStatus.UpToDate -> stringResource(R.string.settings_updates_up_to_date_subtitle)
            is AppUpdateStatus.UpdateAvailable -> stringResource(
                R.string.settings_updates_available_subtitle,
                appUpdateStatus.info.latestVersion,
            )
            is AppUpdateStatus.NoReleasesYet -> stringResource(R.string.settings_updates_no_releases_subtitle)
            is AppUpdateStatus.Error -> stringResource(R.string.settings_updates_error_subtitle)
            is AppUpdateStatus.Idle -> stringResource(R.string.settings_updates_idle_subtitle)
        }
        SettingsRowItem(
            icon = Icons.Rounded.SystemUpdate,
            title = stringResource(R.string.settings_updates_title, BuildConfig.VERSION_NAME),
            subtitle = updateSubtitle,
            testTag = "settings_updates_row",
            isLocked = false,
            trailingBadge = {
                when (appUpdateStatus) {
                    is AppUpdateStatus.Checking -> SettingsDarkBadgePill(
                        text = tr("Проверка…", "Checking…"),
                        highlighted = false,
                        busy = true,
                    )
                    is AppUpdateStatus.UpdateAvailable -> SettingsDarkBadgePill(
                        text = "v${appUpdateStatus.info.latestVersion}",
                        highlighted = true,
                    )
                    is AppUpdateStatus.UpToDate -> SettingsDarkBadgePill(
                        text = tr("Актуальна", "Latest"),
                        highlighted = false,
                    )
                    else -> SettingsDarkBadgePill(
                        text = tr("Проверить", "Check"),
                        highlighted = false,
                    )
                }
            },
            onClick = {
                hapticEngine.performNavigationClick(view)
                if (appUpdateStatus is AppUpdateStatus.UpdateAvailable) {
                    onShowUpdateDialog()
                } else {
                    onCheckForUpdates()
                }
            },
        )
        SettingsDivider()
        SettingsRowItem(
            icon = Icons.Rounded.ForkRight,
            title = tr("GitHub этого форка", "Fork GitHub repository"),
            subtitle = tr(
                "Репозиторий, исходный код и релизы APK",
                "Source code, issues, and APK releases",
            ),
            testTag = "settings_fork_github_row",
            isLocked = false,
            trailingBadge = {
                SettingsDarkBadgePill(text = "GitHub", highlighted = false)
            },
            onClick = {
                hapticEngine.performNavigationClick(view)
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(FptnConstants.FORK_GITHUB_URL))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        )
        SettingsDivider()

        val cs = MaterialTheme.colorScheme
        val isDark = cs.surface.luminance() < 0.45f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("settings_sponsors_header")
                .clickable {
                    hapticEngine.performNavigationClick(view)
                    sponsorsExpanded = !sponsorsExpanded
                    if (sponsorsExpanded && !projectMeta.isLiveLoaded) {
                        onRefreshProjectMeta()
                    }
                }
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = cs.primaryContainer.copy(alpha = if (isDark) 0.32f else 0.48f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_sponsors_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                )
                Text(
                    text = stringResource(R.string.settings_sponsors_count, projectMeta.sponsors.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = arrowRotationState.value },
            )
        }

        SettingsSponsorsAndAboutContent(
            expanded = sponsorsExpanded,
            projectMeta = projectMeta,
            isLoadingProjectMeta = isLoadingProjectMeta,
            hapticEngine = hapticEngine,
            onRefreshProjectMeta = onRefreshProjectMeta,
            onOpenFptnTribute = onOpenFptnTribute,
        )

        SettingsDivider()
        SettingsRowItem(
            icon = Icons.AutoMirrored.Rounded.ExitToApp,
            title = stringResource(R.string.settings_exit_title),
            subtitle = stringResource(R.string.settings_exit_subtitle),
            isDestructive = true,
            testTag = "settings_exit_row",
            onClick = {
                hapticEngine.performDestructiveAction(view)
                onRequestExitDialog()
            },
        )
    }
}

@Composable
private fun SettingsDarkBadgePill(
    text: String,
    highlighted: Boolean = false,
    busy: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val bg = when {
        highlighted -> cs.primaryContainer
        isDark -> cs.surfaceContainerHigh
        else -> cs.surfaceContainerHighest.copy(alpha = 0.84f)
    }
    val borderColor = when {
        highlighted -> cs.primary.copy(alpha = if (isDark) 0.36f else 0.24f)
        else -> cs.outlineVariant.copy(alpha = if (isDark) 0.42f else 0.28f)
    }
    val fg = if (highlighted) {
        cs.onPrimaryContainer
    } else {
        cs.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.6.dp,
                    color = fg,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    isDestructive: Boolean = false,
    isLocked: Boolean = false,
    trailingBadge: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val accent = when {
        isLocked -> cs.onSurfaceVariant
        isDestructive -> cs.error
        else -> cs.primary
    }
    val iconPlateBg = when {
        isLocked -> cs.surfaceContainerHigh.copy(alpha = if (isDark) 0.55f else 0.72f)
        isDestructive -> cs.errorContainer.copy(alpha = if (isDark) 0.34f else 0.55f)
        else -> cs.primaryContainer.copy(alpha = if (isDark) 0.32f else 0.46f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
            .let { if (isLocked) it.alpha(0.58f) else it }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = iconPlateBg,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isDestructive && !isLocked) {
                    cs.error
                } else {
                    cs.onSurface
                },
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        if (trailingBadge != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingBadge()
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (isLocked) stringResource(R.string.settings_locked_cd) else null,
            tint = if (isLocked) cs.tertiary else cs.onSurfaceVariant,
            modifier = Modifier.size(if (isLocked) 18.dp else 22.dp),
        )
    }
}

@Composable
private fun HotspotSettingsRowItem(
    ttlEnabled: Boolean,
    ttlValue: Int,
    onClick: () -> Unit,
) {
    val hotspotState by VpnHotspotManager.state.collectAsStateWithLifecycle()
    val subtitle = when {
        hotspotState.isSharingActive -> tr(
            "Активна • ${hotspotState.activeClientCount} устр. • TTL $ttlValue",
            "Active • ${hotspotState.activeClientCount} clients • TTL $ttlValue",
        )
        hotspotState.repeaterState.isActive -> tr(
            "Wi-Fi Повторитель активен (${hotspotState.repeaterState.ssid.ifBlank { "P2P" }})",
            "Wi-Fi Repeater active (${hotspotState.repeaterState.ssid.ifBlank { "P2P" }})",
        )
        ttlEnabled -> tr(
            "Раздача VPN по Wi-Fi/USB • Обход оператора TTL $ttlValue",
            "Share VPN via Wi-Fi/USB • Carrier bypass TTL $ttlValue",
        )
        else -> tr(
            "Раздача VPN на другие устройства и Wi-Fi Повторитель",
            "Share VPN to other devices & Wi-Fi Direct Repeater",
        )
    }
    val activeBadge = when {
        hotspotState.isSharingActive -> tr("Вкл · ${hotspotState.activeClientCount}", "On · ${hotspotState.activeClientCount}")
        hotspotState.repeaterState.isActive -> "P2P"
        else -> null
    }
    SettingsRowItem(
        icon = Icons.Rounded.WifiTethering,
        title = tr("Раздача VPN (Hotspot)", "VPN Hotspot"),
        subtitle = subtitle,
        testTag = "settings_hotspot_row",
        isLocked = false,
        trailingBadge = activeBadge?.let { label ->
            { SettingsDarkBadgePill(text = label, highlighted = true) }
        },
        onClick = onClick,
    )
}

@Composable
private fun LogsSettingsRowItem(
    onClick: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        AppLogStore.syncLogsSnapshot()
    }
    val logCountFlow = remember {
        AppLogStore.logs.map { it.size }.distinctUntilChanged()
    }
    val logCount by logCountFlow.collectAsStateWithLifecycle(initialValue = AppLogStore.logs.value.size)
    SettingsRowItem(
        icon = Icons.Rounded.BugReport,
        title = stringResource(R.string.settings_logs_title),
        subtitle = stringResource(R.string.settings_logs_subtitle),
        testTag = "settings_logs_row",
        isLocked = false,
        trailingBadge = {
            SettingsDarkBadgePill(text = "$logCount", highlighted = false)
        },
        onClick = onClick,
    )
}
