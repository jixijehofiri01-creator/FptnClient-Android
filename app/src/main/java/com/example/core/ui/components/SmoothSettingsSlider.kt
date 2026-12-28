package com.example.core.ui.components

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.haptics.HapticEngine
import com.example.core.ui.theme.JetBrainsMonoFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Native Material 3 [Slider] wrapped with zero-lag drag isolation and post-release snap-back protection:
 * - Tracks finger movement purely in local Compose state so large parent screens/dialogs do not recompose
 *   during drag.
 * - Uses continuous movement (`steps = 0` by default) to prevent notch stutter, committing the final
 *   value once on release via [onValueCommit] while guarding against stale DataStore snap-back.
 */
@Composable
fun SmoothSettingsSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
    onDragValueChanged: ((Float) -> Unit)? = null,
) {
    val start = valueRange.start
    val end = valueRange.endInclusive
    val span = (end - start).takeIf { it > 0f } ?: 1f
    val clampedExternal = value.coerceIn(start, end)

    var localValue by remember { mutableFloatStateOf(clampedExternal) }
    var isDragging by remember { mutableStateOf(false) }
    var commitGuardUntilMs by remember { mutableLongStateOf(0L) }

    val latestOnDrag by rememberUpdatedState(onDragValueChanged)
    val latestOnCommit by rememberUpdatedState(onValueCommit)

    LaunchedEffect(clampedExternal, isDragging) {
        if (!isDragging) {
            val now = SystemClock.uptimeMillis()
            if (now >= commitGuardUntilMs || abs(clampedExternal - localValue) <= span * 0.005f) {
                localValue = clampedExternal
            }
        }
    }

    Slider(
        value = localValue.coerceIn(start, end),
        onValueChange = { next ->
            val clampedNext = next.coerceIn(start, end)
            isDragging = true
            localValue = clampedNext
            latestOnDrag?.invoke(clampedNext)
        },
        onValueChangeFinished = {
            val finalValue = localValue.coerceIn(start, end)
            commitGuardUntilMs = SystemClock.uptimeMillis() + 550L
            isDragging = false
            latestOnCommit(finalValue)
        },
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        modifier = modifier,
    )
}

/**
 * Isolated label + native Material 3 [SmoothSettingsSlider] row so dragging updates only this row's
 * value label without recomposing large parent dialogs or scrollable settings screens.
 */
@Composable
fun SmoothLabeledSliderRow(
    labelForValue: (Float) -> String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    sliderModifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    var draftValue by remember { mutableFloatStateOf(clamped) }
    var isDragging by remember { mutableStateOf(false) }
    var commitGuardUntilMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(clamped, isDragging) {
        if (!isDragging) {
            val now = SystemClock.uptimeMillis()
            if (now >= commitGuardUntilMs || abs(clamped - draftValue) <= span * 0.005f) {
                draftValue = clamped
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = labelForValue(draftValue),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SmoothSettingsSlider(
            value = clamped,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            onDragValueChanged = { next ->
                isDragging = true
                draftValue = next
            },
            onValueCommit = { finalVal ->
                draftValue = finalVal
                commitGuardUntilMs = SystemClock.uptimeMillis() + 550L
                isDragging = false
                onValueCommit(finalVal)
            },
            modifier = sliderModifier.fillMaxWidth(),
        )
    }
}

/**
 * Settings card row with dynamic title, optional subtitle, optional step haptic feedback,
 * and isolated [SmoothSettingsSlider].
 */
@Composable
fun SettingsSliderRow(
    titleForValue: (Float) -> String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    testTag: String? = null,
    hapticEngine: HapticEngine? = null,
    stepQuantum: Int = 1,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
) {
    val view = LocalView.current
    val safeQuantum = stepQuantum.coerceAtLeast(1)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    var draftValue by remember { mutableFloatStateOf(clamped) }
    var isDragging by remember { mutableStateOf(false) }
    var commitGuardUntilMs by remember { mutableLongStateOf(0L) }
    var lastHapticStep by remember { mutableIntStateOf(clamped.roundToInt() / safeQuantum) }

    LaunchedEffect(clamped, isDragging) {
        if (!isDragging) {
            val now = SystemClock.uptimeMillis()
            if (now >= commitGuardUntilMs || abs(clamped - draftValue) <= span * 0.005f) {
                draftValue = clamped
                lastHapticStep = clamped.roundToInt() / safeQuantum
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth().padding(contentPadding)) {
        Text(text = titleForValue(draftValue), style = MaterialTheme.typography.titleSmall)
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SmoothSettingsSlider(
            value = clamped,
            valueRange = valueRange,
            onDragValueChanged = { next ->
                isDragging = true
                draftValue = next
                if (hapticEngine != null) {
                    val step = next.roundToInt() / safeQuantum
                    if (step != lastHapticStep) {
                        lastHapticStep = step
                        hapticEngine.performSliderStep(view)
                    }
                }
            },
            onValueCommit = { finalVal ->
                draftValue = finalVal
                commitGuardUntilMs = SystemClock.uptimeMillis() + 550L
                isDragging = false
                onValueCommit(finalVal)
            },
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
        )
    }
}

/**
 * Compact settings slider row with a left-aligned label, right-aligned monospace value badge,
 * and drag-isolated [SmoothSettingsSlider].
 */
@Composable
fun CompactSettingsSliderRow(
    label: String,
    formatValue: (Float) -> String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    var draftValue by remember { mutableFloatStateOf(clamped) }
    var isDragging by remember { mutableStateOf(false) }
    var commitGuardUntilMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(clamped, isDragging) {
        if (!isDragging) {
            val now = SystemClock.uptimeMillis()
            if (now >= commitGuardUntilMs || abs(clamped - draftValue) <= span * 0.005f) {
                draftValue = clamped
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatValue(draftValue),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = JetBrainsMonoFamily,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        SmoothSettingsSlider(
            value = clamped,
            valueRange = valueRange,
            onDragValueChanged = { next ->
                isDragging = true
                draftValue = next
            },
            onValueCommit = { finalVal ->
                draftValue = finalVal
                commitGuardUntilMs = SystemClock.uptimeMillis() + 550L
                isDragging = false
                onValueCommit(finalVal)
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
