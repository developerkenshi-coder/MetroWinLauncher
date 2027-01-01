package com.metrowin.launcher.news

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.data.NewsData
import com.metrowin.launcher.data.NewsItem

/** The notification of new articles of a source the user chose (its own channel). It runs in the reading of the background of [NewsRefresh]; nothing stays on. */
object NewsNotice {
    const val CHANNEL = "news_new"
    private const val MAX_SEEN = 300

    /** The items of [items] whose link the last check did not see; none on the first check ([seen] null), which only learns what is there. */
    fun fresh(items: List<NewsItem>, seen: Set<String>?): List<NewsItem> = if (seen == null) emptyList() else items.filter { it.link !in seen }

    /** Blocking. Tells of what [data] (a reading of [source]) brought that the last check had not seen, without the muted words, and remembers what it saw. */
    fun after(context: Context, hub: NewsHub, source: NewsSourceDef, data: NewsData, muted: List<String>) {
        val fresh = NewsFilter.hide(fresh(data.items, hub.noticed(source.id)), muted)
        hub.setNoticed(source.id, data.items.take(MAX_SEEN).map { it.link }.toSet())
        // Without the permission of notifications there is no way to tell the user: nothing is shown.
        if (fresh.isNotEmpty() && NotificationManagerCompat.from(context).areNotificationsEnabled()) show(context, source, fresh)
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, source: NewsSourceDef, fresh: List<NewsItem>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.nws_notify_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, source.id.hashCode(), Intent(context, NewsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val first = fresh.first().title
        val text = if (fresh.size == 1) first else context.getString(R.string.nws_notify_text, fresh.size, first)
        val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(source.name)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_RECOMMENDATION).build()
        runCatching { NotificationManagerCompat.from(context).notify(source.id.hashCode(), notification) }
    }
}
