package com.metrowin.launcher

import com.metrowin.launcher.maps.MapStyle
import com.metrowin.launcher.maps.Transit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stops drawn on the map: the address asked, the answer read (the most important first, a cap), and the style of public transport. */
class MapsStopsTest {
    @Test fun theAddressHasTheBox() {
        assertEquals("https://x/api/v1/map/stops?min=45.100000,9.100000&max=45.200000,9.300000", Transit.stopsUrl("https://x", 45.1, 9.1, 45.2, 9.3))
    }

    @Test fun theMostImportantComeFirstAndWithoutAnIdTheyAreLeftOut() {
        val json = """[{"name":"B","stopId":"b","lat":45.0,"lon":9.0,"importance":0.1},{"name":"A","stopId":"a","lat":45.1,"lon":9.1,"importance":0.9},{"name":"X","stopId":"","lat":1.0,"lon":1.0}]"""
        assertEquals(listOf("A", "B"), Transit.parseStops(json)!!.map { it.name })
    }

    @Test fun aBigAnswerIsCappedAndABrokenOneIsNull() {
        val many = (0 until 400).joinToString(",", "[", "]") { """{"name":"s$it","stopId":"i$it","lat":45.0,"lon":9.0,"importance":${it / 1000.0}}""" }
        assertEquals(Transit.MAX_STOPS, Transit.parseStops(many)!!.size)
        assertNull(Transit.parseStops("not json"))
    }

    @Test fun theTransportStyleNoLongerUsesTheDeadServer() {
        assertTrue(MapStyle.Transport.source.baseUrl.startsWith("https://"))
        assertTrue(!MapStyle.Transport.source.baseUrl.contains("openptmap"))
    }

    @Test fun theKindOfAStopComesFromItsModes() {
        val json = """[{"name":"T","stopId":"t","lat":1.0,"lon":1.0,"modes":["TRAM"]},{"name":"M","stopId":"m","lat":1.0,"lon":1.0,"modes":["SUBWAY","TRAM"]},{"name":"R","stopId":"r","lat":1.0,"lon":1.0,"modes":["BUS","HIGHSPEED_RAIL"]},{"name":"B","stopId":"b","lat":1.0,"lon":1.0,"modes":["BUS"]},{"name":"N","stopId":"n","lat":1.0,"lon":1.0}]"""
        assertEquals(mapOf("T" to 3, "M" to 2, "R" to 1, "B" to 0, "N" to 0), Transit.parseStops(json)!!.associate { it.name to it.kind })
    }
}
