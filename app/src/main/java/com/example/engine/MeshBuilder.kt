package com.example.engine

import com.example.game.BikeSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class GlMesh(
    val buffer: FloatBuffer,
    val vertexCount: Int,
    val strideFloats: Int
)

/**
 * Procedural 3D mesh generator for:
 * - Multi-material Clear-Coat Superbike + leaning rider (8 floats/vert: x,y,z, nx,ny,nz, matId, ao)
 * - HDRI Sky Dome sphere (3 floats/vert)
 * - Fullscreen Post-Process quad (2 floats/vert)
 * - Roadside biome props & floodlight gantries (9 floats/vert: x,y,z, nx,ny,nz, u,v, type,ao -> 10 floats)
 */
object MeshBuilder {

    fun toFloatBuffer(data: FloatArray): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data)
        fb.position(0)
        return fb
    }

    fun buildSkyDome(radius: Float = 420f, stacks: Int = 14, slices: Int = 24): GlMesh {
        val verts = ArrayList<Float>(stacks * slices * 18)
        for (i in 0 until stacks) {
            val phi1 = (i.toFloat() / stacks) * PI.toFloat()
            val phi2 = ((i + 1).toFloat() / stacks) * PI.toFloat()
            for (j in 0 until slices) {
                val th1 = (j.toFloat() / slices) * (2f * PI.toFloat())
                val th2 = ((j + 1).toFloat() / slices) * (2f * PI.toFloat())
                val p1 = spherePt(radius, phi1, th1)
                val p2 = spherePt(radius, phi2, th1)
                val p3 = spherePt(radius, phi2, th2)
                val p4 = spherePt(radius, phi1, th2)
                // Winding inward
                pushTri(verts, p1, p4, p3)
                pushTri(verts, p1, p3, p2)
            }
        }
        val arr = verts.toFloatArray()
        return GlMesh(toFloatBuffer(arr), arr.size / 3, 3)
    }

    private fun spherePt(r: Float, phi: Float, th: Float): FloatArray = floatArrayOf(
        r * sin(phi) * cos(th),
        r * cos(phi),
        r * sin(phi) * sin(th)
    )

    private fun pushTri(out: MutableList<Float>, a: FloatArray, b: FloatArray, c: FloatArray) {
        out.add(a[0]); out.add(a[1]); out.add(a[2])
        out.add(b[0]); out.add(b[1]); out.add(b[2])
        out.add(c[0]); out.add(c[1]); out.add(c[2])
    }

    fun buildFullscreenQuad(): GlMesh {
        val data = floatArrayOf(
            -1f, -1f, 1f, -1f, 1f, 1f,
            -1f, -1f, 1f, 1f, -1f, 1f
        )
        return GlMesh(toFloatBuffer(data), 6, 2)
    }

    /**
     * Build a detailed sculpted 3D Superbike + aerodynamic rider.
     * Forward direction is +Z, Up is +Y, Right is +X.
     * Stride: 8 floats (pos.xyz, normal.xyz, matId, ao)
     * matId: 0=rubber, 1=clearcoat paint, 2=accent stripe, 3=metal/alloy, 4=emissive, 5=rider/dark
     */
    fun buildSuperbike(spec: BikeSpec): GlMesh {
        val out = ArrayList<Float>(16000)
        val sx = spec.fairingScaleX
        val sz = spec.fairingScaleZ

        // REAR TIRE (fat racing slick) & ALLOY RIM
        addCylinderX(out, 0f, 0.31f, -0.78f * sz, 0.31f, 0.22f, 18, 0f, 0.68f)
        addCylinderX(out, 0f, 0.31f, -0.78f * sz, 0.19f, 0.23f, 14, 3f, 0.85f)
        addCylinderX(out, 0f, 0.31f, -0.78f * sz, 0.20f, 0.24f, 14, 2f, 0.95f) // rim stripe accent

        // FRONT TIRE & TWIN BRAKE DISCS
        addCylinderX(out, 0f, 0.30f, 0.78f * sz, 0.30f, 0.145f, 18, 0f, 0.72f)
        addCylinderX(out, 0f, 0.30f, 0.78f * sz, 0.18f, 0.16f, 14, 3f, 0.88f)
        addCylinderX(out, 0f, 0.30f, 0.78f * sz, 0.19f, 0.165f, 14, 2f, 0.96f)
        // Twin front brake rotors
        addCylinderX(out, 0.08f, 0.30f, 0.78f * sz, 0.14f, 0.02f, 12, 3f, 0.80f)
        addCylinderX(out, -0.08f, 0.30f, 0.78f * sz, 0.14f, 0.02f, 12, 3f, 0.80f)

        // SWINGARM (brushed aluminum) & REAR SHOCK
        addBox(out, 0.13f, 0.34f, -0.46f * sz, 0.045f, 0.09f, 0.72f * sz, 3f, 0.62f)
        addBox(out, -0.13f, 0.34f, -0.46f * sz, 0.045f, 0.09f, 0.72f * sz, 3f, 0.62f)
        addBox(out, 0f, 0.44f, -0.30f * sz, 0.22f, 0.28f, 0.48f, 5f, 0.45f) // engine block dark AO

        // FRONT FORKS (gold/alloy USD forks)
        addBox(out, 0.105f, 0.54f, 0.64f * sz, 0.042f, 0.56f, 0.055f, 3f, 0.85f)
        addBox(out, -0.105f, 0.54f, 0.64f * sz, 0.042f, 0.56f, 0.055f, 3f, 0.85f)

        // LOWER BELLY PAN & EXHAUST PIPES
        addBox(out, 0f, 0.24f, 0.08f * sz, 0.34f * sx, 0.18f, 0.92f * sz, 1f, 0.52f)
        addCylinderZ(out, 0.18f, 0.38f, -0.68f * sz, 0.052f, 0.54f, 10, 3f, 0.78f)
        addCylinderZ(out, -0.18f, 0.38f, -0.68f * sz, 0.052f, 0.54f, 10, 3f, 0.78f)
        // Glowing exhaust rings
        addCylinderZ(out, 0.18f, 0.38f, -0.95f * sz, 0.042f, 0.04f, 10, 4f, 1.0f)
        addCylinderZ(out, -0.18f, 0.38f, -0.95f * sz, 0.042f, 0.04f, 10, 4f, 1.0f)

        // SCULPTED SIDE FAIRINGS (dual-lobe clear coat!)
        addBox(out, 0f, 0.54f, 0.22f * sz, 0.44f * sx, 0.40f, 0.86f * sz, 1f, 0.86f)
        addBox(out, 0f, 0.55f, 0.22f * sz, 0.46f * sx, 0.08f, 0.78f * sz, 2f, 0.98f) // livery accent stripe

        // AERO NOSE CONE & TWIN LED HEADLIGHTS
        addBox(out, 0f, 0.68f, 0.68f * sz, 0.36f * sx, 0.28f, 0.40f, 1f, 0.95f)
        addBox(out, 0.12f, 0.66f, 0.89f * sz, 0.10f, 0.05f, 0.05f, 4f, 1.0f)
        addBox(out, -0.12f, 0.66f, 0.89f * sz, 0.10f, 0.05f, 0.05f, 4f, 1.0f)

        // TINTED WINDSCREEN & CLIP-ON HANDLEBARS
        addBox(out, 0f, 0.88f, 0.58f * sz, 0.24f, 0.22f, 0.26f, 5f, 0.92f)
        addBox(out, 0f, 0.78f, 0.46f * sz, 0.62f, 0.04f, 0.05f, 3f, 0.90f)

        // MUSCULAR FUEL TANK (high gloss clear coat)
        addBox(out, 0f, 0.78f, 0.08f * sz, 0.36f * sx, 0.24f, 0.54f, 1f, 1.0f)
        addBox(out, 0f, 0.89f, 0.08f * sz, 0.10f, 0.04f, 0.50f, 2f, 1.0f)

        // SEAT & SHARP TAIL COWL WITH BRAKE LIGHT BAR
        addBox(out, 0f, 0.68f, -0.34f * sz, 0.26f, 0.10f, 0.44f, 5f, 0.66f)
        addBox(out, 0f, 0.76f, -0.66f * sz, 0.28f * sx, 0.16f, 0.46f, 1f, 0.94f)
        addBox(out, 0f, 0.80f, -0.70f * sz, 0.29f * sx, 0.04f, 0.34f, 2f, 0.99f)
        // Rear glowing LED tail brake bar
        addBox(out, 0f, 0.76f, -0.90f * sz, 0.22f, 0.06f, 0.05f, 4f, 1.0f)

        // Optional MotoGP rear aero wing + front winglets
        if (spec.hasRearWing) {
            addBox(out, 0f, 0.94f, -0.82f * sz, 0.48f, 0.03f, 0.12f, 2f, 1.0f)
            addBox(out, 0.26f, 0.64f, 0.54f * sz, 0.18f, 0.025f, 0.12f, 2f, 0.98f)
            addBox(out, -0.26f, 0.64f, 0.54f * sz, 0.18f, 0.025f, 0.12f, 2f, 0.98f)
        }

        // ARTICULATED TUCKED RACING RIDER
        // Torso / leather aero hump
        addBox(out, 0f, 1.02f, -0.06f * sz, 0.38f, 0.28f, 0.56f, 5f, 0.92f)
        addBox(out, 0f, 1.15f, -0.18f * sz, 0.22f, 0.12f, 0.36f, 1f, 0.98f) // paint-matched back hump!
        addBox(out, 0f, 1.04f, -0.06f * sz, 0.40f, 0.08f, 0.18f, 2f, 0.96f) // shoulder stripe
        // Legs / knees tucked against tank
        addBox(out, 0.22f, 0.66f, -0.08f * sz, 0.12f, 0.30f, 0.34f, 5f, 0.72f)
        addBox(out, -0.22f, 0.66f, -0.08f * sz, 0.12f, 0.30f, 0.34f, 5f, 0.72f)
        // Knee sliders (accent color)
        addBox(out, 0.28f, 0.58f, 0.06f * sz, 0.05f, 0.10f, 0.12f, 2f, 0.90f)
        addBox(out, -0.28f, 0.58f, 0.06f * sz, 0.05f, 0.10f, 0.12f, 2f, 0.90f)
        // Helmet (glossy clear coat shell + accent stripe)
        addBox(out, 0f, 1.24f, 0.22f * sz, 0.25f, 0.25f, 0.30f, 1f, 1.0f)
        addBox(out, 0f, 1.27f, 0.20f * sz, 0.07f, 0.26f, 0.31f, 2f, 1.0f)
        addBox(out, 0f, 1.22f, 0.37f * sz, 0.20f, 0.09f, 0.04f, 5f, 1.0f) // dark visor

        val arr = out.toFloatArray()
        return GlMesh(toFloatBuffer(arr), arr.size / 8, 8)
    }

    private fun pushVert8(
        out: MutableList<Float>,
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        matId: Float, ao: Float
    ) {
        out.add(x); out.add(y); out.add(z)
        out.add(nx); out.add(ny); out.add(nz)
        out.add(matId); out.add(ao)
    }

    private fun addBox(
        out: MutableList<Float>,
        cx: Float, cy: Float, cz: Float,
        w: Float, h: Float, d: Float,
        matId: Float, ao: Float
    ) {
        val hx = w * 0.5f
        val hy = h * 0.5f
        val hz = d * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        val botAo = ao * 0.72f

        // +Z Front
        quad8(out, x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1, 0f,0f,1f, matId, ao)
        // -Z Back
        quad8(out, x1,y0,z0, x0,y0,z0, x0,y1,z0, x1,y1,z0, 0f,0f,-1f, matId, ao)
        // +X Right
        quad8(out, x1,y0,z1, x1,y0,z0, x1,y1,z0, x1,y1,z1, 1f,0f,0f, matId, ao)
        // -X Left
        quad8(out, x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0, -1f,0f,0f, matId, ao)
        // +Y Top
        quad8(out, x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0, 0f,1f,0f, matId, ao)
        // -Y Bottom
        quad8(out, x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1, 0f,-1f,0f, matId, botAo)
    }

    private fun quad8(
        out: MutableList<Float>,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float,
        nx: Float, ny: Float, nz: Float,
        matId: Float, ao: Float
    ) {
        pushVert8(out, ax, ay, az, nx, ny, nz, matId, ao)
        pushVert8(out, bx, by, bz, nx, ny, nz, matId, ao)
        pushVert8(out, cx, cy, cz, nx, ny, nz, matId, ao)
        pushVert8(out, ax, ay, az, nx, ny, nz, matId, ao)
        pushVert8(out, cx, cy, cz, nx, ny, nz, matId, ao)
        pushVert8(out, dx, dy, dz, nx, ny, nz, matId, ao)
    }

    private fun addCylinderX(
        out: MutableList<Float>,
        cx: Float, cy: Float, cz: Float,
        radius: Float, width: Float, segs: Int,
        matId: Float, ao: Float
    ) {
        val hw = width * 0.5f
        for (i in 0 until segs) {
            val a1 = (i.toFloat() / segs) * (2f * PI.toFloat())
            val a2 = ((i + 1).toFloat() / segs) * (2f * PI.toFloat())
            val c1 = cos(a1); val s1 = sin(a1)
            val c2 = cos(a2); val s2 = sin(a2)
            val y1 = cy + c1 * radius; val z1 = cz + s1 * radius
            val y2 = cy + c2 * radius; val z2 = cz + s2 * radius
            // Tread
            pushVert8(out, cx - hw, y1, z1, 0f, c1, s1, matId, ao)
            pushVert8(out, cx + hw, y1, z1, 0f, c1, s1, matId, ao)
            pushVert8(out, cx + hw, y2, z2, 0f, c2, s2, matId, ao)
            pushVert8(out, cx - hw, y1, z1, 0f, c1, s1, matId, ao)
            pushVert8(out, cx + hw, y2, z2, 0f, c2, s2, matId, ao)
            pushVert8(out, cx - hw, y2, z2, 0f, c2, s2, matId, ao)
            // Caps
            pushVert8(out, cx + hw, cy, cz, 1f, 0f, 0f, matId, ao * 0.8f)
            pushVert8(out, cx + hw, y2, z2, 1f, 0f, 0f, matId, ao * 0.9f)
            pushVert8(out, cx + hw, y1, z1, 1f, 0f, 0f, matId, ao * 0.9f)
            pushVert8(out, cx - hw, cy, cz, -1f, 0f, 0f, matId, ao * 0.8f)
            pushVert8(out, cx - hw, y1, z1, -1f, 0f, 0f, matId, ao * 0.9f)
            pushVert8(out, cx - hw, y2, z2, -1f, 0f, 0f, matId, ao * 0.9f)
        }
    }

    private fun addCylinderZ(
        out: MutableList<Float>,
        cx: Float, cy: Float, cz: Float,
        radius: Float, length: Float, segs: Int,
        matId: Float, ao: Float
    ) {
        val hl = length * 0.5f
        for (i in 0 until segs) {
            val a1 = (i.toFloat() / segs) * (2f * PI.toFloat())
            val a2 = ((i + 1).toFloat() / segs) * (2f * PI.toFloat())
            val c1 = cos(a1); val s1 = sin(a1)
            val c2 = cos(a2); val s2 = sin(a2)
            val x1 = cx + c1 * radius; val y1 = cy + s1 * radius
            val x2 = cx + c2 * radius; val y2 = cy + s2 * radius
            pushVert8(out, x1, y1, cz - hl, c1, s1, 0f, matId, ao)
            pushVert8(out, x1, y1, cz + hl, c1, s1, 0f, matId, ao)
            pushVert8(out, x2, y2, cz + hl, c2, s2, 0f, matId, ao)
            pushVert8(out, x1, y1, cz - hl, c1, s1, 0f, matId, ao)
            pushVert8(out, x2, y2, cz + hl, c2, s2, 0f, matId, ao)
            pushVert8(out, x2, y2, cz - hl, c2, s2, 0f, matId, ao)
        }
    }
}
