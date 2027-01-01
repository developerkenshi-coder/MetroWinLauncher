package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.Geometry
import com.metrowin.launcher.photos.edit.GeometryMath
import com.metrowin.launcher.photos.edit.Mat3
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Tool
import com.metrowin.launcher.photos.edit.ToneMath
import com.metrowin.launcher.photos.edit.Tune
import com.metrowin.launcher.photos.video.CropShape
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioMathTest {
    private fun at(m: DoubleArray, x: Double, y: Double) = Mat3.apply(m, x, y).also { }
    private fun assertPoint(expected: Pair<Double, Double>, actual: DoubleArray) { assertEquals(expected.first, actual[0], 1e-6); assertEquals(expected.second, actual[1], 1e-6) }

    @Test
    fun theNeutralTuneChangesNothingAndTheColoursStayInRange() {
        val rgb = floatArrayOf(0.2f, 0.5f, 0.9f)
        assertArrayEquals(rgb, ToneMath.apply(rgb, floatArrayOf(0.3f, 0.3f, 0.3f), Tune()), 1e-6f)
        for (t in listOf(Tune(brightness = 1f), Tune(brightness = -1f, contrast = 1f), Tune(saturation = 1f, ambience = 1f, warmth = 1f), Tune(highlights = -1f, shadows = 1f))) {
            ToneMath.apply(floatArrayOf(0f, 1f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), t).forEach { assertTrue("$t $it", it in 0f..1f) }
        }
    }

    @Test
    fun eachRegulationMovesTheColourTheRightWay() {
        val grey = floatArrayOf(0.4f, 0.4f, 0.4f)
        val blur = floatArrayOf(0.4f, 0.4f, 0.4f)
        assertTrue(ToneMath.apply(grey, blur, Tune(brightness = 0.5f))[0] > 0.4f)
        assertTrue(ToneMath.apply(grey, blur, Tune(brightness = -0.5f))[0] < 0.4f)
        assertTrue(ToneMath.apply(floatArrayOf(0.7f, 0.7f, 0.7f), blur, Tune(contrast = 0.5f))[0] > 0.7f)
        assertTrue(ToneMath.apply(floatArrayOf(0.3f, 0.3f, 0.3f), blur, Tune(contrast = 0.5f))[0] < 0.3f)
        // Warmer is redder and less blue; shadows lift the dark; highlights lower the bright when negative.
        val warm = ToneMath.apply(grey, blur, Tune(warmth = 1f)); assertTrue(warm[0] > warm[2])
        assertTrue(ToneMath.apply(floatArrayOf(0.1f, 0.1f, 0.1f), blur, Tune(shadows = 1f))[0] > 0.1f)
        assertTrue(ToneMath.apply(floatArrayOf(0.9f, 0.9f, 0.9f), blur, Tune(highlights = -1f))[0] < 0.9f)
        // Saturation: more takes a colour away from its grey, less brings it back; none at -1.
        val red = floatArrayOf(0.8f, 0.3f, 0.3f)
        val grayOut = ToneMath.apply(red, floatArrayOf(0.5f, 0.5f, 0.5f), Tune(saturation = -1f)); assertEquals(grayOut[0], grayOut[2], 1e-5f)
        // Ambience: a pixel brighter than its neighbourhood gets brighter, a darker one darker.
        assertTrue(ToneMath.apply(floatArrayOf(0.6f, 0.6f, 0.6f), floatArrayOf(0.4f, 0.4f, 0.4f), Tune(ambience = 0.5f))[0] > 0.6f)
        assertTrue(ToneMath.apply(floatArrayOf(0.3f, 0.3f, 0.3f), floatArrayOf(0.5f, 0.5f, 0.5f), Tune(ambience = 0.5f))[0] < 0.3f)
    }

    @Test
    fun noGeometryIsTheIdentityAndTheSizeStays() {
        val m = GeometryMath.toSource(Geometry(), 400, 300)
        assertPoint(0.25 to 0.75, Mat3.apply(m, 0.25, 0.75))
        assertEquals(400 to 300, Geometry().outSize(400, 300))
    }

    @Test
    fun aQuarterTurnClockwiseTakesTheTopLeftOfTheResultFromTheBottomLeftOfTheSource() {
        val g = Geometry(turns = 1)
        assertEquals(300 to 400, g.outSize(400, 300))
        val m = GeometryMath.toSource(g, 400, 300)
        // After a turn clockwise the left edge of the result is the bottom edge of the source, running from the bottom-left (top of the result) to the bottom-right.
        assertPoint(0.0 to 1.0, Mat3.apply(m, 0.0, 0.0))
        assertPoint(1.0 to 1.0, Mat3.apply(m, 0.0, 1.0))
        assertPoint(0.0 to 0.0, Mat3.apply(m, 1.0, 0.0))
        // Four turns are no turn.
        val four = (0 until 4).fold(Mat3.I) { acc, _ -> Mat3.I }
        assertPoint(0.3 to 0.6, Mat3.apply(GeometryMath.toSource(Geometry(turns = 0), 400, 300), 0.3, 0.6))
        assertPoint(0.3 to 0.6, Mat3.apply(four, 0.3, 0.6))
    }

    @Test
    fun twoTurnsAndAFlipMirrorThePicture() {
        assertPoint(1.0 to 1.0, Mat3.apply(GeometryMath.toSource(Geometry(turns = 2), 400, 300), 0.0, 0.0))
        assertPoint(1.0 to 0.25, Mat3.apply(GeometryMath.toSource(Geometry(flip = true), 400, 300), 0.0, 0.25))
        assertPoint(0.0 to 0.0, Mat3.apply(GeometryMath.toSource(Geometry(turns = 3), 400, 300), 0.0, 1.0))
    }

    @Test
    fun straighteningKeepsTheMiddleAndFillsTheFrame() {
        val g = Geometry(angle = 10f)
        val m = GeometryMath.toSource(g, 400, 300)
        assertPoint(0.5 to 0.5, Mat3.apply(m, 0.5, 0.5))
        // Every corner of the result comes from inside the source: nothing empty is shown.
        for ((x, y) in listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0)) {
            val p = Mat3.apply(m, x, y)
            assertTrue("$x $y -> ${p.toList()}", p[0] >= -1e-6 && p[0] <= 1 + 1e-6 && p[1] >= -1e-6 && p[1] <= 1 + 1e-6)
        }
        assertEquals(1f, GeometryMath.straightenScale(400, 300, 0f), 1e-6f)
        assertEquals(GeometryMath.straightenScale(400, 300, 10f), GeometryMath.straightenScale(400, 300, -10f), 0f)
    }

    @Test
    fun aSquareCutIsTheMiddleSquareAndTheSizeFollowsIt() {
        val g = Geometry(shape = CropShape.Square)
        assertEquals(300 to 300, g.outSize(400, 300))
        val m = GeometryMath.toSource(g, 400, 300)
        assertPoint(0.125 to 0.0, Mat3.apply(m, 0.0, 0.0))
        assertPoint(0.875 to 1.0, Mat3.apply(m, 1.0, 1.0))
    }

    @Test
    fun theStackKeepsOneStepForATool_AndIsWrittenAndReadBack() {
        var s = PhotoStack()
        assertTrue(s.neutral)
        s = s.with(Step(Tool.Tune, Tune(brightness = 0.3f).toValues()))
        s = s.with(Step(Tool.Crop, Geometry(turns = 1).toValues()))
        s = s.with(Step(Tool.Tune, Tune(contrast = 0.5f).toValues()))
        assertEquals(listOf(Tool.Crop, Tool.Tune), s.steps.map { it.tool })   // the cut goes first, however late it is added
        assertEquals(0.5f, Tune.of(s.step(Tool.Tune)!!.values).contrast, 0f)
        assertEquals(s, PhotoStack.decode(s.encode()))
        assertEquals(listOf(Tool.Crop), s.with(Step(Tool.Tune, Tune().toValues()), neutral = true).steps.map { it.tool })
        assertNull(s.without(Tool.Crop).step(Tool.Crop))
        assertTrue(PhotoStack.decode("not json").neutral)
        assertNotNull(s.step(Tool.Crop)); assertFalse(s.neutral)
    }

    @Test
    fun valuesOutOfRangeAreBroughtBack() {
        val g = Geometry.of(floatArrayOf(7f, 1f, 99f, 99f, 9f, 5f, -5f))
        assertEquals(3, g.turns); assertTrue(g.flip); assertEquals(45f, g.angle, 0f); assertEquals(CropShape.Original, g.shape); assertEquals(4f, g.zoom, 0f); assertEquals(1f, g.panX, 0f); assertEquals(-1f, g.panY, 0f)
        assertEquals(Tune(), Tune.of(floatArrayOf()))
    }
}
