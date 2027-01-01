package com.metrowin.launcher

import com.metrowin.launcher.data.Layouts
import com.metrowin.launcher.data.SavedLayout
import org.junit.Assert.assertEquals
import org.junit.Test

class TabletStandbyTest {
    @Test
    fun theChargingLayoutWinsOnlyWhileCharging() {
        val layouts = listOf(SavedLayout("day", "Day", 8, "", ""), SavedLayout("dock", "Dock", Layouts.CHARGING, "", ""))
        assertEquals("dock", Layouts.due(layouts, 12, charging = true)?.id)
        assertEquals("day", Layouts.due(layouts, 12, charging = false)?.id)
        assertEquals(Layouts.CHARGING, Layouts.decode(Layouts.encode(layouts))[1].hour)
    }
}
