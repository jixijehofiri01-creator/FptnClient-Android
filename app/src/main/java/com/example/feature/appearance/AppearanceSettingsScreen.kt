package com.example.feature.appearance

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.ui.components.CompactSettingsSliderRow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.ui.effects.CrackedErrorGlassBackdrop
import com.example.core.ui.effects.GlassDesignConfig
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalGlassDesign
import com.example.core.ui.effects.SolarAtmosphereBackdrop
import com.example.core.ui.effects.glassBackdropBlur
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassFilterChipBorder
import com.example.core.ui.effects.glassFilterChipColors
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.effects.rememberIsCrossWindowBlurEnabled
import com.example.feature.onboarding.tourAnchor
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import com.example.domain.atmosphere.Season
import com.example.domain.atmosphere.SolarAtmosphereEngine
import com.example.domain.atmosphere.SolarPhase
import java.util.Calendar
import com.example.domain.model.AppLanguage
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.CountryFlagResolver
import com.example.domain.model.FlagMatrixDirection
import com.example.domain.model.FptnServer
import com.example.domain.model.GlassMaterialStyle
import com.example.domain.model.GlowBarMode
import com.example.domain.model.MaterialPalettePreset
import com.example.domain.model.ThemeMode
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.WavePhysicsPreset
import com.example.domain.model.WeatherEffectMode
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.ClockAngleDialControl
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.describeClockDirectionRu
import com.example.core.ui.flags.CinematicFlagHeroBackdrop
import com.example.core.ui.flags.FlagPreviewMode
import com.example.core.ui.flags.FlagTransitionPreviewEvent
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedSubtitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.core.ui.theme.rememberExpressiveShape
import com.example.feature.home.MinimalistShieldHero
import com.example.feature.home.WeatherAtmosphereOverlay
import com.example.feature.shared.FptnUiState
import kotlin.math.roundToInt

private enum class AppearanceTab(
    val titleRu: String,
    val titleEn: String,
    val icon: ImageVector,
) {
    BACKDROP_LIGHT("Тема и Стекло", "Theme & Glass", Icons.Rounded.WbSunny),
    FLAGS_MATRIX("Флаги и Сетка", "Flags & Grid", Icons.Rounded.Flag),
    SHIELD_WAVE("Щит и Волна", "Shield & Wave", Icons.Rounded.Shield),
    WEATHER("Погода", "Weather", Icons.Rounded.Cloud),
}

