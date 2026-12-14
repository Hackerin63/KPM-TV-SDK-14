package com.arun.aurora

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

// On-screen mouse pointer drawn above the WebView (moved with the remote's D-pad)
class CursorView(ctx: Context) : View(ctx) {
    var cx = 0f
    var cy = 0f
    var shown = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    init { isFocusable = false; isClickable = false }

    override fun onDraw(c: Canvas) {
        if (!shown) return
        val d = resources.displayMetrics.density
        path.reset()
        path.moveTo(cx, cy)
        path.lineTo(cx, cy + 22 * d); path.lineTo(cx + 6 * d, cy + 17 * d); path.lineTo(cx + 11 * d, cy + 28 * d)
        path.lineTo(cx + 15 * d, cy + 26 * d); path.lineTo(cx + 10 * d, cy + 16 * d); path.lineTo(cx + 17 * d, cy + 16 * d)
        path.close()
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.BLACK; c.drawPath(path, p)
    }
}

class BrowserActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var urlBox: EditText
    private lateinit var bmBtn: TextView
    private lateinit var mouseBtn: TextView
    private lateinit var cursor: CursorView
    private var acc = 0xFF6EA8FF.toInt()
    private var mouse = true
    private var okDown = false
    private var longFired = false
    private var pendingDownload: String? = null
    private val longRun = Runnable { if (okDown) { longFired = true; longPressAtCursor() } }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        acc = ThemeManager.current(this).accent
        mouse = Prefs.mouse(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.bg(this@BrowserActivity))
        }
        fun row(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@BrowserActivity, 16), Ui.dp(this@BrowserActivity, 4),
                Ui.dp(this@BrowserActivity, 16), Ui.dp(this@BrowserActivity, 4))
        }
        fun btn(label: String, onClick: () -> Unit) = Ui.button(this, label, acc, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = Ui.dp(this@BrowserActivity, 8) }
        }

        urlBox = EditText(this).apply {
            hint = "Search Google or type a website"
            setHintTextColor((Palette.text(this@BrowserActivity) and 0x00FFFFFF) or 0x88000000.toInt())
            setTextColor(Palette.text(this@BrowserActivity))
            textSize = 15f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(Ui.dp(this@BrowserActivity, 18), Ui.dp(this@BrowserActivity, 10),
                Ui.dp(this@BrowserActivity, 18), Ui.dp(this@BrowserActivity, 10))
            background = GradientDrawable().apply {
                cornerRadius = Ui.dp(this@BrowserActivity, 22).toFloat()
                setColor(Palette.tile(this@BrowserActivity, false))
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = Ui.dp(this@BrowserActivity, 8) }
            setOnEditorActionListener { _, actionId, ev ->
                if (actionId == EditorInfo.IME_ACTION_GO || (ev != null && ev.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    go(text.toString()); true
                } else false
            }
        }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.builtInZoomControls = false
            isFocusable = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, u: String) {
                    this@BrowserActivity.urlBox.setText(u)
                    BookmarkStore.addHistory(this@BrowserActivity, view.title ?: u, u)
                    refreshBookmarkButton()
                }
            }
            // long-press (touch / D-pad focus) menu for images and links
            setOnLongClickListener { showHitMenu(hitTestResult) }
        }
        cursor = CursorView(this)

        val r1 = row()
        r1.addView(btn("Back") { if (web.canGoBack()) web.goBack() })
        r1.addView(btn("Next") { if (web.canGoForward()) web.goForward() })
        r1.addView(btn("Reload") { web.reload() })
        r1.addView(btn("Home") { web.loadUrl("https://www.google.com") })
        bmBtn = btn("Bookmark") { toggleBookmark() }
        r1.addView(bmBtn)
        r1.addView(btn("Marks") { showBookmarks() })
        r1.addView(btn("History") { showHistory() })
        mouseBtn = btn("") { toggleMouse() }
        r1.addView(mouseBtn)

        val r2 = row()
        r2.addView(urlBox)
        r2.addView(btn("Go") { go(urlBox.text.toString()) })

        val frame = FrameLayout(this)
        frame.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(cursor, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        root.addView(r1)
        root.addView(r2)
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        frame.post { cursor.cx = frame.width / 2f; cursor.cy = frame.height / 2f; cursor.invalidate() }
        applyMouse()

        val start = intent.getStringExtra("url")
        web.loadUrl(if (start.isNullOrBlank()) "https://www.google.com" else start)
        web.requestFocus()
    }

    override fun onResume() { super.onResume(); Overlay.apply(this) }

    // ------------------------------------------------------------ mouse mode
    private fun applyMouse() {
        cursor.shown = mouse
        mouseBtn.text = if (mouse) "Mouse: ON" else "Mouse: OFF"
        cursor.invalidate()
    }

    private fun toggleMouse() {
        mouse = !mouse
        Prefs.setMouse(this, mouse)
        applyMouse()
        web.requestFocus()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (mouse && web.hasFocus()) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (e.action == KeyEvent.ACTION_DOWN) moveCursor(e)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    handleOk(e)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(e)
    }

    private fun moveCursor(e: KeyEvent) {
        val step = Ui.dp(this, 14) + minOf(e.repeatCount, 20) * Ui.dp(this, 2)
        val w = web.width.toFloat(); val h = web.height.toFloat()
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> cursor.cx = (cursor.cx - step).coerceAtLeast(0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> cursor.cx = (cursor.cx + step).coerceAtMost(w - 1f)
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (cursor.cy - step >= 0f) cursor.cy -= step
                else {
                    cursor.cy = 0f
                    if (web.scrollY > 0) web.scrollBy(0, -step * 2)
                    else if (e.repeatCount == 0) bmBtn.requestFocus()
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (cursor.cy + step <= h - 1f) cursor.cy += step
                else { cursor.cy = h - 1f; web.scrollBy(0, step * 2) }
            }
        }
        cursor.invalidate()
    }

    private fun handleOk(e: KeyEvent) {
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (e.repeatCount == 0) { okDown = true; longFired = false; web.postDelayed(longRun, 650) }
        } else if (e.action == KeyEvent.ACTION_UP) {
            web.removeCallbacks(longRun)
            if (okDown && !longFired) clickAtCursor()
            okDown = false
        }
    }

    private fun touch(action: Int, downTime: Long) {
        val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, cursor.cx, cursor.cy, 0)
        web.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private fun clickAtCursor() {
        val t = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, t)
        web.postDelayed({ touch(MotionEvent.ACTION_UP, t) }, 50)
    }

    private fun longPressAtCursor() {
        val t = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, t)
        web.postDelayed({
            val r = web.hitTestResult
            touch(MotionEvent.ACTION_CANCEL, t)
            showHitMenu(r)
        }, 150)
    }

    // ------------------------------------------------------------ image / link menu + download
    private fun showHitMenu(r: WebView.HitTestResult?): Boolean {
        if (r == null) return false
        val type = r.type
        val extra = r.extra ?: return false
        return when (type) {
            WebView.HitTestResult.IMAGE_TYPE, WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                RoundDialog.show(this, "Image", listOf("Download image", "Set as wallpaper", "Open image"), acc) {
                    when (it) {
                        0 -> download(extra)
                        1 -> setWallpaper(extra)
                        else -> web.loadUrl(extra)
                    }
                }
                true
            }
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                RoundDialog.show(this, "Link", listOf("Open link", "Add link to Home", "Download link"), acc) {
                    when (it) {
                        0 -> web.loadUrl(extra)
                        1 -> { BookmarkStore.toggle(this, extra, extra); Toast.makeText(this, "Added to Home screen", Toast.LENGTH_SHORT).show() }
                        else -> download(extra)
                    }
                }
                true
            }
            else -> false
        }
    }

    private fun download(url: String) {
        if (url.startsWith("data:")) { Toast.makeText(this, "This image cannot be downloaded", Toast.LENGTH_LONG).show(); return }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = url
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 31)
            return
        }
        try {
            val name = URLUtil.guessFileName(url, null, null)
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            req.addRequestHeader("User-Agent", web.settings.userAgentString)
            CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, "Downloading to Downloads: $name", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        val u = pendingDownload
        pendingDownload = null
        if (u != null && res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) download(u)
        else if (u != null) Toast.makeText(this, "Storage permission needed. Run: adb shell pm grant com.arun.aurora android.permission.WRITE_EXTERNAL_STORAGE", Toast.LENGTH_LONG).show()
    }

    private fun setWallpaper(url: String) {
        Toast.makeText(this, "Setting wallpaper...", Toast.LENGTH_SHORT).show()
        Thread {
            val ok = try { WallpaperStore.saveFromUrl(this, url) } catch (_: Exception) { false }
            runOnUiThread {
                if (ok) { ThemeManager.set(this, Theme.PHOTO); Toast.makeText(this, "Wallpaper set (theme: My Photo)", Toast.LENGTH_LONG).show() }
                else Toast.makeText(this, "Could not use that image", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    // ------------------------------------------------------------ navigation / bookmarks
    private fun go(q: String) {
        val s = q.trim()
        if (s.isEmpty()) return
        val target = when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            s.contains(" ") || !s.contains(".") -> "https://www.google.com/search?q=" + Uri.encode(s)
            else -> "https://$s"
        }
        web.loadUrl(target)
        web.requestFocus()
    }

    private fun refreshBookmarkButton() {
        val u = web.url ?: return
        bmBtn.text = if (BookmarkStore.isBookmarked(this, u)) "Saved" else "Bookmark"
    }

    private fun toggleBookmark() {
        val u = web.url ?: return
        val added = BookmarkStore.toggle(this, web.title ?: u, u)
        Toast.makeText(this, if (added) "Added to Home screen" else "Removed from Home screen", Toast.LENGTH_SHORT).show()
        refreshBookmarkButton()
    }

    private fun showBookmarks() {
        val l = BookmarkStore.bookmarks(this)
        if (l.isEmpty()) { Toast.makeText(this, "No bookmarks yet", Toast.LENGTH_SHORT).show(); return }
        RoundDialog.show(this, "Bookmarks", l.map { it.title.take(48) }, acc) { web.loadUrl(l[it].url) }
    }

    private fun showHistory() {
        val l = BookmarkStore.history(this)
        if (l.isEmpty()) { Toast.makeText(this, "History is empty", Toast.LENGTH_SHORT).show(); return }
        val shown = l.take(30)
        RoundDialog.show(this, "History", listOf("Clear history") + shown.map { it.title.take(48) }, acc) {
            if (it == 0) { BookmarkStore.clearHistory(this); Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show() }
            else web.loadUrl(shown[it - 1].url)
        }
    }

    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
    override fun onDestroy() { web.removeCallbacks(longRun); web.destroy(); super.onDestroy() }
}
