package com.metrowin.launcher.photos.edit

import com.metrowin.launcher.data.Diagnostics
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.round

internal const val HEAD = "#version 300 es\nprecision highp float;\nin vec2 uv;\nin vec2 guv;\nout vec4 o;\n"

private val COPY = HEAD + "uniform sampler2D src;\nvoid main() { o = vec4(texture(src, uv).rgb, 1.0); }\n"

/** Half the size: the mean of 4 bilinear samples, each already the mean of 4 texels. */
private val DOWN = HEAD + """
uniform sampler2D src;
uniform vec2 texel;
void main() {
  vec3 c = texture(src, uv + vec2(-0.5, -0.5) * texel).rgb + texture(src, uv + vec2(0.5, -0.5) * texel).rgb
         + texture(src, uv + vec2(-0.5, 0.5) * texel).rgb + texture(src, uv + vec2(0.5, 0.5) * texel).rgb;
  o = vec4(c * 0.25, 1.0);
}
"""

/** The picture as light (not as it is stored), and back: a blur or a mix of light is right only in this form. */
private val SRGB_FUNCTIONS = """
vec3 toLight(vec3 c) { return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c)); }
vec3 toStored(vec3 c) { return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
"""
private val TO_LIGHT = HEAD + SRGB_FUNCTIONS + "uniform sampler2D src;\nvoid main() { o = vec4(toLight(clamp(texture(src, uv).rgb, 0.0, 1.0)), 1.0); }\n"
private val TO_STORED = HEAD + SRGB_FUNCTIONS + "uniform sampler2D src;\nvoid main() { o = vec4(toStored(clamp(texture(src, uv).rgb, 0.0, 1.0)), 1.0); }\n"

/**
 * The last copy, to the 8 bits of the saved picture: a little noise (two random numbers added, so it is a triangle of one step either way) before the rounding, so that a slow gradient does not show
 * bands; a value that is already (nearly) one of the 256 steps gets none, so flat areas and pure black and white stay as they are. It is made of the place of the pixel only, so the same picture always gets the same noise.
 */
private val COPY_DITHER = HEAD + """
uniform sampler2D src;
uniform ivec2 origin;
uint pcg(uint v) {
  uint s = v * 747796405u + 2891336453u;
  uint w = ((s >> ((s >> 28u) + 4u)) ^ s) * 277803737u;
  return (w >> 22u) ^ w;
}
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy) + origin;
  uint h = pcg(uint(p.x) + pcg(uint(p.y)));
  float n = float(h & 0xFFFFu) / 65535.0 + float(h >> 16u) / 65535.0 - 1.0;
  vec3 v = texture(src, uv).rgb * 255.0;
  vec3 w = smoothstep(0.1, 0.3, abs(v - floor(v + 0.5)));   // a value that is already a step is left alone
  o = vec4(clamp((v + n * w) / 255.0, 0.0, 1.0), 1.0);
}
"""

private val BLUR = HEAD + """
uniform sampler2D src;
uniform vec2 delta;
void main() {
  vec3 c = texture(src, uv).rgb * 0.2270270270;
  c += (texture(src, uv + delta).rgb + texture(src, uv - delta).rgb) * 0.1945945946;
  c += (texture(src, uv + 2.0 * delta).rgb + texture(src, uv - 2.0 * delta).rgb) * 0.1216216216;
  c += (texture(src, uv + 3.0 * delta).rgb + texture(src, uv - 3.0 * delta).rgb) * 0.0540540541;
  c += (texture(src, uv + 4.0 * delta).rgb + texture(src, uv - 4.0 * delta).rgb) * 0.0162162162;
  o = vec4(c, 1.0);
}
"""

private val GEOMETRY = HEAD + """
uniform sampler2D src;
uniform mat3 toSource;
void main() { o = vec4(texture(src, (toSource * vec3(uv, 1.0)).xy).rgb, 1.0); }
"""

