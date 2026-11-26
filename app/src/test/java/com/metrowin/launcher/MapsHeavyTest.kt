package com.metrowin.launcher

import android.content.Context
import android.location.Location
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NavConfig
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.NavSession
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.RouteTuning
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Travel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A drive run through the session with fixes made by hand, and the changes of the data and of the line of change of date. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsHeavyTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val config get() = NavConfig(MapsServers(), RouteTuning(), 0, false)

    private fun at(northM: Double, eastM: Double) = 45.0 + northM / 111_195.0 to 9.0 + eastM / (111_195.0 * Math.cos(Math.toRadians(45.0)))

    /** A square of 400 m that ends where it began, a point every 50 m. */
    private fun loop(): Route {
        val corners = listOf(0.0 to 0.0, 400.0 to 0.0, 400.0 to 400.0, 0.0 to 400.0, 0.0 to 0.0)
        val points = ArrayList<Pair<Double, Double>>()
        for (i in 0 until corners.size - 1) {
            val (n0, e0) = corners[i]; val (n1, e1) = corners[i + 1]
            for (k in 0 until 8) points += at(n0 + (n1 - n0) * k / 8, e0 + (e1 - e0) * k / 8)
        }
        points += at(0.0, 0.0)
        val p = corners.map { at(it.first, it.second) }
        val steps = listOf(
            Step("depart", "", "A", 400.0, p[0].first, p[0].second), Step("turn", "left", "B", 400.0, p[1].first, p[1].second),
            Step("turn", "left", "C", 400.0, p[2].first, p[2].second), Step("turn", "left", "D", 400.0, p[3].first, p[3].second), Step("arrive", "", "", 0.0, p[4].first, p[4].second),
        )
        return Route(points, 1600.0, 200.0, steps)
    }

    private fun fix(p: Pair<Double, Double>, t: Int) = Location("gps").apply { latitude = p.first; longitude = p.second; time = 1_700_000_000_000L + t * 1000L; accuracy = 5f; speed = 10f; bearing = 0f }

    @After fun end() { NavSession.stop() }

    @Test fun aLoopRouteDoesNotArriveAtTheFirstFixAndArrivesAtTheEnd() {
        val route = loop()
        NavSession.start(context, route, Travel.Car, emptyList(), config)
        assertTrue(NavSession.active)
        // The end is the start: the first fix is within the arrival radius of the end, with the whole loop ahead.
        NavSession.onFix(fix(route.points.first(), 0))
        assertTrue("still driving", NavSession.active)
        assertFalse("not arrived", NavSession.arrived)
        route.points.forEachIndexed { i, p -> if (NavSession.active) NavSession.onFix(fix(p, i + 1)) }
        assertTrue("arrived at the end", NavSession.arrived)
        assertFalse(NavSession.active)
    }

    @Test fun aDriveWithoutPointsStartsNothing() {
        NavSession.start(context, Route(emptyList(), 0.0, 0.0, emptyList()), Travel.Car, emptyList(), config)
        assertFalse(NavSession.active)
    }

    // --- the data

    @Test fun savedPlacesAreWrittenAsTheDifferenceOnly() {
        val store = MapsStore(context)
        fun p(n: String, i: Int) = Place(n, 45.0 + i / 1000.0, 9.0)
        store.setFavorites(listOf(p("a", 1), p("b", 2), p("c", 3)))
        assertEquals(listOf("a", "b", "c"), store.favorites().map { it.name })
        store.setFavorites(listOf(p("a", 1), p("B", 2), p("c", 3)))
        assertEquals("one changed", listOf("a", "B", "c"), store.favorites().map { it.name })
        store.setFavorites(listOf(p("c", 3), p("a", 1)))
        assertEquals("shorter and in another order", listOf("c", "a"), store.favorites().map { it.name })
        store.setFavorites(listOf(p("c", 3), p("a", 1), p("x", 9), p("y", 10)))
        assertEquals("longer", listOf("c", "a", "x", "y"), store.favorites().map { it.name })
        store.setFavorites(emptyList())
        assertTrue(store.favorites().isEmpty())
    }

    // --- the line of change of date

    @Test fun theShortestWayRoundIsTheShortWay() {
        assertEquals(2.0, Geo.lonDelta(179.0, -179.0), 1e-9)
        assertEquals(-2.0, Geo.lonDelta(-179.0, 179.0), 1e-9)
        assertEquals(10.0, Geo.lonDelta(5.0, 15.0), 1e-9)
        assertEquals(-179.0, Geo.wrapLon(181.0), 1e-9)
    }

    @Test fun aRouteAcrossTheDateLineIsFollowed() {
        val line = listOf(10.0 to 179.99, 10.0 to -179.99)
        assertTrue("on the line", Geo.distanceToLine(10.0, 180.0, line) < 5.0)
        assertTrue("a kilometer off", Geo.distanceToLine(10.01, 180.0, line) in 900.0..1300.0)
        val snap = NavMath.snap(line, 10.0, -179.995)!!
        assertTrue("on the second part of the line", snap.distance < 5.0)
    }
}
