package com.metrowin.launcher.photos

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.InputStream
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AtomicEncryptedFile
import com.metrowin.launcher.ui.actioncenter.MetroToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Something to copy into the gallery: a picture of the phone, or a file the system picker handed over. */
class CopyItem(val uri: Uri, val name: String, val mime: String, val video: Boolean, val takenAt: Long, val bytes: Long = 0)

/**
 * What the Photo hub keeps and does beyond reading the gallery: the albums and categories of the user, the folders left out, the trash, the vault, the import of albums of other
 * apps. The state is read in composition and changes on the spot. What needs the system (the dialogs that delete, the lock screen) is given by the activity ([system], [authenticate]).
 */
class PhotoHub(private val context: Context) {
    private companion object {
        /** Names of folders of the phone an album must not take over. */
        val RESERVED = listOf("Camera", "Screenshots", "Download", "Pictures", "DCIM", "Movies")
        const val SPARE_BYTES = 50L * 1024 * 1024
    }

    private val file = PhotoHubFile.of(context)
    private val spare = PhotoHubFile.spare(context)
    val trashStore = PhotoTrash(context)
    val vaultStore = PhotoVault(context)
    val vault = VaultSession()
    val swipe = SwipeStore(context)

    var albums by mutableStateOf(emptyList<HubAlbum>()); private set
    var excluded by mutableStateOf(emptySet<String>()); private set
    var trash by mutableStateOf(emptyList<TrashEntry>()); private set
    var vaultEntries by mutableStateOf(emptyList<VaultEntry>()); private set

    /** What the last scan of the pictures found (similar pictures, places); null before the first. The scan is made on the phone and keeps what it learned in a file. */
    var scanned by mutableStateOf<ScanResult?>(null); private set

    /** Reads the pictures that were not read yet and groups them; the pictures already read are not read again. */
    fun scan(photos: List<Photo>) {
        val images = photos.filter { !it.video }.sortedByDescending { it.takenAt }
        scope.launch {
            val track = Tracker(WorkKind.Scan, images.size, 0)
            val records = withContext(Dispatchers.IO) { PhotoScanner(context).scan(images, onStep = track::next) }
            track.end()
            scanned = withContext(Dispatchers.Default) { ScanResult.of(images, records) }
        }
    }

    /** What an earlier scan learned, grouped for the pages, without reading any picture. */
    fun loadScan(photos: List<Photo>) {
        if (scanned != null) return
        scope.launch {
            val images = photos.filter { !it.video }
            val records = withContext(Dispatchers.IO) { PhotoScanner(context).load() }
            if (records.isNotEmpty()) scanned = withContext(Dispatchers.Default) { ScanResult.of(images, records) }
        }
    }

