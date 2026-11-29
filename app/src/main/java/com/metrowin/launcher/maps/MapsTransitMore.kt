package com.metrowin.launcher.maps

import androidx.compose.ui.res.pluralStringResource

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.metrowin.launcher.ui.components.Mark
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A favorite stop of public transport: all its lines ([all]) or only the [lines] named. */
data class FavStop(val id: String, val name: String, val lat: Double, val lon: Double, val all: Boolean, val lines: List<String>) {
    internal fun keeps(d: TDeparture) = all || d.line in lines

    companion object {
        fun encode(list: List<FavStop>): String = JSONArray(list.map { f ->
            JSONObject().put("id", f.id).put("n", f.name).put("la", f.lat).put("lo", f.lon).put("all", f.all).put("l", JSONArray(f.lines))
        }).toString()

        fun decode(text: String?): List<FavStop> = runCatching {
            val a = JSONArray(text ?: return emptyList())
            List(a.length()) {
                val o = a.getJSONObject(it)
                val l = o.optJSONArray("l")
                FavStop(o.getString("id"), o.optString("n").take(80), o.getDouble("la"), o.getDouble("lo"), o.optBoolean("all"), List(l?.length() ?: 0) { i -> l!!.getString(i).take(20) })
            }
        }.getOrDefault(emptyList()).take(TransitMore.MAX_FAVS)

        /** The stop in or out of the favorites as a whole (all its lines). Past the limit nothing is added. */
        internal fun toggleStop(list: List<FavStop>, stop: TStop): List<FavStop> {
            val old = list.firstOrNull { it.id == stop.id }
            return when {
                old == null -> if (list.size >= TransitMore.MAX_FAVS) list else list + FavStop(stop.id, stop.name, stop.lat, stop.lon, true, emptyList())
                old.all && old.lines.isEmpty() -> list - old
                else -> list.map { if (it === old) old.copy(all = !old.all) else it }.filter { it.all || it.lines.isNotEmpty() }
            }
        }

        /** One line of the stop in or out of the favorites. */
        internal fun toggleLine(list: List<FavStop>, stop: TStop, line: String): List<FavStop> {
            val old = list.firstOrNull { it.id == stop.id }
            return when {
                old == null -> if (list.size >= TransitMore.MAX_FAVS) list else list + FavStop(stop.id, stop.name, stop.lat, stop.lon, false, listOf(line))
                else -> list.map { if (it === old) old.copy(lines = if (line in old.lines) old.lines - line else old.lines + line) else it }.filter { it.all || it.lines.isNotEmpty() }
            }
        }
    }
}

/** A site to open for a timetable: [label] is the company (or its line when [line] is not empty). */
internal class TLink(val label: String, val line: String, val url: String)

/** The delays of the last runs of a line at a stop: the minutes of the runs the feed knew live, newest last ([runs] is how many runs had gone). */
internal class PastLine(val line: String, val color: Int, val delays: List<Int>, val runs: Int) {
    val average get() = if (delays.isEmpty()) 0 else Math.round(delays.average()).toInt()
}

/** What is worked out from the answers of the service, without the network. */
internal object TransitLogic {
    /** The next 4:00 after [now] in [zone] (the stop's; the phone's when the feed gives none): the service of a day goes on past midnight, so the last vehicle of the day is the last before it. */
    fun serviceEnd(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        var end = t.toLocalDate().atTime(4, 0).atZone(zone)
        if (!end.isAfter(t)) end = end.plusDays(1)
        return end.toInstant().toEpochMilli()
    }

    /**
     * Lines of a stop as (name, color): two lines with the same name of different companies are two lines (MT75), and each takes the name of its company after it so that they can be told
     * apart; a name that is only one line's stays as it is.
     */
    fun named(lines: Map<Pair<String, String>, Int>): List<Pair<String, Int>> {
        val twice = lines.keys.groupBy { it.first }.filterValues { it.size > 1 }.keys
        return lines.map { (k, color) -> (if (k.first in twice && k.second.isNotBlank()) k.first + " · " + k.second else k.first) to color }
    }

    /** The time somebody picked ([hour], [minute]) as the next such moment after [now] in [zone]: a time that falls in the hour lost at the change to summer time comes out an hour later, as the clock shows it. */
    fun pickTime(now: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        var at = ZonedDateTime.of(t.toLocalDate(), java.time.LocalTime.of(hour, minute), zone)
        if (at.toInstant().toEpochMilli() < now) at = ZonedDateTime.of(t.toLocalDate().plusDays(1), java.time.LocalTime.of(hour, minute), zone)
        return at.toInstant().toEpochMilli()
    }

