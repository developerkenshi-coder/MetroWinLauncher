package com.metrowin.launcher

import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MiniApps
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every mini app is a stock app with a glyph of its own, the one recents, the list and Start draw. */
class MiniAppGlyphTest {
    @Test fun everyMiniAppHasItsOwnGlyph() {
        val glyphs = MiniApps.activities.keys.map { id -> checkNotNull(MetroCatalog.apps.firstOrNull { it.id == id }) { id }.glyph }
        assertEquals("two mini apps draw the same glyph: $glyphs", glyphs.size, glyphs.toSet().size)
    }

    @Test fun aMiniAppDoesNotShareItsGlyphWithAnAndroidApp() {
        val minis = MiniApps.activities.keys
        val shared = MetroCatalog.apps.filter { it.id !in minis }.map { it.glyph }.toSet()
        val clash = MetroCatalog.apps.filter { it.id in minis && it.glyph in shared }.map { it.id }
        assertEquals("shared with an Android app: $clash", emptyList<String>(), clash)
    }
}
