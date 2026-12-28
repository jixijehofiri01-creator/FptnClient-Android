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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.core.config.FptnConstants
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSectionHeader
import com.example.core.ui.localization.tr
import com.example.data.repository.FptnProjectMeta

/**
 * Exact original FPTN client settings block (matching `FptnClient-Android` `SettingsScreen.kt`
 * structure, labels, descriptions, and ordering), wired to this client's real screens and actions.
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
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    ) {
                        Text(
                            text = tr("Версия ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    text = tr(
                        "FPTN — это полностью разработанная с нуля технология VPN, не использующая сторонние решения. Это некоммерческий open-source проект, в основе которого лежат передовые криптографические протоколы.",
                        "FPTN is a VPN technology developed entirely from scratch without third-party solutions. It is a non-commercial open-source project built on modern cryptographic protocols.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OriginalFptnLinkButton(
                        icon = Icons.Rounded.Language,
                        label = tr("Сайт", "Website"),
                        testTag = "orig_fptn_site_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.OFFICIAL_SITE_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OriginalFptnLinkButton(
                        icon = Icons.Rounded.SmartToy,
                        label = tr("Бот", "Bot"),
                        testTag = "orig_fptn_bot_link",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openUrl(FptnConstants.OFFICIAL_TELEGRAM_BOT_URL)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OriginalFptnLinkButton(
                        icon = Icons.Rounded.Code,
                        label = "GitHub",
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

        // 2. Core Original FPTN Settings Items (exact order & official RU/EN copy)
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
                    "Настройка методов обхода блокировок",
                    "Configure blocking bypass methods",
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
                    "Здесь вы можете настроить выборочный VPN: использовать VPN для всех приложений (по умолчанию) или разрешить/запретить доступ для конкретных программ.",
                    "Configure split tunneling: use VPN for all apps (default) or allow/exclude specific apps.",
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
                    "Дополнительные функции и параметры подключения FPTN",
                    "Additional features and connection options of FPTN",
                ),
                testTag = "orig_fptn_additional_row",
                onClick = { openAction(false, onOpenAdditional) },
            )
        }

        // 3. Required Permissions (exact original FPTN section with live switches)
        SettingsSectionHeader(tr("Необходимые разрешения:", "Required permissions:"))
        SettingsCardGroup {
            OriginalFptnPermissionRow(
                icon = Icons.Rounded.BatteryChargingFull,
                title = tr("Откл оптимизацию батареи", "Disable battery optimization"),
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

        // 4. Logs, Backups, Sponsors & Logout (exact original FPTN order)
        SettingsSectionHeader(tr("Система и данные", "System & data"))
        SettingsCardGroup {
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
                    .padding(start = 68.dp, end = 16.dp, bottom = 10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        hapticEngine.performDestructiveAction(view)
                        showClearLogsDialog = true
                    },
                    modifier = Modifier.testTag("orig_fptn_clear_logs_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Очистить логи", "Clear logs"))
                }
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

            // Expandable "Thanks to our sponsors ❤️"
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
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .testTag("orig_fptn_sponsors_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = tr("Спасибо нашим спонсорам ❤️", "Thanks to our sponsors ❤️"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
        AlertDialog(
            onDismissRequest = { showClearLogsDialog = false },
            title = { Text(tr("Очистить логи?", "Clear logs?")) },
            text = {
                Text(
                    tr(
                        "Все сохранённые диагностические записи журнала будут удалены.",
                        "All saved diagnostic log entries will be deleted.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearLogsDialog = false
                        onClearLogs()
                    },
                ) {
                    Text(
                        text = tr("Очистить", "Clear"),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsDialog = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }

    if (showBatteryDialog) {
        AlertDialog(
            onDismissRequest = { showBatteryDialog = false },
            title = { Text(tr("Откл оптимизацию батареи", "Disable battery optimization")) },
            text = {
                Text(
                    tr(
                        "Отключите оптимизацию батареи для FPTN, чтобы система не останавливала VPN в фоне.",
                        "Disable battery optimization for FPTN so Android does not stop the VPN in the background.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryDialog = false
                        requestOriginalBatteryExemption(context, fallback = onOpenPermissions)
                    },
                ) {
                    Text(tr("Разрешить", "Grant"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatteryDialog = false }) {
                    Text(tr("Отмена", "Deny"))
                }
            },
        )
    }

    if (showBgDataDialog) {
        AlertDialog(
            onDismissRequest = { showBgDataDialog = false },
            title = { Text(tr("Передача данных в фоне", "Background data transfer")) },
            text = {
                Text(
                    tr(
                        "Разрешите неограниченную передачу данных в фоне для стабильной работы VPN при экономии трафика.",
                        "Allow unrestricted background data for stable VPN operation when Data Saver is enabled.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBgDataDialog = false
                        requestOriginalBackgroundData(context, fallback = onOpenPermissions)
                    },
                ) {
                    Text(tr("Разрешить", "Grant"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBgDataDialog = false }) {
                    Text(tr("Отмена", "Deny"))
                }
            },
        )
    }
}

@SuppressLint("BatteryLife")
private fun requestOriginalBatteryExemption(context: Context, fallback: () -> Unit) {
    val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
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
private fun OriginalFptnLinkButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OriginalFptnRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    badgeText: String? = null,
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
        isDestructive && isDark -> cs.errorContainer.copy(alpha = 0.26f)
        isDestructive -> cs.errorContainer.copy(alpha = 0.55f)
        isDark -> cs.surfaceContainerLowest
        else -> cs.primaryContainer.copy(alpha = 0.42f)
    }
    val iconPlateBorder = when {
        isDestructive -> cs.error.copy(alpha = if (isDark) 0.34f else 0.22f)
        isDark -> cs.outlineVariant.copy(alpha = 0.36f)
        else -> cs.primary.copy(alpha = 0.14f)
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
            shape = RoundedCornerShape(12.dp),
            color = iconPlateBg,
            border = BorderStroke(1.dp, iconPlateBorder),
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
                color = if (isDestructive) cs.error else cs.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        if (badgeText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = cs.primaryContainer.copy(alpha = 0.72f),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(testTag)
            .clickable(enabled = !granted) { onRequest() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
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
