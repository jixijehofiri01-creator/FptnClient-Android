package com.example.feature.easteregg

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

internal enum class GamePhase {
    BRIEFING,
    RUNNING,
    PAUSED,
    INTERCEPTED,
}

internal enum class RouteStage(
    val minScore: Int,
    val titleRu: String,
    val titleEn: String,
    val code: String,
) {
    GATEWAY(0, "Шлюз провайдера", "ISP Gateway", "HOP 1"),
    TSPU_FILTER(140, "Фильтр ТСПУ", "TSPU Filter", "HOP 2"),
    DEEP_INSPECTION(340, "Глубокая инспекция", "Deep Inspection", "HOP 3"),
    FPTN_NODE(620, "Узел FPTN", "FPTN Node", "HOP 4"),
    ;

    companion object {
        fun forScore(score: Int): RouteStage = when {
            score >= FPTN_NODE.minScore -> FPTN_NODE
            score >= DEEP_INSPECTION.minScore -> DEEP_INSPECTION
            score >= TSPU_FILTER.minScore -> TSPU_FILTER
            else -> GATEWAY
        }
    }
}

internal enum class InterceptionCause(
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String,
) {
    DPI_BLOCK(
        titleRu = "Пакет перехвачен ТСПУ",
        titleEn = "Packet Intercepted by DPI",
        detailRu = "Блокировка на фильтре пакетов",
        detailEn = "Blocked by a DPI inspection gate",
    ),
    RST_SCANNER(
        titleRu = "Соединение сброшено",
        titleEn = "Connection Reset (RST)",
        detailRu = "Активный сканер оборвал сессию",
        detailEn = "Active scanner injected TCP RST",
    ),
    TLS_BEAM_600(
        titleRu = "Обрыв TLS (ошибка 600)",
        titleEn = "TLS Stream Cut (Error 600)",
        detailRu = "Луч глубокой инспекции перехватил рукопожатие",
        detailEn = "Inspection beam terminated the handshake",
    ),
}

internal enum class EntityKind {
    DPI_GATE,
    RST_SCANNER,
    SNI_KEY,
    REALITY_SHIELD,
}

internal enum class GameEvent {
    LANE_TICK,
    SNI_COLLECTED,
    SHIELD_COLLECTED,
    SHIELD_BROKEN,
    CLOAK_ACTIVATED,
    CLOAK_BYPASS,
    NEAR_MISS,
    STAGE_UP,
    INTERCEPTED,
}

internal class RouteEntity(
    var xNorm: Float,
    var yNorm: Float,
    val kind: EntityKind,
    var vxNorm: Float = 0f,
    var nearMissAwarded: Boolean = false,
)

internal class InspectionBeam(
    val lane: Int,
    var timerSec: Float,
) {
    val telegraphSec: Float get() = 0.92f
    val expireSec: Float get() = 1.28f
    val isFiring: Boolean get() = timerSec >= telegraphSec
    val isExpired: Boolean get() = timerSec >= expireSec
    val telegraphProgress: Float get() = (timerSec / telegraphSec).coerceIn(0f, 1f)
}

internal enum class ParticleTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    ERROR,
}

internal class RouteParticle(
    var xNorm: Float,
    var yNorm: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val tone: ParticleTone,
)

internal class PacketEscapeEngine(initialBest: Int) {

    companion object {
        const val LANE_COUNT = 4
        const val PLAYER_Y = 0.82f
        const val CLOAK_REQUIRED_KEYS = 3
        const val CLOAK_DURATION_SEC = 2.0f
        private const val SHIELD_GRACE_SEC = 0.80f
    }

    val phase = mutableStateOf(GamePhase.BRIEFING)
    val stage = mutableStateOf(RouteStage.GATEWAY)
    val interceptionCause = mutableStateOf(InterceptionCause.DPI_BLOCK)

    val playerXNorm = mutableFloatStateOf((1 + 0.5f) / LANE_COUNT)
    val targetXNorm = mutableFloatStateOf((1 + 0.5f) / LANE_COUNT)
    val playerTiltDeg = mutableFloatStateOf(0f)

