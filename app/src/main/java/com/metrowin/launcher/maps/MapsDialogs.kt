package com.metrowin.launcher.maps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.SwipeRow
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** The colors a favorite may have: index 0 is the accent of the launcher, the others are fixed. */
internal val MAP_COLORS = intArrayOf(0, MapsStyle.Red, MapsStyle.Green, MapsStyle.Cobalt, MapsStyle.Orange, MapsStyle.Violet)

/** The text of a length: meters under a kilometer, else kilometers with one decimal; feet and miles when [miles]. */
internal fun distanceText(meters: Double, locale: Locale = Locale.getDefault(), miles: Boolean = false): String = when {
    miles && meters < 161 -> String.format(locale, "%d ft", (meters * 3.28084).toInt())
    miles -> String.format(locale, "%.1f mi", meters / 1609.344)
    meters < 1000 -> String.format(locale, "%d m", meters.toInt())
    else -> String.format(locale, "%.1f km", meters / 1000)
}

internal fun kindLabel(kind: String): Int? = when (kind) {
    "place", "boundary" -> R.string.mp_kind_place
    "highway" -> R.string.mp_kind_road
    "amenity" -> R.string.mp_kind_service
    "shop" -> R.string.mp_kind_shop
    "tourism" -> R.string.mp_kind_tourism
    "railway", "public_transport", "aeroway" -> R.string.mp_kind_transport
    "natural", "waterway" -> R.string.mp_kind_nature
    "leisure" -> R.string.mp_kind_leisure
    "pharmacy" -> R.string.mp_near_pharmacy
    "fuel" -> R.string.mp_near_fuel
    "food" -> R.string.mp_near_food
    "atm" -> R.string.mp_near_atm
    "parking" -> R.string.mp2_kind_parking
    "charge" -> R.string.mp9_near_charge
    "supermarket" -> R.string.mp9_near_supermarket
    "post" -> R.string.mp9_near_post
    "hospital" -> R.string.mp9_near_hospital
    "cafe" -> R.string.mp9_near_cafe
    "hotel" -> R.string.mp9_near_hotel
    "toilets" -> R.string.mp9_near_toilets
    "home" -> R.string.mp_home
    "work" -> R.string.mp_work
    "building", "office" -> R.string.mp_kind_building
    else -> null
}

/** The one action of a [Panel] besides "Close" (MG45). */
internal class PanelAction(val text: String, val tag: String? = null, val onClick: () -> Unit)

/** A window of the map: [content], then "Close", with the one [action] of the window (if it has one) at its side; one over the other with large text, where half a width is too little for the words. */
@Composable
internal fun Panel(onClose: () -> Unit, title: String? = null, action: PanelAction? = null, content: @Composable ColumnScope.() -> Unit) {
    DialogFrame(onCancel = onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { MetroText(it, size = MapsStyle.T24.sp, maxLines = 3) }
            content()
            val close = stringResource(R.string.mp_close)
            if (action == null) MetroButton(close, Modifier.fillMaxWidth()) { onClose() }
            else if (LocalDensity.current.fontScale > 1.15f) {
                Wide(action.text, ButtonRole.Primary, action.tag) { action.onClick() }
                MetroButton(close, Modifier.fillMaxWidth().heightIn(min = TOUCH)) { onClose() }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(action.text, Modifier.weight(1f).heightIn(min = TOUCH).let { if (action.tag != null) it.testTag(action.tag) else it }, ButtonRole.Primary) { action.onClick() }
                MetroButton(close, Modifier.weight(1f).heightIn(min = TOUCH)) { onClose() }
            }
        }
    }
}

@Composable
internal fun Wide(text: String, role: ButtonRole = ButtonRole.Normal, tag: String? = null, onClick: () -> Unit) =
    MetroButton(text, Modifier.fillMaxWidth().heightIn(min = TOUCH).let { if (tag != null) it.testTag(tag) else it }, role, onClick)

/** The least size of anything that is touched in Maps, each way (MT93, the 48 dp of the rule of Android). */
internal val TOUCH = MapsStyle.TOUCH_DP.dp

