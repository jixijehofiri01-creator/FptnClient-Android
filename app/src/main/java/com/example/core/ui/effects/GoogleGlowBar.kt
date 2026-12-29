package com.example.core.ui.effects

import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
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
import com.example.core.ui.theme.LocalReducedMotion
import com.example.domain.model.CountryFlagResolver
import com.example.domain.model.GlowBarMode
import com.example.domain.model.VpnConnectionState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val GlowColorEase = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1.0f)
private val PulseEase = CubicBezierEasing(0.16f, 0.84f, 0.28f, 1.0f)

/**
 * Lifecycle-gated continuous elapsed-seconds clock (strictly monotonic Double, NEVER wraps modulo 2π).
 *
 * Why unbounded monotonic time matters:
 * Each ambient mist plume oscillates at a slightly different irrational/non-integer frequency
 * (e.g., 1.0x, 0.83x, 0.71x, 1.13x) so the organic pattern never looks mechanical. Wrapping a
 * shared phase at 2π caused the non-integer harmonics to jump instantaneously on every cycle seam.
 * Monotonic elapsed seconds guarantees C∞ continuity with zero jumps or resets forever, while
 * pausing completely (0% CPU/GPU) whenever the screen leaves RESUMED or reduced motion is enabled.
 */
@Composable
private fun rememberLifecycleGatedElapsedSeconds(
    label: String,
    frameIntervalMs: Long = 33L,
    paused: Boolean = false,
): State<Double> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val elapsedSeconds = remember(label) { mutableDoubleStateOf(0.0) }
    LaunchedEffect(lifecycleOwner, frameIntervalMs, paused) {
        if (paused) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastUptimeMs = SystemClock.uptimeMillis()
            while (true) {
                delay(frameIntervalMs)
                val nowMs = SystemClock.uptimeMillis()
                val deltaSec = ((nowMs - lastUptimeMs).coerceIn(1L, 120L)) / 1000.0
                lastUptimeMs = nowMs
                elapsedSeconds.doubleValue += deltaSec
            }
        }
    }
    return elapsedSeconds
}

/**
 * Hardware helper for device display capabilities and cutout inspection.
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

internal data class GlowPalette(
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

/**
 * Resolves a tasteful, softly harmonized 4-color bottom glow palette derived from the connected
 * server's country flag. High-contrast flag primaries are gently blended with [surfaceColor] so
 * the bottom edge stays understated and never glares in light or dark themes.
 */
