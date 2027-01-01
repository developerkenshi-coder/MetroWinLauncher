package com.metrowin.launcher.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.PixelCopy
import android.view.Surface
import java.util.concurrent.Executors

/** What the player asks of the file and of the platform beyond playing it: its facts, the decoders of the phone, a picture of the screen. Blocking, off the main thread. */
object VideoProbe {
    private val writer = Executors.newSingleThreadExecutor()

    /** The path of a file the launcher can name (a `file:` address, or the `_data` of a provider), or null. */
    fun localPath(context: Context, uri: Uri): String? = runCatching {
        when (uri.scheme) {
            "file" -> uri.path
            "content" -> context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            else -> null
        }
    }.getOrNull()

    /** Frames a second: the one the file was filmed at, else the frames counted over the length (0 when neither is known). */
    fun fps(context: Context, uri: Uri): Float {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()?.takeIf { it > 0f }
                ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() ?: 0L
                    val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (frames > 0 && ms > 0) frames * 1000f / ms else 0f
                } else 0f
        } catch (e: Exception) { 0f } finally { runCatching { r.release() } }
    }

    /** The name of the first codec of the file that this phone has no decoder for (AV1, HEVC...), or null when all can be decoded or the file cannot be read. */
    fun missingDecoder(context: Context, uri: Uri): String? {
        val x = MediaExtractor()
        return try {
            x.setDataSource(context, uri, null)
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            (0 until x.trackCount).mapNotNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { mime -> (mime.startsWith("video/") || mime.startsWith("audio/")) && list.none { c -> !c.isEncoder && c.supportedTypes.any { it.equals(mime, true) } } }
                ?.let(::friendlyCodec)
        } catch (e: Exception) { null } finally { runCatching { x.release() } }
    }

    fun info(context: Context, uri: Uri, fallbackName: String): VideoInfo {
        var video = ""; var audio = ""; var w = 0; var h = 0; var fps = 0f; var rate = 0L; var tracks = 0
        val x = MediaExtractor()
        runCatching {
            x.setDataSource(context, uri, null)
            tracks = x.trackCount
            for (i in 0 until x.trackCount) {
                val f = x.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && video.isEmpty()) {
                    video = mime
                    if (f.containsKey(MediaFormat.KEY_WIDTH)) w = f.getInteger(MediaFormat.KEY_WIDTH)
                    if (f.containsKey(MediaFormat.KEY_HEIGHT)) h = f.getInteger(MediaFormat.KEY_HEIGHT)
                    if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) fps = runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrElse { runCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(0f) }
                    if (f.containsKey(MediaFormat.KEY_BIT_RATE)) rate = f.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                } else if (mime.startsWith("audio/") && audio.isEmpty()) audio = mime
            }
        }
        runCatching { x.release() }
        var ms = 0L
        val r = MediaMetadataRetriever()
        runCatching {
            r.setDataSource(context, uri)
            ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (rate <= 0) rate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
        }
        runCatching { r.release() }
        if (fps <= 0f && video.isNotEmpty()) fps = fps(context, uri)
        val bytes = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else -1L }
        }.getOrNull() ?: -1L
        return VideoInfo(video, audio, w, h, fps, rate, ms, bytes, tracks, localPath(context, uri) ?: fallbackName)
    }

    /**
     * Copies the picture on [surface] and writes it as a JPEG in Pictures of the shared storage (no permission on Android 10 and later; before that
     * there is no way to write there without one, so it says no). [done] runs on [main] with whether it worked.
     */
    fun snapshot(context: Context, surface: Surface, w: Int, h: Int, name: String, main: Handler, done: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return done(false)
        val app = context.applicationContext
        val bitmap = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return done(false)
        runCatching {
            PixelCopy.request(surface, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) writer.execute { val ok = save(app, bitmap, name); main.post { done(ok) } } else main.post { done(false) }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { done(false) }
    }

    private fun save(context: Context, bitmap: Bitmap, name: String): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MetroWin")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        val written = resolver.openOutputStream(target)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } == true
        if (written) resolver.update(target, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) else resolver.delete(target, null, null)
        written
    }.getOrDefault(false)
}
