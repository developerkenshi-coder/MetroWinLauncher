package com.metrowin.launcher.player

import com.metrowin.launcher.music.FolderFile
import com.metrowin.launcher.music.FolderRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderRulesTest {
    @Test
    fun aFileIsMusicOrVideoByItsTypeFirstAndByItsNameWhenTheTypeSaysNothing() {
        assertEquals(true, FolderRules.kindOf("a.bin", "video/mp4"))
        assertEquals(false, FolderRules.kindOf("a.bin", "audio/mpeg"))
        assertEquals(false, FolderRules.kindOf("song.FLAC", null))
        assertEquals(true, FolderRules.kindOf("film.mkv", "application/octet-stream"))
        assertNull(FolderRules.kindOf("notes.txt", "text/plain"))
        assertNull(FolderRules.kindOf("noextension", null))
    }

    @Test
    fun tracksAreInFolderOrderAndNumbersCountAsNumbers() {
        fun f(name: String, folder: String = "") = FolderFile("content://x/$folder/$name", name, false, folder)
        val sorted = FolderRules.sorted(listOf(f("10 b.mp3"), f("2 a.mp3"), f("1 z.mp3"), f("Intro.mp3", "/B"), f("x.mp3", "/A"))).map { it.name }
        assertEquals(listOf("1 z.mp3", "2 a.mp3", "10 b.mp3", "x.mp3", "Intro.mp3"), sorted)
        assertTrue(FolderRules.natural("Track 9", "track 10") < 0)
        assertTrue(FolderRules.natural("a", "A") == 0)
        assertTrue(FolderRules.natural("a01", "a1") == 0)
    }

    @Test
    fun aFolderIsNamedByItsPathAndAnUnreadableAddressIsKept() {
        assertEquals("Music/Podcasts", FolderRules.label("content://com.android.externalstorage.documents/tree/primary%3AMusic%2FPodcasts"))
        assertEquals("Music", FolderRules.label("content://com.android.externalstorage.documents/tree/1234-ABCD%3AMusic"))
        assertEquals("primary", FolderRules.label("content://com.android.externalstorage.documents/tree/primary%3A"))
    }
}
