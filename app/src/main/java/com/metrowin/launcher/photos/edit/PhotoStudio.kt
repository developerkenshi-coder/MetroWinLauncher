package com.metrowin.launcher.photos.edit

import com.metrowin.launcher.data.Diagnostics
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoIcon
import com.metrowin.launcher.photos.PhotoIconView
import com.metrowin.launcher.photos.PhotoMedia
import com.metrowin.launcher.photos.PhotoReader
import com.metrowin.launcher.photos.ChoiceList
import com.metrowin.launcher.photos.HubDialog
import com.metrowin.launcher.photos.decodeSoft
import com.metrowin.launcher.photos.video.CropShape
import com.metrowin.launcher.photos.video.History
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.isWide
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the stacks of the photos are kept: one small file for each photo, so that a photo opened again has its steps. */
object PhotoStacks {
    private fun file(context: Context, key: Long) = File(File(context.filesDir, "photo_stacks").apply { mkdirs() }, "$key.json")

    fun load(context: Context, key: Long): PhotoStack = file(context, key).takeIf { it.exists() }?.let { runCatching { PhotoStack.decode(it.readText()) }.getOrNull() } ?: PhotoStack()

    fun save(context: Context, key: Long, stack: PhotoStack) {
        val f = file(context, key)
        if (stack.neutral) { f.delete(); return }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(stack.encode())
        tmp.renameTo(f)
    }
}

/** The side of the copy the screen works on while a slider moves. */
private const val PREVIEW_SIDE = 1600

/** The longest sides a copy is tried at, from the biggest: a photo of more pixels than the first is made smaller, and a phone that cannot hold one goes on to the next. */
private val SAVE_SIDES = listOf(8192, 6144, 4096, 3000, 2048)

/** The slider position (0 to 1) of a value from -1 to 1, and back; a position near the middle is the middle. */
internal fun sliderOf(v: Float) = v / 2f + 0.5f
internal fun valueOf(position: Float) = ((position - 0.5f) * 2f).let { if (abs(it) < 0.03f) 0f else it }

private enum class StudioTool { Looks, Tune, Curves, White, Colour, Details, Tonality, Vignette, Mono, Grain, Lens, Selective, Brush, Heal, Perspective, Frame, Text, Overlay, Portrait, Gradient, Denoise, LensFix, Hdr, Crop, Steps }

// The names of the tools of step D are also names of Compose types that this file imports.
private typealias PaintBrush = com.metrowin.launcher.photos.edit.Brush
private typealias PaintStroke = com.metrowin.launcher.photos.edit.Stroke

/**
 * The photo studio: the picture on top, the tools at the foot, and under them the cursors of the tool in use. Every tool is a step of a stack that is kept for the photo; the picture is made
 * on the graphics chip (see [Studio]) from a copy that fits the screen while a cursor moves, and from the whole photo when it is saved as a new picture.
 */
