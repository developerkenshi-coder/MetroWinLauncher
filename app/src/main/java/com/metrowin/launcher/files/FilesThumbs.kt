package com.metrowin.launcher.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** The small pictures of the tile view and of the list: decoded away from the screen at a size that fits, and kept for the next time. */
object FilesThumbs {
    private const val SIDE = 192
    private const val DISK_BYTES = 64L * 1024 * 1024

    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).coerceAtMost(48L * 1024 * 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }

    /** Three decodes at a time: a fast scroll does not start fifty. A row that leaves the screen gives up its turn. */
    private val gate = Semaphore(3)

    @Volatile private var trimmed = false

    /** Whether [file] is one the phone can show as a picture; a file that cannot be decoded gives null at [load] all the same. */
    fun isPicture(file: File): Boolean = file.extension.lowercase() in FileKinds.DECODABLE

    fun isVideo(file: File): Boolean = FileKinds.isVideo(file.name)

    fun isAudio(file: File): Boolean = FileKinds.byName(file.name)?.category == Category.Audio

    fun isApk(file: File): Boolean = file.extension.equals("apk", true)

    fun isPdf(file: File): Boolean = file.extension.equals("pdf", true)

    /** [bitmap] turned as the camera says the picture was held. */
    private fun upright(file: File, bitmap: Bitmap): Bitmap = runCatching {
        val m = Matrix()
        when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return bitmap
        }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    }.getOrDefault(bitmap)

    private fun decode(file: File, side: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= side && bounds.outHeight / (sample * 2) >= side) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.let { upright(file, it) }
    }.getOrNull()

    private fun <T> retrieve(file: File, read: (MediaMetadataRetriever) -> T?): T? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            read(retriever)
        } finally {
            retriever.release()
        }
    }.getOrNull()

    /** A frame of a video, as the phone gives it, already small where the phone can (Android 8.1). */
    private fun frame(file: File): Bitmap? = retrieve(file) { r ->
        if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SIDE * 2, SIDE * 2)
        else r.getFrameAtTime(-1L)?.let { Bitmap.createScaledBitmap(it, SIDE, (SIDE * it.height / it.width.coerceAtLeast(1)).coerceAtLeast(1), true) }
    }

    /** The cover kept inside a song. */
    private fun cover(file: File): Bitmap? = retrieve(file) { r ->
        r.embeddedPicture?.let { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= SIDE) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    /** How long a song or a video lasts, in seconds; null when it cannot be read. */
    fun seconds(file: File): Long? = retrieve(file) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000) }

    private fun apkIcon(context: android.content.Context, file: File): Bitmap? = runCatching {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.path, 0)?.applicationInfo ?: return null
        info.sourceDir = file.path
        info.publicSourceDir = file.path
        val drawable = info.loadIcon(pm)
        val bitmap = Bitmap.createBitmap(SIDE / 2, SIDE / 2, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(android.graphics.Canvas(bitmap))
        bitmap
    }.getOrNull()

    /** The first page of a pdf, [width] pixels wide. */
    private fun pdfPage(file: File, width: Int): Bitmap? = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(width, (width * page.height / page.width.coerceAtLeast(1)).coerceIn(1, width * 3), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }.getOrNull()

    private fun folder(context: android.content.Context) = File(context.cacheDir, "file_thumbs")

    /** The oldest go until the folder is under [DISK_BYTES]; looked at once each time the app starts. */
    private fun trim(dir: File) {
        if (trimmed) return
        trimmed = true
        val files = dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        var total = 0L
        files.forEach { total += it.length(); if (total > DISK_BYTES) it.delete() }
    }

    /** The picture kept on disk under [key], else the one [make] builds, which is then kept. */
    private fun kept(context: android.content.Context, file: File, key: String, png: Boolean, make: () -> Bitmap?): Bitmap? {
        // Nothing of the guarded folder is left on disk.
        if (FilesLock.guards(FilesLock.folder, file)) return make()
        val dir = folder(context)
        val name = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val disk = File(dir, name)
        if (disk.isFile) BitmapFactory.decodeFile(disk.path)?.let { return it }
        val made = make() ?: return null
        runCatching {
            dir.mkdirs()
            trim(dir)
            disk.outputStream().use { made.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, it) }
        }
        return made
    }

    private fun keyOf(file: File, extra: String) = file.path + "|" + file.lastModified() + "|" + file.length() + "|" + extra

    /**
     * The small copy of [file]: a picture, a song's cover, an apk's icon; with [rich] also a frame of a video. [side] is the size of a
     * picture asked for (a preview asks for more than a tile).
     */
    @Composable
    fun load(file: File, rich: Boolean = false, side: Int = SIDE): ImageBitmap? {
        val context = LocalContext.current
        val key = keyOf(file, side.toString() + if (rich) "r" else "")
        val bitmap by produceState(cache.get(key), key) {
            value = cache.get(key) ?: gate.withPermit {
                withContext(Dispatchers.IO) {
                    kept(context, file, key, isApk(file)) {
                        when {
                            isPicture(file) -> decode(file, side)
                            rich && isVideo(file) -> frame(file)
                            isAudio(file) -> cover(file)
                            isApk(file) -> apkIcon(context, file)
                            else -> null
                        }
                    }?.asImageBitmap()
                }
            }?.also { cache.put(key, it) }
        }
        return bitmap
    }

    /** The first page of the pdf [file], for a preview. */
    @Composable
    fun page(file: File, width: Int = 480): ImageBitmap? {
        val key = keyOf(file, "pdf$width")
        val bitmap by produceState(cache.get(key), key) {
            if (value == null) value = gate.withPermit { withContext(Dispatchers.IO) { pdfPage(file, width)?.asImageBitmap() } }?.also { cache.put(key, it) }
        }
        return bitmap
    }

    /** A picture as big as a screen, for the viewer. */
    fun large(file: File): ImageBitmap? = decode(file, 1600)?.asImageBitmap()
}
