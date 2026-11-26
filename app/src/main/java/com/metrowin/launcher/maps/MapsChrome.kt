package com.metrowin.launcher.maps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.toArgb
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.FontScaleAtMost
import com.metrowin.launcher.ui.components.LocalActionBar
import com.metrowin.launcher.ui.components.TextScaleCap
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.MenuPanel
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent
import java.util.Locale

/** How the map is drawn for this user: edges, row height and button size (the options Contrast, Compact and BigButtons). */
internal class MapsLook(val contrast: Boolean = false, val compact: Boolean = false, val big: Boolean = false) {
    /** The side of a button on the map, dp: 48 is the least a finger needs. */
    val button get() = if (big) 56 else MapsStyle.TOUCH_DP
}

internal val LocalMapsLook = staticCompositionLocalOf { MapsLook() }

/** A flat box of the page color with a thin edge in the accent: what lies on the map (full ground, so it reads on every style). With contrast the edge is thick and in the color of the text. */
@Composable
internal fun Modifier.onMap(): Modifier {
    val look = LocalMapsLook.current
    val colors = LocalMetroColors.current
    return background(colors.background).border(if (look.contrast) 3.dp else 1.dp, if (look.contrast) colors.foreground else LocalAccent.current)
}

/** One chip over the map (MG19, MG20): the name, the square sign of the kind, and when it is the one in use (a search of its kind is on the map) filled with the accent, a tick and the number of results. */
internal class MapChip(val label: String, val kind: String? = null, val active: Boolean = false, val count: Int? = null, val onClick: () -> Unit)

/** The height of the search box (MG18): 56 dp, and not under the size of a button of the look. */
private const val SEARCH_DP = 56

/**
 * The search box (a touch opens the search; the cross clears, or the microphone when dictation is on) and the accent square for directions. The box is 56 dp high
 * (MG18) and its edge thickens while it is touched; the arrow of the directions slides on the press (MG24). [shrunk] is the box reduced to the lens (MG21).
 */
@Composable
internal fun SearchRow(
    clearable: Boolean, dictation: Boolean, modifier: Modifier = Modifier, shrunk: Boolean = false, onSearch: () -> Unit, onClear: () -> Unit, onDictate: () -> Unit, onDirections: () -> Unit,
) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val directions = stringResource(R.string.mp2_directions)
    val box = maxOf(SEARCH_DP, LocalMapsLook.current.button).dp
    val reduced = LocalReduceMotion.current
    var touched by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val slide by animateDpAsState(if (pressed && !reduced) 8.dp else 0.dp, tween(120), label = "arrowSlide")
    val edge = Modifier.background(colors.background).border(if (touched) 3.dp else if (LocalMapsLook.current.contrast) 3.dp else 1.dp, if (LocalMapsLook.current.contrast) colors.foreground else accent)
    Row(modifier.then(if (shrunk) Modifier else Modifier.fillMaxWidth()).height(box).then(if (reduced) Modifier else Modifier.animateContentSize()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.then(if (shrunk) Modifier.width(box) else Modifier.weight(1f)).fillMaxHeight().then(edge), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).fillMaxSize().metroPress(onClick = onSearch, onPressedChange = { touched = it }).padding(horizontal = if (shrunk) 0.dp else 12.dp).testTag("maps:searchbox"),
                horizontalArrangement = if (shrunk) Arrangement.Center else Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                MarkIcon(Mark.Search, 24.dp)
                if (!shrunk) MetroText(stringResource(R.string.mp2_search_hint), size = MapsStyle.T20.sp, color = colors.subtle, maxLines = 1)
            }
            if (!shrunk) {
                if (clearable) SquareButton(Mark.Close, stringResource(R.string.mp2_clear), "maps:searchbox:clear", onClick = onClear)
                else if (dictation) GlyphButton("mic", stringResource(R.string.mp2_dictate), "maps:searchbox:mic", onClick = onDictate)
            }
        }
        if (!shrunk) Box(
            Modifier.size(box).background(accent).metroPress(onClick = onDirections, onPressedChange = { pressed = it }).testTag("maps:directions")
                .semantics(mergeDescendants = true) { contentDescription = directions; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(slide.roundToPx(), 0) }) { MarkIcon(Mark.Arrow, 26.dp, color = onAccent()) } }
    }
}

