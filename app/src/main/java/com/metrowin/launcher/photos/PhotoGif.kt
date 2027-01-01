package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val GIF_DELAYS = intArrayOf(100, 200, 400, 800)
private val GIF_SIDES = intArrayOf(360, 540, 720)

/** The picture [src] cut to fill [w] by [h] without being stretched (the middle of it). */
internal fun fillFrame(src: Bitmap, w: Int, h: Int): Bitmap {
    val s = CollageMath.cover(src.width, src.height, w.toFloat(), h.toFloat())
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(src, Rect(s[0], s[1], s[2], s[3]), Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG)) }
}

private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

/** The order the frames are shown in: as they are, or there and back (the ends are not shown twice). */
internal fun gifOrder(count: Int, pingPong: Boolean, reverse: Boolean = false): List<Int> {
    val order = if (!pingPong || count < 3) (0 until count).toList() else (0 until count).toList() + (count - 2 downTo 1).toList()
    return if (reverse) order.map { count - 1 - it } else order
}

/** The width and height of the GIF of pictures whose first has the proportions [ratio], longest side [side]. */
internal fun gifSize(ratio: Float, side: Int): Pair<Int, Int> = if (ratio >= 1f) side to (side / ratio).toInt().coerceAtLeast(1) else (side * ratio).toInt().coerceAtLeast(1) to side

/** Makes a GIF of [photos] (in this order) and saves it in the gallery; the address, or null when it could not be done. Blocking. */
internal fun saveGif(context: Context, photos: List<Photo>, delayMs: Int, wantedSide: Int, pingPong: Boolean, reverse: Boolean = false): android.net.Uri? = runCatching {
    val order = gifOrder(photos.size, pingPong, reverse)
    val first = photos.first()
    val ratio = first.ratio
    val (w, h) = gifSize(ratio, GifWriter.side(wantedSide, order.size, ratio))
    val frames = photos.map { p -> fillFrame(decodeSoft(context, PhotoReader.uriOf(p), maxOf(w, h)) ?: error("no picture"), w, h).let(::pixels) }
    PhotoMedia.insert(context, "gif_${System.currentTimeMillis()}.gif", "image/gif", "", System.currentTimeMillis(), false) { out -> GifWriter.encode(out, w, h, order.map { frames[it] }, delayMs) }
}.getOrNull()

/** The page that makes a GIF of the picked pictures (in the order they were taken): the speed, the size and "there and back"; it shows the result moving before saving. */
@Composable
internal fun PhotoGifPage(photos: List<Photo>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var delayAt by remember { mutableIntStateOf(1) }
    var sideAt by remember { mutableIntStateOf(1) }
    var pingPong by remember { mutableStateOf(false) }
    var reverse by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val small by produceState<List<Bitmap>?>(null, photos) {
        value = withContext(Dispatchers.IO) {
            val w = gifSize(photos.first().ratio, 320)
            photos.map { fillFrame(decodeSoft(context, PhotoReader.uriOf(it), 320) ?: return@withContext null, w.first, w.second) }
        }
    }
    var shown by remember { mutableIntStateOf(0) }
    val order = remember(small, pingPong, reverse) { gifOrder(small?.size ?: 0, pingPong, reverse) }
    LaunchedEffect(order, delayAt) { while (order.isNotEmpty()) { for (i in order) { shown = i; delay(GIF_DELAYS[delayAt].toLong()) } } }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:gif")) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) { small?.getOrNull(shown)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).padding(horizontal = 16.dp, vertical = 8.dp)) {
            MetroText(stringResource(R.string.hf_gif_speed), size = 14.sp, color = Color.Gray)
            ChoiceRow(GIF_DELAYS.map { "${it / 1000f} s" }, delayAt, { delayAt = it }, Modifier.testTag("photos:gif:speed"))
            MetroText(stringResource(R.string.hf_gif_size), size = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
            ChoiceRow(GIF_SIDES.map { "$it" }, sideAt, { sideAt = it }, Modifier.testTag("photos:gif:size"))
            MetroToggle(stringResource(R.string.hf_gif_pingpong), pingPong, { pingPong = it }, Modifier.padding(top = 4.dp).testTag("photos:gif:pingpong"))
            MetroToggle(stringResource(R.string.hf_gif_reverse), reverse, { reverse = it }, Modifier.testTag("photos:gif:reverse"))
            PhotoBar(
                listOf(
                    BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:gif:cancel") { onClose() },
                    BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), tag = "photos:gif:save") {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { saveGif(context, photos, GIF_DELAYS[delayAt], GIF_SIDES[sideAt], pingPong, reverse) }
                                MetroToast.show(context, if (saved != null) R.string.hf_gif_saved else R.string.hf_gif_failed)
                                saving = false
                                if (saved != null) onClose()
                            }
                        }
                    },
                ),
            )
        }
    }
}

