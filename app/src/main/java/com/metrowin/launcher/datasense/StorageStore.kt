package com.metrowin.launcher.datasense

import android.content.Context
import android.media.MediaScannerConnection
import androidx.core.content.edit
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.fdroid.FdTransfers
import com.metrowin.launcher.files.FileOps
import com.metrowin.launcher.files.FilesSupport
import com.metrowin.launcher.files.TrashSet
import java.io.File
import java.time.LocalDate

/** One line of the register of what was cleaned. */
data class CleanLog(val at: Long, val count: Int, val bytes: Long, val trashed: Boolean)

/** A cache of MetroWin that can be emptied from the page. */
enum class OwnCache { Store, Maps, Launcher }

/** What Storage Sense keeps (the last scan, the choices, the register) and what it does to files. Everything here is blocking. */
object StorageStore {
    @Volatile
    var scan: Scan? = null
        private set

    private fun prefs(context: Context) = Prefs.open(context, Prefs.DATA_SENSE)
    private fun scanFile(context: Context, root: String) = File(context.filesDir, "storage_scan2_${root.hashCode()}.tsv")

    fun run(context: Context, root: File, active: () -> Boolean, progress: (Int) -> Unit): Scan? {
        val before = scan?.takeIf { it.root == root.absolutePath } ?: load(context, root)
        val found = StorageEngine.walk(root, System.currentTimeMillis(), { it.name == TrashSet.DIR }, active, progress) ?: return null
        scan = found
        save(context, found)
        // What the next reading is compared with: kept for a week before it is replaced.
        if (before != null) {
            val p = prefs(context)
            if (found.at - p.getLong("st_week_at", 0L) >= 7 * StorageEngine.DAY) p.edit {
                putLong("st_week_at", found.at)
                putString("st_week", DataPlan.formatMap(StorageEngine.topFolders(before)))
            }
        }
        recordKinds(context, found)
        return found
    }

    fun weekBefore(context: Context): Map<String, Long> = DataPlan.parseMap(prefs(context).getString("st_week", "").orEmpty())

    private fun save(context: Context, s: Scan) = runCatching {
        val part = File(context.filesDir, "storage_scan.part")
        part.bufferedWriter().use { out ->
            out.write("R\t${s.root}\t${s.at}\n")
            fun plain(path: String) = '\n' !in path && '\t' !in path
            s.files.forEach { if (plain(it.path)) out.write("F\t${it.path}\t${it.size}\t${it.modified}\n") }
            s.folders.forEach { (path, size) -> if (plain(path)) out.write("D\t$path\t$size\n") }
            s.emptyFolders.forEach { if (plain(it)) out.write("E\t$it\n") }
        }
        part.renameTo(scanFile(context, s.root))
    }

    /** The scan of [root] kept from before, so the page has something at once; null when there is none. */
    fun load(context: Context, root: File): Scan? {
        scan?.let { if (it.root == root.absolutePath) return it }
        // The reading of the versions that also listed hidden files: it still names them.
        File(context.filesDir, "storage_scan_${root.absolutePath.hashCode()}.tsv").delete()
        return runCatching {
            val files = ArrayList<Entry>()
            val folders = HashMap<String, Long>()
            val empty = ArrayList<String>()
            var at = 0L
            scanFile(context, root.absolutePath).forEachLine { line ->
                val f = line.split('\t')
                when (f[0]) {
                    "R" -> at = f[2].toLong()
                    "F" -> files += Entry(f[1], f[2].toLong(), f[3].toLong())
                    "D" -> folders[f[1]] = f[2].toLong()
                    "E" -> empty += f[1]
                }
            }
            Scan(root.absolutePath, at, files, folders, empty).also { scan = it }
        }.getOrNull()
    }

