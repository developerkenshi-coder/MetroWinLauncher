package com.metrowin.launcher.datasense

import java.io.File
import java.security.MessageDigest

/** One file found by the walk. */
data class Entry(val path: String, val size: Long, val modified: Long) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/')
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
}

enum class FileKind { Image, Video, Audio, Document, Apk, Archive, Other }

enum class SortBy { Size, Date, Name }

/** What one walk of a volume found. Folder sizes include everything below. */
class Scan(
    val root: String, val at: Long, val files: List<Entry>, val folders: Map<String, Long>, val emptyFolders: List<String>,
) {
    val total: Long get() = folders[root] ?: 0L
}

/**
 * The arithmetic of Storage Sense: one walk of the storage, and every list of the page is a filter of what it found. Plain Java files, so it is
 * tested on the computer. Nothing here deletes.
 */
object StorageEngine {
    const val MB = 1_000_000L
    const val DAY = 86_400_000L
    private const val MIN_DUPLICATE = 100_000L

    private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "avif")
    private val videos = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts")
    private val audios = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "amr", "mid")
    private val documents = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "csv", "epub", "md", "json", "xml", "html")
    private val apks = setOf("apk", "apks", "xapk", "apkm")
    private val archives = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz", "iso", "obb")

    fun kind(name: String): FileKind = when (name.substringAfterLast('.', "").lowercase()) {
        in images -> FileKind.Image
        in videos -> FileKind.Video
        in audios -> FileKind.Audio
        in documents -> FileKind.Document
        in apks -> FileKind.Apk
        in archives -> FileKind.Archive
        else -> FileKind.Other
    }

    /** Walks [root] without following links. Hidden files and folders (the name starts with a dot) are never read: they are private. [progress] is called with the count now and then; when [active] turns false the walk stops and gives null. */
    fun walk(root: File, now: Long, skip: (File) -> Boolean = { false }, active: () -> Boolean = { true }, progress: (Int) -> Unit = {}): Scan? {
        val files = ArrayList<Entry>()
        val folders = HashMap<String, Long>()
        val empty = ArrayList<String>()
        fun visit(dir: File, depth: Int): Long? {
            if (!active()) return null
            var sum = 0L
            val children = dir.listFiles()
            if (children != null) {
                if (children.isEmpty() && depth > 0) empty += dir.absolutePath
                for (child in children) {
                    if (child.name.startsWith(".") || skip(child) || java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                    if (child.isDirectory) {
                        sum += visit(child, depth + 1) ?: return null
                    } else {
                        val size = child.length()
                        files += Entry(child.absolutePath, size, child.lastModified())
                        sum += size
                        if (files.size % 500 == 0) progress(files.size)
                    }
                }
            }
            folders[dir.absolutePath] = sum
            return sum
        }
        visit(root, 0) ?: return null
        progress(files.size)
        return Scan(root.absolutePath, now, files, folders, empty)
    }

    fun bytesByKind(files: List<Entry>): Map<FileKind, Long> {
        val sums = HashMap<FileKind, Long>()
        files.forEach { sums.merge(kind(it.name), it.size, Long::plus) }
        return sums
    }

    fun isDownload(e: Entry, root: String) = e.path.startsWith("$root/Download/")
    fun isScreenshot(e: Entry) = kind(e.name) == FileKind.Image && (e.folder.endsWith("/Screenshots") || e.name.startsWith("Screenshot_", true))
    fun isScreenRecording(e: Entry) = kind(e.name) == FileKind.Video &&
        (e.name.startsWith("Screen_Recording", true) || e.name.startsWith("screen-", true) || e.folder.endsWith("/ScreenRecorder") || e.folder.endsWith("/Screen recordings"))

    /** A media file that arrived through a chat app: the app is in the path. */
    fun isChatMedia(e: Entry): Boolean {
        val p = e.path
        return (p.contains("/WhatsApp", true) || p.contains("/Telegram", true)) && kind(e.name).let { it == FileKind.Image || it == FileKind.Video || it == FileKind.Audio }
    }

    fun olderThan(e: Entry, days: Int, now: Long) = now - e.modified >= days * DAY

    fun sorted(files: List<Entry>, by: SortBy): List<Entry> = when (by) {
        SortBy.Size -> files.sortedByDescending { it.size }
        SortBy.Date -> files.sortedByDescending { it.modified }
        SortBy.Name -> files.sortedBy { it.name.lowercase() }
    }

    /** True when [path] is [excluded] or lies under one of them. */
    fun excluded(path: String, excluded: Set<String>) = excluded.any { path == it || path.startsWith("$it/") }

    /** The direct children folders of [folder] with their size, the biggest first. */
    fun subfolders(scan: Scan, folder: String): List<Pair<String, Long>> =
        scan.folders.entries.filter { it.key.substringBeforeLast('/') == folder && it.key != folder }.map { it.key to it.value }.sortedByDescending { it.second }

    /**
     * The heaviest folders, leaving out the root and a parent whose weight is almost all (9 parts in 10) one child's: the list says where the
     * weight is and not the whole chain of folders above it.
     */
    fun heaviest(scan: Scan, count: Int = 20): List<Pair<String, Long>> {
        val top = HashMap<String, Long>()
        scan.folders.forEach { (path, size) -> val parent = path.substringBeforeLast('/'); if (path != scan.root) top.merge(parent, size, ::maxOf) }
        return scan.folders.entries.filter { it.key != scan.root && it.value > 0 && (top[it.key] ?: 0L) * 10 < it.value * 9 }
            .map { it.key to it.value }.sortedByDescending { it.second }.take(count)
    }

    /** Folders of Android/data, Android/media and Android/obb named after a package that is not installed. */
    fun leftovers(scan: Scan, installed: Set<String>): List<Pair<String, Long>> =
        listOf("Android/data", "Android/media", "Android/obb").flatMap { subfolders(scan, "${scan.root}/$it") }
            .filter { (path, _) -> path.substringAfterLast('/').let { it.count { c -> c == '.' } >= 1 && it !in installed } }

    /** A hash of the whole content; null when the file cannot be read. */
    fun hash(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /**
     * Files with the same content, whatever their name: first the same size, then the same first and last 64 KB. The whole content is read
     * only before deleting (see [sameContent]). The group that wastes most first.
     */
    fun duplicates(files: List<Entry>, active: () -> Boolean = { true }): List<List<Entry>> {
        val bySize = files.filter { it.size >= MIN_DUPLICATE }.groupBy { it.size }.values.filter { it.size > 1 }
        val out = ArrayList<List<Entry>>()
        for (group in bySize) {
            if (!active()) break
            out += group.groupBy { e -> runCatching { java.io.RandomAccessFile(e.path, "r").use { DataPlan.fingerprint(it.channel) } }.getOrNull() }
                .filterKeys { it != null }.values.filter { it.size > 1 }
        }
        return out.sortedByDescending { wasted(it) }
    }

    fun wasted(group: List<Entry>) = group.first().size * (group.size - 1)

    /** The copies of a group to remove, keeping the newest (or the oldest). */
    fun extraCopies(group: List<Entry>, keepNewest: Boolean): List<Entry> {
        val keep = if (keepNewest) group.maxBy { it.modified } else group.minBy { it.modified }
        return group.filter { it !== keep }
    }

    /** The files of [toDelete] that really are copies of a file of their group that stays: the check of the whole content, before a delete. */
    fun sameContent(groups: List<List<Entry>>, toDelete: Set<String>): Set<String> = groups.flatMapTo(HashSet()) { group ->
        val kept = group.filter { it.path !in toDelete }.mapNotNullTo(HashSet()) { hash(File(it.path)) }
        group.filter { it.path in toDelete && hash(File(it.path)) in kept }.map { it.path }
    }

    /** Days until the free space is gone at the pace of the readings (day, free bytes); null when it is not going down. */
    fun daysToFull(readings: List<Pair<Long, Long>>): Int? {
        if (readings.size < 3) return null
        val (firstDay, firstFree) = readings.first()
        val (lastDay, lastFree) = readings.last()
        val days = lastDay - firstDay
        val lost = firstFree - lastFree
        if (days < 3 || lost <= 0) return null
        return (lastFree / (lost.toDouble() / days)).toInt().takeIf { it in 1..3650 }
    }

    /** What to clean to free [goal] bytes: the sources taken in the order given (safest first), the biggest of each first. */
    fun <T> plan(sources: List<List<T>>, goal: Long, size: (T) -> Long): List<T> {
        val out = ArrayList<T>()
        var sum = 0L
        for (source in sources) for (item in source.sortedByDescending(size)) {
            if (sum >= goal) return out
            out += item
            sum += size(item)
        }
        return out
    }

    /** Lines "path size modified" for a CSV, the biggest first. */
    fun csv(files: List<Entry>, limit: Int = 500): String = buildString {
        append("path,bytes,modified\n")
        sorted(files, SortBy.Size).take(limit).forEach { append('"').append(it.path.replace("\"", "\"\"")).append("\",").append(it.size).append(',').append(it.modified).append('\n') }
    }

    /** The bytes of the folders one level under the root: what the next reading is compared with. */
    fun topFolders(scan: Scan): Map<String, Long> = subfolders(scan, scan.root).toMap()

    /** What grew since [before], the most first. */
    fun grown(before: Map<String, Long>, now: Map<String, Long>, minBytes: Long = 10 * MB): List<Pair<String, Long>> =
        now.map { (path, size) -> path to size - (before[path] ?: 0L) }.filter { it.second >= minBytes }.sortedByDescending { it.second }
}
