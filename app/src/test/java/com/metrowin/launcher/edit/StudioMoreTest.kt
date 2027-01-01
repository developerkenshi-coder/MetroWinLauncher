package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.Denoise
import com.metrowin.launcher.photos.edit.DenoiseMath
import com.metrowin.launcher.photos.edit.Gradient
import com.metrowin.launcher.photos.edit.GradientMath
import com.metrowin.launcher.photos.edit.Hdr
import com.metrowin.launcher.photos.edit.HdrMath
import com.metrowin.launcher.photos.edit.LensFix
import com.metrowin.launcher.photos.edit.LensFixMath
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Tool
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioMoreTest {
    @Test
    fun aLinearGradientIsFullOnOneSideAndNothingOnTheOtherAndFlipSwapsThem() {
        val g = Gradient(round = false, flip = false, x = 0.5f, y = 0.5f, angle = 0f, feather = 0.2f, exposure = 1f)
        assertEquals(1f, GradientMath.mask(0.5f, 0.05f, 100, 100, g), 1e-4f)   // above the line
        assertEquals(0f, GradientMath.mask(0.5f, 0.95f, 100, 100, g), 1e-4f)   // below it
        assertEquals(0.5f, GradientMath.mask(0.5f, 0.5f, 100, 100, g), 1e-4f)
        assertEquals(0f, GradientMath.mask(0.5f, 0.05f, 100, 100, g.copy(flip = true)), 1e-4f)
    }

    @Test
    fun aRoundGradientIsFullInsideAndNothingFarOutside() {
        val g = Gradient(round = true, x = 0.5f, y = 0.5f, size = 0.2f, feather = 0.1f, exposure = 1f)
        assertEquals(1f, GradientMath.mask(0.5f, 0.5f, 100, 100, g), 1e-4f)
        assertEquals(0f, GradientMath.mask(0.99f, 0.99f, 100, 100, g), 1e-4f)
    }

    @Test
    fun theNewStepsChangeNothingWhenTheyAreNeutralAndKeepTheirNumbersThroughAFile() {
        assertTrue(Gradient().neutral); assertTrue(Denoise().neutral); assertTrue(LensFix().neutral); assertTrue(Hdr().neutral)
        val g = Gradient(true, true, 0.3f, 0.7f, -0.4f, 0.5f, 0.6f, 0.2f, -0.3f, 0.4f, -0.5f)
        assertEquals(g, Gradient.of(g.toValues()))
        val stack = PhotoStack().with(Step(Tool.Gradient, g.toValues())).with(Step(Tool.Denoise, Denoise(0.5f, 0.7f).toValues())).with(Step(Tool.Hdr, Hdr(0.4f).toValues())).with(Step(Tool.LensFix, LensFix(-0.5f, 0.3f).toValues()))
        assertEquals(stack, PhotoStack.decode(stack.encode()))
    }

    @Test
    fun theLensCorrectionGoesBeforeTheCutAndTheOtherGeometryToolsKeepTheirOrder() {
        val s = PhotoStack().with(Step(Tool.Tune, floatArrayOf(0.1f))).with(Step(Tool.Frame, floatArrayOf(0.1f))).with(Step(Tool.Crop, floatArrayOf(0f, 0f, 0f, 1f, 1f))).with(Step(Tool.LensFix, floatArrayOf(0.5f, 0f))).with(Step(Tool.Perspective, floatArrayOf(0.2f, 0f)))
        assertEquals(listOf(Tool.LensFix, Tool.Crop, Tool.Perspective, Tool.Frame, Tool.Tune), s.steps.map { it.tool })
    }

    @Test
    fun theLensCorrectionLeavesTheMiddleAndNeverShowsWhatIsOutsideTheSource() {
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), LensFixMath.source(0.5f, 0.5f, 400, 300, LensFix(1f, 1f), 1), 1e-6f)
        for (l in listOf(LensFix(1f, 0f), LensFix(-1f, 0f), LensFix(0.7f, -1f), LensFix(-0.5f, 1f))) for (c in 0..2) for (u in listOf(0f, 0.5f, 1f)) for (v in listOf(0f, 0.5f, 1f)) {
            val s = LensFixMath.source(u, v, 400, 300, l, c)
            assertTrue("$l c$c $u,$v -> ${s.toList()}", s[0] in -1e-5f..1.00001f && s[1] in -1e-5f..1.00001f)
        }
        assertArrayEquals(floatArrayOf(0.2f, 0.9f), LensFixMath.source(0.2f, 0.9f, 400, 300, LensFix(), 0), 1e-6f)
    }

    @Test
    fun theRemoverAndTheHdrDoNothingAtZeroAndStayInRange() {
        val c = floatArrayOf(0.3f, 0.5f, 0.7f); val b = floatArrayOf(0.4f, 0.4f, 0.4f); val f = floatArrayOf(0.35f, 0.5f, 0.65f)
        assertArrayEquals(c, DenoiseMath.apply(c, b, b, Denoise()), 1e-6f)
        assertArrayEquals(c, HdrMath.apply(c, b, f, Hdr()), 1e-6f)
        for (x in HdrMath.apply(floatArrayOf(1f, 1f, 1f), floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 0f), Hdr(1f)) + DenoiseMath.apply(c, b, b, Denoise(1f, 1f))) assertTrue(x in 0f..1f)
    }

    @Test
    fun theColourRemoverTakesAColouredSpeckleOutButKeepsAnEdgeOfColour() {
        val speck = floatArrayOf(0.55f, 0.45f, 0.45f); val grey = floatArrayOf(0.5f, 0.5f, 0.5f)
        val clean = DenoiseMath.apply(speck, grey, grey, Denoise(0f, 1f))
        assertTrue("speck ${clean.toList()}", Math.abs(clean[0] - clean[1]) < Math.abs(speck[0] - speck[1]))
        val red = floatArrayOf(0.9f, 0.1f, 0.1f); val green = floatArrayOf(0.1f, 0.6f, 0.1f)
        assertArrayEquals(red, DenoiseMath.apply(red, red, green, Denoise(0f, 1f)), 1e-6f)
    }
}
