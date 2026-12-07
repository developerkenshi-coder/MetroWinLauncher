package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupPrefs
import com.metrowin.launcher.data.NavBarOptions
import com.metrowin.launcher.data.NavBarOpts
import com.metrowin.launcher.data.NavBarStyle
import com.metrowin.launcher.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The choices of the navigation bar: the defaults are the bar the launcher always had, each choice is kept, a bad one is mended, and the backup carries them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavBarOptionsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun withNoChoiceTheBarIsWhatItAlwaysWas() {
        val o = NavBarOptions.of(context).load()
        assertEquals(NavBarOpts(), o)
        // The logo held opens the recent apps; nothing else is on.
        assertEquals(NavBarOpts.HOLD_RECENTS, o.holdAction)
        assertFalse(o.swipeApps || o.swipeUp || o.doubleEmpty || o.twoFingers || o.deadZones || o.debounce || o.sideBar || o.gestureStrip || o.recentsStrip)
        assertEquals("012", SettingsStore.of(context).navOrder())
    }

    @Test
    fun everyChoiceIsKeptAndABadOneIsMended() {
        val store = NavBarOptions.of(context)
        store.save(NavBarOpts(holdAction = NavBarOpts.LAST_APP, backHold = NavBarOpts.CLOSE_APP, swipeApps = true, glyphScale = 120, stroke = 30, nightFrom = 21, nightTo = 7, perApp = mapOf("com.example.a" to 0xFF112233.toInt(), "b" to -1), align = 2, paused = true))
        val o = store.load()
        assertEquals(NavBarOpts.LAST_APP, o.holdAction)
        assertEquals(NavBarOpts.CLOSE_APP, o.backHold)
        assertTrue(o.swipeApps && o.paused)
        assertEquals(listOf(120, 30, 21, 7, 2), listOf(o.glyphScale, o.stroke, o.nightFrom, o.nightTo, o.align))
        assertEquals(mapOf("com.example.a" to 0xFF112233.toInt(), "b" to -1), o.perApp)
        // The new ones: the triple press, the fingerprint sensor, and the sun (the place is kept as read, to a tenth of a degree).
        store.save(NavBarOpts(tripleStart = 'c', fingerprint = true, fingerUp = NavBarOpts.LAST_APP, sunNight = true, sunLat = 45.2, sunLon = 9.2))
        val n = store.load()
        assertEquals(listOf('c', NavBarOpts.LAST_APP), listOf(n.tripleStart, n.fingerUp))
        assertTrue(n.fingerprint && n.sunNight)
        assertEquals(45.2, n.sunLat, 0.001)
        assertEquals(9.2, n.sunLon, 0.001)
        assertTrue(NavBarOpts().sunLat.isNaN())
        // Out of range, or an action that is not one: back to what a choice may be.
        store.save(NavBarOpts(glyphScale = 5000, stroke = 1, veil = 0, blur = 9999, align = 7))
        val bad = store.load()
        assertEquals(listOf(NavBarOpts.GLYPH_MAX, NavBarOpts.STROKE_MIN, NavBarOpts.VEIL_MIN, NavBarOpts.BLUR_MAX, 2), listOf(bad.glyphScale, bad.stroke, bad.veil, bad.blur, bad.align))
        context.getSharedPreferences(NavBarOptions.FILE, 0).edit().putString("holdAction", "z").putString("backHold", "").commit()
        assertEquals(NavBarOpts.HOLD_RECENTS, store.load().holdAction)
        assertEquals(NavBarOpts.NOTHING, store.load().backHold)
        store.update { it.copy(paused = false) }
        assertFalse(store.load().paused)
    }

    @Test
    fun theNightIsAnyStretchOfHoursEvenOnePastMidnight() {
        assertTrue(NavBarOpts.inNight(23, 21, 7))
        assertTrue(NavBarOpts.inNight(3, 21, 7))
        assertFalse(NavBarOpts.inNight(7, 21, 7))
        assertFalse(NavBarOpts.inNight(12, 21, 7))
        assertTrue(NavBarOpts.inNight(13, 12, 18))
        assertFalse(NavBarOpts.inNight(18, 12, 18))
        // No night chosen, or an empty one: never.
        assertFalse(NavBarOpts.inNight(3, -1, -1))
        assertFalse(NavBarOpts.inNight(3, 5, 5))
    }

    @Test
    fun theColourOrderAndChoicesGoIntoTheBackupAndComeBack() {
        val store = NavBarOptions.of(context)
        store.save(NavBarOpts(pressFill = false, holdAction = '7', glyphScale = 110, perApp = mapOf("p" to 5), swipeUp = true))
        SettingsStore.of(context).setNavOrder("3012")
        SettingsStore.of(context).setNavBarStyle(NavBarStyle.Phone)
        val saved = BackupPrefs.read(context)
        context.getSharedPreferences(NavBarOptions.FILE, 0).edit().clear().commit()
        context.getSharedPreferences("metrowin", 0).edit().remove("nav_order").remove("nav_bar_style").commit()
        BackupPrefs.apply(context, BackupPrefs.decode(BackupPrefs.encode(saved)))
        val o = store.load()
        assertFalse(o.pressFill)
        assertEquals('7', o.holdAction)
        assertEquals(110, o.glyphScale)
        assertEquals(mapOf("p" to 5), o.perApp)
        assertTrue(o.swipeUp)
        assertEquals("3012", SettingsStore.of(context).navOrder())
        assertEquals(NavBarStyle.Phone, SettingsStore.of(context).navBarStyle())
        // A pause is for now: it is not in the backup.
        assertFalse("paused" in saved.keys.joinToString())
    }

    @Test
    fun theNavigationStylesAreFiveAndTheOldCodesStillRead() {
        assertEquals(listOf("auto", "light", "dark", "phone", "transparent"), NavBarStyle.entries.map { it.code })
        assertEquals(NavBarStyle.Auto, NavBarStyle.fromCode("zzz"))
        assertEquals(NavBarStyle.Transparent, NavBarStyle.fromCode("transparent"))
    }
}
