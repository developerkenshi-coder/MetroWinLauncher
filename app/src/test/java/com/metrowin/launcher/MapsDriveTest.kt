package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.MapsTracks
import com.metrowin.launcher.maps.Nav
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SavedRoute
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.TrackPoint
import com.metrowin.launcher.maps.Travel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The drive (T46-T75) and the tracks (T76-T85): the arithmetic of both, fed with numbers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsDriveTest {
    /** A line going north from the origin, a point every 100 m, [n] points. */
    private fun north(n: Int) = List(n) { 45.0 + it * 100.0 / 111_195.0 to 9.0 }

    // --- the numbers of the drive

    @Test fun zoomIsCloserAtATurnAndWiderWhenFast() {
        assertEquals(14.5, NavMath.zoomFor(100 / 3.6, 2000.0, Travel.Car), 0.01)
        assertEquals(15.5, NavMath.zoomFor(100 / 3.6, 100.0, Travel.Car), 0.01)
        assertEquals(17.5, NavMath.zoomFor(20 / 3.6, 2000.0, Travel.Car), 0.01)
        assertEquals(18.5, NavMath.zoomFor(1.3, 50.0, Travel.Foot), 0.01)
        assertTrue(NavMath.zoomFor(8.0, 500.0, Travel.Car) < NavMath.zoomFor(8.0, 100.0, Travel.Car))
    }

    @Test fun theToleranceFollowsTheWayAndTheGps() {
        assertEquals(30.0, NavMath.tolerance(Travel.Foot, 5f), 0.01)
        assertEquals(60.0, NavMath.tolerance(Travel.Car, 5f), 0.01)
        assertEquals(90.0, NavMath.tolerance(Travel.Car, 60f), 0.01)
        assertEquals(150.0, NavMath.tolerance(Travel.Foot, 400f), 0.01)
    }

    @Test fun theCallsComeSoonerAtSpeedAndOnceForEachStep() {
        val (nearSlow, farSlow) = NavMath.lead(1.4)
        val (nearFast, farFast) = NavMath.lead(30.0)
        assertTrue(nearFast > nearSlow && farFast > farSlow)
        val n = Nav()
        assertEquals(0, NavMath.due(n, 3, 2000.0, 14.0))
        assertEquals(1, NavMath.due(n, 3, 340.0, 14.0))
        assertEquals(0, NavMath.due(n, 3, 330.0, 14.0))
        assertEquals(2, NavMath.due(n, 3, 80.0, 14.0))
        assertEquals(0, NavMath.due(n, 3, 40.0, 14.0))
        // the next step is a new call, and a near one that was not preceded by a far one does not make the far one come after
        assertEquals(2, NavMath.due(n, 4, 60.0, 14.0))
        assertEquals(0, NavMath.due(n, 4, 200.0, 14.0))
    }

    @Test fun distancesAreSaidRounded() {
        assertEquals(10.0, NavMath.spoken(4.0), 0.0)
        assertEquals(130.0, NavMath.spoken(126.0), 0.0)
        assertEquals(350.0, NavMath.spoken(333.0), 0.0)
        assertEquals(1200.0, NavMath.spoken(1234.0), 0.0)
    }

    @Test fun thePositionIsPutOnTheLineAndTheDistanceAlongIsRight() {
        val line = north(10)
        val s = NavMath.snap(line, 45.0 + 250.0 / 111_195.0, 9.0 + 20.0 / 78_000.0)!!
        assertEquals(2, s.index)
        assertEquals(50.0, s.along, 1.0)
        assertEquals(20.0, s.distance, 1.5)
        assertEquals(9.0, s.lon, 1e-9)
        // reading in order: from the second half a point near the start is not taken for the road
        val back = NavMath.snap(north(30) + north(30).asReversed(), 45.0 + 100.0 / 111_195.0, 9.0, from = 30)!!
        assertTrue(back.index >= 30)
        assertNull(NavMath.snap(listOf(1.0 to 1.0), 1.0, 1.0))
    }

    @Test fun stepsArePassedByTheMetersEvenWhenTheGpsSkipsTheirCircle() {
        val steps = listOf(
            Step("depart", "", "A", 500.0, 0.0, 0.0), Step("turn", "left", "B", 500.0, 0.0, 0.0), Step("turn", "right", "C", 500.0, 0.0, 0.0), Step("arrive", "", "", 0.0, 0.0, 0.0),
        )
        val starts = NavMath.stepStarts(steps, 1500.0)
        assertEquals(listOf(0.0, 500.0, 1000.0, 1500.0), starts.toList())
        assertEquals(0, NavMath.advanceAlong(starts, 0, 300.0))
        assertEquals(1, NavMath.advanceAlong(starts, 0, 490.0))
        assertEquals(2, NavMath.advanceAlong(starts, 0, 1100.0))
        // the steps are scaled to the line (the server's lengths are a little different)
        assertEquals(1000.0, NavMath.stepStarts(steps, 3000.0)[1], 0.01)
    }

    @Test fun anArrivalAtAStopIsCountedButNotTheEnd() {
        val steps = listOf(
            Step("depart", "", "", 100.0, 0.0, 0.0), Step("arrive", "", "", 0.0, 0.0, 0.0), Step("depart", "", "", 100.0, 0.0, 0.0), Step("arrive", "", "", 0.0, 0.0, 0.0),
        )
        assertEquals(1, NavMath.passedStops(steps, 0, 2))
        assertEquals(1, NavMath.passedStops(steps, 0, 3))
        assertEquals(0, NavMath.passedStops(steps, 1, 3))
        assertEquals(0, NavMath.passedStops(steps, 0, 0))
    }

    @Test fun theStepAfterTheNextSkipsTheDepartOfAStop() {
        val steps = listOf(Step("depart", "", "", 1.0, 0.0, 0.0), Step("turn", "left", "", 1.0, 0.0, 0.0), Step("arrive", "", "", 0.0, 0.0, 0.0), Step("depart", "", "", 1.0, 0.0, 0.0), Step("turn", "right", "", 1.0, 0.0, 0.0))
        assertEquals("left", NavMath.upcoming(steps, 0, 0)!!.modifier)
        assertEquals("arrive", NavMath.upcoming(steps, 0, 1)!!.type)
        assertEquals("right", NavMath.upcoming(steps, 2, 0)!!.modifier)
        assertNull(NavMath.upcoming(steps, 4, 0))
    }

    @Test fun theVoiceLevelsAndTheBuzz() {
        fun step(modifier: String, type: String = "turn") = Step(type, modifier, "", 1.0, 0.0, 0.0)
        assertTrue(NavMath.important(step("right")))
        assertTrue(NavMath.important(step("uturn")))
        assertTrue(NavMath.important(step("", "roundabout")))
        assertTrue(NavMath.important(step("", "arrive")))
        assertFalse(NavMath.important(step("slight left")))
        assertFalse(NavMath.important(step("straight")))
        assertEquals(listOf(0L, 90L, 90L, 90L), NavMath.vibration(step("sharp left"))!!.toList())
        assertEquals(listOf(0L, 380L), NavMath.vibration(step("slight right"))!!.toList())
        assertNotNull(NavMath.vibration(step("uturn")))
        assertNull(NavMath.vibration(step("straight")))
    }

    @Test fun theSpeedWarningDoesNotFlicker() {
        assertFalse(NavMath.over(120.0, 0, false))
        assertFalse(NavMath.over(49.0, 50, false))
        assertTrue(NavMath.over(51.0, 50, false))
        assertTrue(NavMath.over(48.0, 50, true))
        assertFalse(NavMath.over(46.0, 50, true))
    }

    @Test fun theTimeLeftTrustsTheRealSpeedMoreAndMore() {
        // 10 km left of a route of 20 km in 1200 s: the server says 600 s
        assertEquals(600.0, NavMath.eta(10_000.0, 20_000.0, 1200.0, null, 0.0, Travel.Car), 0.01)
        // after three minutes at 5 m/s (a jam) by car: 70% of the real 2000 s and 30% of 600 s
        assertEquals(0.7 * 2000 + 0.3 * 600, NavMath.eta(10_000.0, 20_000.0, 1200.0, 5.0, 180.0, Travel.Car), 0.01)
        // on foot the pace is yours: 90%
        assertEquals(0.9 * 2000 + 0.1 * 600, NavMath.eta(10_000.0, 20_000.0, 1200.0, 5.0, 400.0, Travel.Foot), 0.01)
        // a minute of data counts a third
        assertEquals(1.0 / 3 * 0.7 * 2000 + (1 - 1.0 / 3 * 0.7) * 600, NavMath.eta(10_000.0, 20_000.0, 1200.0, 5.0, 60.0, Travel.Car), 0.5)
        val speeds = NavMath.Speeds(60_000)
        speeds.add(0, 0.2); speeds.add(1000, 5.0); speeds.add(2000, 5.0)
        assertNull(speeds.average())
        speeds.add(3000, 7.0)
        assertEquals(5.67, speeds.average()!!, 0.01)
        assertEquals(2.0, speeds.spanSeconds(), 0.01)
        speeds.add(70_000, 6.0)
        assertNull(speeds.average())
    }

    @Test fun theGpsIsAskedOftenAtATurnAndSeldomOnALongStraight() {
        assertEquals(1000L, NavMath.gps(14.0, 200.0).minTimeMs)
        assertEquals(1000L, NavMath.gps(1.4, 100.0).minTimeMs)
        assertEquals(1000L, NavMath.gps(14.0, 900.0).minTimeMs)
        assertEquals(4000L, NavMath.gps(30.0, 3000.0).minTimeMs)
        assertEquals(1000L, NavMath.gps(1.4, 3000.0).minTimeMs)
    }

    @Test fun withNoPlaceTheMapGoesDarkByTheClock() {
        assertTrue(NavMath.night(0L, null, null, 19)); assertTrue(NavMath.night(0L, null, null, 23)); assertTrue(NavMath.night(0L, null, null, 5))
        assertFalse(NavMath.night(0L, null, null, 6)); assertFalse(NavMath.night(0L, null, null, 12)); assertFalse(NavMath.night(0L, null, null, 18))
    }

    @Test fun lanesCameFromTheServerAndAreRead() {
        val json = """{"code":"Ok","routes":[{"distance":100,"duration":10,"geometry":{"coordinates":[[9,45],[9.001,45]]},"legs":[{"steps":[
            {"distance":100,"name":"A","maneuver":{"type":"turn","modifier":"right","location":[9.001,45]},"intersections":[{"lanes":[
            {"valid":false,"indications":["left"]},{"valid":true,"indications":["straight","right"]},{"valid":true,"indications":["right"]}]}]}]}]}]}"""
        val step = MapsNet.parseRoutes(json)!!.first().steps.first()
        assertEquals("-left|+straight,right|+right", step.lanes)
        val lanes = NavMath.lanes(step.lanes)
        assertEquals(3, lanes.size)
        assertFalse(lanes[0].valid)
        assertEquals(listOf("straight", "right"), lanes[1].indications)
        assertEquals(90f, NavMath.laneAngle("right"), 0f)
        assertTrue(NavMath.lanes("").isEmpty())
    }

    @Test fun theLanesSurviveASavedRoute() {
        val step = Step("turn", "left", "Via X", 10.0, 1.0, 2.0, lanes = "+left|-straight")
        val kept = MapsStore.decodeRoutes(MapsStore.encodeRoutes(listOf(SavedRoute("n", Travel.Car, Route(listOf(1.0 to 2.0, 3.0 to 4.0), 10.0, 5.0, listOf(step)), 1L))))
        assertEquals("+left|-straight", kept.single().route.steps.single().lanes)
    }

    @Test fun aDriveIsKeptForARestartAndNotForever() {
        val route = Route(north(5), 400.0, 50.0, listOf(Step("depart", "", "A", 400.0, 45.0, 9.0), Step("arrive", "", "", 0.0, 45.0036, 9.0)), fromFile = true)
        val text = NavMath.encode(route, listOf(Place("Home", 45.0036, 9.0)), Travel.Foot, 1, 1_000L)
        val back = NavMath.decode(text, 2_000L)!!
        assertEquals(1, back.index)
        assertEquals(Travel.Foot, back.travel)
        assertTrue(back.fromFile)
        assertTrue(back.route.fromFile)
        assertEquals("Home", back.stops.single().name)
        assertEquals(5, back.route.points.size)
        assertNull(NavMath.decode(text, 1_000L + 4 * 3_600_000L))
        assertNull(NavMath.decode("not json", 2_000L))
    }

    @Test fun aSimulatedDriveRunsAlongTheLineWithTheRightHeading() {
        val line = north(11)
        val (lat, _, heading) = NavMath.along(line, 500.0)
        assertEquals(45.0 + 500.0 / 111_195.0, lat, 1e-5)
        assertEquals(0f, heading, 1f)
        val (endLat, _, _) = NavMath.along(line, 99_999.0)
        assertEquals(line.last().first, endLat, 1e-9)
    }

    // --- the options

    @Test fun theOptionsThatShowWhereYouAreGoingStartOff() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertFalse(store.on(MapsOption.NavNotice))
        assertFalse(store.on(MapsOption.NavLock))
        assertFalse(store.on(MapsOption.BackupMaps))
        assertFalse(store.on(MapsOption.NavKeys))
        assertTrue(store.on(MapsOption.NavNight))
        assertEquals(0, store.navVoice)
        assertEquals(0, store.speedLimit)
        store.navVoice = 9; store.speedLimit = 500
        assertEquals(3, store.navVoice)
        assertEquals(200, store.speedLimit)
    }

    @Test fun labelsAndNamesAreKeptAndCleared() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        store.setLabel("t:a.gpx", "  Work  ")
        store.setLabel("r:5", "Work")
        store.setTrackName("a.gpx", "Morning run")
        assertEquals("Work", store.labels()["t:a.gpx"])
        assertEquals(listOf("Work"), MapsTracks.labelsIn(store.labels()))
        assertEquals("Morning run", store.trackNames()["a.gpx"])
        store.setLabel("t:a.gpx", " ")
        assertFalse(store.labels().containsKey("t:a.gpx"))
        assertTrue(MapsTracks.shown(store.labels(), "r:5", "Work"))
        assertFalse(MapsTracks.shown(store.labels(), "r:5", "Home"))
        assertTrue(MapsTracks.shown(store.labels(), "t:b.gpx", ""))
    }

    // --- tracks

    /** A walk of [n] readings 10 m apart, one every 10 s (1 m/s), climbing 1 m every 5 readings, with a pause of 3 readings in the middle. */
    private fun walk(n: Int = 60, start: Long = 1_000_000L) = List(n) {
        val still = it in 30..32
        val step = if (it < 30) it else if (still) 30 else it - 3
        TrackPoint(45.0 + step * 10.0 / 111_195.0, 9.0, start + it * 10_000L, 100.0 + it / 5)
    }

    @Test fun aGpxKeepsItsTimesAndHeights() {
        val text = MapsTracks.write("Walk", walk(5))
        val back = MapsTracks.parse(text)
        assertEquals(5, back.size)
        assertEquals(1_000_000L, back[0].time)
        assertEquals(100.0, back[0].ele!!, 0.01)
        assertEquals(45.0 + 10.0 / 111_195.0, back[1].lat, 1e-6)
        // the lines of the older reader still read it
        assertEquals(5, MapsFiles.linePoints(text).size)
        // a file that is only a route is read as a route
        assertEquals(2, MapsTracks.parse("""<gpx><rte><rtept lat="1" lon="2"/><rtept lat="1.1" lon="2"/></rte></gpx>""").size)
        assertTrue(MapsTracks.parse("nothing").isEmpty())
    }

    @Test fun theStatsOfATrip() {
        val st = MapsTracks.stats(walk())
        assertEquals(560.0, st.meters, 6.0)
        // 59 readings 10 s apart, three of them (the pause) not moving
        assertTrue(st.movingSeconds in 520.0..570.0)
        assertEquals(590.0, st.totalSeconds, 0.01)
        assertEquals(3.6, st.avgKmh, 0.4)
        assertTrue(st.maxKmh in 3.0..4.5)
        assertTrue(st.hasHeights)
        assertTrue(st.up in 5.0..15.0)
        assertEquals(0.0, st.down, 1.5)
        assertTrue(st.speeds.size <= MapsTracks.SERIES)
    }

    @Test fun aTrackWithoutTimesOrHeightsSaysNothingWrong() {
        val st = MapsTracks.stats(walk().map { TrackPoint(it.lat, it.lon) })
        assertEquals(0.0, st.avgKmh, 0.0)
        assertEquals(0.0, st.movingSeconds, 0.0)
        assertFalse(st.hasHeights)
        assertTrue(st.heights.isEmpty())
    }

    @Test fun simplifyDropsPointsOnAStraightLineAndKeepsTheBends() {
        val line = north(50).map { TrackPoint(it.first, it.second) } + List(20) { TrackPoint(45.0 + 4_900.0 / 111_195.0, 9.0 + (it + 1) * 100.0 / 78_000.0) }
        val few = MapsTracks.simplify(line, 5.0)
        assertEquals(3, few.size)
        assertEquals(line.first().lat, few.first().lat, 0.0)
        assertEquals(line.last().lon, few.last().lon, 0.0)
        assertTrue(few.any { Math.abs(it.lat - (45.0 + 4_900.0 / 111_195.0)) < 1e-9 && it.lon == 9.0 })
        assertEquals(2, MapsTracks.simplify(line.take(2), 5.0).size)
    }

    @Test fun trimCutsTheEndsByMeters() {
        val pts = north(11).map { TrackPoint(it.first, it.second) }
        val cut = MapsTracks.trim(pts, 250.0, 150.0)!!
        assertEquals(6, cut.size)
        assertEquals(pts[3].lat, cut.first().lat, 1e-9)
        assertEquals(pts[8].lat, cut.last().lat, 1e-9)
        assertNull(MapsTracks.trim(pts, 900.0, 90.0))
        assertNull(MapsTracks.trim(pts.take(1), 0.0, 0.0))
    }

    @Test fun mergeKeepsTheOrderOfTime() {
        val early = walk(3, 1_000L)
        val late = walk(3, 9_000_000L)
        val merged = MapsTracks.merge(listOf(late, early))
        assertEquals(6, merged.size)
        assertEquals(1_000L, merged.first().time)
        assertEquals(9_020_000L, merged.last().time)
    }

    @Test fun theThumbnailFillsASquareWithTheNorthUp() {
        val t = MapsTracks.thumb(listOf(45.0 to 9.0, 45.01 to 9.0, 45.01 to 9.01))
        assertEquals(3, t.size)
        t.forEach { assertTrue(it.first in 0f..1f && it.second in 0f..1f) }
        // the first point is the south-west one: lowest on the picture
        assertTrue(t[0].second > t[1].second)
        assertTrue(MapsTracks.thumb(listOf(1.0 to 1.0)).isEmpty())
        assertEquals(48, MapsTracks.thumb(north(500)).size)
    }

    @Test fun trackColorsFollowTheAge() {
        val day = 86_400_000L
        assertEquals(0, MapsTracks.ageClass(2 * day))
        assertEquals(1, MapsTracks.ageClass(20 * day))
        assertEquals(2, MapsTracks.ageClass(200 * day))
        assertEquals(3, MapsTracks.ageClass(900 * day))
        assertEquals(4, MapsTracks.AGE_COLORS.size)
    }

    @Test fun anImportedTrackIsDatedByItsFirstPointAndNeverOverwrites() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pts = walk(4, 1_700_000_000_000L)
        val one = MapsTracks.save(context, pts, byFirstPoint = true)!!
        val two = MapsTracks.save(context, pts, byFirstPoint = true)!!
        assertTrue(one.exists() && two.exists())
        assertTrue(one.name != two.name)
        assertEquals(4, MapsTracks.parse(one.readText()).size)
        val info = MapsTracks.info(one)
        assertEquals(1_700_000_000_000L, info.startMs)
        assertEquals(30.0, info.seconds, 0.01)
        assertTrue(info.meters > 20)
        assertNull(MapsTracks.save(context, pts.take(1)))
        one.delete(); two.delete()
    }

    @Test fun theDistanceOfAnEmptyLineIsZero() {
        assertEquals(0.0, MapsTracks.meters(emptyList()), 0.0)
        assertEquals(Geo.distance(45.0, 9.0, 45.001, 9.0), MapsTracks.meters(listOf(TrackPoint(45.0, 9.0), TrackPoint(45.001, 9.0))), 0.01)
    }
}
