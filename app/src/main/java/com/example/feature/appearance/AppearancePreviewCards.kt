package com.example.feature.appearance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.effects.CrackedErrorGlassBackdrop
import com.example.core.ui.effects.OvalFrostedEdgeBrushCache
import com.example.core.ui.effects.SolarAtmosphereBackdrop
import com.example.core.ui.flags.CinematicFlagHeroBackdrop
import com.example.core.ui.flags.FlagPreviewMode
import com.example.core.ui.flags.FlagTransitionPreviewEvent
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.domain.atmosphere.Season
import com.example.domain.atmosphere.SolarAtmosphereState
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.CountryFlagResolver
import com.example.domain.model.FptnServer
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnSettings
import com.example.domain.model.WeatherEffectMode
import com.example.feature.home.MinimalistShieldHero
import com.example.feature.home.WeatherAtmosphereOverlay
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal enum class ShieldPreviewStatus(val labelRu: String, val labelEn: String) {
    DISCONNECTED("Откл", "Off"),
    CONNECTING("Подкл.", "Connect"),
    SWITCHING("Смена", "Switch"),
    RECONNECTING("Повтор", "Retry"),
    CONNECTED("Защищено", "Protected"),
    ERROR("Ошибка", "Error"),
}

internal val PreviewFlagChoices = listOf(
    "RU" to "РФ",
    "DE" to "DE",
    "ES" to "ES",
    "US" to "US",
    "JP" to "JP",
    CountryFlagResolver.CODE_PIRATE to "Пират",
)

internal fun Modifier.symmetricGradientBackdrop(
    gradientStyle: BackgroundGradientStyle,
    accent: Color,
    secondary: Color,
    bgColor: Color,
    enabled: Boolean = true,
): Modifier = this
    .background(bgColor)
    .drawWithCache {
        val ovalCache = OvalFrostedEdgeBrushCache()
        if (enabled && gradientStyle != BackgroundGradientStyle.MINIMAL_CLEAN) {
            val (topColor, sideColor, accentColor) = when (gradientStyle) {
                BackgroundGradientStyle.MINIMAL_CLEAN -> Triple(Color.Transparent, Color.Transparent, Color.Transparent)
                BackgroundGradientStyle.GLASS_AURORA -> Triple(accent, secondary, accent)
                BackgroundGradientStyle.DEEP_COSMOS -> Triple(Color(0xFF1D2B64), Color(0xFF2B3E8C), accent)
                BackgroundGradientStyle.EMERALD_PULSE -> Triple(Color(0xFF00897B), Color(0xFF26A69A), Color(0xFF4DB6AC))
                BackgroundGradientStyle.SUNSET_GLOW -> Triple(Color(0xFFD84315), Color(0xFF8E24AA), Color(0xFFFF7043))
            }
            ovalCache.ensureUpdated(
                width = size.width,
                height = size.height,
                topColor = topColor,
                sideColor = sideColor,
                accentColor = accentColor,
                strength = 0.92f,
            )
        }
        onDrawBehind {
            if (enabled && gradientStyle != BackgroundGradientStyle.MINIMAL_CLEAN) {
                ovalCache.drawInto(this)
            }
        }
    }

