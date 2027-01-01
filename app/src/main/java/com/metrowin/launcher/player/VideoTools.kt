package com.metrowin.launcher.player

import android.view.KeyEvent
import com.metrowin.launcher.files.FileKinds
import com.metrowin.launcher.music.FolderRules
import java.util.Locale

// Pure helpers of the video player (subtitles, languages, frames, keys, books of what the user keeps per video), tested without a phone.

// ---- subtitles: delay and look

/** Steps of the subtitle delay in the panel, in milliseconds. */
val DELAY_STEPS = listOf(-1000L, -100L, 100L, 1000L)
const val DELAY_MAX_MS = 60_000L

fun clampDelay(ms: Long): Long = ms.coerceIn(-DELAY_MAX_MS, DELAY_MAX_MS)

/** "+0.1 s", "-1.5 s", "0 s". */
fun delayLabel(ms: Long): String = if (ms == 0L) "0 s" else "%+.1f s".format(Locale.ROOT, ms / 1000.0)

/** Sizes (sp), colours (ARGB) and background strengths a subtitle can have. */
val SUB_SIZES = listOf(16, 20, 26, 32, 40)
val SUB_COLORS = listOf(0xFFFFFFFFL, 0xFFFFEB3BL, 0xFF80DEEAL, 0xFFA5D6A7L)
val SUB_BACKS = listOf(0f, 0.55f, 1f)

fun cycle(index: Int, count: Int): Int = (index + 1) % count

// ---- languages

private val BIBLIOGRAPHIC = mapOf(
    "ger" to "de", "fre" to "fr", "chi" to "zh", "dut" to "nl", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro", "slo" to "sk",
    "ice" to "is", "mac" to "mk", "may" to "ms", "tib" to "bo", "wel" to "cy", "arm" to "hy", "baq" to "eu", "bur" to "my", "geo" to "ka", "alb" to "sq",
)
private val ISO3: Map<String, String> by lazy {
    Locale.getISOLanguages().mapNotNull { c -> runCatching { Locale.forLanguageTag(c).isO3Language to c }.getOrNull() }.toMap()
}

/** A language code as two letters when it can be ("ita", "ger", "it-IT", "IT" all give what they mean); an unknown code comes back as it was, in lower case. */
fun normLang(code: String): String {
    val c = code.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    return if (c.length == 2) c else BIBLIOGRAPHIC[c] ?: ISO3[c] ?: c
}

/** The name of a language written in full in the language of [display] ("italiano"); the code itself when it is not known. */
fun languageName(code: String, display: Locale): String {
    val n = normLang(code)
    if (n.isBlank() || n == "und") return ""
    val name = Locale.forLanguageTag(n).getDisplayLanguage(display)
    return if (name.isBlank() || name.equals(n, ignoreCase = true)) code.trim() else name
}

/** "2 italiano": the number of the track and its language in full. */
fun trackLabel(number: Int, lang: String, display: Locale): String = "$number ${languageName(lang, display)}".trim()

/** The languages to look for: the ones the user wrote (commas or spaces), else the language of the phone. */
fun preferredLanguages(text: String, phone: String): List<String> =
    text.split(',', ' ', ';').map { normLang(it) }.filter { it.isNotBlank() }.distinct().ifEmpty { listOf(normLang(phone)) }

/** The place in [langs] of the first language of [preferred] that the tracks have, -1 for none. */
fun pickLanguage(langs: List<String>, preferred: List<String>): Int {
    val known = langs.map { normLang(it) }
    for (p in preferred) known.indexOf(p).takeIf { it >= 0 }?.let { return it }
    return -1
}

/** The language a subtitle file name says: "film.it.srt" gives "it"; "film.srt" gives "". */
fun subtitleLang(fileName: String): String {
    val base = fileName.substringBeforeLast('.')
    val last = base.substringAfterLast('.', "")
    return if (last.length in 2..3 && last.all { it.isLetter() }) last else ""
}

// ---- frames

/** Milliseconds of one frame at [fps]; 30 frames a second when the file does not say (or says something absurd). */
fun frameMs(fps: Float): Long = (1000f / (if (fps in 1f..240f) fps else 30f)).toLong().coerceAtLeast(1L)

/** Where one frame forward ([dir] 1) or back (-1) from [position] is. */
fun stepTarget(position: Long, frame: Long, dir: Int, duration: Long): Long =
    (position + dir * frame).coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)

// ---- folder queue

