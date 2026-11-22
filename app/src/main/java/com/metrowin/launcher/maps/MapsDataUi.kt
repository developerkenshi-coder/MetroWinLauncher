package com.metrowin.launcher.maps

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.pages.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun mb(bytes: Long) = (bytes + 512 * 1024) / (1024 * 1024)

/**
 * The data of the map on the phone (MT39, MT43): the room each kind takes with a way to free it, and a copy of the saved places, lists, routes, Home and Work to a file with a preview
 * before it is taken back. A copy is added to what is there; nothing is replaced.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DataDialog(store: MapsStore, tilesBytes: Long, cacheMb: Int, onRestored: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var armed by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<String, MapsBackup.Preview>?>(null) }
    val sizes = remember(tick) { MapsSpace.sizes(context, tilesBytes) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(MapsBackup.write(store).toByteArray()) } != null }.getOrDefault(false) }
            MetroToast.show(context, if (ok) R.string.mp13_copy_saved else R.string.mp13_copy_failed)
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readText(context, uri) }.getOrNull() }
            val preview = text?.let { MapsBackup.preview(store, it) }
            if (text == null || preview == null) MetroToast.show(context, R.string.mp13_copy_bad) else pending = text to preview
        }
    }

    Panel(onClose, stringResource(R.string.mp13_data_title)) {
        PageNote(stringResource(R.string.mp13_space_title))
        PageNote(stringResource(R.string.mp13_space_tiles, mb(sizes.tiles), cacheMb))
        PageNote(stringResource(R.string.mp13_space_media, mb(sizes.photos), mb(sizes.voice), mb(MapsSpace.QUOTA_BYTES)))
        PageNote(stringResource(R.string.mp13_space_net, mb(sizes.net)))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp13_clear_net), false, "maps:data:net") { NetCore.clearDisk(); tick++ }
            // A tap arms the button and a second one does it: photos and notes are the user's own.
            @Composable fun guarded(id: String, label: Int, tag: String, act: () -> Unit) =
                PageChip(stringResource(if (armed == id) R.string.mp13_sure else label), armed == id, tag) { if (armed == id) { act(); armed = ""; tick++ } else armed = id }
            if (sizes.photos + sizes.voice > MapsSpace.QUOTA_BYTES) guarded("old", R.string.mp13_trim, "maps:data:trim") { MapsSpace.trim(context) }
            if (sizes.photos > 0) guarded("photos", R.string.mp13_del_photos, "maps:data:photos") { MapsSpace.deleteKind(context, "photo.jpg") }
            if (sizes.voice > 0) guarded("voice", R.string.mp13_del_voice, "maps:data:voice") { MapsSpace.deleteKind(context, "note.m4a") }
        }
        PageNote(stringResource(R.string.mp13_copy_title))
        PageNote(stringResource(R.string.mp13_copy_hint))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp13_copy_save), false, "maps:data:save") { saver.launch("maps-" + SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date()) + ".json") }
            PageChip(stringResource(R.string.mp13_copy_restore), false, "maps:data:restore") { opener.launch(arrayOf("application/json", "text/plain", "*/*")) }
        }
        pending?.let { (text, p) ->
            PageNote(stringResource(R.string.mp13_copy_preview, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(p.at)), p.places, p.lists, p.routes, p.homeWork))
            Wide(stringResource(R.string.mp13_copy_apply), ButtonRole.Primary, "maps:data:apply") {
                scope.launch {
                    val done = withContext(Dispatchers.IO) { MapsBackup.restore(store, text) }
                    pending = null
                    if (done == null) MetroToast.show(context, R.string.mp13_copy_bad) else { MetroToast.show(context, R.string.mp13_copy_done); onRestored() }
                }
            }
        }
    }
}
