@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.metrowin.launcher.music

import com.metrowin.launcher.ui.anim.metroTween
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadata
import android.media.Rating
import android.media.audiofx.Visualizer
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times
import androidx.core.graphics.drawable.toBitmap
import com.metrowin.launcher.R
import com.metrowin.launcher.player.Lrc
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.player.Repeat
import com.metrowin.launcher.player.doubleTapDirection
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.start.Transport
import com.metrowin.launcher.ui.start.TransportButton
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val HOLD_STEP_MS = 5_000L
private const val UNDO_MS = 6_000L

/** The song: cover, words about it, bar, controls. In the car the whole page takes the gestures. */
@Composable
internal fun SongPage(
    now: Now?,
    look: Look,
    store: NpStore,
    access: Boolean,
    players: List<MediaController>,
    onPick: (String) -> Unit,
    onSleep: () -> Unit,
) {
    if (now == null) {
        Empty(access, look)
        return
    }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val opts = look.opts
    // Where the cover is the page, its place here is left empty (or a disc is shown there).
    val coverShown = now.cover != null && (!look.pageCover || opts[NpFlag.Disc] || opts[NpFlag.Vinyl]) && !look.car && !opts[NpFlag.Clock]
    // Which way the last skip went, for the cover that slides.
    var direction by remember { mutableStateOf(1) }
    val car = if (look.car && opts[NpFlag.CarGestures]) Modifier.carGestures(now) { direction = it } else Modifier
    val root = Modifier.fillMaxSize().then(car).dimAfterAMinute(look.car && opts[NpFlag.CarDim])
    val cover: @Composable (Dp) -> Unit = { side -> if (coverShown) CoverBlock(now, look, side, direction) { direction = it } }
    val controls: @Composable () -> Unit = { Controls(now, look, store, players, onPick, onSleep) { direction = it } }
    if (look.wide) {
        Row(root) {
            val side = (min(look.maxW.value / 2 - 32, look.maxH.value - 140) / fontScale).coerceAtLeast(96f).dp
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { cover(side) }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) { controls() }
        }
    } else {
        Column(root.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
            val room = if (look.pageCover) 0.3f else 0.38f
            val side = (min(look.maxW.value - 48, look.maxH.value * room) / fontScale).dp
            // With no cover at all there is no hole for it; with the cover as the page the room stays.
            if (!look.car && !opts[NpFlag.Clock] && (coverShown || look.pageCover)) Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(side), contentAlignment = Alignment.Center) { cover(side) }
            controls()
        }
    }
}

/** Tap: pause or go on. A swipe sideways: the song after or before. A swipe up or down: the volume. */
private fun Modifier.carGestures(now: Now, onDirection: (Int) -> Unit) = pointerInput(now.media.controller, now.media.playing) {
    detectTapGestures(onTap = { now.media.playPause() })
}.pointerInput(now.media.controller) {
    var x = 0f
    var y = 0f
    val limit = 80.dp.toPx()
    val step = 48.dp.toPx()
    var volumeAt = 0f
    detectDragGestures(onDragStart = { x = 0f; y = 0f; volumeAt = 0f }, onDragEnd = {
        if (abs(x) > abs(y) && abs(x) > limit) {
            if (x < 0) { onDirection(1); now.media.next() } else { onDirection(-1); now.media.previous() }
        }
    }) { change, delta ->
        change.consume()
        x += delta.x
        y += delta.y
        if (abs(y) > abs(x) && abs(y - volumeAt) > step) {
            val raise = if (y < volumeAt) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            volumeAt = y
            runCatching { now.media.controller.adjustVolume(raise, AudioManager.FLAG_SHOW_UI) }
        }
    }
}

/** Jumps by [ms] from where the song is now. */
private fun jumpBy(now: Now, ms: Long) {
    if (!now.snap.abilities.seek) return
    val at = now.snap.positionAt(SystemClock.elapsedRealtime(), now.media.playing) + ms
    val end = now.snap.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    runCatching { now.media.controller.transportControls.seekTo(at.coerceIn(0L, end)) }
}

/**
 * The cover, whole: a tap pauses, a double tap on a side jumps, a swipe sideways changes song, a swipe up or down the volume, a long
 * press opens it large. A disc turns while the song plays (and the motion is not reduced), as a record with its arm if asked.
 */
