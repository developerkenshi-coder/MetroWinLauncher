package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.recents.RecentsOptions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentsOptionsTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun takingOverTheRecentAppsOfAndroidIsOffUntilTheUserTurnsItOn() {
        assertFalse(RecentsOptions.replaceSystem(context))
        RecentsOptions.setReplaceSystem(context, true)
        assertTrue(RecentsOptions.replaceSystem(context))
        RecentsOptions.setReplaceSystem(context, false)
        assertFalse(RecentsOptions.replaceSystem(context))
    }

    @Test
    fun theOverviewOfAndroidIsToldByItsActivityName() {
        assertTrue(RecentsOptions.isSystemRecents("com.android.quickstep.RecentsActivity"))
        assertTrue(RecentsOptions.isSystemRecents("com.android.systemui.recents.RecentsActivity"))
        assertFalse(RecentsOptions.isSystemRecents("com.android.launcher3.Launcher"))
        assertFalse(RecentsOptions.isSystemRecents("com.example.RecentsActivityHelper"))
        assertFalse(RecentsOptions.isSystemRecents("RecentsActivity"))
        assertFalse(RecentsOptions.isSystemRecents(null))
    }
}
