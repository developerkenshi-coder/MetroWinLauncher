package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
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
import com.metrowin.launcher.ui.components.MetroTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** The shapes a crop can take; the ratio turns with the picture (a 4:3 crop of a picture that stands is 3:4). */
enum class CropAspect(val ratio: Float?) { Original(null), Square(1f), R43(4f / 3f), R169(16f / 9f), Free(null) }

/** The whole picture, as the cut of [CropAspect.Free] before the person draws one: left, top, right, bottom in fractions. */
val FREE_ALL = floatArrayOf(0f, 0f, 1f, 1f)

/** What the touch of the editor does on the picture: moves the cut, draws, or hides a part. [Filters] only changes the controls under it. */
enum class EditTool { Adjust, Filters, Draw, Hide, Text }

internal fun filterLabel(f: EditFilter): Int = when (f) {
    EditFilter.None -> R.string.hf_filter_none; EditFilter.Mono -> R.string.hf_filter_mono; EditFilter.Sepia -> R.string.hf_filter_sepia
    EditFilter.Vivid -> R.string.hf_filter_vivid; EditFilter.Cool -> R.string.hf_filter_cool; EditFilter.Warm -> R.string.hf_filter_warm; EditFilter.Fade -> R.string.hf_filter_fade
}

/** The looks of a picture the editor can give it with one colour matrix. */
enum class EditFilter { None, Mono, Sepia, Vivid, Cool, Warm, Fade }

/** One line drawn with the pen: its colour and its points, x then y, each from 0 to 1 of the finished picture. */
class Stroke(val color: Int, val points: FloatArray) {
    fun plus(x: Float, y: Float) = Stroke(color, points + floatArrayOf(x, y))
}

/** A line of text on the picture: its words, where its middle is (fractions of the finished picture) and its colour. */
class Label(val text: String, val x: Float, val y: Float, val color: Int)

/** The colours of the pen. */
internal val PEN_COLORS = intArrayOf(0xFFFFFFFF.toInt(), 0xFFE51400.toInt(), 0xFF000000.toInt(), 0xFFFFC107.toInt())

/**
 * What the editor does to a picture, in the order it does it: turned by [turns] quarter turns clockwise, cut to [aspect] (the largest cut of that shape, [zoom] times closer, placed by [panX]
 * and [panY], each from -1 to 1), then lightened and given [contrast]. [brightness] and [contrast] are slider positions from 0 to 1 with 0.5 for no change.
 */
data class EditState(
    val turns: Int = 0,
    /** A turn of a few degrees, from -45 to 45, to straighten a horizon; the picture is brought closer so that no corner is left empty. */
    val angle: Float = 0f,
    val filter: EditFilter = EditFilter.None,
    /** Pen strokes and hidden (pixelated) rectangles, in fractions of the finished picture; they are drawn last. */
    val strokes: List<Stroke> = emptyList(),
    val blocks: List<FloatArray> = emptyList(),
    val texts: List<Label> = emptyList(),
    val aspect: CropAspect = CropAspect.Original,
    /** The cut of [CropAspect.Free], drawn on the picture: left, top, right, bottom in fractions of the turned and straightened picture. */
    val free: FloatArray = FREE_ALL,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val brightness: Float = 0.5f,
    val contrast: Float = 0.5f,
) {
    val changed get() = this != EditState()
}

/** The arithmetic of the editor, as plain functions so that it is tested without a phone. */
object EditMath {
    /** The size of a picture of [width] by [height] after [turns] quarter turns. */
    fun turned(width: Int, height: Int, turns: Int): Pair<Int, Int> = if (turns % 2 == 0) width to height else height to width

    /** The cut, as left, top, right, bottom in the pixels of the turned picture. */
    fun cut(width: Int, height: Int, aspect: CropAspect, zoom: Float, panX: Float, panY: Float, free: FloatArray = FREE_ALL): IntArray {
        if (aspect == CropAspect.Free) {
            val l = (free[0] * width).toInt().coerceIn(0, width - 1)
            val t = (free[1] * height).toInt().coerceIn(0, height - 1)
            return intArrayOf(l, t, (free[2] * width).toInt().coerceIn(l + 1, width), (free[3] * height).toInt().coerceIn(t + 1, height))
        }
        val ratio = aspect.ratio?.let { if (width >= height) it else 1f / it } ?: (width.toFloat() / height)
        var w = min(width.toFloat(), height * ratio)
        var h = w / ratio
        val z = max(1f, zoom)
        w /= z
        h /= z
        val left = (width - w) / 2f * (1f + panX.coerceIn(-1f, 1f))
        val top = (height - h) / 2f * (1f + panY.coerceIn(-1f, 1f))
        val l = left.toInt().coerceIn(0, width - 1)
        val t = top.toInt().coerceIn(0, height - 1)
        return intArrayOf(l, t, (l + w.toInt()).coerceIn(l + 1, width), (t + h.toInt()).coerceIn(t + 1, height))
    }

