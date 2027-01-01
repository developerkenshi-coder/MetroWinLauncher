package com.metrowin.launcher

import androidx.compose.ui.geometry.Offset
import com.metrowin.launcher.ui.anim.Continuum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinuumTest {
    @Test
    fun aTouchedRowIsUsedOnceAndOnlyJustAfter() {
        Continuum.mark(Offset(1f, 2f), now = 100)
        assertEquals(Offset(1f, 2f), Continuum.take(now = 200))
        assertNull(Continuum.take(now = 200))
        Continuum.mark(Offset(1f, 2f), now = 100)
        assertNull(Continuum.take(now = 5_000))
    }
}
