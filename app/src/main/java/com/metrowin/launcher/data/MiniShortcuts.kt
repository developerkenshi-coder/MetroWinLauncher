package com.metrowin.launcher.data

import android.content.Context
import android.content.Intent
import com.metrowin.launcher.R
import com.metrowin.launcher.dialer.DialerActivity
import com.metrowin.launcher.dialer.HistoryFilter
import com.metrowin.launcher.dialer.PAGE_HISTORY
import com.metrowin.launcher.dialer.PAGE_KEYPAD
import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdroidActivity
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.systemsettings.Page
import com.metrowin.launcher.systemsettings.SystemSettingsActivity

/**
 * The shortcuts of the mini apps. Android gives shortcuts only to a "main" activity, which a mini app is not, and refuses the others:
 * so none is published, the launcher makes them itself for its menu, its search and the tiles pinned from them.
 */
internal object MiniShortcuts {
    class Entry(val id: String, val label: String, val icon: Int = 0)

    /** The ones of the mini app whose activity is [className]; none for any other. Blocking for F-Droid (the apps last looked at). */
    fun of(context: Context, className: String): List<Entry> {
        fun entry(id: String, label: Int, icon: Int = 0) = Entry(id, context.getString(label), icon)
        return when (className) {
            NowPlayingActivity::class.java.name -> listOf(
                entry("np:" + NowPlayingActivity.TOGGLE, R.string.np2_shortcut_pause),
                entry("np:" + NowPlayingActivity.NEXT, R.string.np2_shortcut_next),
                entry("np:" + NowPlayingActivity.HISTORY, R.string.np2_tab_history),
            )
            DialerActivity::class.java.name -> listOf(
                entry("phone:new", R.string.phone_shortcut_new),
                entry("phone:history", R.string.dialer_tab_history),
                entry("phone:missed", R.string.dialer_filter_missed),
            )
            SystemSettingsActivity::class.java.name -> listOf(
                entry("ss:" + Page.Wifi.name, R.string.qa_wifi),
                entry("ss:" + Page.Bluetooth.name, R.string.qa_bluetooth),
                entry("ss:" + Page.Sounds.name, R.string.ss_sounds),
            )
            FdroidActivity::class.java.name -> listOf(
                entry("fd:search", R.string.fd_search, R.drawable.ic_fd_search),
                entry("fd:updates", R.string.fd_updates, R.drawable.ic_fd_updates),
                entry("fd:downloads", R.string.fd_downloads, R.drawable.ic_fd_downloads),
                entry("fd:favorites", R.string.fd_sc_favorites, R.drawable.ic_fd_favorites),
                entry("fd:updateall", R.string.fd_notif_update_all, R.drawable.ic_fd_update_all),
            ) + recent(context)
            else -> emptyList()
        }
    }

    private fun recent(context: Context): List<Entry> = runCatching {
        val store = FdStore(context)
        if (!store.on(FdOption.RecentShortcuts) || store.on(FdOption.PrivateMode)) return emptyList()
        val viewed = store.viewed().takeIf { it.isNotEmpty() } ?: return emptyList()
        FdDb(context).use { db -> viewed.mapNotNull { db.get(it) }.take(2).map { Entry("fd:app:" + it.id, it.name) } }
    }.getOrDefault(emptyList())

    /** What opens the shortcut [id]; null when it is not one of these. */
    fun intent(context: Context, id: String): Intent? {
        val what = id.substringAfter(':', "")
        fun open(activity: Class<*>, flags: Int = Intent.FLAG_ACTIVITY_CLEAR_TOP) = Intent(context, activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or flags)
        fun phone(page: Int, filter: Int = 0) = open(DialerActivity::class.java, Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("page", page).putExtra("filter", filter)
        fun fdroid() = open(FdroidActivity::class.java)
        return when (id.substringBefore(':')) {
            // The history opens a fresh page: one that is already there would stay on the tab it shows.
            "np" -> what.takeIf { it == NowPlayingActivity.TOGGLE || it == NowPlayingActivity.NEXT || it == NowPlayingActivity.HISTORY }?.let {
                open(NowPlayingActivity::class.java, if (it == NowPlayingActivity.HISTORY) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0).putExtra(NowPlayingActivity.EXTRA_COMMAND, it)
            }
            "phone" -> when (what) {
                "new" -> phone(PAGE_KEYPAD)
                "history" -> phone(PAGE_HISTORY)
                "missed" -> phone(PAGE_HISTORY, HistoryFilter.Missed.ordinal)
                else -> null
            }
            "ss" -> Page.entries.firstOrNull { it.name == what }?.let { open(SystemSettingsActivity::class.java).putExtra(SystemSettingsActivity.EXTRA_PAGE, it.name) }
            "fd" -> when {
                what == "search" -> fdroid().putExtra(FdroidActivity.EXTRA_SEARCH, true)
                what == "updates" -> fdroid().putExtra(FdroidActivity.EXTRA_PAGE, 2)
                what == "downloads" -> fdroid().putExtra(FdroidActivity.EXTRA_PAGE, 5)
                what == "favorites" -> fdroid().putExtra(FdroidActivity.EXTRA_PAGE, 4)
                what == "updateall" -> fdroid().putExtra(FdroidActivity.EXTRA_PAGE, 2).putExtra(FdroidActivity.EXTRA_UPDATE_ALL, true)
                what.startsWith("app:") -> fdroid().putExtra(FdroidActivity.EXTRA_PACKAGE, what.removePrefix("app:"))
                else -> null
            }
            else -> null
        }
    }
}
