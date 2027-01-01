package com.metrowin.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.metrowin.launcher.photos.decodeSoft
import com.metrowin.launcher.photos.edit.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * The studio on a real photo of a phone camera (a wide-gamut JPEG with a colour profile, which the system decodes to another kind of bitmap than a plain picture does), as the screens give it
 * to the studio. The photo is put on the phone by hand (`adb push cat.jpg /sdcard/Pictures/`); without it the tests are skipped.
 */
@RunWith(AndroidJUnit4::class)
class StudioPhotoTest {
    private val file = File("/sdcard/Pictures/cat.jpg")
    private lateinit var studio: Studio
    private lateinit var photo: Bitmap

    @Before fun open() {
        assumeTrue("no photo on the phone", file.exists())
        studio = Studio()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, "android.permission.READ_MEDIA_IMAGES")
        photo = decodeSoft(context, Uri.fromFile(file), 1600) ?: error("the photo cannot be read")
    }
    @After fun close() { if (::studio.isInitialized) studio.close() }

    private fun meanDiff(a: Bitmap, b: Bitmap): Double {
        assertEquals(a.width, b.width); assertEquals(a.height, b.height)
        var sum = 0L; var n = 0
        for (y in 0 until a.height step 4) for (x in 0 until a.width step 4) {
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q)); n += 3
        }
        return sum.toDouble() / n
    }

    @Test fun theWholeStudioWorksOnARealPhoto() = runBlocking { everyTool(studio) }

    @Test fun theWholeStudioWorksOnTheProcessorToo() = runBlocking {
        val cpu = Studio(chip = false)
        try { everyTool(cpu); assertTrue(cpu.cpu) } finally { cpu.close() }
    }

    private suspend fun everyTool(studio: Studio) {
        println("PHOTO ${photo.width}x${photo.height} ${photo.config} ${photo.colorSpace}")
        assertTrue(studio.available())
        assertTrue("load ${photo.config}", studio.load(photo))
        val plain = studio.render(PhotoStack())
        assertNotNull("render of no steps", plain)
        val steps = listOf(
            Step(Tool.Tune, Tune(brightness = 0.4f, contrast = 0.4f, saturation = 0.5f, ambience = 0.5f).toValues()),
            Step(Tool.WhiteBalance, WhiteBalance(0.6f, 0.3f).toValues()),
            Step(Tool.Curves, CurveMath.identity().also { it[1] = 0.05f; it[3] = 0.95f; it[2] = 0.7f }),
            Step(Tool.Hsl, FloatArray(24).also { it[3] = 0.8f; it[4] = 0.8f; it[0] = 0.8f }),
            Step(Tool.Details, Details(0.8f, 0.8f).toValues()),
            Step(Tool.Tonality, Tonality(0.8f, 0.8f, 0.8f).toValues()),
            Step(Tool.Vignette, Vignette(-0.8f).toValues()),
            Step(Tool.BlackWhite, BlackWhite(1, 1f).toValues()),
            Step(Tool.Grain, Grain(1f, 0.3f).toValues()),
            Step(Tool.Lens, LensBlur(false, 1f, 0.1f, 0.3f, 0.5f, 0.5f, 0f).toValues()),
            Step(Tool.Selective, Selective(listOf(SelPoint(0.5f, 0.4f, 0.4f, 0.8f, 0.5f, 0.5f, 0.5f))).toValues()),
            Step(Tool.Brush, Brush(0.8f, 0f, 0f, 0f, listOf(Stroke(false, 0.15f, floatArrayOf(0.2f, 0.2f, 0.8f, 0.8f)))).toValues()),
            Step(Tool.Heal, Heal(listOf(HealSpot(0.5f, 0.5f, 0.05f))).toValues()),
            Step(Tool.Perspective, Perspective(0.6f, 0.4f).toValues()),
            Step(Tool.Frame, PictureFrame(0.1f, 0.4f, false, 1f, 0f, 0f).toValues()),
            Step(Tool.Text, TextMark("Hi", 0.5f, 0.5f, 0.2f).toValues()),
            Step(Tool.Portrait, Portrait(1f).toValues()),
            Step(Tool.Gradient, Gradient(false, false, 0.5f, 0.5f, 0.3f, 0f, 0.4f, 0.8f, 0.3f, 0f, 0f).toValues()),
            Step(Tool.Denoise, Denoise(1f, 1f).toValues()),
            Step(Tool.LensFix, LensFix(0.8f, 0.8f).toValues()),
            Step(Tool.Hdr, Hdr(1f).toValues()),
            Step(Tool.Crop, Geometry(turns = 1).toValues()),
        )
        for (s in steps) {
            val out = studio.render(PhotoStack().with(s))
            assertNotNull("render of ${s.tool}", out)
            if (s.tool == Tool.Crop) { assertEquals(plain!!.height, out!!.width); continue }
            if (s.tool == Tool.Heal) continue   // a spot of the photo: may be nothing worth healing
            assertEquals(plain!!.width, out!!.width)
            val d = meanDiff(plain, out)
            assertTrue("${s.tool} changes the photo by $d of 255", d > 0.3)
        }
        val all = studio.render(steps.fold(PhotoStack()) { st, s -> st.with(s) })
        assertNotNull("all together", all)
    }

    @Test
    fun theWholePhotoIsSavedAtFullSize() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val limit = studio.maxSide().coerceAtLeast(1024)
        val stack = PhotoStack().with(Step(Tool.Tune, Tune(contrast = 0.3f, ambience = 0.4f).toValues())).with(Step(Tool.Vignette, Vignette(-0.5f).toValues()))
        var done = false
        for (side in listOf(8192, 6144, 4096, 3000, 2048).map { minOf(it, limit) }.distinct()) {
            val t = System.currentTimeMillis()
            val full = decodeSoft(context, Uri.fromFile(file), side)
            println("FULL try $side: ${full?.width}x${full?.height} ${full?.config} decoded in ${System.currentTimeMillis() - t} ms (chip max $limit)")
            if (full == null) continue
            val out = studio.process(full, stack)
            println("FULL process ${out?.width}x${out?.height} in ${System.currentTimeMillis() - t} ms")
            if (out == null) { full.recycle(); continue }
            val bytes = java.io.ByteArrayOutputStream()
            assertTrue("jpeg", out.compress(Bitmap.CompressFormat.JPEG, 95, bytes))
            println("FULL JPEG ${bytes.size()} bytes at $side, ${System.currentTimeMillis() - t} ms")
            assertEquals(full.width, out.width)
            done = true; break
        }
        assertTrue("saved at some size", done)
    }

    /** The photo saved in tiles (small ones, to have many seams) against the photo made whole by one pass. */
    private suspend fun tiledAgainstWhole(stack: PhotoStack, work: Int = 1024) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = Uri.fromFile(file)
        val whole = decodeSoft(context, uri, 100000)!!
        val want = studio.process(whole, stack)!!
        val out = java.io.ByteArrayOutputStream()
        TileSource(context, uri).use { src ->
            val t = System.currentTimeMillis()
            var tiles = 0
            assertTrue("tiled save", studio.saveTiled(src, stack, null, out, 100, work = work) { _, n -> tiles = n })
            println("TILED ${src.width}x${src.height} orient ${src.orientation} -> ${out.size()} bytes, $tiles tiles, ${System.currentTimeMillis() - t} ms")
        }
        val got = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
        assertNotNull("the joined JPEG is read", got)
        assertEquals(want.width, got.width); assertEquals(want.height, got.height)
        var sum = 0L; var big = 0; var n = 0
        for (y in 0 until want.height step 3) for (x in 0 until want.width step 3) {
            val a = want.getPixel(x, y); val b = got.getPixel(x, y)
            // The brightness only: the copy keeps the colours at half the detail (as every JPEG does), which a noisy picture shows.
            val d = 3 * abs((77 * (Color.red(a) - Color.red(b)) + 150 * (Color.green(a) - Color.green(b)) + 29 * (Color.blue(a) - Color.blue(b))) shr 8)
            sum += d; n++; if (d > 36) big++
        }
        println("TILED mean ${sum / (3.0 * n)} big ${big.toDouble() / n}")
        println("TILED ${stack.steps.map { it.tool }} mean ${sum / (3.0 * n)} big ${big.toDouble() / n}")
        assertTrue("${stack.steps.map { it.tool }}: mean diff ${sum / (3.0 * n)}", sum / (3.0 * n) < 2.0)
        assertTrue("seams: ${big.toDouble() / n} of pixels far off", big.toDouble() / n < 0.002)
    }

    @Test fun savedInTilesIsTheSameAsWhole() = runBlocking {
        val tools = listOf(
            Step(Tool.Tune, Tune(contrast = 0.3f, ambience = 0.6f).toValues()), Step(Tool.Vignette, Vignette(-0.5f).toValues()), Step(Tool.Grain, Grain(1f, 0.3f).toValues()),
            Step(Tool.Selective, Selective(listOf(SelPoint(0.5f, 0.4f, 0.4f, 0.8f, 0.5f, 0.5f, 0.5f))).toValues()),
            Step(Tool.Details, Details(0.8f, 0.8f).toValues()), Step(Tool.Hdr, Hdr(1f).toValues()), Step(Tool.Denoise, Denoise(1f, 1f).toValues()), Step(Tool.Portrait, Portrait(1f).toValues()),
            Step(Tool.Gradient, Gradient(false, false, 0.5f, 0.5f, 0.3f, 0f, 0.4f, 0.8f, 0.3f, 0f, 0f).toValues()),
            Step(Tool.Brush, Brush(0.8f, 0f, 0f, 0f, listOf(Stroke(false, 0.15f, floatArrayOf(0.2f, 0.2f, 0.8f, 0.8f)))).toValues()),
            Step(Tool.Text, TextMark("Hi", 0.5f, 0.5f, 0.1f).toValues()), Step(Tool.Tonality, Tonality(0.8f, 0.8f, 0.8f).toValues()),
        )
        tiledAgainstWhole(tools.take(4).fold(PhotoStack()) { st, x -> st.with(x) }, work = 1024)
        for (t in tools) tiledAgainstWhole(PhotoStack().with(t), work = 1536)
    }

    @Test fun savedInTilesWithTurnAndCrop() = runBlocking {
        tiledAgainstWhole(PhotoStack().with(Step(Tool.Crop, Geometry(turns = 1, angle = 7f, zoom = 1.5f, panX = 0.3f, panY = -0.2f).toValues())).with(Step(Tool.Tune, Tune(contrast = 0.3f, ambience = 0.6f).toValues()))
            .with(Step(Tool.Lens, LensBlur(false, 1f, 0.1f, 0.3f, 0.5f, 0.5f, 0f).toValues())), work = 1536)
    }

    /** A photo of more than 100 megapixels (put on the phone by hand as /sdcard/Pictures/big.jpg) saved whole in tiles, as a file in the gallery to look at. */
    @Test fun aHugePhotoIsSavedWhole() = runBlocking {
        val big = File("/sdcard/Pictures/big.jpg")
        assumeTrue("no big photo", big.exists())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val stack = PhotoStack().with(Step(Tool.Tune, Tune(contrast = 0.3f, ambience = 0.4f).toValues())).with(Step(Tool.Vignette, Vignette(-0.5f).toValues())).with(Step(Tool.Details, Details(0.5f, 0.3f).toValues()))
        val t = System.currentTimeMillis()
        var last = 0
        val uri = TileSource(context, Uri.fromFile(big)).use { src ->
            println("HUGE ${src.width}x${src.height} orient ${src.orientation} icc ${src.icc.size}")
            var ok = false
            val u = com.metrowin.launcher.photos.PhotoMedia.insert(context, "huge_tiled_test.jpg", "image/jpeg", "Pictures/", 0L, false) { s ->
                ok = runBlocking { studio.saveTiled(src, stack, null, s, 95) { d, n -> if (d * 10 / n != last) { last = d * 10 / n; println("HUGE ${d * 100 / n}% at ${System.currentTimeMillis() - t} ms") } } }
            }
            assertTrue("saved", ok); u
        }
        println("HUGE done in ${System.currentTimeMillis() - t} ms: $uri")
        assertNotNull(uri)
    }
}
