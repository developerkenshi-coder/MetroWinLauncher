package com.metrowin.launcher.files

import com.metrowin.launcher.ui.anim.turnToPage
import android.content.pm.PackageManager
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

private fun size(bytes: Long) = StorageInfo.format(bytes, Locale.getDefault())

/** A page of the file manager: a big title in small letters, what it shows, and the bar with the way back. */
@Composable
private fun Page(title: String, onClose: () -> Unit, bar: List<AppBarItem> = emptyList(), content: @Composable ColumnScope.() -> Unit) {
    androidx.activity.compose.BackHandler { onClose() }
    MiniFrame {
        MetroText(title.lowercase(Locale.getDefault()), size = 36.sp, weight = FontWeight.Light, maxLines = 1, minScale = 0.6f, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp))
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), content = content)
        AppBar(listOf(AppBarItem(Mark.Back, stringResource(R.string.fm_back)) { onClose() }) + bar)
    }
}

@Composable
private fun Section(text: String) = MetroText(text, size = 22.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))

@Composable
private fun UsageBar(total: Long, free: Long) {
    val used = if (total > 0) ((total - free).toFloat() / total).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).background(Color.Black.copy(alpha = 0.3f))) {
        // Nearly full is red.
        Box(Modifier.fillMaxWidth(used).height(8.dp).background(if (used > 0.9f) Color(0xFFE51400) else Color.White))
    }
}

/** The room of each volume, read once in a while: a card can be slow to answer. */
private val spaces = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

/** The places: a big tile for each storage with how full it is, then the folders, the bookmarks, the searches kept and the trash. */
@Composable
internal fun HomePage(
    storages: List<Place>, folders: List<Place>, bookmarks: List<File>, saved: List<Pair<String, File>>, trash: Boolean,
    onGo: (File) -> Unit, onSaved: (String, File) -> Unit, onTrash: () -> Unit, onEject: () -> Unit, onClose: () -> Unit,
) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Page(stringResource(R.string.fm_places), onClose) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(storages, key = { it.file.path }) { place ->
                val space by produceState(spaces[place.file.path], place.file) {
                    value = withContext(Dispatchers.IO) { runCatching { place.file.totalSpace to place.file.usableSpace }.getOrDefault(0L to 0L) }.also { spaces[place.file.path] = it }
                }
                Column(Modifier.fillMaxWidth().testTag("fm:place").background(accent).metroPress(onClick = { onGo(place.file) }).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilesGlyph(if (place.removable) FilesIcon.Card else FilesIcon.Phone, 36.dp, Modifier.padding(end = 12.dp), onAccent())
                        MetroText(place.name, size = 24.sp, color = onAccent(), maxLines = 1, modifier = Modifier.weight(1f))
                    }
                    space?.takeIf { it.first > 0 }?.let { (total, free) ->
                        UsageBar(total, free)
                        MetroText(stringResource(R.string.ds_of_total, size(total), size(free)), size = 13.sp, weight = FontWeight.Normal, color = onAccent(), modifier = Modifier.padding(top = 4.dp))
                    }
                    if (place.readOnly) MetroText(stringResource(R.string.fmp_read_only), size = 13.sp, weight = FontWeight.Normal, color = onAccent())
                    if (!place.file.canRead()) MetroText(stringResource(R.string.fm_unreadable), size = 13.sp, weight = FontWeight.Normal, color = onAccent(), maxLines = 3)
                    if (place.removable) MetroText(
                        stringResource(R.string.fmp_eject), size = 16.sp, color = onAccent(),
                        modifier = Modifier.testTag("fm:eject").semantics { role = Role.Button }.metroPress(onClick = onEject).defaultMinSize(minHeight = 48.dp).padding(vertical = 12.dp),
                    )
                }
            }
            items(folders + bookmarks.map { Place(it.name.ifEmpty { it.path }, it, Place.Kind.Bookmark) }) { place ->
                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("fm:place").metroPress(onClick = { onGo(place.file) }), verticalAlignment = Alignment.CenterVertically) {
                    FilesGlyph(if (place.kind == Place.Kind.Bookmark) FilesIcon.Star else FilesIcon.Folder, 22.dp, Modifier.padding(end = 12.dp), accent)
                    MetroText(place.name, size = 21.sp, maxLines = 1)
                }
            }
            items(saved) { (query, dir) ->
                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("fm:place:search").metroPress(onClick = { onSaved(query, dir) }), verticalAlignment = Alignment.CenterVertically) {
                    FilesGlyph(FilesIcon.Search, 22.dp, Modifier.padding(end = 12.dp), accent)
                    MetroText(query, size = 21.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    MetroText("  " + dir.name, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                }
            }
            if (trash) item {
                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("fm:place:trash").metroPress(onClick = onTrash), verticalAlignment = Alignment.CenterVertically) {
                    FilesGlyph(FilesIcon.Trash, 22.dp, Modifier.padding(end = 12.dp))
                    MetroText(stringResource(R.string.fm_trash), size = 21.sp)
                }
            }
        }
    }
}

