package com.example.core.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalCrossWindowBlurAvailable
import com.example.core.ui.effects.LocalGlassDesign
import com.example.core.ui.effects.applyWindowBackdropBlur
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.effects.rememberIsCrossWindowBlurEnabled
import com.example.core.ui.theme.LocalReducedMotion
import com.example.core.ui.theme.M3ExpressiveSprings
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Reads physical unconsumed system navigation bar & status bar insets directly from the host
 * Activity's decorView AND Compose WindowInsets so bottom sheets ALWAYS stay 100% above
 * 3-button and gesture navigation bars on Android 10-16+.
 */
@Composable
private fun rememberPhysicalSystemInsets(): Pair<Dp, Dp> {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current

    val decorView = remember(context) { context.findActivity()?.window?.decorView }
    val decorInsets = decorView?.let { ViewCompat.getRootWindowInsets(it) }
    val viewInsets = ViewCompat.getRootWindowInsets(view)

    val navMask = WindowInsetsCompat.Type.navigationBars() or
        WindowInsetsCompat.Type.tappableElement() or
        WindowInsetsCompat.Type.systemGestures()
    val topMask = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()

    val navPx = maxOf(
        decorInsets?.getInsetsIgnoringVisibility(navMask)?.bottom ?: 0,
        viewInsets?.getInsetsIgnoringVisibility(navMask)?.bottom ?: 0,
    )
    val statusPx = maxOf(
        decorInsets?.getInsetsIgnoringVisibility(topMask)?.top ?: 0,
        viewInsets?.getInsetsIgnoringVisibility(topMask)?.top ?: 0,
    )

    val composeNavBottom = maxOf(
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
        WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding(),
    )
    val composeTop = maxOf(
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
        WindowInsets.displayCutout.asPaddingValues().calculateTopPadding(),
        WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(),
    )

    val physicalNavDp = with(density) { navPx.toDp() }
    val physicalTopDp = with(density) { statusPx.toDp() }

    return maxOf(physicalNavDp, composeNavBottom) to maxOf(physicalTopDp, composeTop)
}

/**
 * Configures the underlying Dialog [android.view.Window] to span edge-to-edge full screen cleanly
 * without platform dim artifacts so our Compose scrim and physical insets prevent ANY overlap
 * with Android 3-button or gesture navigation bars on API 26-36+.
 */
@Composable
private fun ConfigureEdgeToEdgeDialogWindow(crossWindowBlurEnabled: Boolean) {
    val view = LocalView.current
    val glassConfig = LocalGlassDesign.current
    SideEffect {
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
        dialogWindow.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
        dialogWindow.addFlags(
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dialogWindow.attributes = dialogWindow.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            dialogWindow.isStatusBarContrastEnforced = false
            dialogWindow.isNavigationBarContrastEnforced = false
        }
        dialogWindow.setDimAmount(0f)
        @Suppress("DEPRECATION")
        dialogWindow.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        dialogWindow.navigationBarColor = AndroidColor.TRANSPARENT
        applyWindowBackdropBlur(dialogWindow, glassConfig, crossWindowBlurEnabled)
    }
}

/**
 * Bulletproof bottom-anchored modal sheet dialog that captures the host Activity's unconsumed
 * physical [WindowInsetsCompat] BEFORE opening the Dialog window, guaranteeing that interactive
 * rows, pickers, and footer buttons NEVER sit underneath Android's 3-button or gesture navigation
 * bar on any device or Android 15/16 edge-to-edge configuration.
 *
 * Implements open-ui anchored sheet anatomy:
 * - Soft backdrop scrim fade + spring-settled upward slide (pure fade under [LocalReducedMotion]).
 * - Interactive drag-handle dismiss zone with 1:1 downward tracking, gentle upward rubber-banding,
 *   proportional scrim attenuation, and spring return (strictly isolated from inner list scrolling).
 */
