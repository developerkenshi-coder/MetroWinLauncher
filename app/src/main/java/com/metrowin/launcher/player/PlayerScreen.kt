package com.metrowin.launcher.player

import androidx.compose.foundation.layout.fillMaxHeight
import com.metrowin.launcher.ui.tablet.tabletWide
import android.content.Intent
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.onClick
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.components.navigationBarsPaddingWithButtons
import com.metrowin.launcher.ui.start.Transport
import com.metrowin.launcher.ui.start.TransportButton
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the screen asks of the activity (the window, the orientation, the picker of files). */
class PlayerHooks(
    val prefs: PlayerPrefs,
    val inPip: Boolean,
    val orientation: Int,
    val close: () -> Unit,
    val pip: () -> Unit,
    val cycleOrientation: () -> Int,
    val brightness: () -> Float,
    val setBrightness: (Float) -> Unit,
    val pickSubtitle: () -> Unit,
    /** Goes up each time the key for the picture format is pressed. */
    val aspectSignal: Int = 0,
)

private enum class Panel { Audio, Subtitles, SubOptions, Sleep, Equalizer, Speed, Queue, Options, More, Info, Bookmarks, Boost, Chapters }

private val INK = Color.White
private val FAINT = Color.White.copy(alpha = 0.7f)

/** The seconds the controls stay up while a video plays. */
private const val CONTROLS_MS = 4_000L

/** How long a finger stays on the picture before it means "faster". */
private const val HOLD_MS = 450L

/**
 * The player: the video (or the cover of the song, when the item has no picture) on black, a layer of touch that seeks, sets the brightness and
 * the volume and skips with a double tap, and the controls over it (title, transport, bar of the position and the Metro application bar).
 */
