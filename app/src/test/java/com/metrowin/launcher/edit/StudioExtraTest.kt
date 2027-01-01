package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.DoubleExposure
import com.metrowin.launcher.photos.edit.DoubleMath
import com.metrowin.launcher.photos.edit.FrameMath
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Perspective
import com.metrowin.launcher.photos.edit.PerspectiveMath
import com.metrowin.launcher.photos.edit.PictureFrame
import com.metrowin.launcher.photos.edit.Portrait
import com.metrowin.launcher.photos.edit.PortraitMath
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.TextMark
import com.metrowin.launcher.photos.edit.TextMath
import com.metrowin.launcher.photos.edit.Tool
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioExtraTest {
    @Test
    fun noTiltChangesNothingAndATiltNeverShowsWhatIsOutsideTheSource() {
        val none = Perspective()
        for ((u, v) in listOf(0f to 0f, 1f to 1f, 0.3f to 0.8f)) assertArrayEquals(floatArrayOf(u, v), PerspectiveMath.source(u, v, none), 1e-6f)
        for (p in listOf(Perspective(1f, 0f), Perspective(-1f, 1f), Perspective(0.4f, -0.7f), Perspective(-1f, -1f))) {
            for (u in listOf(0f, 0.5f, 1f)) for (v in listOf(0f, 0.5f, 1f)) {
                val s = PerspectiveMath.source(u, v, p)
                assertTrue("$p $u,$v -> ${s.toList()}", s[0] in -1e-5f..1.00001f && s[1] in -1e-5f..1.00001f)
            }
        }
        // The middle stays where it is; a vertical tilt makes the top and the bottom of the picture differ.
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), PerspectiveMath.source(0.5f, 0.5f, Perspective(0.6f, 0f)), 1e-6f)
        assertTrue(PerspectiveMath.source(0f, 0f, Perspective(0.6f, 0f))[0] != PerspectiveMath.source(0f, 1f, Perspective(0.6f, 0f))[0])
    }

    @Test
    fun theFrameHasTheColourAroundTheSmallerPictureAndTheMirrorTurnsTheEdgeOver() {
        assertEquals(0.8f, FrameMath.reflect(1.2f), 1e-6f); assertEquals(0.2f, FrameMath.reflect(-0.2f), 1e-6f); assertEquals(0.3f, FrameMath.reflect(2.3f), 1e-5f); assertEquals(1f, FrameMath.reflect(1f), 0f)
        val f = PictureFrame(width = 0.1f, r = 1f, g = 0f, b = 0f)
        val grey = { _: Float, _: Float -> floatArrayOf(0.5f, 0.5f, 0.5f) }
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), FrameMath.apply(0.02f, 0.5f, 400, 300, f, grey), 1e-6f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0.5f), FrameMath.apply(0.5f, 0.5f, 400, 300, f, grey), 1e-6f)
        // The picture is brought smaller: the place at a tenth from the edge shows the very edge of the picture.
        var seen = floatArrayOf()
        FrameMath.apply(0.1f, 0.5f, 400, 300, f) { u, v -> seen = floatArrayOf(u, v); floatArrayOf(0f, 0f, 0f) }
        assertEquals(0f, seen[0], 1e-6f)
        // The mirror gives the reflected place, and rounded corners leave the colour in the corner of the picture.
        FrameMath.apply(0.02f, 0.5f, 400, 300, f.copy(mirror = true)) { u, v -> seen = floatArrayOf(u, v); floatArrayOf(0f, 0f, 0f) }
        assertEquals(FrameMath.reflect((0.02f - 0.5f) / 0.8f + 0.5f), seen[0], 1e-6f)
        val round = PictureFrame(corner = 1f, r = 0f, g = 0f, b = 1f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), FrameMath.apply(0.001f, 0.001f, 400, 300, round, grey), 1e-6f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 0.5f), FrameMath.apply(0.5f, 0.5f, 400, 300, round, grey), 1e-6f)
        assertTrue(PictureFrame().neutral); assertTrue(!PictureFrame(corner = 0.2f).neutral)
    }

    @Test
    fun theTextIsKeptLetterByLetterAndTheShadowOnlyDarkens() {
        val t = TextMark("Ciao è\nmondo ñ", 0.3f, 0.7f, 0.1f, 1f, 0.5f, 0f, false)
        assertEquals(t, TextMark.of(t.toValues()))
        assertEquals(TextMark.MAX_LENGTH, TextMark.of(TextMark("x".repeat(500)).toValues()).text.length)
        assertTrue(TextMark().neutral); assertTrue(TextMark("  ").neutral)
        val c = floatArrayOf(0.5f, 0.5f, 0.5f)
        assertArrayEquals(c, TextMath.apply(c, 0f, 0f, t), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, 0.5f, 0f), TextMath.apply(c, 1f, 1f, t), 1e-6f)
        assertTrue(TextMath.apply(c, 0f, 1f, t).all { it < 0.5f })
        assertEquals(TextMark(), TextMark.of(floatArrayOf()))
    }

    @Test
    fun theSecondPictureIsLaidOverAsTheModeSaysAndFillsTheFirst() {
        val c = floatArrayOf(0.8f, 0.4f, 0.2f); val d = floatArrayOf(0.5f, 0.5f, 0.5f)
        assertArrayEquals(c, DoubleMath.apply(c, d, DoubleExposure(0, 0f, "x")), 1e-6f)
        assertArrayEquals(d, DoubleMath.apply(c, d, DoubleExposure(0, 1f, "x")), 1e-6f)
        assertArrayEquals(floatArrayOf(0.4f, 0.2f, 0.1f), DoubleMath.apply(c, d, DoubleExposure(2, 1f, "x")), 1e-6f)
        assertArrayEquals(floatArrayOf(0.9f, 0.7f, 0.6f), DoubleMath.apply(c, d, DoubleExposure(1, 1f, "x")), 1e-6f)
        assertArrayEquals(floatArrayOf(0.8f, 0.5f, 0.5f), DoubleMath.apply(c, d, DoubleExposure(3, 1f, "x")), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, 0.75f), DoubleMath.fit(400, 300, 300, 300), 1e-6f)
        assertArrayEquals(floatArrayOf(0.75f, 1f), DoubleMath.fit(300, 300, 400, 300), 1e-6f)
        val e = DoubleExposure(2, 0.3f, "content://media/external/images/media/42?x=é")
        assertEquals(e, DoubleExposure.of(e.toValues()))
        assertTrue(DoubleExposure().neutral)
    }

    @Test
    fun aSoftSkinChangesSkinWithoutEdgesAndNothingElse() {
        val skin = floatArrayOf(0.8f, 0.6f, 0.5f); val blue = floatArrayOf(0.2f, 0.3f, 0.9f)
        assertTrue(PortraitMath.skin(skin) > 0.9f); assertEquals(0f, PortraitMath.skin(blue), 1e-6f)
        val soft = floatArrayOf(0.75f, 0.58f, 0.48f)
        assertArrayEquals(skin, PortraitMath.apply(skin, soft, Portrait(0f)), 1e-6f)
        assertTrue(PortraitMath.apply(skin, soft, Portrait(1f))[0] < 0.8f)
        assertArrayEquals(blue, PortraitMath.apply(blue, floatArrayOf(0.4f, 0.4f, 0.4f), Portrait(1f)), 1e-6f)
        val edge = floatArrayOf(0.2f, 0.15f, 0.1f)   // a dark line on the skin
        assertArrayEquals(skin, PortraitMath.apply(skin, edge, Portrait(1f)), 1e-3f)
    }

    @Test
    fun theToolsThatMoveThingsGoFirstInTheirOrderAndTheStackIsKept() {
        var s = PhotoStack()
        s = s.with(Step(Tool.Tune, floatArrayOf(0.2f)))
        s = s.with(Step(Tool.Frame, PictureFrame(0.1f).toValues()))
        s = s.with(Step(Tool.Text, TextMark("a").toValues()))
        s = s.with(Step(Tool.Perspective, Perspective(0.3f, 0f).toValues()))
        s = s.with(Step(Tool.Crop, floatArrayOf(1f)))
        assertEquals(listOf(Tool.Crop, Tool.Perspective, Tool.Frame, Tool.Tune, Tool.Text), s.steps.map { it.tool })
        assertEquals(listOf(Tool.Crop, Tool.Perspective, Tool.Frame, Tool.Tune, Tool.Portrait, Tool.Text), s.with(Step(Tool.Portrait, floatArrayOf(0.5f))).steps.map { it.tool })
        assertEquals(s, PhotoStack.decode(s.encode()))
        // Changing a step keeps its place.
        assertEquals(listOf(Tool.Crop, Tool.Perspective, Tool.Frame, Tool.Tune, Tool.Text), s.with(Step(Tool.Frame, PictureFrame(0.2f).toValues())).steps.map { it.tool })
    }
}
