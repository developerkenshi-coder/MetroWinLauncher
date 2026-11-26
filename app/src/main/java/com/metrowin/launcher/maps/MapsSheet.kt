package com.metrowin.launcher.maps

import androidx.compose.ui.res.pluralStringResource

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.launch

/** The three heights of the sheet in pixels: a peek (name and buttons), half the screen and almost all of it. */
internal fun sheetTargets(totalPx: Float, density: Float) = floatArrayOf(minOf(172f * density, totalPx * 0.4f), totalPx * 0.5f, totalPx * 0.78f)

/** In landscape and on a wide screen (tablet, unfolded) the sheet is a column at one side and does not cover the map. */
internal fun sheetSide(widthDp: Int, heightDp: Int) = widthDp >= 600 || widthDp > heightDp

/**
 * Where a sheet let go at [height] settles: the level (0, 1, 2) nearest to where the finger's speed ([velocity], px/s, down is positive) carries it, or -1
 * when it was pulled well under the lowest one (it is closed).
 */
internal fun sheetLevelFor(height: Float, targets: FloatArray, velocity: Float): Int {
    if (height < targets[0] * 0.7f) return -1
    // At the peek already, a push down is the wish to close it: the finger often cannot go further down, the bar of the screen is there.
    if (height <= targets[0] * 1.15f && velocity > 600f) return -1
    val projected = height - velocity * 0.12f
    return targets.indices.minBy { kotlin.math.abs(targets[it] - projected) }
}

/**
 * The sheet of the map (one for place, results and route): it rises from the bottom, has three heights that the handle drags between (the last is
 * remembered by the caller in [level]) and, with [onDismiss], closes when it is pulled under the lowest. [onHeight] tells the screen how much of the
 * map the sheet covers, so the buttons and the credit stay above it.
 */
@Composable
internal fun BoxScope.MapSheet(
    level: Int, onLevel: (Int) -> Unit, onHeight: (Float) -> Unit, onDismiss: (() -> Unit)?, side: Boolean = false, atEnd: Boolean = false,
    /** The small name that stays at the top when the large one has scrolled away (MG29). */
    stickyTitle: String? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val reduced = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The sheet settles with a small bounce and a tick of touch at each height (MG28); with reduced motion it just goes there.
    fun <T> settle(): androidx.compose.animation.core.AnimationSpec<T> = if (reduced) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(0.72f, androidx.compose.animation.core.Spring.StiffnessMediumLow)
    BoxWithConstraints(Modifier.matchParentSize()) {
        val total = constraints.maxHeight.toFloat()
        val targets = remember(total, density.density) { sheetTargets(total, density.density) }
        val height = remember { Animatable(if (reduced) targets[level.coerceIn(0, 2)] else 0f) }
        LaunchedEffect(level, targets) { if (reduced) height.snapTo(targets[level.coerceIn(0, 2)]) else height.animateTo(targets[level.coerceIn(0, 2)], settle()) }
        // A column at the side covers no part of the bottom: the buttons need not rise.
        SideEffect { onHeight(if (side) 0f else height.value) }
        DisposableEffect(Unit) { onDispose { onHeight(0f) } }
        val drag = rememberDraggableState { delta -> scope.launch { height.snapTo((height.value - delta).coerceIn(targets[0] * 0.4f, targets[2])) } }
        Column(
            Modifier.align(if (side) (if (atEnd) Alignment.BottomEnd else Alignment.BottomStart) else Alignment.BottomCenter)
                .then(if (side) Modifier.width(minOf(400.dp, maxWidth * 0.6f)).border(1.dp, colors.subtle) else Modifier.fillMaxWidth()).height(with(density) { height.value.toDp() })
                .background(colors.background)
                .drawBehind { drawRect(accent, size = Size(size.width, 2.dp.toPx())) }
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("maps:sheet"),
        ) {
            Box(
                Modifier.fillMaxWidth().height(28.dp).testTag("maps:sheet:handle").draggable(
                    drag, Orientation.Vertical,
                    onDragStopped = { velocity ->
                        val l = sheetLevelFor(height.value, targets, velocity)
                        if (l < 0 && onDismiss != null) onDismiss() else {
                            val t = l.coerceAtLeast(0)
                            if (t != level) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onLevel(t); height.animateTo(targets[t], settle())
                        }
                    },
                ),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.width(40.dp).height(4.dp).background(colors.subtle)) }
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 12.dp), content = content)
                if (stickyTitle != null) StickyTitle(scroll, stickyTitle, with(density) { 64.dp.toPx() })
                // A soft edge at the bottom while there is more below: the content goes on, the sheet is not cut off.
                val more by remember { androidx.compose.runtime.derivedStateOf { scroll.canScrollForward } }
                if (more) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(16.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, colors.background))))
            }
        }
    }
}

