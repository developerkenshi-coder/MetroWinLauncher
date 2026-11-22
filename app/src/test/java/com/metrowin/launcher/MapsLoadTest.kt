package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Duplicates
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.MapsTracks
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SavedTrip
import com.metrowin.launcher.maps.TrackPoint
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.Trips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random

/**
 * The load test of the data of Maps (MT92): 5000 favorites, 200 recorded tracks, 50 trips. Each step is timed and printed (the numbers are in the report of the test); the limits are
 * wide on purpose (a slow machine must not fail the test) but a step that becomes quadratic or reads everything again and again fails it. The times are those of the JVM of the test, not of a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsLoadTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    private inline fun <T> timed(what: String, limitMs: Long, body: () -> T): T {
        val t0 = System.nanoTime()
        val out = body()
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("MT92 $what: $ms ms")
        assertTrue("$what took $ms ms (limit $limitMs)", ms <= limitMs)
        return out
    }

    @Test fun fiveThousandFavorites() {
        val rnd = Random(7)
        val places = (0 until 5000).map { Place("Luogo $it", 41.0 + rnd.nextDouble() * 5, 8.0 + rnd.nextDouble() * 5, "Via $it", if (it % 3 == 0) "pharmacy" else "", category = if (it % 7 == 0) "Lista ${it % 5}" else "") }
        val store = MapsStore(context)
        timed("write 5000 favorites", 20_000) { store.setFavorites(places) }
        val read = timed("read 5000 favorites", 10_000) { store.favorites() }
        assertEquals(5000, read.size)
        timed("cluster 5000 at zoom 10", 500) { assertTrue(Geo.cluster(read, 10.0).isNotEmpty()) }
        timed("cluster 5000 at zoom 16", 500) { Geo.cluster(read, 16.0) }
        timed("near a point in the grid", 500) { store.favoritesNear(43.0, 10.0, 20_000.0) }
        // What the page Saved does with the list at each draw: the doubles, the filter.
        timed("doubles in 5000", 5_000) { Duplicates.count(read) }
        timed("filter 5000 by a word", 500) { read.filter { it.name.contains("Luogo 12", true) || it.category.contains("Lista", true) } }
    }

    @Test fun twoHundredTracks() {
        val dir = File(context.filesDir, "maps/tracks_load").also { it.deleteRecursively(); it.mkdirs() }
        val rnd = Random(11)
        val files = timed("write 200 tracks of 500 points", 30_000) {
            (0 until 200).map { n ->
                var lat = 45.0 + rnd.nextDouble()
                var lon = 9.0 + rnd.nextDouble()
                val points = (0 until 500).map { i -> lat += (rnd.nextDouble() - 0.5) * 1e-3; lon += (rnd.nextDouble() - 0.4) * 1e-3; TrackPoint(lat, lon, 1_700_000_000_000L + n * 100_000_000L + i * 1000L, 100.0 + i % 50) }
                File(dir, "2023%04d-120000.gpx".format(n + 1)).also { it.writeText(MapsTracks.write("t$n", points)) }
            }
        }
        // The page Go reads 40 of them (the list), the map draws 30 (the thin lines).
        val infos = timed("info of 40 tracks (the list of Go)", 10_000) { files.take(40).map { MapsTracks.info(it) } }
        assertEquals(40, infos.size)
        val lines = timed("lines of 30 tracks (the map)", 10_000) { files.take(30).map { f -> MapsTracks.simplify(MapsTracks.parse(f), 8.0) } }
        assertTrue(lines.all { it.size in 2..500 })
        // Everything, as a user with a lot would: all 200 once.
        timed("info of all 200 tracks", 40_000) { files.map { MapsTracks.info(it) } }
        dir.deleteRecursively()
    }

    @Test fun fiftyTrips() {
        val dir = File(context.filesDir, "maps/trips_load").also { it.deleteRecursively(); it.mkdirs() }
        val rnd = Random(13)
        val line = (0 until 800).map { 45.0 + it * 1e-3 + rnd.nextDouble() * 1e-4 to 9.0 + it * 1e-3 }
        timed("save 50 trips", 20_000) {
            (0 until 50).forEach { n ->
                val trip = SavedTrip("Viaggio $n", "nota $n", 1_700_000_000_000L + n, Travel.Car, Place("A", 45.0, 9.0), listOf(Place("B", 45.8, 9.8)), Route(line, 90_000.0, 5_400.0), 45.4, 9.4, 12.0)
                assertTrue(Trips.save(dir, trip))
            }
        }
        val list = timed("list 50 trips", 10_000) { Trips.list(dir) }
        assertEquals(50, list.size)
        assertEquals("the newest first", "Viaggio 49", list.first().name)
        // A fifty-first takes the oldest away.
        Trips.save(dir, SavedTrip("Nuovo", "", 1_800_000_000_000L, Travel.Foot, null, listOf(Place("B", 1.0, 1.0)), null, 0.0, 0.0, 5.0))
        assertEquals(50, Trips.list(dir).size)
        dir.deleteRecursively()
    }
}