@Composable
private fun CoverBlock(now: Now, look: Look, side: Dp, direction: Int, onDirection: (Int) -> Unit) {
    val opts = look.opts
    val cover = now.cover ?: return
    val context = LocalContext.current
    val reduced = LocalReduceMotion.current
    var large by remember { mutableStateOf(false) }
    val disc = opts[NpFlag.Disc] || opts[NpFlag.Vinyl]
    val spin = if (disc && now.media.playing && !reduced) {
        rememberInfiniteTransition(label = "np:disc").animateFloat(0f, 360f, infiniteRepeatable(tween(12_000, easing = LinearEasing), RepeatMode.Restart), label = "np:angle")
    } else null
    val ab = now.snap.abilities
    var gestures = Modifier.pointerInput(now.media.controller, now.media.playing, opts) {
        detectTapGestures(
            onTap = { if (opts[NpFlag.TapPause]) now.media.playPause() },
            onDoubleTap = if (!opts[NpFlag.DoubleTap]) null else { at ->
                val d = doubleTapDirection(at.x, size.width.toFloat())
                if (d == 0) now.media.playPause() else jumpBy(now, d * opts.skipSeconds * 1000L)
            },
            onLongPress = { large = true },
        )
    }
    if (opts[NpFlag.Swipe]) {
        gestures = gestures.pointerInput(now.media.controller, ab.next, ab.previous) {
            var moved = 0f
            val limit = 80.dp.toPx()
            detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragCancel = { moved = 0f }, onDragEnd = {
                if (moved < -limit && ab.next) { onDirection(1); now.media.next() } else if (moved > limit && ab.previous) { onDirection(-1); now.media.previous() }
            }) { change, delta -> change.consume(); moved += delta }
        }
    }
    if (opts[NpFlag.CoverVolume]) {
        gestures = gestures.pointerInput(now.media.controller) {
            var moved = 0f
            val step = 32.dp.toPx()
            detectVerticalDragGestures(onDragStart = { moved = 0f }) { change, delta ->
                change.consume()
                moved += delta
                if (abs(moved) > step) {
                    runCatching { now.media.controller.adjustVolume(if (moved < 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
                    moved = 0f
                }
            }
        }
    }
    val art: @Composable (Cover) -> Unit = { c ->
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Image(
                c.image, stringResource(R.string.np_cover),
                Modifier.fillMaxSize().graphicsLayer { rotationZ = spin?.value ?: 0f }.clip(if (disc) CircleShape else LocalStyle.current.squareShape).testTag("np:cover"),
                contentScale = ContentScale.Crop,
            )
            if (opts[NpFlag.Vinyl]) Vinyl(look.ink)
        }
    }
    Box(gestures) {
        if (opts[NpFlag.Slide] && !reduced) {
            AnimatedContent(
                cover, label = "np:slide",
                transitionSpec = { slideInHorizontally(metroTween(300)) { it * direction } togetherWith slideOutHorizontally(metroTween(300)) { -it * direction } },
            ) { art(it) }
        } else art(cover)
    }
    if (large) {
        DialogFrame(onCancel = { large = false }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(cover.image, stringResource(R.string.np_cover), Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                var said by remember { mutableStateOf<Boolean?>(null) }
                val text = stringResource(when (said) { null -> R.string.np2_save_cover; true -> R.string.np2_saved; false -> R.string.np2_failed })
                MetroButton(text, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("np:cover:save")) {
                    if (said != true) said = NpSystem.saveCover(context, cover.bitmap, "${now.media.artist} - ${now.media.title}")
                }
            }
        }
    }
}

/** The grooves of a record and its arm, over the cover. */
@Composable
private fun Vinyl(arm: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        for (i in 4..11) drawCircle(Color.Black.copy(alpha = 0.28f), r * i / 12f, style = Stroke(1.dp.toPx()))
        drawCircle(Color.Black, r * 0.09f)
        drawCircle(Color.White, r * 0.025f)
        val pivot = Offset(size.width * 0.96f, size.height * 0.06f)
        val elbow = Offset(size.width * 0.93f, size.height * 0.45f)
        drawCircle(arm, 7.dp.toPx(), pivot)
        drawLine(arm, pivot, elbow, 4.dp.toPx())
        drawLine(arm, elbow, Offset(size.width * 0.76f, size.height * 0.68f), 4.dp.toPx())
    }
}