    val score = mutableIntStateOf(0)
    val bestScore = mutableIntStateOf(initialBest)
    val isNewRecord = mutableStateOf(false)
    val combo = mutableIntStateOf(1)
    val cloakCharge = mutableIntStateOf(0)
    val cloakRemainingSec = mutableFloatStateOf(0f)
    val hasShield = mutableStateOf(false)
    val invulnerableSec = mutableFloatStateOf(0f)
    val scrollOffset = mutableFloatStateOf(0f)
    val impactFlash = mutableFloatStateOf(0f)
    val impactTone = mutableStateOf(ParticleTone.TERTIARY)
    val frameTick = mutableIntStateOf(0)
    val packetsBypassed = mutableIntStateOf(0)

    val entities = mutableStateListOf<RouteEntity>()
    val beams = mutableStateListOf<InspectionBeam>()
    val particles = mutableStateListOf<RouteParticle>()

    val isCloakReady: Boolean
        get() = cloakCharge.intValue >= CLOAK_REQUIRED_KEYS && cloakRemainingSec.floatValue <= 0f

    val isCloakActive: Boolean
        get() = cloakRemainingSec.floatValue > 0f

    val activeLane: Int
        get() = (targetXNorm.floatValue * LANE_COUNT).toInt().coerceIn(0, LANE_COUNT - 1)

    private var spawnAccum = 0f
    private var beamAccum = 0f
    private var scoreAccum = 0f
    private var lastSafeLane = 1

    fun syncBestScore(externalBest: Int) {
        if (externalBest > bestScore.intValue) {
            bestScore.intValue = externalBest
        }
    }

    fun startNewRun() {
        entities.clear()
        beams.clear()
        particles.clear()
        val startX = (1 + 0.5f) / LANE_COUNT
        playerXNorm.floatValue = startX
        targetXNorm.floatValue = startX
        playerTiltDeg.floatValue = 0f
        score.intValue = 0
        isNewRecord.value = false
        combo.intValue = 1
        cloakCharge.intValue = 0
        cloakRemainingSec.floatValue = 0f
        hasShield.value = false
        invulnerableSec.floatValue = 0f
        impactFlash.floatValue = 0f
        packetsBypassed.intValue = 0
        stage.value = RouteStage.GATEWAY
        interceptionCause.value = InterceptionCause.DPI_BLOCK
        spawnAccum = 0f
        beamAccum = 0f
        scoreAccum = 0f
        lastSafeLane = 1
        phase.value = GamePhase.RUNNING
    }

    fun togglePause() {
        when (phase.value) {
            GamePhase.RUNNING -> phase.value = GamePhase.PAUSED
            GamePhase.PAUSED -> phase.value = GamePhase.RUNNING
            else -> Unit
        }
    }

    /**
     * Smoothly steers toward a normalized horizontal coordinate while snapping subtly to lane
     * centers when close, giving both direct thumb tracking and clean lane alignment.
     */
    fun steerToNormalizedX(xNorm: Float): Boolean {
        if (phase.value != GamePhase.RUNNING) return false
        val previousLane = activeLane
        val clamped = xNorm.coerceIn(0.11f, 0.89f)
        targetXNorm.floatValue = clamped
        return activeLane != previousLane
    }

    fun activateSniCloak(onEvent: (GameEvent) -> Unit): Boolean {
        if (phase.value != GamePhase.RUNNING || !isCloakReady) return false
        cloakCharge.intValue = 0
        cloakRemainingSec.floatValue = CLOAK_DURATION_SEC
        impactTone.value = ParticleTone.PRIMARY
        impactFlash.floatValue = 0.28f
        spawnBurst(playerXNorm.floatValue, PLAYER_Y, ParticleTone.PRIMARY, count = 18)
        onEvent(GameEvent.CLOAK_ACTIVATED)
        return true
    }

