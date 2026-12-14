package com.arun.aurora

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin

// Two-page open book with a page-turn animation (page folds over the spine)
class BookView(ctx: Context) : View(ctx) {
    var source: PageSource? = null
    var paper: Int = 0xFFFDFBF5.toInt()
    var onError: ((String) -> Unit)? = null
    var onSpreadChanged: ((Int) -> Unit)? = null
    var spread = 0
    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    private val res = 2
    private val zoomLevels = floatArrayOf(1f, 1.25f, 1.5f, 2f, 2.5f)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private val cache = LruCache<Int, Bitmap>(7)
    private val exec = Executors.newSingleThreadExecutor()
    private val pending = HashSet<Int>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private val src8 = FloatArray(8)
    private val dst8 = FloatArray(8)
    private val rect = RectF()
    private val path = Path()
    private var pw = 0
    private var ph = 0
    private var ready = false
    private var gen = 0
    private var animating = false
    private var animA = 0
    private var animT = 0f
    private var anim: ValueAnimator? = null
    private var leftShadow: Shader? = null
    private var rightShadow: Shader? = null

    private fun maxPanX() = max0f((2f * pw * zoom - width) / 2f)
    private fun maxPanY() = max0f((ph * zoom - height) / 2f)
    private fun max0f(v: Float) = if (v < 0f) 0f else v

    fun zoomBy(dir: Int) {
        var i = zoomLevels.indexOfFirst { it >= zoom - 0.01f }
        if (i < 0) i = 0
        i = (i + dir).coerceIn(0, zoomLevels.size - 1)
        zoom = zoomLevels[i]
        panX = panX.coerceIn(-maxPanX(), maxPanX()); panY = panY.coerceIn(-maxPanY(), maxPanY())
        invalidate()
    }

    fun resetZoom() { zoom = 1f; panX = 0f; panY = 0f; invalidate() }

    // returns false when already at the edge in that direction
    fun pan(dx: Int, dy: Int): Boolean {
        val step = 90f
        val nx = (panX - dx * step).coerceIn(-maxPanX(), maxPanX())
        val ny = (panY - dy * step).coerceIn(-maxPanY(), maxPanY())
        val moved = nx != panX || ny != panY
        panX = nx; panY = ny
        if (moved) invalidate()
        return moved
    }

    fun totalSpreads(): Int = ((source?.pageCount() ?: 0) + 1) / 2

    fun openSource(s: PageSource, startSpread: Int) {
        source = s
        spread = startSpread
        ready = false
        startPrepare()
    }

    private fun startPrepare() {
        val s = source ?: return
        if (pw == 0) return
        val g = ++gen
        val w = pw * res; val h = ph * res
        s.scale = res.toFloat()
        exec.execute {
            try {
                s.prepare(w, h)
                post {
                    if (g == gen) {
                        ready = true
                        spread = spread.coerceIn(0, max0(totalSpreads() - 1))
                        cache.evictAll(); pending.clear()
                        prefetch(); invalidate()
                        onSpreadChanged?.invoke(spread)
                    }
                }
            } catch (e: Exception) {
                post { onError?.invoke(e.message ?: "Cannot open this file") }
            }
        }
    }

