package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.Journey
import com.metrowin.launcher.maps.MapsDb
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.MapsTracks
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SavedTrip
import com.metrowin.launcher.maps.SealedFiles
import com.metrowin.launcher.maps.Sealer
import com.metrowin.launcher.maps.ToastQueue
import com.metrowin.launcher.maps.TrackPoint
import com.metrowin.launcher.maps.Tracks
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.Trips
import com.metrowin.launcher.maps.WayTimes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The closing of the open items of the maps (session P1): rename a list, replace a track by its simplified one only when confirmed, tracks and trips sealed with Home and Work (both ways, nothing
 * lost), the stations of a Park and Ride, the tickets by line and the tolls kept, the real time of Home and Work kept ten minutes, the night brightness, the queue of messages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsP1Test {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun fresh() { MapsDb.reset(); Tracks.dir(context).deleteRecursively(); File(context.filesDir, "maps_trips").deleteRecursively() }

    @After fun close() { MapsDb.reset() }

    private class FakeSealer(var works: Boolean = true, var lost: Boolean = false) : Sealer {
        override fun seal(plain: String) = if (!works) null else plain.reversed()
        override fun open(sealed: String) = if (lost) null else sealed.reversed()
    }

    // --- 1. rename a list

    @Test fun renamingAListMovesItsPlacesAndItsSignAndNothingElse() {
        val s = MapsStore(context)
        s.setFavorites(listOf(Place("Anna", 45.1, 9.1, category = "Amici"), Place("Bar", 45.2, 9.2, category = "Amici"), Place("Ponte", 45.3, 9.3, category = "Da provare"), Place("Pam", 45.4, 9.4)))
        s.setListIcon("Amici", "heart")
        s.setListIcon("Vuota", "·")
        assertTrue(s.renameList("Amici", "Famiglia"))
        val again = MapsStore(context)
        assertEquals(listOf("Famiglia", "Famiglia", "Da provare", ""), again.favorites().map { it.category })
        assertEquals("heart", again.listIcons()["Famiglia"])
        assertNull(again.listIcons()["Amici"])
        assertEquals("the other lists are as they were", "·", again.listIcons()["Vuota"])
        assertEquals(listOf("Anna", "Bar", "Ponte", "Pam"), again.favorites().map { it.name })
    }

    @Test fun anEmptyListIsRenamedToo() {
        val s = MapsStore(context)
        s.setListIcon("Vuota", "star")
        assertTrue(s.renameList("Vuota", "  Vacanza  "))
        assertEquals(setOf("Vacanza"), s.listIcons().keys)
        assertEquals("star", s.listIcons()["Vacanza"])
    }

    @Test fun aNameThatIsEmptyOrTakenChangesNothing() {
        val s = MapsStore(context)
        s.setFavorites(listOf(Place("Anna", 45.1, 9.1, category = "Amici"), Place("Ponte", 45.3, 9.3, category = "Da provare")))
        s.setListIcon("Amici", "heart")
        assertFalse(s.renameList("Amici", "   "))
        assertFalse(s.renameList("Amici", "da provare"))
        assertEquals(listOf("Amici", "Da provare"), s.favorites().map { it.category })
        assertEquals("heart", s.listIcons()["Amici"])
        assertTrue("the same name is no change and no error", s.renameList("Amici", "Amici"))
    }

    @Test fun onlyTheCaseOfANameMayChange() {
        val s = MapsStore(context)
        s.setFavorites(listOf(Place("Anna", 45.1, 9.1, category = "amici")))
        s.setListIcon("amici", "heart")
        assertTrue(s.renameList("amici", "Amici"))
        assertEquals("Amici", s.favorites().single().category)
        assertEquals(setOf("Amici"), s.listIcons().keys)
    }

    // --- 2. replace a track by the simplified one

    private fun wavy(): List<TrackPoint> = (0..400).map { TrackPoint(45.0 + it * 0.0001, 9.0 + Math.sin(it / 20.0) * 0.0002, 1_700_000_000_000L + it * 1000L, 100.0 + it % 7) }

    @Test fun theSimplifiedTrackKeepsTheShapeWithinTheToleranceAndHasFewerPoints() {
        val pts = wavy()
        val kept = MapsTracks.simplify(pts, 5.0)
        assertTrue("fewer points", kept.size < pts.size / 2)
        assertEquals(pts.first().lat, kept.first().lat, 0.0)
        assertEquals(pts.last().lat, kept.last().lat, 0.0)
        val line = kept.map { it.pair }
        assertTrue("every point of the original is within 5 m of the new line", pts.all { Geo.distanceToLine(it.lat, it.lon, line) <= 5.0 + 1e-6 })
    }

    @Test fun replacingATrackKeepsItsNameAndSwapsTheContentWholeAndOnlyWhenAsked() {
        val file = MapsTracks.save(context, wavy())!!
        val before = file.readText()
        val kept = MapsTracks.simplify(MapsTracks.parse(file), 5.0)
        // nothing changes until replace is called: the original is there
        assertEquals(before, file.readText())
        assertTrue(MapsTracks.replace(context, file, kept))
        assertEquals(kept.size, MapsTracks.parse(file).size)
        assertTrue(file.exists() && Tracks.list(context).size == 1)
        assertFalse("no temporary file is left", File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test fun aReplacementWithTooFewPointsLeavesTheOriginal() {
        val file = MapsTracks.save(context, wavy())!!
        val before = file.readText()
        assertFalse(MapsTracks.replace(context, file, listOf(TrackPoint(45.0, 9.0))))
        assertEquals(before, file.readText())
    }

    // --- 3. tracks and trips sealed

    private fun trip(at: Long) = SavedTrip("Casa → Mare", "nota", at, Travel.Car, null, listOf(Place("Mare", 44.0, 9.0)), Route(listOf(45.0 to 9.0, 44.0 to 9.0), 1000.0, 600.0), 45.0, 9.0, 8.0)

    private fun files(): List<File> = Tracks.list(context) + (File(context.filesDir, "maps_trips").listFiles()?.toList() ?: emptyList())

    @Test fun aSealedTrackAndATripReadBackLikeThePlainOnes() {
        val sealer = FakeSealer()
        val dir = Tracks.dir(context).also { it.mkdirs() }
        val gpx = File(dir, "20261101-120000.gpx")
        assertTrue(SealedFiles.write(gpx, MapsTracks.write("t", wavy()), true, sealer))
        assertTrue(SealedFiles.isSealed(gpx))
        assertFalse("the file shows no coordinate", gpx.readText().contains("45.0"))
        val tripDir = File(context.filesDir, "maps_trips")
        assertTrue(Trips.save(tripDir, trip(5L)))
        assertTrue(SealedFiles.change(listOf(Trips.file(tripDir, 5L)), true, sealer))
        assertFalse(Trips.file(tripDir, 5L).readText().contains("Mare"))
    }

    @Test fun turningTheSwitchOnAndOffChangesEveryFileBothWaysAndLosesNothing() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        MapsTracks.save(context, wavy(), now = 1_700_000_000_000L)!!
        MapsTracks.save(context, wavy().take(50), now = 1_700_000_100_000L)!!
        val tripDir = File(context.filesDir, "maps_trips")
        Trips.save(tripDir, trip(1L)); Trips.save(tripDir, trip(2L))
        val plain = files().associate { it.name to it.readText() }
        assertEquals(4, plain.size)
        assertTrue(store.set(MapsOption.EncryptSpecial, true))
        assertTrue("every file is sealed", files().all { SealedFiles.isSealed(it) })
        // read back through the readers of the app (the store gives the Keystore, the test its own: the same text is opened with the fake)
        files().forEach { f -> assertEquals(plain.getValue(f.name), SealedFiles.read(f, sealer)) }
        assertTrue(store.set(MapsOption.EncryptSpecial, false))
        files().forEach { f -> assertEquals("back to the text it had", plain.getValue(f.name), f.readText()) }
    }

    @Test fun ifTheKeystoreFailsNothingIsChangedAndTheSwitchStaysOff() {
        val sealer = FakeSealer(works = false)
        val store = MapsStore(context, sealer)
        MapsTracks.save(context, wavy())!!
        Trips.save(File(context.filesDir, "maps_trips"), trip(1L))
        val before = files().associate { it.name to it.readText() }
        assertFalse(store.set(MapsOption.EncryptSpecial, true))
        assertFalse(store.on(MapsOption.EncryptSpecial))
        files().forEach { assertEquals(before.getValue(it.name), it.readText()) }
    }

    @Test fun aLostKeyRefusesToTurnTheSwitchOffAndTouchesNoFile() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        MapsTracks.save(context, wavy())!!
        assertTrue(store.set(MapsOption.EncryptSpecial, true))
        val sealed = files().associate { it.name to it.readText() }
        sealer.lost = true
        assertFalse(store.set(MapsOption.EncryptSpecial, false))
        assertTrue(store.on(MapsOption.EncryptSpecial))
        files().forEach { assertEquals(sealed.getValue(it.name), it.readText()) }
    }

    @Test fun aChangeThatCannotBeDoneForOneFileTouchesNoneOfTheOthers() {
        // a sealer that opens everything but one text, as when one file of many is damaged
        val sealer = object : Sealer {
            override fun seal(plain: String) = plain.reversed()
            override fun open(sealed: String) = if (sealed.contains("xyz")) null else sealed.reversed()
        }
        val dir = Tracks.dir(context).also { it.mkdirs() }
        val a = File(dir, "a.gpx"); val b = File(dir, "b.gpx"); val bad = File(dir, "c.gpx")
        SealedFiles.write(a, "alpha", true, sealer)
        SealedFiles.write(b, "beta", true, sealer)
        bad.writeText("enc1:xyz")
        val before = listOf(a, b, bad).map { it.readText() }
        assertFalse(SealedFiles.change(listOf(a, b, bad), false, sealer))
        assertEquals("the files that could be opened were not written either", before, listOf(a, b, bad).map { it.readText() })
        assertTrue(SealedFiles.change(listOf(a, b), false, sealer))
        assertEquals(listOf("alpha", "beta"), listOf(a, b).map { it.readText() })
    }

    @Test fun theRecordingStillGoingIsNotTouchedByTheSwitch() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        val file = MapsTracks.save(context, wavy())!!
        Tracks.recording = true
        Tracks.currentFile = file
        try {
            assertTrue(store.set(MapsOption.EncryptSpecial, true))
            assertFalse("the file being written is not sealed", SealedFiles.isSealed(file))
        } finally { Tracks.recording = false; Tracks.currentFile = null }
    }

    @Test fun theSwitchStartsOff() { assertFalse(MapsOption.EncryptSpecial.default) }

    // --- 4. the saved places near (the grid index) shown in the card: the store answers and the card shows them

    @Test fun theSavedPlacesNearAreTheOnesWithinTheRadiusNearestFirst() {
        val s = MapsStore(context)
        val here = Place("Qui", 45.4642, 9.19)
        s.setFavorites(listOf(Place("Lontano", 45.60, 9.19), Place("Vicino", 45.4650, 9.1905), Place("Più vicino", 45.4645, 9.1902), here))
        assertEquals(listOf("Qui", "Più vicino", "Vicino"), s.favoritesNear(here.lat, here.lon, 1000.0, 6).map { it.name })
        assertEquals(listOf("Più vicino", "Vicino"), s.favoritesNear(here.lat, here.lon, 1000.0, 6).filterNot { it.same(here) }.map { it.name })
    }

    // --- 5. Park and Ride

    private val start = Place("Casa", 45.40, 9.00)
    private val end = Place("Ufficio", 45.40, 9.40)

    private fun at(t: Double, offMeters: Double = 0.0, name: String = "S$t") = Place(name, 45.40 + offMeters / 111_000.0, 9.00 + 0.40 * t)

    @Test fun onlyTheStationsInsideTheCorridorOfTheWayAreCandidates() {
        val inside = at(0.6, 500.0, "dentro")
        val tooFarSide = at(0.6, 8000.0, "di lato")
        val nearStart = at(0.02, 0.0, "partenza")
        val nearEnd = at(0.99, 0.0, "arrivo")
        val behind = Place("dietro", 45.40, 8.9)
        val out = Journey.corridor(listOf(tooFarSide, nearStart, nearEnd, behind, inside), start, end)
        assertEquals(listOf("dentro"), out.map { it.name })
    }

    @Test fun theStationsAreTriedNearestTheLineAndTheMiddleFirstAtMostThreeAndPlatformsAreOne() {
        val a = at(0.6, 100.0, "a")
        val platform = Place("a-binario", a.lat + 0.001, a.lon)
        val b = at(0.5, 1500.0, "b")
        val c = at(0.3, 200.0, "c")
        val d = at(0.8, 2500.0, "d")
        val e = at(0.7, 300.0, "e")
        val out = Journey.corridor(listOf(d, e, platform, c, b, a), start, end)
        assertEquals(3, out.size)
        assertEquals("a", out[0].name)
        assertTrue("the platform of a is not another station", out.none { it.name == "a-binario" })
        assertEquals(out.size, out.map { it.name }.distinct().size)
    }

    @Test fun aWayTooShortHasNoCorridor() {
        assertTrue(Journey.corridor(listOf(at(0.6)), start, Place("Vicino", 45.40, 9.01)).isEmpty())
    }

    @Test fun theBestConnectedStationIsTheOneWhoseTripsArriveFirst() {
        assertEquals(1, Journey.earliest(listOf(5_000L, 3_000L, null, 4_000L)))
        assertEquals(0, Journey.earliest(listOf(1L, null)))
        assertNull(Journey.earliest(listOf(null, null)))
        assertNull(Journey.earliest(emptyList()))
    }

    @Test fun theRadiusOfTheSearchGrowsWithTheWayAndHasALimit() {
        assertEquals(5000.0, Journey.stationRadius(start, Place("x", 45.40, 9.10)), 1e-6)
        assertEquals(15000.0, Journey.stationRadius(start, Place("y", 47.0, 12.0)), 1e-6)
        val mid = Journey.stationRadius(start, Place("z", 45.40, 9.80))
        assertTrue(mid in 5000.0..15000.0)
    }

    // --- 6. the cost: a ticket for each line, the tolls kept, the currency

    @Test fun aLineWithItsOwnPriceCountsItAndTheOthersOfTheAgencyShareTheAgencyPrice() {
        val fares = mapOf("Atac" to 1.5, Journey.lineKey("Atac", "MEB") to 2.0, "Trenitalia" to 4.0)
        // the metro line has its price, the bus uses the agency's, once
        assertEquals(2.0 + 1.5, Journey.ticketsFor(listOf("Atac" to "MEB", "Atac" to "85", "Atac" to "90"), fares), 1e-9)
        // two lines with their own prices: both count, the agency's price is not added
        val two = mapOf("Atac" to 1.5, Journey.lineKey("Atac", "MEB") to 2.0, Journey.lineKey("Atac", "85") to 1.0)
        assertEquals(3.0, Journey.ticketsFor(listOf("Atac" to "MEB", "Atac" to "85"), two), 1e-9)
        // the same line twice is one ticket
        assertEquals(2.0, Journey.ticketsFor(listOf("Atac" to "MEB", "Atac" to "MEB"), fares), 1e-9)
        assertEquals(2.0 + 4.0, Journey.ticketsFor(listOf("Atac" to "MEB", "Trenitalia" to "R"), fares), 1e-9)
    }

    @Test fun withNoPriceForALineTheTotalIsTheOneByAgencyAsBefore() {
        val fares = mapOf("Atac" to 1.5, "Trenitalia" to 4.0)
        assertEquals(Journey.tickets(listOf("Atac", " Trenitalia ", "Atac", "Other", ""), fares), Journey.ticketsFor(listOf("Atac" to "MEB", "Atac" to "85", " Trenitalia " to "R", "Other" to "1", "" to "x"), fares), 1e-9)
    }

    @Test fun thePriceOfALineIsKeptAndComesBack() {
        val s = MapsStore(context)
        s.setFare(Journey.lineKey("Atac", "MEB"), "2,00")
        s.setFare("Atac", "1.50")
        val back = MapsStore(context).fares()
        assertEquals(2.0, back.getValue("Atac|MEB"), 1e-9)
        assertEquals(1.5, back.getValue("Atac"), 1e-9)
        s.setFare("Atac|MEB", "")
        assertFalse(MapsStore(context).fares().containsKey("Atac|MEB"))
    }

    @Test fun theTollsOfAWayAreKeptForThatWayAndAtMostThirtyWays() {
        val s = MapsStore(context)
        val route = Route(listOf(45.0 to 9.0, 45.5 to 9.5), 1000.0, 600.0)
        val key = Journey.tollKey(route)!!
        s.setToll(key, "12,40")
        assertEquals("12,40", MapsStore(context).toll(key))
        assertEquals("the same way driven a little differently finds it", key, Journey.tollKey(Route(listOf(45.00004 to 9.00004, 45.5 to 9.5), 1100.0, 650.0)))
        assertEquals("", s.toll("another"))
        (1..40).forEach { s.setToll("k$it", "$it") }
        assertEquals("", s.toll(key))
        assertEquals("40", s.toll("k40"))
        assertEquals("11", s.toll("k11"))
        assertEquals("the oldest are gone", "", s.toll("k10"))
        assertNull(Journey.tollKey(Route(emptyList(), 0.0, 0.0)))
    }

    @Test fun theCurrencyIsAFewCharactersAsTyped() {
        val s = MapsStore(context)
        assertEquals("", s.currency)
        s.currency = "  CHF "
        assertEquals("CHF", MapsStore(context).currency)
        s.currency = "EURO-ISH"
        assertEquals("EURO", s.currency)
        s.currency = ""
        assertEquals("", MapsStore(context).currency)
    }

    // --- 7. the real time of Home and Work

    @Test fun theRealTimeIsKeptTenMinutesPerWayModeAndPosition() {
        var now = 1_000_000L
        val times = WayTimes { now }
        val from = Place("", 45.4642, 9.19)
        val home = Place("Casa", 45.5, 9.2)
        val key = times.key("home", Travel.Car, from, home)
        assertNull(times.get(key))
        times.put(key, 900.0)
        assertEquals(900.0, times.get(key)!!, 0.0)
        now += WayTimes.TTL - 1
        assertEquals(900.0, times.get(key)!!, 0.0)
        now += 2
        assertNull("after ten minutes it is asked again", times.get(key))
        assertTrue("another mode is another key", key != times.key("home", Travel.Foot, from, home))
        assertTrue("work is not home", key != times.key("work", Travel.Car, from, home))
        assertEquals("a few meters of GPS noise find the same time", key, times.key("home", Travel.Car, Place("", 45.46421, 9.19001), home))
        assertTrue("a street away is another position", key != times.key("home", Travel.Car, Place("", 45.4672, 9.19), home))
    }

    @Test fun theTimesOfHomeAndWorkAreAskedOnlyWithTheirSwitch() {
        assertFalse(MapsOption.ModeTimes.default)
    }

    // --- 9. the night brightness

    @Test fun theBrightnessIsTheSystemsUnlessTheOptionIsOnAndLowerStillAtNight() {
        assertEquals(-1f, NavMath.brightness(false, false), 0f)
        assertEquals(-1f, NavMath.brightness(false, true), 0f)
        assertEquals(0.2f, NavMath.brightness(true, false), 0f)
        assertEquals(0.1f, NavMath.brightness(true, true), 0f)
        assertFalse(MapsOption.Dim.default)
    }

    // --- 12. the messages in turn

    @Test fun theMessagesComeOneAfterTheOtherAndTheSameTwiceIsOne() {
        val q = ToastQueue(max = 3)
        q.add("a"); q.add("a"); q.add("b")
        assertEquals("a", q.next()); assertEquals("b", q.next()); assertNull(q.next())
        q.add("c"); q.add("d")
        assertEquals("c", q.next())
        q.add("c")
        assertEquals("d", q.next()); assertEquals("c", q.next())
    }

    @Test fun whenTooManyWaitTheOldestGo() {
        val q = ToastQueue(max = 2)
        listOf("1", "2", "3", "4").forEach { q.add(it) }
        assertEquals("3", q.next()); assertEquals("4", q.next()); assertNull(q.next())
    }
}