/** A choice of the page of the map: the chip of the launcher, but never under [TOUCH] high (the chip of the pages of settings is a little lower than a finger needs). */
@Composable
internal fun PageChip(text: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    com.metrowin.launcher.ui.pages.PageChip(text, selected, tag, modifier.heightIn(min = TOUCH), onClick)

/** The color of a place: the one the user gave it, else that of its kind (the color of its marker among the results), else [fallback]. */
internal fun placeColor(place: Place, fallback: Int): Int = if (place.color != 0) MAP_COLORS[place.color.coerceIn(0, MAP_COLORS.lastIndex)] else MapsStyle.kindColor(place.kind, fallback)

/**
 * A square of the color of the place with the sign of its kind, or the letter that stands for it: the tile of Metro. With a [number] (a result of a search) the square has the color
 * and the number of its marker on the map (MG38); the letters take black or white by the color (MG96).
 */
@Composable
internal fun KindTile(place: Place, size: Int = 40, number: Int? = null) {
    val accent = LocalAccent.current.toArgb()
    val color = if (number != null) placeColor(place, MapsStyle.Cobalt) else if (place.color == 0) accent else placeColor(place, accent)
    val ink = Color(MapsStyle.ink(color))
    Box(Modifier.size(size.dp).background(Color(color)), contentAlignment = Alignment.Center) {
        if (number != null) MetroText(number.toString(), size = (size / 2).sp, color = ink, maxLines = 1)
        else if (hasGlyph(place.kind)) Glyph(place.kind, (size * 0.62f).dp, ink)
        else MetroText(place.name.ifBlank { "·" }.take(1).uppercase(), size = (size / 2).sp, color = ink)
    }
}

/** Whether the rows of the lists come in one after the other (MG40, the option "Cascade"). */
internal val LocalCascade = androidx.compose.runtime.staticCompositionLocalOf { true }

/** A row that comes in with a small scale and fade, a little after the one above it; with "reduce animations" it is simply there. */
@Composable
internal fun Modifier.appear(index: Int): Modifier {
    if (LocalReduceMotion.current || !LocalCascade.current) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(minOf(index, 8) * 35L); progress.animateTo(1f, MapsMotion.spec(false)) }
    return graphicsLayer { alpha = progress.value; scaleX = 0.92f + 0.08f * progress.value; scaleY = 0.92f + 0.08f * progress.value }
}

/** Grey bars where the rows will be: what shows while the answer is on its way (not a spinner, not "wait"). */
@Composable
internal fun SkeletonRows(count: Int = 3) {
    val pulse = rememberInfiniteTransition(label = "skeleton").animateFloat(0.12f, 0.28f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "skeleton")
    val reduced = LocalReduceMotion.current
    val grey = LocalMetroColors.current.subtle.copy(alpha = if (reduced) 0.2f else pulse.value)
    Column(Modifier.fillMaxWidth().testTag("maps:skeleton"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(grey))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth(0.6f).height(14.dp).background(grey))
                    Box(Modifier.fillMaxWidth(0.9f).height(10.dp).background(grey))
                }
            }
        }
    }
}

/** The kind and the address (or the list) under a name, as a line. */
internal fun placeLine(kind: String?, place: Place) = listOfNotNull(kind, place.category.ifBlank { null }, place.detail.ifBlank { null }).joinToString(" · ")

/**
 * Two lines and a distance: the sign of the kind on the left, the name (the words that were searched for [highlight]ed) and under it the kind
 * and the address in grey, the distance on the right. The row is as high as a finger needs, or lower with the option for compact lists.
 */
