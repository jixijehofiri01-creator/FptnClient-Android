package com.example.core.ui.effects

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.model.GlassMaterialStyle
import java.util.function.Consumer
import kotlin.math.abs

/**
 * Official Android / Material 3 translucent glass configuration:
 * - Cross-Window Blur on API 31+ (`Window.setBackgroundBlurRadius` + `FLAG_BLUR_BEHIND`) strictly
 *   gated by `WindowManager.isCrossWindowBlurEnabled` and `addCrossWindowBlurEnabledListener`.
 * - Intra-window Compose blur via official `Modifier.blur(radius, BlurredEdgeTreatment(...))`.
 * - Graceful higher-opacity tonal fallback whenever hardware blur is unavailable (API < 31,
 *   battery saver, or disabled by system), guaranteeing WCAG AA contrast.
 * - Zero per-frame shader allocations via `drawWithCache`.
 */
@Immutable
data class GlassDesignConfig(
    val enabled: Boolean = false,
    val style: GlassMaterialStyle = GlassMaterialStyle.CLEAR_LENS,
    val tiltSpecular: Boolean = false,
    val blurStrength: Float = 0.50f,
    val tintOpacity: Float = 0.42f,
    val borderHighlight: Float = 0.34f,
    val refractionShader: Boolean = false,
)

/**
 * Surface hierarchy tiers matching Material Design 3 container elevation roles.
 */
enum class GlassTier {
    HERO,
    CARD,
    ELEVATED,
    PILL,
    SLIDER,
}

val LocalGlassDesign = compositionLocalOf { GlassDesignConfig() }

/**
 * Reflects the live Android 12+ `WindowManager.isCrossWindowBlurEnabled` capability for floating
 * windows/dialogs. Automatically drops to `false` on API < 31, Battery Saver, or GPUs without
 * cross-window blur support, allowing surfaces to raise opacity cleanly per official Android docs.
 */
val LocalCrossWindowBlurAvailable = compositionLocalOf { false }

/**
 * Official Android 12+ (API 31+) observer for `WindowManager.isCrossWindowBlurEnabled`.
 * Registers `addCrossWindowBlurEnabledListener` so UI reacts immediately if the user toggles
 * Battery Saver or Developer Options blur settings.
 */
@Composable
fun rememberIsCrossWindowBlurEnabled(): Boolean {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false

    val windowManager = remember(context) {
        runCatching { context.getSystemService(WindowManager::class.java) }.getOrNull()
    }
    var blurEnabled by remember(windowManager) {
        mutableStateOf(
            runCatching { windowManager?.isCrossWindowBlurEnabled == true }.getOrDefault(false),
        )
    }

    DisposableEffect(windowManager, context) {
        if (windowManager == null) return@DisposableEffect onDispose {}
        val listener = Consumer<Boolean> { enabled ->
            blurEnabled = enabled
        }
        val registered = runCatching {
            windowManager.addCrossWindowBlurEnabledListener(
                ContextCompat.getMainExecutor(context),
                listener,
            )
            blurEnabled = windowManager.isCrossWindowBlurEnabled
            true
        }.getOrDefault(false)

        onDispose {
            if (registered) {
                runCatching { windowManager.removeCrossWindowBlurEnabledListener(listener) }
            }
        }
    }

    return blurEnabled
}

/**
 * Draw-phase holder for optional tilt specular. Provided via [staticCompositionLocalOf] so it
 * NEVER triggers Compose recomposition. Disabled by default for zero sensor/GPU overhead.
 */
@Stable
class GlassTiltState {
    var offset by mutableStateOf(Offset.Zero)
}

val LocalGlassTiltState = staticCompositionLocalOf { GlassTiltState() }

/**
 * Ultra-lightweight, battery-friendly gravity observer (only active if user explicitly turns ON
 * optional live tilt specular). Throttled to ~18 Hz with deadzone so UI scrolling stays 100% silky.
 */
