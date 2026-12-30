package de.mox.foodlog

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import de.mox.foodlog.data.llm.RunnerState

/** Keeps the process (and its network access) alive while a meal analysis runs with the screen off or another app in front. */
class AnalysisService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = AnalysisNotifications.working(this)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(AnalysisNotifications.WORKING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(AnalysisNotifications.WORKING_ID, notification)
        }
        synchronized(lock) {
            starting = false
            // The analysis already ended while the service was still starting.
            if (stopWanted) stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private val lock = Any()
        private var starting = false
        private var stopWanted = false

        fun start(context: Context) = synchronized(lock) {
            stopWanted = false
            starting = runCatching { ContextCompat.startForegroundService(context, Intent(context, AnalysisService::class.java)) }.isSuccess
        }

        /**
         * Stopping a service that has not reached startForeground() yet makes Android kill the app (an analysis without
         * a key fails within milliseconds), so in that case the service stops itself once it is up.
         */
        fun stop(context: Context): Unit = synchronized(lock) {
            if (starting) stopWanted = true else context.stopService(Intent(context, AnalysisService::class.java))
        }
    }
}

object AnalysisNotifications {
    const val WORKING_ID = 1001
    const val RESULT_ID = 1002
    const val EXTRA_OPEN_ADD = "open_add"
    private const val CH_WORK = "analysis_work"
    private const val CH_RESULT = "analysis_result"

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_WORK, context.getString(R.string.notif_channel_work), NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, context.getString(R.string.notif_channel_result), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_ADD, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun working(context: Context): Notification {
        ensureChannels(context)
        return NotificationCompat.Builder(context, CH_WORK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_working))
            .setContentText(context.getString(R.string.notif_working_text))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(context))
            .build()
    }

    /** "Result ready" (or failed) while the app is not in front. */
    fun finished(context: Context, state: RunnerState) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannels(context)
        val ok = state is RunnerState.Done
        val n = NotificationCompat.Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(if (ok) R.string.notif_done else R.string.notif_failed))
            .setContentText(context.getString(if (ok) R.string.notif_done_text else R.string.notif_failed_text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(RESULT_ID, n)
    }

    fun clearResult(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(RESULT_ID)
    }
}
