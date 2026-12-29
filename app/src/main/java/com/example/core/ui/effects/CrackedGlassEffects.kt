package com.example.core.ui.effects

import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Immutable 3D glass shard geometry used by both the Error Shatter and Mystery Reveal animations.
 * Pre-computed once at class load for zero per-frame allocations at 60/120fps.
 */
internal data class ShatterGlassShard(
    val verticesNorm: FloatArray,
    val cx: Float,
    val cy: Float,
    val vx: Float,
    val vy: Float,
    val spinZRadPerSec: Float,
    val tumbleXRadPerSec: Float,
    val tumbleYRadPerSec: Float,
    val tintAlpha: Float,
    val highlightBoost: Float,
    val isMicroSplinter: Boolean,
    val delaySec: Float,
)

/**
 * Immutable crack segment in normalized viewport space [-0.5..+0.5] radiating from an impact center.
 */
internal data class CrackSegment(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val thicknessFactor: Float,
    val revealThreshold: Float,
    val isPrimary: Boolean,
)

/**
 * Zero-allocation tempered cracked-glass & multi-layer 3D shattering glass effects:
 * 1. [drawCrackedCrimsonGlassError] - Replaces thin red rings with an atmospheric crimson backdrop,
 *    multi-branch tempered glass spiderweb cracks (dark depth shadow + sharp refractive specular rim),
 *    and detaching micro-shards tumbling with gravity.
 * 2. [drawComplexGlassShatter] - 42-piece multi-layer 3D shattering glass burst (large bevelled
 *    panels + medium wedges + sparkling diamond micro-splinters + specular tumble flashes).
 */
internal object CrackedGlassEffects {

    private val errorGlowStops = floatArrayOf(0f, 0.55f, 1f)
    private val flashGlowStops = floatArrayOf(0f, 0.42f, 1f)
    private val errorGlowMatrix = Matrix()
    private val flashGlowMatrix = Matrix()
    private var cachedErrorGlowRgb: Int = -1
    private var cachedErrorGlowShader: RadialGradient? = null

