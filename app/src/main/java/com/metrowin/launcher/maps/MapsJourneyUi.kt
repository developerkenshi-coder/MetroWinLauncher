package com.metrowin.launcher.maps

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

/** The colors of the line by kind of road (index from [Journey.roadKind]: usual, motorway, toll, ferry) and by slope (steep down, steep up). */
internal val ROAD_COLORS = intArrayOf(0, MapsStyle.Cobalt, MapsStyle.Magenta, MapsStyle.Cyan)
internal val TILT_COLORS = intArrayOf(MapsStyle.Cobalt, 0, MapsStyle.Red)

internal enum class JDialog { Costs, Stops, Save, Ask }

/** When you arrive going each way ([mode] is a [Travel] name or "Transit"). */
internal class Arrival(val mode: String, val at: Long, val seconds: Double)

/** A place found for a stop on the way: [meters] along the route, the place (null when the server did not answer) and how far it is from the line. */
internal class StopHit(val meters: Int, val place: Place?, val off: Double)

/** The result of a search that makes a route: the route, or the text to tell the user. */
internal class JourneyResult(val route: Route? = null, val error: Int = 0, val spot: Place? = null)

/** What the extras of the route hold (#11 to #20): the choices on the sheets and pages, and the searches. A search is one or a few requests, made when the user asks. */
internal class JourneyState(private val store: MapsStore, context: Context) {
    private val dir = File(context.filesDir, "maps_trips")
    var tint by mutableIntStateOf(0)
    var delayMin by mutableIntStateOf(0)
    var arrivals by mutableStateOf<List<Arrival>?>(null)
    var dialog by mutableStateOf<JDialog?>(null)
    var busy by mutableStateOf(false)
    var carLeg by mutableStateOf<Route?>(null)
    var station by mutableStateOf<Place?>(null)
    var fares by mutableStateOf(store.fares())
    var toll by mutableStateOf("")
    var currency by mutableStateOf(store.currency)
    var stopKind by mutableStateOf(Nearby.Fuel)
    var stopEvery by mutableIntStateOf(100)
    var stops by mutableStateOf<List<StopHit>?>(null)
    var note by mutableStateOf("")
    var trips by mutableStateOf(Trips.list(dir))
    var deleted by mutableStateOf<SavedTrip?>(null)

    /** A new route is on the screen: the choices made for the one before go. */
    fun reset() { tint = 0; arrivals = null; carLeg = null; station = null; toll = ""; stops = null; note = "" }

    fun setFare(agency: String, text: String) { store.setFare(agency, text); fares = store.fares() }

    /** An amount as the costs show it: two decimals, then the currency the user chose (none: the number alone). */
    fun money(v: Double) = plain(v) + if (currency.isBlank()) "" else " $currency"

    /** An amount for a field the user edits: the number alone. */
    fun plain(v: Double) = String.format(Locale.getDefault(), "%.2f", v)

    fun changeCurrency(text: String) { store.currency = text; currency = store.currency }

    /** The tolls declared the last time for this way (the same way driven again finds them), when none are written now. */
    fun loadToll(route: Route) { if (toll.isBlank()) Journey.tollKey(route)?.let { toll = store.toll(it) } }

    fun changeToll(route: Route, text: String) { toll = text; Journey.tollKey(route)?.let { store.setToll(it, text) } }

    fun saveTrip(trip: SavedTrip): Boolean = Trips.save(dir, trip, store.on(MapsOption.EncryptSpecial)).also { trips = Trips.list(dir) }

    fun deleteTrip(trip: SavedTrip) { Trips.delete(dir, trip.at); trips = Trips.list(dir); deleted = trip }

    fun undoDelete() { deleted?.let { saveTrip(it) }; deleted = null }

    private fun failed(id: Int = R.string.mp_route_failed) = JourneyResult(error = id)

    /** By car to the parking nearest to the end, on foot from there (#12). [via] is the start and the stops before the end. */
    suspend fun parkWalk(servers: MapsServers, tune: RouteTuning, language: String, name: String, via: List<Place>, end: Place, exclude: String, profile: String): JourneyResult = netIo {
        val found = MapsNet.nearby(end.lat, end.lon, Nearby.Parking.tag, language, name, servers) ?: return@netIo failed()
        val spot = found.firstOrNull() ?: return@netIo failed(R.string.mp10_no_parking)
        val car = MapsNet.routes(Travel.Car, via + spot, exclude, servers, profile)?.firstOrNull() ?: return@netIo failed()
        val foot = MapsNet.routes(Travel.Foot, listOf(spot, end), "", servers)?.firstOrNull() ?: return@netIo failed()
        JourneyResult(Journey.parkAndWalk(car, foot, spot, tune), spot = spot)
    }

