package com.metrowin.launcher.maps

/** What the guide of a public transport trip says now: walk to a stop, board a line, ride to a stop, or you are there. */
internal class GuideNote(val kind: Kind, val name: String = "", val meters: Double = 0.0, val line: String = "", val head: String = "", val at: Long = 0L, val stopsLeft: Int = 0) {
    enum class Kind { Walk, Board, Ride, Arrived }
}

/**
 * Following a trip by public transport with the position of the phone: the stretch you are on is the first one not done (a walk is done within [WALK_DONE_M] of its end, a ride within
 * [RIDE_DONE_M] of its stop once the vehicle has left, or when its time is long gone: underground the phone hears no satellite). Pure: the position and the clock are given.
 */
internal object TransitGuide {
    const val WALK_DONE_M = 40.0
    const val RIDE_DONE_M = 120.0
    /** Within this of the boarding stop the vehicle has not been taken yet. */
    const val BOARD_M = 150.0
    const val LATE_MS = 180_000L
    private const val EARLY_MS = 60_000L

    /** The index of the stretch to follow, looking from [from] on (it never goes back); the number of stretches when the trip is over. */
    fun leg(itin: TItin, from: Int, lat: Double, lon: Double, now: Long): Int {
        var i = from.coerceIn(0, itin.legs.size)
        while (i < itin.legs.size && done(itin.legs[i], lat, lon, now)) i++
        return i
    }

    private fun done(leg: TLeg, lat: Double, lon: Double, now: Long): Boolean {
        val near = Geo.distance(lat, lon, leg.to.lat, leg.to.lon) <= if (leg.onLine) RIDE_DONE_M else WALK_DONE_M
        return if (leg.onLine) (near && now >= leg.start - EARLY_MS) || now > leg.end + LATE_MS else near
    }

    fun note(itin: TItin, index: Int, lat: Double, lon: Double, now: Long): GuideNote {
        val leg = itin.legs.getOrNull(index) ?: return GuideNote(GuideNote.Kind.Arrived)
        if (!leg.onLine) return GuideNote(GuideNote.Kind.Walk, leg.to.name, along(leg.points, lat, lon, leg.to))
        val fromStop = Geo.distance(lat, lon, leg.from.lat, leg.from.lon)
        if (now < leg.start || fromStop <= BOARD_M) return GuideNote(GuideNote.Kind.Board, leg.from.name, fromStop, leg.line, leg.head, leg.start)
        val stops = listOf(leg.from) + leg.via + leg.to
        val nearest = stops.indices.minByOrNull { Geo.distance(lat, lon, stops[it].lat, stops[it].lon) } ?: 0
        return GuideNote(GuideNote.Kind.Ride, leg.to.name, Geo.distance(lat, lon, leg.to.lat, leg.to.lon), leg.line, leg.head, leg.end, stops.size - 1 - nearest)
    }

    /** The way left to the end of a stretch: along its line from the point of it nearest to the phone, a straight line when the line is not known. */
    internal fun along(points: List<Pair<Double, Double>>, lat: Double, lon: Double, end: TStop): Double {
        if (points.size < 2) return Geo.distance(lat, lon, end.lat, end.lon)
        val k = points.indices.minByOrNull { Geo.distance(lat, lon, points[it].first, points[it].second) } ?: 0
        var sum = Geo.distance(lat, lon, points[k].first, points[k].second)
        for (j in k until points.size - 1) sum += Geo.distance(points[j].first, points[j].second, points[j + 1].first, points[j + 1].second)
        return sum
    }
}
