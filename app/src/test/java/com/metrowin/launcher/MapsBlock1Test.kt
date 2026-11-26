package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.AlarmBook
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NavMath
import com.metrowin.launcher.maps.TransitAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The fixes to the map: arrival on a loop, a list with one bad element, a pattern that backtracks, the alarms before Android 12. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsBlock1Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    // --- arrival

    @Test fun aLoopDoesNotArriveAtTheFirstFix() {
        // The end is the start: the position is at the end from the first fix, but the whole route is still ahead.
        assertFalse(NavMath.arrived(total = 5000.0, remaining = 5000.0, atLastStep = false, distToEnd = 5.0, radius = 40.0))
        assertFalse(NavMath.arrived(total = 5000.0, remaining = 5000.0, atLastStep = true, distToEnd = 5.0, radius = 40.0))
    }

    @Test fun theEndIsReachedAfterHalfTheRoute() {
        assertTrue(NavMath.arrived(5000.0, 30.0, atLastStep = false, distToEnd = 30.0, radius = 40.0))
        assertTrue(NavMath.arrived(5000.0, 200.0, atLastStep = true, distToEnd = 300.0, radius = 40.0))
        assertFalse(NavMath.arrived(5000.0, 200.0, atLastStep = false, distToEnd = 300.0, radius = 40.0))
    }

    @Test fun aVeryShortRouteArrivesAtOnce() {
        assertTrue(NavMath.arrived(total = 100.0, remaining = 100.0, atLastStep = false, distToEnd = 30.0, radius = 40.0))
    }

    // --- a list with one bad element

    @Test fun aPlaceThatDoesNotReadDoesNotTakeTheOthersWithIt() {
        val good = """{"n":"Home","la":45.0,"lo":9.0}"""
        val bad = """{"n":"No point"}"""
        val list = MapsStore.decode("[$good,$bad,$good]")
        assertEquals(2, list.size)
        assertEquals("Home", list[0].name)
    }

    @Test fun aTextThatIsNotAListIsStillEmpty() {
        assertTrue(MapsStore.decode("not json").isEmpty())
        assertTrue(MapsStore.decode(null).isEmpty())
    }

    // --- the pattern of the degrees

    @Test fun aLongRunOfDigitsIsRefusedQuickly() {
        val text = "1".repeat(2000) + "N"
        val start = System.nanoTime()
        Geo.parse(text)
        assertTrue("took " + (System.nanoTime() - start) / 1_000_000 + " ms", System.nanoTime() - start < 2_000_000_000L)
    }

    @Test fun degreesStillRead() {
        val p = Geo.parse("45° 27' 51\" N 9° 11' 24\" E")
        assertTrue(p != null && Math.abs(p.first - 45.4642) < 0.001 && Math.abs(p.second - 9.19) < 0.001)
    }

    // --- the alarms

    @Test fun aDamagedBookIsKeptAsideAndTheNextAlarmIsStillWritten() {
        val file = File(com.metrowin.launcher.maps.mapsDir(context), "alarms.json")
        file.parentFile!!.mkdirs()
        file.writeText("{{ not json")
        TransitAlarm.set(context, "k1", System.currentTimeMillis() + 3_600_000, "t", "x")
        assertTrue(File(file.parentFile, "alarms.bad").isFile)
        assertEquals(listOf("k1"), AlarmBook.all(context).map { it.key })
        TransitAlarm.cancel(context, "k1")
    }

    @Test @Config(sdk = [28]) fun exactAlarmsNeedNoPermissionBeforeAndroid12() {
        assertTrue(TransitAlarm.exact(context))
        assertTrue(TransitAlarm.set(context, "k2", System.currentTimeMillis() + 3_600_000, "t", "x"))
        TransitAlarm.cancel(context, "k2")
    }
}
