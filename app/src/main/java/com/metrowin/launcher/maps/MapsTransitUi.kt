package com.metrowin.launcher.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import com.metrowin.launcher.ui.components.DialogButtons
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroTimePicker
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import java.time.LocalTime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

/** A table of departures of a stop: [rows] is null while it loads. */
internal class Board(val stop: TStop, val rows: List<TDeparture>?, val failed: Boolean)

/** The stops near a point: [rows] is null while they load. */
internal class NearBoard(val rows: List<TNear>?, val failed: Boolean)

/**
 * What the map holds of public transport: whether the place of the selector is in use, what is asked of the lines, the time, the trips found and the one looked at, the
 * tables of departures. A search is one request, made when the user asks for it.
 */
private const val MORE_FOR_COMPANY = 12
private const val COMPANY_CHIPS = 8

internal class TransitSession(private val store: MapsStore) {
    var selected by mutableStateOf(store.transitMode)
        private set
    var ask by mutableStateOf(false)
    var filters by mutableStateOf(store.transitFilters)
        private set
    var time by mutableStateOf<Long?>(null)
    var arriveBy by mutableStateOf(false)

    /** The wheels for the time are open: null no, false for the time to leave, true for the time to arrive by (the window is drawn by the screen, outside the scrolling page). */
    var picking by mutableStateOf<Boolean?>(null)
    var plan by mutableStateOf<TPlan?>(null)
    var index by mutableIntStateOf(0)
    var detail by mutableStateOf(false)
    var from by mutableStateOf<Place?>(null)
    var to by mutableStateOf<Place?>(null)
    var busy by mutableStateOf(false)
    var board by mutableStateOf<Board?>(null)
    var nearBoard by mutableStateOf<NearBoard?>(null)
    var alerts by mutableStateOf(emptySet<String>())

    /** The trip is followed with the position of the phone ([TransitGuide]): the stretch it is on. */
    var guiding by mutableStateOf(false)
    var leg by mutableIntStateOf(0)

    /** The stop where you are, the favorites, the runs gone, the last vehicle and the last trip. */
    val more = TransitMore(store)

    /** The company the trips are asked to use ("" any): chosen from [companies], the ones the last search found. More trips are asked for, so that the company is likely to be among them. */
    var company by mutableStateOf("")
    var companies by mutableStateOf(emptyList<String>())

    /** Asks the same search again (set by the screen that knows the plan): the company was chosen. */
    var research: (() -> Unit)? = null

    /** The trip drawn on the map and read in the sheet. */
    val shown: TItin? get() = plan?.itins?.getOrNull(index)

    fun select(on: Boolean) { selected = on; store.transitMode = on }

    fun filter(f: TransitFilters) { filters = f; store.transitFilters = f }

    fun clear() { guiding = false; plan = null; detail = false; index = 0; company = ""; companies = emptyList(); more.forgetTrip() }

    private var preloaded = ""

    /**
     * The page "later" asked for before the button is pressed (MT77): when the last trip of the list is the one looked at, once for each page. The answer is kept five minutes with the others
     * ([Transit]), so the press is at once; nothing is shown. It is a request more than the user asked for, but only after a search of theirs and only for the page they are about to want.
     */
    suspend fun preload(context: Context, servers: MapsServers, walkKmh: Int) {
        val p = plan ?: return
        val cursor = p.next.ifEmpty { return }
        val a = from ?: return
        val b = to ?: return
        if (preloaded == cursor || busy) return
        preloaded = cursor
        val url = Transit.planUrl(servers.transit, a, b, time, arriveBy, filters, walkKmh, cursor)
        netIo { Transit.plan(url, servers.transit, Transit.userAgent(context)) }
    }

