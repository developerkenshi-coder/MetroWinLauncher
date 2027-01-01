package com.metrowin.launcher.photos

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PhotoPrintTest {
    @Test
    fun aPictureIsFittedAndCentredInThePage() {
        assertArrayEquals(floatArrayOf(0f, 25f, 100f, 75f), PhotoPrint.fit(400, 200, 100, 100), 0.01f)
        assertArrayEquals(floatArrayOf(37.5f, 0f, 62.5f, 100f), PhotoPrint.fit(100, 400, 100, 100), 0.01f)
    }
}
