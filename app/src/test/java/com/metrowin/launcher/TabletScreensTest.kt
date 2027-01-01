package com.metrowin.launcher

import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.TabletOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Every mini app opens and draws at the two sizes of a tablet. */
@RunWith(RobolectricTestRunner::class)
class TabletScreensTest {
    private fun openEverything() {
        // A page with an endless animation would ask for frames for ever: they are handed out as the clock moves.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(100))
        // Without a storage the files screens have nothing to ask the permission for, and Robolectric throws.
        org.robolectric.shadows.ShadowEnvironment.addExternalDir("shared")
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mini = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty()
            .mapNotNull { runCatching { Class.forName(it.name) }.getOrNull() }
            .filter { com.metrowin.launcher.ui.mini.MiniActivity::class.java.isAssignableFrom(it) }
        assertTrue("the manifest lists the mini apps", mini.size > 20)
        val broken = mini.mapNotNull { type ->
            runCatching {
                @Suppress("UNCHECKED_CAST")
                val controller = Robolectric.buildActivity(type as Class<ComponentActivity>).setup()
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
                controller.pause().stop().destroy()
            }.exceptionOrNull()?.let { type.simpleName + ": " + it.stackTraceToString().lines().take(8).joinToString(" | ") }
        }
        assertEquals(emptyList<String>(), broken)
        assertTrue(TabletOptions.on)
    }

    @Test
    @Config(qualifiers = "w960dp-h600dp-land-mdpi")
    fun at960x600() = openEverything()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun at1280x800() = openEverything()

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun upright() = openEverything()
}
