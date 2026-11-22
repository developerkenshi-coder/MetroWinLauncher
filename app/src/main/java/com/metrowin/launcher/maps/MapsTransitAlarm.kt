package com.metrowin.launcher.maps

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrowin.launcher.R

/**
 * The reminders and the stop alerts of a public transport trip. They are alarms of Android set on the phone from the times of the trip: nothing is sent to anyone
 * and nothing runs in between (the receiver wakes at the moment, vibrates and shows a notification). The times are those of the answer when it was asked for.
 */
internal object TransitAlarm {
    private const val CHANNEL = "maps_transit"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"

    private fun intent(context: Context, key: String, title: String = "", text: String = "") = PendingIntent.getBroadcast(
        context, key.hashCode(), Intent(context, TransitAlarmReceiver::class.java).setAction("maps.transit.$key").putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The moments are absolute (the instants of the answer), so a change of summer time or of zone moves nothing (MT74). */
    private fun schedule(context: Context, key: String, at: Long, title: String, text: String): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        return runCatching {
            val pending = intent(context, key, title, text)
            if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }.isSuccess
    }

    /** Whether Android lets the alarms of the map ring at the exact moment (MT78); when not, they may come a few minutes late. */
    fun exact(context: Context): Boolean = context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    /** False when the moment is gone or Android does not let the alarm be set. The alarm is also written down, to be set again after a reboot. */
    fun set(context: Context, key: String, at: Long, title: String, text: String): Boolean {
        if (at <= System.currentTimeMillis()) return false
        if (!schedule(context, key, at, title, text)) return false
        AlarmBook.put(context, key, at, title, text)
        return true
    }

    fun cancel(context: Context, key: String) {
        runCatching { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context, key)) }
        AlarmBook.remove(context, key)
    }

    /** After a reboot or an update (Android drops the alarms): those still to come are set again, the others forgotten. How many are set. */
    fun restore(context: Context, now: Long = System.currentTimeMillis()): Int {
        val future = AlarmBook.all(context).filter { it.at > now }
        AlarmBook.save(context, future)
        return future.count { schedule(context, it.key, it.at, it.title, it.text) }
    }

    internal fun fire(context: Context, key: String, title: String, text: String) {
        AlarmBook.remove(context, key)
        runCatching {
            val vibrator = context.getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 800), -1))
        }
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.mp5_channel), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        val open = PendingIntent.getActivity(context, 0, Intent(context, MapsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        // Without the permission of notifications the vibration above is all there is.
        runCatching { NotificationManagerCompat.from(context).notify(key.hashCode(), notification) }
    }
}

/** The alarms set and not yet rung (MT78), in a file of the map: the key, the moment, the words of the notification. Nothing else about the trip. */
internal class SetAlarm(val key: String, val at: Long, val title: String, val text: String)

internal object AlarmBook {
    private fun file(context: Context) = java.io.File(mapsDir(context), "alarms.json")

    fun all(context: Context): List<SetAlarm> = runCatching {
        val a = org.json.JSONArray(file(context).takeIf { it.isFile }?.readText() ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> SetAlarm(o.getString("k"), o.getLong("t"), o.optString("h"), o.optString("x")) } }
    }.getOrDefault(emptyList())

    fun save(context: Context, list: List<SetAlarm>) {
        val a = org.json.JSONArray(list.map { org.json.JSONObject().put("k", it.key).put("t", it.at).put("h", it.title).put("x", it.text) })
        AtomicText.write(file(context), a.toString())
    }

    fun put(context: Context, key: String, at: Long, title: String, text: String) = save(context, all(context).filter { it.key != key } + SetAlarm(key, at, title, text))

    fun remove(context: Context, key: String) { val l = all(context); if (l.any { it.key == key }) save(context, l.filter { it.key != key }) }
}

class TransitAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { TransitAlarm.restore(context); return }
        val key = intent.action?.removePrefix("maps.transit.") ?: return
        TransitAlarm.fire(context, key, intent.getStringExtra(TransitAlarm.EXTRA_TITLE).orEmpty(), intent.getStringExtra(TransitAlarm.EXTRA_TEXT).orEmpty())
    }
}
