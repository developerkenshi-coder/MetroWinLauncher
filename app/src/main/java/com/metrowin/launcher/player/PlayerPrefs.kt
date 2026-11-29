package com.metrowin.launcher.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * The choices of the integrated player and what it remembers (the places left in the videos, what was played), in preferences of this app only.
 * Nothing leaves the phone. The history of what was played is kept only while [history] is on; turning it off forgets it.
 */
class PlayerPrefs(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun flag(key: String, default: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = prefs.getBoolean(key, default)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) = prefs.edit { putBoolean(key, value) }
    }

    /** A song of the Music hub plays here; off: it is handed to the music app of the user, as before 26.12. */
    var integrated by flag("integrated", true)

    /** The audio and video files of the Files app play here (off: the chooser of Android). */
    var filesHere by flag("files_here", true)

    /** The video goes on from where it was left. */
    var resume by flag("resume", true)

    /** Swipes on the picture: brightness on the left, volume on the right, along it to seek; a double tap skips. */
    var gestures by flag("gestures", true)

    /** The picture goes into a small window when the user leaves a playing video. */
    var autoPip by flag("auto_pip", true)

    /** A video goes on as sound when the user leaves it (off: it pauses). */
    var keepSound by flag("keep_sound", false)

    /** What was played is kept, for the history page of the Music hub. */
    var history by flag("history", true)

    var speed: Float
        get() = prefs.getFloat("speed", 1f).takeIf { it in SPEED_STEPS } ?: 1f
        set(value) = prefs.edit { putFloat("speed", value) }

    var aspect: AspectMode
        get() = AspectMode.entries.getOrNull(prefs.getInt("aspect", 0)) ?: AspectMode.Fit
        set(value) = prefs.edit { putInt("aspect", value.ordinal) }

    var repeat: Repeat
        get() = Repeat.entries.getOrNull(prefs.getInt("repeat", 0)) ?: Repeat.Off
        set(value) = prefs.edit { putInt("repeat", value.ordinal) }

    var shuffle by flag("shuffle", false)

    /** The preset of the equalizer, -1 for none. */
    var equalizer: Int
        get() = prefs.getInt("eq", -1)
        set(value) = prefs.edit { putInt("eq", value) }

    /** Seconds a double tap skips. */
    var skipSeconds: Int
        get() = prefs.getInt("skip", 10).takeIf { it in SKIP_STEPS } ?: 10
        set(value) = prefs.edit { putInt("skip", value) }

    fun resumeBook(): ResumeBook = ResumeBook.decode(prefs.getString("resume_book", null))

    fun saveResume(book: ResumeBook) = prefs.edit { putString("resume_book", book.encode()) }

    fun played(): List<PlayedEntry> = if (history) decodePlayed(prefs.getString("played", null)) else emptyList()

    fun savePlayed(list: List<PlayedEntry>) = prefs.edit { if (history) putString("played", encodePlayed(list)) else remove("played") }

    fun forgetPlayed() = prefs.edit { remove("played") }

    fun forgetResume() = prefs.edit { remove("resume_book") }

    companion object {
        const val FILE = "metrowin_player"
        val SKIP_STEPS = listOf(5, 10, 15, 30)
    }
}
