package com.metrowin.launcher.maps

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What is asked of a route besides the places, as flags kept in one number: no highways, no tolls, no ferries, no unpaved roads, cycle paths, no steps, the
 * shortest. The public server knows only the first two (and the choice among its alternatives); the rest needs a server of your own.
 */
class RouteOptions(val bits: Int = 0) {
    fun has(flag: Int) = bits and flag != 0

    fun with(flag: Int, on: Boolean) = RouteOptions(if (on) bits or flag else bits and flag.inv())

    /** What the server in use can do: on the public one the flags that need a server of your own are off. */
    fun usable(servers: MapsServers) = if (servers.route == MapsServers.DEFAULT_ROUTE) RouteOptions(bits and (HIGHWAYS or TOLLS or SHORT)) else this

    /** The classes the server is asked to leave out, with commas, or empty. Highways and tolls count for a car only. */
    fun exclude(travel: Travel): String = listOfNotNull(
        "motorway".takeIf { travel == Travel.Car && has(HIGHWAYS) }, "toll".takeIf { travel == Travel.Car && has(TOLLS) },
        "ferry".takeIf { has(FERRY) }, "unpaved".takeIf { has(UNPAVED) },
    ).joinToString(",")

    /** The profile of a server of your own: the usual one, or the one for cycle paths or for no steps. */
    fun profile(travel: Travel) = when {
        travel == Travel.Bike && has(PATHS) -> PROFILE_PATHS
        travel == Travel.Foot && has(STEP_FREE) -> PROFILE_STEP_FREE
        else -> travel.profile
    }

    companion object {
        const val HIGHWAYS = 1
        const val TOLLS = 2
        const val FERRY = 4
        const val UNPAVED = 8
        const val PATHS = 16
        const val STEP_FREE = 32
        const val SHORT = 64
        const val PROFILE_PATHS = "cycling-paths"
        const val PROFILE_STEP_FREE = "walking-stepfree"

        /** What a server of your own must have for [flag], as it is told to the user; null for the flags every server has. */
        fun needs(flag: Int): String? = when (flag) {
            FERRY -> "exclude=ferry"
            UNPAVED -> "exclude=unpaved"
            PATHS -> "profile $PROFILE_PATHS"
            STEP_FREE -> "profile $PROFILE_STEP_FREE"
            else -> null
        }
    }
}

/** The numbers behind the times, the calories and the fuel: weight (kg), walking and cycling speeds (km/h), extra time by car (%), consumption (l/100 km) and price of a liter. */
data class RouteTuning(
    val weightKg: Int = 70, val walkKmh: Int = 5, val bikeKmh: Int = 15, val marginPct: Int = 0, val litersPer100: Double = 0.0, val price: Double = 0.0,
)

/** A route made again with one tap: the way, where it started (null is the position of the phone) and the stops, the last being the end. */
class RecentRoute(val travel: Travel, val start: Place?, val stops: List<Place>) {
    fun same(other: RecentRoute) =
        travel == other.travel && stops.size == other.stops.size && stops.indices.all { stops[it].same(other.stops[it]) } &&
            (start == null && other.start == null || start != null && other.start != null && start.same(other.start))
}

/** The arithmetic of planning and of the instructions (T1 to T45), all pure. */
object Trip {
    /** The server thinks of 5 km/h on foot and 15 km/h by bike. */
    private const val SERVER_WALK = 5.0
    private const val SERVER_BIKE = 15.0
    const val MERGE_METERS = 60.0
    const val SNAP_NOTE_METERS = 25.0

    /** The time of a route at your own pace on foot and by bike, and with the extra time by car (the server does not know the traffic). */
    fun seconds(route: Route, travel: Travel, t: RouteTuning): Double = when (travel) {
        Travel.Foot -> route.seconds * SERVER_WALK / t.walkKmh
        Travel.Bike -> route.seconds * SERVER_BIKE / t.bikeKmh
        Travel.Car -> route.seconds * (1 + t.marginPct / 100.0)
    }

    /** The time of a line that has none (a file): its length at your pace on foot and by bike, 50 km/h by car, with the extra time. */
    fun estimate(meters: Double, travel: Travel, t: RouteTuning): Double = when (travel) {
        Travel.Foot -> meters / (t.walkKmh / 3.6)
        Travel.Bike -> meters / (t.bikeKmh / 3.6)
        Travel.Car -> meters / (50 / 3.6) * (1 + t.marginPct / 100.0)
    }

