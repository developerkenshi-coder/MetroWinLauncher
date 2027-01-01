package com.metrowin.launcher.music

import android.media.MediaDescription
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.player.Lrc
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

/** One row of the queue, of the player of the launcher or of another app. */
private class QueueLine(val key: String, val title: String, val subtitle: String, val duration: Long, val id: Long, val art: android.graphics.Bitmap?, val artUri: android.net.Uri?)

/**
 * What plays and what comes after. With the player of the launcher the rows can be dragged, taken out (a swipe, or the menu of a long
 * press), played next, saved as a playlist; another app only lets a row be chosen, and only if it says so.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QueuePage(now: Now, look: Look) {
    val context = LocalContext.current
    val opts = look.opts
    val engine = PlayerEngine.state
    val own = now.own
    val rows = if (own) {
        engine.queue.mapIndexed { i, it -> QueueLine("${it.uri}#$i", it.title, it.artist, it.durationMs, i.toLong(), null, null) }
    } else {
        now.snap.queue.map {
            val d: MediaDescription = it.description
            val duration = d.extras?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            QueueLine("${it.queueId}", d.title?.toString().orEmpty(), d.subtitle?.toString().orEmpty(), duration, it.queueId, d.iconBitmap, d.iconUri)
        }
    }
    val active = if (own) engine.index else {
        val id = now.snap.state?.activeQueueItemId ?: -1L
        rows.indexOfFirst { it.id == id }
    }
    val jumpable = own || now.snap.abilities.jump
    var filter by rememberSaveable { mutableStateOf("") }
    val shown = remember(rows.map { it.key }, filter) {
        val kept = queueRows(rows.map { QueueEntry(it.id, it.title, it.subtitle) }, Int.MAX_VALUE, filter).map { it.id }.toSet()
        rows.indices.filter { rows[it].id in kept }
    }
    val list = rememberLazyListState()
    // The page opens on the song that plays, and follows it.
    LaunchedEffect(active) { if (active >= 0 && filter.isEmpty()) list.scrollToItem((active - 1).coerceAtLeast(0)) }
    var goTo by remember { mutableIntStateOf(0) }
    LaunchedEffect(goTo) { if (goTo > 0 && active >= 0) list.animateScrollToItem(shown.indexOf(active).coerceAtLeast(0)) }
    var menu by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var dragged by remember { mutableIntStateOf(-1) }
    var moved by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(1) }

    fun play(index: Int) {
        if (own) PlayerEngine.jump(index)
        else if (jumpable) runCatching { now.media.controller.transportControls.skipToQueueItem(rows[index].id) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("np:queue")) {
        val timeLeft = rows.drop(active.coerceAtLeast(0)).sumOf { it.duration }
        MetroText(
            listOfNotNull(stringResource(R.string.np2_position, active + 1, rows.size).takeIf { active >= 0 }, stringResource(R.string.np2_queue_left, mmss(timeLeft)).takeIf { timeLeft > 0 }).joinToString(" · "),
            size = 14.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1, modifier = Modifier.padding(top = 8.dp).testTag("np:queue:header"),
        )
        if (rows.size > 8) MetroTextField(filter, { filter = it.take(80) }, stringResource(R.string.np_queue_search), Modifier.fillMaxWidth().padding(top = 6.dp).testTag("np:queue:search"))
        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.np2_go_current), Modifier.testTag("np:queue:current")) { filter = ""; goTo++ }
            if (own) {
                MetroButton(stringResource(R.string.np2_save_playlist), Modifier.testTag("np:queue:save")) { saving = true }
            }
        }
        if (own) MetroButton(stringResource(R.string.np2_clear_queue), Modifier.testTag("np:queue:clear")) { PlayerEngine.clearQueue() }
        if (!jumpable) MetroText(stringResource(R.string.np2_no_jump), size = 14.sp, weight = FontWeight.Normal, color = look.faint, modifier = Modifier.padding(bottom = 4.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list) {
            itemsIndexed(shown, key = { _, i -> rows[i].key }) { _, i ->
                val row = rows[i]
                val playing = i == active
                Column {
                    if (active >= 0 && i == active + 1 && filter.isEmpty()) {
                        MetroText(stringResource(R.string.np2_upcoming), size = 14.sp, weight = FontWeight.SemiBold, color = look.accent, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    }
                    var slid by remember(row.key) { mutableFloatStateOf(0f) }
                    var line = Modifier.fillMaxWidth().heightIn(min = 52.dp).onSizeChanged { rowHeight = it.height.coerceAtLeast(1) }
                        .offset { IntOffset(slid.roundToInt(), if (dragged == i) moved.roundToInt() else 0) }
                        .testTag("np:queue:row:$i")
                        .alpha(if (!jumpable && !playing) 0.6f else 1f)
                        .metroPress(onClick = { play(i) }, onLongClick = if (own) { { menu = i } } else null)
                    if (own && !playing) {
                        line = line.pointerInput(row.key) {
                            detectHorizontalDragGestures(
                                onDragEnd = { if (abs(slid) > size.width / 3) PlayerEngine.removeFromQueue(i) else slid = 0f },
                                onDragCancel = { slid = 0f },
                            ) { change, delta -> change.consume(); slid += delta }
                        }
                    }
                    Row(line, verticalAlignment = Alignment.CenterVertically) {
                        if (opts[NpFlag.QueueNumbers]) MetroText("${i + 1}", size = 14.sp, weight = FontWeight.Normal, color = look.faint, modifier = Modifier.padding(end = 10.dp))
                        if (opts[NpFlag.QueueCovers] && !own) {
                            val picture = remember(row.key, row.art, row.artUri) {
                                (row.art ?: row.artUri?.takeIf { it.scheme == "content" || it.scheme == "android.resource" }?.let { uri ->
                                    runCatching { context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull()
                                })?.asImageBitmap()
                            }
                            if (picture != null) Image(picture, null, Modifier.padding(end = 10.dp).size(40.dp), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            MetroText(row.title.ifBlank { "—" }, size = 18.sp, weight = if (playing) FontWeight.SemiBold else FontWeight.Normal, color = if (playing) look.accent else look.ink, maxLines = 1)
                            if (row.subtitle.isNotBlank()) MetroText(row.subtitle, size = 14.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1)
                        }
                        if (row.duration > 0) MetroText(mmss(row.duration), size = 14.sp, weight = FontWeight.Normal, color = look.faint, modifier = Modifier.padding(start = 8.dp))
                        if (own && filter.isEmpty()) {
                            val label = stringResource(R.string.np2_drag)
                            Box(
                                Modifier.size(48.dp).testTag("np:queue:drag:$i").semantics { contentDescription = label }.pointerInput(row.key, rows.size) {
                                    var at = i
                                    detectDragGestures(
                                        onDragStart = { at = i; dragged = i; moved = 0f },
                                        onDragEnd = { if (at != i + (moved / rowHeight).roundToInt()) PlayerEngine.moveInQueue(i, (i + (moved / rowHeight).roundToInt()).coerceIn(0, rows.lastIndex)); dragged = -1; moved = 0f },
                                        onDragCancel = { dragged = -1; moved = 0f },
                                    ) { change, delta -> change.consume(); moved += delta.y }
                                },
                                contentAlignment = Alignment.Center,
                            ) { MetroText("≡", size = 22.sp, color = look.faint) }
                        }
                    }
                }
            }
        }
    }

    menu?.takeIf { it in rows.indices }?.let { i ->
        DialogFrame(onCancel = { menu = null }, title = rows[i].title) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fun act(block: () -> Unit) { block(); menu = null }
                if (i != active) MetroButton(stringResource(R.string.np2_play_next), Modifier.fillMaxWidth().testTag("np:queue:next")) { act { PlayerEngine.moveInQueue(i, if (i < active) active else active + 1) } }
                if (i > 0) MetroButton(stringResource(R.string.np2_move_up), Modifier.fillMaxWidth().testTag("np:queue:up")) { act { PlayerEngine.moveInQueue(i, i - 1) } }
                if (i < rows.lastIndex) MetroButton(stringResource(R.string.np2_move_down), Modifier.fillMaxWidth().testTag("np:queue:down")) { act { PlayerEngine.moveInQueue(i, i + 1) } }
                MetroButton(stringResource(R.string.np2_remove), Modifier.fillMaxWidth().testTag("np:queue:remove")) { act { PlayerEngine.removeFromQueue(i) } }
            }
        }
    }
    if (saving) {
        NameDialog(R.string.np2_playlist_name, "", "np:playlist", { saving = false }) { name ->
            val clean = name.trim()
            if (clean.isNotEmpty()) {
                val playlists = MusicPlaylists(context)
                playlists.create(clean)
                engine.queue.filterNot { it.video }.forEach { playlists.addEntry(clean, com.metrowin.launcher.player.entryKey(it)) }
                saving = false
            }
        }
    }
}

/** The words of the song: the line that is sung in the middle, a touch on a line seeks to it; their timing and size can be set. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsPage(now: Now, look: Look, store: NpStore, onWords: () -> Unit, onOptions: (NpOptions) -> Unit) {
    val context = LocalContext.current
    val opts = look.opts
    val words = now.words
    var offset by remember(now.songKey) { mutableStateOf(store.lyricsOffset(now.songKey)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && NpWords.keep(context, now.songKey, uri)) onWords()
    }
    val size = LYRICS_SIZES[opts.lyricsSize]
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("np:words")) {
        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.np2_choose_lrc), Modifier.testTag("np:words:file")) { runCatching { picker.launch(arrayOf("*/*")) } }
            if (!words.isEmpty) {
                val label = stringResource(R.string.np2_text_size)
                MetroButton("Aa", Modifier.semantics { contentDescription = label }.testTag("np:words:size")) { onOptions(opts.copy(lyricsSize = (opts.lyricsSize + 1) % LYRICS_SIZES.size)) }
            }
        }
        if (words.lines.isNotEmpty()) {
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                fun shift(ms: Long) { offset += ms; store.saveLyricsOffset(now.songKey, offset) }
                MetroButton(stringResource(R.string.np2_earlier), Modifier.testTag("np:words:earlier")) { shift(-500) }
                MetroButton(stringResource(R.string.np2_later), Modifier.testTag("np:words:later")) { shift(500) }
                if (offset != 0L) MetroText("%+.1f s".format(offset / 1000f), size = 14.sp, weight = FontWeight.Normal, color = look.faint)
            }
        }
        when {
            words.isEmpty -> MetroText(stringResource(R.string.np2_no_lyrics), size = 18.sp, weight = FontWeight.Normal, color = look.faint, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = 12.dp).testTag("np:words:none"))
            words.lines.isEmpty() -> LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(words.plain.lines()) { _, text -> MetroText(text, size = size.sp, weight = FontWeight.Normal, color = look.ink, maxLines = Int.MAX_VALUE, lineHeight = (size * 1.35f).sp) }
            }
            else -> {
                val tick = ticking(250, now.media.playing)
                val at = Lrc.indexAt(words.lines, now.snap.positionAt(tick, now.media.playing) - offset)
                val list = rememberLazyListState()
                LaunchedEffect(at) {
                    // While the finger moves the list it is left alone.
                    if (at >= 0 && !Snapshot.withoutReadObservation { list.isScrollInProgress }) list.animateScrollToItem(at, -list.layoutInfo.viewportSize.height / 3)
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), list) {
                    itemsIndexed(words.lines) { i, line ->
                        MetroText(
                            line.text.ifBlank { "♪" }, size = (if (i == at) size + 4 else size).sp, weight = if (i == at) FontWeight.SemiBold else FontWeight.Light,
                            color = if (i == at) look.accent else look.faint, maxLines = Int.MAX_VALUE, lineHeight = (size * 1.45f).sp,
                            modifier = Modifier.fillMaxWidth().testTag("np:words:line:$i")
                                .metroPress(onClick = { if (now.snap.abilities.seek) runCatching { now.media.controller.transportControls.seekTo((line.at + offset).coerceAtLeast(0)) } })
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun dayStart(at: Long): Long = Calendar.getInstance().apply {
    timeInMillis = at
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** What was heard, day by day, with a search, the most heard of the week and an export; a touch looks the song up in the app that played. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryPage(now: Now?, look: Look, store: NpStore) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val all = remember(version, now?.media?.title) { store.listened() }
    var filter by rememberSaveable { mutableStateOf("") }
    var top by rememberSaveable { mutableStateOf(false) }
    val shown = remember(all, filter) { filter.trim().let { w -> all.filter { w.isEmpty() || it.title.contains(w, true) || it.artist.contains(w, true) } } }
    val time = remember { DateFormat.getTimeFormat(context) }
    val today = dayStart(System.currentTimeMillis())
    val todayName = stringResource(R.string.np2_today)
    val yesterdayName = stringResource(R.string.np2_yesterday)
    fun dayName(at: Long) = when (dayStart(at)) {
        today -> todayName
        dayStart(today - 1) -> yesterdayName
        else -> DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(historyCsv(all) { at -> iso.format(Date(at)) }.toByteArray()) } }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("np:history")) {
        if (all.isEmpty()) {
            MetroText(stringResource(R.string.np2_history_empty), size = 18.sp, weight = FontWeight.Normal, color = look.faint, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = 16.dp))
            return@Column
        }
        MetroTextField(filter, { filter = it.take(80) }, stringResource(R.string.np2_history_search), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("np:history:search"))
        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.np2_top), Modifier.testTag("np:history:top")) { top = !top }
            MetroButton(stringResource(R.string.np2_export), Modifier.testTag("np:history:export")) { runCatching { export.launch("listening.csv") } }
            MetroButton(stringResource(R.string.np_history_clear), Modifier.testTag("np:history:clear")) { store.forgetListened(); version++ }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (top) {
                val week = System.currentTimeMillis() - 7 * DateUtils.DAY_IN_MILLIS
                listOf(false, true).forEach { songs ->
                    item {
                        Column(Modifier.testTag(if (songs) "np:history:top:songs" else "np:history:top:artists")) {
                            MetroText(stringResource(if (songs) R.string.np2_top_songs else R.string.np2_top_artists), size = 16.sp, weight = FontWeight.SemiBold, color = look.accent, modifier = Modifier.padding(top = 8.dp))
                            mostHeard(all, week, songs).forEach { (name, count) -> MetroText("$count × $name", size = 16.sp, weight = FontWeight.Normal, color = look.ink, maxLines = 1) }
                        }
                    }
                }
            }
            itemsIndexed(shown) { i, song ->
                Column(Modifier.fillMaxWidth()) {
                    if (i == 0 || dayStart(shown[i - 1].at) != dayStart(song.at)) {
                        MetroText(dayName(song.at), size = 14.sp, weight = FontWeight.SemiBold, color = look.accent, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    }
                    val app = remember(song.app) { if (song.app.isEmpty()) "" else NpSystem.appLabel(context, song.app) }
                    Column(
                        Modifier.fillMaxWidth().testTag("np:history:row:$i").metroPress(onClick = {
                            val query = listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" ")
                            if (song.app.isNotEmpty()) NpSystem.searchInApp(context, song.app, query) else NpSystem.searchWeb(context, query)
                        }).padding(vertical = 5.dp),
                    ) {
                        MetroText(song.title.ifBlank { "—" }, size = 18.sp, weight = FontWeight.Normal, color = look.ink, maxLines = 1)
                        MetroText(listOf(song.artist, time.format(Date(song.at)), app).filter { it.isNotBlank() }.joinToString(" · "), size = 14.sp, weight = FontWeight.Normal, color = look.faint, maxLines = 1)
                    }
                }
            }
        }
    }
}
