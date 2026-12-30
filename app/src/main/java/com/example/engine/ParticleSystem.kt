package com.example.engine

import com.example.game.WeatherType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Fixed-pool GPU Particle System (zero runtime GC allocations):
 * - Twin exhaust Nitro plasma flames (orange -> cyan)
 * - Golden sparks on hard corner leaning / barrier or bike impact
 * - Tire drift smoke / wet asphalt spray
 * - Biome weather: rain, snow, desert dust, volcanic embers, neon mist
 */
class ParticleSystem(private val maxParticles: Int = 420) {
    // Layout per particle: pos(3) + vel(3) + col(4) + size(1) + life(1) + maxLife(1)
    private val px = FloatArray(maxParticles)
    private val py = FloatArray(maxParticles)
    private val pz = FloatArray(maxParticles)
    private val vx = FloatArray(maxParticles)
    private val vy = FloatArray(maxParticles)
    private val vz = FloatArray(maxParticles)
    private val cr = FloatArray(maxParticles)
    private val cg = FloatArray(maxParticles)
    private val cb = FloatArray(maxParticles)
    private val ca = FloatArray(maxParticles)
    private val sz = FloatArray(maxParticles)
    private val life = FloatArray(maxParticles)
    private val maxLife = FloatArray(maxParticles)
    private var cursor = 0
    private val rng = Random(1337)

