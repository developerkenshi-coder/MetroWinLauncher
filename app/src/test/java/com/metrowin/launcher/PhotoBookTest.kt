package com.metrowin.launcher

import com.metrowin.launcher.photos.PhotoBookMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoBookTest {
    @Test
    fun theBoxesStayInsideTheMarginsAndNeverOverlap() {
        for (per in listOf(1, 2, 4)) for (captions in listOf(true, false)) {
            val boxes = PhotoBookMath.boxes(per, captions)
            assertEquals(per, boxes.size)
            boxes.forEach { assertTrue(it.left >= PhotoBookMath.MARGIN - 0.01f && it.top >= PhotoBookMath.MARGIN - 0.01f && it.right <= PhotoBookMath.PAGE_W - PhotoBookMath.MARGIN + 0.01f && it.bottom <= PhotoBookMath.PAGE_H - PhotoBookMath.MARGIN + 0.01f && it.width() > 0 && it.height() > 0) }
            for (i in boxes.indices) for (j in i + 1 until boxes.size) assertFalse("$per $captions $i $j", android.graphics.RectF.intersects(boxes[i], boxes[j]))
        }
    }

    @Test
    fun aPictureIsFittedAndCentredNotCut() {
        val box = android.graphics.RectF(0f, 0f, 200f, 100f)
        val wide = PhotoBookMath.fit(400, 100, box)
        assertEquals(200f, wide.width(), 0.01f); assertEquals(50f, wide.height(), 0.01f); assertEquals(25f, wide.top, 0.01f)
        val tall = PhotoBookMath.fit(100, 400, box)
        assertEquals(100f, tall.height(), 0.01f); assertEquals(25f, tall.width(), 0.01f); assertEquals(87.5f, tall.left, 0.01f)
    }

    @Test
    fun theBookHasAPageForEveryPerPageAndTheCover() {
        assertEquals(1, PhotoBookMath.pages(1, 4, false))
        assertEquals(3, PhotoBookMath.pages(10, 4, false))
        assertEquals(6, PhotoBookMath.pages(10, 2, true))
    }
}
