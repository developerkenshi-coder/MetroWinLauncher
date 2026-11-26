package com.metrowin.launcher.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.metrowin.launcher.ui.theme.DefaultAccent
import com.metrowin.launcher.ui.theme.Themes
import com.metrowin.launcher.data.ThemeStyle
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the bar writes and draws is readable in every look, light and dark: the name under a button 4.5 : 1 against the bar, the ring and the sign 3 : 1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class AppBarContrastTest : ScreenshotBase() {
    private fun ratio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    @Test
    fun theNamesAndTheRingsReadOnTheBarInEveryLook() {
        val bad = mutableListOf<String>()
        for (style in ThemeStyle.entries) for (dark in listOf(true, false)) {
            val c = Themes.resolve(style, dark, DefaultAccent, null).colors
            val name = ratio(c.subtle, c.surface)
            val ring = ratio(c.foreground, c.surface)
            if (name < 4.5) bad += "$style dark=$dark: name ${"%.2f".format(name)}"
            if (ring < 3.0) bad += "$style dark=$dark: ring ${"%.2f".format(ring)}"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
