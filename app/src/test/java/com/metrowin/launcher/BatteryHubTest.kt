package com.metrowin.launcher

import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.BatteryInsights
import com.metrowin.launcher.data.BatteryNotes
import com.metrowin.launcher.data.BatterySample
import com.metrowin.launcher.data.ChargerGrade
import com.metrowin.launcher.power.PowerKind
import com.metrowin.launcher.power.PowerSchedule
import com.metrowin.launcher.power.confirmsNeeded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BatteryHubTest {
    private val hour = 3_600_000L

    private fun s(hours: Double, level: Int, charging: Boolean = false, ua: Long = 0, mv: Int = 4000, screen: Boolean? = null, tenths: Int = 300) =
        BatterySample((hours * hour).toLong(), level, tenths, mv, ua, 0, charging, 0, screen)

    @Test
    fun aNinthFieldIsTheScreenAndAnOldLineStillReads() {
        val on = BatterySample.parse(s(1.0, 50, screen = true).line())!!
        assertEquals(true, on.screenOn)
        assertEquals(false, BatterySample.parse(s(1.0, 50, screen = false).line())!!.screenOn)
        val old = BatterySample.parse("1,50,300,4000,0,0,0,0")!!
        assertNull(old.screenOn)
        assertEquals("1,50,300,4000,0,0,0,0", old.line())
    }

    @Test
    fun aChargeSessionIsFromTheCableToTheEndOfTheChargingReadings() {
        // 6 W (1.5 A at 4 V), then 9 W, then off the charger, then a second one of a single reading (not a session).
        val list = listOf(s(0.0, 50), s(1.0, 55, true, -1_500_000), s(1.5, 62, true, -2_250_000), s(2.0, 70), s(3.0, 68, true, -1_000_000))
        val sessions = BatteryInsights.sessions(list)
        assertEquals(1, sessions.size)
        val one = sessions.single()
        assertEquals(55, one.fromLevel)
        assertEquals(62, one.toLevel)
        assertEquals(30, one.minutes)
        assertEquals(7.5f, one.avgWatts!!, 0.01f)
        assertEquals(9f, one.peakWatts!!, 0.01f)
    }

    @Test
    fun aGapStartsANewSession() {
        val list = listOf(s(0.0, 10, true), s(0.25, 12, true), s(10.0, 40, true), s(10.25, 42, true))
        assertEquals(2, BatteryInsights.sessions(list).size)
    }

    @Test
    fun theChargerIsSlowUnderFiveWatts() {
        fun grade(ua: Long) = BatteryInsights.sessions(listOf(s(0.0, 10, true, ua), s(0.5, 20, true, ua))).single().grade
        assertEquals(ChargerGrade.Slow, grade(-1_000_000))
        assertEquals(ChargerGrade.Normal, grade(-2_000_000))
        assertEquals(ChargerGrade.Fast, grade(-4_000_000))
        assertNull(BatteryInsights.sessions(listOf(s(0.0, 10, true), s(0.5, 20, true))).single().grade)
    }

    @Test
    fun drainIsSplitByTheScreenAtTheStartOfEachStep() {
        // An hour with the screen on lost 10 %, an hour with it off lost 2 %.
        val list = listOf(s(0.0, 80, screen = true), s(1.0, 70, screen = false), s(2.0, 68, screen = false))
        assertEquals(10f, BatteryInsights.drain(list, screen = true)!!, 0.01f)
        assertEquals(2f, BatteryInsights.drain(list, screen = false)!!, 0.01f)
        assertEquals(6f, BatteryInsights.drain(list)!!, 0.01f)
        assertNull(BatteryInsights.drain(listOf(s(0.0, 80), s(0.2, 79))))
    }

    @Test
    fun aNightIsLookedAtOnlyInsideItsHoursAndFlaggedWhenWorseThanUsual() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val (from, to) = BatteryInsights.lastNight(now, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 9, 23, 0, 0, 0, zone).toInstant().toEpochMilli(), from)
        assertEquals(ZonedDateTime.of(2026, 12, 10, 7, 0, 0, 0, zone).toInstant().toEpochMilli(), to)
        // Before 07:00 the last night that is over is the one before.
        val early = ZonedDateTime.of(2026, 12, 10, 3, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(ZonedDateTime.of(2026, 12, 8, 23, 0, 0, 0, zone).toInstant().toEpochMilli(), BatteryInsights.lastNight(early, zone).first)
        val list = (0..8).map { s(from / hour.toDouble() + it, 90 - it * 3) }
        val night = BatteryInsights.night(list, from, to, 1f)!!
        assertEquals(24, night.lossPercent)
        assertEquals(3f, night.perHour, 0.01f)
        assertTrue(night.anomalous)
        assertFalse(BatteryInsights.night(list, from, to, 3f)!!.anomalous)
        assertNull(BatteryInsights.night(list.take(2), from, to, 1f))
    }

    @Test
    fun ownAutonomyNeedsADrain() {
        assertEquals(540, BatteryInsights.minutesLeft(90, 10f))
        assertNull(BatteryInsights.minutesLeft(90, null))
        assertNull(BatteryInsights.minutesLeft(90, 0f))
        assertEquals(99 * 60, BatteryInsights.minutesLeft(100, 0.06f))
        // Android's own estimate wins when it has one.
        assertEquals(30, BatteryInfo.from(50, 100, 3, dischargeMillis = 30 * 60_000L, drainPerHour = 10f).minutesLeftAny)
        assertEquals(300, BatteryInfo.from(50, 100, 3, drainPerHour = 10f).minutesLeftAny)
        assertNull(BatteryInfo.from(50, 100, 3).minutesLeftAny)
    }

    @Test
    fun healthIsTheShareOfTheBestCapacityAndNeverOver100() {
        assertEquals(78, BatteryInsights.healthPercent(3900f, 5000f))
        assertEquals(100, BatteryInsights.healthPercent(5200f, 5000f))
        assertNull(BatteryInsights.healthPercent(null, 5000f))
        assertNull(BatteryInsights.healthPercent(3000f, 0f))
    }

    @Test
    fun lowAlertsAreSaidOnceEachAndNeverWhileCharging() {
        assertNull(BatteryInsights.lowCrossed(40, false, 100))
        assertEquals(30, BatteryInsights.lowCrossed(30, false, 100))
        assertNull(BatteryInsights.lowCrossed(25, false, 30))
        assertEquals(20, BatteryInsights.lowCrossed(19, false, 30))
        // A jump straight to 8 % says the last step only.
        assertEquals(10, BatteryInsights.lowCrossed(8, false, 100))
        assertNull(BatteryInsights.lowCrossed(5, false, 10))
        assertNull(BatteryInsights.lowCrossed(5, true, 100))
    }

    @Test
    fun heatCountsOnlyWhileChargingAndTheTimeToALevelNeedsARate() {
        assertTrue(BatteryInsights.tooHot(420, true))
        assertFalse(BatteryInsights.tooHot(419, true))
        assertFalse(BatteryInsights.tooHot(450, false))
        assertEquals(30, BatteryInsights.minutesToLevel(70, 80, 20f))
        assertNull(BatteryInsights.minutesToLevel(80, 80, 20f))
        assertNull(BatteryInsights.minutesToLevel(50, 80, null))
    }

    @Test
    fun theOverviewSaysWhereTheChartStartsAndEnds() {
        val o = BatteryInsights.overview(listOf(s(0.0, 82, tenths = 300), s(1.0, 60, true, tenths = 380), s(2.0, 54, tenths = 310)))!!
        assertEquals(82, o.from)
        assertEquals(54, o.to)
        assertEquals(1, o.charges)
        assertEquals(38f, o.tempMax, 0.01f)
        assertNull(BatteryInsights.overview(listOf(s(0.0, 82))))
    }

    @Test
    fun aNoteSurvivesItsLineAndCannotBreakIt() {
        val line = BatteryNotes.encode(BatteryNotes.Note(1234L, "new\tcable\nnow"))
        val note = BatteryNotes.parse(line)!!
        assertEquals(1234L, note.time)
        assertEquals("new cable now", note.text)
        assertNull(BatteryNotes.parse("abc\ttext"))
        assertNull(BatteryNotes.parse("12\t  "))
        assertNotNull(BatteryNotes.parse("12\tx"))
    }

    @Test
    fun theNextRunIsTheNextTimeOnTheClockAndRebootsNeedTwoConfirmations() {
        val zone = ZoneId.of("UTC")
        fun at(h: Int, m: Int = 0, d: Int = 10) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(at(3, d = 11), PowerSchedule.next(at(4), 3, 0, zone))
        assertEquals(at(3), PowerSchedule.next(at(2), 3, 0, zone))
        // Exactly at the moment it is the next day: a cancelled run does not come back.
        assertEquals(at(3, d = 11), PowerSchedule.next(at(3), 3, 0, zone))
        assertEquals(0, confirmsNeeded(PowerKind.Restart))
        assertEquals(1, confirmsNeeded(PowerKind.Shutdown))
        assertEquals(2, confirmsNeeded(PowerKind.Recovery))
        assertEquals(2, confirmsNeeded(PowerKind.Bootloader))
        assertEquals(listOf("svc", "power", "reboot", "recovery"), PowerKind.Recovery.args.toList())
        assertEquals(listOf("svc", "power", "reboot", "bootloader"), PowerKind.Bootloader.args.toList())
        assertEquals(listOf("svc", "power", "shutdown"), PowerKind.Shutdown.args.toList())
    }
}
