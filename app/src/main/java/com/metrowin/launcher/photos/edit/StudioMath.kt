package com.metrowin.launcher.photos.edit

import com.metrowin.launcher.photos.video.Crop
import com.metrowin.launcher.photos.video.CropMath
import com.metrowin.launcher.photos.video.CropShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The seven regulations of "tune image", each from -1 to 1 with 0 for no change. */
data class Tune(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    /** Local contrast and a little more colour in the middle tones. */
    val ambience: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    /** Negative is cooler, positive warmer. */
    val warmth: Float = 0f,
) {
    val neutral get() = this == Tune()
    fun toValues() = floatArrayOf(brightness, contrast, saturation, ambience, highlights, shadows, warmth)

    companion object {
        fun of(v: FloatArray) = Tune(v.getOrElse(0) { 0f }, v.getOrElse(1) { 0f }, v.getOrElse(2) { 0f }, v.getOrElse(3) { 0f }, v.getOrElse(4) { 0f }, v.getOrElse(5) { 0f }, v.getOrElse(6) { 0f })
    }
}

/**
 * The reference of the colour maths, in plain Kotlin: the shader does the same on the chip, and the test on the phone checks that the two agree. Every number is a colour from 0 to 1 (not linear:
 * the way a picture is stored).
 */
object ToneMath {
    private fun smoothstep(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
    private fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

    /** [rgb] after [t]; [blur] is the same place of a much blurred copy of the picture (what the ambience compares to). */
    fun apply(rgb: FloatArray, blur: FloatArray, t: Tune): FloatArray {
        var r = rgb[0]; var g = rgb[1]; var b = rgb[2]
        val w = t.warmth.coerceIn(-1f, 1f)
        r += w * 0.10f; g += w * 0.02f; b -= w * 0.10f
        val l = luma(r, g, b)
        val sh = t.shadows.coerceIn(-1f, 1f); val hi = t.highlights.coerceIn(-1f, 1f); val am = t.ambience.coerceIn(-1f, 1f)
        val addShadow = sh * 0.25f * (1f - smoothstep(0.15f, 0.6f, l))
        val addLight = hi * 0.20f * smoothstep(0.5f, 1f, l)
        r += addShadow + addLight; g += addShadow + addLight; b += addShadow + addLight
        r += am * 1.2f * (rgb[0] - blur[0]); g += am * 1.2f * (rgb[1] - blur[1]); b += am * 1.2f * (rgb[2] - blur[2])
        val br = t.brightness.coerceIn(-1f, 1f) * 0.25f
        r += br; g += br; b += br
        val c = 1f + t.contrast.coerceIn(-1f, 1f)
        r = (r - 0.5f) * c + 0.5f; g = (g - 0.5f) * c + 0.5f; b = (b - 0.5f) * c + 0.5f
        val gray = luma(r, g, b)
        val s = 1f + t.saturation.coerceIn(-1f, 1f) + am * 0.25f
        r = gray + (r - gray) * s; g = gray + (g - gray) * s; b = gray + (b - gray) * s
        return floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }
}

/** Where the picture is turned, flipped, straightened and cut: the numbers a "crop" step keeps. */
data class Geometry(
    /** Quarter turns clockwise, 0 to 3. */
    val turns: Int = 0,
    val flip: Boolean = false,
    /** A small turn, -45 to 45 degrees clockwise, to straighten a horizon. */
    val angle: Float = 0f,
    val shape: CropShape = CropShape.Original,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    val neutral get() = this == Geometry()
    fun toValues() = floatArrayOf(turns.toFloat(), if (flip) 1f else 0f, angle, shape.ordinal.toFloat(), zoom, panX, panY)

    /** The part that stays, in fractions of the turned and straightened picture [srcW] by [srcH] was made into. */
    fun crop(srcW: Int, srcH: Int): Crop {
        val (tw, th) = turnedSize(srcW, srcH)
        return CropMath.rect(tw, th, shape, zoom, panX, panY)
    }

    /** The size of the picture after the turns (the sides swap on an odd number). */
    fun turnedSize(srcW: Int, srcH: Int): Pair<Int, Int> = if (turns % 2 == 0) srcW to srcH else srcH to srcW

    /** The size of the finished picture. */
    fun outSize(srcW: Int, srcH: Int): Pair<Int, Int> {
        val (tw, th) = turnedSize(srcW, srcH)
        val c = crop(srcW, srcH)
        return max(1, (c.width * tw).roundToInt()) to max(1, (c.height * th).roundToInt())
    }

    companion object {
        fun of(v: FloatArray) = Geometry(
            (v.getOrElse(0) { 0f }.roundToInt() % 4 + 4) % 4, v.getOrElse(1) { 0f } > 0.5f, v.getOrElse(2) { 0f }.coerceIn(-45f, 45f),
            CropShape.entries.getOrElse(v.getOrElse(3) { 0f }.roundToInt()) { CropShape.Original }, v.getOrElse(4) { 1f }.coerceIn(1f, 4f), v.getOrElse(5) { 0f }.coerceIn(-1f, 1f), v.getOrElse(6) { 0f }.coerceIn(-1f, 1f),
        )
    }
}

/** 3 by 3 matrices of the plane, row by row, to join the moves of the picture into one. */
object Mat3 {
    val I = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
    fun mul(a: DoubleArray, b: DoubleArray) = DoubleArray(9) { i -> val r = i / 3; val c = i % 3; a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c] }
    fun scale(x: Double, y: Double) = doubleArrayOf(x, 0.0, 0.0, 0.0, y, 0.0, 0.0, 0.0, 1.0)
    fun move(x: Double, y: Double) = doubleArrayOf(1.0, 0.0, x, 0.0, 1.0, y, 0.0, 0.0, 1.0)
    fun turn(a: Double) = doubleArrayOf(cos(a), -sin(a), 0.0, sin(a), cos(a), 0.0, 0.0, 0.0, 1.0)
    /** The matrix that undoes [m]; null when [m] cannot be undone. */
    fun inverse(m: DoubleArray): DoubleArray? {
        val det = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6])
        if (abs(det) < 1e-12) return null
        return doubleArrayOf(
            (m[4] * m[8] - m[5] * m[7]) / det, (m[2] * m[7] - m[1] * m[8]) / det, (m[1] * m[5] - m[2] * m[4]) / det,
            (m[5] * m[6] - m[3] * m[8]) / det, (m[0] * m[8] - m[2] * m[6]) / det, (m[2] * m[3] - m[0] * m[5]) / det,
            (m[3] * m[7] - m[4] * m[6]) / det, (m[1] * m[6] - m[0] * m[7]) / det, (m[0] * m[4] - m[1] * m[3]) / det,
        )
    }

    fun apply(m: DoubleArray, x: Double, y: Double) = doubleArrayOf(m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5])

    /** [m] as the 9 floats OpenGL wants (column by column). */
    fun glOrder(m: DoubleArray) = floatArrayOf(m[0].toFloat(), m[3].toFloat(), m[6].toFloat(), m[1].toFloat(), m[4].toFloat(), m[7].toFloat(), m[2].toFloat(), m[5].toFloat(), m[8].toFloat())
}