internal fun resolveFlagGlowPalette(
    countryCode: String?,
    surfaceColor: Color,
    fallbackPrimary: Color = SoftAuroraMint,
    fallbackSecondary: Color = SoftAuroraCyan,
    fallbackTertiary: Color = SoftAuroraBlue,
): GlowPalette {
    val isDark = surfaceColor.luminance() < 0.45f
    val softWhite = if (isDark) Color(0xFFCBD5E4) else Color(0xFF9FB4CC)
    val softBlack = if (isDark) Color(0xFF475061) else Color(0xFF3E4756)

    val raw: GlowPalette = when (countryCode?.trim()?.uppercase()) {
        "DE" -> GlowPalette(softBlack, Color(0xFFD64545), Color(0xFFE6B84C), Color(0xFFD69E3B))
        "NL" -> GlowPalette(Color(0xFFC9444B), softWhite, Color(0xFF3B66B8), Color(0xFF4E7AC7))
        "FI" -> GlowPalette(softWhite, Color(0xFF2E5EA8), softWhite, Color(0xFF3E72C2))
        "US" -> GlowPalette(Color(0xFFC84A54), softWhite, Color(0xFF3C5396), Color(0xFFB84C5C))
        "GB", "UK" -> GlowPalette(Color(0xFF344E9A), softWhite, Color(0xFFC9434F), Color(0xFF4665B5))
        "FR" -> GlowPalette(Color(0xFF3357A6), softWhite, Color(0xFFD24A52), Color(0xFF486CBE))
        "SE" -> GlowPalette(Color(0xFF2E73B8), Color(0xFFE8C14F), Color(0xFF347CC2), Color(0xFFDDB342))
        "CH" -> GlowPalette(Color(0xFFD44747), softWhite, Color(0xFFC94B4B), Color(0xFFE07676))
        "JP" -> GlowPalette(softWhite, Color(0xFFD24858), softWhite, Color(0xFFC95C6B))
        "PL" -> GlowPalette(softWhite, softWhite, Color(0xFFD44B5F), Color(0xFFC45567))
        "TR" -> GlowPalette(Color(0xFFD64249), softWhite, Color(0xFFC93E47), Color(0xFFDF686E))
        "CA" -> GlowPalette(Color(0xFFD6454A), softWhite, Color(0xFFD6454A), Color(0xFFE06E72))
        "SG" -> GlowPalette(Color(0xFFD94A54), softWhite, Color(0xFFCC4B55), softWhite)
        "UA" -> GlowPalette(Color(0xFF3D82D4), Color(0xFF5495E0), Color(0xFFE8C54F), Color(0xFFDFB843))
        "ES" -> GlowPalette(Color(0xFFC84245), Color(0xFFE8BE4A), Color(0xFFE0B243), Color(0xFFC84245))
        "IT" -> GlowPalette(Color(0xFF3A9E65), softWhite, Color(0xFFD24A52), Color(0xFF46A870))
        "AT" -> GlowPalette(Color(0xFFD64A52), softWhite, Color(0xFFD64A52), Color(0xFFC9585F))
        "CZ" -> GlowPalette(Color(0xFF345FA8), softWhite, Color(0xFFD24A50), Color(0xFF4670B8))
        "NO" -> GlowPalette(Color(0xFFC9434F), Color(0xFF335699), softWhite, Color(0xFFC9434F))
        "KZ" -> GlowPalette(Color(0xFF3CAFD4), Color(0xFFE8C354), Color(0xFF48B9DC), Color(0xFFDAB649))
        "LT" -> GlowPalette(Color(0xFFE8BE4B), Color(0xFF3C8A58), Color(0xFFC9484E), Color(0xFFDAB248))
        "LV" -> GlowPalette(Color(0xFFA63A48), softWhite, Color(0xFFA63A48), Color(0xFFBA515E))
        "EE" -> GlowPalette(Color(0xFF3D85C6), softBlack, softWhite, Color(0xFF5094D1))
        "RO", "MD" -> GlowPalette(Color(0xFF3459A8), Color(0xFFE8C24F), Color(0xFFC9444B), Color(0xFF4669B8))
        "BG" -> GlowPalette(softWhite, Color(0xFF3A9463), Color(0xFFD04A4E), Color(0xFF48A070))
        "HK" -> GlowPalette(Color(0xFFD14552), Color(0xFFE3A4AC), Color(0xFFC83E4B), Color(0xFFDE707B))
        "KR" -> GlowPalette(softWhite, Color(0xFFD14A58), Color(0xFF3A61AD), softWhite)
        "AU", "NZ" -> GlowPalette(Color(0xFF304B96), Color(0xFFC9434F), softWhite, Color(0xFF4562B0))
        "BR" -> GlowPalette(Color(0xFF399E5C), Color(0xFFEAC74E), Color(0xFF3459A8), Color(0xFF48AA6A))
        "IN" -> GlowPalette(Color(0xFFE89346), softWhite, Color(0xFF3A9454), Color(0xFF3B5A9E))
        "IL" -> GlowPalette(softWhite, Color(0xFF3B6EC2), softWhite, Color(0xFF4F80D1))
        "AE" -> GlowPalette(Color(0xFFC9444A), Color(0xFF3B965D), softWhite, softBlack)
        "RS" -> GlowPalette(Color(0xFFC9484E), Color(0xFF3A5DA8), softWhite, Color(0xFFBA4E56))
        "HU" -> GlowPalette(Color(0xFFC9484E), softWhite, Color(0xFF438C5C), Color(0xFF509A6A))
        "RU", "SK", "SI" -> GlowPalette(softWhite, Color(0xFF3B6CC2), Color(0xFFD24A4F), Color(0xFF4E7DD1))
        "BE" -> GlowPalette(softBlack, Color(0xFFE8C24E), Color(0xFFD24A50), Color(0xFFDFB545))
        "IE" -> GlowPalette(Color(0xFF3C9B64), softWhite, Color(0xFFE69148), Color(0xFF49A871))
        "PT" -> GlowPalette(Color(0xFF348450), Color(0xFFC9444A), Color(0xFFE3B94C), Color(0xFF3F945C))
        "GR" -> GlowPalette(Color(0xFF3B78C4), softWhite, Color(0xFF4E8AD4), Color(0xFF3B78C4))
        "HR" -> GlowPalette(Color(0xFFD1484E), softWhite, Color(0xFF3A62B0), Color(0xFFC95058))
        "LU" -> GlowPalette(Color(0xFFD64B52), softWhite, Color(0xFF49A5DC), Color(0xFF5CB2E6))
        "IS" -> GlowPalette(Color(0xFF325DA8), softWhite, Color(0xFFD44A54), Color(0xFF436EB8))
        "CY" -> GlowPalette(softWhite, Color(0xFFD88842), Color(0xFF5E8A54), softWhite)
        "AL" -> GlowPalette(Color(0xFFC93D45), softBlack, Color(0xFFC93D45), Color(0xFFB33840))
        "GE" -> GlowPalette(softWhite, Color(0xFFD4444A), softWhite, Color(0xFFDC646A))
        "AM" -> GlowPalette(Color(0xFFD1444A), Color(0xFF355EA8), Color(0xFFE69B42), Color(0xFF456EB8))
        "BY" -> GlowPalette(Color(0xFFC9444E), Color(0xFF3D9660), softWhite, Color(0xFFC9444E))
        "DK" -> GlowPalette(Color(0xFFC93F4A), softWhite, Color(0xFFC93F4A), Color(0xFFDC656E))
        "MX" -> GlowPalette(Color(0xFF36915B), softWhite, Color(0xFFC9454E), Color(0xFF429E68))
        "AR" -> GlowPalette(Color(0xFF69B2E6), softWhite, Color(0xFFE5BD52), Color(0xFF69B2E6))
        "CL" -> GlowPalette(Color(0xFF365FA8), softWhite, Color(0xFFD1494F), Color(0xFFC8545C))
        "CO" -> GlowPalette(Color(0xFFE8C148), Color(0xFF355CA8), Color(0xFFC9434B), Color(0xFFDDB642))
        "TW" -> GlowPalette(Color(0xFFD1444C), Color(0xFF344E96), softWhite, Color(0xFFC84D56))
        "TH" -> GlowPalette(Color(0xFFC9444E), softWhite, Color(0xFF384D8C), Color(0xFFC9444E))
        "VN" -> GlowPalette(Color(0xFFD14248), Color(0xFFEAC248), Color(0xFFC93E45), Color(0xFFDFB642))
        "ID" -> GlowPalette(Color(0xFFD4454B), softWhite, Color(0xFFC94D54), softWhite)
        "MY" -> GlowPalette(Color(0xFFD1454E), softWhite, Color(0xFF344E94), Color(0xFFE5BE4E))
        "ZA" -> GlowPalette(Color(0xFF3A9460), Color(0xFFE5BE4B), Color(0xFFC9484E), Color(0xFF3A5CA8))
        CountryFlagResolver.CODE_PIRATE -> GlowPalette(
            softBlack,
            Color(0xFFB4BDC9),
            Color(0xFFB84550),
            Color(0xFF5D6778),
        )
        else -> GlowPalette(
            a = lerp(SoftAuroraMint, fallbackTertiary, 0.28f),
            b = lerp(SoftAuroraCyan, fallbackPrimary, 0.25f),
            c = lerp(SoftAuroraBlue, fallbackPrimary, 0.30f),
            d = lerp(SoftAuroraMint, fallbackSecondary, 0.28f),
        )
    }

    // Soften slightly toward surface so the ambient bottom tint feels refined and never garish
    val soften = if (isDark) 0.14f else 0.18f
    return GlowPalette(
        a = lerp(raw.a, surfaceColor, soften),
        b = lerp(raw.b, surfaceColor, soften),
        c = lerp(raw.c, surfaceColor, soften),
        d = lerp(raw.d, surfaceColor, soften),
    )
}

