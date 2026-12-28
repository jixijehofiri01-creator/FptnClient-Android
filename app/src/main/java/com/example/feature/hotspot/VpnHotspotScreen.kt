package com.example.feature.hotspot

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.example.feature.onboarding.tourAnchor
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.clipboard.ClipboardHelper
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.domain.model.HotspotBand
import com.example.domain.model.HotspotSecurity
import com.example.domain.model.VpnSettings
import com.example.vpn.hotspot.HotspotDownstreamInterface
import com.example.vpn.hotspot.HotspotInterfaceKind
import com.example.vpn.hotspot.HotspotNeighbour
import com.example.vpn.hotspot.NeighbourReachability
import com.example.vpn.hotspot.VpnHotspotManager
import com.example.vpn.hotspot.VpnHotspotUiState
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VpnHotspotScreen(
    settings: VpnSettings,
    isRootAvailable: Boolean,
    isRootActionBusy: Boolean = false,
    rootProbeDetail: String = "",
    isVpnConnected: Boolean,
    hotspotStateFlow: StateFlow<VpnHotspotUiState>,
    hapticEngine: HapticEngine,
    onRefreshHotspot: () -> Unit,
    onVerifyRootLive: () -> Unit = {},
    onToggleVpnSharing: () -> Unit,
    onToggleDirectRootHotspot: () -> Unit = onToggleVpnSharing,
    onToggleInterface: (String) -> Unit,
    onToggleCarrierTtlBypass: (Boolean) -> Unit,
    onSelectTtlValue: (Int) -> Unit,
    onToggleKillSwitch: (Boolean) -> Unit,
    onToggleAutoShareWithVpn: (Boolean) -> Unit,
    onSetUseSystemHotspotConfig: (Boolean) -> Unit = {},
    onSaveCustomHotspotConfig: (String, String, HotspotBand, HotspotSecurity) -> Unit = { _, _, _, _ -> },
    onAddManualInterface: (String) -> Unit = {},
    onRemoveManualInterface: (String) -> Unit = {},
    onStartWifiRepeater: () -> Unit,
    onStopWifiRepeater: () -> Unit,
    onShowMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hotspotState by hotspotStateFlow.collectAsStateWithLifecycle()

    var showAllDeviceInterfaces by remember { mutableStateOf(false) }
    var manualInterfaceInput by remember { mutableStateOf("") }
    var customSsidInput by remember(settings.hotspotCustomSsid) { mutableStateOf(settings.hotspotCustomSsid) }
    var customPasswordInput by remember(settings.hotspotCustomPassword) { mutableStateOf(settings.hotspotCustomPassword) }
    var selectedBand by remember(settings.hotspotBand) { mutableStateOf(settings.hotspotBand) }
    var selectedSecurity by remember(settings.hotspotSecurity) { mutableStateOf(settings.hotspotSecurity) }
    var passwordVisible by remember { mutableStateOf(false) }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val anchorRegistry = com.example.feature.onboarding.LocalTourAnchorRegistry.current
    val activeTourAnchor = anchorRegistry?.activeAnchorId

    LaunchedEffect(activeTourAnchor) {
        when (activeTourAnchor) {
            "hotspot_main_card" -> listState.animateScrollToItem(0)
            "hotspot_ttl_card" -> listState.animateScrollToItem(2)
        }
    }

    LaunchedEffect(Unit) {
        onRefreshHotspot()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshHotspot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requiredRepeaterPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }

    val permDeniedMsg = tr(
        "Нужно разрешение Wi-Fi / Устройства поблизости для запуска повторителя",
        "Nearby Wi-Fi permission is required to start the repeater",
    )
    val repeaterPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStartWifiRepeater()
        } else {
            onShowMessage(permDeniedMsg)
        }
    }

    fun launchOrStopRepeater() {
        if (hotspotState.repeaterState.isActive) {
            hapticEngine.performToggle(view, enabled = false)
            onStopWifiRepeater()
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            requiredRepeaterPermission,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            hapticEngine.performSuccess(view)
            onStartWifiRepeater()
        } else {
            hapticEngine.performNavigationClick(view)
            repeaterPermissionLauncher.launch(requiredRepeaterPermission)
        }
    }

    val copiedSsidMsg = tr("Имя сети (SSID) скопировано", "Network SSID copied")
    val copiedPassMsg = tr("Пароль точки доступа скопирован", "Hotspot passphrase copied")

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr("Раздача VPN (Hotspot)", "VPN Hotspot"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("hotspot_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onRefreshHotspot()
                        },
                        enabled = !hotspotState.isBusy,
                        modifier = Modifier.testTag("hotspot_refresh_button"),
                    ) {
                        if (hotspotState.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = tr("Обновить интерфейсы", "Refresh interfaces"),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Root Permissions Verification Card (shown first when Root is missing so lock reason is unmistakable)
                if (!isRootAvailable) {
                    item(key = "hotspot_root_check_card") {
                        Box(modifier = Modifier.tourAnchor("hotspot_main_card")) {
                            HotspotRootPermissionCard(
                                isRootAvailable = false,
                                isRootActionBusy = isRootActionBusy,
                                rootProbeDetail = rootProbeDetail,
                                onVerifyRoot = {
                                    hapticEngine.performSuccess(view)
                                    onVerifyRootLive()
                                    onRefreshHotspot()
                                },
                            )
                        }
                    }
                }

                // 1b. Direct 1-Tap Root Wi-Fi Hotspot + VPN Sharing Card (no shade needed, Root-only)
                if (isRootAvailable) {
                    item(key = "direct_root_hotspot_card") {
                        val active = hotspotState.isSharingActive
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tourAnchor("hotspot_main_card")
                                .testTag("hotspot_direct_root_banner"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = if (active) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.size(26.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (active) {
                                            tr("Раздача Wi-Fi с VPN активна", "Wi-Fi Hotspot + VPN active")
                                        } else {
                                            tr("Раздача с VPN (Root)", "Share Wi-Fi + VPN (Root)")
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                    )
                                    Text(
                                        text = if (active) {
                                            tr(
                                                "Нажмите, чтобы выключить точку доступа и раздачу VPN",
                                                "Tap to stop both Wi-Fi Hotspot and VPN sharing",
                                            )
                                        } else {
                                            tr(
                                                "Запускает точку доступа Wi-Fi и направляет её трафик через VPN",
                                                "Starts Wi-Fi Hotspot and routes its traffic through VPN",
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        },
                                    )
                                }
                                Button(
                                    onClick = {
                                        hapticEngine.performToggle(view, enabled = !active)
                                        onToggleDirectRootHotspot()
                                    },
                                    enabled = !hotspotState.isBusy,
                                    modifier = Modifier.testTag("hotspot_direct_root_toggle_button"),
                                ) {
                                    if (hotspotState.isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    } else {
                                        Text(if (active) tr("Стоп", "Stop") else tr("Вкл", "Start"))
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Hero Status & Primary Action Card
                item(key = "hero_status_card") {
                    HotspotHeroStatusCard(
                        hotspotState = hotspotState,
                        isRootAvailable = isRootAvailable,
                        isVpnConnected = isVpnConnected,
                        ttlEnabled = settings.hotspotBypassCarrierTtl,
                        ttlValue = settings.hotspotTtlValue,
                        onToggleSharing = {
                            if (isRootAvailable) {
                                hapticEngine.performToggle(view, enabled = !hotspotState.isSharingActive)
                                onToggleVpnSharing()
                            }
                        },
                        onOpenSystemHotspotSettings = {
                            if (isRootAvailable) {
                                hapticEngine.performNavigationClick(view)
                                openSystemTetheringSettings(context)
                            }
                        },
                    )
                }

                // 2b. Root Permissions Verification Card when Root IS granted
                if (isRootAvailable) {
                    item(key = "hotspot_root_check_card") {
                        HotspotRootPermissionCard(
                            isRootAvailable = true,
                            isRootActionBusy = isRootActionBusy,
                            rootProbeDetail = rootProbeDetail,
                            onVerifyRoot = {
                                hapticEngine.performSuccess(view)
                                onVerifyRootLive()
                                onRefreshHotspot()
                            },
                        )
                    }
                }

                // 3. Carrier Bypass (TTL 64) & Protection Card (Locked without Root)
                item(key = "carrier_ttl_card") {
                    SettingsCardGroup(modifier = Modifier.tourAnchor("hotspot_ttl_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { if (!isRootAvailable) it.alpha(0.54f) else it }
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (isRootAvailable) Icons.Rounded.Security else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (isRootAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = tr("Настройки раздачи и защита", "Sharing & protection"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!isRootAvailable) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.errorContainer,
                                    ) {
                                        Text(
                                            text = "Root",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr(
                                            "Скрыть раздачу от оператора (TTL ${settings.hotspotTtlValue})",
                                            "Hide hotspot from carrier (TTL ${settings.hotspotTtlValue})",
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = tr(
                                            "Оператор видит трафик подключённых устройств как обычный мобильный интернет. Также автоматически отключается аппаратный offload, DNS идёт через VPN, а утечки IPv6 блокируются.",
                                            "Carriers see tethered traffic as regular phone data. Hardware offload is also disabled automatically, DNS is routed via VPN, and IPv6 leaks are blocked.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.hotspotBypassCarrierTtl,
                                    enabled = isRootAvailable,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        onToggleCarrierTtlBypass(it)
                                    },
                                    modifier = Modifier.testTag("hotspot_ttl_switch"),
                                )
                            }

                            AnimatedVisibility(visible = settings.hotspotBypassCarrierTtl) {
                                var sliderTtl by remember(settings.hotspotTtlValue) {
                                    mutableFloatStateOf(settings.hotspotTtlValue.coerceIn(32, 255).toFloat())
                                }
                                val displayTtl = sliderTtl.roundToInt().coerceIn(32, 255)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = tr("Выбор TTL (стандарт Android - 64)", "TTL picker (Android standard is 64)"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "TTL $displayTtl",
                                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                                    .testTag("hotspot_ttl_value_badge"),
                                            )
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val ttlPresets = listOf(
                                            64 to tr("64 • Телефон (реком.)", "64 • Phone (rec.)"),
                                            65 to tr("65 • Смартфон +1", "65 • Phone +1"),
                                            128 to tr("128 • Windows ПК", "128 • Windows PC"),
                                            129 to tr("129 • Windows +1", "129 • Windows +1"),
                                        )
                                        ttlPresets.forEach { (ttl, label) ->
                                            FilterChip(
                                                selected = displayTtl == ttl,
                                                enabled = isRootAvailable,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    sliderTtl = ttl.toFloat()
                                                    onSelectTtlValue(ttl)
                                                },
                                                label = { Text(label) },
                                                modifier = Modifier.testTag("hotspot_ttl_chip_$ttl"),
                                            )
                                        }
                                    }

                                    // Fine-grained -/+ stepper & slider (32..255) for any carrier
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = {
                                                val next = (displayTtl - 1).coerceIn(32, 255)
                                                hapticEngine.performSliderStep(view)
                                                sliderTtl = next.toFloat()
                                                onSelectTtlValue(next)
                                            },
                                            enabled = isRootAvailable && displayTtl > 32,
                                            modifier = Modifier.testTag("hotspot_ttl_minus_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Remove,
                                                contentDescription = tr("Уменьшить TTL", "Decrease TTL"),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Slider(
                                            value = sliderTtl,
                                            enabled = isRootAvailable,
                                            onValueChange = { sliderTtl = it },
                                            onValueChangeFinished = {
                                                val committed = sliderTtl.roundToInt().coerceIn(32, 255)
                                                hapticEngine.performSegmentTick(view)
                                                onSelectTtlValue(committed)
                                            },
                                            valueRange = 32f..255f,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("hotspot_ttl_slider"),
                                        )
                                        FilledTonalIconButton(
                                            onClick = {
                                                val next = (displayTtl + 1).coerceIn(32, 255)
                                                hapticEngine.performSliderStep(view)
                                                sliderTtl = next.toFloat()
                                                onSelectTtlValue(next)
                                            },
                                            enabled = isRootAvailable && displayTtl < 255,
                                            modifier = Modifier.testTag("hotspot_ttl_plus_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = tr("Увеличить TTL", "Increase TTL"),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = tr(
                                            "Совет: для МТС, Билайн, МегаФон, Т2 и Yota обычно идеально подходит 64 (или 65, если оператор проверяет хопы за роутером).",
                                            "Tip: 64 works best for most mobile carriers (try 65 if your carrier accounts for an extra hop).",
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            SettingsDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Блокировать интернет без VPN", "Block internet without VPN"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = tr(
                                            "При обрыве VPN подключённые устройства не перейдут на мобильную сеть напрямую",
                                            "Stops tethered devices from falling back to cellular if VPN disconnects",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.hotspotKillSwitch,
                                    enabled = isRootAvailable,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        onToggleKillSwitch(it)
                                    },
                                    modifier = Modifier.testTag("hotspot_killswitch_switch"),
                                )
                            }

                            SettingsDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Автозапуск раздачи с VPN", "Auto-share when VPN connects"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = tr(
                                            "Автоматически пробрасывать VPN в точку доступа при каждом подключении (Root)",
                                            "Automatically bridge VPN to active tethering interfaces on connect (Root)",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.hotspotAutoShareWithVpn,
                                    enabled = isRootAvailable,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        onToggleAutoShareWithVpn(it)
                                    },
                                    modifier = Modifier.testTag("hotspot_autoshare_switch"),
                                )
                            }
                        }
                    }
                }

                // 2c. SoftAP Name, Password, Band & Security Card
                item(key = "softap_config_card") {
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { if (!isRootAvailable) it.alpha(0.54f) else it }
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = tr("Имя сети и пароль точки доступа", "Hotspot name & password"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Использовать системные настройки Android", "Use Android system hotspot settings"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = if (settings.hotspotUseSystemConfig) {
                                            tr(
                                                "Берёт имя и пароль вашей системной точки доступа (без подставных паролей).",
                                                "Uses your system Wi-Fi hotspot name and password.",
                                            )
                                        } else {
                                            tr(
                                                "Запускает SoftAP с вашими собственными именем сети, паролем, защитой и диапазоном.",
                                                "Starts SoftAP with your custom SSID, password, security, and band.",
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = settings.hotspotUseSystemConfig,
                                    enabled = isRootAvailable,
                                    onCheckedChange = {
                                        hapticEngine.performToggle(view, it)
                                        onSetUseSystemHotspotConfig(it)
                                    },
                                    modifier = Modifier.testTag("hotspot_use_system_config_switch"),
                                )
                            }

                            AnimatedVisibility(visible = !settings.hotspotUseSystemConfig) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = customSsidInput,
                                        onValueChange = { customSsidInput = it.take(32) },
                                        enabled = isRootAvailable,
                                        singleLine = true,
                                        label = { Text(tr("Имя сети (SSID)", "Network name (SSID)")) },
                                        placeholder = { Text(tr("Например, MyPhone-5G", "e.g. MyPhone-5G")) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("hotspot_custom_ssid_input"),
                                    )

                                    if (selectedSecurity != HotspotSecurity.OPEN) {
                                        OutlinedTextField(
                                            value = customPasswordInput,
                                            onValueChange = { customPasswordInput = it.take(63) },
                                            enabled = isRootAvailable,
                                            singleLine = true,
                                            label = { Text(tr("Пароль (мин. 8 символов)", "Password (min 8 chars)")) },
                                            visualTransformation = if (passwordVisible) {
                                                VisualTransformation.None
                                            } else {
                                                PasswordVisualTransformation()
                                            },
                                            trailingIcon = {
                                                IconButton(
                                                    onClick = { passwordVisible = !passwordVisible },
                                                    modifier = Modifier.testTag("hotspot_password_visibility_toggle"),
                                                ) {
                                                    Icon(
                                                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                        contentDescription = tr("Показать или скрыть пароль", "Show or hide password"),
                                                    )
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("hotspot_custom_password_input"),
                                        )
                                    }

                                    Text(
                                        text = tr("Защита", "Security"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        HotspotSecurity.entries.forEach { sec ->
                                            FilterChip(
                                                selected = selectedSecurity == sec,
                                                enabled = isRootAvailable,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    selectedSecurity = sec
                                                },
                                                label = { Text(tr(sec.titleRu, sec.titleEn)) },
                                                modifier = Modifier.testTag("hotspot_security_${sec.name.lowercase()}"),
                                            )
                                        }
                                    }

                                    Text(
                                        text = tr("Диапазон", "Band"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        HotspotBand.entries.forEach { band ->
                                            FilterChip(
                                                selected = selectedBand == band,
                                                enabled = isRootAvailable,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    selectedBand = band
                                                },
                                                label = { Text(tr(band.titleRu, band.titleEn)) },
                                                modifier = Modifier.testTag("hotspot_band_${band.name.lowercase()}"),
                                            )
                                        }
                                    }

                                    FilledTonalButton(
                                        enabled = isRootAvailable,
                                        onClick = {
                                            hapticEngine.performSuccess(view)
                                            onSaveCustomHotspotConfig(
                                                customSsidInput,
                                                customPasswordInput,
                                                selectedBand,
                                                selectedSecurity,
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("hotspot_save_credentials_button"),
                                    ) {
                                        Text(tr("Сохранить настройки точки доступа", "Save hotspot credentials"))
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Downstream Interfaces Card (Universal OEM / Bridge / Manual Interface Support)
                item(key = "interfaces_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr("Интерфейсы раздачи", "Tethering interfaces"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (hotspotState.allCandidateInterfaces.size > hotspotState.detectedInterfaces.size) {
                            TextButton(
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    showAllDeviceInterfaces = !showAllDeviceInterfaces
                                },
                                modifier = Modifier.testTag("hotspot_show_all_interfaces_button"),
                            ) {
                                Text(
                                    if (showAllDeviceInterfaces) {
                                        tr("Только раздача", "Tethering only")
                                    } else {
                                        tr(
                                            "Показать все (${hotspotState.allCandidateInterfaces.size})",
                                            "Show all (${hotspotState.allCandidateInterfaces.size})",
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "interfaces_card") {
                    val displayedInterfaces = if (showAllDeviceInterfaces) {
                        hotspotState.allCandidateInterfaces
                    } else {
                        hotspotState.detectedInterfaces
                    }
                    SettingsCardGroup {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (displayedInterfaces.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = tr("Активная точка доступа не найдена", "No active tethering interface found"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = tr(
                                            "Включите точку доступа Wi-Fi / USB-модем и нажмите «Обновить», либо добавьте имя интерфейса (например, ap_br_wlan2, swlan0, rndis0) вручную ниже.",
                                            "Enable Wi-Fi Hotspot / USB tethering and tap Refresh, or add any custom interface name (e.g. ap_br_wlan2, swlan0, rndis0) manually below.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            hapticEngine.performNavigationClick(view)
                                            openSystemTetheringSettings(context)
                                        },
                                        enabled = isRootAvailable,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("hotspot_empty_open_tether_button"),
                                    ) {
                                        Icon(
                                            if (isRootAvailable) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (isRootAvailable) {
                                                tr("Открыть «Точку доступа» Android", "Open Android Hotspot settings")
                                            } else {
                                                tr("Заблокировано без Root", "Locked without Root")
                                            },
                                        )
                                    }
                                }
                            } else {
                                displayedInterfaces.forEachIndexed { index, iface ->
                                    if (index > 0) SettingsDivider()
                                    HotspotInterfaceRow(
                                        iface = iface,
                                        isRootAvailable = isRootAvailable,
                                        isBusy = hotspotState.isBusy,
                                        onToggle = {
                                            hapticEngine.performToggle(view, enabled = !iface.isSharedViaVpn)
                                            onToggleInterface(iface.name)
                                        },
                                    )
                                }
                            }

                            if (isRootAvailable) {
                                SettingsDivider()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = tr("Добавить интерфейс вручную", "Add interface manually"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = manualInterfaceInput,
                                            onValueChange = { manualInterfaceInput = it.take(15) },
                                            singleLine = true,
                                            placeholder = { Text("ap_br_wlan2 / swlan0 / eth0") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("hotspot_manual_iface_input"),
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                if (manualInterfaceInput.isNotBlank()) {
                                                    hapticEngine.performSuccess(view)
                                                    onAddManualInterface(manualInterfaceInput)
                                                    manualInterfaceInput = ""
                                                }
                                            },
                                            modifier = Modifier
                                                .height(52.dp)
                                                .testTag("hotspot_manual_iface_add_button"),
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = tr("Добавить", "Add"))
                                        }
                                    }
                                    if (settings.hotspotManualInterfaces.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            settings.hotspotManualInterfaces.sorted().forEach { customIface ->
                                                FilterChip(
                                                    selected = customIface in hotspotState.activeSharedInterfaces,
                                                    onClick = {
                                                        hapticEngine.performSegmentTick(view)
                                                        onRemoveManualInterface(customIface)
                                                    },
                                                    label = {
                                                        Text(
                                                            text = "$customIface ×",
                                                            fontFamily = JetBrainsMonoFamily,
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("hotspot_manual_chip_$customIface"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Wi-Fi Direct Repeater Card (Root required for VPN bridge on Android)
                item(key = "repeater_header") {
                    Text(
                        text = tr("Wi-Fi Повторитель (отдельная сеть с VPN)", "Wi-Fi Repeater (separate VPN hotspot)"),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isRootAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                item(key = "repeater_card") {
                    WifiRepeaterCard(
                        hotspotState = hotspotState,
                        isRootAvailable = isRootAvailable,
                        onToggleRepeater = ::launchOrStopRepeater,
                        onCopySsid = { ssid ->
                            ClipboardHelper.copyText(context, "Hotspot SSID", ssid)
                            hapticEngine.performSuccess(view)
                            onShowMessage(copiedSsidMsg)
                        },
                        onCopyPassphrase = { pass ->
                            ClipboardHelper.copyText(context, "Hotspot Password", pass)
                            hapticEngine.performSuccess(view)
                            onShowMessage(copiedPassMsg)
                        },
                    )
                }

                // 5. Connected Clients List (ip neigh)
                item(key = "clients_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr(
                                "Подключённые устройства (${hotspotState.activeClientCount})",
                                "Connected devices (${hotspotState.activeClientCount})",
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (hotspotState.connectedClients.isEmpty()) {
                    item(key = "clients_empty") {
                        SettingsCardGroup {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Devices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = tr(
                                        "Пока нет подключённых устройств. Подключите ноутбук, ТВ или второй телефон к вашей точке доступа.",
                                        "No connected clients yet. Connect a laptop, TV, or another phone to your hotspot.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(hotspotState.connectedClients, key = { "${it.interfaceName}_${it.ip}" }) { client ->
                        HotspotNeighbourCard(client = client)
                    }
                }

                // 6. Pure-Black Open-Source Attribution Banner (Mygod/VPNHotspot)
                item(key = "hotspot_opensource_banner") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hotspot_opensource_banner")
                            .clickable {
                                hapticEngine.performNavigationClick(view)
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Mygod/VPNHotspot")).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White.copy(alpha = 0.12f),
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Code,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr(
                                            "Реализовано на базе Mygod/VPNHotspot",
                                            "Built on open-source Mygod/VPNHotspot",
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "OPEN SOURCE • GPL-3.0",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = Color.White.copy(alpha = 0.62f),
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = tr("Открыть GitHub", "Open GitHub"),
                                    tint = Color.White.copy(alpha = 0.80f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = tr(
                                    "Механизм раздачи VPN интегрирован напрямую из открытого проекта Mygod/VPNHotspot (цепочки vpnhotspot_fwd / vpnhotspot_masquerade, ip rule pref 17900, подмена TTL/Hop-Limit и Wi-Fi Direct Repeater).",
                                    "VPN tethering engine integrated directly from open-source Mygod/VPNHotspot (vpnhotspot_fwd / vpnhotspot_masquerade chains, ip rule pref 17900, TTL/Hop-Limit spoofing, and Wi-Fi Direct Repeater).",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                            Text(
                                text = "github.com/Mygod/VPNHotspot",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = Color.White.copy(alpha = 0.92f),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun HotspotRootPermissionCard(
    isRootAvailable: Boolean,
    isRootActionBusy: Boolean,
    rootProbeDetail: String,
    onVerifyRoot: () -> Unit,
) {
    val hasSuBinary by produceState(initialValue = isRootAvailable, key1 = isRootAvailable) {
        value = if (isRootAvailable) {
            true
        } else {
            withContext(Dispatchers.IO) { RootShellManager.hasSuBinaryOnDevice() }
        }
    }

    SettingsCardGroup {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("hotspot_root_check_card"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isRootAvailable) Icons.Rounded.CheckCircle else Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = if (isRootAvailable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isRootAvailable) {
                            tr("Root-права подтверждены", "Root access granted")
                        } else if (hasSuBinary) {
                            tr("Найден su - нужна проверка Root", "su detected - verify Root access")
                        } else {
                            tr("Root-права не обнаружены", "Root access not detected")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isRootAvailable) {
                            tr(
                                "Доступен полный проброс VPN (NAT, ip rule 17900) и обход оператора по TTL 64",
                                "Full L3 VPN NAT, ip rule 17900, and carrier TTL 64 bypass are unlocked",
                            )
                        } else {
                            tr(
                                "Раздача VPN (Mygod/VPNHotspot) невозможна без Root - Android блокирует маршрутизацию точки доступа через туннель и подмену TTL. Все переключатели ниже заблокированы до выдачи прав su (Magisk / KernelSU / APatch).",
                                "VPN Hotspot sharing requires Root on Android (tethering NAT, ip rule, and TTL modification are blocked without su). Controls below are locked until Root is granted.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (rootProbeDetail.isNotBlank()) {
                Text(
                    text = rootProbeDetail,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FilledTonalButton(
                onClick = onVerifyRoot,
                enabled = !isRootActionBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hotspot_verify_root_button"),
            ) {
                if (isRootActionBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Проверка прав su…", "Checking su access…"))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isRootAvailable) {
                            tr("Перепроверить Root-права", "Re-verify Root access")
                        } else {
                            tr("Проверить / запросить Root-права", "Check / request Root access")
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HotspotHeroStatusCard(
    hotspotState: VpnHotspotUiState,
    isRootAvailable: Boolean,
    isVpnConnected: Boolean,
    ttlEnabled: Boolean,
    ttlValue: Int,
    onToggleSharing: () -> Unit,
    onOpenSystemHotspotSettings: () -> Unit,
) {
    val active = hotspotState.isSharingActive
    val containerColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hotspot_status_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(
            width = 1.dp,
            color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WifiTethering,
                            contentDescription = null,
                            tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (active) {
                            tr("Раздача VPN активна", "VPN Hotspot active")
                        } else {
                            tr("Раздача VPN по точке доступа", "Share VPN over Hotspot")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = buildString {
                            val up = hotspotState.upstreamInterface
                            if (up.isNotBlank()) {
                                append(tr("Туннель: $up", "Tunnel: $up"))
                            } else if (!isVpnConnected) {
                                append(tr("VPN не подключён", "VPN disconnected"))
                            } else {
                                append(tr("Поиск туннеля…", "Detecting tunnel…"))
                            }
                            if (ttlEnabled) {
                                append(" • TTL $ttlValue")
                            }
                            if (active && hotspotState.activeClientCount > 0) {
                                append(" • ${hotspotState.activeClientCount} ")
                                append(tr("устр.", "dev."))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (hotspotState.lastStatusMessage.isNotBlank()) {
                Text(
                    text = hotspotState.lastStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!hotspotState.lastErrorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = hotspotState.lastErrorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onToggleSharing,
                    enabled = isRootAvailable && !hotspotState.isBusy,
                    colors = if (active) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hotspot_toggle_share_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (active) {
                            tr("Остановить раздачу", "Stop sharing")
                        } else if (!isRootAvailable) {
                            tr("Нужен Root для NAT", "Root needed for NAT")
                        } else {
                            tr("Раздать VPN", "Share VPN")
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onOpenSystemHotspotSettings,
                    enabled = isRootAvailable,
                    modifier = Modifier.testTag("hotspot_open_system_tether_button"),
                ) {
                    Icon(
                        if (isRootAvailable) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Точка", "Hotspot"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HotspotInterfaceRow(
    iface: HotspotDownstreamInterface,
    isRootAvailable: Boolean,
    isBusy: Boolean,
    onToggle: () -> Unit,
) {
    val (icon, kindLabel) = interfacePresentation(iface.kind)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (iface.isSharedViaVpn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = kindLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = buildString {
                    append(iface.name)
                    if (!iface.subnetCidr.isNullOrBlank()) {
                        append(" • ${iface.subnetCidr}")
                    } else if (!iface.ipv4Address.isNullOrBlank()) {
                        append(" • ${iface.ipv4Address}")
                    }
                    if (iface.isSharedViaVpn) {
                        append(" • VPN")
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = iface.isSharedViaVpn,
            enabled = isRootAvailable && !isBusy,
            onCheckedChange = { onToggle() },
            modifier = Modifier.testTag("hotspot_iface_switch_${iface.name}"),
        )
    }
}

@Composable
private fun interfacePresentation(kind: HotspotInterfaceKind): Pair<ImageVector, String> = when (kind) {
    HotspotInterfaceKind.WIFI_AP -> Icons.Rounded.WifiTethering to tr("Точка доступа Wi-Fi", "Wi-Fi Hotspot")
    HotspotInterfaceKind.WIFI_P2P_REPEATER -> Icons.Rounded.SettingsInputAntenna to tr("Wi-Fi Повторитель (P2P)", "Wi-Fi Repeater (P2P)")
    HotspotInterfaceKind.USB_TETHER -> Icons.Rounded.Usb to tr("USB-модем", "USB Tethering")
    HotspotInterfaceKind.BLUETOOTH_PAN -> Icons.Rounded.Bluetooth to tr("Bluetooth-модем", "Bluetooth Tethering")
    HotspotInterfaceKind.ETHERNET_TETHER -> Icons.Rounded.Router to tr("Ethernet-адаптер", "Ethernet")
    HotspotInterfaceKind.OTHER -> Icons.Rounded.Wifi to tr("Интерфейс раздачи", "Tethering interface")
}

@Composable
private fun WifiRepeaterCard(
    hotspotState: VpnHotspotUiState,
    isRootAvailable: Boolean,
    onToggleRepeater: () -> Unit,
    onCopySsid: (String) -> Unit,
    onCopyPassphrase: (String) -> Unit,
) {
    val rep = hotspotState.repeaterState
    SettingsCardGroup {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (!isRootAvailable) it.alpha(0.54f) else it }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isRootAvailable) Icons.Rounded.SettingsInputAntenna else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = if (rep.isActive && isRootAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Точка Wi-Fi Direct (Повторитель)", "Wi-Fi Direct Repeater"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (isRootAvailable) {
                            tr(
                                "Создаёт отдельную Wi-Fi сеть и автоматически раздаёт через неё VPN + обход TTL 64",
                                "Creates a dedicated Wi-Fi Direct AP and automatically bridges VPN + TTL 64 bypass",
                            )
                        } else {
                            tr(
                                "Недоступно без Root: Android не пропускает трафик Wi-Fi Direct через VPN без прав суперпользователя",
                                "Locked without Root: Android cannot bridge Wi-Fi Direct traffic through VPN without su",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (rep.isActive) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                if (rep.ssid.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Имя сети (SSID)", "Network SSID"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = rep.ssid,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        IconButton(onClick = { onCopySsid(rep.ssid) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Копировать SSID", "Copy SSID"))
                        }
                    }
                }
                if (rep.passphrase.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Пароль Wi-Fi", "Wi-Fi Passphrase"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = rep.passphrase,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        IconButton(onClick = { onCopyPassphrase(rep.passphrase) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Копировать пароль", "Copy password"))
                        }
                    }
                }
                Text(
                    text = buildString {
                        append(tr("Шлюз: ", "Gateway: "))
                        append(rep.groupOwnerIp.ifBlank { "192.168.49.1" })
                        if (rep.interfaceName.isNotBlank()) {
                            append(" • ${rep.interfaceName}")
                        }
                        append(" • ${tr("Клиентов", "Clients")}: ${rep.clientCount}")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (!rep.errorMessage.isNullOrBlank()) {
                Text(
                    text = rep.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            FilledTonalButton(
                onClick = onToggleRepeater,
                enabled = isRootAvailable && !rep.isStarting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hotspot_repeater_toggle_button"),
            ) {
                Text(
                    text = when {
                        !isRootAvailable -> tr("Требуется Root", "Root required")
                        rep.isStarting -> tr("Запуск Wi-Fi Direct…", "Starting Wi-Fi Direct…")
                        rep.isActive -> tr("Остановить Wi-Fi Повторитель", "Stop Wi-Fi Repeater")
                        else -> tr("Запустить Wi-Fi Повторитель", "Start Wi-Fi Repeater")
                    },
                )
            }
        }
    }
}

@Composable
private fun HotspotNeighbourCard(client: HotspotNeighbour) {
    val badgeText = when (client.state) {
        NeighbourReachability.REACHABLE,
        NeighbourReachability.DELAY,
        NeighbourReachability.PROBE,
        NeighbourReachability.PERMANENT,
        -> tr("Активен", "Active")
        NeighbourReachability.STALE -> tr("Ожидание", "Idle")
        NeighbourReachability.FAILED,
        NeighbourReachability.INCOMPLETE,
        -> tr("Отключён", "Offline")
        NeighbourReachability.UNKNOWN -> "?"
    }
    val badgeColor = when (client.state) {
        NeighbourReachability.REACHABLE,
        NeighbourReachability.DELAY,
        NeighbourReachability.PROBE,
        NeighbourReachability.PERMANENT,
        -> MaterialTheme.colorScheme.tertiaryContainer
        NeighbourReachability.STALE -> MaterialTheme.colorScheme.secondaryContainer
        NeighbourReachability.FAILED,
        NeighbourReachability.INCOMPLETE,
        -> MaterialTheme.colorScheme.errorContainer
        NeighbourReachability.UNKNOWN -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Devices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = client.ip,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                )
                Text(
                    text = "${client.mac.ifBlank { "-" }} • ${client.interfaceName}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = badgeColor,
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

internal fun openSystemTetheringSettings(context: Context) {
    val tetherIntent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(tetherIntent); true }.getOrDefault(false)
    if (!launched) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }
}
