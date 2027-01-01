package com.metrowin.launcher.edit

import com.metrowin.launcher.photos.edit.Brush
import com.metrowin.launcher.photos.edit.BrushMath
import com.metrowin.launcher.photos.edit.Geometry
import com.metrowin.launcher.photos.edit.GeometryMath
import com.metrowin.launcher.photos.edit.Heal
import com.metrowin.launcher.photos.edit.HealMath
import com.metrowin.launcher.photos.edit.HealSpot
import com.metrowin.launcher.photos.edit.Mat3
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.SelPoint
import com.metrowin.launcher.photos.edit.Selective
import com.metrowin.launcher.photos.edit.SelectiveMath
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Stroke
import com.metrowin.launcher.photos.edit.Tool
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioLocalTest {
    @Test
    fun aPointChangesWhatIsNearItAndNothingBeyondItsRadius() {
        val grey = floatArrayOf(0.4f, 0.4f, 0.4f)
        val s = Selective(listOf(SelPoint(0.5f, 0.5f, 0.2f, brightness = 1f)))
        assertTrue(SelectiveMath.apply(grey, grey, 0.5f, 0.5f, 400, 300, s)[0] > 0.6f)
        assertArrayEquals(grey, SelectiveMath.apply(grey, grey, 0.95f, 0.5f, 400, 300, s), 1e-6f)
        // Nearer is stronger; the weight is 1 at the point and 0 at the radius.
        val near = SelectiveMath.apply(grey, grey, 0.52f, 0.5f, 400, 300, s)[0]; val far = SelectiveMath.apply(grey, grey, 0.6f, 0.5f, 400, 300, s)[0]
        assertTrue(near > far && far > 0.4f)
        assertEquals(1f, SelectiveMath.weight(s.points[0], 0.5f, 0.5f, 400, 300), 1e-6f)
        assertEquals(0f, SelectiveMath.weight(s.points[0], 0.7f, 0.5f, 400, 300), 1e-6f)   // 0.2 of the long side away
        // Saturation, contrast and structure go their ways; a point that does nothing changes nothing.
        val red = floatArrayOf(0.8f, 0.3f, 0.3f)
        val flat = SelectiveMath.apply(red, red, 0.5f, 0.5f, 400, 300, Selective(listOf(SelPoint(0.5f, 0.5f, 0.3f, saturation = -1f))))
        assertEquals(flat[0], flat[2], 1e-5f)
        assertTrue(SelectiveMath.apply(floatArrayOf(0.7f, 0.7f, 0.7f), grey, 0.5f, 0.5f, 400, 300, Selective(listOf(SelPoint(0.5f, 0.5f, 0.3f, structure = 0.5f))))[0] > 0.7f)
        assertArrayEquals(red, SelectiveMath.apply(red, red, 0.5f, 0.5f, 400, 300, Selective(listOf(SelPoint(0.5f, 0.5f)))), 0f)
    }

    @Test
    fun theControlPointsAreKeptReadBackAndLimited() {
        val s = Selective(listOf(SelPoint(0.2f, 0.3f, 0.1f, 0.5f, -0.5f, 0.25f, 0.75f), SelPoint(0.9f, 0.1f)))
        assertEquals(s.points, Selective.of(s.toValues()).points)
        assertEquals(Selective.MAX, Selective.of(FloatArray(Selective.PER * 20)).points.size)
        assertEquals(0.02f, Selective.of(FloatArray(Selective.PER)).points[0].radius, 0f)
        assertTrue(Selective().neutral)
        val stack = PhotoStack().with(Step(Tool.Selective, s.toValues()))
        assertEquals(stack, PhotoStack.decode(stack.encode()))
    }

    @Test
    fun theBrushIsKeptReadBackAndGrowsPointByPoint() {
        val b = Brush(0.5f, -0.2f, 0.3f, 0.1f, listOf(Stroke(false, 0.05f, floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f)), Stroke(true, 0.02f, floatArrayOf(0.5f, 0.5f))))
        assertEquals(b, Brush.of(b.toValues()))
        assertTrue(Brush().neutral); assertTrue(Brush.of(floatArrayOf()).neutral)
        // A cut-off list is read as far as it goes.
        assertEquals(1, Brush.of(b.toValues().copyOf(b.toValues().size - 3)).strokes.size)
        val g = Brush(strokes = listOf(Stroke(false, 0.08f, floatArrayOf(0.5f, 0.5f))))
        assertEquals(g, g.grown(0.5f, 0.51f))                         // too near: ignored
        assertEquals(4, g.grown(0.6f, 0.5f).strokes[0].points.size)
        assertEquals(Brush.MAX_STROKES, Brush().let { var x = it; repeat(Brush.MAX_STROKES + 20) { x = x.withStroke(Stroke(false, 0.05f, floatArrayOf(0.5f, 0.5f))) }; x }.strokes.size)
    }

    @Test
    fun theBrushChangesOnlyWhatIsPainted() {
        val px = floatArrayOf(0.4f, 0.4f, 0.4f)
        val b = Brush(exposure = 1f)
        assertArrayEquals(px, BrushMath.apply(px, 0f, b), 1e-6f)
        assertTrue(BrushMath.apply(px, 1f, b)[0] > 0.7f)
        assertEquals((BrushMath.apply(px, 1f, b)[0] + 0.4f) / 2f, BrushMath.apply(px, 0.5f, b)[0], 1e-5f)
        val warm = BrushMath.apply(px, 1f, Brush(warmth = 1f)); assertTrue(warm[0] > warm[2])
        val grey = BrushMath.apply(floatArrayOf(0.8f, 0.3f, 0.3f), 1f, Brush(saturation = -1f)); assertEquals(grey[0], grey[2], 1e-5f)
        assertTrue(BrushMath.apply(floatArrayOf(0.7f, 0.7f, 0.7f), 1f, Brush(contrast = 0.5f))[0] > 0.7f)
    }

    private fun gradient(w: Int, h: Int) = IntArray(w * h) { i -> val x = i % w; val y = i / w; val v = 40 + x * 160 / w; (0xFF shl 24) or (v shl 16) or ((v + y / 8) shl 8) or (v / 2 + 30) }

    @Test
    fun healingFillsASpotFromItsSurroundings() {
        val w = 200; val h = 200
        val px = gradient(w, h)
        val clean = px.copyOf()
        for (y in 0 until h) for (x in 0 until w) if ((x - 100) * (x - 100) + (y - 100) * (y - 100) <= 100) px[y * w + x] = 0xFF000000.toInt()   // a black disc of 10 pixels
        HealMath.heal(px, w, h, listOf(HealSpot(0.5f, 0.5f, 12f / 200f)))
        var worst = 0
        for (y in 90..110) for (x in 90..110) for (c in 0..2) worst = maxOf(worst, Math.abs(((px[y * w + x] ushr (16 - 8 * c)) and 0xFF) - ((clean[y * w + x] ushr (16 - 8 * c)) and 0xFF)))
        assertTrue("worst difference $worst", worst <= 12)
        // Far from the spot nothing changed.
        for (x in 0 until 60) assertEquals(clean[100 * w + x], px[100 * w + x])
    }

    @Test
    fun healingLeavesAPictureAloneWhenThereIsNoRoomAndKeepsItsSpotsInRange() {
        val w = 30; val h = 30
        val px = gradient(w, h); val copy = px.copyOf()
        HealMath.heal(px, w, h, listOf(HealSpot(0.5f, 0.5f, 0.2f)))       // the surroundings do not fit in the picture
        assertArrayEquals(copy, px)
        assertEquals(Heal.MAX, Heal.of(FloatArray(3 * 50)).spots.size)
        val s = Heal(listOf(HealSpot(0.1f, 0.2f, 0.03f)))
        assertEquals(s.spots, Heal.of(s.toValues()).spots)
    }

    @Test
    fun aMatrixAndItsInverseCancelAndTheCutCanBeFollowedBack() {
        val g = Geometry(turns = 1, angle = 7f, flip = true)
        val m = GeometryMath.toSource(g, 400, 300)
        val back = Mat3.inverse(m)!!
        val p = Mat3.apply(m, 0.3, 0.6); val q = Mat3.apply(back, p[0], p[1])
        assertEquals(0.3, q[0], 1e-9); assertEquals(0.6, q[1], 1e-9)
        assertEquals(null, Mat3.inverse(DoubleArray(9)))
    }
}
