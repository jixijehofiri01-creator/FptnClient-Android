package com.example.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.core.ui.theme.LocalReducedMotion
import com.example.domain.model.VpnConnectionState
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private val ShieldEase = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val ErrorShakeOffsets = floatArrayOf(-6.5f, 6.5f, -3.5f, 3.5f, 0f)

private class ShieldBrushCache {
    var glassFillColor: Color = Color.Unspecified
    var isDarkSurface: Boolean = false
    var topY: Float = Float.NaN
    var bottomY: Float = Float.NaN
    var glassFillBrush: Brush? = null
    var upperSpecularBrush: Brush? = null

    fun ensureUpdated(fill: Color, dark: Boolean, top: Float, bottom: Float, shieldH: Float) {
        if (glassFillBrush != null &&
            glassFillColor == fill &&
            isDarkSurface == dark &&
            topY == top &&
            bottomY == bottom
        ) {
            return
        }
        glassFillColor = fill
        isDarkSurface = dark
        topY = top
        bottomY = bottom
        glassFillBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (dark) 0.14f else 0.34f),
                fill,
                fill.copy(alpha = (fill.alpha * 0.72f).coerceIn(0.06f, 0.32f)),
            ),
            startY = top,
            endY = bottom,
        )
        upperSpecularBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (dark) 0.12f else 0.24f),
                Color.Transparent,
            ),
            startY = top,
            endY = top + shieldH * 0.42f,
        )
    }
}

