package com.metrowin.launcher.maps

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The arithmetic of the map, all pure: distances, the writing and reading of coordinates, Plus Codes, the links of OpenStreetMap. */
object Geo {
    private const val EARTH = 6_371_000.0
    private const val CODE_DIGITS = "23456789CFGHJMPQRVWX"
    private const val PAIRS = 5

    private fun rad(deg: Double) = deg * PI / 180

    /** Meters between two points (haversine). */
    fun distance(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = rad(bLat - aLat)
        val dLon = rad(bLon - aLon)
        val h = sin(dLat / 2).pow(2) + cos(rad(aLat)) * cos(rad(bLat)) * sin(dLon / 2).pow(2)
        return 2 * EARTH * atan2(sqrt(h), sqrt(1 - h))
    }

    /** The direction from the first point to the second, degrees clockwise from north (0 to 360). */
    fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLon = rad(bLon - aLon)
        val y = sin(dLon) * cos(rad(bLat))
        val x = cos(rad(aLat)) * sin(rad(bLat)) - sin(rad(aLat)) * cos(rad(bLat)) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** The shortest way round from longitude [from] to [to], in degrees (-180 to 180): the line of change of date is no jump. */
    fun lonDelta(from: Double, to: Double): Double {
        var d = (to - from) % 360.0
        if (d > 180.0) d -= 360.0 else if (d < -180.0) d += 360.0
        return d
    }

    /** A longitude brought to -180..180. */
    fun wrapLon(lon: Double): Double = lonDelta(0.0, lon)

    /** Meters from a point to the nearest part of a line: flat arithmetic on each segment, good for the few hundred meters that matter. */
    fun distanceToLine(lat: Double, lon: Double, line: List<Pair<Double, Double>>): Double {
        if (line.isEmpty()) return Double.MAX_VALUE
        val k = cos(rad(lat))
        // From the longitude of the point, so a line that crosses ±180° is read right.
        fun x(p: Pair<Double, Double>) = rad(lonDelta(lon, p.second)) * k * EARTH
        fun y(p: Pair<Double, Double>) = rad(p.first) * EARTH
        val px = 0.0
        val py = rad(lat) * EARTH
        var best = Double.MAX_VALUE
        for (i in 0 until max(1, line.size - 1)) {
            val a = line[i]
            val b = line[min(i + 1, line.size - 1)]
            val ax = x(a); val ay = y(a); val dx = x(b) - ax; val dy = y(b) - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val ex = px - (ax + t * dx)
            val ey = py - (ay + t * dy)
            best = min(best, sqrt(ex * ex + ey * ey))
        }
        return best
    }

    /** A coordinate to 3 decimals (about 100 m) when [on], as it is otherwise (MT83, MT84). */
    fun rounded(value: Double, on: Boolean): Double = if (on) Math.round(value * 1000.0) / 1000.0 else value

    fun decimal(lat: Double, lon: Double): String = String.format(Locale.ROOT, "%.5f, %.5f", lat, lon)

    /** Degrees, minutes and seconds: 45°30′15.5″N 12°10′20.0″E. */
    fun dms(lat: Double, lon: Double): String = part(lat, 'N', 'S') + " " + part(lon, 'E', 'W')

    private fun part(value: Double, plus: Char, minus: Char): String {
        val a = abs(value)
        var d = floor(a).toInt()
        var m = floor((a - d) * 60).toInt()
        var s = ((a - d) * 60 - m) * 60
        if (s >= 59.95) { s = 0.0; m++ }
        if (m == 60) { m = 0; d++ }
        return String.format(Locale.ROOT, "%d°%02d′%04.1f″%c", d, m, s, if (value < 0) minus else plus)
    }

    /** The Plus Code (Open Location Code) of ten digits: 8FVC9G8F+6X. */
    fun plusCode(lat: Double, lon: Double): String {
        val la = floor((lat.coerceIn(-90.0, 90.0) + 90).coerceAtMost(180 - 1e-9) * 8000 + 1e-7).toLong()
        val lo = floor(((lon + 180) % 360 + 360) % 360 * 8000 + 1e-7).toLong()
        val out = StringBuilder()
        for (i in 0 until PAIRS) {
            val unit = 20.0.pow(PAIRS - 1 - i).toLong()
            out.append(CODE_DIGITS[((la / unit) % 20).toInt()]).append(CODE_DIGITS[((lo / unit) % 20).toInt()])
            if (i == 3) out.append('+')
        }
        return out.toString()
    }

