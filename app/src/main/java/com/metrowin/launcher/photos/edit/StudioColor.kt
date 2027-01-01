package com.metrowin.launcher.photos.edit

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The reference of the colour tools of step B, in plain Kotlin: each shader of the studio does the same on the chip and the test on the phone checks that the two agree. Colours are
 * from 0 to 1, the way a picture is stored (not linear).
 */

private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
private fun clamp3(r: Float, g: Float, b: Float) = floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
private fun fract(x: Float) = x - floor(x)
private fun FloatArray.at(i: Int, or: Float = 0f) = getOrElse(i) { or }

/** White balance: [temperature] (negative cooler, positive warmer) and [tint] (negative greener, positive more magenta), each -1 to 1. */
data class WhiteBalance(val temperature: Float = 0f, val tint: Float = 0f) {
    val neutral get() = this == WhiteBalance()
    fun toValues() = floatArrayOf(temperature, tint)

    companion object { fun of(v: FloatArray) = WhiteBalance(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f)) }
}

object WhiteBalanceMath {
    /** What red, green and blue are multiplied by. */
    fun gains(w: WhiteBalance) = floatArrayOf(1f + 0.25f * w.temperature + 0.08f * w.tint, 1f - 0.16f * w.tint, 1f - 0.25f * w.temperature + 0.08f * w.tint)

    fun apply(rgb: FloatArray, w: WhiteBalance): FloatArray { val g = gains(w); return clamp3(rgb[0] * g[0], rgb[1] * g[1], rgb[2] * g[2]) }

    /** The balance that turns [rgb] (a colour that should be grey, as picked from the picture) into a grey; out of what the sliders can do it stops at their ends. */
    fun pick(rgb: FloatArray): WhiteBalance {
        val r = max(rgb[0], 0.02f); val g = max(rgb[1], 0.02f); val b = max(rgb[2], 0.02f)
        val a11 = 0.25f * r; val a12 = 0.08f * r + 0.16f * g; val b1 = g - r
        val a21 = -0.25f * b; val a22 = 0.08f * b + 0.16f * g; val b2 = g - b
        val det = a11 * a22 - a12 * a21
        if (abs(det) < 1e-6f) return WhiteBalance()
        return WhiteBalance(((b1 * a22 - a12 * b2) / det).coerceIn(-1f, 1f), ((a11 * b2 - a21 * b1) / det).coerceIn(-1f, 1f))
    }
}

/**
 * Curves: four curves (all colours, red, green, blue), each through five points that stand at a quarter of the way from each other; what a point holds is how high the curve is there.
 * Kept as 20 numbers, the four curves one after the other. The curve of all colours is applied first, then that of the colour.
 */
object CurveMath {
    const val POINTS = 5
    const val CURVES = 4
    private val LINE = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)

    fun identity() = FloatArray(POINTS * CURVES) { LINE[it % POINTS] }

    /** [v] as 20 numbers from 0 to 1; the straight lines when it is not 20 of them. */
    fun fixed(v: FloatArray): FloatArray = if (v.size == POINTS * CURVES) FloatArray(v.size) { v[it].coerceIn(0f, 1f) } else identity()

    fun neutral(v: FloatArray) = fixed(v).contentEquals(identity())

    /** The curve that starts at point [from] of [v], at 256 places: a cubic that keeps the order of the points (it never swings past them). */
    fun lut(v: FloatArray, from: Int): FloatArray {
        val y = FloatArray(POINTS) { v[from + it] }
        val h = 1f / (POINTS - 1)
        val d = FloatArray(POINTS - 1) { (y[it + 1] - y[it]) / h }
        val m = FloatArray(POINTS)
        m[0] = d[0]; m[POINTS - 1] = d[POINTS - 2]
        for (k in 1 until POINTS - 1) m[k] = if (d[k - 1] * d[k] <= 0f) 0f else 2f * d[k - 1] * d[k] / (d[k - 1] + d[k])
        return FloatArray(256) { i ->
            val x = i / 255f
            val k = min((x / h).toInt(), POINTS - 2)
            val t = (x - k * h) / h
            val t2 = t * t; val t3 = t2 * t
            (( 2 * t3 - 3 * t2 + 1) * y[k] + (t3 - 2 * t2 + t) * h * m[k] + (-2 * t3 + 3 * t2) * y[k + 1] + (t3 - t2) * h * m[k + 1]).coerceIn(0f, 1f)
        }
    }

    /** The value of [table] (256 places) at [x], 0 to 1, between its two nearest places. */
    fun lookup(table: FloatArray, x: Float): Float {
        val p = x.coerceIn(0f, 1f) * 255f
        val i = min(floor(p).toInt(), 254)
        val f = p - i
        return table[i] * (1f - f) + table[i + 1] * f
    }

    /** One table for each of red, green and blue, the curve of all colours and the curve of the colour already joined. */
    fun tables(v: FloatArray): Array<FloatArray> {
        val f = fixed(v)
        val master = lut(f, 0)
        return Array(3) { c -> val own = lut(f, POINTS * (c + 1)); FloatArray(256) { lookup(own, master[it]) } }
    }

    fun apply(rgb: FloatArray, tables: Array<FloatArray>) = floatArrayOf(lookup(tables[0], rgb[0]), lookup(tables[1], rgb[1]), lookup(tables[2], rgb[2]))

    /** The three tables as the 256 pixels (4 bytes each) of a picture the chip reads. */
    fun bytes(tables: Array<FloatArray>) = ByteArray(256 * 4) { n -> val i = n / 4; if (n % 4 == 3) -1 else (tables[n % 4][i] * 255f).roundToInt().toByte() }
}