    /** The zone of a stop as the feed names it; the phone's own when the name is missing or not one. */
    fun zoneOf(tz: String, phone: ZoneId = ZoneId.systemDefault()): ZoneId = runCatching { ZoneId.of(tz) }.getOrElse { phone }

    /**
     * How a moment reads at a stop (MT73, MT76): the days after today there (0 today, 1 after midnight) and, when the stop's clock is not the phone's at that moment, the short name of the zone.
     * With no zone given (the feed gave none) the phone's clock is the stop's.
     */
    fun mark(ms: Long, now: Long, tz: String, phone: ZoneId = ZoneId.systemDefault()): Pair<Int, String> {
        val zone = if (tz.isEmpty()) phone else zoneOf(tz, phone)
        val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()).toInt()
        val other = zone.rules.getOffset(Instant.ofEpochMilli(ms)) != phone.rules.getOffset(Instant.ofEpochMilli(ms))
        val name = if (other) java.util.TimeZone.getTimeZone(zone).let { it.getDisplayName(it.inDaylightTime(java.util.Date(ms)), java.util.TimeZone.SHORT, Locale.ROOT) } else ""
        return days.coerceAtLeast(0) to name
    }

    /** The last run of each line among [rows] (the ones cancelled left out), the lines in order. */
    fun lastByLine(rows: List<TDeparture>): List<TDeparture> =
        rows.filter { !it.cancelled && it.line.isNotEmpty() }.groupBy { it.line to it.agency }.map { (_, l) -> l.maxBy { it.at } }.sortedWith(compareBy({ it.line.length }, { it.line }))

    /** The runs that had gone at [now], by line: up to five delays each, from the runs the feed knew live. */
    fun pastDelays(rows: List<TDeparture>, now: Long): List<PastLine> =
        rows.filter { !it.cancelled && it.line.isNotEmpty() && it.at <= now }.groupBy { it.line to it.agency }.map { (key, l) ->
            val line = key.first
            val sorted = l.sortedBy { it.at }
            PastLine(line, sorted.last().color, sorted.filter { it.realTime }.takeLast(5).map { it.delayMin }, sorted.size)
        }.sortedWith(compareBy({ it.line.length }, { it.line }))

    /** The sites of the companies of [rows] and the pages of their lines, as the feed gives them. */
    fun links(rows: List<TDeparture>): List<TLink> {
        val seen = HashSet<String>()
        val out = ArrayList<TLink>()
        rows.forEach { d -> if (d.agencyUrl.isNotEmpty() && seen.add("a" + d.agencyUrl)) out.add(TLink(d.agency.ifEmpty { host(d.agencyUrl) }, "", d.agencyUrl)) }
        rows.forEach { d -> if (d.routeUrl.isNotEmpty() && seen.add("r" + d.routeUrl)) out.add(TLink(d.agency, d.line, d.routeUrl)) }
        return out.take(8)
    }

    private fun host(url: String) = runCatching { java.net.URL(url).host }.getOrDefault(url)

    /** The ticket page of each company of the stretches on a line: its page of fares, or its site when it has none. Companies with neither are left out. */
    fun tickets(legs: List<TLeg>): List<Pair<String, String>> =
        legs.filter { it.onLine }.mapNotNull { l -> l.fareUrl.ifEmpty { l.agencyUrl }.takeIf { it.isNotEmpty() }?.let { l.agency.ifEmpty { host(it) } to it } }.distinctBy { it.second }

    /**
     * The trips without a line the feed says is closed to a wheelchair, and how many were left out; -1 as the count when none was left (so all are given back, to say the
     * feed does not know of one).
     */
    fun accessibleOnly(itins: List<TItin>): Pair<List<TItin>, Int> {
        val ok = itins.filter { t -> t.legs.none { it.onLine && it.access < 0 } }
        return if (ok.isEmpty() && itins.isNotEmpty()) itins to -1 else ok to itins.size - ok.size
    }

    /** The companies of the lines of [itins], each once, in the order they come (the first trip first). */
    fun companies(itins: List<TItin>): List<String> = itins.flatMap { t -> t.legs.filter { it.onLine }.map { it.agency } }.filter { it.isNotBlank() }.distinct()

    /** The trips that ride a line of [company]. */
    fun withCompany(itins: List<TItin>, company: String): List<TItin> = itins.filter { t -> t.legs.any { it.onLine && it.agency == company } }

    /** True when the trip has a line on which the feed does not say whether a wheelchair can ride. */
    fun accessUnknown(t: TItin) = t.legs.any { it.onLine && it.access == 0 }
}

