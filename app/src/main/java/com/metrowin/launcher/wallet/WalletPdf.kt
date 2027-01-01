package com.metrowin.launcher.wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor

/** A ticket in a PDF (the ones a railway sends): the first pages are drawn as pictures and read like a picture of a code. The platform's renderer, no library. */
object WalletPdf {
    const val MAX_PAGES = 5
    const val MAX_BYTES = 10_000_000L
    private const val WIDTH = 1800
    private const val MAX_PIXELS = 6_000_000L

    /** The size to draw a page of [width] x [height] points: [WIDTH] pixels wide, smaller when the page is so tall that it would pass [MAX_PIXELS]. */
    fun size(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        var w = WIDTH.toDouble()
        var h = w * height / width
        if (w * h > MAX_PIXELS) { val k = Math.sqrt(MAX_PIXELS / (w * h)); w *= k; h *= k }
        return w.toInt().coerceAtLeast(1) to h.toInt().coerceAtLeast(1)
    }

    /** The first code found in the first [MAX_PAGES] pages of the PDF at [uri]; null when it is too big, not readable or has no code. Blocking. */
    fun read(context: Context, uri: Uri): Pair<String, CodeFormat>? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")!!.use { fd -> if (fd.statSize > MAX_BYTES) null else scan(fd) }
    }.getOrNull()

    private fun scan(fd: ParcelFileDescriptor): Pair<String, CodeFormat>? {
        PdfRenderer(fd).use { renderer ->
            for (i in 0 until minOf(renderer.pageCount, MAX_PAGES)) {
                renderer.openPage(i).use { page ->
                    val (w, h) = size(page.width, page.height)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val found = Wallet.read(bitmap)
                    bitmap.recycle()
                    if (found != null) return found
                }
            }
        }
        return null
    }
}
