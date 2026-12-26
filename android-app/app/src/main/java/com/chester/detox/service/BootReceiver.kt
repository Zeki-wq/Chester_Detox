package com.chester.detox.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chester.detox.data.DetoxStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val store = DetoxStore(context)
        when (intent?.action) {
            Intent.ACTION_TIME_CHANGED -> {
                store.updateClockAnchorAndCheckTamper()
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                store.updateClockAnchorAndCheckTamper()
                DetoxMonitorService.ensureStarted(context)
            }
        }
    }
}