/** The small name at the top of the sheet, shown once the large one has gone up under it (it reads the scroll itself, so only it is drawn again as the sheet scrolls). */
@Composable
private fun BoxScope.StickyTitle(scroll: androidx.compose.foundation.ScrollState, text: String, from: Float) {
    if (scroll.value < from) return
    Column(Modifier.align(Alignment.TopStart).fillMaxWidth().background(LocalMetroColors.current.background).testTag("maps:sheet:sticky")) {
        MetroText(text, size = MapsStyle.T16.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(LocalAccent.current))
    }
}

/** A square button with a drawn sign, as large as a finger needs. */
@Composable
internal fun SquareButton(mark: Mark, description: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).metroPress(onClick = onClick).testTag(tag).semantics(mergeDescendants = true) { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { MarkIcon(mark, 22.dp) }
}

/** The title of a sheet in large light type, what is under it, and the button that closes it. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun SheetHeader(title: String, sub: String?, closeDescription: String, onClose: () -> Unit, titleSize: Int = MapsStyle.T32, aside: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            // The time of a route is the largest thing there (MG62) with the arrival in light type beside it.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.Bottom) {
                MetroText(title, size = titleSize.sp, maxLines = 2, tabular = true, modifier = Modifier.testTag("maps:sheet:title"))
                if (aside != null) MetroText(aside, size = MapsStyle.T20.sp, maxLines = 2, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(bottom = 6.dp).testTag("maps:sheet:aside"))
            }
            if (!sub.isNullOrBlank()) PageNote(sub)
        }
        SquareButton(Mark.Close, closeDescription, "maps:sheet:close", onClick = onClose)
    }
}

// --- place

/** What the card of a place can do; the screen does it. */
internal class PlaceActions(
    val onRoute: (Travel) -> Unit, val onStop: () -> Unit, val onStart: () -> Unit, val onSave: () -> Unit, val onEdit: () -> Unit,
    val onHome: () -> Unit, val onWork: () -> Unit, val onPark: () -> Unit, val onForgetCar: () -> Unit, val onOpen: () -> Unit,
    val onCall: (String) -> Unit, val onWeb: (String) -> Unit, val onMail: (String) -> Unit, val onShareImage: () -> Unit, val onChange: (Place) -> Unit,
    /** A kind of place asked around this place (not around you). */
    val onAround: (Nearby) -> Unit = {},
    /** A saved place near this one was touched. */
    val onNear: (Place) -> Unit = {},
)

/** The public transport place of the selector: shown only when the screen hands one over (its own session fills it). */
internal class TransitSlot(val selected: Boolean, val onClick: () -> Unit)

/**
 * The ways of getting there as signs, the one in use filled with the accent. [times] is the time of the trip for each (under the sign, when it was asked for);
 * [transit] adds a fourth place for public transport, left out while the screen gives none.
 */
@Composable
internal fun ModeSelector(travel: Travel, onTravel: (Travel) -> Unit, times: Map<Travel, String> = emptyMap(), transit: TransitSlot? = null) {
    val accent = LocalAccent.current
    val colors = LocalMetroColors.current
    @Composable
    fun Slot(on: Boolean, kind: String, description: String, tag: String, time: String?, onClick: () -> Unit, modifier: Modifier) {
        Column(
            modifier.heightIn(min = 48.dp).background(if (on) accent else colors.subtle.copy(alpha = 0.18f)).metroPress(onClick = onClick)
                .testTag(tag).semantics(mergeDescendants = true) { contentDescription = description + (time?.let { ", $it" } ?: ""); role = Role.RadioButton; selected = on }.padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Glyph(kind, 28.dp, if (on) onAccent() else colors.foreground)
            if (time != null) MetroText(time, size = 12.sp, maxLines = 1, color = if (on) onAccent() else colors.subtle)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Triple(Travel.Car, "car", R.string.mp_car), Triple(Travel.Bike, "bike", R.string.mp_bike), Triple(Travel.Foot, "foot", R.string.mp_foot)).forEach { (t, kind, label) ->
            Slot(t == travel && transit?.selected != true, kind, stringResource(label), "maps:" + t.name.lowercase(), times[t], { onTravel(t) }, Modifier.weight(1f))
        }
        if (transit != null) Slot(transit.selected, "transit", stringResource(R.string.mp3_transit), "maps:transit", null, transit.onClick, Modifier.weight(1f))
    }
}