/** How many files of each kind the storage has and how much they take. */
private fun tally(root: File, showHidden: Boolean, active: () -> Boolean): Map<Category, Pair<Int, Long>> {
    val count = IntArray(Category.entries.size)
    val bytes = LongArray(Category.entries.size)
    FileViews.walk(root, showHidden, active) { f ->
        val c = (FileKinds.byName(f.name)?.category ?: Category.Other).ordinal
        count[c]++; bytes[c] += f.length()
    }
    return Category.entries.associateWith { count[it.ordinal] to bytes[it.ordinal] }
}

/** The groups of files as coloured tiles with how many and how big, then the views and the tags. */
@Composable
internal fun CategoriesPage(
    root: File, showHidden: Boolean, recent: Boolean, duplicates: Boolean, tags: Map<String, Int>, prefs: FilesPrefs,
    onPick: (Category) -> Unit, onSpecial: (Special, Int) -> Unit, onClose: () -> Unit,
) {
    val accent = LocalAccent.current
    val tally by produceState<Map<Category, Pair<Int, Long>>?>(null, root) { value = withContext(Dispatchers.IO) { tally(root, showHidden) { isActive } } }
    Page(stringResource(R.string.fm_categories), onClose) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Category.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { c ->
                        val tint = categoryColor(c, accent)
                        Column(Modifier.weight(1f).heightIn(min = 104.dp).testTag("fm:cat:${c.name}").background(tint).metroPress(onClick = { onPick(c) }).padding(10.dp)) {
                            MetroText(stringResource(categoryName(c)), size = 19.sp, color = onTint(tint), maxLines = 2, minScale = 0.7f)
                            tally?.get(c)?.let { (n, b) ->
                                MetroText(pluralStringResource(R.plurals.fmp_files_count, n, n), size = 13.sp, weight = FontWeight.Normal, color = onTint(tint), maxLines = 1)
                                MetroText(size(b), size = 24.sp, weight = FontWeight.Light, color = onTint(tint), maxLines = 1)
                            }
                        }
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
            if (recent) MenuRow(stringResource(R.string.fmx_recent), "fm:cat:recent") { onSpecial(Special.Recent, 0) }
            MenuRow(stringResource(R.string.fm_downloads), "fm:cat:downloads") { onSpecial(Special.Downloads, 0) }
            MenuRow(stringResource(R.string.fmp_screenshots), "fm:cat:screenshots") { onSpecial(Special.Screenshots, 0) }
            MenuRow(stringResource(R.string.fmx_largest), "fm:cat:large") { onSpecial(Special.Large, 0) }
            if (duplicates) MenuRow(stringResource(R.string.fmx_duplicates), "fm:cat:duplicates") { onSpecial(Special.Duplicates, 0) }
            tags.values.distinct().sorted().forEach { n ->
                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag("fm:cat:tag:$n").metroPress(onClick = { onSpecial(Special.Tagged, n) }), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 12.dp).size(24.dp).background(TAG_COLORS.getOrElse(n - 1) { accent }))
                    MetroText(prefs.tagName(n).ifEmpty { stringResource(R.string.fmx_tag_n, n) }, size = 20.sp, weight = FontWeight.Normal)
                }
            }
        }
    }
}

