package com.metrowin.launcher

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.AnswerCache
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Navigation
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.PlaceFormat
import com.metrowin.launcher.maps.RateGate
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SavedRoute
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.distanceText
import com.metrowin.launcher.maps.placeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The arithmetic of the map (coordinates, Plus Codes, links, the drive), the files it writes and reads, the rules of the servers, and what it keeps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsGeoTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    // --- coordinates
    @Test fun distanceAndBearing() {
        // Rome to Milan is about 477 km, to the north-north-west.
        val d = Geo.distance(41.9028, 12.4964, 45.4642, 9.19)
        assertEquals(477_000.0, d, 5_000.0)
        val b = Geo.bearing(41.9028, 12.4964, 45.4642, 9.19)
        assertTrue(b > 320 && b < 350)
        assertEquals(0.0, Geo.distance(1.0, 2.0, 1.0, 2.0), 0.0)
    }

    @Test fun plusCodeRoundTrips() {
        val code = Geo.plusCode(47.365562, 8.524813)
        assertEquals(11, code.length)
        val back = Geo.decodePlusCode(code)!!
        assertEquals(47.3655, back.first, 0.001)
        assertEquals(8.5248, back.second, 0.001)
        // A known code of Zurich.
        val zurich = Geo.decodePlusCode("8FVC9G8F+6X")!!
        assertEquals(47.3655, zurich.first, 0.001)
        assertEquals(8.5248, zurich.second, 0.001)
        assertNull(Geo.decodePlusCode("9G8F+6X"))
        assertNull(Geo.decodePlusCode("hello"))
    }

    @Test fun pastedTextBecomesAPlace() {
        assertEquals(45.5 to 9.25, Geo.parse("45.5, 9.25"))
        assertEquals(-33.9 to 151.2, Geo.parse("-33.9 151.2"))
        assertEquals(45.5 to 9.25, Geo.parse("geo:45.5,9.25?z=15"))
        assertEquals(41.89 to 12.49, Geo.parse("https://www.openstreetmap.org/#map=17/41.89/12.49"))
        assertEquals(41.89 to 12.49, Geo.parse("https://www.openstreetmap.org/?mlat=41.89&mlon=12.49#map=17/41.0/12.0"))
        val dms = Geo.parse("45°30′15.5″N 12°10′20″E")!!
        assertEquals(45.5043, dms.first, 0.0001)
        assertEquals(12.1722, dms.second, 0.0001)
        val south = Geo.parse("33.9S 151.2E")!!
        assertEquals(-33.9, south.first, 0.0001)
        assertNotNull(Geo.parse("8FVC9G8F+6X"))
        assertNull(Geo.parse("via Roma 1"))
        assertNull(Geo.parse("95, 10"))
        assertNull(Geo.parse("45N 46N"))
    }

    @Test fun coordinatesAreWritten() {
        assertEquals("45.50000, 9.25000", Geo.decimal(45.5, 9.25))
        assertEquals("45°30′00.0″N 9°15′00.0″E", Geo.dms(45.5, 9.25))
        assertEquals("33°54′00.0″S 151°12′00.0″W", Geo.dms(-33.9, -151.2))
        assertTrue(Geo.osmLink(1.0, 2.0).startsWith("https://www.openstreetmap.org/?mlat=1.000000&mlon=2.000000#map=17/"))
        assertEquals("https://www.openstreetmap.org/directions?engine=fossgis_osrm_foot&route=1.00000,2.00000;3.00000,4.00000", Geo.routeLink(Travel.Foot, listOf(1.0 to 2.0, 3.0 to 4.0)))
    }

    @Test fun distancesInMilesAndKilometers() {
        assertEquals("100 ft", distanceText(30.5, Locale.US, true))
        assertEquals("1.0 mi", distanceText(1609.344, Locale.US, true))
        assertEquals("30 m", distanceText(30.5, Locale.US))
    }

    // --- route, drive
    private val line = listOf(0.0 to 0.0, 0.0 to 0.01, 0.0 to 0.02)

    @Test fun distanceToTheLine() {
        // 0.001 degrees of latitude are about 111 m.
        assertEquals(111.0, Geo.distanceToLine(0.001, 0.005, line), 2.0)
        assertEquals(0.0, Geo.distanceToLine(0.0, 0.015, line), 0.5)
        assertEquals(Double.MAX_VALUE, Geo.distanceToLine(0.0, 0.0, emptyList()), 0.0)
    }

    @Test fun theDriveMovesOnAndNoticesTheRoadIsLeft() {
        val steps = listOf(Step("depart", "", "A", 1000.0, 0.0, 0.0), Step("turn", "left", "B", 1000.0, 0.0, 0.01), Step("arrive", "", "", 0.0, 0.0, 0.02))
        assertEquals(0, Navigation.advance(steps, 0, 0.0, 0.005))
        assertEquals(1, Navigation.advance(steps, 0, 0.0, 0.01))
        assertEquals(2, Navigation.advance(steps, 1, 0.0, 0.02))
        val route = Route(line, 2000.0, 100.0, steps)
        assertFalse(Navigation.offRoute(route, 0.0003, 0.005))
        assertTrue(Navigation.offRoute(route, 0.002, 0.005))
        assertEquals(555.0, Navigation.toNext(steps, 0, 0.0, 0.005), 5.0)
    }

    @Test fun resampleAndClimb() {
        val points = Geo.resample(line, 5)
        assertEquals(5, points.size)
        assertEquals(0.01, points[2].second, 0.0001)
        val (up, down) = Geo.climb(listOf(100.0, 110.0, 105.0, 105.4, 120.0))
        assertEquals(24.6, up, 0.01)
        assertEquals(5.0, down, 0.01)
    }

    @Test fun nearPlacesGoTogether() {
        val places = listOf(Place("a", 45.0, 9.0), Place("b", 45.0001, 9.0001), Place("c", 46.0, 10.0))
        assertEquals(listOf(2, 1), Geo.cluster(places, 10.0).map { it.size }.sortedDescending())
        assertEquals(3, Geo.cluster(places, 19.0).size)
    }

    // --- the answers of the servers
    @Test fun routesComeWithTheirStepsAndAlternatives() {
        val json = """{"code":"Ok","routes":[
            {"distance":1000,"duration":100,"geometry":{"coordinates":[[12.0,41.0],[12.01,41.0]]},"legs":[{"steps":[
              {"distance":500,"name":"Via Roma","maneuver":{"type":"depart","location":[12.0,41.0]}},
              {"distance":500,"name":"","maneuver":{"type":"roundabout","modifier":"right","exit":2,"location":[12.005,41.0]}}]}]},
            {"distance":1200,"duration":130,"geometry":{"coordinates":[[12.0,41.0],[12.0,41.01],[12.01,41.0]]}}]}"""
        val routes = MapsNet.parseRoutes(json)!!
        assertEquals(2, routes.size)
        assertEquals(2, routes[0].steps.size)
        assertEquals("Via Roma", routes[0].steps[0].name)
        assertEquals(2, routes[0].steps[1].exit)
        assertEquals(41.0, routes[0].steps[1].lat, 0.0)
        assertTrue(routes[1].steps.isEmpty())
        assertNull(MapsNet.parseRoutes("""{"code":"NoRoute"}"""))
    }

    @Test fun routeAddressHasStopsAndExclusions() {
        val url = MapsNet.routeUrl(Travel.Car, listOf(Place("a", 1.0, 2.0), Place("b", 3.0, 4.0), Place("c", 5.0, 6.0)), "motorway,toll")
        assertTrue(url, url.startsWith("https://routing.openstreetmap.de/routed-car/route/v1/driving/2.000000,1.000000;4.000000,3.000000;6.000000,5.000000?"))
        assertTrue(url, url.endsWith("&exclude=motorway,toll"))
        val own = MapsNet.routeUrl(Travel.Bike, listOf(Place("a", 1.0, 2.0), Place("b", 3.0, 4.0)), servers = MapsServers("https://n.example", "https://r.example"))
        assertTrue(own, own.startsWith("https://r.example/route/v1/cycling/"))
    }

    @Test fun searchWeighsTheVisibleArea() {
        val url = MapsNet.searchUrl("bar", "it", doubleArrayOf(9.0, 45.0, 9.5, 45.5))
        assertTrue(url, url.endsWith("&viewbox=9.00000,45.50000,9.50000,45.00000"))
        assertTrue(MapsNet.reverseUrl(45.0, 9.0, "it").startsWith("https://nominatim.openstreetmap.org/reverse?lat=45.000000&lon=9.000000"))
    }

    @Test fun nearbyAndElevationAnswers() {
        val near = MapsNet.parseNearby(
            """[{"lat":"45.2","lon":"9.2","name":"Far","display_name":"Far, Milano","type":"fuel"},{"lat":"45.1","lon":"9.1","name":"Near","display_name":"Near, Milano","type":"fuel"},{"lat":"45.1","lon":"9.1","name":"Fuel","display_name":"Fuel, Milano","type":"cafe"}]""",
            "fuel", "Fuel station", 45.1, 9.1,
        )!!
        assertEquals(listOf("Near", "Far"), near.map { it.name })
        assertEquals("Fuel station", MapsNet.parseNearby("""[{"lat":"45.1","lon":"9.1","display_name":"Via Roma, Milano","type":"fuel"}]""", "fuel", "Fuel station", 45.1, 9.1)!![0].name)
        assertEquals(listOf(10.0, 12.5), MapsNet.parseElevations("""{"elevation":[10,12.5]}"""))
        assertNull(MapsNet.parseElevations("x"))
        assertEquals("Via Roma, Milano", MapsNet.parseAddress("""{"display_name":"Via Roma, Milano"}"""))
        assertTrue(MapsNet.nearbyUrl(45.0, 9.0, "amenity=fuel", "it").contains("/search?amenity=fuel&format=jsonv2&limit=40&bounded=1"))
        assertTrue(MapsNet.elevationUrl(listOf(1.0 to 2.0, 3.0 to 4.0)).endsWith("latitude=1.0000,3.0000&longitude=2.0000,4.0000"))
    }

    // --- the rules of fair use
    @Test fun oneRequestASecond() {
        var now = 10_000L
        val gate = RateGate(1000) { now }
        assertEquals(0L, gate.book())
        assertEquals(1000L, gate.book())
        now += 5_000
        assertEquals(0L, gate.book())
    }

    @Test fun answersAreKeptForAWhile() {
        var now = 0L
        val cache = AnswerCache(2, 1000) { now }
        cache.put("a", "1"); cache.put("b", "2"); cache.put("c", "3")
        assertNull(cache.get("a"))
        assertEquals("3", cache.get("c"))
        now += 2000
        assertNull(cache.get("c"))
    }

    @Test fun onlyHttpsHostsAreAccepted() {
        assertEquals("https://example.org/osm", MapsServers.clean(" https://example.org/osm/ "))
        assertEquals("", MapsServers.clean("http://example.org"))
        assertEquals("", MapsServers.clean("https://user:pw@example.org"))
        assertEquals("", MapsServers.clean("https://example.org/?x=1"))
        assertEquals("", MapsServers.clean("javascript:alert(1)"))
        assertEquals("https://t.example/{z}/{x}/{y}.png", MapsServers.cleanTiles("https://t.example/{z}/{x}/{y}.png"))
        assertEquals("", MapsServers.cleanTiles("https://t.example/{z}/{x}.png"))
        assertEquals("", MapsServers.cleanTiles("http://t.example/{z}/{x}/{y}.png"))
    }

    // --- files
    private val places = listOf(Place("Casa & \"Giardino\"", 45.5, 9.25, note = "chiave <sotto> il vaso"), Place("Ufficio", -33.9, 151.2))

    @Test fun placesRoundTripThroughEveryFormat() {
        PlaceFormat.entries.forEach { format ->
            val back = MapsFiles.importPlaces(MapsFiles.exportPlaces(format, places))
            assertEquals(format.name, 2, back.size)
            assertEquals(format.name, "Casa & \"Giardino\"", back[0].name)
            assertEquals(format.name, 45.5, back[0].lat, 1e-6)
            assertEquals(format.name, 9.25, back[0].lon, 1e-6)
            assertEquals(format.name, -33.9, back[1].lat, 1e-6)
            assertEquals(format.name, "chiave <sotto> il vaso", back[0].note)
        }
        assertTrue(MapsFiles.importPlaces("not a file").isEmpty())
        assertTrue(MapsFiles.importPlaces("""{"type":"Feature","geometry":{"type":"Point","coordinates":[200,95]}}""").isEmpty())
    }

    @Test fun aTrackIsReadEvenWhenCutShort() {
        val gpx = MapsFiles.lineGpx("t", listOf(1.0 to 2.0, 1.001 to 2.0), listOf(0L, 1000L))
        assertEquals(2, MapsFiles.linePoints(gpx).size)
        assertTrue(gpx.contains("<time>1970-01-01T00:00:01Z</time>"))
        val cut = gpx.substringBefore("</trkseg>")
        assertEquals(2, MapsFiles.linePoints(cut).size)
        assertEquals(111.0, MapsFiles.lengthOf(MapsFiles.linePoints(gpx)), 2.0)
    }

    // --- what the map keeps
    @Test fun favoritesKeepNoteColorAndCategory() {
        val list = listOf(Place("Bar", 1.0, 2.0, note = "buono", color = 3, category = "caffè"))
        val back = MapsStore.decode(MapsStore.encode(list))[0]
        assertEquals("buono", back.note)
        assertEquals(3, back.color)
        assertEquals("caffè", back.category)
        assertTrue(back.same(list[0]))
    }

    @Test fun savedRoutesRoundTrip() {
        val steps = listOf(Step("turn", "left", "Via Roma", 120.5, 41.0, 12.0, 0))
        val saved = SavedRoute("A → B", Travel.Bike, Route(listOf(41.0 to 12.0, 41.1 to 12.1), 1500.0, 300.0, steps), 42L)
        val back = MapsStore.decodeRoutes(MapsStore.encodeRoutes(listOf(saved)))[0]
        assertEquals("A → B", back.name)
        assertEquals(Travel.Bike, back.travel)
        assertEquals(2, back.route.points.size)
        assertEquals("Via Roma", back.route.steps[0].name)
        assertEquals(1500.0, back.route.meters, 0.0)
        assertTrue(MapsStore.decodeRoutes("junk").isEmpty())
    }

    @Test fun optionsHistoryHomeAndServers() {
        val store = MapsStore(context)
        MapsOption.entries.forEach { assertEquals(it.name, it.default, store.on(it)) }
        // What sends something to a server other than the tiles starts off.
        assertFalse(MapsOption.Elevation.default)
        assertFalse(MapsOption.Fallback.default)
        assertFalse(MapsOption.WifiOnly.default)
        store.set(MapsOption.Miles, true)
        assertTrue(store.on(MapsOption.Miles))
        (1..12).forEach { store.addRecent("q$it") }
        store.addRecent("Q5")
        val recents = store.recents()
        assertEquals(10, recents.size)
        assertEquals("Q5", recents[0])
        assertEquals(1, recents.count { it.equals("q5", true) })
        store.clearRecents()
        assertTrue(store.recents().isEmpty())
        assertNull(store.special("home"))
        store.setSpecial("home", Place("Casa", 1.0, 2.0))
        assertEquals("Casa", store.special("home")!!.name)
        store.setSpecial("home", null)
        assertNull(store.special("home"))
        store.servers = MapsServers("https://n.example", MapsServers.DEFAULT_ROUTE, "https://t.example/{z}/{x}/{y}.png")
        assertEquals("https://n.example", store.servers.search)
        assertEquals(MapsServers.DEFAULT_ROUTE, store.servers.route)
        assertEquals("n.example", store.servers.searchHost)
    }

    // --- links and shared text
    @Test fun linksAndSharedTextOpenOnThePlace() {
        val geo = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("geo:45.1,9.2?q=45.1,9.2(Bar%20Sport)")))!!
        assertEquals("Bar Sport", geo.first!!.name)
        assertEquals(45.1, geo.first!!.lat, 0.0)
        val bare = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("geo:45.1,9.2")))!!
        assertEquals(9.2, bare.first!!.lon, 0.0)
        val words = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=Colosseo%20Roma")))!!
        assertNull(words.first)
        assertEquals("Colosseo Roma", words.second)
        val osm = placeOf(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=41.89&mlon=12.49")))!!
        assertEquals(41.89, osm.first!!.lat, 0.0)
        val shared = placeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Guarda qui https://www.openstreetmap.org/#map=17/41.89/12.49 ciao"))!!
        assertEquals(12.49, shared.first!!.lon, 0.0)
        val text = placeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "Pizzeria da Mario"))!!
        assertEquals("Pizzeria da Mario", text.second)
        assertNull(placeOf(Intent(Intent.ACTION_MAIN)))
        assertNull(placeOf(null))
    }

    // --- the tile on Start
    @Test fun theTileSaysWhereTheCarIsAndHowFarHomeIs() {
        val w = com.metrowin.launcher.data.MiniWords({ "" }, { "" }, { "" }, "", "", "", "Parked car", { "Home is $it away" })
        val car = com.metrowin.launcher.data.ParkedCar(1.0, 2.0, null, 0L)
        val faces = com.metrowin.launcher.data.MiniTiles.maps(w, car, 3200.0) { distanceText(it, Locale.US) }
        assertEquals(listOf<com.metrowin.launcher.notifications.LiveCard>(com.metrowin.launcher.notifications.LiveCard.Digest("Parked car", "Home is 3.2 km away")), faces)
        assertTrue(com.metrowin.launcher.data.MiniTiles.maps(w, null, null) { "" }.isEmpty())
        assertEquals(1, com.metrowin.launcher.data.MiniTiles.maps(w, null, 500.0) { distanceText(it, Locale.US) }.size)
        // The face is personal: off until the user turns it on.
        assertTrue("maps" in com.metrowin.launcher.data.MiniTiles.personal)
        assertFalse(com.metrowin.launcher.data.MiniTiles.on(context, "maps"))
    }
}