@Composable
internal fun PlaceRow(place: Place, from: Pair<Double, Double>?, miles: Boolean, highlight: String = "", index: Int = 0, number: Int? = null, onClick: () -> Unit) {
    val compact = LocalMapsLook.current.compact
    val line = placeLine(kindLabel(place.kind)?.let { stringResource(it) }, place)
    Row(
        Modifier.fillMaxWidth().appear(index).metroPress(onClick = onClick).heightIn(min = if (compact) 48.dp else 64.dp).padding(vertical = if (compact) 2.dp else 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        KindTile(place, if (compact) 36 else 40, number)
        Column(Modifier.weight(1f)) {
            MetroText(place.name, size = MapsStyle.T20.sp, weight = FontWeight.SemiBold, maxLines = if (LocalDensity.current.fontScale > 1.15f) Int.MAX_VALUE else 2, highlight = highlight)
            if (line.isNotEmpty()) PageNote(line, Modifier)
        }
        from?.let { MetroText(distanceText(Geo.distance(it.first, it.second, place.lat, place.lon), miles = miles), size = 15.sp, maxLines = 1, color = LocalMetroColors.current.subtle) }
    }
}

// --- search

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchDialog(
    store: MapsStore, favorites: List<Place>, home: Place?, work: Place?, here: Place?, box: DoubleArray, miles: Boolean, initial: String, dictation: Boolean,
    onDictate: () -> Unit, onNearby: (Nearby) -> Unit, onPick: (Place) -> Unit, onShowAll: (List<Place>, String) -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var text by remember { mutableStateOf(initial) }
    var found by remember { mutableStateOf<List<Place>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf<(() -> List<Place>?)?>(null) }
    var recents by remember { mutableStateOf(store.recentsByUse()) }
    var before by remember { mutableStateOf<List<String>?>(null) }
    val history = store.on(MapsOption.History)
    val language = Locale.getDefault().toLanguageTag()
    val from = here?.let { it.lat to it.lon }

    // A search that starts while another is on its way calls the first off (MT23).
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun run(block: () -> List<Place>?) {
        again = block
        job[0]?.cancel()
        job[0] = scope.launch {
            busy = true
            val result = netIo { block() }
            found = result
            failed = result == null
            busy = false
        }
    }
    fun go() {
        val query = text.trim()
        if (query.length < 2) return
        // A pair of numbers, degrees or a Plus Code is a place by itself: no network.
        // A short Plus Code ("9G8F+6X") is read near the middle of the map.
        Geo.parse(query, (box[1] + box[3]) / 2, (box[0] + box[2]) / 2)?.let { (lat, lon) -> return onPick(Place(Geo.decimal(lat, lon), lat, lon)) }
        if (history) { store.addRecent(query); recents = store.recentsByUse() }
        val servers = store.servers
        run { MapsNet.search(query, language, box, servers) }
    }
    LaunchedEffect(Unit) { if (initial.isNotBlank()) go() }
    val needle = text.trim()
    val local = if (needle.isEmpty()) favorites.take(4) else favorites.filter { it.name.contains(needle, true) || it.category.contains(needle, true) }.take(4)
    val past = if (needle.isEmpty()) recents else recents.filter { it.contains(needle, true) && !it.equals(needle, true) }.take(4)

    Panel(onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MetroTextField(text, { text = it.take(100); job[0]?.cancel(); busy = false; if (found != null) { found = null; failed = false } }, stringResource(R.string.mp_search_hint), Modifier.weight(1f).testTag("maps:search"), onSearch = ::go)
            // The field has its own cross: the microphone takes the place beside it while it is empty.
            if (text.isEmpty() && dictation) GlyphButton("mic", stringResource(R.string.mp2_dictate), "maps:search:mic", onClick = onDictate)
        }
        if (busy) SkeletonRows()
        if (found == null && !busy) {
            if (here != null && needle.isEmpty()) {
                PageNote(stringResource(R.string.mp_near_title))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Nearby.entries.forEach { n -> PageChip(stringResource(n.label), false, "maps:near:${n.name}") { onNearby(n) } }
                }
            }
            if (needle.isEmpty()) listOfNotNull(home?.with(kind = "home"), work?.with(kind = "work")).forEachIndexed { i, p -> PlaceRow(p, from, miles, index = i) { onPick(p) } }
            local.forEachIndexed { i, p -> PlaceRow(p, from, miles, needle, i) { onPick(p) } }
            past.forEach { q ->
                SwipeRow(
                    onRight = { before = recents; store.removeRecent(q); recents = store.recentsByUse() }, rightLabel = stringResource(R.string.mp2_remove), rightColor = LocalAccent.current,
                    onLeft = { before = recents; store.removeRecent(q); recents = store.recentsByUse() }, leftLabel = stringResource(R.string.mp2_remove), leftColor = LocalAccent.current,
                ) {
                    Row(Modifier.fillMaxWidth().background(LocalMetroColors.current.background).metroPress(onClick = { text = q; go() }).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MarkIcon(Mark.Clock, 20.dp)
                        MetroText(q, size = 18.sp, maxLines = 1)
                    }
                }
            }
            before?.let { old ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PageNote(stringResource(R.string.mp2_removed), Modifier.weight(1f))
                    PageChip(stringResource(R.string.mp2_undo), false, "maps:recent:undo") { store.setRecents(old); recents = old; before = null }
                }
            }
            if (history && recents.isNotEmpty() && needle.isEmpty()) Wide(stringResource(R.string.mp_history_clear)) { store.clearRecents(); recents = emptyList(); before = null }
        }
        if (failed) {
            PageNote(stringResource(R.string.mp_search_failed))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                again?.let { retry -> PageChip(stringResource(R.string.mp2_retry), true, "maps:search:retry") { run(retry) } }
                PageChip(stringResource(R.string.mp2_search_mine), false, "maps:search:mine") { failed = false }
            }
        }
        if (found?.isEmpty() == true) {
            EmptyState("locate", stringResource(R.string.mp_none), tag = "maps:search:empty")
            PageNote(stringResource(R.string.mp2_no_results_tips))
        }
        found?.takeIf { it.isNotEmpty() }?.let { list ->
            if (list.size > 1) Wide(stringResource(R.string.mp_show_all)) { onShowAll(list, needle) }
            val state = rememberLazyListState()
            // The keyboard goes away as soon as the list is moved.
            LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) keyboard?.hide() }
            LazyColumn(Modifier.heightIn(max = 320.dp), state) { itemsIndexed(list) { i, p -> PlaceRow(p, from, miles, needle, i) { onPick(p) } } }
        }
    }
}

