package com.metrowin.launcher

import com.metrowin.launcher.photos.MetaMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class PhotoMetaTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun aMomentGoesToTextAndBack() {
        val ms = MetaMath.parseWhen("2026-11-08 14:30", utc)!!
        assertEquals("2026-11-08 14:30", MetaMath.formatWhen(ms, utc))
        assertEquals("2026:11:08 14:30:00", MetaMath.exifWhen(ms, utc))
        assertEquals(MetaMath.parseWhen("2026-11-08 00:00", utc), MetaMath.parseWhen("2026-11-08", utc))
    }

    @Test
    fun textThatIsNotADateIsRefused() {
        assertNull(MetaMath.parseWhen("tomorrow", utc))
        assertNull(MetaMath.parseWhen("2026-13-40 10:00", utc))
        assertNull(MetaMath.parseWhen("", utc))
    }

    @Test
    fun aPlaceIsTwoNumbersOnEarth() {
        assertEquals(45.46 to 9.19, MetaMath.parsePlace("45.46, 9.19"))
        assertEquals(-33.9 to 151.2, MetaMath.parsePlace("-33.9 151.2"))
        assertEquals(45.0 to 9.0, MetaMath.parsePlace(" 45 ; 9 "))
        assertNull(MetaMath.parsePlace("91, 0"))
        assertNull(MetaMath.parsePlace("10, 181"))
        assertNull(MetaMath.parsePlace("45.46"))
        assertNull(MetaMath.parsePlace("here, there"))
    }
}