/** A rectangle of the map of the space: where it is and how big, as parts of the whole. */
internal class Tile(val index: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/** Cuts a rectangle into one for each of [values], each as big as its value: the list is halved by weight and the longer side cut. */
internal fun treemap(values: List<Long>, w: Float = 1f, h: Float = 1f): List<Tile> {
    val out = ArrayList<Tile>()
    fun cut(from: Int, to: Int, x: Float, y: Float, w: Float, h: Float) {
        if (to <= from) return
        if (to - from == 1) { out += Tile(from, x, y, w, h); return }
        val total = (from until to).sumOf { values[it] }.coerceAtLeast(1L)
        var split = from + 1
        var first = values[from]
        while (split < to - 1 && first + values[split] <= total / 2) first += values[split++]
        val share = (first.toFloat() / total).coerceIn(0.05f, 0.95f)
        if (w >= h) { cut(from, split, x, y, w * share, h); cut(split, to, x + w * share, y, w * (1 - share), h) }
        else { cut(from, split, x, y, w, h * share); cut(split, to, x, y + h * share, w, h * (1 - share)) }
    }
    cut(0, values.size, 0f, 0f, w, h)
    return out
}

/** The sizes of the folders already measured, until the folder changes. */
private val sizes = java.util.concurrent.ConcurrentHashMap<String, List<Pair<File, Long>>>()

/** What takes the room of a folder: a map of rectangles, the colours of the kinds, and the list. */
@Composable
internal fun AnalyzerPage(dir: File, showHidden: Boolean, onGo: (File) -> Unit, onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val key = dir.path + dir.lastModified() + showHidden
    val list by produceState(sizes[key], key) { value = withContext(Dispatchers.IO) { FileViews.folderSizes(dir, showHidden) { isActive } }.also { sizes[key] = it } }
    val kinds by produceState<Map<Category, Pair<Int, Long>>?>(null, key) { value = withContext(Dispatchers.IO) { tally(dir, showHidden) { isActive } } }
    Page(stringResource(R.string.fmx_analyzer), onClose) {
        val found = list
        if (found == null) { MetroProgressBar(Modifier.padding(vertical = 6.dp)); PageNote(stringResource(R.string.fm_working)); return@Page }
        if (found.isEmpty()) { PageNote(stringResource(R.string.fm_folder_empty)); return@Page }
        val total = found.sumOf { it.second }.coerceAtLeast(1L)
        MetroText(dir.name.ifEmpty { "/" } + "  ·  " + size(total), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        kinds?.let { k ->
            val sum = k.values.sumOf { it.second }.coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(12.dp)) {
                k.filterValues { it.second * 200 >= sum }.forEach { (c, v) -> Box(Modifier.weight(v.second.toFloat()).height(12.dp).background(categoryColor(c, accent))) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                k.filterValues { it.second > 0 }.forEach { (c, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.padding(end = 4.dp).size(10.dp).background(categoryColor(c, accent)))
                        MetroText(stringResource(categoryName(c)) + " " + size(v.second), size = 12.sp, weight = FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("fm:analyzer:list")) {
            item {
                val top = found.take(12).filter { it.second > 0 }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(220.dp)) {
                    treemap(top.map { it.second }).forEach { t ->
                        val (file, bytes) = top[t.index]
                        Box(
                            Modifier.offset(maxWidth * t.x, 220.dp * t.y).size(maxWidth * t.w, 220.dp * t.h).padding(1.dp)
                                .background(accent.copy(alpha = 1f - 0.05f * t.index)).metroPress(onClick = { if (file.isDirectory) onGo(file) }).padding(4.dp),
                        ) {
                            if (t.w > 0.2f && t.h > 0.18f) Column {
                                MetroText(file.name, size = 12.sp, color = onAccent(), maxLines = 1, minScale = 1f)
                                MetroText(size(bytes), size = 11.sp, weight = FontWeight.Normal, color = onAccent(), maxLines = 1)
                            }
                        }
                    }
                }
            }
            items(found, key = { it.first.path }) { (file, bytes) ->
                Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).let { if (file.isDirectory) it.metroPress(onClick = { onGo(file) }) else it }, verticalAlignment = Alignment.CenterVertically) {
                    MetroText(file.name, size = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    MetroText(size(bytes) + "  " + (bytes * 100 / total) + "%", size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                }
            }
        }
    }
}

/** The trash: what is in it with a small picture, how long each thing has left, how much it takes and how long things are kept. */
@Composable
internal fun TrashPage(trash: TrashSet, prefs: FilesPrefs, onChanged: () -> Unit, fallback: File, onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var days by remember { mutableIntStateOf(prefs.trashDays) }
    val items by produceState<List<Pair<Trashed, File?>>?>(null, version) { value = withContext(Dispatchers.IO) { trash.list().filter { !FilesLock.shut(File(it.original)) }.map { it to trash.fileOf(it) } } }
    // Deleting for good is asked twice: the first touch marks what would go ([sure] is "" for all of it), the second does it.
    var sure by remember { mutableStateOf<String?>(null) }
    Page(
        stringResource(R.string.fm_trash), onClose,
        if (items.isNullOrEmpty()) emptyList() else listOf(
            AppBarItem(Mark.Trash, stringResource(if (sure == "") R.string.fmx_empty_confirm else R.string.fm_empty_trash)) {
                if (sure == "") { sure = null; scope.launch { withContext(Dispatchers.IO) { if (FilesLock.folder == null) trash.empty() else items.orEmpty().forEach { trash.purge(it.first) } }; version++ } } else sure = ""
            },
        ),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90).forEach { n -> PageChip(pluralStringResource(R.plurals.fmp_days, n, n), days == n, "fm:trash:days:$n") { days = n; prefs.trashDays = n } }
        }
        PageNote(stringResource(R.string.fmp_trash_private))
        val list = items
        if (list != null) MetroText(size(list.sumOf { it.first.size }), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(vertical = 6.dp))
        if (list?.isEmpty() == true) PageNote(stringResource(R.string.fm_trash_empty), Modifier.testTag("fm:trash:empty"))
        val purgeLabel = stringResource(R.string.fm_delete_forever)
        LazyColumn(Modifier.fillMaxSize()) {
            items(list.orEmpty(), key = { it.first.id }) { (item, file) ->
                Row(Modifier.fillMaxWidth().testTag("fm:trash:item").padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 10.dp).size(44.dp).background(accent), contentAlignment = Alignment.Center) {
                        // The copy in the trash has no extension: the name it had says what it is.
                        val picture = item.name.substringAfterLast('.', "").lowercase() in FileKinds.DECODABLE
                        val thumb by produceState<ImageBitmap?>(null, item.id) { if (picture && file != null) value = withContext(Dispatchers.IO) { FilesThumbs.large(file) } }
                        thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: FilesGlyph(if (file?.isDirectory == true) FilesIcon.Folder else FilesIcon.Text, 24.dp, color = onAccent())
                    }
                    Column(Modifier.weight(1f)) {
                        MetroText(item.name, size = 18.sp, maxLines = 1)
                        val left = (days - (System.currentTimeMillis() - item.deleted) / 86_400_000L).toInt().coerceAtLeast(0)
                        MetroText(size(item.size) + "  ·  " + pluralStringResource(R.plurals.fmp_expires, left, left) + "  ·  " + File(item.original).parent.orEmpty(), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2, minScale = 1f)
                    }
                    Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("fm:trash:restore").metroPress(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { trash.restore(item, fallback) }; version++; onChanged() }
                    }), contentAlignment = Alignment.Center) { MetroText(stringResource(R.string.fm_restore), size = 15.sp, color = accent, modifier = Modifier.padding(8.dp)) }
                    Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = purgeLabel; role = Role.Button }.metroPress(onClick = {
                        if (sure == item.id) { sure = null; scope.launch { withContext(Dispatchers.IO) { trash.purge(item) }; version++ } } else sure = item.id
                    }), contentAlignment = Alignment.Center) {
                        if (sure == item.id) MetroText(stringResource(R.string.fmx_sure), size = 15.sp, color = accent, modifier = Modifier.padding(8.dp))
                        else FilesGlyph(FilesIcon.Delete, 20.dp, color = colors.subtle)
                    }
                }
            }
        }
    }
}

