package com.metrowin.launcher.fdroid

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.metrowin.launcher.R

/**
 * After the phone started (FD14): the downloads that were under way come back as paused only when the mini app is opened. When the switch is on, one
 * notification says how many wait; a touch opens the page of the downloads. Nothing is started, fetched or installed here.
 */
class FdBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching { FdBoot.tell(context) }
    }
}

object FdBoot {
    private const val NOTIFICATION = 7317

    /** How many downloads to tell of: none when the switch is off or in private mode (what was fetched is not told then). */
    fun waiting(on: Boolean, privateMode: Boolean, pending: Int) = if (on && !privateMode) pending else 0

    fun tell(context: Context) {
        val store = FdStore(context)
        val n = waiting(store.on(FdOption.ResumeNotice), store.on(FdOption.PrivateMode), store.pending().size)
        if (n <= 0 || !FdBackground.canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(FdBackground.CHANNEL, context.getString(R.string.fd_notif_updates_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context, 5, Intent(context, FdroidActivity::class.java).putExtra(FdroidActivity.EXTRA_PAGE, 5).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, FdBackground.CHANNEL).setSmallIcon(R.drawable.ic_stat_fdroid).setColor(FdDownloadService.accent(context))
                .setContentTitle(context.resources.getQuantityString(R.plurals.fd_notif_resume, n, n)).setContentText(context.getString(R.string.fd_notif_resume_text))
                .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET).build(),
        )
    }
}
