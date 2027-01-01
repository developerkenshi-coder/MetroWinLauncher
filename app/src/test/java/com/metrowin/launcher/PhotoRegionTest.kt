package com.metrowin.launcher

import androidx.compose.ui.geometry.Offset
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.photos.covers
import com.metrowin.launcher.photos.toRaw
import com.metrowin.launcher.photos.visibleRect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoRegionTest {
    @Test
    fun zoomedInTheMiddleShowsTheMiddle() {
        // 4000 x 3000 in a 1000 x 1000 box: fitted 1000 x 750; at 4x the box shows a quarter of the width (1000 px) and a third of the height (1000 px), plus a quarter more each side.
        val r = visibleRect(4000, 3000, 1000f, 1000f, 4f, Offset.Zero)!!
        assertTrue(r[0] in 1200..1300 && r[2] in 2700..2800)
        assertTrue(r[1] in 700..800 && r[3] in 2200..2300)
    }

    @Test
    fun draggedToACornerStaysInsideThePicture() {
        // The picture moved right as far as it goes shows its left edge.
        val r = visibleRect(4000, 3000, 1000f, 1000f, 4f, Offset(1500f, 0f))!!
        assertTrue(r[0] == 0)
        assertTrue(r[2] <= 4000 && r[3] <= 3000)
    }

    @Test
    fun noBoxNoPart() {
        assertNull(visibleRect(4000, 3000, 0f, 0f, 4f, Offset.Zero))
        assertNull(visibleRect(0, 0, 1000f, 1000f, 4f, Offset.Zero))
    }

    @Test
    fun aPartCoversWhatIsInsideIt() {
        assertTrue(covers(intArrayOf(0, 0, 100, 100), intArrayOf(10, 10, 90, 90)))
        assertFalse(covers(intArrayOf(0, 0, 100, 100), intArrayOf(10, 10, 120, 90)))
    }

    @Test
    fun sidewaysPicturesAreCutWhereTheyLie() {
        // A file 400 wide and 300 high, shown upright (300 x 400) by a quarter turn. The upright part 0,0..100,50 (top left) is, in the file, its bottom left: x 0..50, y 200..300.
        assertArrayEquals(intArrayOf(0, 200, 50, 300), toRaw(intArrayOf(0, 0, 100, 50), ExifInterface.ORIENTATION_ROTATE_90, 400, 300))
        // Turned the other way, the same part is the top right.
        assertArrayEquals(intArrayOf(350, 0, 400, 100), toRaw(intArrayOf(0, 0, 100, 50), ExifInterface.ORIENTATION_ROTATE_270, 400, 300))
        assertArrayEquals(intArrayOf(300, 250, 400, 300), toRaw(intArrayOf(0, 0, 100, 50), ExifInterface.ORIENTATION_ROTATE_180, 400, 300))
        assertNotNull(toRaw(intArrayOf(0, 0, 1, 1), ExifInterface.ORIENTATION_NORMAL, 1, 1))
        assertNull(toRaw(intArrayOf(0, 0, 1, 1), ExifInterface.ORIENTATION_FLIP_HORIZONTAL, 1, 1))
    }
}
