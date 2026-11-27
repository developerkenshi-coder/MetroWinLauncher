package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.FavStop
import com.metrowin.launcher.maps.Live
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Seg
import com.metrowin.launcher.maps.TItin
import com.metrowin.launcher.maps.TLeg
import com.metrowin.launcher.maps.TStop
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.TransitFilters
import com.metrowin.launcher.maps.TransitLogic
import com.metrowin.launcher.maps.TransitMore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/** Public transport, the second round: moving vehicles, the stop here, favorites, runs gone, the last vehicle, tickets and the wheelchair. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsTransitMoreTest {
    private val line = "w{fe~W{slmmFpz@x~@"
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    // A run as the real service gives it (the names are those of an answer of Transitous for Milan).
    private fun run(line: String, time: String, sched: String = time, real: Boolean = false, routeUrl: String = "", cancelled: Boolean = false) =
        """{"mode":"TRAM","realTime":$real,"headsign":"cenisio","agencyName":"ATM","agencyUrl":"http://www.atm.it/","routeUrl":"$routeUrl","routeShortName":"$line","wheelchairAccessible":"NOT_ACCESSIBLE",
           "place":{"name":"duomo","stopId":"s1","lat":45.46,"lon":9.19,"departure":"$time","scheduledDeparture":"$sched","cancelled":$cancelled}}"""

    private fun runs(vararg r: String) = Transit.parseDepartures("""{"stopTimes":[${r.joinToString(",")}]}""")!!

    @Test fun theNewFieldsAreReadFromARun() {
        val d = runs(run("14", "2026-11-21T00:11:00Z", routeUrl = "https://atm.example/14.pdf"))[0]
        assertEquals("ATM", d.agency)
        assertEquals("http://www.atm.it/", d.agencyUrl)
        assertEquals(-1, d.access)
        assertEquals("", Transit.web("javascript:alert(1)"))
        assertEquals("", Transit.web(null))
        assertEquals(0, Transit.access(null))
        assertEquals(0, Transit.access("UNKNOWN"))
        assertEquals(1, Transit.access("ACCESSIBLE"))
    }

    @Test fun aLegHasTheSiteTheFarePageAndTheWheelchair() {
        val json = """{"itineraries":[{"duration":600,"startTime":"2026-11-21T00:00:00Z","endTime":"2026-11-21T00:10:00Z","transfers":0,"legs":[
            {"mode":"SUBWAY","from":{"name":"A","stopId":"a","lat":45.0,"lon":9.0,"departure":"2026-11-21T00:00:00Z"},"to":{"name":"B","stopId":"b","lat":45.1,"lon":9.1,"arrival":"2026-11-21T00:10:00Z"},
             "startTime":"2026-11-21T00:00:00Z","endTime":"2026-11-21T00:10:00Z","routeShortName":"3","agencyName":"ATM","agencyUrl":"http://www.atm.it/","agencyFareUrl":"https://tickets.example/atm",
             "routeUrl":"","wheelchairAccessible":"ACCESSIBLE","legGeometry":{"points":"$line","precision":7}}]}]}"""
        val leg = Transit.parsePlan(json)!!.itins[0].legs[0]
        assertEquals("https://tickets.example/atm", leg.fareUrl)
        assertEquals("", leg.routeUrl)
        assertEquals(1, leg.access)
        assertEquals(listOf("ATM" to "https://tickets.example/atm"), TransitLogic.tickets(listOf(leg)))
    }

    @Test fun theTicketPageIsTheFarePageThenTheSiteThenNothing() {
        fun leg(site: String, fare: String) = TLeg("BUS", stop("a"), stop("b"), 0, 1, 0, false, "1", "", "Co", 0, emptyList(), emptyList(), false, site, fare)
        assertEquals(listOf("Co" to "http://a.example/"), TransitLogic.tickets(listOf(leg("http://a.example/", ""))))
        assertEquals(emptyList<Pair<String, String>>(), TransitLogic.tickets(listOf(leg("", ""))))
        assertEquals(1, TransitLogic.tickets(listOf(leg("http://a.example/", "https://f.example/"), leg("http://a.example/", "https://f.example/"))).size)
        // A stretch on foot has none.
        assertEquals(emptyList<Pair<String, String>>(), TransitLogic.tickets(listOf(TLeg("WALK", stop("a"), stop("b"), 0, 1, 0, false, "", "", "", 0, emptyList(), emptyList(), false, "http://x/", "http://y/"))))
    }

    private fun stop(name: String) = TStop(name, name, 45.0, 9.0, 0, 0)

    @Test fun theLinksAreTheSiteOfEachCompanyAndThePagesOfTheLinesThatHaveOne() {
        val rows = runs(run("14", "2026-11-21T00:11:00Z"), run("3", "2026-11-21T00:12:00Z", routeUrl = "https://atm.example/3"), run("14", "2026-11-21T00:20:00Z"))
        val links = TransitLogic.links(rows)
        assertEquals(listOf("http://www.atm.it/", "https://atm.example/3"), links.map { it.url })
        assertEquals("ATM", links[0].label)
        assertEquals("", links[0].line)
        assertEquals("3", links[1].line)
    }

    @Test fun theAddressesAskForTheRunsGoneTheLastOnesAndTheVehicles() {
        assertEquals("https://x.example/api/v5/stoptimes?stopId=s&n=40&direction=EARLIER", Transit.pastUrl("https://x.example", "s"))
        val last = Transit.lastUrl("https://x.example", "s", at("2026-11-22T03:00:30Z"))
        assertEquals("https://x.example/api/v5/stoptimes?stopId=s&n=60&time=2026-11-22T03%3A00%3A00Z&arriveBy=true", last)
        val trips = Transit.tripsUrl("https://x.example", 45.45, 9.18, 45.47, 9.2, at("2026-11-21T00:08:05Z"), at("2026-11-21T00:10:05Z"), 15)
        assertEquals("https://x.example/api/v5/map/trips?min=45.450000,9.180000&max=45.470000,9.200000&startTime=2026-11-21T00%3A08%3A05Z&endTime=2026-11-21T00%3A10%3A05Z&zoom=15", trips)
    }

    @Test fun theLastVehicleIsTheLastBeforeFourInTheMorning() {
        val rome = ZoneId.of("Europe/Rome")
        assertEquals(at("2026-11-22T03:00:00Z"), TransitLogic.serviceEnd(at("2026-11-21T09:00:00Z"), rome))
        // At one at night the day is still the one that began the evening before.
        assertEquals(at("2026-11-21T03:00:00Z"), TransitLogic.serviceEnd(at("2026-11-21T00:00:00Z"), rome))
        // Just at four it is the next one.
        assertEquals(at("2026-11-22T03:00:00Z"), TransitLogic.serviceEnd(at("2026-11-21T03:00:00Z"), rome))
        val rows = runs(run("14", "2026-11-20T22:10:00Z"), run("14", "2026-11-20T23:30:00Z"), run("3", "2026-11-20T23:00:00Z"), run("12", "2026-11-21T01:00:00Z", cancelled = true))
        val last = TransitLogic.lastByLine(rows)
        assertEquals(listOf("3", "14"), last.map { it.line })
        assertEquals(at("2026-11-20T23:30:00Z"), last[1].at)
    }

    @Test fun theDelaysOfThePastRunsAreThoseOfTheRunsTheFeedKnewLive() {
        val now = at("2026-11-21T00:10:00Z")
        val rows = runs(
            run("14", "2026-11-21T00:02:00Z", "2026-11-21T00:00:00Z", true), run("14", "2026-11-21T00:07:00Z", "2026-11-21T00:07:00Z", true), run("14", "2026-11-21T00:09:00Z", "2026-11-21T00:06:00Z", true),
            run("14", "2026-11-21T00:30:00Z", "2026-11-21T00:30:00Z", true), run("3", "2026-11-21T00:05:00Z"), run("3", "2026-11-21T00:08:00Z"),
        )
        val past = TransitLogic.pastDelays(rows, now)
        assertEquals(listOf("3", "14"), past.map { it.line })
        assertEquals(emptyList<Int>(), past[0].delays)
        assertEquals(2, past[0].runs)
        assertEquals(listOf(2, 0, 3), past[1].delays)
        assertEquals(3, past[1].runs)
        assertEquals(2, past[1].average)
        assertTrue(TransitLogic.pastDelays(emptyList(), now).isEmpty())
    }

    @Test fun theWheelchairFilterLeavesOutTheTripsWithAClosedLineAndSaysWhenNoneIsLeft() {
        fun leg(access: Int) = TLeg("BUS", stop("a"), stop("b"), 0, 1, 0, false, "1", "", "Co", 0, emptyList(), emptyList(), false, access = access)
        fun trip(vararg a: Int) = TItin(0, 1, 1, 0, a.map { leg(it) })
        val (kept, hidden) = TransitLogic.accessibleOnly(listOf(trip(1), trip(-1), trip(0)))
        assertEquals(2, kept.size)
        assertEquals(1, hidden)
        val none = TransitLogic.accessibleOnly(listOf(trip(-1), trip(1, -1)))
        assertEquals(2, none.first.size)
        assertEquals(-1, none.second)
        assertEquals(0 to 0, TransitLogic.accessibleOnly(emptyList()).let { it.first.size to it.second })
        assertTrue(TransitLogic.accessUnknown(trip(1, 0)))
        assertFalse(TransitLogic.accessUnknown(trip(1)))
    }

    @Test fun theWheelchairFilterAsksForItsProfileAndIsKept() {
        val from = Place("A", 45.0, 9.0)
        val to = Place("B", 45.1, 9.1)
        val url = Transit.planUrl(Transit.DEFAULT, from, to, null, false, TransitFilters(access = 1), 5)
        assertTrue("pedestrianProfile=WHEELCHAIR" in url)
        assertFalse("pedestrianProfile" in Transit.planUrl(Transit.DEFAULT, from, to, null, false, TransitFilters(), 5))
        val f = TransitFilters(1, 5, 2, 1, 1, 1)
        assertEquals(f, TransitFilters.decode(f.encode()))
        // A filter kept by an older version has five numbers: the wheelchair is off.
        assertEquals(0, TransitFilters.decode("1,5,2,1,1").access)
        assertEquals(0, TransitFilters.decode("1,5,2,1,1,7").access)
    }

    @Test fun favoritesAreAStopAsAWholeOrSomeOfItsLinesAndAtMostEight() {
        val s = stop("duomo")
        var l = FavStop.toggleLine(emptyList(), s, "14")
        assertEquals(listOf("14"), l[0].lines)
        assertFalse(l[0].all)
        l = FavStop.toggleStop(l, s)
        assertTrue(l[0].all)
        l = FavStop.toggleLine(l, s, "14")
        assertTrue(l[0].lines.isEmpty())
        l = FavStop.toggleStop(l, s)
        assertTrue(l.isEmpty())
        // The stop as a whole keeps every line; the lines named keep only theirs.
        val rows = runs(run("14", "2026-11-21T00:11:00Z"), run("3", "2026-11-21T00:12:00Z"))
        assertEquals(2, rows.count { FavStop("s", "n", 0.0, 0.0, true, emptyList()).keeps(it) })
        assertEquals(listOf("3"), rows.filter { FavStop("s", "n", 0.0, 0.0, false, listOf("3")).keeps(it) }.map { it.line })
        val many = (1..TransitMore.MAX_FAVS).fold(emptyList<FavStop>()) { acc, i -> FavStop.toggleStop(acc, stop("s$i")) }
        assertEquals(TransitMore.MAX_FAVS, many.size)
        assertTrue(FavStop.toggleStop(many, stop("one more")) === many)
    }

    @Test fun favoritesSurviveTheStoreAndTheDayHasAShareOfVehicleRequests() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertTrue(store.transitFavs.isEmpty())
        store.transitFavs = listOf(FavStop("s1", "Duomo", 45.46, 9.19, false, listOf("14", "3")))
        assertEquals(FavStop("s1", "Duomo", 45.46, 9.19, false, listOf("14", "3")), store.transitFavs[0])
        assertEquals(emptyList<FavStop>(), FavStop.decode("not json"))
        assertFalse(MapsOption.TransitLive.default)
        repeat(TransitMore.LIVE_DAY) { assertTrue(store.useLive(20_000L)) }
        assertFalse(store.useLive(20_000L))
        assertTrue(store.useLive(20_001L))
    }

    private val trips = """[
        {"trips":[{"tripId":"t1","displayName":"14"}],"mode":"TRAM","distance":787091.1875,"departure":"2026-11-21T00:09:00Z","arrival":"2026-11-21T00:11:00Z","scheduledDeparture":"2026-11-21T00:09:00Z","realTime":false,"polyline":"$line"},
        {"trips":[{"tripId":"t1","displayName":"14"}],"mode":"TRAM","departure":"2026-11-21T00:12:00Z","arrival":"2026-11-21T00:13:00Z","realTime":false,"polyline":"$line"},
        {"trips":[{"tripId":"t2","displayName":"ICN 797"}],"mode":"NIGHT_RAIL","departure":"2026-11-20T20:13:00Z","arrival":"2026-11-21T04:51:00Z","realTime":true,"polyline":"$line"},
        {"trips":[{"tripId":"t3","displayName":"M3"}],"mode":"SUBWAY","routeColor":"ffd800","departure":"2026-11-21T00:08:00Z","arrival":"2026-11-21T00:10:00Z","realTime":true,"polyline":"$line"}]"""

    @Test fun theVehiclesAreReadAndTheLongJourneysLeftOut() {
        val segs = Live.parse(trips)!!
        assertEquals(listOf("14", "14", "M3"), segs.map { it.name })
        assertTrue(segs[2].real)
        assertFalse(segs[0].real)
        assertEquals(0xFFFFD800.toInt(), segs[2].color)
        assertNull(Live.parse("{}"))
        assertTrue(Live.parse("[]")!!.isEmpty())
    }

    @Test fun aVehicleIsOnItsLineAtTheShareOfTheTimeGone() {
        val a = Seg("t", "14", 0, listOf(45.0 to 9.0, 45.0 to 9.01), 0L, 100_000L, false)
        val half = Live.positions(listOf(a), 50_000L, 45.0, 9.0).single()
        assertEquals(45.0, half.lat, 1e-9)
        assertEquals(9.005, half.lon, 1e-9)
        assertFalse(half.real)
        assertEquals(9.0, Live.positions(listOf(a), 0L, 45.0, 9.0).single().lon, 1e-9)
        assertTrue(Live.positions(listOf(a), 100_001L, 45.0, 9.0).isEmpty())
        assertTrue(Live.positions(listOf(a), -1L, 45.0, 9.0).isEmpty())
    }

    @Test fun aVehicleStandsAtTheStopBetweenTwoStretchesOfItsTripButNotForever() {
        val a = Seg("t", "14", 0, listOf(45.0 to 9.0, 45.0 to 9.01), 0L, 100_000L, true)
        val b = Seg("t", "14", 0, listOf(45.0 to 9.01, 45.0 to 9.02), 160_000L, 260_000L, true)
        val stands = Live.positions(listOf(b, a), 130_000L, 45.0, 9.0).single()
        assertEquals(9.01, stands.lon, 1e-9)
        val late = Seg("t", "14", 0, listOf(45.0 to 9.01, 45.0 to 9.02), 1_000_000L, 1_100_000L, true)
        assertTrue(Live.positions(listOf(a, late), 500_000L, 45.0, 9.0).isEmpty())
        // Two trips are two vehicles; the nearest to the center come first and the number is limited.
        val far = Seg("u", "3", 0, listOf(46.0 to 10.0, 46.0 to 10.01), 0L, 100_000L, false)
        val two = Live.positions(listOf(far, a), 50_000L, 45.0, 9.0)
        assertEquals(listOf("14", "3"), two.map { it.name })
        assertEquals(1, Live.positions(listOf(far, a), 50_000L, 45.0, 9.0, max = 1).size)
    }

    @Test fun theLayerStartsOffAndTheZoomAndTheRhythmAreThoseOfTheBrief() {
        assertEquals(14, Live.MIN_ZOOM)
        // The brief said twenty seconds; the vehicles jumped, so the places are worked out four times a second (the request is still once a minute).
        assertEquals(250L, Live.TICK_MS)
        assertEquals(60_000L, Live.REQUEST_MS)
    }
}