@Composable
fun SafeBottomSheetDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 600.dp,
    maxHeightFraction: Float = 0.86f,
    showDragHandle: Boolean = true,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    containerTestTag: String? = null,
    content: @Composable ColumnScope.(safeBottomPadding: Dp) -> Unit,
) {
    // Capture unconsumed host physical insets BEFORE entering the Dialog window!
    val (hostNavBottom, hostTopInset) = rememberPhysicalSystemInsets()
    val crossWindowBlurEnabled = rememberIsCrossWindowBlurEnabled()
    val reducedMotion = LocalReducedMotion.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        ConfigureEdgeToEdgeDialogWindow(crossWindowBlurEnabled)

        val (dialogNavBottom, dialogTopInset) = rememberPhysicalSystemInsets()
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()

        // Respect physical 3-button (48dp+) and gesture (24-36dp) nav bars with generous visual breathing room
        val effectiveNavBottom = maxOf(hostNavBottom, dialogNavBottom, 28.dp)
        val effectiveTopInset = maxOf(hostTopInset, dialogTopInset, 24.dp)

        val enterSlidePx = with(density) { 36.dp.toPx() }
        val dismissThresholdPx = with(density) { 88.dp.toPx() }
        val sheetOffsetY = remember { Animatable(if (reducedMotion) 0f else enterSlidePx) }
        val enterAlpha = remember { Animatable(0f) }

        LaunchedEffect(reducedMotion) {
            launch {
                enterAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = if (reducedMotion) 90 else 150, easing = FastOutSlowInEasing),
                )
            }
            if (!reducedMotion) {
                launch {
                    sheetOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = M3ExpressiveSprings.sheetSettle(),
                    )
                }
            }
        }

        val dragDismissProgress = (sheetOffsetY.value / (dismissThresholdPx * 2.2f)).coerceIn(0f, 1f)
        val scrimAlpha = (0.50f * enterAlpha.value * (1f - dragDismissProgress * 0.65f)).coerceIn(0f, 0.50f)

        CompositionLocalProvider(LocalCrossWindowBlurAvailable provides crossWindowBlurEnabled) {
            val resolvedSurfaceColor = glassContainerColor(surfaceColor, elevated = true)
            val resolvedBorder = glassBorderStroke()

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .imePadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val isTablet = this.maxWidth >= 600.dp
                val bottomClearance = if (isTablet) 18.dp else effectiveNavBottom + 22.dp
                val availableHeight = (this.maxHeight - effectiveTopInset - bottomClearance - 16.dp)
                    .coerceAtLeast(220.dp)
                val sheetContentMaxHeight = (availableHeight * maxHeightFraction).coerceAtLeast(220.dp)

                val sheetModifier = if (isTablet) {
                    modifier
                        .align(Alignment.Center)
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = effectiveTopInset + 12.dp,
                            bottom = effectiveNavBottom + 16.dp,
                        )
                        .fillMaxWidth()
                        .widthIn(max = maxWidth)
                        .heightIn(max = sheetContentMaxHeight + bottomClearance)
                } else {
                    modifier
                        .align(Alignment.BottomCenter)
                        .padding(top = effectiveTopInset + 16.dp)
                        .fillMaxWidth()
                        .widthIn(max = maxWidth)
                        .heightIn(max = (sheetContentMaxHeight + bottomClearance).coerceAtMost(this.maxHeight - effectiveTopInset - 16.dp))
                }

                Surface(
                    modifier = sheetModifier
                        .graphicsLayer {
                            alpha = enterAlpha.value
                            if (!reducedMotion) {
                                translationY = sheetOffsetY.value
                                if (isTablet) {
                                    val s = 0.96f + 0.04f * enterAlpha.value
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                        }
                        .let { if (containerTestTag != null) it.testTag(containerTestTag) else it }
                        .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.ELEVATED)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    shape = if (isTablet) {
                        RoundedCornerShape(28.dp)
                    } else {
                        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    },
                    color = resolvedSurfaceColor,
                    border = resolvedBorder,
                    tonalElevation = 6.dp,
                    shadowElevation = 16.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (showDragHandle && !isTablet) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .pointerInput(onDismiss, dismissThresholdPx) {
                                        var lastDragDelta = 0f
                                        detectVerticalDragGestures(
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                lastDragDelta = dragAmount
                                                val current = sheetOffsetY.value
                                                val next = if (current + dragAmount < 0f) {
                                                    (current + dragAmount * 0.16f).coerceAtLeast(-22f)
                                                } else {
                                                    current + dragAmount
                                                }
                                                scope.launch { sheetOffsetY.snapTo(next) }
                                            },
                                            onDragEnd = {
                                                if (sheetOffsetY.value >= dismissThresholdPx || lastDragDelta > 28f) {
                                                    onDismiss()
                                                } else {
                                                    scope.launch {
                                                        sheetOffsetY.animateTo(
                                                            targetValue = 0f,
                                                            animationSpec = M3ExpressiveSprings.sheetSettle(),
                                                        )
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                scope.launch {
                                                    sheetOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = M3ExpressiveSprings.sheetSettle(),
                                                    )
                                                }
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(4.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
                                            shape = CircleShape,
                                        ),
                                )
                            }
                        }
                        // Weighted content slot ensures the non-weighted bottom clearance Spacer below
                        // is ALWAYS reserved FIRST so sheet lists/buttons can NEVER touch the system nav bar.
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                        ) {
                            content(effectiveNavBottom)
                        }
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(bottomClearance),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Centered floating modal dialog immune to status-bar and 3-button / gesture navigation-bar overlap,
 * with anchored spring scale-in and reduced-motion fallback.
 */
@Composable
fun SafeCenteredModalDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 600.dp,
    heightFraction: Float? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    containerTestTag: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val (hostNavBottom, hostTopInset) = rememberPhysicalSystemInsets()
    val crossWindowBlurEnabled = rememberIsCrossWindowBlurEnabled()
    val reducedMotion = LocalReducedMotion.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        ConfigureEdgeToEdgeDialogWindow(crossWindowBlurEnabled)

        val (dialogNavBottom, dialogTopInset) = rememberPhysicalSystemInsets()
        val effectiveNavBottom = maxOf(hostNavBottom, dialogNavBottom, 48.dp)
        val effectiveTopInset = maxOf(hostTopInset, dialogTopInset, 20.dp)

        val enterAlpha = remember { Animatable(0f) }
        val enterScale = remember { Animatable(if (reducedMotion) 1f else 0.94f) }
        LaunchedEffect(reducedMotion) {
            launch {
                enterAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = if (reducedMotion) 110 else 190, easing = FastOutSlowInEasing),
                )
            }
            if (!reducedMotion) {
                launch {
                    enterScale.animateTo(
                        targetValue = 1f,
                        animationSpec = M3ExpressiveSprings.sheetSettle(),
                    )
                }
            }
        }

        CompositionLocalProvider(LocalCrossWindowBlurAvailable provides crossWindowBlurEnabled) {
            val resolvedSurfaceColor = glassContainerColor(surfaceColor, elevated = true)
            val resolvedBorder = glassBorderStroke()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f * enterAlpha.value))
                    .imePadding()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = effectiveTopInset + 12.dp,
                        bottom = effectiveNavBottom + 16.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val baseModifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth)
                    .let { m -> if (heightFraction != null) m.fillMaxHeight(heightFraction) else m }
                    .graphicsLayer {
                        alpha = enterAlpha.value
                        if (!reducedMotion) {
                            scaleX = enterScale.value
                            scaleY = enterScale.value
                        }
                    }
                    .let { m -> if (containerTestTag != null) m.testTag(containerTestTag) else m }
                    .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.ELEVATED)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )

                Surface(
                    modifier = baseModifier,
                    shape = RoundedCornerShape(28.dp),
                    color = resolvedSurfaceColor,
                    border = resolvedBorder,
                    tonalElevation = 8.dp,
                    shadowElevation = 16.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        content()
                    }
                }
            }
        }
    }
}

