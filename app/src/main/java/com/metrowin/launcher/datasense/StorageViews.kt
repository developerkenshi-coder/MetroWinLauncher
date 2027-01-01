package com.metrowin.launcher.datasense

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.files.FilesSupport
import com.metrowin.launcher.photos.PhotoTrash
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The lists of files of the page: what each one is about. */
internal enum class FileView(val id: String, val title: Int, val minMb: Long = 0, val days: Int = 0) {
    All("all", R.string.stg_all_files),
    Big("big", R.string.stg_big_files, minMb = 100),
    Old("old", R.string.stg_old_big, minMb = 50, days = 365),
    Images("image", R.string.ds_photos),
    Videos("video", R.string.ds_videos),
    Audio("audio", R.string.ds_music),
    Documents("docs", R.string.stg_documents),
    Downloads("download", R.string.stg_downloads),
    OldDownloads("olddl", R.string.stg_old_downloads, days = 30),
    Apks("apk", R.string.stg_apks),
    UsedApks("apkinst", R.string.stg_apks_installed),
    Archives("archive", R.string.stg_archives),
    Other("other", R.string.ds_other),
    Screenshots("shots", R.string.stg_screenshots),
    Recordings("records", R.string.stg_recordings),
    Chat("chat", R.string.stg_chat),
    OldForwards("forwards", R.string.stg_forwards, days = 30);

    fun pick(scan: Scan): List<Entry> {
        fun of(kind: FileKind) = scan.files.filter { StorageEngine.kind(it.name) == kind }
        return when (this) {
            All, Big, Old -> scan.files
            Images -> of(FileKind.Image)
            Videos -> of(FileKind.Video)
            Audio -> of(FileKind.Audio)
            Documents -> of(FileKind.Document)
            Downloads, OldDownloads -> scan.files.filter { StorageEngine.isDownload(it, scan.root) }
            Apks, UsedApks -> of(FileKind.Apk)
            Archives -> of(FileKind.Archive)
            Other -> of(FileKind.Other)
            Screenshots -> scan.files.filter(StorageEngine::isScreenshot)
            Recordings -> scan.files.filter(StorageEngine::isScreenRecording)
            Chat -> scan.files.filter(StorageEngine::isChatMedia)
            // Pictures and short videos of the chats, the kind that is passed on: voice messages and documents stay out.
            OldForwards -> scan.files.filter { StorageEngine.isChatMedia(it) && StorageEngine.kind(it.name) != FileKind.Audio && it.size < 20 * StorageEngine.MB }
        }
    }
}

