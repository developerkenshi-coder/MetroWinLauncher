package com.metrowin.launcher.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.metrowin.launcher.R
import com.metrowin.launcher.model.AppItem

/** Where the apps of the phone came from, as chips for the lists of the app list (F375, F389, F390). */
object AppOrigins {
    /** The apps of stores of the F-Droid family: when one of them put an app on the phone, it came from F-Droid. */
    val FDROID_CLIENTS = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.machiav3lli.fdroid", "com.looker.droidify", "in.sunilpaulmathew.izzyondroid")
    private val PLAY = setOf("com.android.vending")

    const val FDROID = "origin:fdroid"
    const val PLAY_ID = "origin:play"
    const val OWN = "origin:metrowin"
    const val OTHER = "origin:other"
    const val UPDATES = "origin:fdupdates"

    /** The lists an app belongs to, by who installed it: [installer] is the package that did, [fromHere] that it came through the F-Droid page of the launcher. */
    fun listsOf(installer: String?, own: String, fromHere: Boolean): Set<String> = buildSet {
        when {
            installer in FDROID_CLIENTS -> add(FDROID)
            installer == own -> { add(OWN); if (fromHere) add(FDROID) }
            installer in PLAY -> add(PLAY_ID)
            else -> add(OTHER)
        }
    }

    /** Blocking (asks Android for each app). The lists that have an app, plus one for the updates waiting in F-Droid; none when nothing is known. */
    fun lists(context: Context, items: List<AppItem>, fromHere: Set<String>, updates: Set<String>): List<com.metrowin.launcher.data.AppList> {
        val own = context.packageName
        val by = HashMap<String, MutableSet<String>>()
        val pm = context.packageManager
        items.forEach { item ->
            val pkg = item.packageName ?: return@forEach
            if (item.pinOnly) return@forEach
            val installer = runCatching {
                if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).let { it.installingPackageName ?: it.initiatingPackageName } else @Suppress("DEPRECATION") pm.getInstallerPackageName(pkg)
            }.getOrNull()
            listsOf(installer, own, pkg in fromHere).forEach { by.getOrPut(it) { HashSet() }.add(item.id) }
            if (pkg in updates) by.getOrPut(UPDATES) { HashSet() }.add(item.id)
        }
        val names = listOf(FDROID to R.string.origin_fdroid, UPDATES to R.string.origin_fdupdates, PLAY_ID to R.string.origin_play, OWN to R.string.origin_metrowin, OTHER to R.string.origin_other)
        return names.mapNotNull { (id, label) -> by[id]?.takeIf { it.isNotEmpty() }?.let { AppList(id, context.getString(label), null, it) } }
    }
}
