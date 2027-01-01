package com.metrowin.launcher

import com.metrowin.launcher.photos.GifPalette
import com.metrowin.launcher.photos.GifQuantizer
import com.metrowin.launcher.photos.GifWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Random

class GifWriterTest {
    /** A plain GIF LZW decoder, to read back what the encoder wrote. */
    private fun unlzw(data: ByteArray, minCode: Int): ByteArray {
        val clear = 1 shl minCode
        val eoi = clear + 1
        val out = ByteArrayOutputStream()
        var table = ArrayList<ByteArray>()
        fun reset() { table = ArrayList(); for (i in 0 until clear) table.add(byteArrayOf(i.toByte())); table.add(ByteArray(0)); table.add(ByteArray(0)) }
        reset()
        var bits = minCode + 1
        var pos = 0
        var prev: ByteArray? = null
        while (true) {
            var code = 0
            for (b in 0 until bits) { if (pos / 8 >= data.size) return out.toByteArray(); code = code or (((data[pos / 8].toInt() shr (pos % 8)) and 1) shl b); pos++ }
            if (code == clear) { reset(); bits = minCode + 1; prev = null; continue }
            if (code == eoi) return out.toByteArray()
            val entry = if (code < table.size) table[code] else prev!! + prev[0]
            out.write(entry)
            if (prev != null) table.add(prev + entry[0])
            prev = entry
            if (table.size == (1 shl bits) && bits < 12) bits++
        }
    }

    @Test
    fun whatTheEncoderWritesTheDecoderReadsBack() {
        val rnd = Random(7)
        for (case in listOf(
            ByteArray(1) { 3 }, ByteArray(500) { 0 }, ByteArray(3000) { (it % 7).toByte() },
            ByteArray(20_000) { rnd.nextInt(16).toByte() }, ByteArray(60_000) { rnd.nextInt(256).toByte() },
        )) assertArrayEquals(case, unlzw(GifWriter.lzw(case, 8), 8))
    }

    @Test
    fun aPaletteOfFewColoursKeepsThemAndTheNearestIsFound() {
        val samples = IntArray(300) { if (it % 2 == 0) 0xFF0000 else 0x0000FF }
        val palette = GifPalette.build(samples)
        assertTrue(palette.size <= 256)
        assertTrue(0xFF0000 in palette && 0x0000FF in palette)
        val q = GifQuantizer(palette)
        assertEquals(0xFF0000, palette[q.index(0xF01010)])
        assertEquals(0x0000FF, palette[q.index(0x2020E0)])
    }

    @Test
    fun aGifHasItsHeaderItsLoopAndItsTrailer() {
        val bytes = ByteArrayOutputStream()
        val w = 4; val h = 3
        val palette = GifPalette.build(IntArray(12) { it * 0x101010 and 0xFFFFFF })
        val gif = GifWriter(bytes, w, h, palette)
        gif.frame(IntArray(w * h) { 0xFFFF0000.toInt() }, 100)
        gif.frame(IntArray(w * h) { 0xFF0000FF.toInt() }, 100)
        gif.finish()
        val b = bytes.toByteArray()
        assertEquals("GIF89a", String(b, 0, 6))
        assertEquals(w, b[6].toInt() and 0xff); assertEquals(h, b[8].toInt() and 0xff)
        assertEquals(0x3B, b.last().toInt())
        assertTrue(String(b, Charsets.ISO_8859_1).contains("NETSCAPE2.0"))
        // Two images: two image descriptors.
        assertEquals(2, b.indices.count { b[it].toInt() == 0x2C && it > 800 && b.getOrNull(it + 9)?.toInt() == 0 && b.getOrNull(it + 1)?.toInt() == 0 })
    }

    @Test
    fun framesAreCappedByMemoryAndGoThereAndBack() {
        assertEquals(720, GifWriter.side(720, 10, 4f / 3f))
        // 48 frames at 720 would be 48 x 720 x 540 = 18.7 M pixels, over the 12 M limit: the side comes down.
        val s = GifWriter.side(720, 48, 4f / 3f)
        assertTrue(s < 720 && 48L * s * (s * 3 / 4) <= GifWriter.MAX_PIXELS)
        assertEquals(listOf(0, 1, 2, 3, 2, 1), com.metrowin.launcher.photos.gifOrder(4, true))
        assertEquals(listOf(0, 1), com.metrowin.launcher.photos.gifOrder(2, true))
        assertEquals(listOf(0, 1, 2), com.metrowin.launcher.photos.gifOrder(3, false))
        assertEquals(480 to 360, com.metrowin.launcher.photos.gifSize(4f / 3f, 480))
        assertEquals(270 to 480, com.metrowin.launcher.photos.gifSize(9f / 16f, 480))
    }
}