/** The colors of a place as a row of squares: the first is the accent. */
@Composable
internal fun ColorRow(selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MAP_COLORS.forEachIndexed { i, c ->
            Box(
                Modifier.size(40.dp).background(if (i == 0) LocalAccent.current else Color(c)).metroPress(onClick = { onPick(i) }).testTag("maps:color:$i"),
                contentAlignment = Alignment.Center,
            ) { if (selected == i) MetroText("✓", size = 22.sp, color = Color.White) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.PlaceSheetContent(
    place: Place, address: String?, saved: Boolean, isParked: Boolean, isHome: Boolean, isWork: Boolean, here: Place?, miles: Boolean, travel: Travel, onTravel: (Travel) -> Unit,
    actions: PlaceActions, onCopy: (String) -> Unit, onShare: () -> Unit, onClose: () -> Unit, transit: TransitSlot? = null,
    /** The names of the lists of saved places (a saved place is put in one with a touch) and whether the voice note is on (see [PlaceMediaSection]). */
    lists: List<String> = emptyList(), voiceNotes: Boolean = false,
    /** The tiles of the map in use for the small map of the card (none: no small map), and whether the address is still on its way (shows grey squares in its place). */
    mini: MiniTiles? = null, loading: Boolean = false,
    /** The saved places within a kilometer of this one (the grid index of the store), nearest first. */
    nearSaved: List<Place> = emptyList(),
) {
    val context = LocalContext.current
    var format by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var around by remember { mutableStateOf(false) }
    val coordinates = when (format) {
        0 -> Geo.decimal(place.lat, place.lon)
        1 -> Geo.dms(place.lat, place.lon)
        else -> Geo.plusCode(place.lat, place.lon)
    }
    val meters = here?.let { Geo.distance(it.lat, it.lon, place.lat, place.lon) }
    val sub = listOfNotNull(
        stringResource(R.string.mp_home).takeIf { isHome }, stringResource(R.string.mp_work).takeIf { isWork },
        kindLabel(place.kind)?.let { stringResource(it) }, place.category.ifBlank { null },
        meters?.let { distanceText(it, miles = miles) },
    ).joinToString(" · ")
    SheetHeader(place.name, sub, stringResource(R.string.mp_close), onClose)
    val dial = PlaceText.phoneDial(place.phone)
    // Four large squares, which go to a second row when large text or a narrow screen leaves no room for four (MG32).
    ActionSquares(saved, dial != null, onRoute = { actions.onRoute(travel) }, onSave = { actions.onSave() }, onShare = onShare, onCall = { dial?.let { actions.onCall(it) } })
    // Grey squares while the address is on its way, for a few seconds at most (a server that does not answer leaves no square pulsing for ever).
    var waited by remember(place.lat, place.lon) { mutableStateOf(false) }
    LaunchedEffect(place.lat, place.lon) { kotlinx.coroutines.delay(6000); waited = true }
    if (loading && !waited) Column(Modifier.padding(top = 12.dp)) { SkeletonRows(2) }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlaceBanner(place, saved)
        // The time on foot is guessed from the straight line at once; the real one comes with the route.
        meters?.takeIf { it < 20_000 }?.let { PageNote(stringResource(R.string.mp2_walk_est, durationText(context, it / WALK_MS))) }
        if (place.hours.isNotBlank()) {
            OpenStatus(place.hours)
            HoursWeek(place.hours)
            PageNote(place.hours)
        }
        (address ?: place.detail.ifBlank { null })?.let { text -> InfoRow(Mark.Pin, text, "maps:address") { onCopy(text) } }
        if (dial != null) InfoRow(Mark.CallIn, place.phone, "maps:phone") { actions.onCall(dial) }
        // The site as its name only (the address is long and the touch opens all of it), in one line that shrinks to fit.
        PlaceText.webUrl(place.web)?.let { url -> InfoRow(Mark.Open, runCatching { java.net.URI.create(url).host }.getOrNull()?.removePrefix("www.") ?: url, "maps:web", oneLine = true) { actions.onWeb(url) } }
        if (place.mail.contains('@') && place.mail.none { it.isWhitespace() }) InfoRow(Mark.Mail, place.mail, "maps:mail") { actions.onMail(place.mail) }
        if (place.note.isNotBlank() && !saved) PageNote(place.note)
        // The small map of the place with the tiles already in use; a touch makes it taller (MG36).
        if (mini != null) { var tall by remember(place.lat, place.lon) { mutableStateOf(false) }; MiniMap(place, mini, tall) { tall = !tall } }
        // Distance and direction from where you are, small, and a touch copies it.
        if (here != null && meters != null) {
            val wind = PlaceText.wind(Geo.bearing(here.lat, here.lon, place.lat, place.lon), stringResource(R.string.mp2_compass8).split(','))
            val line = stringResource(R.string.mp2_away_dir, distanceText(meters, miles = miles), wind)
            PageNote(line, Modifier.fillMaxWidth().metroPress(onClick = { onCopy(line) }).testTag("maps:away"))
        }
        ModeSelector(travel, onTravel, transit = transit)
        // The kinds of place around this one, not around you: a touch asks the server and shows the answers on the map.
        PageChip(stringResource(R.string.mp9_around) + if (around) " ▲" else " ▼", around, "maps:around") { around = !around }
        if (around && nearSaved.isNotEmpty()) {
            PageNote(stringResource(R.string.mp41_near_saved))
            nearSaved.forEach { p -> PageChip(p.name + " · " + distanceText(Geo.distance(place.lat, place.lon, p.lat, p.lon), miles = miles), false, "maps:around:saved", Modifier.fillMaxWidth()) { actions.onNear(p) } }
        }
        if (around) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Nearby.entries.forEach { n -> PageChip(stringResource(n.label), false, "maps:around:${n.kind}") { actions.onAround(n) } }
        }
        // The coordinates are a small line; the chips change how they are written.
        PageNote(coordinates, Modifier.fillMaxWidth().metroPress(onClick = { onCopy(coordinates) }).testTag("maps:coords"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip("12.34", format == 0, "maps:fmt:0") { format = 0 }
            PageChip("DMS", format == 1, "maps:fmt:1") { format = 1 }
            PageChip("Plus", format == 2, "maps:fmt:2") { format = 2 }
        }
        // A saved place is changed here, with no other window: its color and its note.
        if (saved) {
            ColorRow(place.color) { actions.onChange(place.with(color = it)) }
            var note by remember(place.lat, place.lon) { mutableStateOf(place.note) }
            MetroTextField(note, { note = it.take(300); actions.onChange(place.with(note = it.take(300).trim())) }, stringResource(R.string.mp_note), Modifier.fillMaxWidth().testTag("maps:note"))
            if (lists.isNotEmpty()) {
                PageNote(stringResource(R.string.mp9_in_list))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    lists.forEach { name -> PageChip(name, place.category == name, "maps:inlist") { actions.onChange(place.with(category = if (place.category == name) "" else name)) } }
                }
            }
            PlaceMediaSection(place, voiceNotes)
        }
        if (address != null || place.hours.isNotBlank() || mini != null) OsmCredit { actions.onWeb(MapsTiles.CREDIT_PAGE) }
        Wide(stringResource(R.string.mail_more), tag = "maps:more") { more = !more }
        if (more) {
            Wide(stringResource(R.string.mp_add_stop)) { actions.onStop() }
            Wide(stringResource(R.string.mp_start_here)) { actions.onStart() }
            if (saved) Wide(stringResource(R.string.mp_edit)) { actions.onEdit() }
            Wide(stringResource(R.string.mp_set_home)) { actions.onHome() }
            Wide(stringResource(R.string.mp_set_work)) { actions.onWork() }
            Wide(stringResource(if (isParked) R.string.mp_forget_car else R.string.mp_park_here)) { if (isParked) actions.onForgetCar() else actions.onPark() }
            Wide(stringResource(R.string.mp2_share_image)) { actions.onShareImage() }
            Wide(stringResource(R.string.mp_open_other)) { actions.onOpen() }
        }
    }
}

/** A walking pace of 5 km/h, in meters a second. */
internal const val WALK_MS = 5000.0 / 3600.0

// --- results

/** The results that pass the filters on: close by (under 3 km of [from]), open now (only where the hours are known), and one kind. */
internal fun filterResults(results: List<Place>, from: Pair<Double, Double>?, near: Boolean, open: Boolean, kind: String?, now: java.util.Calendar = java.util.Calendar.getInstance()): List<Place> =
    results.filter { p ->
        (!near || from == null || Geo.distance(from.first, from.second, p.lat, p.lon) <= 3000.0) &&
            (!open || OpeningHours.openNow(p.hours, now) == true) && (kind == null || p.kind == kind)
    }

@Composable
internal fun ColumnScope.ResultsSheetContent(results: List<Place>, from: Pair<Double, Double>?, miles: Boolean, level: Int, onLevel: (Int) -> Unit, onPick: (Place) -> Unit, onClose: () -> Unit) {
    var near by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf<String?>(null) }
    // Made again when what they come from changes, not at every draw; the number of a row is looked up, not searched for in the whole list (a list of 40 rows was 800 comparisons).
    val shown = remember(results, from, near, open, kind, if (open) System.currentTimeMillis() / 60_000 else 0L) { filterResults(results, from, near, open, kind) }
    val kinds = remember(results) { results.map { it.kind }.filter { kindLabel(it) != null }.distinct() }
    val numbers = remember(results) { java.util.IdentityHashMap<Place, Int>().also { m -> results.forEachIndexed { i, p -> m[p] = i + 1 } } }
    SheetHeader(pluralStringResource(R.plurals.mp2_results, shown.size, shown.size), null, stringResource(R.string.mp_close), onClose)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // The list or the map: the map is the sheet at its lowest, so that the markers are all in view.
        PageChip(stringResource(R.string.mp2_view_list), level > 0, "maps:results:list") { onLevel(1) }
        PageChip(stringResource(R.string.mp2_view_map), level == 0, "maps:results:map") { onLevel(0) }
        if (from != null) PageChip(stringResource(R.string.mp2_f_near), near, "maps:results:near") { near = !near }
        if (results.any { it.hours.isNotBlank() }) PageChip(stringResource(R.string.mp2_hours_open), open, "maps:results:open") { open = !open }
        if (kinds.size > 1) kinds.forEach { k -> PageChip(stringResource(kindLabel(k)!!), kind == k, "maps:results:kind:$k") { kind = if (kind == k) null else k } }
    }
    if (shown.isEmpty()) {
        // The filters leave nothing: a sign, a sentence, and the way back to all of them (MG41).
        EmptyState("locate", stringResource(R.string.mg_empty_filters), stringResource(R.string.mg_empty_filters_action), "maps:results:empty") { near = false; open = false; kind = null }
        return
    }
    // "Near" (within a kilometer of you) and "Farther" (MG39), when both have something; the number of a row is that of its marker on the map (MG38).
    val (close, far) = remember(shown, from) { if (from == null) shown to emptyList() else shown.partition { Geo.distance(from.first, from.second, it.lat, it.lon) <= NEAR_METERS } }
    val split = close.isNotEmpty() && far.isNotEmpty()
    var row = 0
    listOf(R.string.mg_group_near to close, R.string.mg_group_far to far).forEach { (title, group) ->
        if (split) MetroText(stringResource(title), size = MapsStyle.T20.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp).testTag("maps:results:group"))
        group.forEach { p -> PlaceRow(p, from, miles, index = row++, number = numbers[p] ?: 0) { onPick(p) } }
    }
}