/** What an archive holds, as folders: a touch goes into a folder or marks a file, and what is marked is extracted beside the archive. */
@Composable
internal fun ArchivePage(file: File, onClose: () -> Unit, onExtract: (Set<String>, CharArray?) -> Unit) {
    val colors = LocalMetroColors.current
    var password by remember { mutableStateOf<CharArray?>(null) }
    var typed by remember { mutableStateOf("") }
    var under by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val state by produceState<Pair<Boolean, List<FileOps.ArchiveItem>?>?>(null, file, password) {
        value = null
        value = withContext(Dispatchers.IO) {
            val locked = FileOps.is7z(file) && !FileOps.testHead(file, password)
            locked to if (locked) null else FileOps.listArchive(file, password = password)
        }
    }
    val items = state?.second
    val shown = remember(items, under) { items?.let { FileOps.childrenOf(it, under) }.orEmpty() }
    androidx.activity.compose.BackHandler(enabled = under.isNotEmpty()) { under = under.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } }
    Page(
        file.name, { if (under.isEmpty()) onClose() else under = under.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } },
        if (items.isNullOrEmpty()) emptyList() else listOf(
            AppBarItem(Mark.Check, stringResource(R.string.fm_extract_here)) { onExtract(chosen.ifEmpty { shown.map { it.name }.toSet() }, password) },
        ),
    ) {
        if (under.isNotEmpty()) MetroText(under, size = 14.sp, weight = FontWeight.Normal, color = LocalAccent.current, maxLines = 1)
        when {
            state == null -> MetroProgressBar(Modifier.padding(vertical = 6.dp))
            state?.first == true -> {
                MetroTextField(typed, { typed = it.take(100) }, stringResource(R.string.fmp_password), Modifier.testTag("fm:password"), password = true, onSearch = { password = typed.toCharArray() })
                MetroButton(stringResource(R.string.fmp_open), Modifier.padding(top = 8.dp)) { password = typed.toCharArray() }
            }
            items == null || items.isEmpty() -> PageNote(stringResource(R.string.fmx_archive_unreadable))
            else -> LazyColumn(Modifier.fillMaxSize().testTag("fm:archive:list")) {
                items(shown, key = { it.name }) { item ->
                    val on = item.name in chosen
                    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The box marks; the name of a folder goes into it.
                        Box(Modifier.size(48.dp).metroPress(onClick = { chosen = if (on) chosen - item.name else chosen + item.name }), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(28.dp).background(if (on) LocalAccent.current else colors.surface), contentAlignment = Alignment.Center) {
                                if (on) FilesGlyph(FilesIcon.Check, 18.dp, color = onAccent()) else if (item.isDir) FilesGlyph(FilesIcon.Folder, 18.dp)
                            }
                        }
                        Column(Modifier.weight(1f).metroPress(onClick = { if (item.isDir) under = item.name + "/" else chosen = if (on) chosen - item.name else chosen + item.name })) {
                            MetroText(item.name.substring(under.length), size = 17.sp, maxLines = 2, minScale = 1f)
                            if (!item.isDir) MetroText(size(item.size), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle)
                        }
                    }
                }
            }
        }
    }
}

