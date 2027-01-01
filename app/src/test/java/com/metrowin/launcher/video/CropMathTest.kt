package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.Crop
import com.metrowin.launcher.photos.video.CropMath
import com.metrowin.launcher.photos.video.CropShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {
    private fun ratio(c: Crop, w: Int, h: Int) = c.width * w / (c.height * h)

    @Test
    fun theOriginalShapeAtNoZoomIsTheWholePicture() {
        assertEquals(Crop(), CropMath.rect(1920, 1080, CropShape.Original, 1f, 0f, 0f))
    }

    @Test
    fun aSquareOfAWidePictureIsTheMiddleSquare() {
        val c = CropMath.rect(1920, 1080, CropShape.Square, 1f, 0f, 0f)
        assertEquals(1f, ratio(c, 1920, 1080), 0.01f)
        assertEquals(1f, c.height, 0.001f)
        assertEquals((1f - 1080f / 1920f) / 2f, c.left, 0.001f)
    }

    @Test
    fun everyShapeKeepsItsRatioAndStaysInsideAtAnyZoomAndPan() {
        for (shape in CropShape.entries) for (zoom in listOf(1f, 2f, 4f)) for (pan in listOf(-1f, 0f, 1f)) {
            val c = CropMath.rect(1920, 1080, shape, zoom, pan, -pan)
            assertTrue("$shape $zoom $pan", c.left >= 0f && c.top >= 0f && c.right <= 1.0001f && c.bottom <= 1.0001f && c.width > 0f && c.height > 0f)
            if (shape.ratio != null) assertEquals("$shape $zoom", shape.ratio!!, ratio(c, 1920, 1080), 0.03f)
        }
    }

    @Test
    fun zoomClosesTheCropAndPanMovesItToTheEdges() {
        val c = CropMath.rect(1000, 1000, CropShape.Original, 2f, -1f, 1f)
        assertEquals(0.5f, c.width, 0.001f); assertEquals(0f, c.left, 0.001f); assertEquals(1f, c.bottom, 0.001f)
        assertEquals(Crop(), CropMath.rect(0, 0, CropShape.Square, 3f, 0f, 0f))
    }
}