/** The stop near you: [state] 0 is loading, 1 found, 2 none near, 3 not reached. */
internal class Here(val near: TNear?, val rows: List<TDeparture>?, val state: Int)

/** The runs of an extra request on a stop (past or last): [rows] null while it loads. */
internal class Extra(val rows: List<TDeparture>?, val failed: Boolean)

/** The last trip of the day: [state] 0 loading, 1 found, 2 none, 3 not reached. */
internal class TripLast(val itin: TItin?, val state: Int)

/**
 * What public transport holds besides the trips: the stop where you are, the favorite stops and lines, the past runs and the last vehicle of a stop, the last trip.
 * Everything is one request, made when the user touches the button for it (the answers are kept five minutes), and the alerts are alarms of the phone.
 */
internal class TransitMore(private val store: MapsStore) {
    var favs by mutableStateOf(store.transitFavs)
        private set
    var favOpen by mutableStateOf(false)
    var favRows by mutableStateOf(emptyMap<String, List<TDeparture>?>())
    var here by mutableStateOf<Here?>(null)
    var past by mutableStateOf<Extra?>(null)
    var last by mutableStateOf<Extra?>(null)
    var tripLast by mutableStateOf<TripLast?>(null)
    var accessNote by androidx.compose.runtime.mutableIntStateOf(0)
    var alarms by mutableStateOf(emptySet<String>())

    companion object {
        const val MAX_FAVS = 8
        /** Requests of the moving vehicles for one day: a minute apart this is four hours of watching. */
        const val LIVE_DAY = 240
        const val HERE_METERS = 150
        const val FAR_METERS = 700
    }

    fun toggleStop(stop: TStop): Int? { val n = FavStop.toggleStop(favs, stop); if (n === favs) return R.string.mp11_fav_full; save(n); return null }

    fun toggleLine(stop: TStop, line: String): Int? { val n = FavStop.toggleLine(favs, stop, line); if (n === favs) return R.string.mp11_fav_full; save(n); return null }

    private fun save(list: List<FavStop>) { favs = list; store.transitFavs = list }

    /** A new stop to look at: what was asked of the last one is forgotten. */
    fun forgetStop() { past = null; last = null }

    fun forgetTrip() { tripLast = null; accessNote = 0 }

    private fun agent(context: Context) = Transit.userAgent(context)

    /** The stop nearest you with its departures: a request for the stops within 150 m (then within 700 m when none) and one for the table of the stop. */
    suspend fun loadHere(context: Context, servers: MapsServers, lat: Double, lon: Double) {
        here = Here(null, null, 0)
        val s = servers.transit
        val a = agent(context)
        here = netIo {
            var near = Transit.near(Transit.nearUrl(s, lat, lon, HERE_METERS), s, a, lat, lon)
            if (near != null && near.isEmpty()) near = Transit.near(Transit.nearUrl(s, lat, lon, FAR_METERS), s, a, lat, lon)
            val first = near?.firstOrNull()
            when {
                near == null -> Here(null, null, 3)
                first == null -> Here(null, null, 2)
                else -> Transit.departures(Transit.departuresUrl(s, first.stop.id, 10), s, a).let { Here(first, it, if (it == null) 3 else 1) }
            }
        }
    }

    /** The departures of each favorite stop, one request each (at most [MAX_FAVS]). */
    suspend fun loadFavs(context: Context, servers: MapsServers) {
        favRows = emptyMap()
        for (f in favs) {
            val rows = netIo { Transit.departures(Transit.departuresUrl(servers.transit, f.id, 20), servers.transit, agent(context)) }
            favRows = favRows + (f.id to rows)
        }
    }

    suspend fun loadPast(context: Context, servers: MapsServers, stop: TStop) {
        past = Extra(null, false)
        val rows = netIo { Transit.departures(Transit.pastUrl(servers.transit, stop.id), servers.transit, agent(context)) }
        past = Extra(rows, rows == null)
    }