@Composable
internal fun PlayerScreen(hooks: PlayerHooks) {
    val state = PlayerEngine.state
    val prefs = hooks.prefs
    val context = LocalContext.current
    val item = state.item
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var hud by remember { mutableStateOf<String?>(null) }
    var hudAt by remember { mutableLongStateOf(0L) }
    var touched by remember { mutableIntStateOf(0) }
    var aspect by remember { mutableStateOf(prefs.aspect) }
    var gestures by remember { mutableStateOf(prefs.gestures) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val unlockShown = remember { mutableStateOf(false) }
    val look = remember { SubLook(prefs) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    // The queue ended (or the player was stopped from the notification): the screen has nothing left to show, so it closes.
    var hadItem by remember { mutableStateOf(false) }
    LaunchedEffect(item == null) { if (item != null) hadItem = true else if (hadItem) hooks.close() }

    fun say(text: String) { hud = text; hudAt = SystemClock.elapsedRealtime() }
    fun touch() { touched++ }
    fun cycleAspect() { aspect = AspectMode.entries[(aspect.ordinal + 1) % AspectMode.entries.size]; prefs.aspect = aspect; say(context.getString(aspectName(aspect))) }
    // A new format or a new video starts without zoom.
    LaunchedEffect(aspect, item?.uri) { zoom = 1f; pan = Offset.Zero }
    // The lock of the touch is for one video: the next one starts unlocked.
    LaunchedEffect(item?.uri) { locked = false }
    // The key for the picture format of a keyboard (the first value is the start, not a press).
    LaunchedEffect(hooks.aspectSignal) { if (hooks.aspectSignal > 0) cycleAspect() }

    // The position of the item, worked out again four times a second from what the engine last read.
    var position by remember { mutableLongStateOf(PlayerEngine.positionNow()) }
    LaunchedEffect(Unit) { while (true) { position = PlayerEngine.positionNow(); delay(250) } }
    // The note of a gesture goes away on its own.
    LaunchedEffect(hudAt) { if (hud != null) { delay(900); if (SystemClock.elapsedRealtime() - hudAt >= 850) hud = null } }
    // The controls leave after a few seconds while a video plays and nothing is open.
    LaunchedEffect(controls, state.playing, panel, touched, drag) {
        if (controls && state.playing && panel == null && drag == null && item?.video == true) { delay(CONTROLS_MS); controls = false }
    }
    LaunchedEffect(unlockShown.value, touched) { if (unlockShown.value) { delay(2_500); unlockShown.value = false } }
    BackHandler(panel != null || locked) { if (panel != null) panel = null else unlockShown.value = true }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        val boxW = with(LocalDensity.current) { maxWidth.roundToPx() }
        val boxH = with(LocalDensity.current) { maxHeight.roundToPx() }
        if (item?.video == true) {
            val (w, h) = fitSize(aspect, state.videoWidth, state.videoHeight, boxW, boxH)
            Video(Modifier.align(Alignment.Center).size(with(LocalDensity.current) { w.toDp() }, with(LocalDensity.current) { h.toDp() }).graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y })
        } else if (item != null) SoundOnly(item, state.art, boxW > boxH)

        // The touch layer: one tap shows or hides the controls, two taps skip or pause, a drag seeks (along), or sets brightness and volume (up and down).
        val toggleControls = stringResource(R.string.a11y_toggle_controls)
        Box(
            // A screen reader cannot tap the picture: it gets the same tap as an action, so the hidden controls can be brought back.
            Modifier.fillMaxSize().semantics { onClick(label = toggleControls) { if (locked) { unlockShown.value = true } else { controls = !controls }; touch(); true } }
                .pointerInput(locked, gestures, prefs.skipSeconds) {
                    detectTapGestures(
                        // A finger held on the picture of a playing video: twice the speed until it lifts (a long touch does nothing else, so no tap follows it).
                        onPress = {
                            if (!locked && gestures && PlayerEngine.state.item?.video == true && PlayerEngine.state.playing) {
                                if (withTimeoutOrNull(HOLD_MS) { tryAwaitRelease() } == null) {
                                    PlayerEngine.holdSpeed(true); say(speedLabel(2f))
                                    tryAwaitRelease()
                                    PlayerEngine.holdSpeed(false)
                                }
                            }
                        },
                        onLongPress = { },
                        onTap = { if (locked) { unlockShown.value = true; touch() } else { controls = !controls; touch() } },
                        onDoubleTap = { at ->
                            val direction = if (gestures) doubleTapDirection(at.x, size.width.toFloat()) else 0
                            if (locked) Unit
                            else if (direction == 0) PlayerEngine.toggle()
                            else { PlayerEngine.skipBy(direction * prefs.skipSeconds * 1000L); say(if (direction < 0) "−${prefs.skipSeconds} s" else "+${prefs.skipSeconds} s") }
                        },
                    )
                }
                .pointerInput(locked, gestures) {
                    if (locked || !gestures) return@pointerInput
                    var total = Offset.Zero
                    var mode = 0
                    var startX = 0f
                    var startPosition = 0L
                    var startLevel = 0f
                    var target = 0L
                    val slop = 24.dp.toPx()
                    detectDragGestures(
                        onDragStart = { at -> total = Offset.Zero; mode = 0; startX = at.x },
                        onDragEnd = { if (mode == 1) PlayerEngine.seekTo(target); mode = 0; drag = null; hudAt = SystemClock.elapsedRealtime() },
                        onDragCancel = { mode = 0; drag = null },
                    ) { change, amount ->
                        change.consume()
                        total += amount
                        if (mode == 0 && (abs(total.x) > slop || abs(total.y) > slop)) {
                            mode = if (abs(total.x) > abs(total.y)) 1 else if (startX < size.width / 2f) 2 else 3
                            startPosition = PlayerEngine.positionNow()
                            startLevel = if (mode == 2) hooks.brightness() else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        }
                        when (mode) {
                            1 -> { target = dragSeekTarget(startPosition, total.x, size.width.toFloat(), state.duration); drag = if (state.duration > 0) target.toFloat() / state.duration else null; say("${clock(target)} / ${clock(state.duration)}") }
                            2 -> { val level = dragLevel(startLevel, total.y, size.height.toFloat()); hooks.setBrightness(level); say(context.getString(R.string.pl_brightness, (level * 100).roundToInt())) }
                            3 -> {
                                val level = dragLevel(startLevel, total.y, size.height.toFloat())
                                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0)
                                say(context.getString(R.string.pl_volume, (level * 100).roundToInt()))
                            }
                        }
                    }
                }
                // Two fingers: magnify and move the picture; two fingers tapped twice quickly bring it back. One finger is left to the gestures above.
                .pointerInput(locked, gestures, item?.video) {
                    if (locked || !gestures || item?.video != true) return@pointerInput
                    var lastTwoFingerTap = 0L
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var multi = false
                        var moved = false
                        var begin = 0L
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                if (!multi) { multi = true; begin = SystemClock.uptimeMillis() }
                                val z = event.calculateZoom()
                                val d = event.calculatePan()
                                if (abs(z - 1f) > 0.01f || d.getDistance() > 8f) moved = true
                                zoom = clampZoom(zoom * z)
                                pan = Offset(clampPan(pan.x + d.x, zoom, size.width.toFloat()), clampPan(pan.y + d.y, zoom, size.height.toFloat()))
                                if (moved) { event.changes.forEach { it.consume() }; say(zoomLabel(zoom)) }
                            }
                        } while (event.changes.any { it.pressed })
                        val now = SystemClock.uptimeMillis()
                        if (multi && !moved && now - begin < 250L) {
                            if (now - lastTwoFingerTap < 450L) { zoom = 1f; pan = Offset.Zero; lastTwoFingerTap = 0L } else lastTwoFingerTap = now
                        }
                    }
                },
        )

        if (state.failed) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Message(if (state.failedCodec.isNotEmpty()) stringResource(R.string.pl_error_codec, state.failedCodec) else stringResource(R.string.pl_error), Modifier)
                if (item != null && state.failedCodec.isNotEmpty()) MetroButton(stringResource(R.string.pl_open_with), Modifier.testTag("player:open-with")) {
                    val view = Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(item.uri), if (item.video) "video/*" else "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val chooser = Intent.createChooser(view, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(context, PlayerActivity::class.java)))
                    runCatching { context.startActivity(chooser) }
                }
            }
        }
        else if (state.loading) Message("…", Modifier.align(Alignment.Center))

        // The subtitle: the lines of the file, or the ones of the track inside the video.
        val line = state.subtitles.getOrNull(state.subtitleSelected)?.cues?.let { Subtitles.at(it, position + state.subDelay)?.text } ?: state.embeddedText.takeIf { state.subtitleSelected >= 0 && it.isNotBlank() }
        if (line != null && !hooks.inPip) {
            SubtitleText(line, look, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls && !locked) 150.dp else 32.dp, start = 24.dp, end = 24.dp).testTag("player:subtitle"))
        }
        hud?.let { Box(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("player:hud")) { MetroText(it, size = 22.sp, color = INK, tabular = true) } }

        if (hooks.inPip) return@BoxWithConstraints

        if (locked) {
            if (unlockShown.value) Box(
                Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.6f)).metroPress(
                    // A touch in a pocket must not unlock: only a long press does, and a short one says so.
                    onClick = { say(context.getString(R.string.pl_unlock_hint)); touch() },
                    onLongClick = { locked = false; controls = true; unlockShown.value = false },
                    longClickLabel = context.getString(R.string.pl_unlock),
                ).padding(24.dp).testTag("player:unlock")
                    .semantics { contentDescription = context.getString(R.string.pl_unlock) },
            ) { LockIcon(INK, open = true) }
            return@BoxWithConstraints
        }

        if (controls) {
            val scrim = Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.3f to Color.Transparent, 0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))
            Box(Modifier.fillMaxSize().background(scrim))
            Column(Modifier.fillMaxSize().cutoutSidesPadding().navigationBarsPaddingWithButtons().padding(top = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).metroPress(onClick = hooks.close).testTag("player:back").semantics { contentDescription = context.getString(R.string.pl_back) }, contentAlignment = Alignment.Center) { MarkIcon(Mark.Back, 24.dp, color = INK) }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        MetroText(item?.title.orEmpty(), size = 22.sp, color = INK, maxLines = 1, modifier = Modifier.testTag("player:title"))
                        val sub = item?.artist?.ifBlank { item.album }.orEmpty()
                        if (sub.isNotBlank()) MetroText(sub, size = 14.sp, weight = FontWeight.Normal, color = FAINT, maxLines = 1)
                    }
                    Box(Modifier.size(48.dp).metroPress(onClick = { locked = true; controls = false }).testTag("player:lock").semantics { contentDescription = context.getString(R.string.pl_lock) }, contentAlignment = Alignment.Center) { LockIcon(INK, open = false) }
                }
                val compact = boxW > boxH
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item?.video == true && !state.playing) BarButton(stringResource(R.string.pl_frame_back), "player:frame-back", text = "-1") { PlayerEngine.stepFrame(-1); touch() }
                        TransportButton(Transport.Previous, "player:prev", INK, stringResource(R.string.np_previous), if (compact) 52.dp else 64.dp, true) { PlayerEngine.previous(); touch() }
                        TransportButton(if (state.playing) Transport.Pause else Transport.Play, "player:toggle", INK, stringResource(if (state.playing) R.string.np_pause else R.string.np_play), if (compact) 64.dp else 80.dp, true) { PlayerEngine.toggle(); touch() }
                        TransportButton(Transport.Next, "player:next", INK, stringResource(R.string.np_next), if (compact) 52.dp else 64.dp, true) { PlayerEngine.next(); touch() }
                        if (item?.video == true && !state.playing) BarButton(stringResource(R.string.pl_frame_fwd), "player:frame-fwd", text = "+1") { PlayerEngine.stepFrame(1); touch() }
                    }
                }
                SeekBar(state, position, drag, Modifier.padding(horizontal = 16.dp), { scrub = it }) { touch() }
                // One thin row of buttons under the bar (the application bar with its labels does not fit a phone on its side); the rest is under "…".
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("player:bar"), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    BarButton(stringResource(R.string.np_speed, speedLabel(state.speed)), "player:speed", text = speedLabel(state.speed)) { panel = Panel.Speed }
                    if (item?.video == true) {
                        BarButton(stringResource(R.string.pl_aspect, stringResource(aspectName(aspect))), "player:aspect", Mark.Window) { cycleAspect() }
                        BarButton(stringResource(R.string.pl_rotate, stringResource(orientationName(hooks.orientation))), "player:rotate", Mark.Refresh) { say(context.getString(orientationName(hooks.cycleOrientation()))) }
                        BarButton(stringResource(R.string.pl_pip), "player:pip", Mark.Open) { hooks.pip() }
                    }
                    BarButton(stringResource(R.string.pl_queue), "player:queue-button", Mark.Menu) { panel = Panel.Queue }
                    BarButton(stringResource(R.string.pl_more), "player:more", Mark.Gear) { panel = Panel.More }
                }
            }
        }

        if (controls && !locked && scrub != null && prefs.seekPreview && item?.video == true) SeekPreview(item.uri, scrub ?: 0f, state.duration, Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp))
        when (panel) {
            Panel.SubOptions -> SubtitleOptionsPanel(look, state.subDelay, { PlayerEngine.setSubtitleDelay(it) }, { panel = null })
            Panel.Chapters -> Choices(
                stringResource(R.string.pl_chapters),
                state.chapters.mapIndexed { i, c -> clock(c.startMs) + "  " + c.title.ifBlank { context.getString(R.string.pl_chapter_n, i + 1) } },
                Chapters.indexAt(state.chapters, position), { panel = null },
            ) { PlayerEngine.seekTo(state.chapters[it].startMs); panel = null }
            Panel.Info -> item?.let { InfoPanel(it) { panel = null } }
            Panel.Bookmarks -> BookmarksPanel(state.bookmarks, { PlayerEngine.seekTo(it) }, { PlayerEngine.addBookmark(it) }, { PlayerEngine.removeBookmark(it) }, { panel = null })
            Panel.Boost -> Choices(
                stringResource(R.string.pl_boost_title) + "\n" + stringResource(R.string.pl_boost_warn), PlayerPrefs.BOOST_STEPS.map { if (it == 0) context.getString(R.string.pl_off) else "+$it dB" },
                PlayerPrefs.BOOST_STEPS.indexOf(state.boost), { panel = null },
            ) { PlayerEngine.setBoost(PlayerPrefs.BOOST_STEPS[it]); panel = null }
            Panel.Audio -> Choices(stringResource(R.string.pl_audio), state.audioTracks.map { it.label }, state.audioTracks.indexOfFirst { it.index == state.audioSelected }, { panel = null }) { PlayerEngine.selectAudio(state.audioTracks[it].index); panel = null }
            Panel.Subtitles -> {
                val off = stringResource(R.string.pl_subs_off)
                Choices(
                    stringResource(R.string.pl_subtitles), listOf(off) + state.subtitles.map { it.label }, state.subtitleSelected + 1, { panel = null },
                    extra = stringResource(R.string.pl_subs_add) to { panel = null; hooks.pickSubtitle() },
                ) { PlayerEngine.selectSubtitle(it - 1); panel = null }
            }
            Panel.Sleep -> {
                val minutes = SLEEP_STEPS
                val names = minutes.map { if (it == 0) context.getString(R.string.np_sleep_off) else context.getString(R.string.np_sleep, "$it min") } + listOf(context.getString(R.string.pl_sleep_end_item), context.getString(R.string.pl_sleep_end_queue))
                val chosen = when { state.sleepEnd == SLEEP_END_ITEM -> minutes.size; state.sleepEnd == SLEEP_END_QUEUE -> minutes.size + 1; state.sleepAt == 0L -> 0; else -> -1 }
                Choices(stringResource(R.string.pl_sleep_title), names, chosen, { panel = null }) {
                    when { it < minutes.size -> { PlayerEngine.sleepAtEnd(0); PlayerEngine.sleepIn(minutes[it]) }; it == minutes.size -> PlayerEngine.sleepAtEnd(SLEEP_END_ITEM); else -> PlayerEngine.sleepAtEnd(SLEEP_END_QUEUE) }
                    panel = null
                }
            }
            Panel.Equalizer -> Choices(stringResource(R.string.pl_equalizer_title), listOf(stringResource(R.string.pl_off)) + state.equalizerNames, state.equalizerPreset + 1, { panel = null }) { PlayerEngine.setEqualizer(it - 1); panel = null }
            Panel.Speed -> Choices(stringResource(R.string.np_speed, "").trim(), SPEED_STEPS.map { speedLabel(it) }, SPEED_STEPS.indexOfFirst { abs(it - state.speed) < 0.01f }, { panel = null }) { PlayerEngine.setSpeed(SPEED_STEPS[it]); panel = null }
            Panel.Queue -> QueuePanel(state, { panel = null })
            Panel.Options -> OptionsPanel(prefs, gestures, { gestures = it; prefs.gestures = it }, { panel = null })
            Panel.More -> {
                val ab = state.loop
                val sleepText = if (state.sleepEnd == SLEEP_END_ITEM) context.getString(R.string.pl_sleep_end_item) else if (state.sleepEnd == SLEEP_END_QUEUE) context.getString(R.string.pl_sleep_end_queue) else if (state.sleepAt > 0) context.getString(R.string.np_sleep, "${(state.sleepAt - SystemClock.elapsedRealtime()) / 60_000 + 1} min") else context.getString(R.string.np_sleep_off)
                val entries = buildList<Pair<String, () -> Unit>> {
                    if (state.audioTracks.size > 1) add(context.getString(R.string.pl_audio) to { panel = Panel.Audio })
                    if (item?.video == true) add(context.getString(R.string.pl_subtitles) to { panel = Panel.Subtitles })
                    if (item?.video == true) add(context.getString(R.string.pl_sub_options) to { panel = Panel.SubOptions })
                    if (state.chapters.isNotEmpty()) add(context.getString(R.string.pl_chapters) to { panel = Panel.Chapters })
                    if (item?.video == true || state.book) add(context.getString(R.string.pl_bookmarks) to { panel = Panel.Bookmarks })
                    if (item?.video == true) add(context.getString(R.string.pl_snapshot) to { panel = null; PlayerEngine.snapshot(context) { ok -> say(context.getString(if (ok) R.string.pl_snapshot_ok else R.string.pl_snapshot_fail)) } })
                    if (item?.video == true) add(context.getString(R.string.pl_info) to { panel = Panel.Info })
                    add(context.getString(R.string.pl_night, context.getString(if (state.night) R.string.pl_on else R.string.pl_off)) to { PlayerEngine.setNight(!state.night); panel = null })
                    add(context.getString(R.string.pl_boost, if (state.boost == 0) context.getString(R.string.pl_off) else "+${state.boost} dB") to { panel = Panel.Boost })
                    add(context.getString(if (ab.a < 0) R.string.pl_ab_a else if (ab.b < 0) R.string.pl_ab_b else R.string.pl_ab_clear) to { PlayerEngine.tapLoop(); panel = null })
                    add(sleepText to { panel = Panel.Sleep })
                    if (state.equalizerNames.isNotEmpty()) add(context.getString(R.string.pl_equalizer, state.equalizerNames.getOrNull(state.equalizerPreset) ?: context.getString(R.string.pl_off)) to { panel = Panel.Equalizer })
                    add(context.getString(when (state.repeat) { Repeat.Off -> R.string.pl_repeat_off; Repeat.All -> R.string.pl_repeat_all; Repeat.One -> R.string.pl_repeat_one }) to { PlayerEngine.cycleRepeat(); panel = null })
                    add(context.getString(if (state.shuffle) R.string.pl_shuffle_on else R.string.pl_shuffle_off) to { PlayerEngine.toggleShuffle(); panel = null })
                    add(context.getString(R.string.cast_to_tv) to { panel = null; CastLink.open(context) })
                    add(context.getString(R.string.np_options) to { panel = Panel.Options })
                }
                Choices(stringResource(R.string.pl_more), entries.map { it.first }, -1, { panel = null }) { entries[it].second() }
            }
            null -> {}
        }
    }
}

