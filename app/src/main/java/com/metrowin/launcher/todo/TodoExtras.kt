package com.metrowin.launcher.todo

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
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.notifications.AlertReceiver
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Where "later" puts a reminder that rang. */
enum class Snooze {
    Ten, Hour, Evening, Morning;

    /** The moment (epoch milliseconds) a reminder snoozed at [now] rings again. */
    fun until(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val later = when (this) {
            Ten -> at.plusMinutes(10)
            Hour -> at.plusHours(1)
            Evening -> Reminders.quickTime(Reminders.QuickTime.ThisEvening, at)
            Morning -> Reminders.quickTime(Reminders.QuickTime.TomorrowMorning, at)
        }
        return later.atZone(zone).toInstant().toEpochMilli()
    }
}

/** One work period and one rest of the timer of the focus page, in seconds. */
object Pomodoro {
    const val WORK = 25 * 60L
    const val REST = 5 * 60L

    /** The seconds left of a period that ends at [endAt], as seen at [now] (never below 0). */
    fun left(endAt: Long, now: Long): Long = ((endAt - now + 999L) / 1000L).coerceAtLeast(0L)

    /** The whole seconds of [startedAt] to [now], at most one work period (the screen being closed and opened later must not credit hours). */
    fun spent(startedAt: Long, now: Long): Long = ((now - startedAt) / 1000L).coerceIn(0L, WORK)

    /** "25:00" for [seconds]. */
    fun clock(seconds: Long): String = "%d:%02d".format(seconds / 60, seconds % 60)
}

/**
 * A notification at an hour chosen by the user with only the numbers of the day ("3 for today, 1 late"). Off until an hour is chosen; one inexact
 * alarm a day, set again after a reboot, and the text is made when it rings from what is kept.
 */
object TodoDigest {
    const val ACTION = "com.metrowin.launcher.action.TODO_DIGEST"
    private const val CHANNEL = "todo_digest"
    private const val NOTIFICATION = 0x7400_0000

    /** The moment of the next [hour] o'clock after [now]. */
    fun nextAt(now: LocalDateTime, hour: Int): LocalDateTime {
        val today = now.toLocalDate().atTime(hour, 0)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, NOTIFICATION and 0xFFFF, Intent(context, AlertReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets the alarm for the hour in the options, or takes it away when there is none. */
    fun sync(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pending(context)
        manager.cancel(pending)
        val hour = TodoOptionStore(context).load().digestHour
        if (hour !in 0..23) return
        val at = nextAt(LocalDateTime.now(), hour).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
    }

    /** The alarm rang: say the numbers (nothing when there is nothing to say) and set tomorrow's. */
    fun fire(context: Context) {
        if (TodoOptionStore(context).load().digestHour !in 0..23) return
        sync(context)
        val permitted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!permitted) return
        val day = Todos.today(TodoStore(context).load(), System.currentTimeMillis())
        if (day.open + day.late == 0) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.todo_digest_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, TodoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(context.getString(R.string.todo_digest_title))
            .setContentText(context.getString(R.string.todo_digest_text, day.open, day.late))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION, notification) }
    }
}

/** The things to do kept as a file under a password (the sealing of the notes: AES-GCM, key from PBKDF2). */
object TodoSeal {
    fun seal(items: List<TodoItem>, password: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        com.metrowin.launcher.notes.NoteSeal.seal(out, password).use { it.write(Todos.encode(items).toByteArray()) }
        return out.toByteArray()
    }

    fun isSealed(bytes: ByteArray) = com.metrowin.launcher.notes.NoteSeal.isSealed(bytes)

    /** The items in [bytes]; throws [com.metrowin.launcher.notes.SealException] for a wrong password or a damaged file. */
    fun open(bytes: ByteArray, password: String): List<TodoItem> {
        val text = com.metrowin.launcher.notes.NoteSeal.open(bytes.inputStream(), password).use { it.readBytes() }.toString(Charsets.UTF_8)
        return Todos.decode(text).map { it.copy(reminderId = 0L, earlyId = 0L) }
    }
}
