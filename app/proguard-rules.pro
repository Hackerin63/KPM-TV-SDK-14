# Keep the launcher components that Android starts by name.
-keep class com.arun.aurora.MainActivity { *; }
-keep class com.arun.aurora.KpmApp { *; }
-keep class com.arun.aurora.BootReceiver { *; }
-keep class com.arun.aurora.LiveWallpaperView { *; }
-dontwarn org.jetbrains.annotations.**
