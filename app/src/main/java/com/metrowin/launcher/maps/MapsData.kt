package com.metrowin.launcher.maps

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.SafeHttp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.cos

/**
 * A place on the map: a name and the numbers. The rest is what the user or the server adds: [detail] follows the name in the answer of a
 * search (the town, the region) and is not kept; [kind] is the category of the server (amenity, shop...); [note], [color] (an index of the
 * palette, 0 is the accent) and [category] are the user's, kept with a favorite.
 */
class Place(
    val name: String, val lat: Double, val lon: Double, val detail: String = "", val kind: String = "",
    val note: String = "", val color: Int = 0, val category: String = "",
    /** What OpenStreetMap knows of a place when the answer has it (extratags): phone, site, e-mail and the opening hours as written there. */
    val phone: String = "", val web: String = "", val mail: String = "", val hours: String = "",
) {
    // About 10 cm: the files exported keep six decimals, so the same place read back is not exactly the same number.
    fun same(other: Place) = Math.abs(lat - other.lat) < 1e-6 && Math.abs(lon - other.lon) < 1e-6

    fun with(name: String = this.name, note: String = this.note, color: Int = this.color, category: String = this.category, kind: String = this.kind) =
        Place(name, lat, lon, detail, kind, note, color, category, phone, web, mail, hours)

    /** The same pin somewhere else (dragged): the address and the details of the old spot are not its own. */
    fun moved(lat: Double, lon: Double) = Place(name, lat, lon, "", kind, note, color, category)
}

/**
 * A route: the line to draw (latitude, longitude), its length in meters and its time in seconds, and the instructions when the server gave them.
 * [snaps] is how far the server moved each point asked for (start, stops, end) to reach a road.
 */
class Route(
    val points: List<Pair<Double, Double>>, val meters: Double, val seconds: Double, val steps: List<Step> = emptyList(), val snaps: List<Double> = emptyList(),
    /** A line that came from a file or a recording: it is followed as it is, never replaced by a route of the server. */
    val fromFile: Boolean = false,
    /** Where the walk begins in a route that goes by car to a parking and on foot from there (an index of [points]), or -1 when it is all one way. */
    val walkFrom: Int = -1,
)

/** A route kept to be shown again with no network: the line and the numbers, not the calculation. */
class SavedRoute(val name: String, val travel: Travel, val route: Route, val at: Long)

/** How the route is travelled; [path] is the part of the address that tells the FOSSGIS server, [profile] the one a server of your own is asked. */
enum class Travel(val path: String, val profile: String) { Car("routed-car", "driving"), Bike("routed-bike", "cycling"), Foot("routed-foot", "walking") }

/** What the map asks of nearby places (Nominatim): the tag, the name of the group; [kind] is the sign and the label the places of the group carry. */
enum class Nearby(val tag: String, @param:StringRes val label: Int) {
    Pharmacy("amenity=pharmacy", R.string.mp_near_pharmacy),
    Fuel("amenity=fuel", R.string.mp_near_fuel),
    Food("amenity=restaurant", R.string.mp_near_food),
    Atm("amenity=atm", R.string.mp_near_atm),
    Charge("amenity=charging_station", R.string.mp9_near_charge),
    Parking("amenity=parking", R.string.mp2_kind_parking),
    Supermarket("shop=supermarket", R.string.mp9_near_supermarket),
    Post("amenity=post_office", R.string.mp9_near_post),
    Hospital("amenity=hospital", R.string.mp9_near_hospital),
    Cafe("amenity=cafe", R.string.mp9_near_cafe),
    Hotel("tourism=hotel", R.string.mp9_near_hotel),
    Toilets("amenity=toilets", R.string.mp9_near_toilets);

    val kind get() = name.lowercase()
}

/**
 * The servers the map may use besides the tiles; empty text means the default. Only https, only the host written here (a plain `http` address only on the phone itself, MT36).
 * [route2] is a second routing server of your own, asked when the first does not answer (MT35); empty when there is none.
 */
class MapsServers(val search: String = DEFAULT_SEARCH, val route: String = DEFAULT_ROUTE, val tiles: String = "", val transit: String = Transit.DEFAULT, val route2: String = "") {
    val searchHost: String get() = hostOf(search)
    val routeHost: String get() = hostOf(route)
    val route2Host: String get() = hostOf(route2)

    companion object {
        const val DEFAULT_SEARCH = "https://nominatim.openstreetmap.org"
        const val DEFAULT_ROUTE = "https://routing.openstreetmap.de"

        private fun hostOf(address: String) = runCatching { URL(address).host }.getOrDefault("")

        /** An address with no slash at the end and nothing after the host and path, or "" when it is not an https address of a host (or a plain http one of the phone itself: localhost). */
        fun clean(text: String): String {
            val t = text.trim().trimEnd('/')
            val url = runCatching { URL(t) }.getOrNull() ?: return ""
            val safe = url.protocol == "https" || (url.protocol == "http" && url.host in SafeHttp.LOCAL_HOSTS)
            return if (safe && url.host.isNotEmpty() && url.userInfo == null && url.query == null && url.ref == null) t else ""
        }

        /** A template of tiles is https with the three marks of the place of the tile in it. */
        fun cleanTiles(text: String): String {
            val t = text.trim()
            return if (clean(t.substringBefore("{")).isNotEmpty() && listOf("{z}", "{x}", "{y}").all { it in t }) t else ""
        }
    }
}

/** One request a second to the search server and the answers kept for a while (the usage rules of Nominatim): the clock is given, so a test can move it. */
class RateGate(private val gapMs: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private var next = 0L

    /** The milliseconds to wait before the request, and the next slot is booked. */
    @Synchronized
    fun book(): Long {
        val now = clock()
        val at = maxOf(now, next)
        next = at + gapMs
        return at - now
    }

    /** The slot booked was not used (the request was called off while it waited): it is given back, so quick taps do not pile up empty seconds. */
    @Synchronized
    fun release() { next = maxOf(clock(), next - gapMs) }
}

class AnswerCache(private val capacity: Int, private val ttlMs: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private val map = object : LinkedHashMap<String, Pair<Long, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, String>>?) = size > capacity
    }

    @Synchronized
    fun get(key: String): String? = map[key]?.takeIf { clock() - it.first < ttlMs }?.second

    @Synchronized
    fun put(key: String, value: String) { map[key] = clock() to value }
}

/**
 * What the map asks of the network besides the tiles: the search of Nominatim, the routes of the OpenStreetMap routing servers (FOSSGIS),
 * the places around you (Nominatim too) and the heights along a route (Open-Meteo). All are public servers with a rule of fair use: one request
 * for each thing the user does, with the name of the launcher, and for Nominatim never more than one a second, with the answers kept.
 */
object MapsNet {
    private const val ELEVATION_HOST = "api.open-meteo.com"
    private const val MAX_ROUTE_BYTES = 4 * 1024 * 1024
    private const val MAX_PLACES = 8
    const val TAP_METERS = 80.0
    private val gate = RateGate(1000)
    private val cache = AnswerCache(64, 60 * 60 * 1000L)

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8")

    /** [box] is west, south, east, north: what is on the screen counts more (but does not limit, unless [bounded]: then only what is in it is found). */
    fun searchUrl(query: String, language: String, box: DoubleArray? = null, servers: MapsServers = MapsServers(), bounded: Boolean = false) =
        "${servers.search}/search?q=${enc(query)}&format=jsonv2&limit=$MAX_PLACES&accept-language=${enc(language)}&extratags=1&addressdetails=1" +
            (box?.let { String.format(Locale.ROOT, "&viewbox=%.5f,%.5f,%.5f,%.5f", it[0], it[3], it[2], it[1]) + if (bounded) "&bounded=1" else "" } ?: "")

