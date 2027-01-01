package com.metrowin.launcher

import com.metrowin.launcher.photos.CropAspect
import com.metrowin.launcher.photos.EditMath
import com.metrowin.launcher.photos.EditState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arithmetic of the editor: turns, cuts, and the matrix of brightness and contrast. */
class PhotoEditTest {
    @Test
    fun aQuarterTurnSwapsTheSidesAndTwoDoNot() {
        assertEquals(400 to 300, EditMath.turned(400, 300, 0))
        assertEquals(300 to 400, EditMath.turned(400, 300, 1))
        assertEquals(400 to 300, EditMath.turned(400, 300, 2))
        assertEquals(300 to 400, EditMath.turned(400, 300, 3))
    }

    @Test
    fun theLargestCutOfAShapeSitsInTheMiddle() {
        assertArrayEquals(intArrayOf(0, 0, 400, 300), EditMath.cut(400, 300, CropAspect.Original, 1f, 0f, 0f))
        assertArrayEquals(intArrayOf(50, 0, 350, 300), EditMath.cut(400, 300, CropAspect.Square, 1f, 0f, 0f))
        // 16:9 of 400 by 300: 400 wide, 225 tall, in the middle.
        val wide = EditMath.cut(400, 300, CropAspect.R169, 1f, 0f, 0f)
        assertEquals(400, wide[2] - wide[0]); assertEquals(225, wide[3] - wide[1]); assertEquals(37, wide[1])
    }

    @Test
    fun aPictureThatStandsKeepsTheShapeStandingToo() {
        val cut = EditMath.cut(300, 400, CropAspect.R43, 1f, 0f, 0f)
        assertEquals("4:3 of a picture that stands is 3:4", 300, cut[2] - cut[0])
        assertEquals(400, cut[3] - cut[1])
    }

    @Test
    fun zoomingClosesTheCutAndThePanMovesItWithinThePicture() {
        val zoomed = EditMath.cut(400, 300, CropAspect.Original, 2f, 0f, 0f)
        assertEquals(200, zoomed[2] - zoomed[0]); assertEquals(150, zoomed[3] - zoomed[1])
        assertEquals(100, zoomed[0])
        val left = EditMath.cut(400, 300, CropAspect.Original, 2f, -1f, -1f)
        assertEquals(0, left[0]); assertEquals(0, left[1])
        val right = EditMath.cut(400, 300, CropAspect.Original, 2f, 1f, 1f)
        assertEquals(400, right[2]); assertEquals(300, right[3])
        // Never out of the picture, whatever is asked.
        val wild = EditMath.cut(400, 300, CropAspect.Square, 9f, 7f, -7f)
        assertTrue(wild[0] >= 0 && wild[1] >= 0 && wild[2] <= 400 && wild[3] <= 300 && wild[2] > wild[0] && wild[3] > wild[1])
        assertEquals("a zoom under one is one", EditMath.cut(400, 300, CropAspect.Original, 1f, 0f, 0f).toList(), EditMath.cut(400, 300, CropAspect.Original, 0.2f, 0f, 0f).toList())
    }

    @Test
    fun theMiddleOfTheSlidersLeavesTheColoursAlone() {
        val m = EditMath.matrix(0.5f, 0.5f)
        assertEquals(1f, m[0], 0f); assertEquals(0f, m[4], 0f); assertEquals(1f, m[6], 0f); assertEquals(0f, m[14], 0f); assertEquals(1f, m[18], 0f)
        val brighter = EditMath.matrix(1f, 0.5f)
        assertEquals(80f, brighter[4], 0.001f)
        val darker = EditMath.matrix(0f, 0.5f)
        assertEquals(-80f, darker[4], 0.001f)
        val sharper = EditMath.matrix(0.5f, 1f)
        assertEquals(1.5f, sharper[0], 0f); assertEquals(-64f, sharper[4], 0.001f)
        val flatter = EditMath.matrix(0.5f, 0f)
        assertEquals(0.5f, flatter[0], 0f); assertEquals(64f, flatter[4], 0.001f)
    }

    @Test
    fun aStateKnowsWhenItChangedAnything() {
        assertFalse(EditState().changed)
        assertTrue(EditState(turns = 1).changed)
        assertTrue(EditState(contrast = 0.6f).changed)
        assertFalse(EditState(turns = 0).copy(panX = 0f).changed)
    }

    @Test
    fun straighteningBringsThePictureCloserOnlyAsMuchAsNeeded() {
        assertEquals(1f, EditMath.straightenScale(400, 300, 0f), 0.0001f)
        // 45 degrees on a square: the corners need the square root of two.
        assertEquals(1.4142f, EditMath.straightenScale(300, 300, 45f), 0.001f)
        // The same turn either way, and a wide picture needs more than a square one.
        assertEquals(EditMath.straightenScale(400, 300, 10f), EditMath.straightenScale(400, 300, -10f), 0f)
        assertTrue(EditMath.straightenScale(400, 300, 10f) > EditMath.straightenScale(300, 300, 10f))
    }

    @Test
    fun everyFilterButNoneHasAFullMatrixAndKeepsOpacity() {
        assertEquals(null, EditMath.filterMatrix(com.metrowin.launcher.photos.EditFilter.None))
        com.metrowin.launcher.photos.EditFilter.entries.filter { it != com.metrowin.launcher.photos.EditFilter.None }.forEach {
            val m = EditMath.filterMatrix(it)!!
            assertEquals(20, m.size); assertEquals(1f, m[18], 0f); assertEquals(0f, m[19], 0f)
        }
    }

    @Test
    fun aRectangleDrawnAnyWayRoundIsWhole() {
        assertArrayEquals(floatArrayOf(0.2f, 0.1f, 0.6f, 0.9f), EditMath.rectOf(0.6f, 0.9f, 0.2f, 0.1f), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0.5f), EditMath.rectOf(-3f, 0.5f, 7f, -1f), 0f)
        assertEquals(8, EditMath.blockSide(100, 100)); assertEquals(75, EditMath.blockSide(4000, 3000))
    }

    @Test
    fun marksAndFiltersCountAsAChange() {
        assertFalse(EditState().changed)
        assertTrue(EditState(filter = com.metrowin.launcher.photos.EditFilter.Sepia).changed)
        assertTrue(EditState(angle = 3f).changed)
        assertTrue(EditState(blocks = listOf(floatArrayOf(0f, 0f, 1f, 1f))).changed)
        assertTrue(EditState(strokes = listOf(com.metrowin.launcher.photos.Stroke(0, floatArrayOf(0f, 0f)))).changed)
    }

    @Test
    fun aTextCountsAsAChange() {
        assertTrue(EditState(texts = listOf(com.metrowin.launcher.photos.Label("hi", 0.5f, 0.5f, 0))).changed)
    }

    @Test
    fun aFreeCutIsWhatWasDrawnAndNeverLeavesThePicture() {
        assertArrayEquals(intArrayOf(100, 60, 300, 240), EditMath.cut(400, 300, CropAspect.Free, 1f, 0f, 0f, floatArrayOf(0.25f, 0.2f, 0.75f, 0.8f)))
        assertArrayEquals(intArrayOf(0, 0, 400, 300), EditMath.cut(400, 300, CropAspect.Free, 1f, 0f, 0f))
        // A cut with no size (a touch with no drag) is one pixel, not nothing.
        val dot = EditMath.cut(400, 300, CropAspect.Free, 1f, 0f, 0f, floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f))
        assertTrue(dot[2] > dot[0] && dot[3] > dot[1])
    }
}
