package com.metrowin.launcher.music

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayerEngine
import kotlin.math.sqrt

/**
 * The sleep timer. It belongs to the process, not to the page, so it goes on when the page is closed (the notification access keeps
 * the process alive). The player of the launcher has a timer of its own, which is used for it; another app is paused from here.
 * shortcut: a handler, not an alarm: with the phone asleep and nothing playing the time does not pass, and then there is nothing to stop.
 */
object NpSleep {
    /** When another app is paused, in the clock of [SystemClock.elapsedRealtime]; 0 for no timer. */
    var until by mutableLongStateOf(0L)
        private set
    /** Another app is paused when the song that plays now ends. */
    var atSongEnd by mutableStateOf(false)
        private set

    private const val FADE_MS = 10_000L
    private const val FADE_STEPS = 10
    private const val SHAKE_G = 2.4f
    private const val SHAKE_GAP_MS = 2_000L
    const val MORE_MINUTES = 5

    private val main = Handler(Looper.getMainLooper())
    private var target: MediaController? = null
    private var songWatch: MediaController.Callback? = null
    private var fade = true
    private var volumeBefore = -1
    private var sensors: SensorManager? = null
    private var shaken = 0L

    private val tick = object : Runnable {
        override fun run() {
            val c = target ?: return
            if (until <= 0) return
            val left = until - SystemClock.elapsedRealtime()
            if (left <= 0) return stopNow()
            if (fade && left <= FADE_MS) {
                runCatching {
                    if (volumeBefore < 0) volumeBefore = c.playbackInfo?.currentVolume ?: -1
                    if (volumeBefore > 0) c.setVolumeTo((volumeBefore * left / FADE_MS).toInt(), 0)
                }
            }
            main.postDelayed(this, if (left <= FADE_MS) FADE_MS / FADE_STEPS else minOf(1000L, left - FADE_MS).coerceAtLeast(100L))
        }
    }

    private fun stopNow() {
        val c = target
        val volume = volumeBefore
        cancel()
        runCatching { c?.transportControls?.pause() }
        // The volume goes back a moment after the pause, so nothing is heard at full before the silence.
        if (volume > 0) main.postDelayed({ runCatching { c?.setVolumeTo(volume, 0) } }, 800L)
    }

    fun start(context: Context, controller: MediaController, minutes: Int, options: NpOptions) {
        cancel()
        if (minutes <= 0) return
        if (controller.packageName == context.packageName) {
            PlayerEngine.sleepIn(minutes)
        } else {
            target = controller
            fade = options[NpFlag.Fade]
            until = SystemClock.elapsedRealtime() + minutes * 60_000L
            main.post(tick)
        }
        watchShake(context, options)
    }

    /** Pauses another app when the song that plays is over (the player of the launcher has this by itself). */
    fun atEndOfSong(controller: MediaController) {
        cancel()
        target = controller
        atSongEnd = true
        val title = controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        songWatch = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                if (metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) != title) stopNow()
            }
            override fun onSessionDestroyed() = cancel()
        }.also { runCatching { controller.registerCallback(it, main) } }
    }

    fun more() {
        if (PlayerEngine.state.sleepAt > 0) {
            val left = ((PlayerEngine.state.sleepAt - SystemClock.elapsedRealtime()) / 60_000L).toInt() + 1
            PlayerEngine.sleepIn(left + MORE_MINUTES)
        } else if (until > 0) {
            if (volumeBefore > 0) runCatching { target?.setVolumeTo(volumeBefore, 0) }
            volumeBefore = -1
            until += MORE_MINUTES * 60_000L
            main.removeCallbacks(tick)
            main.post(tick)
        }
    }

    fun cancel() {
        main.removeCallbacks(tick)
        songWatch?.let { w -> runCatching { target?.unregisterCallback(w) } }
        songWatch = null
        if (volumeBefore > 0 && until > SystemClock.elapsedRealtime()) runCatching { target?.setVolumeTo(volumeBefore, 0) }
        volumeBefore = -1
        target = null
        until = 0
        atSongEnd = false
    }

    private val shake = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (until <= 0 && PlayerEngine.state.sleepAt <= 0) { sensors?.unregisterListener(this); sensors = null; return }
            val (x, y, z) = event.values
            val now = SystemClock.elapsedRealtime()
            if (sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH > SHAKE_G && now - shaken > SHAKE_GAP_MS) { shaken = now; more() }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun watchShake(context: Context, options: NpOptions) {
        sensors?.unregisterListener(shake)
        sensors = null
        if (!options[NpFlag.Shake]) return
        sensors = context.applicationContext.getSystemService(SensorManager::class.java)?.also { m ->
            m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { m.registerListener(shake, it, SensorManager.SENSOR_DELAY_UI) }
        }
    }
}

