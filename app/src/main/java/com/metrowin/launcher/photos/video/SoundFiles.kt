package com.metrowin.launcher.photos.video

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.floor

/** Writes mono 16 bit sound as a WAV file, a piece at a time; the sizes in the header are filled in by [close]. */
class WavWriter(file: File, private val rate: Int) : AutoCloseable {
    private val out = RandomAccessFile(file, "rw").also { it.setLength(0); it.write(ByteArray(44)) }
    private var bytes = 0L

    fun write(samples: FloatArray, count: Int = samples.size) {
        val b = ByteArray(count * 2)
        for (i in 0 until count) { val v = samples[i].toInt().coerceIn(-32768, 32767); b[i * 2] = v.toByte(); b[i * 2 + 1] = (v shr 8).toByte() }
        out.write(b)
        bytes += b.size
    }

    override fun close() {
        out.seek(0)
        out.write(header(bytes, rate))
        out.close()
    }

    companion object {
        /** The 44 bytes that open a mono 16 bit WAV file holding [dataBytes] bytes of sound. */
        fun header(dataBytes: Long, rate: Int): ByteArray {
            fun le(v: Long, n: Int) = ByteArray(n) { (v shr (8 * it)).toByte() }
            return "RIFF".toByteArray() + le(36 + dataBytes, 4) + "WAVEfmt ".toByteArray() + le(16, 4) + le(1, 2) + le(1, 2) + le(rate.toLong(), 4) + le(rate * 2L, 4) + le(2, 2) + le(16, 2) + "data".toByteArray() + le(dataBytes, 4)
        }
    }
}

/** Brings mono sound from one rate to another by joining the nearest samples with a line; it keeps its place between pieces, so sound can be given in any sizes. */
class LinearResampler(private val from: Int, private val to: Int) {
    private var position = 0.0
    private var last = 0f
    private var first = true

    /** The samples of [input] ([count] of them) at the new rate. */
    fun push(input: FloatArray, count: Int = input.size): FloatArray {
        if (from == to) return input.copyOf(count)
        val step = from.toDouble() / to
        val out = ArrayList<Float>((count / step).toInt() + 2)
        // The position is counted from the last sample of the piece before, which is at -1.
        if (first && count > 0) { last = input[0]; first = false }
        while (position < count) {
            val i = floor(position).toInt()
            val frac = (position - i).toFloat()
            val a = if (i < 0) last else input[i]
            val b = if (i + 1 < count) input[i + 1] else a
            out.add(a + (b - a) * frac)
            position += step
        }
        position -= count
        if (count > 0) last = input[count - 1]
        return out.toFloatArray()
    }
}

/** The loudness of sound along its length: one number from 0 to 255 for each [windowSamples], the biggest swing in it. Pure, so it is tested; the timeline draws these. */
object Peaks {
    const val WINDOW_MS = 50

    fun of(samples: FloatArray, count: Int, windowSamples: Int): ByteArray {
        val n = (count + windowSamples - 1) / windowSamples
        return ByteArray(n) { w ->
            var m = 0f
            for (i in w * windowSamples until minOf(count, (w + 1) * windowSamples)) m = maxOf(m, abs(samples[i]))
            (m / 32768f * 255f).toInt().coerceIn(0, 255).toByte()
        }
    }

    /** The biggest of the numbers of [peaks] from [fromIndex] up to [toIndex], 0 to 1; 0 where there are none. */
    fun max(peaks: ByteArray, fromIndex: Int, toIndex: Int): Float {
        var m = 0
        for (i in fromIndex.coerceAtLeast(0) until toIndex.coerceAtMost(peaks.size)) m = maxOf(m, peaks[i].toInt() and 0xff)
        return m / 255f
    }
}
