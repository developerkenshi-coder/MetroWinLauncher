package com.metrowin.launcher.photos

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * A GIF encoder, written out in full (the platform has none): a palette of 256 colours made once for the whole animation, and frames written one after the other, so that only one frame
 * is in memory at a time. Pure Kotlin, so it is tested by decoding what it writes.
 */
object GifPalette {
    /** At most [size] colours (as 0xRRGGBB) that stand for [samples] (0xRRGGBB each), by median cut: the box with the widest spread is split at its middle until there are enough boxes. */
    fun build(samples: IntArray, size: Int = 256): IntArray {
        if (samples.isEmpty()) return intArrayOf(0)
        val boxes = ArrayList<IntArray>().apply { add(samples.copyOf()) }
        fun channel(c: Int, shift: Int) = (c shr shift) and 0xff
        fun spread(box: IntArray, shift: Int): Int { var lo = 255; var hi = 0; for (c in box) { val v = channel(c, shift); if (v < lo) lo = v; if (v > hi) hi = v }; return hi - lo }
        while (boxes.size < size) {
            // The box with the widest spread in any one colour, that has more than one pixel.
            var best = -1
            var bestSpread = 0
            var bestShift = 16
            for ((i, b) in boxes.withIndex()) {
                if (b.size < 2) continue
                for (shift in intArrayOf(16, 8, 0)) { val s = spread(b, shift); if (s > bestSpread) { bestSpread = s; best = i; bestShift = shift } }
            }
            if (best < 0) break
            val box = boxes.removeAt(best)
            val sorted = box.sortedBy { channel(it, bestShift) }
            val half = sorted.size / 2
            boxes.add(sorted.subList(0, half).toIntArray())
            boxes.add(sorted.subList(half, sorted.size).toIntArray())
        }
        return IntArray(boxes.size) { i ->
            val b = boxes[i]
            var r = 0L; var g = 0L; var bl = 0L
            for (c in b) { r += channel(c, 16); g += channel(c, 8); bl += channel(c, 0) }
            val n = b.size.coerceAtLeast(1)
            ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (bl / n).toInt()
        }
    }
}

/** Finds the palette entry nearest to a colour; the answers are kept by the five top bits of each channel, so a frame is a few table lookups per pixel. */
class GifQuantizer(private val palette: IntArray) {
    private val cache = IntArray(32768) { -1 }

    fun index(rgb: Int): Int {
        val key = ((rgb shr 19 and 31) shl 10) or ((rgb shr 11 and 31) shl 5) or (rgb shr 3 and 31)
        val hit = cache[key]
        if (hit >= 0) return hit
        val r = rgb shr 16 and 0xff; val g = rgb shr 8 and 0xff; val b = rgb and 0xff
        var best = 0
        var bestD = Int.MAX_VALUE
        for (i in palette.indices) {
            val p = palette[i]
            val dr = (p shr 16 and 0xff) - r; val dg = (p shr 8 and 0xff) - g; val db = (p and 0xff) - b
            val d = dr * dr + dg * dg + db * db
            if (d < bestD) { bestD = d; best = i }
        }
        cache[key] = best
        return best
    }
}

/** Writes a looping GIF of [width] by [height] to [out], with a global [palette]; call [frame] for each image, then [finish]. */
class GifWriter(private val out: OutputStream, private val width: Int, private val height: Int, palette: IntArray) {
    private val quantizer = GifQuantizer(palette)

