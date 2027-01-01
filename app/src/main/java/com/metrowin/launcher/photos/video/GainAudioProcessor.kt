package com.metrowin.launcher.photos.video

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/** Makes the sound [gain] times as loud (1 leaves it alone, 0 is silence); 16 bit and float sound. */
@UnstableApi
class GainAudioProcessor(private val gain: Float) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun isActive(): Boolean = gain != 1f && super.isActive()

    override fun queueInput(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining()).order(inputBuffer.order())
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            while (inputBuffer.remaining() >= 2) out.putShort((inputBuffer.short * gain).toInt().coerceIn(-32768, 32767).toShort())
        } else {
            while (inputBuffer.remaining() >= 4) out.putFloat(inputBuffer.float * gain)
        }
        out.flip()
    }
}
