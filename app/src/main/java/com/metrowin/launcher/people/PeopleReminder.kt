package com.metrowin.launcher.people

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrowin.launcher.R
import java.time.LocalDate
import java.time.ZonedDateTime

/** The alarm of the birthday notifications: one at a time, set for the next 8:00 (and 20:00 for the day before when asked), and set again each time it rings. */
object PeopleReminder {
    private const val ACTION = "com.metrowin.launcher.people.BIRTHDAY"
    private const val EXTRA_EVE = "eve"
    private const val CHANNEL = "people_birthdays"

    private fun pending(context: Context, eve: Boolean): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, BirthdayReceiver::class.java).setAction(ACTION).putExtra(EXTRA_EVE, eve), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Sets the next alarm when the reminders are on; takes it away when they are off. Inexact on purpose: a birthday does not need the second, and no special right is asked. */
    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val prefs = PeoplePrefs(context)
        manager.cancel(pending(context, false))
        manager.cancel(pending(context, true))
        if (!prefs.birthdayReminder) return
        val (at, eve) = PeopleTools.nextReminder(ZonedDateTime.now(), prefs.birthdayEve)
        runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending(context, eve)) }
    }

    /** Tells who has a birthday: today for the morning alarm, tomorrow for the evening one. The lock screen shows no name. */
    @android.annotation.SuppressLint("MissingPermission") // a refusal of the notification right is caught below
    internal fun notify(context: Context, eve: Boolean) {
        val people = PeopleRepo.read(context).people
        val names = PeopleTools.reminders(people, LocalDate.now(), eve).filter { (it.second == 1) == eve }.map { it.first }
        if (names.isEmpty()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.pp_rem_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val title = context.getString(if (eve) R.string.pp_rem_tomorrow else R.string.pp_rem_today)
        val open = Intent(context, PeopleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also { i -> names.singleOrNull()?.let { i.putExtra(PeopleActivity.EXTRA_KEY, it.key) } }
        val public = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).build()
        val note = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).setContentText(names.joinToString(", ") { it.name })
            .setContentIntent(PendingIntent.getActivity(context, if (eve) 1 else 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public).build()
        // Without the right to post notifications there is nothing to show; the option asks for it when it is turned on.
        runCatching { NotificationManagerCompat.from(context).notify(CHANNEL.hashCode() + if (eve) 1 else 0, note) }
    }
}

/** Rings for the birthdays, and sets the alarm again after a reboot or an update of the launcher. */
class BirthdayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        val eve = intent.getBooleanExtra("eve", false)
        val fired = intent.action == "com.metrowin.launcher.people.BIRTHDAY"
        // The contacts are read off the main thread.
        Thread {
            try {
                if (fired && PeoplePrefs(app).birthdayReminder) PeopleReminder.notify(app, eve)
                PeopleReminder.schedule(app)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