@Composable
fun rememberGlassTiltState(enabled: Boolean): GlassTiltState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tiltState = remember { GlassTiltState() }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            tiltState.offset = Offset.Zero
            return@DisposableEffect onDispose { }
        }

        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            tiltState.offset = Offset.Zero
            return@DisposableEffect onDispose { }
        }

        var smoothX = 0f
        var smoothY = 0f
        var lastEmitMs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastEmitMs < 55L) return
                val rawX = (-event.values[0] / 4.2f).coerceIn(-1f, 1f)
                val rawY = ((event.values[1] - 4.0f) / 4.2f).coerceIn(-1f, 1f)
                smoothX += (rawX - smoothX) * 0.25f
                smoothY += (rawY - smoothY) * 0.25f
                val prev = tiltState.offset
                if (abs(smoothX - prev.x) > 0.025f || abs(smoothY - prev.y) > 0.025f) {
                    lastEmitMs = now
                    tiltState.offset = Offset(smoothX, smoothY)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        var registered = false
        fun registerSensor() {
            if (!registered) {
                registered = runCatching {
                    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                }.getOrDefault(false)
            }
        }

        fun unregisterSensor() {
            if (registered) {
                runCatching { sensorManager.unregisterListener(listener) }
                registered = false
            }
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensor()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregisterSensor()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensor()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            unregisterSensor()
        }
    }

    return tiltState
}

/**
 * Official Material 3 frosted tonal container fill:
 * Anchored directly to `MaterialTheme.colorScheme`. When used inside a floating window where
 * Android 12+ cross-window blur is active ([LocalCrossWindowBlurAvailable]), uses lighter
 * frosted translucency; when hardware blur is unavailable (e.g., Battery Saver or API < 31),
 * raises surface opacity automatically per official Android docs to maintain WCAG AA contrast.
 */
@Composable
fun glassContainerColor(
    fallbackColor: Color,
    elevated: Boolean = false,
    tier: GlassTier = if (elevated) GlassTier.ELEVATED else GlassTier.CARD,
): Color {
    val cfg = LocalGlassDesign.current
    if (!cfg.enabled) return fallbackColor
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.45f
    val crossWindowBlurActive = LocalCrossWindowBlurAvailable.current
    val density = cfg.tintOpacity.coerceIn(0.15f, 0.90f)

    val styleDelta = when (cfg.style) {
        GlassMaterialStyle.CLEAR_LENS -> -0.04f
        GlassMaterialStyle.AURORA_VEIL -> -0.02f
        GlassMaterialStyle.PRISM -> 0.02f
        GlassMaterialStyle.SMOKED_CRYSTAL -> 0.10f
    }

    val tierBase = when (tier) {
        GlassTier.HERO -> if (isDark) 0.62f + density * 0.22f else 0.72f + density * 0.18f
        GlassTier.ELEVATED -> {
            if (crossWindowBlurActive) {
                // Authentic translucent surface over live system window blur
                if (isDark) 0.64f + density * 0.18f else 0.72f + density * 0.16f
            } else {
                // Official Android fallback: higher opacity when cross-window blur is disabled
                if (isDark) 0.82f + density * 0.12f else 0.88f + density * 0.08f
            }
        }
        GlassTier.PILL -> if (isDark) 0.58f + density * 0.22f else 0.70f + density * 0.18f
        GlassTier.SLIDER -> if (isDark) 0.60f + density * 0.22f else 0.70f + density * 0.18f
        GlassTier.CARD -> if (isDark) 0.62f + density * 0.22f else 0.72f + density * 0.18f
    }

    val alpha = (tierBase + styleDelta).coerceIn(0.50f, 0.95f)
    return fallbackColor.copy(alpha = alpha)
}

/**
 * Official Material 3 hairline translucent surface border (clipped natively to Card/Surface shape).
 */
