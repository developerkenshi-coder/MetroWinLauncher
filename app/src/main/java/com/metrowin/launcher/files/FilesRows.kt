package com.metrowin.launcher.files

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.tablet.mouseBand
import com.metrowin.launcher.ui.tablet.Dragged
import com.metrowin.launcher.ui.tablet.dragOut
import androidx.compose.ui.geometry.Rect
import com.metrowin.launcher.ui.apps.JumpList
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.MenuPanel
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.SelectableRow
import com.metrowin.launcher.ui.components.pullToRefresh
import com.metrowin.launcher.ui.components.scrollIndicator
import com.metrowin.launcher.ui.components.sectionHeader
import com.metrowin.launcher.ui.kids.CheckSquare
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale

/** How the rows of the list are drawn: each of these is an option of the file manager. */
internal data class RowLook(val colors: Boolean, val thumbs: Boolean, val rich: Boolean, val recentMark: Boolean, val largeText: Boolean, val details: Boolean = false)

/** What the rows mark about a file, besides what the file says. */
internal class Marks(val tags: Map<String, Int>, val bookmarks: List<File>, val locked: String?, val cut: Set<String>)

/** One thing that can be done with the files picked, as a line of a menu. */
class MenuAction(val label: String, val tag: String, val danger: Boolean = false, val run: () -> Unit)

/** What a panel asks of the screen. */
internal interface PaneEvents {
    fun activate()
    fun go(dir: File)
    fun open(file: File)
    /** The menu of a long touch on [file]; empty when there is none (a picker). */
    fun menu(file: File): List<MenuAction>
    fun home()
    fun newFolder()
    fun refresh()
    fun stopSearch()
    fun searched(query: String)
    fun saveSearch(query: String)
}

/** The colour of a kind of file; the folders have the accent colour. Each is dark enough for white letters or light enough for black ones, see [onTint]. */
internal fun categoryColor(category: Category?, accent: Color): Color = when (category) {
    null -> accent
    Category.Documents -> Color(0xFF0050EF)
    Category.Photos -> Color(0xFF60A917)
    Category.Videos -> Color(0xFFAA00FF)
    Category.Audio -> Color(0xFFFA6800)
    Category.Apk -> Color(0xFF008A00)
    Category.Other -> Color(0xFF647687)
}

internal fun onTint(tint: Color): Color = if (tint.luminance() > 0.5f) Color.Black else Color.White

/** The sign of a folder every phone has; null for any other. */
private fun folderSign(dir: File): FilesIcon? {
    if (dir.parentFile != android.os.Environment.getExternalStorageDirectory()) return null
    return when (dir.name) {
        "Download" -> FilesIcon.Download
        "DCIM" -> FilesIcon.Camera
        "Music" -> FilesIcon.Music
        "Movies" -> FilesIcon.Video
        "Pictures" -> FilesIcon.Image
        "Documents" -> FilesIcon.Text
        else -> null
    }
}

/** The sign of a kind of file; null for the ones that show their extension on a folded page. */
private fun kindSign(entry: Entry): FilesIcon? = when {
    FileOps.isArchive(entry.file) -> FilesIcon.Compress
    entry.extension == "pdf" -> null
    entry.extension in FileKinds.TEXT -> FilesIcon.Text
    else -> when (entry.category) {
        Category.Audio -> FilesIcon.Music
        Category.Videos -> FilesIcon.Video
        Category.Photos -> FilesIcon.Image
        Category.Apk -> FilesIcon.Apk
        else -> null
    }
}

/** A sheet with its corner folded and the extension on it. */
@Composable
private fun Sheet(extension: String, ink: Color) {
    Box(Modifier.size(30.dp, 36.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val fold = size.width * 0.36f
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width - fold, 0f); lineTo(size.width, fold); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, ink.copy(alpha = 0.25f))
            drawPath(Path().apply { moveTo(size.width - fold, 0f); lineTo(size.width - fold, fold); lineTo(size.width, fold); close() }, ink.copy(alpha = 0.7f))
        }
        MetroText(extension.take(4).uppercase(Locale.ROOT).ifEmpty { "·" }, size = 11.sp, weight = FontWeight.SemiBold, minScale = 0.5f, maxLines = 1, color = ink, modifier = Modifier.padding(bottom = 4.dp, start = 2.dp, end = 2.dp))
    }
}

