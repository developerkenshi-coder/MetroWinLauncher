package com.metrowin.launcher.maps

import android.location.Location
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where the drive is: the step passed last, and what the voice has already said about the step ahead. */
internal class Nav {
    var index = 0
    var far = -1
    var near = -1
    /** The "recalculating" was said for this time off the road; it is said again only after the road was found again. */
    var offSaid = false
    var over = false
}

/** What the drive needs from the phone's numbers (T46 to T75), all pure: a test feeds it positions and speeds. */
internal object NavMath {
    private const val EARTH = 6_371_000.0

    /**
     * The drive is over: the last step is reached or the end is within [radius], but only once half of the route is behind (or the route is short): a loop, where the end is
     * the start, would otherwise arrive at the first fix.
     */
    fun arrived(total: Double, remaining: Double, atLastStep: Boolean, distToEnd: Double, radius: Double): Boolean =
        (remaining <= total * 0.5 || total < 4 * radius) && (atLastStep || distToEnd < radius)

    /** A point of the route that the position was put on, the segment it is in, how far along the route that is, and how far the position was from it. */
    class Snap(val lat: Double, val lon: Double, val index: Int, val along: Double, val distance: Double)

    /** The map closer at a turn and wider on a fast straight: the zoom for [speedMs] and the meters to the next turn. */
    fun zoomFor(speedMs: Double, toTurn: Double, travel: Travel): Double {
        val kmh = speedMs * 3.6
        val base = when (travel) {
            Travel.Foot -> 18.0
            Travel.Bike -> 17.5
            Travel.Car -> if (kmh < 30) 17.5 else if (kmh < 60) 16.5 else if (kmh < 90) 15.5 else 14.5
        }
        return if (toTurn < 150) min(18.5, base + 1.0) else base
    }

    /** How far from the road a position may be before the road is called left: 30 m on foot, 40 by bike, 60 by car, more when the GPS says it is unsure. */
    fun tolerance(travel: Travel, accuracy: Float): Double {
        val base = when (travel) { Travel.Foot -> 30.0; Travel.Bike -> 40.0; Travel.Car -> Navigation.OFF_ROUTE_METERS }
        return max(base, if (accuracy > 0f) accuracy * 1.5 else 0.0).coerceAtMost(150.0)
    }

    /** Meters from the turn at which the near call is made and at which the far one is, for [speedMs]: the faster, the sooner (about 6 s and 25 s). */
    fun lead(speedMs: Double): Pair<Double, Double> = max(45.0, speedMs * 6).coerceAtMost(300.0) to max(300.0, speedMs * 25).coerceAtMost(1500.0)

    /** What to say about the step ahead at [meters] from it: 0 nothing, 1 the far call ("in 500 m, ..."), 2 the near call; each is made once for the step. */
    fun due(n: Nav, step: Int, meters: Double, speedMs: Double): Int {
        val (near, far) = lead(speedMs)
        return when {
            meters <= near && n.near != step -> { n.near = step; n.far = step; 2 }
            meters <= far && meters > near && n.far != step -> { n.far = step; 1 }
            else -> 0
        }
    }

    /** A distance as it is said aloud: 10 m steps under 200, 50 m steps under a kilometer, 100 m steps above. */
    fun spoken(meters: Double): Double = when {
        meters < 200 -> (meters / 10).roundToInt() * 10.0
        meters < 1000 -> (meters / 50).roundToInt() * 50.0
        else -> (meters / 100).roundToInt() * 100.0
    }.coerceAtLeast(10.0)

