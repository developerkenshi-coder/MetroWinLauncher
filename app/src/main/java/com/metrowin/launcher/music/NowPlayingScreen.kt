package com.metrowin.launcher.music

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import com.metrowin.launcher.ui.tablet.tabletWide
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.components.PivotPager
import com.metrowin.launcher.ui.anim.metroTween
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.LruCache
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.data.DominantColor
import com.metrowin.launcher.notifications.MediaInfo
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.DarkColors
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.pageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The cover of a song as the player gave it, whole, with the colour it is about worked out once and only when asked. */
class Cover(val bitmap: Bitmap) {
    val image: ImageBitmap by lazy { bitmap.asImageBitmap() }
    val accent: Color? by lazy {
        runCatching {
            val small = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
            val pixels = IntArray(24 * 24).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) }
            DominantColor.of(pixels)?.let(::Color)
        }.getOrNull()
    }
}

// The last covers: a player that sends the song first and the picture after (or drops the picture for a moment) does not make it flicker.
private val covers = LruCache<String, Cover>(3)

private fun coverKey(media: MediaInfo, meta: MediaMetadata?) =
    "${media.packageName}|${media.title}|${media.artist}|${meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()}"

internal fun coverOf(media: MediaInfo, meta: MediaMetadata?): Cover? {
    val key = coverKey(media, meta)
    val bitmap = runCatching {
        meta?.let { it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) }
    }.getOrNull()
    val kept = covers.get(key)
    if (bitmap == null) return kept
    return kept?.takeIf { it.bitmap === bitmap } ?: Cover(bitmap).also { covers.put(key, it) }
}

/** What the player says now, read once for each change it makes (not at every redraw); a session that has closed gives nothing instead of an error. */
internal class Snap(controller: MediaController) {
    val state: PlaybackState? = runCatching { controller.playbackState }.getOrNull()
    val meta: MediaMetadata? = runCatching { controller.metadata }.getOrNull()
    val queue = runCatching { controller.queue }.getOrNull().orEmpty()
    val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val abilities = Abilities(state?.actions ?: 0L)
    val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()

    /** Where the song is at [now] (elapsed time of the phone). Without a length it just keeps counting. */
    fun positionAt(now: Long, playing: Boolean): Long = state?.let {
        playbackPosition(it.position, it.lastPositionUpdateTime.takeIf { t -> t > 0 } ?: now, now, it.playbackSpeed, playing, duration)
    } ?: 0L
}

/** The media sessions of the phone, and a count that moves at every change any of them reports. */
private class Sessions(val list: List<MediaController>, val version: Int)

@Composable
private fun rememberSessions(): Sessions {
    val context = LocalContext.current.applicationContext
    var sessions by remember { mutableStateOf(Sessions(emptyList(), 0)) }
    // The player of the launcher has a session of its own, which needs no notification access: it is listed with the others.
    val own = com.metrowin.launcher.player.PlayerEngine.state.session
    LifecycleStartEffect(own) {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        val component = MediaSessions.component(context)
        var watched = emptyList<MediaController>()
        fun bump() { sessions = Sessions(watched, sessions.version + 1) }
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = bump()
            override fun onMetadataChanged(metadata: MediaMetadata?) = bump()
            override fun onQueueChanged(queue: MutableList<android.media.session.MediaSession.QueueItem>?) = bump()
            override fun onSessionDestroyed() = bump()
        }
        fun watch(list: List<MediaController>?) {
            watched.forEach { runCatching { it.unregisterCallback(callback) } }
            val mine = com.metrowin.launcher.player.PlayerEngine.controller()
            watched = (list.orEmpty().filter { mine == null || it.sessionToken != mine.sessionToken } + listOfNotNull(mine)).onEach { runCatching { it.registerCallback(callback) } }
            bump()
        }
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { watch(it) }
        runCatching { manager?.addOnActiveSessionsChangedListener(listener, component) }
        watch(runCatching { manager?.getActiveSessions(component) }.getOrNull())
        onStopOrDispose {
            runCatching { manager?.removeOnActiveSessionsChangedListener(listener) }
            watched.forEach { runCatching { it.unregisterCallback(callback) } }
            watched = emptyList()
        }
    }
    return sessions
}

