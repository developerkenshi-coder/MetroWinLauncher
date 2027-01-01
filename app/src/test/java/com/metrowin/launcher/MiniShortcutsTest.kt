package com.metrowin.launcher

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.AppShortcuts
import com.metrowin.launcher.data.MiniShortcuts
import com.metrowin.launcher.dialer.DialerActivity
import com.metrowin.launcher.fdroid.FdroidActivity
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.systemsettings.SystemSettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiniShortcutsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun eachShortcutOfAMiniAppOpensItsOwnScreen() {
        listOf(DialerActivity::class.java, SystemSettingsActivity::class.java, FdroidActivity::class.java, NowPlayingActivity::class.java).forEach { screen ->
            val entries = MiniShortcuts.of(context, screen.name)
            assertTrue(screen.name, entries.size >= 3)
            entries.forEach { assertEquals(it.id, screen.name, MiniShortcuts.intent(context, it.id)?.component?.className) }
        }
        assertTrue(MiniShortcuts.of(context, "other.Screen").isEmpty())
    }

    @Test
    fun onlyTheLauncherAndOnlyKnownNamesAreOpenedByIt() {
        assertNotNull(AppShortcuts.ownIntent(context, context.packageName, "fd:app:org.example"))
        assertNull(AppShortcuts.ownIntent(context, "other.app", "phone:new"))
        assertNull(AppShortcuts.ownIntent(context, context.packageName, "new_note"))
        assertNull(AppShortcuts.ownIntent(context, context.packageName, "phone:nothing"))
        val history = MiniShortcuts.intent(context, "np:history")!!
        assertTrue(history.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }
}
