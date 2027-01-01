package com.metrowin.launcher.photos.video

/**
 * The voice against the background noise of a sound, with RNNoise (a small recurrent network, BSD 3-clause, built from source in `app/src/main/cpp`). The voice is what the network lets through,
 * the ambient sound is what is left of the original once the voice is taken away. It cleans speech from noise; it does not tell one voice from another, nor a voice from music.
 */
object VoiceSplit {
    /** RNNoise works on mono sound at 48 kHz in pieces of this many samples. */
    const val RATE = 48_000
    val available: Boolean = runCatching { System.loadLibrary("rnnoise_jni"); true }.getOrDefault(false)

    @JvmStatic private external fun nativeCreate(): Long
    @JvmStatic private external fun nativeDestroy(handle: Long)
    @JvmStatic private external fun nativeFrameSize(): Int
    @JvmStatic private external fun nativeProcess(handle: Long, input: FloatArray, output: FloatArray, vad: FloatArray, count: Int)

    /** The result of a split: [voice] and [ambient] are the same length as the input; [vad] has one number (0 to 1, how sure it is that there is a voice) per piece of [frameSize] samples. */
    class Split(val voice: FloatArray, val ambient: FloatArray, val vad: FloatArray)

    /**
     * The network gives its answer one piece (10 ms) late: [raw] is what it wrote, and the voice is [raw] moved back by [delay] samples, [size] long; what runs past the end is silence.
     * Pure, so it is tested without the library.
     */
    fun align(raw: FloatArray, delay: Int, size: Int): FloatArray = FloatArray(size) { raw.getOrElse(it + delay) { 0f } }

    /**
     * Splits [samples] (mono, 48 kHz, in the range -32768 to 32767). Null when the library could not be loaded. The sound is padded with one piece of silence at the end so that the late
     * answer of the network is whole. For long sound call it on slices of [sliceSeconds] and join the results (the network forgets a little at each join).
     */
    fun split(samples: FloatArray): Split? {
        if (!available) return null
        val frame = nativeFrameSize()
        val count = (samples.size + frame - 1) / frame + 1
        val padded = samples.copyOf(count * frame)
        val raw = FloatArray(count * frame)
        val vad = FloatArray(count)
        val handle = nativeCreate()
        try { nativeProcess(handle, padded, raw, vad, count) } finally { nativeDestroy(handle) }
        val voice = align(raw, frame, samples.size)
        val ambient = FloatArray(samples.size) { samples[it] - voice[it] }
        // The probability of a piece belongs to the sound one piece earlier too.
        return Split(voice, ambient, vad.copyOfRange(1, vad.size))
    }

    /** Something that turns one piece of sound into its voice, one piece late; the network in production, a fake in the tests. */
    fun interface FrameProcessor { fun process(input: FloatArray, output: FloatArray) }

    /** A processor on a new network state; call [close] to let it go. Null when the library could not be loaded. */
    fun open(): AutoCloseable? = if (!available) null else object : AutoCloseable, FrameProcessor {
        private val handle = nativeCreate()
        private val vad = FloatArray(1)
        override fun process(input: FloatArray, output: FloatArray) = nativeProcess(handle, input, output, vad, 1)
        override fun close() = nativeDestroy(handle)
    }

    /**
     * Splits sound that arrives in any sizes, as it arrives: [feed] takes samples (mono, 48 kHz, -32768 to 32767) and [finish] the end; each call hands over, to [onSplit], the voice and the
     * ambient sound of the samples that are now complete (the network answers one piece late, which is taken care of here). Together the two always add up to what was fed.
     */
    class Stream(private val processor: FrameProcessor, private val onSplit: (voice: FloatArray, ambient: FloatArray, count: Int) -> Unit) {
        private val frame = 480
        private var pending = FloatArray(frame)
        private var pendingCount = 0
        private var previous: FloatArray? = null
        private var fed = 0L
        private var emitted = 0L

        private fun run(piece: FloatArray) {
            val out = FloatArray(frame)
            processor.process(piece, out)
            // This answer is for the piece before; the very first answer is for nothing and is dropped.
            previous?.let { before ->
                val total = minOf(frame.toLong(), fed - emitted).toInt()
                if (total > 0) { onSplit(out.copyOf(total), FloatArray(total) { before[it] - out[it] }, total); emitted += total }
            }
            previous = piece
        }

        fun feed(samples: FloatArray, count: Int = samples.size) {
            fed += count
            var i = 0
            while (i < count) {
                val take = minOf(frame - pendingCount, count - i)
                System.arraycopy(samples, i, pending, pendingCount, take)
                pendingCount += take; i += take
                if (pendingCount == frame) { run(pending.copyOf()); pendingCount = 0 }
            }
        }

        /** Gives the last piece (padded with silence) and the answer that follows it. */
        fun finish() {
            if (pendingCount > 0) { java.util.Arrays.fill(pending, pendingCount, frame, 0f); run(pending.copyOf()); pendingCount = 0 }
            run(FloatArray(frame))
        }
    }
}