@Composable
fun PhotoStudioPage(photo: Photo, onClose: () -> Unit, simple: (() -> Unit)? = null) {
    val wide = isWide()
    val pictureLabel = stringResource(R.string.ps_picture)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val studio = remember { Studio() }
    DisposableEffect(Unit) { onDispose { studio.close() } }
    var history by remember { mutableStateOf(History(PhotoStacks.load(context, photo.key))) }
    val stack = history.present
    var tool by remember { mutableStateOf(StudioTool.Tune) }
    var comparing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var sel by remember { mutableIntStateOf(-1) }
    var erase by remember { mutableStateOf(false) }
    var brushSize by remember { mutableStateOf(0.03f) }
    var healSize by remember { mutableStateOf(0.02f) }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }   // how far the whole size has got, in per cent, while it is made piece by piece
    var choosing by remember { mutableStateOf(false) }
    // The size of the photo as it is, for the question of the size of the copy.
    val photoSize = remember(photo.id) { if (photo.width > 0 && photo.height > 0) photo.width to photo.height else runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; context.contentResolver.openInputStream(PhotoReader.uriOf(photo))?.use { BitmapFactory.decodeStream(it, null, o) }; o.outWidth to o.outHeight }.getOrDefault(0 to 0) }
    var tweaking by remember { mutableStateOf(false) }
    var tweakStamp by remember { mutableLongStateOf(0L) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val ready by produceState<Boolean?>(null, photo.key) {
        val bitmap = withContext(Dispatchers.IO) { decodeSoft(context, PhotoReader.uriOf(photo), PREVIEW_SIDE) }
        original = bitmap
        value = bitmap != null && studio.available() && studio.load(bitmap)
    }
    var shown by remember { mutableStateOf<Bitmap?>(null) }
    // The ready-made looks, each on a small copy of the photo, made the first time the looks are opened.
    val thumbs by produceState<List<Bitmap>>(emptyList(), ready, tool == StudioTool.Looks) {
        val src = original
        if (ready != true || tool != StudioTool.Looks || value.isNotEmpty() || src == null) return@produceState
        val k = 120f / maxOf(src.width, src.height)
        val small = Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
        value = Looks.all.map { studio.process(small, Looks.apply(PhotoStack(), it)) ?: small }
    }
    val latest by rememberUpdatedState(history)
    // The second picture of the double exposure, small, as long as the stack has one.
    val secondUri = DoubleExposure.of(stack.step(Tool.Double)?.values ?: FloatArray(0)).source
    val second by produceState<Bitmap?>(null, secondUri) { value = if (secondUri.isEmpty()) null else withContext(Dispatchers.IO) { decodeSoft(context, Uri.parse(secondUri), PREVIEW_SIDE) } }

    fun commit(next: PhotoStack) { history = history.push(next); tweaking = false }
    fun tweak(next: PhotoStack) { history = if (tweaking) history.replace(next) else history.push(next); tweaking = true; tweakStamp = System.nanoTime() }
    LaunchedEffect(tweakStamp) { if (tweaking) { delay(700); tweaking = false } }
    // The steps are kept at once.
    LaunchedEffect(stack) { withContext(Dispatchers.IO) { PhotoStacks.save(context, photo.key, stack) } }
    // The picture is made again, a moment after the last change, one at a time (a change that comes in while one is being made takes its place).
    LaunchedEffect(ready) {
        if (ready != true) return@LaunchedEffect
        snapshotFlow { latest.present to second }.collectLatest { (s, other) -> shown = studio.render(s, other) ?: shown }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val e = DoubleExposure.of(latest.present.step(Tool.Double)?.values ?: FloatArray(0)).copy(source = uri.toString())
            commit(latest.present.with(Step(Tool.Double, e.toValues())))
        }
    }
    BackHandler(onBack = onClose)

    /** The middle of the lens blur goes where the picture was touched (as a fraction of the picture shown). */
    fun moveLens(at: Offset) {
        val b = shown ?: return
        val k = minOf(box.width.toFloat() / b.width, box.height.toFloat() / b.height)
        val u = ((at.x - (box.width - b.width * k) / 2f) / (b.width * k)).coerceIn(0f, 1f)
        val v = ((at.y - (box.height - b.height * k) / 2f) / (b.height * k)).coerceIn(0f, 1f)
        val l = LensBlur.of(latest.present.step(Tool.Lens)?.values ?: FloatArray(0)).copy(x = u, y = v)
        tweak(latest.present.with(Step(Tool.Lens, l.toValues()), neutral = l == LensBlur()))
    }

    /** The place of the picture shown that a touch is on (0 to 1 each way), or null when the picture is not there yet. */
    fun uvAt(at: Offset): Pair<Float, Float>? {
        val b = shown ?: return null
        val k = minOf(box.width.toFloat() / b.width, box.height.toFloat() / b.height)
        return ((at.x - (box.width - b.width * k) / 2f) / (b.width * k)).coerceIn(0f, 1f) to ((at.y - (box.height - b.height * k) / 2f) / (b.height * k)).coerceIn(0f, 1f)
    }

    // These read the history itself, not [latest]: a drag brings several points before the page is drawn again, and each must see the step the one before it made.
    fun points() = Selective.of(history.present.step(Tool.Selective)?.values ?: FloatArray(0)).points
    fun putPoints(p: List<SelPoint>, f: (PhotoStack) -> Unit) = f(history.present.with(Step(Tool.Selective, Selective(p).toValues()), neutral = p.isEmpty()))

    /** A tap chooses the point near it, or puts a new one there; a drag moves the chosen one. */
    fun tapPoint(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        val b = shown ?: return
        val k = minOf(box.width.toFloat() / b.width, box.height.toFloat() / b.height)
        val side = maxOf(b.width, b.height) * k
        val pts = points()
        val near = pts.indices.minByOrNull { Math.hypot(((pts[it].x - u) * b.width * k).toDouble(), ((pts[it].y - v) * b.height * k).toDouble()) }
        if (near != null && Math.hypot(((pts[near].x - u) * b.width * k).toDouble(), ((pts[near].y - v) * b.height * k).toDouble()) < 0.06 * side) sel = near
        else if (pts.size < Selective.MAX) { putPoints(pts + SelPoint(u, v), ::commit); sel = pts.size }
    }

    fun dragPoint(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        val pts = points()
        if (sel in pts.indices) putPoints(pts.mapIndexed { i, p -> if (i == sel) p.copy(x = u, y = v) else p }, ::tweak)
    }

    fun brush() = PaintBrush.of(history.present.step(Tool.Brush)?.values ?: FloatArray(0))
    fun putBrush(b: PaintBrush, f: (PhotoStack) -> Unit) = f(history.present.with(Step(Tool.Brush, b.toValues()), neutral = b.neutral))

    /** A new stroke starts a step of the history; the points that come with the drag grow it. A brush that changes nothing yet gets some exposure, so that the first stroke shows. */
    fun beginStroke(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        history = history.push(history.present.with(Step(Tool.Brush, brush().let { if (it.still) it.copy(exposure = 0.4f) else it }.withStroke(PaintStroke(erase, brushSize, floatArrayOf(u, v))).toValues())))
        tweaking = true; tweakStamp = System.nanoTime()
    }

    fun growStroke(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        putBrush(brush().grown(u, v), ::tweak)
    }

    /** A tap heals the spot: the place is that of the picture as it was before any cut, so it follows the cut. */
    fun healAt(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        val o = original ?: return
        val to = GeometryMath.toSource(Geometry.of(history.present.step(Tool.Crop)?.values ?: FloatArray(0)), o.width, o.height)
        val src = Mat3.apply(to, u.toDouble(), v.toDouble())
        val spots = Heal.of(history.present.step(Tool.Heal)?.values ?: FloatArray(0)).spots
        if (spots.size < Heal.MAX && src[0] in 0.0..1.0 && src[1] in 0.0..1.0) {
            val h = Heal(spots + HealSpot(src[0].toFloat(), src[1].toFloat(), healSize))
            commit(history.present.with(Step(Tool.Heal, h.toValues())))
        }
    }

    /** The middle of the text goes where the picture was touched. */
    /** The line (the middle) of the gradient goes where the picture was touched. */
    fun moveGradient(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        val g = Gradient.of(history.present.step(Tool.Gradient)?.values ?: FloatArray(0)).copy(x = u, y = v)
        tweak(history.present.with(Step(Tool.Gradient, g.toValues()), neutral = g.neutral))
    }

    fun moveText(at: Offset) {
        val (u, v) = uvAt(at) ?: return
        val t = TextMark.of(history.present.step(Tool.Text)?.values ?: FloatArray(0)).copy(x = u, y = v)
        tweak(history.present.with(Step(Tool.Text, t.toValues()), neutral = t.neutral))
    }

    /** The white balance that makes the place touched grey: read from the picture as it is without a white balance, around the place. */
    fun pickAt(at: Offset) {
        scope.launch {
            val base = studio.render(latest.present.without(Tool.WhiteBalance)) ?: return@launch
            val k = minOf(box.width.toFloat() / base.width, box.height.toFloat() / base.height)
            val x = ((at.x - (box.width - base.width * k) / 2f) / k).toInt().coerceIn(0, base.width - 1)
            val y = ((at.y - (box.height - base.height * k) / 2f) / k).toInt().coerceIn(0, base.height - 1)
            val sum = FloatArray(3); var n = 0
            for (j in (y - 2).coerceAtLeast(0)..(y + 2).coerceAtMost(base.height - 1)) for (i in (x - 2).coerceAtLeast(0)..(x + 2).coerceAtMost(base.width - 1)) {
                val c = base.getPixel(i, j); sum[0] += android.graphics.Color.red(c) / 255f; sum[1] += android.graphics.Color.green(c) / 255f; sum[2] += android.graphics.Color.blue(c) / 255f; n++
            }
            val wb = WhiteBalanceMath.pick(floatArrayOf(sum[0] / n, sum[1] / n, sum[2] / n))
            commit(latest.present.with(Step(Tool.WhiteBalance, wb.toValues()), neutral = wb.neutral))
            picking = false
        }
    }

    /** Makes the copy at [scale] of the size of the photo (1 is the same size); a phone that cannot hold that size makes it smaller, and says so. */
    fun save(scale: Float) {
        if (saving) return
        saving = true
        scope.launch {
            var made: Pair<Int, Int>? = null
            var wanted = 0
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val sec = DoubleExposure.of(latest.present.step(Tool.Double)?.values ?: FloatArray(0)).source.takeIf { it.isNotEmpty() }?.let { decodeSoft(context, Uri.parse(it), 4096) }
                    val limit = studio.maxSide().coerceAtLeast(1024)
                    val start = (maxOf(photoSize.first, photoSize.second) * scale).roundToInt().takeIf { it > 0 } ?: SAVE_SIDES[0]
                    wanted = minOf(start, limit)
                    val base = photo.name.substringBeforeLast('.').ifEmpty { "IMG_${photo.id}" }
                    // The whole size of a photo bigger than the chip holds (a 200 megapixel one) is made a piece at a time, straight from the file into the new one; when that cannot be (a step that has no
                    // piecewise form, a phone that fails half way) the copy goes on down the ladder of sizes.
                    if (scale >= 1f && start > minOf(limit, SAVE_SIDES[0])) {
                        val tiled = runCatching {
                            TileSource(context, PhotoReader.uriOf(photo)).use { src ->
                                made = src.width to src.height
                                PhotoMedia.insert(context, "${base}_edit.jpg", "image/jpeg", photo.path, photo.takenAt, false) { s ->
                                    val ok = runBlocking { studio.saveTiled(src, latest.present, sec, s, 95) { done, all -> progress = done * 100 / all } }
                                    if (!ok) error("no pieces")
                                }
                            }
                        }.onFailure { Diagnostics.warn("PhotoStudio save in pieces", it, withMessage = false) }.getOrNull()
                        progress = -1
                        if (tiled != null) return@runCatching tiled
                        made = null
                    }
                    // The size asked for first, then smaller ones when the phone has not the memory (a 200 megapixel photo does not fit in any phone) or the chip says no.
                    val out = (listOf(start) + SAVE_SIDES.filter { it < start }).map { minOf(it, limit) }.distinct().firstNotNullOfOrNull { side ->
                        val full = decodeSoft(context, PhotoReader.uriOf(photo), side)
                        if (full == null) Diagnostics.note("save: cannot read the photo at $side")
                        full?.let { f -> studio.process(f, latest.present, sec).also { r -> if (r == null) Diagnostics.note("save: no result at $side"); f.recycle() } }
                    } ?: error("no result")
                    made = out.width to out.height
                    PhotoMedia.insert(context, "${base}_edit.jpg", "image/jpeg", photo.path, photo.takenAt, false) { s -> out.compress(Bitmap.CompressFormat.JPEG, 95, s) }.also { out.recycle() }
                }.getOrNull()
            }
            val m = made
            MetroToast.show(context, when {
                saved == null -> context.getString(R.string.ps_failed)
                m != null && maxOf(m.first, m.second) < wanted * 0.97 -> context.getString(R.string.ps_saved_smaller, m.first, m.second)
                else -> context.getString(R.string.ps_saved)
            })
            saving = false
            if (saved != null) onClose()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:studio")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(if (progress >= 0) stringResource(R.string.ps_saving_full, progress) else stringResource(R.string.ps_title), size = 22.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Chip(PhotoIcon.Undo, stringResource(R.string.ve_undo), history.canUndo, "studio:undo") { history = history.undo() }
            Chip(PhotoIcon.Redo, stringResource(R.string.ve_redo), history.canRedo, "studio:redo") { history = history.redo() }
            Chip(PhotoIcon.Check, stringResource(R.string.hf_edit_save), !saving && ready == true, "studio:save") { choosing = true }
        }
        val picture: @Composable (Modifier) -> Unit = { m -> Box(m.heightIn(min = 160.dp).onSizeChanged { box = it }.semantics { contentDescription = pictureLabel }.testTag("studio:picture"), contentAlignment = Alignment.Center) {
            val bitmap = if (comparing) original else shown
            when {
                ready == false -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetroText(stringResource(R.string.ps_nogpu), size = 18.sp)
                    if (simple != null) MetroButton(stringResource(R.string.ps_simple), Modifier.testTag("studio:simple"), onClick = simple)
                }
                bitmap == null -> MetroText(stringResource(R.string.ve_loading), size = 18.sp)
                else -> { Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize().then(if (tool == StudioTool.Crop) Modifier.pointerInput(stack) {
                    // A drag moves the part that stays when the cut is closer than the whole.
                    detectDragGestures { change, amount ->
                        change.consume()
                        val g = Geometry.of(latest.present.step(Tool.Crop)?.values ?: FloatArray(0))
                        commitCrop(latest.present, g.copy(panX = (g.panX - amount.x * 3f / box.width.coerceAtLeast(1)).coerceIn(-1f, 1f), panY = (g.panY - amount.y * 3f / box.height.coerceAtLeast(1)).coerceIn(-1f, 1f)), ::tweak)
                    }
                } else if (tool == StudioTool.Lens) Modifier.pointerInput(tool) {
                    detectTapGestures { moveLens(it) }
                }.pointerInput(tool) { detectDragGestures { change, _ -> change.consume(); moveLens(change.position) } } else if (tool == StudioTool.White && picking) Modifier.pointerInput(picking) { detectTapGestures { pickAt(it) } }
                else if (tool == StudioTool.Selective) Modifier.pointerInput(tool) { detectTapGestures { tapPoint(it) } }.pointerInput(tool) { detectDragGestures { change, _ -> change.consume(); dragPoint(change.position) } }
                else if (tool == StudioTool.Brush) Modifier.pointerInput(tool) { detectTapGestures { beginStroke(it) } }.pointerInput(tool) { detectDragGestures(onDragStart = { beginStroke(it) }) { change, _ -> change.consume(); growStroke(change.position) } }
                else if (tool == StudioTool.Gradient) Modifier.pointerInput(tool) { detectTapGestures { moveGradient(it) } }.pointerInput(tool) { detectDragGestures { change, _ -> change.consume(); moveGradient(change.position) } }
                else if (tool == StudioTool.Text) Modifier.pointerInput(tool) { detectTapGestures { moveText(it) } }.pointerInput(tool) { detectDragGestures { change, _ -> change.consume(); moveText(change.position) } }
                else if (tool == StudioTool.Heal) Modifier.pointerInput(tool) { detectTapGestures { healAt(it) } } else Modifier), contentScale = ContentScale.Fit)
                if (!comparing && (tool == StudioTool.Selective || tool == StudioTool.Heal)) {
                    val accent = LocalAccent.current
                    Canvas(Modifier.fillMaxSize()) {
                        val k = minOf(size.width / bitmap.width, size.height / bitmap.height)
                        val ox = (size.width - bitmap.width * k) / 2f; val oy = (size.height - bitmap.height * k) / 2f
                        val side = maxOf(bitmap.width, bitmap.height) * k
                        if (tool == StudioTool.Selective) points().forEachIndexed { i, p ->
                            val c = Offset(ox + p.x * bitmap.width * k, oy + p.y * bitmap.height * k)
                            drawCircle(Color.White.copy(alpha = 0.5f), p.radius * side, c, style = Stroke(1.5f))
                            drawCircle(if (i == sel) accent else Color.White, 9.dp.toPx(), c, style = Stroke(3f))
                        } else {
                            val o = original
                            val inv = o?.let { Mat3.inverse(GeometryMath.toSource(Geometry.of(stack.step(Tool.Crop)?.values ?: FloatArray(0)), it.width, it.height)) }
                            if (inv != null) Heal.of(stack.step(Tool.Heal)?.values ?: FloatArray(0)).spots.forEach { sp ->
                                val q = Mat3.apply(inv, sp.x.toDouble(), sp.y.toDouble())
                                drawCircle(accent, sp.r * side, Offset(ox + q[0].toFloat() * bitmap.width * k, oy + q[1].toFloat() * bitmap.height * k), style = Stroke(2f))
                            }
                        }
                    }
                } }
            }
            // A finger held on the button shows the picture as it was.
            Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).pointerInput(Unit) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); comparing = true; do { val e = awaitPointerEvent(PointerEventPass.Initial) } while (e.changes.any { it.pressed }); comparing = false }
            }.background(Color(0x99000000)).padding(10.dp).testTag("studio:compare")) { PhotoIconView(PhotoIcon.Compare, size = 24.dp, color = Color.White) }
        } }
        val panel: @Composable (Modifier) -> Unit = { m -> Column(m.fillMaxWidth().background(Color(0xFF1B1B1B)).padding(horizontal = 16.dp, vertical = 8.dp).verticalScroll(rememberScrollState()).testTag("studio:panel")) {
            if (studio.cpu) Label(stringResource(R.string.ps_cpu))
            when (tool) {
                StudioTool.Crop -> CropPanel(stack, ::commit, ::tweak)
                StudioTool.Tune -> TunePanel(stack, ::commit, ::tweak)
                StudioTool.Curves -> CurvesPanel(stack, ::commit, ::tweak)
                StudioTool.White -> WhitePanel(stack, picking, { picking = it }, ::commit, ::tweak)
                StudioTool.Colour -> ColourPanel(stack, ::commit, ::tweak)
                StudioTool.Details -> DetailsPanel(stack, ::commit, ::tweak)
                StudioTool.Tonality -> TonalityPanel(stack, ::commit, ::tweak)
                StudioTool.Vignette -> VignettePanel(stack, ::commit, ::tweak)
                StudioTool.Looks -> LooksPanel(stack, thumbs, ::commit)
                StudioTool.Mono -> MonoPanel(stack, ::commit, ::tweak)
                StudioTool.Grain -> GrainPanel(stack, ::commit, ::tweak)
                StudioTool.Lens -> LensPanel(stack, ::commit, ::tweak)
                StudioTool.Selective -> SelectivePanel(stack, sel, { sel = it }, ::commit, ::tweak)
                StudioTool.Brush -> BrushPanel(stack, erase, { erase = it }, brushSize, { brushSize = it }, ::commit, ::tweak)
                StudioTool.Heal -> HealPanel(stack, healSize, { healSize = it }, ::commit)
                StudioTool.Perspective -> PerspectivePanel(stack, ::commit, ::tweak)
                StudioTool.Frame -> FramePanel(stack, ::commit, ::tweak)
                StudioTool.Text -> TextPanel(stack, ::commit, ::tweak)
                StudioTool.Overlay -> OverlayPanel(stack, { picker.launch(arrayOf("image/*")) }, ::commit, ::tweak)
                StudioTool.Portrait -> PortraitPanel(stack, ::commit, ::tweak)
                StudioTool.Gradient -> GradientPanel(stack, ::commit, ::tweak)
                StudioTool.Denoise -> DenoisePanel(stack, ::commit, ::tweak)
                StudioTool.LensFix -> LensFixPanel(stack, ::commit, ::tweak)
                StudioTool.Hdr -> HdrPanel(stack, ::commit, ::tweak)
                StudioTool.Steps -> StepsPanel(stack, { tool = it }, ::commit)
            }
        } }
        val tools: @Composable () -> Unit = { Row(Modifier.fillMaxWidth().background(LocalMetroColors.current.containers.getOrElse(0) { LocalMetroColors.current.surface }).horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ToolButton(PhotoIcon.Looks, R.string.ps_tool_looks, "studio:tool:looks", tool == StudioTool.Looks) { tool = StudioTool.Looks }
            ToolButton(PhotoIcon.Sliders, R.string.ps_tool_tune, "studio:tool:tune", tool == StudioTool.Tune) { tool = StudioTool.Tune }
            ToolButton(PhotoIcon.Curve, R.string.ps_tool_curves, "studio:tool:curves", tool == StudioTool.Curves) { tool = StudioTool.Curves }
            ToolButton(PhotoIcon.Drop, R.string.ps_tool_white, "studio:tool:white", tool == StudioTool.White) { tool = StudioTool.White }
            ToolButton(PhotoIcon.Palette, R.string.ps_tool_colour, "studio:tool:colour", tool == StudioTool.Colour) { tool = StudioTool.Colour }
            ToolButton(PhotoIcon.Detail, R.string.ps_tool_details, "studio:tool:details", tool == StudioTool.Details) { tool = StudioTool.Details }
            ToolButton(PhotoIcon.Tonal, R.string.ps_tool_tonality, "studio:tool:tonality", tool == StudioTool.Tonality) { tool = StudioTool.Tonality }
            ToolButton(PhotoIcon.Vignette, R.string.ps_tool_vignette, "studio:tool:vignette", tool == StudioTool.Vignette) { tool = StudioTool.Vignette }
            ToolButton(PhotoIcon.Mono, R.string.ps_tool_bw, "studio:tool:bw", tool == StudioTool.Mono) { tool = StudioTool.Mono }
            ToolButton(PhotoIcon.Grain, R.string.ps_tool_grain, "studio:tool:grain", tool == StudioTool.Grain) { tool = StudioTool.Grain }
            ToolButton(PhotoIcon.Lens, R.string.ps_tool_lens, "studio:tool:lens", tool == StudioTool.Lens) { tool = StudioTool.Lens }
            ToolButton(PhotoIcon.Pin, R.string.ps_tool_selective, "studio:tool:selective", tool == StudioTool.Selective) { tool = StudioTool.Selective }
            ToolButton(PhotoIcon.Brush, R.string.ps_tool_brush, "studio:tool:brush", tool == StudioTool.Brush) { tool = StudioTool.Brush }
            ToolButton(PhotoIcon.Heal, R.string.ps_tool_heal, "studio:tool:heal", tool == StudioTool.Heal) { tool = StudioTool.Heal }
            ToolButton(PhotoIcon.Perspective, R.string.ps_tool_perspective, "studio:tool:perspective", tool == StudioTool.Perspective) { tool = StudioTool.Perspective }
            ToolButton(PhotoIcon.Frame, R.string.ps_tool_frame, "studio:tool:frame", tool == StudioTool.Frame) { tool = StudioTool.Frame }
            ToolButton(PhotoIcon.TextT, R.string.ps_tool_text, "studio:tool:text", tool == StudioTool.Text) { tool = StudioTool.Text }
            ToolButton(PhotoIcon.Double, R.string.ps_tool_double, "studio:tool:double", tool == StudioTool.Overlay) { tool = StudioTool.Overlay }
            ToolButton(PhotoIcon.Portrait, R.string.ps_tool_portrait, "studio:tool:portrait", tool == StudioTool.Portrait) { tool = StudioTool.Portrait }
            ToolButton(PhotoIcon.Gradient, R.string.ps_tool_gradient, "studio:tool:gradient", tool == StudioTool.Gradient) { tool = StudioTool.Gradient }
            ToolButton(PhotoIcon.Denoise, R.string.ps_tool_denoise, "studio:tool:denoise", tool == StudioTool.Denoise) { tool = StudioTool.Denoise }
            ToolButton(PhotoIcon.LensFix, R.string.ps_tool_lensfix, "studio:tool:lensfix", tool == StudioTool.LensFix) { tool = StudioTool.LensFix }
            ToolButton(PhotoIcon.Hdr, R.string.ps_tool_hdr, "studio:tool:hdr", tool == StudioTool.Hdr) { tool = StudioTool.Hdr }
            ToolButton(PhotoIcon.CropTool, R.string.ps_tool_crop, "studio:tool:crop", tool == StudioTool.Crop) { tool = StudioTool.Crop }
            ToolButton(PhotoIcon.Select, R.string.ps_tool_steps, "studio:tool:steps", tool == StudioTool.Steps) { tool = StudioTool.Steps }
        } }
        // A phone: the picture over the panel over the tools. A tablet: the picture beside a column with the panel and the tools.
        if (wide) Row(Modifier.weight(1f).fillMaxWidth()) {
            picture(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(380.dp).fillMaxHeight()) { panel(Modifier.weight(1f)); tools() }
        } else {
            picture(Modifier.weight(1f).fillMaxWidth())
            panel(Modifier.height(190.dp))
            tools()
        }
    }
    if (choosing) {
        val (ow, oh) = photoSize
        // The same size, then three smaller ones (not under about a megapixel).
        val scales = listOf(1f, 0.75f, 0.5f, 0.25f).filter { it == 1f || maxOf(ow, oh) * it >= 1024f }
        var pick by remember { mutableIntStateOf(0) }
        val labels = scales.map { k -> if (k == 1f) stringResource(R.string.ps_size_same, ow, oh) else stringResource(R.string.ps_size_less, (k * 100).roundToInt(), (ow * k).roundToInt(), (oh * k).roundToInt()) }
        HubDialog({ choosing = false }, "studio:size") {
            MetroText(stringResource(R.string.ps_size_title), size = 22.sp)
            ChoiceList(labels, pick, { pick = it })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(R.string.hf_edit_save), Modifier.testTag("studio:size:ok"), onClick = { choosing = false; save(scales[pick]) })
                MetroButton(stringResource(R.string.ph_cancel), onClick = { choosing = false })
            }
        }
    }
    }
}

