package com.metrowin.launcher

import com.metrowin.launcher.datasense.TimePause
import com.metrowin.launcher.notifications.DigestRules
import com.metrowin.launcher.notifications.Held
import com.metrowin.launcher.systemsettings.DefaultApps
import com.metrowin.launcher.systemsettings.Page
import com.metrowin.launcher.systemsettings.SettingsLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class Group10aTest {
    @Test
    fun theChooserOfAndroidIsNotADefaultApp() {
        assertNull(DefaultApps.real("android"))
        assertNull(DefaultApps.real(null))
        assertNull(DefaultApps.real(" "))
        assertEquals("org.mozilla.fennec_fdroid", DefaultApps.real("org.mozilla.fennec_fdroid"))
    }

    @Test
    fun theDefaultAppsPageIsOneOfTheMorePages() {
        assertTrue(Page.Defaults in SettingsLogic.pages(reduced = false, more = true))
        assertFalse(Page.Defaults in SettingsLogic.pages(reduced = false, more = false))
        assertFalse(Page.Defaults in SettingsLogic.pages(reduced = true, more = true))
    }

    @Test
    fun aGoalOfTimeIsReachedAtTheMinute() {
        assertFalse(TimePause.reached(null, 10 * 60_000L))
        assertFalse(TimePause.reached(0L, 10 * 60_000L))
        assertFalse(TimePause.reached(30L, 30 * 60_000L - 1))
        assertTrue(TimePause.reached(30L, 30 * 60_000L))
        assertTrue(TimePause.reached(30L, 90 * 60_000L))
    }

    @Test
    fun theSummaryComesAtTheNextChosenHour() {
        val at = LocalDateTime.of(2026, 12, 14, 10, 30)
        assertEquals(LocalDateTime.of(2026, 12, 14, 18, 0), DigestRules.nextAt(at, listOf(18, 8)))
        assertEquals(LocalDateTime.of(2026, 12, 15, 8, 0), DigestRules.nextAt(at.withHour(19), listOf(18, 8)))
        // The hour that is striking now is over: the next one is tomorrow's.
        assertEquals(LocalDateTime.of(2026, 12, 15, 8, 0), DigestRules.nextAt(LocalDateTime.of(2026, 12, 14, 8, 0), listOf(8)))
        assertNull(DigestRules.nextAt(at, emptyList()))
        assertNull(DigestRules.nextAt(at, listOf(24, -1)))
    }

    @Test
    fun heldNotificationsAreKeyedCountedAndBounded() {
        var held = emptyList<Held>()
        held = DigestRules.hold(held, Held("k1", "chat"))
        held = DigestRules.hold(held, Held("k2", "chat"))
        held = DigestRules.hold(held, Held("k3", "mail"))
        // The same key again is an update, not another notification.
        held = DigestRules.hold(held, Held("k1", "chat"))
        assertEquals(listOf("chat" to 2, "mail" to 1), DigestRules.groups(held))
        assertEquals(held, DigestRules.decode(DigestRules.encode(held)))
        assertTrue(DigestRules.decode("not json").isEmpty())
        var many = emptyList<Held>()
        repeat(DigestRules.MAX_HELD + 50) { many = DigestRules.hold(many, Held("k$it", "app")) }
        assertEquals(DigestRules.MAX_HELD, many.size)
        assertEquals("k${DigestRules.MAX_HELD + 49}", many.last().key)
    }
}
