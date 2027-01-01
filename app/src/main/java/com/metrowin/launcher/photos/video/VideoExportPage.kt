package com.metrowin.launcher.photos.video

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.metrowin.launcher.R
import com.metrowin.launcher.photos.GifWriter
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoHub
import com.metrowin.launcher.photos.PhotoMedia
import com.metrowin.launcher.photos.videoFrames
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What the phone can encode. */
internal object Codecs {
    fun hasEncoder(mime: String): Boolean = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, ignoreCase = true) } } }.getOrDefault(false)
}

/** The longest GIF the editor makes, in seconds, and what it is made at. */
private const val GIF_SECONDS = 15
private const val GIF_FPS = 10
private const val GIF_SIDE = 480

/**
 * The page of the export: the format, the size of the picture (never larger than the video that was opened), the pictures a second (never more) and the bitrate; then "export" writes a new file
 * in the gallery, with a bar of progress that can be stopped. The original is left as it is.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun VideoExportPage(photo: Photo, hub: PhotoHub, uri: Uri, info: VideoSourceInfo, project: VideoProject, sound: SplitSound?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val formats = remember { buildList { add(ExportFormat.H264); if (Codecs.hasEncoder("video/hevc")) add(ExportFormat.H265); add(ExportFormat.Gif); if (info.hasAudio) add(ExportFormat.Audio) } }
    var formatAt by remember { mutableStateOf(0) }
    val heights = remember { ExportMath.heights(info.height) }
    var heightAt by remember { mutableStateOf(0) }
    val rates = remember { ExportMath.rates(info.fps) }
    var rateAt by remember { mutableStateOf(0) }
    var bitrateAt by remember { mutableStateOf(1) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var transformer by remember { mutableStateOf<Transformer?>(null) }
    var cancelled by remember { mutableStateOf(false) }
    val format = formats[formatAt]
    val running = progress >= 0f
    val options = ExportOptions(format, heights[heightAt], rates[rateAt], ExportMath.BITRATES[bitrateAt])
    val (outW, outH) = ExportMath.size(info.width, info.height, options.height)
    val seconds = project.durationUs / 1_000_000.0
    DisposableEffect(Unit) { onDispose { transformer?.cancel() } }
    BackHandler { if (running) { cancelled = true; transformer?.cancel() } else onClose() }

    fun finish(ok: Boolean) { progress = -1f; transformer = null; if (!cancelled) MetroToast.show(context, if (ok) R.string.ve_export_done else R.string.ve_export_failed); if (ok) { hub.onChanged(); onClose() } }

    fun start() {
        cancelled = false
        progress = 0f
        val temp = File(context.cacheDir, "export-${System.currentTimeMillis()}." + (if (format == ExportFormat.Gif) "mp4" else format.extension))
        // A GIF is made from a small, slow video of the same edit.
        val effective = if (format == ExportFormat.Gif) ExportOptions(ExportFormat.H264, GIF_SIDE, GIF_FPS, 4_000_000) else options
        val composition: Composition = VideoComposer.compose(context, uri, project, info, sound, effective)
        val listener = object : Transformer.Listener {
            override fun onCompleted(c: Composition, r: ExportResult) {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { save(context, photo, temp, format, project.durationUs) }.getOrDefault(false) }
                    temp.delete()
                    finish(ok)
                }
            }

            override fun onError(c: Composition, r: ExportResult, e: ExportException) { temp.delete(); finish(false) }
        }
        val settings = DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(effective.bitrate).build()).build()
        val t = Transformer.Builder(context)
            .setVideoMimeType(if (format == ExportFormat.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(settings)
            .addListener(listener)
            .build()
        transformer = t
        t.start(composition, temp.absolutePath)
        scope.launch {
            val holder = ProgressHolder()
            while (transformer === t) {
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress = holder.progress / 100f
                delay(250)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(24.dp).testTag("video:export:page"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroText(stringResource(R.string.ve_export_title), size = 32.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label(stringResource(R.string.ve_export_format))
            ChoiceRow(formats.map { stringResource(formatLabel(it)) }, formatAt, { if (!running) formatAt = it }, Modifier.testTag("video:export:format"))
            if (format.isVideo) {
                Label(stringResource(R.string.ve_export_size))
                ChoiceRow(heights.map { if (it == 0) "${info.height}p" else "${it}p" }, heightAt, { if (!running) heightAt = it }, Modifier.testTag("video:export:size"))
                Label(stringResource(R.string.ve_export_fps))
                ChoiceRow(rates.map { if (it == 0) "${info.fps.toInt()}" else "$it" }, rateAt, { if (!running) rateAt = it }, Modifier.testTag("video:export:fps"))
                if (rates.size < ExportMath.FPS.size + 1) Label(stringResource(R.string.ve_export_fps_note, info.fps.toInt()))
                Label(stringResource(R.string.ve_export_bitrate))
                ChoiceRow(ExportMath.BITRATES.map { "${it / 1_000_000}" }, bitrateAt, { if (!running) bitrateAt = it }, Modifier.testTag("video:export:bitrate"))
                MetroText(stringResource(R.string.ve_export_summary, outW, outH, TimelineMath.clock(project.durationUs).substringBeforeLast('.'), formatSize(ExportMath.estimateBytes(options.bitrate, seconds, info.hasAudio))), size = 16.sp, color = LocalMetroColors.current.subtle)
            }
            if (format == ExportFormat.Gif) Label(stringResource(R.string.ve_export_gif_note, GIF_SECONDS, GIF_FPS, GIF_SIDE))
            if (format == ExportFormat.Audio) Label(stringResource(R.string.ve_export_audio_note))
        }
        if (running) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0xFF333333))) { Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(8.dp).background(LocalAccent.current)) }
            MetroText(stringResource(R.string.ve_export_running, (progress * 100).toInt()), size = 16.sp)
            MetroButton(stringResource(R.string.ph_cancel), Modifier.fillMaxWidth().testTag("video:export:cancel")) { cancelled = true; transformer?.cancel(); progress = -1f; transformer = null }
        } else {
            MetroButton(stringResource(R.string.ve_export_go), Modifier.fillMaxWidth().testTag("video:export:go")) { start() }
            MetroButton(stringResource(R.string.ph_cancel), Modifier.fillMaxWidth().testTag("video:export:close")) { onClose() }
        }
    }
}

@Composable
private fun Label(text: String) = MetroText(text, size = 14.sp, color = Color.Gray)

private fun formatLabel(f: ExportFormat) = when (f) { ExportFormat.H264 -> R.string.ve_fmt_h264; ExportFormat.H265 -> R.string.ve_fmt_h265; ExportFormat.Gif -> R.string.ve_fmt_gif; ExportFormat.Audio -> R.string.ve_fmt_audio }

/** 12.3 MB, 1.4 GB. */
internal fun formatSize(bytes: Long): String = if (bytes >= 1_000_000_000) "%.1f GB".format(java.util.Locale.US, bytes / 1e9) else "%.1f MB".format(java.util.Locale.US, bytes / 1e6)

