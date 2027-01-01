package com.metrowin.launcher

import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoQualityTest {
    @Test
    fun aFlatPictureHasNoEdgesAndAChequerHasMany() {
        assertEquals(0, PhotoQuality.laplacianVariance(IntArray(100) { 128 }, 10, 10))
        val chequer = IntArray(100) { if ((it % 10 + it / 10) % 2 == 0) 0 else 255 }
        assertTrue(PhotoQuality.laplacianVariance(chequer, 10, 10) > 10_000)
    }

    @Test
    fun aSoftGradientIsLessSharpThanASharpEdge() {
        val gradient = IntArray(400) { (it % 20) * 12 }
        val step = IntArray(400) { if (it % 20 < 10) 20 else 230 }
        assertTrue(PhotoQuality.laplacianVariance(gradient, 20, 20) < PhotoQuality.laplacianVariance(step, 20, 20))
        assertTrue(PhotoQuality.blurry(PhotoQuality.laplacianVariance(gradient, 20, 20), 120))
        assertFalse(PhotoQuality.blurry(PhotoQuality.laplacianVariance(step, 20, 20), 120))
    }

    @Test
    fun darkAndBurntPicturesHaveTheirOwnGroupsNotTheBlurryOne() {
        assertTrue(PhotoQuality.dark(10)); assertFalse(PhotoQuality.dark(120)); assertFalse(PhotoQuality.dark(-1))
        assertTrue(PhotoQuality.bright(250)); assertFalse(PhotoQuality.bright(120))
        assertFalse("a dark soft picture is dark, not blurry", PhotoQuality.blurry(3, 10))
        assertFalse(PhotoQuality.blurry(-1, 120))
    }

    @Test
    fun theBestOfABurstIsTheSharpestAndNullWhenNoneWasRead() {
        val g = listOf(Photo(1, "", 0, false), Photo(2, "", 0, false), Photo(3, "", 0, false))
        assertEquals(2L, PhotoQuality.best(g, mapOf(1L to 40, 2L to 300, 3L to 120))!!.id)
        assertEquals(3L, PhotoQuality.best(g, mapOf(3L to 5))!!.id)
        assertNull(PhotoQuality.best(g, emptyMap()))
    }
}
