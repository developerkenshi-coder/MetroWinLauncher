package com.metrowin.launcher.files

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPagesTest {
    @Test
    fun theWidthOfAPageFollowsTheZoomAndNeverPassesTheCap() {
        assertEquals(1000, PdfPages.pixels(1000, 0))
        assertEquals(1500, PdfPages.pixels(1000, 1))
        assertEquals(PdfPages.MAX_WIDTH, PdfPages.pixels(1080, 3))
        assertEquals(1000, PdfPages.pixels(1000, -5))
        assertEquals(PdfPages.MAX_WIDTH, PdfPages.pixels(1000, 99))
    }
}
