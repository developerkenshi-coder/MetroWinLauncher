package com.metrowin.launcher.maps

import androidx.compose.ui.res.pluralStringResource

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** The line of a route or of a track in a square: the picture a list row has. */
@Composable
internal fun Thumb(points: List<Pair<Float, Float>>, size: Int = 56, color: Color = LocalAccent.current) {
    Canvas(Modifier.size(size.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.15f)).testTag("maps:thumb")) {
        if (points.size < 2) return@Canvas
        val pad = 6.dp.toPx()
        val side = this.size.minDimension - 2 * pad
        val path = Path()
        points.forEachIndexed { i, p -> (pad + p.first * side).let { x -> (pad + p.second * side).let { y -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) } } }
        drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 3.dp.toPx(), Offset(pad + points.first().first * side, pad + points.first().second * side))
    }
}

/** What can be done to a track or a saved route that asks for more than a touch: a window of its own. */
internal sealed interface TrackTool {
    data class Stats(val file: File) : TrackTool
    data class Rename(val file: File) : TrackTool
    /** A label for a track or a saved route: [key] is [MapsTracks.trackKey] or [MapsTracks.routeKey]. */
    data class Label(val key: String) : TrackTool
    data class Merge(val first: File) : TrackTool
    data class Trim(val file: File) : TrackTool
    data class Simplify(val file: File) : TrackTool
}

/** What the page of routes and tracks shows. [removed] is what was just deleted and can still be had back. */
internal class RoutesState(
    val saved: List<SavedRoute>, val tracks: List<File>, val infos: Map<String, TrackInfo>, val names: Map<String, String>, val labels: Map<String, String>, val filter: String,
    val recording: Boolean, val paused: Boolean, val meters: Double, val miles: Boolean, val removed: Boolean,
)

internal class RoutesActions(
    val onOpenRoute: (SavedRoute) -> Unit, val onFollowRoute: (SavedRoute) -> Unit, val onDeleteRoute: (SavedRoute) -> Unit,
    val onRecord: () -> Unit, val onPause: () -> Unit, val onStopRecording: () -> Unit,
    val onOpenTrack: (File) -> Unit, val onFollowTrack: (File) -> Unit, val onShareTrack: (File) -> Unit, val onDeleteTrack: (File) -> Unit,
    val onImportRoute: () -> Unit, val onImportMany: () -> Unit, val onTool: (TrackTool) -> Unit, val onFilter: (String) -> Unit, val onUndo: () -> Unit,
)

