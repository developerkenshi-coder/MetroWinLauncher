package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sentences of Maps that count something say "1 place" and "5 places" in each language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsPluralsTest {
    private fun q(id: Int, n: Int) = ApplicationProvider.getApplicationContext<Context>().resources.getQuantityString(id, n, n)

    @Test @Config(qualifiers = "en") fun english() {
        assertEquals("1 place", q(com.metrowin.launcher.R.plurals.mp2_results, 1))
        assertEquals("5 places", q(com.metrowin.launcher.R.plurals.mp2_results, 5))
        assertEquals("1 old tile removed.", q(com.metrowin.launcher.R.plurals.mp_cache_old_done, 1))
    }

    @Test @Config(qualifiers = "it") fun italian() {
        assertEquals("1 luogo", q(com.metrowin.launcher.R.plurals.mp2_results, 1))
        assertEquals("5 luoghi", q(com.metrowin.launcher.R.plurals.mp2_results, 5))
        assertEquals("1 traccia importata.", q(com.metrowin.launcher.R.plurals.mp4_imported_tracks, 1))
        assertEquals("2 tracce importate.", q(com.metrowin.launcher.R.plurals.mp4_imported_tracks, 2))
    }

    @Test @Config(qualifiers = "de") fun german() {
        assertEquals("1 Abbiegung", q(com.metrowin.launcher.R.plurals.mp3_cmp_turns, 1))
        assertEquals("3 Abbiegungen", q(com.metrowin.launcher.R.plurals.mp3_cmp_turns, 3))
    }

    @Test @Config(qualifiers = "fr") fun french() {
        assertEquals("1 ligne", q(com.metrowin.launcher.R.plurals.mp12_company_lines, 1))
        assertEquals("4 lignes", q(com.metrowin.launcher.R.plurals.mp12_company_lines, 4))
    }

    @Test @Config(qualifiers = "es") fun spanish() {
        assertEquals("1 lugar importado.", q(com.metrowin.launcher.R.plurals.mp_imported_places, 1))
        assertEquals("3 lugares importados.", q(com.metrowin.launcher.R.plurals.mp_imported_places, 3))
    }

    @Test @Config(qualifiers = "pt") fun portuguese() {
        assertEquals("1 viagem retirada: uma linha não é acessível em cadeira de rodas", q(com.metrowin.launcher.R.plurals.mp11_access_hidden, 1))
        assertEquals("1 curva", q(com.metrowin.launcher.R.plurals.mp3_cmp_turns, 1))
    }
}
