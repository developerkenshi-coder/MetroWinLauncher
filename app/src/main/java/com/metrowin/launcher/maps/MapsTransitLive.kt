package com.metrowin.launcher.maps

import kotlinx.coroutines.launch

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** One stretch of a trip between two stops, from the service: where it runs, when ([dep], [arr] in ms: the live times when [real]) and which line. */
internal class Seg(val trip: String, val name: String, val color: Int, val points: List<Pair<Double, Double>>, val dep: Long, val arr: Long, val real: Boolean) {
    /** Meters from the start of the line to each of its points, worked out once: the place at a share of the way is then a search, not a walk along the line. */
    val along: DoubleArray by lazy {
        DoubleArray(points.size).also { a -> for (i in 1 until points.size) a[i] = a[i - 1] + Geo.distance(points[i - 1].first, points[i - 1].second, points[i].first, points[i].second) }
    }

    /** The point of the line at [fraction] (0 to 1) of its length, the same as [Trip.pointAt] but by binary search. */
    fun pointAt(fraction: Double): Pair<Double, Double> {
        if (points.size < 2) return points.first()
        val total = along.last()
        if (total == 0.0) return points.first()
        val target = total * fraction.coerceIn(0.0, 1.0)
        // The first stretch that ends at or after the target (the last one when none does).
        var lo = 1
        var hi = points.lastIndex
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (along[mid] >= target) hi = mid else lo = mid + 1 }
        val len = along[lo] - along[lo - 1]
        val t = if (len == 0.0) 0.0 else ((target - along[lo - 1]) / len).coerceIn(0.0, 1.0)
        val a = points[lo - 1]
        val b = points[lo]
        return a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t
    }
}

/** A vehicle to draw, where it is thought to be now. [real] is true when the times behind the place are live ones, false when they are those of the timetable. */
internal class Vehicle(
    val lat: Double, val lon: Double, val name: String, val color: Int, val real: Boolean,
    /** The way it is going, degrees clockwise from north (NaN while it stands at a stop), and the places it was at in the last three minutes, oldest first (MG81, MG82). */
    val bearing: Float = Float.NaN, val trail: List<Pair<Double, Double>> = emptyList(),
    /** The trip it belongs to: the layer follows one vehicle from one answer to the next by it. */
    val trip: String = "",
)

/** The vehicles that move: what the service gives is the stretches between stops with their times, and the place is the one the time puts on the line (nothing is sent by the vehicle). */
internal object Live {
    const val MIN_ZOOM = 14
    /** The positions are worked out four times a second (every twenty seconds a bus at 30 km/h jumped 170 m): the place the time puts on the line, with no request. */
    const val TICK_MS = 250L
    /** A vehicle that a new answer moves by more than this (a delay that was revised) slides to its new place in [EASE_MS], it does not jump. */
    const val JUMP_METERS = 30.0
    const val EASE_MS = 1500L
    const val REQUEST_MS = 60_000L
    /** A move of the map out of what was asked is answered after this, not sooner. */
    const val MOVED_MS = 20_000L
    const val MAX_SHOWN = 150
    private const val WINDOW_MS = 2 * 60_000L
    private const val MAX_SEG_MS = 40 * 60_000L
    private const val DWELL_MS = 5 * 60_000L

