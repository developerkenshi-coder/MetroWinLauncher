package com.metrowin.launcher

import com.metrowin.launcher.photos.DocMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoDocsTest {
    @Test
    fun cornersInAnyOrderComeOutTopLeftFirstGoingRound() {
        val shuffled = floatArrayOf(0.9f, 0.9f, 0.1f, 0.2f, 0.8f, 0.1f, 0.2f, 0.95f)
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.8f, 0.1f, 0.9f, 0.9f, 0.2f, 0.95f), DocMath.ordered(shuffled), 0f)
    }

    @Test
    fun orderingKeepsAnOrderedSetAsItIs() {
        assertArrayEquals(DocMath.start(), DocMath.ordered(DocMath.start()), 0f)
    }

    @Test
    fun pageSizeFollowsTheLongerOppositeEdges() {
        // Paper that fills a 2000 x 1000 picture: a page twice as wide as tall, brought to 1000 on its longest side.
        val whole = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        assertEquals(1000 to 500, DocMath.pageSize(whole, 2000, 1000, 1000))
        // A sheet seen in perspective (top edge half the bottom one): the longer edges count, 1000 wide and 1031 tall, brought to 1000 on the longest side.
        val trapezium = floatArrayOf(0.25f, 0f, 0.75f, 0f, 1f, 1f, 0f, 1f)
        assertEquals(970 to 1000, DocMath.pageSize(trapezium, 1000, 1000, 1000))
    }
}
