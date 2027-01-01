package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.min

/** The page of a photo book (A4, in points) and where the pictures go on it. Pure, tested. */
object PhotoBookMath {
    const val PAGE_W = 595
    const val PAGE_H = 842
    const val MARGIN = 36f
    const val CAPTION = 18f
    const val GAP = 14f

    /** The boxes ([RectF]) for [perPage] pictures (1, 2 or 4) on a page, each with room under it for a caption when [captions]; the picture is fitted inside its box, never cut. */
    fun boxes(perPage: Int, captions: Boolean): List<RectF> {
        val (cols, rows) = when (perPage) { 1 -> 1 to 1; 2 -> 1 to 2; else -> 2 to 2 }
        val w = (PAGE_W - 2 * MARGIN - (cols - 1) * GAP) / cols
        val h = (PAGE_H - 2 * MARGIN - (rows - 1) * GAP) / rows
        return buildList { for (r in 0 until rows) for (c in 0 until cols) add(RectF(MARGIN + c * (w + GAP), MARGIN + r * (h + GAP), MARGIN + c * (w + GAP) + w, MARGIN + r * (h + GAP) + h - if (captions) CAPTION else 0f)) }
    }

    /** The rectangle a picture [w] by [h] takes when fitted in [box] and centred in it. */
    fun fit(w: Int, h: Int, box: RectF): RectF {
        if (w <= 0 || h <= 0) return RectF(box)
        val k = min(box.width() / w, box.height() / h)
        val fw = w * k
        val fh = h * k
        return RectF(box.centerX() - fw / 2, box.centerY() - fh / 2, box.centerX() + fw / 2, box.centerY() + fh / 2)
    }

    /** How many pages a book of [count] pictures has with a cover or without one. */
    fun pages(count: Int, perPage: Int, cover: Boolean): Int = (if (cover) 1 else 0) + (count + perPage - 1) / perPage
}

/** Writes the book to [uri]: an optional cover with [title] and the dates, then the pictures in order of date, [perPage] on each page, each with its date when [captions]. Blocking. */
internal fun writeBook(context: Context, uri: Uri, photos: List<Photo>, title: String, perPage: Int, captions: Boolean, cover: Boolean): Boolean = runCatching {
    val sorted = photos.sortedBy { it.takenAt }
    val pdf = PdfDocument()
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textAlign = Paint.Align.CENTER }
    val format = DateFormat.getDateInstance(DateFormat.MEDIUM)
    var number = 1
    try {
        if (cover) {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(PhotoBookMath.PAGE_W, PhotoBookMath.PAGE_H, number++).create())
            text.typeface = Typeface.DEFAULT_BOLD; text.textSize = 36f
            page.canvas.drawText(title.take(40), PhotoBookMath.PAGE_W / 2f, PhotoBookMath.PAGE_H / 2f - 10, text)
            text.typeface = Typeface.DEFAULT; text.textSize = 16f
            if (sorted.isNotEmpty()) page.canvas.drawText("${format.format(Date(sorted.first().takenAt))} – ${format.format(Date(sorted.last().takenAt))}", PhotoBookMath.PAGE_W / 2f, PhotoBookMath.PAGE_H / 2f + 24, text)
            pdf.finishPage(page)
        }
        val boxes = PhotoBookMath.boxes(perPage, captions)
        text.typeface = Typeface.DEFAULT; text.textSize = 10f
        for (chunk in sorted.chunked(perPage)) {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(PhotoBookMath.PAGE_W, PhotoBookMath.PAGE_H, number++).create())
            chunk.forEachIndexed { i, photo ->
                val bitmap = decodeSoft(context, PhotoReader.uriOf(photo), 1400) ?: return@forEachIndexed
                val at = PhotoBookMath.fit(bitmap.width, bitmap.height, boxes[i])
                page.canvas.drawBitmap(bitmap, null, at, Paint(Paint.FILTER_BITMAP_FLAG))
                if (captions) page.canvas.drawText(format.format(Date(photo.takenAt)), boxes[i].centerX(), boxes[i].bottom + 13f, text)
                bitmap.recycle()
            }
            pdf.finishPage(page)
        }
        context.contentResolver.openOutputStream(uri)!!.use { pdf.writeTo(it) }
    } finally { pdf.close() }
    true
}.getOrDefault(false)

/** The page of a photo book: how many pictures to a page, the dates under them, a cover; the PDF goes where the file picker of the system says, ready to print. */
@Composable
internal fun PhotoBookPage(photos: List<Photo>, title: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var perAt by remember { mutableIntStateOf(1) }
    var captions by remember { mutableStateOf(true) }
    var cover by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val per = intArrayOf(1, 2, 4)[perAt]
    BackHandler(onBack = onClose)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { writeBook(context, uri, photos, title, per, captions, cover) }
            MetroToast.show(context, if (ok) R.string.hf_book_saved else R.string.hf_book_failed)
            busy = false
            if (ok) onClose()
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(24.dp).testTag("photos:book"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MetroText(stringResource(R.string.hf_book_title), size = 32.sp)
        MetroText(title, size = 20.sp, maxLines = 1)
        MetroText(context.resources.getQuantityString(R.plurals.hf_book_pages, photos.size, photos.size, PhotoBookMath.pages(photos.size, per, cover)), size = 16.sp, color = Color.Gray)
        MetroText(stringResource(R.string.hf_book_per), size = 14.sp, color = Color.Gray)
        ChoiceRow(listOf("1", "2", "4"), perAt, { perAt = it }, Modifier.testTag("photos:book:per"))
        MetroToggle(stringResource(R.string.hf_book_captions), captions, { captions = it }, Modifier.testTag("photos:book:captions"))
        MetroToggle(stringResource(R.string.hf_book_cover), cover, { cover = it }, Modifier.testTag("photos:book:cover"))
        Column(Modifier.weight(1f)) {}
        PhotoBar(
            listOf(
                BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:book:cancel") { onClose() },
                BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), tag = "photos:book:save") { if (!busy) pick.launch("${title.ifEmpty { "book" }}.pdf") },
            ),
        )
    }
}
