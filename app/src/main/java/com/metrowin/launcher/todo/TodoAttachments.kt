package com.metrowin.launcher.todo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.metrowin.launcher.R
import com.metrowin.launcher.notes.NoteFiles
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The files and photos of a thing to do, in the form that edits it: a row for each (a small picture, or the kind of file, and its size; a touch opens it in
 * the app the user has for it), a cross to take it off, and the two ways to add one: a file or photo from the picker of Android, or a photo from its camera.
 * Nothing is copied or taken off the item until the form is saved: [onChange] gets the names as they should be.
 */
@Composable
fun TodoAttachments(files: List<String>, onChange: (List<String>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { TodoAttach.files(context) }
    val current by androidx.compose.runtime.rememberUpdatedState(files)
    fun toast(id: Int) = MetroToast.show(context, id)

    /** Copies what [read] gives into the folder, and adds its name. */
    fun keep(extension: String, after: () -> Unit = {}, read: () -> java.io.InputStream?) {
        if (current.size >= TodoAttach.MAX_FILES) { toast(R.string.todo_attach_full); return }
        scope.launch {
            val name = withContext(Dispatchers.IO) { runCatching { read()!!.use { store.add(it, extension) } }.getOrNull().also { after() } }
            if (name == null) toast(R.string.todo_attach_failed) else onChange((current + name).let(TodoAttach::clean))
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(context.contentResolver.getType(uri)).orEmpty()
            .ifEmpty { uri.lastPathSegment?.substringAfterLast('.', "").orEmpty() }
        keep(ext) { context.contentResolver.openInputStream(uri) }
    }
    // The camera of the system writes into a file of the cache, which is copied in and deleted.
    var shot by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val taken = shot
        shot = null
        if (taken == null) return@rememberLauncherForActivityResult
        if (!ok) { taken.delete(); return@rememberLauncherForActivityResult }
        keep("jpg", after = { taken.delete() }) { taken.inputStream() }
    }
    fun shoot() {
        if (current.size >= TodoAttach.MAX_FILES) { toast(R.string.todo_attach_full); return }
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "todo-shot-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        shot = file
        runCatching { camera.launch(uri) }.onFailure { shot = null; file.delete(); toast(R.string.hf_shoot_failed) }
    }
    val cameraAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) shoot() else toast(R.string.hf_shoot_no_camera) }

    fun open(name: String) {
        val file = store.file(name)?.takeIf { it.isFile } ?: return toast(R.string.todo_attach_open_failed)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.')) ?: "*/*"
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { toast(R.string.todo_attach_open_failed) }
    }

    val colors = LocalMetroColors.current
    PageNote(stringResource(R.string.todo_attachments))
    files.forEach { name ->
        Row(Modifier.fillMaxWidth().testTag("todo:edit:file"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).metroPress(onClick = { open(name) }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val thumb by produceState<Bitmap?>(null, name) { value = if (NoteFiles.isPicture(name)) withContext(Dispatchers.IO) { store.picture(name, 160) } else null }
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.size(56.dp), contentScale = ContentScale.Crop) }
                        ?: MetroText(name.substringAfterLast('.').uppercase(), size = 14.sp, color = colors.subtle)
                }
                MetroText(
                    name.substringAfterLast('.').uppercase() + " · " + TodoAttach.sizeText(store.file(name)?.length() ?: 0L),
                    size = 16.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f),
                )
            }
            TodoChip("✕", false, "todo:edit:filedel", description = stringResource(R.string.todo_attach_remove)) { onChange(files - name) }
        }
    }
    if (files.size < TodoAttach.MAX_FILES) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TodoChip(stringResource(R.string.todo_attach_file), false, "todo:edit:attach") { pick.launch("*/*") }
        TodoChip(stringResource(R.string.todo_attach_photo), false, "todo:edit:photo") {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot() else cameraAccess.launch(Manifest.permission.CAMERA)
        }
    }
}
