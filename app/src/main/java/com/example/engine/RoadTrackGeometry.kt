package com.example.engine

import com.example.game.LevelGenerator
import com.example.game.LevelSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates the streaming 3D road, curbs, displaced side terrain, metallic guardrails,
 * overhead floodlight gantries, and biome roadside props around the player's track position.
 * Vertex stride: 10 floats (pos.xyz, normal.xyz, uv.xy, surfaceType, ao)
 */
class RoadTrackGeometry {
    companion object {
        const val STRIDE_FLOATS = 10
        private const val SEGMENTS_AHEAD = 68
        private const val SEGMENTS_BEHIND = 8
        private const val SEG_STEP_M = 4.2f
        private const val ROAD_HALF = 6.2f
        private const val CURB_WIDTH = 0.85f
        private const val TERRAIN_WIDTH = 34f
        // Estimate max floats: per segment = 2 road + 2 curbs + 2 terrain + 2 guardrails (8 quads) + props/gantries
        private const val MAX_VERTS = 16000
    }

    private val data = FloatArray(MAX_VERTS * STRIDE_FLOATS)
    val buffer: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    var vertexCount: Int = 0
        private set
    private var cursor = 0

    fun rebuildAround(spec: LevelSpec, centerZ: Float, propStyle: Int) {
        cursor = 0
        val startSeg = ((centerZ / SEG_STEP_M).toInt() - SEGMENTS_BEHIND)
        val endSeg = startSeg + SEGMENTS_AHEAD + SEGMENTS_BEHIND

        for (seg in startSeg until endSeg) {
            val z0 = seg * SEG_STEP_M
            val z1 = (seg + 1) * SEG_STEP_M
            val x0 = LevelGenerator.roadLateralWave(spec, z0)
            val x1 = LevelGenerator.roadLateralWave(spec, z1)
            val y0 = LevelGenerator.roadHeight(spec, z0)
            val y1 = LevelGenerator.roadHeight(spec, z1)

            // 1. ASPHALT ROAD (surfaceType = 0)
            pushQuad(
                x0 - ROAD_HALF, y0, z0,
                x0 + ROAD_HALF, y0, z0,
                x1 + ROAD_HALF, y1, z1,
                x1 - ROAD_HALF, y1, z1,
                0f, 1f, 0f,
                0f, z0, 1f, z1,
                0f, 0.96f
            )

            // 2. 3D RACING CURBS (left & right, surfaceType = 1)
            pushQuad(
                x0 - ROAD_HALF - CURB_WIDTH, y0 + 0.04f, z0,
                x0 - ROAD_HALF, y0, z0,
                x1 - ROAD_HALF, y1, z1,
                x1 - ROAD_HALF - CURB_WIDTH, y1 + 0.04f, z1,
                0.1f, 0.99f, 0f,
                0f, z0, 1f, z1,
                1f, 0.88f
            )
            pushQuad(
                x0 + ROAD_HALF, y0, z0,
                x0 + ROAD_HALF + CURB_WIDTH, y0 + 0.04f, z0,
                x1 + ROAD_HALF + CURB_WIDTH, y1 + 0.04f, z1,
                x1 + ROAD_HALF, y1, z1,
                -0.1f, 0.99f, 0f,
                0f, z0, 1f, z1,
                1f, 0.88f
            )

            // 3. GUARDRAILS (left & right walls, surfaceType = 3)
            val railOff = ROAD_HALF + CURB_WIDTH + 0.45f
            pushQuad(
                x0 - railOff, y0 + 0.0f, z0,
                x0 - railOff, y0 + 0.85f, z0,
                x1 - railOff, y1 + 0.85f, z1,
                x1 - railOff, y1 + 0.0f, z1,
                1f, 0.15f, 0f,
                0f, z0, 1f, z1,
                3f, 0.72f
            )
            pushQuad(
                x0 + railOff, y0 + 0.85f, z0,
                x0 + railOff, y0 + 0.0f, z0,
                x1 + railOff, y1 + 0.0f, z1,
                x1 + railOff, y1 + 0.85f, z1,
                -1f, 0.15f, 0f,
                0f, z0, 1f, z1,
                3f, 0.72f
            )

            // 4. DISPLACED SIDE TERRAIN (surfaceType = 2)
            pushQuad(
                x0 - railOff - TERRAIN_WIDTH, y0 - 1.2f, z0,
                x0 - railOff, y0 + 0.05f, z0,
                x1 - railOff, y1 + 0.05f, z1,
                x1 - railOff - TERRAIN_WIDTH, y1 - 1.2f, z1,
                0.15f, 0.98f, 0f,
                0f, z0, 1f, z1,
                2f, 0.90f
            )
            pushQuad(
                x0 + railOff, y0 + 0.05f, z0,
                x0 + railOff + TERRAIN_WIDTH, y0 - 1.2f, z0,
                x1 + railOff + TERRAIN_WIDTH, y1 - 1.2f, z1,
                x1 + railOff, y1 + 0.05f, z1,
                -0.15f, 0.98f, 0f,
                0f, z0, 1f, z1,
                2f, 0.90f
            )

            // 5. ROADSIDE BIOME PROPS (every 3 segments)
            if (seg % 3 == 0) {
                val sideBase = railOff + 3.6f
                val hScale = 5.5f + ((seg * 17) and 7) * 1.4f
                when (propStyle) {
                    1 -> {
                        // Neo Tokyo / Marina Skyscrapers
                        addBoxProp(x0 - sideBase - 5.5f, y0 + hScale * 1.1f, z0, 6.2f, hScale * 2.2f, 3.8f, 4f)
                        addBoxProp(x0 + sideBase + 5.5f, y0 + hScale * 1.2f, z0, 6.2f, hScale * 2.4f, 3.8f, 4f)
                    }
                    3, 4 -> {
                        // Glacier ice spires / Volcanic obsidian pillars
                        addPyramidProp(x0 - sideBase - 2.0f, y0, z0, 2.8f, hScale * 1.45f, 4f)
                        addPyramidProp(x0 + sideBase + 2.0f, y0, z0, 2.8f, hScale * 1.55f, 4f)
                    }
                    2 -> {
                        // Desert canyon mesas
                        addBoxProp(x0 - sideBase - 5.0f, y0 + hScale * 0.55f, z0, 8.0f, hScale * 1.1f, 5.5f, 2f)
                        addBoxProp(x0 + sideBase + 5.0f, y0 + hScale * 0.65f, z0, 8.0f, hScale * 1.3f, 5.5f, 2f)
                    }
                    5 -> {
                        // Championship floodlight towers
                        addBoxProp(x0 - sideBase - 1.2f, y0 + 5.5f, z0, 0.8f, 11f, 0.8f, 3f)
                        addBoxProp(x0 + sideBase + 1.2f, y0 + 5.5f, z0, 0.8f, 11f, 0.8f, 3f)
                        addBoxProp(x0 - sideBase - 0.6f, y0 + 10.6f, z0, 2.2f, 0.9f, 1.4f, 4f)
                        addBoxProp(x0 + sideBase + 0.6f, y0 + 10.6f, z0, 2.2f, 0.9f, 1.4f, 4f)
                    }
                    else -> {
                        // Conical pine / bamboo trees
                        addPyramidProp(x0 - sideBase - 1.4f, y0, z0, 2.2f, hScale * 0.9f, 4f)
                        addPyramidProp(x0 + sideBase + 1.4f, y0, z0, 2.2f, hScale * 0.95f, 4f)
                    }
                }
            }

            // 6. OVERHEAD LIGHT GANTRIES (start, finish, and every 24 segments)
            val isStart = seg == 0
            val isFinish = kotlin.math.abs(z0 - spec.trackLengthMeters) < SEG_STEP_M
            if (isStart || isFinish || seg % 24 == 0) {
                val gw = ROAD_HALF + CURB_WIDTH + 0.8f
                val gh = if (isStart || isFinish) 7.4f else 6.6f
                addBoxProp(x0 - gw, y0 + gh * 0.5f, z0, 0.55f, gh, 0.55f, 3f)
                addBoxProp(x0 + gw, y0 + gh * 0.5f, z0, 0.55f, gh, 0.55f, 3f)
                addBoxProp(x0, y0 + gh, z0, gw * 2.08f, 0.72f, 0.95f, 4f)
            }
        }

        vertexCount = cursor / STRIDE_FLOATS
        buffer.position(0)
        buffer.put(data, 0, cursor)
        buffer.position(0)
    }

