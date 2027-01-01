package com.metrowin.launcher.files

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.tablet.Dropped
import com.metrowin.launcher.ui.tablet.dropTarget
import com.metrowin.launcher.ui.components.PivotPager
import com.metrowin.launcher.ui.anim.turnToPage
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.apps.JumpList
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.AppTitleLine
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.SelectableRow
import com.metrowin.launcher.ui.components.isWide
import com.metrowin.launcher.ui.components.scrollIndicator
import com.metrowin.launcher.ui.components.sectionHeader
import com.metrowin.launcher.ui.components.sectionStarts
import com.metrowin.launcher.ui.components.windowClass
import com.metrowin.launcher.ui.kids.CheckSquare
import com.metrowin.launcher.ui.mini.MiniActivity
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.onAccent
import java.io.File
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What waits to be pasted. */
data class Clip(val files: List<File>, val move: Boolean)

/** Files of the launcher being dragged: they can be copied or moved, not only copied. */
class FileDrag(val files: List<File>)

/** Views that list files by what they are, wherever they are on the storage, instead of a folder. */
enum class Special { Recent, Large, Duplicates, Downloads, Screenshots, Tagged }

/** What the last work did, as the screen offers to take it back. */
class UndoOffer(val message: String, val count: Int, val run: (Progress) -> Unit)

/** The keys of a hardware keyboard the file manager answers; the activity hands them over. */
object FilesKeys {
    var handler: ((android.view.KeyEvent) -> Boolean)? = null
}

/** One of the two panels: where it is, what is picked in it and what is searched. */
class PaneState(start: File) {
    var path by mutableStateOf(start)
    var selection by mutableStateOf(emptySet<String>())
    var query by mutableStateOf("")
    var deep by mutableStateOf(false)
    /** Search inside text files too (when the option is on). */
    var content by mutableStateOf(false)
    /** A deep search on every storage, not only under the folder. */
    var everywhere by mutableStateOf(false)
    var filter by mutableStateOf(Filter())
    var searching by mutableStateOf(false)
    /** Turned up to end the search that is walking the storage, keeping what it found. */
    var stop by mutableIntStateOf(0)
    /** The group of files shown instead of the folder, and the kind of document within it; null when the folder is shown. */
    var category by mutableStateOf<Category?>(null)
    var doc by mutableStateOf<DocKind?>(null)
    /** The view (recent, biggest, duplicates…) shown instead of the folder; null when the folder or a group is shown. */
    var special by mutableStateOf<Special?>(null)
    var tagColor by mutableIntStateOf(0)
    /** Where the groups are looked for: the storage the panel was in when the group was chosen. */
    var scanRoot by mutableStateOf(start)
    /** The last file touched, where a range of the selection starts. */
    var anchor by mutableStateOf<String?>(null)
    /** Where each list was scrolled to, and the last reading of the last folders: going back is at once and at the same place. */
    val scroll = HashMap<String, Pair<Int, Int>>()
    val cache = object : LinkedHashMap<String, List<Entry>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Entry>>?) = size > 12
    }
    val scrollKey: String get() = "${path.path}|$category|$special|$doc"
}

/** What a panel shows: its folder, or what a search found in it, or the files of a group; [loading] until the first of them is there. */
internal class PaneData(val entries: List<Entry>, val loading: Boolean, val scanning: Boolean) {
    val files: List<File> by lazy { entries.map { it.file } }
}

/** The hits are at most this many in a group, so a big storage does not fill the memory. */
internal const val SCAN_LIMIT = 500
private const val RECENT_DAYS = 14

private class Scanned(val list: List<Entry>, val done: Boolean)

/** Turns up [changed] when the folder [dir] changes on the storage, so the list is read again. */
@Composable
private fun watchFolder(dir: File, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    DisposableEffect(dir.path) {
        var pending: kotlinx.coroutines.Job? = null
        val mask = android.os.FileObserver.CREATE or android.os.FileObserver.DELETE or android.os.FileObserver.MOVED_FROM or android.os.FileObserver.MOVED_TO or android.os.FileObserver.CLOSE_WRITE
        @Suppress("DEPRECATION")
        val observer = object : android.os.FileObserver(dir.path, mask) {
            override fun onEvent(event: Int, path: String?) {
                // A copy makes many events: one reading after they settle.
                pending?.cancel()
                pending = scope.launch { delay(600); changed() }
            }
        }
        runCatching { observer.startWatching() }
        onDispose { runCatching { observer.stopWatching() }; pending?.cancel() }
    }
}

@Composable
private fun paneData(pane: PaneState, sort: Sort, hidden: Boolean, version: Int, resumed: Int, opened: Map<String, Long>, tags: Map<String, Int>, roots: List<File>, keepOut: (File) -> Boolean): PaneData {
    var changes by remember { mutableIntStateOf(0) }
    watchFolder(pane.path) { changes++ }
    // The list is read away from the screen, again when the folder, the order or the version changes; meanwhile the last reading is shown.
    val list = androidx.compose.runtime.key(pane.path) {
        val read by produceState<List<Entry>?>(pane.cache[pane.path.path], sort, hidden, version, resumed, changes, if (sort.key == SortKey.Opened) opened else null) {
            value = withContext(Dispatchers.IO) { FileOps.list(pane.path, hidden, sort, opened) }?.also { pane.cache[pane.path.path] = it }
        }
        read
    }
    var walking by remember { mutableStateOf(false) }
    // A deep search waits a moment after the last key and stops when the next comes; what it finds is shown as it goes.
    val found by produceState<List<Entry>?>(null, pane.query, pane.deep, pane.content, pane.everywhere, pane.filter, pane.path, hidden, version, if (pane.deep || pane.content) null else list) {
        val now = System.currentTimeMillis()
        walking = false
        if (pane.query.isBlank() && !(pane.searching && pane.filter.active)) { value = null; return@produceState }
        if (!pane.deep && !pane.content) { value = list?.filter { it.name.contains(pane.query.trim(), true) && pane.filter.keeps(it, now) }; return@produceState }
        val stopped = pane.stop
        delay(300)
        walking = true
        val starts = if (pane.everywhere) roots else listOf(pane.path)
        val hits = ArrayList<Entry>()
        withContext(Dispatchers.IO) {
            var last = 0L
            for (root in starts) {
                if (hits.size >= SCAN_LIMIT) break
                // A filter alone (no name) takes every file it keeps.
                FileOps.search(root, pane.query, hidden, limit = Int.MAX_VALUE, content = pane.content, active = { isActive && pane.stop == stopped && hits.size < SCAN_LIMIT }) { file ->
                    FileOps.entry(file).takeIf { pane.filter.keeps(it, now) }?.let { hits += it }
                    if (System.currentTimeMillis() - last > 300) { last = System.currentTimeMillis(); value = hits.toList() }
                }
            }
        }
        value = hits.toList()
        walking = false
    }
    // A group is looked for in the background, the hits shown as they come; changing the group or leaving it cancels the walk.
    val scan by produceState<Scanned?>(null, pane.category, pane.doc, pane.special, pane.tagColor, pane.scanRoot, hidden, version, if (pane.special != null) null else sort) {
        value = null
        val category = pane.category
        val special = pane.special
        if (category == null && special == null) return@produceState
        val cmp = FileOps.comparator(sort)
        val active = { isActive }
        val result = withContext(Dispatchers.IO) {
            fun walkFor(root: File, keep: (File) -> Boolean): List<Entry> {
                val hits = ArrayList<Entry>()
                FileViews.walk(root, hidden, active, stop = { hits.size >= SCAN_LIMIT }) { if (keep(it)) hits += FileOps.entry(it) }
                return hits.sortedByDescending { it.modified }
            }
            when (special) {
                Special.Recent -> FileViews.recent(pane.scanRoot, hidden, System.currentTimeMillis() - RECENT_DAYS * 86_400_000L, SCAN_LIMIT, active)
                Special.Large -> FileViews.largest(pane.scanRoot, hidden, 200, active)
                Special.Duplicates -> FileViews.duplicates(pane.scanRoot, hidden, active = active)
                Special.Downloads -> walkFor(File(pane.scanRoot, "Download")) { true }
                Special.Screenshots -> walkFor(pane.scanRoot) { FileTools.isScreenshot(it) }
                Special.Tagged -> tags.filterValues { it == pane.tagColor }.keys.map(::File).filter { it.exists() }.map { FileOps.entry(it) }.sortedWith(cmp)
                null -> FileKinds.scan(
                    pane.scanRoot, category!!, pane.doc, hidden, SCAN_LIMIT, active, comparator = cmp,
                    onPartial = { part -> value = Scanned(part.sortedWith(cmp).take(SCAN_LIMIT), false) },
                )
            }
        }
        value = Scanned(result, true)
    }
    val grouped = pane.category != null || pane.special != null
    val entries = when {
        grouped -> scan?.list.orEmpty()
        else -> found ?: list.orEmpty()
    }.filterNot { keepOut(it.file) }
    return PaneData(entries, if (grouped) scan == null else list == null, if (grouped) scan?.done != true else walking)
}

