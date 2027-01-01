package com.metrowin.launcher.recorder

import kotlin.math.PI
import kotlin.math.exp

/**
 * Less noise in a recording, in two steps over the samples as they stream: a high-pass filter (what is under [CUT_HZ] is rumble, wind and hum, not
 * a voice) and a gate that lowers the sound that stays under [threshold] (a little above the quiet of the recording) to [FLOOR] of its level, closing
 * slowly and opening fast so the end of a word is not cut. It is applied to a new copy only; the recording itself is never written over. Pure, so it is tested.
 * shortcut: a one-pole filter and a gate, no spectral subtraction, so noise that sounds together with the voice stays; upgrade with a noise profile if that is not enough.
 */
class NoiseReduce(rate: Int, private val channels: Int, private val threshold: Int) {
    private val keep = 1f / (1f + (2.0 * PI * CUT_HZ / rate).toFloat())
    private val lastIn = FloatArray(channels)
    private val lastOut = FloatArray(channels)
    private val filtered = FloatArray(channels)
    private var envelope = 0f
    private var gain = 1f
    private val envUp = coefficient(rate, 0.005)
    private val envDown = coefficient(rate, 0.150)
    private val gainUp = coefficient(rate, 0.010)
    private val gainDown = coefficient(rate, 0.080)

    private fun coefficient(rate: Int, seconds: Double) = (1.0 - exp(-1.0 / (rate * seconds))).toFloat()

    /** Changes [frames] frames of interleaved 16-bit [samples] in place; calls one after another go on from where the last stopped. */
    fun process(samples: ShortArray, frames: Int) {
        for (f in 0 until frames) {
            var level = 0f
            for (c in 0 until channels) {
                val x = samples[f * channels + c].toFloat()
                val y = keep * (lastOut[c] + x - lastIn[c])
                lastIn[c] = x
                lastOut[c] = y
                filtered[c] = y
                level = maxOf(level, kotlin.math.abs(y))
            }
            envelope += (level - envelope) * (if (level > envelope) envUp else envDown)
            val target = if (envelope >= threshold) 1f else FLOOR
            gain += (target - gain) * (if (target > gain) gainUp else gainDown)
            for (c in 0 until channels) samples[f * channels + c] = (filtered[c] * gain).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    companion object {
        const val CUT_HZ = 100
        const val FLOOR = 0.25f
    }
}
