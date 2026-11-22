package com.metrowin.launcher.maps

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the route does besides a line from A to B (#11 to #20): the order of the stops, the walk from a car park, the colors of the line, the cost, the stops on the way, the trip kept. All pure. */
object Journey {
    const val MAX_STOPS = 10

    private fun d(a: Place, b: Place) = Geo.distance(a.lat, a.lon, b.lat, b.lon)

    private fun length(path: List<Place>) = (1 until path.size).sumOf { d(path[it - 1], path[it]) }

    /**
     * The stops in the order that makes the shortest way in a straight line (#11): from [origin] (the first stop when it is null) through all of them, the
     * last one staying the end. Nearest neighbor first, then 2-opt until no swap of a stretch helps: O(n^2) for each round, ten stops at most. Fewer than three
     * stops, or more than [MAX_STOPS], come back as they are.
     */
    fun shortest(origin: Place?, stops: List<Place>): List<Place> {
        if (stops.size < 3 || stops.size > MAX_STOPS) return stops
        val start = origin ?: stops.first()
        val left = (if (origin == null) stops.drop(1) else stops).dropLast(1).toMutableList()
        val path = ArrayList<Place>().apply { add(start) }
        while (left.isNotEmpty()) path.add(left.minByOrNull { d(path.last(), it) }!!.also { left.remove(it) })
        path.add(stops.last())
        var better = true
        while (better) {
            better = false
            for (i in 1 until path.size - 2) for (j in i + 1 until path.size - 1) {
                if (d(path[i - 1], path[j]) + d(path[i], path[j + 1]) < d(path[i - 1], path[i]) + d(path[j], path[j + 1]) - 1e-6) {
                    path.subList(i, j + 1).reverse()
                    better = true
                }
            }
        }
        return if (origin == null) path else path.drop(1)
    }

    /** The straight-line meters from [origin] (or the first stop) through the stops in this order. */
    fun straight(origin: Place?, stops: List<Place>) = length(listOfNotNull(origin) + stops)

    /**
     * One route in two stretches (#12): by car to the parking, then on foot to the end. The line is the two joined, the instructions are the car's, "park" and the
     * foot's; [Route.walkFrom] says where the walk begins, and the time is each stretch at your own pace.
     */
    fun parkAndWalk(car: Route, foot: Route, parking: Place, tune: RouteTuning): Route {
        val carSteps = car.steps.dropLastWhile { it.type == "arrive" }
        val walk = foot.steps
        val park = Step("park", "", parking.name, walk.firstOrNull()?.meters ?: 0.0, parking.lat, parking.lon)
        return Route(
            car.points + foot.points.drop(1), car.meters + foot.meters, Trip.seconds(car, Travel.Car, tune) + Trip.seconds(foot, Travel.Foot, tune),
            if (walk.isEmpty()) emptyList() else carSteps + park + walk.drop(1), car.snaps, false, car.points.size - 1,
        )
    }

    /** The point at 60% of the straight way from the start to the end: where a Park and Ride station is looked for, on the way and not at the arrival. */
    fun stationSpot(from: Place, to: Place): Pair<Double, Double> = from.lat + (to.lat - from.lat) * 0.6 to from.lon + (to.lon - from.lon) * 0.6

    /** The box (west, south, east, north) of [meters] around a point. */
    fun box(lat: Double, lon: Double, meters: Double): DoubleArray {
        val dLat = meters / 111_000.0
        val dLon = dLat / maxOf(0.2, Math.cos(Math.toRadians(lat)))
        return doubleArrayOf(lon - dLon, lat - dLat, lon + dLon, lat + dLat)
    }

    // --- colors of the line

    /** A stretch of the line, from point [from] to point [to], with what the server says it is ([Step.MOTORWAY] and so on added). */
    class Span(val from: Int, val to: Int, val flags: Int)

    /** The line cut at the instructions (#15): each instruction's flags hold up to the next one. Neighbors with the same flags are one. */
    fun spans(route: Route): List<Span> {
        val pts = route.points
        if (pts.size < 2 || route.steps.isEmpty()) return emptyList()
        var from = 0
        val at = route.steps.map { s -> Trip.nearestIndex(pts, s.lat, s.lon, from).also { from = it } }
        val out = ArrayList<Span>()
        route.steps.forEachIndexed { k, s ->
            val a = at[k]
            val b = if (k == route.steps.lastIndex) pts.lastIndex else at[k + 1]
            if (b <= a) return@forEachIndexed
            val last = out.lastOrNull()
            if (last != null && last.flags == s.flags && last.to == a) out[out.lastIndex] = Span(last.from, b, s.flags) else out.add(Span(a, b, s.flags))
        }
        return out
    }

    /** The colors of the kinds of road: ferry, toll road, motorway (what a toll motorway is shows as toll). 0 is the usual road. */
    fun roadKind(flags: Int) = when {
        flags and Step.FERRY != 0 -> 3
        flags and Step.TOLL != 0 -> 2
        flags and Step.MOTORWAY != 0 -> 1
        else -> 0
    }

    /** For each piece of a line cut at equal distances: 1 climbing more than [limit] percent, -1 going down more than that, 0 otherwise (#14). */
    fun tilt(heights: List<Double>, meters: Double, limit: Double = 6.0): List<Int> {
        if (heights.size < 2 || meters <= 0) return emptyList()
        val step = meters / (heights.size - 1)
        return List(heights.size - 1) { val p = (heights[it + 1] - heights[it]) / step * 100; if (p > limit) 1 else if (p < -limit) -1 else 0 }
    }

    // --- cost

    /** What the user writes as an amount: a number with a point or a comma, 0 or more, or null. */
    fun amount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100_000.0 }

    /** Fuel (from the consumption and the price in the numbers of the route) and the tolls the user declares; null when there is nothing to add up. */
    fun carCost(meters: Double, t: RouteTuning, toll: Double): Double? {
        val fuel = if (t.litersPer100 > 0 && t.price > 0) Trip.liters(meters, t) * t.price else 0.0
        return (fuel + toll).takeIf { it > 0 }
    }

    /** One ticket for each agency of the trip, at the amount the user wrote for it (an agency with none counts nothing). */
    fun tickets(agencies: List<String>, fares: Map<String, Double>): Double = agencies.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sumOf { fares[it] ?: 0.0 }

    // --- stops on the way

    /** The points of a line every [everyMeters] (the first at that distance, none past the end), [max] at most: where to look for a stop (#19). */
    fun waypoints(line: List<Pair<Double, Double>>, totalMeters: Double, everyMeters: Double, max: Int = 5): List<Pair<Int, Pair<Double, Double>>> {
        if (line.size < 2 || everyMeters <= 0) return emptyList()
        return (1..max).map { it * everyMeters }.takeWhile { it < totalMeters }.map { m -> m.toInt() to Trip.pointAt(line, m / totalMeters) }
    }

    /** When you arrive if you leave [delayMin] minutes after [nowMs] and the trip takes [seconds] (#17). */
    fun arrival(nowMs: Long, delayMin: Int, seconds: Double) = nowMs + delayMin * 60_000L + (seconds * 1000).toLong()
}

