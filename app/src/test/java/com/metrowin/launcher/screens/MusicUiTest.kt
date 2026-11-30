package com.metrowin.launcher.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.metrowin.launcher.music.FolderFile
import com.metrowin.launcher.music.MusicAlbum
import com.metrowin.launcher.music.MusicExtras
import com.metrowin.launcher.music.MusicPlaylists
import com.metrowin.launcher.music.MusicScreen
import com.metrowin.launcher.music.Track
import com.metrowin.launcher.music.VideoItem
import com.metrowin.launcher.player.PlayItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class MusicUiTest : ScreenshotBase() {
    private val songs = listOf(
        Track(1, "Zebra", "Beta", "", "Second", 7, 187_000, 2),
        Track(2, "Alpha", "Beta", "", "Second", 7, 61_000, 1),
        Track(3, "Solo", "Gamma", "", "One", 8, 90_000, 1),
    )
    private var saved: String? = null
    private val lists = MusicPlaylists({ saved }, { saved = it })

    private fun screen(
        tracks: List<Track>? = songs, needsPermission: Boolean = false, onAllow: () -> Unit = {},
        onPlay: (Track, List<Track>) -> Unit = { _, _ -> }, onPlayAlbum: (MusicAlbum) -> Unit = {}, extras: MusicExtras = MusicExtras(),
    ) = show { MusicScreen(tracks, needsPermission, onAllow, lists, onPlay, onPlayAlbum, extras) }.also { advance(500) }

    /** The pager goes one section to the right: history, new, collection, videos. */
    private fun sections(count: Int) = repeat(count) {
        compose.onNodeWithTag("music:pager").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.3f) }
        advance(600)
    }

    @Test
    fun withoutThePermissionTheHubSaysWhyAndAsks() {
        var asked = false
        screen(null, needsPermission = true, onAllow = { asked = true })
        compose.onNodeWithTag("music:permission").assertIsDisplayed()
        compose.onNodeWithTag("music:allow").performClick()
        assertEquals(true, asked)
    }

    @Test
    fun whileItReadsItSaysSo() {
        screen(null)
        compose.onNodeWithTag("music:loading").assertIsDisplayed()
    }

    @Test
    fun theHubHasABigTitleAndStartsWithTheHistory() {
        screen()
        compose.onNodeWithTag("music:title").assertIsDisplayed()
        compose.onNode(hasText("music+videos")).assertIsDisplayed()
        // Nothing was played yet.
        compose.onNodeWithTag("music:history:empty").assertIsDisplayed()
    }

    @Test
    fun whatWasPlayedIsTilesAndATouchPlaysItWithTheRestOfTheList() {
        var played: Pair<PlayItem, Int>? = null
        val history = listOf(PlayItem("content://a", "First", "Beta", mediaId = 1), PlayItem("content://b", "Second", video = true, mediaId = 2))
        screen(extras = MusicExtras(history = history, onPlayPlayed = { item, list -> played = item to list.size }))
        compose.onNodeWithTag("music:played:1").assertIsDisplayed()
        compose.onNodeWithTag("music:played:1").performClick()
        assertEquals("content://b" to 2, played?.let { it.first.uri to it.second })
    }

    @Test
    fun theCollectionOpensArtistsAlbumsAndSongsAndAnAlbumPlaysItsSongsInOrder() {
        var played: Track? = null
        var queue = 0
        var album: MusicAlbum? = null
        screen(onPlay = { t, list -> played = t; queue = list.size }, onPlayAlbum = { album = it })
        sections(2)
        compose.onNodeWithTag("music:collection").assertIsDisplayed()
        compose.onNodeWithTag("music:collection:Artists").performClick()
        advance(300)
        compose.onNodeWithTag("music:artist:Beta").performClick()
        advance(300)
        compose.onNodeWithTag("music:album:Second").assertIsDisplayed()
        compose.onNodeWithTag("music:album:Second").performClick()
        advance(300)
        compose.onNodeWithTag("music:album-songs").assertIsDisplayed()
        // The songs are in track order: Alpha (1) before Zebra (2); a touch plays one with the album as its queue.
        compose.onNodeWithTag("music:song:2").assertIsDisplayed()
        compose.onNodeWithTag("music:song:1").performClick()
        assertEquals(1L, played?.id)
        assertEquals(2, queue)
        compose.onNodeWithTag("music:play-album").performClick()
        assertEquals("Second", album?.name)
    }

    @Test
    fun theSongsOfTheCollectionAreEverySongAndPlayWithTheWholeListAsQueue() {
        var queue = 0
        screen(onPlay = { _, list -> queue = list.size })
        sections(2)
        compose.onNodeWithTag("music:collection:Songs").performClick()
        advance(300)
        compose.onNodeWithTag("music:song:3").assertIsDisplayed()
        compose.onNodeWithTag("music:song:1").performClick()
        assertEquals(3, queue)
    }

    @Test
    fun theNewPageShowsTheAlbumsAndTheNewestVideos() {
        var video: VideoItem? = null
        val videos = listOf(VideoItem(5, "Clip", 10_000, addedAt = 3))
        screen(extras = MusicExtras(videos = videos, onPlayVideo = { v, _ -> video = v }))
        sections(1)
        compose.onNodeWithTag("music:newalbum:Second").assertIsDisplayed()
        compose.onNodeWithTag("music:newvideo:5").performClick()
        assertEquals(5L, video?.id)
    }

    @Test
    fun theVideosPageListsTheVideosAndAsksForTheAccessWhenItHasNone() {
        var asked = false
        var video: VideoItem? = null
        screen(extras = MusicExtras(videosAllowed = false, onAllowVideos = { asked = true }))
        sections(3)
        compose.onNodeWithTag("music:videos:permission").assertIsDisplayed()
        compose.onNodeWithTag("music:videos:allow").performClick()
        assertEquals(true, asked)
    }

    @Test
    fun theVideosPageListsEveryVideoAndATouchPlaysIt() {
        var video: VideoItem? = null
        val videos = listOf(VideoItem(5, "Clip", 10_000, folder = "Camera", height = 1080), VideoItem(6, "Film", 3_600_000))
        screen(extras = MusicExtras(videos = videos, onPlayVideo = { v, list -> video = v; assertEquals(2, list.size) }))
        sections(3)
        compose.onNodeWithTag("music:video:6").assertIsDisplayed()
        compose.onNodeWithTag("music:video:5").performClick()
        assertEquals(5L, video?.id)
    }

    @Test
    fun theFoldersOfTheUserAreListedAddedOpenedAndTheirFilesPlayWithTheFolderAsQueue() {
        var added = false
        var opened: String? = "none"
        var played: Pair<Int, Int>? = null
        val files = listOf(FolderFile("content://d/1", "One.mp3", false, "/Sub"), FolderFile("content://d/2", "Two.mp4", true, "/Sub"))
        screen(
            extras = MusicExtras(
                folders = listOf("content://com.android.externalstorage.documents/tree/primary%3AMusic"), folderFiles = files,
                onAddFolder = { added = true }, onOpenFolder = { opened = it }, onPlayFolderFile = { list, at -> played = list.size to at },
            ),
        )
        sections(2)
        compose.onNodeWithTag("music:collection:Folders").performClick()
        advance(300)
        compose.onNodeWithTag("music:folder:0").assertIsDisplayed()
        compose.onNodeWithTag("music:folder-add").performClick()
        assertEquals(true, added)
        compose.onNodeWithTag("music:folder:0").performClick()
        advance(300)
        assertEquals("content://com.android.externalstorage.documents/tree/primary%3AMusic", opened)
        compose.onNodeWithTag("music:folder-file:1").performClick()
        assertEquals(2 to 1, played)
    }

    @Test
    fun withoutFoldersTheHubSaysHowToAddSome() {
        screen()
        sections(2)
        compose.onNodeWithTag("music:collection:Folders").performClick()
        advance(300)
        compose.onNodeWithTag("music:folders:empty").assertIsDisplayed()
    }
}