    fun reverseUrl(lat: Double, lon: Double, language: String, servers: MapsServers = MapsServers()) =
        String.format(Locale.ROOT, "%s/reverse?lat=%.6f&lon=%.6f&format=jsonv2&zoom=18&accept-language=%s&extratags=1&addressdetails=1", servers.search, lat, lon, enc(language))

    /**
     * The stops in order: the start, the stops between, the end. [exclude] is the classes to leave out ("motorway", "toll", "ferry", "unpaved", with commas),
     * or empty. [profile] is the one a server of your own is asked (the public one has a fixed address for each way of travelling).
     */
    fun routeUrl(travel: Travel, stops: List<Place>, exclude: String = "", servers: MapsServers = MapsServers(), profile: String = travel.profile, server: String = servers.route, bearing: Int? = null): String {
        val base = if (server == MapsServers.DEFAULT_ROUTE) "$server/${travel.path}/route/v1/driving/" else "$server/route/v1/$profile/"
        val coordinates = stops.joinToString(";") { String.format(Locale.ROOT, "%.6f,%.6f", it.lon, it.lat) }
        // The way the phone goes at the start (MT70, MT71): the server leaves the start on a road that points that way, within 45 degrees, so the new route does not begin with a U-turn.
        val going = if (bearing == null) "" else "&bearings=$bearing,45" + ";".repeat((stops.size - 1).coerceAtLeast(0)) + "&continue_straight=true"
        return base + coordinates + "?overview=full&geometries=geojson&steps=true&alternatives=true" + going + if (exclude.isEmpty()) "" else "&exclude=$exclude"
    }

    fun routeUrl(travel: Travel, from: Place, to: Place) = routeUrl(travel, listOf(from, to))

    /** The places of one kind (`key=value`) in a box of about [radius] meters around the point: Nominatim, the same server of the search (a Overpass public server is often full). */
    fun nearbyUrl(lat: Double, lon: Double, tag: String, language: String, radius: Int = 1500, servers: MapsServers = MapsServers()): String {
        val dLat = radius / 111_000.0
        val dLon = dLat / maxOf(0.2, cos(Math.toRadians(lat)))
        return areaUrl(tag, language, doubleArrayOf(lon - dLon, lat - dLat, lon + dLon, lat + dLat), servers)
    }

    /** As [nearbyUrl] for a box (west, south, east, north): an `amenity` has its own field in Nominatim, the other keys go in the words as `[key=value]`. */
    fun areaUrl(tag: String, language: String, box: DoubleArray, servers: MapsServers = MapsServers()): String {
        val what = if (tag.substringBefore('=') == "amenity") "amenity=" + enc(tag.substringAfter('=')) else "q=" + enc("[$tag]")
        return String.format(Locale.ROOT, "%s/search?%s&format=jsonv2&limit=40&bounded=1&accept-language=%s&extratags=1&addressdetails=1&viewbox=%.5f,%.5f,%.5f,%.5f",
            servers.search, what, enc(language), box[0], box[3], box[2], box[1])
    }

    /** At most 100 points, as the server wants. */
    fun elevationUrl(points: List<Pair<Double, Double>>): String =
        "https://$ELEVATION_HOST/v1/elevation?latitude=" + points.joinToString(",") { String.format(Locale.ROOT, "%.4f", it.first) } +
            "&longitude=" + points.joinToString(",") { String.format(Locale.ROOT, "%.4f", it.second) }

