package com.example.feature.home

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import com.example.domain.model.WeatherEffectMode
import kotlin.math.cos
import kotlin.math.sin

/**
 * Silky, modern Material 3 atmospheric gradient & feathered mist renderer:
 * - Zero jagged/polygonal cloud silhouettes, zero boxy bitmap tiles, zero hard-edged sun discs.
 * - Uses smooth low-frequency harmonic silk-flow AGSL gradients on Android 13+ and pure
 *   multi-stop Gaussian radial/linear atmospheric washes on API < 33 and low-end devices.
 * - Every wash tapers smoothly to exact 0.0 alpha well inside the viewport edges (zero seams).
 */
internal object WeatherVolumetricRenderer {

    fun isOptionalMistBlendMode(mode: WeatherEffectMode): Boolean = when (mode) {
        WeatherEffectMode.RAIN,
        WeatherEffectMode.HEAVY_RAIN,
        WeatherEffectMode.SNOW,
        WeatherEffectMode.HAIL,
        -> true
        else -> false
    }

    fun hasVolumetricLayer(mode: WeatherEffectMode, fogDepth: Float = 0.80f): Boolean = when (mode) {
        WeatherEffectMode.OFF,
        WeatherEffectMode.AUTO_LOCATION,
        -> false
        WeatherEffectMode.CLEAR,
        WeatherEffectMode.MOSTLY_CLEAR,
        WeatherEffectMode.PARTLY_CLOUDY,
        WeatherEffectMode.MOSTLY_CLOUDY,
        WeatherEffectMode.CLOUDY,
        WeatherEffectMode.FOG,
        WeatherEffectMode.STORM,
        WeatherEffectMode.STORM_HAIL,
        WeatherEffectMode.BLIZZARD,
        WeatherEffectMode.DRIZZLE,
        WeatherEffectMode.FREEZING_RAIN,
        WeatherEffectMode.WINDY,
        -> true
        WeatherEffectMode.RAIN,
        WeatherEffectMode.HEAVY_RAIN,
        WeatherEffectMode.SNOW,
        WeatherEffectMode.HAIL,
        -> fogDepth > 0.30f
    }

    fun modeKindFloat(mode: WeatherEffectMode): Float = when (mode) {
        WeatherEffectMode.FOG -> 0f
        WeatherEffectMode.CLOUDY -> 1f
        WeatherEffectMode.PARTLY_CLOUDY -> 2f
        WeatherEffectMode.STORM, WeatherEffectMode.STORM_HAIL -> 3f
        WeatherEffectMode.BLIZZARD -> 4f
        WeatherEffectMode.DRIZZLE, WeatherEffectMode.FREEZING_RAIN, WeatherEffectMode.RAIN, WeatherEffectMode.HEAVY_RAIN -> 5f
        WeatherEffectMode.MOSTLY_CLOUDY -> 6f
        WeatherEffectMode.MOSTLY_CLEAR, WeatherEffectMode.CLEAR -> 7f
        WeatherEffectMode.WINDY -> 8f
        WeatherEffectMode.SNOW, WeatherEffectMode.HAIL -> 9f
        WeatherEffectMode.OFF, WeatherEffectMode.AUTO_LOCATION -> 0f
    }