    fun step(dtRaw: Float, onEvent: (GameEvent) -> Unit, onNewBest: (Int) -> Unit) {
        val dt = dtRaw.coerceIn(0f, 0.045f)
        frameTick.intValue++

        // Decay particles and screen flash even during pause/interception for fluid visuals.
        impactFlash.floatValue = (impactFlash.floatValue - dt * 2.8f).coerceAtLeast(0f)
        var pIdx = particles.lastIndex
        while (pIdx >= 0) {
            val p = particles[pIdx]
            p.xNorm += p.vx * dt
            p.yNorm += p.vy * dt
            p.life -= dt * 2.1f
            if (p.life <= 0f) particles.removeAt(pIdx)
            pIdx--
        }

        if (phase.value != GamePhase.RUNNING) return

        // Responsive continuous steering + expressive banking angle.
        val prevX = playerXNorm.floatValue
        val followRate = (dt * 22f).coerceAtMost(1f)
        val nextX = prevX + (targetXNorm.floatValue - prevX) * followRate
        playerXNorm.floatValue = nextX
        val velocityX = if (dt > 0.0001f) (nextX - prevX) / dt else 0f
        val targetTilt = (velocityX * 16f).coerceIn(-18f, 18f)
        playerTiltDeg.floatValue += (targetTilt - playerTiltDeg.floatValue) * (dt * 14f).coerceAtMost(1f)

        if (cloakRemainingSec.floatValue > 0f) {
            cloakRemainingSec.floatValue = (cloakRemainingSec.floatValue - dt).coerceAtLeast(0f)
        }
        if (invulnerableSec.floatValue > 0f) {
            invulnerableSec.floatValue = (invulnerableSec.floatValue - dt).coerceAtLeast(0f)
        }

        // Stage progression.
        val nextStage = RouteStage.forScore(score.intValue)
        if (nextStage != stage.value) {
            stage.value = nextStage
            onEvent(GameEvent.STAGE_UP)
        }

        val baseSpeed = (0.68f + score.intValue * 0.0017f).coerceAtMost(1.78f)
        val effectiveSpeed = if (isCloakActive) baseSpeed * 1.18f else baseSpeed
        scrollOffset.floatValue = (scrollOffset.floatValue + effectiveSpeed * dt * 2.4f) % 1f

        // Passive distance score.
        scoreAccum += dt * (8f + effectiveSpeed * 5f)
        if (scoreAccum >= 1f) {
            val add = scoreAccum.toInt()
            addScore(add)
            scoreAccum -= add
        }

        // Spawn waves with guaranteed passable corridor.
        spawnAccum += dt * effectiveSpeed
        val spawnPeriod = (0.50f - score.intValue * 0.00045f).coerceAtLeast(0.24f)
        if (spawnAccum >= spawnPeriod) {
            spawnAccum = 0f
            spawnWave()
        }

        // Telegraphed vertical inspection beams starting at Deep Inspection stage.
        if (stage.value.ordinal >= RouteStage.DEEP_INSPECTION.ordinal) {
            beamAccum += dt
            val interval = if (stage.value == RouteStage.FPTN_NODE) 2.8f else 3.9f
            if (beamAccum >= interval && beams.size < 2) {
                beamAccum = 0f
                val lane = if (Random.nextFloat() < 0.55f) activeLane else Random.nextInt(LANE_COUNT)
                if (beams.none { it.lane == lane }) {
                    beams.add(InspectionBeam(lane = lane, timerSec = 0f))
                }
            }
        }

        updateBeams(dt, onEvent, onNewBest)
        if (phase.value != GamePhase.RUNNING) return

        updateEntities(dt, effectiveSpeed, onEvent, onNewBest)
    }