/** What "near" is in a list of results: one kilometer from where you are, in a straight line. */
internal const val NEAR_METERS = 1000.0

// --- route

/** What the card of a route can do; the screen does it. The last ones have a default so that a card can be drawn without them. */
internal class RouteActions(
    val onNavigate: () -> Unit, val onSave: () -> Unit, val onShareLink: () -> Unit, val onExport: () -> Unit, val onOpenInApp: () -> Unit,
    val onElevation: () -> Unit, val onClear: () -> Unit,
    val onShareImage: () -> Unit = {}, val onPrint: () -> Unit = {}, val onCopyText: () -> Unit = {},
    /** A touch on an instruction or on the arrows: the map goes to that step. */
    val onStep: (Int) -> Unit = {},
    /** The finger on the profile: the fraction (0 to 1) of the route it is at. */
    val onProbe: (Double) -> Unit = {},
    val onAnimate: () -> Unit = {},
    /** The drive made up: the same navigation, fed by an imagined position that runs along the route. */
    val onSimulate: () -> Unit = {},
)

/** What the card of a route shows besides the route itself: the way, the numbers for the estimates, the heights of each alternative and the step looked at. */
internal class RouteInfo(
    val travel: Travel = Travel.Car, val tuning: RouteTuning = RouteTuning(), val climbs: Map<Int, Pair<Double, Double>> = emptyMap(),
    val focusStep: Int = -1, val animating: Boolean = false, val editable: Boolean = false,
)

