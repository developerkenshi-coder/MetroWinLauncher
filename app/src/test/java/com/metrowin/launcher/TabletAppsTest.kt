package com.metrowin.launcher

import com.metrowin.launcher.data.AppSections
import com.metrowin.launcher.data.Area
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.TabletApps
import com.metrowin.launcher.gestures.FloatingTools
import com.metrowin.launcher.gestures.MultiWindow
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.recents.RecentsLogic
import com.metrowin.launcher.ui.apps.AppListModel
import com.metrowin.launcher.ui.apps.ListRow
import com.metrowin.launcher.ui.tablet.byCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app list and the windows of a tablet: the pure rules. */
@RunWith(RobolectricTestRunner::class)
class TabletAppsTest {
    private fun app(id: String, label: String = id) = AppItem(id, label, Launch.Link(""))

    @Test
    fun theGridKeepsTheLettersAndFindsAnApp() {
        val apps = listOf(app("a1", "Aa"), app("a2", "Ab"), app("a3", "Ac"), app("b", "Ba"))
        val model = AppListModel(AppSections.group(apps), recent = listOf(apps[3]), columns = 2)
        val lines = model.rows.filterIsInstance<ListRow.Apps>().map { line -> line.group to line.items.map { it.id } }
        assertEquals(listOf("r" to listOf("b"), "" to listOf("a1", "a2"), "" to listOf("a3"), "" to listOf("b")), lines)
        assertEquals(model.headerIndex.getValue("A") + 2, model.indexOfApp("a3"))
        assertEquals("one column is the plain list", 0, AppListModel(AppSections.group(apps)).rows.count { it is ListRow.Apps })
    }

    @Test
    fun windowsCoverTheScreenWithoutLeavingIt() {
        for (n in 2..4) {
            val areas = TabletApps.areas(n, 1000, 800)
            assertEquals(n, areas.size)
            assertEquals(800_000, areas.sumOf { (it.right - it.left) * (it.bottom - it.top) })
        }
        assertEquals(Area(1, 2, 30, 40), TabletApps.decodeArea(TabletApps.encodeArea(Area(1, 2, 30, 40)), 100, 100))
        assertNull("the screen was turned", TabletApps.decodeArea("0,0,900,500", 800, 1200))
        assertNull(TabletApps.decodeArea("junk", 800, 1200))
    }

    @Test
    fun aGroupOfAppsIsAHubLink() {
        val parts = listOf("com.a/com.a.Main", "com.b/.Main")
        val uri = MiniLink.apps(parts)
        assertTrue(MiniLink.isHub(uri))
        assertEquals(parts, MiniLink.parse(uri)!!.second.split('\n'))
    }

    @Test
    fun categoriesInOrderWithTheOthersLast() {
        val apps = listOf(app("1"), app("2"), app("3"))
        val names = mapOf("1" to null, "2" to "Video", "3" to "audio")
        assertEquals(listOf("audio", "Video", "Other"), byCategory(apps, "Other") { names[it.id] }.map { it.first })
    }

    @Test
    fun cardsOfATabletAndTheSideTheyAreDraggedTo() {
        assertEquals(3, RecentsLogic.columns(1280, large = true))
        assertEquals(2, RecentsLogic.columns(800, large = true))
        assertEquals(4, RecentsLogic.columns(1280))
        assertEquals(-1, RecentsLogic.side(600f, -500f, 300f, 1000f))
        assertEquals(1, RecentsLogic.side(400f, 500f, 300f, 1000f))
        assertEquals("barely moved", 0, RecentsLogic.side(100f, 10f, 300f, 1000f))
    }

    @Test
    fun theTaskOfAWindowIsFoundInTheListOfTheShell() {
        val list = "RootTask id=1\n  taskId=746: com.android.settings/com.android.settings.Settings bounds=[0,0]\n  taskId=9: com.a/com.a.Main bounds=[1,1]"
        assertEquals("9", MultiWindow.taskOf(list, android.content.ComponentName("com.a", "com.a.Main")))
        assertEquals("746", MultiWindow.taskOf(list, android.content.ComponentName("com.android.settings", "com.android.settings.Settings")))
        assertNull(MultiWindow.taskOf(list, android.content.ComponentName("com.b", "com.b.Main")))
    }

    @Test
    fun theFloatingCalculator() {
        var text = ""
        listOf("1", "2", "+", "3", "=").forEach { text = FloatingTools.press(text, it) }
        assertEquals("15", text)
        assertEquals("1", FloatingTools.press(text, "⌫"))
        assertEquals("a wrong sum stays", "2+", FloatingTools.press("2+", "="))
        assertEquals("", FloatingTools.press("9", "C"))
    }
}