    /** The stretches of an answer of the service. Those of long journeys (a night train takes hours between two stops) and with no line are left out. Null when the text is not an answer. */
    fun parse(json: String): List<Seg>? = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { i ->
            // A stretch that is not written as expected is left out and the rest stay (MT32).
            runCatching {
                val o = a.getJSONObject(i)
                val dep = Transit.ms(o.optString("departure").ifEmpty { o.optString("scheduledDeparture") })
                val arr = Transit.ms(o.optString("arrival").ifEmpty { o.optString("scheduledArrival") })
                val trip = o.optJSONArray("trips")?.optJSONObject(0)
                val line = Transit.decode(o.optString("polyline"), 7)
                if (dep <= 0 || arr <= dep || arr - dep > MAX_SEG_MS || line.size < 2 || trip == null) null
                else Seg(trip.optString("tripId"), trip.optString("displayName").take(8), Transit.colorOf(o.optString("mode"), o.optString("routeColor")), line, dep, arr, o.optBoolean("realTime"))
            }.getOrNull()
        }
    }.getOrNull()

    /** Where each vehicle is at [now] (ms), from the stretches in [segs]: see [LiveIndex.positions]. */
    fun positions(segs: List<Seg>, now: Long, lat: Double, lon: Double, max: Int = MAX_SHOWN): List<Vehicle> = LiveIndex(segs).positions(now, lat, lon, max)

    /** True when a vehicle that stands between two stretches of its trip is shown there: the gap is no longer than this. */
    internal fun dwells(gap: Long) = gap <= DWELL_MS

    /** The window of time asked for at [now]: the minute that follows and a little more. */
    fun window(now: Long) = now to now + WINDOW_MS
}

/**
 * The stretches of an answer, kept by trip and in order of time, so that each tick finds the stretch a vehicle is on by a binary search (the list is not scanned and
 * nothing is grouped or sorted again): made once when the answer comes, off the main thread.
 */
internal class LiveIndex(segs: List<Seg>) {
    private val trips: List<Array<Seg>> = segs.groupBy { it.trip }.values.map { g -> g.sortedBy { it.dep }.toTypedArray() }

    /**
     * Where each vehicle is at [now] (ms): on the line of its stretch at the share of the time gone, or at the stop it stands at between two stretches of its trip.
     * At most [max], those nearest ([lat], [lon]).
     */
    fun positions(now: Long, lat: Double, lon: Double, max: Int = Live.MAX_SHOWN): List<Vehicle> =
        trips.mapNotNull { sorted ->
            // The last stretch that began at or before now.
            var lo = 0
            var hi = sorted.size
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (sorted[mid].dep <= now) lo = mid + 1 else hi = mid }
            val a = sorted.getOrNull(lo - 1) ?: return@mapNotNull null
            if (now <= a.arr) moving(a, now)
            else sorted.getOrNull(lo)?.takeIf { Live.dwells(it.dep - a.arr) }?.let { a.points.last().let { p -> Vehicle(p.first, p.second, a.name, a.color, a.real, trip = a.trip) } }
        }.sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }.take(max)
}

/** The vehicle on [a] at [now]: its place, the way it goes (a little further along the line) and where it was one, two and three minutes ago. */
private fun moving(a: Seg, now: Long): Vehicle {
    val span = (a.arr - a.dep).toDouble()
    val f = (now - a.dep) / span
    val here = a.pointAt(f)
    val ahead = a.pointAt((f + 0.02).coerceAtMost(1.0))
    val back = a.pointAt((f - 0.02).coerceAtLeast(0.0))
    val bearing = if (ahead != here) Geo.bearing(here.first, here.second, ahead.first, ahead.second).toFloat() else if (back != here) Geo.bearing(back.first, back.second, here.first, here.second).toFloat() else Float.NaN
    val trail = (3 downTo 1).map { m -> a.pointAt(((now - m * 60_000L - a.dep) / span).coerceAtLeast(0.0)) }.distinct().filter { it != here }
    return Vehicle(here.first, here.second, a.name, a.color, a.real, bearing, trail, a.trip)
}

/** The layer of the vehicles: a box in the color of the line with its name, full when the times are live and empty (the edge only) when they come from the timetable. */
internal class VehicleLayer(private val density: Float) : Overlay() {
    @Volatile var vehicles: List<Vehicle> = emptyList()

    /** Where a vehicle was drawn when the last answer came, when, and how long it takes to get to the place that answer gives. */
    private class Leg(val lat: Double, val lon: Double, val since: Long, val span: Long)
    private val legs = HashMap<String, Leg>()

