package com.metrowin.launcher

import android.content.Context
import android.content.res.Configuration
import android.location.Location
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.ClosedRoads
import com.metrowin.launcher.maps.FixFilter
import com.metrowin.launcher.maps.Follower
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.GpsNote
import com.metrowin.launcher.maps.Gps
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.NavConfig
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.NavSession
import com.metrowin.launcher.maps.Nav
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.RestWatch
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SignalWatch
import com.metrowin.launcher.maps.Speech
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.mapsDir
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * The position and the drive (MT49 to MT72): the filter of the GPS, the stop, the weak signal, the heading, the height, the matching of the position on the route with tracks made by
 * hand (a tunnel, a ramp, a roundabout, a road that comes back beside itself: there are no recorded tracks in the project, so the shapes are drawn here in meters and turned into
 * fixes), the rule of the three fixes, the choice of a new route, the words with plurals, and the drive taken up again from a bad file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsGpsTest {
    private val lat0 = 45.4642
    private val lon0 = 9.19
    private val t0 = 1_700_000_000_000L

    /** A place [x] meters east and [y] meters north of the origin. */
    private fun at(x: Double, y: Double) = lat0 + y / 111_195.0 to lon0 + x / (111_195.0 * cos(Math.toRadians(lat0)))
    private fun xy(f: Location) = (f.longitude - lon0) * 111_195.0 * cos(Math.toRadians(lat0)) to (f.latitude - lat0) * 111_195.0

    private fun fix(x: Double, y: Double, t: Int, speed: Float? = 10f, bearing: Float? = 90f, acc: Float = 5f, provider: String = "gps") = Location(provider).apply {
        val p = at(x, y)
        latitude = p.first; longitude = p.second; time = t0 + t * 1000L; accuracy = acc
        speed?.let { this.speed = it }
        bearing?.let { this.bearing = it }
    }

    /** A line of points every [step] meters along the segments between the corners. */
    private fun line(vararg corners: Pair<Double, Double>, step: Double = 20.0): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>()
        for (i in 0 until corners.size - 1) {
            val (ax, ay) = corners[i]; val (bx, by) = corners[i + 1]
            val n = maxOf(1, (hypot(bx - ax, by - ay) / step).toInt())
            for (k in 0 until n) out += at(ax + (bx - ax) * k / n, ay + (by - ay) * k / n)
        }
        out += at(corners.last().first, corners.last().second)
        return out
    }

    private fun follower(points: List<Pair<Double, Double>>) = Follower(points, NavMath.cumulative(points))

    // --- MT49, MT50: the filter

    private fun rms(values: List<Double>) = sqrt(values.map { it * it }.average())

    @Test fun theKalmanFilterSmoothsAPhoneThatStandsStill() {
        val random = java.util.Random(42)
        val filter = FixFilter()
        val raw = ArrayList<Double>(); val smooth = ArrayList<Double>()
        for (t in 0 until 120) {
            val f = fix(random.nextGaussian() * 6, random.nextGaussian() * 6, t, speed = 0f, bearing = null, acc = 8f)
            val g = filter.accept(f)!!
            if (t >= 60) { raw += hypot(xy(f).first, xy(f).second); smooth += hypot(xy(g).first, xy(g).second) }
        }
        assertTrue("raw ${rms(raw)} smooth ${rms(smooth)}", rms(smooth) < 0.6 * rms(raw))
    }

    @Test fun theKalmanFilterFollowsAWalkerWithoutLagging() {
        val random = java.util.Random(7)
        val filter = FixFilter()
        val rawErr = ArrayList<Double>(); val smoothErr = ArrayList<Double>(); val along = ArrayList<Double>()
        for (t in 0 until 150) {
            val trueX = 1.4 * t
            val f = fix(trueX + random.nextGaussian() * 5, random.nextGaussian() * 5, t, speed = 1.4f, bearing = 90f, acc = 6f)
            val g = filter.accept(f)!!
            if (t >= 60) { rawErr += hypot(xy(f).first - trueX, xy(f).second); smoothErr += hypot(xy(g).first - trueX, xy(g).second); along += xy(g).first - trueX }
        }
        assertTrue("raw ${rms(rawErr)} smooth ${rms(smoothErr)}", rms(smoothErr) < rms(rawErr))
        assertTrue("lag ${along.average()}", abs(along.average()) < 2.0)
    }

    @Test fun aFastCarIsNotSmoothed() {
        val filter = FixFilter()
        val f = fix(100.0, 0.0, 0, speed = 20f)
        assertTrue(filter.accept(f) === f)
        val g = fix(120.0, 3.0, 1, speed = 20f)
        assertTrue(filter.accept(g) === g)
    }

    @Test fun anAccuracyTooPoorForTheSpeedIsThrownAway() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(0.0, 0.0, 0, speed = 15f)))
        assertNull("70 m at 54 km/h", filter.accept(fix(15.0, 0.0, 1, speed = 15f, acc = 70f)))
        assertNotNull("30 m at 54 km/h", filter.accept(fix(30.0, 0.0, 2, speed = 15f, acc = 30f)))
        val still = FixFilter()
        assertNotNull(still.accept(fix(0.0, 0.0, 0, speed = 0f, bearing = null)))
        assertNotNull("70 m standing", still.accept(fix(2.0, 0.0, 1, speed = 0f, bearing = null, acc = 70f)))
        assertNull("150 m standing", still.accept(fix(3.0, 0.0, 2, speed = 0f, bearing = null, acc = 150f)))
    }

    @Test fun aJumpNoCarCanMakeIsThrownAwayButARealMoveIsTakenAfterFourInARow() {
        val filter = FixFilter()
        for (t in 0 until 10) assertNotNull(filter.accept(fix(t * 15.0, 0.0, t, speed = 15f)))
        // A glitch: 1 km away one second later, then back where the car is.
        assertNull(filter.accept(fix(135.0 + 1000, 0.0, 10, speed = 15f)))
        assertNotNull("the next real fix", filter.accept(fix(150.0, 0.0, 11, speed = 15f)))
        // A true move (the signal came back after a tunnel far on): four are doubted, the fifth is believed.
        val far = FixFilter()
        assertNotNull(far.accept(fix(0.0, 0.0, 0, speed = 15f)))
        for (t in 1..4) assertNull("doubted $t", far.accept(fix(5000.0 + t * 15, 0.0, t, speed = 15f)))
        assertNotNull(far.accept(fix(5075.0, 0.0, 5, speed = 15f)))
    }

    @Test fun aLongSilenceAllowsALongMove() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(0.0, 0.0, 0, speed = 20f)))
        assertNotNull("30 s later, 600 m on", filter.accept(fix(600.0, 0.0, 30, speed = 20f)))
    }

    @Test fun theFixesOfTheNetworkAndOfASimulatedDrivePassAsTheyAre() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(0.0, 0.0, 0)))
        val net = fix(3000.0, 0.0, 1, acc = 900f, provider = "network")
        assertTrue(filter.accept(net) === net)
        val sim = fix(9000.0, 0.0, 2, acc = 5f, provider = "sim")
        assertTrue(filter.accept(sim) === sim)
    }

    @Test fun aGpxPlayedAsLocationsGoesThroughTheFilterWhole() {
        val gpx = "<gpx><trk><trkseg>" + (0..60).joinToString("") { val p = at(it * 14.0, 0.0); "<trkpt lat=\"${p.first}\" lon=\"${p.second}\"/>" } + "</trkseg></trk></gpx>"
        val fixes = GpxReplay.locations(gpx)
        assertEquals(61, fixes.size)
        assertEquals(14f, fixes[10].speed, 0.2f)
        assertEquals(90f, fixes[10].bearing, 0.5f)
        val filter = FixFilter()
        assertEquals(61, fixes.count { filter.accept(it) != null })
    }

    // --- MT52, MT51, MT55, MT56

    @Test fun aStopIsTwentySecondsUnderHalfAMeterASecond() {
        val rest = RestWatch()
        for (t in 0..18) assertFalse("at $t s", rest.update(fix(0.0, 0.0, t, speed = 0.2f)))
        assertFalse(rest.resting)
        assertTrue("20 s", rest.update(fix(0.0, 0.0, 20, speed = 0.2f)))
        assertTrue(rest.resting)
        assertFalse("still at rest, nothing changes", rest.update(fix(0.0, 0.0, 21, speed = 0.1f)))
        assertTrue("moving again", rest.update(fix(1.0, 0.0, 22, speed = 1.0f)))
        assertFalse(rest.resting)
        // Slow for a while but not 20 s: not a stop.
        for (t in 23..40) rest.update(fix(0.0, 0.0, t, speed = 0.2f))
        rest.update(fix(0.0, 0.0, 41, speed = 2f))
        assertFalse(rest.resting)
    }

    @Test fun aFixWithNoSpeedCountsAsSlowWhileItStaysNearWhereTheStopBegan() {
        val rest = RestWatch()
        for (t in 0..25) rest.update(fix(t * 0.2, 0.0, t, speed = null, bearing = null))
        assertTrue(rest.resting)
        rest.update(fix(40.0, 0.0, 26, speed = null, bearing = null))
        assertFalse(rest.resting)
    }

    @Test fun theWeakSignalShowsAfterAWhileAndDoesNotBlink() {
        val w = SignalWatch(8_000, 4_000)
        assertFalse(w.update(0, true)); assertFalse(w.update(7_900, true))
        assertTrue(w.update(8_000, true))
        // A good second in the middle does not hide it, and a bad one after does not restart it.
        assertTrue(w.update(9_000, false)); assertTrue(w.update(10_000, true)); assertTrue(w.update(11_000, false))
        assertTrue(w.update(14_900, false))
        assertFalse(w.update(15_000, false))
        // A short bad moment is never shown.
        assertFalse(w.update(16_000, true)); assertFalse(w.update(20_000, true)); assertFalse(w.update(21_000, false))
    }

    @Test fun theHeadingTurnsTheMapOnlyWhenItIsTrusted() {
        // speed, has a bearing, bearing accuracy, speed accuracy -> trusted
        val table = listOf(
            listOf(5f, true, null, null, true), listOf(5f, true, 10f, 1f, true), listOf(5f, true, 50f, 1f, false), listOf(5f, true, 10f, 3f, false),
            listOf(0.5f, true, null, null, false), listOf(5f, false, null, null, false), listOf(1f, true, 30f, 0.5f, true), listOf(1f, true, 31f, 0.5f, false),
        )
        for (r in table) assertEquals(r.toString(), r[4], Gps.trustHeading(r[0] as Float, r[1] as Boolean, r[2] as Float?, r[3] as Float?))
        val f = fix(0.0, 0.0, 0, speed = 10f, bearing = 80f).apply { bearingAccuracyDegrees = 60f }
        assertFalse(Gps.trustHeading(f))
        assertTrue(Gps.trustHeading(fix(0.0, 0.0, 0, speed = 10f, bearing = 80f)))
    }

    @Test fun theHeightIsAboveTheSeaWhenAndroidKnowsAndAboveTheEllipsoidWhenNot() {
        val plain = fix(0.0, 0.0, 0).apply { altitude = 147.0 }
        assertEquals(147.0, Gps.altitude(plain)!!, 0.001)
        val geoid = fix(0.0, 0.0, 0).apply { altitude = 147.0; mslAltitudeMeters = 100.0; mslAltitudeAccuracyMeters = 3f }
        assertEquals(100.0, Gps.altitude(geoid)!!, 0.001)
        assertNull(Gps.altitude(fix(0.0, 0.0, 0)))
    }

    // --- MT58, MT59, MT60, MT61: the position on the route, with tracks drawn by hand

    /** The fixes of a car at [speed] along [route] from meter [from] to meter [to], one a second, with a little noise that does not repeat. */
    private fun drive(route: List<Pair<Double, Double>>, from: Double, to: Double, speed: Double, noise: Double = 0.0, seed: Long = 1, firstT: Int = 0): List<Location> {
        val random = java.util.Random(seed)
        val out = ArrayList<Location>()
        var m = from; var t = firstT
        while (m <= to) {
            val (lat, lon, heading) = NavMath.along(route, m)
            val x = (lon - lon0) * 111_195.0 * cos(Math.toRadians(lat0)) + random.nextGaussian() * noise
            val y = (lat - lat0) * 111_195.0 + random.nextGaussian() * noise
            out += fix(x, y, t, speed = speed.toFloat(), bearing = heading, acc = maxOf(5.0, noise * 1.5).toFloat())
            m += speed; t++
        }
        return out
    }

    @Test fun inATunnelThePositionGoesOnAlongTheRouteAtTheSpeedItHad() {
        val road = line(0.0 to 0.0, 3000.0 to 0.0)
        val f = follower(road)
        val before = drive(road, 0.0, 800.0, 20.0)
        for (fx in before) f.update(fx, Travel.Car)
        val realAt = before.last().time
        // The signal is lost: from the 3rd second a guess every second.
        var last: Location? = null
        for (s in 3..30) {
            val now = realAt + s * 1000L
            val g = f.blind(now, realAt)
            assertNotNull("second $s", g)
            val r = f.update(g!!, Travel.Car)
            assertTrue(r.onRoad)
            last = g
        }
        // 800 + 30 s at 20 m/s on the road is 1400 m (the last fix was at 800: the guess of second 30 is at 800 + 30 * 20 - what had gone by at s=3).
        val expected = 800.0 + 20.0 * 30
        assertEquals(expected, xy(last!!).first, 25.0)
        // The signal comes back, 600 m on, and is the same place: no jump, no step is skipped.
        val after = drive(road, expected, expected + 100, 20.0, firstT = 31 + 40)
        val r = f.update(after.first(), Travel.Car)
        assertTrue(r.onRoad)
        assertEquals(expected, f.along, 30.0)
        // Two minutes of silence is not a tunnel.
        assertNull(f.blind(realAt + 121_000L, realAt))
    }

    @Test fun aSlowCarOrTheEndOfTheLineIsNotGuessedThrough() {
        val road = line(0.0 to 0.0, 500.0 to 0.0)
        val slow = follower(road)
        for (fx in drive(road, 0.0, 50.0, 2.0)) slow.update(fx, Travel.Car)
        assertNull(slow.blind(t0 + 60_000L, t0 + 30_000L))
        val end = follower(road)
        val fast = drive(road, 0.0, 400.0, 20.0)
        for (fx in fast) end.update(fx, Travel.Car)
        assertNull("past the end", end.blind(fast.last().time + 20_000L, fast.last().time))
    }

    @Test fun aRoadThatComesBackBesideItselfIsNotTakenForTheWayOut() {
        // Out east on y=0, a hairpin, back west on y=20, on to the north: the car is on the outward leg at x=200 and the GPS puts it 12 m north.
        val road = line(0.0 to 0.0, 400.0 to 0.0, 400.0 to 20.0, 0.0 to 20.0, step = 20.0)
        val cum = NavMath.cumulative(road)
        val p = at(200.0, 12.0)
        val plain = NavMath.snap(road, p.first, p.second, 0)!!
        assertTrue("the nearest segment alone picks the leg that comes back (index ${plain.index})", plain.index > 20)
        val matched = NavMath.match(road, cum, p.first, p.second, 0, 5f, 90.0)!!
        assertTrue("with the heading it stays on the way out (index ${matched.index})", matched.index < 15)
        // A fix that would put the car 800 m further on in a second is not looked at.
        val far = NavMath.match(road, cum, at(100.0, 0.0).first, at(100.0, 0.0).second, 0, 5f, 90.0, reach = 60.0)!!
        assertTrue(far.along <= 100.0 && far.index <= 5)
    }

    @Test fun aRoundaboutIsFollowedAroundWithoutLeavingTheRoad() {
        // In from the west on y=0, a counter-clockwise half circle of 25 m around (25, 0)... then out to the north.
        val circle = (0..18).map { k -> val a = Math.toRadians(180.0 + k * 10.0 - 90.0 + 90.0); 25 + 25 * cos(a - Math.toRadians(180.0)) to 25 * Math.sin(a - Math.toRadians(180.0)) }
        val road = line(-150.0 to 0.0, 0.0 to 0.0, step = 10.0) + circle.map { at(it.first, it.second) }.drop(1) + line(25.0 to 25.0, 25.0 to 200.0, step = 10.0).drop(1)
        val f = follower(road)
        val fixes = drive(road, 0.0, NavMath.cumulative(road).last() - 5, 8.0, noise = 4.0, seed = 3)
        var worstOff = 0
        var lastPassed = 0
        for (fx in fixes) {
            f.update(fx, Travel.Car)
            worstOff = maxOf(worstOff, f.off)
            assertTrue("never goes back", f.passed >= lastPassed)
            lastPassed = f.passed
        }
        assertTrue("off the road $worstOff fixes in a row", worstOff < NavMath.OFF_FIXES)
        assertTrue("reached the end ${f.passed} of ${road.size}", f.passed >= road.size - 4)
    }

    @Test fun aRampTheCarDoesNotTakeIsLeftAfterTheToleranceAndThreeFixes() {
        // The route leaves the main road by a ramp at x=500 (20 degrees to the right); the car keeps going straight.
        val ramp = line(0.0 to 0.0, 500.0 to 0.0, 1000.0 to -182.0, step = 20.0)
        val f = follower(ramp)
        val straight = (0..60).map { fix(it * 20.0, 0.0, it, speed = 20f, bearing = 90f) }
        var offAt = -1
        for ((i, fx) in straight.withIndex()) {
            val r = f.update(fx, Travel.Car)
            if (f.off >= NavMath.OFF_FIXES && offAt < 0) offAt = i
            if (!r.onRoad && i * 20.0 < 500.0) fail("off before the ramp at $i")
        }
        assertTrue("left the road at fix $offAt", offAt in 1..60)
        val lateral = (straight[offAt].let { xy(it).first } - 500.0) * Math.tan(Math.toRadians(20.0))
        assertTrue("left after 60 m of tolerance ($lateral m)", lateral > 55.0)
        assertTrue("and no later than three fixes after", lateral < 60.0 + 3 * 20.0 * 0.4 + 10.0)
    }

    private fun fail(m: String): Unit = org.junit.Assert.fail(m)

    @Test fun theRoadIsLeftOnlyAfterThreeFixesInARow() {
        assertEquals(1, NavMath.countOff(0, false, true, 5f))
        assertEquals(2, NavMath.countOff(1, false, true, 5f))
        assertEquals(3, NavMath.countOff(2, false, true, 5f))
        assertEquals("a fix on the road clears the count", 0, NavMath.countOff(2, true, true, 5f))
        assertEquals("a very wide circle says nothing", 2, NavMath.countOff(2, false, true, 100f))
        assertEquals("no accuracy counts", 3, NavMath.countOff(2, false, false, 0f))
        val road = line(0.0 to 0.0, 2000.0 to 0.0)
        val f = follower(road)
        f.update(fix(100.0, 0.0, 0), Travel.Car)
        f.update(fix(120.0, 200.0, 1), Travel.Car); f.update(fix(140.0, 200.0, 2), Travel.Car)
        assertTrue("two off, no new route yet", f.off < NavMath.OFF_FIXES)
        f.update(fix(160.0, 0.0, 3), Travel.Car)
        assertEquals("back on the road", 0, f.off)
        for (t in 4..6) f.update(fix(100.0 + t * 20, 200.0, t), Travel.Car)
        assertEquals(NavMath.OFF_FIXES, f.off)
    }

    // --- MT68: when the calls are made

    @Test fun theCallsAreMadeAtTheRightMomentForEachSpeed() {
        // speed m/s, meters to the turn -> call (0 none, 1 far, 2 near), on a fresh step
        val table = listOf(
            listOf(0.0, 400.0, 0), listOf(0.0, 300.0, 1), listOf(0.0, 100.0, 1), listOf(0.0, 45.0, 2),
            listOf(14.0, 360.0, 0), listOf(14.0, 340.0, 1), listOf(14.0, 90.0, 1), listOf(14.0, 80.0, 2),
            listOf(30.0, 800.0, 0), listOf(30.0, 750.0, 1), listOf(30.0, 190.0, 1), listOf(30.0, 180.0, 2),
            listOf(40.0, 1100.0, 0), listOf(40.0, 1000.0, 1), listOf(40.0, 250.0, 1), listOf(40.0, 240.0, 2),
            listOf(60.0, 1600.0, 0), listOf(60.0, 1500.0, 1), listOf(60.0, 310.0, 1), listOf(60.0, 300.0, 2),
        )
        for (r in table) assertEquals(r.toString(), r[2], NavMath.due(Nav(), 1, r[1] as Double, r[0] as Double))
    }

    @Test fun eachCallIsMadeOnceAndAFarOneIsNotMadeAfterTheNearOne() {
        val n = Nav()
        assertEquals(1, NavMath.due(n, 4, 340.0, 14.0)); assertEquals(0, NavMath.due(n, 4, 330.0, 14.0))
        assertEquals(2, NavMath.due(n, 4, 80.0, 14.0)); assertEquals(0, NavMath.due(n, 4, 70.0, 14.0))
        val skipped = Nav()
        assertEquals("first seen close: only the near call", 2, NavMath.due(skipped, 5, 60.0, 14.0)); assertEquals(0, NavMath.due(skipped, 5, 330.0, 14.0))
        assertEquals("the next step starts again", 1, NavMath.due(n, 5, 340.0, 14.0))
    }

    // --- MT69: the drive taken up again

    private fun step(type: String, modifier: String = "", x: Double, y: Double, meters: Double = 100.0) = at(x, y).let { Step(type, modifier, "", meters, it.first, it.second) }

    private fun route(): Route {
        val points = line(0.0 to 0.0, 1000.0 to 0.0)
        return Route(points, 1000.0, 100.0, listOf(step("depart", x = 0.0, y = 0.0, meters = 500.0), step("turn", "left", 500.0, 0.0, 500.0), step("arrive", x = 1000.0, y = 0.0, meters = 0.0)))
    }

    @Test fun aGoodFileIsTakenUpAgainAndAnyBadOneIsNot() {
        val good = NavMath.encode(route(), listOf(Place("Home", 45.0, 9.0)), Travel.Car, 1, t0)
        assertNotNull(NavMath.decode(good, t0 + 1000))
        assertNull("too old", NavMath.decode(good, t0 + 4 * 3_600_000L))
        for ((name, text) in listOf(
            "empty" to "", "blank" to "  \n", "brace" to "{", "null" to "null", "array" to "[]", "no keys" to "{}", "only the time" to "{\"at\":$t0}",
            "cut short" to good.take(good.length / 2), "cut near the end" to good.dropLast(3), "garbage" to "\u0000\u0001 not json", "html" to "<html></html>",
            "the step is not there" to good.replace("\"i\":1", "\"i\":9"), "negative step" to good.replace("\"i\":1", "\"i\":-3"),
            "no route" to "{\"r\":\"\",\"s\":\"\",\"t\":\"Car\",\"i\":0,\"at\":$t0}", "wrong types" to "{\"r\":5,\"s\":[],\"t\":1,\"i\":\"x\",\"at\":\"now\"}",
        )) assertNull(name, NavMath.decode(text, t0 + 1000))
        val noSteps = NavMath.encode(Route(route().points, 1000.0, 100.0, emptyList()), emptyList(), Travel.Car, 0, t0)
        assertNull("a line with no steps", NavMath.decode(noSteps, t0 + 1000))
        val onePoint = NavMath.encode(Route(listOf(at(0.0, 0.0)), 0.0, 0.0, route().steps), emptyList(), Travel.Car, 0, t0)
        assertNull("a line of one point", NavMath.decode(onePoint, t0 + 1000))
    }

    @Test fun theSessionFindingABadFileDropsItAndStartsNothing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(mapsDir(context).also { it.mkdirs() }, "nav.json")
        val config = NavConfig(com.metrowin.launcher.maps.MapsServers(), com.metrowin.launcher.maps.RouteTuning(), 0, false)
        for (text in listOf("", "{", "garbage", "{\"at\":1}")) {
            file.writeText(text)
            assertFalse(text, NavSession.restore(context, config))
            assertFalse(NavSession.active)
            assertFalse("the bad file is gone", file.exists())
        }
        assertFalse("no file at all", NavSession.restore(context, config))
    }

    // --- MT70, MT71, MT72: a new route

    private fun alt(points: List<Pair<Double, Double>>, seconds: Double, vararg steps: Step) = Route(points, 1000.0, seconds, steps.toList())

    @Test fun aNewRouteThatStartsBackwardsOrWithAUTurnCostsMore() {
        val east = line(0.0 to 0.0, 1000.0 to 0.0)
        val west = line(0.0 to 0.0, -1000.0 to 0.0)
        val fastBack = alt(west, 600.0)
        val slowOn = alt(east, 640.0)
        assertSame("heading east, the one that starts west loses by its penalty", slowOn, NavMath.pickReroute(listOf(fastBack, slowOn), 90.0, emptyList(), false))
        assertSame("with no heading the fastest wins", fastBack, NavMath.pickReroute(listOf(fastBack, slowOn), null, emptyList(), false))
        val withUTurn = alt(east, 600.0, step("depart", x = 0.0, y = 0.0), step("turn", "uturn", 40.0, 0.0))
        assertEquals(45.0, NavMath.uturnSeconds(withUTurn, 90.0), 0.001)
        assertSame("600 + 45 for the U-turn loses to 640", slowOn, NavMath.pickReroute(listOf(withUTurn, slowOn), 90.0, emptyList(), false))
        val quick = alt(east, 620.0)
        assertSame("645 loses to 620", quick, NavMath.pickReroute(listOf(withUTurn, quick), 90.0, emptyList(), false))
        assertEquals("a U-turn later than the sixth step is not counted", 0.0, NavMath.uturnSeconds(alt(east, 600.0, *Array(6) { step("turn", "left", 0.0, 0.0) }, step("turn", "uturn", 0.0, 0.0)), 90.0), 0.001)
    }

    @Test fun aRoadTheUserSaidIsClosedIsAvoidedAmongTheAlternativesAndKeptWhenThereIsNoOther() {
        val direct = alt(line(0.0 to 0.0, 1000.0 to 0.0), 500.0)
        val round = Route(line(0.0 to 0.0, 500.0 to 300.0, 1000.0 to 0.0), 1200.0, 700.0, emptyList())
        val closed = listOf(at(600.0, 3.0))
        assertSame(round, NavMath.pickReroute(listOf(direct, round), null, closed, false))
        assertSame("none is free: the best of them", direct, NavMath.pickReroute(listOf(direct, direct), null, closed, false))
        assertTrue(ClosedRoads.touches(direct, closed)); assertFalse(ClosedRoads.touches(round, closed))
        assertSame("shortest", direct, NavMath.pickReroute(listOf(round, direct), null, emptyList(), true))
    }

    @Test fun theClosedRoadsAreKeptTwelveHoursInAFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ClosedRoads.clear(context)
        ClosedRoads.add(context, 45.1, 9.1, t0)
        ClosedRoads.add(context, 45.2, 9.2, t0 + 3_600_000L)
        assertEquals(2, ClosedRoads.active(context, t0 + 4_000_000L).size)
        assertEquals("the first one is old", 1, ClosedRoads.active(context, t0 + ClosedRoads.TTL_MS + 1000L).size)
        File(mapsDir(context), "closed.json").writeText("{ broken")
        assertTrue("a broken file is an empty list", ClosedRoads.active(context, t0).isEmpty())
        ClosedRoads.add(context, 45.3, 9.3, t0)
        assertEquals(1, ClosedRoads.active(context, t0).size)
        ClosedRoads.clear(context)
    }

    @Test fun theRequestCarriesTheHeadingOnlyWhenThereIsOne() {
        val stops = listOf(Place("", 45.0, 9.0), Place("", 45.1, 9.1), Place("", 45.2, 9.2))
        val plain = MapsNet.routeUrl(Travel.Car, stops)
        assertFalse("bearings" in plain)
        val going = MapsNet.routeUrl(Travel.Car, stops, bearing = 270)
        assertTrue(going, "&bearings=270,45;;&continue_straight=true" in going)
        assertEquals(plain.substringBefore("&bearings"), going.substringBefore("&bearings"))
    }

    // --- MT65: the words

    private fun inLanguage(tag: String): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
    }

    @Test fun theDistancesAreSaidWithThePluralOfEachLanguage() {
        // language, meters, miles, expected
        val table = listOf(
            listOf("en", 1.0, false, "1 meter"), listOf("en", 200.0, false, "200 meters"), listOf("en", 1000.0, false, "1 kilometer"), listOf("en", 1500.0, false, "1.5 kilometers"),
            listOf("en", 100.0, true, "328 feet"), listOf("en", 1609.344, true, "1 mile"), listOf("en", 480.0, true, "0.3 miles"),
            listOf("it", 1.0, false, "1 metro"), listOf("it", 200.0, false, "200 metri"), listOf("it", 1000.0, false, "1 chilometro"), listOf("it", 1500.0, false, "1,5 chilometri"),
            listOf("fr", 1500.0, false, "1,5 kilomètre"), listOf("fr", 2000.0, false, "2 kilomètres"), listOf("fr", 1.0, false, "1 mètre"),
            listOf("de", 1000.0, false, "1 Kilometer"), listOf("de", 1609.344, true, "1 Meile"), listOf("de", 3300.0, true, "2,1 Meilen"),
            listOf("es", 2000.0, false, "2 kilómetros"), listOf("es", 1000.0, false, "1 kilómetro"),
            listOf("pt", 1000.0, false, "1 quilômetro"), listOf("pt", 300.0, false, "300 metros"),
        )
        for (r in table) assertEquals(r.toString(), r[3], Speech.distance(inLanguage(r[0] as String), r[1] as Double, r[2] as Boolean))
    }

    @Test fun theExitOfARoundaboutIsAnOrdinalOfTheLanguage() {
        val exit = { tag: String, n: Int -> com.metrowin.launcher.maps.stepText(inLanguage(tag), Step("roundabout", "", "", 0.0, 0.0, 0.0, exit = n), spoken = true) }
        assertTrue(exit("en", 1), exit("en", 1).contains("1st")); assertTrue(exit("en", 2).contains("2nd")); assertTrue(exit("en", 3).contains("3rd")); assertTrue(exit("en", 4).contains("4th")); assertTrue(exit("en", 11).contains("11th"))
        assertTrue(exit("fr", 1).contains("1re")); assertTrue(exit("fr", 2).contains("2e"))
        assertTrue(exit("it", 3).contains("3ª")); assertTrue(exit("de", 2).contains("2.")); assertTrue(exit("es", 2).contains("2.ª")); assertTrue(exit("pt", 3).contains("3ª"))
    }

    @Test fun theWholeInstructionIsOneSentenceOfTheLanguage() {
        val turn = Step("turn", "left", "Via Roma", 100.0, 0.0, 0.0)
        assertEquals("In 200 meters: Turn left on Via Roma", Speech.instruction(inLanguage("en"), 204.0, turn, false))
        assertTrue(Speech.instruction(inLanguage("it"), 204.0, turn, false).startsWith("Tra 200 metri: "))
    }

    // --- MT62, MT64, MT63: what the manifest and the notes promise

    @Test fun theDriveAndTheTrackRunInAForegroundServiceOfTheLocationKindWithoutTheBackgroundPermission() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android.permission.FOREGROUND_SERVICE_LOCATION" in manifest)
        assertFalse("only while using the app", "ACCESS_BACKGROUND_LOCATION" in manifest)
        val tag = Regex("<service\\b[^>]*TrackService[^>]*>", RegexOption.DOT_MATCHES_ALL).find(manifest)!!.value
        assertTrue(tag, "foregroundServiceType=\"location\"" in tag)
        val source = File("src/main/java/com/metrowin/launcher/maps/MapsNavSession.kt").readText()
        assertTrue("a real drive starts the service", "Tracks.command(app, Tracks.NAV)" in source && "notice && !simulate" !in source)
    }

    @Test fun theNotesAreInOrderOfImportance() {
        assertEquals(listOf("None", "Estimated", "Off", "Approx", "Weak"), GpsNote.entries.map { it.name })
    }

    // --- MT66, MT67: the voice

    @Test fun theVoiceAsksForTheFocusThatLowersTheMusicAndTellsAMissingLanguage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val told = ArrayList<Int>()
        fun init(voice: com.metrowin.launcher.maps.NavVoice, status: Int) {
            voice.speak("In 200 meters turn left")
            org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(status)
        }
        // The language of the phone has no voice installed: told once, nothing spoken, no focus taken.
        init(com.metrowin.launcher.maps.NavVoice(context) { told += it }, android.speech.tts.TextToSpeech.SUCCESS)
        assertEquals(listOf(com.metrowin.launcher.R.string.mt3_tts_missing), told)
        assertNull(org.robolectric.Shadows.shadowOf(context.getSystemService(android.media.AudioManager::class.java)).lastAudioFocusRequest)
        // No engine at all.
        init(com.metrowin.launcher.maps.NavVoice(context) { told += it }, android.speech.tts.TextToSpeech.ERROR)
        assertEquals(com.metrowin.launcher.R.string.mt3_tts_none, told.last())
        // The language is there: the focus that lets the music go down is asked, with the use "navigation guidance".
        org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(Locale.ENGLISH)
        val before = told.size
        init(com.metrowin.launcher.maps.NavVoice(context) { told += it }, android.speech.tts.TextToSpeech.SUCCESS)
        assertEquals(before, told.size)
        val request = org.robolectric.Shadows.shadowOf(context.getSystemService(android.media.AudioManager::class.java)).lastAudioFocusRequest
        assertNotNull("the focus is asked while it speaks", request)
        assertEquals(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request!!.audioFocusRequest.focusGain)
        assertEquals(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, request.audioFocusRequest.audioAttributes.usage)
    }
}
