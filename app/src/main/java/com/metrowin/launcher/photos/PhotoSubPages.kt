package com.metrowin.launcher.photos

import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SIDE = 24.dp

/** The frame of a page that takes the place of the hub: a big title as the pages of the other apps have. */
@Composable
private fun SubFrame(title: String, tag: String, content: @Composable ColumnScope.() -> Unit) {
    MiniFrame {
        MetroText(title.lowercase(), size = 44.sp, modifier = Modifier.padding(start = SIDE, top = 8.dp, bottom = 8.dp).testTag(tag))
        content()
    }
}

/** A square that is ticked or not. */
@Composable
private fun Tick(on: Boolean, enabled: Boolean = true) {
    val colors = LocalMetroColors.current
    Box(
        Modifier.size(26.dp).border(2.dp, if (enabled) colors.foreground else colors.inactive).background(if (on) LocalAccent.current.copy(alpha = if (enabled) 1f else 0.5f) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) { if (on) PhotoIconView(PhotoIcon.Check, size = 18.dp, color = Color.White) }
}

private fun sizeLine(context: android.content.Context, folder: Folder): String {
    val r = context.resources
    val parts = buildList {
        if (folder.images > 0) add(r.getQuantityString(R.plurals.ph_count, folder.images, folder.images))
        if (folder.videos > 0) add(r.getQuantityString(R.plurals.hf_videos_count, folder.videos, folder.videos))
        add(Formatter.formatShortFileSize(context, folder.bytes))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun sourceLine(source: SourceInfo): String {
    val kind = when (source.kind) {
        SourceInfo.Kind.Camera -> stringResource(R.string.hf_src_camera)
        SourceInfo.Kind.Screenshots -> stringResource(R.string.hf_src_screenshots)
        SourceInfo.Kind.Downloads -> stringResource(R.string.hf_src_downloads)
        SourceInfo.Kind.App -> null
        SourceInfo.Kind.Other -> stringResource(R.string.hf_src_other)
    }
    return when {
        source.app != null && kind != null -> "$kind · ${source.app}"
        source.app != null -> stringResource(R.string.hf_from_app, source.app)
        else -> kind.orEmpty()
    }
}

/**
 * Import of albums that exist in other apps. Each folder of the phone that holds pictures is listed with the app it comes from (a guess, see [SourceApps]), its cover, its count and its
 * size, and ticked to become an album of the hub: it then follows the folder, or with [copy] holds copies. The albums that live only in the cloud of Google Photos have no files on the phone
 * and no way to be listed; the page says so and offers the system picker.
 */
@Composable
internal fun ImportPage(
    photos: List<Photo>, imported: Set<String>, partial: Boolean, prefs: PhotoPrefs, onSelectMore: () -> Unit, onCloud: () -> Unit, onImport: (List<Folder>, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val folders = remember(photos) { Folders.list(photos) }
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var copy by rememberSaveable { mutableStateOf(false) }
    SubFrame(stringResource(R.string.hf_import_title), "photos:import") {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("photos:import:list"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "intro") { MetroText(stringResource(R.string.hf_import_intro), size = 16.sp, color = LocalMetroColors.current.subtle) }
            if (partial) item(key = "partial") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroText(stringResource(R.string.hf_import_partial), size = 16.sp)
                    MetroButton(stringResource(R.string.ph_partial_more), Modifier.testTag("photos:import:more"), onClick = onSelectMore)
                }
            }
            item(key = "cloud") {
                Column(Modifier.fillMaxWidth().background(LocalMetroColors.current.surface).padding(12.dp).testTag("photos:import:cloud"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroText(stringResource(R.string.hf_cloud_title), size = 18.sp, weight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    MetroText(stringResource(R.string.hf_cloud_note), size = 15.sp, color = LocalMetroColors.current.subtle)
                    MetroButton(stringResource(R.string.hf_cloud_pick), onClick = onCloud)
                }
            }
            if (folders.isEmpty()) item(key = "none") { MetroText(stringResource(R.string.hf_import_none), size = 18.sp, color = LocalMetroColors.current.subtle) }
            items(folders, key = { it.key }) { folder ->
                val done = folder.key in imported
                val on = folder.key in picked
                Row(
                    Modifier.fillMaxWidth().featherIn(0, folder.key).metroPress(onClick = { if (!done) picked = if (on) picked - folder.key else picked + folder.key })
                        .semantics { selected = on || done }.testTag("import:${folder.key}"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(folder.cover, Modifier.size(64.dp), prefs, fill = true)
                    Column(Modifier.weight(1f)) {
                        MetroText(folder.name.ifEmpty { stringResource(R.string.photos_other) }, size = 18.sp, maxLines = 1)
                        MetroText(sourceLine(folder.source), size = 14.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, color = LocalAccent.current, maxLines = 1)
                        MetroText(sizeLine(context, folder), size = 13.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
                        MetroText(if (done) stringResource(R.string.hf_import_done) else folder.path, size = 12.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
                    }
                    Tick(on || done, enabled = !done)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroToggle(stringResource(R.string.hf_import_copy), copy, { copy = it }, Modifier.testTag("photos:import:copy"))
            if (picked.isEmpty()) MetroText(stringResource(R.string.hf_import_pick_some), size = 14.sp, color = LocalMetroColors.current.subtle)
            else MetroButton(context.resources.getQuantityString(R.plurals.hf_import_n, picked.size, picked.size), Modifier.testTag("photos:import:go")) {
                onImport(folders.filter { it.key in picked }, copy)
                picked = emptySet()
            }
        }
    }
}

/** The folders the hub does not scan: a switch for each folder found, and for the ones left out that hold nothing now. */
@Composable
internal fun FoldersPage(photos: List<Photo>, excluded: Set<String>, onToggle: (String, Boolean) -> Unit) {
    val folders = remember(photos) { Folders.list(photos) }
    val gone = remember(folders, excluded) { excluded - folders.map { it.key }.toSet() }
    SubFrame(stringResource(R.string.hf_folders_title), "photos:folders") {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "intro") { MetroText(stringResource(R.string.hf_folders_intro), size = 16.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(bottom = 6.dp)) }
            items(folders, key = { it.key }) { folder ->
                MetroToggle(
                    "${folder.name.ifEmpty { stringResource(R.string.photos_other) }} (${folder.count})", folder.key !in excluded, { onToggle(folder.key, !it) },
                    Modifier.testTag("folder:${folder.key}"),
                )
            }
            items(gone.toList().sorted(), key = { "gone:$it" }) { key -> MetroToggle(key.substringAfter(':').ifEmpty { key }, false, { onToggle(key, !it) }) }
        }
    }
}

private fun decodeFile(file: java.io.File, px: Int) = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

/** The trash of the hub: what was deleted, with the days left, to be put back or deleted for good. */
@Composable
internal fun TrashPage(hub: PhotoHub, now: Long = System.currentTimeMillis()) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val entries = hub.trash
    var find by rememberSaveable { mutableStateOf("") }
    val listed = entries.filter { it.name.contains(find.trim(), ignoreCase = true) }
    val chosen = entries.filter { it.id in picked }
    BackHandler(enabled = picked.isNotEmpty()) { picked = emptySet() }
    Box(Modifier.fillMaxSize()) {
        SubFrame(stringResource(R.string.hf_trash_title), "photos:trash") {
            MetroText(stringResource(R.string.hf_trash_info, TrashPolicy.DAYS), size = 16.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(horizontal = SIDE, vertical = 4.dp))
            if (entries.size > 12) com.metrowin.launcher.ui.components.MetroTextField(find, { find = it }, stringResource(R.string.ph_search_hint), Modifier.padding(horizontal = SIDE, vertical = 4.dp).testTag("photos:trash:search"))
            if (entries.isEmpty()) EmptyNote("photos:trash:empty", stringResource(R.string.hf_trash_empty))
            else LazyVerticalGrid(
                GridCells.Adaptive(104.dp), Modifier.weight(1f).fillMaxWidth().testTag("photos:trash:grid"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                gridItems(listed, key = { it.id }) { entry ->
                    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry.id) {
                        value = if (entry.video) null else withContext(Dispatchers.IO) { decodeFile(hub.trashStore.file(entry), 256) }?.asImageBitmap()
                    }
                    val on = entry.id in picked
                    val left = TrashPolicy.daysLeft(entry, now)
                    Box(
                        Modifier.aspectRatio(1f).background(LocalMetroColors.current.surface)
                            .metroPress(onClick = { picked = if (on) picked - entry.id else picked + entry.id }, onLongClick = { picked = picked + entry.id })
                            .semantics { selected = on; contentDescription = entry.name }.testTag("trash:${entry.id}"),
                    ) {
                        bitmap?.let { Image(it, null, Modifier.fillMaxSize().clipToBounds(), contentScale = ContentScale.Crop) }
                        if (entry.video) PhotoIconView(PhotoIcon.Play, Modifier.align(Alignment.Center), 32.dp)
                        MetroText(context.resources.getQuantityString(R.plurals.hf_days_left, left, left), size = 11.sp, color = Color.White, modifier = Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 4.dp, vertical = 1.dp))
                        if (on) {
                            Box(Modifier.fillMaxSize().background(LocalAccent.current.copy(alpha = 0.35f)).border(3.dp, LocalAccent.current))
                            PhotoIconView(PhotoIcon.Check, Modifier.align(Alignment.TopEnd).padding(4.dp), 18.dp, Color.White)
                        }
                    }
                }
            }
            PhotoBar(
                buildList {
                    if (chosen.isNotEmpty()) {
                        add(BarItem(PhotoIcon.Restore, stringResource(R.string.hf_restore), tag = "photos:trash:restore") { hub.restore(chosen); picked = emptySet() })
                        add(BarItem(PhotoIcon.Trash, stringResource(R.string.hf_delete_forever), tag = "photos:trash:delete") { asking = "selected" })
                    } else if (entries.isNotEmpty()) {
                        add(BarItem(PhotoIcon.Select, stringResource(R.string.hf_select_all), tag = "photos:trash:all") { picked = listed.map { it.id }.toSet() })
                        add(BarItem(PhotoIcon.Trash, stringResource(R.string.hf_empty_trash), tag = "photos:trash:empty-all") { asking = "all" })
                    }
                },
            )
        }
        asking?.let { what ->
            val list = if (what == "all") entries else chosen
            ConfirmBox(context.resources.getQuantityString(R.plurals.hf_confirm_forever, list.size, list.size) + " (" + android.text.format.Formatter.formatShortFileSize(context, list.sumOf { it.bytes }) + ")", stringResource(R.string.hf_delete_forever), { hub.deleteForGood(list); picked = emptySet(); asking = null }, { asking = null })
        }
    }
}

@Composable
private fun VaultThumb(hub: PhotoHub, entry: VaultEntry, modifier: Modifier) {
    val ready = hub.vault.state
    val bitmap by produceState(VaultShots.get(entry.id), entry.id, ready != null) {
        if (value == null && ready != null) value = withContext(Dispatchers.IO) { hub.vaultStore.thumb(ready, entry, 256) }?.also { VaultShots.put(entry.id, it) }
    }
    Box(modifier.clipToBounds().background(LocalMetroColors.current.surface)) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (entry.video) PhotoIconView(PhotoIcon.Play, Modifier.align(Alignment.Center), 32.dp)
    }
}

/**
 * One picture, fitted to the screen. A pinch zooms about the fingers, a drag moves it when it is zoomed, a double tap zooms in about the touch and out again. The picture can never be moved
 * further than its own edges (the same limits as the viewer of the hub): beyond them there is only black. One finger on a picture at its own size is left to the pager around it.
 * [onZoomed] tells that pager to let go of the swipe.
 */
@Composable
internal fun ZoomImage(bitmap: androidx.compose.ui.graphics.ImageBitmap?, description: String, onZoomed: (Boolean) -> Unit = {}) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    fun clamp(o: Offset, s: Float): Offset {
        val (w, h) = fitSize(bitmap?.width?.toFloat() ?: 0f, bitmap?.height?.toFloat() ?: 0f, box.width.toFloat(), box.height.toFloat())
        val x = panLimit(box.width.toFloat(), w, s)
        val y = panLimit(box.height.toFloat(), h, s)
        return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
    }
    fun set(s: Float, o: Offset) {
        if (!s.isFinite() || !o.isSpecified || !o.x.isFinite() || !o.y.isFinite()) return
        scale = s
        offset = if (s <= 1.001f) Offset.Zero else clamp(o, s)
        onZoomed(s > 1.001f)
    }
    // A new picture starts at its own size.
    androidx.compose.runtime.LaunchedEffect(bitmap) { set(1f, Offset.Zero) }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { box = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (event.changes.size > 1 || scale > 1.001f) {
                            // The event of the finger that is lifted has no centre (Offset.Unspecified): it is not a move.
                            val centre = event.calculateCentroid(useCurrent = false)
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (centre.isSpecified && zoom.isFinite() && pan.isSpecified) {
                                val next = (scale * zoom).coerceIn(1f, 6f)
                                set(next, zoomAbout(offset, centre - Offset(size.width / 2f, size.height / 2f), scale, next) + pan)
                            }
                            event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { at ->
                        if (scale > 1.01f) set(1f, Offset.Zero)
                        else set(2.5f, zoomAbout(Offset.Zero, at - Offset(size.width / 2f, size.height / 2f), 1f, 2.5f))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { Image(it, description, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }, contentScale = ContentScale.Fit) }
    }
}

/** One sealed picture opened whole, in memory only. */
@Composable
private fun VaultFull(hub: PhotoHub, entry: VaultEntry, onZoomed: (Boolean) -> Unit) {
    val ready = hub.vault.state
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry.id) {
        value = ready?.let { state ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    hub.vaultStore.stream(state, entry).use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
                    hub.vaultStore.stream(state, entry).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                }.getOrNull()
            }
        }?.asImageBitmap()
    }
    ZoomImage(bitmap, entry.name, onZoomed)
}