    /** Blocking inside; call from a coroutine. The text to tell the user when it did not work, or null. */
    suspend fun search(context: Context, servers: MapsServers, start: Place, end: Place, walkKmh: Int, cursor: String? = null): Int? {
        // Another place to go: no company chosen for it yet.
        if (cursor == null && (start != from || end != to)) { company = ""; companies = emptyList() }
        val url = Transit.planUrl(servers.transit, start, end, time, arriveBy, filters, walkKmh, cursor, if (company.isEmpty()) 5 else MORE_FOR_COMPANY)
        busy = true
        val answer = try { netIo { Transit.plan(url, servers.transit, Transit.userAgent(context)) } } finally { busy = false }
        if (answer == null) return R.string.mp5_failed
        if (answer.itins.isEmpty()) return if (cursor == null) { clear(); R.string.mp5_no_data } else R.string.mp5_no_more
        // With the wheelchair filter the trips with a line the feed says is closed to it are left out (all are shown, and it is said, when none is left).
        if (cursor == null && company.isEmpty()) companies = TransitLogic.companies(answer.itins)
        val (accessible, hidden) = if (filters.access == 1) TransitLogic.accessibleOnly(answer.itins) else answer.itins to 0
        val kept = if (company.isEmpty()) accessible else TransitLogic.withCompany(accessible, company)
        if (kept.isEmpty() && company.isNotEmpty()) return R.string.mp_company_none
        more.forgetTrip(); more.accessNote = hidden
        from = start; to = end; plan = TPlan(kept, answer.next, answer.prev); index = 0; detail = false
        return null
    }

    /** The reminder "leave in 5 minutes" for the trip, set or taken back. The text to tell the user. */
    fun toggleRemind(context: Context, t: TItin): Int {
        val key = t.start.toString()
        if (key in alerts || TransitAlarm.isSet(context, key)) { TransitAlarm.cancel(context, key); alerts = alerts - key; return R.string.mp5_alarm_off }
        val first = t.legs.firstOrNull { it.onLine }
        val text = context.getString(R.string.mp5_n_leave, first?.line.orEmpty(), clock(context, first?.start ?: t.start, first?.from?.tz ?: ""), first?.from?.name.orEmpty())
        if (!TransitAlarm.set(context, key, t.start - 5 * 60_000L, context.getString(R.string.mp5_n_leave_title), text)) return R.string.mp5_too_late
        alerts = alerts + key
        return TransitAlarm.said(context)
    }

    /** The alerts of a stretch on a line: one at the stop before the one you get off at (the vehicle is there), one at the stop itself. */
    fun toggleAlert(context: Context, leg: TLeg): Int {
        val key = alertKey(leg)
        if (key in alerts || TransitAlarm.isSet(context, key) || TransitAlarm.isSet(context, key + "e")) { TransitAlarm.cancel(context, key); TransitAlarm.cancel(context, key + "e"); alerts = alerts - key; return R.string.mp5_alarm_off }
        val before = leg.via.lastOrNull()
        val first = before != null && TransitAlarm.set(context, key, before.at, context.getString(R.string.mp5_n_next_title, leg.line), context.getString(R.string.mp5_n_next, leg.to.name))
        val last = TransitAlarm.set(context, key + "e", leg.end, context.getString(R.string.mp5_n_arrive_title, leg.line), context.getString(R.string.mp5_n_arrive, leg.to.name))
        if (!first && !last) return R.string.mp5_too_late
        alerts = alerts + key
        return TransitAlarm.said(context)
    }

    suspend fun openBoard(context: Context, servers: MapsServers, stop: TStop) {
        more.forgetStop()
        board = Board(stop, null, false)
        val rows = netIo { Transit.departures(Transit.departuresUrl(servers.transit, stop.id), servers.transit, Transit.userAgent(context)) }
        board = Board(stop, rows, rows == null)
    }

    suspend fun openNear(context: Context, servers: MapsServers, lat: Double, lon: Double, radius: Int = 400) {
        nearBoard = NearBoard(null, false)
        val rows = netIo { Transit.near(Transit.nearUrl(servers.transit, lat, lon, radius), servers.transit, Transit.userAgent(context), lat, lon) }
        nearBoard = NearBoard(rows, rows == null)
    }
}

