package com.metrowin.launcher

import com.metrowin.launcher.maps.MapsStyle
import com.metrowin.launcher.maps.Nearby
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The palette, the scale of type and the contrast of Maps (MG94, MG95, MG96): one place, and the rules it must keep. */
class MapsStyleTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test
    fun theColorsAreTheSystemColorsOfWindowsPhone() {
        assertEquals(0xFF0050EF.toInt(), MapsStyle.Cobalt)
        assertEquals(0xFFE51400.toInt(), MapsStyle.Red)
        assertEquals(0xFFFA6800.toInt(), MapsStyle.Orange)
        assertEquals(MapsStyle.ALL.size, MapsStyle.ALL.toSet().size)
        assertTrue(MapsStyle.ALL.all { (it ushr 24) == 0xFF })
    }

    @Test
    fun blackOrWhiteReadsOnEveryColorOfThePalette() {
        MapsStyle.ALL.forEach { c ->
            val ink = MapsStyle.ink(c)
            assertTrue("ink on #${Integer.toHexString(c)} is ${MapsStyle.contrast(ink, c)}", MapsStyle.contrast(ink, c) >= 4.5f)
        }
    }

    @Test
    fun darkColorsTakeWhiteAndLightOnesBlack() {
        assertEquals(white, MapsStyle.ink(MapsStyle.Cobalt))
        assertEquals(white, MapsStyle.ink(MapsStyle.Emerald))
        assertEquals(black, MapsStyle.ink(MapsStyle.Lime))
        assertEquals(black, MapsStyle.ink(MapsStyle.Yellow))
        assertEquals(black, MapsStyle.ink(MapsStyle.Amber))
    }

    @Test
    fun theScaleOfTypeIsTheSevenSizes() {
        assertEquals(listOf(12, 14, 16, 20, 24, 32, 42), MapsStyle.SCALE.toList())
        assertEquals(16, MapsStyle.snap(17))
        assertEquals(20, MapsStyle.snap(19))
        assertEquals(32, MapsStyle.snap(34))
        assertEquals(12, MapsStyle.snap(5))
        assertEquals(42, MapsStyle.snap(80))
    }

    @Test
    fun aFingerNeeds48dp() = assertEquals(48, MapsStyle.TOUCH_DP)

    @Test
    fun everyKindOfPlaceHasAColorAndAlineKeepsItsOwn() {
        Nearby.entries.forEach { n -> assertNotEquals("${n.kind} has a color", 0, MapsStyle.kindColor(n.kind, 0)) }
        assertEquals(MapsStyle.Cobalt, MapsStyle.kindColor("something else"))
        assertEquals(MapsStyle.lineColor("M3"), MapsStyle.lineColor("M3"))
        assertTrue(MapsStyle.lineColor("85") in MapsStyle.ALL)
    }
}
