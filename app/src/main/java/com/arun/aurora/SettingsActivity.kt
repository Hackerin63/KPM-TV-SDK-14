package com.arun.aurora

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// Two-pane settings: sections on the left, options on the right (wallpaper animates behind)
class SettingsActivity : Activity() {
    companion object { var lastSection = 0 }

    private lateinit var wp: LiveWallpaperView
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private val navBtns = ArrayList<TextView>()
    private val themeBtns = ArrayList<Pair<Theme, TextView>>()
    private var cur = Theme.SNOW
    private var section = 0
    private val names = listOf("Appearance", "Wallpaper", "Display", "Sound", "Startup & Access", "System", "About")
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cur = ThemeManager.current(this)

        val root = FrameLayout(this)
        wp = LiveWallpaperView(this)
        wp.animated = Prefs.animated(this)
        wp.setTheme(cur)
        root.addView(wp, FrameLayout.LayoutParams(match, match))
        root.addView(View(this).apply { setBackgroundColor(if (Palette.light(this@SettingsActivity)) 0x66FFFFFF else 0x22000000) },
            FrameLayout.LayoutParams(match, match))

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pd = Ui.dp(this@SettingsActivity, 16)
            setPadding(Ui.dp(this@SettingsActivity, 32), Ui.dp(this@SettingsActivity, 28), pd, pd)
        }
        nav.addView(label("KPM TV", 26f, Palette.text(this)))
        nav.addView(label("Launcher Settings", 13f, Palette.sub(this)))
        names.forEachIndexed { i, n ->
            val b = Ui.button(this, n, cur.accent) {}
            b.id = View.generateViewId()
            b.setOnClickListener { showSection(i); content.getChildAt(1)?.let { first -> firstFocusable(first)?.requestFocus() } }
            b.setOnFocusChangeListener { v, f ->
                v.background = Ui.tileBg(this, cur.accent, f)
                v.animate().scaleX(if (f) 1.05f else 1f).scaleY(if (f) 1.05f else 1f).setDuration(120).start()
                if (f) showSection(i)
            }
            b.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 210), wrap).apply { topMargin = Ui.dp(this@SettingsActivity, 8) }
            navBtns.add(b)
            nav.addView(b)
        }
        body.addView(nav, LinearLayout.LayoutParams(Ui.dp(this, 262), match))

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SettingsActivity, 8), Ui.dp(this@SettingsActivity, 24),
                Ui.dp(this@SettingsActivity, 40), Ui.dp(this@SettingsActivity, 24))
        }
        scroll = ScrollView(this)
        scroll.addView(content)
        body.addView(scroll, LinearLayout.LayoutParams(0, match, 1f))
        root.addView(body, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        section = lastSection.coerceIn(0, names.size - 1)
        showSection(section)
        navBtns[section].requestFocus()
    }

    // ---------------------------------------------------------------- helpers
    private fun label(s: String, size: Float, color: Int) = TextView(this).apply {
        text = Lang.t(this@SettingsActivity, s); textSize = size; setTextColor(color)
        setPadding(Ui.dp(this@SettingsActivity, 4), Ui.dp(this@SettingsActivity, 4), 0, Ui.dp(this@SettingsActivity, 6))
    }

    private fun card(heading: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Ui.dp(this@SettingsActivity, 16)
            setPadding(pad, pad, pad, pad)
            background = Ui.cardBg(this@SettingsActivity)
        }
        c.addView(label(heading, 15f, Palette.sub(this)))
        content.addView(c, LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = Ui.dp(this@SettingsActivity, 14) })
        return c
    }

    private fun note(parent: LinearLayout, s: String) = parent.addView(label(s, 12f, Palette.sub(this)))

    private fun rowOf(parent: LinearLayout): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        parent.addView(r, LinearLayout.LayoutParams(match, wrap))
        return r
    }

    private fun cell(v: View) {
        v.layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
            .apply { marginEnd = Ui.dp(this@SettingsActivity, 10); bottomMargin = Ui.dp(this@SettingsActivity, 10) }
    }

    private fun toggle(parent: LinearLayout, name: String, get: () -> Boolean, set: (Boolean) -> Unit, after: () -> Unit = {}) {
        lateinit var b: TextView
        fun lbl() { b.text = Lang.onOff(this, name, get()) }
        b = Ui.button(this, "", cur.accent) { set(!get()); lbl(); after() }
        lbl(); cell(b); parent.addView(b)
    }

    private fun firstFocusable(v: View): View? {
        if (v.isFocusable) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) firstFocusable(v.getChildAt(i))?.let { return it }
        return null
    }

    // pressing Left from an option returns to the current section, not the nearest one
    private fun fixLeft(v: View) {
        if (v.isFocusable) v.nextFocusLeftId = navBtns[section].id
        if (v is ViewGroup) for (i in 0 until v.childCount) fixLeft(v.getChildAt(i))
    }

    private fun mark(btn: TextView, on: Boolean, base: String) { btn.text = (if (on) "● " else "") + Lang.t(this, base) }

    // ---------------------------------------------------------------- sections
    private fun showSection(i: Int) {
        section = i
        lastSection = i
        content.removeAllViews()
        themeBtns.clear()
        content.addView(label(names[i], 26f, Palette.text(this)))
        when (i) {
            0 -> sectionAppearance()
            1 -> sectionWallpaper()
            2 -> sectionDisplay()
            3 -> sectionSound()
            4 -> sectionStartup()
            5 -> sectionSystem()
            else -> sectionAbout()
        }
        for (k in 1 until content.childCount) fixLeft(content.getChildAt(k))
        navBtns.forEachIndexed { k, b -> b.alpha = if (k == i) 1f else 0.75f }
        scroll.scrollTo(0, 0)
    }

    private fun sectionAppearance() {
        val c1 = card("UI theme")
        val r1 = rowOf(c1)
        val dark = Ui.button(this, "Dark", cur.accent) { Prefs.setLightUi(this, false); recreate() }
        val light = Ui.button(this, "Light", cur.accent) { Prefs.setLightUi(this, true); recreate() }
        mark(dark, !Palette.light(this), "Dark"); mark(light, Palette.light(this), "Light")
        cell(dark); cell(light); r1.addView(dark); r1.addView(light)

        val c2 = card("Language")
        val r2 = rowOf(c2)
        val en = Ui.button(this, "English", cur.accent) { Prefs.setLang(this, "en"); recreate() }
        val ta = Ui.button(this, "தமிழ்", cur.accent) { Prefs.setLang(this, "ta"); recreate() }
        en.text = (if (!Lang.isTamil(this)) "● " else "") + "English"
        ta.text = (if (Lang.isTamil(this)) "● " else "") + "தமிழ்"
        cell(en); cell(ta); r2.addView(en); r2.addView(ta)
    }

    private fun sectionWallpaper() {
        val c1 = card("Wallpaper theme")
        var row = rowOf(c1)
        Theme.values().forEachIndexed { i, th ->
            if (i > 0 && i % 3 == 0) row = rowOf(c1)
            val b = Ui.button(this, th.title, th.accent) { chooseTheme(th) }
            cell(b); themeBtns.add(th to b); row.addView(b)
        }
        relabel()
        note(c1, "Each theme is drawn in layers: sky, light, silhouettes and moving air. The accent colour of the menus follows the theme.")
        val c2 = card("Wallpaper from this TV / USB drive")
        val r2 = rowOf(c2)
        val b1 = Ui.button(this, "Choose from device", cur.accent) { startActivity(Intent(this, ImagePickerActivity::class.java)) }
        val b2 = Ui.button(this, "From file manager", cur.accent) { pickWithFileManager() }
        cell(b1); cell(b2); r2.addView(b1); r2.addView(b2)
        val c3 = card("Wallpaper animation")
        val r3 = rowOf(c3)
        toggle(r3, "Wallpaper animation", { Prefs.animated(this) }, { Prefs.setAnimated(this, it) }) { wp.setAnimatedFlag(Prefs.animated(this)) }
    }

    private fun sectionDisplay() {
        val c1 = card("Brightness")
        val r = rowOf(c1)
        lateinit var brLabel: TextView
        fun brText() { brLabel.text = Lang.t(this, "Brightness: ${Prefs.brightness(this)}%") }
        val dim = Ui.button(this, "Dimmer", cur.accent) { Prefs.setBrightness(this, Prefs.brightness(this) - 10); Overlay.apply(this); brText() }
        brLabel = Ui.button(this, "", cur.accent) {}
        val bri = Ui.button(this, "Brighter", cur.accent) { Prefs.setBrightness(this, Prefs.brightness(this) + 10); Overlay.apply(this); brText() }
        brText()
        cell(dim); cell(brLabel); cell(bri); r.addView(dim); r.addView(brLabel); r.addView(bri)
        note(c1, "Dims the KPM TV screens only. The TV backlight is in the TV Picture settings.")
        val pic = Ui.button(this, "TV picture / display settings", cur.accent) { Ui.openSettings(this, Settings.ACTION_DISPLAY_SETTINGS) }
        pic.layoutParams = LinearLayout.LayoutParams(wrap, wrap)
        c1.addView(pic)
        val c2 = card("Reading mode")
        val r2 = rowOf(c2)
        toggle(r2, "Reading mode", { Prefs.reading(this) }, { Prefs.setReading(this, it) }) { Overlay.apply(this) }
        note(c2, "Warm colour tint that is easier on the eyes at night; also gives the book reader sepia paper.")
    }

    private fun sectionSound() {
        val c1 = card("Sound")
        val r = rowOf(c1)
        toggle(r, "Menu sounds", { Prefs.sounds(this) }, { Prefs.setSounds(this, it) })
        note(c1, "Plays the system click sound when you move around. Needs sound effects enabled in the TV settings.")
        val b = Ui.button(this, "TV sound settings", cur.accent) { Ui.openSettings(this, Settings.ACTION_SOUND_SETTINGS) }
        b.layoutParams = LinearLayout.LayoutParams(wrap, wrap)
        c1.addView(b)
    }

    private fun sectionStartup() {
        val c1 = card("Startup & Access")
        val r1 = rowOf(c1)
        toggle(r1, "KPM TV intro", { Prefs.intro(this) }, { Prefs.setIntro(this, it) })
        toggle(r1, "Fast start", { Prefs.fastStart(this) }, { Prefs.setFastStart(this, it) })
        val r2 = rowOf(c1)
        toggle(r2, "Mouse cursor (browser)", { Prefs.mouse(this) }, { Prefs.setMouse(this, it) })
        note(c1, "Fast start shortens the KPM TV intro. The app list is also preloaded when the TV boots, so Home opens instantly.")
    }

    private fun sectionSystem() {
        val c1 = card("System settings (opens the original TV Settings)")
        val items = listOf(
            "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
            "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "Display" to Settings.ACTION_DISPLAY_SETTINGS,
            "Sound" to Settings.ACTION_SOUND_SETTINGS,
            "Storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            "Apps" to Settings.ACTION_APPLICATION_SETTINGS,
            "Developer" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            "All Settings" to Settings.ACTION_SETTINGS
        )
        var row = rowOf(c1)
        items.forEachIndexed { i, (label, action) ->
            if (i > 0 && i % 3 == 0) row = rowOf(c1)
            val b = Ui.button(this, label, cur.accent) { Ui.openSettings(this, action) }
            cell(b); row.addView(b)
        }
    }

    private fun sectionAbout() {
        val c1 = card("About")
        c1.addView(label("KPM TV Launcher  -  version 1.0", 16f, Palette.text(this)))
        c1.addView(label("Package: com.arun.aurora", 13f, Palette.sub(this)))
        val c2 = card("Permissions (run once on your PC)")
        c2.addView(label("adb shell pm grant com.arun.aurora android.permission.READ_EXTERNAL_STORAGE\nadb shell pm grant com.arun.aurora android.permission.WRITE_EXTERNAL_STORAGE", 12f, Palette.sub(this)))
    }

    // ---------------------------------------------------------------- actions
    private fun relabel() { themeBtns.forEach { (t, b) -> mark(b, t == cur, t.title) } }

    private fun chooseTheme(th: Theme) {
        if (th == Theme.PHOTO && !WallpaperStore.file(this).exists()) {
            Toast.makeText(this, "Choose a photo first", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, ImagePickerActivity::class.java))
            return
        }
        cur = th
        ThemeManager.set(this, th)
        wp.setTheme(th)
        relabel()
    }

    private fun pickWithFileManager() {
        try {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 21)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No file manager picker found - use 'Choose from device'", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (req == 21 && res == RESULT_OK && uri != null) {
            Thread {
                val ok = WallpaperStore.saveFromUri(this, uri)
                runOnUiThread {
                    if (ok) { chooseTheme(Theme.PHOTO); Toast.makeText(this, "Wallpaper set", Toast.LENGTH_SHORT).show() }
                    else Toast.makeText(this, "Could not use that image", Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    override fun onResume() {
        super.onResume()
        Overlay.apply(this)
        val t = ThemeManager.current(this)
        if (t != cur) { cur = t; wp.setTheme(t); relabel() }
    }
}
