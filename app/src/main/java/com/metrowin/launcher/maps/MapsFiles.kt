package com.metrowin.launcher.maps

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.Locale

/** The files the map writes and reads: favorites as GPX, KML or GeoJSON, a route or a track as GPX. Standard formats, so any other map app can open them. */
enum class PlaceFormat(val extension: String, val mime: String) { Gpx("gpx", "application/gpx+xml"), Kml("kml", "application/vnd.google-earth.kml+xml"), GeoJson("geojson", "application/geo+json") }

/** The XML reader for files that come from outside (MT87): documents are read without their type declaration, so no entity is ever resolved (nothing is fetched from a file or an address, no entity can swell). */
internal object SafeXml {
    fun parser(): XmlPullParser = Xml.newPullParser().also {
        runCatching { it.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        runCatching { it.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
    }
}

/** The names and notes that come in from a file (MT86): no control, joining or direction characters (a name that runs backwards or hides text), one space between words, at most [max] characters. */
internal object Names {
    fun clean(text: String, max: Int, lines: Boolean = false): String {
        val out = StringBuilder()
        var count = 0
        var space = false
        for (cp in text.codePoints().toArray()) {
            val type = Character.getType(cp)
            val blank = cp == ' '.code || cp == '\t'.code || type == Character.SPACE_SEPARATOR.toInt() || ((cp == '\n'.code || cp == '\r'.code) && !lines)
            if (cp == '\n'.code && lines) { out.append('\n'); count++; space = false }
            else if (blank) space = out.isNotEmpty() && !out.endsWith("\n")
            else if (type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt() || type == Character.PRIVATE_USE.toInt() || type == Character.UNASSIGNED.toInt() ||
                type == Character.LINE_SEPARATOR.toInt() || type == Character.PARAGRAPH_SEPARATOR.toInt() || type == Character.SURROGATE.toInt()) Unit
            else {
                if (space) { out.append(' '); count++; space = false }
                if (count >= max) break
                out.appendCodePoint(cp); count++
            }
        }
        return out.toString().trim()
    }
}

object MapsFiles {
    // The control characters (but tab and the line ends) are not allowed in XML 1.0: a file with one is not read by other apps.
    private fun esc(text: String) = text.filter { it >= ' ' || it == '\t' || it == '\n' || it == '\r' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun num(v: Double) = String.format(Locale.ROOT, "%.6f", v)

    fun exportPlaces(format: PlaceFormat, places: List<Place>): String = when (format) {
        PlaceFormat.Gpx -> buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MetroWinLauncher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
            places.forEach { append("<wpt lat=\"${num(it.lat)}\" lon=\"${num(it.lon)}\"><name>${esc(it.name)}</name>${if (it.note.isEmpty()) "" else "<desc>${esc(it.note)}</desc>"}</wpt>\n") }
            append("</gpx>\n")
        }
        PlaceFormat.Kml -> buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>\n")
            places.forEach { append("<Placemark><name>${esc(it.name)}</name>${if (it.note.isEmpty()) "" else "<description>${esc(it.note)}</description>"}<Point><coordinates>${num(it.lon)},${num(it.lat)}</coordinates></Point></Placemark>\n") }
            append("</Document></kml>\n")
        }
        PlaceFormat.GeoJson -> JSONObject().put("type", "FeatureCollection").put(
            "features",
            JSONArray().apply {
                places.forEach {
                    put(
                        JSONObject().put("type", "Feature").put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(it.lon).put(it.lat)))
                            .put("properties", JSONObject().put("name", it.name).apply { if (it.note.isNotEmpty()) put("description", it.note) }),
                    )
                }
            },
        ).toString(2)
    }

    /** The places of a file in any of the three formats (found from what the text looks like), without the ones that are not on Earth. */
    fun importPlaces(text: String): List<Place> {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        val found = runCatching {
            when {
                t.startsWith("{") -> geoJson(t)
                t.contains("<kml", true) -> kml(t)
                else -> gpx(t)
            }
        }.getOrDefault(emptyList())
        return found.filter { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }.take(2000)
            .map { it.with(name = Names.clean(it.name, 80).ifEmpty { "·" }, note = Names.clean(it.note, 300, lines = true)) }
    }

    private fun geoJson(text: String): List<Place> {
        val root = JSONObject(text)
        val features = if (root.optString("type") == "FeatureCollection") root.getJSONArray("features") else JSONArray().put(root)
        // One feature that does not read (short coordinates) is skipped, not the whole file; a JSON null is no text (optString would give "null").
        fun text(p: JSONObject?, key: String) = if (p == null || p.isNull(key)) "" else p.optString(key)
        return (0 until features.length()).mapNotNull { i ->
            runCatching {
                val f = features.getJSONObject(i)
                val g = f.optJSONObject("geometry") ?: return@runCatching null
                if (g.optString("type") != "Point") return@runCatching null
                val c = g.getJSONArray("coordinates")
                val p = f.optJSONObject("properties")
                // The saved places of Google Takeout are GeoJSON with "Title" and, for a business, "Location" with its name and address.
                val place = p?.optJSONObject("Location")
                val name = text(p, "name").ifBlank { text(p, "Title") }.ifBlank { text(place, "Business Name") }
                Place(name.ifBlank { "·" }.take(80), c.getDouble(1), c.getDouble(0), note = text(p, "description").ifBlank { text(place, "Address") }.take(300))
            }.getOrNull()
        }
    }

    private fun kml(text: String): List<Place> {
        val out = ArrayList<Place>()
        val p = SafeXml.parser().apply { setInput(StringReader(text)) }
        var name = ""
        var note = ""
        var inPoint = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                "Placemark" -> { name = ""; note = ""; inPoint = false }
                "name" -> name = p.nextText()
                "description" -> note = p.nextText()
                "Point" -> inPoint = true
                "coordinates" -> if (inPoint) {
                    val c = p.nextText().trim().split(',')
                    val lon = c.getOrNull(0)?.toDoubleOrNull()
                    val lat = c.getOrNull(1)?.toDoubleOrNull()
                    if (lat != null && lon != null) out.add(Place(name.ifBlank { "·" }.take(80), lat, lon, note = note.take(300)))
                }
            } else if (p.eventType == XmlPullParser.END_TAG && p.name == "Point") inPoint = false
        }
        return out
    }

    private fun gpx(text: String): List<Place> {
        val out = ArrayList<Place>()
        val p = SafeXml.parser().apply { setInput(StringReader(text)) }
        var lat: Double? = null
        var lon: Double? = null
        var name = ""
        var note = ""
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                "wpt" -> { lat = p.getAttributeValue(null, "lat")?.toDoubleOrNull(); lon = p.getAttributeValue(null, "lon")?.toDoubleOrNull(); name = ""; note = "" }
                "name" -> if (lat != null) name = p.nextText()
                "desc" -> if (lat != null) note = p.nextText()
            } else if (p.eventType == XmlPullParser.END_TAG && p.name == "wpt") {
                val la = lat
                val lo = lon
                if (la != null && lo != null) out.add(Place(name.ifBlank { "·" }.take(80), la, lo, note = note.take(300)))
                lat = null; lon = null
            }
        }
        return out
    }

    /** A route or a track as a GPX line; [times] (epoch ms, one for each point) go in when the line is a track that was recorded. */
    fun lineGpx(name: String, points: List<Pair<Double, Double>>, times: List<Long>? = null): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MetroWinLauncher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>${esc(name)}</name><trkseg>\n")
        points.forEachIndexed { i, p -> append(trackPoint(p.first, p.second, times?.getOrNull(i))) }
        append("</trkseg></trk>\n</gpx>\n")
    }

    fun trackPoint(lat: Double, lon: Double, time: Long?, ele: Double? = null): String =
        "<trkpt lat=\"${num(lat)}\" lon=\"${num(lon)}\">${ele?.let { String.format(Locale.ROOT, "<ele>%.1f</ele>", it) }.orEmpty()}${time?.let { "<time>${java.time.Instant.ofEpochMilli(it)}</time>" }.orEmpty()}</trkpt>\n"

    /**
     * A route as GPX: the stops (start, through, end) as a route with its named points, then the line as a track. Another map app finds both: the
     * stops to plan again, the track to draw.
     */
    fun routeGpx(name: String, points: List<Pair<Double, Double>>, stops: List<Place>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MetroWinLauncher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        if (stops.size >= 2) {
            append("<rte><name>${esc(name)}</name>\n")
            stops.forEach { append("<rtept lat=\"${num(it.lat)}\" lon=\"${num(it.lon)}\"><name>${esc(it.name)}</name></rtept>\n") }
            append("</rte>\n")
        }
        append("<trk><name>${esc(name)}</name><trkseg>\n")
        points.forEach { append(trackPoint(it.first, it.second, null)) }
        append("</trkseg></trk>\n</gpx>\n")
    }

    /** The points of the first track of a GPX file, or of its route when it has no track (a file cut short by the end of a recording is read as far as it goes). */
    fun linePoints(text: String): List<Pair<Double, Double>> = read(false) { setInput(StringReader(text)) }

    /** The same from a stream: with [strict] a file over [MapsTracks.MAX_FILE_BYTES] or [MapsTracks.MAX_POINTS] points raises [GpxTooBig]. */
    fun linePoints(input: java.io.InputStream, strict: Boolean = true): List<Pair<Double, Double>> = read(strict) { setInput(BoundedStream(input), null) }

    /** A GPX on the phone, read from the disk a piece at a time. */
    fun linePoints(file: java.io.File): List<Pair<Double, Double>> =
        // A sealed recording (the option of the encryption) is opened first: read as text it would be a line of nothing.
        if (SealedFiles.isSealed(file)) SealedFiles.read(file)?.let { linePoints(it) }.orEmpty() else file.inputStream().buffered().use { linePoints(it, strict = false) }

    private fun read(strict: Boolean, open: org.xmlpull.v1.XmlPullParser.() -> Unit): List<Pair<Double, Double>> {
        val track = ArrayList<Pair<Double, Double>>()
        val route = ArrayList<Pair<Double, Double>>()
        runCatching {
            val p = SafeXml.parser().apply(open)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && (p.name == "trkpt" || p.name == "rtept")) {
                    val la = p.getAttributeValue(null, "lat")?.toDoubleOrNull()
                    val lo = p.getAttributeValue(null, "lon")?.toDoubleOrNull()
                    if (la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0) (if (p.name == "trkpt") track else route).add(la to lo)
                    if (track.size + route.size > MapsTracks.MAX_POINTS) throw GpxTooBig()
                }
            }
        }.onFailure { if (strict && it is GpxTooBig) throw it }
        return track.ifEmpty { route }
    }

    fun lengthOf(points: List<Pair<Double, Double>>): Double = (1 until points.size).sumOf { Geo.distance(points[it - 1].first, points[it - 1].second, points[it].first, points[it].second) }
}