@Composable
internal fun EditPlaceDialog(place: Place, onSave: (Place) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf(place.name) }
    var note by remember { mutableStateOf(place.note) }
    var category by remember { mutableStateOf(place.category) }
    var color by remember { androidx.compose.runtime.mutableIntStateOf(place.color) }
    Panel(
        onClose, stringResource(R.string.mp_edit),
        PanelAction(stringResource(R.string.mp_save_changes), "maps:edit:save") { onSave(place.with(name = name.trim().ifBlank { place.name }, note = note.trim(), color = color, category = category.trim())) },
    ) {
        MetroTextField(name, { name = it.take(80) }, stringResource(R.string.mp_name), Modifier.fillMaxWidth())
        MetroTextField(note, { note = it.take(300) }, stringResource(R.string.mp_note), Modifier.fillMaxWidth())
        MetroTextField(category, { category = it.take(30) }, stringResource(R.string.mp_category), Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MAP_COLORS.forEachIndexed { i, c ->
                Box(
                    Modifier.size(40.dp).background(if (i == 0) LocalAccent.current else Color(c)).metroPress(onClick = { color = i }).testTag("maps:color:$i"),
                    contentAlignment = Alignment.Center,
                ) { if (color == i) MetroText("✓", size = 22.sp, color = Color.White) }
            }
        }
    }
}

// --- offline

