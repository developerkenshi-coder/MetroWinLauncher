package com.metrowin.launcher.photos.edit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt

/*
 * Step G of the studio: a gradient (a change that fades along a line or round a point), a noise remover, a lens correction and an HDR look. As before, each shader has its reference here and the
 * test on the phone checks that they agree. Places are fractions of the picture (0 to 1 from the top left).
 */

private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
private fun FloatArray.at(i: Int, or: Float = 0f) = getOrElse(i) { or }

/**
 * A gradient: a change (as the brush has: [exposure], [warmth], [saturation], [contrast], each -1 to 1) that is full on one side of a line and fades away across it ([round] false), or full inside
 * a circle and fading outside it ([round] true); [flip] takes the other side. ([x], [y]) is a place of the line (the middle of the circle), [angle] turns the line (-1 to 1, a quarter turn each
 * way from level), [size] is the circle, [feather] how softly it fades.
 */
data class Gradient(val round: Boolean = false, val flip: Boolean = false, val x: Float = 0.5f, val y: Float = 0.5f, val angle: Float = 0f, val size: Float = 0.4f, val feather: Float = 0.5f,
                    val exposure: Float = 0f, val warmth: Float = 0f, val saturation: Float = 0f, val contrast: Float = 0f) {
    val neutral get() = exposure == 0f && warmth == 0f && saturation == 0f && contrast == 0f
    fun toValues() = floatArrayOf(if (round) 1f else 0f, if (flip) 1f else 0f, x, y, angle, size, feather, exposure, warmth, saturation, contrast)
    fun change() = Brush(exposure, warmth, saturation, contrast)

    companion object {
        fun of(v: FloatArray) = Gradient(v.at(0) > 0.5f, v.at(1) > 0.5f, v.at(2, 0.5f).coerceIn(0f, 1f), v.at(3, 0.5f).coerceIn(0f, 1f), v.at(4).coerceIn(-1f, 1f), v.at(5, 0.4f).coerceIn(0f, 1f), v.at(6, 0.5f).coerceIn(0f, 1f),
            v.at(7).coerceIn(-1f, 1f), v.at(8).coerceIn(-1f, 1f), v.at(9).coerceIn(-1f, 1f), v.at(10).coerceIn(-1f, 1f))
    }
}

object GradientMath {
    /** How much of the change shows at ([u], [v]) of a picture [w] by [h] (0 none, 1 all). */
    fun mask(u: Float, v: Float, w: Int, h: Int, g: Gradient): Float {
        val side = max(w, h).toFloat()
        val px = (u - g.x) * w / side; val py = (v - g.y) * h / side
        val width = 0.02f + g.feather * 0.5f
        val m = if (g.round) {
            val r0 = 0.05f + g.size * 0.6f
            1f - smooth(r0, r0 + width, sqrt(px * px + py * py))
        } else {
            val a = g.angle * PI.toFloat() / 2f
            1f - smooth(-width, width, px * sin(a) + py * cos(a))
        }
        return if (g.flip) 1f - m else m
    }

    fun apply(rgb: FloatArray, u: Float, v: Float, w: Int, h: Int, g: Gradient): FloatArray = BrushMath.apply(rgb, mask(u, v, w, h, g), g.change())
}

/** The noise remover: [luma] smooths the bright-and-dark speckle where there is no edge, [colour] the coloured speckle (the colour is taken from a wide look) where the colour does not change much; each 0 to 1. */
data class Denoise(val luma: Float = 0f, val colour: Float = 0f) {
    val neutral get() = luma == 0f && colour == 0f
    fun toValues() = floatArrayOf(luma, colour)

    companion object { fun of(v: FloatArray) = Denoise(v.at(0).coerceIn(0f, 1f), v.at(1).coerceIn(0f, 1f)) }
}

object DenoiseMath {
    /** The two blurs, as fractions of the longest side. */
    const val SMALL = 1f / 800f
    const val WIDE = 1f / 150f

    /** [rgb] cleaned, with [small] and [wide] the same place of a small and a wide blur of the picture. */
    fun apply(rgb: FloatArray, small: FloatArray, wide: FloatArray, d: Denoise): FloatArray {
        val k = d.luma * (1f - smooth(0.02f, 0.10f, abs(luma(rgb) - luma(small))))
        val y = FloatArray(3) { rgb[it] + (small[it] - rgb[it]) * k }
        val ly = luma(y); val lw = luma(wide); val lr = luma(rgb)
        val dc = sqrt((0 until 3).sumOf { i -> val e = (rgb[i] - lr) - (wide[i] - lw); (e * e).toDouble() }.toFloat())
        val kc = d.colour * (1f - smooth(0.05f, 0.20f, dc))
        return FloatArray(3) { (y[it] + ((ly + wide[it] - lw) - y[it]) * kc).coerceIn(0f, 1f) }
    }
}

/** A lens correction: [distortion] takes out barrel (negative) or pincushion (positive) bending, [fringe] the coloured edge at the border of the picture (red and blue seen at a different size); each -1 to 1. */
data class LensFix(val distortion: Float = 0f, val fringe: Float = 0f) {
    val neutral get() = distortion == 0f && fringe == 0f
    fun toValues() = floatArrayOf(distortion, fringe)

    companion object { fun of(v: FloatArray) = LensFix(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f)) }
}

object LensFixMath {
    const val BEND = 0.25f
    const val SPREAD = 0.01f

    /** How much the picture is brought closer so that nothing outside it is shown. */
    fun zoom(l: LensFix) = max(1f, 1f + l.distortion * BEND) * (1f + abs(l.fringe) * SPREAD)

    /** Where in the source the place ([u], [v]) of the finished picture ([w] by [h]) comes from, for the colour [channel] (0 red, 1 green, 2 blue). */
    fun source(u: Float, v: Float, w: Int, h: Int, l: LensFix, channel: Int): FloatArray {
        val half = 0.5f * sqrt((w * w + h * h).toFloat())
        val px = (u - 0.5f) * w / half; val py = (v - 0.5f) * h / half
        val r2 = px * px + py * py
        val spread = 1f + l.fringe * SPREAD * (1 - channel)
        val s = (1f + l.distortion * BEND * r2) * spread / zoom(l)
        return floatArrayOf(0.5f + (u - 0.5f) * s, 0.5f + (v - 0.5f) * s)
    }
}

/** An HDR look: the dark parts are lifted and the bright ones brought down by what is round them, and the fine contrast is raised; [amount] 0 to 1. */
data class Hdr(val amount: Float = 0f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(amount)

    companion object { fun of(v: FloatArray) = Hdr(v.at(0).coerceIn(0f, 1f)) }
}

object HdrMath {
    const val BASE = 1f / 12f
    const val FINE = 1f / 150f

    fun apply(rgb: FloatArray, base: FloatArray, fine: FloatArray, h: Hdr): FloatArray {
        val a = h.amount
        val s = 1f + a * 0.6f * (0.5f - luma(base))
        val t = FloatArray(3) { rgb[it] * s + a * 0.8f * (rgb[it] - fine[it]) }
        val g = luma(t)
        return FloatArray(3) { (g + (t[it] - g) * (1f + 0.25f * a)).coerceIn(0f, 1f) }
    }
}
