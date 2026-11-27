package com.metrowin.launcher

import android.os.SystemClock
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.Live
import com.metrowin.launcher.maps.Vehicle
import com.metrowin.launcher.maps.VehicleLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The vehicles move four times a second, and one that an answer moves far slides to its new place instead of jumping. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsLiveSmoothTest {
    private fun v(lat: Double, trip: String = "t1") = Vehicle(lat, 9.0, "194", 0xFF0000, true, trip = trip)

    @Test fun thePositionsAreWorkedOutManyTimesASecond() {
        assertTrue("a bus at 30 km/h moves 2 m between two ticks", Live.TICK_MS <= 500L)
    }

    @Test fun aStepIsWalkedBetweenTwoAnswersNotJumped() {
        val layer = VehicleLayer(2f)
        layer.show(listOf(v(45.0000)))
        val next = v(45.00002)
        layer.show(listOf(next))
        val now = SystemClock.uptimeMillis()
        assertTrue("it starts from where it was", layer.at(next, now).first < 45.00001)
        assertTrue("in the middle of the tick it is half way", layer.at(next, now + Live.TICK_MS / 2).first in 45.000005..45.000015)
        assertEquals("and at the place when the tick is over", next.lat, layer.at(next, now + Live.TICK_MS + 5).first, 1e-9)
    }

    @Test fun aVehicleMovedFarByANewAnswerSlidesThere() {
        val layer = VehicleLayer(2f)
        val first = v(45.0000)
        layer.show(listOf(first))
        val revised = v(45.0030) // 330 m further: a delay was revised
        layer.show(listOf(revised))
        val now = SystemClock.uptimeMillis()
        assertTrue("drawn where it was", Geo.distance(first.lat, first.lon, layer.at(revised, now).first, layer.at(revised, now).second) < 5.0)
        assertEquals("and at its place when the slide is over", revised.lat, layer.at(revised, now + Live.EASE_MS + 10).first, 1e-9)
        val middle = layer.at(revised, now + Live.EASE_MS / 2).first
        assertTrue("on the way", middle > first.lat && middle < revised.lat)
    }

    @Test fun aVehicleThatIsNewOrHasNoTripIsNeverSlid() {
        val layer = VehicleLayer(2f)
        layer.show(listOf(v(45.0, "a")))
        val other = v(45.5, "b")
        layer.show(listOf(other))
        assertEquals(other.lat, layer.at(other, SystemClock.uptimeMillis()).first, 1e-9)
        val noTrip = v(45.9, "")
        layer.show(listOf(noTrip))
        assertEquals(noTrip.lat, layer.at(noTrip, SystemClock.uptimeMillis()).first, 1e-9)
    }
}
