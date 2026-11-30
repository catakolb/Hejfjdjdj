package com.example.game.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates crisp procedural textures at GL initialization for realistic 3D asphalt roads,
 * crosswalk intersections, concrete sidewalks, illuminated skyscraper facades, brick buildings,
 * industrial cladding, lush park grass, shimmering water, and soft particle glow sprites.
 */
class ProceduralTextures {
    val roadStraight: Int
    val intersection: Int
    val sidewalk: Int
    val facadeGlass: Int
    val facadeBrick: Int
    val facadeIndustrial: Int
    val grass: Int
    val water: Int
    val softGlow: Int

    init {
        roadStraight = uploadBitmap(createRoadStraightBitmap(), repeat = true)
        intersection = uploadBitmap(createIntersectionBitmap(), repeat = false)
        sidewalk = uploadBitmap(createSidewalkBitmap(), repeat = true)
        facadeGlass = uploadBitmap(createGlassTowerFacadeBitmap(), repeat = true)
        facadeBrick = uploadBitmap(createBrickFacadeBitmap(), repeat = true)
        facadeIndustrial = uploadBitmap(createIndustrialFacadeBitmap(), repeat = true)
        grass = uploadBitmap(createGrassBitmap(), repeat = true)
        water = uploadBitmap(createWaterBitmap(), repeat = true)
        softGlow = uploadBitmap(createSoftGlowBitmap(), repeat = false)
    }

    private fun uploadBitmap(bmp: Bitmap, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun createRoadStraightBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(42, 46, 54))

        val rng = Random(11)
        val grain = Paint()
        // Asphalt micro-aggregate grain
        for (i in 0 until 4500) {
            val v = 32 + rng.nextInt(26)
            grain.color = Color.rgb(v, v + 2, v + 6)
            c.drawRect(
                rng.nextInt(sz).toFloat(),
                rng.nextInt(sz).toFloat(),
                (rng.nextInt(sz) + 2).toFloat(),
                (rng.nextInt(sz) + 2).toFloat(),
                grain
            )
        }

        // Subtle darkened wheel tracks along the 4 lanes
        val trackPaint = Paint().apply { color = Color.argb(36, 12, 14, 18) }
        for (laneCenter in floatArrayOf(0.16f, 0.36f, 0.64f, 0.84f)) {
            val x = laneCenter * sz
            c.drawRect(x - 10f, 0f, x + 10f, sz.toFloat(), trackPaint)
        }

        // Curb shoulder edge lines
        val edgePaint = Paint().apply { color = Color.rgb(210, 218, 228) }
        c.drawRect(6f, 0f, 10f, sz.toFloat(), edgePaint)
        c.drawRect(sz - 10f, 0f, sz - 6f, sz.toFloat(), edgePaint)

        // Double yellow centerline (runs vertically along V)
        val yellow = Paint().apply { color = Color.rgb(245, 198, 28) }
        c.drawRect(sz * 0.5f - 6f, 0f, sz * 0.5f - 2f, sz.toFloat(), yellow)
        c.drawRect(sz * 0.5f + 2f, 0f, sz * 0.5f + 6f, sz.toFloat(), yellow)

