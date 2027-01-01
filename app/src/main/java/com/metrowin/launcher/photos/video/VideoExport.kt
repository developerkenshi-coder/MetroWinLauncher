package com.metrowin.launcher.photos.video

import kotlin.math.roundToInt

/** What the finished file is. */
enum class ExportFormat(val extension: String, val mime: String) {
    H264("mp4", "video/avc"),
    H265("mp4", "video/hevc"),
    Gif("gif", "image/gif"),
    Audio("m4a", "audio/mp4a-latm");

    val isVideo get() = this == H264 || this == H265
}

/** What the video that was opened is like, read before the editor starts: the size as it is seen (turned upright), how many pictures a second, how long. */
data class VideoSourceInfo(val width: Int, val height: Int, val fps: Float, val durationUs: Long, val hasAudio: Boolean = true)

/** The choices of the export page. [height] is the height of the picture in pixels (0 for the same as the source), [fps] the pictures a second (0 for the same), [bitrate] in bits a second. */
data class ExportOptions(val format: ExportFormat = ExportFormat.H264, val height: Int = 0, val fps: Int = 0, val bitrate: Int = 10_000_000)

/** The arithmetic of the export, as plain functions so that it is tested without a phone. */
object ExportMath {
    val HEIGHTS = intArrayOf(2160, 1440, 1080, 720, 480, 360)
    val FPS = intArrayOf(24, 25, 30, 50, 60)
    val BITRATES = intArrayOf(5, 10, 20, 50, 100).map { it * 1_000_000 }.toIntArray()

    /** The heights that can be chosen: the source's own and the smaller standard ones; never a larger one (no upscaling). Largest first; 0 stands for the source's own. */
    fun heights(sourceHeight: Int): List<Int> = listOf(0) + HEIGHTS.filter { it < sourceHeight }

    /** The rates that can be chosen: those the source reaches (a video of 30 cannot be given 60: frames are only dropped, never made); 0 stands for the source's own, so a standard rate equal to it is not listed twice. */
    fun rates(sourceFps: Float): List<Int> = listOf(0) + FPS.filter { it < sourceFps.roundToInt() }

    /** The width and height of the output for a source [w] by [h] and a wanted [height] (0 for the source's own, never larger than the source); both even, as encoders want. */
    fun size(w: Int, h: Int, height: Int): Pair<Int, Int> {
        if (w <= 0 || h <= 0) return w to h
        val target = if (height <= 0 || height >= h) h else height
        val outW = (w.toLong() * target / h).toInt()
        return (outW and 1.inv()).coerceAtLeast(2) to (target and 1.inv()).coerceAtLeast(2)
    }

    /** The rate to drop to: null when the source's own is kept or the wanted rate is not lower than the source's. */
    fun dropTo(sourceFps: Float, fps: Int): Float? = fps.takeIf { it > 0 && it < sourceFps.roundToInt() }?.toFloat()

    /** About how big the file will be, in bytes: the picture's bitrate plus 128 kbit/s of sound, for [seconds]. A guess for the page, the encoder decides. */
    fun estimateBytes(bitrate: Int, seconds: Double, audio: Boolean = true): Long = ((bitrate + if (audio) 128_000 else 0) / 8.0 * seconds).toLong()
}
