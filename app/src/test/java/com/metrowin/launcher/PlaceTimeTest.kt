package com.metrowin.launcher

import com.metrowin.launcher.photos.PlaceTime
import com.metrowin.launcher.photos.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceTimeTest {
    private val year = (365.25 * 86_400_000).toLong()
    private fun at(id: Long, years: Double, lat: Double, lon: Double) = Photo(id, "Camera", (years * year).toLong() + year, false) to (lat to lon)

    @Test
    fun theSamePlaceAYearApartIsFoundWithTheOldestAndTheNewest() {
        val located = listOf(at(1, 0.0, 45.4642, 9.1900), at(2, 3.0, 45.4643, 9.1901), at(3, 5.0, 45.4642, 9.1900), at(4, 1.0, 40.0, 10.0))
        val r = PlaceTime.revisits(located)
        assertEquals(1, r.size)
        assertEquals(1L, r[0].before.id); assertEquals(3L, r[0].after.id); assertEquals(5, r[0].years)
    }

    @Test
    fun lessThanAYearApartOrFarApartIsNotARevisit() {
        assertTrue(PlaceTime.revisits(listOf(at(1, 0.0, 45.0, 9.0), at(2, 0.5, 45.0, 9.0))).isEmpty())
        assertTrue(PlaceTime.revisits(listOf(at(1, 0.0, 45.0, 9.0), at(2, 4.0, 45.0, 9.5))).isEmpty())
    }

    @Test
    fun theBiggestGapComesFirst() {
        val located = listOf(at(1, 0.0, 10.0, 10.0), at(2, 2.0, 10.0, 10.0), at(3, 0.0, 20.0, 20.0), at(4, 6.0, 20.0, 20.0))
        assertEquals(listOf(6, 2), PlaceTime.revisits(located).map { it.years })
    }
}
