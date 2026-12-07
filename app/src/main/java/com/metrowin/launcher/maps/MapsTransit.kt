package com.metrowin.launcher.maps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.Locale

/** A stop of a public transport trip: [at] is the time (ms) the vehicle comes or goes there, [sched] the time of the timetable (the same when nothing is known live). */
internal class TStop(val name: String, val id: String, val lat: Double, val lon: Double, val at: Long, val sched: Long, val tz: String = "")

/** One stretch of a trip: on foot, by bike, by car or on a line. [color] is the color of the line (the answer's, or one by the kind of vehicle). */
internal class TLeg(
    val mode: String, val from: TStop, val to: TStop, val start: Long, val end: Long, val schedStart: Long, val realTime: Boolean, val line: String, val head: String,
    val agency: String, val color: Int, val points: List<Pair<Double, Double>>, val via: List<TStop>, val cancelled: Boolean,
    /** The site of the company, the page where it sells tickets and the page of the line (each empty when the feed gives none); whether a wheelchair can ride: 1 yes, -1 no, 0 the feed does not say. */
    val agencyUrl: String = "", val fareUrl: String = "", val routeUrl: String = "", val access: Int = 0,
) {
    val onLine get() = mode !in SELF
    val delayMin get() = if (realTime && schedStart > 0) Math.round((start - schedStart) / 60_000.0).toInt() else 0

    companion object { private val SELF = setOf("WALK", "BIKE", "CAR", "RENTAL", "CAR_PARKING", "CAR_DROPOFF") }
}

/** A trip: when it starts and ends (ms), its duration in seconds, the changes and the stretches. */
internal class TItin(val start: Long, val end: Long, val seconds: Int, val transfers: Int, val legs: List<TLeg>) {
    /** The minutes the first vehicle is late (live data only), 0 when on time or unknown. */
    val delayMin get() = legs.firstOrNull { it.onLine }?.delayMin ?: 0
}

/** The answer to a search: the trips and the cursors to ask for the ones after or before. No trips means no data for the place and time. */
internal class TPlan(val itins: List<TItin>, val next: String, val prev: String)

/** A vehicle that leaves a stop. */
internal class TDeparture(
    val line: String, val head: String, val mode: String, val color: Int, val at: Long, val sched: Long, val realTime: Boolean, val cancelled: Boolean,
    val agency: String = "", val agencyUrl: String = "", val routeUrl: String = "", val access: Int = 0, val tz: String = "",
) {
    val delayMin get() = if (realTime) Math.round((at - sched) / 60_000.0).toInt() else 0
}

/** A stop near a point with the lines that call there. */
/** A stop on the map: its name, the id to ask the table of departures with, and where it is. */
internal class MapStop(val name: String, val id: String, val lat: Double, val lon: Double, val kind: Int = 0)

internal class TNear(val stop: TStop, val meters: Double, val lines: List<Pair<String, Int>>)

/** What is asked of the lines: the changes at most (-1 any), the minutes to walk (or ride) at the ends at most (0 the server's), the kind of vehicle, the first and last stretch, and the wheelchair (0 any, 1 only what the feed does not say is closed to it). */
data class TransitFilters(val transfers: Int = -1, val walkMin: Int = 0, val modes: Int = 0, val first: Int = 0, val last: Int = 0, val access: Int = 0) {
    fun encode() = listOf(transfers, walkMin, modes, first, last, access).joinToString(",")

    companion object {
        val TRANSFERS = listOf(-1, 0, 1, 2)
        val WALK = listOf(0, 5, 10, 15, 30)
        // Train takes every rail kind (the suburban lines of a city are SUBURBAN); the last three are the ferry, the long-distance coach and the cable lines.
        val MODES = listOf(
            "", "HIGHSPEED_RAIL,LONG_DISTANCE,NIGHT_RAIL,REGIONAL_FAST_RAIL,REGIONAL_RAIL,SUBURBAN,RAIL", "BUS", "SUBWAY", "TRAM", "FERRY", "COACH", "FUNICULAR,CABLE_CAR,GONDOLA,AERIAL_LIFT",
        )
        val FIRST = listOf("WALK", "BIKE", "CAR")
        val LAST = listOf("WALK", "BIKE")

        fun decode(text: String?): TransitFilters {
            val n = text.orEmpty().split(',').map { it.trim().toIntOrNull() }
            fun at(i: Int, ok: Boolean) = n.getOrNull(i)?.takeIf { ok }
            return TransitFilters(
                n.getOrNull(0)?.takeIf { it in TRANSFERS } ?: -1, n.getOrNull(1)?.takeIf { it in WALK } ?: 0, at(2, n.getOrNull(2) in MODES.indices) ?: 0,
                at(3, n.getOrNull(3) in FIRST.indices) ?: 0, at(4, n.getOrNull(4) in LAST.indices) ?: 0, n.getOrNull(5)?.takeIf { it == 1 } ?: 0,
            )
        }
    }
}