    /** Takes the files that are gone out of the scan in memory and on disk, and off the folder sizes. */
    private fun forget(context: Context, gone: List<Entry>) {
        val s = scan ?: return
        val paths = gone.mapTo(HashSet()) { it.path }
        val folders = HashMap(s.folders)
        gone.forEach { e ->
            var dir = e.folder
            while (dir.startsWith(s.root)) {
                folders[dir]?.let { folders[dir] = (it - e.size).coerceAtLeast(0) }
                dir = dir.substringBeforeLast('/', "")
            }
        }
        scan = Scan(s.root, s.at, s.files.filter { it.path !in paths }, folders, s.emptyFolders.filter { it !in paths }).also { save(context, it) }
    }

    private fun tellMedia(context: Context, paths: List<String>) {
        if (paths.isNotEmpty()) MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
    }

    /** Moves [entries] to the trash of the file manager, from where they can come back. The ones that went. */
    fun trash(context: Context, entries: List<Entry>): List<Entry> {
        val bin = FilesSupport.trash(context)
        val done = entries.filter { File(it.path).exists() && bin.put(File(it.path)) }
        note(context, done.size, done.sumOf { it.size }, trashed = true)
        forget(context, done)
        tellMedia(context, done.map { it.path })
        return done
    }

    /** Moves [entries] into [folder] (another folder, a card, a drive). The ones that went. */
    fun move(context: Context, entries: List<Entry>, folder: File): Int {
        folder.mkdirs()
        val gone = entries.filter { e ->
            val from = File(e.path)
            if (!from.isFile || from.parentFile?.absolutePath == folder.absolutePath) return@filter false
            val to = FileOps.uniqueFile(folder, from.name)
            val moved = from.renameTo(to) || runCatching {
                from.copyTo(to)
                // Another volume: the original goes only when the copy is whole.
                if (to.length() == from.length()) from.delete() else { to.delete(); false }
            }.getOrElse { to.delete(); false }
            if (moved) tellMedia(context, listOf(from.absolutePath, to.absolutePath))
            moved
        }
        forget(context, gone)
        return gone.size
    }

    /** Takes away folders that are empty now (checked again at the moment of the delete). */
    fun deleteEmpty(context: Context, folders: List<String>): Int {
        val done = folders.filter { File(it).let { f -> f.isDirectory && f.list()?.isEmpty() == true && f.delete() } }
        val s = scan
        if (s != null) scan = Scan(s.root, s.at, s.files, s.folders - done.toSet(), s.emptyFolders - done.toSet()).also { save(context, it) }
        return done.size
    }

    /** A folder left by an app that is gone goes to the trash whole. */
    fun trashFolder(context: Context, path: String, size: Long): Boolean {
        val ok = FilesSupport.trash(context).put(File(path))
        if (ok) {
            note(context, 1, size, trashed = true)
            scan?.let { s ->
                forget(context, s.files.filter { it.path.startsWith("$path/") })
                scan?.let { now -> scan = Scan(now.root, now.at, now.files, now.folders.filterKeys { it != path && !it.startsWith("$path/") }, now.emptyFolders).also { save(context, it) } }
            }
        }
        return ok
    }

    fun trashBytes(context: Context): Long = FilesSupport.trash(context).list().sumOf { it.size }

    /** Empties the trash of the file manager: here the room comes back. */
    fun emptyTrash(context: Context) {
        val bin = FilesSupport.trash(context)
        val items = bin.list()
        bin.empty()
        note(context, items.size, items.sumOf { it.size }, trashed = false)
    }

    private fun cacheDirs(context: Context, which: OwnCache): List<File> = when (which) {
        OwnCache.Store -> listOf(FdTransfers.apkDir(context), File(context.cacheDir, "fdroid-images"), File(context.cacheDir, "fdroid-export"))
        OwnCache.Maps -> listOf(File(context.cacheDir, "osmdroid"), File(context.cacheDir, "maps_net"))
        OwnCache.Launcher -> listOf(context.cacheDir)
    }

    fun cacheBytes(context: Context, which: OwnCache): Long = cacheDirs(context, which).sumOf { if (it.exists()) FileOps.size(it) else 0L }

