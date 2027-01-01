package com.metrowin.launcher.datasense

import com.metrowin.launcher.ui.components.isWide
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.Lifecycle
import com.metrowin.launcher.files.FilesSupport
import com.metrowin.launcher.files.Place
import com.metrowin.launcher.ui.theme.LocalAccent
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.MemoryStats
import com.metrowin.launcher.data.UsageAccess
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** How old a reading may be before the page reads again by itself: one call to Android for each app is slow, and the list changes little. */
internal object ScanAge {
    const val MAX_MS = 60_000L

    /** True when a reading taken at [at] (0: never) is too old at [now] to be shown without reading again. */
    fun due(at: Long, now: Long = System.currentTimeMillis()): Boolean = at <= 0L || now - at >= MAX_MS
}

/**
 * The last readings of the page, kept while the app lives: they are shown at once when the page opens (even old ones), and read again in the background
 * when [ScanAge.due]. Each is the moment it was taken and what was read.
 */
private var sizesCache: Pair<Long, List<AppSize>>? = null
private var memoryCache: MemoryStats? = null

/** The screen of Android that frees space: the one of the storage manager, or the page of the storage settings. */
internal fun openStorageSettings(context: android.content.Context) {
    val manage = Intent(StorageManager.ACTION_MANAGE_STORAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(manage) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
internal fun StoragePage(reader: UsageReader, allowed: Boolean, refresh: Int, startView: String? = null) {
    val context = LocalContext.current
    val options = LocalDsOptions.current
    // What is being read now: the page shows the last readings and a thin bar while the new ones come, and never waits for them.
    var scanning by remember { mutableIntStateOf(0) }
    var view by rememberSaveable { mutableStateOf(startView?.ifEmpty { null }) }
    var changed by remember { mutableIntStateOf(0) }
    val memory by produceState<MemoryStats?>(memoryCache, refresh, allowed, changed) {
        scanning++
        try {
            value = withContext(Dispatchers.IO) { MemoryStats.read(context).also { m -> m?.let { DataHistory.recordFree(context, it.storage.freeBytes) } } }?.also { memoryCache = it }
        } finally { scanning-- }
    }
    val sizes by produceState<List<AppSize>?>(sizesCache?.second, refresh, allowed) {
        if (!allowed) { value = emptyList(); return@produceState }
        val kept = sizesCache
        if (kept != null && !ScanAge.due(kept.first) && refresh == 0) { value = kept.second; return@produceState }
        scanning++
        try {
            value = withContext(Dispatchers.IO) {
                reader.appSizes(active = { isActive }).also { if (it.isNotEmpty()) sizesCache = System.currentTimeMillis() to it }
            }
        } finally { scanning-- }
    }

    // The walk of a volume, asked for by hand; its result is kept between one opening and the next.
    val volumes = remember(refresh) { FilesSupport.storages(context) }
    var volume by rememberSaveable { mutableStateOf(volumes.first().file.absolutePath) }
    var access by remember { mutableStateOf(FilesSupport.hasAccess(context)) }
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access = FilesSupport.hasAccess(context) }
    var scan by remember { mutableStateOf<Scan?>(null) }
    var walking by remember { mutableStateOf(false) }
    var counted by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    fun analyse() {
        if (walking) return
        walking = true
        counted = 0
        job = scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { StorageStore.run(context, File(volume), { isActive }) { counted = it } }
                if (found != null) scan = found
            } finally { walking = false }
        }
    }
    LaunchedEffect(volume, access) {
        scan = withContext(Dispatchers.IO) { StorageStore.load(context, File(volume)) }
    }
    val onChanged = { scan = StorageStore.scan?.takeIf { it.root == volume } ?: scan; changed++; Unit }

    // The pages opened over this one, the last on top: back closes one at a time.
    val stack = view?.split('\n').orEmpty()
    fun go(next: String?) {
        val at = stack.indexOf(next)
        view = when {
            next == null -> stack.dropLast(1)
            at >= 0 -> stack.take(at + 1)
            else -> stack + next
        }.joinToString("\n").ifEmpty { null }
    }
    val open = stack.lastOrNull()
    if (open != null) {
        BackHandler { go(null) }
        StorageSubPage(open, scan, reader, memory, ::go, onChanged)
        return
    }
    val m = memory
    if (m == null) { Skeleton(rows = 5, chart = true); return }
    val top: @Composable () -> Unit = {
        StorageSummary(m, scanning > 0)
        ScanPanel(volumes, volume, { volume = it; scan = null }, access, scan, walking, counted, { analyse() }, { job?.cancel() })
        StorageMenu(m, sizes.orEmpty(), scan) { go(it) }
        if (!allowed) {
            PageNote(stringResource(R.string.dsx_sizes_need), Modifier.padding(top = 8.dp))
            MetroButton(stringResource(R.string.dsx_allow), Modifier.padding(top = 8.dp).testTag("ds:allow")) { UsageAccess.openSettings(context) }
        }
    }
    val detail: @Composable () -> Unit = { StorageParts(m, scan) { go(it) } }
    if (options[Opt.Wide] && isWide()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { top() }
            Column(Modifier.weight(1f).testTag("ds:storage").verticalScroll(rememberScrollState())) { detail() }
        }
    } else {
        Column(Modifier.fillMaxSize().testTag("ds:storage").verticalScroll(rememberScrollState())) { top(); detail() }
    }
}

