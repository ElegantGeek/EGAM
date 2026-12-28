package com.accessibilitymanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sp = context.getSharedPreferences("data", 0)
        if (sp.getString("daemon", "").isNullOrEmpty()) return
        if (!sp.getBoolean("boot", true)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(Intent(context, daemonService::class.java))
        } else {
            context.startService(Intent(context, daemonService::class.java))
        }
    }
}