    fun timed(route: Route, travel: Travel, t: RouteTuning) = Route(route.points, route.meters, seconds(route, travel, t), route.steps, route.snaps, route.fromFile, route.walkFrom)

    /** The route to show first: the first the server gives (the fastest), or the shortest of those it gives. */
    fun pick(routes: List<Route>, short: Boolean): Int = if (short) routes.indices.minByOrNull { routes[it].meters } ?: 0 else 0

    /** Kilocalories of the time spent: a walking pace of 5 km/h is 3.5 METs and a cycling pace of 15 km/h is about 6.75, both growing with the speed. Null by car. */
    fun kcal(travel: Travel, seconds: Double, t: RouteTuning): Int? {
        val met = when (travel) { Travel.Foot -> 0.7 * t.walkKmh; Travel.Bike -> 0.45 * t.bikeKmh; Travel.Car -> return null }
        return (met * t.weightKg * seconds / 3600).roundToInt()
    }

    fun liters(meters: Double, t: RouteTuning) = meters / 1000 * t.litersPer100 / 100

    /** Grams of CO2 for the same trip by car (from the consumption when it is given, else 120 g/km), by public transport (about 60 g/km), bike and foot (none). */
    fun co2Car(meters: Double, t: RouteTuning) = if (t.litersPer100 > 0) liters(meters, t) * 2310 else meters / 1000 * 120

    fun co2Transit(meters: Double) = meters / 1000 * 60

    fun gramsText(grams: Double, locale: Locale = Locale.getDefault()) = if (grams < 1000) String.format(locale, "%d g", grams.roundToInt()) else String.format(locale, "%.1f kg", grams / 1000)

    /** Meters from the first to the last point, in a straight line, or null when a point is missing. */
    fun crow(from: Place?, to: Place?): Double? = if (from == null || to == null) null else Geo.distance(from.lat, from.lon, to.lat, to.lon)

    // --- on the line

    /** The index of the point of the line nearest to the place, looking from [from] on (so that a line that comes back is read in order). */
    fun nearestIndex(line: List<Pair<Double, Double>>, lat: Double, lon: Double, from: Int = 0): Int =
        if (line.isEmpty()) 0 else (from.coerceIn(0, line.lastIndex) until line.size).minByOrNull { Geo.distance(lat, lon, line[it].first, line[it].second) } ?: 0

    /**
     * The leg of the route a point of the line belongs to: [starts] are the start and the stops but the last (where each leg begins), [grab] is the index of the
     * point of the line that was picked up. A new stop dropped there goes in the list of stops at the index this returns.
     */
    fun legOf(line: List<Pair<Double, Double>>, starts: List<Pair<Double, Double>>, grab: Int): Int {
        var from = 0
        var leg = 0
        starts.forEachIndexed { k, a ->
            from = nearestIndex(line, a.first, a.second, from)
            if (from <= grab) leg = k
        }
        return leg
    }

    /** The point of the line at [fraction] (0 to 1) of its length. */
    fun pointAt(line: List<Pair<Double, Double>>, fraction: Double): Pair<Double, Double> {
        if (line.size < 2) return line.first()
        val seg = DoubleArray(line.size - 1) { Geo.distance(line[it].first, line[it].second, line[it + 1].first, line[it + 1].second) }
        val total = seg.sum()
        if (total == 0.0) return line.first()
        var left = total * fraction.coerceIn(0.0, 1.0)
        for (i in seg.indices) {
            if (left <= seg[i] || i == seg.lastIndex) {
                val t = if (seg[i] == 0.0) 0.0 else (left / seg[i]).coerceIn(0.0, 1.0)
                return line[i].first + (line[i + 1].first - line[i].first) * t to line[i].second + (line[i + 1].second - line[i].second) * t
            }
            left -= seg[i]
        }
        return line.last()
    }