    /** How much a picture [w] by [h] must be enlarged, about its middle, so that turned by [degrees] it still fills its own frame. */
    fun straightenScale(w: Int, h: Int, degrees: Float): Float {
        val a = Math.toRadians(Math.abs(degrees).toDouble())
        val long = max(w, h).toDouble()
        val short = min(w, h).toDouble().coerceAtLeast(1.0)
        return (Math.cos(a) + long / short * Math.sin(a)).toFloat()
    }

    /** The 4 by 5 colour matrix of a [filter]; null for none. */
    fun filterMatrix(filter: EditFilter): FloatArray? = when (filter) {
        EditFilter.None -> null
        EditFilter.Mono -> floatArrayOf(0.33f, 0.59f, 0.11f, 0f, 0f, 0.33f, 0.59f, 0.11f, 0f, 0f, 0.33f, 0.59f, 0.11f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        EditFilter.Sepia -> floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        EditFilter.Vivid -> floatArrayOf(1.4f, -0.2f, -0.2f, 0f, 0f, -0.2f, 1.4f, -0.2f, 0f, 0f, -0.2f, -0.2f, 1.4f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        EditFilter.Cool -> floatArrayOf(0.9f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.15f, 0f, 10f, 0f, 0f, 0f, 1f, 0f)
        EditFilter.Warm -> floatArrayOf(1.15f, 0f, 0f, 0f, 10f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0.88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        EditFilter.Fade -> floatArrayOf(0.8f, 0f, 0f, 0f, 40f, 0f, 0.8f, 0f, 0f, 40f, 0f, 0f, 0.8f, 0f, 40f, 0f, 0f, 0f, 1f, 0f)
    }

    /** The side of the squares a hidden part is cut into, for a picture [w] by [h]. */
    fun blockSide(w: Int, h: Int): Int = max(8, min(w, h) / 40)

    /** A rectangle given by two corners in any order, as left, top, right, bottom kept in 0 to 1. */
    fun rectOf(x0: Float, y0: Float, x1: Float, y1: Float) = floatArrayOf(min(x0, x1).coerceIn(0f, 1f), min(y0, y1).coerceIn(0f, 1f), max(x0, x1).coerceIn(0f, 1f), max(y0, y1).coerceIn(0f, 1f))

    /** The 4 by 5 colour matrix of [brightness] and [contrast] (slider positions, 0.5 for no change): contrast from half to one and a half, brightness by up to 80 of 255. */
    fun matrix(brightness: Float, contrast: Float): FloatArray {
        val c = 0.5f + contrast.coerceIn(0f, 1f)
        val shift = 128f * (1f - c) + (brightness.coerceIn(0f, 1f) - 0.5f) * 2f * 80f
        return floatArrayOf(
            c, 0f, 0f, 0f, shift,
            0f, c, 0f, 0f, shift,
            0f, 0f, c, 0f, shift,
            0f, 0f, 0f, 1f, 0f,
        )
    }
}

/** Makes the picture the editor shows and saves: turned, straightened, cut, coloured, then the hidden parts and the pen. [source] must not be a hardware bitmap. */
internal fun render(source: Bitmap, state: EditState, uncut: Boolean = false): Bitmap {
    val turned = if (state.turns % 4 != 0) Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(90f * (state.turns % 4)) }, true) else source
    val straight = if (state.angle == 0f) turned else Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888).also {
        val k = EditMath.straightenScale(turned.width, turned.height, state.angle)
        Canvas(it).apply { rotate(state.angle, it.width / 2f, it.height / 2f); scale(k, k, it.width / 2f, it.height / 2f); drawBitmap(turned, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }
    // [uncut]: the editor shows the whole picture while the free cut is being drawn on it.
    val cut = if (uncut) intArrayOf(0, 0, straight.width, straight.height) else EditMath.cut(straight.width, straight.height, state.aspect, state.zoom, state.panX, state.panY, state.free)
    val part = Bitmap.createBitmap(straight, cut[0], cut[1], cut[2] - cut[0], cut[3] - cut[1])
    val plain = state.brightness == 0.5f && state.contrast == 0.5f && state.filter == EditFilter.None
    val out = if (uncut || (plain && state.blocks.isEmpty() && state.strokes.isEmpty() && state.texts.isEmpty())) return part else Bitmap.createBitmap(part.width, part.height, Bitmap.Config.ARGB_8888)
    val colour = ColorMatrix(EditMath.matrix(state.brightness, state.contrast)).apply { EditMath.filterMatrix(state.filter)?.let { postConcat(ColorMatrix(it)) } }
    val canvas = Canvas(out)
    canvas.drawBitmap(part, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(colour) })
    val w = out.width
    val h = out.height
    val side = EditMath.blockSide(w, h)
    state.blocks.forEach { r ->
        val l = (r[0] * w).toInt().coerceIn(0, w - 1)
        val t = (r[1] * h).toInt().coerceIn(0, h - 1)
        val rw = ((r[2] * w).toInt() - l).coerceAtLeast(1).coerceAtMost(w - l)
        val rh = ((r[3] * h).toInt() - t).coerceAtLeast(1).coerceAtMost(h - t)
        val tiny = Bitmap.createScaledBitmap(Bitmap.createBitmap(out, l, t, rw, rh), max(1, rw / side), max(1, rh / side), true)
        canvas.drawBitmap(Bitmap.createScaledBitmap(tiny, rw, rh, false), l.toFloat(), t.toFloat(), null)
    }
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = max(w, h) * 0.008f }
    state.strokes.forEach { st ->
        pen.color = st.color
        val path = android.graphics.Path()
        val p = st.points
        if (p.size >= 2) path.moveTo(p[0] * w, p[1] * h)
        // A single touch is a dot.
        if (p.size == 2) path.lineTo(p[0] * w + 0.1f, p[1] * h)
        var i = 2
        while (i + 1 < p.size) { path.lineTo(p[i] * w, p[i + 1] * h); i += 2 }
        canvas.drawPath(path, pen)
    }
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = max(w, h) * 0.06f; isFakeBoldText = true; setShadowLayer(max(w, h) * 0.004f, 0f, 0f, android.graphics.Color.BLACK) }
    state.texts.forEach { t -> ink.color = t.color; canvas.drawText(t.text, t.x * w, t.y * h + ink.textSize / 3f, ink) }
    return out
}

