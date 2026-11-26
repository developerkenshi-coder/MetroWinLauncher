package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.MapsFiles
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Rules the code of Maps keeps, as tests: the clock of the drive, the six languages, and the options that start off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsGuardsTest {
    private val maps = File("src/main/java/com/metrowin/launcher/maps")

    @Test fun theDriveReadsTheTimeOnlyFromItsClock() {
        val source = File(maps, "MapsNavSession.kt").readText()
        val uses = Regex("System\\.currentTimeMillis\\(\\)").findAll(source).count()
        assertEquals("a test must be able to move the clock (the default is System::currentTimeMillis)", 0, uses)
    }

    @Test fun noFileOfMapsDoesNetworkOrDiskOnTheMainThreadByName() {
        // The words that mean a blocking wait on the thread that draws.
        val bad = maps.listFiles { f -> f.extension == "kt" }!!.filter { Regex("runBlocking\\s*[({]").containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("runBlocking in $bad", bad.isEmpty())
    }

    private fun strings(dir: String): Map<String, String> {
        val out = HashMap<String, String>()
        File("src/main/res/$dir").listFiles { f -> f.extension == "xml" && f.name.startsWith("strings") }!!.forEach { f ->
            Regex("<string name=\"((?:mp|mt|mg)[0-9a-z_]*)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(f.readText()).forEach { out[it.groupValues[1]] = it.groupValues[2] }
        }
        return out
    }

    @Test fun everyStringOfMapsIsInAllSixLanguages() {
        val english = strings("values")
        assertTrue(english.size > 500)
        for (lang in listOf("values-it", "values-de", "values-es", "values-fr", "values-pt")) {
            val missing = english.keys - strings(lang).keys
            assertTrue("$lang lacks $missing", missing.isEmpty())
        }
    }

    @Test fun theOptionThatStopsAllTheNetworkStartsOff() {
        assertFalse(MapsOption.LocalOnly.default)
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertFalse(store.on(MapsOption.LocalOnly))
        store.set(MapsOption.LocalOnly, true)
        assertTrue(store.on(MapsOption.LocalOnly))
        store.set(MapsOption.LocalOnly, false)
    }

    @Test fun theSavedPlacesOfGoogleTakeoutAreRead() {
        val json = """{"type":"FeatureCollection","features":[
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.19,45.46]},"properties":{"Title":"Duomo","Location":{"Address":"Piazza del Duomo"}}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.2,45.5]},"properties":{"Location":{"Business Name":"Bar Luce","Address":"Via X"}}}]}"""
        val places = MapsFiles.importPlaces(json)
        assertEquals(listOf("Duomo", "Bar Luce"), places.map { it.name })
        assertEquals("Piazza del Duomo", places[0].note)
    }

    @Test fun theNameSentToThePublicServersSaysTheVersionAndWhereToWrite() {
        com.metrowin.launcher.maps.NetCore.setup(ApplicationProvider.getApplicationContext())
        val agent = com.metrowin.launcher.maps.NetCore.agent()
        assertTrue(agent, agent.matches(Regex("MetroWinLauncher/\\S+ \\(\\+https://\\S+\\)")))
    }

    @Test @Config(sdk = [26]) fun theVersionCodeOfAPackageIsReadOnAndroid8() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        assertTrue(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info) >= 0L)
    }
}