@Composable
internal fun OfflineDialog(
    files: List<File>, selected: String, useFile: Boolean, fallback: Boolean, cacheBytes: Long, cacheMb: Int,
    onSelect: (String?) -> Unit, onFallback: (Boolean) -> Unit, onImport: () -> Unit, onDelete: (File) -> Unit, onRename: (File, String) -> Unit,
    onCacheLimit: (Int) -> Unit, onPurgeOld: () -> Unit, onClearCache: () -> Unit, onLink: (String) -> Unit, onClose: () -> Unit,
) {
    var renaming by remember { mutableStateOf<File?>(null) }
    var newName by remember { mutableStateOf("") }
    // The cross asks first (a map imported is not in any backup): the second touch on the same one deletes.
    var sure by remember { mutableStateOf<File?>(null) }
    val removeLabel = stringResource(R.string.mp2_remove)
    Panel(onClose, stringResource(R.string.mp_offline)) {
        PageNote(stringResource(R.string.mp_offline_hint))
        PageNote(stringResource(R.string.mp_offline_raster))
        Wide(stringResource(R.string.mp_import), ButtonRole.Primary, "maps:import") { onImport() }
        files.forEach { f ->
            val on = useFile && f.name == selected
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                MetroText(f.nameWithoutExtension, size = 18.sp, maxLines = 2)
                PageNote("${f.length() / (1024 * 1024)} MB")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageChip(stringResource(if (on) R.string.mp_file_in_use else R.string.mp_file_use), on, "maps:file:use") { onSelect(if (on) null else f.name) }
                    PageChip(stringResource(R.string.mp_file_rename), false, "maps:file:rename") { renaming = f; newName = f.nameWithoutExtension }
                    PageChip(if (sure == f) removeLabel else "✕", sure == f, "maps:file:delete", Modifier.semantics { contentDescription = removeLabel }) { if (sure == f) { sure = null; onDelete(f) } else sure = f }
                }
            }
        }
        renaming?.let { f ->
            MetroTextField(newName, { newName = it.take(60) }, stringResource(R.string.mp_name), Modifier.fillMaxWidth())
            Wide(stringResource(R.string.mp_save_changes)) { onRename(f, newName); renaming = null }
        }
        if (files.isNotEmpty()) MetroToggle(stringResource(R.string.mp_opt_fallback), fallback, onFallback)
        PageNote(stringResource(R.string.mp_cache_used, cacheBytes / (1024 * 1024), cacheMb))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(50, 120, 250, 500).forEach { mb -> PageChip("$mb MB", cacheMb == mb, "maps:cache:$mb") { onCacheLimit(mb) } }
        }
        Wide(stringResource(R.string.mp_cache_old)) { onPurgeOld() }
        Wide(stringResource(R.string.mp_clear_cache)) { onClearCache() }
        PageNote(stringResource(R.string.mp_sources))
        Wide("OpenStreetMap wiki: MBTiles") { onLink("https://wiki.openstreetmap.org/wiki/MBTiles") }
        Wide("Mobile Atlas Creator") { onLink("https://mobac.sourceforge.io/") }
    }
}

// --- layers, options, servers, privacy

@Composable
internal fun LayersDialog(
    style: MapStyle, hiking: Boolean, mine: Boolean, live: Boolean?, onStyle: (MapStyle) -> Unit, onHiking: (Boolean) -> Unit, onMine: (Boolean) -> Unit, onClose: () -> Unit,
    onLive: (Boolean) -> Unit = {},
    /** The stops of public transport on the map (null when public transport is off): the same switch as the button beside the map style. */
    stops: Boolean? = null, onStops: (Boolean) -> Unit = {},
    /** The card "Stop here" of Explore, shown with public transport on. */
    sheet: Boolean = true, onSheet: (Boolean) -> Unit = {},
) {
    Panel(onClose, stringResource(R.string.mp_layers)) {
        MapStyle.entries.forEach { s -> PageChip(stringResource(s.label), style == s, "maps:style:${s.id}", Modifier.fillMaxWidth()) { onStyle(s) } }
        MetroToggle(stringResource(R.string.mp_hiking), hiking, onHiking)
        MetroToggle(stringResource(R.string.mp4_layer_tracks), mine, onMine)
        if (mine) PageNote(stringResource(R.string.mp4_layer_tracks_note))
        // Public transport on: the vehicles that move (they ask Transitous for the box of the map every minute, so the layer starts off).
        if (stops != null) MetroToggle(stringResource(R.string.mp14_opt_stops), stops, onStops)
        if (stops != null) MetroToggle(stringResource(R.string.mp14_opt_sheet), sheet, onSheet)
        if (live != null) {
            MetroToggle(stringResource(R.string.mp11_live_layer), live, onLive)
            if (live) PageNote(stringResource(R.string.mp11_live_note))
        }
        PageNote(stringResource(R.string.mp_layers_note))
    }
}

/** The options that send something out of the phone (to the servers of public transport, of the search, of the heights, or to the voice service): the page marks them with a sign (MG88). */
internal val MapsOption.sendsData: Boolean
    get() = this in setOf(
        MapsOption.PublicTransit, MapsOption.TransitLive, MapsOption.TransitStops, MapsOption.NewsNotice, MapsOption.RouteExtras, MapsOption.ModeTimes, MapsOption.Dictation, MapsOption.Reverse, MapsOption.Elevation,
    )