private fun dateText(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** The page of routes and tracks: what is being recorded, the routes kept and the tracks, each with its picture, its numbers and its label. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.RoutesContent(s: RoutesState, a: RoutesActions) {
    val shareLabel = stringResource(R.string.mp2_share_short)
    val moreLabel = stringResource(R.string.mail_more)
    val context = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    PageNote(stringResource(R.string.mp_routes_title))
    if (s.recording) {
        PageNote(stringResource(R.string.mp_track_recording, distanceText(s.meters, miles = s.miles)))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(if (s.paused) R.string.mp_track_resume else R.string.mp_track_pause), false, "maps:track:pause") { a.onPause() }
            PageChip(stringResource(R.string.mp_track_stop), true, "maps:track:stop") { a.onStopRecording() }
        }
    } else Wide(stringResource(R.string.mp_track_start), ButtonRole.Primary, "maps:track:start") { a.onRecord() }
    if (s.removed) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PageNote(stringResource(R.string.mp2_removed), Modifier.weight(1f))
        PageChip(stringResource(R.string.mp2_undo), true, "maps:routes:undo") { a.onUndo() }
    }
    // The labels in use, as a filter over both lists.
    val labels = MapsTracks.labelsIn(s.labels)
    if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(R.string.mp4_all), s.filter.isBlank(), "maps:label:all") { a.onFilter("") }
        labels.forEach { l -> PageChip(l, s.filter == l, "maps:label:$l") { a.onFilter(l) } }
    }
    PageNote(stringResource(R.string.mp_saved_routes))
    val routes = s.saved.filter { MapsTracks.shown(s.labels, MapsTracks.routeKey(it), s.filter) }
    if (routes.isEmpty()) PageNote(stringResource(R.string.mp_none_yet))
    routes.forEach { r ->
        val key = MapsTracks.routeKey(r)
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("maps:route:row"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(remember(r) { MapsTracks.thumb(r.route.points) })
            Row(Modifier.weight(1f).metroPress(onClick = { a.onOpenRoute(r) }), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    MetroText(r.name, size = 18.sp, maxLines = 2)
                    PageNote(listOfNotNull(distanceText(r.route.meters, miles = s.miles), durationText(context, r.route.seconds), dateText(r.at), s.labels[key]).joinToString(" · "))
                }
                Glyph(r.travel.name.lowercase(), 22.dp, LocalMetroColors.current.subtle)
            }
            PageChip("⋯", open == key, "maps:route:more", Modifier.semantics { contentDescription = moreLabel }) { open = if (open == key) null else key }
        }
        if (open == key) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp4_follow), false, "maps:route:follow") { a.onFollowRoute(r) }
            PageChip(stringResource(R.string.mp4_label), false, "maps:route:label") { a.onTool(TrackTool.Label(key)) }
            PageChip(stringResource(R.string.mp2_remove), false, "maps:route:del") { open = null; a.onDeleteRoute(r) }
        }
    }
    Wide(stringResource(R.string.mp3_import_route), tag = "maps:route:import") { a.onImportRoute() }
    Wide(stringResource(R.string.mp4_import_many), tag = "maps:route:import_many") { a.onImportMany() }
    PageNote(stringResource(R.string.mp_tracks))
    val tracks = s.tracks.filter { MapsTracks.shown(s.labels, MapsTracks.trackKey(it), s.filter) }
    if (tracks.isEmpty()) PageNote(stringResource(R.string.mp_none_yet))
    tracks.take(40).forEach { f ->
        val key = MapsTracks.trackKey(f)
        val info = s.infos[f.name]
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("maps:track:row"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(info?.thumb.orEmpty())
            androidx.compose.foundation.layout.Column(Modifier.weight(1f).metroPress(onClick = { a.onOpenTrack(f) })) {
                MetroText(MapsTracks.title(f, s.names), size = 18.sp, maxLines = 2)
                PageNote(listOfNotNull(info?.meters?.let { distanceText(it, miles = s.miles) }, info?.seconds?.takeIf { it > 0 }?.let { durationText(context, it) }, s.labels[key]).joinToString(" · "))
            }
            PageChip("⋯", open == key, "maps:track:more") { open = if (open == key) null else key }
        }
        if (open == key) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp4_follow), false, "maps:track:follow") { a.onFollowTrack(f) }
            PageChip(stringResource(R.string.mp4_stats), false, "maps:track:stats") { a.onTool(TrackTool.Stats(f)) }
            PageChip(stringResource(R.string.mp4_rename), false, "maps:track:rename") { a.onTool(TrackTool.Rename(f)) }
            PageChip(stringResource(R.string.mp4_label), false, "maps:track:label") { a.onTool(TrackTool.Label(key)) }
            if (tracks.size > 1) PageChip(stringResource(R.string.mp4_merge), false, "maps:track:merge") { a.onTool(TrackTool.Merge(f)) }
            PageChip(stringResource(R.string.mp4_trim), false, "maps:track:trim") { a.onTool(TrackTool.Trim(f)) }
            PageChip(stringResource(R.string.mp4_simplify), false, "maps:track:simplify") { a.onTool(TrackTool.Simplify(f)) }
            PageChip("↗", false, "maps:track:share", Modifier.semantics { contentDescription = shareLabel }) { a.onShareTrack(f) }
            PageChip(stringResource(R.string.mp2_remove), false, "maps:track:del") { open = null; a.onDeleteTrack(f) }
        }
    }
}

/** A graph of numbers in a box: the line and the area under it in the accent. */
@Composable
private fun Series(values: List<Double>, label: String, unit: String, tag: String) {
    if (values.size < 2) return
    val accent = LocalAccent.current
    PageNote("$label: ${values.min().toInt()} – ${values.max().toInt()} $unit")
    Canvas(Modifier.fillMaxWidth().height(80.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.15f)).testTag(tag)) {
        val low = values.min()
        val span = (values.max() - low).coerceAtLeast(1.0)
        fun x(i: Int) = size.width * i / (values.size - 1)
        fun y(v: Double) = size.height - ((v - low) / span).toFloat() * size.height * 0.88f - size.height * 0.06f
        val line = Path()
        values.forEachIndexed { i, v -> if (i == 0) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v)) }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, accent.copy(alpha = 0.35f))
        drawPath(line, accent, style = Stroke(width = 3f))
    }
}

