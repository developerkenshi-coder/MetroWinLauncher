package com.metrowin.launcher.data

import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan

/** Where a tile sits on the Start grid, in small-tile units. */
data class Placement(val col: Int, val row: Int, val cols: Int, val rows: Int)

data class GridLayout(val placements: List<Placement>, val rows: Int)

/** A layout with the apps of the open folder on a band of rows of their own: the [height] rows from [cut] on. */
data class BandLayout(val layout: GridLayout, val cut: Int, val height: Int) {
    /** The row without the band: what is saved as the place of a tile in free mode. */
    fun baseRow(row: Int): Int = if (row >= cut + height) row - height else minOf(row, cut)
}

/**
 * A free place where the tile being dragged can be dropped: the cell or area at [col], [row] that is [cols] by [rows]
 * cells. [after] is the index (in the list of sizes that was laid out) of the tile the dropped one will come after, and
 * that is what puts it there.
 */
data class DropTarget(val col: Int, val row: Int, val cols: Int, val rows: Int, val after: Int)

/**
 * Start screen layout. The grid is made of 2x2 blocks, two blocks across ([TileGrid.DEFAULT_COLUMNS]
 * small tiles) or three with "show more tiles": a medium tile fills one block, a wide tile fills two
 * blocks side by side, and up to four small tiles share a block.
 *
 * Tiles flow in pinning order and never go back to an earlier block: a new tile is appended at the
 * end, and a block that is only part full stays that way, until a small tile is dropped in one of its
 * free cells (see [holes]), which puts it right after the small tiles of that block in the order.
 */
object TileGrid {
    const val DEFAULT_COLUMNS = 4
    const val MORE_COLUMNS = 6
    private const val BLOCK = 2
    private const val MAX_COLUMNS = 12

    /** A screen wider than high and no higher than this is a phone on its side. */
    private const val LANDSCAPE_PHONE_HEIGHT_DP = 500f

    /** The lowest row a tile can be given in free mode: a saved file with a huge row must not make the grid, or the memory, huge. */
    private const val MAX_FREE_ROW = 200
    const val MAX_CUSTOM_COLUMNS = MAX_COLUMNS

    /** The smallest a small tile gets with the columns the user chose, in dp: below this it is no longer a target a finger can hit. */
    private const val MIN_CUSTOM_UNIT_DP = 44f

    /** Width of a small tile, in dp, that the portrait phone grid has: four columns on 360 dp, six with "more tiles". */
    private const val UNIT_DP = 79.5f
    private const val MORE_UNIT_DP = 51f
    private const val GAP_DP = 6f
    private const val SIDES_DP = 24f

    /** The side of a small tile, in dp, when [columns] of them (with [gapDp] between) fill a screen [widthDp] wide. */
    fun unitDp(widthDp: Float, columns: Int, gapDp: Float = GAP_DP, sidesDp: Float = SIDES_DP): Float = (widthDp - sidesDp - gapDp * (columns - 1)) / columns

    /** What the two margins of Start take, in dp, with the margin [padding] gives on a screen [widthDp] wide: what [unitDp] and [columnsFor] leave out. */
    fun sidesFor(padding: PagePadding, widthDp: Float): Float = 2 * padding.sideDp(SIDES_DP / 2, widthDp)

    /**
     * How many columns of small tiles fit a screen [widthDp] wide, in whole blocks, so the tiles keep the size they
     * have on a portrait phone (4 columns, 6 with [more]) and a wider screen gets more of them instead of bigger ones;
     * a phone in landscape (see [heightDp]) has six.
     */
    fun columnsFor(widthDp: Float, more: Boolean, sidesDp: Float = SIDES_DP, custom: Int = 0, heightDp: Float = 0f): Int {
        if (custom > 0) return custom.coerceIn(DEFAULT_COLUMNS, maxOf(DEFAULT_COLUMNS, customMax(widthDp, sidesDp)))
        // A phone turned on its side has six columns, as the landscape Start of Windows Phone (a tablet, which is as high as a phone is wide, keeps what fits).
        if (heightDp in 1f..LANDSCAPE_PHONE_HEIGHT_DP && widthDp > heightDp) return MORE_COLUMNS
        val unit = if (more) MORE_UNIT_DP else UNIT_DP
        val fit = (widthDp - sidesDp + GAP_DP) / (unit + GAP_DP)
        return (BLOCK * Math.round(fit / BLOCK)).coerceIn(if (more) MORE_COLUMNS else DEFAULT_COLUMNS, MAX_COLUMNS)
    }

