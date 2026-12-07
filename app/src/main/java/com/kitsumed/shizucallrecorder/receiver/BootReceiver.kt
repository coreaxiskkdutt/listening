package com.kitsumed.shizucallrecorder.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kitsumed.shizucallrecorder.core.ShizukuController

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        ShizukuController.startMonitor(context.applicationContext)
    }
}
