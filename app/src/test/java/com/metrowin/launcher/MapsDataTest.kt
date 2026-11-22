package com.metrowin.launcher

import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.distanceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** What the map reads from the search and routing servers, what it keeps, and how it writes a distance. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsDataTest {
    @Test fun placesComeWithTheNameBeforeTheFirstComma() {
        val json = """[{"lat":"41.89","lon":"12.49","display_name":"Colosseo, Celio, Roma"},{"lat":"x","lon":"1","display_name":"Bad"},{"lat":"95","lon":"1","display_name":"Out"}]"""
        val places = MapsNet.parsePlaces(json)!!
        assertEquals(1, places.size)
        assertEquals("Colosseo", places[0].name)
        assertEquals(41.89, places[0].lat, 0.0)
        assertNull(MapsNet.parsePlaces("not json"))
        assertTrue(MapsNet.parsePlaces("[]")!!.isEmpty())
    }

    @Test fun routeIsTheLineAndTheNumbers() {
        val json = """{"code":"Ok","routes":[{"distance":1562.8,"duration":167,"geometry":{"coordinates":[[12.49,41.90],[12.48,41.89]]}}]}"""
        val route = MapsNet.parseRoute(json)!!
        assertEquals(2, route.points.size)
        // The server writes longitude first; the map wants latitude first.
        assertEquals(41.90, route.points[0].first, 0.0)
        assertEquals(12.49, route.points[0].second, 0.0)
        assertEquals(1562.8, route.meters, 0.0)
        assertNull(MapsNet.parseRoute("""{"code":"NoRoute","routes":[]}"""))
        assertNull(MapsNet.parseRoute("""{"code":"Ok","routes":[{"distance":1,"duration":1,"geometry":{"coordinates":[[1,1]]}}]}"""))
    }

    @Test fun addressesAreEncoded() {
        val search = MapsNet.searchUrl("via Roma & più", "it-IT")
        assertTrue(search, search.startsWith("https://nominatim.openstreetmap.org/search?q=via+Roma+%26+pi%C3%B9"))
        val route = MapsNet.routeUrl(Travel.Foot, Place("a", 41.5, 12.25), Place("b", 41.6, 12.35))
        assertEquals("https://routing.openstreetmap.de/routed-foot/route/v1/driving/12.250000,41.500000;12.350000,41.600000?overview=full&geometries=geojson&steps=true&alternatives=true", route)
    }

    @Test fun savedPlacesRoundTrip() {
        val list = listOf(Place("Casa", 1.5, 2.5), Place("Ufficio, \"Nord\"", -3.0, 4.0))
        val back = MapsStore.decode(MapsStore.encode(list))
        assertEquals(2, back.size)
        assertEquals("Ufficio, \"Nord\"", back[1].name)
        assertTrue(back[0].same(Place("x", 1.5, 2.5)))
        assertTrue(MapsStore.decode("garbage").isEmpty())
        assertTrue(MapsStore.decode(null).isEmpty())
    }

    @Test fun distancesAreMetersThenKilometers() {
        assertEquals("950 m", distanceText(950.4, Locale.US))
        assertEquals("1.6 km", distanceText(1562.8, Locale.US))
    }
}