@Composable
private fun rememberGlowPalette(
    reactToVpn: Boolean,
    connectionState: VpnConnectionState?,
    overrideCountryCode: String? = null,
): GlowPalette {
    val cs = MaterialTheme.colorScheme
    val connectedCountryCode = overrideCountryCode
        ?: when (connectionState) {
            is VpnConnectionState.Connected -> connectionState.server.countryCode
            is VpnConnectionState.SwitchingServer -> connectionState.toServer.countryCode
            else -> null
        }

    val target = remember(
        cs.primary,
        cs.secondary,
        cs.tertiary,
        cs.error,
        cs.surface,
        reactToVpn,
        connectionState,
        connectedCountryCode,
    ) {
        if (!reactToVpn || (connectionState == null && overrideCountryCode == null)) {
            GlowPalette(
                a = lerp(SoftAuroraBlue, cs.primary, 0.34f),
                b = lerp(SoftAuroraViolet, cs.tertiary, 0.34f),
                c = lerp(SoftAuroraCyan, cs.secondary, 0.32f),
                d = lerp(SoftAuroraMint, cs.primary, 0.34f),
            )
        } else if (overrideCountryCode != null) {
            resolveFlagGlowPalette(
                countryCode = overrideCountryCode,
                surfaceColor = cs.surface,
                fallbackPrimary = cs.primary,
                fallbackSecondary = cs.secondary,
                fallbackTertiary = cs.tertiary,
            )
        } else {
            when (connectionState) {
                is VpnConnectionState.Connected -> resolveFlagGlowPalette(
                    countryCode = connectedCountryCode,
                    surfaceColor = cs.surface,
                    fallbackPrimary = cs.primary,
                    fallbackSecondary = cs.secondary,
                    fallbackTertiary = cs.tertiary,
                )
                is VpnConnectionState.SwitchingServer -> resolveFlagGlowPalette(
                    countryCode = connectedCountryCode,
                    surfaceColor = cs.surface,
                    fallbackPrimary = cs.primary,
                    fallbackSecondary = cs.secondary,
                    fallbackTertiary = cs.tertiary,
                )
                is VpnConnectionState.Connecting -> GlowPalette(
                    a = SoftAuroraBlue,
                    b = SoftAuroraCyan,
                    c = SoftAuroraViolet,
                    d = lerp(SoftAuroraBlue, cs.primary, 0.28f),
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
                null,
                -> GlowPalette(
                    a = lerp(SoftAuroraBlue, cs.primary, 0.34f),
                    b = lerp(SoftAuroraViolet, cs.tertiary, 0.34f),
                    c = lerp(SoftAuroraCyan, cs.secondary, 0.32f),
                    d = lerp(SoftAuroraMint, cs.primary, 0.34f),
                )
            }
        }
    }

    val animA by animateColorAsState(target.a, tween(820, easing = GlowColorEase), label = "glowA")
    val animB by animateColorAsState(target.b, tween(820, easing = GlowColorEase), label = "glowB")
    val animC by animateColorAsState(target.c, tween(820, easing = GlowColorEase), label = "glowC")
    val animD by animateColorAsState(target.d, tween(820, easing = GlowColorEase), label = "glowD")
    return GlowPalette(animA, animB, animC, animD)
}

/**
 * Pure, opaque Material Design 3 backdrop matching the app's exact [MaterialTheme.colorScheme],
 * accented with a subtle top radial tint and a gentle bottom aurora mist.
 */
@Composable
fun MaterialAuroraBackdrop(
    modifier: Modifier = Modifier,
    glowIntensity: Float = 0.28f,
    glowHeight: Dp = 160.dp,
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
 * Top-level touch-transparent understated ambient glow along the bottom edge of the screen.
 * Isolated inside its own hardware RenderNode so gentle drift produces ZERO parent invalidations
 * and ZERO scrolling lag across every screen.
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

    val safeIntensity = intensity.coerceIn(0.10f, 1.00f)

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
                .height(96.dp)
                .clipToBounds(),
        )
    }
}

