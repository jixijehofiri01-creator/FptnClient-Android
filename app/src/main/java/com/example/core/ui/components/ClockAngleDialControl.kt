package com.example.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.haptics.HapticEngine
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val COMPASS_PRESETS: List<Int> = listOf(0, 45, 90, 135, 180, 225, 270, 315)

/**
 * Pure Material Design 3 direction & angle selector replacing the legacy analog circle dial:
 * - Animated rotating directional vector badge + live degree readout + reset button.
 * - Clean 8-way tactile M3 directional pill grid (0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°).
 * - Smooth 0°..359° Material 3 slider for precise angles + Snap 15° toggle & fine -/+ nudge controls.
 */
@Composable
fun ClockAngleDialControl(
    angleDegrees: Float,
    snapToTicks: Boolean,
    enabled: Boolean,
    hapticEngine: HapticEngine,
    subtitleForAngle: (Int) -> String,
    onAngleChange: (Float) -> Unit,
    onToggleSnapToTicks: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    resetAngle: Float = 0f,
    snapStepDegrees: Int = 15,
    testTagPrefix: String = "flag_clock_dial",
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val externalAngle = normalizeClockAngle(angleDegrees)
    var draftAngle by remember { mutableFloatStateOf(externalAngle) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(externalAngle, isDragging) {
        if (!isDragging) {
            draftAngle = externalAngle
        }
    }

    val normalizedAngle = normalizeClockAngle(draftAngle)
    val displayDeg = normalizedAngle.roundToInt() % 360
    val animatedArrowRotation by animateFloatAsState(
        targetValue = normalizedAngle,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "directionArrowRotation",
    )

    fun commitAngle(raw: Float) {
        val norm = normalizeClockAngle(raw)
        val finalDeg = if (snapToTicks) {
            ((norm / snapStepDegrees).roundToInt() * snapStepDegrees).toFloat() % 360f
        } else {
            norm.roundToInt().toFloat() % 360f
        }
        draftAngle = finalDeg
        onAngleChange(finalDeg)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_canvas"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Live Direction Header Pill: Rotating M3 Navigation Icon + Degree Readout + Fine Controls
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = glassContainerColor(
                cs.surfaceContainerHigh.copy(alpha = if (enabled) 0.92f else 0.45f),
                tier = GlassTier.PILL,
            ),
            border = glassBorderStroke(tier = GlassTier.PILL)
                ?: BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer.copy(alpha = if (enabled) 1f else 0.45f),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Navigation,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { rotationZ = animatedArrowRotation },
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${displayDeg}°",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = cs.onSurface,
                        maxLines = 1,
                        modifier = Modifier.testTag("${testTagPrefix}_degrees_text"),
                    )
                    Text(
                        text = subtitleForAngle(displayDeg),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val step = if (snapToTicks) snapStepDegrees.toFloat() else 5f
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            commitAngle(normalizedAngle - step)
                        },
                        enabled = enabled,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("${testTagPrefix}_minus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = tr("Уменьшить угол", "Decrease angle"),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            draftAngle = normalizeClockAngle(resetAngle)
                            onAngleChange(draftAngle)
                        },
                        enabled = enabled,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("${testTagPrefix}_reset_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = tr("Сбросить угол", "Reset angle"),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            commitAngle(normalizedAngle + step)
                        },
                        enabled = enabled,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("${testTagPrefix}_plus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = tr("Увеличить угол", "Increase angle"),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // 2. Clean 8-Way Material 3 Tonal Direction Grid (2 rows of 4)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            COMPASS_PRESETS.chunked(4).forEach { rowAngles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowAngles.forEach { presetDeg ->
                        val delta = ((displayDeg - presetDeg + 540) % 360) - 180
                        val selected = abs(delta) <= 11
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) {
                                cs.primaryContainer
                            } else {
                                glassContainerColor(cs.surfaceContainerHighest.copy(alpha = 0.70f), tier = GlassTier.PILL)
                            },
                            animationSpec = tween(160),
                            label = "compassPresetBg",
                        )
                        val fgColor by animateColorAsState(
                            targetValue = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                            animationSpec = tween(160),
                            label = "compassPresetFg",
                        )

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = bgColor,
                            border = if (selected) {
                                BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f))
                            } else {
                                glassBorderStroke(tier = GlassTier.PILL)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = enabled) {
                                    hapticEngine.performSegmentTick(view)
                                    draftAngle = presetDeg.toFloat()
                                    onAngleChange(presetDeg.toFloat())
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                modifier = Modifier.padding(horizontal = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "$presetDeg°",
                                    tint = fgColor,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .graphicsLayer { rotationZ = presetDeg.toFloat() },
                                )
                                Text(
                                    text = "$presetDeg°",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = fgColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Smooth M3 Fine Angle Slider + Snap 15° Toggle
        SmoothSettingsSlider(
            value = normalizedAngle,
            valueRange = 0f..359f,
            enabled = enabled,
            onDragValueChanged = { v ->
                isDragging = true
                draftAngle = if (snapToTicks) {
                    ((v / snapStepDegrees).roundToInt() * snapStepDegrees).toFloat() % 360f
                } else {
                    v.roundToInt().toFloat() % 360f
                }
            },
            onValueCommit = { finalVal ->
                isDragging = false
                commitAngle(finalVal)
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("Точный угол движения (0°-359°)", "Exact travel angle (0°-359°)"),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
            FilterChip(
                selected = snapToTicks,
                enabled = enabled,
                onClick = {
                    hapticEngine.performToggle(view, !snapToTicks)
                    onToggleSnapToTicks(!snapToTicks)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                },
                label = {
                    Text(
                        text = if (snapToTicks) tr("Шаг ${snapStepDegrees}°", "Snap ${snapStepDegrees}°") else tr("Свободно 1°", "Free 1°"),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                },
                modifier = Modifier.testTag("${testTagPrefix}_snap_chip"),
            )
        }
    }
}

internal fun normalizeClockAngle(degrees: Float): Float {
    if (!degrees.isFinite()) return 0f
    val mod = degrees % 360f
    return if (mod < 0f) mod + 360f else mod
}

internal fun describeClockDirectionRu(deg: Int, isRussian: Boolean = true): String = when (deg % 360) {
    in 338..359, in 0..22 -> tr(isRussian, "Вверх ↑", "Up ↑")
    in 23..67 -> tr(isRussian, "Вверх-вправо ↗", "Up-right ↗")
    in 68..112 -> tr(isRussian, "Вправо →", "Right →")
    in 113..157 -> tr(isRussian, "Вниз-вправо ↘", "Down-right ↘")
    in 158..202 -> tr(isRussian, "Вниз ↓", "Down ↓")
    in 203..247 -> tr(isRussian, "Вниз-влево ↙", "Down-left ↙")
    in 248..292 -> tr(isRussian, "Влево ←", "Left ←")
    else -> tr(isRussian, "Вверх-влево ↖", "Up-left ↖")
}

internal fun clockDegreesToCameraVector(degrees: Float): Pair<Float, Float> {
    // Visual motion arrow points toward clock angle: 0° = up (0, -1), 90° = right (+1, 0).
    // Camera moves OPPOSITE to visual flag flow so flags stream in the direction the arrow points!
    val rad = degrees * (PI / 180.0)
    val visualX = sin(rad).toFloat()
    val visualY = -cos(rad).toFloat()
    return (-visualX) to (-visualY)
}
