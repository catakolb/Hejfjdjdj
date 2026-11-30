package com.example.game.gl

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved 3D triangle mesh (pos3, norm3, uv2 = 8 floats / vertex) for OpenGL ES 2.0.
 */
class GlMesh(vertices: FloatArray) {
    val vertexCount: Int = vertices.size / FLOATS_PER_VERTEX
    private val buffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(vertices)
            position(0)
        }

    fun drawLit(shader: LitShaderProgram) {
        if (vertexCount <= 0) return
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(shader.aPosition)
        GLES20.glVertexAttribPointer(shader.aPosition, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(shader.aNormal)
        GLES20.glVertexAttribPointer(shader.aNormal, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        buffer.position(6)
        GLES20.glEnableVertexAttribArray(shader.aTexCoord)
        GLES20.glVertexAttribPointer(shader.aTexCoord, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    fun drawUnlit(shader: SkyAndEffectShader) {
        if (vertexCount <= 0) return
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(shader.aPosition)
        GLES20.glVertexAttribPointer(shader.aPosition, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        buffer.position(6)
        GLES20.glEnableVertexAttribArray(shader.aTexCoord)
        GLES20.glVertexAttribPointer(shader.aTexCoord, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    companion object {
        const val FLOATS_PER_VERTEX = 8
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

/**
 * Fluent procedural 3D geometry builder for sculpted cars, wheels, buildings, trees, and props.
 */
class MeshBuilder(initialCapacityFloats: Int = 2048) {
    private var data = FloatArray(initialCapacityFloats)
    private var size = 0

    private fun ensure(extra: Int) {
        if (size + extra > data.size) {
            data = data.copyOf(maxOf(data.size * 2, size + extra))
        }
    }

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
        ensure(8)
        data[size++] = x
        data[size++] = y
        data[size++] = z
        data[size++] = nx
        data[size++] = ny
        data[size++] = nz
        data[size++] = u
        data[size++] = v
    }

    fun addTriangle(
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float
    ) {
        val ax = x2 - x1; val ay = y2 - y1; val az = z2 - z1
        val bx = x3 - x1; val by = y3 - y1; val bz = z3 - z1
        var nx = ay * bz - az * by
        var ny = az * bx - ax * bz
        var nz = ax * by - ay * bx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 0.00001f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        addVertex(x1, y1, z1, nx, ny, nz, u1, v1)
        addVertex(x2, y2, z2, nx, ny, nz, u2, v2)
        addVertex(x3, y3, z3, nx, ny, nz, u3, v3)
    }

    /**
     * Adds a quad with CCW winding (v1 -> v2 -> v3 -> v4) facing outward.
     */
    fun addQuad(
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        x4: Float, y4: Float, z4: Float, u4: Float, v4: Float
    ) {
        addTriangle(x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3)
        addTriangle(x1, y1, z1, u1, v1, x3, y3, z3, u3, v3, x4, y4, z4, u4, v4)
    }

    fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
        val x0 = cx - sx * 0.5f; val x1 = cx + sx * 0.5f
        val y0 = cy - sy * 0.5f; val y1 = cy + sy * 0.5f
        val z0 = cz - sz * 0.5f; val z1 = cz + sz * 0.5f

        // +Y Top
        addQuad(x0, y1, z1, 0f, 1f, x1, y1, z1, 1f, 1f, x1, y1, z0, 1f, 0f, x0, y1, z0, 0f, 0f)
        // -Y Bottom
        addQuad(x0, y0, z0, 0f, 0f, x1, y0, z0, 1f, 0f, x1, y0, z1, 1f, 1f, x0, y0, z1, 0f, 1f)
        // +X Front
        addQuad(x1, y0, z1, 0f, 1f, x1, y0, z0, 1f, 1f, x1, y1, z0, 1f, 0f, x1, y1, z1, 0f, 0f)
        // -X Back
        addQuad(x0, y0, z0, 0f, 1f, x0, y0, z1, 1f, 1f, x0, y1, z1, 1f, 0f, x0, y1, z0, 0f, 0f)
        // +Z Right
        addQuad(x0, y0, z1, 0f, 1f, x1, y0, z1, 1f, 1f, x1, y1, z1, 1f, 0f, x0, y1, z1, 0f, 0f)
        // -Z Left
        addQuad(x1, y0, z0, 0f, 1f, x0, y0, z0, 1f, 1f, x0, y1, z0, 1f, 0f, x1, y1, z0, 0f, 0f)
    }

    /**
     * Adds a unit building side-walls mesh (4 faces, no top/bottom) for crisp vertical window UV tiling.
     */
    fun addBoxSideWalls(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
        val x0 = cx - sx * 0.5f; val x1 = cx + sx * 0.5f
        val y0 = cy - sy * 0.5f; val y1 = cy + sy * 0.5f
        val z0 = cz - sz * 0.5f; val z1 = cz + sz * 0.5f

        addQuad(x1, y0, z1, 0f, 1f, x1, y0, z0, 1f, 1f, x1, y1, z0, 1f, 0f, x1, y1, z1, 0f, 0f)
        addQuad(x0, y0, z0, 0f, 1f, x0, y0, z1, 1f, 1f, x0, y1, z1, 1f, 0f, x0, y1, z0, 0f, 0f)
        addQuad(x0, y0, z1, 0f, 1f, x1, y0, z1, 1f, 1f, x1, y1, z1, 1f, 0f, x0, y1, z1, 0f, 0f)
        addQuad(x1, y0, z0, 0f, 1f, x0, y0, z0, 1f, 1f, x0, y1, z0, 1f, 0f, x1, y1, z0, 0f, 0f)
    }

    /**
     * Sculpts a smooth lofted automotive section between cross-section A (at xA) and B (at xB).
     * Each cross-section is a trapezoid (narrower top than bottom for realistic tumblehome!).
     */
    fun addSculptedLoft(
        xA: Float, yBotA: Float, yTopA: Float, halfWBotA: Float, halfWTopA: Float,
        xB: Float, yBotB: Float, yTopB: Float, halfWBotB: Float, halfWTopB: Float,
        capStart: Boolean = false,
        capEnd: Boolean = false
    ) {
        // Ensure xB > xA ordering for consistent outward normals
        val ax = xA; val bx = xB
        // Top surface (normal ~ +Y)
        addQuad(
            ax, yTopA, halfWTopA, 0f, 1f,
            bx, yTopB, halfWTopB, 1f, 1f,
            bx, yTopB, -halfWTopB, 1f, 0f,
            ax, yTopA, -halfWTopA, 0f, 0f
        )
        // Bottom surface (normal ~ -Y)
        addQuad(
            ax, yBotA, -halfWBotA, 0f, 0f,
            bx, yBotB, -halfWBotB, 1f, 0f,
            bx, yBotB, halfWBotB, 1f, 1f,
            ax, yBotA, halfWBotA, 0f, 1f
        )
        // Right side (+Z)
        addQuad(
            ax, yBotA, halfWBotA, 0f, 1f,
            bx, yBotB, halfWBotB, 1f, 1f,
            bx, yTopB, halfWTopB, 1f, 0f,
            ax, yTopA, halfWTopA, 0f, 0f
        )
        // Left side (-Z)
        addQuad(
            bx, yBotB, -halfWBotB, 0f, 1f,
            ax, yBotA, -halfWBotA, 1f, 1f,
            ax, yTopA, -halfWTopA, 1f, 0f,
            bx, yTopB, -halfWTopB, 0f, 0f
        )
        if (capStart) {
            // -X rear cap
            addQuad(
                ax, yBotA, -halfWBotA, 0f, 1f,
                ax, yBotA, halfWBotA, 1f, 1f,
                ax, yTopA, halfWTopA, 1f, 0f,
                ax, yTopA, -halfWTopA, 0f, 0f
            )
        }
        if (capEnd) {
            // +X front cap
            addQuad(
                bx, yBotB, halfWBotB, 0f, 1f,
                bx, yBotB, -halfWBotB, 1f, 1f,
                bx, yTopB, -halfWTopB, 1f, 0f,
                bx, yTopB, halfWTopB, 0f, 0f
            )
        }
    }

    /**
     * Cylinder along Z axis (ideal for realistic 3D car wheels!).
     */
    fun addCylinderZ(
        cx: Float, cy: Float, cz: Float,
        radius: Float, widthZ: Float,
        segments: Int = 16
    ) {
        val z0 = cz - widthZ * 0.5f
        val z1 = cz + widthZ * 0.5f
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val x0 = cx + c0 * radius; val y0 = cy + s0 * radius
            val x1 = cx + c1 * radius; val y1 = cy + s1 * radius

            // Tread quad (outward CCW winding matching radial normals)
            addVertex(x0, y0, z0, c0, s0, 0f, 0f, 0f)
            addVertex(x1, y1, z1, c1, s1, 0f, 1f, 1f)
            addVertex(x0, y0, z1, c0, s0, 0f, 1f, 0f)

            addVertex(x0, y0, z0, c0, s0, 0f, 0f, 0f)
            addVertex(x1, y1, z0, c1, s1, 0f, 0f, 1f)
            addVertex(x1, y1, z1, c1, s1, 0f, 1f, 1f)

            // +Z outer disc cap
            addVertex(cx, cy, z1, 0f, 0f, 1f, 0.5f, 0.5f)
            addVertex(x0, y0, z1, 0f, 0f, 1f, 0.5f + c0 * 0.5f, 0.5f + s0 * 0.5f)
            addVertex(x1, y1, z1, 0f, 0f, 1f, 0.5f + c1 * 0.5f, 0.5f + s1 * 0.5f)

            // -Z inner disc cap
            addVertex(cx, cy, z0, 0f, 0f, -1f, 0.5f, 0.5f)
            addVertex(x1, y1, z0, 0f, 0f, -1f, 0.5f + c1 * 0.5f, 0.5f + s1 * 0.5f)
            addVertex(x0, y0, z0, 0f, 0f, -1f, 0.5f + c0 * 0.5f, 0.5f + s0 * 0.5f)
        }
    }

    /**
     * Vertical cylinder along Y axis (streetlamp poles, tree trunks, exhaust tips).
     */
    fun addCylinderY(
        cx: Float, yBot: Float, yTop: Float, cz: Float,
        rBot: Float, rTop: Float,
        segments: Int = 10
    ) {
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            addQuad(
                cx + c1 * rBot, yBot, cz + s1 * rBot, 1f, 1f,
                cx + c0 * rBot, yBot, cz + s0 * rBot, 0f, 1f,
                cx + c0 * rTop, yTop, cz + s0 * rTop, 0f, 0f,
                cx + c1 * rTop, yTop, cz + s1 * rTop, 1f, 0f
            )
        }
    }

    /**
     * Horizontal flat ground plane quad (+Y up) centered at (0, 0, 0) of size 1x1.
     */
    fun addHorizontalUnitQuad() {
        addQuad(
            -0.5f, 0f, 0.5f, 0f, 1f,
            0.5f, 0f, 0.5f, 1f, 1f,
            0.5f, 0f, -0.5f, 1f, 0f,
            -0.5f, 0f, -0.5f, 0f, 0f
        )
    }

    fun build(): GlMesh = GlMesh(data.copyOf(size))
}