/** The apk files of [files] whose app is installed, in that version or a newer one: the file is not needed any more. */
internal fun installedApks(context: Context, files: List<Entry>): List<Entry> {
    val pm = context.packageManager
    @Suppress("DEPRECATION")
    fun code(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    return files.filter { e ->
        val inside = runCatching { pm.getPackageArchiveInfo(e.path, 0) }.getOrNull() ?: return@filter false
        val here = runCatching { pm.getPackageInfo(inside.packageName, 0) }.getOrNull() ?: return@filter false
        code(here) >= code(inside)
    }
}

/** One page over the storage page: its title, the way back, and what [view] names. */
@Composable
internal fun StorageSubPage(view: String, scan: Scan?, reader: UsageReader, memory: com.metrowin.launcher.data.MemoryStats?, go: (String?) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val fileView = FileView.entries.firstOrNull { it.id == view }
    val folder = view.removePrefix("folder:").takeIf { it != view }
    val title = when {
        fileView != null -> stringResource(fileView.title)
        folder != null -> scan?.let { shortPath(folder, it.root) }.orEmpty()
        else -> stringResource(
            when (view) {
                "folders" -> R.string.stg_heavy_folders
                "files" -> R.string.stg_menu_files
                "more" -> R.string.stg_menu_more
                "dups" -> R.string.dsx_duplicates
                "similar" -> R.string.stg_similar
                "blurry" -> R.string.stg_blurry
                "empty" -> R.string.stg_empty_folders
                "leftover" -> R.string.stg_leftovers
                "apps" -> R.string.ds_apps
                "history" -> R.string.stg_history
                "guide" -> R.string.stg_guide
                "watch" -> R.string.stg_watch
                else -> R.string.stg_menu_clean
            },
        )
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.testTag("st:back").metroPress(onClick = { go(null) }).padding(vertical = 8.dp)) {
            MetroText("‹ $title", size = 22.sp, color = LocalAccent.current, maxLines = 2)
        }
        // A tile of Start that opens this list.
        if (fileView != null && androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Link(stringResource(R.string.stg_pin), "st:pin") { pin(context, fileView.id, title) }
        }
        when (view) {
            "apps" -> StorageApps(reader)
            "history" -> StorageHistory()
            "more" -> Column {
                Link(stringResource(R.string.stg_history), "st:link:history") { go("history") }
                Link(stringResource(R.string.stg_watch), "st:link:watch") { go("watch") }
                memory?.let { m -> Link(stringResource(R.string.stg_share_report), "st:report") { shareStorage(context, m, scan) } }
            }
            "watch" -> StorageWatchPage()
            else -> if (scan == null) PageNote(stringResource(R.string.stg_need_scan)) else when {
                view == "apkinst" -> {
                    val used by produceState<List<Entry>?>(null, scan) { value = withContext(Dispatchers.IO) { installedApks(context, FileView.UsedApks.pick(scan)) } }
                    used?.let { FileList(it, scan.root, onChanged = onChanged) } ?: Skeleton(rows = 4)
                }
                fileView != null -> {
                    val files = remember(scan, fileView) { fileView.pick(scan) }
                    FileList(files, scan.root, fileView.minMb, fileView.days, onChanged = onChanged)
                }
                view == "folders" -> HeavyFolders(scan, go)
                view == "files" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Link(stringResource(R.string.stg_big_files), "st:link:big") { go("big") }
                    Link(stringResource(R.string.stg_heavy_folders), "st:link:folders") { go("folders") }
                    Link(stringResource(R.string.stg_downloads), "st:downloads", scan.folders["${scan.root}/Download"]?.let { bytes(it) }) { go("download") }
                    Link(stringResource(R.string.stg_all_files), "st:link:all") { go("all") }
                }
                folder != null -> FolderPage(scan, folder, go, onChanged)
                view == "dups" -> Duplicates(scan, onChanged)
                view == "similar" -> Similar(scan, onChanged)
                view == "blurry" -> {
                    val found by produceState<List<Entry>?>(null, scan) { value = withContext(Dispatchers.IO) { StorageMedia.blurryOrDark(scan.files) { isActive } } }
                    found?.let { FileList(it, scan.root, header = { PageNote(stringResource(R.string.stg_blurry_note)) }, onChanged = onChanged) } ?: Looking()
                }
                view == "empty" -> EmptyFolders(scan, onChanged)
                view == "leftover" -> Leftovers(scan, onChanged)
                view == "guide" -> Guide(scan, onChanged)
                else -> Cleanup(scan, go, onChanged)
            }
        }
    }
}

private fun pin(context: Context, view: String, title: String) {
    val intent = Intent(context, DataSenseActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(DataSenseActivity.VIEW, view)
    val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(context, "storage:$view").setShortLabel(title)
        .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, R.drawable.ic_stat_metro)).setIntent(intent).build()
    runCatching { androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(context, info, null) }
}

@Composable
private fun Looking() {
    Column {
        PageNote(stringResource(R.string.stg_looking))
        com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth())
    }
}

@Composable
private fun FolderRow(scan: Scan, path: String, size: Long, biggest: Long, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    Column(Modifier.fillMaxWidth().testTag("st:folder:${path.substringAfterLast('/')}").metroPress(onClick = onClick).padding(vertical = 6.dp)) {
        Row {
            MetroText(shortPath(path, scan.root), size = 17.sp, weight = FontWeight.Normal, maxLines = 2, modifier = Modifier.weight(1f))
            MetroText(bytes(size), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle)
        }
        Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(3.dp).background(colors.surface)) {
            Box(Modifier.fillMaxWidth(DataPeriods.share(size, biggest)).height(3.dp).background(LocalAccent.current))
        }
    }
}

