package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument

/** One picture to the system print dialog, on one page, fitted and centred. No library: the platform's own [PrintManager]. */
internal object PhotoPrint {
    /** The rectangle (left, top, right, bottom) of the picture inside a page of [pw] x [ph], kept in proportion and centred. */
    fun fit(bw: Int, bh: Int, pw: Int, ph: Int): FloatArray {
        val k = minOf(pw.toFloat() / bw, ph.toFloat() / bh)
        val w = bw * k
        val h = bh * k
        return floatArrayOf((pw - w) / 2, (ph - h) / 2, (pw + w) / 2, (ph + h) / 2)
    }

    /** [context] must be an activity. Does nothing when the system has no print service. */
    fun print(context: Context, name: String, bitmap: Bitmap) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        manager.print(name, object : PrintDocumentAdapter() {
            private var pdf: PrintedPdfDocument? = null

            override fun onLayout(old: PrintAttributes?, attrs: PrintAttributes, signal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
                pdf = PrintedPdfDocument(context, attrs)
                callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO).setPageCount(1).build(), old != attrs)
            }

            override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, signal: CancellationSignal?, callback: WriteResultCallback) {
                val doc = pdf ?: return callback.onWriteFailed(null)
                try {
                    val page = doc.startPage(0)
                    val area = fit(bitmap.width, bitmap.height, page.canvas.width, page.canvas.height).let { RectF(it[0], it[1], it[2], it[3]) }
                    page.canvas.drawBitmap(bitmap, null, area, null)
                    doc.finishPage(page)
                    java.io.FileOutputStream(destination.fileDescriptor).use { doc.writeTo(it) }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    doc.close()
                }
            }
        }, null)
    }
}