    fun cumulative(points: List<Pair<Double, Double>>): DoubleArray {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) out[i] = out[i - 1] + Geo.distance(points[i - 1].first, points[i - 1].second, points[i].first, points[i].second)
        return out
    }

    /**
     * The point of the line nearest to the position, looking [window] points on from [from] (so that a road that comes back is read in order), or null when
     * the line has no segment. Flat arithmetic on each segment, good for the few hundred meters that matter.
     */
    fun snap(points: List<Pair<Double, Double>>, lat: Double, lon: Double, from: Int = 0, window: Int = 300): Snap? {
        if (points.size < 2) return null
        val k = cos(Math.toRadians(lat))
        // From the longitude of the position, so a route that crosses ±180° is read right.
        fun x(l: Double) = Math.toRadians(Geo.lonDelta(lon, l)) * k * EARTH
        fun y(lat: Double) = Math.toRadians(lat) * EARTH
        val px = 0.0
        val py = y(lat)
        val start = from.coerceIn(0, points.size - 2)
        var best: Snap? = null
        for (i in start..min(points.size - 2, start + window)) {
            val a = points[i]
            val b = points[i + 1]
            val ax = x(a.second); val ay = y(a.first)
            val dx = x(b.second) - ax; val dy = y(b.first) - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(px - (ax + t * dx), py - (ay + t * dy))
            if (best == null || d < best.distance) best = Snap(a.first + (b.first - a.first) * t, Geo.wrapLon(a.second + Geo.lonDelta(a.second, b.second) * t), i, t * Geo.distance(a.first, a.second, b.first, b.second), d)
        }
        return best
    }

    /**
     * As [snap], but each segment is judged like a guess of probability (MT59): how far the position is from it (in the accuracy of the fix, at least 10 m) and, when the phone
     * moves and its heading is trusted, how far the segment points from where the phone goes. So a return leg of the route that lies 20 m from the outward one is not taken for it.
     * Segments that begin further along than [reach] meters are not looked at (nothing goes that far in so little time). Shortcut: it looks at the line of the route only, not at
     * the other roads (there is no map of them on the phone), so two roads that are not in the route stay one; upgrade if the tiles ever carry a road network.
     */
    fun match(points: List<Pair<Double, Double>>, cum: DoubleArray, lat: Double, lon: Double, from: Int, accuracy: Float, heading: Double?, reach: Double = Double.MAX_VALUE, window: Int = 300): Snap? {
        if (points.size < 2) return null
        val k = cos(Math.toRadians(lat))
        // From the longitude of the position, so a route that crosses ±180° is read right.
        fun x(l: Double) = Math.toRadians(Geo.lonDelta(lon, l)) * k * EARTH
        fun y(lat: Double) = Math.toRadians(lat) * EARTH
        val px = 0.0
        val py = y(lat)
        val sigma = max(10.0, accuracy.toDouble())
        val start = from.coerceIn(0, points.size - 2)
        var best: Snap? = null
        var bestCost = Double.MAX_VALUE
        for (i in start..min(points.size - 2, start + window)) {
            if (i > start && cum[i] > reach) break
            val a = points[i]
            val b = points[i + 1]
            val ax = x(a.second); val ay = y(a.first)
            val dx = x(b.second) - ax; val dy = y(b.first) - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(px - (ax + t * dx), py - (ay + t * dy))
            var cost = 0.5 * (d / sigma) * (d / sigma)
            if (heading != null && len2 > 9.0) {
                val turn = com.metrowin.launcher.maps.Gps.angle(heading, (Math.toDegrees(atan2(dx, dy)) + 360) % 360) / 40.0
                cost += 0.5 * turn * turn
            }
            if (cost < bestCost) { bestCost = cost; best = Snap(a.first + (b.first - a.first) * t, Geo.wrapLon(a.second + Geo.lonDelta(a.second, b.second) * t), i, t * Geo.distance(a.first, a.second, b.first, b.second), d) }
        }
        return best
    }

    /** The count of fixes in a row that are off the road (MT60): a fix on the road clears it, a fix with a very wide circle (100 m or more) says nothing either way. */
    fun countOff(off: Int, onRoad: Boolean, hasAccuracy: Boolean, accuracy: Float): Int = if (onRoad) 0 else if (!hasAccuracy || accuracy < 100f) off + 1 else off

    /** How many fixes in a row off the road make the road "left": one wide curve, or one bad reading, is not enough. */
    const val OFF_FIXES = 3

    /**
     * The route to take after the road was left (MT70, MT71, MT72): of the alternatives, those that pass near a road the user said is closed are set aside (all of them, when none is
     * free), and the others are judged by time (or length, for the shortest) plus a penalty for what looks like a U-turn: a step that is one, or a start that points backwards
     * (more than 120 degrees from [heading]). The server of the public service cannot be told either; the bearing in its request is what keeps it from starting backwards.
     */
    fun pickReroute(routes: List<Route>, heading: Double?, closed: List<Pair<Double, Double>>, short: Boolean): Route? {
        val free = routes.filter { !ClosedRoads.touches(it, closed) }
        return free.ifEmpty { routes }.minByOrNull { r ->
            val unit = if (short) r.meters / r.seconds.coerceAtLeast(1.0) else 1.0
            (if (short) r.meters else r.seconds) + uturnSeconds(r, heading) * unit
        }
    }

    /** What a route costs for the turns that go back, in seconds: 45 for each U-turn in the first six steps, 60 for a start that points the way you came from. */
    fun uturnSeconds(route: Route, heading: Double?): Double {
        val turns = route.steps.take(6).count { it.modifier == "uturn" } * 45.0
        val backwards = heading != null && route.points.size > 1 && com.metrowin.launcher.maps.Gps.angle(heading, along(route.points, 15.0).third.toDouble()) > 120.0
        return turns + if (backwards) 60.0 else 0.0
    }

    /** How far along the route each step begins, in meters of the line (the lengths of the steps, scaled so that they end where the line does). */
    fun stepStarts(steps: List<Step>, lineMeters: Double): DoubleArray {
        val sum = steps.sumOf { it.meters }
        val scale = if (sum > 0) lineMeters / sum else 1.0
        var at = 0.0
        return DoubleArray(steps.size) { i -> at.also { at += steps[i].meters * scale } }
    }

    /** The last step whose maneuver has been passed by [along] meters of the line (a fast car may skip over the 30 m circle of a maneuver between two readings). */
    fun advanceAlong(starts: DoubleArray, index: Int, along: Double, slack: Double = 20.0): Int {
        var i = index
        while (i + 1 < starts.size && along >= starts[i + 1] - slack) i++
        return i
    }

    /** The arrivals at stops (not the end) that lie between the steps [from] and [to], counting [to]. */
    fun passedStops(steps: List<Step>, from: Int, to: Int): Int = ((from + 1)..min(to, steps.lastIndex - 1)).count { steps[it].type == "arrive" }

    /** The [k]th maneuver after [index] (0 is the next one), not counting the "depart" that follows a stop. */
    fun upcoming(steps: List<Step>, index: Int, k: Int): Step? = steps.drop(index + 1).filter { it.type != "depart" }.getOrNull(k)

    /** A turn that is worth the voice when only the main ones are asked for: sharp or full turns, a U-turn, a roundabout, the arrival. */
    fun important(step: Step): Boolean = step.roundabout || step.type == "arrive" || (Trip.angle(step)?.let { abs(it) >= 90f } ?: false)

    /** The pattern of a vibration for a turn: two short for left, one long for right, a double long for a U-turn; null for the rest. */
    fun vibration(step: Step): LongArray? = when {
        step.modifier == "uturn" -> longArrayOf(0, 450, 120, 450)
        step.modifier.contains("left") -> longArrayOf(0, 90, 90, 90)
        step.modifier.contains("right") -> longArrayOf(0, 380)
        else -> null
    }

    /** True while the speed is over the limit chosen by the user; once over it stays so until 3 km/h under it, so that the warning does not flicker. */
    fun over(kmh: Double, limit: Int, was: Boolean): Boolean = limit > 0 && (kmh > limit || (was && kmh > limit - 3))

    /** The speeds of the last minutes while moving (a stop at a light does not count); [average] is null until there is something to average. */
    class Speeds(private val windowMs: Long = 5 * 60_000L) {
        private val samples = ArrayDeque<Pair<Long, Double>>()

        fun add(now: Long, speedMs: Double) {
            if (speedMs >= 1.0) samples.addLast(now to speedMs)
            while (samples.isNotEmpty() && now - samples.first().first > windowMs) samples.removeFirst()
        }

        fun average(): Double? = if (samples.size < 3) null else samples.map { it.second }.average()

        /** Seconds between the first and the last of the samples that are kept. */
        fun spanSeconds(): Double = if (samples.size < 2) 0.0 else (samples.last().first - samples.first().first) / 1000.0
    }

    /**
     * The time left: the server's for what remains, and more and more the real one (what remains over the average speed of the last minutes) as the
     * minutes go by. By car the server knows no traffic but the average may be a jam: at most 70% real; on foot and by bike, where the pace is yours, 90%.
     */
    fun eta(remaining: Double, routeMeters: Double, routeSeconds: Double, average: Double?, spanSeconds: Double, travel: Travel): Double {
        val server = if (routeMeters > 0) routeSeconds * remaining / routeMeters else 0.0
        if (average == null || average < 0.5) return server
        val w = (spanSeconds / 180.0).coerceIn(0.0, 1.0) * (if (travel == Travel.Car) 0.7 else 0.9)
        return remaining / average * w + server * (1 - w)
    }

    /** How the position is asked of the GPS: how often (ms) and after how many meters. Every second, and seldom only on a long fast straight, so that the battery lasts. */
    class Gps(val minTimeMs: Long, val minMeters: Float)

    fun gps(speedMs: Double, toTurn: Double): Gps = when {
        toTurn < max(250.0, speedMs * 20) -> Gps(1000, 0f)
        toTurn > 1500 && speedMs > 8 -> Gps(4000, 20f)
        else -> Gps(1000, 0f)
    }

    /** The brightness the window of the map asks for during a drive: the system's (-1) when the option is off, 0.2 with it, 0.1 at night. */
    fun brightness(dim: Boolean, night: Boolean): Float = if (!dim) -1f else if (night) 0.1f else 0.2f

    /** Night: from the true sunset to the true sunrise where the phone is (or where the map was last looked at); with no place at all, by the clock of the phone, 19:00 to 06:00. */
    fun night(nowMs: Long, lat: Double?, lon: Double?, hour: Int) = if (lat == null || lon == null) hour >= 19 || hour < 6 else !Sun.isDay(nowMs, lat, lon)

    // --- lanes

    /** One lane: what it is for ("left", "straight", "slight right"...) and whether it is one to take. */
    class Lane(val indications: List<String>, val valid: Boolean)

    fun lanes(text: String): List<Lane> =
        if (text.isBlank()) emptyList() else text.split('|').map { Lane(it.drop(1).split(',').filter(String::isNotBlank), it.startsWith("+")) }

    /** The angle an indication points at (0 ahead, 90 right...). */
    fun laneAngle(indication: String): Float = when (indication) {
        "left" -> -90f; "right" -> 90f; "slight left" -> -45f; "slight right" -> 45f; "sharp left" -> -135f; "sharp right" -> 135f; "uturn" -> 180f; else -> 0f
    }

    // --- the drive kept for a restart (T62)

    class Saved(val route: Route, val stops: List<Place>, val travel: Travel, val index: Int, val fromFile: Boolean)

    fun encode(route: Route, stops: List<Place>, travel: Travel, index: Int, now: Long): String =
        JSONObject().put("r", MapsStore.encodeRoutes(listOf(SavedRoute("", travel, route, now)))).put("s", MapsStore.encode(stops)).put("t", travel.name).put("i", index).put("f", route.fromFile).put("at", now).toString()

    /** The drive of [json], or null when it is older than [maxAgeMs] or cannot be read. */
    fun decode(json: String, now: Long, maxAgeMs: Long = 3 * 3_600_000L): Saved? = runCatching {
        val o = JSONObject(json)
        if (now - o.getLong("at") > maxAgeMs) return null
        val kept = MapsStore.decodeRoutes(o.getString("r")).first()
        val from = o.optBoolean("f")
        val route = Route(kept.route.points, kept.route.meters, kept.route.seconds, kept.route.steps, fromFile = from)
        // A file that reads but says nothing a drive can follow (no line, no steps, a step that is not there) is as good as a corrupt one: the drive is not taken up.
        if (route.points.size < 2 || route.steps.isEmpty() || o.optInt("i") !in route.steps.indices) return null
        Saved(route, MapsStore.decode(o.getString("s")), kept.travel, o.optInt("i"), from)
    }.getOrNull()

    // --- the drive made up (T70)

    /** A position [meters] along the line, with the heading there: what a simulated drive feeds to the navigation. */
    fun along(points: List<Pair<Double, Double>>, meters: Double): Triple<Double, Double, Float> {
        val total = MapsFiles.lengthOf(points)
        val f = if (total == 0.0) 0.0 else (meters / total).coerceIn(0.0, 1.0)
        val here = Trip.pointAt(points, f)
        val ahead = Trip.pointAt(points, if (total == 0.0) 0.0 else (f + 8 / total).coerceAtMost(1.0))
        val heading = if (here == ahead) Trip.pointAt(points, (f - 8 / max(total, 1.0)).coerceAtLeast(0.0)).let { Geo.bearing(it.first, it.second, here.first, here.second) } else Geo.bearing(here.first, here.second, ahead.first, ahead.second)
        return Triple(here.first, here.second, heading.toFloat())
    }
}

