package com.arun.aurora

import android.content.Context

enum class Theme(val key: String, val title: String, val accent: Int) {
    AURORA("aurora", "Night Sky", 0xFF8AA4FF.toInt()),
    SNOW("snow", "Snowfall", 0xFF9AD4FF.toInt()),
    GARDEN("garden", "Dusk Garden", 0xFFE9A6C4.toInt()),
    CITY("city", "City Lights", 0xFFFFB75E.toInt()),
    OCEAN("ocean", "Ocean Sunset", 0xFFFF9E7A.toInt()),
    FOREST("forest", "Misty Forest", 0xFF7EE0B0.toInt()),
    AURORA_BOREALIS("borealis", "Aurora Borealis", 0xFF5CE1B8.toInt()),
    DESERT("desert", "Desert Dunes", 0xFFE8C07A.toInt()),
    SPACE("space", "Deep Space", 0xFFB39DFF.toInt()),
    PHOTO("photo", "My Photo", 0xFFFFD166.toInt())
}

object ThemeManager {
    fun current(ctx: Context): Theme {
        val k = ctx.getSharedPreferences("aurora", Context.MODE_PRIVATE).getString("theme", "snow")
        return Theme.values().firstOrNull { it.key == k } ?: Theme.SNOW
    }

    fun set(ctx: Context, t: Theme) {
        ctx.getSharedPreferences("aurora", Context.MODE_PRIVATE).edit().putString("theme", t.key).apply()
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("aurora", Context.MODE_PRIVATE)
    fun animated(c: Context) = sp(c).getBoolean("anim", true)
    fun setAnimated(c: Context, v: Boolean) = sp(c).edit().putBoolean("anim", v).apply()
    fun sounds(c: Context) = sp(c).getBoolean("sounds", false)
    fun setSounds(c: Context, v: Boolean) = sp(c).edit().putBoolean("sounds", v).apply()
    fun intro(c: Context) = sp(c).getBoolean("intro", true)
    fun setIntro(c: Context, v: Boolean) = sp(c).edit().putBoolean("intro", v).apply()
    fun mouse(c: Context) = sp(c).getBoolean("mouse", true)
    fun setMouse(c: Context, v: Boolean) = sp(c).edit().putBoolean("mouse", v).apply()
    fun reading(c: Context) = sp(c).getBoolean("reading", false)
    fun setReading(c: Context, v: Boolean) = sp(c).edit().putBoolean("reading", v).apply()
    fun brightness(c: Context) = sp(c).getInt("brightness", 100)
    fun setBrightness(c: Context, v: Int) = sp(c).edit().putInt("brightness", v.coerceIn(30, 100)).apply()
    fun lightUi(c: Context) = sp(c).getBoolean("light", false)
    fun setLightUi(c: Context, v: Boolean) = sp(c).edit().putBoolean("light", v).apply()
    fun lang(c: Context) = sp(c).getString("lang", "en") ?: "en"
    fun setLang(c: Context, v: String) = sp(c).edit().putString("lang", v).apply()
    fun fastStart(c: Context) = sp(c).getBoolean("faststart", true)
    fun setFastStart(c: Context, v: Boolean) = sp(c).edit().putBoolean("faststart", v).apply()
    fun gameLevel(c: Context, game: String) = sp(c).getInt("lv_$game", 3)
    fun setGameLevel(c: Context, game: String, v: Int) = sp(c).edit().putInt("lv_$game", v).apply()
    fun bookPos(c: Context, path: String) = sp(c).getInt("book_" + path.hashCode(), 0)
    fun setBookPos(c: Context, path: String, v: Int) = sp(c).edit().putInt("book_" + path.hashCode(), v).apply()
}
