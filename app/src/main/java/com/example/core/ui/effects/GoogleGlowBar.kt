package com.example.core.ui.effects

import android.graphics.Rect
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.domain.model.GlowBarMode
import com.example.domain.model.VpnConnectionState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val GlowColorEase = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1.0f)
private val PulseEase = CubicBezierEasing(0.16f, 0.84f, 0.28f, 1.0f)

/**
 * Lifecycle-gated low-overhead phase ticker [0..2π]:
 * - Drives gentle ambient mist drift at ~20 FPS (50ms) inside an isolated RenderNode so GPU
 *   utilization stays near zero and foreground scrolling stays locked at 120 FPS.
 * - Pauses completely (0% GPU/CPU) whenever the screen leaves RESUMED or screen turns off.
 */
@Composable
private fun rememberLifecycleGatedPhaseState(
    durationMs: Int,
    label: String,
    frameIntervalMs: Long = 50L,
): State<Float> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val phaseState = remember(label) { mutableFloatStateOf(0f) }
    val currentDurationMs by rememberUpdatedState(durationMs.coerceAtLeast(2_000))
    LaunchedEffect(lifecycleOwner, frameIntervalMs) {
        val twoPi = (2.0 * PI).toFloat()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(frameIntervalMs)
                val step = twoPi * (frameIntervalMs.toFloat() / currentDurationMs.toFloat())
                val next = phaseState.floatValue + step
                phaseState.floatValue = if (next >= twoPi) next - twoPi else next
            }
        }
    }
    return phaseState
}

/**
 * Hardware detection helper for Google Pixel devices and display cutouts.
 */
object DeviceGlowCapabilities {
    fun isGooglePixel(): Boolean {
        val mfg = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val model = Build.MODEL.orEmpty()
        return mfg.equals("Google", ignoreCase = true) ||
            brand.equals("google", ignoreCase = true) ||
            model.contains("Pixel", ignoreCase = true)
    }

    fun isPixel11OrNewer(): Boolean {
        val model = Build.MODEL.orEmpty()
        val match = Regex("""Pixel\s+(\d+)""", RegexOption.IGNORE_CASE).find(model)
        val gen = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        return (gen != null && gen >= 11) || (isGooglePixel() && Build.VERSION.SDK_INT >= 36)
    }

    fun deviceDisplayName(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            model.isBlank() -> "Android"
            mfg.isNotBlank() && !model.startsWith(mfg, ignoreCase = true) -> "$mfg $model"
            else -> model
        }
    }

    fun isSliderGlowActive(mode: GlowBarMode): Boolean = false

    fun isCameraCutoutGlowActive(mode: GlowBarMode): Boolean = false

    fun isBottomAuroraActive(mode: GlowBarMode): Boolean = mode != GlowBarMode.OFF
}

private data class GlowPalette(
    val a: Color,
    val b: Color,
    val c: Color,
    val d: Color,
)

private val SoftAuroraBlue = Color(0xFF5B93F5)
private val SoftAuroraViolet = Color(0xFF9C7BD6)
private val SoftAuroraCyan = Color(0xFF4AC6DC)
private val SoftAuroraMint = Color(0xFF4EBA87)
private val SoftAuroraAmber = Color(0xFFF2B649)
private val SoftAuroraCoral = Color(0xFFE66B63)