    /** Flat studio pedestal with wet reflective deck for Garage 3D showcase. */
    fun buildGarageFloor() {
        cursor = 0
        val r = 24f
        pushQuad(-r, 0f, -r, r, 0f, -r, r, 0f, r, -r, 0f, r, 0f, 1f, 0f, 0f, 0f, 1f, 1f, 0f, 0.95f)
        // Circular light curb border
        val segs = 28
        val ringR = 2.6f
        for (i in 0 until segs) {
            val a0 = (i.toFloat() / segs) * 6.28318f
            val a1 = ((i + 1).toFloat() / segs) * 6.28318f
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            pushQuad(
                c0 * ringR, 0.03f, s0 * ringR,
                c0 * (ringR + 0.26f), 0.03f, s0 * (ringR + 0.26f),
                c1 * (ringR + 0.26f), 0.03f, s1 * (ringR + 0.26f),
                c1 * ringR, 0.03f, s1 * ringR,
                0f, 1f, 0f, 0f, i.toFloat(), 1f, (i + 1).toFloat(), 1f, 1.0f
            )
        }
        vertexCount = cursor / STRIDE_FLOATS
        buffer.position(0)
        buffer.put(data, 0, cursor)
        buffer.position(0)
    }

    private fun pushVert(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float, type: Float, ao: Float
    ) {
        if (cursor + STRIDE_FLOATS > data.size) return
        data[cursor++] = x; data[cursor++] = y; data[cursor++] = z
        data[cursor++] = nx; data[cursor++] = ny; data[cursor++] = nz
        data[cursor++] = u; data[cursor++] = v
        data[cursor++] = type; data[cursor++] = ao
    }

