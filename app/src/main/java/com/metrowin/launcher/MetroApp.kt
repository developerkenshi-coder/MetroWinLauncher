package com.metrowin.launcher

import android.app.Application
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
    }
}