        // Dashed white lane dividers
        val whiteDash = Paint().apply { color = Color.rgb(228, 234, 242) }
        for (y in 12 until sz step 64) {
            c.drawRect(sz * 0.26f - 2f, y.toFloat(), sz * 0.26f + 2f, (y + 34).toFloat(), whiteDash)
            c.drawRect(sz * 0.74f - 2f, y.toFloat(), sz * 0.74f + 2f, (y + 34).toFloat(), whiteDash)
        }
        return bmp
    }

    private fun createIntersectionBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(40, 44, 52))

        val rng = Random(22)
        val grain = Paint()
        for (i in 0 until 3200) {
            val v = 30 + rng.nextInt(24)
            grain.color = Color.rgb(v, v + 2, v + 5)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 2f, y + 2f, grain)
        }

        // Crisp zebra crosswalks along all 4 borders
        val zebra = Paint().apply { color = Color.rgb(225, 232, 240) }
        val stopBar = Paint().apply { color = Color.rgb(240, 244, 248) }
        for (i in 0 until 7) {
            val p = 30f + i * 31f
            // Top & Bottom crosswalks
            c.drawRect(p, 8f, p + 16f, 34f, zebra)
            c.drawRect(p, sz - 34f, p + 16f, sz - 8f, zebra)
            // Left & Right crosswalks
            c.drawRect(8f, p, 34f, p + 16f, zebra)
            c.drawRect(sz - 34f, p, sz - 8f, p + 16f, zebra)
        }
        // Subtle stop bars
        c.drawRect(24f, 40f, sz * 0.48f, 44f, stopBar)
        c.drawRect(sz * 0.52f, sz - 44f, sz - 24f, sz - 40f, stopBar)
        return bmp
    }

    private fun createSidewalkBitmap(): Bitmap {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(98, 106, 118))

        val rng = Random(33)
        val grit = Paint()
        for (i in 0 until 1200) {
            val v = 86 + rng.nextInt(28)
            grit.color = Color.rgb(v, v + 3, v + 6)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 2f, y + 2f, grit)
        }
        val seam = Paint().apply { color = Color.rgb(66, 73, 84); strokeWidth = 2f }
        for (p in 0 until sz step 32) {
            c.drawLine(p.toFloat(), 0f, p.toFloat(), sz.toFloat(), seam)
            c.drawLine(0f, p.toFloat(), sz.toFloat(), p.toFloat(), seam)
        }
        return bmp
    }

    private fun createGlassTowerFacadeBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(24, 34, 48))

        val rng = Random(44)
        val cols = 8
        val rows = 8
        val cw = sz / cols.toFloat()
        val rh = sz / rows.toFloat()

        // Horizontal concrete/steel floor spandrels
        val beamPaint = Paint().apply { color = Color.rgb(36, 48, 66) }
        for (r in 0 until rows) {
            val y = r * rh
            c.drawRect(0f, y, sz.toFloat(), y + rh * 0.22f, beamPaint)
            for (col in 0 until cols) {
                val x = col * cw
                val roll = rng.nextFloat()
                val winColor = when {
                    roll < 0.24f -> Color.rgb(255, 224, 152) // Warm lit office
                    roll < 0.42f -> Color.rgb(156, 226, 255) // Cool cyan lit office
                    roll < 0.50f -> Color.rgb(255, 194, 120) // Amber interior
                    else -> Color.rgb(44, 68, 96)            // Dark reflective glass
                }
                val wp = Paint().apply { color = winColor }
                c.drawRect(x + 3f, y + rh * 0.26f, x + cw - 3f, y + rh - 3f, wp)

                // Subtle diagonal glass highlight on dark windows
                if (roll >= 0.50f) {
                    val refl = Paint().apply { color = Color.argb(48, 148, 210, 255); strokeWidth = 2f }
                    c.drawLine(x + 5f, y + rh - 5f, x + cw - 5f, y + rh * 0.30f, refl)
                }
            }
        }
        return bmp
    }

    private fun createBrickFacadeBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(96, 74, 64))

        val rng = Random(55)
        val brick = Paint()
        for (i in 0 until 800) {
            val r = 82 + rng.nextInt(32)
            val g = 62 + rng.nextInt(24)
            val b = 52 + rng.nextInt(20)
            brick.color = Color.rgb(r, g, b)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 8f, y + 4f, brick)
        }

        val cols = 6
        val rows = 6
        val cw = sz / cols.toFloat()
        val rh = sz / rows.toFloat()
        val ledge = Paint().apply { color = Color.rgb(72, 60, 56) }
        val frame = Paint().apply { color = Color.rgb(48, 42, 40) }
        for (r in 0 until rows) {
            val y = r * rh
            c.drawRect(0f, y, sz.toFloat(), y + 5f, ledge)
            for (col in 0 until cols) {
                val x = col * cw
                c.drawRect(x + 6f, y + 10f, x + cw - 6f, y + rh - 6f, frame)
                val lit = rng.nextFloat() < 0.45f
                val wp = Paint().apply {
                    color = if (lit) Color.rgb(255, 214, 134) else Color.rgb(34, 46, 62)
                }
                c.drawRect(x + 9f, y + 13f, x + cw - 9f, y + rh - 9f, wp)
            }
        }
        return bmp
    }

    private fun createIndustrialFacadeBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(62, 70, 82))

        // Vertical corrugated metal ribs
        val ribDark = Paint().apply { color = Color.rgb(48, 54, 64) }
        val ribLight = Paint().apply { color = Color.rgb(78, 88, 100) }
        for (x in 0 until sz step 16) {
            c.drawRect(x.toFloat(), 0f, (x + 5).toFloat(), sz.toFloat(), ribDark)
            c.drawRect((x + 6).toFloat(), 0f, (x + 9).toFloat(), sz.toFloat(), ribLight)
        }

        // Upper clerestory industrial windows
        val winLit = Paint().apply { color = Color.rgb(255, 206, 128) }
        val winOff = Paint().apply { color = Color.rgb(32, 44, 58) }
        for (col in 0 until 4) {
            val x = col * 64f
            c.drawRect(x + 8f, 24f, x + 56f, 60f, if (col % 2 == 0) winLit else winOff)
            c.drawRect(x + 8f, 148f, x + 56f, 184f, if (col % 2 == 1) winLit else winOff)
        }
        // Horizontal safety stripe
        val stripe = Paint().apply { color = Color.rgb(214, 128, 36) }
        c.drawRect(0f, sz - 18f, sz.toFloat(), sz - 10f, stripe)
        return bmp
    }

    private fun createGrassBitmap(): Bitmap {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(34, 98, 54))
        val rng = Random(66)
        val p = Paint()
        for (i in 0 until 1800) {
            p.color = Color.rgb(24 + rng.nextInt(26), 82 + rng.nextInt(44), 38 + rng.nextInt(24))
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 3f, y + 3f, p)
        }
        return bmp
    }

    private fun createWaterBitmap(): Bitmap {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply {
            shader = LinearGradient(
                0f, 0f, sz.toFloat(), sz.toFloat(),
                Color.rgb(12, 74, 118), Color.rgb(18, 122, 174), Shader.TileMode.MIRROR
            )
        }
        c.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), p)
        val ripple = Paint().apply { color = Color.argb(65, 165, 228, 255); strokeWidth = 2f }
        for (y in 8 until sz step 22) {
            c.drawLine(10f, y.toFloat(), 54f, (y + 3).toFloat(), ripple)
            c.drawLine(72f, (y + 10).toFloat(), 118f, (y + 8).toFloat(), ripple)
        }
        return bmp
    }

    private fun createSoftGlowBitmap(): Bitmap {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply {
            shader = RadialGradient(
                sz * 0.5f, sz * 0.5f, sz * 0.5f,
                intArrayOf(Color.argb(255, 255, 255, 255), Color.argb(110, 255, 255, 255), Color.argb(0, 255, 255, 255)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(sz * 0.5f, sz * 0.5f, sz * 0.5f, p)
        return bmp
    }
}
