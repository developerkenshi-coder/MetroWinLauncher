package com.metrowin.launcher.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Size
import android.view.SurfaceHolder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.music.MusicCovers
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.music.Track
import com.metrowin.launcher.music.playbackPosition
import java.util.concurrent.Executors

/** An audio track or a subtitle track of the file that plays: [index] is the track of MediaPlayer (-1 for a subtitle file read by the player itself, then [cues] hold it). */
class TrackChoice(val index: Int, val label: String, val cues: List<Cue>? = null)

/**
 * What the player is doing, for the screens: Compose reads it and redraws when it changes. Written only on the main thread, by [PlayerEngine].
 * The position is the one the engine last read at [positionAt]; between two readings use [PlayerEngine.positionNow].
 */
class PlayerState {
    var item by mutableStateOf<PlayItem?>(null)
    var playing by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var positionAt by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var speed by mutableFloatStateOf(1f)
    var videoWidth by mutableIntStateOf(0)
    var videoHeight by mutableIntStateOf(0)
    var shuffle by mutableStateOf(false)
    var repeat by mutableStateOf(Repeat.Off)
    var queue by mutableStateOf(emptyList<PlayItem>())
    var index by mutableIntStateOf(-1)
    var loop by mutableStateOf(ABLoop())
    /** When the sleep timer stops the player, in the clock of [SystemClock.elapsedRealtime]; 0 when it is off. */
    var sleepAt by mutableLongStateOf(0L)
    var audioTracks by mutableStateOf(emptyList<TrackChoice>())
    var audioSelected by mutableIntStateOf(-1)
    var subtitles by mutableStateOf(emptyList<TrackChoice>())
    /** Position in [subtitles] of the one shown, -1 for none. */
    var subtitleSelected by mutableIntStateOf(-1)
    /** The line a subtitle track inside the file gives now. */
    var embeddedText by mutableStateOf("")
    var art by mutableStateOf<Bitmap?>(null)
    var equalizerNames by mutableStateOf(emptyList<String>())
    var equalizerPreset by mutableIntStateOf(-1)
    /** The token of the session of the player while it has one: Now Playing watches it with the sessions of the other apps. */
    var session by mutableStateOf<MediaSession.Token?>(null)
}

/**
 * The player of the launcher: one MediaPlayer at a time for the songs and videos of the phone, a queue with shuffle and repeat, the place left in
 * each video, a MediaSession that the lock screen, the notification and Now Playing control it through, and the audio effects of the platform.
 * It lives as long as the process; [PlayerService] keeps the process in the foreground while something plays. Everything here runs on the main thread.
 */
object PlayerEngine {
    val state = PlayerState()

    private val queue = PlayerQueue()
    private val main = Handler(Looper.getMainLooper())
    private val background = Executors.newSingleThreadExecutor()
    private lateinit var app: Context
    private lateinit var prefs: PlayerPrefs
    private lateinit var book: ResumeBook
    private var started = false

    private var player: MediaPlayer? = null
    private var prepared = false
    private var wantPlay = false
    private var ended = false
    private var failures = 0
    private var holder: SurfaceHolder? = null
    private var session: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var focus: AudioFocusRequest? = null
    private var resumeOnFocus = false
    private var noisyOn = false
    private var ticks = 0
    private var loadId = 0

    /** The service listens: it draws the notification again at each change. */
    var onChange: (() -> Unit)? = null

    val sessionToken: MediaSession.Token? get() = session?.sessionToken

    private val audioManager get() = app.getSystemService(AudioManager::class.java)
    private val sessionId by lazy { audioManager.generateAudioSessionId() }

    private fun attrs(video: Boolean) = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(if (video) AudioAttributes.CONTENT_TYPE_MOVIE else AudioAttributes.CONTENT_TYPE_MUSIC).build()