/** The GIF's frames of a video: from [startMs], [lengthMs] long, [fps] a second, at most 48, longest side [side]. Blocking. */
internal fun videoFrames(context: Context, photo: Photo, startMs: Long, lengthMs: Long, fps: Int, side: Int): Triple<Int, Int, List<IntArray>>? = videoFrames(context, PhotoReader.uriOf(photo), startMs, lengthMs, fps, side)

/** The same for any video the launcher can read. */
internal fun videoFrames(context: Context, uri: android.net.Uri, startMs: Long, lengthMs: Long, fps: Int, side: Int): Triple<Int, Int, List<IntArray>>? = runCatching {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(context, uri)
        val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return null
        val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return null
        val count = (lengthMs * fps / 1000).toInt().coerceIn(2, 48)
        val (w, h) = gifSize(vw.toFloat() / vh, GifWriter.side(side, count, vw.toFloat() / vh))
        val frames = (0 until count).map { i ->
            val at = (startMs + i * 1000L / fps) * 1000
            val b = (if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST, w, h) else r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST)) ?: error("no frame")
            pixels(fillFrame(b, w, h))
        }
        Triple(w, h, frames)
    } finally { r.release() }
}.getOrNull()

/** The page of a video: a slider to find a moment, "save this frame" as a picture, and "make a GIF" of the seconds that start there. */
@Composable
internal fun VideoFramesPage(photo: Photo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var at by remember { mutableFloatStateOf(0f) }
    var lengthAt by remember { mutableIntStateOf(1) }
    var busy by remember { mutableStateOf(false) }
    val lengths = intArrayOf(2, 4, 6)
    BackHandler(onBack = onClose)
    val total = photo.durationMs.coerceAtLeast(1000L)
    val frame by produceState<Bitmap?>(null, (at * 200).toInt()) {
        value = withContext(Dispatchers.IO) { runCatching { MediaMetadataRetriever().let { r -> try { r.setDataSource(context, PhotoReader.uriOf(photo)); r.getFrameAtTime((at * total).toLong() * 1000, MediaMetadataRetriever.OPTION_CLOSEST) } finally { r.release() } } }.getOrNull() }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:frames")) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) { frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).padding(horizontal = 16.dp, vertical = 8.dp)) {
            MetroText("${duration((at * total).toLong())} / ${duration(total)}", size = 14.sp, color = Color.Gray)
            MetroSlider(at, { at = it }, stringResource(R.string.hf_frames_moment), Modifier.testTag("photos:frames:moment"))
            MetroText(stringResource(R.string.hf_frames_gif_length), size = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
            ChoiceRow(lengths.map { "$it s" }, lengthAt, { lengthAt = it }, Modifier.testTag("photos:frames:length"))
            PhotoBar(
                listOf(
                    BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:frames:cancel") { onClose() },
                    BarItem(PhotoIcon.Zoom, stringResource(R.string.hf_frames_save), tag = "photos:frames:save") {
                        if (!busy) { busy = true; scope.launch {
                            val ok = withContext(Dispatchers.IO) { runCatching {
                                val r = MediaMetadataRetriever()
                                val b = try { r.setDataSource(context, PhotoReader.uriOf(photo)); r.getFrameAtTime((at * total).toLong() * 1000, MediaMetadataRetriever.OPTION_CLOSEST) } finally { r.release() } ?: error("no frame")
                                PhotoMedia.insert(context, "${photo.name.substringBeforeLast('.').ifEmpty { "VID_${photo.id}" }}_frame.jpg", "image/jpeg", "", System.currentTimeMillis(), false) { out -> b.compress(Bitmap.CompressFormat.JPEG, 95, out) }
                            }.getOrNull() != null }
                            MetroToast.show(context, if (ok) R.string.hf_frames_saved else R.string.hf_frames_failed)
                            busy = false
                        } }
                    },
                    BarItem(PhotoIcon.Play, stringResource(R.string.hf_frames_gif), tag = "photos:frames:gif") {
                        if (!busy) { busy = true; scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                val got = videoFrames(context, photo, (at * total).toLong(), lengths[lengthAt] * 1000L, 8, 480) ?: return@withContext false
                                runCatching { PhotoMedia.insert(context, "gif_${System.currentTimeMillis()}.gif", "image/gif", "", System.currentTimeMillis(), false) { out -> GifWriter.encode(out, got.first, got.second, got.third, 125) } }.getOrNull() != null
                            }
                            MetroToast.show(context, if (ok) R.string.hf_gif_saved else R.string.hf_gif_failed)
                            busy = false
                        } }
                    },
                ),
            )
        }
    }
}
