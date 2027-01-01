package com.metrowin.launcher

import com.metrowin.launcher.photos.CollageMath
import com.metrowin.launcher.photos.CollageModel
import com.metrowin.launcher.photos.CollageShape
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCollageTest {
    private fun area(c: FloatArray) = (c[2] - c[0]) * (c[3] - c[1])

    @Test
    fun everyModelFillsTheWholeCollageWithoutOverlap() {
        for (model in CollageModel.entries) for (n in 2..9) {
            val cells = CollageMath.cells(n, model)
            assertEquals("$model $n", n, cells.size)
            assertEquals("$model $n", 1f, cells.sumOf { area(it).toDouble() }.toFloat(), 0.001f)
            cells.forEach { c -> assertTrue(c[0] >= 0f && c[1] >= 0f && c[2] <= 1f && c[3] <= 1f && c[2] > c[0] && c[3] > c[1]) }
        }
    }

    @Test
    fun aGridOfFiveHasTwoRowsAndTheLastOneSharesTheWidth() {
        val cells = CollageMath.cells(5, CollageModel.Grid)
        // 3 columns, 2 rows: three on top, two below, each of the last two half the width.
        assertArrayEquals(floatArrayOf(0f, 0.5f, 0.5f, 1f), cells[3], 0.001f)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f, 1f, 1f), cells[4], 0.001f)
    }

    @Test
    fun coverTakesTheMiddleWithoutStretching() {
        // A wide picture in a square cell: the middle square.
        assertArrayEquals(intArrayOf(100, 0, 300, 200), CollageMath.cover(400, 200, 50f, 50f))
        // A tall picture in a wide cell: the middle band.
        assertArrayEquals(intArrayOf(0, 175, 100, 225), CollageMath.cover(100, 400, 200f, 100f))
    }

    @Test
    fun shapesKeepTheirProportions() {
        assertEquals(1000 to 1000, CollageMath.size(CollageShape.Square, 1000))
        assertEquals(750 to 1000, CollageMath.size(CollageShape.Portrait, 1000))
        assertEquals(1000 to 750, CollageMath.size(CollageShape.Landscape, 1000))
    }
}
