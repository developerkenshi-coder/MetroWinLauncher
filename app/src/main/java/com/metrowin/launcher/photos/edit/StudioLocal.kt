package com.metrowin.launcher.photos.edit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Step D of the studio: changes that reach only a part of the picture. "Selective" has control points, "brush" a painted area, "healing" fills a small spot from what is around it.
 * Places are fractions of the picture (0 to 1 from the top left); sizes are fractions of its longest side, so a small copy and the whole photo agree.
 */

private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun FloatArray.at(i: Int, or: Float = 0f) = getOrElse(i) { or }

/** One control point: where it is, how far it reaches ([radius]) and what it does there, each change -1 to 1. */
data class SelPoint(val x: Float, val y: Float, val radius: Float = 0.15f, val brightness: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f, val structure: Float = 0f) {
    val still get() = brightness == 0f && contrast == 0f && saturation == 0f && structure == 0f
}

/** The control points of the "selective" tool, at most [MAX]; kept as 7 numbers for each. */
class Selective(val points: List<SelPoint> = emptyList()) {
    val neutral get() = points.isEmpty()
    fun toValues() = FloatArray(points.size * PER) { i -> val p = points[i / PER]; floatArrayOf(p.x, p.y, p.radius, p.brightness, p.contrast, p.saturation, p.structure)[i % PER] }

    companion object {
        const val MAX = 8
        const val PER = 7
        fun of(v: FloatArray) = Selective((0 until min(v.size / PER, MAX)).map { i ->
            val o = i * PER
            SelPoint(v[o].coerceIn(0f, 1f), v[o + 1].coerceIn(0f, 1f), v[o + 2].coerceIn(0.02f, 0.6f), v[o + 3].coerceIn(-1f, 1f), v[o + 4].coerceIn(-1f, 1f), v[o + 5].coerceIn(-1f, 1f), v[o + 6].coerceIn(-1f, 1f))
        })
    }
}

object SelectiveMath {
    /** Radius of the blur that "structure" is measured against, as a fraction of the longest side. */
    const val STRUCTURE_RADIUS = 1f / 100f

    /** How much of its change a point gives at ([u], [v]) of a picture [w] by [h]: 1 at the point, 0 at its radius. */
    fun weight(p: SelPoint, u: Float, v: Float, w: Int, h: Int): Float {
        val side = max(w, h).toFloat()
        val dx = (u - p.x) * w / side; val dy = (v - p.y) * h / side
        return 1f - smooth(0f, p.radius, sqrt(dx * dx + dy * dy))
    }

    /** [rgb] with every point run over it, one after the other; [mid] is the same place of a wide blur of the picture (for "structure"). */
    fun apply(rgb: FloatArray, mid: FloatArray, u: Float, v: Float, w: Int, h: Int, s: Selective): FloatArray {
        var c = rgb
        for (p in s.points) {
            val k = weight(p, u, v, w, h)
            if (k <= 0f || p.still) continue
            val t = FloatArray(3) { c[it] + 1.5f * p.structure * (c[it] - mid[it]) + 0.25f * p.brightness }
            for (i in 0..2) t[i] = (t[i] - 0.5f) * (1f + p.contrast) + 0.5f
            val g = 0.2126f * t[0] + 0.7152f * t[1] + 0.0722f * t[2]
            for (i in 0..2) t[i] = (g + (t[i] - g) * (1f + p.saturation)).coerceIn(0f, 1f)
            c = FloatArray(3) { c[it] + (t[it] - c[it]) * k }
        }
        return c
    }
}

/** One stroke of the brush: [erase] takes paint away, [radius] is half its width, [points] are x and y one after the other. */
class Stroke(val erase: Boolean, val radius: Float, val points: FloatArray) {
    override fun equals(other: Any?) = other is Stroke && other.erase == erase && other.radius == radius && other.points.contentEquals(points)
    override fun hashCode() = (if (erase) 1 else 0) + radius.hashCode() * 31 + points.contentHashCode()
}