    fun init(context: Context) {
        if (started) return
        app = context.applicationContext
        prefs = PlayerPrefs(app)
        book = prefs.resumeBook()
        queue.repeat = prefs.repeat
        state.repeat = queue.repeat
        state.shuffle = prefs.shuffle
        state.speed = prefs.speed
        state.equalizerPreset = prefs.equalizer
        started = true
    }

    /** Something is loaded: playing or paused. */
    val active: Boolean get() = started && state.item != null

    fun positionNow(): Long = playbackPosition(state.position, state.positionAt, SystemClock.elapsedRealtime(), state.speed, state.playing, state.duration)

    /** The controller of the session of the player (for Now Playing), or null while nothing has been played. */
    fun controller(): MediaController? = session?.let { runCatching { MediaController(app, it.sessionToken) }.getOrNull() }

    // ---- what to play

    /** Plays [items] from [start]; [shuffle] null leaves the choice as it is. */
    fun play(context: Context, items: List<PlayItem>, start: Int, shuffle: Boolean? = null) {
        init(context)
        if (items.isEmpty()) return
        saveProgress()
        queue.set(items, start, shuffle ?: prefs.shuffle)
        failures = 0
        load(true)
        PlayerService.start(app)
    }

    /** Puts [items] right after the one that plays, or at the end of the queue; with nothing playing it just plays them. */
    fun enqueue(context: Context, items: List<PlayItem>, next: Boolean) {
        init(context)
        if (!active) return play(context, items, 0)
        (if (next) items.asReversed() else items).forEach { if (next) queue.playNext(it) else queue.append(it) }
        syncQueue()
        publish()
    }

    private fun syncQueue() {
        state.queue = queue.items
        state.index = queue.index
        state.shuffle = queue.shuffle
        state.repeat = queue.repeat
    }

    private fun load(play: Boolean) {
        releasePlayer()
        val item = queue.current ?: return stop()
        val mine = ++loadId
        state.item = item
        state.position = 0
        state.positionAt = SystemClock.elapsedRealtime()
        state.duration = item.durationMs
        state.videoWidth = 0
        state.videoHeight = 0
        state.loading = true
        state.failed = false
        state.playing = false
        state.loop = ABLoop()
        state.audioTracks = emptyList()
        state.audioSelected = -1
        state.subtitles = emptyList()
        state.subtitleSelected = -1
        state.embeddedText = ""
        state.art = null
        ended = false
        wantPlay = play
        syncQueue()
        ensureSession()
        val p = MediaPlayer()
        player = p
        prepared = false
        try {
            p.setAudioAttributes(attrs(item.video))
            runCatching { p.audioSessionId = sessionId }
            p.setDataSource(app, Uri.parse(item.uri))
            p.setOnPreparedListener { if (p === player) onPrepared(p) }
            p.setOnCompletionListener { if (p === player) onCompleted() }
            p.setOnErrorListener { _, _, _ -> if (p === player) onFailed(); true }
            p.setOnVideoSizeChangedListener { _, w, h -> if (p === player) { state.videoWidth = w; state.videoHeight = h; publish() } }
            p.setOnTimedTextListener { _, text -> if (p === player) state.embeddedText = text?.text.orEmpty() }
            p.setOnSeekCompleteListener { if (p === player) { syncPosition(); publish() } }
            holder?.takeIf { it.surface.isValid }?.let { p.setDisplay(it) }
            p.prepareAsync()
        } catch (e: Exception) {
            return onFailed()
        }
        recordPlayed(item)
        publishMetadata()
        publish()
        background.execute {
            val art = loadArt(item)
            val subs = if (item.video) findSubtitles(item) else emptyList()
            main.post {
                if (mine != loadId) return@post
                if (art != null) { state.art = art; publishMetadata() }
                if (subs.isNotEmpty()) {
                    state.subtitles = state.subtitles + subs
                    if (state.subtitleSelected < 0) state.subtitleSelected = state.subtitles.indexOfFirst { it.cues != null }
                }
            }
        }
    }