/** Which volume, the button that walks it (with the count and the way to stop), and when it was last done. */
@Composable
private fun ScanPanel(
    volumes: List<Place>, volume: String, onVolume: (String) -> Unit, access: Boolean, scan: Scan?, walking: Boolean, counted: Int,
    onStart: () -> Unit, onStop: () -> Unit,
) {
    val context = LocalContext.current
    Heading(stringResource(R.string.stg_analysis))
    if (volumes.size > 1) {
        Chips(volumes.map { it.file.absolutePath }, volume, { path -> volumes.first { it.file.absolutePath == path }.name }, "st:volume", onVolume)
    }
    volumes.filter { it.removable }.forEach { place ->
        val free = runCatching { StatFs(place.file.absolutePath).let { it.availableBytes to it.totalBytes } }.getOrNull()
        if (free != null) InfoRow(place.name, stringResource(R.string.ds_of_total, bytes(free.second), bytes(free.first)), small = true)
    }
    if (!access) {
        PageNote(stringResource(R.string.stg_need_access))
        MetroButton(stringResource(R.string.dsx_allow), Modifier.testTag("st:access")) { FilesSupport.openAccessSettings(context) }
        return
    }
    if (walking) {
        PageNote(stringResource(R.string.stg_scanning, counted))
        com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth())
        MetroButton(stringResource(R.string.stg_stop), Modifier.testTag("st:stop"), onClick = onStop)
    } else {
        MetroButton(stringResource(if (scan == null) R.string.stg_analyse else R.string.stg_analyse_again), Modifier.testTag("st:scan"), onClick = onStart)
        scan?.let { PageNote(stringResource(R.string.stg_last_scan, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(it.at)))) }
    }
}

/** One of the four doors of the page: a big name and, under it, what is behind. */
@Composable
private fun MenuEntry(title: String, detail: String, tag: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag(tag).metroPress(onClick = onClick).padding(vertical = 8.dp)) {
        MetroText(title, size = 30.sp, weight = FontWeight.Light, color = LocalAccent.current, maxLines = 1, minScale = 0.7f)
        MetroText(detail, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 2)
    }
}

@Composable
private fun StorageMenu(m: MemoryStats, sizes: List<AppSize>, scan: Scan?, go: (String) -> Unit) {
    val context = LocalContext.current
    // What could go now without losing anything of the user's: caches, the trash and the apk files already installed.
    val free by produceState<Long?>(null, scan, m) {
        value = if (scan == null) null else withContext(Dispatchers.IO) {
            sizes.sumOf { it.cache } + StorageStore.trashBytes(context) + installedApks(context, FileView.UsedApks.pick(scan)).sumOf { it.size }
        }
    }
    Column(Modifier.padding(top = 14.dp)) {
        val can = free?.takeIf { it > 0 }
        MenuEntry(stringResource(R.string.stg_menu_clean), if (can != null) stringResource(R.string.stg_free_now, bytes(can)) else stringResource(R.string.stg_menu_clean_sub), "st:menu:clean") { go("clean") }
        MenuEntry(stringResource(R.string.stg_menu_files), stringResource(R.string.stg_menu_files_sub), "st:menu:files") { go("files") }
        MenuEntry(stringResource(R.string.ds_apps), stringResource(R.string.stg_menu_apps_sub), "st:menu:apps") { go("apps") }
        MenuEntry(stringResource(R.string.stg_menu_more), stringResource(R.string.stg_menu_more_sub), "st:menu:more") { go("more") }
    }
}

/** One part of the storage: its name, its bytes, its colour and the list a touch opens (null: nothing to list). */
private class Part(val name: Int, val size: Long?, val color: androidx.compose.ui.graphics.Color, val view: String?)

@Composable
private fun StorageSummary(m: MemoryStats, scanning: Boolean) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val total = m.storage.totalBytes
    // The readings of the last time are on the page; this line says that newer ones are coming.
    if (scanning) com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("ds:scanning"))
    MetroText(bytes(m.used), size = 40.sp, maxLines = 1, minScale = 0.6f, modifier = Modifier.testTag("ds:used"))
    MetroText(stringResource(R.string.ds_of_total, bytes(total), bytes(m.storage.freeBytes)), size = 16.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2)
    if (m.storage.freeBytes * 10 < total) {
        MetroText(stringResource(R.string.stg_almost_full), size = 17.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, modifier = Modifier.padding(top = 6.dp).testTag("st:low"))
    }
    remember(m) { StorageEngine.daysToFull(DataHistory.free(context).takeLast(60)) }?.let { PageNote(pluralStringResource(R.plurals.stg_full_in, it, it)) }
}

