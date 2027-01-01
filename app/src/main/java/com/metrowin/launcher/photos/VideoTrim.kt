package com.metrowin.launcher.photos

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/** Where a cut of a video starts and ends, from the two sliders: the cut is never shorter than [MIN_MS], and the end never comes before the start. Pure, so it is tested. */
object TrimMath {
    const val MIN_MS = 1_000L

    /** The start and the end in microseconds from the slider positions [startAt] and [endAt] (0 to 1) of a video [durationMs] long. */
    fun range(startAt: Float, endAt: Float, durationMs: Long): Pair<Long, Long> {
        val total = durationMs.coerceAtLeast(MIN_MS)
        var start = (startAt.coerceIn(0f, 1f) * total).toLong()
        var end = (endAt.coerceIn(0f, 1f) * total).toLong()
        if (end - start < MIN_MS) { if (start + MIN_MS <= total) end = start + MIN_MS else { end = total; start = total - MIN_MS } }
        return start * 1000 to end * 1000
    }

    /** 0:05 or 1:02:03. */
    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}

/**
 * Cuts a piece out of a video without making it again: the samples of the piece are copied as they are into a new file, so the quality is kept and a minute of video is cut in a second.
 * The price is that a cut can only begin at a key picture, so it starts at the last one at or before the start asked for (a moment earlier, never later). Blocking, off the main thread.
 */
object VideoTrim {
    /** Writes the piece from [startUs] to [endUs] of [uri] into [out]; false when it could not be done (nothing useful is left in [out]). */
    fun cut(context: Context, uri: Uri, startUs: Long, endUs: Long, out: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(context, uri, null)
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val rotation = MediaMetadataRetriever().let { r ->
                try { r.setDataSource(context, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0 } finally { runCatching { r.release() } }
            }
            muxer.setOrientationHint(rotation)
            val map = HashMap<Int, Int>()
            var biggest = 256 * 1024
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                extractor.selectTrack(i)
                map[i] = muxer.addTrack(format)
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) biggest = maxOf(biggest, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
            if (map.isEmpty()) return false
            muxer.start()
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buffer = ByteBuffer.allocate(biggest)
            val info = MediaCodec.BufferInfo()
            var first = -1L
            var written = 0
            while (true) {
                val track = extractor.sampleTrackIndex
                val time = extractor.sampleTime
                if (track < 0 || time < 0 || time > endUs) break
                if (first < 0) first = time
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.set(0, size, (time - first).coerceAtLeast(0), if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_SYNC_FRAME else 0)
                muxer.writeSampleData(map.getValue(track), buffer, info)
                written++
                extractor.advance()
            }
            muxer.stop()
            written > 0
        } catch (e: Exception) {
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Cuts [photo] (a video) from [startUs] to [endUs] and puts the piece in the gallery beside it as a new video; the address, or null when it could not be done. Blocking. */
    fun saveCut(context: Context, photo: Photo, startUs: Long, endUs: Long): Uri? {
        val temp = File(context.cacheDir, "shared").apply { mkdirs() }.let { File(it, "cut-${System.nanoTime()}.mp4") }
        return try {
            if (!cut(context, PhotoReader.uriOf(photo), startUs, endUs, temp)) null
            else {
                val base = photo.name.substringBeforeLast('.').ifEmpty { "VID_${photo.id}" }
                PhotoMedia.insert(context, "${base}_cut.mp4", "video/mp4", photo.path, photo.takenAt, true) { o -> temp.inputStream().use { PhotoMedia.copy(it, o) } }
            }
        } finally {
            temp.delete()
        }
    }
}

/** The box that cuts a video: two sliders for where the piece starts and ends, and a button that saves it as a new video. */
@Composable
internal fun VideoTrimBox(photo: Photo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var start by remember { mutableFloatStateOf(0f) }
    var end by remember { mutableFloatStateOf(1f) }
    var saving by remember { mutableStateOf(false) }
    val duration = photo.durationMs.coerceAtLeast(TrimMath.MIN_MS)
    val (from, to) = TrimMath.range(start, end, duration)
    HubDialog(onClose, "photos:trim") {
        MetroText(stringResource(R.string.hf_trim_title), size = 22.sp)
        MetroText(stringResource(R.string.hf_trim_note), size = 14.sp, color = LocalMetroColors.current.subtle)
        MetroText(stringResource(R.string.hf_trim_start, TrimMath.clock(from / 1000)), size = 16.sp)
        MetroSlider(start, { start = it }, stringResource(R.string.hf_trim_start, TrimMath.clock(from / 1000)), Modifier.testTag("photos:trim:start"))
        MetroText(stringResource(R.string.hf_trim_end, TrimMath.clock(to / 1000)), size = 16.sp)
        MetroSlider(end, { end = it }, stringResource(R.string.hf_trim_end, TrimMath.clock(to / 1000)), Modifier.testTag("photos:trim:end"))
        MetroText(stringResource(R.string.hf_trim_length, TrimMath.clock((to - from) / 1000)), size = 16.sp, color = LocalMetroColors.current.subtle)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.hf_trim_save), Modifier.testTag("photos:trim:save")) {
                if (!saving) {
                    saving = true
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { VideoTrim.saveCut(context, photo, from, to) }
                        MetroToast.show(context, if (saved != null) R.string.hf_trim_saved else R.string.hf_trim_failed)
                        saving = false
                        if (saved != null) onClose()
                    }
                }
            }
            MetroButton(stringResource(R.string.ph_cancel), onClick = onClose)
        }
    }
}
