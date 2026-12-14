package com.arun.aurora

import android.content.Context

// Dark / light colours used by every KPM TV screen
object Palette {
    fun light(c: Context) = Prefs.lightUi(c)
    fun bg(c: Context) = if (light(c)) 0xFFEEF2F9.toInt() else 0xFF0B0F1A.toInt()
    fun text(c: Context) = if (light(c)) 0xFF111827.toInt() else 0xFFF2F5FF.toInt()
    fun sub(c: Context) = if (light(c)) 0xFF475569.toInt() else 0xFFB8C2DD.toInt()
    fun tile(c: Context, focused: Boolean): Int = if (light(c)) (if (focused) 0xFFFFFFFF.toInt() else 0xB3FFFFFF.toInt())
        else (if (focused) 0x40FFFFFF else 0x24FFFFFF)
    fun card(c: Context) = if (light(c)) 0xE6FFFFFF.toInt() else 0xCC121A2C.toInt()
    fun cardLow(c: Context) = if (light(c)) 0xCCFFFFFF.toInt() else 0xB30B1220.toInt()
    fun dialog(c: Context) = if (light(c)) 0xF5FFFFFF.toInt() else 0xE8141B2D.toInt()
}

// English -> Tamil. Whole-string matches first, then phrase replacement for strings with numbers.
object Lang {
    private val exact = hashMapOf(
        "Home" to "முகப்பு", "Media" to "மீடியா", "Games" to "விளையாட்டுகள்", "Browse & Read" to "இணையம் & வாசிப்பு",
        "Tools" to "கருவிகள்", "All Apps" to "அனைத்து ஆப்ஸ்", "Browser" to "உலாவி", "Books" to "புத்தகங்கள்",
        "KPM Settings" to "KPM அமைப்புகள்", "Snake" to "பாம்பு", "Blocks" to "பிளாக்ஸ்", "Car Race" to "கார் பந்தயம்",
        "Highway Rush" to "ஹைவே ரஷ்", "Maze" to "மேஸ் புதிர்", "Breakout" to "பிரேக்அவுட்", "Pong" to "பாங்",
        "Space Shooter" to "ஸ்பேஸ் ஷூட்டர்", "Game" to "விளையாட்டு", "Built-in" to "உள்ளமைந்தது", "Input" to "உள்ளீடு",
        "Bookmark" to "புக்மார்க்", "Saved" to "சேமிக்கப்பட்டது", "Open" to "திற",
        "Add to favorites" to "பிடித்தவையில் சேர்", "Remove from favorites" to "பிடித்தவையிலிருந்து நீக்கு",
        "App info" to "ஆப் தகவல்", "Uninstall" to "நீக்கு", "Remove from Home" to "முகப்பிலிருந்து நீக்கு",
        "Resume" to "தொடர்", "Restart" to "மீண்டும் தொடங்கு", "Quit game" to "வெளியேறு",
        "Back" to "பின்", "Next" to "அடுத்து", "Reload" to "மீண்டும் ஏற்று", "Marks" to "புக்மார்க்ஸ்",
        "History" to "வரலாறு", "Go" to "செல்", "Mouse: ON" to "மவுஸ்: ஆன்", "Mouse: OFF" to "மவுஸ்: ஆஃப்",
        "Download image" to "படத்தைப் பதிவிறக்கு", "Set as wallpaper" to "வால்பேப்பராக அமை",
        "Open image" to "படத்தைத் திற", "Open link" to "இணைப்பைத் திற", "Add link to Home" to "இணைப்பை முகப்பில் சேர்",
        "Download link" to "இணைப்பைப் பதிவிறக்கு", "Clear history" to "வரலாற்றை அழி", "Image" to "படம்",
        "Link" to "இணைப்பு", "Bookmarks" to "புக்மார்க்ஸ்",
        "Zoom  +" to "பெரிதாக்கு +", "Zoom  -" to "சிறிதாக்கு -", "Fit page" to "பக்கத்திற்கு ஏற்ப",
        "Text  A+" to "எழுத்து A+", "Text  A-" to "எழுத்து A-", "Close tools" to "மூடு",
        "Quick settings" to "விரைவு அமைப்புகள்", "Dimmer" to "குறை", "Brighter" to "கூட்டு",
        "Reading mode" to "வாசிப்பு முறை", "Mouse (browser)" to "மவுஸ் (உலாவி)", "Wallpaper motion" to "வால்பேப்பர் அசைவு",
        "Menu sounds" to "மெனு ஒலிகள்", "Wi-Fi" to "வைஃபை", "Bluetooth" to "புளூடூத்", "ON" to "ஆன்", "OFF" to "ஆஃப்",
        "Display" to "திரை", "Sound" to "ஒலி", "Storage" to "சேமிப்பு", "Apps" to "ஆப்ஸ்", "Developer" to "டெவலப்பர்",
        "All Settings" to "அனைத்து அமைப்புகள்", "Launcher Settings" to "லாஞ்சர் அமைப்புகள்",
        "Appearance" to "தோற்றம்", "Wallpaper" to "வால்பேப்பர்", "Startup & Access" to "தொடக்கம் & அணுகல்",
        "System" to "சிஸ்டம்", "About" to "பற்றி", "Dark" to "இருண்ட", "Light" to "ஒளிர்", "UI theme" to "UI தீம்",
        "Language" to "மொழி", "Night Sky" to "இரவு வானம்", "Snowfall" to "பனிப்பொழிவு", "Flower Garden" to "மலர்த்தோட்டம்",
        "Dusk Garden" to "மாலைத் தோட்டம்", "City Lights" to "நகர விளக்குகள்", "Ocean Sunset" to "கடல் மாலை",
        "Misty Forest" to "பனி காடு", "Aurora Borealis" to "வடஒளி வானம்", "Desert Dunes" to "பாலைவன மணல்",
        "Deep Space" to "ஆழ்ந்த விண்வெளி", "Loading apps" to "ஆப்ஸ் ஏற்றப்படுகிறது",
        "My Photo" to "என் படம்", "Wallpaper theme" to "வால்பேப்பர் தீம்",
        "Wallpaper from this TV / USB drive" to "டிவி / USB-யிலிருந்து வால்பேப்பர்",
        "Choose from device" to "சாதனத்திலிருந்து தேர்வு", "From file manager" to "ஃபைல் மேனேஜரிலிருந்து",
        "Brightness" to "ஒளிர்வு", "KPM TV intro" to "KPM TV அறிமுகம்", "Fast start" to "விரைவு தொடக்கம்",
        "Wallpaper animation" to "வால்பேப்பர் அனிமேஷன்", "Mouse cursor (browser)" to "மவுஸ் கர்சர் (உலாவி)",
        "System settings (opens the original TV Settings)" to "சிஸ்டம் அமைப்புகள் (டிவி அமைப்புகளைத் திறக்கும்)",
        "TV picture / display settings" to "டிவி பிக்சர் / திரை அமைப்புகள்", "TV sound settings" to "டிவி ஒலி அமைப்புகள்",
        "Virtual remote" to "மெய்நிகர் ரிமோட்", "Vol +" to "ஒலி +", "Vol -" to "ஒலி -", "Mute" to "ஒலி நிறுத்து",
        "OK" to "சரி", "Inputs" to "உள்ளீடுகள்", "Live TV" to "நேரலை டிவி",
        "Left / Right = turn page     Up = zoom & tools     Back = close" to "இடது / வலது = பக்கம் திருப்பு     மேல் = பெரிதாக்கு & கருவிகள்     Back = மூடு"
    )