/** What the two panels have that the other does not, and what is different; what is missing can be copied over. */
@Composable
internal fun ComparePage(left: File, right: File, showHidden: Boolean, onSync: (File, File, List<String>) -> Unit, onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val diff by produceState<Difference?>(null, left, right) { value = withContext(Dispatchers.IO) { FileTools.compare(left, right, showHidden) { isActive } } }
    Page(stringResource(R.string.fmp_compare), onClose) {
        // One inside the other: "copy what is missing" would copy a folder into itself.
        if (left != right && (FileOps.isInside(left, right) || FileOps.isInside(right, left))) { PageNote(stringResource(R.string.fmp_compare_nested)); return@Page }
        val d = diff
        if (d == null) { MetroProgressBar(Modifier.padding(vertical = 6.dp)); return@Page }
        LazyColumn(Modifier.fillMaxSize().testTag("fm:compare")) {
            fun group(title: @Composable () -> String, paths: List<String>, button: Int?, from: File, to: File) {
                item { Section(title() + " (" + paths.size + ")") }
                if (button != null && paths.isNotEmpty()) item { MetroButton(stringResource(button, to.name), Modifier.fillMaxWidth().testTag("fm:sync:${to.name}")) { onSync(from, to, paths) } }
                items(paths.take(200)) { MetroText(it, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2, minScale = 1f, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            if (d.onlyLeft.isEmpty() && d.onlyRight.isEmpty() && d.changed.isEmpty()) item { PageNote(stringResource(R.string.fmp_same)) }
            group({ stringResource(R.string.fmp_only_in, left.name) }, d.onlyLeft, R.string.fmp_copy_missing, left, right)
            group({ stringResource(R.string.fmp_only_in, right.name) }, d.onlyRight, R.string.fmp_copy_missing, right, left)
            group({ stringResource(R.string.fmp_different) }, d.changed, null, left, right)
        }
    }
}

/** What can usually go: installers of apps already there, old downloads, empty folders, temporary files and old screenshots. */
@Composable
internal fun CleanupPage(root: File, showHidden: Boolean, onDelete: (List<File>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val found by produceState<List<Pair<Int, List<File>>>?>(null, root) {
        value = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val installed = ArrayList<File>()
            val downloads = ArrayList<File>()
            val temporary = ArrayList<File>()
            val shots = ArrayList<File>()
            val pm = context.packageManager
            val download = File(root, "Download")
            FileViews.walk(root, showHidden, { isActive }) { f ->
                val old = now - f.lastModified()
                if (FilesThumbs.isApk(f)) {
                    val info = pm.getPackageArchiveInfo(f.path, 0)
                    val have = info?.let { runCatching { pm.getPackageInfo(it.packageName, 0) }.getOrNull() }
                    if (info != null && have != null && androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(have) >= androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)) installed += f
                }
                if (old > 90L * 86_400_000L && FileOps.isInside(f, download)) downloads += f
                if (FileTools.isTemporary(f)) temporary += f
                if (old > 30L * 86_400_000L && FileTools.isScreenshot(f)) shots += f
            }
            listOf(
                R.string.fmp_clean_apks to installed, R.string.fmp_clean_downloads to downloads,
                R.string.fmp_clean_empty to FileTools.emptyFolders(root, showHidden) { isActive }.filter { it.parentFile != root },
                R.string.fmp_clean_temp to temporary, R.string.fmp_clean_shots to shots,
            )
        }
    }
    Page(stringResource(R.string.fmp_cleanup), onClose) {
        val list = found
        if (list == null) { MetroProgressBar(Modifier.padding(vertical = 6.dp)); PageNote(stringResource(R.string.fm_working)); return@Page }
        LazyColumn(Modifier.fillMaxSize().testTag("fm:cleanup")) {
            list.forEach { (title, files) ->
                item {
                    Section(stringResource(title))
                    MetroText(
                        if (title == R.string.fmp_clean_empty) pluralStringResource(R.plurals.fmp_folders_count, files.size, files.size)
                        else pluralStringResource(R.plurals.fmp_files_count, files.size, files.size) + "  ·  " + size(files.sumOf { it.length() }),
                        size = 14.sp, weight = FontWeight.Normal, color = colors.subtle,
                    )
                    files.take(5).forEach { MetroText(it.name, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1) }
                    if (files.isNotEmpty()) MetroButton(stringResource(R.string.fm_delete), Modifier.padding(top = 6.dp).testTag("fm:clean:$title")) { onDelete(files) }
                }
            }
        }
    }
}

/** The details a picture, a song, a video or an installer has inside. */
private fun details(context: android.content.Context, file: File): List<Pair<Int, String>> = buildList {
    val category = FileKinds.byName(file.name)?.category
    if (category == Category.Photos) runCatching {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth > 0) add(R.string.fmp_dimensions to "${bounds.outWidth} × ${bounds.outHeight}")
        val exif = ExifInterface(file.path)
        exif.getAttribute(ExifInterface.TAG_DATETIME)?.let { add(R.string.fmp_taken to it) }
        listOfNotNull(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").takeIf { it.isNotBlank() }?.let { add(R.string.fmp_camera to it) }
        val at = FloatArray(2)
        @Suppress("DEPRECATION")
        if (exif.getLatLong(at)) add(R.string.fmp_position to "%.5f, %.5f".format(Locale.ROOT, at[0], at[1]))
    }
    if (category == Category.Audio || category == Category.Videos) runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            fun meta(key: Int) = r.extractMetadata(key)
            meta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { add(R.string.fmp_duration to android.text.format.DateUtils.formatElapsedTime(it / 1000)) }
            val w = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val h = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            if (w != null && h != null) add(R.string.fmp_dimensions to "$w × $h")
            meta(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { add(R.string.fmp_bitrate to "${it / 1000} kbit/s") }
            val extractor = android.media.MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                (0 until extractor.trackCount).mapNotNull { extractor.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.substringAfter('/') }.joinToString().takeIf { it.isNotEmpty() }?.let { add(R.string.fmp_codec to it) }
            } finally { extractor.release() }
        } finally { r.release() }
    }
    if (FilesThumbs.isApk(file)) runCatching {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.path, PackageManager.GET_PERMISSIONS) ?: return@runCatching
        add(R.string.fmp_package to info.packageName)
        add(R.string.fmp_version to "${info.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)})")
        val have = runCatching { pm.getPackageInfo(info.packageName, 0) }.getOrNull()
        if (have != null) add(R.string.fmp_installed to "${have.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(have)})")
        info.requestedPermissions?.takeIf { it.isNotEmpty() }?.let { p -> add(R.string.fmx_permissions to p.joinToString("\n") { it.substringAfterLast('.') }) }
    }
}