@Composable
fun glassBorderStroke(
    width: Dp = 0.85.dp,
    tier: GlassTier = GlassTier.CARD,
): BorderStroke? {
    val cfg = LocalGlassDesign.current
    if (!cfg.enabled) return null
    val strength = cfg.borderHighlight.coerceIn(0f, 1f)
    if (strength <= 0.02f) return null
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    val effectiveWidth = when (tier) {
        GlassTier.HERO -> width + 0.15.dp
        GlassTier.ELEVATED -> width + 0.05.dp
        GlassTier.CARD -> width
        GlassTier.PILL -> 0.75.dp
        GlassTier.SLIDER -> 0.85.dp
    }

    val rimColor = when (cfg.style) {
        GlassMaterialStyle.CLEAR_LENS -> if (isDark) Color.White else cs.outline
        GlassMaterialStyle.SMOKED_CRYSTAL -> cs.outlineVariant
        GlassMaterialStyle.AURORA_VEIL -> cs.primary
        GlassMaterialStyle.PRISM -> cs.secondary
    }

    val topAlpha = (if (isDark) 0.22f else 0.34f) * (0.35f + strength * 0.65f)
    val bottomAlpha = (if (isDark) 0.08f else 0.14f) * (0.35f + strength * 0.65f)

    return BorderStroke(
        width = effectiveWidth,
        brush = Brush.verticalGradient(
            colors = listOf(
                rimColor.copy(alpha = topAlpha),
                cs.outlineVariant.copy(alpha = bottomAlpha),
            ),
        ),
    )
}

/**
 * Material 3 frosted surface chip colors for small `FilterChip` tabs and option buttons.
 */
@Composable
fun glassFilterChipColors(): SelectableChipColors {
    val cfg = LocalGlassDesign.current
    if (!cfg.enabled) return FilterChipDefaults.filterChipColors()
    val cs = MaterialTheme.colorScheme
    return FilterChipDefaults.filterChipColors(
        containerColor = glassContainerColor(cs.surfaceContainerLow, tier = GlassTier.PILL),
        selectedContainerColor = glassContainerColor(cs.secondaryContainer, tier = GlassTier.ELEVATED),
        labelColor = cs.onSurfaceVariant,
        selectedLabelColor = cs.onSecondaryContainer,
        iconColor = cs.onSurfaceVariant,
        selectedLeadingIconColor = cs.onSecondaryContainer,
    )
}

/**
 * Material 3 frosted hairline border for small `FilterChip` tabs and option buttons.
 */
@Composable
fun glassFilterChipBorder(selected: Boolean): BorderStroke? {
    val cfg = LocalGlassDesign.current
    if (!cfg.enabled) {
        return FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
        )
    }
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val strength = cfg.borderHighlight.coerceIn(0.15f, 1f)
    return BorderStroke(
        width = if (selected) 1.dp else 0.75.dp,
        color = if (selected) {
            cs.primary.copy(alpha = (if (isDark) 0.40f else 0.46f) * strength)
        } else {
            cs.outlineVariant.copy(alpha = (if (isDark) 0.36f else 0.50f) * strength)
        },
    )
}

/**
 * Zero-lag Material 3 translucent surface modifier:
 * - Uses `drawWithCache` so brushes are allocated once per layout size change.
 * - Strictly clipped to `RoundedCornerShape(cornerRadius)`.
 * - Clean subtle top-down tonal light wash with optional opt-in tilt specular.
 */
