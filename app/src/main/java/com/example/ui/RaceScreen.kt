package com.example.ui

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.SoundEngine
import com.example.data.RacerTelemetryDoc
import com.example.engine.RaceRenderer
import com.example.engine.RaceSurfaceView
import com.example.game.BikePhysicsEngine
import com.example.game.BikeSpec
import com.example.game.GameCatalog
import com.example.game.LevelGenerator
import com.example.game.RaceHudSnapshot
import com.example.game.RaceInput
import com.example.game.UpgradeState
import com.example.ui.tabs.TagChip
import com.example.ui.tabs.formatRaceTime
import com.example.ui.theme.ApexOrange
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.IceCyan
import com.example.ui.theme.NitroGold
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun RaceScreen(
    config: ActiveRaceConfig,
    bikeSpec: BikeSpec,
    upgrades: UpgradeState,
    playerName: String,
    controlMode: String,
    graphicsQuality: String,
    peerTelemetry: Map<String, RacerTelemetryDoc>,
    soundEngine: SoundEngine,
    onPublishTelemetry: (progress: Float, lateral: Float, speedKmh: Float, leanDeg: Float, nitro: Boolean, finished: Boolean, finishTimeMs: Long) -> Unit,
    onFinishRecorded: (position: Int, coinsEarned: Int, starsEarned: Int, topSpeedKmh: Int, finishTimeMs: Long) -> Unit,
    onNextLevel: (mapIndex: Int, levelNumber: Int) -> Unit,
    onExit: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val levelSpec = remember(config.mapIndex, config.levelNumber) {
        LevelGenerator.buildSpec(config.mapIndex, config.levelNumber)
    }
    val biome = remember(config.mapIndex) { GameCatalog.mapByIndex(config.mapIndex) }

    val physics = remember(config.mapIndex, config.levelNumber, bikeSpec.id, upgrades) {
        BikePhysicsEngine(levelSpec, bikeSpec, upgrades, config.isMultiplayer, playerName)
    }
    val renderer = remember { RaceRenderer(garageMode = false) }
    var hud by remember { mutableStateOf(physics.buildHudSnapshot()) }
    var paused by remember { mutableStateOf(false) }
    var resultSubmitted by remember(config.mapIndex, config.levelNumber) { mutableStateOf(false) }
    var audioMuted by remember { mutableStateOf(!soundEngine.bgmEnabled && !soundEngine.sfxEnabled) }

    // Multitouch control states
    var leftHeld by remember { mutableStateOf(false) }
    var rightHeld by remember { mutableStateOf(false) }
    var dragSteer by remember { mutableFloatStateOf(0f) }
    var gasHeld by remember { mutableStateOf(true) } // Auto-assist option: gas starts ready & player can lift/brake
    var brakeHeld by remember { mutableStateOf(false) }
    var nitroHeld by remember { mutableStateOf(false) }

    BackHandler {
        if (hud.finished) onExit() else paused = !paused
    }

    LaunchedEffect(physics, graphicsQuality) {
        renderer.physicsEngine = physics
        renderer.graphicsQuality = graphicsQuality
        renderer.resetTrackCache()
        renderer.onHudUpdate = { snap -> hud = snap }
        renderer.onSoundEvent = { rpm, load, nitro, drift, shiftPop, impact, beep ->
            soundEngine.engineRpm = rpm
            soundEngine.throttleLoad = load
            soundEngine.nitroActive = nitro
            soundEngine.driftIntensity = drift
            if (shiftPop) soundEngine.triggerShiftPop()
            if (impact) {
                soundEngine.triggerImpact()
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            if (beep >= 0) soundEngine.triggerCountdownBeep(beep)
        }
    }

    DisposableEffect(Unit) {
        soundEngine.inRaceMode = true
        onDispose {
            soundEngine.inRaceMode = false
        }
    }

    LaunchedEffect(paused) {
        renderer.isPaused = paused
    }

    // Feed live touch inputs into physics renderer
    LaunchedEffect(leftHeld, rightHeld, dragSteer, gasHeld, brakeHeld, nitroHeld, controlMode) {
        val steerVal = if (controlMode == "DRAG") {
            dragSteer.coerceIn(-1f, 1f)
        } else {
            (if (rightHeld) 1f else 0f) - (if (leftHeld) 1f else 0f)
        }
        renderer.currentInput = RaceInput(
            throttle = if (brakeHeld) 0f else if (gasHeld) 1f else 0.72f,
            brake = if (brakeHeld) 1f else 0f,
            steer = steerVal,
            nitro = nitroHeld
        )
    }

    // Sync incoming remote multiplayer bike telemetry into 3D scene
    LaunchedEffect(peerTelemetry) {
        peerTelemetry.values.forEach { doc ->
            physics.updateRemoteRacer(
                uid = doc.userId,
                name = doc.displayName,
                bikeId = doc.bikeId,
                paintIndex = doc.paintIndex.toInt(),
                progress = doc.trackProgress.toFloat(),
                lateral = doc.lateralOffset.toFloat(),
                speedKmh = doc.speedKmh.toFloat(),
                leanDeg = doc.leanAngle.toFloat(),
                nitroActive = doc.nitroActive,
                finished = doc.finished,
                finishTimeMs = doc.finishTimeMs
            )
        }
    }

    // Publish local telemetry every 180ms during multiplayer races
    LaunchedEffect(config.roomCode) {
        val roomCode = config.roomCode ?: return@LaunchedEffect
        while (!hud.finished) {
            delay(180L)
            if (!paused && physics.raceStarted) {
                val p = physics.player
                onPublishTelemetry(
                    p.progressMeters,
                    p.lateralOffset,
                    p.speedMs * 3.6f,
                    p.leanDeg,
                    p.nitroActive,
                    p.finished,
                    p.finishTimeMs
                )
            }
        }
    }

    // Persist finish reward once
    LaunchedEffect(hud.finished) {
        if (hud.finished && !resultSubmitted) {
            resultSubmitted = true
            soundEngine.triggerVictory()
            onFinishRecorded(hud.position, hud.coinsEarned, hud.starsEarned, hud.topSpeedKmh, hud.elapsedMs.coerceAtLeast(1000L))
            if (config.roomCode != null) {
                val p = physics.player
                onPublishTelemetry(p.progressMeters, p.lateralOffset, p.speedMs * 3.6f, p.leanDeg, p.nitroActive, true, p.finishTimeMs)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
        // FULL-BLEED 3D OPENGL ES PBR VIEWPORT
        RaceSurfaceView(
            renderer = renderer,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle drag-steering overlay zone when in DRAG mode
        if (controlMode == "DRAG" && !paused && !hud.finished) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.55f)
                    .height(210.dp)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = { dragSteer = 0f },
                            onDragCancel = { dragSteer = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                dragSteer = (dragSteer + dragAmount / 120f).coerceIn(-1f, 1f)
                            }
                        )
                    }
            )
        }

        // MOTORSPORT TELEMETRY HUD
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP BAR: Position, Progress, Timer, Pause
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianVoid.copy(alpha = 0.72f))
                                .border(1.5.dp, ApexOrange, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("P${hud.position}", style = MaterialTheme.typography.headlineMedium, color = ApexOrange)
                                Text("/${hud.totalRacers}", style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.padding(bottom = 2.dp))
                            }
                        }
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianVoid.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "${biome.name} · L${config.levelNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = biome.accentColor
                            )
                            Text(
                                text = formatRaceTime(hud.elapsedMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                audioMuted = !audioMuted
                                soundEngine.bgmEnabled = !audioMuted
                                soundEngine.sfxEnabled = !audioMuted
                            },
                            modifier = Modifier.background(ObsidianVoid.copy(alpha = 0.65f), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (audioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                contentDescription = "Toggle audio",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { paused = true },
                            modifier = Modifier.background(ObsidianVoid.copy(alpha = 0.65f), CircleShape).testTag("race_pause_button")
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = TextPrimary, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                // Track completion progress bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LinearProgressIndicator(
                        progress = { hud.progressRatio },
                        color = biome.accentColor,
                        trackColor = ObsidianVoid.copy(alpha = 0.65f),
                        modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Text("${hud.distanceMeters}/${hud.totalMeters}m", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                }

                // Dynamic event badges (Drafting / Drift / Off-track / Nitro)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hud.nitroActive) TagChip("NITRO BOOST", IceCyan)
                    if (hud.drafting) TagChip("SLIPSTREAM +9%", EmeraldReady)
                    if (hud.driftActive) TagChip("DRIFT", NitroGold)
                    if (hud.offTrack) TagChip("CURB / GRAVEL", CrimsonRed)
                    if (config.isMultiplayer) TagChip("LIVE MP · ${config.roomCode}", IceCyan)
                }
            }

            // BOTTOM AREA: Speedometer + Touch Controls
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Digital Orbitron Speedometer + RPM + Nitro Gauge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianVoid.copy(alpha = 0.72f))
                            .border(1.dp, if (hud.nitroActive) IceCyan else CarbonBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${hud.speedKmh}",
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp),
                                color = if (hud.nitroActive) IceCyan else TextPrimary
                            )
                            Text("KM/H", style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.padding(bottom = 5.dp))
                            Text(
                                text = "G${hud.gear}",
                                style = MaterialTheme.typography.labelLarge,
                                color = ApexOrange,
                                modifier = Modifier
                                    .padding(bottom = 3.dp)
                                    .background(ApexOrange.copy(alpha = 0.2f), RoundedCornerShape(5.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        // RPM bar
                        LinearProgressIndicator(
                            progress = { hud.rpmNormalized },
                            color = if (hud.rpmNormalized > 0.85f) CrimsonRed else ApexOrange,
                            trackColor = CarbonElevated,
                            modifier = Modifier.width(126.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }

                    // NITRO gauge pill
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianVoid.copy(alpha = 0.72f))
                            .border(1.dp, IceCyan.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = IceCyan, modifier = Modifier.size(14.dp))
                            Text("NITRO ${(hud.nitroFuel * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                        }
                        Spacer(Modifier.height(5.dp))
                        LinearProgressIndicator(
                            progress = { hud.nitroFuel },
                            color = IceCyan,
                            trackColor = CarbonElevated,
                            modifier = Modifier.width(96.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
                        )
                    }
                }

                // TOUCH CONTROLS ROW
                if (!paused && !hud.finished) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        // Steering Controls
                        if (controlMode == "DRAG") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(164.dp)
                                    .height(72.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(ObsidianVoid.copy(alpha = 0.56f))
                                    .border(1.5.dp, IceCyan.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            ) {
                                Text("⇄ DRAG TO STEER", style = MaterialTheme.typography.labelSmall, color = IceCyan)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                HoldPadButton(
                                    label = "L",
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    accent = IceCyan,
                                    active = leftHeld,
                                    onPressedChange = { leftHeld = it },
                                    modifier = Modifier.size(72.dp).testTag("steer_left_button")
                                )
                                HoldPadButton(
                                    label = "R",
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    accent = IceCyan,
                                    active = rightHeld,
                                    onPressedChange = { rightHeld = it },
                                    modifier = Modifier.size(72.dp).testTag("steer_right_button")
                                )
                            }
                        }

                        // Action Pedals: Brake, Nitro, Throttle
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                            HoldTextButton(
                                label = "BRK",
                                accent = CrimsonRed,
                                active = brakeHeld,
                                onPressedChange = { brakeHeld = it },
                                modifier = Modifier.width(62.dp).height(64.dp).testTag("brake_button")
                            )
                            HoldTextButton(
                                label = "NOS",
                                accent = IceCyan,
                                active = nitroHeld,
                                onPressedChange = { nitroHeld = it },
                                modifier = Modifier.width(64.dp).height(76.dp).testTag("nitro_button")
                            )
                            HoldTextButton(
                                label = "GAS",
                                accent = ApexOrange,
                                active = gasHeld && !brakeHeld,
                                onPressedChange = { gasHeld = it },
                                modifier = Modifier.width(72.dp).height(92.dp).testTag("throttle_button")
                            )
                        }
                    }
                }
            }
        }

        // COUNTDOWN 3-2-1-GO OVERLAY
        AnimatedVisibility(
            visible = !paused && !hud.finished && hud.countdownSec >= 0,
            modifier = Modifier.align(Alignment.Center)
        ) {
            val txt = if (hud.countdownSec == 0) "GO!" else "${hud.countdownSec}"
            val col = if (hud.countdownSec == 0) EmeraldReady else NitroGold
            Text(
                text = txt,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 84.sp, fontWeight = FontWeight.Bold),
                color = col,
                modifier = Modifier
                    .background(ObsidianVoid.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 32.dp, vertical = 14.dp)
            )
        }

        // PAUSE OVERLAY
        if (paused && !hud.finished) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(ObsidianVoid.copy(alpha = 0.78f))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .width(300.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(CarbonSurface)
                        .border(1.5.dp, ApexOrange, RoundedCornerShape(22.dp))
                        .padding(24.dp)
                ) {
                    Text("PAUSED", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                    Text("${biome.name} · Level ${config.levelNumber}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Button(
                        onClick = { paused = false },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ApexOrange, contentColor = ObsidianVoid),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("RESUME RACE", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { onExit() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("EXIT TO HUB", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    }
                }
            }
        }

        // FINISH RESULTS OVERLAY
        if (hud.finished) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(ObsidianVoid.copy(alpha = 0.84f))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .width(326.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.verticalGradient(listOf(CarbonElevated, CarbonSurface))
                        )
                        .border(1.5.dp, if (hud.position == 1) NitroGold else IceCyan, RoundedCornerShape(24.dp))
                        .padding(22.dp)
                ) {
                    Text(
                        text = if (hud.position == 1) "VICTORY!" else "FINISHED P${hud.position}",
                        style = MaterialTheme.typography.displaySmall,
                        color = if (hud.position == 1) NitroGold else IceCyan
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in 1..3) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = if (i <= hud.starsEarned) NitroGold else CarbonBorder,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ResultStat("TIME", formatRaceTime(hud.elapsedMs), TextPrimary)
                        ResultStat("TOP KM/H", "${hud.topSpeedKmh}", IceCyan)
                        ResultStat("REWARD", "+${hud.coinsEarned}", NitroGold)
                    }
                    if (config.levelNumber == 100 && config.mapIndex < 9) {
                        TagChip("MAP ${config.mapIndex + 2} UNLOCKED!", EmeraldReady)
                    }
                    val nextMap = if (config.levelNumber >= 100 && config.mapIndex < 9) config.mapIndex + 1 else config.mapIndex
                    val nextLvl = if (config.levelNumber >= 100) 1 else config.levelNumber + 1
                    if (!config.isMultiplayer) {
                        Button(
                            onClick = { onNextLevel(nextMap, nextLvl) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ApexOrange, contentColor = ObsidianVoid),
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("next_level_button")
                        ) {
                            Text(
                                text = if (config.levelNumber >= 100) "UNLOCK NEXT MAP" else "NEXT: LEVEL $nextLvl",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onNextLevel(config.mapIndex, config.levelNumber) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("RETRY", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onExit,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("finish_hub_button")
                        ) {
                            Text("HUB", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

@SuppressLint("ReturnFromAwaitPointerEventScope")
@Composable
private fun HoldPadButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    active: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) accent.copy(alpha = 0.42f) else ObsidianVoid.copy(alpha = 0.58f))
            .border(1.5.dp, if (active) accent else accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .pointerInput(label) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Main)
                        onPressedChange(event.changes.any { it.pressed })
                    }
                }
            }
    ) {
        Icon(icon, contentDescription = label, tint = if (active) TextPrimary else accent, modifier = Modifier.size(40.dp))
    }
}

@SuppressLint("ReturnFromAwaitPointerEventScope")
@Composable
private fun HoldTextButton(
    label: String,
    accent: Color,
    active: Boolean,
    onPressedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) accent.copy(alpha = 0.48f) else ObsidianVoid.copy(alpha = 0.62f))
            .border(1.5.dp, if (active) accent else accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .pointerInput(label) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Main)
                        onPressedChange(event.changes.any { it.pressed })
                    }
                }
            }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (active) TextPrimary else accent
        )
    }
}