/**
 * Public transport from Transitous (an open service of the community built on MOTIS 2, no key, no account) or a MOTIS server of your own. Every request carries
 * [userAgent] (the name, the version and a contact, as the service asks), one request is made for each thing the user does, and the answers are kept five minutes.
 */
internal object Transit {
    const val DEFAULT = "https://api.transitous.org"
    const val SOURCES = "https://transitous.org/sources"

    /** The contact the service asks for in every request: change it here. */
    const val CONTACT = "https://github.com/developerkenshi-coder/MetroWinLauncher"

    fun userAgent(version: String) = "MetroWinLauncher/$version (+$CONTACT)"

    @Volatile private var agent: String? = null

    /** The name sent with a request, made once: asking the package manager at each request is a call to another process. */
    fun userAgent(context: Context): String = agent ?: userAgent(runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0").also { agent = it }

    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val STOP_RADIUS = 400
    private val cache = AnswerCache(24, 5 * 60_000L)
    private val gate = RateGate(300)

    private fun enc(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun at(lat: Double, lon: Double) = String.format(Locale.ROOT, "%.6f,%.6f", lat, lon)

    /**
     * The trips from one point to another. [time] is the moment (ms) to leave, or to arrive with [arriveBy]; null is now (no time in the address, so the same search
     * is the same address and the answer kept is used). [cursor] is the one an answer gave to go to the trips after or before. [walkKmh] is the pace on foot.
     */
    fun planUrl(server: String, from: Place, to: Place, time: Long?, arriveBy: Boolean, f: TransitFilters, walkKmh: Int, cursor: String? = null, count: Int = 5): String {
        val first = TransitFilters.FIRST[f.first]
        val parts = listOfNotNull(
            "fromPlace=" + at(from.lat, from.lon), "toPlace=" + at(to.lat, to.lon),
            time?.let { "time=" + enc(Instant.ofEpochMilli(it - it % 60_000).toString()) }, "arriveBy=true".takeIf { arriveBy && time != null },
            "numItineraries=$count", "pedestrianSpeed=" + String.format(Locale.ROOT, "%.2f", walkKmh / 3.6),
            "maxTransfers=${f.transfers}".takeIf { f.transfers >= 0 }, TransitFilters.MODES[f.modes].takeIf { it.isNotEmpty() }?.let { "transitModes=$it" },
            "preTransitModes=$first".takeIf { f.first != 0 }, "postTransitModes=${TransitFilters.LAST[f.last]}".takeIf { f.last != 0 },
            "maxPreTransitTime=${f.walkMin * 60}".takeIf { f.walkMin > 0 }, "maxPostTransitTime=${f.walkMin * 60}".takeIf { f.walkMin > 0 },
            "pedestrianProfile=WHEELCHAIR".takeIf { f.access == 1 }, cursor?.let { "pageCursor=" + enc(it) },
        )
        return "$server/api/v1/plan?" + parts.joinToString("&")
    }

    fun departuresUrl(server: String, stopId: String, count: Int = 12) = "$server/api/v5/stoptimes?stopId=${enc(stopId)}&n=$count"

    fun nearUrl(server: String, lat: Double, lon: Double, radius: Int = STOP_RADIUS) = "$server/api/v5/stoptimes?center=${at(lat, lon)}&radius=$radius&n=40"

    /** The runs of a stop that have already gone (the feed may not keep them). */
    fun pastUrl(server: String, stopId: String, count: Int = 40) = "${departuresUrl(server, stopId, count)}&direction=EARLIER"

    /** The last runs of a stop before [end] (ms): the one at the end of the list is the last of the day. */
    fun lastUrl(server: String, stopId: String, end: Long, count: Int = 60) =
        "${departuresUrl(server, stopId, count)}&time=${enc(Instant.ofEpochMilli(end - end % 60_000).toString())}&arriveBy=true"

    /** The stretches between stops that are on the way in the box ([south], [west], [north], [east]) from [start] to [end] (ms), for the map of moving vehicles. */
    fun tripsUrl(server: String, south: Double, west: Double, north: Double, east: Double, start: Long, end: Long, zoom: Int) =
        "$server/api/v5/map/trips?min=${at(south, west)}&max=${at(north, east)}&startTime=${enc(Instant.ofEpochMilli(start - start % 1000).toString())}" +
            "&endTime=${enc(Instant.ofEpochMilli(end - end % 1000).toString())}&zoom=$zoom"

    /** The stops inside a box (south, west, north, east): what the button of the stops draws on the map. */
    fun stopsUrl(server: String, south: Double, west: Double, north: Double, east: Double) = "$server/api/v1/map/stops?min=${at(south, west)}&max=${at(north, east)}"

    /** The stops of an answer of [stopsUrl]: the most important first, at most [MAX_STOPS] (a box of a city holds thousands). */
    fun parseStops(json: String): List<MapStop>? = runCatching {
        val a = org.json.JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("stopId").isNotEmpty() && it.has("lat") && it.has("lon") }
            .sortedByDescending { it.optDouble("importance", 0.0) }.take(MAX_STOPS)
            .map { MapStop(it.optString("name").take(60), it.getString("stopId"), it.getDouble("lat"), it.getDouble("lon"), kindOf(it.optJSONArray("modes"))) }
    }.getOrNull()

    const val MAX_STOPS = 150

    /** The kind of a stop by its modes: 1 train, 2 metro, 3 tram, 0 the rest (bus and others); the train wins over the metro, the metro over the tram. */
    internal fun kindOf(modes: org.json.JSONArray?): Int {
        val m = (0 until (modes?.length() ?: 0)).map { modes!!.optString(it) }
        return when {
            m.any { it.contains("RAIL") || it == "LONG_DISTANCE" } -> 1
            m.any { it == "SUBWAY" } -> 2
            m.any { it == "TRAM" } -> 3
            else -> 0
        }
    }

    /** Whether the answer to [url] is kept (a request now costs nothing: the news page counts only what it asks of the server). */
    fun cached(url: String) = cache.get(url) != null

    /** Blocking. The text of an answer for an address made by this object, kept five minutes; null when the server cannot be reached. */
    fun fetch(url: String, server: String, agent: String): String? = get(url, server, agent)

    /** Blocking. The text of the answer, or null when the server cannot be reached. */
    fun getRaw(url: String, server: String, agent: String): String? = get(url, server, agent)

    private fun get(url: String, server: String, agent: String): String? {
        cache.get(url)?.let { return it }
        val host = runCatching { java.net.URL(server).host }.getOrDefault("")
        // A short gap between requests (the favourites ask up to eight in a row), and only an answer that reads as JSON is kept for the five minutes.
        return NetCore.call(NetService.Transit, url, setOf(host), MAX_BYTES, agent, gate = gate)?.also { if (NetCore.looksJson(it)) cache.put(url, it) }
    }

    /** Blocking. The vehicles' stretches of an answer of [tripsUrl]: big and gone in a minute, so it is not kept in the cache. */
    fun trips(url: String, server: String, agent: String): String? {
        val host = runCatching { java.net.URL(server).host }.getOrDefault("")
        return NetCore.call(NetService.Transit, url, setOf(host), 3 * MAX_BYTES / 2, agent)
    }

    /** Whether a wheelchair can ride, as the feed says: 1 yes, -1 no, 0 not said. */
    fun access(text: String?): Int = when {
        text == null -> 0
        text.startsWith("NOT") -> -1
        text == "ACCESSIBLE" -> 1
        else -> 0
    }

    /** An address of a site to open, only when it is a web one (the feeds give plain text). */
    fun web(text: String?): String = text.orEmpty().trim().takeIf { it.startsWith("https://") || it.startsWith("http://") }?.take(300).orEmpty()

    /** Blocking. The plan (empty when the zone has no data), or null when the server could not be reached or its answer is not one. */
    fun plan(url: String, server: String, agent: String): TPlan? = get(url, server, agent)?.let { parsePlan(it) ?: run { NetCore.badFormat(); null } }

    fun departures(url: String, server: String, agent: String): List<TDeparture>? = get(url, server, agent)?.let(::parseDepartures)

    fun near(url: String, server: String, agent: String, lat: Double, lon: Double): List<TNear>? = get(url, server, agent)?.let { parseNear(it, lat, lon) }

    internal fun ms(text: String?): Long = if (text.isNullOrEmpty()) 0L else timeMs(text) ?: 0L

    private fun stop(o: JSONObject, arrival: Boolean): TStop {
        val live = ms(o.optString(if (arrival) "arrival" else "departure"))
        val sched = ms(o.optString(if (arrival) "scheduledArrival" else "scheduledDeparture"))
        return TStop(o.optString("name").take(80), o.optString("stopId"), o.getDouble("lat"), o.getDouble("lon"), if (live > 0) live else sched, if (sched > 0) sched else live, o.optString("tz").take(40))
    }

    /** The color of a line: the one the feed gives, or one by the vehicle when it gives none. */
    fun colorOf(mode: String, hex: String?): Int {
        hex?.trim()?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16)?.let { return it or 0xFF000000.toInt() }
        return when (mode) {
            "SUBWAY" -> MapsStyle.Magenta
            "BUS", "COACH" -> MapsStyle.Cobalt
            "TRAM" -> MapsStyle.Red
            "FERRY" -> MapsStyle.Cyan
            "WALK", "BIKE", "CAR" -> 0xFF8A8A8A.toInt()
            else -> MapsStyle.Green
        }
    }