@Composable
private fun Controls(
    now: Now,
    look: Look,
    store: NpStore,
    players: List<MediaController>,
    onPick: (String) -> Unit,
    onSleep: () -> Unit,
    onDirection: (Int) -> Unit,
) {
    val context = LocalContext.current
    val opts = look.opts
    val media = now.media
    val ab = now.snap.abilities
    val reduced = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val centred = opts[NpFlag.Centered]
    val align = if (centred) TextAlign.Center else TextAlign.Start
    val across = Modifier.fillMaxWidth()

    Source(now, look)
    if (players.size > 1) {
        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            players.map { it.packageName }.distinct().forEach { pkg ->
                // The name of the app, for the eye and for TalkBack.
                val name = remember(pkg) { NpSystem.appLabel(context, pkg) }
                val spoken = "${stringResource(R.string.np_other_player)} $name"
                MetroText(name, size = 16.sp, color = if (pkg == media.packageName) look.accent else look.faint, maxLines = 1, modifier = Modifier.metroPress(onClick = { onPick(pkg) }).semantics { contentDescription = spoken })
            }
        }
    }
    if (opts[NpFlag.Clock]) {
        ticking(1_000)
        MetroText(DateFormat.getTimeFormat(context).format(Date()), size = 72.sp, color = look.ink, maxLines = 1, textAlign = TextAlign.Center, modifier = across.padding(top = 24.dp).testTag("np:clock"))
    }

    // Title and artist: a long press opens what can be done with them.
    var menu by remember { mutableStateOf(false) }
    val title = media.title.ifBlank { media.artist }
    val big = look.car
    val marquee = opts[NpFlag.Marquee] && !reduced
    Crossfade(Triple(title, media.title, media.artist), animationSpec = if (reduced) snap() else metroTween(300), label = "np:song") { (shownTitle, shownRaw, shownArtist) ->
        Column(across.metroPress(onClick = { menu = true }, onLongClick = { menu = true }, longClickLabel = stringResource(R.string.np2_share), maxTiltDegrees = 0f, pressedScale = 1f)) {
            val titleModifier = across.padding(top = 16.dp).testTag("np:title")
            MetroText(
                shownTitle, size = if (big) 44.sp else 34.sp, weight = if (opts[NpFlag.Contrast]) FontWeight.SemiBold else FontWeight.Light, color = look.ink,
                maxLines = if (marquee) 1 else 2, lineHeight = if (big) 50.sp else 40.sp, textAlign = align,
                minScale = if (marquee) 1f else 0.6f, modifier = if (marquee) titleModifier.basicMarquee() else titleModifier,
            )
            if (shownRaw.isNotBlank() && shownArtist.isNotBlank()) MetroText(shownArtist, size = if (big) 28.sp else 22.sp, color = look.faint, maxLines = 1, textAlign = align, modifier = across.testTag("np:artist"))
        }
    }
    if (menu) SongMenu(now) { menu = false }
    if (!look.car) Details(now, look, align)

    if (opts[NpFlag.Lyrics] && !look.car) Lines(now, look, store)
    if (opts[NpFlag.Visualizer] && now.own && !look.car) Bars(look, media.playing)

    var undo by remember(now.songKey) { mutableStateOf<Long?>(null) }
    LaunchedEffect(undo) { if (undo != null) { delay(UNDO_MS); undo = null } }
    fun seek(ms: Long) {
        if (opts[NpFlag.Undo]) undo = now.snap.positionAt(SystemClock.elapsedRealtime(), media.playing)
        runCatching { media.controller.transportControls.seekTo(ms) }
    }
    Progress(now, look, store, ::seek)
    undo?.let { back ->
        MetroButton("${stringResource(R.string.np2_undo)} · ${mmss(back)}", Modifier.testTag("np:undo")) {
            runCatching { media.controller.transportControls.seekTo(back) }
            undo = null
        }
    }

    // Held: the song winds until the finger is lifted.
    var winding by remember { mutableStateOf(0) }
    LaunchedEffect(winding) { while (winding != 0) { jumpBy(now, winding * HOLD_STEP_MS); delay(400) } }
    val hold: (Int) -> ((Boolean) -> Unit)? = { way -> if (opts[NpFlag.HoldSeek] && ab.seek) { down -> winding = if (down) way else 0 } else null }
    fun tick() { if (opts[NpFlag.Haptics]) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun previous() {
        tick()
        if (opts[NpFlag.RestartPrevious] && ab.seek && now.snap.positionAt(SystemClock.elapsedRealtime(), media.playing) > 3_000) seek(0)
        else if (ab.previous) { onDirection(-1); media.previous() }
    }
    val size = if (look.car) 96.dp else 64.dp
    val ring = LocalStyle.current.isClassic
    Row(across.padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Dimmed(ab.previous) { TransportButton(Transport.Previous, "np:prev", look.ink, stringResource(R.string.np_previous), size, ring, hold(-1)) { previous() } }
        Crossfade(media.playing, animationSpec = if (reduced) snap() else metroTween(200), label = "np:toggle") { playing ->
            TransportButton(if (playing) Transport.Pause else Transport.Play, "np:toggle", look.ink, stringResource(if (playing) R.string.np_pause else R.string.np_play), size, ring) { tick(); media.playPause() }
        }
        Dimmed(ab.next) { TransportButton(Transport.Next, "np:next", look.ink, stringResource(R.string.np_next), size, ring, hold(1)) { tick(); if (ab.next) { onDirection(1); media.next() } } }
    }
    // Podcasts and books have their jumps in any case.
    val spoken = now.own && PlayerEngine.state.book
    if ((opts[NpFlag.JumpButtons] || spoken) && ab.seek) {
        // Speech goes back a little and forward more, as the apps for it do.
        val back = if (spoken) 15 else opts.skipSeconds
        val forward = if (spoken) 30 else opts.skipSeconds
        Row(across.padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            MetroButton(stringResource(R.string.np2_back_s, back), Modifier.testTag("np:jump:back")) { tick(); jumpBy(now, -back * 1000L) }
            MetroButton(stringResource(R.string.np2_forward_s, forward), Modifier.testTag("np:jump:forward")) { tick(); jumpBy(now, forward * 1000L) }
        }
    }
    if (opts[NpFlag.Volume] || look.car) Volume(now, look)
    if (!look.car) Extras(now, look, store)
    SleepLine(look, onSleep)
    if (opts[NpFlag.UpNext] && !look.car) UpNext(now, look)
}

