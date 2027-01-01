package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.History
import com.metrowin.launcher.photos.video.VideoSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSourceTest {
    @Test
    fun theRateComesFromTheCaptureRateThenTheFrameCountThen30() {
        assertEquals(59.94f, VideoSource.fpsOf("59.94", null, 1000), 0.001f)
        assertEquals(25f, VideoSource.fpsOf(null, "250", 10_000), 0.001f)
        assertEquals(30f, VideoSource.fpsOf(null, null, 10_000), 0f)
        assertEquals(30f, VideoSource.fpsOf("0", "0", 0), 0f)
        assertEquals(30f, VideoSource.fpsOf("9999", "abc", 5000), 0f)
    }

    @Test
    fun aSidewaysVideoHasItsSidesSwapped() {
        assertEquals(1080 to 1920, VideoSource.upright(1920, 1080, 90))
        assertEquals(1080 to 1920, VideoSource.upright(1920, 1080, 270))
        assertEquals(1920 to 1080, VideoSource.upright(1920, 1080, 180))
        assertEquals(1920 to 1080, VideoSource.upright(1920, 1080, 0))
    }

    @Test
    fun thumbnailsAreOneEveryTwoSecondsWithinLimits() {
        assertEquals(8, VideoSource.thumbnailCount(3.0)); assertEquals(15, VideoSource.thumbnailCount(30.0)); assertEquals(48, VideoSource.thumbnailCount(3600.0))
    }

    @Test
    fun undoAndRedoWalkTheStepsAndANewStepForgetsTheFuture() {
        var h = History(0)
        assertFalse(h.canUndo); assertSame(h, h.undo()); assertSame(h, h.redo()); assertSame(h, h.push(0))
        h = h.push(1).push(2).push(3)
        assertEquals(3, h.present); assertTrue(h.canUndo)
        h = h.undo().undo()
        assertEquals(1, h.present); assertTrue(h.canRedo)
        assertEquals(2, h.redo().present)
        h = h.push(9)
        assertEquals(9, h.present); assertFalse(h.canRedo); assertEquals(listOf(0, 1), h.past)
    }

    @Test
    fun onlyTheLastSixtyStepsAreKept() {
        var h = History(0)
        for (i in 1..100) h = h.push(i)
        assertEquals(60, h.past.size); assertEquals(40, h.past.first())
    }
}
