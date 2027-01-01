package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.TimelineMath
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineMathTest {
    @Test
    fun theTimeUnderThePlayheadIsInTheMiddleAndTimeMovesByTheZoom() {
        assertEquals(500f, TimelineMath.xOf(5_000_000, 5_000_000, 500f, 50f), 0f)
        assertEquals(550f, TimelineMath.xOf(6_000_000, 5_000_000, 500f, 50f), 0.01f)
        assertEquals(450f, TimelineMath.xOf(4_000_000, 5_000_000, 500f, 50f), 0.01f)
        assertEquals(6_000_000L, TimelineMath.timeAt(550f, 5_000_000, 500f, 50f))
    }

    @Test
    fun draggingMovesTheTimeTheOtherWayAndStaysInsideTheVideo() {
        assertEquals(4_000_000L, TimelineMath.dragged(5_000_000, 50f, 50f, 10_000_000))
        assertEquals(0L, TimelineMath.dragged(1_000_000, 500f, 50f, 10_000_000))
        assertEquals(10_000_000L, TimelineMath.dragged(9_000_000, -500f, 50f, 10_000_000))
    }

    @Test
    fun theZoomStaysBetweenItsLimits() {
        assertEquals(TimelineMath.MAX_PX_PER_SEC, TimelineMath.zoomed(300f, 5f), 0f)
        assertEquals(TimelineMath.MIN_PX_PER_SEC, TimelineMath.zoomed(10f, 0.1f), 0f)
        assertEquals(100f, TimelineMath.zoomed(50f, 2f), 0f)
    }

    @Test
    fun theRulerStepLeavesRoomBetweenMarks() {
        assertEquals(1, TimelineMath.rulerStep(100f)); assertEquals(5, TimelineMath.rulerStep(14f)); assertEquals(10, TimelineMath.rulerStep(8f)); assertEquals(600, TimelineMath.rulerStep(0.01f))
    }

    @Test
    fun itemsThatOverlapGoOnDifferentRows() {
        assertEquals(listOf(0, 1, 0), TimelineMath.rows(listOf(0L to 5L, 3L to 8L, 5L to 9L)))
        assertEquals(listOf(0, 0), TimelineMath.rows(listOf(0L to 1L, 1L to 2L)))
        assertEquals(emptyList<Int>(), TimelineMath.rows(emptyList()))
    }

    @Test
    fun theClockShowsMinutesSecondsAndATenth() {
        assertEquals("0:05.3", TimelineMath.clock(5_340_000)); assertEquals("1:02.0", TimelineMath.clock(62_000_000)); assertEquals("1:01:01.5", TimelineMath.clock(3_661_500_000)); assertEquals("0:00.0", TimelineMath.clock(-5))
    }

    @Test
    fun aTouchFindsItsLane() {
        val h = listOf(50f, 20f, 20f)
        assertEquals(0, TimelineMath.laneAt(10f, h, 4f)); assertEquals(-1, TimelineMath.laneAt(52f, h, 4f)); assertEquals(1, TimelineMath.laneAt(60f, h, 4f)); assertEquals(2, TimelineMath.laneAt(90f, h, 4f)); assertEquals(-1, TimelineMath.laneAt(500f, h, 4f))
    }
}
