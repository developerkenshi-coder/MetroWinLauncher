package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.Adjust
import com.metrowin.launcher.photos.video.ColorGradeEffect
import com.metrowin.launcher.photos.video.ExportMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportMathTest {
    @Test
    fun heightsNeverGoAboveTheSource() {
        assertEquals(listOf(0, 1440, 1080, 720, 480, 360), ExportMath.heights(2160))
        assertEquals(listOf(0, 480, 360), ExportMath.heights(720))
        assertEquals(listOf(0), ExportMath.heights(360))
    }

    @Test
    fun ratesNeverGoAboveTheSource() {
        assertEquals(listOf(0, 24, 25), ExportMath.rates(30f))
        assertEquals(listOf(0, 24, 25), ExportMath.rates(29.97f))
        assertEquals(listOf(0, 24, 25, 30, 50), ExportMath.rates(60f))
        assertEquals(listOf(0), ExportMath.rates(24f))
        assertEquals(listOf(0, 24, 25, 30, 50, 60), ExportMath.rates(120f))
        assertNull(ExportMath.dropTo(30f, 60)); assertNull(ExportMath.dropTo(30f, 30)); assertNull(ExportMath.dropTo(30f, 0))
        assertEquals(24f, ExportMath.dropTo(30f, 24)!!, 0f)
    }

    @Test
    fun theSizeKeepsTheShapeIsEvenAndNeverGrows() {
        assertEquals(1920 to 1080, ExportMath.size(1920, 1080, 0))
        assertEquals(1280 to 720, ExportMath.size(1920, 1080, 720))
        assertEquals(1920 to 1080, ExportMath.size(1920, 1080, 2160))
        // A video that stands: its height is the long side.
        assertEquals(720 to 1280, ExportMath.size(1080, 1920, 1280))
        // Odd sizes are made even.
        val (w, h) = ExportMath.size(1081, 607, 0)
        assertTrue(w % 2 == 0 && h % 2 == 0)
        assertEquals(0 to 0, ExportMath.size(0, 0, 720))
    }

    @Test
    fun theBitratesAreTheFiveAsked() {
        assertArrayEquals(intArrayOf(5_000_000, 10_000_000, 20_000_000, 50_000_000, 100_000_000), ExportMath.BITRATES)
        // 10 Mbit/s for a minute is about 75 MB with sound.
        assertEquals(75_960_000L, ExportMath.estimateBytes(10_000_000, 60.0))
    }

    @Test
    fun theShaderGetsTheRegulationsInRangeAndInOrder() {
        assertArrayEquals(FloatArray(8), ColorGradeEffect.uniforms(Adjust()), 0f)
        assertArrayEquals(floatArrayOf(0.1f, -0.2f, 0.3f, 0.4f, -0.5f, 0.6f, -0.7f, 0.8f), ColorGradeEffect.uniforms(Adjust(0.1f, -0.2f, 0.3f, 0.4f, -0.5f, 0.6f, -0.7f, 0.8f)), 0f)
        assertEquals(1f, ColorGradeEffect.uniforms(Adjust(brightness = 9f))[0], 0f)
        assertEquals(-1f, ColorGradeEffect.uniforms(Adjust(temperature = -9f))[7], 0f)
    }
}
