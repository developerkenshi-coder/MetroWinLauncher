package com.metrowin.launcher.photos

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors

private val SIDE = 24.dp

@Composable
private fun ScanFrame(title: String, tag: String, content: @Composable ColumnScope.() -> Unit) {
    MiniFrame {
        MetroText(title.lowercase(), size = 44.sp, modifier = Modifier.padding(start = SIDE, top = 8.dp, bottom = 8.dp).testTag(tag))
        content()
    }
}

/** The pictures that show the same scene (see [PerceptualHash]), found by a scan that is made on the phone and nothing of which leaves it. A long press picks, the bar moves the picked to the trash. */
@Composable
internal fun SimilarPage(photos: List<Photo>, scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onDelete: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val picked = remember(scanned, ctx.selection.ids) { scanned?.similar.orEmpty().flatten().filter { it.key in ctx.selection.ids } }
    BackHandler(enabled = ctx.selection.mode) { ctx.selection.clear() }
    ScanFrame(stringResource(R.string.hf_similar_title), "photos:similar") {
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroText(stringResource(R.string.hf_scan_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
            MetroButton(stringResource(if (scanned == null) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
        }
        when {
            scanned == null -> Unit
            scanned.similar.isEmpty() -> MetroText(stringResource(R.string.hf_similar_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
            else -> Column(Modifier.weight(1f)) {
                PhotoSections(
                    scanned.similar.mapIndexed { i, g -> GridSection("sim:$i", context.getString(R.string.hf_similar_group, g.size), g) }, "photos:similar:list", ctx,
                )
            }
        }
        if (ctx.selection.mode) {
            Notice(context.resources.getQuantityString(R.plurals.ph_selected, picked.size, picked.size), stringResource(R.string.ph_cancel), onAction = ctx.selection::clear)
            PhotoBar(listOf(BarItem(PhotoIcon.Trash, stringResource(R.string.pv_delete), tag = "photos:similar:delete") { onDelete(picked); ctx.selection.clear() }))
        }
    }
}

/** Where the pictures were taken: the squares of the map with their count, each opening its pictures and the map of the launcher. */
@Composable
internal fun PlacesPage(scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onAllow: () -> Unit) {
    val context = LocalContext.current
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val places = scanned?.places.orEmpty()
    val place = chosen?.let { places.getOrNull(it) }
    BackHandler(enabled = place != null) { chosen = null }
    val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
    ScanFrame(stringResource(R.string.hf_places_title), "photos:places") {
        if (place != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(coordinates(place.lat, place.lon), size = 22.sp, modifier = Modifier.weight(1f))
                MetroButton(stringResource(R.string.hf_open_map), Modifier.testTag("photos:places:map")) {
                    runCatching {
                        context.startActivity(
                            Intent(context, com.metrowin.launcher.maps.MapsActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "${place.lat},${place.lon}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            PhotoSections(listOf(GridSection("place", null, place.photos)), "photos:places:photos", ctx)
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetroText(stringResource(R.string.hf_places_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
                if (!allowed) MetroButton(stringResource(R.string.hf_places_allow), Modifier.testTag("photos:places:allow"), onClick = onAllow)
                MetroButton(stringResource(if (scanned == null) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
            }
            if (scanned != null && places.isEmpty()) MetroText(stringResource(R.string.hf_places_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("photos:places:list"), contentPadding = androidx.compose.foundation.layout.PaddingValues(SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(places.size, key = { "${places[it].lat},${places[it].lon}" }) { i ->
                    val p = places[i]
                    Row(Modifier.fillMaxWidth().metroPress(onClick = { chosen = i }).testTag("place:$i"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumb(p.photos.first(), Modifier.size(64.dp), ctx.prefs, fill = true)
                        Column(Modifier.weight(1f)) {
                            MetroText(coordinates(p.lat, p.lon), size = 18.sp, maxLines = 1)
                            MetroText(context.resources.getQuantityString(R.plurals.ph_count, p.photos.size, p.photos.size), size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pictures that are probably not worth keeping: blurry, too dark (a pocket, a finger on the lens) and burnt out, found by the same scan as the similar ones. The blurriest come first.
 * A long press picks and the bar deletes; "all to the limbo" puts the three groups in the limbo of the swipe cleanup, to be looked at one by one. Nothing is deleted by itself.
 */
@Composable
internal fun QualityPage(photos: List<Photo>, scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onDelete: (List<Photo>) -> Unit, onLimbo: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val groups = remember(scanned, photos) {
        val s = scanned ?: return@remember emptyList<Pair<Int, List<Photo>>>()
        val live = photos.filter { !it.video }
        fun by(rule: (Photo) -> Boolean) = live.filter(rule)
        listOf(
            R.string.hf_quality_blurry to by { PhotoQuality.blurry(s.sharp[it.key] ?: -1, s.luma[it.key] ?: -1) }.sortedBy { s.sharp[it.key] },
            R.string.hf_quality_dark to by { PhotoQuality.dark(s.luma[it.key] ?: -1) }.sortedBy { s.luma[it.key] },
            R.string.hf_quality_bright to by { PhotoQuality.bright(s.luma[it.key] ?: -1) }.sortedByDescending { s.luma[it.key] },
        ).filter { it.second.isNotEmpty() }
    }
    val all = remember(groups) { groups.flatMap { it.second } }
    val picked = remember(groups, ctx.selection.ids) { all.filter { it.key in ctx.selection.ids } }
    BackHandler(enabled = ctx.selection.mode) { ctx.selection.clear() }
    ScanFrame(stringResource(R.string.hf_quality_title), "photos:quality") {
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroText(stringResource(R.string.hf_quality_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
            MetroButton(stringResource(if (scanned == null || scanned.sharp.isEmpty()) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
            if (all.isNotEmpty()) MetroButton(stringResource(R.string.hf_quality_limbo, all.size), Modifier.testTag("photos:quality:limbo")) { onLimbo(all) }
        }
        when {
            scanned == null || scanned.sharp.isEmpty() -> Unit
            all.isEmpty() -> MetroText(stringResource(R.string.hf_quality_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
            else -> Column(Modifier.weight(1f)) {
                PhotoSections(groups.map { (label, list) -> GridSection("q:$label", context.getString(label, list.size), list) }, "photos:quality:list", ctx)
            }
        }
        if (ctx.selection.mode) {
            Notice(context.resources.getQuantityString(R.plurals.ph_selected, picked.size, picked.size), stringResource(R.string.ph_cancel), onAction = ctx.selection::clear)
            PhotoBar(listOf(BarItem(PhotoIcon.Trash, stringResource(R.string.pv_delete), tag = "photos:quality:delete") { onDelete(picked); ctx.selection.clear() }))
        }
    }
}

/** The places that were photographed again a year or more later: each shows the old and the new picture, and a touch opens them with a slider that wipes one over the other. */
@Composable
internal fun RevisitPage(scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onAllow: () -> Unit) {
    val context = LocalContext.current
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val revisits = remember(scanned) { PlaceTime.revisits(scanned?.located.orEmpty()) }
    val open = chosen?.let { revisits.getOrNull(it) }
    BackHandler(enabled = open != null) { chosen = null }
    val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (open != null) return BeforeAfter(open) { chosen = null }
    ScanFrame(stringResource(R.string.hf_revisit_title), "photos:revisit") {
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroText(stringResource(R.string.hf_revisit_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
            if (!allowed) MetroButton(stringResource(R.string.hf_places_allow), Modifier.testTag("photos:places:allow"), onClick = onAllow)
            MetroButton(stringResource(if (scanned == null) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
        }
        if (scanned != null && revisits.isEmpty()) MetroText(stringResource(R.string.hf_revisit_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("photos:revisit:list"), contentPadding = androidx.compose.foundation.layout.PaddingValues(SIDE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(revisits.size, key = { "${revisits[it].lat},${revisits[it].lon}" }) { i ->
                val r = revisits[i]
                Row(Modifier.fillMaxWidth().metroPress(onClick = { chosen = i }).testTag("revisit:$i"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(r.before, Modifier.size(72.dp), ctx.prefs, fill = true)
                    Thumb(r.after, Modifier.size(72.dp), ctx.prefs, fill = true)
                    Column(Modifier.weight(1f)) {
                        MetroText(context.resources.getQuantityString(R.plurals.hf_revisit_years, r.years, r.years), size = 18.sp, maxLines = 1)
                        MetroText("${PhotoLibrary.dayOf(r.before).year} · ${PhotoLibrary.dayOf(r.after).year}", size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The old picture and the new one of the same place, the new one wiped over the old by a handle that is dragged sideways. */
@Composable
private fun BeforeAfter(r: Revisit, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val before by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, r.before.id) { value = withContext(Dispatchers.IO) { decodeFull(context, r.before.id) } }
    val after by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, r.after.id) { value = withContext(Dispatchers.IO) { decodeFull(context, r.after.id) } }
    var at by remember { mutableStateOf(0.5f) }
    var width by remember { mutableStateOf(1f) }
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).testTag("photos:revisit:view")
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, drag -> change.consume(); at = (at + drag / width).coerceIn(0f, 1f) } },
    ) {
        before?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        after?.let { Image(it, null, Modifier.fillMaxSize().drawWithContent { clipRect(left = size.width * at) { this@drawWithContent.drawContent() } }, contentScale = ContentScale.Fit) }
        Box(Modifier.fillMaxHeight().width(3.dp).offset { androidx.compose.ui.unit.IntOffset((width * at).toInt() - 1, 0) }.background(androidx.compose.ui.graphics.Color.White))
        MetroText(PhotoLibrary.dayOf(r.before).year.toString(), size = 28.sp, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp).background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp))
        MetroText(PhotoLibrary.dayOf(r.after).year.toString(), size = 28.sp, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp))
    }
}
