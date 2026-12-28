package com.example.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.domain.model.TrafficStats
import com.example.vpn.service.VpnStateHolder
import kotlinx.coroutines.delay
import kotlin.math.pow

private const val TELEMETRY_POINT_COUNT = 30

/**
 * Self-contained live telemetry card that isolates 1Hz traffic & timer ticks strictly to this card,
 * pauses automatically when backgrounded (via repeatOnLifecycle), and renders a crisp, overshoot-free
 * dual-line telemetry chart (Download in primary + Upload in tertiary) with soft vertical area fills
 * and live endpoint markers.
 */
@Composable
fun LiveSpeedTelemetryCard(
    connectedAtMillis: Long,
    showSpeedGraph: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val stats by VpnStateHolder.trafficStats.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var elapsedSeconds by remember(connectedAtMillis) {
        mutableLongStateOf(((System.currentTimeMillis() - connectedAtMillis) / 1000L).coerceAtLeast(0L))
    }
    LaunchedEffect(connectedAtMillis, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - connectedAtMillis) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }
    val durationText = remember(elapsedSeconds) {
        val hours = elapsedSeconds / 3600L
        val minutes = (elapsedSeconds % 3600L) / 60L
        val secs = elapsedSeconds % 60L
        if (hours > 0) "%02d:%02d:%02d".format(hours, minutes, secs) else "%02d:%02d".format(minutes, secs)
    }
    SpeedTelemetryCard(
        stats = stats,
        sessionDurationText = durationText,
        showSpeedGraph = showSpeedGraph,
        modifier = modifier,
    )
}