    suspend fun loadLast(context: Context, servers: MapsServers, stop: TStop) {
        last = Extra(null, false)
        val rows = netIo { Transit.departures(Transit.lastUrl(servers.transit, stop.id, TransitLogic.serviceEnd(System.currentTimeMillis(), TransitLogic.zoneOf(stop.tz))), servers.transit, agent(context)) }
        last = Extra(rows, rows == null)
    }

    /** The last trip of the day from [from] to [to]: the search runs backwards from 4:00 (one request) and the latest start is the one. */
    suspend fun loadTripLast(context: Context, servers: MapsServers, from: Place, to: Place, f: TransitFilters, walkKmh: Int) {
        tripLast = TripLast(null, 0)
        val url = Transit.planUrl(servers.transit, from, to, TransitLogic.serviceEnd(System.currentTimeMillis()), true, f, walkKmh)
        val plan = netIo { Transit.plan(url, servers.transit, agent(context)) }
        tripLast = when {
            plan == null -> TripLast(null, 3)
            plan.itins.isEmpty() -> TripLast(null, 2)
            else -> TripLast(plan.itins.maxBy { it.start }, 1)
        }
    }

    /** An alert 30 minutes before [at]: set or taken back. The text to tell the user. */
    fun toggleAlarm(context: Context, key: String, at: Long, line: String, time: Long, stop: String): Int {
        if (key in alarms || TransitAlarm.isSet(context, key)) { TransitAlarm.cancel(context, key); alarms = alarms - key; return R.string.mp5_alarm_off }
        if (!TransitAlarm.set(context, key, at - 30 * 60_000L, context.getString(R.string.mp11_last_title), context.getString(R.string.mp11_last_text, line, clock(context, time), stop))) return R.string.mp5_too_late
        alarms = alarms + key
        return TransitAlarm.said(context)
    }
}

// --- the stop where you are, in the sheet of the map

