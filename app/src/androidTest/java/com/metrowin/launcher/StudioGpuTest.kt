package com.metrowin.launcher

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.metrowin.launcher.photos.edit.BlackWhite
import com.metrowin.launcher.photos.edit.Brush
import com.metrowin.launcher.photos.edit.Heal
import com.metrowin.launcher.photos.edit.HealSpot
import com.metrowin.launcher.photos.edit.SelPoint
import com.metrowin.launcher.photos.edit.Selective
import com.metrowin.launcher.photos.edit.SelectiveMath
import com.metrowin.launcher.photos.edit.Stroke
import com.metrowin.launcher.photos.edit.BlackWhiteMath
import com.metrowin.launcher.photos.edit.Grain
import com.metrowin.launcher.photos.edit.GrainMath
import com.metrowin.launcher.photos.edit.LensBlur
import com.metrowin.launcher.photos.edit.Looks
import com.metrowin.launcher.photos.edit.CurveMath
import com.metrowin.launcher.photos.edit.Details
import com.metrowin.launcher.photos.edit.Geometry
import com.metrowin.launcher.photos.edit.HslMath
import com.metrowin.launcher.photos.edit.Tonality
import com.metrowin.launcher.photos.edit.Vignette
import com.metrowin.launcher.photos.edit.VignetteMath
import com.metrowin.launcher.photos.edit.WhiteBalance
import com.metrowin.launcher.photos.edit.WhiteBalanceMath
import com.metrowin.launcher.photos.edit.PhotoStack
import com.metrowin.launcher.photos.edit.Step
import com.metrowin.launcher.photos.edit.Studio
import com.metrowin.launcher.photos.edit.StudioCpu
import com.metrowin.launcher.photos.edit.Gradient
import com.metrowin.launcher.photos.edit.GradientMath
import com.metrowin.launcher.photos.edit.LensFix
import com.metrowin.launcher.photos.edit.LensFixMath
import com.metrowin.launcher.photos.edit.Hdr
import com.metrowin.launcher.photos.edit.Denoise
import com.metrowin.launcher.photos.edit.DoubleExposure
import com.metrowin.launcher.photos.edit.DoubleMath
import com.metrowin.launcher.photos.edit.FrameMath
import com.metrowin.launcher.photos.edit.Perspective
import com.metrowin.launcher.photos.edit.PerspectiveMath
import com.metrowin.launcher.photos.edit.PictureFrame
import com.metrowin.launcher.photos.edit.Portrait
import com.metrowin.launcher.photos.edit.TextMark
import com.metrowin.launcher.photos.edit.Tool
import com.metrowin.launcher.photos.edit.ToneMath
import com.metrowin.launcher.photos.edit.Tune
import com.metrowin.launcher.photos.video.CropShape
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** On a device: the shaders of the studio against the reference maths in Kotlin, pixel by pixel. */
@RunWith(AndroidJUnit4::class)
class StudioGpuTest {
    private lateinit var studio: Studio

    @Before fun open() { studio = Studio(); assertTrue("no OpenGL ES 3", runBlocking { studio.available() }) }
    @After fun close() { studio.close() }

    private fun colours(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        for (y in 0 until h) for (x in 0 until w) b.setPixel(x, y, Color.rgb(x * 255 / (w - 1), y * 255 / (h - 1), (x + y) * 255 / (w + h - 2)))
    }

    private fun near(a: Int, b: Int, tolerance: Int) = abs(Color.red(a) - Color.red(b)) <= tolerance && abs(Color.green(a) - Color.green(b)) <= tolerance && abs(Color.blue(a) - Color.blue(b)) <= tolerance

    @Test
    fun withNoStepThePictureComesBackAsItWent() = runBlocking {
        val src = colours(64, 48)
        val out = studio.process(src, PhotoStack())!!
        for (y in 0 until 48) for (x in 0 until 64) assertTrue("$x,$y want ${Integer.toHexString(src.getPixel(x, y))} got ${Integer.toHexString(out.getPixel(x, y))} | row47 ${Integer.toHexString(out.getPixel(x, 47))} col63 ${Integer.toHexString(out.getPixel(63, y))}", near(src.getPixel(x, y), out.getPixel(x, y), 1))
    }