/** Saves the edited [photo] as a new picture beside the original (the original is never touched); the address, or null when it could not be done. Blocking. */
internal fun saveEdited(context: Context, photo: Photo, state: EditState): android.net.Uri? = runCatching {
    val source = decodeSoft(context, PhotoReader.uriOf(photo), 4096) ?: error("no picture")
    val result = render(source, state)
    val base = photo.name.substringBeforeLast('.').ifEmpty { "IMG_${photo.id}" }
    PhotoMedia.insert(context, "${base}_edited.jpg", "image/jpeg", photo.path, photo.takenAt, false) { out -> result.compress(Bitmap.CompressFormat.JPEG, 95, out) }
}.getOrNull()

/**
 * The editor: the picture as it will be saved, with the turns, the shape of the cut and how close it is, brightness and contrast. A drag on the picture places the cut. "Save a copy" writes a
 * new picture next to the original; Back leaves without saving.
 */
@Composable
internal fun PhotoEditor(photo: Photo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(EditState()) }
    var saving by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    // A small copy to work on: the cut and the colours are the same on the full picture when it is saved.
    val preview by produceState<Bitmap?>(null, photo.id) { value = withContext(Dispatchers.IO) { decodeSoft(context, PhotoReader.uriOf(photo), 1024) } }
    var tool by remember { mutableStateOf(EditTool.Adjust) }
    val drawingCut = tool == EditTool.Adjust && state.aspect == CropAspect.Free
    val shown by produceState<Bitmap?>(null, preview, state, drawingCut) { value = preview?.let { p -> withContext(Dispatchers.Default) { runCatching { render(p, state, drawingCut) }.getOrNull() } } }
    var pen by remember { mutableStateOf(0) }
    var words by remember { mutableStateOf("") }
    var box by remember { mutableStateOf(IntSize.Zero) }
    // Where a touch is on the picture as it is shown (fitted in the box), 0 to 1 each way.
    fun at(p: Offset): Offset? {
        val b = shown ?: return null
        val (fw, fh) = fitSize(b.width.toFloat(), b.height.toFloat(), box.width.toFloat(), box.height.toFloat())
        return Offset(((p.x - (box.width - fw) / 2f) / fw).coerceIn(0f, 1f), ((p.y - (box.height - fh) / 2f) / fh).coerceIn(0f, 1f))
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:editor")) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(8.dp).onSizeChanged { box = it }.pointerInput(tool, pen, words) {
                detectTapGestures { tap ->
                    val f = at(tap)
                    if (tool == EditTool.Text && words.isNotBlank() && f != null) { state = state.copy(texts = state.texts + Label(words.trim(), f.x, f.y, PEN_COLORS[pen])); words = "" }
                }
            }.pointerInput(tool, pen) {
                var from = Offset.Zero
                detectDragGestures(
                    onDragStart = { start ->
                        val f = at(start) ?: return@detectDragGestures
                        from = f
                        if (tool == EditTool.Adjust && state.aspect == CropAspect.Free) state = state.copy(free = EditMath.rectOf(f.x, f.y, f.x, f.y))
                        if (tool == EditTool.Draw) state = state.copy(strokes = state.strokes + Stroke(PEN_COLORS[pen], floatArrayOf(f.x, f.y)))
                        if (tool == EditTool.Hide) state = state.copy(blocks = state.blocks + EditMath.rectOf(f.x, f.y, f.x, f.y))
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        val f = at(change.position)
                        when (tool) {
                            EditTool.Adjust -> if (state.aspect == CropAspect.Free) { if (f != null) state = state.copy(free = EditMath.rectOf(from.x, from.y, f.x, f.y)) } else state = state.copy(panX = (state.panX - drag.x / (size.width / 2f)).coerceIn(-1f, 1f), panY = (state.panY - drag.y / (size.height / 2f)).coerceIn(-1f, 1f))
                            EditTool.Draw -> if (f != null && state.strokes.isNotEmpty()) state = state.copy(strokes = state.strokes.dropLast(1) + state.strokes.last().plus(f.x, f.y))
                            EditTool.Hide -> if (f != null && state.blocks.isNotEmpty()) state = state.copy(blocks = state.blocks.dropLast(1) + EditMath.rectOf(from.x, from.y, f.x, f.y))
                            EditTool.Filters, EditTool.Text -> {}
                        }
                    },
                )
            },
        ) {
            shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            // The free cut being drawn: what falls outside it is dimmed.
            val b = shown
            if (drawingCut && b != null) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val (fw, fh) = fitSize(b.width.toFloat(), b.height.toFloat(), size.width, size.height)
                val ox = (size.width - fw) / 2f
                val oy = (size.height - fh) / 2f
                val r = state.free
                val l = ox + r[0] * fw; val t = oy + r[1] * fh; val rr = ox + r[2] * fw; val bb = oy + r[3] * fh
                val dim = Color(0x99000000)
                drawRect(dim, Offset(ox, oy), androidx.compose.ui.geometry.Size(fw, t - oy))
                drawRect(dim, Offset(ox, bb), androidx.compose.ui.geometry.Size(fw, oy + fh - bb))
                drawRect(dim, Offset(ox, t), androidx.compose.ui.geometry.Size(l - ox, bb - t))
                drawRect(dim, Offset(rr, t), androidx.compose.ui.geometry.Size(ox + fw - rr, bb - t))
                drawRect(Color.White, Offset(l, t), androidx.compose.ui.geometry.Size(rr - l, bb - t), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChoiceRow(listOf(R.string.hf_edit_tool_adjust, R.string.hf_edit_tool_filters, R.string.hf_edit_tool_draw, R.string.hf_edit_tool_hide, R.string.hf_edit_tool_text).map { stringResource(it) }, tool.ordinal, { tool = EditTool.entries[it] }, Modifier.testTag("photos:editor:tool"))
            when (tool) {
                EditTool.Adjust -> {
                    ChoiceRow(
                        listOf(R.string.hf_aspect_original, R.string.hf_aspect_square, R.string.hf_aspect_43, R.string.hf_aspect_169, R.string.hf_aspect_free).map { stringResource(it) }, state.aspect.ordinal,
                        { state = state.copy(aspect = CropAspect.entries[it], zoom = 1f, panX = 0f, panY = 0f, free = FREE_ALL) }, Modifier.testTag("photos:editor:aspect"),
                    )
                    MetroText(stringResource(R.string.hf_edit_zoom), size = 14.sp, color = Color.Gray)
                    MetroSlider((state.zoom - 1f) / 3f, { state = state.copy(zoom = 1f + it * 3f) }, stringResource(R.string.hf_edit_zoom), Modifier.testTag("photos:editor:zoom"))
                    MetroText(stringResource(R.string.hf_edit_straighten), size = 14.sp, color = Color.Gray)
                    MetroSlider(state.angle / 90f + 0.5f, { state = state.copy(angle = ((it - 0.5f) * 90f).let { a -> if (kotlin.math.abs(a) < 1f) 0f else a }) }, stringResource(R.string.hf_edit_straighten), Modifier.testTag("photos:editor:straighten"))
                    MetroText(stringResource(R.string.hf_edit_brightness), size = 14.sp, color = Color.Gray)
                    MetroSlider(state.brightness, { state = state.copy(brightness = it) }, stringResource(R.string.hf_edit_brightness), Modifier.testTag("photos:editor:brightness"))
                    MetroText(stringResource(R.string.hf_edit_contrast), size = 14.sp, color = Color.Gray)
                    MetroSlider(state.contrast, { state = state.copy(contrast = it) }, stringResource(R.string.hf_edit_contrast), Modifier.testTag("photos:editor:contrast"))
                }
                EditTool.Filters -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditFilter.entries.forEach { f ->
                        MetroText(stringResource(filterLabel(f)), size = 18.sp, weight = FontWeight.SemiBold, color = if (f == state.filter) LocalAccent.current else Color.White,
                            modifier = Modifier.metroPress(onClick = { state = state.copy(filter = f) }).padding(horizontal = 10.dp, vertical = 12.dp).testTag("photos:editor:filter:${f.name}"))
                    }
                }
                EditTool.Draw -> {
                    ChoiceRow(listOf(R.string.hf_pen_white, R.string.hf_pen_red, R.string.hf_pen_black, R.string.hf_pen_yellow).map { stringResource(it) }, pen, { pen = it }, Modifier.testTag("photos:editor:pen"))
                    MetroText(stringResource(R.string.hf_edit_draw_hint), size = 14.sp, color = Color.Gray)
                }
                EditTool.Hide -> MetroText(stringResource(R.string.hf_edit_hide_hint), size = 14.sp, color = Color.Gray)
                EditTool.Text -> {
                    MetroTextField(words, { words = it }, stringResource(R.string.hf_edit_text_field), Modifier.fillMaxWidth().testTag("photos:editor:text"))
                    ChoiceRow(listOf(R.string.hf_pen_white, R.string.hf_pen_red, R.string.hf_pen_black, R.string.hf_pen_yellow).map { stringResource(it) }, pen, { pen = it }, Modifier.testTag("photos:editor:pen"))
                    MetroText(stringResource(R.string.hf_edit_text_hint), size = 14.sp, color = Color.Gray)
                }
            }
            PhotoBar(
                listOf(
                    BarItem(PhotoIcon.Restore, stringResource(R.string.hf_edit_left), tag = "photos:editor:left") { state = state.copy(turns = (state.turns + 3) % 4, panX = 0f, panY = 0f) },
                    BarItem(PhotoIcon.Wallpaper, stringResource(R.string.hf_edit_right), tag = "photos:editor:right") { state = state.copy(turns = (state.turns + 1) % 4, panX = 0f, panY = 0f) },
                    BarItem(PhotoIcon.Remove, stringResource(R.string.hf_edit_reset), tag = "photos:editor:reset") { state = EditState() },
                    BarItem(PhotoIcon.Restore, stringResource(R.string.hf_edit_undo), tag = "photos:editor:undo") { state = when (tool) { EditTool.Hide -> state.copy(blocks = state.blocks.dropLast(1)); EditTool.Text -> state.copy(texts = state.texts.dropLast(1)); else -> state.copy(strokes = state.strokes.dropLast(1)) } },
                    BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), tag = "photos:editor:save") {
                        if (!saving && state.changed) {
                            saving = true
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { saveEdited(context, photo, state) }
                                MetroToast.show(context, if (saved != null) R.string.hf_edit_saved else R.string.hf_edit_failed)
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
