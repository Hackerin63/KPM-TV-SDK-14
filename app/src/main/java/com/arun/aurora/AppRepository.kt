package com.arun.aurora

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

// type: 0 = tools, 1 = media, 2 = games
data class AppEntry(val pkg: String, val label: String, val component: ComponentName, val type: Int = 0)

// One tile in the menu: an installed app or a built-in entry (game / input / bookmark / browser ...)
data class Item(
    val id: String,
    val label: String,
    val app: AppEntry? = null,
    val badge: String? = null,
    val c1: Int = 0,
    val c2: Int = 0
)

class AppRepository(private val ctx: Context) {
    companion object {
        @Volatile var cache: List<AppEntry>? = null
        private val lock = Any()
        private val main = Handler(Looper.getMainLooper())
        private val io = Executors.newSingleThreadExecutor { r ->
            Thread(r, "kpm-apps").apply { priority = Thread.MIN_PRIORITY + 1 }
        }
        private var queued = false
        private val pendingReady = ArrayList<() -> Unit>()
        private val mediaWords = listOf("youtube", "vlc", "netflix", "video", "music", "livetv", "iptv",
            "player", "plex", "kodi", "indiatv", "flixfox", "mediatek.wwtv")
    }

    private val pm = ctx.packageManager
    private val prefs = ctx.getSharedPreferences("aurora", Context.MODE_PRIVATE)

    // never touches the package manager, so the UI thread stays free
    fun allApps(): List<AppEntry> = cache ?: emptyList()

    fun isReady(): Boolean = cache != null

    // loads the list once, off the UI thread, then calls back on the UI thread
    fun ensureLoaded(onReady: () -> Unit) {
        if (cache != null) { onReady(); return }
        synchronized(lock) {
            pendingReady.add(onReady)
            if (queued) return
            queued = true
        }
        io.execute {
            try { reload() } catch (_: Throwable) { }
            val callbacks: List<() -> Unit>
            synchronized(lock) {
                callbacks = ArrayList(pendingReady)
                pendingReady.clear()
                queued = false
            }
            main.post {
                for (cb in callbacks) {
                    try { cb() } catch (_: Throwable) { }
                }
            }
        }
    }

    fun reload(): List<AppEntry> {
        synchronized(lock) {
            val l = load()
            cache = l
            return l
        }
    }

    private fun typeOf(pkg: String): Int {
        val ac = try { pm.getApplicationInfo(pkg, 0).category } catch (_: Throwable) { -1 }
        val p = pkg.lowercase()
        return when {
            ac == ApplicationInfo.CATEGORY_GAME || p.contains("game") -> 2
            ac == ApplicationInfo.CATEGORY_VIDEO || ac == ApplicationInfo.CATEGORY_AUDIO ||
                ac == ApplicationInfo.CATEGORY_IMAGE || mediaWords.any { p.contains(it) } -> 1
            else -> 0
        }
    }

    private fun load(): List<AppEntry> {
        val leanback = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val normal = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = ArrayList<android.content.pm.ResolveInfo>(64)
        try { found.addAll(pm.queryIntentActivities(leanback, 0)) } catch (_: Throwable) { }
        try { found.addAll(pm.queryIntentActivities(normal, 0)) } catch (_: Throwable) { }
        val seen = HashSet<String>(found.size)
        val out = ArrayList<AppEntry>(found.size)
        for (ri in found) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == ctx.packageName) continue
            if (!seen.add(pkg)) continue
            val label = try { ri.loadLabel(pm).toString() } catch (_: Throwable) { pkg }
            out.add(AppEntry(pkg, label, ComponentName(pkg, ai.name), typeOf(pkg)))
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    private fun favs(): Set<String> = prefs.getStringSet("favs", emptySet()) ?: emptySet()
    private fun recents(): List<String> =
        prefs.getString("recents", "")!!.split(",").filter { it.isNotBlank() }

    fun isFavorite(pkg: String) = pkg in favs()

    fun favorites(all: List<AppEntry>) = all.filter { it.pkg in favs() }
    fun recent(all: List<AppEntry>): List<AppEntry> =
        recents().mapNotNull { p -> all.firstOrNull { it.pkg == p } }

    fun toggleFavorite(pkg: String) {
        val s = favs().toMutableSet()
        if (!s.add(pkg)) s.remove(pkg)
        prefs.edit().putStringSet("favs", s).apply()
    }

    fun recordLaunch(pkg: String) {
        val l = (listOf(pkg) + recents().filter { it != pkg }).take(10)
        prefs.edit().putString("recents", l.joinToString(",")).apply()
    }
}
