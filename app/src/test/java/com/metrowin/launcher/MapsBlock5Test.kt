package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsClean
import com.metrowin.launcher.maps.PlaceFormat
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.MapsTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The small fixes to files, transit alarms and tiles of the map. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsBlock5Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun aPlaceReadBackFromAFileIsTheSamePlace() {
        val a = Place("A", 45.4642035, 9.1899999)
        val back = MapsFiles.importPlaces(MapsFiles.exportPlaces(PlaceFormat.Gpx, listOf(a)))
        assertEquals(1, back.size)
        assertTrue("six decimals are the same place", a.same(back[0]))
        assertFalse(a.same(Place("B", 45.4643, 9.19)))
    }

    @Test fun aGeoJsonNameThatIsNullIsNoTextAndABadFeatureIsSkipped() {
        val json = """{"type":"FeatureCollection","features":[
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.19,45.46]},"properties":{"name":null}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.19]},"properties":{"name":"short"}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.2,45.5]},"properties":{"name":"Good"}}]}"""
        val places = MapsFiles.importPlaces(json)
        assertEquals(listOf("·", "Good"), places.map { it.name })
    }

    @Test fun aControlCharacterIsNotWrittenToAnXmlFile() {
        val text = MapsFiles.exportPlaces(PlaceFormat.Gpx, listOf(Place("a\u0001b", 45.0, 9.0)))
        assertFalse(text.contains('\u0001'))
        assertTrue(text.contains("ab"))
    }

    @Test fun aTimeWithAnOffsetIsRead() {
        assertEquals(Transit.ms("2026-11-20T10:00:00Z"), Transit.ms("2026-11-20T11:00:00+01:00"))
        assertTrue(Transit.ms("2026-11-20T11:00:00+01:00") > 0L)
        assertEquals(0L, Transit.ms("not a time"))
    }

    @Test fun oneRunThatDoesNotReadDoesNotMakeTheWholeAnswerFail() {
        val good = """{"place":{"stopId":"s1","name":"Stop","lat":45.0,"lon":9.0},"tripTo":{"displayName":"X"},"mode":"BUS","routeShortName":"1","agencyName":"A","routeColor":"ff0000","routeTextColor":"ffffff","headsign":"X","scheduledTime":"2026-11-20T10:00:00Z","place2":{}}"""
        val answer = Transit.parseNear("""{"stopTimes":[{"broken":true},$good]}""", 45.0, 9.0)
        assertTrue("an answer, not null", answer != null)
    }

    @Test fun whatWasSharedIsRemovedAfterAnHour() {
        val dir = File(context.cacheDir, "shared").also { it.mkdirs() }
        val old = File(dir, "old.gpx").also { it.writeText("x"); it.setLastModified(System.currentTimeMillis() - 2 * 3_600_000L) }
        val fresh = File(dir, "fresh.gpx").also { it.writeText("x") }
        MapsClean.run(context)
        assertFalse(old.exists())
        assertTrue(fresh.exists())
    }

    @Test fun aTrackInfoIsNotReadAgainWhileTheFileIsTheSame() {
        val file = File(context.cacheDir, "t.gpx")
        file.writeText(MapsTracks.write("t", listOf(com.metrowin.launcher.maps.TrackPoint(45.0, 9.0), com.metrowin.launcher.maps.TrackPoint(45.001, 9.0))))
        val a = MapsTracks.info(file)
        assertTrue(a === MapsTracks.info(file))
        file.writeText(MapsTracks.write("t", listOf(com.metrowin.launcher.maps.TrackPoint(45.0, 9.0), com.metrowin.launcher.maps.TrackPoint(45.002, 9.0), com.metrowin.launcher.maps.TrackPoint(45.003, 9.0))))
        assertFalse("the file changed: read again", a === MapsTracks.info(file))
    }

    @Test fun twoServersOfYourOwnDoNotShareTheKeptTiles() {
        fun name(url: String) = com.metrowin.launcher.maps.MapsTiles.sourceOf(
            com.metrowin.launcher.maps.TileChoice(com.metrowin.launcher.maps.MapStyle.Standard, url, null, false, true, false),
        ).name()
        assertFalse(name("https://a.example/{z}/{x}/{y}.png") == name("https://b.example/{z}/{x}/{y}.png"))
        assertEquals(name("https://a.example/{z}/{x}/{y}.png"), name("https://a.example/{z}/{x}/{y}.png"))
    }
}