@Composable
fun SpeedTelemetryCard(
    stats: TrafficStats,
    sessionDurationText: String,
    showSpeedGraph: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val downColor = MaterialTheme.colorScheme.primary
    val upColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)

    // Keep all 30 samples full-width and gently smooth momentary 1s TCP packet-burst dips
    // without distorting genuine zero idle periods.
    val downSeries = remember(stats.downloadHistory) {
        smoothTelemetrySeries(alignHistoryTail(stats.downloadHistory, TELEMETRY_POINT_COUNT))
    }
    val upSeries = remember(stats.uploadHistory) {
        smoothTelemetrySeries(alignHistoryTail(stats.uploadHistory, TELEMETRY_POINT_COUNT))
    }

    // History values are in KB/s; keep a responsive 8 KB/s floor + 15% headroom so normal
    // browsing/chat traffic stays clearly elevated instead of flattening onto the 0 axis.
    val rawPeakKb = remember(downSeries, upSeries) {
        maxOf(downSeries.maxOrNull() ?: 0f, upSeries.maxOrNull() ?: 0f)
    }
    val targetPeakKb = (rawPeakKb * 1.15f).coerceAtLeast(8f)
    // Read inside Canvas draw scope ONLY so scaling animations NEVER recompose SpeedTelemetryCard!
    val animatedPeakKbState = animateFloatAsState(
        targetValue = targetPeakKb,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "speedLinePeakScale",
    )
    val reusableLinePath = remember { Path() }
    val reusableFillPath = remember { Path() }

    val cs = MaterialTheme.colorScheme
    val oledCardBorder = if (cs.background.red + cs.background.green + cs.background.blue < 0.01f) {
        androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f))
    } else {
        null
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_speed_telemetry_card"),
        shape = MaterialTheme.shapes.large,
        border = oledCardBorder,
        colors = CardDefaults.cardColors(
            containerColor = cs.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            val isRussian = LocalIsRussian.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricColumn(
                    label = stringResource(R.string.home_speed_download),
                    value = formatSpeed(stats.downloadBytesPerSec, isRussian),
                    subValue = formatTotal(stats.totalDownloadBytes, isRussian),
                    accent = downColor,
                )
                MetricColumn(
                    label = stringResource(R.string.home_speed_upload),
                    value = formatSpeed(stats.uploadBytesPerSec, isRussian),
                    subValue = formatTotal(stats.totalUploadBytes, isRussian),
                    accent = upColor,
                )
                MetricColumn(
                    label = stringResource(R.string.home_session_time),
                    value = sessionDurationText,
                    subValue = "AES / TLS 1.3",
                    accent = MaterialTheme.colorScheme.onSurface,
                )
            }

            AnimatedVisibility(
                visible = showSpeedGraph,
                enter = fadeIn(tween(240)) + expandVertically(tween(260)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
            ) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(74.dp)
                                .testTag("home_speed_graph_canvas"),
                        ) {
                            val width = size.width
                            val height = size.height
                            if (width <= 0f || height <= 0f) return@Canvas

                            val topInset = 14.dp.toPx()
                            val bottomInset = 4.dp.toPx()
                            val chartBottom = height - bottomInset
                            val usableHeight = (chartBottom - topInset).coerceAtLeast(1f)
                            val chartWidth = width.coerceAtLeast(1f)
                            val peak = animatedPeakKbState.value.coerceAtLeast(8f)

                            // Subtle midpoint & baseline hairlines
                            val midY = topInset + usableHeight * 0.5f
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, midY),
                                end = Offset(chartWidth, midY),
                                strokeWidth = 0.75.dp.toPx(),
                            )
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, chartBottom),
                                end = Offset(chartWidth, chartBottom),
                                strokeWidth = 0.75.dp.toPx(),
                            )

                            // Draw Upload first (secondary layer), then Download on top
                            drawSmoothTelemetrySeries(
                                values = upSeries,
                                peak = peak,
                                chartWidth = chartWidth,
                                topInset = topInset,
                                chartBottom = chartBottom,
                                usableHeight = usableHeight,
                                lineColor = upColor,
                                fillTopAlpha = 0.14f,
                                strokeWidthPx = 1.8.dp.toPx(),
                                linePath = reusableLinePath,
                                fillPath = reusableFillPath,
                            )

                            drawSmoothTelemetrySeries(
                                values = downSeries,
                                peak = peak,
                                chartWidth = chartWidth,
                                topInset = topInset,
                                chartBottom = chartBottom,
                                usableHeight = usableHeight,
                                lineColor = downColor,
                                fillTopAlpha = 0.20f,
                                strokeWidthPx = 2.2.dp.toPx(),
                                linePath = reusableLinePath,
                                fillPath = reusableFillPath,
                            )
                        }

                        // Compact ceiling scale label in top-right corner (updates cleanly at 1Hz, zero animation recompositions)
                        Text(
                            text = formatSpeed((targetPeakKb * 1024f).toLong(), isRussian),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Draws a clean monotone-clamped cubic Bezier line + soft vertical gradient area fill
 * (zero endpoint dots or glow halos).
 */
private fun DrawScope.drawSmoothTelemetrySeries(
    values: FloatArray,
    peak: Float,
    chartWidth: Float,
    topInset: Float,
    chartBottom: Float,
    usableHeight: Float,
    lineColor: Color,
    fillTopAlpha: Float,
    strokeWidthPx: Float,
    linePath: Path,
    fillPath: Path,
) {
    val count = values.size
    if (count < 2) return

    val stepX = chartWidth / (count - 1).coerceAtLeast(1)
    linePath.reset()
    fillPath.reset()

    fun mapY(sampleKb: Float): Float {
        val ratio = (sampleKb / peak).coerceIn(0f, 1f)
        // Perceptual curve (gamma 0.62) keeps low/medium traffic visibly above the 0 line
        // even right after a multi-MB/s spike, while reaching exact 0 at zero traffic.
        val visualNorm = if (ratio <= 0.0005f) 0f else ratio.pow(0.62f)
        return chartBottom - (visualNorm * usableHeight)
    }

    var prevX = 0f
    var prevY = mapY(values[0])
    linePath.moveTo(prevX, prevY)
    fillPath.moveTo(prevX, chartBottom)
    fillPath.lineTo(prevX, prevY)

    for (i in 1 until count) {
        val x = if (i == count - 1) chartWidth else i * stepX
        val y = mapY(values[i])
        val cx = (prevX + x) * 0.5f
        linePath.cubicTo(cx, prevY, cx, y, x, y)
        fillPath.cubicTo(cx, prevY, cx, y, x, y)
        prevX = x
        prevY = y
    }
    fillPath.lineTo(chartWidth, chartBottom)
    fillPath.close()

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                lineColor.copy(alpha = fillTopAlpha),
                lineColor.copy(alpha = 0.01f),
            ),
            startY = topInset,
            endY = chartBottom,
        ),
    )

    drawPath(
        path = linePath,
        color = lineColor,
        style = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun alignHistoryTail(samples: List<Float>, targetSize: Int): FloatArray {
    val result = FloatArray(targetSize)
    if (samples.isEmpty()) return result
    val copyCount = minOf(samples.size, targetSize)
    val srcStart = samples.size - copyCount
    val dstStart = targetSize - copyCount
    for (i in 0 until copyCount) {
        result[dstStart + i] = samples[srcStart + i].coerceAtLeast(0f)
    }
    return result
}

/**
 * Lightly bridges isolated 1-second zero-byte polling dips between active TCP bursts
 * and applies gentle trailing decay so the right edge never abruptly slams to zero
 * mid-transfer while still settling cleanly to 0 when traffic truly stops.
 */
private fun smoothTelemetrySeries(raw: FloatArray): FloatArray {
    if (raw.size < 3) return raw
    val out = FloatArray(raw.size)
    var ema = raw[0]
    out[0] = ema
    for (i in 1 until raw.size) {
        val v = raw[i]
        // Fast attack on traffic rise, smooth release on short dips
        val alpha = if (v >= ema) 0.72f else 0.42f
        ema = ema * (1f - alpha) + v * alpha
        out[i] = if (ema < 0.08f && v <= 0.01f) 0f else ema
    }
    return out
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    subValue: String,
    accent: Color,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontFeatureSettings = "tnum",
            ),
            color = accent,
        )
        Text(
            text = subValue,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun formatSpeed(bytesPerSec: Long, isRussian: Boolean = true): String = when {
    bytesPerSec >= 1_048_576L -> if (isRussian) "%.1f МБ/с".format(bytesPerSec / 1_048_576f) else "%.1f MB/s".format(bytesPerSec / 1_048_576f)
    bytesPerSec >= 1_024L -> if (isRussian) "%.1f КБ/с".format(bytesPerSec / 1_024f) else "%.1f KB/s".format(bytesPerSec / 1_024f)
    else -> if (isRussian) "$bytesPerSec Б/с" else "$bytesPerSec B/s"
}

fun formatTotal(totalBytes: Long, isRussian: Boolean = true): String = when {
    totalBytes >= 1_073_741_824L -> if (isRussian) "%.2f ГБ".format(totalBytes / 1_073_741_824f) else "%.2f GB".format(totalBytes / 1_073_741_824f)
    totalBytes >= 1_048_576L -> if (isRussian) "%.1f МБ".format(totalBytes / 1_048_576f) else "%.1f MB".format(totalBytes / 1_048_576f)
    totalBytes >= 1_024L -> if (isRussian) "%.0f КБ".format(totalBytes / 1_024f) else "%.0f KB".format(totalBytes / 1_024f)
    else -> if (isRussian) "$totalBytes Б" else "$totalBytes B"
}
