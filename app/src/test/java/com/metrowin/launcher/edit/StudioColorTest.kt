package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.CurveMath
import com.metrowin.launcher.photos.edit.Details
import com.metrowin.launcher.photos.edit.DetailsMath
import com.metrowin.launcher.photos.edit.HslMath
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Tonality
import com.metrowin.launcher.photos.edit.TonalityMath
import com.metrowin.launcher.photos.edit.Tool
import com.metrowin.launcher.photos.edit.Vignette
import com.metrowin.launcher.photos.edit.VignetteMath
import com.metrowin.launcher.photos.edit.WhiteBalance
import com.metrowin.launcher.photos.edit.WhiteBalanceMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioColorTest {
    private val samples = listOf(
        floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.9f, 0.2f, 0.1f), floatArrayOf(0.1f, 0.8f, 0.3f),
        floatArrayOf(0.2f, 0.3f, 0.9f), floatArrayOf(0.8f, 0.7f, 0.1f), floatArrayOf(0.6f, 0.2f, 0.7f), floatArrayOf(0.3f, 0.6f, 0.65f),
    )

    @Test
    fun straightCurvesChangeNothing() {
        val tables = CurveMath.tables(CurveMath.identity())
        for (s in samples) assertArrayEquals(s, CurveMath.apply(s, tables), 1e-3f)
        assertTrue(CurveMath.neutral(CurveMath.identity())); assertTrue(CurveMath.neutral(FloatArray(0)))
    }

    @Test
    fun aCurveKeepsTheOrderOfItsPointsAndStaysInRange() {
        val v = CurveMath.identity().also { it[1] = 0.1f; it[3] = 0.9f }   // an S shape on all colours
        val lut = CurveMath.lut(v, 0)
        for (i in 1 until 256) assertTrue("at $i", lut[i] >= lut[i - 1] - 1e-6f)
        assertTrue(lut.all { it in 0f..1f })
        assertEquals(0f, lut[0], 1e-6f); assertEquals(1f, lut[255], 1e-6f)
        // The S makes the dark darker and the bright brighter, and goes through its points.
        assertTrue(lut[64] < 64 / 255f); assertTrue(lut[192] > 192 / 255f)
        assertEquals(0.1f, lut[64], 0.02f)
    }

    @Test
    fun theCurveOfOneColourMovesOnlyThatColour() {
        val v = CurveMath.identity().also { it[CurveMath.POINTS * 1 + 2] = 0.8f }   // red, middle point up
        val out = CurveMath.apply(floatArrayOf(0.5f, 0.5f, 0.5f), CurveMath.tables(v))
        assertTrue(out[0] > 0.7f); assertEquals(0.5f, out[1], 2e-3f); assertEquals(0.5f, out[2], 2e-3f)
        // The curve of all colours goes first.
        val both = CurveMath.identity().also { it[2] = 0.6f; it[CurveMath.POINTS * 2 + 2] = 0.1f }
        assertTrue(CurveMath.apply(floatArrayOf(0.5f, 0.5f, 0.5f), CurveMath.tables(both))[1] < 0.5f)
        assertEquals(256 * 4, CurveMath.bytes(CurveMath.tables(both)).size)
    }

    @Test
    fun curveValuesOutOfShapeAreBroughtBack() {
        assertArrayEquals(CurveMath.identity(), CurveMath.fixed(floatArrayOf(1f, 2f)), 0f)
        assertTrue(CurveMath.fixed(FloatArray(20) { 5f }).all { it == 1f })
    }

    @Test
    fun whiteBalanceMovesTowardsWarmOrCoolAndPickedGreyBecomesGrey() {
        val grey = floatArrayOf(0.5f, 0.5f, 0.5f)
        assertArrayEquals(grey, WhiteBalanceMath.apply(grey, WhiteBalance()), 1e-6f)
        val warm = WhiteBalanceMath.apply(grey, WhiteBalance(temperature = 0.8f)); assertTrue(warm[0] > warm[2])
        val magenta = WhiteBalanceMath.apply(grey, WhiteBalance(tint = 0.8f)); assertTrue(magenta[1] < magenta[0])
        // A grey that was shot under a warm light: the picked balance takes the cast away.
        val cast = floatArrayOf(0.62f, 0.5f, 0.4f)
        val fixed = WhiteBalanceMath.apply(cast, WhiteBalanceMath.pick(cast))
        assertEquals(fixed[0], fixed[1], 0.01f); assertEquals(fixed[2], fixed[1], 0.01f)
        assertTrue(WhiteBalanceMath.pick(grey).let { Math.abs(it.temperature) < 1e-4f && Math.abs(it.tint) < 1e-4f })
    }

    @Test
    fun hsvGoesThereAndBack() {
        for (s in samples) {
            val hsv = HslMath.toHsv(s)
            assertArrayEquals(s, HslMath.fromHsv(hsv[0], hsv[1], hsv[2]), 1e-4f)
        }
    }

    @Test
    fun noColourChangeIsTheIdentityAndGreysAreNeverTouched() {
        val none = FloatArray(24)
        for (s in samples) assertArrayEquals(s, HslMath.apply(s, none), 1e-4f)
        val all = FloatArray(24) { 1f }
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0.5f), HslMath.apply(floatArrayOf(0.5f, 0.5f, 0.5f), all), 1e-4f)
        assertTrue(HslMath.neutral(none)); assertFalse(HslMath.neutral(all))
    }

    @Test
    fun aColourChangeReachesItsOwnColourAndAColourBetweenTwo() {
        val v = FloatArray(24)
        v[3 * 3 + 1] = -1f                                  // green, less saturated
        val green = floatArrayOf(0.1f, 0.8f, 0.1f)
        val flat = HslMath.apply(green, v)
        assertTrue(flat[0] > green[0] && flat[2] > green[2])    // moved towards grey
        assertArrayEquals(floatArrayOf(0.9f, 0.1f, 0.1f), HslMath.apply(floatArrayOf(0.9f, 0.1f, 0.1f), v), 1e-4f)   // red is untouched
        // Hue shift of red goes towards orange: its green rises.
        val h = FloatArray(24).also { it[0] = 1f }
        assertTrue(HslMath.apply(floatArrayOf(0.9f, 0.1f, 0.1f), h)[1] > 0.1f)
        // Lighter makes a colour lighter, darker makes it darker.
        val l = FloatArray(24) { if (it % 3 == 2) 1f else 0f }
        assertTrue(HslMath.apply(floatArrayOf(0.2f, 0.3f, 0.9f), l).sum() > 1.4f)
        val d = FloatArray(24) { if (it % 3 == 2) -1f else 0f }
        assertTrue(HslMath.apply(floatArrayOf(0.2f, 0.3f, 0.9f), d).sum() < 1.4f)
        // Half way between red (0 degrees) and orange (30): the mix of their two changes.
        val mix = FloatArray(24).also { it[1] = 1f; it[4] = 0f }
        assertEquals(0.5f, HslMath.at(mix, 15f)[1], 1e-6f)
    }

    @Test
    fun detailsAndTonalityBrightenWhatStandsOutOfItsSurroundingsAndAreIdentityAtZero() {
        val px = floatArrayOf(0.6f, 0.6f, 0.6f); val blur = floatArrayOf(0.4f, 0.4f, 0.4f)
        assertArrayEquals(px, DetailsMath.apply(px, blur, blur, Details()), 1e-6f)
        assertTrue(DetailsMath.apply(px, blur, blur, Details(structure = 0.5f))[0] > 0.6f)
        assertTrue(DetailsMath.apply(px, blur, blur, Details(sharpen = -0.5f))[0] < 0.6f)
        assertArrayEquals(px, TonalityMath.apply(px, blur, Tonality()), 1e-6f)
        // The zones: dark surroundings use "low", bright ones "high", the middle "mid".
        assertTrue(TonalityMath.apply(px, floatArrayOf(0.1f, 0.1f, 0.1f), Tonality(low = 1f))[0] > TonalityMath.apply(px, floatArrayOf(0.1f, 0.1f, 0.1f), Tonality(high = 1f))[0])
        assertTrue(TonalityMath.apply(px, floatArrayOf(0.5f, 0.5f, 0.5f), Tonality(mid = 1f))[0] > TonalityMath.apply(px, floatArrayOf(0.5f, 0.5f, 0.5f), Tonality(low = 1f, high = 1f))[0])
        assertEquals(1f, TonalityMath.zones(0.1f)[0] + TonalityMath.zones(0.1f)[1] + TonalityMath.zones(0.1f)[2], 1e-6f)
        assertEquals(1f, TonalityMath.zones(0.65f).sum(), 1e-6f)
    }

    @Test
    fun theVignetteLeavesTheMiddleAndChangesTheCornersTheRightWay() {
        val px = floatArrayOf(0.6f, 0.6f, 0.6f)
        assertArrayEquals(px, VignetteMath.apply(px, 0f, 0f, Vignette()), 1e-6f)
        val dark = Vignette(amount = -1f)
        assertArrayEquals(px, VignetteMath.apply(px, 0.5f, 0.5f, dark), 1e-6f)
        assertEquals(0f, VignetteMath.apply(px, 0f, 0f, dark)[0], 1e-6f)
        val light = Vignette(amount = 1f)
        assertTrue(VignetteMath.apply(px, 0f, 0f, light)[0] > 0.6f)
        // Symmetric: the four corners get the same.
        assertEquals(VignetteMath.apply(px, 0f, 0f, dark)[0], VignetteMath.apply(px, 1f, 1f, dark)[0], 1e-6f)
        // A bigger size leaves more of the picture alone.
        assertTrue(VignetteMath.apply(px, 0.9f, 0.5f, Vignette(-1f, size = 0.9f))[0] >= VignetteMath.apply(px, 0.9f, 0.5f, Vignette(-1f, size = 0.1f))[0])
    }

    @Test
    fun theNewStepsAreKeptInTheStackAndReadBack() {
        var s = PhotoStack()
        s = s.with(Step(Tool.Curves, CurveMath.identity().also { it[1] = 0.1f }))
        s = s.with(Step(Tool.Hsl, FloatArray(24).also { it[3] = 0.5f }))
        s = s.with(Step(Tool.Vignette, Vignette(amount = -0.5f).toValues()))
        s = s.with(Step(Tool.WhiteBalance, WhiteBalance(0.2f, -0.1f).toValues()))
        s = s.with(Step(Tool.Details, Details(0.3f, 0.2f).toValues()))
        s = s.with(Step(Tool.Tonality, Tonality(0.1f, 0.2f, 0.3f).toValues()))
        assertEquals(s, PhotoStack.decode(s.encode()))
        assertEquals(6, s.steps.size)
        assertEquals(Vignette(), Vignette.of(floatArrayOf()))
    }
}