/** The brush: what it does where it has painted ([exposure], [warmth], [saturation] and [contrast], each -1 to 1) and the strokes that painted. */
data class Brush(val exposure: Float = 0f, val warmth: Float = 0f, val saturation: Float = 0f, val contrast: Float = 0f, val strokes: List<Stroke> = emptyList()) {
    val neutral get() = this == Brush()
    val still get() = exposure == 0f && warmth == 0f && saturation == 0f && contrast == 0f

    fun toValues(): FloatArray {
        val out = ArrayList<Float>()
        out += listOf(exposure, warmth, saturation, contrast)
        for (s in strokes) { out += if (s.erase) 1f else 0f; out += s.radius; out += (s.points.size / 2).toFloat(); s.points.forEach { out += it } }
        return out.toFloatArray()
    }

    fun withStroke(s: Stroke) = copy(strokes = (strokes + s).takeLast(MAX_STROKES))

    /** The last stroke with one more point, unless the point is hardly further than a fraction of the radius from the last one. */
    fun grown(x: Float, y: Float): Brush {
        val last = strokes.lastOrNull() ?: return this
        val n = last.points.size
        if (n >= 2 && abs(last.points[n - 2] - x) + abs(last.points[n - 1] - y) < last.radius / 4f) return this
        return copy(strokes = strokes.dropLast(1) + Stroke(last.erase, last.radius, last.points + floatArrayOf(x, y)))
    }

    companion object {
        const val MAX_STROKES = 200

        fun of(v: FloatArray): Brush {
            val strokes = ArrayList<Stroke>()
            var i = 4
            while (i + 3 <= v.size) {
                val n = v[i + 2].roundToInt()
                if (n < 1 || i + 3 + n * 2 > v.size) break
                strokes += Stroke(v[i] > 0.5f, v[i + 1].coerceIn(0.005f, 0.3f), FloatArray(n * 2) { v[i + 3 + it].coerceIn(0f, 1f) })
                i += 3 + n * 2
            }
            return Brush(v.at(0).coerceIn(-1f, 1f), v.at(1).coerceIn(-1f, 1f), v.at(2).coerceIn(-1f, 1f), v.at(3).coerceIn(-1f, 1f), strokes.takeLast(MAX_STROKES))
        }
    }
}

object BrushMath {
    /** The longest side of the picture of the painted area; the picture is soft, so it is enlarged for any size. */
    const val MASK_SIDE = 1024

    /** [rgb] changed by [b] as much as [m] says (0 not painted, 1 painted). */
    fun apply(rgb: FloatArray, m: Float, b: Brush): FloatArray {
        val t = FloatArray(3) { rgb[it] + b.exposure * 0.35f }
        t[0] += b.warmth * 0.1f; t[2] -= b.warmth * 0.1f
        for (i in 0..2) t[i] = (t[i] - 0.5f) * (1f + b.contrast) + 0.5f
        val g = 0.2126f * t[0] + 0.7152f * t[1] + 0.0722f * t[2]
        return FloatArray(3) { val s = (g + (t[it] - g) * (1f + b.saturation)).coerceIn(0f, 1f); rgb[it] + (s - rgb[it]) * m }
    }
}

/** A spot to heal: where it is and how big (a fraction of the longest side), in the picture as it was before any cut. */
data class HealSpot(val x: Float, val y: Float, val r: Float)

/** The spots to heal, at most [MAX]; three numbers for each. */
class Heal(val spots: List<HealSpot> = emptyList()) {
    val neutral get() = spots.isEmpty()
    fun toValues() = FloatArray(spots.size * 3) { i -> val s = spots[i / 3]; floatArrayOf(s.x, s.y, s.r)[i % 3] }

    companion object {
        const val MAX = 32
        fun of(v: FloatArray) = Heal((0 until min(v.size / 3, MAX)).map { HealSpot(v[it * 3].coerceIn(0f, 1f), v[it * 3 + 1].coerceIn(0f, 1f), v[it * 3 + 2].coerceIn(0.003f, 0.2f)) })
    }
}

