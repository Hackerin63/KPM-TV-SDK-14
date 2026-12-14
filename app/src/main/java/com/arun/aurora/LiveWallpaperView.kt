package com.arun.aurora

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Realistic, depth-layered wallpaper scenes.
// Static art (sky, silhouettes, stars, vignette, grain) is baked into one bitmap, so each
// frame only paints a few moving layers. A frame budget drops the rate on slow TV chips.
class LiveWallpaperView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    var animated = true
        set(v) {
            if (field == v) return
            field = v
            last = 0L
            cost = 0f
            invalidate()
        }

    // -1 .. 1 : small camera shift used when the focus moves across the menu
    var parallax = 0f
        set(v) {
            field = v.coerceIn(-1f, 1f)
            if (!animated) invalidate()
        }

    private var theme = Theme.SNOW
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val rect2 = RectF()
    private val rnd = Random(29)
    private val dens = resources.displayMetrics.density
    private val addMode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val clamp = Shader.TileMode.CLAMP

    private var layer: Bitmap? = null    // baked static scene
    private var photo: Bitmap? = null
    private var last = 0L
    private var tm = 0f
    private var cost = 0f
    private var frames = 0

    // shared drifting motes (snow, dust, embers, bokeh, fireflies)
    private val moteN = 120
    private val mx = FloatArray(moteN)
    private val my = FloatArray(moteN)
    private val mr = FloatArray(moteN)
    private val mv = FloatArray(moteN)
    private val mph = FloatArray(moteN)

    // twinkling stars (the rest of the stars are baked into the layer)
    private val twN = 28
    private val twx = FloatArray(twN)
    private val twy = FloatArray(twN)
    private val twr = FloatArray(twN)
    private val twp = FloatArray(twN)

    // city windows that flicker on and off
    private val winN = 18
    private val wx = FloatArray(winN)
    private val wy = FloatArray(winN)
    private val wp = FloatArray(winN)

    // ocean sun path glitter
    private val glintN = 44
    private val gx = FloatArray(glintN)
    private val gy = FloatArray(glintN)
    private val gp = FloatArray(glintN)

    private var shT = -1f
    private var shX = 0f
    private var shY = 0f
    private var shNext = 4f

    private val skyGradients = HashMap<Theme, IntArray>()

    fun setTheme(t: Theme) {
        theme = t
        if (t == Theme.PHOTO) loadPhoto()
        layer?.recycle()
        layer = null
        last = 0L
        resetMotes()
        invalidate()
    }

    fun setAnimatedFlag(v: Boolean) { animated = v }

    private fun loadPhoto() {
        val f: File = WallpaperStore.file(context)
        photo = if (f.exists()) {
            val o = BitmapFactory.Options().apply { inSampleSize = 1; inPreferredConfig = Bitmap.Config.RGB_565 }
            try { BitmapFactory.decodeFile(f.path, o) } catch (_: Throwable) { null }
        } else null
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        layer?.recycle()
        layer = null
        resetMotes()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) invalidate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) invalidate()
    }

    // ------------------------------------------------------------------ state
    private fun resetMotes() {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        for (i in 0 until moteN) {
            mx[i] = rnd.nextFloat() * w
            my[i] = rnd.nextFloat() * h
            when (theme) {
                Theme.SNOW -> {
                    mr[i] = (0.8f + rnd.nextFloat() * 2.4f) * dens
                    mv[i] = (18f + mr[i] * 9f) * dens
                    mph[i] = rnd.nextFloat() * 6.28f
                }
                Theme.DESERT -> {
                    mr[i] = (0.7f + rnd.nextFloat() * 1.3f) * dens
                    mv[i] = (8f + rnd.nextFloat() * 18f) * dens
                    mph[i] = rnd.nextFloat() * 6.28f
                }
                Theme.GARDEN -> {
                    mr[i] = (10f + rnd.nextFloat() * 26f) * dens
                    mv[i] = (2f + rnd.nextFloat() * 5f) * dens
                    mph[i] = rnd.nextFloat() * 6.28f
                }
                Theme.FOREST -> {
                    mr[i] = (0.9f + rnd.nextFloat() * 1.6f) * dens
                    mv[i] = (3f + rnd.nextFloat() * 7f) * dens
                    mph[i] = rnd.nextFloat() * 6.28f
                }
                else -> {
                    mr[i] = (0.9f + rnd.nextFloat() * 1.8f) * dens
                    mv[i] = (6f + rnd.nextFloat() * 16f) * dens
                    mph[i] = rnd.nextFloat() * 6.28f
                }
            }
        }
        for (i in 0 until twN) {
            twx[i] = rnd.nextFloat() * w
            twy[i] = rnd.nextFloat() * h * 0.62f
            twr[i] = (0.7f + rnd.nextFloat() * 1.5f) * dens
            twp[i] = rnd.nextFloat() * 6.28f
        }
        for (i in 0 until glintN) {
            gx[i] = w * (0.5f + (rnd.nextFloat() - 0.5f) * 0.42f)
            gy[i] = h * (0.55f + 0.42f * (i / glintN.toFloat())) + rnd.nextFloat() * 4f * dens
            gp[i] = rnd.nextFloat() * 6.28f
        }
    }

    // ------------------------------------------------------------------ baked scene
    private fun buildScene() {
        val w = width; val h = height
        if (w <= 0 || h <= 0) return
        val s = 0.8f
        val lw = max(4, (w * s).toInt())
        val lh = max(4, (h * s).toInt())
        val bmp = try { Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { null } ?: return
        val c = Canvas(bmp)
        c.scale(lw / w.toFloat(), lh / h.toFloat())
        backdrop(c, w.toFloat(), h.toFloat())
        vignette(c, w.toFloat(), h.toFloat())
        layer?.recycle()
        layer = bmp
    }

    private fun backdrop(c: Canvas, w: Float, h: Float) {
        when (theme) {
            Theme.AURORA -> nightSky(c, w, h)
            Theme.SNOW -> snowScene(c, w, h)
            Theme.GARDEN -> gardenScene(c, w, h)
            Theme.CITY -> cityScene(c, w, h)
            Theme.OCEAN -> oceanScene(c, w, h)
            Theme.FOREST -> forestScene(c, w, h)
            Theme.AURORA_BOREALIS -> auroraScene(c, w, h)
            Theme.DESERT -> desertScene(c, w, h)
            Theme.SPACE -> spaceScene(c, w, h)
            Theme.PHOTO -> photoScene(c, w, h)
        }
    }



    private fun glowAt(c: Canvas, cx: Float, cy: Float, r: Float, inner: Int, outer: Int) {
        solid.style = Paint.Style.FILL
        solid.shader = RadialGradient(cx, cy, r, inner, outer, clamp)
        c.drawCircle(cx, cy, r, solid)
        solid.shader = null
    }

    private fun soft(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, inner: Int, outer: Int) {
        c.save()
        c.translate(cx, cy)
        c.scale(rx / ry.coerceAtLeast(1f), 1f)
        solid.style = Paint.Style.FILL
        solid.shader = RadialGradient(0f, 0f, ry, inner, outer, clamp)
        c.drawCircle(0f, 0f, ry, solid)
        solid.shader = null
        c.restore()
    }

    private fun stars(c: Canvas, w: Float, h: Float, count: Int, maxY: Float, bright: Float) {
        solid.style = Paint.Style.FILL
        for (i in 0 until count) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * maxY
            val r = (0.5f + rnd.nextFloat() * 1.5f) * dens
            val a = (0.18f + rnd.nextFloat() * 0.8f) * bright
            solid.color = Color.argb((a * 255f).toInt().coerceIn(0, 255),
                (225 + (rnd.nextFloat() * 30f).toInt()).coerceAtMost(255), 235, 255)
            c.drawCircle(x, y, r, solid)
        }
    }

    private fun pine(c: Canvas, x: Float, baseY: Float, hgt: Float, col: Int) {
        if (hgt < 4f) return
        val wd = hgt * 0.34f
        path.reset()
        path.moveTo(x, baseY - hgt)
        path.lineTo(x + wd * 0.52f, baseY - hgt * 0.44f)
        path.lineTo(x + wd * 0.26f, baseY - hgt * 0.44f)
        path.lineTo(x + wd * 0.66f, baseY - hgt * 0.16f)
        path.lineTo(x + wd * 0.34f, baseY - hgt * 0.16f)
        path.lineTo(x + wd * 0.8f, baseY)
        path.lineTo(x - wd * 0.8f, baseY)
        path.lineTo(x - wd * 0.34f, baseY - hgt * 0.16f)
        path.lineTo(x - wd * 0.66f, baseY - hgt * 0.16f)
        path.lineTo(x - wd * 0.26f, baseY - hgt * 0.44f)
        path.lineTo(x - wd * 0.52f, baseY - hgt * 0.44f)
        path.close()
        solid.style = Paint.Style.FILL
        solid.color = col
        c.drawPath(path, solid)
    }

    private fun ridge(c: Canvas, w: Float, base: Float, amp: Float, seed: Float, col: Int, steps: Int = 26) {
        solid.style = Paint.Style.FILL
        solid.color = col
        path.reset()
        path.moveTo(0f, w * 0f + 0f)
        path.lineTo(0f, base)
        for (i in 0..steps) {
            val x = w * i / steps.toFloat()
            val y = base + sin(x * 0.0016f + seed) * amp + sin(x * 0.0041f + seed * 2.1f) * amp * 0.45f
            path.lineTo(x, y)
        }
        path.lineTo(w, base)
        path.lineTo(w, w + 4000f)
        path.lineTo(0f, w + 4000f)
        path.close()
        c.drawPath(path, solid)
    }

    private fun dune(c: Canvas, w: Float, h: Float, base: Float, amp: Float, seed: Float, top: Int, bottom: Int) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, base - amp, 0f, h, top, bottom, clamp)
        path.reset()
        path.moveTo(0f, base)
        path.cubicTo(w * 0.18f, base - amp * 1.5f, w * 0.34f, base + amp * 0.5f, w * 0.55f, base - amp * 0.6f)
        path.cubicTo(w * 0.72f, base - amp * 1.4f, w * 0.86f, base + amp * 0.3f, w, base - amp * 0.5f)
        path.lineTo(w, h); path.lineTo(0f, h); path.close()
        c.drawPath(path, solid)
        solid.shader = null
    }

    private fun vignette(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = RadialGradient(w * 0.5f, h * 0.42f, max(w, h) * 0.78f,
            intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()), floatArrayOf(0f, 0.52f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null

        // fine film grain keeps large gradients from looking flat
        val n = (w * h / 2400f).toInt().coerceIn(300, 2400)
        solid.style = Paint.Style.FILL
        val g = 1.6f * dens
        for (i in 0 until n) {
            solid.color = if (i % 2 == 0) 0x0FFFFFFF else 0x0C000000
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            c.drawRect(x, y, x + g, y + g, solid)
        }
    }

    // ------------------------------------------------------------------ scenes
    private fun nightSky(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0xFF04060F.toInt(), 0xFF0B1130.toInt(), 0xFF1A1F4A.toInt()),
            floatArrayOf(0f, 0.55f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null

        // milky way
        soft(c, w * 0.35f, h * 0.22f, w * 0.9f, h * 0.16f, 0x2A9FB6FF, 0x009FB6FF)
        soft(c, w * 0.62f, h * 0.14f, w * 0.6f, h * 0.12f, 0x227C8CFF, 0x007C8CFF)
        stars(c, w, h, 220, h * 0.68f, 1f)

        // moon
        glowAt(c, w * 0.83f, h * 0.19f, h * 0.3f, 0x66CFE3FF.toInt(), 0x00CFE3FF)
        glowAt(c, w * 0.83f, h * 0.19f, h * 0.11f, 0x55FFFFFF, 0x00FFFFFF)
        solid.style = Paint.Style.FILL
        solid.color = 0xFFF3F7FF.toInt()
        c.drawCircle(w * 0.83f, h * 0.19f, h * 0.048f, solid)
        solid.color = 0x1A2B3A66
        c.drawCircle(w * 0.83f - h * 0.012f, h * 0.19f - h * 0.01f, h * 0.011f, solid)
        c.drawCircle(w * 0.83f + h * 0.014f, h * 0.19f + h * 0.012f, h * 0.007f, solid)

        ridge(c, w, h * 0.92f, h * 0.03f, 1.2f, 0xE6050817.toInt())
        pine(c, w * 0.06f, h * 1.01f, h * 0.30f, 0xFF03060E.toInt())
        pine(c, w * 0.14f, h * 1.02f, h * 0.22f, 0xFF04070F.toInt())
        pine(c, w * 0.94f, h * 1.02f, h * 0.26f, 0xFF03060E.toInt())
    }

    private fun snowScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0xFF071226.toInt(), 0xFF16375F.toInt(), 0xFF3E6E9E.toInt()),
            floatArrayOf(0f, 0.5f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null
        soft(c, w * 0.7f, h * 0.16f, w * 0.55f, h * 0.22f, 0x44CFE6FF, 0x00CFE6FF)
        stars(c, w, h, 90, h * 0.45f, 0.75f)
        // distant peaks
        ridge(c, w, h * 0.62f, h * 0.06f, 0.4f, 0xCC8FB0D6.toInt())
        ridge(c, w, h * 0.74f, h * 0.05f, 2.6f, 0xFF0D2144.toInt())
        // snow banks
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, h * 0.78f, 0f, h,
            intArrayOf(0xFF9FBDE0.toInt(), 0xFF21395C.toInt()), null, clamp)
        path.reset()
        path.moveTo(0f, h * 0.86f)
        path.cubicTo(w * 0.25f, h * 0.78f, w * 0.55f, h * 0.92f, w, h * 0.83f)
        path.lineTo(w, h); path.lineTo(0f, h); path.close()
        c.drawPath(path, solid)
        solid.shader = null
        pine(c, w * 0.11f, h * 0.99f, h * 0.26f, 0xFF061426.toInt())
        pine(c, w * 0.19f, h * 1.0f, h * 0.17f, 0xFF0A1B2E.toInt())
        pine(c, w * 0.89f, h * 1.0f, h * 0.22f, 0xFF071628.toInt())
    }

    private fun gardenScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h * 0.62f,
            intArrayOf(0xFF241A44.toInt(), 0xFF6A3C6E.toInt(), 0xFFE08B6B.toInt(), 0xFFF5C58B.toInt()),
            floatArrayOf(0f, 0.42f, 0.85f, 1f), clamp)
        c.drawRect(0f, 0f, w, h * 0.62f, solid)
        solid.shader = LinearGradient(0f, h * 0.62f, 0f, h,
            intArrayOf(0xFF2A2438.toInt(), 0xFF100F1C.toInt()), null, clamp)
        c.drawRect(0f, h * 0.62f, w, h, solid)
        solid.shader = null

        // low sun behind the horizon
        glowAt(c, w * 0.74f, h * 0.63f, h * 0.36f, 0x88FFC98A.toInt(), 0x00FFC98A)
        solid.style = Paint.Style.FILL
        solid.color = 0x99FFE7BF.toInt()
        c.drawCircle(w * 0.74f, h * 0.625f, h * 0.028f, solid)

        // hills with depth fog
        ridge(c, w, h * 0.70f, h * 0.02f, 0.8f, 0xAA3D2F55.toInt())
        soft(c, w * 0.5f, h * 0.72f, w * 1.1f, h * 0.06f, 0x33E8A87C, 0x00E8A87C)
        ridge(c, w, h * 0.78f, h * 0.018f, 3.1f, 0xDD241E38.toInt())
        ridge(c, w, h * 0.86f, h * 0.015f, 5.4f, 0xFF14101F.toInt())

        // silhouette stems and grass blades
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        line.color = 0xFF0D0A16.toInt()
        for (i in 0 until 90) {
            val x = rnd.nextFloat() * w
            val bh = (14f + rnd.nextFloat() * 40f) * dens
            line.strokeWidth = (1f + rnd.nextFloat() * 1.4f) * dens
            c.drawLine(x, h * 0.9f, x + (rnd.nextFloat() - 0.5f) * 12f * dens, h * 0.9f - bh, line)
        }
        for (i in 0 until 7) {
            val x = w * (0.06f + 0.88f * rnd.nextFloat())
            val stemH = h * (0.10f + rnd.nextFloat() * 0.10f)
            val topY = h * 0.9f - stemH
            line.strokeWidth = 2f * dens
            path.reset()
            path.moveTo(x, h * 0.92f)
            path.quadTo(x + 10f * dens, (h * 0.92f + topY) / 2f, x + 4f * dens, topY)
            c.drawLine(x, h * 0.92f, x + 4f * dens, topY, line)
            // flower head: soft oval petals, no cartoon star shape
            solid.style = Paint.Style.FILL
            solid.color = 0xFF0E0B18.toInt()
            rect.set(x + 4f * dens - 7f * dens, topY - 9f * dens, x + 4f * dens + 7f * dens, topY + 5f * dens)
            c.drawOval(rect, solid)
        }
    }

    private fun cityScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h * 0.8f,
            intArrayOf(0xFF090A1C.toInt(), 0xFF24224A.toInt(), 0xFF6B4560.toInt(), 0xFFC9784F.toInt()),
            floatArrayOf(0f, 0.42f, 0.72f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null
        stars(c, w, h, 70, h * 0.32f, 0.6f)
        soft(c, w * 0.5f, h * 0.66f, w * 0.85f, h * 0.14f, 0x66FF9A5A, 0x00FF9A5A)

        // far skyline
        var x = -20f
        val farBase = h * 0.78f
        while (x < w) {
            val bw = (26f + rnd.nextFloat() * 54f) * dens
            val bh = (0.10f + rnd.nextFloat() * 0.20f) * h
            solid.color = 0xFF1B1A33.toInt()
            c.drawRect(x, farBase - bh, x + bw, h, solid)
            x += bw + 6f * dens
        }
        // near skyline with windows
        x = -30f
        val base = h * 0.9f
        while (x < w) {
            val bw = (44f + rnd.nextFloat() * 80f) * dens
            val bh = (0.12f + rnd.nextFloat() * 0.30f) * h
            val top = base - bh
            solid.color = 0xFF08070F.toInt()
            c.drawRect(x, top, x + bw, h, solid)
            // antenna
            if (rnd.nextFloat() < 0.28f) {
                val ax = x + bw * 0.5f
                solid.color = 0xFF08070F.toInt()
                c.drawRect(ax - 1.4f * dens, top - h * 0.05f, ax + 1.4f * dens, top, solid)
            }
            val cols = (bw / (12f * dens)).toInt().coerceIn(1, 8)
            val rows = (bh / (14f * dens)).toInt().coerceIn(1, 16)
            for (r in 0 until rows) {
                for (k in 0 until cols) {
                    if (rnd.nextFloat() > 0.42f) continue
                    val wxv = x + (k + 0.3f) * (bw / cols)
                    val wyv = top + (r + 0.35f) * (bh / rows)
                    val warm = rnd.nextFloat() < 0.72f
                    solid.color = if (warm) 0xCCFFC777.toInt() else 0xBBBFE6FF.toInt()
                    c.drawRect(wxv, wyv, wxv + 3.4f * dens, wyv + 4.4f * dens, solid)
                }
            }
            x += bw + 8f * dens
        }
    }

    private fun oceanScene(c: Canvas, w: Float, h: Float) {
        val horizon = h * 0.55f
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, horizon,
            intArrayOf(0xFF141A3C.toInt(), 0xFF4C3C72.toInt(), 0xFFDE7268.toInt(), 0xFFF7B06A.toInt()),
            floatArrayOf(0f, 0.42f, 0.8f, 1f), clamp)
        c.drawRect(0f, 0f, w, horizon, solid)
        solid.shader = LinearGradient(0f, horizon, 0f, h,
            intArrayOf(0xFF17233F.toInt(), 0xFF081020.toInt()), null, clamp)
        c.drawRect(0f, horizon, w, h, solid)
        solid.shader = null

        // sun and its glow
        glowAt(c, w * 0.5f, horizon - h * 0.02f, h * 0.34f, 0xAAFFC07A.toInt(), 0x00FFC07A)
        solid.style = Paint.Style.FILL
        solid.color = 0xFFFFE0B0.toInt()
        c.drawCircle(w * 0.5f, horizon - h * 0.02f, h * 0.035f, solid)

        // thin clouds
        for (i in 0 until 6) {
            val cy = h * (0.1f + rnd.nextFloat() * 0.3f)
            val cx = rnd.nextFloat() * w
            soft(c, cx, cy, w * (0.12f + rnd.nextFloat() * 0.2f), h * (0.008f + rnd.nextFloat() * 0.012f),
                0x33FFD9B8, 0x00FFD9B8)
        }

        // baked reflection column and wave lines
        solid.style = Paint.Style.FILL
        rect2.set(w * 0.5f - w * 0.06f, horizon, w * 0.5f + w * 0.06f, h)
        solid.shader = LinearGradient(w * 0.5f, horizon, w * 0.5f, h,
            intArrayOf(0x55FFC98A, 0x11FFC98A, 0x00FFC98A), floatArrayOf(0f, 0.5f, 1f), clamp)
        c.drawRect(rect2, solid)
        solid.shader = null
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val y = horizon + (h - horizon) * (i / 60f) * (i / 60f)
            val lw = (w * 0.02f + (i / 60f) * w * 0.22f) * (0.4f + rnd.nextFloat())
            val lx = w * 0.5f + (rnd.nextFloat() - 0.5f) * w * 0.5f
            line.strokeWidth = (0.8f + i / 60f * 1.6f) * dens
            line.color = Color.argb((20 + i).coerceAtMost(70), 220, 235, 255)
            c.drawLine(lx - lw / 2f, y, lx + lw / 2f, y, line)
        }
    }

    private fun forestScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0xFF08161A.toInt(), 0xFF143028.toInt(), 0xFF2A4A3A.toInt()),
            floatArrayOf(0f, 0.5f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null

        // light shafts from the upper left
        solid.style = Paint.Style.FILL
        for (i in 0 until 4) {
            val ox = w * (0.05f + 0.12f * i)
            path.reset()
            path.moveTo(ox, -h * 0.1f)
            path.lineTo(ox + w * 0.1f, -h * 0.1f)
            path.lineTo(ox + w * 0.36f, h)
            path.lineTo(ox + w * 0.12f, h)
            path.close()
            solid.shader = LinearGradient(0f, 0f, 0f, h, 0x22DFF3C8, 0x00DFF3C8, clamp)
            c.drawPath(path, solid)
        }
        solid.shader = null
        soft(c, w * 0.72f, h * 0.2f, w * 0.5f, h * 0.3f, 0x33BEE3A8, 0x00BEE3A8)

        // three tree layers, farther = lighter
        for (layerIndex in 0 until 3) {
            val baseY = h * (0.74f + 0.09f * layerIndex)
            val col = when (layerIndex) { 0 -> 0xFF3E6455.toInt(); 1 -> 0xFF1F3A31.toInt(); else -> 0xFF0B1915.toInt() }
            var x = -20f
            while (x < w) {
                val th = h * (0.10f + rnd.nextFloat() * 0.14f) * (1f + layerIndex * 0.25f)
                pine(c, x, baseY + rnd.nextFloat() * h * 0.02f, th, col)
                x += (18f + rnd.nextFloat() * 40f) * dens
            }
            // ground fog band between layers
            solid.shader = LinearGradient(0f, baseY - h * 0.04f, 0f, baseY + h * 0.03f,
                0x00000000, 0x33CFE7D6, clamp)
            c.drawRect(0f, baseY - h * 0.04f, w, baseY + h * 0.03f, solid)
            solid.shader = null
        }
    }

    private fun auroraScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0xFF020610.toInt(), 0xFF071528.toInt(), 0xFF0C2436.toInt()),
            floatArrayOf(0f, 0.6f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null

        stars(c, w, h, 210, h * 0.72f, 0.95f)
        soft(c, w * 0.3f, h * 0.2f, w * 1.1f, h * 0.14f, 0x2A8FA6FF, 0x008FA6FF)

        // a soft band of light near the horizon plus the mountain line
        glowAt(c, w * 0.5f, h * 0.66f, h * 0.3f, 0x3343E0A0, 0x0043E0A0)
        ridge(c, w, h * 0.87f, h * 0.05f, 2.2f, 0xFF04101A.toInt())
        ridge(c, w, h * 0.94f, h * 0.035f, 4.8f, 0xFF020A12.toInt())

        // snow patches on the ridge
        solid.style = Paint.Style.FILL
        for (i in 0 until 26) {
            val x = rnd.nextFloat() * w
            val y = h * (0.86f + rnd.nextFloat() * 0.06f)
            solid.color = 0x2AD7ECFF
            rect.set(x, y, x + (6f + rnd.nextFloat() * 22f) * dens, y + 2.5f * dens)
            c.drawOval(rect, solid)
        }
    }

    private fun desertScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h * 0.7f,
            intArrayOf(0xFF2B1A33.toInt(), 0xFF8A4A45.toInt(), 0xFFE6995C.toInt(), 0xFFF8D9A0.toInt()),
            floatArrayOf(0f, 0.4f, 0.78f, 1f), clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null
        glowAt(c, w * 0.34f, h * 0.52f, h * 0.26f, 0x99FFD79A.toInt(), 0x00FFD79A)
        solid.style = Paint.Style.FILL
        solid.color = 0xFFFFF0C9.toInt()
        c.drawCircle(w * 0.34f, h * 0.52f, h * 0.026f, solid)

        dune(c, w, h, h * 0.66f, h * 0.07f, 1f, 0xFFB77A50.toInt(), 0xFF8A5438.toInt())
        dune(c, w, h, h * 0.78f, h * 0.05f, 2f, 0xFF9A6242.toInt(), 0xFF5E3423.toInt())
        dune(c, w, h, h * 0.9f, h * 0.04f, 3f, 0xFF6E4029.toInt(), 0xFF2A150E.toInt())
        soft(c, w * 0.55f, h * 0.72f, w * 0.7f, h * 0.08f, 0x33FFD9A0, 0x00FFD9A0)
    }

    private fun spaceScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0xFF01020A.toInt(), 0xFF050A1E.toInt(), 0xFF0A0B22.toInt()), null, clamp)
        c.drawRect(0f, 0f, w, h, solid)
        solid.shader = null

        // nebula clouds
        soft(c, w * 0.28f, h * 0.32f, w * 0.55f, h * 0.32f, 0x335A3CC8, 0x005A3CC8)
        soft(c, w * 0.62f, h * 0.5f, w * 0.45f, h * 0.3f, 0x2A0FA6C0, 0x000FA6C0)
        soft(c, w * 0.5f, h * 0.18f, w * 0.7f, h * 0.2f, 0x22703CD8, 0x00703CD8)
        stars(c, w, h, 320, h * 0.95f, 1f)

        // planet edge at the bottom right with a rim light
        solid.style = Paint.Style.FILL
        solid.shader = RadialGradient(w * 0.88f, h * 1.06f, h * 0.46f,
            intArrayOf(0xFF1B2340.toInt(), 0xFF05070F.toInt()), null, clamp)
        c.drawCircle(w * 0.88f, h * 1.06f, h * 0.42f, solid)
        solid.shader = null
        line.style = Paint.Style.STROKE
        line.strokeWidth = 2f * dens
        line.color = 0x88B49CFF.toInt()
        c.drawArc(RectF(w * 0.88f - h * 0.42f, h * 1.06f - h * 0.42f,
            w * 0.88f + h * 0.42f, h * 1.06f + h * 0.42f), 168f, 96f, false, line)
        glowAt(c, w * 0.62f, h * 0.78f, h * 0.22f, 0x33A98CFF, 0x00A98CFF)
    }

    private fun photoScene(c: Canvas, w: Float, h: Float) {
        solid.style = Paint.Style.FILL
        solid.color = 0xFF05070E.toInt()
        c.drawRect(0f, 0f, w, h, solid)
        val b = photo
        if (b != null) {
            val sc = max(w / b.width, h / b.height) * 1.06f
            val dw = b.width * sc
            val dh = b.height * sc
            rect2.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
            c.drawBitmap(b, null, rect2, paint)
        }
        solid.style = Paint.Style.FILL
        solid.color = 0x55203352
        c.drawRect(0f, 0f, w, h, solid)
    }

    // ------------------------------------------------------------------ animated layers
    private fun ribbon(c: Canvas, w: Float, h: Float, t: Float, phase: Float, hue: IntArray, yBase: Float, amp: Float) {
        path.reset()
        val steps = 22
        path.moveTo(-w * 0.1f, yBase + sin(t * 0.5f + phase) * amp * 0.5f)
        for (i in 0..steps) {
            val x = -w * 0.1f + (w * 1.2f) * i / steps.toFloat()
            val y = yBase
                + sin(x * 0.0028f + t * 0.6f + phase) * amp
                + sin(x * 0.0071f - t * 0.9f + phase * 1.7f) * amp * 0.4f
            path.lineTo(x, y)
        }
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.BUTT
        line.strokeWidth = h * 0.075f
        line.shader = LinearGradient(0f, yBase - amp * 1.4f, 0f, yBase + amp * 1.4f,
            hue, floatArrayOf(0f, 0.55f, 1f), clamp)
        line.xfermode = addMode
        c.drawPath(path, line)
        line.xfermode = null
        line.shader = null
    }

    private fun animatedLayer(c: Canvas, w: Float, h: Float, dt: Float) {
        val t = tm
        when (theme) {
            Theme.AURORA -> {
                for (i in 0 until twN) {
                    twinkle(c, twx[i], twy[i], twr[i], twp[i], t)
                }
                shNext -= dt
                if (shT < 0f && shNext <= 0f) {
                    shT = 0f
                    shX = w * (0.05f + 0.62f * rnd.nextFloat())
                    shY = h * (0.03f + 0.16f * rnd.nextFloat())
                    shNext = 5f + rnd.nextFloat() * 7f
                }
                if (shT >= 0f) {
                    shT += dt
                    val hx = shX + shT * 780f * dens
                    val hy = shY + shT * 360f * dens
                    val a = (1f - shT / 1.1f).coerceIn(0f, 1f)
                    line.style = Paint.Style.STROKE
                    line.strokeCap = Paint.Cap.ROUND
                    line.strokeWidth = 2.2f * dens
                    line.color = Color.argb((a * 230).toInt(), 255, 255, 255)
                    c.drawLine(hx - 150f * dens, hy - 70f * dens, hx, hy, line)
                    line.strokeWidth = 4f * dens
                    line.color = Color.argb((a * 60).toInt(), 200, 220, 255)
                    c.drawLine(hx - 150f * dens, hy - 70f * dens, hx, hy, line)
                    if (shT > 1.1f) shT = -1f
                }
            }
            Theme.SNOW -> {
                // three depth layers of falling snow
                solid.style = Paint.Style.FILL
                for (i in 0 until moteN) {
                    my[i] += mv[i] * dt
                    mx[i] += sin(t * 0.7f + mph[i]) * mr[i] * 6f * dt + 6f * dens * dt
                    if (my[i] > h + 8f) { my[i] = -8f; mx[i] = rnd.nextFloat() * w }
                    if (mx[i] > w + 8f) mx[i] = -8f else if (mx[i] < -8f) mx[i] = w + 8f
                    val depth = (mr[i] / (3.2f * dens)).coerceIn(0.2f, 1f)
                    solid.color = Color.argb((90 + 150 * depth).toInt().coerceAtMost(240), 245, 250, 255)
                    c.drawCircle(mx[i], my[i], mr[i], solid)
                }
                glowAt(c, w * 0.7f, h * 0.16f, h * 0.26f, 0x1ECFE6FF, 0x00CFE6FF)
            }
            Theme.GARDEN -> {
                // lens bokeh drifting over the dusk garden
                for (i in 0 until moteN) {
                    mx[i] += mv[i] * dt
                    my[i] += sin(t * 0.5f + mph[i]) * 3f * dt - mv[i] * 0.12f * dt
                    if (mx[i] > w + mr[i]) mx[i] = -mr[i]
                    if (my[i] < -mr[i]) my[i] = h * 0.7f
                    val a = (0.28f + 0.22f * abs(sin(t * 0.6f + mph[i])))
                    soft(c, mx[i], my[i], mr[i], mr[i],
                        Color.argb((a * 210).toInt(), 255, 214, 168), 0x00FFD6A8)
                }
                soft(c, w * 0.74f, h * 0.625f, h * 0.30f, h * 0.10f, 0x33FFD9A0, 0x00FFD9A0)
            }
            Theme.CITY -> {
                // blinking beacons and a few windows switching on and off
                solid.style = Paint.Style.FILL
                for (i in 0 until winN) {
                    val a = (0.35f + 0.65f * abs(sin(t * 0.5f + wp[i]))).coerceIn(0f, 1f)
                    solid.color = Color.argb((a * 255).toInt(), 255, 196, 120)
                    c.drawRect(wx[i], wy[i], wx[i] + 3.4f * dens, wy[i] + 4.4f * dens, solid)
                }
                val beacon = (t * 0.9f) % 1f
                val ba = if (beacon < 0.5f) 1f - beacon * 2f else 0f
                if (ba > 0.02f) {
                    glowAt(c, w * 0.14f, h * 0.52f, 22f * dens, Color.argb((ba * 190).toInt(), 255, 90, 80), 0x00FF5A50)
                    glowAt(c, w * 0.78f, h * 0.44f, 20f * dens, Color.argb((ba * 150).toInt(), 255, 90, 80), 0x00FF5A50)
                }
                soft(c, w * 0.5f, h * 0.66f, w * 0.8f, h * 0.10f,
                    Color.argb((14 + 8 * sin(t * 0.6f)).toInt().coerceIn(4, 26), 255, 150, 90), 0x00FF9660)
            }
            Theme.OCEAN -> {
                line.style = Paint.Style.STROKE
                line.strokeCap = Paint.Cap.ROUND
                line.xfermode = addMode
                for (i in 0 until glintN) {
                    if (i % 3 != frames % 3) continue
                    val p = (i / glintN.toFloat())
                    val a = 0.15f + 0.55f * abs(sin(t * 0.9f + gp[i]))
                    val lw = (4f + 26f * p) * dens * (0.5f + 0.5f * abs(sin(t * 1.3f + gp[i] * 2f)))
                    line.strokeWidth = (0.9f + p * 1.6f) * dens
                    line.color = Color.argb((a * 110).toInt().coerceIn(0, 110), 255, 220, 170)
                    c.drawLine(gx[i] - lw, gy[i], gx[i] + lw, gy[i], line)
                }
                line.xfermode = null
            }
            Theme.FOREST -> {
                // drifting mist and fireflies
                for (i in 0 until 4) {
                    val cx = ((t * (6f + i * 3f) + i * w * 0.4f) % (w * 1.4f)) - w * 0.2f
                    soft(c, cx, h * (0.62f + i * 0.06f), w * 0.34f, h * 0.035f,
                        Color.argb(28 + i * 4, 214, 240, 226), 0x00D6F0E2)
                }
                for (i in 0 until 26) {
                    val cx = mx[i] + sin(t * 0.5f + mph[i]) * 20f * dens
                    val cy = my[i] * 0.8f + cos(t * 0.4f + mph[i] * 1.3f) * 14f * dens
                    val a = 0.25f + 0.75f * abs(sin(t * 1.1f + mph[i]))
                    glowAt(c, cx, cy, mr[i] * 5f, Color.argb((a * 200).toInt(), 226, 255, 170), 0x00E2FFAA)
                }
            }
            Theme.AURORA_BOREALIS -> {
                val green = intArrayOf(0x0000FF9E, 0xAA33FFB4.toInt(), 0x00B4FFE4)
                val violet = intArrayOf(0x00245BFF, 0x99467BFF.toInt(), 0x00A88CFF)
                val pink = intArrayOf(0x00FF5AA0, 0x66FF7AB6, 0x00FFC0E0)
                ribbon(c, w, h, t, 0f, green, h * 0.34f, h * 0.05f)
                ribbon(c, w, h, t * 1.15f, 2.1f, violet, h * 0.42f, h * 0.07f)
                ribbon(c, w, h, t * 0.85f, 4.4f, pink, h * 0.30f, h * 0.04f)
                ribbon(c, w, h, t * 1.3f, 1.2f, green, h * 0.50f, h * 0.05f)
                for (i in 0 until twN) twinkle(c, twx[i], twy[i], twr[i], twp[i], t)
            }
            Theme.DESERT -> {
                // heat shimmer bands
                for (i in 0 until 5) {
                    val y = h * (0.58f + i * 0.05f) + sin(t * 1.4f + i) * 4f * dens
                    soft(c, w * 0.5f, y, w * 0.6f, h * 0.012f,
                        Color.argb(12 + i, 255, 226, 176), 0x00FFE2B0)
                }
                solid.style = Paint.Style.FILL
                for (i in 0 until moteN) {
                    mx[i] += mv[i] * dt
                    my[i] -= mv[i] * 0.3f * dt
                    if (mx[i] > w + 6f) { mx[i] = -6f; my[i] = rnd.nextFloat() * h * 0.8f }
                    if (my[i] < -6f) my[i] = h * 0.8f
                    val a = 0.12f + 0.3f * abs(sin(t * 0.8f + mph[i]))
                    solid.color = Color.argb((a * 255).toInt(), 255, 232, 190)
                    c.drawCircle(mx[i], my[i], mr[i], solid)
                }
            }
            Theme.SPACE -> {
                for (i in 0 until twN) twinkle(c, twx[i], twy[i], twr[i], twp[i], t)
                soft(c, w * 0.28f, h * 0.32f, w * 0.5f, h * 0.3f,
                    Color.argb((10 + 6 * sin(t * 0.3f)).toInt(), 120, 90, 255), 0x005A3CC8)
                // slow orbiting dust
                solid.style = Paint.Style.FILL
                for (i in 0 until 30) {
                    val r = h * (0.30f + 0.30f * (i / 30f))
                    val a = t * 0.09f + i * 0.42f
                    val x = w * 0.88f + cos(a) * r * 1.15f
                    val y = h * 1.06f + sin(a) * r * 0.55f
                    if (y < 0f) continue
                    solid.color = Color.argb(60, 190, 175, 255)
                    c.drawCircle(x, y, 1.1f * dens, solid)
                }
                shNext -= dt
                if (shT < 0f && shNext <= 0f) {
                    shT = 0f
                    shX = w * rnd.nextFloat()
                    shY = h * 0.1f * rnd.nextFloat()
                    shNext = 9f + rnd.nextFloat() * 8f
                }
                if (shT >= 0f) {
                    shT += dt
                    val hx = shX + shT * 620f * dens
                    val hy = shY + shT * 260f * dens
                    val a = (1f - shT / 1.4f).coerceIn(0f, 1f)
                    line.style = Paint.Style.STROKE
                    line.strokeCap = Paint.Cap.ROUND
                    line.strokeWidth = 1.8f * dens
                    line.color = Color.argb((a * 220).toInt(), 255, 255, 255)
                    c.drawLine(hx - 120f * dens, hy - 50f * dens, hx, hy, line)
                    if (shT > 1.4f) shT = -1f
                }
            }
            Theme.PHOTO -> {
                // slow Ken Burns zoom on the user photo
                val b = photo ?: return
                val z = 1.03f + 0.05f * sin(t * 0.08f)
                val sc = max(w / b.width, h / b.height) * z
                val dw = b.width * sc
                val dh = b.height * sc
                val ox = sin(t * 0.05f) * w * 0.01f
                val oy = cos(t * 0.06f) * h * 0.008f
                rect2.set((w - dw) / 2f + ox, (h - dh) / 2f + oy, (w + dw) / 2f + ox, (h + dh) / 2f + oy)
                c.drawBitmap(b, null, rect2, paint)
                p_color(0x33203352)
                c.drawRect(0f, 0f, w, h, solid)
            }
        }
    }

    private fun p_color(c: Int) { solid.style = Paint.Style.FILL; solid.color = c }

    private fun twinkle(c: Canvas, x: Float, y: Float, r: Float, phase: Float, t: Float) {
        val a = 0.25f + 0.75f * abs(sin(t * 1.2f + phase))
        solid.style = Paint.Style.FILL
        solid.xfermode = addMode
        solid.color = Color.argb((a * 120).toInt(), 210, 226, 255)
        c.drawCircle(x, y, r * 2.6f, solid)
        solid.color = Color.argb((a * 255).toInt(), 255, 255, 255)
        c.drawCircle(x, y, r, solid)
        solid.xfermode = null
    }

    // ------------------------------------------------------------------ frame loop
    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (layer == null) buildScene()

        val now = System.nanoTime()
        var dt = if (last == 0L) 0.041f else ((now - last) / 1e9f).toFloat().coerceIn(0f, 0.1f)
        last = now
        if (!animated) dt = 0f
        tm += dt
        frames = (frames + 1) and 0xFFFF

        val t0 = System.nanoTime()
        val shift = parallax * w * 0.014f
        c.save()
        c.translate(-shift, 0f)
        val b = layer
        if (b != null) {
            rect.set(-24f * dens, 0f, w + 24f * dens, h)
            paint.alpha = 255
            c.drawBitmap(b, null, rect, paint)
        }
        animatedLayer(c, w, h, dt)
        c.restore()

        if (animated) {
            val spent = (System.nanoTime() - t0) / 1_000_000f
            cost = if (cost == 0f) spent else cost * 0.85f + spent * 0.15f
            val delay = when {
                cost > 26f -> 100L
                cost > 16f -> 66L
                else -> 41L
            }
            postInvalidateDelayed(delay)
        }
    }
}