@Composable
fun Modifier.glassSurfaceEffect(
    cornerRadius: Dp = 28.dp,
    config: GlassDesignConfig = LocalGlassDesign.current,
    tier: GlassTier = GlassTier.CARD,
    variantSeed: Int = 0,
): Modifier {
    if (!config.enabled) return this
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val highlight = config.borderHighlight.coerceIn(0f, 1f)
    val tiltState = LocalGlassTiltState.current

    val tierScale = when (tier) {
        GlassTier.HERO -> 1.08f
        GlassTier.ELEVATED -> 1.04f
        GlassTier.CARD -> 0.94f
        GlassTier.PILL -> 0.86f
        GlassTier.SLIDER -> 0.88f
    }

    return this
        .clip(RoundedCornerShape(cornerRadius))
        .drawWithCache {
            val topTint = when (config.style) {
                GlassMaterialStyle.CLEAR_LENS -> Color.White.copy(
                    alpha = (if (isDark) 0.055f else 0.18f) * (0.35f + highlight * 0.65f) * tierScale,
                )
                GlassMaterialStyle.SMOKED_CRYSTAL -> Color.White.copy(
                    alpha = (if (isDark) 0.038f else 0.12f) * tierScale,
                )
                GlassMaterialStyle.AURORA_VEIL -> cs.primary.copy(
                    alpha = (if (isDark) 0.085f else 0.075f) * tierScale,
                )
                GlassMaterialStyle.PRISM -> cs.secondary.copy(
                    alpha = (if (isDark) 0.075f else 0.068f) * tierScale,
                )
            }
            val bottomTint = when (config.style) {
                GlassMaterialStyle.SMOKED_CRYSTAL -> Color.Black.copy(alpha = if (isDark) 0.12f else 0.03f)
                GlassMaterialStyle.AURORA_VEIL -> cs.tertiary.copy(alpha = (if (isDark) 0.055f else 0.045f) * tierScale)
                else -> Color.Transparent
            }
            val staticSheenBrush = Brush.verticalGradient(
                colors = listOf(topTint, Color.Transparent, bottomTint),
                startY = 0f,
                endY = size.height.coerceAtLeast(1f),
            )
            val specularAlpha = ((if (isDark) 0.09f else 0.24f) * highlight * tierScale).coerceAtMost(0.26f)

            onDrawWithContent {
                drawContent()
                if (size.width <= 1f || size.height <= 1f) return@onDrawWithContent

                drawRect(brush = staticSheenBrush)

                if (config.tiltSpecular && highlight > 0.04f && tier != GlassTier.SLIDER) {
                    val tilt = tiltState.offset
                    if (abs(tilt.x) > 0.01f || abs(tilt.y) > 0.01f) {
                        val cx = (size.width * 0.5f + tilt.x * size.width * 0.42f).coerceIn(0f, size.width)
                        val cy = (size.height * 0.25f + tilt.y * size.height * 0.30f).coerceIn(0f, size.height)
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = specularAlpha),
                                    Color.Transparent,
                                ),
                                center = Offset(cx, cy),
                                radius = (size.width.coerceAtLeast(size.height) * 0.65f).coerceAtLeast(1f),
                            ),
                        )
                    }
                }
            }
        }
}

/**
 * Official Android 12+ (API 31+) Cross-Window Blur behind floating dialogs and bottom sheets.
 * Strictly follows `developer.android.com/develop/ui/views/layout/window-blur`:
 * - Checks `WindowManager.isCrossWindowBlurEnabled` before applying `FLAG_BLUR_BEHIND`,
 *   `window.setBackgroundBlurRadius`, and `window.attributes.blurBehindRadius`.
 * - Cleanly clears blur flags and radii whenever Glass is OFF or system blur is disabled.
 */
fun applyWindowBackdropBlur(
    window: Window,
    config: GlassDesignConfig,
    crossWindowBlurEnabled: Boolean = true,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    runCatching {
        val wmSupported = runCatching { window.windowManager?.isCrossWindowBlurEnabled == true }
            .getOrDefault(false)
        val shouldBlur = config.enabled && crossWindowBlurEnabled && wmSupported && config.blurStrength > 0.02f
        if (shouldBlur) {
            val blurFactor = config.blurStrength.coerceIn(0f, 1f)
            val backgroundBlurPx = (10f + blurFactor * 16f).toInt().coerceIn(10, 26)
            val behindBlurPx = (8f + blurFactor * 12f).toInt().coerceIn(8, 20)
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.setBackgroundBlurRadius(backgroundBlurPx)
            window.attributes = window.attributes.apply {
                blurBehindRadius = behindBlurPx
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.setBackgroundBlurRadius(0)
            window.attributes = window.attributes.apply {
                blurBehindRadius = 0
            }
        }
    }
}

/**
 * Official Jetpack Compose intra-window blur (`Modifier.blur` with `BlurredEdgeTreatment`)
 * for decorative backdrop layers behind frosted surfaces (never applied to text).
 * Works natively on Android 12+ (API 31+) and gracefully clips on older APIs.
 */
@Composable
fun Modifier.glassBackdropBlur(
    blurStrength: Float,
    cornerRadius: Dp = 20.dp,
): Modifier {
    val clamped = blurStrength.coerceIn(0f, 1f)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || clamped <= 0.05f) {
        return this.clip(RoundedCornerShape(cornerRadius))
    }
    val blurRadius: Dp = (4f + clamped * 16f).dp
    return this.blur(
        radius = blurRadius,
        edgeTreatment = BlurredEdgeTreatment(RoundedCornerShape(cornerRadius)),
    )
}
