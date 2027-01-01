package com.metrowin.launcher.photos.edit

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Step E of the studio: perspective, frame (also to widen the picture with a mirror), a text, a second picture laid over the first, and a soft skin. As before, each shader has its
 * reference here, and the test on the phone checks that they agree. Places are fractions of the picture (0 to 1 from the top left).
 */

private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
private fun FloatArray.at(i: Int, or: Float = 0f) = getOrElse(i) { or }

/** A text kept as the numbers of its letters, after [n] (every letter of a text is far below 2^24, so a float holds it). */
private fun textOf(v: FloatArray, from: Int): String {
    val n = v.at(from).toInt().coerceIn(0, 200)
    return String(CharArray(minOf(n, max(0, v.size - from - 1))) { v[from + 1 + it].toInt().toChar() })
}

private fun textValues(s: String): List<Float> = listOf(s.length.toFloat()) + s.map { it.code.toFloat() }

/** Perspective: [vertical] tilts the picture about a level line (top far, bottom near for a positive value) and [horizontal] about an upright line; each -1 to 1. */
data class Perspective(val vertical: Float = 0f, val horizontal: Float = 0f) {
    val neutral get() = vertical == 0f && horizontal == 0f
    fun toValues() = floatArrayOf(vertical, horizontal)

    companion object { fun of(v: FloatArray) = Perspective(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f)) }
}

object PerspectiveMath {
    /** The tilt of 1 in the maths below; 0.8 keeps the divisor well away from zero. */
    const val STRENGTH = 0.8f

    /** How much the picture is brought closer so that nothing outside the source is shown: the smallest that does it, as the corners are where it is worst. */
    fun zoom(p: Perspective) = 1f + 0.5f * (abs(p.horizontal * STRENGTH) + abs(p.vertical * STRENGTH))

    /** Where in the source the place ([u], [v]) of the finished picture comes from. */
    fun source(u: Float, v: Float, p: Perspective): FloatArray {
        val x = u - 0.5f; val y = v - 0.5f
        val w = zoom(p) + p.horizontal * STRENGTH * x + p.vertical * STRENGTH * y
        return floatArrayOf(0.5f + x / w, 0.5f + y / w)
    }
}

/**
 * A frame: the picture is brought a little smaller by [width] (a fraction of each side) and what is left round it is filled with the colour ([r], [g], [b]) or, with [mirror], with the
 * picture reflected, as a way to widen it. [corner] (0 to 1) rounds the corners of the picture (not with a mirror).
 */
data class PictureFrame(val width: Float = 0f, val corner: Float = 0f, val mirror: Boolean = false, val r: Float = 1f, val g: Float = 1f, val b: Float = 1f) {
    val neutral get() = width == 0f && corner == 0f
    fun toValues() = floatArrayOf(width, corner, if (mirror) 1f else 0f, r, g, b)

    companion object {
        const val MAX_WIDTH = 0.25f
        fun of(v: FloatArray) = PictureFrame(v.at(0).coerceIn(0f, MAX_WIDTH), v.at(1).coerceIn(0f, 1f), v.at(2) > 0.5f, v.at(3, 1f).coerceIn(0f, 1f), v.at(4, 1f).coerceIn(0f, 1f), v.at(5, 1f).coerceIn(0f, 1f))
    }
}

object FrameMath {
    /** [t] as if the picture went on, turned over at every edge, for ever. */
    fun reflect(t: Float): Float { val r = t - 2f * floor(t / 2f); return if (r > 1f) 2f - r else r }

    /** How much of the picture shows at ([u], [v]) of a finished picture [w] by [h] (1 inside the rounded corners, 0 outside, a pixel wide between). */
    fun inside(u: Float, v: Float, w: Int, h: Int, f: PictureFrame): Float {
        val side = max(w, h).toFloat()
        val s = 1f - 2f * f.width
        val hx = 0.5f * s * w / side; val hy = 0.5f * s * h / side
        val r = f.corner * min(hx, hy)
        val px = abs((u - 0.5f) * w / side) - hx + r; val py = abs((v - 0.5f) * h / side) - hy + r
        val d = sqrt(max(px, 0f) * max(px, 0f) + max(py, 0f) * max(py, 0f)) + min(max(px, py), 0f) - r
        val aa = 1f / side
        return 1f - smooth(-0.5f * aa, 0.5f * aa, d)
    }

    /** The colour at ([u], [v]); [sample] gives the colour of the picture at a place of it. */
    fun apply(u: Float, v: Float, w: Int, h: Int, f: PictureFrame, sample: (Float, Float) -> FloatArray): FloatArray {
        val s = 1f - 2f * f.width
        val su = (u - 0.5f) / s + 0.5f; val sv = (v - 0.5f) / s + 0.5f
        if (f.mirror) return sample(reflect(su), reflect(sv))
        val c = sample(su.coerceIn(0f, 1f), sv.coerceIn(0f, 1f))
        val k = inside(u, v, w, h, f)
        return floatArrayOf(f.r + (c[0] - f.r) * k, f.g + (c[1] - f.g) * k, f.b + (c[2] - f.b) * k)
    }
}

