package com.metrowin.launcher

import android.location.Location
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsTracks

/**
 * A GPX played as a sequence of `Location`s (MT57), for the tests of the position and the drive: the speed and the heading come from the distance between the points and
 * [stepMs] (the time of the file is not used, a made-up track has none), the accuracy and the provider are what the test says. The script `tools/maps-gpx-replay.sh` plays the
 * same files to the emulator.
 */
object GpxReplay {
    fun locations(gpx: String, startMs: Long = 1_700_000_000_000L, stepMs: Long = 1000, accuracy: Float = 5f, provider: String = "gps"): List<Location> =
        fromPoints(MapsTracks.parse(gpx).map { it.lat to it.lon }, startMs, stepMs, accuracy, provider)

    fun fromPoints(points: List<Pair<Double, Double>>, startMs: Long = 1_700_000_000_000L, stepMs: Long = 1000, accuracy: Float = 5f, provider: String = "gps"): List<Location> =
        points.mapIndexed { i, p ->
            val next = points.getOrNull(i + 1)
            val prev = points.getOrNull(i - 1)
            Location(provider).apply {
                latitude = p.first; longitude = p.second; time = startMs + i * stepMs; this.accuracy = accuracy
                val (a, b) = if (next != null) p to next else (prev ?: p) to p
                speed = (Geo.distance(a.first, a.second, b.first, b.second) / (stepMs / 1000.0)).toFloat()
                if (a != b) bearing = Geo.bearing(a.first, a.second, b.first, b.second).toFloat()
            }
        }
}