/**
 * Where the phone is on the route, step by step (MT59, MT60, MT61): the segment passed last, the meters along, the fixes in a row off the road, and, when the signal is lost
 * (a tunnel), where the car is by now at the speed it had. Pure: a test feeds it the fixes of a real or a made-up track.
 */
internal class Follower(private val points: List<Pair<Double, Double>>, private val cum: DoubleArray) {
    var passed = 0
        private set
    /** Meters along the line at the last fix that was on the road. */
    var along = 0.0
        private set
    var off = 0
    private var at = 0L
    private var speed = 0.0

    /** [snap] is the point of the line (null when off the road), [offBefore] the count of fixes off the road before this one. */
    class Result(val snap: NavMath.Snap?, val onRoad: Boolean, val offBefore: Int)

    fun update(f: Location, travel: Travel): Result {
        val v = if (f.hasSpeed()) f.speed.toDouble() else 0.0
        val reach = if (at == 0L) Double.MAX_VALUE else along + maxOf(v, speed) * ((f.time - at) / 1000.0).coerceIn(0.0, 300.0) * 2 + 150
        val snap = NavMath.match(points, cum, f.latitude, f.longitude, passed, f.accuracy, if (Gps.trustHeading(f)) f.bearing.toDouble() else null, reach)
        val onRoad = snap != null && snap.distance <= NavMath.tolerance(travel, f.accuracy)
        val before = off
        off = NavMath.countOff(off, onRoad, f.hasAccuracy(), f.accuracy)
        if (onRoad && snap != null) { passed = snap.index; along = cum[snap.index] + snap.along; at = f.time; speed = v }
        return Result(if (onRoad) snap else null, onRoad, before)
    }

    /**
     * No signal (MT61): the fix the car would give now if it had gone on at the speed of the last one on the road, 30 m of doubt, or null when it was slow (under 3 m/s), when
     * the line is at its end, or when the last real fix is more than two minutes old ([realAt]): a long silence is not a tunnel to be guessed through.
     */
    fun blind(nowMs: Long, realAt: Long): Location? {
        if (at == 0L || speed < 3.0 || realAt == 0L || nowMs - realAt > 120_000L) return null
        val goal = along + speed * (nowMs - at) / 1000.0
        if (goal >= (cum.lastOrNull() ?: 0.0)) return null
        val (lat, lon, heading) = NavMath.along(points, goal)
        return Location("tunnel").apply { latitude = lat; longitude = lon; bearing = heading; speed = this@Follower.speed.toFloat(); accuracy = 30f; time = nowMs }
    }
}
