package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.notifications.NotifAlertOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotifAlertOptionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun anAppPlaysItsOwnSoundAndTheOthersThePlainOne() {
        NotifAlertOptions.setSound(context, "content://tone/all")
        NotifAlertOptions.setAppSound(context, "chat", NotifAlertOptions.SILENT)
        NotifAlertOptions.setAppSound(context, "mail", "content://tone/mail")
        assertEquals(NotifAlertOptions.SILENT, NotifAlertOptions.soundFor(context, "chat"))
        assertEquals("content://tone/mail", NotifAlertOptions.soundFor(context, "mail"))
        assertEquals("content://tone/all", NotifAlertOptions.soundFor(context, "other"))
        NotifAlertOptions.setAppSound(context, "chat", null)
        assertEquals("taking its choice away gives the app the sound for all", "content://tone/all", NotifAlertOptions.soundFor(context, "chat"))
    }

    @Test
    fun theVibrationChoicesStayInRangeAndAreOnByDefault() {
        assertTrue(NotifAlertOptions.vibrates(context))
        NotifAlertOptions.setStrength(context, 9)
        NotifAlertOptions.setLength(context, -3)
        assertEquals(2, NotifAlertOptions.strength(context))
        assertEquals(0, NotifAlertOptions.length(context))
        assertTrue(NotifAlertOptions.LENGTHS_MS.toList() == NotifAlertOptions.LENGTHS_MS.sorted() && NotifAlertOptions.AMPLITUDES.toList() == NotifAlertOptions.AMPLITUDES.sorted())
    }

    @Test
    fun aBrokenListOfAppSoundsIsEmptyNotACrash() {
        assertEquals(emptyMap<String, String>(), NotifAlertOptions.parse("{not json"))
        assertEquals(emptyMap<String, String>(), NotifAlertOptions.parse(null))
    }
}