internal val LATE = Color(MapsStyle.Red)

internal fun clock(context: Context, ms: Long) = DateFormat.getTimeFormat(context).format(Date(ms))

/**
 * The time at a stop (MT73, MT76) in two parts: the time in the clock of the stop when its zone is not the phone's, and what to add to it ("EST", "+1" for a day after today there: a run after
 * midnight; empty when there is nothing to add).
 */
internal fun clockParts(context: Context, ms: Long, tz: String, now: Long = System.currentTimeMillis()): Pair<String, String> {
    val (days, zone) = TransitLogic.mark(ms, now, tz)
    val format = DateFormat.getTimeFormat(context)
    if (zone.isNotEmpty()) format.timeZone = java.util.TimeZone.getTimeZone(TransitLogic.zoneOf(tz))
    return format.format(Date(ms)) to listOf(zone, if (days > 0) "+$days" else "").filter { it.isNotEmpty() }.joinToString(" ")
}

internal fun clock(context: Context, ms: Long, tz: String, now: Long = System.currentTimeMillis()): String =
    clockParts(context, ms, tz, now).let { (time, note) -> if (note.isEmpty()) time else "$time $note" }

/** The green of an early run. */
internal val EARLY = Color(MapsStyle.Green)

/** The time of a stop or a trip, with a clock and the minutes it is late in red beside it (MG79), or early in green. */
@Composable
internal fun TimeText(ms: Long, delayMin: Int, size: Int = 16, bold: Boolean = false, tz: String = "") {
    val context = LocalContext.current
    val (time, note) = clockParts(context, ms, tz)
    Column {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroText(time, size = size.sp, maxLines = 1, tabular = true, weight = if (bold) FontWeight.Normal else FontWeight.Light)
        if (delayMin != 0) {
            val color = if (delayMin > 0) LATE else EARLY
            MarkIcon(Mark.Clock, (size - 2).coerceAtLeast(12).dp, color = color)
            MetroText(Transit.delayText(delayMin), size = size.sp, color = color, maxLines = 1)
        }
    }
    if (note.isNotEmpty()) MetroText(note, size = (size - 4).coerceAtLeast(11).sp, color = LocalMetroColors.current.subtle, maxLines = 1)
    }
}

/**
 * Whether the time is live or from the timetable (MG78): a square that pulses three times, then stays, with "live" beside it in the accent; or a grey square and "timetable".
 * With "reduce animations" it does not pulse.
 */
@Composable
internal fun LiveMark(real: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReduceMotion.current
    val accent = LocalAccent.current
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(real, reduced) {
        if (real && !reduced) repeat(3) { pulse.animateTo(0.3f, MapsMotion.spec(false, MapsMotion.FAST)); pulse.animateTo(1f, MapsMotion.spec(false, MapsMotion.FAST)) }
    }
    val color = if (real) accent else LocalMetroColors.current.subtle
    Row(modifier.testTag("maps:transit:live"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color.copy(alpha = if (real) pulse.value else 1f)))
        MetroText(stringResource(if (real) R.string.mg_live else R.string.mg_timetable), size = MapsStyle.T14.sp, color = color, maxLines = 2, weight = FontWeight.Normal)
    }
}

/** A box of the color of a line with its name. */
@Composable
internal fun LineBox(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 28.dp).background(color).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        MetroText(text, size = 14.sp, color = Color(onAccentInt(color.toArgb())), maxLines = 1, weight = androidx.compose.ui.text.font.FontWeight.Normal)
    }
}

private fun lineColor(leg: TLeg) = Color(leg.color)

