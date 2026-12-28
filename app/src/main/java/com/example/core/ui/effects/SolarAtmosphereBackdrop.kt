package com.example.core.ui.effects

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.core.performance.DevicePerformanceProfile
import com.example.domain.atmosphere.SolarAtmosphereState
import com.example.domain.atmosphere.SolarPhase
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * Subtle, soft rounded-oval frosted edge-glass AGSL shader (API 33+):
 * - Matches the exact understated rounded-oval frosted side-glass silhouette used when Time-of-Day
 *   is OFF, simply shifting its delicate edge-hugging palette into the natural colors of dawn,
 *   morning, day, golden hour, dusk, or night.
 * - Keeps the center oval calm and crystal-clear (zero harsh beams, zero sun disk, zero loud clouds).
 */
private const val OVAL_FROSTED_SOLAR_AGSL_SHADER = """
    uniform float2 resolution;
    uniform float time;
    uniform float3 skyTop;
    uniform float3 skyMid;
    uniform float3 horizonGlow;
    uniform float2 sunPos;
    uniform float strength;
    uniform float phaseCode; // 0=DAWN, 1=MORNING, 2=DAY, 3=GOLDEN, 4=DUSK, 5=NIGHT

    half4 main(float2 fragCoord) {
        float2 res = max(resolution, float2(1.0));
        float2 uv = fragCoord / res;

        // Silky, slightly wider rounded-oval atmospheric light wash with smooth quintic feathering
        float2 oval = float2((uv.x - 0.50) / 0.40, (uv.y - 0.46) / 0.52);
        float r2 = dot(oval, oval);

        float sideRaw = smoothstep(0.13, 1.50, r2);
        float sideRim = sideRaw * sideRaw * (3.0 - 2.0 * sideRaw);
        float topWash = exp(-uv.y * 2.15) * 0.78;
        // Guaranteed zero-alpha fade near bottom so there is NEVER a horizontal cutoff line
        float bottomCalm = 1.0 - smoothstep(0.64, 0.98, uv.y);
        bottomCalm = bottomCalm * bottomCalm;
        float glassMask = clamp((sideRim * 0.84 + topWash * 0.56) * bottomCalm, 0.0, 1.0);

        float breath = 0.94 + 0.06 * sin(time * 0.28 + uv.x * 2.0 - uv.y * 1.4);

        // Soft diffused directional warmth (wide horizontal blend - never a circular sun disc)
        float dirSpread = exp(-pow((uv.x - sunPos.x) * 1.30, 2.0)) * (1.0 - smoothstep(0.0, 0.88, uv.y));
        float3 baseCol = mix(skyTop, skyMid, smoothstep(0.05, 0.84, uv.y));
        float3 col = mix(baseCol, horizonGlow, clamp(dirSpread * 0.50, 0.0, 0.50));

        float isNight = smoothstep(4.2, 4.9, phaseCode);
        float3 sheenTint = mix(float3(1.0, 0.98, 0.95), float3(0.82, 0.90, 1.0), isNight);
        float silkSheen = smoothstep(0.45, 1.55, r2) * bottomCalm * 0.10;
        col = clamp(col + sheenTint * silkSheen, float3(0.0), float3(1.0));

        float alpha = clamp(glassMask * strength * breath, 0.0, 0.38);
        return half4(half3(col) * half(alpha), half(alpha));
    }
"""

/**
 * Zero-allocation reusable brush cache for the soft rounded-oval frosted edge-glass aura.
 * Shared across both [SolarAtmosphereBackdrop] (Canvas fallback) and [HomeScreen] / [AppearanceSettingsScreen]
 * so the glass perimeter has the exact same smooth rounded oval curve whether Time-of-Day is ON or OFF.
 */
class OvalFrostedEdgeBrushCache {
    private var cachedW: Float = Float.NaN
    private var cachedH: Float = Float.NaN
    private var cachedTop: Color = Color.Unspecified
    private var cachedSide: Color = Color.Unspecified
    private var cachedAccent: Color = Color.Unspecified
    private var cachedStrength: Float = Float.NaN

