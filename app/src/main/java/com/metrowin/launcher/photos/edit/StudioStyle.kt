package com.metrowin.launcher.photos.edit

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/*
 * Step C of the studio: black and white, grain, the lens blur and the ready-made looks. As for step B, each shader has its reference here and the test on the phone checks that they agree.
 */

private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
private fun FloatArray.at(i: Int, or: Float = 0f) = getOrElse(i) { or }

/** Black and white as through a coloured filter: [filter] is 0 plain, 1 red, 2 yellow, 3 green, 4 blue (a colour of the filter comes out lighter); [amount] 0 is the colour picture, 1 grey. */
data class BlackWhite(val filter: Int = 0, val amount: Float = 0f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(filter.toFloat(), amount)

    companion object { fun of(v: FloatArray) = BlackWhite(Math.round(v.at(0)).coerceIn(0, BlackWhiteMath.FILTERS - 1), v.at(1).coerceIn(0f, 1f)) }
}

object BlackWhiteMath {
    const val FILTERS = 5
    private val WEIGHTS = arrayOf(floatArrayOf(0.2126f, 0.7152f, 0.0722f), floatArrayOf(0.6f, 0.3f, 0.1f), floatArrayOf(0.5f, 0.45f, 0.05f), floatArrayOf(0.15f, 0.75f, 0.1f), floatArrayOf(0.1f, 0.2f, 0.7f))

    /** How much of red, green and blue make the grey; they add up to 1, so a grey stays as it is. */
    fun weights(filter: Int) = WEIGHTS[filter.coerceIn(0, FILTERS - 1)]

    fun apply(rgb: FloatArray, b: BlackWhite): FloatArray {
        val w = weights(b.filter)
        val g = w[0] * rgb[0] + w[1] * rgb[1] + w[2] * rgb[2]
        return FloatArray(3) { (rgb[it] + (g - rgb[it]) * b.amount).coerceIn(0f, 1f) }
    }
}

/** Grain: [amount] is how strong, [size] how coarse (0 fine, 1 coarse), both 0 to 1. */
data class Grain(val amount: Float = 0f, val size: Float = 0.5f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(amount, size)

    companion object { fun of(v: FloatArray) = Grain(v.at(0).coerceIn(0f, 1f), v.at(1, 0.5f).coerceIn(0f, 1f)) }
}

object GrainMath {
    /** How many grains fit across the longest side: the same for a small copy and for the whole photo, so they look alike. */
    fun cells(g: Grain) = 300f + (1f - g.size) * 900f

    /** A number from -1 to 1 that belongs to the cell ([x], [y]) and is always the same for it; whole numbers only, so the chip and this code agree to the bit. */
    fun noise(x: Int, y: Int): Float = (pcg(x + pcg(y)) and 0xFFFF) / 32767.5f - 1f

    private fun pcg(v: Int): Int {
        val s = v * 747796405 + -1403630843   // 2891336453 as a 32-bit number
        val w = ((s ushr ((s ushr 28) + 4)) xor s) * 277803737
        return (w ushr 22) xor w
    }

    /** [rgb] at ([u], [v]) of the picture (each 0 to 1) for a picture [w] by [h]: the grain is a little stronger in the middle tones than in the darks and brights. */
    fun apply(rgb: FloatArray, u: Float, v: Float, w: Int, h: Int, g: Grain): FloatArray {
        val cx = cells(g); val cy = cx * h / w
        val n = noise(floor(u * cx).toInt(), floor(v * cy).toInt())
        val k = g.amount * 0.3f * n * (0.4f + 0.6f * (1f - abs(2f * luma(rgb) - 1f)))
        return FloatArray(3) { (rgb[it] + k).coerceIn(0f, 1f) }
    }
}

/**
 * Lens blur: what is outside a place stays sharp and the rest is blurred, as with a lens that is wide open. [linear] false is a round place, true a band (as with a tilt-shift lens) at
 * [angle] (-1 to 1, a quarter turn each way from level); [amount] is the blur, [size] the part that stays sharp, [feather] how softly it goes into the blur; ([x], [y]) is the middle of it.
 */
data class LensBlur(val linear: Boolean = false, val amount: Float = 0f, val size: Float = 0.4f, val feather: Float = 0.5f, val x: Float = 0.5f, val y: Float = 0.5f, val angle: Float = 0f) {
    val neutral get() = amount == 0f
    fun toValues() = floatArrayOf(if (linear) 1f else 0f, amount, size, feather, x, y, angle)

    companion object {
        fun of(v: FloatArray) = LensBlur(v.at(0) > 0.5f, v.at(1).coerceIn(0f, 1f), v.at(2, 0.4f).coerceIn(0f, 1f), v.at(3, 0.5f).coerceIn(0f, 1f), v.at(4, 0.5f).coerceIn(0f, 1f), v.at(5, 0.5f).coerceIn(0f, 1f), v.at(6).coerceIn(-1f, 1f))
    }
}

object LensMath {
    /** The blur reaches this fraction of the longest side at an amount of 1. */
    const val RADIUS = 0.04f

    /** How much of the blurred picture shows at ([u], [v]) (0 sharp, 1 blurred) for a picture [w] by [h]. */
    fun mask(u: Float, v: Float, w: Int, h: Int, l: LensBlur): Float {
        val side = max(w, h).toFloat()
        val px = (u - l.x) * w / side; val py = (v - l.y) * h / side
        val d = if (l.linear) { val a = l.angle * Math.PI.toFloat() / 2f; abs(px * sin(a) + py * cos(a)) } else Math.sqrt((px * px + py * py).toDouble()).toFloat()
        val r0 = 0.05f + l.size * 0.6f
        return smooth(r0, r0 + 0.02f + l.feather * 0.5f, d)
    }