private fun hasAccess(context: Context) = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun openSource(context: Context, media: MediaInfo) {
    val opened = runCatching { media.controller.sessionActivity?.send() }.map { it != null }.getOrDefault(false)
    if (!opened) runCatching { context.packageManager.getLaunchIntentForPackage(media.packageName)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** The colours of the page: the cover's own colours go over the whole page, so the text is the light one there. */
internal class Look(
    val ink: Color,
    val faint: Color,
    val accent: Color,
    val pageCover: Boolean,
    val wide: Boolean,
    val maxW: Dp,
    val maxH: Dp,
    val opts: NpOptions,
    /** Car mode: asked for, or the sound goes to the device of the car. */
    val car: Boolean,
)

/** What the page knows of the song that plays, shared by its tabs. */
internal class Now(
    val media: MediaInfo,
    val snap: Snap,
    val cover: Cover?,
    val words: Words,
    val own: Boolean,
    /** The key of the song for what is remembered about its words. */
    val songKey: String,
)

internal enum class NpTab(val title: Int) {
    Song(R.string.np2_tab_song), Queue(R.string.np2_tab_queue), Lyrics(R.string.np2_tab_lyrics), History(R.string.np2_tab_history)
}

/** A value that moves every [everyMs] while the page is on screen: the clock, the countdowns, the position of the song. */
@Composable
internal fun ticking(everyMs: Long, running: Boolean = true): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(everyMs, running) {
        now = SystemClock.elapsedRealtime()
        while (running) { delay(everyMs); now = SystemClock.elapsedRealtime() }
    }
    return now
}

/**
 * Now Playing: the song that plays in any app, with its cover, its controls, the queue of the player, its words and what was heard.
 * Needs the notification access, which the launcher asks for anyway; without it, or without music, it says so. The options of the
 * app (menu "…") are kept in preferences of its own.
 */
@Composable
fun NowPlayingScreen(startTab: String? = null, pip: Boolean = false) {
    val context = LocalContext.current
    val store = remember { NpStore(context) }
    var opts by remember { mutableStateOf(store.load()) }
    fun change(o: NpOptions) { opts = o; store.save(o); NpWatch.sync(context) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var sleepDialog by rememberSaveable { mutableStateOf(false) }
    var pick by rememberSaveable { mutableStateOf(store.picked) }
    DisposableEffect(Unit) { onDispose { eqOpen.value = false; bookmarksOpen.value = false } }
    LaunchedEffect(Unit) { NpWatch.sync(context) }
    val sessions = rememberSessions()
    val media = remember(sessions, pick) {
        val chosen = sessions.list.firstOrNull { it.packageName == pick }
        listOfNotNull(chosen, MediaSessions.best(sessions.list)).firstNotNullOfOrNull(MediaSessions::info)
    }
    val snap = remember(media) { media?.let { Snap(it.controller) } }
    val own = media?.packageName == context.packageName
    var access by remember { mutableStateOf(hasAccess(context)) }
    LifecycleResumeEffect(Unit) { access = hasAccess(context); onPauseOrDispose { } }

    // The cover: what the player gave, else one found on the phone, else the icon of the app.
    val given = remember(media) { media?.let { coverOf(it, snap?.meta) } }
    val artKey = media?.let { coverKey(it, snap?.meta) }
    var found by remember(artKey) { mutableStateOf<Cover?>(null) }
    LaunchedEffect(artKey, given == null, opts[NpFlag.FindArt], opts[NpFlag.AppArt]) {
        val m = media ?: return@LaunchedEffect
        if (given != null) return@LaunchedEffect
        found = withContext(Dispatchers.IO) {
            val art = if (opts[NpFlag.FindArt]) NpSystem.findArt(context, snap?.meta, m.title, m.artist) else null
            val icon = if (art == null && opts[NpFlag.AppArt]) runCatching { context.packageManager.getApplicationIcon(m.packageName).toBitmap(384, 384) }.getOrNull() else null
            (art ?: icon)?.let(::Cover)
        }
    }
    val cover = given ?: found

    // The history of the player of the launcher is written also without the notification access.
    LaunchedEffect(opts[NpFlag.History], media?.title, media?.artist, media?.playing) {
        val m = media
        if (opts[NpFlag.History] && m != null && m.playing && m.title.isNotBlank()) {
            store.saveListened(addListened(store.listened(), Listened(System.currentTimeMillis(), m.title, m.artist, m.packageName)))
        }
    }

    // The words of the song.
    val songKey = media?.let { NpWords.songKey(it.title, it.artist) }.orEmpty()
    var wordsVersion by remember { mutableStateOf(0) }
    var words by remember(songKey) { mutableStateOf(Words()) }
    val engineLines = com.metrowin.launcher.player.PlayerEngine.state.lyrics
    LaunchedEffect(songKey, opts[NpFlag.Lyrics], opts[NpFlag.OnlineLyrics], engineLines, wordsVersion) {
        val m = media
        words = if (m == null || !opts[NpFlag.Lyrics]) Words() else withContext(Dispatchers.IO) { NpWords.find(context, m.title, m.artist, own, opts[NpFlag.OnlineLyrics]) }
    }

    // The speed this app was left at.
    LaunchedEffect(media?.packageName, snap?.abilities?.speed) {
        val m = media
        if (m != null && !own && opts[NpFlag.SpeedPerApp] && snap?.abilities?.speed == true && Build.VERSION.SDK_INT >= 29) {
            store.speedOf(m.packageName)?.let { runCatching { m.controller.transportControls.setPlaybackSpeed(it) } }
        }
    }

    // "In the car": the switch, or the sound going to the chosen device.
    val device = ticking(5_000, opts.carDevice.isNotEmpty())
    val car = opts[NpFlag.Car] || (opts.carDevice.isNotEmpty() && remember(device, opts.carDevice) { opts.carDevice in NpSystem.bluetoothNames(context) })

    BackHandler(showOptions) { showOptions = false }
    val now = if (media != null && snap != null) Now(media, snap, cover, words, own, songKey) else null

    if (pip) {
        PipPage(now)
        return
    }
    WindowEffects(opts, car)

    val accent = if (opts[NpFlag.Accent]) cover?.accent ?: LocalAccent.current else LocalAccent.current
    val black = opts[NpFlag.Black]
    val pageCover = cover != null && cover === given && opts[NpFlag.CoverPage] && !showOptions && !black && !opts[NpFlag.Clock]
    // Over the cover the page is dark whatever the theme: its text, buttons and switches use the dark colours there.
    CompositionLocalProvider(LocalAccent provides accent, LocalMetroColors provides if (pageCover || black) DarkColors else LocalMetroColors.current) {
        val colors = LocalMetroColors.current
        val tint = if (!pageCover && !black && opts[NpFlag.Tint]) cover?.accent else null
        val page = when {
            black -> Modifier.background(Color.Black)
            tint != null -> Modifier.pageBackground().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.35f), Color.Transparent)))
            else -> Modifier.pageBackground()
        }
        BoxWithConstraints(Modifier.fillMaxSize().then(page)) {
            // Side by side also on an unfolded or split screen that is taller than wide but has room for two halves.
            val wide = maxWidth > maxHeight || maxWidth >= 600.dp
            if (pageCover && cover != null) Backdrop(cover, opts, wide, if (opts[NpFlag.Accent]) accent else null)
            val contrast = opts[NpFlag.Contrast]
            val look = Look(
                ink = if (pageCover) Color.White else colors.foreground,
                faint = if (contrast) (if (pageCover) Color.White else colors.foreground) else if (pageCover) Color.White.copy(alpha = 0.7f) else colors.subtle,
                accent = accent, pageCover = pageCover, wide = wide, maxW = maxWidth, maxH = maxHeight, opts = opts, car = car,
            )
            val frame = Modifier.fillMaxSize().topBarsPadding().navigationBarsPadding().cutoutSidesPadding()
            Column(if (wide) frame else frame.centeredContent()) {
                PageSwitch(
                    page = true.takeIf { showOptions }, onBack = { showOptions = false }, modifier = Modifier.weight(1f).fillMaxWidth(),
                    list = {
                        Tabs(now, look, store, access, startTab, sessions.list, { pick = it; store.picked = it }, { wordsVersion++ }, { change(it) }, { sleepDialog = true })
                    },
                    detail = { OptionsPage(opts, ::change, look) },
                )
                if (eqOpen.value) EqDialog { eqOpen.value = false }
                if (bookmarksOpen.value) {
                    val state = com.metrowin.launcher.player.PlayerEngine.state
                    com.metrowin.launcher.player.BookmarksPanel(state.bookmarks, { com.metrowin.launcher.player.PlayerEngine.seekTo(it) }, { com.metrowin.launcher.player.PlayerEngine.addBookmark(it) }, { com.metrowin.launcher.player.PlayerEngine.removeBookmark(it) }) { bookmarksOpen.value = false }
                }
                if (sleepDialog) SleepDialog(now, opts) { sleepDialog = false }
                val engine = com.metrowin.launcher.player.PlayerEngine.state
                val sleeping = NpSleep.until > 0 || NpSleep.atSongEnd || engine.sleepAt > 0 || engine.sleepEnd != 0
                AppBar(
                    buildList { if (media != null && !(own && engine.item?.video != true)) add(AppBarItem(Mark.Open, stringResource(R.string.np_open_source)) { openSource(context, media) }) },
                    Modifier.background(if (black) Color.Black else colors.background),
                    menu = buildList {
                        add(AppBarItem(Mark.Gear, stringResource(R.string.np_options)) { showOptions = !showOptions })
                        add(AppBarItem(Mark.Open, stringResource(R.string.cast_to_tv)) { com.metrowin.launcher.player.CastLink.open(context) })
                        add(AppBarItem(Mark.Moon, stringResource(if (sleeping) R.string.np2_sleep_cancel else R.string.np2_group_timer)) {
                            if (sleeping) { NpSleep.cancel(); com.metrowin.launcher.player.PlayerEngine.sleepIn(0); com.metrowin.launcher.player.PlayerEngine.sleepAtEnd(0) } else sleepDialog = true
                        })
                        if (media != null) add(AppBarItem(Mark.Stop, stringResource(R.string.np2_stop)) { runCatching { media.controller.transportControls.stop() } })
                    },
                )
            }
        }
    }
}