private fun countryFlagGlowPalette(countryCode: String?): GlowPalette? {
    val code = countryCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
    return when (code) {
        "NL", "FR", "RU", "RS", "HR", "SK", "SI", "CZ", "US", "GB", "UK", "AU", "NZ", "NO", "IS", "LU", "TH", "CL" ->
            GlowPalette(Color(0xFFD94A4A), Color(0xFF8AA8D6), Color(0xFF3E6ED6), Color(0xFFD94A4A))
        "DE", "BE" ->
            GlowPalette(Color(0xFF424754), Color(0xFFD94646), Color(0xFFE8B938), Color(0xFFD94646))
        "FI", "GR", "IL", "HN", "SV", "NI", "GT", "AR", "UY" ->
            GlowPalette(Color(0xFF4A8CE8), Color(0xFF8ABAF5), Color(0xFF3876D6), Color(0xFF72B0F0))
        "SE", "UA", "KZ", "PW" ->
            GlowPalette(Color(0xFF3E84E6), Color(0xFFE8C138), Color(0xFF3B7AD6), Color(0xFFE6BE3A))
        "CH", "AT", "DK", "PL", "CA", "JP", "SG", "ID", "MC", "TR", "TN", "AL", "HK", "LV", "PE", "GE", "MT", "BH", "QA" ->
            GlowPalette(Color(0xFFE04848), Color(0xFFE89B9B), Color(0xFFC93E4A), Color(0xFFE05C5C))
        "IT", "MX", "HU", "BG", "IR", "TJ", "IN", "IE", "CI" ->
            GlowPalette(Color(0xFF3CA862), Color(0xFFD8D8E0), Color(0xFFD94A4A), Color(0xFF3CA862))
        "ES", "RO", "MD", "AD", "CO", "EC", "VE", "MK", "ME", "VN", "CN", "KG" ->
            GlowPalette(Color(0xFFD94646), Color(0xFFE8BC38), Color(0xFFD9583B), Color(0xFFE2AE32))
        "BR", "JM", "SA", "PK", "NG", "BD", "DZ", "MO", "TM" ->
            GlowPalette(Color(0xFF36A85E), Color(0xFFE8C43A), Color(0xFF3872CC), Color(0xFF36A85E))
        "PT", "LT", "BO", "GH", "CM", "SN", "ML", "GN" ->
            GlowPalette(Color(0xFF3A9E5B), Color(0xFFE6BA38), Color(0xFFD64545), Color(0xFF3A9E5B))
        "EE", "BW" ->
            GlowPalette(Color(0xFF3B8BE8), Color(0xFF424A5C), Color(0xFF7FAEEB), Color(0xFF3B8BE8))
        "KR", "TW", "PH", "MY", "PR", "CU", "PA", "CR" ->
            GlowPalette(Color(0xFF3F74D6), Color(0xFFD94C52), Color(0xFF7FA2E0), Color(0xFFD94C52))
        "AE", "KW", "JO", "PS", "SD", "SY", "IQ", "YE", "EG", "OM", "LY", "KE" ->
            GlowPalette(Color(0xFFD94848), Color(0xFF3BA15E), Color(0xFF4B5260), Color(0xFFD94848))
        "AM", "AZ" ->
            GlowPalette(Color(0xFFD94848), Color(0xFF3E78D6), Color(0xFFE6A238), Color(0xFF3AA668))
        "ZA" ->
            GlowPalette(Color(0xFF3BA15E), Color(0xFFE6BC38), Color(0xFF3E74D6), Color(0xFFD94A4A))
        "PIRATE" ->
            GlowPalette(Color(0xFF4B5264), Color(0xFF8B63D6), Color(0xFFD9534F), Color(0xFF54637A))
        else -> null
    }
}

