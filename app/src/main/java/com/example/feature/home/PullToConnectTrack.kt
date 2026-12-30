package com.example.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.ui.localization.tr
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalGlassDesign
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.domain.model.GlowBarMode
import com.example.domain.model.VpnConnectionState
import com.example.core.haptics.HapticEngine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Pull-to-connect Material 3 track:
 * - Pull right to connect; thumb holds on the right while connecting or connected.
 * - Pull left or tap to disconnect; springs back to the left on error.
 * - Reports thumb root coordinates so the water wave launches from the thumb center on connect.
 */
@Composable
fun PullToConnectTrack(
    connectionState: VpnConnectionState,
    enabled: Boolean,
    hapticEngine: HapticEngine,
    onToggleTriggered: (originRootPx: Offset) -> Unit,
    onOriginUpdated: (originRootPx: Offset) -> Unit = {},
    glowBarMode: GlowBarMode = GlowBarMode.SLIDER_TRACK,
    glowBarIntensity: Float = 0.85f,
    glowBarReactToVpn: Boolean = true,
    disconnectedAtMillis: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val isConnected = connectionState is VpnConnectionState.Connected
    val isSwitchingOrReconnecting = connectionState is VpnConnectionState.SwitchingServer ||
        connectionState is VpnConnectionState.Reconnecting ||
        connectionState is VpnConnectionState.WaitingForNetwork
    val isConnecting = connectionState is VpnConnectionState.Connecting || isSwitchingOrReconnecting
    val isDisconnecting = connectionState is VpnConnectionState.Disconnecting
    val isError = connectionState is VpnConnectionState.Error

    val isDarkSurface = MaterialTheme.colorScheme.surface.red * 0.299f +
        MaterialTheme.colorScheme.surface.green * 0.587f +
        MaterialTheme.colorScheme.surface.blue * 0.114f < 0.45f
    val amberAccent = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFFFFC145) else androidx.compose.ui.graphics.Color(0xFFD48800)
    val amberTrack = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFF3E2D00).copy(alpha = 0.76f) else androidx.compose.ui.graphics.Color(0xFFFFEAB5)
    val amberOnThumb = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFF281B00) else androidx.compose.ui.graphics.Color.White
    val disconnectingAccent = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFFFF8A65) else androidx.compose.ui.graphics.Color(0xFFD84315)
    val disconnectingTrack = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFF3E1F18).copy(alpha = 0.80f) else androidx.compose.ui.graphics.Color(0xFFFFDDD2)
    val disconnectingOnThumb = if (isDarkSurface) androidx.compose.ui.graphics.Color(0xFF2B100A) else androidx.compose.ui.graphics.Color.White

    val animateSliderColors = com.example.vpn.service.VpnStateHolder.shouldAnimateCurrentTransition()

    val trackColor by animateColorAsState(
        targetValue = when {
            isDisconnecting -> disconnectingTrack
            isConnected -> MaterialTheme.colorScheme.tertiaryContainer
            isSwitchingOrReconnecting -> amberTrack
            isConnecting -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (animateSliderColors) tween(durationMillis = 320, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "trackColor",
    )

    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant
            isDisconnecting -> disconnectingAccent
            isConnected -> MaterialTheme.colorScheme.tertiary
            isSwitchingOrReconnecting -> amberAccent
            isError -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = if (animateSliderColors) tween(durationMillis = 300, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "thumbColor",
    )

    val onThumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
            isDisconnecting -> disconnectingOnThumb
            isConnected -> MaterialTheme.colorScheme.onTertiary
            isSwitchingOrReconnecting -> amberOnThumb
            isError -> MaterialTheme.colorScheme.onError
            else -> MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = if (animateSliderColors) tween(durationMillis = 300, easing = FastOutSlowInEasing) else androidx.compose.animation.core.snap(),
        label = "onThumbColor",
    )

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thumbSizeDp = 60.dp
    val paddingDp = 7.dp
    val thumbHalfWithPadPx = with(density) { (paddingDp + thumbSizeDp / 2).toPx() }
    val tapSlopPx = with(density) { 28.dp.toPx() }
    val minDragLockSlopPx = with(density) { 16.dp.toPx() }

    val dragOffsetPx = remember { Animatable(0f) }
    // Plain non-State layout coordinates [rootX, rootY, heightPx] so scrolling never recomposes this track!
    val trackLayout = remember { FloatArray(3) }
    var lastMaxDragPx by remember { mutableFloatStateOf(1f) }
    var isUserDragging by remember { mutableStateOf(false) }
    var liveDragOffsetPx by remember { mutableFloatStateOf(0f) }
    val lastToggleAtMs = remember { longArrayOf(-1_000L) }
    fun currentOffsetPx(): Float = if (isUserDragging) liveDragOffsetPx else dragOffsetPx.value

    fun thumbCenterRootPx(offsetPx: Float): Offset = Offset(
        x = trackLayout[0] + thumbHalfWithPadPx + offsetPx,
        y = trackLayout[1] + trackLayout[2] * 0.5f,
    )

    fun triggerTapToggle() {
        if (!enabled || isDisconnecting) return
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastToggleAtMs[0] < 350L) return
        lastToggleAtMs[0] = nowMs
        val willConnect = !isConnected && !isConnecting
        val finalOffsetPx = if (willConnect) lastMaxDragPx else 0f
        val finalCenterRoot = thumbCenterRootPx(finalOffsetPx)
        onOriginUpdated(finalCenterRoot)
        if (willConnect) {
            hapticEngine.onPullHoldLatch()
            scope.launch {
                dragOffsetPx.animateTo(
                    targetValue = lastMaxDragPx,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        } else {
            hapticEngine.onDisconnectingStart()
            scope.launch {
                dragOffsetPx.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
        onToggleTriggered(finalCenterRoot)
    }

    // Only run the infinite pulse animation while actually connecting/disconnecting AND in foreground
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
    val reducedMotion = com.example.core.ui.theme.LocalReducedMotion.current
    val shouldPulse = (isConnecting || isDisconnecting) && isResumed && !reducedMotion
    val puckBreathingScaleState = if (shouldPulse) {
        val connectingPulse = rememberInfiniteTransition(label = "puckPulse")
        connectingPulse.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "puckBreath",
        )
    } else {
        null
    }

    // Sync thumb position smoothly with real VPN state:
    // RIGHT while Connecting, Reconnecting, WaitingForNetwork, or Connected; LEFT when Disconnected, Disconnecting, or Error!
    // When returning to the app after an older background disconnect (> 2.5s ago), snap immediately so the slider
    // never replays a delayed disconnect animation.
    LaunchedEffect(connectionState, lastMaxDragPx) {
        if (lastMaxDragPx <= 1f || isUserDragging) return@LaunchedEffect
        val target = when (connectionState) {
            is VpnConnectionState.Connecting,
            is VpnConnectionState.SwitchingServer,
            is VpnConnectionState.Reconnecting,
            is VpnConnectionState.WaitingForNetwork,
            is VpnConnectionState.Connected,
            -> lastMaxDragPx
            is VpnConnectionState.Disconnected,
            is VpnConnectionState.Disconnecting,
            is VpnConnectionState.Error,
            -> 0f
        }
        if (!com.example.vpn.service.VpnStateHolder.shouldAnimateCurrentTransition()) {
            dragOffsetPx.snapTo(target)
        } else {
            dragOffsetPx.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    val actionLabel = when (connectionState) {
        is VpnConnectionState.SwitchingServer -> stringResource(R.string.swipe_switching_server, connectionState.toServer.cleanName)
        is VpnConnectionState.Reconnecting -> stringResource(R.string.swipe_reconnecting_progress, connectionState.attempt, connectionState.maxAttempts)
        is VpnConnectionState.WaitingForNetwork -> tr("Ожидание сети… (нажмите для отмены)", "Waiting for network… (tap to cancel)")
        is VpnConnectionState.Connecting -> stringResource(R.string.swipe_connecting_cancel)
        is VpnConnectionState.Disconnecting -> stringResource(R.string.swipe_disconnecting)
        is VpnConnectionState.Connected -> stringResource(R.string.swipe_connected_hint)
        else -> stringResource(R.string.swipe_to_connect)
    }

    val glassEnabled = LocalGlassDesign.current.enabled
    val resolvedTrackColor = glassContainerColor(trackColor, tier = GlassTier.SLIDER)
    val sliderGlassBorder = glassBorderStroke(tier = GlassTier.SLIDER)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(37.dp))
                .background(resolvedTrackColor)
                .then(
                    if (glassEnabled) {
                        Modifier.glassSurfaceEffect(
                            cornerRadius = 37.dp,
                            tier = GlassTier.SLIDER,
                            variantSeed = 0,
                        )
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (glassEnabled && sliderGlassBorder != null) {
                        Modifier.border(
                            border = sliderGlassBorder,
                            shape = RoundedCornerShape(37.dp),
                        )
                    } else {
                        Modifier.border(
                            width = 1.dp,
                            color = when {
                                isDisconnecting -> disconnectingAccent.copy(alpha = 0.55f)
                                isConnected -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                                isConnecting -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            },
                            shape = RoundedCornerShape(37.dp),
                        )
                    },
                )
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    trackLayout[0] = pos.x
                    trackLayout[1] = pos.y
                    trackLayout[2] = coords.size.height.toFloat()
                    if (trackLayout[2] > 0f && lastMaxDragPx > 1f) {
                        val anchorOffset = if (isConnected || isConnecting) lastMaxDragPx else 0f
                        onOriginUpdated(thumbCenterRootPx(anchorOffset))
                    }
                }
                .semantics { contentDescription = actionLabel }
                .testTag("pull_to_connect_track")
                .clickable(
                    enabled = enabled && !isDisconnecting,
                    role = Role.Button,
                    onClick = { triggerTapToggle() },
                ),
        ) {
        val maxDragPx = with(density) { (maxWidth - thumbSizeDp - paddingDp * 2).toPx().coerceAtLeast(1f) }
        SideEffect {
            if (lastMaxDragPx != maxDragPx) {
                lastMaxDragPx = maxDragPx
            }
        }

        // Discrete threshold states so dragging/springing NEVER recomposes the whole track at 120fps!
        val isPastMidpoint by remember(maxDragPx) {
            derivedStateOf { (currentOffsetPx() / maxDragPx) > 0.5f }
        }
        val showReleaseToConnect by remember(maxDragPx, isConnected, isConnecting) {
            derivedStateOf { isUserDragging && !isConnected && !isConnecting && (currentOffsetPx() / maxDragPx) > 0.62f }
        }
        val showReleaseToDisconnect by remember(maxDragPx, isConnected) {
            derivedStateOf { isUserDragging && isConnected && (currentOffsetPx() / maxDragPx) < 0.40f }
        }

        // Report current resting wave anchor whenever connection state updates
        LaunchedEffect(maxDragPx, isConnected, isConnecting) {
            if (trackLayout[2] > 0f) {
                val anchorOffset = if (isConnected || isConnecting) maxDragPx else 0f
                onOriginUpdated(thumbCenterRootPx(anchorOffset))
            }
        }

        // Smooth liquid fill drawn directly in Draw phase (0 compositions while dragging!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = (currentOffsetPx() / maxDragPx).coerceIn(0f, 1f)
                    val fillW = size.width * (0.16f + progress * 0.84f).coerceIn(0f, 1f)
                    val r = size.height * 0.5f
                    drawRoundRect(
                        color = thumbColor.copy(alpha = 0.14f + progress * 0.12f),
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height),
                        cornerRadius = CornerRadius(r, r),
                    )
                },
        )

        // Centered guidance text with adaptive padding so thumb never covers label
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (isPastMidpoint) 22.dp else 74.dp,
                    end = if (isPastMidpoint) 74.dp else 22.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (isConnected && isPastMidpoint) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(18.dp),
                )
            }
            Text(
                text = when {
                    showReleaseToConnect -> stringResource(R.string.swipe_release_now)
                    showReleaseToDisconnect -> stringResource(R.string.swipe_release_to_disconnect)
                    else -> actionLabel
                },
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    isDisconnecting -> disconnectingAccent
                    isConnected -> MaterialTheme.colorScheme.onTertiaryContainer
                    isConnecting -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
            )
            if (!isConnected && !isConnecting && !isDisconnecting && !showReleaseToConnect) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(18.dp),
                )
            }
        }

        // Draggable + tappable smooth-physics puck
        Box(
            modifier = Modifier
                .padding(paddingDp)
                .offset { IntOffset(currentOffsetPx().roundToInt(), 0) }
                .size(thumbSizeDp)
                .graphicsLayer {
                    val s = puckBreathingScaleState?.value ?: 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(thumbColor)
                .testTag("connect_thumb_puck")
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick(label = actionLabel) {
                        triggerTapToggle()
                        true
                    }
                }
                .pointerInput(enabled, isDisconnecting, isConnecting, isConnected, maxDragPx) {
                    if (!enabled || isDisconnecting) return@pointerInput
                    val dragLockSlopPx = maxOf(viewConfiguration.touchSlop, minDragLockSlopPx)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var absDragX = 0f
                        var horizontalLocked = false
                        var verticalCancelled = false
                        var completedNormally = false
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                if (!change.isConsumed || horizontalLocked || !verticalCancelled) {
                                    completedNormally = true
                                }
                                if (!verticalCancelled) {
                                    change.consume()
                                }
                                break
                            }

                            val delta = change.positionChange()
                            val totalDx = change.position.x - downPos.x
                            val totalDy = change.position.y - downPos.y
                            val absDx = kotlin.math.abs(totalDx)
                            val absDy = kotlin.math.abs(totalDy)

                            if (!horizontalLocked && !verticalCancelled) {
                                val distSq = totalDx * totalDx + totalDy * totalDy
                                if (distSq > dragLockSlopPx * dragLockSlopPx) {
                                    if (!isConnecting && absDx >= absDy * 0.85f) {
                                        horizontalLocked = true
                                        liveDragOffsetPx = dragOffsetPx.value
                                        isUserDragging = true
                                        hapticEngine.resetPullTension()
                                    } else if (absDy > dragLockSlopPx * 1.25f && absDy > absDx * 1.25f) {
                                        // Genuine vertical scroll gesture -> yield cleanly to parent LazyColumn
                                        verticalCancelled = true
                                    }
                                }
                            }

                            if (horizontalLocked && delta.x != 0f) {
                                change.consume()
                                absDragX += kotlin.math.abs(delta.x)
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val next = (liveDragOffsetPx + delta.x).coerceIn(0f, maxDragPx)
                                liveDragOffsetPx = next
                                val frac = if (isConnected) 1f - (next / maxDragPx) else (next / maxDragPx)
                                hapticEngine.onPullProgress(frac, isDisconnectingPull = isConnected)
                            }
                        }

                        val endOffsetPx = if (isUserDragging) liveDragOffsetPx else dragOffsetPx.value
                        isUserDragging = false
                        hapticEngine.resetPullTension()

                        if (verticalCancelled || !completedNormally) {
                            // Restore resting position if cancelled mid-drag
                            val restTarget = if (isConnected || isConnecting) maxDragPx else 0f
                            scope.launch {
                                dragOffsetPx.snapTo(endOffsetPx)
                                dragOffsetPx.animateTo(
                                    targetValue = restTarget,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                            }
                            return@awaitEachGesture
                        }

                        val vx = velocityTracker.calculateVelocity().x
                        val isTapGesture = !horizontalLocked ||
                            (absDragX < tapSlopPx && kotlin.math.abs(vx) < 420f)
                        if (isTapGesture) {
                            triggerTapToggle()
                            return@awaitEachGesture
                        }

                        val frac = endOffsetPx / maxDragPx
                        if (!isConnected) {
                            if (frac >= 0.48f || vx > 480f) {
                                hapticEngine.onPullHoldLatch()
                                val finalRightCenter = thumbCenterRootPx(maxDragPx)
                                onOriginUpdated(finalRightCenter)
                                lastToggleAtMs[0] = android.os.SystemClock.elapsedRealtime()
                                scope.launch {
                                    dragOffsetPx.snapTo(endOffsetPx)
                                    dragOffsetPx.animateTo(
                                        targetValue = maxDragPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                                onToggleTriggered(finalRightCenter)
                            } else {
                                scope.launch {
                                    dragOffsetPx.snapTo(endOffsetPx)
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            }
                        } else {
                            if (frac <= 0.52f || vx < -480f) {
                                val finalLeftCenter = thumbCenterRootPx(0f)
                                onOriginUpdated(finalLeftCenter)
                                lastToggleAtMs[0] = android.os.SystemClock.elapsedRealtime()
                                scope.launch {
                                    dragOffsetPx.snapTo(endOffsetPx)
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                                onToggleTriggered(finalLeftCenter)
                            } else {
                                scope.launch {
                                    dragOffsetPx.snapTo(endOffsetPx)
                                    dragOffsetPx.animateTo(
                                        targetValue = maxDragPx,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isConnecting || isDisconnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = onThumbColor,
                    strokeWidth = 2.6.dp,
                )
            } else {
                Icon(
                    imageVector = if (isConnected) Icons.Rounded.Shield else Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = onThumbColor,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        }
    }
}