/** The strip of a trip: the lines in the color of the line one after the other, a sign and the minutes for the stretches on foot (the ones under a minute are left out). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Strip(itin: TItin) {
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        itin.legs.filter { it.onLine || it.end - it.start >= 60_000L }.forEachIndexed { i, leg ->
            if (i > 0) MetroText("›", size = 16.sp, color = LocalMetroColors.current.subtle)
            if (leg.onLine) LineBox(leg.line.ifEmpty { "·" }, lineColor(leg), Modifier.widthIn(min = 44.dp).testTag("maps:transit:strip"))
            else Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(leg.mode.lowercase().takeIf { hasGlyph(it) } ?: "foot", 20.dp, LocalMetroColors.current.subtle)
                MetroText(stringResource(R.string.mp_minutes, Math.round((leg.end - leg.start) / 60_000.0).toInt()), size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
        }
    }
}

internal fun openUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The credit the service asks for: where the data come from, with a link, in everything that shows its answers. */
@Composable
internal fun TransitCredit() {
    val context = LocalContext.current
    PageNote(stringResource(R.string.mp5_credit), Modifier.fillMaxWidth().metroPress(onClick = { openUrl(context, Transit.SOURCES) }).padding(vertical = 6.dp).testTag("maps:transit:credit"))
}

// --- the page Go: time and what is asked of the lines

/** The words for a vehicle kind chosen in the filters. */
@Composable
private fun modeLabel(i: Int) = stringResource(listOf(R.string.mp5_m_all, R.string.mp5_m_train, R.string.mp5_m_bus, R.string.mp5_m_subway, R.string.mp5_m_tram, R.string.mp5_m_ferry, R.string.mp5_m_coach, R.string.mp5_m_cable)[i])

@Composable
private fun legLabel(mode: String) = stringResource(when (mode) { "BIKE" -> R.string.mp_bike; "CAR" -> R.string.mp_car; else -> R.string.mp_foot })

/** The hours and the minutes as two wheels, in a window of the launcher, in place of the clock of the system (MG75). */
@Composable
internal fun TimeWheelDialog(title: String, onChoose: (Int, Int) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var time by remember { mutableStateOf(LocalTime.now().withSecond(0).withNano(0)) }
    DialogFrame(onCancel = onCancel, title = title) {
        MetroTimePicker(time, DateFormat.is24HourFormat(context), { time = it }, tag = "maps:time")
        DialogButtons({ onChoose(time.hour, time.minute) }, onCancel, "maps:time:ok", "maps:time:cancel", okText = stringResource(R.string.mp2_done))
    }
}

/** When to leave or arrive: now, or a time picked (the wheels open in [TransitWheels], drawn by the screen). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransitTimeRow(tr: TransitSession) {
    val context = LocalContext.current
    val at = tr.time
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(R.string.mp5_now), at == null, "maps:transit:now") { tr.time = null; tr.arriveBy = false }
        PageChip(if (at != null && !tr.arriveBy) stringResource(R.string.mp5_leave_at, clock(context, at)) else stringResource(R.string.mp5_leave_pick), at != null && !tr.arriveBy, "maps:transit:leave") { tr.picking = false }
        PageChip(if (at != null && tr.arriveBy) stringResource(R.string.mp5_arrive_by, clock(context, at)) else stringResource(R.string.mp5_arrive_pick), at != null && tr.arriveBy, "maps:transit:arrive") { tr.picking = true }
    }
}

/** The window of the wheels while [TransitSession.picking] says so. */
@Composable
internal fun TransitWheels(tr: TransitSession) {
    val byArrival = tr.picking ?: return
    TimeWheelDialog(stringResource(if (byArrival) R.string.mp5_arrive_pick else R.string.mp5_leave_pick), { h, m -> tr.time = TransitLogic.pickTime(System.currentTimeMillis(), h, m); tr.arriveBy = byArrival; tr.picking = null }, { tr.picking = null })
}