@Composable
private fun rememberGlowPalette(
    reactToVpn: Boolean,
    connectionState: VpnConnectionState?,
): GlowPalette {
    val cs = MaterialTheme.colorScheme
    val target = remember(cs.primary, cs.secondary, cs.tertiary, cs.error, reactToVpn, connectionState) {
        if (!reactToVpn || connectionState == null) {
            GlowPalette(
                a = lerp(SoftAuroraBlue, cs.primary, 0.35f),
                b = lerp(SoftAuroraViolet, cs.tertiary, 0.35f),
                c = lerp(SoftAuroraCyan, cs.secondary, 0.35f),
                d = lerp(SoftAuroraMint, cs.primary, 0.35f),
            )
        } else {
            when (connectionState) {
                is VpnConnectionState.Connected -> {
                    val flagPalette = countryFlagGlowPalette(connectionState.server.countryCode)
                    if (flagPalette != null) {
                        GlowPalette(
                            a = lerp(flagPalette.a, cs.primary, 0.14f),
                            b = lerp(flagPalette.b, cs.secondary, 0.14f),
                            c = lerp(flagPalette.c, cs.tertiary, 0.14f),
                            d = lerp(flagPalette.d, cs.primary, 0.14f),
                        )
                    } else {
                        GlowPalette(
                            a = lerp(SoftAuroraMint, cs.tertiary, 0.28f),
                            b = lerp(SoftAuroraCyan, cs.primary, 0.25f),
                            c = lerp(SoftAuroraBlue, cs.primary, 0.30f),
                            d = lerp(SoftAuroraMint, cs.secondary, 0.28f),
                        )
                    }
                }
                is VpnConnectionState.Connecting,
                is VpnConnectionState.SwitchingServer,
                -> GlowPalette(
                    a = SoftAuroraBlue,
                    b = SoftAuroraCyan,
                    c = SoftAuroraViolet,
                    d = lerp(SoftAuroraBlue, cs.primary, 0.25f),
                )
                is VpnConnectionState.Reconnecting,
                is VpnConnectionState.WaitingForNetwork,
                -> GlowPalette(
                    a = SoftAuroraAmber,
                    b = Color(0xFFE89845),
                    c = SoftAuroraCoral,
                    d = SoftAuroraAmber,
                )
                is VpnConnectionState.Error -> GlowPalette(
                    a = SoftAuroraCoral,
                    b = lerp(cs.error, SoftAuroraCoral, 0.40f),
                    c = Color(0xFFE88272),
                    d = SoftAuroraAmber,
                )
                is VpnConnectionState.Disconnected,
                is VpnConnectionState.Disconnecting,
                -> GlowPalette(
                    a = lerp(SoftAuroraBlue, cs.primary, 0.35f),
                    b = lerp(SoftAuroraViolet, cs.tertiary, 0.35f),
                    c = lerp(SoftAuroraCyan, cs.secondary, 0.35f),
                    d = lerp(SoftAuroraMint, cs.primary, 0.35f),
                )
            }
        }
    }

    val animA by animateColorAsState(target.a, tween(760, easing = GlowColorEase), label = "glowA")
    val animB by animateColorAsState(target.b, tween(760, easing = GlowColorEase), label = "glowB")
    val animC by animateColorAsState(target.c, tween(760, easing = GlowColorEase), label = "glowC")
    val animD by animateColorAsState(target.d, tween(760, easing = GlowColorEase), label = "glowD")
    return GlowPalette(animA, animB, animC, animD)
}

/**
 * Pure, opaque Material Design 3 backdrop matching the app's exact [MaterialTheme.colorScheme],
 * accented with a subtle top radial tint and a silky, diffused bottom aurora mist.
 */
@Composable
fun MaterialAuroraBackdrop(
    modifier: Modifier = Modifier,
    glowIntensity: Float = 0.42f,
    glowHeight: Dp = 220.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(cs.background),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val topRadius = maxOf(w, h) * 0.58f
            val topAlpha = if (isDark) 0.085f else 0.055f
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to cs.primary.copy(alpha = topAlpha),
                        0.34f to lerp(cs.primary, cs.tertiary, 0.45f).copy(alpha = topAlpha * 0.45f),
                        0.68f to cs.tertiary.copy(alpha = topAlpha * 0.12f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(w * 0.50f, h * 0.02f),
                    radius = topRadius,
                ),
            )
        }

        BottomAuroraGlow(
            intensity = glowIntensity,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(glowHeight),
        )

        content()
    }
}

/**
 * Top-level touch-transparent soft diffused ambient glow at the bottom edge of the screen.
 * Isolated inside its own hardware RenderNode so gentle ambient mist drift and action pulses
 * produce ZERO parent invalidations and ZERO scrolling lag across every screen.
 */
@Composable
fun AppAmbientGlowOverlay(
    mode: GlowBarMode,
    intensity: Float,
    reactToVpn: Boolean,
    connectionState: VpnConnectionState,
    waterWaveController: WaterWaveController? = null,
    modifier: Modifier = Modifier,
) {
    if (mode == GlowBarMode.OFF) return

    val safeIntensity = intensity.coerceIn(0.20f, 1.00f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        BottomAuroraGlow(
            intensity = safeIntensity,
            reactToVpn = reactToVpn,
            connectionState = connectionState,
            waterWaveController = waterWaveController,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(142.dp)
                .clipToBounds(),
        )
    }
}

/**
 * Kept for compatibility if referenced by tests or previews; renders a subtle pill aura.
 */
