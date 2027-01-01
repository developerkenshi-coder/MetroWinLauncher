package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Past this zoom the viewer reads the part on screen again from the file, at full detail, instead of stretching the 2048 px copy. */
internal const val REGION_FROM = 2f

/** Extra around the visible part, as a fraction of it, so a short drag is still on the sharp part. */
private const val MARGIN = 0.25f

/**
 * The part of an upright picture of [w] by [h] pixels that a box of [boxW] by [boxH] shows when the picture is fitted whole, zoomed [scale] times and moved by [offset] (from
 * the middle), widened by a margin and kept inside the picture: left, top, right, bottom in pixels. Null when nothing of it is on screen.
 */
internal fun visibleRect(w: Int, h: Int, boxW: Float, boxH: Float, scale: Float, offset: Offset): IntArray? {
    if (w <= 0 || h <= 0 || boxW <= 0f || boxH <= 0f || scale <= 0f) return null
    val (fw, fh) = fitSize(w.toFloat(), h.toFloat(), boxW, boxH)
    val dw = fw * scale
    val dh = fh * scale
    // The box edges, as a fraction of the picture.
    val left = (dw / 2f - boxW / 2f - offset.x) / dw
    val top = (dh / 2f - boxH / 2f - offset.y) / dh
    val right = left + boxW / dw
    val bottom = top + boxH / dh
    val mx = (right - left) * MARGIN
    val my = (bottom - top) * MARGIN
    val l = ((left - mx).coerceIn(0f, 1f) * w).toInt()
    val t = ((top - my).coerceIn(0f, 1f) * h).toInt()
    val r = ((right + mx).coerceIn(0f, 1f) * w).roundToInt()
    val b = ((bottom + my).coerceIn(0f, 1f) * h).roundToInt()
    return if (r - l < 1 || b - t < 1) null else intArrayOf(l, t, r, b)
}

/** True when [inner] (left, top, right, bottom) lies inside [outer], less the small gap [slack] that rounding leaves. */
internal fun covers(outer: IntArray, inner: IntArray, slack: Int = 2): Boolean =
    outer[0] <= inner[0] + slack && outer[1] <= inner[1] + slack && outer[2] >= inner[2] - slack && outer[3] >= inner[3] - slack

/**
 * The same cut in the pixels of the file, which the region decoder wants: a picture stored sideways (EXIF [orientation], one of the three turns) is cut where it lies, not where it is seen.
 * [rawW] and [rawH] are the size of the file. Null for the mirrored orientations, which are left to the ordinary decoder.
 */
internal fun toRaw(rect: IntArray, orientation: Int, rawW: Int, rawH: Int): IntArray? = when (orientation) {
    ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED -> rect
    ExifInterface.ORIENTATION_ROTATE_180 -> intArrayOf(rawW - rect[2], rawH - rect[3], rawW - rect[0], rawH - rect[1])
    ExifInterface.ORIENTATION_ROTATE_90 -> intArrayOf(rect[1], rawH - rect[2], rect[3], rawH - rect[0])
    ExifInterface.ORIENTATION_ROTATE_270 -> intArrayOf(rawW - rect[3], rect[0], rawW - rect[1], rect[2])
    else -> null
}

/** One picture opened for cutting parts out of it; closed when the viewer leaves the picture. */
internal class RegionSource private constructor(private val decoder: BitmapRegionDecoder, private val orientation: Int) {
    /** The size of the picture as it is seen (turned upright). */
    val width = if (orientation.sideways) decoder.height else decoder.width
    val height = if (orientation.sideways) decoder.width else decoder.height

    /** The part [rect] (upright pixels) at no more than [side] on its longest side, upright; null when it cannot be read. Blocking, one at a time. */
    fun read(rect: IntArray, side: Int = FULL_SIDE): Bitmap? = runCatching {
        val raw = toRaw(rect, orientation, decoder.width, decoder.height) ?: return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(raw[2] - raw[0], raw[3] - raw[1], side) }
        val part = decoder.decodeRegion(Rect(raw[0], raw[1], raw[2], raw[3]), options) ?: return null
        val matrix = matrixFor(orientation) ?: return part
        Bitmap.createBitmap(part, 0, 0, part.width, part.height, matrix, true)
    }.getOrNull()

    fun close() { runCatching { decoder.recycle() } }

    companion object {
        private val Int.sideways get() = this == ExifInterface.ORIENTATION_ROTATE_90 || this == ExifInterface.ORIENTATION_ROTATE_270

        /** Opens [uri]; null when the format has no region decoder (HEIC before Android 9, say) or the picture is stored mirrored. */
        fun open(context: Context, uri: Uri): RegionSource? = runCatching {
            val orientation = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                ?: return null
            if (toRaw(intArrayOf(0, 0, 1, 1), orientation, 1, 1) == null) return null
            @Suppress("DEPRECATION")
            val decoder = context.contentResolver.openInputStream(uri)?.use { BitmapRegionDecoder.newInstance(it, false) } ?: return null
            RegionSource(decoder, orientation)
        }.getOrNull()
    }
}

private class Tile(val bitmap: ImageBitmap, val rect: IntArray)

/**
 * Over the picture of the viewer: past [REGION_FROM] times the part that is on screen is cut from the file at full detail (a moment after the fingers stop) and drawn where it belongs,
 * so a pinch to 5× shows real pixels instead of a blown-up copy. Draws nothing for videos and GIFs, or when the picture cannot be cut.
 */
@Composable
internal fun SharpPart(photo: Photo, active: Boolean, scale: Float, offset: Offset, box: IntSize) {
    val wanted = active && scale >= REGION_FROM && !photo.video && !photo.gif
    val context = LocalContext.current.applicationContext
    val source by produceState<RegionSource?>(null, photo.id, wanted) {
        if (!wanted) return@produceState
        value = withContext(Dispatchers.IO) { RegionSource.open(context, PhotoReader.uriOf(photo.id)) }
        awaitDispose { value?.close() }
    }
    var tile by remember(photo.id) { mutableStateOf<Tile?>(null) }
    val now by rememberUpdatedState(Triple(scale, offset, box))
    LaunchedEffect(source) {
        val s = source ?: run { tile = null; return@LaunchedEffect }
        snapshotFlow { now }.collectLatest { (k, o, b) ->
            delay(120)
            val want = visibleRect(s.width, s.height, b.width.toFloat(), b.height.toFloat(), k, o) ?: return@collectLatest
            if (tile?.let { covers(it.rect, want) } == true) return@collectLatest
            // A tile that no longer fits is kept on screen until the next one is ready.
            val bitmap = withContext(Dispatchers.IO) { s.read(want) } ?: return@collectLatest
            tile = Tile(bitmap.asImageBitmap(), want)
        }
    }
    val shown = tile ?: return
    val src = source ?: return
    if (!wanted) return
    Canvas(Modifier.fillMaxSize()) {
        val (fw, fh) = fitSize(src.width.toFloat(), src.height.toFloat(), size.width, size.height)
        val dw = fw * scale
        val dh = fh * scale
        val x = size.width / 2f + offset.x + (shown.rect[0].toFloat() / src.width - 0.5f) * dw
        val y = size.height / 2f + offset.y + (shown.rect[1].toFloat() / src.height - 0.5f) * dh
        drawImage(shown.bitmap, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(((shown.rect[2] - shown.rect[0]).toFloat() / src.width * dw).roundToInt().coerceAtLeast(1), ((shown.rect[3] - shown.rect[1]).toFloat() / src.height * dh).roundToInt().coerceAtLeast(1)))
    }
}