/** The videos that follow [current] among the [names] of its folder, in natural order ("2" before "10"): what a series wants after the episode that was opened. */
fun followingInFolder(current: String, names: List<String>): List<String> {
    val videos = names.filter { FileKinds.isVideo(it) }.sortedWith { a, b -> FolderRules.natural(a, b) }
    val at = videos.indexOf(current)
    return if (at < 0) emptyList() else videos.drop(at + 1)
}

// ---- what the file says about itself

/** A codec by the name people know it, from its mime type. */
fun friendlyCodec(mime: String): String = when (mime.lowercase(Locale.ROOT)) {
    "video/av01" -> "AV1"; "video/hevc" -> "HEVC (H.265)"; "video/avc" -> "H.264"; "video/x-vnd.on2.vp9" -> "VP9"; "video/x-vnd.on2.vp8" -> "VP8"
    "video/dolby-vision" -> "Dolby Vision"; "video/mp4v-es" -> "MPEG-4"; "video/mpeg2" -> "MPEG-2"; "video/3gpp" -> "H.263"
    "audio/ac3" -> "AC-3"; "audio/eac3" -> "E-AC-3"; "audio/eac3-joc" -> "Dolby Atmos"; "audio/vnd.dts" -> "DTS"; "audio/vnd.dts.hd" -> "DTS-HD"
    "audio/true-hd" -> "TrueHD"; "audio/opus" -> "Opus"; "audio/mp4a-latm" -> "AAC"; "audio/mpeg" -> "MP3"; "audio/vorbis" -> "Vorbis"; "audio/flac" -> "FLAC"
    else -> mime.substringAfter('/').uppercase(Locale.ROOT)
}

