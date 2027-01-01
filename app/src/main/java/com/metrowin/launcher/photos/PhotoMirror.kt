package com.metrowin.launcher.photos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AtomicEncryptedFile
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.io.File

/**
 * The copy of the pictures into a folder the person chooses (an SD card, a USB stick, a folder that Syncthing or a cloud app watches), made one way and only when asked: each picture goes
 * into a folder named after its album; what was copied is remembered, so the next time only the new and the changed ones are copied. Nothing leaves the phone except into that folder.
 * The folder is reached through the system file picker, so the hub needs no permission for it.
 */
object PhotoMirror {
    private const val PREFS = "photo_mirror"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun tree(context: Context): Uri? = prefs(context).getString("tree", null)?.let(Uri::parse)

    fun withVideos(context: Context): Boolean = prefs(context).getBoolean("videos", true)

    fun setVideos(context: Context, on: Boolean) { prefs(context).edit().putBoolean("videos", on).apply() }

    /** Keeps [uri] as the destination and the permission to write in it across restarts. */
    fun setTree(context: Context, uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        prefs(context).edit().putString("tree", uri.toString()).apply()
    }

    private fun manifest(context: Context) = AtomicEncryptedFile(File(context.filesDir, "photo_mirror.txt"), PlainText)

    /** What was copied: [Photo.key] to the moment it was changed ([Photo.modified]) when it was copied. */
    fun done(context: Context): MutableMap<Long, Long> {
        val file = manifest(context)
        val out = HashMap<Long, Long>()
        if (file.exists()) file.read().orEmpty().lineSequence().forEach { line ->
            val p = line.split(',')
            if (p.size == 2) runCatching { out[p[0].toLong()] = p[1].toLong() }
        }
        return out
    }

    private fun save(context: Context, done: Map<Long, Long>) { manifest(context).write(done.entries.joinToString("\n") { "${it.key},${it.value}" }.ifEmpty { "\n" }) }

    /** The pictures still to copy: those never copied or changed since, newest first; videos only when [videos]. Pure. */
    fun pending(photos: List<Photo>, done: Map<Long, Long>, videos: Boolean): List<Photo> =
        photos.filter { (videos || !it.video) && done[it.key] != it.modified }.sortedByDescending { it.takenAt }

    /** A name that every file system takes: no slash, colon or the like. Pure. */
    fun safe(name: String, fallback: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.').ifEmpty { fallback }

    /** The name of the file in the folder: its own name, or one made from its number when it has none. Pure. */
    fun fileName(photo: Photo): String = safe(photo.name, "${if (photo.video) "VID" else "IMG"}_${photo.id}.${if (photo.video) "mp4" else "jpg"}")

    /** The name of the folder an album goes into. Pure. */
    fun folderName(photo: Photo): String = safe(photo.album, "Other")

    /** What one run did. */
    class Result(val copied: Int, val skipped: Int, val failed: Int)

    private fun children(resolver: android.content.ContentResolver, tree: Uri, docId: String): Map<String, Pair<String, Long>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val out = HashMap<String, Pair<String, Long>>()
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { c ->
            while (c.moveToNext()) out[c.getString(0)] = c.getString(1) to (if (c.isNull(2)) -1L else c.getLong(2))
        }
        return out
    }

    /**
     * Copies [photos] into the chosen [tree]; blocking, off the main thread. [onBytes] hears the bytes moved, [onItem] each picture done, [cancelled] is asked between pictures. A file of the same
     * name and size that is already in the album's folder is counted as copied, not written again. What was copied is kept after every 100 pictures and at the end.
     */
    fun run(context: Context, tree: Uri, photos: List<Photo>, onBytes: (Long) -> Unit, onItem: () -> Unit, cancelled: () -> Boolean = { false }): Result {
        val resolver = context.contentResolver
        val done = done(context)
        val root = DocumentsContract.getTreeDocumentId(tree)
        val folders = HashMap<String, String>()
        val listed = HashMap<String, Map<String, Pair<String, Long>>>()
        var copied = 0; var skipped = 0; var failed = 0
        for (photo in photos) {
            if (cancelled()) break
            runCatching {
                val folder = folderName(photo)
                val folderId = folders.getOrPut(folder) {
                    children(resolver, tree, root)[folder]?.first
                        ?: DocumentsContract.getDocumentId(DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, root), DocumentsContract.Document.MIME_TYPE_DIR, folder)!!)
                }
                val inside = listed.getOrPut(folderId) { children(resolver, tree, folderId) }
                val name = fileName(photo)
                val there = inside[name]
                if (there != null && there.second == photo.bytes && photo.bytes > 0) { done[photo.key] = photo.modified; skipped++; return@runCatching }
                val target = DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, folderId), photo.mime.ifEmpty { if (photo.video) "video/mp4" else "image/jpeg" }, name) ?: error("no file")
                val ok = resolver.openOutputStream(target)?.use { out -> resolver.openInputStream(PhotoReader.uriOf(photo))?.use { PhotoMedia.copy(it, out, onBytes) } } != null
                if (!ok) { runCatching { DocumentsContract.deleteDocument(resolver, target) }; error("no stream") }
                done[photo.key] = photo.modified
                copied++
            }.onFailure { failed++ }
            onItem()
            if ((copied + skipped) % 100 == 99) save(context, done)
        }
        save(context, done)
        return Result(copied, skipped, failed)
    }

    /** A folder as a person reads it: the last part of its path. */
    fun label(tree: Uri): String = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.substringAfterLast(':')?.ifEmpty { "/" } ?: tree.lastPathSegment.orEmpty()
}

/** The page of the copy into a folder: the folder, whether videos go too, how many pictures are waiting and "copy now". */
@Composable
internal fun MirrorPage(photos: List<Photo>, hub: PhotoHub) {
    val context = LocalContext.current
    var tree by remember { mutableStateOf(PhotoMirror.tree(context)) }
    var videos by remember { mutableStateOf(PhotoMirror.withVideos(context)) }
    var version by remember { mutableStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { PhotoMirror.setTree(context, uri); tree = uri } }
    val waiting = remember(photos, videos, version, hub.mirrorRuns) { PhotoMirror.pending(photos, PhotoMirror.done(context), videos).size }
    MiniFrame {
        MetroText(stringResource(R.string.hf_mirror_title).lowercase(), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp).testTag("photos:mirror"))
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroText(stringResource(R.string.hf_mirror_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
            MetroText(tree?.let { PhotoMirror.label(it) } ?: stringResource(R.string.hf_mirror_no_folder), size = 20.sp, maxLines = 1)
            MetroButton(stringResource(if (tree == null) R.string.hf_mirror_choose else R.string.hf_mirror_change), Modifier.testTag("photos:mirror:choose")) { pick.launch(null) }
            MetroToggle(stringResource(R.string.hf_mirror_videos), videos, { videos = it; PhotoMirror.setVideos(context, it) }, Modifier.testTag("photos:mirror:videos"))
            MetroText(context.resources.getQuantityString(R.plurals.hf_mirror_waiting, waiting, waiting), size = 18.sp)
            hub.mirrorResult?.let { MetroText(stringResource(R.string.hf_mirror_result, it.copied, it.skipped, it.failed), size = 16.sp, color = LocalMetroColors.current.subtle) }
            MetroButton(stringResource(R.string.hf_mirror_now), Modifier.testTag("photos:mirror:now")) {
                val t = tree ?: return@MetroButton pick.launch(null)
                hub.mirror(t, PhotoMirror.pending(photos, PhotoMirror.done(context), videos)) { version++ }
            }
        }
    }
}
