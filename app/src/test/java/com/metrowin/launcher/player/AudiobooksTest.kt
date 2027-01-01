package com.metrowin.launcher.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobooksTest {
    private fun song(album: String = "Album", uri: String = "content://media/1", ms: Long = 200_000L, video: Boolean = false) = PlayItem(uri, "Title", album = album, durationMs = ms, video = video)

    @Test
    fun aPlainSongIsNotABookUntilMarked() {
        val s = song()
        assertFalse(Audiobooks.isBook(s, emptySet()))
        val marked = Audiobooks.toggled(s, emptySet())
        assertTrue(Audiobooks.isBook(s, marked))
        assertTrue(Audiobooks.isBook(song(uri = "content://media/2"), marked))
        assertFalse(Audiobooks.isBook(song(album = "Other"), marked))
        assertFalse(Audiobooks.isBook(s, Audiobooks.toggled(s, marked)))
    }

    @Test
    fun anM4bFileOrAVeryLongOneIsABookUntilSwitchedOff() {
        val m4b = song(uri = "content://x/Book.M4B", ms = 600_000L)
        val long = song(album = "Mix", ms = Audiobooks.LONG_MS)
        assertTrue(Audiobooks.isBook(m4b, emptySet()))
        assertTrue(Audiobooks.isBook(long, emptySet()))
        val off = Audiobooks.toggled(long, emptySet())
        assertFalse(Audiobooks.isBook(long, off))
        assertTrue(Audiobooks.isBook(long, Audiobooks.toggled(long, off)))
    }

    @Test
    fun aVideoIsNeverABookAndAnAlbumlessSongIsItsOwnBook() {
        assertFalse(Audiobooks.isBook(song(video = true, ms = Audiobooks.LONG_MS), emptySet()))
        assertEquals("u:content://media/1", Audiobooks.keyOf(song(album = "")))
        assertEquals("a:my book", Audiobooks.keyOf(song(album = "  My Book ")))
    }

    @Test
    fun theChoicesKeepAtMostTwoHundred() {
        var choices: Set<String> = emptySet()
        for (n in 1..250) choices = Audiobooks.toggled(song(album = "b$n"), choices)
        assertEquals(Audiobooks.MAX, choices.size)
        assertTrue(Audiobooks.isBook(song(album = "b250"), choices))
        assertFalse(Audiobooks.isBook(song(album = "b1"), choices))
    }

    @Test
    fun speedsSurviveTheTextAndADamagedLineIsSkipped() {
        val map = Audiobooks.withSpeed(Audiobooks.withSpeed(LinkedHashMap(), "a:one", 1.5f), "a:two", 1f)
        val back = Audiobooks.decodeSpeeds(Audiobooks.encodeSpeeds(map) + "\nnot a line\n3.3\ta:bad\n\t")
        assertEquals(mapOf("a:one" to 1.5f, "a:two" to 1f), back)
    }

    @Test
    fun speedsPastTheLimitDropTheOldest() {
        val map = LinkedHashMap<String, Float>()
        for (n in 0..Audiobooks.MAX) Audiobooks.withSpeed(map, "k$n", 1.25f)
        assertEquals(Audiobooks.MAX, map.size)
        assertFalse("k0" in map)
        Audiobooks.withSpeed(map, "k1", 2f)
        assertEquals("k1", map.keys.last())
    }

    @Test
    fun aBookResumesAtAnyLengthButASongOnlyWhenLong() {
        assertEquals(0L, resumePoint(60_000L, 300_000L, video = false))
        assertEquals(60_000L, resumePoint(60_000L, 300_000L, video = true))
    }
}