/** The original, small, kept for the button that compares. */
private var original by mutableStateOf<Bitmap?>(null)

@Composable
private fun Chip(icon: PhotoIcon, label: String, enabled: Boolean, tag: String, click: () -> Unit) {
    Row(Modifier.metroPress(onClick = { if (enabled) click() }).padding(horizontal = 8.dp, vertical = 6.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PhotoIconView(icon, size = 20.dp, color = if (enabled) LocalMetroColors.current.foreground else Color.DarkGray)
        MetroText(label, size = 14.sp, color = if (enabled) LocalMetroColors.current.foreground else Color.DarkGray)
    }
}

@Composable
private fun ToolButton(icon: PhotoIcon, label: Int, tag: String, on: Boolean, click: () -> Unit) {
    val color = if (on) LocalAccent.current else LocalMetroColors.current.foreground
    Column(Modifier.metroPress(onClick = click).padding(horizontal = 14.dp, vertical = 4.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        PhotoIconView(icon, size = 24.dp, color = color)
        MetroText(stringResource(label), size = 12.sp, color = color, maxLines = 1, weight = FontWeight.Normal)
    }
}

@Composable
private fun Label(text: String) = MetroText(text, size = 14.sp, color = Color.Gray)

/** The stack with the crop step changed to [g]; [put] is the way it is stored (a drag of a cursor is one step of the history). */
private fun commitCrop(stack: PhotoStack, g: Geometry, put: (PhotoStack) -> Unit) = put(stack.with(Step(Tool.Crop, g.toValues()), neutral = g.neutral))

@Composable
private fun TunePanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val t = Tune.of(stack.step(Tool.Tune)?.values ?: FloatArray(0))
    fun put(next: Tune, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Tune, next.toValues()), neutral = next.neutral))
    val rows = listOf(
        Triple(R.string.ps_t_brightness, t.brightness) { v: Float -> t.copy(brightness = v) },
        Triple(R.string.ps_t_contrast, t.contrast) { v: Float -> t.copy(contrast = v) },
        Triple(R.string.ps_t_saturation, t.saturation) { v: Float -> t.copy(saturation = v) },
        Triple(R.string.ps_t_ambience, t.ambience) { v: Float -> t.copy(ambience = v) },
        Triple(R.string.ps_t_highlights, t.highlights) { v: Float -> t.copy(highlights = v) },
        Triple(R.string.ps_t_shadows, t.shadows) { v: Float -> t.copy(shadows = v) },
        Triple(R.string.ps_t_warmth, t.warmth) { v: Float -> t.copy(warmth = v) },
    )
    rows.forEach { (name, value, set) ->
        Label("${stringResource(name)}  ${(value * 100).toInt()}")
        MetroSlider(sliderOf(value), { put(set(valueOf(it)), tweak) }, stringResource(name), Modifier.testTag("studio:tune:$name"))
    }
    if (!t.neutral) MetroButton(stringResource(R.string.ve_adj_reset), Modifier.fillMaxWidth().testTag("studio:tune:reset")) { put(Tune(), commit) }
}