/** "3:05" under the play sign of a video, read away from the screen. */
@Composable
private fun Duration(file: File, modifier: Modifier) {
    val seconds by produceState<Long?>(null, file.path, file.lastModified()) { value = withContext(Dispatchers.IO) { FilesThumbs.seconds(file) } }
    MetroText(
        "▶ " + (seconds?.let { android.text.format.DateUtils.formatElapsedTime(it) } ?: ""), size = 9.sp, weight = FontWeight.SemiBold, color = Color.White,
        maxLines = 1, minScale = 0.7f, modifier = modifier.background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 2.dp),
    )
}

/** "today 14:32", "yesterday", or the date. */
@Composable
private fun rememberWhen(modified: Long): String {
    val context = LocalContext.current
    val today = stringResource(R.string.fmp_today)
    val yesterday = stringResource(R.string.fmp_yesterday)
    return remember(modified, today) {
        when {
            android.text.format.DateUtils.isToday(modified) -> today + " " + android.text.format.DateFormat.getTimeFormat(context).format(Date(modified))
            android.text.format.DateUtils.isToday(modified + 86_400_000L) -> yesterday
            else -> android.text.format.DateFormat.getMediumDateFormat(context).format(Date(modified))
        }
    }
}

@Composable
private fun CheckRow(text: String, checked: Boolean, tag: String, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag(tag)
            .semantics(mergeDescendants = true) { role = Role.Checkbox; toggleableState = if (checked) ToggleableState.On else ToggleableState.Off }
            .metroPress(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckSquare(checked, Modifier.padding(end = 12.dp))
        MetroText(text, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
    }
}

@Composable
private fun EmptyNote(text: String, tag: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        GlyphIcon(Glyph.Folder, 96.dp, Modifier.padding(bottom = 12.dp), LocalMetroColors.current.subtle.copy(alpha = 0.6f))
        PageNote(text)
        if (action != null) MetroButton(action, Modifier.padding(top = 12.dp).testTag("fm:empty:new"), onClick = onAction)
    }
}

/** Grey rows where the list will be, so the page does not jump from empty to full. */
@Composable
private fun Placeholders() {
    val grey = LocalMetroColors.current.surface
    Column {
        repeat(6) {
            Row(Modifier.padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(grey))
                Column(Modifier.padding(start = 12.dp)) {
                    Box(Modifier.width((180 - it % 3 * 30).dp).height(14.dp).background(grey))
                    Box(Modifier.padding(top = 6.dp).width(100.dp).height(10.dp).background(grey))
                }
            }
        }
    }
}

/** The menu that opens under a long touch, as the context menu of Windows Phone. */
@Composable
private fun ContextMenu(actions: List<MenuAction>, onClose: () -> Unit) {
    Popup(alignment = Alignment.TopStart, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        MenuPanel(Modifier.widthIn(min = 240.dp, max = 320.dp), tag = "fm:context") {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                actions.forEach { a -> MenuItem(a.label, { onClose(); a.run() }, Modifier.testTag(a.tag), color = if (a.danger) Color(0xFFE51400) else null) }
            }
        }
    }
}

/** A handle on the right edge to drag through a long list, with the letter (or the heading) where it is. */
@Composable
private fun FastScroller(state: LazyListState, count: Int, label: (Int) -> String, modifier: Modifier) {
    if (count < 60) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(1) }
    val at = state.firstVisibleItemIndex.coerceIn(0, count - 1)
    Box(
        modifier.fillMaxHeight().width(28.dp).pointerInput(count) {
            height = size.height.coerceAtLeast(1)
            detectVerticalDragGestures(onDragStart = { dragging = true }, onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { change, _ ->
                height = size.height.coerceAtLeast(1)
                val target = (change.position.y / height * count).toInt().coerceIn(0, count - 1)
                change.consume()
                scope.launch { state.scrollToItem(target) }
            }
        },
    ) {
        val accent = LocalAccent.current
        Canvas(Modifier.fillMaxSize()) {
            val h = 48.dp.toPx()
            drawRect(accent.copy(alpha = if (dragging) 1f else 0.6f), Offset(size.width - 6.dp.toPx(), (size.height - h) * at / count), androidx.compose.ui.geometry.Size(6.dp.toPx(), h))
        }
        if (dragging) Popup(alignment = Alignment.Center) {
            Box(Modifier.size(96.dp).background(accent), contentAlignment = Alignment.Center) { MetroText(label(at), size = 40.sp, color = onAccent(), maxLines = 1, minScale = 0.4f) }
        }
    }
}

