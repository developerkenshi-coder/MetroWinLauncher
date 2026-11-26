package com.metrowin.launcher.maps

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.TurnstileHost
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.LocalAppTitle
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.SwipeRow
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.pageBackground
import java.io.File
import java.util.Locale

/** The two pages that fill the screen over the map; Explore is the map itself. */
internal enum class MapsPage { Go, Saved, News }

/**
 * The two pages Go and Saved side by side as a pivot (MG46): the name of the app in small capitals, the two titles large (the one in view in full color, the other peeking in at the edge)
 * over pages that swipe. A touch on a title or a swipe says which page is in view ([onPage]). [bottom] stays fixed at the foot of the page Go (MG50). It swallows the touches.
 */
@Composable
internal fun MapPivot(
    current: MapsPage, onPage: (MapsPage) -> Unit, bottom: (@Composable BoxScope.() -> Unit)?,
    go: @Composable ColumnScope.() -> Unit, saved: @Composable ColumnScope.() -> Unit,
) {
    val pages = listOf(MapsPage.Go, MapsPage.Saved)
    val reduced = LocalReduceMotion.current
    val pager = rememberPagerState(pages.indexOf(current).coerceAtLeast(0)) { pages.size }
    val currentPage by rememberUpdatedState(current)
    LaunchedEffect(current) {
        val i = pages.indexOf(current)
        if (i >= 0 && pager.currentPage != i) if (reduced) pager.scrollToPage(i) else pager.animateScrollToPage(i)
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (pages[it] != currentPage) onPage(pages[it]) } }
    Column(Modifier.fillMaxSize().pageBackground().pointerInput(Unit) { detectTapGestures { } }.padding(horizontal = pageSide(24.dp)).testTag("maps:page")) {
        MetroText((LocalAppTitle.current ?: stringResource(R.string.mp_close)).uppercase(Locale.getDefault()), size = MetroType.Pivot, maxLines = 1, modifier = Modifier.padding(top = 12.dp))
        CompositionLocalProvider(LocalAppTitle provides null) {
            PivotHeader(listOf(stringResource(R.string.mp2_go), stringResource(R.string.mp2_saved_tab)), pager, Modifier.padding(top = 4.dp, bottom = 8.dp).testTag("maps:page:title"), size = MapsStyle.T32.sp)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top) { i ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (i == 0) go() else saved()
                    Spacer(Modifier.height(if (bottom != null && i == 0) 80.dp else 16.dp))
                }
            }
            if (bottom != null && pager.currentPage == 0) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(LocalMetroColors.current.background).padding(top = 6.dp, bottom = 6.dp)) { bottom() }
        }
    }
}

// --- Go: the stops of a route, the way of travelling, what was kept

/** The stops of a route being built: the start (null is the position of the phone) and the places to go through, the last one is the end. */
internal class Plan(val start: Place? = null, val stops: List<Place> = emptyList()) {
    fun withStop(place: Place) = Plan(start, stops.filterNot { it.same(place) } + place)
    fun withStart(place: Place?) = Plan(place, stops)
    fun without(index: Int) = Plan(start, stops.filterIndexed { i, _ -> i != index })
    fun moved(index: Int, by: Int): Plan = reordered(index, index + by)

