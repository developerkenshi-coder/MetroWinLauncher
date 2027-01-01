package com.metrowin.launcher.clock

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import java.time.ZonedDateTime

/**
 * What the clock app does when it is not on screen: each alarm and each running timer is one alarm clock of Android (no permission,
 * and no battery saving holds it back); the receiver wakes at that moment, rings and sleeps. A reboot, an update, or a change of the
 * time or of the zone sets them again from what is kept.
 */
object ClockAlerts {
    const val CHANNEL_ALARM = "clock_alarm"
    const val CHANNEL_TIMER = "clock_timer"

    const val ACTION_ALARM = "com.metrowin.launcher.action.CLOCK_ALARM"
    const val ACTION_TIMER = "com.metrowin.launcher.action.CLOCK_TIMER"
    const val ACTION_STOP = "com.metrowin.launcher.action.CLOCK_STOP"
    const val ACTION_SNOOZE = "com.metrowin.launcher.action.CLOCK_SNOOZE"

    const val EXTRA_ID = "id"
    const val EXTRA_LABEL = "label"
    const val EXTRA_ALARM = "alarm"
    const val EXTRA_SNOOZED = "snoozed"

    const val SNOOZE_MS = 10 * 60_000L
    private const val ALARM_RING_MS = 10 * 60_000L
    private const val TIMER_RING_MS = 60_000L
    private const val MISSED_MS = 30 * 60_000L
    private const val NOTIFICATION = 0x7300_0000
    private const val SNOOZE_CODE = 0x4000_0000

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun broadcast(context: Context, action: String, code: Int, id: Long, label: String, isAlarm: Boolean, snoozed: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(
            context, code,
            Intent(context, ClockReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id).putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_ALARM, isAlarm).putExtra(EXTRA_SNOOZED, snoozed),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, ClockActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ringScreen(context: Context, id: Long, label: String): PendingIntent =
        PendingIntent.getActivity(
            context, id.toInt(),
            Intent(context, RingActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_LABEL, label).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun setClock(context: Context, at: Long, operation: PendingIntent) {
        runCatching { alarms(context)?.setAlarmClock(AlarmManager.AlarmClockInfo(at, openApp(context)), operation) }
    }

    // --- setting and taking away

    fun schedule(context: Context, alarm: ClockAlarm, now: ZonedDateTime = ZonedDateTime.now()) {
        val operation = broadcast(context, ACTION_ALARM, alarm.id.toInt(), alarm.id, alarm.label, true)
        val next = alarm.nextRing(now)
        if (next == null) alarms(context)?.cancel(operation) else setClock(context, next.toInstant().toEpochMilli(), operation)
    }

    fun cancelAlarm(context: Context, id: Long, alsoStop: Boolean = true) {
        alarms(context)?.cancel(broadcast(context, ACTION_ALARM, id.toInt(), id, "", true))
        alarms(context)?.cancel(broadcast(context, ACTION_ALARM, id.toInt() or SNOOZE_CODE, id, "", true, snoozed = true))
        if (alsoStop) stopRinging(context, id, true)
    }

    fun scheduleTimer(context: Context, timer: ClockTimer) {
        val operation = broadcast(context, ACTION_TIMER, timer.id.toInt(), timer.id, timer.label, false)
        if (timer.running) setClock(context, timer.endAt, operation) else alarms(context)?.cancel(operation)
    }

    fun cancelTimer(context: Context, id: Long) {
        alarms(context)?.cancel(broadcast(context, ACTION_TIMER, id.toInt(), id, "", false))
        stopRinging(context, id, false)
    }

    /** The user said "later": it rings again in [SNOOZE_MS]. */
    fun snooze(context: Context, id: Long, label: String) {
        stopRinging(context, id, true)
        setClock(context, System.currentTimeMillis() + SNOOZE_MS, broadcast(context, ACTION_ALARM, id.toInt() or SNOOZE_CODE, id, label, true, snoozed = true))
    }

    fun stopRinging(context: Context, id: Long, isAlarm: Boolean) {
        NotificationManagerCompat.from(context).cancel(notificationId(id, isAlarm))
    }

    private fun notificationId(id: Long, isAlarm: Boolean) = NOTIFICATION + (id.toInt() and 0xFFFF) + if (isAlarm) 0 else 0x10000

    // --- the moment comes

    fun onAlarm(context: Context, id: Long, label: String, snoozed: Boolean) {
        if (snoozed) return ring(context, id, label, true)
        val store = ClockStore(context)
        val alarm = store.alarms().firstOrNull { it.id == id && it.enabled } ?: return
        // One ring only: the alarm turns itself off; a repeating one is set for its next day.
        if (alarm.days == 0) store.saveAlarms(store.alarms().map { if (it.id == id) it.copy(enabled = false, dueAt = 0L) else it }) else schedule(context, alarm)
        ring(context, id, alarm.label, true)
    }

    fun onTimer(context: Context, id: Long) {
        val store = ClockStore(context)
        val timer = store.timers().firstOrNull { it.id == id && it.running } ?: return
        store.saveTimers(store.timers().map { if (it.id == id) it.reset() else it })
        ring(context, id, timer.label, false)
    }

    /** After a reboot, an update, or a change of the time or the zone: the alarms still to come are set again, the ones that came due while off ring late (within half an hour) or are let go. */
    fun syncAll(context: Context, now: Long = System.currentTimeMillis()) {
        val store = ClockStore(context)
        val zoned = ZonedDateTime.now()
        var changed = false
        val alarmList = store.alarms().map { alarm ->
            when {
                !alarm.enabled -> alarm.also { cancelAlarm(context, it.id, false) }
                alarm.days == 0 && alarm.dueAt in 1..now -> {
                    changed = true
                    if (now - alarm.dueAt <= MISSED_MS) ring(context, alarm.id, alarm.label, true)
                    alarm.copy(enabled = false, dueAt = 0L).also { cancelAlarm(context, it.id, false) }
                }
                else -> alarm.also { schedule(context, it, zoned) }
            }
        }
        if (changed) store.saveAlarms(alarmList)
        val timers = store.timers().map { timer ->
            if (timer.running && timer.endAt <= now) {
                ring(context, timer.id, timer.label, false)
                timer.reset()
            } else timer.also { scheduleTimer(context, it) }
        }
        if (timers != store.timers()) store.saveTimers(timers)
    }

    // --- the sound

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        listOf(
            Triple(CHANNEL_ALARM, R.string.clk_channel_alarm, R.string.clk_channel_alarm_desc),
            Triple(CHANNEL_TIMER, R.string.clk_channel_timer, R.string.clk_channel_timer_desc),
        ).forEach { (id, name, description) ->
            manager.createNotificationChannel(
                NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_HIGH).apply {
                    this.description = context.getString(description)
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), sound)
                    enableVibration(true)
                },
            )
        }
    }

    private fun ring(context: Context, id: Long, label: String, isAlarm: Boolean) {
        ensureChannels(context)
        val canPost = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        if (!canPost) return playAlone(context)
        val title = label.ifBlank { context.getString(if (isAlarm) R.string.clk_alarm_title else R.string.timer_default_label) }
        val builder = NotificationCompat.Builder(context, if (isAlarm) CHANNEL_ALARM else CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(title)
            .setContentText(if (isAlarm) java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date()) else context.getString(R.string.timer_done))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setTimeoutAfter(if (isAlarm) ALARM_RING_MS else TIMER_RING_MS)
            .addAction(0, context.getString(R.string.timer_stop), broadcast(context, ACTION_STOP, id.toInt(), id, label, isAlarm))
        if (isAlarm) {
            builder.setOngoing(true).setContentIntent(ringScreen(context, id, label)).setFullScreenIntent(ringScreen(context, id, label), true)
                .addAction(0, context.getString(R.string.clk_snooze), broadcast(context, ACTION_SNOOZE, id.toInt(), id, label, true))
        } else builder.setAutoCancel(true).setContentIntent(openApp(context))
        val notification = builder.build().apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { NotificationManagerCompat.from(context).notify(notificationId(id, isAlarm), notification) }
    }

    /** Notifications are off for the launcher: an alarm in silence is of no use, so the sound plays by itself for a few seconds. */
    private fun playAlone(context: Context) {
        val ringtone = RingtoneManager.getRingtone(context.applicationContext, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: return) ?: return
        ringtone.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        runCatching { ringtone.play() }
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { ringtone.stop() } }, 8_000L)
    }
}

/** Wakes at the moment of an alarm or a timer, on the buttons of its notification, and when the phone starts or the time changes. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ClockAlerts.EXTRA_ID, 0L)
        val label = intent.getStringExtra(ClockAlerts.EXTRA_LABEL).orEmpty()
        val isAlarm = intent.getBooleanExtra(ClockAlerts.EXTRA_ALARM, true)
        when (intent.action) {
            ClockAlerts.ACTION_ALARM -> ClockAlerts.onAlarm(context, id, label, intent.getBooleanExtra(ClockAlerts.EXTRA_SNOOZED, false))
            ClockAlerts.ACTION_TIMER -> ClockAlerts.onTimer(context, id)
            ClockAlerts.ACTION_STOP -> ClockAlerts.stopRinging(context, id, isAlarm)
            ClockAlerts.ACTION_SNOOZE -> ClockAlerts.snooze(context, id, label)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> ClockAlerts.syncAll(context)
        }
    }
}