/** The file manager; with [pick] it is the file picker of other apps: a touch on a file gives it to [pick], and nothing can be changed. With [save] it asks for a folder to put something in. */
@Composable
fun FilesScreen(pick: ((File) -> Unit)? = null, start: File? = null, save: ((File) -> Unit)? = null) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(FilesSupport.hasAccess(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) allowed = FilesSupport.hasAccess(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { allowed = FilesSupport.hasAccess(context) }
    if (!allowed) {
        MiniFrame {
            MetroText(stringResource(R.string.stock_files), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
            Column(Modifier.padding(horizontal = 24.dp)) {
                GlyphIcon(Glyph.Folder, 64.dp, Modifier.padding(bottom = 12.dp), LocalMetroColors.current.subtle)
                PageNote(stringResource(R.string.fm_need_access))
                listOf(R.string.fmp_step1, R.string.fmp_step2, R.string.fmp_step3).forEachIndexed { i, step ->
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(32.dp).background(LocalAccent.current), contentAlignment = Alignment.Center) { MetroText("${i + 1}", size = 16.sp, color = onAccent()) }
                        MetroText(stringResource(step), size = 15.sp, weight = FontWeight.Normal, maxLines = 3, minScale = 1f, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                MetroButton(stringResource(R.string.page_allow), Modifier.padding(top = 14.dp).testTag("fm:allow")) {
                    if (android.os.Build.VERSION.SDK_INT >= 30) FilesSupport.openAccessSettings(context) else permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
        }
        return
    }
    Manager(pick, start, save)
}

internal fun relative(places: List<Place>, dir: File): List<Pair<String, File>> {
    val root = places.filter { it.kind == Place.Kind.Storage && FileOps.isInside(dir, it.file) }.maxByOrNull { it.file.absolutePath.length }
    val base = root?.file ?: File("/")
    val parts = ArrayList<Pair<String, File>>()
    parts += (root?.name ?: "/") to base
    var current = base
    dir.absolutePath.removePrefix(base.absolutePath).split('/').filter { it.isNotEmpty() }.forEach { part ->
        current = File(current, part)
        parts += part to current
    }
    return parts
}

private fun <T : Any> Context.find(type: Class<T>): T? = generateSequence(this) { (it as? android.content.ContextWrapper)?.baseContext }.firstOrNull { type.isInstance(it) }?.let(type::cast)

@Composable
private fun Manager(pick: ((File) -> Unit)?, startAt: File?, save: ((File) -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val prefs = remember { FilesPrefs(context) }
    var storages by remember { mutableStateOf(FilesSupport.storages(context)) }
    val places = remember(storages) { storages + FilesSupport.standardFolders(context) }
    var bookmarks by remember { mutableStateOf(prefs.bookmarks) }
    var lockedFolder by remember { mutableStateOf(prefs.lockedFolder) }
    // Open with the lock of the phone proved, until the app leaves the screen; a pane never starts inside the guarded folder.
    var unlocked by remember { mutableStateOf(false) }
    FilesLock.folder = lockedFolder
    FilesLock.open = unlocked
    fun paneSaver() = listSaver<PaneState, Any>(
        save = { listOf(it.path.path, it.query, it.searching, ArrayList(it.selection.take(500))) },
        restore = { v ->
            val dir = File(v[0] as String).takeIf { it.isDirectory && !FilesLock.guards(prefs.lockedFolder, it) } ?: storages.first().file
            @Suppress("UNCHECKED_CAST")
            PaneState(dir).apply { query = v[1] as String; searching = v[2] as Boolean; selection = (v[3] as List<String>).toSet() }
        },
    )
    fun first(i: Int, fallback: File) = PaneState(prefs.lastPath(i)?.takeUnless { FilesLock.guards(prefs.lockedFolder, it) } ?: fallback)
    val left = rememberSaveable(saver = paneSaver()) { first(0, storages.first().file) }
    val right = rememberSaveable(saver = paneSaver()) { first(1, FilesSupport.standardFolders(context).firstOrNull()?.file ?: storages.first().file) }
    var active by rememberSaveable { mutableIntStateOf(0) }
    var clip by rememberSaveable(stateSaver = listSaver<Clip?, Any>(
        save = { c -> if (c == null) emptyList() else listOf(c.move, ArrayList(c.files.take(500).map { it.path })) },
        restore = { v -> @Suppress("UNCHECKED_CAST") Clip((v[1] as List<String>).map(::File), v[0] as Boolean) },
    )) { mutableStateOf<Clip?>(null) }
    var sort by remember { mutableStateOf(prefs.sort) }
    var hidden by remember { mutableStateOf(prefs.showHidden) }
    var tiles by remember { mutableStateOf(prefs.tiles) }
    var details by remember { mutableStateOf(prefs.details) }
    var tileSide by remember { mutableIntStateOf(prefs.tileSide) }
    var opened by remember { mutableStateOf(prefs.opened) }
    var folderSorts by remember { mutableStateOf(prefs.folderSorts) }
    var tags by remember { mutableStateOf(prefs.tags) }
    var history by remember { mutableStateOf(prefs.searches) }
    val opts = remember { mutableStateMapOf<Opt, Boolean>().also { m -> Opt.entries.forEach { m[it] = prefs.flag(it) } } }
    fun on(o: Opt) = opts[o] ?: o.default
    var version by remember { mutableIntStateOf(0) }
    // Back to the app: only the folder list is read again, a category or a search keeps what it found.
    var resumed by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<FilesDialog?>(null) }
    var undo by remember { mutableStateOf<UndoOffer?>(null) }
    val trash = remember { FilesSupport.trash(context) }
    // The old things of the trash go away from the screen, not while the folder is being drawn.
    LaunchedEffect(trash) { withContext(Dispatchers.IO) { runCatching { trash.purgeOld(prefs.trashDays) } } }
    val pager = rememberPagerState { 2 }
    fun pane(i: Int) = if (i == 0) left else right
    val current = pane(active)
    val other = pane(1 - active)
    val job = FilesJobs.current
    val finished = FilesJobs.result

    fun toast(text: String) = MetroToast.show(context, text)
    fun toast(id: Int) = toast(context.getString(id))

    /** The order a panel lists by: the one of its folder when each folder has its own, else the common one. */
    fun sortFor(p: PaneState): Sort = (if (on(Opt.SortPerFolder)) folderSorts[p.path.absolutePath] ?: sort else sort).copy(natural = on(Opt.Natural))

    fun removable(file: File) = storages.any { it.removable && FileOps.isInside(file, it.file) }
    fun volumeOf(file: File) = storages.filter { FileOps.isInside(file, it.file) }.maxByOrNull { it.file.path.length }?.file

    /** Runs [run] on [files], asking for the lock of the phone first when one of them is in the guarded folder or holds it. */
    fun gate(files: List<File>, run: () -> Unit) {
        val locked = lockedFolder
        val mini = context.find(MiniActivity::class.java)
        if (unlocked || locked == null || mini == null || files.none { FileOps.isInside(File(locked), it) || FilesLock.guards(locked, it) }) run()
        else mini.askLock { ok -> if (ok) { unlocked = true; FilesLock.open = true; run() } }
    }

    /** The guard follows the guarded folder when it, or a folder over it, is renamed or moved. */
    fun relocate(from: File, to: File) {
        val now = FilesLock.moved(lockedFolder, from, to) ?: return
        lockedFolder = now
        prefs.lockedFolder = now
        FilesLock.folder = now
    }

    /** Whether what the panel shows is its folder, so that something put "here" is seen. */
    fun inFolder(p: PaneState) = p.category == null && p.special == null && !(p.searching && (p.deep || p.content))

    /** Runs [work] away from the screen (and from the life of the screen) with a bar that shows how far it is and a button to stop it. */
    fun startJob(title: String, total: Long, kind: JobKind = JobKind.Other, conflict: Conflict? = null, byCount: Boolean = false, retry: ((List<File>) -> Unit)? = null, work: (Progress) -> Unit): Boolean {
        val started = FilesJobs.start(title, total, byCount, kind, conflict, context, retry, work)
        if (!started) toast(R.string.fmp_queued)
        return started
    }

    fun offerUndo(message: Int, count: Int, run: (Progress) -> Unit) {
        if (on(Opt.Undo) && count > 0) undo = UndoOffer(context.getString(message), count, run)
    }

    // The result of a work that ended, also one that ended while the screen was away.
    LaunchedEffect(finished?.id) {
        val r = finished ?: return@LaunchedEffect
        FilesJobs.taken(r)
        version++
        left.selection = emptySet(); right.selection = emptySet()
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        val p = r.job.progress
        when {
            p.reason == FileOps.ENCRYPTED -> toast(R.string.fm_extract_password)
            p.reason == FileOps.DAMAGED -> toast(R.string.fm_extract_bad)
            p.failed > 0 -> dialog = FilesDialog.Failures(p.failures.toList(), r.job.retry)
            !p.cancelled && p.results.isNotEmpty() && r.job.conflict != Conflict.Replace && (r.job.kind == JobKind.Copy || r.job.kind == JobKind.Move) -> {
                val results = p.results.toList()
                val move = r.job.kind == JobKind.Move
                offerUndo(if (move) R.string.fmx_moved else R.string.fmx_copied, results.size) { progress ->
                    results.forEach { (source, destination) ->
                        if (progress.cancelled) return@forEach
                        progress.current = destination.name
                        if (move) {
                            val back = source.parentFile?.let { FileOps.move(listOf(destination), it, Conflict.KeepBoth, Progress()).firstOrNull() }
                            // Put back under the name it had, when it came out of the move under another.
                            if (back != null && back.name != source.name && !source.exists()) back.renameTo(source)
                            if (back == null) progress.fail(destination.name) else relocate(destination, source)
                        } else FileOps.delete(destination, progress)
                        progress.doneBytes++
                    }
                }
            }
        }
    }
    LaunchedEffect(undo) { if (undo != null) { delay(10_000); undo = null } }

    fun undoNow(u: UndoOffer) {
        undo = null
        startJob(context.getString(R.string.fmx_undo), u.count.toLong(), byCount = true, work = u.run)
    }

    fun transfer(files: List<File>, target: File, move: Boolean, conflict: Conflict, each: Map<String, Conflict> = emptyMap()) {
        val card = removable(target)
        // A move on the same volume is a rename: nothing has to be measured.
        val rename = move && files.all { volumeOf(it) == volumeOf(target) }
        startJob(
            context.getString(if (move) R.string.fm_cut else R.string.fm_copy), if (rename) files.size.toLong() else 0L,
            if (move) JobKind.Move else JobKind.Copy, conflict, byCount = rename, retry = { failed -> transfer(failed, target, move, conflict) },
        ) { progress ->
            progress.fat = card
            if (!rename) {
                progress.totalBytes = FileOps.measure(files)
                if (target.usableSpace < progress.totalBytes) { files.forEach { progress.fail(it.name, Why.NoSpace, it) }; return@startJob }
            }
            if (move) FileOps.move(files, target, conflict, progress, each) else FileOps.copy(files, target, conflict, progress, each)
            val locked = lockedFolder
            if (move && locked != null && !File(locked).exists()) files.forEach { f ->
                relocate(f, progress.results.toList().firstOrNull { it.first == f }?.second ?: File(target, f.name))
            }
        }
    }

    fun start(files: List<File>, target: File, move: Boolean) = gate(files) {
        if (!target.canWrite()) return@gate toast(R.string.fmp_read_only)
        scope.launch {
            val taken = withContext(Dispatchers.IO) { FileOps.conflicts(files.filter { it.parentFile?.canonicalFile != target.canonicalFile }, target) }
            if (taken.isEmpty()) transfer(files, target, move, Conflict.KeepBoth)
            else dialog = FilesDialog.Conflicts(taken) { policy, each -> transfer(files, target, move, policy, each) }
        }
    }

    fun paste() {
        if (!inFolder(current)) return
        clip?.let { start(it.files, current.path, it.move); if (it.move) clip = null }
    }

    // What was let go on a panel: files of this app ask "copy or move", those of another app are copied in.
    var landed by remember { mutableStateOf<Pair<List<File>, File>?>(null) }
    fun receive(p: PaneState, dropped: Dropped) {
        if (!inFolder(p) || !p.path.canWrite()) return
        val into = p.path
        val own = (dropped.local as? FileDrag)?.files
        if (own != null) {
            if (own.any { it.parentFile != into && it != into }) landed = own.filter { it.parentFile != into && it != into } to into
        } else if (dropped.uris.isNotEmpty()) gate(listOf(into)) {
            startJob(context.getString(R.string.fm_copy), dropped.uris.size.toLong(), byCount = true) { progress ->
                dropped.uris.forEach { address ->
                    val said = context.contentResolver.query(address, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    // The name comes from another app: only a plain name, never a path.
                    val name = (said ?: address.lastPathSegment).orEmpty().substringAfterLast('/').takeUnless { it.isBlank() || it == "." || it == ".." } ?: "file"
                    val target = FileOps.uniqueFile(into, name)
                    runCatching { context.contentResolver.openInputStream(address)!!.use { from -> target.outputStream().use(from::copyTo) } }
                        .onFailure { target.delete(); progress.fail(name, Why.Other) }
                }
            }
        }
    }
    landed?.let { (files, into) ->
        DialogFrame(onCancel = { landed = null }) {
            MetroText(into.name, size = 22.sp, maxLines = 1)
            MetroButton(stringResource(R.string.fm_copy), Modifier.fillMaxWidth().testTag("fm:drop:copy")) { landed = null; start(files, into, false) }
            MetroButton(stringResource(R.string.tablet_drop_move), Modifier.fillMaxWidth().testTag("fm:drop:move")) { landed = null; start(files, into, true) }
        }
    }

    fun enter(p: PaneState, dir: File, index: Int) {
        p.path = dir
        p.selection = emptySet(); p.query = ""; p.searching = false; p.filter = Filter(); p.category = null; p.doc = null; p.special = null; p.anchor = null
        prefs.setLastPath(index, dir)
    }

    /** Asks for the lock of the phone first when [dir] is, or is inside, the guarded folder. */
    fun go(p: PaneState, dir: File, index: Int) {
        val mini = context.find(MiniActivity::class.java)
        if (unlocked || mini == null || !FilesLock.guards(lockedFolder, dir)) enter(p, dir, index)
        else mini.askLock { ok -> if (ok) { unlocked = true; enter(p, dir, index) } }
    }

    LaunchedEffect(startAt) {
        val at = startAt ?: return@LaunchedEffect
        if (at.isDirectory) go(current, at, active) else at.parentFile?.takeIf { it.isDirectory }?.let { go(current, it, active) }
    }

    // The folder shuts again when the app leaves the screen; a pane that stood in it goes up to where the folder is. Coming back reads the folders again.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var counted = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && !counted) { counted = true; FilesJobs.screens++ }
            if (event == Lifecycle.Event.ON_STOP && counted) { counted = false; FilesJobs.screens-- }
            if (event == Lifecycle.Event.ON_RESUME) resumed++
            if (event == Lifecycle.Event.ON_STOP && lockedFolder != null) {
                unlocked = false
                FilesLock.open = false
                listOf(left, right).forEachIndexed { i, pane -> if (FilesLock.guards(lockedFolder, pane.path)) File(lockedFolder!!).parentFile?.let { enter(pane, it, i) } }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); if (counted) FilesJobs.screens-- }
    }

    val keepOut = { f: File -> !unlocked && FilesLock.hidden(lockedFolder, f) }
    val roots = storages.map { it.file }
    val leftData = paneData(left, sortFor(left), hidden, version, resumed, opened, tags, roots, keepOut)
    val rightData = paneData(right, sortFor(right), hidden, version, resumed, opened, tags, roots, keepOut)
    fun data(i: Int) = if (i == 0) leftData else rightData
    fun entries(i: Int) = data(i).files

    // A card or a drive put in or taken out changes the list at once; a panel that was on one that is gone goes back to the phone.
    DisposableEffect(Unit) {
        val stop = FilesSupport.watchStorages(context) {
            val before = storages
            storages = FilesSupport.storages(context)
            val gone = before.filter { old -> storages.none { it.file == old.file } }
            listOf(left, right).forEachIndexed { i, p ->
                if (gone.any { FileOps.isInside(p.path, it.file) || FileOps.isInside(p.scanRoot, it.file) }) {
                    enter(p, storages.first().file, i); p.scanRoot = storages.first().file
                }
            }
            gone.firstOrNull()?.let { toast(context.getString(R.string.fmp_removed, it.name)) }
            version++
        }
        onDispose { stop() }
    }

    BackHandler(enabled = dialog != null) { dialog = null }
    BackHandler(enabled = dialog == null && (current.selection.isNotEmpty() || current.category != null || current.special != null || current.searching || relative(places, current.path).size > 1)) {
        when {
            current.selection.isNotEmpty() -> current.selection = emptySet()
            current.category != null -> { current.category = null; current.doc = null }
            current.special != null -> current.special = null
            current.searching -> { current.searching = false; current.query = ""; current.filter = Filter() }
            else -> current.path.parentFile?.let { go(current, it, active) }
        }
    }

    val picked = entries(active).filter { it.absolutePath in current.selection }
    val pickedAny = picked.isNotEmpty()

    fun delete(files: List<File>, forever: Boolean) = gate(files) { startJob(context.getString(R.string.fm_delete), files.size.toLong(), JobKind.Delete, byCount = true) { progress ->
        val before = if (forever) emptySet() else trash.list().map { it.id }.toSet()
        files.forEach { f ->
            if (progress.cancelled) return@forEach
            progress.current = f.name
            // A delete for good counts what stayed itself; a throw into the trash counts here.
            if (forever) FileOps.delete(f, progress) else if (!trash.put(f, Progress())) progress.fail(f.name, Why.Denied, f)
            progress.doneBytes++
        }
        if (!forever) {
            val thrown = trash.list().filter { it.id !in before }
            if (thrown.isNotEmpty()) scope.launch {
                offerUndo(R.string.fmp_trashed, thrown.size) { p -> thrown.forEach { item -> if (trash.restore(item, File(storages.first().file, context.getString(R.string.fmx_restored_folder))) == null) p.fail(item.name); p.doneBytes++ } }
            }
        }
    } }

    fun openFile(f: File) {
        if (pick != null) return pick(f)
        if (save != null) return
        opened = prefs.markOpened(f)
        dialog = fileDialog(f, context, on(Opt.ImageViewer), on(Opt.PdfViewer))
    }

    fun setTag(files: List<File>, n: Int) {
        val map = LinkedHashMap(tags)
        files.forEach { f -> map.remove(f.absolutePath); if (n > 0) map[f.absolutePath] = n }
        tags = map
        prefs.tags = map
    }

    fun show(p: PaneState, category: Category? = null, special: Special? = null) {
        p.selection = emptySet(); p.query = ""; p.searching = false
        p.scanRoot = relative(places, p.path).first().second
        p.doc = null; p.category = category; p.special = special
    }

    fun toggleBookmark(dir: File) {
        bookmarks = if (dir in bookmarks) bookmarks - dir else bookmarks + dir
        prefs.bookmarks = bookmarks
    }

    fun rename(file: File, name: String): Boolean {
        val made = FileOps.rename(file, name) ?: return false
        current.selection = emptySet(); version++
        relocate(file, made)
        offerUndo(R.string.fmp_renamed, 1) { p -> if (made.renameTo(file)) { relocate(made, file); p.doneBytes++ } else p.fail(made.name) }
        return true
    }

    fun made(file: File?) {
        if (file == null) return toast(R.string.fm_name_bad)
        version++; dialog = null
        offerUndo(R.string.fmp_created, 1) { p -> if (file.delete()) p.doneBytes++ else p.fail(file.name) }
    }

    fun extract(archive: File, toFolder: Boolean, password: CharArray? = null) {
        val here = if (inFolder(current)) current.path else archive.parentFile ?: current.path
        startJob(context.getString(R.string.fm_extract_here), 0L, byCount = false) { progress ->
            val needed = FileOps.listArchive(archive, Int.MAX_VALUE, password)?.sumOf { it.size.coerceAtLeast(0L) } ?: 0L
            if (here.usableSpace < needed) { progress.fail(archive.name, Why.NoSpace); return@startJob }
            progress.totalBytes = needed.takeIf { it > 0 } ?: archive.length()
            val name = archive.name.substringBefore(".tar").let { if (it == archive.name) archive.nameWithoutExtension else it }
            val target = if (toFolder) FileOps.uniqueFile(here, name).also { it.mkdirs() } else here
            if (FileOps.extract(archive, target, progress, password = password) < 0 && toFolder) target.delete()
        }
    }

    fun askExtract(archive: File, toFolder: Boolean) {
        scope.launch {
            val locked = withContext(Dispatchers.IO) { FileOps.is7z(archive) && !FileOps.testHead(archive) }
            if (locked) dialog = FilesDialog.Password(archive) { pw -> extract(archive, toFolder, pw) } else { dialog = null; extract(archive, toFolder) }
        }
    }

    fun background(title: Int, work: (Progress) -> Unit) = startJob(context.getString(title), 0L, work = work)

    fun copyText(label: String, text: String, message: Int) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        toast(message)
    }

    /** What can be done with [files]; [list] is what is shown beside them, for "select all". */
    fun actions(files: List<File>, list: List<File>, single: Boolean): List<MenuAction> = buildList {
        val one = files.singleOrNull()
        fun act(label: Int, tag: String, danger: Boolean = false, run: () -> Unit) = add(MenuAction(context.getString(label), "fm:act:$tag", danger, run))
        val rare = mutableListOf<MenuAction>()
        fun more(label: Int, tag: String, run: () -> Unit) = rare.add(MenuAction(context.getString(label), "fm:act:$tag", false, run))
        if (single && one != null) {
            act(R.string.fm_select, "select") { current.selection = setOf(one.absolutePath); current.anchor = one.absolutePath }
            if (one.isDirectory) act(R.string.fmp_open_other, "otherpane") { go(other, one, 1 - active); scope.launch { pager.turnToPage(1 - active) } }
            if (current.category != null || current.special != null || current.searching) act(R.string.fmp_show_in_folder, "show") { one.parentFile?.let { go(current, it, active) } }
        }
        if (one != null && one.isFile) {
            act(R.string.fm_open_with, "openwith") { FilesSupport.openWith(context, one) }
            more(R.string.fmp_open_as, "openas") { dialog = FilesDialog.OpenAs(one) }
        }
        if (single) {
            act(R.string.fm_copy, "copy") { clip = Clip(files, false) }
            act(R.string.fm_cut, "cut") { clip = Clip(files, true) }
            act(R.string.fm_delete, "delete", true) { dialog = FilesDialog.Delete(files.size) { forever -> delete(files, forever) } }
            act(R.string.fm_rename, "rename") { gate(files) { dialog = FilesDialog.Rename(files.first()) } }
            act(R.string.fm_share, "share") { gate(files) { share(context, files, ::background) } }
        }
        if (inFolder(other)) {
            act(R.string.fm_copy_to_other, "copyother") { start(files, other.path, false) }
            act(R.string.fm_move_to_other, "moveother") { start(files, other.path, true) }
        }
        more(R.string.fmp_duplicate, "duplicate") {
            gate(files) { startJob(context.getString(R.string.fmp_duplicate), 0L) { p -> files.forEach { f -> f.parentFile?.let { FileOps.copy(listOf(f), it, Conflict.KeepBoth, p) } } } }
        }
        if (one != null && FileOps.isArchive(one)) {
            act(R.string.fm_extract_here, "extract") { askExtract(one, false) }
            act(R.string.fm_extract_to, "extractto") { askExtract(one, true) }
            if (on(Opt.ArchiveList)) act(R.string.fmx_archive_content, "archive") { dialog = FilesDialog.ArchiveList(one) }
            more(R.string.fmp_verify, "verify") {
                background(R.string.fmp_verify) { p ->
                    p.totalBytes = one.length()
                    val good = FileOps.testArchive(one, p)
                    scope.launch { toast(if (good) R.string.fmp_verify_ok else R.string.fm_extract_bad) }
                }
            }
        }
        act(R.string.fm_compress, "compress") { gate(files) { dialog = FilesDialog.Compress(files) } }
        if (one != null && FileTools.isFirstPart(one)) more(R.string.fmp_join, "join") {
            background(R.string.fmp_join) { p -> if (FileTools.join(one, p) == null) p.fail(one.name) }
        }
        if (one != null && one.isFile && one.length() > 1L shl 20) more(R.string.fmp_split, "split") { dialog = FilesDialog.Split(one) }
        if (one != null && one.isFile && one.extension.lowercase() in setOf("csv", "tsv")) more(R.string.fmp_table, "csv") { dialog = FilesDialog.Csv(one) }
        if (one != null && FileOps.isText(one)) act(R.string.fm_edit_text, "edit") { dialog = FilesDialog.Editor(one) }
        if (on(Opt.BulkRename) && files.size > 1) act(R.string.fmx_bulk_rename, "bulk") { gate(files) { dialog = FilesDialog.BulkRename(files) } }
        if (on(Opt.Tags)) more(R.string.fmx_tag, "tag") { dialog = FilesDialog.Tag(files) }
        if (one != null) {
            act(R.string.fm_properties, "properties") { dialog = FilesDialog.Properties(one) }
            if (one.isDirectory) act(if (one in bookmarks) R.string.fm_unbookmark else R.string.fm_bookmark, "bookmark") { toggleBookmark(one) }
            more(R.string.fmp_pin, "pin") { FilesSupport.pin(context, one) }
            val category = if (one.isFile) FileKinds.byName(one.name)?.category else null
            if (category == Category.Photos) more(R.string.fmp_wallpaper, "wallpaper") { FilesSupport.useAs(context, one) }
            if (category == Category.Audio) {
                more(R.string.fmp_ringtone, "ringtone") { FilesSupport.ringtone(context, one, android.media.RingtoneManager.TYPE_RINGTONE) }
                more(R.string.fmp_alert, "alert") { FilesSupport.ringtone(context, one, android.media.RingtoneManager.TYPE_NOTIFICATION) }
            }
        }
        if (current.special == Special.Duplicates) for ((label, oldest) in listOf(R.string.fmp_keep_oldest to true, R.string.fmp_keep_newest to false)) act(label, "keep:$oldest") {
            val entries = data(active).entries
            scope.launch { current.selection = withContext(Dispatchers.IO) { FileTools.spare(entries, oldest) }.map { it.absolutePath }.toSet() }
        }
        more(R.string.fm_copy_path, "path") { copyText("path", files.joinToString("\n") { it.absolutePath }, R.string.fm_path_copied) }
        if (!single) {
            act(R.string.fm_select_all, "all") { current.selection = list.map { it.absolutePath }.toSet() }
            more(R.string.fm_invert, "invert") { current.selection = list.map { it.absolutePath }.toSet() - current.selection }
        }
        if (rare.isNotEmpty()) act(R.string.fm_more_actions, "more") { dialog = FilesDialog.More(rare) }
    }

    fun events(i: Int) = object : PaneEvents {
        override fun activate() { active = i }
        override fun go(dir: File) = go(pane(i), dir, i)
        override fun open(file: File) = openFile(file)
        override fun menu(file: File) = if (pick != null || save != null) emptyList() else actions(listOf(file), entries(i), true)
        override fun home() { active = i; dialog = FilesDialog.Home }
        override fun newFolder() { dialog = FilesDialog.New }
        override fun refresh() { version++ }
        override fun stopSearch() { pane(i).stop++ }
        override fun searched(query: String) {
            if (query.isBlank()) return
            history = (listOf(query) + history).distinct().take(10)
            prefs.searches = history
        }
        override fun saveSearch(query: String) {
            searched(query)
            prefs.saved = (listOf(query to pane(i).path) + prefs.saved).distinctBy { it.first + it.second.path }.take(20)
            toast(R.string.fm_saved)
        }
    }

    // The keys of a keyboard: what a computer does with files.
    DisposableEffect(Unit) {
        FilesKeys.handler = handler@{ event ->
            if (dialog != null) return@handler false
            val p = pane(active)
            val here = entries(active)
            val chosen = here.filter { it.absolutePath in p.selection }
            val ctrl = event.isCtrlPressed || event.isMetaPressed
            when {
                ctrl && event.keyCode == android.view.KeyEvent.KEYCODE_A -> p.selection = here.map { it.absolutePath }.toSet()
                ctrl && event.keyCode == android.view.KeyEvent.KEYCODE_C && chosen.isNotEmpty() -> clip = Clip(chosen, false)
                ctrl && event.keyCode == android.view.KeyEvent.KEYCODE_X && chosen.isNotEmpty() -> clip = Clip(chosen, true)
                ctrl && event.keyCode == android.view.KeyEvent.KEYCODE_V -> paste()
                event.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL && chosen.isNotEmpty() -> dialog = FilesDialog.Delete(chosen.size) { forever -> delete(chosen, forever) }
                event.keyCode == android.view.KeyEvent.KEYCODE_F2 && chosen.size == 1 -> dialog = FilesDialog.Rename(chosen.first())
                event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && chosen.size == 1 -> chosen.first().let { f -> if (f.isDirectory) go(p, f, active) else openFile(f) }
                else -> return@handler false
            }
            true
        }
        onDispose { FilesKeys.handler = null }
    }

    val marks = Marks(if (on(Opt.Tags)) tags else emptyMap(), bookmarks, lockedFolder, clip?.takeIf { it.move }?.files?.map { it.absolutePath }?.toSet().orEmpty())

    // Pages come in over the folder, the other dialogs stay dialogs.
    PageSwitch(
        page = dialog.takeIf { it?.page == true },
        onBack = { dialog = null },
        list = {
            MiniFrame(panes = isWide()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    // Two panels side by side when the screen is as wide as a tablet, not whenever it is turned.
                    val wide = maxWidth.windowClass.isWide
                    val look = RowLook(on(Opt.CategoryColors), on(Opt.ListThumbs), on(Opt.RichThumbs), on(Opt.RecentMark), on(Opt.LargeText), details)
                    val panel: @Composable (Int) -> Unit = { i ->
                        Box(Modifier.fillMaxSize().dropTarget({ true }) { receive(pane(i), it) }) {
                        Column(Modifier.fillMaxSize()) {
                            // The headings of the details view on a tablet: a touch sorts by it, another turns the order.
                            if (details && !tiles && tabletWide()) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("fm:columns:$i")) {
                                val now = sortFor(pane(i))
                                listOf(SortKey.Name to R.string.fm_sort_name, SortKey.Date to R.string.fm_sort_date, SortKey.Size to R.string.fm_sort_size, SortKey.Type to R.string.fm_sort_type).forEach { (key, label) ->
                                    val next = now.copy(key = key, descending = now.key == key && !now.descending)
                                    MetroText(
                                        stringResource(label) + if (now.key != key) "" else if (now.descending) " ↓" else " ↑", size = 14.sp,
                                        color = if (now.key == key) LocalAccent.current else LocalMetroColors.current.subtle, maxLines = 1,
                                        modifier = Modifier.weight(if (key == SortKey.Name) 2f else 1f).metroPress(onClick = {
                                            if (on(Opt.SortPerFolder)) { folderSorts = folderSorts + (pane(i).path.absolutePath to next); prefs.folderSorts = folderSorts }
                                            else { sort = next; prefs.sort = next }
                                        }).padding(vertical = 8.dp).testTag("fm:column:$key:$i"),
                                    )
                                }
                            }
                            Box(Modifier.weight(1f)) {
                                PanePage(
                                    pane(i), i, places, data(i), tiles, tileSide, look, on(Opt.ContentSearch), marks, events(i), sortFor(pane(i)).key, history,
                                    range = on(Opt.Range), picking = pick != null || save != null,
                                )
                            }
                        }
                        }
                    }
                    if (wide) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.padding(start = 24.dp, top = 8.dp)) { AppTitleLine() }
                            val sides = tabletWide(1000)
                            Row(Modifier.weight(1f).fillMaxWidth()) {
                                // Places and bookmarks at the side.
                                if (sides) Column(Modifier.width(200.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 8.dp).testTag("fm:side")) {
                                    (places.map { it.name to it.file } + bookmarks.map { it.name to it }).distinctBy { it.second.absolutePath }.forEach { (name, dir) ->
                                        MetroText(name, size = 18.sp, maxLines = 1, color = if (current.path == dir) LocalAccent.current else LocalMetroColors.current.foreground,
                                            modifier = Modifier.fillMaxWidth().metroPress(onClick = { go(current, dir, active) }).padding(vertical = 10.dp))
                                    }
                                }
                                for (i in 0..1) {
                                    if (i == 1) Box(Modifier.width(1.dp).fillMaxSize().background(LocalMetroColors.current.subtle.copy(alpha = 0.4f)))
                                    Column(Modifier.weight(1f).fillMaxSize()) {
                                        // The panel the bar works on has a line of the accent over it.
                                        Box(Modifier.fillMaxWidth().height(3.dp).background(if (active == i) LocalAccent.current else Color.Transparent))
                                        panel(i)
                                    }
                                }
                                // What is picked, seen without opening it.
                                val seen = if (sides) picked.singleOrNull()?.takeIf { it.isFile } else null
                                if (seen != null) Column(Modifier.width(300.dp).fillMaxSize().padding(horizontal = 12.dp).verticalScroll(rememberScrollState()).testTag("fm:preview:side")) {
                                    MetroText(seen.name, size = 18.sp, maxLines = 3, modifier = Modifier.padding(vertical = 8.dp))
                                    androidx.compose.runtime.key(seen.absolutePath) { FilePreview(seen) }
                                }
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            PivotHeader(
                                listOf(relative(places, left.path).last().first, relative(places, right.path).last().first),
                                pager, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp),
                            )
                            LaunchedEffect(pager.currentPage) { active = pager.currentPage }
                            PivotPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { panel(it) }
                        }
                    }
                }
                job?.takeIf { it.hidden }?.let { j -> ProgressStrip(j) { j.hidden = false } }
                undo?.let { u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).defaultMinSize(minHeight = 48.dp).testTag("fm:undo"), verticalAlignment = Alignment.CenterVertically) {
                        MetroText(u.message, size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.weight(1f))
                        LinkText(stringResource(R.string.fmx_undo), "fm:undo:go") { undoNow(u) }
                    }
                }
                clip?.takeIf { pick == null && save == null }?.let { c ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("fm:clip"), verticalAlignment = Alignment.CenterVertically) {
                        MetroText(pluralStringResource(if (c.move) R.plurals.fmp_to_move else R.plurals.fmp_to_copy, c.files.size, c.files.size), size = 15.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
                        if (inFolder(current)) LinkText(stringResource(R.string.fm_paste), "fm:clip:paste") { paste() }
                        LinkText("✕", "fm:clip:drop", stringResource(R.string.fm_cancel)) { clip = null }
                    }
                }
                val barMenu = { label: Int, run: () -> Unit -> AppBarItem("", context.getString(label), run) }
                if (save != null) {
                    AppBar(listOf(AppBarItem(Mark.Check, stringResource(R.string.fmp_save_here)) { save(current.path) }, AppBarItem(Mark.Add, stringResource(R.string.fm_new_folder)) { dialog = FilesDialog.New }, AppBarItem(Mark.Folder, stringResource(R.string.fm_places)) { dialog = FilesDialog.Home }))
                } else if (pickedAny) {
                    AppBar(
                        listOf(
                            AppBarItem(Mark.Copy, stringResource(R.string.fm_copy)) { clip = Clip(picked, false); current.selection = emptySet() },
                            AppBarItem(Mark.Move, stringResource(R.string.fm_cut)) { clip = Clip(picked, true); current.selection = emptySet() },
                            AppBarItem(Mark.Trash, stringResource(R.string.fm_delete)) { dialog = FilesDialog.Delete(picked.size) { forever -> delete(picked, forever) } },
                            AppBarItem(Mark.Share, stringResource(R.string.fm_share)) { gate(picked) { share(context, picked, ::background) } },
                        ),
                        menu = buildList {
                            if (picked.size == 1) add(barMenu(R.string.fm_rename) { gate(picked) { dialog = FilesDialog.Rename(picked.first()) } })
                            actions(picked, entries(active), false).forEach { a -> add(AppBarItem("", a.label, a.run)) }
                        },
                        status = pluralStringResource(R.plurals.fmp_selected, picked.size, picked.size) + "  ·  " +
                            StorageInfo.format(data(active).entries.filter { it.file.absolutePath in current.selection }.sumOf { it.size }, Locale.getDefault()),
                    )
                } else if (pick != null) {
                    AppBar(
                        listOf(
                            AppBarItem(Mark.Folder, stringResource(R.string.fm_places)) { dialog = FilesDialog.Home },
                            AppBarItem(Mark.Sort, stringResource(R.string.fm_view)) { dialog = FilesDialog.View },
                            AppBarItem(Mark.Menu, stringResource(R.string.fm_categories)) { dialog = FilesDialog.Categories },
                        ),
                    )
                } else {
                    AppBar(
                        listOf(
                            AppBarItem(Mark.Add, stringResource(R.string.fm_new)) { dialog = FilesDialog.New },
                            AppBarItem(Mark.Search, stringResource(R.string.fm_search_hint)) { current.category = null; current.special = null; current.searching = true },
                            AppBarItem(Mark.Sort, stringResource(R.string.fm_view)) { dialog = FilesDialog.View },
                            AppBarItem(Mark.Menu, stringResource(R.string.fm_categories)) { dialog = FilesDialog.Categories },
                        ),
                        menu = buildList {
                            add(barMenu(R.string.fm_select) { current.selection = entries(active).map { it.absolutePath }.toSet() })
                            if (clip != null && inFolder(current)) add(barMenu(R.string.fm_paste) { paste() })
                            if (inFolder(current)) add(barMenu(R.string.fmp_paste_new) { pasteNew(context, current.path) { made(it) } })
                            add(barMenu(R.string.fm_places) { dialog = FilesDialog.Home }.dividerBefore())
                            add(barMenu(if (current.path in bookmarks) R.string.fm_unbookmark else R.string.fm_bookmark) { toggleBookmark(current.path) })
                            add(barMenu(R.string.fm_hidden) { hidden = !hidden; prefs.showHidden = hidden }.marked(hidden))
                            add(barMenu(R.string.fm_trash) { dialog = FilesDialog.Trash })
                            add(barMenu(R.string.fm_tools) {
                                val tools = mutableListOf<MenuAction>()
                                fun tool(label: Int, tag: String, run: () -> Unit) = tools.add(MenuAction(context.getString(label), "fm:tool:$tag", false, run))
                                tool(R.string.fmp_goto, "goto") { dialog = FilesDialog.GoTo }
                                tool(R.string.fmp_select_pattern, "pattern") { dialog = FilesDialog.Pattern }
                                if (on(Opt.Analyzer)) tool(R.string.fmx_analyzer, "analyzer") { dialog = FilesDialog.Analyzer }
                                tool(R.string.fmp_cleanup, "cleanup") { dialog = FilesDialog.Cleanup(relative(places, current.path).first().second) }
                                tool(R.string.fmp_compare, "compare") { dialog = FilesDialog.Compare(left.path, right.path) }
                                tool(R.string.fmp_same_other, "same") { go(other, current.path, 1 - active) }
                                tool(R.string.fmp_swap, "swap") { val a = left.path; go(left, right.path, 0); go(right, a, 1) }
                                tool(R.string.fmp_export_list, "export") {
                                    val entries = data(active).entries
                                    val dir = current.path
                                    made(FileOps.uniqueFile(dir, context.getString(R.string.fmp_list_name)).takeIf { TextFiles.writeAtomic(it, FileTools.listing(entries).toByteArray()) })
                                }
                                dialog = FilesDialog.More(tools)
                            }.dividerBefore())
                            add(barMenu(R.string.fmx_options) { dialog = FilesDialog.Options })
                        },
                    )
                }
            }
        },
        detail = { page ->
            val close = { dialog = null }
            when (page) {
                is FilesDialog.Editor -> TextEditor(page.file, onClose = { dialog = null; version++ })
                is FilesDialog.Viewer -> ImageViewer(page.file, onClose = close)
                is FilesDialog.Pdf -> PdfViewer(page.file, onClose = close)
                is FilesDialog.Csv -> CsvPage(page.file, onClose = close)
                is FilesDialog.Properties -> PropertiesPage(page.file, onClose = close)
                is FilesDialog.ArchiveList -> ArchivePage(
                    page.file, onClose = close,
                    onExtract = { names, password ->
                        dialog = null
                        val folder = page.file.parentFile ?: current.path
                        startJob(context.getString(R.string.fm_extract_here), 0L, byCount = false) { progress -> if (FileOps.extractSome(page.file, names, folder, progress, password) < 0) progress.fail(page.file.name) }
                    },
                )
                FilesDialog.Home -> HomePage(
                    storages, FilesSupport.standardFolders(context), bookmarks, prefs.saved, trash = pick == null && save == null,
                    onGo = { go(current, it, active); dialog = null },
                    onSaved = { query, dir -> go(current, dir, active); current.searching = true; current.deep = true; current.query = query; dialog = null },
                    onTrash = { dialog = FilesDialog.Trash },
                    onEject = { FilesSupport.openStorageSettings(context) },
                    onClose = close,
                )
                FilesDialog.Categories -> CategoriesPage(
                    relative(places, current.path).first().second, hidden, on(Opt.RecentView), on(Opt.Duplicates), if (on(Opt.Tags)) tags else emptyMap(), prefs,
                    onPick = { c -> show(current, category = c); dialog = null },
                    onSpecial = { sp, color -> current.tagColor = color; show(current, special = sp); dialog = null },
                    onClose = close,
                )
                FilesDialog.Analyzer -> AnalyzerPage(current.path, hidden, onGo = { go(current, it, active); dialog = null }, onClose = close)
                FilesDialog.Trash -> TrashPage(trash, prefs, onChanged = { version++ }, fallback = File(storages.first().file, context.getString(R.string.fmx_restored_folder)), onClose = close)
                is FilesDialog.Compare -> ComparePage(
                    page.left, page.right, hidden, onClose = close,
                    onSync = { from, to, paths -> dialog = null; startJob(context.getString(R.string.fmp_compare), 0L, JobKind.Other) { p -> p.totalBytes = paths.sumOf { File(from, it).length() }; FileTools.sync(from, to, paths, p) } },
                )
                is FilesDialog.Cleanup -> CleanupPage(page.root, hidden, onDelete = { files -> dialog = FilesDialog.Delete(files.size) { forever -> delete(files, forever) } }, onClose = close)
                else -> Unit
            }
        },
    )

    // --- the dialogs
    job?.takeIf { !it.hidden }?.let { j -> ProgressDialog(j) { j.hidden = true } }
    when (val d = dialog) {
        null -> {}
        FilesDialog.New -> NewDialog(
            onFolder = { name -> made(FileOps.mkdir(current.path, name)) },
            onFile = { name, content -> made(FileOps.createFile(current.path, name)?.also { if (content.isNotEmpty()) it.writeText(content) }) },
            onCancel = { dialog = null },
        )
        FilesDialog.View -> ViewDialog(
            sortFor(current), hidden, tiles, details, tileSide, on(Opt.SortPerFolder),
            onSort = {
                if (on(Opt.SortPerFolder)) { folderSorts = folderSorts + (current.path.absolutePath to it); prefs.folderSorts = folderSorts }
                else { sort = it; prefs.sort = it }
            },
            onHidden = { hidden = it; prefs.showHidden = it }, onTiles = { t, det -> tiles = t; details = det; prefs.tiles = t; prefs.details = det }, onTileSide = { tileSide = it; prefs.tileSide = it },
            onClose = { dialog = null },
        )
        is FilesDialog.More -> DialogFrame(onCancel = { dialog = null }) {
            // The action may open a dialog of its own: this one is closed first.
            d.actions.forEach { a -> MenuRow(a.label, a.tag) { dialog = null; a.run() } }
        }
        FilesDialog.Options -> OptionsDialog(
            isOn = ::on,
            onToggle = { opt -> val v = !on(opt); opts[opt] = v; prefs.setFlag(opt, v) },
            onClose = { dialog = null },
            extra = {
                val mini = context.find(MiniActivity::class.java)
                MenuRow(
                    lockedFolder?.let { stringResource(R.string.fl_unprotect, File(it).name) } ?: stringResource(R.string.fl_protect), "fm:lock",
                    checked = lockedFolder != null,
                ) {
                    val set = lockedFolder == null
                    when {
                        mini == null || !com.metrowin.launcher.photos.VaultAuth.available(context) -> MetroToast.show(context, R.string.mini_lock_none)
                        // Taking the guard off asks too: anyone holding the open app could otherwise remove it.
                        else -> mini.askLock { ok ->
                            if (ok) {
                                val folder = if (set) current.path.absolutePath else null
                                lockedFolder = folder
                                prefs.lockedFolder = folder
                                // Small pictures of it may be on disk from before.
                                if (set) java.io.File(context.cacheDir, "file_thumbs").deleteRecursively()
                                unlocked = set
                            }
                        }
                    }
                }
                PageNote(stringResource(R.string.fl_note), Modifier.padding(vertical = 6.dp))
            },
        )
        is FilesDialog.Conflicts -> ConflictDialog(d.files, onChoose = { policy, each -> dialog = null; d.then(policy, each) }, onCancel = { dialog = null })
        is FilesDialog.Delete -> DeleteDialog(d.count, onChoose = { forever -> dialog = null; d.then(forever) }, onCancel = { dialog = null })
        is FilesDialog.Failures -> FailuresDialog(
            d.failures, onClose = { dialog = null },
            onRetry = d.retry?.let { again -> d.failures.mapNotNull { it.source }.takeIf { it.isNotEmpty() }?.let { files -> { dialog = null; again(files) } } },
        )
        is FilesDialog.Rename -> NameDialog(stringResource(R.string.fm_rename), d.file.name, onOk = { name -> if (rename(d.file, name)) dialog = null else toast(R.string.fm_name_bad) }, onCancel = { dialog = null })
        is FilesDialog.BulkRename -> BulkRenameDialog(d.files, onApply = { plans ->
            dialog = null
            startJob(context.getString(R.string.fmx_bulk_rename), plans.size.toLong(), byCount = true) { progress ->
                val todo = plans.filter { it.ok && it.newName != it.file.name }
                val done = FileViews.applyRename(plans)
                if (done == todo.size) todo.forEach { relocate(it.file, File(it.file.parentFile, it.newName)) }
                if (done < todo.size) progress.fail(plans.first().file.name)
                progress.doneBytes = plans.size.toLong()
                if (done == todo.size) scope.launch {
                    offerUndo(R.string.fmp_renamed, done) { p ->
                        p.doneBytes = FileViews.applyRename(todo.map { RenamePlan(File(it.file.parentFile, it.newName), it.file.name, true) }).toLong()
                        if (p.doneBytes == todo.size.toLong()) todo.forEach { relocate(File(it.file.parentFile, it.newName), it.file) }
                    }
                }
            }
        }, onCancel = { dialog = null })
        is FilesDialog.Compress -> CompressDialog(
            (if (d.files.size == 1) d.files.first().nameWithoutExtension else current.path.name.ifEmpty { context.getString(R.string.fmx_archive_default) }),
            onOk = { name, format, level, password ->
                val clean = name.trim().removeSuffix("." + format.extension).removeSuffix("." + format.extension.uppercase(Locale.ROOT))
                val folder = d.files.first().parentFile ?: current.path
                val target = FileOps.uniqueFile(folder, "$clean.${format.extension}")
                if (!FileOps.validName(target.name)) toast(R.string.fm_name_bad) else {
                    dialog = null
                    startJob(context.getString(R.string.fm_zip), 0L) { progress ->
                        progress.totalBytes = FileOps.measure(d.files)
                        val ok = when (format) {
                            ArchiveFormat.SevenZ -> FileOps.sevenZip(d.files, target, progress, level, password)
                            ArchiveFormat.TarGz -> FileOps.tarGz(d.files, target, progress)
                            ArchiveFormat.Zip -> FileOps.zip(d.files, target, progress, level)
                        }
                        if (!ok && !progress.cancelled) progress.fail(target.name)
                    }
                }
            },
            onCancel = { dialog = null },
        )
        is FilesDialog.Zip -> ZipChoice(
            d.file, list = on(Opt.ArchiveList),
            onHere = { askExtract(d.file, false) },
            onFolder = { askExtract(d.file, true) },
            onList = { dialog = FilesDialog.ArchiveList(d.file) },
            onOpen = { FilesSupport.openWith(context, d.file); dialog = null },
            onCancel = { dialog = null },
        )
        is FilesDialog.Password -> PasswordDialog(onOk = { pw -> dialog = null; d.then(pw) }, onCancel = { dialog = null })
        is FilesDialog.Tag -> TagDialog(d.files.firstOrNull()?.let { tags[it.absolutePath] } ?: 0, prefs, onTag = { n -> setTag(d.files, n); dialog = null }, onCancel = { dialog = null })
        is FilesDialog.OpenAs -> OpenAsDialog(
            onText = { dialog = FilesDialog.Editor(d.file) },
            onImage = { dialog = FilesDialog.Viewer(d.file) },
            onArchive = { dialog = FilesDialog.ArchiveList(d.file) },
            onMime = { mime -> FilesSupport.openWith(context, d.file, mime); dialog = null },
            onCancel = { dialog = null },
        )
        is FilesDialog.Split -> SplitDialog(d.file.length(), onOk = { bytes ->
            dialog = null
            startJob(context.getString(R.string.fmp_split), d.file.length()) { p -> if (FileTools.split(d.file, bytes, p).isEmpty() && !p.cancelled) p.fail(d.file.name) }
        }, onCancel = { dialog = null })
        FilesDialog.GoTo -> NameDialog(stringResource(R.string.fmp_goto), current.path.absolutePath, onOk = { text ->
            val dir = File(text.trim())
            // Never into the private folders of the launcher.
            if (dir.isDirectory && FilePick.own(context).none { FileOps.isInside(dir, it) }) { go(current, dir, active); dialog = null } else toast(R.string.fm_unreadable)
        }, onCancel = { dialog = null })
        FilesDialog.Pattern -> NameDialog(stringResource(R.string.fmp_select_pattern), "*.", onOk = { pattern ->
            current.selection = entries(active).filter { FileTools.matches(it.name, pattern) }.map { it.absolutePath }.toSet()
            dialog = null
        }, onCancel = { dialog = null })
        else -> Unit
    }
}

