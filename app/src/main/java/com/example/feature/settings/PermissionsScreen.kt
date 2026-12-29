package com.example.feature.settings

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedCard
import com.example.core.ui.localization.tr
import com.example.feature.shared.FptnUiState

/**
 * Jumps directly to the device's per-app Background / Battery control screen without requiring
 * any restricted Manifest permissions (100% Google Play Creator Program compliant):
 * 1. OEM direct per-app battery/background activities (Xiaomi/HyperOS PowerKeeper, ColorOS/OnePlus/Realme).
 * 2. System App Details with Android Settings highlight extras (`:settings:fragment_args_key = "battery"`)
 *    so Pixel, Samsung One UI, Nothing OS, Motorola, and AOSP jump straight to/highlight Battery.
 * 3. Fallback to Android's Battery Optimization list (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`).
 */
fun openAppBatterySettings(context: Context): Boolean {
    val pkg = context.packageName
    val appLabel = runCatching {
        context.applicationInfo.loadLabel(context.packageManager).toString()
    }.getOrDefault("FPTN VPN")
    val pm = context.packageManager

    val oemIntents = listOf(
        // Xiaomi / Redmi / POCO (MIUI & HyperOS): Per-app "Battery saver / Контроль активности"
        Intent().apply {
            component = ComponentName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
            )
            putExtra("package_name", pkg)
            putExtra("package_label", appLabel)
        },
        // OnePlus / OPPO / Realme (ColorOS / OxygenOS 12+): Per-app battery controls
        Intent().apply {
            component = ComponentName(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
            )
            putExtra("package_name", pkg)
        },
        // Huawei / Honor (EMUI / MagicOS): App Launch / Startup manager
        Intent().apply {
            component = ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            )
        },
    )

    for (oemIntent in oemIntents) {
        val resolved = runCatching {
            pm.resolveActivity(oemIntent, PackageManager.MATCH_DEFAULT_ONLY) != null
        }.getOrDefault(false)
        if (resolved) {
            val started = runCatching {
                context.startActivity(oemIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (started) return true
        }
    }

    // Standard Android App Details with Battery row highlight (works on Pixel, Samsung One UI, AOSP)
    val appDetailsOpened = runCatching {
        val highlightArgs = Bundle().apply {
            putString(":settings:fragment_args_key", "battery")
        }
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", pkg, null),
        ).apply {
            putExtra(":settings:fragment_args_key", "battery")
            putExtra(":settings:show_fragment_args", highlightArgs)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (appDetailsOpened) return true

    return runCatching {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

/**
 * Opens Android's built-in VPN Settings screen where the user can toggle OS-level
 * "Always-on VPN" and "Block connections without VPN" (hardware Kill Switch).
 */
fun openSystemVpnSettings(context: Context): Boolean {
    return runCatching {
        context.startActivity(
            Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
}

/**
 * Displays runtime status and request triggers for VPN profile, notifications, battery exemption, and Root.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    onRequestRootAccess: () -> Unit,
    onVerifyRootLive: () -> Unit,
    onShowMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkVpn(): Boolean = VpnService.prepare(context) == null
    fun checkNotif(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    fun checkBattery(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    var vpnGranted by remember { mutableStateOf(checkVpn()) }
    var notifGranted by remember { mutableStateOf(checkNotif()) }
    var hasRequestedNotif by rememberSaveable { mutableStateOf(false) }
    var batteryUnrestricted by remember { mutableStateOf(checkBattery()) }
    var showBatteryGuide by remember { mutableStateOf(!batteryUnrestricted) }

    fun findHostActivity(): android.app.Activity? {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun openNotificationSettings() {
        val opened = runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vpnGranted = checkVpn()
                notifGranted = checkNotif()
                batteryUnrestricted = checkBattery()
                if (batteryUnrestricted) showBatteryGuide = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        vpnGranted = checkVpn()
        onShowMessage(
            context.getString(
                if (vpnGranted) R.string.perm_vpn_granted_msg else R.string.perm_vpn_denied_msg,
            ),
        )
    }

    val notifDisabledInSettingsMsg = tr(
        "Уведомления запрещены в системе. Открываем настройки приложения…",
        "Notifications are disabled in Android settings. Opening app settings…",
    )

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifGranted = granted
        hasRequestedNotif = true
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = findHostActivity()
            val canAskAgain = activity?.let {
                androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                    it,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            } ?: false
            if (!canAskAgain) {
                onShowMessage(notifDisabledInSettingsMsg)
                openNotificationSettings()
                return@rememberLauncherForActivityResult
            }
        }
        onShowMessage(
            context.getString(
                if (granted) R.string.perm_notif_granted_msg else R.string.perm_notif_denied_msg,
            ),
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_permissions_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("permissions_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PermissionStatusCard(
                    title = stringResource(R.string.perm_vpn_title),
                    status = stringResource(
                        if (vpnGranted) R.string.perm_status_granted else R.string.perm_vpn_needed,
                    ),
                    actionLabel = stringResource(
                        if (vpnGranted) R.string.perm_status_granted else R.string.perm_action_request,
                    ),
                    actionEnabled = !vpnGranted,
                    testTag = "perm_vpn_button",
                    onAction = {
                        hapticEngine.performNavigationClick(view)
                        val intent = VpnService.prepare(context)
                        if (intent != null) vpnLauncher.launch(intent) else vpnGranted = true
                    },
                )

                PermissionStatusCard(
                    title = stringResource(R.string.perm_notif_title),
                    status = stringResource(
                        if (notifGranted) R.string.perm_status_granted else R.string.perm_notif_needed,
                    ),
                    actionLabel = stringResource(
                        if (notifGranted) R.string.perm_status_granted else R.string.perm_action_allow,
                    ),
                    actionEnabled = !notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    testTag = "perm_notif_button",
                    onAction = {
                        hapticEngine.performNavigationClick(view)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val activity = findHostActivity()
                            val showRationale = activity?.let {
                                androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                                    it,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                )
                            } ?: false
                            if (hasRequestedNotif && !showRationale) {
                                openNotificationSettings()
                            } else {
                                hasRequestedNotif = true
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                )

                // Battery Optimization card with direct App Info launcher + concise OEM guide
                UnifiedCard(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.perm_battery_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(
                                        if (batteryUnrestricted) {
                                            R.string.perm_battery_unrestricted
                                        } else {
                                            R.string.perm_battery_needed
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            val openFailedMsg = tr(
                                "Откройте Настройки -> Приложения -> FPTN VPN -> Батарея -> Без ограничений",
                                "Open Settings -> Apps -> FPTN VPN -> Battery -> Unrestricted",
                            )
                            UnifiedActionButton(
                                label = stringResource(
                                    if (batteryUnrestricted) R.string.perm_action_configured else R.string.perm_action_open,
                                ),
                                style = UnifiedButtonStyle.TONAL,
                                testTag = "perm_battery_button",
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    val opened = openAppBatterySettings(context)
                                    if (!opened) {
                                        showBatteryGuide = true
                                        onShowMessage(openFailedMsg)
                                    }
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val allBatteryFailedMsg = tr(
                                "Список батареи недоступен на этой прошивке - следуйте инструкции ниже",
                                "Battery list is unavailable on this ROM - follow the guide below",
                            )
                            UnifiedActionButton(
                                label = tr("Общий список батареи", "All battery apps"),
                                style = UnifiedButtonStyle.OUTLINED,
                                testTag = "perm_battery_all_list_button",
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    val opened = runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                        true
                                    }.getOrDefault(false)
                                    if (!opened) {
                                        showBatteryGuide = true
                                        onShowMessage(allBatteryFailedMsg)
                                    }
                                },
                            )
                            TextButton(
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    showBatteryGuide = !showBatteryGuide
                                },
                            ) {
                                Text(
                                    if (showBatteryGuide) tr("Скрыть подсказку", "Hide guide") else tr("Как настроить?", "How to set?"),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }

                        AnimatedVisibility(visible = showBatteryGuide) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                HorizontalDivider()
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tr(
                                        "Кнопка «Открыть» сразу переносит в карточку FPTN VPN. Дальше выберите:",
                                        "Tap Open to jump straight to FPTN VPN App Info, then select:",
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = tr(
                                        "- Xiaomi / HyperOS / MIUI: Контроль активности -> Нет ограничений (+ Автозапуск)",
                                        "- Xiaomi / HyperOS / MIUI: Battery saver -> No restrictions (+ Autostart)",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = tr(
                                        "- Samsung (One UI): Батарея -> Не ограничено",
                                        "- Samsung (One UI): Battery -> Unrestricted",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = tr(
                                        "- Pixel / AOSP / OnePlus: Использование батареи -> Без ограничений",
                                        "- Pixel / AOSP / OnePlus: App battery usage -> Unrestricted",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                val vpnSettingsFallbackMsg = tr(
                    "Откройте Настройки -> Сеть и интернет -> VPN -> FPTN VPN",
                    "Open Settings -> Network & internet -> VPN -> FPTN VPN",
                )
                PermissionStatusCard(
                    title = tr("Системный Kill Switch (Android VPN)", "System Kill Switch (Android VPN)"),
                    status = tr(
                        "Включите «Постоянный VPN» и «Блокировать подключения без VPN» для защиты на уровне ОС",
                        "Enable Always-on VPN and Block connections without VPN for OS-level leak protection",
                    ),
                    actionLabel = stringResource(R.string.perm_action_open),
                    actionEnabled = true,
                    testTag = "perm_system_vpn_button",
                    onAction = {
                        hapticEngine.performNavigationClick(view)
                        if (!openSystemVpnSettings(context)) {
                            onShowMessage(vpnSettingsFallbackMsg)
                        }
                    },
                )

                PermissionStatusCard(
                    title = stringResource(R.string.perm_root_title),
                    status = if (uiState.isRootAvailable) {
                        stringResource(R.string.perm_root_active)
                    } else if (uiState.isRootActionBusy) {
                        tr(
                            "Ожидание подтверждения su в Magisk / KernelSU...",
                            "Waiting for su grant in Magisk / KernelSU...",
                        )
                    } else {
                        uiState.rootProbeDetail.ifBlank {
                            stringResource(R.string.perm_root_default_hint)
                        }
                    },
                    actionLabel = if (uiState.isRootActionBusy) {
                        tr("Запрос...", "Requesting...")
                    } else {
                        stringResource(
                            if (uiState.isRootAvailable) R.string.perm_action_verify else R.string.perm_action_request,
                        )
                    },
                    actionEnabled = !uiState.isRootActionBusy,
                    testTag = "perm_root_probe_button",
                    onAction = {
                        hapticEngine.performSuccess(view)
                        if (uiState.isRootAvailable) {
                            onVerifyRootLive()
                            onShowMessage(context.getString(R.string.perm_root_verified_msg))
                        } else {
                            onRequestRootAccess()
                        }
                    },
                )
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun PermissionStatusCard(
    title: String,
    status: String,
    actionLabel: String,
    actionEnabled: Boolean,
    testTag: String,
    onAction: () -> Unit,
) {
    UnifiedCard(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            UnifiedActionButton(
                label = actionLabel,
                style = UnifiedButtonStyle.TONAL,
                enabled = actionEnabled,
                testTag = testTag,
                onClick = onAction,
            )
        }
    }
}
