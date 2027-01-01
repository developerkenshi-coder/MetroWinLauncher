package com.metrowin.launcher.photos

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Puts files into the gallery of the phone: the pictures that come back from the trash or the vault, the copy of an album, the pictures chosen with the system picker. */
object PhotoMedia {
    /** The folder a file goes to when nothing says where it came from. */
    fun defaultPath(video: Boolean) = if (video) "Movies/MetroWin/" else "Pictures/MetroWin/"

    /**
     * A new file called [name] in [relativePath] (from the storage root, ending with a slash), written by [write]; null when it could not be made, and then nothing is left
     * of it. From Android 10 the file is hidden from the gallery until it is whole (the pending flag), so no app sees half of a picture.
     * Before Android 10 it needs the permission to write the storage, which the hub does not ask for: it fails there (and nothing changes).
     */
    fun insert(context: Context, name: String, mime: String, relativePath: String, takenAt: Long, video: Boolean, write: (OutputStream) -> Unit): Uri? {
        val folder = relativePath.ifEmpty { defaultPath(video) }.let { if (it.endsWith("/")) it else "$it/" }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) insertScoped(context, name, mime, folder, takenAt, video, write) else insertLegacy(context, name, mime, folder, video, write)
    }

    private fun insertScoped(context: Context, name: String, mime: String, folder: String, takenAt: Long, video: Boolean, write: (OutputStream) -> Unit): Uri? {
        val resolver = context.contentResolver
        val collection = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            if (mime.isNotEmpty()) put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            if (takenAt > 0) put(MediaStore.MediaColumns.DATE_TAKEN, takenAt)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        return try {
            resolver.openOutputStream(uri)?.use(write) ?: error("no stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun insertLegacy(context: Context, name: String, mime: String, folder: String, video: Boolean, write: (OutputStream) -> Unit): Uri? {
        val directory = File(Environment.getExternalStorageDirectory(), folder)
        val target = generateSequence(0) { it + 1 }.map { n -> File(directory, if (n == 0) name else "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.', "")}") }.first { !it.exists() }
        val part = File(directory, target.name + ".part")
        return try {
            check(directory.isDirectory || directory.mkdirs()) { "no folder" }
            part.outputStream().use(write)
            check(part.renameTo(target)) { "no rename" }
            MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf(mime.ifEmpty { if (video) "video/*" else "image/*" }), null)
            Uri.fromFile(target)
        } catch (e: Exception) {
            part.delete()
            null
        }
    }

    /** Copies [input] to [output]; returns the bytes copied. [onBytes] hears each piece as it goes, for a bar of progress. */
    fun copy(input: InputStream, output: OutputStream, onBytes: (Long) -> Unit = {}): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return total
            output.write(buffer, 0, n)
            total += n
            onBytes(n.toLong())
        }
    }

    /** True when MediaStore still has a row at [uri]. */
    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)
}

/** An input that tells how much was read from it, for a bar of progress. */
class CountingInput(input: InputStream, private val onBytes: (Long) -> Unit) : java.io.FilterInputStream(input) {
    override fun read(): Int = super.read().also { if (it >= 0) onBytes(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) onBytes(it.toLong()) }
}
