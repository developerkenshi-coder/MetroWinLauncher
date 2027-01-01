package com.metrowin.launcher.music

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.ui.mini.MiniActivity

/** Now Playing: the song that plays in any app, across the whole page, with its controls and queue. */
class NowPlayingActivity : MiniActivity() {
    private var startTab by mutableStateOf<String?>(null)
    private var pip by mutableStateOf(false)

    @Composable
    override fun Content() = NowPlayingScreen(startTab, pip)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) command(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        command(intent)
    }

    /** What a shortcut of the icon asks: the two controls are done and the page is not left open. */
    private fun command(intent: Intent) {
        val command = intent.getStringExtra(EXTRA_COMMAND) ?: return
        if (command == HISTORY) { startTab = NpTab.History.name; return }
        PlayerEngine.init(this)
        val controller = MediaSessions.best(MediaSessions.active(this) + listOfNotNull(PlayerEngine.controller()))
        runCatching {
            val controls = controller?.transportControls
            if (command == NEXT) controls?.skipToNext()
            else if (controller?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) controls?.pause() else controls?.play()
        }
        finish()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!NpStore(this).load()[NpFlag.Pip] || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val playing = MediaSessions.best(MediaSessions.active(this) + listOfNotNull(PlayerEngine.controller()))
            ?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
        if (!playing || Build.VERSION.SDK_INT < 26) return
        // The system shows the controls of the media session in the window by itself (Android 13 and later).
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(1, 1)).build()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }

    companion object {
        const val EXTRA_COMMAND = "np"
        const val TOGGLE = "toggle"
        const val NEXT = "next"
        const val HISTORY = "history"
    }
}