/** A swatch of a style for the button of the layers (MG22): the land, the water and a road of the style in use, as a tiny map. */
@Composable
private fun StyleSwatch(style: MapStyle, modifier: Modifier = Modifier) {
    val (land, water) = when (style) {
        MapStyle.Standard -> 0xFFF2EFE9 to 0xFFAAD3DF
        MapStyle.Cycle -> 0xFFE9F2DC to 0xFF74B9E0
        MapStyle.Transport -> 0xFFF3F3F3 to 0xFF9ED2E6
        MapStyle.Topo -> 0xFFE6EFD0 to 0xFF8FC9F0
        MapStyle.Metro -> 0xFFE6E6E6 to MapsStyle.Cyan.toLong()
        MapStyle.Dark -> 0xFF262626 to 0xFF0B3D5B
    }
    androidx.compose.foundation.Canvas(modifier.size(28.dp)) {
        drawRect(Color(land.toInt()))
        drawRect(Color(water.toInt()), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.62f), size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.38f))
        drawLine(if (style == MapStyle.Dark) Color(0xFF8A8A8A) else Color.White, androidx.compose.ui.geometry.Offset(0f, size.height * 0.2f), androidx.compose.ui.geometry.Offset(size.width, size.height * 0.5f), 3.dp.toPx())
    }
}

