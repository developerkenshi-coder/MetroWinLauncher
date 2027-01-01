package com.metrowin.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** A place for a free window, in pixels of the screen. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** The app list and the multitasking of a tablet: the pure rules, and the few choices, under keys of their own ([LauncherSettings] is at the dex limit). */
object TabletApps {
    const val BY_CATEGORY = "tablet_list_categories"
    const val SWITCHER = "tablet_edge_switcher"
    private const val BOUNDS = "tablet_window_"

    /** The narrowest column of the app list, and the narrowest list that still leaves room for the column beside it. */
    const val COLUMN_DP = 280
    const val SIDE_DP = 240
    const val SIDE_MIN_LIST_DP = 660

    /** The most apps of a saved group. */
    const val GROUP_MAX = 4

    var byCategory by mutableStateOf(false)
        private set
    /** A handle on the left edge, over the other apps, with the apps used last. */
    var switcher by mutableStateOf(false)
        private set

    fun load(context: Context) {
        byCategory = Prefs.main(context).getBoolean(BY_CATEGORY, false)
        switcher = Prefs.main(context).getBoolean(SWITCHER, false)
    }

    fun setByCategory(context: Context, value: Boolean) {
        byCategory = value
        Prefs.main(context).edit { putBoolean(BY_CATEGORY, value) }
    }

    fun setSwitcher(context: Context, value: Boolean) {
        switcher = value
        Prefs.main(context).edit { putBoolean(SWITCHER, value) }
    }

    fun columns(listDp: Float): Int = (listDp / COLUMN_DP).toInt().coerceIn(1, 4)

    /** Where each of [count] windows goes: two halves, a half and two quarters, four quarters; one window sits in the middle. */
    fun areas(count: Int, width: Int, height: Int): List<Area> {
        val w = width / 2
        val h = height / 2
        return when (count.coerceIn(1, GROUP_MAX)) {
            1 -> listOf(Area(width / 5, height / 8, width - width / 5, height - height / 8))
            2 -> listOf(Area(0, 0, w, height), Area(w, 0, width, height))
            3 -> listOf(Area(0, 0, w, height), Area(w, 0, width, h), Area(w, h, width, height))
            else -> listOf(Area(0, 0, w, h), Area(w, 0, width, h), Area(0, h, w, height), Area(w, h, width, height))
        }
    }

    fun encodeArea(area: Area) = "${area.left},${area.top},${area.right},${area.bottom}"

    /** A remembered window, only if it still fits the screen as it is now (it was turned, or it is another screen). */
    fun decodeArea(text: String?, width: Int, height: Int): Area? {
        val n = text?.split(',')?.mapNotNull { it.toIntOrNull() } ?: return null
        if (n.size != 4) return null
        return Area(n[0], n[1], n[2], n[3]).takeIf { it.left < it.right && it.top < it.bottom && it.left >= 0 && it.top >= 0 && it.right <= width && it.bottom <= height }
    }

    fun savedArea(context: Context, component: String, width: Int, height: Int): Area? =
        decodeArea(Prefs.main(context).getString(BOUNDS + component, null), width, height)

    fun saveArea(context: Context, component: String, area: Area) = Prefs.main(context).edit { putString(BOUNDS + component, encodeArea(area)) }
}
