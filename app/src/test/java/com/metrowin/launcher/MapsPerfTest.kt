package com.metrowin.launcher

import androidx.lifecycle.SavedStateHandle
import com.metrowin.launcher.maps.ArtCache
import com.metrowin.launcher.maps.BoundedStream
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.GpxTooBig
import com.metrowin.launcher.maps.LayerCache
import com.metrowin.launcher.maps.Live
import com.metrowin.launcher.maps.LiveIndex
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsPage
import com.metrowin.launcher.maps.MapsRestore
import com.metrowin.launcher.maps.MapsSnapshot
import com.metrowin.launcher.maps.MapsTiles
import com.metrowin.launcher.maps.MapsTracks
import com.metrowin.launcher.maps.MapsViewModel
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Plan
import com.metrowin.launcher.maps.Seg
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.Trip
import com.metrowin.launcher.maps.runWhileActive
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import kotlin.random.Random

/** The technical side of the map (MT1-MT20): the pictures kept, the groups of overlays, the thinner lines, the loops that stop, the files with limits, the index of the vehicles, the saved state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsPerfTest {
    // --- MT1 the pictures of the markers are made once
    @Test fun aPictureIsMadeOnceForTheSameKeyAndTheLeastUsedGoFirst() {
        ArtCache.clear()
        val before = ArtCache.made
        val a = ArtCache.get("k|1") { Any() }
        assertSame(a, ArtCache.get("k|1") { Any() })
        assertEquals(before + 1, ArtCache.made)
        repeat(ArtCache.MAX + 10) { ArtCache.get("fill|$it") { Any() } }
        val again = ArtCache.get("k|1") { Any() }
        assertTrue("the first one was let go to keep the size", again !== a)
        ArtCache.clear()
    }

    // --- MT5 a group is made again only when its keys change
    @Test fun aGroupOfOverlaysIsBuiltAgainOnlyWhenItsKeysChange() {
        val cache = LayerCache<String>()
        val first = cache.get("route", listOf(1, "a")) { listOf("x") }
        assertSame(first, cache.get("route", listOf(1, "a")) { listOf("y") })
        assertEquals(1, cache.built)
        assertEquals(listOf("y"), cache.get("route", listOf(2, "a")) { listOf("y") })
        cache.get("favorites", listOf(1)) { emptyList() }
        cache.get("favorites", listOf(1)) { emptyList() }
        assertEquals(3, cache.built)
    }

    // --- MT4 thinner lines
    @Test fun aLongLineKeepsItsShapeWithFewerPoints() {
        val straight = (0..2000).map { 45.0 + it * 1e-4 to 9.0 + it * 1e-4 }
        assertEquals(2, Geo.simplify(straight, 2.0).size)
        val wave = (0..2000).map { 45.0 + it * 1e-4 to 9.0 + 0.01 * Math.sin(it / 50.0) }
        val thin = Geo.simplify(wave, 3.0)
        assertTrue(thin.size < wave.size / 3)
        assertEquals(wave.first(), thin.first())
        assertEquals(wave.last(), thin.last())
        // Nothing of the original is farther than the tolerance (a little more for the flat approximation) from the thin line.
        val worst = wave.maxOf { Geo.distanceToLine(it.first, it.second, thin) }
        assertTrue("worst $worst", worst < 4.5)
        // A short line, or a tolerance of zero, is left as it is.
        val short = wave.take(300)
        assertSame(short, Geo.simplify(short, 3.0))
        assertSame(wave, Geo.simplify(wave, 0.0))
    }

    @Test fun metersPerPixelHalveWithEachZoom() {
        assertEquals(Geo.metersPerPixel(45.0, 10.0) / 2, Geo.metersPerPixel(45.0, 11.0), 1e-9)
        assertEquals(156543.03392, Geo.metersPerPixel(0.0, 0.0), 1e-3)
    }

    // --- MT6 the box of a line is worked out once and the lines out of view are skipped
    @Test fun boxesTellWhichLinesAreInView() {
        val milan = Geo.boxOf(listOf(45.4 to 9.1, 45.5 to 9.3))
        assertEquals(listOf(45.4, 9.1, 45.5, 9.3), milan.toList())
        assertTrue(Geo.overlaps(milan, doubleArrayOf(45.45, 9.0, 45.6, 9.2)))
        assertFalse(Geo.overlaps(milan, doubleArrayOf(41.0, 12.0, 42.0, 13.0)))
        assertTrue(Geo.overlaps(milan, doubleArrayOf(45.5, 9.3, 46.0, 10.0)))
    }

    // --- MT7 the loops that only draw stop with the screen
    @Test fun aLoopStopsWhenTheScreenGoesAndBeginsAgainWhenItComes() = runBlocking {
        val awake = MutableStateFlow(true)
        var ticks = 0
        val job = launch(start = CoroutineStart.UNDISPATCHED) { runWhileActive(awake) { while (true) { ticks++; delay(5) } } }
        delay(60)
        assertTrue("it ran", ticks > 3)
        awake.value = false
        delay(20)
        val stopped = ticks
        delay(80)
        assertEquals("no tick with the screen off", stopped, ticks)
        awake.value = true
        delay(60)
        assertTrue("it began again", ticks > stopped + 3)
        job.cancel()
    }

    // --- MT19, MT20 memory
    @Test fun whatIsLetGoOfFollowsTheLevelOfTheTrim() {
        assertFalse(MapsTiles.trimFor(5).art)
        assertTrue(MapsTiles.trimFor(10).art)
        assertFalse(MapsTiles.trimFor(10).tiles)
        assertTrue(MapsTiles.trimFor(15).tiles)
        assertTrue("the screen is hidden: pictures yes, tiles not (the user comes back)", MapsTiles.trimFor(20).art && !MapsTiles.trimFor(20).tiles)
        assertTrue(MapsTiles.trimFor(40).tiles && MapsTiles.trimFor(80).tiles)
    }

    @Test fun theTilesKeptInMemoryFollowTheMemoryOfThePhone() {
        assertEquals(0, MapsTiles.extraTiles(256, lowRam = true))
        assertEquals(0, MapsTiles.extraTiles(48, lowRam = false))
        assertEquals(34, MapsTiles.extraTiles(128, lowRam = false))
        assertEquals(64, MapsTiles.extraTiles(1024, lowRam = false))
    }

    // --- MT10, MT11 big files
    private fun gpx(points: Int) = buildString {
        append("<gpx><trk><trkseg>")
        repeat(points) { append("<trkpt lat=\"45.${it % 1000}\" lon=\"9.${it % 1000}\"/>") }
        append("</trkseg></trk></gpx>")
    }

    @Test fun aGpxIsReadFromAStreamAndTooManyPointsAreAnErrorForAnImportButNotForARecording() {
        val ok = gpx(1000).byteInputStream()
        assertEquals(1000, MapsTracks.parse(ok).size)
        assertEquals(1000, MapsFiles.linePoints(gpx(1000).byteInputStream()).size)
        val big = gpx(MapsTracks.MAX_POINTS + 5)
        try { MapsTracks.parse(big.byteInputStream()); fail("too many points") } catch (e: GpxTooBig) { }
        try { MapsFiles.linePoints(big.byteInputStream()); fail("too many points") } catch (e: GpxTooBig) { }
        // A recording on the phone is read as far as the limit.
        assertTrue(MapsTracks.parse(big.byteInputStream(), strict = false).size >= MapsTracks.MAX_POINTS)
    }

    @Test fun aStreamOverTheLimitOfBytesStops() {
        val s = BoundedStream(ByteArrayInputStream(ByteArray(100)), 64)
        val buffer = ByteArray(40)
        assertEquals(40, s.read(buffer))
        try { s.read(buffer); fail("over 64 bytes") } catch (e: GpxTooBig) { }
        val one = BoundedStream(ByteArrayInputStream(ByteArray(3)), 2)
        one.read(); one.read()
        try { one.read(); fail("over 2 bytes") } catch (e: GpxTooBig) { }
    }

    @Test fun aGpxCutShortIsReadAsFarAsItGoes() {
        val cut = "<gpx><trk><trkseg><trkpt lat=\"45\" lon=\"9\"/><trkpt lat=\"45.1\" lon=\"9.1\"/><trkpt lat=\"45.2\""
        assertEquals(2, MapsTracks.parse(cut.byteInputStream(), strict = false).size)
        assertEquals(2, MapsFiles.linePoints(cut.byteInputStream()).size)
    }

    // --- MT12 the lines of Transitous are decoded once
    @Test fun aPolylineIsDecodedOnceAndAskedAgainFromTheCache() {
        val text = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"
        val before = Transit.decodes
        val a = Transit.decode(text, 5)
        assertEquals(3, a.size)
        assertEquals(38.5, a[0].first, 1e-6)
        assertEquals(-120.2, a[0].second, 1e-6)
        assertEquals(43.252, a[2].first, 1e-6)
        assertSame(a, Transit.decode(text, 5))
        assertEquals(before + 1, Transit.decodes)
        // The precision is part of the key.
        assertTrue(Transit.decode(text, 6) !== a)
    }

    // --- MT13 the vehicles by an index of time
    private fun line(rnd: Random, n: Int) = List(n) { 45.0 + rnd.nextDouble(0.0, 0.05) to 9.0 + rnd.nextDouble(0.0, 0.05) }

    @Test fun theIndexFindsTheSameVehiclesAsAScan() {
        val rnd = Random(7)
        val segs = ArrayList<Seg>()
        for (t in 0 until 300) {
            var at = rnd.nextLong(0, 100_000)
            repeat(rnd.nextInt(1, 6)) { k ->
                val len = rnd.nextLong(30_000, 120_000)
                segs.add(Seg("t$t", "L$t", 0xFF000000.toInt(), line(rnd, rnd.nextInt(2, 40)), at, at + len, rnd.nextBoolean()))
                at += len + (if (k % 2 == 0) 0 else rnd.nextLong(0, 400_000))
            }
        }
        val index = LiveIndex(segs.shuffled(rnd))
        for (now in listOf(-5L, 0L, 40_000L, 130_000L, 250_000L, 600_000L, 1_000_000L)) {
            val got = index.positions(now, 45.02, 9.02, max = 10_000)
            val want = reference(segs, now, 45.02, 9.02)
            assertEquals("at $now", want.map { it.name }.sorted(), got.map { it.name }.sorted())
            got.forEach { v -> val w = want.first { it.name == v.name }; assertEquals(w.lat, v.lat, 1e-9); assertEquals(w.lon, v.lon, 1e-9); assertEquals(w.real, v.real) }
        }
        assertEquals(10, index.positions(130_000L, 45.02, 9.02, max = 10).size)
    }

    /** The scan that was in the code before the index: group, sort, look for the stretch. */
    private fun reference(segs: List<Seg>, now: Long, lat: Double, lon: Double) = segs.groupBy { it.trip }.values.mapNotNull { group ->
        val sorted = group.sortedBy { it.dep }
        val active = sorted.firstOrNull { now in it.dep..it.arr }
        when {
            active != null -> Trip.pointAt(active.points, (now - active.dep).toDouble() / (active.arr - active.dep)).let { Ref(active.name, it.first, it.second, active.real) }
            else -> sorted.zipWithNext().firstOrNull { (a, b) -> now > a.arr && now < b.dep && b.dep - a.arr <= 5 * 60_000L }?.first?.let { a -> a.points.last().let { Ref(a.name, it.first, it.second, a.real) } }
        }
    }

    private class Ref(val name: String, val lat: Double, val lon: Double, val real: Boolean)

    @Test fun theBinarySearchOnALineGivesTheSamePointAsTheWalk() {
        val rnd = Random(3)
        repeat(50) {
            val points = line(rnd, rnd.nextInt(2, 60))
            val seg = Seg("t", "n", 0, points, 0, 100, false)
            for (f in listOf(0.0, 0.01, 0.3, 0.5, 0.77, 0.999, 1.0, -1.0, 2.0)) {
                val a = Trip.pointAt(points, f)
                val b = seg.pointAt(f)
                assertEquals(a.first, b.first, 1e-9)
                assertEquals(a.second, b.second, 1e-9)
            }
        }
        // A line that stands still, and one with two equal points.
        assertEquals(45.0 to 9.0, Seg("t", "n", 0, listOf(45.0 to 9.0, 45.0 to 9.0), 0, 1, false).pointAt(0.5))
        assertEquals(45.0 to 9.0, Seg("t", "n", 0, listOf(45.0 to 9.0, 45.0 to 9.0, 45.1 to 9.0), 0, 1, false).pointAt(0.0))
    }

    @Test fun manyThousandsOfVehiclesAreFoundInAMoment() {
        val rnd = Random(1)
        val segs = List(20_000) { Seg("t$it", "L", 0, line(rnd, 8), 0, 100_000, true) }
        val index = LiveIndex(segs)
        val start = System.nanoTime()
        repeat(5) { index.positions(50_000, 45.02, 9.02) }
        assertTrue("took ${(System.nanoTime() - start) / 1_000_000} ms", (System.nanoTime() - start) / 5 < 400_000_000L)
        assertEquals(Live.MAX_SHOWN, index.positions(50_000, 45.02, 9.02).size)
    }

    // --- MT16, MT17 the state that outlives the screen
    @Test fun thePlaceThePlanAndThePageComeBackFromTheSavedState() {
        val saved = MapsSnapshot(
            Place("Duomo", 45.4641, 9.1919, kind = "tourism", note = "visit", phone = "+39 02", hours = "Mo-Su 09:00-19:00"),
            Plan(Place("Casa", 45.0, 9.0), listOf(Place("Tappa", 45.1, 9.1), Place("Fine", 45.2, 9.2))),
            MapsPage.Go,
        )
        val text = MapsRestore.encode(saved)
        val back = MapsRestore.decode(text)
        assertEquals("Duomo", back.selected!!.name)
        assertEquals(45.4641, back.selected!!.lat, 1e-9)
        assertEquals("visit", back.selected!!.note)
        assertEquals("Casa", back.plan.start!!.name)
        assertEquals(listOf("Tappa", "Fine"), back.plan.stops.map { it.name })
        assertEquals(MapsPage.Go, back.page)
        // Nothing, or something that is not a snapshot, is an empty screen.
        for (bad in listOf(null, "", "{", "[]", "{\"g\":\"Nowhere\"}")) {
            val e = MapsRestore.decode(bad)
            assertNull(e.selected); assertNull(e.plan.start); assertTrue(e.plan.stops.isEmpty()); assertNull(e.page)
        }
    }

    @Test fun theViewModelTakesItsStateFromTheSavedStateHandleAndKeepsItThere() {
        val handle = SavedStateHandle()
        val first = MapsViewModel(handle)
        assertNull(first.selected.value)
        first.selected.value = Place("Pin", 1.0, 2.0, kind = "pin")
        first.plan.value = Plan(null, listOf(Place("Fine", 3.0, 4.0)))
        first.page.value = MapsPage.Saved
        first.keep()
        // The process was ended and the screen made again: a new ViewModel with the same saved state.
        val second = MapsViewModel(handle)
        assertEquals("Pin", second.selected.value!!.name)
        assertEquals(listOf("Fine"), second.plan.value.stops.map { it.name })
        assertEquals(MapsPage.Saved, second.page.value)
    }
}
