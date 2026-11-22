package com.metrowin.launcher

import com.metrowin.launcher.data.SafeHttp
import com.metrowin.launcher.maps.Backoff
import com.metrowin.launcher.maps.DiskCache
import com.metrowin.launcher.maps.Live
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.NetCore
import com.metrowin.launcher.maps.NetRunner
import com.metrowin.launcher.maps.Pauses
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.SingleFlight
import com.metrowin.launcher.maps.NetService
import com.metrowin.launcher.maps.Timeouts
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.Travel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

/**
 * The network layer of the map (MT21 to MT36): tries again with backoff, the pause after "too many", identical requests that are one, the answers kept on the disk, gzip, a hotspot page,
 * the timeouts, the servers, and the parsers on answers recorded from the real servers (src/test/resources/maps, made by tools/maps-check-servers.sh).
 */
class MapsNetTest {
    @get:Rule val tmp = TemporaryFolder()
    private var server: ServerSocket? = null

    @After fun stop() { server?.close() }

    private fun fixture(name: String) = File("src/test/resources/maps/$name.json").readText()

    private fun reply(code: Int, body: String? = null, retryAfterMs: Long = 0, foreign: Boolean = false) = SafeHttp.Reply(code, body, retryAfterMs, foreign)

    // --- the answers of the real servers (MT33)

    @Test fun nominatimAnswersRecordedFromTheServerParse() {
        val places = MapsNet.parsePlaces(fixture("nominatim_search"))!!
        assertTrue(places.isNotEmpty())
        assertTrue(places[0].name.contains("Duomo", true))
        assertTrue(places[0].lat in 45.0..46.0 && places[0].lon in 9.0..10.0)
        val address = MapsNet.parseAddress(fixture("nominatim_reverse"))
        assertNotNull(address)
        assertTrue(address!!.isNotBlank())
    }

    @Test fun osrmAnswerRecordedFromTheServerParsesWithItsSteps() {
        val routes = MapsNet.parseRoutes(fixture("osrm_route"))!!
        assertTrue(routes.isNotEmpty())
        val r = routes[0]
        assertTrue(r.points.size >= 2 && r.meters > 1000 && r.seconds > 60)
        assertTrue("the instructions come with the answer", r.steps.isNotEmpty())
        assertTrue(r.steps.all { it.type.isNotEmpty() })
    }

    @Test fun elevationAnswerRecordedFromTheServerParses() {
        val h = MapsNet.parseElevations(fixture("openmeteo_elevation"))!!
        assertEquals(2, h.size)
        assertTrue(h.all { it in 50.0..300.0 })
    }

    @Test fun motisAnswersRecordedFromTheServerParse() {
        val plan = Transit.parsePlan(fixture("motis_plan"))!!
        assertTrue(plan.itins.isNotEmpty())
        assertTrue(plan.itins[0].legs.isNotEmpty())
        val near = Transit.parseNear(fixture("motis_stoptimes"), 45.4642, 9.1916)!!
        assertTrue(near.isNotEmpty())
        assertTrue(Transit.parseDepartures(fixture("motis_stoptimes"))!!.isNotEmpty())
        // The stretches of the moving vehicles: the ones in the recording are of a minute of that day, they may all be out of the window but the text must be read.
        assertNotNull(Live.parse(fixture("motis_trips")))
    }

    // --- optional fields (MT32)

    @Test fun anOsrmRouteWithoutItsOptionalFieldsIsStillARoute() {
        val root = JSONObject(fixture("osrm_route"))
        root.remove("waypoints")
        val route = root.getJSONArray("routes").getJSONObject(0)
        route.remove("legs")
        route.remove("distance")
        val r = MapsNet.parseRoutes(root.toString())!!.first()
        assertEquals("the length is counted from the line when the server does not say it", com.metrowin.launcher.maps.MapsFiles.lengthOf(r.points), r.meters, 0.001)
        assertTrue(r.meters > 0)
        assertTrue(r.steps.isEmpty())
    }