/** The tabs of the page: the song, the queue, the words and the history, as far as there is something to show in them. */
@Composable
private fun Tabs(
    now: Now?,
    look: Look,
    store: NpStore,
    access: Boolean,
    startTab: String?,
    players: List<MediaController>,
    onPick: (String) -> Unit,
    onWords: () -> Unit,
    onOptions: (NpOptions) -> Unit,
    onSleep: () -> Unit,
) {
    val opts = look.opts
    // On a wide tablet the words stay beside the cover instead of being a tab of their own.
    val wordsBeside = tabletWide() && !look.car && now != null && opts[NpFlag.Lyrics]
    val tabs = buildList {
        add(NpTab.Song)
        val queued = if (now?.own == true) com.metrowin.launcher.player.PlayerEngine.state.queue.size else now?.snap?.queue?.size ?: 0
        if (!look.car && queued >= 2) add(NpTab.Queue)
        if (!look.car && now != null && opts[NpFlag.Lyrics] && !wordsBeside) add(NpTab.Lyrics)
        if (!look.car && opts[NpFlag.History]) add(NpTab.History)
    }
    val left = if (wordsBeside) Look(look.ink, look.faint, look.accent, look.pageCover, look.wide, look.maxW * 0.6f, look.maxH, look.opts, look.car) else look
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.6f).fillMaxHeight()) { NowTabs(tabs, now, left, store, access, startTab, players, onPick, onWords, onOptions, onSleep) }
        if (wordsBeside && now != null) Box(Modifier.weight(0.4f).fillMaxHeight().testTag("np:words:beside")) { LyricsPage(now, look, store, onWords, onOptions) }
    }
}