    /**
     * Sets the date taken, in the gallery of the phone, of each picture in [changes] (the date inside the file is not touched). From Android 11 one dialog of the system covers them all;
     * before it the change is tried and what is refused is left. [done] gets how many were changed.
     */
    fun setTakenDates(changes: List<Pair<Photo, Long>>, done: (Int) -> Unit) {
        fun apply() {
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    changes.count { (p, ms) -> runCatching { context.contentResolver.update(PhotoReader.uriOf(p), ContentValues().apply { put(MediaStore.MediaColumns.DATE_TAKEN, ms) }, null, null) > 0 }.getOrDefault(false) }
                }
                onChanged()
                done(n)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = runCatching { MediaStore.createWriteRequest(context.contentResolver, changes.map { PhotoReader.uriOf(it.first) }).intentSender }.getOrNull() ?: return done(0)
            system(sender) { ok -> if (ok) apply() else done(0) }
        } else apply()
    }

    /** Gives the file of [photo] another name (the extension stays); from Android 11 Android asks first unless the app has access to all files. */
    fun renameFile(photo: Photo, name: String) {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.')
        if (clean.isEmpty()) return
        val uri = PhotoReader.uriOf(photo)
        fun apply() {
            scope.launch {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "$clean.${photo.name.substringAfterLast('.')}") }
                val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.update(uri, values, null, null) > 0 }.getOrDefault(false) }
                if (!ok) MetroToast.show(context, context.getString(R.string.hf_move_failed, 1))
                onChanged()
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) return apply()
        val sender = runCatching { MediaStore.createWriteRequest(context.contentResolver, listOf(uri)).intentSender }.getOrNull() ?: return
        system(sender) { ok -> if (ok) apply() }
    }

    /** The labels put on pictures by hand: [Photo.key] to the labels (see [PhotoTags]). */
    var tags by mutableStateOf(PhotoTags.file(context).takeIf { it.exists() }?.read()?.let(PhotoTags::decode).orEmpty()); private set

    /** Puts [label] on the pictures [keys], or takes it off them. */
    fun tag(keys: Collection<Long>, label: String, on: Boolean) {
        tags = PhotoTags.with(tags, keys, label, on)
        PhotoTags.file(context).write(PhotoTags.encode(tags))
    }

    fun renameTag(from: String, to: String) {
        tags = PhotoTags.rename(tags, from, to)
        PhotoTags.file(context).write(PhotoTags.encode(tags))
    }

    /** What the last copy into the folder did, and a count that goes up at each one (the page reads it to count again what is waiting). */
    var mirrorResult by mutableStateOf<PhotoMirror.Result?>(null); private set
    var mirrorRuns by mutableStateOf(0); private set

    /** Copies [photos] into the folder [tree] (see [PhotoMirror]); [done] is called when it ends. */
    fun mirror(tree: Uri, photos: List<Photo>, done: () -> Unit = {}) {
        if (work != null || photos.isEmpty()) { if (photos.isEmpty()) say(R.string.hf_mirror_nothing); return }
        scope.launch {
            val track = Tracker(WorkKind.Mirror, photos.size, photos.sumOf { it.bytes })
            val result = withContext(Dispatchers.IO) { PhotoMirror.run(context, tree, photos, onBytes = track::bytes, onItem = track::next) }
            track.end()
            mirrorResult = result
            mirrorRuns++
            if (result.failed > 0) say(R.string.hf_mirror_partial)
            done()
        }
    }

    /** The vault could not be opened and why (its files are untouched). */
    var vaultProblem by mutableStateOf<PhotoVault.State?>(null); private set

    /** The pictures just moved to the trash, for the "undo" note. */
    var justTrashed by mutableStateOf(emptyList<TrashEntry>())

    /** The long job in progress (a big file copied, sealed, put back), for the bar of progress; null when none. */
    var work by mutableStateOf<Work?>(null); private set

    /** Counts what a job has done and tells the bar, at most every 80 ms (the bytes come from the thread that copies). */
    private inner class Tracker(val kind: WorkKind, val items: Int, val total: Long) {
        private var item = 0
        private var done = 0L
        private var last = 0L

        init { publish() }

        private fun publish() { work = Work(kind, item, items, done, total) }

        fun bytes(n: Long) {
            done += n
            val now = android.os.SystemClock.uptimeMillis()
            if (now - last >= 80) { last = now; publish() }
        }

        fun next() {
            item++
            val now = android.os.SystemClock.uptimeMillis()
            if (now - last >= 80) { last = now; publish() }
        }

        fun end() { work = null }
    }

    var scope: CoroutineScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

    /** Shows a dialog of the system (delete request) and says whether the person agreed. Without an activity nobody agrees. */
    var system: (IntentSender, (Boolean) -> Unit) -> Unit = { _, answer -> answer(false) }

    /** Asks the lock screen of the phone (its biometrics, PIN, pattern or password); true when the person proved themselves. */
    var authenticate: ((Boolean) -> Unit) -> Unit = { it(false) }

    /** The page of the vault is on screen: the vault stays open there; anywhere else it shuts as soon as what it was opened for is done. */
    var onVaultPage = false

    /** The gallery changed under the hub (a copy, a restore): read it again. */
    var onChanged: () -> Unit = {}

    init {
        PhotoHubFile.read(context)?.let(HubCodec::decode)?.let { (a, e) -> albums = a; excluded = e }
    }

    private fun save() {
        val text = HubCodec.encode(albums, excluded)
        file.write(text)
        spare.write(text)
    }

    private fun say(message: Int) = MetroToast.show(context, message)

    // ---- albums and categories -------------------------------------------------------------------------------------------------

    fun create(name: String, kind: AlbumKind = AlbumKind.Album): HubAlbum {
        val album = HubAlbum(UUID.randomUUID().toString(), HubAlbums.uniqueName(name, albums.map { it.name } + RESERVED), kind, created = System.currentTimeMillis())
        albums = albums + album
        save()
        return album
    }

    /** A smart album: it holds whatever matches [rule], now and later. */
    fun createSmart(name: String, rule: SmartRule): HubAlbum {
        val album = HubAlbum(UUID.randomUUID().toString(), HubAlbums.uniqueName(name, albums.map { it.name }), created = System.currentTimeMillis(), smart = rule)
        albums = albums + album
        save()
        return album
    }

    fun rename(id: String, name: String) {
        val before = albums.firstOrNull { it.id == id } ?: return
        val all = albums
        albums = albums.map { if (it.id == id) it.copy(name = HubAlbums.uniqueName(name, albums.filter { o -> o.id != id }.map { o -> o.name } + RESERVED)) else it }
        save()
        val old = AlbumFolders.own(before)
        val inside = known.filter { Folders.key(it) in old }
        if (inside.isEmpty()) return
        val dir = AlbumFolders.dirOf(albums.first { it.id == id }.name)
        shift(inside.map { AlbumFolders.Shift(id, it, dir, false) }, all) { done ->
            // Only an empty folder can be deleted this way.
            inside.map { it.path }.distinct().forEach { runCatching { File(Environment.getExternalStorageDirectory(), it).delete() } }
            val left = inside.filter { p -> done.none { it.photo.key == p.key } }.map(Folders::key).toSet()
            albums = albums.map { if (it.id == id) it.copy(follows = it.follows - (old - left) + done.map { s -> AlbumFolders.keyOf(s.photo.volume, dir) }) else it }
        }
    }

    /** Takes the album away; its pictures stay where they are (a category's pictures are back on the date page). */
    fun remove(id: String) { albums = albums.filter { it.id != id }; save() }

    /** Moves the album [by] places among the albums; a number larger than the list puts it first or last. */
    fun shiftAlbum(id: String, by: Int) {
        val from = albums.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = (from.toLong() + by).coerceIn(0L, albums.lastIndex.toLong()).toInt()
        albums = albums.toMutableList().apply { add(to, removeAt(from)) }
        save()
    }

    fun change(id: String, edit: (HubAlbum) -> HubAlbum) { albums = albums.map { if (it.id == id) edit(it) else it }; save() }

    /** Puts what [from] holds into [into] and takes [from] away. */
    fun merge(from: String, into: String, photos: List<Photo>) {
        remove(from)
        addTo(into, photos)
    }

    fun addTo(id: String, photos: List<Photo>) {
        val before = albums
        albums = albums.map { if (it.id == id) HubAlbums.add(it, photos) else it }
        save()
        // All the albums are planned, so that a file another album lists is copied and not taken from it.
        intoFolders(before) { it.albumId == id && photos.any { p -> p.key == it.photo.key } }
    }

    fun removeFrom(id: String, photos: List<Photo>) {
        val album = albums.firstOrNull { it.id == id } ?: return
        val before = albums
        albums = albums.map { if (it.id == id) HubAlbums.remove(it, photos) else it }
        save()
        val own = AlbumFolders.own(album)
        val inside = photos.filter { Folders.key(it) in own }
        if (inside.isEmpty()) return
        shift(inside.map { AlbumFolders.Shift(id, it, AlbumFolders.CAMERA, false) }, before) { done ->
            val gone = done.map { it.photo.key }.toSet()
            albums = albums.map { if (it.id == id) it.copy(hidden = it.hidden - gone) else it }
        }
    }

    // ---- albums as real folders ------------------------------------------------------------------------------------------------

    /** The gallery as last read. */
    private var known = emptyList<Photo>()

    /** The person was asked to move the files, by the hub or by Android: the hub does not ask again by itself. */
    var moveAsked by mutableStateOf(false)

    /** Moves into their folders the members that are not there yet (the albums made before, and what was just added). */
    fun intoFolders(before: List<HubAlbum> = albums, only: (AlbumFolders.Shift) -> Boolean = { true }) {
        val plan = AlbumFolders.plan(albums, known).filter(only)
        if (plan.isEmpty()) return
        shift(plan, before) { done ->
            albums = albums.map { a ->
                val mine = done.filter { it.albumId == a.id }
                if (mine.isEmpty()) return@map a
                val keys = mine.map { it.photo.key }.toSet()
                val folders = mine.map { AlbumFolders.keyOf(if (it.copy) MediaStore.VOLUME_EXTERNAL_PRIMARY else it.photo.volume, it.dir) }
                a.copy(follows = a.follows + folders, members = a.members.filter { it.key !in keys }, hidden = a.hidden - keys)
            }
        }
    }

    /** The last move, offered back for a few seconds: what moved and the albums as they were. */
    class Moved(val shifts: List<AlbumFolders.Shift>, val albums: List<HubAlbum>)

    var justMoved by mutableStateOf<Moved?>(null)

    fun undoMove() {
        val last = justMoved ?: return
        justMoved = null
        shift(last.shifts.map { it.copy(dir = it.photo.path) }, null) { albums = last.albums }
    }

    /**
     * Moves (or copies) the files, asking Android when it wants to be asked; [done] gets what went through. [before] is what an undo goes back to (null: none
     * is offered). Before Android 10 nothing moves.
     */
    private fun shift(plan: List<AlbumFolders.Shift>, before: List<HubAlbum>?, done: (List<AlbumFolders.Shift>) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        moveAsked = true
        val copies = plan.filter { it.copy }.sumOf { it.photo.bytes }
        if (copies > 0 && runCatching { android.os.StatFs(Environment.getExternalStorageDirectory().path).availableBytes < copies + SPARE_BYTES }.getOrDefault(false)) return say(R.string.hf_move_space)
        fun apply() {
            scope.launch {
                val track = Tracker(WorkKind.Move, plan.size, 0)
                val moved = withContext(Dispatchers.IO) { plan.filter { s -> runCatching { if (s.copy) copyTo(s) else moveTo(s) }.getOrDefault(false).also { track.next() } } }
                track.end()
                done(moved)
                save()
                if (before != null && moved.isNotEmpty() && moved.none { it.copy }) justMoved = Moved(moved, before)
                if (moved.size < plan.size) MetroToast.show(context, context.getString(R.string.hf_move_failed, plan.size - moved.size))
                onChanged()
            }
        }
        // One request of Android holds 2000 files: more are asked for in turn, and nothing moves until all were allowed.
        val batches = plan.filter { !it.copy }.map { PhotoReader.uriOf(it.photo) }.chunked(2000)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || batches.isEmpty() || Environment.isExternalStorageManager()) return apply()
        fun ask(at: Int) {
            val sender = runCatching { MediaStore.createWriteRequest(context.contentResolver, batches[at]).intentSender }.getOrNull() ?: return
            system(sender) { ok -> if (ok) { if (at == batches.lastIndex) apply() else ask(at + 1) } }
        }
        ask(0)
    }

    /** A name already taken in the folder gets a number: "photo (1).jpg". */
    private fun moveTo(shift: AlbumFolders.Shift): Boolean {
        val uri = PhotoReader.uriOf(shift.photo)
        val name = shift.photo.name
        for (n in 0..9) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, shift.dir)
                if (n > 0) put(MediaStore.MediaColumns.DISPLAY_NAME, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}")
            }
            val ok = runCatching { context.contentResolver.update(uri, values, null, null) > 0 }.getOrDefault(false)
            if (ok) return true
            if (name.isEmpty()) break
        }
        return false
    }

    private fun copyTo(shift: AlbumFolders.Shift): Boolean {
        val p = shift.photo
        val name = p.name.ifEmpty { "${p.id}.${if (p.video) "mp4" else "jpg"}" }
        return PhotoMedia.insert(context, name, p.mime, shift.dir, p.takenAt, p.video) { out ->
            context.contentResolver.openInputStream(PhotoReader.uriOf(p))?.use { PhotoMedia.copy(it, out) {} } ?: error("no stream")
        } != null
    }

    /** After a reading of the gallery: members that came back under another number are noted under it. */
    fun reconcile(all: List<Photo>) {
        known = all
        val now = albums.map { HubAlbums.reconcile(it, all) }
        if (now != albums) { albums = now; save() }
    }

    /** The picture [key] becomes the cover of the album [id]. */
    fun setCover(id: String, key: Long) { albums = albums.map { if (it.id == id) it.copy(cover = key) else it }; save() }

    fun exclude(key: String, on: Boolean) { excluded = if (on) excluded + key else excluded - key; save() }

    // ---- import of albums of other apps ----------------------------------------------------------------------------------------

    /**
     * Makes an album for each of [folders] that no album follows yet. With [copy] the files are copied into a folder of the hub ("Pictures/MetroWin/name") and the album follows
     * that copy instead of the source; that needs Android 10 and later.
     */
    fun import(folders: List<Folder>, all: List<Photo>, copy: Boolean, done: (ImportResult) -> Unit = {}) {
        val result = HubAlbums.import(albums, folders, System.currentTimeMillis()) { UUID.randomUUID().toString() }
        albums = result.albums
        save()
        if (!copy || result.created.isEmpty()) return done(result)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { say(R.string.hf_copy_needs_10); return done(result) }
        scope.launch {
            for (album in result.created) {
                val key = album.follows.first()
                val source = all.filter { Folders.key(it) == key }
                val items = source.map { CopyItem(PhotoReader.uriOf(it), it.name.ifEmpty { "${it.id}.${if (it.video) "mp4" else "jpg"}" }, it.mime, it.video, it.takenAt, it.bytes) }
                copyInto(album.id, items, replaceFollows = true)
            }
            done(result)
        }
    }

    /** Copies [items] into the folder of the hub for the album [id] and makes the album follow those folders. Returns how many were copied. */
    suspend fun copyInto(id: String, items: List<CopyItem>, replaceFollows: Boolean = false): Int {
        val album = albums.firstOrNull { it.id == id } ?: return 0
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { say(R.string.hf_copy_needs_10); return 0 }
        val folder = album.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "Album" }
        var copied = 0
        val track = Tracker(WorkKind.Copy, items.size, items.sumOf { it.bytes })
        for (item in items) {
            val path = if (item.video) "Movies/MetroWin/$folder/" else "Pictures/MetroWin/$folder/"
            val uri = withContext(Dispatchers.IO) {
                PhotoMedia.insert(context, item.name, item.mime, path, item.takenAt, item.video) { out ->
                    context.contentResolver.openInputStream(item.uri)?.use { PhotoMedia.copy(it, out, track::bytes) } ?: error("no stream")
                }
            }
            if (uri != null) copied++
            track.next()
        }
        track.end()
        val keys = setOf("${MediaStore.VOLUME_EXTERNAL_PRIMARY}:pictures/metrowin/${folder.lowercase()}", "${MediaStore.VOLUME_EXTERNAL_PRIMARY}:movies/metrowin/${folder.lowercase()}")
        albums = albums.map { if (it.id == id) it.copy(follows = if (replaceFollows) keys else it.follows + keys) else it }
        save()
        onChanged()
        return copied
    }

    /** The files the system picker returned, copied into the album [id]; the cloud albums of Google Photos have no other way in. */
    fun addPicked(id: String, uris: List<Uri>) {
        val resolver = context.contentResolver
        scope.launch {
            val items = withContext(Dispatchers.IO) { uris.map { describe(resolver, it) } }
            val n = copyInto(id, items)
            if (n < items.size) say(R.string.hf_copy_partial)
        }
    }

    private fun describe(resolver: ContentResolver, uri: Uri): CopyItem {
        val mime = resolver.getType(uri).orEmpty()
        val name = runCatching { resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            ?: (uri.lastPathSegment ?: "picked").substringAfterLast('/')
        val video = mime.startsWith("video/")
        val named = if (name.contains('.')) name else name + if (video) ".mp4" else if (mime == "image/png") ".png" else ".jpg"
        return CopyItem(uri, named, mime, video, System.currentTimeMillis())
    }

    // ---- delete: the trash of the app --------------------------------------------------------------------------------------------

    /** Asks Android to delete [photos]; [done] gets the ones that were deleted. From Android 11 one dialog covers them all; before it, one by one (a refusal is skipped). */
    private fun deleteOriginals(photos: List<Photo>, done: (List<Photo>) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = runCatching { MediaStore.createDeleteRequest(context.contentResolver, photos.map(PhotoReader::uriOf)).intentSender }.getOrNull() ?: return done(emptyList())
            system(sender) { ok -> done(if (ok) photos else emptyList()) }
        } else deleteFrom(photos, 0, ArrayList(), done)
    }

    /**
     * Android 10 and before: the pictures one by one, away from the screen. A picture of another app is refused on Android 10 with a question for the person (the dialog of the system
     * for that one picture); on Android 9 and before the permission to write the storage covers every app's pictures. What is refused is left, not hidden: [done] gets what went.
     */
    private fun deleteFrom(photos: List<Photo>, start: Int, deleted: MutableList<Photo>, done: (List<Photo>) -> Unit) {
        scope.launch {
            var i = start
            var ask: IntentSender? = null
            withContext(Dispatchers.IO) {
                while (i < photos.size && ask == null) {
                    val p = photos[i]
                    try {
                        if (context.contentResolver.delete(PhotoReader.uriOf(p), null, null) > 0) deleted += p
                        i++
                    } catch (e: SecurityException) {
                        ask = RecoverableDelete.sender(e)
                        if (ask == null) i++
                    } catch (e: RuntimeException) {
                        i++
                    }
                }
            }
            val sender = ask
            if (sender == null) return@launch done(deleted)
            val p = photos[i]
            system(sender) { ok ->
                scope.launch {
                    if (ok && withContext(Dispatchers.IO) { runCatching { context.contentResolver.delete(PhotoReader.uriOf(p), null, null) > 0 }.getOrDefault(false) }) deleted += p
                    deleteFrom(photos, i + 1, deleted, done)
                }
            }
        }
    }

    /**
     * The hub's delete: each picture is copied into the trash first, then Android is asked to delete the original. A picture that could not be copied is not deleted.
     * The ones that went are offered back for a few seconds ([justTrashed]).
     */
    fun delete(photos: List<Photo>, done: (List<Photo>) -> Unit = {}) {
        scope.launch {
            val track = Tracker(WorkKind.Trash, photos.size, photos.sumOf { it.bytes })
            val copies = withContext(Dispatchers.IO) { photos.mapNotNull { p -> trashStore.put(p, onBytes = track::bytes).also { track.next() }?.let { p to it } } }
            track.end()
            if (copies.size < photos.size) say(R.string.hf_trash_partial)
            if (copies.isEmpty()) return@launch done(emptyList())
            deleteOriginals(copies.map { it.first }) { deleted ->
                scope.launch {
                    val gone = copies.filter { it.first in deleted }
                    withContext(Dispatchers.IO) {
                        trashStore.commit(gone.map { it.second })
                        trashStore.cancel(copies.filter { it.first !in deleted }.map { it.second })
                    }
                    if (gone.size < copies.size) say(R.string.ph_delete_failed)
                    justTrashed = gone.map { it.second }
                    refreshTrash()
                    onChanged()
                    done(gone.map { it.first })
                }
            }
        }
    }

    fun refreshTrash() { trash = trashStore.list().sortedByDescending { it.deletedAt } }

    /** At a start: copies that were cut short are settled and what is past its month goes. */
    suspend fun startTrash() {
        withContext(Dispatchers.IO) { trashStore.settle(); trashStore.purge(); vaultStore.clean() }
        refreshTrash()
    }

    fun restore(entries: List<TrashEntry>) {
        scope.launch {
            val track = Tracker(WorkKind.Restore, entries.size, entries.sumOf { it.bytes })
            val back = withContext(Dispatchers.IO) { entries.count { (trashStore.restore(it, track::bytes) != null).also { _ -> track.next() } } }
            track.end()
            if (back < entries.size) say(R.string.hf_restore_failed)
            justTrashed = emptyList()
            refreshTrash()
            onChanged()
        }
    }

    fun deleteForGood(entries: List<TrashEntry>) {
        scope.launch {
            val track = Tracker(WorkKind.Forever, entries.size, 0)
            withContext(Dispatchers.IO) { entries.forEach { trashStore.delete(listOf(it)); track.next() } }
            track.end()
            refreshTrash()
        }
    }

    // ---- vault ------------------------------------------------------------------------------------------------------------------

    /** Opens the vault after the lock screen of the phone said yes, then runs [then]. */
    fun unlock(then: () -> Unit = {}) {
        if (vault.open) return then()
        if (!VaultAuth.available(context)) return say(R.string.hf_vault_no_lock)
        authenticate { ok ->
            if (!ok) return@authenticate
            scope.launch {
                when (val state = withContext(Dispatchers.IO) { vaultStore.open() }) {
                    is PhotoVault.State.Ready -> { vaultProblem = null; vault.unlock(state); vaultEntries = state.entries; then() }
                    else -> vaultProblem = state
                }
            }
        }
    }

    fun lock() {
        if (!vault.open && vaultEntries.isEmpty()) return
        vault.lock()
        vaultEntries = emptyList()
    }

    /** Seals [photos] into the vault, and when each is safe there, asks Android to delete the original. A picture whose original is not deleted is taken out of the vault again. */
    fun moveToVault(photos: List<Photo>) = unlock {
        val ready = vault.state ?: return@unlock
        scope.launch {
            // The file is read and sealed, then the sealed file is read once more to check it opens: twice its size goes by.
            val track = Tracker(WorkKind.Vault, photos.size, 2 * photos.sumOf { it.bytes })
            val sealed = withContext(Dispatchers.IO) { photos.mapNotNull { p -> vaultStore.add(ready, p, onBytes = track::bytes).also { track.next() }?.let { p to it } } }
            track.end()
            if (sealed.size < photos.size) say(R.string.hf_vault_partial)
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
            if (sealed.isEmpty()) { if (!onVaultPage) lock(); return@launch }
            deleteOriginals(sealed.map { it.first }) { deleted ->
                scope.launch {
                    val kept = sealed.filter { it.first !in deleted }
                    if (kept.isNotEmpty()) {
                        withContext(Dispatchers.IO) { kept.forEach { vaultStore.delete(ready, it.second) } }
                        say(R.string.hf_vault_not_moved)
                    }
                    vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
                    onChanged()
                    if (!onVaultPage) lock()
                }
            }
        }
    }

    /** Seals a picture or a video that the camera wrote for the vault, then deletes the file the camera made. */
    fun sealShot(file: File, video: Boolean) {
        val ready = vault.state
        if (ready == null || !file.isFile) { file.delete(); return }
        scope.launch {
            val track = Tracker(WorkKind.Vault, 1, 2 * file.length())
            val entry = withContext(Dispatchers.IO) { vaultStore.addFile(ready, file, if (video) "video/mp4" else "image/jpeg", video, onBytes = track::bytes).also { file.delete() } }
            track.end()
            if (entry == null) say(R.string.hf_shoot_failed)
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
        }
    }

    fun restoreFromVault(entries: List<VaultEntry>) {
        val ready = vault.state ?: return
        scope.launch {
            val track = Tracker(WorkKind.Restore, entries.size, entries.sumOf { it.bytes })
            val back = withContext(Dispatchers.IO) { entries.count { (vaultStore.restore(ready, it, track::bytes) != null).also { _ -> track.next() } } }
            track.end()
            if (back < entries.size) say(R.string.hf_restore_failed)
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
            onChanged()
        }
    }

    /**
     * Plays a video of the vault in the player of the launcher, with the videos of the vault as its queue. The file is read through [PhotoVaultProvider], block by block, and never
     * written open on the disk. The title the player shows (and the notification, even on the lock screen) is not the name of the file.
     */
    fun playFromVault(entry: VaultEntry) {
        val ready = vault.state ?: return
        val videos = vaultEntries.filter { it.video }.sortedByDescending { it.takenAt }
        val title = context.getString(R.string.hf_vault_video_title)
        val items = videos.map { v ->
            com.metrowin.launcher.player.PlayItem(PhotoVaultProvider.allow(context, v, vaultStore.fileOf(v), ready.key).toString(), title, durationMs = v.durationMs, video = true)
        }
        com.metrowin.launcher.player.PlayItems.open(context, items, videos.indexOfFirst { it.id == entry.id }.coerceAtLeast(0))
    }

    // ---- backup of the trash and the vault ------------------------------------------------------------------------------------------

    /**
     * Writes the trash and the vault into the file at [uri] (see [PhotoBackup]), the vault key sealed with [passphrase]. A vault that has things in it is opened first, with the lock screen
     * of the phone: its key is needed to seal the key of the backup.
     */
    fun backup(uri: Uri, passphrase: String) {
        fun go(ready: PhotoVault.State.Ready?) {
            scope.launch {
                val trashList = withContext(Dispatchers.IO) { trashStore.list().filter { !it.pending } }
                val vaultList = ready?.let { withContext(Dispatchers.IO) { vaultStore.entries(it) } }.orEmpty()
                val source = PhotoBackup.Source(trashList, trashStore::file, vaultList, vaultStore::fileOf, ready?.key)
                if (source.files == 0) { say(R.string.hf_backup_empty); if (!onVaultPage) lock(); return@launch }
                val track = Tracker(WorkKind.Backup, source.files, source.bytes)
                val done = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openOutputStream(uri)?.use { PhotoBackup.write(source, passphrase, it, System.currentTimeMillis(), track::bytes) } }.getOrNull()
                }
                track.end()
                if (done == null) say(R.string.hf_backup_failed)
                else MetroToast.show(context, context.getString(R.string.hf_backup_done, done.first, done.second))
                if (!onVaultPage) lock()
            }
        }
        if (vaultStore.exists()) unlock { go(vault.state) } else go(null)
    }

    /** Puts the backup at [uri] back: the trash as it was, the vault sealed again with the key of this phone. */
    fun restoreBackup(uri: Uri, passphrase: String) {
        scope.launch {
            val peek = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use(PhotoBackup::peek) }.getOrNull() }
            if (peek == null) return@launch say(R.string.hf_backup_not)
            val size = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else 0L } }.getOrNull() ?: 0L
            }
            fun go(ready: PhotoVault.State.Ready?) {
                scope.launch {
                    val track = Tracker(WorkKind.RestoreBackup, 0, size)
                    val sink = object : PhotoBackup.Sink {
                        override fun trash(entry: TrashEntry, data: InputStream) = trashStore.adopt(entry, data)
                        override fun vaultKey() = ready?.key
                        override fun vault(entry: VaultEntry, plain: InputStream) = ready != null && vaultStore.adopt(ready, entry, plain)
                    }
                    val result = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { PhotoBackup.read(it, passphrase, sink, track::bytes) } }.getOrNull() }
                    track.end()
                    when (result) {
                        is PhotoBackup.Result.Done -> {
                            MetroToast.show(context, context.getString(R.string.hf_restore_done, result.trash, result.vault) + if (result.failed > 0) " " + context.getString(R.string.hf_restore_failed) else "")
                            refreshTrash()
                            ready?.let { vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(it) } }
                            onChanged()
                        }
                        PhotoBackup.Result.WrongPassphrase -> say(R.string.hf_backup_wrong_pass)
                        else -> say(R.string.hf_backup_not)
                    }
                    if (!onVaultPage) lock()
                }
            }
            if (peek.vault > 0) unlock { go(vault.state) } else go(null)
        }
    }

    fun deleteFromVault(entries: List<VaultEntry>) {
        val ready = vault.state ?: return
        scope.launch {
            val track = Tracker(WorkKind.Forever, entries.size, 0)
            withContext(Dispatchers.IO) { entries.forEach { vaultStore.delete(ready, it); track.next() } }
            track.end()
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
        }
    }
}

