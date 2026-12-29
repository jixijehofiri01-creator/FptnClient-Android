package com.example.feature.home

import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.core.performance.DevicePerformanceProfile
import com.example.core.performance.DevicePerformanceTier
import com.example.core.ui.theme.LocalReducedMotion
import com.example.domain.model.WeatherEffectMode
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

private class WeatherParticle(
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var length: Float = 16f,
    var strokeWidth: Float = 1.2f,
    var alpha: Float = 0.2f,
    var phase: Float = 0f,
    var groundY: Float = 0.94f,
    var respawnDelay: Float = 0f,
    var isHero: Boolean = false,
    var bounceCount: Int = 0,
    var depthLayer: Float = 0.5f,
)

private class SplashRipple(
    var x: Float = 0f,
    var y: Float = 0f,
    var progress: Float = 1.5f,
    var maxRadiusX: Float = 16f,
    var maxRadiusY: Float = 5f,
    var strength: Float = 0.6f,
    var dropletHeight: Float = 10f,
    var dropletSpread: Float = 8f,
)

private class LightningBoltState {
    var activeFlash: Float = 0f
    var originX: Float = 0.5f
    var seed: Int = 1
    var nextStrikeAtSec: Float = 3.2f
}

/**
 * Silky Material 3 Weather Atmosphere Overlay:
 * - Pairs smooth, edge-feathered multi-layer atmospheric gradients (AGSL on Android 13+ or pure
 *   multi-stop radial/linear washes on API < 33 - zero hard-edged sun discs or jagged clouds)
 *   with delicate animated atmospheric particles (bokeh light motes, tapered rain streaks,
 *   glowing snow bokeh, soft frosted hail droplets, and distant sheet lightning).
 * - Exact frame-locked impact sync: ground splashes + micro-haptics fire on the exact impact frame.
 */
