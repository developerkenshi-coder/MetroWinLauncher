package com.metrowin.launcher.maps

import android.content.Context
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.StringReader
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** An instant as a file writes it: "...Z", or with an offset ("+01:00"); null when it is neither. */
internal fun timeMs(text: String): Long? =
    runCatching { Instant.parse(text).toEpochMilli() }.recoverCatching { java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

/** A point of a track: where, when (epoch ms) and how high, the last two when the file has them. */
internal class TrackPoint(val lat: Double, val lon: Double, val time: Long? = null, val ele: Double? = null) {
    val pair get() = lat to lon
}

/** What a track says about the trip (T78). Heights and speeds are null or zero when the file has no times or no heights. */
internal class TrackStats(
    val meters: Double, val movingSeconds: Double, val totalSeconds: Double, val avgKmh: Double, val maxKmh: Double, val up: Double, val down: Double, val hasHeights: Boolean,
    /** A km/h value and a height for about [SERIES] places along the track, for the two graphs. */
    val speeds: List<Double>, val heights: List<Double>,
)

/** A file over the limits of [MapsTracks]: too many bytes or too many points. */
internal class GpxTooBig : Exception("GPX over the limit")

/** The stream of a file that stops (with [GpxTooBig]) after [MapsTracks.MAX_FILE_BYTES]. */
internal class BoundedStream(input: InputStream, private val limit: Long = MapsTracks.MAX_FILE_BYTES) : FilterInputStream(input) {
    private var total = 0L

    override fun read(): Int = super.read().also { if (it >= 0 && ++total > limit) throw GpxTooBig() }

    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { total += it; if (total > limit) throw GpxTooBig() } }
}

/** A track as the lists show it: the picture of its line, its length and when it was made. */
internal class TrackInfo(val file: File, val thumb: List<Pair<Float, Float>>, val meters: Double, val startMs: Long?, val seconds: Double)

/** Tracks and their arithmetic (T76 to T84), all pure but the files at the end. */
internal object MapsTracks {
    const val SERIES = 80
    private const val MOVING_MS = 0.5
    private const val MAX_GAP_S = 60.0
    /** The most a GPX may hold: more points than this is a file made for something else, and drawing it would stop the phone. */
    const val MAX_POINTS = 200_000
    const val MAX_FILE_BYTES = 30L * 1024 * 1024

    /** The points of a GPX with their times and heights: the first track with all its segments, or the route when there is no track. */
    fun parse(text: String): List<TrackPoint> = read(false) { setInput(StringReader(text)) }

    /** The same, read from a stream (nothing of the file is kept whole in memory); with [strict] a file over [MAX_FILE_BYTES] or [MAX_POINTS] points raises [GpxTooBig], otherwise what was read is returned. */
    fun parse(input: InputStream, strict: Boolean = true): List<TrackPoint> = read(strict) { setInput(BoundedStream(input), null) }

    /** A GPX on the phone (a recording): read as far as it goes, a file cut short by the end of a recording is no error. */
    fun parse(file: File): List<TrackPoint> =
        if (SealedFiles.isSealed(file)) SealedFiles.read(file)?.let { parse(it) }.orEmpty() else file.inputStream().buffered().use { parse(it, strict = false) }