/** A control the player does not offer is shown faint and does nothing. */
@Composable
private fun Dimmed(enabled: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.alpha(if (enabled) 1f else 0.35f).semantics { if (!enabled) disabled() }) { content() }
}

/** The app that plays, and where the sound goes. */
@Composable
private fun Source(now: Now, look: Look) {
    val context = LocalContext.current
    val opts = look.opts
    val pkg = now.media.packageName
    val label = remember(pkg) { NpSystem.appLabel(context, pkg) }
    val icon = remember(pkg) { runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(icon, null, Modifier.padding(end = 8.dp).size(20.dp))
        if (now.media.playing) Box(Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(look.accent))
        MetroText("${stringResource(R.string.np_now).uppercase()} · $label", size = 14.sp, weight = FontWeight.SemiBold, color = look.faint, maxLines = 1)
    }
    if (!opts[NpFlag.Output]) return
    // Asked again every few seconds: headphones come and go.
    val at = ticking(5_000)
    val output = remember(at) { NpSystem.outputName(context) }
    val battery = if (opts[NpFlag.Battery]) remember(at) { NpSystem.headphoneBattery(context) } else null
    val line = listOfNotNull(output, battery?.let { stringResource(R.string.np2_battery, it) }).joinToString(" · ")
    MetroText(line, size = 13.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1, modifier = Modifier.testTag("np:output"))
}

/** Album, year, track, composer, place in the queue, format of the file: what is there of what was asked. */
@Composable
private fun Details(now: Now, look: Look, align: TextAlign) {
    val context = LocalContext.current
    val opts = look.opts
    val meta = now.snap.meta
    val engine = PlayerEngine.state
    val album = now.snap.album.takeIf { opts[NpFlag.Album] && it.isNotBlank() }
    val year = meta?.getLong(MediaMetadata.METADATA_KEY_YEAR)?.takeIf { it > 0 }?.toString()
    val number = meta?.getLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER)?.takeIf { it > 0 }
    val count = meta?.getLong(MediaMetadata.METADATA_KEY_NUM_TRACKS)?.takeIf { it > 0 }
    val composer = meta?.getString(MediaMetadata.METADATA_KEY_COMPOSER) ?: meta?.getString(MediaMetadata.METADATA_KEY_AUTHOR) ?: meta?.getString(MediaMetadata.METADATA_KEY_WRITER)
    val track = number?.let { stringResource(R.string.np2_track, if (count != null) "$it/$count" else "$it") }
    val detail = if (opts[NpFlag.Details]) listOfNotNull(year, track, composer?.takeIf { it.isNotBlank() && it != now.media.artist }) else emptyList()
    val active = now.snap.state?.activeQueueItemId ?: -1L
    val position = if (now.own) {
        if (engine.queue.size > 1) engine.index + 1 to engine.queue.size else null
    } else {
        now.snap.queue.indexOfFirst { it.queueId == active }.takeIf { it >= 0 }?.let { it + 1 to now.snap.queue.size }
    }
    val place = position?.let { stringResource(R.string.np2_position, it.first, it.second) }
    var format by remember(now.songKey) { mutableStateOf<String?>(null) }
    val uri = engine.item?.uri
    LaunchedEffect(now.songKey, uri, opts[NpFlag.Format]) {
        format = if (now.own && opts[NpFlag.Format] && uri != null) withContext(Dispatchers.IO) { formatOf(context, Uri.parse(uri)) } else null
    }
    val lines = listOfNotNull(album, detail.joinToString(" · ").takeIf { it.isNotEmpty() }, listOfNotNull(place, format).joinToString(" · ").takeIf { it.isNotEmpty() })
    lines.forEach { MetroText(it, size = 15.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1, textAlign = align, modifier = Modifier.fillMaxWidth().testTag("np:detail")) }
}

