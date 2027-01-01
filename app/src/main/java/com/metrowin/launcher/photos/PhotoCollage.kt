package com.metrowin.launcher.photos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** How the pictures of a collage are laid out. */
enum class CollageModel { Grid, Rows, Columns, Hero }

/** The shape of the finished collage, width over height. */
enum class CollageShape(val ratio: Float) { Square(1f), Portrait(3f / 4f), Landscape(4f / 3f) }

/** What a collage is made of, besides the pictures: the layout, the shape, the space between pictures (0 to 1 of the widest gap) and the colour behind them. */
data class CollageState(val model: CollageModel = CollageModel.Grid, val shape: CollageShape = CollageShape.Square, val gap: Float = 0.3f, val background: Int = 0)

/** The colours the space between pictures can have. */
internal val COLLAGE_BACKGROUNDS = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF808080.toInt())

/** The arithmetic of a collage, as plain functions so that it is tested without a phone. */
object CollageMath {
    /** The cells of a collage of [n] pictures (2 to 9) as left, top, right, bottom, each from 0 to 1. */
    fun cells(n: Int, model: CollageModel): List<FloatArray> {
        if (n < 1) return emptyList()
        return when (model) {
            CollageModel.Rows -> List(n) { floatArrayOf(0f, it / n.toFloat(), 1f, (it + 1) / n.toFloat()) }
            CollageModel.Columns -> List(n) { floatArrayOf(it / n.toFloat(), 0f, (it + 1) / n.toFloat(), 1f) }
            CollageModel.Grid -> {
                val cols = ceil(sqrt(n.toDouble())).toInt()
                val rows = ceil(n / cols.toDouble()).toInt()
                buildList {
                    for (r in 0 until rows) {
                        // The last row may have fewer pictures: they share the whole width.
                        val inRow = if (r == rows - 1) n - cols * (rows - 1) else cols
                        for (c in 0 until inRow) add(floatArrayOf(c / inRow.toFloat(), r / rows.toFloat(), (c + 1) / inRow.toFloat(), (r + 1) / rows.toFloat()))
                    }
                }
            }
            CollageModel.Hero -> if (n == 1) listOf(floatArrayOf(0f, 0f, 1f, 1f)) else buildList {
                add(floatArrayOf(0f, 0f, 0.6f, 1f))
                for (i in 0 until n - 1) add(floatArrayOf(0.6f, i / (n - 1f), 1f, (i + 1) / (n - 1f)))
            }
        }
    }

    /** The part of a picture [srcW] by [srcH] that fills a cell [dstW] by [dstH] without being stretched (the middle of it): left, top, right, bottom. */
    fun cover(srcW: Int, srcH: Int, dstW: Float, dstH: Float): IntArray {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0f || dstH <= 0f) return intArrayOf(0, 0, max(srcW, 1), max(srcH, 1))
        val k = max(dstW / srcW, dstH / srcH)
        val w = (dstW / k).toInt().coerceIn(1, srcW)
        val h = (dstH / k).toInt().coerceIn(1, srcH)
        val l = (srcW - w) / 2
        val t = (srcH - h) / 2
        return intArrayOf(l, t, l + w, t + h)
    }

    /** The size of a collage whose longest side is [side]. */
    fun size(shape: CollageShape, side: Int): Pair<Int, Int> =
        if (shape.ratio >= 1f) side to (side / shape.ratio).toInt().coerceAtLeast(1) else (side * shape.ratio).toInt().coerceAtLeast(1) to side
}

/** Draws the collage of [pictures] (in the order of the cells) at a size whose longest side is [side]. */
internal fun renderCollage(pictures: List<Bitmap>, state: CollageState, side: Int): Bitmap {
    val (w, h) = CollageMath.size(state.shape, side)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(COLLAGE_BACKGROUNDS[state.background.coerceIn(0, COLLAGE_BACKGROUNDS.lastIndex)])
    val gap = state.gap.coerceIn(0f, 1f) * 0.03f * max(w, h) / 2f
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    CollageMath.cells(pictures.size, state.model).forEachIndexed { i, c ->
        val dst = RectF(c[0] * w + gap, c[1] * h + gap, c[2] * w - gap, c[3] * h - gap)
        val b = pictures[i]
        val s = CollageMath.cover(b.width, b.height, dst.width(), dst.height())
        canvas.drawBitmap(b, Rect(s[0], s[1], s[2], s[3]), dst, paint)
    }
    return out
}

/** Makes the collage of [photos] and saves it as a new picture in the gallery; the address, or null when it could not be done. Blocking. */
internal fun saveCollage(context: android.content.Context, photos: List<Photo>, state: CollageState): android.net.Uri? = runCatching {
    val pictures = photos.map { decodeSoft(context, PhotoReader.uriOf(it), 1600) ?: error("no picture") }
    val result = renderCollage(pictures, state, 2048)
    PhotoMedia.insert(context, "collage_${System.currentTimeMillis()}.jpg", "image/jpeg", "", System.currentTimeMillis(), false) { out -> result.compress(Bitmap.CompressFormat.JPEG, 92, out) }
}.getOrNull()

/** The collage page: the picked pictures laid out by a model, the shape, the space and the colour to choose; "Save a copy" writes a new picture and leaves the originals alone. */
@Composable
internal fun PhotoCollagePage(photos: List<Photo>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(CollageState()) }
    var saving by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val small by produceState<List<Bitmap>?>(null, photos) { value = withContext(Dispatchers.IO) { photos.map { decodeSoft(context, PhotoReader.uriOf(it), 512) ?: return@withContext null } } }
    val shown by produceState<Bitmap?>(null, small, state) { value = small?.let { s -> withContext(Dispatchers.Default) { runCatching { renderCollage(s, state, 900) }.getOrNull() } } }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:collage")) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) { shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            ChoiceRow(listOf(R.string.hf_collage_grid, R.string.hf_collage_rows, R.string.hf_collage_columns, R.string.hf_collage_hero).map { stringResource(it) }, state.model.ordinal, { state = state.copy(model = CollageModel.entries[it]) }, Modifier.testTag("photos:collage:model"))
            ChoiceRow(listOf(R.string.hf_collage_square, R.string.hf_collage_portrait, R.string.hf_collage_landscape).map { stringResource(it) }, state.shape.ordinal, { state = state.copy(shape = CollageShape.entries[it]) }, Modifier.padding(top = 4.dp).testTag("photos:collage:shape"))
            ChoiceRow(listOf(R.string.hf_collage_black, R.string.hf_collage_white, R.string.hf_collage_grey).map { stringResource(it) }, state.background, { state = state.copy(background = it) }, Modifier.padding(top = 4.dp).testTag("photos:collage:background"))
            MetroText(stringResource(R.string.hf_collage_gap), size = 14.sp, color = Color.Gray)
            MetroSlider(state.gap, { state = state.copy(gap = it) }, stringResource(R.string.hf_collage_gap), Modifier.testTag("photos:collage:gap"))
            PhotoBar(
                listOf(
                    BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:collage:cancel") { onClose() },
                    BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), tag = "photos:collage:save") {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { saveCollage(context, photos, state) }
                                MetroToast.show(context, if (saved != null) R.string.hf_collage_saved else R.string.hf_collage_failed)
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
