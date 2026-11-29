package com.metrowin.launcher

import com.metrowin.launcher.ui.settings.SettingsNews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an update brought stays marked until the page that holds it has been opened. */
class SettingsNewsSeenTest {
    private val marked = setOf("gest.sleepall", "statusbar.mainsim", "apps.recent")

    @Test fun nothingSeenMeansEverythingMarked() {
        assertEquals(marked, SettingsNews.unseen(marked, emptySet()))
    }

    @Test fun openingAPageClearsOnlyItsSettings() {
        val seen = SettingsNews.afterOpening(emptySet(), marked, listOf("statusbar.mainsim", "statusbar.other"))
        assertEquals(setOf("statusbar.mainsim"), seen)
        assertEquals(setOf("gest.sleepall", "apps.recent"), SettingsNews.unseen(marked, seen))
    }

    @Test fun aPageWithNothingMarkedChangesNothing() {
        val seen = setOf("apps.recent")
        assertEquals(seen, SettingsNews.afterOpening(seen, marked, listOf("look.theme")))
    }

    @Test fun whenEverythingIsSeenNothingIsMarked() {
        var seen = emptySet<String>()
        seen = SettingsNews.afterOpening(seen, marked, listOf("gest.sleepall"))
        seen = SettingsNews.afterOpening(seen, marked, listOf("statusbar.mainsim", "apps.recent"))
        assertTrue(SettingsNews.unseen(marked, seen).isEmpty())
    }

    @Test fun everyMarkedIdIsASettingOfTheIndex() {
        val known = com.metrowin.launcher.ui.settings.SettingsIndex.entries.map { it.id }.toSet()
        assertEquals(emptySet<String>(), SettingsNews.ids - known)
    }
}