/** A word in the accent colour that is a button. */
@Composable
internal fun LinkText(text: String, tag: String, description: String? = null, onClick: () -> Unit) {
    MetroText(
        text, size = 17.sp, color = LocalAccent.current,
        modifier = Modifier.testTag(tag).semantics { role = Role.Button; if (description != null) contentDescription = description }
            .metroPress(onClick = onClick).defaultMinSize(minHeight = 48.dp, minWidth = 48.dp).padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

/** Shares the files; a folder, which cannot be sent as it is, goes as a zip made for the occasion. */
private fun share(context: Context, files: List<File>, background: (Int, (Progress) -> Unit) -> Boolean) {
    if (files.none { it.isDirectory }) return FilesSupport.share(context, files)
    val app = context.applicationContext
    background(R.string.fm_share) { progress ->
        val dir = File(app.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        val zip = File(dir, (files.singleOrNull()?.name ?: "files") + ".zip")
        progress.totalBytes = FileOps.measure(files)
        if (FileOps.zip(files, zip, progress)) FilesSupport.share(app, listOf(zip)) else if (!progress.cancelled) progress.fail(zip.name)
    }
}

/** A new file made of what is on the clipboard of the phone: a picture or other content as it is, else its text. */
private fun pasteNew(context: Context, dir: File, done: (File?) -> Unit) {
    val item = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
    val uri = item?.uri?.takeIf { FilePick.readable(it, context.packageName) }
    val made = runCatching {
        if (uri != null) {
            val type = context.contentResolver.getType(uri)
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "bin"
            FileOps.uniqueFile(dir, "clipboard.$ext").also { out -> context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } } }
        } else {
            val text = item?.text?.toString().orEmpty()
            if (text.isEmpty()) null else FileOps.uniqueFile(dir, "clipboard.txt").also { it.writeText(text) }
        }
    }.getOrNull()
    if (made == null) MetroToast.show(context, R.string.fmp_clipboard_empty) else done(made)
}

private fun fileDialog(file: File, context: Context, viewer: Boolean, pdf: Boolean): FilesDialog? {
    when {
        FileOps.isArchive(file) -> return FilesDialog.Zip(file)
        FileOps.isText(file) -> return FilesDialog.Editor(file)
        viewer && FilesThumbs.isPicture(file) -> return FilesDialog.Viewer(file)
        pdf && file.extension.equals("pdf", true) -> return FilesDialog.Pdf(file)
    }
    FilesSupport.open(context, file)
    return null
}
