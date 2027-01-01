package com.metrowin.launcher.photos.edit

import com.metrowin.launcher.data.Diagnostics
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageFormat
import android.graphics.YuvImage
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The photo as the file has it, read a piece at a time, for saving a picture too big to hold whole (200 megapixels are 800 MB as bytes, more than the chip or the memory of the phone can have).
 * It must be used from one thread only.
 */
class TileSource(context: Context, uri: Uri) : AutoCloseable {
    private val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("cannot open the photo")
    @Suppress("DEPRECATION")
    private val decoder: BitmapRegionDecoder = BitmapRegionDecoder.newInstance(pfd.fileDescriptor, false) ?: run { pfd.close(); error("cannot read the photo by parts") }

    /** The size of the file's picture, before the EXIF turn. */
    val rawWidth = decoder.width
    val rawHeight = decoder.height
    val orientation: Int = runCatching { context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    /** The size of the picture turned upright, which is the one the editing screens show. */
    val width get() = if (Orient.swaps(orientation)) rawHeight else rawWidth
    val height get() = if (Orient.swaps(orientation)) rawWidth else rawHeight

    /** The colour profile segments (APP2) of the file, as they are, to put in the copy: the pieces are read in the colours of the file and the copy must say so; empty when the file has none. */
    val icc: ByteArray = runCatching {
        context.contentResolver.openInputStream(uri)?.use { ins ->
            val s = java.io.BufferedInputStream(ins, 1 shl 16)
            val keep = ByteArrayOutputStream()
            if (s.read() != 0xFF || s.read() != 0xD8) return@use ByteArray(0)
            while (true) {
                var b = s.read(); while (b != 0xFF && b >= 0) b = s.read()
                var m = s.read(); while (m == 0xFF) m = s.read()
                if (b < 0 || m < 0 || m == 0xDA || m == 0xD9) break
                val len = (s.read() shl 8) or s.read()
                if (len < 2) break
                val body = ByteArray(len - 2)
                var got = 0
                while (got < body.size) { val n = s.read(body, got, body.size - got); if (n < 0) break; got += n }
                if (got < body.size) break
                if (m == 0xE2 && body.size > 12 && String(body, 0, 11, Charsets.US_ASCII) == "ICC_PROFILE") { keep.write(0xFF); keep.write(0xE2); keep.write(len shr 8); keep.write(len and 255); keep.write(body) }
            }
            keep.toByteArray()
        }
    }.getOrNull() ?: ByteArray(0)

    /** The rectangle [r] of the file's picture (before the EXIF turn), as bytes; null when it cannot be read. */
    fun region(r: Rect): Bitmap? = runCatching {
        decoder.decodeRegion(r, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
    }.onFailure { Diagnostics.warn("PhotoStudio region", it, withMessage = false) }.getOrNull()

    override fun close() { runCatching { decoder.recycle() }; runCatching { pfd.close() } }
}

/** From the EXIF orientation to the matrix that takes a point of the upright picture (sides 0 to 1) to the point of the file's picture. */
internal object Orient {
    fun swaps(o: Int) = o in 5..8
    fun toRaw(o: Int): DoubleArray = when (o) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> doubleArrayOf(-1.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_ROTATE_180 -> doubleArrayOf(-1.0, 0.0, 1.0, 0.0, -1.0, 1.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> doubleArrayOf(1.0, 0.0, 0.0, 0.0, -1.0, 1.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_TRANSPOSE -> doubleArrayOf(0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_ROTATE_90 -> doubleArrayOf(0.0, 1.0, 0.0, -1.0, 0.0, 1.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_TRANSVERSE -> doubleArrayOf(0.0, -1.0, 1.0, -1.0, 0.0, 1.0, 0.0, 0.0, 1.0)
        ExifInterface.ORIENTATION_ROTATE_270 -> doubleArrayOf(0.0, -1.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)
        else -> Mat3.I
    }
}

/** What saving a photo in tiles needs to know about a stack, and the tiles themselves. */
internal object Tiled {
    /** The longest side of the part of the picture the chip works on at once, border included. */
    const val WORK = 4096
    private const val ALIGN = 64   // a tile starts at a multiple of this, so that its halvings fall on the grid of the whole picture
    private const val BAND = 1024  // the rows of tiles are at most this high, so that a row of tiles in memory is a few tens of megabytes

    /** How many pixels round a tile the steps of [stack] read, for a picture whose longest side is [side]; null when a step cannot be done in tiles. */
    fun halo(stack: PhotoStack, side: Int, maxText: Int = 2500): Int? {
        var sum = 0
        fun px(f: Float) = blurExtent(f * side)
        for (s in stack.steps) {
            val v = s.values
            sum += when (s.tool) {
                Tool.Perspective -> if (Perspective.of(v).neutral) 0 else return null
                Tool.Frame -> if (PictureFrame.of(v).neutral) 0 else return null
                Tool.LensFix -> if (LensFix.of(v).neutral) 0 else return null
                Tool.Heal -> if (Heal.of(v).neutral) 0 else return null
                Tool.Text -> { val t = TextMark.of(v); if (!t.neutral && t.size * side > maxText) return null; 0 }
                Tool.Tune -> if (Tune.of(v).neutral) 0 else px(AMBIENCE_RADIUS)
                Tool.Details -> if (Details.of(v).neutral) 0 else px(max(DetailsMath.STRUCTURE_RADIUS, DetailsMath.SHARPEN_RADIUS))
                Tool.Tonality -> if (Tonality.of(v).neutral) 0 else px(TonalityMath.RADIUS)
                Tool.Lens -> LensBlur.of(v).let { if (it.neutral) 0 else px(LensMath.RADIUS * it.amount) }
                Tool.Selective -> Selective.of(v).let { sel -> if (sel.points.all { it.still } || sel.points.none { it.structure != 0f }) 0 else px(SelectiveMath.STRUCTURE_RADIUS) }
                Tool.Portrait -> if (Portrait.of(v).neutral) 0 else px(PortraitMath.RADIUS)
                Tool.Denoise -> if (Denoise.of(v).neutral) 0 else px(max(DenoiseMath.SMALL, DenoiseMath.WIDE))
                Tool.Hdr -> if (Hdr.of(v).neutral) 0 else px(max(HdrMath.BASE, HdrMath.FINE))
                else -> 0
            }
        }
        return (sum + ALIGN - 1) / ALIGN * ALIGN + ALIGN
    }

    /** The side of the cores of the tiles (the part of a tile that is kept) given the border [halo] and the biggest picture [work] the chip works on; 0 when it is too small to be worth it. */
    fun core(halo: Int, work: Int): Int = ((work - 2 * halo) / ALIGN * ALIGN).takeIf { it >= 256 } ?: 0

    /**
     * Runs [stack] over the picture of [src], tile by tile, and gives the finished picture to [out] as one JPEG, strip by strip. The steps that move the picture ([Tool.Crop]) are done in
     * the first pass over each tile, which reads straight from the file.
     */
    fun save(env: GlEnv, gpu: StudioGpu, src: TileSource, stack: PhotoStack, second: Bitmap?, out: OutputStream, quality: Int, work: Int, halo: Int, check: () -> Unit, progress: (Int, Int) -> Unit) {
        val geo = stack.step(Tool.Crop)?.values?.let { Geometry.of(it) } ?: Geometry()
        val inner = PhotoStack(stack.steps.filter { it.tool != Tool.Crop })
        val (fullW, fullH) = geo.outSize(src.width, src.height)
        val workSide = min(work, env.maxTexture)
        val coreSide = core(halo, workSide)
        require(coreSide > 0) { "the halo of $halo is too big" }
        val coreW = coreSide
        val coreH = min(coreSide, BAND)
        val toSource = Mat3.mul(Orient.toRaw(src.orientation), GeometryMath.toSource(geo, src.width, src.height))
        val pixels = Mat3.mul(Mat3.scale(src.rawWidth.toDouble(), src.rawHeight.toDouble()), toSource)   // from the finished picture (sides 0 to 1) to the pixels of the file

        val cols = (fullW + coreW - 1) / coreW
        val rows = (fullH + coreH - 1) / coreH
        val wPad = fullW + (fullW and 1)   // the planes have even sides; the header says the true size
        val stitch = JpegStitch(out, fullW, fullH, src.icc)
        val geometry = env.program("tileGeometry", FETCH)
        var done = 0
        for (r in 0 until rows) {
            val y0 = r * coreH
            val ch = min(coreH, fullH - y0)
            val hPad = ch + (ch and 1)
            val wy0 = max(0, y0 - halo) / ALIGN * ALIGN
            val wy1 = min(fullH, ((y0 + ch + halo) + ALIGN - 1) / ALIGN * ALIGN)
            val nv = ByteArray(wPad * hPad * 3 / 2)   // the strip as YCbCr, Y first and then the interleaved V and U, which is what the encoder that keeps the same tables in every strip takes
            for (c in 0 until cols) {
                check()
                val x0 = c * coreW
                val cw = min(coreW, fullW - x0)
                val wx0 = max(0, x0 - halo) / ALIGN * ALIGN
                val wx1 = min(fullW, ((x0 + cw + halo) + ALIGN - 1) / ALIGN * ALIGN)
                val tw = wx1 - wx0
                val th = wy1 - wy0
                // The sides of the working rectangle (0 to 1) to the pixels of the file, and from them the piece of the file to read, widened a little for the taps of the sampling.
                val toFile = Mat3.mul(Mat3.mul(pixels, Mat3.scale(1.0 / fullW, 1.0 / fullH)), Mat3.mul(Mat3.move(wx0.toDouble(), wy0.toDouble()), Mat3.scale(tw.toDouble(), th.toDouble())))
                var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
                for ((u, v) in listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 to 1.0)) {
                    val p = Mat3.apply(toFile, u, v)
                    minX = min(minX, p[0]); maxX = max(maxX, p[0]); minY = min(minY, p[1]); maxY = max(maxY, p[1])
                }
                val rx0 = max(0, floor(minX).toInt() - 2); val ry0 = max(0, floor(minY).toInt() - 2)
                val rx1 = min(src.rawWidth, ceil(maxX).toInt() + 2); val ry1 = min(src.rawHeight, ceil(maxY).toInt() + 2)
                require(rx1 > rx0 && ry1 > ry0) { "empty piece of the file" }
                require(rx1 - rx0 <= env.maxTexture && ry1 - ry0 <= env.maxTexture) { "the piece of the file is too big for the chip" }
                val piece = src.region(Rect(rx0, ry0, rx1, ry1)) ?: error("the piece of the file cannot be read")
                val raw = env.upload(piece)
                piece.recycle()
                val tile = env.image(tw, th)
                // The tile's own sides (0 to 1) to the sides of the piece that was read.
                val m = Mat3.glOrder(Mat3.mul(Mat3.scale(1.0 / (rx1 - rx0), 1.0 / (ry1 - ry0)), Mat3.mul(Mat3.move(-rx0.toDouble(), -ry0.toDouble()), toFile)))
                env.draw(geometry, tile) { p -> env.bind(p, "src", 0, raw.tex); env.m3(p, "toSource", m) }
                env.free(raw)
                val result = gpu.run(tile, inner, second, tile = TileView(fullW, fullH, wx0, wy0))
                env.free(tile)
                val bytes = env.readRect(result, x0 - wx0, y0 - wy0, cw, ch)
                env.free(result)
                toYuv(bytes, cw, ch, x0, wPad, hPad, nv)
                progress(++done, rows * cols)
            }
            val strip = ByteArrayOutputStream(max(1 shl 16, fullW * ch / 6))
            check(YuvImage(nv, ImageFormat.NV21, wPad, hPad, null).compressToJpeg(Rect(0, 0, wPad, hPad), quality, strip)) { "jpeg" }
            stitch.add(strip.toByteArray(), hPad)
        }
        stitch.finish()
    }
}

/** The rectangle of [cw] by [ch] pixels of red, green, blue and alpha in [rgba] into the strip [nv] (Y, then V and U in pairs, [wPad] across) at column [x0]; the chroma is the mean of 2 by 2 pixels. */
internal fun toYuv(rgba: java.nio.ByteBuffer, cw: Int, ch: Int, x0: Int, wPad: Int, hPad: Int, nv: ByteArray) {
    val uv = wPad * hPad
    for (j in 0 until ch) {
        val row = j * cw
        for (i in 0 until cw) {
            val q = (row + i) * 4
            val r = rgba.get(q).toInt() and 255; val g = rgba.get(q + 1).toInt() and 255; val b = rgba.get(q + 2).toInt() and 255
            nv[j * wPad + x0 + i] = ((77 * r + 150 * g + 29 * b + 128) shr 8).toByte()
        }
    }
    var j = 0
    while (j < ch) {
        val j1 = min(j + 1, ch - 1)
        var i = 0
        while (i < cw) {
            val i1 = min(i + 1, cw - 1)
            var r = 0; var g = 0; var b = 0
            for (jj in intArrayOf(j, j1)) for (ii in intArrayOf(i, i1)) {
                val q = (jj * cw + ii) * 4
                r += rgba.get(q).toInt() and 255; g += rgba.get(q + 1).toInt() and 255; b += rgba.get(q + 2).toInt() and 255
            }
            val cb = (128 + ((-43 * r - 85 * g + 128 * b + 512) shr 10)).coerceIn(0, 255)
            val cr = (128 + ((128 * r - 107 * g - 21 * b + 512) shr 10)).coerceIn(0, 255)
            val at = uv + (j / 2) * wPad + ((x0 + i) / 2) * 2
            nv[at] = cr.toByte(); nv[at + 1] = cb.toByte()
            i += 2
        }
        j += 2
    }
    // An odd picture has one more column and row in the strip than in the picture: they repeat the last ones.
    if (x0 + cw == wPad - 1) for (y in 0 until ch) nv[y * wPad + wPad - 1] = nv[y * wPad + wPad - 2]
    if (ch < hPad) System.arraycopy(nv, (ch - 1) * wPad + x0, nv, ch * wPad + x0, cw + if (x0 + cw == wPad - 1) 1 else 0)
}

/** Draws the tile as the piece of the file sees it: each point of the tile at its own place, through [toSource]. */
private val FETCH = HEAD + """
uniform sampler2D src;
uniform mat3 toSource;
void main() { o = vec4(texture(src, (toSource * vec3(uv, 1.0)).xy).rgb, 1.0); }
"""

/**
 * Joins JPEG strips (each the full width of the picture and a whole number of rows of blocks high, but the last) into one JPEG: the first strip's header (with the height of the whole and a
 * restart interval the size of a strip), then the coded data of every strip with a restart marker between them. It works because every strip begins with a zero predictor of the colours, like
 * after a restart marker, and because the encoder codes every strip with the same tables; this is checked, and an error is thrown when it is not so.
 */
internal class JpegStitch(private val out: OutputStream, private val width: Int, private val height: Int, private val icc: ByteArray = ByteArray(0)) {
    private class Head(val bytes: ByteArray, val sos: Int, val end: Int, val heightAt: Int, val mcuW: Int, val mcuH: Int, val hasRestart: Boolean)
    private var first: Head? = null
    private var firstHeight = 0
    private var count = 0

    private fun parse(b: ByteArray): Head {
        require(b.size > 4 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) { "not a JPEG" }
        var i = 2; var sof = -1; var mw = 0; var mh = 0; var dri = false
        while (i + 4 <= b.size) {
            require(b[i] == 0xFF.toByte()) { "bad marker" }
            val m = b[i + 1].toInt() and 255
            val len = ((b[i + 2].toInt() and 255) shl 8) or (b[i + 3].toInt() and 255)
            if (m == 0xDD) dri = true
            if (m == 0xC0 || m == 0xC1) {
                sof = i + 5   // precision, then height
                val n = b[i + 9].toInt() and 255
                var hm = 1; var vm = 1
                for (k in 0 until n) { val hv = b[i + 11 + 3 * k].toInt() and 255; hm = max(hm, hv shr 4); vm = max(vm, hv and 15) }
                mw = 8 * hm; mh = 8 * vm
            } else require(m != 0xC2 && m != 0xC9 && m != 0xCA) { "not a plain JPEG" }
            if (m == 0xDA) { require(sof >= 0) { "no frame" }; return Head(b, i, i + 2 + len, sof, mw, mh, dri) }
            i += 2 + len
        }
        error("no scan")
    }

    private fun same(a: Head, b: Head): Boolean {
        if (a.end != b.end || a.sos != b.sos) return false
        for (i in 0 until a.end) {
            if (i == a.heightAt || i == a.heightAt + 1) continue
            if (a.bytes[i] != b.bytes[i]) { Diagnostics.note("strips differ at byte $i of ${a.end} (frame height at ${a.heightAt}, scan at ${a.sos})"); return false }
        }
        return true
    }

    fun add(strip: ByteArray, rows: Int) {
        val h = parse(strip)
        require(!h.hasRestart) { "the strip has restarts already" }
        val f = first
        if (f == null) {
            first = h; firstHeight = rows
            val perStrip = ((width + h.mcuW - 1) / h.mcuW) * ((rows + h.mcuH - 1) / h.mcuH)
            require(perStrip in 1..65535) { "restart interval $perStrip" }
            val head = strip.copyOf(h.end)
            head[h.heightAt] = (height shr 8).toByte(); head[h.heightAt + 1] = height.toByte()
            head[h.heightAt + 2] = (width shr 8).toByte(); head[h.heightAt + 3] = width.toByte()
            // The colour profile goes after the first marker (the JFIF one, when there is one), before the tables.
            val at = if (head[3] == 0xE0.toByte()) 4 + (((head[4].toInt() and 255) shl 8) or (head[5].toInt() and 255)) else 2
            out.write(head, 0, at); out.write(icc); out.write(head, at, h.sos - at)
            out.write(byteArrayOf(0xFF.toByte(), 0xDD.toByte(), 0, 4, (perStrip shr 8).toByte(), perStrip.toByte()))
            out.write(head, h.sos, h.end - h.sos)
        } else {
            require(firstHeight % f.mcuH == 0) { "a strip is not whole blocks high" }
            require(same(f, h)) { "the strips do not share their tables" }
            require(rows <= firstHeight) { "a strip is taller than the first" }
            out.write(0xFF); out.write(0xD0 + ((count - 1) and 7))
        }
        require(strip[strip.size - 2] == 0xFF.toByte() && strip[strip.size - 1] == 0xD9.toByte()) { "no end of image" }
        out.write(strip, h.end, strip.size - 2 - h.end)
        count++
    }

    fun finish() { check(count > 0); out.write(0xFF); out.write(0xD9) }
}
