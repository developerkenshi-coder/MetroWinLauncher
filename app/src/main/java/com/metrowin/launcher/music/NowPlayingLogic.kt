package com.metrowin.launcher.music

import android.content.Context
import android.media.session.PlaybackState
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.metrowin.launcher.R

/** Where the song is: the position the player gave, moved on by the time since it said so (at the speed it plays), kept inside the song. Pure, so it is tested. */
fun playbackPosition(position: Long, updatedAt: Long, now: Long, speed: Float, playing: Boolean, duration: Long): Long {
    val moved = if (playing) ((now - updatedAt) * speed).toLong().coerceAtLeast(0) else 0L
    val at = (position + moved).coerceAtLeast(0)
    return if (duration > 0) at.coerceAtMost(duration) else at
}

/** "3:05", and "1:15:03" from an hour on. */
fun mmss(millis: Long): String {
    val s = millis / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** The time left, as "-m:ss". */
fun remaining(at: Long, duration: Long): String = "-" + mmss((duration - at).coerceAtLeast(0))

/** Where a touch at [x] of a bar [width] wide seeks to, inside the song. */
fun seekTarget(duration: Long, x: Float, width: Float): Long =
    if (width <= 0f || duration <= 0) 0L else (duration * (x / width).coerceIn(0f, 1f)).toLong()

/**
 * What the player lets the user do. A player that says nothing at all (actions 0) is not locked out: it may well answer; one that
 * lists its actions is believed.
 */
class Abilities(private val actions: Long) {
    private fun can(flag: Long) = actions == 0L || actions and flag != 0L
    val previous get() = can(PlaybackState.ACTION_SKIP_TO_PREVIOUS)
    val next get() = can(PlaybackState.ACTION_SKIP_TO_NEXT)
    val seek get() = can(PlaybackState.ACTION_SEEK_TO)
    val jump get() = can(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)
    // Rating and speed are only offered when the player says so: unlike skipping, they are not guessed.
    val rate get() = actions and PlaybackState.ACTION_SET_RATING != 0L
    val speed get() = actions and PlaybackState.ACTION_SET_PLAYBACK_SPEED != 0L
}

class QueueEntry(val id: Long, val title: String, val subtitle: String)

/** A song of the queue that has no title is still a row (its subtitle, or a dash), never dropped; [filter] keeps the rows that have it in the title or the subtitle; [limit] is how many are shown. */
fun queueRows(rows: List<QueueEntry>, limit: Int, filter: String = ""): List<QueueEntry> {
    val word = filter.trim()
    return rows.filter { word.isEmpty() || it.title.contains(word, true) || it.subtitle.contains(word, true) }.take(limit)
}

val SLEEP_MINUTES = listOf(0, 15, 30, 60)
/** The minutes the list of the sleep timer offers; any other is typed. */
val SLEEP_CHOICES = listOf(5, 10, 15, 30, 45, 60, 90)
val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
/** The seconds a skip can jump. */
val SKIP_CHOICES = listOf(5, 10, 15, 30)
val LYRICS_SIZES = listOf(18, 22, 28)

/** The next in [list] after [current] (the first when [current] is not there), going round. */
fun <T> following(list: List<T>, current: T): T = list[(list.indexOf(current) + 1) % list.size]

class Listened(val at: Long, val title: String, val artist: String, val app: String = "")

/** The songs heard, newest first: the same song again straight away is not twice, and only [max] are kept. */
fun addListened(list: List<Listened>, song: Listened, max: Int = 1000): List<Listened> =
    if (list.firstOrNull()?.let { it.title == song.title && it.artist == song.artist } == true) list else (listOf(song) + list).take(max)

/** The artists (or, with [songs], the "title — artist") heard most often since [since], with how many times. */
fun mostHeard(list: List<Listened>, since: Long, songs: Boolean, limit: Int = 5): List<Pair<String, Int>> =
    list.filter { it.at >= since }
        .map { if (songs) listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" — ") else it.artist }
        .filter(String::isNotBlank)
        .groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(limit).map { it.key to it.value }

