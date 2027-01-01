package com.metrowin.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.SafeStart
import com.metrowin.launcher.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreCacheTest {
    /** The app reads the settings on a thread of its own when it starts: it must be done before a test writes them. */
    @org.junit.Before
    fun appIsUp() {
        androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        Thread.getAllStackTraces().keys.filter { it.name == "settings-warm" }.forEach { it.join() }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()

    // A crash of an earlier test may have left the safe mode on, which answers with new default settings each time.
    @Before
    fun calm() {
        SafeStart.leave(context)
        SafeStart.init(context)
    }

    @Test
    fun loadDecodesOnceUntilTheNextSave() {
        val store = SettingsStore.of(context)
        store.save(LauncherSettings(tileColumns = 6))
        val first = store.load()
        assertSame(first, store.load())
        assertSame(first, SettingsStore(context).load())
        store.save(LauncherSettings(tileColumns = 4))
        assertEquals(4, store.load().tileColumns)
    }
}