    /** The stop at [from] put at [to]; the same plan when either is outside the list. */
    fun reordered(from: Int, to: Int): Plan {
        if (from !in stops.indices || to !in stops.indices || from == to) return this
        return Plan(start, stops.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** The end set to [place]: it takes the place of the last stop, or is the only one. */
    fun withEnd(place: Place) = Plan(start, if (stops.isEmpty()) listOf(place) else stops.dropLast(1).filterNot { it.same(place) } + place)

    /** A stop dropped on the leg [leg] (0 is the first leg, from the start). */
    fun withVia(leg: Int, place: Place) = Plan(start, stops.toMutableList().apply { add(leg.coerceIn(0, size), place) })

    /** The place at [place] (the same spot) called [name]. */
    fun named(place: Place, name: String) = Plan(start?.let { if (it.same(place)) it.with(name = name) else it }, stops.map { if (it.same(place)) it.with(name = name) else it })

    /** The start and the end changed places and the stops in between turned round; [here] stands for the start when it is the position of the phone. */
    fun swapped(here: Place?): Plan {
        val from = start ?: here
        if (from == null || stops.isEmpty()) return this
        val all = (listOf(from) + stops).reversed()
        return Plan(all.first(), all.drop(1))
    }
}

/** What the page Go shows: the plan, the way, what is asked of the route, and the lists to pick from. */
internal class GoState(
    val plan: Plan, val travel: Travel, val options: RouteOptions, val tuning: RouteTuning, val publicServer: Boolean, val here: Place?, val home: Place?, val work: Place?,
    val recents: List<String>, val recentRoutes: List<RecentRoute>, val times: Map<Travel, String>, val miles: Boolean, val transit: TransitSession,
    /** The news of the city (public transport on): the tile of the page shows their number. */
    val news: NewsSession? = null,
)

/** What the page Go can do; the screen does it. */
internal class GoActions(
    val onPlan: (Plan) -> Unit, val onTravel: (Travel) -> Unit, val onOptions: (RouteOptions) -> Unit, val onNeedsServer: (Int) -> Unit, val onCompute: () -> Unit,
    val onPickStart: () -> Unit, val onPickStop: () -> Unit, val onMapStart: () -> Unit, val onMapStop: () -> Unit, val onRecent: (String) -> Unit,
    val onRecentRoute: (RecentRoute) -> Unit, val onClearRecentRoutes: () -> Unit, val onLoop: (Double) -> Unit, val onPrefs: () -> Unit, val onHomeWork: (Boolean) -> Unit,
    val onTransit: () -> Unit, val onNear: () -> Unit,
    /** One touch home (#16), and what the extras of Options hold (the order of the stops, when to leave, the walk from a car park...). */
    val onBackHome: () -> Unit = {}, val extra: @Composable ColumnScope.() -> Unit = {}, val onNews: () -> Unit = {},
)

/** A line with a label over it, in a box of its own: a touch picks the place. */
@Composable
private fun Field(label: String, value: String, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), trailing: @Composable () -> Unit = {}) {
    val big = LocalDensity.current.fontScale > 1.15f
    @Composable
    fun text(m: Modifier) = Row(m.metroPress(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp).testTag(tag), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            MetroText(label, size = MapsStyle.T14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
            MetroText(value, size = 18.sp, maxLines = 4)
        }
    }
    val back = modifier.background(LocalMetroColors.current.subtle.copy(alpha = 0.18f))
    // With large text the buttons go under the words: three squares beside them leave the place name no room.
    if (big) Column(back) { text(Modifier.fillMaxWidth()); Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) { trailing() } }
    else Row(back.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) { text(Modifier.weight(1f)); trailing() }
}

/** A stop with a grip to drag it by: it follows the finger, and where it is let go it takes the place of the row there. TalkBack gets "move up" and "move down". */
@Composable
private fun StopRow(plan: Plan, i: Int, onPlan: (Plan) -> Unit) {
    val current by rememberUpdatedState(plan)
    var dy by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { (56.dp + 10.dp).toPx() }
    val up = stringResource(R.string.mp3_move_up)
    val down = stringResource(R.string.mp3_move_down)
    val label = if (i == plan.stops.lastIndex) stringResource(R.string.mp2_to) else stringResource(R.string.mp3_stop_n, i + 1)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer { translationY = dy }.background(LocalMetroColors.current.subtle.copy(alpha = if (dy != 0f) 0.34f else 0.18f)).testTag("maps:stop:$i")
            .semantics { customActions = listOf(CustomAccessibilityAction(up) { onPlan(current.moved(i, -1)); true }, CustomAccessibilityAction(down) { onPlan(current.moved(i, 1)); true }) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DragHandle(
            Modifier.testTag("maps:stop:$i:grip").pointerInput(i) {
                detectDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = { val to = dragTarget(i, dy, rowPx, current.stops.size); dy = 0f; if (to != i) onPlan(current.reordered(i, to)) },
                    onDragCancel = { dy = 0f },
                ) { change, drag -> change.consume(); dy += drag.y }
            },
        )
        // The number of the stop is small, over the name: beside it the name has too little room next to the grip and the button.
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
            MetroText(label, size = MapsStyle.T14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
            MetroText(plan.stops[i].name, size = 18.sp, maxLines = 4)
        }
        SquareButton(Mark.Close, stringResource(R.string.mp2_remove), "maps:del:$i") { onPlan(plan.without(i)) }
    }
}

