package com.metrowin.launcher

import com.metrowin.launcher.recents.OpenMiniApps
import com.metrowin.launcher.ui.mini.MiniLeave
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When a mini app asks "close or keep it open": only if the launcher opened it, nothing keeps it open, and the recent apps of the launcher do not replace Android's. */
class MiniLeaveTest {
    @After
    fun clear() = OpenMiniApps.reset()

    private fun decide(fromLauncher: Boolean = true, keepsOpen: Boolean = false, replace: Boolean = false, ask: Boolean = true, close: Boolean = false) =
        MiniLeave.decide(fromLauncher, keepsOpen, replace, ask, close)

    @Test
    fun asksOnlyWhenNothingElseDecides() {
        assertEquals(MiniLeave.Action.Ask, decide())
        assertEquals("opened by another app", MiniLeave.Action.Keep, decide(fromLauncher = false))
        assertEquals("a drive going on", MiniLeave.Action.Keep, decide(keepsOpen = true, ask = true))
        assertEquals("recents replace Android's", MiniLeave.Action.Keep, decide(replace = true))
    }

    @Test
    fun savedAnswerIsUsedWhenNotAsking() {
        assertEquals(MiniLeave.Action.Close, decide(ask = false, close = true))
        assertEquals(MiniLeave.Action.Keep, decide(ask = false, close = false))
        assertEquals("a drive is never closed", MiniLeave.Action.Keep, decide(keepsOpen = true, ask = false, close = true))
    }

    @Test
    fun leftAppIsGivenOnceAndNotWhenStale() {
        OpenMiniApps.takeLeft(now = 10_000)
        assertNull(OpenMiniApps.takeLeft(now = 10_000))
        OpenMiniApps.leftNow("notes", now = 1_000)
        assertNull("not open", OpenMiniApps.takeLeft(now = 1_500))
    }
}
