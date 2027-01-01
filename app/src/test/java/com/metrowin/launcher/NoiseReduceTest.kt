package com.metrowin.launcher

import com.metrowin.launcher.recorder.NoiseReduce
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class NoiseReduceTest {
    private val rate = 16_000

    private fun tone(hz: Int, amplitude: Int, seconds: Double) = ShortArray((rate * seconds).toInt()) { (amplitude * sin(2 * PI * hz * it / rate)).toInt().toShort() }

    private fun noise(amplitude: Int, seconds: Double) = Random(1).let { r -> ShortArray((rate * seconds).toInt()) { (r.nextInt(-amplitude, amplitude + 1)).toShort() } }

    private fun rms(a: ShortArray, from: Int = 0, to: Int = a.size): Double = sqrt((from until to).sumOf { a[it].toDouble() * a[it] } / (to - from))

    @Test
    fun rumbleUnderTheCutIsTakenOut() {
        val x = tone(20, 8000, 1.0)
        val before = rms(x, rate / 2, rate)
        NoiseReduce(rate, 1, 0).process(x, x.size)
        assertTrue(rms(x, rate / 2, rate) < before * 0.25)
    }

    @Test
    fun aVoiceBandToneAboveTheGateIsKept() {
        val x = tone(1000, 8000, 1.0)
        val before = rms(x, rate / 2, rate)
        NoiseReduce(rate, 1, 500).process(x, x.size)
        assertTrue(rms(x, rate / 2, rate) > before * 0.9)
    }

    @Test
    fun quietNoiseUnderTheThresholdIsLowered() {
        val x = noise(300, 1.0)
        val before = rms(x, rate / 2, rate)
        NoiseReduce(rate, 1, 1000).process(x, x.size)
        assertTrue(rms(x, rate / 2, rate) < before * 0.4)
    }

    @Test
    fun theGateOpensWhenTheVoiceComesAfterTheQuiet() {
        val x = noise(300, 0.5) + tone(1000, 8000, 0.5)
        val voice = tone(1000, 8000, 0.5)
        NoiseReduce(rate, 1, 1000).process(x, x.size)
        assertTrue(rms(x, rate * 3 / 4, x.size) > rms(voice) * 0.9)
    }

    @Test
    fun goingOnInPiecesGivesTheSameSoundAsAllAtOnce() {
        val whole = noise(2000, 0.3) + tone(500, 6000, 0.3)
        val pieces = whole.copyOf()
        NoiseReduce(rate, 1, 800).process(whole, whole.size)
        val again = NoiseReduce(rate, 1, 800)
        val joined = ShortArray(pieces.size)
        var at = 0
        while (at < pieces.size) {
            val n = minOf(777, pieces.size - at)
            val part = pieces.copyOfRange(at, at + n)
            again.process(part, n)
            part.copyInto(joined, at)
            at += n
        }
        assertArrayEquals(whole, joined)
    }

    @Test
    fun stereoFramesKeepTheirOwnChannels() {
        val frames = rate / 2
        val x = ShortArray(frames * 2) { i -> if (i % 2 == 0) (8000 * sin(2 * PI * 1000 * (i / 2) / rate)).toInt().toShort() else 0 }
        NoiseReduce(rate, 2, 0).process(x, frames)
        val right = ShortArray(frames) { x[it * 2 + 1] }
        assertTrue(right.all { it.toInt() == 0 })
    }
}