    /**
     * The places of an answer of Nominatim; the name is what comes before the first comma, and the whole line when that is empty. With the details
     * (extratags, addressdetails) the kind is the sort of the place ("pharmacy", not "amenity"), the line under the name is the address as the country writes it
     * and the phone, site, e-mail and hours come along.
     */
    fun parsePlaces(json: String): List<Place>? = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            val full = o.optString("display_name")
            val lat = o.getString("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lon = o.getString("lon").toDoubleOrNull() ?: return@mapNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            val tags = o.optJSONObject("extratags")
            val detail = PlaceText.address(o.optJSONObject("address")) ?: full.substringAfter(',', "").trim().take(90)
            Place(
                full.substringBefore(',').ifBlank { full }.take(80), lat, lon, detail, PlaceText.kind(o.optString("category"), o.optString("type")),
                phone = PlaceText.tag(tags, "phone", "contact:phone", "contact:mobile"), web = PlaceText.tag(tags, "website", "contact:website", "url"),
                mail = PlaceText.tag(tags, "email", "contact:email"), hours = PlaceText.tag(tags, "opening_hours", split = false),
            )
        }
    }.getOrNull()

    /** The line of address of an answer of the reverse search (as the country writes it when the parts are there), or null. */
    fun parseAddress(json: String): String? = runCatching {
        val o = JSONObject(json)
        (PlaceText.address(o.optJSONObject("address")) ?: o.optString("display_name")).take(160).ifBlank { null }
    }.getOrNull()

    /**
     * The named place under a tap, from the answer of the reverse search: it needs a name of its own (a bare address or a road is not a place to open) and
     * must be within 80 m of the tap, or the card would show something nobody touched. Null otherwise.
     */
    fun parseTap(json: String, lat: Double, lon: Double): Place? = runCatching {
        val o = JSONObject(json)
        val name = o.optString("name").trim().ifEmpty { return null }
        if (o.optString("category") == "highway") return null
        parsePlaces("[$json]")?.firstOrNull()?.takeIf { Geo.distance(lat, lon, it.lat, it.lon) <= TAP_METERS }?.with(name = name.take(80))
    }.getOrNull()

    /** The places of an answer of the nearby search: only the ones of the kind asked (a search by `amenity` also finds a café called "Fuel"), the nearest first, at most [MAX_NEARBY]. */
    fun parseNearby(json: String, type: String, fallbackName: String, lat: Double, lon: Double): List<Place>? = runCatching {
        val array = JSONArray(json)
        val same = JSONArray((0 until array.length()).map { array.getJSONObject(it) }.filter { it.optString("type") == type }.onEach { if (it.optString("name").isBlank()) it.put("display_name", fallbackName) })
        parsePlaces(same.toString())!!.sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }.take(MAX_NEARBY)
    }.getOrNull()

    /** Every route of an answer (the first is the one the server prefers), each with its instructions. */
    fun parseRoutes(json: String): List<Route>? = runCatching {
        val root = JSONObject(json)
        if (root.optString("code") != "Ok") return null
        val routes = root.getJSONArray("routes")
        val waypoints = root.optJSONArray("waypoints")
        val snaps = if (waypoints == null) emptyList() else List(waypoints.length()) { waypoints.getJSONObject(it).optDouble("distance", 0.0) }
        // A route that lacks something it needs is left out and the others are kept: the optional fields of the server (steps, waypoints, a length it can be left to compute) may come or not (MT32).
        (0 until routes.length()).mapNotNull { r ->
            runCatching {
                val route = routes.getJSONObject(r)
                val line = route.getJSONObject("geometry").getJSONArray("coordinates")
                val points = (0 until line.length()).map { line.getJSONArray(it).let { p -> p.getDouble(1) to p.getDouble(0) } }
                val meters = route.optDouble("distance", Double.NaN).takeIf { !it.isNaN() } ?: MapsFiles.lengthOf(points)
                val seconds = route.optDouble("duration", Double.NaN)
                if (points.size < 2 || seconds.isNaN()) null else Route(points, meters, seconds, parseSteps(route), snaps)
            }.getOrNull()
        }.ifEmpty { null }
    }.getOrNull()

    fun parseRoute(json: String): Route? = parseRoutes(json)?.firstOrNull()

    private fun parseSteps(route: JSONObject): List<Step> {
        val out = ArrayList<Step>()
        val legs = route.optJSONArray("legs") ?: return out
        for (l in 0 until legs.length()) {
            val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
            for (s in 0 until steps.length()) runCatching {
                val step = steps.getJSONObject(s)
                val m = step.getJSONObject("maneuver")
                val at = m.getJSONArray("location")
                out.add(
                    Step(
                        m.optString("type"), m.optString("modifier"), step.optString("name").take(80), step.optDouble("distance", 0.0), at.getDouble(1), at.getDouble(0), m.optInt("exit"),
                        step.optString("ref").take(20), stepFlags(step), lanesOf(step),
                    ),
                )
            }
        }
        return out
    }

    /** The lanes of the first crossing of a step (where its maneuver is): "+left|+straight,right|-straight", empty when the server says nothing. */
    internal fun lanesOf(step: JSONObject): String {
        val lanes = step.optJSONArray("intersections")?.optJSONObject(0)?.optJSONArray("lanes") ?: return ""
        return (0 until lanes.length()).joinToString("|") { i ->
            val lane = lanes.getJSONObject(i)
            val ind = lane.optJSONArray("indications")
            (if (lane.optBoolean("valid")) "+" else "-") + (0 until (ind?.length() ?: 0)).joinToString(",") { ind!!.optString(it) }
        }.take(120)
    }

    /** What the server says the stretch is: a ferry (the mode of the step) or, from the classes of its crossings, a motorway or a toll road. */
    private fun stepFlags(step: JSONObject): Int {
        var flags = if (step.optString("mode") == "ferry") Step.FERRY else 0
        val crossings = step.optJSONArray("intersections") ?: return flags
        for (i in 0 until crossings.length()) {
            val classes = crossings.getJSONObject(i).optJSONArray("classes") ?: continue
            for (k in 0 until classes.length()) flags = flags or when (classes.optString(k)) { "motorway" -> Step.MOTORWAY; "toll" -> Step.TOLL; "ferry" -> Step.FERRY; else -> 0 }
        }
        return flags
    }

    /** True when the answer says the points cannot be joined (not a failure to reach the server). */
    fun unreachable(json: String): Boolean = runCatching { JSONObject(json).optString("code") in setOf("NoRoute", "NoSegment") }.getOrDefault(false)

    fun parseElevations(json: String): List<Double>? = runCatching {
        val a = JSONObject(json).getJSONArray("elevation")
        List(a.length()) { a.getDouble(it) }
    }.getOrNull()

    /** The answers of the search server stay on the disk a day (MT25): the same search tomorrow, with no network, is still there. */
    private const val SEARCH_TTL_MS = 24 * 60 * 60 * 1000L
    private const val ROUTE_TTL_MS = 6 * 60 * 60 * 1000L
    private const val HEIGHT_TTL_MS = 7 * 24 * 60 * 60 * 1000L

    /** Blocking. The answer of the search server (the rate gate of one request a second is booked before every try), kept in memory and on the disk. */
    private fun nominatim(url: String, servers: MapsServers): String? {
        cache.get(url)?.let { return it }
        return NetCore.call(NetService.Search, url, setOf(servers.searchHost), 512 * 1024, diskTtlMs = SEARCH_TTL_MS, gate = gate)?.also { cache.put(url, it) }
    }

    /** The parsed answer, and a word to the user when there was an answer and the map could not read it (MT32). */
    private fun <T> parsed(json: String?, parse: (String) -> T?): T? = json?.let { parse(it) ?: run { NetCore.badFormat(); null } }

    /** Blocking, off the main thread. The places found (maybe none), or null when the server could not be reached. */
    fun search(query: String, language: String, box: DoubleArray? = null, servers: MapsServers = MapsServers(), bounded: Boolean = false): List<Place>? =
        parsed(nominatim(searchUrl(query, language, box, servers, bounded), servers), ::parsePlaces)

    /** Blocking. The address of a point, or null. */
    fun address(lat: Double, lon: Double, language: String, servers: MapsServers = MapsServers()): String? =
        nominatim(reverseUrl(lat, lon, language, servers), servers)?.let(::parseAddress)

    /** Blocking. The places of one kind around a point (only when asked), or null when the server could not be reached. */
    fun nearby(lat: Double, lon: Double, tag: String, language: String, fallbackName: String, servers: MapsServers = MapsServers()): List<Place>? {
        // All the places of the kind, from the data servers of OpenStreetMap (Overpass, one request, the ones with no name too): near first, wider when there are few. The search server
        // (Nominatim: one request a second, only the places it has indexed by name, at most forty) stays as the way on when the data servers do not answer.
        val near = overpassAround(lat, lon, 1500.0, tag, fallbackName)
        val found = near?.takeIf { it.size >= FEW_NEARBY } ?: overpassAround(lat, lon, 5000.0, tag, fallbackName)?.takeIf { it.size > (near?.size ?: 0) } ?: near
        return found ?: parsed(nominatim(nearbyUrl(lat, lon, tag, language, servers = servers), servers)) { parseNearby(it, tag.substringAfter('='), fallbackName, lat, lon) }
    }

    /** Blocking. The places of one kind inside a box (west, south, east, north), the nearest to its middle first, or null when the server could not be reached. */
    fun inArea(box: DoubleArray, tag: String, language: String, fallbackName: String, servers: MapsServers = MapsServers()): List<Place>? =
        overpass(box, tag, fallbackName, (box[1] + box[3]) / 2, (box[0] + box[2]) / 2)
            ?: parsed(nominatim(areaUrl(tag, language, box, servers), servers)) { parseNearby(it, tag.substringAfter('='), fallbackName, (box[1] + box[3]) / 2, (box[0] + box[2]) / 2) }

    /** Fewer than this near you and the circle is made wider. */
    private const val FEW_NEARBY = 5
    private const val MAX_NEARBY = 60

    /** The servers of the data of OpenStreetMap that answer "everything of one kind in a box" at once: the next one is asked when a server does not answer. */
    // The main server (overpass-api.de) is for people at a browser and answers 406 or "at capacity" to an app: it is not asked.
    private val OVERPASS = listOf("https://overpass.openstreetmap.fr/api/interpreter", "https://overpass.kumi.systems/api/interpreter")

    /** When the data servers last all failed: for five minutes they are not asked again (a server that does not answer would cost the whole wait each time), and Nominatim is used. */
    @Volatile private var overpassDownAt = 0L

    private fun word(text: String) = text.filter { it.isLetterOrDigit() || it == '_' || it == ':' || it == '-' }

    /** The question for one kind (`key=value`) in a box (west, south, east, north): the points and the middle of the areas, at most 150 (the nearest are kept when it is read). */
    fun overpassQuery(tag: String, box: DoubleArray): String =
        String.format(Locale.ROOT, "[out:json][timeout:12];nwr[\"%s\"=\"%s\"](%.5f,%.5f,%.5f,%.5f);out center 150;", word(tag.substringBefore('=')), word(tag.substringAfter('=')), box[1], box[0], box[3], box[2])

    fun overpassUrl(endpoint: String, tag: String, box: DoubleArray) = endpoint + "?data=" + enc(overpassQuery(tag, box))

    /**
     * The places of an answer of Overpass, nearest to ([lat], [lon]) first, at most [MAX_NEARBY]. A place with no name of its own takes the brand, the operator or [fallbackName]; the address, the phone, the
     * site and the hours come from its tags, as they did from the extra tags of Nominatim (the answer is put in that shape and read by [parsePlaces]).
     */
    fun parseOverpass(json: String, tag: String, fallbackName: String, lat: Double, lon: Double): List<Place>? = runCatching {
        val elements = JSONObject(json).getJSONArray("elements")
        val key = tag.substringBefore('=')
        val type = tag.substringAfter('=')
        val shaped = JSONArray()
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val centre = e.optJSONObject("center")
            val la = if (e.has("lat")) e.optDouble("lat") else centre?.optDouble("lat") ?: continue
            val lo = if (e.has("lon")) e.optDouble("lon") else centre?.optDouble("lon") ?: continue
            if (la.isNaN() || lo.isNaN()) continue
            val tags = e.optJSONObject("tags") ?: JSONObject()
            fun t(k: String) = tags.optString(k).trim()
            val name = t("name").ifEmpty { t("brand") }.ifEmpty { t("operator") }.ifEmpty { fallbackName }
            val address = JSONObject().put("road", t("addr:street")).put("house_number", t("addr:housenumber")).put("postcode", t("addr:postcode")).put("city", t("addr:city"))
            shaped.put(JSONObject().put("lat", la.toString()).put("lon", lo.toString()).put("display_name", name).put("category", key).put("type", type).put("extratags", tags).put("address", address))
        }
        parsePlaces(shaped.toString())!!.sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }.take(MAX_NEARBY)
    }.getOrNull()

    /** The places of one kind in a box, asked of the data servers in turn (null when none answers); the answers are kept for an hour. */
    private fun overpass(box: DoubleArray, tag: String, fallbackName: String, lat: Double, lon: Double): List<Place>? {
        if (System.currentTimeMillis() - overpassDownAt < 5 * 60_000L) return null
        for (endpoint in OVERPASS) {
            val host = runCatching { URL(endpoint).host }.getOrNull() ?: continue
            val json = NetCore.call(NetService.Overpass, overpassUrl(endpoint, tag, box), setOf(host), 2 * 1024 * 1024, diskTtlMs = OVERPASS_TTL_MS) ?: continue
            parseOverpass(json, tag, fallbackName, lat, lon)?.let { return it }
        }
        overpassDownAt = System.currentTimeMillis()
        return null
    }

    private fun overpassAround(lat: Double, lon: Double, radius: Double, tag: String, fallbackName: String): List<Place>? {
        val dLat = radius / 111_000.0
        val dLon = dLat / maxOf(0.2, cos(Math.toRadians(lat)))
        return overpass(doubleArrayOf(lon - dLon, lat - dLat, lon + dLon, lat + dLat), tag, fallbackName, lat, lon)
    }

    private const val OVERPASS_TTL_MS = 60 * 60 * 1000L

    /** Blocking. The named place at a tap (see [parseTap]), or null. */
    fun tapPlace(lat: Double, lon: Double, language: String, servers: MapsServers = MapsServers()): Place? =
        nominatim(reverseUrl(lat, lon, language, servers), servers)?.let { parseTap(it, lat, lon) }

    /** The routes asked for (null when there is none or the server could not be reached) and whether the server said the points cannot be joined. */
    class Answer(val routes: List<Route>?, val unreachable: Boolean)

    /** Blocking. The routes (the first is the best), or null when there is none or the server could not be reached. */
    fun routes(travel: Travel, stops: List<Place>, exclude: String = "", servers: MapsServers = MapsServers(), profile: String = travel.profile): List<Route>? =
        answer(travel, stops, exclude, servers, profile).routes

    /** Blocking. As [routes], and tells a point that cannot be reached with this way of travelling from a server that could not be reached. */
    fun answer(travel: Travel, stops: List<Place>, exclude: String = "", servers: MapsServers = MapsServers(), profile: String = travel.profile, bearing: Int? = null): Answer {
        // The second server of your own (MT35) is asked only when the first did not answer at all; "no route" from the first is an answer.
        for (server in listOf(servers.route, servers.route2).filter { it.isNotEmpty() }.distinct()) {
            val url = routeUrl(travel, stops, exclude, servers, profile, server, bearing)
            // A reroute (with the heading) has an address that never comes twice, and up to 4 MB: it would push the useful answers out of the disk.
            val json = NetCore.call(NetService.Route, url, setOf(URL(server).host), MAX_ROUTE_BYTES, diskTtlMs = if (bearing != null) 0L else ROUTE_TTL_MS) ?: continue
            val routes = parseRoutes(json)
            if (routes == null && !unreachable(json)) NetCore.badFormat()
            return Answer(routes, routes == null && unreachable(json))
        }
        return Answer(null, false)
    }

    fun route(travel: Travel, from: Place, to: Place): Route? = routes(travel, listOf(from, to))?.firstOrNull()

    /** Blocking. The height in meters of each point (at most 100), or null. */
    fun elevations(points: List<Pair<Double, Double>>): List<Double>? =
        NetCore.call(NetService.Height, elevationUrl(points.take(100)), setOf(ELEVATION_HOST), 64 * 1024, diskTtlMs = HEIGHT_TTL_MS)?.let(::parseElevations)?.takeIf { it.size == points.take(100).size }
}

