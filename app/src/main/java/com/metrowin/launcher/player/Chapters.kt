package com.metrowin.launcher.player

import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** One chapter of a video: where it starts and its name (empty when the file gives none). */
class Chapter(val startMs: Long, val title: String)

/** Random access to the bytes of a file, so the parsers read only the boxes and elements they need (a video is gigabytes). */
interface ByteSource {
    val size: Long

    /** Up to [len] bytes from [pos]; fewer (or none) at the end of the file. */
    fun read(pos: Long, len: Int): ByteArray
}

class ChannelSource(private val channel: FileChannel) : ByteSource {
    override val size: Long get() = channel.size()

    override fun read(pos: Long, len: Int): ByteArray {
        if (pos < 0 || len <= 0 || pos >= size) return ByteArray(0)
        val buffer = ByteBuffer.allocate(len)
        var at = pos
        while (buffer.hasRemaining()) { val n = channel.read(buffer, at); if (n <= 0) break; at += n }
        return buffer.array().copyOf(buffer.position())
    }
}

/**
 * The chapters a video file carries, read without a library: the Matroska/WebM chapter list and the Nero `chpl` atom of MP4/M4V/M4B. A damaged
 * file gives the chapters that could be read, never a crash. Limits (shortcut): the chapters of a QuickTime text track (`chap` reference, made by
 * Apple tools) are not read, a Matroska file with its chapters after the clusters and no seek head shows none, and ordered or nested editions are
 * flattened; upgrade when a real file needs it.
 */
object Chapters {
    private const val MAX_CHAPTERS = 500
    private const val MAX_TOP_ELEMENTS = 5_000

    private const val SEGMENT = 0x18538067L
    private const val SEEK_HEAD = 0x114D9B74L
    private const val SEEK = 0x4DBBL
    private const val SEEK_ID = 0x53ABL
    private const val SEEK_POSITION = 0x53ACL
    private const val CLUSTER = 0x1F43B675L
    private const val CHAPTERS = 0x1043A770L
    private const val EDITION = 0x45B9L
    private const val ATOM = 0xB6L
    private const val TIME_START = 0x91L
    private const val HIDDEN = 0x98L
    private const val DISPLAY = 0x80L
    private const val STRING = 0x85L

    fun read(src: ByteSource): List<Chapter> = runCatching {
        val head = src.read(0, 8)
        val found = when {
            head.size >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> matroska(src)
            head.size >= 8 -> mp4(src)
            else -> emptyList()
        }
        found.sortedBy { it.startMs }.distinctBy { it.startMs }.take(MAX_CHAPTERS)
    }.getOrDefault(emptyList())

    /** The place in [chapters] (sorted) of the one that [positionMs] is in, -1 before the first. */
    fun indexAt(chapters: List<Chapter>, positionMs: Long): Int = chapters.indexOfLast { it.startMs <= positionMs }

    // ---- MP4: moov / udta / chpl

    private class Box(val start: Long, val end: Long)

    private fun u32(b: ByteArray, at: Int): Long = (0 until 4).fold(0L) { acc, i -> acc shl 8 or (b[at + i].toLong() and 0xFF) }
    private fun u64(b: ByteArray, at: Int): Long = (0 until 8).fold(0L) { acc, i -> acc shl 8 or (b[at + i].toLong() and 0xFF) }

    private fun findBox(src: ByteSource, from: Long, to: Long, type: String): Box? {
        var pos = from
        while (pos + 8 <= to) {
            val h = src.read(pos, 16)
            if (h.size < 8) return null
            var size = u32(h, 0)
            var header = 8
            if (size == 1L && h.size >= 16) { size = u64(h, 8); header = 16 } else if (size == 0L) size = to - pos
            if (size < header) return null
            if (String(h, 4, 4, Charsets.ISO_8859_1) == type) return Box(pos + header, minOf(pos + size, to))
            pos += size
        }
        return null
    }

    private fun mp4(src: ByteSource): List<Chapter> {
        val moov = findBox(src, 0, src.size, "moov") ?: return emptyList()
        val udta = findBox(src, moov.start, moov.end, "udta") ?: return emptyList()
        val chpl = findBox(src, udta.start, udta.end, "chpl") ?: return emptyList()
        return chpl(src.read(chpl.start, minOf(chpl.end - chpl.start, 1_000_000L).toInt()))
    }

    /** version, flags, (a reserved word from version 1 on), a count, then per chapter a time in 100 ns units and a name with its length in front. */
    private fun chpl(b: ByteArray): List<Chapter> {
        if (b.size < 5) return emptyList()
        var at = 4 + if (b[0].toInt() == 1) 4 else 0
        if (at >= b.size) return emptyList()
        val count = b[at++].toInt() and 0xFF
        val out = ArrayList<Chapter>()
        repeat(count) {
            if (at + 9 > b.size) return out
            val start = u64(b, at) / 10_000
            val len = b[at + 8].toInt() and 0xFF
            at += 9
            if (at + len > b.size) return out
            out += Chapter(start, String(b, at, len, Charsets.UTF_8).trim())
            at += len
        }
        return out
    }

