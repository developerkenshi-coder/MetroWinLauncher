package com.metrowin.launcher

import android.provider.CallLog
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.dialer.CallHistory
import com.metrowin.launcher.dialer.HistoryFilter
import com.metrowin.launcher.dialer.NumberBook
import com.metrowin.launcher.dialer.numberSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class CallHistoryTest {
    private fun call(type: Int, date: Long, number: String = "333", name: String = "Anna", seconds: Int = 0) = RecentCall(name, number, type, date, id = date, duration = seconds)

    private val log = listOf(
        call(CallLog.Calls.INCOMING_TYPE, 5_000, seconds = 60),
        call(CallLog.Calls.OUTGOING_TYPE, 4_000, seconds = 120),
        call(CallLog.Calls.MISSED_TYPE, 3_000, "444", "Bruno"),
        call(CallLog.Calls.REJECTED_TYPE, 2_000, "444", "Bruno"),
        call(CallLog.Calls.OUTGOING_TYPE, 1_000, seconds = 30),
    )

    @Test
    fun filtersKeepTheirOwnKind() {
        assertEquals(5, log.count { HistoryFilter.All.matches(it) })
        assertEquals(2, log.count { HistoryFilter.Missed.matches(it) })
        assertEquals(1, log.count { HistoryFilter.Received.matches(it) })
        assertEquals(2, log.count { HistoryFilter.Sent.matches(it) })
    }

    @Test
    fun statsCountKindsTimeAndTheMostCalled() {
        val stats = CallHistory.stats(log)
        assertEquals(5, stats.total)
        assertEquals(2, stats.missed)
        assertEquals(210L, stats.talkSeconds)
        assertEquals(120, stats.longestSeconds)
        assertEquals("Anna" to 3, stats.top.first())
    }

    @Test
    fun statsLeaveOutWhatIsOlderThanTheLimit() {
        assertEquals(2, CallHistory.stats(log, since = 4_000).total)
    }

    @Test
    fun daysGroupInTheOrderTheyCome() {
        val day = 24 * 3600 * 1000L
        val days = CallHistory.byDay(NumberBook.group(listOf(call(CallLog.Calls.INCOMING_TYPE, 3 * day + 5), call(CallLog.Calls.OUTGOING_TYPE, 3 * day), call(CallLog.Calls.MISSED_TYPE, day))), ZoneOffset.UTC)
        assertEquals(listOf(LocalDate.ofEpochDay(3), LocalDate.ofEpochDay(1)), days.map { it.first })
        assertEquals(2, days.first().second.size)
    }

    @Test
    fun csvQuotesCommasAndGuardsFormulasInNames() {
        val text = CallHistory.csv(listOf(call(CallLog.Calls.MISSED_TYPE, 7, "+39 333", "=SUM(A1), \"x\"", 0)))
        val row = text.lines()[1]
        assertTrue(row, row.startsWith("7,+39 333,\"'=SUM(A1), \"\"x\"\"\",missed,0"))
    }

    @Test
    fun theNumberShrinksAsItGrows() {
        assertTrue(numberSize(5) > numberSize(15))
        assertTrue(numberSize(15) > numberSize(32))
    }

    private val utc = ZoneOffset.UTC
    private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 30).toInstant(utc).toEpochMilli()

    @Test
    fun perDayHasTheLastDaysOldestFirstWithZerosForQuietOnes() {
        val today = LocalDate.of(2026, 12, 7)
        val calls = listOf(
            call(CallLog.Calls.INCOMING_TYPE, at(today, 9), seconds = 60),
            call(CallLog.Calls.OUTGOING_TYPE, at(today, 8), seconds = 30),
            call(CallLog.Calls.MISSED_TYPE, at(today.minusDays(2), 20)),
            call(CallLog.Calls.MISSED_TYPE, at(today.minusDays(30), 20)),
        )
        val days = CallHistory.perDay(calls, 7, today, utc)
        assertEquals(7, days.size)
        assertEquals(today.minusDays(6), days.first().day)
        assertEquals(today, days.last().day)
        assertEquals(listOf(0, 0, 0, 0, 1, 0, 2), days.map { it.calls })
        assertEquals(90L, days.last().seconds)
    }

    @Test
    fun hoursCountCallsAndTheBusiestIsTheEarliestOfATie() {
        val day = LocalDate.of(2026, 12, 7)
        val hours = CallHistory.byHour(listOf(call(1, at(day, 18)), call(1, at(day.minusDays(1), 18)), call(1, at(day, 7)), call(1, at(day, 7))), utc)
        assertEquals(24, hours.size)
        assertEquals(2, hours[18])
        assertEquals(7, CallHistory.busiestHour(hours))
        assertEquals(null, CallHistory.busiestHour(IntArray(24)))
    }

    @Test
    fun talkTodayCountsOnlyTheDayOfNow() {
        val day = LocalDate.of(2026, 12, 7)
        val calls = listOf(call(1, at(day, 10), seconds = 100), call(1, at(day, 11), seconds = 20), call(1, at(day.minusDays(1), 23), seconds = 500))
        assertEquals(120L, CallHistory.talkSecondsToday(calls, at(day, 23), utc))
    }

    @Test
    fun searchFindsANameOrTheDigitsOfANumberAndKeepsAllForABlankQuery() {
        val calls = listOf(call(1, 3, "+39 333 111 2222", "Anna"), call(1, 2, "0382 5551234", "Bruno"), call(1, 1, "112", "112"))
        assertEquals(3, CallHistory.search(calls, "  ").size)
        assertEquals(listOf("Anna"), CallHistory.search(calls, "ann").map { it.name })
        assertEquals(listOf("Bruno"), CallHistory.search(calls, "555 12").map { it.name })
        assertEquals(emptyList<RecentCall>(), CallHistory.search(calls, "zzz"))
    }
}