    @Test fun oneBrokenRouteDoesNotTakeTheOthersWithIt() {
        val root = JSONObject(fixture("osrm_route"))
        root.put("routes", JSONArray().put(JSONObject().put("distance", 5)).put(root.getJSONArray("routes").getJSONObject(0)))
        val list = MapsNet.parseRoutes(root.toString())!!
        assertEquals(1, list.size)
    }

    @Test fun oneBrokenTripOfMotisIsLeftOutAndTheRestStay() {
        val root = JSONObject(fixture("motis_plan"))
        val itins = root.getJSONArray("itineraries")
        val n = itins.length()
        itins.put(JSONObject().put("legs", JSONArray().put(JSONObject().put("mode", "BUS"))))
        assertEquals(n, Transit.parsePlan(root.toString())!!.itins.size)
    }

    @Test fun textThatIsNotJsonIsNotAnAnswer() {
        assertNull(MapsNet.parsePlaces("<html>log in</html>"))
        assertNull(MapsNet.parseRoutes("<html>log in</html>"))
        assertNull(Transit.parsePlan("<html>log in</html>"))
    }

    // --- backoff, Retry-After, the pause (MT21, MT22)

    @Test fun theWaitGrowsWithJitterAndNeverUnderTheRetryAfter() {
        assertEquals(300L, Backoff.delay(1, 0, 0.0))
        assertEquals(900L, Backoff.delay(1, 0, 1.0))
        assertEquals(600L, Backoff.delay(1, 0, 0.5))
        assertEquals(1200L, Backoff.delay(2, 0, 0.5))
        assertEquals("capped", 6000L, Backoff.delay(9, 0, 0.5))
        assertEquals("the server's word wins when it is longer", 4000L, Backoff.delay(1, 4000, 0.5))
    }

    @Test fun retryAfterIsReadAsSecondsOrADate() {
        assertEquals(7000L, SafeHttp.retryAfter("7"))
        assertEquals(0L, SafeHttp.retryAfter(null))
        assertEquals(0L, SafeHttp.retryAfter("soon"))
        assertEquals(SafeHttp.MAX_RETRY_AFTER_MS, SafeHttp.retryAfter("999999"))
        val now = 1_700_000_000_000L
        assertEquals(90_000L, SafeHttp.retryAfter("Tue, 14 Nov 2023 22:14:50 GMT", now))
        assertEquals("a date in the past is no wait", 0L, SafeHttp.retryAfter("Tue, 14 Nov 2023 22:00:00 GMT", now))
    }

    private fun run(vararg replies: SafeHttp.Reply, stop: () -> Boolean = { false }): Triple<NetRunner.Outcome, List<Long>, Int> {
        val queue = ArrayDeque(replies.toList())
        val sleeps = ArrayList<Long>()
        var sent = 0
        val outcome = NetRunner({ sent++; queue.removeFirst() }, { sleeps.add(it); true }, { 0.5 }, stop).run()
        return Triple(outcome, sleeps, sent)
    }

    @Test fun aBusyServerIsAskedAgainAfterTheWaitItGave() {
        val (outcome, sleeps, sent) = run(reply(503, retryAfterMs = 2000), reply(200, "{}"))
        assertEquals(200, outcome.reply.code)
        assertEquals(2, sent)
        assertEquals(listOf(2000L), sleeps)
        assertEquals(0L, outcome.pauseMs)
    }

    @Test fun aServerThatAsksForALongWaitIsLeftAloneInsteadOfWaitedFor() {
        val (outcome, sleeps, sent) = run(reply(429, retryAfterMs = 120_000))
        assertEquals(1, sent)
        assertTrue(sleeps.isEmpty())
        assertEquals(120_000L, outcome.pauseMs)
    }

