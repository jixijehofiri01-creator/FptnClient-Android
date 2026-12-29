package com.example.feature.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.ClockAngleDialControl
import com.example.core.ui.components.CompactSettingsSliderRow
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.describeClockDirectionRu
import com.example.core.ui.flags.FlagPreviewMode
import com.example.core.ui.flags.FlagTransitionPreviewEvent
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.domain.model.AppLanguage
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.FlagMatrixDirection
import com.example.domain.model.FptnServer
import com.example.domain.model.GlowBarMode
import com.example.domain.model.MaterialPalettePreset
import com.example.domain.model.ThemeMode
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.WavePhysicsPreset
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class AppearanceTab(
    val titleRu: String,
    val titleEn: String,
    val icon: ImageVector,
) {
    BACKDROP_LIGHT("Тема и Свет", "Theme & Glow", Icons.Rounded.Palette),
    FLAGS_MATRIX("Флаги и Сетка", "Flags & Grid", Icons.Rounded.Flag),
    SHIELD_WAVE("Щит и Волна", "Shield & Wave", Icons.Rounded.Shield),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectAppLanguage: (AppLanguage) -> Unit = {},
    onSelectBackgroundGradient: (BackgroundGradientStyle) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectMaterialPalette: (MaterialPalettePreset) -> Unit = {},
    onToggleHaptics: (Boolean) -> Unit,
    onToggleTrafficNotification: (Boolean) -> Unit,
    onToggleShowSpeedGraph: (Boolean) -> Unit = {},
    onToggleLiveActivityPill: (Boolean) -> Unit = {},
    onToggleShowSpeedInLiveActivityPill: (Boolean) -> Unit = {},
    onToggleAutoFailoverServer: (Boolean) -> Unit = {},
    onToggleAutoStartOnBoot: (Boolean) -> Unit = {},
    onToggleKeepAliveOnTaskRemoved: (Boolean) -> Unit = {},
    onToggleFlagBackdrop: (Boolean) -> Unit,
    onToggleFlagMatrixTransition: (Boolean) -> Unit = {},
    onSelectFlagMatrixDirection: (FlagMatrixDirection) -> Unit = {},
    onUpdateFlagMatrixAngleDegrees: (Float) -> Unit = {},
    onToggleFlagMatrixRandomAngle: (Boolean) -> Unit = {},
    onToggleFlagAngleSnapToTicks: (Boolean) -> Unit = {},
    onUpdateFlagMatrixSpeed: (Float) -> Unit = {},
    onUpdateFlagMatrixZoom: (Float) -> Unit = {},
    onToggleFlagMatrixHighlightServers: (Boolean) -> Unit = {},
    onToggleFlagCoatOfArms: (Boolean) -> Unit,
    onUpdateFlagScale: (Float) -> Unit,
    onUpdateFlagDim: (Float) -> Unit,
    onUpdateFlagPhysics: (Float) -> Unit,
    onToggleWaterWaveEffect: (Boolean) -> Unit,
    onUpdateWaveSpeed: (Float) -> Unit,
    onUpdateWaveStrength: (Float) -> Unit,
    onUpdateWaveSmoothness: (Float) -> Unit,
    onUpdateWaveElasticity: (Float) -> Unit,
    onUpdateWaveTint: (Float) -> Unit,
    onUpdateWaveDispersion: (Float) -> Unit,
    onUpdateWaveRingWidth: (Float) -> Unit,
    onApplyWavePreset: (WavePhysicsPreset) -> Unit,
    onResetWaveDefaults: () -> Unit,
    onTestWave: (isConnect: Boolean) -> Unit,
    onSelectGlowBarMode: (GlowBarMode) -> Unit = {},
    onUpdateGlowBarIntensity: (Float) -> Unit = {},
    onToggleGlowBarReactToVpn: (Boolean) -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val view = LocalView.current
    val settings = uiState.settings

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { AppearanceTab.entries.size })
    val chipListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val activeTab = AppearanceTab.entries[pagerState.currentPage.coerceIn(0, AppearanceTab.entries.lastIndex)]

    LaunchedEffect(pagerState.settledPage) {
        chipListState.animateScrollToItem(pagerState.settledPage)
    }

    var previewShieldStatus by remember { mutableStateOf(ShieldPreviewStatus.CONNECTED) }
    var previewFlagCode by remember { mutableStateOf(uiState.activeServer?.countryCode ?: "DE") }
    var previewMatrixEvent by remember { mutableStateOf<FlagTransitionPreviewEvent?>(null) }
    var previewEventCounter by remember { mutableLongStateOf(0L) }

    val availableServerCountryCodes = remember(uiState.enabledServers) {
        val real = uiState.enabledServers.mapNotNull { it.countryCode?.uppercase() }.toSet()
        real.ifEmpty { setOf("DE", "NL", "US", "JP", "FI", "GB") }
    }

    val demoServer = remember(previewFlagCode) {
        FptnServer(
            id = 1L,
            name = previewFlagCode,
            host = "preview.fptn",
            port = 443,
            md5Fingerprint = "preview",
        )
    }

    val demoReason = tr("Демо", "Demo")
    val demoErrorTitle = tr("Демо ошибки", "Error preview")
    val demoErrorDetails = tr("Предпросмотр состояния ошибки", "Error state preview")
    val previewConnState: VpnConnectionState = remember(previewShieldStatus, demoServer, demoReason, demoErrorTitle, demoErrorDetails) {
        when (previewShieldStatus) {
            ShieldPreviewStatus.DISCONNECTED -> VpnConnectionState.Disconnected
            ShieldPreviewStatus.CONNECTING -> VpnConnectionState.Connecting(demoServer)
            ShieldPreviewStatus.SWITCHING -> VpnConnectionState.SwitchingServer(
                fromServer = demoServer.copy(name = "RU"),
                toServer = demoServer,
            )
            ShieldPreviewStatus.RECONNECTING -> VpnConnectionState.Reconnecting(
                server = demoServer,
                attempt = 1,
                maxAttempts = 5,
                reason = demoReason,
            )
            ShieldPreviewStatus.CONNECTED -> VpnConnectionState.Connected(
                server = demoServer,
                isRootMode = false,
                assignedIp = "10.10.0.1",
                dnsServer = "1.1.1.1",
                connectedAtMillis = System.currentTimeMillis(),
            )
            ShieldPreviewStatus.ERROR -> VpnConnectionState.Error(
                message = demoErrorTitle,
                errorInfo = VpnErrorInfo(
                    title = demoErrorTitle,
                    details = demoErrorDetails,
                    hint = "",
                ),
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_appearance_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("appearance_back_button"),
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
            ) {
                // 1. Compact Category Tab Strip (synced with left/right pager swipe)
                LazyRow(
                    state = chipListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tourAnchor("appearance_tabs_strip"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(AppearanceTab.entries, key = { it.name }) { tab ->
                        val selected = activeTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
                            },
                            shape = RoundedCornerShape(16.dp),
                            label = {
                                Text(
                                    text = tr(tab.titleRu, tab.titleEn),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("appearance_tab_${tab.name.lowercase()}"),
                        )
                    }
                }

                // 2. Sticky Dedicated Live Preview Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .tourAnchor("appearance_content_card"),
                ) {
                    when (activeTab) {
                        AppearanceTab.BACKDROP_LIGHT -> BackdropLightPreviewCard(
                            gradientStyle = settings.backgroundGradientStyle,
                            glowEnabled = settings.glowBarMode != GlowBarMode.OFF,
                            glowIntensity = settings.glowBarIntensity,
                            glowReactToVpn = settings.glowBarReactToVpn,
                            previewCountryCode = previewFlagCode,
                            onSelectPreviewCountry = { code ->
                                hapticEngine.performSegmentTick(view)
                                previewFlagCode = code
                            },
                        )

                        AppearanceTab.FLAGS_MATRIX -> FlagMatrixPreviewCard(
                            gradientStyle = settings.backgroundGradientStyle,
                            flagCode = previewFlagCode,
                            settings = settings,
                            availableServerCountryCodes = availableServerCountryCodes,
                            hapticEngine = hapticEngine,
                            previewEvent = previewMatrixEvent,
                            onSelectFlagCode = { code ->
                                hapticEngine.performSegmentTick(view)
                                previewFlagCode = code
                            },
                            onTriggerPreview = { mode, target ->
                                hapticEngine.performSegmentTick(view)
                                previewEventCounter++
                                val from = previewFlagCode
                                val dest = target ?: if (from == "DE") "JP" else "DE"
                                if (mode == FlagPreviewMode.MATRIX_SWITCH || mode == FlagPreviewMode.MYSTERY_SHATTER) {
                                    previewFlagCode = dest
                                }
                                previewMatrixEvent = FlagTransitionPreviewEvent(
                                    id = previewEventCounter,
                                    fromCode = from,
                                    toCode = dest,
                                    mode = mode,
                                )
                            },
                        )

                        AppearanceTab.SHIELD_WAVE -> ShieldWavePreviewCard(
                            gradientStyle = settings.backgroundGradientStyle,
                            previewConnState = previewConnState,
                            previewShieldStatus = previewShieldStatus,
                            onSelectStatus = { st ->
                                previewShieldStatus = st
                                when (st) {
                                    ShieldPreviewStatus.DISCONNECTED -> hapticEngine.onIdleStatusTap()
                                    ShieldPreviewStatus.CONNECTING -> hapticEngine.onConnectingStart()
                                    ShieldPreviewStatus.SWITCHING -> hapticEngine.onSwitchingServerStart()
                                    ShieldPreviewStatus.RECONNECTING -> hapticEngine.onReconnectingPulse()
                                    ShieldPreviewStatus.CONNECTED -> hapticEngine.onConnectWaveLaunch()
                                    ShieldPreviewStatus.ERROR -> hapticEngine.onConnectionError(view)
                                }
                            },
                            onTestWave = { isConnect ->
                                if (isConnect) {
                                    hapticEngine.onConnectWaveLaunch()
                                } else {
                                    hapticEngine.onDisconnectWaveLaunch()
                                }
                                onTestWave(isConnect)
                            },
                        )
                    }
                }

                // 3. Swipeable HorizontalPager wrapping keyed LazyColumns (smooth left/right tab switching)
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("appearance_tabs_pager"),
                ) { pageIndex ->
                    val pageTab = AppearanceTab.entries[pageIndex]
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (pageTab) {
                            AppearanceTab.BACKDROP_LIGHT -> {
                            item(key = "app_theme_backdrop") {
                            AppearanceSectionCard(title = tr("Язык, тема и градиент фона", "Language, theme & backdrop")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = tr("Язык интерфейса", "App language"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        AppLanguage.entries.forEach { lang ->
                                            val isSelected = settings.appLanguage == lang
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    onSelectAppLanguage(lang)
                                                },
                                                label = { Text(lang.localizedTitle()) },
                                                modifier = Modifier.testTag("lang_chip_${lang.name}"),
                                            )
                                        }
                                    }

                                    SettingsDivider()

                                    Text(
                                        text = tr("Тема оформления", "Theme"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        ThemeMode.entries.forEach { mode ->
                                            val isSelected = settings.themeMode == mode
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    onSelectThemeMode(mode)
                                                },
                                                label = { Text(mode.localizedTitle()) },
                                                modifier = Modifier.testTag("theme_chip_${mode.name}"),
                                            )
                                        }
                                    }

                                    SettingsDivider()

                                    Text(
                                        text = tr("Стиль фонового градиента", "Background gradient style"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        BackgroundGradientStyle.entries.forEach { style ->
                                            val isSelected = settings.backgroundGradientStyle == style
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    onSelectBackgroundGradient(style)
                                                },
                                                label = { Text(style.localizedTitle()) },
                                                modifier = Modifier.testTag("gradient_chip_${style.name}"),
                                            )
                                        }
                                    }

                                    SettingsDivider()

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = tr("Цветовая палитра Material 3", "Material 3 color palette"),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = tr(
                                                "«Системная» берёт цвета обоев на Android 12+, а остальные палитры работают на любом устройстве.",
                                                "System uses Android 12+ wallpaper colors; curated palettes work on all devices.",
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            contentPadding = PaddingValues(vertical = 4.dp),
                                        ) {
                                            items(MaterialPalettePreset.entries, key = { it.name }) { palette ->
                                                val isSelected = settings.materialPalette == palette &&
                                                    (palette != MaterialPalettePreset.DYNAMIC || settings.dynamicColor)
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier
                                                        .width(68.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .clickable {
                                                            hapticEngine.performSegmentTick(view)
                                                            onSelectMaterialPalette(palette)
                                                        }
                                                        .padding(vertical = 4.dp)
                                                        .testTag("palette_swatch_${palette.name.lowercase()}"),
                                                ) {
                                                    val ringColor = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .border(
                                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                                color = ringColor,
                                                                shape = CircleShape,
                                                            )
                                                            .padding(4.dp)
                                                            .clip(CircleShape),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        val pCol = Color(palette.previewPrimaryArgb)
                                                        val sCol = Color(palette.previewSecondaryArgb)
                                                        val tCol = Color(palette.previewTertiaryArgb)
                                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                                            // Classic Material 3 Wallpaper & Style 3-tone swatch disc
                                                            drawArc(
                                                                color = pCol,
                                                                startAngle = 180f,
                                                                sweepAngle = 180f,
                                                                useCenter = true,
                                                            )
                                                            drawArc(
                                                                color = sCol,
                                                                startAngle = 90f,
                                                                sweepAngle = 90f,
                                                                useCenter = true,
                                                            )
                                                            drawArc(
                                                                color = tCol,
                                                                startAngle = 0f,
                                                                sweepAngle = 90f,
                                                                useCenter = true,
                                                            )
                                                        }
                                                        if (isSelected) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(20.dp)
                                                                    .clip(CircleShape)
                                                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Check,
                                                                    contentDescription = tr("Выбрано", "Selected"),
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(14.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = tr(palette.titleRu, palette.titleEn),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    SettingsDivider()

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("Динамические цвета Material You", "Material You dynamic color"), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = tr("Адаптация системной палитры под обои Android 12+", "Adapt system palette to Android 12+ wallpaper"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.dynamicColor && settings.materialPalette == MaterialPalettePreset.DYNAMIC,
                                            onCheckedChange = {
                                                hapticEngine.performToggle(view, it)
                                                onToggleDynamicColor(it)
                                            },
                                            modifier = Modifier.testTag("appearance_dynamic_color_switch"),
                                        )
                                    }
                                }
                            }
                            }

                            item(key = "app_bottom_glow") {
                                val glowEnabled = settings.glowBarMode != GlowBarMode.OFF
                                AppearanceSectionCard(
                                    title = tr("Мягкое нижнее свечение", "Subtle bottom glow"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Нижняя подсветка экрана", "Bottom edge ambient glow"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Деликатный рассеянный свет у нижнего края с плавной непрерывной анимацией без рывков.",
                                                        "Subtle diffused light along the bottom edge with smooth continuous motion.",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = glowEnabled,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onSelectGlowBarMode(
                                                        if (enabled) GlowBarMode.SLIDER_TRACK else GlowBarMode.OFF,
                                                    )
                                                },
                                                modifier = Modifier.testTag("appearance_bottom_glow_toggle"),
                                            )
                                        }

                                        val previewGlowCtrl = remember { com.example.core.ui.effects.WaterWaveController() }
                                        val globalGlowCtrl = com.example.core.ui.effects.LocalGlowController.current
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(84.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                                .clickable(enabled = glowEnabled) {
                                                    hapticEngine.performSegmentTick(view)
                                                    previewGlowCtrl.triggerSubtlePulse(originX = 0.5f, isConnect = true, strength = 1.05f)
                                                    globalGlowCtrl?.triggerSubtlePulse(originX = 0.5f, isConnect = true, strength = 1.0f)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (glowEnabled) {
                                                com.example.core.ui.effects.BottomAuroraGlow(
                                                    intensity = settings.glowBarIntensity.coerceIn(0.10f, 1.0f),
                                                    reactToVpn = settings.glowBarReactToVpn,
                                                    connectionState = uiState.connectionState,
                                                    overrideCountryCode = if (settings.glowBarReactToVpn) previewFlagCode else null,
                                                    waterWaveController = previewGlowCtrl,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(80.dp),
                                                )
                                            }
                                            Text(
                                                text = if (glowEnabled) {
                                                    tr("Нажмите для проверки импульса", "Tap to test gentle pulse")
                                                } else {
                                                    tr("Свечение отключено", "Glow disabled")
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }

                                        if (glowEnabled) {
                                            CompactSettingsSliderRow(
                                                label = tr("Яркость свечения", "Glow intensity"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.glowBarIntensity.coerceIn(0.10f, 1.0f),
                                                valueRange = 0.10f..1.0f,
                                                onValueCommit = onUpdateGlowBarIntensity,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = tr("Цвета флага подключённой страны", "Match connected country flag"),
                                                        style = MaterialTheme.typography.titleSmall,
                                                    )
                                                    Text(
                                                        text = tr(
                                                            "Подстраивает оттенки свечения под флаг активного VPN-сервера, а также под ожидание сети и ошибки",
                                                            "Adapts glow hues to the active VPN server's country flag, plus waiting and error states",
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Switch(
                                                    checked = settings.glowBarReactToVpn,
                                                    onCheckedChange = { enabled ->
                                                        hapticEngine.performToggle(view, enabled)
                                                        onToggleGlowBarReactToVpn(enabled)
                                                    },
                                                    modifier = Modifier.testTag("appearance_bottom_glow_vpn_react"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "app_useful_controls") {
                                AppearanceSectionCard(title = tr("Индикаторы и поведение VPN", "VPN indicators & behavior")) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Скорость трафика в уведомлении", "Live speed in notification"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Отображает текущую скорость приёма и отдачи в шторке Android",
                                                        "Shows real-time download and upload speed in the notification shade",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.showTrafficInNotification,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleTrafficNotification(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_notif_speed_switch"),
                                            )
                                        }

                                        SettingsDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("График скорости на главном экране", "Live speed graph on Home"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Показывает живой график загрузки и отдачи при активном подключении",
                                                        "Displays a live download/upload chart while connected",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.showSpeedGraph,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleShowSpeedGraph(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_speed_graph_switch"),
                                            )
                                        }

                                        SettingsDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Статус-пилюля VPN (Live Activity)", "VPN status pill (Live Activity)"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Компактный чип состояния туннеля в строке статуса (Android 16+ / поддерживаемые оболочки)",
                                                        "Compact tunnel status chip in the status bar on supported Android builds",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.showLiveActivityPill,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleLiveActivityPill(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_live_pill_switch"),
                                            )
                                        }

                                        AnimatedVisibility(visible = settings.showLiveActivityPill) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = tr("Скорость внутри статус-пилюли", "Speed inside status pill"),
                                                        style = MaterialTheme.typography.titleSmall,
                                                    )
                                                    Text(
                                                        text = tr(
                                                            "Показывает суммарный трафик прямо в компактном индикаторе",
                                                            "Displays live throughput directly inside the compact pill",
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Switch(
                                                    checked = settings.showSpeedInLiveActivityPill,
                                                    onCheckedChange = { enabled ->
                                                        hapticEngine.performToggle(view, enabled)
                                                        onToggleShowSpeedInLiveActivityPill(enabled)
                                                    },
                                                    modifier = Modifier.testTag("appearance_live_pill_speed_switch"),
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
                                                    text = tr("Автопереход на резервный сервер", "Auto-failover to backup server"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "При обрыве автоматически пробует следующий рабочий сервер (если не закреплён конкретный)",
                                                        "Automatically falls back to another working server on failure unless a server is manually pinned",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.autoFailoverServer,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleAutoFailoverServer(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_auto_failover_switch"),
                                            )
                                        }

                                        SettingsDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Автозапуск VPN при загрузке", "Auto-start VPN on boot"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Восстанавливает защищённое соединение сразу после перезагрузки устройства",
                                                        "Restores the VPN tunnel automatically after device reboot",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.autoStartOnBoot,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleAutoStartOnBoot(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_autostart_boot_switch"),
                                            )
                                        }

                                        SettingsDivider()

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Держать туннель при смахивании", "Keep alive when swiped away"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "VPN продолжает работать в фоне, даже если закрыть карточку приложения из недавних",
                                                        "Keeps the VPN tunnel running in the background if the app is swiped from Recents",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.keepAliveOnTaskRemoved,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleKeepAliveOnTaskRemoved(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_keep_alive_switch"),
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "app_haptics_notif") {
                            AppearanceSectionCard(title = tr("Тактильный отклик", "Haptic feedback")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("Тактильный отклик (вибрация)", "Haptic feedback"), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = tr("Короткие виброимпульсы при нажатиях, переключениях и взаимодействии с фигурами", "Short tactile pulses on taps, toggles, and interactive shapes"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.enableHaptics,
                                            onCheckedChange = {
                                                hapticEngine.performToggle(view, it)
                                                onToggleHaptics(it)
                                            },
                                        )
                                    }
                                }
                            }
                            }
                        }

                        AppearanceTab.FLAGS_MATRIX -> {
                            item(key = "app_flag_physics") {
                            AppearanceSectionCard(title = tr("Флаг страны и физика ткани", "Country flag & cloth physics")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("Флаг на главном экране", "Flag on home screen"), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = tr("Анимированный GPU-флаг выбранного сервера за щитом", "GPU-animated flag of active server behind the shield"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.enableFlagBackdrop,
                                            onCheckedChange = {
                                                hapticEngine.performToggle(view, it)
                                                onToggleFlagBackdrop(it)
                                            },
                                        )
                                    }

                                    AnimatedVisibility(visible = settings.enableFlagBackdrop) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SettingsDivider()
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(tr("Гербы на флагах (HD 512px)", "Coats of arms on flags (HD 512px)"), style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        text = tr("Отображать официальные гербы государств", "Render official heraldic state emblems"),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Switch(
                                                    checked = settings.flagShowCoatOfArms,
                                                    onCheckedChange = {
                                                        hapticEngine.performToggle(view, it)
                                                        onToggleFlagCoatOfArms(it)
                                                    },
                                                )
                                            }
                                            CompactSettingsSliderRow(
                                                label = tr("Масштаб флага", "Flag scale"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.flagBackdropScale,
                                                valueRange = 0.40f..1.65f,
                                                onValueCommit = onUpdateFlagScale,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Затемнение флага", "Flag dim"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.flagBackdropDim,
                                                valueRange = 0.10f..0.78f,
                                                onValueCommit = onUpdateFlagDim,
                                            )
                                            val offLabel = tr("Откл", "Off")
                                            CompactSettingsSliderRow(
                                                label = tr("Физика ветра и наклона", "Wind & tilt physics"),
                                                formatValue = { v ->
                                                    if (v <= 0.02f) offLabel else "${(v * 100).roundToInt()}%"
                                                },
                                                value = settings.flagPhysicsIntensity,
                                                valueRange = 0.0f..1.6f,
                                                onValueCommit = onUpdateFlagPhysics,
                                            )
                                        }
                                    }
                                }
                            }
                            }

                            if (settings.enableFlagBackdrop) {
                                item(key = "app_flag_matrix") {
                                val isRu = LocalIsRussian.current
                                AppearanceSectionCard(title = tr("Бесконечная 2D-сетка флагов при смене сервера", "2D flag matrix on server switch")) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tr("Анимация 2D-матрицы (~195 стран)", "2D matrix animation (~195 countries)"), style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = tr("Выравнивание ткани → в паз сетки → полёт к новой стране", "Flatten silk → dock in grid → fly to target country"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Switch(
                                                checked = settings.enableFlagMatrixTransition,
                                                onCheckedChange = {
                                                    hapticEngine.performToggle(view, it)
                                                    onToggleFlagMatrixTransition(it)
                                                },
                                            )
                                        }

                                        AnimatedVisibility(visible = settings.enableFlagMatrixTransition) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                SettingsDivider()
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(tr("Случайное направление каждый раз", "Random direction each time"), style = MaterialTheme.typography.titleSmall)
                                                        Text(
                                                            text = tr("Автоматически подбирает новый угол полёта при каждой смене узла", "Picks a fresh travel angle on every server switch"),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Switch(
                                                        checked = settings.flagMatrixRandomAngle,
                                                        onCheckedChange = {
                                                            hapticEngine.performToggle(view, it)
                                                            onToggleFlagMatrixRandomAngle(it)
                                                        },
                                                        modifier = Modifier.testTag("flag_matrix_random_angle_switch"),
                                                    )
                                                }

                                                Text(
                                                    text = tr("Угол движения сетки (0°-360°)", "Matrix travel angle (0°-360°)"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                val randomAngleLabel = tr("Случайный угол", "Random angle")
                                                ClockAngleDialControl(
                                                    angleDegrees = settings.flagMatrixAngleDegrees,
                                                    snapToTicks = settings.flagAngleSnapToTicks,
                                                    enabled = !settings.flagMatrixRandomAngle,
                                                    hapticEngine = hapticEngine,
                                                    subtitleForAngle = { deg ->
                                                        if (settings.flagMatrixRandomAngle) {
                                                            randomAngleLabel
                                                        } else {
                                                            describeClockDirectionRu(deg, isRu)
                                                        }
                                                    },
                                                    onAngleChange = onUpdateFlagMatrixAngleDegrees,
                                                    onToggleSnapToTicks = onToggleFlagAngleSnapToTicks,
                                                    resetAngle = 270f,
                                                    testTagPrefix = "flag_matrix_dial",
                                                )

                                                CompactSettingsSliderRow(
                                                    label = tr("Скорость прокрутки (автоускорение при наведении)", "Scroll speed (auto-boost on target)"),
                                                    formatValue = { v -> "${"%.2f".format(v)}×" },
                                                    value = settings.flagMatrixSpeed,
                                                    valueRange = 0.15f..2.20f,
                                                    onValueCommit = onUpdateFlagMatrixSpeed,
                                                )

                                                CompactSettingsSliderRow(
                                                    label = tr("Масштаб карточек в сетке", "Grid tile zoom"),
                                                    formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                    value = settings.flagMatrixZoom,
                                                    valueRange = 0.40f..1.45f,
                                                    onValueCommit = onUpdateFlagMatrixZoom,
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(tr("Подсвечивать доступные серверы", "Highlight available servers"), style = MaterialTheme.typography.titleSmall)
                                                        Text(
                                                            text = tr("Акцентная рамка и индикатор на странах из вашего списка", "Accent border on countries present in your server list"),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Switch(
                                                        checked = settings.flagMatrixHighlightServers,
                                                        onCheckedChange = {
                                                            hapticEngine.performToggle(view, it)
                                                            onToggleFlagMatrixHighlightServers(it)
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

                        AppearanceTab.SHIELD_WAVE -> {
                            item(key = "app_shield_wave") {
                            AppearanceSectionCard(title = tr("Стеклянная волна при подключении", "Liquid glass connection wave")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("Эффект стеклянной волны (AGSL)", "AGSL glass wave effect"), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = tr("Жидкое преломление экрана при подключении и отключении", "Optical refraction ripple on connect and disconnect"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.enableWaterWaveEffect,
                                            onCheckedChange = {
                                                hapticEngine.performToggle(view, it)
                                                onToggleWaterWaveEffect(it)
                                            },
                                        )
                                    }

                                    AnimatedVisibility(visible = settings.enableWaterWaveEffect) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SettingsDivider()
                                            Text(tr("Готовые пресеты физики", "Physics presets"), style = MaterialTheme.typography.titleSmall)
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                WavePhysicsPreset.entries.forEach { preset ->
                                                    AssistChip(
                                                        onClick = {
                                                            hapticEngine.performSegmentTick(view)
                                                            onApplyWavePreset(preset)
                                                        },
                                                        label = { Text(preset.localizedTitle()) },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Rounded.AutoAwesome,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        },
                                                    )
                                                }
                                            }

                                            CompactSettingsSliderRow(
                                                label = tr("Скорость волны", "Wave speed"),
                                                formatValue = { v -> "${"%.2f".format(v)}×" },
                                                value = settings.waveSpeed,
                                                valueRange = 0.35f..1.8f,
                                                onValueCommit = onUpdateWaveSpeed,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Сила преломления", "Refraction strength"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveStrength,
                                                valueRange = 0.25f..1.8f,
                                                onValueCommit = onUpdateWaveStrength,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Мягкость гребня", "Crest smoothness"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveSmoothness,
                                                valueRange = 0.25f..1.6f,
                                                onValueCommit = onUpdateWaveSmoothness,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Упругость ряби", "Ripple elasticity"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveElasticity,
                                                valueRange = 0.15f..1.5f,
                                                onValueCommit = onUpdateWaveElasticity,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Оттенок стекла", "Glass tint"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveTintStrength,
                                                valueRange = 0.05f..1.0f,
                                                onValueCommit = onUpdateWaveTint,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Хроматическая дисперсия", "Chromatic dispersion"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveDispersion,
                                                valueRange = 0.0f..1.8f,
                                                onValueCommit = onUpdateWaveDispersion,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Ширина кольца", "Ring width"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.waveRingWidth,
                                                valueRange = 0.55f..1.65f,
                                                onValueCommit = onUpdateWaveRingWidth,
                                            )

                                            OutlinedButton(
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    onResetWaveDefaults()
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(tr("Сбросить параметры волны", "Reset wave defaults"))
                                            }
                                        }
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSectionCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        SettingsCardGroup {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}