@Composable
private fun CropPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val g = Geometry.of(stack.step(Tool.Crop)?.values ?: FloatArray(0))
    ChoiceRow(listOf(stringResource(R.string.ve_crop_original), "1:1", "4:3", "16:9", "9:16"), g.shape.ordinal, { commitCrop(stack, g.copy(shape = CropShape.entries[it], zoom = 1f, panX = 0f, panY = 0f), commit) }, Modifier.testTag("studio:crop:shape"))
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroButton(stringResource(R.string.ps_rotate_left), Modifier.weight(1f).testTag("studio:crop:left")) { commitCrop(stack, g.copy(turns = (g.turns + 3) % 4, panX = 0f, panY = 0f), commit) }
        MetroButton(stringResource(R.string.ps_rotate_right), Modifier.weight(1f).testTag("studio:crop:right")) { commitCrop(stack, g.copy(turns = (g.turns + 1) % 4, panX = 0f, panY = 0f), commit) }
        MetroButton(stringResource(R.string.ps_flip), Modifier.weight(1f).testTag("studio:crop:flip")) { commitCrop(stack, g.copy(flip = !g.flip), commit) }
    }
    Label("${stringResource(R.string.ps_straighten)}  ${"%.1f".format(java.util.Locale.US, g.angle)}°")
    MetroSlider(g.angle / 90f + 0.5f, { commitCrop(stack, g.copy(angle = ((it - 0.5f) * 90f).let { a -> if (abs(a) < 0.5f) 0f else a }), tweak) }, stringResource(R.string.ps_straighten), Modifier.testTag("studio:crop:angle"))
    Label(stringResource(R.string.ve_crop_zoom))
    MetroSlider((g.zoom - 1f) / 3f, { commitCrop(stack, g.copy(zoom = 1f + it * 3f), tweak) }, stringResource(R.string.ve_crop_zoom), Modifier.testTag("studio:crop:zoom"))
    Label(stringResource(R.string.ve_crop_hint))
}