    var leftBrush: Brush? = null
        private set
    var rightBrush: Brush? = null
        private set
    var topCrownBrush: Brush? = null
        private set
    var leftCenter: Offset = Offset.Zero
        private set
    var rightCenter: Offset = Offset.Zero
        private set
    var topCenter: Offset = Offset.Zero
        private set
    var sideRadius: Float = 1f
        private set
    var topRadius: Float = 1f
        private set

    fun ensureUpdated(
        width: Float,
        height: Float,
        topColor: Color,
        sideColor: Color,
        accentColor: Color,
        strength: Float,
    ) {
        if (leftBrush != null &&
            cachedW == width &&
            cachedH == height &&
            cachedTop == topColor &&
            cachedSide == sideColor &&
            cachedAccent == accentColor &&
            cachedStrength == strength
        ) {
            return
        }
        cachedW = width
        cachedH = height
        cachedTop = topColor
        cachedSide = sideColor
        cachedAccent = accentColor
        cachedStrength = strength

        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.001f || width <= 1f || height <= 1f) {
            leftBrush = null
            rightBrush = null
            topCrownBrush = null
            return
        }

        // Expanded elliptical side-edge glass blooms reaching noticeably further inward with ultra-smooth 6-stop fade
        sideRadius = (width * 0.98f).coerceAtLeast(1f)
        leftCenter = Offset(-width * 0.04f, height * 0.34f)
        rightCenter = Offset(width * 1.04f, height * 0.34f)

        val sidePeakA = (0.35f * s).coerceIn(0.02f, 0.38f)
        leftBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to sideColor.copy(alpha = sidePeakA),
                0.22f to sideColor.copy(alpha = sidePeakA * 0.80f),
                0.44f to topColor.copy(alpha = sidePeakA * 0.52f),
                0.66f to accentColor.copy(alpha = sidePeakA * 0.24f),
                0.85f to accentColor.copy(alpha = sidePeakA * 0.07f),
                1.00f to Color.Transparent,
            ),
            center = leftCenter,
            radius = sideRadius,
        )
        rightBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to accentColor.copy(alpha = sidePeakA * 0.96f),
                0.22f to accentColor.copy(alpha = sidePeakA * 0.78f),
                0.44f to sideColor.copy(alpha = sidePeakA * 0.50f),
                0.66f to topColor.copy(alpha = sidePeakA * 0.23f),
                0.85f to topColor.copy(alpha = sidePeakA * 0.07f),
                1.00f to Color.Transparent,
            ),
            center = rightCenter,
            radius = sideRadius,
        )

        // Wide, seamlessly feathered top oval arch connecting left & right glass edges
        topRadius = (width * 1.14f).coerceAtLeast(1f)
        topCenter = Offset(width * 0.50f, -height * 0.06f)
        val topPeakA = (0.29f * s).coerceIn(0.02f, 0.32f)
        topCrownBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to topColor.copy(alpha = topPeakA),
                0.30f to topColor.copy(alpha = topPeakA * 0.70f),
                0.58f to sideColor.copy(alpha = topPeakA * 0.35f),
                0.82f to sideColor.copy(alpha = topPeakA * 0.10f),
                1.00f to Color.Transparent,
            ),
            center = topCenter,
            radius = topRadius,
        )
    }

    fun drawInto(scope: DrawScope) {
        val lb = leftBrush ?: return
        val rb = rightBrush ?: return
        val tb = topCrownBrush ?: return
        with(scope) {
            scale(scaleX = 1.0f, scaleY = 1.66f, pivot = leftCenter) {
                drawCircle(brush = lb, radius = sideRadius, center = leftCenter)
            }
            scale(scaleX = 1.0f, scaleY = 1.66f, pivot = rightCenter) {
                drawCircle(brush = rb, radius = sideRadius, center = rightCenter)
            }
            scale(scaleX = 1.32f, scaleY = 0.84f, pivot = topCenter) {
                drawCircle(brush = tb, radius = topRadius, center = topCenter)
            }
        }
    }
}