    /**
     * Silky harmonic atmospheric gradient AGSL shader (API 33+):
     * Blends large-scale sinusoidal silk light curtains and ultra-soft feathered mist ribbons
     * with smooth quintic falloff to 0.0 alpha - never jagged, noisy, or boxy.
     */
    private const val SILKY_ATMOSPHERE_AGSL = """
        uniform float2 resolution;
        uniform float time;
        uniform float modeKind;
        uniform float density;
        uniform float windSpeed;
        uniform float isDark;
        uniform float lightningFlash;

        float softBlob(float2 uv, float2 center, float2 radii) {
            float2 d = (uv - center) / max(radii, float2(0.001));
            float r2 = dot(d, d);
            return exp(-r2 * 1.45);
        }

        half4 main(float2 fragCoord) {
            float2 safeRes = max(resolution, float2(1.0, 1.0));
            float2 uv = fragCoord / safeRes;

            float isFog = step(abs(modeKind - 0.0), 0.4);
            float isCloudy = step(abs(modeKind - 1.0), 0.4);
            float isPartly = step(abs(modeKind - 2.0), 0.4);
            float isStorm = step(abs(modeKind - 3.0), 0.4);
            float isBlizzard = step(abs(modeKind - 4.0), 0.4);
            float isRain = step(abs(modeKind - 5.0), 0.4);
            float isMostlyCloudy = step(abs(modeKind - 6.0), 0.4);
            float isClear = step(abs(modeKind - 7.0), 0.4);
            float isWindy = step(abs(modeKind - 8.0), 0.4);
            float isSnow = step(abs(modeKind - 9.0), 0.4);

            // Curated Material 3 atmospheric palettes (top wash, mid ribbon, warm/cool accent)
            float3 colA = mix(float3(0.76, 0.86, 0.98), float3(0.30, 0.44, 0.68), isDark);
            float3 colB = mix(float3(0.86, 0.92, 0.99), float3(0.42, 0.56, 0.78), isDark);
            float3 colC = mix(float3(0.92, 0.96, 1.00), float3(0.24, 0.36, 0.58), isDark);

            // CLEAR / MOSTLY_CLEAR: gentle golden-peach & sky-azure diffused wash (zero circular disc!)
            colA = mix(colA, mix(float3(1.00, 0.87, 0.64), float3(0.95, 0.72, 0.44), isDark), isClear);
            colB = mix(colB, mix(float3(0.76, 0.90, 1.00), float3(0.32, 0.52, 0.82), isDark), isClear);
            colC = mix(colC, mix(float3(1.00, 0.93, 0.78), float3(0.56, 0.46, 0.72), isDark), isClear);

            // PARTLY_CLOUDY: warm pearlescent sky + airy silver-blue mist
            colA = mix(colA, mix(float3(0.96, 0.92, 0.84), float3(0.46, 0.58, 0.78), isDark), isPartly);
            colB = mix(colB, mix(float3(0.78, 0.89, 0.99), float3(0.34, 0.48, 0.70), isDark), isPartly);

            // CLOUDY / MOSTLY_CLOUDY: calm pearl-lavender & slate mist curtains
            float overcast = max(isCloudy, isMostlyCloudy);
            colA = mix(colA, mix(float3(0.80, 0.85, 0.93), float3(0.36, 0.44, 0.60), isDark), overcast);
            colB = mix(colB, mix(float3(0.87, 0.90, 0.96), float3(0.46, 0.54, 0.70), isDark), overcast);
            colC = mix(colC, mix(float3(0.75, 0.82, 0.92), float3(0.28, 0.36, 0.52), isDark), overcast);

            // FOG: silky luminous mist ribbons
            colA = mix(colA, mix(float3(0.88, 0.93, 0.98), float3(0.50, 0.62, 0.76), isDark), isFog);
            colB = mix(colB, mix(float3(0.94, 0.97, 1.00), float3(0.62, 0.74, 0.86), isDark), isFog);
            colC = mix(colC, mix(float3(0.84, 0.90, 0.96), float3(0.40, 0.52, 0.66), isDark), isFog);

            // RAIN / DRIZZLE: cool atmospheric indigo-teal wash
            colA = mix(colA, mix(float3(0.64, 0.79, 0.95), float3(0.24, 0.40, 0.66), isDark), isRain);
            colB = mix(colB, mix(float3(0.74, 0.88, 0.96), float3(0.22, 0.48, 0.64), isDark), isRain);

            // STORM: deep cobalt-indigo twilight canopy
            colA = mix(colA, mix(float3(0.46, 0.56, 0.74), float3(0.22, 0.28, 0.48), isDark), isStorm);
            colB = mix(colB, mix(float3(0.58, 0.66, 0.82), float3(0.30, 0.36, 0.58), isDark), isStorm);
            colC = mix(colC, mix(float3(0.42, 0.52, 0.72), float3(0.18, 0.24, 0.42), isDark), isStorm);

            // SNOW / BLIZZARD / WINDY: glacial silver-ice mist
            float icy = max(max(isSnow, isBlizzard), isWindy);
            colA = mix(colA, mix(float3(0.82, 0.92, 1.00), float3(0.44, 0.62, 0.84), isDark), icy);
            colB = mix(colB, mix(float3(0.92, 0.97, 1.00), float3(0.58, 0.74, 0.92), isDark), icy);

            float flow = time * (0.14 + windSpeed * 0.22) * (1.0 + isWindy * 0.9 + isBlizzard * 0.5);

            // Three overlapping silky drifting Gaussian gradient washes (100% smooth, zero sharp edges)
            float2 c1 = float2(
                0.24 + 0.20 * sin(flow * 0.55),
                mix(0.12, 0.26, isFog) + 0.06 * cos(flow * 0.42)
            );
            float2 c2 = float2(
                0.76 + 0.18 * cos(flow * 0.48 + 1.3),
                mix(0.10, 0.44, isFog) + 0.07 * sin(flow * 0.38 + 0.8)
            );
            float2 c3 = float2(
                0.50 + 0.26 * sin(flow * 0.34 + 2.4),
                mix(0.24, 0.62, max(isFog, isBlizzard)) + 0.06 * cos(flow * 0.30)
            );

            // Soft organic silk wave modulation (pure low-frequency cosines - no blocky noise)
            float silkWave1 = 0.5 + 0.5 * sin(uv.x * 3.1 - flow * 0.85 + sin(uv.y * 2.4 + flow * 0.35) * 0.8);
            float silkWave2 = 0.5 + 0.5 * cos(uv.x * 2.3 + flow * 0.62 - uv.y * 2.1);

            float b1 = softBlob(uv, c1, float2(0.72, 0.44));
            float b2 = softBlob(uv, c2, float2(0.76, 0.48));
            float b3 = softBlob(uv, c3, float2(0.84, 0.52));

            // Smooth vertical envelope fading gracefully to exact 0.0 before bottom edge
            float topFade = 1.0 - smoothstep(0.08, 0.78, uv.y);
            topFade = topFade * topFade;
            float fogEnvelope = smoothstep(0.0, 0.18, uv.y) * (1.0 - smoothstep(0.55, 0.96, uv.y)) * 0.82
                + (1.0 - smoothstep(0.0, 0.52, uv.y)) * 0.45;
            float env = mix(topFade, clamp(fogEnvelope, 0.0, 1.0), max(isFog, isBlizzard * 0.65));

            // Combine washes smoothly
            float w1 = b1 * (0.68 + 0.32 * silkWave1);
            float w2 = b2 * (0.68 + 0.32 * silkWave2);
            float w3 = b3 * (0.55 + 0.45 * silkWave1 * silkWave2) * mix(0.48, 0.92, max(isFog, overcast));

            float weightSum = max(w1 + w2 + w3, 0.0001);
            float3 gradCol = (colA * w1 + colB * w2 + colC * w3) / weightSum;

            // Soft feathered mist ribbon for Fog / Cloudy / Windy / Blizzard
            float ribbonMask = smoothstep(0.15, 0.85, silkWave1 * 0.6 + silkWave2 * 0.4) * env;
            float baseStrength = clamp((w1 * 0.46 + w2 * 0.42 + w3 * 0.32) * env + ribbonMask * 0.14 * max(isFog, isWindy), 0.0, 1.0);

            // Soft diffused storm sheet-lightning bloom (wide radial, never a hard rectangle)
            if (isStorm > 0.5 && lightningFlash > 0.01) {
                float boltBloom = softBlob(uv, float2(0.52, 0.16), float2(0.85, 0.55)) * lightningFlash * 0.55;
                gradCol = mix(gradCol, float3(0.90, 0.95, 1.00), clamp(boltBloom, 0.0, 0.75));
                baseStrength = clamp(baseStrength + boltBloom * 0.35, 0.0, 1.0);
            }

            // Guarantee smooth 0.0 alpha near bottom edge so there is NEVER a cutoff seam
            float bottomGuard = 1.0 - smoothstep(0.76, 0.98, uv.y);
            float modeCap = mix(0.24, 0.30, max(isFog, isStorm));
            modeCap = mix(modeCap, 0.21, isClear);
            float finalA = clamp(baseStrength * density * 0.30 * bottomGuard, 0.0, modeCap);
            return half4(half3(gradCol * finalA), half(finalA));
        }
    """

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShaderOrNull(): RuntimeShader? = runCatching {
        RuntimeShader(SILKY_ATMOSPHERE_AGSL)
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun drawAgslVolumetricLayer(
        drawScope: DrawScope,
        shader: RuntimeShader,
        reusablePaint: Paint,
        mode: WeatherEffectMode,
        elapsedSec: Float,
        fogDepth: Float,
        intensity: Float,
        windStrength: Float,
        isDark: Boolean,
        lightningFlash: Float,
    ) {
        val w = drawScope.size.width
        val h = drawScope.size.height
        if (w <= 2f || h <= 2f) return

        val effectiveDensity = if (isOptionalMistBlendMode(mode)) {
            ((fogDepth - 0.22f) * 0.78f * (0.65f + intensity * 0.35f)).coerceIn(0.10f, 1.05f)
        } else {
            (fogDepth * (0.65f + intensity * 0.38f)).coerceIn(0.26f, 1.25f)
        }
        if (effectiveDensity <= 0.01f) return

        shader.setFloatUniform("resolution", w, h)
        shader.setFloatUniform("time", elapsedSec)
        shader.setFloatUniform("modeKind", modeKindFloat(mode))
        shader.setFloatUniform("density", effectiveDensity)
        shader.setFloatUniform("windSpeed", windStrength.coerceIn(0f, 1.6f))
        shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
        shader.setFloatUniform("lightningFlash", lightningFlash.coerceIn(0f, 1f))
        reusablePaint.shader = shader

        drawScope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, w, h, reusablePaint)
        }
    }

    /**
     * Pure multi-stop radial & linear silky atmospheric gradient fallback for API < 33 and low-end devices.
     * Uses smooth 5-stop Gaussian falloffs that always reach exact Color.Transparent inside the canvas
     * - zero hard edges, zero circles, zero bitmap tiles.
     */
    fun drawFallbackGradientAtmosphere(
        drawScope: DrawScope,
        mode: WeatherEffectMode,
        elapsedSec: Float,
        fogDepth: Float,
        intensity: Float,
        windStrength: Float,
        isDark: Boolean,
        lightningFlash: Float,
    ) {
        val w = drawScope.size.width
        val h = drawScope.size.height
        if (w <= 2f || h <= 2f) return

        val (colA, colB, colC) = when (mode) {
            WeatherEffectMode.CLEAR, WeatherEffectMode.MOSTLY_CLEAR -> if (isDark) {
                Triple(Color(0xFFF2B870), Color(0xFF5284D1), Color(0xFF8F75B8))
            } else {
                Triple(Color(0xFFFFDE9E), Color(0xFFC2E6FF), Color(0xFFFFEECA))
            }
            WeatherEffectMode.PARTLY_CLOUDY -> if (isDark) {
                Triple(Color(0xFF7594C7), Color(0xFF577AB3), Color(0xFF9EB5D9))
            } else {
                Triple(Color(0xFFF5EBD6), Color(0xFFC7E3FC), Color(0xFFE3ECF8))
            }
            WeatherEffectMode.CLOUDY, WeatherEffectMode.MOSTLY_CLOUDY -> if (isDark) {
                Triple(Color(0xFF5C7099), Color(0xFF758AB3), Color(0xFF475C85))
            } else {
                Triple(Color(0xFFCCD9ED), Color(0xFFDEE6F5), Color(0xFFBFCFE8))
            }
            WeatherEffectMode.FOG -> if (isDark) {
                Triple(Color(0xFF809EC2), Color(0xFF9EBADC), Color(0xFF6685A8))
            } else {
                Triple(Color(0xFFE0EDF9), Color(0xFFF0F7FF), Color(0xFFD6E6F5))
            }
            WeatherEffectMode.STORM, WeatherEffectMode.STORM_HAIL -> if (isDark) {
                Triple(Color(0xFF38477A), Color(0xFF4D5C94), Color(0xFF2E3D6B))
            } else {
                Triple(Color(0xFF758FBD), Color(0xFF94A8D1), Color(0xFF6B85B8))
            }
            WeatherEffectMode.SNOW, WeatherEffectMode.BLIZZARD, WeatherEffectMode.WINDY -> if (isDark) {
                Triple(Color(0xFF709ED6), Color(0xFF94BCEB), Color(0xFF5E88C2))
            } else {
                Triple(Color(0xFFD1EBFF), Color(0xFFEBF7FF), Color(0xFFC2E0FC))
            }
            else -> if (isDark) {
                Triple(Color(0xFF3D66A8), Color(0xFF387AA3), Color(0xFF2E528F))
            } else {
                Triple(Color(0xFFA3C9F2), Color(0xFFBDE0F5), Color(0xFF94BEEB))
            }
        }

        val depthScale = (fogDepth * (0.65f + intensity * 0.35f)).coerceIn(0.28f, 1.15f)
        val peakAlpha = when (mode) {
            WeatherEffectMode.CLEAR, WeatherEffectMode.MOSTLY_CLEAR -> 0.16f
            WeatherEffectMode.FOG -> 0.24f
            WeatherEffectMode.STORM, WeatherEffectMode.STORM_HAIL -> 0.25f
            else -> 0.20f
        } * depthScale

        val flow = elapsedSec * (0.16f + windStrength * 0.22f)

        with(drawScope) {
            // 1. Seamless upper sky gradient curtain fading to exact 0 alpha
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to colA.copy(alpha = (peakAlpha * 0.72f).coerceIn(0f, 0.24f)),
                        0.32f to colB.copy(alpha = (peakAlpha * 0.38f).coerceIn(0f, 0.14f)),
                        0.68f to colC.copy(alpha = (peakAlpha * 0.10f).coerceIn(0f, 0.05f)),
                        0.94f to Color.Transparent,
                        1.00f to Color.Transparent,
                    ),
                ),
            )

            // 2. Drifting left-upper silky wash
            val c1 = Offset(
                x = w * (0.26f + 0.16f * sin(flow * 0.55f)),
                y = h * (if (mode == WeatherEffectMode.FOG) 0.24f else 0.12f),
            )
            val r1 = (w * 0.82f).coerceAtLeast(1f)
            scale(scaleX = 1.25f, scaleY = 0.76f, pivot = c1) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to colA.copy(alpha = (peakAlpha * 0.85f).coerceIn(0f, 0.26f)),
                            0.28f to colA.copy(alpha = (peakAlpha * 0.52f).coerceIn(0f, 0.18f)),
                            0.58f to colB.copy(alpha = (peakAlpha * 0.20f).coerceIn(0f, 0.08f)),
                            0.84f to colB.copy(alpha = (peakAlpha * 0.04f).coerceIn(0f, 0.02f)),
                            1.00f to Color.Transparent,
                        ),
                        center = c1,
                        radius = r1,
                    ),
                    radius = r1,
                    center = c1,
                )
            }

            // 3. Drifting right-upper silky wash
            val c2 = Offset(
                x = w * (0.74f + 0.15f * cos(flow * 0.46f + 1.2f)),
                y = h * (if (mode == WeatherEffectMode.FOG) 0.44f else 0.16f),
            )
            val r2 = (w * 0.86f).coerceAtLeast(1f)
            scale(scaleX = 1.22f, scaleY = 0.78f, pivot = c2) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to colB.copy(alpha = (peakAlpha * 0.78f).coerceIn(0f, 0.24f)),
                            0.30f to colB.copy(alpha = (peakAlpha * 0.46f).coerceIn(0f, 0.16f)),
                            0.62f to colC.copy(alpha = (peakAlpha * 0.16f).coerceIn(0f, 0.07f)),
                            0.86f to colC.copy(alpha = (peakAlpha * 0.03f).coerceIn(0f, 0.02f)),
                            1.00f to Color.Transparent,
                        ),
                        center = c2,
                        radius = r2,
                    ),
                    radius = r2,
                    center = c2,
                )
            }

            // 4. Soft diffused sheet-lightning bloom for storms
            if ((mode == WeatherEffectMode.STORM || mode == WeatherEffectMode.STORM_HAIL) && lightningFlash > 0.02f) {
                val boltCenter = Offset(w * 0.52f, h * 0.14f)
                val boltR = (w * 0.95f).coerceAtLeast(1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFE6F0FF).copy(alpha = (lightningFlash * 0.24f).coerceIn(0f, 0.26f)),
                            0.45f to Color(0xFFBBD4FF).copy(alpha = (lightningFlash * 0.10f).coerceIn(0f, 0.12f)),
                            1.00f to Color.Transparent,
                        ),
                        center = boltCenter,
                        radius = boltR,
                    ),
                    radius = boltR,
                    center = boltCenter,
                )
            }
        }
    }
}
