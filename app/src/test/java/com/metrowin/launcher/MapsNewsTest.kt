package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NAlert
import com.metrowin.launcher.maps.NRow
import com.metrowin.launcher.maps.News
import com.metrowin.launcher.maps.NewsItem
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Transit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/** The news of the lines of a city (function 24): the alerts, the runs cancelled and the heavy delays read from the answers of Transitous. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsNewsTest {
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()
    private val now = at("2026-11-21T12:00:00Z")

    // A departure as the real service gives it (the texts are those of an answer for Paris and one for Rome, shortened).
    private fun run(
        line: String, agency: String = "RATP", stop: String = "chatelet", stopId: String = "s1", mode: String = "SUBWAY", real: Boolean = false, delay: Int = 0, cancelled: Boolean = false,
        alerts: String = "", trip: String = "t$line$stopId", importance: Double = 0.001,
    ): String {
        val sched = at("2026-11-21T12:10:00Z")
        val live = sched + delay * 60_000L
        return """{"mode":"$mode","realTime":$real,"headsign":"porte d'orleans","agencyName":"$agency","agencyUrl":"https://www.$agency.example/","routeShortName":"$line","tripId":"$trip","routeColor":"",
            "cancelled":false,"tripCancelled":false,"place":{"name":"$stop","stopId":"$stopId","importance":$importance,"lat":48.85,"lon":2.35,"departure":"${Instant.ofEpochMilli(live)}",
            "scheduledDeparture":"${Instant.ofEpochMilli(sched)}","cancelled":$cancelled$alerts}}"""
    }

    private fun alert(header: String, text: String, effect: String = "NO_SERVICE", comm: String = """[{"start":"2026-11-21T11:00:00Z","end":"2026-11-22T03:30:00Z"}]""", impact: String = comm, url: String = "") =
        ""","alerts":[{"communicationPeriod":$comm,"impactPeriod":$impact,"cause":"TECHNICAL_PROBLEM","effect":"$effect","headerText":"$header","descriptionText":"$text"${if (url.isEmpty()) "" else ""","url":"$url""""}}]"""

    private fun rows(vararg r: String): List<NRow> { val j = """{"stopTimes":[${r.joinToString(",")}]}"""; return News.parse(j) ?: error(j) }

    @Test fun theAlertsOfAStopAreReadWithTheirHtmlTakenOut() {
        val r = rows(run("11", alerts = alert("Métro 11 : trafic interrompu", "<p>Le samedi 21 novembre,<br/>le trafic est interrompu &amp; dévié.</p><p>Merci.</p>", url = "https://ratp.example/11")))[0]
        assertEquals(1, r.alerts.size)
        val a = r.alerts[0]
        assertEquals("Métro 11 : trafic interrompu", a.header)
        assertEquals("Le samedi 21 novembre,\nle trafic est interrompu & dévié.\nMerci.", a.text)
        assertEquals("https://ratp.example/11", a.url)
        assertEquals("NO_SERVICE", a.effect)
        assertEquals(1, a.comm.size)
        assertEquals("RATP", r.agency)
        assertEquals("https://www.RATP.example/", r.agencyUrl)
        assertNull(News.parse("not json"))
        assertEquals(0, rows(run("11"))[0].alerts.size)
    }

    @Test fun plainTextHandlesEntitiesAndLimits() {
        assertEquals("a b", News.plain("<b>a</b>&nbsp;b"))
        assertEquals("é", News.plain("&#233;"))
        assertEquals("a b", News.plain("a\u00A0\u00A0 b"))
        assertEquals("x\ny", News.plain("x<br>y"))
        assertTrue(News.plain("z".repeat(2000)).length <= 700)
    }

    @Test fun anAlertIsInForceWhileItsPeriodsHold() {
        fun a(comm: List<Pair<Long, Long>>, impact: List<Pair<Long, Long>>) = NAlert("h", "t", "", "", comm, impact)
        val h = 3_600_000L
        assertTrue(News.inForce(a(emptyList(), emptyList()), now))
        assertTrue(News.inForce(a(listOf(now - h to now + h), listOf(now - h to 0L)), now))
        assertFalse(News.inForce(a(listOf(now - 2 * h to now - h), emptyList()), now))
        assertFalse(News.inForce(a(listOf(now + h to now + 2 * h), emptyList()), now))
        assertFalse(News.inForce(a(emptyList(), listOf(now - 3 * h to now - h)), now))
        assertTrue(News.inForce(a(emptyList(), listOf(now + h to now + 2 * h)), now))
        assertEquals(now - h, News.since(a(emptyList(), listOf(now - h to now + h)), now))
        assertEquals(now + h, News.since(a(emptyList(), listOf(now + h to now + 2 * h)), now))
        assertEquals(0L, News.since(a(emptyList(), emptyList()), now))
    }

    @Test fun anAlertIsOneNoticeWithTheLinesOfTheStopsThatCarryIt() {
        val same = alert("Bus 38 : arrêts non desservis", "Travaux")
        val d = News.build(
            rows(run("N12", "Seine", mode = "BUS", alerts = same), run("N13", "Seine", mode = "BUS", alerts = same), run("38", "RATP", mode = "BUS", alerts = same), run("N12", "Seine", mode = "BUS", stopId = "s2", trip = "other")),
            now,
        )
        assertEquals(1, d.items.size)
        assertEquals(1, d.alerts)
        val item = d.items[0]
        assertEquals(NewsItem.ALERT, item.kind)
        // The title names line 38: the notice is that line's, not N12's and N13's.
        assertEquals(listOf("38"), item.lines)
        assertEquals(at("2026-11-21T11:00:00Z"), item.from)
        assertEquals("Travaux", item.text)
        assertEquals("https://www.RATP.example/", item.agencyUrl)
    }

    @Test fun aTitleThatNamesNoLineKeepsTheLinesOfTheStop() {
        val d = News.build(rows(run("A", alerts = alert("Piazza Venezia: modifica percorso", "x")), run("B", alerts = alert("Piazza Venezia: modifica percorso", "x"))), now)
        assertEquals(listOf("A", "B"), d.items.single().lines)
        assertTrue(News.names("Bus 38 : Travaux", "38"))
        assertFalse(News.names("Bus 138 : Travaux", "38"))
        assertFalse(News.names("Bus 38 : Travaux", ""))
        assertTrue(News.names("Métro 11 : x", "11"))
    }

    @Test fun anAlertThatIsOverIsLeftOut() {
        val old = alert("Ancien", "fini", comm = """[{"start":"2026-11-01T00:00:00Z","end":"2026-11-02T00:00:00Z"}]""")
        val d = News.build(rows(run("1", alerts = old)), now)
        assertTrue(d.items.isEmpty())
        assertEquals(1, d.lines.size)
    }

    @Test fun cancelledRunsAreOneNoticePerLine() {
        val d = News.build(rows(run("3", mode = "TRAM", cancelled = true, trip = "a"), run("3", mode = "TRAM", cancelled = true, trip = "b", stopId = "s2"), run("14", mode = "TRAM")), now)
        val c = d.items.single()
        assertEquals(NewsItem.CANCELLED, c.kind)
        assertEquals(listOf("3"), c.lines)
        assertEquals(2, c.count)
        val lines = d.lines.associateBy { it.name }
        assertEquals(3, lines.getValue("3").state)
        assertEquals(0, lines.getValue("14").state)
    }

    @Test fun onlyHeavyLiveDelaysAreNews() {
        val d = News.build(rows(run("1", real = true, delay = 14, trip = "a"), run("1", real = true, delay = 12, trip = "b", stopId = "s2"), run("2", real = true, delay = 6), run("4", real = false, delay = 30)), now)
        val delayed = d.items.single()
        assertEquals(NewsItem.DELAYED, delayed.kind)
        assertEquals(14, delayed.minutes)
        assertEquals(2, delayed.count)
        val lines = d.lines.associateBy { it.name }
        assertEquals(1, lines.getValue("2").state)
        assertTrue(lines.getValue("2").live)
        // Without live times a delay is not known: the feed's numbers are the timetable's.
        assertEquals(0, lines.getValue("4").state)
        assertFalse(lines.getValue("4").live)
    }

    @Test fun noticesAreInOrderOfWeightAndCounted() {
        val d = News.build(
            rows(
                run("11", alerts = alert("Ligne 11 interrompue", "x", effect = "NO_SERVICE")), run("5", alerts = alert("Ligne 5 modifiée", "y", effect = "MODIFIED_SERVICE")),
                run("3", mode = "TRAM", cancelled = true, trip = "c"), run("9", real = true, delay = 11, trip = "d"),
            ),
            now,
        )
        assertEquals(listOf(NewsItem.ALERT, NewsItem.CANCELLED, NewsItem.DELAYED, NewsItem.ALERT), d.items.map { it.kind })
        assertEquals("Ligne 11 interrompue", d.items[0].title)
        assertEquals(2, d.alerts)
        assertEquals(4, d.items.size)
        assertEquals(4, d.runs)
        // The alert counts on the line it names.
        assertEquals(1, d.lines.first { it.name == "11" }.alerts)
        assertEquals(2, d.lines.first { it.name == "11" }.state)
    }

    @Test fun noAlertsIsSaidNotMadeUp() {
        val d = News.build(rows(run("A"), run("B", "ATAC", stopId = "s2")), now)
        assertTrue(d.items.isEmpty())
        assertEquals(0, d.alerts)
        assertEquals(listOf("RATP", "ATAC"), d.agencies.map { it.name }.sortedByDescending { it == "RATP" })
        assertEquals("https://www.RATP.example/", d.agencies.first { it.name == "RATP" }.url)
    }

    @Test fun theLinesAreByVehicleThenByBusiness() {
        val d = News.build(rows(run("N1", mode = "BUS"), run("8", mode = "TRAM", stopId = "a"), run("1", mode = "SUBWAY", stopId = "b"), run("22", mode = "BUS", stopId = "c"), run("22", mode = "BUS", stopId = "d", trip = "z")), now)
        assertEquals(listOf("1", "8", "22", "N1"), d.lines.map { it.name })
    }

    @Test fun theSameDepartureTwiceCountsOnce() {
        val r = run("3", mode = "TRAM", cancelled = true, trip = "same")
        val d = News.build(rows(r, r), now)
        assertEquals(1, d.items.single().count)
        assertEquals(1, d.runs)
    }

    @Test fun theBusiestStopsAreAskedForToo() {
        val list = rows(run("a", stopId = "low", importance = 0.0001), run("b", stopId = "high", importance = 0.5), run("c", stopId = "mid", importance = 0.01), run("d", stopId = "high", importance = 0.5, trip = "x"))
        assertEquals(listOf("high", "mid"), News.hubs(list))
        val url = News.url("https://api.transitous.org", 45.4642, 9.19)
        assertTrue(url, url.startsWith("https://api.transitous.org/api/v5/stoptimes?center=45.46420,9.19000&radius=1000&n=100"))
        assertTrue(News.hubUrl("https://api.transitous.org", "it-ATM_1").contains("stopId=it-ATM_1"))
    }

    @Test fun onlyNewAlertsAndCancellationsAreTold() {
        val d = News.build(rows(run("11", alerts = alert("A", "a")), run("3", mode = "TRAM", cancelled = true, trip = "c"), run("9", real = true, delay = 20, trip = "d")), now)
        val seen = setOf(d.items.first { it.kind == NewsItem.ALERT }.key)
        val fresh = News.fresh(d, seen)
        assertEquals(listOf(NewsItem.CANCELLED), fresh.map { it.kind })
        assertTrue(News.fresh(d, d.items.map { it.key }.toSet()).isEmpty())
    }

    @Test fun theDayCapAndTheMemoryOfWhatWasSeenAreKept() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertFalse(MapsOption.NewsNotice.default)
        assertTrue(MapsOption.StartSearch.default)
        repeat(News.DAY) { assertTrue(store.useNews(30_000L)) }
        assertFalse(store.useNews(30_000L))
        assertTrue(store.useNews(30_001L))
        assertEquals(emptySet<String>(), store.newsSeen)
        store.markNewsSeen(listOf("a1", "a2"))
        store.markNewsSeen(listOf("a3", "a1"))
        assertEquals(setOf("a1", "a2", "a3"), store.newsSeen)
        store.newsNoteDay = 7L
        assertEquals(7L, store.newsNoteDay)
    }

    @Test fun theCityIsKeptInTheMapsStoreNotInTheLauncherSettings() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertNull(store.special("city"))
        store.setSpecial("city", Place("Milano", 45.4642, 9.19, "Lombardia, Italia"))
        val c = store.special("city")
        assertNotNull(c)
        assertEquals("Milano", c!!.name)
        assertEquals(45.4642, c.lat, 1e-6)
        store.setSpecial("city", null)
        assertNull(store.special("city"))
    }

    @Test fun everyRequestIsOneOfTheKnownAddresses() {
        // The same address twice is the same answer in the cache of five minutes: asking again costs nothing.
        val a = News.url("https://api.transitous.org", 45.46, 9.19)
        assertEquals(a, News.url("https://api.transitous.org", 45.46, 9.19))
        assertFalse(Transit.cached(a))
    }
}
