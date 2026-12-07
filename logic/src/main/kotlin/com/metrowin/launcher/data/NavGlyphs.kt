package com.metrowin.launcher.data

/**
 * The signs of the navigation bar, as lines and boxes in a square from -1 to 1, to be drawn by whoever has a canvas (the bar over the apps, its
 * miniature in the settings): the shapes are written once here and two small painters follow them.
 */
object NavGlyphs {
    sealed interface Prim
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : Prim
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float, val filled: Boolean) : Prim
    data class Round(val cx: Float, val cy: Float, val radius: Float, val filled: Boolean = false) : Prim
    data class Path(val points: List<Pair<Float, Float>>) : Prim

    private const val GAP = 0.28f
    private const val PANE = 1f - GAP / 2f

    /** The lines of [kind], in the square. The recents sign is the two squares of Windows Phone 10, the others are the signs of Android's own. */
    fun of(kind: NavButtons.Kind): List<Prim> = when (kind) {
        NavButtons.Kind.Back -> listOf(Line(1f, 0f, -1f, 0f), Path(listOf(-0.25f to -0.75f, -1f to 0f, -0.25f to 0.75f)))
        NavButtons.Kind.Start -> buildList {
            for (row in 0..1) for (col in 0..1) {
                val left = -1f + col * (PANE + GAP)
                val top = -1f + row * (PANE + GAP)
                add(Box(left, top, left + PANE, top + PANE, filled = true))
            }
        }
        NavButtons.Kind.Search -> listOf(Round(-0.25f, -0.25f, 0.8f), Line(0.35f, 0.35f, 1f, 1f))
        NavButtons.Kind.Recents -> listOf(Box(-0.45f, -0.95f, 0.95f, 0.4f, false), Box(-0.95f, -0.4f, 0.45f, 0.95f, false))
        NavButtons.Kind.Notifications -> listOf(Box(-1f, -0.9f, 1f, 0.9f, false), Line(-0.55f, -0.3f, 0.55f, -0.3f), Line(-0.55f, 0.3f, 0.2f, 0.3f))
        NavButtons.Kind.ActionCenter -> listOf(Box(-1f, -0.9f, 1f, 0.9f, false), Box(-0.6f, -0.45f, -0.1f, 0.05f, true), Box(0.1f, -0.45f, 0.6f, 0.05f, true), Box(-0.6f, 0.2f, -0.1f, 0.6f, true), Box(0.1f, 0.2f, 0.6f, 0.6f, true))
        NavButtons.Kind.Lock -> listOf(Box(-0.7f, -0.1f, 0.7f, 0.95f, false), Path(listOf(-0.4f to -0.1f, -0.4f to -0.55f, -0.2f to -0.95f, 0.2f to -0.95f, 0.4f to -0.55f, 0.4f to -0.1f)))
        NavButtons.Kind.Screenshot -> listOf(
            Path(listOf(-1f to -0.4f, -1f to -1f, -0.4f to -1f)), Path(listOf(0.4f to -1f, 1f to -1f, 1f to -0.4f)),
            Path(listOf(1f to 0.4f, 1f to 1f, 0.4f to 1f)), Path(listOf(-0.4f to 1f, -1f to 1f, -1f to 0.4f)),
        )
        NavButtons.Kind.Voice -> listOf(Box(-0.3f, -1f, 0.3f, 0.2f, false), Path(listOf(-0.7f to -0.1f, -0.7f to 0.3f, 0f to 0.75f, 0.7f to 0.3f, 0.7f to -0.1f)), Line(0f, 0.75f, 0f, 1f))
        NavButtons.Kind.PowerMenu -> listOf(Round(0f, 0.15f, 0.75f), Line(0f, -1f, 0f, 0.15f))
        NavButtons.Kind.Settings -> listOf(Round(0f, 0f, 0.45f)) + (0 until 8).map {
            val a = it * Math.PI / 4
            Line((0.7 * Math.cos(a)).toFloat(), (0.7 * Math.sin(a)).toFloat(), Math.cos(a).toFloat(), Math.sin(a).toFloat())
        }
    }
}
