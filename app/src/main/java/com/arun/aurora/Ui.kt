package com.arun.aurora

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.Collections
import java.util.concurrent.Executors

object Ui {
    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    // Soft glass tile: vertical sheen, thin top light, accent ring when focused
    fun tileBg(ctx: Context, accent: Int, focused: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(ctx, 18).toFloat()
        if (focused) {
            colors = intArrayOf(alpha(accent, 0x3A), alpha(accent, 0x14))
            orientation = GradientDrawable.Orientation.BOTTOM_TOP
            setStroke(dp(ctx, 2), alpha(accent, 0xDD))
        } else {
            colors = intArrayOf(if (Palette.light(ctx)) 0xE6FFFFFF.toInt() else 0x1FFFFFFF, if (Palette.light(ctx)) 0xB3FFFFFF.toInt() else 0x12FFFFFF)
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            setStroke(dp(ctx, 1), if (Palette.light(ctx)) 0x1F000000 else 0x22FFFFFF)
        }
    }

    // Category pill: filled with a soft accent gradient when selected
    fun pillBg(ctx: Context, accent: Int, selected: Boolean, focused: Boolean): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(ctx, 22).toFloat()
        when {
            focused -> {
                colors = intArrayOf(alpha(accent, 0x66), alpha(accent, 0x2E))
                setStroke(dp(ctx, 2), alpha(accent, 0xFF))
            }
            selected -> {
                colors = intArrayOf(alpha(accent, 0x40), alpha(accent, 0x1A))
                setStroke(dp(ctx, 1), alpha(accent, 0x88))
            }
            else -> {
                colors = intArrayOf(if (Palette.light(ctx)) 0xCCFFFFFF.toInt() else 0x1AFFFFFF, if (Palette.light(ctx)) 0x99FFFFFF.toInt() else 0x0DFFFFFF)
                setStroke(dp(ctx, 1), if (Palette.light(ctx)) 0x1A000000 else 0x1AFFFFFF)
            }
        }
    }

    fun roundBg(ctx: Context, radius: Int, color: Int, strokeColor: Int = 0, strokeWidth: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(ctx, radius).toFloat()
            setColor(color)
            if (strokeWidth > 0) setStroke(dp(ctx, strokeWidth), strokeColor)
        }

    fun alpha(color: Int, a: Int): Int = (color and 0x00FFFFFF) or ((a.coerceIn(0, 255)) shl 24)

    fun button(ctx: Context, label: String, accent: Int, onClick: () -> Unit): TextView = TextView(ctx).apply {
        text = Lang.t(ctx, label)
        setTextColor(Palette.text(ctx))
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
        isFocusable = true
        isClickable = true
        background = tileBg(ctx, accent, false)
        setOnClickListener { onClick() }
        setOnFocusChangeListener { v, f ->
            v.background = tileBg(ctx, accent, f)
            v.animate().cancel()
            v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f)
                .setDuration(if (f) 140 else 110).start()
        }
    }

    fun cardBg(ctx: Context, color: Int = 0, radius: Int = 22): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(ctx, radius).toFloat()
        colors = intArrayOf(if (color == 0) Palette.card(ctx) else color, if (color == 0) Palette.cardLow(ctx) else color)
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
        setStroke(dp(ctx, 1), if (Palette.light(ctx)) 0x22000000 else 0x26FFFFFF)
    }

    fun openSettings(ctx: Context, action: String) {
        try {
            ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            try { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { }
        }
    }
}

// App icons and TV banners are decoded once, off the UI thread, and reused.
class IconResult(val drawable: Drawable, val banner: Boolean)

object Icons {
    private val cache = LruCache<String, IconResult>(60)
    private val io = Executors.newFixedThreadPool(2) { r -> Thread(r, "kpm-icons").apply { priority = Thread.MIN_PRIORITY } }
    private val busy = Collections.synchronizedSet(HashSet<String>())
    private val main = Handler(Looper.getMainLooper())

    fun cached(key: String): IconResult? = cache.get(key)

    fun load(ctx: Context, key: String, comp: ComponentName?, allowBanner: Boolean, ready: (IconResult) -> Unit) {
        cached(key)?.let { ready(it); return }
        if (!busy.add(key)) return
        val app = ctx.applicationContext
        io.execute {
            var res: IconResult? = null
            if (comp != null) {
                val pm = app.packageManager
                var banner: Drawable? = null
                if (allowBanner) banner = try { pm.getActivityBanner(comp) } catch (_: Throwable) { null }
                if (banner != null) {
                    res = IconResult(banner, true)
                } else {
                    val icon = try { pm.getActivityIcon(comp) } catch (_: Throwable) { null }
                    if (icon != null) res = IconResult(icon, false)
                }
            }
            busy.remove(key)
            val r = res
            if (r != null) {
                cache.put(key, r)
                main.post { try { ready(r) } catch (_: Throwable) { } }
            }
        }
    }
}

// Soft accent light behind the focused tile
class GlowDrawable(private var accent: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun setAccent(c: Int) { accent = c; invalidateSelf() }
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        p.shader = RadialGradient(b.exactCenterX(), b.exactCenterY(), b.width() * 0.62f,
            intArrayOf(Ui.alpha(accent, 0x66), Ui.alpha(accent, 0x22), Ui.alpha(accent, 0x00)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), b.width() * 0.62f, p)
        p.shader = null
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { p.colorFilter = colorFilter }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Colored badge with a big letter, used for built-in tiles (games, themes)
class BadgeDrawable(private val letter: String, private val c1: Int, private val c2: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        p.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        r.set(b)
        canvas.drawRoundRect(r, b.height() * 0.16f, b.height() * 0.16f, p)
        p.shader = null
        p.color = 0x33FFFFFF
        canvas.drawRect(b.left + b.width() * 0.08f, b.top + b.height() * 0.04f,
            b.right - b.width() * 0.08f, b.top + b.height() * 0.1f, p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = b.height() * 0.5f
        p.isFakeBoldText = true
        canvas.drawText(letter, b.exactCenterX(), b.exactCenterY() + p.textSize * 0.34f, p)
        p.isFakeBoldText = false
    }
    override fun setAlpha(alpha: Int) { }
    override fun setColorFilter(colorFilter: ColorFilter?) { }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

// Software brightness dimmer + warm "reading mode" tint drawn above every KPM TV screen
object Overlay {
    fun apply(a: Activity) {
        val content = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        fun layer(tag: String, color: Int): View {
            var v: View? = content.findViewWithTag<View>(tag)
            if (v == null) {
                v = View(a)
                v.tag = tag
                v.isFocusable = false
                v.isClickable = false
                v.setBackgroundColor(color)
                v.elevation = 2000f
                content.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            return v
        }
        layer("kpm_dim", Color.BLACK).alpha = ((100 - Prefs.brightness(a)) / 100f).coerceIn(0f, 0.7f)
        layer("kpm_warm", 0xFFFF9A3C.toInt()).alpha = if (Prefs.reading(a)) 0.16f else 0f
    }
}
