package com.metrowin.launcher

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.View
import com.metrowin.launcher.data.DisplayModeInfo
import com.metrowin.launcher.data.PowerPolicy
import com.metrowin.launcher.data.RefreshChoice
import com.metrowin.launcher.data.RefreshRate
import com.metrowin.launcher.data.CrashLog
import com.metrowin.launcher.data.PrefsMigrations
import com.metrowin.launcher.data.SafeStart
import com.metrowin.launcher.data.SettingsStore

/** Runs before any activity, service or receiver of the launcher, so no one reads a preference file that is still on an old schema. */
class MetroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.metrowin.launcher.data.PerfJournal.init(java.io.File(filesDir, "perf.log"))
        PrefsMigrations.run(this)
        SafeStart.init(this)
        // The one network client: the disk copy of answers and the check that there is a connection.
        com.metrowin.launcher.data.Http.install(this)
        android.os.Handler(mainLooper).postDelayed({ SafeStart.markStable(this) }, SafeStart.QUICK_MS)
        // The newest crash is kept in a file, for the bug ticket.
        // AboutInfo.of reads the display, which an Application has none of: the version comes straight from the package.
        CrashLog.install(filesDir, onCrash = { SafeStart.recordCrash(this) }, version = runCatching { packageManager.getPackageInfo(packageName, 0).let { "${it.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it)})" } }.getOrDefault("?"))
        // The mini apps decode the settings in onCreate, before the first frame: this leaves the decoded copy ready, so they do not do it on the main thread.
        Thread({ SettingsStore.of(this).load() }, "settings-warm").start()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            // Start asks for itself (and lets the rate fall when nobody touches it); every other screen of the app asks here, or many phones keep it at 60 Hz.
            override fun onActivityResumed(activity: Activity) {
                if (activity !is MainActivity) askFastestRate(activity)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}

/** The mode the settings ask for at the resolution in use (the fastest, or 60 Hz), none while the phone is saving battery. */
private fun askFastestRate(activity: Activity) {
    val saving = activity.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    val choice = SettingsStore.of(activity).load().refreshRate
    val wanted = PowerPolicy.highRefreshRate(choice != RefreshChoice.Sixty, saving)
    val window = activity.window
    var id = 0
    if (!saving) {
        // Not activity.display: it throws when the activity is on a context of its own configuration.
        @Suppress("DEPRECATION")
        val screen = activity.windowManager.defaultDisplay ?: return
        fun android.view.Display.Mode.info() = DisplayModeInfo(
            modeId, physicalWidth, physicalHeight, refreshRate,
            if (Build.VERSION.SDK_INT >= 31) alternativeRefreshRates.toList() else emptyList(),
        )
        val current = screen.mode.info()
        val modes = screen.supportedModes.map { it.info() }
        id = (if (wanted) RefreshRate.best(current, modes) else RefreshRate.sixty(current, modes))?.id ?: return
    }
    if (window.attributes.preferredDisplayModeId != id) window.attributes = window.attributes.also { it.preferredDisplayModeId = id }
    if (Build.VERSION.SDK_INT >= 35) {
        window.decorView.requestedFrameRate = if (wanted) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }
}
