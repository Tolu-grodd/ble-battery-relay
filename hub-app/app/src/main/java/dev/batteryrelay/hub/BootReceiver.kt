package dev.batteryrelay.hub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the relay after the phone reboots (for example after a power cut). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Settings.load(context).isComplete) {
            context.startForegroundService(Intent(context, RelayService::class.java))
        }
    }
}