/** The window of what was chosen for a track: statistics, name, label, merge, trim, simplify. [onSaved] tells the screen that the files changed (and what to say). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackToolDialog(
    tool: TrackTool, tracks: List<File>, names: Map<String, String>, labels: Map<String, String>, miles: Boolean,
    onName: (File, String) -> Unit, onLabel: (String, String) -> Unit, onSaved: (Int) -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    when (tool) {
        is TrackTool.Stats -> {
            val stats by produceState<TrackStats?>(null, tool.file) { value = withContext(Dispatchers.IO) { MapsTracks.stats(MapsTracks.parse(tool.file)) } }
            Panel(onClose, MapsTracks.title(tool.file, names)) {
                val st = stats
                if (st != null) {
                    val unit = if (miles) "mph" else "km/h"
                    val k = if (miles) 0.621371 else 1.0
                    MetroText(distanceText(st.meters, miles = miles), size = 34.sp, maxLines = 1)
                    if (st.totalSeconds > 0) {
                        PageNote(stringResource(R.string.mp4_stat_moving, durationText(context, st.movingSeconds), durationText(context, st.totalSeconds)))
                        PageNote(stringResource(R.string.mp4_stat_speed, String.format(java.util.Locale.getDefault(), "%.1f", st.avgKmh * k), String.format(java.util.Locale.getDefault(), "%.1f", st.maxKmh * k), unit))
                    } else PageNote(stringResource(R.string.mp4_stat_notime))
                    if (st.hasHeights) PageNote(stringResource(R.string.mp_climb, distanceText(st.up, miles = miles), distanceText(st.down, miles = miles))) else PageNote(stringResource(R.string.mp4_stat_noele))
                    Series(st.speeds.map { it * k }, stringResource(R.string.mp4_stat_speed_graph), unit, "maps:stats:speed")
                    Series(st.heights.map { it * (if (miles) 3.28084 else 1.0) }, stringResource(R.string.mp4_stat_height_graph), if (miles) "ft" else "m", "maps:stats:height")
                }
            }
        }
        is TrackTool.Rename -> {
            var text by remember { mutableStateOf(names[tool.file.name].orEmpty()) }
            Panel(onClose, stringResource(R.string.mp4_rename)) {
                MetroTextField(text, { text = it.take(40) }, MapsTracks.title(tool.file, emptyMap()), Modifier.fillMaxWidth().testTag("maps:rename:field"))
                Wide(stringResource(R.string.mp_save_changes), ButtonRole.Primary, "maps:rename:save") { onName(tool.file, text); onClose() }
            }
        }
        is TrackTool.Label -> {
            var text by remember { mutableStateOf(labels[tool.key].orEmpty()) }
            Panel(onClose, stringResource(R.string.mp4_label)) {
                MetroTextField(text, { text = it.take(30) }, stringResource(R.string.mp4_label_hint), Modifier.fillMaxWidth().testTag("maps:label:field"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapsTracks.labelsIn(labels).forEach { l -> PageChip(l, text == l, "maps:label:pick:$l") { text = l } }
                }
                Wide(stringResource(R.string.mp_save_changes), ButtonRole.Primary, "maps:label:save") { onLabel(tool.key, text); onClose() }
            }
        }
        is TrackTool.Merge -> {
            var chosen by remember { mutableStateOf(listOf(tool.first.name)) }
            Panel(onClose, stringResource(R.string.mp4_merge)) {
                tracks.forEach { f ->
                    val on = f.name in chosen
                    PageChip(MapsTracks.title(f, names), on, "maps:merge:${f.name}", Modifier.fillMaxWidth()) { if (f.name != tool.first.name) chosen = if (on) chosen - f.name else chosen + f.name }
                }
                Wide(pluralStringResource(R.plurals.mp4_merge_do, chosen.size, chosen.size), ButtonRole.Primary, "maps:merge:go") {
                    if (chosen.size >= 2) scope.launch {
                        val made = withContext(Dispatchers.IO) { MapsTracks.save(context, MapsTracks.merge(tracks.filter { it.name in chosen }.map { MapsTracks.parse(it) })) }
                        onSaved(if (made != null) R.string.mp4_merged else R.string.mp_track_empty)
                        onClose()
                    }
                }
            }
        }
        is TrackTool.Trim -> {
            val points by produceState<List<TrackPoint>?>(null, tool.file) { value = withContext(Dispatchers.IO) { MapsTracks.parse(tool.file) } }
            var from by remember { mutableFloatStateOf(0f) }
            var to by remember { mutableFloatStateOf(0f) }
            Panel(onClose, stringResource(R.string.mp4_trim)) {
                val pts = points
                if (pts == null || pts.size < 2) PageNote(stringResource(R.string.mp_track_empty)) else {
                    val total = MapsTracks.meters(pts)
                    val cutFrom = total * from
                    val cutTo = total * to
                    PageNote(stringResource(R.string.mp4_trim_start, distanceText(cutFrom, miles = miles)))
                    MetroSlider(from / 0.9f, { from = (it * 0.9f).coerceAtMost(0.9f - to).coerceAtLeast(0f) }, stringResource(R.string.mp4_trim_start, ""), Modifier.testTag("maps:trim:from"))
                    PageNote(stringResource(R.string.mp4_trim_end, distanceText(cutTo, miles = miles)))
                    MetroSlider(to / 0.9f, { to = (it * 0.9f).coerceAtMost(0.9f - from).coerceAtLeast(0f) }, stringResource(R.string.mp4_trim_end, ""), Modifier.testTag("maps:trim:to"))
                    PageNote(distanceText((total - cutFrom - cutTo).coerceAtLeast(0.0), miles = miles))
                    Wide(stringResource(R.string.mp4_trim_save), ButtonRole.Primary, "maps:trim:save") {
                        scope.launch {
                            val kept = MapsTracks.trim(pts, cutFrom, cutTo)
                            val made = withContext(Dispatchers.IO) { kept?.let { MapsTracks.save(context, it) } }
                            onSaved(if (made != null) R.string.mp4_trimmed else R.string.mp_track_empty)
                            onClose()
                        }
                    }
                }
            }
        }
        is TrackTool.Simplify -> {
            val points by produceState<List<TrackPoint>?>(null, tool.file) { value = withContext(Dispatchers.IO) { MapsTracks.parse(tool.file) } }
            var meters by remember { mutableFloatStateOf(5f) }
            var sure by remember { mutableStateOf(false) }
            Panel(onClose, stringResource(R.string.mp4_simplify)) {
                val pts = points
                if (pts == null || pts.size < 3) PageNote(stringResource(R.string.mp_track_empty)) else {
                    val kept = remember(pts, meters) { MapsTracks.simplify(pts, meters.toDouble()) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2f, 5f, 10f, 20f, 50f).forEach { m -> PageChip("${m.toInt()} m", meters == m, "maps:simplify:${m.toInt()}") { meters = m; sure = false } }
                    }
                    PageNote(stringResource(R.string.mp4_simplify_points, pts.size, kept.size))
                    Wide(stringResource(R.string.mp4_simplify_save), ButtonRole.Primary, "maps:simplify:save") {
                        scope.launch {
                            val made = withContext(Dispatchers.IO) { MapsTracks.save(context, kept) }
                            onSaved(if (made != null) R.string.mp4_simplified else R.string.mp_track_empty)
                            onClose()
                        }
                    }
                    // The original stays until the user confirms: only then is it replaced.
                    if (!sure) Wide(stringResource(R.string.mp4_simplify_replace), tag = "maps:simplify:replace") { sure = true }
                    else {
                        PageNote(stringResource(R.string.mp4_simplify_ask, pts.size, kept.size))
                        Wide(stringResource(R.string.mp4_simplify_yes), ButtonRole.Primary, "maps:simplify:yes") {
                            scope.launch {
                                val done = withContext(Dispatchers.IO) { MapsTracks.replace(context, tool.file, kept) }
                                onSaved(if (done) R.string.mp4_simplified_replaced else R.string.mp_track_empty)
                                onClose()
                            }
                        }
                    }
                }
            }
        }
    }
}