/** The same maths as [ToneMath], on the chip. */
private val TUNE = HEAD + """
uniform sampler2D src;
uniform sampler2D blurred;
uniform float brightness, contrast, saturation, ambience, highlights, shadows, warmth;
void main() {
  vec3 rgb0 = texture(src, uv).rgb;
  vec3 bl = texture(blurred, uv).rgb;
  vec3 rgb = rgb0;
  rgb.r += warmth * 0.10; rgb.g += warmth * 0.02; rgb.b -= warmth * 0.10;
  float l = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  rgb += shadows * 0.25 * (1.0 - smoothstep(0.15, 0.6, l));
  rgb += highlights * 0.20 * smoothstep(0.5, 1.0, l);
  rgb += ambience * 1.2 * (rgb0 - bl);
  rgb += brightness * 0.25;
  rgb = (rgb - 0.5) * (1.0 + contrast) + 0.5;
  float g = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  rgb = vec3(g) + (rgb - vec3(g)) * (1.0 + saturation + ambience * 0.25);
  o = vec4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""

/** How wide the "ambience" looks around a pixel, as a fraction of the longest side. */
internal const val AMBIENCE_RADIUS = 1f / 25f

/** How a blur of [radius] pixels is made: how many halvings, then how far apart (in texels of the halved picture) its taps are. */
private fun blurShape(radius: Float): Pair<Int, Float> {
    val levels = round(log2(max(radius, 1f) / 4f)).toInt().coerceIn(0, 6)
    return levels to (radius / (4f * (1 shl levels))).coerceIn(0.25f, 1.5f)
}

/** How many pixels round a point a blur of [radius] pixels reads (the halvings and the taps), so that a tile with that much round it blurs as the whole does. */
internal fun blurExtent(radius: Float): Int {
    val (levels, reach) = blurShape(radius)
    val unit = 1 shl levels
    return Math.ceil((4f * reach + 2f) * unit + 2.0).toInt()
}

/** The picture handed to [StudioGpu.run] is a tile of a bigger one, [fullW] by [fullH], whose top left corner is at ([x], [y]) of it: everything that depends on where a point is, or on how big the picture is, uses the whole. */
class TileView(val fullW: Int, val fullH: Int, val x: Int, val y: Int)

/** The passes of the studio, drawn on the chip: one picture goes in, a stack of steps is run over it, one picture comes out. */
class StudioGpu(private val env: GlEnv) {
    private var view: TileView? = null

    private fun copy(src: GlImage, dst: GlImage, dither: Boolean = false) {
        val p = if (dither) env.programOrNull("copyDither", COPY_DITHER) ?: env.program("copy", COPY) else env.program("copy", COPY)
        env.draw(p, dst) { env.bind(it, "src", 0, src.tex); if (dither) env.i2(it, "origin", view?.x ?: 0, view?.y ?: 0) }
    }

    /** A new picture the size of [from], made by the program of [fragment] reading [from] as `src`; [setup] gives it the rest. */
    private fun filter(from: GlImage, name: String, fragment: String, setup: (Int) -> Unit): GlImage {
        val out = env.image(from.width, from.height)
        env.draw(env.program(name, fragment), out) { p -> env.bind(p, "src", 0, from.tex); setup(p) }
        return out
    }

    /**
     * A blurred copy of [src], blurred as wide as [fraction] of its longest side (the same look at any size of the picture, so the small copy on the screen and the whole photo at saving agree):
     * some halvings, then a few taps wide. The caller frees it; [src] is not touched. With [light] the blur is done on light, not on the stored numbers (a bright point then spreads as it does in a
     * lens, and a dark edge is not eaten), and the result is given back in the stored form.
     */
    private fun blurred(src: GlImage, fraction: Float, light: Boolean = false): GlImage {
        if (light) {
            val lit = filter(src, "toLight", TO_LIGHT) {}
            val blur = blurred(lit, fraction)
            env.free(lit)
            val out = filter(blur, "toStored", TO_STORED) {}
            env.free(blur)
            return out
        }
        val radius = (view?.let { max(it.fullW, it.fullH) } ?: max(src.width, src.height)) * fraction
        val (levels, reach) = blurShape(radius)
        var cur = src
        var owned = false
        val down = env.program("down", DOWN)
        repeat(levels) {
            val next = env.image(maxOf(1, cur.width / 2), maxOf(1, cur.height / 2))
            env.draw(down, next) { p -> env.bind(p, "src", 0, cur.tex); env.f2(p, "texel", 1f / cur.width, 1f / cur.height) }
            if (owned) env.free(cur)
            cur = next; owned = true
        }
        val blur = env.program("blur", BLUR)
        val tmp = env.image(cur.width, cur.height)
        env.draw(blur, tmp) { p -> env.bind(p, "src", 0, cur.tex); env.f2(p, "delta", reach / cur.width, 0f) }
        val out = if (owned) cur else env.image(cur.width, cur.height)
        env.draw(blur, out) { p -> env.bind(p, "src", 0, tmp.tex); env.f2(p, "delta", 0f, reach / cur.height) }
        env.free(tmp)
        return out
    }

    /** Asks [run] to keep the picture as it is before step number [at] (after the last step when it is the number of steps): [image] is it, [owned] says whether the caller must free it (otherwise it is the source). */
    class Keep(val at: Int) { var image: GlImage? = null; var owned = false }

    /**
     * [source] with every step of [stack] from number [start] on run over it (the source is then the picture as it is before that step), as a picture that can be read; the caller frees it. [source]
     * is not touched. [second] is the picture of the double exposure, when there is one.
     */
    fun run(source: GlImage, stack: PhotoStack, second: Bitmap? = null, start: Int = 0, keep: Keep? = null, tile: TileView? = null): GlImage {
        view = tile
        if (tile != null) env.tile(source.width.toFloat() / tile.fullW, source.height.toFloat() / tile.fullH, tile.x.toFloat() / tile.fullW, tile.y.toFloat() / tile.fullH)
        try { return runSteps(source, stack, second, start, keep) } finally { view = null; env.tile() }
    }

    private fun runSteps(source: GlImage, stack: PhotoStack, second: Bitmap?, start: Int, keep: Keep?): GlImage {
        var cur = source
        fun gw() = view?.fullW ?: cur.width   // the size of the whole picture, which is the one of the tile when it is no tile
        fun gh() = view?.fullH ?: cur.height
        var owned = false
        var changed = start > 0   // whether the picture is no longer the source as it was loaded (a cached picture is not)
        fun next(out: GlImage) { if (owned) env.free(cur); cur = out; owned = true; changed = true }
        fun capture(i: Int) { if (keep != null && keep.at == i) { keep.image = cur; keep.owned = owned; owned = false } }
        for (i in start until stack.steps.size) { capture(i); val step = stack.steps[i]; when (step.tool) {
            Tool.Crop -> {
                val g = Geometry.of(step.values)
                if (g.neutral) continue
                val (w, h) = g.outSize(cur.width, cur.height)
                val out = env.image(w, h)
                val m = Mat3.glOrder(GeometryMath.toSource(g, cur.width, cur.height))
                val from = cur
                env.draw(env.program("geometry", GEOMETRY), out) { p -> env.bind(p, "src", 0, from.tex); env.m3(p, "toSource", m) }
                next(out)
            }
            Tool.Tune -> {
                val t = Tune.of(step.values)
                if (t.neutral) continue
                val bl = blurred(cur, AMBIENCE_RADIUS)
                val out = env.image(cur.width, cur.height)
                val from = cur
                env.draw(env.program("tune", TUNE), out) { p ->
                    env.bind(p, "src", 0, from.tex); env.bind(p, "blurred", 1, bl.tex)
                    env.f(p, "brightness", t.brightness); env.f(p, "contrast", t.contrast); env.f(p, "saturation", t.saturation); env.f(p, "ambience", t.ambience)
                    env.f(p, "highlights", t.highlights); env.f(p, "shadows", t.shadows); env.f(p, "warmth", t.warmth)
                }
                env.free(bl)
                next(out)
            }
            Tool.WhiteBalance -> {
                val w = WhiteBalance.of(step.values)
                if (w.neutral) continue
                val g = WhiteBalanceMath.gains(w)
                next(filter(cur, "white", WHITE) { p -> env.f3(p, "gains", g[0], g[1], g[2]) })
            }
            Tool.Curves -> {
                val v = CurveMath.fixed(step.values)
                if (CurveMath.neutral(v)) continue
                val lut = env.data(256, 1, CurveMath.bytes(CurveMath.tables(v)))
                next(filter(cur, "curves", CURVES) { p -> env.bind(p, "lut", 1, lut) })
                env.freeData(lut)
            }
            Tool.Hsl -> {
                val v = HslMath.fixed(step.values)
                if (HslMath.neutral(v)) continue
                next(filter(cur, "hsl", HSL) { p -> env.fa(p, "adj", v) })
            }
            Tool.Details -> {
                val d = Details.of(step.values)
                if (d.neutral) continue
                val mid = blurred(cur, DetailsMath.STRUCTURE_RADIUS)
                val fine = blurred(cur, DetailsMath.SHARPEN_RADIUS)
                next(filter(cur, "details", DETAILS) { p -> env.bind(p, "mid", 1, mid.tex); env.bind(p, "fine", 2, fine.tex); env.f(p, "structure", d.structure); env.f(p, "sharpen", d.sharpen) })
                env.free(mid); env.free(fine)
            }
            Tool.Tonality -> {
                val t = Tonality.of(step.values)
                if (t.neutral) continue
                val bl = blurred(cur, TonalityMath.RADIUS)
                next(filter(cur, "tonality", TONALITY) { p -> env.bind(p, "blurred", 1, bl.tex); env.f(p, "low", t.low); env.f(p, "mid", t.mid); env.f(p, "high", t.high) })
                env.free(bl)
            }
            Tool.Vignette -> {
                val v = Vignette.of(step.values)
                if (v.neutral) continue
                next(filter(cur, "vignette", VIGNETTE) { p -> env.f(p, "amount", v.amount); env.f(p, "size", v.size); env.f(p, "feather", v.feather) })
            }
            Tool.BlackWhite -> {
                val b = BlackWhite.of(step.values)
                if (b.neutral) continue
                val w = BlackWhiteMath.weights(b.filter)
                next(filter(cur, "mono", MONO) { p -> env.f3(p, "weights", w[0], w[1], w[2]); env.f(p, "amount", b.amount) })
            }
            Tool.Grain -> {
                val g = Grain.of(step.values)
                if (g.neutral) continue
                val cx = GrainMath.cells(g)
                val cy = cx * gh() / gw()
                next(filter(cur, "grain", GRAIN) { p -> env.f2(p, "cells", cx, cy); env.f(p, "amount", g.amount) })
            }
            Tool.Lens -> {
                val l = LensBlur.of(step.values)
                if (l.neutral) continue
                val bl = blurred(cur, LensMath.RADIUS * l.amount, light = true)
                val side = max(gw(), gh()).toFloat()
                next(filter(cur, "lens", LENS) { p ->
                    env.bind(p, "blurred", 1, bl.tex); env.f2(p, "aspect", gw() / side, gh() / side); env.f2(p, "middle", l.x, l.y)
                    env.f(p, "linear", if (l.linear) 1f else 0f); env.f(p, "size", l.size); env.f(p, "feather", l.feather); env.f(p, "angle", l.angle)
                })
                env.free(bl)
            }
            Tool.Heal -> continue   // done on the pixels before the chip gets them (see [Studio])
            Tool.Selective -> {
                val sel = Selective.of(step.values)
                if (sel.points.all { it.still }) continue
                val mid = if (sel.points.any { it.structure != 0f }) blurred(cur, SelectiveMath.STRUCTURE_RADIUS) else null
                val pa = FloatArray(Selective.MAX * 4); val pb = FloatArray(Selective.MAX * 4)
                sel.points.forEachIndexed { i, p ->
                    pa[i * 4] = p.x; pa[i * 4 + 1] = p.y; pa[i * 4 + 2] = p.radius
                    pb[i * 4] = p.brightness; pb[i * 4 + 1] = p.contrast; pb[i * 4 + 2] = p.saturation; pb[i * 4 + 3] = p.structure
                }
                val side = max(gw(), gh()).toFloat()
                val from = cur
                next(filter(cur, "selective", SELECTIVE) { p ->
                    env.bind(p, "mid", 1, (mid ?: from).tex); env.f2(p, "aspect", gw() / side, gh() / side); env.f(p, "count", sel.points.size.toFloat())
                    env.f4a(p, "pa", pa); env.f4a(p, "pb", pb)
                })
                mid?.let { env.free(it) }
            }
            Tool.Perspective -> {
                val pe = Perspective.of(step.values)
                if (pe.neutral) continue
                next(filter(cur, "perspective", PERSPECTIVE) { p -> env.f3(p, "pg", pe.horizontal * PerspectiveMath.STRENGTH, pe.vertical * PerspectiveMath.STRENGTH, PerspectiveMath.zoom(pe)) })
            }
            Tool.Frame -> {
                val f = PictureFrame.of(step.values)
                if (f.neutral) continue
                val side = max(gw(), gh()).toFloat()
                val from = cur
                next(filter(cur, "frame", FRAME) { p ->
                    env.f2(p, "aspect", gw() / side, gh() / side); env.f(p, "width", f.width); env.f(p, "corner", f.corner); env.f(p, "mirror", if (f.mirror) 1f else 0f)
                    env.f(p, "aa", 1f / side); env.f3(p, "colour", f.r, f.g, f.b)
                })
            }
            Tool.Text -> {
                val t = TextMark.of(step.values)
                if (t.neutral) continue
                val px = t.size * max(gw(), gh())
                val bitmap = TextRaster.render(t.text, px)
                val ov = env.upload(bitmap)
                val bw = bitmap.width.toFloat(); val bh = bitmap.height.toFloat()
                bitmap.recycle()
                val from = cur
                next(filter(cur, "text", TEXT) { p ->
                    env.bind(p, "ov", 1, ov.tex); env.f2(p, "centre", t.x, t.y); env.f2(p, "ext", bw / gw(), bh / gh())
                    env.f2(p, "soff", TextMath.SHADOW_SHIFT * px / bw, TextMath.SHADOW_SHIFT * px / bh); env.f3(p, "colour", t.r, t.g, t.b); env.f(p, "shadow", if (t.shadow) 1f else 0f)
                })
                env.free(ov)
            }
            Tool.Double -> {
                val e = DoubleExposure.of(step.values)
                if (e.neutral || second == null || e.amount == 0f) continue
                val other = env.upload(second)
                val fit = DoubleMath.fit(gw(), gh(), second.width, second.height)
                next(filter(cur, "double", DOUBLE) { p ->
                    env.bind(p, "other", 1, other.tex); env.f2(p, "fit", fit[0], fit[1]); env.f(p, "mode", e.mode.toFloat()); env.f(p, "amount", e.amount)
                })
                env.free(other)
            }
            Tool.Portrait -> {
                val po = Portrait.of(step.values)
                if (po.neutral) continue
                val bl = blurred(cur, PortraitMath.RADIUS, light = true)
                next(filter(cur, "portrait", PORTRAIT) { p -> env.bind(p, "blurred", 1, bl.tex); env.f(p, "amount", po.amount) })
                env.free(bl)
            }
            Tool.Gradient -> {
                val g = Gradient.of(step.values)
                if (g.neutral) continue
                val side = max(gw(), gh()).toFloat()
                val from = cur
                next(filter(cur, "gradient", GRADIENT) { p ->
                    env.f2(p, "aspect", gw() / side, gh() / side); env.f2(p, "middle", g.x, g.y)
                    env.f(p, "circle", if (g.round) 1f else 0f); env.f(p, "flip", if (g.flip) 1f else 0f); env.f(p, "angle", g.angle); env.f(p, "size", g.size); env.f(p, "feather", g.feather)
                    env.f(p, "exposure", g.exposure); env.f(p, "warmth", g.warmth); env.f(p, "saturation", g.saturation); env.f(p, "contrast", g.contrast)
                })
            }
            Tool.Denoise -> {
                val d = Denoise.of(step.values)
                if (d.neutral) continue
                val small = blurred(cur, DenoiseMath.SMALL)
                val wide = blurred(cur, DenoiseMath.WIDE)
                next(filter(cur, "denoise", DENOISE) { p -> env.bind(p, "small", 1, small.tex); env.bind(p, "wide", 2, wide.tex); env.f(p, "luma", d.luma); env.f(p, "colour", d.colour) })
                env.free(small); env.free(wide)
            }
            Tool.LensFix -> {
                val l = LensFix.of(step.values)
                if (l.neutral) continue
                val from = cur
                next(filter(cur, "lensfix", LENSFIX) { p -> env.f2(p, "dims", from.width.toFloat(), from.height.toFloat()); env.f(p, "distortion", l.distortion); env.f(p, "fringe", l.fringe); env.f(p, "zoom", LensFixMath.zoom(l)) })
            }
            Tool.Hdr -> {
                val h = Hdr.of(step.values)
                if (h.neutral) continue
                val base = blurred(cur, HdrMath.BASE)
                val fine = blurred(cur, HdrMath.FINE)
                next(filter(cur, "hdr", HDR) { p -> env.bind(p, "base", 1, base.tex); env.bind(p, "fine", 2, fine.tex); env.f(p, "amount", h.amount) })
                env.free(base); env.free(fine)
            }
            Tool.Brush -> {
                val b = Brush.of(step.values)
                if (b.still || b.strokes.isEmpty()) continue
                val bitmap = BrushRaster.render(b.strokes, gw(), gh())
                val mask = env.upload(bitmap)
                bitmap.recycle()
                next(filter(cur, "brush", BRUSH) { p ->
                    env.bind(p, "mask", 1, mask.tex); env.f(p, "exposure", b.exposure); env.f(p, "warmth", b.warmth); env.f(p, "saturation", b.saturation); env.f(p, "contrast", b.contrast)
                })
                env.free(mask)
            }
        } }
        capture(stack.steps.size)
        // The last picture goes into one of bytes, which is what can be read back.
        val bytes = env.image(cur.width, cur.height, eightBit = true)
        copy(cur, bytes, dither = changed)
        if (owned) env.free(cur)
        return bytes
    }
}

/**
 * The studio as the screens use it: one thread that owns the context of the chip, the picture that is being worked on kept there, and calls that run a stack over it. Nothing here may be called
 * from the main thread directly: the calls are suspending and move to that thread themselves. [chip] false makes it work on the processor only (what a phone with a bad chip gets).
 */
class Studio(chip: Boolean = true) : AutoCloseable {
    private companion object { const val CPU_SIDE = 3000 }   // the longest side a photo is saved at on the processor: more would take minutes

    private val executor = Executors.newSingleThreadExecutor { Thread(it, "photo-studio") }
    private val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    private var env: GlEnv? = null
    private var gpu: StudioGpu? = null
    private var source: GlImage? = null
    private var sourceBitmap: Bitmap? = null
    private var healed: GlImage? = null
    private var healedKey = 0

    /** The picture before step number [at] of [steps], kept so that the next picture to draw, which differs from it only from that step on, does not begin again from the start. */
    private class Cache(val image: GlImage, val owned: Boolean, val source: GlImage, val steps: List<Step>, val second: Int)
    private var cache: Cache? = null
    private var lastSteps: List<Step>? = null

    private fun dropCache(e: GlEnv) { cache?.let { if (it.owned) e.free(it.image) }; cache = null; lastSteps = null }

    /** Set when the chip has failed us (it has none, a try on it gave a wrong picture, or it failed twice in a row): everything then runs on the processor. */
    private var gpuOff = !chip
    private var failures = 0

    private fun open(): GlEnv? {
        env?.let { return it }
        if (gpuOff) return null
        val e = GlEnv.open()
        if (e == null) { gpuOff = true; return null }
        val g = StudioGpu(e)
        if (!healthy(e, g)) { runCatching { e.close() }; gpuOff = true; return null }
        env = e; gpu = g
        return e
    }

    /** Gives up the chip from here on; what was loaded is kept as a bitmap, so the processor can go on with it. */
    private fun giveUp(why: String) {
        Diagnostics.note("the chip is left out: $why")
        gpuOff = true; cpu = true
        runCatching { env?.let { dropCache(it) }; env?.close() }
        env = null; gpu = null; source = null; healed = null
    }

    /** A try of the chip on a small picture with a few tools, against the processor: false when it fails or the two pictures are far from each other (a driver that compiles a shader and draws nonsense). */
    private fun healthy(e: GlEnv, g: StudioGpu): Boolean = runCatching {
        val bmp = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
        for (y in 0 until 32) for (x in 0 until 48) bmp.setPixel(x, y, Color.rgb(x * 5, y * 8, (x + y) * 3))
        val stack = PhotoStack(listOf(Step(Tool.Tune, Tune(0.6f, 0.3f, 0.3f, 0.4f).toValues()), Step(Tool.Details, Details(0.5f, 0.3f).toValues()), Step(Tool.Vignette, Vignette(0.5f).toValues())))
        val img = e.upload(bmp)
        val out = g.run(img, stack)
        val got = e.read(out); e.free(out); e.free(img)
        val want = StudioCpu.run(bmp, stack, null)
        val a = IntArray(48 * 32); val b = IntArray(48 * 32)
        got.getPixels(a, 0, 48, 0, 0, 48, 32); want.getPixels(b, 0, 48, 0, 0, 48, 32)
        var sum = 0L
        for (i in a.indices) for (k in 0..2) sum += kotlin.math.abs(((a[i] shr (16 - 8 * k)) and 255) - ((b[i] shr (16 - 8 * k)) and 255))
        val mean = sum / (a.size * 3f)
        if (mean > 12f) Diagnostics.note("the chip and the processor disagree: mean difference $mean of 255")
        mean <= 12f
    }.onFailure { Diagnostics.warn("PhotoStudio the chip fails its try", it, withMessage = false) }.getOrDefault(false)

    /** Whether the studio runs on the processor because the phone has no OpenGL ES 3 (slower, the same pictures); known after [available]. */
    @Volatile var cpu = false
        private set

    /** Whether the phone can run the studio: always, as there is a way without the chip. */
    suspend fun available(): Boolean = withContext(dispatcher) { cpu = open() == null; true }

    /** The biggest picture, by one side, the studio can hold: what the chip can (and memory allows), or [CPU_SIDE] on the processor. */
    suspend fun maxSide(): Int = withContext(dispatcher) { open()?.maxTexture ?: CPU_SIDE }

    /** Puts [bitmap] in the chip as the picture to work on. */
    suspend fun load(bitmap: Bitmap): Boolean = withContext(dispatcher) {
        // The chip takes bytes of red, green, blue and alpha; a photo that was decoded another way (half floats, say) is turned into those first.
        val plain = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext false
        sourceBitmap = plain
        val e = open() ?: return@withContext true   // no chip: the processor works from the bitmap
        dropCache(e)
        source?.let { e.free(it) }
        healed?.let { e.free(it) }; healed = null
        source = runCatching { e.upload(plain) }.onFailure { giveUp("upload: ${it.message}") }.getOrNull()
        true
    }

    /** The picture that was loaded with [stack] run over it; null when nothing is loaded or the chip failed. */
    suspend fun render(stack: PhotoStack, second: Bitmap? = null): Bitmap? = withContext(dispatcher) {
        val e = env ?: return@withContext onProcessor(stack, second)
        runCatching {
            val src = sourceFor(e, stack) ?: error("nothing loaded")
            val out = runCached(e, src, stack, second); e.read(out, sourceBitmap?.colorSpace).also { e.free(out) }
        }.onSuccess { failures = 0 }.getOrElse {
            Diagnostics.warn("PhotoStudio the chip failed on", it, withMessage = false)
            runCatching { dropCache(e) }
            if (++failures >= 2) giveUp(it.message.orEmpty())
            onProcessor(stack, second)   // this picture is made on the processor even when the chip is not given up
        }
    }

    private fun onProcessor(stack: PhotoStack, second: Bitmap?): Bitmap? = sourceBitmap?.let { b -> runCatching { StudioCpu.run(b, stack, second) }.onFailure { Diagnostics.warn("PhotoStudio the processor failed too", it, withMessage = false) }.getOrNull() }

    /** [gpu] run over [src] with [stack], from the cached picture when what comes before the first step that changed since the last time is the same. */
    private fun runCached(e: GlEnv, src: GlImage, stack: PhotoStack, second: Bitmap?): GlImage {
        val steps = stack.steps
        val prev = lastSteps
        val changed = steps.indices.firstOrNull { prev == null || it >= prev.size || steps[it] != prev[it] } ?: steps.size
        val sid = System.identityHashCode(second)
        val old = cache?.takeIf { it.source === src && it.second == sid && it.steps.size <= changed && steps.take(it.steps.size) == it.steps }
        val keep = StudioGpu.Keep(changed)
        val out = gpu!!.run(old?.image ?: src, stack, second, start = old?.steps?.size ?: 0, keep = keep)
        val kept = keep.image
        val before = cache
        cache = if (kept != null) Cache(kept, if (kept === before?.image) before.owned else keep.owned, src, steps.take(changed), sid) else null
        if (before != null && before.owned && before.image !== kept) e.free(before.image)
        lastSteps = steps
        return out
    }

    /** The picture to run the stack over: the loaded one, or, when the stack heals spots, that picture healed (kept until the spots change). */
    private fun sourceFor(e: GlEnv, stack: PhotoStack): GlImage? {
        val values = stack.step(Tool.Heal)?.values
        val heal = values?.let { Heal.of(it) }
        if (values == null || heal == null || heal.neutral) return source
        val bitmap = sourceBitmap ?: return source
        val key = values.contentHashCode()
        if (healed == null || key != healedKey) { dropCache(e); healed?.let { e.free(it) }; healed = e.upload(healBitmap(bitmap, heal)); healedKey = key }
        return healed
    }

    /** [bitmap] with [stack] run over it, without touching the picture that is loaded (for the full size at the time of saving). */
    suspend fun process(bitmap: Bitmap, stack: PhotoStack, second: Bitmap? = null): Bitmap? = withContext(dispatcher) {
        val plain = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext null
        val e = open() ?: return@withContext runCatching { StudioCpu.run(plain, stack, second) }.getOrNull()
        runCatching {
            val heal = stack.step(Tool.Heal)?.values?.let { Heal.of(it) }
            val img = e.upload(if (heal == null || heal.neutral) plain else healBitmap(plain, heal))
            try { val out = gpu!!.run(img, stack, second); e.read(out, bitmap.colorSpace).also { e.free(out) } } finally { e.free(img) }
        }.getOrElse {
            Diagnostics.warn("PhotoStudio the chip failed at the full size", it, withMessage = false)
            // The processor takes minutes on a big photo and a lot of memory: only a small one is tried, a big one is left to the caller to make smaller.
            if (maxOf(plain.width, plain.height) > CPU_SIDE) null else runCatching { StudioCpu.run(plain, stack, second) }.getOrNull()
        }
    }

    /**
     * [stack] run over the photo of [source] a piece at a time and written to [out] as one JPEG, for a photo too big to hold whole; false, with nothing written, when this cannot be done (no chip, or
     * a step that has no tiled form: see [Tiled.halo]), and the caller then goes down a ladder of smaller sizes. An exception is thrown when it fails half way.
     */
    suspend fun saveTiled(source: TileSource, stack: PhotoStack, second: Bitmap?, out: java.io.OutputStream, quality: Int = 95, work: Int = Tiled.WORK, progress: (Int, Int) -> Unit = { _, _ -> }): Boolean {
        val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        return withContext(dispatcher) {
            val e = open() ?: return@withContext false
            val g = gpu ?: return@withContext false
            val (w, h) = (stack.step(Tool.Crop)?.values?.let { Geometry.of(it) } ?: Geometry()).outSize(source.width, source.height)
            val halo = Tiled.halo(stack, max(w, h)) ?: return@withContext false
            if (Tiled.core(halo, minOf(work, e.maxTexture)) == 0) return@withContext false
            Tiled.save(e, g, source, stack, second, out, quality, work, halo, { if (job?.isActive == false) throw kotlinx.coroutines.CancellationException("saving cancelled") }, progress)
            true
        }
    }

    override fun close() {
        executor.execute { runCatching { env?.let { dropCache(it) }; source?.let { env?.free(it) }; healed?.let { env?.free(it) }; env?.close() }; env = null; gpu = null; source = null; healed = null; sourceBitmap = null }
        executor.shutdown()
    }
}

/** [bitmap] with [heal] done on it (a copy; [bitmap] is not touched). */
internal fun healBitmap(bitmap: Bitmap, heal: Heal): Bitmap {
    val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val px = IntArray(copy.width * copy.height)
    copy.getPixels(px, 0, copy.width, 0, 0, copy.width, copy.height)
    HealMath.heal(px, copy.width, copy.height, heal.spots)
    copy.setPixels(px, 0, copy.width, 0, 0, copy.width, copy.height)
    return copy
}

/** The painted area of a brush as the alpha of a picture of [BrushMath.MASK_SIDE] on its longest side, with the shape of a picture [w] by [h]. */
internal object BrushRaster {
    fun render(strokes: List<Stroke>, w: Int, h: Int): Bitmap {
        val long = BrushMath.MASK_SIDE
        val mw = if (w >= h) long else maxOf(1, long * w / h)
        val mh = if (h >= w) long else maxOf(1, long * h / w)
        val bitmap = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (s in strokes) {
            val width = 2f * s.radius * long
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                maskFilter = BlurMaskFilter(maxOf(1f, width * 0.25f), BlurMaskFilter.Blur.NORMAL)
                if (s.erase) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            val path = Path()
            path.moveTo(s.points[0] * mw, s.points[1] * mh)
            if (s.points.size == 2) path.lineTo(s.points[0] * mw + 0.01f, s.points[1] * mh) else for (i in 2 until s.points.size step 2) path.lineTo(s.points[i] * mw, s.points[i + 1] * mh)
            canvas.drawPath(path, paint)
        }
        return bitmap
    }
}

/** The letters of a text as the alpha of a small picture (white on nothing), [px] high for a letter, with room round them for the shadow. */
internal object TextRaster {
    fun render(text: String, px: Float): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = px; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        val lines = text.split('\n').ifEmpty { listOf("") }
        val pad = Math.ceil(0.2 * px).toInt() + 1
        val lineHeight = paint.fontSpacing
        val w = Math.ceil(lines.maxOf { paint.measureText(it) }.toDouble()).toInt() + 2 * pad
        val h = Math.ceil((lineHeight * lines.size).toDouble()).toInt() + 2 * pad
        val bitmap = Bitmap.createBitmap(maxOf(1, w), maxOf(1, h), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        lines.forEachIndexed { i, line -> canvas.drawText(line, pad + (w - 2 * pad - paint.measureText(line)) / 2f, pad - paint.fontMetrics.ascent + i * lineHeight, paint) }
        return bitmap
    }
}
