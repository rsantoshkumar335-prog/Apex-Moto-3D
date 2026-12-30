package com.example.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class RaceInput(
    val throttle: Float = 0f,     // 0..1
    val brake: Float = 0f,        // 0..1
    val steer: Float = 0f,        // -1 (left) .. +1 (right)
    val nitro: Boolean = false
)

data class RacerEntity(
    val id: String,
    val name: String,
    val bikeId: String,
    val paintIndex: Int,
    val isPlayer: Boolean,
    val isRemotePlayer: Boolean,
    var progressMeters: Float = 0f,
    var lateralOffset: Float = 0f, // -ROAD_HALF_WIDTH .. +ROAD_HALF_WIDTH
    var speedMs: Float = 0f,
    var leanDeg: Float = 0f,       // -52..+52
    var wheelAngleRad: Float = 0f,
    var pitchDeg: Float = 0f,      // squat / dive / wheelie
    var suspensionOffset: Float = 0f,
    var nitroFuel: Float = 1f,     // 0..1
    var nitroActive: Boolean = false,
    var driftIntensity: Float = 0f,
    var finished: Boolean = false,
    var finishTimeMs: Long = 0L,
    // AI / interpolation internals
    var targetLane: Float = 0f,
    var aiSkill: Float = 1f,
    var remoteTargetProgress: Float = 0f,
    var remoteTargetLateral: Float = 0f,
    var remoteTargetSpeedMs: Float = 0f,
    var remoteTargetLean: Float = 0f
)

data class StandingsEntry(
    val id: String,
    val name: String,
    val isPlayer: Boolean,
    val isRemote: Boolean,
    val progressMeters: Float,
    val position: Int,
    val gapMeters: Float,
    val finished: Boolean,
    val finishTimeMs: Long
)

data class RaceHudSnapshot(
    val speedKmh: Int = 0,
    val rpmNormalized: Float = 0.1f,
    val gear: Int = 1,
    val leanDeg: Float = 0f,
    val position: Int = 1,
    val totalRacers: Int = 4,
    val progressRatio: Float = 0f,
    val distanceMeters: Int = 0,
    val totalMeters: Int = 1500,
    val elapsedMs: Long = 0L,
    val nitroFuel: Float = 1f,
    val nitroActive: Boolean = false,
    val driftActive: Boolean = false,
    val drafting: Boolean = false,
    val offTrack: Boolean = false,
    val countdownSec: Int = 3, // 3, 2, 1, 0 = GO, -1 = hidden
    val finished: Boolean = false,
    val topSpeedKmh: Int = 0,
    val collisions: Int = 0,
    val starsEarned: Int = 0,
    val coinsEarned: Int = 0,
    val mapIndex: Int = 0,
    val levelNumber: Int = 1,
    val standings: List<StandingsEntry> = emptyList(),
    val impactFlash: Float = 0f
)

