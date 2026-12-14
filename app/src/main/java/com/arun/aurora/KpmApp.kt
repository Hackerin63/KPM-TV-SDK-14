package com.arun.aurora

import android.app.Application

// Warms the app list in the background as soon as the process starts (also at TV boot)
class KpmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread {
            try { AppRepository(this).reload() } catch (_: Exception) {}
        }.start()
    }
}
