package com.metrowin.launcher.player

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.notifications.OverlayTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The video player: the picture across the whole screen, with controls that come and go, in the look of the launcher. It also takes the audio and
 * video files that other apps (the Files app, a browser, a chat) open with it: a video plays here, a song goes to Now Playing. The sound is the
 * one of [PlayerEngine], so the queue, the notification and the lock screen are the same as for a song.
 */
class PlayerActivity : ComponentActivity() {
    private lateinit var prefs: PlayerPrefs
    private var inPip by mutableStateOf(false)

    /** The picker of files is on its way: leaving for it is not the user going away, so no small window. */
    private var internalLaunch = false
    private var orientation by mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { PlayerEngine.addSubtitleFile(this, it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = PlayerPrefs(this)
        PlayerEngine.init(this)
        hideBars()
        val settings = SettingsStore.of(this).load()
        setContent {
            OverlayTheme(settings, remember { IconLoader(applicationContext) }) {
                PlayerScreen(
                    PlayerHooks(
                        prefs = prefs, inPip = inPip, orientation = orientation, close = { finish() }, pip = ::enterPip,
                        cycleOrientation = ::cycleOrientation, brightness = ::brightness, setBrightness = ::setBrightness,
                        pickSubtitle = { internalLaunch = true; runCatching { pickSubtitle.launch(arrayOf("*/*")) } },
                    ),
                )
            }
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** A file another app opened is played; with nothing to play (and nothing opened) there is nothing to show. */
    private fun handle(intent: Intent?) {
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data != null) {
            if (!playableScheme(data.scheme)) return finish()
            val guess = intent.type?.startsWith("video") == true
            lifecycleScope.launch {
                val item = withContext(Dispatchers.IO) { PlayItems.of(this@PlayerActivity, data, null, guess) }
                PlayerEngine.play(this@PlayerActivity, listOf(item), 0)
                if (!item.video) {
                    startActivity(Intent(this@PlayerActivity, NowPlayingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                }
            }
        } else if (!PlayerEngine.active) finish()
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun cycleOrientation(): Int {
        orientation = nextOrientation(orientation)
        requestedOrientation = orientation
        return orientation
    }

    private fun brightness(): Float = window.attributes.screenBrightness.takeIf { it >= 0f }
        ?: runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)

    private fun setBrightness(level: Float) {
        window.attributes = window.attributes.apply { screenBrightness = level.coerceIn(0.02f, 1f) }
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val s = PlayerEngine.state
        val ratio = if (s.videoWidth > 0 && s.videoHeight > 0) s.videoWidth.toFloat() / s.videoHeight else 16f / 9f
        // Android takes ratios between 1:2.39 and 2.39:1 only.
        val shown = Rational((ratio.coerceIn(0.42f, 2.39f) * 1000).toInt(), 1000)
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(shown).build()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val s = PlayerEngine.state
        if (prefs.autoPip && !internalLaunch && s.item?.video == true && s.playing) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        internalLaunch = false
    }

    /** Leaving a video pauses or ends it (the sound goes on only when the user asked for that), as every player does. */
    override fun onStop() {
        super.onStop()
        val s = PlayerEngine.state
        if (isChangingConfigurations || s.item?.video != true || prefs.keepSound) return
        // Back out of a video ends it (no notification and no line in the hub left behind); the home button only pauses it.
        if (isFinishing) PlayerEngine.stop() else if (s.playing) PlayerEngine.pause()
    }
}