    /** The middle of the square of a full Plus Code, or null when the text is not one (a short code, which needs a place, is not read). */
    fun decodePlusCode(text: String): Pair<Double, Double>? {
        val code = text.trim().uppercase(Locale.ROOT)
        val plus = code.indexOf('+')
        if (plus != 8 || code.length < 11 || code.lastIndexOf('+') != plus) return null
        val digits = code.replace("+", "")
        if (digits.any { it !in CODE_DIGITS }) return null
        var la = 0L
        var lo = 0L
        for (i in 0 until PAIRS) {
            la = la * 20 + CODE_DIGITS.indexOf(digits[2 * i])
            lo = lo * 20 + CODE_DIGITS.indexOf(digits[2 * i + 1])
        }
        val lat = la / 8000.0 - 90 + 1 / 16000.0
        val lon = lo / 8000.0 - 180 + 1 / 16000.0
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }

    private val SCHEME = Regex("""^([A-Za-z][A-Za-z0-9+.-]*):""")
    private val AUTHORITY = Regex("""^https?://([^/?#]*)""", RegexOption.IGNORE_CASE)
    /** The sites whose links are read for a point: OpenStreetMap, Apple Maps, Google (with a country: google.it, maps.google.co.uk) and its short links. */
    private val LINK_HOSTS = listOf("openstreetmap.org", "osm.org", "maps.apple.com", "goo.gl")
    private val GOOGLE_HOST = Regex("""^(?:www\.|maps\.)?google\.(?:com|[a-z]{2}|co\.[a-z]{2}|com\.[a-z]{2})$""")

    /**
     * Whether a text may be read as a link (MT85): not over [MAX_LINK] characters, and when it begins with a scheme, that one is geo, http or https; an http or https link is on a known map
     * site, with no name and password in front of the host (`https://maps.google.com@elsewhere/`). Text with no scheme (coordinates, a Plus Code, words) is left to the readers below.
     */
    fun linkOk(t: String): Boolean {
        if (t.length > MAX_LINK) return false
        val scheme = SCHEME.find(t)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: return true
        return when (scheme) {
            "geo" -> true
            "http", "https" -> {
                val authority = AUTHORITY.find(t)?.groupValues?.get(1) ?: return false
                if ('@' in authority) return false
                val host = authority.substringBefore(':').lowercase(Locale.ROOT)
                GOOGLE_HOST.matches(host) || LINK_HOSTS.any { host == it || host.endsWith(".$it") }
            }
            else -> false
        }
    }

    const val MAX_LINK = 2000

    private val DECIMAL = Regex("""^\s*\(?\s*(-?\d{1,3}(?:\.\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*\)?\s*$""")
    private val HEMI = Regex("""(\d+(?:\.\d+)?)\s*°?\s*(?:(\d+(?:\.\d+)?)\s*['′’]?\s*(?:(\d+(?:\.\d+)?)\s*["″”]?)?)?\s*([NSEWnsew])""")
    private const val NUM = """\d+(?:\.\d+)?\s*°?(?:\s*\d+(?:\.\d+)?\s*['′’]?(?:\s*\d+(?:\.\d+)?\s*["″”]?)?)?"""
    /** The letter first: N 45°30′ E 12°10′ (a form of GPS devices and some sites). */
    private val LETTER_FIRST = Regex("""^\s*([NSEWnsew])\s*($NUM)\s*[,;]?\s*([NSEWnsew])\s*($NUM)\s*$""")
    private val GEO = Regex("""^geo:(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val OSM_HASH = Regex("""#map=\d+/(-?\d+(?:\.\d+)?)/(-?\d+(?:\.\d+)?)""")
    private val OSM_MARK = Regex("""[?&]mlat=(-?\d+(?:\.\d+)?)&mlon=(-?\d+(?:\.\d+)?)""")
    private val OSM_LAT_LON = Regex("""[?&]lat=(-?\d+(?:\.\d+)?)&lon=(-?\d+(?:\.\d+)?)""")
    /** The place itself in a Google link (the numbers after !3d and !4d), better than the middle of the view after the @. */
    private val GOOGLE_PLACE = Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)""")
    private val GOOGLE_VIEW = Regex("""/@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val GOOGLE_PATH = Regex("""/(?:search|place)/(-?\d{1,3}\.\d+),\+?(-?\d{1,3}\.\d+)""")
    private val POINT_PARAMS = listOf("ll", "q", "query", "destination", "daddr", "center", "sll", "near")