    /** The most columns a screen [widthDp] wide takes with the user's own count: whole blocks of small tiles that stay at least [MIN_CUSTOM_UNIT_DP] wide. */
    fun customMax(widthDp: Float, sidesDp: Float = SIDES_DP): Int {
        val fit = ((widthDp - sidesDp + GAP_DP) / (MIN_CUSTOM_UNIT_DP + GAP_DP)).toInt()
        return (fit - fit % BLOCK).coerceIn(DEFAULT_COLUMNS, MAX_COLUMNS)
    }

    /** What the user can choose for the columns on this screen: 0 (as it is now), then every even count from 4 up to [customMax]. */
    fun customChoices(widthDp: Float, sidesDp: Float = SIDES_DP): List<Int> = listOf(0) + (DEFAULT_COLUMNS..customMax(widthDp, sidesDp) step BLOCK)

    /**
     * The free places where the tile at [dragged] can be dropped to put it there, instead of swapping it with a tile.
     * [sizes] are the cells laid out and [leader] says which of them lead a tile or folder (the apps of an open folder
     * follow it and move with it, so a tile never goes between them). Two kinds of place:
     *
     *  - for a small tile, the free cells of every block that holds one to three small tiles, apart from its own block.
     *    The free cells of a block are always its last ones, as small tiles fill a block in reading order, and a tile put
     *    right after the last small tile of a block in the order takes the first of them. The cells of a block stay where
     *    they are when the tile moves, so the picture the user drops on is the one the tile joins;
     *  - for a tile of any size, the empty room that a tile before it in the order leaves, such as the block beside four
     *    small tiles when the tile after them is wide. The tile is tried there: taken out, put back after each tile that
     *    comes before it, and the layout is run again to see where it lands, so a place is always exactly where the tile
     *    ends up. Only tiles before it count, as taking a tile out does not move the ones before it, so what the user
     *    sees is what happens; and only room that is empty now.
     */
    fun dropTargets(sizes: List<TileSize>, columns: Int, dragged: Int, leader: List<Boolean> = List(sizes.size) { true }, spans: List<TileSpan?> = emptyList()): List<DropTarget> {
        if (dragged !in sizes.indices || !leader[dragged]) return emptyList()
        val current = place(sizes, columns, spans = spans)
        // A stretched tile one cell thick wears the small face but is not a small tile of the grid.
        fun small(i: Int) = sizes[i] == TileSize.Small && spans.getOrNull(i) == null
        val blocksPerRow = columns / BLOCK
        fun block(p: Placement) = p.row / BLOCK * blocksPerRow + p.col / BLOCK

        // The tiles as groups of cells: a leader and what follows it up to the next leader.
        val groups = ArrayList<IntRange>()
        var start = 0
        for (i in 1..sizes.size) if (i == sizes.size || leader[i]) {
            groups += start until i
            start = i
        }
        val draggedGroup = groups.first { dragged in it }
        val own = current.placements[dragged]
        val found = LinkedHashSet<DropTarget>()

        // What the other tiles occupy now, cell by cell.
        val occupied = HashSet<Int>()
        current.placements.forEachIndexed { i, p ->
            if (i !in draggedGroup) for (r in p.row until p.row + p.rows) for (c in p.col until p.col + p.cols) occupied += r * columns + c
        }
        fun free(col: Int, row: Int, cols: Int, rows: Int) =
            (row until row + rows).none { r -> (col until col + cols).any { c -> r * columns + c in occupied } }

        if (small(dragged)) {
            val smalls = HashMap<Int, MutableList<Int>>()
            current.placements.forEachIndexed { index, p ->
                if (small(index)) smalls.getOrPut(block(p)) { mutableListOf() } += index
            }
            val ownBlock = block(own)
            for ((block, indices) in smalls.toSortedMap()) {
                if (block == ownBlock || indices.size >= BLOCK * BLOCK) continue
                val row = block / blocksPerRow * BLOCK
                val col = block % blocksPerRow * BLOCK
                val used = indices.map { current.placements[it] }.map { (it.row - row) * BLOCK + (it.col - col) }.toSet()
                for (cell in 0 until BLOCK * BLOCK) if (cell !in used) found += DropTarget(col + cell % BLOCK, row + cell / BLOCK, 1, 1, indices.last())
            }
        }

        // Room left empty before the tile: where it lands when put back after each tile that comes before it.
        val landings = LinkedHashMap<Placement, Int>()
        for (group in groups) {
            if (group.first >= draggedGroup.first) break
            val order = ArrayList<Int>()
            for (g in groups) {
                if (g.first > group.first) break
                g.forEach { order += it }
            }
            val at = order.size
            draggedGroup.forEach { order += it }
            landings[place(order.map(sizes::get), columns, spans = order.map { spans.getOrNull(it) }).placements[at]] = group.first
        }
        for ((landed, after) in landings) {
            if (landed == own || landed.row + landed.rows > current.rows) continue
            if (small(dragged)) {
                // A block with nothing in it: any of its four cells.
                val row = landed.row / BLOCK * BLOCK
                val col = landed.col / BLOCK * BLOCK
                if (!free(col, row, BLOCK, BLOCK)) continue
                for (cell in 0 until BLOCK * BLOCK) found += DropTarget(col + cell % BLOCK, row + cell / BLOCK, 1, 1, after)
            } else if (free(landed.col, landed.row, landed.cols, landed.rows)) {
                found += DropTarget(landed.col, landed.row, landed.cols, landed.rows, after)
            }
        }
        return found.toList()
    }