/** The sign a group is known by (MG87): a [Glyph] kind. */
private fun MapsGroup.sign() = when (this) {
    MapsGroup.Look -> "look"; MapsGroup.Data -> "data"; MapsGroup.Route -> "car"; MapsGroup.Nav -> "arrow"; MapsGroup.Transit -> "transit"; MapsGroup.Privacy -> "lock"
}

/**
 * A switch of the options. With large text, or while the options are searched (the words found are lit), the label goes across the whole width and the switch sits under it: beside the switch
 * a long word of a long language (German, Portuguese) has too little room and would break (the shared [MetroToggle] is left as it is, the other screens keep it). An option that sends data
 * has the orange sign of warning in front (MG88).
 */
@Composable
private fun OptionSwitch(label: String, checked: Boolean, warn: Boolean, highlight: String, onChange: (Boolean) -> Unit) {
    val sends = stringResource(R.string.mg_sends)
    val sign = @Composable { Box(Modifier.semantics { contentDescription = sends }) { Glyph("alert", 24.dp, Color(MapsStyle.Orange)) } }
    if (LocalDensity.current.fontScale <= 1.15f && highlight.isBlank()) {
        if (!warn) return MetroToggle(label, checked, onChange)
        return Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { sign(); MetroToggle(label, checked, onChange, Modifier.weight(1f)) }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth().pointerInput(checked) { detectTapGestures { onChange(!checked) } }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (warn) sign()
            MetroText(label, size = MapsStyle.T20.sp, highlight = highlight, modifier = Modifier.weight(1f))
        }
        MetroToggle("", checked, onChange)
    }
}

/**
 * Every switch of the map, in six short groups; what has a window of its own (times and fuel, the drive, the servers, what is sent) is a button in the group it belongs to. Each group has a large
 * title in the accent with its sign and how many of its switches are on (MG86, MG87); a field at the top searches the options (MG89).
 */
@Composable
internal fun OptionsDialog(
    store: MapsStore, onPrefs: () -> Unit, onNavPrefs: () -> Unit, onServers: () -> Unit, onPrivacy: () -> Unit, onGuide: () -> Unit, onChanged: () -> Unit, onClose: () -> Unit,
    onChips: () -> Unit = {}, onCity: () -> Unit = {}, onData: () -> Unit = {}, onHealth: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val needle = query.trim()
    val accent = LocalAccent.current
    // The words are matched against what the screen shows: the label of the option, then the name of its group (all of a group whose name matches).
    val labels = MapsOption.entries.associateWith { stringResource(it.label) }
    Panel(onClose, stringResource(R.string.mp_options)) {
        MetroTextField(query, { query = it.take(40) }, stringResource(R.string.mg_opt_find), Modifier.fillMaxWidth().testTag("maps:opt:find"))
        MapsGroup.entries.forEach { g ->
            val title = stringResource(g.label)
            val all = MapsOption.entries.filter { it.group == g }
            val shown = if (needle.isEmpty() || title.contains(needle, true)) all else all.filter { labels.getValue(it).contains(needle, true) }
            if (shown.isEmpty()) return@forEach
            val on = remember(tick) { all.count { store.on(it) } }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(g.sign(), 32.dp, accent)
                Column(Modifier.weight(1f)) {
                    MetroText(title, size = MapsStyle.T24.sp, color = accent, maxLines = 2)
                    PageNote(stringResource(R.string.mg_group_on, on, all.size))
                }
            }
            shown.forEach { o ->
                val checked = remember(tick) { store.on(o) }
                OptionSwitch(labels.getValue(o), checked, o.sendsData, needle) { v ->
                    // The encryption seals or opens every track and trip file (the Keystore, up to 30 MB each): off the main thread.
                    if (o == MapsOption.EncryptSpecial) scope.launch {
                        if (!withContext(Dispatchers.IO) { store.set(o, v) }) MetroToast.show(context, R.string.mp13_enc_failed)
                        tick++; onChanged()
                    } else {
                        if (!store.set(o, v)) MetroToast.show(context, R.string.mp13_enc_failed) else if (o == MapsOption.RequestLog) MapsHealth.keepOnPhone(v)
                        tick++; onChanged()
                    }
                }
            }
            if (needle.isEmpty()) when (g) {
                MapsGroup.Look -> Wide(stringResource(R.string.mp9_chips_title), tag = "maps:opt:chips") { onChips() }
                MapsGroup.Data -> {
                    // How many requests each service has had (MT30): numbers only, no address and no place, kept on the phone; it helps to stay inside the fair use of the public servers.
                    val counts = remember(tick) { store.requestCounts() }
                    PageNote(stringResource(R.string.mp13_counts, counts.joinToString(" · ") { (s, today, all) -> "${s.label} $today ($all)" }))
                    PageChip(stringResource(R.string.mp13_counts_reset), false, "maps:opt:counts") { store.resetRequestCounts(); tick++ }
                    Wide(stringResource(R.string.mp_servers)) { onServers() }
                    Wide(stringResource(R.string.mp13_data_title), tag = "maps:opt:data") { onData() }
                    Wide(stringResource(R.string.mt4_health_title), tag = "maps:opt:health") { onHealth() }
                }
                MapsGroup.Route -> Wide(stringResource(R.string.mp3_prefs)) { onPrefs() }
                MapsGroup.Nav -> Wide(stringResource(R.string.mp4_nav_prefs)) { onNavPrefs() }
                MapsGroup.Transit -> Wide(store.special("city")?.let { stringResource(R.string.mp12_city_set, it.name) } ?: stringResource(R.string.mp12_city_button), tag = "maps:opt:city") { onCity() }
                MapsGroup.Privacy -> Wide(stringResource(R.string.mp_privacy)) { onPrivacy() }
                else -> Unit
            }
        }
        if (needle.isEmpty()) Wide(stringResource(R.string.mp2_guide)) { onGuide() }
    }
}