/** What the used space is made of: the chart and one row for each kind, which opens its list. */
@Composable
private fun StorageParts(m: MemoryStats, scan: Scan?, go: (String) -> Unit) {
    val options = LocalDsOptions.current
    val colors = LocalMetroColors.current
    val p = rememberPalette()
    // With a walk of the storage the kinds come from the files themselves, and what is left is the system.
    val onPhone = scan?.takeIf { it.root == Environment.getExternalStorageDirectory().absolutePath }
    val kinds = remember(onPhone) { onPhone?.let { StorageEngine.bytesByKind(it.files) } }
    val parts = if (kinds == null) listOf(
        Part(R.string.ds_apps, m.apps, p.parts[0], "apps"), Part(R.string.ds_photos, m.photos, p.parts[1], "image"),
        Part(R.string.ds_videos, m.videos, p.parts[2], "video"), Part(R.string.ds_music, m.music, p.parts[3], "audio"),
        Part(R.string.ds_other, m.other, p.parts[4], null),
    ) else {
        fun of(kind: FileKind) = kinds[kind] ?: 0L
        listOf(
            Part(R.string.ds_apps, m.apps, p.parts[0], "apps"), Part(R.string.ds_photos, of(FileKind.Image), p.parts[1], "image"),
            Part(R.string.ds_videos, of(FileKind.Video), p.parts[2], "video"), Part(R.string.ds_music, of(FileKind.Audio), p.parts[3], "audio"),
            Part(R.string.stg_documents, of(FileKind.Document), p.parts[0].copy(alpha = 0.6f), "docs"),
            Part(R.string.stg_apks, of(FileKind.Apk), p.parts[1].copy(alpha = 0.6f), "apk"),
            Part(R.string.stg_archives, of(FileKind.Archive), p.parts[2].copy(alpha = 0.6f), "archive"),
            Part(R.string.ds_other, of(FileKind.Other), p.parts[3].copy(alpha = 0.6f), "other"),
            Part(R.string.stg_system, (m.used - (m.apps ?: 0L) - kinds.values.sum()).coerceAtLeast(0L), p.parts[4], null),
        )
    }
    val total = m.storage.totalBytes
    Column(Modifier.padding(top = 12.dp)) {
        if (options[Opt.Chart]) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center) {
                val shares = parts.map { DataPeriods.share(it.size ?: 0L, total) to it.color }
                Donut(
                    shares, "${m.storage.usedPercent}%", stringResource(R.string.dsx_donut_desc, m.storage.usedPercent),
                    onSlice = { i -> parts[i].view?.let(go) },
                )
            }
        } else {
            Canvas(Modifier.fillMaxWidth().height(22.dp).padding(vertical = 6.dp).background(colors.surface)) {
                var x = 0f
                parts.forEach { part ->
                    val w = this.size.width * DataPeriods.share(part.size ?: 0L, total)
                    drawRect(part.color, Offset(x, 0f), Size(w, this.size.height))
                    x += w
                }
            }
        }
        parts.forEach { part ->
            Row(
                Modifier.fillMaxWidth().testTag("st:part:${part.view}").then(if (part.view != null) Modifier.metroPress(onClick = { go(part.view) }) else Modifier).padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(14.dp).background(part.color))
                MetroText(stringResource(part.name), size = 18.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                // A kind the phone would not measure (no permission) is shown as a dash, not as nothing.
                MetroText(part.size?.let { "${bytes(it)} · ${(DataPeriods.share(it, total) * 100).toInt()}%" } ?: "—", size = 17.sp, weight = FontWeight.Normal, color = colors.subtle)
            }
        }
        if (kinds != null) PageNote(stringResource(R.string.stg_system_note))
        PageNote(stringResource(R.string.stg_uncounted))
    }
}

/** The totals as text and, after a walk, the biggest files as CSV; any app can take it. */
internal fun shareStorage(context: android.content.Context, m: MemoryStats, scan: Scan?) {
    val text = buildString {
        append(context.getString(R.string.ds_storage)).append(": ").append(bytes(m.used)).append(" / ").append(bytes(m.storage.totalBytes)).append('\n')
        if (scan != null) {
            StorageEngine.bytesByKind(scan.files).forEach { (kind, size) -> append(context.getString(kindTitle(kind))).append(": ").append(bytes(size)).append('\n') }
            append('\n').append(StorageEngine.csv(scan.files, 100))
        }
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, "Storage Sense")
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
internal fun FileRow(name: String, size: String, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    Row(Modifier.fillMaxWidth().metroPress(onClick = onClick).padding(vertical = 4.dp)) {
        MetroText(name, size = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
        MetroText(size, size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(start = 8.dp))
    }
}