    private fun onPrepared(p: MediaPlayer) {
        prepared = true
        failures = 0
        state.loading = false
        state.duration = p.duration.toLong().takeIf { it > 0 } ?: state.item?.durationMs ?: 0L
        state.videoWidth = p.videoWidth
        state.videoHeight = p.videoHeight
        if (state.speed != 1f) applySpeed(p, state.speed)
        setupEqualizer(p)
        readTracks(p)
        val item = state.item
        val back = if (item != null && prefs.resume) resumePoint(book[item.uri], state.duration, item.video) else 0L
        if (back > 0) { runCatching { p.seekTo(back, MediaPlayer.SEEK_CLOSEST) }; state.position = back }
        if (wantPlay) startPlayback() else publish()
        publishMetadata()
    }

    private fun onCompleted() {
        // Repeat one starts the same item again at once, without loading it anew (the screen would flicker on a short clip).
        if (queue.repeat == Repeat.One) {
            player?.let { runCatching { it.seekTo(0L, MediaPlayer.SEEK_CLOSEST); it.start() } }
            state.position = 0
            state.positionAt = SystemClock.elapsedRealtime()
            return
        }
        state.item?.let { book.forget(it.uri); prefs.saveResume(book) }
        // The queue is over: nothing is left to play, so the notification, the session and the line of the hub go away.
        if (queue.next(auto = true)) { syncQueue(); load(true) } else stop()
    }

    /** A file that cannot be played: the next one is tried, a few times, so a queue of bad files does not spin. */
    private fun onFailed() {
        failures++
        state.loading = false
        state.playing = false
        if (failures < FAILURES_MAX && queue.next(auto = true) && queue.items.size > 1) { syncQueue(); load(wantPlay); return }
        state.failed = true
        publish()
    }

    // ---- transport

    private fun startPlayback() {
        val p = player ?: return
        if (!prepared) { wantPlay = true; return }
        if (!requestFocus()) { state.playing = false; publish(); return }
        if (ended) { runCatching { p.seekTo(0L, MediaPlayer.SEEK_CLOSEST) }; state.position = 0; ended = false }
        if (state.sleepAt > 0 && SystemClock.elapsedRealtime() >= state.sleepAt) clearSleep(p)
        runCatching { p.start() }
        state.playing = true
        state.positionAt = SystemClock.elapsedRealtime()
        noisy(true)
        startTicker()
        publish()
    }

    fun resume() {
        if (!started) return
        wantPlay = true
        if (player == null && queue.current != null) load(true) else startPlayback()
        PlayerService.start(app)
    }

    fun pause() {
        val p = player ?: return
        wantPlay = false
        if (!prepared) return publish()
        runCatching { p.pause() }
        syncPosition()
        state.playing = false
        stopTicker()
        noisy(false)
        saveProgress()
        resumeOnFocus = false
        abandonFocus()
        publish()
    }

    fun toggle() { if (state.playing) pause() else resume() }