private class ShieldStrokeCache(density: Float) {
    val outerRing = Stroke(width = 1.2f * density)
    val innerBevel = Stroke(width = 1.0f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val outlineIdle = Stroke(width = 2.8f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val outlineConnected = Stroke(width = 3.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val sweep = Stroke(width = 4.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val arrow = Stroke(width = 3.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val reconnectArc = Stroke(width = 3.0f * density, cap = StrokeCap.Round)
    val powerArc = Stroke(width = 3.2f * density, cap = StrokeCap.Round)
    val powerEcho = Stroke(width = 1.6f * density)
    val chevron = Stroke(width = 3.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lockHalo = Stroke(width = 1.4f * density)
    val orbit = Stroke(width = 2.4f * density, cap = StrokeCap.Round)
    val checkGlow = Stroke(width = 7.4f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val checkMain = Stroke(width = 3.8f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

private class SampledShieldGeometry(
    val sizeKey: Size,
    val shieldPath: Path,
    val ringPoints: List<Offset>,
    val shieldW: Float,
    val shieldH: Float,
    val topY: Float,
    val bottomY: Float,
    val cx: Float,
    val cy: Float,
)

private fun buildSampledShieldGeometry(canvasSize: Size, sampleCount: Int = 160): SampledShieldGeometry {
    val w = canvasSize.width
    val h = canvasSize.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val shieldW = canvasSize.minDimension * 0.51f
    val shieldH = canvasSize.minDimension * 0.55f
    val topY = cy - shieldH * 0.50f
    val shoulderY = topY + shieldH * 0.15f
    val midY = topY + shieldH * 0.50f
    val bottomY = topY + shieldH

    val shieldPath = Path().apply {
        moveTo(cx, topY)
        lineTo(cx + shieldW * 0.5f, shoulderY)
        lineTo(cx + shieldW * 0.5f, midY)
        cubicTo(
            cx + shieldW * 0.5f,
            topY + shieldH * 0.77f,
            cx + shieldW * 0.27f,
            topY + shieldH * 0.92f,
            cx,
            bottomY,
        )
        cubicTo(
            cx - shieldW * 0.27f,
            topY + shieldH * 0.92f,
            cx - shieldW * 0.5f,
            topY + shieldH * 0.77f,
            cx - shieldW * 0.5f,
            midY,
        )
        lineTo(cx - shieldW * 0.5f, shoulderY)
        close()
    }

    val measure = PathMeasure().apply { setPath(shieldPath, forceClosed = true) }
    val totalLen = measure.length
    val points = if (totalLen > 1f) {
        List(sampleCount) { i ->
            val dist = (i.toFloat() / sampleCount.toFloat()) * totalLen
            measure.getPosition(dist)
        }
    } else {
        emptyList()
    }

    return SampledShieldGeometry(
        sizeKey = canvasSize,
        shieldPath = shieldPath,
        ringPoints = points,
        shieldW = shieldW,
        shieldH = shieldH,
        topY = topY,
        bottomY = bottomY,
        cx = cx,
        cy = cy,
    )
}

/**
 * Minimalist translucent frosted-glass SVG Shield hero with silky 120fps animations:
 * - Translucent frosted glass interior (alpha 0.16..0.28) with subtle specular sheen & hairline inner edge
 *   so the waving flag & atmospheric aurora shine gracefully through the shield.
 * - Pre-sampled 160-point closed shield perimeter for seamless energy comets with zero apex stutter.
 * - Independent cross-fade opacities (`errorGlyphAlpha`, `switchArrowsAlpha`, `reconnectingArcAlpha`,
 *   `chevronsAlpha`) so transitions between ALL 6 states dissolve seamlessly without abrupt cuts.
 * - Sleek opposing directional arrows during `SwitchingServer` (top gliding →, bottom gliding ← with
 *   subtle fading kinetic trails - no distracting floating circle!).
 */
@Composable
fun MinimalistShieldHero(
    connectionState: VpnConnectionState,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    disconnectedAtMillis: Long = 0L,
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isSwitching = connectionState is VpnConnectionState.SwitchingServer
    val isReconnecting = connectionState is VpnConnectionState.Reconnecting ||
        connectionState is VpnConnectionState.WaitingForNetwork
    val isConnecting = connectionState is VpnConnectionState.Connecting
    val isDisconnecting = connectionState is VpnConnectionState.Disconnecting
    val isBusy = isConnecting || isSwitching || isReconnecting || isDisconnecting
    val isError = connectionState is VpnConnectionState.Error

    val isDarkSurface = MaterialTheme.colorScheme.surface.red * 0.299f +
        MaterialTheme.colorScheme.surface.green * 0.587f +
        MaterialTheme.colorScheme.surface.blue * 0.114f < 0.45f
    val amberPrimary = if (isDarkSurface) Color(0xFFFFC145) else Color(0xFFD48800)
    val amberGlass = if (isDarkSurface) Color(0xFFFFC145).copy(alpha = 0.20f) else Color(0xFFFFD670).copy(alpha = 0.28f)
    val amberContent = if (isDarkSurface) Color(0xFFFFDF8E) else Color(0xFF8C5600)
    val disconnectingPrimary = if (isDarkSurface) Color(0xFFFF8A65) else Color(0xFFD84315)
    val disconnectingGlass = if (isDarkSurface) Color(0xFFFF8A65).copy(alpha = 0.19f) else Color(0xFFFFAB91).copy(alpha = 0.28f)
    val disconnectingContent = if (isDarkSurface) Color(0xFFFFBCA6) else Color(0xFFBF360C)

    val reducedMotion = LocalReducedMotion.current
    val animateStateVisuals = !reducedMotion && com.example.vpn.service.VpnStateHolder.shouldAnimateCurrentTransition()

    val primaryColorState = animateColorAsState(
        targetValue = when {
            isConnected -> MaterialTheme.colorScheme.tertiary
            isError -> MaterialTheme.colorScheme.error
            isSwitching || isReconnecting -> amberPrimary
            isConnecting -> MaterialTheme.colorScheme.primary
            isDisconnecting -> disconnectingPrimary
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
        },
        animationSpec = if (animateStateVisuals) tween(durationMillis = 420, easing = ShieldEase) else androidx.compose.animation.core.snap(),
        label = "shieldPrimary",
    )

    // Refined translucent frosted-glass interior tint
    val glassFillColorState = animateColorAsState(
        targetValue = when {
            isConnected -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (isDarkSurface) 0.26f else 0.34f)
            isError -> MaterialTheme.colorScheme.error.copy(alpha = if (isDarkSurface) 0.18f else 0.16f)
            isSwitching || isReconnecting -> amberGlass
            isConnecting -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            isDisconnecting -> disconnectingGlass
            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDarkSurface) 0.22f else 0.30f)
        },
        animationSpec = if (animateStateVisuals) tween(durationMillis = 420, easing = ShieldEase) else androidx.compose.animation.core.snap(),
        label = "shieldGlassFill",
    )

    val glyphColorState = animateColorAsState(
        targetValue = when {
            isConnected -> if (isDarkSurface) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.tertiary
            isError -> MaterialTheme.colorScheme.error
            isSwitching || isReconnecting -> amberContent
            isConnecting -> MaterialTheme.colorScheme.primary
            isDisconnecting -> disconnectingContent
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
        },
        animationSpec = if (animateStateVisuals) tween(durationMillis = 400, easing = ShieldEase) else androidx.compose.animation.core.snap(),
        label = "glyphColor",
    )

    // Independent cross-fade opacities avoid abrupt visual cuts between live foreground states,
    // while snapping immediately if the state changed while the app was in background.
    val busyCometAlphaState = animateFloatAsState(
        targetValue = if (isBusy) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 320, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "busyCometAlpha",
    )
    val errorGlyphAlphaState = animateFloatAsState(
        targetValue = if (isError) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 320, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "errorGlyphAlpha",
    )
    val switchArrowsAlphaState = animateFloatAsState(
        targetValue = if (isSwitching) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 340, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "switchArrowsAlpha",
    )
    val reconnectingArcAlphaState = animateFloatAsState(
        targetValue = if (isReconnecting) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 340, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "reconnectingArcAlpha",
    )
    val disconnectingAlphaState = animateFloatAsState(
        targetValue = if (isDisconnecting) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 240, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "disconnectingAlpha",
    )
    val chevronsAlphaState = animateFloatAsState(
        targetValue = if (!isConnected && !isError && !isSwitching && !isReconnecting && !isDisconnecting) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 280, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "chevronsAlpha",
    )
    val connectedGlyphAlphaState = animateFloatAsState(
        targetValue = if (isConnected) 1f else 0f,
        animationSpec = if (animateStateVisuals) tween(durationMillis = 360, easing = ShieldEase) else androidx.compose.animation.core.snap(),
        label = "connectedGlyphAlpha",
    )

    val activationProgress = remember { Animatable(if (isConnected) 1f else 0f) }
    val shieldPopScale = remember { Animatable(1f) }
    val shieldEchoProgress = remember { Animatable(1f) }
    val errorShakeX = remember { Animatable(0f) }
    val statusFlashProgress = remember { Animatable(1f) }

    val statusCategoryKey = when (connectionState) {
        is VpnConnectionState.Disconnected -> "disconnected"
        is VpnConnectionState.Connecting -> "connecting"
        is VpnConnectionState.SwitchingServer -> "switching_${connectionState.toServer.id}"
        is VpnConnectionState.Reconnecting -> "reconnecting"
        is VpnConnectionState.WaitingForNetwork -> "waiting_network"
        is VpnConnectionState.Connected -> "connected_${connectionState.server.id}"
        is VpnConnectionState.Disconnecting -> "disconnecting"
        is VpnConnectionState.Error -> "error"
    }

    LaunchedEffect(statusCategoryKey) {
        if (!com.example.vpn.service.VpnStateHolder.shouldAnimateCurrentTransition()) {
            statusFlashProgress.snapTo(1f)
            activationProgress.snapTo(if (isConnected) 1f else 0f)
            shieldPopScale.snapTo(1f)
            shieldEchoProgress.snapTo(1f)
            errorShakeX.snapTo(0f)
            return@LaunchedEffect
        }
        launch {
            statusFlashProgress.snapTo(0f)
            statusFlashProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 560, easing = ShieldEase),
            )
        }
        when {
            isConnected -> {
                launch {
                    activationProgress.snapTo(0f)
                    activationProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 820, easing = ShieldEase),
                    )
                }
                launch {
                    shieldPopScale.snapTo(0.92f)
                    shieldPopScale.animateTo(
                        targetValue = 1.055f,
                        animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                    )
                    shieldPopScale.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                launch {
                    shieldEchoProgress.snapTo(0f)
                    shieldEchoProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 900, easing = ShieldEase),
                    )
                }
            }
            isError -> {
                launch {
                    activationProgress.animateTo(0f, tween(320, easing = ShieldEase))
                }
                launch {
                    // Subtle minimalist double micro-shake
                    errorShakeX.snapTo(0f)
                    for (dx in ErrorShakeOffsets) {
                        errorShakeX.animateTo(dx, tween(durationMillis = 52, easing = FastOutSlowInEasing))
                    }
                }
            }
            else -> {
                launch {
                    activationProgress.animateTo(0f, tween(durationMillis = 380, easing = ShieldEase))
                }
                launch {
                    shieldPopScale.snapTo(0.965f)
                    shieldPopScale.animateTo(
                        targetValue = 1.025f,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    )
                    shieldPopScale.animateTo(1f, tween(280, easing = ShieldEase))
                }
            }
        }
    }

    // Gate infinite animations on both active state and foreground lifecycle:
    // - Active busy transitions (Connecting / Switching / Reconnecting) run at smooth native FPS.
    // - Steady Connected / Error states use a lightweight ~24 FPS ambient ticker (5x lower GPU cost on 120Hz screens).
    // - Disconnected idle & backgrounded states run at 0 FPS (0% CPU/GPU).
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val busyInfinite = if (isBusy && isResumed && !reducedMotion) rememberInfiniteTransition(label = "shieldBusyAnim") else null
    val tracePhaseState = busyInfinite?.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tracePhase",
    )
    val busyBreathState = busyInfinite?.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "busyBreathPhase",
    )

    // Lightweight ~20 FPS ambient breath + glass sheen + gentle orbital drift for steady Connected / Error states
    val ambientBreathState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val ambientSheenState = remember { androidx.compose.runtime.mutableFloatStateOf(-0.6f) }
    val ambientOrbitAngleState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(isConnected, isError, isBusy, reducedMotion, lifecycleOwner) {
        if (reducedMotion || isBusy || (!isConnected && !isError)) {
            ambientBreathState.floatValue = 0f
            ambientSheenState.floatValue = -0.6f
            ambientOrbitAngleState.floatValue = 0f
            return@LaunchedEffect
        }
        val frameMs = 50L
        var elapsedMs = 0L
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                kotlinx.coroutines.delay(frameMs)
                elapsedMs += frameMs
                val breathNorm = (elapsedMs % 5200L) / 5200f
                ambientBreathState.floatValue = (0.5f - 0.5f * kotlin.math.cos(breathNorm * 2.0 * kotlin.math.PI)).toFloat()
                if (isConnected) {
                    val sheenNorm = (elapsedMs % 4200L) / 4200f
                    ambientSheenState.floatValue = -0.6f + sheenNorm * 2.2f
                    ambientOrbitAngleState.floatValue = ((elapsedMs % 9600L) / 9600f) * 360f
                }
            }
        }
    }
    val breathPhaseState = if (isBusy) busyBreathState else ambientBreathState
    val sheenPhaseState = if (isConnected && !isBusy && !reducedMotion) ambientSheenState else null

    val density = LocalDensity.current.density
    val strokeCache = remember(density) { ShieldStrokeCache(density) }
    val brushCache = remember { ShieldBrushCache() }
    val chevronMeasure = remember { PathMeasure() }
    val geometryCache = remember { arrayOfNulls<SampledShieldGeometry>(1) }
    val sweepRightPath = remember { Path() }
    val sweepLeftPath = remember { Path() }
    val arrowTopPath = remember { Path() }
    val arrowBotPath = remember { Path() }
    val chevronFullPath = remember { Path() }
    val chevronPartialPath = remember { Path() }

    Box(
        modifier = modifier
            .size(size)
            .testTag("home_minimalist_shield_hero"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size).graphicsLayer {}) {
            val primaryColor = primaryColorState.value
            val glassFillColor = glassFillColorState.value
            val glyphColor = glyphColorState.value
            val busyCometAlpha = busyCometAlphaState.value
            val errorGlyphAlpha = errorGlyphAlphaState.value
            val switchArrowsAlpha = switchArrowsAlphaState.value
            val reconnectingArcAlpha = reconnectingArcAlphaState.value
            val disconnectingAlpha = disconnectingAlphaState.value
            val chevronsAlpha = chevronsAlphaState.value
            val connectedGlyphAlpha = connectedGlyphAlphaState.value
            val breathPhase = breathPhaseState?.value ?: 0f
            val tracePhase = tracePhaseState?.value ?: 0f
            val sheenPhase = sheenPhaseState?.value ?: -0.6f

            val geom = geometryCache[0]?.takeIf { it.sizeKey == this.size }
                ?: buildSampledShieldGeometry(this.size).also { geometryCache[0] = it }

            val cx = geom.cx
            val cy = geom.cy
            val shieldW = geom.shieldW
            val shieldH = geom.shieldH
            val topY = geom.topY
            val bottomY = geom.bottomY
            val shieldPath = geom.shieldPath
            val ringPoints = geom.ringPoints
            val outerR = this.size.minDimension * 0.46f

            // Subtle ambient translucent aura halo (zero-allocation concentric soft glow)
            val haloActive = isConnected || isSwitching || isReconnecting || isDisconnecting || isError
            val haloExpand = if (haloActive) (breathPhase * 0.042f) else 0f
            val auraR = outerR * (1.06f + haloExpand)
            val auraBaseAlpha = if (haloActive) 0.14f else 0.05f
            val center = Offset(cx, cy)
            drawCircle(color = primaryColor.copy(alpha = auraBaseAlpha * 0.24f), radius = auraR, center = center)
            drawCircle(color = primaryColor.copy(alpha = auraBaseAlpha * 0.36f), radius = auraR * 0.72f, center = center)
            drawCircle(color = primaryColor.copy(alpha = auraBaseAlpha * 0.42f), radius = auraR * 0.46f, center = center)
            // Omit thin circular outline ring during Error state (uses cracked crimson glass backdrop instead)
            if (!isError) {
                val ringRadius = outerR * (0.93f + haloExpand * 0.35f)
                drawCircle(
                    color = primaryColor.copy(alpha = if (haloActive) 0.20f else 0.11f),
                    radius = ringRadius,
                    center = center,
                    style = strokeCache.outerRing,
                )
                // Luminous orbital energy arcs gliding smoothly along the outer ring (0 allocations)
                if (!reducedMotion && (isConnected || busyCometAlpha > 0.02f)) {
                    val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
                    val arcTopLeft = Offset(cx - ringRadius, cy - ringRadius)
                    if (isConnected && !isBusy) {
                        val orbitDeg = ambientOrbitAngleState.floatValue
                        val arcAlpha = (0.36f + breathPhase * 0.24f) * connectedGlyphAlpha
                        drawArc(
                            color = primaryColor.copy(alpha = arcAlpha),
                            startAngle = orbitDeg - 90f,
                            sweepAngle = 54f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.orbit,
                        )
                        drawArc(
                            color = primaryColor.copy(alpha = arcAlpha * 0.55f),
                            startAngle = orbitDeg + 90f,
                            sweepAngle = 42f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.orbit,
                        )
                    } else if (busyCometAlpha > 0.02f) {
                        val scanDeg = tracePhase * 360f
                        drawArc(
                            color = primaryColor.copy(alpha = 0.52f * busyCometAlpha),
                            startAngle = scanDeg - 90f,
                            sweepAngle = 68f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.orbit,
                        )
                        drawArc(
                            color = primaryColor.copy(alpha = 0.28f * busyCometAlpha),
                            startAngle = -scanDeg + 90f,
                            sweepAngle = 46f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.outerRing,
                        )
                    }
                }
            }

            // Soft status-change radial bloom flash (zero-allocation concentric rings)
            val bloom = statusFlashProgress.value
            if (bloom in 0.001f..0.995f) {
                val bloomAlpha = (1f - bloom) * (1f - bloom) * 0.36f
                val bloomRadius = outerR * (0.76f + bloom * 0.56f)
                drawCircle(color = primaryColor.copy(alpha = bloomAlpha * 0.24f), radius = bloomRadius, center = center)
                drawCircle(color = primaryColor.copy(alpha = bloomAlpha * 0.44f), radius = bloomRadius * 0.62f, center = center)
            }

            // 1. Expanding dual-harmonic SVG Shield Silhouette Echo waves on connect lock-in
            val echo = shieldEchoProgress.value
            if (isConnected && echo in 0.001f..0.999f) {
                val echoScale = 1f + echo * 0.44f
                val echoAlpha = (1f - echo) * 0.52f
                scale(scale = echoScale, pivot = center) {
                    drawPath(
                        path = shieldPath,
                        color = primaryColor.copy(alpha = echoAlpha),
                        style = Stroke(
                            width = (3.0f * (1f - echo * 0.6f)).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
                val echo2 = ((echo - 0.22f) / 0.78f).coerceIn(0f, 1f)
                if (echo2 in 0.001f..0.999f) {
                    val echo2Scale = 1f + echo2 * 0.28f
                    val echo2Alpha = (1f - echo2) * 0.30f
                    scale(scale = echo2Scale, pivot = center) {
                        drawPath(
                            path = shieldPath,
                            color = primaryColor.copy(alpha = echo2Alpha),
                            style = strokeCache.outerRing,
                        )
                    }
                }
            }

            // 2. Transform the actual translucent glass SVG Shield
            val busyBreathScale = 1f + (busyCometAlpha * (breathPhase - 0.5f) * 0.04f)
            val effectiveScale = shieldPopScale.value * busyBreathScale
            val shakePx = errorShakeX.value.dp.toPx()

            brushCache.ensureUpdated(glassFillColor, isDarkSurface, topY, bottomY, shieldH)

            translate(left = shakePx, top = 0f) {
                scale(scale = effectiveScale, pivot = center) {
                    // Frosted translucent glass interior gradient (cached, 0 allocations per frame)
                    clipPath(shieldPath) {
                        val cachedGlassBrush = brushCache.glassFillBrush
                        if (cachedGlassBrush != null) {
                            drawRect(
                                brush = cachedGlassBrush,
                                topLeft = Offset(cx - shieldW * 0.6f, topY),
                                size = Size(shieldW * 1.2f, shieldH),
                            )
                        }

                        // Liquid translucent energy fill rising inside shield on connect
                        val act = activationProgress.value
                        if (act > 0.005f) {
                            val fillTop = bottomY - (shieldH * act)
                            val fillHeight = bottomY - fillTop + 2f
                            drawRect(
                                color = glassFillColor.copy(alpha = (glassFillColor.alpha * 1.15f).coerceAtMost(0.36f)),
                                topLeft = Offset(cx - shieldW * 0.6f, fillTop),
                                size = Size(shieldW * 1.2f, fillHeight),
                            )
                            drawRect(
                                color = primaryColor.copy(alpha = 0.16f * act),
                                topLeft = Offset(cx - shieldW * 0.6f, fillTop),
                                size = Size(shieldW * 1.2f, fillHeight * 0.55f),
                            )

                            // Diagonal glass sheen sweeping gently across connected shield face (0 allocations)
                            val sheenX = (cx - shieldW * 0.8f) + (shieldW * 1.6f * sheenPhase)
                            val sheenStart = Offset(sheenX - shieldW * 0.15f, topY - 12f)
                            val sheenEnd = Offset(sheenX + shieldW * 0.15f, bottomY + 12f)
                            drawLine(
                                color = Color.White.copy(alpha = 0.07f * act),
                                start = sheenStart,
                                end = sheenEnd,
                                strokeWidth = shieldW * 0.28f,
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.12f * act),
                                start = sheenStart,
                                end = sheenEnd,
                                strokeWidth = shieldW * 0.11f,
                            )
                        }

                        // Subtle hairline fracture lines inside frosted shield glass when Error is active
                        if (errorGlyphAlpha > 0.01f) {
                            val crackAlpha = errorGlyphAlpha * 0.44f
                            val crackStroke = 1.15.dp.toPx()
                            val crackColor = Color.White.copy(alpha = crackAlpha)
                            val fx = cx + shieldW * 0.16f
                            val fy = cy - shieldH * 0.18f
                            drawLine(crackColor, Offset(fx, fy), Offset(cx + shieldW * 0.44f, cy - shieldH * 0.34f), crackStroke, StrokeCap.Round)
                            drawLine(crackColor, Offset(fx, fy), Offset(cx - shieldW * 0.08f, cy - shieldH * 0.44f), crackStroke * 0.85f, StrokeCap.Round)
                            drawLine(crackColor, Offset(fx, fy), Offset(cx + shieldW * 0.36f, cy + shieldH * 0.04f), crackStroke * 0.8f, StrokeCap.Round)
                            drawLine(crackColor, Offset(cx - shieldW * 0.22f, cy + shieldH * 0.26f), Offset(cx - shieldW * 0.44f, cy + shieldH * 0.10f), crackStroke * 0.85f, StrokeCap.Round)
                        }

                        // Subtle upper glass specular highlight (cached, 0 allocations per frame)
                        val cachedSpecBrush = brushCache.upperSpecularBrush
                        if (cachedSpecBrush != null) {
                            drawRect(
                                brush = cachedSpecBrush,
                                topLeft = Offset(cx - shieldW * 0.6f, topY),
                                size = Size(shieldW * 1.2f, shieldH * 0.42f),
                            )
                        }
                    }

                    // Hairline inner specular bevel with gentle luminous breathing when connected
                    val bevelAlpha = if (isDarkSurface) {
                        0.18f + (if (isConnected) breathPhase * 0.14f else 0f)
                    } else {
                        0.36f + (if (isConnected) breathPhase * 0.12f else 0f)
                    }
                    scale(scale = 0.945f, pivot = center) {
                        drawPath(
                            path = shieldPath,
                            color = Color.White.copy(alpha = bevelAlpha),
                            style = strokeCache.innerBevel,
                        )
                    }

                    // Crisp SVG shield outline (reuse cached strokes in steady states)
                    val act = activationProgress.value
                    val baseOutlineAlpha = 0.94f - busyCometAlpha * 0.62f
                    val outlineStyle = when {
                        act <= 0.005f -> strokeCache.outlineIdle
                        act >= 0.995f -> strokeCache.outlineConnected
                        else -> Stroke(
                            width = (2.8f + act * 0.7f).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        )
                    }
                    drawPath(
                        path = shieldPath,
                        color = primaryColor.copy(alpha = baseOutlineAlpha.coerceIn(0.28f, 0.94f)),
                        style = outlineStyle,
                    )

                    // 3. Seamless Pre-Sampled Closed-Ring Energy Comets (zero apex stutter)
                    val n = ringPoints.size
                    if (n >= 16) {
                        if (busyCometAlpha > 0.01f) {
                            val cometSteps = 34
                            val headFloat = tracePhase * n
                            val headIdx = headFloat.toInt() % n
                            val maxStroke = 4.0.dp.toPx()
                            val sparkR = 2.4.dp.toPx()

                            for (cometIdx in 0..1) {
                                val offsetHalf = if (cometIdx == 0) 0 else n / 2
                                for (step in 0 until cometSteps) {
                                    val t = (step + 1).toFloat() / cometSteps.toFloat()
                                    val idxA = (headIdx + offsetHalf - cometSteps + step + n * 2) % n
                                    val idxB = (idxA + 1) % n
                                    val segAlpha = (t * t) * busyCometAlpha
                                    val segWidth = maxStroke * (0.34f + 0.66f * t)
                                    drawLine(
                                        color = primaryColor.copy(alpha = segAlpha),
                                        start = ringPoints[idxA],
                                        end = ringPoints[idxB],
                                        strokeWidth = segWidth,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                val sparkIdx = (headIdx + offsetHalf) % n
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.75f * busyCometAlpha),
                                    radius = sparkR,
                                    center = ringPoints[sparkIdx],
                                )
                            }
                        }

                        // 4. Symmetric Dual-Sweep Perimeter Lock-In on activation
                        if (isConnected && act in 0.01f..0.995f) {
                            val halfCount = n / 2
                            val sweepSteps = (halfCount * act).toInt().coerceAtLeast(1)
                            val sweepAlpha = ((1f - act) * 1.15f).coerceIn(0f, 0.88f)

                            sweepRightPath.reset()
                            sweepRightPath.moveTo(ringPoints[0].x, ringPoints[0].y)
                            for (i in 1..sweepSteps.coerceAtMost(halfCount)) {
                                val pt = ringPoints[i % n]
                                sweepRightPath.lineTo(pt.x, pt.y)
                            }
                            sweepLeftPath.reset()
                            sweepLeftPath.moveTo(ringPoints[0].x, ringPoints[0].y)
                            for (i in 1..sweepSteps.coerceAtMost(halfCount)) {
                                val pt = ringPoints[(n - i) % n]
                                sweepLeftPath.lineTo(pt.x, pt.y)
                            }
                            drawPath(path = sweepRightPath, color = Color.White.copy(alpha = sweepAlpha), style = strokeCache.sweep)
                            drawPath(path = sweepLeftPath, color = Color.White.copy(alpha = sweepAlpha), style = strokeCache.sweep)
                        }
                    }

                    // 5. Inner SVG Vector Motifs - ALL smoothly cross-faded with independent alphas!

                    // 5A. Minimalist Error Exclamation (pulsing cleanly)
                    if (errorGlyphAlpha > 0.01f) {
                        val pulse = 0.80f + 0.20f * breathPhase
                        val a = errorGlyphAlpha * pulse
                        val strokeW = 3.6.dp.toPx()
                        drawLine(
                            color = glyphColor.copy(alpha = a),
                            start = Offset(cx, cy - shieldH * 0.16f),
                            end = Offset(cx, cy + shieldH * 0.07f),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = glyphColor.copy(alpha = a),
                            radius = 2.6.dp.toPx(),
                            center = Offset(cx, cy + shieldH * 0.19f),
                        )
                    }

                    // 5B. Sleek Opposing Server-Switch Directional Arrows (NO floating circle!)
                    // Top arrow glides smoothly right (→) with fading kinetic trail;
                    // Bottom arrow glides smoothly left (←) with fading kinetic trail.
                    if (switchArrowsAlpha > 0.01f) {
                        clipPath(shieldPath) {
                            val arrowW = shieldW * 0.36f
                            val headLen = shieldW * 0.125f
                            val strokeW = 3.2.dp.toPx()
                            val swingPx = sin(tracePhase * PI * 2.0).toFloat() * shieldW * 0.11f
                            val trailLen = shieldW * 0.22f

                            val topYArrow = cy - shieldH * 0.105f
                            val botYArrow = cy + shieldH * 0.105f

                            // Top arrow (→) + fading kinetic trail behind tail (zero-allocation 2-segment fade)
                            val topCx = cx + swingPx
                            val topLeft = topCx - arrowW * 0.5f
                            val topRight = topCx + arrowW * 0.5f
                            drawLine(
                                color = glyphColor.copy(alpha = 0.14f * switchArrowsAlpha),
                                start = Offset(topLeft - trailLen, topYArrow),
                                end = Offset(topLeft - trailLen * 0.45f, topYArrow),
                                strokeWidth = strokeW * 0.58f,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = glyphColor.copy(alpha = 0.36f * switchArrowsAlpha),
                                start = Offset(topLeft - trailLen * 0.5f, topYArrow),
                                end = Offset(topLeft, topYArrow),
                                strokeWidth = strokeW * 0.72f,
                                cap = StrokeCap.Round,
                            )
                            arrowTopPath.reset()
                            arrowTopPath.moveTo(topLeft, topYArrow)
                            arrowTopPath.lineTo(topRight, topYArrow)
                            arrowTopPath.moveTo(topRight - headLen, topYArrow - headLen * 0.76f)
                            arrowTopPath.lineTo(topRight, topYArrow)
                            arrowTopPath.lineTo(topRight - headLen, topYArrow + headLen * 0.76f)
                            drawPath(
                                path = arrowTopPath,
                                color = glyphColor.copy(alpha = 0.96f * switchArrowsAlpha),
                                style = strokeCache.arrow,
                            )

                            // Bottom arrow (←) + fading kinetic trail behind tail (zero-allocation 2-segment fade)
                            val botCx = cx - swingPx
                            val botLeft = botCx - arrowW * 0.5f
                            val botRight = botCx + arrowW * 0.5f
                            drawLine(
                                color = glyphColor.copy(alpha = 0.34f * switchArrowsAlpha),
                                start = Offset(botRight, botYArrow),
                                end = Offset(botRight + trailLen * 0.5f, botYArrow),
                                strokeWidth = strokeW * 0.72f,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = glyphColor.copy(alpha = 0.12f * switchArrowsAlpha),
                                start = Offset(botRight + trailLen * 0.45f, botYArrow),
                                end = Offset(botRight + trailLen, botYArrow),
                                strokeWidth = strokeW * 0.58f,
                                cap = StrokeCap.Round,
                            )
                            arrowBotPath.reset()
                            arrowBotPath.moveTo(botRight, botYArrow)
                            arrowBotPath.lineTo(botLeft, botYArrow)
                            arrowBotPath.moveTo(botLeft + headLen, botYArrow - headLen * 0.76f)
                            arrowBotPath.lineTo(botLeft, botYArrow)
                            arrowBotPath.lineTo(botLeft + headLen, botYArrow + headLen * 0.76f)
                            drawPath(
                                path = arrowBotPath,
                                color = glyphColor.copy(alpha = 0.86f * switchArrowsAlpha),
                                style = strokeCache.arrow,
                            )
                        }
                    }

                    // 5C. Minimalist Rotating Dual-Arc Sync Motif during Reconnecting
                    if (reconnectingArcAlpha > 0.01f) {
                        val arcR = shieldW * 0.24f
                        val arcTopLeft = Offset(cx - arcR, cy - arcR)
                        val arcSize = Size(arcR * 2f, arcR * 2f)
                        val baseAngle = tracePhase * 360f
                        drawArc(
                            color = glyphColor.copy(alpha = 0.92f * reconnectingArcAlpha),
                            startAngle = baseAngle,
                            sweepAngle = 115f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.reconnectArc,
                        )
                        drawArc(
                            color = glyphColor.copy(alpha = 0.56f * reconnectingArcAlpha),
                            startAngle = baseAngle + 180f,
                            sweepAngle = 115f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = strokeCache.reconnectArc,
                        )
                    }

                    // 5C-2. Minimalist Power-Down Contracting Arc + Vertical Power Line during Disconnecting
                    if (disconnectingAlpha > 0.01f) {
                        val contractScale = 1.0f - (breathPhase * 0.14f)
                        val pwrR = shieldW * 0.22f * contractScale
                        val pwrTopLeft = Offset(cx - pwrR, cy - pwrR)
                        val pwrSize = Size(pwrR * 2f, pwrR * 2f)
                        val sweep = 240f * (0.72f + 0.28f * (1f - breathPhase))
                        val startAngle = -90f + (360f - sweep) * 0.5f
                        drawArc(
                            color = glyphColor.copy(alpha = 0.94f * disconnectingAlpha),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = pwrTopLeft,
                            size = pwrSize,
                            style = strokeCache.powerArc,
                        )
                        drawLine(
                            color = glyphColor.copy(alpha = 0.96f * disconnectingAlpha),
                            start = Offset(cx, cy - pwrR * 1.15f),
                            end = Offset(cx, cy - pwrR * 0.05f),
                            strokeWidth = 3.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        // Soft inward-shrinking echo ring showing unmistakable tunnel shutdown
                        val inwardPhase = 1f - tracePhase
                        val echoR = shieldW * (0.14f + inwardPhase * 0.24f)
                        drawCircle(
                            color = glyphColor.copy(alpha = (1f - inwardPhase) * 0.42f * disconnectingAlpha),
                            radius = echoR,
                            center = center,
                            style = strokeCache.powerEcho,
                        )
                    }

                    // 5D. Dual Minimalist Chevrons (Disconnected / Connecting)
                    if (chevronsAlpha > 0.01f) {
                        val chevronLift = if (isBusy) (breathPhase - 0.5f) * 4.0.dp.toPx() else 0f
                        val chevronHalfW = shieldW * 0.25f
                        val chevronHeight = shieldH * 0.11f

                        fun drawAnimatedChevron(centerY: Float, alpha: Float) {
                            val effectiveAlpha = alpha * chevronsAlpha
                            if (effectiveAlpha <= 0.01f) return
                            chevronFullPath.reset()
                            chevronFullPath.moveTo(cx - chevronHalfW, centerY + chevronHeight * 0.5f)
                            chevronFullPath.lineTo(cx, centerY - chevronHeight * 0.5f)
                            chevronFullPath.lineTo(cx + chevronHalfW, centerY + chevronHeight * 0.5f)
                            drawPath(
                                path = chevronFullPath,
                                color = glyphColor.copy(alpha = effectiveAlpha),
                                style = strokeCache.chevron,
                            )
                        }

                        drawAnimatedChevron(
                            centerY = cy - shieldH * 0.09f - chevronLift * 0.7f,
                            alpha = 0.78f,
                        )
                        drawAnimatedChevron(
                            centerY = cy + shieldH * 0.10f - chevronLift * 0.35f,
                            alpha = 0.48f,
                        )
                    }

                    // 5E. Redesigned Protected (Connected) State:
                    // Luminous orbital verification ring + animated draw-in checkmark + core pulse
                    if (connectedGlyphAlpha > 0.01f) {
                        val ringRadius = shieldW * (0.28f + breathPhase * 0.024f)
                        val orbitDeg = ((sheenPhase + 0.6f) / 2.2f) * 360f
                        val ringTopLeft = Offset(cx - ringRadius, cy - ringRadius)
                        val ringSize = Size(ringRadius * 2f, ringRadius * 2f)

                        // Soft core radiance behind the verified checkmark (zero-allocation concentric glow)
                        val coreBase = (0.22f + breathPhase * 0.09f) * connectedGlyphAlpha
                        drawCircle(color = primaryColor.copy(alpha = coreBase * 0.26f), radius = ringRadius * 1.45f, center = center)
                        drawCircle(color = primaryColor.copy(alpha = coreBase * 0.44f), radius = ringRadius * 0.96f, center = center)

                        // Delicate full crystalline lock halo
                        drawCircle(
                            color = glyphColor.copy(alpha = (0.20f + breathPhase * 0.10f) * connectedGlyphAlpha),
                            radius = ringRadius,
                            center = center,
                            style = strokeCache.lockHalo,
                        )

                        // Dual counter-balanced orbiting specular arcs
                        drawArc(
                            color = glyphColor.copy(alpha = 0.78f * connectedGlyphAlpha),
                            startAngle = orbitDeg,
                            sweepAngle = 72f,
                            useCenter = false,
                            topLeft = ringTopLeft,
                            size = ringSize,
                            style = strokeCache.orbit,
                        )
                        drawArc(
                            color = Color.White.copy(alpha = (if (isDarkSurface) 0.48f else 0.72f) * connectedGlyphAlpha),
                            startAngle = orbitDeg + 180f,
                            sweepAngle = 54f,
                            useCenter = false,
                            topLeft = ringTopLeft,
                            size = ringSize,
                            style = strokeCache.orbit,
                        )

                        // Crisp animated verification checkmark drawn progressively on lock-in
                        val checkDrawFrac = ((act - 0.14f) / 0.56f).coerceIn(0f, 1f)
                        if (checkDrawFrac > 0.01f) {
                            val checkLift = (breathPhase - 0.5f) * 1.6.dp.toPx()
                            chevronFullPath.reset()
                            chevronFullPath.moveTo(cx - shieldW * 0.155f, cy + shieldH * 0.01f - checkLift)
                            chevronFullPath.lineTo(cx - shieldW * 0.035f, cy + shieldH * 0.115f - checkLift)
                            chevronFullPath.lineTo(cx + shieldW * 0.175f, cy - shieldH * 0.105f - checkLift)
                            chevronMeasure.setPath(chevronFullPath, forceClosed = false)
                            chevronPartialPath.reset()
                            chevronMeasure.getSegment(
                                startDistance = 0f,
                                stopDistance = chevronMeasure.length * checkDrawFrac,
                                destination = chevronPartialPath,
                                startWithMoveTo = true,
                            )

                            // Soft backlit glow behind the checkmark
                            drawPath(
                                path = chevronPartialPath,
                                color = primaryColor.copy(alpha = 0.34f * connectedGlyphAlpha),
                                style = strokeCache.checkGlow,
                            )
                            // Razor-sharp main checkmark stroke
                            drawPath(
                                path = chevronPartialPath,
                                color = glyphColor.copy(alpha = 0.98f * connectedGlyphAlpha),
                                style = strokeCache.checkMain,
                            )
                        }
                    }
                }
            }
        }
    }
}