/** Puts the file that was made into the gallery as a new file (a GIF is made from the small video first); true when it is there. Blocking. */
private fun save(context: Context, photo: Photo, file: File, format: ExportFormat, durationUs: Long): Boolean {
    val base = photo.name.substringBeforeLast('.').ifEmpty { "VID_${photo.id}" } + "_edit"
    val now = System.currentTimeMillis()
    return when (format) {
        ExportFormat.H264, ExportFormat.H265 -> PhotoMedia.insert(context, "$base.mp4", "video/mp4", "", now, true) { out -> file.inputStream().use { PhotoMedia.copy(it, out) } } != null
        ExportFormat.Gif -> {
            val frames = videoFrames(context, Uri.fromFile(file), 0, minOf(durationUs / 1000, GIF_SECONDS * 1000L), GIF_FPS, GIF_SIDE) ?: return false
            PhotoMedia.insert(context, "$base.gif", "image/gif", "", now, false) { out -> GifWriter.encode(out, frames.first, frames.second, frames.third, 1000 / GIF_FPS) } != null
        }
        ExportFormat.Audio -> saveAudio(context, "$base.m4a", file)
    }
}

/** A sound file into the music of the phone, in a folder of the launcher; true when it is there. */
private fun saveAudio(context: Context, name: String, file: File): Boolean {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Audio.Media.DISPLAY_NAME, name)
        put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
        if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/MetroWin/"); put(MediaStore.Audio.Media.IS_PENDING, 1) }
    }
    val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return false
    return try {
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { PhotoMedia.copy(it, out) } }
        if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        true
    } catch (e: Exception) { runCatching { resolver.delete(uri, null, null) }; false }
}