/** The name of a heading of the list: a letter, or the group by date, size or type. */
@Composable
private fun groupTitle(key: String, sort: SortKey): String = when (sort) {
    SortKey.Name -> key
    SortKey.Type -> key.ifEmpty { "·" }
    else -> stringResource(
        when (key) {
            "d0" -> R.string.fmp_today; "d1" -> R.string.fmp_week; "d2" -> R.string.fmp_month; "d3" -> R.string.fmp_older
            "s0" -> R.string.fmp_huge; "s1" -> R.string.fmp_big; "s2" -> R.string.fmp_medium; "s3" -> R.string.fmp_small
            else -> R.string.fmp_folders
        },
    )
}

@Composable
internal fun PanePage(
    pane: PaneState,
    index: Int,
    places: List<Place>,
    data: PaneData,
    tiles: Boolean,
    tileSide: Int,
    look: RowLook,
    contentSearch: Boolean,
    marks: Marks,
    events: PaneEvents,
    /** The order of the list: it says what the headings are. */
    sort: SortKey,
    history: List<String>,
    range: Boolean = true,
    /** A picker for another app: a long touch does not pick (nothing is changed from here). */
    picking: Boolean = false,
) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val haptics = LocalHapticFeedback.current
    val category = pane.category
    val special = pane.special
    // The name of where you are is the heading of the list: in Windows Phone a group is named large, in the accent colour.
    val classic = LocalStyle.current.isClassic
    val away = category != null || special != null
    val crumbs = if (!away) relative(places, pane.path) else listOf(relative(places, pane.scanRoot).first())
    val entries = data.entries
    val files = data.files
    // The items come in one after the other each time the folder, the group or the way of showing them changes.
    val feather = Triple(pane.path, Triple(pane.category, pane.doc, pane.special), tiles)
    var menuFor by remember(feather) { mutableStateOf<String?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    fun toggle(path: String) {
        pane.selection = if (path in pane.selection) pane.selection - path else pane.selection + path
        pane.anchor = path
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    fun click(file: File) {
        events.activate()
        val from = pane.anchor?.let { a -> files.indexOfFirst { it.absolutePath == a } } ?: -1
        val to = files.indexOf(file)
        // Shift and click: everything from the last one touched to here; Ctrl and click: this one too.
        if (!picking && com.metrowin.launcher.ui.tablet.TabletKeys.shift && from >= 0 && to >= 0) {
            pane.selection = pane.selection + files.subList(minOf(from, to), maxOf(from, to) + 1).map { it.absolutePath }
            return
        }
        if (!picking && com.metrowin.launcher.ui.tablet.TabletKeys.ctrl) return toggle(file.absolutePath)
        pane.anchor = file.absolutePath
        when {
            pane.selection.isNotEmpty() -> toggle(file.absolutePath)
            file.isDirectory -> events.go(file)
            else -> events.open(file)
        }
    }
    // Held and moved: the file (with the others picked) is carried to the other panel, or to another app.
    fun carry(file: File): Dragged? {
        if (picking) return null
        val all = (files.filter { it.absolutePath in pane.selection } + file).distinct()
        val plain = all.filter { it.isFile }
        val addresses = plain.mapNotNull { runCatching { FilesSupport.uri(context, it) }.getOrNull() }
        return if (addresses.isEmpty()) Dragged.text(all.joinToString("\n") { it.name }, FileDrag(all)) else Dragged.uris("application/octet-stream", addresses, FileDrag(all))
    }
    fun longClick(file: File) {
        if (picking) return
        events.activate()
        // With nothing picked the long touch opens the menu; with something picked it picks up to here.
        if (pane.selection.isEmpty()) { menuFor = file.absolutePath; haptics.performHapticFeedback(HapticFeedbackType.LongPress); return }
        val from = pane.anchor?.let { a -> files.indexOfFirst { it.absolutePath == a } } ?: -1
        val to = files.indexOf(file)
        if (range && from >= 0 && to >= 0 && file.absolutePath !in pane.selection) {
            pane.selection = pane.selection + files.subList(minOf(from, to), maxOf(from, to) + 1).map { it.absolutePath }
            pane.anchor = file.absolutePath
        } else toggle(file.absolutePath)
    }

    // A turn of the page on the way into a folder, the other way round on the way back.
    val reduce = LocalReduceMotion.current
    val turn = remember { Animatable(0f) }
    var depth by remember { mutableIntStateOf(crumbs.size) }
    LaunchedEffect(pane.path) {
        val now = relative(places, pane.path).size
        val from = if (now > depth) 50f else if (now < depth) -50f else 0f
        depth = now
        if (!reduce && from != 0f) { turn.snapTo(from); turn.animateTo(0f, metroTween(220)) }
    }

    Column(Modifier.fillMaxSize().testTag("fm:pane:$index").padding(horizontal = 24.dp)) {
        val crumbState = androidx.compose.foundation.lazy.rememberLazyListState()
        val crumbCount = crumbs.size + if (away) 1 else 0
        // The end of a long path is the part that matters: the row of names is scrolled to it.
        LaunchedEffect(crumbCount, pane.path) { crumbState.scrollToItem((crumbCount - 1).coerceAtLeast(0)) }
        Box {
            LazyRow(state = crumbState, modifier = Modifier.testTag("fm:crumbs:$index")) {
                items(crumbCount) { i ->
                    val last = i == crumbCount - 1
                    val label = if (i < crumbs.size) crumbs[i].first else stringResource(if (special != null) specialName(special) else categoryName(category!!))
                    Row(
                        Modifier.defaultMinSize(minHeight = 48.dp).semantics { role = Role.Button }.metroPress(onClick = {
                            events.activate()
                            if (i >= crumbs.size) Unit else if (i == 0 && crumbCount == 1) events.home() else events.go(crumbs[i].second)
                        }).padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (i > 0) MetroText("›", size = 18.sp, color = colors.subtle, modifier = Modifier.padding(end = 6.dp))
                        MetroText(
                            label, size = if (last && classic) 20.sp else 17.sp, weight = if (last && !classic) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (last) accent else colors.subtle, maxLines = 1, minScale = 1f,
                        )
                    }
                }
            }
            // The start of a long path fades out, to say there is more that way.
            if (crumbState.canScrollBackward) Box(Modifier.width(28.dp).height(48.dp).background(Brush.horizontalGradient(listOf(colors.background, colors.background.copy(alpha = 0f)))))
        }
        if (!data.loading && !away && entries.isNotEmpty()) {
            val dirs = entries.count { it.isDir }
            MetroText(
                pluralStringResource(R.plurals.fmp_folders_count, dirs, dirs) + "  ·  " + pluralStringResource(R.plurals.fmp_files_count, entries.size - dirs, entries.size - dirs) +
                    "  ·  " + StorageInfo.format(entries.sumOf { it.size }, Locale.getDefault()),
                size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp).testTag("fm:summary:$index"),
            )
        }
        if (category == Category.Documents) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                items(listOf<DocKind?>(null) + DocKind.entries) { kind ->
                    PageChip(stringResource(docName(kind)), pane.doc == kind, "fm:doc:${kind?.name ?: "all"}") { events.activate(); pane.doc = kind }
                }
            }
        }
        if (pane.searching) SearchHeader(pane, index, contentSearch, history, data, events)
        when {
            data.loading && away -> {
                MetroProgressBar(Modifier.padding(vertical = 6.dp))
                PageNote(stringResource(R.string.fm_cat_scanning), Modifier.testTag("fm:scanning:$index"))
            }
            data.loading -> { MetroProgressBar(Modifier.padding(vertical = 6.dp)); Placeholders() }
            entries.isEmpty() && !data.scanning -> EmptyNote(
                stringResource(
                    if (away) R.string.fm_cat_none else if (FileViews.isOtherAppsData(pane.path)) R.string.fmp_other_apps
                    else if (!pane.path.canRead()) R.string.fm_unreadable else R.string.fm_folder_empty,
                ),
                "fm:empty:$index",
                if (!away && !picking && !pane.searching && pane.path.canWrite()) stringResource(R.string.fm_new_folder) else null,
            ) { events.activate(); events.newFolder() }
            away && data.scanning -> {
                MetroProgressBar(Modifier.padding(vertical = 4.dp))
                PageNote(stringResource(R.string.fm_cat_scanning), Modifier.testTag("fm:scanning:$index"))
            }
            category != null && entries.size >= SCAN_LIMIT -> PageNote(pluralStringResource(R.plurals.fm_cat_limit, SCAN_LIMIT, SCAN_LIMIT))
        }
        val key = pane.scrollKey
        val saved = pane.scroll[key] ?: (0 to 0)
        val turning = Modifier.graphicsLayer { rotationY = turn.value; alpha = 1f - kotlin.math.abs(turn.value) / 90f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
        val refresh = if (pane.selection.isEmpty()) Modifier.pullToRefresh({ events.refresh() }) else Modifier
        if (data.loading) return@Column
        fun menuOf(file: File): @Composable () -> Unit = { if (menuFor == file.absolutePath) ContextMenu(events.menu(file)) { menuFor = null } }
        if (tiles) {
            val grid = remember(key) { LazyGridState(saved.first, saved.second) }
            DisposableEffect(key) { onDispose { pane.scroll[key] = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset } }
            LazyVerticalGrid(
                GridCells.Adaptive(tileSide.dp),
                Modifier.fillMaxSize().then(refresh).then(turning).testTag("fm:list:$index").mouseBand(
                    { box -> grid.layoutInfo.visibleItemsInfo.filter { box.overlaps(Rect(it.offset.x.toFloat(), it.offset.y.toFloat(), (it.offset.x + it.size.width).toFloat(), (it.offset.y + it.size.height).toFloat())) }.mapNotNull { it.key as? String }.toSet() },
                ) { if (!picking) pane.selection = it },
                state = grid,
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                gridItemsIndexed(entries, key = { _, e -> e.file.absolutePath }, contentType = { _, e -> e.isDir }) { i, entry ->
                    Box {
                        FileTile(entry, entry.file.absolutePath in pane.selection, look, marks, (if (i < 18) Modifier.featherIn(i, feather, stepMs = 30) else Modifier).dragOut { menuFor = null; carry(entry.file) }, onClick = { click(entry.file) }, onLongClick = { longClick(entry.file) })
                        menuOf(entry.file)()
                    }
                }
            }
        } else {
            val now = remember(entries) { System.currentTimeMillis() }
            val grouped = !away && !pane.searching
            val runs = remember(entries, sort, grouped) { if (grouped) FileTools.groups(entries, sort, now) else listOf("" to entries) }
            var jumping by remember { mutableStateOf(false) }
            val listState = remember(key) { LazyListState(saved.first, saved.second) }
            DisposableEffect(key) { onDispose { pane.scroll[key] = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset } }
            val scope = rememberCoroutineScope()
            // Where each letter first starts in the list, for the grid of letters.
            val startOf = remember(runs) {
                val starts = com.metrowin.launcher.ui.components.sectionStarts(runs.map { it.second.size })
                LinkedHashMap<String, Int>().also { m -> runs.forEachIndexed { r, run -> m.putIfAbsent(run.first, starts[r]) } }
            }
            val current by rememberUpdatedState(entries)
            // A finger dragged down the tiles on the left while picking picks each row it passes.
            val sweep = if (pane.selection.isEmpty()) Modifier else Modifier.pointerInput(key) {
                var last: Any? = null
                detectDragGestures(onDragStart = { last = null }) { change, _ ->
                    if (change.position.x > 56.dp.toPx()) return@detectDragGestures
                    change.consume()
                    val info = listState.layoutInfo
                    val hit = info.visibleItemsInfo.firstOrNull { change.position.y.toInt() in it.offset..(it.offset + it.size) } ?: return@detectDragGestures
                    if (hit.key == last) return@detectDragGestures
                    last = hit.key
                    current.firstOrNull { it.file.absolutePath == hit.key }?.let { toggle(it.file.absolutePath) }
                }
            }
            val band = Modifier.mouseBand({ box ->
                val paths = entries.mapTo(HashSet()) { it.file.absolutePath }
                listState.layoutInfo.visibleItemsInfo.filter { box.top < it.offset + it.size && box.bottom > it.offset }.mapNotNull { it.key as? String }.filter { it in paths }.toSet()
            }) { if (!picking) pane.selection = it }
            Box(Modifier.fillMaxSize().then(turning).then(band)) {
                LazyColumn(Modifier.fillMaxSize().then(refresh).then(sweep).scrollIndicator(listState).testTag("fm:list:$index"), state = listState) {
                    var base = 0
                    runs.forEachIndexed { r, (heading, group) ->
                        if (grouped && !(sort == SortKey.Opened)) sectionHeader("h$r", onClick = { if (sort == SortKey.Name) jumping = true }) {
                            MetroText(groupTitle(heading, sort), size = 24.sp, color = accent, maxLines = 1, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp))
                        }
                        val first = base
                        itemsIndexed(group, key = { _, e -> e.file.absolutePath }, contentType = { _, _ -> "file" }) { n, entry ->
                            val i = first + n
                            Box {
                                FileRow(
                                    entry, entry.file.absolutePath in pane.selection, pane.selection.isNotEmpty(), look, marks, now,
                                    where = (pane.query.isNotBlank() && pane.deep) || away,
                                    modifier = (if (i < 14) Modifier.featherIn(i, feather) else Modifier).dragOut { menuFor = null; carry(entry.file) },
                                    onPick = if (picking) null else ({ events.activate(); toggle(entry.file.absolutePath) }),
                                    actions = if (picking) emptyList() else listOf(entry),
                                    menu = { events.menu(entry.file) },
                                    onClick = { click(entry.file) }, onLongClick = { longClick(entry.file) },
                                )
                                menuOf(entry.file)()
                            }
                        }
                        base += group.size
                    }
                }
                FastScroller(listState, entries.size + runs.size, { i -> entries.getOrNull((i - runs.size / 2).coerceIn(0, (entries.size - 1).coerceAtLeast(0)))?.name?.take(1)?.uppercase().orEmpty() }, Modifier.align(Alignment.CenterEnd))
                if (jumping) {
                    JumpList(
                        keys = ('A'..'Z').map { it.toString() } + startOf.keys.filter { it.singleOrNull()?.let { c -> c !in 'A'..'Z' } == true },
                        available = startOf.keys,
                        onPick = { picked -> jumping = false; startOf[picked]?.let { start -> scope.launch { listState.scrollToItem(start) } } },
                        onDismiss = { jumping = false },
                        showRecent = false,
                        modifier = Modifier.testTag("fm:jump:$index"),
                    )
                }
            }
        }
    }
}