/** "FLAC · 912 kbps", from the file itself. */
private fun formatOf(context: android.content.Context, uri: Uri): String? = runCatching {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(context, uri, null)
        val f = extractor.getTrackFormat(0)
        val kind = f.getString(MediaFormat.KEY_MIME)?.substringAfter('/')?.removePrefix("x-")?.uppercase()?.replace("MPEG", "MP3")
        val rate = if (f.containsKey(MediaFormat.KEY_BIT_RATE)) f.getInteger(MediaFormat.KEY_BIT_RATE) else 0
        listOfNotNull(kind, (rate / 1000).takeIf { it > 0 }?.let { "$it kbps" }).joinToString(" · ").ifEmpty { null }
    } finally {
        extractor.release()
    }
}.getOrNull()

/** Copy, share, search: what can be done with the name of a song. */
@Composable
private fun SongMenu(now: Now, onClose: () -> Unit) {
    val context = LocalContext.current
    val song = listOf(now.media.title, now.media.artist).filter { it.isNotBlank() }.joinToString(" — ")
    DialogFrame(onCancel = onClose, title = song) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.np2_copy), Modifier.fillMaxWidth().testTag("np:menu:copy")) { NpSystem.copy(context, song); onClose() }
            MetroButton(stringResource(R.string.np2_share), Modifier.fillMaxWidth().testTag("np:menu:share")) { NpSystem.share(context, song); onClose() }
            MetroButton(stringResource(R.string.np2_search_app), Modifier.fillMaxWidth().testTag("np:menu:app")) { NpSystem.searchInApp(context, now.media.packageName, song); onClose() }
            MetroButton(stringResource(R.string.np2_search_web), Modifier.fillMaxWidth().testTag("np:menu:web")) { NpSystem.searchWeb(context, song); onClose() }
        }
    }
}

/** The line that is sung now, with the one before and the one after in faint. */
@Composable
private fun Lines(now: Now, look: Look, store: NpStore) {
    val lines = now.words.lines
    if (lines.isEmpty()) return
    val tick = ticking(250, now.media.playing)
    val at = Lrc.indexAt(lines, now.snap.positionAt(tick, now.media.playing) - store.lyricsOffset(now.songKey))
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("np:lyrics")) {
        MetroText(lines.getOrNull(at - 1)?.text.orEmpty(), size = 16.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1)
        MetroText(lines.getOrNull(at)?.text.orEmpty().ifBlank { "♪" }, size = 22.sp, color = look.accent, maxLines = 3, modifier = Modifier.testTag("np:lyrics:now"))
        MetroText(lines.getOrNull(at + 1)?.text.orEmpty(), size = 16.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1)
    }
}

/** Bars that follow the sound of the player of the launcher; needs the microphone permission, as Android asks for any look at the sound. */
@Composable
private fun Bars(look: Look, playing: Boolean) {
    var wave by remember { mutableStateOf(ByteArray(0)) }
    DisposableEffect(playing) {
        val visualizer = if (!playing) null else runCatching {
            Visualizer(PlayerEngine.audioSession).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0]
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, rate: Int) { if (waveform != null) wave = waveform.copyOf() }
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) = Unit
                }, Visualizer.getMaxCaptureRate() / 2, true, false)
                enabled = true
            }
        }.getOrNull()
        onDispose { runCatching { visualizer?.enabled = false; visualizer?.release() }; wave = ByteArray(0) }
    }
    Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp).testTag("np:bars")) {
        val bars = 32
        val each = size.width / bars
        val per = wave.size / bars
        for (i in 0 until bars) {
            var sum = 0
            for (j in 0 until per) sum += abs((wave[i * per + j].toInt() and 0xFF) - 128)
            val height = if (per == 0) 2f else (sum.toFloat() / per / 64f).coerceIn(0.05f, 1f) * size.height
            drawRect(look.accent, Offset(i * each, size.height - height), Size(each * 0.7f, height))
        }
    }
}

/**
 * The bar of the song: a touch seeks, a drag seeks where it is let go (the further the finger moves away, the finer), with the time
 * large above the finger; the time left in place of the length on a touch of it. A live stream has no bar, only the time gone by.
 */
