package com.metrowin.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Small choices kept apart from LauncherSettings, which is at the limit of what one data class can hold.
 * shortcut: not in the layout backup, move them into the settings codec when LauncherSettings is split.
 */
object Extras {
    val ICON_SECONDS = listOf(0, 3, 6, 15)

    private var clockState by mutableStateOf<Boolean?>(null)
    private var secondsState by mutableStateOf<Int?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("extras", Context.MODE_PRIVATE)

    /** Hours over minutes on the lock screen. */
    fun stackedClock(context: Context): Boolean = clockState ?: prefs(context).getBoolean("stacked_clock", false)

    fun setStackedClock(context: Context, on: Boolean) {
        clockState = on
        prefs(context).edit().putBoolean("stacked_clock", on).apply()
    }

    /** How long the icons of the status bar stay; 0 keeps them. */
    fun iconSeconds(context: Context): Int = secondsState ?: prefs(context).getInt("icon_seconds", 6)

    fun setIconSeconds(context: Context, seconds: Int) {
        secondsState = seconds
        prefs(context).edit().putInt("icon_seconds", seconds).apply()
    }
}
