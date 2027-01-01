package com.metrowin.launcher.clock

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockLogicTest {
    private val rome = ZoneId.of("Europe/Rome")
    // Wednesday 2026-12-16, 10:00
    private val wed = ZonedDateTime.of(LocalDateTime.of(2026, 12, 16, 10, 0), rome)

    @Test fun onceAlarmLaterTodayRingsToday() {
        assertEquals(wed.withHour(18), ClockAlarm(1, 18, 0).nextRing(wed))
    }

    @Test fun onceAlarmAlreadyPassedRingsTomorrow() {
        assertEquals(wed.plusDays(1).withHour(7), ClockAlarm(1, 7, 0).nextRing(wed))
    }

    @Test fun alarmAtThisVeryMinuteWaitsForNextTurn() {
        assertEquals(wed.plusDays(1), ClockAlarm(1, 10, 0).nextRing(wed))
    }

    @Test fun repeatingAlarmPicksTheNextChosenDay() {
        val monFri = 0b0010001 // Monday and Friday
        assertEquals(wed.plusDays(2).withHour(7), ClockAlarm(1, 7, 0, monFri).nextRing(wed))
        assertEquals(wed.plusDays(5).withHour(7), ClockAlarm(1, 7, 0, 0b0000001).nextRing(wed)) // Monday only
    }

    @Test fun repeatingAlarmOnTheSameWeekdayLaterTodayRingsToday() {
        assertEquals(wed.withHour(23), ClockAlarm(1, 23, 0, 0b0000100).nextRing(wed))
    }

    @Test fun repeatingAlarmOnTheSameWeekdayAlreadyPassedRingsNextWeek() {
        assertEquals(wed.plusDays(7).withHour(7), ClockAlarm(1, 7, 0, 0b0000100).nextRing(wed))
    }

    @Test fun anAlarmThatIsOffNeverRings() {
        assertNull(ClockAlarm(1, 7, 0, enabled = false).nextRing(wed))
    }

    @Test fun aTimeInsideTheSpringGapStillRings() {
        // 2026-03-29 02:30 does not exist in Rome.
        val before = ZonedDateTime.of(LocalDateTime.of(2026, 3, 29, 0, 0), rome)
        val next = ClockAlarm(1, 2, 30).nextRing(before)!!
        assertTrue(next.isAfter(before) && next.toLocalDate() == before.toLocalDate())
    }

    @Test fun oneRingAlarmRemembersItsMoment() {
        val due = ClockAlarm(1, 18, 0).armed(wed).dueAt
        assertEquals(wed.withHour(18).toInstant().toEpochMilli(), due)
        assertEquals(0L, ClockAlarm(1, 18, 0, 1).armed(wed).dueAt)
    }

    @Test fun alarmsAndTimersSurviveBeingKept() {
        val alarms = listOf(ClockAlarm(3, 7, 5, 31, "Work\tout & go", true, 0), ClockAlarm(4, 23, 59, 0, "", false, 99L))
        assertEquals(alarms, ClockMath.decodeAlarms(ClockMath.encodeAlarms(alarms)))
        val timers = listOf(ClockTimer(5, "Tea", 180_000L, 1_000L, 180_000L), ClockTimer(6, "", 60_000L))
        assertEquals(timers, ClockMath.decodeTimers(ClockMath.encodeTimers(timers)))
        assertEquals(emptyList<ClockAlarm>(), ClockMath.decodeAlarms("not an alarm"))
    }

    @Test fun timerRunsPausesAndResets() {
        val t = ClockTimer(1, "", 60_000L).start(1_000L)
        assertEquals(60_000L, t.remaining(1_000L))
        assertEquals(30_000L, t.remaining(31_000L))
        val p = t.pause(31_000L)
        assertEquals(30_000L, p.remaining(999_999L))
        assertEquals(31_000L + 30_000L, p.start(31_000L).endAt)
        assertEquals(0L, t.remaining(500_000L))
        assertEquals(60_000L, p.reset().remaining(0L))
    }

    @Test fun timerShowsWholeSecondsRoundedUp() {
        assertEquals("00:01", ClockMath.timer(1))
        assertEquals("01:00", ClockMath.timer(60_000L))
        assertEquals("1:01:01", ClockMath.timer(3_661_000L))
        assertEquals("00:00", ClockMath.timer(0))
    }

    @Test fun stopwatchFormat() {
        assertEquals("00:00.00", ClockMath.stopwatch(0))
        assertEquals("00:01.23", ClockMath.stopwatch(1_239))
        assertEquals("01:05.00", ClockMath.stopwatch(65_000))
        assertEquals("1:02:03.40", ClockMath.stopwatch(3_723_400))
    }

    @Test fun stopwatchCountsLapsAndSplits() {
        var w = Stopwatch().start(1_000L)
        assertEquals(500L, w.elapsed(1_500L))
        w = w.lap(3_000L).lap(7_000L)
        assertEquals(listOf(2_000L, 6_000L), w.laps)
        assertEquals(listOf(2_000L, 4_000L), w.splits())
        w = w.stop(8_000L)
        assertEquals(7_000L, w.elapsed(50_000L))
        assertEquals(w, w.lap(9_000L))
        w = w.start(100_000L)
        assertEquals(8_000L, w.elapsed(101_000L))
        assertEquals(Stopwatch(), w.reset())
    }

    @Test fun stopwatchIsKeptAndAfterRebootStops() {
        val w = Stopwatch(5_000L, 1_000L, listOf(400L, 900L))
        assertEquals(w, ClockMath.decodeStopwatch(ClockMath.encodeStopwatch(w)))
        assertEquals(Stopwatch(0L, 1_000L, listOf(400L)), Stopwatch(5_000L, 1_000L, listOf(400L)).sane(100L))
        assertEquals(Stopwatch(), ClockMath.decodeStopwatch("junk"))
    }

    @Test fun worldClockZones() {
        val list = ClockMath.pickableZones(setOf("Europe/Rome", "Etc/GMT+1", "America/New_York", "UTC", "Asia/Kolkata"))
        assertEquals(listOf("Asia/Kolkata", "America/New_York", "Europe/Rome"), list)
        assertEquals("New York", ClockMath.city("America/New_York"))
        assertTrue(ClockMath.pickableZones().contains("Europe/Rome"))
    }

    @Test fun worldClockOffsetAndDay() {
        val now = Instant.parse("2026-12-16T22:30:00Z") // 23:30 in Rome, 04:00 next day in Kolkata
        assertEquals("+4:30", ClockMath.offset(now, "Asia/Kolkata", rome))
        assertEquals("-6:00", ClockMath.offset(now, "America/New_York", rome))
        assertEquals("0:00", ClockMath.offset(now, "Europe/Rome", rome))
        assertEquals(1, ClockMath.dayShift(now, "Asia/Kolkata", rome))
        assertEquals(0, ClockMath.dayShift(now, "America/New_York", rome))
        assertEquals(-1, ClockMath.dayShift(Instant.parse("2026-12-16T00:30:00Z"), "America/New_York", rome))
    }
}
