package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.calendar.CalendarActions
import com.metrowin.launcher.calendar.CalendarFeeds
import com.metrowin.launcher.calendar.FeedAdd
import com.metrowin.launcher.calendar.FeedStore
import com.metrowin.launcher.calendar.IcsEvent
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.data.ReminderStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneOffset

private class IcsConnection(url: URL, private val code: Int, private val body: String) : HttpURLConnection(url) {
    override fun connect() {}
    override fun disconnect() {}
    override fun usingProxy() = false
    override fun getResponseCode() = code
    override fun getInputStream() = body.toByteArray().inputStream()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarFeedsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val utc = ZoneOffset.UTC
    private fun ms(date: String) = LocalDate.parse(date).atStartOfDay(utc).toInstant().toEpochMilli()
    private val day = 86_400_000L

    @After
    fun restore() { Http.default = { it.openConnection() as HttpURLConnection } }

    @Test
    fun `webcal becomes https and private or odd addresses are refused`() {
        assertEquals("https://example.com/a.ics", CalendarFeeds.normalize("  webcal://example.com/a.ics "))
        assertEquals("https://example.com/a.ics", CalendarFeeds.normalize("http://example.com/a.ics"))
        assertNull(CalendarFeeds.normalize("ftp://example.com/a.ics"))
        assertNull(CalendarFeeds.normalize("https://localhost/a.ics"))
        assertNull(CalendarFeeds.normalize("https://192.168.1.4/a.ics"))
        assertNull(CalendarFeeds.normalize("https://user:pw@example.com/a.ics"))
        assertNull(CalendarFeeds.normalize("not an address"))
    }

    @Test
    fun `the list takes an address once and at most five`() {
        var list = emptyList<String>()
        repeat(5) { n -> list = CalendarFeeds.add(list, "https://e$n.com/a.ics").first }
        assertEquals(5, list.size)
        assertEquals(list to FeedAdd.Added, CalendarFeeds.add(list, "webcal://e0.com/a.ics"))
        assertEquals(list to FeedAdd.Full, CalendarFeeds.add(list, "https://e9.com/a.ics"))
        assertEquals(list to FeedAdd.Invalid, CalendarFeeds.add(list, "nope"))
    }

    @Test
    fun `a weekly rule with days and a count gives those times only`() {
        // Monday 2026-01-05, every week on Monday and Wednesday, four times: Jan 5, 7, 12, 14.
        val event = IcsEvent("Class", ms("2026-01-05") + 9 * 3_600_000L, ms("2026-01-05") + 10 * 3_600_000L, false, rule = "FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4")
        val times = CalendarFeeds.times(event, 0L, Long.MAX_VALUE, utc)
        assertEquals(listOf("2026-01-05", "2026-01-07", "2026-01-12", "2026-01-14").map { ms(it) + 9 * 3_600_000L }, times.map { it.first })
    }

    @Test
    fun `a daily rule stops at the window and at its end date`() {
        val event = IcsEvent("Pill", ms("2026-01-01"), ms("2026-01-02"), true, rule = "FREQ=DAILY;UNTIL=20260110")
        assertEquals(3, CalendarFeeds.times(event, ms("2026-01-04"), ms("2026-01-07"), utc).size)
        assertEquals(10, CalendarFeeds.times(event, 0L, ms("2027-01-01"), utc).size)
    }

    @Test
    fun `a rule the calendar cannot read gives the first time only`() {
        val event = IcsEvent("Odd", ms("2026-01-01"), ms("2026-01-02"), true, rule = "FREQ=MONTHLY;BYSETPOS=-1;BYDAY=FR")
        assertEquals(listOf(ms("2026-01-01") to ms("2026-01-01") + day), CalendarFeeds.times(event, 0L, Long.MAX_VALUE, utc))
        assertTrue(CalendarFeeds.times(event, ms("2026-02-01"), Long.MAX_VALUE, utc).isEmpty())
    }

    @Test
    fun `entries are read only with ids of their own`() {
        val e = IcsEvent("A", ms("2026-01-01"), ms("2026-01-02"), true, rule = "FREQ=DAILY;COUNT=2")
        val list = CalendarFeeds.entries(listOf("host.com" to listOf(e)), 0L, Long.MAX_VALUE, utc)
        assertEquals(2, list.size)
        assertTrue(list.all { it.readOnly && it.id < 0 && it.calendarName == "host.com" && !it.holiday && !it.birthday })
        assertEquals(2, list.map { it.id }.toSet().size)
    }

    @Test
    fun `an address is kept with its copy and a page that is not a calendar is refused`() {
        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:Match\r\nDTSTART:20300105T180000Z\r\nDTEND:20300105T200000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val store = FeedStore(context)
        assertEquals(FeedAdd.Added, store.add("webcal://example.com/team.ics"))
        Http.default = { IcsConnection(it, 200, "<html>no</html>") }
        assertNull(store.fetch("https://example.com/team.ics"))
        assertTrue(store.events().isEmpty())
        Http.default = { IcsConnection(it, 200, ics) }
        assertEquals(1, store.fetch("https://example.com/team.ics"))
        assertEquals("Match", store.events().single().second.single().title)
        // A fresh copy is not read again unless forced.
        Http.default = { IcsConnection(it, 500, "") }
        assertEquals(false, store.refresh(now = System.currentTimeMillis()))
        store.remove("https://example.com/team.ics")
        assertTrue(store.urls().isEmpty() && store.events().isEmpty())
    }

    @Test
    fun `remind me later makes a reminder of the launcher for the title`() {
        val now = 1_800_000_000_000L
        assertTrue(CalendarActions.remindLater(context, "Dentist", now))
        val reminder = ReminderStore(context).load().single()
        assertEquals("Dentist", reminder.text)
        assertTrue(reminder.at > now)
    }
}
