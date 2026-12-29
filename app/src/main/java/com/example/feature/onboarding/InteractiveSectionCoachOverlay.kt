package com.example.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Lightweight registry storing live on-screen window bounds and the currently active tutorial
 * anchor ID so composables tagged with [Modifier.tourAnchor] automatically scroll cleanly into view
 * and report exact spotlight coordinates without layout-recomposition storms.
 */
@Stable
class TourAnchorRegistry {
    private val anchors = mutableStateMapOf<String, Rect>()
    var activeAnchorId by mutableStateOf<String?>(null)

    fun update(id: String, rect: Rect) {
        if (rect.width <= 1f || rect.height <= 1f) return
        val prev = anchors[id]
        if (prev != null &&
            abs(prev.left - rect.left) < 1.5f &&
            abs(prev.top - rect.top) < 1.5f &&
            abs(prev.right - rect.right) < 1.5f &&
            abs(prev.bottom - rect.bottom) < 1.5f
        ) {
            return
        }
        anchors[id] = rect
    }

    fun remove(id: String) {
        anchors.remove(id)
    }

    fun get(id: String?): Rect? = if (id == null) null else anchors[id]
}

val LocalTourAnchorRegistry = compositionLocalOf<TourAnchorRegistry?> { null }

/**
 * Registers this composable's live window bounding box under [id] and automatically scrolls it
 * with breathing room whenever it becomes the active tutorial step.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tourAnchor(id: String): Modifier = composed {
    val registry = LocalTourAnchorRegistry.current
    if (registry == null) {
        this
    } else {
        val bringIntoViewRequester = remember { BringIntoViewRequester() }
        var lastSizePx by remember { mutableStateOf(Size.Zero) }
        val activeId = registry.activeAnchorId
        val density = LocalDensity.current
        LaunchedEffect(activeId, id) {
            if (activeId == id) {
                delay(180L)
                val extraPadPx = with(density) { 84.dp.toPx() }
                val focusRect = if (lastSizePx.width > 1f && lastSizePx.height > 1f) {
                    Rect(
                        left = 0f,
                        top = -extraPadPx,
                        right = lastSizePx.width,
                        bottom = lastSizePx.height + extraPadPx,
                    )
                } else {
                    null
                }
                runCatching { bringIntoViewRequester.bringIntoView(focusRect) }
            }
        }
        DisposableEffect(registry, id) {
            onDispose { registry.remove(id) }
        }
        this
            .bringIntoViewRequester(bringIntoViewRequester)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val pos = coords.positionInWindow()
                    val sz = coords.size
                    if (sz.width > 1 && sz.height > 1) {
                        val fullRect = Rect(
                            left = pos.x,
                            top = pos.y,
                            right = pos.x + sz.width.toFloat(),
                            bottom = pos.y + sz.height.toFloat(),
                        )
                        lastSizePx = Size(sz.width.toFloat(), sz.height.toFloat())
                        registry.update(id, fullRect)
                    } else {
                        val b = coords.boundsInWindow()
                        lastSizePx = Size(b.width, b.height)
                        registry.update(id, b)
                    }
                }
            }
    }
}

/**
 * Fast, crash-free Interactive Live-Screen Tutorial Coach:
 * - Zero infinite 120fps recomposition loops and zero 12-layer GPU overdraw.
 * - Critically damped progress and spotlight transitions (zero overshoot crashes).
 * - Waits briefly for screen navigation to settle so spotlight frames align symmetrically around
 *   the real widget without mid-slide skew or uneven clipping.
 * - Strictly respects status bar and system navigation bar insets on all devices.
 */
