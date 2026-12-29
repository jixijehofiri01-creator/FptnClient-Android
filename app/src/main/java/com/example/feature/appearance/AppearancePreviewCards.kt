package com.example.feature.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.core.ui.effects.BottomAuroraGlow
import com.example.core.ui.effects.CrackedErrorGlassBackdrop
import com.example.core.ui.effects.OvalFrostedEdgeBrushCache
import com.example.core.ui.flags.CinematicFlagHeroBackdrop
import com.example.core.ui.flags.FlagPreviewMode
import com.example.core.ui.flags.FlagTransitionPreviewEvent
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.CountryFlagResolver
import com.example.domain.model.FptnServer
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnSettings
import com.example.feature.home.MinimalistShieldHero
import kotlinx.coroutines.delay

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

private val GlowPreviewCountries = listOf(
    "DE" to "DE",
    "NL" to "NL",
    "FI" to "FI",
    "SE" to "SE",
    "US" to "US",
    "GB" to "GB",
    "JP" to "JP",
    "UA" to "UA",
)

@Composable
internal fun BackdropLightPreviewCard(
    gradientStyle: BackgroundGradientStyle,
    glowEnabled: Boolean,
    glowIntensity: Float,
    glowReactToVpn: Boolean,
    previewCountryCode: String,
    onSelectPreviewCountry: (String) -> Unit,
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val showGradientUnderlay = gradientStyle != BackgroundGradientStyle.MINIMAL_CLEAN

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
                    .symmetricGradientBackdrop(
                        gradientStyle = gradientStyle,
                        accent = accent,
                        secondary = secondary,
                        bgColor = bgColor,
                        enabled = showGradientUnderlay,
                    ),
            ) {
                if (glowEnabled) {
                    BottomAuroraGlow(
                        intensity = glowIntensity.coerceIn(0.10f, 1.0f),
                        reactToVpn = glowReactToVpn,
                        overrideCountryCode = if (glowReactToVpn) previewCountryCode else null,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(92.dp),
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = when {
                            !glowEnabled -> tr("СВЕТ ВЫКЛ", "GLOW OFF")
                            glowReactToVpn -> "${tr("ФЛАГ", "FLAG")} $previewCountryCode"
                            else -> tr("ТЕМА M3", "M3 THEME")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (glowEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                val bottomFadeBrush = remember(bgColor) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            bgColor.copy(alpha = 0.72f),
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
                            text = if (glowEnabled && glowReactToVpn) {
                                tr(
                                    "Подсветка мягко подстраивается под цвета флага подключённой страны",
                                    "Bottom glow softly adapts to the connected server's country flag",
                                )
                            } else if (glowEnabled) {
                                tr(
                                    "Деликатная нижняя подсветка в тонах темы Material 3",
                                    "Subtle bottom edge glow in Material 3 theme tones",
                                )
                            } else {
                                tr(
                                    "Чистый фон без нижней подсветки",
                                    "Clean backdrop with bottom glow disabled",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (glowEnabled && glowReactToVpn) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(GlowPreviewCountries, key = { "glow_flag_${it.first}" }) { (code, label) ->
                        FilterChip(
                            selected = previewCountryCode == code,
                            onClick = { onSelectPreviewCountry(code) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("glow_preview_flag_${code.lowercase()}"),
                        )
                    }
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

    val demoErrorText = tr("Демонстрация ошибки подключения", "Connection error preview")
    var previewShieldOverride by remember { mutableStateOf<VpnConnectionState?>(null) }
    LaunchedEffect(previewEvent?.id) {
        val ev = previewEvent ?: return@LaunchedEffect
        when (ev.mode) {
            FlagPreviewMode.ERROR_FROST -> {
                previewShieldOverride = VpnConnectionState.Error(message = demoErrorText)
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
