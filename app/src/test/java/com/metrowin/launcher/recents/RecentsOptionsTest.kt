package com.metrowin.launcher.recents

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The choices of the recent apps: what is off at first, what is kept, and what the backup carries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentsOptionsTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun whatTouchesPrivacyBatteryOrOtherAppsIsOffAtFirst() {
        assertFalse(RecentsOptions.showToday(context))
        assertFalse(RecentsOptions.showBackground(context))
        assertFalse(RecentsOptions.miniThumbs(context))
        assertFalse(RecentsOptions.autoClose(context))
        assertFalse(RecentsOptions.sortByUse(context))
        assertFalse(RecentsOptions.replaceSystem(context))
        assertTrue(RecentsOptions.showAge(context))
        assertEquals(6, RecentsOptions.windowHours(context))
        assertEquals(12, RecentsOptions.maxCards(context))
        // The mini apps that hold personal data never get a picture until the user says so.
        assertEquals(setOf("messaging", "mail", "wallet", "photos"), RecentsOptions.miniNoThumb(context))
    }

    @Test
    fun aValueThatIsNotOneOfTheChoicesFallsBackToTheDefault() {
        RecentsOptions.setWindowHours(context, 5)
        RecentsOptions.setMaxCards(context, 7)
        assertEquals(6, RecentsOptions.windowHours(context))
        assertEquals(12, RecentsOptions.maxCards(context))
        RecentsOptions.setWindowHours(context, 24)
        RecentsOptions.setMaxCards(context, 8)
        assertEquals(24, RecentsOptions.windowHours(context))
        assertEquals(8, RecentsOptions.maxCards(context))
    }

    @Test
    fun theListsOfAppsAreKeptPerPackage() {
        RecentsOptions.setExcluded(context, "org.bank", true)
        RecentsOptions.setNoThumb(context, "org.health", true)
        RecentsOptions.setMiniNoThumb(context, "mail", false)
        assertEquals(setOf("org.bank"), RecentsOptions.excluded(context))
        assertEquals(setOf("org.health"), RecentsOptions.noThumb(context))
        assertEquals(setOf("messaging", "wallet", "photos"), RecentsOptions.miniNoThumb(context))
        RecentsOptions.setExcluded(context, "org.bank", false)
        assertTrue(RecentsOptions.excluded(context).isEmpty())
    }

    @Test
    fun theBackupCarriesTheLockTheQuestionOnLeavingAndTheNewChoices() {
        RecentsOptions.setLocked(context, "org.a", true)
        RecentsOptions.rememberLeave(context, close = true)
        RecentsOptions.setExcluded(context, "org.bank", true)
        RecentsOptions.setMaxCards(context, 24)
        RecentsOptions.setAutoClose(context, true)
        RecentsOptions.setExtraNames(context, "com.oem.Overview")
        val saved = BackupPrefs.read(context)
        val file = "metrowin_recents_options"
        assertEquals(listOf("org.a"), saved["$file:locked"])
        assertEquals(false, saved["$file:miniAsk"])
        assertEquals(true, saved["$file:miniClose"])
        assertEquals(listOf("org.bank"), saved["$file:excluded"])
        assertEquals(24, saved["$file:maxCards"])
        assertEquals(true, saved["$file:autoClose"])
        assertEquals("com.oem.Overview", saved["$file:names"])
        context.getSharedPreferences(file, 0).edit().clear().commit()
        BackupPrefs.apply(context, saved)
        assertEquals(setOf("org.a"), RecentsOptions.locked(context))
        assertTrue(RecentsOptions.closeOnLeave(context))
        assertEquals(24, RecentsOptions.maxCards(context))
        assertEquals(setOf("com.oem.Overview"), RecentsOptions.extraNames(context))
    }
}