/** The private zone: shut until the lock screen of the phone says yes; then the sealed pictures and videos, to look at, put back in the gallery or delete. */
@Composable
internal fun VaultPage(hub: PhotoHub, onUnlock: () -> Unit, onShoot: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val session = hub.vault
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var viewing by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    val entries = hub.vaultEntries.sortedByDescending { it.takenAt }
    val chosen = entries.filter { it.id in picked }
    BackHandler(enabled = picked.isNotEmpty() && viewing == null) { picked = emptySet() }
    Box(Modifier.fillMaxSize()) {
        SubFrame(stringResource(R.string.hf_vault_title), "photos:vault") {
            if (!session.open) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PhotoIconView(PhotoIcon.Lock, size = 72.dp, color = LocalMetroColors.current.subtle)
                    MetroText(stringResource(R.string.hf_vault_intro), size = 18.sp)
                    when (hub.vaultProblem) {
                        PhotoVault.State.Lost -> MetroText(stringResource(R.string.hf_vault_lost), size = 16.sp, color = com.metrowin.launcher.ui.theme.Danger, modifier = Modifier.testTag("photos:vault:lost"))
                        PhotoVault.State.Unavailable -> MetroText(stringResource(R.string.hf_vault_unavailable), size = 16.sp, color = com.metrowin.launcher.ui.theme.Danger)
                        else -> Unit
                    }
                    if (!VaultAuth.available(context)) MetroText(stringResource(R.string.hf_vault_no_lock), size = 16.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.testTag("photos:vault:nolock"))
                    else MetroButton(stringResource(R.string.hf_vault_unlock), Modifier.testTag("photos:vault:unlock"), onClick = onUnlock)
                    MetroText(stringResource(R.string.hf_vault_note), size = 14.sp, color = LocalMetroColors.current.subtle)
                }
            } else {
                if (entries.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PhotoIconView(PhotoIcon.Lock, size = 72.dp, color = LocalMetroColors.current.subtle)
                    MetroText(stringResource(R.string.hf_vault_empty), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.testTag("photos:vault:empty"))
                } else LazyVerticalGrid(
                    GridCells.Adaptive(104.dp), Modifier.weight(1f).fillMaxWidth().testTag("photos:vault:grid"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    gridItems(entries, key = { it.id }) { entry ->
                        val on = entry.id in picked
                        Box(
                            Modifier.aspectRatio(1f).metroPress(
                                onClick = { if (picked.isNotEmpty()) picked = if (on) picked - entry.id else picked + entry.id else if (entry.video) hub.playFromVault(entry) else viewing = entry.id },
                                onLongClick = { picked = picked + entry.id },
                            ).semantics { selected = on; contentDescription = entry.name }.testTag("vault:${entry.id}"),
                        ) {
                            VaultThumb(hub, entry, Modifier.fillMaxSize())
                            if (on) {
                                Box(Modifier.fillMaxSize().background(LocalAccent.current.copy(alpha = 0.35f)).border(3.dp, LocalAccent.current))
                                PhotoIconView(PhotoIcon.Check, Modifier.align(Alignment.TopEnd).padding(4.dp), 18.dp, Color.White)
                            }
                        }
                    }
                }
                PhotoBar(
                    buildList {
                        if (chosen.isNotEmpty()) {
                            add(BarItem(PhotoIcon.Restore, stringResource(R.string.hf_restore), tag = "photos:vault:restore") { hub.restoreFromVault(chosen); picked = emptySet() })
                            add(BarItem(PhotoIcon.Trash, stringResource(R.string.hf_delete_forever), tag = "photos:vault:delete") { asking = "selected" })
                        }
                        if (chosen.isEmpty()) {
                            add(BarItem(PhotoIcon.Add, stringResource(R.string.hf_shoot_photo), tag = "photos:vault:shoot-photo") { onShoot(false) })
                            add(BarItem(PhotoIcon.Play, stringResource(R.string.hf_shoot_video), tag = "photos:vault:shoot-video") { onShoot(true) })
                        }
                        add(BarItem(PhotoIcon.Lock, stringResource(R.string.hf_vault_lock_now), tag = "photos:vault:lock") { picked = emptySet(); viewing = null; hub.lock() })
                    },
                )
            }
        }
        val open = entries.filter { !it.video }
        val start = open.indexOfFirst { it.id == viewing }
        if (viewing != null && start >= 0 && session.open) {
            BackHandler { viewing = null }
            val pager = rememberPagerState(start) { open.size }
            var zoomed by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize().background(Color.Black).testTag("photos:vault:viewer")) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { open[it].id }) { page -> VaultFull(hub, open[page]) { zoomed = it } }
                PhotoBar(
                    listOf(
                        BarItem(PhotoIcon.Restore, stringResource(R.string.hf_restore)) { val e = open[pager.currentPage]; viewing = null; hub.restoreFromVault(listOf(e)) },
                        BarItem(PhotoIcon.Trash, stringResource(R.string.hf_delete_forever)) { picked = setOf(open[pager.currentPage].id); asking = "selected" },
                    ),
                    Modifier.align(Alignment.BottomCenter), veil = 0.7f,
                )
            }
        }
        asking?.let {
            ConfirmBox(context.resources.getQuantityString(R.plurals.hf_confirm_forever, chosen.size, chosen.size), stringResource(R.string.hf_delete_forever), { hub.deleteFromVault(chosen); picked = emptySet(); viewing = null; asking = null }, { asking = null })
        }
    }
}
