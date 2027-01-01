package com.metrowin.launcher

import android.app.Application
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.calendar.Birthdays
import com.metrowin.launcher.calendar.CalEvent
import com.metrowin.launcher.calendar.CalendarLinks
import com.metrowin.launcher.calendar.CalendarOptions
import com.metrowin.launcher.calendar.CalendarPdf
import com.metrowin.launcher.calendar.CalendarRepository
import com.metrowin.launcher.calendar.CalendarTools
import com.metrowin.launcher.calendar.EventTemplate
import com.metrowin.launcher.calendar.FoundLink
import com.metrowin.launcher.calendar.Holiday
import com.metrowin.launcher.calendar.Holidays
import com.metrowin.launcher.calendar.Option
import com.metrowin.launcher.calendar.RepeatSpec
import com.metrowin.launcher.calendar.Rrule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** The calendar hub round: repeat rules, holidays, copies, conflicts, free time, links, files. Pure parts first, then the options and the repository. */
class CalendarHubTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private fun at(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 3, day, h, m, 0, 0, utc).toInstant().toEpochMilli()
    private fun ev(id: Long, s: Long, e: Long, allDay: Boolean = false, title: String = "t") = CalEvent(id, 1, title, s, e, allDay)

    @Test fun `a custom repeat is written and read back`() {
        val spec = RepeatSpec("WEEKLY", 2, setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY), count = 5)
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;COUNT=5", Rrule.build(spec, false, utc))
        assertEquals(spec, Rrule.parse("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;COUNT=5"))
        assertEquals("FREQ=DAILY", Rrule.build(RepeatSpec("DAILY"), true))
    }

    @Test fun `the end of a repeat is a date for an all-day event and the end of that day in UTC for a timed one`() {
        val until = LocalDate.of(2026, 12, 31)
        assertEquals("FREQ=DAILY;UNTIL=20261231", Rrule.build(RepeatSpec("DAILY", until = until), true, utc))
        assertEquals("FREQ=DAILY;UNTIL=20261231T235959Z", Rrule.build(RepeatSpec("DAILY", until = until), false, utc))
        assertEquals(until, Rrule.parse("FREQ=DAILY;UNTIL=20261231T235959Z")!!.until)
        // A count wins over an end date; the interval is kept sane.
        assertEquals("FREQ=DAILY;INTERVAL=99;COUNT=3", Rrule.build(RepeatSpec("DAILY", 500, count = 3, until = until), false, utc))
    }

    @Test fun `a rule the form cannot say is not read, so it is never rewritten`() {
        assertNull(Rrule.parse("FREQ=MONTHLY;BYMONTHDAY=3"))
        assertNull(Rrule.parse("FREQ=MONTHLY;BYDAY=1MO"))
        assertNull(Rrule.parse("FREQ=DAILY;BYDAY=MO"))
        assertNull(Rrule.parse("nonsense"))
        assertNotNull(Rrule.parse("freq=yearly"))
    }

    @Test fun `Easter and the holidays that follow it`() {
        assertEquals(LocalDate.of(2026, 4, 5), Holidays.easter(2026))
        assertEquals(LocalDate.of(2025, 4, 20), Holidays.easter(2025))
        assertEquals(LocalDate.of(2024, 3, 31), Holidays.easter(2024))
        val it2026 = Holidays.of("IT", 2026)
        assertEquals(12, it2026.size)
        assertTrue(LocalDate.of(2026, 4, 6) to Holiday.EasterMonday in it2026)
        assertTrue(Holidays.of("DE", 2026).contains(LocalDate.of(2026, 5, 14) to Holiday.Ascension))
        assertTrue(Holidays.of("ZZ", 2026).isEmpty())
    }

    @Test fun `holidays that fall on a weekday of a month`() {
        val us = Holidays.of("US", 2026)
        assertTrue(LocalDate.of(2026, 11, 26) to Holiday.ThanksgivingUs in us)
        assertTrue(LocalDate.of(2026, 5, 25) to Holiday.MemorialUs in us)
        assertTrue(LocalDate.of(2026, 1, 19) to Holiday.MlkUs in us)
        assertEquals(LocalDate.of(2026, 8, 31), Holidays.of("GB", 2026).first { it.second == Holiday.SummerGb }.first)
    }

    @Test fun `holidays are read only all-day entries, shown once when two countries share one`() {
        val range = LocalDate.of(2026, 12, 25)..LocalDate.of(2026, 12, 25)
        val list = Holidays.entries(setOf("IT", "FR"), range, { it.name }, "Holidays")
        assertEquals(1, list.size)
        assertTrue(list.single().let { it.holiday && it.readOnly && it.allDay && it.id < 0 && it.title == "Christmas" })
        assertEquals(setOf("IT"), Holidays.defaultCountries("it"))
        assertTrue(Holidays.defaultCountries("JP").isEmpty())
    }

    @Test fun `an age is shown only when the contact has a real year`() {
        assertEquals(1984, Birthdays.yearOf("1984-03-09"))
        assertNull(Birthdays.yearOf("--03-09"))
        assertNull(Birthdays.yearOf("1604-03-09"))
        val range = LocalDate.of(2026, 3, 1)..LocalDate.of(2026, 3, 31)
        val contacts = listOf(1L to ("Anna" to MonthDay.of(3, 9)), 2L to ("Bruno" to MonthDay.of(3, 10)))
        val out = Birthdays.entries(contacts, range, "b", mapOf(1L to 1984)) { "turns $it" }
        assertEquals(listOf("Anna · turns 42", "Bruno"), out.sortedBy { it.start }.map { it.title })
    }

    @Test fun `events that overlap are found, the ones that only touch or are all-day are not`() {
        val a = ev(1, at(2, 10), at(2, 11), title = "a")
        val day = ev(2, at(2, 0), at(3, 0), allDay = true)
        val list = listOf(a, day)
        assertEquals(listOf(a), CalendarTools.conflicts(list, ev(0, at(2, 10, 30), at(2, 11, 30))))
        assertTrue(CalendarTools.conflicts(list, ev(0, at(2, 11), at(2, 12))).isEmpty())
        assertTrue(CalendarTools.conflicts(list, ev(1, at(2, 10), at(2, 11))).isEmpty())
        assertTrue(CalendarTools.conflicts(list, day).isEmpty())
    }

    @Test fun `a copy keeps the time of day and the length and is a new event that does not repeat`() {
        val rome = ZoneId.of("Europe/Rome")
        val start = ZonedDateTime.of(2026, 3, 2, 10, 0, 0, 0, rome).toInstant().toEpochMilli()
        val e = CalEvent(5, 1, "x", start, start + 5_400_000L, false, recurring = true, rule = "FREQ=DAILY")
        val c = CalendarTools.copyTo(e, LocalDate.of(2026, 3, 10), rome)
        assertEquals(ZonedDateTime.of(2026, 3, 10, 10, 0, 0, 0, rome).toInstant().toEpochMilli(), c.start)
        assertEquals(5_400_000L, c.end - c.start)
        assertTrue(c.id == 0L && !c.recurring && c.rule.isEmpty())
        val all = CalendarTools.copyTo(ev(3, at(2, 0), at(4, 0), allDay = true), LocalDate.of(2026, 5, 1), rome)
        assertEquals(LocalDate.of(2026, 5, 1).atStartOfDay(utc).toInstant().toEpochMilli(), all.start)
        assertEquals(2 * 86_400_000L, all.end - all.start)
    }

    @Test fun `the next free stretch skips a full day and starts at the next five minutes`() {
        val busy = listOf(ev(1, at(2, 8), at(2, 20)))
        assertEquals(at(3, 8) to at(3, 20), CalendarTools.nextFree(busy, at(2, 9), 7, utc, 8 * 60, 20 * 60, 30))
        assertEquals(at(2, 9, 5) to at(2, 20), CalendarTools.nextFree(emptyList(), at(2, 9, 3), 7, utc, 8 * 60, 20 * 60, 30))
        assertNull(CalendarTools.nextFree(busy, at(2, 9), 1, utc, 8 * 60, 20 * 60, 30))
        assertEquals(listOf(8 * 60 to 9 * 60), com.metrowin.launcher.calendar.CalendarLogic.freeSlots(listOf(ev(1, at(2, 9), at(2, 18))), LocalDate.of(2026, 3, 2), utc, 8 * 60, 9 * 60 + 30, 45))
    }

    @Test fun `the choices that are stored are kept sane`() {
        assertEquals(DayOfWeek.MONDAY, CalendarTools.firstDay("MONDAY", DayOfWeek.SUNDAY))
        assertEquals(DayOfWeek.SATURDAY, CalendarTools.firstDay("", DayOfWeek.SATURDAY))
        assertEquals(365, CalendarTools.agendaDays(365))
        assertEquals(120, CalendarTools.agendaDays(7))
        assertEquals(at(2, 23, 59), CalendarTools.endOfDay(at(2, 10), utc))
        assertEquals(at(2, 23, 59) + 60_000L, CalendarTools.endOfDay(at(2, 23, 59), utc))
    }

    @Test fun `an event as a text`() {
        val day = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val e = CalEvent(1, 1, "Dentist", at(2, 10), at(2, 11), false, location = "Via Roma 1", description = "Bring the card")
        assertEquals("Dentist\n2026-03-02, 10:00 – 11:00\nVia Roma 1\n\nBring the card", CalendarTools.shareText(e, utc, day, time))
        assertEquals("Dentist\n2026-03-02, 10:00 – 11:00", CalendarTools.shareText(e.copy(location = "", description = ""), utc, day, time))
        val two = e.copy(end = at(3, 9))
        assertTrue(CalendarTools.shareText(two, utc, day, time).contains("10:00 – 2026-03-03, 09:00"))
    }

    @Test fun `a page counts the events that touch its month`() {
        val march = java.time.YearMonth.of(2026, 3)
        val list = listOf(ev(1, at(2, 10), at(2, 11)), CalEvent(2, 1, "feb", ZonedDateTime.of(2026, 2, 27, 0, 0, 0, 0, utc).toInstant().toEpochMilli(), at(1, 12), false), CalEvent(3, 1, "apr", ZonedDateTime.of(2026, 4, 2, 0, 0, 0, 0, utc).toInstant().toEpochMilli(), ZonedDateTime.of(2026, 4, 3, 0, 0, 0, 0, utc).toInstant().toEpochMilli(), false))
        assertEquals(2, CalendarTools.countIn(list, march, utc))
    }

    @Test fun `phone numbers and addresses are found, dates and short numbers are not`() {
        val found = CalendarLinks.find("Call +39 02 1234 5678 or write to anna@example.com, on 2026-12-12 at 10:30, room 12 3456")
        assertEquals(listOf(FoundLink(FoundLink.Kind.Mail, "anna@example.com"), FoundLink(FoundLink.Kind.Phone, "+39 02 1234 5678")), found)
        assertEquals("+39021234567", CalendarLinks.dialable("+39 (02) 123-4567"))
        assertEquals(6, CalendarLinks.find((1..20).joinToString(" ") { "0212345$it" + "0" }).size.coerceAtMost(6))
    }

    @Test fun `a cell of the printed page lists the day, and counts what does not fit`() {
        val list = listOf(ev(1, at(2, 0), at(3, 0), allDay = true, title = "Holiday"), ev(2, at(2, 10), at(2, 11), title = "Dentist"))
        val day = LocalDate.of(2026, 3, 2)
        assertEquals(listOf("Holiday", "10:00 Dentist"), CalendarPdf.cellLines(list, day, utc, { "10:00" }, 5))
        assertEquals(listOf("+2"), CalendarPdf.cellLines(list, day, utc, { "10:00" }, 1))
        val three = list + ev(3, at(2, 12), at(2, 13), title = "Lunch")
        assertEquals(listOf("Holiday", "+2"), CalendarPdf.cellLines(three, day, utc, { "10:00" }, 2))
    }

    @Test fun `the templates give a length and a reminder`() {
        assertEquals(30 * 60_000L, EventTemplate.Meeting.end(0))
        assertEquals(10, EventTemplate.Call.reminder)
        assertTrue(EventTemplate.Reminder.allDay && EventTemplate.Reminder.reminder == null)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarHubStoreTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()
    private fun repo(): CalendarRepository {
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java).create(CalendarContract.AUTHORITY)
        FakeCalendarProvider.log.clear(); FakeCalendarProvider.writable = true; FakeCalendarProvider.throwOnInsert = false
        return CalendarRepository(context)
    }

    @Test fun `the new switches start where they should and the choices are remembered`() {
        val o = CalendarOptions(context)
        assertTrue(o[Option.OverlapWarning]); assertFalse(o[Option.PublicHolidays])
        assertEquals("", o.firstDay); assertEquals(120, o.agendaDays); assertEquals(8 * 60, o.workFrom); assertEquals(30, o.slotMinutes)
        o.chooseFirstDay("SUNDAY"); o.chooseAgendaDays(365); o.chooseWork(9 * 60, 17 * 60, 45); o.toggleCountry("IT")
        val again = CalendarOptions(context)
        assertEquals("SUNDAY", again.firstDay); assertEquals(365, again.agendaDays)
        assertEquals(listOf(9 * 60, 17 * 60, 45), listOf(again.workFrom, again.workTo, again.slotMinutes))
        assertTrue("IT" in again.holidayCountries)
        again.chooseAgendaDays(9)
        assertEquals(120, again.agendaDays)
    }

    @Test fun `a calendar of the phone is made with a local account and moves only to a calendar that takes events`() {
        val r = repo()
        assertTrue(r.createLocalCalendar("On this phone", 0xFF0000) > 0)
        val made = FakeCalendarProvider.log.single()
        assertEquals("insert /calendars", made.first)
        assertEquals(CalendarContract.ACCOUNT_TYPE_LOCAL, made.second!!.getAsString(CalendarContract.Calendars.ACCOUNT_TYPE))
        assertEquals(CalendarContract.Calendars.CAL_ACCESS_OWNER, made.second!!.getAsInteger(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL))
        FakeCalendarProvider.log.clear()
        val e = CalEvent(7, 2, "x", 10_000, 20_000, false)
        assertTrue(r.moveToCalendar(e, 1))
        assertEquals(1L, FakeCalendarProvider.log.single().second!!.getAsLong(CalendarContract.Events.CALENDAR_ID))
        FakeCalendarProvider.log.clear()
        assertFalse(r.moveToCalendar(e.copy(holiday = true), 1))
        assertFalse(r.moveToCalendar(e, 99))
        assertTrue(FakeCalendarProvider.log.isEmpty())
    }
}
