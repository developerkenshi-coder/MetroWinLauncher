package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.TransitFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Public transport: the address asked, the answer of MOTIS read (the names checked against a real answer of Transitous), the filters, the switch that starts off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsTransitTest {
    private val from = Place("A", 41.9009, 12.5016)
    private val to = Place("B", 41.8962, 12.4823)

    private val plan = """{"itineraries":[{"duration":1260,"startTime":"2026-11-19T13:51:00Z","endTime":"2026-11-19T14:12:00Z","transfers":0,"legs":[
        {"mode":"WALK","from":{"name":"START","lat":41.9009,"lon":12.5016,"departure":"2026-11-19T13:51:00Z","scheduledDeparture":"2026-11-19T13:51:00Z"},
         "to":{"name":"Termini","stopId":"it-Lazio-Rome_BD11","lat":41.901028,"lon":12.500052,"arrival":"2026-11-19T13:55:00Z","scheduledArrival":"2026-11-19T13:55:00Z"},
         "startTime":"2026-11-19T13:51:00Z","endTime":"2026-11-19T13:55:00Z","scheduledStartTime":"2026-11-19T13:51:00Z","realTime":false,
         "legGeometry":{"points":"w{fe~W{slmmFpz@x~@","precision":7,"length":2}},
        {"mode":"SUBWAY","from":{"name":"Termini","stopId":"it-Lazio-Rome_BD11","lat":41.901028,"lon":12.500052,"departure":"2026-11-19T13:58:00Z","scheduledDeparture":"2026-11-19T13:55:00Z"},
         "to":{"name":"Colosseo","stopId":"it-Lazio-Rome_BD13","lat":41.89129,"lon":12.491474,"arrival":"2026-11-19T14:01:00Z","scheduledArrival":"2026-11-19T13:58:00Z"},
         "startTime":"2026-11-19T13:58:00Z","endTime":"2026-11-19T14:01:00Z","scheduledStartTime":"2026-11-19T13:55:00Z","realTime":true,"headsign":"LAURENTINA (MB)",
         "routeColor":"0570b5","agencyName":"Atac","routeShortName":"MEB","cancelled":false,
         "intermediateStops":[{"name":"Cavour","stopId":"it-Lazio-Rome_BD12","lat":41.895138,"lon":12.493609,"arrival":"2026-11-19T14:00:00Z","scheduledArrival":"2026-11-19T13:57:00Z"}],
         "legGeometry":{"points":"w{fe~W{slmmFpz@x~@","precision":7,"length":2}}]}],
        "nextPageCursor":"LATER|1795097400","previousPageCursor":"EARLIER|1795096140"}"""

    @Test fun theLinePolylineHasSevenDigitsAndTheNamesAreRead() {
        val line = Transit.decode("w{fe~W{slmmFpz@x~@", 7)
        assertEquals(41.900846, line[0].first, 1e-7)
        assertEquals(12.501589, line[1].second, 1e-6)
        val p = Transit.parsePlan(plan)!!
        assertEquals(1, p.itins.size)
        val t = p.itins[0]
        assertEquals(1260, t.seconds)
        assertEquals(2, t.legs.size)
        assertFalse(t.legs[0].onLine)
        val metro = t.legs[1]
        assertTrue(metro.onLine)
        assertEquals("MEB", metro.line)
        assertEquals("LAURENTINA (MB)", metro.head)
        assertEquals(0xFF0570B5.toInt(), metro.color)
        assertEquals(3, metro.delayMin)
        assertEquals(3, t.delayMin)
        assertEquals(1, metro.via.size)
        assertEquals("Cavour", metro.via[0].name)
        assertEquals("LATER|1795097400", p.next)
        assertEquals("+3", Transit.delayText(metro.delayMin))
        assertEquals("", Transit.delayText(0))
    }

    @Test fun noTripsMeansNoDataAndAWrongAnswerIsNull() {
        assertTrue(Transit.parsePlan("""{"itineraries":[],"nextPageCursor":"","previousPageCursor":""}""")!!.itins.isEmpty())
        assertNull(Transit.parsePlan("not json"))
        assertNull(Transit.parseDepartures("{}"))
    }

    @Test fun theAddressHasWhatWasAskedAndNothingMore() {
        val plain = Transit.planUrl(Transit.DEFAULT, from, to, null, false, TransitFilters(), 5)
        assertEquals("https://api.transitous.org/api/v1/plan?fromPlace=41.900900,12.501600&toPlace=41.896200,12.482300&numItineraries=5&pedestrianSpeed=1.39", plain)
        val f = TransitFilters(transfers = 1, walkMin = 10, modes = 2, first = 1, last = 1)
        val url = Transit.planUrl(Transit.DEFAULT, from, to, 1_795_000_000_000L, true, f, 4, "LATER|123")
        listOf("arriveBy=true", "maxTransfers=1", "transitModes=BUS", "preTransitModes=BIKE", "postTransitModes=BIKE", "maxPreTransitTime=600", "maxPostTransitTime=600", "pageCursor=LATER%7C123", "pedestrianSpeed=1.11")
            .forEach { assertTrue(it + " in " + url, it in url) }
        assertTrue("time=" in url)
        assertEquals("https://x.example/api/v5/stoptimes?stopId=a%3Fb&n=12", Transit.departuresUrl("https://x.example", "a?b"))
    }

    @Test fun theFiltersSurviveTheStoreAndABadValueFallsBack() {
        val f = TransitFilters(2, 15, 3, 2, 1)
        val back = TransitFilters.decode(f.encode())
        assertEquals(f.encode(), back.encode())
        assertEquals(TransitFilters().encode(), TransitFilters.decode("99,99,99,99,99").encode())
        assertEquals(TransitFilters().encode(), TransitFilters.decode(null).encode())
    }

    @Test fun theUserAgentHasNameVersionAndContact() {
        assertEquals("MetroWinLauncher/26.11.4B (+https://github.com/developerkenshi-coder/MetroWinLauncher)", Transit.userAgent("26.11.4B"))
    }

    @Test fun departuresAndNearStopsAreGroupedByStop() {
        val near = """{"stopTimes":[
            {"mode":"BUS","headsign":"X","routeShortName":"16","routeColor":"ff0000","realTime":true,"place":{"name":"Termini","stopId":"s1","lat":41.9010,"lon":12.5000,"departure":"2026-11-19T13:49:00Z","scheduledDeparture":"2026-11-19T13:47:00Z"}},
            {"mode":"BUS","headsign":"Y","routeShortName":"75","place":{"name":"Termini","stopId":"s1","lat":41.9010,"lon":12.5000,"departure":"2026-11-19T13:50:00Z","scheduledDeparture":"2026-11-19T13:50:00Z"}},
            {"mode":"TRAM","headsign":"Z","routeShortName":"8","place":{"name":"Far","stopId":"s2","lat":41.9100,"lon":12.5100,"departure":"2026-11-19T13:51:00Z","scheduledDeparture":"2026-11-19T13:51:00Z"}}]}"""
        val rows = Transit.parseNear(near, 41.9009, 12.5016)!!
        assertEquals(listOf("s1", "s2"), rows.map { it.stop.id })
        assertEquals(listOf("16", "75"), rows[0].lines.map { it.first })
        assertTrue(rows[0].meters < rows[1].meters)
        val d = Transit.parseDepartures(near)!!
        assertEquals(3, d.size)
        assertEquals(2, d[0].delayMin)
    }

    @Test fun theSwitchStartsOffAndTheServerIsYours() {
        assertFalse(MapsOption.PublicTransit.default)
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertFalse(store.on(MapsOption.PublicTransit))
        assertEquals(Transit.DEFAULT, store.servers.transit)
        store.servers = MapsServers(transit = "https://motis.example.org/")
        assertEquals("https://motis.example.org", store.servers.transit)
        store.servers = MapsServers(transit = "http://insecure.example.org")
        assertEquals(Transit.DEFAULT, store.servers.transit)
    }

    @Test fun aLineThatRunsToTheGulfOfGuineaAndBackIsCutToTheRealPoints() {
        // The 222 of Milan as Transitous gave it (a point near 0,0 between the two ends).
        val json = """{"itineraries":[{"duration":600,"startTime":"2026-12-06T19:20:00Z","endTime":"2026-12-06T19:30:00Z","transfers":0,"legs":[
            {"mode":"BUS","from":{"name":"Ripamonti","lat":45.413612,"lon":9.20617},"to":{"name":"Pieve E.","lat":45.355507,"lon":9.201445},
             "startTime":"2026-12-06T19:20:00Z","endTime":"2026-12-06T19:30:00Z","routeShortName":"222",
             "legGeometry":{"points":"orgeaZg__rnDtx_eaZtuutaG????????????????????a}pa`ZqlyqaG","precision":7,"length":13}}]}]}"""
        val pts = Transit.parsePlan(json)!!.itins[0].legs[0].points
        assertTrue(pts.all { it.first > 45.0 })
        assertEquals(45.413612, pts.first().first, 1e-6)
    }

    @Test fun aTripFollowedComesBackAfterARestartUntilItIsLongOver() {
        val itin = Transit.parsePlan(plan)!!.itins[0]
        val text = com.metrowin.launcher.maps.TransitResume.encode(itin, 1)
        val back = com.metrowin.launcher.maps.TransitResume.decode(text, itin.start)!!
        assertEquals(1, back.second)
        assertEquals(itin.legs.map { it.line to it.points.size }, back.first.legs.map { it.line to it.points.size })
        assertEquals(itin.legs[1].to.name, back.first.legs[1].to.name)
        assertNull(com.metrowin.launcher.maps.TransitResume.decode(text, itin.end + 2 * 3_600_000L))
        assertNull(com.metrowin.launcher.maps.TransitResume.decode("nope", 0L))
    }
}
