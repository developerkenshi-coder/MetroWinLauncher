package com.metrowin.launcher

import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.Journey
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.RouteTuning
import com.metrowin.launcher.maps.SavedTrip
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Sun
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.Trips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Calendar
import java.util.TimeZone

/** The extras of the route (#11 to #20) and the sun (#38): all pure. */
class MapsJourneyTest {
    @get:Rule val folder = TemporaryFolder()

    private fun p(name: String, lat: Double, lon: Double) = Place(name, lat, lon)

    private fun utc(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    private fun hm(min: Double) = "%02d:%02d".format((((min % 1440) + 1440) % 1440 / 60).toInt(), (((min % 1440) + 1440) % 1440 % 60).toInt())

    // --- sun (#38)

    @Test fun milanSunriseAndSunsetOnTheSolsticesAreRight() {
        // Milan, 21 June: about 03:35 and 19:15 UTC (05:35 and 21:15 summer time). 21 December: about 07:00 and 15:43 UTC (08:00 and 16:43).
        val summer = Sun.day(45.4642, 9.19, 2026, 6, 21)
        assertEquals(3 * 60 + 35.0, summer.riseMin, 3.0); assertEquals(19 * 60 + 15.0, summer.setMin, 3.0)
        val winter = Sun.day(45.4642, 9.19, 2026, 12, 21)
        assertEquals(7 * 60.0, winter.riseMin, 3.0); assertEquals(15 * 60 + 43.0, winter.setMin, 3.0)
    }

    @Test fun theDayIsLongerInSummerThanInWinter() {
        val s = Sun.day(45.4642, 9.19, 2026, 6, 21); val w = Sun.day(45.4642, 9.19, 2026, 12, 21)
        assertTrue(s.setMin - s.riseMin > 15 * 60); assertTrue(w.setMin - w.riseMin < 9 * 60)
    }

    @Test fun nightFollowsTheTrueSunsetNotTheClock() {
        // Milan in June: 19:30 local (17:30 UTC) is still day, 22:00 local is night. In December 17:30 local (16:30 UTC) is already night, 15:00 local is day.
        assertFalse(NavMath.night(utc(2026, 6, 21, 17, 30), 45.46, 9.19, 19))
        assertTrue(NavMath.night(utc(2026, 6, 21, 20, 30), 45.46, 9.19, 22))
        assertTrue(NavMath.night(utc(2026, 12, 21, 16, 30), 45.46, 9.19, 17))
        assertFalse(NavMath.night(utc(2026, 12, 21, 14, 0), 45.46, 9.19, 15))
        // Before sunrise it is night, after it day.
        assertTrue(NavMath.night(utc(2026, 12, 21, 5, 30), 45.46, 9.19, 6))
        assertFalse(NavMath.night(utc(2026, 12, 21, 8, 0), 45.46, 9.19, 9))
    }

    @Test fun reykjavikHasAVeryShortNightInJune() {
        // The sun sets about 00:04 and rises about 02:55 (Iceland is on UTC all year): a night of under three hours.
        assertFalse(NavMath.night(utc(2026, 6, 21, 23, 50), 64.1466, -21.9426, 23))
        assertTrue(NavMath.night(utc(2026, 6, 22, 1, 30), 64.1466, -21.9426, 1))
        assertFalse(NavMath.night(utc(2026, 6, 22, 4, 0), 64.1466, -21.9426, 4))
    }

    @Test fun insideTheArcticCircleTheSunStaysUpOrDownAllDay() {
        // Tromsø: midnight sun in June, polar night in December.
        for (h in listOf(0, 6, 12, 18, 23)) {
            assertFalse(NavMath.night(utc(2026, 6, 21, h), 69.65, 18.96, h))
            assertTrue(NavMath.night(utc(2026, 12, 21, h), 69.65, 18.96, h))
        }
        assertEquals(1, Sun.day(69.65, 18.96, 2026, 6, 21).polar); assertEquals(-1, Sun.day(69.65, 18.96, 2026, 12, 21).polar)
    }

    @Test fun placesFarEastAndSouthKeepTheirOwnDay() {
        // Sydney, 21 December: sunrise about 05:41 local (18:41 UTC the day before), sunset about 20:05 local (09:05 UTC).
        assertFalse(NavMath.night(utc(2026, 12, 21, 0, 0), -33.87, 151.21, 11))
        assertTrue(NavMath.night(utc(2026, 12, 21, 12, 0), -33.87, 151.21, 23))
        assertTrue(NavMath.night(utc(2026, 12, 20, 18, 0), -33.87, 151.21, 5))
        assertFalse(NavMath.night(utc(2026, 12, 20, 19, 30), -33.87, 151.21, 6))
        // Honolulu, west of Greenwich: noon local (22:00 UTC) is day, midnight local (10:00 UTC) night.
        assertFalse(NavMath.night(utc(2026, 3, 20, 22, 0), 21.3, -157.86, 12))
        assertTrue(NavMath.night(utc(2026, 3, 20, 10, 0), 21.3, -157.86, 0))
    }

    @Test fun withoutAPlaceTheOldClockStays() {
        assertTrue(NavMath.night(0L, null, 9.0, 20)); assertFalse(NavMath.night(0L, 45.0, null, 12))
    }

    // --- the order of the stops (#11)

    @Test fun stopsOnALineComeInOrderFromTheStart() {
        val start = p("S", 0.0, 0.0)
        val stops = listOf(p("c", 0.0, 3.0), p("a", 0.0, 1.0), p("b", 0.0, 2.0), p("end", 0.0, 4.0))
        assertEquals(listOf("a", "b", "c", "end"), Journey.shortest(start, stops).map { it.name })
    }

    @Test fun theLastStopStaysLastAndNothingIsLost() {
        val start = p("S", 45.0, 9.0)
        val stops = listOf(p("a", 45.3, 9.4), p("b", 45.1, 9.1), p("c", 45.4, 9.0), p("d", 45.05, 9.3), p("end", 45.2, 9.2))
        val order = Journey.shortest(start, stops)
        assertEquals("end", order.last().name); assertEquals(stops.map { it.name }.sorted(), order.map { it.name }.sorted())
        assertTrue(Journey.straight(start, order) <= Journey.straight(start, stops) + 1e-6)
    }

    @Test fun withNoStartTheFirstStopIsTheStart() {
        val order = Journey.shortest(null, listOf(p("first", 0.0, 0.0), p("c", 0.0, 3.0), p("b", 0.0, 2.0), p("end", 0.0, 4.0)))
        assertEquals(listOf("first", "b", "c", "end"), order.map { it.name })
    }

    @Test fun twoStopsOrMoreThanTenStayAsTheyAre() {
        val few = listOf(p("a", 0.0, 2.0), p("b", 0.0, 1.0))
        assertTrue(Journey.shortest(p("S", 0.0, 0.0), few) === few)
        val many = List(11) { p("s$it", 0.0, (11 - it).toDouble()) }
        assertTrue(Journey.shortest(p("S", 0.0, 0.0), many) === many)
    }

    @Test fun theTwoOptStepFixesACrossing() {
        // A route that crosses itself: 2-opt must beat the nearest-neighbor path on it, never be worse than a brute force on a small case.
        val start = p("S", 0.0, 0.0)
        val stops = listOf(p("a", 1.0, 1.0), p("b", 0.0, 1.0), p("c", 1.0, 0.0), p("d", 0.5, 0.5), p("e", 0.2, 0.9), p("end", 1.0, 1.0001))
        val best = permutations(stops.dropLast(1)).minOf { Journey.straight(start, it + stops.last()) }
        assertEquals(best, Journey.straight(start, Journey.shortest(start, stops)), best * 0.15)
    }

    private fun <T> permutations(list: List<T>): List<List<T>> = if (list.size <= 1) listOf(list) else list.flatMap { x -> permutations(list - x).map { listOf(x) + it } }

    // --- car, then on foot (#12)

    private val tune = RouteTuning()

    @Test fun carAndWalkJoinInOneRoute() {
        val car = Route(listOf(0.0 to 0.0, 0.0 to 0.01), 1100.0, 120.0, listOf(Step("depart", "", "A", 1100.0, 0.0, 0.0), Step("arrive", "", "", 0.0, 0.0, 0.01)))
        val foot = Route(listOf(0.0 to 0.01, 0.0 to 0.012), 220.0, 160.0, listOf(Step("depart", "", "B", 150.0, 0.0, 0.01), Step("turn", "left", "C", 70.0, 0.0, 0.011), Step("arrive", "", "", 0.0, 0.0, 0.012)))
        val r = Journey.parkAndWalk(car, foot, p("P", 0.0, 0.01), tune)
        assertEquals(3, r.points.size); assertEquals(1, r.walkFrom); assertEquals(1320.0, r.meters, 0.1)
        assertEquals(120.0 + 160.0, r.seconds, 0.1)
        assertEquals(listOf("depart", "park", "turn", "arrive"), r.steps.map { it.type })
        assertEquals(150.0, r.steps[1].meters, 0.01)
    }

    @Test fun theWalkIsAtYourOwnPace() {
        val car = Route(listOf(0.0 to 0.0, 0.0 to 0.01), 1100.0, 120.0)
        val foot = Route(listOf(0.0 to 0.01, 0.0 to 0.012), 220.0, 160.0)
        assertEquals(120.0 + 160.0 * 5 / 4, Journey.parkAndWalk(car, foot, p("P", 0.0, 0.01), RouteTuning(walkKmh = 4)).seconds, 0.1)
    }

    @Test fun theStationIsLookedForOnTheWayNotAtTheEnd() {
        val spot = Journey.stationSpot(p("s", 0.0, 0.0), p("e", 10.0, 20.0))
        assertEquals(6.0, spot.first, 1e-9); assertEquals(12.0, spot.second, 1e-9)
        val box = Journey.box(45.0, 9.0, 5000.0)
        assertTrue(box[0] < 9.0 && box[2] > 9.0 && box[1] < 45.0 && box[3] > 45.0)
    }

    // --- colors (#14, #15)

    @Test fun onlyTheSteepPiecesTakeAColor() {
        // 10 m rise over 100 m is 10%; flat; 10 m fall; 3% rise.
        assertEquals(listOf(1, 0, -1, 0), Journey.tilt(listOf(0.0, 10.0, 10.0, 0.0, 3.0), 400.0))
        assertEquals(listOf(0), Journey.tilt(listOf(0.0, 6.0), 100.0))
        assertEquals(listOf(1), Journey.tilt(listOf(0.0, 6.5), 100.0))
        assertTrue(Journey.tilt(listOf(1.0), 100.0).isEmpty())
    }

    @Test fun theLineIsCutWhereTheKindOfRoadChanges() {
        val line = List(11) { 0.0 to it * 0.001 }
        val steps = listOf(
            Step("depart", "", "a", 300.0, 0.0, 0.0), Step("on ramp", "", "b", 400.0, 0.0, 0.003, flags = Step.MOTORWAY),
            Step("turn", "", "c", 300.0, 0.0, 0.007, flags = Step.MOTORWAY or Step.TOLL), Step("arrive", "", "", 0.0, 0.0, 0.01),
        )
        val spans = Journey.spans(Route(line, 1000.0, 100.0, steps))
        assertEquals(listOf(Triple(0, 3, 0), Triple(3, 7, Step.MOTORWAY), Triple(7, 10, Step.MOTORWAY or Step.TOLL)), spans.map { Triple(it.from, it.to, it.flags) })
        assertEquals(listOf(0, 1, 2), spans.map { Journey.roadKind(it.flags) })
        assertEquals(3, Journey.roadKind(Step.FERRY or Step.MOTORWAY))
        assertTrue(Journey.spans(Route(line, 1000.0, 100.0)).isEmpty())
    }

    // --- cost (#18)

    @Test fun costAddsFuelAndTolls() {
        val t = RouteTuning(litersPer100 = 6.0, price = 1.8)
        assertEquals(100 * 6.0 / 100 * 1.8 + 5.5, Journey.carCost(100_000.0, t, 5.5)!!, 1e-9)
        assertEquals(5.5, Journey.carCost(100_000.0, RouteTuning(), 5.5)!!, 1e-9)
        assertNull(Journey.carCost(100_000.0, RouteTuning(), 0.0))
    }

    @Test fun oneTicketForEachAgency() {
        val fares = mapOf("Atac" to 1.5, "Trenitalia" to 4.0)
        assertEquals(1.5, Journey.tickets(listOf("Atac", "Atac"), fares), 1e-9)
        assertEquals(5.5, Journey.tickets(listOf("Atac", " Trenitalia ", "Atac", "Other", ""), fares), 1e-9)
    }

    @Test fun amountsAreReadWithAPointOrACommaAndNothingElse() {
        assertEquals(1.5, Journey.amount("1,5")!!, 1e-9); assertEquals(12.0, Journey.amount(" 12 ")!!, 1e-9)
        assertNull(Journey.amount("")); assertNull(Journey.amount("abc")); assertNull(Journey.amount("-3")); assertNull(Journey.amount("1e9"))
    }

    // --- stops on the way (#19), leaving later (#17)

    @Test fun stopsAreEverySoManyMetersAndFewAtMost() {
        val line = List(101) { 0.0 to it * 0.01 }
        val total = Geo.distance(0.0, 0.0, 0.0, 1.0)
        val every = total / 4
        val stops = Journey.waypoints(line, total, every, 5)
        assertEquals(3, stops.size)
        assertEquals(0.25, stops[0].second.second, 0.01); assertEquals(0.75, stops[2].second.second, 0.01)
        assertEquals(2, Journey.waypoints(line, total, total / 2.5, 5).size)
        assertEquals(5, Journey.waypoints(line, total, total / 20, 5).size)
        assertTrue(Journey.waypoints(line, total, total * 2, 5).isEmpty())
    }

    @Test fun theArrivalCountsTheWaitAndTheTrip() {
        assertEquals(1_000_000L + 30 * 60_000L + 600_000L, Journey.arrival(1_000_000L, 30, 600.0))
    }

    // --- the trip kept (#20)

    private fun trip(at: Long = 1_700_000_000_000L) = SavedTrip(
        "Casa → Mare", "Portare la crema", at, Travel.Bike, p("Qui", 45.0, 9.0), listOf(p("Sosta", 45.1, 9.1), p("Fine", 45.2, 9.2)),
        Route(listOf(45.0 to 9.0, 45.2 to 9.2), 2500.0, 600.0, listOf(Step("depart", "", "Via", 2500.0, 45.0, 9.0)), walkFrom = 1), 45.1, 9.1, 12.5,
    )

    @Test fun aTripComesBackAsItWasKept() {
        val back = Trips.decode(Trips.encode(trip()))!!
        assertEquals("Casa → Mare", back.name); assertEquals("Portare la crema", back.note); assertEquals(Travel.Bike, back.travel)
        assertEquals("Qui", back.start!!.name); assertEquals(listOf("Sosta", "Fine"), back.stops.map { it.name })
        assertEquals(2500.0, back.route!!.meters, 0.1); assertEquals(1, back.route!!.walkFrom); assertEquals(1, back.route!!.steps.size)
        assertEquals(12.5, back.zoom, 1e-9); assertEquals(45.1, back.lat, 1e-9)
    }

    @Test fun aTripWithoutAStartOrARouteStillOpens() {
        val back = Trips.decode(Trips.encode(SavedTrip("x", "", 5L, Travel.Car, null, listOf(p("a", 1.0, 2.0)), null, 1.0, 2.0, 5.0)))!!
        assertNull(back.start); assertNull(back.route); assertEquals(1, back.stops.size)
        assertNull(Trips.decode("not json")); assertNull(Trips.decode("{}"))
    }

    @Test fun tripsAreFilesNewestFirstAndCanBeDeleted() {
        val dir = folder.newFolder("trips")
        assertTrue(Trips.save(dir, trip(1000L))); assertTrue(Trips.save(dir, trip(3000L))); assertTrue(Trips.save(dir, trip(2000L)))
        assertEquals(listOf(3000L, 2000L, 1000L), Trips.list(dir).map { it.at })
        java.io.File(dir, "trip_9.json").writeText("broken")
        assertEquals(3, Trips.list(dir).size)
        assertTrue(Trips.delete(dir, 2000L))
        assertEquals(listOf(3000L, 1000L), Trips.list(dir).map { it.at })
        assertTrue(Trips.list(java.io.File(dir, "nothing")).isEmpty())
    }

    @Test fun oldTripsGoWhenThereAreFifty() {
        val dir = folder.newFolder("many")
        (1..52).forEach { Trips.save(dir, trip(it * 1000L)) }
        val kept = Trips.list(dir)
        assertEquals(50, kept.size); assertEquals(52_000L, kept.first().at); assertEquals(3_000L, kept.last().at)
    }

    @Test fun theSwitchForTheExtrasStartsOff() {
        assertFalse(MapsOption.RouteExtras.default); assertNotNull(MapsOption.RouteExtras.group)
    }
}
