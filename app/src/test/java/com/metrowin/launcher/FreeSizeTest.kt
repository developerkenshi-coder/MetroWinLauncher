package com.metrowin.launcher

import com.metrowin.launcher.data.Placement
import com.metrowin.launcher.data.StartEntries
import com.metrowin.launcher.data.TileCodec
import com.metrowin.launcher.data.TileGrid
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FreeSizeTest {
    private val tiles = listOf(Tile("a", TileSize.Medium), Tile("b", TileSize.Medium))

    @Test fun `a stretched tile is kept, saved and read back`() {
        val made = StartEntries.setSpan(tiles, "a", 3, 5, columns = 4)
        assertEquals(TileSpan(3, 5), made[0].span)
        assertEquals(TileSize.Medium, made[0].size)
        assertEquals(made, TileCodec.decode(TileCodec.encode(made)))
    }

    @Test fun `one of the four sizes is kept as that size`() {
        val made = StartEntries.setSpan(tiles, "a", 4, 2, columns = 4)
        assertNull(made[0].span)
        assertEquals(TileSize.Wide, made[0].size)
    }

    @Test fun `no wider than the screen, a strip wears the small face, the arrow goes back to the sizes`() {
        val made = StartEntries.setSpan(tiles, "a", 20, 1, columns = 4)
        assertEquals(TileSpan(4, 1), made[0].span)
        assertEquals(TileSize.Small, made[0].size)
        assertNull(StartEntries.resize(made, "a")[0].span)
    }

    @Test fun `the grid gives a stretched tile its cells`() {
        val sizes = listOf(TileSize.Medium, TileSize.Medium)
        val layout = TileGrid.place(sizes, 4, spans = listOf(TileSpan(3, 3), null))
        assertEquals(Placement(0, 0, 3, 3), layout.placements[0])
        assertEquals(Placement(0, 4, 2, 2), layout.placements[1])
        // On a narrower grid than it was made on, it takes all the width.
        assertEquals(4, TileGrid.place(sizes, 4, spans = listOf(TileSpan(6, 2), null)).placements[0].cols)
    }
}
