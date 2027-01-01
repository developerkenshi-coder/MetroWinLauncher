package com.metrowin.launcher.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class AudioToolsTest {
    // ---- lyrics

    @Test
    fun lrcLinesAreReadInTimeOrderWithTheirTagsAndOffsetApplied() {
        val text = "[ar:Band]\n[ti:Song]\n[00:12.50]second\n[00:01.5]first\n[00:30.00][01:00.000]twice <00:30.10>words\nno time here\n"
        val lines = Lrc.parse(text)
        assertEquals(listOf("first", "second", "twice words", "twice words"), lines.map { it.text })
        assertEquals(listOf(1500L, 12_500L, 30_000L, 60_000L), lines.map { it.at })
        assertEquals(11_000L, Lrc.parse("[offset:1500]\n[00:12.50]x").first().at)
    }

    @Test
    fun theLineSungNowIsTheLastOneThatStarted() {
        val lines = Lrc.parse("[00:10.00]a\n[00:20.00]b\n[00:30.00]c")
        assertEquals(-1, Lrc.indexAt(lines, 5_000))
        assertEquals(0, Lrc.indexAt(lines, 10_000))
        assertEquals(1, Lrc.indexAt(lines, 29_999))
        assertEquals(2, Lrc.indexAt(lines, 999_999))
        assertEquals(-1, Lrc.indexAt(emptyList(), 1))
    }

    // ---- ReplayGain

    private fun id3(vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        frames.forEach { (id, data) ->
            body.write(id.toByteArray()); body.write(byteArrayOf(0, 0, (data.size shr 8).toByte(), data.size.toByte())); body.write(byteArrayOf(0, 0)); body.write(data)
        }
        val size = body.size()
        val head = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, ((size shr 7) and 0x7f).toByte(), (size and 0x7f).toByte())
        return head + body.toByteArray()
    }

    private fun txxx(key: String, value: String) = byteArrayOf(0) + key.toByteArray() + byteArrayOf(0) + value.toByteArray()

    @Test
    fun theGainOfAnMp3IsReadFromItsUserTextFrame() {
        val file = id3("TIT2" to byteArrayOf(0) + "Song".toByteArray(), "TXXX" to txxx("replaygain_track_gain", "-6.54 dB"), "TXXX" to txxx("REPLAYGAIN_ALBUM_GAIN", "-3.00 dB"))
        assertEquals(-6.54f, ReplayGain.fromBytes(file)!!, 0.001f)
        // The gain of the album stands in when the track has none.
        assertEquals(-3f, ReplayGain.fromBytes(id3("TXXX" to txxx("REPLAYGAIN_ALBUM_GAIN", "-3.00 dB")))!!, 0.001f)
        assertNull(ReplayGain.fromBytes(id3("TIT2" to byteArrayOf(0) + "Song".toByteArray())))
    }

    private fun comments(vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun le(n: Int) = out.write(byteArrayOf(n.toByte(), (n shr 8).toByte(), (n shr 16).toByte(), (n shr 24).toByte()))
        le(1); out.write('x'.code)
        le(entries.size)
        entries.forEach { le(it.toByteArray().size); out.write(it.toByteArray()) }
        return out.toByteArray()
    }

    @Test
    fun theGainOfAFlacAndAnOggFileIsReadFromTheirComments() {
        val block = comments("TITLE=Song", "replaygain_track_gain=-8.1 dB")
        val flac = "fLaC".toByteArray() + byteArrayOf(0x84.toByte(), (block.size shr 16).toByte(), (block.size shr 8).toByte(), block.size.toByte()) + block
        assertEquals(-8.1f, ReplayGain.fromBytes(flac)!!, 0.001f)
        val ogg = "OggS".toByteArray() + ByteArray(20) + byteArrayOf(3) + "vorbis".toByteArray() + block
        assertEquals(-8.1f, ReplayGain.fromBytes(ogg)!!, 0.001f)
        val opus = "OggS".toByteArray() + ByteArray(20) + "OpusTags".toByteArray() + block
        assertNotNull(ReplayGain.fromBytes(opus))
    }

    @Test
    fun aDamagedFileGivesNothingNotACrash() {
        assertNull(ReplayGain.fromBytes(ByteArray(0)))
        assertNull(ReplayGain.fromBytes("ID3".toByteArray()))
        assertNull(ReplayGain.fromBytes("fLaC".toByteArray() + byteArrayOf(4, 0x7f, 0x7f, 0x7f)))
        assertNull(ReplayGain.fromBytes("OggS".toByteArray() + byteArrayOf(3) + "vorbis".toByteArray() + byteArrayOf(9, 9)))
        assertNull(ReplayGain.parseDb("loud"))
        assertNull(ReplayGain.parseDb("900 dB"))
    }

    @Test
    fun aLoudSongIsTurnedDownAndAQuietOneIsNeverTurnedUp() {
        assertEquals(0.5f, ReplayGain.volume(-6.0206f), 0.001f)
        assertEquals(1f, ReplayGain.volume(4f), 0f)
        assertEquals(-6.5f, ReplayGain.parseDb("-6,5 dB")!!, 0f)
        assertEquals(3.2f, ReplayGain.parseDb("+3.2")!!, 0f)
    }

    // ---- counters and listening time

    @Test
    fun countersCountAndSurviveTheirTextAndAreCapped() {
        var counts = PlayCounts()
        counts = counts.bumped("12", 100).bumped("12", 200).bumped("content://a/b", 300)
        assertEquals(2, counts.count("12"))
        assertEquals(200L, counts.last("12"))
        assertEquals(0, counts.count("nope"))
        val back = PlayCounts.decode(counts.encode())
        assertEquals(2, back.count("12"))
        assertEquals(1, back.count("content://a/b"))
        assertTrue(PlayCounts.decode("garbage\n1\tx\t").isEmpty)
        var big = PlayCounts()
        repeat(PlayCounts.MAX + 5) { big = big.bumped("k$it", it.toLong()) }
        assertEquals(0, big.count("k0"))
        assertEquals(1, big.count("k${PlayCounts.MAX + 4}"))
    }

    @Test
    fun aSongCountsAfterHalfOfItOrHalfAMinute() {
        assertEquals(30_000L, countsAfter(300_000))
        assertEquals(10_000L, countsAfter(20_000))
        assertEquals(30_000L, countsAfter(0))
    }

    @Test
    fun theTimeOfMusicOfADayStartsAgainTheNextDay() {
        val a = ListenTime.add(null, 20261213, 60_000)
        val b = ListenTime.add(a, 20261213, 30_000)
        assertEquals(90_000L, ListenTime.of(b, 20261213))
        assertEquals(0L, ListenTime.of(b, 20261214))
        assertEquals("20261214:5000", ListenTime.add(b, 20261214, 5_000))
        assertEquals(0L, ListenTime.of("garbage", 1))
    }

    // ---- equalizer, queue

    @Test
    fun anEqualizerCurveComesBackFromItsText() {
        val p = EqProfile(listOf(300, 0, -150, 200, 100), 400)
        val back = EqProfile.decode(p.encode())!!
        assertEquals(p.levels, back.levels)
        assertEquals(400, back.bass)
        assertEquals(1000, EqProfile.decode("5000;1,2")!!.bass)
        assertNull(EqProfile.decode("x;1"))
        assertNull(EqProfile.decode("1;a,b"))
        assertNull(EqProfile.decode(null))
    }

    @Test
    fun aSavedQueueComesBackWithItsPlaceOrNotAtAll() {
        val items = listOf(PlayItem("content://m/1", "One", "A", "Al", 7, 1000, false, 1), PlayItem("content://m/2", "Two\twith tab", "B"))
        val saved = decodeSaved(encodeQueue(items), encodePlace(1, 42_000, true))!!
        assertEquals(2, saved.items.size)
        assertEquals("Two with tab", saved.current?.title)
        assertEquals(42_000L, saved.position)
        assertTrue(saved.shuffle)
        assertNull(decodeSaved(encodeQueue(items), encodePlace(5, 0, false)))
        assertNull(decodeSaved("", encodePlace(0, 0, false)))
        assertNull(decodeSaved(encodeQueue(items), null))
    }

    @Test
    fun aHugeQueueIsKeptAsAWindowAroundTheSongThatPlays() {
        val items = (0 until 2000).map { PlayItem("u$it", "t$it") }
        val (kept, at) = SavedQueue.window(items, 1000)
        assertEquals(SavedQueue.MAX, kept.size)
        assertEquals("t1000", kept[at].title)
        val (head, first) = SavedQueue.window(items, 3)
        assertEquals("t3", head[first].title)
        val (tail, last) = SavedQueue.window(items, 1999)
        assertEquals("t1999", tail[last].title)
        assertEquals(10 to 4, SavedQueue.window(items.take(10), 4).let { it.first.size to it.second })
    }

    @Test
    fun theNextSongIsKnownBeforeItStartsAndNotWhenItWillNotComeOrIsNotKnown() {
        val q = PlayerQueue()
        q.set(listOf(PlayItem("a", "a"), PlayItem("b", "b"), PlayItem("c", "c")), 0, shuffle = false)
        assertEquals(1, q.peekNext())
        q.jump(2)
        assertNull(q.peekNext())
        q.repeat = Repeat.All
        assertEquals(0, q.peekNext())
        q.repeat = Repeat.One
        assertNull(q.peekNext())
        q.repeat = Repeat.Off
        q.jump(0)
        assertEquals(1, q.peekNext())
        // Looking does not move.
        assertEquals(0, q.index)
    }

    @Test
    fun anAlbumEndsWhereTheNextSongIsOfAnotherAlbumOrThereIsNone() {
        assertTrue(albumEnds("A", null))
        assertTrue(albumEnds("A", "B"))
        assertFalse(albumEnds("A", "a"))
        assertFalse(albumEnds("", ""))
    }

    @Test
    fun theFilesBesideASongAreNamedFromItsDocumentId() {
        assertEquals("primary:Music/Album/a.lrc", Beside.withExtension("primary:Music/Album/a.mp3", "lrc"))
        assertEquals("primary:a.lrc", Beside.withExtension("primary:a.mp3", "lrc"))
        assertNull(Beside.withExtension("primary:Music/noext", "lrc"))
        assertEquals("primary:Music/Album/", Beside.directory("primary:Music/Album/a.mp3"))
        assertEquals("primary:Music/Album/cover.jpg", Beside.covers("primary:Music/Album/a.mp3").first())
        assertTrue(Beside.covers("nodir").isEmpty())
    }

    @Test
    fun anItemIsKeyedByItsMediaIdOrItsAddress() {
        assertEquals("5", entryKey(PlayItem("content://media/5", "t", mediaId = 5)))
        assertEquals("content://tree/x", entryKey(PlayItem("content://tree/x", "t")))
        assertEquals("content://v/5", entryKey(PlayItem("content://v/5", "t", video = true, mediaId = 5)))
    }
}
