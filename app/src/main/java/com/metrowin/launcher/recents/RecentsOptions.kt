package com.metrowin.launcher.recents

import android.content.Context
import com.metrowin.launcher.data.Prefs

/**
 * The choices about the recent apps, in a file of their own (not in `LauncherSettings`, which has no room for more fields). The picture
 * switch of the screen is in `TaskThumbs`, in the same file.
 */
internal object RecentsOptions {
    private const val FILE = "metrowin_recents_options"
    private const val REPLACE = "replace"
    private const val LOCKED = "locked"

    /**
     * Off until the user turns it on: the recent apps of Android are told from their window by name, which was seen on one phone only (see
     * docs/progetti/recenti-avanzamento.md), and what Android shows should not change under someone who did not ask.
     */
    private const val REPLACE_DEFAULT = false

    /** The recent apps of Android are taken over: when the system opens its own, the launcher's cards open in their place. */
    fun replaceSystem(context: Context): Boolean = Prefs.open(context, FILE).getBoolean(REPLACE, REPLACE_DEFAULT)

    /** A mini app that is left asks "close or keep it open" (default); off, it does what the user chose with "do not ask again" (keeps open if none). */
    fun askOnLeave(context: Context): Boolean = Prefs.open(context, FILE).getBoolean("miniAsk", true)

    fun setAskOnLeave(context: Context, on: Boolean) = Prefs.open(context, FILE).edit().putBoolean("miniAsk", on).apply()

    /** What "do not ask again" saved: true closes the app, false keeps it open. */
    fun closeOnLeave(context: Context): Boolean = Prefs.open(context, FILE).getBoolean("miniClose", false)

    fun rememberLeave(context: Context, close: Boolean) = Prefs.open(context, FILE).edit().putBoolean("miniAsk", false).putBoolean("miniClose", close).apply()

    /** The cards the user locked (a package, or `mini:<id>`): neither the cross, a swipe nor "close all" ends them. */
    fun locked(context: Context): Set<String> = Prefs.open(context, FILE).getStringSet(LOCKED, null).orEmpty().toSet()

    fun setLocked(context: Context, key: String, on: Boolean) =
        Prefs.open(context, FILE).edit().putStringSet(LOCKED, if (on) locked(context) + key else locked(context) - key).apply()

    fun setReplaceSystem(context: Context, on: Boolean) = Prefs.open(context, FILE).edit().putBoolean(REPLACE, on).apply()

    /**
     * Whether a window of [className] is the recent apps of Android: the activity of the overview (`com.android.quickstep.RecentsActivity` of the
     * phone's own launcher, `com.android.systemui.recents.RecentsActivity` before). The caller also checks that the app is one of the system.
     */
    fun isSystemRecents(className: String?): Boolean = className != null && className.endsWith(".RecentsActivity")
}