    // ---- Matroska / WebM: segment / chapters / edition / atom

    private class El(val id: Long, val start: Long, val end: Long)

    private class Head(val id: Long, val size: Long, val length: Int)

    /** The id and size of the element at [pos] (size -1 when the file does not say), or null when they cannot be read. */
    private fun head(src: ByteSource, pos: Long): Head? {
        val b = src.read(pos, 12)
        if (b.isEmpty()) return null
        val idLen = Integer.numberOfLeadingZeros(b[0].toInt() and 0xFF) - 24 + 1
        if (idLen !in 1..4 || b.size <= idLen) return null
        var id = 0L
        for (i in 0 until idLen) id = id shl 8 or (b[i].toLong() and 0xFF)
        val first = b[idLen].toInt() and 0xFF
        val sizeLen = Integer.numberOfLeadingZeros(first) - 24 + 1
        if (sizeLen !in 1..8 || b.size < idLen + sizeLen) return null
        var size = (first and (0xFF shr sizeLen)).toLong()
        var ones = size == (0xFF shr sizeLen).toLong()
        for (i in 1 until sizeLen) { val v = b[idLen + i].toLong() and 0xFF; size = size shl 8 or v; if (v != 0xFFL) ones = false }
        return Head(id, if (ones) -1 else size, idLen + sizeLen)
    }

    private fun children(src: ByteSource, from: Long, to: Long): Sequence<El> = sequence {
        var p = from
        while (p < to) {
            val h = head(src, p) ?: break
            val end = if (h.size < 0) to else minOf(to, p + h.length + h.size)
            yield(El(h.id, p + h.length, end))
            p = end
        }
    }

    private fun uint(src: ByteSource, e: El): Long = src.read(e.start, minOf(e.end - e.start, 8L).toInt()).fold(0L) { acc, v -> acc shl 8 or (v.toLong() and 0xFF) }

    private fun text(src: ByteSource, e: El): String = String(src.read(e.start, minOf(e.end - e.start, 512L).toInt()), Charsets.UTF_8).trimEnd('\u0000').trim()

    private fun matroska(src: ByteSource): List<Chapter> {
        val ebml = head(src, 0) ?: return emptyList()
        if (ebml.size < 0) return emptyList()
        val segmentAt = ebml.length + ebml.size
        val segment = head(src, segmentAt)?.takeIf { it.id == SEGMENT } ?: return emptyList()
        val base = segmentAt + segment.length
        val end = if (segment.size < 0) src.size else minOf(src.size, base + segment.size)
        var seek = -1L
        var jumped = false
        var pos = base
        var steps = 0
        while (pos < end && steps++ < MAX_TOP_ELEMENTS) {
            val h = head(src, pos) ?: return emptyList()
            val dataEnd = if (h.size < 0) end else minOf(end, pos + h.length + h.size)
            when (h.id) {
                CHAPTERS -> return chapters(src, pos + h.length, dataEnd)
                SEEK_HEAD -> seek = chaptersSeek(src, pos + h.length, dataEnd).takeIf { it >= 0 } ?: seek
                CLUSTER -> {
                    // The clusters hold the film: the chapters are not among them, so go where the seek head says, once.
                    if (jumped || seek < 0) return emptyList()
                    jumped = true
                    pos = base + seek
                    continue
                }
            }
            if (h.size < 0) return emptyList()
            pos = dataEnd
        }
        return emptyList()
    }

    /** Where the seek head says the chapters are, from the start of the segment; -1 when it does not say. */
    private fun chaptersSeek(src: ByteSource, from: Long, to: Long): Long {
        for (entry in children(src, from, to)) {
            if (entry.id != SEEK) continue
            var id = 0L
            var at = -1L
            for (k in children(src, entry.start, entry.end)) when (k.id) { SEEK_ID -> id = uint(src, k); SEEK_POSITION -> at = uint(src, k) }
            if (id == CHAPTERS) return at
        }
        return -1L
    }

    private fun chapters(src: ByteSource, from: Long, to: Long): List<Chapter> {
        val out = ArrayList<Chapter>()
        val edition = children(src, from, to).firstOrNull { it.id == EDITION } ?: return out
        fun atom(a: El) {
            if (out.size >= MAX_CHAPTERS) return
            var start = -1L
            var title = ""
            var hidden = false
            val nested = ArrayList<El>()
            for (k in children(src, a.start, a.end)) when (k.id) {
                TIME_START -> start = uint(src, k) / 1_000_000
                HIDDEN -> hidden = uint(src, k) != 0L
                DISPLAY -> if (title.isEmpty()) title = children(src, k.start, k.end).firstOrNull { it.id == STRING }?.let { text(src, it) }.orEmpty()
                ATOM -> nested += k
            }
            if (!hidden && start >= 0) out += Chapter(start, title)
            nested.forEach(::atom)
        }
        children(src, edition.start, edition.end).filter { it.id == ATOM }.forEach(::atom)
        return out
    }
}
