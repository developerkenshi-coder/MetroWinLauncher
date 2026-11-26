package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.recents.OpenMiniApps
import com.metrowin.launcher.recents.RecentsOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A locked card is kept by the phone and ended by nobody: not by the cross, a swipe or "close all". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentsLockTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun theLockIsKeptAndTakenOffPerCard() {
        assertTrue(RecentsOptions.locked(context).isEmpty())
        RecentsOptions.setLocked(context, "org.a", true)
        RecentsOptions.setLocked(context, "mini:notes", true)
        assertEquals(setOf("org.a", "mini:notes"), RecentsOptions.locked(context))
        RecentsOptions.setLocked(context, "org.a", false)
        assertEquals(setOf("mini:notes"), RecentsOptions.locked(context))
    }

    @Test
    fun closingALockedCardDoesNothingAndSaysItFailed() {
        OpenMiniApps.reset()
        RecentsOptions.setLocked(context, "org.a", true)
        RecentsOptions.setLocked(context, "mini:notes", true)
        var answers = mutableListOf<Boolean>()
        RecentTasks.close(context, RecentTasks.Card("org.a", null, 1)) { answers += it }
        RecentTasks.close(context, RecentTasks.Card(null, "notes", 1)) { answers += it }
        assertEquals(listOf(false, false), answers)
        // The app was not put on the list of the closed: it is still a card.
        assertFalse(context.getSharedPreferences("metrowin_recents", 0).contains("org.a"))
    }
}