    /**
     * By car to a railway station on the way, then public transport from there to the end (#13): the car stretch is kept in [carLeg], the trips go in [tr]. The stations are those inside
     * the corridor of the way ([Journey.corridor], at most [Journey.STATIONS]); each one is tried (the car to it, the trips from it at the time you would arrive) and the one that gets
     * you to the end first, the best connected, is kept. One request to find the stations, then two for each station tried: at most seven, once, when the user asks.
     */
    suspend fun parkRide(
        context: Context, servers: MapsServers, tune: RouteTuning, language: String, name: String, start: Place, end: Place, exclude: String, profile: String, tr: TransitSession,
    ): JourneyResult {
        val spot = Journey.stationSpot(start, end)
        val stations = netIo { MapsNet.inArea(Journey.box(spot.first, spot.second, Journey.stationRadius(start, end)), "railway=station", language, name, servers) } ?: return failed()
        val tried = Journey.corridor(stations, start, end)
        if (tried.isEmpty()) return failed(R.string.mp10_no_station)
        class Option(val station: Place, val car: Route, val plan: TPlan)
        val options = ArrayList<Option>()
        var error = R.string.mp10_no_station
        for (station in tried) {
            val car = netIo { MapsNet.routes(Travel.Car, listOf(start, station), exclude, servers, profile)?.firstOrNull()?.let { Trip.timed(it, Travel.Car, tune) } }
            if (car == null) { error = R.string.mp_route_failed; continue }
            tr.time = System.currentTimeMillis() + (car.seconds * 1000).toLong()
            tr.arriveBy = false
            val err = tr.search(context, servers, station, end, tune.walkKmh)
            tr.time = null
            val plan = tr.plan
            if (err != null || plan == null) { if (err != null) error = err; continue }
            options.add(Option(station, car, plan))
        }
        val best = Journey.earliest(options.map { o -> o.plan.itins.minOfOrNull { it.end } })?.let { options[it] } ?: return failed(error)
        // The search that ran last is not always the best one: the screen shows the best.
        tr.from = best.station; tr.to = end; tr.plan = best.plan; tr.index = 0; tr.detail = false
        carLeg = best.car
        this.station = best.station
        return JourneyResult(best.car, spot = best.station)
    }

    /** The arrival going each way when leaving [delayMin] minutes from now (#17): no traffic is guessed, the time is the one of the server. */
    suspend fun compare(context: Context, servers: MapsServers, tune: RouteTuning, start: Place, end: Place, transit: Boolean) {
        busy = true
        val now = System.currentTimeMillis()
        val delay = delayMin
        arrivals = netIo {
            val roads = Travel.entries.mapNotNull { t ->
                MapsNet.routes(t, listOf(start, end), "", servers)?.firstOrNull()?.let { r -> Trip.seconds(r, t, tune).let { Arrival(t.name, Journey.arrival(now, delay, it), it) } }
            }
            val bus = if (!transit) null else Transit.plan(
                Transit.planUrl(servers.transit, start, end, if (delay == 0) null else now + delay * 60_000L, false, store.transitFilters, tune.walkKmh), servers.transit, Transit.userAgent(context),
            )?.itins?.firstOrNull()?.let { Arrival("Transit", it.end, it.seconds.toDouble()) }
            (roads + listOfNotNull(bus)).sortedBy { it.at }
        }
        busy = false
    }

    /** Stops along a car route (#19): one search for each point, in turn (the search server takes one request a second). */
    suspend fun findStops(servers: MapsServers, language: String, name: String, route: Route, everyMeters: Double) {
        // One search at a time (a second touch would run two loops into one list), and the kind chosen at the start is the one used to the end.
        if (busy) return
        busy = true
        val tag = stopKind.tag
        try {
            stops = emptyList()
            for ((m, at) in Journey.waypoints(route.points, route.meters, everyMeters)) {
                val place = netIo { MapsNet.inArea(Journey.box(at.first, at.second, 1500.0), tag, language, name, servers)?.firstOrNull() }
                stops = (stops ?: emptyList()) + StopHit(m, place, place?.let { Geo.distance(at.first, at.second, it.lat, it.lon) } ?: 0.0)
            }
        } finally {
            busy = false
        }
    }
}


// --- the page Go

/** What the extras of the page Go ask of the screen. */
internal class JourneyGoActions(val onShortest: () -> Unit, val onDelay: (Int) -> Unit, val onCompare: () -> Unit, val onParkWalk: () -> Unit, val onParkRide: () -> Unit)

