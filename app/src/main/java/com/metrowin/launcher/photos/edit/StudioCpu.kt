package com.metrowin.launcher.photos.edit

import android.graphics.Bitmap
import android.graphics.ColorSpace
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The studio without a graphics chip: the same steps, run on the processor with the reference maths of every tool (the one the tests hold the shaders to). It is slow and a little coarser in the
 * blurs (a few box blurs for a Gaussian one), and it does without the noise of the last copy, but it gives the same picture to the eye, so a phone with no OpenGL ES 3 still has the studio.
 */
internal object StudioCpu {
    /** A picture as floats: red, green and blue of each pixel, 0 to 1 as it is stored. */
    private class Img(val w: Int, val h: Int, val px: FloatArray)

    /** [bitmap] with every step of [stack] run over it (the spots of the healing first, as on the chip); [second] is the picture of the double exposure, when there is one. */
    fun run(bitmap: Bitmap, stack: PhotoStack, second: Bitmap?): Bitmap {
        val heal = stack.step(Tool.Heal)?.values?.let { Heal.of(it) }
        var img = load(if (heal == null || heal.neutral) bitmap else healBitmap(bitmap, heal))
        val other = second?.let { load(it) }
        for (step in stack.steps) img = apply(img, step, other)
        return save(img, bitmap.colorSpace)
    }

    private fun load(b: Bitmap): Img {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return Img(b.width, b.height, FloatArray(px.size * 3) { ((px[it / 3] ushr (16 - 8 * (it % 3))) and 0xFF) / 255f })
    }

    private fun save(i: Img, space: ColorSpace?): Bitmap {
        val px = IntArray(i.w * i.h) { n ->
            var c = 0xFF shl 24
            for (k in 0..2) c = c or ((i.px[n * 3 + k] * 255f).roundToInt().coerceIn(0, 255) shl (16 - 8 * k))
            c
        }
        val bmp = runCatching { Bitmap.createBitmap(i.w, i.h, Bitmap.Config.ARGB_8888, true, space ?: ColorSpace.get(ColorSpace.Named.SRGB)) }.getOrElse { Bitmap.createBitmap(i.w, i.h, Bitmap.Config.ARGB_8888) }
        bmp.setPixels(px, 0, i.w, 0, 0, i.w, i.h)
        return bmp
    }

    /** The colour of [i] at the place ([u], [v]) (each 0 to 1), between the pixels as the chip reads it; outside, the nearest edge. */
    private fun sample(i: Img, u: Float, v: Float): FloatArray {
        val fx = (u * i.w - 0.5f).coerceIn(0f, i.w - 1f); val fy = (v * i.h - 0.5f).coerceIn(0f, i.h - 1f)
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt(); val x1 = min(x0 + 1, i.w - 1); val y1 = min(y0 + 1, i.h - 1)
        val tx = fx - x0; val ty = fy - y0
        return FloatArray(3) { c ->
            val a = i.px[(y0 * i.w + x0) * 3 + c] * (1 - tx) + i.px[(y0 * i.w + x1) * 3 + c] * tx
            val b = i.px[(y1 * i.w + x0) * 3 + c] * (1 - tx) + i.px[(y1 * i.w + x1) * 3 + c] * tx
            a * (1 - ty) + b * ty
        }
    }

    /** The same for one channel of [a] ([w] by [h]). */
    private fun sample1(a: FloatArray, w: Int, h: Int, u: Float, v: Float): Float {
        val fx = (u * w - 0.5f).coerceIn(0f, w - 1f); val fy = (v * h - 0.5f).coerceIn(0f, h - 1f)
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt(); val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0; val ty = fy - y0
        return (a[y0 * w + x0] * (1 - tx) + a[y0 * w + x1] * tx) * (1 - ty) + (a[y1 * w + x0] * (1 - tx) + a[y1 * w + x1] * tx) * ty
    }