/** A cursor with its name and value: from -1 to 1 (shown as -100 to 100, the middle is zero) or, when [signed] is false, from 0 to 1. */
@Composable
private fun Slide(label: Int, value: Float, tag: String, signed: Boolean = true, track: Brush? = null, set: (Float) -> Unit) {
    Label("${stringResource(label)}  ${(value * 100).toInt()}")
    MetroSlider(if (signed) sliderOf(value) else value, { set(if (signed) valueOf(it) else it) }, stringResource(label), Modifier.testTag(tag), track)
}

@Composable
private fun Reset(show: Boolean, tag: String, click: () -> Unit) {
    if (show) MetroButton(stringResource(R.string.ve_adj_reset), Modifier.fillMaxWidth().testTag(tag), onClick = click)
}

@Composable
private fun CurvesPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    var which by remember { mutableIntStateOf(0) }
    val v = CurveMath.fixed(stack.step(Tool.Curves)?.values ?: FloatArray(0))
    val now by rememberUpdatedState(v)
    val stackNow by rememberUpdatedState(stack)
    val tweakNow by rememberUpdatedState(tweak)
    fun put(next: FloatArray, f: (PhotoStack) -> Unit) = f(stackNow.with(Step(Tool.Curves, next), neutral = CurveMath.neutral(next)))
    fun move(point: Int, y: Float, height: Float) = put(now.copyOf().also { it[which * CurveMath.POINTS + point] = (1f - y / height).coerceIn(0f, 1f) }, tweakNow)
    val ink = listOf(Color.White, Color(0xFFE53935), Color(0xFF43A047), Color(0xFF1E88E5))[which]
    ChoiceRow(listOf(R.string.ps_c_all, R.string.ps_c_red, R.string.ps_c_green, R.string.ps_c_blue).map { stringResource(it) }, which, { which = it }, Modifier.testTag("studio:curves:which"))
    Canvas(
        Modifier.fillMaxWidth().padding(top = 6.dp).height(120.dp).background(Color(0xFF101010)).testTag("studio:curves:canvas")
            .pointerInput(which) { detectTapGestures { o -> move(((o.x / size.width) * (CurveMath.POINTS - 1)).roundToInt().coerceIn(0, CurveMath.POINTS - 1), o.y, size.height.toFloat()) } }
            .pointerInput(which) {
                var point = 0
                detectDragGestures(onDragStart = { o -> point = ((o.x / size.width) * (CurveMath.POINTS - 1)).roundToInt().coerceIn(0, CurveMath.POINTS - 1); move(point, o.y, size.height.toFloat()) }) { change, _ -> change.consume(); move(point, change.position.y, size.height.toFloat()) }
            },
    ) {
        for (i in 1..3) { drawLine(Color(0xFF2A2A2A), Offset(size.width * i / 4f, 0f), Offset(size.width * i / 4f, size.height)); drawLine(Color(0xFF2A2A2A), Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f)) }
        val lut = CurveMath.lut(v, which * CurveMath.POINTS)
        val line = Path()
        for (i in 0..63) { val x = size.width * i / 63f; val y = size.height * (1f - lut[i * 255 / 63]); if (i == 0) line.moveTo(x, y) else line.lineTo(x, y) }
        drawPath(line, ink, style = Stroke(3f))
        for (i in 0 until CurveMath.POINTS) drawCircle(ink, 7f, Offset(size.width * i / (CurveMath.POINTS - 1f), size.height * (1f - v[which * CurveMath.POINTS + i])))
    }
    Label(stringResource(R.string.ps_c_hint))
    Reset(!CurveMath.neutral(v), "studio:curves:reset") { put(CurveMath.identity(), commit) }
}

@Composable
private fun WhitePanel(stack: PhotoStack, picking: Boolean, setPicking: (Boolean) -> Unit, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val w = WhiteBalance.of(stack.step(Tool.WhiteBalance)?.values ?: FloatArray(0))
    fun put(next: WhiteBalance, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.WhiteBalance, next.toValues()), neutral = next.neutral))
    Slide(R.string.ps_wb_temperature, w.temperature, "studio:wb:temperature", track = Brush.horizontalGradient(listOf(Color(0xFF4A90E2), Color(0xFFF5A623)))) { put(w.copy(temperature = it), tweak) }
    Slide(R.string.ps_wb_tint, w.tint, "studio:wb:tint", track = Brush.horizontalGradient(listOf(Color(0xFF43A047), Color(0xFFD81B60)))) { put(w.copy(tint = it), tweak) }
    MetroButton(stringResource(R.string.ps_wb_pick), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("studio:wb:pick")) { setPicking(!picking) }
    if (picking) Label(stringResource(R.string.ps_wb_pick_hint))
    Reset(!w.neutral, "studio:wb:reset") { put(WhiteBalance(), commit) }
}

private val SWATCHES = listOf(0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFFD81B60).map { Color(it) }
private val SWATCH_NAMES = listOf(R.string.ps_n_red, R.string.ps_n_orange, R.string.ps_n_yellow, R.string.ps_n_green, R.string.ps_n_aqua, R.string.ps_n_blue, R.string.ps_n_purple, R.string.ps_n_magenta)

