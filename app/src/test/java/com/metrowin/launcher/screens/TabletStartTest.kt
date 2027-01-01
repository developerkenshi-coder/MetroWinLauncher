package com.metrowin.launcher.screens

import com.metrowin.launcher.ui.tablet.DockBar
import com.metrowin.launcher.data.DockSide
import com.metrowin.launcher.data.DockEntry
import com.metrowin.launcher.R
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.LiveTileData
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.model.LiveKind
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan
import com.metrowin.launcher.todo.TodoStore
import com.metrowin.launcher.todo.Todos
import com.metrowin.launcher.ui.start.AppCell
import com.metrowin.launcher.ui.start.StartActions
import com.metrowin.launcher.ui.start.StartScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Start on a tablet: groups side by side, the overview of the groups, the rich face of a giant tile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class TabletStartTest : ScreenshotBase() {
    private val items = ('A'..'C').map { AppItem("$it", "App $it", Launch.Action("x")) }

    private fun start(cells: List<AppCell>) = show(size = DpSize(1280.dp, 800.dp)) {
        StartScreen(
            cells = cells, live = LiveTileData(), badges = emptyMap(), columns = 12, background = null,
            enterToken = 0, exitRequest = null, editingKey = null, scrollState = rememberScrollState(),
            actions = StartActions(
                onClick = {}, onLongClick = {}, onUnpin = {}, onResize = {}, onRename = {},
                onMove = { _, _ -> }, onMerge = { _, _ -> }, onBackgroundTap = {}, onNextPage = {},
            ),
            bands = true,
        )
    }

    private fun left(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot

    @Test
    fun theSecondGroupSitsBesideTheFirstAndATouchOnItsTitleShowsThemAll() {
        start(items.mapIndexed { i, item -> AppCell(Tile(item.id, TileSize.Medium, group = if (i == 2) "work" else ""), item) })
        advance(2_500)
        assertTrue("beside, not below", left("tile:C").x > left("tile:B").x)
        assertEquals(left("tile:A").y, left("tile:C").y, 1f)
        compose.onNodeWithTag("group:work").performClick()
        advance(500)
        compose.onNodeWithTag("groups:overview").assertExists()
        compose.onNodeWithTag("overview:1").assertExists()
    }

    @Test
    fun aGiantTodoTileTicksAnItem() {
        val store = TodoStore(context)
        store.save(Todos.add(emptyList(), "milk", now = System.currentTimeMillis(), id = 1L))
        val todo = AppItem("stock:todo", "Todo", Launch.Action("x"), live = LiveKind.Todo)
        start(listOf(AppCell(Tile(todo.id, TileSize.Large, span = TileSpan(8, 4)), todo)))
        advance(2_500)
        // The list is read off the main thread.
        compose.waitUntil(5_000) { advance(100); compose.onAllNodesWithTag("big:tick:1", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("big:tick:1", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { advance(100); store.load().single().done }
    }

    @Test
    fun theDockPairsTwoAppsAfterALongPressAndATouch() {
        val entries = mutableStateOf<List<DockEntry>>(listOf(DockEntry.App("A"), DockEntry.App("B")))
        var opened = ""
        show(size = DpSize(1280.dp, 800.dp)) {
            DockBar(
                DockSide.Bottom, entries.value, recents = listOf("C"), app = { id -> items.firstOrNull { it.id == id } },
                onOpen = { opened = it.id }, onPair = { a, b -> opened = a.id + b.id }, onChange = { entries.value = it },
            )
        }
        advance(500)
        compose.onNodeWithTag("dock:recent:C").performClick()
        advance(200)
        assertEquals("C", opened)
        compose.onNodeWithTag("dock:0").performTouchInput { longClick() }
        advance(500)
        compose.onNodeWithText(context.getString(R.string.tablet_dock_pair)).performClick()
        advance(500)
        compose.onNodeWithTag("dock:1").performClick()
        advance(500)
        assertEquals(listOf(DockEntry.Pair("B", "A")), entries.value)
        compose.onNodeWithTag("dock:0").performClick()
        advance(200)
        assertEquals("BA", opened)
    }
}