private val SLEEP_STEPS = listOf(0, 15, 30, 60, 90)

private fun aspectName(mode: AspectMode) = when (mode) {
    AspectMode.Fit -> R.string.pl_aspect_fit; AspectMode.Fill -> R.string.pl_aspect_fill; AspectMode.Stretch -> R.string.pl_aspect_stretch
    AspectMode.Wide -> R.string.pl_aspect_wide; AspectMode.Classic -> R.string.pl_aspect_classic
}

private fun orientationName(value: Int) = when (value) {
    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> R.string.pl_or_landscape
    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> R.string.pl_or_portrait
    ActivityInfo.SCREEN_ORIENTATION_LOCKED -> R.string.pl_or_locked
    else -> R.string.pl_or_auto
}

/** The picture: a surface that the engine draws on while it is on screen. */
@Composable
private fun Video(modifier: Modifier) {
    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) = PlayerEngine.attach(h)
                    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                    override fun surfaceDestroyed(h: SurfaceHolder) = PlayerEngine.detach(h)
                })
            }
        },
        modifier = modifier.testTag("player:video"),
    )
}

/** A song in the video player: its cover, if it has one, and the name, on black. */
@Composable
private fun SoundOnly(item: PlayItem, art: android.graphics.Bitmap?, compact: Boolean) {
    // At the top, clear of the buttons in the middle of the page.
    Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = if (compact) 16.dp else 88.dp), verticalArrangement = Arrangement.Top, horizontalAlignment = Alignment.CenterHorizontally) {
        if (art != null && !compact) Image(art.asImageBitmap(), null, Modifier.size(160.dp), contentScale = ContentScale.Crop)
        MetroText(item.title, size = 28.sp, color = INK, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun Message(text: String, modifier: Modifier) {
    MetroText(text, modifier.background(Color.Black.copy(alpha = 0.6f)).padding(16.dp).testTag("player:message"), size = 22.sp, color = INK, textAlign = TextAlign.Center)
}

/** The bar of the position, like the slider of Windows Phone (a block on a thin track): a touch or a drag seeks; A and B of the loop are marked on it. */
@Composable
private fun SeekBar(state: PlayerState, position: Long, drag: Float?, modifier: Modifier, onScrub: (Float?) -> Unit, onTouch: () -> Unit) {
    val duration = state.duration
    val accent = LocalAccent.current
    var local by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(local) { onScrub(local) }
    val fraction = local ?: drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shown = if (duration > 0) (duration * fraction).toLong() else position
    val label = stringResource(R.string.np_position)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MetroText(clock(shown), size = 15.sp, weight = FontWeight.Normal, color = FAINT, tabular = true)
        Box(
            Modifier.weight(1f).padding(horizontal = 12.dp).height(48.dp).testTag("player:seek").semantics {
                    contentDescription = label; stateDescription = "${clock(shown)} / ${clock(duration)}"
                    // The bar can be set by a screen reader (swipe up or down on it): a step is a twentieth of the length.
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f, 19)
                    setProgress { v -> if (duration > 0) { PlayerEngine.seekTo((duration * v.coerceIn(0f, 1f)).toLong()); onTouch(); true } else false }
                }
                .pointerInput(duration) { detectTapGestures { p -> if (duration > 0) { PlayerEngine.seekTo((duration * (p.x / size.width).coerceIn(0f, 1f)).toLong()); onTouch() } } }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> local = (o.x / size.width).coerceIn(0f, 1f); onTouch() },
                        onDragEnd = { local?.let { if (duration > 0) PlayerEngine.seekTo((duration * it).toLong()) }; local = null },
                        onDragCancel = { local = null },
                    ) { change, _ -> local = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val h = 9.dp.toPx()
                val y = (size.height - h) / 2
                drawRect(FAINT.copy(alpha = 0.35f), Offset(0f, y), Size(size.width, h))
                drawRect(accent, Offset(0f, y), Size(size.width * fraction, h))
                drawRect(INK, Offset((size.width - 9.dp.toPx()) * fraction, size.height / 2 - 9.dp.toPx()), Size(9.dp.toPx(), 18.dp.toPx()))
                val loop = state.loop
                if (duration > 0) listOf(loop.a, loop.b).filter { it >= 0 }.forEach { at ->
                    val x = size.width * (at.toFloat() / duration).coerceIn(0f, 1f)
                    drawLine(INK, Offset(x, y - 6.dp.toPx()), Offset(x, y + h + 6.dp.toPx()), 2.dp.toPx())
                }
                if (duration > 0) state.bookmarks.forEach { b ->
                    val x = size.width * (b.ms.toFloat() / duration).coerceIn(0f, 1f)
                    drawLine(accent, Offset(x, y + h), Offset(x, y + h + 8.dp.toPx()), 3.dp.toPx())
                }
            }
        }
        MetroText(clock(duration), size = 15.sp, weight = FontWeight.Normal, color = FAINT, tabular = true)
    }
}