/** The places of the options in their window: what they are about, so that the long list reads in six short ones. */
enum class MapsGroup(@param:StringRes val label: Int) {
    Look(R.string.mp8_g_look), Data(R.string.mp8_g_data), Route(R.string.mp8_g_route), Nav(R.string.mp8_g_nav), Transit(R.string.mp8_g_transit), Privacy(R.string.mp8_g_privacy),
}

/**
 * The switches of the map. They are kept in the file of the map, not in the settings of the launcher (which has no room for more), and the
 * page "Mini apps" of the settings shows them. What sends something to a server that is not the tile server starts off.
 */
enum class MapsOption(val key: String, @param:StringRes val label: Int, val default: Boolean, val group: MapsGroup) {
    ZoomButtons("zoom_buttons", R.string.mp2_opt_zoom_buttons, true, MapsGroup.Look),
    AccentTint("accent_tint", R.string.mp2_opt_accent_tint, false, MapsGroup.Look),
    Compact("compact", R.string.mp2_opt_compact, false, MapsGroup.Look),
    Contrast("contrast", R.string.mp2_opt_contrast, false, MapsGroup.Look),
    BigButtons("big_buttons", R.string.mp2_opt_big_buttons, false, MapsGroup.Look),
    LeftHand("left_hand", R.string.mp2_opt_left_hand, false, MapsGroup.Look),
    OneHand("one_hand", R.string.mp2_opt_one_hand, false, MapsGroup.Look),
    Fullscreen("fullscreen", R.string.mp2_opt_fullscreen, false, MapsGroup.Look),
    DarkAuto("dark_auto", R.string.mp_opt_dark_auto, false, MapsGroup.Look),
    /** The search box reduced to the lens while the finger drags the map (MG21): it changes the layout during the move, so it starts off. */
    SearchShrink("search_shrink", R.string.mg_opt_search_shrink, false, MapsGroup.Look),
    /** The rows of the lists come in one after the other (MG40); a plain list with reduced motion whatever this says. */
    Cascade("cascade", R.string.mg_opt_cascade, true, MapsGroup.Look),
    Miles("miles", R.string.mp_opt_miles, false, MapsGroup.Data),
    TilesNet("tiles_net", R.string.mp_opt_tiles_net, true, MapsGroup.Data),
    WifiOnly("wifi_only", R.string.mp_opt_wifi_only, false, MapsGroup.Data),
    /** No request of any kind (search, routes, public transport, heights, tiles) on a network the phone calls metered: what is already kept still shows. Off at the start (it would stop the map on a hotspot of the phone). */
    MeteredStop("metered_stop", R.string.mp13_opt_metered, false, MapsGroup.Data),
    /** No request of any kind from the map, on any network: only what is on the phone shows (maps imported, tiles and answers kept). Off at the start. */
    LocalOnly("local_only", R.string.mt5_opt_local_only, false, MapsGroup.Data),
    /** The log of requests (service, page without its address, code, time) kept in a file, so that it survives the closing of the map: a history of when the map was used, so it starts off. */
    RequestLog("request_log", R.string.mt4_opt_log, false, MapsGroup.Data),
    Fallback("offline_fallback", R.string.mp_opt_fallback, false, MapsGroup.Data),
    Elevation("elevation", R.string.mp_opt_elevation, false, MapsGroup.Data),
    History("history", R.string.mp_opt_history, true, MapsGroup.Data),
    Reverse("reverse", R.string.mp_opt_reverse, true, MapsGroup.Data),
    /** A row in the search of Start for an address, a place, coordinates or a link of a map: a touch opens Maps (nothing is sent from Start), so it starts on. */
    StartSearch("start_search", R.string.mp12_opt_start_search, true, MapsGroup.Data),
    /** The time next to each way of travelling: three routes are asked for where one was, so it starts off. */
    ModeTimes("mode_times", R.string.mp3_opt_mode_times, false, MapsGroup.Route),
    /** Places near the route searched on the search server: car parks near the end, stations on the way, stops every so many kilometers. The points of the route go to it, so it starts off. */
    RouteExtras("route_extras", R.string.mp10_opt_extras, false, MapsGroup.Route),
    DataBar("databar", R.string.mp_opt_databar, true, MapsGroup.Nav),
    Voice("voice", R.string.mp_opt_voice, true, MapsGroup.Nav),
    Dim("dim", R.string.mp_opt_dim, false, MapsGroup.Nav),
    NavNight("nav_night", R.string.mp4_opt_night, true, MapsGroup.Nav),
    NavKeys("nav_keys", R.string.mp4_opt_keys, false, MapsGroup.Nav),
    /** The next turn in a notification while the app is not on screen: the name of the road and the destination show where the phone is seen, so it starts off. */
    NavNotice("nav_notification", R.string.mp4_opt_notice, false, MapsGroup.Nav),
    /** The navigation over the lock screen (the notification in full, and the map when the screen is woken): anyone who looks sees where you go, so it starts off. */
    NavLock("nav_lock", R.string.mp4_opt_lock, false, MapsGroup.Nav),
    /** Public transport from Transitous (a public service of the community): the start and the end of the trip go to its server, so it starts off. */
    PublicTransit("transit", R.string.mp5_opt_transit, false, MapsGroup.Transit),
    /** The vehicles moving on the map near you: the box of the map goes to Transitous every minute while the layer is on and the map is in front, so it starts off. */
    /** The stops drawn on the map (the button beside the layers): the box of the map goes to Transitous when the map stops moving, so it starts off. */
    /** The card "Stop here" under the map of Explore while public transport is on (a swipe down takes it away; here and in the layers it comes back); no data leaves the phone for it, so it starts on as before. */
    TransitSheet("transit_sheet", R.string.mp14_opt_sheet, true, MapsGroup.Transit),
    TransitStops("transit_stops", R.string.mp14_opt_stops, false, MapsGroup.Transit),
    TransitLive("transit_live", R.string.mp11_opt_live, false, MapsGroup.Transit),
    /** The news of the lines of your city, told in a notification: the city is asked about when the map opens (at most every six hours, one notification a day), so it starts off. */
    NewsNotice("news_notice", R.string.mp12_opt_news, false, MapsGroup.Transit),
    /** The microphone in the search: the phone's own voice service listens (and may send the sound to its maker), so it starts off. */
    Dictation("dictation", R.string.mp2_opt_dictation, false, MapsGroup.Privacy),
    /** Home and Work kept sealed with a key of the Keystore of the phone: someone who reads the files of the app finds no address (a lost key is a lost address, so it starts off). */
    EncryptSpecial("encrypt_special", R.string.mp13_opt_encrypt, false, MapsGroup.Privacy),
    /** A short voice note on a saved place: the microphone of the phone records inside the map (nothing is sent), so it starts off. */
    VoiceNote("voice_note", R.string.mp9_opt_voice_note, false, MapsGroup.Privacy),
    /** The saved routes (their places are where you live and work) in the backup file of the launcher, which you may share: off at the start. */
    BackupMaps("backup_maps", R.string.mp4_opt_backup, false, MapsGroup.Privacy),
    /** The position rounded to 3 decimals (about 100 m) in shared links and in the search of places near you: it changes what is shared and the order of the results a little, so it starts off. */
    RoundPosition("round_position", R.string.mt4_opt_round, false, MapsGroup.Privacy),
    /** The window of the map hidden from screenshots and the list of recent apps during a drive and on Saved, Home and Work: it also stops the screenshots the user may want, so it starts off. */
    SecureScreen("secure_screen", R.string.mt4_opt_secure, false, MapsGroup.Privacy),
}

