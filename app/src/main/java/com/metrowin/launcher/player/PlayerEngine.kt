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
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Size
import android.view.SurfaceHolder
import java.io.File
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.music.Scrobbler
import com.metrowin.launcher.music.MusicCovers
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.music.Track
import com.metrowin.launcher.music.playbackPosition
import java.util.concurrent.Executors

/** An audio track or a subtitle track of the file that plays: [index] is the track of MediaPlayer (-1 for a subtitle file read by the player itself, then [cues] hold it). */
class TrackChoice(val index: Int, val label: String, val cues: List<Cue>? = null, val lang: String = "")

/** One band of the equalizer: [hz] its centre, [level] now, all in millibels between [min] and [max]. */
class EqBand(val hz: Int, val min: Int, val max: Int, val level: Int)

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
    /** Delay of the subtitles of this video, in milliseconds (positive: they come later). */
    var subDelay by mutableLongStateOf(0L)
    /** Frames a second of the video when the file says (0 when it does not). */
    var fps by mutableFloatStateOf(0f)
    /** Name of the codec this phone cannot decode when the file failed for that, else empty. */
    var failedCodec by mutableStateOf("")
    /** Gain over 100% of the volume, in dB (0 off). */
    var boost by mutableIntStateOf(0)
    /** The night preset (compressed dynamics) is on. */
    var night by mutableStateOf(false)
    /** The chapters of the video that plays, in time order; empty when the file has none. */
    var chapters by mutableStateOf(emptyList<Chapter>())
    /** The sleep timer set to the end of this item ([SLEEP_END_ITEM]) or of the queue ([SLEEP_END_QUEUE]); 0 for none. */
    var sleepEnd by mutableIntStateOf(0)
    var bookmarks by mutableStateOf(emptyList<Bookmark>())
    /** The item is an audiobook (the option is on and it is marked, a .m4b file or very long): see [Audiobooks]. */
    var book by mutableStateOf(false)
    var equalizerNames by mutableStateOf(emptyList<String>())
    var equalizerPreset by mutableIntStateOf(-1)
    /** The bands of the equalizer with the level each has now; empty when the phone gives no equalizer. */
    var eqBands by mutableStateOf(emptyList<EqBand>())
    /** Strength of the bass boost (0..1000), -1 when the phone has none. */
    var bass by mutableIntStateOf(-1)
    /** The curve the user drew is the one that plays (off: the preset). */
    var eqCustom by mutableStateOf(false)
    /** The lines of the `.lrc` file of the song that plays, empty when there is none. */
    var lyrics by mutableStateOf(emptyList<LrcLine>())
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
    private lateinit var delays: DelayBook
    private lateinit var watched: WatchedBook
    private lateinit var marks: BookmarkBook
    private var bookChoices: Set<String> = emptySet()
    private var bookSpeeds = LinkedHashMap<String, Float>()
    private var loudness: LoudnessEnhancer? = null
    private var nightFx: android.media.audiofx.AudioEffect? = null
    private var bassBoost: BassBoost? = null
    private var started = false

    // The next song, made ready while this one plays (gapless and crossfade); [baseVolume] is what the tags of a song ask for (ReplayGain).
    private var next: MediaPlayer? = null
    private var nextReady = false
    private var nextFor = -1
    private var nextBase = 1f
    private var adoptBase = 1f
    private var baseVolume = 1f
    private var adopted = false
    private var fading = false
    private var fadeStart = 0L
    private var fadeMs = 0L
    private var counted = false
    private var pendingListen = 0L
    private var startAt = 0L
    private var savedItems: List<PlayItem>? = null
    private var savedOffset = 0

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
        delays = prefs.delayBook()
        watched = prefs.watchedBook()
        marks = prefs.bookmarkBook()
        bookChoices = prefs.bookChoices()
        bookSpeeds = prefs.bookSpeeds()
        state.boost = prefs.boostDb
        state.night = prefs.nightAudio
        queue.repeat = prefs.repeat
        state.repeat = queue.repeat
        state.shuffle = prefs.shuffle
        state.speed = prefs.speed
        state.equalizerPreset = prefs.equalizer
        state.eqCustom = prefs.eqCustom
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
        startAt = 0L
        load(true)
        PlayerService.start(app)
    }

    /** Takes up the queue that was saved before the process went (see [PlayerPrefs.savedQueue]) from where it was, and plays it; false when there is none. */
    fun restoreQueue(context: Context): Boolean {
        init(context)
        val saved = prefs.savedQueue() ?: return false
        queue.set(saved.items, saved.index, saved.shuffle)
        startAt = saved.position.takeIf { it > MIN_RESUME_MS } ?: 0L
        failures = 0
        load(true)
        PlayerService.start(app)
        return true
    }

    /** Puts [items] right after the one that plays, or at the end of the queue; with nothing playing it just plays them. */
    fun enqueue(context: Context, items: List<PlayItem>, next: Boolean) {
        init(context)
        if (!active) return play(context, items, 0)
        (if (next) items.asReversed() else items).forEach { if (next) queue.playNext(it) else queue.append(it) }
        syncQueue()
        refreshNext()
        publish()
    }

    private fun syncQueue() {
        state.queue = queue.items
        state.index = queue.index
        state.shuffle = queue.shuffle
        state.repeat = queue.repeat
        // The queue goes to the preferences only when its items change; the place in it is saved with the position.
        if (queue.items !== savedItems) {
            savedItems = queue.items
            val (kept, at) = SavedQueue.window(queue.items, queue.index)
            savedOffset = queue.index - at
            prefs.saveQueueItems(kept)
        }
    }

    private fun load(play: Boolean, keep: MediaPlayer? = null) {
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
        state.subDelay = delays[item.uri]
        state.fps = 0f
        state.failedCodec = ""
        state.lyrics = emptyList()
        state.chapters = emptyList()
        state.bookmarks = marks[item.uri]
        refreshBook(item)
        ended = false
        counted = false
        fading = false
        adopted = keep != null
        baseVolume = if (keep != null) adoptBase else 1f
        wantPlay = play
        syncQueue()
        ensureSession()
        val p = keep ?: MediaPlayer()
        player = p
        prepared = false
        try {
            if (keep == null) {
                p.setAudioAttributes(attrs(item.video))
                runCatching { p.audioSessionId = sessionId }
                p.setDataSource(app, Uri.parse(item.uri))
            }
            p.setOnPreparedListener { if (p === player) onPrepared(p) }
            p.setOnCompletionListener { if (p === player) onCompleted() }
            p.setOnErrorListener { _, _, _ -> if (p === player) onFailed(); true }
            p.setOnVideoSizeChangedListener { _, w, h -> if (p === player) { state.videoWidth = w; state.videoHeight = h; publish() } }
            p.setOnTimedTextListener { _, text -> if (p === player) state.embeddedText = text?.text.orEmpty() }
            p.setOnSeekCompleteListener { if (p === player) { syncPosition(); publish() } }
            holder?.takeIf { it.surface.isValid }?.let { p.setDisplay(it) }
            // A player that was made ready ahead is already prepared (and may be playing): it only takes the place of the old one.
            if (keep == null) p.prepareAsync() else main.post { if (p === player) onPrepared(p) }
        } catch (e: Exception) {
            return onFailed()
        }
        recordPlayed(item)
        publishMetadata()
        publish()
        background.execute {
            val art = loadArt(item)
            val subs = if (item.video) findSubtitles(item) else emptyList()
            val fps = if (item.video) VideoProbe.fps(app, Uri.parse(item.uri)) else 0f
            val chapters = if (item.video) readChapters(Uri.parse(item.uri)) else emptyList()
            val lines = if (item.video) emptyList() else findLyrics(item)
            val gain = if (keep == null && !item.video && prefs.replayGain) readGain(item) else null
            main.post {
                if (mine != loadId) return@post
                if (gain != null) { baseVolume = ReplayGain.volume(gain); applyVolume() }
                state.lyrics = lines
                if (art != null) { state.art = art; publishMetadata() }
                state.fps = fps
                state.chapters = chapters
                if (subs.isNotEmpty()) {
                    state.subtitles = state.subtitles + subs
                    if (state.subtitleSelected < 0) state.subtitleSelected = state.subtitles.indexOfFirst { it.cues != null }
                    preferSubtitle()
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
        setupBoost(p)
        setupNight(p)
        readTracks(p)
        preferAudio()
        preferSubtitle()
        val item = state.item
        val back = when {
            startAt > 0 -> startAt.also { startAt = 0L }
            adopted -> 0L
            item != null && (prefs.resume || state.book) -> resumePoint(book[item.uri], state.duration, item.video || state.book)
            else -> 0L
        }
        adopted = false
        if (back > 0) { runCatching { p.seekTo(back, MediaPlayer.SEEK_CLOSEST) }; state.position = back }
        applyVolume()
        if (wantPlay) startPlayback() else publish()
        publishMetadata()
        prepareNext()
    }

    private fun onCompleted() {
        if (state.sleepEnd != 0) {
            val stop = sleepStops()
            if (stop || state.sleepEnd == SLEEP_END_ITEM) state.sleepEnd = 0
            if (stop) { state.item?.let { markWatched(it, state.duration); book.forget(it.uri); prefs.saveResume(book) }; return stop() }
        }
        state.item?.let { markWatched(it, state.duration) }
        // Repeat one starts the same item again at once, without loading it anew (the screen would flicker on a short clip).
        if (queue.repeat == Repeat.One) {
            player?.let { runCatching { it.seekTo(0L, MediaPlayer.SEEK_CLOSEST); it.start() } }
            state.position = 0
            state.positionAt = SystemClock.elapsedRealtime()
            return
        }
        advance()
    }

    /** The timer at the end stops here: the item, the queue or the album ends now. */
    private fun sleepStops(): Boolean {
        val album = state.sleepEnd == SLEEP_END_ALBUM && albumEnds(state.item?.album.orEmpty(), queue.peekNext()?.let { queue.items.getOrNull(it)?.album })
        return stopsAtEnd(state.sleepEnd, queue.isLast) || album
    }

    /** Goes on to the next item of the queue, taking the one that was made ready ahead when it is the right one. */
    private fun advance() {
        state.item?.let { book.forget(it.uri); prefs.saveResume(book) }
        // The queue is over: nothing is left to play, so the notification, the session and the line of the hub go away.
        if (queue.next(auto = true)) { val ready = readyNext(); syncQueue(); load(true, ready) } else stop()
    }

    /** A file that cannot be played: the next one is tried, a few times, so a queue of bad files does not spin. */
    private fun onFailed() {
        failures++

        state.loading = false
        state.playing = false
        if (failures < FAILURES_MAX && queue.next(auto = true) && queue.items.size > 1) { syncQueue(); load(wantPlay); return }
        state.failed = true
        publish()
        val bad = state.item ?: return
        background.execute {
            val codec = VideoProbe.missingDecoder(app, Uri.parse(bad.uri)).orEmpty()
            main.post { if (state.item === bad && state.failed) state.failedCodec = codec }
        }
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
        abortFade()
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
        abortFade()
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

    /** The audio session of the player, for the bars that follow the music. */
    val audioSession: Int get() = sessionId

    fun moveInQueue(from: Int, to: Int) {
        saveProgress()
        queue.move(from, to)
        syncQueue()
        refreshNext()
        publish()
    }

    /** Takes out what comes after and before the song that plays: only it stays. */
    fun clearQueue() {
        saveProgress()
        queue.keepCurrent()
        syncQueue()
        refreshNext()
        publish()
    }

    fun removeFromQueue(position: Int) {
        saveProgress()
        val wasCurrent = queue.remove(position)
        syncQueue()
        if (queue.items.isEmpty()) stop() else if (wasCurrent) load(state.playing || wantPlay) else { refreshNext(); publish() }
    }

    /** Holding a finger on the picture: 2x while it is held, then the speed the user chose (which is not touched). */
    fun holdSpeed(on: Boolean) {
        val speed = if (on) HOLD_SPEED else restSpeed()
        state.position = positionNowBefore()
        state.positionAt = SystemClock.elapsedRealtime()
        state.speed = speed
        player?.takeIf { prepared }?.let { applySpeed(it, speed) }
        publish()
    }

    /** One frame forward or back (a paused video; it is only as exact as the codec lets a seek be). */
    fun stepFrame(dir: Int) {
        if (state.playing) return
        seekTo(stepTarget(positionNow(), frameMs(state.fps), dir, state.duration))
    }

    fun setSubtitleDelay(ms: Long) {
        val item = state.item ?: return
        state.subDelay = clampDelay(ms)
        delays.put(item.uri, state.subDelay)
        prefs.saveDelays(delays)
    }

    fun addBookmark(name: String) {
        val item = state.item ?: return
        marks.add(item.uri, positionNow(), name)
        prefs.saveBookmarks(marks)
        state.bookmarks = marks[item.uri]
    }

    fun removeBookmark(index: Int) {
        val item = state.item ?: return
        marks.remove(item.uri, index)
        prefs.saveBookmarks(marks)
        state.bookmarks = marks[item.uri]
    }

    /** The sleep timer at the end of the item or of the queue; 0 clears it. The timer in minutes is cleared by the one at the end and the other way round. */
    fun sleepAtEnd(mode: Int) {
        state.sleepEnd = mode
        if (mode != 0) { state.sleepAt = 0; player?.let { clearSleep(it) } }
        refreshNext()
        publish()
    }

    /** Volume over 100%: [db] 0, 3 or 6. */
    fun setBoost(db: Int) {
        state.boost = db
        prefs.boostDb = db
        player?.takeIf { prepared }?.let { setupBoost(it) }
    }

    private fun setupBoost(p: MediaPlayer) {
        runCatching { loudness?.release() }
        loudness = if (prefs.boostDb == 0) null else runCatching {
            LoudnessEnhancer(p.audioSessionId).apply { setTargetGain(prefs.boostDb * 100); enabled = true }
        }.getOrNull()
    }

    /** The night preset on or off (it is kept: the headphones at night are the same every night). */
    fun setNight(on: Boolean) {
        state.night = on
        prefs.nightAudio = on
        player?.takeIf { prepared }?.let { setupNight(it) }
    }

    private fun setupNight(p: MediaPlayer) {
        runCatching { nightFx?.release() }
        nightFx = if (!prefs.nightAudio) null else NightAudio.create(p.audioSessionId)
    }

    /** The chapters of the file (blocking, off the main thread): a file the launcher cannot open gives none. */
    private fun readChapters(uri: Uri): List<Chapter> = runCatching {
        app.contentResolver.openFileDescriptor(uri, "r")?.let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> Chapters.read(ChannelSource(stream.channel)) } }
    }.getOrNull().orEmpty()

    /** Saves the picture on the screen to Pictures; [done] gets whether it worked (on the main thread). */
    fun snapshot(context: Context, done: (Boolean) -> Unit) {
        val item = state.item
        val surface = holder?.surface
        if (item == null || surface == null || !surface.isValid || state.videoWidth <= 0) return done(false)
        VideoProbe.snapshot(context, surface, state.videoWidth, state.videoHeight, snapshotName(item.title, positionNow()), main, done)
    }

    /** The speed the user chose: the one of this book while an audiobook plays, else the general one. */
    private fun restSpeed(): Float = state.item?.takeIf { state.book }?.let { bookSpeeds[Audiobooks.keyOf(it)] } ?: prefs.speed

    /** Works out whether [item] is an audiobook and takes the speed that goes with it. */
    private fun refreshBook(item: PlayItem) {
        state.book = prefs.audiobooks && Audiobooks.isBook(item, bookChoices)
        state.speed = restSpeed()
    }

    /** The user marks the item (its album or folder) as an audiobook, or takes the mark away. */
    fun toggleBook() {
        val item = state.item ?: return
        bookChoices = Audiobooks.toggled(item, bookChoices)
        prefs.saveBookChoices(bookChoices)
        refreshBook(item)
        player?.takeIf { prepared }?.let { applySpeed(it, state.speed) }
        publish()
    }

    fun setSpeed(speed: Float) {
        state.speed = speed
        val item = state.item
        if (item != null && state.book) {
            bookSpeeds = Audiobooks.withSpeed(bookSpeeds, Audiobooks.keyOf(item), speed)
            prefs.saveBookSpeeds(bookSpeeds)
        } else prefs.speed = speed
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
        refreshNext()
        publish()
    }

    fun toggleShuffle() {
        queue.setShuffle(!queue.shuffle)
        prefs.shuffle = queue.shuffle
        syncQueue()
        refreshNext()
        publish()
    }

    fun tapLoop() {
        state.loop = state.loop.tap(positionNow())
    }

    /** Stops after [minutes] (0 turns the timer off); the sound fades in the last ten seconds. */
    fun sleepIn(minutes: Int) {
        if (minutes > 0) state.sleepEnd = 0
        state.sleepAt = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else 0L
        if (minutes == 0) player?.let { clearSleep(it) }
        publish()
    }

    private fun clearSleep(p: MediaPlayer) {
        state.sleepAt = 0
        runCatching { p.setVolume(baseVolume, baseVolume) }
    }

    /** The volume the tags of the song ask for, over what the sleep timer and the other apps do to it. */
    private fun applyVolume() {
        if (fading) return
        player?.takeIf { prepared }?.let { p -> runCatching { p.setVolume(baseVolume, baseVolume) } }
    }

    // ---- the next song, made ready: no pause between songs, or a fade from one to the other

    /** Whether the next song may be made ready: not when the sleep timer is about to stop the music at the end of this one. */
    private fun wantNext(): Boolean = state.sleepEnd == 0 || !sleepStops()

    /** Gapless or crossfade is on, this is a song, and there is a song after it: it is prepared in the background and made ready. */
    private fun prepareNext() {
        dropNext()
        val p = player ?: return
        if (!prepared || state.item?.video == true) return
        if (!prefs.gapless && prefs.crossfade == 0) return
        if (!wantNext()) return
        val at = queue.peekNext() ?: return
        val item = queue.items.getOrNull(at)?.takeUnless { it.video } ?: return
        val mine = loadId
        background.execute {
            val gain = if (prefs.replayGain) readGain(item) else null
            main.post {
                if (mine != loadId || next != null || player !== p) return@post
                val n = MediaPlayer()
                try {
                    n.setAudioAttributes(attrs(false))
                    runCatching { n.audioSessionId = sessionId }
                    n.setDataSource(app, Uri.parse(item.uri))
                    val base = gain?.let(ReplayGain::volume) ?: 1f
                    n.setVolume(base, base)
                    n.setOnPreparedListener {
                        if (n !== next) return@setOnPreparedListener
                        nextReady = true
                        // Gapless: the platform starts it by itself the moment this one ends. With a crossfade the fade starts it.
                        if (prefs.crossfade == 0 && p === player && prepared) runCatching { p.setNextMediaPlayer(n) }
                    }
                    n.setOnErrorListener { _, _, _ -> if (n === next) dropNext(); true }
                    next = n
                    nextFor = at
                    nextBase = base
                    nextReady = false
                    n.prepareAsync()
                } catch (e: Exception) {
                    runCatching { n.release() }
                    next = null
                }
            }
        }
    }

    /** The choices of the Music hub (gapless, crossfade, volume of the tags) changed: the next song is made ready again, or let go. */
    fun optionsChanged() {
        if (!started) return
        state.item?.let { refreshBook(it); player?.takeIf { prepared }?.let { p -> applySpeed(p, state.speed) } }
        refreshNext()
    }

    /** Lets the next song go and makes it ready again (the queue or the timer changed). */
    private fun refreshNext() { if (player != null && prepared) prepareNext() else dropNext() }

    private fun dropNext() {
        main.removeCallbacks(fadeStep)
        val n = next
        next = null
        nextReady = false
        nextFor = -1
        if (fading) { fading = false; applyVolume() }
        if (n != null) {
            runCatching { player?.setNextMediaPlayer(null) }
            runCatching { n.setOnPreparedListener(null); n.setOnErrorListener(null); n.release() }
        }
    }

    /** The song that was made ready, when it is the one the queue went on to (then it is taken out of the waiting place). */
    private fun readyNext(): MediaPlayer? {
        val n = next
        if (n == null || !nextReady || nextFor != queue.index) return null
        next = null
        nextReady = false
        nextFor = -1
        adoptBase = nextBase
        return n
    }

    private fun startFade(ms: Long) {
        val n = next ?: return
        fading = true
        fadeStart = SystemClock.elapsedRealtime()
        fadeMs = ms.coerceAtLeast(500L)
        runCatching { n.setVolume(0f, 0f); n.start() }
        main.post(fadeStep)
    }

    private val fadeStep = object : Runnable {
        override fun run() {
            val p = player
            val n = next
            if (!fading || p == null || n == null) return
            val f = ((SystemClock.elapsedRealtime() - fadeStart).toFloat() / fadeMs).coerceIn(0f, 1f)
            runCatching { p.setVolume(baseVolume * (1f - f), baseVolume * (1f - f)); n.setVolume(nextBase * f, nextBase * f) }
            if (f >= 1f) finishFade() else main.postDelayed(this, FADE_STEP_MS)
        }
    }

    /** The fade is over: the next song is the one that plays now. */
    private fun finishFade() {
        fading = false
        state.item?.let { markWatched(it, state.duration) }
        advance()
    }

    /** A pause, a seek or a new queue while two songs overlap: the new song is let go and this one is back at its volume. */
    private fun abortFade() {
        if (!fading) return
        dropNext()
        applyVolume()
    }

    // ---- tracks and subtitles

    /** Audio in the preferred language, when the file has more than one track of sound. */
    private fun preferAudio() {
        if (!prefs.preferLang || state.audioTracks.size < 2) return
        val at = pickLanguage(state.audioTracks.map { it.lang }, preferredLanguages(prefs.langs, java.util.Locale.getDefault().language))
        val track = state.audioTracks.getOrNull(at) ?: return
        if (track.index != state.audioSelected) selectAudio(track.index)
    }

    /** Subtitles in the preferred language, when there are more than one (inside the file or next to it). */
    private fun preferSubtitle() {
        if (!prefs.preferLang || state.subtitles.size < 2) return
        val at = pickLanguage(state.subtitles.map { it.lang }, preferredLanguages(prefs.langs, java.util.Locale.getDefault().language))
        if (at >= 0 && at != state.subtitleSelected) selectSubtitle(at)
    }

    private fun readTracks(p: MediaPlayer) {
        val audio = ArrayList<TrackChoice>()
        val text = ArrayList<TrackChoice>()
        val display = java.util.Locale.getDefault()
        runCatching {
            p.trackInfo.forEachIndexed { i, info ->
                val lang = info.language?.takeIf { it.isNotBlank() && it != "und" }.orEmpty()
                when (info.trackType) {
                    MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO -> audio += TrackChoice(i, trackLabel(audio.size + 1, lang, display), null, lang)
                    MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT -> text += TrackChoice(i, trackLabel(text.size + 1, lang, display), null, lang)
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
        runCatching { bassBoost?.release() }
        bassBoost = null
        equalizer = runCatching {
            Equalizer(0, p.audioSessionId).also { eq ->
                state.equalizerNames = (0 until eq.numberOfPresets.toInt()).map { eq.getPresetName(it.toShort()) }
                val preset = prefs.equalizer
                if (prefs.eqCustom) {
                    // The curve the user drew for this kind of output (the headphones or the speaker) is the one that plays.
                    val saved = prefs.eqProfile(route())
                    eq.setEnabled(true)
                    saved?.levels?.forEachIndexed { i, level -> if (i < eq.numberOfBands) runCatching { eq.setBandLevel(i.toShort(), level.coerceIn(eq.bandLevelRange[0].toInt(), eq.bandLevelRange[1].toInt()).toShort()) } }
                } else if (preset in state.equalizerNames.indices) { eq.setEnabled(true); eq.usePreset(preset.toShort()) }
                state.eqBands = readBands(eq)
            }
        }.getOrNull()
        if (equalizer == null) { state.equalizerNames = emptyList(); state.eqBands = emptyList() }
        bassBoost = runCatching {
            BassBoost(0, p.audioSessionId).takeIf { it.strengthSupported }?.also { b ->
                b.setStrength((if (prefs.eqCustom) prefs.eqProfile(route())?.bass ?: 0 else 0).toShort())
                b.enabled = prefs.eqCustom
            }
        }.getOrNull()
        state.bass = bassBoost?.roundedStrength?.toInt() ?: -1
        state.eqCustom = prefs.eqCustom
    }

    private fun readBands(eq: Equalizer): List<EqBand> {
        val range = eq.bandLevelRange
        return (0 until eq.numberOfBands.toInt()).map { i -> EqBand(eq.getCenterFreq(i.toShort()) / 1000, range[0].toInt(), range[1].toInt(), eq.getBandLevel(i.toShort()).toInt()) }
    }

    /** Where the sound goes: headphones (wired, USB or Bluetooth) or the speaker; each has its own curve. */
    private fun route(): String = runCatching {
        val phones = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                (Build.VERSION.SDK_INT >= 31 && it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if (phones) "headphones" else "speaker"
    }.getOrDefault("speaker")

    /** Moves band [band] to [level] (millibels): the curve of the user takes over from the preset, and it is kept for this kind of output. */
    fun setBand(band: Int, level: Int) {
        val eq = equalizer ?: return
        val old = state.eqBands.getOrNull(band) ?: return
        runCatching {
            takeCustom(eq)
            eq.setBandLevel(band.toShort(), level.coerceIn(old.min, old.max).toShort())
            state.eqBands = readBands(eq)
            saveCurve()
        }
    }

    /** The strength of the bass boost, 0..1000. */
    fun setBass(strength: Int) {
        val boost = bassBoost ?: return
        runCatching {
            equalizer?.let { takeCustom(it) }
            boost.enabled = true
            boost.setStrength(strength.coerceIn(0, 1000).toShort())
            state.bass = boost.roundedStrength.toInt()
            saveCurve()
        }
    }

    /** The curve of the user plays (on), or the preset does (off). */
    fun useCustomEq(on: Boolean) {
        prefs.eqCustom = on
        player?.takeIf { prepared }?.let { setupEqualizer(it) } ?: run { state.eqCustom = on }
        publish()
    }

    /** All bands flat and no bass. */
    fun resetCustomEq() {
        val eq = equalizer ?: return
        runCatching {
            takeCustom(eq)
            state.eqBands.indices.forEach { eq.setBandLevel(it.toShort(), 0) }
            bassBoost?.let { it.setStrength(0); state.bass = 0 }
            state.eqBands = readBands(eq)
            saveCurve()
        }
    }

    private fun takeCustom(eq: Equalizer) {
        if (state.eqCustom) return
        prefs.eqCustom = true
        state.eqCustom = true
        eq.setEnabled(true)
        bassBoost?.enabled = true
    }

    private fun saveCurve() = prefs.saveEqProfile(route(), EqProfile(state.eqBands.map { it.level }, state.bass.coerceAtLeast(0)))

    /** Applies preset [preset] of the equalizer of the platform, -1 turns it off. */
    fun setEqualizer(preset: Int) {
        val eq = equalizer ?: return
        runCatching {
            if (state.eqCustom) { prefs.eqCustom = false; state.eqCustom = false; bassBoost?.enabled = false }
            if (preset in state.equalizerNames.indices) { eq.setEnabled(true); eq.usePreset(preset.toShort()) } else eq.setEnabled(false)
            state.equalizerPreset = preset
            prefs.equalizer = preset
            state.eqBands = readBands(eq)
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
        runCatching { loudness?.release() }
        loudness = null
        runCatching { nightFx?.release() }
        nightFx = null
        runCatching { bassBoost?.release() }
        bassBoost = null
        dropNext()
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
        if (resumePoint(at, state.duration, item.video || state.book) > 0) book.put(item.uri, at) else book.forget(item.uri)
        prefs.saveResume(book)
        prefs.saveQueuePlace(queue.index - savedOffset, at, queue.shuffle)
        if (pendingListen > 0) { prefs.addListening(ListenTime.today(), pendingListen); pendingListen = 0 }
        markWatched(item, at)
    }

    /** A video taken to 95% or more is kept as watched (the Music hub shows it). */
    private fun markWatched(item: PlayItem, at: Long) {
        if (!item.video || !isWatched(at, state.duration) || item.uri in watched) return
        watched.add(item.uri)
        prefs.saveWatched(watched)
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
            countListening()
            val crossfade = prefs.crossfade * 1000L
            if (crossfade > 0 && !fading && nextReady && state.duration > 0 && state.sleepAt == 0L && state.duration - state.position in 1..crossfade) {
                startFade((state.duration - state.position).coerceAtMost(state.duration / 2))
            }
            val left = state.sleepAt - SystemClock.elapsedRealtime()
            if (state.sleepAt > 0) {
                if (left <= 0) { clearSleep(p); pause(); return }
                if (left < FADE_MS) (left.toFloat() / FADE_MS * baseVolume).let { v -> runCatching { p.setVolume(v, v) } }
            }
            if (++ticks % SAVE_EVERY == 0) saveProgress()
            main.postDelayed(this, TICK_MS)
        }
    }

    /** A song heard for half of it (or half a minute) is counted, and the time of music of the day grows; only while the history is on. */
    private fun countListening() {
        val item = state.item?.takeUnless { it.video } ?: return
        if (prefs.history) pendingListen += TICK_MS
        if (!counted && state.position >= countsAfter(state.duration)) {
            counted = true
            val now = System.currentTimeMillis()
            if (prefs.history) prefs.saveCounts(prefs.counts().bumped(entryKey(item), now))
            // Does nothing unless the user turned scrobbling on (options of Music).
            Scrobbler.heard(app, item, state.duration, now - state.position)
        }
    }

    private fun startTicker() { main.removeCallbacks(tick); main.postDelayed(tick, TICK_MS) }

    private fun stopTicker() { main.removeCallbacks(tick) }

    // ---- sound focus and the headphones

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { pause(); abandonFocus() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (state.playing) { abortFade(); resumeOnFocus = true; player?.takeIf { prepared }?.pause(); state.playing = false; stopTicker(); publish() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> runCatching { player?.setVolume(DUCK, DUCK) }
            AudioManager.AUDIOFOCUS_GAIN -> {
                applyVolume()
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

    @android.annotation.SuppressLint("MissingOnPlayFromSearch") // shortcut: no voice search, the minimal session; see MusicBrowserService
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
            !item.video && item.mediaId != 0L -> MusicCovers.load(app, Track(item.mediaId, item.title, albumId = item.albumId), ART_PX) ?: coverBeside(item)
            item.video && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> app.contentResolver.loadThumbnail(uri, Size(ART_PX, ART_PX * 9 / 16), null)
            !item.video -> MediaMetadataRetriever().let { r ->
                try {
                    r.setDataSource(app, uri)
                    r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: coverBeside(item)
                } finally { r.release() }
            }
            else -> null
        }
    }.getOrNull()

    /** A song with no picture of its own takes the cover.jpg or folder.jpg of its folder (a picked folder, or a file path the launcher can read). */
    private fun coverBeside(item: PlayItem): Bitmap? = runCatching {
        val uri = Uri.parse(item.uri)
        if ("tree" in uri.pathSegments) {
            Beside.covers(DocumentsContract.getDocumentId(uri)).firstNotNullOfOrNull { id ->
                val doc = DocumentsContract.buildDocumentUriUsingTree(uri, id)
                decodeSampled { app.contentResolver.openInputStream(doc) }
            }
        } else {
            VideoProbe.localPath(app, uri)?.let(::File)?.parentFile?.let { dir ->
                Beside.COVERS.map { File(dir, it) }.firstOrNull { it.isFile }?.let { f -> decodeSampled { f.inputStream() } }
            }
        }
    }.getOrNull()

    /** A picture read at most about [ART_PX] * 2 pixels wide, so that a scan of two thousand pixels does not fill the memory. */
    private fun decodeSampled(open: () -> java.io.InputStream?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > ART_PX * 2) sample *= 2
        return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }

    /** The synchronised text of a song: the `.lrc` file with the name of the song, in its folder (a picked folder, or a file path the launcher can read). */
    private fun findLyrics(item: PlayItem): List<LrcLine> = runCatching {
        val uri = Uri.parse(item.uri)
        val bytes = if ("tree" in uri.pathSegments) {
            val id = Beside.withExtension(DocumentsContract.getDocumentId(uri), "lrc") ?: return emptyList()
            app.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(uri, id))?.use { readUpTo(it, Lrc.MAX_BYTES) }
        } else {
            val path = VideoProbe.localPath(app, uri) ?: return emptyList()
            File(path.substringBeforeLast('.') + ".lrc").takeIf { it.isFile }?.inputStream()?.use { readUpTo(it, Lrc.MAX_BYTES) }
        }
        bytes?.let { Lrc.parse(decode(it)) }.orEmpty()
    }.getOrDefault(emptyList())

    private fun readUpTo(stream: java.io.InputStream, max: Int): ByteArray {
        val buffer = ByteArray(max)
        var n = 0
        while (n < max) { val r = stream.read(buffer, n, max - n); if (r <= 0) break; n += r }
        return buffer.copyOf(n)
    }

    /** What the tags of the song say about its volume, in dB (see [ReplayGain]). */
    private fun readGain(item: PlayItem): Float? = runCatching { app.contentResolver.openInputStream(Uri.parse(item.uri))?.use(ReplayGain::read) }.getOrNull()

    /** The subtitle files next to a video of the phone that go with its name (it has to be a file the launcher can read). */
    private fun findSubtitles(item: PlayItem): List<TrackChoice> = runCatching {
        val path = VideoProbe.localPath(app, Uri.parse(item.uri)) ?: return emptyList()
        val file = java.io.File(path)
        val names = file.parentFile?.list()?.toList().orEmpty()
        Subtitles.matching(file.name, names).take(MAX_SUBTITLE_FILES).mapNotNull { name ->
            val text = java.io.File(file.parentFile, name).takeIf { it.canRead() && it.length() <= MAX_SUBTITLE_BYTES }?.readBytes()?.let(::decode)
            Subtitles.parse(text.orEmpty()).takeIf { it.isNotEmpty() }?.let { TrackChoice(-1, name, it, subtitleLang(name)) }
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
    private const val FADE_STEP_MS = 100L
    private const val DUCK = 0.2f
    private const val HOLD_SPEED = 2f
    private const val FAILURES_MAX = 5
    private const val QUEUE_WINDOW = 300
    private const val ART_PX = 512
    private const val MAX_SUBTITLE_FILES = 4
    private const val MAX_SUBTITLE_BYTES = 2L * 1024 * 1024
}
