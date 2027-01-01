package com.metrowin.launcher.player

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.metrowin.launcher.R
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.data.readAtMost
import com.metrowin.launcher.music.M3u
import com.metrowin.launcher.music.MusicReader
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.notifications.OverlayTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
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

    /** Counts the presses of the key for the picture format: the screen, which owns that choice, answers each. */
    private var aspectSignal by mutableIntStateOf(0)

    /** The buttons of the small window come back as broadcasts of this app only. */
    private val pipButtons = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PIP_CMD, -1)) {
                PIP_TOGGLE -> PlayerEngine.toggle()
                PIP_BACK -> PlayerEngine.skipBy(-prefs.skipSeconds * 1000L)
                PIP_FORWARD -> PlayerEngine.skipBy(prefs.skipSeconds * 1000L)
            }
        }
    }
    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { PlayerEngine.addSubtitleFile(this, it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = PlayerPrefs(this)
        PlayerEngine.init(this)
        hideBars()
        ContextCompat.registerReceiver(this, pipButtons, IntentFilter(PIP_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        // The play/pause button of the small window follows the player.
        lifecycleScope.launch { snapshotFlow { PlayerEngine.state.playing }.collect { if (inPip) updatePip() } }
        val settings = SettingsStore.of(this).load()
        setContent {
            OverlayTheme(settings, remember { IconLoader(applicationContext) }) {
                val hooks = PlayerHooks(
                    prefs = prefs, inPip = inPip, orientation = orientation, aspectSignal = aspectSignal, close = { finish() }, pip = ::enterPip,
                    cycleOrientation = ::cycleOrientation, brightness = ::brightness, setBrightness = ::setBrightness,
                    pickSubtitle = { internalLaunch = true; runCatching { pickSubtitle.launch(arrayOf("*/*")) } },
                )
                // An upright tablet has room under the video for what comes next.
                val state = PlayerEngine.state
                val below = com.metrowin.launcher.ui.tablet.tabletUpright() && !inPip && state.item?.video == true && state.queue.size > 1
                Column(Modifier.fillMaxSize().background(Color.Black)) {
                    Box(Modifier.weight(0.55f)) { PlayerScreen(hooks) }
                    if (below) QueueList(state, Modifier.weight(0.45f).navigationBarsPadding().testTag("player:below"))
                }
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
                if (M3u.isPlaylist(intent.type, withContext(Dispatchers.IO) { PlayerEngine.displayName(this@PlayerActivity, data) } ?: data.lastPathSegment)) return@launch playPlaylist(data)
                val (item, more) = withContext(Dispatchers.IO) {
                    val opened = PlayItems.of(this@PlayerActivity, data, null, guess)
                    opened to if (opened.video && prefs.folderQueue) folderAfter(data) else emptyList()
                }
                PlayerEngine.play(this@PlayerActivity, listOf(item) + more, 0)
                if (!item.video) {
                    startActivity(Intent(this@PlayerActivity, NowPlayingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                }
            }
        } else if (!PlayerEngine.active) finish()
    }

    /** A playlist file (M3U, M3U8, PLS) another app opened: its songs that are on the phone (found by the name of the file, as the import does) play in order; nothing is kept. */
    private suspend fun playPlaylist(uri: android.net.Uri) {
        val items = withContext(Dispatchers.IO) {
            val lines = runCatching { contentResolver.openInputStream(uri)?.use { it.readAtMost(PLAYLIST_MAX_BYTES) }?.toString(Charsets.UTF_8) }.getOrNull()?.let(M3u::parseAny).orEmpty()
            M3u.match(lines, MusicReader.read(this@PlayerActivity)).found.map { PlayItems.of(this@PlayerActivity, it) }
        }
        if (items.isEmpty()) { android.widget.Toast.makeText(this, R.string.music_import_failed, android.widget.Toast.LENGTH_SHORT).show(); return finish() }
        PlayerEngine.play(this, items, 0)
        startActivity(Intent(this, NowPlayingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    /** The videos that follow the one opened in its folder, in natural order (only a folder the launcher can read; a few dozen at most). */
    private fun folderAfter(uri: android.net.Uri): List<PlayItem> = runCatching {
        val file = File(VideoProbe.localPath(this, uri) ?: return emptyList())
        val folder = file.parentFile ?: return emptyList()
        followingInFolder(file.name, folder.list()?.toList().orEmpty()).take(MAX_FOLDER_QUEUE)
            .mapNotNull { runCatching { PlayItems.ofFile(this, File(folder, it)) }.getOrNull() }
    }.getOrDefault(emptyList())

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
        runCatching { enterPictureInPictureMode(pipParams()) }
    }

    private fun pipParams(): PictureInPictureParams {
        val s = PlayerEngine.state
        val ratio = if (s.videoWidth > 0 && s.videoHeight > 0) s.videoWidth.toFloat() / s.videoHeight else 16f / 9f
        // Android takes ratios between 1:2.39 and 2.39:1 only.
        val shown = Rational((ratio.coerceIn(0.42f, 2.39f) * 1000).toInt(), 1000)
        fun action(cmd: Int, icon: Int, label: Int, text: String = getString(label)) = RemoteAction(
            Icon.createWithResource(this, icon), text, text,
            PendingIntent.getBroadcast(this, cmd, Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_CMD, cmd), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        val seconds = prefs.skipSeconds
        val actions = listOf(
            action(PIP_BACK, R.drawable.ic_pip_back, R.string.pl_skip_back, getString(R.string.pl_skip_back, seconds)),
            if (s.playing) action(PIP_TOGGLE, R.drawable.ic_pip_pause, R.string.np_pause) else action(PIP_TOGGLE, R.drawable.ic_pip_play, R.string.np_play),
            action(PIP_FORWARD, R.drawable.ic_pip_forward, R.string.pl_skip_fwd, getString(R.string.pl_skip_fwd, seconds)),
        )
        return PictureInPictureParams.Builder().setAspectRatio(shown).setActions(actions).build()
    }

    private fun updatePip() {
        runCatching { setPictureInPictureParams(pipParams()) }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val cmd = keyCommand(keyCode)
        if (cmd == KeyCmd.None || !PlayerEngine.active) return super.onKeyDown(keyCode, event)
        val audio = getSystemService(AudioManager::class.java)
        val skip = prefs.skipSeconds * 1000L
        when (cmd) {
            KeyCmd.Toggle -> if (event.repeatCount == 0) PlayerEngine.toggle()
            KeyCmd.Back -> PlayerEngine.skipBy(-skip)
            KeyCmd.Forward -> PlayerEngine.skipBy(skip)
            KeyCmd.VolumeUp -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            KeyCmd.VolumeDown -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            KeyCmd.Mute -> if (event.repeatCount == 0) audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            KeyCmd.Aspect -> if (event.repeatCount == 0) aspectSignal++
            KeyCmd.Next -> if (event.repeatCount == 0) PlayerEngine.next()
            KeyCmd.Previous -> if (event.repeatCount == 0) PlayerEngine.previous()
            KeyCmd.None -> Unit
        }
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(pipButtons) }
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
    private companion object {
        const val PIP_ACTION = "com.metrowin.launcher.player.PIP"
        const val PIP_CMD = "cmd"
        const val PIP_TOGGLE = 0
        const val PIP_BACK = 1
        const val PIP_FORWARD = 2
        const val MAX_FOLDER_QUEUE = 60
        const val PLAYLIST_MAX_BYTES = 8 * 1024 * 1024
    }

    override fun onStop() {
        super.onStop()
        val s = PlayerEngine.state
        if (isChangingConfigurations || s.item?.video != true || prefs.keepSound) return
        // Back out of a video ends it (no notification and no line in the hub left behind); the home button only pauses it.
        if (isFinishing) PlayerEngine.stop() else if (s.playing) PlayerEngine.pause()
    }
}