    /**
     * Free mode: the nearest free cell to ([col], [row]) for a tile of [size], among the cells that [taken] leaves empty. A tile pushed out by another stays close to where it
     * was (same row first, then the rows below, then above) instead of flowing back to the first free place of the grid. Small tiles sit on any cell, the others on blocks of two.
     */
    fun nearestFree(taken: List<Placement>, size: TileSize, col: Int, row: Int, columns: Int): Pair<Int, Int> =
        nearestFree(taken, size.cols, size.rows, col, row, columns)

    /** The same for a tile of [wide] by [rows] cells. */
    fun nearestFree(taken: List<Placement>, wide: Int, rows: Int, col: Int, row: Int, columns: Int): Pair<Int, Int> {
        val cols = minOf(wide, columns)
        val align = if (cols == 1 || rows == 1) 1 else BLOCK
        val bottom = (taken.maxOfOrNull { it.row + it.rows } ?: 0) + BLOCK
        fun free(c: Int, r: Int) = taken.none { c < it.col + it.cols && it.col < c + cols && r < it.row + it.rows && it.row < r + rows }
        var best: Pair<Int, Int>? = null
        var bestScore = Int.MAX_VALUE
        for (r in 0..minOf(bottom, MAX_FREE_ROW) step align) for (c in 0..columns - cols step align) {
            if (!free(c, r)) continue
            // Rows weigh double, and a row above costs a little more than the same row below: the tile slides aside before it jumps rows.
            val score = Math.abs(c - col) + Math.abs(r - row) * 2 + if (r < row) 1 else 0
            if (score < bestScore) { bestScore = score; best = c to r }
        }
        return best ?: (0 to bottom)
    }

    /**
     * The [count] apps after the folder at [folder] go on rows of their own under it, and what is below moves down, as in Windows
     * Phone. The band starts at the first row of blocks under the folder that no other tile runs across.
     */
    fun placeWithBand(
        sizes: List<TileSize>,
        columns: Int,
        folder: Int,
        count: Int,
        breaks: List<Boolean> = emptyList(),
        fixed: List<Pair<Int, Int>?> = emptyList(),
        spans: List<TileSpan?> = emptyList(),
    ): BandLayout {
        val children = folder + 1..folder + count
        val others = sizes.indices.filter { it !in children }
        val base = place(others.map(sizes::get), columns, others.map { breaks.getOrElse(it) { false } }, others.map { fixed.getOrNull(it) }, others.map { spans.getOrNull(it) })
        fun aligned(row: Int) = (row + BLOCK - 1) / BLOCK * BLOCK
        var cut = aligned(base.placements[folder].let { it.row + it.rows })
        while (true) {
            val across = base.placements.filter { it.row < cut && it.row + it.rows > cut }.maxOfOrNull { it.row + it.rows } ?: break
            cut = aligned(across)
        }
        val band = place(children.map(sizes::get), columns, spans = children.map { spans.getOrNull(it) })
        val height = aligned(band.rows)
        val moved = base.placements.map { if (it.row >= cut) it.copy(row = it.row + height) else it }
        val placements = sizes.indices.map { i -> if (i in children) band.placements[i - folder - 1].let { it.copy(row = it.row + cut) } else moved[others.indexOf(i)] }
        return BandLayout(GridLayout(placements, placements.maxOf { it.row + it.rows }), cut, height)
    }

