package com.metrowin.launcher.fdroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.format.Formatter
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R

/**
 * Keeps the process alive while apps are being fetched, so a download goes on with the screen closed, and shows how far it is with a way to pause
 * or cancel (F188, F189). It lives only while a download is on its way: when none is, it stops itself.
 */
class FdDownloadService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    /** What the notification shows now: it is posted again only when this changes, not every second (a job waiting for Android stays the same for long). */
    private var shown = ""
    private val tick = object : Runnable {
        override fun run() {
            val live = live()
            if (live.isEmpty()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
            val n = build(live)
            val key = "${n.extras.getCharSequence(Notification.EXTRA_TITLE)}|${n.extras.getCharSequence(Notification.EXTRA_TEXT)}|${n.extras.getInt(Notification.EXTRA_PROGRESS)}"
            if (key != shown) { shown = key; getSystemService(NotificationManager::class.java)?.notify(ID, n) }
            handler.postDelayed(this, 1000)
        }
    }

    /** From Android 15 the system ends a data sync service after a time limit (about six hours a day): it must stop by itself, or the system stops the app. */
    override fun onTimeout(startId: Int, fgsType: Int) { handler.removeCallbacks(tick); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    /** Jobs that need the service: an install that waits for the user to confirm in the screen of Android does not, and must not keep it (and the phone) busy for hours. */
    private fun live() = FdTransfers.jobs.values.filter { it.active && !it.confirming }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> FdTransfers.pauseAll()
            ACTION_CANCEL -> FdTransfers.cancelAll(this)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.fd_notif_channel), NotificationManager.IMPORTANCE_LOW))
        val live = live()
        androidx.core.app.ServiceCompat.startForeground(this, ID, build(live), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        shown = ""
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }

    private fun build(live: List<FdJob>): Notification {
        val first = live.firstOrNull()
        val text = when {
            first == null -> getString(R.string.fd_notif_done)
            first.phase == FdPhase.Downloading -> getString(R.string.fd_notif_text, first.app.name, first.percent) + if (first.speed > 0) " · " + Formatter.formatShortFileSize(this, first.speed) + "/s" else ""
            else -> first.app.name
        }
        fun action(a: String, label: Int) = NotificationCompat.Action(0, getString(label), PendingIntent.getService(this, a.hashCode(), Intent(this, FdDownloadService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, FdroidActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_fdroid).setColor(accent(this)).setCategory(NotificationCompat.CATEGORY_PROGRESS).setContentTitle(getString(R.string.fd_notif_title, live.size.coerceAtLeast(1)))
            .setContentText(text).setProgress(100, first?.percent ?: 0, first == null || first.total <= 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(action(ACTION_PAUSE, R.string.fd_pause)).addAction(action(ACTION_CANCEL, R.string.fd_cancel)).build()
    }

    companion object {
        private const val ID = 7312
        private const val CHANNEL = "fdroid_downloads"
        private const val ACTION_PAUSE = "com.metrowin.launcher.fdroid.PAUSE"
        private const val ACTION_CANCEL = "com.metrowin.launcher.fdroid.CANCEL"

        /** The accent of the launcher as the colour of the notification, with the one small icon in one colour (FG68). */
        fun accent(context: Context): Int = com.metrowin.launcher.ui.theme.MetroAccents.let { it[com.metrowin.launcher.data.Prefs.main(context).getInt("accent", 4).coerceIn(0, it.lastIndex)] }.toArgb()

        fun ensure(context: Context) { runCatching { ContextCompat.startForegroundService(context, Intent(context, FdDownloadService::class.java)) } }
    }
}