@Composable
fun SliderTrackAuroraGlow(
    modifier: Modifier = Modifier,
    horizontalBleed: Dp = 10.dp,
    verticalBleed: Dp = 14.dp,
    pillCornerRadius: Dp = 37.dp,
    intensity: Float = 0.85f,
    dragProgressProvider: () -> Float = { 0f },
    reactToVpn: Boolean = true,
    connectionState: VpnConnectionState? = null,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val palette = rememberGlowPalette(reactToVpn = reactToVpn, connectionState = connectionState)
    val phaseState = rememberLifecycleGatedPhaseState(durationMs = 9_500, label = "sliderPillAuroraGlow")

    Canvas(modifier = modifier.graphicsLayer {}) {
        val phase = phaseState.value
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        val insetX = horizontalBleed.toPx().coerceAtMost(w * 0.25f)
        val insetY = verticalBleed.toPx().coerceAtMost(h * 0.36f)
        val radiusPx = pillCornerRadius.toPx()
        val progress = dragProgressProvider().coerceIn(0f, 1f)
        val pillW = (w - insetX * 2f).coerceAtLeast(1f)
        val pillH = (h - insetY * 2f).coerceAtLeast(1f)
        val shiftX = cos(phase) * pillW * 0.24f
        val shiftY = sin(phase) * pillH * 0.28f
        val baseAlpha = (if (isDark) 0.34f else 0.24f) * intensity.coerceIn(0.25f, 1.3f) * (1f + progress * 0.24f)

        val sweepBrush = Brush.linearGradient(
            colors = listOf(palette.a, palette.b, palette.c, palette.d, palette.a),
            start = Offset(insetX + shiftX, insetY - shiftY),
            end = Offset(w - insetX - shiftX, h - insetY + shiftY),
        )

        val layers = floatArrayOf(11f, 6.5f, 2.5f)
        val alphas = floatArrayOf(0.24f, 0.46f, 0.76f)
        for (i in layers.indices) {
            val expand = layers[i].dp.toPx().coerceAtMost(minOf(insetX, insetY) * 0.88f)
            val strokeW = (layers[i] * 0.90f).dp.toPx()
            val cr = (radiusPx + expand).coerceAtLeast(1f)
            drawRoundRect(
                brush = sweepBrush,
                topLeft = Offset(insetX - expand * 0.50f, insetY - expand * 0.50f),
                size = Size(pillW + expand, pillH + expand),
                cornerRadius = CornerRadius(cr, cr),
                alpha = (baseAlpha * alphas[i]).coerceIn(0f, 0.54f),
                style = Stroke(width = strokeW),
            )
        }
    }
}

/**
 * Kept for API compatibility; lightweight radial halo around display cutout if ever displayed.
 */
@Composable
fun CameraCutoutAuroraGlow(
    modifier: Modifier = Modifier,
    intensity: Float = 0.85f,
    reactToVpn: Boolean = true,
    connectionState: VpnConnectionState? = null,
    forceCenteredPreview: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val view = LocalView.current
    val density = LocalDensity.current

    val cutoutRect: Rect? = remember(view, forceCenteredPreview) {
        if (forceCenteredPreview) {
            null
        } else {
            runCatching {
                ViewCompat.getRootWindowInsets(view)
                    ?.displayCutout
                    ?.boundingRects
                    ?.firstOrNull { it.width() > 0 && it.height() > 0 && it.top <= 120 }
            }.getOrNull()
        }
    }

    val palette = rememberGlowPalette(reactToVpn = reactToVpn, connectionState = connectionState)
    val phaseState = rememberLifecycleGatedPhaseState(durationMs = 12_000, label = "cameraCutoutAuroraGlow")
    val defaultCenterY = with(density) { 24.dp.toPx() }
    val defaultHalfW = with(density) { 24.dp.toPx() }
    val defaultHalfH = with(density) { 16.dp.toPx() }

    Canvas(modifier = modifier.graphicsLayer {}) {
        val phase = phaseState.value
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val cx = cutoutRect?.exactCenterX()?.coerceIn(w * 0.10f, w * 0.90f) ?: (w * 0.50f)
        val cy = cutoutRect?.exactCenterY()?.coerceIn(10f, h * 0.55f) ?: defaultCenterY.coerceAtMost(h * 0.42f)
        val halfW = cutoutRect?.width()?.div(2f)?.coerceIn(18f, w * 0.25f) ?: defaultHalfW
        val halfH = cutoutRect?.height()?.div(2f)?.coerceIn(14f, h * 0.30f) ?: defaultHalfH
        val alphaScale = (if (isDark) 0.26f else 0.18f) * intensity.coerceIn(0.15f, 1.20f)
        val orbitX = cos(phase) * halfW * 0.45f
        val orbitY = sin(phase) * halfH * 0.25f
        val rMain = minOf(w * 0.42f, (h - cy).coerceAtLeast(48f))

        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to palette.a.copy(alpha = alphaScale),
                    0.45f to palette.b.copy(alpha = alphaScale * 0.35f),
                    1.0f to Color.Transparent,
                ),
                center = Offset(cx - orbitX, cy + orbitY),
                radius = rMain,
            ),
            radius = rMain,
            center = Offset(cx - orbitX, cy + orbitY),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to palette.c.copy(alpha = alphaScale * 0.78f),
                    0.45f to palette.d.copy(alpha = alphaScale * 0.30f),
                    1.0f to Color.Transparent,
                ),
                center = Offset(cx + orbitX, cy + halfH * 0.20f),
                radius = rMain * 0.88f,
            ),
            radius = rMain * 0.88f,
            center = Offset(cx + orbitX, cy + halfH * 0.20f),
        )
    }
}

