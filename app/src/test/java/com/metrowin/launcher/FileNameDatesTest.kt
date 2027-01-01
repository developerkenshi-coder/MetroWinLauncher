package com.metrowin.launcher

import com.metrowin.launcher.photos.FileNameDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FileNameDatesTest {
    private val z = ZoneId.of("UTC")
    private fun ms(y: Int, mo: Int, d: Int, h: Int = 12, mi: Int = 0, s: Int = 0) = LocalDateTime.of(y, mo, d, h, mi, s).atZone(z).toInstant().toEpochMilli()

    @Test
    fun theNamesOfPhonesAndAppsGiveTheirMoment() {
        assertEquals(ms(2024, 1, 2, 10, 15, 0), FileNameDates.parse("IMG_20240102_101500.jpg", z))
        assertEquals(ms(2024, 1, 2, 10, 15, 0), FileNameDates.parse("PXL_20240102_101500123.jpg", z))
        assertEquals(ms(2024, 1, 2, 10, 15, 0), FileNameDates.parse("VID_20240102-101500.mp4", z))
        assertEquals(ms(2024, 1, 2, 10, 15, 0), FileNameDates.parse("Screenshot_2024-01-02-10-15-00.png", z))
        assertEquals(ms(2024, 1, 2, 10, 15, 0), FileNameDates.parse("2024-01-02 10.15.00.jpg", z))
    }

    @Test
    fun aNameWithOnlyADayGivesNoonOfThatDay() {
        assertEquals(ms(2024, 1, 2), FileNameDates.parse("IMG-20240102-WA0007.jpg", z))
        assertEquals(ms(2023, 12, 31), FileNameDates.parse("holiday 2023-12-31.jpg", z))
    }

    @Test
    fun numbersThatAreNotADateAreLeftAlone() {
        assertNull(FileNameDates.parse("IMG_4821.jpg", z))
        assertNull(FileNameDates.parse("photo.jpg", z))
        assertNull(FileNameDates.parse("IMG_20241345_101500.jpg", z))
        assertNull(FileNameDates.parse("scan 12345678901.jpg", z))
    }

    @Test
    fun oneDateIsSpreadAMinuteApartInOrder() {
        assertEquals(listOf(1_000L, 61_000L, 121_000L), FileNameDates.spread(1_000L, 3))
    }
}