@Composable
private fun HeavyFolders(scan: Scan, go: (String?) -> Unit) {
    val top = remember(scan) { StorageEngine.heaviest(scan) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Link(stringResource(R.string.stg_browse), "st:browse") { go("folder:${scan.root}") } }
        items(top, key = { it.first }) { (path, size) -> FolderRow(scan, path, size, top.first().second) { go("folder:$path") } }
    }
}

/** A folder as rectangles and then as a list: a folder is entered, the files under this one are one touch away. */
@Composable
private fun FolderPage(scan: Scan, folder: String, go: (String?) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val p = rememberPalette()
    val subs = remember(scan, folder) { StorageEngine.subfolders(scan, folder) }
    val files = remember(scan, folder) { scan.files.filter { it.folder == folder }.sortedByDescending { it.size } }
    var chosen by remember(folder) { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("st:tree")) {
            item {
                if (folder != scan.root) Link("↑ ..", "st:up") { go("folder:${folder.substringBeforeLast('/')}") }
                MetroText(bytes(scan.folders[folder] ?: 0L), size = 30.sp)
                val top = subs.filter { it.second > 0 }.take(12)
                if (top.size >= 2) Treemap(top.mapIndexed { i, s -> Triple(s.first.substringAfterLast('/'), s.second, p.parts[i % 4]) }, onClick = { go("folder:${top[it].first}") })
                Link(stringResource(R.string.stg_open_folder), "st:openfolder") { openInFiles(context, folder) }
                if (folder != scan.root) Link(stringResource(R.string.stg_exclude_folder), "st:excludefolder") {
                    StorageStore.setExcluded(context, folder, true)
                    go("folders")
                }
            }
            items(subs, key = { it.first }) { (path, size) -> FolderRow(scan, path, size, subs.first().second) { go("folder:$path") } }
            items(files, key = { it.path }) { e ->
                FileLine(e, scan.root, e.path in chosen, onClick = { chosen = if (e.path in chosen) chosen - e.path else chosen + e.path }, onLong = { FilesSupport.openWith(context, File(e.path)) })
            }
        }
        SelectionBar(files.filter { it.path in chosen }, scan.root) { chosen = emptySet(); onChanged() }
    }
}

/** Groups of copies or of look-alikes, the marked ones to be removed. */
@Composable
private fun Groups(scan: Scan, groups: List<List<Entry>>, verify: Boolean, onChanged: () -> Unit, note: String) {
    val context = LocalContext.current
    var chosen by remember(groups) { mutableStateOf(emptySet<String>()) }
    val all = remember(groups) { groups.flatten() }
    // Before the bar gets them, the copies are read whole; a copy that turns out to differ is not offered for delete.
    val checked by produceState<Set<String>?>(if (verify) null else chosen, chosen) {
        value = if (!verify) chosen else { value = null; withContext(Dispatchers.IO) { StorageEngine.sameContent(groups, chosen) } }
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("st:groups")) {
            item {
                PageNote(note)
                if (groups.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
                else {
                    MetroText(stringResource(R.string.stg_recoverable, bytes(groups.sumOf { StorageEngine.wasted(it) })), size = 17.sp, weight = FontWeight.Normal)
                    Link(stringResource(R.string.stg_keep_newest), "st:newest") { chosen = groups.flatMap { StorageEngine.extraCopies(it, true) }.mapTo(HashSet()) { it.path } }
                    Link(stringResource(R.string.stg_keep_oldest), "st:oldest") { chosen = groups.flatMap { StorageEngine.extraCopies(it, false) }.mapTo(HashSet()) { it.path } }
                }
            }
            groups.forEach { group ->
                item(key = "g:${group.first().path}") {
                    Heading(pluralStringResource(R.plurals.stg_copies, group.size, group.size, bytes(StorageEngine.wasted(group))))
                }
                items(group, key = { it.path }) { e ->
                    FileLine(e, scan.root, e.path in chosen, onClick = { chosen = if (e.path in chosen) chosen - e.path else chosen + e.path }, onLong = { FilesSupport.openWith(context, File(e.path)) })
                }
            }
        }
        val ready = checked
        if (ready == null) Looking() else SelectionBar(all.filter { it.path in ready }, scan.root) { chosen = emptySet(); onChanged() }
    }
}

