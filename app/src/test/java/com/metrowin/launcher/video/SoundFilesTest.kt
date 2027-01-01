package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.LinearResampler
import com.metrowin.launcher.photos.video.Peaks
import com.metrowin.launcher.photos.video.VoiceSplit
import com.metrowin.launcher.photos.video.WavWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SoundFilesTest {
    @Test
    fun theWavHeaderHasTheRightSizesAndRate() {
        val h = WavWriter.header(1000, 48_000)
        assertEquals(44, h.size)
        assertEquals("RIFF", String(h, 0, 4)); assertEquals("WAVE", String(h, 8, 4)); assertEquals("data", String(h, 36, 4))
        fun int(at: Int) = (h[at].toInt() and 0xff) or ((h[at + 1].toInt() and 0xff) shl 8) or ((h[at + 2].toInt() and 0xff) shl 16) or ((h[at + 3].toInt() and 0xff) shl 24)
        assertEquals(1036, int(4)); assertEquals(48_000, int(24)); assertEquals(96_000, int(28)); assertEquals(1000, int(40))
    }

    @Test
    fun aWavFileIsWrittenInPiecesAndClosedWithItsSizes() {
        val f = File.createTempFile("wavtest", ".wav")
        WavWriter(f, 48_000).use { it.write(floatArrayOf(1f, -2f, 32767f, -32768f), 4); it.write(floatArrayOf(5f), 1) }
        val b = f.readBytes(); f.delete()
        assertEquals(44 + 10, b.size)
        assertEquals(10, (b[40].toInt() and 0xff))
        assertEquals(1, b[44].toInt()); assertEquals(-2, b[46].toInt())
    }

    @Test
    fun resamplingKeepsALevelAndTheRatioOfLengthsAcrossPieces() {
        val r = LinearResampler(44_100, 48_000)
        val total = (0 until 10).sumOf { r.push(FloatArray(441) { 1000f }).also { out -> out.forEach { v -> assertEquals(1000f, v, 0.01f) } }.size }
        assertEquals(4800.0, total.toDouble(), 3.0)
        assertArrayEquals(floatArrayOf(1f, 2f), LinearResampler(48_000, 48_000).push(floatArrayOf(1f, 2f)), 0f)
        // A slow ramp stays a ramp, going up.
        val up = LinearResampler(16_000, 48_000).push(FloatArray(100) { it.toFloat() })
        assertTrue(up.size in 298..301 && up.toList().zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun peaksAreTheBiggestSwingOfEachWindow() {
        val p = Peaks.of(floatArrayOf(0f, 16384f, 100f, -32768f, 0f), 5, 2)
        assertEquals(3, p.size)
        assertEquals(127, p[0].toInt() and 0xff); assertEquals(255, p[1].toInt() and 0xff); assertEquals(0, p[2].toInt())
        assertEquals(1f, Peaks.max(p, 0, 3), 0f); assertEquals(0f, Peaks.max(p, 5, 9), 0f)
    }

    @Test
    fun theStreamGivesEverythingBackAlignedAndTheTwoAddUpToTheInput() {
        // A fake network: the voice is half the sound, and it answers one piece late, like the real one.
        var held = FloatArray(480)
        val net = VoiceSplit.FrameProcessor { input, output -> System.arraycopy(held, 0, output, 0, 480); held = FloatArray(480) { input[it] / 2f } }
        val voice = ArrayList<Float>(); val ambient = ArrayList<Float>()
        val stream = VoiceSplit.Stream(net) { v, a, n -> for (i in 0 until n) { voice.add(v[i]); ambient.add(a[i]) } }
        val input = FloatArray(2000) { (it % 97).toFloat() * 10f }
        // Fed in uneven sizes.
        var at = 0
        for (size in listOf(1, 479, 481, 500, 539)) { stream.feed(input.copyOfRange(at, at + size)); at += size }
        stream.finish()
        assertEquals(2000, voice.size); assertEquals(2000, ambient.size)
        for (i in input.indices) { assertEquals("voice $i", input[i] / 2f, voice[i], 0.001f); assertEquals("sum $i", input[i], voice[i] + ambient[i], 0.001f) }
    }
}