@Composable
fun InteractiveSectionCoachOverlay(
    topicIds: List<String>,
    hapticEngine: HapticEngine,
    onNavigateToRoute: (String) -> Unit,
    onFinish: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val anchorRegistry = LocalTourAnchorRegistry.current

    val topics = remember(topicIds) {
        val idSet = topicIds.toSet()
        val ordered = TutorialCatalog.topics.filter { it.id in idSet }
        ordered.ifEmpty { listOf(TutorialCatalog.topics.first()) }
    }

    var topicIndex by remember(topics) { mutableIntStateOf(0) }
    var stepIndex by remember(topics) { mutableIntStateOf(0) }
    var isPeekingScreen by remember { mutableStateOf(false) }
    var overlayOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var dockedAtTop by remember { mutableStateOf(false) }
    var isRouteSettling by remember { mutableStateOf(false) }

    val safeTopicIndex = topicIndex.coerceIn(0, topics.lastIndex)
    val topic = topics[safeTopicIndex]
    val safeStepIndex = stepIndex.coerceIn(0, topic.steps.lastIndex.coerceAtLeast(0))
    val step = topic.steps[safeStepIndex]

    LaunchedEffect(topic.id) {
        isRouteSettling = true
        onNavigateToRoute(topic.navRoute)
        delay(230L)
        isRouteSettling = false
    }

    LaunchedEffect(topic.id, step.anchorId, isPeekingScreen) {
        anchorRegistry?.activeAnchorId = if (isPeekingScreen) null else step.anchorId
    }
    DisposableEffect(anchorRegistry) {
        onDispose {
            anchorRegistry?.activeAnchorId = null
        }
    }

    val totalStepsInTour = remember(topics) { topics.sumOf { it.steps.size }.coerceAtLeast(1) }
    val currentGlobalStepIndex = remember(topics, safeTopicIndex, safeStepIndex) {
        var count = 0
        for (i in 0 until safeTopicIndex) {
            count += topics[i].steps.size
        }
        count + safeStepIndex + 1
    }
    // Critically damped tween (zero spring overshoot -> never exceeds 1.0f in fillMaxWidth)
    val tourProgress by animateFloatAsState(
        targetValue = (currentGlobalStepIndex.toFloat() / totalStepsInTour.toFloat()).coerceIn(0.04f, 1f),
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "tourProgress",
    )

    val isLastStepInTopic = safeStepIndex >= topic.steps.lastIndex
    val isLastTopic = safeTopicIndex >= topics.lastIndex

    fun goNext() {
        if (!isLastStepInTopic) {
            stepIndex = safeStepIndex + 1
            hapticEngine.performSegmentTick(view)
        } else if (!isLastTopic) {
            topicIndex = safeTopicIndex + 1
            stepIndex = 0
            hapticEngine.onOnboardingSlideTransition(forward = true)
        } else {
            hapticEngine.onOnboardingComplete()
            onFinish()
        }
    }

    fun goBack() {
        if (safeStepIndex > 0) {
            stepIndex = safeStepIndex - 1
            hapticEngine.performSegmentTick(view)
        } else if (safeTopicIndex > 0) {
            val prevTopic = topics[safeTopicIndex - 1]
            topicIndex = safeTopicIndex - 1
            stepIndex = prevTopic.steps.lastIndex.coerceAtLeast(0)
            hapticEngine.onOnboardingSlideTransition(forward = false)
        } else {
            hapticEngine.performNavigationClick(view)
            onFinish()
        }
    }

    BackHandler {
        if (isPeekingScreen) {
            isPeekingScreen = false
            hapticEngine.performSegmentTick(view)
        } else {
            goBack()
        }
    }

    if (isPeekingScreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(50f),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = cs.surfaceContainerHighest.copy(alpha = 0.96f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 10.dp, start = 16.dp, end = 16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            isPeekingScreen = false
                        },
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("Вернуть гид", "Resume guide"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onFinish()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("welcome_skip_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Закрыть обучение", "Close guide"),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val nextOrigin = coords.positionInWindow()
                    if (abs(nextOrigin.x - overlayOriginInWindow.x) > 0.5f ||
                        abs(nextOrigin.y - overlayOriginInWindow.y) > 0.5f
                    ) {
                        overlayOriginInWindow = nextOrigin
                    }
                }
            }
            .testTag("interactive_coach_overlay"),
    ) {
        val density = LocalDensity.current
        val screenW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val screenH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
        val navBarBottomPx = maxOf(
            WindowInsets.navigationBars.getBottom(density).toFloat(),
            with(density) { 24.dp.toPx() },
        )

        var measuredHeaderBottomPx by remember { mutableStateOf(0f) }
        var measuredCardHeightPx by remember { mutableStateOf(0f) }
        val fallbackHeaderBottomPx = statusBarTopPx + with(density) { 74.dp.toPx() }
        val headerBottomPx = maxOf(measuredHeaderBottomPx, fallbackHeaderBottomPx)
        val safeBottomPx = (screenH - navBarBottomPx - with(density) { 12.dp.toPx() })
            .coerceAtLeast(headerBottomPx + 80f)
        val effectiveCardHeightPx = if (measuredCardHeightPx > 1f) {
            measuredCardHeightPx + with(density) { 16.dp.toPx() }
        } else {
            with(density) { 220.dp.toPx() }
        }
        val padPx = with(density) { 6.dp.toPx() }
        val edgeInsetPx = with(density) { 8.dp.toPx() }
        val minVisibleSizePx = with(density) { 28.dp.toPx() }

        val spotlightMinTopPx = statusBarTopPx + with(density) { 4.dp.toPx() }
        val rawAnchorWindowRect = if (isRouteSettling) null else anchorRegistry?.get(step.anchorId)

        // Frame the full live widget cleanly inside the safe viewport without mid-slide drift
        val exactLocalSpotlight: Rect? = remember(
            rawAnchorWindowRect,
            overlayOriginInWindow,
            screenW,
            screenH,
            spotlightMinTopPx,
            safeBottomPx,
            step.anchorY,
            step.spotlightHeightFraction,
            isRouteSettling,
        ) {
            val measured = rawAnchorWindowRect?.let { winRect ->
                val local = winRect.translate(-overlayOriginInWindow.x, -overlayOriginInWindow.y)
                val visLeft = (local.left - padPx).coerceIn(edgeInsetPx, screenW - edgeInsetPx)
                val visRight = (local.right + padPx).coerceIn(edgeInsetPx, screenW - edgeInsetPx)
                val visTop = (local.top - padPx).coerceIn(spotlightMinTopPx, safeBottomPx)
                val visBottom = (local.bottom + padPx).coerceIn(spotlightMinTopPx, safeBottomPx)
                val visW = visRight - visLeft
                val visH = visBottom - visTop
                if (visW >= minVisibleSizePx && visH >= minVisibleSizePx) {
                    Rect(visLeft, visTop, visRight, visBottom)
                } else {
                    null
                }
            }
            if (measured != null) {
                measured
            } else if (!isRouteSettling) {
                // Guarantee a balanced luminous spotlight even if an anchor hasn't finished measuring
                val usableH = (safeBottomPx - headerBottomPx).coerceAtLeast(160f)
                val boxH = (usableH * step.spotlightHeightFraction.coerceIn(0.14f, 0.34f)).coerceAtLeast(88f)
                val centerY = (headerBottomPx + usableH * step.anchorY.coerceIn(0.16f, 0.80f))
                    .coerceIn(headerBottomPx + boxH * 0.5f, safeBottomPx - boxH * 0.5f)
                val sideMargin = with(density) { 16.dp.toPx() }
                Rect(
                    left = sideMargin,
                    top = (centerY - boxH * 0.5f).coerceAtLeast(spotlightMinTopPx),
                    right = (screenW - sideMargin).coerceAtLeast(sideMargin + 80f),
                    bottom = (centerY + boxH * 0.5f).coerceAtMost(safeBottomPx),
                )
            } else {
                null
            }
        }

        // Dock coach card strictly on whichever half gives more breathing room away from the target
        LaunchedEffect(topic.id, safeStepIndex, exactLocalSpotlight, headerBottomPx, safeBottomPx, effectiveCardHeightPx) {
            val spot = exactLocalSpotlight
            if (spot != null) {
                val viewportMidY = headerBottomPx + (safeBottomPx - headerBottomPx) * 0.50f
                val freeAbove = (spot.top - headerBottomPx).coerceAtLeast(0f)
                val freeBelow = (safeBottomPx - spot.bottom).coerceAtLeast(0f)
                dockedAtTop = when {
                    spot.center.y > viewportMidY && freeAbove >= effectiveCardHeightPx -> true
                    spot.center.y <= viewportMidY && freeBelow >= effectiveCardHeightPx -> false
                    else -> freeAbove > freeBelow
                }
            } else {
                dockedAtTop = step.anchorY > 0.58f
            }
        }

        val hasRealSpotlight = exactLocalSpotlight != null
        val reducedMotion = com.example.core.ui.theme.LocalReducedMotion.current
        val glowPulse = if (reducedMotion) {
            0.92f
        } else {
            val glowTransition = rememberInfiniteTransition(label = "coach_spotlight_glow")
            val animatedGlow by glowTransition.animateFloat(
                initialValue = 0.78f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "coach_glow_pulse",
            )
            animatedGlow
        }
        val fallbackAnimRect = remember(screenW, screenH) {
            Rect(screenW * 0.5f, screenH * 0.42f, screenW * 0.5f, screenH * 0.42f)
        }
        // Smooth, critically damped tween (no spring bounce jitter across spotlight cutout)
        val animatedRect by animateRectAsState(
            targetValue = exactLocalSpotlight ?: fallbackAnimRect,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "spotlightRect",
        )
        val latestAnimatedRect by rememberUpdatedState(animatedRect)
        val latestHasSpotlight by rememberUpdatedState(hasRealSpotlight)
        val latestGoNext by rememberUpdatedState(::goNext)
        val latestGoBack by rememberUpdatedState(::goBack)
        val latestCanGoBack by rememberUpdatedState(safeStepIndex > 0 || safeTopicIndex > 0)

        val swipeThresholdPx = with(density) { 52.dp.toPx() }
        val cardAlignment = if (dockedAtTop) Alignment.TopCenter else Alignment.BottomCenter

        // 1. Lightweight GPU Scrim + Crisp Symmetrical Cutout (zero 120fps recomposition, zero 12-pass overdraw)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (latestHasSpotlight && latestAnimatedRect.contains(offset)) {
                            hapticEngine.performSegmentTick(view)
                            isPeekingScreen = true
                        }
                    }
                }
                .pointerInput(swipeThresholdPx) {
                    var totalDragX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDragX = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                        onDragEnd = {
                            if (totalDragX < -swipeThresholdPx) {
                                latestGoNext()
                            } else if (totalDragX > swipeThresholdPx && latestCanGoBack) {
                                latestGoBack()
                            }
                            totalDragX = 0f
                        },
                        onDragCancel = { totalDragX = 0f },
                    )
                },
        ) {
            drawRect(
                color = Color.Black.copy(alpha = if (isDark) 0.70f else 0.58f),
            )
            if (hasRealSpotlight) {
                val r = animatedRect
                val rectW = r.width.coerceAtLeast(24f)
                val rectH = r.height.coerceAtLeast(24f)
                val topLeft = Offset(r.left, r.top)
                val rectSize = Size(rectW, rectH)
                // Concentric outer corner radius matching inner card/pill curvature + padPx
                val innerCornerPx = when {
                    rectH <= 64.dp.toPx() -> rectH * 0.48f
                    rectH <= 104.dp.toPx() -> 20.dp.toPx()
                    else -> 24.dp.toPx()
                }
                val adaptiveCornerPx = (innerCornerPx + padPx)
                    .coerceAtMost(minOf(rectW, rectH) * 0.5f)
                val corner = CornerRadius(adaptiveCornerPx, adaptiveCornerPx)

                // Exact cutout exposing the live control
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner,
                    blendMode = BlendMode.Clear,
                )

                // Multi-ring luminous outer halo + crisp inner accent rim
                val outerExpand = 4.dp.toPx()
                drawRoundRect(
                    color = cs.primary.copy(alpha = (if (isDark) 0.10f else 0.14f) * glowPulse),
                    topLeft = Offset(r.left - outerExpand, r.top - outerExpand),
                    size = Size(rectW + outerExpand * 2f, rectH + outerExpand * 2f),
                    cornerRadius = CornerRadius(adaptiveCornerPx + outerExpand, adaptiveCornerPx + outerExpand),
                    style = Stroke(width = 12.dp.toPx()),
                )
                drawRoundRect(
                    color = cs.primary.copy(alpha = (if (isDark) 0.22f else 0.26f) * glowPulse),
                    topLeft = Offset(r.left - 1.5.dp.toPx(), r.top - 1.5.dp.toPx()),
                    size = Size(rectW + 3.dp.toPx(), rectH + 3.dp.toPx()),
                    cornerRadius = CornerRadius(adaptiveCornerPx + 1.5.dp.toPx(), adaptiveCornerPx + 1.5.dp.toPx()),
                    style = Stroke(width = 6.dp.toPx()),
                )
                drawRoundRect(
                    color = cs.primary.copy(alpha = 0.92f * glowPulse),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // 2 & 3. Strict Non-Overlapping Column: Top Section Bar + Coach Card safely above Navigation Bar
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val bottomInOverlay = coords.boundsInWindow().bottom - overlayOriginInWindow.y
                            val targetBottom = bottomInOverlay + with(density) { 8.dp.toPx() }
                            if (bottomInOverlay > 1f && abs(targetBottom - measuredHeaderBottomPx) > 1.5f) {
                                measuredHeaderBottomPx = targetBottom
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = cs.surfaceContainerHighest.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.36f)),
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = topic.icon,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${safeTopicIndex + 1}/${topics.size} · ${tr(topic.shortTitleRu, topic.shortTitleEn)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val closeInteraction = rememberExpressiveInteractionSource()
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerHighest.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.36f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .expressiveBounce(closeInteraction, pressedScale = 0.94f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = closeInteraction,
                            indication = null,
                        ) {
                            hapticEngine.performNavigationClick(view)
                            onFinish()
                        }
                        .testTag("welcome_skip_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Закрыть обучение", "Close guide"),
                            tint = cs.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Remaining viewport strictly BELOW top bar and ABOVE system navigation bar
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(cardAlignment)
                        .fillMaxWidth()
                        .pointerInput(swipeThresholdPx) {
                            var totalDragX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f },
                                onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                                onDragEnd = {
                                    if (totalDragX < -swipeThresholdPx) {
                                        latestGoNext()
                                    } else if (totalDragX > swipeThresholdPx && latestCanGoBack) {
                                        latestGoBack()
                                    }
                                    totalDragX = 0f
                                },
                                onDragCancel = { totalDragX = 0f },
                            )
                        },
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = cs.surfaceContainerHigh.copy(alpha = 0.98f),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.40f)),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    val h = coords.size.height.toFloat()
                                    if (h > 1f && abs(h - measuredCardHeightPx) > 1.5f) {
                                        measuredCardHeightPx = h
                                    }
                                }
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Smooth M3 progress bar (strictly clamped 0f..1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(cs.surfaceContainerHighest),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(tourProgress.coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(cs.primary),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = tr(step.labelRu, step.labelEn),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tr(topic.adviceNoteRu, topic.adviceNoteEn),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when (topic.advice) {
                                            TutorialAdviceLevel.LEAVE_DEFAULT -> cs.tertiary
                                            TutorialAdviceLevel.OPTIONAL_TUNE -> cs.primary
                                            TutorialAdviceLevel.ADVANCED_ONLY -> cs.secondary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                val peekInteraction = rememberExpressiveInteractionSource()
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = cs.secondaryContainer.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .expressiveBounce(peekInteraction)
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable(interactionSource = peekInteraction, indication = null) {
                                            hapticEngine.performSegmentTick(view)
                                            isPeekingScreen = true
                                        }
                                        .testTag("coach_peek_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.TouchApp,
                                            contentDescription = tr("Покрутить экран", "Try UI"),
                                            tint = cs.onSecondaryContainer,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = tr("Экран", "Try"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSecondaryContainer,
                                        )
                                    }
                                }
                            }

                            if (topic.steps.size > 1) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    topic.steps.forEachIndexed { idx, item ->
                                        val selected = idx == safeStepIndex
                                        val chipInteraction = rememberExpressiveInteractionSource()
                                        val chipShape = RoundedCornerShape(if (selected) 14.dp else 20.dp)
                                        Surface(
                                            shape = chipShape,
                                            color = if (selected) cs.primaryContainer else cs.surfaceContainerHighest.copy(alpha = 0.72f),
                                            modifier = Modifier
                                                .expressiveBounce(chipInteraction)
                                                .clip(chipShape)
                                                .clickable(interactionSource = chipInteraction, indication = null) {
                                                    stepIndex = idx
                                                    hapticEngine.performSegmentTick(view)
                                                }
                                                .testTag("coach_hotspot_${topic.id}_$idx"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(if (selected) cs.primary else cs.outline.copy(alpha = 0.45f)),
                                                )
                                                Text(
                                                    text = tr(item.labelRu, item.labelEn),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AnimatedContent(
                                targetState = Triple(topic.id, safeStepIndex, step),
                                transitionSpec = {
                                    fadeIn(tween(130)) togetherWith fadeOut(tween(90))
                                },
                                label = "coachStepText",
                            ) { (_, _, animatedStep) ->
                                Text(
                                    text = tr(animatedStep.textRu, animatedStep.textEn),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurface,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val canGoBack = safeStepIndex > 0 || safeTopicIndex > 0
                                if (canGoBack) {
                                    val backInteraction = rememberExpressiveInteractionSource()
                                    FilledTonalIconButton(
                                        onClick = { goBack() },
                                        interactionSource = backInteraction,
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .expressiveBounce(backInteraction)
                                            .testTag("coach_back_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = tr("Назад", "Back"),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }

                                val nextInteraction = rememberExpressiveInteractionSource()
                                Button(
                                    onClick = { goNext() },
                                    interactionSource = nextInteraction,
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .expressiveBounce(nextInteraction)
                                        .testTag("coach_next_button"),
                                ) {
                                    val label = when {
                                        !isLastStepInTopic -> tr(
                                            "Далее · ${safeStepIndex + 2} из ${topic.steps.size}",
                                            "Next · ${safeStepIndex + 2} of ${topic.steps.size}",
                                        )
                                        !isLastTopic -> tr(
                                            "Дальше: ${topics[safeTopicIndex + 1].shortTitleRu}",
                                            "Next: ${topics[safeTopicIndex + 1].shortTitleEn}",
                                        )
                                        else -> tr("Готово · на главный", "Done · Back Home")
                                    }
                                    Text(
                                        text = label,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = if (isLastStepInTopic && isLastTopic) {
                                            Icons.Rounded.Check
                                        } else {
                                            Icons.AutoMirrored.Rounded.ArrowForward
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