    fun clearCache(context: Context, which: OwnCache) {
        val bytes = cacheBytes(context, which)
        cacheDirs(context, which).forEach { dir -> dir.listFiles()?.forEach { FileOps.delete(it) } }
        note(context, 1, bytes, trashed = false)
    }

    private fun note(context: Context, count: Int, bytes: Long, trashed: Boolean) {
        if (count <= 0) return
        val p = prefs(context)
        val line = "${System.currentTimeMillis()},$count,$bytes,${if (trashed) 1 else 0}"
        p.edit {
            putString("st_log", (listOf(line) + p.getString("st_log", "").orEmpty().lines().filter { it.isNotBlank() }).take(100).joinToString("\n"))
            // The counter of the room freed counts what is gone for good, not what waits in the trash.
            if (!trashed) putLong("st_freed", p.getLong("st_freed", 0L) + bytes)
        }
    }

    fun log(context: Context): List<CleanLog> = prefs(context).getString("st_log", "").orEmpty().lines().mapNotNull { line ->
        val f = line.split(',')
        if (f.size != 4) null else runCatching { CleanLog(f[0].toLong(), f[1].toInt(), f[2].toLong(), f[3] == "1") }.getOrNull()
    }

    fun freed(context: Context): Long = prefs(context).getLong("st_freed", 0L)

    fun excluded(context: Context): Set<String> = prefs(context).getStringSet("st_excluded", null).orEmpty()
    fun setExcluded(context: Context, path: String, on: Boolean) =
        prefs(context).edit { putStringSet("st_excluded", if (on) excluded(context) + path else excluded(context) - path) }

    fun ignoredApps(context: Context): Set<String> = prefs(context).getStringSet("st_ignored", null).orEmpty()
    fun ignoreApp(context: Context, pkg: String, on: Boolean) =
        prefs(context).edit { putStringSet("st_ignored", if (on) ignoredApps(context) + pkg else ignoredApps(context) - pkg) }

    fun int(context: Context, key: String, default: Int): Int = prefs(context).getInt(key, default)
    fun setInt(context: Context, key: String, value: Int) = prefs(context).edit { putInt(key, value) }
    fun flag(context: Context, key: String): Boolean = prefs(context).getBoolean(key, false)
    fun setFlag(context: Context, key: String, on: Boolean) = prefs(context).edit { putBoolean(key, on) }

    /** The bytes of each kind of file, one line for each day, at most 200 days. */
    private fun recordKinds(context: Context, s: Scan) {
        val sums = StorageEngine.bytesByKind(s.files)
        val today = LocalDate.now().toEpochDay()
        val line = "$today," + FileKind.entries.joinToString(",") { (sums[it] ?: 0L).toString() }
        val p = prefs(context)
        val old = p.getString("st_kinds", "").orEmpty().lines().filter { it.isNotBlank() && !it.startsWith("$today,") }
        p.edit { putString("st_kinds", (old + line).takeLast(200).joinToString("\n")) }
    }

    /** (day, bytes of [kind]) for the days kept. */
    fun kindHistory(context: Context, kind: FileKind): List<Pair<Long, Long>> = prefs(context).getString("st_kinds", "").orEmpty().lines().mapNotNull { line ->
        val f = line.split(',')
        val day = f.firstOrNull()?.toLongOrNull()
        val bytes = f.getOrNull(1 + kind.ordinal)?.toLongOrNull()
        if (day == null || bytes == null) null else day to bytes
    }

    /** The sizes of the apps a week ago (or the first time), to say how much each grew; kept again when a week has passed. */
    fun appsBefore(context: Context, now: Map<String, Long>): Map<String, Long> {
        val p = prefs(context)
        val kept = DataPlan.parseMap(p.getString("st_apps", "").orEmpty())
        if (kept.isEmpty() || System.currentTimeMillis() - p.getLong("st_apps_at", 0L) >= 7 * StorageEngine.DAY) {
            p.edit { putString("st_apps", DataPlan.formatMap(now)); putLong("st_apps_at", System.currentTimeMillis()) }
        }
        return kept
    }
}
