package dev.batteryrelay.viewer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.app.Notification

/** Runs about every 15 minutes in the background and notifies when the battery is low or the hub goes quiet. */
class AlertJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val settings = Settings.load(this)
        if (!settings.isComplete) return false
        Thread {
            try {
                val latest = Api(settings.endpoint, settings.viewKey).latest()
                val condition = AlertPolicy.condition(latest, settings.lowBatteryPercent)
                if (AlertPolicy.shouldNotify(condition, Settings.alertedKey(this))) notify(condition, latest)
                Settings.setAlerted(this, condition)
                jobFinished(params, false)
            } catch (e: Exception) {
                jobFinished(params, true)   // try again later
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    private fun notify(condition: String, latest: Latest) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Battery alerts", NotificationManager.IMPORTANCE_HIGH))
        val text = if (condition == AlertPolicy.HUB_OFFLINE) "The home hub has gone quiet" else "Battery is at ${latest.soc}%"
        manager.notify(1, Notification.Builder(this, CHANNEL).setContentTitle("Battery").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setAutoCancel(true).build())
    }

    companion object {
        private const val CHANNEL = "alerts"
        private const val JOB_ID = 7

        fun schedule(context: Context) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, AlertJob::class.java))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(false)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
}