/** The field of the search, what narrows it, what was looked for before and how far it is. */
@Composable
private fun SearchHeader(pane: PaneState, index: Int, contentSearch: Boolean, history: List<String>, data: PaneData, events: PaneEvents) {
    val colors = LocalMetroColors.current
    MetroTextField(pane.query, { pane.query = it.take(60) }, stringResource(R.string.fm_search_hint), Modifier.testTag("fm:search:$index"), onSearch = { events.searched(pane.query) })
    if (pane.query.isBlank() && history.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        items(history) { old -> PageChip(old, false, "fm:history") { pane.query = old } }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        items(listOf(Category.Photos, Category.Videos, Category.Audio, Category.Documents, Category.Apk)) { c ->
            PageChip(stringResource(categoryName(c)), pane.filter.category == c, "fm:filter:${c.name}") { pane.filter = pane.filter.copy(category = c.takeIf { pane.filter.category != c }) }
        }
        items(listOf(1L, 100L)) { mb ->
            PageChip("> $mb MB", pane.filter.minBytes == mb shl 20, "fm:filter:size:$mb") { pane.filter = pane.filter.copy(minBytes = if (pane.filter.minBytes == mb shl 20) 0L else mb shl 20) }
        }
        items(listOf(1 to R.string.fmp_today, 7 to R.string.fmp_week, 30 to R.string.fmp_month)) { (days, label) ->
            PageChip(stringResource(label), pane.filter.days == days, "fm:filter:days:$days") { pane.filter = pane.filter.copy(days = if (pane.filter.days == days) 0 else days) }
        }
    }
    CheckRow(stringResource(R.string.fm_search_deep), pane.deep, "fm:search:deep:$index") { pane.deep = !pane.deep }
    if (pane.deep) CheckRow(stringResource(R.string.fmp_all_storages), pane.everywhere, "fm:search:all:$index") { pane.everywhere = !pane.everywhere }
    if (contentSearch) CheckRow(stringResource(R.string.fmx_search_content), pane.content, "fm:search:content:$index") { pane.content = !pane.content }
    if (pane.query.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
        MetroText(pluralStringResource(R.plurals.fmp_found, data.entries.size, data.entries.size), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.weight(1f))
        @Composable fun link(label: Int, onClick: () -> Unit) = MetroText(
            stringResource(label), size = 15.sp, color = LocalAccent.current,
            modifier = Modifier.semantics { role = Role.Button }.metroPress(onClick = onClick).defaultMinSize(minHeight = 48.dp).padding(horizontal = 8.dp, vertical = 12.dp),
        )
        if (data.scanning) link(R.string.fmp_stop) { events.stopSearch() }
        link(R.string.fmp_save_search) { events.saveSearch(pane.query) }
    }
}