fun humanSize(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(Locale.ROOT, bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(Locale.ROOT, bytes / 1048576.0)
    else -> "%.2f GB".format(Locale.ROOT, bytes / 1073741824.0)
}

fun bitrateLabel(bps: Long): String = when {
    bps <= 0 -> ""
    bps >= 1_000_000 -> "%.1f Mb/s".format(Locale.ROOT, bps / 1_000_000.0)
    else -> "${bps / 1000} kb/s"
}

fun fpsLabel(fps: Float): String = if (fps <= 0f) "" else "%.2f".format(Locale.ROOT, fps).trimEnd('0').trimEnd('.') + " fps"

/** What the file is made of, as the panel of information shows it. Empty text means unknown. */
class VideoInfo(
    val videoMime: String = "", val audioMime: String = "", val width: Int = 0, val height: Int = 0, val fps: Float = 0f, val bitrate: Long = 0L,
    val durationMs: Long = 0L, val bytes: Long = -1L, val tracks: Int = 0, val name: String = "",
)

// ---- sleep timer at the end of an item

const val SLEEP_END_ITEM = 1
const val SLEEP_END_QUEUE = 2

/** Whether the sleep timer set to [mode] stops the player now that an item ended ([last]: it was the last of the queue). */
fun stopsAtEnd(mode: Int, last: Boolean): Boolean = mode == SLEEP_END_ITEM || (mode == SLEEP_END_QUEUE && last)

// ---- zoom

fun clampZoom(zoom: Float): Float = zoom.coerceIn(1f, MAX_ZOOM)
const val MAX_ZOOM = 5f

/** The shift on one axis kept so the picture, magnified by [zoom] in a box [size] wide, never leaves a gap at the edge. */
fun clampPan(offset: Float, zoom: Float, size: Float): Float {
    val max = (zoom - 1f).coerceAtLeast(0f) * size / 2f
    return offset.coerceIn(-max, max)
}

// ---- keys

enum class KeyCmd { None, Toggle, Back, Forward, VolumeUp, VolumeDown, Aspect, Mute, Next, Previous }

/** What a key of a keyboard or a remote control does in the player. */
fun keyCommand(keyCode: Int): KeyCmd = when (keyCode) {
    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_DPAD_CENTER -> KeyCmd.Toggle
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_J -> KeyCmd.Back
    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_L -> KeyCmd.Forward
    KeyEvent.KEYCODE_DPAD_UP -> KeyCmd.VolumeUp
    KeyEvent.KEYCODE_DPAD_DOWN -> KeyCmd.VolumeDown
    KeyEvent.KEYCODE_F -> KeyCmd.Aspect
    KeyEvent.KEYCODE_M -> KeyCmd.Mute
    KeyEvent.KEYCODE_N -> KeyCmd.Next
    KeyEvent.KEYCODE_P -> KeyCmd.Previous
    else -> KeyCmd.None
}

// ---- snapshot and preview

/** The name of the file of a saved picture: the title (letters, digits and a few signs) and the place in the video. */
fun snapshotName(title: String, position: Long): String {
    val clean = title.map { if (it.isLetterOrDigit() || it in "._- ") it else '_' }.joinToString("").trim().take(60).ifEmpty { "video" }
    return "${clean}_${clock(position).replace(':', '-')}.jpg"
}

/** Frames for the preview are asked at most every two seconds of the video: close places share one. */
fun previewBucket(ms: Long): Long = ms.coerceAtLeast(0L) / 2000L

// ---- what is kept per video

private fun String.flatText() = replace('\t', ' ').replace('\n', ' ')

/** The delay of the subtitles of each video, newest last, at most [MAX] of them. */
class DelayBook(private val map: LinkedHashMap<String, Long> = LinkedHashMap()) {
    operator fun get(uri: String): Long = map[uri] ?: 0L

    fun put(uri: String, delay: Long) {
        map.remove(uri)
        if (delay != 0L) map[uri] = clampDelay(delay)
        while (map.size > MAX) map.remove(map.keys.first())
    }

    fun encode(): String = map.entries.joinToString("\n") { "${it.value}\t${it.key.flatText()}" }

    companion object {
        const val MAX = 200

        fun decode(text: String?): DelayBook {
            val map = LinkedHashMap<String, Long>()
            text.orEmpty().lines().forEach { line ->
                val p = line.split('\t', limit = 2)
                val v = p.getOrNull(0)?.toLongOrNull()
                if (p.size == 2 && v != null && v != 0L && p[1].isNotBlank()) map[p[1]] = clampDelay(v)
            }
            return DelayBook(map)
        }
    }
}

/** The videos watched to the end (95% or more), newest last, at most [MAX]. */
class WatchedBook(private val set: LinkedHashSet<String> = LinkedHashSet()) {
    operator fun contains(uri: String) = uri in set

    fun add(uri: String) {
        set.remove(uri)
        set.add(uri)
        while (set.size > MAX) set.remove(set.first())
    }

    fun encode(): String = set.joinToString("\n") { it.flatText() }

    companion object {
        const val MAX = 1000

        fun decode(text: String?) = WatchedBook(text.orEmpty().lines().filter { it.isNotBlank() }.toCollection(LinkedHashSet()))
    }
}

/** Whether [position] of an item [duration] long counts as watched: 95% or more. */
fun isWatched(position: Long, duration: Long): Boolean = duration > 0 && position >= duration * 95 / 100

class Bookmark(val ms: Long, val name: String)

/** The named points of each video, in time order; at most [PER_VIDEO] for one video and [MAX] videos. */
class BookmarkBook(private val map: LinkedHashMap<String, List<Bookmark>> = LinkedHashMap()) {
    operator fun get(uri: String): List<Bookmark> = map[uri].orEmpty()

    fun add(uri: String, ms: Long, name: String) {
        val list = (get(uri) + Bookmark(ms.coerceAtLeast(0L), name.flatText().trim().take(60))).sortedBy { it.ms }.take(PER_VIDEO)
        map.remove(uri)
        map[uri] = list
        while (map.size > MAX) map.remove(map.keys.first())
    }

    fun remove(uri: String, index: Int) {
        val list = get(uri).toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        map.remove(uri)
        if (list.isNotEmpty()) map[uri] = list
    }

    fun encode(): String = map.entries.flatMap { (uri, list) -> list.map { "${uri.flatText()}\t${it.ms}\t${it.name}" } }.joinToString("\n")

    companion object {
        const val PER_VIDEO = 50
        const val MAX = 100

        fun decode(text: String?): BookmarkBook {
            val grouped = LinkedHashMap<String, MutableList<Bookmark>>()
            text.orEmpty().lines().forEach { line ->
                val p = line.split('\t', limit = 3)
                val ms = p.getOrNull(1)?.toLongOrNull()
                if (p.size == 3 && ms != null && ms >= 0 && p[0].isNotBlank()) grouped.getOrPut(p[0]) { ArrayList() }.add(Bookmark(ms, p[2]))
            }
            return BookmarkBook(LinkedHashMap(grouped.mapValues { e -> e.value.sortedBy { it.ms }.take(PER_VIDEO) }))
        }
    }
}
