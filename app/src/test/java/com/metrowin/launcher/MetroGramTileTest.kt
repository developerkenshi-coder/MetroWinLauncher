package com.metrowin.launcher

import com.metrowin.launcher.data.MetroGram
import com.metrowin.launcher.data.ThirdPartyTiles
import com.metrowin.launcher.ui.anim.Flight
import com.metrowin.launcher.ui.anim.PlaneLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetroGramTileTest {
    @Test fun thePlaneFliesOnlyOnAChange() {
        PlaneLog.reset()
        assertNull(PlaneLog.next(2, ""))
        assertNull(PlaneLog.next(2, ""))
        assertEquals(Flight.Arrive, PlaneLog.next(3, ""))
        assertEquals(Flight.Arrive, PlaneLog.next(3, "Ada: hi"))
        assertEquals(Flight.Leave, PlaneLog.next(0, ""))
        PlaneLog.landing = true
        assertEquals(Flight.Land, PlaneLog.next(0, ""))
        assertNull(PlaneLog.next(0, ""))
    }

    @Test fun wordsOfOurMetroGramStayInMemoryAndOthersAreDropped() {
        val ours = ThirdPartyTiles.publish(emptyMap(), MetroGram.PACKAGE, "Ada", "see you", 1, 1L, trusted = true)
        assertEquals("Ada", ours.getValue(MetroGram.PACKAGE).title)
        val saved = ThirdPartyTiles.decode(ThirdPartyTiles.encode(ours)).getValue(MetroGram.PACKAGE)
        assertEquals("", saved.title + saved.text)
        assertEquals(1, saved.count)
        assertEquals("", ThirdPartyTiles.publish(emptyMap(), MetroGram.PACKAGE, "Ada", "x", 1, 1L).getValue(MetroGram.PACKAGE).title)
    }
}