@Composable
fun rememberPhotoHub(): PhotoHub {
    val context = LocalContext.current
    return remember { PhotoHub(context.applicationContext) }
}

/** The question Android 10 asks for a picture of another app: kept apart so that a phone without the class never loads it. */
private object RecoverableDelete {
    fun sender(e: SecurityException): IntentSender? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is android.app.RecoverableSecurityException) e.userAction.actionIntent.intentSender else null
}

/** The file of the albums, the categories and the folders left out: the hub keeps it, and the backup of the launcher carries it to another phone and back. */
object PhotoHubFile {
    fun of(context: Context) = AtomicEncryptedFile(File(context.filesDir, "photo_hub.json"), PlainText)

    /** A second copy of the albums, read when the first cannot be. */
    fun spare(context: Context) = AtomicEncryptedFile(File(context.filesDir, "photo_hub.spare.json"), PlainText)

    fun read(context: Context): String? = listOf(of(context), spare(context)).firstNotNullOfOrNull { f ->
        f.takeIf { it.exists() }?.read()?.takeIf { text -> runCatching { org.json.JSONObject(text) }.isSuccess }
    }

    /** Puts [text] (what [HubCodec.encode] wrote) in place of the albums of the phone; text that is not that is refused. */
    fun write(context: Context, text: String): Boolean {
        val (albums, excluded) = HubCodec.decode(text)
        return of(context).write(HubCodec.encode(albums, excluded))
    }
}

/** What a long job is. */
enum class WorkKind { Trash, Vault, Restore, Copy, Forever, Backup, RestoreBackup, Scan, Mirror, Move }

/**
 * A long job as the bar of progress shows it: [item] of [items] done, [done] of [total] bytes (no [total]: the items are what counts).
 */
class Work(val kind: WorkKind, val item: Int, val items: Int, val done: Long, val total: Long) {
    val fraction: Float get() = when {
        total > 0 -> (done.toFloat() / total).coerceIn(0f, 1f)
        items > 0 -> (item.toFloat() / items).coerceIn(0f, 1f)
        else -> 0f
    }
}