@Composable
internal fun ServersDialog(current: MapsServers, onSave: (MapsServers) -> Unit, onClose: () -> Unit) {
    var tiles by remember { mutableStateOf(current.tiles) }
    var search by remember { mutableStateOf(current.search.takeIf { it != MapsServers.DEFAULT_SEARCH }.orEmpty()) }
    var route by remember { mutableStateOf(current.route.takeIf { it != MapsServers.DEFAULT_ROUTE }.orEmpty()) }
    var transit by remember { mutableStateOf(current.transit.takeIf { it != Transit.DEFAULT }.orEmpty()) }
    var route2 by remember { mutableStateOf(current.route2) }
    Panel(
        onClose, stringResource(R.string.mp_servers),
        PanelAction(stringResource(R.string.mp_save_changes), "maps:srv:save") {
            onSave(MapsServers(MapsServers.clean(search).ifEmpty { MapsServers.DEFAULT_SEARCH }, MapsServers.clean(route).ifEmpty { MapsServers.DEFAULT_ROUTE }, MapsServers.cleanTiles(tiles), MapsServers.clean(transit).ifEmpty { Transit.DEFAULT }, MapsServers.clean(route2)))
        },
    ) {
        PageNote(stringResource(R.string.mp_servers_hint))
        PageNote(stringResource(R.string.mp13_servers_local))
        MetroTextField(tiles, { tiles = it.take(200) }, stringResource(R.string.mp_server_tiles), Modifier.fillMaxWidth().testTag("maps:srv:tiles"))
        MetroTextField(search, { search = it.take(200) }, stringResource(R.string.mp_server_search), Modifier.fillMaxWidth().testTag("maps:srv:search"))
        MetroTextField(route, { route = it.take(200) }, stringResource(R.string.mp_server_route), Modifier.fillMaxWidth().testTag("maps:srv:route"))
        MetroTextField(route2, { route2 = it.take(200) }, stringResource(R.string.mp13_server_route2), Modifier.fillMaxWidth().testTag("maps:srv:route2"))
        MetroTextField(transit, { transit = it.take(200) }, stringResource(R.string.mp5_server_transit), Modifier.fillMaxWidth().testTag("maps:srv:transit"))
    }
}

@Composable
internal fun PrivacyDialog(onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp_privacy)) {
        PageNote(stringResource(R.string.mp_privacy_text))
    }
}

@Composable
internal fun LocationOffDialog(onSettings: () -> Unit, onClose: () -> Unit) {
    Panel(onClose, action = PanelAction(stringResource(R.string.mp_location_settings)) { onSettings() }) {
        PageNote(stringResource(R.string.mp_location_off))
    }
}
