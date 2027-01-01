package com.metrowin.launcher.photos.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.File

/** What is read from the video that is opened, and where the editing of it is kept. */
object VideoSource {
    /** The pictures a second from what the file says: the capture rate when it has one, else the frame count over the length, else 30. Pure, so it is tested. */
    fun fpsOf(captureRate: String?, frameCount: String?, durationMs: Long): Float {
        captureRate?.toFloatOrNull()?.takeIf { it in 1f..240f }?.let { return it }
        val frames = frameCount?.toLongOrNull()
        if (frames != null && frames > 0 && durationMs > 0) (frames * 1000f / durationMs).takeIf { it in 1f..240f }?.let { return it }
        return 30f
    }

    /** The size of the picture as it is seen: a video stored sideways (rotation 90 or 270) has its sides swapped. Pure. */
    fun upright(width: Int, height: Int, rotation: Int): Pair<Int, Int> = if (rotation == 90 || rotation == 270) height to width else width to height

    /** What the video at [uri] is like; null when it cannot be read. Blocking. */
    fun info(context: Context, uri: Uri): VideoSourceInfo? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return null
            val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: return null
            val (uw, uh) = upright(w, h, rotation)
            val frames = if (Build.VERSION.SDK_INT >= 28) r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) else null
            VideoSourceInfo(uw, uh, fpsOf(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE), frames, ms), ms * 1000, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        } finally { r.release() }
    }.getOrNull()

    /** [count] small pictures of the video along its length, the middle of each slice; a picture that cannot be read is null. Blocking, slow: call it away from the screen. */
    fun thumbnails(context: Context, uri: Uri, durationUs: Long, count: Int, height: Int): List<Bitmap?> {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            List(count) { i ->
                runCatching {
                    val at = durationUs * (2 * i + 1) / (2L * count)
                    val frame = r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@runCatching null
                    val w = (frame.width * height.toFloat() / frame.height).toInt().coerceAtLeast(1)
                    if (frame.height == height) frame else Bitmap.createScaledBitmap(frame, w, height, true).also { if (it !== frame) frame.recycle() }
                }.getOrNull()
            }
        } catch (e: Exception) { List(count) { null } } finally { r.release() }
    }

    /** How many thumbnails a video of [seconds] gets: one every two seconds, between 8 and 48. */
    fun thumbnailCount(seconds: Double): Int = (seconds / 2).toInt().coerceIn(8, 48)

    private fun folder(context: Context) = File(context.filesDir, "video_projects").apply { mkdirs() }

    fun projectFile(context: Context, key: Long) = File(folder(context), "$key.json")

    /** The editing kept for the video [key]; null when there is none or it cannot be used (a video that is not the same any more). */
    fun load(context: Context, key: Long, sourceUs: Long): VideoProject? =
        projectFile(context, key).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }?.let(VideoProject::decode)?.takeIf { kotlin.math.abs(it.sourceUs - sourceUs) < 1_000_000 }

    fun save(context: Context, key: Long, project: VideoProject) {
        val f = projectFile(context, key)
        if (project.untouched) { f.delete(); return }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(project.encode())
        tmp.renameTo(f)
    }

    /** Where the voice and the ambient sound of the video [key] are kept after a split (WAV files and the peaks for the timeline). */
    fun splitFiles(context: Context, key: Long): SplitFiles = File(folder(context), "split").apply { mkdirs() }.let { SplitFiles(File(it, "$key-voice.wav"), File(it, "$key-ambient.wav"), File(it, "$key.peaks")) }

    class SplitFiles(val voice: File, val ambient: File, val peaks: File) {
        val ready get() = voice.exists() && ambient.exists() && voice.length() > 44 && ambient.length() > 44
        fun delete() { voice.delete(); ambient.delete(); peaks.delete() }
    }
}
