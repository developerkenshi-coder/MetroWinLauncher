package com.metrowin.launcher.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/** A notification held back for the summary: only which app it came from and its key, never what it says. */
data class Held(val key: String, val packageName: String)

/** Plain rules of the scheduled summary, apart from Android so they can be tested. */
object DigestRules {
    /** The most notifications kept for one summary: the oldest go first. */
    const val MAX_HELD = 300

    /** The hours of the day (0-23) the summary can be set at. */
    val HOURS = listOf(6, 8, 10, 12, 14, 16, 18, 20, 22)

    /** The next of [hours] after [now]; null with no hours. */
    fun nextAt(now: LocalDateTime, hours: Collection<Int>): LocalDateTime? {
        val valid = hours.filter { it in 0..23 }.distinct().sorted()
        if (valid.isEmpty()) return null
        val today = now.toLocalDate()
        return valid.map { today.atTime(it, 0) }.firstOrNull { it.isAfter(now) } ?: today.plusDays(1).atTime(valid.first(), 0)
    }

    /** [item] added; the same key again (an app updating its notification) takes the place of the old one. */
    fun hold(held: List<Held>, item: Held): List<Held> = (held.filter { it.key != item.key } + item).takeLast(MAX_HELD)

    /** The apps with how many notifications each held, the most first. */
    fun groups(held: List<Held>): List<Pair<String, Int>> =
        held.groupingBy { it.packageName }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value }

    fun encode(held: List<Held>): String = JSONArray().also { a -> held.forEach { a.put(JSONObject().put("k", it.key).put("p", it.packageName)) } }.toString()

    fun decode(text: String?): List<Held> = runCatching {
        val a = JSONArray(text ?: return emptyList())
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Held(o.getString("k"), o.getString("p")) } }
    }.getOrDefault(emptyList())
}

/**
 * The notifications of the apps the user chose are not shown as they come: they wait (the Action Center keeps its copy, so nothing is lost) and one notification
 * at each fixed hour says how many came from which apps. Off until the user turns it on; its own preferences, one inexact alarm of Android for the next hour.
 */
object NotificationDigest {
    const val ACTION = "com.metrowin.launcher.action.NOTIFICATION_DIGEST"
    private const val FILE = "notification_digest"
    private const val CHANNEL = "notification_digest"
    private const val NOTIFICATION = 0x7500_0000
    private const val MAX_LINES = 6

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun on(context: Context) = prefs(context).getBoolean("on", false)

    fun hours(context: Context): List<Int> = prefs(context).getString("hours", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in 0..23 }.distinct().sorted()

    fun apps(context: Context): Set<String> = prefs(context).getStringSet("apps", emptySet()).orEmpty()

    fun setOn(context: Context, on: Boolean) {
        // Turning it on with no hour chosen starts with morning and evening.
        prefs(context).edit { putBoolean("on", on); if (on && hours(context).isEmpty()) putString("hours", "8,18") }
        sync(context)
    }

    fun setHours(context: Context, hours: Collection<Int>) {
        prefs(context).edit { putString("hours", hours.filter { it in 0..23 }.distinct().sorted().joinToString(",")) }
        sync(context)
    }

    fun setApp(context: Context, packageName: String, chosen: Boolean) = prefs(context).edit { putStringSet("apps", if (chosen) apps(context) + packageName else apps(context) - packageName) }

    /** Whether notifications of [packageName] are held now (cheap: the listener asks it for every post). */
    fun holds(context: Context, packageName: String): Boolean = packageName != context.packageName && prefs(context).let { it.getBoolean("on", false) && packageName in it.getStringSet("apps", emptySet()).orEmpty() }

    private fun held(context: Context) = DigestRules.decode(prefs(context).getString("held", null))

    @Synchronized
    fun hold(context: Context, item: Held) = prefs(context).edit { putString("held", DigestRules.encode(DigestRules.hold(held(context), item))) }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, NOTIFICATION and 0xFFFF, Intent(context, AlertReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets the alarm of the next hour, or takes it away when the summary is off. Call it when the choice changes and at boot. */
    fun sync(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.cancel(pending(context))
        if (!on(context)) return
        val at = DigestRules.nextAt(LocalDateTime.now(), hours(context))?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: return
        runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context)) }
    }

    /** The hour came: say what was held (nothing when nothing was) and set the next alarm. */
    fun fire(context: Context) {
        if (!on(context)) return
        sync(context)
        val groups = synchronized(this) { DigestRules.groups(held(context)).also { prefs(context).edit { remove("held") } } }
        val permitted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (groups.isEmpty() || !permitted) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.digest_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val pm = context.packageManager
        fun name(pkg: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        val total = groups.sumOf { it.second }
        val style = NotificationCompat.InboxStyle().also { s -> groups.take(MAX_LINES).forEach { (pkg, n) -> s.addLine("${name(pkg)}: $n") } }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(context.getString(R.string.digest_title))
            .setContentText(context.resources.getQuantityString(R.plurals.digest_text, total, total, groups.size))
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION, notification) }
    }
}