/** The dashed line from the start to the end with a square at each (MG47): hollow where you start, full where you go. */
private fun Modifier.rail(color: Color, line: Color): Modifier = drawBehind {
    val x = 8.dp.toPx()
    val top = 28.dp.toPx()
    val bottom = size.height - 28.dp.toPx()
    val half = 6.dp.toPx()
    drawLine(line, Offset(x, top), Offset(x, bottom), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
    drawRect(color, Offset(x - half, top - half), Size(2 * half, 2 * half), style = Stroke(2.dp.toPx()))
    drawRect(color, Offset(x - half, bottom - half), Size(2 * half, 2 * half))
}

/** "Route" at the foot of the page Go, 56 dp high, when there is an end to go to (MG50). */
@Composable
internal fun GoRouteButton(g: GoState, a: GoActions) {
    if (g.plan.stops.isEmpty()) return
    MetroButton(stringResource(if (g.transit.selected) R.string.mp7_find_transit else R.string.mp_route), Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("maps:plan:go"), ButtonRole.Primary) { a.onCompute() }
}

/** Home or Work as a flat tile with its sign (the way Google Maps and Waze keep them one touch away): the accent fills it when it is the end of the plan. */
@Composable
private fun QuickTile(kind: String, label: String, on: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val ink = if (on) Color(MapsStyle.ink(accent.toArgb())) else colors.foreground
    Row(
        modifier.heightIn(min = 56.dp).background(if (on) accent else colors.subtle.copy(alpha = 0.18f)).metroPress(onClick = onClick).padding(horizontal = 12.dp).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(kind, 26.dp, ink)
        MetroText(label, size = 18.sp, color = ink, maxLines = 1)
    }
}

/** The page Go: the way, From and To with swap, the stops, Home and Work, what is asked of the route and the routes made before. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.GoContent(g: GoState, a: GoActions) {
    val plan = g.plan
    val context = LocalContext.current
    val o = g.options
    // Public transport takes one start and one end: the stops between are for the car, the bike and the walk, so with the lines the end is the only field after the start.
    val oneEnd = g.transit.selected
    @Composable
    fun FromField(m: Modifier) = Field(stringResource(R.string.mp_from), plan.start?.name ?: stringResource(R.string.mp_my_position), "maps:from", a.onPickStart, m) {
        if (plan.start != null) SquareButton(Mark.Close, stringResource(R.string.mp2_remove), "maps:start:clear") { a.onPlan(plan.withStart(null)) }
        SquareButton(Mark.Pin, stringResource(R.string.mp3_on_map), "maps:from:map") { a.onMapStart() }
        if (plan.stops.isNotEmpty()) SquareButton(Mark.Sort, stringResource(R.string.mp3_swap), "maps:swap") { a.onPlan(plan.swapped(g.here)) }
    }
    @Composable
    fun ToField(m: Modifier) = Field(
        stringResource(if (plan.stops.isEmpty() || oneEnd) R.string.mp2_to else R.string.mp2_add_stop_field),
        if (oneEnd) plan.stops.lastOrNull()?.name ?: stringResource(R.string.mp2_choose_place) else stringResource(R.string.mp2_choose_place), "maps:to", a.onPickStop, m,
    ) {
        SquareButton(Mark.Pin, stringResource(R.string.mp3_on_map), "maps:to:map") { a.onMapStop() }
    }
    val config = LocalConfiguration.current
    if (config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 560 && plan.stops.isEmpty()) {
        // Sideways there is room: From and To on one line (MG98).
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { FromField(Modifier.weight(1f)); ToField(Modifier.weight(1f)) }
    } else Column(Modifier.fillMaxWidth().then(if (LocalDensity.current.fontScale > 1.15f) Modifier else Modifier.rail(LocalAccent.current, LocalMetroColors.current.subtle).padding(start = 24.dp)), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FromField(Modifier.fillMaxWidth())
        if (!oneEnd) plan.stops.indices.forEach { i -> StopRow(plan, i, a.onPlan) }
        ToField(Modifier.fillMaxWidth())
    }
    ModeSelector(g.travel, a.onTravel, g.times, TransitSlot(g.transit.selected, a.onTransit))
    if (plan.stops.isEmpty()) PageNote(stringResource(R.string.mp_plan_empty))
    Trip.crow(plan.start ?: g.here, plan.stops.lastOrNull())?.let { PageNote(stringResource(R.string.mp3_crow, distanceText(it, miles = g.miles)), Modifier.testTag("maps:crow")) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickTile("home", stringResource(R.string.mp_home), g.home != null && plan.stops.lastOrNull()?.same(g.home) == true, "maps:go:home", Modifier.weight(1f)) { a.onHomeWork(true) }
        QuickTile("work", stringResource(R.string.mp_work), g.work != null && plan.stops.lastOrNull()?.same(g.work) == true, "maps:go:work", Modifier.weight(1f)) { a.onHomeWork(false) }
    }
    if (g.home != null) Wide(stringResource(R.string.mp10_home), tag = "maps:go:backhome") { a.onBackHome() }
    // The button of the route is fixed at the foot of the page (see [GoRouteButton]); what is asked of the route (or of the lines) waits in Options, closed.
    if (g.transit.selected) TransitTimeRow(g.transit)
    if (g.transit.busy) PageNote(stringResource(R.string.mp5_loading))
    if (g.transit.selected) TransitCredit()
    if (g.transit.selected && g.news != null) NewsGoTile(g.news.city?.name, g.news.digest?.items?.size, a.onNews)
    var more by remember { mutableStateOf(false) }
    PageChip(stringResource(R.string.mp7_options) + if (more) " ▲" else " ▼", more, "maps:go:options") { more = !more }
    AnimatedVisibility(more, enter = MapsMotion.open(LocalReduceMotion.current), exit = MapsMotion.close(LocalReduceMotion.current)) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        a.extra(this)
        if (g.transit.selected) TransitGoContent(g.transit, g.tuning.walkKmh, a.onNear)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable
            fun flag(label: Int, flag: Int, tag: String) {
                val own = RouteOptions.needs(flag) != null
                PageChip(stringResource(label), o.has(flag) && !(own && g.publicServer), tag) { if (own && g.publicServer) a.onNeedsServer(flag) else a.onOptions(o.with(flag, !o.has(flag))) }
            }
            if (g.travel == Travel.Car) { flag(R.string.mp_avoid_highways, RouteOptions.HIGHWAYS, "maps:avoid:highways"); flag(R.string.mp_avoid_tolls, RouteOptions.TOLLS, "maps:avoid:tolls") }
            flag(R.string.mp3_opt_ferry, RouteOptions.FERRY, "maps:avoid:ferry")
            flag(R.string.mp3_opt_unpaved, RouteOptions.UNPAVED, "maps:avoid:unpaved")
            if (g.travel == Travel.Bike) flag(R.string.mp3_opt_paths, RouteOptions.PATHS, "maps:opt:paths")
            if (g.travel == Travel.Foot) flag(R.string.mp3_opt_stepfree, RouteOptions.STEP_FREE, "maps:opt:stepfree")
            PageChip(stringResource(R.string.mp3_opt_fast), !o.has(RouteOptions.SHORT), "maps:opt:fast") { a.onOptions(o.with(RouteOptions.SHORT, false)) }
            PageChip(stringResource(R.string.mp3_opt_short), o.has(RouteOptions.SHORT), "maps:opt:short") { a.onOptions(o.with(RouteOptions.SHORT, true)) }
        }
        Wide(stringResource(R.string.mp3_prefs), tag = "maps:prefs") { a.onPrefs() }
        // A loop on foot or by bike: the length (or the time at your pace) is chosen, and the route is made through stops around the start.
        if (g.travel != Travel.Car && !g.transit.selected) {
            PageNote(stringResource(R.string.mp3_loop))
            val speed = if (g.travel == Travel.Foot) g.tuning.walkKmh else g.tuning.bikeKmh
            val lengths = if (g.travel == Travel.Foot) listOf(3, 5, 10) else listOf(10, 20, 40)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 90).forEach { m -> PageChip(durationText(context, m * 60.0), false, "maps:loop:t$m") { a.onLoop(m * 60 * speed / 3.6) } }
                lengths.forEach { k -> PageChip(distanceText(k * 1000.0, miles = g.miles), false, "maps:loop:d$k") { a.onLoop(k * 1000.0) } }
            }
        }
    } }
    if (g.recentRoutes.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageNote(stringResource(R.string.mp3_recent_routes), Modifier.weight(1f))
            PageChip(stringResource(R.string.mp3_recent_clear), false, "maps:recent:routes:clear") { a.onClearRecentRoutes() }
        }
        g.recentRoutes.take(5).forEach { r ->
            Row(
                Modifier.fillMaxWidth().metroPress(onClick = { a.onRecentRoute(r) }).heightIn(min = 48.dp).testTag("maps:recent:route"),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(r.travel.name.lowercase(), 24.dp, LocalMetroColors.current.foreground)
                MetroText((r.start?.name ?: stringResource(R.string.mp_my_position)) + " → " + r.stops.last().name, size = 18.sp, maxLines = 2)
            }
        }
    }
    if (g.recents.isNotEmpty()) {
        PageNote(stringResource(R.string.mp2_recents))
        g.recents.take(5).forEach { q -> MetroText("⟲ $q", size = 18.sp, modifier = Modifier.fillMaxWidth().metroPress(onClick = { a.onRecent(q) }).heightIn(min = TOUCH).wrapContentHeight(Alignment.CenterVertically)) }
    }
}

// --- Saved: Home and Work, favorites

/** The order of the saved places: nearest first, by name, newest first (the list grows at the end, so newest is the list turned round). */
internal fun sortPlaces(list: List<Place>, order: Int, here: Pair<Double, Double>?): List<Place> = when {
    order == 0 && here != null -> list.sortedBy { Geo.distance(here.first, here.second, it.lat, it.lon) }
    order == 2 -> list.reversed()
    else -> list.sortedBy { it.name.lowercase() }
}

/** The saved places kept in their lists (the category is the name of the list): the named lists by name, then those with none under [rest]. */
internal fun groupPlaces(list: List<Place>): List<Pair<String, List<Place>>> {
    val named = list.filter { it.category.isNotBlank() }.groupBy { it.category }.toSortedMap(compareBy { it.lowercase() }).map { it.key to it.value }
    val rest = list.filter { it.category.isBlank() }
    return named + (if (rest.isEmpty()) emptyList() else listOf("" to rest))
}

/** The star of a saved place (MG54): full while it is kept (a touch takes it away, Undo brings it back), empty on a place that is not kept (a touch keeps it). */
@Composable
private fun Star(filled: Boolean, onClick: () -> Unit) =
    SquareButton(if (filled) Mark.StarFill else Mark.Star, stringResource(if (filled) R.string.mp2_remove else R.string.mp_save), "maps:star", onClick = onClick)

@Composable
private fun SavedRow(place: Place, from: Pair<Double, Double>?, miles: Boolean, index: Int, selecting: Boolean, picked: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalMetroColors.current
    if (selecting) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MarkIcon(if (picked) Mark.Checked else Mark.Box, 24.dp, Modifier.padding(end = 10.dp), color = LocalAccent.current)
            PlaceRow(place, from, miles, index = index, onClick = onClick)
        }
    } else {
        // Both ways of the swipe take the place away: the red of Metro says so.
        val red = Color(MapsStyle.Red)
        SwipeRow(
            onRight = onRemove, rightLabel = stringResource(R.string.mp2_remove), rightColor = red,
            onLeft = onRemove, leftLabel = stringResource(R.string.mp2_remove), leftColor = red,
        ) { Row(Modifier.fillMaxWidth().background(colors.background), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { PlaceRow(place, from, miles, index = index, onClick = onClick) }; Star(true, onRemove) } }
    }
}