@Composable
private fun Progress(now: Now, look: Look, store: NpStore, seek: (Long) -> Unit) {
    val opts = look.opts
    val media = now.media
    val duration = now.snap.duration
    val buffering = now.snap.state?.state == PlaybackState.STATE_BUFFERING
    // The position is worked out again twice a second while the song plays, from what the player last said: only this bar redraws.
    val tick = ticking(500, media.playing)
    if (buffering) MetroText(stringResource(R.string.np_buffering), size = 14.sp, weight = FontWeight.Normal, color = look.accent, modifier = Modifier.padding(top = 8.dp).testTag("np:buffering"))
    val at = now.snap.positionAt(tick, media.playing)
    if (duration <= 0) {
        MetroText("● ${stringResource(R.string.np2_live)} · ${mmss(at)}", size = 16.sp, color = look.accent, modifier = Modifier.padding(top = 12.dp).testTag("np:live"))
        return
    }
    val seekable = now.snap.abilities.seek
    var drag by remember { mutableStateOf<Float?>(null) }
    var left by remember { mutableStateOf(store.showLeft) }
    val shown = drag?.let { (duration * it).toLong() } ?: at
    val fraction = drag ?: (at.toFloat() / duration).coerceIn(0f, 1f)
    // Windows Phone slider: a track of 9 dp and a block of 9 x 18 dp.
    val classic = LocalStyle.current.isClassic
    val thick = if (classic) 9.dp else if (opts[NpFlag.Contrast] || look.car) 8.dp else 4.dp
    val positionLabel = stringResource(R.string.np_position)
    Box(
        Modifier.padding(top = 10.dp).fillMaxWidth().height(48.dp).testTag("np:seek").semantics { contentDescription = "$positionLabel ${mmss(shown)} / ${mmss(duration)}" }
            .then(
                if (!seekable) Modifier else Modifier
                    .pointerInput(duration) { detectTapGestures { p -> seek(seekTarget(duration, p.x, size.width.toFloat())) } }
                    .pointerInput(duration) {
                        var start = 0f
                        detectDragGestures(
                            onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f); start = o.y },
                            onDragEnd = { drag?.let { seek((duration * it).toLong()) }; drag = null },
                            onDragCancel = { drag = null },
                        ) { change, delta ->
                            change.consume()
                            val away = if (opts[NpFlag.FineScrub]) abs(change.position.y - start) else 0f
                            drag = fineDrag(drag ?: fraction, delta.x, size.width.toFloat(), away, 48.dp.toPx())
                        }
                    },
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = thick.toPx()
            val y = (size.height - h) / 2
            drawRect(look.faint.copy(alpha = 0.35f), Offset(0f, y), Size(size.width, h))
            drawRect(look.accent, Offset(0f, y), Size(size.width * fraction, h))
            if (seekable && classic) drawRect(look.ink, Offset((size.width - 9.dp.toPx()) * fraction, size.height / 2 - 9.dp.toPx()), Size(9.dp.toPx(), 18.dp.toPx()))
            else if (seekable) drawCircle(look.accent, if (drag != null) 11.dp.toPx() else 7.dp.toPx(), Offset(size.width * fraction, size.height / 2))
        }
        // Over the finger, out of its way.
        if (drag != null) MetroText(mmss(shown), size = 34.sp, color = look.ink, modifier = Modifier.align(Alignment.Center).offset { IntOffset(0, -48.dp.toPx().roundToInt()) }.testTag("np:seek:big"))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        MetroText(mmss(shown), size = 15.sp, weight = FontWeight.Normal, color = if (drag != null) look.accent else look.faint)
        if (opts[NpFlag.EndTime] && media.playing) {
            val context = LocalContext.current
            val speed = now.snap.state?.playbackSpeed?.takeIf { it > 0f } ?: 1f
            val end = System.currentTimeMillis() + ((duration - shown) / speed).toLong()
            MetroText(stringResource(R.string.np2_ends_at, DateFormat.getTimeFormat(context).format(Date(end))), size = 13.sp, weight = FontWeight.Normal, color = look.faint)
        }
        val label = stringResource(R.string.np_remaining)
        MetroText(
            if (left) remaining(shown, duration) else mmss(duration), size = 15.sp, weight = FontWeight.Normal, color = look.faint,
            modifier = Modifier.metroPress(onClick = { left = !left; store.showLeft = left }).semantics { contentDescription = label },
        )
    }
}

/** The volume of what plays: a slider and the mute. */
@Composable
private fun Volume(now: Now, look: Look) {
    val c = now.media.controller
    val tick = ticking(1_000)
    var changed by remember { mutableLongStateOf(0L) }
    val info = remember(tick, changed) { runCatching { c.playbackInfo }.getOrNull() } ?: return
    if (info.maxVolume <= 0) return
    var before by remember { mutableStateOf(info.maxVolume / 2) }
    fun set(value: Int) { runCatching { c.setVolumeTo(value.coerceIn(0, info.maxVolume), 0) }; changed++ }
    val muted = info.currentVolume == 0
    val mute = stringResource(if (muted) R.string.np2_unmute else R.string.np2_mute)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroButton(if (muted) "🔇" else "🔊", Modifier.padding(end = 12.dp).semantics { contentDescription = mute }.testTag("np:mute")) {
            if (muted) set(before) else { before = info.currentVolume; set(0) }
        }
        MetroSlider(info.currentVolume.toFloat() / info.maxVolume, { set((it * info.maxVolume).roundToInt()) }, stringResource(R.string.np2_volume), Modifier.weight(1f).testTag("np:volume"))
    }
}

