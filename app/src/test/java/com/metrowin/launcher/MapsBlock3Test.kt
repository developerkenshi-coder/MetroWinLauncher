package com.metrowin.launcher

import android.location.Location
import com.metrowin.launcher.data.SafeHttp
import com.metrowin.launcher.maps.FixFilter
import com.metrowin.launcher.maps.NetCore
import com.metrowin.launcher.maps.NetRunner
import com.metrowin.launcher.maps.NetService
import com.metrowin.launcher.maps.Pauses
import com.metrowin.launcher.maps.RateGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The fixes to the network and GPS filter of the map. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsBlock3Test {
    private fun fix(lat: Double, t: Int, acc: Float) = Location("gps").apply { latitude = lat; longitude = 9.0; time = 1_700_000_000_000L + t * 1000L; accuracy = acc; speed = 10f }

    @Test fun aTerribleFixIsThrownAwayWhileTheLastGoodOneIsFreshAndTakenWhenTheSignalIsGone() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(45.0, 0, 5f)))
        // 150 m at 10 m/s is more than three times what is believed (40 m): refused second after second, taken only when nothing better came for 10 s.
        repeat(9) { assertNull("second ${it + 1}", filter.accept(fix(45.0005, it + 1, 150f))) }
        assertNotNull("10 s of nothing better: the dot goes on", filter.accept(fix(45.0005, 10, 150f)))
    }

    @Test fun aPoorButNotTerribleFixIsTakenAfterThreeSeconds() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(45.0, 0, 5f)))
        // 80 m at 10 m/s (the limit is 40): refused at once, taken after 3 s when the signal does not come back.
        assertNull(filter.accept(fix(45.0003, 1, 80f)))
        assertNull(filter.accept(fix(45.0004, 2, 80f)))
        assertNotNull(filter.accept(fix(45.0005, 3, 80f)))
    }

    @Test fun aRealJumpIsStillTakenAfterFourInARow() {
        val filter = FixFilter()
        assertNotNull(filter.accept(fix(45.0, 0, 5f)))
        // 11 km north in one second: not possible, four times thrown away, the fifth is the new place.
        repeat(4) { assertNull(filter.accept(fix(45.1, it + 1, 5f))) }
        assertNotNull(filter.accept(fix(45.1, 5, 5f)))
    }

    @Test fun aPauseIsOfTheHostNotOfTheWholeService() {
        var now = 0L
        val pauses = Pauses { now }
        pauses.set(NetService.Route, 60_000L, "router.project-osrm.org")
        assertEquals(60_000L, pauses.left(NetService.Route, "router.project-osrm.org"))
        assertEquals("the server of your own is not stopped", 0L, pauses.left(NetService.Route, "my.server"))
        now = 61_000L
        assertEquals(0L, pauses.left(NetService.Route, "router.project-osrm.org"))
    }

    @Test fun aSlotNotUsedIsGivenBack() {
        var now = 1000L
        val gate = RateGate(1000) { now }
        assertEquals(0L, gate.book())
        assertEquals(1000L, gate.book())
        gate.release()
        assertEquals("the slot of the second one is free again", 1000L, gate.book())
    }

    @Test fun theTimeOfTheTriesCountsInTheBudget() {
        var now = 0L
        var sent = 0
        // Each try takes 8 s (a slow link): after the second the budget of 15 s is gone, the third is not made.
        val outcome = NetRunner(
            send = { sent++; now += 8_000; SafeHttp.Reply(503, null) }, sleep = { true }, random = { 0.5 }, clock = { now },
        ).run()
        assertEquals(2, sent)
        assertEquals(503, outcome.reply.code)
    }

    @Test fun onlyJsonIsKeptOnTheDisk() {
        assertTrue(NetCore.looksJson("""  {"a":1}"""))
        assertTrue(NetCore.looksJson("[]"))
        assertFalse(NetCore.looksJson("<html>error</html>"))
        assertFalse(NetCore.looksJson(""))
    }
}
