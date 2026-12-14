KPM TV launcher 1.0  (Android 14 / API 34)
=========================================

Install
1. Copy KPM-TV-1.0.apk to the TV (USB drive or adb install -r KPM-TV-1.0.apk).
2. Open the APK on the TV and allow install from this source.
3. Press Home, pick "KPM TV", then choose Always.

What changed in 1.0
- Android 14 support: targetSdk 34, no legacy storage flag, landscape Home,
  predictive back disabled so the Back key keeps working, image permission added.
- Hang fixed: the installed-app list is read in one background thread now.
  Icons and TV banners are decoded off the UI thread and cached, so focus,
  scroll and the first Home frame no longer block.
- Wallpaper is drawn in layers. The static scene (sky, silhouettes, stars,
  vignette, grain) is baked once into one bitmap; each frame paints only the
  moving air. A frame budget slows the rate on weak chips.
- Ten scenes, all drawn realistically: Night Sky, Snowfall, Dusk Garden,
  City Lights, Ocean Sunset, Misty Forest, Aurora Borealis, Desert Dunes,
  Deep Space, My Photo.
- New focus effects: soft accent glow behind the tile, spring scale, glass
  tiles with a sheen, pill categories filled with the theme accent,
  staggered row entrance, camera shift in the wallpaper, splash subtitle.

Build
gradle assembleDebug      -> app/build/outputs/apk/debug/app-debug.apk
gradle assembleRelease    -> unsigned release APK (add your own keystore)
