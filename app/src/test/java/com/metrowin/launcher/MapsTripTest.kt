package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Plan
import com.metrowin.launcher.maps.RecentRoute
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.RouteOptions
import com.metrowin.launcher.maps.RouteTuning
import com.metrowin.launcher.maps.SavedRoute
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.Trip
import com.metrowin.launcher.maps.dragTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Planning a route (T1-T15), what is asked of it and the numbers of the trip (T16-T30), the instructions and what is done with them (T31-T45). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsTripTest {
    private fun p(name: String, lat: Double = 0.0, lon: Double = 0.0) = Place(name, lat, lon)
    private val here = p("Here", 45.0, 9.0)
    private val a = p("A", 45.1, 9.1)
    private val b = p("B", 45.2, 9.2)
    private val c = p("C", 45.3, 9.3)

    // --- T3, T4, T10, T20: the plan

    @Test fun swapTurnsTheWayRoundAndTheStopsToo() {
        val swapped = Plan(a, listOf(b, c)).swapped(here)
        assertEquals("C", swapped.start!!.name)
        assertEquals(listOf("B", "A"), swapped.stops.map { it.name })
    }

    @Test fun swapUsesThePositionWhenThereIsNoStart() {
        val swapped = Plan(null, listOf(b)).swapped(here)
        assertEquals("B", swapped.start!!.name)
        assertEquals("Here", swapped.stops.single().name)
        val still = Plan(null, listOf(b))
        assertSame(still, still.swapped(null))
        val empty = Plan(a, emptyList())
        assertSame(empty, empty.swapped(here))
    }

    @Test fun aStopDraggedToAnotherRowTakesItsPlace() {
        val plan = Plan(null, listOf(a, b, c))
        assertEquals(listOf("B", "C", "A"), plan.reordered(0, 2).stops.map { it.name })
        assertEquals(listOf("C", "A", "B"), plan.reordered(2, 0).stops.map { it.name })
        assertSame(plan, plan.reordered(1, 1))
        assertSame(plan, plan.reordered(0, 5))
        assertEquals(listOf("B", "A", "C"), plan.moved(0, 1).stops.map { it.name })
    }

    @Test fun theRowAFingerLandsOnIsTheRowsDraggedOverAndStaysInTheList() {
        assertEquals(1, dragTarget(0, 70f, 66f, 3))
        assertEquals(2, dragTarget(0, 500f, 66f, 3))
        assertEquals(0, dragTarget(1, -500f, 66f, 3))
        assertEquals(1, dragTarget(1, 20f, 66f, 3))
    }

    @Test fun homeOrWorkIsTheEndAndTheStopsBeforeItStay() {
        assertEquals("H", Plan(null, emptyList()).withEnd(p("H")).stops.single().name)
        assertEquals(listOf("A", "H"), Plan(null, listOf(a, b)).withEnd(p("H")).stops.map { it.name })
    }

    @Test fun aPointDroppedOnTheLineBecomesAStopOnThatLeg() {
        assertEquals(listOf("V", "A", "B"), Plan(null, listOf(a, b)).withVia(0, p("V")).stops.map { it.name })
        assertEquals(listOf("A", "V", "B"), Plan(null, listOf(a, b)).withVia(1, p("V")).stops.map { it.name })
        assertEquals(listOf("A", "B", "V"), Plan(null, listOf(a, b)).withVia(9, p("V")).stops.map { it.name })
    }

    @Test fun aPickedPointTakesItsAddressAsAName() {
        val pin = Place("45.15, 9.15", 45.15, 9.15, kind = "pin")
        val plan = Plan(null, listOf(a, pin)).named(pin, "Via Roma")
        assertEquals("Via Roma", plan.stops[1].name)
        assertEquals("A", plan.stops[0].name)
    }

    @Test fun theLegOfAPointOnTheLineIsTheOneItIsOn() {
        val line = (0..9).map { 45.0 + it * 0.01 to 9.0 }
        val starts = listOf(line[0], line[4], line[7])
        assertEquals(0, Trip.legOf(line, starts, 2))
        assertEquals(1, Trip.legOf(line, starts, 5))
        assertEquals(2, Trip.legOf(line, starts, 8))
        // A line that comes back past its start is read in order.
        val back = listOf(45.0 to 9.0, 45.01 to 9.0, 45.02 to 9.0, 45.01 to 9.0, 45.0 to 9.0)
        assertEquals(1, Trip.legOf(back, listOf(back[0], back[2]), 3))
    }

    // --- T12, T13: loop, straight line

    @Test fun aLoopIsATriangleThroughTheStartAboutAsLongAsAsked() {
        val pts = Trip.loop(45.0, 9.0, 5000.0, 0)
        assertEquals(2, pts.size)
        val ring = listOf(45.0 to 9.0, pts[0], pts[1], 45.0 to 9.0)
        val sides = (1 until ring.size).sumOf { Geo.distance(ring[it - 1].first, ring[it - 1].second, ring[it].first, ring[it].second) }
        // Roads are 1.3 times longer than the straight sides: the sides add up to about 5000 / 1.3.
        assertEquals(5000.0 / 1.3, sides, 100.0)
        val other = Trip.loop(45.0, 9.0, 5000.0, 1)
        assertTrue(Geo.distance(pts[0].first, pts[0].second, other[0].first, other[0].second) > 500)
    }

    @Test fun moveGoesTheDistanceAndTheWayAsked() {
        val to = Trip.move(45.0, 9.0, 90.0, 1000.0)
        assertEquals(1000.0, Geo.distance(45.0, 9.0, to.first, to.second), 2.0)
        assertEquals(90.0, Geo.bearing(45.0, 9.0, to.first, to.second), 0.5)
    }

    @Test fun theStraightLineNeedsBothEnds() {
        assertEquals(Geo.distance(45.0, 9.0, 45.1, 9.1), Trip.crow(here, a)!!, 0.001)
        assertNull(Trip.crow(null, a))
        assertNull(Trip.crow(here, null))
    }

    // --- T14, T15, T38: what the server says

    private val answer = """{"code":"Ok","waypoints":[{"distance":3.2},{"distance":41.7},{"distance":0.5}],"routes":[
        {"distance":5000,"duration":600,"geometry":{"coordinates":[[9.0,45.0],[9.1,45.1]]},"legs":[{"steps":[
          {"name":"Via Aurelia","ref":"SS1","distance":3000,"mode":"driving","maneuver":{"type":"depart","modifier":"","location":[9.0,45.0]},"intersections":[{"classes":["toll","motorway"]}]},
          {"name":"","distance":200,"mode":"ferry","maneuver":{"type":"turn","modifier":"left","location":[9.05,45.05]},"intersections":[{}]},
          {"name":"Via Aurelia","ref":"","distance":1800,"mode":"driving","maneuver":{"type":"turn","modifier":"right","location":[9.08,45.08]}},
          {"name":"","distance":0,"mode":"driving","maneuver":{"type":"arrive","modifier":"","location":[9.1,45.1]}}]}]}]}"""

    @Test fun theServerMovingAPointAndWhatTheStretchIsAreRead() {
        val route = MapsNet.parseRoute(answer)!!
        assertEquals(listOf(3.2, 41.7, 0.5), route.snaps)
        assertEquals("SS1", route.steps[0].ref)
        assertEquals(Step.TOLL or Step.MOTORWAY, route.steps[0].flags)
        assertEquals(Step.FERRY, route.steps[1].flags)
        assertEquals(0, route.steps[2].flags)
        assertEquals(Step.TOLL or Step.MOTORWAY or Step.FERRY, Trip.notices(route))
        // Only a move of 25 m or more is told, and the first is the start, the last the end.
        assertEquals(listOf(1 to 42), Trip.snapNotes(route.snaps))
        assertEquals(2, Trip.turns(route))
        assertEquals("Via Aurelia", Trip.mainRoad(route.steps))
    }

    @Test fun aPointThatCannotBeJoinedIsToldApartFromAServerThatCannotBeReached() {
        assertTrue(MapsNet.unreachable("""{"code":"NoRoute","routes":[]}"""))
        assertTrue(MapsNet.unreachable("""{"code":"NoSegment"}"""))
        assertFalse(MapsNet.unreachable("""{"code":"Ok"}"""))
        assertFalse(MapsNet.unreachable("not json"))
    }

    // --- T16-T19, T17: what is asked of the route

    @Test fun thePublicServerKeepsOnlyWhatItKnows() {
        val all = RouteOptions(0x7F)
        val publicOnes = all.usable(MapsServers())
        assertTrue(publicOnes.has(RouteOptions.HIGHWAYS) && publicOnes.has(RouteOptions.TOLLS) && publicOnes.has(RouteOptions.SHORT))
        assertFalse(publicOnes.has(RouteOptions.FERRY) || publicOnes.has(RouteOptions.UNPAVED) || publicOnes.has(RouteOptions.PATHS) || publicOnes.has(RouteOptions.STEP_FREE))
        assertEquals(0x7F, all.usable(MapsServers(route = "https://osrm.example")).bits)
    }

    @Test fun theClassesLeftOutAndTheProfileFollowTheWayOfTravelling() {
        val o = RouteOptions().with(RouteOptions.HIGHWAYS, true).with(RouteOptions.FERRY, true).with(RouteOptions.PATHS, true).with(RouteOptions.STEP_FREE, true)
        assertEquals("motorway,ferry", o.exclude(Travel.Car))
        assertEquals("ferry", o.exclude(Travel.Bike))
        assertEquals("cycling-paths", o.profile(Travel.Bike))
        assertEquals("walking-stepfree", o.profile(Travel.Foot))
        assertEquals("driving", o.profile(Travel.Car))
        assertEquals("", RouteOptions().exclude(Travel.Car))
        assertFalse(o.with(RouteOptions.FERRY, false).has(RouteOptions.FERRY))
        assertNull(RouteOptions.needs(RouteOptions.TOLLS))
        assertEquals("exclude=ferry", RouteOptions.needs(RouteOptions.FERRY))
    }

    @Test fun aServerOfYourOwnIsAskedForTheProfileAndTheClasses() {
        val own = MapsServers(route = "https://osrm.example")
        val url = MapsNet.routeUrl(Travel.Bike, listOf(a, b), "ferry", own, RouteOptions.PROFILE_PATHS)
        assertTrue(url, url.startsWith("https://osrm.example/route/v1/cycling-paths/9.100000,45.100000;9.200000,45.200000?"))
        assertTrue(url, url.endsWith("&exclude=ferry"))
        // The public server has a fixed address for each way, whatever the profile.
        assertTrue(MapsNet.routeUrl(Travel.Foot, listOf(a, b), "", MapsServers(), "x").contains("/routed-foot/route/v1/driving/"))
    }

    @Test fun theShortestIsTheOneWithFewestMetersAndTheFastestTheFirst() {
        val routes = listOf(Route(emptyList(), 5000.0, 600.0), Route(emptyList(), 4000.0, 700.0), Route(emptyList(), 4500.0, 650.0))
        assertEquals(1, Trip.pick(routes, true))
        assertEquals(0, Trip.pick(routes, false))
        assertEquals(0, Trip.pick(emptyList(), true))
    }

    // --- T26-T30: the numbers

    @Test fun theTimesFollowYourPaceAndTheExtraTimeByCar() {
        val route = Route(emptyList(), 5000.0, 3600.0)
        assertEquals(3600.0, Trip.seconds(route, Travel.Foot, RouteTuning()), 0.001)
        assertEquals(3600.0 * 5 / 4, Trip.seconds(route, Travel.Foot, RouteTuning(walkKmh = 4)), 0.001)
        assertEquals(3600.0 * 15 / 25, Trip.seconds(route, Travel.Bike, RouteTuning(bikeKmh = 25)), 0.001)
        assertEquals(3600.0 * 1.2, Trip.seconds(route, Travel.Car, RouteTuning(marginPct = 20)), 0.001)
        assertEquals(5000.0, Trip.timed(route, Travel.Car, RouteTuning(marginPct = 20)).meters, 0.0)
        assertEquals(3600.0, Trip.estimate(5000.0, Travel.Foot, RouteTuning()), 0.5)
        assertEquals(3600.0, Trip.estimate(50000.0, Travel.Car, RouteTuning()), 0.5)
    }

    @Test fun caloriesGrowWithWeightTimeAndSpeedAndThereAreNoneByCar() {
        assertEquals(245, Trip.kcal(Travel.Foot, 3600.0, RouteTuning())!!)
        assertEquals(2 * 245, Trip.kcal(Travel.Foot, 7200.0, RouteTuning())!!)
        assertTrue(Trip.kcal(Travel.Bike, 3600.0, RouteTuning())!! > 400)
        assertTrue(Trip.kcal(Travel.Foot, 3600.0, RouteTuning(weightKg = 90))!! > 245)
        assertNull(Trip.kcal(Travel.Car, 3600.0, RouteTuning()))
    }

    @Test fun fuelAndCarbonComeFromTheConsumptionWhenItIsGiven() {
        val t = RouteTuning(litersPer100 = 6.0, price = 1.8)
        assertEquals(6.0, Trip.liters(100_000.0, t), 0.001)
        assertEquals(6.0 * 2310, Trip.co2Car(100_000.0, t), 0.001)
        assertEquals(120_000.0 / 10, Trip.co2Car(10_000.0, RouteTuning()) * 10, 0.001)
        assertEquals(60.0 * 10, Trip.co2Transit(10_000.0), 0.001)
        assertEquals("850 g", Trip.gramsText(850.0, java.util.Locale.ROOT))
        assertEquals("1.4 kg", Trip.gramsText(1400.0, java.util.Locale.ROOT))
    }

    // --- T22-T25: heights

    @Test fun theSteepestSlopeAndTheColorsOfThePieces() {
        // 60 m over 1000 m in four pieces of 250 m: the second is the steep one (20%).
        val heights = listOf(0.0, 2.0, 52.0, 52.0, 50.0)
        assertEquals(20, Trip.maxSlope(heights, 1000.0))
        assertEquals(listOf(0, 2, 0, 0), Trip.slopeClasses(heights, 1000.0))
        assertEquals(0, Trip.slopeClass(-2.0))
        assertEquals(1, Trip.slopeClass(5.0))
        assertEquals(2, Trip.slopeClass(-9.0))
        assertEquals(0, Trip.maxSlope(listOf(1.0), 100.0))
    }

    @Test fun theFingerOnTheProfileFindsThePointOfTheRoute() {
        val line = listOf(45.0 to 9.0, 45.0 to 9.1, 45.1 to 9.1)
        assertEquals(line[0], Trip.pointAt(line, 0.0))
        assertEquals(line.last(), Trip.pointAt(line, 1.0))
        // Half of the way is past the corner: on the second leg, by the difference.
        val first = Geo.distance(45.0, 9.0, 45.0, 9.1)
        val total = first + Geo.distance(45.0, 9.1, 45.1, 9.1)
        val half = Trip.pointAt(line, 0.5)
        assertEquals(9.1, half.second, 1e-9)
        assertEquals(total / 2 - first, Geo.distance(45.0, 9.1, half.first, half.second), 5.0)
        assertEquals(line[0], Trip.pointAt(line, -3.0))
        assertEquals(line[0], Trip.pointAt(listOf(line[0]), 0.5))
    }

    // --- T31-T35: instructions

    private fun step(type: String, modifier: String = "", name: String = "", meters: Double = 100.0, exit: Int = 0) = Step(type, modifier, name, meters, 45.0, 9.0, exit)

    @Test fun aTurnThatFollowsAnotherCloselyIsToldWithIt() {
        val steps = listOf(step("depart", meters = 40.0), step("turn", "right", meters = 300.0), step("turn", "left", meters = 20.0), step("turn", "left", meters = 500.0), step("arrive", meters = 0.0))
        val rows = Trip.rows(steps)
        assertEquals(listOf(0, 2, 4), rows.map { it.index })
        assertSame(steps[1], rows[0].then)
        assertSame(steps[3], rows[1].then)
        assertNull(rows[2].then)
        assertEquals(listOf(0.0, 40.0, 340.0, 360.0, 860.0), Trip.cumulative(steps))
        assertEquals(340.0, rows[1].at, 0.0)
    }

    @Test fun theArrivalIsNeverJoinedToTheTurnBeforeIt() {
        val rows = Trip.rows(listOf(step("depart", meters = 300.0), step("turn", "left", meters = 30.0), step("arrive", meters = 0.0)))
        assertEquals(listOf(0, 1, 2), rows.map { it.index })
        assertTrue(rows.all { it.then == null })
    }

    @Test fun theSignOfATurnIsItsAngle() {
        assertEquals(-90f, Trip.angle(step("turn", "left"))!!, 0f)
        assertEquals(135f, Trip.angle(step("turn", "sharp right"))!!, 0f)
        assertEquals(0f, Trip.angle(step("new name", "straight"))!!, 0f)
        assertEquals(180f, Trip.angle(step("turn", "uturn"))!!, 0f)
        assertNull(Trip.angle(step("depart")))
        assertNull(Trip.angle(step("arrive")))
        assertNull(Trip.angle(step("roundabout", exit = 2)))
        assertTrue(step("rotary").roundabout)
    }

    // --- T40-T45: keeping, sharing, files

    @Test fun aRouteNamesItselfFromWhereItGoes() {
        assertEquals("Casa → Lavoro", Trip.autoName("casa", "Lavoro", "5 km"))
        assertEquals("5 km", Trip.autoName("casa", null, "5 km"))
        assertEquals("5 km", Trip.autoName("casa", " ", "5 km"))
    }

    @Test fun theItineraryIsTextAndASafePage() {
        val text = Trip.itineraryText("Casa → Lavoro", "14 min · 5 km", listOf("Parti", "Gira a destra (300 m)"))
        assertEquals("Casa → Lavoro\n14 min · 5 km\n\n1. Parti\n2. Gira a destra (300 m)", text)
        val html = Trip.itineraryHtml("A <b> & B", "x", listOf("<script>alert(1)</script>"))
        assertTrue(html, html.contains("A &lt;b&gt; &amp; B"))
        assertFalse(html, html.contains("<script>"))
        assertTrue(html.contains("<li>&lt;script&gt;alert(1)&lt;/script&gt;</li>"))
    }

    @Test fun aRouteFileHasItsStopsAndItsTrackAndEitherIsRead() {
        val stops = listOf(p("Start", 45.0, 9.0), p("Via & via", 45.05, 9.05), p("End", 45.1, 9.1))
        val line = listOf(45.0 to 9.0, 45.02 to 9.02, 45.05 to 9.05, 45.1 to 9.1)
        val gpx = MapsFiles.routeGpx("Casa → Lavoro", line, stops)
        assertTrue(gpx, gpx.contains("<rte>") && gpx.contains("<rtept lat=\"45.050000\" lon=\"9.050000\"><name>Via &amp; via</name></rtept>") && gpx.contains("<trk>"))
        // The track is the line: the stops of the route are not counted twice.
        assertEquals(line, MapsFiles.linePoints(gpx).map { Math.round(it.first * 1e5) / 1e5 to Math.round(it.second * 1e5) / 1e5 })
        // A file with only a route is followed by its route points.
        val onlyRoute = "<gpx><rte><rtept lat=\"45.0\" lon=\"9.0\"/><rtept lat=\"45.1\" lon=\"9.1\"/></rte></gpx>"
        assertEquals(listOf(45.0 to 9.0, 45.1 to 9.1), MapsFiles.linePoints(onlyRoute))
        assertTrue(MapsFiles.linePoints("<gpx><trk><trkseg><trkpt lat=\"99\" lon=\"9\"/></trkseg></trk></gpx>").isEmpty())
        // With one stop the route has nothing to say that the track does not.
        assertFalse(MapsFiles.routeGpx("x", line, stops.take(1)).contains("<rte>"))
    }

    @Test fun aLineWithNoWordsGetsAnInstructionWhereItBends() {
        // East for about 500 m, then north for about 500 m: one turn to the left.
        val east = (0..14).map { 45.0 to 9.0 + it * 0.0005 }
        val north = (1..14).map { 45.0 + it * 0.0004 to east.last().second }
        val steps = Trip.stepsFromLine(east + north)
        assertEquals(listOf("depart", "turn", "arrive"), steps.map { it.type })
        assertEquals("left", steps[1].modifier)
        assertEquals(Geo.distance(45.0, 9.0, 45.0, east.last().second), steps[0].meters, 40.0)
        assertEquals(0.0, steps.last().meters, 0.0)
        // A straight line has only the start and the arrival, and a point alone has nothing.
        assertEquals(listOf("depart", "arrive"), Trip.stepsFromLine(east).map { it.type })
        assertTrue(Trip.stepsFromLine(listOf(45.0 to 9.0)).isEmpty())
        // A turn the other way, and a U-turn.
        val right = Trip.stepsFromLine(east + (1..14).map { 45.0 - it * 0.0004 to east.last().second })
        assertEquals("right", right[1].modifier)
        val back = Trip.stepsFromLine(east + east.reversed().drop(1).map { it.first + 0.00001 to it.second })
        assertTrue(back[1].modifier.let { it == "uturn" || it.startsWith("sharp") })
    }

    // --- what the map keeps

    @Test fun theInstructionsKeepTheirRoadNumberAndWhatTheyGoThrough() {
        val route = Route(listOf(1.0 to 2.0, 3.0 to 4.0), 10.0, 5.0, listOf(Step("turn", "left", "Via X", 10.0, 1.0, 2.0, 0, "SS1", Step.TOLL)))
        val back = MapsStore.decodeRoutes(MapsStore.encodeRoutes(listOf(SavedRoute("n", Travel.Bike, route, 7L))))
        assertEquals("SS1", back.single().route.steps.single().ref)
        assertEquals(Step.TOLL, back.single().route.steps.single().flags)
        // A route kept by the version before has seven numbers for a step.
        val old = """[{"n":"a","t":"Car","at":1,"m":5,"s":3,"p":[[1,2],[3,4]],"st":[["turn","left","X",5,1,2,0]]}]"""
        val step = MapsStore.decodeRoutes(old).single().route.steps.single()
        assertEquals("", step.ref)
        assertEquals(0, step.flags)
    }

    @Test fun recentRoutesAreNewestFirstWithNoRepeatsAndAtMostEight() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        store.clearRecentRoutes()
        assertTrue(store.recentRoutes().isEmpty())
        (1..10).forEach { store.addRecentRoute(RecentRoute(Travel.Foot, if (it % 2 == 0) here else null, listOf(p("S$it", it.toDouble(), 1.0)))) }
        val list = store.recentRoutes()
        assertEquals(8, list.size)
        assertEquals("S10", list[0].stops.single().name)
        assertEquals(here.lat, list[0].start!!.lat, 0.0)
        assertNull(list[1].start)
        store.addRecentRoute(RecentRoute(Travel.Foot, null, listOf(p("S9", 9.0, 1.0))))
        assertEquals(listOf("S9", "S10"), store.recentRoutes().take(2).map { it.stops.single().name })
        assertEquals(8, store.recentRoutes().size)
        // The same stops by another way is another route.
        store.addRecentRoute(RecentRoute(Travel.Car, null, listOf(p("S9", 9.0, 1.0))))
        assertEquals(listOf(Travel.Car, Travel.Foot), store.recentRoutes().take(2).map { it.travel })
        store.clearRecentRoutes()
        assertTrue(store.recentRoutes().isEmpty())
        assertTrue(MapsStore.decodeRecentRoutes("garbage").isEmpty())
    }

    @Test fun theChoicesOfTheRouteAndTheNumbersAreKeptAndKeptInRange() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        store.routeFlags = RouteOptions.FERRY or RouteOptions.SHORT
        assertTrue(RouteOptions(store.routeFlags).has(RouteOptions.FERRY))
        store.tuning = RouteTuning(80, 6, 20, 10, 5.5, 1.75)
        val t = store.tuning
        assertEquals(listOf(80, 6, 20, 10), listOf(t.weightKg, t.walkKmh, t.bikeKmh, t.marginPct))
        assertEquals(5.5, t.litersPer100, 0.001)
        assertEquals(1.75, t.price, 0.001)
        store.tuning = RouteTuning(weightKg = 9999, walkKmh = 99, bikeKmh = 1, marginPct = 500)
        assertEquals(listOf(200, 7, 8, 50), store.tuning.let { listOf(it.weightKg, it.walkKmh, it.bikeKmh, it.marginPct) })
        assertNull(store.modeFor("home"))
        store.setModeFor("home", Travel.Bike)
        assertEquals(Travel.Bike, store.modeFor("home"))
        assertNull(store.modeFor("work"))
    }

    @Test fun theTimeForEachWayAsksForThreeRoutesSoItStartsOff() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertFalse(store.on(MapsOption.ModeTimes))
        assertFalse(MapsOption.ModeTimes.default)
    }
}
