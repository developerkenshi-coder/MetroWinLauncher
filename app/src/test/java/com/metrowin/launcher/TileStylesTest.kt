package com.metrowin.launcher

import com.metrowin.launcher.model.TileStyle
import com.metrowin.launcher.notifications.NotificationEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class TileStylesTest {
    @Test
    fun theStyleButtonGoesStandardIconicThenBack() {
        assertEquals(TileStyle.Iconic, TileStyle.Standard.next(cycleAvailable = false))
        assertEquals(TileStyle.Standard, TileStyle.Iconic.next(cycleAvailable = false))
    }

    @Test
    fun cycleIsOnlyOfferedToTilesWithPhotos() {
        assertEquals(TileStyle.Cycle, TileStyle.Iconic.next(cycleAvailable = true))
        assertEquals(TileStyle.Standard, TileStyle.Cycle.next(cycleAvailable = true))
        // A tile that was cycle and lost its photos still gets back to standard.
        assertEquals(TileStyle.Standard, TileStyle.Cycle.next(cycleAvailable = false))
    }

    private fun entry(key: String, pkg: String, title: String, text: String, time: Long) =
        NotificationEntry(key, pkg, title, text, postTime = time, contentIntent = null, autoCancel = true)

}