@Composable
private fun ColourPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    var which by remember { mutableIntStateOf(0) }
    val v = HslMath.fixed(stack.step(Tool.Hsl)?.values ?: FloatArray(0))
    fun put(next: FloatArray, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Hsl, next), neutral = HslMath.neutral(next)))
    fun set(k: Int, x: Float, f: (PhotoStack) -> Unit) = put(v.copyOf().also { it[which * 3 + k] = x }, f)
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        SWATCHES.forEachIndexed { i, c ->
            val name = stringResource(SWATCH_NAMES[i])
            Box(Modifier.size(34.dp).clip(CircleShape).background(c).border(if (i == which) 3.dp else 0.dp, Color.White, CircleShape).metroPress(onClick = { which = i }).semantics { contentDescription = name }.testTag("studio:colour:$i"))
        }
    }
    Slide(R.string.ps_col_hue, v[which * 3], "studio:colour:hue") { set(0, it, tweak) }
    Slide(R.string.ps_col_sat, v[which * 3 + 1], "studio:colour:sat") { set(1, it, tweak) }
    Slide(R.string.ps_col_lum, v[which * 3 + 2], "studio:colour:lum") { set(2, it, tweak) }
    Reset(!HslMath.neutral(v), "studio:colour:reset") { put(FloatArray(HslMath.COLORS * 3), commit) }
}

@Composable
private fun DetailsPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val d = Details.of(stack.step(Tool.Details)?.values ?: FloatArray(0))
    fun put(next: Details, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Details, next.toValues()), neutral = next.neutral))
    Slide(R.string.ps_d_structure, d.structure, "studio:details:structure") { put(d.copy(structure = it), tweak) }
    Slide(R.string.ps_d_sharpen, d.sharpen, "studio:details:sharpen") { put(d.copy(sharpen = it), tweak) }
    Reset(!d.neutral, "studio:details:reset") { put(Details(), commit) }
}

@Composable
private fun TonalityPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val t = Tonality.of(stack.step(Tool.Tonality)?.values ?: FloatArray(0))
    fun put(next: Tonality, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Tonality, next.toValues()), neutral = next.neutral))
    Slide(R.string.ps_z_low, t.low, "studio:tonality:low") { put(t.copy(low = it), tweak) }
    Slide(R.string.ps_z_mid, t.mid, "studio:tonality:mid") { put(t.copy(mid = it), tweak) }
    Slide(R.string.ps_z_high, t.high, "studio:tonality:high") { put(t.copy(high = it), tweak) }
    Reset(!t.neutral, "studio:tonality:reset") { put(Tonality(), commit) }
}

@Composable
private fun VignettePanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val v = Vignette.of(stack.step(Tool.Vignette)?.values ?: FloatArray(0))
    // The size and softness are kept while the amount is zero, so they can be set before the amount.
    fun put(next: Vignette, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Vignette, next.toValues()), neutral = next == Vignette()))
    Slide(R.string.ps_v_amount, v.amount, "studio:vignette:amount") { put(v.copy(amount = it), tweak) }
    Slide(R.string.ps_v_size, v.size, "studio:vignette:size", signed = false) { put(v.copy(size = it), tweak) }
    Slide(R.string.ps_v_feather, v.feather, "studio:vignette:feather", signed = false) { put(v.copy(feather = it), tweak) }
    Reset(v != Vignette(), "studio:vignette:reset") { put(Vignette(), commit) }
}

@Composable
private fun LooksPanel(stack: PhotoStack, thumbs: List<Bitmap>, commit: (PhotoStack) -> Unit) {
    val now = Looks.current(stack)
    if (thumbs.isEmpty()) { MetroText(stringResource(R.string.ve_loading), size = 16.sp); return }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Looks.all.forEachIndexed { i, look ->
            val name = stringResource(look.name)
            Column(Modifier.metroPress(onClick = { commit(Looks.apply(stack, look)) }).semantics { contentDescription = name }.testTag("studio:look:$i"), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(thumbs[i].asImageBitmap(), null, Modifier.size(width = 84.dp, height = 64.dp).border(if (i == now) 3.dp else 0.dp, LocalAccent.current), contentScale = ContentScale.Crop)
                MetroText(name, size = 12.sp, color = if (i == now) LocalAccent.current else LocalMetroColors.current.foreground, maxLines = 1, weight = FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun MonoPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val b = BlackWhite.of(stack.step(Tool.BlackWhite)?.values ?: FloatArray(0))
    fun put(next: BlackWhite, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.BlackWhite, next.toValues()), neutral = next.neutral))
    val names = listOf(R.string.ps_bw_neutral, R.string.ps_n_red, R.string.ps_n_yellow, R.string.ps_n_green, R.string.ps_n_blue).map { stringResource(it) }
    ChoiceRow(names, if (b.neutral) -1 else b.filter, { put(BlackWhite(it, if (b.neutral) 1f else b.amount), commit) }, Modifier.testTag("studio:bw:filter"))
    Slide(R.string.ps_bw_amount, b.amount, "studio:bw:amount", signed = false) { put(b.copy(amount = it), tweak) }
    Reset(!b.neutral, "studio:bw:reset") { put(BlackWhite(), commit) }
}

@Composable
private fun GrainPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val g = Grain.of(stack.step(Tool.Grain)?.values ?: FloatArray(0))
    fun put(next: Grain, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Grain, next.toValues()), neutral = next == Grain()))
    Slide(R.string.ps_g_amount, g.amount, "studio:grain:amount", signed = false) { put(g.copy(amount = it), tweak) }
    Slide(R.string.ps_g_size, g.size, "studio:grain:size", signed = false) { put(g.copy(size = it), tweak) }
    Reset(g != Grain(), "studio:grain:reset") { put(Grain(), commit) }
}

@Composable
private fun LensPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val l = LensBlur.of(stack.step(Tool.Lens)?.values ?: FloatArray(0))
    fun put(next: LensBlur, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Lens, next.toValues()), neutral = next == LensBlur()))
    ChoiceRow(listOf(R.string.ps_l_circle, R.string.ps_l_linear).map { stringResource(it) }, if (l.linear) 1 else 0, { put(l.copy(linear = it == 1), commit) }, Modifier.testTag("studio:lens:kind"))
    Slide(R.string.ps_l_amount, l.amount, "studio:lens:amount", signed = false) { put(l.copy(amount = it), tweak) }
    Slide(R.string.ps_l_size, l.size, "studio:lens:size", signed = false) { put(l.copy(size = it), tweak) }
    Slide(R.string.ps_l_soft, l.feather, "studio:lens:soft", signed = false) { put(l.copy(feather = it), tweak) }
    if (l.linear) Slide(R.string.ps_l_angle, l.angle, "studio:lens:angle") { put(l.copy(angle = it), tweak) }
    Label(stringResource(R.string.ps_l_hint))
    Reset(l != LensBlur(), "studio:lens:reset") { put(LensBlur(), commit) }
}


@Composable
private fun SelectivePanel(stack: PhotoStack, sel: Int, choose: (Int) -> Unit, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val pts = Selective.of(stack.step(Tool.Selective)?.values ?: FloatArray(0)).points
    fun put(p: List<SelPoint>, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Selective, Selective(p).toValues()), neutral = p.isEmpty()))
    val p = pts.getOrNull(sel)
    // A point can also be put in the middle with a button, for those who cannot touch the picture (a screen reader).
    val add = { put(pts + SelPoint(0.5f, 0.5f), commit); choose(pts.size) }
    if (p == null) {
        Label(stringResource(R.string.ps_s_hint))
        if (pts.size < Selective.MAX) MetroButton(stringResource(R.string.ps_s_add), Modifier.fillMaxWidth().testTag("studio:sel:add"), onClick = add)
        Reset(pts.isNotEmpty(), "studio:sel:reset") { put(emptyList(), commit) }; return
    }
    fun set(n: SelPoint, f: (PhotoStack) -> Unit) = put(pts.mapIndexed { i, q -> if (i == sel) n else q }, f)
    Label("${stringResource(R.string.ps_s_radius)}  ${(p.radius * 100).toInt()}")
    MetroSlider((p.radius - 0.02f) / 0.58f, { set(p.copy(radius = 0.02f + it * 0.58f), tweak) }, stringResource(R.string.ps_s_radius), Modifier.testTag("studio:sel:radius"))
    Slide(R.string.ps_t_brightness, p.brightness, "studio:sel:brightness") { set(p.copy(brightness = it), tweak) }
    Slide(R.string.ps_t_contrast, p.contrast, "studio:sel:contrast") { set(p.copy(contrast = it), tweak) }
    Slide(R.string.ps_t_saturation, p.saturation, "studio:sel:saturation") { set(p.copy(saturation = it), tweak) }
    Slide(R.string.ps_d_structure, p.structure, "studio:sel:structure") { set(p.copy(structure = it), tweak) }
    if (pts.size < Selective.MAX) MetroButton(stringResource(R.string.ps_s_add), Modifier.fillMaxWidth().testTag("studio:sel:add"), onClick = add)
    MetroButton(stringResource(R.string.ps_s_delete), Modifier.fillMaxWidth().testTag("studio:sel:delete")) { put(pts.filterIndexed { i, _ -> i != sel }, commit); choose(-1) }
}

