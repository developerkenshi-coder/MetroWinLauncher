package com.metrowin.launcher.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import com.metrowin.launcher.files.Category
import com.metrowin.launcher.files.FileKinds

/** A song or a video found in a folder the user picked. [uri] is a document address that the launcher may read. */
class FolderFile(val uri: String, val name: String, val video: Boolean, val folder: String, val bytes: Long = 0L) {
    val title: String get() = name.substringBeforeLast('.')
}

/** The rules for the folders of the user (pure, so they are tested without a phone). */
object FolderRules {
    /** Whether a file is music or a video: by its type when the provider gives one, else by its extension. Null for anything else. */
    fun kindOf(name: String, mime: String?): Boolean? = when {
        mime?.startsWith("video/") == true -> true
        mime?.startsWith("audio/") == true -> false
        else -> when (FileKinds.byName(name)?.category) { Category.Videos -> true; Category.Audio -> false; else -> null }
    }

    /** Files in folder order and then by name without case, digits as numbers ("2" before "10"): the order a person expects in a list of tracks. */
    fun sorted(files: List<FolderFile>): List<FolderFile> = files.sortedWith(compareBy<FolderFile>({ it.folder.lowercase() }).thenComparator { a, b -> natural(a.name, b.name) })

    fun natural(a: String, b: String): Int {
        val x = a.lowercase()
        val y = b.lowercase()
        var i = 0
        var j = 0
        while (i < x.length && j < y.length) {
            if (x[i].isDigit() && y[j].isDigit()) {
                var ei = i
                while (ei < x.length && x[ei].isDigit()) ei++
                var ej = j
                while (ej < y.length && y[ej].isDigit()) ej++
                val nx = x.substring(i, ei).trimStart('0')
                val ny = y.substring(j, ej).trimStart('0')
                if (nx.length != ny.length) return nx.length - ny.length
                val c = nx.compareTo(ny)
                if (c != 0) return c
                i = ei
                j = ej
            } else {
                if (x[i] != y[j]) return x[i].compareTo(y[j])
                i++
                j++
            }
        }
        return (x.length - i) - (y.length - j)
    }

    /** The name of a picked folder as the user knows it ("Music/Podcasts"), from its address; the address itself when it cannot be read. */
    fun label(tree: String): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(tree)) }.getOrNull() ?: Uri.parse(tree).lastPathSegment ?: return tree
        val path = id.substringAfter(':', id).trim('/')
        return path.ifEmpty { id.substringBefore(':').ifEmpty { tree } }
    }
}

/** The folders the user picked for the music and the videos, in preferences of the launcher; the launcher keeps the right to read them. */
class MusicFolders(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("metrowin_music", Context.MODE_PRIVATE)

    fun list(): List<String> = prefs.getString("folders", null).orEmpty().lines().filter { it.isNotBlank() }

    /** Keeps [tree] (once) and the right to read it; false when it is already there or the list is full. */
    fun add(tree: Uri): Boolean {
        val all = list()
        val text = tree.toString()
        if (text in all || all.size >= MAX) return false
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit { putString("folders", (all + text).joinToString("\n")) }
        return true
    }

    fun remove(tree: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit { putString("folders", list().filter { it != tree }.joinToString("\n")) }
    }

    /** Blocking, off the main thread: the songs and videos in [tree] and the folders under it (at most [LIMIT] files, [DEPTH] folders deep). */
    fun scan(tree: String): List<FolderFile> {
        val root = Uri.parse(tree)
        val out = ArrayList<FolderFile>()
        fun walk(documentId: String, path: String, depth: Int) {
            if (out.size >= LIMIT) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, documentId)
            val subfolders = ArrayList<Pair<String, String>>()
            runCatching {
                context.contentResolver.query(
                    children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext() && out.size < LIMIT) {
                        val id = c.getString(0)
                        val name = c.getString(1).orEmpty()
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < DEPTH) subfolders += id to "$path/$name"; continue }
                        val video = FolderRules.kindOf(name, mime) ?: continue
                        out += FolderFile(DocumentsContract.buildDocumentUriUsingTree(root, id).toString(), name, video, path, c.getLong(3))
                    }
                }
            }
            subfolders.forEach { (id, sub) -> walk(id, sub, depth + 1) }
        }
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(root) }.getOrNull() ?: return emptyList()
        walk(rootId, "", 0)
        return FolderRules.sorted(out)
    }

    companion object {
        const val MAX = 20
        const val LIMIT = 5_000
        const val DEPTH = 8
    }
}
