package com.metrowin.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** What the second panel of a tablet shows. */
enum class SideKind { Apps, Today, Notifications }

/** The two panels of a tablet: how wide Start is, and what stands beside it. Keys of their own ([LauncherSettings] is at the dex limit). */
object TabletPanels {
    const val SPLIT = "tablet_panel_split"
    const val SIDE = "tablet_panel_side"

    const val MIN_SPLIT = 0.3f
    const val MAX_SPLIT = 0.7f

    /** Narrowest column of Start when several screens stand side by side. */
    private const val COLUMN_DP = 360f

    var split by mutableFloatStateOf(0.5f)
        private set
    var side by mutableStateOf(SideKind.Apps)
        private set

    fun load(context: Context) {
        val prefs = Prefs.main(context)
        split = clamp(prefs.getFloat(SPLIT, 0.5f))
        side = SideKind.entries.firstOrNull { it.name == prefs.getString(SIDE, null) } ?: SideKind.Apps
    }

    fun clamp(value: Float): Float = if (value.isNaN()) 0.5f else value.coerceIn(MIN_SPLIT, MAX_SPLIT)

    /** How many Start screens fit side by side in [paneDp]. */
    fun startColumns(paneDp: Float, screens: Int): Int = (paneDp / COLUMN_DP).toInt().coerceIn(1, screens.coerceAtLeast(1))

    fun drag(value: Float) {
        split = clamp(value)
    }

    fun saveSplit(context: Context) = Prefs.main(context).edit { putFloat(SPLIT, split) }

    fun show(context: Context, kind: SideKind) {
        if (kind == side) return
        side = kind
        Prefs.main(context).edit { putString(SIDE, kind.name) }
    }
}