    private fun pushQuad(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float,
        nx: Float, ny: Float, nz: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        type: Float, ao: Float
    ) {
        pushVert(ax, ay, az, nx, ny, nz, u0, v0, type, ao)
        pushVert(bx, by, bz, nx, ny, nz, u1, v0, type, ao)
        pushVert(cx, cy, cz, nx, ny, nz, u1, v1, type, ao)
        pushVert(ax, ay, az, nx, ny, nz, u0, v0, type, ao)
        pushVert(cx, cy, cz, nx, ny, nz, u1, v1, type, ao)
        pushVert(dx, dy, dz, nx, ny, nz, u0, v1, type, ao)
    }

    private fun addBoxProp(cx: Float, cy: Float, cz: Float, w: Float, h: Float, d: Float, type: Float) {
        val hx = w * 0.5f; val hy = h * 0.5f; val hz = d * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        pushQuad(x0,y0,z0, x1,y0,z0, x1,y1,z0, x0,y1,z0, 0f,0f,-1f, 0f,0f,1f,1f, type, 0.85f)
        pushQuad(x1,y0,z1, x0,y0,z1, x0,y1,z1, x1,y1,z1, 0f,0f,1f, 0f,0f,1f,1f, type, 0.85f)
        pushQuad(x1,y0,z0, x1,y0,z1, x1,y1,z1, x1,y1,z0, 1f,0f,0f, 0f,0f,1f,1f, type, 0.80f)
        pushQuad(x0,y0,z1, x0,y0,z0, x0,y1,z0, x0,y1,z1, -1f,0f,0f, 0f,0f,1f,1f, type, 0.80f)
        pushQuad(x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0, 0f,1f,0f, 0f,1f,1f,1f, type, 1.0f)
    }

    private fun addPyramidProp(cx: Float, baseY: Float, cz: Float, r: Float, h: Float, type: Float) {
        val topY = baseY + h
        val p0x = cx - r; val p0z = cz - r
        val p1x = cx + r; val p1z = cz - r
        val p2x = cx + r; val p2z = cz + r
        val p3x = cx - r; val p3z = cz + r
        pushTriProp(p0x, baseY, p0z, p1x, baseY, p1z, cx, topY, cz, 0f, 0.45f, -0.9f, type)
        pushTriProp(p1x, baseY, p1z, p2x, baseY, p2z, cx, topY, cz, 0.9f, 0.45f, 0f, type)
        pushTriProp(p2x, baseY, p2z, p3x, baseY, p3z, cx, topY, cz, 0f, 0.45f, 0.9f, type)
        pushTriProp(p3x, baseY, p3z, p0x, baseY, p0z, cx, topY, cz, -0.9f, 0.45f, 0f, type)
    }

    private fun pushTriProp(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        nx: Float, ny: Float, nz: Float, type: Float
    ) {
        pushVert(ax, ay, az, nx, ny, nz, 0f, 0f, type, 0.65f)
        pushVert(bx, by, bz, nx, ny, nz, 1f, 0f, type, 0.65f)
        pushVert(cx, cy, cz, nx, ny, nz, 0.5f, 1f, type, 1.0f)
    }
}
