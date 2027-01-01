package com.metrowin.launcher.todo

import android.content.Context
import com.metrowin.launcher.notes.NoteFiles
import java.io.File

/**
 * The files and photos kept with the things to do: a copy of each in the storage of the app (the same kind of folder as the files of the notes), named by
 * a random name and listed in [TodoItem.files]. A file no item holds any more is swept away when the page opens.
 * shortcut: a backup of the app holds the names, not the files (they are not copied), and a name whose file is missing is dropped when the page opens; upgrade by zipping the folder in the backup.
 */
object TodoAttach {
    const val MAX_FILES = 10
    private const val FOLDER = "todo_files"

    /** A file just written is left alone this long: the item that holds it may not be saved yet. */
    private const val GRACE_MS = 60_000L

    fun files(context: Context) = NoteFiles(File(context.filesDir, FOLDER))

    /** [names] as they may be kept: safe names only, none twice, at most [MAX_FILES]. */
    fun clean(names: List<String>): List<String> = names.filter(NoteFiles::valid).distinct().take(MAX_FILES)

    /** Every name the items hold. */
    fun held(items: List<TodoItem>): Set<String> = items.flatMapTo(HashSet()) { it.files }

    /** [items] without the names whose file [exists] no more (a backup restored on another phone, a file cleared by hand). */
    fun reconcile(items: List<TodoItem>, exists: (String) -> Boolean): List<TodoItem> =
        items.map { item -> if (item.files.all(exists)) item else item.copy(files = item.files.filter(exists)) }

    /** Takes away the files no item of [items] holds. How many went. */
    fun sweep(files: NoteFiles, items: List<TodoItem>, now: Long = System.currentTimeMillis()): Int = files.prune(held(items), now - GRACE_MS)

    /** The size of a file as "120 KB" or "3.4 MB". */
    fun sizeText(bytes: Long): String = when {
        bytes >= 1_000_000L -> "%.1f MB".format(java.util.Locale.ROOT, bytes / 1_000_000.0)
        else -> "${maxOf(1L, (bytes + 999L) / 1000L)} KB"
    }
}
