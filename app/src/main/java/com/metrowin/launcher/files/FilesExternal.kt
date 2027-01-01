package com.metrowin.launcher.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.mini.MiniActivity
import com.metrowin.launcher.ui.mini.MiniFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What other apps ask of the file manager: pick a file (GET_CONTENT) and look into an archive (VIEW). */
object FilePick {
    /** The folders a picker never gives from: the private ones of the launcher (its data, its notes, its trash, the vault of the photos). */
    fun own(context: Context): List<File> = listOfNotNull(context.dataDir, context.getExternalFilesDir(null)?.parentFile)

    /** True for a plain file that is not inside [own]; compared by real path, so a link does not get round it. */
    fun allowed(file: File, own: List<File>): Boolean = runCatching {
        val real = file.canonicalFile
        real.isFile && own.none { o -> real.path == o.canonicalPath || real.path.startsWith(o.canonicalPath + File.separator) }
    }.getOrDefault(false)

    /** The name an archive of another app is kept under in the cache: letters, digits and a few signs, and the extension of its kind. */
    fun cacheName(display: String?, mime: String?): String {
        val seven = mime?.contains("7z") == true || display?.endsWith(".7z", true) == true
        val stem = display.orEmpty().substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").trim().take(60).ifBlank { "archive" }
        return stem + if (seven) ".7z" else ".zip"
    }

    /** Whether [uri] may be read for another app: a content address that is not one of the launcher's own provider. */
    fun readable(uri: Uri?, own: String): Boolean = uri != null && uri.scheme == "content" && !authority(uri).startsWith(own)

    /** Without the "user@" that Android accepts in front of it, and that would get an address of ours past the checks. */
    private fun authority(uri: Uri) = uri.authority.orEmpty().substringAfterLast('@')

    /**
     * Whether an address another app sends to a screen that reads it may be opened. Like [readable], but the files the launcher itself
     * hands to its own screens pass too: its provider reaches the whole phone, so never one of the private folders [private].
     */
    fun incoming(uri: Uri?, own: String, private: List<File>): Boolean {
        if (readable(uri, own)) return true
        if (uri == null || uri.scheme != "content" || authority(uri) != "$own.files") return false
        val parts = uri.pathSegments
        // "storage" is the root of the phone (file_paths.xml); the other names are the folders made for sharing.
        return parts.firstOrNull() != "storage" || allowed(File("/" + parts.drop(1).joinToString("/")), private)
    }

    fun incoming(context: Context, uri: Uri?): Boolean = incoming(uri, context.packageName, own(context))
}

/**
 * "Attach a file" in another app (GET_CONTENT): the list of the file manager, and a touch gives the file back with the right to read it. Only reading:
 * nothing can be selected, moved or deleted from here, and the private folders of the launcher are never given. It runs in the task of the app that asked.
 */
class FilePickActivity : MiniActivity() {
    @Composable
    override fun Content() = FilesScreen(pick = { file ->
        if (!FilePick.allowed(file, FilePick.own(this))) MetroToast.show(this, R.string.fmx_why_denied)
        else {
            setResult(RESULT_OK, Intent().setDataAndType(FilesSupport.uri(this, file), FileOps.mime(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            finish()
        }
    })
}

/** A zip or a 7z that another app opens: what is inside is listed, and a touch on a file extracts that one into Downloads. */
class ArchiveViewActivity : MiniActivity() {
    private var archive by mutableStateOf<File?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && FilePick.readable(it, packageName) }
        if (uri == null || savedInstanceState != null) return finish()
        lifecycleScope.launch {
            val copy = withContext(Dispatchers.IO) { runCatching { copyIn(uri) }.getOrNull() }
            if (copy == null) { MetroToast.show(this@ArchiveViewActivity, R.string.fmx_archive_unreadable); finish() } else archive = copy
        }
    }

    /** The archive copied to the cache (the library reads a file, not a stream); null when it is over [MAX_BYTES]. */
    private fun copyIn(uri: Uri): File? {
        val dir = File(cacheDir, "archive-view").also { it.deleteRecursively(); it.mkdirs() }
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val target = File(dir, FilePick.cacheName(name, intent.type))
        var total = 0L
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) { target.delete(); return null }
                    out.write(buffer, 0, n)
                }
            }
        } ?: return null
        return target
    }

    private fun extract(name: String) {
        val file = archive ?: return
        if (!FilesSupport.hasAccess(this)) return MetroToast.show(this, R.string.fm_need_access)
        lifecycleScope.launch {
            val made = withContext(Dispatchers.IO) { FileOps.extractOne(file, name, Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).also { it.mkdirs() }) }
            MetroToast.show(this@ArchiveViewActivity, if (made != null) R.string.fmx_archive_done else R.string.share_in_failed)
        }
    }

    @Composable
    override fun Content() {
        MiniFrame {}
        archive?.let { ArchiveListDialog(it, onExtractOne = ::extract, onClose = ::finish, tap = R.string.fmx_archive_tap_dl) }
    }

    override fun onDestroy() {
        if (isFinishing) File(cacheDir, "archive-view").deleteRecursively()
        super.onDestroy()
    }

    private companion object { const val MAX_BYTES = 1L shl 30 }
}
