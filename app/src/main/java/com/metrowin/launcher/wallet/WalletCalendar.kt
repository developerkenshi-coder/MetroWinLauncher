package com.metrowin.launcher.wallet

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.metrowin.launcher.calendar.CalEvent
import com.metrowin.launcher.calendar.CalendarRepository

/** A card with a date as an event of the calendar: the name and the place, a reminder before it, never the code. */
object WalletCalendar {
    /** When the event is and how many minutes before it the reminder rings. */
    data class Slot(val start: Long, val end: Long, val allDay: Boolean, val reminderMin: Int)

    private const val DAY_MS = 86_400_000L

    /** The slot of [card]: the time of its event (an hour long, reminder an hour before), or else the last day it is good as a whole day (reminder at nine the day before); null with no date. */
    fun slot(card: Card): Slot? = when {
        card.eventAt != 0L -> Slot(card.eventAt, card.eventAt + 3_600_000L, false, 60)
        card.expiry != 0L -> Slot(card.expiry * DAY_MS, (card.expiry + 1) * DAY_MS, true, 900)
        else -> null
    }

    /** The form of the calendar of the phone, filled in; it needs no permission. */
    fun intent(card: Card): Intent? = slot(card)?.let { s ->
        Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, card.name).putExtra(CalendarContract.Events.EVENT_LOCATION, card.place)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, s.start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, s.end)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, s.allDay)
    }

    /** Writes the event straight into the first calendar that accepts one, with its reminder; false when the permission was not given (the form is the way then) or nothing could be written. Blocking. */
    fun insert(context: Context, card: Card): Boolean {
        val s = slot(card) ?: return false
        val granted = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) return false
        val repo = CalendarRepository(context)
        val calendar = repo.writableCalendars().firstOrNull() ?: return false
        return repo.insert(CalEvent(0L, calendar.id, card.name, s.start, s.end, s.allDay, location = card.place, reminders = listOf(s.reminderMin))) != 0L
    }
}
