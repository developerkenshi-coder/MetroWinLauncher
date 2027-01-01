package com.metrowin.launcher.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupExtrasStore
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import com.metrowin.launcher.player.PlayCounts
import com.metrowin.launcher.player.PlayerPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MusicMoreTest {
    private fun t(id: Long, title: String, artist: String = "A", album: String = "Al", ms: Long = 200_000, added: Long = id, year: Int = 2000, genre: String = "", file: String = "", folder: String = "", size: Long = 0) =
        Track(id, title, artist, album = album, durationMs = ms, year = year, addedAt = added, genre = genre, fileName = file, folder = folder, size = size)

    // ---- sorting, genres, counters, doubles

    @Test
    fun songsAndAlbumsGoByNameAddedYearOrLength() {
        val list = listOf(t(1, "Bravo", ms = 100, added = 5, year = 1990), t(2, "alpha", ms = 300, added = 9, year = 2010), t(3, "Charlie", ms = 200, added = 1, year = 2000))
        assertEquals(listOf("alpha", "Bravo", "Charlie"), MusicLibrary.songs(list, SortBy.Name).map { it.title })
        assertEquals(listOf("alpha", "Bravo", "Charlie"), MusicLibrary.songs(list, SortBy.Added).map { it.title })
        assertEquals(listOf("alpha", "Charlie", "Bravo"), MusicLibrary.songs(list, SortBy.Year).map { it.title })
        assertEquals(listOf("alpha", "Charlie", "Bravo"), MusicLibrary.songs(list, SortBy.Length).map { it.title })
        val albums = listOf(t(1, "x", album = "Old", year = 1980, added = 1), t(2, "y", album = "New", year = 2020, added = 2), t(3, "z", album = "Mid", year = 2000, added = 9))
        assertEquals(listOf("Mid", "New", "Old"), MusicLibrary.albums(albums, SortBy.Added).map { it.name })
        assertEquals(listOf("New", "Mid", "Old"), MusicLibrary.albums(albums, SortBy.Year).map { it.name })
        assertEquals(listOf("Mid", "New", "Old"), MusicLibrary.albums(albums, SortBy.Name).map { it.name })
    }

    @Test
    fun genresAreCountedBiggestFirstAndSongsWithoutOneAreLeftOut() {
        val list = listOf(t(1, "a", genre = "Rock"), t(2, "b", genre = "Jazz"), t(3, "c", genre = "Rock"), t(4, "d"), t(5, "e", genre = " Jazz "))
        assertEquals(listOf("Jazz" to 2, "Rock" to 2), MusicLibrary.genres(list).map { it.first to it.second }.sortedBy { it.first })
        assertEquals(2, MusicLibrary.genres(list).size)
        assertEquals(listOf("a", "c"), MusicLibrary.songsOfGenre(list, "Rock").map { it.title })
    }

    @Test
    fun mostAndNeverPlayedComeFromTheCounters() {
        val list = listOf(t(1, "a"), t(2, "b"), t(3, "c"), t(4, "d"))
        val counts = PlayCounts().bumped("2", 10).bumped("2", 20).bumped("3", 30).bumped("3", 5).bumped("1", 40)
        assertEquals(listOf(2L, 3L, 1L), MusicLibrary.mostPlayed(list, counts).map { it.id })
        assertEquals(listOf(4L), MusicLibrary.neverPlayed(list, counts).map { it.id })
        assertEquals(1, MusicLibrary.mostPlayed(list, counts, max = 1).size)
    }

    @Test
    fun duplicatesShareTitleArtistAndLengthToTheSecond() {
        val list = listOf(
            t(1, "Song", "Band", ms = 200_100, added = 2, folder = "Music/", size = 5), t(2, "SONG", "band", ms = 200_900, added = 1, folder = "Download/", size = 6),
            t(3, "Song", "Band", ms = 230_000), t(4, "", "Band", ms = 100_000), t(5, "", "Band", ms = 100_000), t(6, "Other"),
        )
        val groups = MusicLibrary.duplicates(list)
        assertEquals(1, groups.size)
        assertEquals(listOf(2L, 1L), groups[0].map { it.id })
    }

    // ---- playlists

    @Test
    fun aPlaylistIsRenamedDuplicatedAndReorderedWithoutLosingSongs() {
        var saved: String? = null
        val lists = MusicPlaylists({ saved }, { saved = it })
        lists.create("Road"); lists.create("Home")
        listOf(1L, 2L, 3L).forEach { lists.add("Road", it) }
        assertTrue(lists.rename("Road", "Trip"))
        assertEquals(listOf("Trip", "Home"), lists.names())
        assertFalse(lists.rename("Trip", "home"))
        assertFalse(lists.rename("Nobody", "X"))
        assertEquals(listOf(1L, 2L, 3L), lists.idsOf("Trip"))
        assertEquals("Trip 2", lists.duplicate("Trip", "Trip"))
        assertEquals(listOf(1L, 2L, 3L), lists.idsOf("Trip 2"))
        assertNull(lists.duplicate("Nobody", "x"))
        lists.move("Trip", 2, 0)
        assertEquals(listOf(3L, 1L, 2L), lists.idsOf("Trip"))
        lists.move("Trip", 0, 9)
        lists.move("Trip", -1, 1)
        assertEquals(listOf(3L, 1L, 2L), lists.idsOf("Trip"))
        lists.move("Trip", 0, 2)
        assertEquals(listOf(1L, 2L, 3L), lists.idsOf("Trip"))
    }

    @Test
    fun aPlaylistHoldsFilesOfFoldersAndAnOldFileOfOnlyIdsIsStillRead() {
        var saved: String? = """[{"name":"Old","ids":[5,9]}]"""
        val lists = MusicPlaylists({ saved }, { saved = it })
        assertEquals(listOf(5L, 9L), lists.idsOf("Old"))
        assertTrue(lists.addEntry("Old", "content://docs/tree/x/document/y%2Fz.mp3"))
        assertTrue(lists.addEntry("Old", "content://docs/tree/x/document/y%2Fz.mp3"))
        assertEquals(listOf("5", "9", "content://docs/tree/x/document/y%2Fz.mp3"), lists.entriesOf("Old"))
        assertEquals(listOf(5L, 9L), lists.idsOf("Old"))
        // The numbers stay numbers in the file, the addresses are texts.
        assertTrue(saved!!.contains("[5,9,\"content"))
        assertEquals(lists.entriesOf("Old"), MusicPlaylists({ saved }, { saved = it }).entriesOf("Old"))
        assertEquals("z", entryName("content://docs/tree/x/document/y%2Fz.mp3"))
    }

    @Test
    fun theFavouritesAreAListOfTheirOwnThatTheNamesDoNotShow() {
        var saved: String? = null
        val lists = MusicPlaylists({ saved }, { saved = it })
        assertFalse(lists.isFavorite("5"))
        assertTrue(lists.toggleFavorite("5"))
        assertTrue(lists.isFavorite("5"))
        assertTrue(lists.names().isEmpty())
        assertFalse(lists.create(MusicPlaylists.FAVORITES))
        assertFalse(lists.rename(MusicPlaylists.FAVORITES, "x"))
        assertFalse(lists.toggleFavorite("5"))
        assertFalse(lists.isFavorite("5"))
    }

    // ---- M3U8

    @Test
    fun aPlaylistGoesToM3u8AndComesBackByTheNameOfTheFile() {
        val tracks = listOf(
            t(1, "Song One", "Band", ms = 61_000, file = "one.mp3", folder = "Music/Band/"), t(2, "Song Two", "Band", file = "two.flac", folder = "Music/Band/"),
            t(3, "Same", "X", file = "same.mp3", folder = "Music/X/"), t(4, "Same", "Y", file = "same.mp3", folder = "Music/Y/"),
        )
        val text = M3u.export(listOf(tracks[0], tracks[1]).map { M3uLine(M3u.pathOf(it), it.title, it.artist) }, listOf(61, 200))
        assertTrue(text.startsWith("#EXTM3U\n#EXTINF:61,Band - Song One\nMusic/Band/one.mp3\n"))
        val lines = M3u.parse(text)
        assertEquals(listOf("Music/Band/one.mp3", "Music/Band/two.flac"), lines.map { it.path })
        assertEquals("Band", lines[0].artist)
        assertEquals("Song One", lines[0].title)
        // On another phone the folder is not the same: the name of the file finds it.
        val moved = M3u.match(lines.map { M3uLine("/sdcard/Elsewhere/" + it.path.substringAfterLast('/'), it.title, it.artist) }, tracks)
        assertEquals(listOf(1L, 2L), moved.found.map { it.id })
        assertEquals(0, moved.missing)
        // Two files with one name: the folder of the path decides.
        val pick = M3u.match(listOf(M3uLine("Music/Y/same.mp3")), tracks)
        assertEquals(listOf(4L), pick.found.map { it.id })
        // No file with that name: the line of information finds it, a line that finds nothing is counted.
        val byTitle = M3u.match(listOf(M3uLine("gone.mp3", "song TWO", "band"), M3uLine("lost.mp3", "Nothing", "")), tracks)
        assertEquals(listOf(2L), byTitle.found.map { it.id })
        assertEquals(1, byTitle.missing)
    }

    @Test
    fun anM3uFileWithBlankLinesWindowsPathsAndAFileAddressIsRead() {
        val lines = M3u.parse("\uFEFF#EXTM3U\r\n\r\n#EXTINF:1,Title only\r\nC:\\Music\\a.mp3\r\n# comment\r\nfile:///sdcard/Music/b%20c.mp3\r\n")
        assertEquals(listOf("C:/Music/a.mp3", "/sdcard/Music/b c.mp3"), lines.map { it.path })
        assertEquals("Title only", lines[0].title)
        assertEquals("", lines[0].artist)
        assertEquals("", lines[1].title)
        assertTrue(M3u.parse("not a playlist\n").size == 1)
        assertTrue(M3u.parse("").isEmpty())
        assertEquals("My list", M3u.nameOf("My list.m3u8"))
    }

    // ---- the card

    @Test
    fun theNumbersOnTheCardAreWrittenAsAPersonReadsThem() {
        assertEquals("320 kbps", CardText.bitrate(320_000))
        assertEquals("", CardText.bitrate(0))
        assertEquals("44.1 kHz", CardText.rate(44_100))
        assertEquals("48 kHz", CardText.rate(48_000))
        assertEquals("MP3", CardText.format("audio/mpeg"))
        assertEquals("FLAC", CardText.format("audio/flac"))
        assertEquals("AAC / M4A", CardText.format("audio/mp4"))
        assertEquals("", CardText.format(""))
        assertEquals("60 Hz", bandName(60))
        assertEquals("3.6 kHz", bandName(3600))
        assertEquals("14 kHz", bandName(14_000))
        assertEquals("+3 dB", levelName(300))
        assertEquals("-6 dB", levelName(-600))
        assertEquals("0 dB", levelName(0))
    }

    // ---- backup

    @Test
    fun theChoicesOfNowPlayingAndTheNewPlayerSwitchesComeBackFromABackup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = NpStore(context)
        store.save(NpOptions(skipSeconds = 30).with(NpFlag.Blur, true).with(NpFlag.Car, true))
        val prefs = PlayerPrefs(context)
        prefs.gapless = true
        prefs.crossfade = 6
        prefs.replayGain = false
        prefs.musicSort = 2
        prefs.saveEqProfile("headphones", com.metrowin.launcher.player.EqProfile(listOf(100, 0), 300))
        prefs.saveCounts(PlayCounts().bumped("secret-song", 1))
        store.saveListened(listOf(Listened(1, "Secret title", "Secret artist")))

        val text = LayoutBackupCodec.encode(LayoutBackup(emptyList(), emptyList(), LauncherSettings(), BackupExtrasStore.read(context)), 1L)
        assertFalse(text.contains("secret-song"))
        assertFalse(text.contains("Secret title"))

        context.getSharedPreferences("now_playing", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(PlayerPrefs.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        BackupExtrasStore.apply(context, LayoutBackupCodec.decode(text, LauncherSettings())!!.extras!!)

        val back = store.load()
        assertTrue(back[NpFlag.Blur] && back[NpFlag.Car])
        assertEquals(30, back.skipSeconds)
        val player = PlayerPrefs(context)
        assertTrue(player.gapless)
        assertEquals(6, player.crossfade)
        assertFalse(player.replayGain)
        assertEquals(2, player.musicSort)
        assertEquals(listOf(100, 0), player.eqProfile("headphones")!!.levels)
        assertTrue(player.counts().isEmpty)
        assertTrue(store.listened().isEmpty())
    }

    @Test
    fun theHistorySwitchOffForgetsTheCountersTheTimeAndTheSavedQueueAndKeepsThemOut() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlayerPrefs(context)
        prefs.history = true
        prefs.saveCounts(PlayCounts().bumped("1", 1))
        prefs.addListening(20261213, 60_000)
        prefs.saveQueueItems(listOf(com.metrowin.launcher.player.PlayItem("u", "t")))
        prefs.saveQueuePlace(0, 1000, false)
        assertEquals(1, prefs.counts().count("1"))
        assertEquals(60_000L, prefs.listenedToday(20261213))
        assertEquals("t", prefs.savedQueue()?.current?.title)
        prefs.history = false
        prefs.forgetPlayed()
        prefs.saveCounts(PlayCounts().bumped("1", 1))
        prefs.addListening(20261213, 60_000)
        prefs.saveQueueItems(listOf(com.metrowin.launcher.player.PlayItem("u", "t")))
        prefs.history = true
        assertTrue(prefs.counts().isEmpty)
        assertEquals(0L, prefs.listenedToday(20261213))
        assertNull(prefs.savedQueue())
    }
}