/** Writes the picture again without the place where it was taken. Only JPEG, PNG and WebP can be written. */
private fun removePosition(file: File): Boolean = runCatching {
    val exif = ExifInterface(file.path)
    listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_PROCESSING_METHOD,
    ).forEach { exif.setAttribute(it, null) }
    exif.saveAttributes()
}.isSuccess

/** Everything about a file, on a page: a big look at it, its details and its fingerprints. */
@Composable
internal fun PropertiesPage(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val total by produceState<Pair<Long, Int>?>(null, file) { value = withContext(Dispatchers.IO) { FileOps.size(file) to FileOps.countFiles(file) } }
    val inside by produceState<List<Pair<Int, String>>>(emptyList(), file, version) { value = withContext(Dispatchers.IO) { details(context, file) } }
    val sums = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    var working by remember { mutableStateOf(false) }
    var expected by remember { mutableStateOf("") }
    // One reading of the file gives the three sums; closing the page stops it.
    val sumProgress = remember { Progress().also { it.totalBytes = file.length() } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { sumProgress.cancel() } }
    var percent by remember { mutableIntStateOf(0) }
    LaunchedEffect(working) { while (working) { percent = if (sumProgress.totalBytes > 0) (sumProgress.doneBytes * 100 / sumProgress.totalBytes).toInt().coerceIn(0, 100) else 0; delay(200) } }
    val more by produceState<Triple<String, String, String?>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            val rights = (if (file.canRead()) "r" else "-") + (if (file.canWrite()) "w" else "-") + (if (file.canExecute()) "x" else "-")
            val link = runCatching { java.nio.file.Files.readSymbolicLink(file.toPath()).toString() }.getOrNull()
            Triple(rights, FileOps.mime(file), link)
        }
    }
    Page(stringResource(R.string.fm_properties), onClose) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(file.name, size = 22.sp, maxLines = 3)
            FilePreview(file)
            Row2(stringResource(R.string.fm_path), file.absolutePath)
            Row2(stringResource(R.string.fm_type), if (file.isDirectory) stringResource(R.string.stock_files) else more?.second ?: FileOps.mime(file))
            Row2(stringResource(R.string.fm_size), total?.let { size(it.first) } ?: "…")
            if (file.isDirectory) Row2(stringResource(R.string.fm_contains), total?.let { pluralStringResource(R.plurals.fm_items, it.second - 1, it.second - 1) } ?: "…")
            Row2(stringResource(R.string.fm_modified), android.text.format.DateFormat.getMediumDateFormat(context).format(Date(file.lastModified())) + " " + android.text.format.DateFormat.getTimeFormat(context).format(Date(file.lastModified())))
            inside.forEach { (label, value) -> Row2(stringResource(label), value) }
            if (inside.any { it.first == R.string.fmp_position } && file.canWrite()) MetroButton(stringResource(R.string.fmp_remove_position), Modifier.fillMaxWidth().testTag("fm:nogps")) {
                scope.launch { withContext(Dispatchers.IO) { removePosition(file) }; version++ }
            }
            more?.let { Row2(stringResource(R.string.fmx_permissions), it.first) }
            more?.third?.let { Row2(stringResource(R.string.fmx_link_to), it) }
            if (file.isFile) {
                listOf("MD5", "SHA-1", "SHA-256").forEach { algorithm -> sums[algorithm]?.let { Row2(algorithm, it, small = true) } }
                MetroButton(if (working) stringResource(R.string.fm_working) + " $percent%" else stringResource(R.string.fm_calculate), Modifier.fillMaxWidth().testTag("fm:checksums")) {
                    if (working) return@MetroButton
                    working = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { FileOps.checksums(file, progress = sumProgress) }
                        listOf("MD5", "SHA-1", "SHA-256").forEach { a -> sums[a] = result?.get(a) ?: "?" }
                        working = false
                    }
                }
                // A sum copied from a web page is compared with the ones worked out.
                MetroTextField(expected, { expected = it.take(128).trim() }, stringResource(R.string.fmp_compare_sum), Modifier.testTag("fm:sum:expected"))
                if (expected.isNotEmpty() && sums.isNotEmpty()) {
                    val match = sums.values.any { it.equals(expected, true) }
                    MetroText(stringResource(if (match) R.string.fmp_sum_ok else R.string.fmp_sum_bad), size = 17.sp, color = if (match) Color(0xFF60A917) else Color(0xFFE51400), maxLines = 2)
                }
            }
        }
    }
}

