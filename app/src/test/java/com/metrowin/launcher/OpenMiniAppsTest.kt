package com.metrowin.launcher

import android.app.Activity
import com.metrowin.launcher.calculator.CalculatorActivity
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.datasense.DataSenseActivity
import com.metrowin.launcher.notes.NotesActivity
import com.metrowin.launcher.recents.OpenMiniApps
import com.metrowin.launcher.recents.RecentsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The mini apps open now, as the recent apps list them: one entry each, newest first, gone when they end, and a cross that closes the right one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenMiniAppsTest {
    @After
    fun clear() = OpenMiniApps.reset()

    private fun screen(cls: Class<out Activity>): Activity = Robolectric.buildActivity(cls).get()

    @Test
    fun aMiniAppIsKnownByItsStockId() {
        assertEquals("notes", OpenMiniApps.idOf(NotesActivity::class.java))
        // The People stock app starts a hand-over screen, and the hub it starts is the one that is in front.
        assertEquals("people", OpenMiniApps.idOf(com.metrowin.launcher.people.PeopleActivity::class.java))
        // Two stock apps open the same screen: the first of them names it.
        assertEquals("datasense", OpenMiniApps.idOf(DataSenseActivity::class.java))
        // The recent apps themselves and any screen that is no mini app are never listed.
        assertNull(OpenMiniApps.idOf(RecentsActivity::class.java))
        assertNull(OpenMiniApps.idOf(Activity::class.java))
        MiniApps.activities.values.forEach { assertTrue("${it.simpleName} has an id", OpenMiniApps.idOf(it) != null) }
    }

    @Test
    fun theNewestIsFirstAndASecondVisitOfTheSameAppMovesItUp() {
        val notes = screen(NotesActivity::class.java)
        val calc = screen(CalculatorActivity::class.java)
        OpenMiniApps.resumed(notes, 10)
        OpenMiniApps.resumed(calc, 20)
        assertEquals(listOf("calculator" to 20L, "notes" to 10L), OpenMiniApps.list())
        OpenMiniApps.resumed(notes, 30)
        assertEquals(listOf("notes", "calculator"), OpenMiniApps.list().map { it.first })
        // A screen that is no mini app is ignored.
        OpenMiniApps.resumed(screen(Activity::class.java), 40)
        assertEquals(2, OpenMiniApps.list().size)
    }

    @Test
    fun anEndedAppLeavesTheListButANewerScreenOfTheSameAppStays() {
        val first = screen(NotesActivity::class.java)
        val second = screen(NotesActivity::class.java)
        OpenMiniApps.resumed(first, 10)
        OpenMiniApps.resumed(second, 20)
        // The old screen ends after the new one is in front (the app was turned): the app is still open.
        OpenMiniApps.gone(first)
        assertEquals(listOf("notes"), OpenMiniApps.list().map { it.first })
        OpenMiniApps.gone(second)
        assertTrue(OpenMiniApps.list().isEmpty())
    }

    @Test
    fun theCrossEndsTheAppAndTakesItOffTheList() {
        val notes = screen(NotesActivity::class.java)
        val calc = screen(CalculatorActivity::class.java)
        OpenMiniApps.resumed(notes, 10)
        OpenMiniApps.resumed(calc, 20)
        val ended = mutableListOf<Activity>()
        assertTrue(OpenMiniApps.close("notes") { ended += it })
        assertEquals(listOf(notes), ended)
        assertEquals(listOf("calculator"), OpenMiniApps.list().map { it.first })
        // Closed twice, or never open: nothing happens.
        assertFalse(OpenMiniApps.close("notes") { ended += it })
        assertFalse(OpenMiniApps.close("maps") { ended += it })
        assertEquals(1, ended.size)
    }

    @Test
    fun theDefaultCrossFinishesAPlainScreen() {
        // A real mini app (made, not started): the cross ends it without the page turn, and the list forgets it.
        val calc = Robolectric.buildActivity(CalculatorActivity::class.java).create().get()
        OpenMiniApps.resumed(calc, 10)
        assertTrue(OpenMiniApps.close("calculator"))
        assertTrue(calc.isFinishing)
        assertTrue(OpenMiniApps.list().isEmpty())
    }
}