    /**
     * Where a vehicle is drawn: on the way from where it was to the place of the new answer, which is the place it will have one tick later ([Live.TICK_MS]), so it moves all the
     * time and not once every tick. A vehicle that an answer moves far (a revised delay) takes [Live.EASE_MS] instead.
     */
    internal fun at(v: Vehicle, now: Long): Pair<Double, Double> {
        val l = legs[v.trip] ?: return v.lat to v.lon
        val f = ((now - l.since) / l.span.toDouble()).coerceIn(0.0, 1.0)
        return l.lat + (v.lat - l.lat) * f to l.lon + (v.lon - l.lon) * f
    }

    /** The new places (main thread): each vehicle starts from where it is drawn now. */
    fun show(next: List<Vehicle>) {
        val now = android.os.SystemClock.uptimeMillis()
        val drawn = vehicles.filter { it.trip.isNotEmpty() }.associate { it.trip to at(it, now) }
        legs.clear()
        next.forEach { v ->
            val p = drawn[v.trip] ?: return@forEach
            if (v.trip.isEmpty()) return@forEach
            val far = Geo.distance(p.first, p.second, v.lat, v.lon) > Live.JUMP_METERS
            legs[v.trip] = Leg(p.first, p.second, now, if (far) Live.EASE_MS else Live.TICK_MS)
        }
        vehicles = next
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * density; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val point = Point()

    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * density; strokeCap = Paint.Cap.SQUARE }
    private val arrow = android.graphics.Path()
    private val trailPoint = Point()

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val pj = map.projection
        val h = 11 * density
        val now = android.os.SystemClock.uptimeMillis()
        vehicles.forEach { v ->
            val place = at(v, now)
            pj.toPixels(GeoPoint(place.first, place.second), point)
            if (point.x < -60 || point.y < -30 || point.x > canvas.width + 60 || point.y > canvas.height + 30) return@forEach
            val cx = point.x.toFloat()
            val cy = point.y.toFloat()
            // The trail: the places of the last minutes, a line that fades towards the oldest (MG82).
            var px = cx
            var py = cy
            v.trail.asReversed().forEachIndexed { k, g ->
                pj.toPixels(GeoPoint(g.first, g.second), trailPoint)
                trailPaint.color = v.color; trailPaint.alpha = 150 - 40 * k
                canvas.drawLine(px, py, trailPoint.x.toFloat(), trailPoint.y.toFloat(), trailPaint)
                px = trailPoint.x.toFloat(); py = trailPoint.y.toFloat()
            }
            // A square as wide as its name needs, never less than it is high (MG81).
            val w = maxOf(text.measureText(v.name) / 2 + 5 * density, h)
            val box = android.graphics.RectF(cx - w, cy - h, cx + w, cy + h)
            fill.color = if (v.real) v.color else android.graphics.Color.WHITE
            canvas.drawRect(box, fill)
            edge.color = v.color
            canvas.drawRect(box, edge)
            text.color = if (v.real) android.graphics.Color.WHITE else v.color
            canvas.drawText(v.name, cx, cy - (text.ascent() + text.descent()) / 2, text)
            // The arrowhead on the side it goes to, turned the way it goes.
            if (!v.bearing.isNaN()) {
                val rad = Math.toRadians(v.bearing.toDouble())
                val dx = Math.sin(rad).toFloat()
                val dy = -Math.cos(rad).toFloat()
                val reach = maxOf(w, h) + 2 * density
                val tipX = cx + dx * (reach + 7 * density)
                val tipY = cy + dy * (reach + 7 * density)
                val baseX = cx + dx * reach
                val baseY = cy + dy * reach
                arrow.reset()
                arrow.moveTo(tipX, tipY)
                arrow.lineTo(baseX - dy * 6 * density, baseY + dx * 6 * density)
                arrow.lineTo(baseX + dy * 6 * density, baseY - dx * 6 * density)
                arrow.close()
                fill.color = v.color
                canvas.drawPath(arrow, fill)
            }
        }
    }
}

/** What the layer says of itself: how many vehicles, and why not when there are none. [status] 0 shown, 1 zoom too low, 2 share of the day used, 3 not reached. */
internal class LiveState {
    var shown by mutableIntStateOf(0)
    var status by mutableIntStateOf(0)
    // Kept across the stops of the loop (a page over the map, the phone put down), so that coming back is not a new request before the minute is over.
    var segs = LiveIndex(emptyList())
    var asked = 0L
    var covered: DoubleArray? = null
}

