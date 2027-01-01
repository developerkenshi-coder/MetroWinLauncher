package com.metrowin.launcher.player

import android.graphics.Bitmap
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

// The panels and small pieces of the video screen that came with the second round of its features (subtitle look and delay, file information,
// bookmarks, the picture under the bar). Kept out of PlayerScreen so that one stays about the touch and the controls.

/** The look of the subtitles: written to the preferences at each change, read by the screen. */
internal class SubLook(private val prefs: PlayerPrefs) {
    var size by mutableIntStateOf(prefs.subSize); private set
    var color by mutableIntStateOf(prefs.subColor); private set
    var back by mutableIntStateOf(prefs.subBack); private set
    var outline by mutableStateOf(prefs.subOutline); private set

    fun nextSize() { size = cycle(size, SUB_SIZES.size); prefs.subSize = size }
    fun nextColor() { color = cycle(color, SUB_COLORS.size); prefs.subColor = color }
    fun nextBack() { back = cycle(back, SUB_BACKS.size); prefs.subBack = back }
    fun toggleOutline() { outline = !outline; prefs.subOutline = outline }
}

/** One subtitle line in the look the user chose: its size and colour, an outline (a dark halo) and a background of three strengths. */
@Composable
internal fun SubtitleText(line: String, look: SubLook, modifier: Modifier = Modifier) {
    val style = TextStyle(
        color = Color(SUB_COLORS[look.color]), fontSize = SUB_SIZES[look.size].sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
        shadow = if (look.outline) Shadow(Color.Black, Offset(0f, 0f), 8f) else null,
    )
    Box(modifier.background(Color.Black.copy(alpha = SUB_BACKS[look.back])).padding(horizontal = 10.dp, vertical = 4.dp)) { BasicText(line, style = style) }
}

private val DELAY_TEXT = DELAY_STEPS.map { delayLabel(it) }

@Composable
internal fun SubtitleOptionsPanel(look: SubLook, delay: Long, onDelay: (Long) -> Unit, onClose: () -> Unit) {
    val colors = listOf(R.string.pl_color_white, R.string.pl_color_yellow, R.string.pl_color_cyan, R.string.pl_color_green)
    val backs = listOf(R.string.pl_bg_none, R.string.pl_bg_dim, R.string.pl_bg_solid)
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.pl_sub_options), size = 22.sp)
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).testTag("player:sub-options"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(stringResource(R.string.pl_sub_delay, delayLabel(delay)), size = 18.sp, tabular = true, modifier = Modifier.testTag("player:sub-delay"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DELAY_STEPS.forEachIndexed { i, step -> MetroButton(DELAY_TEXT[i], Modifier.weight(1f).testTag("player:sub-delay:$i")) { onDelay(delay + step) } }
            }
            MetroButton(stringResource(R.string.pl_sub_delay_reset), Modifier.fillMaxWidth().testTag("player:sub-delay-reset")) { onDelay(0L) }
            MetroButton(stringResource(R.string.pl_sub_size, SUB_SIZES[look.size]), Modifier.fillMaxWidth().testTag("player:sub-size")) { look.nextSize() }
            MetroButton(stringResource(R.string.pl_sub_color, stringResource(colors[look.color])), Modifier.fillMaxWidth().testTag("player:sub-color")) { look.nextColor() }
            MetroButton(stringResource(R.string.pl_sub_outline, stringResource(if (look.outline) R.string.pl_on else R.string.pl_off)), Modifier.fillMaxWidth().testTag("player:sub-outline")) { look.toggleOutline() }
            MetroButton(stringResource(R.string.pl_sub_back, stringResource(backs[look.back])), Modifier.fillMaxWidth().testTag("player:sub-back")) { look.nextBack() }
            Box(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { SubtitleText(stringResource(R.string.pl_sub_sample), look) }
            MetroText(stringResource(R.string.pl_sub_ass_note), size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        }
    }
}

/** The facts of the file that plays: what it is made of, to see why it stutters. */
@Composable
internal fun InfoPanel(item: PlayItem, onClose: () -> Unit) {
    val context = LocalContext.current
    var info by remember(item.uri) { mutableStateOf<VideoInfo?>(null) }
    LaunchedEffect(item.uri) { info = withContext(Dispatchers.IO) { VideoProbe.info(context, Uri.parse(item.uri), item.title) } }
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.pl_info), size = 22.sp)
        val i = info
        val rows = if (i == null) emptyList() else listOf(
            R.string.pl_info_video to listOf(if (i.videoMime.isNotEmpty()) friendlyCodec(i.videoMime) else "", if (i.width > 0) "${i.width} x ${i.height}" else "", fpsLabel(i.fps)).filter { it.isNotEmpty() }.joinToString(" · "),
            R.string.pl_info_audio to if (i.audioMime.isNotEmpty()) friendlyCodec(i.audioMime) else "",
            R.string.pl_info_bitrate to bitrateLabel(i.bitrate),
            R.string.pl_info_duration to if (i.durationMs > 0) clock(i.durationMs) else "",
            R.string.pl_info_size to humanSize(i.bytes),
            R.string.pl_info_tracks to if (i.tracks > 0) i.tracks.toString() else "",
            R.string.pl_info_path to i.name,
        ).filter { it.second.isNotBlank() }
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("player:info"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (i == null) MetroText("…", size = 18.sp)
            else if (rows.isEmpty()) MetroText(stringResource(R.string.pl_info_none), size = 18.sp)
            rows.forEach { (label, value) ->
                Column {
                    MetroText(stringResource(label), size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
                    MetroText(value, size = 17.sp, maxLines = 4)
                }
            }
        }
    }
}

