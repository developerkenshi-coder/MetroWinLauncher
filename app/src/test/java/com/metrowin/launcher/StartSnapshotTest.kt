package com.metrowin.launcher

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.ShortcutDef
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The copies of Start kept before a change: one every half hour at most, five at most, and putting one back keeps what was there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartSnapshotTest {
    private class Host : LayoutHost {
        var s = LauncherSettings()
        var p: List<List<StartEntry>> = listOf(listOf(Tile("a", TileSize.Medium)))
        override val settings get() = s
        override fun updateSettings(change: (LauncherSettings) -> LauncherSettings) { s = change(s) }
        override val pages get() = p
        override fun showPages(pages: List<List<StartEntry>>) { p = pages }
        override val shortcuts: List<ShortcutDef> get() = emptyList()
        override fun addShortcuts(list: List<ShortcutDef>) = Unit
        override fun itemIds() = setOf("a", "b", "c", "d", "e", "f", "g")
    }

    private fun controller(host: Host) = LayoutController(ApplicationProvider.getApplicationContext<Application>(), host)

    @Test fun oneCopyEveryHalfHourAtMostAndNoneWhenNothingChanged() {
        val host = Host()
        val c = controller(host)
        c.snapshotBeforeChange(now = 1_000_000L)
        c.snapshotBeforeChange(now = 1_000_000L + 60_000L)
        assertEquals(1, c.snapshots.value.size)
        host.p = listOf(listOf(Tile("b", TileSize.Small)))
        c.snapshotBeforeChange(now = 1_000_000L + 31 * 60_000L)
        assertEquals(2, c.snapshots.value.size)
        c.snapshotBeforeChange(now = 1_000_000L + 100 * 60_000L)
        assertEquals("the same Start is not copied twice", 2, c.snapshots.value.size)
    }

    @Test fun onlyTheLastFiveStayAndARestoreKeepsWhatWasThere() {
        val host = Host()
        val c = controller(host)
        "bcdefg".forEachIndexed { i, id ->
            host.p = listOf(listOf(Tile(id.toString(), TileSize.Small)))
            c.snapshotBeforeChange(now = (i + 1) * 3_600_000L)
        }
        assertEquals(5, c.snapshots.value.size)
        val oldest = c.snapshots.value.last()
        host.p = listOf(listOf(Tile("a", TileSize.Wide)))
        assertTrue(c.restoreSnapshot(oldest.id))
        assertEquals("c", host.p[0][0].id)
        assertTrue("what was there is kept as a copy", c.snapshots.value.size == 5 && c.snapshots.value.first().pages.contains("a"))
        assertFalse(c.restoreSnapshot("gone"))
    }

    @Test fun theNextLayoutGoesRoundAndSaysNothingWhenThereAreNone() {
        val host = Host()
        val c = controller(host)
        assertNull(c.nextLayout())
        c.saveLayout("Home")
        host.p = listOf(listOf(Tile("b", TileSize.Small)))
        c.saveLayout("Work")
        assertEquals("Home", c.nextLayout())
        assertEquals("Work", c.nextLayout())
    }
}
