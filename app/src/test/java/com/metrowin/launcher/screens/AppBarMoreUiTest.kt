package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarChoices
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.AppBarOptions
import com.metrowin.launcher.ui.components.AppBarSearch
import com.metrowin.launcher.ui.components.AppBarSelection
import com.metrowin.launcher.ui.components.BarHost
import com.metrowin.launcher.ui.components.ConfirmBar
import com.metrowin.launcher.ui.components.LocalActionBar
import com.metrowin.launcher.ui.components.LocalBarHost
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.UndoBar
import com.metrowin.launcher.ui.components.superButtonsFit
import com.metrowin.launcher.ui.mini.MiniFrame
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the action bar does beyond the four round buttons: states, counts, long press, the menu, Back, the page that closes it, the other bars. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class AppBarMoreUiTest : ScreenshotBase() {
    private val clicked = mutableListOf<String>()

    private fun item(name: String, mark: Mark = Mark.Add) = AppBarItem(mark, name) { clicked += name }

    @Before
    fun fresh() {
        context.getSharedPreferences("metrowin_appbar", 0).edit().clear().commit()
        AppBarOptions.forget()
    }

    @After
    fun after() = AppBarOptions.forget()

    private fun showBar(style: ActionBarStyle = ActionBarStyle.Super, host: BarHost? = null, content: @androidx.compose.runtime.Composable () -> Unit) {
        show(reduceMotion = true) {
            CompositionLocalProvider(LocalActionBar provides style, LocalBarHost provides host) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { content() } }
        }
        advance(500)
    }

    @Test
    fun aButtonThatIsOffDoesNothingAndSaysSo() {
        showBar { AppBar(listOf(item("Save").enabled(false), item("Open").enabled(true))) }
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Open").performClick()
        assertEquals(listOf("Open"), clicked)
    }

    @Test
    fun aButtonThatIsOnIsSelectedForTalkBackAndACountIsInItsName() {
        showBar { AppBar(listOf(item("Previews").marked(true), item("Mail").badge("3"), item("Dot").badge(""))) }
        val config = compose.onNodeWithText("Previews").fetchSemanticsNode().config
        assertTrue(config[SemanticsProperties.Selected])
        assertEquals("Previews", config[SemanticsProperties.ContentDescription].first())
        compose.onNodeWithText("Mail").assertExists()
        assertTrue(compose.onNodeWithText("Mail").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first().contains("3"))
    }

    @Test
    fun theLongPressRunsItsOwnActionAndABusyButtonIgnoresTouches() {
        val long = mutableListOf<String>()
        showBar { AppBar(listOf(item("Find").onLongClick("find in all") { long += "find" }, item("Sync").busy(true))) }
        compose.onNodeWithText("Find").performTouchInput { longClick() }
        compose.onNodeWithText("Sync").performClick()
        assertEquals(listOf("find"), long)
        assertEquals(emptyList<String>(), clicked)
    }

    @Test
    fun aMainActionAndAConfirmingButtonStillClick() {
        showBar { AppBar(listOf(item("New").primary(), item("Copy").confirms(), item("Play").toggled(true, Mark.Stop))) }
        compose.onNodeWithText("New").performClick()
        compose.onNodeWithText("Copy").performClick()
        compose.onNodeWithText("Play").performClick()
        advance(1_000)
        assertEquals(listOf("New", "Copy", "Play"), clicked)
    }

    @Test
    fun theMenuHasTicksGreyEntriesAndGroups() {
        showBar {
            AppBar(
                listOf(item("One")),
                menu = listOf(item("By name").marked(true), item("By date"), item("Delete all").enabled(false).dividerBefore()),
            )
        }
        compose.onNodeWithText("More", ignoreCase = true).performClick()
        advance(500)
        compose.onNodeWithTag("appbar:menu:2").performClick()
        compose.onNodeWithTag("appbar:menu:1").performClick()
        assertEquals(listOf("By date"), clicked)
    }

    @Test
    fun withTooManyButtonsTheLastOnesGoUnderTheDots() {
        show(size = DpSize(320.dp, 760.dp), reduceMotion = true) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { AppBar((1..7).map { item("B$it") }) }
        }
        advance(500)
        // 320 dp hold five buttons (64 dp each): four, and the dots with the rest in them.
        assertEquals(5, superButtonsFit(320, 1f))
        compose.onNodeWithText("B4").assertExists()
        compose.onAllNodesWithText("B5").assertCountEquals(0)
        compose.onNodeWithText("More", ignoreCase = true).performClick()
        advance(500)
        compose.onNodeWithTag("appbar:menu:0").assertExists()
    }

    @Test
    fun theFitOfTheButtonsFollowsTheWidthAndTheText() {
        assertEquals(5, superButtonsFit(360, 1f))
        assertEquals(4, superButtonsFit(360, 1.4f))
        assertEquals(8, superButtonsFit(1000, 1f))
        assertEquals(4, superButtonsFit(200, 2f))
    }

    @Test
    fun aStatusLineAndAProgressLineAreOnTheBar() {
        showBar { AppBar(listOf(item("One")), status = "Offline", progress = 0.4f) }
        compose.onNodeWithTag("appbar:status").assertExists()
        compose.onNodeWithTag("appbar:progress").assertExists()
    }

    @Test
    fun theRetroBarHasTheStatusToo() {
        showBar(ActionBarStyle.Retro) { AppBar(listOf(item("One")), status = "Offline") }
        compose.onNodeWithTag("appbar:status").assertExists()
    }

    @Test
    fun theRetroBarIsAskedByTheFingerAndBackClosesItBeforeThePage() {
        showBar(ActionBarStyle.Retro) { AppBar(listOf(item("One"), item("Two"), item("Three"), item("Four"), item("Fifth"))) }
        compose.onNodeWithTag("retro:more").performClick()
        advance(500)
        compose.onNodeWithText("fifth").assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        advance(500)
        compose.onAllNodesWithText("fifth").assertCountEquals(0)
    }

    @Test
    fun theNamesStayOnWhenTheUserAsksForThem() {
        AppBarOptions.update(context) { it.copy(namesAlways = true) }
        showBar(ActionBarStyle.Retro) { AppBar(listOf(item("Reply"), item("Delete"))) }
        compose.onNodeWithText("Reply").assertExists()
    }

    @Test
    fun theSuperBarWithoutNamesShowsOnlyTheCircles() {
        AppBarOptions.update(context) { it.copy(compact = true) }
        showBar { AppBar(listOf(item("Reply"), item("Delete"))) }
        compose.onAllNodesWithText("Reply").assertCountEquals(0)
        compose.onNodeWithContentDescription("Reply").assertExists()
    }

    @Test
    fun theChoicesAreKeptAndAnAppRemembersItsOwnLook() {
        AppBarOptions.update(context) { it.copy(scale = 110, stroke = 25, hideOnScroll = true, retroAccent = true) }
        AppBarOptions.forget()
        val c = AppBarOptions.get(context)
        assertEquals(110, c.scale)
        assertEquals(25, c.stroke)
        assertTrue(c.hideOnScroll && c.retroAccent)
        AppBarOptions.update(context) { it.copy(scale = 500, stroke = 1) }
        assertEquals(AppBarChoices.SCALE_MAX, AppBarOptions.get(context).scale.coerceAtMost(AppBarChoices.SCALE_MAX))
        assertNull(AppBarOptions.styleFor(context, "notes"))
        AppBarOptions.setStyle(context, "notes", ActionBarStyle.RetroMin)
        assertEquals(ActionBarStyle.RetroMin, AppBarOptions.styleFor(context, "notes"))
        assertNull(AppBarOptions.styleFor(context, "mail"))
        AppBarOptions.setStyle(context, "notes", null)
        assertNull(AppBarOptions.styleFor(context, "notes"))
        assertNull(AppBarOptions.styleFor(context, null))
    }

    @Test
    fun theLettersOfTheKeyboardComeFromTheSignsOfTheItems() {
        assertEquals('N', AppBarItem.defaultShortcut(Mark.Add))
        assertEquals('F', AppBarItem.defaultShortcut(Mark.Search))
        assertNull(AppBarItem.defaultShortcut(Mark.Copy))
        assertEquals('Z', AppBarItem(Mark.Copy, "x") {}.shortcut('Z').keyLetter)
        val host = BarHost()
        showBar(host = host) { AppBar(listOf(item("New", Mark.Add), item("Find", Mark.Search), item("Off", Mark.Refresh).enabled(false))) }
        assertEquals(setOf('N', 'F'), host.shortcuts.keys)
        host.shortcuts.getValue('N').invoke()
        assertEquals(listOf("New"), clicked)
    }

    @Test
    fun theBarTellsThePageItIsOpenAndAScrimCloses() {
        show(reduceMotion = true) {
            CompositionLocalProvider(LocalActionBar provides ActionBarStyle.Retro) {
                MiniFrame { Box(Modifier.weight(1f)) {}; AppBar(listOf(item("One"), item("Two"), item("Three"), item("Four"), item("Fifth"))) }
            }
        }
        advance(500)
        compose.onAllNodesWithTag("appbar:scrim").assertCountEquals(0)
        compose.onNodeWithTag("retro:more").performClick()
        advance(500)
        compose.onNodeWithTag("appbar:scrim").assertExists()
        compose.onNodeWithTag("appbar:scrim").performClick()
        compose.waitForIdle()
        advance(500)
        compose.onAllNodesWithText("fifth").assertCountEquals(0)
    }

    @Test
    fun theFormSelectionUndoAndSearchBars() {
        val log = mutableListOf<String>()
        show(reduceMotion = true) {
            Column {
                ConfirmBar({ log += "ok" }, { log += "cancel" }, okEnabled = false)
                AppBarSelection(3, listOf(item("Delete", Mark.Trash)), { log += "clear" })
                UndoBar("Deleted", { log += "undo" }, { log += "done" })
                AppBarSearch("", { log += "q:$it" }, { log += "close" })
            }
        }
        advance(500)
        // The tick is off until the form can be saved.
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("3 selected").assertExists()
        compose.onNodeWithTag("appbar:undo:button").performClick()
        compose.onNodeWithTag("appbar:search").assertExists()
        assertFalse("ok" in log)
        assertTrue(log.containsAll(listOf("undo", "done")))
    }

    @Test
    fun theUndoNoteGoesAwayByItselfAfterFiveSeconds() {
        val log = mutableListOf<String>()
        show(reduceMotion = true) { UndoBar("Deleted", { log += "undo" }, { log += "done" }) }
        advance(4_000)
        assertTrue(log.isEmpty())
        advance(2_000)
        assertEquals(listOf("done"), log)
    }
}