/** Home and Work as large tiles with the time it takes to get there (MG52): the time of a real route when it was asked for ([SavedLists.realTimes]); else from the position of the phone in a straight line plus a third, at the pace of the way, an estimate, said so with "about". */
@Composable
private fun HomeWorkTiles(home: Place?, work: Place?, here: Pair<Double, Double>?, lists: SavedLists, onPick: (Place) -> Unit) {
    val context = LocalContext.current
    val tiles = listOfNotNull(home?.let { Triple(it, "home", R.string.mp_home) }, work?.let { Triple(it, "work", R.string.mp_work) })
    if (tiles.isEmpty()) return
    @Composable
    fun Tile(place: Place, kind: String, label: Int, color: Color, m: Modifier) {
        val ink = Color(MapsStyle.ink(color.toArgb()))
        val real = lists.realTimes[kind]
        val time = real ?: here?.let { Trip.estimate(Geo.distance(it.first, it.second, place.lat, place.lon) * 1.3, lists.travel, lists.tuning) }
        Column(m.heightIn(min = 120.dp).background(color).metroPress(onClick = { onPick(place) }).padding(12.dp).testTag("maps:saved:$kind"), verticalArrangement = Arrangement.SpaceBetween) {
            Glyph(kind, 36.dp, ink)
            Column {
                MetroText(stringResource(label), size = MapsStyle.T24.sp, color = ink, maxLines = 1)
                if (time != null) MetroText((if (real == null) "≈ " else "") + durationText(context, time), size = MapsStyle.T16.sp, color = ink, maxLines = 1, weight = FontWeight.Normal, tabular = true)
                else MetroText(place.name, size = MapsStyle.T14.sp, color = ink, maxLines = 2, weight = FontWeight.Normal)
            }
        }
    }
    val accent = LocalAccent.current
    val colorOf = { kind: String -> if (kind == "home") accent else Color(MapsStyle.Steel) }
    // With large text the tiles go one over the other: half a screen is too little for the words.
    if (LocalDensity.current.fontScale > 1.15f) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { tiles.forEach { (p, k, l) -> Tile(p, k, l, colorOf(k), Modifier.fillMaxWidth()) } }
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles.forEach { (p, k, l) -> Tile(p, k, l, colorOf(k), Modifier.weight(1f)) } }
}