/**
 * Healing: a spot is filled with a piece of the picture next to it. Among some places around the spot, the one whose surroundings look most like the spot's own is taken; its colour is
 * brought to that of the spot's surroundings, and it is laid over the spot with soft edges. Good for small things (a blemish, a thread, dust), not for large ones.
 */
object HealMath {
    private const val RING = 24
    private val DISTANCES = floatArrayOf(2.8f, 3.5f, 4.5f)
    private const val DIRECTIONS = 16

    /** Heals [spots] in [px] (ARGB, [w] by [h]) in place. */
    fun heal(px: IntArray, w: Int, h: Int, spots: List<HealSpot>) {
        for (s in spots) healOne(px, w, h, s.x * w, s.y * h, max(2f, s.r * max(w, h)))
    }

    private fun ch(c: Int, k: Int) = (c ushr (16 - 8 * k)) and 0xFF

    private fun healOne(px: IntArray, w: Int, h: Int, cx: Float, cy: Float, r: Float) {
        // The surroundings of the spot: points on two rings around it, inside the picture.
        val ringX = ArrayList<Int>(); val ringY = ArrayList<Int>()
        for (rr in floatArrayOf(1.45f, 1.65f)) for (i in 0 until RING) {
            val a = 2.0 * PI * i / RING
            val x = (cx + rr * r * cos(a)).roundToInt(); val y = (cy + rr * r * sin(a)).roundToInt()
            if (x in 0 until w && y in 0 until h) { ringX += x; ringY += y }
        }
        if (ringX.size < RING) return
        var best = Long.MAX_VALUE; var bdx = 0; var bdy = 0
        for (d in DISTANCES) for (k in 0 until DIRECTIONS) {
            val a = 2.0 * PI * k / DIRECTIONS
            val dx = (d * r * cos(a)).roundToInt(); val dy = (d * r * sin(a)).roundToInt()
            // The whole piece, with its surroundings, must lie inside the picture.
            val reach = (1.8f * r).toInt() + 1
            val sx = cx.roundToInt() + dx; val sy = cy.roundToInt() + dy
            if (sx - reach < 0 || sy - reach < 0 || sx + reach >= w || sy + reach >= h) continue
            var cost = 0L
            for (i in ringX.indices) {
                val t = px[ringY[i] * w + ringX[i]]; val s = px[(ringY[i] + dy) * w + ringX[i] + dx]
                for (c in 0..2) { val e = ch(t, c) - ch(s, c); cost += e * e }
            }
            if (cost < best) { best = cost; bdx = dx; bdy = dy }
        }
        if (best == Long.MAX_VALUE) return
        val delta = FloatArray(3)
        for (i in ringX.indices) {
            val t = px[ringY[i] * w + ringX[i]]; val s = px[(ringY[i] + bdy) * w + ringX[i] + bdx]
            for (c in 0..2) delta[c] += (ch(t, c) - ch(s, c)).toFloat() / ringX.size
        }
        val reach = ceil(1.3f * r).toInt()
        for (y in floor(cy).toInt() - reach..floor(cy).toInt() + reach) for (x in floor(cx).toInt() - reach..floor(cx).toInt() + reach) {
            if (x !in 0 until w || y !in 0 until h) continue
            val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
            if (d > 1.3f * r) continue
            val a = 1f - smooth(r, 1.3f * r, d)
            val s = px[(y + bdy) * w + x + bdx]; val t = px[y * w + x]
            var out = 0xFF shl 24
            for (c in 0..2) {
                val fill = (ch(s, c) + delta[c]).coerceIn(0f, 255f)
                out = out or (Math.round(ch(t, c) + (fill - ch(t, c)) * a).coerceIn(0, 255) shl (16 - 8 * c))
            }
            px[y * w + x] = out
        }
    }
}