/**
 * Compatibility helper rendering a subtle pill aura.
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
    val reducedMotion = LocalReducedMotion.current
    val palette = rememberGlowPalette(reactToVpn = reactToVpn, connectionState = connectionState)
    val elapsedState = rememberLifecycleGatedElapsedSeconds(
        label = "sliderPillAuroraGlow",
        frameIntervalMs = 33L,
        paused = reducedMotion,
    )

    Canvas(modifier = modifier.graphicsLayer {}) {
        val phase = elapsedState.value * ((2.0 * PI) / 9.5)
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        val insetX = horizontalBleed.toPx().coerceAtMost(w * 0.25f)
        val insetY = verticalBleed.toPx().coerceAtMost(h * 0.36f)
        val radiusPx = pillCornerRadius.toPx()
        val progress = dragProgressProvider().coerceIn(0f, 1f)
        val pillW = (w - insetX * 2f).coerceAtLeast(1f)
        val pillH = (h - insetY * 2f).coerceAtLeast(1f)
        val shiftX = cos(phase).toFloat() * pillW * 0.24f
        val shiftY = sin(phase).toFloat() * pillH * 0.28f
        val baseAlpha = (if (isDark) 0.26f else 0.18f) * intensity.coerceIn(0.15f, 1.3f) * (1f + progress * 0.24f)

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
                alpha = (baseAlpha * alphas[i]).coerceIn(0f, 0.44f),
                style = Stroke(width = strokeW),
            )
        }
    }
}

/**
 * Compatibility helper rendering a lightweight radial halo around a display cutout.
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
    val reducedMotion = LocalReducedMotion.current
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
    val elapsedState = rememberLifecycleGatedElapsedSeconds(
        label = "cameraCutoutAuroraGlow",
        frameIntervalMs = 33L,
        paused = reducedMotion,
    )
    val defaultCenterY = with(density) { 24.dp.toPx() }
    val defaultHalfW = with(density) { 24.dp.toPx() }
    val defaultHalfH = with(density) { 16.dp.toPx() }

    Canvas(modifier = modifier.graphicsLayer {}) {
        val phase = elapsedState.value * ((2.0 * PI) / 12.0)
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val cx = cutoutRect?.exactCenterX()?.coerceIn(w * 0.10f, w * 0.90f) ?: (w * 0.50f)
        val cy = cutoutRect?.exactCenterY()?.coerceIn(10f, h * 0.55f) ?: defaultCenterY.coerceAtMost(h * 0.42f)
        val halfW = cutoutRect?.width()?.div(2f)?.coerceIn(18f, w * 0.25f) ?: defaultHalfW
        val halfH = cutoutRect?.height()?.div(2f)?.coerceIn(14f, h * 0.30f) ?: defaultHalfH
        val alphaScale = (if (isDark) 0.20f else 0.14f) * intensity.coerceIn(0.10f, 1.20f)
        val orbitX = cos(phase).toFloat() * halfW * 0.45f
        val orbitY = sin(phase).toFloat() * halfH * 0.25f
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
 * Understated, seamless bottom edge ambient glow:
 * - Uses continuous unbounded monotonic elapsed time so multi-frequency clouds NEVER jerk or
 *   reset on any loop boundary.
 * - Adapts softly to the connected server's country flag colors when [reactToVpn] is enabled.
 * - Renders inside an isolated hardware RenderNode at ~30 FPS idle so list scrolling stays silky.
 */
