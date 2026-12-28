package com.example.core.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Masks scrollable content with a hardware-accelerated `BlendMode.DstIn` alpha dissolve so items
 * vanish smoothly to 0% opacity BEFORE reaching floating top/bottom controls:
 * - Zero content ever bleeds underneath buttons or headers.
 * - Zero opaque/tinted rectangle seam over aurora or gradient backdrops.
 * - Zero per-frame allocations (gradient brush is cached via `drawWithCache`).
 */
fun Modifier.controlSafeVerticalFadeMask(
    topClearZone: Dp = 0.dp,
    topFadeSpan: Dp = 24.dp,
    bottomClearZone: Dp = 0.dp,
    bottomFadeSpan: Dp = 24.dp,
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val h = size.height.coerceAtLeast(1f)
        val topClearFrac = (topClearZone.toPx() / h).coerceIn(0f, 0.45f)
        val topEndFrac = ((topClearZone.toPx() + topFadeSpan.toPx()) / h).coerceIn(topClearFrac, 0.49f)
        val bottomClearFrac = (1f - bottomClearZone.toPx() / h).coerceIn(0.55f, 1f)
        val bottomStartFrac = (1f - (bottomClearZone.toPx() + bottomFadeSpan.toPx()) / h)
            .coerceIn(0.51f, bottomClearFrac)

        val stops = buildList {
            if (topClearFrac > 0f || topEndFrac > 0f) {
                add(0f to Color.Transparent)
                if (topClearFrac > 0.001f) {
                    add(topClearFrac to Color.Transparent)
                }
                add(topEndFrac to Color.Black)
            } else {
                add(0f to Color.Black)
            }

            if (bottomClearFrac < 1f || bottomStartFrac < 1f) {
                add(bottomStartFrac to Color.Black)
                if (bottomClearFrac < 0.999f) {
                    add(bottomClearFrac to Color.Transparent)
                }
                add(1f to Color.Transparent)
            } else {
                add(1f to Color.Black)
            }
        }.toTypedArray()

        val maskBrush = Brush.verticalGradient(colorStops = stops)

        onDrawWithContent {
            drawContent()
            drawRect(
                brush = maskBrush,
                blendMode = BlendMode.DstIn,
            )
        }
    }
