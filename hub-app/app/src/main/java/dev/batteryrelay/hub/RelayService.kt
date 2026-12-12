package dev.batteryrelay.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * The hub: holds the Bluetooth link, decodes readings, and uploads them every [UPLOAD_INTERVAL_SECONDS].
 * Runs as a foreground service so Android does not stop it in the background.
 */
class RelayService : Service() {
    private var link: BleLink? = null
    private var worker: ScheduledExecutorService? = null
    private var latest: Reading? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = Settings.load(this)
        if (!settings.isComplete) { stopSelf(); return START_NOT_STICKY }

        startForeground(NOTIFICATION_ID, notification("starting"), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (link != null) return START_STICKY

        val decoder = FrameDecoder()
        val uploader = Uploader(settings)

        link = BleLink(this, settings.deviceAddress,
            onBytes = { bytes -> decoder.feed(bytes)?.let { latest = it } },
            onStatus = { status -> update(status) }
        ).also { it.start() }

        worker = Executors.newSingleThreadScheduledExecutor().also { executor ->
            executor.scheduleWithFixedDelay({
                latest?.let { uploader.enqueue(it); latest = null }
                val ok = uploader.flush()
                update(if (ok) "online" else "internet unavailable, retrying")
            }, UPLOAD_INTERVAL_SECONDS, UPLOAD_INTERVAL_SECONDS, TimeUnit.SECONDS)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        link?.stop(); link = null
        worker?.shutdownNow(); worker = null
    }

    private fun update(text: String) =
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))

    private fun notification(text: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Battery relay", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Battery relay")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "relay"
        const val NOTIFICATION_ID = 1
        const val UPLOAD_INTERVAL_SECONDS = 15L
    }
}
