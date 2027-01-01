package com.metrowin.launcher

import com.metrowin.launcher.data.DockEntry
import com.metrowin.launcher.data.DockRules
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.data.StartPages
import com.metrowin.launcher.data.TabletPanels
import com.metrowin.launcher.gestures.DockLaunch
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabletPanelsTest {
    private val a = DockEntry.App("app:a/A")
    private val b = DockEntry.App("app:b/B")
    private val c = DockEntry.App("app:c/C")

    @Test
    fun `the divider stays within its limits`() {
        assertEquals(TabletPanels.MIN_SPLIT, TabletPanels.clamp(0f))
        assertEquals(TabletPanels.MAX_SPLIT, TabletPanels.clamp(1f))
        assertEquals(0.5f, TabletPanels.clamp(Float.NaN))
    }

    @Test
    fun `screens stand side by side only where they fit`() {
        assertEquals(1, TabletPanels.startColumns(640f, 3))
        assertEquals(2, TabletPanels.startColumns(900f, 3))
        assertEquals(1, TabletPanels.startColumns(900f, 1))
        assertEquals(1, TabletPanels.startColumns(100f, 3))
    }

    @Test
    fun `the dock is kept as it was, and damaged lines are dropped`() {
        val entries = listOf(a, DockEntry.Pair("x", "y"), DockEntry.Group(listOf("p", "q", "r")))
        assertEquals(entries, DockRules.decode(DockRules.encode(entries)))
        assertEquals(emptyList<DockEntry>(), DockRules.decode("p\tx\nz\ty\n\nf\tone\na"))
        assertEquals(emptyList<DockEntry>(), DockRules.decode(null))
    }

    @Test
    fun `apps are added once, moved and removed`() {
        assertEquals(listOf(a), DockRules.add(listOf(a), a.id))
        assertEquals(listOf(b, a), DockRules.move(listOf(a, b), 1, -1))
        assertEquals(listOf(a, b), DockRules.move(listOf(a, b), 0, -1))
        assertEquals(listOf(b), DockRules.remove(listOf(a, b), 0))
    }

    @Test
    fun `two apps make a pair or a folder where the second one was`() {
        assertEquals(listOf(DockEntry.Pair(b.id, a.id), c), DockRules.pair(listOf(a, b, c), 0, 1))
        assertEquals(listOf(a, b), DockRules.pair(listOf(a, b), 0, 0))
        val folder = DockRules.group(listOf(a, b, c), 0, 1)
        assertEquals(listOf(DockEntry.Group(listOf(b.id, a.id)), c), folder)
        assertEquals(listOf(DockEntry.Group(listOf(b.id, a.id, c.id))), DockRules.group(folder, 1, 0))
    }

    @Test
    fun `recent apps are the ones the dock does not hold`() {
        val recents = listOf("app:a/A", "gone", "app:b/B", "app:c/C", "d", "e")
        assertEquals(listOf("app:b/B", "app:c/C", "d"), DockRules.recent(recents, listOf(a)) { it != "gone" })
    }

    @Test
    fun `only the apps of the owner are opened by component`() {
        assertNull(DockLaunch.component("stock:music"))
        assertNull(DockLaunch.component("app:a/.A@10"))
    }

    @Test
    fun `picked tiles go to the beginning or the end of their screen`() {
        val pages = listOf(listOf<StartEntry>(Tile("1", TileSize.Medium), Tile("2", TileSize.Medium), Tile("3", TileSize.Medium)))
        fun ids(p: List<List<StartEntry>>) = p[0].map { it.id }
        assertEquals(listOf("2", "1", "3"), ids(StartPages.moveToEdge(pages, setOf("2"), 0, false)))
        assertEquals(listOf("2", "1", "3"), ids(StartPages.moveToEdge(pages, setOf("1", "3"), 0, true)))
    }
}