/** Like, shuffle and repeat, the loop, the equalizer, speed, output, share and the actions the player offers: only what exists. */
@Composable
private fun Extras(now: Now, look: Look, store: NpStore) {
    val context = LocalContext.current
    val opts = look.opts
    val c = now.media.controller
    val ab = now.snap.abilities
    val engine = PlayerEngine.state
    val canRate = runCatching { c.ratingType }.getOrDefault(0) == Rating.RATING_HEART && ab.rate
    val rating = if (canRate) now.snap.meta?.getRating(MediaMetadata.METADATA_KEY_USER_RATING) else null
    val speed = now.snap.state?.playbackSpeed?.takeIf { it > 0f } ?: if (now.own) engine.speed else 1f
    // The player of the launcher has its own buttons for shuffle, repeat and the equalizer.
    val custom = if (now.own) emptyList() else now.snap.state?.customActions.orEmpty().take(6)
    val ownItem = if (now.own) engine.item?.takeUnless { it.video } else null
    val bands = now.own && engine.eqBands.isNotEmpty()
    val bookOption = remember(ownItem?.uri) { now.own && com.metrowin.launcher.player.PlayerPrefs(context).audiobooks }
    var speeds by remember { mutableStateOf(false) }
    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (canRate) {
            val liked = rating?.hasHeart() == true
            val text = stringResource(if (liked) R.string.np_unlike else R.string.np_like)
            MetroButton(if (liked) "♥" else "♡", Modifier.semantics { contentDescription = text }.testTag("np:like")) { runCatching { c.transportControls.setRating(Rating.newHeartRating(!liked)) } }
        }
        if (ownItem != null) {
            val playlists = remember { MusicPlaylists(context) }
            val key = com.metrowin.launcher.player.entryKey(ownItem)
            var fav by remember(key) { mutableStateOf(playlists.isFavorite(key)) }
            val text = stringResource(if (fav) R.string.music_unfavorite else R.string.music_favorite)
            MetroButton(if (fav) "♥" else "♡", Modifier.semantics { contentDescription = text }.testTag("np:favorite")) { fav = playlists.toggleFavorite(key) }
            MetroButton((if (engine.shuffle) "✓ " else "") + stringResource(R.string.np2_shuffle), Modifier.testTag("np:shuffle")) { PlayerEngine.toggleShuffle() }
            MetroButton(
                stringResource(when (engine.repeat) { Repeat.Off -> R.string.np2_repeat_off; Repeat.All -> R.string.np2_repeat_all; Repeat.One -> R.string.np2_repeat_one }),
                Modifier.testTag("np:repeat"),
            ) { PlayerEngine.cycleRepeat() }
            val loop = engine.loop
            MetroButton(stringResource(if (loop.a < 0) R.string.np2_loop_a else if (!loop.active) R.string.np2_loop_b else R.string.np2_loop_off), Modifier.testTag("np:loop")) { PlayerEngine.tapLoop() }
        }
        if (bands) MetroButton(stringResource(R.string.np_eq), Modifier.testTag("np:eq")) { eqOpen.value = true }
        if (ownItem != null && bookOption) {
            val book = engine.book
            MetroButton(stringResource(if (book) R.string.np_book_unmark else R.string.np_book_mark), Modifier.testTag("np:book")) { PlayerEngine.toggleBook() }
            if (book) MetroButton(stringResource(R.string.pl_bookmarks), Modifier.testTag("np:bookmarks")) { bookmarksOpen.value = true }
        }
        if (ab.speed && Build.VERSION.SDK_INT >= 29) {
            MetroButton(stringResource(R.string.np_speed, com.metrowin.launcher.player.speedLabel(speed)), Modifier.testTag("np:speed")) { speeds = true }
        }
        if (opts[NpFlag.OutputButton]) MetroButton(stringResource(R.string.np2_output), Modifier.testTag("np:output:pick")) { NpSystem.openOutputPicker(context, now.media.packageName) }
        if (opts[NpFlag.ShareButton]) {
            MetroButton(stringResource(R.string.np2_share), Modifier.testTag("np:share")) { NpSystem.share(context, listOf(now.media.title, now.media.artist).filter { it.isNotBlank() }.joinToString(" — ")) }
        }
        custom.forEach { action ->
            // The picture the player gave the action, from its own resources; its name when it cannot be read.
            val icon = remember(action.action, action.icon) {
                runCatching { context.createPackageContext(c.packageName, 0).getDrawable(action.icon)?.toBitmap(72, 72)?.asImageBitmap() }.getOrNull()
            }
            val name = action.name.toString()
            val send = { runCatching { c.transportControls.sendCustomAction(action, null) }; Unit }
            if (icon == null) MetroButton(name, Modifier.testTag("np:custom")) { send() }
            else Image(
                icon, name, Modifier.size(48.dp).metroPress(onClick = send).padding(8.dp).testTag("np:custom"),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(look.ink),
            )
        }
    }
    if (speeds) {
        DialogFrame(onCancel = { speeds = false }, title = stringResource(R.string.np2_speed_title)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SPEEDS.forEach { choice ->
                    MetroButton((if (abs(choice - speed) < 0.01f) "✓ " else "") + com.metrowin.launcher.player.speedLabel(choice), Modifier.fillMaxWidth().testTag("np:speed:$choice")) {
                        if (Build.VERSION.SDK_INT >= 29) runCatching { c.transportControls.setPlaybackSpeed(choice) }
                        if (!now.own && opts[NpFlag.SpeedPerApp]) store.saveSpeed(c.packageName, choice)
                        speeds = false
                    }
                }
            }
        }
    }
}