/**
 * What goes on without the page being open: the history of listening, ListenBrainz for the other apps and opening the page when the
 * music starts. It watches the media sessions only while one of these is switched on (they need the notification access).
 */
object NpWatch {
    private const val SCROBBLE_MAX_WAIT_MS = 240_000L
    private const val SCROBBLE_MIN_WAIT_MS = 30_000L

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val watched = HashMap<MediaController, MediaController.Callback>()
    private val songs = HashMap<String, String>()
    private val playing = HashSet<String>()
    private var options = NpOptions()

    /** Starts or stops the watch as the options say. Safe to call again and again. */
    fun sync(context: Context) {
        val c = context.applicationContext
        app = c
        options = NpStore(c).load()
        val wanted = options[NpFlag.History] || options[NpFlag.ScrobbleAll] || options[NpFlag.AutoOpen]
        val manager = c.getSystemService(MediaSessionManager::class.java) ?: return
        if (!wanted) return stop(c)
        if (listener != null) return
        val l = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }
        runCatching {
            manager.addOnActiveSessionsChangedListener(l, MediaSessions.component(c), main)
            listener = l
            watch(manager.getActiveSessions(MediaSessions.component(c)))
        }
    }

    private fun stop(context: Context) {
        listener?.let { l -> runCatching { context.getSystemService(MediaSessionManager::class.java)?.removeOnActiveSessionsChangedListener(l) } }
        listener = null
        watch(emptyList())
        songs.clear()
        playing.clear()
    }

    private fun watch(list: List<MediaController>) {
        watched.forEach { (c, callback) -> runCatching { c.unregisterCallback(callback) } }
        watched.clear()
        list.forEach { c ->
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = check(c)
                override fun onMetadataChanged(metadata: MediaMetadata?) = check(c)
            }
            runCatching { c.registerCallback(callback, main); watched[c] = callback }
            check(c)
        }
    }

    private fun title(c: MediaController) = runCatching { c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) }.getOrNull().orEmpty()

    private fun check(c: MediaController) {
        val context = app ?: return
        val pkg = c.packageName
        if (runCatching { c.playbackState?.state }.getOrNull() != PlaybackState.STATE_PLAYING) { playing.remove(pkg); return }
        val own = pkg == context.packageName
        if (playing.add(pkg) && options[NpFlag.AutoOpen] && !own && onScreen()) {
            runCatching { context.startActivity(Intent(context, NowPlayingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        val title = title(c)
        if (title.isBlank() || songs.put(pkg, title) == title) return
        val meta = runCatching { c.metadata }.getOrNull()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
        if (options[NpFlag.History]) {
            val store = NpStore(context)
            store.saveListened(addListened(store.listened(), Listened(System.currentTimeMillis(), title, artist, pkg)))
        }
        // The player of the launcher sends its own songs.
        if (options[NpFlag.ScrobbleAll] && !own) {
            val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val started = System.currentTimeMillis()
            val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
            val wait = (duration / 2).coerceIn(SCROBBLE_MIN_WAIT_MS, SCROBBLE_MAX_WAIT_MS)
            // Heard means still there, playing, after half of it.
            main.postDelayed({
                if (title(c) == title && runCatching { c.playbackState?.state }.getOrNull() == PlaybackState.STATE_PLAYING) {
                    Scrobbler.heard(context, PlayItem("", title, artist, album, durationMs = duration), duration, started)
                }
            }, wait)
        }
    }

    /** A screen of the launcher is in front: only then may a page be opened from here. */
    private fun onScreen(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