    private fun read(strict: Boolean, open: XmlPullParser.() -> Unit): List<TrackPoint> {
        val track = ArrayList<TrackPoint>()
        val route = ArrayList<TrackPoint>()
        runCatching {
            val p = SafeXml.parser().apply(open)
            var into: ArrayList<TrackPoint>? = null
            var lat = 0.0
            var lon = 0.0
            var time: Long? = null
            var ele: Double? = null
            var tracks = 0
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG) when (p.name) {
                    "trk" -> tracks++
                    "trkpt", "rtept" -> {
                        val la = p.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        val lo = p.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        into = if (la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0 && (p.name == "rtept" || tracks <= 1)) (if (p.name == "trkpt") track else route) else null
                        lat = la ?: 0.0; lon = lo ?: 0.0; time = null; ele = null
                    }
                    "time" -> if (into != null) time = timeMs(p.nextText().trim())
                    "ele" -> if (into != null) ele = p.nextText().trim().toDoubleOrNull()
                } else if (p.eventType == XmlPullParser.END_TAG && (p.name == "trkpt" || p.name == "rtept")) {
                    into?.add(TrackPoint(lat, lon, time, ele))
                    into = null
                    if (track.size + route.size > MAX_POINTS) throw GpxTooBig()
                }
            }
        }.onFailure { if (strict && it is GpxTooBig) throw it }
        return track.ifEmpty { route }
    }

    /** A track as GPX, with the times and heights it has. */
    fun write(name: String, points: List<TrackPoint>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MetroWinLauncher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>${name.replace("&", "&amp;").replace("<", "&lt;")}</name><trkseg>\n")
        points.forEach { append(MapsFiles.trackPoint(it.lat, it.lon, it.time, it.ele)) }
        append("</trkseg></trk>\n</gpx>\n")
    }

    fun meters(points: List<TrackPoint>): Double = (1 until points.size).sumOf { Geo.distance(points[it - 1].lat, points[it - 1].lon, points[it].lat, points[it].lon) }

    /**
     * The numbers of a trip: the time spent moving (a pause with no movement, or a gap of over a minute, does not count), the average speed over it, the top
     * speed (averaged over three readings, so a jump of the GPS is not the top speed), and the climb and the descent from the heights smoothed over seven readings.
     */
    fun stats(points: List<TrackPoint>): TrackStats {
        val meters = meters(points)
        var moving = 0.0
        var movedMeters = 0.0
        val speeds = ArrayList<Double>()
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val dt = if (a.time != null && b.time != null) (b.time - a.time) / 1000.0 else 0.0
            val d = Geo.distance(a.lat, a.lon, b.lat, b.lon)
            if (dt > 0 && dt <= MAX_GAP_S) {
                val v = d / dt
                speeds.add(v * 3.6)
                if (v >= MOVING_MS) { moving += dt; movedMeters += d }
            } else speeds.add(0.0)
        }
        val total = ((points.lastOrNull()?.time ?: 0L) - (points.firstOrNull()?.time ?: 0L)).coerceAtLeast(0L) / 1000.0
        val smooth = smooth(speeds, 3)
        val heights = points.mapNotNull { it.ele }
        val has = heights.size >= points.size / 2 && heights.size >= 2
        val h = if (has) smooth(heights, 7) else emptyList()
        val (up, down) = if (has) climbOf(h) else 0.0 to 0.0
        return TrackStats(
            meters, moving, total, if (moving > 0) movedMeters / moving * 3.6 else 0.0, smooth.maxOrNull() ?: 0.0, up, down, has,
            resample(smooth, SERIES), if (has) resample(h, SERIES) else emptyList(),
        )
    }

    /** Meters climbed and descended: a change counts only once it is [threshold] meters from the last one counted, so the noise of the GPS does not add up. */
    fun climbOf(heights: List<Double>, threshold: Double = 2.0): Pair<Double, Double> {
        if (heights.isEmpty()) return 0.0 to 0.0
        var anchor = heights.first()
        var up = 0.0
        var down = 0.0
        for (h in heights) {
            if (h - anchor >= threshold) { up += h - anchor; anchor = h } else if (anchor - h >= threshold) { down += anchor - h; anchor = h }
        }
        return up to down
    }

    /** The values averaged with their neighbors over [window] readings. */
    fun smooth(values: List<Double>, window: Int): List<Double> {
        if (values.size < 2 || window < 2) return values
        val half = window / 2
        return values.indices.map { i -> values.subList(max(0, i - half), min(values.size, i + half + 1)).average() }
    }

    /** At most [count] values taken at equal steps (the first and the last included). */
    fun resample(values: List<Double>, count: Int): List<Double> {
        if (values.size <= count || count < 2) return values
        return List(count) { values[(it.toLong() * (values.size - 1) / (count - 1)).toInt()] }
    }

    /** The line with fewer points: Douglas-Peucker, a point is dropped when the line without it passes within [tolerance] meters of it. The ends stay. */
    fun simplify(points: List<TrackPoint>, tolerance: Double): List<TrackPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size).also { it[0] = true; it[points.lastIndex] = true }
        val stack = ArrayDeque<Pair<Int, Int>>().apply { addLast(0 to points.lastIndex) }
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            if (b - a < 2) continue
            val line = listOf(points[a].pair, points[b].pair)
            var far = -1
            var worst = tolerance
            for (i in a + 1 until b) {
                val d = Geo.distanceToLine(points[i].lat, points[i].lon, line)
                if (d > worst) { worst = d; far = i }
            }
            if (far >= 0) { keep[far] = true; stack.addLast(a to far); stack.addLast(far to b) }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** The track without its first [fromStart] meters and its last [fromEnd]; null when nothing worth keeping (fewer than two points) is left. */
    fun trim(points: List<TrackPoint>, fromStart: Double, fromEnd: Double): List<TrackPoint>? {
        if (points.size < 2) return null
        val at = DoubleArray(points.size)
        for (i in 1 until points.size) at[i] = at[i - 1] + Geo.distance(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        val total = at.last()
        val out = points.filterIndexed { i, _ -> at[i] >= fromStart && at[i] <= total - fromEnd }
        return out.takeIf { it.size >= 2 }
    }

    /** Several tracks as one, in the order of their first times (those with no time keep the order they were given in, after the others). */
    fun merge(tracks: List<List<TrackPoint>>): List<TrackPoint> =
        tracks.filter { it.isNotEmpty() }.sortedBy { t -> t.firstOrNull { it.time != null }?.time ?: Long.MAX_VALUE }.flatten()

    /** The line as at most [count] points in a square of 0 to 1 (the aspect is kept, the north is up): the picture in the lists. */
    fun thumb(points: List<Pair<Double, Double>>, count: Int = 48): List<Pair<Float, Float>> {
        if (points.size < 2) return emptyList()
        val pts = if (points.size <= count) points else List(count) { points[(it.toLong() * (points.size - 1) / (count - 1)).toInt()] }
        val k = cos(Math.toRadians(pts.map { it.first }.average()))
        val minLat = pts.minOf { it.first }; val maxLat = pts.maxOf { it.first }
        val minLon = pts.minOf { it.second }; val maxLon = pts.maxOf { it.second }
        val w = (maxLon - minLon) * k
        val h = maxLat - minLat
        val scale = max(max(w, h), 1e-9)
        val offX = (scale - w) / 2
        val offY = (scale - h) / 2
        return pts.map { (((it.second - minLon) * k + offX) / scale).toFloat() to (1 - ((it.first - minLat) + offY) / scale).toFloat() }
    }

    /** The color of a track by its age: 0 this week, 1 this month, 2 this year, 3 older. */
    fun ageClass(ageMs: Long): Int = when {
        ageMs < 7 * DAY -> 0
        ageMs < 31 * DAY -> 1
        ageMs < 365 * DAY -> 2
        else -> 3
    }

    private const val DAY = 86_400_000L

    val AGE_COLORS = intArrayOf(MapsStyle.Red, MapsStyle.Orange, MapsStyle.Cobalt, 0x99808080.toInt())

    /** The day a recording began, read from its file name (yyyyMMdd-HHmmss), or from the date of the file when the name is another. */
    fun startOf(file: File): Long {
        val parsed = runCatching { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).parse(file.nameWithoutExtension.take(15))?.time }.getOrNull()
        return parsed ?: file.lastModified()
    }

    // --- files

    private fun unique(context: Context, at: Long): File {
        val dir = Tracks.dir(context).also { it.mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(at))
        var file = File(dir, "$stamp.gpx")
        var n = 2
        while (file.exists()) file = File(dir, "$stamp-${n++}.gpx")
        return file
    }

    /** Blocking. The points kept as a new track (named by the time of its first point, or now); the file, or null when there was nothing to keep. */
    fun save(context: Context, points: List<TrackPoint>, now: Long = System.currentTimeMillis(), byFirstPoint: Boolean = false): File? {
        if (points.size < 2) return null
        val file = unique(context, if (byFirstPoint) points.firstNotNullOfOrNull { it.time } ?: now else now)
        // Written beside and renamed (MT38): a track is whole or it is not there.
        if (!SealedFiles.write(file, write(file.nameWithoutExtension, points), SealedFiles.wanted(context))) return null
        return file
    }

    /** Blocking. The track in [file] replaced, whole or not at all (the file is written beside and renamed), by [points]; false when it was not (a recording still going, fewer than two points, a full disk). */
    fun replace(context: Context, file: File, points: List<TrackPoint>): Boolean {
        if (points.size < 2 || Tracks.recording && Tracks.currentFile == file) return false
        return SealedFiles.write(file, write(file.nameWithoutExtension, points), SealedFiles.wanted(context))
    }

    /** Blocking. What a list needs to show a track: read once, the points thinned for the picture. */
    fun info(file: File): TrackInfo {
        // The list of the tracks reads up to 40 files each time the page opens: a file that has not changed (same time and size) is not read again.
        val stamp = "${file.lastModified()}:${file.length()}"
        infos[file.path]?.takeIf { it.first == stamp }?.let { return it.second }
        return read(file).also { infos[file.path] = stamp to it }
    }

    private val infos: MutableMap<String, Pair<String, TrackInfo>> = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Pair<String, TrackInfo>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, TrackInfo>>?) = size > 80
    })

    private fun read(file: File): TrackInfo {
        val points = parse(file)
        val first = points.firstNotNullOfOrNull { it.time }
        val last = points.lastOrNull { it.time != null }?.time
        return TrackInfo(file, thumb(points.map { it.pair }), meters(points), first ?: startOf(file), if (first != null && last != null) (last - first) / 1000.0 else 0.0)
    }

    /** What to call a track: the name given to it, or the day and time it was recorded (the file name is the clock). */
    fun title(file: File, names: Map<String, String>): String =
        names[file.name] ?: runCatching { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(Date(startOf(file))) }.getOrDefault(file.nameWithoutExtension)

    /** The labels in use, in the order of first use. */
    fun labelsIn(labels: Map<String, String>): List<String> = labels.values.filter { it.isNotBlank() }.distinct()

    fun routeKey(s: SavedRoute) = "r:${s.at}"

    fun trackKey(file: File) = "t:${file.name}"

    /** True when the item with [key] has the label of the filter, or when no filter is set. */
    fun shown(labels: Map<String, String>, key: String, filter: String) = filter.isBlank() || labels[key] == filter
}