private val MODE_LABEL = mapOf("Car" to R.string.mp_car, "Bike" to R.string.mp_bike, "Foot" to R.string.mp_foot, "Transit" to R.string.mp3_transit)

/** In Options of the page Go: the order of the stops, when to leave and the arrival for each way, the walk from a car park, car and train (#11, #12, #13, #17). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.JourneyGoExtras(jr: JourneyState, stops: Int, a: JourneyGoActions) {
    val context = LocalContext.current
    if (stops >= 3) {
        Wide(stringResource(R.string.mp10_shortest), tag = "maps:go:shortest") { a.onShortest() }
        PageNote(stringResource(R.string.mp10_shortest_note, Journey.MAX_STOPS))
    }
    PageNote(stringResource(R.string.mp10_depart))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 15, 30, 60).forEach { m ->
            PageChip(if (m == 0) stringResource(R.string.mp5_now) else stringResource(R.string.mp10_in_min, m), jr.delayMin == m, "maps:depart:$m") { a.onDelay(m) }
        }
    }
    if (stops >= 1) {
        Wide(stringResource(R.string.mp10_compare), tag = "maps:go:compare") { a.onCompare() }
        jr.arrivals?.let { list ->
            if (list.isEmpty()) PageNote(stringResource(R.string.mp_route_failed))
            list.forEachIndexed { i, r ->
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag("maps:arrival:$i"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(r.mode.lowercase(), 24.dp, LocalMetroColors.current.foreground)
                    MetroText(
                        stringResource(R.string.mp10_arrival, stringResource(MODE_LABEL.getValue(r.mode)), clock(context, r.at), durationText(context, r.seconds)),
                        size = 18.sp, maxLines = 3, modifier = Modifier.weight(1f),
                    )
                }
            }
            PageNote(stringResource(R.string.mp10_compare_note))
        }
        Wide(stringResource(R.string.mp10_park_walk), tag = "maps:go:parkwalk") { a.onParkWalk() }
        Wide(stringResource(R.string.mp10_park_ride), tag = "maps:go:parkride") { a.onParkRide() }
        if (jr.busy) PageNote(stringResource(R.string.mp5_loading))
    }
}

// --- the sheet of a route

internal class JourneyRouteActions(val onCost: () -> Unit, val onStops: () -> Unit, val onSave: () -> Unit, val onHome: () -> Unit)

@Composable
private fun Swatch(color: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(Color(color)))
        MetroText(text, size = 16.sp, maxLines = 2)
    }
}

/** In the sheet of a route: the colors of the line, the car park and the walk, the cost, the stops on the way, the trip kept, home (#14, #15, #16, #18, #19, #20). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.JourneyRouteExtras(jr: JourneyState, route: Route, travel: Travel, heights: List<Double>?, tuning: RouteTuning, miles: Boolean, canHome: Boolean, a: JourneyRouteActions) {
    if (route.walkFrom >= 0) {
        val walk = remember(route) { (route.walkFrom + 1 until route.points.size).sumOf { Geo.distance(route.points[it - 1].first, route.points[it - 1].second, route.points[it].first, route.points[it].second) } }
        PageNote(stringResource(R.string.mp10_walk_from, distanceText(walk, miles = miles)), Modifier.testTag("maps:walkfrom"))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(R.string.mp10_tint_plain), jr.tint == 0, "maps:tint:0") { jr.tint = 0 }
        PageChip(stringResource(R.string.mp10_tint_slope), jr.tint == 1, "maps:tint:1") { jr.tint = 1 }
        PageChip(stringResource(R.string.mp10_tint_road), jr.tint == 2, "maps:tint:2") { jr.tint = 2 }
    }
    when (jr.tint) {
        1 -> if (heights == null) PageNote(stringResource(R.string.mp10_slope_need), Modifier.testTag("maps:tint:note")) else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Swatch(TILT_COLORS[2], stringResource(R.string.mp10_slope_up))
            Swatch(TILT_COLORS[0], stringResource(R.string.mp10_slope_down))
        }
        2 -> {
            val kinds = remember(route) { Journey.spans(route).map { Journey.roadKind(it.flags) }.filter { it != 0 }.toSet() }
            if (kinds.isEmpty()) PageNote(stringResource(R.string.mp10_road_none), Modifier.testTag("maps:tint:note")) else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                kinds.sorted().forEach { k -> Swatch(ROAD_COLORS[k], stringResource(listOf(0, R.string.mp3_n_motorway, R.string.mp3_n_toll, R.string.mp3_n_ferry)[k])) }
            }
            PageNote(stringResource(R.string.mp10_road_missing))
        }
    }
    if (travel == Travel.Car) LaunchedEffect(route) { jr.loadToll(route) }
    if (travel == Travel.Car) Journey.carCost(route.meters, tuning, Journey.amount(jr.toll) ?: 0.0)?.let { PageNote(stringResource(R.string.mp10_cost_total, jr.money(it)), Modifier.testTag("maps:cost:total")) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(R.string.mp10_cost), false, "maps:cost") { a.onCost() }
        if (travel == Travel.Car) PageChip(stringResource(R.string.mp10_stops), false, "maps:stops") { a.onStops() }
        PageChip(stringResource(R.string.mp10_trip_save), false, "maps:trip:save") { a.onSave() }
        if (canHome) PageChip(stringResource(R.string.mp10_home), false, "maps:route:home") { a.onHome() }
    }
    if (jr.note.isNotBlank()) PageNote(jr.note, Modifier.testTag("maps:trip:note"))
}

/** In the sheet of public transport trips: the cost of the trip shown (one ticket for each agency, at what the user wrote). */
@Composable
internal fun ColumnScope.JourneyTransitExtras(jr: JourneyState, itin: TItin?, onCost: () -> Unit) {
    if (itin == null) return
    val total = Journey.ticketsFor(itin.legs.filter { it.onLine }.map { it.agency to it.line }, jr.fares)
    if (total > 0) PageNote(stringResource(R.string.mp10_cost_total, jr.money(total)), Modifier.testTag("maps:cost:total"))
    PageChip(stringResource(R.string.mp10_cost), false, "maps:cost:transit") { onCost() }
}

