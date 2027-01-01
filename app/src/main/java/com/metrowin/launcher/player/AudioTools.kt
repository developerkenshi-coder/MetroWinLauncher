package com.metrowin.launcher.player

import java.io.InputStream
import java.nio.charset.Charset
import kotlin.math.pow

/** The sleep timer set to the end of the album that plays (see [SLEEP_END_ITEM] and [SLEEP_END_QUEUE]). */
const val SLEEP_END_ALBUM = 3

/** The album ends with this item when there is no item after it, or the one after is of another album (no case). */
fun albumEnds(album: String, nextAlbum: String?): Boolean = nextAlbum == null || !album.equals(nextAlbum, ignoreCase = true)

/** What an item is called in the lists of the launcher (counters, favourites, playlists): the id of MediaStore for a song of the phone, else its address. */
fun entryKey(item: PlayItem): String = if (item.mediaId != 0L && !item.video) item.mediaId.toString() else item.uri

/** One line of a synchronised text: [at] is when it starts, in milliseconds. */
class LrcLine(val at: Long, val text: String)

/** The `.lrc` files that go with a song: lines with a time in front, read from a file next to the song. Pure, so it is tested. */
object Lrc {
    const val MAX_BYTES = 256 * 1024
    private const val MAX_LINES = 3000
    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offset = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val word = Regex("""<\d+:\d+(?:[.:]\d+)?>""")

    /** The lines in time order. A line with several times is one line for each; text with no time (the tags of the title, the artist) is left out. */
    fun parse(text: String): List<LrcLine> {
        val shift = offset.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val out = ArrayList<LrcLine>()
        for (raw in text.lineSequence()) {
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty() || stamps.first().range.first != 0) continue
            val words = word.replace(raw.substring(stamps.last().range.last + 1), "").trim()
            for (s in stamps) {
                val frac = s.groupValues[3]
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.toLong() }
                out += LrcLine((s.groupValues[1].toLong() * 60 + s.groupValues[2].toLong()) * 1000 + ms - shift, words)
                if (out.size >= MAX_LINES) return out.sortedBy { it.at }
            }
        }
        return out.sortedBy { it.at.coerceAtLeast(0) }
    }

    /** The line that is sung at [position]: the last one that started; -1 before the first. */
    fun indexAt(lines: List<LrcLine>, position: Long): Int {
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].at <= position) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}

/**
 * The volume a song asks for in its tags (ReplayGain): ID3v2 of the MP3, the comments of FLAC, Ogg Vorbis and Opus. The platform does not give them.
 * Only the first [MAX_BYTES] of the file are read. shortcut: M4A (iTunes tags), APE tags and tags in the middle of an Ogg page are not read, the song then plays as it is.
 */
object ReplayGain {
    const val MAX_BYTES = 256 * 1024
    const val TRACK = "REPLAYGAIN_TRACK_GAIN"
    const val ALBUM = "REPLAYGAIN_ALBUM_GAIN"

    /** "-6.54 dB", "+3,2" or "-6.5": the number; null for anything else or an absurd value. */
    fun parseDb(value: String): Float? =
        value.trim().removeSuffix("dB").removeSuffix("DB").removeSuffix("db").trim().replace(',', '.').toFloatOrNull()?.takeIf { it in -60f..60f }

    /** The volume (0..1) that gives [db]: a song that is too loud is turned down, one that is quiet is never turned up (that would clip). */
    fun volume(db: Float): Float = 10.0.pow(db / 20.0).toFloat().coerceIn(0.01f, 1f)

    fun read(stream: InputStream): Float? = runCatching {
        val buffer = ByteArray(MAX_BYTES)
        var n = 0
        while (n < buffer.size) { val r = stream.read(buffer, n, buffer.size - n); if (r <= 0) break; n += r }
        fromBytes(buffer.copyOf(n))
    }.getOrNull()

    /** The gain of the track (the one of the album when the track has none), in dB. */
    fun fromBytes(b: ByteArray): Float? {
        val tags: Map<String, String> = when {
            b.startsWith("ID3") -> id3(b)
            b.startsWith("fLaC") -> flac(b)
            b.startsWith("OggS") -> ogg(b)
            else -> emptyMap()
        }
        return (tags[TRACK] ?: tags[ALBUM])?.let(::parseDb)
    }

    private fun ByteArray.startsWith(text: String) = size >= text.length && text.indices.all { this[it].toInt() == text[it].code }

