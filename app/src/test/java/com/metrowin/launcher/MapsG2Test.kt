package com.metrowin.launcher

import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import com.metrowin.launcher.data.MiniTiles
import com.metrowin.launcher.data.MiniWords
import com.metrowin.launcher.maps.Live
import com.metrowin.launcher.maps.MapsMotion
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.NewsIcon
import com.metrowin.launcher.maps.NewsItem
import com.metrowin.launcher.maps.Seg
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.dragTarget
import com.metrowin.launcher.maps.sendsData
import com.metrowin.launcher.notifications.LiveCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The graphic work of the second round (G2 session, MG46 to MG100): what is logic and can be tested without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsG2Test {
    private fun alert(title: String, text: String = "", effect: String = "") = NewsItem(NewsItem.ALERT, "k", title, text, "", emptyList(), 0, "", "", 0, 0, 0, "", "", 0, effect)

    // --- MG84: a sign for each kind of notice

    @Test fun aNoticeHasTheSignOfItsKindInTheSixLanguages() {
        listOf("Sciopero generale", "General strike", "Streik der Fahrer", "Huelga de metro", "Grève des bus", "Greve geral").forEach { assertEquals(it, "strike", NewsIcon.of(alert(it))) }
        listOf("Lavori in via Roma", "Roadworks on Main St", "Bauarbeiten am Ring", "Obras en la línea", "Travaux sur la ligne", "Obras na linha").forEach { assertEquals(it, "works", NewsIcon.of(alert(it))) }
        listOf("Guasto ai binari", "Breakdown at the depot", "Störung im Netz", "Avería en el tren", "Panne de signalisation", "Avaria no metro").forEach { assertEquals(it, "breakdown", NewsIcon.of(alert(it))) }
    }

    @Test fun theWordOfTheCompanyDecidesWhenTheTextSaysNothing() {
        assertEquals("works", NewsIcon.of(alert("Linea 5", effect = "DETOUR")))
        assertEquals("cancel", NewsIcon.of(alert("Linea 5", effect = "NO_SERVICE")))
        assertEquals("clock", NewsIcon.of(alert("Linea 5", effect = "SIGNIFICANT_DELAYS")))
        assertEquals("alert", NewsIcon.of(alert("Linea 5")))
    }

    @Test fun cancelledAndLateRunsHaveTheirOwnSigns() {
        assertEquals("cancel", NewsIcon.of(NewsItem(NewsItem.CANCELLED, "c", "", "", "", listOf("3"), 0, "", "", 0, 2, 0, "", "", 0)))
        assertEquals("clock", NewsIcon.of(NewsItem(NewsItem.DELAYED, "d", "", "", "", listOf("3"), 0, "", "", 0, 2, 9, "", "", 0)))
    }

    // --- MG79: a run that is early is told as well as one that is late

    @Test fun anEarlyRunHasItsMinutesWithAMinus() {
        assertEquals("+3", Transit.delayText(3))
        assertEquals("-2", Transit.delayText(-2))
        assertEquals("", Transit.delayText(0))
    }

    // --- MG92: one place for the time of the moves

    @Test fun everyMoveTakesBetween200And350Milliseconds() {
        listOf(MapsMotion.FAST, MapsMotion.BASE, MapsMotion.SLOW).forEach { assertTrue(it in 200..350) }
    }

    // --- MG81, MG82: a vehicle that moves has a way it goes and a trail

    @Test fun aVehicleOnTheWayNorthPointsNorthAndLeavesATrail() {
        val seg = Seg("t1", "85", 0xFF0050EF.toInt(), listOf(41.0 to 12.0, 41.1 to 12.0), 0L, 600_000L, true)
        val v = Live.positions(listOf(seg), 420_000L, 41.05, 12.0).single()
        assertEquals(0.0, v.bearing.toDouble(), 1.0)
        assertEquals(3, v.trail.size)
        // The oldest is the farthest from the vehicle, and the trail ends at the vehicle.
        assertTrue(v.trail.first().first < v.trail.last().first)
        assertTrue(v.trail.last().first < v.lat)
    }

    @Test fun aVehicleAtTheStartHasNoTrailYet() {
        val seg = Seg("t1", "85", 0xFF0050EF.toInt(), listOf(41.0 to 12.0, 41.1 to 12.0), 0L, 600_000L, true)
        assertTrue(Live.positions(listOf(seg), 0L, 41.0, 12.0).single().trail.isEmpty())
    }

    // --- MG88: the options that send something out are marked

    @Test fun theMarkedOptionsAreTheOnesThatStartOff() {
        // What sends data to a server that is not the tile server starts off; the exception is the address of a tapped point (it works from the first tap), and it is marked too.
        val marked = MapsOption.entries.filter { it.sendsData }
        assertTrue(MapsOption.PublicTransit in marked && MapsOption.TransitLive in marked && MapsOption.Dictation in marked)
        assertTrue(marked.filter { it != MapsOption.Reverse }.none { it.default })
        assertFalse(MapsOption.Miles.sendsData)
    }

    // --- MG48: dragging a stop

    @Test fun aStopDraggedAHalfRowDownMovesOneRow() {
        assertEquals(2, dragTarget(1, 40f, 66f, 4))
        assertEquals(0, dragTarget(1, -500f, 66f, 4))
    }

    // --- MG99: the map as a face of the tile of Start

    @Test fun theMapCropIsOneMoreFaceOnlyWhenThereIsOne() {
        val w = MiniWords({ "" }, { "" }, { "" }, "", "", "", parkedCar = "Auto", homeAway = { it }, mapView = "Mappa")
        assertEquals(1, MiniTiles.maps(w, null, 500.0) { "5 km" }.size)
        val crop = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
        val faces = MiniTiles.maps(w, null, 500.0, crop) { "5 km" }
        assertEquals(2, faces.size)
        assertTrue(faces.last() is LiveCard.Picture)
        assertEquals("Mappa", (faces.last() as LiveCard.Picture).caption)
        // Nothing is said without a place or a car, but the map itself still is a face.
        assertEquals(1, MiniTiles.maps(w, null, null, crop) { "" }.size)
    }
}
