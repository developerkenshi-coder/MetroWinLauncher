package com.metrowin.launcher.files

import java.io.File
import java.util.Calendar
import java.util.Locale

/** What a search keeps besides the name: a kind of file, at least [minBytes], changed in the last [days]. */
data class Filter(val category: Category? = null, val minBytes: Long = 0L, val days: Int = 0) {
    val active: Boolean get() = category != null || minBytes > 0 || days > 0
    fun keeps(e: Entry, now: Long): Boolean =
        !active || !e.isDir && (category == null || e.category == category) && e.size >= minBytes && (days == 0 || now - e.modified <= days * 86_400_000L)
}

/** What differs between two folders, as paths under each. */
class Difference(val onlyLeft: List<String>, val onlyRight: List<String>, val changed: List<String>)

/** Things the file manager works out about files that are not one of the basic operations. Plain `java.io.File`, tested on real folders. */
object FileTools {
    /**
     * The headings of a list in the order of [sort]: by date "d0" today, "d1" this week, "d2" this month, "d3" older; by size "s0" (1 GB and
     * more) to "s3"; by type the extension; by name the letter. Runs follow the list, so the folders first give a heading twice.
     */
    fun groups(entries: List<Entry>, key: SortKey, now: Long): List<Pair<String, List<Entry>>> {
        val today = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        fun age(t: Long) = if (t >= today) "d0" else if (t >= today - 6 * 86_400_000L) "d1" else if (t >= today - 30 * 86_400_000L) "d2" else "d3"
        fun of(e: Entry): String = when (key) {
            SortKey.Name -> letterOf(e.name)
            SortKey.Date -> age(e.modified)
            SortKey.Opened -> if (e.opened == 0L) "" else age(e.opened)
            SortKey.Size -> if (e.isDir) "" else if (e.size >= 1L shl 30) "s0" else if (e.size >= 100L shl 20) "s1" else if (e.size >= 1L shl 20) "s2" else "s3"
            SortKey.Type -> e.extension
        }
        val runs = ArrayList<Pair<String, MutableList<Entry>>>()
        entries.forEach { e -> val k = of(e); if (runs.lastOrNull()?.first == k) runs.last().second += e else runs += k to mutableListOf(e) }
        return runs
    }

    /** [name] cut in the middle to [max] characters, so its end (and the extension) stays in sight. */
    fun middle(name: String, max: Int): String {
        if (name.length <= max || max < 5) return name
        val tail = (max - 1) / 2
        return name.take(max - 1 - tail) + "…" + name.takeLast(tail)
    }

    /** Whether [name] fits [pattern], where * is any run of letters and ? one letter; capitals do not count. */
    fun matches(name: String, pattern: String): Boolean {
        val regex = pattern.trim().split(Regex("(?<=[*?])|(?=[*?])")).joinToString("") { if (it == "*") ".*" else if (it == "?") "." else Regex.escape(it) }
        return Regex(regex, RegexOption.IGNORE_CASE).matches(name)
    }

    private fun relative(root: File, showHidden: Boolean, active: () -> Boolean): Map<String, File> {
        val found = LinkedHashMap<String, File>()
        FileViews.walk(root, showHidden, active, stop = { found.size >= FileKinds.MAX_FOUND }) { found[it.path.removePrefix(root.path).removePrefix("/")] = it }
        return found
    }

    /** The files of [left] and [right] (and of their folders) that are missing on one side or are not the same. */
    fun compare(left: File, right: File, showHidden: Boolean, active: () -> Boolean = { true }): Difference {
        val a = relative(left, showHidden, active)
        val b = relative(right, showHidden, active)
        val changed = a.keys.filter { key ->
            val x = a.getValue(key)
            val y = b[key] ?: return@filter false
            x.length() != y.length() || kotlin.math.abs(x.lastModified() - y.lastModified()) > 2000 && FileOps.checksum(x, "SHA-256") != FileOps.checksum(y, "SHA-256")
        }
        return Difference((a.keys - b.keys).sorted(), (b.keys - a.keys).sorted(), changed.sorted())
    }

    /** Copies the files at [paths] of [from] into the same places under [to]; what is there already is kept beside. */
    fun sync(from: File, to: File, paths: List<String>, progress: Progress) {
        for (path in paths) {
            if (progress.cancelled) return
            val target = File(to, path).parentFile ?: continue
            if (!target.isDirectory && !target.mkdirs()) { progress.fail(path, Why.Denied); continue }
            FileOps.copy(listOf(File(from, path)), target, Conflict.KeepBoth, progress)
        }
    }