@Composable
private fun NowTabs(
    tabs: List<NpTab>, now: Now?, look: Look, store: NpStore, access: Boolean, startTab: String?, players: List<MediaController>,
    onPick: (String) -> Unit, onWords: () -> Unit, onOptions: (NpOptions) -> Unit, onSleep: () -> Unit,
) {
    val opts = look.opts
    if (tabs.size == 1) {
        SongPage(now, look, store, access, players, onPick, onSleep)
        return
    }
    key(tabs) {
        val pager = rememberPagerState(initialPage = tabs.indexOfFirst { it.name.equals(startTab, ignoreCase = true) }.coerceAtLeast(0)) { tabs.size }
        Column(Modifier.fillMaxSize()) {
            PivotHeader(tabs.map { stringResource(it.title) }, pager, Modifier.padding(start = 24.dp, top = 4.dp, end = 24.dp), size = 26.sp, color = look.ink)
            PivotPager(pager, Modifier.weight(1f).fillMaxWidth()) { index ->
                when (tabs[index]) {
                    NpTab.Song -> SongPage(now, look, store, access, players, onPick, onSleep)
                    NpTab.Queue -> if (now != null) QueuePage(now, look)
                    NpTab.Lyrics -> if (now != null) LyricsPage(now, look, store, onWords, onOptions)
                    NpTab.History -> HistoryPage(now, look, store)
                }
            }
        }
    }
}

/** What the window does while the page is open: the screen kept on, the page over the lock screen, the dimming of the car mode. */
@Composable
private fun WindowEffects(opts: NpOptions, car: Boolean) {
    val view = LocalView.current
    val activity = androidx.activity.compose.LocalActivity.current
    val keep = opts[NpFlag.KeepOn] || car
    DisposableEffect(keep) {
        view.keepScreenOn = keep
        onDispose { view.keepScreenOn = false }
    }
    val overLock = opts[NpFlag.LockScreen]
    DisposableEffect(overLock) {
        if (Build.VERSION.SDK_INT >= 27) activity?.setShowWhenLocked(overLock)
        else @Suppress("DEPRECATION") if (overLock) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        onDispose { if (Build.VERSION.SDK_INT >= 27) activity?.setShowWhenLocked(false) }
    }
}