fun specialName(s: Special): Int = when (s) {
    Special.Recent -> R.string.fmx_recent; Special.Large -> R.string.fmx_largest; Special.Duplicates -> R.string.fmx_duplicates
    Special.Downloads -> R.string.fm_downloads; Special.Screenshots -> R.string.fmp_screenshots; Special.Tagged -> R.string.fmx_tag
}

/** A line of the list: a tile with the colour of the kind of file (or its small picture), the name, and the size, the date and the folder. */
@Composable
private fun FileRow(
    entry: Entry, chosen: Boolean, selecting: Boolean, look: RowLook, marks: Marks, now: Long, where: Boolean,
    modifier: Modifier, onPick: (() -> Unit)?, actions: List<Entry>, menu: () -> List<MenuAction>, onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val classic = LocalStyle.current.isClassic
    val file = entry.file
    val dir = entry.isDir
    val path = file.absolutePath
    val tint = if (dir || !look.colors) accent else categoryColor(entry.category, accent)
    val ink = if (dir || !look.colors) onAccent() else onTint(tint)
    val side = if (look.details) 32.dp else 44.dp
    val pictured = look.thumbs && !look.details && !dir &&
        (FilesThumbs.isPicture(file) || FilesThumbs.isApk(file) || FilesThumbs.isAudio(file) || look.rich && FilesThumbs.isVideo(file))
    val thumb = if (pictured) FilesThumbs.load(file, look.rich) else null
    val recent = look.recentMark && !dir && now - entry.modified in 0..86_400_000L
    val date = rememberWhen(entry.modified)
    val line = remember(entry, date, where) {
        (if (dir) "" else StorageInfo.format(entry.size, Locale.getDefault()) + "  ·  ") + date + (if (where) "  ·  " + (file.parentFile?.name ?: "") else "")
    }
    val count by produceState<Int?>(null, file.path, entry.modified) { if (dir) value = withContext(Dispatchers.IO) { file.list()?.size } }
    SelectableRow(
        selecting = selecting, checked = chosen, onClick = onClick, onLongClick = onLongClick,
        modifier = Modifier.testTag("fm:row").then(modifier).alpha(if (path in marks.cut) 0.4f else if (entry.hidden) 0.5f else 1f)
            .semantics { if (actions.isNotEmpty()) customActions = menu().take(8).map { a -> CustomAccessibilityAction(a.label) { a.run(); true } } }
            .padding(vertical = if (look.details) 1.dp else 6.dp, horizontal = 4.dp),
    ) {
        // The tiles are in the accent colour, as the icons of the app list of the launcher are; with colours on, in the colour of the kind.
        // A touch on the tile starts picking, as the box at the left of a list of Windows Phone does.
        Box(Modifier.size(side).background(tint).then(if (onPick != null) Modifier.metroPress(onClick = onPick) else Modifier), contentAlignment = Alignment.Center) {
            when {
                chosen && !classic -> FilesGlyph(FilesIcon.Check, side * 0.55f, color = ink)
                thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                dir -> folderSign(file)?.let { FilesGlyph(it, side * 0.55f, color = ink) } ?: GlyphIcon(Glyph.Folder, side * 0.64f, color = ink)
                else -> kindSign(entry)?.let { FilesGlyph(it, side * 0.55f, color = ink) } ?: Sheet(entry.extension, ink)
            }
            if (thumb != null && FilesThumbs.isVideo(file)) Duration(file, Modifier.align(Alignment.BottomStart))
            if (dir && !look.details) count?.takeIf { it > 0 }?.let { MetroText(if (it > 99) "99+" else it.toString(), size = 10.sp, color = ink, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp)) }
            if (path == marks.locked) FilesGlyph(FilesIcon.Lock, 14.dp, Modifier.align(Alignment.TopStart).padding(2.dp), ink)
            if (entry.link) FilesGlyph(FilesIcon.Link, 14.dp, Modifier.align(Alignment.BottomStart).padding(2.dp), ink)
            if (dir && file in marks.bookmarks) FilesGlyph(FilesIcon.Star, 12.dp, Modifier.align(Alignment.TopEnd).padding(2.dp), ink)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (recent) Box(Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(accent))
                // The end of a long name is cut before the extension, which is written apart and fainter.
                val extension = if (dir || file.extension.isEmpty() || file.extension.length > 8 || entry.name.startsWith(".")) "" else "." + file.extension
                val size = if (look.largeText) 24.sp else if (look.details) 16.sp else 19.sp
                MetroText(entry.name.removeSuffix(extension), size = size, maxLines = if (look.details || extension.isNotEmpty()) 1 else 2, minScale = 1f, modifier = Modifier.weight(1f, fill = false))
                if (extension.isNotEmpty()) MetroText(extension, size = size, weight = FontWeight.Light, color = colors.subtle, maxLines = 1, minScale = 1f)
            }
            if (!look.details) MetroText(line, size = if (look.largeText) 16.sp else 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        }
        if (look.details && !dir) MetroText(remember(entry.size) { StorageInfo.format(entry.size, Locale.getDefault()) }, size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        val tag = marks.tags[path]
        if (tag != null && tag in 1..TAG_COLORS.size) Box(Modifier.padding(start = 8.dp).size(width = 8.dp, height = side - 8.dp).background(TAG_COLORS[tag - 1]))
    }
}

