package com.metrowin.launcher.photos.video

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

/**
 * Reads the sound of a video, tells the voice from the background noise (see [VoiceSplit]) and writes the two as WAV files the length of the video, mono at 48 kHz, plus the peaks the
 * timeline draws. The sound is decoded, resampled and split as a stream, a few thousand samples at a time, so a long video needs no more memory than a short one. Blocking: run it away from
 * the screen. A stereo sound comes out mono.
 */
object SoundSplitJob {
    /** How it went: [peaksVoice] and [peaksAmbient] are one number a [Peaks.WINDOW_MS] each (see [Peaks]). */
    class Result(val peaksVoice: ByteArray, val peaksAmbient: ByteArray)

    /** The window of a peak in samples at 48 kHz. */
    val WINDOW = VoiceSplit.RATE * Peaks.WINDOW_MS / 1000

    /** Splits the sound of [uri] into [files]; null when the video has no sound, it cannot be decoded or the library is missing. [onProgress] hears 0 to 1; [cancelled] is asked often. */
    fun run(context: Context, uri: Uri, files: VideoSource.SplitFiles, durationUs: Long, onProgress: (Float) -> Unit, cancelled: () -> Boolean): Result? {
        val opened = VoiceSplit.open() ?: return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var voiceWav: WavWriter? = null
        var ambientWav: WavWriter? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply {
                format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                configure(format, null, null, 0); start()
            }
            voiceWav = WavWriter(files.voice, VoiceSplit.RATE)
            ambientWav = WavWriter(files.ambient, VoiceSplit.RATE)
            val voicePeaks = java.io.ByteArrayOutputStream()
            val ambientPeaks = java.io.ByteArrayOutputStream()
            val pv = PeakCollector(WINDOW, voicePeaks)
            val pa = PeakCollector(WINDOW, ambientPeaks)
            val stream = VoiceSplit.Stream(opened as VoiceSplit.FrameProcessor) { v, a, n ->
                voiceWav.write(v, n); ambientWav.write(a, n); pv.add(v, n); pa.add(a, n)
            }
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var resampler = LinearResampler(rate, VoiceSplit.RATE)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancelled()) return null
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); if (durationUs > 0) onProgress((extractor.sampleTime.toFloat() / durationUs).coerceIn(0f, 1f)); extractor.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o >= 0 -> {
                        if (info.size > 0) {
                            val out = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                            out.position(info.offset); out.limit(info.offset + info.size)
                            val shorts = out.asShortBuffer()
                            val frames = shorts.remaining() / channels
                            val mono = FloatArray(frames) { f -> var s = 0f; for (c in 0 until channels) s += shorts.get(f * channels + c); s / channels }
                            val at48 = resampler.push(mono)
                            stream.feed(at48)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        val newRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (newRate != rate) { rate = newRate; resampler = LinearResampler(rate, VoiceSplit.RATE) }
                    }
                }
            }
            stream.finish()
            pv.finish(); pa.finish()
            onProgress(1f)
            return Result(voicePeaks.toByteArray(), ambientPeaks.toByteArray())
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { extractor.release() }
            runCatching { voiceWav?.close() }; runCatching { ambientWav?.close() }; runCatching { opened.close() }
        }
    }

    /** Collects the peaks of sound that comes in any sizes, one number for each [window] samples. */
    private class PeakCollector(private val window: Int, private val out: java.io.ByteArrayOutputStream) {
        private var maxSwing = 0f
        private var inWindow = 0

        fun add(samples: FloatArray, count: Int) {
            for (i in 0 until count) {
                maxSwing = maxOf(maxSwing, kotlin.math.abs(samples[i]))
                if (++inWindow == window) flush()
            }
        }

        private fun flush() { out.write((maxSwing / 32768f * 255f).toInt().coerceIn(0, 255)); maxSwing = 0f; inWindow = 0 }
        fun finish() { if (inWindow > 0) flush() }
    }

    /** Writes the peaks next to the WAV files, voice first then ambient, each preceded by its length (4 bytes). */
    fun savePeaks(files: VideoSource.SplitFiles, r: Result) {
        files.peaks.outputStream().use { o ->
            fun int(v: Int) = o.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            int(r.peaksVoice.size); o.write(r.peaksVoice); int(r.peaksAmbient.size); o.write(r.peaksAmbient)
        }
    }

    fun loadPeaks(files: VideoSource.SplitFiles): Result? = runCatching {
        val b = files.peaks.readBytes()
        fun int(at: Int) = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8) or ((b[at + 2].toInt() and 0xff) shl 16) or ((b[at + 3].toInt() and 0xff) shl 24)
        val n = int(0)
        val m = int(4 + n)
        Result(b.copyOfRange(4, 4 + n), b.copyOfRange(8 + n, 8 + n + m))
    }.getOrNull()
}
