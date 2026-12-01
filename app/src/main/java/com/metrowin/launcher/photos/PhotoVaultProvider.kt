package com.metrowin.launcher.photos

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

/**
 * Lets the player of the launcher read a video of the vault. The file is never opened on disk: the player is given a file descriptor that the system fills on request
 * ([StorageManager.openProxyFileDescriptor]), and each request opens only the blocks of the sealed file that hold those bytes ([VaultCrypt.Sealed]), so a seek is as quick as
 * in a plain file. Only files the hub allowed ([allow]) can be read, and only inside this app. The allowance stays until the screen turns off or the person comes back to the hub
 * ([clear]): the vault itself shuts the moment the hub is left, but a video that plays has to go on reading.
 */
class PhotoVaultProvider : ContentProvider() {
    private class Allowed(val file: File, val key: SecretKey, val name: String, val mime: String, val size: Long)

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = allowed[uri.lastPathSegment]?.mime

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val a = allowed[uri.lastPathSegment] ?: return null
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(a.name, a.size)) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val a = allowed[uri.lastPathSegment] ?: throw FileNotFoundException("not allowed")
        if (mode != "r") throw FileNotFoundException("read only")
        val sealed = try { VaultCrypt.Sealed(a.key, RandomAccessFile(a.file, "r")) } catch (e: java.io.IOException) { throw FileNotFoundException("does not open") }
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = sealed.size
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
                maxOf(0, sealed.read(offset, data, 0, size))
            } catch (e: java.io.IOException) {
                throw ErrnoException("read", OsConstants.EIO)
            }
            override fun onRelease() { runCatching { sealed.close() } }
        }
        return context!!.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, handler())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private val allowed = ConcurrentHashMap<String, Allowed>()
        private val thread by lazy { HandlerThread("vault-play").apply { start() } }
        private fun handler() = Handler(thread.looper)

        fun uri(context: Context, id: String): Uri = Uri.parse("content://${context.packageName}.photovault/v/$id")

        /** Lets the player read [entry] (a file of the vault, opened with [key]) until [clear]. Returns its address. */
        fun allow(context: Context, entry: VaultEntry, file: File, key: SecretKey): Uri {
            allowed[entry.id] = Allowed(file, key, entry.name, entry.mime.ifEmpty { "video/*" }, entry.bytes)
            return uri(context, entry.id)
        }

        fun clear() = allowed.clear()
    }
}
