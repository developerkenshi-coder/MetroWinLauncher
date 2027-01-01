package com.metrowin.launcher.files

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import com.metrowin.launcher.ui.tablet.tabletUpright
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.notes.sketchPng
import com.metrowin.launcher.notes.SketchPage
import com.metrowin.launcher.notes.Stroke
import com.metrowin.launcher.notes.NotePrefs
import com.metrowin.launcher.notes.SketchEditor
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import android.graphics.pdf.PdfDocument
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A PDF opened with the renderer of the platform (no library). Only one page can be open at a time, so [render] takes turns; the few pages last drawn are kept
 * (at most [CACHE_BYTES]) so a scroll back is instant. [open] is null for a file that is protected by a password or cannot be read.
 */
internal class PdfPages private constructor(private val fd: ParcelFileDescriptor, private val renderer: PdfRenderer) : AutoCloseable {
    val count get() = renderer.pageCount
    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    /** Page [index] drawn on white, [width] pixels wide. */
    @Synchronized fun render(index: Int, width: Int): Bitmap? {
        val key = "$index:$width"
        cache.get(key)?.let { return it }
        return runCatching {
            renderer.openPage(index).use { page ->
                val bitmap = Bitmap.createBitmap(width, (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, width * 4), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.also { cache.put(key, it) }
            }
        }.getOrNull()
    }

    @Synchronized override fun close() {
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { fd.close() }
    }

    companion object {
        const val CACHE_BYTES = 48 * 1024 * 1024
        const val MAX_WIDTH = 2500
        val ZOOMS = listOf(1f, 1.5f, 2f, 3f)

        fun open(file: File): PdfPages? {
            val fd = runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() ?: return null
            // A password-protected PDF makes the renderer throw SecurityException; a broken one, an IOException.
            return runCatching { PdfPages(fd, PdfRenderer(fd)) }.onFailure { runCatching { fd.close() } }.getOrNull()
        }

        /** The width in pixels of a page on a screen [screen] pixels wide at zoom level [zoom], never over [MAX_WIDTH] (a big page is 35 MB). */
        fun pixels(screen: Int, zoom: Int): Int = (screen * ZOOMS[zoom.coerceIn(0, ZOOMS.lastIndex)]).toInt().coerceIn(1, MAX_WIDTH)
    }
}

/** A PDF in a page of the file manager: the pages one under the other, + and - for the zoom. A PDF with a password goes to another app, which can ask for it. */
@Composable
internal fun PdfViewer(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val opened by produceState(false to (null as PdfPages?), file) { value = true to withContext(Dispatchers.IO) { PdfPages.open(file) } }
    val pdf = opened.second
    val failed = opened.first && pdf == null
    DisposableEffect(pdf) { onDispose { pdf?.close() } }
    LaunchedEffect(failed) {
        if (failed) { MetroToast.show(context, R.string.pdfv_locked); FilesSupport.open(context, file); onClose() }
    }
    var zoom by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    BackHandler { onClose() }
    // The page being written or signed on, as a picture in the cache.
    var signing by remember { mutableStateOf<Pair<Int, File>?>(null) }
    val scope = rememberCoroutineScope()
    signing?.let { (index, picture) ->
        SketchEditor(emptyList(), 0, NotePrefs(context), backdrop = picture, onDraft = { _, _ -> }) { strokes, _ ->
            signing = null
            val pages = pdf
            if (strokes.isNotEmpty() && pages != null) scope.launch {
                val made = withContext(Dispatchers.IO) { signed(file, pages, index, picture, strokes) }
                MetroToast.show(context, if (made != null) context.getString(R.string.pdfv_signed, made.name) else context.getString(R.string.pdfv_sign_failed))
            }
        }
        return
    }
    MiniFrame {
        val shown = pdf
        // A wide tablet held sideways reads two pages side by side, like a book.
        val per = if (tabletWide() && !tabletUpright() && PdfPages.ZOOMS[zoom] == 1f) 2 else 1
        MetroText(
            file.name + if (shown != null) "  ${list.firstVisibleItemIndex * per + 1} / ${shown.count}" else "", size = 18.sp, maxLines = 1,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 8.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("fm:pdf")) {
            if (shown == null) MetroProgressBar(Modifier.padding(24.dp))
            else {
                val screen = with(LocalDensity.current) { maxWidth.roundToPx() }
                val px = PdfPages.pixels(screen, zoom)
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    LazyColumn(Modifier.width(with(LocalDensity.current) { (screen * PdfPages.ZOOMS[zoom]).toInt().toDp() }), state = list) {
                        items((shown.count + per - 1) / per) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (index in row * per until row * per + per) {
                                    if (index < shown.count) PdfSheet(shown, index, px / per, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        AppBar(
            listOf(
                AppBarItem(Mark.Back, stringResource(R.string.fm_back)) { onClose() },
                AppBarItem(Mark.Add, stringResource(R.string.pdfv_zoom_in)) { zoom = (zoom + 1).coerceAtMost(PdfPages.ZOOMS.lastIndex) },
                AppBarItem(Mark.Line, stringResource(R.string.pdfv_zoom_out)) { zoom = (zoom - 1).coerceAtLeast(0) },
                AppBarItem(Mark.Edit, stringResource(R.string.pdfv_sign)) {
                    val index = list.firstVisibleItemIndex * per
                    scope.launch {
                        signing = withContext(Dispatchers.IO) {
                            pdf?.render(index, SIGN_WIDTH)?.let { page ->
                                val picture = File(context.cacheDir, "pdf-sign.png")
                                picture.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                index to picture
                            }
                        }
                    }
                },
            ),
        )
    }
}

private const val SIGN_WIDTH = 1240

@Composable
private fun PdfSheet(shown: PdfPages, index: Int, px: Int, modifier: Modifier) {
    val page by produceState<Bitmap?>(null, shown, index, px) { value = withContext(Dispatchers.IO) { shown.render(index, px) } }
    val bitmap = page
    Box(modifier.padding(bottom = 6.dp).background(Color.White).aspectRatio(bitmap?.let { it.width.toFloat() / it.height } ?: 0.707f)) {
        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
    }
}

/**
 * A copy of the PDF beside it, with [strokes] drawn on page [index]. Null when it cannot be written.
 * shortcut: the pages are pictures in the copy (the text is no longer selectable); a PDF library would keep it.
 */
private fun signed(file: File, pages: PdfPages, index: Int, picture: File, strokes: List<Stroke>): File? = runCatching {
    val page = BitmapFactory.decodeFile(picture.path)
    // The sheet of the sketch holds the page in its middle, as large as it fits: the drawing is made as big as that and cut to the page.
    val fit = minOf(SketchPage.WIDTH / page.width, SketchPage.HEIGHT / page.height)
    val width = (SketchPage.WIDTH / (page.width * fit) * page.width).toInt()
    val drawn = sketchPng(strokes, width, backdrop = page).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    val cut = Bitmap.createBitmap(drawn, (drawn.width - page.width).coerceAtLeast(0) / 2, (drawn.height - page.height).coerceAtLeast(0) / 2, minOf(page.width, drawn.width), minOf(page.height, drawn.height))
    val out = FileOps.uniqueFile(file.parentFile!!, file.nameWithoutExtension + " (signed).pdf")
    val document = PdfDocument()
    try {
        for (i in 0 until pages.count) {
            val bitmap = if (i == index) cut else pages.render(i, SIGN_WIDTH) ?: return null
            val sheet = document.startPage(PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, i + 1).create())
            sheet.canvas.drawBitmap(bitmap, 0f, 0f, null)
            document.finishPage(sheet)
        }
        out.outputStream().use(document::writeTo)
    } finally {
        document.close()
        picture.delete()
    }
    out
}.getOrNull()
