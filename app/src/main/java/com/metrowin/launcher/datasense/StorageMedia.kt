package com.metrowin.launcher.datasense

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.files.FileOps
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What is said of a picture from a small grey copy of it. Pure, so it is tested. */
object PictureMath {
    /** 64 bits: each one says whether a pixel of the 9 x 8 grey picture is brighter than the one on its right. */
    fun differenceHash(grey9x8: IntArray): Long {
        var hash = 0L
        for (y in 0 until 8) for (x in 0 until 8) hash = (hash shl 1) or (if (grey9x8[y * 9 + x] > grey9x8[y * 9 + x + 1]) 1L else 0L)
        return hash
    }

    fun alike(a: Long, b: Long) = java.lang.Long.bitCount(a xor b) <= 8

    /** The variance of the Laplacian: near zero when nothing has an edge, so the picture is blurred (or flat). */
    fun sharpness(grey: IntArray, width: Int, height: Int): Double {
        var sum = 0.0
        var squares = 0.0
        var n = 0
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            val i = y * width + x
            val v = (4 * grey[i] - grey[i - 1] - grey[i + 1] - grey[i - width] - grey[i + width]).toDouble()
            sum += v
            squares += v * v
            n++
        }
        return if (n == 0) 0.0 else squares / n - (sum / n) * (sum / n)
    }

    const val BLURRY = 40.0
    const val DARK = 35

    /** Groups of pictures taken within [gapMs] of each other that look alike, each of two or more. [items] are (time, hash, item). */
    fun <T> bursts(items: List<Triple<Long, Long, T>>, gapMs: Long = 60_000L): List<List<T>> {
        val out = ArrayList<List<T>>()
        var group = ArrayList<Triple<Long, Long, T>>()
        for (item in items.sortedBy { it.first }) {
            val last = group.lastOrNull()
            if (last != null && (item.first - last.first > gapMs || !alike(item.second, last.second))) {
                if (group.size > 1) out += group.map { it.third }
                group = ArrayList()
            }
            group.add(item)
        }
        if (group.size > 1) out += group.map { it.third }
        return out
    }
}

internal object StorageMedia {
    /** At most this many pictures are looked at, the newest: each one has to be decoded. */
    private const val LOOKED = 1500

    private fun small(path: String, side: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= side && bounds.outHeight / (sample * 2) >= side) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun grey(bitmap: Bitmap, width: Int, height: Int): IntArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        return IntArray(pixels.size) { val c = pixels[it]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
    }

    private fun photos(files: List<Entry>) = files.filter { StorageEngine.kind(it.name) == FileKind.Image }.sortedByDescending { it.modified }.take(LOOKED)

    fun similar(files: List<Entry>, active: () -> Boolean): List<List<Entry>> = PictureMath.bursts(
        photos(files).mapNotNull { e -> if (!active()) null else small(e.path, 64)?.let { Triple(e.modified, PictureMath.differenceHash(grey(it, 9, 8)), e) } },
    )

    fun blurryOrDark(files: List<Entry>, active: () -> Boolean): List<Entry> = photos(files).filter { e ->
        if (!active()) return@filter false
        val g = small(e.path, 256)?.let { grey(it, 160, 160) } ?: return@filter false
        g.average() < PictureMath.DARK || PictureMath.sharpness(g, 160, 160) < PictureMath.BLURRY
    }

    /** A copy of a photo at most [SIDE] pixels long, beside it; the original stays. Null when it could not be made or would not be smaller. */
    fun smallerCopy(context: Context, entry: Entry): File? {
        val bitmap = small(entry.path, SIDE) ?: return null
        val scale = SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val sized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        val source = File(entry.path)
        val out = FileOps.uniqueFile(source.parentFile ?: return null, source.nameWithoutExtension + "-small.jpg")
        return runCatching {
            out.outputStream().use { sized.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            // The turn of the camera and the day of the shot go with the copy.
            val from = ExifInterface(entry.path)
            val to = ExifInterface(out.path)
            listOf(ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME_ORIGINAL).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            to.saveAttributes()
            if (out.length() >= source.length()) { out.delete(); null } else out.also { MediaScannerConnection.scanFile(context, arrayOf(it.absolutePath), null, null) }
        }.getOrElse { out.delete(); null }
    }

    private const val SIDE = 2048

    /** A 720p copy of a video, beside it; the original stays. Null when the phone cannot make it or it would not be smaller. */
    @OptIn(UnstableApi::class)
    suspend fun smallerVideo(context: Context, entry: Entry): File? {
        val source = File(entry.path)
        val out = FileOps.uniqueFile(source.parentFile ?: return null, source.nameWithoutExtension + "-720p.mp4")
        val ok = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { done ->
                val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H265).addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) = done.resume(true)
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) = done.resume(false)
                }).build()
                val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(source)))
                    .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(720)))).build()
                runCatching { transformer.start(item, out.absolutePath) }.onFailure { done.resume(false) }
                done.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { transformer.cancel(); out.delete() } }
            }
        }
        if (!ok || out.length() >= source.length()) { out.delete(); return null }
        MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), null, null)
        return out
    }
}