    private fun u32le(b: ByteArray, at: Int): Long = (0..3).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xff) shl (8 * i)) }

    private fun syncsafe(b: ByteArray, at: Int): Int = (0..3).fold(0) { acc, i -> (acc shl 7) or (b[at + i].toInt() and 0x7f) }

    private fun u32be(b: ByteArray, at: Int): Int = (0..3).fold(0) { acc, i -> (acc shl 8) or (b[at + i].toInt() and 0xff) }

    private fun id3(b: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        if (b.size < 10) return out
        val version = b[3].toInt()
        val end = minOf(10 + syncsafe(b, 6), b.size)
        var pos = 10
        if (version >= 3 && b[5].toInt() and 0x40 != 0 && pos + 4 <= end) pos += if (version == 4) syncsafe(b, pos) else 4 + u32be(b, pos)
        val head = if (version == 2) 6 else 10
        while (pos + head <= end && b[pos].toInt() != 0) {
            val id = String(b, pos, if (version == 2) 3 else 4, Charsets.ISO_8859_1)
            val size = when (version) { 2 -> (b[pos + 3].toInt() and 0xff shl 16) or (b[pos + 4].toInt() and 0xff shl 8) or (b[pos + 5].toInt() and 0xff); 4 -> syncsafe(b, pos + 4); else -> u32be(b, pos + 4) }
            val body = pos + head
            if (size <= 0 || body + size > end) break
            if (id == "TXXX" || id == "TXX") text(b, body, size)?.let { (key, value) -> out[key.uppercase()] = value }
            pos = body + size
        }
        return out
    }

    /** The description and the value of a user text frame: the encoding byte, then the two texts. */
    private fun text(b: ByteArray, from: Int, size: Int): Pair<String, String>? {
        if (size < 2) return null
        val encoding = b[from].toInt()
        val wide = encoding == 1 || encoding == 2
        val charset: Charset = when (encoding) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; else -> Charsets.UTF_8 }
        val start = from + 1
        val end = from + size
        var stop = start
        while (stop < end) {
            if (!wide && b[stop].toInt() == 0) break
            if (wide && stop + 1 < end && b[stop].toInt() == 0 && b[stop + 1].toInt() == 0 && (stop - start) % 2 == 0) break
            stop++
        }
        if (stop >= end) return null
        val key = String(b, start, stop - start, charset).trim('\uFEFF', '\u0000')
        val valueStart = stop + if (wide) 2 else 1
        if (valueStart > end) return null
        // A UTF-16 value after a byte order mark of its own: the charset UTF_16 reads it when it is there.
        val value = String(b, valueStart, end - valueStart, charset).trim('\uFEFF', '\u0000')
        return key to value
    }

    private fun flac(b: ByteArray): Map<String, String> {
        var pos = 4
        while (pos + 4 <= b.size) {
            val last = b[pos].toInt() and 0x80 != 0
            val type = b[pos].toInt() and 0x7f
            val length = (b[pos + 1].toInt() and 0xff shl 16) or (b[pos + 2].toInt() and 0xff shl 8) or (b[pos + 3].toInt() and 0xff)
            if (type == 4) return comments(b, pos + 4, minOf(pos + 4 + length, b.size))
            if (last) break
            pos += 4 + length
        }
        return emptyMap()
    }

    private fun ogg(b: ByteArray): Map<String, String> {
        val vorbis = indexOf(b, byteArrayOf(3, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()))
        if (vorbis >= 0) return comments(b, vorbis + 7, b.size)
        val opus = indexOf(b, "OpusTags".toByteArray(Charsets.ISO_8859_1))
        return if (opus >= 0) comments(b, opus + 8, b.size) else emptyMap()
    }

    private fun indexOf(b: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..b.size - pattern.size) {
            for (j in pattern.indices) if (b[i + j] != pattern[j]) continue@outer
            return i
        }
        return -1
    }

    /** A block of comments of Vorbis (also in FLAC and Opus): the name of the program, then "KEY=value" entries, each with its length in front. */
    private fun comments(b: ByteArray, from: Int, end: Int): Map<String, String> {
        val out = HashMap<String, String>()
        var pos = from
        if (pos + 4 > end) return out
        pos += 4 + u32le(b, pos).toInt().coerceIn(0, end)
        if (pos + 4 > end) return out
        val count = u32le(b, pos).toInt().coerceIn(0, 4096)
        pos += 4
        repeat(count) {
            if (pos + 4 > end) return out
            val length = u32le(b, pos).toInt()
            pos += 4
            if (length < 0 || pos + length > end) return out
            val entry = String(b, pos, length, Charsets.UTF_8)
            val eq = entry.indexOf('=')
            if (eq > 0) out[entry.substring(0, eq).uppercase()] = entry.substring(eq + 1)
            pos += length
        }
        return out
    }
}

/** How many times each song was played and when last: by [entryKey], newest kept, at most [MAX]. Kept in preferences of the launcher only while the history is on. */
class PlayCounts(private val map: Map<String, Pair<Int, Long>> = emptyMap()) {
    fun count(key: String): Int = map[key]?.first ?: 0

    fun last(key: String): Long = map[key]?.second ?: 0L

    val isEmpty: Boolean get() = map.isEmpty()

    fun bumped(key: String, at: Long): PlayCounts {
        val next = LinkedHashMap(map)
        next[key] = count(key) + 1 to at
        if (next.size > MAX) next.entries.sortedBy { it.value.second }.take(next.size - MAX).forEach { next.remove(it.key) }
        return PlayCounts(next)
    }

    fun encode(): String = map.entries.joinToString("\n") { "${it.value.first}\t${it.value.second}\t${it.key.replace('\n', ' ').replace('\t', ' ')}" }

