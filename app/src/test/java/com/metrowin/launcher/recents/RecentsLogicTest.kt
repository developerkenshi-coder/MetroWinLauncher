package com.metrowin.launcher.recents

import android.view.KeyEvent
import com.metrowin.launcher.data.RecentTasks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of the recent apps that need no screen (second batch of the hub). */
class RecentsLogicTest {
    @Test
    fun deleteClosesEscapeLeavesAndTheRestIsNothing() {
        assertEquals(RecentsLogic.KeyAction.None, RecentsLogic.key(KeyEvent.KEYCODE_ENTER))
        assertEquals(RecentsLogic.KeyAction.Close, RecentsLogic.key(KeyEvent.KEYCODE_DEL))
        assertEquals(RecentsLogic.KeyAction.Close, RecentsLogic.key(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(RecentsLogic.KeyAction.Exit, RecentsLogic.key(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(RecentsLogic.KeyAction.None, RecentsLogic.key(KeyEvent.KEYCODE_A))
    }

    @Test
    fun columnsGrowWithTheWindowAndAPhoneKeepsTwo() {
        assertEquals(2, RecentsLogic.columns(320))
        assertEquals(2, RecentsLogic.columns(411))
        assertEquals(3, RecentsLogic.columns(600))
        assertEquals(3, RecentsLogic.columns(839))
        assertEquals(4, RecentsLogic.columns(840))
    }

    @Test
    fun theAgeIsInTheUnitThatReadsBest() {
        val now = 10_000_000_000L
        assertNull(RecentsLogic.age(0L, now))
        assertEquals(RecentsLogic.Scale.Now, RecentsLogic.age(now - 30_000, now)!!.scale)
        assertEquals(RecentsLogic.Scale.Now, RecentsLogic.age(now + 5_000, now)!!.scale)
        RecentsLogic.age(now - 3 * 60_000, now)!!.let { assertEquals(RecentsLogic.Scale.Minutes, it.scale); assertEquals(3, it.count) }
        RecentsLogic.age(now - 125 * 60_000, now)!!.let { assertEquals(RecentsLogic.Scale.Hours, it.scale); assertEquals(2, it.count) }
        RecentsLogic.age(now - 50L * 3_600_000, now)!!.let { assertEquals(RecentsLogic.Scale.Days, it.scale); assertEquals(2, it.count) }
    }

    @Test
    fun closeAllSparesWhatPlaysWhatIsLockedAndADriveAndInACallThePhone() {
        val spared = RecentsLogic.spared(setOf("org.music"), inCall = true, dialer = "org.dialer", front = "org.voip")
        assertEquals(setOf("org.music", "org.dialer", "org.voip"), spared)
        assertEquals(setOf("org.music"), RecentsLogic.spared(setOf("org.music"), inCall = false, dialer = "org.dialer", front = "org.voip"))
        assertFalse(RecentsLogic.closable("org.music", hasNote = false, locked = false, spared = spared))
        assertFalse(RecentsLogic.closable("mini:maps", hasNote = true, locked = false, spared = spared))
        assertFalse(RecentsLogic.closable("org.a", hasNote = false, locked = true, spared = spared))
        assertTrue(RecentsLogic.closable("org.a", hasNote = false, locked = false, spared = spared))
    }

    @Test
    fun mostUsedFirstPutsAppsWithoutUseAfterThoseWithSomeAndKeepsTheLastUseAsTheTie() {
        val cards = listOf(
            RecentTasks.Card("org.a", null, 30), RecentTasks.Card(null, "notes", 20), RecentTasks.Card("org.b", null, 10), RecentTasks.Card("org.c", null, 5),
        )
        val sorted = RecentsLogic.byUse(cards, mapOf("org.b" to 9_000L, "org.c" to 9_000L))
        assertEquals(listOf("org.b", "org.c", "org.a", "mini:notes"), sorted.map { it.key })
    }

    @Test
    fun anAppIsIdleOnlyAfterTheHoursAndNeverWhenSpared() {
        val now = 100L * 3_600_000
        val last = mapOf("org.old" to now - 13 * 3_600_000, "org.new" to now - 2 * 3_600_000, "org.kept" to now - 30 * 3_600_000, "org.edge" to now - 12 * 3_600_000)
        assertEquals(listOf("org.edge", "org.old"), RecentsLogic.idle(last, now, 12, setOf("org.kept")))
        assertEquals(emptyList<String>(), RecentsLogic.idle(emptyMap(), now, 3, emptySet()))
    }

    @Test
    fun aServiceThatStartedAndDidNotStopIsRunning() {
        val events = listOf(
            Triple("org.a", "A1", true), Triple("org.b", "B1", true), Triple("org.a", "A1", false), Triple("org.c", "C1", true), Triple("org.c", "C2", true), Triple("org.c", "C1", false),
        )
        assertEquals(listOf("org.b", "org.c"), RecentsLogic.runningServices(events))
        assertEquals(emptyList<String>(), RecentsLogic.runningServices(emptyList()))
    }

    @Test
    fun theGainOfClosingIsNeverNegativeAndTheChoicesGoRound() {
        assertEquals(300L, RecentsLogic.gain(1_000, 1_300))
        assertEquals(0L, RecentsLogic.gain(1_000, 900))
        assertEquals(6, RecentsLogic.next(RecentsOptions.WINDOWS, 1))
        assertEquals(24, RecentsLogic.next(RecentsOptions.WINDOWS, 6))
        assertEquals(1, RecentsLogic.next(RecentsOptions.WINDOWS, 24))
        assertEquals(8, RecentsLogic.next(RecentsOptions.COUNTS, 99))
    }

    @Test
    fun aMarkedAppOrMiniAppHasNoPicture() {
        val all = mapOf("org.a" to 1, "org.b" to 2, "mini:mail" to 3, "mini:notes" to 4)
        assertEquals(mapOf("org.a" to 1, "mini:notes" to 4), RecentsLogic.pictures(all, setOf("org.b"), setOf("mail")))
    }

    @Test
    fun theNamesTheUserAddedAreSplitAndTheOverviewIsFoundByThemToo() {
        val names = RecentsOptions.names("com.oem.Overview, com.oem.Other\n\n  x.y.Z ")
        assertEquals(setOf("com.oem.Overview", "com.oem.Other", "x.y.Z"), names)
        assertTrue(RecentsOptions.isSystemRecents("com.android.quickstep.RecentsActivity"))
        assertFalse(RecentsOptions.isSystemRecents("com.oem.Overview"))
        assertTrue(RecentsOptions.isSystemRecents("com.oem.Overview", names))
        assertFalse(RecentsOptions.isSystemRecents(null, names))
    }
}