    private val flashRadialGradient: RadialGradient by lazy {
        RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                0xFFFFFFFF.toInt(),
                0xA5B8ECFF.toInt(),
                0x00000000,
            ),
            flashGlowStops,
            Shader.TileMode.CLAMP,
        )
    }

    private fun getOrCreateErrorGlowShader(rgb: Int): RadialGradient {
        val existing = cachedErrorGlowShader
        if (existing != null && cachedErrorGlowRgb == rgb) {
            return existing
        }
        val created = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                (0x44 shl 24) or rgb,
                (0x20 shl 24) or 0x6E0A14,
                0x00000000,
            ),
            errorGlowStops,
            Shader.TileMode.CLAMP,
        )
        cachedErrorGlowRgb = rgb
        cachedErrorGlowShader = created
        return created
    }

    private fun hashJitter(seed: Int, amp: Float): Float {
        val v = sin(seed * 12.9898f + 78.233f) * 43758.5453f
        return ((v - floor(v)) * 2f - 1f) * amp
    }

    /**
     * Physically grounded tempered-glass fracture graph radiating strictly from exact (0, 0) center:
     * 14 asymmetric primary radial cracks with 5 micro-jagged crystal propagation steps, fine forked
     * relief splinters, and partial concentric spiderweb arcs around the impact perimeter.
     */
    val errorCrackSegments: List<CrackSegment> by lazy {
        val originX = 0f
        val originY = 0f
        val rayCount = 14
        val stepCount = 5
        val ringPtsX = Array(stepCount) { FloatArray(rayCount) }
        val ringPtsY = Array(stepCount) { FloatArray(rayCount) }
        val ringRadii = floatArrayOf(0.085f, 0.165f, 0.255f, 0.355f, 0.465f)

        buildList {
            for (i in 0 until rayCount) {
                val baseAngle = (i.toFloat() / rayCount) * (2f * PI.toFloat()) +
                    hashJitter(i * 53 + 7, 0.10f)
                var prevX = originX
                var prevY = originY
                var curAngle = baseAngle
                for (step in 0 until stepCount) {
                    // Subtle crystalline kink along the fracture plane
                    curAngle += hashJitter(i * 31 + step * 17, 0.085f)
                    val rad = ringRadii[step] + hashJitter(i * 19 + step * 29, 0.022f)
                    val nx = originX + cos(curAngle) * rad
                    val ny = originY + sin(curAngle) * rad
                    ringPtsX[step][i] = nx
                    ringPtsY[step][i] = ny
                    add(
                        CrackSegment(
                            x0 = prevX,
                            y0 = prevY,
                            x1 = nx,
                            y1 = ny,
                            thicknessFactor = (0.95f - step * 0.165f).coerceAtLeast(0.24f),
                            revealThreshold = step * 0.13f + abs(hashJitter(i * 7 + step, 0.05f)),
                            isPrimary = step <= 2,
                        ),
                    )
                    // Fine micro-splinter fork along mid/outer glass stress planes
                    if (step in 1..3 && (i + step) % 2 == 0) {
                        val forkDir = if ((i + step) % 4 == 0) 1f else -1f
                        val forkAng = curAngle + forkDir * (0.36f + abs(hashJitter(i * 13 + step, 0.28f)))
                        val forkLen = 0.045f + abs(hashJitter(i * 43 + step * 11, 0.065f))
                        val fx = nx + cos(forkAng) * forkLen
                        val fy = ny + sin(forkAng) * forkLen
                        add(
                            CrackSegment(
                                x0 = nx,
                                y0 = ny,
                                x1 = fx,
                                y1 = fy,
                                thicknessFactor = (0.48f - step * 0.07f).coerceAtLeast(0.22f),
                                revealThreshold = 0.28f + step * 0.14f,
                                isPrimary = false,
                            ),
                        )
                    }
                    prevX = nx
                    prevY = ny
                }
            }

            // Concentric tempered-glass spiderweb stress rings linking adjacent radials
            for (step in 0..2) {
                for (i in 0 until rayCount) {
                    if ((i + step * 2) % 3 == 2) continue // Natural asymmetric stress relief gaps
                    val next = (i + 1) % rayCount
                    // Slight inward bow midpoint for authentic curved concentric glass fracture
                    val midX = (ringPtsX[step][i] + ringPtsX[step][next]) * 0.5f * 0.965f
                    val midY = (ringPtsY[step][i] + ringPtsY[step][next]) * 0.5f * 0.965f
                    val thick = when (step) {
                        0 -> 0.52f
                        1 -> 0.38f
                        else -> 0.26f
                    }
                    val thresh = 0.18f + step * 0.20f + abs(hashJitter(i * 11 + step, 0.06f))
                    add(
                        CrackSegment(
                            x0 = ringPtsX[step][i],
                            y0 = ringPtsY[step][i],
                            x1 = midX,
                            y1 = midY,
                            thicknessFactor = thick,
                            revealThreshold = thresh,
                            isPrimary = false,
                        ),
                    )
                    add(
                        CrackSegment(
                            x0 = midX,
                            y0 = midY,
                            x1 = ringPtsX[step][next],
                            y1 = ringPtsY[step][next],
                            thicknessFactor = thick,
                            revealThreshold = thresh + 0.03f,
                            isPrimary = false,
                        ),
                    )
                }
            }
        }
    }

    /**
     * 42-piece multi-layer 3D shattering glass geometry:
     * - 10 inner primary triangular crystal shards
     * - 14 outer quadrilateral bevelled glass panels
     * - 18 high-velocity sparkling diamond micro-splinters
     */
    val complexGlassShards: List<ShatterGlassShard> by lazy {
        val innerCount = 10
        val outerCount = 14
        val microCount = 18
        val originX = 0.02f
        val originY = -0.03f

        buildList {
            val innerPtsX = FloatArray(innerCount)
            val innerPtsY = FloatArray(innerCount)
            for (i in 0 until innerCount) {
                val baseAngle = (i.toFloat() / innerCount) * (2f * PI.toFloat())
                val a = baseAngle + hashJitter(i * 17 + 3, 0.13f)
                val rad = 0.23f + hashJitter(i * 23 + 7, 0.055f)
                innerPtsX[i] = (originX + cos(a) * rad).coerceIn(-0.46f, 0.46f)
                innerPtsY[i] = (originY + sin(a) * rad).coerceIn(-0.46f, 0.46f)
            }

            // Layer 1: Inner core triangular shards
            for (i in 0 until innerCount) {
                val next = (i + 1) % innerCount
                val verts = floatArrayOf(
                    originX, originY,
                    innerPtsX[i], innerPtsY[i],
                    innerPtsX[next], innerPtsY[next],
                )
                val cx = (verts[0] + verts[2] + verts[4]) / 3f
                val cy = (verts[1] + verts[3] + verts[5]) / 3f
                val dist = hypot(cx, cy).coerceAtLeast(0.05f)
                val speed = 1.25f + abs(hashJitter(i * 31 + 11, 0.85f))
                add(
                    ShatterGlassShard(
                        verticesNorm = verts,
                        cx = cx,
                        cy = cy,
                        vx = (cx / dist) * speed + hashJitter(i * 41, 0.30f),
                        vy = (cy / dist) * speed - 0.42f + hashJitter(i * 53, 0.25f),
                        spinZRadPerSec = hashJitter(i * 61 + 5, 6.8f),
                        tumbleXRadPerSec = hashJitter(i * 73 + 2, 7.5f),
                        tumbleYRadPerSec = hashJitter(i * 79 + 9, 6.2f),
                        tintAlpha = 0.82f + hashJitter(i * 71, 0.10f),
                        highlightBoost = 0.65f + abs(hashJitter(i * 83, 0.35f)),
                        isMicroSplinter = false,
                        delaySec = 0f,
                    ),
                )
            }

            // Layer 2: Outer bevelled quadrilateral glass panels
            val outerPtsX = FloatArray(outerCount)
            val outerPtsY = FloatArray(outerCount)
            for (i in 0 until outerCount) {
                val a = (i.toFloat() / outerCount) * (2f * PI.toFloat()) + hashJitter(i * 19 + 13, 0.08f)
                val dx = cos(a)
                val dy = sin(a)
                val tx = if (abs(dx) > 0.001f) 0.5f / abs(dx) else 10f
                val ty = if (abs(dy) > 0.001f) 0.5f / abs(dy) else 10f
                val t = min(tx, ty)
                outerPtsX[i] = (dx * t).coerceIn(-0.5f, 0.5f)
                outerPtsY[i] = (dy * t).coerceIn(-0.5f, 0.5f)
            }
            for (i in 0 until outerCount) {
                val next = (i + 1) % outerCount
                val innerIdxA = (i * innerCount) / outerCount
                val innerIdxB = ((next * innerCount) / outerCount) % innerCount
                val verts = floatArrayOf(
                    innerPtsX[innerIdxA], innerPtsY[innerIdxA],
                    outerPtsX[i], outerPtsY[i],
                    outerPtsX[next], outerPtsY[next],
                    innerPtsX[innerIdxB], innerPtsY[innerIdxB],
                )
                val cx = (verts[0] + verts[2] + verts[4] + verts[6]) / 4f
                val cy = (verts[1] + verts[3] + verts[5] + verts[7]) / 4f
                val dist = hypot(cx, cy).coerceAtLeast(0.08f)
                val speed = 1.65f + abs(hashJitter(i * 37 + 19, 1.05f))
                add(
                    ShatterGlassShard(
                        verticesNorm = verts,
                        cx = cx,
                        cy = cy,
                        vx = (cx / dist) * speed + hashJitter(i * 43, 0.35f),
                        vy = (cy / dist) * speed - 0.28f + hashJitter(i * 59, 0.30f),
                        spinZRadPerSec = hashJitter(i * 67 + 9, 4.9f),
                        tumbleXRadPerSec = hashJitter(i * 89 + 3, 5.4f),
                        tumbleYRadPerSec = hashJitter(i * 97 + 1, 4.6f),
                        tintAlpha = 0.72f + hashJitter(i * 73, 0.14f),
                        highlightBoost = 0.48f + abs(hashJitter(i * 89, 0.45f)),
                        isMicroSplinter = false,
                        delaySec = 0.025f,
                    ),
                )
            }

            // Layer 3: 18 high-speed sparkling diamond micro-splinters
            for (i in 0 until microCount) {
                val a = (i.toFloat() / microCount) * (2f * PI.toFloat()) + hashJitter(i * 29 + 41, 0.25f)
                val startRad = 0.04f + abs(hashJitter(i * 47 + 7, 0.20f))
                val cx = originX + cos(a) * startRad
                val cy = originY + sin(a) * startRad
                val sz = 0.022f + abs(hashJitter(i * 53 + 13, 0.024f))
                val verts = floatArrayOf(
                    cx, cy - sz,
                    cx + sz * 0.62f, cy,
                    cx, cy + sz * 1.15f,
                    cx - sz * 0.55f, cy + sz * 0.12f,
                )
                val speed = 2.05f + abs(hashJitter(i * 61 + 23, 1.45f))
                add(
                    ShatterGlassShard(
                        verticesNorm = verts,
                        cx = cx,
                        cy = cy,
                        vx = cos(a) * speed,
                        vy = sin(a) * speed - 0.55f,
                        spinZRadPerSec = hashJitter(i * 71 + 17, 11.5f),
                        tumbleXRadPerSec = hashJitter(i * 83 + 19, 13.0f),
                        tumbleYRadPerSec = hashJitter(i * 101 + 5, 10.5f),
                        tintAlpha = 0.90f,
                        highlightBoost = 0.95f,
                        isMicroSplinter = true,
                        delaySec = abs(hashJitter(i * 13, 0.05f)),
                    ),
                )
            }
        }
    }

    /**
     * Draws an atmospheric crimson backdrop with realistic cracked tempered glass and detaching
     * crimson/white glass splinters (replaces the old thin red concentric circles).
     */
    fun drawCrackedCrimsonGlassError(
        nc: AndroidCanvas,
        w: Float,
        h: Float,
        centerX: Float,
        centerY: Float,
        progress: Float,
        isPreview: Boolean,
        errorColorArgb: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        shardPath: AndroidPath,
    ) {
        val envelope = if (isPreview) {
            val inF = easeOutCubic((progress / 0.18f).coerceIn(0f, 1f))
            val outF = 1f - easeInOutCubic(((progress - 0.74f) / 0.26f).coerceIn(0f, 1f))
            inF * outF
        } else {
            easeOutCubic((progress / 0.28f).coerceIn(0f, 1f))
        }
        if (envelope <= 0.01f) return

        val rgb = errorColorArgb and 0x00FFFFFF
        val radius = (min(w, h) * 0.52f).coerceAtLeast(1f)

        // 1. Soft symmetrical crimson stress glow centered strictly behind the shield
        val prevShader = fillPaint.shader
        val prevAlpha = fillPaint.alpha
        val glowShader = getOrCreateErrorGlowShader(rgb)
        errorGlowMatrix.setScale(radius, radius)
        errorGlowMatrix.postTranslate(centerX, centerY)
        glowShader.setLocalMatrix(errorGlowMatrix)
        fillPaint.shader = glowShader
        fillPaint.alpha = (envelope * 255f).toInt().coerceIn(0, 255)
        nc.drawCircle(centerX, centerY, radius, fillPaint)
        fillPaint.alpha = prevAlpha
        fillPaint.shader = prevShader

        // 2. Subtle centered specular flash right at crack onset (first 20% of transition)
        val impactProgress = (progress / 0.20f).coerceIn(0f, 1f)
        if (impactProgress < 1f) {
            val flashAlpha = (1f - impactProgress).pow(2) * 0.24f * envelope
            fillPaint.color = ((flashAlpha * 255f).toInt().coerceIn(0, 255) shl 24) or 0xFFE6EA
            nc.drawCircle(centerX, centerY, radius * (0.24f + impactProgress * 0.20f), fillPaint)
        }

        // 3. Razor-fine realistic tempered-glass hairline fractures with optical refraction bevel
        val crackGrowth = if (isPreview) {
            easeOutCubic((progress / 0.30f).coerceIn(0f, 1f))
        } else {
            easeOutCubic((progress / 0.36f).coerceIn(0f, 1f))
        }
        val span = min(w, h) * 0.96f
        val baseStroke = (span * 0.0022f).coerceIn(0.95f, 1.85f)

        strokePaint.strokeCap = Paint.Cap.ROUND
        for (seg in errorCrackSegments) {
            val local = ((crackGrowth - seg.revealThreshold * 0.58f) / 0.42f).coerceIn(0f, 1f)
            if (local <= 0.01f) continue

            val x0 = centerX + seg.x0 * span
            val y0 = centerY + seg.y0 * span
            val x1 = centerX + (seg.x0 + (seg.x1 - seg.x0) * local) * span
            val y1 = centerY + (seg.y0 + (seg.y1 - seg.y0) * local) * span

            // Natural radial edge attenuation so outer fracture tips fade organically into glass
            val distNorm = hypot((seg.x1).toDouble(), (seg.y1).toDouble()).toFloat()
            val edgeFade = (1f - ((distNorm - 0.30f) / 0.22f).coerceIn(0f, 0.72f))

            // Fine dark internal refraction groove
            val shadowAlpha = (envelope * edgeFade * (if (seg.isPrimary) 150f else 95f)).toInt().coerceIn(0, 185)
            strokePaint.color = (shadowAlpha shl 24) or 0x1A0306
            strokePaint.strokeWidth = baseStroke * seg.thicknessFactor * 1.25f
            nc.drawLine(x0 + 0.75f, y0 + 0.95f, x1 + 0.75f, y1 + 0.95f, strokePaint)

            // Crisp razor-thin bright specular glass edge catching ambient light
            val edgeAlpha = (envelope * edgeFade * (if (seg.isPrimary) 195f else 125f)).toInt().coerceIn(0, 220)
            strokePaint.color = (edgeAlpha shl 24) or 0xFFF7F8
            strokePaint.strokeWidth = (baseStroke * seg.thicknessFactor * 0.62f).coerceAtLeast(0.55f)
            nc.drawLine(x0 - 0.35f, y0 - 0.35f, x1 - 0.35f, y1 - 0.35f, strokePaint)
        }
    }

    /**
     * Draws authentic tempered-glass spiderweb stress fractures over the Mystery "?" frosted pane
     * during suspense buildup so the glass visibly fractures into crystalline facets right before shattering.
     */
    fun drawMysterySpiderwebCracks(
        nc: AndroidCanvas,
        centerX: Float,
        centerY: Float,
        spanW: Float,
        spanH: Float,
        crackProgress: Float,
        strokePaint: Paint,
    ) {
        if (crackProgress <= 0.01f) return
        val span = min(spanW, spanH) * 1.12f
        val crackT = easeOutCubic(crackProgress)

        for (seg in errorCrackSegments) {
            val localSeg = ((crackT - seg.revealThreshold * 0.72f) / 0.24f).coerceIn(0f, 1f)
            if (localSeg <= 0.005f) continue

            val sx0 = centerX + seg.x0 * span
            val sy0 = centerY + seg.y0 * span
            val sx1 = centerX + (seg.x0 + (seg.x1 - seg.x0) * localSeg) * span
            val sy1 = centerY + (seg.y0 + (seg.y1 - seg.y0) * localSeg) * span

            // Deep dark refraction trench
            val shadowAlpha = (crackT * (if (seg.isPrimary) 170f else 115f)).toInt().coerceIn(0, 210)
            strokePaint.color = (shadowAlpha shl 24) or 0x060C18
            strokePaint.strokeWidth = (if (seg.isPrimary) 3.0f else 1.8f) * seg.thicknessFactor
            nc.drawLine(sx0 + 1.1f, sy0 + 1.4f, sx1 + 1.1f, sy1 + 1.4f, strokePaint)

            // Crisp ice-white specular glass cleavage highlight
            val rimAlpha = ((0.55f + 0.45f * crackT) * (if (seg.isPrimary) 245f else 195f)).toInt().coerceIn(0, 255)
            strokePaint.color = (rimAlpha shl 24) or 0xE8F7FF
            strokePaint.strokeWidth = (if (seg.isPrimary) 1.7f else 1.1f) * seg.thicknessFactor
            nc.drawLine(sx0, sy0, sx1, sy1, strokePaint)
        }
    }

    /**
     * Renders the upgraded 42-piece complex 3D crystalline glass shatter explosion for Mystery Reveal
     * with refractive dual shockwave rings, lingering impact web flash, bevelled translucent glass
     * panes, dynamic 3D specular glint, and high-velocity diamond splinters.
     */
    fun drawComplexGlassShatter(
        nc: AndroidCanvas,
        centerX: Float,
        centerY: Float,
        baseW: Float,
        baseH: Float,
        progress: Float,
        fillPaint: Paint,
        strokePaint: Paint,
        shardPath: AndroidPath,
    ) {
        // 1. Multi-layer crystalline impact flash + crisp expanding refractive shockwave rings
        if (progress < 0.48f) {
            val flashT = (progress / 0.48f).coerceIn(0f, 1f)
            val flashAlpha = (1f - flashT).pow(1.8f) * 0.78f
            val flashR = baseW * (0.34f + easeOutCubic(flashT) * 1.70f)
            val safeFlashR = flashR.coerceAtLeast(10f)
            val prevShader = fillPaint.shader
            val prevAlpha = fillPaint.alpha
            flashGlowMatrix.setScale(safeFlashR, safeFlashR)
            flashGlowMatrix.postTranslate(centerX, centerY)
            flashRadialGradient.setLocalMatrix(flashGlowMatrix)
            fillPaint.shader = flashRadialGradient
            fillPaint.alpha = (flashAlpha * 255f).toInt().coerceIn(0, 255)
            nc.drawCircle(centerX, centerY, safeFlashR, fillPaint)
            fillPaint.alpha = prevAlpha
            fillPaint.shader = prevShader

            // Dual razor-sharp refractive shockwave ripples
            val ringAlpha = ((1f - flashT).pow(1.4f) * 215f).toInt().coerceIn(0, 235)
            strokePaint.color = (ringAlpha shl 24) or 0xE6F7FF
            strokePaint.strokeWidth = (3.4f * (1f - flashT * 0.65f)).coerceAtLeast(1.0f)
            nc.drawCircle(centerX, centerY, baseW * (0.28f + easeOutCubic(flashT) * 1.25f), strokePaint)
        }

        // 2. 42 tumbling 3D frosted-crystal glass panels & sparkling micro-splinters
        val tSec = progress * 1.12f
        val shardFade = (1f - ((progress - 0.34f) / 0.66f).coerceIn(0f, 1f)).pow(1.25f)
        if (shardFade > 0.01f) {
            drawGlassShardParticles(
                nc = nc,
                centerX = centerX,
                centerY = centerY,
                baseW = baseW,
                baseH = baseH,
                tSec = tSec,
                shardFade = shardFade,
                bodyRgb = 0x2B4263,
                sheenRgb = 0xEAF8FF,
                rimRgb = 0xFFFFFF,
                onlyMicroAndInner = false,
                fillPaint = fillPaint,
                strokePaint = strokePaint,
                shardPath = shardPath,
            )
        }
    }

    private fun drawGlassShardParticles(
        nc: AndroidCanvas,
        centerX: Float,
        centerY: Float,
        baseW: Float,
        baseH: Float,
        tSec: Float,
        shardFade: Float,
        bodyRgb: Int,
        sheenRgb: Int,
        rimRgb: Int,
        onlyMicroAndInner: Boolean,
        fillPaint: Paint,
        strokePaint: Paint,
        shardPath: AndroidPath,
    ) {
        val gravity = 2.85f
        for (shard in complexGlassShards) {
            if (onlyMicroAndInner && !shard.isMicroSplinter && shard.verticesNorm.size > 6) {
                continue
            }
            val localT = (tSec - shard.delaySec).coerceAtLeast(0f)
            if (localT <= 0.001f) continue

            // Slight aerodynamic drag for organic glass deceleration
            val dragT = localT * (1f - 0.14f * min(localT, 1.2f))
            val dx = shard.vx * dragT * baseW
            val dy = (shard.vy * dragT + 0.5f * gravity * localT * localT) * baseH
            val angleDeg = Math.toDegrees((shard.spinZRadPerSec * localT).toDouble()).toFloat()
            val pivotX = centerX + shard.cx * baseW + dx
            val pivotY = centerY + shard.cy * baseH + dy

            // Simulated 3D foreshortening + specular glint flash when shard plane faces light
            val cosTx = cos(shard.tumbleXRadPerSec * localT)
            val cosTy = cos(shard.tumbleYRadPerSec * localT)
            val scaleX = (0.32f + 0.68f * abs(cosTy)).coerceIn(0.28f, 1.0f)
            val scaleY = (0.28f + 0.72f * abs(cosTx)).coerceIn(0.24f, 1.0f)
            val specularFlash = (abs(sin(shard.tumbleXRadPerSec * localT + shard.tumbleYRadPerSec * localT * 0.6f))).pow(5)

            nc.save()
            nc.translate(pivotX, pivotY)
            nc.rotate(angleDeg)
            nc.scale(scaleX, scaleY)

            shardPath.reset()
            val verts = shard.verticesNorm
            var i = 0
            while (i < verts.size) {
                val px = (verts[i] - shard.cx) * baseW
                val py = (verts[i + 1] - shard.cy) * baseH
                if (i == 0) shardPath.moveTo(px, py) else shardPath.lineTo(px, py)
                i += 2
            }
            shardPath.close()

            // Extruded glass edge bevel offset (gives tangible 3D thickness to shards)
            if (!shard.isMicroSplinter) {
                val bevelAlpha = (shardFade * 150f).toInt().coerceIn(0, 180)
                fillPaint.color = (bevelAlpha shl 24) or 0x0A101A
                nc.save()
                nc.translate(2.5f, 3.2f)
                nc.drawPath(shardPath, fillPaint)
                nc.restore()
            }

            // Translucent tinted crystal body
            val bodyAlpha = (shard.tintAlpha * shardFade * if (shard.isMicroSplinter) 165f else 205f)
                .toInt().coerceIn(0, 230)
            fillPaint.color = (bodyAlpha shl 24) or bodyRgb
            nc.drawPath(shardPath, fillPaint)

            // Dynamic refractive light glint flash as shard tumbles in 3D
            val sheenAlpha = ((shard.highlightBoost * 0.55f + specularFlash * 0.95f) * shardFade * 170f)
                .toInt().coerceIn(0, 225)
            fillPaint.color = (sheenAlpha shl 24) or sheenRgb
            nc.drawPath(shardPath, fillPaint)

            // Razor-sharp glass rim highlight
            val rimAlpha = ((0.70f + specularFlash * 0.30f) * shardFade * 245f).toInt().coerceIn(0, 255)
            strokePaint.color = (rimAlpha shl 24) or rimRgb
            strokePaint.strokeWidth = if (shard.isMicroSplinter) 1.5f else 2.2f
            nc.drawPath(shardPath, strokePaint)

            nc.restore()
        }
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }
}

/**
 * Reusable atmospheric crimson cracked tempered-glass backdrop rendered behind the shield
 * during connection errors (both on HomeScreen when flag backdrop is off, and in the
 * "Shield & Wave" Appearance settings preview).
 */
@Composable
fun CrackedErrorGlassBackdrop(
    isError: Boolean,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false,
    centerYFraction: Float = 0.50f,
) {
    if (!isError) return

    val errorArgb = MaterialTheme.colorScheme.error.toArgb()
    val progress = remember { Animatable(0f) }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val strokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val shardPath = remember { AndroidPath() }

    LaunchedEffect(isError, isPreview) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (isPreview) 1350 else 1700,
                easing = LinearEasing,
            ),
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        drawIntoCanvas { composeCanvas ->
            CrackedGlassEffects.drawCrackedCrimsonGlassError(
                nc = composeCanvas.nativeCanvas,
                w = w,
                h = h,
                centerX = w * 0.5f,
                centerY = h * centerYFraction,
                progress = progress.value,
                isPreview = isPreview,
                errorColorArgb = errorArgb,
                fillPaint = fillPaint,
                strokePaint = strokePaint,
                shardPath = shardPath,
            )
        }
    }
}