/**
 * The loop of the layer while it is on, the map is in front and the screen is the map: the positions move four times a second (no request), and the service is asked
 * once a minute for the stretches in the box of the map (and a little sooner when the map has moved out of it), only from zoom 14 and within the day's share.
 */
@Composable
internal fun LiveVehicles(map: MapView, layer: VehicleLayer, state: LiveState, enabled: Boolean, servers: MapsServers, store: MapsStore) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(enabled, servers.transit) {
        layer.show(emptyList()); state.shown = 0; map.invalidate()
        if (!enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var inFlight = false
            // The vehicles are drawn once a frame, not once a tick: between two answers each one moves from where it was to where it will be.
            launch { while (true) { withFrameNanos { }; if (layer.vehicles.isNotEmpty()) map.invalidate() } }
            while (true) {
                val now = System.currentTimeMillis()
                val c = map.mapCenter
                if (map.zoomLevelDouble < Live.MIN_ZOOM || map.height == 0) { state.status = 1; layer.show(emptyList()); state.shown = 0 }
                else {
                    val b = map.boundingBox
                    val inside = state.covered?.let { b.latSouth >= it[0] && b.lonWest >= it[1] && b.latNorth <= it[2] && b.lonEast <= it[3] } == true
                    val due = state.asked == 0L || now - state.asked >= Live.REQUEST_MS || (!inside && now - state.asked >= Live.MOVED_MS)
                    if (due && state.status != 2 && !inFlight) {
                        if (!store.useLive()) state.status = 2
                        else {
                            state.asked = now
                            inFlight = true
                            val dLat = (b.latNorth - b.latSouth) * 0.25
                            val dLon = (b.lonEast - b.lonWest) * 0.25
                            val box = doubleArrayOf(b.latSouth - dLat, b.lonWest - dLon, b.latNorth + dLat, b.lonEast + dLon)
                            val (from, to) = Live.window(now)
                            val url = Transit.tripsUrl(servers.transit, box[0], box[1], box[2], box[3], from, to, map.zoomLevelDouble.toInt())
                            // The request goes on beside the loop: the vehicles keep moving while it is on its way (they used to wait for it, and stand still).
                            launch {
                                try {
                                    val parsed = netIo { Transit.trips(url, servers.transit, Transit.userAgent(context))?.let { Live.parse(it) }?.let { LiveIndex(it) } }
                                    if (parsed == null) state.status = 3 else { state.segs = parsed; state.covered = box; state.status = 0 }
                                } finally {
                                    inFlight = false
                                }
                            }
                        }
                    }
                    // Worked out off the main thread (some thousands of trips, four times a second), drawn here.
                    val index = state.segs
                    val marks = withContext(Dispatchers.Default) { index.positions(System.currentTimeMillis() + Live.TICK_MS, c.latitude, c.longitude) }
                    layer.show(marks)
                    if (state.shown != marks.size) state.shown = marks.size
                }
                map.invalidate()
                delay(Live.TICK_MS)
            }
        }
    }
}

/** The line over the map while the layer is on: how many vehicles, the two kinds of box, and where the data come from (a touch opens the list of sources). */
@Composable
internal fun LiveBadge(state: LiveState, onSources: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = 8.dp, end = 72.dp)) {
        Column(Modifier.onMap().metroPress(onClick = onSources).padding(horizontal = 10.dp, vertical = 6.dp).testTag("maps:live:badge")) {
            MetroText(
                stringResource(when (state.status) { 1 -> R.string.mp11_live_zoom; 2 -> R.string.mp11_live_cap; 3 -> R.string.mp11_live_failed; else -> if (state.shown == 0) R.string.mp11_live_none else R.string.mp11_live_n }, state.shown),
                size = 15.sp, maxLines = 6,
            )
            if (state.status == 0 && state.shown > 0) PageNote(stringResource(R.string.mp11_live_key))
            PageNote(stringResource(R.string.mp5_credit))
        }
    }
}
