package com.example.feature.easteregg

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private enum class RunnerItemType {
    DPI_FIREWALL,
    SHIFTING_SCANNER,
    SNI_ORB,
    REALITY_SHIELD,
}

private class RunnerEntity(
    var xNorm: Float,
    var yNorm: Float,
    val type: RunnerItemType,
    var vxNorm: Float = 0f,
    var nearMissAwarded: Boolean = false,
)

private class RunnerLaser(
    val lane: Int,
    var timerSec: Float, // 0..0.85s telegraph warning, 0.85..1.22s lethal beam
) {
    val isFiring: Boolean get() = timerSec >= 0.85f
    val isExpired: Boolean get() = timerSec >= 1.22f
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
 * High-speed hidden Easter Egg mini-game: "FPTN Packet Runner - Обход ТСПУ".
 * Unlocked by tapping the FPTN version row 7 times in Settings.
 * Features escalating threat levels, 3-lane DPI barrages, sliding scanners, telegraphed laser beams,
 * SNI combo multipliers, and near-miss dodge bonuses.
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

    var playerXNorm by remember { mutableFloatStateOf((1 + 0.5f) / 4f) }
    var targetLane by remember { mutableIntStateOf(1) }
    var score by remember { mutableIntStateOf(0) }
    var localBest by remember(bestScore) { mutableIntStateOf(bestScore) }
    var combo by remember { mutableIntStateOf(1) }
    var threatLevel by remember { mutableIntStateOf(1) }
    var hasShield by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }
    var runId by remember { mutableIntStateOf(0) }
    var scrollOffset by remember { mutableFloatStateOf(0f) }
    var flashAlpha by remember { mutableFloatStateOf(0f) }
    var frameTick by remember { mutableIntStateOf(0) }

    val entities = remember { mutableStateListOf<RunnerEntity>() }
    val lasers = remember { mutableStateListOf<RunnerLaser>() }
    val particles = remember { mutableStateListOf<RunnerParticle>() }
    val reusableShipPath = remember { Path() }

    fun spawnBurst(xNorm: Float, yNorm: Float, color: Color, count: Int = 14) {
        for (i in 0 until count) {
            val angle = Random.nextFloat() * 6.2831f
            val spd = 0.28f + Random.nextFloat() * 0.62f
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

    fun restartGame() {
        entities.clear()
        lasers.clear()
        particles.clear()
        targetLane = 1
        playerXNorm = (1 + 0.5f) / 4f
        score = 0
        combo = 1
        threatLevel = 1
        hasShield = false
        isGameOver = false
        flashAlpha = 0f
        runId++
    }

    LaunchedEffect(runId) {
        var lastNanos = 0L
        var spawnAccum = 0f
        var laserAccum = 0f
        var scoreAccum = 0f
        var lastSafeLane = 1
        val playerY = 0.84f

        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNanos = frameNanos
                frameTick++

                // Always decay particles & flash smoothly
                flashAlpha = (flashAlpha - dt * 3.0f).coerceAtLeast(0f)
                var pIdx = particles.lastIndex
                while (pIdx >= 0) {
                    val p = particles[pIdx]
                    p.xNorm += p.vx * dt
                    p.yNorm += p.vy * dt
                    p.life -= dt * 2.2f
                    if (p.life <= 0f) particles.removeAt(pIdx)
                    pIdx--
                }

                if (isGameOver) return@withFrameNanos

                // Snappy horizontal steering toward target lane
                val desiredX = (targetLane + 0.5f) / 4f
                playerXNorm += (desiredX - playerXNorm) * (dt * 20f).coerceAtMost(1f)

                // Escalating difficulty tiers & speed curve
                val nextLevel = when {
                    score >= 520 -> 4
                    score >= 280 -> 3
                    score >= 110 -> 2
                    else -> 1
                }
                if (nextLevel != threatLevel) {
                    threatLevel = nextLevel
                    hapticEngine.performConfirm(view)
                }

                val speed = (0.76f + score * 0.0021f).coerceAtMost(2.05f)
                scrollOffset = (scrollOffset + speed * dt * 2.8f) % 1f

                // Passive distance score
                scoreAccum += dt * (9f + speed * 5.5f)
                if (scoreAccum >= 1f) {
                    val add = scoreAccum.toInt()
                    score += add
                    scoreAccum -= add
                    if (score > localBest) localBest = score
                }

                // Spawn challenging, fair obstacle waves
                spawnAccum += dt * speed
                val spawnPeriod = (0.47f - score * 0.00055f).coerceAtLeast(0.20f)
                if (spawnAccum >= spawnPeriod) {
                    spawnAccum = 0f
                    val roll = Random.nextFloat()
                    when {
                        // Escalating DPI wall waves (2-lane and 3-lane tight-gap barrages)
                        roll < 0.68f -> {
                            val shift = Random.nextInt(-1, 2)
                            val safeLane = (lastSafeLane + shift).coerceIn(0, 3)
                            lastSafeLane = safeLane

                            val useThreeWallBarrage = (threatLevel >= 2 && Random.nextFloat() < (0.28f + threatLevel * 0.11f))
                            val useTwoWallBarrage = (score >= 30 && Random.nextFloat() < 0.65f)

                            if (useThreeWallBarrage) {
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
                                // Occasionally place a tempting SNI orb right inside the narrow gap
                                if (Random.nextFloat() < 0.35f) {
                                    entities.add(
                                        RunnerEntity(
                                            xNorm = (safeLane + 0.5f) / 4f,
                                            yNorm = -0.06f,
                                            type = RunnerItemType.SNI_ORB,
                                        ),
                                    )
                                }
                            } else {
                                val blockedCandidates = (0..3).filter { it != safeLane }.shuffled()
                                val wallCount = if (useTwoWallBarrage) 2 else 1
                                for (i in 0 until wallCount) {
                                    val lane = blockedCandidates[i]
                                    entities.add(
                                        RunnerEntity(
                                            xNorm = (lane + 0.5f) / 4f,
                                            yNorm = -0.06f,
                                            type = RunnerItemType.DPI_FIREWALL,
                                        ),
                                    )
                                }
                            }
                        }
                        // Shifting purple DPI scanner that sweeps horizontally while descending
                        roll < 0.84f && score >= 45 -> {
                            val startLane = Random.nextInt(4)
                            val dir = if (startLane <= 1) 1f else -1f
                            val vx = dir * (0.28f + threatLevel * 0.08f)
                            entities.add(
                                RunnerEntity(
                                    xNorm = (startLane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = RunnerItemType.SHIFTING_SCANNER,
                                    vxNorm = vx,
                                ),
                            )
                        }
                        // Golden SNI Orb (builds combo multiplier)
                        roll < 0.95f -> {
                            val orbLane = Random.nextInt(4)
                            entities.add(
                                RunnerEntity(
                                    xNorm = (orbLane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = RunnerItemType.SNI_ORB,
                                ),
                            )
                        }
                        // Rare Reality Shield
                        else -> {
                            val lane = Random.nextInt(4)
                            val itemType = if (!hasShield) RunnerItemType.REALITY_SHIELD else RunnerItemType.SNI_ORB
                            entities.add(
                                RunnerEntity(
                                    xNorm = (lane + 0.5f) / 4f,
                                    yNorm = -0.06f,
                                    type = itemType,
                                ),
                            )
                        }
                    }
                }

                // Telegraphed red DPI Laser Sweep from Threat Level 2+
                if (threatLevel >= 2) {
                    laserAccum += dt
                    val laserInterval = (5.4f - threatLevel * 0.85f).coerceAtLeast(2.3f)
                    if (laserAccum >= laserInterval && lasers.size < 2) {
                        laserAccum = 0f
                        // Target player's current lane 60% of the time to force movement!
                        val beamLane = if (Random.nextFloat() < 0.60f) targetLane else Random.nextInt(4)
                        if (lasers.none { it.lane == beamLane }) {
                            lasers.add(RunnerLaser(lane = beamLane, timerSec = 0f))
                        }
                    }
                }

                // Update active lasers & check lethal beam collision
                var lIdx = lasers.lastIndex
                while (lIdx >= 0) {
                    val laser = lasers[lIdx]
                    laser.timerSec += dt
                    if (laser.isFiring) {
                        val beamX = (laser.lane + 0.5f) / 4f
                        if (abs(beamX - playerXNorm) < 0.11f) {
                            if (hasShield) {
                                hasShield = false
                                combo = 1
                                flashAlpha = 0.40f
                                hapticEngine.onPingSonarPulse()
                                spawnBurst(playerXNorm, playerY, Color(0xFF26C6DA), count = 20)
                                lasers.removeAt(lIdx)
                                lIdx--
                                continue
                            } else {
                                isGameOver = true
                                flashAlpha = 0.72f
                                hapticEngine.onConnectionError(view)
                                spawnBurst(playerXNorm, playerY, Color(0xFFFF1744), count = 28)
                                onRecordBestScore(max(score, localBest))
                                break
                            }
                        }
                    }
                    if (laser.isExpired) {
                        lasers.removeAt(lIdx)
                    }
                    lIdx--
                }

                if (isGameOver) return@withFrameNanos

                // Advance entities, bounce shifting scanners off walls, check collisions & near-misses
                var idx = entities.lastIndex
                while (idx >= 0) {
                    val e = entities[idx]
                    e.yNorm += speed * dt * if (e.type == RunnerItemType.SHIFTING_SCANNER) 0.92f else 1f
                    if (e.vxNorm != 0f) {
                        e.xNorm += e.vxNorm * dt
                        if (e.xNorm < 0.125f) {
                            e.xNorm = 0.125f
                            e.vxNorm = abs(e.vxNorm)
                        } else if (e.xNorm > 0.875f) {
                            e.xNorm = 0.875f
                            e.vxNorm = -abs(e.vxNorm)
                        }
                    }

                    val dx = abs(e.xNorm - playerXNorm)
                    val dy = abs(e.yNorm - playerY)
                    val hitX = dx < 0.120f
                    val hitY = dy < 0.052f

                    if (hitX && hitY) {
                        when (e.type) {
                            RunnerItemType.SNI_ORB -> {
                                val bonus = 12 * combo
                                score += bonus
                                combo = (combo + 1).coerceAtMost(5)
                                if (score > localBest) localBest = score
                                hapticEngine.performSuccess(view)
                                spawnBurst(e.xNorm, e.yNorm, Color(0xFFFFCA28))
                                entities.removeAt(idx)
                            }
                            RunnerItemType.REALITY_SHIELD -> {
                                hasShield = true
                                score += 15
                                if (score > localBest) localBest = score
                                hapticEngine.performConfirm(view)
                                spawnBurst(e.xNorm, e.yNorm, Color(0xFF26C6DA))
                                entities.removeAt(idx)
                            }
                            RunnerItemType.DPI_FIREWALL,
                            RunnerItemType.SHIFTING_SCANNER,
                            -> {
                                if (hasShield) {
                                    hasShield = false
                                    combo = 1
                                    flashAlpha = 0.38f
                                    hapticEngine.onPingSonarPulse()
                                    spawnBurst(e.xNorm, e.yNorm, Color(0xFF26C6DA), count = 22)
                                    entities.removeAt(idx)
                                } else {
                                    isGameOver = true
                                    flashAlpha = 0.72f
                                    hapticEngine.onConnectionError(view)
                                    spawnBurst(playerXNorm, playerY, Color(0xFFFF5252), count = 28)
                                    onRecordBestScore(max(score, localBest))
                                    entities.removeAt(idx)
                                }
                            }
                        }
                    } else {
                        // Reward tight near-miss dodge past hostile DPI blocks
                        val isHostile = e.type == RunnerItemType.DPI_FIREWALL || e.type == RunnerItemType.SHIFTING_SCANNER
                        if (isHostile && !e.nearMissAwarded && e.yNorm > playerY + 0.055f && dx in 0.120f..0.28f) {
                            e.nearMissAwarded = true
                            score += 5
                            if (score > localBest) localBest = score
                            hapticEngine.performSegmentTick(view)
                            spawnBurst(playerXNorm, playerY - 0.03f, Color(0xFF80D8FF), count = 5)
                        }
                        if (e.yNorm > 1.12f) {
                            if (e.type == RunnerItemType.SNI_ORB) {
                                combo = 1
                            }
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060912))
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                // Top HUD bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "FPTN Packet Runner",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = when (threatLevel) {
                                    4 -> Color(0xFF5D1322)
                                    3 -> Color(0xFF4A1942)
                                    2 -> Color(0xFF3E2A0D)
                                    else -> Color(0xFF152544)
                                },
                            ) {
                                Text(
                                    text = if (threatLevel >= 4) "MAX DPI" else "LVL $threatLevel",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = when (threatLevel) {
                                        4 -> Color(0xFFFF6E7F)
                                        3 -> Color(0xFFEA80FC)
                                        2 -> Color(0xFFFFCA28)
                                        else -> Color(0xFF64B5F6)
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = tr("Обходи ТСПУ, сканеры и лазеры • x$combo комбо", "Dodge DPI, scanners & lasers • x$combo combo"),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9FB4D6),
                        )
                    }
                    IconButton(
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
                            tint = Color.White,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Score, Combo & Record strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF11192D),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("Счёт", "Score"),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF9FB4D6),
                            )
                            Text(
                                text = "$score",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF64B5F6),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF11192D),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = Color(0xFFFFCA28),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tr("Рекорд", "Best"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF9FB4D6),
                                )
                            }
                            Text(
                                text = "$localBest",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFCA28),
                            )
                        }
                    }
                    if (hasShield) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0E3A4A),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = tr("Щит активен", "Shield active"),
                                    tint = Color(0xFF26C6DA),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // High-refresh Playfield Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF0A1020), Color(0xFF0D1730), Color(0xFF070C18)),
                            ),
                        )
                        .pointerInput(isGameOver) {
                            if (!isGameOver) {
                                detectTapGestures { offset ->
                                    val lane = ((offset.x / size.width.coerceAtLeast(1)) * 4f)
                                        .toInt()
                                        .coerceIn(0, 3)
                                    if (lane != targetLane) {
                                        targetLane = lane
                                        hapticEngine.performSegmentTick(view)
                                    }
                                }
                            }
                        }
                        .pointerInput(isGameOver) {
                            if (!isGameOver) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val lane = ((change.position.x / size.width.coerceAtLeast(1)) * 4f)
                                        .toInt()
                                        .coerceIn(0, 3)
                                    if (lane != targetLane) {
                                        targetLane = lane
                                        hapticEngine.performSegmentTick(view)
                                    }
                                }
                            }
                        }
                        .testTag("easter_egg_canvas"),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Reference frameTick strictly inside draw scope so only Canvas redraws at 60/120fps
                        @Suppress("UNUSED_VARIABLE")
                        val tick = frameTick
                        val laneW = size.width / 4f

                        // Vertical neon lane dividers & scrolling grid
                        for (i in 1..3) {
                            drawLine(
                                color = Color(0xFF1F3257),
                                start = Offset(laneW * i, 0f),
                                end = Offset(laneW * i, size.height),
                                strokeWidth = 1.5.dp.toPx(),
                            )
                        }
                        val rowSpacing = size.height / 7f
                        for (r in 0..7) {
                            val y = ((r * rowSpacing) + scrollOffset * rowSpacing) % size.height
                            drawLine(
                                color = Color(0xFF1A2A4A).copy(alpha = 0.55f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }

                        // Draw telegraphed / firing DPI laser beams
                        lasers.forEach { laser ->
                            val lx = laser.lane * laneW
                            if (!laser.isFiring) {
                                val pulse = (0.14f + 0.16f * abs(sin(laser.timerSec * 18f)))
                                drawRect(
                                    color = Color(0xFFFF1744).copy(alpha = pulse),
                                    topLeft = Offset(lx + 4.dp.toPx(), 0f),
                                    size = Size(laneW - 8.dp.toPx(), size.height),
                                )
                                drawLine(
                                    color = Color(0xFFFF8A80).copy(alpha = 0.7f),
                                    start = Offset(lx + laneW * 0.5f, 0f),
                                    end = Offset(lx + laneW * 0.5f, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                )
                            } else {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color(0xFFFF1744).copy(alpha = 0.85f),
                                            Color.White.copy(alpha = 0.92f),
                                            Color(0xFFFF1744).copy(alpha = 0.85f),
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

                        // Draw entities (DPI Walls, Shifting Scanners, SNI Orbs, Reality Shields)
                        entities.forEach { e ->
                            val ex = e.xNorm * size.width
                            val ey = e.yNorm * size.height
                            when (e.type) {
                                RunnerItemType.DPI_FIREWALL -> {
                                    val bw = laneW * 0.76f
                                    val bh = 28.dp.toPx()
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color(0xFFC62828), Color(0xFFFF5252), Color(0xFFC62828)),
                                            startX = ex - bw / 2f,
                                            endX = ex + bw / 2f,
                                        ),
                                        topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                        size = Size(bw, bh),
                                        cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
                                    )
                                    drawRoundRect(
                                        color = Color(0xFFFFCDD2).copy(alpha = 0.65f),
                                        topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                        size = Size(bw, bh),
                                        cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()),
                                        style = Stroke(width = 1.2.dp.toPx()),
                                    )
                                }
                                RunnerItemType.SHIFTING_SCANNER -> {
                                    val bw = laneW * 0.68f
                                    val bh = 24.dp.toPx()
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(Color(0xFF8E24AA), Color(0xFFE040FB), Color(0xFF8E24AA)),
                                            startX = ex - bw / 2f,
                                            endX = ex + bw / 2f,
                                        ),
                                        topLeft = Offset(ex - bw / 2f, ey - bh / 2f),
                                        size = Size(bw, bh),
                                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                                    )
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.85f),
                                        radius = 4.dp.toPx(),
                                        center = Offset(ex, ey),
                                    )
                                }
                                RunnerItemType.SNI_ORB -> {
                                    val r = 13.dp.toPx()
                                    drawCircle(
                                        color = Color(0xFFFFCA28).copy(alpha = 0.28f),
                                        radius = r * 1.65f,
                                        center = Offset(ex, ey),
                                    )
                                    drawCircle(
                                        color = Color(0xFFFFD54F),
                                        radius = r,
                                        center = Offset(ex, ey),
                                    )
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.82f),
                                        radius = r * 0.42f,
                                        center = Offset(ex - r * 0.2f, ey - r * 0.2f),
                                    )
                                }
                                RunnerItemType.REALITY_SHIELD -> {
                                    val r = 15.dp.toPx()
                                    drawCircle(
                                        color = Color(0xFF26C6DA).copy(alpha = 0.24f),
                                        radius = r * 1.7f,
                                        center = Offset(ex, ey),
                                    )
                                    drawCircle(
                                        color = Color(0xFF26C6DA),
                                        radius = r,
                                        center = Offset(ex, ey),
                                        style = Stroke(width = 3.dp.toPx()),
                                    )
                                    drawCircle(
                                        color = Color(0xFF80DEEA),
                                        radius = r * 0.45f,
                                        center = Offset(ex, ey),
                                    )
                                }
                            }
                        }

                        // Draw Player: glowing encrypted FPTN packet ship
                        val px = playerXNorm * size.width
                        val py = 0.84f * size.height
                        val shipR = 17.dp.toPx()

                        drawOval(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color(0xFF42A5F5).copy(alpha = 0.65f), Color.Transparent),
                                startY = py + shipR * 0.5f,
                                endY = py + shipR * 2.5f,
                            ),
                            topLeft = Offset(px - shipR * 0.45f, py + shipR * 0.5f),
                            size = Size(shipR * 0.9f, shipR * 2.0f),
                        )

                        if (hasShield) {
                            drawCircle(
                                color = Color(0xFF26C6DA).copy(alpha = 0.22f),
                                radius = shipR * 1.75f,
                                center = Offset(px, py),
                            )
                            drawCircle(
                                color = Color(0xFF26C6DA),
                                radius = shipR * 1.75f,
                                center = Offset(px, py),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }

                        reusableShipPath.reset()
                        reusableShipPath.moveTo(px, py - shipR * 1.25f)
                        reusableShipPath.lineTo(px + shipR * 0.95f, py + shipR * 0.85f)
                        reusableShipPath.lineTo(px, py + shipR * 0.42f)
                        reusableShipPath.lineTo(px - shipR * 0.95f, py + shipR * 0.85f)
                        reusableShipPath.close()

                        drawPath(
                            path = reusableShipPath,
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFF80D8FF), Color(0xFF2979FF)),
                                start = Offset(px, py - shipR),
                                end = Offset(px, py + shipR),
                            ),
                        )
                        drawPath(
                            path = reusableShipPath,
                            color = Color.White.copy(alpha = 0.85f),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )

                        // Burst particles
                        particles.forEach { p ->
                            drawCircle(
                                color = p.color.copy(alpha = p.life.coerceIn(0f, 1f)),
                                radius = (4.5f * p.life).dp.toPx(),
                                center = Offset(p.xNorm * size.width, p.yNorm * size.height),
                            )
                        }

                        // Impact / shield flash overlay
                        if (flashAlpha > 0.01f) {
                            drawRect(
                                color = (if (isGameOver) Color(0xFFFF5252) else Color(0xFF26C6DA))
                                    .copy(alpha = flashAlpha * 0.45f),
                            )
                        }
                    }

                    // Game Over overlay card
                    if (isGameOver) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xAA060912)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .testTag("easter_egg_game_over_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = tr("Пакет перехвачен ТСПУ!", "Packet Caught by DPI!"),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = tr(
                                            "Счёт: $score  •  Рекорд: $localBest",
                                            "Score: $score  •  Best: $localBest",
                                        ),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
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
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(tr("Выйти", "Exit"))
                                        }
                                        Button(
                                            onClick = {
                                                hapticEngine.performConfirm(view)
                                                restartGame()
                                            },
                                            modifier = Modifier
                                                .weight(1f)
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

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tr(
                        "Ведите пальцем по дорожкам • уклоняйтесь от 3-рядных стен, фиолетовых сканеров и красных лазеров",
                        "Drag across lanes • dodge 3-lane walls, purple scanners & red lasers",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7D93B8),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
