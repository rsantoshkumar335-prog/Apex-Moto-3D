package com.example.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.BikePhysicsEngine
import com.example.game.BikeSpec
import com.example.game.GameCatalog
import com.example.game.LevelGenerator
import com.example.game.MapBiome
import com.example.game.RaceHudSnapshot
import com.example.game.RaceInput
import com.example.game.WeatherType
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time OpenGL ES PBR-inspired 3D renderer supporting:
 * 1) Full Race Mode (with physics, AI/multiplayer bikes, particles, volumetric fog, DOF & color grading)
 * 2) Live 3D Garage Showcase Mode (interactive rotating turntable with clear-coat specular & planar wet deck reflection)
 */
class RaceRenderer(
    private val garageMode: Boolean = false
) : GLSurfaceView.Renderer {

    @Volatile var physicsEngine: BikePhysicsEngine? = null
    @Volatile var currentInput: RaceInput = RaceInput()
    @Volatile var isPaused: Boolean = false
    @Volatile var graphicsQuality: String = "ULTRA" // ULTRA, HIGH, BALANCED
    @Volatile var onHudUpdate: ((RaceHudSnapshot) -> Unit)? = null
    @Volatile var onSoundEvent: ((rpm: Float, load: Float, nitro: Boolean, drift: Float, shiftPop: Boolean, impact: Boolean, beep: Int) -> Unit)? = null

    // Garage showcase controls
    @Volatile var garageBikeSpec: BikeSpec = GameCatalog.bikes.first()
    @Volatile var garagePaintIndex: Int = 0
    @Volatile var garageMapIndex: Int = 2 // Neo Tokyo moody studio lighting looks sick!
    @Volatile var garageOrbitYawDeg: Float = 38f
    @Volatile var garageAutoSpin: Boolean = true

    // Shader programs
    private var skyProg = 0
    private var roadProg = 0
    private var bikeProg = 0
    private var particleProg = 0
    private var postProg = 0

    // Meshes
    private lateinit var skyMesh: GlMesh
    private lateinit var quadMesh: GlMesh
    private val roadGeom = RoadTrackGeometry()
    private val particles = ParticleSystem(420)
    private val bikeMeshes = HashMap<String, GlMesh>()

    // Offscreen FBO for Depth of Field + Color Grading Post-Process
    private var fboId = 0
    private var fboColorTex = 0
    private var fboDepthRb = 0
    private var viewW = 1
    private var viewH = 1
    private var fboReady = false

    // Matrices
    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)
    private val skyViewMat = FloatArray(16)
    private val skyViewProjMat = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val bikePosArray = FloatArray(18)
    private val bikeColArray = FloatArray(18)

    private var lastFrameNs = System.nanoTime()
    private var totalTimeSec = 0f
    private var lastHudEmitNs = 0L
    private var smoothCamX = 0f
    private var smoothCamY = 2.6f
    private var smoothCamZ = -5.5f
    private var smoothFov = 58f
    private var lastBuiltSeg = Int.MIN_VALUE
    private val rng = Random(7)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glClearColor(0.03f, 0.04f, 0.08f, 1f)

        skyProg = ShaderLibrary.linkProgram(ShaderLibrary.SKY_VERT, ShaderLibrary.SKY_FRAG, "sky")
        roadProg = ShaderLibrary.linkProgram(ShaderLibrary.ROAD_VERT, ShaderLibrary.ROAD_FRAG, "road")
        bikeProg = ShaderLibrary.linkProgram(ShaderLibrary.BIKE_VERT, ShaderLibrary.BIKE_FRAG, "bike")
        particleProg = ShaderLibrary.linkProgram(ShaderLibrary.PARTICLE_VERT, ShaderLibrary.PARTICLE_FRAG, "particle")
        postProg = ShaderLibrary.linkProgram(ShaderLibrary.POST_VERT, ShaderLibrary.POST_FRAG, "post")

        skyMesh = MeshBuilder.buildSkyDome()
        quadMesh = MeshBuilder.buildFullscreenQuad()
        bikeMeshes.clear()
        for (spec in GameCatalog.bikes) {
            bikeMeshes[spec.id] = MeshBuilder.buildSuperbike(spec)
        }
        if (garageMode) roadGeom.buildGarageFloor()
        lastBuiltSeg = Int.MIN_VALUE
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
        setupPostProcessFbo(viewW, viewH)
    }

    private fun setupPostProcessFbo(w: Int, h: Int) {
        destroyFbo()
        val fbos = IntArray(1)
        val texs = IntArray(1)
        val rbs = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        GLES20.glGenTextures(1, texs, 0)
        GLES20.glGenRenderbuffers(1, rbs, 0)
        fboId = fbos[0]; fboColorTex = texs[0]; fboDepthRb = rbs[0]

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboColorTex)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, fboDepthRb)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboColorTex, 0)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, fboDepthRb)
        fboReady = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun destroyFbo() {
        if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        if (fboColorTex != 0) GLES20.glDeleteTextures(1, intArrayOf(fboColorTex), 0)
        if (fboDepthRb != 0) GLES20.glDeleteRenderbuffers(1, intArrayOf(fboDepthRb), 0)
        fboId = 0; fboColorTex = 0; fboDepthRb = 0; fboReady = false
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now
        totalTimeSec += dt

        val usePostPass = fboReady && postProg != 0 && graphicsQuality != "BALANCED"

        if (garageMode) {
            renderGarageFrame(dt, usePostPass)
            return
        }

        val engine = physicsEngine ?: run {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            return
        }
        val input = currentInput
        if (!isPaused) {
            engine.step(dt, input)
        }

        val biome = GameCatalog.mapByIndex(engine.levelSpec.mapIndex)
        val p = engine.player
        val playerWorldX = LevelGenerator.roadLateralWave(engine.levelSpec, p.progressMeters) + p.lateralOffset
        val playerWorldY = LevelGenerator.roadHeight(engine.levelSpec, p.progressMeters) + p.suspensionOffset
        val playerWorldZ = p.progressMeters

        // Rebuild streaming road window only when advancing a segment
        val currentSeg = (p.progressMeters / 4.2f).toInt()
        if (currentSeg != lastBuiltSeg) {
            lastBuiltSeg = currentSeg
            roadGeom.rebuildAround(engine.levelSpec, p.progressMeters, biome.propStyle)
        }

        // Chase camera spring-follow + dynamic FOV + lean banking + impact shake
        val shake = engine.cameraShake * 0.22f
        val shakeX = if (shake > 0.01f) (rng.nextFloat() - 0.5f) * shake else 0f
        val shakeY = if (shake > 0.01f) (rng.nextFloat() - 0.5f) * shake else 0f

        val targetFov = 58f + (p.speedMs / 100f) * 18f + (if (p.nitroActive) 10f else 0f)
        smoothFov += (targetFov - smoothFov) * (dt * 6f).coerceAtMost(1f)
        val targetCamX = playerWorldX - sin((p.leanDeg * PI / 180.0)).toFloat() * 0.85f
        val targetCamY = playerWorldY + 2.45f - (if (p.nitroActive) 0.22f else 0f)
        val targetCamZ = playerWorldZ - 5.25f - (if (p.nitroActive) 0.45f else 0f)
        smoothCamX += (targetCamX - smoothCamX) * (dt * 9.5f).coerceAtMost(1f)
        smoothCamY += (targetCamY - smoothCamY) * (dt * 9.5f).coerceAtMost(1f)
        smoothCamZ = targetCamZ

        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projMat, 0, smoothFov, aspect, 0.35f, 520f)
        val lookX = playerWorldX
        val lookY = playerWorldY + 1.15f
        val lookZ = playerWorldZ + 12f
        val camBank = -sin((p.leanDeg * PI / 180.0)).toFloat() * 0.14f
        Matrix.setLookAtM(
            viewMat, 0,
            smoothCamX + shakeX, smoothCamY + shakeY, smoothCamZ,
            lookX, lookY, lookZ,
            camBank, 1f, 0f
        )
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

        // Update particles
        if (!isPaused) {
            for (r in engine.racers) {
                val rx = LevelGenerator.roadLateralWave(engine.levelSpec, r.progressMeters) + r.lateralOffset
                val ry = LevelGenerator.roadHeight(engine.levelSpec, r.progressMeters)
                if (r.nitroActive) particles.emitNitroFlame(rx, ry, r.progressMeters, r.speedMs)
                if (abs(r.leanDeg) > 40f && r.speedMs > 22f) {
                    val sign = if (r.leanDeg > 0f) 1f else -1f
                    if (rng.nextFloat() > 0.35f) particles.emitSparks(rx, ry, r.progressMeters, sign, 2)
                }
                if (r.isPlayer && (r.driftIntensity > 0.2f || (biome.wetness > 0.55f && r.speedMs > 20f && rng.nextFloat() > 0.45f))) {
                    particles.emitTireSpray(rx, ry, r.progressMeters, biome.wetness > 0.45f)
                }
            }
            if (engine.impactEvent > 0.45f) {
                particles.emitSparks(playerWorldX, playerWorldY, playerWorldZ, 1f, 7)
                particles.emitSparks(playerWorldX, playerWorldY, playerWorldZ, -1f, 7)
            }
            if (graphicsQuality != "BALANCED") {
                particles.emitWeather(smoothCamX, smoothCamY, smoothCamZ, biome.weather)
            }
            particles.updateAndPack(dt)
        }

        // Pack bike positions & colors for road contact AO + planar reflections
        val bikeCount = engine.racers.size.coerceAtMost(6)
        for (i in 0 until bikeCount) {
            val r = engine.racers[i]
            val rx = LevelGenerator.roadLateralWave(engine.levelSpec, r.progressMeters) + r.lateralOffset
            val ry = LevelGenerator.roadHeight(engine.levelSpec, r.progressMeters)
            val sw = GameCatalog.paintByIndex(r.paintIndex)
            bikePosArray[i * 3] = rx
            bikePosArray[i * 3 + 1] = ry
            bikePosArray[i * 3 + 2] = r.progressMeters
            bikeColArray[i * 3] = if (r.nitroActive) 0.1f else sw.primaryHex.x
            bikeColArray[i * 3 + 1] = if (r.nitroActive) 0.85f else sw.primaryHex.y
            bikeColArray[i * 3 + 2] = if (r.nitroActive) 1.0f else sw.primaryHex.z
        }

        // Lightning flash for storm biome
        val lightning = if (biome.weather == WeatherType.STORM && sin(totalTimeSec * 1.7f) > 0.992f) 1.0f else 0.0f

        // Render scene (into FBO if post-processing enabled)
        if (usePostPass) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        } else {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        }
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        drawSkyDome(biome, lightning)
        drawRoadAndProps(biome, engine.levelSpec.wetnessOverride, engine.levelSpec.fogOverride, engine.levelSpec.trackLengthMeters, bikeCount, smoothCamX, smoothCamY, smoothCamZ)

        // Draw all 3D superbikes (player + rivals / multiplayer peers)
        for (r in engine.racers) {
            val rx = LevelGenerator.roadLateralWave(engine.levelSpec, r.progressMeters) + r.lateralOffset
            val ry = LevelGenerator.roadHeight(engine.levelSpec, r.progressMeters) + r.suspensionOffset
            val curveYaw = LevelGenerator.roadCurvature(engine.levelSpec, r.progressMeters) * 14f
            val mesh = bikeMeshes[r.bikeId] ?: bikeMeshes.values.firstOrNull() ?: continue
            val swatch = GameCatalog.paintByIndex(r.paintIndex)
            drawBike(
                mesh = mesh,
                biome = biome,
                fogDensity = engine.levelSpec.fogOverride,
                x = rx, y = ry, z = r.progressMeters,
                yawDeg = curveYaw,
                rollDeg = -r.leanDeg,
                pitchDeg = -r.pitchDeg,
                paintR = swatch.primaryHex.x, paintG = swatch.primaryHex.y, paintB = swatch.primaryHex.z,
                accentR = swatch.accentHex.x, accentG = swatch.accentHex.y, accentB = swatch.accentHex.z,
                clearCoat = swatch.clearCoatStrength,
                brakeGlow = if (r.isPlayer) input.brake else 0f,
                nitroGlow = if (r.nitroActive) 1f else 0f,
                camX = smoothCamX, camY = smoothCamY, camZ = smoothCamZ
            )
        }

        drawParticles()

        if (usePostPass) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewW, viewH)
            val speedNorm = (p.speedMs / engine.effectiveMaxSpeedMs).coerceIn(0f, 1.3f)
            val dofAmt = if (graphicsQuality == "ULTRA") (0.28f + speedNorm * 0.45f + if (p.nitroActive) 0.25f else 0f).coerceAtMost(0.95f) else 0.12f
            val aberration = if (p.nitroActive) 0.016f else speedNorm * 0.004f
            drawPostProcess(biome, dofAmt, aberration, engine.impactEvent)
        }

        // Send sound telemetry & HUD snapshot
        onSoundEvent?.invoke(
            engine.rpmNorm,
            input.throttle,
            p.nitroActive,
            p.driftIntensity,
            engine.shiftPopEvent,
            engine.impactEvent > 0.6f,
            engine.countdownBeepEvent
        )

        if (now - lastHudEmitNs > 50_000_000L) { // ~20Hz crisp Compose HUD update
            lastHudEmitNs = now
            onHudUpdate?.invoke(engine.buildHudSnapshot())
        }
    }

    private fun renderGarageFrame(dt: Float, usePostPass: Boolean) {
        if (garageAutoSpin) {
            garageOrbitYawDeg = (garageOrbitYawDeg + dt * 24f) % 360f
        }
        val biome = GameCatalog.mapByIndex(garageMapIndex)
        val rad = garageOrbitYawDeg * (PI / 180.0)
        val camDist = 4.35f
        val camX = sin(rad).toFloat() * camDist
        val camZ = cos(rad).toFloat() * camDist
        val camY = 1.65f

        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projMat, 0, 44f, aspect, 0.2f, 450f)
        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, 0f, 0.62f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

        val sw = GameCatalog.paintByIndex(garagePaintIndex)
        bikePosArray[0] = 0f; bikePosArray[1] = 0f; bikePosArray[2] = 0f
        bikeColArray[0] = sw.primaryHex.x; bikeColArray[1] = sw.primaryHex.y; bikeColArray[2] = sw.primaryHex.z

        if (usePostPass) GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        else GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        drawSkyDome(biome, 0f)
        drawRoadAndProps(biome, 0.92f, 0.012f, 999f, 1, camX, camY, camZ)

        val mesh = bikeMeshes[garageBikeSpec.id] ?: bikeMeshes.values.firstOrNull()
        if (mesh != null) {
            drawBike(
                mesh = mesh,
                biome = biome,
                fogDensity = 0.004f,
                x = 0f, y = 0f, z = 0f,
                yawDeg = 0f, rollDeg = -6f, pitchDeg = 0f,
                paintR = sw.primaryHex.x, paintG = sw.primaryHex.y, paintB = sw.primaryHex.z,
                accentR = sw.accentHex.x, accentG = sw.accentHex.y, accentB = sw.accentHex.z,
                clearCoat = sw.clearCoatStrength * 1.2f,
                brakeGlow = 0.6f + sin(totalTimeSec * 3f) * 0.3f,
                nitroGlow = 0.45f,
                camX = camX, camY = camY, camZ = camZ
            )
        }

        if (usePostPass) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, viewW, viewH)
            drawPostProcess(biome, 0.22f, 0.002f, 0f)
        }
    }

    private fun drawSkyDome(biome: MapBiome, lightning: Float) {
        if (skyProg == 0) return
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(skyProg)
        // Strip translation from view matrix
        System.arraycopy(viewMat, 0, skyViewMat, 0, 16)
        skyViewMat[12] = 0f; skyViewMat[13] = 0f; skyViewMat[14] = 0f
        Matrix.multiplyMM(skyViewProjMat, 0, projMat, 0, skyViewMat, 0)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(skyProg, "uViewProj"), 1, false, skyViewProjMat, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(skyProg, "uSkyZenith"), biome.skyZenith.x, biome.skyZenith.y, biome.skyZenith.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(skyProg, "uSkyHorizon"), biome.skyHorizon.x, biome.skyHorizon.y, biome.skyHorizon.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(skyProg, "uSunColor"), biome.sunColor.x, biome.sunColor.y, biome.sunColor.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(skyProg, "uSunDir"), biome.sunDir.x, biome.sunDir.y, biome.sunDir.z)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(skyProg, "uTime"), totalTimeSec)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(skyProg, "uLightning"), lightning)

        val aPos = GLES20.glGetAttribLocation(skyProg, "aPos")
        skyMesh.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, skyMesh.buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, skyMesh.vertexCount)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDepthMask(true)
    }

    private fun drawRoadAndProps(
        biome: MapBiome, wetness: Float, fogDensity: Float, trackEndZ: Float,
        bikeCount: Int, camX: Float, camY: Float, camZ: Float
    ) {
        if (roadProg == 0 || roadGeom.vertexCount == 0) return
        GLES20.glUseProgram(roadProg)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(roadProg, "uViewProj"), 1, false, viewProjMat, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uDispScale"), biome.displacementAmp)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uCamPos"), camX, camY, camZ)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uSunDir"), biome.sunDir.x, biome.sunDir.y, biome.sunDir.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uSunColor"), biome.sunColor.x, biome.sunColor.y, biome.sunColor.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uSkyZenith"), biome.skyZenith.x, biome.skyZenith.y, biome.skyZenith.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uSkyHorizon"), biome.skyHorizon.x, biome.skyHorizon.y, biome.skyHorizon.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uFogColor"), biome.fogColor.x, biome.fogColor.y, biome.fogColor.z)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uFogDensity"), fogDensity)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uRoadTint"), biome.roadTint.x, biome.roadTint.y, biome.roadTint.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uCurbA"), biome.curbA.x, biome.curbA.y, biome.curbA.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uCurbB"), biome.curbB.x, biome.curbB.y, biome.curbB.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uTerrainA"), biome.terrainA.x, biome.terrainA.y, biome.terrainA.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(roadProg, "uTerrainB"), biome.terrainB.x, biome.terrainB.y, biome.terrainB.z)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uWetness"), wetness)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uRoughnessBase"), biome.roughnessBase)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uTime"), totalTimeSec)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(roadProg, "uBikePos"), 6, bikePosArray, 0)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(roadProg, "uBikeCol"), 6, bikeColArray, 0)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(roadProg, "uBikeCount"), bikeCount)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(roadProg, "uTrackEndZ"), trackEndZ)

        val stride = RoadTrackGeometry.STRIDE_FLOATS * 4
        val aPos = GLES20.glGetAttribLocation(roadProg, "aPos")
        val aNorm = GLES20.glGetAttribLocation(roadProg, "aNormal")
        val aUv = GLES20.glGetAttribLocation(roadProg, "aUv")
        val aType = GLES20.glGetAttribLocation(roadProg, "aSurfaceType")
        val aAo = GLES20.glGetAttribLocation(roadProg, "aAo")

        roadGeom.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, roadGeom.buffer)
        roadGeom.buffer.position(3)
        GLES20.glEnableVertexAttribArray(aNorm)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, stride, roadGeom.buffer)
        roadGeom.buffer.position(6)
        GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, roadGeom.buffer)
        roadGeom.buffer.position(8)
        GLES20.glEnableVertexAttribArray(aType)
        GLES20.glVertexAttribPointer(aType, 1, GLES20.GL_FLOAT, false, stride, roadGeom.buffer)
        roadGeom.buffer.position(9)
        GLES20.glEnableVertexAttribArray(aAo)
        GLES20.glVertexAttribPointer(aAo, 1, GLES20.GL_FLOAT, false, stride, roadGeom.buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, roadGeom.vertexCount)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNorm)
        GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glDisableVertexAttribArray(aType)
        GLES20.glDisableVertexAttribArray(aAo)
    }

    private fun drawBike(
        mesh: GlMesh, biome: MapBiome, fogDensity: Float,
        x: Float, y: Float, z: Float, yawDeg: Float, rollDeg: Float, pitchDeg: Float,
        paintR: Float, paintG: Float, paintB: Float,
        accentR: Float, accentG: Float, accentB: Float,
        clearCoat: Float, brakeGlow: Float, nitroGlow: Float,
        camX: Float, camY: Float, camZ: Float
    ) {
        if (bikeProg == 0) return
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, x, y, z)
        Matrix.rotateM(modelMat, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMat, 0, rollDeg, 0f, 0f, 1f)
        Matrix.rotateM(modelMat, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, modelMat, 0)

        GLES20.glUseProgram(bikeProg)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(bikeProg, "uMvp"), 1, false, mvpMat, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(bikeProg, "uModel"), 1, false, modelMat, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uCamPos"), camX, camY, camZ)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uSunDir"), biome.sunDir.x, biome.sunDir.y, biome.sunDir.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uSunColor"), biome.sunColor.x, biome.sunColor.y, biome.sunColor.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uSkyZenith"), biome.skyZenith.x, biome.skyZenith.y, biome.skyZenith.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uSkyHorizon"), biome.skyHorizon.x, biome.skyHorizon.y, biome.skyHorizon.z)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uFogColor"), biome.fogColor.x, biome.fogColor.y, biome.fogColor.z)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(bikeProg, "uFogDensity"), fogDensity)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uPaintColor"), paintR, paintG, paintB)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(bikeProg, "uAccentColor"), accentR, accentG, accentB)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(bikeProg, "uClearCoat"), clearCoat)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(bikeProg, "uBrakeGlow"), brakeGlow)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(bikeProg, "uNitroGlow"), nitroGlow)

        val stride = mesh.strideFloats * 4
        val aPos = GLES20.glGetAttribLocation(bikeProg, "aPos")
        val aNorm = GLES20.glGetAttribLocation(bikeProg, "aNormal")
        val aMat = GLES20.glGetAttribLocation(bikeProg, "aMatId")
        val aAo = GLES20.glGetAttribLocation(bikeProg, "aAo")

        mesh.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(3)
        GLES20.glEnableVertexAttribArray(aNorm)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(6)
        GLES20.glEnableVertexAttribArray(aMat)
        GLES20.glVertexAttribPointer(aMat, 1, GLES20.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(7)
        GLES20.glEnableVertexAttribArray(aAo)
        GLES20.glVertexAttribPointer(aAo, 1, GLES20.GL_FLOAT, false, stride, mesh.buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNorm)
        GLES20.glDisableVertexAttribArray(aMat)
        GLES20.glDisableVertexAttribArray(aAo)
    }

    private fun drawParticles() {
        val count = particles.activeCount
        if (particleProg == 0 || count == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(particleProg)

        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(particleProg, "uViewProj"), 1, false, viewProjMat, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(particleProg, "uPointScale"), viewH * 0.018f)

        val stride = 8 * 4
        val aPos = GLES20.glGetAttribLocation(particleProg, "aPos")
        val aCol = GLES20.glGetAttribLocation(particleProg, "aColor")
        val aSize = GLES20.glGetAttribLocation(particleProg, "aSize")

        particles.vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, particles.vertexBuffer)
        particles.vertexBuffer.position(3)
        GLES20.glEnableVertexAttribArray(aCol)
        GLES20.glVertexAttribPointer(aCol, 4, GLES20.GL_FLOAT, false, stride, particles.vertexBuffer)
        particles.vertexBuffer.position(7)
        GLES20.glEnableVertexAttribArray(aSize)
        GLES20.glVertexAttribPointer(aSize, 1, GLES20.GL_FLOAT, false, stride, particles.vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aCol)
        GLES20.glDisableVertexAttribArray(aSize)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawPostProcess(biome: MapBiome, dofAmount: Float, aberration: Float, flash: Float) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(postProg)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboColorTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(postProg, "uSceneTex"), 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(postProg, "uTexelSize"), 1f / viewW, 1f / viewH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(postProg, "uDofAmount"), dofAmount)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(postProg, "uAberration"), aberration)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(postProg, "uGradeTint"), biome.gradeTint.x, biome.gradeTint.y, biome.gradeTint.z)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(postProg, "uContrast"), biome.gradeContrast)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(postProg, "uSaturation"), biome.gradeSaturation)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(postProg, "uFlash"), flash)

        val aPos = GLES20.glGetAttribLocation(postProg, "aPos")
        quadMesh.buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, quadMesh.buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    fun resetTrackCache() {
        lastBuiltSeg = Int.MIN_VALUE
        particles.clear()
    }
}