/** The box "Stop here" in the sheet of Explore (public transport on): the nearest stop (within 150 m, or the nearest with its distance) and what leaves it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.HereContent(more: TransitMore, miles: Boolean, onFind: () -> Unit, onStop: (TStop) -> Unit, onClose: (() -> Unit)? = null) {
    val context = LocalContext.current
    // The cross takes the card away at once (the swipe down does too); it comes back from the options of public transport or the layers.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MetroText(stringResource(R.string.mp11_here), size = 26.sp, maxLines = 2, modifier = Modifier.weight(1f).testTag("maps:here:title"))
        if (onClose != null) SquareButton(Mark.Close, stringResource(R.string.mp_close), "maps:here:close", onClick = onClose)
    }
    val h = more.here
    when {
        h == null -> {
            PageNote(stringResource(R.string.mp11_here_note))
            Wide(stringResource(R.string.mp11_here_find), ButtonRole.Primary, "maps:here:find") { onFind() }
        }
        h.state == 0 -> PageNote(stringResource(R.string.mp5_loading))
        h.state == 3 -> { PageNote(stringResource(R.string.mp5_failed)); Wide(stringResource(R.string.mp11_here_find), tag = "maps:here:find") { onFind() } }
        h.state == 2 || h.near == null -> { PageNote(stringResource(R.string.mp11_here_none, distanceText(TransitMore.FAR_METERS.toDouble(), miles = miles))); Wide(stringResource(R.string.mp11_here_find), tag = "maps:here:find") { onFind() } }
        else -> {
            val near = h.near
            Row(Modifier.fillMaxWidth().metroPress(onClick = { onStop(near.stop) }).padding(vertical = 4.dp).testTag("maps:here:stop"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText(near.stop.name, size = 20.sp, maxLines = 2, color = LocalAccent.current, modifier = Modifier.weight(1f))
                PageNote(distanceText(near.meters, miles = miles))
            }
            if (near.meters > TransitMore.HERE_METERS) PageNote(stringResource(R.string.mp11_here_far, distanceText(TransitMore.HERE_METERS.toDouble(), miles = miles)))
            val rows = h.rows.orEmpty().filter { it.at >= System.currentTimeMillis() - 60_000L }
            if (rows.isEmpty()) PageNote(stringResource(R.string.mp5_no_departures))
            rows.take(6).forEach { DepartureRow(it) }
            TimetableLinks(TransitLogic.links(h.rows.orEmpty()))
            Wide(stringResource(R.string.mp11_here_board), tag = "maps:here:board") { onStop(near.stop) }
        }
    }
    TransitCredit()
}

/** The sites of the companies and of their lines: a touch opens one with the system's chooser of links. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimetableLinks(links: List<TLink>) {
    if (links.isEmpty()) return
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        links.forEachIndexed { i, l ->
            PageChip(stringResource(R.string.mp11_timetable, l.line.ifEmpty { l.label }), false, "maps:transit:sheet:$i") { openUrl(context, l.url) }
        }
    }
}

// --- the table of a stop: favorites, runs gone, last vehicle

/** What the table of a stop can do besides listing: the favorites, the delays of the runs gone and the last vehicle of the day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.BoardTools(board: Board, tr: TransitSession, servers: MapsServers, onNotices: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val more = tr.more
    val rows = board.rows.orEmpty()
    val fav = more.favs.firstOrNull { it.id == board.stop.id }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(if (fav?.all == true) R.string.mp11_fav_stop_on else R.string.mp11_fav_stop), fav?.all == true, "maps:board:fav") { more.toggleStop(board.stop)?.let { MetroToast.show(context, it) } }
        rows.map { it.line }.filter { it.isNotEmpty() }.distinct().take(8).forEach { line ->
            val on = fav != null && line in fav.lines
            PageChip((if (on) "★ " else "☆ ") + line, on, "maps:board:fav:$line") { more.toggleLine(board.stop, line)?.let { MetroToast.show(context, it) } }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(R.string.mp11_past), more.past != null, "maps:board:past") { scope.launch { more.loadPast(context, servers, board.stop) } }
        PageChip(stringResource(R.string.mp11_last), more.last != null, "maps:board:last") { scope.launch { more.loadLast(context, servers, board.stop) } }
    }
    more.past?.let { PastView(it) }
    more.last?.let { e -> LastView(e, board.stop, more, onNotices) }
    TimetableLinks(TransitLogic.links(rows))
}

@Composable
private fun PastView(e: Extra) {
    val now = System.currentTimeMillis()
    when {
        e.failed -> PageNote(stringResource(R.string.mp5_failed))
        e.rows == null -> PageNote(stringResource(R.string.mp5_loading))
        else -> {
            val lines = TransitLogic.pastDelays(e.rows, now)
            if (lines.isEmpty()) PageNote(stringResource(R.string.mp11_past_none), Modifier.testTag("maps:board:past:none"))
            lines.forEach { p ->
                Row(Modifier.fillMaxWidth().testTag("maps:board:past:line"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    LineBox(p.line, Color(p.color), Modifier.widthIn(min = 52.dp))
                    if (p.delays.isEmpty()) PageNote(stringResource(R.string.mp11_past_nolive), Modifier.weight(1f))
                    else MetroText(p.delays.joinToString(" · ") { if (it > 0) "+$it" else it.toString() } + " · " + stringResource(R.string.mp11_past_avg, p.average), size = 16.sp, maxLines = 3, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LastView(e: Extra, stop: TStop, more: TransitMore, onNotices: () -> Unit) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    when {
        e.failed -> PageNote(stringResource(R.string.mp5_failed))
        e.rows == null -> PageNote(stringResource(R.string.mp5_loading))
        else -> {
            val last = TransitLogic.lastByLine(e.rows)
            if (last.isEmpty()) PageNote(stringResource(R.string.mp11_last_none), Modifier.testTag("maps:board:last:none"))
            last.forEach { d ->
                val key = "last_${stop.id}_${d.line}_${d.at}"
                Column(Modifier.fillMaxWidth().testTag("maps:board:last:line"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        LineBox(d.line, Color(d.color), Modifier.widthIn(min = 52.dp))
                        MetroText(d.head, size = 16.sp, maxLines = 2, modifier = Modifier.weight(1f))
                        TimeText(d.at, d.delayMin, tz = d.tz)
                    }
                    if (d.at < now) PageNote(stringResource(R.string.mp11_last_gone))
                    else PageChip(stringResource(if (key in more.alarms) R.string.mp11_last_alert_on else R.string.mp11_last_alert), key in more.alarms, "maps:board:last:alert") {
                        onNotices(); MetroToast.show(context, more.toggleAlarm(context, key, d.at, d.line, d.at, stop.name))
                    }
                }
            }
        }
    }
}

// --- favorites: the page "Transit" of Saved

/** The row of Saved that opens the favorite stops and lines. */
@Composable
internal fun ColumnScope.TransitSavedRow(count: Int, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).metroPress(onClick = onOpen).testTag("maps:saved:transit"),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph("transit", 24.dp, LocalMetroColors.current.foreground)
        MetroText(stringResource(R.string.mp11_favs_title), size = 18.sp, maxLines = 2, modifier = Modifier.weight(1f))
        if (count > 0) PageNote(count.toString())
    }
}

