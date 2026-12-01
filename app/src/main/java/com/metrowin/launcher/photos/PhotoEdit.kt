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
import androidx.compose.foundation.layout.Arrangement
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** The shapes a crop can take; the ratio turns with the picture (a 4:3 crop of a picture that stands is 3:4). */
enum class CropAspect(val ratio: Float?) { Original(null), Square(1f), R43(4f / 3f), R169(16f / 9f) }

/**
 * What the editor does to a picture, in the order it does it: turned by [turns] quarter turns clockwise, cut to [aspect] (the largest cut of that shape, [zoom] times closer, placed by [panX]
 * and [panY], each from -1 to 1), then lightened and given [contrast]. [brightness] and [contrast] are slider positions from 0 to 1 with 0.5 for no change.
 */
data class EditState(
    val turns: Int = 0,
    val aspect: CropAspect = CropAspect.Original,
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
    fun cut(width: Int, height: Int, aspect: CropAspect, zoom: Float, panX: Float, panY: Float): IntArray {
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

/** Makes the picture the editor shows and saves: turned, cut and coloured. [source] must not be a hardware bitmap. */
internal fun render(source: Bitmap, state: EditState): Bitmap {
    val turned = if (state.turns % 4 != 0) Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(90f * (state.turns % 4)) }, true) else source
    val cut = EditMath.cut(turned.width, turned.height, state.aspect, state.zoom, state.panX, state.panY)
    val part = Bitmap.createBitmap(turned, cut[0], cut[1], cut[2] - cut[0], cut[3] - cut[1])
    if (state.brightness == 0.5f && state.contrast == 0.5f) return part
    val out = Bitmap.createBitmap(part.width, part.height, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(part, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(EditMath.matrix(state.brightness, state.contrast))) })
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
    val shown by produceState<Bitmap?>(null, preview, state) { value = preview?.let { p -> withContext(Dispatchers.Default) { runCatching { render(p, state) }.getOrNull() } } }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:editor")) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(8.dp).pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    state = state.copy(panX = (state.panX - drag.x / (size.width / 2f)).coerceIn(-1f, 1f), panY = (state.panY - drag.y / (size.height / 2f)).coerceIn(-1f, 1f))
                }
            },
        ) { shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChoiceRow(
                listOf(R.string.hf_aspect_original, R.string.hf_aspect_square, R.string.hf_aspect_43, R.string.hf_aspect_169).map { stringResource(it) }, state.aspect.ordinal,
                { state = state.copy(aspect = CropAspect.entries[it], zoom = 1f, panX = 0f, panY = 0f) }, Modifier.testTag("photos:editor:aspect"),
            )
            MetroText(stringResource(R.string.hf_edit_zoom), size = 14.sp, color = Color.Gray)
            MetroSlider((state.zoom - 1f) / 3f, { state = state.copy(zoom = 1f + it * 3f) }, stringResource(R.string.hf_edit_zoom), Modifier.testTag("photos:editor:zoom"))
            MetroText(stringResource(R.string.hf_edit_brightness), size = 14.sp, color = Color.Gray)
            MetroSlider(state.brightness, { state = state.copy(brightness = it) }, stringResource(R.string.hf_edit_brightness), Modifier.testTag("photos:editor:brightness"))
            MetroText(stringResource(R.string.hf_edit_contrast), size = 14.sp, color = Color.Gray)
            MetroSlider(state.contrast, { state = state.copy(contrast = it) }, stringResource(R.string.hf_edit_contrast), Modifier.testTag("photos:editor:contrast"))
            PhotoBar(
                listOf(
                    BarItem(PhotoIcon.Restore, stringResource(R.string.hf_edit_left), tag = "photos:editor:left") { state = state.copy(turns = (state.turns + 3) % 4, panX = 0f, panY = 0f) },
                    BarItem(PhotoIcon.Wallpaper, stringResource(R.string.hf_edit_right), tag = "photos:editor:right") { state = state.copy(turns = (state.turns + 1) % 4, panX = 0f, panY = 0f) },
                    BarItem(PhotoIcon.Remove, stringResource(R.string.hf_edit_reset), tag = "photos:editor:reset") { state = EditState() },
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
