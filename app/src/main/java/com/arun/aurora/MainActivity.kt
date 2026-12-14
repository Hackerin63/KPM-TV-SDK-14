package com.arun.aurora

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    companion object { private var splashDone = false }

    private enum class Cat(val title: String) {
        HOME("Home"), MEDIA("Media"), GAMES("Games"), WEB("Browse & Read"), TOOLS("Tools"), ALL("All Apps")
    }

    private lateinit var repo: AppRepository
    private lateinit var root: FrameLayout
    private lateinit var wallpaper: LiveWallpaperView
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var topIcons: LinearLayout
    private lateinit var wifiIcon: RoundIconView
    private lateinit var btIcon: RoundIconView
    private lateinit var remoteHandle: RoundIconView
    private val topIconList = ArrayList<RoundIconView>()
    private lateinit var catRow: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvSub: TextView
    private lateinit var panel: View
    private lateinit var slider: RecyclerView
    private lateinit var adapter: ItemAdapter
    private lateinit var quickPanel: LinearLayout
    private lateinit var remotePanel: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val pills = ArrayList<Pair<Cat, TextView>>()
    private var currentCat = Cat.HOME
    private var shownTheme: Theme? = null
    private var accent = 0xFF6EA8FF.toInt()
    private var loaded = false
    private var lastIds: List<String> = emptyList()
    private var quickOpen = false
    private var remoteOpen = false
    private var uiLight = false
    private var uiLang = "en"
    private var lastFocus: View? = null
    private var inputItems: List<Item> = emptyList()

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clock.text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)
            date.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
            wifiIcon.active = networkUp()
            btIcon.active = btOn()
            handler.postDelayed(this, 20_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        repo = AppRepository(this)
        uiLight = Prefs.lightUi(this); uiLang = Prefs.lang(this)
        root = findViewById(R.id.root)
        wallpaper = findViewById(R.id.wallpaper)
        clock = findViewById(R.id.clock); date = findViewById(R.id.date)
        topIcons = findViewById(R.id.topIcons); catRow = findViewById(R.id.catRow)
        tvTitle = findViewById(R.id.tvTitle); tvSub = findViewById(R.id.tvSub)
        panel = findViewById(R.id.panel); slider = findViewById(R.id.slider)

        slider.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        slider.itemAnimator = null
        slider.setHasFixedSize(true)
        slider.setItemViewCacheSize(8)
        adapter = ItemAdapter({ onItem(it) }, { onItemLong(it) }, { i, v -> onItemFocus(i, v) })
        slider.adapter = adapter

        inputItems = TvInputs.items(this)
        buildTopIcons()
        buildPills()
        buildQuickPanel()
        buildRemote()
        applyUiColors()

        // the app list is read off the UI thread, so the first frame is never blocked
        repo.ensureLoaded {
            if (!isFinishing) {
                lastIds = emptyList()
                setCategory(currentCat, force = true, swap = false)
            }
        }
    }

    private fun applyUiColors() {
        val light = Palette.light(this)
        clock.setTextColor(Palette.text(this)); date.setTextColor(Palette.sub(this))
        tvTitle.setTextColor(Palette.text(this)); tvSub.setTextColor(Palette.sub(this))
        findViewById<View>(R.id.scrim).setBackgroundResource(if (light) R.drawable.scrim_light else R.drawable.scrim)
        findViewById<View>(R.id.veil).visibility = if (light) View.VISIBLE else View.GONE
        pills.forEach { (_, tv) -> tv.setTextColor(Palette.text(this)) }
    }

    // ---------- top bar: small round icons ----------
    private fun addIcon(g: Glyph, onClick: () -> Unit): RoundIconView {
        val v = RoundIconView(this, g)
        v.setOnClickListener { onClick() }
        topIcons.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = Ui.dp(this@MainActivity, 12) })
        topIconList.add(v)
        return v
    }

    private fun buildTopIcons() {
        addIcon(Glyph.DOWN) { if (quickOpen) closeQuick() else openQuick() }
        addIcon(Glyph.GLOBE) { startActivity(Intent(this, BrowserActivity::class.java)) }
        wifiIcon = addIcon(Glyph.WIFI) { Ui.openSettings(this, Settings.ACTION_WIFI_SETTINGS) }
        btIcon = addIcon(Glyph.BLUETOOTH) { Ui.openSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS) }
        addIcon(Glyph.GEAR) { startActivity(Intent(this, SettingsActivity::class.java)) }

        // side handle for the virtual remote
        remoteHandle = RoundIconView(this, Glyph.REMOTE)
        remoteHandle.setOnClickListener { if (remoteOpen) closeRemote() else openRemote() }
        root.addView(remoteHandle, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.END).apply { marginEnd = Ui.dp(this@MainActivity, 12) })
    }

    // ---------- category pills ----------
    private fun buildPills() {
        for (cat in Cat.values()) {
            val tv = TextView(this)
            tv.text = Lang.t(this, cat.title)
            tv.textSize = 14f
            tv.gravity = Gravity.CENTER
            tv.setTextColor(Palette.text(this))
            tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7))
            tv.isFocusable = true
            tv.isClickable = true
            tv.id = View.generateViewId()
            tv.setOnClickListener { setCategory(cat) }
            tv.setOnFocusChangeListener { v, f ->
                stylePill(tv, cat, f)
                v.animate().cancel()
                val s = if (f) 1.08f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(if (f) 200 else 140)
                    .setInterpolator(if (f) OvershootInterpolator(1.6f) else DecelerateInterpolator()).start()
                if (f) { lastFocus = v; if (quickOpen) closeQuick(false); if (remoteOpen) closeRemote(false); setCategory(cat); click() }
            }
            catRow.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = Ui.dp(this@MainActivity, 4); marginEnd = Ui.dp(this@MainActivity, 4) })
            pills.add(cat to tv)
            stylePill(tv, cat, false)
        }
    }

    private fun stylePill(tv: TextView, cat: Cat, focused: Boolean) {
        val sel = cat == currentCat
        tv.background = Ui.pillBg(this, accent, sel, focused)
        tv.setTextColor(if (sel || focused) Palette.text(this) else Palette.sub(this))
        if (sel || focused) tv.setTextColor(Palette.text(this))
    }

    private fun updatePills() { pills.forEach { (c, tv) -> stylePill(tv, c, tv.hasFocus()) } }

    // ---------- items ----------
    private val browserItem = Item("browser", "Browser", badge = "W", c1 = 0xFF4285F4.toInt(), c2 = 0xFF1A3A8A.toInt())
    private val booksItem = Item("books", "Books", badge = "R", c1 = 0xFFFF9800.toInt(), c2 = 0xFF8A4B00.toInt())
    private val snakeItem = Item("snake", "Snake", badge = "S", c1 = 0xFF2ECC71.toInt(), c2 = 0xFF0B6B3A.toInt())
    private val blocksItem = Item("blocks", "Blocks", badge = "B", c1 = 0xFFB388FF.toInt(), c2 = 0xFF4A2A9A.toInt())
    private val carsItem = Item("cars", "Car Race", badge = "C", c1 = 0xFFFF5252.toInt(), c2 = 0xFF8A1A1A.toInt())
    private val highwayItem = Item("highway", "Highway Rush", badge = "H", c1 = 0xFFFFB300.toInt(), c2 = 0xFF8A5A00.toInt())
    private val mazeItem = Item("maze", "Maze", badge = "M", c1 = 0xFF26C6DA.toInt(), c2 = 0xFF00606B.toInt())
    private val breakoutItem = Item("breakout", "Breakout", badge = "O", c1 = 0xFFEC407A.toInt(), c2 = 0xFF7A1B3F.toInt())
    private val g2048Item = Item("g2048", "2048", badge = "2", c1 = 0xFFEDC22E.toInt(), c2 = 0xFF8A6A00.toInt())
    private val pongItem = Item("pong", "Pong", badge = "P", c1 = 0xFF80DEEA.toInt(), c2 = 0xFF1B5E6B.toInt())
    private val shooterItem = Item("shooter", "Space Shooter", badge = "X", c1 = 0xFF7C4DFF.toInt(), c2 = 0xFF2A1A7A.toInt())
    private val settingsItem = Item("themes", "KPM Settings", badge = "K", c1 = 0xFF6EA8FF.toInt(), c2 = 0xFF1B2440.toInt())
    private val gameItems get() = listOf(snakeItem, blocksItem, carsItem, highwayItem, mazeItem, breakoutItem, g2048Item, pongItem, shooterItem)
    private val gameIds = setOf("snake", "blocks", "cars", "highway", "maze", "breakout", "g2048", "pong", "shooter")

    private fun bookmarkItems(): List<Item> {
        val pal = listOf(0xFF4285F4.toInt(), 0xFFEA4335.toInt(), 0xFF34A853.toInt(), 0xFFFBBC05.toInt(), 0xFF8E24AA.toInt(), 0xFF00ACC1.toInt())
        return BookmarkStore.bookmarks(this).map {
            val c = pal[(it.url.hashCode() and 0x7FFFFFFF) % pal.size]
            Item("bm:" + it.url, it.title.take(24), badge = (it.title.firstOrNull() ?: 'W').uppercaseChar().toString(), c1 = c, c2 = 0xFF101830.toInt())
        }
    }

    private fun typeTitle(t: Int) = when (t) { 1 -> "Media"; 2 -> "Games"; else -> "Tools" }

    private fun itemsFor(cat: Cat): List<Item> {
        val all = repo.allApps()
        fun app(a: AppEntry) = Item(a.pkg, a.label, app = a)
        return when (cat) {
            Cat.HOME -> {
                // official YouTube app pinned first on Home (history and playlists come from the signed-in account)
                val yt = all.firstOrNull { it.pkg == "com.google.android.youtube.tv" }
                val pinned = if (yt != null) listOf(app(yt)) else emptyList()
                val favs = repo.favorites(all).filter { it.pkg != "com.google.android.youtube.tv" }.map { app(it) }
                val l = pinned + inputItems + bookmarkItems() + favs
                if (l.isEmpty()) listOf(browserItem, booksItem, settingsItem) else l
            }
            Cat.MEDIA -> all.filter { it.type == 1 }.map { app(it) }
            Cat.GAMES -> gameItems + all.filter { it.type == 2 }.map { app(it) }
            Cat.WEB -> listOf(browserItem, booksItem)
            Cat.TOOLS -> listOf(settingsItem) + all.filter { it.type == 0 }.map { app(it) }
            Cat.ALL -> all.map { app(it) }
        }
    }

    // Short rows are centred as a group; long rows scroll normally (no repeating)
    private fun updateSliderPadding(count: Int) {
        val sw = resources.displayMetrics.widthPixels
        val cell = Ui.dp(this, 164)
        val content = count * cell
        val pad = if (content + Ui.dp(this, 96) <= sw) (sw - content) / 2 else Ui.dp(this, 48)
        val v = if (pad < 0) 0 else pad
        slider.setPadding(v, Ui.dp(this, 14), v, Ui.dp(this, 14))
    }

    private fun focusCenter() {
        slider.postDelayed({
            if (quickOpen || remoteOpen) return@postDelayed
            if (currentFocus == null || (!slider.hasFocus() && pills.none { it.second.hasFocus() } && topIconList.none { it.hasFocus() })) {
                slider.getChildAt(0)?.requestFocus()
            }
        }, 90)
    }

    private fun setCategory(cat: Cat, force: Boolean = false, swap: Boolean = true) {
        if (!force && cat == currentCat && loaded) return
        currentCat = cat
        updatePills()
        adapter.upFocusId = pills.first { it.first == cat }.second.id
        val list = itemsFor(cat)
        val ids = list.map { it.id }
        if (!swap && loaded && ids == lastIds) return
        lastIds = ids
        updateSliderPadding(list.size)
        tvTitle.text = Lang.t(this, cat.title)
        tvSub.text = if (!repo.isReady() && list.isEmpty()) Lang.t(this, "Loading apps") + "..."
        else Lang.t(this, "${list.size} items")
        if (!loaded || !swap || !Prefs.animated(this)) {
            loaded = true
            adapter.submit(list)
            slider.scrollToPosition(0)
            slider.post { playRow() }
            return
        }
        slider.animate().cancel()
        slider.animate().alpha(0f).translationY(Ui.dp(this, 10).toFloat()).setDuration(110).withEndAction {
            adapter.submit(list)
            slider.scrollToPosition(0)
            slider.alpha = 1f
            slider.translationY = 0f
            slider.post { playRow() }
        }.start()
    }

    // short staggered entrance so a new row slides in instead of popping
    private fun playRow() {
        if (!Prefs.animated(this)) return
        val step = Ui.dp(this, 18).toFloat()
        for (i in 0 until slider.childCount) {
            val c = slider.getChildAt(i) ?: continue
            c.animate().cancel()
            c.alpha = 0f
            c.translationY = step
            c.animate().alpha(1f).translationY(0f)
                .setStartDelay((i * 26).toLong()).setDuration(300)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    // ---------- clicks ----------
    private fun onItem(item: Item) {
        when {
            item.id in gameIds -> startActivity(Intent(this, GameActivity::class.java).putExtra("game", item.id))
            item.id == "browser" -> startActivity(Intent(this, BrowserActivity::class.java))
            item.id == "books" -> startActivity(Intent(this, ReaderLibraryActivity::class.java))
            item.id == "themes" -> startActivity(Intent(this, SettingsActivity::class.java))
            item.id.startsWith("in:") -> TvInputs.launch(this, item.id.substring(3))
            item.id.startsWith("bm:") -> startActivity(Intent(this, BrowserActivity::class.java).putExtra("url", item.id.substring(3)))
            else -> item.app?.let { launch(it) }
        }
    }

    private fun onItemLong(item: Item) {
        if (item.id.startsWith("bm:")) {
            val url = item.id.substring(3)
            RoundDialog.show(this, item.label, listOf("Open", "Remove from Home"), accent) {
                if (it == 0) onItem(item) else { BookmarkStore.remove(this, url); setCategory(currentCat, force = true, swap = false) }
            }
        } else item.app?.let { showAppMenu(it) }
    }

    private fun onItemFocus(item: Item, v: View) {
        lastFocus = v
        if (quickOpen) closeQuick(false)
        if (remoteOpen) closeRemote(false)
        tvTitle.text = Lang.t(this, item.label)
        tvSub.text = Lang.t(this, item.app?.let { typeTitle(it.type) }
            ?: (if (item.id in gameIds) "Game" else if (item.id.startsWith("bm:")) "Bookmark" else if (item.id.startsWith("in:")) "Input" else "Built-in"))
        tvTitle.animate().cancel()
        tvTitle.alpha = 0.6f
        tvTitle.animate().alpha(1f).setDuration(200).start()
        click()
        val dx = (v.left + v.width / 2) - slider.width / 2
        slider.smoothScrollBy(dx, 0, DecelerateInterpolator(), 240)
        // gentle camera shift in the wallpaper, follows the focused tile
        val half = slider.width / 2f
        if (half > 0f) wallpaper.parallax = ((v.left + v.width / 2f) - half) / half
    }

    private fun click() {
        if (Prefs.sounds(this)) {
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager).playSoundEffect(AudioManager.FX_FOCUS_NAVIGATION_RIGHT)
        }
    }

    private fun launch(e: AppEntry) {
        repo.recordLaunch(e.pkg)
        startActivity(Intent(Intent.ACTION_MAIN).setComponent(e.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    }

    // Hold OK on an app -> rounded pop-up menu
    private fun showAppMenu(e: AppEntry) {
        val isFav = repo.isFavorite(e.pkg)
        val isPureSystem = try {
            val f = packageManager.getApplicationInfo(e.pkg, 0).flags
            (f and ApplicationInfo.FLAG_SYSTEM) != 0 && (f and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        } catch (_: Exception) { true }

        val labels = mutableListOf("Open", if (isFav) "Remove from favorites" else "Add to favorites", "App info")
        val actions = mutableListOf<() -> Unit>(
            { launch(e) },
            { repo.toggleFavorite(e.pkg); setCategory(currentCat, force = true, swap = false) },
            { openAppInfo(e.pkg) }
        )
        if (!isPureSystem) { labels.add("Uninstall"); actions.add { uninstall(e.pkg) } }
        RoundDialog.show(this, e.label, labels, accent) { actions[it]() }
    }

    private fun openAppInfo(pkg: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { Ui.openSettings(this, Settings.ACTION_APPLICATION_SETTINGS) }
    }

    private fun uninstall(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { openAppInfo(pkg) }
    }

    // ---------- quick settings drop-down ----------
    private fun buildQuickPanel() {
        quickPanel = findViewById(R.id.quickPanel)
        quickPanel.background = Ui.cardBg(this, Palette.dialog(this), 26)
        quickPanel.pivotY = 0f
        quickPanel.removeAllViews()
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        fun row(): LinearLayout {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            quickPanel.addView(r, LinearLayout.LayoutParams(match, wrap))
            return r
        }
        fun cell(v: View) {
            v.layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
                .apply { marginEnd = Ui.dp(this@MainActivity, 8); bottomMargin = Ui.dp(this@MainActivity, 8) }
        }
        quickPanel.addView(TextView(this).apply {
            text = Lang.t(this@MainActivity, "Quick settings"); textSize = 15f; setTextColor(Palette.sub(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 8))
        })
        val r1 = row()
        lateinit var brLabel: TextView
        fun brText() { brLabel.text = Lang.t(this, "Brightness ${Prefs.brightness(this)}%") }
        val dim = Ui.button(this, "Dimmer", accent) { Prefs.setBrightness(this, Prefs.brightness(this) - 10); Overlay.apply(this); brText() }
        brLabel = Ui.button(this, "", accent) {}
        val bri = Ui.button(this, "Brighter", accent) { Prefs.setBrightness(this, Prefs.brightness(this) + 10); Overlay.apply(this); brText() }
        brText()
        cell(dim); cell(brLabel); cell(bri); r1.addView(dim); r1.addView(brLabel); r1.addView(bri)

        fun toggle(parent: LinearLayout, name: String, get: () -> Boolean, set: (Boolean) -> Unit, after: () -> Unit = {}) {
            lateinit var b: TextView
            fun lbl() { b.text = Lang.onOff(this, name, get()) }
            b = Ui.button(this, "", accent) { set(!get()); lbl(); after() }
            lbl(); cell(b); parent.addView(b)
        }
        val r2 = row()
        toggle(r2, "Reading mode", { Prefs.reading(this) }, { Prefs.setReading(this, it) }) { Overlay.apply(this) }
        toggle(r2, "Mouse (browser)", { Prefs.mouse(this) }, { Prefs.setMouse(this, it) })
        val r3 = row()
        toggle(r3, "Wallpaper motion", { Prefs.animated(this) }, { Prefs.setAnimated(this, it) }) { wallpaper.setAnimatedFlag(Prefs.animated(this)) }
        toggle(r3, "Menu sounds", { Prefs.sounds(this) }, { Prefs.setSounds(this, it) })
        val r4 = row()
        val wifi = Ui.button(this, "Wi-Fi", accent) { Ui.openSettings(this, Settings.ACTION_WIFI_SETTINGS) }
        val bt = Ui.button(this, "Bluetooth", accent) { Ui.openSettings(this, Settings.ACTION_BLUETOOTH_SETTINGS) }
        val all = Ui.button(this, "KPM Settings", accent) { closeQuick(false); startActivity(Intent(this, SettingsActivity::class.java)) }
        cell(wifi); cell(bt); cell(all); r4.addView(wifi); r4.addView(bt); r4.addView(all)
    }

    private fun openQuick() {
        if (quickOpen) return
        if (remoteOpen) closeRemote(false)
        quickOpen = true
        buildQuickPanel()
        quickPanel.visibility = View.VISIBLE
        quickPanel.animate().cancel()
        quickPanel.alpha = 0f
        quickPanel.translationY = -Ui.dp(this, 40).toFloat()
        quickPanel.scaleY = 0.9f
        quickPanel.animate().alpha(1f).translationY(0f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        (quickPanel.getChildAt(1) as? ViewGroup)?.getChildAt(0)?.requestFocus()
    }

    private fun closeQuick(restoreFocus: Boolean = true) {
        if (!quickOpen) return
        quickOpen = false
        quickPanel.animate().cancel()
        quickPanel.animate().alpha(0f).translationY(-Ui.dp(this, 30).toFloat()).setDuration(160)
            .withEndAction { quickPanel.visibility = View.GONE }.start()
        if (restoreFocus) topIconList.firstOrNull()?.requestFocus()
    }

    // ---------- virtual remote (side drawer) ----------
    private fun buildRemote() {
        remotePanel = findViewById(R.id.remotePanel)
        remotePanel.background = Ui.cardBg(this, Palette.dialog(this), 26)
        remotePanel.removeAllViews()
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        remotePanel.addView(TextView(this).apply {
            text = Lang.t(this@MainActivity, "Virtual remote"); textSize = 15f; setTextColor(Palette.sub(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 8))
        })
        fun row(): LinearLayout {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            remotePanel.addView(r, LinearLayout.LayoutParams(match, wrap))
            return r
        }
        fun rb(parent: LinearLayout, label: String, onClick: () -> Unit) {
            val b = Ui.button(this, label, accent, onClick)
            b.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10))
            b.layoutParams = LinearLayout.LayoutParams(0, wrap, 1f).apply { setMargins(Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3), Ui.dp(this@MainActivity, 3)) }
            parent.addView(b)
        }
        fun gap(parent: LinearLayout) {
            parent.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val a = row()
        rb(a, "Home") { closeRemote(false); setCategory(Cat.HOME); focusCenter() }
        rb(a, "Back") { onBackPressed() }
        val u = row(); gap(u); rb(u, "^") { remoteMove(View.FOCUS_UP) }; gap(u)
        val m = row()
        rb(m, "<") { remoteMove(View.FOCUS_LEFT) }
        rb(m, "OK") { lastFocus?.performClick() }
        rb(m, ">") { remoteMove(View.FOCUS_RIGHT) }
        val d = row(); gap(d); rb(d, "v") { remoteMove(View.FOCUS_DOWN) }; gap(d)
        val v = row()
        rb(v, "Vol +") { volume(AudioManager.ADJUST_RAISE) }
        rb(v, "Vol -") { volume(AudioManager.ADJUST_LOWER) }
        val x = row()
        rb(x, "Mute") { volume(AudioManager.ADJUST_TOGGLE_MUTE) }
        rb(x, "Inputs") { closeRemote(false); setCategory(Cat.HOME); focusCenter() }
    }

    private fun volume(dir: Int) {
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
    }

    private fun inside(v: View?, parent: View): Boolean {
        var p: View? = v
        while (p != null) { if (p === parent) return true; p = p.parent as? View }
        return false
    }

    // moves focus inside the launcher (not inside the remote panel itself)
    private fun remoteMove(dir: Int) {
        val from = lastFocus ?: slider.getChildAt(0) ?: return
        val n = from.focusSearch(dir)
        if (n != null && n !== from && !inside(n, remotePanel) && !inside(n, quickPanel)) {
            n.requestFocus()
            lastFocus = n
        }
    }

    private fun openRemote() {
        if (remoteOpen) return
        if (quickOpen) closeQuick(false)
        remoteOpen = true
        buildRemote()
        remotePanel.visibility = View.VISIBLE
        remotePanel.animate().cancel()
        remotePanel.alpha = 0f
        remotePanel.translationX = Ui.dp(this, 60).toFloat()
        remotePanel.animate().alpha(1f).translationX(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        (remotePanel.getChildAt(1) as? ViewGroup)?.getChildAt(0)?.requestFocus()
    }

    private fun closeRemote(restoreFocus: Boolean = true) {
        if (!remoteOpen) return
        remoteOpen = false
        remotePanel.animate().cancel()
        remotePanel.animate().alpha(0f).translationX(Ui.dp(this, 40).toFloat()).setDuration(160)
            .withEndAction { remotePanel.visibility = View.GONE }.start()
        if (restoreFocus) remoteHandle.requestFocus()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) { if (quickOpen) closeQuick() else openQuick(); return true }
        return super.onKeyDown(keyCode, event)
    }

    // ---------- lifecycle ----------
    override fun onResume() {
        super.onResume()
        if (uiLight != Prefs.lightUi(this) || uiLang != Prefs.lang(this)) { recreate(); return }
        val t = ThemeManager.current(this)
        if (t != shownTheme) {
            shownTheme = t
            wallpaper.setTheme(t)
            accent = t.accent
            adapter.accent = t.accent
            topIconList.forEach { it.accent = t.accent; it.invalidate() }
            remoteHandle.accent = t.accent
            updatePills()
            lastIds = emptyList()
            buildQuickPanel()
            buildRemote()
        }
        wallpaper.setAnimatedFlag(Prefs.animated(this))
        Overlay.apply(this)
        inputItems = TvInputs.items(this)
        setCategory(currentCat, force = true, swap = false)
        handler.removeCallbacks(tick); handler.post(tick)
        focusCenter()

        // refresh the installed-app list in the background (screen shows the cached list instantly)
        val before = AppRepository.cache?.map { it.pkg }
        repo.ensureLoaded {
            val after = AppRepository.cache?.map { it.pkg }
            if (!isFinishing && before != after) { lastIds = emptyList(); setCategory(currentCat, force = true, swap = false) }
        }

        val splash = findViewById<View>(R.id.splash)
        if (splashDone || !Prefs.intro(this)) {
            splash.visibility = View.GONE
            splashDone = true
            animateIn()
        } else {
            playSplash()
        }
    }

    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    private fun playSplash() {
        splashDone = true
        val fast = Prefs.fastStart(this)
        val inD = if (fast) 300L else 700L
        val hold = if (fast) 200L else 600L
        val outD = if (fast) 250L else 450L
        val s = findViewById<View>(R.id.splash)
        val t = findViewById<View>(R.id.splashText)
        s.visibility = View.VISIBLE; s.alpha = 1f
        panel.alpha = 0f
        t.alpha = 0f; t.scaleX = 0.88f; t.scaleY = 0.88f
        findViewById<View>(R.id.splashSub).alpha = 0f
        t.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(inD).setInterpolator(DecelerateInterpolator()).withEndAction {
            findViewById<View>(R.id.splashSub).animate().alpha(1f).setDuration(260).start()
            s.animate().alpha(0f).setStartDelay(hold).setDuration(outD).withEndAction {
                s.visibility = View.GONE
                animateIn()
            }.start()
        }.start()
    }

    private fun animateIn() {
        if (!Prefs.animated(this)) {
            panel.alpha = 1f; panel.translationY = 0f; topIcons.alpha = 1f
            pills.forEach { it.second.alpha = 1f; it.second.translationY = 0f }
            return
        }
        panel.alpha = 0f; panel.translationY = 96f
        panel.animate().alpha(1f).translationY(0f).setDuration(460).setInterpolator(DecelerateInterpolator()).start()
        findViewById<View>(R.id.topBar).alpha = 0f
        findViewById<View>(R.id.topBar).animate().alpha(1f).setStartDelay(200).setDuration(420).start()
        topIcons.alpha = 1f
        pills.forEachIndexed { i, pair ->
            val tv = pair.second
            tv.alpha = 0f
            tv.translationY = Ui.dp(this, 14).toFloat()
            tv.animate().alpha(1f).translationY(0f).setStartDelay(170L + i * 34L).setDuration(330)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        slider.post { playRow() }
    }

    private fun networkUp(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    @Suppress("DEPRECATION")
    private fun btOn(): Boolean = try { BluetoothAdapter.getDefaultAdapter()?.isEnabled == true } catch (_: Exception) { false }

    override fun onBackPressed() {
        if (remoteOpen) closeRemote() else if (quickOpen) closeQuick()
        /* launcher: otherwise Back does nothing */
    }
}