/** The summary in the sheet as Google has it: the time large, the road, the distance and the arrival under it, "Start" in the accent; below, the other routes, the heights, the instructions and the ways to keep or share it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.RouteSheetContent(
    routes: List<Route>, index: Int, arrive: String, heights: List<Double>?, elevation: Boolean, miles: Boolean,
    onIndex: (Int) -> Unit, actions: RouteActions, info: RouteInfo = RouteInfo(),
    /** What is added under the buttons: the colors of the line, the cost, the stops on the way, the trip kept (see JourneyRouteExtras). */
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val route = routes[index]
    val mainRoad = remember(route) { Trip.mainRoad(route.steps) }
    val via = mainRoad?.let { stringResource(R.string.mp3_via, it) }
    val sub = listOfNotNull(via, distanceText(route.meters, miles = miles)).joinToString(" · ")
    SheetHeader(durationText(context, route.seconds), sub, stringResource(R.string.mp_clear_route), actions.onClear, titleSize = if (LocalDensity.current.fontScale > 1.15f) MapsStyle.T32 else MapsStyle.T42, aside = stringResource(R.string.mp_arrive_at, arrive))
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MetroButton(stringResource(R.string.mp_navigate), Modifier.weight(1f).testTag("maps:navigate"), ButtonRole.Primary) { actions.onNavigate() }
        if (route.points.size > 1) MetroButton(stringResource(if (info.animating) R.string.mp3_preview_stop else R.string.mp3_preview), Modifier.weight(1f).testTag("maps:preview")) { actions.onAnimate() }
        if (route.steps.isNotEmpty()) MetroButton(stringResource(R.string.mp4_nav_simulate), Modifier.weight(1f).testTag("maps:simulate")) { actions.onSimulate() }
    }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        extra()
        // What the server says about the way, the points it had to move, and what it cannot know.
        val flags = remember(route) { Trip.notices(route) }
        val goes = listOfNotNull(
            stringResource(R.string.mp3_n_motorway).takeIf { flags and Step.MOTORWAY != 0 }, stringResource(R.string.mp3_n_toll).takeIf { flags and Step.TOLL != 0 },
            stringResource(R.string.mp3_n_ferry).takeIf { flags and Step.FERRY != 0 },
        )
        if (goes.isNotEmpty()) MetroText(stringResource(R.string.mp3_notice, goes.joinToString(", ")), size = 16.sp, maxLines = 3, color = LocalAccent.current, modifier = Modifier.testTag("maps:notice"))
        Trip.snapNotes(route.snaps).forEach { (i, m) ->
            val far = distanceText(m.toDouble(), miles = miles)
            PageNote(
                when (i) {
                    0 -> stringResource(R.string.mp3_snap_start, far)
                    route.snaps.lastIndex -> stringResource(R.string.mp3_snap_end, far)
                    else -> stringResource(R.string.mp3_snap_stop, i, far)
                },
            )
        }
        if (info.travel == Travel.Car) PageNote(stringResource(if (info.tuning.marginPct > 0) R.string.mp3_traffic_margin else R.string.mp3_traffic, info.tuning.marginPct))
        if (info.editable) PageNote(stringResource(R.string.mp3_drag_note))
        if (routes.size > 1) routes.forEachIndexed { i, alt -> AlternativeRow(alt, i, i == index, info.climbs[i], miles) { onIndex(i) } }
        if (elevation) {
            if (heights == null) Wide(stringResource(R.string.mp_elevation_show)) { actions.onElevation() } else {
                val (up, down) = remember(heights) { Geo.climb(heights) }
                PageNote(stringResource(R.string.mp_climb, distanceText(up, miles = miles), distanceText(down, miles = miles)) + " · " + stringResource(R.string.mp3_slope_max, Trip.maxSlope(heights, route.meters)))
                ElevationProfile(heights, route.meters, info.travel != Travel.Car, miles, actions.onProbe)
            }
        }
        // Calories on foot and by bike, fuel by car, and the CO2 of the four ways: estimates, said so.
        Trip.kcal(info.travel, route.seconds, info.tuning)?.let { if (route.seconds > 0) PageNote(stringResource(R.string.mp3_kcal, it)) }
        if (info.travel == Travel.Car && info.tuning.litersPer100 > 0) {
            val liters = String.format(java.util.Locale.getDefault(), "%.1f", Trip.liters(route.meters, info.tuning))
            PageNote(
                if (info.tuning.price > 0) stringResource(R.string.mp3_fuel_cost, liters, String.format(java.util.Locale.getDefault(), "%.2f", Trip.liters(route.meters, info.tuning) * info.tuning.price))
                else stringResource(R.string.mp3_fuel, liters),
            )
        }
        PageNote(stringResource(R.string.mp3_co2, Trip.gramsText(Trip.co2Car(route.meters, info.tuning)), Trip.gramsText(Trip.co2Transit(route.meters))))
        if (route.steps.isNotEmpty()) {
            StepPreview(route.steps, info.focusStep, actions.onStep)
            remember(route) { Trip.rows(route.steps) }.forEach { row -> StepRowView(row, info.focusStep, miles) { actions.onStep(row.index) } }
        }
        Wide(stringResource(R.string.mp_route_save)) { actions.onSave() }
        Wide(stringResource(R.string.mp_route_link)) { actions.onShareLink() }
        Wide(stringResource(R.string.mp_route_gpx)) { actions.onExport() }
        Wide(stringResource(R.string.mp_route_in_app)) { actions.onOpenInApp() }
        Wide(stringResource(R.string.mp3_share_image)) { actions.onShareImage() }
        if (route.steps.isNotEmpty()) {
            Wide(stringResource(R.string.mp3_print)) { actions.onPrint() }
            Wide(stringResource(R.string.mp3_copy_text)) { actions.onCopyText() }
        }
    }
}

