package com.metrowin.launcher.recents

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.screens.ScreenshotBase
import com.metrowin.launcher.ui.apps.MenuAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cards of the recent apps: the menu of a long press, the actions for TalkBack, the keyboard, the time of use, the columns, the undo bar. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xxhdpi")
class RecentsHubTest : ScreenshotBase() {
    private val now = 1_000_000_000L
    private val entries = listOf(
        RecentEntry(RecentTasks.Card("org.a", null, now - 3 * 60_000), "Radio", todayMinutes = 75),
        RecentEntry(RecentTasks.Card("org.b", null, now - 2 * 3_600_000), "Notes"),
        RecentEntry(RecentTasks.Card("org.c", null, now - 60_000), "Maps"),
    )

    private fun draw(size: DpSize = DpSize(360.dp, 900.dp), content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        show(size = size, reduceMotion = true) { Column(Modifier.fillMaxSize()) { content() } }
        advance(500)
    }

    @Test
    fun aLongPressOpensTheMenuOfTheCardAndAnEntryDoesItsAction() {
        val done = mutableListOf<String>()
        val shownFor = mutableListOf<String>()
        draw {
            RecentsContent(
                entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, columns = 2, now = now,
                menu = { e -> shownFor += e.key; listOf(MenuAction("Lock it") { done += "lock" }, MenuAction("App info") { done += "info" }) },
            )
        }
        compose.onNodeWithTag("recents:org.a").performTouchInput { longClick() }
        advance(500)
        compose.onNodeWithTag("recents:menu").assertIsDisplayed()
        compose.onNodeWithTag("recents:menu:1").performClick()
        assertEquals(listOf("info"), done)
        assertTrue("org.a" in shownFor)
    }

    @Test
    fun withoutAMenuALongPressStillLocks() {
        val locked = mutableListOf<String>()
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, { locked += it.key }) }
        compose.onNodeWithTag("recents:org.b").performTouchInput { longClick() }
        assertEquals(listOf("org.b"), locked)
    }

    @Test
    fun aCardOffersOpenCloseAndLockToTalkBack() {
        val seen = mutableListOf<String>()
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, { seen += "open" }, { seen += "close" }, {}, {}, {}, {}, { seen += "lock" }) }
        val actions = compose.onNodeWithTag("recents:org.a").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Open", "Close", "Lock"), actions.map { it.label })
        actions.forEach { it.action() }
        assertEquals(listOf("open", "close", "lock"), seen)
    }

    @Test
    fun theKeyboardOpensClosesAndLeaves() {
        val seen = mutableListOf<String>()
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, { seen += "open ${it.key}" }, { seen += "close ${it.key}" }, {}, {}, {}, {}, onExit = { seen += "exit" }) }
        compose.onNodeWithTag("recents:org.b").requestFocus()
        compose.onNodeWithTag("recents:org.b").performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        compose.onNodeWithTag("recents:org.b").performKeyInput { keyDown(Key.Delete); keyUp(Key.Delete) }
        compose.onNodeWithTag("recents:org.b").performKeyInput { keyDown(Key.Escape); keyUp(Key.Escape) }
        assertEquals(listOf("open org.b", "close org.b", "exit"), seen)
    }

    @Test
    fun theCardSaysHowLongAgoAndTheMinutesOfTodayWhenAsked() {
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, showAge = true, now = now) }
        compose.onNodeWithText("3 min ago", substring = true).assertExists()
        compose.onNodeWithText("2 h ago", substring = true).assertExists()
        compose.onNodeWithText("1 h 15 min today", substring = true).assertExists()
    }

    @Test
    fun withoutTheSwitchesTheCardIsAsItWas() {
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, now = now) }
        compose.onNodeWithText("min ago", substring = true).assertDoesNotExist()
    }

    @Test
    fun aWideWindowPutsMoreCardsInARow() {
        draw(DpSize(900.dp, 900.dp)) { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, columns = RecentsLogic.columns(900)) }
        val tops = entries.map { compose.onNodeWithTag("recents:${it.key}").fetchSemanticsNode().boundsInRoot.top }
        assertEquals("one row", 1, tops.distinct().size)
    }

    @Test
    fun theUndoBarBringsBackTheCards() {
        var undone = 0
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, undoMessage = "Radio closed.", onUndo = { undone++ }) }
        compose.onNodeWithTag("appbar:undo").assertExists()
        compose.onNodeWithTag("appbar:undo:button").performClick()
        assertEquals(1, undone)
    }

    @Test
    fun theAppsWithAServiceInFrontAreListedAndATouchOpensTheirSettings() {
        val opened = mutableListOf<String>()
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, background = listOf(BackgroundEntry("org.sync", "Sync")), onBackground = { opened += it }) }
        compose.onNodeWithTag("recents:background").assertExists()
        compose.onNodeWithTag("recents:background:org.sync").performClick()
        assertEquals(listOf("org.sync"), opened)
    }

    @Test
    fun theMemoryLineIsShownWhenGiven() {
        draw { RecentsContent(entries, true, emptyMap(), false, true, true, {}, {}, {}, {}, {}, {}, memoryLine = "2.1 GB of memory free") }
        compose.onNodeWithTag("recents:memory").assertExists()
    }
}
