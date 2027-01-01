package com.metrowin.launcher.datasense

import com.metrowin.launcher.ui.components.PageDialog
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.files.FilesActivity
import com.metrowin.launcher.files.FilesSupport
import com.metrowin.launcher.files.FilesThumbs
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A choice among a few, as words in a line: the one on is in the accent colour. */
@Composable
internal fun <T> Chips(options: List<T>, selected: T, label: @Composable (T) -> String, tag: String, onPick: (T) -> Unit) {
    val colors = LocalMetroColors.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        options.forEachIndexed { i, option ->
            val on = option == selected
            Box(Modifier.testTag("$tag:$i").semantics { this.selected = on }.metroPress(onClick = { onPick(option) }).padding(vertical = 8.dp)) {
                MetroText(label(option), size = 15.sp, weight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) LocalAccent.current else colors.subtle, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun Link(text: String, tag: String, detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag(tag).metroPress(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroText(text, size = 19.sp, weight = FontWeight.Normal, color = LocalAccent.current, modifier = Modifier.weight(1f))
        detail?.let { MetroText(it, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1) }
    }
}

@Composable
internal fun Heading(text: String) {
    MetroText(text, size = 16.sp, weight = FontWeight.SemiBold, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

/** A square that is filled when [on]. */
@Composable
internal fun Mark(on: Boolean) {
    val colors = LocalMetroColors.current
    Box(Modifier.size(22.dp).background(if (on) LocalAccent.current else colors.surface), contentAlignment = Alignment.Center) {
        if (on) MetroText("✓", size = 14.sp, weight = FontWeight.SemiBold, color = onAccent())
    }
}

/** Asks before anything is deleted: what, how much, and where it goes. */
@Composable
internal fun ConfirmDialog(text: String, action: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    PageDialog {
        DialogFrame(onCancel = onCancel) {
            MetroText(text, size = 18.sp, weight = FontWeight.Normal)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(action, Modifier.testTag("st:confirm"), onClick = onConfirm)
                MetroButton(stringResource(R.string.dsx_close), onClick = onCancel)
            }
        }
    }
}

internal fun openInFiles(context: Context, folder: String) {
    context.startActivity(Intent(context, FilesActivity::class.java).putExtra(FilesActivity.PATH, folder).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun dayOf(millis: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(millis))

/** The folder of a file as it is read: without the start that all of them have. */
internal fun shortPath(path: String, root: String) = path.removePrefix(root).trimStart('/').ifEmpty { "/" }

@Composable
internal fun Thumb(path: String) {
    val bitmap = FilesThumbs.load(File(path), rich = true, side = 128)
    val colors = LocalMetroColors.current
    Box(Modifier.size(44.dp).background(colors.surface), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else MetroText(path.substringAfterLast('.', "").take(4).uppercase(), size = 11.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
    }
}

@Composable
internal fun FileLine(e: Entry, root: String, on: Boolean?, onClick: () -> Unit, onLong: (() -> Unit)? = null, note: String? = null) {
    Row(
        Modifier.fillMaxWidth().testTag("st:file:${e.name}").semantics { if (on != null) selected = on }
            .metroPress(onClick = onClick, onLongClick = onLong, longClickLabel = onLong?.let { stringResource(R.string.stg_select) }).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on != null) { Mark(on); Spacer(Modifier.width(10.dp)) }
        Thumb(e.path)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            MetroText(e.name, size = 17.sp, weight = FontWeight.Normal, maxLines = 1)
            MetroText(
                listOfNotNull(note, dayOf(e.modified), shortPath(e.folder, root)).joinToString(" · "),
                size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1,
            )
        }
        MetroText(bytes(e.size), size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(start = 8.dp))
    }
}

/** What can be done with the files marked: to the trash (asked first), shared, moved, left out of the lists, or made smaller. */
@Composable
internal fun SelectionBar(chosen: List<Entry>, root: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val total = chosen.sumOf { it.size }
    Column(Modifier.fillMaxWidth().testTag("st:bar")) {
        said?.let { PageNote(it) }
        if (busy) com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth())
        if (chosen.isEmpty()) return@Column
        MetroText(pluralStringResource(R.plurals.stg_selected, chosen.size, chosen.size, bytes(total)), size = 15.sp, weight = FontWeight.Normal)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.stg_trash), Modifier.testTag("st:trash")) { asking = true }
            MetroButton(stringResource(R.string.stg_share)) { share(context, chosen) }
            MetroButton(stringResource(R.string.stg_move), Modifier.testTag("st:move")) { moving = true }
            MetroButton(stringResource(R.string.stg_exclude)) { chosen.forEach { StorageStore.setExcluded(context, it.path, true) }; onDone() }
            val one = chosen.singleOrNull()
            val kind = one?.let { StorageEngine.kind(it.name) }
            if (one != null && (kind == FileKind.Image || kind == FileKind.Video)) {
                MetroButton(stringResource(if (kind == FileKind.Image) R.string.stg_smaller_photo else R.string.stg_smaller_video)) {
                    if (busy) return@MetroButton
                    busy = true
                    scope.launch {
                        val made = if (kind == FileKind.Image) withContext(Dispatchers.IO) { StorageMedia.smallerCopy(context, one) } else StorageMedia.smallerVideo(context, one)
                        busy = false
                        said = if (made == null) context.getString(R.string.stg_smaller_failed) else context.getString(R.string.stg_smaller_done, made.name, bytes(made.length()))
                    }
                }
                MetroButton(stringResource(R.string.stg_open_folder)) { openInFiles(context, one.folder) }
            }
        }
    }
    if (asking) ConfirmDialog(pluralStringResource(R.plurals.stg_trash_ask, chosen.size, chosen.size, bytes(total)), stringResource(R.string.stg_trash), onConfirm = {
        asking = false
        busy = true
        scope.launch {
            val done = withContext(Dispatchers.IO) { StorageStore.trash(context, chosen) }
            busy = false
            said = context.getString(if (done.size == chosen.size) R.string.stg_in_trash else R.string.stg_some_failed, done.size)
            onDone()
        }
    }, onCancel = { asking = false })
    if (moving) {
        val places = remember {
            FilesSupport.storages(context).filter { !it.readOnly }.flatMap { place ->
                listOf(place.name to File(place.file, if (place.removable) "MetroWin" else Environment.DIRECTORY_DOCUMENTS))
            } + FilesSupport.standardFolders(context).map { it.name to it.file }
        }
        PageDialog {
            DialogFrame(onCancel = { moving = false }) {
                MetroText(stringResource(R.string.stg_move), size = 20.sp, weight = FontWeight.Normal)
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    places.distinctBy { it.second }.forEach { (name, folder) ->
                        Link("$name — ${shortPath(folder.absolutePath, Environment.getExternalStorageDirectory().absolutePath)}", "st:to:$name") {
                            moving = false
                            busy = true
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { StorageStore.move(context, chosen, folder) }
                                busy = false
                                said = context.getString(R.string.stg_moved, n)
                                onDone()
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun share(context: Context, chosen: List<Entry>) {
    runCatching {
        val uris = ArrayList(chosen.map { FilesSupport.uri(context, File(it.path)) })
        val send = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size == 1) send.putExtra(Intent.EXTRA_STREAM, uris[0]) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private const val PAGE = 50
private val SIZES = listOf(0L, 50L, 100L, 1000L)
private val AGES = listOf(0, 30, 90, 180, 365)

/** A list of files with its filters (size, age), its order, and several of them marked at once. [files] is what the view is about, not yet filtered. */
@Composable
internal fun FileList(files: List<Entry>, root: String, startMb: Long = 0, startDays: Int = 0, header: (@Composable () -> Unit)? = null, onChanged: () -> Unit) {
    val context = LocalContext.current
    var minMb by remember { mutableStateOf(startMb) }
    var days by remember { mutableIntStateOf(startDays) }
    var sort by remember { mutableStateOf(SortBy.Size) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var shown by remember { mutableIntStateOf(PAGE) }
    var excludedAt by remember { mutableIntStateOf(0) }
    val list = remember(files, minMb, days, sort, excludedAt) {
        val excluded = StorageStore.excluded(context)
        val now = System.currentTimeMillis()
        StorageEngine.sorted(files.filter { it.size >= minMb * StorageEngine.MB && (days == 0 || StorageEngine.olderThan(it, days, now)) && !StorageEngine.excluded(it.path, excluded) }, sort)
    }
    // What is marked and no longer listed is not acted on.
    val marked = remember(list, chosen) { list.filter { it.path in chosen } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("st:list")) {
            item {
                header?.invoke()
                Chips(SIZES, minMb, { if (it == 0L) stringResource(R.string.stg_any_size) else "≥ ${bytes(it * StorageEngine.MB)}" }, "st:size") { minMb = it; shown = PAGE }
                Chips(AGES, days, { if (it == 0) stringResource(R.string.stg_any_age) else pluralStringResource(R.plurals.stg_older, it, it) }, "st:age") { days = it; shown = PAGE }
                Chips(SortBy.entries, sort, { stringResource(when (it) { SortBy.Size -> R.string.stg_by_size; SortBy.Date -> R.string.stg_by_date; SortBy.Name -> R.string.stg_by_name }) }, "st:sort") { sort = it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(pluralStringResource(R.plurals.stg_files, list.size, list.size, bytes(list.sumOf { it.size })), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.weight(1f))
                    if (list.isNotEmpty()) Box(Modifier.testTag("st:all").metroPress(onClick = {
                        chosen = if (marked.size == list.size) emptySet() else list.mapTo(HashSet()) { it.path }
                    }).padding(8.dp)) {
                        MetroText(stringResource(if (marked.size == list.size) R.string.stg_none else R.string.stg_all), size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current)
                    }
                }
                if (list.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
            }
            items(list.take(shown), key = { it.path }) { e ->
                // A touch marks the file; a long one opens it.
                FileLine(e, root, e.path in chosen, onClick = { chosen = if (e.path in chosen) chosen - e.path else chosen + e.path }, onLong = { FilesSupport.openWith(context, File(e.path)) })
            }
            if (list.size > shown) item { Link(stringResource(R.string.stg_show_more, list.size - shown), "st:more") { shown += PAGE } }
        }
        SelectionBar(marked, root) { chosen = emptySet(); excludedAt++; onChanged() }
    }
}
