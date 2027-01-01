package com.metrowin.launcher.data

import com.metrowin.launcher.ui.components.WindowClass

/** Start and the app list side by side, as the two panels of a wide screen, instead of one swipe away. */
object StartPanels {
    /** A screen wider than high and no higher than this is a phone on its side: it keeps the pages (see [TileGrid.columnsFor]). */
    private const val PHONE_HEIGHT_DP = 500f

    /**
     * Only an expanded window with room in height: a tablet, an unfolded big phone, a free window; not a phone on its side.
     * [TabletMode.Always] asks for no more than a wide window, [TabletMode.Never] turns them off.
     */
    fun active(enabled: Boolean, widthDp: Float, heightDp: Float, mode: TabletMode = TabletMode.Auto): Boolean = enabled && when (mode) {
        TabletMode.Auto -> WindowClass.of(widthDp) == WindowClass.Expanded && heightDp > PHONE_HEIGHT_DP
        TabletMode.Always -> WindowClass.of(widthDp).isWide
        TabletMode.Never -> false
    }

    /** The width the tiles of Start have: half of the window when the panels are on. */
    fun startWidthDp(panels: Boolean, widthDp: Float): Float = if (panels) widthDp / 2 else widthDp
}