@Composable
fun WeatherAtmosphereOverlay(
    mode: WeatherEffectMode,
    modifier: Modifier = Modifier,
    intensity: Float = 0.75f,
    windStrength: Float = 0.55f,
    fogDepth: Float = 0.80f,
    enableHaptics: Boolean = false,
    onRaindropImpact: ((strength: Float, isDrizzle: Boolean, isHeavy: Boolean) -> Unit)? = null,
    onThunderPulse: (() -> Unit)? = null,
) {
    if (mode == WeatherEffectMode.OFF || mode == WeatherEffectMode.AUTO_LOCATION) return

    val context = LocalContext.current
    val perfTier = remember(context) { DevicePerformanceProfile.resolveTier(context) }
    val useAgslVolumetrics = remember(context) { DevicePerformanceProfile.supportsGpuShaders(context) }
    val isLowEndDevice = perfTier == DevicePerformanceTier.LOW_END

    val clampedIntensity = intensity.coerceIn(0.25f, 1.5f)
    val clampedWind = windStrength.coerceIn(0.0f, 1.5f)
    val clampedFogDepth = fogDepth.coerceIn(0.25f, 1.5f)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.45f

    val hasAtmosphereGradient = WeatherVolumetricRenderer.hasVolumetricLayer(mode, clampedFogDepth)

    val atmosphericShader = remember(useAgslVolumetrics, hasAtmosphereGradient) {
        if (useAgslVolumetrics && hasAtmosphereGradient && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            WeatherVolumetricRenderer.createRuntimeShaderOrNull()
        } else {
            null
        }
    }

    val particleCount = remember(mode, clampedIntensity, isLowEndDevice) {
        val base = when (mode) {
            WeatherEffectMode.CLEAR -> 7
            WeatherEffectMode.MOSTLY_CLEAR -> 6
            WeatherEffectMode.PARTLY_CLOUDY -> 5
            WeatherEffectMode.MOSTLY_CLOUDY, WeatherEffectMode.CLOUDY -> 0
            WeatherEffectMode.FOG -> 7
            WeatherEffectMode.WINDY -> 9
            WeatherEffectMode.DRIZZLE -> 12
            WeatherEffectMode.RAIN -> 16
            WeatherEffectMode.HEAVY_RAIN -> 22
            WeatherEffectMode.FREEZING_RAIN -> 18
            WeatherEffectMode.STORM -> 22
            WeatherEffectMode.STORM_HAIL -> 24
            WeatherEffectMode.SNOW -> 18
            WeatherEffectMode.BLIZZARD -> 24
            WeatherEffectMode.HAIL -> 14
            WeatherEffectMode.OFF, WeatherEffectMode.AUTO_LOCATION -> 0
        }
        if (base == 0) {
            0
        } else {
            val deviceScale = if (isLowEndDevice) 0.60f else 1.0f
            (base * clampedIntensity * deviceScale).toInt().coerceIn(3, if (isLowEndDevice) 18 else 30)
        }
    }

    val simRng = remember(mode) { Random(System.nanoTime() xor (mode.ordinal * 7919L)) }

    val particles = remember(mode, particleCount) {
        List(particleCount) { idx ->
            WeatherParticle().also { p ->
                resetParticle(p, mode, simRng, initialSpawn = true, index = idx, total = particleCount)
            }
        }
    }

    val isRainLike = mode == WeatherEffectMode.DRIZZLE ||
        mode == WeatherEffectMode.RAIN ||
        mode == WeatherEffectMode.HEAVY_RAIN ||
        mode == WeatherEffectMode.FREEZING_RAIN ||
        mode == WeatherEffectMode.STORM ||
        mode == WeatherEffectMode.STORM_HAIL ||
        mode == WeatherEffectMode.HAIL

    val splashPool = remember(mode, isLowEndDevice) {
        val size = if (isRainLike) (if (isLowEndDevice) 8 else 14) else 0
        List(size) { SplashRipple() }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val reusableVolumetricPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val splashThinStroke = remember { Stroke(width = 0.75f) }
    val splashMediumStroke = remember { Stroke(width = 1.05f) }

    val lightningBolt = remember(mode) { LightningBoltState() }
    val reusableBoltPath = remember { Path() }

    val simClock = remember(mode) {
        object {
            var lastNanos: Long = System.nanoTime()
            var elapsedSec: Float = 0f
            var nextSplashIdx: Int = 0
            var lastHapticNanos: Long = 0L
        }
    }

    val reducedMotion = LocalReducedMotion.current
    val frameTickState = remember { mutableLongStateOf(0L) }
    val isSlowGradientOnly = particleCount == 0
    val frameIntervalMs = if (isSlowGradientOnly) 66L else 40L
    LaunchedEffect(mode, frameIntervalMs, reducedMotion, lifecycleOwner) {
        if (reducedMotion) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            simClock.lastNanos = System.nanoTime()
            while (true) {
                delay(frameIntervalMs)
                frameTickState.longValue = System.nanoTime()
            }
        }
    }

    Canvas(modifier = modifier.graphicsLayer {}) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTickState.longValue
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val nowNanos = System.nanoTime()
        val rawDt = (nowNanos - simClock.lastNanos) / 1_000_000_000f
        simClock.lastNanos = nowNanos
        val dt = rawDt.coerceIn(0.001f, 0.050f)
        simClock.elapsedSec += dt
        val elapsedSec = simClock.elapsedSec

        val isStormMode = mode == WeatherEffectMode.STORM || mode == WeatherEffectMode.STORM_HAIL
        if (isStormMode) {
            if (elapsedSec >= lightningBolt.nextStrikeAtSec) {
                lightningBolt.activeFlash = 1.0f
                lightningBolt.originX = 0.20f + simRng.nextFloat() * 0.60f
                lightningBolt.seed = simRng.nextInt(1, 999_999)
                val cooldown = (5.5f + simRng.nextFloat() * 6.5f) / (0.75f + clampedIntensity * 0.30f)
                lightningBolt.nextStrikeAtSec = elapsedSec + cooldown
                if (enableHaptics) {
                    onThunderPulse?.invoke()
                }
            } else if (lightningBolt.activeFlash > 0f) {
                lightningBolt.activeFlash = (lightningBolt.activeFlash - dt * 3.2f).coerceAtLeast(0f)
            }
        } else {
            lightningBolt.activeFlash = 0f
        }

        // 1. SILKY MULTI-LAYER ATMOSPHERIC GRADIENTS & FEATHERED MIST RIBBONS (zero hard shapes!)
        if (hasAtmosphereGradient) {
            if (atmosphericShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                WeatherVolumetricRenderer.drawAgslVolumetricLayer(
                    drawScope = this,
                    shader = atmosphericShader,
                    reusablePaint = reusableVolumetricPaint,
                    mode = mode,
                    elapsedSec = elapsedSec,
                    fogDepth = clampedFogDepth,
                    intensity = clampedIntensity,
                    windStrength = clampedWind,
                    isDark = isDark,
                    lightningFlash = lightningBolt.activeFlash * 0.65f,
                )
            } else {
                WeatherVolumetricRenderer.drawFallbackGradientAtmosphere(
                    drawScope = this,
                    mode = mode,
                    elapsedSec = elapsedSec,
                    fogDepth = clampedFogDepth,
                    intensity = clampedIntensity,
                    windStrength = clampedWind,
                    isDark = isDark,
                    lightningFlash = lightningBolt.activeFlash * 0.65f,
                )
            }
        }

        // 2. DISTANT SOFT LIGHTNING FILAMENT FOR STORMS (no harsh flat full-screen rect)
        if (isStormMode && lightningBolt.activeFlash > 0.38f) {
            drawForkedLightningBolt(
                path = reusableBoltPath,
                originX = w * lightningBolt.originX,
                maxHeight = h * 0.42f,
                seed = lightningBolt.seed,
                alpha = (((lightningBolt.activeFlash - 0.38f) / 0.62f) * 0.38f).coerceIn(0f, 0.42f),
            )
        }

        // 3. DELICATE ANIMATED ATMOSPHERIC PARTICLES
        val gustWave = sin(elapsedSec * 0.60f) * 0.05f + sin(elapsedSec * 1.35f) * 0.025f
        val windX = (clampedWind - 0.15f) * 0.28f + gustWave * (0.35f + clampedWind)

        val rainColor = when (mode) {
            WeatherEffectMode.DRIZZLE -> if (isDark) Color(0xFFCCE2FA) else Color(0xFF476994)
            WeatherEffectMode.FREEZING_RAIN -> if (isDark) Color(0xFFD8F0FF) else Color(0xFF3A6A9C)
            WeatherEffectMode.STORM, WeatherEffectMode.STORM_HAIL -> if (isDark) Color(0xFFD6E8FF) else Color(0xFF2E5080)
            else -> if (isDark) Color(0xFFC2DCFF) else Color(0xFF355E90)
        }
        val snowColor = if (isDark) Color(0xFFF2F8FF) else Color(0xFF567494)
        val hailColor = if (isDark) Color(0xFFE6F4FF) else Color(0xFF6488AD)
        val windStreakColor = if (isDark) Color(0xFFDCEBFF) else Color(0xFF6B85A8)

        val minHapticIntervalNanos = when (mode) {
            WeatherEffectMode.DRIZZLE -> 230_000_000L
            WeatherEffectMode.RAIN -> 130_000_000L
            WeatherEffectMode.FREEZING_RAIN -> 110_000_000L
            WeatherEffectMode.HEAVY_RAIN -> 78_000_000L
            WeatherEffectMode.STORM, WeatherEffectMode.STORM_HAIL -> 68_000_000L
            WeatherEffectMode.HAIL -> 85_000_000L
            else -> Long.MAX_VALUE
        }

        for (i in particles.indices) {
            val p = particles[i]
            if (p.respawnDelay > 0f) {
                p.respawnDelay -= dt
                continue
            }

            when (mode) {
                WeatherEffectMode.CLEAR,
                WeatherEffectMode.MOSTLY_CLEAR,
                WeatherEffectMode.PARTLY_CLOUDY,
                WeatherEffectMode.FOG,
                -> {
                    p.x += (p.vx + windX * 0.07f) * dt
                    p.y += (p.vy + sin(elapsedSec * 0.65f + p.phase) * 0.007f) * dt
                    if (p.x > 1.08f) p.x = -0.06f
                    if (p.x < -0.08f) p.x = 1.06f
                    if (p.y < -0.06f) p.y = 1.04f
                    if (p.y > 1.08f) p.y = -0.04f

                    val twinkle = 0.50f + 0.50f * sin(elapsedSec * 1.4f + p.phase)
                    val moteColor = when (mode) {
                        WeatherEffectMode.FOG -> if (isDark) Color(0xFFD8E8F8) else Color(0xFFFFFFFF)
                        else -> if (isDark) Color(0xFFFFE5A8) else Color(0xFFFFC266)
                    }
                    val radiusPx = (p.length * (0.75f + p.depthLayer * 0.55f)).coerceIn(2.2f, 6.2f)
                    val alpha = (p.alpha * twinkle * clampedIntensity * 0.65f).coerceIn(0.02f, 0.20f)
                    val center = Offset(p.x * w, p.y * h)
                    // Zero-allocation two-tier bokeh circle
                    drawCircle(
                        color = moteColor.copy(alpha = alpha * 0.32f),
                        radius = radiusPx * 2.1f,
                        center = center,
                    )
                    drawCircle(
                        color = moteColor.copy(alpha = alpha),
                        radius = radiusPx * 0.95f,
                        center = center,
                    )
                }

                WeatherEffectMode.WINDY -> {
                    val speedBoost = 0.75f + clampedWind * 0.85f
                    p.x += p.vx * speedBoost * dt
                    p.y += (p.vy + sin(elapsedSec * 2.2f + p.phase) * 0.04f) * dt
                    if (p.x < -0.25f) {
                        resetParticle(p, mode, simRng, initialSpawn = false, index = i, total = particles.size)
                        continue
                    }
                    val startX = p.x * w
                    val startY = p.y * h
                    val ribbonLen = p.length * (0.85f + clampedWind * 0.55f)
                    val curveLift = sin(elapsedSec * 2.8f + p.phase) * 7f
                    val a = (p.alpha * clampedIntensity * 0.62f).coerceIn(0.04f, 0.24f)
                    val startPt = Offset(startX, startY)
                    val endPt = Offset(startX + ribbonLen, startY + curveLift)
                    drawLine(
                        color = windStreakColor.copy(alpha = a * 0.72f),
                        start = startPt,
                        end = endPt,
                        strokeWidth = p.strokeWidth * 1.25f,
                        cap = StrokeCap.Round,
                    )
                }

                WeatherEffectMode.SNOW,
                WeatherEffectMode.BLIZZARD,
                -> {
                    val isBlizzard = mode == WeatherEffectMode.BLIZZARD
                    val flutter = sin(elapsedSec * (if (isBlizzard) 3.2f else 1.6f) + p.phase) *
                        (if (isBlizzard) 0.08f else 0.045f)
                    val windDrift = if (isBlizzard) {
                        -(0.30f + clampedWind * 0.54f) * (0.65f + p.depthLayer * 0.65f)
                    } else {
                        -windX * (0.26f + p.depthLayer * 0.35f)
                    }
                    p.x += (p.vx + windDrift + flutter) * dt
                    p.y += p.vy * (if (isBlizzard) (1.0f + clampedWind * 0.32f) else 1.0f) * dt

                    if (p.y > 1.06f || p.x < -0.15f || p.x > 1.15f) {
                        resetParticle(p, mode, simRng, initialSpawn = false, index = i, total = particles.size)
                        continue
                    }

                    val cx = p.x * w
                    val cy = p.y * h
                    val r = p.strokeWidth * (0.72f + p.depthLayer * 0.52f)
                    val a = (p.alpha * clampedIntensity * 0.65f).coerceIn(0.06f, 0.44f)
                    if (isBlizzard && p.depthLayer > 0.48f) {
                        val tailDx = (8f + clampedWind * 13f) * p.depthLayer
                        val tailDy = -r * 2.1f
                        drawLine(
                            color = snowColor.copy(alpha = a * 0.78f),
                            start = Offset(cx + tailDx, cy + tailDy),
                            end = Offset(cx, cy),
                            strokeWidth = r.coerceIn(1.2f, 3.0f),
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val center = Offset(cx, cy)
                        drawCircle(
                            color = snowColor.copy(alpha = a * 0.34f),
                            radius = r * 2.1f,
                            center = center,
                        )
                        drawCircle(
                            color = snowColor.copy(alpha = a),
                            radius = r * 0.95f,
                            center = center,
                        )
                    }
                }

                WeatherEffectMode.HAIL,
                WeatherEffectMode.STORM_HAIL,
                -> {
                    val isHailstone = mode == WeatherEffectMode.HAIL || (i % 2 == 0)
                    if (isHailstone) {
                        val gravity = 2.55f
                        p.vy += gravity * dt
                        p.x += (p.vx - windX * 0.36f) * dt
                        p.y += p.vy * dt

                        if (p.y >= p.groundY) {
                            if (p.bounceCount == 0) {
                                p.y = p.groundY
                                p.vy = -p.vy * (0.34f + simRng.nextFloat() * 0.14f)
                                p.vx += (simRng.nextFloat() - 0.5f) * 0.42f
                                p.bounceCount = 1

                                if (splashPool.isNotEmpty()) {
                                    val splash = splashPool[simClock.nextSplashIdx % splashPool.size]
                                    simClock.nextSplashIdx++
                                    splash.x = p.x * w
                                    splash.y = p.groundY * h
                                    splash.progress = 0f
                                    splash.maxRadiusX = 9f + p.depthLayer * 9f
                                    splash.maxRadiusY = 3.2f + p.depthLayer * 2.8f
                                    splash.strength = 0.72f
                                    splash.dropletHeight = 8f
                                    splash.dropletSpread = 7f
                                }
                                if (enableHaptics && p.isHero && (nowNanos - simClock.lastHapticNanos) >= minHapticIntervalNanos) {
                                    simClock.lastHapticNanos = nowNanos
                                    onRaindropImpact?.invoke(
                                        (0.66f + p.depthLayer * 0.28f).coerceIn(0.45f, 1.0f),
                                        false,
                                        true,
                                    )
                                }
                            } else {
                                resetParticle(p, mode, simRng, initialSpawn = false, index = i, total = particles.size)
                                continue
                            }
                        }

                        val cx = p.x * w
                        val cy = p.y * h
                        val r = (p.strokeWidth * (0.80f + p.depthLayer * 0.50f)).coerceIn(2.0f, 4.8f)
                        val a = (p.alpha * clampedIntensity * 0.85f).coerceIn(0.20f, 0.78f)
                        val center = Offset(cx, cy)
                        // Zero-allocation frosted ice pellet
                        drawCircle(
                            color = hailColor.copy(alpha = a * 0.55f),
                            radius = r * 1.35f,
                            center = center,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = (a * 0.92f).coerceAtMost(0.92f)),
                            radius = r * 0.72f,
                            center = Offset(cx - r * 0.15f, cy - r * 0.15f),
                        )
                    } else {
                        val effectiveVx = p.vx - windX * (0.45f + clampedWind * 0.45f)
                        p.x += effectiveVx * dt
                        p.y += p.vy * 1.35f * dt
                        if (p.y >= p.groundY) {
                            resetParticle(p, mode, simRng, initialSpawn = false, index = i, total = particles.size)
                            continue
                        }
                        val endX = p.x * w
                        val endY = p.y * h
                        val streakScale = (16f + p.depthLayer * 18f)
                        val slantX = -(effectiveVx / p.vy.coerceAtLeast(0.3f)) * streakScale
                        drawLine(
                            color = rainColor.copy(alpha = (p.alpha * 0.55f * clampedIntensity).coerceIn(0.06f, 0.42f)),
                            start = Offset(endX + slantX, endY - streakScale),
                            end = Offset(endX, endY),
                            strokeWidth = (1.0f + p.depthLayer * 0.75f),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                WeatherEffectMode.DRIZZLE,
                WeatherEffectMode.RAIN,
                WeatherEffectMode.HEAVY_RAIN,
                WeatherEffectMode.FREEZING_RAIN,
                WeatherEffectMode.STORM,
                -> {
                    val isSleetPellet = mode == WeatherEffectMode.FREEZING_RAIN && (i % 3 == 0)
                    val effectiveVx = p.vx - windX * (0.35f + clampedWind * 0.45f)
                    p.x += effectiveVx * dt
                    p.y += p.vy * (if (isSleetPellet) 0.62f else 1f) * dt

                    if (p.y >= p.groundY) {
                        val impactX = p.x * w
                        val impactY = p.groundY * h

                        if (splashPool.isNotEmpty() && (p.isHero || mode != WeatherEffectMode.DRIZZLE)) {
                            val splash = splashPool[simClock.nextSplashIdx % splashPool.size]
                            simClock.nextSplashIdx++
                            splash.x = impactX
                            splash.y = impactY
                            splash.progress = 0f
                            val scale = when (mode) {
                                WeatherEffectMode.DRIZZLE -> 0.58f
                                WeatherEffectMode.RAIN, WeatherEffectMode.FREEZING_RAIN -> 0.90f
                                WeatherEffectMode.HEAVY_RAIN -> 1.15f
                                WeatherEffectMode.STORM -> 1.24f
                            }
                            splash.maxRadiusX = (10f + p.strokeWidth * 6f) * scale
                            splash.maxRadiusY = (3.0f + p.strokeWidth * 1.8f) * scale
                            splash.strength = (p.alpha * 1.7f).coerceIn(0.22f, 0.95f)
                            splash.dropletHeight = (7f + p.strokeWidth * 4.2f) * scale
                            splash.dropletSpread = (5.5f + p.strokeWidth * 3.2f) * scale
                        }

                        if (enableHaptics && p.isHero && (nowNanos - simClock.lastHapticNanos) >= minHapticIntervalNanos) {
                            simClock.lastHapticNanos = nowNanos
                            val dropStrength = when (mode) {
                                WeatherEffectMode.DRIZZLE -> (0.18f + p.depthLayer * 0.16f)
                                WeatherEffectMode.RAIN, WeatherEffectMode.FREEZING_RAIN -> (0.36f + p.depthLayer * 0.26f)
                                WeatherEffectMode.HEAVY_RAIN -> (0.58f + p.depthLayer * 0.30f)
                                WeatherEffectMode.STORM -> (0.68f + p.depthLayer * 0.30f)
                            } * clampedIntensity.coerceIn(0.6f, 1.25f)
                            onRaindropImpact?.invoke(
                                dropStrength.coerceIn(0.15f, 1.0f),
                                mode == WeatherEffectMode.DRIZZLE,
                                mode == WeatherEffectMode.HEAVY_RAIN || mode == WeatherEffectMode.STORM,
                            )
                        }

                        resetParticle(p, mode, simRng, initialSpawn = false, index = i, total = particles.size)
                        continue
                    }

                    if (p.x < -0.18f) p.x += 1.24f
                    if (p.x > 1.18f) p.x -= 1.24f

                    val endX = p.x * w
                    val endY = p.y * h
                    if (isSleetPellet) {
                        val r = (2.4f + p.depthLayer * 2.2f)
                        val a = (p.alpha * 1.15f * clampedIntensity).coerceIn(0.16f, 0.62f)
                        val center = Offset(endX, endY)
                        drawCircle(
                            color = snowColor.copy(alpha = a * 0.42f),
                            radius = r * 1.45f,
                            center = center,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = a),
                            radius = r * 0.72f,
                            center = center,
                        )
                    } else {
                        val streakScale = p.length * (0.70f + p.depthLayer * 0.48f)
                        val slantX = -(effectiveVx / p.vy.coerceAtLeast(0.3f)) * streakScale
                        val alpha = (p.alpha * clampedIntensity * 0.62f).coerceIn(0.04f, 0.34f)
                        drawLine(
                            color = rainColor.copy(alpha = alpha),
                            start = Offset(endX + slantX, endY - streakScale),
                            end = Offset(endX, endY),
                            strokeWidth = p.strokeWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                else -> Unit
            }
        }

        // 4. DELICATE GROUND IMPACT SPLASH RIPPLES
        if (splashPool.isNotEmpty()) {
            val splashTint = if (mode == WeatherEffectMode.HAIL || mode == WeatherEffectMode.STORM_HAIL) hailColor else rainColor
            for (s in splashPool) {
                if (s.progress >= 1f) continue
                s.progress += dt * 3.1f
                if (s.progress >= 1f) continue

                val t = s.progress
                val fade = (1f - t) * (1f - t)
                val rx = s.maxRadiusX * (0.28f + 0.72f * t)
                val ry = s.maxRadiusY * (0.30f + 0.70f * t)
                val ringAlpha = (0.34f * s.strength * fade * clampedIntensity).coerceIn(0f, 0.46f)

                drawOval(
                    color = splashTint.copy(alpha = ringAlpha),
                    topLeft = Offset(s.x - rx, s.y - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = if (t < 0.45f) splashMediumStroke else splashThinStroke,
                )

                val arcY = 4f * t * (1f - t) * s.dropletHeight
                val spreadX = t * s.dropletSpread
                val dropAlpha = (0.42f * s.strength * fade).coerceIn(0f, 0.48f)
                val dropRadius = (1.45f * (1f - t * 0.55f)).coerceAtLeast(0.55f)
                drawCircle(
                    color = splashTint.copy(alpha = dropAlpha),
                    radius = dropRadius,
                    center = Offset(s.x - spreadX, s.y - arcY),
                )
                drawCircle(
                    color = splashTint.copy(alpha = dropAlpha),
                    radius = dropRadius,
                    center = Offset(s.x + spreadX * 0.9f, s.y - arcY * 0.85f),
                )
            }
        }
    }
}

private fun DrawScope.drawForkedLightningBolt(
    path: Path,
    originX: Float,
    maxHeight: Float,
    seed: Int,
    alpha: Float,
) {
    val rng = Random(seed)
    path.reset()
    var cx = originX
    var cy = 0f
    path.moveTo(cx, cy)

    val segments = 8
    val stepY = maxHeight / segments
    val branchPoints = ArrayList<Pair<Offset, Float>>(3)

    for (seg in 1..segments) {
        val jitter = (rng.nextFloat() - 0.5f) * size.width * 0.11f
        cx = (cx + jitter).coerceIn(size.width * 0.08f, size.width * 0.92f)
        cy = stepY * seg
        path.lineTo(cx, cy)
        if (seg in 2..5 && rng.nextFloat() < 0.55f) {
            branchPoints.add(Offset(cx, cy) to if (rng.nextBoolean()) 1f else -1f)
        }
    }

    drawPath(
        path = path,
        color = Color(0xFF9EC5FF).copy(alpha = (alpha * 0.40f).coerceIn(0f, 0.50f)),
        style = BOLT_OUTER_STROKE,
    )
    drawPath(
        path = path,
        color = Color.White.copy(alpha = (alpha * 0.88f).coerceIn(0f, 0.92f)),
        style = BOLT_INNER_STROKE,
    )

    for ((start, dir) in branchPoints) {
        path.reset()
        var bx = start.x
        var by = start.y
        path.moveTo(bx, by)
        repeat(3) {
            bx += dir * (size.width * (0.024f + rng.nextFloat() * 0.042f))
            by += stepY * (0.55f + rng.nextFloat() * 0.42f)
            path.lineTo(bx, by)
        }
        drawPath(
            path = path,
            color = Color(0xFFB5D4FF).copy(alpha = (alpha * 0.30f).coerceIn(0f, 0.40f)),
            style = FORK_OUTER_STROKE,
        )
        drawPath(
            path = path,
            color = Color.White.copy(alpha = (alpha * 0.72f).coerceIn(0f, 0.80f)),
            style = FORK_INNER_STROKE,
        )
    }
}

private val BOLT_OUTER_STROKE = Stroke(width = 8.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val BOLT_INNER_STROKE = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val FORK_OUTER_STROKE = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val FORK_INNER_STROKE = Stroke(width = 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun resetParticle(
    p: WeatherParticle,
    mode: WeatherEffectMode,
    rng: Random,
    initialSpawn: Boolean,
    index: Int,
    total: Int,
) {
    val depth = rng.nextFloat()
    p.depthLayer = depth
    p.phase = rng.nextFloat() * 6.28318f
    p.bounceCount = 0
    p.isHero = depth > 0.66f

    when (mode) {
        WeatherEffectMode.CLEAR,
        WeatherEffectMode.MOSTLY_CLEAR,
        WeatherEffectMode.PARTLY_CLOUDY,
        WeatherEffectMode.FOG,
        -> {
            p.x = rng.nextFloat()
            p.y = rng.nextFloat()
            p.vx = (rng.nextFloat() - 0.35f) * 0.024f
            p.vy = -0.006f - rng.nextFloat() * 0.015f
            p.length = 2.0f + depth * 3.0f
            p.strokeWidth = p.length
            p.alpha = if (mode == WeatherEffectMode.FOG) 0.14f + depth * 0.15f else 0.16f + depth * 0.20f
            p.groundY = 1.05f
            p.respawnDelay = 0f
        }

        WeatherEffectMode.WINDY -> {
            p.x = if (initialSpawn) rng.nextFloat() * 1.2f else (1.05f + rng.nextFloat() * 0.25f)
            p.y = 0.08f + rng.nextFloat() * 0.78f
            p.vx = -(0.52f + depth * 0.62f)
            p.vy = (rng.nextFloat() - 0.5f) * 0.03f
            p.length = 52f + depth * 74f
            p.strokeWidth = 1.1f + depth * 1.3f
            p.alpha = 0.14f + depth * 0.22f
            p.groundY = 1.05f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.18f
        }

        WeatherEffectMode.DRIZZLE -> {
            p.x = -0.05f + rng.nextFloat() * 1.15f
            p.y = if (initialSpawn) rng.nextFloat() else (-0.08f - rng.nextFloat() * 0.20f)
            p.vx = -0.04f - rng.nextFloat() * 0.04f
            p.vy = 0.72f + depth * 0.52f
            p.length = 10f + depth * 12f
            p.strokeWidth = 0.85f + depth * 0.55f
            p.alpha = 0.16f + depth * 0.22f
            p.groundY = 0.72f + depth * 0.26f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.30f
        }

        WeatherEffectMode.RAIN,
        WeatherEffectMode.FREEZING_RAIN,
        -> {
            p.x = -0.06f + rng.nextFloat() * 1.18f
            p.y = if (initialSpawn) rng.nextFloat() else (-0.10f - rng.nextFloat() * 0.22f)
            p.vx = -0.06f - rng.nextFloat() * 0.06f
            p.vy = 1.15f + depth * 0.80f
            p.length = 16f + depth * 18f
            p.strokeWidth = 1.0f + depth * 0.85f
            p.alpha = 0.18f + depth * 0.28f
            p.groundY = 0.70f + depth * 0.28f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.18f
        }

        WeatherEffectMode.HEAVY_RAIN,
        WeatherEffectMode.STORM,
        -> {
            val stormMult = if (mode == WeatherEffectMode.STORM) 1.16f else 1.0f
            p.x = -0.08f + rng.nextFloat() * 1.24f
            p.y = if (initialSpawn) rng.nextFloat() else (-0.12f - rng.nextFloat() * 0.22f)
            p.vx = (-0.10f - rng.nextFloat() * 0.08f) * stormMult
            p.vy = (1.55f + depth * 1.05f) * stormMult
            p.length = (20f + depth * 22f) * stormMult
            p.strokeWidth = 1.15f + depth * 1.00f
            p.alpha = 0.22f + depth * 0.34f
            p.groundY = 0.68f + depth * 0.30f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.10f
        }

        WeatherEffectMode.SNOW -> {
            p.x = if (initialSpawn) (index.toFloat() / total.coerceAtLeast(1)) else (-0.05f + rng.nextFloat() * 1.15f)
            p.y = if (initialSpawn) rng.nextFloat() else (-0.06f - rng.nextFloat() * 0.16f)
            p.vx = (rng.nextFloat() - 0.5f) * 0.04f
            p.vy = 0.08f + depth * 0.14f
            p.length = 2.5f + depth * 3.5f
            p.strokeWidth = 1.8f + depth * 2.6f
            p.alpha = 0.24f + depth * 0.42f
            p.groundY = 1.05f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.25f
        }

        WeatherEffectMode.BLIZZARD -> {
            p.x = if (initialSpawn) rng.nextFloat() else (0.15f + rng.nextFloat() * 1.05f)
            p.y = if (initialSpawn) rng.nextFloat() else (-0.08f - rng.nextFloat() * 0.20f)
            p.vx = -0.18f - depth * 0.22f
            p.vy = 0.22f + depth * 0.36f
            p.length = 3.0f + depth * 4.2f
            p.strokeWidth = 1.6f + depth * 2.4f
            p.alpha = 0.26f + depth * 0.44f
            p.groundY = 1.05f
            p.respawnDelay = 0f
        }

        WeatherEffectMode.HAIL,
        WeatherEffectMode.STORM_HAIL,
        -> {
            p.x = -0.05f + rng.nextFloat() * 1.18f
            p.y = if (initialSpawn) rng.nextFloat() * 0.85f else (-0.08f - rng.nextFloat() * 0.25f)
            p.vx = -0.08f - rng.nextFloat() * 0.10f
            p.vy = 0.95f + depth * 0.70f
            p.length = 4.0f + depth * 4.0f
            p.strokeWidth = 2.2f + depth * 2.2f
            p.alpha = 0.38f + depth * 0.38f
            p.groundY = 0.72f + depth * 0.24f
            p.respawnDelay = if (initialSpawn) 0f else rng.nextFloat() * 0.22f
        }

        else -> {
            p.x = 0.5f
            p.y = -0.2f
            p.respawnDelay = 10f
        }
    }
}