/** What is asked of the lines (the options of public transport) and the stops near you. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TransitGoContent(tr: TransitSession, walkKmh: Int, onNear: () -> Unit) {
    val f = tr.filters
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitFilters.MODES.indices.forEach { i -> PageChip(modeLabel(i), f.modes == i, "maps:transit:mode:$i") { tr.filter(f.copy(modes = i)) } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val any = stringResource(R.string.mp5_any)
        PageChip(stringResource(R.string.mp5_f_transfers, if (f.transfers < 0) any else f.transfers.toString()), f.transfers >= 0, "maps:transit:transfers") {
            tr.filter(f.copy(transfers = TransitFilters.TRANSFERS[(TransitFilters.TRANSFERS.indexOf(f.transfers) + 1) % TransitFilters.TRANSFERS.size]))
        }
        PageChip(stringResource(R.string.mp5_f_walk, if (f.walkMin == 0) any else stringResource(R.string.mp_minutes, f.walkMin)), f.walkMin > 0, "maps:transit:walk") {
            tr.filter(f.copy(walkMin = TransitFilters.WALK[(TransitFilters.WALK.indexOf(f.walkMin) + 1) % TransitFilters.WALK.size]))
        }
        PageChip(stringResource(R.string.mp5_f_first, legLabel(TransitFilters.FIRST[f.first])), f.first > 0, "maps:transit:first") {
            tr.filter(f.copy(first = (f.first + 1) % TransitFilters.FIRST.size))
        }
        PageChip(stringResource(R.string.mp5_f_last, legLabel(TransitFilters.LAST[f.last])), f.last > 0, "maps:transit:last") {
            tr.filter(f.copy(last = (f.last + 1) % TransitFilters.LAST.size))
        }
        PageChip(stringResource(R.string.mp11_f_wheel), f.access == 1, "maps:transit:wheel") { tr.filter(f.copy(access = 1 - f.access)) }
    }
    if (f.access == 1) PageNote(stringResource(R.string.mp11_wheel_note), Modifier.testTag("maps:transit:wheel:note"))
    PageNote(stringResource(R.string.mp5_walk_pace, walkKmh))
    Wide(stringResource(R.string.mp5_near), tag = "maps:transit:near") { onNear() }
}

// --- the sheet: the trips found

/** What the sheet of the trips can do; the screen does it. */
internal class TransitActions(
    val onClose: () -> Unit, val onStop: (TStop) -> Unit, val onLater: () -> Unit, val onEarlier: () -> Unit, val onRemind: (TItin) -> Unit, val onAlert: (TLeg) -> Unit,
    val onFocus: (TLeg) -> Unit, val onLast: () -> Unit = {}, val onAlarmLast: (TItin) -> Unit = {},
    /** The last trip of the list is the one looked at: the next page may be asked for before it is pressed (MT77). */
    val onNearEnd: () -> Unit = {},
    /** The trip in the detail is to be followed. */
    val onStart: (TItin) -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TransitSheetContent(tr: TransitSession, a: TransitActions, lead: @Composable ColumnScope.() -> Unit = {}) {
    val context = LocalContext.current
    val plan = tr.plan ?: return
    androidx.compose.runtime.LaunchedEffect(plan, tr.index) { if (plan.next.isNotEmpty() && tr.index == plan.itins.lastIndex && plan.itins.size > 1) a.onNearEnd() }
    val sub = listOfNotNull(tr.from?.name?.ifBlank { null }, tr.to?.name?.ifBlank { null }).joinToString(" → ")
    SheetHeader(stringResource(R.string.mp3_transit), sub, stringResource(R.string.mp_clear_route), a.onClose)
    lead()
    // The companies the search found: a touch asks for more trips and keeps the ones that use that company (the stretches of a company that is not in the data do not show).
    if (!tr.detail && tr.companies.size > 1) {
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp_company_all), tr.company.isEmpty(), "maps:transit:company:all") { if (tr.company.isNotEmpty()) { tr.company = ""; tr.research?.invoke() } }
            tr.companies.take(COMPANY_CHIPS).forEachIndexed { i, name -> PageChip(name, tr.company == name, "maps:transit:company:$i") { tr.company = name; tr.research?.invoke() } }
        }
    }
    val itin = tr.shown
    if (tr.detail && itin != null) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp5_all_trips), false, "maps:transit:back") { tr.detail = false }
            PageChip(stringResource(if (itin.start.toString() in tr.alerts) R.string.mp5_remind_on else R.string.mp5_remind), itin.start.toString() in tr.alerts, "maps:transit:remind") { a.onRemind(itin) }
        }
        Wide(stringResource(R.string.mp15_guide_start), tag = "maps:transit:start") { a.onStart(itin) }
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetroText(durationText(context, itin.seconds.toDouble()), size = 34.sp, maxLines = 1, tabular = true)
            TimeText(itin.start, itin.delayMin, 18, tz = itin.legs.first().from.tz)
            MetroText("→", size = 18.sp)
            TimeText(itin.end, 0, 18, tz = itin.legs.last().to.tz)
        }
        LiveMark(itin.legs.any { it.realTime }, Modifier.padding(top = 4.dp))
        Strip(itin)
        TripExtras(tr, itin, a)
        itin.legs.forEachIndexed { i, leg -> LegRow(leg, i, tr, a) }
    } else {
        val big = LocalDensity.current.fontScale > 1.15f
        plan.itins.forEachIndexed { i, t ->
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp).background(if (i == tr.index) LocalAccent.current.copy(alpha = 0.16f) else Color.Transparent)
                    .metroPress(onClick = { tr.index = i; tr.detail = true }).padding(8.dp).testTag("maps:transit:trip:$i"),
            ) {
                // The departure large on the left, the duration and the changes on the right, the lines as boxes under them (MG76).
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.Bottom) {
                    Column {
                        TimeText(t.start, t.delayMin, if (big) MapsStyle.T24 else MapsStyle.T32, tz = t.legs.first().from.tz)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MetroText("→", size = 16.sp, color = LocalMetroColors.current.subtle)
                            TimeText(t.end, 0, 16, tz = t.legs.last().to.tz)
                        }
                    }
                    Column {
                        MetroText(durationText(context, t.seconds.toDouble()), size = MapsStyle.T20.sp, maxLines = 2, tabular = true)
                        MetroText(stringResource(R.string.mp5_f_transfers, t.transfers.toString()), size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
                    }
                }
                Strip(t)
                if (tr.filters.access == 1 && TransitLogic.accessUnknown(t)) PageNote(stringResource(R.string.mp11_access_unknown))
                t.legs.firstOrNull { it.onLine }?.let { first ->
                    val min = Math.round((first.start - System.currentTimeMillis()) / 60_000.0).toInt()
                    PageNote(stringResource(R.string.mp5_first, first.line, first.from.name, if (min in 1..120) stringResource(R.string.mp5_in, min) else stringResource(R.string.mp5_now).takeIf { min <= 0 } ?: clock(context, first.start)))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp5_earlier), false, "maps:transit:earlier") { a.onEarlier() }
            PageChip(stringResource(R.string.mp5_later), false, "maps:transit:later") { a.onLater() }
        }
    }
    TransitCredit()
}