/** The named points of the video: a touch goes there, a long touch takes it away; a name is optional. */
@Composable
internal fun BookmarksPanel(marks: List<Bookmark>, onJump: (Long) -> Unit, onAdd: (String) -> Unit, onRemove: (Int) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val fallback = stringResource(R.string.pl_bookmark_name, marks.size + 1)
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.pl_bookmarks), size = 22.sp)
        MetroTextField(name, { name = it }, stringResource(R.string.pl_bookmark_hint), Modifier.fillMaxWidth().testTag("player:bookmark-name"))
        MetroButton(stringResource(R.string.pl_bookmark_add), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("player:bookmark-add")) { onAdd(name.ifBlank { fallback }); name = "" }
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).testTag("player:bookmarks"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (marks.isEmpty()) MetroText(stringResource(R.string.pl_bookmarks_empty), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
            else MetroText(stringResource(R.string.pl_bookmarks_hint), size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
            marks.forEachIndexed { i, m ->
                Row(Modifier.fillMaxWidth().metroPress(onClick = { onJump(m.ms); onClose() }, onLongClick = { onRemove(i) }, longClickLabel = stringResource(R.string.a11y_delete_bookmark)).padding(vertical = 10.dp).testTag("player:bookmark:$i"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetroText(clock(m.ms), size = 18.sp, color = LocalAccent.current, tabular = true)
                    MetroText(m.name, size = 18.sp, maxLines = 1)
                }
            }
        }
    }
}

private val previewCache = LruCache<String, Bitmap>(16)

/** The frame of the video at [fraction] of its length, small, while the bar is dragged: asked after a short pause (the file is read each time) and kept for places close together. */
@Composable
internal fun SeekPreview(uri: String, fraction: Float, duration: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val retriever = remember(uri) { MediaMetadataRetriever() }
    var ready by remember(uri) { mutableStateOf(false) }
    var frame by remember(uri) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(uri) { onDispose { runCatching { retriever.release() } } }
    val at = (duration * fraction).toLong()
    val bucket = previewBucket(at)
    LaunchedEffect(uri, bucket) {
        val key = "$uri#$bucket"
        previewCache.get(key)?.let { frame = it; return@LaunchedEffect }
        delay(120)
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                if (!ready) { retriever.setDataSource(context, Uri.parse(uri)); ready = true }
                retriever.getFrameAtTime(bucket * 2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { Bitmap.createScaledBitmap(it, 240, (240f * it.height / it.width).toInt().coerceAtLeast(1), true) }
            }.getOrNull()
        }
        if (bitmap != null) { previewCache.put(key, bitmap); frame = bitmap }
    }
    Column(modifier.background(Color.Black.copy(alpha = 0.7f)).padding(4.dp).testTag("player:preview"), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        frame?.let { Image(it.asImageBitmap(), null, Modifier.size(width = 160.dp, height = (160f * it.height / it.width).dp)) }
        MetroText(clock(at), size = 14.sp, weight = FontWeight.Normal, color = Color.White, tabular = true)
    }
}

/** Formats a count for the speed note of a zoom: "x1.5". */
internal fun zoomLabel(zoom: Float): String = "x" + "%.1f".format(Locale.ROOT, zoom)
