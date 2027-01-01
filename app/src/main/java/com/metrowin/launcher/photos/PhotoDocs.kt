package com.metrowin.launcher.photos

import com.metrowin.launcher.ui.anim.metroPress
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import com.metrowin.launcher.ui.tablet.tabletWide
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as DrawCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** How a scanned page is coloured: as it is, in greys, or black on white (for text). */
enum class DocMode { Colour, Grey, BlackWhite }

/** The arithmetic of a scan, as plain functions so that it is tested without a phone. A corner is an x and a y, each from 0 to 1 of the picture. */
object DocMath {
    /** Four corners in any order, as x0,y0,…,x3,y3, put in the order top left, top right, bottom right, bottom left. */
    fun ordered(c: FloatArray): FloatArray {
        val pts = (0 until 4).map { c[it * 2] to c[it * 2 + 1] }
        // The top-left has the smallest x+y, the bottom-right the largest; of the other two the top-right has the smallest y-x.
        val tl = pts.minBy { it.first + it.second }
        val br = pts.maxBy { it.first + it.second }
        val rest = pts.filter { it !== tl && it !== br }
        val tr = rest.minBy { it.second - it.first }
        val bl = rest.first { it !== tr }
        return floatArrayOf(tl.first, tl.second, tr.first, tr.second, br.first, br.second, bl.first, bl.second)
    }

    /** The size, in pixels, of the flat page cut out of a picture [w] by [h] by the ordered corners [c]: the longer of each pair of opposite edges, brought to [side] on its longest side. */
    fun pageSize(c: FloatArray, w: Int, h: Int, side: Int): Pair<Int, Int> {
        fun edge(a: Int, b: Int) = hypot((c[b * 2] - c[a * 2]) * w, (c[b * 2 + 1] - c[a * 2 + 1]) * h)
        val pw = max(edge(0, 1), edge(3, 2)).coerceAtLeast(1f)
        val ph = max(edge(0, 3), edge(1, 2)).coerceAtLeast(1f)
        val k = side / max(pw, ph)
        return (pw * k).roundToInt().coerceAtLeast(1) to (ph * k).roundToInt().coerceAtLeast(1)
    }

    /** The corners a page starts with: the whole picture, a little in from the edge. */
    fun start(): FloatArray = floatArrayOf(0.05f, 0.05f, 0.95f, 0.05f, 0.95f, 0.95f, 0.05f, 0.95f)

    /** The colour matrix of a mode; null for colour as it is. Black and white is the grey picture with its contrast pushed so that paper goes white and ink black. */
    fun matrix(mode: DocMode): ColorMatrix? = when (mode) {
        DocMode.Colour -> null
        DocMode.Grey -> ColorMatrix().apply { setSaturation(0f) }
        // shortcut: one threshold for the whole page, uneven light or a shadow needs a local one.
        DocMode.BlackWhite -> ColorMatrix().apply { setSaturation(0f); postConcat(ColorMatrix(floatArrayOf(5f, 0f, 0f, 0f, -5f * 128f + 128f + 30f, 0f, 5f, 0f, 0f, -5f * 128f + 128f + 30f, 0f, 0f, 5f, 0f, -5f * 128f + 128f + 30f, 0f, 0f, 0f, 1f, 0f))) }
    }
}

/** The flat page cut out of [source] by the ordered [corners] (fractions of the picture), coloured by [mode], its longest side [side]. */
internal fun renderDoc(source: Bitmap, corners: FloatArray, mode: DocMode, side: Int): Bitmap {
    val c = DocMath.ordered(corners)
    val (w, h) = DocMath.pageSize(c, source.width, source.height, side)
    val src = FloatArray(8) { if (it % 2 == 0) c[it] * source.width else c[it] * source.height }
    val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
    val matrix = Matrix().apply { setPolyToPoly(src, 0, dst, 0, 4) }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { DocMath.matrix(mode)?.let { colorFilter = ColorMatrixColorFilter(it) } }
    Canvas(out).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(source, matrix, paint) }
    return out
}

/** Writes the pages (one flat picture each) as a PDF to [uri]. The page is as big as the picture is at 72 points per 96 pixels, the longest side at most 842 points. Blocking. */
internal fun writePdf(context: Context, uri: Uri, pages: List<Bitmap>): Boolean = runCatching {
    val pdf = PdfDocument()
    pages.forEachIndexed { i, b ->
        val k = minOf(1f, 842f / max(b.width, b.height))
        val info = PdfDocument.PageInfo.Builder((b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), i + 1).create()
        val page = pdf.startPage(info)
        page.canvas.drawBitmap(b, null, android.graphics.Rect(0, 0, info.pageWidth, info.pageHeight), Paint(Paint.FILTER_BITMAP_FLAG))
        pdf.finishPage(page)
    }
    try { context.contentResolver.openOutputStream(uri)!!.use { pdf.writeTo(it) } } finally { pdf.close() }
    true
}.getOrDefault(false)

/**
 * The scan page: each picked picture is a page of a PDF. Four handles are dragged onto the corners of the paper; "preview" shows the flat page. "Save" asks where to put the PDF
 * (the system asks, so the hub needs no permission). Back leaves without saving.
 */