/**
 * The day (days since 1970) the daily caps of requests count in, safe from the date on the phone (MT79). Inside one run of the phone the time it counts itself (since the boot) says how
 * much time went, so a date moved by hand (more than an hour away from that) is not believed; across a reboot the date is believed but never goes back more than two days from the
 * latest day seen (a date set back by hand gives no new day; a clock that was wrong and was set right is believed after two days). [wall] and [up] are given, so a test can move them.
 */
internal class SafeClock(
    private val prefs: android.content.SharedPreferences, private val wall: () -> Long = System::currentTimeMillis, private val up: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    /** The number of boots of the phone (-1 when it cannot be read): a count that restarts says there was a reboot. */
    private val boots: () -> Int = { -1 },
) {
    @Synchronized fun day(): Long {
        val now = wall()
        val boot = up()
        val anchorWall = prefs.getLong("clk_wall", 0L)
        val anchorUp = prefs.getLong("clk_up", -1L)
        val count = boots()
        val counted = if (anchorWall > 0 && anchorUp in 0..boot && prefs.getInt("clk_boots", -1) == count) anchorWall + (boot - anchorUp) else -1L
        val sure = if (counted > 0 && Math.abs(now - counted) > JUMP_MS) counted else now
        val seen = prefs.getLong("clk_day", 0L)
        val today = sure / DAY
        val day = if (seen - today > 2) today else maxOf(today, seen)
        if (counted < 0 || sure - anchorWall > 60_000L || day != seen) prefs.edit().putLong("clk_wall", sure).putLong("clk_up", boot).putLong("clk_day", day).putInt("clk_boots", count).apply()
        return day
    }

    companion object {
        const val DAY = 86_400_000L
        const val JUMP_MS = 3_600_000L
    }
}

/** What the map keeps on the phone: the saved places, where it was left, the style and the layers, the maps kept, the routes and the options. */
class MapsStore(context: Context, private val sealer: Sealer = KeystoreSealer) {
    private val appContext = context.applicationContext ?: context
    private val prefs = Prefs.open(context, "metrowin_maps")

    init { MapsMigrations.run(appContext, prefs) }

    /** The day for the daily caps of requests: not moved by a change of the date on the phone (MT79). */
    private val clock = SafeClock(prefs, boots = { runCatching { android.provider.Settings.Global.getInt(appContext.contentResolver, "boot_count") }.getOrDefault(-1) })

    /** The SQLite file when the schema says the places are in it (see [MapsMigrations]); null before the step is done, or when the file cannot be opened: the preferences are then in use. */
    private fun db(): MapsDb? = if (prefs.getInt(MapsMigrations.KEY, 0) >= 1) MapsDb.of(appContext) else null

    /** [read] from SQLite, or the old way when SQLite is not in use or fails, or when a write of [key] fell back to the preferences (then SQLite holds the older list). */
    private fun <T> stored(key: String, read: (MapsDb) -> T, old: () -> T): T =
        (if (prefs.getBoolean("dirty_$key", false)) null else db()?.let { d -> runCatching { read(d) }.getOrNull() }) ?: old()

    /**
     * [write] to SQLite and true, or false when SQLite is not in use or fails (the caller then writes the old way, so a change is never dropped). A failure marks [key] dirty so the reads
     * use the preferences; a [full] write (the whole list) that works clears the mark, one that is not [full] never does and goes straight to the preferences while the mark is there.
     */
    private fun stores(key: String, full: Boolean = true, write: (MapsDb) -> Unit): Boolean {
        if (!full && prefs.getBoolean("dirty_$key", false)) return false
        val d = db() ?: return false // SQLite not in use: nothing to mark, the preferences are the store
        val ok = runCatching { write(d) }.isSuccess
        if (ok && full) { if (prefs.getBoolean("dirty_$key", false)) prefs.edit { remove("dirty_$key") } } else if (!ok) prefs.edit { putBoolean("dirty_$key", true) }
        return ok
    }