/** At the top of the trips of a Park and Ride: the stretch by car that comes first. */
@Composable
internal fun ColumnScope.PnrNote(car: Route, station: Place?, miles: Boolean, onDrive: (() -> Unit)? = null) {
    val context = LocalContext.current
    PageNote(stringResource(R.string.mp10_pnr_note, station?.name.orEmpty(), distanceText(car.meters, miles = miles), durationText(context, car.seconds)), Modifier.testTag("maps:pnr"))
    // The car stretch is a route of its own: the drive can follow it to the station.
    if (onDrive != null) Wide(stringResource(R.string.mp10_pnr_drive), tag = "maps:pnr:drive") { onDrive() }
}

// --- windows

@Composable
internal fun JourneyAskDialog(onOn: () -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp10_extras_title), PanelAction(stringResource(R.string.mp5_turn_on), "maps:extras:on") { onOn() }) {
        PageNote(stringResource(R.string.mp10_ask))
    }
}

/**
 * The cost of the trip (#18): by car the fuel (from the numbers of the route) and the tolls the user writes (kept for that way); by public transport a price for each agency and, if the user
 * wants, for each line ([lines], the agency and the line of each ride), kept; and the currency written after the amounts (a few characters, no conversion).
 */
@Composable
internal fun CostDialog(jr: JourneyState, route: Route?, tuning: RouteTuning, agencies: List<String>, lines: List<Pair<String, String>> = emptyList(), onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp10_cost_title)) {
        if (agencies.isNotEmpty()) {
            val names = agencies.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            names.forEach { name ->
                var text by remember(name) { mutableStateOf(jr.fares[name]?.let { jr.plain(it) } ?: "") }
                MetroTextField(text, { text = it.take(8); jr.setFare(name, text) }, stringResource(R.string.mp10_cost_ticket, name), Modifier.fillMaxWidth().testTag("maps:cost:fare"), keyboardType = KeyboardType.Decimal)
            }
            // A line may cost more or less than the rest of its agency: its price, when written, counts instead.
            lines.map { it.first.trim() to it.second.trim() }.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.distinct().forEach { (agency, line) ->
                val key = Journey.lineKey(agency, line)
                var text by remember(key) { mutableStateOf(jr.fares[key]?.let { jr.plain(it) } ?: "") }
                MetroTextField(text, { text = it.take(8); jr.setFare(key, text) }, stringResource(R.string.mp10_cost_ticket_line, line, agency), Modifier.fillMaxWidth().testTag("maps:cost:fare:line"), keyboardType = KeyboardType.Decimal)
            }
            PageNote(stringResource(R.string.mp10_cost_total, jr.money(Journey.ticketsFor(lines.ifEmpty { names.map { it to "" } }, jr.fares))))
        } else if (route != null) {
            LaunchedEffect(route) { jr.loadToll(route) }
            if (tuning.litersPer100 > 0 && tuning.price > 0) PageNote(stringResource(R.string.mp10_cost_fuel, jr.money(Trip.liters(route.meters, tuning) * tuning.price)))
            else PageNote(stringResource(R.string.mp10_cost_fuel_missing))
            MetroTextField(jr.toll, { jr.changeToll(route, it.take(8)) }, stringResource(R.string.mp10_cost_toll), Modifier.fillMaxWidth().testTag("maps:cost:toll"), keyboardType = KeyboardType.Decimal)
            Journey.carCost(route.meters, tuning, Journey.amount(jr.toll) ?: 0.0)?.let { PageNote(stringResource(R.string.mp10_cost_total, jr.money(it))) }
        }
        MetroTextField(jr.currency, { jr.changeCurrency(it) }, stringResource(R.string.mp10_cost_currency), Modifier.fillMaxWidth().testTag("maps:cost:currency"))
        PageNote(stringResource(R.string.mp10_cost_note))
    }
}