    private fun spawnWave() {
        val roll = Random.nextFloat()
        val stageOrd = stage.value.ordinal
        when {
            roll < 0.64f -> {
                val shift = Random.nextInt(-1, 2)
                val safeLane = (lastSafeLane + shift).coerceIn(0, LANE_COUNT - 1)
                lastSafeLane = safeLane

                val threeWalls = stageOrd >= 1 && Random.nextFloat() < (0.24f + stageOrd * 0.12f)
                val twoWalls = score.intValue >= 40 && Random.nextFloat() < 0.62f

                if (threeWalls) {
                    for (lane in 0 until LANE_COUNT) {
                        if (lane != safeLane) {
                            entities.add(
                                RouteEntity(
                                    xNorm = laneCenter(lane),
                                    yNorm = -0.06f,
                                    kind = EntityKind.DPI_GATE,
                                ),
                            )
                        }
                    }
                    if (Random.nextFloat() < 0.42f) {
                        entities.add(
                            RouteEntity(
                                xNorm = laneCenter(safeLane),
                                yNorm = -0.06f,
                                kind = EntityKind.SNI_KEY,
                            ),
                        )
                    }
                } else {
                    val blocked = (0 until LANE_COUNT).filter { it != safeLane }.shuffled()
                    val count = if (twoWalls) 2 else 1
                    for (i in 0 until count) {
                        entities.add(
                            RouteEntity(
                                xNorm = laneCenter(blocked[i]),
                                yNorm = -0.06f,
                                kind = EntityKind.DPI_GATE,
                            ),
                        )
                    }
                }
            }
            roll < 0.80f && stageOrd >= 1 -> {
                val startLane = Random.nextInt(LANE_COUNT)
                val dir = if (startLane <= 1) 1f else -1f
                val vx = dir * (0.24f + stageOrd * 0.06f)
                entities.add(
                    RouteEntity(
                        xNorm = laneCenter(startLane),
                        yNorm = -0.06f,
                        kind = EntityKind.RST_SCANNER,
                        vxNorm = vx,
                    ),
                )
            }
            roll < 0.94f -> {
                val lane = Random.nextInt(LANE_COUNT)
                entities.add(
                    RouteEntity(
                        xNorm = laneCenter(lane),
                        yNorm = -0.06f,
                        kind = EntityKind.SNI_KEY,
                    ),
                )
            }
            else -> {
                val lane = Random.nextInt(LANE_COUNT)
                val kind = if (!hasShield.value) EntityKind.REALITY_SHIELD else EntityKind.SNI_KEY
                entities.add(
                    RouteEntity(
                        xNorm = laneCenter(lane),
                        yNorm = -0.06f,
                        kind = kind,
                    ),
                )
            }
        }
    }

    private fun updateBeams(
        dt: Float,
        onEvent: (GameEvent) -> Unit,
        onNewBest: (Int) -> Unit,
    ) {
        var idx = beams.lastIndex
        while (idx >= 0) {
            val beam = beams[idx]
            beam.timerSec += dt
            if (beam.isFiring) {
                val beamX = laneCenter(beam.lane)
                if (abs(beamX - playerXNorm.floatValue) < 0.095f) {
                    if (isCloakActive) {
                        addScore(25)
                        packetsBypassed.intValue++
                        spawnBurst(playerXNorm.floatValue, PLAYER_Y, ParticleTone.PRIMARY, count = 12)
                        onEvent(GameEvent.CLOAK_BYPASS)
                        beams.removeAt(idx)
                        idx--
                        continue
                    } else if (invulnerableSec.floatValue <= 0f) {
                        if (consumeShieldOrIntercept(InterceptionCause.TLS_BEAM_600, onEvent, onNewBest)) {
                            beams.removeAt(idx)
                            idx--
                            continue
                        } else {
                            break
                        }
                    }
                }
            }
            if (beam.isExpired) {
                beams.removeAt(idx)
            }
            idx--
        }
    }