/** While a timer runs: the time that is left, five more minutes, and the end of it. */
@Composable
private fun SleepLine(look: Look, onSleep: () -> Unit) {
    val engine = PlayerEngine.state
    val until = if (engine.sleepAt > 0) engine.sleepAt else NpSleep.until
    val atEnd = NpSleep.atSongEnd || engine.sleepEnd != 0
    if (until <= 0 && !atEnd) return
    val tick = ticking(1_000)
    val text = if (until > 0) {
        stringResource(R.string.np2_sleep_left, mmss((until - tick).coerceAtLeast(0)))
    } else {
        stringResource(if (engine.sleepEnd == com.metrowin.launcher.player.SLEEP_END_ALBUM) R.string.np_sleep_end_album else R.string.np_sleep_end_song)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroText(text, size = 15.sp, color = look.accent, maxLines = 2, modifier = Modifier.weight(1f).metroPress(onClick = onSleep).testTag("np:sleep"))
        if (until > 0) MetroButton(stringResource(R.string.np2_sleep_plus), Modifier.testTag("np:sleep:more")) { NpSleep.more() }
        MetroButton("✕", Modifier.testTag("np:sleep:off")) { NpSleep.cancel(); PlayerEngine.sleepIn(0); PlayerEngine.sleepAtEnd(0) }
    }
}

/** The timer: a list of times, any number of minutes, or the end of the song (and of the album for the player of the launcher). */
@Composable
internal fun SleepDialog(now: Now?, opts: NpOptions, onClose: () -> Unit) {
    val context = LocalContext.current
    var custom by rememberSaveable { mutableStateOf("") }
    val controller = now?.media?.controller ?: PlayerEngine.controller()
    fun start(minutes: Int) {
        if (controller != null) NpSleep.start(context, controller, minutes, opts)
        onClose()
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.np2_group_timer)) {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag("np:sleep:dialog"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SLEEP_CHOICES.forEach { minutes -> MetroButton("$minutes min", Modifier.fillMaxWidth().testTag("np:sleep:$minutes")) { start(minutes) } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.metrowin.launcher.ui.components.MetroTextField(
                    custom, { text -> custom = text.filter { it.isDigit() }.take(3) }, stringResource(R.string.np2_sleep_custom), Modifier.weight(1f).testTag("np:sleep:custom"),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                )
                MetroButton(stringResource(R.string.np2_sleep_start), Modifier.testTag("np:sleep:start")) { custom.toIntOrNull()?.takeIf { it > 0 }?.let(::start) }
            }
            if (now != null) {
                MetroButton(stringResource(R.string.np_sleep_end_song), Modifier.fillMaxWidth().testTag("np:sleep:song")) {
                    if (now.own) PlayerEngine.sleepAtEnd(com.metrowin.launcher.player.SLEEP_END_ITEM) else NpSleep.atEndOfSong(now.media.controller)
                    onClose()
                }
                if (now.own) {
                    MetroButton(stringResource(R.string.np_sleep_end_album), Modifier.fillMaxWidth().testTag("np:sleep:album")) {
                        PlayerEngine.sleepAtEnd(com.metrowin.launcher.player.SLEEP_END_ALBUM)
                        onClose()
                    }
                }
            }
        }
    }
}

/** The song after this one, when the queue says which. */
@Composable
private fun UpNext(now: Now, look: Look) {
    val engine = PlayerEngine.state
    val name = if (now.own) {
        // With shuffle on the order is the player's own: the list does not say what comes.
        if (engine.shuffle) null else engine.queue.getOrNull(engine.index + 1)?.title
    } else {
        val active = now.snap.state?.activeQueueItemId ?: -1L
        val at = now.snap.queue.indexOfFirst { it.queueId == active }
        if (at < 0) null else now.snap.queue.getOrNull(at + 1)?.description?.title?.toString()
    } ?: return
    MetroText(stringResource(R.string.np2_up_next, name), size = 15.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1, modifier = Modifier.padding(top = 12.dp).testTag("np:upnext"))
}