    @Test fun tooManyRequestsWithNoWordMeansAPauseNotAHammer() {
        val (outcome, _, sent) = run(reply(429))
        assertEquals(1, sent)
        assertEquals(Backoff.DEFAULT_PAUSE_MS, outcome.pauseMs)
    }

    @Test fun noConnectionIsTriedThreeTimesThenGivenUp() {
        val (outcome, sleeps, sent) = run(reply(0), reply(0), reply(0), reply(200, "late"))
        assertEquals(Backoff.ATTEMPTS, sent)
        assertEquals(0, outcome.reply.code)
        assertEquals(2, sleeps.size)
        assertEquals(0L, outcome.pauseMs)
    }

    @Test fun aRefusalIsNotTriedAgain() {
        listOf(400, 403, 404).forEach { code ->
            val (outcome, sleeps, sent) = run(reply(code))
            assertEquals(1, sent); assertTrue(sleeps.isEmpty()); assertEquals(code, outcome.reply.code)
        }
        assertEquals("a redirect to another host is a hotspot, not a hiccup", 1, run(reply(0, foreign = true)).third)
    }

    @Test fun aCalledOffRequestStopsTrying() {
        assertEquals(1, run(reply(0), reply(200, "x"), stop = { true }).third)
    }

    @Test fun aWaitThatWasCalledOffEndsTheRun() {
        val outcome = NetRunner({ reply(503) }, { false }, { 0.5 }).run()
        assertEquals(0, outcome.reply.code)
    }

    @Test fun aServiceThatAskedForAPauseIsLeftAloneUntilItEnds() {
        var now = 1_000L
        val pauses = Pauses { now }
        assertEquals(0L, pauses.left(NetService.Search))
        pauses.set(NetService.Search, 5_000)
        assertEquals(5_000L, pauses.left(NetService.Search))
        assertEquals("another service is not held", 0L, pauses.left(NetService.Route))
        now += 5_001
        assertEquals(0L, pauses.left(NetService.Search))
    }

    // --- single flight, called off (MT23, MT24)

    @Test fun twoIdenticalRequestsAtTheSameTimeAreOne() {
        val flights = SingleFlight()
        val calls = AtomicInteger()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val results = ArrayList<String?>()
        val first = Thread { val r = flights.run("k") { calls.incrementAndGet(); started.countDown(); release.await(); "answer" }; synchronized(results) { results.add(r) } }
        first.start()
        assertTrue(started.await(2, TimeUnit.SECONDS))
        val second = Thread { val r = flights.run("k") { calls.incrementAndGet(); "other" }; synchronized(results) { results.add(r) } }
        second.start()
        Thread.sleep(100)
        release.countDown()
        first.join(2000); second.join(2000)
        assertEquals(1, calls.get())
        assertEquals(listOf("answer", "answer"), results)
    }

    @Test fun aCallThatGaveNothingDoesNotLeaveTheOthersWithNothing() {
        val flights = SingleFlight()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = Thread { flights.run<String>("k") { started.countDown(); release.await(); null } }
        first.start()
        assertTrue(started.await(2, TimeUnit.SECONDS))
        var got: String? = null
        val second = Thread { got = flights.run("k") { "mine" } }
        second.start()
        Thread.sleep(100)
        release.countDown()
        second.join(2000)
        assertEquals("mine", got)
    }

    @Test fun differentRequestsDoNotWaitForEachOther() {
        val flights = SingleFlight()
        assertEquals("a", flights.run("a") { "a" })
        assertEquals("b", flights.run("b") { "b" })
    }

    // --- the real thing against a server on this machine: gzip, 503, HTML, called off (MT21, MT26, MT31)

    private class Req(val headers: Map<String, String>)

    private class Resp(val code: Int, val headers: Map<String, String> = emptyMap(), val body: ByteArray = ByteArray(0))