/** A table of a CSV file. */
@Composable
internal fun CsvPage(file: File, onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val rows by produceState<List<List<String>>?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { FileTools.csv(file.inputStream().use { i -> val b = ByteArray(512 * 1024); val n = i.read(b); if (n <= 0) "" else TextFiles.decode(b.copyOf(n)).text }) }.getOrDefault(emptyList()) }
    }
    Page(file.name, onClose) {
        val table = rows
        if (table == null) { MetroProgressBar(Modifier.padding(vertical = 6.dp)); return@Page }
        val columns = table.maxOfOrNull { it.size }?.coerceAtMost(30) ?: 0
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.width((120 * columns).coerceAtLeast(120).dp).testTag("fm:csv")) {
                items(table.size) { r ->
                    Row(Modifier.background(if (r == 0) colors.surface else Color.Transparent)) {
                        repeat(columns) { c ->
                            MetroText(table[r].getOrElse(c) { "" }, size = 14.sp, weight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal, maxLines = 2, minScale = 1f, modifier = Modifier.width(120.dp).padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The pictures of a folder on a black screen: swipe for the next, pinch and drag to look closer, a touch hides or brings back the bars.
 * The bar turns the picture, starts a slide show and shows its details.
 */
@Composable
fun ImageViewer(file: File, onClose: () -> Unit) {
    val pictures by produceState(listOf(file), file) {
        value = withContext(Dispatchers.IO) { file.parentFile?.listFiles().orEmpty().filter { it.isFile && FilesThumbs.isPicture(it) && (!it.name.startsWith(".") || it == file) }.sortedWith(compareBy(FileOps.NATURAL) { it.name }) }.ifEmpty { listOf(file) }
    }
    androidx.compose.runtime.key(pictures.size) { Pictures(pictures, pictures.indexOf(file).coerceAtLeast(0), onClose) }
}

@Composable
private fun Pictures(pictures: List<File>, first: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(first) { pictures.size }
    var bars by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    var properties by remember { mutableStateOf(false) }
    var turns by remember { mutableIntStateOf(0) }
    var zoomed by remember { mutableStateOf(false) }
    val now = pictures[pager.currentPage.coerceIn(0, pictures.lastIndex)]
    if (properties) return PropertiesPage(now) { properties = false }
    LaunchedEffect(playing) { while (playing) { delay(4000); pager.turnToPage((pager.currentPage + 1) % pictures.size) } }
    LaunchedEffect(pager.currentPage) { turns = 0; zoomed = false }
    androidx.activity.compose.BackHandler { onClose() }
    // The screen stays on while the pictures go by.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(playing) { view.keepScreenOn = playing; onDispose { view.keepScreenOn = false } }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("fm:viewer")) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { page ->
            val picture = pictures[page]
            val image by produceState<ImageBitmap?>(null, picture) { value = withContext(Dispatchers.IO) { FilesThumbs.large(picture) } }
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            LaunchedEffect(pager.currentPage) { if (page != pager.currentPage) { scale = 1f; offset = Offset.Zero } }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures(onTap = { bars = !bars; playing = false }, onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero; zoomed = scale > 1f }) }
                    .pointerInput(Unit) {
                        // Two fingers zoom; one finger drags only while zoomed, else it is left to the pager.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.size > 1 || scale > 1f) {
                                    scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                                    offset = if (scale == 1f) Offset.Zero else offset + event.calculatePan()
                                    zoomed = scale > 1f
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = image
                if (bitmap == null) MetroProgressBar(Modifier.padding(24.dp))
                else Image(
                    bitmap, picture.name,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                        if (page == pager.currentPage) rotationZ = turns * 90f
                    },
                    contentScale = ContentScale.Fit,
                )
            }
        }
        if (bars) {
            MetroText(now.name, size = 18.sp, color = Color.White, maxLines = 1, modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 24.dp, vertical = 12.dp))
            val context = LocalContext.current
            Box(Modifier.align(Alignment.BottomCenter)) {
                AppBar(
                    listOf(
                        AppBarItem(Mark.Back, stringResource(R.string.fm_back)) { onClose() },
                        AppBarItem(Mark.Share, stringResource(R.string.fm_share)) { FilesSupport.share(context, listOf(now)) },
                        AppBarItem(Mark.Refresh, stringResource(R.string.fmp_rotate)) { turns++ },
                        AppBarItem(Mark.Play, stringResource(R.string.fmp_slideshow)) { playing = true; bars = false },
                    ),
                    menu = listOf(
                        AppBarItem("", stringResource(R.string.fm_properties)) { properties = true },
                        AppBarItem("", stringResource(R.string.fmp_wallpaper)) { FilesSupport.useAs(context, now) },
                    ),
                    overlay = true,
                )
            }
        }
    }
}
