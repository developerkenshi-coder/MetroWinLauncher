package com.metrowin.launcher.player

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build

/**
 * The "night" preset: loud scenes are pressed down and quiet speech is lifted, so a film can be heard at low volume without waking the house.
 * A compressor with a limiter on top (DynamicsProcessing, Android 9 and later); older phones only get a gentle lift of the whole level
 * (LoudnessEnhancer), which helps speech but does not tame an explosion (shortcut: no compression before Android 9).
 */
object NightAudio {
    const val THRESHOLD_DB = -32f
    const val RATIO = 4f
    const val MAKEUP_DB = 9f
    const val FALLBACK_DB = 4

    /** The effect on the audio session [session], or null when the phone refuses it. The caller releases it. */
    fun create(session: Int): AudioEffect? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) compressor(session) else LoudnessEnhancer(session).apply { setTargetGain(FALLBACK_DB * 100); enabled = true }
    }.getOrNull()

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun compressor(session: Int): AudioEffect {
        val channels = 2
        val config = DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, channels, false, 0, true, 1, false, 0, true).build()
        val effect = DynamicsProcessing(0, session, config)
        for (channel in 0 until channels) {
            effect.setMbcBandByChannelIndex(channel, 0, DynamicsProcessing.MbcBand(true, 20_000f, 10f, 250f, RATIO, THRESHOLD_DB, 6f, -90f, 1f, 0f, MAKEUP_DB))
            // The limiter keeps the lifted level from clipping.
            effect.setLimiterByChannelIndex(channel, DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f))
        }
        effect.enabled = true
        return effect
    }
}