    /** A server of a few lines on this machine: it reads the request headers, asks [handler], writes what it says and closes. */
    private fun serve(handler: (Req) -> Resp): String {
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        server = ss
        Thread {
            while (!ss.isClosed) {
                val c = try { ss.accept() } catch (_: Exception) { break }
                Thread { answer(c, handler) }.also { it.isDaemon = true }.start()
            }
        }.also { it.isDaemon = true }.start()
        return "http://127.0.0.1:${ss.localPort}"
    }

    private fun answer(c: Socket, handler: (Req) -> Resp) = runCatching {
        c.use {
            val reader = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            reader.readLine()
            val headers = HashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
            }
            val r = handler(Req(headers))
            val head = "HTTP/1.1 ${r.code} X\r\n" + r.headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "Content-Length: ${r.body.size}\r\nConnection: close\r\n\r\n"
            c.getOutputStream().apply { write(head.toByteArray(Charsets.ISO_8859_1)); write(r.body); flush() }
        }
    }

    private fun gz(text: String) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()

    @Test fun theRequestAsksForGzipAndReadsTheUnpackedAnswer() {
        var asked: String? = null
        val base = serve { x -> asked = x.headers["accept-encoding"]; Resp(200, mapOf("Content-Encoding" to "gzip", "Content-Type" to "application/json"), gz("""{"ok":true}""")) }
        val r = SafeHttp.fetch("$base/a", setOf("127.0.0.1"), localHttp = true)
        assertEquals("gzip", asked)
        assertEquals("""{"ok":true}""", r.body)
    }

    @Test fun anUnpackedAnswerOverTheLimitIsRefusedEvenWhenThePackedOneIsSmall() {
        val base = serve { Resp(200, mapOf("Content-Encoding" to "gzip"), gz("x".repeat(100_000))) }
        assertNull(SafeHttp.fetch("$base/a", setOf("127.0.0.1"), maxBytes = 10_000, localHttp = true).body)
    }

    @Test fun plainHttpIsRefusedEverywhereButOnThePhoneItself() {
        val base = serve { Resp(200, body = "{}".toByteArray()) }
        assertEquals("a server on this machine is allowed when asked for", 200, SafeHttp.fetch("$base/a", setOf("127.0.0.1"), localHttp = true).code)
        assertEquals("not without the ask", 0, SafeHttp.fetch("$base/a", setOf("127.0.0.1")).code)
        assertEquals("never another host", 0, SafeHttp.fetch("http://example.org/a", setOf("example.org"), localHttp = true).code)
    }

    @Test fun theStatusAndTheWaitOfABusyServerComeBack() {
        val base = serve { Resp(503, mapOf("Retry-After" to "7")) }
        val r = SafeHttp.fetch("$base/a", setOf("127.0.0.1"), localHttp = true)
        assertEquals(503, r.code)
        assertEquals(7000L, r.retryAfterMs)
        assertNull(r.body)
    }

    @Test fun aRedirectToAnotherHostIsTheSignOfAHotspot() {
        val base = serve { Resp(302, mapOf("Location" to "http://login.example.org/")) }
        val r = SafeHttp.fetch("$base/a", setOf("127.0.0.1"), localHttp = true)
        assertTrue(r.foreign)
        assertTrue(NetCore.portal(r))
    }

    @Test fun aHtmlPageInPlaceOfTheJsonIsAHotspot() {
        assertTrue(NetCore.portal(SafeHttp.Reply(200, "<html><body>Welcome</body></html>", type = "text/html")))
        assertTrue(NetCore.portal(SafeHttp.Reply(200, "  <!doctype html>", type = "application/json")))
        assertFalse(NetCore.portal(SafeHttp.Reply(200, """{"a":1}""", type = "application/json")))
        assertFalse(NetCore.portal(SafeHttp.Reply(503, null)))
    }

    @Test fun aRequestThatIsCalledOffClosesItsConnection() {
        val arrived = CountDownLatch(1)
        val base = serve { arrived.countDown(); Thread.sleep(3000); Resp(200, body = "{}".toByteArray()) }
        val token = SafeHttp.Cancel()
        var code = -1
        val started = System.currentTimeMillis()
        val t = Thread { code = SafeHttp.fetch("$base/slow", setOf("127.0.0.1"), timeoutMs = 20_000, localHttp = true, cancel = token).code }
        t.start()
        assertTrue(arrived.await(2, TimeUnit.SECONDS))
        token.cancel()
        t.join(2500)
        assertFalse("the call ended", t.isAlive)
        assertEquals(0, code)
        assertTrue("and long before the server answered or the timeout", System.currentTimeMillis() - started < 2800)
    }

    // --- the answers kept on the disk (MT25)

    @Test fun aKeptAnswerExpiresAndTheFolderHasALimit() {
        var now = 1_000_000L
        val cache = DiskCache(tmp.newFolder(), 1000, { now })
        cache.put("a", "hello")
        assertEquals("hello", cache.get("a", 10_000))
        assertNull(cache.get("b", 10_000))
        now += 20_000
        assertNull("older than the time it may be kept", cache.get("a", 10_000))
        assertEquals("and gone from the disk", 0L, cache.bytes())
        // the limit: the oldest go first
        val small = DiskCache(tmp.newFolder(), 1000, { now })
        listOf("1", "2", "3", "4", "5").forEach { k -> now += 1000; small.put(k, k.repeat(240)) }
        assertTrue(small.bytes() <= 1000)
        assertNull("the oldest went", small.get("1", Long.MAX_VALUE))
        assertNotNull("the newest stays", small.get("5", Long.MAX_VALUE))
    }

    @Test fun theNameOfAKeptFileDoesNotTellWhatWasAsked() {
        val dir = tmp.newFolder()
        DiskCache(dir, 10_000).put("https://nominatim.example/search?q=my+secret+place", "x")
        val name = dir.listFiles()!!.single().name
        assertTrue(name.matches(Regex("[0-9a-f]{40}")))
    }

    // --- the servers (MT35, MT36) and the timeouts (MT28)

    @Test fun aPlainHttpAddressIsAcceptedOnlyOnThePhoneItself() {
        assertEquals("http://localhost:5000", MapsServers.clean("http://localhost:5000/"))
        assertEquals("http://127.0.0.1:5000", MapsServers.clean("http://127.0.0.1:5000"))
        assertEquals("", MapsServers.clean("http://192.168.1.10:5000"))
        assertEquals("", MapsServers.clean("http://osrm.example.org"))
        assertEquals("https://osrm.example.org", MapsServers.clean("https://osrm.example.org/"))
        assertEquals("", MapsServers.clean("http://localhost.example.org"))
        assertEquals("", MapsServers.clean("http://user@localhost"))
    }

    @Test fun aSecondRoutingServerHasItsOwnAddress() {
        val a = Place("a", 45.0, 9.0)
        val b = Place("b", 45.1, 9.1)
        val servers = MapsServers(route = "https://first.example", route2 = "https://second.example")
        assertEquals("second.example", servers.route2Host)
        assertTrue(MapsNet.routeUrl(Travel.Car, listOf(a, b), "", servers, "driving").startsWith("https://first.example/route/v1/driving/"))
        assertTrue(MapsNet.routeUrl(Travel.Car, listOf(a, b), "", servers, "driving", servers.route2).startsWith("https://second.example/route/v1/driving/"))
        assertEquals("", MapsServers().route2)
    }

    @Test fun theTimeoutFollowsTheNetwork() {
        assertEquals(8_000, Timeouts.adaptive(wifi = true, downKbps = 50_000))
        assertEquals(8_000, Timeouts.adaptive(wifi = true, downKbps = 0))
        assertEquals(12_000, Timeouts.adaptive(wifi = false, downKbps = 20_000))
        assertEquals(20_000, Timeouts.adaptive(wifi = false, downKbps = 400))
        assertEquals(20_000, Timeouts.adaptive(wifi = true, downKbps = 1500))
    }
}
