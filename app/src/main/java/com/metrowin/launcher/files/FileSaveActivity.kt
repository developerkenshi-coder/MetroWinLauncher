package com.metrowin.launcher.files

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.mini.MiniActivity
import java.io.File
import kotlin.concurrent.thread

/** "Save in Files": another app shares something here, the person picks a folder and it is written there, never over a file. */
class FileSaveActivity : MiniActivity() {
    @Composable
    override fun Content() = FilesScreen(save = ::save)

    private fun sent(): List<Uri> {
        @Suppress("DEPRECATION")
        val uris = if (intent.action == Intent.ACTION_SEND_MULTIPLE) intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList().orEmpty()
        else listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        // Never a file of our own, whatever another app asks for.
        return uris.filter { FilePick.readable(it, packageName) }.take(100)
    }

    /** The name the sender gives, without anything that could put the file elsewhere. */
    private fun nameOf(uri: Uri): String {
        val given = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        val clean = given.substringAfterLast('/').filterNot { it.isISOControl() }.take(120)
        if (FileOps.validName(clean)) return clean
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(contentResolver.getType(uri)) ?: "bin"
        return "shared.$ext"
    }

    private fun save(dir: File) {
        val uris = sent()
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val app = applicationContext
        thread {
            var saved = 0
            var failed = 0
            for (uri in uris) {
                var target: File? = null
                runCatching {
                    target = FileOps.uniqueFile(dir, nameOf(uri))
                    contentResolver.openInputStream(uri)!!.use { input -> target!!.outputStream().use { input.copyTo(it) } }
                    saved++
                }.onFailure { target?.delete(); failed++ }
            }
            if (uris.isEmpty() && !text.isNullOrEmpty()) runCatching { FileOps.uniqueFile(dir, "shared.txt").writeText(text); saved++ }.onFailure { failed++ }
            runOnUiThread { MetroToast.show(app, if (failed == 0 && saved > 0) R.string.fm_saved else R.string.fm_save_failed); finish() }
        }
    }
}