/** A trip kept (#20): the places, the stops, the route as it was drawn, the part of the map in view and the note. */
class SavedTrip(
    val name: String, val note: String, val at: Long, val travel: Travel, val start: Place?, val stops: List<Place>, val route: Route?,
    val lat: Double, val lon: Double, val zoom: Double,
)

/** The trips are files of their own (one JSON each) in a private folder: the routes saved in the list of Go keep the line only. */
object Trips {
    fun encode(t: SavedTrip): String = JSONObject().put("v", 1).put("n", t.name).put("no", t.note).put("at", t.at).put("t", t.travel.name)
        .put("s", JSONArray(MapsStore.encode(listOfNotNull(t.start)))).put("p", JSONArray(MapsStore.encode(t.stops)))
        .put("view", JSONArray().put(t.lat).put(t.lon).put(t.zoom))
        .apply { t.route?.let { put("r", JSONArray(MapsStore.encodeRoutes(listOf(SavedRoute(t.name, t.travel, it, t.at))))) } }.toString()

    fun decode(json: String): SavedTrip? = runCatching {
        val o = JSONObject(json)
        val travel = Travel.entries.firstOrNull { it.name == o.optString("t") } ?: Travel.Car
        val view = o.getJSONArray("view")
        SavedTrip(
            o.getString("n"), o.optString("no"), o.optLong("at"), travel, MapsStore.decode(o.optJSONArray("s")?.toString()).firstOrNull(), MapsStore.decode(o.getJSONArray("p").toString()),
            o.optJSONArray("r")?.let { MapsStore.decodeRoutes(it.toString()).firstOrNull()?.route }, view.getDouble(0), view.getDouble(1), view.getDouble(2),
        )
    }.getOrNull()

    private const val KEEP = 50

    fun file(dir: File, at: Long) = File(dir, "trip_$at.json")

    fun save(dir: File, trip: SavedTrip): Boolean = runCatching {
        dir.mkdirs()
        // Written beside and renamed (MT38): a trip is whole or it is the one before.
        check(AtomicText.write(file(dir, trip.at), encode(trip)))
        // The oldest go when there are many.
        dir.listFiles { f -> f.name.startsWith("trip_") }?.sortedByDescending { it.name.removePrefix("trip_").removeSuffix(".json").toLongOrNull() ?: 0L }?.drop(KEEP)?.forEach { it.delete() }
        true
    }.getOrDefault(false)

    /** The trips of the folder, the newest first; a file that cannot be read is skipped. */
    fun list(dir: File): List<SavedTrip> = (dir.listFiles { f -> f.name.startsWith("trip_") && f.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { f -> runCatching { decode(f.readText()) }.getOrNull() }.sortedByDescending { it.at }

    fun delete(dir: File, at: Long) = file(dir, at).delete()
}
