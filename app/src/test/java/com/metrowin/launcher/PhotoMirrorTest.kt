package com.metrowin.launcher

import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoMirror
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoMirrorTest {
    private fun p(id: Long, at: Long, mod: Long = 1, video: Boolean = false, album: String = "Camera", name: String = "") = Photo(id, album, at, false, video = video, modified = mod, name = name)

    @Test
    fun onlyNewAndChangedPicturesAreWaitingNewestFirst() {
        val all = listOf(p(1, 100), p(2, 300), p(3, 200, mod = 5), p(4, 400, video = true))
        val done = mapOf(1L to 1L, 3L to 1L)
        assertEquals(listOf(-4L, 2L, 3L), PhotoMirror.pending(all, done, videos = true).map { it.key })
        assertEquals(listOf(2L, 3L), PhotoMirror.pending(all, done, videos = false).map { it.key })
        assertEquals(emptyList<Long>(), PhotoMirror.pending(all, mapOf(1L to 1L, 2L to 1L, 3L to 5L, -4L to 1L), true).map { it.key })
    }

    @Test
    fun namesAreMadeSafeAndGivenWhenMissing() {
        assertEquals("a_b_c", PhotoMirror.safe("a/b:c", "x"))
        assertEquals("x", PhotoMirror.safe("  ..  ", "x"))
        assertEquals("IMG_7.jpg", PhotoMirror.fileName(p(7, 0)))
        assertEquals("VID_8.mp4", PhotoMirror.fileName(p(8, 0, video = true)))
        assertEquals("IMG_001.jpg", PhotoMirror.fileName(p(9, 0, name = "IMG_001.jpg")))
        assertEquals("Other", PhotoMirror.folderName(p(1, 0, album = "")))
        assertEquals("WhatsApp Images", PhotoMirror.folderName(p(1, 0, album = "WhatsApp Images")))
    }
}
