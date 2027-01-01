package com.metrowin.launcher.screens

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.metrowin.launcher.music.Listened
import com.metrowin.launcher.music.NpFlag
import com.metrowin.launcher.music.NpStore
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.metrowin.launcher.music.NowPlayingScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Now Playing with no session at all (as when nothing plays, or the access is off): it says so, offers the access, and the options open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class NowPlayingUiTest : ScreenshotBase() {
    @Test
    fun withoutASessionItShowsTheEmptyPageAndTheWayToTurnTheAccessOn() {
        show { NowPlayingScreen() }
        advance(400)
        capture("np_empty")
        compose.onNodeWithTag("np:empty").assertExists()
        compose.onNodeWithTag("np:access").assertExists()
        compose.onAllNodesWithTag("np:title").assertCountEquals(0)
    }

    @Test
    fun theOptionsOpenFromTheMenuOfTheBar() {
        show { NowPlayingScreen() }
        advance(400)
        compose.onNodeWithText("…").performClick()
        advance(400)
        compose.onNodeWithText("options").performClick()
        // The player turns away and then the options turn in.
        advance(1500)
        capture("np_options")
        compose.onNodeWithTag("np:options").assertExists()
    }

    /** A player of another app that says what it plays. */
    private fun player() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val session = MediaSession(context, "np")
        val controller = MediaController(context, session.sessionToken)
        val shadow = shadowOf(controller)
        shadow.setPackageName("other.player")
        shadow.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Una canzone con un titolo piuttosto lungo")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Un artista").putString(MediaMetadata.METADATA_KEY_ALBUM, "Un album")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 215_000L).build(),
        )
        shadow.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 42_000L, 1f).setActions(0L).build())
        shadowOf(context.getSystemService(MediaSessionManager::class.java)).addController(controller)
    }

    @Test
    fun aSongOfAnotherAppShowsItsControlsAndTheTabs() {
        player()
        show { NowPlayingScreen() }
        advance(1200)
        capture("np_song")
        compose.onNodeWithTag("np:title", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("np:toggle").assertExists()
        compose.onNodeWithTag("np:seek").assertExists()
        compose.onNodeWithText("lyrics").performClick()
        advance(1200)
        capture("np_lyrics")
        compose.onNodeWithTag("np:words:none").assertExists()
    }

    @Test
    fun withTheHistoryOnWhatWasHeardIsListed() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val store = NpStore(context)
        store.save(store.load().with(NpFlag.History, true))
        store.saveListened(listOf(Listened(System.currentTimeMillis(), "Vecchia canzone", "Qualcuno", "other.player")))
        player()
        show { NowPlayingScreen(startTab = "history") }
        advance(1200)
        capture("np_history")
        compose.onNodeWithTag("np:history:row:0").assertExists()
    }
}