    private fun max0(v: Int) = if (v < 0) 0 else v

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        var hh = (h * 0.9f).toInt()
        var ww = (hh * 0.72f).toInt()
        if (ww * 2 > w * 0.96f) { ww = (w * 0.48f).toInt(); hh = (ww / 0.72f).toInt() }
        pw = ww; ph = hh
        val cx = w / 2f
        leftShadow = LinearGradient(cx - pw * 0.1f, 0f, cx, 0f, 0x00000000, 0x66000000, Shader.TileMode.CLAMP)
        rightShadow = LinearGradient(cx, 0f, cx + pw * 0.1f, 0f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP)
        if (source != null) { cache.evictAll(); pending.clear(); ready = false; startPrepare() }
    }

    fun changeTextSize(delta: Int) {
        val s = source ?: return
        if (!s.resizable) return
        val ratio = if (totalSpreads() > 0) spread / totalSpreads().toFloat() else 0f
        ready = false; invalidate()
        val g = ++gen
        exec.execute {
            s.changeTextSize(delta)
            try { s.prepare(pw * res, ph * res) } catch (_: Exception) {}
            post {
                if (g == gen) {
                    ready = true
                    spread = (ratio * totalSpreads()).toInt().coerceIn(0, max0(totalSpreads() - 1))
                    cache.evictAll(); pending.clear(); prefetch(); invalidate()
                    onSpreadChanged?.invoke(spread)
                }
            }
        }
    }

    private fun page(i: Int): Bitmap? {
        val s = source ?: return null
        if (!ready || i < 0 || i >= s.pageCount()) return null
        val b = cache.get(i)
        if (b != null) return b
        if (pending.add(i)) {
            val g = gen
            val w = pw * res; val h = ph * res
            exec.execute {
                try {
                    val bmp = s.render(i, w, h)
                    post { if (g == gen) { cache.put(i, bmp); pending.remove(i); invalidate() } }
                } catch (e: Exception) { post { pending.remove(i) } }
            }
        }
        return null
    }

    private fun prefetch() { for (i in 2 * spread - 2..2 * spread + 5) page(i) }

    fun turn(dir: Int) {
        val total = totalSpreads()
        if (animating || !ready || total == 0) return
        val target = spread + dir
        if (target < 0 || target >= total) return
        animating = true
        animA = if (dir > 0) spread else spread - 1
        prefetch()
        val va = ValueAnimator.ofFloat(0f, 1f)
        va.duration = 560
        va.interpolator = AccelerateDecelerateInterpolator()
        va.addUpdateListener {
            val f = it.animatedValue as Float
            animT = if (dir > 0) f else 1f - f
            invalidate()
        }
        va.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: Animator) {
                spread = target; animating = false; anim = null
                prefetch(); invalidate(); onSpreadChanged?.invoke(spread)
            }
        })
        anim = va
        va.start()
    }

    private fun drawPageAt(c: Canvas, idx: Int, left: Float, top: Float) {
        val s = source ?: return
        if (idx < 0 || idx >= s.pageCount()) return
        p.style = Paint.Style.FILL; p.shader = null; p.color = paper
        c.drawRect(left, top, left + pw, top + ph, p)
        val b = page(idx)
        if (b != null) { rect.set(left, top, left + pw, top + ph); c.drawBitmap(b, null, rect, bmpPaint) }
    }

    private fun quad(c: Canvas, idx: Int, x0: Float, y0: Float, x1: Float, y1: Float,
                     x2: Float, y2: Float, x3: Float, y3: Float, shade: Float) {
        val b = page(idx)
        path.reset()
        path.moveTo(x0, y0); path.lineTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close()
        p.style = Paint.Style.FILL; p.shader = null; p.color = paper
        c.drawPath(path, p)
        if (b != null) {
            src8[0] = 0f; src8[1] = 0f; src8[2] = b.width.toFloat(); src8[3] = 0f
            src8[4] = b.width.toFloat(); src8[5] = b.height.toFloat(); src8[6] = 0f; src8[7] = b.height.toFloat()
            dst8[0] = x0; dst8[1] = y0; dst8[2] = x1; dst8[3] = y1; dst8[4] = x2; dst8[5] = y2; dst8[6] = x3; dst8[7] = y3
            m.setPolyToPoly(src8, 0, dst8, 0, 4)
            c.drawBitmap(b, m, bmpPaint)
        }
        p.color = Color.argb((shade * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
        c.drawPath(path, p)
    }

    private fun drawFlip(c: Canvas, a: Int, t: Float, cx: Float, top: Float) {
        drawPageAt(c, 2 * a, cx - pw, top)
        drawPageAt(c, 2 * a + 3, cx, top)
        val th = t * Math.PI.toFloat()
        val cs = cos(th); val sn = sin(th)
        val lift = ph * 0.05f * sn
        val shade = 0.35f * sn
        if (cs >= 0f) {
            val w1 = pw * cs
            if (w1 > 2f) quad(c, 2 * a + 1, cx, top, cx + w1, top + lift, cx + w1, top + ph - lift, cx, top + ph, shade)
        } else {
            val w2 = pw * -cs
            if (w2 > 2f) quad(c, 2 * a + 2, cx - w2, top + lift, cx, top, cx, top + ph, cx - w2, top + ph - lift, shade)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF15110E.toInt())
        val s = source
        if (s == null || !ready) {
            p.shader = null; p.style = Paint.Style.FILL; p.color = 0xFFB8C2DD.toInt(); p.textSize = 30f
            p.textAlign = Paint.Align.CENTER
            c.drawText("Opening book...", width / 2f, height / 2f, p)
            return
        }
        val cx = width / 2f
        val top = (height - ph) / 2f
        c.save()
        c.translate(width / 2f + panX, height / 2f + panY)
        c.scale(zoom, zoom)
        c.translate(-width / 2f, -height / 2f)
        p.style = Paint.Style.FILL; p.shader = null; p.color = 0xFF3A2A1E.toInt()
        rect.set(cx - pw - 12f, top - 8f, cx + pw + 12f, top + ph + 8f)
        c.drawRoundRect(rect, 14f, 14f, p)
        if (animating) {
            drawFlip(c, animA, animT, cx, top)
        } else {
            drawPageAt(c, 2 * spread, cx - pw, top)
            drawPageAt(c, 2 * spread + 1, cx, top)
        }
        p.shader = leftShadow; rect.set(cx - pw * 0.1f, top, cx, top + ph); c.drawRect(rect, p)
        p.shader = rightShadow; rect.set(cx, top, cx + pw * 0.1f, top + ph); c.drawRect(rect, p)
        p.shader = null
        c.restore()
        val total = s.pageCount()
        val a = 2 * spread + 1; val b = minOf(2 * spread + 2, total)
        var label = if (a == b) "$a / $total" else "$a-$b / $total"
        if (zoom > 1.01f) label += "    Zoom ${(zoom * 100).toInt()}%"
        p.textSize = 22f; p.textAlign = Paint.Align.CENTER
        val tw = p.measureText(label)
        p.color = 0x88000000.toInt()
        rect.set(cx - tw / 2f - 20f, height - 46f, cx + tw / 2f + 20f, height - 12f)
        c.drawRoundRect(rect, 17f, 17f, p)
        p.color = Color.WHITE
        c.drawText(label, cx, height - 22f, p)
    }

    fun release() { anim?.cancel(); exec.shutdownNow(); source?.close() }
}