    fun seekTo(ms: Long) {
        val p = player ?: return
        if (!prepared) return
        val target = ms.coerceIn(0L, state.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        runCatching { p.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
        state.position = target
        state.positionAt = SystemClock.elapsedRealtime()
        ended = false
        publish()
    }

    fun skipBy(ms: Long) = seekTo(positionNow() + ms)

    fun next() {
        if (queue.next(auto = false)) { syncQueue(); load(true) }
    }

    /** More than three seconds into the item, it starts again; before that, the item before. */
    fun previous() {
        if (positionNow() > RESTART_MS || !queue.previous()) return seekTo(0L)
        syncQueue()
        load(true)
    }

    fun jump(position: Int) {
        if (queue.jump(position)) { syncQueue(); load(true) }
    }

    fun removeFromQueue(position: Int) {
        saveProgress()
        val wasCurrent = queue.remove(position)
        syncQueue()
        if (queue.items.isEmpty()) stop() else if (wasCurrent) load(state.playing || wantPlay) else publish()
    }

    fun setSpeed(speed: Float) {
        state.speed = speed
        prefs.speed = speed
        player?.takeIf { prepared }?.let { applySpeed(it, speed) }
        state.position = positionNowBefore()
        state.positionAt = SystemClock.elapsedRealtime()
        publish()
    }

    private fun positionNowBefore() = player?.takeIf { prepared }?.let { runCatching { it.currentPosition.toLong() }.getOrNull() } ?: state.position

    /** The platform may start a paused player when the speed is set: it is paused again. */
    private fun applySpeed(p: MediaPlayer, speed: Float) {
        runCatching {
            val was = p.isPlaying
            p.playbackParams = PlaybackParams().setSpeed(speed)
            if (!was && p.isPlaying) p.pause()
        }
    }

    fun cycleRepeat() {
        queue.repeat = Repeat.entries[(queue.repeat.ordinal + 1) % Repeat.entries.size]
        prefs.repeat = queue.repeat
        syncQueue()
        publish()
    }

    fun toggleShuffle() {
        queue.setShuffle(!queue.shuffle)
        prefs.shuffle = queue.shuffle
        syncQueue()
        publish()
    }

    fun tapLoop() {
        state.loop = state.loop.tap(positionNow())
    }

    /** Stops after [minutes] (0 turns the timer off); the sound fades in the last ten seconds. */
    fun sleepIn(minutes: Int) {
        state.sleepAt = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else 0L
        if (minutes == 0) player?.let { clearSleep(it) }
        publish()
    }

    private fun clearSleep(p: MediaPlayer) {
        state.sleepAt = 0
        runCatching { p.setVolume(1f, 1f) }
    }

    // ---- tracks and subtitles

    private fun readTracks(p: MediaPlayer) {
        val audio = ArrayList<TrackChoice>()
        val text = ArrayList<TrackChoice>()
        runCatching {
            p.trackInfo.forEachIndexed { i, info ->
                val lang = info.language?.takeIf { it.isNotBlank() && it != "und" }.orEmpty()
                when (info.trackType) {
                    MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO -> audio += TrackChoice(i, "${audio.size + 1} $lang".trim())
                    MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT -> text += TrackChoice(i, "${text.size + 1} $lang".trim())
                }
            }
            state.audioSelected = runCatching { p.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) }.getOrDefault(-1)
        }
        state.audioTracks = audio
        state.subtitles = text + state.subtitles.filter { it.cues != null }
    }

    fun selectAudio(track: Int) {
        val p = player?.takeIf { prepared } ?: return
        runCatching { p.selectTrack(track); state.audioSelected = track }
    }

    /** Shows the subtitle [place] of [PlayerState.subtitles], or none for -1. */
    fun selectSubtitle(place: Int) {
        val p = player?.takeIf { prepared }
        state.embeddedText = ""
        state.subtitles.getOrNull(state.subtitleSelected)?.takeIf { it.cues == null }?.let { old -> runCatching { p?.deselectTrack(old.index) } }
        state.subtitleSelected = place
        state.subtitles.getOrNull(place)?.takeIf { it.cues == null }?.let { new -> runCatching { p?.selectTrack(new.index) } }
    }

    /** Reads a subtitle file the user picked and shows it. */
    fun addSubtitleFile(context: Context, uri: Uri) {
        init(context)
        val mine = loadId
        background.execute {
            val cues = readSubtitles(app, uri)
            val label = displayName(app, uri) ?: uri.lastPathSegment.orEmpty()
            main.post {
                if (mine != loadId || cues.isEmpty()) return@post
                state.subtitles = state.subtitles + TrackChoice(-1, label, cues)
                selectSubtitle(state.subtitles.lastIndex)
            }
        }
    }

    // ---- equalizer

    private fun setupEqualizer(p: MediaPlayer) {
        runCatching { equalizer?.release() }
        equalizer = runCatching {
            Equalizer(0, p.audioSessionId).also { eq ->
                state.equalizerNames = (0 until eq.numberOfPresets.toInt()).map { eq.getPresetName(it.toShort()) }
                val preset = prefs.equalizer
                if (preset in state.equalizerNames.indices) { eq.setEnabled(true); eq.usePreset(preset.toShort()) }
            }
        }.getOrNull()
        if (equalizer == null) state.equalizerNames = emptyList()
    }

    /** Applies preset [preset] of the equalizer of the platform, -1 turns it off. */
    fun setEqualizer(preset: Int) {
        val eq = equalizer ?: return
        runCatching {
            if (preset in state.equalizerNames.indices) { eq.setEnabled(true); eq.usePreset(preset.toShort()) } else eq.setEnabled(false)
            state.equalizerPreset = preset
            prefs.equalizer = preset
        }
        publish()
    }

    fun cycleEqualizer() {
        val n = state.equalizerNames.size
        if (n > 0) setEqualizer(if (state.equalizerPreset + 1 >= n) -1 else state.equalizerPreset + 1)
    }

    // ---- the picture

    fun attach(surface: SurfaceHolder) {
        holder = surface
        runCatching { player?.setDisplay(surface) }
    }

    fun detach(surface: SurfaceHolder) {
        if (holder === surface) holder = null
        runCatching { player?.setDisplay(null) }
    }

    // ---- ending

    /** Ends everything: the item is let go, the session closes, the service stops. */
    fun stop() {
        if (!started) return
        saveProgress()
        loadId++
        releasePlayer()
        queue.clear()
        wantPlay = false
        state.item = null
        state.playing = false
        state.loading = false
        state.sleepAt = 0
        state.art = null
        syncQueue()
        stopTicker()
        noisy(false)
        abandonFocus()
        session?.let { runCatching { it.isActive = false; it.release() } }
        session = null
        state.session = null
        onChange?.invoke()
    }

    private fun releasePlayer() {
        player?.let { old ->
            player = null
            prepared = false
            runCatching { old.setOnPreparedListener(null); old.setOnCompletionListener(null); old.setOnErrorListener(null); old.release() }
        }
        runCatching { equalizer?.release() }
        equalizer = null
    }

    // ---- what is remembered

    private fun syncPosition() {
        val p = player?.takeIf { prepared } ?: return
        state.position = runCatching { p.currentPosition.toLong() }.getOrDefault(state.position)
        state.positionAt = SystemClock.elapsedRealtime()
    }

    private fun saveProgress() {
        val item = state.item ?: return
        val p = player?.takeIf { prepared } ?: return
        val at = runCatching { p.currentPosition.toLong() }.getOrDefault(0L)
        if (resumePoint(at, state.duration, item.video) > 0) book.put(item.uri, at) else book.forget(item.uri)
        prefs.saveResume(book)
    }

    private fun recordPlayed(item: PlayItem) {
        if (!prefs.history) return
        prefs.savePlayed(addPlayed(prefs.played(), item, System.currentTimeMillis()))
    }

    /** Forgets the places left in the videos and what was played. */
    fun forgetEverything(context: Context) {
        init(context)
        book = ResumeBook()
        prefs.forgetResume()
        prefs.forgetPlayed()
    }

    // ---- the ticker: the position, the loop, the sleep timer, the place left

    private val tick = object : Runnable {
        override fun run() {
            val p = player
            if (p == null || !prepared || !state.playing) return
            syncPosition()
            state.loop.back(state.position)?.let { seekTo(it) }
            val left = state.sleepAt - SystemClock.elapsedRealtime()
            if (state.sleepAt > 0) {
                if (left <= 0) { clearSleep(p); pause(); return }
                if (left < FADE_MS) (left.toFloat() / FADE_MS).let { v -> runCatching { p.setVolume(v, v) } }
            }
            if (++ticks % SAVE_EVERY == 0) saveProgress()
            main.postDelayed(this, TICK_MS)
        }
    }

    private fun startTicker() { main.removeCallbacks(tick); main.postDelayed(tick, TICK_MS) }

    private fun stopTicker() { main.removeCallbacks(tick) }

    // ---- sound focus and the headphones

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { pause(); abandonFocus() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (state.playing) { resumeOnFocus = true; player?.takeIf { prepared }?.pause(); state.playing = false; stopTicker(); publish() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> runCatching { player?.setVolume(DUCK, DUCK) }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { player?.setVolume(1f, 1f) }
                if (resumeOnFocus) { resumeOnFocus = false; startPlayback() }
            }
        }
    }

