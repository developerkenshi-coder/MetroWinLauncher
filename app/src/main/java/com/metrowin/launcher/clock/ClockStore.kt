package com.metrowin.launcher.clock

import android.content.Context
import androidx.core.content.edit
import com.metrowin.launcher.data.Prefs

/** What the clock app keeps: alarms, timers, the stopwatch and the chosen cities, in a file of its own. */
class ClockStore(context: Context) {
    private val prefs = Prefs.open(context, Prefs.CLOCK)

    fun alarms() = ClockMath.decodeAlarms(prefs.getString("alarms", "").orEmpty())
    fun saveAlarms(list: List<ClockAlarm>) = prefs.edit { putString("alarms", ClockMath.encodeAlarms(list)) }

    fun timers() = ClockMath.decodeTimers(prefs.getString("timers", "").orEmpty())
    fun saveTimers(list: List<ClockTimer>) = prefs.edit { putString("timers", ClockMath.encodeTimers(list)) }

    fun stopwatch() = ClockMath.decodeStopwatch(prefs.getString("stopwatch", "").orEmpty())
    fun saveStopwatch(s: Stopwatch) = prefs.edit { putString("stopwatch", ClockMath.encodeStopwatch(s)) }

    fun zones() = prefs.getString("zones", "").orEmpty().split(',').filter { it.isNotEmpty() }
    fun saveZones(list: List<String>) = prefs.edit { putString("zones", list.joinToString(",")) }

    /** A number for a new alarm or timer: also the code of its alarm of Android, so it stays within an int. */
    fun nextId(): Long = (prefs.getLong("next_id", 1L)).also { prefs.edit { putLong("next_id", (it + 1) and 0x7FFFFFFFL) } }
}