    private fun alphaOf(b: Bitmap): FloatArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return FloatArray(px.size) { (px[it] ushr 24) / 255f }
    }

    /** A picture of the same size where each pixel ([x], [y], at [u], [v] of the picture) is what [f] makes of its colour. */
    private inline fun each(i: Img, f: (x: Int, y: Int, u: Float, v: Float, rgb: FloatArray) -> FloatArray): Img {
        val out = FloatArray(i.px.size)
        for (y in 0 until i.h) for (x in 0 until i.w) {
            val o = (y * i.w + x) * 3
            val r = f(x, y, (x + 0.5f) / i.w, (y + 0.5f) / i.h, floatArrayOf(i.px[o], i.px[o + 1], i.px[o + 2]))
            out[o] = r[0]; out[o + 1] = r[1]; out[o + 2] = r[2]
        }
        return Img(i.w, i.h, out)
    }

    /** A picture [w] by [h] where each pixel is [f] of its place. */
    private inline fun remap(w: Int, h: Int, f: (u: Float, v: Float) -> FloatArray): Img {
        val out = FloatArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) { val r = f((x + 0.5f) / w, (y + 0.5f) / h); val o = (y * w + x) * 3; out[o] = r[0]; out[o + 1] = r[1]; out[o + 2] = r[2] }
        return Img(w, h, out)
    }

    private fun at(i: Img, x: Int, y: Int): FloatArray { val o = (y * i.w + x) * 3; return floatArrayOf(i.px[o], i.px[o + 1], i.px[o + 2]) }

    private fun toLight(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    private fun toStored(c: Float) = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

    /** A blur as wide as [fraction] of the longest side (what the chip does with a few halvings and a few taps), made of three box blurs each way; with [light] on light, not on the stored numbers. */
    private fun blur(i: Img, fraction: Float, light: Boolean = false): Img {
        val sigma = 0.42f * max(i.w, i.h) * fraction
        val width = sqrt(12f * sigma * sigma / 3f + 1f)
        val r = ((width.toInt() - 1) / 2).coerceAtLeast(0)
        if (r == 0) return i
        var a = if (light) FloatArray(i.px.size) { toLight(i.px[it].coerceIn(0f, 1f)) } else i.px.copyOf()
        var b = FloatArray(a.size)
        repeat(3) {
            for (y in 0 until i.h) for (c in 0..2) boxLine(a, b, y * i.w * 3 + c, 3, i.w, r)
            val t = a; a = b; b = t
        }
        repeat(3) {
            for (x in 0 until i.w) for (c in 0..2) boxLine(a, b, x * 3 + c, i.w * 3, i.h, r)
            val t = a; a = b; b = t
        }
        if (light) for (k in a.indices) a[k] = toStored(a[k].coerceIn(0f, 1f))
        return Img(i.w, i.h, a)
    }

    /** The mean of the [2r+1] values round each one of a line of [n] values ([stride] apart from [base] on), the ends continued as they are. */
    private fun boxLine(src: FloatArray, dst: FloatArray, base: Int, stride: Int, n: Int, r: Int) {
        var sum = 0f
        for (j in -r..r) sum += src[base + j.coerceIn(0, n - 1) * stride]
        val inv = 1f / (2 * r + 1)
        dst[base] = sum * inv
        for (x in 1 until n) { sum += src[base + min(x + r, n - 1) * stride] - src[base + max(x - r - 1, 0) * stride]; dst[base + x * stride] = sum * inv }
    }

    private fun apply(i: Img, step: Step, second: Img?): Img {
        val v = step.values
        return when (step.tool) {
            Tool.Crop -> {
                val g = Geometry.of(v)
                if (g.neutral) return i
                val (w, h) = g.outSize(i.w, i.h)
                val m = GeometryMath.toSource(g, i.w, i.h)
                remap(w, h) { u, vv -> val s = Mat3.apply(m, u.toDouble(), vv.toDouble()); sample(i, s[0].toFloat(), s[1].toFloat()) }
            }
            Tool.Tune -> { val t = Tune.of(v); if (t.neutral) return i; val bl = blur(i, 1f / 25f); each(i) { x, y, _, _, c -> ToneMath.apply(c, at(bl, x, y), t) } }
            Tool.WhiteBalance -> { val w = WhiteBalance.of(v); if (w.neutral) return i; each(i) { _, _, _, _, c -> WhiteBalanceMath.apply(c, w) } }
            Tool.Curves -> { val f = CurveMath.fixed(v); if (CurveMath.neutral(f)) return i; val t = CurveMath.tables(f); each(i) { _, _, _, _, c -> CurveMath.apply(c, t) } }
            Tool.Hsl -> { val f = HslMath.fixed(v); if (HslMath.neutral(f)) return i; each(i) { _, _, _, _, c -> HslMath.apply(c, f) } }
            Tool.Details -> {
                val d = Details.of(v); if (d.neutral) return i
                val mid = blur(i, DetailsMath.STRUCTURE_RADIUS); val fine = blur(i, DetailsMath.SHARPEN_RADIUS)
                each(i) { x, y, _, _, c -> DetailsMath.apply(c, at(mid, x, y), at(fine, x, y), d) }
            }
            Tool.Tonality -> { val t = Tonality.of(v); if (t.neutral) return i; val bl = blur(i, TonalityMath.RADIUS); each(i) { x, y, _, _, c -> TonalityMath.apply(c, at(bl, x, y), t) } }
            Tool.Vignette -> { val vg = Vignette.of(v); if (vg.neutral) return i; each(i) { _, _, u, vv, c -> VignetteMath.apply(c, u, vv, vg) } }
            Tool.BlackWhite -> { val b = BlackWhite.of(v); if (b.neutral) return i; each(i) { _, _, _, _, c -> BlackWhiteMath.apply(c, b) } }
            Tool.Grain -> { val g = Grain.of(v); if (g.neutral) return i; each(i) { _, _, u, vv, c -> GrainMath.apply(c, u, vv, i.w, i.h, g) } }
            Tool.Lens -> { val l = LensBlur.of(v); if (l.neutral) return i; val bl = blur(i, LensMath.RADIUS * l.amount, light = true); each(i) { x, y, u, vv, c -> LensMath.apply(c, at(bl, x, y), u, vv, i.w, i.h, l) } }
            Tool.Heal -> i   // done on the pixels before anything else
            Tool.Selective -> {
                val sel = Selective.of(v); if (sel.points.all { it.still }) return i
                val mid = if (sel.points.any { it.structure != 0f }) blur(i, SelectiveMath.STRUCTURE_RADIUS) else null
                each(i) { x, y, u, vv, c -> SelectiveMath.apply(c, if (mid != null) at(mid, x, y) else c, u, vv, i.w, i.h, sel) }
            }
            Tool.Perspective -> { val p = Perspective.of(v); if (p.neutral) return i; remap(i.w, i.h) { u, vv -> val s = PerspectiveMath.source(u, vv, p); sample(i, s[0], s[1]) } }
            Tool.Frame -> { val f = PictureFrame.of(v); if (f.neutral) return i; remap(i.w, i.h) { u, vv -> FrameMath.apply(u, vv, i.w, i.h, f) { su, sv -> sample(i, su, sv) } } }
            Tool.Text -> {
                val t = TextMark.of(v); if (t.neutral) return i
                val px = t.size * max(i.w, i.h)
                val bitmap = TextRaster.render(t.text, px)
                val bw = bitmap.width; val bh = bitmap.height
                val alpha = alphaOf(bitmap); bitmap.recycle()
                val ex = bw.toFloat() / i.w; val ey = bh.toFloat() / i.h
                val sx = TextMath.SHADOW_SHIFT * px / bw; val sy = TextMath.SHADOW_SHIFT * px / bh
                fun cover(lx: Float, ly: Float) = if (lx < 0f || lx > 1f || ly < 0f || ly > 1f) 0f else sample1(alpha, bw, bh, lx, ly)
                each(i) { _, _, u, vv, c ->
                    val lx = (u - t.x) / ex + 0.5f; val ly = (vv - t.y) / ey + 0.5f
                    TextMath.apply(c, cover(lx, ly), if (t.shadow) cover(lx - sx, ly - sy) else 0f, t)
                }
            }
            Tool.Double -> {
                val e = DoubleExposure.of(v); if (e.neutral || second == null || e.amount == 0f) return i
                val fit = DoubleMath.fit(i.w, i.h, second.w, second.h)
                each(i) { _, _, u, vv, c -> DoubleMath.apply(c, sample(second, (u - 0.5f) * fit[0] + 0.5f, (vv - 0.5f) * fit[1] + 0.5f), e) }
            }
            Tool.Portrait -> { val p = Portrait.of(v); if (p.neutral) return i; val bl = blur(i, PortraitMath.RADIUS, light = true); each(i) { x, y, _, _, c -> PortraitMath.apply(c, at(bl, x, y), p) } }
            Tool.Brush -> {
                val b = Brush.of(v); if (b.still || b.strokes.isEmpty()) return i
                val mask = BrushRaster.render(b.strokes, i.w, i.h)
                val mw = mask.width; val mh = mask.height
                val alpha = alphaOf(mask); mask.recycle()
                each(i) { _, _, u, vv, c -> BrushMath.apply(c, sample1(alpha, mw, mh, u, vv), b) }
            }
            Tool.Gradient -> { val g = Gradient.of(v); if (g.neutral) return i; each(i) { _, _, u, vv, c -> GradientMath.apply(c, u, vv, i.w, i.h, g) } }
            Tool.Denoise -> {
                val d = Denoise.of(v); if (d.neutral) return i
                val small = blur(i, DenoiseMath.SMALL); val wide = blur(i, DenoiseMath.WIDE)
                each(i) { x, y, _, _, c -> DenoiseMath.apply(c, at(small, x, y), at(wide, x, y), d) }
            }
            Tool.LensFix -> {
                val l = LensFix.of(v); if (l.neutral) return i
                remap(i.w, i.h) { u, vv -> FloatArray(3) { c -> val s = LensFixMath.source(u, vv, i.w, i.h, l, c); sample(i, s[0], s[1])[c] } }
            }
            Tool.Hdr -> {
                val h = Hdr.of(v); if (h.neutral) return i
                val base = blur(i, HdrMath.BASE); val fine = blur(i, HdrMath.FINE)
                each(i) { x, y, _, _, c -> HdrMath.apply(c, at(base, x, y), at(fine, x, y), h) }
            }
        }
    }
}
