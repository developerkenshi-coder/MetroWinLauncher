package com.metrowin.launcher

import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.NetService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The places of one kind around you from the data servers of OpenStreetMap (Overpass). */
class MapsOverpassTest {
    private val box = doubleArrayOf(9.18, 45.42, 9.22, 45.45)

    @Test fun theQuestionAsksForEverythingOfOneKindInTheBox() {
        val q = MapsNet.overpassQuery("amenity=pharmacy", box)
        assertEquals("[out:json][timeout:12];nwr[\"amenity\"=\"pharmacy\"](45.42000,9.18000,45.45000,9.22000);out center 150;", q)
        assertTrue(MapsNet.overpassUrl("https://overpass.openstreetmap.fr/api/interpreter", "amenity=pharmacy", box).startsWith("https://overpass.openstreetmap.fr/api/interpreter?data=%5Bout"))
    }

    @Test fun aTagCannotBreakOutOfTheQuestion() {
        val q = MapsNet.overpassQuery("amenity=pharmacy\"];out;//", box)
        assertTrue(q, "\"];" !in q.substringAfter("nwr["))
    }

    private val answer = """{"elements":[
        {"type":"node","id":1,"lat":45.4300,"lon":9.2000,"tags":{"amenity":"pharmacy","name":"Farmacia Centrale","addr:street":"Via Roma","addr:housenumber":"5","addr:city":"Milano","phone":"+39 02 1234567","opening_hours":"Mo-Sa 09:00-19:00"}},
        {"type":"way","id":2,"center":{"lat":45.4410,"lon":9.2100},"tags":{"amenity":"pharmacy","brand":"Lloyds"}},
        {"type":"node","id":3,"lat":45.4301,"lon":9.2001,"tags":{"amenity":"pharmacy"}},
        {"type":"relation","id":4,"tags":{"amenity":"pharmacy","name":"No place"}}
    ]}"""

    @Test fun theNearestComeFirstAndAnUnnamedPlaceTakesABrandOrTheKindName() {
        val places = MapsNet.parseOverpass(answer, "amenity=pharmacy", "Pharmacy", 45.4300, 9.2000)!!
        assertEquals(listOf("Farmacia Centrale", "Pharmacy", "Lloyds"), places.map { it.name })
        assertEquals("pharmacy", places[0].kind)
    }

    @Test fun addressPhoneAndHoursComeAlong() {
        val p = MapsNet.parseOverpass(answer, "amenity=pharmacy", "Pharmacy", 45.4300, 9.2000)!!.first()
        assertEquals("Via Roma 5, Milano", p.detail)
        assertEquals("+39 02 1234567", p.phone)
        assertEquals("Mo-Sa 09:00-19:00", p.hours)
    }

    @Test fun aWayIsPlacedAtItsCentreAndAnElementWithNoPlaceIsLeftOut() {
        val places = MapsNet.parseOverpass(answer, "amenity=pharmacy", "Pharmacy", 45.4300, 9.2000)!!
        assertEquals(3, places.size)
        assertEquals(45.4410, places.last().lat, 1e-6)
    }

    @Test fun aListOfAnyLengthIsKeptToSixtyAndAnAnswerThatIsNotOneIsNull() {
        val many = (1..200).joinToString(",") { """{"type":"node","id":$it,"lat":${45.43 + it / 10000.0},"lon":9.2,"tags":{"amenity":"cafe","name":"C$it"}}""" }
        assertEquals(60, MapsNet.parseOverpass("""{"elements":[$many]}""", "amenity=cafe", "Cafe", 45.43, 9.2)!!.size)
        assertEquals(null, MapsNet.parseOverpass("<html>at capacity</html>", "amenity=cafe", "Cafe", 45.43, 9.2))
        assertNotNull(MapsNet.parseOverpass("""{"elements":[]}""", "amenity=cafe", "Cafe", 45.43, 9.2))
    }

    @Test fun theServiceHasItsOwnNameInTheCountOfRequests() {
        assertEquals("Overpass", NetService.Overpass.label)
    }
}
