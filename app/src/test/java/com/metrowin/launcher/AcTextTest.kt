package com.metrowin.launcher

import com.metrowin.launcher.ui.actioncenter.AcOptions
import com.metrowin.launcher.ui.actioncenter.AcSlider
import com.metrowin.launcher.ui.actioncenter.AcText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AcTextTest {
    @Test
    fun codeOnlyWhenTheMessageSaysSo() {
        assertEquals("482913", AcText.code("Il tuo codice è 482913. Non condividerlo."))
        assertEquals("123456", AcText.code("Your verification code: 123-456"))
        assertNull(AcText.code("Totale 1250 € del 2026"))
    }

    @Test
    fun linkAndPhone() {
        assertEquals("https://example.com/a?b=1", AcText.link("vedi https://example.com/a?b=1."))
        assertEquals("+39 333 1234567", AcText.phone("chiama +39 333 1234567 domani"))
        assertNull(AcText.phone("il 12/03/2026 alle 10:30"))
    }

    @Test
    fun slidersKeepTheSavedOrderAndAddTheRest() {
        assertEquals(listOf(AcSlider.Torch, AcSlider.Volume, AcSlider.Ring, AcSlider.Alarm, AcSlider.Brightness), AcOptions.sliders("Torch,nope,Volume,Torch"))
    }
}
