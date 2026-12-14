package com.arun.aurora

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

class ReaderActivity : Activity() {
    private lateinit var book: BookView
    private lateinit var toolbar: LinearLayout
    private lateinit var hint: TextView
    private var path = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        path = intent.getStringExtra("path") ?: ""
        val file = File(path)
        val reading = Prefs.reading(this)
        val paper = if (reading) 0xFFF1E4C8.toInt() else 0xFFFDFBF5.toInt()
        val ink = 0xFF2B2B2B.toInt()
        val acc = ThemeManager.current(this).accent

        book = BookView(this)
        book.paper = paper
        book.isFocusable = true
        book.onError = { msg ->
            Toast.makeText(this, "Cannot open: $msg", Toast.LENGTH_LONG).show()
            finish()
        }
        book.onSpreadChanged = { Prefs.setBookPos(this, path, it) }

        val root = FrameLayout(this)
        root.addView(book, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        hint = TextView(this).apply {
            text = Lang.t(this@ReaderActivity, "Left / Right = turn page     Up = zoom & tools     Back = close")
            setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            setPadding(Ui.dp(this@ReaderActivity, 20), Ui.dp(this@ReaderActivity, 8), Ui.dp(this@ReaderActivity, 20), Ui.dp(this@ReaderActivity, 8))
            background = GradientDrawable().apply { cornerRadius = Ui.dp(this@ReaderActivity, 20).toFloat(); setColor(0xAA000000.toInt()) }
        }
        root.addView(hint, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dp(this@ReaderActivity, 60) })
        hint.animate().alpha(0f).setStartDelay(5000).setDuration(600).start()

        // zoom / text tools (shown with Up or Menu, hidden with Down or Back)
        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            val pd = Ui.dp(this@ReaderActivity, 12)
            setPadding(pd, pd, pd, pd)
            background = Ui.cardBg(this@ReaderActivity, Palette.dialog(this@ReaderActivity), 26)
        }
        fun tb(label: String, onClick: () -> Unit) {
            val b = Ui.button(this, label, acc, onClick)
            b.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = Ui.dp(this@ReaderActivity, 8) }
            toolbar.addView(b)
        }
        tb("Zoom  +") { book.zoomBy(1) }
        tb("Zoom  -") { book.zoomBy(-1) }
        tb("Fit page") { book.resetZoom() }
        tb("Text  A+") { book.changeTextSize(1) }
        tb("Text  A-") { book.changeTextSize(-1) }
        tb("Close tools") { hideTools() }
        root.addView(toolbar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dp(this@ReaderActivity, 12) })
        setContentView(root)
        book.requestFocus()

        val start = Prefs.bookPos(this, path)
        Thread {
            try {
                val name = file.name.lowercase()
                val src: PageSource = when {
                    name.endsWith(".pdf") -> PdfSource(file, paper)
                    name.endsWith(".docx") -> TextSource(this, TextSource.docxText(file), paper, ink)
                    name.endsWith(".txt") -> TextSource(this, file.readText(), paper, ink)
                    else -> throw IllegalArgumentException("Unsupported file type (use PDF, DOCX or TXT)")
                }
                runOnUiThread { book.openSource(src, start) }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Cannot open: ${e.message}", Toast.LENGTH_LONG).show(); finish() }
            }
        }.start()
    }

    private fun showTools() {
        toolbar.visibility = View.VISIBLE
        toolbar.getChildAt(0)?.requestFocus()
    }

    private fun hideTools() {
        toolbar.visibility = View.GONE
        book.requestFocus()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val toolsFocused = toolbar.visibility == View.VISIBLE && toolbar.hasFocus()
        if (toolsFocused) {
            if (e.action == KeyEvent.ACTION_DOWN && (e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN || e.keyCode == KeyEvent.KEYCODE_BACK)) {
                hideTools(); return true
            }
            return super.dispatchKeyEvent(e)
        }
        if (e.action == KeyEvent.ACTION_DOWN) {
            val zoomed = book.zoom > 1.01f
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (!zoomed || !book.pan(1, 0)) book.turn(1); return true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (!zoomed || !book.pan(-1, 0)) book.turn(-1); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { if (!zoomed || !book.pan(0, -1)) showTools(); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (zoomed) book.pan(0, 1); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> { book.turn(1); return true }
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { book.turn(-1); return true }
                KeyEvent.KEYCODE_MENU -> { showTools(); return true }
                KeyEvent.KEYCODE_ZOOM_IN -> { book.zoomBy(1); return true }
                KeyEvent.KEYCODE_ZOOM_OUT -> { book.zoomBy(-1); return true }
            }
        }
        return super.dispatchKeyEvent(e)
    }

    override fun onResume() { super.onResume(); Overlay.apply(this) }
    override fun onDestroy() { book.release(); super.onDestroy() }
}