/**
 * Colour by colour: for each of eight colours (red, orange, yellow, green, aqua, blue, purple, magenta) a change of [hue] (a shift of up to 30 degrees), of [sat] and of [lum] (lighter or
 * darker), each -1 to 1. Kept as 24 numbers: for each colour its three. A shade between two of the colours takes a mix of their changes.
 */
object HslMath {
    const val COLORS = 8
    val CENTERS = floatArrayOf(0f, 30f, 60f, 120f, 180f, 240f, 270f, 320f)

    fun fixed(v: FloatArray) = FloatArray(COLORS * 3) { v.at(it).coerceIn(-1f, 1f) }
    fun neutral(v: FloatArray) = fixed(v).all { it == 0f }

    /** The hue, saturation and lightness changes at [degrees] of the colour wheel. */
    fun at(v: FloatArray, degrees: Float): FloatArray {
        for (i in 0 until COLORS) {
            val lo = CENTERS[i]; val hi = if (i == COLORS - 1) 360f else CENTERS[i + 1]
            if (degrees >= lo && degrees < hi) {
                val t = (degrees - lo) / (hi - lo); val j = (i + 1) % COLORS
                return FloatArray(3) { v[i * 3 + it] * (1f - t) + v[j * 3 + it] * t }
            }
        }
        return floatArrayOf(v[0], v[1], v[2])
    }

    fun toHsv(c: FloatArray): FloatArray {
        val mx = max(c[0], max(c[1], c[2])); val mn = min(c[0], min(c[1], c[2])); val d = mx - mn
        var h = 0f
        if (d > 1e-6f) {
            h = when (mx) {
                c[0] -> (((c[1] - c[2]) / d) % 6f + 6f) % 6f
                c[1] -> (c[2] - c[0]) / d + 2f
                else -> (c[0] - c[1]) / d + 4f
            } / 6f
        }
        return floatArrayOf(h, if (mx > 1e-6f) d / mx else 0f, mx)
    }

    fun fromHsv(h: Float, s: Float, v: Float): FloatArray = FloatArray(3) { k ->
        val p = abs(fract(h + floatArrayOf(1f, 2f / 3f, 1f / 3f)[k]) * 6f - 3f)
        v * (1f + (( p - 1f).coerceIn(0f, 1f) - 1f) * s)
    }

    fun apply(rgb: FloatArray, v: FloatArray): FloatArray {
        val hsv = toHsv(rgb)
        val w = min(1f, hsv[1] * 3f)
        val a = at(v, hsv[0] * 360f)
        val out = fromHsv(fract(hsv[0] + a[0] * w * 30f / 360f), (hsv[1] * (1f + a[1] * w)).coerceIn(0f, 1f), hsv[2])
        val k = a[2] * w * 0.5f
        for (i in 0..2) out[i] = if (k > 0f) out[i] + (1f - out[i]) * k else out[i] * (1f + k)
        return clamp3(out[0], out[1], out[2])
    }
}