    /** The lines decoded lately, by their text: the vehicles' stretches come again and again in the answers of a minute apart (and a trip asked twice has the same legs). */
    private val decoded = object : LinkedHashMap<String, List<Pair<Double, Double>>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Pair<Double, Double>>>?) = size > 256
    }

    /** How many lines were really decoded (not found kept): the test counts them. */
    @Volatile var decodes = 0
        private set

    /** A line of an encoded polyline (Google's format) with [precision] digits: the points as latitude, longitude. Called off the main thread (the answers are read there); the list is kept and shared, never changed. */
    fun decode(text: String, precision: Int): List<Pair<Double, Double>> {
        val key = "$precision|$text"
        synchronized(decoded) { decoded[key] }?.let { return it }
        return decodeNow(text, precision).also { synchronized(decoded) { decoded[key] = it; decodes++ } }
    }

    private fun decodeNow(text: String, precision: Int): List<Pair<Double, Double>> {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = ArrayList<Pair<Double, Double>>()
        var i = 0
        var lat = 0L
        var lon = 0L
        fun next(): Long {
            var shift = 0
            var result = 0L
            while (true) {
                val b = text[i++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        }
        while (i < text.length) {
            lat += next()
            lon += next()
            out.add(lat / factor to lon / factor)
        }
        return out
    }

    /**
     * The points of a line that make sense for a stretch from [from] to [to]: a feed can give a line with a point at (0, 0) or the like (seen for the 222 of Milan, which ran
     * to the Gulf of Guinea and back), so what lies farther than 50 km plus twice the way between the two stops from both is left out.
     */
    internal fun sane(points: List<Pair<Double, Double>>, from: TStop, to: TStop): List<Pair<Double, Double>> = points.filter { near(it.first, it.second, from, to) }

    /** The same for a stop between the two: one with a place far from both (a feed that gave 0, 0) is not drawn nor counted. */
    private fun near(lat: Double, lon: Double, from: TStop, to: TStop): Boolean {
        val limit = 50_000.0 + 2 * Geo.distance(from.lat, from.lon, to.lat, to.lon)
        return Geo.distance(lat, lon, from.lat, from.lon) <= limit || Geo.distance(lat, lon, to.lat, to.lon) <= limit
    }

    private fun leg(o: JSONObject): TLeg {
        val mode = o.optString("mode")
        val geometry = o.optJSONObject("legGeometry")
        val via = o.optJSONArray("intermediateStops")
        val from = stop(o.getJSONObject("from"), false)
        val to = stop(o.getJSONObject("to"), true)
        return TLeg(
            mode, from, to, ms(o.optString("startTime")), ms(o.optString("endTime")), ms(o.optString("scheduledStartTime")), o.optBoolean("realTime"),
            o.optString("routeShortName").ifBlank { o.optString("displayName") }.take(20), o.optString("headsign").take(60), o.optString("agencyName").take(60),
            colorOf(mode, o.optString("routeColor")),
            geometry?.let { sane(decode(it.optString("points"), it.optInt("precision", 7)), from, to) }?.takeIf { it.size > 1 } ?: listOf(from.lat to from.lon, to.lat to to.lon),
            List(via?.length() ?: 0) { stop(via!!.getJSONObject(it), true) }.filter { near(it.lat, it.lon, from, to) }, o.optBoolean("cancelled"),
            web(o.optString("agencyUrl")), web(o.optString("agencyFareUrl")), web(o.optString("routeUrl")), access(o.optString("wheelchairAccessible").ifEmpty { null }),
        )
    }

    /** The trips of an answer of the service; null when the text is not one. A trip with no stretch is left out. */
    fun parsePlan(json: String): TPlan? = runCatching {
        val root = JSONObject(json)
        val list = root.getJSONArray("itineraries")
        // One trip that is not written as expected is left out, the others stay (MT32).
        val itins = (0 until list.length()).mapNotNull { i ->
            runCatching {
                val o = list.getJSONObject(i)
                val legs = o.getJSONArray("legs").let { a -> List(a.length()) { leg(a.getJSONObject(it)) } }
                if (legs.isEmpty()) null else TItin(ms(o.optString("startTime")), ms(o.optString("endTime")), o.optInt("duration"), o.optInt("transfers"), legs)
            }.getOrNull()
        }
        TPlan(itins, root.optString("nextPageCursor"), root.optString("previousPageCursor"))
    }.getOrNull()

    private fun departure(o: JSONObject): TDeparture {
        val place = o.getJSONObject("place")
        val live = ms(place.optString("departure").ifEmpty { place.optString("arrival") })
        val sched = ms(place.optString("scheduledDeparture").ifEmpty { place.optString("scheduledArrival") })
        val mode = o.optString("mode")
        return TDeparture(
            o.optString("routeShortName").ifBlank { o.optString("displayName") }.take(20), o.optString("headsign").take(60), mode, colorOf(mode, o.optString("routeColor")),
            if (live > 0) live else sched, if (sched > 0) sched else live, o.optBoolean("realTime"), place.optBoolean("cancelled") || o.optBoolean("cancelled"),
            o.optString("agencyName").take(60), web(o.optString("agencyUrl")), web(o.optString("routeUrl")), access(o.optString("wheelchairAccessible").ifEmpty { null }), place.optString("tz").take(40),
        )
    }

    fun parseDepartures(json: String): List<TDeparture>? = runCatching {
        val a = JSONObject(json).getJSONArray("stopTimes")
        (0 until a.length()).mapNotNull { runCatching { departure(a.getJSONObject(it)) }.getOrNull() }.sortedBy { it.at }
    }.getOrNull()

    /** The stops of an answer around ([lat], [lon]), nearest first, each with the lines that call there. */
    fun parseNear(json: String, lat: Double, lon: Double): List<TNear>? = runCatching {
        val a = JSONObject(json).getJSONArray("stopTimes")
        val groups = LinkedHashMap<String, Pair<TStop, MutableMap<Pair<String, String>, Int>>>()
        for (i in 0 until a.length()) {
            // One run that does not read is left out, not the whole answer (parseDepartures does the same).
            runCatching {
                val o = a.getJSONObject(i)
                val place = o.getJSONObject("place")
                val id = place.optString("stopId")
                val d = departure(o)
                val entry = groups.getOrPut(id) { stop(place, false) to LinkedHashMap() }
                if (d.line.isNotEmpty()) entry.second.putIfAbsent(d.line to d.agency, d.color)
            }
        }
        groups.values.map { (s, lines) -> TNear(s, Geo.distance(lat, lon, s.lat, s.lon), TransitLogic.named(lines)) }.sortedBy { it.meters }.take(12)
    }.getOrNull()

    /** The text of a delay: "+3" minutes, empty when on time or not known. */
    fun delayText(min: Int) = if (min >= 1) "+$min" else if (min <= -1) "$min" else ""
}
