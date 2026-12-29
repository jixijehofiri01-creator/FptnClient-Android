package com.example.feature.settings

import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RestartAlt
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSliderRow
import com.example.core.ui.components.SettingsToggleRow
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedSubtitle
import com.example.core.ui.localization.tr
import com.example.domain.model.NotificationDisplayMode
import com.example.domain.vpn.WatchdogSensitivity
import com.example.feature.onboarding.TutorialTopicPickerSheet
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState
import kotlin.math.roundToInt

/**
 * Configures stall watchdog recovery, reconnect policies, protocol timeouts, and server ping interval.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StabilitySettingsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    onUpdateAutoPingInterval: (Int) -> Unit,
    onToggleReconnectOnFailure: (Boolean) -> Unit,
    onToggleReconnectOnNetworkChange: (Boolean) -> Unit,
    onToggleCaptivePortalBypassPrompt: (Boolean) -> Unit = {},
    onUpdateMaxReconnectAttempts: (Int) -> Unit,
    onUpdateReconnectDelaySec: (Int) -> Unit,
    onUpdateHandshakeTimeoutSec: (Int) -> Unit,
    onUpdateWsOpenTimeoutSec: (Int) -> Unit,
    onToggleStallWatchdog: (Boolean) -> Unit,
    onSelectWatchdogSensitivity: (WatchdogSensitivity) -> Unit = {},
    onUpdateWatchdogProbeSec: (Int) -> Unit,
    onUpdateWatchdogStallSec: (Int) -> Unit,
    onUpdateWatchdogCooldownSec: (Int) -> Unit,
    onUpdateKeepaliveIntervalSec: (Int) -> Unit = {},
    onUpdateNetworkSwitchDebounceSec: (Int) -> Unit = {},
    onToggleAutoRotateSniOnFail: (Boolean) -> Unit = {},
    onToggleAutoFailoverServer: (Boolean) -> Unit = {},
    onToggleKillSwitch: (Boolean) -> Unit = {},
    onToggleKeepAliveOnTaskRemoved: (Boolean) -> Unit = {},
    onSelectNotificationMode: (NotificationDisplayMode) -> Unit = {},
    onToggleTrafficNotification: (Boolean) -> Unit = {},
    onToggleLiveActivityPill: (Boolean) -> Unit = {},
    onToggleShowSpeedInLiveActivityPill: (Boolean) -> Unit = {},
    onToggleShowSpeedGraph: (Boolean) -> Unit = {},
    onToggleAutoStartOnBoot: (Boolean) -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onReplayWelcome: () -> Unit = {},
    onStartTopicTutorial: (List<String>) -> Unit = {},
    onRestoreAllHints: () -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isRu = LocalIsRussian.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings = uiState.settings

    fun isBatteryUnrestrictedNow(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestrictedNow()) }
    var showTutorialTopicPicker by remember { mutableStateOf(false) }
    var showAdvancedTimings by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryUnrestricted = isBatteryUnrestrictedNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showTutorialTopicPicker) {
        TutorialTopicPickerSheet(
            hapticEngine = hapticEngine,
            onDismiss = { showTutorialTopicPicker = false },
            onStartSelected = { ids -> onStartTopicTutorial(ids) },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_additional_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("additional_back_button"),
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
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Intro & Tutorial
                Text(
                    text = tr("Знакомство и обучение", "Intro & Tutorial"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hapticEngine.performConfirm(view)
                                onReplayWelcome()
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("additional_replay_tutorial_row"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Запустить обучение снова", "Replay full tutorial"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = tr(
                                    "Выбор языка, обзор возможностей, благодарность FPTN и выбор разделов",
                                    "Language selection, feature overview, FPTN gratitude, and section picker",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                showTutorialTopicPicker = true
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("additional_pick_tutorial_topics_row"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Обучение по выбранным разделам", "Learn specific sections"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = tr(
                                    "Выберите только нужные темы (Сети, DNS, Root, Маршруты и др.)",
                                    "Pick individual topics (Networks, DNS, Root, Routing, etc.)",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hapticEngine.performSegmentTick(view)
                                onRestoreAllHints()
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("additional_restore_hints_row"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Вернуть скрытые подсказки на экранах", "Restore dismissed screen hints"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = tr(
                                    "Снова показывать обучающие плашки в разделах настроек",
                                    "Show educational hint banners across settings screens again",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Notifications (default FULL_WITH_SPEED until configured)
                Text(
                    text = tr("Уведомления VPN", "VPN notifications"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup(modifier = Modifier.tourAnchor("additional_notifications_card")) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = tr("Режим уведомлений в шторке", "Shade notification mode"),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when (settings.notificationDisplayMode) {
                                NotificationDisplayMode.FULL_WITH_SPEED -> tr(
                                    "Статус подключения, текущая скорость трафика и график",
                                    "Connection status, live speed, and traffic chart",
                                )
                                NotificationDisplayMode.MINIMAL_STEALTH -> tr(
                                    "Только статус подключения, без скорости и лишних обновлений",
                                    "Connection status only, without speed updates or chart",
                                )
                                NotificationDisplayMode.SILENT_ERRORS_ONLY -> tr(
                                    "Только уведомления об ошибках подключения без звука и вибрации",
                                    "Silent connection error alerts only, no sound or vibration",
                                )
                                NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN -> tr(
                                    "Уведомление полностью скрыто в Root-режиме (без Root — минимальное)",
                                    "Notification completely hidden in Root mode (minimal without Root)",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val modeItems = buildList {
                                add(NotificationDisplayMode.FULL_WITH_SPEED to tr("Подробные (скорость и статус)", "Detailed (speed & status)"))
                                add(NotificationDisplayMode.MINIMAL_STEALTH to tr("Минимальные (только статус)", "Minimal (status only)"))
                                add(NotificationDisplayMode.SILENT_ERRORS_ONLY to tr("Только ошибки (без звука)", "Errors only (silent)"))
                                if (uiState.isRootAvailable || settings.notificationDisplayMode == NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN) {
                                    add(NotificationDisplayMode.ROOT_ULTRA_STEALTH_HIDDEN to tr("Без уведомлений (Root)", "No notifications (Root)"))
                                }
                            }
                            modeItems.forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.notificationDisplayMode == mode,
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        onSelectNotificationMode(mode)
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("additional_notif_mode_${mode.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    if (settings.notificationDisplayMode == NotificationDisplayMode.FULL_WITH_SPEED) {
                        SettingsDivider()
                        SettingsToggleRow(
                            title = tr("Скорость трафика в уведомлении", "Live speed in notification"),
                            subtitle = tr(
                                "Отображать текущую скорость загрузки и отдачи в шторке",
                                "Display live download and upload speeds in the shade",
                            ),
                            checked = settings.showTrafficInNotification,
                            testTag = "additional_traffic_notif_toggle",
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleTrafficNotification(it)
                            },
                        )
                        SettingsDivider()
                        SettingsToggleRow(
                            title = tr("Живая плашка в строке состояния (Live Activity)", "Status-bar Live Activity pill"),
                            subtitle = tr(
                                "Показывает краткое название сервера в строке состояния (автоматически скрывается во время звонков)",
                                "Shows compact server name in the status bar (automatically hides during calls)",
                            ),
                            checked = settings.showLiveActivityPill,
                            testTag = "additional_live_activity_toggle",
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleLiveActivityPill(it)
                            },
                        )
                        if (settings.showLiveActivityPill) {
                            SettingsDivider()
                            SettingsToggleRow(
                                title = tr("Скорость в плашке Live Activity", "Speed in Live Activity pill"),
                                subtitle = tr(
                                    "При активной передаче показывает скорость вместо краткого названия сервера (выключено по умолчанию)",
                                    "Shows live transfer speed instead of the short server name during active traffic (off by default)",
                                ),
                                checked = settings.showSpeedInLiveActivityPill,
                                testTag = "additional_live_activity_speed_toggle",
                                onCheckedChange = {
                                    hapticEngine.performToggle(view, it)
                                    onToggleShowSpeedInLiveActivityPill(it)
                                },
                            )
                        }
                        SettingsDivider()
                        SettingsToggleRow(
                            title = tr("График скорости (главная и шторка)", "Speed graph (Home & shade)"),
                            subtitle = tr(
                                "Двухлинейный график загрузки и отдачи на главном экране и в уведомлении",
                                "Dual-line download and upload speed chart on Home and expanded notification",
                            ),
                            checked = settings.showSpeedGraph,
                            testTag = "additional_speed_graph_toggle",
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleShowSpeedGraph(it)
                            },
                        )
                    }
                }

                // System, Permissions, Auto-Start & Battery Economy
                Text(
                    text = tr("Разрешения, автозапуск и батарея", "Permissions, auto-start & battery"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("additional_permissions_row")
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                onOpenPermissions()
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Разрешения приложения", "App permissions"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (uiState.permissionHealth.hasMissingSystemPermissions) {
                                    tr(
                                        "Некоторые системные разрешения не выданы - нажмите для настройки",
                                        "Some system permissions are missing - tap to review",
                                    )
                                } else {
                                    tr(
                                        "VPN-профиль, уведомления, батарея и Root-доступ",
                                        "VPN consent, notifications, battery exemption & Root access",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.permissionHealth.hasMissingSystemPermissions) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    SettingsDivider()

                    SettingsToggleRow(
                        title = tr("Автозапуск VPN после перезагрузки", "Auto-start VPN on device boot"),
                        subtitle = tr(
                            "Автоматически восстанавливает туннель после включения устройства (работает в Root и с выданным VPN-профилем)",
                            "Automatically reconnects the tunnel after reboot (works with Root or granted VPN consent)",
                        ),
                        checked = settings.autoStartOnBoot,
                        testTag = "additional_autostart_boot_toggle",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleAutoStartOnBoot(it)
                        },
                    )

                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("additional_battery_row")
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                openAppBatterySettings(context)
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = tr("Экономия батареи Android", "Android battery optimization"),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (batteryUnrestricted) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.errorContainer
                                    },
                                ) {
                                    Text(
                                        text = if (batteryUnrestricted) {
                                            tr("OK", "OK")
                                        } else {
                                            tr("Ограничено", "Restricted")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (batteryUnrestricted) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = if (batteryUnrestricted) {
                                    tr(
                                        "Ограничения фона отключены - система не выгрузит VPN при заблокированном экране",
                                        "Unrestricted background enabled - OS will not kill VPN while screen is off",
                                    )
                                } else {
                                    tr(
                                        "Нажмите, чтобы выбрать «Без ограничений» для стабильной работы VPN в фоне",
                                        "Tap to select 'Unrestricted' so Android keeps VPN alive in the background",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Text(
                    text = tr("Kill Switch и фоновая защита", "Kill Switch & background protection"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup {
                    SettingsToggleRow(
                        title = tr("Kill Switch (защита от утечек)", "Kill Switch (leak protection)"),
                        subtitle = tr(
                            "Удерживает защищённый туннель при обрывах и усиливает автовосстановление",
                            "Holds tunnel isolation across drops and reinforces automatic recovery",
                        ),
                        checked = settings.enableKillSwitch,
                        testTag = "stability_kill_switch_toggle",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleKillSwitch(it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = tr("Не выключать при закрытии из недавних", "Keep alive when swiped from Recents"),
                        subtitle = tr(
                            "Смахните приложение из списка задач - VPN продолжит тихо шифровать трафик в фоне",
                            "Swiping the app away from Recents keeps the VPN tunnel encrypting silently",
                        ),
                        checked = settings.keepAliveOnTaskRemoved,
                        testTag = "stability_keep_alive_toggle",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleKeepAliveOnTaskRemoved(it)
                        },
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stability_system_vpn_settings_row")
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                openSystemVpnSettings(context)
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Системный Kill Switch (Android VPN)", "System Kill Switch (Android VPN)"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = tr(
                                    "Открыть настройки ОС для «Постоянного VPN» и блокировки без VPN",
                                    "Open OS settings for Always-on VPN & Block connections without VPN",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Text(
                    text = tr("Стабильность подключения", "Connection stability"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup(modifier = Modifier.tourAnchor("additional_watchdog_card")) {
                    SettingsToggleRow(
                        title = tr("Уведомление о входе в открытый Wi-Fi (Captive Portal)", "Public Wi-Fi sign-in alert (Captive Portal)"),
                        subtitle = tr(
                            "Когда сеть требует авторизации на странице входа, предложить войти в обход VPN",
                            "When a Wi-Fi network requires web sign-in, offer a one-tap bypass outside VPN",
                        ),
                        checked = settings.captivePortalBypassPromptEnabled,
                        testTag = "additional_captive_portal_toggle",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleCaptivePortalBypassPrompt(it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = tr("Автосмена сервера при критическом сбое", "Auto-switch server on critical outage"),
                        subtitle = tr(
                            "По умолчанию выключено: клиент держит выбранный сервер и лишь предлагает переключение при полном отказе. Включите для автоперехода.",
                            "Off by default: keeps your selected server and only prompts on complete outage. Enable for automatic failover.",
                        ),
                        checked = settings.autoFailoverServer,
                        testTag = "auto_failover_server_switch",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleAutoFailoverServer(it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = tr("Переподключение при зависании", "Reconnect on silent stall"),
                        subtitle = tr(
                            "Проверяет туннель пробами UDP:53 и ICMP, если сервер не отвечает",
                            "Probes the tunnel with UDP:53 and ICMP when the server goes silent",
                        ),
                        checked = settings.enableStallWatchdog,
                        testTag = "additional_watchdog_switch",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleStallWatchdog(it)
                        },
                    )
                    if (settings.enableStallWatchdog) {
                        SettingsDivider()
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tr("Чувствительность", "Sensitivity"),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = settings.watchdogSensitivity.localizedSubtitle(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                WatchdogSensitivity.entries.forEach { sensitivity ->
                                    FilterChip(
                                        selected = settings.watchdogSensitivity == sensitivity,
                                        onClick = {
                                            hapticEngine.performToggle(view, enabled = true)
                                            onSelectWatchdogSensitivity(sensitivity)
                                        },
                                        label = { Text(sensitivity.localizedShortTitle()) },
                                        modifier = Modifier.testTag("watchdog_sensitivity_${sensitivity.name}"),
                                    )
                                }
                            }
                        }
                        SettingsDivider()
                        SettingsSliderRow(
                            titleForValue = { v ->
                                val sec = v.roundToInt().coerceIn(2, 25)
                                tr(isRu, "Проверка туннеля через: $sec с", "Probe tunnel after: ${sec}s")
                            },
                            subtitle = tr(
                                "Через сколько секунд тишины отправить пробу",
                                "Seconds of silence before sending a probe",
                            ),
                            value = settings.watchdogProbeSec.toFloat(),
                            valueRange = 2f..25f,
                            testTag = "watchdog_probe_slider",
                            hapticEngine = hapticEngine,
                            onValueCommit = { raw ->
                                val next = raw.roundToInt().coerceIn(2, 25)
                                if (next != settings.watchdogProbeSec) {
                                    onUpdateWatchdogProbeSec(next)
                                    val minStall = (next + 2).coerceAtMost(55)
                                    if (settings.watchdogStallSec < minStall) {
                                        onUpdateWatchdogStallSec(minStall)
                                    }
                                }
                            },
                        )
                        SettingsDivider()
                        SettingsSliderRow(
                            titleForValue = { v ->
                                val sec = v.roundToInt().coerceIn(4, 55)
                                tr(isRu, "Сброс сессии через: $sec с", "Reset session after: ${sec}s")
                            },
                            subtitle = tr(
                                "Интервал без ответа перед перезапуском",
                                "Unresponsive duration before restarting tunnel",
                            ),
                            value = settings.watchdogStallSec.toFloat(),
                            valueRange = 4f..55f,
                            testTag = "watchdog_stall_slider",
                            hapticEngine = hapticEngine,
                            onValueCommit = { raw ->
                                val next = raw.roundToInt().coerceIn(4, 55)
                                if (next != settings.watchdogStallSec) {
                                    onUpdateWatchdogStallSec(next)
                                    val maxProbe = (next - 2).coerceIn(2, 25)
                                    if (settings.watchdogProbeSec > maxProbe) {
                                        onUpdateWatchdogProbeSec(maxProbe)
                                    }
                                }
                            },
                        )
                        SettingsDivider()
                        SettingsSliderRow(
                            titleForValue = { v ->
                                val sec = v.roundToInt().coerceIn(10, 90)
                                tr(isRu, "Пауза между сбросами: $sec с", "Cooldown between resets: ${sec}s")
                            },
                            subtitle = tr(
                                "Защита от частых перезапусков в мобильной сети",
                                "Prevents rapid restart loops on unstable mobile networks",
                            ),
                            value = settings.watchdogCooldownSec.toFloat(),
                            valueRange = 10f..90f,
                            testTag = "watchdog_cooldown_slider",
                            hapticEngine = hapticEngine,
                            onValueCommit = { raw ->
                                val next = raw.roundToInt().coerceIn(10, 90)
                                if (next != settings.watchdogCooldownSec) onUpdateWatchdogCooldownSec(next)
                            },
                        )
                    }
                }

                Text(
                    text = tr("Переподключение и таймауты", "Reconnection & timeouts"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup {
                    SettingsToggleRow(
                        title = tr("Переподключаться при обрыве", "Reconnect on disconnect"),
                        subtitle = tr(
                            "Восстанавливает туннель при потере соединения",
                            "Automatically restores the tunnel when connection drops",
                        ),
                        checked = settings.reconnectOnFailure,
                        testTag = "reconnect_switch",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleReconnectOnFailure(it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = tr("Переподключаться при смене сети", "Reconnect on network switch"),
                        subtitle = tr(
                            "Перезапуск при переходе между Wi-Fi и мобильной сетью",
                            "Restarts tunnel when switching between Wi-Fi and cellular",
                        ),
                        checked = settings.reconnectOnNetworkChange,
                        testTag = "reconnect_network_switch",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleReconnectOnNetworkChange(it)
                        },
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        title = tr("Автоподбор SNI и метода при сбое", "Auto-try fallback SNI on failure"),
                        subtitle = tr(
                            "При ошибке TLS пробует запасной SNI или метод обхода (выключите, чтобы всегда использовать выбранный SNI)",
                            "Tries fallback SNI or bypass method on TLS failure (disable to always keep your chosen SNI)",
                        ),
                        checked = settings.autoRotateSniOnFail,
                        testTag = "auto_rotate_sni_switch",
                        onCheckedChange = {
                            hapticEngine.performToggle(view, it)
                            onToggleAutoRotateSniOnFail(it)
                        },
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                showAdvancedTimings = !showAdvancedTimings
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("stability_advanced_timings_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Тонкая настройка таймингов", "Advanced timing parameters"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = tr(
                                    "${settings.maxReconnectAttempts} попыток · ${settings.handshakeTimeoutSec}с TLS · ${settings.networkSwitchDebounceSec}с сеть" +
                                        if (settings.keepaliveIntervalSec > 0) " · ${settings.keepaliveIntervalSec}с keepalive" else "",
                                    "${settings.maxReconnectAttempts} retries · ${settings.handshakeTimeoutSec}s TLS · ${settings.networkSwitchDebounceSec}s net" +
                                        if (settings.keepaliveIntervalSec > 0) " · ${settings.keepaliveIntervalSec}s keepalive" else "",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (showAdvancedTimings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = tr("Развернуть тайминги", "Toggle advanced timings"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = showAdvancedTimings) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val n = v.roundToInt().coerceIn(3, 50)
                                    tr(isRu, "Попыток переподключения: $n", "Max reconnect attempts: $n")
                                },
                                subtitle = tr("Максимум попыток до остановки", "Maximum attempts before giving up"),
                                value = settings.maxReconnectAttempts.toFloat(),
                                valueRange = 3f..50f,
                                testTag = "max_reconnect_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(3, 50)
                                    if (next != settings.maxReconnectAttempts) onUpdateMaxReconnectAttempts(next)
                                },
                            )
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val sec = v.roundToInt().coerceIn(1, 10)
                                    tr(isRu, "Начальная задержка: $sec с", "Initial retry delay: ${sec}s")
                                },
                                subtitle = tr(
                                    "Пауза перед повтором (увеличивается до 10 с)",
                                    "Backoff before retrying (scales up to 10s)",
                                ),
                                value = settings.reconnectDelaySec.toFloat(),
                                valueRange = 1f..10f,
                                testTag = "reconnect_delay_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(1, 10)
                                    if (next != settings.reconnectDelaySec) onUpdateReconnectDelaySec(next)
                                },
                            )
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val sec = v.roundToInt().coerceIn(4, 20)
                                    tr(isRu, "Таймаут HTTPS: $sec с", "HTTPS handshake timeout: ${sec}s")
                                },
                                subtitle = tr(
                                    "Ожидание ответа login / dns от сервера",
                                    "Wait timeout for server login / dns response",
                                ),
                                value = settings.handshakeTimeoutSec.toFloat(),
                                valueRange = 4f..20f,
                                testTag = "handshake_timeout_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(4, 20)
                                    if (next != settings.handshakeTimeoutSec) onUpdateHandshakeTimeoutSec(next)
                                },
                            )
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val sec = v.roundToInt().coerceIn(5, 30)
                                    tr(isRu, "Таймаут WebSocket: $sec с", "WebSocket open timeout: ${sec}s")
                                },
                                subtitle = tr(
                                    "Ожидание открытия зашифрованного сокета",
                                    "Wait timeout for establishing the encrypted socket",
                                ),
                                value = settings.wsOpenTimeoutSec.toFloat(),
                                valueRange = 5f..30f,
                                testTag = "ws_timeout_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(5, 30)
                                    if (next != settings.wsOpenTimeoutSec) onUpdateWsOpenTimeoutSec(next)
                                },
                            )
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val sec = v.roundToInt().coerceIn(0, 60)
                                    if (sec <= 0) {
                                        tr(isRu, "Keepalive (CGNAT): Выкл", "Keepalive (CGNAT): Off")
                                    } else {
                                        tr(isRu, "Keepalive (CGNAT): каждые $sec с", "Keepalive (CGNAT): every ${sec}s")
                                    }
                                },
                                subtitle = tr(
                                    "Поддерживает NAT-сессию в мобильных сетях",
                                    "Keeps carrier-grade NAT mappings alive on cellular",
                                ),
                                value = settings.keepaliveIntervalSec.toFloat(),
                                valueRange = 0f..60f,
                                testTag = "keepalive_interval_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(0, 60)
                                    if (next != settings.keepaliveIntervalSec) onUpdateKeepaliveIntervalSec(next)
                                },
                            )
                            SettingsDivider()
                            SettingsSliderRow(
                                titleForValue = { v ->
                                    val sec = v.roundToInt().coerceIn(1, 10)
                                    tr(isRu, "Задержка при смене сети: $sec с", "Network switch debounce: ${sec}s")
                                },
                                subtitle = tr(
                                    "Ожидание стабилизации LTE или Wi-Fi",
                                    "Wait window for LTE or Wi-Fi link stabilization",
                                ),
                                value = settings.networkSwitchDebounceSec.toFloat(),
                                valueRange = 1f..10f,
                                testTag = "network_debounce_slider",
                                hapticEngine = hapticEngine,
                                onValueCommit = { raw ->
                                    val next = raw.roundToInt().coerceIn(1, 10)
                                    if (next != settings.networkSwitchDebounceSec) onUpdateNetworkSwitchDebounceSec(next)
                                },
                            )
                        }
                    }
                }

                Text(
                    text = tr("Мониторинг серверов", "Server monitoring"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsCardGroup {
                    SettingsSliderRow(
                        titleForValue = { v ->
                            val snapped = ((v / 15f).roundToInt() * 15).coerceIn(15, 300)
                            tr(isRu, "Интервал проверки Ping: $snapped с", "Ping refresh interval: ${snapped}s")
                        },
                        subtitle = tr(
                            "Проверка задержки серверов при открытом приложении",
                            "Periodic server latency checks while the app is open",
                        ),
                        value = settings.autoPingIntervalSec.toFloat(),
                        valueRange = 15f..300f,
                        testTag = "auto_ping_slider",
                        hapticEngine = hapticEngine,
                        stepQuantum = 15,
                        onValueCommit = { raw ->
                            val snapped = ((raw / 15f).roundToInt() * 15).coerceIn(15, 300)
                            if (snapped != settings.autoPingIntervalSec) onUpdateAutoPingInterval(snapped)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(96.dp))
            }
        }
    }
}