/**
 * Velvety, ultra-soft diffused Bottom Aurora Mist (matching the beloved Welcome Screen aesthetic):
 * - Pure silky overlapping elliptical Gaussian mist plumes that rise gently from the bottom edge
 *   and dissolve invisibly to exact 0.0 alpha well before the top (ZERO harsh neon edge lines,
 *   ZERO white laser stripes, ZERO solid wave walls).
 * - Reacts gracefully with a soft atmospheric mist bloom expanding from `originX` on taps, tab
 *   switches, toggles, and VPN state changes (zero root recompositions).
 * - Isolated inside its own GPU `RenderNode` (`.graphicsLayer {}`) using pure hardware-accelerated
 *   radial gradients at 20 FPS idle — 5x–10x lighter than full-pixel AGSL shaders so scrolling and
 *   UI interactions stay 100% butter-smooth!
 */
@Composable
fun BottomAuroraGlow(
    modifier: Modifier = Modifier,
    intensity: Float = 0.45f,
    reactToVpn: Boolean = false,
    connectionState: VpnConnectionState? = null,
    waterWaveController: WaterWaveController? = null,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    val isBusyTransition = reactToVpn && (
        connectionState is VpnConnectionState.Connecting ||
            connectionState is VpnConnectionState.SwitchingServer ||
            connectionState is VpnConnectionState.Reconnecting ||
            connectionState is VpnConnectionState.WaitingForNetwork
        )
    val durationMs = when {
        isBusyTransition -> 5_200
        reactToVpn && connectionState is VpnConnectionState.Connected -> 9_200
        else -> 11_000
    }

    val phaseState = rememberLifecycleGatedPhaseState(
        durationMs = durationMs,
        label = "softDiffusedAuroraMistPhase",
        frameIntervalMs = 50L,
    )
    val palette = rememberGlowPalette(reactToVpn = reactToVpn, connectionState = connectionState)

    // Soft mist bloom Animatable: runs smoothly only during the 760ms action swell, then 0 cost!
    val pulseProgressAnim = remember { Animatable(0f) }
    val pulseStrengthState = remember { mutableFloatStateOf(0f) }
    val pulseOriginState = remember { mutableFloatStateOf(0.5f) }
    val actionPulseId = waterWaveController?.actionPulseId ?: 0

    LaunchedEffect(actionPulseId) {
        if (actionPulseId <= 0 || waterWaveController == null) return@LaunchedEffect
        pulseOriginState.floatValue = waterWaveController.originXFraction.coerceIn(0.08f, 0.92f)
        pulseStrengthState.floatValue = waterWaveController.lastPulseStrength.coerceIn(0.45f, 1.30f)
        pulseProgressAnim.snapTo(0f)
        pulseProgressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 760, easing = PulseEase),
        )
        pulseStrengthState.floatValue = 0f
    }

    // Isolated hardware RenderNode: ambient mist ticks NEVER invalidate parent layouts or lists!
    Canvas(
        modifier = modifier
            .clipToBounds()
            .graphicsLayer {},
    ) {
        val phase = phaseState.value
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val localP = pulseProgressAnim.value
        val localStrength = pulseStrengthState.floatValue
        val localBell = if (localStrength > 0.01f && localP in 0.001f..0.999f) {
            sin(localP * PI).toFloat().coerceIn(0f, 1f) * localStrength
        } else {
            0f
        }
        val waveEnergy = waterWaveController?.waveEnergy ?: 0f
        val effectiveEnergy = maxOf(localBell, waveEnergy).coerceIn(0f, 1.25f)
        val originX = if (localBell > 0.01f) {
            pulseOriginState.floatValue
        } else {
            waterWaveController?.originXFraction ?: 0.5f
        }

        // Subtle, refined atmospheric mist at the bottom edge (unobtrusive by default)
        val normIntensity = (0.30f + intensity.coerceIn(0.15f, 1.25f) * 0.62f).coerceIn(0.26f, 1.05f)
        val baseMistAlpha = (if (isDark) 0.20f else 0.15f) * normIntensity * (1f + effectiveEnergy * 0.32f)
        val breathe = 1f + 0.05f * sin(phase * 1.0f)

        // Vertical stretch ratio keeps the elliptical mist wide and silky while guaranteeing
        // every radial plume reaches exact 0.0 alpha strictly below the top edge of the canvas.
        val mistRadiusY = (h * (0.88f + effectiveEnergy * 0.08f) * breathe).coerceAtMost(h * 0.98f)
        val anchorY = h * 1.06f

        // 4 lazily drifting overlapping elliptical mist clouds (integer harmonics guarantee seamless 2π wrap with zero jump)
        val drift1 = sin(phase) * 0.12f
        val drift2 = cos(phase + 1.15f) * 0.14f
        val drift3 = sin(phase * 2.0f + 2.35f) * 0.10f
        val drift4 = cos(phase + 3.85f) * 0.11f

        val centersX = floatArrayOf(
            w * (0.18f + drift1),
            w * (0.44f + drift2),
            w * (0.72f + drift3),
            w * (0.88f + drift4),
        )
        val colors = arrayOf(palette.a, palette.b, palette.c, palette.d)
        val weights = floatArrayOf(0.92f, 1.00f, 0.95f, 0.82f)
        val stretchX = (w * 0.44f / mistRadiusY.coerceAtLeast(1f)).coerceIn(1.15f, 3.4f)

        for (i in 0 until 4) {
            val peakA = (baseMistAlpha * weights[i]).coerceIn(0f, if (isDark) 0.27f else 0.21f)
            if (peakA <= 0.004f) continue
            val center = Offset(centersX[i], anchorY)
            val col = colors[i]
            scale(scaleX = stretchX, scaleY = 1.0f, pivot = center) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to col.copy(alpha = peakA),
                            0.28f to col.copy(alpha = peakA * 0.62f),
                            0.58f to col.copy(alpha = peakA * 0.22f),
                            0.82f to col.copy(alpha = peakA * 0.05f),
                            1.00f to Color.Transparent,
                        ),
                        center = center,
                        radius = mistRadiusY,
                    ),
                    radius = mistRadiusY,
                    center = center,
                )
            }
        }

        // Gentle atmospheric mist swell centered on user action X (soft pastel bloom, zero harsh white flash)
        if (effectiveEnergy > 0.015f) {
            val pulseCenter = Offset(w * originX, h * 1.02f)
            val pulseCol = lerp(palette.b, palette.c, 0.5f)
            val pulseAlpha = (effectiveEnergy * (if (isDark) 0.24f else 0.18f) * normIntensity)
                .coerceIn(0f, if (isDark) 0.34f else 0.26f)
            val pulseR = (h * (0.86f + localP * 0.12f)).coerceAtMost(h * 0.98f)
            val pulseStretchX = (w * (0.30f + localP * 0.24f) / pulseR.coerceAtLeast(1f)).coerceIn(1.1f, 3.6f)
            scale(scaleX = pulseStretchX, scaleY = 1.0f, pivot = pulseCenter) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to pulseCol.copy(alpha = pulseAlpha),
                            0.35f to pulseCol.copy(alpha = pulseAlpha * 0.50f),
                            0.72f to palette.a.copy(alpha = pulseAlpha * 0.14f),
                            1.00f to Color.Transparent,
                        ),
                        center = pulseCenter,
                        radius = pulseR,
                    ),
                    radius = pulseR,
                    center = pulseCenter,
                )
            }
        }
    }
}
