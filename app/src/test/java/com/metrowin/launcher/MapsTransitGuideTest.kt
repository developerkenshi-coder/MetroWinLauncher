package com.metrowin.launcher

import com.metrowin.launcher.maps.GuideNote
import com.metrowin.launcher.maps.TItin
import com.metrowin.launcher.maps.TLeg
import com.metrowin.launcher.maps.TStop
import com.metrowin.launcher.maps.TransitGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guide of a trip by public transport: walk to the stop, wait for the line, ride to the stop, walk on. */
class MapsTransitGuideTest {
    private val t0 = 1_700_000_000_000L
    private fun stop(name: String, lat: Double, at: Long) = TStop(name, name, lat, 9.0, at, at)
    private fun leg(mode: String, a: TStop, b: TStop, start: Long, end: Long, via: List<TStop> = emptyList(), line: String = if (mode == "WALK") "" else "194") =
        TLeg(mode, a, b, start, end, start, false, line, "Pavia", "", 0, emptyList(), via, false)

    // Home 45.000, stop A 45.003, three stops on the line, stop B 45.020, destination 45.022.
    private val a = stop("A", 45.003, t0 + 5 * 60_000)
    private val b = stop("B", 45.020, t0 + 25 * 60_000)
    private val itin = TItin(
        t0, t0 + 30 * 60_000, 1800, 0,
        listOf(
            leg("WALK", stop("home", 45.000, t0), a, t0, t0 + 5 * 60_000),
            leg("BUS", a, b, t0 + 10 * 60_000, t0 + 25 * 60_000, via = listOf(stop("v1", 45.008, 0), stop("v2", 45.012, 0), stop("v3", 45.016, 0))),
            leg("WALK", b, stop("dest", 45.022, t0 + 30 * 60_000), t0 + 25 * 60_000, t0 + 30 * 60_000),
        ),
    )

    @Test fun theTripIsFollowedLegByLeg() {
        assertEquals(0, TransitGuide.leg(itin, 0, 45.000, 9.0, t0))
        assertEquals("at the stop: the walk is done, the bus is not here yet", 1, TransitGuide.leg(itin, 0, 45.003, 9.0, t0 + 6 * 60_000))
        assertEquals("on the bus, far from the stop", 1, TransitGuide.leg(itin, 1, 45.010, 9.0, t0 + 14 * 60_000))
        assertEquals("at the stop of arrival: the ride is done", 2, TransitGuide.leg(itin, 1, 45.0199, 9.0, t0 + 25 * 60_000))
        assertEquals("the trip is over", 3, TransitGuide.leg(itin, 2, 45.022, 9.0, t0 + 31 * 60_000))
    }

    @Test fun aShortRideIsNotDoneWhileYouWaitAtTheStopAndNeverGoesBack() {
        val near = stop("N", 45.0031, 0)
        val short = TItin(t0, t0 + 600_000, 600, 0, listOf(leg("BUS", a, near, t0 + 5 * 60_000, t0 + 8 * 60_000)))
        assertEquals("waiting, the stops are 12 m apart but the bus has not left", 0, TransitGuide.leg(short, 0, 45.003, 9.0, t0))
        assertEquals("the index never goes back", 2, TransitGuide.leg(itin, 2, 45.000, 9.0, t0))
    }

    @Test fun aRideWithTheTimeLongGoneIsDoneWithoutAFix() {
        assertEquals(2, TransitGuide.leg(itin, 1, 45.000, 9.0, t0 + 25 * 60_000 + TransitGuide.LATE_MS + 1))
    }

    @Test fun theNoteSaysWhatToDoNow() {
        val walk = TransitGuide.note(itin, 0, 45.000, 9.0, t0)
        assertEquals(GuideNote.Kind.Walk, walk.kind); assertEquals("A", walk.name)
        assertTrue("about 330 m", walk.meters in 300.0..360.0)
        val board = TransitGuide.note(itin, 1, 45.003, 9.0, t0 + 6 * 60_000)
        assertEquals(GuideNote.Kind.Board, board.kind); assertEquals("194", board.line); assertEquals(t0 + 10 * 60_000, board.at)
        val ride = TransitGuide.note(itin, 1, 45.0125, 9.0, t0 + 17 * 60_000)
        assertEquals(GuideNote.Kind.Ride, ride.kind); assertEquals("B", ride.name); assertEquals("v2 is the nearest: v3 and B are left", 2, ride.stopsLeft)
        assertEquals(GuideNote.Kind.Arrived, TransitGuide.note(itin, 3, 45.022, 9.0, t0).kind)
    }
}