/** A list as a tile of its color with its sign and how many places it keeps (MG53); a touch opens it. */
@Composable
private fun ListTile(name: String, tint: Color, icon: String?, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val ink = Color(MapsStyle.ink(tint.toArgb()))
    Column(modifier.heightIn(min = 96.dp).background(tint).metroPress(onClick = onClick).padding(12.dp).testTag("maps:saved:tile"), verticalArrangement = Arrangement.SpaceBetween) {
        if (icon != null && hasGlyph(icon)) Glyph(icon, 32.dp, ink) else MetroText(name.take(1).uppercase(Locale.getDefault()), size = MapsStyle.T24.sp, color = ink, maxLines = 1)
        Column {
            MetroText(name, size = MapsStyle.T20.sp, color = ink, maxLines = 2)
            MetroText(count.toString(), size = MapsStyle.T14.sp, color = ink, maxLines = 1, weight = FontWeight.Normal)
        }
    }
}

@Composable
internal fun ColumnScope.PlacesContent(
    favorites: List<Place>, home: Place?, work: Place?, parked: Place?, here: Place?, miles: Boolean,
    onPick: (Place) -> Unit, onHome: () -> Unit, onExport: (PlaceFormat, List<Place>) -> Unit, onImport: () -> Unit, onAddFirst: () -> Unit,
    onRemove: (List<Place>) -> Unit, onRestore: (List<Place>) -> Unit, onMove: (List<Place>, String) -> Unit,
    /** The sign of each list by name (a list with no place is kept here), the places seen lately (empty with the history off) and what the lists, the doubles and the history ask of the screen. */
    lists: SavedLists = SavedLists(),
) {
    var query by remember { mutableStateOf("") }
    var order by remember { androidx.compose.runtime.mutableIntStateOf(if (here != null) 0 else 1) }
    var selecting by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptyList<Place>()) }
    var removed by remember { mutableStateOf<List<Place>?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var listName by remember { mutableStateOf("") }
    var sharing by remember { mutableStateOf<String?>(null) }
    var openList by remember { mutableStateOf<String?>(null) }
    var merged by remember { mutableStateOf<List<Place>?>(null) }
    val from = here?.let { it.lat to it.lon }
    val needle = query.trim()
    // Filtered and sorted when the list, the words, the order or the place change, not at every draw (with thousands of places it is most of the time of a draw).
    val shown = remember(favorites, needle, order, from) {
        sortPlaces(favorites.filter { needle.isEmpty() || it.name.contains(needle, true) || it.category.contains(needle, true) || it.detail.contains(needle, true) }, order, from)
    }
    val fixed = listOfNotNull(home?.with(kind = "home"), work?.with(kind = "work"), parked?.with(kind = "parking"))
    if (favorites.isEmpty() && fixed.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("maps:saved:empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            MarkIcon(Mark.StarFill, 72.dp, color = LocalMetroColors.current.subtle)
            MetroText(stringResource(R.string.mp2_empty_saved), size = 18.sp, maxLines = 4, textAlign = TextAlign.Center)
            Wide(stringResource(R.string.mp2_add_first), ButtonRole.Primary, "maps:saved:add") { onAddFirst() }
        }
    }
    if (home != null) Wide(stringResource(R.string.mp_take_home), ButtonRole.Primary, "maps:home") { onHome() }
    // Two saved places that are the same place: said, and joined with a touch; Undo puts the list back as it was.
    // Counted once for each list, not at every draw (with 5000 places it takes half a second, MT92).
    val twins = remember(favorites) { Duplicates.count(favorites) }
    if (twins > 0 && !selecting) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PageNote(stringResource(R.string.mp9_dupes, twins), Modifier.weight(1f).testTag("maps:dupes"))
        PageChip(stringResource(R.string.mp9_merge), true, "maps:dupes:merge") { merged = favorites; lists.onReplace(Duplicates.merge(favorites)) }
    }
    merged?.let { before ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageNote(stringResource(R.string.mp9_merged), Modifier.weight(1f))
            PageChip(stringResource(R.string.mp2_undo), true, "maps:dupes:undo") { lists.onReplace(before); merged = null }
        }
    }
    if (favorites.size > 3) MetroTextField(query, { query = it.take(60) }, stringResource(R.string.mp2_filter_places), Modifier.fillMaxWidth().testTag("maps:saved:filter"))
    if (favorites.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (here != null) PageChip(stringResource(R.string.mp_sort_distance), order == 0, "maps:sort:distance") { order = 0 }
        PageChip(stringResource(R.string.mp_sort_name), order == 1 || (order == 0 && here == null), "maps:sort:name") { order = 1 }
        PageChip(stringResource(R.string.mp2_sort_recent), order == 2, "maps:sort:recent") { order = 2 }
        PageChip(stringResource(if (selecting) R.string.mp2_done else R.string.mp2_select), selecting, "maps:select") { selecting = !selecting; chosen = emptyList(); exporting = false; moving = false }
    }
    removed?.let { gone ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageNote(stringResource(R.string.mp2_removed), Modifier.weight(1f))
            PageChip(stringResource(R.string.mp2_undo), true, "maps:saved:undo") { onRestore(gone); removed = null }
        }
    }
    if (selecting) {
        PageNote(stringResource(R.string.mp2_selected_n, chosen.size))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chosen.isNotEmpty()) {
                PageChip(stringResource(R.string.mp2_remove), false, "maps:sel:remove") { onRemove(chosen); removed = chosen; chosen = emptyList() }
                PageChip(stringResource(R.string.mp2_move_to_list), moving, "maps:sel:move") { moving = !moving; exporting = false }
            }
            PageChip(stringResource(R.string.mp_export), exporting, "maps:sel:export") { exporting = !exporting; moving = false }
        }
        if (moving) {
            MetroTextField(listName, { listName = it.take(30) }, stringResource(R.string.mp2_list_name), Modifier.fillMaxWidth().testTag("maps:sel:listname"))
            val names = (favorites.map { it.category } + lists.icons.keys).filter { it.isNotBlank() }.distinct()
            if (names.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEach { PageChip(it, listName == it, "maps:sel:name") { listName = it } }
            }
            Wide(stringResource(R.string.mp2_move_to_list), ButtonRole.Primary, "maps:sel:apply") { onMove(chosen, listName.trim()); moving = false; chosen = emptyList() }
        }
        if (exporting) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceFormat.entries.forEach { f -> PageChip(f.extension.uppercase(), false, "maps:export:${f.extension}") { exporting = false; onExport(f, chosen.ifEmpty { favorites }) } }
        }
    }
    var n = 0
    HomeWorkTiles(home, work, from, lists, onPick)
    // The car is written with its kind; picking it picks the place itself.
    fixed.filter { it.kind == "parking" }.forEach { place -> PlaceRow(place, from, miles, index = n++) { onPick(parked ?: place) } }
    // The places opened lately (the history decides whether there are any), above the lists.
    if (lists.viewed.isNotEmpty() && needle.isEmpty() && !selecting) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageNote(stringResource(R.string.mp9_viewed).uppercase(Locale.getDefault()), Modifier.weight(1f).testTag("maps:viewed"))
            PageChip(stringResource(R.string.mp9_viewed_clear), false, "maps:viewed:clear") { lists.onClearViewed() }
        }
        lists.viewed.take(5).forEach { place ->
            val kept = favorites.any { it.same(place) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PlaceRow(place, from, miles, index = n++) { onPick(place) } }
                Star(kept) { if (kept) { onRemove(listOf(place)); removed = listOf(place) } else onRestore(listOf(place)) }
            }
        }
    }
    val groups = groupPlaces(shown)
    // A list with no place yet (just made) is shown too, among the others by name; the places with no list stay last.
    val empty = if (needle.isEmpty()) lists.icons.keys.filter { k -> groups.none { it.first == k } }.map { it to emptyList<Place>() } else emptyList()
    val ordered = (groups.filter { it.first.isNotEmpty() } + empty).sortedBy { it.first.lowercase() } + groups.filter { it.first.isEmpty() }
    val byName = order == 1 || (order == 0 && here == null)
    val scope = rememberCoroutineScope()
    @Composable
    fun tintOf(places: List<Place>) = places.firstOrNull { it.color != 0 }?.let { Color(MAP_COLORS[it.color.coerceIn(0, MAP_COLORS.lastIndex)]) } ?: LocalAccent.current

    // The rows of a list; with the order by name and many places each letter has a header, and a strip of letters at the right jumps to it (MG55).
    @Composable
    fun rows(places: List<Place>) {
        @Composable
        fun row(place: Place) {
            val picked = chosen.any { it.same(place) }
            SavedRow(
                place, from, miles, n++, selecting, picked,
                onClick = { if (selecting) chosen = if (picked) chosen.filterNot { it.same(place) } else chosen + place else onPick(place) },
                onRemove = { onRemove(listOf(place)); removed = listOf(place) },
            )
        }
        val letters = if (byName && places.size >= 12) places.groupBy { it.name.firstOrNull()?.uppercaseChar()?.let { c -> if (c.isLetter()) c else '#' } ?: '#' } else null
        if (letters == null) { places.forEach { row(it) }; return }
        val jump = remember(letters.keys) { letters.keys.associateWith { BringIntoViewRequester() } }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                letters.forEach { (c, group) ->
                    MetroText(c.toString(), size = MapsStyle.T24.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 6.dp).bringIntoViewRequester(jump.getValue(c)).testTag("maps:saved:letter"))
                    group.forEach { row(it) }
                }
            }
            // Each letter is a target of 48 dp; every letter has a header and a place at least (about 100 dp), so the letters always fit along the list and are spread evenly over it.
            Column(Modifier.fillMaxHeight().width(TOUCH), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                letters.keys.forEach { c ->
                    Box(Modifier.size(TOUCH).metroPress(onClick = { scope.launch { jump.getValue(c).bringIntoView() } }).testTag("maps:saved:jump"), contentAlignment = Alignment.Center) {
                        MetroText(c.toString(), size = MapsStyle.T14.sp, color = LocalAccent.current, maxLines = 1)
                    }
                }
            }
        }
    }

    // A named list: its title and its places.
    @Composable
    fun list(name: String, places: List<Place>) {
        ListHeader(
            name, tintOf(places), lists.icons[name], places.isEmpty(),
            onIcon = { lists.onIcon(name, nextIcon(lists.icons[name])) }, onShare = { sharing = if (sharing == name) null else name }, onDelete = { lists.onDelete(name); openList = null },
        )
        RenameList(name) { new -> lists.onRename(name, new).also { if (it) openList = new } }
        if (sharing == name) ShareFormats { f -> sharing = null; lists.onShare(name, places, f) }
        if (places.isEmpty()) PageNote(stringResource(R.string.mp9_list_empty))
        rows(places)
    }

    // The lists are tiles of their color (MG53); one that is touched opens, turning in like a page of Windows Phone. While searching or selecting they show as they always did.
    val tiled = needle.isEmpty() && !selecting
    val named = ordered.filter { it.first.isNotEmpty() }
    val open = openList?.let { o -> named.firstOrNull { it.first == o } }
    if (tiled && open != null) {
        PageChip("‹ " + stringResource(R.string.mp2_saved_tab), false, "maps:saved:back") { openList = null }
        TurnstileHost(show = true, modifier = Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth()) { list(open.first, open.second) } }
    } else if (tiled && named.isNotEmpty()) {
        val perRow = if (LocalDensity.current.fontScale > 1.15f) 1 else 2
        named.chunked(perRow).forEach { chunk ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEach { (name, places) -> ListTile(name, tintOf(places), lists.icons[name], places.size, Modifier.weight(1f)) { openList = name } }
                if (chunk.size < perRow) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (!tiled) named.forEach { (name, places) -> list(name, places) }
    val rest = ordered.firstOrNull { it.first.isEmpty() }
    if (rest != null && !(tiled && open != null)) {
        if (named.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 6.dp, height = 18.dp).background(LocalAccent.current))
            PageNote(stringResource(R.string.mp2_list_none).uppercase(Locale.getDefault()), Modifier.testTag("maps:saved:list"))
        }
        rows(rest.second)
    }
    if (!selecting) {
        if (favorites.isNotEmpty()) {
            if (exporting) {
                PageNote(stringResource(R.string.mp_export_as))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlaceFormat.entries.forEach { f -> PageChip(f.extension.uppercase(), false, "maps:export:${f.extension}") { exporting = false; onExport(f, favorites) } } }
            } else Wide(stringResource(R.string.mp_export)) { exporting = true }
        }
        NewList { lists.onNew(it) }
        Wide(stringResource(R.string.mp_import_places)) { onImport() }
    }
}

