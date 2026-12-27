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
    private const val SPLASH_DEFAULT = 500

    /** How long the screen of an app that starts can be held; 0 leaves the start as it is. */
    val splashChoices = listOf(0, 500, 1000, 1500, 2000)

    /** Tiles can be stretched to any number of cells, not only the four sizes. */
    var freeSizes by mutableStateOf(true)
        private set
    var splashMs by mutableIntStateOf(SPLASH_DEFAULT)
        private set

    fun load(context: Context) {
        val prefs = Prefs.main(context)
        freeSizes = prefs.getBoolean(FREE_SIZES, true)
        splashMs = prefs.getInt(SPLASH_MS, SPLASH_DEFAULT).coerceIn(0, splashChoices.last())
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