    /** The steepest slope in percent between two heights taken at equal distances along [meters]; the heights are few, so a short steep bit is smoothed out. */
    fun maxSlope(heights: List<Double>, meters: Double): Int {
        if (heights.size < 2 || meters <= 0) return 0
        val step = meters / (heights.size - 1)
        return (1 until heights.size).maxOf { abs(heights[it] - heights[it - 1]) / step * 100 }.roundToInt()
    }

    /** 0 gentle (under 3%), 1 medium (under 7%), 2 steep, for the color of the line. */
    fun slopeClass(percent: Double): Int = abs(percent).let { if (it < 3) 0 else if (it < 7) 1 else 2 }

    /** The class of each of the [heights].size - 1 pieces of a line cut at equal distances. */
    fun slopeClasses(heights: List<Double>, meters: Double): List<Int> {
        if (heights.size < 2 || meters <= 0) return emptyList()
        val step = meters / (heights.size - 1)
        return List(heights.size - 1) { slopeClass((heights[it + 1] - heights[it]) / step * 100) }
    }

    /** The point [meters] away from ([lat], [lon]) toward [bearing] degrees. */
    fun move(lat: Double, lon: Double, bearing: Double, meters: Double): Pair<Double, Double> {
        val d = meters / 6_371_000.0
        val b = bearing * PI / 180
        val la = lat * PI / 180
        val lo = lon * PI / 180
        val la2 = asin(sin(la) * cos(d) + cos(la) * sin(d) * cos(b))
        val lo2 = lo + atan2(sin(b) * sin(d) * cos(la), cos(d) - sin(la) * sin(la2))
        return la2 * 180 / PI to ((lo2 * 180 / PI + 540) % 360) - 180
    }

    /**
     * The two points that, with the start twice (the last stop is where it began), make a loop of about [meters]: a triangle on a circle that goes through the
     * start. Roads are about 1.3 times longer than the straight sides, so the circle is small. [turn] changes the direction, so that the next try goes elsewhere.
     */
    fun loop(lat: Double, lon: Double, meters: Double, turn: Int): List<Pair<Double, Double>> {
        val r = meters / 6.75
        val heading = (turn * 70.0 + 20.0) % 360
        val centre = move(lat, lon, heading, r)
        return listOf(heading + 180 + 120, heading + 180 - 120).map { move(centre.first, centre.second, it, r) }
    }

    // --- what to say about a route

    /** The points the server moved to reach a road by [SNAP_NOTE_METERS] or more: the index (0 start, last end) and the meters. */
    fun snapNotes(snaps: List<Double>): List<Pair<Int, Int>> = snaps.mapIndexedNotNull { i, d -> if (d >= SNAP_NOTE_METERS) i to d.roundToInt() else null }

    /** The road the route follows longest: the name that adds up to most meters. */
    fun mainRoad(steps: List<Step>): String? = steps.filter { it.name.isNotBlank() }.groupBy { it.name }.maxByOrNull { e -> e.value.sumOf { it.meters } }?.key

    /** The flags of every stretch added together: what the route goes through. */
    fun notices(route: Route): Int = route.steps.fold(0) { a, s -> a or s.flags }

    /** The turns of a route: every instruction but the start and the arrival. */
    fun turns(route: Route) = route.steps.count { it.type != "depart" && it.type != "arrive" }

    /** How far from the start each instruction is, in meters. */
    fun cumulative(steps: List<Step>): List<Double> {
        var sum = 0.0
        return steps.map { s -> sum.also { sum += s.meters } }
    }

    /** An instruction (or two joined) as a row of the list: [index] is the step, [then] the next one when it follows so closely that both are told together. */
    class Row(val index: Int, val step: Step, val then: Step?, val at: Double)

    /** The instructions as rows: a turn that follows another by less than [MERGE_METERS] is joined to it ("then in 50 m, turn right"). */
    fun rows(steps: List<Step>): List<Row> {
        val at = cumulative(steps)
        val out = ArrayList<Row>()
        var i = 0
        while (i < steps.size) {
            val s = steps[i]
            val next = steps.getOrNull(i + 1)
            val join = next != null && s.type != "arrive" && next.type != "arrive" && s.meters > 0 && s.meters < MERGE_METERS
            out.add(Row(i, s, next.takeIf { join }, at[i]))
            i += if (join) 2 else 1
        }
        return out
    }

