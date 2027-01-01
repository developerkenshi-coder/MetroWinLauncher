package com.metrowin.launcher

import com.metrowin.launcher.photos.StartRotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class StartRotationTest {
    @Test
    fun theDrawNeverGivesYesterdaysPictureWhenThereIsAnother() {
        repeat(50) { assertEquals(2L, StartRotation.choose(listOf(1L, 2L), last = 1L, random = Random(it))) }
        assertEquals(7L, StartRotation.choose(listOf(7L), last = 7L))
        assertNull(StartRotation.choose(emptyList(), last = 0L))
    }

    @Test
    fun aNewPictureIsDueOnceADay() {
        val today = LocalDate.of(2026, 12, 2)
        assertTrue(StartRotation.due(0L, today))
        assertTrue(StartRotation.due(today.minusDays(1).toEpochDay(), today))
        assertFalse(StartRotation.due(today.toEpochDay(), today))
    }
}