/** The words of one instruction, in the language of the app: the turn, then the road with its number ("on Via Aurelia · SS1"). */
/** The words of a step; [spoken] is for the voice (the exit of a roundabout as an ordinal in the language's own form). */
internal fun stepText(context: Context, s: Step, spoken: Boolean = false): String {
    val r = context.resources
    val base = when (s.type) {
        "depart" -> r.getString(R.string.mp_step_depart)
        "arrive" -> r.getString(R.string.mp_step_arrive)
        "park" -> r.getString(R.string.mp10_step_park)
        "roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary" -> if (s.exit > 0 && spoken) Speech.icu(context, R.string.mt3_say_exit, s.exit) else r.getString(if (s.exit > 0) R.string.mp_step_roundabout_exit else R.string.mp_step_roundabout, s.exit)
        else -> when (s.modifier) {
            "left" -> r.getString(R.string.mp_step_left)
            "right" -> r.getString(R.string.mp_step_right)
            "slight left" -> r.getString(R.string.mp_step_slight_left)
            "slight right" -> r.getString(R.string.mp_step_slight_right)
            "sharp left" -> r.getString(R.string.mp_step_sharp_left)
            "sharp right" -> r.getString(R.string.mp_step_sharp_right)
            "uturn" -> r.getString(R.string.mp_step_uturn)
            else -> r.getString(R.string.mp_step_continue)
        }
    }
    val road = listOf(s.name, s.ref).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    return if (road.isEmpty() || s.type == "arrive") base else base + " " + r.getString(R.string.mp_step_on, road)
}
