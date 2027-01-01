package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.BlackWhite
import com.metrowin.launcher.photos.edit.BlackWhiteMath
import com.metrowin.launcher.photos.edit.Geometry
import com.metrowin.launcher.photos.edit.Grain
import com.metrowin.launcher.photos.edit.GrainMath
import com.metrowin.launcher.photos.edit.LensBlur
import com.metrowin.launcher.photos.edit.LensMath
import com.metrowin.launcher.photos.edit.Looks
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Tool
import com.metrowin.launcher.photos.edit.Tune
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioStyleTest {
    @Test
    fun blackAndWhiteKeepsGreysAndAColourFilterLightensItsOwnColour() {
        for (f in 0 until BlackWhiteMath.FILTERS) assertEquals(1f, BlackWhiteMath.weights(f).sum(), 1e-6f)
        val grey = floatArrayOf(0.4f, 0.4f, 0.4f)
        for (f in 0 until BlackWhiteMath.FILTERS) assertArrayEquals(grey, BlackWhiteMath.apply(grey, BlackWhite(f, 1f)), 1e-6f)
        val red = floatArrayOf(0.9f, 0.1f, 0.1f)
        assertArrayEquals(red, BlackWhiteMath.apply(red, BlackWhite(0, 0f)), 1e-6f)
        val plain = BlackWhiteMath.apply(red, BlackWhite(0, 1f))[0]
        assertTrue(BlackWhiteMath.apply(red, BlackWhite(1, 1f))[0] > plain)
        assertTrue(BlackWhiteMath.apply(red, BlackWhite(4, 1f))[0] < plain)
        val out = BlackWhiteMath.apply(red, BlackWhite(0, 1f)); assertEquals(out[0], out[1], 1e-6f); assertEquals(out[1], out[2], 1e-6f)
        // Half way is half way.
        assertEquals((red[0] + plain) / 2f, BlackWhiteMath.apply(red, BlackWhite(0, 0.5f))[0], 1e-5f)
        assertEquals(BlackWhite(4, 0.5f), BlackWhite.of(BlackWhite(4, 0.5f).toValues())); assertEquals(0, BlackWhite.of(floatArrayOf(-3f, 2f)).filter)
    }

    @Test
    fun grainIsTheSameEveryTimeCoversItsRangeAndAveragesOut() {
        assertEquals(GrainMath.noise(5, 9), GrainMath.noise(5, 9), 0f)
        assertNotEquals(GrainMath.noise(5, 9), GrainMath.noise(9, 5), 0f)
        var sum = 0.0; var low = 1f; var high = -1f
        for (y in 0 until 200) for (x in 0 until 200) { val n = GrainMath.noise(x, y); sum += n; low = minOf(low, n); high = maxOf(high, n) }
        assertTrue("mean ${sum / 40000}", Math.abs(sum / 40000) < 0.02)
        assertTrue(low >= -1f && high <= 1f && low < -0.95f && high > 0.95f)
        val px = floatArrayOf(0.5f, 0.5f, 0.5f)
        assertArrayEquals(px, GrainMath.apply(px, 0.3f, 0.4f, 100, 80, Grain(0f)), 0f)
        // Coarse grain has fewer cells; the grain stays in range and is weaker in the darks than in the middle.
        assertTrue(GrainMath.cells(Grain(1f, 1f)) < GrainMath.cells(Grain(1f, 0f)))
        var mid = 0f; var dark = 0f
        for (i in 0 until 500) { val u = i / 500f; mid += Math.abs(GrainMath.apply(floatArrayOf(0.5f, 0.5f, 0.5f), u, 0.3f, 100, 80, Grain(1f))[0] - 0.5f); dark += Math.abs(GrainMath.apply(floatArrayOf(0.05f, 0.05f, 0.05f), u, 0.3f, 100, 80, Grain(1f))[0] - 0.05f) }
        assertTrue(mid > dark)
    }

    @Test
    fun theLensMaskIsSharpInsideBlurredOutsideAndTheBandFollowsItsAngle() {
        val circle = LensBlur(amount = 1f, size = 0.2f, feather = 0.2f)
        assertEquals(0f, LensMath.mask(0.5f, 0.5f, 400, 300, circle), 0f)
        assertEquals(1f, LensMath.mask(0f, 0f, 400, 300, circle), 0f)
        assertEquals(LensMath.mask(0.2f, 0.5f, 400, 400, circle), LensMath.mask(0.5f, 0.2f, 400, 400, circle), 1e-6f)
        // The middle can be moved.
        assertEquals(0f, LensMath.mask(0.2f, 0.8f, 400, 300, circle.copy(x = 0.2f, y = 0.8f)), 0f)
        // A level band: sharp along the middle row, blurred at the top and bottom, the same to the left and right.
        val band = LensBlur(linear = true, amount = 1f, size = 0.1f, feather = 0.1f)
        assertEquals(0f, LensMath.mask(0.05f, 0.5f, 400, 300, band), 0f); assertEquals(0f, LensMath.mask(0.95f, 0.5f, 400, 300, band), 0f)
        assertEquals(1f, LensMath.mask(0.5f, 0f, 400, 300, band), 0f)
        // A quarter turn: the band stands up.
        val upright = band.copy(angle = 1f)
        assertEquals(1f, LensMath.mask(0f, 0.5f, 400, 300, upright), 0f); assertEquals(0f, LensMath.mask(0.5f, 0.05f, 400, 300, upright), 1e-6f)
        val s = floatArrayOf(1f, 0f, 0f); val b = floatArrayOf(0f, 0f, 1f)
        assertArrayEquals(s, LensMath.apply(s, b, 0.5f, 0.5f, 400, 300, circle), 1e-6f)
        assertArrayEquals(b, LensMath.apply(s, b, 0f, 0f, 400, 300, circle), 1e-6f)
        assertEquals(circle, LensBlur.of(circle.toValues()))
    }

    @Test
    fun aLookTakesOverItsToolsAndLeavesTheCutAndTheLensBlur() {
        assertEquals(13, Looks.all.size)
        assertEquals(13, Looks.all.map { it.name }.toSet().size)
        val cut = Step(Tool.Crop, Geometry(turns = 1).toValues())
        val lens = Step(Tool.Lens, LensBlur(amount = 0.5f).toValues())
        val own = Step(Tool.Tune, Tune(brightness = 0.9f).toValues())
        val start = PhotoStack(listOf(cut, own, lens))
        for ((i, look) in Looks.all.withIndex()) {
            val s = Looks.apply(start, look)
            assertTrue("$i keeps the cut", s.step(Tool.Crop) == cut); assertTrue("$i keeps the lens", s.step(Tool.Lens) == lens)
            assertEquals(i, Looks.current(s))
            assertEquals(s, Looks.apply(s, look))                       // twice is once
            assertEquals(s, PhotoStack.decode(s.encode()))
            assertEquals("$i one step of a tool", s.steps.map { it.tool }.toSet().size, s.steps.size)
        }
        // The "original" look takes every step of its tools out, so the picture is back as it was but cut.
        assertEquals(listOf(Tool.Crop, Tool.Lens), Looks.apply(start, Looks.all[0]).steps.map { it.tool })
        // A hand change moves the stack off every look but the plain one.
        assertEquals(-1, Looks.current(Looks.apply(start, Looks.all[1]).with(Step(Tool.Tune, Tune(brightness = 0.77f).toValues()))))
    }
}
