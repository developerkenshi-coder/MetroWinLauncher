package com.metrowin.launcher.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

private class Bytes(private val data: ByteArray) : ByteSource {
    override val size: Long get() = data.size.toLong()
    override fun read(pos: Long, len: Int): ByteArray = if (pos < 0 || pos >= data.size) ByteArray(0) else data.copyOfRange(pos.toInt(), minOf(data.size.toLong(), pos + len).toInt())
}

private fun cat(vararg parts: ByteArray) = ByteArrayOutputStream().also { o -> parts.forEach { o.write(it) } }.toByteArray()
private fun be(value: Long, n: Int) = ByteArray(n) { (value shr (8 * (n - 1 - it))).toByte() }

/** A Matroska element: its id bytes, a size in the shortest vint, then the content. */
private fun el(id: Long, vararg content: ByteArray, unknown: Boolean = false): ByteArray {
    val body = cat(*content)
    val idBytes = generateSequence(id) { it shr 8 }.takeWhile { it > 0 }.map { it.toByte() }.toList().reversed().toByteArray()
    val len = (1..8).first { body.size < (1L shl (7 * it)) - 1 }
    val size = if (unknown) be(0x01FFFFFFFFFFFFFFL, 8) else be((1L shl (7 * len)) or body.size.toLong(), len)
    return cat(idBytes, size, body)
}

private fun number(id: Long, value: Long) = el(id, be(value, 4))
private fun atom(startNs: Long, title: String, vararg more: ByteArray) =
    el(0xB6, el(0x91, be(startNs, 8)), el(0x80, el(0x85, title.toByteArray())), *more)

private fun mkv(chaptersFirst: Boolean = true, seek: Boolean = false): ByteArray {
    val chapters = el(0x1043A770, el(0x45B9, atom(0, "Intro"), atom(90_000_000_000, "Part two", atom(95_000_000_000, "Nested")), atom(30_000_000_000, "Middle")))
    val cluster = el(0x1F43B675, number(0xE7, 0), el(0xA3, ByteArray(40)))
    val ebml = el(0x1A45DFA3, el(0x4282, "matroska".toByteArray()))
    if (chaptersFirst) return cat(ebml, el(0x18538067, el(0x1549A966, number(0x2AD7B1, 1000000)), chapters, cluster, cluster))
    // Chapters after the clusters, found by the seek head (its own length does not change with the position it holds).
    val info = el(0x1549A966, number(0x2AD7B1, 1000000))
    fun head(at: Long) = el(0x114D9B74, el(0x4DBB, el(0x53AB, be(0x1043A770, 4)), el(0x53AC, be(at, 4))))
    val at = (if (seek) head(0).size + info.size + cluster.size * 2 else 0).toLong()
    return cat(ebml, el(0x18538067, if (seek) head(at) else ByteArray(0), info, cluster, cluster, chapters))
}

private fun box(type: String, vararg content: ByteArray): ByteArray { val body = cat(*content); return cat(be(body.size + 8L, 4), type.toByteArray(Charsets.ISO_8859_1), body) }

private fun chpl(vararg entries: Pair<Long, String>): ByteArray = box(
    "chpl", byteArrayOf(1, 0, 0, 0), be(0, 4), byteArrayOf(entries.size.toByte()),
    *entries.map { (ms, name) -> cat(be(ms * 10_000, 8), byteArrayOf(name.toByteArray().size.toByte()), name.toByteArray()) }.toTypedArray(),
)

class ChaptersTest {
    @Test
    fun matroskaChaptersComeSortedWithNestedOnesFlattened() {
        val list = Chapters.read(Bytes(mkv()))
        assertEquals(listOf(0L, 30_000L, 90_000L, 95_000L), list.map { it.startMs })
        assertEquals(listOf("Intro", "Middle", "Part two", "Nested"), list.map { it.title })
    }

    @Test
    fun matroskaChaptersAfterTheClustersAreFoundBySeekHead() {
        assertEquals(4, Chapters.read(Bytes(mkv(chaptersFirst = false, seek = true))).size)
        // Without a seek head the clusters end the search: the limit is declared, and nothing crashes.
        assertTrue(Chapters.read(Bytes(mkv(chaptersFirst = false, seek = false))).isEmpty())
    }

    @Test
    fun aSegmentOfUnknownSizeIsRead() {
        val data = cat(el(0x1A45DFA3, el(0x4282, "webm".toByteArray())), el(0x18538067, el(0x1043A770, el(0x45B9, atom(5_000_000_000, "A"))), unknown = true))
        assertEquals(listOf(5_000L), Chapters.read(Bytes(data)).map { it.startMs })
    }

    @Test
    fun hiddenChaptersAreLeftOut() {
        val hidden = el(0xB6, el(0x91, be(1_000_000_000, 8)), el(0x98, byteArrayOf(1)), el(0x80, el(0x85, "Secret".toByteArray())))
        val data = cat(el(0x1A45DFA3, el(0x4282, "matroska".toByteArray())), el(0x18538067, el(0x1043A770, el(0x45B9, atom(0, "Shown"), hidden))))
        assertEquals(listOf("Shown"), Chapters.read(Bytes(data)).map { it.title })
    }

    @Test
    fun mp4ChaptersAreReadFromTheChplAtom() {
        val file = cat(box("ftyp", "isom".toByteArray(), be(0, 4)), box("mdat", ByteArray(100)), box("moov", box("mvhd", ByteArray(20)), box("udta", chpl(0L to "Start", 61_500L to "Più avanti"))))
        val list = Chapters.read(Bytes(file))
        assertEquals(listOf(0L, 61_500L), list.map { it.startMs })
        assertEquals("Più avanti", list[1].title)
    }

    @Test
    fun filesWithoutChaptersOrDamagedGiveNothing() {
        assertTrue(Chapters.read(Bytes(ByteArray(0))).isEmpty())
        assertTrue(Chapters.read(Bytes(cat(box("ftyp", "isom".toByteArray()), box("moov", box("mvhd", ByteArray(20)))))).isEmpty())
        assertTrue(Chapters.read(Bytes(mkv().copyOf(20))).isEmpty())
        // Cut in the middle of the list: the chapters that are whole stay, nothing crashes.
        assertTrue(Chapters.read(Bytes(mkv().copyOf(60))).size < 4)
        assertTrue(Chapters.read(Bytes(ByteArray(200) { 0xFF.toByte() })).isEmpty())
        // A chpl that promises more than it holds gives the entries that are whole.
        val torn = chpl(0L to "One", 5_000L to "Two")
        val file = box("moov", box("udta", torn.copyOf(torn.size - 3)))
        assertEquals(1, Chapters.read(Bytes(cat(box("ftyp", "isom".toByteArray(), be(0, 4)), file))).size)
    }

    @Test
    fun theChapterOfAPositionIsTheLastOneStarted() {
        val list = listOf(Chapter(0, "a"), Chapter(30_000, "b"), Chapter(90_000, "c"))
        assertEquals(0, Chapters.indexAt(list, 0))
        assertEquals(1, Chapters.indexAt(list, 89_999))
        assertEquals(2, Chapters.indexAt(list, 500_000))
        assertEquals(-1, Chapters.indexAt(listOf(Chapter(5_000, "x")), 100))
    }
}
