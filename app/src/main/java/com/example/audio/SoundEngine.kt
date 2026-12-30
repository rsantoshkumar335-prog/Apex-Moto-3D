package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency procedural PCM audio engine synthesizing:
 * - Dynamic 4-cylinder sportbike engine note linked to live RPM & throttle
 * - Nitro plasma roar, tire drift screech, gear shift exhaust pops, collisions
 * - Engaging 128 BPM synthwave/electronic racing BGM loop
 * - Crisp UI clicks, countdown beeps, upgrade chimes, victory fanfare
 */
class SoundEngine {
    companion object {
        private const val SAMPLE_RATE = 22050
        private const val CHUNK_SAMPLES = 512
        private const val TWO_PI = (2.0 * PI)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var synthJob: Job? = null
    private var audioTrack: AudioTrack? = null

    @Volatile var bgmEnabled: Boolean = true
    @Volatile var sfxEnabled: Boolean = true
    @Volatile var inRaceMode: Boolean = false
    @Volatile var engineRpm: Float = 0.14f
    @Volatile var throttleLoad: Float = 0f
    @Volatile var nitroActive: Boolean = false
    @Volatile var driftIntensity: Float = 0f
    @Volatile var speedNorm: Float = 0f

    // One-shot triggers
    @Volatile private var impactTimer = 0f
    @Volatile private var shiftPopTimer = 0f
    @Volatile private var beepTimer = 0f
    @Volatile private var beepFreq = 440.0
    @Volatile private var victoryTimer = 0f
    @Volatile private var uiClickTimer = 0f
    @Volatile private var upgradeChimeTimer = 0f

    // Synthesis phases
    private var enginePhase = 0.0
    private var subPhase = 0.0
    private var bgmSampleIdx = 0L
    private var bassPhase = 0.0
    private var leadPhase = 0.0
    private var padPhase = 0.0
    private var beepPhase = 0.0
    private var victoryPhase = 0.0
    private var noiseLp = 0.0

    // 128 BPM -> 0.46875s per beat -> 0.1171875s per 16th note
    private val samplesPer16th = (SAMPLE_RATE * 60.0 / 128.0 / 4.0).toInt()
    // D minor driving racing progression (MIDI freqs)
    private val bassLine = doubleArrayOf(
        73.42, 73.42, 146.83, 73.42, 73.42, 73.42, 130.81, 73.42,
        65.41, 65.41, 130.81, 65.41, 58.27, 58.27, 116.54, 58.27
    )
    private val leadArp = doubleArrayOf(
        293.66, 349.23, 440.00, 523.25, 440.00, 349.23, 293.66, 440.00,
        261.63, 329.63, 392.00, 466.16, 392.00, 329.63, 233.08, 349.23
    )

    fun start() {
        if (synthJob?.isActive == true) return
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 4)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf)
                .build()
        } catch (_: Throwable) {
            null
        } ?: return

        audioTrack = track
        try {
            track.play()
        } catch (_: Throwable) {
            return
        }

        synthJob = scope.launch {
            val buffer = ShortArray(CHUNK_SAMPLES)
            val dt = 1.0 / SAMPLE_RATE
            val rng = Random(42)

            while (isActive) {
                val useBgm = bgmEnabled
                val useSfx = sfxEnabled
                val racing = inRaceMode
                val rpm = engineRpm.coerceIn(0.08f, 1.0f)
                val load = throttleLoad.coerceIn(0f, 1f)
                val nitro = nitroActive
                val drift = driftIntensity.coerceIn(0f, 1f)

                for (i in 0 until CHUNK_SAMPLES) {
                    var mix = 0.0

                    // 1. ENGAGING 128 BPM SYNTHWAVE BGM
                    if (useBgm) {
                        val stepTotal = (bgmSampleIdx / samplesPer16th)
                        val step16 = (stepTotal % 16).toInt()
                        val localPos = (bgmSampleIdx % samplesPer16th).toDouble() / samplesPer16th
                        val beatPos = (bgmSampleIdx % (samplesPer16th * 4)).toDouble() / (samplesPer16th * 4)

                        // Kick drum on every quarter note (stronger while racing)
                        val kickEnv = exp(-beatPos * 11.0)
                        val kickFreq = 52.0 + 115.0 * exp(-beatPos * 26.0)
                        padPhase += TWO_PI * kickFreq * dt
                        val kick = sin(padPhase) * kickEnv * (if (racing) 0.34 else 0.22)

                        // Sidechain pump for bass & lead
                        val sidechain = (1.0 - exp(-beatPos * 6.5)).coerceIn(0.25, 1.0)

                        // Pulsing synth bass
                        val bassHz = bassLine[step16]
                        bassPhase = (bassPhase + bassHz * dt) % 1.0
                        val bassSaw = bassPhase * 2.0 - 1.0
                        val bassEnv = exp(-localPos * 3.8)
                        val bass = (bassSaw * 0.5 + sin(bassPhase * TWO_PI) * 0.5) * bassEnv * sidechain * (if (racing) 0.20 else 0.14)

                        // Off-beat crisp hi-hat & snare on steps 4 and 12
                        val white = rng.nextDouble(-1.0, 1.0)
                        val hat = if (step16 % 2 == 1) white * exp(-localPos * 14.0) * (if (racing) 0.085 else 0.04) else 0.0
                        val snare = if (step16 == 4 || step16 == 12) {
                            white * exp(-localPos * 9.0) * (if (racing) 0.14 else 0.07)
                        } else 0.0

                        // Driving arpeggio lead
                        val leadHz = leadArp[step16] * (if (nitro) 2.0 else 1.0)
                        leadPhase = (leadPhase + leadHz * dt) % 1.0
                        val leadSquare = if (leadPhase < 0.32) 1.0 else -1.0
                        val leadEnv = exp(-localPos * 4.5) * (if (racing) 0.11 else 0.065)
                        val lead = (leadSquare * 0.4 + sin(leadPhase * TWO_PI) * 0.6) * leadEnv * sidechain

                        mix += (kick + bass + hat + snare + lead) * 0.62
                        bgmSampleIdx++
                    }

                    // 2. DYNAMIC 4-CYLINDER SPORTBIKE ENGINE SYNTH
                    if (useSfx && racing) {
                        val baseHz = 62.0 + rpm * 265.0 + (if (nitro) 55.0 else 0.0)
                        enginePhase = (enginePhase + baseHz * dt) % 1.0
                        subPhase = (subPhase + (baseHz * 0.5) * dt) % 1.0
                        val h1 = sin(enginePhase * TWO_PI)
                        val h2 = sin(enginePhase * TWO_PI * 2.0) * (0.45 + load * 0.35)
                        val h3 = sin(enginePhase * TWO_PI * 3.0) * (0.20 + load * 0.25)
                        val rasp = (enginePhase * 2.0 - 1.0) * (0.14 + load * 0.18)
                        val sub = sin(subPhase * TWO_PI) * 0.35
                        val engVol = 0.13 + load * 0.11 + rpm * 0.08
                        mix += (h1 * 0.45 + h2 + h3 + rasp + sub) * engVol

                        // Nitro plasma roar
                        if (nitro) {
                            val w = rng.nextDouble(-1.0, 1.0)
                            noiseLp = noiseLp * 0.84 + w * 0.16
                            mix += (noiseLp * 0.38 + sin(enginePhase * TWO_PI * 4.0) * 0.08) * 0.38
                        }

                        // Tire screech / wet spray on drift
                        if (drift > 0.15f) {
                            val w = rng.nextDouble(-1.0, 1.0)
                            mix += w * sin(bgmSampleIdx * 0.25) * drift * 0.12
                        }

                        // Exhaust pop on gear shift
                        if (shiftPopTimer > 0f) {
                            shiftPopTimer -= dt.toFloat()
                            mix += rng.nextDouble(-1.0, 1.0) * (shiftPopTimer / 0.11f) * 0.30
                        }
                    }

                    // 3. ONE-SHOT SFX (countdown, impact, UI, victory)
                    if (useSfx) {
                        if (impactTimer > 0f) {
                            impactTimer -= dt.toFloat()
                            val env = (impactTimer / 0.22f).coerceIn(0f, 1f)
                            mix += (rng.nextDouble(-1.0, 1.0) * 0.55 + sin(impactTimer * 180.0) * 0.45) * env * 0.50
                        }
                        if (beepTimer > 0f) {
                            beepTimer -= dt.toFloat()
                            beepPhase += TWO_PI * beepFreq * dt
                            val env = (beepTimer / 0.24f).coerceIn(0f, 1f)
                            mix += sin(beepPhase) * env * 0.32
                        }
                        if (victoryTimer > 0f) {
                            victoryTimer -= dt.toFloat()
                            val elapsed = 0.9f - victoryTimer
                            val noteHz = when {
                                elapsed < 0.18f -> 523.25
                                elapsed < 0.36f -> 659.25
                                elapsed < 0.54f -> 783.99
                                else -> 1046.5
                            }
                            victoryPhase += TWO_PI * noteHz * dt
                            val env = (victoryTimer / 0.9f).coerceIn(0f, 1f)
                            mix += sin(victoryPhase) * env * 0.30
                        }
                        if (uiClickTimer > 0f) {
                            uiClickTimer -= dt.toFloat()
                            mix += sin(uiClickTimer * 1900.0) * (uiClickTimer / 0.045f) * 0.18
                        }
                        if (upgradeChimeTimer > 0f) {
                            upgradeChimeTimer -= dt.toFloat()
                            val hz = if (upgradeChimeTimer > 0.14f) 587.33 else 880.0
                            victoryPhase += TWO_PI * hz * dt
                            mix += sin(victoryPhase) * (upgradeChimeTimer / 0.28f) * 0.26
                        }
                    }

                    // Soft limiter clip to avoid harsh digital distortion
                    val clamped = mix.coerceIn(-0.98, 0.98)
                    val shaped = if (abs(clamped) > 0.8) clamped * 0.95 else clamped
                    buffer[i] = (shaped * Short.MAX_VALUE).toInt().toShort()
                }

                try {
                    track.write(buffer, 0, CHUNK_SAMPLES)
                } catch (_: Throwable) {
                    break
                }
            }
        }
    }

    fun triggerCountdownBeep(value: Int) {
        beepFreq = if (value == 0) 880.0 else 440.0
        beepTimer = if (value == 0) 0.30f else 0.19f
    }

    fun triggerShiftPop() { shiftPopTimer = 0.11f }
    fun triggerImpact() { impactTimer = 0.22f }
    fun triggerVictory() { victoryTimer = 0.90f }
    fun triggerClick() { uiClickTimer = 0.045f }
    fun triggerUpgrade() { upgradeChimeTimer = 0.28f }

    fun release() {
        synthJob?.cancel()
        synthJob = null
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Throwable) {}
        audioTrack = null
    }
}
