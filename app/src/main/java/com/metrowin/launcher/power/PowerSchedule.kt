package com.metrowin.launcher.power

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.datasense.DataLimitWatch
import java.time.Instant
import java.time.ZoneId

/** What the power screen can ask of the phone, as the program and its arguments (never a line for a shell). */
enum class PowerKind(val args: Array<String>) {
    Shutdown(arrayOf("svc", "power", "shutdown")),
    Restart(arrayOf("svc", "power", "reboot")),
    Recovery(arrayOf("svc", "power", "reboot", "recovery")),
    Bootloader(arrayOf("svc", "power", "reboot", "bootloader")),
}

/**
 * The scheduled power off or restart (a restart at night, say): one alarm of Android a minute before, a notification with "cancel", and the command through
 * Shizuku at the hour. Off until the user turns it on. When Shizuku does not run at that hour nothing happens, and a notification says so.
 */
object PowerSchedule {
    const val WARN_MS = 60_000L
    const val ACTION_WARN = "power.schedule.warn"
    const val ACTION_DO = "power.schedule.do"
    const val ACTION_CANCEL = "power.schedule.cancel"
    const val EXTRA_AT = "at"
    private const val CHANNEL = "power_schedule"
    private const val ID = 0x5057

    private fun prefs(context: Context) = Prefs.open(context, Prefs.SHIZUKU)

    fun on(context: Context) = prefs(context).getBoolean("ps_on", false)
    fun hour(context: Context) = prefs(context).getInt("ps_hour", 3).coerceIn(0, 23)
    fun minute(context: Context) = prefs(context).getInt("ps_min", 0).coerceIn(0, 59)

    /** Restart (false) or shutdown (true). */
    fun shutdown(context: Context) = prefs(context).getBoolean("ps_shutdown", false)

    fun set(context: Context, on: Boolean = on(context), hour: Int = hour(context), minute: Int = minute(context), shutdown: Boolean = shutdown(context)) {
        prefs(context).edit { putBoolean("ps_on", on); putInt("ps_hour", hour); putInt("ps_min", minute); putBoolean("ps_shutdown", shutdown) }
        plan(context)
    }

    /** The first moment at [hour]:[minute] of the zone that is after [after]. */
    fun next(after: Long, hour: Int, minute: Int, zone: ZoneId): Long {
        val day = Instant.ofEpochMilli(after).atZone(zone)
        var at = day.toLocalDate().atTime(hour, minute).atZone(zone)
        if (at.toInstant().toEpochMilli() <= after) at = at.toLocalDate().plusDays(1).atTime(hour, minute).atZone(zone)
        return at.toInstant().toEpochMilli()
    }

    private fun intent(context: Context, action: String, at: Long = 0L, flags: Int = 0) = PendingIntent.getBroadcast(
        context, action.hashCode(), Intent(context, PowerScheduleReceiver::class.java).setAction(action).putExtra(EXTRA_AT, at),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE or flags,
    )

    private fun exact(context: Context) = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    private fun setAlarm(context: Context, at: Long, action: String, target: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = intent(context, action, target)
        runCatching {
            if (exact(context)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    /** Sets the warning of the next run (or takes the alarms away when the schedule is off). [after] skips what is already gone or cancelled. */
    fun plan(context: Context, after: Long = System.currentTimeMillis()) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarms.cancel(intent(context, ACTION_WARN)); alarms.cancel(intent(context, ACTION_DO)) }
        if (!on(context)) return
        val at = next(after, hour(context), minute(context), ZoneId.systemDefault())
        setAlarm(context, maxOf(at - WARN_MS, System.currentTimeMillis() + 1_000L), ACTION_WARN, at)
    }

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, title: String, text: String, cancelAt: Long? = null) {
        if (!DataLimitWatch.canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.bx_ps_channel), NotificationManager.IMPORTANCE_HIGH))
        val builder = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
        if (cancelAt != null) {
            builder.addAction(0, context.getString(R.string.bx_ps_cancel), intent(context, ACTION_CANCEL, cancelAt)).setTimeoutAfter(WARN_MS + 5_000L)
        }
        runCatching { NotificationManagerCompat.from(context).notify(ID, builder.build()) }
    }

    internal fun warn(context: Context, at: Long) {
        if (!on(context)) return
        val kind = if (shutdown(context)) R.string.bx_ps_shutdown_in else R.string.bx_ps_restart_in
        notify(context, context.getString(R.string.bx_ps_title), context.getString(kind), cancelAt = at)
        setAlarm(context, maxOf(at, System.currentTimeMillis() + 1_000L), ACTION_DO, at)
    }

    /** Blocking: off the main thread. */
    internal fun run(context: Context, at: Long) {
        if (!on(context)) return
        val kind = if (shutdown(context)) PowerKind.Shutdown else PowerKind.Restart
        // The next run is planned first: a restart ends this process.
        plan(context, at)
        val result = ShizukuShell.run(kind.args, timeoutMs = 10_000L)
        if (!result.ok) notify(context, context.getString(R.string.bx_ps_title), context.getString(R.string.bx_ps_failed))
    }

    internal fun cancel(context: Context, at: Long) {
        runCatching { context.getSystemService(AlarmManager::class.java)?.cancel(intent(context, ACTION_DO)) }
        runCatching { NotificationManagerCompat.from(context).cancel(ID) }
        plan(context, at)
    }
}

/** The alarms of the scheduled power off, and their setting again after a reboot (Android forgets them: a nightly restart depends on it). */
class PowerScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val at = intent.getLongExtra(PowerSchedule.EXTRA_AT, 0L)
        val result = goAsync()
        Thread {
            try {
                when (intent.action) {
                    PowerSchedule.ACTION_WARN -> PowerSchedule.warn(app, at)
                    PowerSchedule.ACTION_DO -> PowerSchedule.run(app, at)
                    PowerSchedule.ACTION_CANCEL -> PowerSchedule.cancel(app, at)
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> PowerSchedule.plan(app)
                }
            } finally {
                result.finish()
            }
        }.start()
    }
}