/** The history as a CSV file. A cell that a spreadsheet would read as a formula starts with a quote mark. */
fun historyCsv(list: List<Listened>, time: (Long) -> String): String {
    fun cell(v: String): String {
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
    return buildString {
        appendLine("time,title,artist,app")
        list.forEach { appendLine(listOf(time(it.at), it.title, it.artist, it.app).joinToString(",", transform = ::cell)) }
    }
}

/** A drag along the bar: the further the finger is from it ([away], in the same unit as [height]), the finer each movement is. */
fun fineDrag(from: Float, dx: Float, width: Float, away: Float, height: Float): Float =
    if (width <= 0f) from else (from + dx / width / (1f + (away / height.coerceAtLeast(1f)).coerceAtLeast(0f))).coerceIn(0f, 1f)

/**
 * What Now Playing can do that the user can switch: the key it is saved under, how it starts, its name and the group of the options
 * page it belongs to.
 */
enum class NpFlag(val key: String, val default: Boolean, @param:StringRes val label: Int, val group: NpGroup) {
    Album("album", true, R.string.np2_opt_album, NpGroup.Info),
    Details("details", true, R.string.np2_opt_details, NpGroup.Info),
    Marquee("marquee", true, R.string.np2_opt_marquee, NpGroup.Info),
    Output("output", true, R.string.np2_opt_output, NpGroup.Info),
    Battery("bt_battery", false, R.string.np2_opt_battery, NpGroup.Info),
    Format("format", false, R.string.np2_opt_format, NpGroup.Info),
    EndTime("end_time", false, R.string.np2_opt_end_time, NpGroup.Info),
    FindArt("find_art", true, R.string.np2_opt_find_art, NpGroup.Info),
    AppArt("app_art", true, R.string.np2_opt_app_art, NpGroup.Info),

    Swipe("swipe", true, R.string.np_opt_swipe, NpGroup.Controls),
    TapPause("tap_pause", true, R.string.np2_opt_tap_pause, NpGroup.Controls),
    DoubleTap("double_tap", true, R.string.np2_opt_double_tap, NpGroup.Controls),
    JumpButtons("jump_buttons", false, R.string.np2_opt_jump_buttons, NpGroup.Controls),
    HoldSeek("hold_seek", true, R.string.np2_opt_hold_seek, NpGroup.Controls),
    Haptics("haptics", true, R.string.np2_opt_haptics, NpGroup.Controls),
    Volume("volume", true, R.string.np_opt_volume, NpGroup.Controls),
    CoverVolume("cover_volume", false, R.string.np2_opt_cover_volume, NpGroup.Controls),
    OutputButton("output_button", true, R.string.np2_opt_output_button, NpGroup.Controls),
    ShareButton("share_button", true, R.string.np2_opt_share_button, NpGroup.Controls),
    SpeedPerApp("speed_per_app", true, R.string.np2_opt_speed_per_app, NpGroup.Controls),
    RestartPrevious("restart_previous", false, R.string.np2_opt_restart_previous, NpGroup.Controls),
    Undo("undo_seek", true, R.string.np2_opt_undo, NpGroup.Controls),
    FineScrub("fine_scrub", true, R.string.np2_opt_fine_scrub, NpGroup.Controls),

    QueueCovers("queue_covers", true, R.string.np_opt_queue_covers, NpGroup.Queue),
    QueueNumbers("queue_numbers", false, R.string.np2_opt_queue_numbers, NpGroup.Queue),
    UpNext("up_next", true, R.string.np2_opt_up_next, NpGroup.Queue),

    Lyrics("lyrics", true, R.string.np2_opt_lyrics, NpGroup.Lyrics),
    OnlineLyrics("online_lyrics", false, R.string.np2_opt_online_lyrics, NpGroup.Lyrics),

    CoverPage("cover_page", true, R.string.np_opt_cover_page, NpGroup.Look),
    Blur("blur", false, R.string.np_opt_blur, NpGroup.Look),
    Accent("accent", false, R.string.np_opt_accent, NpGroup.Look),
    Tint("tint", true, R.string.np2_opt_tint, NpGroup.Look),
    Disc("disc", false, R.string.np_opt_disc, NpGroup.Look),
    Vinyl("vinyl", false, R.string.np2_opt_vinyl, NpGroup.Look),
    Visualizer("visualizer", false, R.string.np2_opt_visualizer, NpGroup.Look),
    Slide("slide", true, R.string.np2_opt_slide, NpGroup.Look),
    Black("black", false, R.string.np2_opt_black, NpGroup.Look),
    Centered("centered", false, R.string.np2_opt_centered, NpGroup.Look),
    Contrast("contrast", false, R.string.np_opt_contrast, NpGroup.Look),
    Clock("clock", false, R.string.np2_opt_clock, NpGroup.Look),

    KeepOn("keep_on", false, R.string.np2_opt_keep_on, NpGroup.Modes),
    Car("car", false, R.string.np_opt_car, NpGroup.Modes),
    CarGestures("car_gestures", true, R.string.np2_opt_car_gestures, NpGroup.Modes),
    CarDim("car_dim", false, R.string.np2_opt_car_dim, NpGroup.Modes),
    LockScreen("lock_screen", false, R.string.np2_opt_lock_screen, NpGroup.Modes),
    Pip("pip", false, R.string.np2_opt_pip, NpGroup.Modes),
    AutoOpen("auto_open", false, R.string.np2_opt_auto_open, NpGroup.Modes),

    Fade("sleep_fade", true, R.string.np2_opt_fade, NpGroup.Timer),
    Shake("sleep_shake", false, R.string.np2_opt_shake, NpGroup.Timer),

    History("history", false, R.string.np_opt_history, NpGroup.History),
    ScrobbleAll("scrobble_all", false, R.string.np2_opt_scrobble_all, NpGroup.History),

    TileProgress("tile_progress", true, R.string.np2_opt_tile_progress, NpGroup.Tile),
    TileControls("tile_controls", true, R.string.np2_opt_tile_controls, NpGroup.Tile),
}

enum class NpGroup(@param:StringRes val title: Int) {
    Info(R.string.np2_group_info), Controls(R.string.np2_group_controls), Queue(R.string.np_queue), Lyrics(R.string.np2_tab_lyrics),
    Look(R.string.np2_group_look), Modes(R.string.np2_group_modes), Timer(R.string.np2_group_timer), History(R.string.np_history_title),
    Tile(R.string.np2_group_tile),
}

/** What the user chose for this app; a switch that was never touched is as [NpFlag.default] says. */
data class NpOptions(
    val on: Set<NpFlag> = NpFlag.entries.filter { it.default }.toSet(),
    val skipSeconds: Int = 10,
    /** Position in [LYRICS_SIZES]. */
    val lyricsSize: Int = 1,
    /** The name of the audio device that means "in the car"; empty for none. */
    val carDevice: String = "",
) {
    operator fun get(flag: NpFlag) = flag in on
    fun with(flag: NpFlag, value: Boolean) = copy(on = if (value) on + flag else on - flag)
}

/** The options, the history of listening and the small things remembered, in preferences of this app only. */
class NpStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("now_playing", Context.MODE_PRIVATE)

    fun load(): NpOptions = NpOptions(
        NpFlag.entries.filter { prefs.getBoolean(it.key, it.default) }.toSet(),
        prefs.getInt("skip_seconds", 10).takeIf { it in SKIP_CHOICES } ?: 10,
        prefs.getInt("lyrics_size", 1).coerceIn(0, LYRICS_SIZES.lastIndex),
        prefs.getString("car_device", "").orEmpty(),
    )

    fun save(o: NpOptions) = prefs.edit {
        NpFlag.entries.forEach { putBoolean(it.key, o[it]) }
        putInt("skip_seconds", o.skipSeconds).putInt("lyrics_size", o.lyricsSize).putString("car_device", o.carDevice)
        // Turning the history off forgets it.
        if (!o[NpFlag.History]) remove("listened")
    }

    fun isOn(flag: NpFlag) = prefs.getBoolean(flag.key, flag.default)

    /** "Time left" in place of the length of the song. */
    var showLeft: Boolean
        get() = prefs.getBoolean("show_left", false)
        set(v) = prefs.edit { putBoolean("show_left", v) }

    /** The player picked by hand, by the package of its app. */
    var picked: String?
        get() = prefs.getString("picked", null)
        set(v) = prefs.edit { putString("picked", v) }

    fun speedOf(app: String): Float? = prefs.getFloat("speed_$app", 0f).takeIf { it > 0f }
    fun saveSpeed(app: String, speed: Float) = prefs.edit { putFloat("speed_$app", speed) }

    /** How much later (negative: sooner) than the file says the words of a song are shown, in milliseconds. */
    fun lyricsOffset(song: String): Long = prefs.getLong("offset_$song", 0L)
    fun saveLyricsOffset(song: String, ms: Long) = prefs.edit { if (ms == 0L) remove("offset_$song") else putLong("offset_$song", ms) }

    fun listened(): List<Listened> = prefs.getString("listened", null).orEmpty().lines().mapNotNull { line ->
        val p = line.split('\t')
        // Lines written before the app was kept have three parts.
        if (p.size == 3 || p.size == 4) p[0].toLongOrNull()?.let { Listened(it, p[1], p[2], p.getOrElse(3) { "" }) } else null
    }

    fun saveListened(list: List<Listened>) = prefs.edit { putString("listened", list.joinToString("\n") { "${it.at}\t${it.title.flat()}\t${it.artist.flat()}\t${it.app.flat()}" }) }

    fun forgetListened() = prefs.edit { remove("listened") }

    private fun String.flat() = replace('\t', ' ').replace('\n', ' ')
}
