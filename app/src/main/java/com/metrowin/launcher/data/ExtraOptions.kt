package com.metrowin.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** Choices kept under keys of their own, outside LauncherSettings, which is at the limit of what a dex method takes. */
object ExtraOptions {
    const val FREE_SIZES = "free_tile_sizes"
    const val SPLASH_MS = "splash_ms"

    /** How long the screen of an app that starts can be held; 0 leaves the start as it is. */
    val splashChoices = listOf(0, 500, 1000, 1500, 2000)

    /** Tiles can be stretched to any number of cells, not only the four sizes. */
    var freeSizes by mutableStateOf(false)
        private set
    var splashMs by mutableIntStateOf(0)
        private set

    fun load(context: Context) {
        val prefs = Prefs.main(context)
        freeSizes = prefs.getBoolean(FREE_SIZES, false)
        splashMs = prefs.getInt(SPLASH_MS, 0).coerceIn(0, splashChoices.last())
    }

    fun setFreeSizes(context: Context, on: Boolean) {
        Prefs.main(context).edit { putBoolean(FREE_SIZES, on) }
        freeSizes = on
    }

    fun setSplashMs(context: Context, ms: Int) {
        Prefs.main(context).edit { putInt(SPLASH_MS, ms) }
        splashMs = ms
    }
}
