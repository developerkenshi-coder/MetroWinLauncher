package com.metrowin.launcher.maps

import android.annotation.SuppressLint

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
            if (exact(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }.isSuccess
    }

    /** Whether Android lets the alarms of the map ring at the exact moment (MT78); when not, they may come a few minutes late. */
    // Before Android 12 the exact alarms need no permission, and the method does not exist.
    fun exact(context: Context): Boolean = android.os.Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    /** The word to tell after an alarm was set: with the notifications off for the app it only vibrates, and without the exact alarms it may come late. */
    fun said(context: Context): Int = when {
        !NotificationManagerCompat.from(context).areNotificationsEnabled() -> R.string.mt5_alarm_no_notif
        exact(context) -> R.string.mp5_alarm_on
        else -> R.string.mt4_alarm_inexact
    }

    /** Whether an alarm with this key is set (the sets of the screen start empty after a restart; the book is the truth). */
    fun isSet(context: Context, key: String): Boolean = AlarmBook.all(context).any { it.key == key }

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

    @SuppressLint("MissingPermission")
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
        val f = file(context)
        val a = try { org.json.JSONArray(f.takeIf { it.isFile }?.readText() ?: "[]") } catch (e: org.json.JSONException) {
            // A damaged file is kept aside, not overwritten by the next put: the alarms in it may still be read by hand.
            runCatching { f.renameTo(java.io.File(f.parentFile, "alarms.bad")) }
            org.json.JSONArray()
        }
        (0 until a.length()).mapNotNull { runCatching { a.getJSONObject(it).let { o -> SetAlarm(o.getString("k"), o.getLong("t"), o.optString("h"), o.optString("x")) } }.getOrNull() }
    }.getOrDefault(emptyList())

    fun save(context: Context, list: List<SetAlarm>) {
        val a = org.json.JSONArray(list.map { org.json.JSONObject().put("k", it.key).put("t", it.at).put("h", it.title).put("x", it.text) })
        AtomicText.write(file(context), a.toString())
    }

    @Synchronized
    fun put(context: Context, key: String, at: Long, title: String, text: String) = save(context, all(context).filter { it.key != key } + SetAlarm(key, at, title, text))

    @Synchronized
    fun remove(context: Context, key: String) { val l = all(context); if (l.any { it.key == key }) save(context, l.filter { it.key != key }) }
}

class TransitAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The permission of the exact alarms given back after it was taken: Android dropped the alarms with it, so those still to come are set again.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) { TransitAlarm.restore(context); return }
        val key = intent.action?.removePrefix("maps.transit.") ?: return
        TransitAlarm.fire(context, key, intent.getStringExtra(TransitAlarm.EXTRA_TITLE).orEmpty(), intent.getStringExtra(TransitAlarm.EXTRA_TEXT).orEmpty())
    }
}