    /**
     * Where each tile goes. A tile that is a start of a group ([breaks]) goes on a row of blocks that nothing before it uses, so a
     * title can be written above the row; the others follow as they always did.
     */
    fun place(
        sizes: List<TileSize>,
        columns: Int = DEFAULT_COLUMNS,
        breaks: List<Boolean> = emptyList(),
        /** Free mode: the cell (column to row) the user gave each tile, null for one that flows. A cell that does not fit or is taken makes the tile flow. */
        fixed: List<Pair<Int, Int>?> = emptyList(),
        /** The cells of the tiles the user stretched, null for one of the four sizes. */
        spans: List<TileSpan?> = emptyList(),
    ): GridLayout {
        require(columns % BLOCK == 0) { "columns must be a whole number of blocks" }
        val blocksPerRow = columns / BLOCK
        val occupied = ArrayList<BooleanArray>()

        fun isFree(col: Int, row: Int): Boolean {
            while (occupied.size <= row) occupied += BooleanArray(columns)
            return !occupied[row][col]
        }

        fun isFree(col: Int, row: Int, cols: Int, rows: Int): Boolean =
            (row until row + rows).all { r -> (col until col + cols).all { c -> isFree(c, r) } }

        /** First spot for [size] in a block at or after [fromBlock] (blocks are numbered row by row). */
        fun colsOf(index: Int) = minOf(spans.getOrNull(index)?.cols ?: sizes[index].cols, columns)
        fun rowsOf(index: Int) = spans.getOrNull(index)?.rows ?: sizes[index].rows

        fun find(index: Int, fromBlock: Int): Placement {
            val size = sizes[index]
            var block = fromBlock
            while (true) {
                val row = block / blocksPerRow * BLOCK
                val blockCol = block % blocksPerRow
                val col = blockCol * BLOCK
                if (spans.getOrNull(index) != null) {
                    // A stretched tile starts at the corner of a block and takes what it needs from there.
                    if (col + colsOf(index) <= columns && isFree(col, row, colsOf(index), rowsOf(index))) return Placement(col, row, colsOf(index), rowsOf(index))
                } else when (size) {
                    TileSize.Wide ->
                        if (blockCol + 1 < blocksPerRow && isFree(col, row, size.cols, BLOCK)) {
                            return Placement(col, row, size.cols, BLOCK)
                        }
                    TileSize.Large ->
                        if (blockCol + 1 < blocksPerRow && isFree(col, row, size.cols, size.rows)) {
                            return Placement(col, row, size.cols, size.rows)
                        }
                    TileSize.Medium ->
                        if (isFree(col, row, BLOCK, BLOCK)) return Placement(col, row, BLOCK, BLOCK)
                    TileSize.Small ->
                        for (dy in 0 until BLOCK) for (dx in 0 until BLOCK) {
                            if (isFree(col + dx, row + dy)) return Placement(col + dx, row + dy, 1, 1)
                        }
                }
                block++
            }
        }

        // The tiles with a cell of their own take it first, so that a tile that flows never lands on one.
        val own = arrayOfNulls<Placement>(sizes.size)
        sizes.indices.forEach { index ->
            val (col, row) = fixed.getOrNull(index) ?: return@forEach
            val cols = colsOf(index)
            val rows = rowsOf(index)
            if (col < 0 || row < 0 || row > MAX_FREE_ROW || col + cols > columns || !isFree(col, row, cols, rows)) return@forEach
            own[index] = Placement(col, row, cols, rows)
            for (r in row until row + rows) for (c in col until col + cols) occupied[r][c] = true
        }

        var cursor = 0
        var usedRows = 0
        val placements = sizes.indices.map { index ->
            if (breaks.getOrElse(index) { false } && usedRows > 0) cursor = (usedRows + BLOCK - 1) / BLOCK * blocksPerRow
            (own[index] ?: find(index, cursor)).also { p ->
                for (r in p.row until p.row + p.rows) for (c in p.col until p.col + p.cols) occupied[r][c] = true
                cursor = p.row / BLOCK * blocksPerRow + p.col / BLOCK
                usedRows = maxOf(usedRows, p.row + p.rows)
            }
        }
        return GridLayout(placements, placements.maxOfOrNull { it.row + it.rows } ?: 0)
    }
}
