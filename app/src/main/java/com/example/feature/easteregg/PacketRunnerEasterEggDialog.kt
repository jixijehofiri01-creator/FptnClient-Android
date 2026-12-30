package com.example.feature.easteregg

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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private enum class RunnerPhase {
    INTRO,
    PLAYING,
    PAUSED,
    GAME_OVER,
}

private enum class RunnerItemType {
    DPI_FIREWALL,
    SHIFTING_SCANNER,
    SNI_MASK,
    REALITY_SHIELD,
}

private data class TransitStage(
    val level: Int,
    val titleRu: String,
    val titleEn: String,
    val minScore: Int,
)

private val TRANSIT_STAGES = listOf(
    TransitStage(1, "Домашний шлюз", "Local Gateway", 0),
    TransitStage(2, "Узел провайдера", "ISP Edge", 120),
    TransitStage(3, "Фильтр ТСПУ", "DPI Core", 300),
    TransitStage(4, "Магистральный выход", "Backbone Exit", 560),
)

private fun stageForScore(score: Int): TransitStage =
    TRANSIT_STAGES.lastOrNull { score >= it.minScore } ?: TRANSIT_STAGES.first()

private class RunnerEntity(
    var xNorm: Float,
    var yNorm: Float,
    val type: RunnerItemType,
    var vxNorm: Float = 0f,
    var phase: Float = Random.nextFloat() * 6.28f,
    var nearMissAwarded: Boolean = false,
)

private class RunnerLaser(
    val lane: Int,
    var timerSec: Float, // 0..0.90s telegraph warning, 0.90..1.25s active sweep
) {
    val isFiring: Boolean get() = timerSec >= 0.90f
    val isExpired: Boolean get() = timerSec >= 1.25f
}

private class RunnerParticle(
    var xNorm: Float,
    var yNorm: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val color: Color,
)

