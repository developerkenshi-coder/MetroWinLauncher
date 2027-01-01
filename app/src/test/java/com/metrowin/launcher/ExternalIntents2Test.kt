package com.metrowin.launcher

import android.content.Intent
import android.net.Uri
import com.metrowin.launcher.files.FilePick
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.placeOf
import com.metrowin.launcher.music.BrowseCallers
import com.metrowin.launcher.music.M3u
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Group 2 of the toodo list: what other apps hand to Maps, Files, Music (links, playlists, the car) is read, and nothing more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalIntents2Test {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `a google link with no point gives its words, a short one gives nothing`() {
        assertEquals("Colosseo Roma", Geo.linkWords("https://www.google.com/maps/place/Colosseo+Roma/data=x"))
        assertEquals("pizza", Geo.linkWords("https://www.google.com/maps/search/?api=1&query=pizza"))
        assertEquals("Duomo", Geo.linkWords("https://maps.google.com/?q=Duomo"))
        assertNull(Geo.linkWords("https://maps.app.goo.gl/abc123"))
        assertNull(Geo.linkWords("https://goo.gl/maps/xyz"))
        assertNull(Geo.linkWords("https://evil.example/?q=Duomo"))
        assertNull(Geo.linkWords("https://maps.google.com@evil.example/?q=Duomo"))
    }

    @Test
    fun `links and shares of google maps open the map`() {
        val view = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/place/Colosseo/@41.8902,12.4922,17z")))!!
        assertEquals(41.8902, view.first!!.lat, 0.0001)
        val words = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/place/Duomo+di+Milano")))!!
        assertNull(words.first)
        assertEquals("Duomo di Milano", words.second)
        // A share of Maps: name, address, short link. The link is not part of the words.
        val shared = placeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Bar Sport\nVia Roma 1\nhttps://maps.app.goo.gl/abc123"))!!
        assertEquals("Bar Sport", shared.second)
        assertNull(placeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "https://maps.app.goo.gl/abc123")))
        assertNull(placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.app.goo.gl/abc123"))))
        // A file of another app is for the importers, never words to search.
        assertNull(placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("content://x.provider/track.gpx"))))
    }

    @Test
    fun `a pls playlist is read in the order of its numbers`() {
        val lines = M3u.parsePls("[playlist]\r\nFile2=/sdcard/Music/b.mp3\r\nTitle2=Band - Two\r\nFile1=C:\\Music\\a.mp3\r\nTitle1=One\r\nNumberOfEntries=2\r\nVersion=2\r\n")
        assertEquals(listOf("C:/Music/a.mp3", "/sdcard/Music/b.mp3"), lines.map { it.path })
        assertEquals("One", lines[0].title)
        assertEquals("Band", lines[1].artist)
        assertEquals("Two", lines[1].title)
        assertTrue(M3u.parsePls("not a playlist").isEmpty())
        assertEquals(2, M3u.parseAny("\uFEFF[PlayList]\nFile1=a.mp3\nFile2=b.mp3").size)
        assertEquals(1, M3u.parseAny("#EXTM3U\n#EXTINF:1,x\na.mp3\n").size)
    }

    @Test
    fun `a playlist is told from its type or its name`() {
        assertTrue(M3u.isPlaylist("audio/x-mpegurl", null))
        assertTrue(M3u.isPlaylist("application/pls+xml", "x"))
        assertTrue(M3u.isPlaylist("audio/mpeg", "Mix.M3U8"))
        assertTrue(M3u.isPlaylist(null, "list.pls"))
        assertFalse(M3u.isPlaylist("audio/mpeg", "song.mp3"))
        assertFalse(M3u.isPlaylist(null, null))
    }

    @Test
    fun `a picker never gives a private folder, a folder or a link into one`() {
        val own = tmp.newFolder("data")
        val inside = java.io.File(own, "notes.json").also { it.writeText("x") }
        val outside = tmp.newFile("photo.jpg")
        assertTrue(FilePick.allowed(outside, listOf(own)))
        assertFalse(FilePick.allowed(inside, listOf(own)))
        assertFalse(FilePick.allowed(own, listOf(own)))
        assertFalse(FilePick.allowed(java.io.File(tmp.root, "missing"), listOf(own)))
        val link = java.io.File(tmp.root, "link.txt")
        java.nio.file.Files.createSymbolicLink(link.toPath(), inside.toPath())
        assertFalse(FilePick.allowed(link, listOf(own)))
        // A folder with the same start in its name is not inside.
        assertTrue(FilePick.allowed(java.io.File(tmp.newFolder("data2"), "a").also { it.writeText("x") }, listOf(own)))
    }

    @Test
    fun `an archive of another app is kept under a safe name, and only a foreign content address is read`() {
        assertEquals("photos.zip", FilePick.cacheName("photos.zip", "application/zip"))
        assertEquals("a_b_c.7z", FilePick.cacheName("a/b\\c.7z", null))
        assertEquals("archive.zip", FilePick.cacheName(null, null))
        assertEquals("x.7z", FilePick.cacheName("x.bin", "application/x-7z-compressed"))
        assertTrue(FilePick.readable(Uri.parse("content://com.other.files/a.zip"), "com.metrowin.launcher"))
        assertFalse(FilePick.readable(Uri.parse("content://com.metrowin.launcher.files/storage/x"), "com.metrowin.launcher"))
        assertFalse(FilePick.readable(Uri.parse("file:///sdcard/a.zip"), "com.metrowin.launcher"))
        assertFalse(FilePick.readable(null, "com.metrowin.launcher"))
    }

    @Test
    fun `only the car, the system and the launcher browse the music`() {
        val own = "com.metrowin.launcher"
        assertTrue(BrowseCallers.allowed("com.google.android.projection.gearhead", 10123, listOf("com.google.android.projection.gearhead"), own, 10200))
        assertTrue(BrowseCallers.allowed("anything", 1000, emptyList(), own, 10200))
        assertTrue(BrowseCallers.allowed(own, 10200, listOf(own), own, 10200))
        assertFalse(BrowseCallers.allowed("com.evil.app", 10300, listOf("com.evil.app"), own, 10200))
        // A package that only claims to be the car is refused when the uid is not its own.
        assertFalse(BrowseCallers.allowed("com.google.android.projection.gearhead", 10300, listOf("com.evil.app"), own, 10200))
    }

    @Test
    fun `a screen never reads a private file through the launcher's own provider`() {
        val own = "com.metrowin.launcher"
        val data = java.io.File.createTempFile("own", "").let { it.delete(); it.mkdirs(); it }
        val secret = java.io.File(data, "secret").apply { writeText("x") }
        val outside = java.io.File.createTempFile("card", ".vcf")
        fun ours(file: java.io.File, user: String = "") = Uri.parse("content://$user$own.files/storage${file.path}")
        assertFalse(FilePick.incoming(ours(secret), own, listOf(data)))
        assertFalse(FilePick.incoming(ours(secret, "0@"), own, listOf(data)))
        assertFalse(FilePick.readable(ours(outside, "0@"), own))
        assertTrue(FilePick.incoming(ours(outside), own, listOf(data)))
        assertTrue(FilePick.incoming(Uri.parse("content://com.other.files/a.vcf"), own, listOf(data)))
        assertFalse(FilePick.incoming(Uri.parse("file://${secret.path}"), own, listOf(data)))
    }
}