    init {
        out.write("GIF89a".toByteArray())
        out.write(short(width)); out.write(short(height))
        // A global table of 256 colours, 8 bits of colour; the background is the first colour.
        out.write(0xF7); out.write(0); out.write(0)
        for (i in 0 until 256) { val c = palette.getOrElse(i) { 0 }; out.write(c shr 16 and 0xff); out.write(c shr 8 and 0xff); out.write(c and 0xff) }
        // Loop for ever.
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B)); out.write("NETSCAPE2.0".toByteArray()); out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
    }

    private fun short(v: Int) = byteArrayOf((v and 0xff).toByte(), (v shr 8 and 0xff).toByte())

    /** One image: [argb] is [width] by [height] pixels, shown for [delayMs]. */
    fun frame(argb: IntArray, delayMs: Int) {
        // Graphic control: the picture stays until the next one covers it; the time is in hundredths of a second.
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04)); out.write(short((delayMs / 10).coerceAtLeast(2))); out.write(byteArrayOf(0x00, 0x00))
        out.write(0x2C); out.write(short(0)); out.write(short(0)); out.write(short(width)); out.write(short(height)); out.write(0x00)
        val indices = ByteArray(width * height) { quantizer.index(argb[it] and 0xFFFFFF).toByte() }
        out.write(8)
        val data = lzw(indices, 8)
        var i = 0
        while (i < data.size) { val n = minOf(255, data.size - i); out.write(n); out.write(data, i, n); i += n }
        out.write(0)
    }

    fun finish() { out.write(0x3B); out.flush() }

    companion object {
        /** The most pixels all the frames of one GIF may have together (they are held in memory at once): about 50 MB. */
        const val MAX_PIXELS = 12_000_000

        /** The longest side for [frames] frames of a picture [ratio] (width over height) when [wanted] would take too much memory: [wanted] or less. */
        fun side(wanted: Int, frames: Int, ratio: Float): Int {
            var side = wanted
            while (side > 120) {
                val w = if (ratio >= 1f) side else (side * ratio).toInt()
                val h = if (ratio >= 1f) (side / ratio).toInt() else side
                if (frames.toLong() * w * h <= MAX_PIXELS) break
                side -= 40
            }
            return side
        }

        /** Writes the whole animation: [frames] (each [width] by [height] ARGB pixels) shown [delayMs] each, in a palette made from all of them. */
        fun encode(out: OutputStream, width: Int, height: Int, frames: List<IntArray>, delayMs: Int) {
            val step = ((frames.sumOf { it.size.toLong() } / 30_000).toInt()).coerceAtLeast(1)
            val samples = ArrayList<Int>()
            for (f in frames) { var i = 0; while (i < f.size) { samples.add(f[i] and 0xFFFFFF); i += step } }
            val writer = GifWriter(out, width, height, GifPalette.build(samples.toIntArray()))
            frames.forEach { writer.frame(it, delayMs) }
            writer.finish()
        }

        /** The GIF variable-length LZW of [indices] (each a palette number below 1 shl [minCode]), as the bytes that go into the sub-blocks. */
        fun lzw(indices: ByteArray, minCode: Int): ByteArray {
            val clear = 1 shl minCode
            val eoi = clear + 1
            val out = ByteArrayOutputStream()
            var cur = 0
            var have = 0
            var bits = minCode + 1
            var maxCode = (1 shl bits) - 1
            var free = eoi + 1
            val dict = HashMap<Int, Int>()
            fun write(code: Int) { cur = cur or (code shl have); have += bits; while (have >= 8) { out.write(cur and 0xff); cur = cur ushr 8; have -= 8 } }
            fun output(code: Int, reset: Boolean = false) {
                write(code)
                if (reset) { bits = minCode + 1; maxCode = (1 shl bits) - 1 }
                else if (free > maxCode && bits < 12) { bits++; maxCode = (1 shl bits) - 1 }
            }
            output(clear)
            if (indices.isEmpty()) { output(eoi); if (have > 0) out.write(cur and 0xff); return out.toByteArray() }
            var prefix = indices[0].toInt() and 0xff
            for (n in 1 until indices.size) {
                val k = indices[n].toInt() and 0xff
                val key = (prefix shl 8) or k
                val found = dict[key]
                if (found != null) { prefix = found; continue }
                output(prefix)
                if (free < 4096) dict[key] = free++ else { dict.clear(); free = eoi + 1; output(clear, reset = true) }
                prefix = k
            }
            output(prefix)
            output(eoi)
            if (have > 0) out.write(cur and 0xff)
            return out.toByteArray()
        }
    }
}