class BikePhysicsEngine(
    val levelSpec: LevelSpec,
    val bikeSpec: BikeSpec,
    val upgrades: UpgradeState,
    val isMultiplayer: Boolean,
    val playerName: String
) {
    companion object {
        const val ROAD_HALF_WIDTH = 6.2f
        const val BARRIER_LIMIT = 7.4f
        const val CURB_START = 5.4f
    }

    val racers = mutableListOf<RacerEntity>()
    val player: RacerEntity
    var elapsedMs: Long = 0L
        private set
    var raceTimerMs: Long = 0L
        private set
    var countdownTimerSec: Float = 3.2f
        private set
    var raceStarted: Boolean = false
        private set
    var topSpeedKmh: Int = 0
        private set
    var collisionCount: Int = 0
        private set
    var cameraShake: Float = 0f
        private set
    var impactEvent: Float = 0f
        private set
    var shiftPopEvent: Boolean = false
        private set
    var countdownBeepEvent: Int = -99
        private set
    var currentGear: Int = 1
        private set
    var rpmNorm: Float = 0.14f
        private set
    var draftingActive: Boolean = false
        private set
    var offTrackActive: Boolean = false
        private set
    var gearRatioCooldown: Float = 0f
        private set
    private var lastCountdownInt: Int = 4

    // Computed effective stats from bike + upgrades (Lv 0..5)
    val effectiveMaxSpeedMs: Float =
        (bikeSpec.baseTopSpeedKmh + upgrades.engineLevel * 12f + upgrades.aeroLevel * 4.5f) / 3.6f
    val effectiveAccel: Float =
        (11.5f * bikeSpec.baseAccel) * (1f + upgrades.engineLevel * 0.085f + upgrades.aeroLevel * 0.03f)
    val effectiveGrip: Float =
        (1.0f * bikeSpec.baseHandling) * (1f + upgrades.tiresLevel * 0.095f) *
            (1f - levelSpec.wetnessOverride * 0.18f)
    val effectiveNitroBonus: Float =
        (1.24f + upgrades.nitroLevel * 0.04f) * (0.94f + bikeSpec.baseNitroPower * 0.10f)
    val effectiveNitroDrain: Float = 0.36f / (1f + upgrades.nitroLevel * 0.14f)
    val effectiveNitroRecharge: Float = 0.055f * (1f + upgrades.nitroLevel * 0.10f)
    val effectiveBrakeDecel: Float =
        (24f * bikeSpec.baseBrake) * (1f + upgrades.brakesLevel * 0.10f)
    val maxLeanDeg: Float = (45f + upgrades.tiresLevel * 1.6f).coerceAtMost(53f)

    private val aiNames = listOf("V. ROSSI", "K. SATO", "M. SILVA", "L. WEBER", "A. KHAN", "T. NGUYEN")

    init {
        player = RacerEntity(
            id = "player",
            name = playerName.ifBlank { "RIDER" },
            bikeId = bikeSpec.id,
            paintIndex = upgrades.paintIndex,
            isPlayer = true,
            isRemotePlayer = false,
            progressMeters = 0f,
            lateralOffset = 0f,
            nitroFuel = 0.85f
        )
        racers.add(player)

        if (!isMultiplayer) {
            val count = levelSpec.rivalCount
            val slots = listOf(-2.8f, 2.8f, -1.5f, 1.5f, 0f)
            for (i in 0 until count) {
                val aiBike = GameCatalog.bikes[(levelSpec.mapIndex / 2 + i) % GameCatalog.bikes.size]
                val skillVariance = 0.90f + (i / max(1, count - 1).toFloat()) * 0.16f
                racers.add(
                    RacerEntity(
                        id = "ai_$i",
                        name = aiNames[i % aiNames.size],
                        bikeId = aiBike.id,
                        paintIndex = (i * 2 + 1) % GameCatalog.paintSwatches.size,
                        isPlayer = false,
                        isRemotePlayer = false,
                        progressMeters = 6f + (i % 3) * 5.5f,
                        lateralOffset = slots[i % slots.size],
                        targetLane = slots[i % slots.size],
                        aiSkill = skillVariance
                    )
                )
            }
        }
    }

    /** Upsert or update a remote multiplayer bike from Firestore telemetry. */
    fun updateRemoteRacer(
        uid: String,
        name: String,
        bikeId: String,
        paintIndex: Int,
        progress: Float,
        lateral: Float,
        speedKmh: Float,
        leanDeg: Float,
        nitroActive: Boolean,
        finished: Boolean,
        finishTimeMs: Long
    ) {
        val existing = racers.firstOrNull { it.id == uid }
        if (existing == null) {
            racers.add(
                RacerEntity(
                    id = uid,
                    name = name,
                    bikeId = bikeId,
                    paintIndex = paintIndex,
                    isPlayer = false,
                    isRemotePlayer = true,
                    progressMeters = progress,
                    lateralOffset = lateral,
                    speedMs = speedKmh / 3.6f,
                    leanDeg = leanDeg,
                    nitroActive = nitroActive,
                    finished = finished,
                    finishTimeMs = finishTimeMs,
                    remoteTargetProgress = progress,
                    remoteTargetLateral = lateral,
                    remoteTargetSpeedMs = speedKmh / 3.6f,
                    remoteTargetLean = leanDeg
                )
            )
        } else {
            existing.remoteTargetProgress = progress
            existing.remoteTargetLateral = lateral
            existing.remoteTargetSpeedMs = speedKmh / 3.6f
            existing.remoteTargetLean = leanDeg
            existing.nitroActive = nitroActive
            existing.finished = finished
            existing.finishTimeMs = finishTimeMs
        }
    }

    fun step(rawDt: Float, input: RaceInput) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        shiftPopEvent = false
        countdownBeepEvent = -99
        cameraShake = max(0f, cameraShake - dt * 2.8f)
        impactEvent = max(0f, impactEvent - dt * 3.5f)
        gearRatioCooldown = max(0f, gearRatioCooldown - dt)

        // Countdown phase
        if (!raceStarted) {
            countdownTimerSec -= dt
            val cInt = if (countdownTimerSec > 0f) kotlin.math.ceil(countdownTimerSec).toInt() else 0
            if (cInt != lastCountdownInt && cInt in 0..3) {
                lastCountdownInt = cInt
                countdownBeepEvent = cInt
            }
            // Allow engine revving during countdown!
            val targetRpm = if (input.throttle > 0.1f) 0.35f + input.throttle * 0.55f else 0.15f
            rpmNorm += (targetRpm - rpmNorm) * min(1f, dt * 8f)
            if (countdownTimerSec <= 0f) {
                raceStarted = true
            }
            return
        }

        raceTimerMs += (dt * 1000f).toLong()
        if (!player.finished) elapsedMs = raceTimerMs

        updatePlayer(dt, input)
        updateOtherRacers(dt)
        resolveBikeCollisions()
    }

    private fun updatePlayer(dt: Float, input: RaceInput) {
        val p = player
        val prevGear = currentGear

        // Curvature centrifugal force at current track position
        val curvature = LevelGenerator.roadCurvature(levelSpec, p.progressMeters)

        // Steering & counter-steering lean physics
        val speedFactor = (p.speedMs / 22f).coerceIn(0.28f, 1.0f)
        val targetLean = input.steer * maxLeanDeg * speedFactor
        val leanResponse = (6.2f + upgrades.tiresLevel * 0.55f + upgrades.aeroLevel * 0.25f)
        p.leanDeg += (targetLean - p.leanDeg) * min(1f, dt * leanResponse)

        // Lateral motion from lean angle minus centrifugal push
        val leanSin = sin((p.leanDeg * PI / 180.0)).toFloat()
        val lateralGripForce = leanSin * (14.5f + effectiveGrip * 6.5f) * speedFactor
        val centrifugalPush = -curvature * (p.speedMs * p.speedMs) * 0.0115f
        val driftSlip = if (abs(p.leanDeg) > 34f && (input.brake > 0.2f || levelSpec.wetnessOverride > 0.65f)) {
            ((abs(p.leanDeg) - 34f) / 20f).coerceIn(0f, 1f)
        } else 0f
        p.driftIntensity = driftSlip

        p.lateralOffset += (lateralGripForce + centrifugalPush) * dt * (1f - driftSlip * 0.14f)

        // Off-track / curb / barrier checks
        offTrackActive = abs(p.lateralOffset) > CURB_START
        if (abs(p.lateralOffset) > BARRIER_LIMIT) {
            val side = if (p.lateralOffset > 0f) 1f else -1f
            p.lateralOffset = side * BARRIER_LIMIT
            if (p.speedMs > 18f) {
                p.speedMs *= 0.88f
                cameraShake = max(cameraShake, 0.72f)
                impactEvent = max(impactEvent, 0.85f)
                collisionCount++
            }
        }

        // Drafting / slipstream check behind any closer bike
        draftingActive = racers.any { other ->
            !other.isPlayer &&
                other.progressMeters in (p.progressMeters + 3f)..(p.progressMeters + 26f) &&
                abs(other.lateralOffset - p.lateralOffset) < 1.9f &&
                p.speedMs > 28f
        }

        // Nitro logic
        val wantsNitro = input.nitro && p.nitroFuel > 0.04f && !p.finished
        p.nitroActive = wantsNitro
        if (wantsNitro) {
            p.nitroFuel = max(0f, p.nitroFuel - effectiveNitroDrain * dt)
            cameraShake = max(cameraShake, 0.18f)
        } else {
            val bonusRecharge = (if (draftingActive) 0.06f else 0f) + (if (abs(p.leanDeg) > 26f) 0.035f else 0f)
            p.nitroFuel = min(1f, p.nitroFuel + (effectiveNitroRecharge + bonusRecharge) * dt)
        }

        // Longitudinal acceleration, aerodynamic drag, rolling & off-road resistance
        val maxSpeed = effectiveMaxSpeedMs *
            (if (p.nitroActive) effectiveNitroBonus else 1f) *
            (if (draftingActive) 1.09f else 1f) *
            (if (p.finished) 0.55f else 1f)

        val throttlePower = if (p.finished) 0.2f else input.throttle
        val speedNorm = (p.speedMs / maxSpeed).coerceIn(0f, 1.3f)
        val torqueCurve = 1.0f - 0.55f * (speedNorm * speedNorm)
        var accel = throttlePower * effectiveAccel * max(0.28f, torqueCurve)

        if (p.nitroActive) accel += 13.5f * (1f + upgrades.nitroLevel * 0.06f)
        if (draftingActive) accel += 2.6f
        if (input.brake > 0.05f) accel -= input.brake * effectiveBrakeDecel

        // Corner scrubbing drag & off-track gravel drag
        val aeroDrag = (0.0022f - upgrades.aeroLevel * 0.00014f).coerceAtLeast(0.0011f) * p.speedMs * p.speedMs
        val cornerDrag = abs(leanSin) * (2.6f - upgrades.tiresLevel * 0.2f)
        val surfaceDrag = if (offTrackActive) 7.5f else 0.9f
        accel -= (aeroDrag + cornerDrag + surfaceDrag)

        p.speedMs = (p.speedMs + accel * dt).coerceIn(0f, maxSpeed * 1.08f)
        p.progressMeters += p.speedMs * dt
        p.wheelAngleRad += (p.speedMs / 0.31f) * dt

        // Suspension squat / brake dive / nitro wheelie
        val targetPitch = when {
            p.nitroActive -> 6.8f
            input.brake > 0.2f -> -5.5f * input.brake
            throttlePower > 0.5f -> 2.8f * (1f - speedNorm * 0.6f)
            else -> 0f
        }
        p.pitchDeg += (targetPitch - p.pitchDeg) * min(1f, dt * 8f)
        val bumpNoise = if (offTrackActive) sin(p.progressMeters * 2.8f) * 0.09f else sin(p.progressMeters * 0.35f) * 0.025f
        p.suspensionOffset += (bumpNoise - p.suspensionOffset) * min(1f, dt * 14f)

        // 6-Speed transmission & RPM curve
        val gearRatio = (p.speedMs / (effectiveMaxSpeedMs * 1.05f)).coerceIn(0f, 1.0f)
        val desiredGear = (1 + (gearRatio * 5.2f).toInt()).coerceIn(1, 6)
        if (desiredGear != currentGear && gearRatioCooldown <= 0f) {
            currentGear = desiredGear
            gearRatioCooldown = 0.28f
            if (currentGear > prevGear && p.speedMs > 12f) shiftPopEvent = true
        }
        val gearFloor = (currentGear - 1) / 6f
        val gearCeil = currentGear / 6f
        val localRpm = ((gearRatio - gearFloor) / max(0.08f, gearCeil - gearFloor)).coerceIn(0f, 1.08f)
        val targetRpm = (0.18f + localRpm * 0.82f + if (p.nitroActive) 0.1f else 0f).coerceIn(0.12f, 1.0f)
        rpmNorm += (targetRpm - rpmNorm) * min(1f, dt * 12f)

        val kmh = (p.speedMs * 3.6f).toInt()
        if (kmh > topSpeedKmh) topSpeedKmh = kmh

        if (!p.finished && p.progressMeters >= levelSpec.trackLengthMeters) {
            p.finished = true
            p.finishTimeMs = raceTimerMs
        }
    }

    private fun updateOtherRacers(dt: Float) {
        val aiBaseMs = levelSpec.aiBaseSpeedKmh / 3.6f
        for (r in racers) {
            if (r.isPlayer) continue
            if (r.isRemotePlayer) {
                // Smoothly dead-reckon & lerp multiplayer peer bike
                r.remoteTargetProgress += r.remoteTargetSpeedMs * dt
                r.progressMeters += (r.remoteTargetProgress - r.progressMeters) * min(1f, dt * 9f)
                r.lateralOffset += (r.remoteTargetLateral - r.lateralOffset) * min(1f, dt * 8f)
                r.speedMs += (r.remoteTargetSpeedMs - r.speedMs) * min(1f, dt * 8f)
                r.leanDeg += (r.remoteTargetLean - r.leanDeg) * min(1f, dt * 10f)
                r.wheelAngleRad += (r.speedMs / 0.31f) * dt
                continue
            }

            // AI racer with gentle rubber-banding for exciting pack battles
            val deltaToPlayer = player.progressMeters - r.progressMeters
            val rubberBand = (deltaToPlayer / 180f).coerceIn(-0.10f, 0.16f)
            val curve = LevelGenerator.roadCurvature(levelSpec, r.progressMeters)
            val cornerSlowdown = 1f - abs(curve) * 0.16f
            val targetSpeed = aiBaseMs * r.aiSkill * (1f + rubberBand) * cornerSlowdown
            val accel = (targetSpeed - r.speedMs) * 2.2f
            r.speedMs = (r.speedMs + accel * dt).coerceIn(10f, effectiveMaxSpeedMs * 1.18f)
            r.progressMeters += r.speedMs * dt
            r.wheelAngleRad += (r.speedMs / 0.31f) * dt

            // AI apex lane weaving
            val desiredLane = (-curve * 3.8f + r.targetLane * 0.65f).coerceIn(-4.8f, 4.8f)
            val latDiff = desiredLane - r.lateralOffset
            r.lateralOffset += latDiff * min(1f, dt * 2.4f)
            val targetLean = (latDiff * 8f + curve * 28f).coerceIn(-44f, 44f)
            r.leanDeg += (targetLean - r.leanDeg) * min(1f, dt * 5.5f)
            r.nitroActive = rubberBand > 0.08f && !r.finished

            if (!r.finished && r.progressMeters >= levelSpec.trackLengthMeters) {
                r.finished = true
                r.finishTimeMs = raceTimerMs
            }
        }
    }

    private fun resolveBikeCollisions() {
        for (other in racers) {
            if (other.isPlayer) continue
            val dz = abs(other.progressMeters - player.progressMeters)
            val dx = player.lateralOffset - other.lateralOffset
            if (dz < 2.2f && abs(dx) < 1.15f) {
                val pushDir = if (dx >= 0f) 1f else -1f
                player.lateralOffset += pushDir * 0.45f
                if (!other.isRemotePlayer) other.lateralOffset -= pushDir * 0.45f
                if (player.speedMs > 12f) {
                    player.speedMs *= 0.94f
                    cameraShake = max(cameraShake, 0.55f)
                    impactEvent = max(impactEvent, 0.65f)
                    collisionCount++
                }
            }
        }
    }

    fun buildHudSnapshot(): RaceHudSnapshot {
        val sorted = racers.sortedWith(
            compareBy<RacerEntity> { if (it.finished) 0 else 1 }
                .thenBy { if (it.finished) it.finishTimeMs else Long.MAX_VALUE }
                .thenByDescending { it.progressMeters }
        )
        val playerPos = (sorted.indexOfFirst { it.isPlayer }.takeIf { it >= 0 } ?: 0) + 1
        val standings = sorted.mapIndexed { idx, r ->
            StandingsEntry(
                id = r.id,
                name = r.name,
                isPlayer = r.isPlayer,
                isRemote = r.isRemotePlayer,
                progressMeters = r.progressMeters,
                position = idx + 1,
                gapMeters = sorted.first().progressMeters - r.progressMeters,
                finished = r.finished,
                finishTimeMs = r.finishTimeMs
            )
        }
        val stars = if (player.finished) {
            when (playerPos) {
                1 -> 3
                2 -> 2
                else -> 1
            }
        } else 0
        val coins = if (player.finished) {
            when (playerPos) {
                1 -> levelSpec.rewardCoinsWin
                2 -> (levelSpec.rewardCoinsWin * 0.65f).toInt()
                3 -> (levelSpec.rewardCoinsWin * 0.40f).toInt()
                else -> (levelSpec.rewardCoinsWin * 0.25f).toInt()
            }
        } else 0
        val countdownDisplay = if (raceStarted) {
            if (raceTimerMs < 750L) 0 else -1
        } else {
            kotlin.math.ceil(countdownTimerSec).toInt().coerceIn(1, 3)
        }
        return RaceHudSnapshot(
            speedKmh = (player.speedMs * 3.6f).toInt(),
            rpmNormalized = rpmNorm,
            gear = currentGear,
            leanDeg = player.leanDeg,
            position = playerPos,
            totalRacers = sorted.size,
            progressRatio = (player.progressMeters / levelSpec.trackLengthMeters).coerceIn(0f, 1f),
            distanceMeters = player.progressMeters.toInt().coerceAtLeast(0),
            totalMeters = levelSpec.trackLengthMeters.toInt(),
            elapsedMs = elapsedMs,
            nitroFuel = player.nitroFuel,
            nitroActive = player.nitroActive,
            driftActive = player.driftIntensity > 0.2f,
            drafting = draftingActive,
            offTrack = offTrackActive,
            countdownSec = countdownDisplay,
            finished = player.finished,
            topSpeedKmh = topSpeedKmh,
            collisions = collisionCount,
            starsEarned = stars,
            coinsEarned = coins,
            mapIndex = levelSpec.mapIndex,
            levelNumber = levelSpec.levelNumber,
            standings = standings,
            impactFlash = impactEvent
        )
    }
}