@Composable
private fun BrushPanel(stack: PhotoStack, erase: Boolean, setErase: (Boolean) -> Unit, size: Float, setSize: (Float) -> Unit, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val b = PaintBrush.of(stack.step(Tool.Brush)?.values ?: FloatArray(0))
    fun put(n: PaintBrush, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Brush, n.toValues()), neutral = n.neutral))
    Label(stringResource(R.string.ps_b_hint))
    ChoiceRow(listOf(stringResource(R.string.ps_b_paint), stringResource(R.string.ps_b_erase)), if (erase) 1 else 0, { setErase(it == 1) }, Modifier.testTag("studio:brush:mode"))
    Label(stringResource(R.string.ps_b_size))
    MetroSlider((size - 0.005f) / 0.095f, { setSize(0.005f + it * 0.095f) }, stringResource(R.string.ps_b_size), Modifier.testTag("studio:brush:size"))
    Slide(R.string.ps_b_exposure, b.exposure, "studio:brush:exposure") { put(b.copy(exposure = it), tweak) }
    Slide(R.string.ps_t_warmth, b.warmth, "studio:brush:warmth") { put(b.copy(warmth = it), tweak) }
    Slide(R.string.ps_t_saturation, b.saturation, "studio:brush:saturation") { put(b.copy(saturation = it), tweak) }
    Slide(R.string.ps_t_contrast, b.contrast, "studio:brush:contrast") { put(b.copy(contrast = it), tweak) }
    if (b.strokes.isNotEmpty()) MetroButton(stringResource(R.string.ps_b_clear), Modifier.fillMaxWidth().testTag("studio:brush:clear")) { put(b.copy(strokes = emptyList()), commit) }
    Reset(!b.neutral, "studio:brush:reset") { put(PaintBrush(), commit) }
}

@Composable
private fun HealPanel(stack: PhotoStack, size: Float, setSize: (Float) -> Unit, commit: (PhotoStack) -> Unit) {
    val spots = Heal.of(stack.step(Tool.Heal)?.values ?: FloatArray(0)).spots
    fun put(s: List<HealSpot>) = commit(stack.with(Step(Tool.Heal, Heal(s).toValues()), neutral = s.isEmpty()))
    Label(stringResource(R.string.ps_h_hint))
    Label(stringResource(R.string.ps_h_size))
    MetroSlider((size - 0.005f) / 0.075f, { setSize(0.005f + it * 0.075f) }, stringResource(R.string.ps_h_size), Modifier.testTag("studio:heal:size"))
    if (spots.isNotEmpty()) MetroButton(stringResource(R.string.ps_h_last), Modifier.fillMaxWidth().testTag("studio:heal:last")) { put(spots.dropLast(1)) }
    Reset(spots.isNotEmpty(), "studio:heal:reset") { put(emptyList()) }
}


@Composable
private fun PerspectivePanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val p = Perspective.of(stack.step(Tool.Perspective)?.values ?: FloatArray(0))
    fun put(n: Perspective, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Perspective, n.toValues()), neutral = n.neutral))
    Slide(R.string.ps_p_vertical, p.vertical, "studio:persp:vertical") { put(p.copy(vertical = it), tweak) }
    Slide(R.string.ps_p_horizontal, p.horizontal, "studio:persp:horizontal") { put(p.copy(horizontal = it), tweak) }
    Reset(!p.neutral, "studio:persp:reset") { put(Perspective(), commit) }
}

private val PAPER = listOf(Color.White, Color.Black) + SWATCHES

/** A row of colours to pick from. */
@Composable
private fun Swatches(r: Float, g: Float, b: Float, tag: String, pick: (Color) -> Unit) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PAPER.forEachIndexed { i, c ->
            val on = abs(c.red - r) < 0.01f && abs(c.green - g) < 0.01f && abs(c.blue - b) < 0.01f
            Box(Modifier.size(36.dp).background(c).border(if (on) 3.dp else 1.dp, if (on) accent else Color.Gray).metroPress(onClick = { pick(c) }).testTag("$tag:$i"))
        }
    }
}

@Composable
private fun FramePanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val f = PictureFrame.of(stack.step(Tool.Frame)?.values ?: FloatArray(0))
    fun put(n: PictureFrame, h: (PhotoStack) -> Unit) = h(stack.with(Step(Tool.Frame, n.toValues()), neutral = n.neutral))
    ChoiceRow(listOf(stringResource(R.string.ps_f_colour), stringResource(R.string.ps_f_mirror)), if (f.mirror) 1 else 0, { put(f.copy(mirror = it == 1, width = if (f.width == 0f) 0.08f else f.width), commit) }, Modifier.testTag("studio:frame:mode"))
    Slide(R.string.ps_f_width, f.width / PictureFrame.MAX_WIDTH, "studio:frame:width", signed = false) { put(f.copy(width = it * PictureFrame.MAX_WIDTH), tweak) }
    if (!f.mirror) {
        Slide(R.string.ps_f_corner, f.corner, "studio:frame:corner", signed = false) { put(f.copy(corner = it), tweak) }
        Swatches(f.r, f.g, f.b, "studio:frame:colour") { put(f.copy(r = it.red, g = it.green, b = it.blue), commit) }
    }
    Reset(!f.neutral, "studio:frame:reset") { put(PictureFrame(), commit) }
}

@Composable
private fun TextPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val t = TextMark.of(stack.step(Tool.Text)?.values ?: FloatArray(0))
    fun put(n: TextMark, h: (PhotoStack) -> Unit) = h(stack.with(Step(Tool.Text, n.toValues()), neutral = n.neutral))
    MetroTextField(t.text, { put(t.copy(text = it.take(TextMark.MAX_LENGTH)), tweak) }, stringResource(R.string.ps_x_field), Modifier.testTag("studio:text:field"), singleLine = false)
    Label(stringResource(R.string.ps_x_hint))
    Label(stringResource(R.string.ps_x_size))
    MetroSlider((t.size - 0.02f) / 0.28f, { put(t.copy(size = 0.02f + it * 0.28f), tweak) }, stringResource(R.string.ps_x_size), Modifier.testTag("studio:text:size"))
    Swatches(t.r, t.g, t.b, "studio:text:colour") { put(t.copy(r = it.red, g = it.green, b = it.blue), commit) }
    ChoiceRow(listOf(stringResource(R.string.ps_x_plain), stringResource(R.string.ps_x_shadow)), if (t.shadow) 1 else 0, { put(t.copy(shadow = it == 1), commit) }, Modifier.testTag("studio:text:shadow"))
}

@Composable
private fun OverlayPanel(stack: PhotoStack, pick: () -> Unit, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val e = DoubleExposure.of(stack.step(Tool.Double)?.values ?: FloatArray(0))
    fun put(n: DoubleExposure, h: (PhotoStack) -> Unit) = h(stack.with(Step(Tool.Double, n.toValues()), neutral = n.neutral))
    if (e.neutral) { Label(stringResource(R.string.ps_d_hint)); MetroButton(stringResource(R.string.ps_d_pick), Modifier.fillMaxWidth().testTag("studio:double:pick"), onClick = pick); return }
    ChoiceRow(listOf(R.string.ps_d_mix, R.string.ps_d_screen, R.string.ps_d_multiply, R.string.ps_d_lighten).map { stringResource(it) }, e.mode, { put(e.copy(mode = it), commit) }, Modifier.testTag("studio:double:mode"))
    Slide(R.string.ps_d_amount, e.amount, "studio:double:amount", signed = false) { put(e.copy(amount = it), tweak) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroButton(stringResource(R.string.ps_d_change), Modifier.weight(1f).testTag("studio:double:change"), onClick = pick)
        MetroButton(stringResource(R.string.ps_d_remove), Modifier.weight(1f).testTag("studio:double:remove")) { put(DoubleExposure(), commit) }
    }
}

