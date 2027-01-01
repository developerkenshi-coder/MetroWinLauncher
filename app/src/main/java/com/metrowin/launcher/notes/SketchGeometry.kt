package com.metrowin.launcher.notes

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where a stroke of a sketch is, for the eraser. Pure. */
object SketchGeometry {
    /** The size of the text of a text stroke, in units of the page. */
    fun textSize(stroke: Stroke) = stroke.width * 5f + 20f

    /** How much wider the highlighter is than the pen of the same size. */
    const val HIGHLIGHT = 2.6f

    /** The width a stroke is drawn at, in units of the page. */
    fun widthOf(stroke: Stroke) = if (stroke.tool == Tool.Highlighter) stroke.width * HIGHLIGHT else stroke.width

    /** Whether the point ([x], [y]) is within [radius] of the lines of [stroke] (or, for a text, of its box). */
    fun hit(stroke: Stroke, x: Float, y: Float, radius: Float): Boolean {
        val reach = radius + widthOf(stroke) / 2f
        val p = stroke.points
        if (p.isEmpty()) return false
        return when (stroke.tool) {
            Tool.Pen, Tool.Highlighter -> if (p.size == 1) hypot(x - p[0].x, y - p[0].y) <= reach else p.zipWithNext().any { (a, b) -> near(a, b, x, y, reach) }
            Tool.Line, Tool.Arrow -> p.size >= 2 && near(p[0], p[1], x, y, reach)
            Tool.Rect -> p.size >= 2 && outline(p[0], p[1]).any { (a, b) -> near(a, b, x, y, reach) }
            Tool.Ellipse -> p.size >= 2 && ellipse(p[0], p[1]).zipWithNext().any { (a, b) -> near(a, b, x, y, reach) }
            Tool.Text -> {
                val size = textSize(stroke)
                val width = max(1, stroke.text.length) * size * 0.55f
                x >= p[0].x - radius && x <= p[0].x + width + radius && y >= p[0].y - size - radius && y <= p[0].y + radius
            }
        }
    }

    /** [stroke] shifted by ([dx], [dy]), less if it would leave the page: it keeps its shape and stays whole on the page. */
    /** The strokes a lasso [loop] goes around: those with every point inside it. */
    fun inside(strokes: List<Stroke>, loop: List<Pt>): Set<Int> {
        if (loop.size < 3) return emptySet()
        fun within(p: Pt): Boolean {
            var odd = false
            var j = loop.lastIndex
            for (i in loop.indices) {
                val a = loop[i]
                val b = loop[j]
                if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) odd = !odd
                j = i
            }
            return odd
        }
        return strokes.indices.filterTo(mutableSetOf()) { i -> strokes[i].points.isNotEmpty() && strokes[i].points.all(::within) }
    }

    /** The strokes [which] grown (or shrunk) by [by] around their common middle, lines included. */
    fun scaled(strokes: List<Stroke>, which: Set<Int>, by: Float): List<Stroke> {
        val points = which.flatMap { strokes.getOrNull(it)?.points.orEmpty() }
        if (points.isEmpty()) return strokes
        val x = (points.minOf { it.x } + points.maxOf { it.x }) / 2
        val y = (points.minOf { it.y } + points.maxOf { it.y }) / 2
        return strokes.mapIndexed { i, s ->
            if (i !in which) s else s.copy(width = s.width * by, points = s.points.map { Pt((x + (it.x - x) * by).coerceIn(0f, SketchPage.WIDTH), (y + (it.y - y) * by).coerceIn(0f, SketchPage.HEIGHT)) })
        }
    }

    /**
     * How much wider a line of a pen is: [pressure] 0 to 1 (0.5 keeps the width), [tilt] in radians from upright.
     * shortcut: one width for the whole line; a width per point needs a new note format.
     */
    fun penWidth(pressure: Float, tilt: Float): Float = (0.4f + 1.2f * pressure.coerceIn(0f, 1f)) * (1f + tilt.coerceIn(0f, 1.57f) / 1.57f)

    fun moved(stroke: Stroke, dx: Float, dy: Float): Stroke {
        if (stroke.points.isEmpty()) return stroke
        // A backup can hold points off the page: such a stroke is not held back (the range would be empty).
        fun within(d: Float, low: Float, high: Float) = if (low > high) d else d.coerceIn(low, high)
        val x = within(dx, -stroke.points.minOf { it.x }, SketchPage.WIDTH - stroke.points.maxOf { it.x })
        val y = within(dy, -stroke.points.minOf { it.y }, SketchPage.HEIGHT - stroke.points.maxOf { it.y })
        return stroke.copy(points = stroke.points.map { Pt(it.x + x, it.y + y) })
    }

    /** The four sides of the rectangle with the corners [a] and [b]. */
    fun outline(a: Pt, b: Pt): List<Pair<Pt, Pt>> {
        val left = min(a.x, b.x)
        val right = max(a.x, b.x)
        val top = min(a.y, b.y)
        val bottom = max(a.y, b.y)
        val corners = listOf(Pt(left, top), Pt(right, top), Pt(right, bottom), Pt(left, bottom), Pt(left, top))
        return corners.zipWithNext()
    }

    /** The ellipse in the rectangle with the corners [a] and [b], as 48 points round it. */
    fun ellipse(a: Pt, b: Pt): List<Pt> {
        val cx = (a.x + b.x) / 2f
        val cy = (a.y + b.y) / 2f
        val rx = kotlin.math.abs(b.x - a.x) / 2f
        val ry = kotlin.math.abs(b.y - a.y) / 2f
        return List(49) { Pt(cx + rx * cos(it * Math.PI * 2 / 48).toFloat(), cy + ry * sin(it * Math.PI * 2 / 48).toFloat()) }
    }

    /** The two ends of the head of an arrow that points to [to] from [from]. */
    fun arrowHead(from: Pt, to: Pt, length: Float): Pair<Pt, Pt> {
        val angle = Math.atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
        fun end(turn: Double) = Pt(to.x - length * cos(angle + turn).toFloat(), to.y - length * sin(angle + turn).toFloat())
        return end(0.45) to end(-0.45)
    }

    private fun near(a: Pt, b: Pt, x: Float, y: Float, reach: Float): Boolean {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length2 = dx * dx + dy * dy
        val t = if (length2 == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / length2).coerceIn(0f, 1f)
        return hypot(x - (a.x + t * dx), y - (a.y + t * dy)) <= reach
    }
}
