package com.metrowin.launcher.fdroid

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.metrowin.launcher.R

/**
 * The quick actions of the F-Droid icon, in the menu of the app list of the launcher (it shows the shortcuts an app publishes, filtered to this
 * mini app, see `AppShortcuts`): search, updates and downloads always, each with a small icon (FG95), and with the switch on the last two apps looked at (F128, F258, F366).
 */
object FdShortcuts {
    fun publish(context: Context, store: FdStore, db: FdDb) {
        val home = ComponentName(context, FdroidActivity::class.java)
        fun make(id: String, label: String, rank: Int, icon: Int = 0, extras: Intent.() -> Unit) = ShortcutInfoCompat.Builder(context, id).setShortLabel(label).setActivity(home).setRank(rank).apply { if (icon != 0) setIcon(IconCompat.createWithResource(context, icon)) }
            .setIntent(Intent(Intent.ACTION_VIEW).setComponent(home).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(extras)).build()
        val list = ArrayList<ShortcutInfoCompat>()
        list += make("fd:search", context.getString(R.string.fd_search), 0, R.drawable.ic_fd_search) { putExtra(FdroidActivity.EXTRA_SEARCH, true) }
        list += make("fd:updates", context.getString(R.string.fd_updates), 1, R.drawable.ic_fd_updates) { putExtra(FdroidActivity.EXTRA_PAGE, 2) }
        list += make("fd:downloads", context.getString(R.string.fd_downloads), 2, R.drawable.ic_fd_downloads) { putExtra(FdroidActivity.EXTRA_PAGE, 5) }
        if (store.on(FdOption.RecentShortcuts) && !store.on(FdOption.PrivateMode)) {
            store.viewed().mapNotNull { id -> db.get(id) }.take(2).forEachIndexed { i, a -> list += make("fd:app:" + a.id, a.name, 3 + i) { putExtra(FdroidActivity.EXTRA_PACKAGE, a.id) } }
        }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, list) }
    }
}