@Composable
private fun Duplicates(scan: Scan, onChanged: () -> Unit) {
    val context = LocalContext.current
    val groups by produceState<List<List<Entry>>?>(null, scan) {
        value = withContext(Dispatchers.IO) {
            val excluded = StorageStore.excluded(context)
            StorageEngine.duplicates(scan.files.filter { !StorageEngine.excluded(it.path, excluded) }) { isActive }
        }
    }
    groups?.let { Groups(scan, it, verify = true, onChanged, stringResource(R.string.stg_dups_note)) } ?: Looking()
}

@Composable
private fun Similar(scan: Scan, onChanged: () -> Unit) {
    val groups by produceState<List<List<Entry>>?>(null, scan) { value = withContext(Dispatchers.IO) { StorageMedia.similar(scan.files) { isActive } } }
    groups?.let { Groups(scan, it, verify = false, onChanged, stringResource(R.string.stg_similar_note)) } ?: Looking()
}

@Composable
private fun EmptyFolders(scan: Scan, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    // The folders of Android and the standard ones stay, empty or not: apps expect to find them.
    val empty = remember(scan) {
        scan.emptyFolders.filter { val rel = shortPath(it, scan.root); !rel.startsWith("Android/") && rel != "Android" && '/' in rel }.sorted()
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            if (empty.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
            else MetroButton(pluralStringResource(R.plurals.stg_delete_empty, empty.size, empty.size), Modifier.testTag("st:deleteempty")) { asking = true }
        }
        items(empty, key = { it }) { MetroText(shortPath(it, scan.root), size = 15.sp, weight = FontWeight.Normal, modifier = Modifier.padding(vertical = 4.dp)) }
    }
    if (asking) ConfirmDialog(pluralStringResource(R.plurals.stg_delete_empty_ask, empty.size, empty.size), stringResource(R.string.stg_ok), {
        asking = false
        scope.launch { withContext(Dispatchers.IO) { StorageStore.deleteEmpty(context, empty) }; onChanged() }
    }, { asking = false })
}

@Composable
private fun Leftovers(scan: Scan, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val left = remember(scan) {
        val installed = context.packageManager.getInstalledPackages(0).mapTo(HashSet()) { it.packageName }
        StorageEngine.leftovers(scan, installed)
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageNote(stringResource(R.string.stg_leftovers_note))
            if (left.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
        }
        items(left, key = { it.first }) { (path, size) ->
            FileRow(shortPath(path, scan.root), bytes(size)) { asking = path to size }
        }
    }
    asking?.let { (path, size) ->
        ConfirmDialog(stringResource(R.string.stg_leftover_ask, shortPath(path, scan.root), bytes(size)), stringResource(R.string.stg_trash), {
            asking = null
            scope.launch { withContext(Dispatchers.IO) { StorageStore.trashFolder(context, path, size) }; onChanged() }
        }, { asking = null })
    }
}

private class Waiting(val trash: Long, val photos: Long, val caches: Map<OwnCache, Long>)