/** A folder tile with pictures in it shows them one after the other, as a live tile; still with reduced motion. */
@Composable
private fun LiveFolder(dir: File, stamp: Long) {
    val pictures by produceState(emptyList<File>(), dir.path, stamp) {
        value = withContext(Dispatchers.IO) { dir.listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") && FilesThumbs.isPicture(it) }.sortedByDescending { it.lastModified() }.take(4) }
    }
    var at by remember(pictures) { mutableIntStateOf(0) }
    val reduce = LocalReduceMotion.current
    LaunchedEffect(pictures, reduce) { while (!reduce && pictures.size > 1) { delay(4000L + dir.name.hashCode().mod(2000)); at = (at + 1) % pictures.size } }
    pictures.getOrNull(at)?.let { picture ->
        androidx.compose.animation.Crossfade(picture, animationSpec = metroTween(600), label = "fm:folder") { p ->
            FilesThumbs.load(p)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}

/** A tile of the tile view: a folder in the accent colour, a picture as its small copy, any other file as its sign. */
@Composable
private fun FileTile(entry: Entry, chosen: Boolean, look: RowLook, marks: Marks, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val classic = LocalStyle.current.isClassic
    val file = entry.file
    val dir = entry.isDir
    val path = file.absolutePath
    val thumb = if (!dir && (FilesThumbs.isPicture(file) || FilesThumbs.isApk(file) || FilesThumbs.isAudio(file) || look.rich && FilesThumbs.isVideo(file))) FilesThumbs.load(file, look.rich) else null
    val tint = if (dir) accent else if (look.colors && kindSign(entry) != null) categoryColor(entry.category, accent) else colors.surface
    val ink = if (dir) onAccent() else if (tint == colors.surface) colors.foreground else onTint(tint)
    Box(
        modifier.fillMaxWidth().aspectRatio(1f).testTag("fm:row").alpha(if (path in marks.cut) 0.4f else if (entry.hidden) 0.5f else 1f)
            .semantics { contentDescription = file.name; role = Role.Button; selected = chosen }
            .metroPress(onClick = onClick, onLongClick = onLongClick)
            .background(tint).clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        when {
            thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            dir -> {
                folderSign(file)?.let { FilesGlyph(it, 44.dp, color = ink) } ?: GlyphIcon(Glyph.Folder, 44.dp, color = ink)
                LiveFolder(file, entry.modified)
            }
            else -> kindSign(entry)?.let { FilesGlyph(it, 40.dp, color = ink) } ?: Sheet(entry.extension, ink)
        }
        if (thumb != null && FilesThumbs.isVideo(file)) Duration(file, Modifier.align(Alignment.TopStart).padding(4.dp))
        // Classic: the band of the name is in the accent, as under a tile of Start.
        val band = if (thumb == null && !dir) Color.Transparent else if (classic) accent else Color.Black.copy(alpha = 0.55f)
        MetroText(
            FileTools.middle(file.name, 28), size = 12.sp, weight = FontWeight.Normal, maxLines = 2, minScale = 1f,
            color = if (band == Color.Transparent) ink else if (classic) onAccent() else Color.White,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(band).padding(6.dp),
        )
        val tag = marks.tags[path]
        if (tag != null && tag in 1..TAG_COLORS.size) Box(Modifier.align(Alignment.TopEnd).size(14.dp).background(TAG_COLORS[tag - 1]))
        if (path == marks.locked) FilesGlyph(FilesIcon.Lock, 18.dp, Modifier.align(Alignment.TopStart).padding(4.dp), ink)
        if (dir && file in marks.bookmarks) FilesGlyph(FilesIcon.Star, 16.dp, Modifier.align(Alignment.TopEnd).padding(4.dp), ink)
        if (chosen) Box(Modifier.fillMaxSize().background(accent.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { FilesGlyph(FilesIcon.Check, 36.dp, color = onAccent()) }
    }
}
