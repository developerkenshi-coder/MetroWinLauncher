package com.metrowin.launcher.fdroid

import android.graphics.Bitmap
import com.metrowin.launcher.ui.components.describe
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pages of the page of an app as a pivot: big light titles, the one on show full and with a bar of the accent under it (FG47). */
@Composable
fun FdTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        labels.forEachIndexed { i, label ->
            Column(Modifier.testTag("fd:tab:$i").semantics { this.selected = i == selected; role = Role.Tab }.metroPress(onClick = { onSelect(i) }).heightIn(min = 48.dp).padding(top = 4.dp)) {
                MetroText(label, size = 20.sp, color = if (i == selected) colors.foreground else colors.subtle, maxLines = 1)
                Box(Modifier.padding(top = 2.dp).height(3.dp).fillMaxWidth().background(if (i == selected) accent else Color.Transparent))
            }
        }
    }
}

/** Size, version, last update and licence as four tiles, two by two (FG46). A fact the app does not have leaves no tile. */
@Composable
fun FdFactTiles(a: FdApp, now: Long) {
    val context = LocalContext.current
    val tiles = listOfNotNull(
        if (a.size > 0) R.string.fd_t_size to Formatter.formatShortFileSize(context, a.size) else null,
        if (a.versionName.isNotBlank()) R.string.fd_d_version to a.versionName + if (a.beta) " (beta)" else "" else null,
        if (a.updated > 0) R.string.fd_d_updated to agoText(a.updated, now) else null,
        if (a.license.isNotBlank()) R.string.fd_d_license to FdLicense.name(a.license) else null,
    )
    Column(Modifier.fillMaxWidth().testTag("fd:facts"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).fillMaxHeight().background(LocalMetroColors.current.subtle.copy(alpha = 0.12f)).padding(10.dp)) {
                        PageNote(stringResource(label))
                        MetroText(value, size = 20.sp, maxLines = 2, minScale = 0.6f)
                    }
                }
            }
        }
    }
}

/** The bar of a download: a band the width of the page in segments, lit as far as it has come, with how far and how fast written on it (FG45, FG64). */
@Composable
fun FdBand(job: FdJob, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val frac = (job.percent / 100f).coerceIn(0f, 1f)
    // Flat segments, the lit ones the colour of the accent, and the bytes and the speed written on them (FG64).
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.2f)).segmented(frac, accent).testTag("fd:job:bar")) {
        MetroText(jobText(job), size = 14.sp, weight = FontWeight.Normal, maxLines = 3, modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp, vertical = 8.dp).testTag("fd:job:text"))
    }
}

/**
 * The screenshots, when the user asked for them and touched "Show": a row that slides, with a sharp edge, and a little square under it for each
 * picture, the one in view full (FG48). A touch on one opens it over the whole screen (FG49). Nothing more is fetched than before.
 */
@Composable
fun FdShots(a: FdApp, store: FdStore) {
    if (!store.on(FdOption.Screenshots) || (a.shots.isEmpty() && a.feature.isEmpty())) return
    var on by rememberSaveable(a.id) { mutableStateOf(false) }
    if (!on) { MetroButton(stringResource(R.string.fd_shots_show), Modifier.fillMaxWidth().testTag("fd:shots")) { on = true }; return }
    val urls = listOfNotNull(a.feature.takeIf { it.isNotEmpty() }) + a.shots
    val state = rememberLazyListState()
    var open by rememberSaveable(a.id) { mutableStateOf(-1) }
    LazyRow(Modifier.fillMaxWidth().testTag("fd:shots:row"), state, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(urls) { i, u -> Picture(a.base + u, 260.dp, Modifier.metroPress(onClick = { open = i })) }
    }
    if (urls.size > 1) {
        val at by remember(state) { derivedStateOf { state.firstVisibleItemIndex } }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            urls.indices.forEach { i -> Box(Modifier.size(8.dp).background(if (i == at) LocalAccent.current else LocalMetroColors.current.subtle.copy(alpha = 0.4f))) }
        }
    }
    if (open >= 0) FdShotViewer(urls.map { a.base + it }, open) { open = -1 }
}

@Composable
private fun Picture(url: String, height: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, url) { value = withContext(Dispatchers.IO) { runCatching { FdImages.load(context, url, 1000, FdImages.MAX_PICTURE) }.getOrNull() } }
    val edge = Modifier.border(1.dp, LocalMetroColors.current.subtle.copy(alpha = 0.6f))
    bitmap?.let { Image(it.asImageBitmap(), null, modifier.height(height).then(edge)) } ?: Box(modifier.height(height).width(height / 2).background(LocalMetroColors.current.subtle.copy(alpha = 0.25f)).then(edge))
}

/**
 * A screenshot over the whole screen: two fingers zoom it, one finger moves it while it is zoomed, a swipe to the side goes to the next, and a
 * drag down closes it (FG49). It reads the picture the row already fetched.
 */
@Composable
fun FdShotViewer(urls: List<String>, start: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, urls.lastIndex)) { urls.size }
    var zoomed by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - pull / 900f).coerceIn(0.3f, 1f))).testTag("fd:viewer")
                .pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (pull > 220f) onClose() else pull = 0f }, onDragCancel = { pull = 0f }) { _, d -> if (!zoomed) pull = (pull + d).coerceAtLeast(0f) } },
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = pull }, userScrollEnabled = !zoomed) { page ->
                ZoomShot(urls[page]) { if (pager.currentPage == page) zoomed = it }
            }
            MetroText("✕", size = 28.sp, color = Color.White, maxLines = 1, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).testTag("fd:viewer:close").describe(stringResource(R.string.a11y_close)).metroPress(onClick = onClose).padding(12.dp))
            if (urls.size > 1) MetroText("${pager.currentPage + 1} / ${urls.size}", size = 14.sp, weight = FontWeight.Normal, color = Color.White, maxLines = 1, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }
}

@Composable
private fun ZoomShot(url: String, onZoom: (Boolean) -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, url) { value = withContext(Dispatchers.IO) { runCatching { FdImages.load(context, url, 2000, FdImages.MAX_PICTURE) }.getOrNull() } }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    bitmap?.let {
        Image(
            it.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                .pointerInput(Unit) {
                    // Two fingers, or one while it is zoomed, are taken here; one finger on a picture that is not zoomed is left to the pager and to the drag down.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2 || scale > 1f) {
                                scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                                offset = if (scale <= 1f) Offset.Zero else offset + event.calculatePan()
                                onZoom(scale > 1f)
                                event.changes.forEach { c -> if (c.positionChanged()) c.consume() }
                            }
                        } while (event.changes.any { c -> c.pressed })
                    }
                },
            contentScale = ContentScale.Fit,
        )
    }
}
