package com.arun.aurora

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Starting this receiver at boot creates the app process early, so KpmApp preloads the app list
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {}
}