@Composable
internal fun BackdropLightPreviewCard(
    gradientStyle: BackgroundGradientStyle,
    solarEnabled: Boolean,
    solarState: SolarAtmosphereState?,
    solarIntensity: Float,
    previewHourOverride: Float?,
    previewSeasonOverride: Season?,
    onResetAuto: () -> Unit,
    onSelectHourOverride: (Float) -> Unit,
    onSelectSeasonOverride: (Season) -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val isAutoMode = previewHourOverride == null && previewSeasonOverride == null
    val showGradientUnderlay = gradientStyle != BackgroundGradientStyle.MINIMAL_CLEAN &&
        (solarState == null || isAutoMode)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .symmetricGradientBackdrop(
                        gradientStyle = gradientStyle,
                        accent = accent,
                        secondary = secondary,
                        bgColor = bgColor,
                        enabled = showGradientUnderlay,
                    ),
            ) {
                if (solarState != null) {
                    val previewSolarAlpha = (0.42f + solarIntensity.coerceIn(0.25f, 2.0f) * 0.22f).coerceIn(0.36f, 0.78f)
                    val solarVerticalBrush = remember(solarState, previewSolarAlpha) {
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to solarState.skyTopColor.copy(alpha = previewSolarAlpha * 0.42f),
                                0.48f to solarState.skyMidColor.copy(alpha = previewSolarAlpha * 0.24f),
                                0.86f to solarState.ambientGlowColor.copy(alpha = previewSolarAlpha * 0.08f),
                                1.00f to Color.Transparent,
                            ),
                        )
                    }
                    val solarHorizontalBrush = remember(solarState, previewSolarAlpha) {
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to solarState.skyMidColor.copy(alpha = previewSolarAlpha * 0.16f),
                                0.50f to solarState.ambientGlowColor.copy(alpha = previewSolarAlpha * 0.22f),
                                1.00f to solarState.skyTopColor.copy(alpha = previewSolarAlpha * 0.18f),
                            ),
                        )
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (size.width > 2f && size.height > 2f) {
                            drawRect(brush = solarVerticalBrush)
                            drawRect(brush = solarHorizontalBrush)
                        }
                    }
                    SolarAtmosphereBackdrop(
                        solarState = solarState,
                        intensity = (solarIntensity * 1.15f).coerceIn(0.45f, 1.8f),
                        animate = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Mode badge (Auto / Live Preview / Off Preview) in top-right corner
                if (solarState != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp),
                    ) {
                        Text(
                            text = when {
                                !solarEnabled -> tr("ТЕСТ (СВЕТ ВЫКЛ)", "PREVIEW (OFF)")
                                isAutoMode -> tr("АВТО", "AUTO")
                                else -> tr("ТЕСТ", "PREVIEW")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAutoMode && solarEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                val bottomFadeBrush = remember(bgColor) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            bgColor.copy(alpha = 0.84f),
                        ),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .background(bottomFadeBrush)
                        .padding(12.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = gradientStyle.localizedTitle(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = solarState?.let {
                                val modePrefix = when {
                                    !solarEnabled -> tr("Тест", "Preview")
                                    isAutoMode -> tr("Авто", "Auto")
                                    else -> tr("Предпросмотр", "Preview")
                                }
                                "$modePrefix • ${it.phase.localizedTitle()} • ${it.season.localizedTitle()}"
                            } ?: tr("Циркадный свет выключен • показан стиль фона", "Solar lighting off • showing backdrop style"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Mutually exclusive Auto vs manual Time/Season tester chips
            val autoLabel = tr("Авто", "Auto")
            val dawnLabel = tr("Рассвет", "Dawn")
            val dayLabel = tr("День", "Day")
            val duskLabel = tr("Закат", "Dusk")
            val nightLabel = tr("Ночь", "Night")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "solar_auto") {
                    FilterChip(
                        selected = isAutoMode,
                        onClick = onResetAuto,
                        label = { Text(autoLabel, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("solar_preview_auto_chip"),
                    )
                }
                val times = listOf(
                    6.2f to dawnLabel,
                    13.0f to dayLabel,
                    19.4f to duskLabel,
                    23.2f to nightLabel,
                )
                items(times, key = { "hour_${it.first}" }) { (hour, label) ->
                    FilterChip(
                        selected = previewHourOverride == hour,
                        onClick = { onSelectHourOverride(hour) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
                items(Season.entries, key = { "season_${it.name}" }) { season ->
                    FilterChip(
                        selected = previewSeasonOverride == season,
                        onClick = { onSelectSeasonOverride(season) },
                        label = { Text(season.localizedTitle(), style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun FlagMatrixPreviewCard(
    gradientStyle: BackgroundGradientStyle,
    flagCode: String,
    settings: VpnSettings,
    availableServerCountryCodes: Set<String>,
    hapticEngine: HapticEngine,
    previewEvent: FlagTransitionPreviewEvent?,
    onSelectFlagCode: (String) -> Unit,
    onTriggerPreview: (FlagPreviewMode, String?) -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary

    val view = LocalView.current
    val demoConnected = remember(flagCode) {
        VpnConnectionState.Connected(
            server = FptnServer(id = 1L, name = flagCode, host = "demo", port = 443, md5Fingerprint = "demo"),
            isRootMode = false,
            assignedIp = "10.10.0.1",
            dnsServer = "1.1.1.1",
            connectedAtMillis = System.currentTimeMillis(),
        )
    }

    val previewErrorMessage = tr("Демонстрация ошибки подключения", "Connection error preview")
    var previewShieldOverride by remember { mutableStateOf<VpnConnectionState?>(null) }
    LaunchedEffect(previewEvent?.id) {
        val ev = previewEvent ?: return@LaunchedEffect
        when (ev.mode) {
            FlagPreviewMode.ERROR_FROST -> {
                previewShieldOverride = VpnConnectionState.Error(message = previewErrorMessage)
                hapticEngine.onConnectionError(view)
                delay(1850L)
                previewShieldOverride = null
            }
            FlagPreviewMode.DISCONNECT -> {
                previewShieldOverride = VpnConnectionState.Disconnected
                delay(1450L)
                previewShieldOverride = null
            }
            else -> {
                previewShieldOverride = null
            }
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .symmetricGradientBackdrop(gradientStyle, accent, secondary, bgColor),
                contentAlignment = Alignment.Center,
            ) {
                CinematicFlagHeroBackdrop(
                    connectionState = previewShieldOverride ?: demoConnected,
                    fallbackCountryCode = flagCode,
                    enabled = settings.enableFlagBackdrop,
                    matrixTransitionEnabled = settings.enableFlagMatrixTransition,
                    backdropScale = settings.flagBackdropScale,
                    dimAmount = settings.flagBackdropDim,
                    showCoatOfArms = settings.flagShowCoatOfArms,
                    physicsIntensity = settings.flagPhysicsIntensity,
                    hapticEngine = hapticEngine,
                    previewEvent = previewEvent,
                    matrixDirection = settings.flagMatrixDirection,
                    matrixAngleDegrees = settings.flagMatrixAngleDegrees,
                    matrixRandomAngle = settings.flagMatrixRandomAngle,
                    matrixSpeed = settings.flagMatrixSpeed,
                    matrixZoom = settings.flagMatrixZoom,
                    highlightAvailableServers = settings.flagMatrixHighlightServers,
                    availableServerCountryCodes = availableServerCountryCodes,
                    modifier = Modifier.fillMaxSize(),
                )
                MinimalistShieldHero(
                    connectionState = previewShieldOverride ?: demoConnected,
                    size = 92.dp,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    AssistChip(
                        onClick = { onTriggerPreview(FlagPreviewMode.MATRIX_SWITCH, null) },
                        label = {
                            Text(
                                stringResource(R.string.appearance_preview_matrix),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
                item {
                    AssistChip(
                        onClick = { onTriggerPreview(FlagPreviewMode.MYSTERY_SHATTER, CountryFlagResolver.CODE_PIRATE) },
                        label = {
                            Text(
                                stringResource(R.string.appearance_preview_pirate),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
                item {
                    AssistChip(
                        onClick = { onTriggerPreview(FlagPreviewMode.DISCONNECT, flagCode) },
                        label = {
                            Text(
                                stringResource(R.string.appearance_preview_disconnect),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
                item {
                    AssistChip(
                        onClick = { onTriggerPreview(FlagPreviewMode.ERROR_FROST, flagCode) },
                        label = {
                            Text(
                                stringResource(R.string.appearance_preview_error),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
                items(PreviewFlagChoices, key = { "flag_choice_${it.first}" }) { (code, label) ->
                    FilterChip(
                        selected = flagCode == code,
                        onClick = { onSelectFlagCode(code) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun WeatherPreviewCard(
    gradientStyle: BackgroundGradientStyle,
    solarState: SolarAtmosphereState?,
    solarIntensity: Float,
    effectiveWeather: WeatherEffectMode,
    intensity: Float,
    windStrength: Float,
    fogDepth: Float,
    liveWeatherLabel: String?,
    enableHaptics: Boolean,
    hapticEngine: HapticEngine,
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .symmetricGradientBackdrop(gradientStyle, accent, secondary, bgColor),
            ) {
                if (solarState != null) {
                    SolarAtmosphereBackdrop(
                        solarState = solarState,
                        intensity = solarIntensity,
                        animate = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (effectiveWeather != WeatherEffectMode.OFF && effectiveWeather != WeatherEffectMode.AUTO_LOCATION) {
                    WeatherAtmosphereOverlay(
                        mode = effectiveWeather,
                        intensity = intensity,
                        windStrength = windStrength,
                        fogDepth = fogDepth,
                        enableHaptics = enableHaptics,
                        onRaindropImpact = { strength, isDrizzle, isHeavy ->
                            hapticEngine.onRaindropImpact(strength, isDrizzle, isHeavy)
                        },
                        onThunderPulse = { hapticEngine.onDistantThunder() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "${effectiveWeather.localizedShortTitle()} • ${(intensity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!liveWeatherLabel.isNullOrBlank()) {
                    Text(
                        text = liveWeatherLabel,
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

@Composable
internal fun ShieldWavePreviewCard(
    gradientStyle: BackgroundGradientStyle,
    previewConnState: VpnConnectionState,
    previewShieldStatus: ShieldPreviewStatus,
    onSelectStatus: (ShieldPreviewStatus) -> Unit,
    onTestWave: (Boolean) -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .symmetricGradientBackdrop(gradientStyle, accent, secondary, bgColor),
                contentAlignment = Alignment.Center,
            ) {
                CrackedErrorGlassBackdrop(
                    isError = previewShieldStatus == ShieldPreviewStatus.ERROR,
                    isPreview = true,
                    centerYFraction = 0.50f,
                    modifier = Modifier.fillMaxSize(),
                )
                MinimalistShieldHero(
                    connectionState = previewConnState,
                    size = 116.dp,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    AssistChip(
                        onClick = { onTestWave(true) },
                        label = { Text(tr("Волна +", "Wave +"), style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = {
                            Icon(Icons.Rounded.WaterDrop, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                    )
                }
                item {
                    AssistChip(
                        onClick = { onTestWave(false) },
                        label = { Text(tr("Волна −", "Wave −"), style = MaterialTheme.typography.labelSmall) },
                    )
                }
                items(ShieldPreviewStatus.entries, key = { "shield_status_${it.name}" }) { st ->
                    FilterChip(
                        selected = previewShieldStatus == st,
                        onClick = { onSelectStatus(st) },
                        label = { Text(tr(st.labelRu, st.labelEn), style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}