/** One stretch of the trip in the detail: on foot, or the line with its stops on a vertical line in the color of the line (MG77), which open the table of departures. */
@Composable
private fun LegRow(leg: TLeg, i: Int, tr: TransitSession, a: TransitActions) {
    val context = LocalContext.current
    var open by remember(tr.index, i) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("maps:transit:leg:$i"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!leg.onLine) {
            Row(Modifier.metroPress(onClick = { a.onFocus(leg) }), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(leg.mode.lowercase().takeIf { hasGlyph(it) } ?: "foot", 24.dp, LocalMetroColors.current.foreground)
                MetroText(
                    stringResource(when (leg.mode) { "BIKE" -> R.string.mp5_leg_bike; "CAR" -> R.string.mp5_leg_car; else -> R.string.mp5_leg_walk }, durationText(context, (leg.end - leg.start) / 1000.0)),
                    size = 18.sp, maxLines = 2,
                )
            }
            return@Column
        }
        Row(Modifier.metroPress(onClick = { a.onFocus(leg) }), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LineBox(leg.line.ifEmpty { "·" }, lineColor(leg), Modifier.width(64.dp))
            Column(Modifier.weight(1f, fill = false)) {
                if (leg.head.isNotBlank()) MetroText("→ " + leg.head, size = 18.sp, maxLines = 2)
                if (leg.agency.isNotBlank()) PageNote(leg.agency)
            }
        }
        LiveMark(leg.realTime)
        val color = lineColor(leg)
        Column(Modifier.fillMaxWidth()) {
            StopLine(leg.from, leg.start, leg.delayMin, a, color, Rail.First)
            if (leg.via.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).metroPress(onClick = { open = !open }).heightIn(min = TOUCH), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(72.dp))
                    RailCell(color, Rail.Middle, node = false)
                    PageNote(stringResource(R.string.mp5_stops_between, leg.via.size) + if (open) " ▲" else " ▼")
                }
                if (open) leg.via.forEach { StopLine(it, it.at, if (leg.realTime) Math.round((it.at - it.sched) / 60_000.0).toInt() else 0, a, color, Rail.Middle) }
            }
            StopLine(leg.to, leg.end, if (leg.realTime) Math.round((leg.end - leg.to.sched) / 60_000.0).toInt() else 0, a, color, Rail.Last)
        }
        if (leg.cancelled) MetroText(stringResource(R.string.mp5_cancelled), size = 16.sp, color = LATE)
        if (tr.filters.access == 1) AccessLine(leg)
        val key = alertKey(leg)
        PageChip(stringResource(if (key in tr.alerts) R.string.mp5_alert_on else R.string.mp5_alert), key in tr.alerts, "maps:transit:alert:$i") { a.onAlert(leg) }
    }
}