    fun on(option: MapsOption) = prefs.getBoolean("opt_" + option.key, option.default)

    /** True when done; false only for [MapsOption.EncryptSpecial] when Home and Work could not be changed to the other form (nothing was changed). */
    fun set(option: MapsOption, value: Boolean): Boolean {
        if (option == MapsOption.EncryptSpecial && value != on(option) && !changeSealing(value)) return false
        prefs.edit { putBoolean("opt_" + option.key, value) }
        return true
    }

    /**
     * Home and Work, the tracks and the trips to the sealed form or back (MT45), safe both ways: each new text is made first and must read back as the same place, and only when both are ready are they written,
     * together with nothing else; one that fails leaves everything as it was (the place stays readable in the form it had).
     */
    private fun changeSealing(seal: Boolean): Boolean {
        val next = HashMap<String, String>()
        for (key in SEALED) {
            val raw = prefs.getString("special_$key", null) ?: continue
            val place = special(key) ?: return false
            val plain = encode(listOf(place))
            val text = if (seal) sealer.seal(plain)?.let { SEAL_MARK + it } ?: return false else plain
            if (readSpecial(text)?.let { encode(listOf(it)) } != plain) return false
            if (text != raw) next[key] = text
        }
        // The files of the tracks and the trips (the one being recorded stays as it is: it is sealed when the recording ends); they are read in both forms, so a stop halfway hides nothing.
        val live = if (Tracks.recording) Tracks.currentFile else null
        val files = Tracks.list(appContext).filter { it != live } + (File(appContext.filesDir, "maps_trips").listFiles { f -> f.name.startsWith("trip_") }?.toList() ?: emptyList())
        if (!SealedFiles.change(files, seal, sealer)) return false
        prefs.edit { next.forEach { (k, v) -> putString("special_$k", v) } }
        return true
    }

    private fun readSpecial(raw: String?): Place? =
        if (raw != null && raw.startsWith(SEAL_MARK)) sealer.open(raw.removePrefix(SEAL_MARK))?.let { decode(it).firstOrNull() } else decode(raw).firstOrNull()

    fun favorites(): List<Place> = stored("favorites", { it.favorites() }) { decode(prefs.getString("favorites", null)) }

    fun setFavorites(list: List<Place>) { if (!stores("favorites") { it.setFavorites(list) }) prefs.edit { putString("favorites", encode(list)) } }

    /** The saved places within [meters] of a point, nearest first (MT41): the grid index of SQLite when it is in use, else the whole list. */
    fun favoritesNear(lat: Double, lon: Double, meters: Double, limit: Int = 50): List<Place> =
        stored("favorites", { it.near(lat, lon, meters, limit) }) { favorites().map { it to Geo.distance(lat, lon, it.lat, it.lon) }.filter { it.second <= meters }.sortedBy { it.second }.take(limit).map { it.first } }

    /** Home and Work: one place each, [key] is "home" or "work". */
    fun special(key: String): Place? = readSpecial(prefs.getString("special_$key", null))

    fun setSpecial(key: String, place: Place?) = prefs.edit {
        if (place == null) remove("special_$key")
        else {
            val plain = encode(listOf(place))
            // Sealed when the switch is on; when the Keystore fails the place is kept as it is rather than lost.
            putString("special_$key", if (key in SEALED && on(MapsOption.EncryptSpecial)) sealer.seal(plain)?.let { SEAL_MARK + it } ?: plain else plain)
        }
    }

    /** Latitude, longitude and zoom of the last view, or null the first time. */
    fun view(): Triple<Double, Double, Double>? =
        if (prefs.contains("lat")) Triple(prefs.getFloat("lat", 0f).toDouble(), prefs.getFloat("lon", 0f).toDouble(), prefs.getFloat("zoom", 5f).toDouble()) else null

