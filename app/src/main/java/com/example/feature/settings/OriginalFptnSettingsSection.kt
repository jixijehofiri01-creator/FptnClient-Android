package com.example.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.ForkRight
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.core.config.FptnConstants
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSectionHeader
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedBannerTone
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedInfoBanner
import com.example.core.ui.components.UnifiedPopupDialog
import com.example.core.ui.components.UnifiedStatusPill
import com.example.core.ui.localization.tr
import com.example.data.remote.AppUpdateStatus
import com.example.data.repository.FptnProjectMeta

/**
 * Classic original FPTN client settings block (matching `FptnClient-Android` structure and
 * ordering) with unified Material 3 primitives, active-VPN locking, and GitHub release updates.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OriginalFptnSettingsSection(
    isVpnActive: Boolean,
    profilesCount: Int,
    projectMeta: FptnProjectMeta,
    isLoadingProjectMeta: Boolean,
    hapticEngine: HapticEngine,
    openAction: (locked: Boolean, action: () -> Unit) -> Unit,
    onOpenTokens: () -> Unit,
    onOpenBypass: () -> Unit,
    onOpenTunneling: () -> Unit,
    onOpenAdditional: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenFptnTribute: () -> Unit,
    onRefreshProjectMeta: () -> Unit,
    onRequestExitDialog: () -> Unit,
    appUpdateStatus: AppUpdateStatus = AppUpdateStatus.Idle,
    onCheckForUpdates: () -> Unit = {},
    onShowUpdateDialog: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var sponsorsExpanded by remember { mutableStateOf(false) }
    var showClearLogsDialog by remember { mutableStateOf(false) }
    var showBatteryDialog by remember { mutableStateOf(false) }
    var showBgDataDialog by remember { mutableStateOf(false) }

    fun checkBatteryIgnored(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
    } else {
        true
    }

    fun checkBgDataAllowed(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        }.getOrDefault(true)
    } else {
        true
    }

    var batteryIgnored by remember(context) { mutableStateOf(checkBatteryIgnored()) }
    var bgDataAllowed by remember(context) { mutableStateOf(checkBgDataAllowed()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryIgnored = checkBatteryIgnored()
                bgDataAllowed = checkBgDataAllowed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openUrl = remember(context) {
        { url: String ->
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("original_fptn_settings_block"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isVpnActive) {
            UnifiedInfoBanner(
                icon = Icons.Rounded.Sync,
                title = tr("VPN сейчас подключён", "VPN is currently active"),
                subtitle = tr(
                    "Отключите VPN на главном экране, чтобы изменить методы обхода, туннелирование и сетевые параметры.",
                    "Disconnect VPN on the Home screen to change bypass, split-tunneling, and transport settings.",
                ),
                tone = UnifiedBannerTone.WARNING,
                modifier = Modifier.testTag("orig_fptn_vpn_locked_banner"),
            )
        }

        // 1. Original FPTN About & Version header card
        SettingsCardGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "FPTN VPN",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    UnifiedStatusPill(
                        label = tr("Версия ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"),
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    text = tr(
                        "FPTN — некоммерческий open-source VPN-проект. Это фанатский форк Android-клиента с полной совместимостью с серверами и токенами FPTN.",
                        "FPTN is a non-commercial open-source VPN project. This is a community fork of the Android client fully compatible with official FPTN servers and tokens.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UnifiedActionButton(
                        icon = Icons.Rounded.ForkRight,
                        label = tr("Форк GitHub", "Fork GitHub"),
                        style = UnifiedButtonStyle.TONAL,
                        testTag = "orig_fptn_fork_github_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.FORK_GITHUB_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    UnifiedActionButton(
                        icon = Icons.Rounded.SmartToy,
                        label = tr("Бот @fptn_bot", "Bot @fptn_bot"),
                        style = UnifiedButtonStyle.TONAL,
                        testTag = "orig_fptn_bot_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.OFFICIAL_TELEGRAM_BOT_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UnifiedActionButton(
                        icon = Icons.Rounded.Language,
                        label = tr("Сайт fptn.org", "fptn.org"),
                        style = UnifiedButtonStyle.OUTLINED,
                        testTag = "orig_fptn_site_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.OFFICIAL_SITE_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    UnifiedActionButton(
                        icon = Icons.Rounded.Code,
                        label = tr("Оригинал", "Upstream"),
                        style = UnifiedButtonStyle.OUTLINED,
                        testTag = "orig_fptn_github_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.OFFICIAL_ANDROID_GITHUB_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 2. Core Original FPTN Settings Items
        SettingsSectionHeader(tr("Основные настройки FPTN", "Core FPTN settings"))
        SettingsCardGroup {
            OriginalFptnRow(
                icon = Icons.Rounded.VpnKey,
                title = tr("Обновление токена", "Update token"),
                subtitle = tr(
                    "Список доступных серверов зашифрован в токене. Его можно получить в боте @fptn_bot",
                    "The list of available servers is encrypted in the token. You can get it from @fptn_bot",
                ),
                badgeText = if (profilesCount > 0) "$profilesCount" else null,
                testTag = "orig_fptn_update_token_row",
                onClick = { openAction(false, onOpenTokens) },
            )
            SettingsDivider()
            OriginalFptnRow(
                icon = Icons.Rounded.Security,
                title = tr("Методы обхода блокировок", "Bypass blocking methods"),
                subtitle = tr(
                    "Настройка методов обхода блокировок и SNI",
                    "Configure blocking bypass methods and SNI",
                ),
                isLocked = isVpnActive,
                testTag = "orig_fptn_bypass_row",
                onClick = { openAction(isVpnActive, onOpenBypass) },
            )
            SettingsDivider()
            OriginalFptnRow(
                icon = Icons.AutoMirrored.Rounded.AltRoute,
                title = tr("Настройки туннелирования", "Tunneling settings"),
                subtitle = tr(
                    "Выборочный VPN для приложений и доменов",
                    "Configure split tunneling for apps and domains",
                ),
                isLocked = isVpnActive,
                testTag = "orig_fptn_tunneling_row",
                onClick = { openAction(isVpnActive, onOpenTunneling) },
            )
            SettingsDivider()
            OriginalFptnRow(
                icon = Icons.Rounded.Tune,
                title = tr("Экспериментальные настройки", "Experimental settings"),
                subtitle = tr(
                    "DNS, блокировка рекламы, переподключение и Kill Switch",
                    "DNS, ad blocking, reconnect policy, and Kill Switch",
                ),
                isLocked = isVpnActive,
                testTag = "orig_fptn_additional_row",
                onClick = { openAction(isVpnActive, onOpenAdditional) },
            )
        }

        // 3. Required Permissions
        SettingsSectionHeader(tr("Необходимые разрешения", "Required permissions"))
        SettingsCardGroup {
            OriginalFptnPermissionRow(
                icon = Icons.Rounded.BatteryChargingFull,
                title = tr("Отключить оптимизацию батареи", "Disable battery optimization"),
                granted = batteryIgnored,
                testTag = "orig_fptn_battery_perm_row",
                onRequest = {
                    hapticEngine.performToggle(view, true)
                    showBatteryDialog = true
                },
            )
            SettingsDivider()
            OriginalFptnPermissionRow(
                icon = Icons.Rounded.CloudSync,
                title = tr("Передача данных в фоне", "Background data transfer"),
                granted = bgDataAllowed,
                testTag = "orig_fptn_bg_data_perm_row",
                onRequest = {
                    hapticEngine.performToggle(view, true)
                    showBgDataDialog = true
                },
            )
        }

        // 4. Updates, Logs, Backups, Sponsors & Logout
        SettingsSectionHeader(tr("Система и данные", "System & data"))
        SettingsCardGroup {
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
            val updateBadge = when (appUpdateStatus) {
                is AppUpdateStatus.Checking -> tr("Проверка…", "Checking…")
                is AppUpdateStatus.UpdateAvailable -> "v${appUpdateStatus.info.latestVersion}"
                is AppUpdateStatus.UpToDate -> tr("Актуальна", "Latest")
                else -> tr("Проверить", "Check")
            }
            OriginalFptnRow(
                icon = Icons.Rounded.SystemUpdate,
                title = stringResource(R.string.settings_updates_title, BuildConfig.VERSION_NAME),
                subtitle = updateSubtitle,
                badgeText = updateBadge,
                badgeHighlighted = appUpdateStatus is AppUpdateStatus.UpdateAvailable,
                testTag = "orig_fptn_updates_row",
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
            OriginalFptnRow(
                icon = Icons.Rounded.BugReport,
                title = tr("Логи", "Logs"),
                subtitle = tr(
                    "Просмотр логов работы приложения",
                    "View application logs",
                ),
                testTag = "orig_fptn_logs_row",
                onClick = { openAction(false, onOpenLogs) },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 68.dp, end = 16.dp, bottom = 12.dp),
            ) {
                UnifiedActionButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = tr("Очистить логи", "Clear logs"),
                    style = UnifiedButtonStyle.OUTLINED,
                    testTag = "orig_fptn_clear_logs_button",
                    onClick = {
                        hapticEngine.performDestructiveAction(view)
                        showClearLogsDialog = true
                    },
                )
            }
            SettingsDivider()
            OriginalFptnRow(
                icon = Icons.Rounded.Backup,
                title = tr("Бэкапы настроек", "Settings backups"),
                subtitle = tr(
                    "Сохранение всех настроек FPTN в файл и восстановление из файла",
                    "Save all FPTN settings to a file and restore from a file",
                ),
                testTag = "orig_fptn_backup_row",
                onClick = { openAction(false, onOpenBackup) },
            )
            SettingsDivider()

            val cs = MaterialTheme.colorScheme
            val isDark = cs.surface.luminance() < 0.45f
            val expandArrowRotation by animateFloatAsState(
                targetValue = if (sponsorsExpanded) 180f else 0f,
                label = "orig_sponsors_expand",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable {
                        hapticEngine.performSegmentTick(view)
                        sponsorsExpanded = !sponsorsExpanded
                        if (sponsorsExpanded && !projectMeta.isLiveLoaded) {
                            onRefreshProjectMeta()
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .testTag("orig_fptn_sponsors_row"),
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
                Text(
                    text = tr("Спасибо нашим спонсорам ❤️", "Thanks to our sponsors ❤️"),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = expandArrowRotation },
                )
            }
            AnimatedVisibility(visible = sponsorsExpanded) {
                SettingsSponsorsAndAboutContent(
                    expanded = true,
                    projectMeta = projectMeta,
                    isLoadingProjectMeta = isLoadingProjectMeta,
                    hapticEngine = hapticEngine,
                    onRefreshProjectMeta = onRefreshProjectMeta,
                )
            }
            SettingsDivider()
            OriginalFptnRow(
                icon = Icons.AutoMirrored.Rounded.ExitToApp,
                title = tr("Выйти", "Logout"),
                subtitle = tr(
                    "Остановить VPN и выйти из приложения",
                    "Stop VPN and exit the app",
                ),
                isDestructive = true,
                testTag = "orig_fptn_logout_row",
                onClick = {
                    hapticEngine.performDestructiveAction(view)
                    onRequestExitDialog()
                },
            )
        }
    }

    if (showClearLogsDialog) {
        UnifiedPopupDialog(
            title = tr("Очистить логи?", "Clear logs?"),
            icon = Icons.Rounded.DeleteOutline,
            destructive = true,
            confirmLabel = tr("Очистить", "Clear"),
            dismissLabel = tr("Отмена", "Cancel"),
            onDismiss = { showClearLogsDialog = false },
            onConfirm = {
                showClearLogsDialog = false
                onClearLogs()
            },
        ) {
            Text(
                tr(
                    "Все сохранённые диагностические записи журнала будут удалены.",
                    "All saved diagnostic log entries will be deleted.",
                ),
            )
        }
    }

    if (showBatteryDialog) {
        UnifiedPopupDialog(
            title = tr("Отключить оптимизацию батареи", "Disable battery optimization"),
            icon = Icons.Rounded.BatteryChargingFull,
            confirmLabel = tr("Разрешить", "Grant"),
            dismissLabel = tr("Отмена", "Deny"),
            onDismiss = { showBatteryDialog = false },
            onConfirm = {
                showBatteryDialog = false
                requestOriginalBatteryExemption(context, fallback = onOpenPermissions)
            },
        ) {
            Text(
                tr(
                    "Отключите оптимизацию батареи для FPTN, чтобы система не останавливала VPN в фоне.",
                    "Disable battery optimization for FPTN so Android does not stop the VPN in the background.",
                ),
            )
        }
    }

    if (showBgDataDialog) {
        UnifiedPopupDialog(
            title = tr("Передача данных в фоне", "Background data transfer"),
            icon = Icons.Rounded.CloudSync,
            confirmLabel = tr("Разрешить", "Grant"),
            dismissLabel = tr("Отмена", "Deny"),
            onDismiss = { showBgDataDialog = false },
            onConfirm = {
                showBgDataDialog = false
                requestOriginalBackgroundData(context, fallback = onOpenPermissions)
            },
        ) {
            Text(
                tr(
                    "Разрешите неограниченную передачу данных в фоне для стабильной работы VPN при экономии трафика.",
                    "Allow unrestricted background data for stable VPN operation when Data Saver is enabled.",
                ),
            )
        }
    }
}

private fun requestOriginalBatteryExemption(context: Context, fallback: () -> Unit) {
    val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        runCatching {
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(appDetails)
            true
        }.recoverCatching {
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(listIntent)
            true
        }.getOrDefault(false)
    } else {
        true
    }
    if (!opened) fallback()
}

private fun requestOriginalBackgroundData(context: Context, fallback: () -> Unit) {
    val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    } else {
        true
    }
    if (!opened) fallback()
}

@Composable
private fun OriginalFptnRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    badgeText: String? = null,
    badgeHighlighted: Boolean = true,
    isLocked: Boolean = false,
    isDestructive: Boolean = false,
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
            .heightIn(min = 58.dp)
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
                color = if (isDestructive && !isLocked) cs.error else cs.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        if (badgeText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            UnifiedStatusPill(
                label = badgeText,
                containerColor = if (badgeHighlighted) {
                    cs.primaryContainer.copy(alpha = 0.78f)
                } else {
                    cs.surfaceContainerHigh
                },
                contentColor = if (badgeHighlighted) cs.onPrimaryContainer else cs.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = if (isLocked) cs.tertiary else cs.onSurfaceVariant,
            modifier = Modifier.size(if (isLocked) 18.dp else 22.dp),
        )
    }
}

@Composable
private fun OriginalFptnPermissionRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    testTag: String,
    onRequest: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val iconPlateBg = if (granted) {
        cs.primaryContainer.copy(alpha = if (isDark) 0.34f else 0.48f)
    } else {
        cs.surfaceContainerHigh.copy(alpha = if (isDark) 0.65f else 0.85f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .testTag(testTag)
            .clickable(enabled = !granted) { onRequest() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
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
                    tint = if (granted) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
            Text(
                text = if (granted) {
                    tr("Разрешено", "Allowed")
                } else {
                    tr("Нажмите, чтобы разрешить", "Tap to grant")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) cs.primary else cs.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = granted,
            onCheckedChange = { if (!granted) onRequest() },
        )
    }
}