    private fun valid(lat: Double?, lon: Double?): Pair<Double, Double>? =
        if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null

    /** The value of a parameter of a link, with the % codes undone. */
    private fun param(t: String, name: String): String? =
        Regex("""[?&]$name=([^&#]+)""").find(t)?.groupValues?.get(1)?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }

    /** The point a link of Google Maps or Apple Maps holds in numbers; the short links (goo.gl, maps.app) only say it to the server, so they are not read. */
    private fun mapsLink(t: String): Pair<Double, Double>? {
        GOOGLE_PLACE.find(t)?.let { m -> valid(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it } }
        for (name in POINT_PARAMS) {
            val v = param(t, name)?.removePrefix("loc:") ?: continue
            DECIMAL.find(v)?.let { m -> valid(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it } }
        }
        (GOOGLE_PATH.find(t) ?: GOOGLE_VIEW.find(t))?.let { m -> valid(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())?.let { return it } }
        return null
    }

    /**
     * A short Plus Code ("9G8F+6X", the first four digits left out) read near [refLat], [refLon]: the code of the place with the same start as the reference,
     * moved one cell if the other one is nearer. Null when it is not a short code.
     */
    fun recoverPlusCode(text: String, refLat: Double, refLon: Double): Pair<Double, Double>? {
        val code = text.trim().uppercase(Locale.ROOT)
        val plus = code.indexOf('+')
        if (plus !in intArrayOf(2, 4, 6) || code.length < plus + 3 || code.lastIndexOf('+') != plus || code.any { it != '+' && it !in CODE_DIGITS }) return null
        val missing = 8 - plus
        val full = plusCode(refLat, refLon).substring(0, missing) + code
        var (lat, lon) = decodePlusCode(full) ?: return null
        val cell = 20.0.pow(2 - missing / 2)
        val half = cell / 2
        if (refLat + half < lat && lat - cell >= -90) lat -= cell else if (refLat - half > lat && lat + cell <= 90) lat += cell
        if (refLon + half < lon) lon -= cell else if (refLon - half > lon) lon += cell
        return valid(lat, lon)
    }

    /**
     * What a person may paste into the search: a geo: link, a link of OpenStreetMap, Google Maps or Apple Maps, a Plus Code (a short one needs [refLat], [refLon],
     * the middle of the map), degrees with N S E W (decimal or with minutes and seconds, the letter before or after) or two decimal numbers (latitude first).
     * No network is needed. Null when the text is none of these.
     */
    fun parse(text: String, refLat: Double? = null, refLon: Double? = null): Pair<Double, Double>? {
        val t = text.trim()
        if (!linkOk(t)) return null
        GEO.find(t)?.let { m ->
            val at = valid(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())
            // geo:0,0?q=45.1,9.2 asks for the point after q=.
            if (at != null && (at.first != 0.0 || at.second != 0.0)) return at
            return param(t, "q")?.substringBefore('(')?.let { q -> DECIMAL.find(q)?.let { valid(it.groupValues[1].toDoubleOrNull(), it.groupValues[2].toDoubleOrNull()) } } ?: at
        }
        if (t.contains("openstreetmap.org", true)) {
            (OSM_MARK.find(t) ?: OSM_HASH.find(t) ?: OSM_LAT_LON.find(t))?.let { return valid(it.groupValues[1].toDoubleOrNull(), it.groupValues[2].toDoubleOrNull()) }
            return null
        }
        if (t.contains("google.", true) || t.contains("maps.apple.com", true)) return mapsLink(t)
        decodePlusCode(t)?.let { return it }
        if (refLat != null && refLon != null) recoverPlusCode(t, refLat, refLon)?.let { return it }
        LETTER_FIRST.matchEntire(t)?.let { m -> return parse(m.groupValues[2] + m.groupValues[1] + " " + m.groupValues[4] + m.groupValues[3]) }
        // The pattern backtracks on long runs of digits (a text shared from another app can be 2000 characters): a pair of coordinates is never this long.
        val hemi = if (t.length <= 64) HEMI.findAll(t).toList() else emptyList()
        if (hemi.size == 2) {
            fun value(m: MatchResult) = m.groupValues[1].toDouble() + (m.groupValues[2].toDoubleOrNull() ?: 0.0) / 60 + (m.groupValues[3].toDoubleOrNull() ?: 0.0) / 3600
            val letters = hemi.map { it.groupValues[4].uppercase(Locale.ROOT) }
            val first = hemi[0]; val second = hemi[1]
            // The latitude (N or S) may come first or last; two of the same kind is not a place.
            val latIs = letters.indexOfFirst { it == "N" || it == "S" }
            val lonIs = letters.indexOfFirst { it == "E" || it == "W" }
            if (latIs < 0 || lonIs < 0 || latIs == lonIs) return null
            val lat = value(if (latIs == 0) first else second) * if (letters[latIs] == "S") -1 else 1
            val lon = value(if (lonIs == 0) first else second) * if (letters[lonIs] == "W") -1 else 1
            return valid(lat, lon)
        }
        DECIMAL.find(t)?.let { return valid(it.groupValues[1].toDoubleOrNull(), it.groupValues[2].toDoubleOrNull()) }
        return null
    }

    /**
     * The words a Google Maps link asks for when it holds no point (`?q=Colosseo`, `?query=`, `/place/Colosseo+Roma/`, `/search/pizza`): the first such link in [text]. No network:
     * a short link (maps.app.goo.gl, goo.gl/maps) says nothing without the server, so it gives null.
     */
    fun linkWords(text: String): String? {
        val link = Regex("""https?://\S+""").find(text)?.value?.takeIf { linkOk(it) } ?: return null
        val host = AUTHORITY.find(link)?.groupValues?.get(1)?.substringBefore(':')?.lowercase(Locale.ROOT) ?: return null
        if (!GOOGLE_HOST.matches(host)) return null
        val words = listOf("q", "query", "destination", "daddr").firstNotNullOfOrNull { param(link, it) }
            ?: Regex("""/(?:place|search)/([^/@?#]+)""").find(link)?.groupValues?.get(1)?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        return words?.trim()?.takeIf { it.length >= 2 }
    }

    fun osmLink(lat: Double, lon: Double, zoom: Int = 17): String =
        String.format(Locale.ROOT, "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=%d/%.6f/%.6f", lat, lon, zoom, lat, lon)

    /** The page of OpenStreetMap that shows a route, with the engine of the server that was asked. */
    fun routeLink(travel: Travel, stops: List<Pair<Double, Double>>): String =
        "https://www.openstreetmap.org/directions?engine=fossgis_osrm_${travel.name.lowercase(Locale.ROOT)}&route=" +
            stops.joinToString(";") { String.format(Locale.ROOT, "%.5f,%.5f", it.first, it.second) }

    /** The line cut into [count] points at equal distances: what the elevation profile asks the server about. */
    fun resample(line: List<Pair<Double, Double>>, count: Int): List<Pair<Double, Double>> {
        if (line.size < 2 || count < 2) return line
        val total = (1 until line.size).sumOf { distance(line[it - 1].first, line[it - 1].second, line[it].first, line[it].second) }
        if (total == 0.0) return listOf(line.first(), line.last())
        val out = ArrayList<Pair<Double, Double>>(count)
        var seg = 1
        var before = 0.0
        for (n in 0 until count) {
            val at = total * n / (count - 1)
            while (seg < line.size - 1 && before + segLength(line, seg) < at) { before += segLength(line, seg); seg++ }
            val len = segLength(line, seg)
            val t = if (len == 0.0) 0.0 else ((at - before) / len).coerceIn(0.0, 1.0)
            val a = line[seg - 1]; val b = line[seg]
            out.add(a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t)
        }
        return out
    }

    private fun segLength(line: List<Pair<Double, Double>>, i: Int) = distance(line[i - 1].first, line[i - 1].second, line[i].first, line[i].second)

    /** Meters climbed and meters descended along a list of heights; a rise of under one meter is noise. */
    fun climb(heights: List<Double>): Pair<Double, Double> {
        var up = 0.0
        var down = 0.0
        for (i in 1 until heights.size) {
            val d = heights[i] - heights[i - 1]
            if (d >= 1) up += d else if (d <= -1) down -= d
        }
        return up to down
    }

    /** Meters that a pixel covers at [zoom] (tiles of 256 px) at [lat]. */
    fun metersPerPixel(lat: Double, zoom: Double): Double = 156543.03392 * cos(rad(lat)) / 2.0.pow(zoom)

    /**
     * The line with fewer points for drawing (Douglas-Peucker): a point goes when the line without it passes within [tolerance] meters of it; the ends stay. The flat
     * approximation (a fixed meter per degree, the longitude scaled by the latitude of the middle) is far better than a pixel for a route; a line is returned as it is when short.
     */
    fun simplify(points: List<Pair<Double, Double>>, tolerance: Double, minPoints: Int = 400): List<Pair<Double, Double>> {
        val n = points.size
        if (n <= minPoints || tolerance <= 0) return points
        val k = cos(rad(points[n / 2].first))
        val xs = DoubleArray(n) { points[it].second * 111_320.0 * k }
        val ys = DoubleArray(n) { points[it].first * 110_540.0 }
        val keep = BooleanArray(n).also { it[0] = true; it[n - 1] = true }
        val stack = IntArray(2 * 64.coerceAtLeast(n)).also { it[0] = 0; it[1] = n - 1 }
        var top = 2
        while (top > 0) {
            val b = stack[--top]
            val a = stack[--top]
            if (b - a < 2) continue
            val dx = xs[b] - xs[a]
            val dy = ys[b] - ys[a]
            val len2 = dx * dx + dy * dy
            var far = -1
            var worst = tolerance
            for (i in a + 1 until b) {
                val t = if (len2 == 0.0) 0.0 else (((xs[i] - xs[a]) * dx + (ys[i] - ys[a]) * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(xs[i] - (xs[a] + t * dx), ys[i] - (ys[a] + t * dy))
                if (d > worst) { worst = d; far = i }
            }
            if (far >= 0) { keep[far] = true; stack[top++] = a; stack[top++] = far; stack[top++] = far; stack[top++] = b }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** True when two boxes (south, west, north, east) share some ground. */
    fun overlaps(a: DoubleArray, b: DoubleArray): Boolean = a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3]

    /** The box (south, west, north, east) around a line. */
    fun boxOf(points: List<Pair<Double, Double>>): DoubleArray {
        var s = 90.0; var w = 180.0; var n = -90.0; var e = -180.0
        points.forEach { (la, lo) -> if (la < s) s = la; if (la > n) n = la; if (lo < w) w = lo; if (lo > e) e = lo }
        return doubleArrayOf(s, w, n, e)
    }

    /** Places in groups: when many are on the map, those closer than about [radiusPx] pixels at this zoom go together. */
    fun cluster(places: List<Place>, zoom: Double, radiusPx: Int = 56): List<List<Place>> {
        val cell = 360.0 / (256 * 2.0.pow(zoom)) * radiusPx
        return places.groupBy { floor(it.lon / cell).toLong() * 1_000_003L + floor(it.lat / cell).toLong() }.values.toList()
    }
}

/** One instruction of a route: the kind of turn as the routing server says it, where it is, and how far the road goes before the next. */
class Step(
    val type: String, val modifier: String, val name: String, val meters: Double, val lat: Double, val lon: Double, val exit: Int = 0,
    /** The number of the road (SS1, A1) when the server has one, and what the stretch is: [MOTORWAY], [TOLL], [FERRY] added together. */
    val ref: String = "", val flags: Int = 0,
    /** The lanes at the maneuver when the server has them, as "+left|+straight,right|-straight": each lane lists what it is for, + when it is the one to take. */
    val lanes: String = "",
) {
    val roundabout get() = type in ROUNDABOUT

    companion object {
        const val MOTORWAY = 1
        const val TOLL = 2
        const val FERRY = 4
        private val ROUNDABOUT = setOf("roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary")
    }
}

/** The part of the drive that the screen follows: which instruction is next and whether the road has been left. Pure, a test feeds it positions. */
object Navigation {
    const val OFF_ROUTE_METERS = 60.0
    const val PASSED_METERS = 30.0

    /** The index of the step that was last passed: it moves on while the point is within [PASSED_METERS] of the maneuver of the next one. */
    fun advance(steps: List<Step>, index: Int, lat: Double, lon: Double): Int {
        var i = index
        while (i + 1 < steps.size && Geo.distance(lat, lon, steps[i + 1].lat, steps[i + 1].lon) <= PASSED_METERS) i++
        return i
    }

    /** Meters to the maneuver of the step after [index], or to the end of the line when it is the last. */
    fun toNext(steps: List<Step>, index: Int, lat: Double, lon: Double): Double =
        steps.getOrNull(index + 1)?.let { Geo.distance(lat, lon, it.lat, it.lon) } ?: 0.0
}