    fun setView(lat: Double, lon: Double, zoom: Double) = prefs.edit { putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).putFloat("zoom", zoom.toFloat()) }

    var useFile: Boolean
        get() = prefs.getBoolean("use_file", false)
        set(value) = prefs.edit { putBoolean("use_file", value) }

    /** The imported map in use, by file name (the one the first version kept is offline.mbtiles). */
    var fileName: String
        get() = prefs.getString("file_name", "offline.mbtiles") ?: "offline.mbtiles"
        set(value) = prefs.edit { putString("file_name", value) }

    var style: String
        get() = prefs.getString("style", "standard") ?: "standard"
        set(value) = prefs.edit { putString("style", value) }

    var hiking: Boolean
        get() = prefs.getBoolean("hiking", false)
        set(value) = prefs.edit { putBoolean("hiking", value) }

    var travel: Travel
        get() = Travel.entries.firstOrNull { it.name == prefs.getString("travel", null) } ?: Travel.Car
        set(value) = prefs.edit { putString("travel", value.name) }

    /** The public transport trip being followed (see [TransitResume]), or null. */
    var resumeTrip: String?
        get() = prefs.getString("transit_resume", null)
        set(value) = prefs.edit { if (value == null) remove("transit_resume") else putString("transit_resume", value) }

    /** Whether the public transport place of the selector is the one in use. */
    var transitMode: Boolean
        get() = prefs.getBoolean("transit_mode", false)
        set(value) = prefs.edit { putBoolean("transit_mode", value) }

    /** What is asked of the lines: changes, minutes on foot, kind of vehicle, first and last stretch. */
    var transitFilters: TransitFilters
        get() = TransitFilters.decode(prefs.getString("transit_filters", null))
        set(value) = prefs.edit { putString("transit_filters", value.encode()) }

    /** The favorite stops and lines of public transport, as they were left (at most [TransitMore.MAX_FAVS]). */
    var transitFavs: List<FavStop>
        get() = FavStop.decode(prefs.getString("transit_favs", null))
        set(value) = prefs.edit { putString("transit_favs", FavStop.encode(value.take(TransitMore.MAX_FAVS))) }

    /** One more request of the moving vehicles today: false (and nothing counted) when the day's share, [TransitMore.LIVE_DAY], is used. */
    fun useLive(today: Long = clock.day()): Boolean {
        val n = if (prefs.getLong("live_day", 0L) == today) prefs.getInt("live_n", 0) else 0
        if (n >= TransitMore.LIVE_DAY) return false
        prefs.edit { putLong("live_day", today).putInt("live_n", n + 1) }
        return true
    }

    /** One more request of the news page today: false (and nothing counted) when the day's share, [News.DAY], is used. */
    fun useNews(today: Long = clock.day()): Boolean {
        val n = if (prefs.getLong("news_day", 0L) == today) prefs.getInt("news_n", 0) else 0
        if (n >= News.DAY) return false
        prefs.edit { putLong("news_day", today).putInt("news_n", n + 1) }
        return true
    }

    /** The day (since 1970) of the last notification of the news, and when the news were last looked at for it (ms). */
    var newsNoteDay: Long
        get() = prefs.getLong("news_note_day", 0L)
        set(value) = prefs.edit { putLong("news_note_day", value) }

    var newsCheckedAt: Long
        get() = prefs.getLong("news_checked", 0L)
        set(value) = prefs.edit { putLong("news_checked", value) }

    /** The notices already told or seen (by key), so that only new ones are told. */
    var newsSeen: Set<String>
        get() = (prefs.getString("news_seen", null) ?: "").split('\n').filter { it.isNotEmpty() }.toSet()
        set(value) = prefs.edit { putString("news_seen", value.take(80).joinToString("\n")) }

    fun markNewsSeen(keys: List<String>) { newsSeen = (keys + newsSeen).toSet() }

    /** What is asked of a route besides the places (no highways, no ferries, the shortest...): [RouteOptions] flags, kept as they were left. */
    var routeFlags: Int
        get() = prefs.getInt("route_flags", 0)
        set(value) = prefs.edit { putInt("route_flags", value) }

    /** The numbers behind the times, the calories and the fuel: weight, speeds, extra time by car, consumption and price. */
    var tuning: RouteTuning
        get() = RouteTuning(
            prefs.getInt("tune_weight", 70).coerceIn(30, 200), prefs.getInt("tune_walk", 5).coerceIn(3, 7), prefs.getInt("tune_bike", 15).coerceIn(8, 35),
            prefs.getInt("tune_margin", 0).coerceIn(0, 50), prefs.getFloat("tune_fuel", 0f).toDouble().coerceIn(0.0, 40.0), prefs.getFloat("tune_price", 0f).toDouble().coerceIn(0.0, 20.0),
        )
        set(v) = prefs.edit { putInt("tune_weight", v.weightKg).putInt("tune_walk", v.walkKmh).putInt("tune_bike", v.bikeKmh).putInt("tune_margin", v.marginPct).putFloat("tune_fuel", v.litersPer100.toFloat()).putFloat("tune_price", v.price.toFloat()) }

    /** The way of travelling last used to go Home or to Work ([key] is "home" or "work"), or null the first time. */
    fun modeFor(key: String): Travel? = Travel.entries.firstOrNull { it.name == prefs.getString("mode_$key", null) }

    fun setModeFor(key: String, travel: Travel) = prefs.edit { putString("mode_$key", travel.name) }

    fun recentRoutes(): List<RecentRoute> = decodeRecentRoutes(prefs.getString("recent_routes", null))

    /** The newest first, no repeats, eight at most. */
    fun addRecentRoute(route: RecentRoute) = prefs.edit { putString("recent_routes", encodeRecentRoutes(listOf(route) + recentRoutes().filterNot { it.same(route) }.take(7))) }

    fun clearRecentRoutes() = prefs.edit { remove("recent_routes") }

    /** The room the kept tiles may take, in megabytes. */
    var cacheMb: Int
        get() = prefs.getInt("cache_mb", 120)
        set(value) = prefs.edit { putInt("cache_mb", value) }

    var servers: MapsServers
        get() = MapsServers(
            MapsServers.clean(prefs.getString("srv_search", "") ?: "").ifEmpty { MapsServers.DEFAULT_SEARCH },
            MapsServers.clean(prefs.getString("srv_route", "") ?: "").ifEmpty { MapsServers.DEFAULT_ROUTE },
            MapsServers.cleanTiles(prefs.getString("srv_tiles", "") ?: ""),
            MapsServers.clean(prefs.getString("srv_transit", "") ?: "").ifEmpty { Transit.DEFAULT },
            MapsServers.clean(prefs.getString("srv_route2", "") ?: ""),
        )
        set(value) = prefs.edit {
            putString("srv_search", if (value.search == MapsServers.DEFAULT_SEARCH) "" else value.search)
            putString("srv_route", if (value.route == MapsServers.DEFAULT_ROUTE) "" else value.route)
            putString("srv_tiles", value.tiles)
            putString("srv_transit", if (value.transit == Transit.DEFAULT) "" else value.transit)
            putString("srv_route2", value.route2)
        }

    fun recents(): List<String> = stored("recents", { it.recents() }) { runCatching { JSONArray(prefs.getString("recents", null) ?: "[]").let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList()) }

    /** The newest first, no repeats, ten at most. A count of how often each was searched is kept beside (see [recentsByUse]). */
    fun addRecent(query: String) {
        val hits = hits()
        hits[query.lowercase()] = (hits[query.lowercase()] ?: 0) + 1
        saveHits(hits)
        setRecents(listOf(query) + recents().filterNot { it.equals(query, true) }.take(9))
    }

    private fun hits(): MutableMap<String, Int> = runCatching {
        JSONObject(prefs.getString("recent_hits", null) ?: "{}").let { o -> o.keys().asSequence().associateWith { o.getInt(it) }.toMutableMap() }
    }.getOrDefault(mutableMapOf())

    private fun saveHits(hits: Map<String, Int>) = prefs.edit { putString("recent_hits", JSONObject(hits.entries.sortedByDescending { it.value }.take(40).associate { it.key to it.value }).toString()) }

    /** The searches by use: the ones made most often first, the newer ahead of the older among equals (the order of [recents] is the order of the time). */
    fun recentsByUse(): List<String> {
        val hits = hits()
        val list = recents()
        return list.withIndex().sortedByDescending { (i, q) -> (hits[q.lowercase()] ?: 1) * 2 + (list.size - i) }.map { it.value }
    }

    fun clearRecents() { prefs.edit { remove("recent_hits") }; setRecents(emptyList()) }

    fun removeRecent(query: String) { saveHits(hits().apply { remove(query.lowercase()) }); setRecents(recents().filterNot { it == query }) }

    fun setRecents(list: List<String>) { if (!stores("recents") { it.setRecents(list) }) prefs.edit { putString("recents", JSONArray(list).toString()) } }

    /** The height the sheet had last (0 peek, 1 half, 2 almost full). */
    var sheetLevel: Int
        get() = prefs.getInt("sheet_level", 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("sheet_level", value) }

    /** A thing shown once (the guide, the hint): true after [seen]. */
    fun seen(key: String) = prefs.getBoolean("seen_$key", false)

    fun setSeen(key: String) = prefs.edit { putBoolean("seen_$key", true) }

    /** How much the voice of the navigation says: 0 all, 1 the main turns, 2 only the vibration, 3 nothing. */
    var navVoice: Int
        get() = prefs.getInt("nav_voice", 0).coerceIn(0, 3)
        set(value) = prefs.edit { putInt("nav_voice", value) }

    /** The speed (km/h) above which the navigation warns, chosen by the user; 0 is no warning. */
    var speedLimit: Int
        get() = prefs.getInt("speed_limit", 0).coerceIn(0, 200)
        set(value) = prefs.edit { putInt("speed_limit", value) }

    /** The layer "My tracks" on the map. */
    var myTracks: Boolean
        get() = prefs.getBoolean("my_tracks", false)
        set(value) = prefs.edit { putBoolean("my_tracks", value) }

    /** Words kept for something named by a key: the label of a saved route ("r:<time>") or of a track ("t:<file>"), kept in [labels]; the name given to a track in [trackNames]. */
    fun labels(): Map<String, String> = words("labels")

    fun setLabel(key: String, text: String) = putWord("labels", key, text)

    fun trackNames(): Map<String, String> = words("track_names")

    fun setTrackName(file: String, text: String) = putWord("track_names", file, text)

    private fun words(name: String): Map<String, String> =
        runCatching { JSONObject(prefs.getString(name, null) ?: "{}").let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())

    private fun putWord(name: String, key: String, text: String) =
        prefs.edit { putString(name, JSONObject(words(name).filterKeys { it != key } + (if (text.isBlank()) emptyMap() else mapOf(key to text.trim().take(40)))).toString()) }

    /** The quick chips over the map, in order: "home", "work" and the [Nearby] kinds (see [QuickChips]). */
    var chips: List<String>
        get() = QuickChips.decode(prefs.getString("chips", null))
        set(value) = prefs.edit { putString("chips", QuickChips.encode(value)) }

    /** The sign of each list of saved places (the name of the list is the key); a list that has no place yet is there too. */
    fun listIcons(): Map<String, String> = stored("list_icons", { it.listIcons() }) { words("list_icons") }

    fun setListIcon(name: String, icon: String) { if (!stores("list_icons", full = false) { it.setListIcon(name, icon.trim().take(40)) }) putWord("list_icons", name, icon) }

    fun removeList(name: String) = setListIcon(name, "")

    /** The list [old] under the name [new] (a sign goes with it): false, and nothing changed, when [new] is empty or another list already has it. The new sign is written first, so a failure never loses it. */
    fun renameList(old: String, new: String): Boolean {
        val name = new.trim().take(30)
        val places = favorites()
        val icons = listIcons()
        if (name.isEmpty() || old.isBlank() || name == old) return name == old
        if ((places.map { it.category } + icons.keys).any { it != old && it.equals(name, true) }) return false
        setListIcon(name, icons[old] ?: "·")
        setFavorites(places.map { if (it.category == old) it.with(category = name) else it })
        removeList(old)
        return true
    }

    /** The places opened lately, the newest first: [Viewed.MAX] at most, kept only with the history on. */
    fun viewed(): List<Place> = stored("viewed", { it.viewed() }) { decode(prefs.getString("viewed", null)) }

    fun addViewed(place: Place) = setViewed(Viewed.add(viewed(), place))

    fun clearViewed() = setViewed(emptyList())

    private fun setViewed(list: List<Place>) { if (!stores("viewed") { it.setViewed(list) }) prefs.edit { putString("viewed", encode(list)) } }

    /** The price of a ticket for each agency of public transport, as the user wrote it (the name of the agency is the key). */
    fun fares(): Map<String, Double> = words("fares").mapNotNull { (k, v) -> Journey.amount(v)?.let { k to it } }.toMap()

    fun setFare(agency: String, amount: String) = putWord("fares", agency, if (Journey.amount(amount) == null) "" else amount.trim())

    /** The tolls the user declared for a way driven (the key is [Journey.tollKey]), as written; the last 30 ways are kept. */
    fun toll(key: String): String = words("tolls")[key].orEmpty()

    fun setToll(key: String, text: String) {
        putWord("tolls", key, text)
        val all = words("tolls")
        if (all.size > 30) prefs.edit { putString("tolls", JSONObject(all.entries.toList().takeLast(30).associate { it.key to it.value }).toString()) }
    }

    /** The currency written after the amounts of the costs: a few characters the user typed ("€", "CHF"), no conversion is ever made. */
    var currency: String
        get() = prefs.getString("currency", "") ?: ""
        set(value) = prefs.edit { putString("currency", value.trim().take(4)) }

    /** One more request to [service] today (MT30): only a number for the service, no address, no place. */
    fun countRequest(service: NetService, today: Long = clock.day()) {
        val n = if (prefs.getLong("cnt_${service.key}_day", 0L) == today) prefs.getInt("cnt_${service.key}_n", 0) else 0
        prefs.edit { putLong("cnt_${service.key}_day", today).putInt("cnt_${service.key}_n", n + 1).putInt("cnt_${service.key}_t", prefs.getInt("cnt_${service.key}_t", 0) + 1) }
    }

    /** For each service: the requests today and in all since the count was reset. */
    fun requestCounts(today: Long = clock.day()): List<Triple<NetService, Int, Int>> = NetService.entries.map {
        Triple(it, if (prefs.getLong("cnt_${it.key}_day", 0L) == today) prefs.getInt("cnt_${it.key}_n", 0) else 0, prefs.getInt("cnt_${it.key}_t", 0))
    }

    fun resetRequestCounts() = prefs.edit { NetService.entries.forEach { remove("cnt_${it.key}_day"); remove("cnt_${it.key}_n"); remove("cnt_${it.key}_t") } }

    fun savedRoutes(): List<SavedRoute> = decodeRoutes(prefs.getString("routes", null))

    fun setSavedRoutes(list: List<SavedRoute>) = prefs.edit { putString("routes", encodeRoutes(list)) }

    companion object {
        /** The mark of a place kept sealed, before the sealed text. */
        private const val SEAL_MARK = "enc1:"

        /** What may be sealed: the two places that say where you live and work. */
        private val SEALED = setOf("home", "work")

        fun encode(list: List<Place>): String = JSONArray().apply {
            list.forEach {
                put(JSONObject().put("n", it.name).put("la", it.lat).put("lo", it.lon).apply {
                    if (it.note.isNotEmpty()) put("no", it.note)
                    if (it.color != 0) put("co", it.color)
                    if (it.category.isNotEmpty()) put("ca", it.category)
                    if (it.kind.isNotEmpty()) put("k", it.kind)
                    if (it.phone.isNotEmpty()) put("ph", it.phone)
                    if (it.web.isNotEmpty()) put("wb", it.web)
                    if (it.mail.isNotEmpty()) put("em", it.mail)
                    if (it.hours.isNotEmpty()) put("oh", it.hours)
                })
            }
        }.toString()

        fun decode(json: String?): List<Place> = runCatching {
            val array = JSONArray(json ?: return emptyList())
            // One element that does not read is skipped, not the whole list: a list that came back empty would be written over the good places by the next save.
            (0 until array.length()).mapNotNull {
                runCatching {
                    array.getJSONObject(it).let { o ->
                        Place(
                            o.getString("n"), o.getDouble("la"), o.getDouble("lo"), kind = o.optString("k"), note = o.optString("no"), color = o.optInt("co"), category = o.optString("ca"),
                            phone = o.optString("ph"), web = o.optString("wb"), mail = o.optString("em"), hours = o.optString("oh"),
                        )
                    }
                }.getOrNull()
            }
        }.getOrDefault(emptyList())

        fun encodeRecentRoutes(list: List<RecentRoute>): String = JSONArray().apply {
            list.forEach { r ->
                put(JSONObject().put("t", r.travel.name).put("p", JSONArray(encode(r.stops))).apply { r.start?.let { put("s", JSONArray(encode(listOf(it)))) } })
            }
        }.toString()

        fun decodeRecentRoutes(json: String?): List<RecentRoute> = runCatching {
            val array = JSONArray(json ?: return emptyList())
            (0 until array.length()).mapNotNull { i ->
                runCatching {
                    val o = array.getJSONObject(i)
                    RecentRoute(
                        Travel.entries.firstOrNull { it.name == o.optString("t") } ?: Travel.Car,
                        o.optJSONArray("s")?.let { decode(it.toString()).firstOrNull() }, decode(o.getJSONArray("p").toString()),
                    )
                }.getOrNull()
            }.filter { it.stops.isNotEmpty() }
        }.getOrDefault(emptyList())

        fun encodeRoutes(list: List<SavedRoute>): String = JSONArray().apply {
            list.forEach { s ->
                put(
                    JSONObject().put("n", s.name).put("t", s.travel.name).put("at", s.at).put("m", s.route.meters).put("s", s.route.seconds).put("w", s.route.walkFrom)
                        .put("p", JSONArray().apply { s.route.points.forEach { put(JSONArray().put(round5(it.first)).put(round5(it.second))) } })
                        .put("st", JSONArray().apply {
                            s.route.steps.forEach { put(JSONArray().put(it.type).put(it.modifier).put(it.name).put(it.meters).put(round5(it.lat)).put(round5(it.lon)).put(it.exit).put(it.ref).put(it.flags).put(it.lanes)) }
                        }),
                )
            }
        }.toString()

        private fun round5(v: Double) = Math.round(v * 1e5) / 1e5

        fun decodeRoutes(json: String?): List<SavedRoute> = runCatching {
            val array = JSONArray(json ?: return emptyList())
            (0 until array.length()).mapNotNull { i -> runCatching {
                val o = array.getJSONObject(i)
                val p = o.getJSONArray("p")
                val st = o.optJSONArray("st") ?: JSONArray()
                val steps = List(st.length()) { k -> st.getJSONArray(k).let { Step(it.getString(0), it.getString(1), it.getString(2), it.getDouble(3), it.getDouble(4), it.getDouble(5), it.getInt(6), it.optString(7), it.optInt(8), it.optString(9)) } }
                val line = List(p.length()) { k -> p.getJSONArray(k).let { it.getDouble(0) to it.getDouble(1) } }
                SavedRoute(o.getString("n"), Travel.entries.firstOrNull { it.name == o.optString("t") } ?: Travel.Car, Route(line, o.getDouble("m"), o.getDouble("s"), steps, walkFrom = o.optInt("w", -1)), o.optLong("at"))
            }.getOrNull() }
        }.getOrDefault(emptyList())
    }
}
