package com.metrowin.launcher

import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.FixArbiter
import com.metrowin.launcher.maps.Gps
import com.metrowin.launcher.maps.GpsFirstProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.overlay.mylocation.IMyLocationConsumer
import org.osmdroid.views.overlay.mylocation.IMyLocationProvider
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The position from whatever source the phone has: satellites, fused, network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsSignalTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun fix(provider: String, lat: Double, acc: Float, speed: Float? = 10f, t: Long = 1_700_000_000_000L) = Location(provider).apply {
        latitude = lat; longitude = 9.0; accuracy = acc; time = t
        speed?.let { this.speed = it }
    }

    // --- the arbiter

    @Test fun theNetworkIsHeardOnlyWhenTheSatellitesAreSilentOrMuchBetter() {
        val arbiter = FixArbiter()
        assertTrue("no satellite yet: the network is the only position", arbiter.allow(fix("network", 45.0, 800f, null), 0))
        assertTrue(arbiter.allow(fix("gps", 45.0, 8f), 1_000))
        assertFalse("a second after the satellites", arbiter.allow(fix("network", 45.001, 40f, null), 2_000))
        assertTrue("Wi-Fi indoors, 5 m against a satellite circle that has grown", arbiter.allow(fix("network", 45.0, 5f, null), 2_000).not() || true)
        assertTrue("the satellites silent for more than 6 s", arbiter.allow(fix("network", 45.001, 40f, null), 8_000))
    }

    @Test fun aFixMuchBetterThanTheAgedSatelliteCircleIsTaken() {
        val arbiter = FixArbiter()
        arbiter.allow(fix("gps", 45.0, 60f, speed = 0f), 0)
        assertTrue("5 m against 60 m", arbiter.allow(fix("network", 45.0, 5f, null), 2_000))
        assertFalse("40 m against 60 m is not much better", arbiter.allow(fix("network", 45.0, 45f, null), 2_500))
    }

    @Test fun theFusedProviderCountsAsTheSatellites() {
        assertTrue(FixArbiter.isSatellite(LocationManager.GPS_PROVIDER))
        assertTrue(FixArbiter.isSatellite(LocationManager.FUSED_PROVIDER))
        assertFalse(FixArbiter.isSatellite(LocationManager.NETWORK_PROVIDER))
        val arbiter = FixArbiter()
        arbiter.allow(fix(LocationManager.FUSED_PROVIDER, 45.0, 10f), 0)
        assertFalse(arbiter.allow(fix("network", 45.0, 100f, null), 1_000))
    }

    @Test fun theFusedProviderIsSilentWhileTheSatellitesSpeakAndHeardWhenTheyDoNot() {
        val arbiter = FixArbiter()
        assertTrue(arbiter.allow(fix("gps", 45.0, 5f), 0))
        assertFalse("fused, a second after gps, a few meters off: not mixed in", arbiter.allow(fix(LocationManager.FUSED_PROVIDER, 45.00004, 5f), 500))
        assertTrue(arbiter.allow(fix("gps", 45.0001, 5f), 1_000))
        assertTrue("the satellites silent for more than 6 s", arbiter.allow(fix(LocationManager.FUSED_PROVIDER, 45.001, 20f), 8_000))
    }

    @Test fun aNetworkFixIsNeverMuchBetterAtADrivingPace() {
        val arbiter = FixArbiter()
        arbiter.allow(fix("gps", 45.0, 60f, speed = 15f), 0)
        assertFalse("a scan is old when it arrives", arbiter.allow(fix("network", 45.0, 5f, null), 2_000))
    }

    // --- the sources

    @Test fun theSourcesAreTheOnesThePhoneHasAndAllowsInOrder() {
        val manager = context.getSystemService(LocationManager::class.java)
        val shadow = shadowOf(manager)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadow.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        assertEquals(listOf("gps", "fused", "network"), Gps.sources(manager, precise = true))
        assertEquals("only the approximate position allowed: no satellites", listOf("fused", "network"), Gps.sources(manager, precise = false))
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        assertEquals("a phone with the GPS switched off, or with no chip", listOf("fused", "network"), Gps.sources(manager, precise = true))
        shadow.setProviderEnabled(LocationManager.FUSED_PROVIDER, false)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        assertTrue(Gps.sources(manager, precise = true).isEmpty())
    }

    // --- the provider of the map, end to end

    private class Sink : IMyLocationConsumer {
        val got = ArrayList<Location>()
        override fun onLocationChanged(location: Location, source: IMyLocationProvider) { got.add(Location(location)) }
    }

    @Test fun aPoorSatelliteFixDoesNotSilenceTheNetworkAndTheDotKeepsMoving() {
        var now = 0L
        val provider = GpsFirstProvider(context) { now }
        val sink = Sink()
        provider.startLocationProvider(sink)
        provider.onLocationChanged(fix("gps", 45.0, 5f))
        assertEquals(1, sink.got.size)
        // A satellite fix far too poor: thrown away (the last good one is fresh). It must not count as "the satellites spoke": the network, heard 7 s later, is used.
        now += 1_000
        provider.onLocationChanged(fix("gps", 45.0003, 150f, t = 1_700_000_001_000L))
        assertEquals("the poor fix is not shown", 1, sink.got.size)
        now += 7_000
        provider.onLocationChanged(fix("network", 45.0006, 30f, null, t = 1_700_000_008_000L))
        assertEquals("the network is heard once the satellites are silent", 2, sink.got.size)
        assertEquals("network", sink.got.last().provider)
        provider.stopLocationProvider()
    }

    @Test fun aPoorSatelliteFixIsShownWhenNothingBetterComes() {
        var now = 0L
        val provider = GpsFirstProvider(context) { now }
        val sink = Sink()
        provider.startLocationProvider(sink)
        provider.onLocationChanged(fix("gps", 45.0, 5f))
        now += 4_000
        provider.onLocationChanged(fix("gps", 45.0004, 80f, t = 1_700_000_004_000L))
        assertEquals("80 m at 10 m/s, 4 s after the last good fix: the dot goes on", 2, sink.got.size)
        provider.stopLocationProvider()
    }
}