/** Stops along a car route (#19): what to look for and how often, the places found in order along the way. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopsDialog(jr: JourneyState, miles: Boolean, onFind: (Nearby, Double) -> Unit, onPick: (Place) -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp10_stops)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Nearby.Fuel, Nearby.Cafe, Nearby.Toilets).forEach { n -> PageChip(stringResource(n.label), jr.stopKind == n, "maps:stops:kind:${n.kind}") { jr.stopKind = n } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(50, 100, 150).forEach { n -> PageChip(stringResource(R.string.mp10_stops_every, n.toString() + if (miles) " mi" else " km"), jr.stopEvery == n, "maps:stops:every:$n") { jr.stopEvery = n } }
        }
        Wide(stringResource(R.string.mp10_stops_find), ButtonRole.Primary, "maps:stops:find") { onFind(jr.stopKind, jr.stopEvery * (if (miles) 1609.344 else 1000.0)) }
        PageNote(stringResource(R.string.mp10_stops_note))
        if (jr.busy) PageNote(stringResource(R.string.mp5_loading))
        jr.stops?.let { list ->
            if (list.isEmpty() && !jr.busy) PageNote(stringResource(R.string.mp10_stops_short))
            list.forEachIndexed { i, h ->
                val place = h.place
                if (place == null) PageNote(stringResource(R.string.mp10_stops_none, distanceText(h.meters.toDouble(), miles = miles)))
                else Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = { onPick(place) }).testTag("maps:stops:hit:$i"), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(stringResource(R.string.mp10_stops_row, distanceText(h.meters.toDouble(), miles = miles), place.name, distanceText(h.off, miles = miles)), size = 18.sp, maxLines = 4)
                }
            }
        }
    }
}

/** The trip is kept with a name and a note (#20). */
@Composable
internal fun SaveTripDialog(defaultName: String, onSave: (String, String) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf(defaultName) }
    var note by remember { mutableStateOf("") }
    Panel(onClose, stringResource(R.string.mp10_trip_save), PanelAction(stringResource(R.string.mp10_trip_save), "maps:trip:ok") { onSave(name.trim().ifBlank { defaultName }, note.trim()) }) {
        MetroTextField(name, { name = it.take(60) }, stringResource(R.string.mp10_trip_name), Modifier.fillMaxWidth().testTag("maps:trip:name"))
        MetroTextField(note, { note = it.take(400) }, stringResource(R.string.mp10_trip_notes), Modifier.fillMaxWidth().testTag("maps:trip:notes"), singleLine = false)
    }
}

/** The trips kept, in the page Saved (#20): a touch opens one with its route, its stops, its note and the part of the map it had. */
@Composable
internal fun ColumnScope.TripsSection(jr: JourneyState, onOpen: (SavedTrip) -> Unit) {
    val context = LocalContext.current
    if (jr.trips.isEmpty() && jr.deleted == null) return
    PageNote(stringResource(R.string.mp10_trips).uppercase(Locale.getDefault()), Modifier.testTag("maps:trips"))
    jr.deleted?.let {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageNote(stringResource(R.string.mp10_trip_deleted), Modifier.weight(1f))
            PageChip(stringResource(R.string.mp2_undo), true, "maps:trip:undo") { jr.undoDelete() }
        }
    }
    jr.trips.forEachIndexed { i, t ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).metroPress(onClick = { onOpen(t) }).testTag("maps:trip:$i"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(t.travel.name.lowercase(), 24.dp, LocalMetroColors.current.foreground)
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    MetroText(t.name, size = 18.sp, maxLines = 4)
                    PageNote(DateFormat.getMediumDateFormat(context).format(Date(t.at)) + if (t.note.isNotBlank()) " · " + t.note.lines().first() else "")
                }
            }
            SquareButton(Mark.Close, stringResource(R.string.mp2_remove), "maps:trip:del:$i") { jr.deleteTrip(t) }
        }
    }
}