@Composable
fun BottomAuroraGlow(
    modifier: Modifier = Modifier,
    intensity: Float = 0.26f,
    reactToVpn: Boolean = true,
    connectionState: VpnConnectionState? = null,
    waterWaveController: WaterWaveController? = null,
    overrideCountryCode: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val reducedMotion = LocalReducedMotion.current

    val isBusyTransition = reactToVpn && (
        connectionState is VpnConnectionState.Connecting ||
            connectionState is VpnConnectionState.SwitchingServer ||
            connectionState is VpnConnectionState.Reconnecting ||
            connectionState is VpnConnectionState.WaitingForNetwork
        )
    val speedRadPerSec = when {
        isBusyTransition -> (2.0 * PI) / 6.5
        reactToVpn && connectionState is VpnConnectionState.Connected -> (2.0 * PI) / 11.5
        else -> (2.0 * PI) / 13.5
    }

    val elapsedState = rememberLifecycleGatedElapsedSeconds(
        label = "seamlessBottomAuroraSeconds",
        frameIntervalMs = 33L,
        paused = reducedMotion,
    )
    val palette = rememberGlowPalette(
        reactToVpn = reactToVpn,
        connectionState = connectionState,
        overrideCountryCode = overrideCountryCode,
    )

    // Soft mist bloom Animatable: runs smoothly only during the 760ms action swell, then 0 cost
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

    // Isolated hardware RenderNode: ambient mist ticks NEVER invalidate parent layouts or lists
    Canvas(
        modifier = modifier
            .clipToBounds()
            .graphicsLayer {},
    ) {
        val t = elapsedState.value * speedRadPerSec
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

        // Refined, understated luminance curve so default ~26% is a subtle edge tint, never glaring
        val normIntensity = (0.24f + intensity.coerceIn(0.10f, 1.00f) * 0.66f).coerceIn(0.24f, 0.92f)
        val baseMistAlpha = (if (isDark) 0.175f else 0.135f) * normIntensity * (1f + effectiveEnergy * 0.28f)
        val breathe = 1f + 0.045f * sin(t * 0.80).toFloat()

        val mistRadiusY = (h * (0.86f + effectiveEnergy * 0.08f) * breathe).coerceAtMost(h * 0.96f)
        val anchorY = h * 1.08f

        // Smooth unbounded trigonometric drift (C∞ continuous, zero loop seams ever)
        val drift1 = sin(t * 1.00).toFloat() * 0.11f
        val drift2 = cos(t * 0.83 + 1.1).toFloat() * 0.12f
        val drift3 = sin(t * 0.71 + 2.4).toFloat() * 0.11f
        val drift4 = cos(t * 1.13 + 3.8).toFloat() * 0.10f

        val centersX = floatArrayOf(
            w * (0.16f + drift1),
            w * (0.42f + drift2),
            w * (0.68f + drift3),
            w * (0.88f + drift4),
        )
        val colors = arrayOf(palette.a, palette.b, palette.c, palette.d)
        val weights = floatArrayOf(0.90f, 1.00f, 0.94f, 0.84f)
        val stretchX = (w * 0.42f / mistRadiusY.coerceAtLeast(1f)).coerceIn(1.15f, 3.2f)
        val maxCap = if (isDark) 0.22f else 0.17f

        for (i in 0 until 4) {
            val peakA = (baseMistAlpha * weights[i]).coerceIn(0f, maxCap)
            if (peakA <= 0.003f) continue
            val center = Offset(centersX[i], anchorY)
            val col = colors[i]
            scale(scaleX = stretchX, scaleY = 1.0f, pivot = center) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to col.copy(alpha = peakA),
                            0.30f to col.copy(alpha = peakA * 0.56f),
                            0.60f to col.copy(alpha = peakA * 0.18f),
                            0.84f to col.copy(alpha = peakA * 0.04f),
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

        // Gentle atmospheric mist swell centered on user action X
        if (effectiveEnergy > 0.015f) {
            val pulseCenter = Offset(w * originX, h * 1.04f)
            val pulseCol = lerp(palette.b, palette.c, 0.5f)
            val pulseAlpha = (effectiveEnergy * (if (isDark) 0.17f else 0.13f) * normIntensity)
                .coerceIn(0f, if (isDark) 0.24f else 0.18f)
            val pulseR = (h * (0.82f + localP * 0.12f)).coerceAtMost(h * 0.96f)
            val pulseStretchX = (w * (0.28f + localP * 0.22f) / pulseR.coerceAtLeast(1f)).coerceIn(1.1f, 3.4f)
            scale(scaleX = pulseStretchX, scaleY = 1.0f, pivot = pulseCenter) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to pulseCol.copy(alpha = pulseAlpha),
                            0.35f to pulseCol.copy(alpha = pulseAlpha * 0.46f),
                            0.72f to palette.a.copy(alpha = pulseAlpha * 0.12f),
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
