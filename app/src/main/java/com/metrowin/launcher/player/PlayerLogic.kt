package com.metrowin.launcher.player

import android.content.pm.ActivityInfo
import java.util.Locale

/** "3:07", or "1:02:09" from an hour on; a video is longer than a song. */
fun clock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
}

const val MIN_RESUME_MS = 5_000L
const val END_MARGIN_MS = 10_000L
const val LONG_AUDIO_MS = 10 * 60_000L

/**
 * Where to go on from when an item starts again: a video from where it was left (not from the first seconds, and not from the credits), a song only
 * when it is long (a podcast, an audiobook, a mix: ten minutes or more). 0 means from the start.
 */
fun resumePoint(saved: Long, duration: Long, video: Boolean): Long {
    if (saved < MIN_RESUME_MS) return 0L
    if (duration > 0 && saved > duration - END_MARGIN_MS) return 0L
    if (!video && duration < LONG_AUDIO_MS) return 0L
    return saved
}

/** The places left in the items played, kept in preferences: the newest last, at most [MAX] of them. */
class ResumeBook(private val map: LinkedHashMap<String, Long> = LinkedHashMap()) {
    operator fun get(uri: String): Long = map[uri] ?: 0L

    fun put(uri: String, position: Long) {
        map.remove(uri)
        if (position > 0) map[uri] = position
        while (map.size > MAX) map.remove(map.keys.first())
    }

    fun forget(uri: String) { map.remove(uri) }

    fun encode(): String = map.entries.joinToString("\n") { "${it.value}\t${it.key.replace('\n', ' ').replace('\t', ' ')}" }

    companion object {
        const val MAX = 200

        /** A damaged text gives the lines that can be read, never a crash. */
        fun decode(text: String?): ResumeBook {
            val map = LinkedHashMap<String, Long>()
            text.orEmpty().lines().forEach { line ->
                val p = line.split('\t', limit = 2)
                val pos = p.getOrNull(0)?.toLongOrNull()
                if (p.size == 2 && pos != null && pos > 0 && p[1].isNotBlank()) map[p[1]] = pos
            }
            return ResumeBook(map)
        }
    }
}

/** The repeat between two points (A and B) of the item: the first touch sets A, the second B, the third clears both. */
data class ABLoop(val a: Long = -1L, val b: Long = -1L) {
    val active: Boolean get() = a >= 0 && b > a

    fun tap(now: Long): ABLoop = when {
        a < 0 -> ABLoop(now)
        b < 0 -> if (now > a + MIN_LOOP_MS) ABLoop(a, now) else this
        else -> ABLoop()
    }

    /** Where to jump back to when the item is at [position]: A once B is passed; null when there is no loop to follow. */
    fun back(position: Long): Long? = if (active && position >= b) a else null

    companion object { const val MIN_LOOP_MS = 500L }
}

val SPEED_STEPS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** The next speed up, going round to the slowest after the fastest. */
fun nextSpeed(current: Float): Float = SPEED_STEPS.firstOrNull { it > current + 0.01f } ?: SPEED_STEPS.first()

fun speedLabel(speed: Float): String = "%.2f".format(Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

/** How the picture fills the screen. */
enum class AspectMode { Fit, Fill, Stretch, Wide, Classic }

/**
 * The size the picture is drawn at inside a box of [boxW] x [boxH] (it is centred, and clipped when it is larger): [AspectMode.Fit] shows it
 * whole, [AspectMode.Fill] covers the box, [AspectMode.Stretch] bends it to the box, [AspectMode.Wide] and [AspectMode.Classic] force 16:9 and 4:3.
 */
fun fitSize(mode: AspectMode, videoW: Int, videoH: Int, boxW: Int, boxH: Int): Pair<Int, Int> {
    if (boxW <= 0 || boxH <= 0) return 0 to 0
    if (mode == AspectMode.Stretch || (videoW <= 0 || videoH <= 0) && mode != AspectMode.Wide && mode != AspectMode.Classic) return boxW to boxH
    val (rw, rh) = when (mode) { AspectMode.Wide -> 16 to 9; AspectMode.Classic -> 4 to 3; else -> videoW to videoH }
    val byWidth = boxW to (boxW.toLong() * rh / rw).toInt()
    val byHeight = (boxH.toLong() * rw / rh).toInt() to boxH
    val widthFits = byWidth.second <= boxH
    return if (mode == AspectMode.Fill) (if (widthFits) byHeight else byWidth) else (if (widthFits) byWidth else byHeight)
}

private const val DRAG_SPAN_MS = 120_000L

/** Where a horizontal drag of [dx] over a screen [width] wide takes the position: the whole width is two minutes at most (less for a short item). */
fun dragSeekTarget(from: Long, dx: Float, width: Float, duration: Long): Long {
    if (width <= 0f || duration <= 0) return from
    val span = minOf(duration, DRAG_SPAN_MS)
    return (from + (dx / width * span).toLong()).coerceIn(0L, duration)
}

/** The level (0..1) of brightness or volume after a vertical drag of [dy] pixels (up is negative) on a screen [height] tall. */
fun dragLevel(start: Float, dy: Float, height: Float): Float = if (height <= 0f) start else (start - dy / (height * 0.8f)).coerceIn(0f, 1f)

/** What a double tap at [x] of a screen [width] wide does: -1 back, +1 forward, 0 (the middle) play or pause. */
fun doubleTapDirection(x: Float, width: Float): Int = when {
    width <= 0f -> 0
    x < width * 0.4f -> -1
    x > width * 0.6f -> 1
    else -> 0
}

/** The orientations the lock button goes through: the phone decides, landscape, portrait, as it is now. */
val ORIENTATIONS = listOf(
    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LOCKED,
)

fun nextOrientation(current: Int): Int = ORIENTATIONS[(ORIENTATIONS.indexOf(current) + 1) % ORIENTATIONS.size]

/** Only what a file or a content provider gives is played: no network address comes in through the intent of another app. */
fun playableScheme(scheme: String?): Boolean = scheme == "content" || scheme == "file"

/** One line of the history (what was played). */
class PlayedEntry(val at: Long, val item: PlayItem)

/** The history, newest first: the same item again moves to the top, and only [max] are kept. */
fun addPlayed(list: List<PlayedEntry>, item: PlayItem, at: Long, max: Int = 60): List<PlayedEntry> =
    (listOf(PlayedEntry(at, item)) + list.filter { it.item.uri != item.uri }).take(max)

private fun Any.flat() = toString().replace('\t', ' ').replace('\n', ' ')

fun encodePlayed(list: List<PlayedEntry>): String = list.joinToString("\n") { e ->
    val i = e.item
    listOf(e.at, i.uri, i.title, i.artist, i.album, i.albumId, i.durationMs, if (i.video) 1 else 0, i.mediaId).joinToString("\t") { it.flat() }
}

fun decodePlayed(text: String?): List<PlayedEntry> = text.orEmpty().lines().mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 9 || p[1].isBlank()) return@mapNotNull null
    val at = p[0].toLongOrNull() ?: return@mapNotNull null
    PlayedEntry(at, PlayItem(p[1], p[2], p[3], p[4], p[5].toLongOrNull() ?: 0L, p[6].toLongOrNull() ?: 0L, p[7] == "1", p[8].toLongOrNull() ?: 0L))
}