    private val phrases = listOf(
        "Press OK for a new maze" to "புதிய மேஸ்க்கு OK அழுத்தவும்", "Press OK to play again" to "மீண்டும் விளையாட OK அழுத்தவும்",
        "Press OK to start" to "தொடங்க OK அழுத்தவும்", "Press OK to retry" to "மீண்டும் முயல OK அழுத்தவும்",
        "Press OK to serve" to "தொடங்க OK அழுத்தவும்", "Back = game menu" to "Back = ஆட்ட மெனு", "Back = menu" to "Back = மெனு",
        "Maze cleared!" to "மேஸ் முடிந்தது!", "No moves left" to "நகர்வுகள் இல்லை", "Game Over" to "ஆட்டம் முடிந்தது",
        "Paused" to "இடைநிறுத்தம்", "Crash!" to "மோதல்!", "You win!" to "வெற்றி!", "Computer wins" to "கணினி வென்றது",
        "Brightness" to "ஒளிர்வு", "Score" to "மதிப்பெண்", "Best" to "சிறந்தது", "Lives" to "உயிர்", "Stage" to "நிலை",
        "Speed" to "வேகம்", "Size" to "அளவு", "Cleared" to "முடிந்தது", "Time" to "நேரம்", "Lines" to "வரிகள்",
        "Zoom" to "பெரிதாக்கம்", "items" to "உருப்படிகள்"
    )

    fun isTamil(c: Context) = Prefs.lang(c) == "ta"

    fun t(c: Context, s: String): String {
        if (!isTamil(c) || s.isEmpty()) return s
        exact[s]?.let { return it }
        var r = s
        for ((k, v) in phrases) if (r.contains(k)) r = r.replace(k, v)
        return r
    }

    fun onOff(c: Context, name: String, on: Boolean) = t(c, name) + ": " + t(c, if (on) "ON" else "OFF")
}