internal fun alertKey(leg: TLeg) = "alert${leg.start}_${leg.to.id}"

/** Where a stop is on the vertical line: the first (the line goes down from it), one on the way, the last (the line comes down to it). */
private enum class Rail { First, Middle, Last }

/** A cell 20 dp wide as high as its row: the line of the stretch in its color and, with [node], a square for the stop. */
@Composable
private fun RailCell(color: Color, rail: Rail, node: Boolean) {
    Box(
        Modifier.width(20.dp).fillMaxHeight().drawBehind {
            val x = size.width / 2
            val mid = size.height / 2
            val w = 4.dp.toPx()
            drawRect(color, Offset(x - w / 2, if (rail == Rail.First) mid else 0f), Size(w, if (rail == Rail.Middle) size.height else if (rail == Rail.First) size.height - mid else mid))
            if (node) {
                val big = if (rail == Rail.Middle) 8.dp.toPx() else 14.dp.toPx()
                drawRect(Color.White, Offset(x - big / 2, mid - big / 2), Size(big, big))
                drawRect(color, Offset(x - big / 2 + 2.dp.toPx(), mid - big / 2 + 2.dp.toPx()), Size(big - 4.dp.toPx(), big - 4.dp.toPx()))
            }
        },
    )
}

@Composable
private fun StopLine(stop: TStop, at: Long, delayMin: Int, a: TransitActions, color: Color, rail: Rail) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = TOUCH).metroPress(onClick = { if (stop.id.isNotEmpty()) a.onStop(stop) }).testTag("maps:transit:stop"),
        horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.widthIn(min = 72.dp).padding(end = 4.dp)) { TimeText(at, delayMin, tz = stop.tz) }
        RailCell(color, rail, node = true)
        MetroText(stop.name, size = 18.sp, maxLines = 4, color = LocalAccent.current, modifier = Modifier.weight(1f).padding(start = 10.dp))
    }
}

