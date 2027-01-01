package com.metrowin.launcher

import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoCategory
import com.metrowin.launcher.photos.Swipe
import com.metrowin.launcher.photos.SwipeQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoSwipeTest {
    private fun p(id: Long, at: Long, video: Boolean = false) = Photo(id, "Camera", at, false, video = video)

    @Test
    fun candidatesLeaveOutWhatWasKeptOrPutAside() {
        val all = listOf(p(1, 300), p(2, 100), p(3, 200), p(4, 400, video = true))
        assertEquals(listOf(2L, 3L, 1L, 4L), SwipeQueue.candidates(all, emptySet(), emptySet(), PhotoCategory.All, true).map { it.id })
        assertEquals(listOf(4L, 1L, 3L, 2L), SwipeQueue.candidates(all, emptySet(), emptySet(), PhotoCategory.All, false).map { it.id })
        assertEquals(listOf(3L, 1L), SwipeQueue.candidates(all, kept = setOf(2L), limbo = setOf(-4L), PhotoCategory.All, true).map { it.id })
        assertEquals(listOf(4L), SwipeQueue.candidates(all, emptySet(), emptySet(), PhotoCategory.Videos, true).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), SwipeQueue.candidates(all, emptySet(), emptySet(), PhotoCategory.Photos, true).map { it.id })
    }

    @Test
    fun aDragMeansLeftDeleteRightKeepUpLimbo() {
        // A card 1000 wide and 1600 tall: a third of the width sideways, or a fifth of the height up, is enough.
        assertEquals(Swipe.Delete, SwipeQueue.verdict(-400f, 0f, 1000f, 1600f))
        assertEquals(Swipe.Keep, SwipeQueue.verdict(400f, 50f, 1000f, 1600f))
        assertEquals(Swipe.Limbo, SwipeQueue.verdict(20f, -400f, 1000f, 1600f))
        assertNull(SwipeQueue.verdict(100f, -100f, 1000f, 1600f))
        // Down never counts, and a long sideways pull that also goes up a little is still a side.
        assertNull(SwipeQueue.verdict(0f, 900f, 1000f, 1600f))
        assertEquals(Swipe.Delete, SwipeQueue.verdict(-700f, -150f, 1000f, 1600f))
    }
}
