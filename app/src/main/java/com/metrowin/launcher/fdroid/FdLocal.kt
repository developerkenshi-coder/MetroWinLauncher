package com.metrowin.launcher.fdroid

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * A repository kept in a folder of the phone (a card, a USB stick), FD15. The folder is the one the user picked with the system chooser; its address
 * (`content://`) is the address of the repository. Nothing here reads outside that folder, and nothing is trusted because it is local: the signature of the
 * index and the hash of every file are checked like the ones from the network (see [FdSync]).
 */
object FdLocal {
    fun isLocal(url: String) = url.startsWith("content://")

    /** The parts of a path of the index (`/a/b.apk`) inside the folder, or null when it climbs out (`..`), has an empty or odd part, or is empty. */
    fun parts(path: String): List<String>? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.any { it == "." || it == ".." || '\\' in it || '\u0000' in it }) return null
        return parts
    }

    /** The file at [path] inside the folder [tree], or null when it is not there. */
    fun find(context: Context, tree: Uri, path: String): Uri? {
        val parts = parts(path) ?: return null
        var id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        for (part in parts) id = child(context, tree, id, part) ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    private fun child(context: Context, tree: Uri, parent: String, name: String): String? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name) return c.getString(0)
        }
        return null
    }

    /** Copies [from] to [to], at most [max] bytes (more is [FdError.Format]); [onProgress] gets the bytes so far. */
    fun copy(context: Context, from: Uri, to: File, max: Long, onProgress: (Long) -> Unit = {}) {
        to.parentFile?.mkdirs()
        val input = context.contentResolver.openInputStream(from) ?: throw FdFailure(FdError.Format, "unreadable")
        input.use { i ->
            to.outputStream().use { o ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = i.read(buffer)
                    if (n < 0) break
                    done += n
                    if (done > max) { o.close(); to.delete(); throw FdFailure(FdError.Format, "too long") }
                    o.write(buffer, 0, n)
                    onProgress(done)
                }
            }
        }
    }

    /** What the folder holds: the fingerprint of the key that signed its index, to be confirmed by the user before the folder is added. */
    fun fingerprint(context: Context, tree: Uri): String {
        val file = File(context.cacheDir, "fdroid").apply { mkdirs() }.resolve("probe.jar")
        try {
            val uri = find(context, tree, "entry.jar") ?: find(context, tree, "index-v1.jar") ?: throw FdFailure(FdError.Format, "no index")
            copy(context, uri, file, FdroidIndex.V1_MAX)
            val wanted = if (uri.toString().endsWith("entry.jar")) "entry.json" else "index-v1.json"
            return FdNet.verify(file, setOf(wanted), FdroidIndex.V1_MAX).fingerprint
        } finally {
            file.delete()
        }
    }

    /** A name for the folder, from the last part of its address. */
    fun nameOf(tree: Uri): String = (runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull().orEmpty().substringAfterLast(':').substringAfterLast('/')).ifBlank { "Folder" }.take(40)
}
