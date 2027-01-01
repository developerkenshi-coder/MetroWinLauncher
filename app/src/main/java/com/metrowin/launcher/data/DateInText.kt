package com.metrowin.launcher.data

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.metrowin.launcher.calendar.CalendarActivity
import com.metrowin.launcher.todo.SpokenDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The first date or time said in a message ("tomorrow at 3", "12/03 ore 10:30", "March 5 at 3pm", "5. März um 15 Uhr"), to make an event of it.
 * [WhenParser] reads Italian and English with numeric dates; [SpokenDate] the six languages of the launcher. Pure, so it is tested.
 */
object DateInText {
    /** [start] in milliseconds; for an [allDay] event (a day with no hour said) it is the midnight UTC of that day, as the calendar counts them. */
    data class Found(val start: Long, val allDay: Boolean)

    private const val MAX_TEXT = 6_000
    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 86_400_000L

    // A day written in numbers ("12/03") is read only by [WhenParser]; without one, [SpokenDate] goes first because it knows more languages.
    private val NUMERIC = Regex("""\b\d{1,2}/\d{1,2}\b|\b\d{4}-\d{1,2}-\d{1,2}\b""")

    fun find(text: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): Found? {
        val sample = text.take(MAX_TEXT)
        if (sample.isBlank()) return null
        val local = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        fun words(): Found? = WhenParser.parse(sample, local)?.let { if (it.hasTime) Found(it.at.atZone(zone).toInstant().toEpochMilli(), false) else Found(utcMidnight(it.at.toLocalDate()), true) }
        fun spoken(): Found? = SpokenDate.parse(sample, now, zone, allDayWhenNoTime = true).takeIf { it.due != 0L }?.let {
            if (it.allDay) Found(utcMidnight(Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate()), true) else Found(it.due, false)
        }
        return if (NUMERIC.containsMatchIn(sample)) words() ?: spoken() else spoken() ?: words()
    }

    private fun utcMidnight(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** The form of the calendar of the launcher, filled in with the date [found], the [title] and the [notes]. */
    fun intent(context: Context, found: Found, title: String, notes: String): Intent =
        Intent(context, CalendarActivity::class.java).setAction(Intent.ACTION_INSERT)
            .putExtra(CalendarContract.Events.TITLE, title.trim().take(80))
            .putExtra(CalendarContract.Events.DESCRIPTION, notes.trim().take(1_000))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, found.start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, found.start + if (found.allDay) DAY_MS else HOUR_MS)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, found.allDay)
}