private fun seasonRepresentativeDay(season: Season): Int = when (season) {
    Season.WINTER -> 15
    Season.SPRING -> 105
    Season.SUMMER -> 196
    Season.AUTUMN -> 288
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
    onToggleSolarAtmosphere: (Boolean) -> Unit,
    onUpdateSolarAtmosphereIntensity: (Float) -> Unit = {},
    onSelectWeatherEffectMode: (WeatherEffectMode) -> Unit,
    onToggleWeatherHaptics: (Boolean) -> Unit,
    onUpdateWeatherIntensity: (Float) -> Unit,
    onUpdateWeatherWindStrength: (Float) -> Unit = {},
    onUpdateWeatherFogDepth: (Float) -> Unit = {},
    onRefreshLiveWeather: () -> Unit,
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
    onToggleGlassDesign: (Boolean) -> Unit = {},
    onSelectGlassMaterialStyle: (GlassMaterialStyle) -> Unit = {},
    onToggleGlassTiltSpecular: (Boolean) -> Unit = {},
    onUpdateGlassBlur: (Float) -> Unit = {},
    onUpdateGlassTint: (Float) -> Unit = {},
    onUpdateGlassBorder: (Float) -> Unit = {},
    onToggleGlassRefraction: (Boolean) -> Unit = {},
    onSelectGlowBarMode: (GlowBarMode) -> Unit = {},
    onUpdateGlowBarIntensity: (Float) -> Unit = {},
    onToggleGlowBarReactToVpn: (Boolean) -> Unit = {},
    onToggleGlowBarRootSystemHook: (Boolean) -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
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
    var previewHourOverride by remember { mutableStateOf<Float?>(null) }
    var previewSeasonOverride by remember { mutableStateOf<Season?>(null) }

    val availableServerCountryCodes = remember(uiState.enabledServers) {
        val real = uiState.enabledServers.mapNotNull { it.countryCode?.uppercase() }.toSet()
        real.ifEmpty { setOf("DE", "NL", "US", "JP", "FI", "GB") }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    fun checkLocationPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    var hasLocationPermission by remember { mutableStateOf(checkLocationPermission()) }
    var locationPermanentlyDenied by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasLocationPermission = checkLocationPermission()
                if (hasLocationPermission) locationPermanentlyDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasLocationPermission = granted || checkLocationPermission()
        if (hasLocationPermission) {
            locationPermanentlyDenied = false
            onRefreshLiveWeather()
        } else {
            val activity = context.findHostActivity()
            if (activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            ) {
                locationPermanentlyDenied = true
            }
        }
    }

    fun requestLocationOrOpenSettings() {
        if (locationPermanentlyDenied) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    val effectiveWeather = when (settings.weatherEffectMode) {
        WeatherEffectMode.AUTO_LOCATION -> uiState.liveWeather.condition
        else -> settings.weatherEffectMode
    }

    val previewSolarState = remember(
        settings.enableSolarAtmosphere,
        previewHourOverride,
        previewSeasonOverride,
    ) {
        val hasManualOverride = previewHourOverride != null || previewSeasonOverride != null
        if (!settings.enableSolarAtmosphere && !hasManualOverride) {
            null
        } else if (!hasManualOverride) {
            SolarAtmosphereEngine.evaluate()
        } else {
            val nowCal = Calendar.getInstance()
            val realHour = nowCal.get(Calendar.HOUR_OF_DAY) + nowCal.get(Calendar.MINUTE) / 60f
            val realDay = nowCal.get(Calendar.DAY_OF_YEAR)
            val dayOfYear = previewSeasonOverride?.let(::seasonRepresentativeDay) ?: realDay
            val hour = previewHourOverride ?: realHour
            SolarAtmosphereEngine.evaluate(overrideHour = hour, overrideDayOfYear = dayOfYear)
        }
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
                        val tabInteraction = rememberExpressiveInteractionSource()
                        val tabShape = rememberExpressiveShape(
                            interactionSource = tabInteraction,
                            selected = selected,
                            restingRadius = 18.dp,
                            selectedRadius = 13.dp,
                            pressedRadius = 10.dp,
                        )
                        FilterChip(
                            selected = selected,
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
                            },
                            interactionSource = tabInteraction,
                            shape = tabShape,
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
                            colors = glassFilterChipColors(),
                            border = glassFilterChipBorder(selected = selected),
                            modifier = Modifier
                                .expressiveBounce(tabInteraction, pressedScale = 0.94f)
                                .testTag("appearance_tab_${tab.name.lowercase()}"),
                        )
                    }
                }

                // 2. Sticky Dedicated Live Preview Card (single active GPU surface - zero double-shader contention on tab switch!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .tourAnchor("appearance_content_card"),
                ) {
                    when (activeTab) {
                        AppearanceTab.BACKDROP_LIGHT -> BackdropLightPreviewCard(
                            gradientStyle = settings.backgroundGradientStyle,
                            solarEnabled = settings.enableSolarAtmosphere,
                            solarState = previewSolarState,
                            solarIntensity = settings.solarAtmosphereIntensity,
                            previewHourOverride = previewHourOverride,
                            previewSeasonOverride = previewSeasonOverride,
                            onResetAuto = {
                                hapticEngine.performSegmentTick(view)
                                previewHourOverride = null
                                previewSeasonOverride = null
                            },
                            onSelectHourOverride = {
                                hapticEngine.performSegmentTick(view)
                                previewHourOverride = if (previewHourOverride == it) null else it
                            },
                            onSelectSeasonOverride = {
                                hapticEngine.performSegmentTick(view)
                                previewSeasonOverride = if (previewSeasonOverride == it) null else it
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

                        AppearanceTab.WEATHER -> WeatherPreviewCard(
                            gradientStyle = settings.backgroundGradientStyle,
                            solarState = previewSolarState,
                            solarIntensity = settings.solarAtmosphereIntensity,
                            effectiveWeather = effectiveWeather,
                            intensity = settings.weatherIntensity,
                            windStrength = settings.weatherWindStrength,
                            fogDepth = settings.weatherFogDepth,
                            liveWeatherLabel = if (settings.weatherEffectMode == WeatherEffectMode.AUTO_LOCATION) {
                                buildString {
                                    append(uiState.liveWeather.locationLabel)
                                    uiState.liveWeather.temperatureC?.let { append(" • %.1f°C".format(it)) }
                                    if (uiState.liveWeather.sourceName.isNotBlank()) {
                                        append(" • ${uiState.liveWeather.sourceName}")
                                    }
                                }
                            } else {
                                null
                            },
                            enableHaptics = settings.enableHaptics && settings.enableWeatherHaptics,
                            hapticEngine = hapticEngine,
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
                                                colors = glassFilterChipColors(),
                                                border = glassFilterChipBorder(selected = isSelected),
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
                                                colors = glassFilterChipColors(),
                                                border = glassFilterChipBorder(selected = isSelected),
                                                modifier = Modifier.testTag("theme_chip_${mode.name}"),
                                            )
                                        }
                                    }

                                    SettingsDivider()

                                    Text(
                                        text = tr("Стиль фонового градиента (симметричный)", "Background gradient style (symmetric)"),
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
                                                colors = glassFilterChipColors(),
                                                border = glassFilterChipBorder(selected = isSelected),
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
                                                "Работает на любом смартфоне Android (не только Pixel). «Системная» берёт цвета обоев на Android 12+, а остальные палитры доступны всегда.",
                                                "Works on any Android phone (not just Pixel). System uses Android 12+ wallpaper colors; curated palettes work on all devices.",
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
                                                val swatchInteraction = rememberExpressiveInteractionSource()
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier
                                                        .width(68.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .clickable(
                                                            interactionSource = swatchInteraction,
                                                            indication = null,
                                                        ) {
                                                            hapticEngine.performSegmentTick(view)
                                                            onSelectMaterialPalette(palette)
                                                        }
                                                        .expressiveBounce(swatchInteraction, pressedScale = 0.92f)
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

                            item(key = "app_glass_design") {
                                AppearanceSectionCard(
                                    title = tr("Стекло", "Glass"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val crossWindowBlurSupported = rememberIsCrossWindowBlurEnabled()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("Полупрозрачное стекло", "Frosted glass"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Матовые карточки с размытием фона (Android 12+) и автоматическим повышением контраста в режиме энергосбережения",
                                                        "Frosted cards with background blur (Android 12+) and automatic contrast fallback in battery saver",
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Switch(
                                                checked = settings.enableGlassDesign,
                                                onCheckedChange = { enabled ->
                                                    hapticEngine.performToggle(view, enabled)
                                                    onToggleGlassDesign(enabled)
                                                },
                                                modifier = Modifier.testTag("appearance_glass_toggle"),
                                            )
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (crossWindowBlurSupported) {
                                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                        ) {
                                            Text(
                                                text = if (crossWindowBlurSupported) {
                                                    tr(
                                                        "Аппаратное размытие окон (Cross-Window Blur): поддерживается и активно",
                                                        "Hardware Cross-Window Blur: supported and active",
                                                    )
                                                } else {
                                                    tr(
                                                        "Аппаратное размытие окон выключено системой — используется тональный фоллбек Material 3",
                                                        "System window blur unavailable — using Material 3 tonal opacity fallback",
                                                    )
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (crossWindowBlurSupported) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }

                                        val previewGlassConfig = remember(
                                            settings.enableGlassDesign,
                                            settings.glassMaterialStyle,
                                            settings.glassTiltSpecular,
                                            settings.glassBlurStrength,
                                            settings.glassTintOpacity,
                                            settings.glassBorderHighlight,
                                        ) {
                                            GlassDesignConfig(
                                                enabled = settings.enableGlassDesign,
                                                style = settings.glassMaterialStyle,
                                                tiltSpecular = settings.glassTiltSpecular,
                                                blurStrength = settings.glassBlurStrength,
                                                tintOpacity = settings.glassTintOpacity,
                                                borderHighlight = settings.glassBorderHighlight,
                                                refractionShader = false,
                                            )
                                        }
                                        val primaryOrb = MaterialTheme.colorScheme.primary
                                        val tertiaryOrb = MaterialTheme.colorScheme.tertiary
                                        val secondaryOrb = Color(0xFFFBBC05)
                                        // Multi-tier Glass architecture showcase using official Compose Modifier.blur
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(166.dp)
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .glassBackdropBlur(
                                                        blurStrength = if (settings.enableGlassDesign) settings.glassBlurStrength.coerceAtLeast(0.45f) else 0.0f,
                                                        cornerRadius = 20.dp,
                                                    )
                                                    .drawWithCache {
                                                        val b1 = Brush.radialGradient(
                                                            colors = listOf(primaryOrb.copy(alpha = 0.78f), Color.Transparent),
                                                            center = Offset(size.width * 0.18f, size.height * 0.24f),
                                                            radius = size.width * 0.48f,
                                                        )
                                                        val b2 = Brush.radialGradient(
                                                            colors = listOf(tertiaryOrb.copy(alpha = 0.68f), Color.Transparent),
                                                            center = Offset(size.width * 0.82f, size.height * 0.78f),
                                                            radius = size.width * 0.48f,
                                                        )
                                                        val b3 = Brush.radialGradient(
                                                            colors = listOf(secondaryOrb.copy(alpha = 0.44f), Color.Transparent),
                                                            center = Offset(size.width * 0.56f, size.height * 0.14f),
                                                            radius = size.width * 0.36f,
                                                        )
                                                        onDrawBehind {
                                                            drawRect(b1)
                                                            drawRect(b2)
                                                            drawRect(b3)
                                                        }
                                                    },
                                            )
                                            CompositionLocalProvider(LocalGlassDesign provides previewGlassConfig) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth(0.92f)
                                                        .padding(vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                                ) {
                                                    // 1. Cut-Glass Hero Slab (top optical shelf + dual caustics)
                                                    Surface(
                                                        shape = RoundedCornerShape(18.dp),
                                                        color = glassContainerColor(
                                                            MaterialTheme.colorScheme.surfaceContainerLow,
                                                            tier = GlassTier.HERO,
                                                        ),
                                                        border = glassBorderStroke(tier = GlassTier.HERO),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .glassSurfaceEffect(
                                                                cornerRadius = 18.dp,
                                                                config = previewGlassConfig,
                                                                tier = GlassTier.HERO,
                                                                variantSeed = 0,
                                                            ),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.AutoAwesome,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(19.dp),
                                                            )
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = if (settings.enableGlassDesign) {
                                                                        tr(
                                                                            "Стекло · ${settings.glassMaterialStyle.titleRu}",
                                                                            "Glass · ${settings.glassMaterialStyle.titleEn}",
                                                                        )
                                                                    } else {
                                                                        tr("Обычный Material 3", "Standard Material 3")
                                                                    },
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                )
                                                                Text(
                                                                    text = tr(
                                                                        settings.glassMaterialStyle.subtitleRu,
                                                                        settings.glassMaterialStyle.subtitleEn,
                                                                    ),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                        }
                                                    }
                                                    // 2. Pill & Tile preview
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = glassContainerColor(
                                                                MaterialTheme.colorScheme.surfaceContainer,
                                                                tier = GlassTier.PILL,
                                                            ),
                                                            border = glassBorderStroke(tier = GlassTier.PILL),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .glassSurfaceEffect(
                                                                    cornerRadius = 999.dp,
                                                                    config = previewGlassConfig,
                                                                    tier = GlassTier.PILL,
                                                                    variantSeed = 1,
                                                                ),
                                                        ) {
                                                            Text(
                                                                text = tr("Кнопка", "Pill"),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                            )
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = glassContainerColor(
                                                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                                                tier = GlassTier.ELEVATED,
                                                            ),
                                                            border = glassBorderStroke(tier = GlassTier.ELEVATED),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .glassSurfaceEffect(
                                                                    cornerRadius = 14.dp,
                                                                    config = previewGlassConfig,
                                                                    tier = GlassTier.ELEVATED,
                                                                    variantSeed = 2,
                                                                ),
                                                        ) {
                                                            Text(
                                                                text = tr("Плитка", "Tile"),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                            )
                                                        }
                                                    }
                                                    // 3. Recessed Slider preview
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = glassContainerColor(
                                                            MaterialTheme.colorScheme.surfaceContainerHigh,
                                                            tier = GlassTier.SLIDER,
                                                        ),
                                                        border = glassBorderStroke(tier = GlassTier.SLIDER),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .glassSurfaceEffect(
                                                                cornerRadius = 999.dp,
                                                                config = previewGlassConfig,
                                                                tier = GlassTier.SLIDER,
                                                                variantSeed = 3,
                                                            ),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(18.dp)
                                                                    .clip(CircleShape)
                                                                    .background(MaterialTheme.colorScheme.primary),
                                                            )
                                                            Text(
                                                                text = tr("Полоса слайдера", "Slider track"),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        AnimatedVisibility(visible = settings.enableGlassDesign) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                SettingsDivider()
                                                Text(
                                                    text = tr("Оттенок и фактура стекла", "Glass surface finish"),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    GlassMaterialStyle.entries.forEach { style ->
                                                        val isSelected = settings.glassMaterialStyle == style
                                                        val chipInteraction = rememberExpressiveInteractionSource()
                                                        val chipShape = rememberExpressiveShape(
                                                            interactionSource = chipInteraction,
                                                            selected = isSelected,
                                                            restingRadius = 16.dp,
                                                            selectedRadius = 12.dp,
                                                            pressedRadius = 9.dp,
                                                        )
                                                        FilterChip(
                                                            selected = isSelected,
                                                            onClick = {
                                                                hapticEngine.performSegmentTick(view)
                                                                onSelectGlassMaterialStyle(style)
                                                            },
                                                            interactionSource = chipInteraction,
                                                            shape = chipShape,
                                                            label = {
                                                                Text(tr(style.titleRu, style.titleEn))
                                                            },
                                                            colors = glassFilterChipColors(),
                                                            border = glassFilterChipBorder(selected = isSelected),
                                                            modifier = Modifier
                                                                .expressiveBounce(chipInteraction, pressedScale = 0.94f)
                                                                .testTag("glass_material_${style.name.lowercase()}"),
                                                        )
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = tr("Живой блик при наклоне", "Live tilt specular"),
                                                            style = MaterialTheme.typography.titleSmall,
                                                        )
                                                        Text(
                                                            text = tr(
                                                                "Дополнительный блик от датчика наклона (выключен по умолчанию для экономии заряда)",
                                                                "Optional highlight from tilt sensor (off by default to save battery)",
                                                            ),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Switch(
                                                        checked = settings.glassTiltSpecular,
                                                        onCheckedChange = { enabled ->
                                                            hapticEngine.performToggle(view, enabled)
                                                            onToggleGlassTiltSpecular(enabled)
                                                        },
                                                        modifier = Modifier.testTag("appearance_glass_tilt_switch"),
                                                    )
                                                }

                                                CompactSettingsSliderRow(
                                                    label = tr("Плотность стекла", "Glass density"),
                                                    formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                    value = settings.glassTintOpacity,
                                                    valueRange = 0.10f..0.90f,
                                                    onValueCommit = onUpdateGlassTint,
                                                )
                                                CompactSettingsSliderRow(
                                                    label = tr("Контур граней", "Border highlight"),
                                                    formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                    value = settings.glassBorderHighlight,
                                                    valueRange = 0.0f..1.0f,
                                                    onValueCommit = onUpdateGlassBorder,
                                                )
                                                CompactSettingsSliderRow(
                                                    label = tr("Размытие подложки окон", "Backdrop sheet blur"),
                                                    formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                    value = settings.glassBlurStrength,
                                                    valueRange = 0.0f..1.0f,
                                                    onValueCommit = onUpdateGlassBlur,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "app_bottom_glow") {
                                val glowEnabled = settings.glowBarMode != GlowBarMode.OFF
                                AppearanceSectionCard(
                                    title = tr("Живое нижнее свечение", "Living bottom glow"),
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
                                                    text = tr("Мягкое нижнее свечение", "Soft bottom ambient glow"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = tr(
                                                        "Рассеянный мягкий свет у нижнего края экрана (как на экране знакомства) с плавной реакцией на действия.",
                                                        "Soft diffused ambient light along the bottom edge (matching the welcome screen) with gentle action blooms.",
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
                                                .height(96.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                                .clickable(enabled = glowEnabled) {
                                                    hapticEngine.performSegmentTick(view)
                                                    previewGlowCtrl.triggerSubtlePulse(originX = 0.5f, isConnect = true, strength = 1.15f)
                                                    globalGlowCtrl?.triggerSubtlePulse(originX = 0.5f, isConnect = true, strength = 1.10f)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (glowEnabled) {
                                                com.example.core.ui.effects.BottomAuroraGlow(
                                                    intensity = settings.glowBarIntensity.coerceIn(0.20f, 1.0f),
                                                    reactToVpn = settings.glowBarReactToVpn,
                                                    connectionState = uiState.connectionState,
                                                    waterWaveController = previewGlowCtrl,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .height(92.dp),
                                                )
                                            }
                                            Text(
                                                text = if (glowEnabled) {
                                                    tr("Мягкое свечение активно • нажмите для проверки", "Soft glow active • tap to test pulse")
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
                                                value = settings.glowBarIntensity,
                                                valueRange = 0.20f..1.0f,
                                                onValueCommit = onUpdateGlowBarIntensity,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = tr("Цвет флага и статуса VPN", "Country flag & VPN status tint"),
                                                        style = MaterialTheme.typography.titleSmall,
                                                    )
                                                    Text(
                                                        text = tr(
                                                            "Подставляет цвета флага активной страны при подключении и меняет оттенок при ожидании сети или ошибке",
                                                            "Uses the connected country's flag palette and shifts hue when waiting for network or on error",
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

                            item(key = "app_solar_light") {
                            AppearanceSectionCard(title = tr("Адаптивный свет (время суток)", "Circadian ambient light")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(tr("Свет от времени суток", "Time-of-day ambient light"), style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = tr(
                                                    "Подстройка тона фона по времени суток: нейтральный днём и тёплое приглушение вечером (выкл. по умолчанию)",
                                                    "Adjusts backdrop tone by time of day: neutral by day and warm dimming at night (off by default)",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.enableSolarAtmosphere,
                                            onCheckedChange = {
                                                hapticEngine.performToggle(view, it)
                                                onToggleSolarAtmosphere(it)
                                            },
                                            modifier = Modifier.testTag("appearance_solar_master_switch"),
                                        )
                                    }

                                    AnimatedVisibility(visible = settings.enableSolarAtmosphere) {
                                        CompactSettingsSliderRow(
                                            label = tr("Интенсивность света", "Lighting intensity"),
                                            formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                            value = settings.solarAtmosphereIntensity,
                                            valueRange = 0.25f..2.0f,
                                            onValueCommit = onUpdateSolarAtmosphereIntensity,
                                        )
                                    }

                                    Text(
                                        text = tr(
                                            "Работает полностью локально по системным часам устройства - без геолокации, сети и лишней нагрузки на батарею.",
                                            "Computed 100% locally from device clock - zero location access, network traffic, or battery overhead.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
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

                        AppearanceTab.WEATHER -> {
                            item(key = "app_weather_material_banner") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.56f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("weather_material_info_banner"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(20.dp),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = tr("Погода и свет времени суток (по желанию)", "Weather & lighting (optional)"),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                            Text(
                                                text = tr(
                                                    "Фоновые градиенты погоды выключены по умолчанию. Режим «Авто» — единственное место, где по желанию можно разрешить примерную геолокацию; любой режим выбирается вручную.",
                                                    "Background weather gradients are off by default. Auto mode is the only optional place that may request approximate location; any preset can be picked manually.",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f),
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "app_weather_effects") {
                            var lastChosenWeather by remember {
                                mutableStateOf(
                                    settings.weatherEffectMode.takeIf { it != WeatherEffectMode.OFF }
                                        ?: WeatherEffectMode.RAIN,
                                )
                            }
                            LaunchedEffect(settings.weatherEffectMode) {
                                if (settings.weatherEffectMode != WeatherEffectMode.OFF) {
                                    lastChosenWeather = settings.weatherEffectMode
                                }
                            }
                            val isWeatherOn = settings.weatherEffectMode != WeatherEffectMode.OFF

                            AppearanceSectionCard(title = tr("Погода и свет времени суток", "Weather & time-of-day lighting")) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    // Master Weather ON/OFF Switch
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr("Атмосфера и погода", "Weather atmosphere"),
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = if (isWeatherOn) {
                                                    tr(
                                                        "Активно: ${settings.weatherEffectMode.localizedShortTitle()}",
                                                        "Active: ${settings.weatherEffectMode.localizedShortTitle()}",
                                                    )
                                                } else {
                                                    tr(
                                                        "Выключено по умолчанию — фоновые эффекты погоды и освещения",
                                                        "Off by default — background weather and lighting effects",
                                                    )
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Switch(
                                            checked = isWeatherOn,
                                            onCheckedChange = { enabled ->
                                                hapticEngine.performToggle(view, enabled)
                                                if (enabled) {
                                                    val target = lastChosenWeather.takeIf { it != WeatherEffectMode.OFF }
                                                        ?: WeatherEffectMode.RAIN
                                                    onSelectWeatherEffectMode(target)
                                                } else {
                                                    onSelectWeatherEffectMode(WeatherEffectMode.OFF)
                                                }
                                            },
                                            modifier = Modifier.testTag("weather_master_switch"),
                                        )
                                    }

                                    SettingsDivider()

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        WeatherEffectMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = settings.weatherEffectMode == mode,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    onSelectWeatherEffectMode(mode)
                                                    if (mode == WeatherEffectMode.AUTO_LOCATION && !hasLocationPermission) {
                                                        requestLocationOrOpenSettings()
                                                    }
                                                },
                                                label = { Text(mode.localizedShortTitle()) },
                                            )
                                        }
                                    }

                                    if (settings.weatherEffectMode == WeatherEffectMode.AUTO_LOCATION) {
                                        val hasLoc = hasLocationPermission
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = if (!hasLoc) {
                                                    tr(
                                                        "Разрешите геолокацию устройства - погода определяется по координатам, а не по IP VPN.",
                                                        "Allow device location - weather uses real coordinates instead of VPN IP.",
                                                    )
                                                } else {
                                                    buildString {
                                                        append(uiState.liveWeather.locationLabel)
                                                        uiState.liveWeather.temperatureC?.let { append(" • %.1f°C".format(it)) }
                                                        if (uiState.liveWeather.sourceName.isNotBlank()) {
                                                            append(" • ${uiState.liveWeather.sourceName}")
                                                        }
                                                    }
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (!hasLoc) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            hapticEngine.performSegmentTick(view)
                                                            requestLocationOrOpenSettings()
                                                        },
                                                    ) {
                                                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text(
                                                            if (locationPermanentlyDenied) {
                                                                tr("Открыть настройки", "Open settings")
                                                            } else {
                                                                tr("Разрешить геолокацию", "Allow location")
                                                            },
                                                        )
                                                    }
                                                }
                                                FilledTonalButton(
                                                    onClick = {
                                                        hapticEngine.performSegmentTick(view)
                                                        if (!hasLoc) {
                                                            requestLocationOrOpenSettings()
                                                        } else {
                                                            onRefreshLiveWeather()
                                                        }
                                                    },
                                                ) {
                                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(tr("Обновить погоду", "Refresh weather"))
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        text = settings.weatherEffectMode.localizedSubtitle(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )

                                    AnimatedVisibility(visible = settings.weatherEffectMode != WeatherEffectMode.OFF) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SettingsDivider()
                                            CompactSettingsSliderRow(
                                                label = tr("Интенсивность эффекта", "Effect intensity"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.weatherIntensity,
                                                valueRange = 0.25f..1.5f,
                                                onValueCommit = onUpdateWeatherIntensity,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Сила ветра и дрейфа", "Wind & drift strength"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.weatherWindStrength,
                                                valueRange = 0.0f..1.5f,
                                                onValueCommit = onUpdateWeatherWindStrength,
                                            )
                                            CompactSettingsSliderRow(
                                                label = tr("Глубина 3D-тумана и облаков", "3D fog & cloud depth"),
                                                formatValue = { v -> "${(v * 100).roundToInt()}%" },
                                                value = settings.weatherFogDepth,
                                                valueRange = 0.25f..1.5f,
                                                onValueCommit = onUpdateWeatherFogDepth,
                                            )
                                            Text(
                                                text = tr(
                                                    "Ползунки ветра и 3D-тумана естественно комбинируются с дождём, снегом, грозой и градом",
                                                    "Wind and 3D fog sliders organically combine with rain, snow, storm, and hail",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(tr("Тактильные капли, град и гром", "Rain, hail & thunder haptics"), style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        text = tr("Точный микроимпульс в момент удара капли/градины и раскатов грома", "Micro-pulses synced with droplet impacts and thunder"),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Switch(
                                                    checked = settings.enableWeatherHaptics,
                                                    onCheckedChange = {
                                                        hapticEngine.performToggle(view, it)
                                                        onToggleWeatherHaptics(it)
                                                    },
                                                )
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

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