/** A padlock, drawn. */
@Composable
private fun LockIcon(color: Color, open: Boolean) {
    Canvas(Modifier.size(24.dp)) {
        val s = size.width
        drawRect(color, Offset(s * 0.2f, s * 0.46f), Size(s * 0.6f, s * 0.44f))
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Square)
        drawArc(color, 180f, 180f, false, Offset(s * 0.3f, s * if (open) 0.04f else 0.12f), Size(s * 0.4f, s * 0.5f), style = stroke)
        drawLine(color, Offset(s * 0.3f, s * if (open) 0.29f else 0.37f), Offset(s * 0.3f, s * 0.46f), 2.dp.toPx())
        if (!open) drawLine(color, Offset(s * 0.7f, s * 0.37f), Offset(s * 0.7f, s * 0.46f), 2.dp.toPx())
    }
}

/** A dim page over the video with a title and a list of choices (the one now chosen in the accent); a touch outside closes it. */
@Composable
private fun Choices(
    title: String, options: List<String>, selected: Int, onClose: () -> Unit,
    extra: Pair<String, () -> Unit>? = null, onPick: (Int) -> Unit,
) {
    DialogFrame(onCancel = onClose) {
        MetroText(title, size = 22.sp, maxLines = 2)
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("player:choices"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEachIndexed { i, text ->
                MetroText(
                    text, Modifier.fillMaxWidth().metroPress(onClick = { onPick(i) }).padding(vertical = 10.dp).testTag("player:choice:$i"),
                    size = 20.sp, color = if (i == selected) LocalAccent.current else com.metrowin.launcher.ui.theme.LocalMetroColors.current.foreground, maxLines = 2,
                )
            }
            extra?.let { (text, action) -> MetroButton(text, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("player:choice:extra"), onClick = action) }
        }
    }
}

