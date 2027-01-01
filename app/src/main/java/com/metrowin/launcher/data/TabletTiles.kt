package com.metrowin.launcher.data

import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan

/** What tiles do on a large screen: the two giant sizes, and the groups laid side by side. Pure, so it can be tested. */
object TabletTiles {
    /** The giant sizes, after the large one: they are free sizes with the large face. */
    private val GIANTS = listOf(TileSpan(6, 4), TileSpan(8, 4))

    /** From this size a tile wears a rich face (see BigFaces): the two giants, not the large tile of a phone. */
    const val BIG_WIDTH_DP = 380f
    const val BIG_HEIGHT_DP = 240f

    fun big(widthDp: Float, heightDp: Float): Boolean = widthDp >= BIG_WIDTH_DP && heightDp >= BIG_HEIGHT_DP

    /**
     * The giant size the resize arrow goes to from [size]/[span] on a grid of [columns], or null to go on with the usual
     * cycle (which is what happens after the last giant: the large face goes back to the first size).
     */
    fun nextGiant(size: TileSize, span: TileSpan?, columns: Int): TileSpan? {
        val fit = GIANTS.filter { it.cols <= columns }
        return when {
            size != TileSize.Large -> null
            span == null -> fit.firstOrNull()
            else -> fit.getOrNull(fit.indexOf(span) + 1).takeIf { span in fit }
        }
    }

    /** [layout] of the grid with the groups side by side; [starts] is the first column of each group and [columns] the whole width. */
    class Bands(val layout: GridLayout, val starts: List<Int>, val columns: Int)

    /**
     * Each group (a tile with [breaks] set starts one) is laid out on its own, [base] columns wide or as wide as its widest
     * tile, and the groups go side by side with one empty column between them.
     */
    fun bands(sizes: List<TileSize>, spans: List<TileSpan?>, breaks: List<Boolean>, base: Int): Bands {
        val cuts = listOf(0) + sizes.indices.filter { it > 0 && breaks.getOrElse(it) { false } } + sizes.size
        val placements = ArrayList<Placement>(sizes.size)
        val starts = ArrayList<Int>()
        var at = 0
        var rows = 0
        for ((from, to) in cuts.zipWithNext()) {
            if (from == to) continue
            val part = from until to
            val widest = part.maxOf { spans.getOrNull(it)?.cols ?: sizes[it].cols }
            val width = maxOf(base, widest + widest % 2)
            val grid = TileGrid.place(part.map(sizes::get), width, spans = part.map { spans.getOrNull(it) })
            grid.placements.forEach { placements += it.copy(col = it.col + at) }
            starts += at
            rows = maxOf(rows, grid.rows)
            at += width + 1
        }
        return Bands(GridLayout(placements, rows), starts, maxOf(at - 1, 0))
    }

    /**
     * The group that starts with the tile [headId] moved where the group of [targetHeadId] is. The tiles before the first
     * title have no name to carry them: they stay first.
     */
    fun moveGroup(entries: List<StartEntry>, headId: String, targetHeadId: String): List<StartEntry> {
        val groups = ArrayList<MutableList<StartEntry>>()
        entries.forEach { if (groups.isEmpty() || it.group.isNotEmpty()) groups += mutableListOf(it) else groups.last() += it }
        val from = groups.indexOfFirst { it.first().id == headId }
        val to = groups.indexOfFirst { it.first().id == targetHeadId }
        val first = if (groups.firstOrNull()?.first()?.group.isNullOrEmpty()) 1 else 0
        if (from < first || to < 0 || from == to) return entries
        val moved = groups.removeAt(from)
        groups.add(to.coerceAtLeast(first), moved)
        return groups.flatten()
    }
}
