package com.metrowin.launcher.music

import com.metrowin.launcher.data.HttpReply
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class ScrobbleTest {
    private fun listen(n: Int, album: String = "Album") = Listen(1_700_000_000L + n, "Artist $n", "Title $n", album)
    private val ok = HttpReply.Body(ByteArray(0))

    @Test
    fun oneListenIsSingleWithItsFieldsAndNoEmptyAlbum() {
        val json = JSONObject(Scrobble.payload(listOf(listen(1, album = ""))))
        assertEquals("single", json.getString("listen_type"))
        val entry = json.getJSONArray("payload").getJSONObject(0)
        assertEquals(1_700_000_001L, entry.getLong("listened_at"))
        val meta = entry.getJSONObject("track_metadata")
        assertEquals("Artist 1", meta.getString("artist_name"))
        assertEquals("Title 1", meta.getString("track_name"))
        assertFalse(meta.has("release_name"))
        assertEquals("Album", JSONObject(Scrobble.payload(listOf(listen(1)))).getJSONArray("payload").getJSONObject(0).getJSONObject("track_metadata").getString("release_name"))
    }

    @Test
    fun severalListensAreAnImport() {
        val json = JSONObject(Scrobble.payload(listOf(listen(1), listen(2))))
        assertEquals("import", json.getString("listen_type"))
        assertEquals(2, json.getJSONArray("payload").length())
    }

    @Test
    fun onlyASongWithArtistTitleAndThirtySecondsIsSent() {
        assertTrue(Scrobble.eligible("t", "a", 30_000L))
        assertFalse(Scrobble.eligible("t", "a", 29_999L))
        assertFalse(Scrobble.eligible("t", "a", 0L))
        assertFalse(Scrobble.eligible("", "a", 60_000L))
        assertFalse(Scrobble.eligible("t", " ", 60_000L))
    }

    @Test
    fun aTokenIsAUuidShapedWordAndNothingThatCouldBreakAHeader() {
        assertTrue(Scrobble.validToken("123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(Scrobble.validToken("  abcdefgh12 "))
        assertFalse(Scrobble.validToken("short"))
        assertFalse(Scrobble.validToken("abcdefgh12\nX-Evil: 1"))
        assertFalse(Scrobble.validToken(""))
    }

    @Test
    fun onlyTheListenBrainzHostIsReachable() {
        assertTrue(Scrobble.allowed(URL(Scrobble.ADDRESS)))
        assertFalse(Scrobble.allowed(URL("https://ws.audioscrobbler.com/2.0/")))
        assertFalse(Scrobble.allowed(URL("https://api.listenbrainz.org.evil.example/1/submit-listens")))
    }

    @Test
    fun theQueueSurvivesItsTextAndKeepsTheNewest() {
        val tabbed = Listen(5L, "A\tB", "T\nU", "")
        val back = Scrobble.decode(Scrobble.encode(listOf(listen(1), tabbed)))
        assertEquals(2, back.size)
        assertEquals("A B", back[1].artist)
        assertEquals("T U", back[1].title)
        assertEquals(0, Scrobble.decode("garbage\n1\tonly\tthree").size)
        var queue = emptyList<Listen>()
        for (n in 1..Scrobble.MAX_QUEUE + 10) queue = Scrobble.queued(queue, listen(n))
        assertEquals(Scrobble.MAX_QUEUE, queue.size)
        assertEquals("Title 11", queue.first().title)
    }

    @Test
    fun answersAreSortedIntoSentWaitAndDrop() {
        assertEquals(Scrobble.Verdict.Sent, Scrobble.verdict(ok))
        assertEquals(Scrobble.Verdict.Wait, Scrobble.verdict(HttpReply.Offline))
        assertEquals(Scrobble.Verdict.Wait, Scrobble.verdict(HttpReply.Status(503)))
        assertEquals(Scrobble.Verdict.Wait, Scrobble.verdict(HttpReply.Status(429)))
        assertEquals(Scrobble.Verdict.Wait, Scrobble.verdict(HttpReply.Status(401)))
        assertEquals(Scrobble.Verdict.Drop, Scrobble.verdict(HttpReply.Status(400)))
        assertEquals(Scrobble.Verdict.Wait, Scrobble.verdict(HttpReply.Blocked))
    }

    @Test
    fun everythingIsSentInBatchesAndNothingIsLeft() {
        val sizes = ArrayList<Int>()
        val left = Scrobble.flush((1..120).map { listen(it) }) { sizes += it.size; ok }
        assertTrue(left.isEmpty())
        assertEquals(listOf(50, 50, 20), sizes)
    }

    @Test
    fun noConnectionKeepsEverythingForTheNextTry() {
        var calls = 0
        val queue = (1..3).map { listen(it) }
        val left = Scrobble.flush(queue) { calls++; HttpReply.Offline }
        assertEquals(1, calls)
        assertEquals(3, left.size)
    }

    @Test
    fun aRefusedBatchIsTriedOneByOneSoOnlyTheBadListenIsLost() {
        val queue = (1..4).map { listen(it) }
        val seen = ArrayList<List<String>>()
        val left = Scrobble.flush(queue) { batch ->
            seen += batch.map { it.title }
            if (batch.any { it.title == "Title 3" }) HttpReply.Status(400) else ok
        }
        assertTrue(left.isEmpty())
        assertEquals(listOf("Title 1", "Title 2", "Title 3", "Title 4"), seen.filter { it.size == 1 }.flatten())
    }

    @Test
    fun aWaitInTheMiddleKeepsTheRest() {
        var n = 0
        val left = Scrobble.flush((1..120).map { listen(it) }) { if (n++ == 0) ok else HttpReply.Status(500) }
        assertEquals(70, left.size)
        assertEquals("Title 51", left.first().title)
    }
}
