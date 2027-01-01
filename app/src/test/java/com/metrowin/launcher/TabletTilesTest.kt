package com.metrowin.launcher

import com.metrowin.launcher.data.StartEntries
import com.metrowin.launcher.data.TabletTiles
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan
import org.junit.Assert.assertEquals
import org.junit.Test

class TabletTilesTest {
    private fun resize(columns: Int, times: Int, giants: Boolean = true): List<Pair<TileSize, TileSpan?>> {
        var entries = listOf(Tile("a", TileSize.Wide) as com.metrowin.launcher.model.StartEntry)
        return (1..times).map {
            entries = StartEntries.resize(entries, "a", columns = columns, giants = giants)
            entries[0].size to entries[0].span
        }
    }

    @Test
    fun theResizeArrowGoesThroughTheGiantSizesOnAWideGrid() {
        assertEquals(
            listOf(TileSize.Large to null, TileSize.Large to TileSpan(6, 4), TileSize.Large to TileSpan(8, 4), TileSize.Small to null),
            resize(columns = 10, times = 4),
        )
        assertEquals(listOf(TileSize.Large to null, TileSize.Large to TileSpan(6, 4), TileSize.Small to null), resize(columns = 6, times = 3))
        assertEquals(listOf(TileSize.Large to null, TileSize.Small to null), resize(columns = 10, times = 2, giants = false))
    }

    @Test
    fun groupsGoSideBySideWithAColumnBetween() {
        val sizes = listOf(TileSize.Medium, TileSize.Medium, TileSize.Large, TileSize.Medium)
        val spans = listOf(null, null, TileSpan(8, 4), null)
        val bands = TabletTiles.bands(sizes, spans, listOf(false, false, true, false), base = 6)
        assertEquals(listOf(0, 7), bands.starts)
        assertEquals("the second group is as wide as its widest tile", 7 + 8, bands.columns)
        assertEquals(7, bands.layout.placements[2].col)
        assertEquals(0, bands.layout.placements[2].row)
        assertEquals(4, bands.layout.placements[3].row)
    }

    @Test
    fun aWholeGroupMovesAndTheUnnamedOneStaysFirst() {
        fun t(id: String, group: String = "") = Tile(id, TileSize.Medium, group = group)
        val entries = listOf(t("a"), t("b", "one"), t("c"), t("d", "two"))
        assertEquals(listOf("a", "d", "b", "c"), TabletTiles.moveGroup(entries, "d", "b").map { it.id })
        assertEquals(listOf("a", "d", "b", "c"), TabletTiles.moveGroup(entries, "b", "d").map { it.id })
        assertEquals("nothing goes before the unnamed group", listOf("a", "d", "b", "c"), TabletTiles.moveGroup(entries, "d", "a").map { it.id })
        assertEquals(entries, TabletTiles.moveGroup(entries, "a", "d"))
    }
}