// --- windows

/** The question when the place of the selector is touched and the switch is off: what it sends and to whom, and the button that turns it on. */
@Composable
internal fun TransitAskDialog(onOn: () -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp3_transit), PanelAction(stringResource(R.string.mp5_turn_on), "maps:transit:on") { onOn() }) {
        PageNote(stringResource(R.string.mp5_ask))
        TransitCredit()
    }
}

/** One run of a stop as on the board of a station (MG80): the time in a column of its own at the left, then the line, then where it goes (with "cancelled" under it, in red). */
@Composable
internal fun DepartureRow(d: TDeparture) {
    val big = LocalDensity.current.fontScale > 1.15f
    @Composable
    fun time() = Box(Modifier.widthIn(min = 88.dp)) { TimeText(if (d.cancelled) d.sched else d.at, if (d.cancelled) 0 else d.delayMin, tz = d.tz) }
    @Composable
    fun where(m: Modifier) = Column(m) {
        MetroText(d.head, size = 18.sp, maxLines = 4)
        if (d.cancelled) MetroText(stringResource(R.string.mp5_cancelled), size = 14.sp, color = LATE)
    }
    // With large text the words of the destination go under the time and the line: beside them they have no room.
    if (big) Column(Modifier.fillMaxWidth().testTag("maps:transit:departure"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { time(); LineBox(d.line.ifEmpty { "·" }, Color(d.color), Modifier.width(64.dp)) }
        where(Modifier.fillMaxWidth())
    }
    else Row(Modifier.fillMaxWidth().testTag("maps:transit:departure"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        time(); LineBox(d.line.ifEmpty { "·" }, Color(d.color), Modifier.width(64.dp)); where(Modifier.weight(1f))
    }
}

/** The next departures of a stop; with [tr] it also has the favorites, the delays of the runs gone, the last vehicle and the timetables of the companies. */
@Composable
internal fun BoardDialog(board: Board, onClose: () -> Unit, tr: TransitSession? = null, servers: MapsServers = MapsServers(), onNotices: () -> Unit = {}, onGo: ((TStop) -> Unit)? = null) {
    Panel(onClose, board.stop.name) {
        when {
            board.failed -> PageNote(stringResource(R.string.mp5_failed))
            board.rows == null -> PageNote(stringResource(R.string.mp5_loading))
            board.rows.isEmpty() -> PageNote(stringResource(R.string.mp5_no_departures))
            else -> { LiveMark(board.rows.any { it.realTime }); board.rows.take(12).forEach { DepartureRow(it) } }
        }
        if (onGo != null) Wide(stringResource(R.string.mp2_directions), tag = "maps:board:go") { onGo(board.stop) }
        if (tr != null) BoardTools(board, tr, servers, onNotices)
        TransitCredit()
    }
}

/** The stops near a point with the lines that call there; a touch opens the table of departures. */
@Composable
internal fun NearDialog(near: NearBoard, miles: Boolean, onStop: (TStop) -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp5_near)) {
        when {
            near.failed -> PageNote(stringResource(R.string.mp5_failed))
            near.rows == null -> PageNote(stringResource(R.string.mp5_loading))
            near.rows.isEmpty() -> PageNote(stringResource(R.string.mp5_no_data))
            else -> near.rows.forEach { n ->
                Column(Modifier.fillMaxWidth().metroPress(onClick = { onStop(n.stop) }).padding(vertical = 6.dp).testTag("maps:transit:near:stop"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MetroText(n.stop.name, size = 18.sp, maxLines = 2, modifier = Modifier.weight(1f))
                        PageNote(distanceText(n.meters, miles = miles))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        n.lines.take(10).forEach { (line, color) -> LineBox(line, Color(color), Modifier.size(width = 52.dp, height = 28.dp)) }
                    }
                }
            }
        }
        TransitCredit()
    }
}