/**
 * Material 3 Expressive hidden mini-game: "Прорыв маршрута / Tunnel Transit".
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val isRu = LocalIsRussian.current
    val cs = MaterialTheme.colorScheme

    var phase by remember { mutableStateOf(RunnerPhase.INTRO) }
    var playerXNorm by remember { mutableFloatStateOf(0.5f) }
    var targetXNorm by remember { mutableFloatStateOf(0.5f) }
    var playerTiltDeg by remember { mutableFloatStateOf(0f) }

    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var beatRecordInRun by remember { mutableStateOf(false) }
    var sniCollected by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(1) }
    var overdriveCharge by remember { mutableIntStateOf(0) } // 0..3 -> triggers burst
    var overdriveTimerSec by remember { mutableFloatStateOf(0f) }
    var hasShield by remember { mutableStateOf(false) }
    var activeStage by remember { mutableStateOf(TRANSIT_STAGES.first()) }
    var stageBannerSec by remember { mutableFloatStateOf(0f) }
    var runId by remember { mutableIntStateOf(0) }
    var scrollOffset by remember { mutableFloatStateOf(0f) }
    var flashAlpha by remember { mutableFloatStateOf(0f) }
    var flashIsError by remember { mutableStateOf(false) }
    var frameTick by remember { mutableIntStateOf(0) }

    val entities = remember { mutableStateListOf<RunnerEntity>() }
    val lasers = remember { mutableStateListOf<RunnerLaser>() }
    val particles = remember { mutableStateListOf<RunnerParticle>() }
    val reusableShipPath = remember { Path() }
    val reusableShapePath = remember { Path() }

    val trackBgBrush = remember(cs.surfaceContainerLowest, cs.surfaceContainerLow, cs.surfaceContainer) {
        Brush.verticalGradient(
            colors = listOf(
                cs.surfaceContainerLowest,
                cs.surfaceContainerLow,
                cs.surfaceContainer,
            ),
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && phase == RunnerPhase.PLAYING) {
                phase = RunnerPhase.PAUSED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun spawnBurst(xNorm: Float, yNorm: Float, color: Color, count: Int = 12) {
        if (particles.size > 80) return
        for (i in 0 until count) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val spd = 0.22f + Random.nextFloat() * 0.54f
            particles.add(
                RunnerParticle(
                    xNorm = xNorm,
                    yNorm = yNorm,
                    vx = cos(angle) * spd,
                    vy = sin(angle) * spd,
                    life = 1f,
                    color = color,
                ),
            )
        }
    }

    fun startNewRun() {
        entities.clear()
        lasers.clear()
        particles.clear()
        playerXNorm = 0.5f
        targetXNorm = 0.5f
        playerTiltDeg = 0f
        score = 0
        beatRecordInRun = false
        sniCollected = 0
        combo = 1
        overdriveCharge = 0
        overdriveTimerSec = 0f
        hasShield = false
        activeStage = TRANSIT_STAGES.first()
        stageBannerSec = 1.6f
        flashAlpha = 0f
        flashIsError = false
        phase = RunnerPhase.PLAYING
        runId++
    }

    LaunchedEffect(runId) {
        if (phase == RunnerPhase.INTRO) return@LaunchedEffect
        var lastNanos = 0L
        var spawnAccum = 0f
        var laserAccum = 0f
        var scoreAccum = 0f
        var lastSafeLane = 1
        val playerY = 0.83f

        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNanos = frameNanos

                if (phase == RunnerPhase.PAUSED) return@withFrameNanos
                frameTick++

                // Smoothly decay visual feedback even on game over
                flashAlpha = (flashAlpha - dt * 2.8f).coerceAtLeast(0f)
                if (stageBannerSec > 0f) {
                    stageBannerSec = (stageBannerSec - dt).coerceAtLeast(0f)
                }

                var pIdx = particles.lastIndex
                while (pIdx >= 0) {
                    val p = particles[pIdx]
                    p.xNorm += p.vx * dt
                    p.yNorm += p.vy * dt
                    p.life -= dt * 2.1f
                    if (p.life <= 0f) particles.removeAt(pIdx)
                    pIdx--
                }

                if (phase != RunnerPhase.PLAYING) return@withFrameNanos

                // Direct responsive analog steering with smooth banking tilt
                val deltaX = targetXNorm - playerXNorm
                val stepX = deltaX * (dt * 24f).coerceAtMost(1f)
                playerXNorm = (playerXNorm + stepX).coerceIn(0.09f, 0.91f)
                val desiredTilt = (deltaX * 150f).coerceIn(-22f, 22f)
                playerTiltDeg += (desiredTilt - playerTiltDeg) * (dt * 14f).coerceAtMost(1f)

                val isOverdrive = overdriveTimerSec > 0f
                if (isOverdrive) {
                    overdriveTimerSec = (overdriveTimerSec - dt).coerceAtLeast(0f)
                }

                val nextStage = stageForScore(score)
                if (nextStage.level != activeStage.level) {
                    activeStage = nextStage
                    stageBannerSec = 2.0f
                    hapticEngine.performConfirm(view)
                }

                val baseSpeed = (0.68f + score * 0.0017f).coerceAtMost(1.85f)
                val speed = if (isOverdrive) baseSpeed * 1.32f else baseSpeed
                scrollOffset = (scrollOffset + speed * dt * 2.6f) % 1f

                // Passive distance score
                scoreAccum += dt * (8f + speed * 5.2f)
                if (scoreAccum >= 1f) {
                    val add = scoreAccum.toInt()
                    score += add
                    scoreAccum -= add
                    if (score > localBest) {
                        localBest = score
                        beatRecordInRun = true
                    }
                }

                // Spawn readable, fair waves
                spawnAccum += dt * speed
                val spawnPeriod = (0.52f - score * 0.00048f).coerceAtLeast(0.23f)
                if (spawnAccum >= spawnPeriod) {
                    spawnAccum = 0f
                    val roll = Random.nextFloat()
                    when {
                        roll < 0.64f -> {
                            val shift = Random.nextInt(-1, 2)
                            val safeLane = (lastSafeLane + shift).coerceIn(0, 3)
                            lastSafeLane = safeLane

                            val useThreeWall = activeStage.level >= 3 && Random.nextFloat() < (0.24f + activeStage.level * 0.09f)
                            val useTwoWall = score >= 35 && Random.nextFloat() < 0.62f

                            if (useThreeWall) {
                                for (lane in 0..3) {
                                    if (lane != safeLane) {
                                        entities.add(
                                            RunnerEntity(
                                                xNorm = (lane + 0.5f) / 4f,
                                                yNorm = -0.06f,
                                                type = RunnerItemType.DPI_FIREWALL,
                                            ),
                                        )
                                    }
                                }
                                if (Random.nextFloat() < 0.42f) {
                                    entities.add(
                                        RunnerEntity(
                                            xNorm = (safeLane + 0.5f) / 4f,
                                            yNorm = -0.06f,
                                            type = RunnerItemType.SNI_MASK,
                                        ),
                                    )
                                }
                            } else {
                                val blocked = (0..3).filter { it != safeLane }.shuffled()
                                val count = if (useTwoWall) 2 else 1
                                for (i in 0 until count) {
                                    entities.add(
                                        RunnerEntity(
                                            xNorm = (blocked[i] + 0.5f) / 4f,
                                            yNorm = -0.06f,
                                            type = RunnerItemType.DPI_FIREWALL,
                                        ),
                                    )
                                }
                            }
                        }
                        roll < 0.80f && score >= 55 -> {
                            val startLane = Random.nextInt(4)
                            val dir = if (startLane <= 1) 1f else -1f
                            val vx = dir * (0.24f + activeStage.level * 0.065f)
                            entities.add(
                                RunnerEntity(
                                    xNorm = (startLane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = RunnerItemType.SHIFTING_SCANNER,
                                    vxNorm = vx,
                                ),
                            )
                        }
                        roll < 0.94f -> {
                            val lane = Random.nextInt(4)
                            entities.add(
                                RunnerEntity(
                                    xNorm = (lane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = RunnerItemType.SNI_MASK,
                                ),
                            )
                        }
                        else -> {
                            val lane = Random.nextInt(4)
                            val type = if (!hasShield) RunnerItemType.REALITY_SHIELD else RunnerItemType.SNI_MASK
                            entities.add(
                                RunnerEntity(
                                    xNorm = (lane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = type,
                                ),
                            )
                        }
                    }
                }

                // Telegraphed DPI sweep beams from stage 2+
                if (activeStage.level >= 2) {
                    laserAccum += dt
                    val interval = (5.6f - activeStage.level * 0.85f).coerceAtLeast(2.5f)
                    if (laserAccum >= interval && lasers.size < 2) {
                        laserAccum = 0f
                        val playerLane = (playerXNorm * 4f).toInt().coerceIn(0, 3)
                        val beamLane = if (Random.nextFloat() < 0.55f) playerLane else Random.nextInt(4)
                        if (lasers.none { it.lane == beamLane }) {
                            lasers.add(RunnerLaser(lane = beamLane, timerSec = 0f))
                        }
                    }
                }

                // Update beams
                var lIdx = lasers.lastIndex
                while (lIdx >= 0) {
                    val laser = lasers[lIdx]
                    laser.timerSec += dt
                    if (laser.isFiring) {
                        val beamX = (laser.lane + 0.5f) / 4f
                        if (abs(beamX - playerXNorm) < 0.105f) {
                            when {
                                isOverdrive -> {
                                    score += 15
                                    if (score > localBest) {
                                        localBest = score
                                        beatRecordInRun = true
                                    }
                                    hapticEngine.performSegmentTick(view)
                                    spawnBurst(playerXNorm, playerY, cs.tertiary, count = 12)
                                    lasers.removeAt(lIdx)
                                    lIdx--
                                    continue
                                }
                                hasShield -> {
                                    hasShield = false
                                    combo = 1
                                    flashIsError = false
                                    flashAlpha = 0.36f
                                    hapticEngine.onPingSonarPulse()
                                    spawnBurst(playerXNorm, playerY, cs.secondary, count = 16)
                                    lasers.removeAt(lIdx)
                                    lIdx--
                                    continue
                                }
                                else -> {
                                    phase = RunnerPhase.GAME_OVER
                                    flashIsError = true
                                    flashAlpha = 0.65f
                                    hapticEngine.onConnectionError(view)
                                    spawnBurst(playerXNorm, playerY, cs.error, count = 24)
                                    onRecordBestScore(max(score, localBest))
                                    break
                                }
                            }
                        }
                    }
                    if (laser.isExpired) lasers.removeAt(lIdx)
                    lIdx--
                }

                if (phase != RunnerPhase.PLAYING) return@withFrameNanos

                // Advance entities & evaluate collisions
                var idx = entities.lastIndex
                while (idx >= 0) {
                    val e = entities[idx]
                    e.phase += dt * 3.8f
                    e.yNorm += speed * dt * if (e.type == RunnerItemType.SHIFTING_SCANNER) 0.90f else 1f
                    if (e.vxNorm != 0f) {
                        e.xNorm += e.vxNorm * dt
                        if (e.xNorm < 0.12f) {
                            e.xNorm = 0.12f
                            e.vxNorm = abs(e.vxNorm)
                        } else if (e.xNorm > 0.88f) {
                            e.xNorm = 0.88f
                            e.vxNorm = -abs(e.vxNorm)
                        }
                    }

                    val dx = abs(e.xNorm - playerXNorm)
                    val dy = abs(e.yNorm - playerY)
                    val hitX = dx < 0.110f
                    val hitY = dy < 0.050f

                    if (hitX && hitY) {
                        when (e.type) {
                            RunnerItemType.SNI_MASK -> {
                                sniCollected++
                                score += 12 * combo
                                combo = (combo + 1).coerceAtMost(5)
                                if (score > localBest) {
                                    localBest = score
                                    beatRecordInRun = true
                                }
                                if (overdriveTimerSec <= 0f) {
                                    overdriveCharge++
                                    if (overdriveCharge >= 3) {
                                        overdriveCharge = 0
                                        overdriveTimerSec = 3.0f
                                        flashIsError = false
                                        flashAlpha = 0.34f
                                        hapticEngine.performConfirm(view)
                                        spawnBurst(playerXNorm, playerY, cs.tertiary, count = 18)
                                    } else {
                                        hapticEngine.performSuccess(view)
                                        spawnBurst(e.xNorm, e.yNorm, cs.tertiary, count = 10)
                                    }
                                } else {
                                    hapticEngine.performSuccess(view)
                                    spawnBurst(e.xNorm, e.yNorm, cs.tertiary, count = 10)
                                }
                                entities.removeAt(idx)
                            }
                            RunnerItemType.REALITY_SHIELD -> {
                                hasShield = true
                                score += 15
                                if (score > localBest) {
                                    localBest = score
                                    beatRecordInRun = true
                                }
                                hapticEngine.performConfirm(view)
                                spawnBurst(e.xNorm, e.yNorm, cs.secondary, count = 12)
                                entities.removeAt(idx)
                            }
                            RunnerItemType.DPI_FIREWALL,
                            RunnerItemType.SHIFTING_SCANNER,
                            -> {
                                when {
                                    isOverdrive -> {
                                        score += 20
                                        if (score > localBest) {
                                            localBest = score
                                            beatRecordInRun = true
                                        }
                                        hapticEngine.performSegmentTick(view)
                                        spawnBurst(e.xNorm, e.yNorm, cs.tertiary, count = 14)
                                        entities.removeAt(idx)
                                    }
                                    hasShield -> {
                                        hasShield = false
                                        combo = 1
                                        flashIsError = false
                                        flashAlpha = 0.36f
                                        hapticEngine.onPingSonarPulse()
                                        spawnBurst(e.xNorm, e.yNorm, cs.secondary, count = 18)
                                        entities.removeAt(idx)
                                    }
                                    else -> {
                                        phase = RunnerPhase.GAME_OVER
                                        flashIsError = true
                                        flashAlpha = 0.65f
                                        hapticEngine.onConnectionError(view)
                                        spawnBurst(playerXNorm, playerY, cs.error, count = 24)
                                        onRecordBestScore(max(score, localBest))
                                        entities.removeAt(idx)
                                    }
                                }
                            }
                        }
                    } else {
                        val isHostile = e.type == RunnerItemType.DPI_FIREWALL || e.type == RunnerItemType.SHIFTING_SCANNER
                        if (isHostile && !e.nearMissAwarded && e.yNorm > playerY + 0.055f && dx in 0.110f..0.24f) {
                            e.nearMissAwarded = true
                            score += 5
                            if (score > localBest) {
                                localBest = score
                                beatRecordInRun = true
                            }
                            hapticEngine.performSegmentTick(view)
                            spawnBurst(playerXNorm, playerY - 0.03f, cs.primary, count = 5)
                        }
                        if (e.yNorm > 1.12f) {
                            if (e.type == RunnerItemType.SNI_MASK) combo = 1
                            entities.removeAt(idx)
                        }
                    }
                    idx--
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            onRecordBestScore(max(score, localBest))
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            color = cs.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 1. Clean Material 3 Top Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = tr("Прорыв маршрута", "Tunnel Transit"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = when (activeStage.level) {
                                        4 -> cs.errorContainer
                                        3 -> cs.tertiaryContainer
                                        2 -> cs.secondaryContainer
                                        else -> cs.primaryContainer
                                    },
                                ) {
                                    Text(
                                        text = if (isRu) activeStage.titleRu else activeStage.titleEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (activeStage.level) {
                                            4 -> cs.onErrorContainer
                                            3 -> cs.onTertiaryContainer
                                            2 -> cs.onSecondaryContainer
                                            else -> cs.onPrimaryContainer
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                text = if (overdriveTimerSec > 0f) {
                                    tr("SNI-рывок активен · пробивайте заслоны", "SNI burst active · break through barriers")
                                } else {
                                    tr("Пакет FPTN · серия x$combo", "FPTN packet · x$combo combo")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (overdriveTimerSec > 0f) cs.tertiary else cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (phase == RunnerPhase.PLAYING || phase == RunnerPhase.PAUSED) {
                                FilledTonalIconButton(
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        phase = if (phase == RunnerPhase.PLAYING) RunnerPhase.PAUSED else RunnerPhase.PLAYING
                                    },
                                    modifier = Modifier.testTag("easter_egg_pause_button"),
                                ) {
                                    Icon(
                                        imageVector = if (phase == RunnerPhase.PLAYING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = tr("Пауза", "Pause"),
                                    )
                                }
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    onRecordBestScore(max(score, localBest))
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("easter_egg_close_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = tr("Закрыть игру", "Close game"),
                                )
                            }
                        }
                    }

                    // 2. Expressive Material 3 Telemetry Strip (Score, Best, Overdrive Charge, Shield)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RunnerMetricChip(
                            label = tr("Дистанция", "Score"),
                            value = "$score",
                            accent = cs.primary,
                            modifier = Modifier.weight(1f),
                        )
                        RunnerMetricChip(
                            label = tr("Рекорд", "Best"),
                            value = "$localBest",
                            accent = cs.tertiary,
                            leadingIcon = Icons.Rounded.EmojiEvents,
                            modifier = Modifier.weight(1f),
                        )
                        // 3-step SNI Overdrive gauge
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (overdriveTimerSec > 0f) cs.tertiaryContainer else cs.surfaceContainerHigh,
                            border = BorderStroke(
                                1.dp,
                                if (overdriveTimerSec > 0f) cs.tertiary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.35f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = tr("Заряд рывка", "Burst charge"),
                                    tint = if (overdriveTimerSec > 0f) cs.onTertiaryContainer else cs.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                                for (step in 1..3) {
                                    val filled = overdriveTimerSec > 0f || overdriveCharge >= step
                                    Box(
                                        modifier = Modifier
                                            .size(width = 7.dp, height = 14.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (filled) cs.tertiary else cs.outlineVariant.copy(alpha = 0.45f),
                                            ),
                                    )
                                }
                            }
                        }
                        if (hasShield) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cs.secondaryContainer,
                                border = BorderStroke(1.dp, cs.secondary.copy(alpha = 0.5f)),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = tr("Щит активен", "Shield active"),
                                        tint = cs.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 3. Playfield Surface with 1:1 Direct Touch & Drag Steering
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = cs.surfaceContainerLowest,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(trackBgBrush)
                                .pointerInput(phase) {
                                    if (phase == RunnerPhase.PLAYING) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val widthPx = size.width.coerceAtLeast(1).toFloat()
                                            targetXNorm = (down.position.x / widthPx).coerceIn(0.09f, 0.91f)
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull() ?: break
                                                if (!change.pressed) break
                                                change.consume()
                                                targetXNorm = (change.position.x / widthPx).coerceIn(0.09f, 0.91f)
                                            }
                                        }
                                    }
                                }
                                .testTag("easter_egg_canvas"),
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                @Suppress("UNUSED_VARIABLE")
                                val tick = frameTick
                                val laneW = size.width / 4f

                                // Subtle Material 3 tonal lane guides
                                val guideColor = cs.outlineVariant.copy(alpha = 0.28f)
                                for (i in 1..3) {
                                    drawLine(
                                        color = guideColor,
                                        start = Offset(laneW * i, 0f),
                                        end = Offset(laneW * i, size.height),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                }
                                val rowSpacing = size.height / 7f
                                val rowColor = cs.outlineVariant.copy(alpha = 0.14f)
                                for (r in 0..7) {
                                    val y = ((r * rowSpacing) + scrollOffset * rowSpacing) % size.height
                                    drawLine(
                                        color = rowColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                }

                                // Telegraphed / active DPI sweep beams
                                lasers.forEach { laser ->
                                    val lx = laser.lane * laneW
                                    if (!laser.isFiring) {
                                        val pulse = 0.08f + 0.10f * abs(sin(laser.timerSec * 16f))
                                        drawRoundRect(
                                            color = cs.error.copy(alpha = pulse),
                                            topLeft = Offset(lx + 6.dp.toPx(), 6.dp.toPx()),
                                            size = Size(laneW - 12.dp.toPx(), size.height - 12.dp.toPx()),
                                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                        )
                                        drawLine(
                                            color = cs.error.copy(alpha = 0.55f),
                                            start = Offset(lx + laneW * 0.5f, 0f),
                                            end = Offset(lx + laneW * 0.5f, size.height),
                                            strokeWidth = 2.dp.toPx(),
                                        )
                                    } else {
                                        drawRect(
                                            color = cs.error.copy(alpha = 0.40f),
                                            topLeft = Offset(lx + 4.dp.toPx(), 0f),
                                            size = Size(laneW - 8.dp.toPx(), size.height),
                                        )
                                        drawRect(
                                            color = cs.error.copy(alpha = 0.88f),
                                            topLeft = Offset(lx + laneW * 0.36f, 0f),
                                            size = Size(laneW * 0.28f, size.height),
                                        )
                                    }
                                }

                                // Entities rendered with authentic Material 3 Expressive geometric shapes
                                entities.forEach { e ->
                                    val ex = e.xNorm * size.width
                                    val ey = e.yNorm * size.height
                                    when (e.type) {
                                        RunnerItemType.DPI_FIREWALL -> {
                                            val bw = laneW * 0.78f
                                            val bh = 26.dp.toPx()
                                            val corner = CornerRadius(bh * 0.5f, bh * 0.5f)
                                            drawRoundRect(
                                                color = cs.errorContainer,
                                                topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                                size = Size(bw, bh),
                                                cornerRadius = corner,
                                            )
                                            drawRoundRect(
                                                color = cs.error,
                                                topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                                size = Size(bw, bh),
                                                cornerRadius = corner,
                                                style = Stroke(width = 2.dp.toPx()),
                                            )
                                            drawLine(
                                                color = cs.onErrorContainer.copy(alpha = 0.7f),
                                                start = Offset(ex - bw * 0.26f, ey),
                                                end = Offset(ex + bw * 0.26f, ey),
                                                strokeWidth = 2.5.dp.toPx(),
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                        RunnerItemType.SHIFTING_SCANNER -> {
                                            val r = 16.dp.toPx()
                                            reusableShapePath.reset()
                                            reusableShapePath.moveTo(ex, ey - r)
                                            reusableShapePath.lineTo(ex + r * 1.25f, ey)
                                            reusableShapePath.lineTo(ex, ey + r)
                                            reusableShapePath.lineTo(ex - r * 1.25f, ey)
                                            reusableShapePath.close()
                                            drawPath(path = reusableShapePath, color = cs.error.copy(alpha = 0.85f))
                                            drawPath(
                                                path = reusableShapePath,
                                                color = cs.onError.copy(alpha = 0.75f),
                                                style = Stroke(width = 1.6.dp.toPx()),
                                            )
                                            drawCircle(
                                                color = cs.onError,
                                                radius = 3.5.dp.toPx(),
                                                center = Offset(ex, ey),
                                            )
                                        }
                                        RunnerItemType.SNI_MASK -> {
                                            // Material 3 Expressive 8-petal scalloped starburst
                                            val r = 14.dp.toPx()
                                            buildScallopPathInto(reusableShapePath, ex, ey, r, petals = 8, wave = 0.16f, rotRad = e.phase)
                                            drawPath(path = reusableShapePath, color = cs.tertiaryContainer)
                                            drawPath(
                                                path = reusableShapePath,
                                                color = cs.tertiary,
                                                style = Stroke(width = 2.dp.toPx()),
                                            )
                                            drawCircle(
                                                color = cs.tertiary,
                                                radius = r * 0.34f,
                                                center = Offset(ex, ey),
                                            )
                                        }
                                        RunnerItemType.REALITY_SHIELD -> {
                                            // Material 3 Expressive 4-leaf clover shield pickup
                                            val r = 15.dp.toPx()
                                            buildScallopPathInto(reusableShapePath, ex, ey, r, petals = 4, wave = 0.14f, rotRad = -e.phase * 0.6f)
                                            drawPath(path = reusableShapePath, color = cs.secondaryContainer)
                                            drawPath(
                                                path = reusableShapePath,
                                                color = cs.secondary,
                                                style = Stroke(width = 2.dp.toPx()),
                                            )
                                            drawCircle(
                                                color = cs.secondary,
                                                radius = r * 0.36f,
                                                center = Offset(ex, ey),
                                            )
                                        }
                                    }
                                }

                                // Player: Material 3 Expressive Encrypted Packet Craft with velocity banking
                                val px = playerXNorm * size.width
                                val py = 0.83f * size.height
                                val shipR = 18.dp.toPx()
                                val isOverdrive = overdriveTimerSec > 0f
                                val shipFill = if (isOverdrive) cs.tertiary else cs.primary
                                val shipContainer = if (isOverdrive) cs.tertiaryContainer else cs.primaryContainer

                                // Soft tonal packet trail
                                drawOval(
                                    color = shipFill.copy(alpha = if (isOverdrive) 0.35f else 0.22f),
                                    topLeft = Offset(px - shipR * 0.5f, py + shipR * 0.55f),
                                    size = Size(shipR, shipR * (if (isOverdrive) 2.6f else 1.7f)),
                                )

                                if (hasShield || isOverdrive) {
                                    val auraColor = if (isOverdrive) cs.tertiary else cs.secondary
                                    drawCircle(
                                        color = auraColor.copy(alpha = 0.16f),
                                        radius = shipR * 1.75f,
                                        center = Offset(px, py),
                                    )
                                    drawCircle(
                                        color = auraColor,
                                        radius = shipR * 1.75f,
                                        center = Offset(px, py),
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }

                                rotate(degrees = playerTiltDeg, pivot = Offset(px, py)) {
                                    reusableShipPath.reset()
                                    reusableShipPath.moveTo(px, py - shipR * 1.25f)
                                    reusableShipPath.lineTo(px + shipR * 0.92f, py + shipR * 0.82f)
                                    reusableShipPath.lineTo(px, py + shipR * 0.42f)
                                    reusableShipPath.lineTo(px - shipR * 0.92f, py + shipR * 0.82f)
                                    reusableShipPath.close()

                                    drawPath(path = reusableShipPath, color = shipFill)
                                    drawPath(
                                        path = reusableShipPath,
                                        color = shipContainer,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                    drawCircle(
                                        color = if (isOverdrive) cs.onTertiary else cs.onPrimary,
                                        radius = shipR * 0.24f,
                                        center = Offset(px, py - shipR * 0.15f),
                                    )
                                }

                                // Particles
                                particles.forEach { p ->
                                    drawCircle(
                                        color = p.color.copy(alpha = p.life.coerceIn(0f, 1f)),
                                        radius = (4.2f * p.life).dp.toPx(),
                                        center = Offset(p.xNorm * size.width, p.yNorm * size.height),
                                    )
                                }

                                // Impact / burst screen pulse
                                if (flashAlpha > 0.01f) {
                                    drawRect(
                                        color = (if (flashIsError) cs.error else cs.tertiary)
                                            .copy(alpha = flashAlpha * 0.28f),
                                    )
                                }
                            }

                            // Stage milestone pill while playing
                            if (phase == RunnerPhase.PLAYING && stageBannerSec > 0f) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.surfaceContainerHigh.copy(alpha = 0.94f),
                                    border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Route,
                                            contentDescription = null,
                                            tint = cs.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = tr(
                                                "Этап ${activeStage.level}: ${activeStage.titleRu}",
                                                "Stage ${activeStage.level}: ${activeStage.titleEn}",
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                        )
                                    }
                                }
                            }

                            // Intro Lore & Mission Briefing Overlay
                            if (phase == RunnerPhase.INTRO) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(cs.scrim.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(28.dp),
                                        color = cs.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                        shadowElevation = 8.dp,
                                        modifier = Modifier
                                            .fillMaxWidth(0.88f)
                                            .testTag("easter_egg_intro_card"),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(22.dp),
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
                                                        imageVector = Icons.Rounded.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = cs.onPrimaryContainer,
                                                        modifier = Modifier.size(28.dp),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = tr("Прорыв маршрута", "Tunnel Transit"),
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.onSurface,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = tr(
                                                    "Проведите зашифрованный пакет FPTN от устройства до внешнего узла сквозь фильтры ТСПУ. Ведите пальцем по экрану: собирайте 3 SNI-маски для защитного рывка и щиты от перехвата.",
                                                    "Guide an encrypted FPTN packet from your device to the exit node past DPI filters. Slide your finger smoothly to steer, collect 3 SNI masks for a protective burst, and grab shields.",
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = cs.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                LegendPill(
                                                    dotColor = cs.error,
                                                    label = tr("ТСПУ / Сканер", "DPI / Scan"),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                LegendPill(
                                                    dotColor = cs.tertiary,
                                                    label = tr("SNI-маска ×3", "SNI ×3 Burst"),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                LegendPill(
                                                    dotColor = cs.secondary,
                                                    label = tr("Щит", "Shield"),
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    hapticEngine.performConfirm(view)
                                                    startNewRun()
                                                },
                                                shape = RoundedCornerShape(999.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 50.dp)
                                                    .testTag("easter_egg_start_button"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = tr("Начать маршрут", "Start Run"),
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Pause Overlay
                            if (phase == RunnerPhase.PAUSED) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(cs.scrim.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(26.dp),
                                        color = cs.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth(0.80f),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Text(
                                                text = tr("Маршрут на паузе", "Run Paused"),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.onSurface,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        hapticEngine.performNavigationClick(view)
                                                        startNewRun()
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp),
                                                ) {
                                                    Text(tr("Заново", "Restart"))
                                                }
                                                Button(
                                                    onClick = {
                                                        hapticEngine.performConfirm(view)
                                                        phase = RunnerPhase.PLAYING
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp),
                                                ) {
                                                    Text(tr("Продолжить", "Resume"))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Game Over Debrief Overlay
                            if (phase == RunnerPhase.GAME_OVER) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(cs.scrim.copy(alpha = 0.48f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(28.dp),
                                        color = cs.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                        shadowElevation = 8.dp,
                                        modifier = Modifier
                                            .fillMaxWidth(0.86f)
                                            .testTag("easter_egg_game_over_card"),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            if (beatRecordInRun && score > 0) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = cs.tertiaryContainer,
                                                ) {
                                                    Text(
                                                        text = tr("Новый рекорд маршрута!", "New Route Record!"),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = cs.onTertiaryContainer,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = tr("Пакет перехвачен ТСПУ", "Packet Intercepted by DPI"),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.onSurface,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = tr(
                                                    "Этап: ${activeStage.titleRu} · Собрано SNI-масок: $sniCollected",
                                                    "Stage: ${activeStage.titleEn} · SNI masks: $sniCollected",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = tr(
                                                    "Счёт: $score  •  Рекорд: $localBest",
                                                    "Score: $score  •  Best: $localBest",
                                                ),
                                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                                fontWeight = FontWeight.Bold,
                                                color = cs.primary,
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        hapticEngine.performNavigationClick(view)
                                                        onRecordBestScore(max(score, localBest))
                                                        onDismiss()
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp),
                                                ) {
                                                    Text(tr("Выйти", "Exit"))
                                                }
                                                Button(
                                                    onClick = {
                                                        hapticEngine.performConfirm(view)
                                                        startNewRun()
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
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
                            }
                        }
                    }

                    // 4. Concise Control Hint
                    Text(
                        text = tr(
                            "Плавное управление: ведите пальцем влево/вправо по полю",
                            "Smooth control: slide or tap anywhere across the track",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun RunnerMetricChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LegendPill(
    dotColor: Color,
    label: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHighest.copy(alpha = 0.72f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun buildScallopPathInto(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
    petals: Int,
    wave: Float,
    rotRad: Float,
) {
    path.reset()
    val baseR = radius * (1f - wave)
    val amp = radius * wave
    val steps = petals * 8
    for (i in 0..steps) {
        val theta = (2.0 * PI * i / steps).toFloat()
        val r = baseR + amp * cos(petals * theta)
        val a = theta + rotRad
        val x = cx + r * cos(a)
        val y = cy + r * sin(a)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}
