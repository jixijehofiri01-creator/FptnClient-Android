package com.example.feature.easteregg

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Material 3 hidden mini-game: "Маршрут 443" / "Route 443".
 * Unlocked by tapping the app version row 7 times in Settings.
 */
@Composable
fun PacketRunnerEasterEggDialog(
    bestScore: Int,
    hapticEngine: HapticEngine,
    onRecordBestScore: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val isRu = LocalIsRussian.current

    val engine = remember { PacketEscapeEngine(initialBest = bestScore) }
    LaunchedEffect(bestScore) {
        engine.syncBestScore(bestScore)
    }

    val reusablePacketPath = remember { Path() }
    val reusableDiamondPath = remember { Path() }

    fun handleGameEvent(event: GameEvent) {
        when (event) {
            GameEvent.LANE_TICK -> hapticEngine.performSegmentTick(view)
            GameEvent.SNI_COLLECTED -> hapticEngine.performSuccess(view)
            GameEvent.SHIELD_COLLECTED -> hapticEngine.performConfirm(view)
            GameEvent.SHIELD_BROKEN -> hapticEngine.onPingSonarPulse()
            GameEvent.CLOAK_ACTIVATED -> hapticEngine.performConfirm(view)
            GameEvent.CLOAK_BYPASS -> hapticEngine.performSegmentTick(view)
            GameEvent.NEAR_MISS -> hapticEngine.performSegmentTick(view)
            GameEvent.STAGE_UP -> hapticEngine.performConfirm(view)
            GameEvent.INTERCEPTED -> hapticEngine.onConnectionError(view)
        }
    }

    LaunchedEffect(engine) {
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = (frameNanos - lastNanos) / 1_000_000_000f
                lastNanos = frameNanos
                engine.step(
                    dtRaw = dt,
                    onEvent = ::handleGameEvent,
                    onNewBest = onRecordBestScore,
                )
            }
        }
    }

    val phase = engine.phase.value
    val stage = engine.stage.value
    val score = engine.score.intValue
    val best = engine.bestScore.intValue
    val combo = engine.combo.intValue
    val cloakCharge = engine.cloakCharge.intValue
    val cloakActive = engine.isCloakActive
    val cloakReady = engine.isCloakReady
    val hasShield = engine.hasShield.value

    val cloakPillScale by animateFloatAsState(
        targetValue = if (cloakReady) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "cloak_pill_scale",
    )

    Dialog(
        onDismissRequest = {
            onRecordBestScore(max(score, best))
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = cs.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top M3 expressive bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = tr("Маршрут 443", "Route 443"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            Surface(
                                shape = CircleShape,
                                color = when (stage) {
                                    RouteStage.FPTN_NODE -> cs.primaryContainer
                                    RouteStage.DEEP_INSPECTION -> cs.errorContainer
                                    RouteStage.TSPU_FILTER -> cs.tertiaryContainer
                                    RouteStage.GATEWAY -> cs.secondaryContainer
                                },
                            ) {
                                Text(
                                    text = stage.code,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (stage) {
                                        RouteStage.FPTN_NODE -> cs.onPrimaryContainer
                                        RouteStage.DEEP_INSPECTION -> cs.onErrorContainer
                                        RouteStage.TSPU_FILTER -> cs.onTertiaryContainer
                                        RouteStage.GATEWAY -> cs.onSecondaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Text(
                            text = if (isRu) {
                                "${stage.titleRu} · x$combo"
                            } else {
                                "${stage.titleEn} · x$combo"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (phase == GamePhase.RUNNING || phase == GamePhase.PAUSED) {
                            FilledTonalIconButton(
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    engine.togglePause()
                                },
                                modifier = Modifier.testTag("easter_egg_pause_button"),
                            ) {
                                Icon(
                                    imageVector = if (phase == GamePhase.PAUSED) {
                                        Icons.Rounded.PlayArrow
                                    } else {
                                        Icons.Rounded.Pause
                                    },
                                    contentDescription = tr("Пауза", "Pause"),
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                onRecordBestScore(max(score, best))
                                onDismiss()
                            },
                            modifier = Modifier.testTag("easter_egg_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr("Закрыть игру", "Close game"),
                                tint = cs.onSurface,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // M3 tonal telemetry strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricPill(
                        label = tr("Пакеты", "Score"),
                        value = "$score",
                        accent = cs.primary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricPill(
                        label = tr("Рекорд", "Best"),
                        value = "$best",
                        accent = cs.tertiary,
                        icon = Icons.Rounded.EmojiEvents,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasShield) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.tertiaryContainer,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = tr("Щит Reality активен", "Reality shield active"),
                                    tint = cs.onTertiaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Playfield surface card
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = cs.surfaceContainerLowest,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(engine) {
                                // Unified zero-latency pointer handler: reacts on finger DOWN and
                                // tracks continuous thumb sliding + upward flick for SNI Cloak.
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (engine.phase.value != GamePhase.RUNNING) return@awaitEachGesture
                                    val widthPx = size.width.coerceAtLeast(1).toFloat()
                                    val startY = down.position.y
                                    var flickTriggered = false

                                    if (engine.steerToNormalizedX(down.position.x / widthPx)) {
                                        hapticEngine.performSegmentTick(view)
                                    }

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        if (!change.pressed) break
                                        if (engine.phase.value != GamePhase.RUNNING) break

                                        change.consume()
                                        if (engine.steerToNormalizedX(change.position.x / widthPx)) {
                                            hapticEngine.performSegmentTick(view)
                                        }
                                        if (!flickTriggered && (startY - change.position.y) > 72.dp.toPx()) {
                                            flickTriggered = true
                                            engine.activateSniCloak(::handleGameEvent)
                                        }
                                    }
                                }
                            }
                            .testTag("easter_egg_canvas"),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            @Suppress("UNUSED_VARIABLE")
                            val tick = engine.frameTick.intValue

                            val laneCount = PacketEscapeEngine.LANE_COUNT
                            val laneW = size.width / laneCount
                            val activeLane = engine.activeLane

                            // Soft vertical tonal surface gradient
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        cs.surfaceContainerLow,
                                        cs.surfaceContainerLowest,
                                        cs.surfaceContainerLow,
                                    ),
                                ),
                            )

                            // Active lane highlight glides smoothly behind the packet
                            drawRect(
                                color = (if (cloakActive) cs.tertiaryContainer else cs.primaryContainer)
                                    .copy(alpha = 0.24f),
                                topLeft = Offset(activeLane * laneW, 0f),
                                size = Size(laneW, size.height),
                            )

                            // Clean M3 lane dividers
                            for (i in 1 until laneCount) {
                                drawLine(
                                    color = cs.outlineVariant.copy(alpha = 0.45f),
                                    start = Offset(laneW * i, 0f),
                                    end = Offset(laneW * i, size.height),
                                    strokeWidth = 1.dp.toPx(),
                                )
                            }

                            // Subtle scrolling traffic ticks along lanes
                            val rowSpacing = size.height / 7f
                            val dashLen = 18.dp.toPx()
                            for (lane in 0 until laneCount) {
                                val cx = (lane + 0.5f) * laneW
                                for (r in 0..7) {
                                    val y = ((r * rowSpacing) + engine.scrollOffset.floatValue * rowSpacing) % size.height
                                    drawLine(
                                        color = cs.primary.copy(alpha = 0.11f),
                                        start = Offset(cx, y - dashLen * 0.5f),
                                        end = Offset(cx, y + dashLen * 0.5f),
                                        strokeWidth = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }

                            // Inspection beams
                            engine.beams.forEach { beam ->
                                val lx = beam.lane * laneW
                                val pad = 6.dp.toPx()
                                if (!beam.isFiring) {
                                    val pulse = 0.10f + 0.12f * abs(sin(beam.timerSec * 14f))
                                    drawRoundRect(
                                        color = cs.error.copy(alpha = pulse),
                                        topLeft = Offset(lx + pad, 6.dp.toPx()),
                                        size = Size(laneW - pad * 2f, size.height - 12.dp.toPx()),
                                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    )
                                    // Top charge bar shows exact firing countdown
                                    drawRoundRect(
                                        color = cs.error.copy(alpha = 0.78f),
                                        topLeft = Offset(lx + pad, 6.dp.toPx()),
                                        size = Size(
                                            (laneW - pad * 2f) * beam.telegraphProgress,
                                            5.dp.toPx(),
                                        ),
                                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                    )
                                } else {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                cs.error.copy(alpha = 0.75f),
                                                cs.onError.copy(alpha = 0.85f),
                                                cs.error.copy(alpha = 0.75f),
                                                Color.Transparent,
                                            ),
                                            startX = lx,
                                            endX = lx + laneW,
                                        ),
                                        topLeft = Offset(lx, 0f),
                                        size = Size(laneW, size.height),
                                    )
                                }
                            }

                            // Entities styled as crisp M3 tonal components
                            engine.entities.forEach { e ->
                                val ex = e.xNorm * size.width
                                val ey = e.yNorm * size.height
                                when (e.kind) {
                                    EntityKind.DPI_GATE -> {
                                        val bw = laneW * 0.78f
                                        val bh = 30.dp.toPx()
                                        val r = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                                        drawRoundRect(
                                            color = cs.errorContainer,
                                            topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                            size = Size(bw, bh),
                                            cornerRadius = r,
                                        )
                                        drawRoundRect(
                                            color = cs.error,
                                            topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                            size = Size(bw, bh),
                                            cornerRadius = r,
                                            style = Stroke(width = 2.dp.toPx()),
                                        )
                                        // Inner filter bar accent
                                        drawLine(
                                            color = cs.onErrorContainer.copy(alpha = 0.75f),
                                            start = Offset(ex - bw * 0.24f, ey),
                                            end = Offset(ex + bw * 0.24f, ey),
                                            strokeWidth = 3.dp.toPx(),
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                    EntityKind.RST_SCANNER -> {
                                        val bw = laneW * 0.68f
                                        val bh = 24.dp.toPx()
                                        val r = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                                        drawRoundRect(
                                            color = cs.error,
                                            topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                            size = Size(bw, bh),
                                            cornerRadius = r,
                                        )
                                        drawCircle(
                                            color = cs.onError,
                                            radius = 4.5.dp.toPx(),
                                            center = Offset(ex, ey),
                                        )
                                    }
                                    EntityKind.SNI_KEY -> {
                                        val r = 13.dp.toPx()
                                        drawCircle(
                                            color = cs.secondaryContainer.copy(alpha = 0.55f),
                                            radius = r * 1.45f,
                                            center = Offset(ex, ey),
                                        )
                                        reusableDiamondPath.reset()
                                        reusableDiamondPath.moveTo(ex, ey - r)
                                        reusableDiamondPath.lineTo(ex + r, ey)
                                        reusableDiamondPath.lineTo(ex, ey + r)
                                        reusableDiamondPath.lineTo(ex - r, ey)
                                        reusableDiamondPath.close()
                                        drawPath(path = reusableDiamondPath, color = cs.secondary)
                                        drawCircle(
                                            color = cs.onSecondary,
                                            radius = 3.5.dp.toPx(),
                                            center = Offset(ex, ey),
                                        )
                                    }
                                    EntityKind.REALITY_SHIELD -> {
                                        val r = 14.dp.toPx()
                                        drawCircle(
                                            color = cs.tertiaryContainer,
                                            radius = r * 1.25f,
                                            center = Offset(ex, ey),
                                        )
                                        drawCircle(
                                            color = cs.tertiary,
                                            radius = r * 1.25f,
                                            center = Offset(ex, ey),
                                            style = Stroke(width = 2.5.dp.toPx()),
                                        )
                                        drawCircle(
                                            color = cs.tertiary,
                                            radius = r * 0.42f,
                                            center = Offset(ex, ey),
                                        )
                                    }
                                }
                            }

                            // Player: Encrypted TLS Packet Vessel
                            val px = engine.playerXNorm.floatValue * size.width
                            val py = PacketEscapeEngine.PLAYER_Y * size.height
                            val shipR = 18.dp.toPx()
                            val isBlinking = engine.invulnerableSec.floatValue > 0f &&
                                ((engine.invulnerableSec.floatValue * 18f).toInt() % 2 == 0)

                            if (!isBlinking) {
                                // Subtle slipstream trail
                                drawOval(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            (if (cloakActive) cs.tertiary else cs.primary).copy(alpha = 0.40f),
                                            Color.Transparent,
                                        ),
                                        startY = py + shipR * 0.4f,
                                        endY = py + shipR * 2.2f,
                                    ),
                                    topLeft = Offset(px - shipR * 0.42f, py + shipR * 0.4f),
                                    size = Size(shipR * 0.84f, shipR * 1.8f),
                                )

                                // Active SNI Cloak ring
                                if (cloakActive) {
                                    val progress = (engine.cloakRemainingSec.floatValue / PacketEscapeEngine.CLOAK_DURATION_SEC)
                                        .coerceIn(0f, 1f)
                                    drawCircle(
                                        color = cs.primaryContainer.copy(alpha = 0.45f),
                                        radius = shipR * 1.95f,
                                        center = Offset(px, py),
                                    )
                                    drawArc(
                                        color = cs.primary,
                                        startAngle = -90f,
                                        sweepAngle = 360f * progress,
                                        useCenter = false,
                                        topLeft = Offset(px - shipR * 1.95f, py - shipR * 1.95f),
                                        size = Size(shipR * 3.9f, shipR * 3.9f),
                                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                                    )
                                }

                                // Reality Shield ring
                                if (hasShield) {
                                    drawCircle(
                                        color = cs.tertiaryContainer.copy(alpha = 0.36f),
                                        radius = shipR * 1.65f,
                                        center = Offset(px, py),
                                    )
                                    drawCircle(
                                        color = cs.tertiary,
                                        radius = shipR * 1.65f,
                                        center = Offset(px, py),
                                        style = Stroke(width = 2.2.dp.toPx()),
                                    )
                                }

                                rotate(degrees = engine.playerTiltDeg.floatValue, pivot = Offset(px, py)) {
                                    reusablePacketPath.reset()
                                    reusablePacketPath.moveTo(px, py - shipR * 1.2f)
                                    reusablePacketPath.lineTo(px + shipR * 0.96f, py + shipR * 0.82f)
                                    reusablePacketPath.lineTo(px, py + shipR * 0.44f)
                                    reusablePacketPath.lineTo(px - shipR * 0.96f, py + shipR * 0.82f)
                                    reusablePacketPath.close()

                                    drawPath(
                                        path = reusablePacketPath,
                                        color = if (cloakActive) cs.tertiary else cs.primary,
                                    )
                                    drawPath(
                                        path = reusablePacketPath,
                                        color = if (cloakActive) cs.onTertiary else cs.onPrimary,
                                        style = Stroke(width = 1.6.dp.toPx()),
                                    )
                                    // Core payload dot
                                    drawCircle(
                                        color = if (cloakActive) cs.onTertiary else cs.onPrimary,
                                        radius = 3.5.dp.toPx(),
                                        center = Offset(px, py - shipR * 0.1f),
                                    )
                                }
                            }

                            // Burst particles in M3 palette tones
                            engine.particles.forEach { p ->
                                val toneColor = when (p.tone) {
                                    ParticleTone.PRIMARY -> cs.primary
                                    ParticleTone.SECONDARY -> cs.secondary
                                    ParticleTone.TERTIARY -> cs.tertiary
                                    ParticleTone.ERROR -> cs.error
                                }
                                drawCircle(
                                    color = toneColor.copy(alpha = p.life.coerceIn(0f, 1f)),
                                    radius = (4.dp.toPx()) * p.life,
                                    center = Offset(p.xNorm * size.width, p.yNorm * size.height),
                                )
                            }

                            // Subtle impact / cloak tint
                            val flash = engine.impactFlash.floatValue
                            if (flash > 0.01f) {
                                val flashColor = when (engine.impactTone.value) {
                                    ParticleTone.ERROR -> cs.error
                                    ParticleTone.TERTIARY -> cs.tertiary
                                    else -> cs.primary
                                }
                                drawRect(color = flashColor.copy(alpha = flash * 0.30f))
                            }
                        }

                        // Briefing overlay
                        androidx.compose.animation.AnimatedVisibility(
                            visible = phase == GamePhase.BRIEFING,
                            enter = fadeIn() + scaleIn(initialScale = 0.94f),
                            exit = fadeOut() + scaleOut(targetScale = 0.96f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            BriefingCard(
                                bestScore = best,
                                onStart = {
                                    hapticEngine.performConfirm(view)
                                    engine.startNewRun()
                                },
                            )
                        }

                        // Pause overlay
                        androidx.compose.animation.AnimatedVisibility(
                            visible = phase == GamePhase.PAUSED,
                            enter = fadeIn() + scaleIn(initialScale = 0.95f),
                            exit = fadeOut() + scaleOut(targetScale = 0.96f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            PauseCard(
                                onResume = {
                                    hapticEngine.performConfirm(view)
                                    engine.togglePause()
                                },
                                onRestart = {
                                    hapticEngine.performConfirm(view)
                                    engine.startNewRun()
                                },
                            )
                        }

                        // Interception (Game Over) overlay
                        androidx.compose.animation.AnimatedVisibility(
                            visible = phase == GamePhase.INTERCEPTED,
                            enter = fadeIn() + scaleIn(initialScale = 0.93f),
                            exit = fadeOut() + scaleOut(targetScale = 0.96f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            InterceptionCard(
                                cause = engine.interceptionCause.value,
                                stage = stage,
                                score = score,
                                best = best,
                                isNewRecord = engine.isNewRecord.value,
                                packetsBypassed = engine.packetsBypassed.intValue,
                                onRetry = {
                                    hapticEngine.performConfirm(view)
                                    engine.startNewRun()
                                },
                                onExit = {
                                    hapticEngine.performNavigationClick(view)
                                    onRecordBestScore(max(score, best))
                                    onDismiss()
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Bottom interactive M3 SNI Cloak action bar
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = when {
                        cloakActive -> cs.tertiaryContainer
                        cloakReady -> cs.primaryContainer
                        else -> cs.surfaceContainerHigh
                    },
                    onClick = {
                        if (cloakReady) {
                            engine.activateSniCloak(::handleGameEvent)
                        }
                    },
                    enabled = cloakReady,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .scale(cloakPillScale)
                        .testTag("easter_egg_sni_cloak_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (cloakActive) Icons.Rounded.AutoAwesome else Icons.Rounded.VpnKey,
                            contentDescription = null,
                            tint = when {
                                cloakActive -> cs.onTertiaryContainer
                                cloakReady -> cs.onPrimaryContainer
                                else -> cs.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = when {
                                    cloakActive -> tr(
                                        "Подмена SNI активна — проходите сквозь блоки",
                                        "SNI Cloak active — phase through filters",
                                    )
                                    cloakReady -> tr(
                                        "Нажмите или смахните вверх: Подмена SNI",
                                        "Tap or flick up: Activate SNI Cloak",
                                    )
                                    else -> tr(
                                        "Заряд подмены SNI ($cloakCharge/${PacketEscapeEngine.CLOAK_REQUIRED_KEYS}) · ведите пальцем по полю",
                                        "SNI Cloak charge ($cloakCharge/${PacketEscapeEngine.CLOAK_REQUIRED_KEYS}) · drag to steer",
                                    )
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (cloakReady || cloakActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = when {
                                    cloakActive -> cs.onTertiaryContainer
                                    cloakReady -> cs.onPrimaryContainer
                                    else -> cs.onSurface
                                },
                            )
                            val progress = when {
                                cloakActive -> (engine.cloakRemainingSec.floatValue / PacketEscapeEngine.CLOAK_DURATION_SEC)
                                    .coerceIn(0f, 1f)
                                else -> (cloakCharge.toFloat() / PacketEscapeEngine.CLOAK_REQUIRED_KEYS)
                                    .coerceIn(0f, 1f)
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = if (cloakActive) cs.tertiary else cs.primary,
                                trackColor = cs.surfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerHigh,
        modifier = modifier.height(48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}

@Composable
private fun BriefingCard(
    bestScore: Int,
    onStart: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier
            .padding(20.dp)
            .fillMaxWidth()
            .widthIn(max = 380.dp)
            .testTag("easter_egg_briefing_card"),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = cs.primaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Route,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                text = tr("Маршрут 443", "Route 443"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
            )
            Text(
                text = tr(
                    "Проведите зашифрованный пакет от шлюза провайдера к узлу FPTN сквозь фильтры ТСПУ. Ведите пальцем по полосам и собирайте ключи SNI.",
                    "Guide your encrypted packet from the ISP gateway to the FPTN node past DPI filters. Slide across lanes and collect SNI keys.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LegendChip(
                    icon = Icons.Rounded.Block,
                    label = tr("ТСПУ", "DPI"),
                    container = cs.errorContainer,
                    content = cs.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                LegendChip(
                    icon = Icons.Rounded.Key,
                    label = tr("SNI x3", "SNI x3"),
                    container = cs.secondaryContainer,
                    content = cs.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                LegendChip(
                    icon = Icons.Rounded.Shield,
                    label = tr("Щит", "Shield"),
                    container = cs.tertiaryContainer,
                    content = cs.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            if (bestScore > 0) {
                Text(
                    text = tr("Личный рекорд: $bestScore", "Personal best: $bestScore"),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = cs.primary,
                )
            }
            Button(
                onClick = onStart,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("easter_egg_start_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Запустить пакет", "Launch packet"))
            }
        }
    }
}

@Composable
private fun LegendChip(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}

@Composable
private fun PauseCard(
    onResume: () -> Unit,
    onRestart: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier
            .padding(24.dp)
            .fillMaxWidth()
            .widthIn(max = 340.dp),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr("Соединение на паузе", "Route paused"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface,
            )
            Button(
                onClick = onResume,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(tr("Продолжить", "Resume"))
            }
            FilledTonalButton(
                onClick = onRestart,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(tr("Начать заново", "Restart"))
            }
        }
    }
}

@Composable
private fun InterceptionCard(
    cause: InterceptionCause,
    stage: RouteStage,
    score: Int,
    best: Int,
    isNewRecord: Boolean,
    packetsBypassed: Int,
    onRetry: () -> Unit,
    onExit: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isRu = LocalIsRussian.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        tonalElevation = 6.dp,
        modifier = Modifier
            .padding(20.dp)
            .fillMaxWidth()
            .widthIn(max = 380.dp)
            .testTag("easter_egg_game_over_card"),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isNewRecord) {
                Surface(
                    shape = CircleShape,
                    color = cs.tertiaryContainer,
                ) {
                    Text(
                        text = tr("Новый рекорд", "New personal best"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = if (isRu) cause.titleRu else cause.titleEn,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = cs.onSurface,
            )
            Text(
                text = if (isRu) {
                    "${cause.detailRu} · ${stage.titleRu}"
                } else {
                    "${cause.detailEn} · ${stage.titleEn}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip(
                    label = tr("Счёт", "Score"),
                    value = "$score",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = tr("Рекорд", "Best"),
                    value = "$best",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = tr("Фильтры", "Bypassed"),
                    value = "$packetsBypassed",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onExit,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(tr("Выйти", "Exit"))
                }
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("easter_egg_retry_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Ещё раз", "Retry"))
                }
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold,
                color = cs.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}