    companion object {
        const val MAX = 5000

        /** A damaged text gives the lines that can be read. */
        fun decode(text: String?): PlayCounts {
            val map = LinkedHashMap<String, Pair<Int, Long>>()
            text.orEmpty().lines().forEach { line ->
                val p = line.split('\t', limit = 3)
                val n = p.getOrNull(0)?.toIntOrNull()
                val at = p.getOrNull(1)?.toLongOrNull()
                if (p.size == 3 && n != null && n > 0 && at != null && p[2].isNotBlank()) map[p[2]] = n to at
            }
            return PlayCounts(map)
        }
    }
}

/** A song counts as heard after half of it, or half a minute: a touch on "next" does not count. */
fun countsAfter(durationMs: Long): Long = if (durationMs <= 0) 30_000L else minOf(30_000L, durationMs / 2).coerceAtLeast(1_000L)

/** The time listened to music on a day, kept as "day:milliseconds" ([today] is a number such as 20261213); another day starts again at zero. */
object ListenTime {
    /** Today as a number such as 20261213. */
    fun today(): Int = java.time.LocalDate.now().let { it.year * 10_000 + it.monthValue * 100 + it.dayOfMonth }

    fun add(saved: String?, today: Int, ms: Long): String = "$today:${of(saved, today) + ms.coerceAtLeast(0)}"

    fun of(saved: String?, today: Int): Long {
        val p = saved.orEmpty().split(':')
        return if (p.size == 2 && p[0].toIntOrNull() == today) p[1].toLongOrNull()?.coerceAtLeast(0) ?: 0L else 0L
    }
}

/** The curve of the equalizer the user drew (one level in millibels for each band) and the bass boost (0..1000), for one kind of output. */
class EqProfile(val levels: List<Int>, val bass: Int) {
    fun encode(): String = "$bass;" + levels.joinToString(",")

    companion object {
        fun decode(text: String?): EqProfile? {
            val p = text.orEmpty().split(';')
            val bass = p.getOrNull(0)?.toIntOrNull() ?: return null
            if (p.size != 2) return null
            val levels = p[1].split(',').filter { it.isNotBlank() }.map { it.toIntOrNull() ?: return null }
            return EqProfile(levels, bass.coerceIn(0, 1000))
        }
    }
}

/** What the saved queue holds to go on after the process was killed: the items around the one that played (at most [MAX]), where it was and the shuffle. */
class SavedQueue(val items: List<PlayItem>, val index: Int, val position: Long, val shuffle: Boolean) {
    val current: PlayItem? get() = items.getOrNull(index)

    companion object {
        const val MAX = 500

        /** The window of [items] around [index] that is kept, and where [index] is in it. */
        fun window(items: List<PlayItem>, index: Int): Pair<List<PlayItem>, Int> {
            if (items.size <= MAX) return items to index
            val from = (index - MAX / 4).coerceIn(0, items.size - MAX)
            return items.subList(from, from + MAX) to index - from
        }
    }
}

/** The queue as text for the preferences (the items as the history writes them); the place goes with it in [encodePlace]. */
fun encodeQueue(items: List<PlayItem>): String = encodePlayed(items.map { PlayedEntry(0L, it) })

fun decodeQueue(text: String?): List<PlayItem> = decodePlayed(text).map { it.item }

fun encodePlace(index: Int, position: Long, shuffle: Boolean) = "$index\t$position\t${if (shuffle) 1 else 0}"

/** The queue and the place that were saved; null when the two do not agree (an empty queue, an index outside it). */
fun decodeSaved(queue: String?, place: String?): SavedQueue? {
    val items = decodeQueue(queue)
    val p = place.orEmpty().split('\t')
    val index = p.getOrNull(0)?.toIntOrNull() ?: return null
    if (items.isEmpty() || index !in items.indices) return null
    return SavedQueue(items, index, p.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(0) ?: 0L, p.getOrNull(2) == "1")
}

/** Where the files that go with a song of a picked folder are: its address in the folder is the id of a document, and the files beside it share its path. */
object Beside {
    val COVERS = listOf("cover", "folder", "front", "albumart", "album").flatMap { n -> listOf("jpg", "jpeg", "png", "webp").map { "$n.$it" } }

    /** The directory part of a document id ("primary:Music/Album/" for "primary:Music/Album/a.mp3"), or null when it has no recognisable form. */
    fun directory(docId: String): String? {
        val slash = docId.lastIndexOf('/')
        if (slash >= 0) return docId.substring(0, slash + 1)
        val colon = docId.indexOf(':')
        return if (colon >= 0) docId.substring(0, colon + 1) else null
    }

    /** The ids of the cover pictures that may be beside the song. */
    fun covers(docId: String): List<String> = directory(docId)?.let { dir -> COVERS.map { dir + it } }.orEmpty()

    /** The id of the file with the same name and another extension ("a.mp3" to "a.lrc"), or null. */
    fun withExtension(docId: String, ext: String): String? {
        val dir = directory(docId) ?: return null
        val name = docId.substring(dir.length)
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) null else dir + name.substring(0, dot) + "." + ext
    }
}