@Composable
private fun PortraitPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val p = Portrait.of(stack.step(Tool.Portrait)?.values ?: FloatArray(0))
    fun put(n: Portrait, h: (PhotoStack) -> Unit) = h(stack.with(Step(Tool.Portrait, n.toValues()), neutral = n.neutral))
    Slide(R.string.ps_r_amount, p.amount, "studio:portrait:amount", signed = false) { put(Portrait(it), tweak) }
    Label(stringResource(R.string.ps_r_hint))
    Reset(!p.neutral, "studio:portrait:reset") { put(Portrait(), commit) }
}

@Composable
private fun GradientPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val g = Gradient.of(stack.step(Tool.Gradient)?.values ?: FloatArray(0))
    fun put(n: Gradient, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Gradient, n.toValues()), neutral = n.neutral))
    ChoiceRow(listOf(R.string.ps_gr_line, R.string.ps_gr_circle).map { stringResource(it) }, if (g.round) 1 else 0, { put(g.copy(round = it == 1), commit) }, Modifier.testTag("studio:gradient:kind"))
    ChoiceRow(listOf(R.string.ps_gr_this, R.string.ps_gr_other).map { stringResource(it) }, if (g.flip) 1 else 0, { put(g.copy(flip = it == 1), commit) }, Modifier.testTag("studio:gradient:side"))
    Slide(R.string.ps_b_exposure, g.exposure, "studio:gradient:exposure") { put(g.copy(exposure = it), tweak) }
    Slide(R.string.ps_t_warmth, g.warmth, "studio:gradient:warmth") { put(g.copy(warmth = it), tweak) }
    Slide(R.string.ps_t_saturation, g.saturation, "studio:gradient:saturation") { put(g.copy(saturation = it), tweak) }
    Slide(R.string.ps_t_contrast, g.contrast, "studio:gradient:contrast") { put(g.copy(contrast = it), tweak) }
    Slide(R.string.ps_l_soft, g.feather, "studio:gradient:soft", signed = false) { put(g.copy(feather = it), tweak) }
    if (g.round) Slide(R.string.ps_gr_size, g.size, "studio:gradient:size", signed = false) { put(g.copy(size = it), tweak) } else Slide(R.string.ps_l_angle, g.angle, "studio:gradient:angle") { put(g.copy(angle = it), tweak) }
    Label(stringResource(R.string.ps_gr_hint))
    Reset(g != Gradient(), "studio:gradient:reset") { put(Gradient(), commit) }
}

@Composable
private fun DenoisePanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val d = Denoise.of(stack.step(Tool.Denoise)?.values ?: FloatArray(0))
    fun put(n: Denoise, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Denoise, n.toValues()), neutral = n.neutral))
    Slide(R.string.ps_n_luma, d.luma, "studio:denoise:luma", signed = false) { put(d.copy(luma = it), tweak) }
    Slide(R.string.ps_n_colour, d.colour, "studio:denoise:colour", signed = false) { put(d.copy(colour = it), tweak) }
    Label(stringResource(R.string.ps_n_hint))
    Reset(!d.neutral, "studio:denoise:reset") { put(Denoise(), commit) }
}

@Composable
private fun LensFixPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val l = LensFix.of(stack.step(Tool.LensFix)?.values ?: FloatArray(0))
    fun put(n: LensFix, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.LensFix, n.toValues()), neutral = n.neutral))
    Slide(R.string.ps_f_distortion, l.distortion, "studio:lensfix:distortion") { put(l.copy(distortion = it), tweak) }
    Slide(R.string.ps_f_fringe, l.fringe, "studio:lensfix:fringe") { put(l.copy(fringe = it), tweak) }
    Label(stringResource(R.string.ps_f_hint))
    Reset(!l.neutral, "studio:lensfix:reset") { put(LensFix(), commit) }
}

@Composable
private fun HdrPanel(stack: PhotoStack, commit: (PhotoStack) -> Unit, tweak: (PhotoStack) -> Unit) {
    val h = Hdr.of(stack.step(Tool.Hdr)?.values ?: FloatArray(0))
    fun put(n: Hdr, f: (PhotoStack) -> Unit) = f(stack.with(Step(Tool.Hdr, n.toValues()), neutral = n.neutral))
    Slide(R.string.ps_h_amount, h.amount, "studio:hdr:amount", signed = false) { put(Hdr(it), tweak) }
    Label(stringResource(R.string.ps_hdr_hint))
    Reset(!h.neutral, "studio:hdr:reset") { put(Hdr(), commit) }
}

private fun Tool.studio() = when (this) {
    Tool.Crop -> StudioTool.Crop; Tool.Tune -> StudioTool.Tune; Tool.WhiteBalance -> StudioTool.White; Tool.Curves -> StudioTool.Curves; Tool.Hsl -> StudioTool.Colour
    Tool.Details -> StudioTool.Details; Tool.Tonality -> StudioTool.Tonality; Tool.Vignette -> StudioTool.Vignette; Tool.BlackWhite -> StudioTool.Mono; Tool.Grain -> StudioTool.Grain
    Tool.Lens -> StudioTool.Lens; Tool.Selective -> StudioTool.Selective; Tool.Brush -> StudioTool.Brush; Tool.Heal -> StudioTool.Heal; Tool.Perspective -> StudioTool.Perspective
    Tool.Frame -> StudioTool.Frame; Tool.Text -> StudioTool.Text; Tool.Double -> StudioTool.Overlay; Tool.Portrait -> StudioTool.Portrait
    Tool.Gradient -> StudioTool.Gradient; Tool.Denoise -> StudioTool.Denoise; Tool.LensFix -> StudioTool.LensFix; Tool.Hdr -> StudioTool.Hdr
}

private fun Tool.label() = when (this) {
    Tool.Crop -> R.string.ps_tool_crop; Tool.Tune -> R.string.ps_tool_tune; Tool.WhiteBalance -> R.string.ps_tool_white; Tool.Curves -> R.string.ps_tool_curves; Tool.Hsl -> R.string.ps_tool_colour
    Tool.Details -> R.string.ps_tool_details; Tool.Tonality -> R.string.ps_tool_tonality; Tool.Vignette -> R.string.ps_tool_vignette; Tool.BlackWhite -> R.string.ps_tool_bw; Tool.Grain -> R.string.ps_tool_grain
    Tool.Lens -> R.string.ps_tool_lens; Tool.Selective -> R.string.ps_tool_selective; Tool.Brush -> R.string.ps_tool_brush; Tool.Heal -> R.string.ps_tool_heal; Tool.Perspective -> R.string.ps_tool_perspective
    Tool.Frame -> R.string.ps_tool_frame; Tool.Text -> R.string.ps_tool_text; Tool.Double -> R.string.ps_tool_double; Tool.Portrait -> R.string.ps_tool_portrait
    Tool.Gradient -> R.string.ps_tool_gradient; Tool.Denoise -> R.string.ps_tool_denoise; Tool.LensFix -> R.string.ps_tool_lensfix; Tool.Hdr -> R.string.ps_tool_hdr
}

/** What was done to the picture, tool by tool: a tap opens the tool, the cross takes the step out (whatever order it was made in). */
@Composable
private fun StepsPanel(stack: PhotoStack, open: (StudioTool) -> Unit, commit: (PhotoStack) -> Unit) {
    if (stack.neutral) { Label(stringResource(R.string.ps_steps_empty)); return }
    stack.steps.forEach { step ->
        val name = stringResource(step.tool.label())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MetroText(name, size = 18.sp, modifier = Modifier.weight(1f).metroPress(onClick = { open(step.tool.studio()) }).padding(vertical = 10.dp).testTag("studio:step:${step.tool.name}"))
            Chip(PhotoIcon.Remove, stringResource(R.string.ps_steps_remove), true, "studio:step:${step.tool.name}:remove") { commit(stack.without(step.tool)) }
        }
    }
}