    /** The turn of an instruction in degrees (0 ahead, 90 right, -90 left, 180 back), or null when it is a start, an arrival or a roundabout. */
    fun angle(s: Step): Float? = when {
        s.type == "depart" || s.type == "arrive" || s.roundabout -> null
        else -> when (s.modifier) {
            "left" -> -90f
            "right" -> 90f
            "slight left" -> -45f
            "slight right" -> 45f
            "sharp left" -> -135f
            "sharp right" -> 135f
            "uturn" -> 180f
            else -> 0f
        }
    }

    /** The instructions of a line that has none (a file of a route with no words): a turn wherever it bends by 30 degrees or more, points kept 25 m apart. */
    fun stepsFromLine(line: List<Pair<Double, Double>>): List<Step> {
        if (line.size < 2) return emptyList()
        val pts = ArrayList<Pair<Double, Double>>().apply {
            add(line.first())
            for (p in line) if (Geo.distance(last().first, last().second, p.first, p.second) >= 25.0) add(p)
            if (Geo.distance(last().first, last().second, line.last().first, line.last().second) > 0.0) add(line.last())
        }
        if (pts.size < 2) return emptyList()
        // The change of direction at each inner point, right positive; neighbors that bend the same way are one turn.
        val bend = DoubleArray(pts.size)
        for (i in 1 until pts.size - 1) {
            val a = Geo.bearing(pts[i - 1].first, pts[i - 1].second, pts[i].first, pts[i].second)
            val b = Geo.bearing(pts[i].first, pts[i].second, pts[i + 1].first, pts[i + 1].second)
            bend[i] = ((b - a + 540) % 360) - 180
        }
        val at = ArrayList<Int>()
        val modifier = ArrayList<String>()
        var i = 1
        while (i < pts.size - 1) {
            if (abs(bend[i]) < 30) { i++; continue }
            var sum = 0.0
            var peak = i
            var j = i
            while (j < pts.size - 1 && abs(bend[j]) >= 30 && bend[j] * bend[i] > 0) { sum += bend[j]; if (abs(bend[j]) > abs(bend[peak])) peak = j; j++ }
            at.add(peak)
            val side = if (sum < 0) "left" else "right"
            modifier.add(
                when {
                    abs(sum) > 160 -> "uturn"
                    abs(sum) > 120 -> "sharp $side"
                    abs(sum) < 60 -> "slight $side"
                    else -> side
                },
            )
            i = j
        }
        val meters = DoubleArray(pts.size) { if (it == 0) 0.0 else Geo.distance(pts[it - 1].first, pts[it - 1].second, pts[it].first, pts[it].second) }
        fun along(from: Int, to: Int) = (from + 1..to).sumOf { meters[it] }
        val out = ArrayList<Step>()
        val marks = listOf(0) + at + (pts.size - 1)
        marks.forEachIndexed { k, p ->
            val type = if (k == 0) "depart" else if (k == marks.lastIndex) "arrive" else "turn"
            val mod = if (type == "turn") modifier[k - 1] else ""
            out.add(Step(type, mod, "", if (k == marks.lastIndex) 0.0 else along(p, marks[k + 1]), pts[p].first, pts[p].second))
        }
        return out
    }

    // --- names, text

    /** "From → To" with a capital first letter, or [fallback] when there is no end. */
    fun autoName(from: String, to: String?, fallback: String): String =
        if (to.isNullOrBlank()) fallback else (from.replaceFirstChar { it.uppercase() } + " → " + to)

    fun itineraryText(title: String, summary: String, lines: List<String>): String =
        (listOf(title, summary, "") + lines.mapIndexed { i, l -> "${i + 1}. $l" }).joinToString("\n")

    private fun html(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The itinerary as a page for the print service of Android: no script, no address to load. */
    fun itineraryHtml(title: String, summary: String, lines: List<String>): String = buildString {
        append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><style>body{font-family:sans-serif;margin:24px}li{margin:8px 0}p.s{color:#555}</style></head><body>")
        append("<h1>${html(title)}</h1><p class=\"s\">${html(summary)}</p><ol>")
        lines.forEach { append("<li>${html(it)}</li>") }
        append("</ol><p class=\"s\">© OpenStreetMap contributors</p></body></html>")
    }
}