/** A minute without a touch in the car dims the screen; a touch lights it again. */
@Composable
internal fun Modifier.dimAfterAMinute(on: Boolean): Modifier {
    val activity = androidx.activity.compose.LocalActivity.current
    var touched by remember { mutableLongStateOf(0L) }
    fun light(value: Float) {
        val window = activity?.window ?: return
        window.attributes = window.attributes.apply { screenBrightness = value }
    }
    DisposableEffect(on) { onDispose { if (on) light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) } }
    LaunchedEffect(on, touched) {
        if (!on) return@LaunchedEffect
        light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        delay(60_000)
        light(0.02f)
    }
    return if (!on) this else pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touched = SystemClock.elapsedRealtime() } }
    }
}

/** The small window: the cover and the name of the song. */
@Composable
private fun PipPage(now: Now?) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        now?.cover?.let { Image(it.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.6f) }
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
            MetroText(now?.media?.title.orEmpty(), size = 14.sp, color = Color.White, maxLines = 2)
            MetroText(now?.media?.artist.orEmpty(), size = 11.sp, weight = FontWeight.Normal, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

/** The cover over the whole page, with its veil: dark toward the text, or flat where the text is beside the cover (or the contrast is asked); tinted with the cover's own colour when asked. */
@Composable
private fun Backdrop(cover: Cover, opts: NpOptions, wide: Boolean, tint: Color?) {
    val reduced = LocalReduceMotion.current
    // The cover of the next song pushes the old one out, as on Windows Phone.
    AnimatedContent(
        cover,
        transitionSpec = {
            if (reduced) EnterTransition.None togetherWith ExitTransition.None
            else (slideInHorizontally(metroTween(400, easing = Motion.Decelerate)) { it } + fadeIn(metroTween(400))) togetherWith
                (slideOutHorizontally(metroTween(400, easing = Motion.Decelerate)) { -it } + fadeOut(metroTween(400)))
        },
        label = "np:backdrop",
    ) { c ->
        Box(Modifier.fillMaxSize()) {
            Image(c.image, null, Modifier.fillMaxSize().then(if (opts[NpFlag.Blur]) Modifier.blur(28.dp) else Modifier), contentScale = ContentScale.Crop)
            val veil = when {
                opts[NpFlag.Contrast] -> SolidColor(Color.Black.copy(alpha = 0.92f))
                opts[NpFlag.Blur] || wide -> SolidColor(Color.Black.copy(alpha = 0.62f))
                else -> Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.3f to Color.Black.copy(alpha = 0.45f), 0.45f to Color.Black.copy(alpha = 0.8f), 1f to Color.Black.copy(alpha = 0.88f))
            }
            Box(Modifier.fillMaxSize().background(veil))
            if (tint != null) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.3f), Color.Transparent))))
        }
    }
}

/** Nothing plays, or the launcher cannot see it: in the second case the way to turn the access on. */
@Composable
internal fun Empty(access: Boolean, look: Look) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).testTag("np:empty"), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        NoteIcon(look.faint)
        MetroText(stringResource(if (access) R.string.np_nothing else R.string.np_access_title), size = 22.sp, color = look.faint, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = 16.dp))
        if (!access) {
            MetroText(stringResource(R.string.np_access_steps), size = 16.sp, weight = FontWeight.Normal, color = look.faint, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            MetroButton(stringResource(R.string.np_access_button), Modifier.testTag("np:access")) {
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}

/** A music note in a ring, drawn. */
@Composable
private fun NoteIcon(color: Color) {
    Canvas(Modifier.size(96.dp)) {
        val s = size.width
        drawCircle(color.copy(alpha = 0.5f), s / 2 - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
        val head = s * 0.11f
        drawCircle(color, head, Offset(s * 0.42f, s * 0.68f))
        drawLine(color, Offset(s * 0.42f + head, s * 0.68f), Offset(s * 0.42f + head, s * 0.28f), 3.dp.toPx())
        drawLine(color, Offset(s * 0.42f + head, s * 0.28f), Offset(s * 0.66f, s * 0.40f), 3.dp.toPx())
    }
}

/** The equalizer by bands is open (the Now Playing page draws it over itself). */
internal val eqOpen = mutableStateOf(false)

/** The bookmarks of the audiobook are open (drawn over the page like the equalizer). */
internal val bookmarksOpen = mutableStateOf(false)
