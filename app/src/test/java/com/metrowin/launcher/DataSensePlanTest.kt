package com.metrowin.launcher

import com.metrowin.launcher.datasense.AppData
import com.metrowin.launcher.datasense.DataPlan
import com.metrowin.launcher.datasense.DataSenseReport
import java.nio.file.Files
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSensePlanTest {
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int) = ZonedDateTime.of(y, m, d, 10, 0, 0, 0, utc)
    private val day = 86_400_000L

    @Test fun dailyQuotaSharesWhatIsLeftOverTheDaysLeft() {
        assertEquals(100L, DataPlan.dailyQuota(0, 1000, 0, 10 * day))
        assertEquals(50L, DataPlan.dailyQuota(500, 1000, 0, 10 * day))
        assertEquals(500L, DataPlan.dailyQuota(500, 1000, 0, day / 2))
        assertNull(DataPlan.dailyQuota(1000, 1000, 0, day))
        assertNull(DataPlan.dailyQuota(0, 0, 0, day))
    }

    @Test fun renewalIsDueFromTheChosenDayAndOnlyOncePerCycle() {
        // cycle of day 15: the next one starts on 15 December
        assertNull(DataPlan.renewalDue(at(2026, 12, 10), 15, 3, 0))
        val end = DataPlan.renewalDue(at(2026, 12, 12), 15, 3, 0)!!
        assertEquals(at(2026, 12, 15).toLocalDate().atStartOfDay(utc).toInstant().toEpochMilli(), end)
        assertNull(DataPlan.renewalDue(at(2026, 12, 13), 15, 3, end))
        assertNotEquals(null, DataPlan.renewalDue(at(2026, 12, 14), 15, 1, 0))
        assertNull(DataPlan.renewalDue(at(2026, 12, 13), 15, 1, 0))
    }

    @Test fun weekStartsOnMondayAndCycleDayCountsFromOne() {
        assertEquals(LocalDate.of(2026, 12, 7), DataPlan.weekStart(LocalDate.of(2026, 12, 13)))
        assertEquals(LocalDate.of(2026, 12, 7), DataPlan.weekStart(LocalDate.of(2026, 12, 7)))
        assertEquals(1, DataPlan.cycleDay(at(2026, 12, 1), at(2026, 12, 1)))
        assertEquals(12, DataPlan.cycleDay(at(2026, 12, 1), at(2026, 12, 12)))
    }

    @Test fun thresholdListsRoundTripAndDropBadLines() {
        val map = mapOf("a.b" to 500L, "c.d" to 30L)
        assertEquals(map, DataPlan.parseMap(DataPlan.formatMap(map)))
        assertEquals(mapOf("a.b" to 5L), DataPlan.parseMap("a.b:5\nnope\nx:0\ny:abc\n:7"))
    }

    @Test fun overListsOnlyAppsOverTheirLimitAndNotToldYet() {
        val limits = mapOf("a" to 100L, "b" to 100L, "c" to 100L)
        val use = mapOf("a" to 150L, "b" to 99L, "c" to 100L)
        assertEquals(listOf("a", "c"), DataPlan.over(limits, use, emptySet()))
        assertEquals(listOf("c"), DataPlan.over(limits, use, setOf("a")))
    }

    @Test fun unusedKeepsBigAppsNotOpenedForDaysAndLeavesSystemOnesOut() {
        val now = 200 * day
        val sizes = listOf("old" to 900L, "new" to 900L, "never" to 800L, "small" to 10L, "system" to 999L)
        val last = mapOf("old" to now - 100 * day, "new" to now - 5 * day, "system" to 0L)
        val out = DataPlan.unused(sizes, last, now, 90, 500L) { it == "system" }
        assertEquals(listOf("old", "never"), out.map { it.first })
    }

    @Test fun fingerprintSeesAChangeInTheLastBytesButNotInTheMiddle() {
        fun fingerprint(bytes: ByteArray): String {
            val f = Files.createTempFile("fp", ".bin")
            try { Files.write(f, bytes); return Files.newByteChannel(f).use { DataPlan.fingerprint(it) } } finally { Files.delete(f) }
        }
        val base = ByteArray(300_000) { (it % 251).toByte() }
        val tail = base.copyOf().also { it[299_990] = 1 }
        val middle = base.copyOf().also { it[150_000] = 1 }
        val head = base.copyOf().also { it[5] = 99 }
        assertEquals(fingerprint(base), fingerprint(base.copyOf()))
        assertNotEquals(fingerprint(base), fingerprint(tail))
        assertNotEquals(fingerprint(base), fingerprint(head))
        assertEquals(fingerprint(base), fingerprint(middle))
        assertNotEquals(fingerprint(ByteArray(10)), fingerprint(ByteArray(11)))
        assertTrue(fingerprint(ByteArray(0)).endsWith(":0"))
        // between 64 and 128 KB the two reads do not run over each other and the whole file is covered
        val mid = ByteArray(100_000) { (it % 7).toByte() }
        assertNotEquals(fingerprint(mid), fingerprint(mid.copyOf().also { it[99_999] = 9 }))
    }

    @Test fun splitByContentKeepsOnlyGroupsThatStillHaveTwo() {
        val groups = listOf(listOf("a1", "a2"), listOf("b1", "b2", "b3"), listOf("c1", "c2"))
        val key = mapOf("a1" to "x", "a2" to "y", "b1" to "k", "b2" to "k", "b3" to "z", "c1" to null, "c2" to null)
        assertEquals(listOf(listOf("b1", "b2")), DataPlan.splitByContent(groups) { key[it] })
    }

    @Test fun capacityComesFromTheChargeAndThePercent() {
        assertEquals(5000, DataPlan.capacityMah(2_500_000L, 50))
        assertNull(DataPlan.capacityMah(2_500_000L, 10))
        assertNull(DataPlan.capacityMah(null, 80))
        assertNull(DataPlan.capacityMah(0L, 80))
    }

    @Test fun monthlyAddsDaysByMonthAndFillsTheGaps() {
        fun d(y: Int, m: Int, dd: Int) = LocalDate.of(y, m, dd).toEpochDay()
        val days = listOf(Triple(d(2026, 9, 3), 1L, 2L), Triple(d(2026, 9, 20), 10L, 20L), Triple(d(2026, 11, 2), 5L, 6L))
        val out = DataPlan.monthly(days)
        assertEquals(listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 10), YearMonth.of(2026, 11)), out.map { it.month })
        assertEquals(11L, out[0].wifi); assertEquals(22L, out[0].mobile)
        assertEquals(0L, out[1].wifi)
        assertTrue(DataPlan.monthly(emptyList()).isEmpty())
        val bars = DataPlan.monthBars(out, utc)
        assertEquals("9", bars[0].first.label)
        assertEquals(bars[0].first.to, bars[1].first.from)
    }

    @Test fun adaptiveLookIsSixHourlyUnderHalfAndHourlyOver() {
        val h = 3_600_000L
        assertTrue(DataPlan.checkDue(null, 1000, 5, 10, true))
        assertFalse(DataPlan.checkDue(100, 1000, 1, 1 + 3 * h, true))
        assertTrue(DataPlan.checkDue(100, 1000, 1, 1 + 6 * h, true))
        assertTrue(DataPlan.checkDue(600, 1000, 1, 1 + h, true))
        assertFalse(DataPlan.checkDue(600, 1000, 1, 1 + h / 2, true))
        assertTrue(DataPlan.checkDue(100, 1000, 1, 1 + h, false))
    }

    @Test fun heatAndChargeTellOnceAndRearm() {
        assertEquals(true to true, DataPlan.heat(43f, false))
        assertEquals(false to true, DataPlan.heat(44f, true))
        assertEquals(false to true, DataPlan.heat(41f, true))
        assertEquals(false to false, DataPlan.heat(39f, true))
        assertEquals(false to false, DataPlan.chargeStop(90, false, true))
        assertEquals(true to true, DataPlan.chargeStop(80, true, false))
        assertEquals(false to true, DataPlan.chargeStop(95, true, true))
        assertEquals(false to false, DataPlan.chargeStop(50, true, false))
    }

    @Test fun addressesDropLinkLocalRepeatsAndZones() {
        val out = DataPlan.addresses(listOf("fe80::1%wlan0", "192.168.1.5", "192.168.1.5", "2001:db8::1%wlan0", "10.0.0.1", "10.0.0.2", "10.0.0.3"))
        assertEquals(listOf("192.168.1.5", "2001:db8::1", "10.0.0.1", "10.0.0.2"), out)
    }

    @Test fun reportListsTotalsChangeAndTopApps() {
        val apps = listOf(AppData(1, "A", "a", 1, 5, 0, 0), AppData(2, "B", "b", 9, 0, 0, 0), AppData(-5, "Hotspot", null, 0, 99, 0, 0))
        val top = DataPlan.topApps(apps, 5)
        assertEquals(listOf("B", "A"), top.map { it.label })
        val text = DataSenseReport.build("T", listOf("W", "M"), "+5%", "Top", top.map { it.label to "x" })
        assertEquals("T\nW\nM\n+5%\n\nTop\n1. B: x\n2. A: x", text)
        assertEquals("T\nW", DataSenseReport.build("T", listOf("W"), null, "Top", emptyList()))
    }
}
