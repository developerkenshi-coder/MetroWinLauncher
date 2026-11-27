package com.metrowin.launcher

import com.metrowin.launcher.ui.components.titleRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The big title of a panorama hub gives its room back to the sections once it has left the screen. */
class HubTitleRoomTest {
    @Test fun theFirstSectionKeepsAllTheRoom() {
        assertEquals(1f, titleRoom(0f), 0f)
        assertEquals(1f, titleRoom(0.5f), 0f)
    }

    @Test fun fromTheSecondSectionOnNothingIsKept() {
        assertEquals(0f, titleRoom(1f), 1e-5f)
        assertEquals(0f, titleRoom(3f), 0f)
        assertEquals(0f, titleRoom(6.4f), 0f)
    }

    @Test fun betweenTheTwoItShrinksWithoutJumps() {
        var last = 1f
        var p = 0.6f
        while (p <= 1.0f) { val r = titleRoom(p); assertTrue("$p $r", r <= last + 1e-6f && r in 0f..1f); last = r; p += 0.05f }
        assertEquals(0.5f, titleRoom(0.8f), 1e-6f)
    }
}
