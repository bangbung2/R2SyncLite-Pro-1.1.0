package com.r2sync.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Menghidupkan ulang foreground sync service setelah perangkat reboot. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("syncOn", false)) return
        val i = Intent(context, SyncService::class.java).setAction("START")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(i)
        } else {
            context.startService(i)
        }
    }
}
