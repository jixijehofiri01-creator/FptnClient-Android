package com.example.core.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Ambient reduced-motion signal derived from Android's `Settings.Global.ANIMATOR_DURATION_SCALE`.
 * When `true`, spatial overshoot, depth scaling, and horizontal travel collapse cleanly to crisp
 * opacity/direct settles (open-ui AI.md accessibility & reduced-motion contract).
 */
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Official Google Material Design 3 Expressive (`MotionScheme.expressive()`) physics tokens:
 * - Spatial springs allow controlled, natural overshoot on layout/size/position transforms:
 *   - `fastSpatial`: damping = 0.6f, stiffness = 800f (buttons, chips, switches, corner morphing)
 *   - `defaultSpatial`: damping = 0.8f, stiffness = 380f (cards, accordions, sheets)
 *   - `slowSpatial`: damping = 0.8f, stiffness = 200f (full-screen transitions)
 * - Effects springs are critically damped (`damping = 1.0f`, zero overshoot) for opacity & color:
 *   - `fastEffects`: damping = 1.0f, stiffness = 3800f
 *   - `defaultEffects`: damping = 1.0f, stiffness = 1600f
 *   - `slowEffects`: damping = 1.0f, stiffness = 800f
 */
object M3ExpressiveSprings {
    fun <T> fastSpatial() = spring<T>(
        dampingRatio = 0.6f,
        stiffness = 800f,
    )

    fun <T> defaultSpatial() = spring<T>(
        dampingRatio = 0.8f,
        stiffness = 380f,
    )

    fun <T> gentleSpatial() = spring<T>(
        dampingRatio = 0.8f,
        stiffness = 200f,
    )

    fun <T> sheetSettle() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 440f,
    )

    fun <T> fastEffects() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 3800f,
    )

    fun <T> defaultEffects() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 1600f,
    )
}

/**
 * Material 3 Expressive tactile press feedback strictly following Google's `fastSpatial` spring
 * (`damping = 0.6f`, `stiffness = 800f`) with clean uniform scaling (never distorting text or
 * aspect ratio) and zero Compose recompositions via GPU-only `graphicsLayer`.
 * Automatically disables scale transforms when [LocalReducedMotion] is active.
 */
fun Modifier.expressiveBounce(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
    @Suppress("UNUSED_PARAMETER") pulseGlowOnTap: Boolean = false,
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    if (reducedMotion) return@composed this

    val scaleAnim = remember { Animatable(1f) }

    LaunchedEffect(interactionSource, pressedScale) {
        val targetDown = pressedScale.coerceIn(0.94f, 0.99f)
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    launch {
                        scaleAnim.animateTo(
                            targetValue = targetDown,
                            animationSpec = M3ExpressiveSprings.fastSpatial(),
                        )
                    }
                }
                is PressInteraction.Release -> {
                    launch {
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = M3ExpressiveSprings.fastSpatial(),
                        )
                    }
                }
                is PressInteraction.Cancel -> {
                    launch {
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = M3ExpressiveSprings.defaultSpatial(),
                        )
                    }
                }
            }
        }
    }

    this.graphicsLayer {
        val s = scaleAnim.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Material 3 Expressive shape-morphing helper: smoothly morphs corner radii from a soft pill
 * to a tactile squircle when pressed or selected using official `fastSpatial` (`0.6f / 800f`),
 * collapsing to an instant settle under [LocalReducedMotion].
 */
@Composable
fun rememberExpressiveShape(
    interactionSource: InteractionSource,
    selected: Boolean = false,
    restingRadius: Dp = 24.dp,
    selectedRadius: Dp = 14.dp,
    pressedRadius: Dp = 11.dp,
): Shape {
    val reducedMotion = LocalReducedMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val safeResting = restingRadius.coerceIn(0.dp, 32.dp)
    val safeSelected = selectedRadius.coerceIn(0.dp, 32.dp)
    val safePressed = pressedRadius.coerceIn(0.dp, 32.dp)
    val targetRadius = when {
        pressed && !reducedMotion -> safePressed
        selected -> safeSelected
        else -> safeResting
    }
    val animatedRadius by animateDpAsState(
        targetValue = targetRadius,
        animationSpec = if (reducedMotion) snap() else M3ExpressiveSprings.fastSpatial(),
        label = "m3ExpressiveCorner",
    )
    return RoundedCornerShape(animatedRadius.coerceAtLeast(0.dp))
}

@Composable
fun rememberExpressiveInteractionSource(): MutableInteractionSource =
    remember { MutableInteractionSource() }

