package com.metrowin.launcher.datasense

import android.content.Context
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.UsageAccess
import java.time.ZonedDateTime

/**
 * The pause over an app whose time goal of today (see [DataAlerts.timeGoals]) is used up, when the user opens it from the launcher. Only the
 * launcher asks: the app opens as usual from anywhere else. Off until the goals and this option are on; "open anyway" lets the app through for the rest of the day.
 */
internal object TimePause {
    private const val SKIPPED = "pause_skipped"

    /** What the pause says: minutes used today and the goal in minutes. */
    data class Ask(val usedMin: Long, val goalMin: Long)

    /** The goal (minutes) is set and the time used (milliseconds) has reached it. */
    fun reached(goalMin: Long?, usedMs: Long): Boolean = goalMin != null && goalMin > 0 && usedMs >= goalMin * 60_000L

    /** The pause for [packageName], or null when the app opens: options off, no goal, no usage access, goal not reached or let through today. Blocking, but reads Android only for an app that has a goal. */
    fun check(context: Context, packageName: String?, now: ZonedDateTime = ZonedDateTime.now()): Ask? {
        if (packageName == null) return null
        val store = Prefs.open(context, Prefs.DATA_SENSE)
        if (!DsOptions.read(store, Opt.TimeGoals) || !DsOptions.read(store, Opt.TimePause)) return null
        val goal = DataAlerts.timeGoals(store)[packageName] ?: return null
        val day = now.toLocalDate().toEpochDay()
        if (packageName in DataAlerts.told(store, SKIPPED, day) || !UsageAccess.granted(context)) return null
        val from = now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()
        val used = UsageReader(context).screenTime(from, now.toInstant().toEpochMilli(), 500).firstOrNull { it.packageName == packageName }?.millis ?: 0L
        return if (reached(goal, used)) Ask(used / 60_000L, goal) else null
    }

    /** "Open anyway": the app is let through until the end of the day. */
    fun letThrough(context: Context, packageName: String, now: ZonedDateTime = ZonedDateTime.now()) {
        val store = Prefs.open(context, Prefs.DATA_SENSE)
        val day = now.toLocalDate().toEpochDay()
        DataAlerts.saveTold(store, SKIPPED, day, DataAlerts.told(store, SKIPPED, day) + packageName)
    }
}