/** The search box at the top (unless one-hand mode puts it at the bottom), and under it the chips and the button of the layers. */
@Composable
internal fun ExploreTop(
    clearable: Boolean, dictation: Boolean, searchOnTop: Boolean, chips: List<MapChip>, modifier: Modifier = Modifier,
    onSearch: () -> Unit, onClear: () -> Unit, onDictate: () -> Unit, onDirections: () -> Unit, onLayers: () -> Unit,
    /** The last chip, a plus, opens the list of chips to add, move or take away; none when null. */
    onChips: (() -> Unit)? = null,
    /** The style in use: the button of the layers shows a swatch of it (MG22). */
    style: MapStyle = MapStyle.Standard,
    /** The search box is reduced to the lens while the map is dragged (MG21, with the option). */
    shrunk: Boolean = false,
    /** The stops of public transport: the button that shows or hides them (lit while they show) and the one that looks for the stops near you; no buttons when [onStops] is null. */
    stopsOn: Boolean = false, onStops: (() -> Unit)? = null, onStopSearch: (() -> Unit)? = null,
) {
    val layers = stringResource(R.string.mp_layers)
    val edit = stringResource(R.string.mp9_chips_title)
    val accent = LocalAccent.current
    val colors = LocalMetroColors.current
    Column(modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (searchOnTop) SearchRow(clearable, dictation, shrunk = shrunk, onSearch = onSearch, onClear = onClear, onDictate = onDictate, onDirections = onDirections)
        if (!shrunk) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chips.forEachIndexed { i, c ->
                val ink = if (c.active) onAccent() else colors.foreground
                Row(
                    Modifier.heightIn(min = MapsStyle.TOUCH_DP.dp).then(if (c.active) Modifier.background(accent) else Modifier.onMap()).metroPress(onClick = c.onClick).padding(horizontal = 10.dp).testTag("maps:chip:$i")
                        .semantics(mergeDescendants = true) { selected = c.active },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (c.kind != null) {
                        val fill = MapsStyle.kindColor(c.kind, accent.toArgb())
                        Box(Modifier.size(24.dp).background(Color(fill)), contentAlignment = Alignment.Center) { Glyph(c.kind, 16.dp, Color(MapsStyle.ink(fill))) }
                    }
                    MetroText(c.label, size = MapsStyle.T16.sp, maxLines = 1, color = ink)
                    if (c.count != null) MetroText(c.count.toString(), size = MapsStyle.T14.sp, maxLines = 1, color = if (c.active) ink else colors.subtle)
                    if (c.active) MarkIcon(Mark.Check, 18.dp, color = ink)
                }
            }
            if (onChips != null) Box(
                Modifier.size(48.dp).onMap().metroPress(onClick = onChips).testTag("maps:chip:edit").semantics(mergeDescendants = true) { contentDescription = edit; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { MarkIcon(Mark.Add, 20.dp) }
        }
        if (!shrunk) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            if (onStops != null) {
                val toggle = stringResource(R.string.mp14_stops_toggle)
                val ink = if (stopsOn) onAccent() else colors.foreground
                Box(
                    Modifier.size(48.dp).then(if (stopsOn) Modifier.background(accent) else Modifier.onMap()).metroPress(onClick = onStops).testTag("maps:stops")
                        .semantics(mergeDescendants = true) { contentDescription = toggle; role = Role.Switch; selected = stopsOn },
                    contentAlignment = Alignment.Center,
                ) { Glyph("transit", 26.dp, ink) }
            }
            if (onStopSearch != null) {
                val find = stringResource(R.string.mp14_stops_search)
                Box(
                    Modifier.size(48.dp).onMap().metroPress(onClick = onStopSearch).testTag("maps:stops:search")
                        .semantics(mergeDescendants = true) { contentDescription = find; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) { MarkIcon(Mark.Search, 22.dp) }
            }
            Box(
                Modifier.size(48.dp).onMap().metroPress(onClick = onLayers).testTag("maps:layers")
                    .semantics(mergeDescendants = true) { contentDescription = layers; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { StyleSwatch(style) }
        }
    }
}

/** A square button on the map that holds one of the drawn signs (see [drawGlyph]). */
@Composable
internal fun GlyphButton(kind: String, description: String, tag: String, modifier: Modifier = Modifier, lit: Boolean = false, thick: Boolean = false, glyphColor: Color? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val side = LocalMapsLook.current.button.dp
    // The zoom buttons have an edge of 2 dp in the accent (MG8), the others the thin one of the map.
    val box = if (lit) Modifier.background(LocalAccent.current) else if (thick) Modifier.background(LocalMetroColors.current.background).border(2.dp, LocalAccent.current) else Modifier.onMap()
    Box(
        modifier.size(side).then(box).metroPress(onClick = onClick, onLongClick = onLongClick).testTag(tag)
            .semantics(mergeDescendants = true) { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Glyph(kind, 26.dp, glyphColor ?: if (lit) onAccent() else LocalMetroColors.current.foreground) }
}

/** A square button over the map with a letter, for what a gesture does too: so that TalkBack and a single finger can reach it. */
@Composable
internal fun MapButton(symbol: String, description: String, tag: String, modifier: Modifier = Modifier, lit: Boolean = false, onClick: () -> Unit) {
    val side = LocalMapsLook.current.button.dp
    Box(
        modifier.size(side).then(if (lit) Modifier.background(LocalAccent.current) else Modifier.onMap()).metroPress(onClick = onClick).testTag(tag)
            .semantics(mergeDescendants = true) { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { MetroText(symbol, size = 22.sp, color = if (lit) onAccent() else LocalMetroColors.current.foreground) }
}

/** The button "me" has three states (MG23): grey while the place is not known, the accent when it is and the map does not follow it, filled with an arrow while the map follows. */
internal enum class MeState { Off, On, Following }

/** Me, north (only when the map is turned) and zoom (when asked for): at the bottom right (left for the left hand), under the thumb. */
@Composable
internal fun MapButtons(
    compass: Float, me: MeState, zoom: Boolean, atStart: Boolean, modifier: Modifier = Modifier, onMe: () -> Unit, onNorth: () -> Unit, onZoomIn: () -> Unit, onZoomOut: () -> Unit,
    /** A long press on a zoom button: what the gestures are (MG8). */
    onZoomHint: () -> Unit = {},
    /** The buttons in a row, not in a column: on a screen that is not tall (a phone on its side) a column of four reaches up to the buttons at the top. */
    row: Boolean = false,
) {
    val turned = ((compass % 360f) + 360f) % 360f
    val accent = LocalAccent.current
    val buttons: @Composable () -> Unit = {
        // The compass is a square that turns with the map, the accent corner marks the north (MG9); a touch puts the map to north.
        if (turned > 1.5f && turned < 358.5f) MapButton(
            "N", stringResource(R.string.mp_north), "maps:north",
            Modifier.rotate(-compass).drawWithContent { drawContent(); drawPath(Path().apply { moveTo(size.width / 2 - 7.dp.toPx(), 0f); lineTo(size.width / 2 + 7.dp.toPx(), 0f); lineTo(size.width / 2, 8.dp.toPx()); close() }, accent) },
            onClick = onNorth,
        )
        if (zoom) {
            // In a row the minus comes first, so the plus is nearer the thumb with the me button.
            if (row) GlyphButton("minus", stringResource(R.string.mp_zoom_out), "maps:zoom_out", thick = true, onLongClick = onZoomHint, onClick = onZoomOut)
            GlyphButton("plus", stringResource(R.string.mp_zoom_in), "maps:zoom_in", thick = true, onLongClick = onZoomHint, onClick = onZoomIn)
            if (!row) GlyphButton("minus", stringResource(R.string.mp_zoom_out), "maps:zoom_out", thick = true, onLongClick = onZoomHint, onClick = onZoomOut)
        }
        GlyphButton(
            if (me == MeState.Following) "arrow" else "locate", stringResource(R.string.mp_me), "maps:me", lit = me == MeState.Following,
            glyphColor = when (me) { MeState.Off -> LocalMetroColors.current.subtle; MeState.On -> accent; MeState.Following -> null }, onClick = onMe,
        )
    }
    if (row) androidx.compose.foundation.layout.Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
    else Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = if (atStart) Alignment.Start else Alignment.End) { buttons() }
}

/** The number of the zoom while two fingers pinch the map or a button zooms it (MG10): large and light, gone after a moment. [zoom] is cleared here. */
@Composable
internal fun ZoomBadge(zoom: androidx.compose.runtime.MutableState<Double?>, modifier: Modifier = Modifier) {
    val z = zoom.value ?: return
    androidx.compose.runtime.LaunchedEffect(z) { kotlinx.coroutines.delay(900); zoom.value = null }
    MetroText(String.format(Locale.getDefault(), "%.1f", z), size = MapsStyle.T32.sp, maxLines = 1, modifier = modifier.onMap().padding(horizontal = 16.dp, vertical = 6.dp).testTag("maps:zoomnum"))
}

/**
 * The line of the phone's own numbers while you follow or drive, in one line: the speed and the heading; a touch opens the rest (height and the
 * place, which a touch then copies) and a touch on the first part closes it again.
 */
@Composable
internal fun DataBar(speed: String, rest: String, coordinates: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Row(modifier.onMap(), verticalAlignment = Alignment.CenterVertically) {
        MetroText(speed, size = 14.sp, maxLines = 1, modifier = Modifier.metroPress(onClick = { open = !open }).padding(horizontal = 8.dp, vertical = 14.dp).testTag("maps:databar"))
        if (open) {
            MetroText(rest, size = 14.sp, maxLines = 1, color = LocalMetroColors.current.subtle)
            MetroText(coordinates, size = 14.sp, maxLines = 1, modifier = Modifier.metroPress(onClick = onCopy).padding(horizontal = 8.dp, vertical = 14.dp).testTag("maps:databar:copy"))
        }
    }
}

/**
 * The bar under the map (MG25): the items with a line icon and the label, flat, and a bar of the accent under the one in use. With the Retro bar of the launcher the shared bar stays,
 * so that the choice of the user is kept.
 */
@Composable
internal fun MapsBar(items: List<AppBarItem>, modifier: Modifier = Modifier) {
    if (LocalActionBar.current.retro) return AppBar(items, modifier)
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    // Sideways the bar is as low as a finger needs and the sign sits beside its word (MG98).
    val land = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    Row(modifier.fillMaxWidth().background(colors.background).testTag("maps:bar")) {
        FontScaleAtMost(TextScaleCap.BAR) {
            items.forEachIndexed { i, item ->
                val ink = if (item.marked) accent else colors.foreground
                Column(
                    Modifier.weight(1f).heightIn(min = if (land) TOUCH else 56.dp).metroPress(onClick = item.onClick).testTag("maps:bar:$i")
                        .semantics(mergeDescendants = true) { role = Role.Tab; selected = item.marked },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    @Composable
                    fun sign() = Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { item.icon?.let { MarkIcon(it, 24.dp, color = ink) } ?: MetroText(item.symbol, size = MapsStyle.T20.sp, color = ink) }
                    @Composable
                    fun word() = MetroText(item.label, size = MapsStyle.T12.sp, color = if (item.marked) accent else colors.subtle, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
                    if (land) Row(Modifier.heightIn(min = TOUCH - 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { sign(); word() }
                    else { Box(Modifier.padding(top = 8.dp)) { sign() }; word() }
                    Box(Modifier.fillMaxWidth().height(3.dp).background(if (item.marked) accent else Color.Transparent))
                }
            }
        }
    }
}

/** One tile of the menu More: its words, the sign drawn on it ([Glyph]; none draws the first letter), and what a touch does. */
internal class MoreItem(val label: String, val glyph: String?, val action: () -> Unit)

/**
 * The menu of "More" as tiles, two to a row under the title of each group (Windows Phone, with the order of the tiles of Google Maps and Waze: what you do on the road first):
 * it opens over the page, above the bar; a touch outside closes it.
 */
@Composable
internal fun BoxScope.MoreMenu(groups: List<Pair<String, List<MoreItem>>>, onDismiss: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }) {
        MenuPanel(tag = "maps:menu") {
            val high = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
            Column(Modifier.heightIn(max = high).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var n = 0
                groups.forEachIndexed { g, (title, items) ->
                    MetroText(title.uppercase(Locale.getDefault()), size = 13.sp, color = colors.subtle, modifier = Modifier.padding(start = 4.dp, top = if (g == 0) 0.dp else 8.dp))
                    items.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { item ->
                                val i = n++
                                val first = g == 0 && i == 0
                                val fill = if (first) accent else colors.subtle.copy(alpha = 0.22f)
                                val ink = if (first) Color(MapsStyle.ink(accent.toArgb())) else colors.foreground
                                Column(
                                    Modifier.weight(1f).heightIn(min = 72.dp).background(fill).metroPress(onClick = { onDismiss(); item.action() }).padding(10.dp).testTag("maps:menu:$i"),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (item.glyph != null && hasGlyph(item.glyph)) Glyph(item.glyph, 28.dp, ink)
                                    else MetroText(item.label.take(1).uppercase(Locale.getDefault()), size = MapsStyle.T24.sp, color = ink, maxLines = 1)
                                    MetroText(item.label, size = 15.sp, color = ink, maxLines = 2, weight = FontWeight.Normal)
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** The no-network line at the top, with the way to the maps kept on the phone. */
@Composable
internal fun NoNetBanner(modifier: Modifier = Modifier, onOffline: () -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp).onMap().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroText(stringResource(R.string.mp2_no_net), size = 15.sp, maxLines = 2, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
        PageChip(stringResource(R.string.mp_offline), false, "maps:nonet:offline", Modifier.padding(4.dp)) { onOffline() }
    }
}

/** The position is weak, off, approximate or guessed (MT51, MT54, MT63): one sober line, shown after a while and not blinking; the approximate one is a touch away from asking for the precise one. */
@Composable
internal fun GpsBanner(note: GpsNote, modifier: Modifier = Modifier, onApprox: () -> Unit) {
    val touch = if (note == GpsNote.Approx) Modifier.metroPress(onClick = onApprox) else Modifier
    MetroText(stringResource(note.text), size = 15.sp, maxLines = 4, modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp).onMap().then(touch).padding(horizontal = 12.dp, vertical = 6.dp).testTag("maps:gpsnote"))
}