    private fun updateEntities(
        dt: Float,
        speed: Float,
        onEvent: (GameEvent) -> Unit,
        onNewBest: (Int) -> Unit,
    ) {
        var idx = entities.lastIndex
        while (idx >= 0) {
            val e = entities[idx]
            e.yNorm += speed * dt * if (e.kind == EntityKind.RST_SCANNER) 0.90f else 1f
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

            val dx = abs(e.xNorm - playerXNorm.floatValue)
            val dy = abs(e.yNorm - PLAYER_Y)
            // Generous pickup radius, slightly tighter hazard hitbox so dodging feels fair.
            val isPickup = e.kind == EntityKind.SNI_KEY || e.kind == EntityKind.REALITY_SHIELD
            val hitX = dx < if (isPickup) 0.125f else 0.098f
            val hitY = dy < if (isPickup) 0.056f else 0.044f

            if (hitX && hitY) {
                when (e.kind) {
                    EntityKind.SNI_KEY -> {
                        addScore(14 * combo.intValue)
                        combo.intValue = (combo.intValue + 1).coerceAtMost(5)
                        if (!isCloakActive && cloakCharge.intValue < CLOAK_REQUIRED_KEYS) {
                            cloakCharge.intValue++
                        }
                        spawnBurst(e.xNorm, e.yNorm, ParticleTone.SECONDARY, count = 12)
                        onEvent(GameEvent.SNI_COLLECTED)
                        entities.removeAt(idx)
                    }
                    EntityKind.REALITY_SHIELD -> {
                        hasShield.value = true
                        addScore(15)
                        spawnBurst(e.xNorm, e.yNorm, ParticleTone.TERTIARY, count = 14)
                        onEvent(GameEvent.SHIELD_COLLECTED)
                        entities.removeAt(idx)
                    }
                    EntityKind.DPI_GATE,
                    EntityKind.RST_SCANNER,
                    -> {
                        if (isCloakActive) {
                            addScore(25)
                            packetsBypassed.intValue++
                            spawnBurst(e.xNorm, e.yNorm, ParticleTone.PRIMARY, count = 14)
                            onEvent(GameEvent.CLOAK_BYPASS)
                            entities.removeAt(idx)
                        } else if (invulnerableSec.floatValue <= 0f) {
                            val cause = if (e.kind == EntityKind.RST_SCANNER) {
                                InterceptionCause.RST_SCANNER
                            } else {
                                InterceptionCause.DPI_BLOCK
                            }
                            consumeShieldOrIntercept(cause, onEvent, onNewBest)
                            entities.removeAt(idx)
                            if (phase.value != GamePhase.RUNNING) break
                        }
                    }
                }
            } else {
                val isHazard = e.kind == EntityKind.DPI_GATE || e.kind == EntityKind.RST_SCANNER
                if (isHazard && !e.nearMissAwarded && e.yNorm > PLAYER_Y + 0.052f && dx in 0.098f..0.24f) {
                    e.nearMissAwarded = true
                    packetsBypassed.intValue++
                    addScore(8)
                    spawnBurst(playerXNorm.floatValue, PLAYER_Y - 0.025f, ParticleTone.PRIMARY, count = 5)
                    onEvent(GameEvent.NEAR_MISS)
                }
                if (e.yNorm > 1.12f) {
                    if (e.kind == EntityKind.SNI_KEY) {
                        combo.intValue = 1
                    } else if (isHazard && !e.nearMissAwarded) {
                        packetsBypassed.intValue++
                    }
                    entities.removeAt(idx)
                }
            }
            idx--
        }
    }

    /**
     * Returns true when a Reality Shield absorbed the impact; false when the run ended.
     */
    private fun consumeShieldOrIntercept(
        cause: InterceptionCause,
        onEvent: (GameEvent) -> Unit,
        onNewBest: (Int) -> Unit,
    ): Boolean {
        return if (hasShield.value) {
            hasShield.value = false
            invulnerableSec.floatValue = SHIELD_GRACE_SEC
            combo.intValue = 1
            impactTone.value = ParticleTone.TERTIARY
            impactFlash.floatValue = 0.36f
            spawnBurst(playerXNorm.floatValue, PLAYER_Y, ParticleTone.TERTIARY, count = 18)
            onEvent(GameEvent.SHIELD_BROKEN)
            true
        } else {
            interceptionCause.value = cause
            phase.value = GamePhase.INTERCEPTED
            impactTone.value = ParticleTone.ERROR
            impactFlash.floatValue = 0.52f
            spawnBurst(playerXNorm.floatValue, PLAYER_Y, ParticleTone.ERROR, count = 24)
            onNewBest(max(score.intValue, bestScore.intValue))
            onEvent(GameEvent.INTERCEPTED)
            false
        }
    }

    private fun addScore(points: Int) {
        score.intValue += points
        if (score.intValue > bestScore.intValue) {
            bestScore.intValue = score.intValue
            isNewRecord.value = true
        }
    }

    private fun laneCenter(lane: Int): Float = (lane + 0.5f) / LANE_COUNT

    private fun spawnBurst(xNorm: Float, yNorm: Float, tone: ParticleTone, count: Int) {
        for (i in 0 until count) {
            val angle = Random.nextFloat() * 6.2831f
            val spd = 0.22f + Random.nextFloat() * 0.50f
            particles.add(
                RouteParticle(
                    xNorm = xNorm,
                    yNorm = yNorm,
                    vx = cos(angle) * spd,
                    vy = sin(angle) * spd,
                    life = 1f,
                    tone = tone,
                ),
            )
        }
    }
}