/** What the page Saved asks of the screen besides the places: the signs of the lists, the places seen lately and the things done to them (all with a default, so a page can be drawn without). */
internal class SavedLists(
    val icons: Map<String, String> = emptyMap(), val viewed: List<Place> = emptyList(),
    val onRename: (String, String) -> Boolean = { _, _ -> false },
    val onIcon: (String, String) -> Unit = { _, _ -> }, val onNew: (String) -> Unit = {}, val onDelete: (String) -> Unit = {},
    val onShare: (String, List<Place>, PlaceFormat?) -> Unit = { _, _, _ -> }, val onReplace: (List<Place>) -> Unit = {}, val onClearViewed: () -> Unit = {},
    /** The way and the pace the time of Home and Work is worked out at (MG52). */
    val travel: Travel = Travel.Car, val tuning: RouteTuning = RouteTuning(),
    /** The real time (seconds) of the way to "home" and "work" when it was asked for (the switch of the times is on); missing: the estimate is shown. */
    val realTimes: Map<String, Double> = emptyMap(),
)

/** The real time of the way to Home or Work (MG52), kept ten minutes for each way, mode and position (to about 100 m): opening Saved again within that asks nothing. */
internal class WayTimes(private val clock: () -> Long = System::currentTimeMillis) {
    private class Entry(val at: Long, val seconds: Double)

    private val kept = HashMap<String, Entry>()

    fun key(kind: String, mode: Travel, from: Place, to: Place) = String.format(java.util.Locale.ROOT, "%s|%s|%.3f,%.3f|%.4f,%.4f", kind, mode.name, from.lat, from.lon, to.lat, to.lon)

    fun get(key: String): Double? = kept[key]?.takeIf { clock() - it.at < TTL }?.seconds

    fun put(key: String, seconds: Double) { kept[key] = Entry(clock(), seconds) }

    companion object { const val TTL = 600_000L }
}