    @Test
    fun tuneAgreesWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val tune = Tune(brightness = 0.3f, contrast = 0.4f, saturation = -0.3f, ambience = 0f, highlights = -0.5f, shadows = 0.6f, warmth = 0.5f)
        val out = studio.process(src, PhotoStack().with(Step(Tool.Tune, tune.toValues())))!!
        var worst = 0
        for (y in 0 until 48) for (x in 0 until 64) {
            val p = src.getPixel(x, y)
            val rgb = floatArrayOf(Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f)
            val want = ToneMath.apply(rgb, rgb, tune)
            val got = out.getPixel(x, y)
            worst = maxOf(worst, abs(Math.round(want[0] * 255) - Color.red(got)), abs(Math.round(want[1] * 255) - Color.green(got)), abs(Math.round(want[2] * 255) - Color.blue(got)))
        }
        assertTrue("worst difference $worst of 255", worst <= 3)
    }

    @Test
    fun ambienceBrightensWhatIsBrighterThanItsSurroundings() = runBlocking {
        // A grey field with a lighter square in the middle: the square gets lighter with ambience, the field next to it darker.
        // The look reaches a fraction of the picture, so what changes is the edge of the square: just inside it gets lighter, just outside darker.
        val src = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 256) for (x in 0 until 256) b.setPixel(x, y, if (x in 96..159 && y in 96..159) Color.rgb(170, 170, 170) else Color.rgb(110, 110, 110)) }
        val out = studio.process(src, PhotoStack().with(Step(Tool.Tune, Tune(ambience = 0.8f).toValues())))!!
        assertTrue(Color.red(out.getPixel(100, 128)) > 170)
        assertTrue(Color.red(out.getPixel(92, 128)) < 110)
    }

    @Test
    fun aTurnAFlipAndACutMoveThePixelsWhereTheyShould() = runBlocking {
        val src = colours(8, 6)
        suspend fun run(g: Geometry) = studio.process(src, PhotoStack().with(Step(Tool.Crop, g.toValues())))!!
        // A quarter turn clockwise: the result is 6 by 8 and its top row is the left column of the source, bottom to top.
        val turned = run(Geometry(turns = 1))
        assertEquals(6, turned.width); assertEquals(8, turned.height)
        for (y in 0 until 8) for (x in 0 until 6) assertTrue("turn $x,$y", near(turned.getPixel(x, y), src.getPixel(y, 5 - x), 2))
        val flipped = run(Geometry(flip = true))
        for (y in 0 until 6) for (x in 0 until 8) assertTrue("flip $x,$y", near(flipped.getPixel(x, y), src.getPixel(7 - x, y), 2))
        val half = run(Geometry(turns = 2))
        for (y in 0 until 6) for (x in 0 until 8) assertTrue("180 $x,$y", near(half.getPixel(x, y), src.getPixel(7 - x, 5 - y), 2))
        val square = run(Geometry(shape = CropShape.Square))
        assertEquals(6, square.width); assertEquals(6, square.height)
        for (y in 0 until 6) for (x in 0 until 6) assertTrue("square $x,$y", near(square.getPixel(x, y), src.getPixel(x + 1, y), 2))
    }

    @Test
    fun theLoadedPictureIsRenderedAgainWithoutBeingLoadedAgain() = runBlocking {
        assertTrue(studio.load(colours(32, 24)))
        val a = studio.render(PhotoStack())!!
        val b = studio.render(PhotoStack().with(Step(Tool.Tune, Tune(brightness = 0.5f).toValues())))!!
        assertNotNull(a); assertTrue(Color.red(b.getPixel(5, 5)) > Color.red(a.getPixel(5, 5)))
    }

    /** The picture [src] after one step, against [want] (the reference) at every pixel; the worst difference of 255. */
    private fun worst(src: Bitmap, out: Bitmap, want: (Int, Int, FloatArray) -> FloatArray): Int {
        var worst = 0
        for (y in 0 until src.height) for (x in 0 until src.width) {
            val p = src.getPixel(x, y)
            val w = want(x, y, floatArrayOf(Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f))
            val got = out.getPixel(x, y)
            worst = maxOf(worst, abs(Math.round(w[0] * 255) - Color.red(got)), abs(Math.round(w[1] * 255) - Color.green(got)), abs(Math.round(w[2] * 255) - Color.blue(got)))
        }
        return worst
    }

    @Test
    fun curvesAgreeWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val v = CurveMath.identity().also { it[1] = 0.1f; it[3] = 0.9f; it[CurveMath.POINTS + 2] = 0.7f; it[CurveMath.POINTS * 3 + 1] = 0.4f }
        val out = studio.process(src, PhotoStack().with(Step(Tool.Curves, v)))!!
        val tables = CurveMath.tables(v)
        val w = worst(src, out) { _, _, rgb -> CurveMath.apply(rgb, tables) }
        assertTrue("worst difference $w of 255", w <= 3)
    }

    @Test
    fun whiteBalanceAgreesWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val wb = WhiteBalance(0.6f, -0.4f)
        val out = studio.process(src, PhotoStack().with(Step(Tool.WhiteBalance, wb.toValues())))!!
        val w = worst(src, out) { _, _, rgb -> WhiteBalanceMath.apply(rgb, wb) }
        assertTrue("worst difference $w of 255", w <= 3)
    }

    @Test
    fun colourByColourAgreesWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val v = FloatArray(24) { when (it % 3) { 0 -> if (it < 12) 0.6f else -0.5f; 1 -> if (it % 2 == 0) -0.5f else 0.7f; else -> if (it < 9) 0.5f else -0.4f } }
        val out = studio.process(src, PhotoStack().with(Step(Tool.Hsl, v)))!!
        val w = worst(src, out) { _, _, rgb -> HslMath.apply(rgb, v) }
        // Near a grey the hue is not stable and a colour near a boundary may fall on the other side: a few pixels may differ, so what counts is how many do.
        var far = 0
        for (y in 0 until 48) for (x in 0 until 64) {
            val p = src.getPixel(x, y); val g = out.getPixel(x, y)
            val r = HslMath.apply(floatArrayOf(Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f), v)
            if (abs(Math.round(r[0] * 255) - Color.red(g)) > 4 || abs(Math.round(r[1] * 255) - Color.green(g)) > 4 || abs(Math.round(r[2] * 255) - Color.blue(g)) > 4) far++
        }
        assertTrue("worst $w of 255, $far pixels of ${64 * 48} differ", far <= 30)
    }

    @Test
    fun vignetteAgreesWithTheReference() = runBlocking {
        val src = colours(64, 48)
        for (v in listOf(Vignette(-0.8f, 0.3f, 0.6f), Vignette(0.7f, 0.5f, 0.2f))) {
            val out = studio.process(src, PhotoStack().with(Step(Tool.Vignette, v.toValues())))!!
            val w = worst(src, out) { x, y, rgb -> VignetteMath.apply(rgb, (x + 0.5f) / 64f, (y + 0.5f) / 48f, v) }
            assertTrue("$v worst difference $w of 255", w <= 3)
        }
    }

    @Test
    fun detailsAndTonalityMakeTheEdgeOfASquareStandOut() = runBlocking {
        val src = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 256) for (x in 0 until 256) b.setPixel(x, y, if (x in 96..159 && y in 96..159) Color.rgb(150, 150, 150) else Color.rgb(100, 100, 100)) }
        for ((name, step) in listOf("structure" to Step(Tool.Details, Details(structure = 0.8f).toValues()), "sharpen" to Step(Tool.Details, Details(sharpen = 0.8f).toValues()), "tonality" to Step(Tool.Tonality, Tonality(low = 0.8f, mid = 0.8f, high = 0.8f).toValues()))) {
            val out = studio.process(src, PhotoStack().with(step))!!
            // The fine sharpening of a small picture reaches only the pixel next to the edge.
            val (inside, outside) = if (name == "sharpen") 96 to 95 else 98 to 94
            assertTrue("$name inside", Color.red(out.getPixel(inside, 128)) > 150)
            assertTrue("$name outside", Color.red(out.getPixel(outside, 128)) < 100)
            assertTrue("$name far inside is unchanged", abs(150 - Color.red(out.getPixel(128, 128))) <= 3)
            assertTrue("$name far outside is unchanged", abs(100 - Color.red(out.getPixel(10, 10))) <= 3)
        }
        val soft = studio.process(src, PhotoStack().with(Step(Tool.Details, Details(structure = -0.8f).toValues())))!!
        assertTrue("soft ${(110 until 146).map { Color.red(soft.getPixel(98, it)) }.average()}", (110 until 146).map { Color.red(soft.getPixel(98, it)) }.average() < 149.9)   // the noise of the last copy has a mean of nothing
    }

    @Test
    fun theSourceIsNotChangedByAnyStepAndSeveralStepsRunOneAfterTheOther() = runBlocking {
        assertTrue(studio.load(colours(48, 32)))
        val stack = PhotoStack().with(Step(Tool.Tune, Tune(contrast = 0.3f).toValues())).with(Step(Tool.Curves, CurveMath.identity().also { it[2] = 0.7f }))
            .with(Step(Tool.Hsl, FloatArray(24) { 0.3f })).with(Step(Tool.Details, Details(0.5f, 0.5f).toValues())).with(Step(Tool.Vignette, Vignette(-0.5f).toValues()))
        val first = studio.render(stack)!!
        val plain = studio.render(PhotoStack())!!
        val again = studio.render(stack)!!
        val src = colours(48, 32)
        for (y in 0 until 32) for (x in 0 until 48) { assertTrue("source $x,$y", near(src.getPixel(x, y), plain.getPixel(x, y), 1)); assertEquals(first.getPixel(x, y), again.getPixel(x, y)) }
    }

    @Test
    fun blackAndWhiteAgreesWithTheReference() = runBlocking {
        val src = colours(64, 48)
        for (b in listOf(BlackWhite(0, 1f), BlackWhite(1, 1f), BlackWhite(4, 0.6f))) {
            val out = studio.process(src, PhotoStack().with(Step(Tool.BlackWhite, b.toValues())))!!
            val w = worst(src, out) { _, _, rgb -> BlackWhiteMath.apply(rgb, b) }
            assertTrue("$b worst difference $w of 255", w <= 3)
        }
    }

    @Test
    fun grainAgreesWithTheReferenceExceptOnTheEdgeOfACell() = runBlocking {
        val src = colours(64, 48)
        val g = Grain(0.8f, 0.3f)
        val out = studio.process(src, PhotoStack().with(Step(Tool.Grain, g.toValues())))!!
        var far = 0
        for (y in 0 until 48) for (x in 0 until 64) {
            val p = src.getPixel(x, y)
            val r = GrainMath.apply(floatArrayOf(Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f), (x + 0.5f) / 64f, (y + 0.5f) / 48f, 64, 48, g)
            val got = out.getPixel(x, y)
            if (abs(Math.round(r[0] * 255) - Color.red(got)) > 3 || abs(Math.round(r[1] * 255) - Color.green(got)) > 3 || abs(Math.round(r[2] * 255) - Color.blue(got)) > 3) far++
        }
        assertTrue("$far pixels of ${64 * 48} differ", far <= 40)
        assertTrue("the grain changes the picture", worst(src, out) { _, _, rgb -> rgb } > 8)
    }

    @Test
    fun lensBlurKeepsTheSharpPartAndSmoothsTheRest() = runBlocking {
        // A fine chequer: sharp it has full contrast; blurred, it goes towards grey.
        val src = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 256) for (x in 0 until 256) b.setPixel(x, y, if ((x / 2 + y / 2) % 2 == 0) Color.WHITE else Color.BLACK) }
        val out = studio.process(src, PhotoStack().with(Step(Tool.Lens, LensBlur(amount = 1f, size = 0.1f, feather = 0.1f).toValues())))!!
        for (y in 126..131) for (x in 126..131) assertEquals("middle $x,$y", src.getPixel(x, y), out.getPixel(x, y))
        var spread = 0
        for (x in 8..40) spread = maxOf(spread, abs(Color.red(out.getPixel(x, 8)) - 128))
        assertTrue("corner is still sharp: $spread", spread < 90)
        val band = studio.process(src, PhotoStack().with(Step(Tool.Lens, LensBlur(linear = true, amount = 1f, size = 0.1f, feather = 0.1f).toValues())))!!
        assertEquals(src.getPixel(10, 128), band.getPixel(10, 128)); assertEquals(src.getPixel(250, 129), band.getPixel(250, 129))
        assertTrue(abs(Color.red(band.getPixel(20, 8)) - 128) < 90)
    }

    @Test
    fun everyLookRendersAndTheOriginalLookChangesNothing() = runBlocking {
        val src = colours(96, 64)
        for ((i, look) in Looks.all.withIndex()) {
            val out = studio.process(src, Looks.apply(PhotoStack(), look))!!
            assertEquals(96, out.width); assertEquals(64, out.height)
            if (i == 0) { for (y in 0 until 64) for (x in 0 until 96) assertTrue(near(src.getPixel(x, y), out.getPixel(x, y), 1)) }
            else assertTrue("look $i changes the picture", worst(src, out) { _, _, rgb -> rgb } > 3)
        }
    }

    @Test
    fun selectivePointsAgreeWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val sel = Selective(listOf(SelPoint(0.3f, 0.4f, 0.3f, 0.6f, 0.3f, -0.4f), SelPoint(0.8f, 0.7f, 0.25f, -0.5f, 0f, 0.6f)))
        val out = studio.process(src, PhotoStack().with(Step(Tool.Selective, sel.toValues())))!!
        val w = worst(src, out) { x, y, rgb -> SelectiveMath.apply(rgb, rgb, (x + 0.5f) / 64f, (y + 0.5f) / 48f, 64, 48, sel) }
        assertTrue("worst difference $w of 255", w <= 3)
        // A point of structure brightens the edge of a square near it, and leaves the far side alone.
        val sq = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 256) for (x in 0 until 256) b.setPixel(x, y, if (x in 96..159 && y in 96..159) Color.rgb(150, 150, 150) else Color.rgb(100, 100, 100)) }
        val st = studio.process(sq, PhotoStack().with(Step(Tool.Selective, Selective(listOf(SelPoint(0.5f, 0.5f, 0.6f, structure = 1f))).toValues())))!!
        assertTrue("inside ${Color.red(st.getPixel(98, 128))}", Color.red(st.getPixel(97, 128)) > 150); assertTrue("outside ${Color.red(st.getPixel(94, 128))}", Color.red(st.getPixel(94, 128)) < 100)
        assertEquals(100, Color.red(st.getPixel(5, 5)))
    }

    @Test
    fun theBrushChangesOnlyWhereItPainted() = runBlocking {
        val src = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.rgb(100, 100, 100)) }
        val painted = Brush(exposure = 0.8f, strokes = listOf(Stroke(false, 0.08f, floatArrayOf(0.25f, 0.5f, 0.35f, 0.5f))))
        val out = studio.process(src, PhotoStack().with(Step(Tool.Brush, painted.toValues())))!!
        assertTrue("on the stroke", Color.red(out.getPixel(60, 50)) > 150)
        assertEquals("far from it", 100, Color.red(out.getPixel(170, 50)))
        // An erasing stroke over it takes the change away again.
        val erased = painted.withStroke(Stroke(true, 0.2f, floatArrayOf(0.3f, 0.5f)))
        val gone = studio.process(src, PhotoStack().with(Step(Tool.Brush, erased.toValues())))!!
        assertTrue("erased", abs(Color.red(gone.getPixel(60, 50)) - 100) <= 3)
        // A brush with no paint changes nothing.
        val none = studio.process(src, PhotoStack().with(Step(Tool.Brush, Brush(exposure = 1f).toValues())))!!
        assertEquals(100, Color.red(none.getPixel(60, 50)))
    }

    @Test
    fun healingTakesASpotOutAndTheLoadedPictureIsKept() = runBlocking {
        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 200) for (x in 0 until 200) b.setPixel(x, y, Color.rgb(40 + x * 160 / 200, 90, 60)) }
        val spotted = src.copy(Bitmap.Config.ARGB_8888, true).also { b -> for (y in 90..110) for (x in 90..110) b.setPixel(x, y, Color.BLACK) }
        val stack = PhotoStack().with(Step(Tool.Heal, Heal(listOf(HealSpot(0.5f, 0.5f, 0.07f))).toValues()))
        val out = studio.process(spotted, stack)!!
        assertTrue("spot healed: ${Integer.toHexString(out.getPixel(100, 100))}", Color.red(out.getPixel(100, 100)) > 100)
        assertEquals(Color.BLACK, spotted.getPixel(100, 100))                    // the picture given was not touched
        assertTrue(studio.load(spotted))
        val a = studio.render(stack)!!; val b = studio.render(stack)!!; val plain = studio.render(PhotoStack())!!
        assertEquals(a.getPixel(100, 100), b.getPixel(100, 100)); assertTrue(Color.red(a.getPixel(100, 100)) > 100)
        assertEquals(Color.BLACK, plain.getPixel(100, 100))
    }

    /** What [colours] holds at a place of the picture (0 to 1 each way), as the chip would read it between the pixels. */
    private fun gradient(u: Float, v: Float, w: Int, h: Int): FloatArray {
        val tx = (u * w - 0.5f).coerceIn(0f, w - 1f); val ty = (v * h - 0.5f).coerceIn(0f, h - 1f)
        return floatArrayOf(tx / (w - 1f), ty / (h - 1f), (tx + ty) / (w + h - 2f))
    }

    @Test
    fun perspectiveAndFrameAgreeWithTheReference() = runBlocking {
        val src = colours(64, 48)
        val p = Perspective(0.5f, -0.4f)
        val tilted = studio.process(src, PhotoStack().with(Step(Tool.Perspective, p.toValues())))!!
        val w1 = worst(src, tilted) { x, y, _ -> val s = PerspectiveMath.source((x + 0.5f) / 64f, (y + 0.5f) / 48f, p); gradient(s[0], s[1], 64, 48) }
        assertTrue("perspective, worst difference $w1 of 255", w1 <= 3)
        for (f in listOf(PictureFrame(0.1f, 0f, false, 0.9f, 0.2f, 0.1f), PictureFrame(0.15f, 0f, true), PictureFrame(0.08f, 0.6f, false, 0f, 0f, 1f))) {
            val out = studio.process(src, PhotoStack().with(Step(Tool.Frame, f.toValues())))!!
            val w2 = worst(src, out) { x, y, _ -> FrameMath.apply((x + 0.5f) / 64f, (y + 0.5f) / 48f, 64, 48, f) { u, v -> gradient(u, v, 64, 48) } }
            assertTrue("frame $f, worst difference $w2 of 255", w2 <= 3)
        }
    }

    @Test
    fun theTextShowsWhereItIsPutAndTheDoubleExposureAgreesWithTheReference() = runBlocking {
        val grey = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.rgb(100, 100, 100)) }
        val out = studio.process(grey, PhotoStack().with(Step(Tool.Text, TextMark("Hi", 0.5f, 0.5f, 0.3f, 1f, 1f, 1f, true).toValues())))!!
        var white = 0; var dark = 0
        for (y in 0 until 100) for (x in 0 until 200) { val r = Color.red(out.getPixel(x, y)); if (r > 220) white++; if (r < 90) dark++ }
        assertTrue("letters $white", white > 100); assertTrue("shadow $dark", dark > 20)
        assertEquals(100, Color.red(out.getPixel(3, 3))); assertEquals(100, Color.red(out.getPixel(196, 96)))
        val plain = studio.process(grey, PhotoStack().with(Step(Tool.Text, TextMark("Hi", 0.5f, 0.5f, 0.3f, 1f, 1f, 1f, false).toValues())))!!
        var darkPlain = 0
        for (y in 0 until 100) for (x in 0 until 200) if (Color.red(plain.getPixel(x, y)) < 95) darkPlain++
        assertEquals("no shadow", 0, darkPlain)
        // The second picture is cut to the shape of the first and laid over it as the mode says.
        val other = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.rgb(200, 40, 0)) }
        for (mode in 0 until DoubleExposure.MODES) {
            val e = DoubleExposure(mode, 0.7f, "x")
            val res = studio.process(grey, PhotoStack().with(Step(Tool.Double, e.toValues())), other)!!
            val w = worst(grey, res) { _, _, rgb -> DoubleMath.apply(rgb, floatArrayOf(200 / 255f, 40 / 255f, 0f), e) }
            assertTrue("mode $mode, worst difference $w of 255", w <= 3)
        }
        // Without the second picture the step does nothing.
        assertEquals(100, Color.red(studio.process(grey, PhotoStack().with(Step(Tool.Double, DoubleExposure(0, 1f, "x").toValues())))!!.getPixel(50, 50)))
    }

    @Test
    fun aSoftSkinSmoothsSkinAndLeavesOtherColours() = runBlocking {
        fun checker(a: Int, b: Int) = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { bm -> for (y in 0 until 300) for (x in 0 until 300) bm.setPixel(x, y, if ((x + y) % 2 == 0) a else b) }
        val skin = checker(Color.rgb(210, 160, 130), Color.rgb(190, 142, 118))
        val soft = studio.process(skin, PhotoStack().with(Step(Tool.Portrait, Portrait(1f).toValues())))!!
        val before = abs(Color.red(skin.getPixel(150, 150)) - Color.red(skin.getPixel(151, 150)))
        val after = abs(Color.red(soft.getPixel(150, 150)) - Color.red(soft.getPixel(151, 150)))
        assertTrue("skin $before -> $after", after < before)
        val blue = checker(Color.rgb(40, 60, 230), Color.rgb(30, 50, 200))
        val same = studio.process(blue, PhotoStack().with(Step(Tool.Portrait, Portrait(1f).toValues())))!!
        assertEquals(blue.getPixel(150, 150), same.getPixel(150, 150)); assertEquals(blue.getPixel(151, 150), same.getPixel(151, 150))
    }

    @Test
    fun gradientAndLensCorrectionAgreeWithTheReference() = runBlocking {
        val src = colours(64, 48)
        for (g in listOf(Gradient(false, false, 0.4f, 0.5f, 0.3f, 0f, 0.4f, 0.6f, 0.2f, -0.3f, 0.2f), Gradient(true, true, 0.6f, 0.4f, 0f, 0.3f, 0.3f, -0.5f, 0f, 0.5f, 0f))) {
            val out = studio.process(src, PhotoStack().with(Step(Tool.Gradient, g.toValues())))!!
            val w = worst(src, out) { x, y, rgb -> GradientMath.apply(rgb, (x + 0.5f) / 64f, (y + 0.5f) / 48f, 64, 48, g) }
            assertTrue("gradient $g, worst difference $w of 255", w <= 3)
        }
        for (l in listOf(LensFix(0.7f, 0f), LensFix(-0.8f, 0.6f), LensFix(0f, -1f))) {
            val out = studio.process(src, PhotoStack().with(Step(Tool.LensFix, l.toValues())))!!
            val w = worst(src, out) { x, y, _ ->
                FloatArray(3) { c -> val s = LensFixMath.source((x + 0.5f) / 64f, (y + 0.5f) / 48f, 64, 48, l, c); gradient(s[0], s[1], 64, 48)[c] }
            }
            assertTrue("lens correction $l, worst difference $w of 255", w <= 4)
        }
    }

    @Test
    fun theHdrLiftsTheDarkAndLowersTheBrightAndTheRemoverSmoothsANoisyFlat() = runBlocking {
        val halves = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 100) for (x in 0 until 200) b.setPixel(x, y, if (x < 100) Color.rgb(40, 40, 40) else Color.rgb(220, 220, 220)) }
        val hdr = studio.process(halves, PhotoStack().with(Step(Tool.Hdr, Hdr(1f).toValues())))!!
        assertTrue("dark ${Color.red(hdr.getPixel(10, 50))}", Color.red(hdr.getPixel(10, 50)) > 45)
        assertTrue("bright ${Color.red(hdr.getPixel(190, 50))}", Color.red(hdr.getPixel(190, 50)) < 210)
        val noisy = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 300) for (x in 0 until 300) b.setPixel(x, y, if ((x * 7 + y * 13) % 5 < 2) Color.rgb(100, 100, 100) else Color.rgb(112, 112, 112)) }
        val clean = studio.process(noisy, PhotoStack().with(Step(Tool.Denoise, Denoise(1f, 1f).toValues())))!!
        fun spread(b: Bitmap): Int { var lo = 255; var hi = 0; for (y in 100 until 200) for (x in 100 until 200) { val r = Color.red(b.getPixel(x, y)); lo = minOf(lo, r); hi = maxOf(hi, r) }; return hi - lo }
        assertTrue("noise ${spread(noisy)} -> ${spread(clean)}", spread(clean) < spread(noisy))
    }

    @Test
    fun theLastCopyIsDitheredAndTheColourSpaceOfThePhotoIsKept() = runBlocking {
        // A flat grey with a lift of half a step: a plain rounding would give one value for all, the noise gives both.
        val grey = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.rgb(100, 100, 100)) }
        val out = studio.process(grey, PhotoStack().with(Step(Tool.Tune, Tune(brightness = 2f / 255f).toValues())))!!
        var a = 0; var b = 0
        for (y in 0 until 100) for (x in 0 until 100) { val r = Color.red(out.getPixel(x, y)); if (r == 100) a++ else if (r == 101) b++ }
        assertTrue("100:$a 101:$b", a > 1000 && b > 1000)
        val wide = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888, true, android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.DISPLAY_P3)).also { it.eraseColor(Color.rgb(90, 120, 150)) }
        val res = studio.process(wide, PhotoStack().with(Step(Tool.Tune, Tune(contrast = 0.2f).toValues())))!!
        assertEquals(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.DISPLAY_P3), res.colorSpace)
    }

    @Test
    fun aPictureDrawnAgainWithOneStepChangedGivesWhatAFreshRunGives() = runBlocking {
        val src = colours(120, 90)
        studio.load(src)
        fun stack(t: Float, v: Float) = PhotoStack().with(Step(Tool.Tune, Tune(contrast = t).toValues())).with(Step(Tool.Vignette, Vignette(v).toValues())).with(Step(Tool.BlackWhite, BlackWhite(1, 0.5f).toValues()))
        for (s in listOf(stack(0.2f, -0.3f), stack(0.2f, -0.6f), stack(0.2f, -0.7f), stack(0.5f, -0.7f), stack(0.5f, -0.7f), stack(0.1f, 0.4f), PhotoStack())) {
            val got = studio.render(s)!!; val want = studio.process(src, s)!!
            for (y in 0 until 90 step 7) for (x in 0 until 120 step 5) assertTrue("$s at $x,$y want ${Integer.toHexString(want.getPixel(x, y))} got ${Integer.toHexString(got.getPixel(x, y))}", near(want.getPixel(x, y), got.getPixel(x, y), 1))
        }
    }

    @Test
    fun theProcessorGivesTheSamePicturesAsTheChip() = runBlocking {
        val src = colours(96, 72)
        val exact = PhotoStack().with(Step(Tool.Perspective, Perspective(0.3f, -0.2f).toValues())).with(Step(Tool.Frame, PictureFrame(0.05f, 0.4f, false, 0.9f, 0.8f, 0.1f).toValues()))
            .with(Step(Tool.Tune, Tune(brightness = 0.1f, contrast = 0.2f, saturation = 0.3f, warmth = 0.2f).toValues())).with(Step(Tool.WhiteBalance, WhiteBalance(0.3f, -0.2f).toValues()))
            .with(Step(Tool.Curves, CurveMath.identity().also { it[1] = 0.1f; it[3] = 0.9f }))
            .with(Step(Tool.Hsl, FloatArray(24).also { it[3] = 0.4f; it[10] = -0.5f })).with(Step(Tool.Vignette, Vignette(-0.5f).toValues())).with(Step(Tool.BlackWhite, BlackWhite(2, 0.4f).toValues()))
            .with(Step(Tool.Grain, Grain(0.4f, 0.5f).toValues())).with(Step(Tool.Gradient, Gradient(false, false, 0.5f, 0.5f, 0.3f, 0f, 0.4f, 0.5f, 0.2f, 0f, 0.1f).toValues()))
            .with(Step(Tool.LensFix, LensFix(0.5f, 0.5f).toValues())).with(Step(Tool.Text, TextMark("Hi", 0.5f, 0.5f, 0.2f).toValues()))
        val gpu = studio.process(src, exact)!!; val cpu = StudioCpu.run(src, exact, null)
        assertEquals(gpu.width, cpu.width); assertEquals(gpu.height, cpu.height)
        var worst = 0; var big = 0
        for (y in 0 until gpu.height) for (x in 0 until gpu.width) {
            val a = gpu.getPixel(x, y); val b = cpu.getPixel(x, y)
            val d = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
            worst = maxOf(worst, d); if (d > 6) big++
        }
        // The edge of a cell of the grain or of a letter may fall on the other side of a pixel; everything else agrees.
        assertTrue("worst $worst, pixels off by more than 6: $big of ${gpu.width * gpu.height}", big < gpu.width * gpu.height / 100)
        // The tools that blur use another blur on the processor: the same look, a few steps apart.
        for (t in listOf(Step(Tool.Tune, Tune(ambience = 0.6f).toValues()), Step(Tool.Details, Details(0.5f, 0.3f).toValues()), Step(Tool.Hdr, Hdr(0.7f).toValues()), Step(Tool.Denoise, Denoise(0.6f, 0.6f).toValues()),
            Step(Tool.Lens, LensBlur(false, 0.8f).toValues()), Step(Tool.Portrait, Portrait(1f).toValues()), Step(Tool.Selective, Selective(listOf(SelPoint(0.5f, 0.5f, 0.3f, 0.3f, 0f, 0f, 0.5f))).toValues()))) {
            val one = PhotoStack().with(t)
            val g = studio.process(src, one)!!; val c = StudioCpu.run(src, one, null)
            var sum = 0L
            for (y in 0 until g.height) for (x in 0 until g.width) { val a = g.getPixel(x, y); val b = c.getPixel(x, y); sum += abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) }
            val mean = sum / (3.0 * g.width * g.height)
            assertTrue("${t.tool} mean difference $mean of 255", mean < 4.0)
        }
    }
}