    /** Folders under [root] with no file anywhere in them; only the top one of each empty tree. */
    fun emptyFolders(root: File, showHidden: Boolean, active: () -> Boolean = { true }): List<File> {
        val found = ArrayList<File>()
        fun empty(dir: File): Boolean {
            if (!active() || FileOps.isLink(dir) || FileViews.isOtherAppsData(dir) || dir.name == TrashSet.DIR || FilesLock.shut(dir)) return false
            val children = dir.listFiles() ?: return false
            val below = ArrayList<File>()
            var all = true
            for (child in children) {
                if (child.isDirectory && (showHidden || !child.name.startsWith(".")) && empty(child)) below += child else all = false
            }
            if (!all) found += below
            return all
        }
        root.listFiles().orEmpty().filter { it.isDirectory && (showHidden || !it.name.startsWith(".")) }.forEach { if (empty(it)) found += it }
        return found.sorted()
    }

    private val TEMP = setOf("tmp", "temp", "part", "crdownload", "partial", "download")

    fun isTemporary(file: File): Boolean = FileKinds.extensionOf(file.name) in TEMP || file.name == ".DS_Store" || file.name.equals("Thumbs.db", true)

    fun isScreenshot(file: File): Boolean = file.parentFile?.name.equals("Screenshots", true) || file.name.startsWith("Screenshot", true)

    /** From each group of equal files (size and content), all but the oldest, or all but the newest: what can be picked to delete. */
    fun spare(entries: List<Entry>, keepOldest: Boolean): List<File> =
        entries.groupBy { it.size to FileOps.checksum(it.file, "SHA-256") }.values.flatMap { g ->
            val order = g.sortedBy { it.modified }
            (if (keepOldest) order.drop(1) else order.dropLast(1)).map { it.file }
        }

    /** Cuts [file] into pieces of [bytes] called name.001, name.002… beside it. The pieces made, none when it fails. */
    fun split(file: File, bytes: Long, progress: Progress): List<File> {
        val parts = ArrayList<File>()
        val dir = file.parentFile ?: return parts
        if (bytes <= 0 || file.length() <= bytes || file.length() / bytes >= 999) return parts
        return runCatching {
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var left = file.length()
                while (left > 0) {
                    val part = File(dir, "%s.%03d".format(Locale.ROOT, file.name, parts.size + 1))
                    check(!part.exists()) { "exists" }
                    parts += part
                    progress.current = part.name
                    part.outputStream().use { out ->
                        var room = minOf(bytes, left)
                        while (room > 0) {
                            progress.checkpoint()
                            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), room).toInt())
                            check(read > 0) { "short" }
                            out.write(buffer, 0, read)
                            room -= read; left -= read; progress.doneBytes += read
                        }
                    }
                }
            }
            parts.toList()
        }.getOrElse { parts.forEach { p -> p.delete() }; emptyList() }
    }

    fun isFirstPart(file: File): Boolean = !file.isDirectory && file.name.endsWith(".001")

    /** Puts name.001, name.002… together again as name (kept beside what is there). The file made, or null. */
    fun join(first: File, progress: Progress): File? {
        if (!isFirstPart(first)) return null
        val dir = first.parentFile ?: return null
        val stem = first.name.removeSuffix(".001")
        val parts = generateSequence(1) { it + 1 }.map { File(dir, "%s.%03d".format(Locale.ROOT, stem, it)) }.takeWhile { it.isFile }.toList()
        // A piece after a hole means one is missing: better nothing than a cut file.
        val missing = dir.list().orEmpty().any { it.length == stem.length + 4 && it.startsWith("$stem.") && (it.takeLast(3).toIntOrNull() ?: 0) > parts.size }
        if (missing) return null
        val target = FileOps.uniqueFile(dir, stem)
        return runCatching {
            target.outputStream().use { out ->
                parts.forEach { part ->
                    progress.current = part.name
                    part.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            progress.checkpoint()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            progress.doneBytes += read
                        }
                    }
                }
            }
            target
        }.getOrElse { target.delete(); null }
    }

    /** The list of what [dir] holds, one line each with its size, to be saved as text. */
    fun listing(entries: List<Entry>): String = entries.joinToString("\n") { if (it.isDir) it.name + "/" else it.name + "\t" + it.size }

    /** The lines of a CSV file cut into cells: commas or semicolons (the one there are more of), with quotes. */
    fun csv(text: String, maxRows: Int = 500): List<List<String>> {
        val first = text.lineSequence().firstOrNull().orEmpty()
        val sep = if (first.count { it == ';' } > first.count { it == ',' }) ';' else if ('\t' in first) '\t' else ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length && rows.size < maxRows) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                !quoted && c == sep -> { row += cell.toString(); cell.clear() }
                !quoted && c == '\n' -> { row += cell.toString(); cell.clear(); rows += row; row = ArrayList() }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (rows.size < maxRows && (cell.isNotEmpty() || row.isNotEmpty())) { row += cell.toString(); rows += row }
        return rows
    }
}
