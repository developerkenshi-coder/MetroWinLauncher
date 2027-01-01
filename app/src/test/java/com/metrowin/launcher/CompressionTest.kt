package com.metrowin.launcher

import com.metrowin.launcher.ui.anim.relax
import com.metrowin.launcher.ui.anim.squash
import org.junit.Assert.assertEquals
import org.junit.Test

class CompressionTest {
    @Test
    fun theSquashGrowsWithThePullAndStopsAtATenth() {
        assertEquals(1f, squash(0f, 1000f), 0f)
        assertEquals(0.95f, squash(200f, 1000f), 0.001f)
        assertEquals(0.95f, squash(-200f, 1000f), 0.001f)
        assertEquals(0.9f, squash(5000f, 1000f), 0.001f)
        assertEquals(1f, squash(10f, 0f), 0f)
    }

    @Test
    fun aPullIsTakenBackBeforeTheListScrolls() {
        assertEquals(-30f, relax(100f, -30f), 0f)
        assertEquals(-100f, relax(100f, -300f), 0f)
        assertEquals(0f, relax(100f, 30f), 0f)
        assertEquals(0f, relax(0f, -30f), 0f)
    }
}
