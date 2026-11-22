package com.metrowin.launcher

import android.app.AlarmManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.ListShare
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsHealth
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsGroup
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.MapsTracks
import com.metrowin.launcher.maps.NavCrash
import com.metrowin.launcher.maps.NetEntry
import com.metrowin.launcher.maps.NetService
import com.metrowin.launcher.maps.Names
import com.metrowin.launcher.maps.PlaceFormat
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.SafeClock
import com.metrowin.launcher.maps.TDeparture
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.TransitAlarm
import com.metrowin.launcher.maps.TransitAlarmReceiver
import com.metrowin.launcher.maps.TransitLogic
import com.metrowin.launcher.maps.AlarmBook
import com.metrowin.launcher.maps.secureNeeded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Random

/**
 * MT73 to MT88 and MT99: time at a stop, alarms, daily caps, the log of requests, privacy of positions and logs, the links and files that come in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val rome = ZoneId.of("Europe/Rome")
    private fun fixture(name: String) = File("src/test/resources/maps/$name.json").readText()
    private fun utc(text: String) = Instant.parse(text).toEpochMilli()

    // --- MT73, MT76: the time at a stop

    @Test fun theFeedGivesTheZoneOfEachStop() {
        val plan = Transit.parsePlan(fixture("motis_plan"))!!
        assertEquals("Europe/Rome", plan.itins.first().legs.first().from.tz)
        val dep = Transit.parseDepartures(fixture("motis_stoptimes"))!!
        assertEquals("Europe/Rome", dep.first().tz)
    }

    @Test fun aStopInTheClockOfThePhoneNeedsNoZoneName() {
        val now = utc("2026-11-21T12:00:00Z")
        assertEquals(0 to "", TransitLogic.mark(utc("2026-11-21T13:00:00Z"), now, "Europe/Rome", rome))
        assertEquals(0 to "", TransitLogic.mark(utc("2026-11-21T13:00:00Z"), now, "", rome))
    }

    @Test fun aStopInAnotherZoneSaysWhichClockItIs() {
        val now = utc("2026-11-21T12:00:00Z")
        assertEquals("GMT", TransitLogic.mark(utc("2026-11-21T13:00:00Z"), now, "Europe/London", rome).second)
        assertEquals("EST", TransitLogic.mark(utc("2026-11-21T13:00:00Z"), now, "America/New_York", rome).second)
        // In summer it is the summer name.
        assertEquals("BST", TransitLogic.mark(utc("2026-07-21T13:00:00Z"), utc("2026-07-21T12:00:00Z"), "Europe/London", rome).second)
        // A zone the phone does not know is the phone's own.
        assertEquals(0 to "", TransitLogic.mark(utc("2026-11-21T13:00:00Z"), now, "Not/AZone", rome))
    }

    @Test fun aRunAfterMidnightIsMarkedWithTheDay() {
        // 23:30 in Rome (22:30Z); a run at 00:20 the next day is "+1", one at 23:50 the same day is not.
        val now = utc("2026-11-21T22:30:00Z")
        assertEquals(1, TransitLogic.mark(utc("2026-11-21T23:20:00Z"), now, "Europe/Rome", rome).first)
        assertEquals(0, TransitLogic.mark(utc("2026-11-21T22:50:00Z"), now, "Europe/Rome", rome).first)
        // The day is the day at the stop, not at the phone: for New York it is still the 21st.
        assertEquals(0, TransitLogic.mark(utc("2026-11-21T23:20:00Z"), now, "America/New_York", rome).first)
    }

    // --- MT74: summer time

    @Test fun theMomentPickedIsRightOnTheDaysTheClockChanges() {
        // The night the clocks go forward (2026-03-29, 02:00 to 03:00 in Rome): 02:30 does not exist and comes out as the 03:30 of summer time.
        val before = ZonedDateTime.of(2026, 3, 28, 23, 0, 0, 0, rome).toInstant().toEpochMilli()
        assertEquals(utc("2026-03-29T01:30:00Z"), TransitLogic.pickTime(before, 2, 30, rome))
        // The night they go back (2026-10-25, 03:00 to 02:00): 02:30 is there twice, the first one is taken.
        val back = ZonedDateTime.of(2026, 10, 24, 23, 0, 0, 0, rome).toInstant().toEpochMilli()
        assertEquals(utc("2026-10-25T00:30:00Z"), TransitLogic.pickTime(back, 2, 30, rome))
        // A time already gone today is tomorrow's, a day later in the clock of the place (not 24 hours later).
        val day = ZonedDateTime.of(2026, 3, 28, 12, 0, 0, 0, rome).toInstant().toEpochMilli()
        assertEquals(utc("2026-03-29T07:00:00Z"), TransitLogic.pickTime(day, 9, 0, rome).also { assertTrue(it > day) })
    }

    @Test fun theEndOfTheServiceDayIsFourInTheMorningAtTheStop() {
        val night = ZonedDateTime.of(2026, 10, 24, 23, 30, 0, 0, rome).toInstant().toEpochMilli()
        // 04:00 of 2026-10-25 is after the clocks went back: one hour of winter, +01:00, so 03:00Z.
        assertEquals(utc("2026-10-25T03:00:00Z"), TransitLogic.serviceEnd(night, rome))
        val early = ZonedDateTime.of(2026, 10, 25, 1, 0, 0, 0, rome).toInstant().toEpochMilli()
        assertEquals(utc("2026-10-25T03:00:00Z"), TransitLogic.serviceEnd(early, rome))
        // The zone of the stop, not the phone's: in New York 04:00 on that day is 08:00Z.
        assertEquals(utc("2026-10-25T08:00:00Z"), TransitLogic.serviceEnd(utc("2026-10-25T05:00:00Z"), ZoneId.of("America/New_York")).let { it })
    }

    // --- MT75: lines with the same name of different companies

    private fun dep(line: String, agency: String, at: Long) = TDeparture(line, "Capolinea", "BUS", 0xFF0050EF.toInt(), at, at, false, false, agency)

    @Test fun twoCompaniesWithTheSameLineNameAreTwoLines() {
        val rows = listOf(dep("1", "Atac", 100), dep("1", "Roma Tpl", 200), dep("1", "Atac", 300), dep("85", "Atac", 400))
        assertEquals("one last run for each line of each company", 3, TransitLogic.lastByLine(rows).size)
        assertEquals(listOf("1 · Atac", "1 · Roma Tpl", "85"), TransitLogic.named(linkedMapOf(("1" to "Atac") to 1, ("1" to "Roma Tpl") to 2, ("85" to "Atac") to 3)).map { it.first })
        assertEquals("a name of one company stays as it is", listOf("1"), TransitLogic.named(linkedMapOf(("1" to "Atac") to 1)).map { it.first })
    }

    // --- MT77: the page "later" asked in advance

    @Test fun thePageAskedInAdvanceIsTheAddressThePressOfLaterAsks() {
        val a = Place("A", 45.0, 9.0)
        val b = Place("B", 45.1, 9.1)
        val f = com.metrowin.launcher.maps.TransitFilters()
        val ahead = Transit.planUrl(Transit.DEFAULT, a, b, 1_700_000_000_000L, false, f, 5, "LATER|abc")
        val press = Transit.planUrl(Transit.DEFAULT, a, b, 1_700_000_000_000L, false, f, 5, "LATER|abc")
        assertEquals("the answer kept for the one is the answer of the other", ahead, press)
        assertTrue(ahead.contains("pageCursor="))
    }

    // --- MT78: alarms after a reboot

    private fun alarmManager() = context.getSystemService(AlarmManager::class.java)

    @Test fun anAlarmIsWrittenDownAndSetAgainAfterAReboot() {
        val now = System.currentTimeMillis()
        shadowOf(alarmManager()).scheduledAlarms.clear()
        AlarmBook.save(context, emptyList())
        assertTrue(TransitAlarm.set(context, "k1", now + 3_600_000L, "Leave", "Bus 85"))
        assertTrue(TransitAlarm.set(context, "k2", now + 7_200_000L, "Arrive", "Bus 3"))
        assertEquals(listOf("k1", "k2"), AlarmBook.all(context).map { it.key }.sorted())
        // The reboot: Android forgets the alarms; one of them has gone by when the phone is back.
        shadowOf(alarmManager()).scheduledAlarms.clear()
        AlarmBook.put(context, "k0", now - 1_000L, "Gone", "Old")
        TransitAlarmReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals("the two to come are set again", 2, shadowOf(alarmManager()).scheduledAlarms.size)
        assertEquals("the one gone is forgotten", listOf("k1", "k2"), AlarmBook.all(context).map { it.key }.sorted())
        TransitAlarm.cancel(context, "k1")
        assertEquals(listOf("k2"), AlarmBook.all(context).map { it.key })
        TransitAlarm.fire(context, "k2", "Arrive", "Bus 3")
        assertTrue("an alarm that rang is not kept", AlarmBook.all(context).isEmpty())
    }

    @Test fun aMomentGoneIsNotSet() {
        assertFalse(TransitAlarm.set(context, "late", System.currentTimeMillis() - 10, "t", "x"))
        assertTrue(AlarmBook.all(context).none { it.key == "late" })
    }

    // --- MT79: caps of the day

    @Test fun theDayOfTheCapsIsNotMovedByTheDateOnThePhone() {
        val prefs = context.getSharedPreferences("clock_test", 0).also { it.edit().clear().commit() }
        val day = 86_400_000L
        var wall = 20_000 * day + 10 * 3_600_000L
        var up = 1_000_000L
        var boots = 7
        val clock = SafeClock(prefs, { wall }, { up }, { boots })
        assertEquals(20_000L, clock.day())
        // Fifteen hours go by: the next day.
        wall += 15 * 3_600_000L; up += 15 * 3_600_000L
        assertEquals(20_001L, clock.day())
        // The date is moved ten days on, the phone counted a minute: not believed.
        wall += 10 * day; up += 60_000L
        assertEquals(20_001L, clock.day())
        // The date is moved a month back: not believed either.
        wall -= 40 * day; up += 60_000L
        assertEquals(20_001L, clock.day())
        // A reboot (the count restarts) with the date a day back: the day does not go back.
        boots++; up = 5_000L; wall = 20_000 * day + 2 * 3_600_000L
        assertEquals(20_001L, clock.day())
        // A reboot with a date far back (a clock that was wrong and set right) is believed.
        boots++; up = 90_000L; wall = 19_000 * day
        assertEquals(19_000L, clock.day())
    }

    @Test fun theCountsOfTheDayRestartOnANewDayOnly() {
        val store = MapsStore(context)
        store.resetRequestCounts()
        store.countRequest(NetService.Transit, 500)
        store.countRequest(NetService.Transit, 500)
        assertEquals(2, store.requestCounts(500).first { it.first == NetService.Transit }.second)
        assertEquals(0, store.requestCounts(501).first { it.first == NetService.Transit }.second)
    }

    // --- MT80, MT97, MT98, MT81: the log of requests and the report

    @Test fun theLogKeepsNoAddressAndNoCoordinate() {
        assertEquals("/api/v5/plan", MapsHealth.endpoint("https://api.transitous.org/api/v5/plan?fromPlace=45.4642,9.1916&toPlace=45.48,9.2"))
        assertEquals("/routed-car/route/v1/driving/…", MapsHealth.endpoint("https://routing.openstreetmap.de/routed-car/route/v1/driving/9.19,45.46;9.20,45.47?overview=full"))
        assertEquals("/search", MapsHealth.endpoint("https://nominatim.openstreetmap.org/search?q=Via+Roma+12&format=jsonv2"))
        assertEquals("/v1/elevation", MapsHealth.endpoint("https://api.open-meteo.com/v1/elevation?latitude=45.4642&longitude=9.1916"))
        assertEquals("/", MapsHealth.endpoint("https://example.org"))
    }

    @Test fun theLogIsKeptInOrderLimitedAndCleared() {
        MapsHealth.setup(context, false)
        MapsHealth.clear()
        repeat(MapsHealth.MAX + 25) { MapsHealth.record(NetService.Transit, "https://api.transitous.org/api/v5/plan?x=$it", if (it % 10 == 0) 503 else 200, 100L + it, 1000, at = it.toLong()) }
        val all = MapsHealth.entries()
        assertEquals(MapsHealth.MAX, all.size)
        assertEquals(25L, all.first().at)
        val h = MapsHealth.services(all).single()
        assertEquals(MapsHealth.MAX, h.requests)
        assertTrue(h.failed in 19..21)
        assertTrue(h.maxMs >= h.avgMs)
        MapsHealth.clear()
        assertTrue(MapsHealth.entries().isEmpty())
    }

    @Test fun theLogIsInAFileOnlyWithTheOption() {
        val file = File(File(context.filesDir, "maps"), "requests.log")
        MapsHealth.setup(context, false)
        MapsHealth.clear()
        MapsHealth.record(NetService.Search, "https://nominatim.openstreetmap.org/search?q=Duomo", 200, 120, 800, at = 1L)
        assertFalse("without the option nothing is written", file.exists())
        MapsHealth.keepOnPhone(true)
        assertTrue(file.exists())
        MapsHealth.record(NetService.Route, "https://routing.example/route/v1/driving/9.1,45.4;9.2,45.5", 200, 300, 2000, at = 2L)
        val lines = file.readLines().mapNotNull(NetEntry::parse)
        assertEquals(listOf(NetService.Search, NetService.Route), lines.map { it.service })
        assertFalse("no place in the file", file.readText().contains("Duomo") || file.readText().contains("9.1"))
        MapsHealth.keepOnPhone(false)
        assertFalse("without it the file is taken away", file.exists())
        MapsHealth.clear()
    }

    @Test fun aReportHasTheVersionAndNoPlace() {
        MapsHealth.setup(context, false)
        MapsHealth.clear()
        MapsHealth.record(NetService.Search, "https://nominatim.openstreetmap.org/reverse?lat=45.464211&lon=9.191383", 200, 80, 300)
        val report = MapsHealth.report(context, MapsStore(context))
        assertTrue(report, report.startsWith("Mappe · MetroWin Launcher"))
        assertTrue(report.contains("Nominatim"))
        assertFalse(report, Regex("""\d{1,3}\.\d{3,}""").containsMatchIn(report))
        MapsHealth.clear()
    }

    @Test fun aStackOrAMessageLosesItsCoordinates() {
        assertEquals("Error at …, … and …", MapsHealth.scrub("Error at 45.464211, 9.191383 and -122.4194"))
        assertEquals("ver 26.11.10", MapsHealth.scrub("ver 26.11.10"))
    }

    @Test fun theMapWritesNothingToTheLog() {
        val bad = File("src/main/java/com/metrowin/launcher/maps").listFiles { f -> f.extension == "kt" }!!.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l ->
                val t = l.trim()
                if (!t.startsWith("//") && !t.startsWith("*") && (Regex("""\bLog\.[a-z]\(""").containsMatchIn(t) || t.contains("println(") || t.contains("printStackTrace(") || t.contains("Diagnostics."))) "${f.name}:${i + 1}" else null
            }
        }
        assertTrue("the map must not write a place to the log of a release: $bad", bad.isEmpty())
    }

    // --- MT82, MT83, MT84: privacy options

    @Test fun theNewOptionsAreOffAndInTheRightGroups() {
        assertFalse(MapsOption.RoundPosition.default); assertEquals(MapsGroup.Privacy, MapsOption.RoundPosition.group)
        assertFalse(MapsOption.SecureScreen.default); assertEquals(MapsGroup.Privacy, MapsOption.SecureScreen.group)
        assertFalse(MapsOption.RequestLog.default); assertEquals(MapsGroup.Data, MapsOption.RequestLog.group)
    }

    @Test fun theWindowIsSecureOnlyWithTheOptionAndOnlyWhereItHoldsPrivateThings() {
        val home = Place("Casa", 45.0, 9.0)
        val other = Place("Bar", 45.5, 9.5)
        assertFalse(secureNeeded(false, true, true, home, home, null))
        assertTrue(secureNeeded(true, true, false, null, null, null))
        assertTrue(secureNeeded(true, false, true, null, null, null))
        assertTrue(secureNeeded(true, false, false, Place("Casa", 45.0, 9.0), home, null))
        assertFalse(secureNeeded(true, false, false, other, home, null))
        assertFalse(secureNeeded(true, false, false, null, home, home))
    }

    @Test fun thePositionIsRoundedToAbout100MetersOnlyWhenAsked() {
        assertEquals(45.464, Geo.rounded(45.464211, true), 1e-9)
        assertEquals(9.191, Geo.rounded(9.191383, true), 1e-9)
        assertEquals(-122.419, Geo.rounded(-122.4194, true), 1e-9)
        assertEquals(45.464211, Geo.rounded(45.464211, false), 1e-12)
        // The error of the rounding is under 80 m.
        assertTrue(Geo.distance(45.464211, 9.191383, Geo.rounded(45.464211, true), Geo.rounded(9.191383, true)) < 80)
        val p = Place("Duomo", 45.464211, 9.191383)
        assertTrue(ListShare.text("Lista", listOf(p), round = true).contains("mlat=45.464000&mlon=9.191000"))
        assertTrue(ListShare.text("Lista", listOf(p)).contains("mlat=45.464211&mlon=9.191383"))
    }

    // --- MT85: links

    @Test fun onlyLinksOfMapSitesAreRead() {
        val ok = listOf(
            "geo:45.46,9.19", "https://www.openstreetmap.org/?mlat=45.46&mlon=9.19#map=17/45.46/9.19", "https://osm.org/go/xyz", "https://www.google.com/maps/@45.46,9.19,15z",
            "https://maps.google.it/?q=45.46,9.19", "https://www.google.co.uk/maps/place/45.46,9.19", "https://maps.apple.com/?ll=45.46,9.19", "https://goo.gl/maps/abc", "45.46, 9.19", "9G8F+6X",
        )
        ok.forEach { assertTrue(it, Geo.linkOk(it)) }
        val bad = listOf(
            "javascript:alert(1)", "intent://scan/#Intent;scheme=zxing;end", "file:///etc/passwd", "content://contacts/people", "ftp://maps.google.com/", "https://evil.example/?x=openstreetmap.org#map=17/45.46/9.19",
            "https://maps.google.com@evil.example/maps/@45.46,9.19", "https://google.evil.example/maps", "https://notgoogle.com/maps", "http:///", "https://" + "a".repeat(2100), "geo:" + "1".repeat(2100),
        )
        bad.forEach { assertFalse(it.take(60), Geo.linkOk(it)) }
        assertNull(Geo.parse("https://evil.example/?x=openstreetmap.org#map=17/45.46/9.19"))
        assertNull(Geo.parse("https://maps.google.com@evil.example/maps/@45.46,9.19"))
        assertNotNull(Geo.parse("https://www.openstreetmap.org/?mlat=45.46&mlon=9.19#map=17/45.46/9.19"))
        assertNotNull(Geo.parse("geo:45.46,9.19"))
    }

    // --- MT86: names that come in

    @Test fun aNameThatComesInIsCleaned() {
        assertEquals("Via Roma", Names.clean("Via‮ Roma\u0000", 80))
        assertEquals("a b", Names.clean("  a \t\n  b  ", 80))
        assertEquals("ab", Names.clean("a​b‏", 80))
        assertEquals("abc", Names.clean("abcdef", 3))
        // The cut falls between characters, never in the middle of a pair.
        val long = "😀".repeat(100)
        assertEquals(80, Names.clean(long, 80).codePointCount(0, Names.clean(long, 80).length))
        assertEquals("one\ntwo", Names.clean("one\r\n\u0007two", 300, lines = true))
        assertEquals("", Names.clean("‮\u0000", 80))
    }

    @Test fun placesFromAFileHaveCleanNamesOfLimitedLength() {
        val gpx = "<gpx><wpt lat=\"45\" lon=\"9\"><name>" + "N".repeat(500) + "‮</name><desc>" + "D".repeat(900) + "</desc></wpt><wpt lat=\"46\" lon=\"9\"><name>‮</name></wpt></gpx>"
        val places = MapsFiles.importPlaces(gpx)
        assertEquals(2, places.size)
        assertEquals(80, places[0].name.length)
        assertEquals(300, places[0].note.length)
        assertEquals("·", places[1].name)
    }

    // --- MT87, MT88: XML that is safe, and files that are broken

    @Test fun aDocumentTypeCannotReadAFileOrSwell() {
        val xxe = "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><gpx><wpt lat=\"45\" lon=\"9\"><name>&x;</name></wpt></gpx>"
        assertTrue(MapsFiles.importPlaces(xxe).none { it.name.contains("root") || it.name.contains("daemon") })
        assertTrue(MapsFiles.linePoints(xxe.replace("<wpt lat=\"45\" lon=\"9\"><name>&x;</name></wpt>", "<trk><trkseg><trkpt lat=\"45\" lon=\"9\"/><trkpt lat=\"45.1\" lon=\"9.1\"/></trkseg></trk>")).size <= 2)
        val laughs = buildString {
            append("<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY a0 \"lol\">")
            for (i in 1..9) append("<!ENTITY a$i \"" + "&a${i - 1};".repeat(10) + "\">")
            append("]><gpx><wpt lat=\"45\" lon=\"9\"><name>&a9;</name></wpt></gpx>")
        }
        val t0 = System.nanoTime()
        val out = MapsFiles.importPlaces(laughs)
        assertTrue("no swelling", (System.nanoTime() - t0) / 1_000_000 < 3_000)
        assertTrue(out.all { it.name.length <= 80 })
    }

    private val samples: Map<String, String> by lazy {
        val places = listOf(Place("Duomo", 45.464211, 9.191383, note = "Piazza"), Place("Scala & \"Co\"", 45.4674, 9.1895))
        mapOf(
            "gpx" to MapsFiles.exportPlaces(PlaceFormat.Gpx, places), "kml" to MapsFiles.exportPlaces(PlaceFormat.Kml, places), "geojson" to MapsFiles.exportPlaces(PlaceFormat.GeoJson, places),
            "line" to MapsFiles.lineGpx("Giro", listOf(45.46 to 9.19, 45.47 to 9.2, 45.48 to 9.21), listOf(1_700_000_000_000L, 1_700_000_060_000L, 1_700_000_120_000L)),
        )
    }

    private fun readAll(text: String) {
        MapsFiles.importPlaces(text).forEach { assertTrue(it.lat in -90.0..90.0 && it.lon in -180.0..180.0) }
        MapsFiles.linePoints(text).forEach { assertTrue(it.first in -90.0..90.0 && it.second in -180.0..180.0) }
        MapsTracks.parse(text).forEach { assertTrue(it.lat in -90.0..90.0 && it.lon in -180.0..180.0) }
        Geo.parse(text)?.let { assertTrue(it.first in -90.0..90.0 && it.second in -180.0..180.0) }
    }

    @Test fun brokenFilesAreReadAsFarAsTheyGoOrNotAtAllNeverWithAnError() {
        samples.forEach { (name, text) ->
            // Cut at every point.
            for (n in text.indices) readAll(text.substring(0, n))
            // Characters changed here and there (the same seed every time).
            val rnd = Random(42)
            val junk = charArrayOf('<', '>', '&', '"', '\'', '\u0000', '‮', '{', '}', '[', ']', ',', ':', '-', '.', 'e', '9', '\n')
            repeat(300) {
                val chars = text.toCharArray()
                repeat(1 + rnd.nextInt(4)) { chars[rnd.nextInt(chars.size)] = junk[rnd.nextInt(junk.size)] }
                readAll(String(chars))
            }
            assertTrue(name, text.isNotEmpty())
        }
    }

    @Test fun oddNumbersAndShapesAreRefused() {
        val doc = "<gpx><wpt lat=\"NaN\" lon=\"9\"/><wpt lat=\"1e999\" lon=\"9\"/><wpt lat=\"91\" lon=\"9\"/><wpt lat=\"45\" lon=\"181\"/><wpt lat=\"45\" lon=\"9\"><name>ok</name></wpt></gpx>"
        assertEquals(listOf("ok"), MapsFiles.importPlaces(doc).map { it.name })
        listOf("", "{", "[]", "null", "{\"type\":\"FeatureCollection\"}", "{\"type\":\"FeatureCollection\",\"features\":[{\"geometry\":{\"type\":\"Point\",\"coordinates\":[\"a\",\"b\"]}}]}",
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[999,999]}}", "<kml><Placemark><Point><coordinates>a,b</coordinates></Point></Placemark></kml>").forEach { assertTrue(it, MapsFiles.importPlaces(it).isEmpty()) }
        listOf("", "+", "9G8F+6", "9G8F+6XX+++", "ZZZZ+ZZ", "8FQ", "%", "geo:", "geo:abc", "geo:99999,99999").forEach { assertNull(it, Geo.parse(it)?.takeIf { p -> p.first !in -90.0..90.0 || p.second !in -180.0..180.0 }) }
    }

    // --- MT99: a crash during a drive

    @Test fun aCrashInADriveLeavesAMarkAndTheDriveSavedAndGoesOnToTheOtherHandlers() {
        val dir = File(context.cacheDir, "navcrash").also { it.deleteRecursively(); it.mkdirs() }
        var saved = 0
        NavCrash.record(dir, false) { saved++ }
        assertEquals(0, saved)
        assertFalse("no drive: no mark", NavCrash.take(dir))
        NavCrash.record(dir, true) { saved++ }
        assertEquals(1, saved)
        assertTrue(NavCrash.take(dir))
        assertFalse("the mark is told once", NavCrash.take(dir))
        // A drive that cannot be saved still leaves the mark, and the crash goes on.
        NavCrash.record(dir, true) { error("disk full") }
        assertTrue(NavCrash.take(dir))
        // The handler is put in front of the one that was there, which still gets the crash.
        val seen = ArrayList<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, e -> seen += e }
            NavCrash.install(context, again = true)
            val boom = IllegalStateException("boom")
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), boom)
            assertEquals(listOf<Throwable>(boom), seen)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }
}