/** The trashes and the caches of MetroWin, and the doors to the other lists of things that can usually go. */
@Composable
private fun Cleanup(scan: Scan, go: (String?) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val options = LocalDsOptions.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var asking by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val waiting by produceState<Waiting?>(null, reload, scan) {
        value = withContext(Dispatchers.IO) {
            val photos = PhotoTrash(context)
            Waiting(StorageStore.trashBytes(context), photos.list().sumOf { photos.file(it).length() }, OwnCache.entries.associateWith { StorageStore.cacheBytes(context, it) })
        }
    }
    fun act(work: () -> Unit) = scope.launch { withContext(Dispatchers.IO) { work() }; reload++; onChanged() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val w = waiting
        if (w == null) { Skeleton(rows = 6); return@Column }
        Link(stringResource(R.string.stg_guide), "st:link:guide") { go("guide") }
        Heading(stringResource(R.string.stg_trashes))
        val emptyAsk = stringResource(R.string.stg_empty_trash_ask, bytes(w.trash))
        Link(stringResource(R.string.stg_empty_trash), "st:emptytrash", bytes(w.trash)) { if (w.trash > 0) asking = emptyAsk to { act { StorageStore.emptyTrash(context) } } }
        Link(stringResource(R.string.stg_photo_trash), "st:phototrash", bytes(w.photos)) {
            context.startActivity(Intent(context, com.metrowin.launcher.photos.PhotosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Heading(stringResource(R.string.stg_caches))
        OwnCache.entries.forEach { which ->
            val label = stringResource(when (which) { OwnCache.Store -> R.string.stg_cache_store; OwnCache.Maps -> R.string.stg_cache_maps; OwnCache.Launcher -> R.string.stg_cache_launcher })
            val size = w.caches[which] ?: 0L
            Link(label, "st:cache:${which.name}", bytes(size)) { if (size > 0) act { StorageStore.clearCache(context, which) } }
        }
        Heading(stringResource(R.string.stg_to_review))
        listOf(FileView.OldDownloads, FileView.UsedApks, FileView.Screenshots, FileView.Recordings, FileView.Videos, FileView.Images, FileView.OldForwards, FileView.Chat, FileView.Old).forEach { v ->
            Link(stringResource(v.title), "st:go:${v.id}") { go(v.id) }
        }
        listOf("dups" to R.string.dsx_duplicates, "similar" to R.string.stg_similar, "blurry" to R.string.stg_blurry, "empty" to R.string.stg_empty_folders, "leftover" to R.string.stg_leftovers).forEach { (id, label) ->
            Link(stringResource(label), "st:go:$id") { go(id) }
        }
        if (options[Opt.Cleanup]) MetroButton(stringResource(R.string.dsx_free_up), Modifier.padding(top = 12.dp).testTag("ds:cleanup")) { openStorageSettings(context) }
    }
    asking?.let { (text, run) -> ConfirmDialog(text, stringResource(R.string.stg_ok), { asking = null; run() }, { asking = null }) }
}

/** One suggestion of the guided clean: what it is and the files of it. */
private class Suggestion(val title: Int, val view: String, val files: List<Entry>) {
    val bytes = files.sumOf { it.size }
}

private val GOALS = listOf(1L, 2L, 5L, 10L)

/**
 * The guided clean: the suggestions, the heaviest first, and "free N GB": the launcher proposes what to take, safest first (installed apk
 * files, extra copies, old downloads, screen recordings, old screenshots), and nothing goes without a look and a yes.
 */
@Composable
private fun Guide(scan: Scan, onChanged: () -> Unit) {
    val context = LocalContext.current
    var goal by remember { mutableStateOf(0L) }
    var step by remember { mutableIntStateOf(0) }
    val found by produceState<List<Suggestion>?>(null, scan) {
        value = withContext(Dispatchers.IO) {
            val excluded = StorageStore.excluded(context)
            val files = scan.files.filter { !StorageEngine.excluded(it.path, excluded) }
            val now = System.currentTimeMillis()
            val kept = Scan(scan.root, scan.at, files, scan.folders, scan.emptyFolders)
            val copies = StorageEngine.duplicates(files) { isActive }
            val extras = copies.flatMap { StorageEngine.extraCopies(it, true) }
            val sure = StorageEngine.sameContent(copies, extras.mapTo(HashSet()) { it.path })
            listOf(
                Suggestion(R.string.stg_apks_installed, "apkinst", installedApks(context, FileView.UsedApks.pick(kept))),
                Suggestion(R.string.dsx_duplicates, "dups", extras.filter { it.path in sure }),
                Suggestion(R.string.stg_old_downloads, "olddl", FileView.OldDownloads.pick(kept).filter { StorageEngine.olderThan(it, 90, now) }),
                Suggestion(R.string.stg_recordings, "records", FileView.Recordings.pick(kept).filter { StorageEngine.olderThan(it, 30, now) }),
                Suggestion(R.string.stg_screenshots, "shots", FileView.Screenshots.pick(kept).filter { StorageEngine.olderThan(it, 90, now) }),
            )
        }
    }
    val all = found
    if (all == null) { Looking(); return }
    var chosen by remember(all, goal, step) {
        mutableStateOf(
            if (goal > 0) StorageEngine.plan(all.map { it.files }, goal * 1_000_000_000L) { it.size }.mapTo(HashSet()) { it.path } as Set<String>
            else emptySet(),
        )
    }
    // A step at a time, the heaviest first; with a goal, the whole proposal on one page.
    val cards = remember(all) { all.filter { it.files.isNotEmpty() }.sortedByDescending { it.bytes } }
    val shown = if (goal > 0) all.flatMap { it.files }.distinctBy { it.path }.filter { it.path in chosen } else cards.getOrNull(step)?.files.orEmpty()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("st:guide")) {
            item {
                Chips(listOf(0L) + GOALS, goal, { if (it == 0L) stringResource(R.string.stg_step_by_step) else stringResource(R.string.stg_free_goal, bytes(it * 1_000_000_000L)) }, "st:goal") { goal = it }
                if (goal == 0L) {
                    val card = cards.getOrNull(step)
                    if (card == null) PageNote(stringResource(R.string.stg_guide_done))
                    else {
                        Heading(stringResource(R.string.stg_step, step + 1, cards.size))
                        MetroText(stringResource(card.title), size = 22.sp)
                        MetroText(pluralStringResource(R.plurals.stg_files, card.files.size, card.files.size, bytes(card.bytes)), size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
                        Link(stringResource(R.string.stg_all), "st:takeall") { chosen = card.files.mapTo(HashSet()) { it.path } }
                        Link(stringResource(R.string.stg_next_step), "st:next") { step++ }
                    }
                } else {
                    MetroText(stringResource(R.string.stg_plan, bytes(shown.sumOf { it.size })), size = 17.sp, weight = FontWeight.Normal)
                    if (shown.sumOf { it.size } < goal * 1_000_000_000L) PageNote(stringResource(R.string.stg_plan_short))
                }
            }
            val listed = if (goal > 0) shown else shown.sortedByDescending { it.size }.take(200)
            items(listed, key = { it.path }) { e ->
                FileLine(e, scan.root, e.path in chosen, onClick = { chosen = if (e.path in chosen) chosen - e.path else chosen + e.path }, onLong = { FilesSupport.openWith(context, File(e.path)) })
            }
        }
        SelectionBar(shown.filter { it.path in chosen }, scan.root) { chosen = emptySet(); onChanged() }
    }
}

private val PERIODS = listOf(7, 30, 200)

/** A line over days; a touch says the value of the nearest day. */
@Composable
internal fun LineChart(points: List<Pair<Long, Long>>, color: androidx.compose.ui.graphics.Color, description: String) {
    val colors = LocalMetroColors.current
    var at by remember(points) { mutableIntStateOf(points.size - 1) }
    val low = points.minOf { it.second }
    val high = points.maxOf { it.second }
    val span = (high - low).coerceAtLeast(1L).toFloat()
    val first = points.first().first
    val days = (points.last().first - first).coerceAtLeast(1L).toFloat()
    Canvas(
        Modifier.fillMaxWidth().height(90.dp).background(colors.surface).semantics { contentDescription = description }
            .pointerInput(points) { detectTapGestures { tap -> at = points.indices.minBy { kotlin.math.abs((points[it].first - first) / days * size.width - tap.x) } } },
    ) {
        fun spot(i: Int) = Offset(
            (points[i].first - first) / days * size.width,
            size.height - 6.dp.toPx() - (size.height - 12.dp.toPx()) * (points[i].second - low) / span,
        )
        for (i in 1 until points.size) drawLine(color, spot(i - 1), spot(i), 2.dp.toPx())
        drawCircle(color, 5.dp.toPx(), spot(at.coerceIn(0, points.size - 1)))
    }
    val day = points[at.coerceIn(0, points.size - 1)]
    MetroText("${dayOf(day.first * StorageEngine.DAY)}: ${bytes(day.second)}", size = 14.sp, weight = FontWeight.Normal, color = colors.subtle)
}

/** Free space and each kind over time, what grew since a week ago, what was cleaned. */
@Composable
private fun StorageHistory() {
    val context = LocalContext.current
    val p = rememberPalette()
    var period by remember { mutableIntStateOf(30) }
    val today = remember { java.time.LocalDate.now().toEpochDay() }
    val log = remember { StorageStore.log(context) }
    val grown = remember {
        val scan = StorageStore.scan
        val before = StorageStore.weekBefore(context)
        if (scan == null || before.isEmpty()) emptyList() else StorageEngine.grown(before, StorageEngine.topFolders(scan)).take(8)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Chips(PERIODS, period, { pluralStringResource(R.plurals.stg_days, it, it) }, "st:period") { period = it }
        Heading(stringResource(R.string.dsx_free_trend))
        val free = DataHistory.free(context).filter { today - it.first < period }
        if (free.size < 2) PageNote(stringResource(R.string.dsx_free_trend_wait)) else LineChart(free, p.wifi, stringResource(R.string.dsx_free_trend))
        FileKind.entries.forEach { kind ->
            val points = StorageStore.kindHistory(context, kind).filter { today - it.first < period }
            if (points.size >= 2) {
                val name = stringResource(kindTitle(kind))
                Heading(name)
                LineChart(points, p.mobile, name)
            }
        }
        Heading(stringResource(R.string.stg_grown))
        if (grown.isEmpty()) PageNote(stringResource(R.string.stg_grown_none))
        grown.forEach { (path, bytes) -> InfoRow(path.substringAfterLast('/'), "+${bytes(bytes)}", small = true) }
        Heading(stringResource(R.string.stg_register))
        MetroText(stringResource(R.string.stg_freed, bytes(StorageStore.freed(context))), size = 17.sp, weight = FontWeight.Normal)
        if (log.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
        log.take(30).forEach {
            InfoRow(dayOf(it.at), pluralStringResource(if (it.trashed) R.plurals.stg_log_trash else R.plurals.stg_log_gone, it.count, it.count, bytes(it.bytes)), small = true)
        }
    }
}

internal fun kindTitle(kind: FileKind) = when (kind) {
    FileKind.Image -> R.string.ds_photos
    FileKind.Video -> R.string.ds_videos
    FileKind.Audio -> R.string.ds_music
    FileKind.Document -> R.string.stg_documents
    FileKind.Apk -> R.string.stg_apks
    FileKind.Archive -> R.string.stg_archives
    FileKind.Other -> R.string.ds_other
}

/** The notices and the cleaning done by itself: all off until switched on here. */
@Composable
private fun StorageWatchPage() {
    val context = LocalContext.current
    var changed by remember { mutableIntStateOf(0) }
    val notify = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        listOf(
            StorageWatch.LOW to R.string.stg_watch_low, StorageWatch.TRASH to R.string.stg_watch_trash,
            StorageWatch.MONTHLY to R.string.stg_watch_monthly, StorageWatch.AUTO to R.string.stg_watch_auto,
        ).forEach { (key, label) ->
            val on = remember(changed) { StorageStore.flag(context, key) }
            MetroToggle(stringResource(label), on, { value ->
                StorageStore.setFlag(context, key, value)
                changed++
                DataLimitWatch.schedule(context)
                if (value && Build.VERSION.SDK_INT >= 33 && !DataLimitWatch.canNotify(context)) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }, Modifier.testTag("st:watch:$key"))
        }
        Heading(stringResource(R.string.stg_low_below))
        val low = remember(changed) { StorageStore.int(context, StorageWatch.LOW_GB, 3) }
        Chips(listOf(1, 3, 5, 10), low, { bytes(it * 1_000_000_000L) }, "st:lowgb") { StorageStore.setInt(context, StorageWatch.LOW_GB, it); changed++ }
        Heading(stringResource(R.string.stg_excluded))
        val excluded = remember(changed) { StorageStore.excluded(context).sorted() }
        if (excluded.isEmpty()) PageNote(stringResource(R.string.stg_empty_list))
        excluded.forEach { path ->
            Link(shortPath(path, Environment.getExternalStorageDirectory().absolutePath), "st:included", stringResource(R.string.stg_unignore)) {
                StorageStore.setExcluded(context, path, false)
                changed++
            }
        }
    }
}