/** Details: [structure] is local contrast over a wide area, [sharpen] over a few pixels; both -1 to 1 (negative softens). */
data class Details(val structure: Float = 0f, val sharpen: Float = 0f) {
    val neutral get() = this == Details()
    fun toValues() = floatArrayOf(structure, sharpen)

    companion object { fun of(v: FloatArray) = Details(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f)) }
}

object DetailsMath {
    /** Radius of what the blurred copies stand for, as a fraction of the longest side of the picture. */
    const val STRUCTURE_RADIUS = 1f / 100f
    const val SHARPEN_RADIUS = 1f / 700f

    /** [mid] and [fine] are the same place of a wide and of a narrow blur of the picture. */
    fun apply(rgb: FloatArray, mid: FloatArray, fine: FloatArray, d: Details) = clamp3(
        rgb[0] + 1.5f * d.structure * (rgb[0] - mid[0]) + 1.5f * d.sharpen * (rgb[0] - fine[0]),
        rgb[1] + 1.5f * d.structure * (rgb[1] - mid[1]) + 1.5f * d.sharpen * (rgb[1] - fine[1]),
        rgb[2] + 1.5f * d.structure * (rgb[2] - mid[2]) + 1.5f * d.sharpen * (rgb[2] - fine[2]),
    )
}

/** Tonality: local contrast of the dark ([low]), middle ([mid]) and bright ([high]) parts of the picture, each -1 to 1. */
data class Tonality(val low: Float = 0f, val mid: Float = 0f, val high: Float = 0f) {
    val neutral get() = this == Tonality()
    fun toValues() = floatArrayOf(low, mid, high)

    companion object { fun of(v: FloatArray) = Tonality(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f), v.at(2).coerceIn(-1f, 1f)) }
}

object TonalityMath {
    const val RADIUS = 1f / 40f

    /** The weight of the dark, middle and bright zone for a surrounding of lightness [l]. */
    fun zones(l: Float): FloatArray { val lo = 1f - smooth(0.2f, 0.5f, l); val hi = smooth(0.5f, 0.8f, l); return floatArrayOf(lo, max(0f, 1f - lo - hi), hi) }

    fun apply(rgb: FloatArray, blur: FloatArray, t: Tonality): FloatArray {
        val z = zones(luma(blur))
        val k = 1.5f * (t.low * z[0] + t.mid * z[1] + t.high * z[2])
        return clamp3(rgb[0] + k * (rgb[0] - blur[0]), rgb[1] + k * (rgb[1] - blur[1]), rgb[2] + k * (rgb[2] - blur[2]))
    }
}

/** Vignette: [amount] darkens the edges when negative and lightens them when positive; [size] is how far from the middle it starts and [feather] how softly, both 0 to 1. */
data class Vignette(val amount: Float = 0f, val size: Float = 0.5f, val feather: Float = 0.5f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(amount, size, feather)

    companion object { fun of(v: FloatArray) = Vignette(v.at(0).coerceIn(-1f, 1f), v.at(1, 0.5f).coerceIn(0f, 1f), v.at(2, 0.5f).coerceIn(0f, 1f)) }
}

object VignetteMath {
    /** [rgb] at the place ([x], [y]) of the picture, each 0 to 1 from the top left: the edge of the picture is where the distance from the middle is 1. */
    fun apply(rgb: FloatArray, x: Float, y: Float, v: Vignette): FloatArray {
        val dx = (x - 0.5f) * 2f; val dy = (y - 0.5f) * 2f
        val r = sqrt(dx * dx + dy * dy) / 1.41421356f
        val a = v.size * 0.8f
        val m = smooth(a, a + 0.05f + v.feather * 0.7f, r)
        return FloatArray(3) { c ->
            val s = rgb[c]
            (if (v.amount < 0f) s * (1f + v.amount * m) else s + (1f - s) * v.amount * m * 0.8f).coerceIn(0f, 1f)
        }
    }
}
