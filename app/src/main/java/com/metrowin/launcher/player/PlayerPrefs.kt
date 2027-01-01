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

    /** The next song is made ready and starts the moment the one before ends (gapless). Off: a fault on one phone must not stop the music. */
    var gapless by flag("gapless", false)

    /** Audiobooks: a book (marked by the user, a .m4b file or a very long one) goes on from where it was left at any length, with its own speed and bookmarks. Off. */
    var audiobooks by flag("audiobooks", false)

    /** What the user marked as a book or switched off (see [Audiobooks]), one a line. */
    fun bookChoices(): Set<String> = prefs.getString("book_choices", null).orEmpty().lines().filter { it.isNotBlank() }.toCollection(LinkedHashSet())

    fun saveBookChoices(choices: Set<String>) = prefs.edit { putString("book_choices", choices.joinToString("\n")) }

    fun bookSpeeds(): LinkedHashMap<String, Float> = Audiobooks.decodeSpeeds(prefs.getString("book_speeds", null))

    fun saveBookSpeeds(map: Map<String, Float>) = prefs.edit { putString("book_speeds", Audiobooks.encodeSpeeds(map)) }

    /** The night preset: loud scenes pressed down and quiet speech lifted, for the headphones at night. Off: it changes the sound. */
    var nightAudio by flag("night_audio", false)

    /** The volume the tags of a song ask for (ReplayGain): a loud one is turned down, a quiet one is left as it is. */
    var replayGain by flag("replay_gain", true)

    /** Seconds the end of a song fades while the next one fades in, 0 (off) to [CROSSFADE_MAX]. */
    var crossfade: Int
        get() = prefs.getInt("crossfade", 0).coerceIn(0, CROSSFADE_MAX)
        set(value) = prefs.edit { putInt("crossfade", value.coerceIn(0, CROSSFADE_MAX)) }

    /** The order of the songs, songs and albums of the Music hub: a place in [com.metrowin.launcher.music.SortBy]. */
    var musicSort: Int
        get() = prefs.getInt("music_sort", 0)
        set(value) = prefs.edit { putInt("music_sort", value) }

    /** The curve of the equalizer the user drew is the one that plays (off: the preset). */
    var eqCustom by flag("eq_custom", false)

    /** The curve drawn for one kind of output ("speaker" or "headphones"), null when none. */
    fun eqProfile(kind: String): EqProfile? = EqProfile.decode(prefs.getString("eq_$kind", null))

    fun saveEqProfile(kind: String, profile: EqProfile) = prefs.edit { putString("eq_$kind", profile.encode()) }

    /** How many times each song was played (only while [history] is on). */
    fun counts(): PlayCounts = if (history) PlayCounts.decode(prefs.getString("counts", null)) else PlayCounts()

    fun saveCounts(counts: PlayCounts) = prefs.edit { if (history) putString("counts", counts.encode()) else remove("counts") }

    /** The time of music heard today, as "day:milliseconds" (only while [history] is on). */
    fun listenedToday(today: Int): Long = if (history) ListenTime.of(prefs.getString("listen_day", null), today) else 0L

    fun addListening(today: Int, ms: Long) = prefs.edit { if (history) putString("listen_day", ListenTime.add(prefs.getString("listen_day", null), today, ms)) }

    /** The queue and the place in it, kept so that it goes on after the process is gone (only while [history] is on). */
    fun savedQueue(): SavedQueue? = if (history) decodeSaved(prefs.getString("queue", null), prefs.getString("queue_place", null)) else null

    fun saveQueueItems(items: List<PlayItem>) = prefs.edit { if (history && items.isNotEmpty()) putString("queue", encodeQueue(items)) else { remove("queue"); remove("queue_place") } }

    fun saveQueuePlace(index: Int, position: Long, shuffle: Boolean) = prefs.edit { if (history) putString("queue_place", encodePlace(index, position, shuffle)) }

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

    /** The audio and the subtitles start in the language of the phone (or the ones of [langs]), when the file has more than one. */
    var preferLang by flag("prefer_lang", true)

    /** Languages the user wants first, as text ("it, en"); empty for the language of the phone. */
    var langs: String
        get() = prefs.getString("langs", "").orEmpty()
        set(value) = prefs.edit { putString("langs", value.take(60)) }

    /** A video opened from outside brings the next videos of its folder into the queue (off: only that video). */
    var folderQueue by flag("folder_queue", false)

    /** A picture of the video shows while the bar of the position is dragged; off, because it reads the file again and is slow on a big one. */
    var seekPreview by flag("seek_preview", false)

    /** Boost of the volume over 100%, in dB: 0 (off), 3 or 6. Off by default and kept off by a restore: it can harm hearing and speakers. */
    var boostDb: Int
        get() = prefs.getInt("boost", 0).takeIf { it in BOOST_STEPS } ?: 0
        set(value) = prefs.edit { putInt("boost", value) }

    /** Look of the subtitles: size, colour and background as places in SUB_SIZES, SUB_COLORS and SUB_BACKS, and the outline. */
    var subSize: Int
        get() = prefs.getInt("sub_size", 1).coerceIn(0, SUB_SIZES.lastIndex)
        set(value) = prefs.edit { putInt("sub_size", value) }
    var subColor: Int
        get() = prefs.getInt("sub_color", 0).coerceIn(0, SUB_COLORS.lastIndex)
        set(value) = prefs.edit { putInt("sub_color", value) }
    var subBack: Int
        get() = prefs.getInt("sub_back", 1).coerceIn(0, SUB_BACKS.lastIndex)
        set(value) = prefs.edit { putInt("sub_back", value) }
    var subOutline by flag("sub_outline", false)

    fun delayBook() = DelayBook.decode(prefs.getString("sub_delays", null))

    fun saveDelays(book: DelayBook) = prefs.edit { putString("sub_delays", book.encode()) }

    fun watchedBook() = WatchedBook.decode(prefs.getString("watched", null))

    fun saveWatched(book: WatchedBook) = prefs.edit { putString("watched", book.encode()) }

    fun bookmarkBook() = BookmarkBook.decode(prefs.getString("bookmarks", null))

    fun saveBookmarks(book: BookmarkBook) = prefs.edit { putString("bookmarks", book.encode()) }

    fun resumeBook(): ResumeBook = ResumeBook.decode(prefs.getString("resume_book", null))

    fun saveResume(book: ResumeBook) = prefs.edit { putString("resume_book", book.encode()) }

    fun played(): List<PlayedEntry> = if (history) decodePlayed(prefs.getString("played", null)) else emptyList()

    fun savePlayed(list: List<PlayedEntry>) = prefs.edit { if (history) putString("played", encodePlayed(list)) else remove("played") }

    fun forgetPlayed() = prefs.edit { remove("played"); remove("counts"); remove("listen_day"); remove("queue"); remove("queue_place") }

    fun forgetResume() = prefs.edit { remove("resume_book"); remove("watched"); remove("bookmarks"); remove("sub_delays") }

    companion object {
        const val FILE = "metrowin_player"
        val SKIP_STEPS = listOf(5, 10, 15, 30)
        val BOOST_STEPS = listOf(0, 3, 6)
        const val CROSSFADE_MAX = 12

        /** What a backup holds (see BackupPrefs): the choices, not the places, the history, the marks or the boost. */
        val BACKUP_FLAGS = listOf("integrated", "files_here", "resume", "gestures", "auto_pip", "keep_sound", "history", "shuffle", "prefer_lang", "folder_queue", "seek_preview", "sub_outline", "gapless", "replay_gain", "eq_custom", "night_audio")
        val BACKUP_INTS = listOf("aspect", "repeat", "eq", "skip", "sub_size", "sub_color", "sub_back", "crossfade", "music_sort")
        val BACKUP_TEXTS = listOf("langs", "eq_speaker", "eq_headphones")
    }
}