    private fun requestFocus(): Boolean {
        val request = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs(state.item?.video == true)).setOnAudioFocusChangeListener(focusListener, main).build().also { focus = it }
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        focus?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focus = null
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { pause() }
    }

    /** The headphones pulled out stop the sound, as every player does. */
    private fun noisy(on: Boolean) {
        if (on == noisyOn) return
        noisyOn = on
        runCatching {
            if (on) ContextCompat.registerReceiver(app, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            else app.unregisterReceiver(noisyReceiver)
        }
    }

    // ---- the session: lock screen, notification, Now Playing

    private fun ensureSession() {
        if (session != null) return
        session = MediaSession(app, "MetroWin player").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = resume()
                override fun onPause() = pause()
                override fun onStop() = stop()
                override fun onSkipToNext() = next()
                override fun onSkipToPrevious() = previous()
                override fun onSeekTo(pos: Long) = seekTo(pos)
                override fun onSkipToQueueItem(id: Long) = jump(id.toInt())
                override fun onSetPlaybackSpeed(speed: Float) = setSpeed(speed.coerceIn(SPEED_STEPS.first(), SPEED_STEPS.last()))
                override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                    when (action) { ACTION_SHUFFLE -> toggleShuffle(); ACTION_REPEAT -> cycleRepeat(); ACTION_EQ -> cycleEqualizer() }
                }
            }, main)
            isActive = true
        }
        state.session = session?.sessionToken
    }

    /** What the notification and the session open: the video player for a video, Now Playing for a song. */
    fun openIntent(context: Context): PendingIntent {
        val target = if (state.item?.video == true) PlayerActivity::class.java else NowPlayingActivity::class.java
        return PendingIntent.getActivity(context, 0, Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun publish() {
        val s = session
        if (s != null) {
            val st = when {
                state.item == null -> PlaybackState.STATE_NONE
                state.loading -> PlaybackState.STATE_BUFFERING
                state.playing -> PlaybackState.STATE_PLAYING
                else -> PlaybackState.STATE_PAUSED
            }
            val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or (if (Build.VERSION.SDK_INT >= 29) PlaybackState.ACTION_SET_PLAYBACK_SPEED else 0L)
            val builder = PlaybackState.Builder().setActions(actions)
                .setState(st, state.position, if (state.playing) state.speed else 0f, state.positionAt.takeIf { it > 0 } ?: SystemClock.elapsedRealtime())
                .setActiveQueueItemId(state.index.toLong())
            val icon = R.drawable.ic_stat_metro
            builder.addCustomAction(ACTION_SHUFFLE, app.getString(if (state.shuffle) R.string.pl_shuffle_on else R.string.pl_shuffle_off), icon)
            builder.addCustomAction(
                ACTION_REPEAT, app.getString(when (state.repeat) { Repeat.Off -> R.string.pl_repeat_off; Repeat.All -> R.string.pl_repeat_all; Repeat.One -> R.string.pl_repeat_one }), icon,
            )
            if (state.equalizerNames.isNotEmpty()) {
                val name = state.equalizerNames.getOrNull(state.equalizerPreset) ?: app.getString(R.string.pl_off)
                builder.addCustomAction(ACTION_EQ, app.getString(R.string.pl_equalizer, name), icon)
            }
            runCatching {
                s.setPlaybackState(builder.build())
                s.setQueue(queueWindow())
                s.setSessionActivity(openIntent(app))
            }
        }
        onChange?.invoke()
    }

    /** At most [QUEUE_WINDOW] rows of the queue around the item that plays: a session of twenty thousand songs would not fit in a call of Android. */
    private fun queueWindow(): List<MediaSession.QueueItem> {
        val items = state.queue
        val from = (state.index - 20).coerceAtLeast(0)
        return items.subList(from, (from + QUEUE_WINDOW).coerceAtMost(items.size)).mapIndexed { i, item ->
            MediaSession.QueueItem(
                MediaDescription.Builder().setMediaId((from + i).toString()).setTitle(item.title).setSubtitle(item.artist).build(), (from + i).toLong(),
            )
        }
    }

    private fun publishMetadata() {
        val s = session ?: return
        val item = state.item ?: return
        runCatching {
            val b = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, item.uri)
                .putString(MediaMetadata.METADATA_KEY_TITLE, item.title).putString(MediaMetadata.METADATA_KEY_ARTIST, item.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, item.album).putLong(MediaMetadata.METADATA_KEY_DURATION, state.duration)
            state.art?.let { b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }
            s.setMetadata(b.build())
        }
        onChange?.invoke()
    }

    // ---- the files around an item (off the main thread)

    private fun loadArt(item: PlayItem): Bitmap? = runCatching {
        val uri = Uri.parse(item.uri)
        when {
            !item.video && item.mediaId != 0L -> MusicCovers.load(app, Track(item.mediaId, item.title, albumId = item.albumId), ART_PX)
            item.video && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> app.contentResolver.loadThumbnail(uri, Size(ART_PX, ART_PX * 9 / 16), null)
            !item.video -> MediaMetadataRetriever().let { r ->
                try {
                    r.setDataSource(app, uri)
                    r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                } finally { r.release() }
            }
            else -> null
        }
    }.getOrNull()

    /** The subtitle files next to a video of the phone that go with its name (it has to be a file the launcher can read). */
    private fun findSubtitles(item: PlayItem): List<TrackChoice> = runCatching {
        val uri = Uri.parse(item.uri)
        val path = when (uri.scheme) {
            "file" -> uri.path
            "content" -> app.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            else -> null
        } ?: return emptyList()
        val file = java.io.File(path)
        val names = file.parentFile?.list()?.toList().orEmpty()
        Subtitles.matching(file.name, names).take(MAX_SUBTITLE_FILES).mapNotNull { name ->
            val text = java.io.File(file.parentFile, name).takeIf { it.canRead() && it.length() <= MAX_SUBTITLE_BYTES }?.readBytes()?.let(::decode)
            Subtitles.parse(text.orEmpty()).takeIf { it.isNotEmpty() }?.let { TrackChoice(-1, name, it) }
        }
    }.getOrDefault(emptyList())

    private fun readSubtitles(context: Context, uri: Uri): List<Cue> = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().takeIf { b -> b.size <= MAX_SUBTITLE_BYTES } ?: ByteArray(0) }?.let { Subtitles.parse(decode(it)) }.orEmpty()
    }.getOrDefault(emptyList())

    /** UTF-8, or Latin-1 for the old files that are not. */
    private fun decode(bytes: ByteArray): String {
        val strict = Charsets.UTF_8.newDecoder()
        return runCatching { strict.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }.getOrElse { String(bytes, Charsets.ISO_8859_1) }
    }

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    const val ACTION_SHUFFLE = "metrowin.player.shuffle"
    const val ACTION_REPEAT = "metrowin.player.repeat"
    const val ACTION_EQ = "metrowin.player.equalizer"
    private const val TICK_MS = 500L
    private const val SAVE_EVERY = 10
    private const val RESTART_MS = 3_000L
    private const val FADE_MS = 10_000L
    private const val DUCK = 0.2f
    private const val FAILURES_MAX = 5
    private const val QUEUE_WINDOW = 300
    private const val ART_PX = 512
    private const val MAX_SUBTITLE_FILES = 4
    private const val MAX_SUBTITLE_BYTES = 2L * 1024 * 1024
}