/**
 * Unobtrusive Time-of-Day frosted oval edge-glass backdrop used identically on both [HomeScreen]
 * and the Appearance preview card. Tints the soft rounded-oval edge aura in the natural palette
 * of the current time of day without overwhelming UI readability or drawing sharp beams/rectangles.
 */
@Composable
fun SolarAtmosphereBackdrop(
    solarState: SolarAtmosphereState,
    intensity: Float,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val useAgsl = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            DevicePerformanceProfile.supportsGpuShaders(context)
    }

    val agslPair = remember(useAgsl) {
        if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val shader = RuntimeShader(OVAL_FROSTED_SOLAR_AGSL_SHADER)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
                shader to paint
            }.getOrNull()
        } else {
            null
        }
    }

    // Ultra-lightweight slow ambient breath (~10 FPS, paused when off-screen)
    val timeState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate, lifecycleOwner, agslPair) {
        if (!animate || agslPair == null) return@LaunchedEffect
        val maxCycle = (2.0 * PI * 24.0).toFloat()
        val stepRad = maxCycle / (120_000f / 100f)
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(100L)
                val next = timeState.floatValue + stepRad
                timeState.floatValue = if (next >= maxCycle) next - maxCycle else next
            }
        }
    }

    // Calibrated subtle strength so Time-of-Day matches the understated feel of the normal frosted glass
    val mult = intensity.coerceIn(0.25f, 2.0f)
    val agslStrength = (0.20f + solarState.overlayStrength * 0.24f) * (0.55f + mult * 0.35f)
    val clampedAgslStrength = agslStrength.coerceIn(0.14f, 0.38f)
    val fallbackStrength = (0.56f + solarState.overlayStrength * 0.34f) * (0.55f + mult * 0.35f)

    val phaseCode = when (solarState.phase) {
        SolarPhase.DAWN -> 0f
        SolarPhase.MORNING -> 1f
        SolarPhase.DAY -> 2f
        SolarPhase.GOLDEN_HOUR -> 3f
        SolarPhase.DUSK -> 4f
        SolarPhase.NIGHT -> 5f
    }

    val fallbackBrushCache = remember { OvalFrostedEdgeBrushCache() }

    Canvas(modifier = modifier.graphicsLayer {}) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        val t = if (animate) timeState.floatValue else 0f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslPair != null) {
            val (shader, paint) = agslPair
            shader.setFloatUniform("resolution", w, h)
            shader.setFloatUniform("time", t)
            shader.setFloatUniform("skyTop", solarState.skyTopColor.red, solarState.skyTopColor.green, solarState.skyTopColor.blue)
            shader.setFloatUniform("skyMid", solarState.skyMidColor.red, solarState.skyMidColor.green, solarState.skyMidColor.blue)
            shader.setFloatUniform("horizonGlow", solarState.ambientGlowColor.red, solarState.ambientGlowColor.green, solarState.ambientGlowColor.blue)
            shader.setFloatUniform(
                "sunPos",
                solarState.sunXFraction.coerceIn(0.12f, 0.88f),
                solarState.sunYFraction.coerceIn(0.08f, 0.56f),
            )
            shader.setFloatUniform("strength", clampedAgslStrength)
            shader.setFloatUniform("phaseCode", phaseCode)
            paint.shader = shader
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
            }
        } else {
            fallbackBrushCache.ensureUpdated(
                width = w,
                height = h,
                topColor = solarState.skyTopColor,
                sideColor = solarState.skyMidColor,
                accentColor = solarState.ambientGlowColor,
                strength = fallbackStrength.coerceIn(0.32f, 0.92f),
            )
            fallbackBrushCache.drawInto(this)
        }
    }
}