/** The queue: the items in order, the one that plays in the accent; a touch plays it, a long touch takes it out. */
@Composable
private fun QueuePanel(state: PlayerState, onClose: () -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (state.index > 2) list.scrollToItem(state.index - 2) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (tabletWide()) 0.3f else 0.92f)).pointerInput(Unit) { detectTapGestures { onClose() } }) {
        // On a wide tablet the queue is a column at the side, over its own scrim, and the picture stays in sight.
        val side = tabletWide()
        Column((if (side) Modifier.align(Alignment.CenterEnd).width(380.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.92f)) else Modifier.fillMaxSize()).cutoutSidesPadding().padding(top = 32.dp, bottom = 16.dp)) {
            // Chapters over the queue: both at the side.
            if (side && state.chapters.isNotEmpty()) Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).testTag("player:side:chapters")) {
                state.chapters.forEachIndexed { i, c ->
                    MetroText(clock(c.startMs) + "  " + c.title.ifBlank { stringResource(R.string.pl_chapter_n, i + 1) }, Modifier.fillMaxWidth().metroPress(onClick = { PlayerEngine.seekTo(c.startMs) }).padding(horizontal = 24.dp, vertical = 6.dp), size = 17.sp, color = INK, maxLines = 1)
                }
            }
            MetroText("${stringResource(R.string.pl_queue)} (${state.queue.size})", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), size = 28.sp, color = INK)
            MetroText(stringResource(R.string.pl_queue_hint), Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), size = 14.sp, weight = FontWeight.Normal, color = FAINT)
            QueueList(state, Modifier.weight(1f).testTag("player:queue"), list, onClose)
        }
    }
}