    // Interleaved GPU vertex buffer: x,y,z, r,g,b,a, size (8 floats/particle)
    private val renderData = FloatArray(maxParticles * 8)
    val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(renderData.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    var activeCount: Int = 0
        private set

    fun emit(
        x: Float, y: Float, z: Float,
        velX: Float, velY: Float, velZ: Float,
        r: Float, g: Float, b: Float, a: Float,
        size: Float, lifeSec: Float
    ) {
        val i = cursor
        cursor = (cursor + 1) % maxParticles
        px[i] = x; py[i] = y; pz[i] = z
        vx[i] = velX; vy[i] = velY; vz[i] = velZ
        cr[i] = r; cg[i] = g; cb[i] = b; ca[i] = a
        sz[i] = size; life[i] = lifeSec; maxLife[i] = lifeSec
    }

    fun emitNitroFlame(wx: Float, wy: Float, wz: Float, speedMs: Float) {
        val side = if (rng.nextBoolean()) 0.18f else -0.18f
        val isCyan = rng.nextFloat() > 0.45f
        emit(
            x = wx + side + (rng.nextFloat() - 0.5f) * 0.05f,
            y = wy + 0.38f + (rng.nextFloat() - 0.5f) * 0.05f,
            z = wz - 0.98f,
            velX = (rng.nextFloat() - 0.5f) * 0.8f,
            velY = (rng.nextFloat() - 0.5f) * 0.6f,
            velZ = speedMs * 0.2f - 10f,
            r = if (isCyan) 0.15f else 1.0f,
            g = if (isCyan) 0.90f else 0.52f,
            b = if (isCyan) 1.0f else 0.12f,
            a = 0.95f,
            size = 18f + rng.nextFloat() * 14f,
            lifeSec = 0.16f + rng.nextFloat() * 0.12f
        )
    }

    fun emitSparks(wx: Float, wy: Float, wz: Float, dirSign: Float, count: Int = 5) {
        repeat(count) {
            emit(
                x = wx + dirSign * 0.35f,
                y = wy + 0.16f + rng.nextFloat() * 0.25f,
                z = wz - 0.2f,
                velX = dirSign * (2.5f + rng.nextFloat() * 5.0f),
                velY = 1.6f + rng.nextFloat() * 4.0f,
                velZ = -4f - rng.nextFloat() * 8f,
                r = 1.0f,
                g = 0.72f + rng.nextFloat() * 0.25f,
                b = 0.18f,
                a = 1.0f,
                size = 7f + rng.nextFloat() * 5f,
                lifeSec = 0.28f + rng.nextFloat() * 0.20f
            )
        }
    }

    fun emitTireSpray(wx: Float, wy: Float, wz: Float, isWet: Boolean) {
        val base = if (isWet) 0.72f else 0.82f
        emit(
            x = wx + (rng.nextFloat() - 0.5f) * 0.30f,
            y = wy + 0.12f,
            z = wz - 0.82f,
            velX = (rng.nextFloat() - 0.5f) * 1.8f,
            velY = 0.7f + rng.nextFloat() * 1.6f,
            velZ = -2.5f - rng.nextFloat() * 2.5f,
            r = base,
            g = if (isWet) 0.84f else 0.82f,
            b = if (isWet) 0.96f else 0.84f,
            a = if (isWet) 0.52f else 0.36f,
            size = 20f + rng.nextFloat() * 14f,
            lifeSec = 0.36f + rng.nextFloat() * 0.22f
        )
    }

    fun emitWeather(camX: Float, camY: Float, camZ: Float, weather: WeatherType) {
        val spawnCount = when (weather) {
            WeatherType.RAIN, WeatherType.STORM -> 8
            WeatherType.SNOW -> 5
            WeatherType.EMBERS, WeatherType.DUST -> 4
            WeatherType.NEON_MIST -> 3
            WeatherType.CLEAR -> 1
        }
        repeat(spawnCount) {
            val rx = camX + (rng.nextFloat() - 0.5f) * 32f
            val rz = camZ + 6f + rng.nextFloat() * 44f
            when (weather) {
                WeatherType.RAIN, WeatherType.STORM -> emit(
                    rx, camY + 12f + rng.nextFloat() * 6f, rz,
                    -0.8f, -28f, -6f,
                    0.70f, 0.84f, 1.0f, 0.58f, 6.5f, 0.55f
                )
                WeatherType.SNOW -> emit(
                    rx, camY + 10f + rng.nextFloat() * 6f, rz,
                    (rng.nextFloat() - 0.5f) * 1.8f, -3.5f, -1.5f,
                    0.94f, 0.98f, 1.0f, 0.78f, 9f, 1.8f
                )
                WeatherType.EMBERS -> emit(
                    rx, camY - 1f + rng.nextFloat() * 3f, rz,
                    (rng.nextFloat() - 0.5f) * 2.2f, 2.5f + rng.nextFloat() * 2.5f, -2f,
                    1.0f, 0.38f + rng.nextFloat() * 0.3f, 0.08f, 0.92f, 8.5f, 1.4f
                )
                WeatherType.DUST -> emit(
                    rx, camY + rng.nextFloat() * 4f, rz,
                    3.2f, 0.4f, -3f,
                    0.94f, 0.68f, 0.36f, 0.34f, 16f, 1.2f
                )
                WeatherType.NEON_MIST -> emit(
                    rx, camY + 1f + rng.nextFloat() * 7f, rz,
                    0f, 0.2f, -2f,
                    if (rng.nextBoolean()) 0.05f else 1.0f, 0.45f, 0.98f, 0.28f, 18f, 1.5f
                )
                WeatherType.CLEAR -> emit(
                    rx, camY + 1.5f + rng.nextFloat() * 6f, rz,
                    0.2f, 0.1f, -1f,
                    1.0f, 0.92f, 0.72f, 0.26f, 8f, 1.6f
                )
            }
        }
    }

    fun updateAndPack(dt: Float) {
        var count = 0
        for (i in 0 until maxParticles) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            if (life[i] <= 0f) continue
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
            val alpha = ca[i] * (life[i] / maxLife[i]).coerceIn(0f, 1f)
            val base = count * 8
            renderData[base] = px[i]
            renderData[base + 1] = py[i]
            renderData[base + 2] = pz[i]
            renderData[base + 3] = cr[i]
            renderData[base + 4] = cg[i]
            renderData[base + 5] = cb[i]
            renderData[base + 6] = alpha
            renderData[base + 7] = sz[i]
            count++
        }
        activeCount = count
        vertexBuffer.position(0)
        vertexBuffer.put(renderData, 0, count * 8)
        vertexBuffer.position(0)
    }

    fun clear() {
        for (i in 0 until maxParticles) life[i] = 0f
        activeCount = 0
    }
}
