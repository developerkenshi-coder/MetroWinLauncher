package com.metrowin.launcher.player

import android.database.MatrixCursor
import android.provider.MediaStore
import com.metrowin.launcher.music.MusicLibrary
import com.metrowin.launcher.music.Track
import com.metrowin.launcher.music.VideoItem
import com.metrowin.launcher.music.VideoLibrary
import com.metrowin.launcher.music.VideoReader
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VideoLibraryTest {
    private val videos = listOf(
        VideoItem(1, "Holiday in Rome", 60_000, addedAt = 5, folder = "Camera", height = 2160),
        VideoItem(2, "Café", 120_000, addedAt = 9, folder = "Movies", height = 1080),
        VideoItem(3, "Old clip", 5_000, addedAt = 1, folder = "Camera", height = 480),
    )

    @Test
    fun theNewestVideosComeFirstAndSearchIgnoresCaseAndAccents() {
        assertEquals(listOf(2L, 1L), VideoLibrary.newest(videos, 2).map { it.id })
        assertEquals(listOf(2L), VideoLibrary.search(videos, "CAFE").map { it.id })
        assertEquals(listOf(1L, 3L), VideoLibrary.search(videos, "camera").map { it.id })
        assertEquals(listOf(1L), VideoLibrary.search(videos, "camera rome").map { it.id })
        assertEquals(3, VideoLibrary.search(videos, " ").size)
    }

    @Test
    fun theQualityIsNamedFromTheHeight() {
        assertEquals("4K", VideoLibrary.quality(2160))
        assertEquals("1080p", VideoLibrary.quality(1080))
        assertEquals("720p", VideoLibrary.quality(720))
        assertEquals("480p", VideoLibrary.quality(480))
        assertEquals("", VideoLibrary.quality(0))
    }

    @Test
    fun theReaderTurnsRowsIntoVideosAndAMissingColumnIsEmpty() {
        val cursor = MatrixCursor(arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.HEIGHT))
        cursor.addRow(arrayOf<Any?>(7L, " Clip ", 90_000L, 1080))
        val video = VideoReader.parse(cursor).single()
        assertEquals(7L, video.id)
        assertEquals("Clip", video.title)
        assertEquals(90_000L, video.durationMs)
        assertEquals("", video.folder)
        assertEquals(1080, video.height)
        assertEquals(0L, video.addedAt)
    }

    @Test
    fun theListsWithAJumpListAreUnderTheLetterWithoutAccentOrUnderAHash() {
        assertEquals("C", MusicLibrary.letterOf("Café"))
        assertEquals("A", MusicLibrary.letterOf("  álbum"))
        assertEquals("#", MusicLibrary.letterOf("1999"))
        assertEquals("#", MusicLibrary.letterOf(""))
        assertEquals("#", MusicLibrary.letterOf("¿Qué?"))
        assertEquals("Ж", MusicLibrary.letterOf("жук"))
    }

    @Test
    fun theNewPageHasTheAlbumsWithTheNewestSongsFirst() {
        val tracks = listOf(
            Track(1, "Old", "A", album = "First", albumId = 1, addedAt = 10), Track(2, "Mid", "B", album = "Second", albumId = 2, addedAt = 50),
            Track(3, "New", "A", album = "First", albumId = 1, addedAt = 90),
        )
        assertEquals(listOf("First", "Second"), MusicLibrary.newAlbums(tracks).map { it.name })
        assertEquals(1, MusicLibrary.newAlbums(tracks, 1).size)
    }
}
