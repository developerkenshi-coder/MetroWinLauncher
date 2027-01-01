package com.metrowin.launcher

import com.metrowin.launcher.data.CenterSide
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.data.TabletCenter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabletCenterTest {
    @Test
    fun thePhoneHasTheWholePanelAndATabletTheHalfOfTheSwipe() {
        assertEquals(CenterSide.Full, TabletCenter.side(false, 10f, 1000f))
        assertEquals(CenterSide.Notifications, TabletCenter.side(true, 10f, 1000f))
        assertEquals(CenterSide.Controls, TabletCenter.side(true, 990f, 1000f))
    }

    @Test
    fun bannersStackUpToThreeAndTheSameOneIsNotTwice() {
        var shown = emptyList<String>()
        for (b in listOf("a", "b", "c", "a", "d")) shown = TabletCenter.stack(shown, b, { it })
        assertEquals(listOf("c", "a", "d"), shown)
    }

    @Test
    fun theNetworkNameIsTheWifiOrElseTheOperator() {
        assertEquals("Casa", TabletCenter.networkName("\"Casa\"", "Op"))
        assertEquals("Op", TabletCenter.networkName("<unknown ssid>", "Op"))
        assertNull(TabletCenter.networkName(null, ""))
    }

    @Test
    fun theButtonsStandAtTheEndsAndTheAppsBetweenThem() {
        assertArrayEquals(floatArrayOf(50f, 150f, 1150f), NavButtons.centers(1200f, 100, 3, NavButtons.ALIGN_EDGES), 0.01f)
        val apps = TabletCenter.taskCenters(1200f, 100f, 20, 3)
        assertEquals(8, apps.size)
        assertEquals(600f, (apps.first() + apps.last()) / 2f, 0.01f)
        assertEquals(0, TabletCenter.taskCenters(300f, 250f, 5, 4).size)
    }

    @Test
    fun theVolumePanelFollowsTheKeys() {
        assertEquals(false, TabletCenter.hudAtStart(0))
        assertEquals(true, TabletCenter.hudAtStart(2))
    }
}
