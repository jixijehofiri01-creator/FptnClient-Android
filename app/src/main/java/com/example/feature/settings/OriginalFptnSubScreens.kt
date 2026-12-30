package com.example.feature.settings

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.Sync
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSectionHeader
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedBannerTone
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedInfoBanner
import com.example.core.ui.components.UnifiedPopupDialog
import com.example.core.ui.localization.tr
import com.example.domain.model.BypassMethod
import com.example.domain.model.DnsMode
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.SniScanProgress
import com.example.domain.model.SniSpoofingMode
import com.example.domain.model.SplitTunnelMode
import com.example.domain.model.VpnSettings
import com.example.vpn.service.FptnTileService
import kotlin.math.roundToInt

private val ORIG_ATTEMPTS_VALUES = intArrayOf(5, 15, 35, 999)

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

private fun isValidIpv4Dns(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    val parts = trimmed.split('.')
    if (parts.size != 4) return false
    return parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
}

/**
 * Pure original FPTN "Bypass blocking methods" screen (exact 1:1 fidelity with official
 * `FptnClient-Android` `BypassMethodsScreen.kt`, styled in Material Design 3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OriginalFptnBypassScreen(
    settings: VpnSettings,
    sniCatalogCount: Int,
    sniScanProgress: SniScanProgress,
    isVpnActive: Boolean = false,
    hapticEngine: HapticEngine,
    onSelectConnectionStrategy: (SlidingTunnelMode) -> Unit,
    onSelectBypassMethod: (BypassMethod) -> Unit,
    onSelectSniSpoofingMode: (SniSpoofingMode) -> Unit,
    onUpdateCustomSni: (String) -> Unit,
    onResetDefaultSni: () -> Unit,
    onStartSniAutoScan: () -> Unit,
    onStopSniAutoScan: () -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val isScanning = sniScanProgress.isScanning
    val controlsEnabled = !isScanning && !isVpnActive
    var strategyMenuExpanded by remember { mutableStateOf(false) }
    var spoofingMenuExpanded by remember { mutableStateOf(false) }
    var showEditSniDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = isScanning) {
        onStopSniAutoScan()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr("Методы обхода блокировок", "Bypass blocking methods"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            if (isScanning) onStopSniAutoScan()
                            onBack()
                        },
                        modifier = Modifier.testTag("orig_bypass_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = tr("Назад", "Back"),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .testTag("orig_bypass_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isVpnActive) {
                item(key = "orig_bypass_locked_banner") {
                    Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                        OrigVpnLockedBanner()
                    }
                }
            }
            // 1. Connection strategy card (exact upstream: single rolling / dual / triple)
            item(key = "orig_bypass_strategy") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSectionHeader(tr("Стратегия подключения", "Connection strategy"))
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ExposedDropdownMenuBox(
                                expanded = strategyMenuExpanded && controlsEnabled,
                                onExpandedChange = {
                                    if (controlsEnabled) strategyMenuExpanded = !strategyMenuExpanded
                                },
                            ) {
                                OutlinedTextField(
                                    value = settings.slidingTunnelMode.title,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = controlsEnabled,
                                    label = { Text(tr("Стратегия подключения", "Connection strategy")) },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(
                                            expanded = strategyMenuExpanded,
                                        )
                                    },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("orig_bypass_strategy_dropdown"),
                                )
                                ExposedDropdownMenu(
                                    expanded = strategyMenuExpanded && controlsEnabled,
                                    onDismissRequest = { strategyMenuExpanded = false },
                                ) {
                                    SlidingTunnelMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(mode.title, style = MaterialTheme.typography.bodyMedium)
                                                    Text(
                                                        mode.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            onClick = {
                                                hapticEngine.performSegmentTick(view)
                                                strategyMenuExpanded = false
                                                onSelectConnectionStrategy(mode)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Bypass method card (TLS Handshake Obfuscation vs SNI Reality + fingerprint spinner)
            item(key = "orig_bypass_method") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSectionHeader(tr("Методы обхода блокировок", "Bypass blocking methods"))
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .selectableGroup(),
                        ) {
                            OrigRadioOptionRow(
                                label = tr("TLS Handshake Obfuscation", "TLS Handshake Obfuscation"),
                                subtitle = tr(
                                    "Обфускация TLS-рукопожатия",
                                    "TLS handshake obfuscation",
                                ),
                                selected = settings.bypassMethod == BypassMethod.TLS_OBFUSCATION,
                                enabled = controlsEnabled,
                                testTag = "orig_bypass_tls_radio",
                                onSelect = {
                                    hapticEngine.performSegmentTick(view)
                                    onSelectBypassMethod(BypassMethod.TLS_OBFUSCATION)
                                },
                            )
                            SettingsDivider()
                            OrigRadioOptionRow(
                                label = tr("SNI Reality", "SNI Reality"),
                                subtitle = tr(
                                    "Маскировка под легитимный домен и отпечаток браузера",
                                    "Camouflage as a legitimate domain and browser fingerprint",
                                ),
                                selected = settings.bypassMethod == BypassMethod.SNI_REALITY,
                                enabled = controlsEnabled,
                                testTag = "orig_bypass_sni_radio",
                                onSelect = {
                                    hapticEngine.performSegmentTick(view)
                                    onSelectBypassMethod(BypassMethod.SNI_REALITY)
                                },
                            )

                            if (settings.bypassMethod == BypassMethod.SNI_REALITY) {
                                SettingsDivider()
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    ExposedDropdownMenuBox(
                                        expanded = spoofingMenuExpanded && controlsEnabled,
                                        onExpandedChange = {
                                            if (controlsEnabled) spoofingMenuExpanded = !spoofingMenuExpanded
                                        },
                                    ) {
                                        OutlinedTextField(
                                            value = settings.sniSpoofingMode.title,
                                            onValueChange = {},
                                            readOnly = true,
                                            enabled = controlsEnabled,
                                            label = { Text(tr("Отпечаток SNI", "SNI fingerprint")) },
                                            trailingIcon = {
                                                ExposedDropdownMenuDefaults.TrailingIcon(
                                                    expanded = spoofingMenuExpanded,
                                                )
                                            },
                                            modifier = Modifier
                                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                                .fillMaxWidth()
                                                .testTag("orig_bypass_spoofing_dropdown"),
                                        )
                                        ExposedDropdownMenu(
                                            expanded = spoofingMenuExpanded && controlsEnabled,
                                            onDismissRequest = { spoofingMenuExpanded = false },
                                        ) {
                                            SniSpoofingMode.entries.forEach { mode ->
                                                DropdownMenuItem(
                                                    text = { Text(mode.title) },
                                                    onClick = {
                                                        hapticEngine.performSegmentTick(view)
                                                        spoofingMenuExpanded = false
                                                        onSelectSniSpoofingMode(mode)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (settings.bypassMethod == BypassMethod.SNI_REALITY) {
                // 3. Current SNI card
                item(key = "orig_bypass_sni_card") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsSectionHeader(tr("Ваш текущий SNI", "Your current SNI"))
                        SettingsCardGroup {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clickable(enabled = controlsEnabled) {
                                            hapticEngine.performNavigationClick(view)
                                            showEditSniDialog = true
                                        }
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .testTag("orig_bypass_edit_sni_row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = settings.customSni.ifBlank { VpnSettings.DEFAULT_SNI_DOMAIN },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = tr(
                                                "Домен для маскировки TLS-соединения. Нажмите, чтобы изменить.",
                                                "Domain used to disguise TLS traffic. Tap to edit.",
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Auto-select SNI card
                item(key = "orig_bypass_auto_sni") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SettingsSectionHeader(tr("Автоподбор SNI", "Auto-select SNI"))
                        SettingsCardGroup {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = tr("Загружено SNI:", "Loaded SNI:"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = sniCatalogCount.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                if (isScanning) {
                                    val total = sniScanProgress.totalCount.coerceAtLeast(1)
                                    val checked = sniScanProgress.checkedCount.coerceIn(0, total)
                                    Text(
                                        text = tr(
                                            "Проверка: ${sniScanProgress.currentDomain.ifBlank { "…" }}",
                                            "Checking: ${sniScanProgress.currentDomain.ifBlank { "…" }}",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        LinearProgressIndicator(
                                            progress = { checked.toFloat() / total.toFloat() },
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "$checked/$total",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }

                                if (isScanning) {
                                    UnifiedActionButton(
                                        label = tr("Остановить проверку", "Stop checking"),
                                        icon = Icons.Rounded.Stop,
                                        style = UnifiedButtonStyle.OUTLINED,
                                        testTag = "orig_bypass_stop_scan_button",
                                        onClick = {
                                            hapticEngine.performDestructiveAction(view)
                                            onStopSniAutoScan()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    UnifiedActionButton(
                                        label = tr("Автоподбор SNI", "Auto-select SNI"),
                                        icon = Icons.Rounded.Security,
                                        style = UnifiedButtonStyle.PRIMARY,
                                        enabled = !isVpnActive,
                                        testTag = "orig_bypass_start_scan_button",
                                        onClick = {
                                            hapticEngine.performNavigationClick(view)
                                            onStartSniAutoScan()
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditSniDialog) {
        var draft by remember(settings.customSni) { mutableStateOf(settings.customSni) }
        UnifiedPopupDialog(
            title = tr("Ваш текущий SNI", "Your current SNI"),
            icon = Icons.Rounded.Public,
            confirmLabel = tr("Сохранить", "Save"),
            dismissLabel = tr("Отмена", "Cancel"),
            onDismiss = { showEditSniDialog = false },
            onConfirm = {
                val cleaned = draft.trim()
                if (cleaned.isNotEmpty()) {
                    onUpdateCustomSni(cleaned)
                }
                showEditSniDialog = false
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.trim() },
                    singleLine = true,
                    label = { Text("SNI") },
                    placeholder = { Text(VpnSettings.DEFAULT_SNI_DOMAIN) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        hapticEngine.performSegmentTick(view)
                        onResetDefaultSni()
                        showEditSniDialog = false
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Сбросить по умолчанию", "Reset to default"))
                }
            }
        }
    }
}

/**
 * Pure original FPTN "Per-App VPN / Tunneling settings" screen (exact 1:1 fidelity with
 * official `FptnClient-Android` `PerAppVpnModeScreen.kt`, without extra GeoIP/Root clutter).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OriginalFptnPerAppScreen(
    settings: VpnSettings,
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    isVpnActive: Boolean = false,
    hapticEngine: HapticEngine,
    onLoadInstalledApps: () -> Unit,
    onSetSplitTunnelDomainsEnabled: (Boolean) -> Unit,
    onSaveDirectDomains: (Set<String>) -> Unit,
    onSelectSplitTunnelMode: (SplitTunnelMode) -> Unit,
    onTogglePackage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var searchQuery by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }
    var showDomainsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onLoadInstalledApps()
    }

    val systemPackages by produceState(initialValue = emptySet<String>(), installedApps, context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            installedApps.mapNotNull { info ->
                val isSystem = runCatching {
                    val appInfo = pm.getApplicationInfo(info.packageName, 0)
                    (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                }.getOrDefault(false)
                if (isSystem) info.packageName else null
            }.toSet()
        }
    }

    val filteredApps = remember(installedApps, settings.selectedPackages, searchQuery, showSystemApps, systemPackages) {
        val q = searchQuery.trim()
        installedApps
            .filter { app ->
                (showSystemApps || app.packageName !in systemPackages || app.packageName in settings.selectedPackages) &&
                    (q.isEmpty() || app.appName.contains(q, ignoreCase = true) || app.packageName.contains(q, ignoreCase = true))
            }
            .sortedWith(
                compareByDescending<InstalledAppInfo> { it.packageName in settings.selectedPackages }
                    .thenBy { it.appName.lowercase() },
            )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr("Настройки туннелирования", "Tunneling settings"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onBack()
                        },
                        modifier = Modifier.testTag("orig_perapp_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = tr("Назад", "Back"),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .testTag("orig_perapp_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isVpnActive) {
                item(key = "orig_perapp_locked_banner") {
                    Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                        OrigVpnLockedBanner()
                    }
                }
            }
            // 1. Split tunnel domains card (exact upstream top card)
            item(key = "orig_perapp_domains") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSectionHeader(tr("Раздельное туннелирование доменов", "Split tunnel domains"))
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr(
                                            "Обходить VPN для доменов исключений",
                                            "Bypass VPN for excluded domains",
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = tr(
                                            "Собственных доменов: ${settings.customDirectDomains.size}",
                                            "Custom domains: ${settings.customDirectDomains.size}",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.smartRfRouting,
                                    enabled = !isVpnActive,
                                    onCheckedChange = { enabled ->
                                        hapticEngine.performToggle(view, enabled)
                                        onSetSplitTunnelDomainsEnabled(enabled)
                                    },
                                    modifier = Modifier.testTag("orig_perapp_domains_switch"),
                                )
                            }
                            UnifiedActionButton(
                                label = tr("Редактировать список доменов", "Edit domain list"),
                                style = UnifiedButtonStyle.TONAL,
                                enabled = !isVpnActive,
                                testTag = "orig_perapp_edit_domains_button",
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    showDomainsDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 2. Per-app VPN mode card
            item(key = "orig_perapp_mode") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSectionHeader(tr("Режим VPN для приложений", "Per-app VPN mode"))
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                                .selectableGroup(),
                        ) {
                            OrigRadioOptionRow(
                                label = tr("Все приложения", "All apps"),
                                subtitle = tr(
                                    "Использовать VPN для всех приложений (по умолчанию)",
                                    "Use VPN for all apps (default)",
                                ),
                                selected = settings.splitTunnelMode == SplitTunnelMode.ALL_APPS,
                                enabled = !isVpnActive,
                                testTag = "orig_perapp_all_radio",
                                onSelect = {
                                    hapticEngine.performSegmentTick(view)
                                    onSelectSplitTunnelMode(SplitTunnelMode.ALL_APPS)
                                },
                            )
                            SettingsDivider()
                            OrigRadioOptionRow(
                                label = tr("Только выбранные приложения", "Only allowed apps"),
                                subtitle = tr(
                                    "Через VPN работают только отмеченные программы",
                                    "Only selected apps will use VPN",
                                ),
                                selected = settings.splitTunnelMode == SplitTunnelMode.INCLUDE_SELECTED,
                                enabled = !isVpnActive,
                                testTag = "orig_perapp_include_radio",
                                onSelect = {
                                    hapticEngine.performSegmentTick(view)
                                    onSelectSplitTunnelMode(SplitTunnelMode.INCLUDE_SELECTED)
                                },
                            )
                            SettingsDivider()
                            OrigRadioOptionRow(
                                label = tr("Все, кроме выбранных", "Except disallowed apps"),
                                subtitle = tr(
                                    "Отмеченные программы будут работать напрямую без VPN",
                                    "Selected apps will bypass VPN",
                                ),
                                selected = settings.splitTunnelMode == SplitTunnelMode.EXCLUDE_SELECTED,
                                enabled = !isVpnActive,
                                testTag = "orig_perapp_exclude_radio",
                                onSelect = {
                                    hapticEngine.performSegmentTick(view)
                                    onSelectSplitTunnelMode(SplitTunnelMode.EXCLUDE_SELECTED)
                                },
                            )
                        }
                    }
                }
            }

            // 3. Search + show system apps
            item(key = "orig_perapp_search") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SettingsSectionHeader(tr("Приложения", "Applications"))
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                    )
                                },
                                placeholder = { Text(tr("Поиск приложений", "Search apps")) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("orig_perapp_search_input"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr("Показать системные приложения", "Show system apps"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = showSystemApps,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        showSystemApps = it
                                    },
                                    modifier = Modifier.testTag("orig_perapp_system_switch"),
                                )
                            }
                        }
                    }
                }
            }

            if (isLoadingApps && installedApps.isEmpty()) {
                item(key = "orig_perapp_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    val checked = app.packageName in settings.selectedPackages
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                    ) {
                        SettingsCardGroup {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(enabled = !isVpnActive && settings.splitTunnelMode != SplitTunnelMode.ALL_APPS) {
                                        hapticEngine.performToggle(view, !checked)
                                        onTogglePackage(app.packageName)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = checked,
                                    enabled = !isVpnActive && settings.splitTunnelMode != SplitTunnelMode.ALL_APPS,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        onTogglePackage(app.packageName)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDomainsDialog) {
        var text by remember(settings.customDirectDomains) {
            mutableStateOf(settings.customDirectDomains.sorted().joinToString("\n"))
        }
        UnifiedPopupDialog(
            title = tr("Список доменов", "Domain list"),
            confirmLabel = tr("Сохранить", "Save"),
            dismissLabel = tr("Отмена", "Cancel"),
            onDismiss = { showDomainsDialog = false },
            onConfirm = {
                val parsed = text.lines()
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                onSaveDirectDomains(parsed)
                showDomainsDialog = false
            },
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("example.com\ngosuslugi.ru") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Pure original FPTN "Experimental settings" screen (exact 1:1 fidelity with official
 * `FptnClient-Android` `ExperimentalSettingsScreen.kt`, styled in Material Design 3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OriginalFptnExperimentalScreen(
    settings: VpnSettings,
    isVpnActive: Boolean = false,
    hapticEngine: HapticEngine,
    onSetBlockAdsDns: (Boolean) -> Unit,
    onSetDomainBlacklistEnabled: (Boolean) -> Unit,
    onSaveDomainBlacklist: (Set<String>) -> Unit,
    onSetCustomDnsEnabled: (Boolean) -> Unit,
    onUpdateCustomDnsIpv4: (String) -> Unit,
    onSetShowTrafficInNotification: (Boolean) -> Unit,
    onSetShowSpeedGraph: (Boolean) -> Unit,
    onSetAutoFailoverServer: (Boolean) -> Unit,
    onUpdateMaxReconnectAttempts: (Int) -> Unit,
    onUpdateReconnectDelaySec: (Int) -> Unit,
    onSetReconnectOnNetworkChange: (Boolean) -> Unit,
    onSetEnableKillSwitch: (Boolean) -> Unit,
    onResetExperimentalDefaults: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current

    val activity = remember(context) { context.findActivityOrNull() }
    var allowLandscape by remember(activity) {
        mutableStateOf(activity?.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }
    var showBlacklistDialog by remember { mutableStateOf(false) }

    val customDnsEnabled = settings.dnsMode == DnsMode.CUSTOM_IPV4
    var customDnsInput by remember(settings.dnsPrimary) { mutableStateOf(settings.dnsPrimary) }
    val customDnsValid = customDnsInput.isEmpty() || isValidIpv4Dns(customDnsInput)

    val initialAttemptIdx = remember(settings.maxReconnectAttempts) {
        val idx = ORIG_ATTEMPTS_VALUES.indexOfFirst { it >= settings.maxReconnectAttempts }
        if (idx >= 0) idx.toFloat() else 3f
    }
    var attemptsSlider by remember(initialAttemptIdx) { mutableFloatStateOf(initialAttemptIdx) }
    var delaySlider by remember(settings.reconnectDelaySec) {
        mutableFloatStateOf((settings.reconnectDelaySec.coerceIn(1, 5) - 1).toFloat())
    }
    var tileButtonEnabled by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr("Экспериментальные настройки", "Experimental settings"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onBack()
                        },
                        modifier = Modifier.testTag("orig_exp_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = tr("Назад", "Back"),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .testTag("orig_exp_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isVpnActive) {
                item(key = "orig_exp_locked_banner") {
                    Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                        OrigVpnLockedBanner()
                    }
                }
            }
            // 1. Orientation
            item(key = "orig_exp_orientation") {
                OrigExpCard(title = tr("Ориентация экрана", "Screen orientation")) {
                    OrigExpSwitchRow(
                        label = tr("Разрешить горизонтальную ориентацию", "Allow landscape orientation"),
                        checked = allowLandscape,
                        testTag = "orig_exp_landscape_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            allowLandscape = enabled
                            activity?.requestedOrientation = if (enabled) {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            }
                        },
                    )
                }
            }

            // 2. Ad blocking
            item(key = "orig_exp_adblock") {
                OrigExpCard(
                    title = tr("Блокировка рекламы", "Ad blocking"),
                    description = tr(
                        "Блокировать рекламные домены на уровне DNS-запросов.",
                        "Block advertising domains at the DNS level.",
                    ),
                ) {
                    OrigExpSwitchRow(
                        label = tr("Включить блокировку рекламы", "Enable ad blocking"),
                        checked = settings.blockAdsDns,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_adblock_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetBlockAdsDns(enabled)
                        },
                    )
                }
            }

            // 3. Forced-VPN domain list (distinct from Per-App direct exclusions)
            item(key = "orig_exp_blacklist") {
                OrigExpCard(
                    title = tr("Чёрный список доменов (через VPN)", "Domain list (via VPN)"),
                    description = tr(
                        "Домены из этого списка принудительно направляются через VPN-туннель.",
                        "Domains in this list are always routed through the VPN tunnel.",
                    ),
                ) {
                    OrigExpSwitchRow(
                        label = tr("Умная маршрутизация доменов", "Enable smart domain routing"),
                        checked = settings.smartRfRouting,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_blacklist_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetDomainBlacklistEnabled(enabled)
                        },
                    )
                    UnifiedActionButton(
                        label = tr(
                            "Редактировать домены (${settings.customVpnDomains.size})",
                            "Edit domains (${settings.customVpnDomains.size})",
                        ),
                        style = UnifiedButtonStyle.TONAL,
                        enabled = !isVpnActive,
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            showBlacklistDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 4. Custom IPv4 DNS
            item(key = "orig_exp_dns") {
                OrigExpCard(
                    title = tr("Свой DNS-сервер", "Custom DNS"),
                    description = tr(
                        "Укажите собственный IPv4 DNS-сервер вместо DNS сервера FPTN.",
                        "Use a custom IPv4 DNS server instead of the FPTN server DNS.",
                    ),
                ) {
                    OrigExpSwitchRow(
                        label = tr("Использовать свой DNS (IPv4)", "Use custom DNS (IPv4)"),
                        checked = customDnsEnabled,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_custom_dns_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetCustomDnsEnabled(enabled)
                        },
                    )
                    if (customDnsEnabled) {
                        OutlinedTextField(
                            value = customDnsInput,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() || it == '.' }
                                customDnsInput = filtered
                                if (isValidIpv4Dns(filtered)) {
                                    onUpdateCustomDnsIpv4(filtered)
                                }
                            },
                            enabled = !isVpnActive,
                            singleLine = true,
                            placeholder = { Text("1.1.1.1") },
                            isError = customDnsInput.isNotEmpty() && !customDnsValid,
                            supportingText = {
                                if (customDnsInput.isNotEmpty() && !customDnsValid) {
                                    Text(tr("Некорректный IPv4-адрес", "Invalid IPv4 address"))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("orig_exp_custom_dns_input"),
                        )
                    }
                }
            }

            // 5. Speed & traffic in notification
            item(key = "orig_exp_notification") {
                OrigExpCard(title = tr("Уведомление о скорости и трафике", "Speed & traffic notification")) {
                    OrigExpSwitchRow(
                        label = tr("Показывать скорость и трафик в уведомлении", "Show speed & traffic in notification"),
                        checked = settings.showTrafficInNotification,
                        testTag = "orig_exp_notif_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetShowTrafficInNotification(enabled)
                        },
                    )
                }
            }

            // 6. Home screen traffic chart
            item(key = "orig_exp_chart") {
                OrigExpCard(title = tr("Настройки главного экрана", "Home screen settings")) {
                    OrigExpSwitchRow(
                        label = tr("Показывать график трафика", "Show traffic chart"),
                        checked = settings.showSpeedGraph,
                        testTag = "orig_exp_chart_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetShowSpeedGraph(enabled)
                        },
                    )
                }
            }

            // 7. Auto-fallback to another server
            item(key = "orig_exp_fallback") {
                OrigExpCard(title = tr("Автопереключение сервера", "Auto-fallback")) {
                    OrigExpSwitchRow(
                        label = tr("Автоматически переходить на резервный сервер", "Auto-fallback to another server"),
                        checked = settings.autoFailoverServer,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_fallback_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetAutoFailoverServer(enabled)
                        },
                    )
                }
            }

            // 8. Reconnection attempts & delay
            item(key = "orig_exp_reconnect_attempts") {
                OrigExpCard(title = tr("Попытки переподключения при сбое", "Reconnection attempts on failure")) {
                    val idx = attemptsSlider.roundToInt().coerceIn(0, ORIG_ATTEMPTS_VALUES.lastIndex)
                    val attemptsVal = ORIG_ATTEMPTS_VALUES[idx]
                    val attemptsText = if (attemptsVal >= 999) "∞" else "$attemptsVal"
                    Text(
                        text = tr("Количество попыток: $attemptsText", "Attempts count: $attemptsText"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = attemptsSlider,
                        enabled = !isVpnActive,
                        onValueChange = {
                            attemptsSlider = it
                            val chosen = ORIG_ATTEMPTS_VALUES[it.roundToInt().coerceIn(0, ORIG_ATTEMPTS_VALUES.lastIndex)]
                            onUpdateMaxReconnectAttempts(chosen)
                        },
                        valueRange = 0f..3f,
                        steps = 2,
                    )
                    val delaySec = delaySlider.roundToInt().coerceIn(0, 4) + 1
                    Text(
                        text = tr("Задержка между попытками: ${delaySec}с", "Delay between attempts: ${delaySec}s"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = delaySlider,
                        enabled = !isVpnActive,
                        onValueChange = {
                            delaySlider = it
                            onUpdateReconnectDelaySec(it.roundToInt().coerceIn(0, 4) + 1)
                        },
                        valueRange = 0f..4f,
                        steps = 3,
                    )
                }
            }

            // 9. Reconnect on network / IP change
            item(key = "orig_exp_reconnect_net") {
                OrigExpCard(title = tr("Переподключение при смене сети", "Reconnect on network change")) {
                    OrigExpSwitchRow(
                        label = tr("Переподключаться при смене сети или IP", "Reconnect on network type or IP change"),
                        checked = settings.reconnectOnNetworkChange,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_reconnect_net_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetReconnectOnNetworkChange(enabled)
                        },
                    )
                }
            }

            // 10. Kill Switch
            item(key = "orig_exp_killswitch") {
                OrigExpCard(
                    title = "Kill Switch",
                    description = tr(
                        "Блокирует незашифрованный трафик при обрыве VPN-соединения.",
                        "Blocks unencrypted traffic if the VPN tunnel drops.",
                    ),
                ) {
                    OrigExpSwitchRow(
                        label = tr("Включить Kill Switch", "Enable Kill Switch"),
                        checked = settings.enableKillSwitch,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_killswitch_switch",
                        onCheckedChange = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onSetEnableKillSwitch(enabled)
                        },
                    )
                    Text(
                        text = tr(
                            "Для системной блокировки без VPN включите «Постоянный VPN» в настройках Android.",
                            "For system-level blocking, enable Always-on VPN in Android VPN settings.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    UnifiedActionButton(
                        label = tr("Открыть системные настройки VPN", "Open system VPN settings"),
                        style = UnifiedButtonStyle.OUTLINED,
                        testTag = "orig_exp_system_vpn_button",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 11. Quick Settings Tile (Android 13+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "orig_exp_tile") {
                    OrigExpCard(
                        title = tr("Плитка быстрых настроек", "Quick Settings tile"),
                        description = tr(
                            "Добавьте плитку FPTN в шторку для быстрого включения и выключения VPN.",
                            "Add an FPTN tile to the Quick Settings shade for one-tap toggle.",
                        ),
                    ) {
                        UnifiedActionButton(
                            label = tr("Добавить плитку в шторку", "Add Quick Settings tile"),
                            icon = Icons.Rounded.AddBox,
                            style = UnifiedButtonStyle.TONAL,
                            enabled = tileButtonEnabled,
                            testTag = "orig_exp_add_tile_button",
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                tileButtonEnabled = false
                                runCatching {
                                    val sbm = context.getSystemService(StatusBarManager::class.java)
                                    val component = ComponentName(context, FptnTileService::class.java)
                                    val icon = AndroidIcon.createWithResource(context, R.drawable.ic_qs_fptn)
                                    sbm?.requestAddTileService(
                                        component,
                                        context.getString(R.string.app_name),
                                        icon,
                                        context.mainExecutor,
                                    ) { resultCode ->
                                        when (resultCode) {
                                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> {
                                                Toast.makeText(
                                                    context,
                                                    "FPTN tile added",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                                                Toast.makeText(
                                                    context,
                                                    "FPTN tile already added",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            else -> {
                                                tileButtonEnabled = true
                                            }
                                        }
                                    }
                                }.onFailure {
                                    tileButtonEnabled = true
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 12. Reset to default
            item(key = "orig_exp_reset") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    UnifiedActionButton(
                        label = tr("Сбросить настройки по умолчанию", "Reset to default"),
                        icon = Icons.Rounded.RestartAlt,
                        style = UnifiedButtonStyle.OUTLINED,
                        enabled = !isVpnActive,
                        testTag = "orig_exp_reset_defaults_button",
                        onClick = {
                            hapticEngine.performDestructiveAction(view)
                            onResetExperimentalDefaults()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showBlacklistDialog) {
        var text by remember(settings.customVpnDomains) {
            mutableStateOf(settings.customVpnDomains.sorted().joinToString("\n"))
        }
        UnifiedPopupDialog(
            title = tr("Чёрный список доменов (через VPN)", "Domain list (via VPN)"),
            confirmLabel = tr("Сохранить", "Save"),
            dismissLabel = tr("Отмена", "Cancel"),
            onDismiss = { showBlacklistDialog = false },
            onConfirm = {
                val parsed = text.lines()
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                onSaveDomainBlacklist(parsed)
                showBlacklistDialog = false
            },
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("example.com") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun OrigRadioOptionRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OrigExpCard(
    title: String,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp),
    ) {
        SettingsCardGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content()
            }
        }
    }
}

@Composable
private fun OrigVpnLockedBanner() {
    UnifiedInfoBanner(
        icon = Icons.Rounded.Sync,
        title = tr("VPN активен — редактирование заблокировано", "VPN active — editing locked"),
        subtitle = tr(
            "Отключите VPN, чтобы безопасно изменить сетевые настройки и параметры обхода.",
            "Disconnect VPN to safely modify transport and bypass settings.",
        ),
        tone = UnifiedBannerTone.WARNING,
    )
}

@Composable
private fun OrigExpSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