@Composable
internal fun PhotoDocsPage(photos: List<Photo>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by remember { mutableIntStateOf(0) }
    val corners = remember(photos) { photos.map { DocMath.start() }.toMutableList().let { androidx.compose.runtime.mutableStateListOf<FloatArray>().apply { addAll(it) } } }
    var mode by remember { mutableStateOf(DocMode.Colour) }
    var preview by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    BackHandler(onBack = onClose)
    val photo = photos[index]
    val bitmap by produceState<Bitmap?>(null, photo.id) { value = withContext(Dispatchers.IO) { decodeSoft(context, PhotoReader.uriOf(photo), 1280) } }
    val flat by produceState<Bitmap?>(null, bitmap, corners[index].toList(), mode, preview) {
        value = if (!preview) null else bitmap?.let { b -> withContext(Dispatchers.Default) { runCatching { renderDoc(b, corners[index], mode, 900) }.getOrNull() } }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val pages = photos.mapIndexed { i, p -> renderDoc(decodeSoft(context, PhotoReader.uriOf(p), 3000) ?: return@withContext false, corners[i], mode, 2000) }
                writePdf(context, uri, pages)
            }
            MetroToast.show(context, if (ok) R.string.hf_docs_saved else R.string.hf_docs_failed)
            saving = false
            if (ok) onClose()
        }
    }
    val accent = LocalAccent.current
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:docs")) {
        MetroText("${index + 1} / ${photos.size}", size = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
        Row(Modifier.weight(1f).fillMaxWidth()) {
        // The pages side by side with the one being straightened, on a tablet.
        if (tabletWide(600) && photos.size > 1) androidx.compose.foundation.lazy.LazyColumn(Modifier.width(140.dp).fillMaxHeight().testTag("photos:docs:pages"), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
            items(photos.size) { i ->
                Box(Modifier.fillMaxWidth().aspectRatio(0.75f).border(2.dp, if (i == index) accent else Color.Transparent).metroPress(onClick = { index = i })) {
                    PhotoThumbs.load(photos[i])?.let { Image(it, "${i + 1}", Modifier.fillMaxSize().padding(2.dp), contentScale = ContentScale.Crop) }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp).onSizeChanged { box = it }) {
            val shown = if (preview) flat else bitmap
            shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            if (!preview && bitmap != null) {
                val b = bitmap!!
                val (fw, fh) = fitSize(b.width.toFloat(), b.height.toFloat(), box.width.toFloat(), box.height.toFloat())
                val left = (box.width - fw) / 2f
                val top = (box.height - fh) / 2f
                DrawCanvas(
                    Modifier.fillMaxSize().pointerInput(index, fw, fh) {
                        var grabbed = -1
                        detectDragGestures(
                            onDragStart = { at ->
                                val c = corners[index]
                                grabbed = (0 until 4).minByOrNull { hypot(left + c[it * 2] * fw - at.x, top + c[it * 2 + 1] * fh - at.y) }?.takeIf { hypot(left + corners[index][it * 2] * fw - at.x, top + corners[index][it * 2 + 1] * fh - at.y) < 120f } ?: -1
                            },
                            onDrag = { change, drag ->
                                if (grabbed >= 0) {
                                    change.consume()
                                    val c = corners[index].copyOf()
                                    c[grabbed * 2] = (c[grabbed * 2] + drag.x / fw).coerceIn(0f, 1f)
                                    c[grabbed * 2 + 1] = (c[grabbed * 2 + 1] + drag.y / fh).coerceIn(0f, 1f)
                                    corners[index] = c
                                }
                            },
                        )
                    },
                ) {
                    val c = DocMath.ordered(corners[index])
                    val p = (0 until 4).map { Offset(left + c[it * 2] * fw, top + c[it * 2 + 1] * fh) }
                    for (i in 0 until 4) drawLine(accent, p[i], p[(i + 1) % 4], strokeWidth = 3f)
                    p.forEach { drawCircle(accent, 14f, it, style = Stroke(4f)); drawCircle(accent.copy(alpha = 0.3f), 14f, it) }
                }
            }
        }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).padding(horizontal = 16.dp, vertical = 8.dp)) {
            ChoiceRow(listOf(R.string.hf_docs_colour, R.string.hf_docs_grey, R.string.hf_docs_bw).map { stringResource(it) }, mode.ordinal, { mode = DocMode.entries[it] }, Modifier.testTag("photos:docs:mode"))
            PhotoBar(
                buildList {
                    if (photos.size > 1) {
                        add(BarItem(PhotoIcon.Restore, stringResource(R.string.hf_docs_prev), tag = "photos:docs:prev") { index = (index + photos.size - 1) % photos.size })
                        add(BarItem(PhotoIcon.Wallpaper, stringResource(R.string.hf_docs_next), tag = "photos:docs:next") { index = (index + 1) % photos.size })
                    }
                    add(BarItem(PhotoIcon.Zoom, stringResource(R.string.hf_docs_preview), on = preview, tag = "photos:docs:preview") { preview = !preview })
                    add(BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:docs:cancel") { onClose() })
                    add(BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), tag = "photos:docs:save") { if (!saving) pick.launch("scan_${System.currentTimeMillis() / 1000}.pdf") })
                },
            )
        }
    }
}