/** A text on the picture: the middle of it ([x], [y]), the height of a letter as a fraction of the longest side ([size]), the colour and whether it has a shadow. */
data class TextMark(val text: String = "", val x: Float = 0.5f, val y: Float = 0.5f, val size: Float = 0.08f, val r: Float = 1f, val g: Float = 1f, val b: Float = 1f, val shadow: Boolean = true) {
    val neutral get() = text.isBlank()
    fun toValues() = (listOf(x, y, size, r, g, b, if (shadow) 1f else 0f) + textValues(text.take(MAX_LENGTH))).toFloatArray()

    companion object {
        const val MAX_LENGTH = 80
        fun of(v: FloatArray) = TextMark(textOf(v, 7).take(MAX_LENGTH), v.at(0, 0.5f).coerceIn(0f, 1f), v.at(1, 0.5f).coerceIn(0f, 1f), v.at(2, 0.08f).coerceIn(0.02f, 0.3f), v.at(3, 1f).coerceIn(0f, 1f), v.at(4, 1f).coerceIn(0f, 1f), v.at(5, 1f).coerceIn(0f, 1f), v.at(6, 1f) > 0.5f)
    }
}

object TextMath {
    /** The shadow shows [SHADOW] of black where the letters are not, one letter's [SHADOW_SHIFT] down and to the right of them. */
    const val SHADOW = 0.6f
    const val SHADOW_SHIFT = 0.06f

    /** [rgb] with the text over it: [cover] how much a letter is there, [shade] how much the shadow is (both 0 to 1). */
    fun apply(rgb: FloatArray, cover: Float, shade: Float, t: TextMark): FloatArray {
        val dark = FloatArray(3) { rgb[it] * (1f - shade * SHADOW) }
        return floatArrayOf(dark[0] + (t.r - dark[0]) * cover, dark[1] + (t.g - dark[1]) * cover, dark[2] + (t.b - dark[2]) * cover)
    }
}

/** A second picture over the first, as [mode] says (0 in its place, 1 screen, 2 multiply, 3 the lighter of the two), as much as [amount]; [source] is where it is (an address of the phone). */
data class DoubleExposure(val mode: Int = 0, val amount: Float = 0.5f, val source: String = "") {
    val neutral get() = source.isEmpty()
    fun toValues() = (listOf(mode.toFloat(), amount) + textValues(source.take(MAX_SOURCE))).toFloatArray()

    companion object {
        const val MODES = 4
        const val MAX_SOURCE = 190
        fun of(v: FloatArray) = DoubleExposure(Math.round(v.at(0)).coerceIn(0, MODES - 1), v.at(1, 0.5f).coerceIn(0f, 1f), textOf(v, 2).take(MAX_SOURCE))
    }
}

object DoubleMath {
    /** [c] with [d] laid over it. */
    fun apply(c: FloatArray, d: FloatArray, e: DoubleExposure): FloatArray = FloatArray(3) {
        val r = when (e.mode) { 1 -> 1f - (1f - c[it]) * (1f - d[it]); 2 -> c[it] * d[it]; 3 -> max(c[it], d[it]); else -> d[it] }
        c[it] + (r - c[it]) * e.amount
    }

    /** How much of the second picture ([w2] by [h2]) a picture [w1] by [h1] shows in each direction: the second fills it, cut where it is longer. */
    fun fit(w1: Int, h1: Int, w2: Int, h2: Int): FloatArray {
        val a1 = w1.toFloat() / h1; val a2 = w2.toFloat() / h2
        return if (a2 > a1) floatArrayOf(a1 / a2, 1f) else floatArrayOf(1f, a2 / a1)
    }
}

/** A soft skin: what looks like skin and has no edge is brought to its blurred self, as much as [amount] (0 to 1). */
data class Portrait(val amount: Float = 0f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(amount)

    companion object { fun of(v: FloatArray) = Portrait(v.at(0).coerceIn(0f, 1f)) }
}

object PortraitMath {
    /** The blur is this fraction of the longest side wide. */
    const val RADIUS = 1f / 300f

    /** How much a colour looks like skin: red above green above blue, by a middling amount (a rule of thumb: no faces are looked for). */
    fun skin(c: FloatArray) = smooth(0.30f, 0.45f, c[0]) * smooth(0f, 0.03f, c[0] - c[1]) * smooth(0f, 0.03f, c[1] - c[2]) * (1f - smooth(0.20f, 0.35f, c[0] - c[1]))

    fun apply(rgb: FloatArray, blurred: FloatArray, p: Portrait): FloatArray {
        val k = p.amount * skin(rgb) * (1f - smooth(0.04f, 0.14f, abs(luma(rgb) - luma(blurred))))
        return FloatArray(3) { rgb[it] + (blurred[it] - rgb[it]) * k }
    }
}