/** The favorite stops with what leaves each: one request for each, when the page opens (at most eight); a touch on a stop opens its table. */
@Composable
internal fun FavoritesDialog(tr: TransitSession, servers: MapsServers, onStop: (TStop) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val more = tr.more
    LaunchedEffect(Unit) { more.loadFavs(context, servers) }
    Panel(onClose, stringResource(R.string.mp11_favs_title)) {
        if (more.favs.isEmpty()) PageNote(stringResource(R.string.mp11_favs_empty), Modifier.testTag("maps:favs:empty"))
        more.favs.forEach { f ->
            val stop = TStop(f.name, f.id, f.lat, f.lon, 0, 0)
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("maps:favs:stop"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth().metroPress(onClick = { onStop(stop) }), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(f.name, size = 20.sp, maxLines = 2, color = LocalAccent.current, modifier = Modifier.weight(1f))
                    if (!f.all) PageNote(f.lines.joinToString(" "))
                }
                val rows = more.favRows
                when {
                    f.id !in rows -> PageNote(stringResource(R.string.mp5_loading))
                    rows[f.id] == null -> PageNote(stringResource(R.string.mp5_failed))
                    else -> {
                        val next = rows[f.id].orEmpty().filter { f.keeps(it) && it.at >= System.currentTimeMillis() - 60_000L }.take(4)
                        if (next.isEmpty()) PageNote(stringResource(R.string.mp5_no_departures))
                        next.forEach { DepartureRow(it) }
                    }
                }
            }
        }
        PageNote(stringResource(R.string.mp11_favs_note))
        TransitCredit()
    }
}

// --- the trip: ticket, last trip, wheelchair

/** Under the detail of a trip: the ticket page of each company, the last trip of the day with its alert, and what the feed says of the wheelchair. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TripExtras(tr: TransitSession, itin: TItin, a: TransitActions) {
    val context = LocalContext.current
    val more = tr.more
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitLogic.tickets(itin.legs).forEachIndexed { i, (agency, url) -> PageChip(stringResource(R.string.mp11_ticket, agency), false, "maps:transit:ticket:$i") { openUrl(context, url) } }
        PageChip(stringResource(R.string.mp11_trip_last), more.tripLast != null, "maps:transit:last") { a.onLast() }
    }
    more.tripLast?.let { l ->
        when {
            l.state == 0 -> PageNote(stringResource(R.string.mp5_loading))
            l.state == 3 -> PageNote(stringResource(R.string.mp5_failed))
            l.itin == null -> PageNote(stringResource(R.string.mp11_trip_last_none))
            else -> {
                val first = l.itin.legs.firstOrNull { it.onLine }
                val key = "last${l.itin.start}"
                PageNote(
                    stringResource(R.string.mp11_trip_last_at, clock(context, l.itin.start, first?.from?.tz.orEmpty()), clock(context, l.itin.end, l.itin.legs.last().to.tz), first?.line.orEmpty(), first?.from?.name.orEmpty()),
                    Modifier.testTag("maps:transit:last:text"),
                )
                PageChip(stringResource(if (key in more.alarms) R.string.mp11_last_alert_on else R.string.mp11_last_alert), key in more.alarms, "maps:transit:last:alert") { a.onAlarmLast(l.itin) }
            }
        }
    }
    if (tr.filters.access == 1) {
        when {
            more.accessNote < 0 -> PageNote(stringResource(R.string.mp11_access_none), Modifier.testTag("maps:transit:access:none"))
            more.accessNote > 0 -> PageNote(pluralStringResource(R.plurals.mp11_access_hidden, more.accessNote, more.accessNote))
        }
        if (TransitLogic.accessUnknown(itin)) PageNote(stringResource(R.string.mp11_access_unknown), Modifier.testTag("maps:transit:access:unknown"))
    }
}

/** The line of a stretch about the wheelchair, shown while the filter is on. */
@Composable
internal fun AccessLine(leg: TLeg) {
    when (leg.access) {
        1 -> PageNote(stringResource(R.string.mp11_acc_yes))
        -1 -> MetroText(stringResource(R.string.mp11_acc_no), size = 14.sp, color = LATE, maxLines = 2)
        else -> PageNote(stringResource(R.string.mp11_acc_unknown))
    }
}