    fun apply(sharp: FloatArray, blurred: FloatArray, u: Float, v: Float, w: Int, h: Int, l: LensBlur): FloatArray {
        val m = mask(u, v, w, h, l)
        return FloatArray(3) { sharp[it] + (blurred[it] - sharp[it]) * m }
    }
}

/** A ready-made look: a name (a text of the app) and the steps it puts in the stack, in the order they run. */
class Look(val name: Int, val steps: List<Step>)

object Looks {
    /** The tools a look takes over; the others (the cut, the lens blur) stay as they are. */
    private val OWN = setOf(Tool.Tune, Tool.Curves, Tool.WhiteBalance, Tool.Hsl, Tool.Details, Tool.Tonality, Tool.Vignette, Tool.BlackWhite, Tool.Grain)

    private fun tune(brightness: Float = 0f, contrast: Float = 0f, saturation: Float = 0f, ambience: Float = 0f, highlights: Float = 0f, shadows: Float = 0f, warmth: Float = 0f) =
        Step(Tool.Tune, Tune(brightness, contrast, saturation, ambience, highlights, shadows, warmth).toValues())

    private fun curve(master: FloatArray) = Step(Tool.Curves, CurveMath.identity().also { master.copyInto(it) })
    private fun wb(t: Float, n: Float = 0f) = Step(Tool.WhiteBalance, WhiteBalance(t, n).toValues())
    private fun vignette(a: Float) = Step(Tool.Vignette, Vignette(a).toValues())
    private fun grain(a: Float, size: Float = 0.5f) = Step(Tool.Grain, Grain(a, size).toValues())
    private fun mono(filter: Int) = Step(Tool.BlackWhite, BlackWhite(filter, 1f).toValues())
    private fun details(structure: Float, sharpen: Float = 0f) = Step(Tool.Details, Details(structure, sharpen).toValues())
    private fun tonality(low: Float, mid: Float, high: Float) = Step(Tool.Tonality, Tonality(low, mid, high).toValues())
    private fun hsl(vararg change: Triple<Int, Int, Float>) = Step(Tool.Hsl, FloatArray(HslMath.COLORS * 3).also { v -> change.forEach { (color, what, x) -> v[color * 3 + what] = x } })

    /** A curve of all colours that lifts the blacks and lowers the whites (a faded print). */
    private val FADED = floatArrayOf(0.08f, 0.28f, 0.5f, 0.72f, 0.94f)
    private val SOFT_S = floatArrayOf(0f, 0.2f, 0.5f, 0.8f, 1f)

    /** The first is no look at all (it takes the others out). */
    val all: List<Look> = listOf(
        Look(com.metrowin.launcher.R.string.ps_look_none, emptyList()),
        Look(com.metrowin.launcher.R.string.ps_look_vivid, listOf(tune(contrast = 0.15f, saturation = 0.35f, ambience = 0.2f))),
        Look(com.metrowin.launcher.R.string.ps_look_warm, listOf(wb(0.35f, 0.05f), tune(contrast = 0.05f, saturation = 0.1f))),
        Look(com.metrowin.launcher.R.string.ps_look_cool, listOf(wb(-0.35f), tune(contrast = 0.05f))),
        Look(com.metrowin.launcher.R.string.ps_look_fade, listOf(curve(FADED), tune(saturation = -0.25f))),
        Look(com.metrowin.launcher.R.string.ps_look_drama, listOf(tune(contrast = 0.3f, saturation = -0.1f, ambience = 0.5f), tonality(0.3f, 0.4f, 0.3f), details(0.5f), vignette(-0.4f))),
        Look(com.metrowin.launcher.R.string.ps_look_vintage, listOf(curve(FADED), wb(0.3f, 0.1f), tune(saturation = -0.3f), vignette(-0.3f), grain(0.3f))),
        Look(com.metrowin.launcher.R.string.ps_look_noir, listOf(tune(contrast = 0.4f), mono(1), vignette(-0.5f), grain(0.3f))),
        Look(com.metrowin.launcher.R.string.ps_look_mono, listOf(tune(contrast = 0.15f), mono(0))),
        Look(com.metrowin.launcher.R.string.ps_look_film, listOf(curve(SOFT_S), wb(0.1f), hsl(Triple(3, 1, -0.2f), Triple(0, 1, 0.1f)), grain(0.4f, 0.6f))),
        Look(com.metrowin.launcher.R.string.ps_look_matte, listOf(curve(FADED), tune(contrast = -0.1f, saturation = -0.15f))),
        Look(com.metrowin.launcher.R.string.ps_look_pop, listOf(tune(contrast = 0.25f, saturation = 0.3f), details(0.3f, 0.4f))),
        Look(com.metrowin.launcher.R.string.ps_look_dream, listOf(tune(brightness = 0.1f, contrast = -0.1f, saturation = 0.1f, ambience = -0.3f), vignette(0.3f))),
    )

    /** [stack] with what the looks own taken out and [look] put in; the cut and the lens blur stay. */
    fun apply(stack: PhotoStack, look: Look): PhotoStack = PhotoStack(stack.steps.filter { it.tool !in OWN } + look.steps)

    /** The index of the look that is in [stack] exactly (what its steps own is just what the look says), or -1. */
    fun current(stack: PhotoStack): Int {
        val own = stack.steps.filter { it.tool in OWN }
        return all.indexOfFirst { it.steps == own }
    }
}