/** The rows of the queue, for the panel of the player and for the panes of a tablet. */
@Composable
internal fun QueueList(state: PlayerState, modifier: Modifier = Modifier, list: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(), onPicked: () -> Unit = {}, ink: Color = INK, faint: Color = FAINT) {
    LazyColumn(modifier, state = list) {
        itemsIndexed(state.queue, key = { i, item -> "$i:${item.uri}" }) { i, item ->
            val current = i == state.index
            Column(Modifier.fillMaxWidth().metroPress(onClick = { PlayerEngine.jump(i); onPicked() }, onLongClick = { PlayerEngine.removeFromQueue(i) }, longClickLabel = stringResource(R.string.a11y_remove_from_queue)).padding(horizontal = 24.dp, vertical = 8.dp).testTag("player:queue:$i")) {
                MetroText(item.title, size = 20.sp, color = if (current) LocalAccent.current else ink, maxLines = 1)
                val sub = listOf(item.artist, if (item.durationMs > 0) clock(item.durationMs) else "").filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) MetroText(sub, size = 14.sp, weight = FontWeight.Normal, color = faint, maxLines = 1)
            }
        }
    }
}

@Composable
private fun OptionsPanel(prefs: PlayerPrefs, gestures: Boolean, onGestures: (Boolean) -> Unit, onClose: () -> Unit) {
    var resume by remember { mutableStateOf(prefs.resume) }
    var pip by remember { mutableStateOf(prefs.autoPip) }
    var keep by remember { mutableStateOf(prefs.keepSound) }
    var history by remember { mutableStateOf(prefs.history) }
    var files by remember { mutableStateOf(prefs.filesHere) }
    var prefer by remember { mutableStateOf(prefs.preferLang) }
    var langs by remember { mutableStateOf(prefs.langs) }
    var folder by remember { mutableStateOf(prefs.folderQueue) }
    var preview by remember { mutableStateOf(prefs.seekPreview) }
    val context = LocalContext.current
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.np_options_title), size = 22.sp)
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("player:options")) {
            MetroToggle(stringResource(R.string.pl_opt_gestures), gestures, onChange = onGestures)
            MetroToggle(stringResource(R.string.pl_opt_resume), resume, onChange = { resume = it; prefs.resume = it })
            MetroToggle(stringResource(R.string.pl_opt_pip), pip, onChange = { pip = it; prefs.autoPip = it })
            MetroToggle(stringResource(R.string.pl_opt_keep_sound), keep, onChange = { keep = it; prefs.keepSound = it })
            MetroToggle(stringResource(R.string.pl_opt_history), history, onChange = { history = it; prefs.history = it; if (!it) prefs.forgetPlayed() })
            MetroToggle(stringResource(R.string.pl_opt_files_here), files, onChange = { files = it; prefs.filesHere = it })
            MetroToggle(stringResource(R.string.pl_opt_pref_lang), prefer, onChange = { prefer = it; prefs.preferLang = it })
            if (prefer) com.metrowin.launcher.ui.components.MetroTextField(langs, { langs = it; prefs.langs = it }, stringResource(R.string.pl_opt_langs_hint), Modifier.fillMaxWidth().testTag("player:langs"))
            MetroToggle(stringResource(R.string.pl_opt_folder_queue), folder, onChange = { folder = it; prefs.folderQueue = it })
            MetroToggle(stringResource(R.string.pl_opt_preview), preview, onChange = { preview = it; prefs.seekPreview = it })
            MetroButton(stringResource(R.string.pl_forget), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("player:forget")) { PlayerEngine.forgetEverything(context) }
        }
    }
}

/** A button of the row under the bar: a drawn mark, or a short [text] (the speed). */
@Composable
private fun BarButton(description: String, tag: String, mark: Mark? = null, text: String? = null, onClick: () -> Unit) {
    Box(Modifier.width(56.dp).height(48.dp).metroPress(onClick = onClick).testTag(tag).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        if (mark != null) MarkIcon(mark, 24.dp, color = INK) else MetroText(text.orEmpty(), size = 16.sp, color = INK, maxLines = 1)
    }
}
