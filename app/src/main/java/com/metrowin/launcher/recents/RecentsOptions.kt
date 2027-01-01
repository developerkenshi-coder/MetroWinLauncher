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
     * Off until the user turns it on: the recent apps of Android are told from their window by name, which was seen on one phone only,
     * and what Android shows should not change under someone who did not ask.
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

    // The choices of the cards (the same file, so the backup and the reset find them with the others). Switches that show usage or touch other
    // apps are off until the user turns them on.
    private fun prefs(context: Context) = Prefs.open(context, FILE)

    private fun flag(context: Context, key: String, default: Boolean) = prefs(context).getBoolean(key, default)

    private fun setFlag(context: Context, key: String, on: Boolean) = prefs(context).edit().putBoolean(key, on).apply()

    /** How far back the cards look: 1, 6 (default) or 24 hours. */
    fun windowHours(context: Context): Int = prefs(context).getInt(WINDOW_H, 6).takeIf { it in WINDOWS } ?: 6

    fun setWindowHours(context: Context, hours: Int) = prefs(context).edit().putInt(WINDOW_H, hours).apply()

    /** How many cards at most: 8, 12 (default) or 24. */
    fun maxCards(context: Context): Int = prefs(context).getInt(MAX_CARDS, 12).takeIf { it in COUNTS } ?: 12

    fun setMaxCards(context: Context, count: Int) = prefs(context).edit().putInt(MAX_CARDS, count).apply()

    /** The order of the cards: false by the last use (default), true by the minutes of use in the last week. */
    fun sortByUse(context: Context) = flag(context, "sortUse", false)

    fun setSortByUse(context: Context, on: Boolean) = setFlag(context, "sortUse", on)

    fun showAge(context: Context) = flag(context, "showAge", true)

    fun setShowAge(context: Context, on: Boolean) = setFlag(context, "showAge", on)

    /** The minutes an app was used today, under its name. Off: it is a record of what the user did. */
    fun showToday(context: Context) = flag(context, "showToday", false)

    fun setShowToday(context: Context, on: Boolean) = setFlag(context, "showToday", on)

    fun showMemory(context: Context) = flag(context, "showMemory", true)

    fun setShowMemory(context: Context, on: Boolean) = setFlag(context, "showMemory", on)

    /** The section of the apps that have a service in front (read from the usage events). */
    fun showBackground(context: Context) = flag(context, "showBackground", false)

    fun setShowBackground(context: Context, on: Boolean) = setFlag(context, "showBackground", on)

    /** Pictures of the mini apps taken by the launcher itself (no Shizuku), in memory only. Off: they are screens of personal data. */
    fun miniThumbs(context: Context) = flag(context, "miniThumbs", false)

    fun setMiniThumbs(context: Context, on: Boolean) {
        setFlag(context, "miniThumbs", on)
        if (!on) MiniThumbs.clear()
    }

    /** The mini apps that never leave a picture (messages, mail, wallet and photos until the user chooses otherwise). */
    fun miniNoThumb(context: Context): Set<String> = prefs(context).getStringSet(MINI_NO_THUMB, null)?.toSet() ?: MINI_NO_THUMB_DEFAULT

    fun setMiniNoThumb(context: Context, id: String, on: Boolean) =
        prefs(context).edit().putStringSet(MINI_NO_THUMB, if (on) miniNoThumb(context) + id else miniNoThumb(context) - id).apply()

    /** Ends the apps that were left alone for [autoCloseHours] (see [RecentsIdle]). Off: it can delay the messages of an app that has no service in front. */
    fun autoClose(context: Context) = flag(context, "autoClose", false)

    fun setAutoClose(context: Context, on: Boolean) = setFlag(context, "autoClose", on)

    fun autoCloseHours(context: Context): Int = prefs(context).getInt("autoHours", 12).takeIf { it in IDLE_HOURS } ?: 12

    fun setAutoCloseHours(context: Context, hours: Int) = prefs(context).edit().putInt("autoHours", hours).apply()

    /** Apps (packages) that never show in the cards. */
    fun excluded(context: Context): Set<String> = prefs(context).getStringSet(EXCLUDED, null).orEmpty().toSet()

    fun setExcluded(context: Context, packageName: String, on: Boolean) =
        prefs(context).edit().putStringSet(EXCLUDED, if (on) excluded(context) + packageName else excluded(context) - packageName).apply()

    /** Apps (packages) that always show their icon, never a picture. */
    fun noThumb(context: Context): Set<String> = prefs(context).getStringSet(NO_THUMB, null).orEmpty().toSet()

    fun setNoThumb(context: Context, packageName: String, on: Boolean) =
        prefs(context).edit().putStringSet(NO_THUMB, if (on) noThumb(context) + packageName else noThumb(context) - packageName).apply()

    /** Window class names the user added by hand for the overview of Android (one per line), for phones whose name is not `.RecentsActivity`. */
    fun extraNames(context: Context): Set<String> = names(prefs(context).getString(NAMES, "").orEmpty())

    fun setExtraNames(context: Context, text: String) = prefs(context).edit().putString(NAMES, text).apply()

    /** The class names of [text] (separated by lines, commas or spaces), without blanks. */
    fun names(text: String): Set<String> = text.split('\n', ',', ' ').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** The last window the accessibility service saw (package and class), for the diagnosis; in memory only, empty until a window came up. */
    @Volatile
    var lastWindow: String = ""

    private const val WINDOW_H = "windowH"
    private const val MAX_CARDS = "maxCards"
    private const val MINI_NO_THUMB = "miniNoThumb"
    private const val EXCLUDED = "excluded"
    private const val NO_THUMB = "noThumb"
    private const val NAMES = "names"
    val WINDOWS = listOf(1, 6, 24)
    val COUNTS = listOf(8, 12, 24)
    val IDLE_HOURS = listOf(3, 6, 12, 24)
    private val MINI_NO_THUMB_DEFAULT = setOf("messaging", "mail", "wallet", "photos")

    /**
     * Whether a window of [className] is the recent apps of Android: the activity of the overview (`com.android.quickstep.RecentsActivity` of the
     * phone's own launcher, `com.android.systemui.recents.RecentsActivity` before). The caller also checks that the app is one of the system.
     */
    fun isSystemRecents(className: String?, extra: Set<String> = emptySet()): Boolean =
        className != null && (className.endsWith(".RecentsActivity") || className in extra)
}
