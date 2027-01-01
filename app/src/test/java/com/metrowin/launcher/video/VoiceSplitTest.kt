package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.VoiceSplit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSplitTest {
    @Test
    fun theLateAnswerIsMovedBackAndTheEndIsSilence() {
        val raw = floatArrayOf(9f, 9f, 9f, 1f, 2f, 3f)
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 0f), VoiceSplit.align(raw, 3, 4), 0f)
        assertArrayEquals(raw, VoiceSplit.align(raw, 0, 6), 0f)
    }

    @Test
    fun theRateIs48k() {
        assertEquals(48_000, VoiceSplit.RATE)
    }
}