object GeometryMath {
    /** How much a picture [w] by [h] is brought closer, about its middle, so that turned by [degrees] it still fills its own frame. */
    fun straightenScale(w: Int, h: Int, degrees: Float): Float {
        val a = Math.toRadians(abs(degrees).toDouble())
        val long = max(w, h).toDouble()
        val short = min(w, h).toDouble().coerceAtLeast(1.0)
        return (cos(a) + long / short * sin(a)).toFloat()
    }

    /**
     * The matrix that takes a point of the finished picture (each side 0 to 1, the top left at 0, 0) to the point of the source it comes from: first into the cut, then back through the
     * straightening, then back through the flip and the turns.
     */
    fun toSource(g: Geometry, srcW: Int, srcH: Int): DoubleArray {
        val (tw, th) = g.turnedSize(srcW, srcH)
        val c = g.crop(srcW, srcH)
        // The finished picture into the straightened frame.
        val intoFrame = doubleArrayOf(c.width.toDouble(), 0.0, c.left.toDouble(), 0.0, c.height.toDouble(), c.top.toDouble(), 0.0, 0.0, 1.0)
        // The straightened frame back into the turned picture: in pixels, about the middle, undo the scale and the turn.
        val k = straightenScale(tw, th, g.angle).toDouble()
        val a = Math.toRadians(g.angle.toDouble())
        val pixels = Mat3.mul(Mat3.scale(tw.toDouble(), th.toDouble()), Mat3.I)
        val aroundMiddle = Mat3.mul(Mat3.move(tw / 2.0, th / 2.0), Mat3.mul(Mat3.turn(-a), Mat3.mul(Mat3.scale(1 / k, 1 / k), Mat3.move(-tw / 2.0, -th / 2.0))))
        val intoTurned = Mat3.mul(Mat3.scale(1.0 / tw, 1.0 / th), Mat3.mul(aroundMiddle, pixels))
        // The turned picture back into the source: undo the flip, then the turns.
        var back = Mat3.I
        if (g.flip) back = Mat3.mul(doubleArrayOf(-1.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0), back)
        back = Mat3.mul(unturn(g.turns), back)
        return Mat3.mul(back, Mat3.mul(intoTurned, intoFrame))
    }

    /** From a point of a picture turned clockwise [turns] quarter turns to the point of the picture before it. */
    private fun unturn(turns: Int): DoubleArray = when (turns) {
        1 -> doubleArrayOf(0.0, 1.0, 0.0, -1.0, 0.0, 1.0, 0.0, 0.0, 1.0)   // (u', v') -> (v', 1 - u')
        2 -> doubleArrayOf(-1.0, 0.0, 1.0, 0.0, -1.0, 1.0, 0.0, 0.0, 1.0)  // (1 - u', 1 - v')
        3 -> doubleArrayOf(0.0, -1.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)   // (1 - v', u')
        else -> Mat3.I
    }
}
