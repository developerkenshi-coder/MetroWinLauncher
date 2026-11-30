package com.metrowin.launcher.photos

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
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
class CopyItem(val uri: Uri, val name: String, val mime: String, val video: Boolean, val takenAt: Long)

/**
 * What the Photo hub keeps and does beyond reading the gallery: the albums and categories of the user, the folders left out, the trash, the vault, the import of albums of other
 * apps. The state is read in composition and changes on the spot. What needs the system (the dialogs that delete, the lock screen) is given by the activity ([system], [authenticate]).
 */
class PhotoHub(private val context: Context) {
    private val file = AtomicEncryptedFile(File(context.filesDir, "photo_hub.json"), PlainText)
    val trashStore = PhotoTrash(context)
    val vaultStore = PhotoVault(context)
    val vault = VaultSession()

    var albums by mutableStateOf(emptyList<HubAlbum>()); private set
    var excluded by mutableStateOf(emptySet<String>()); private set
    var trash by mutableStateOf(emptyList<TrashEntry>()); private set
    var vaultEntries by mutableStateOf(emptyList<VaultEntry>()); private set

    /** The vault could not be opened and why (its files are untouched). */
    var vaultProblem by mutableStateOf<PhotoVault.State?>(null); private set

    /** The pictures just moved to the trash, for the "undo" note. */
    var justTrashed by mutableStateOf(emptyList<TrashEntry>())

    /** A long job in progress, as "done of total" (the copy of an album); null when none. */
    var progress by mutableStateOf<Pair<Int, Int>?>(null); private set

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
        if (file.exists()) file.read()?.let(HubCodec::decode)?.let { (a, e) -> albums = a; excluded = e }
    }

    private fun save() { file.write(HubCodec.encode(albums, excluded)) }

    private fun say(message: Int) = MetroToast.show(context, message)

    // ---- albums and categories -------------------------------------------------------------------------------------------------

    fun create(name: String, kind: AlbumKind = AlbumKind.Album): HubAlbum {
        val album = HubAlbum(UUID.randomUUID().toString(), HubAlbums.uniqueName(name, albums.map { it.name }), kind, created = System.currentTimeMillis())
        albums = albums + album
        save()
        return album
    }

    fun rename(id: String, name: String) {
        albums = albums.map { if (it.id == id) it.copy(name = HubAlbums.uniqueName(name, albums.filter { o -> o.id != id }.map { o -> o.name })) else it }
        save()
    }

    /** Takes the album away; its pictures stay where they are (a category's pictures are back on the date page). */
    fun remove(id: String) { albums = albums.filter { it.id != id }; save() }

    fun addTo(id: String, photos: List<Photo>) { albums = albums.map { if (it.id == id) HubAlbums.add(it, photos) else it }; save() }

    fun removeFrom(id: String, photos: List<Photo>) { albums = albums.map { if (it.id == id) HubAlbums.remove(it, photos) else it }; save() }

    /** After a reading of the gallery: members that came back under another number are noted under it. */
    fun reconcile(all: List<Photo>) {
        val now = albums.map { HubAlbums.reconcile(it, all) }
        if (now != albums) { albums = now; save() }
    }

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
                val items = source.map { CopyItem(PhotoReader.uriOf(it), it.name.ifEmpty { "${it.id}.${if (it.video) "mp4" else "jpg"}" }, it.mime, it.video, it.takenAt) }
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
        progress = 0 to items.size
        for ((i, item) in items.withIndex()) {
            val path = if (item.video) "Movies/MetroWin/$folder/" else "Pictures/MetroWin/$folder/"
            val uri = withContext(Dispatchers.IO) {
                PhotoMedia.insert(context, item.name, item.mime, path, item.takenAt, item.video) { out ->
                    context.contentResolver.openInputStream(item.uri)?.use { PhotoMedia.copy(it, out) } ?: error("no stream")
                }
            }
            if (uri != null) copied++
            progress = (i + 1) to items.size
        }
        progress = null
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
        } else {
            done(photos.filter { p -> runCatching { context.contentResolver.delete(PhotoReader.uriOf(p), null, null) > 0 }.getOrDefault(false) })
        }
    }

    /**
     * The hub's delete: each picture is copied into the trash first, then Android is asked to delete the original. A picture that could not be copied is not deleted.
     * The ones that went are offered back for a few seconds ([justTrashed]).
     */
    fun delete(photos: List<Photo>) {
        scope.launch {
            val copies = withContext(Dispatchers.IO) { photos.mapNotNull { p -> trashStore.put(p)?.let { p to it } } }
            if (copies.size < photos.size) say(R.string.hf_trash_partial)
            if (copies.isEmpty()) return@launch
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
            val back = withContext(Dispatchers.IO) { entries.count { trashStore.restore(it) != null } }
            if (back < entries.size) say(R.string.hf_restore_failed)
            justTrashed = emptyList()
            refreshTrash()
            onChanged()
        }
    }

    fun deleteForGood(entries: List<TrashEntry>) {
        scope.launch {
            withContext(Dispatchers.IO) { trashStore.delete(entries) }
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
            val sealed = withContext(Dispatchers.IO) { photos.mapNotNull { p -> vaultStore.add(ready, p)?.let { p to it } } }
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

    fun restoreFromVault(entries: List<VaultEntry>) {
        val ready = vault.state ?: return
        scope.launch {
            val back = withContext(Dispatchers.IO) { entries.count { vaultStore.restore(ready, it) != null } }
            if (back < entries.size) say(R.string.hf_restore_failed)
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
            onChanged()
        }
    }

    fun deleteFromVault(entries: List<VaultEntry>) {
        val ready = vault.state ?: return
        scope.launch {
            withContext(Dispatchers.IO) { entries.forEach { vaultStore.delete(ready, it) } }
            vaultEntries = withContext(Dispatchers.IO) { vaultStore.entries(ready) }
        }
    }
}

@Composable
fun rememberPhotoHub(): PhotoHub {
    val context = LocalContext.current
    return remember { PhotoHub(context.applicationContext) }
}
