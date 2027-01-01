package com.metrowin.launcher.photos

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayItems
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Motion photos: a JPEG with a short MP4 stuck on its end. The XMP of the picture says how long the video is, in one of the two ways phones write it
 * (the old "MicroVideo" tag, or an item of video/mp4 in the container list). All of it is plain arithmetic on the text, so it is tested without a phone.
 */
object PhotoMotion {
    private val microOffset = Regex("""MicroVideoOffset\s*=\s*"(\d+)"""")
    private val item = Regex("""<Container:Item\b[^>]*>""")
    private val length = Regex("""Item:Length\s*=\s*"(\d+)"""")

    /** The byte of a file of [size] bytes where its video starts, from the text of its XMP; null when it has none (or the numbers do not fit in the file). */
    fun videoStart(xmp: String?, size: Long): Long? {
        if (xmp.isNullOrEmpty() || size <= 0) return null
        val bytes = microOffset.find(xmp)?.groupValues?.get(1)?.toLongOrNull()
            ?: item.findAll(xmp).firstOrNull { it.value.contains("video/mp4") }?.let { length.find(it.value)?.groupValues?.get(1)?.toLongOrNull() }
        return bytes?.takeIf { it in 1 until size }?.let { size - it }
    }

    /** Where the video of [photo] starts in its file; null when it is not a motion photo. Blocking. */
    fun startOf(context: Context, photo: Photo): Long? = runCatching {
        if (photo.video || photo.gif || !photo.mime.equals("image/jpeg", ignoreCase = true)) return null
        val uri = PhotoReader.uriOf(photo)
        val xmp = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttribute(ExifInterface.TAG_XMP) }
        val size = photo.bytes.takeIf { it > 0 } ?: context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: return null
        videoStart(xmp, size)
    }.getOrNull()

    /** Copies the video part of [photo] (from byte [start] to the end) to [out]. */
    fun copyVideo(context: Context, photo: Photo, start: Long, out: OutputStream) {
        context.contentResolver.openInputStream(PhotoReader.uriOf(photo))!!.use { input -> skipFully(input, start); PhotoMedia.copy(input, out) }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val n = input.skip(left)
            if (n <= 0) { if (input.read() < 0) error("short file"); left-- } else left -= n
        }
    }

    /** Saves the video of [photo] as a file of the gallery next to the picture; the address, or null when it could not be done. Blocking. */
    fun save(context: Context, photo: Photo, start: Long): Uri? = runCatching {
        val base = photo.name.substringBeforeLast('.').ifEmpty { "IMG_${photo.id}" }
        PhotoMedia.insert(context, "$base.mp4", "video/mp4", "", photo.takenAt, true) { copyVideo(context, photo, start, it) }
    }.getOrNull()

    /** A copy of the video of [photo] in the cache the launcher shares from (the one of an earlier picture is removed first); its address, or null. Blocking. */
    fun cached(context: Context, photo: Photo, start: Long): Uri? = runCatching {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        folder.listFiles { f -> f.name.startsWith("motion-") }?.forEach { it.delete() }
        val file = File(folder, "motion-${photo.id}.mp4")
        file.outputStream().use { copyVideo(context, photo, start, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }.getOrNull()

    /** Plays the video at [uri] (see [cached]) in the player of the launcher. */
    fun play(context: Context, photo: Photo, uri: Uri) =
        PlayItems.open(context, listOf(PlayItem(uri.toString(), photo.name.substringBeforeLast('.').ifEmpty { photo.album }, album = photo.album, video = true)), 0)
}
