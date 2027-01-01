package com.metrowin.launcher

import com.metrowin.launcher.photos.TrimMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sliders of the video cut. */
class VideoTrimTest {
    @Test
    fun theSlidersGiveTheStartAndTheEndInMicroseconds() {
        assertEquals(10_000_000L to 40_000_000L, TrimMath.range(0.1f, 0.4f, 100_000))
        assertEquals(0L to 100_000_000L, TrimMath.range(0f, 1f, 100_000))
    }

    @Test
    fun aCutIsNeverShorterThanASecondAndTheEndNeverComesBeforeTheStart() {
        val (a, b) = TrimMath.range(0.5f, 0.2f, 100_000)
        assertTrue(b - a >= 1_000_000L)
        assertEquals(50_000_000L, a)
        val (c, d) = TrimMath.range(1f, 1f, 100_000)
        assertEquals(99_000_000L to 100_000_000L, c to d)
        val (e, f) = TrimMath.range(0f, 0f, 500)
        assertEquals(0L to 1_000_000L, e to f)
    }

    @Test
    fun theClockShowsMinutesAndHours() {
        assertEquals("0:05", TrimMath.clock(5_000))
        assertEquals("1:05", TrimMath.clock(65_000))
        assertEquals("1:02:03", TrimMath.clock(3_723_000))
    }
}
