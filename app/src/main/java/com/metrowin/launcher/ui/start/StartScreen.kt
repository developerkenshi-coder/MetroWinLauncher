package com.metrowin.launcher.ui.start

import com.metrowin.launcher.gestures.MultiWindow
import com.metrowin.launcher.data.TabletTiles
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.metrowin.launcher.ui.anim.TILT_MAX
import com.metrowin.launcher.model.TileSpan
import com.metrowin.launcher.data.ExtraOptions
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.semantics.heading
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.components.rememberIconTileColor
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.components.MetroText
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.wrapContentHeight
import com.metrowin.launcher.ui.theme.toArgbInt
import com.metrowin.launcher.ui.theme.ColorMath
import androidx.compose.runtime.CompositionLocalProvider
import com.metrowin.launcher.ui.theme.onTile
import com.metrowin.launcher.ui.theme.tileSurface
import com.metrowin.launcher.ui.theme.tileInk
import com.metrowin.launcher.ui.theme.tileColor
import com.metrowin.launcher.data.ThemeStyle
import com.metrowin.launcher.ui.theme.LocalStyle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.metrowin.launcher.ui.components.topBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.metrowin.launcher.model.LiveKind
import com.metrowin.launcher.model.TileData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import com.metrowin.launcher.data.AppsHint
import com.metrowin.launcher.data.InfoTileState
import com.metrowin.launcher.data.PhotoFit
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import com.metrowin.launcher.ui.components.MetroType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.metrowin.launcher.ui.theme.LocalHighContrast
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.data.LiveTileData
import com.metrowin.launcher.data.Placement
import com.metrowin.launcher.data.FolderAnimation
import com.metrowin.launcher.data.FolderOpening
import com.metrowin.launcher.data.TileGrid
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Folder
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.notifications.LiveCard
import com.metrowin.launcher.notifications.NotificationHub
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.LocalTapFeedback
import com.metrowin.launcher.ui.anim.LocalTileNear
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.anim.MotionStyle
import com.metrowin.launcher.ui.anim.screenTurnstile
import com.metrowin.launcher.ui.anim.PressGroup
import com.metrowin.launcher.ui.anim.LocalTiltStrength
import com.metrowin.launcher.ui.anim.groupTilt
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.metrowin.launcher.data.LaunchPlans
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.TileWhite
import kotlinx.coroutines.delay
import kotlin.math.min

/** One thing drawn on the Start grid: an app tile, a folder, or an app shown inside an open folder. */
@Immutable
sealed interface StartCell {
    /** Identity for animations. Unique, also for the apps of an open folder. */
    val key: String
    val size: TileSize

    /** The cells of a tile the user stretched, or null. */
    val span: TileSpan?

    /** The id of the pinned entry this cell belongs to, as the data layer knows it. */
    val entryId: String

    /** The title of the group this cell starts; empty for the cells of an open folder and for those that start nothing. */
    val group: String
}

@Immutable
data class AppCell(val tile: Tile, val item: AppItem, val folderId: String? = null) : StartCell {
    override val key get() = if (folderId == null) tile.id else "$folderId/${tile.id}"
    override val size get() = tile.size
    override val span get() = tile.span
    override val entryId get() = tile.id
    override val group get() = if (folderId == null) tile.group else ""
}

@Immutable
data class FolderCell(val folder: Folder, val items: List<AppItem>, val expanded: Boolean) : StartCell {
    override val key get() = folder.id
    override val size get() = folder.size
    override val span get() = folder.span
    override val entryId get() = folder.id
    override val group get() = folder.group
}

val StartCell.cols: Int get() = span?.cols ?: size.cols
val StartCell.rows: Int get() = span?.rows ?: size.rows

/** The tile keeps something the user writes or sets (a note, a countdown, a counter, a list): the pencil opens its editor. */
val AppCell.hasContentToEdit: Boolean
    get() = folderId == null && (item.note != null || item.targetDay != 0L || item.data is TileData.Counter || item.data is TileData.Checklist || item.data is TileData.Info)

/** The cell the user gave this one in free mode, or null when it flows (also every app of an open folder). */
val StartCell.fixedCell: Pair<Int, Int>?
    get() = when {
        !isTopLevel -> null
        this is AppCell -> tile.takeIf { it.col >= 0 && it.row >= 0 }?.let { it.col to it.row }
        this is FolderCell -> folder.takeIf { it.col >= 0 && it.row >= 0 }?.let { it.col to it.row }
        else -> null
    }

/** An app inside an open folder cannot be dragged or resized. */
val StartCell.isTopLevel: Boolean get() = this !is AppCell || folderId == null

/** The apps of the open folder are laid out right after it, as medium tiles. */
fun buildStartCells(entries: List<StartEntry>, items: List<AppItem>, openFolderId: String?): List<StartCell> {
    val byId = items.associateBy { it.id }
    return buildList {
        for (entry in entries) when (entry) {
            is Tile -> byId[entry.id]?.let { add(AppCell(entry, it)) }
            is Folder -> {
                val apps = entry.children.mapNotNull { byId[it] }
                val open = entry.id == openFolderId
                add(FolderCell(entry, apps, expanded = open))
                if (open) apps.forEach { add(AppCell(Tile(it.id, TileSize.Medium), it, folderId = entry.id)) }
            }
        }
    }
}

/** The ids passed to [onMove] and [onMerge] are [StartCell.entryId]s. */
class StartActions(
    val onClick: (StartCell) -> Unit,
    val onLongClick: (StartCell) -> Unit,
    val onUnpin: (StartCell) -> Unit,
    val onResize: (StartCell) -> Unit,
    val onRename: (FolderCell) -> Unit,
    val onMove: (draggedId: String, targetId: String) -> Unit,
    val onMerge: (draggedId: String, ontoId: String) -> Unit,
    val onBackgroundTap: () -> Unit,
    /** The dragged tile dropped in a free place: it goes right after the tile [afterId]. */
    val onMoveAfter: (draggedId: String, afterId: String) -> Unit = { _, _ -> },
    /** Free mode: the dragged tile dropped on the cell ([col], [row]); [current] is where every tile of the screen is, to be kept there. */
    val onPlace: (draggedId: String, col: Int, row: Int, current: Map<String, Pair<Int, Int>>) -> Unit = { _, _, _, _ -> },
    /** Said after every layout: where each tile of the screen is (id to column and row), for what needs the places (closing the gaps of free mode). */
    val onLayout: (Map<String, Pair<Int, Int>>) -> Unit = {},
    /** The color button of a selected tile. */
    val onColor: (StartCell) -> Unit = {},
    /** Free sizes: the tile stretched to this many cells. */
    val onStretch: (StartCell, cols: Int, rows: Int) -> Unit = { _, _, _ -> },
    /** The pencil of a selected tile that has something of its own to edit (a note, a countdown, a counter, a list). */
    val onEditContent: (StartCell) -> Unit = {},
    /** The "one less" button of a counter tile: the id of the tile and -1. */
    val onCounterStep: (id: String, delta: Int) -> Unit = { _, _ -> },
    /** A long press on the empty part of Start: the menu to add something. Null leaves the long press alone. */
    val onBackgroundLongPress: (() -> Unit)? = null,
    /** A double tap on the empty part of Start, when the settings give it something to do. */
    val onDoubleTap: (() -> Unit)? = null,
    /** The arrow after the last tile: on to the next screen, or to the app list after the last one. */
    val onNextPage: () -> Unit,
    /** Groups side by side: the group that starts with [headId] moved where the one of [targetId] is. */
    val onMoveGroup: (headId: String, targetId: String) -> Unit = { _, _ -> },
    /** Where a tile is on the screen, said just before [onClick] for it, for an app that grows out of the tile. */
    val onTileBounds: (Rect) -> Unit = {},
    /** Opens the app of a selected tile beside the one used before (tablets); null leaves the button out. */
    val onSideBySide: ((StartCell) -> Unit)? = null,
)

/** The tile that was tapped; every tile turns away, that one last, before the app opens. */
@Immutable
data class ExitRequest(val key: String)

/**
 * The Windows Phone Start screen: a column of live tiles that scrolls vertically, with an arrow at
 * the end that leads to the app list. Tiles swing in around their left edge when the screen opens
 * and swing out when one is tapped. A long press picks a tile up to move it, or to drop it on another
 * tile and make a folder. With a [background] photo the tiles of the built-in apps turn transparent
 * and the photo moves slower than the tiles as the screen scrolls (parallax).
 */
@Composable
fun StartScreen(
    cells: List<StartCell>,
    live: LiveTileData,
    badges: Map<String, Int>,
    columns: Int,
    background: ImageBitmap?,
    enterToken: Int,
    exitRequest: ExitRequest?,
    editingKey: String?,
    scrollState: ScrollState,
    actions: StartActions,
    modifier: Modifier = Modifier,
    /** Room kept under the last row while the edit bar covers the bottom of the screen, so the tiles at the bottom can still be reached and moved. */
    bottomRoom: Dp = 0.dp,
    /** The latest notification of each app, for the tiles that flip to it. */
    peeks: Map<String, List<LiveCard>> = emptyMap(),
    pullConnection: NestedScrollConnection? = null,
    /** Tiles that cannot be moved or edited, and no arrow to the app list: the Kid's Corner. */
    readOnly: Boolean = false,
    /** The photo moves slower than the tiles when Start scrolls. */
    parallax: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    /** The tiles picked so far while several are being chosen for a folder, or null when that is not going on. */
    pickedKeys: Set<String>? = null,
    /** How the photo is framed (see [PhotoFrame]). */
    framing: PhotoFrame = PhotoFrame(),
    /** How the photo fills the screen (see [PhotoFit]). */
    photoFit: PhotoFit = PhotoFit.Fill,
    /** The name of the app under its tile. */
    showNames: Boolean = true,
    /** The space between the tiles, as a multiple of the one the look has: 1 is as it is. */
    spacing: Float = 1f,
    /** The extras of the live tiles that are on (see [TileFeatures]). */
    features: TileFeatures = TileFeatures(),
    /** The titles of the groups of tiles are shown, and the groups start on a row of their own. */
    showGroups: Boolean = true,
    /** The round arrow under the last tile is drawn (the swipe that it stands for works either way). */
    appsHint: AppsHint = AppsHint.Arrow,
    /** The tiles stay where they are: no move, no resize, no removal (the arrow to the app list stays). */
    locked: Boolean = false,
    /** Room added above the clock and the tiles, to bring them down to the thumb. */
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
    free: Boolean = false,
    /** The photo is not under the tiles but in them, as on Windows Phone: each tile is a window onto it, and between the tiles there is none. */
    photoInside: Boolean = false,
    /** The photo is drawn by the caller, behind the pages (see [StartBackdrop]): the tiles still know there is one. */
    photoBehind: Boolean = false,
    /** Large screens: the groups of tiles side by side, scrolling sideways, with a pinch (or a touch on a title) to see them all. */
    bands: Boolean = false,
) {
    val currentActions by rememberUpdatedState(actions)
    val area = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val window = if (background != null && photoInside) remember(background, scrollState, parallax, framing, photoFit) { PhotoWindow(background, scrollState, parallax, framing, photoFit, area) } else null
    CompositionLocalProvider(LocalTileNames provides showNames, LocalTileSpacing provides spacing, LocalTileFeatures provides features, LocalPhotoWindow provides window) {
    val buttons = com.metrowin.launcher.ui.components.navigationButtonsRoom()
    Box(modifier.fillMaxSize().onGloballyPositioned { area.value = it }) {
        if (background != null && window == null && !photoBehind) ParallaxBackground(background, { scrollState.value }, parallax, framing, photoFit)
        Column(
            Modifier
                .fillMaxSize()
                .then(if (pullConnection != null) Modifier.nestedScroll(pullConnection) else Modifier)
                // A double tap is only waited for when it has something to do: it delays the single tap a little.
                .pointerInput(actions.onDoubleTap != null, actions.onBackgroundLongPress != null) {
                    detectTapGestures(
                        onDoubleTap = if (actions.onDoubleTap != null) ({ currentActions.onDoubleTap?.invoke() }) else null,
                        onLongPress = if (actions.onBackgroundLongPress != null) ({ currentActions.onBackgroundLongPress?.invoke() }) else null,
                        onTap = { currentActions.onBackgroundTap() },
                    )
                }
                .padding(bottom = buttons)
                .consumeWindowInsets(PaddingValues(bottom = buttons))
                .verticalScroll(scrollState)
                .topBarsPadding()
                .cutoutSidesPadding()
                .padding(horizontal = pageSide(12.dp)),
        ) {
            Spacer(Modifier.height(16.dp + topInset))
            header?.invoke()
            TileGridView(
                cells, live, badges, peeks, columns, background != null,
                enterToken, exitRequest, editingKey, scrollState, actions, readOnly || locked, pickedKeys, showGroups, free, bottomRoom, bands,
            )
            Box(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), contentAlignment = Alignment.CenterEnd) {
                if (!readOnly) when (appsHint) {
                    AppsHint.Arrow -> NextPageArrow(actions.onNextPage)
                    AppsHint.Dots -> NextPageDots(actions.onNextPage)
                    AppsHint.None -> Unit
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(bottomRoom))
        }
    }
    }
}

/** The space between the tiles is the look's times this (see the "space between the tiles" setting). */
val LocalTileSpacing = androidx.compose.runtime.staticCompositionLocalOf { 1f }


/** A group side by side is this many columns wide, unless a tile of it is wider. */
private const val GROUP_COLS = 6

/** The room above the first row of a group for its title. */
private val GROUP_HEADER = 40.dp

/** What the photo does to fill the screen, as Compose says it (a tiled photo is drawn by hand, the preview shows it covering). */
internal fun PhotoFit.contentScale(): ContentScale = when (this) {
    PhotoFit.Fill, PhotoFit.Tile -> ContentScale.Crop
    PhotoFit.Fit -> ContentScale.Fit
    PhotoFit.Stretch -> ContentScale.FillBounds
    PhotoFit.Center -> ContentScale.None
}

/** State of the tile being dragged. The position is its top left corner in grid coordinates. */
@Stable
private class TileDragState {
    /** The tile whose remove button was just pressed: when it leaves it shrinks away instead of vanishing. */
    var removing: String? = null

    /** The tile an app was opened from: on the way back it comes in first. */
    var launched: String? = null

    var draggedKey by mutableStateOf<String?>(null)
    var position by mutableStateOf(Offset.Zero)

    /** The tile the finger rests on. After a moment it becomes [mergeTarget] and a drop makes a folder. */
    var pendingMerge by mutableStateOf<String?>(null)
    var mergeTarget by mutableStateOf<String?>(null)

    /** The tile just swapped with, so one move is not repeated before the layout has caught up. */
    var justMovedOver by mutableStateOf<String?>(null)

    /** The tile (or "drop:" and the tile before a free place) the dragged one rests on; after [REORDER_DWELL_MS] the move is made, so crossing tiles in passing moves nothing. */
    var pendingReorder by mutableStateOf<String?>(null)

    /** Free mode: the cell the dragged tile would be put on if let go now (the one nearest its corner that is free), or null when there is none. */
    var freeCell by mutableStateOf<Pair<Int, Int>?>(null)

    /** Free mode: how far the cell [freeCell] is from the tile, which the tile is drawn part of the way towards (the pull of the grid), and whether it would push other tiles out of the way. */
    var pull by mutableStateOf(Offset.Zero)
    var bump by mutableStateOf(false)

    fun start(key: String, at: Offset) {
        draggedKey = key
        position = at
        pendingMerge = null
        mergeTarget = null
        justMovedOver = null
        pendingReorder = null
        freeCell = null
        pull = Offset.Zero
        bump = false
    }

    fun finish() {
        draggedKey = null
        pendingMerge = null
        mergeTarget = null
        justMovedOver = null
        pendingReorder = null
        freeCell = null
        pull = Offset.Zero
        bump = false
    }
}

/** How much of the way to the cell the grid pulls a tile that is dragged in free mode: the tile still follows the finger, but is drawn halfway to where it will rest. */
private const val MAGNET = 0.5f

private fun placementRect(p: Placement, unitPx: Float, gapPx: Float, extraY: Float = 0f): Rect {
    val x = p.col * (unitPx + gapPx)
    val y = p.row * (unitPx + gapPx) + extraY
    return Rect(x, y, x + p.cols * unitPx + (p.cols - 1) * gapPx, y + p.rows * unitPx + (p.rows - 1) * gapPx)
}

@Composable
private fun TileGridView(
    cells: List<StartCell>,
    live: LiveTileData,
    badges: Map<String, Int>,
    peeks: Map<String, List<LiveCard>>,
    columns: Int,
    hasBackground: Boolean,
    enterToken: Int,
    exitRequest: ExitRequest?,
    editingKey: String?,
    scrollState: ScrollState,
    actions: StartActions,
    readOnly: Boolean,
    pickedKeys: Set<String>?,
    showGroups: Boolean,
    free: Boolean,
    bottomRoom: Dp,
    bands: Boolean,
) {
    val density = LocalDensity.current
    val style = LocalStyle.current
    val spacing = LocalTileSpacing.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val TileGap = gridGap(style, spacing, maxWidth)
        val unit = (maxWidth - TileGap * (columns - 1)) / columns
        val unitPx = with(density) { unit.toPx() }
        val gapPx = with(density) { TileGap.toPx() }
        val sizes = cells.map { it.size }
        val spans = cells.map { it.span }
        // The title of a group is written above the row it starts; the rows from there on move down by the height of the title.
        val titles = remember(cells, showGroups, free) { cells.map { if (showGroups && !free && it.isTopLevel) it.group else "" } }
        val breaks = remember(titles) { titles.map { it.isNotEmpty() } }
        // Free mode: a tile just dropped keeps its new cell here until the saved one arrives, so it does not glide back and forth.
        var placed by remember { mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap()) }
        LaunchedEffect(cells) { placed = emptyMap() }
        val fixed = remember(cells, free, placed) { if (free) cells.map { placed[it.entryId]?.takeIf { _ -> it.isTopLevel } ?: it.fixedCell } else emptyList() }
        // Side by side only when there is a second group to put there.
        val side = remember(sizes, spans, breaks, columns, bands, free) {
            if (bands && !free && breaks.indices.any { it > 0 && breaks[it] }) TabletTiles.bands(sizes, spans, breaks, minOf(columns, GROUP_COLS)) else null
        }
        val folderOpening = LocalTileFeatures.current.folderOpening
        // shortcut: groups side by side keep the apps in the flow of their group; a band per group if asked for.
        val band = remember(cells, spans, breaks, columns, fixed, folderOpening, side) {
            val folder = cells.indexOfFirst { it is FolderCell && it.expanded && it.items.isNotEmpty() }
            if (folder < 0 || side != null || folderOpening != FolderOpening.Below) {
                null
            } else {
                TileGrid.placeWithBand(sizes, columns, folder, cells.count { !it.isTopLevel }, breaks, fixed, spans)
            }
        }
        val layout = side?.layout ?: band?.layout ?: remember(sizes, spans, breaks, columns, fixed) { TileGrid.place(sizes, columns, breaks, fixed, spans) }
        val currentBand by rememberUpdatedState(band)
        val gridCols = side?.columns ?: columns
        val across = rememberScrollState()
        var overview by remember { mutableStateOf(false) }
        SideEffect { if (free) actions.onLayout(cells.indices.filter { cells[it].isTopLevel }.associate { cells[it].entryId to (layout.placements[it].col to (band?.baseRow(layout.placements[it].row) ?: layout.placements[it].row)) }) }
        val headerPx = with(density) { GROUP_HEADER.toPx() }
        // Side by side all the titles are on the first row: one header moves everything down.
        // Windows Phone writes the name of the open folder above its apps: one more title row where the band starts.
        val folderTitleRow = band?.cut.takeIf { LocalStyle.current.isClassic }
        val startRows = remember(layout, breaks, folderTitleRow) { if (side != null) listOf(0) else layout.placements.filterIndexed { i, _ -> breaks[i] }.map { it.row } + listOfNotNull(folderTitleRow) }
        val shiftOf: (Int) -> Float = { row -> headerPx * startRows.count { it <= row } }
        val gridHeight = if (layout.rows == 0) 0.dp else unit * layout.rows + TileGap * (layout.rows - 1) + GROUP_HEADER * startRows.size

        val drag = remember { TileDragState() }
        // Small tiles in the same block of four tilt together when one is pressed.
        val press = remember { PressGroup() }
        // A tile pinned now (one or two new ones among those already there) drops in from above; Start that fills all at once does not.
        val known = remember { cells.map { it.key }.toMutableSet() }
        val newTop = cells.count { it.isTopLevel && it.key !in known }
        SideEffect { known.addAll(cells.map { it.key }) }
        var gridTop by remember { mutableFloatStateOf(0f) }
        val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

        // The drag handlers live as long as the grid, so they read the current values through these.
        val currentCells by rememberUpdatedState(cells)
        val currentLayout by rememberUpdatedState(layout)
        val currentActions by rememberUpdatedState(actions)
        val currentMetrics by rememberUpdatedState(unitPx to gapPx)
        val currentShift by rememberUpdatedState(shiftOf)

        // The free places the dragged tile can be dropped on, worked out again whenever the layout or the dragged tile changes.
        val draggedIndex = cells.indexOfFirst { it.key == drag.draggedKey }
        val leaders = remember(cells) { cells.map { it.isTopLevel } }
        val dropTargets = remember(sizes, spans, leaders, columns, draggedIndex, free, side, band) {
            // shortcut: no free places shown while a folder band is open (they are worked out on the flowing layout).
            if (draggedIndex < 0 || free || side != null || band != null) emptyList() else TileGrid.dropTargets(sizes, columns, draggedIndex, leaders, spans)
        }
        val currentDropTargets by rememberUpdatedState(dropTargets)

        fun rectOf(index: Int) = currentLayout.placements[index].let { placementRect(it, currentMetrics.first, currentMetrics.second, currentShift(it.row)) }

        val onDragStart: (StartCell, Offset) -> Unit = { cell, at -> drag.start(cell.key, at) }

        // Free sizes: the tile whose resize arrow is being dragged, and the size it would take, shown as a frame until it is let go.
        var stretch by remember { mutableStateOf<Pair<String, TileSpan>?>(null) }
        val onStretch: (StartCell, Offset, Boolean) -> Unit = { cell, total, done ->
            val step = currentMetrics.first + currentMetrics.second
            val span = TileSpan(
                (minOf(cell.cols, columns) + (total.x / step).roundToInt()).coerceIn(1, columns),
                (cell.rows + (total.y / step).roundToInt()).coerceIn(1, TileSpan.MAX_ROWS),
            )
            if (!done) {
                stretch = cell.key to span
            } else {
                stretch = null
                if (span.cols != minOf(cell.cols, columns) || span.rows != cell.rows) currentActions.onStretch(cell, span.cols, span.rows)
            }
        }
        val currentStretch by rememberUpdatedState(onStretch)

        val onDragBy: (Offset) -> Unit = onDragBy@{ delta ->
            val draggedKey = drag.draggedKey ?: return@onDragBy
            drag.position += delta
            val list = currentCells
            val draggedIndex = list.indexOfFirst { it.key == draggedKey }
            if (draggedIndex < 0) return@onDragBy
            val dragged = list[draggedIndex]
            val own = rectOf(draggedIndex)
            val center = drag.position + Offset(own.width / 2, own.height / 2)

            val outcome = dragOutcome(
                rects = list.indices.map(::rectOf),
                topLevel = list.map { it.isTopLevel },
                dragged = draggedIndex,
                center = center,
                canMerge = dragged is AppCell,
                drops = currentDropTargets.map { t -> placementRect(Placement(t.col, t.row, t.cols, t.rows), currentMetrics.first, currentMetrics.second, currentShift(t.row)) },
                small = list.map { it.size == TileSize.Small },
            )
            if (free) {
                // The cell nearest the corner of the tile: small tiles sit on any cell, the others on the blocks of two cells, as in Windows Phone. A tile that lands
                // on others pushes them out of the way (they flow around it when it is let go); the frame says so.
                val step = currentMetrics.first + currentMetrics.second
                val align = if (dragged.size == TileSize.Small) 1 else 2
                val col = ((drag.position.x / (step * align)).roundToInt() * align).coerceIn(0, (columns - dragged.cols).coerceAtLeast(0))
                val row = ((drag.position.y / (step * align)).roundToInt() * align).coerceIn(0, currentLayout.rows / align * align)
                val taken = list.indices.any { j ->
                    val other = currentLayout.placements[j]
                    j != draggedIndex && (list[j].isTopLevel || dragged !is FolderCell) &&
                        col < other.col + other.cols && other.col < col + dragged.cols && row < other.row + other.rows && other.row < row + dragged.rows
                }
                // A tick each time the tile snaps to another cell, so the grid can be felt without looking.
                if (drag.freeCell != null && drag.freeCell != col to row) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                drag.freeCell = col to row
                drag.bump = taken
                drag.pull = Offset(col * step, row * step) - drag.position
            }
            // What the finger rests on now: the move just made is not made again until the finger has left that place (no bouncing back and forth).
            val resting = when (outcome) {
                is DragOutcome.Reorder -> list[outcome.target].key
                is DragOutcome.Drop -> "drop:${list[currentDropTargets[outcome.target].after].key}"
                else -> null
            }
            if (resting != drag.justMovedOver) drag.justMovedOver = null
            if (resting == null || resting != drag.pendingReorder) drag.pendingReorder = null
            when (outcome) {
                DragOutcome.Nothing -> {
                    drag.pendingMerge = null
                    drag.mergeTarget = null
                }
                is DragOutcome.Hover -> {
                    // Resting on the middle of a tile: after a moment a drop makes a folder.
                    val target = list[outcome.target]
                    if (drag.pendingMerge != target.key) {
                        drag.pendingMerge = target.key
                        drag.mergeTarget = null
                    }
                }
                is DragOutcome.Reorder -> {
                    drag.pendingMerge = null
                    drag.mergeTarget = null
                    // In free mode the others stay where they are: only the cell the tile is over matters.
                    if (!free && drag.justMovedOver != resting) drag.pendingReorder = resting
                }
                is DragOutcome.Drop -> {
                    // Over a free place: the tile goes there, right after the tile that comes before it in the order.
                    drag.pendingMerge = null
                    drag.mergeTarget = null
                    if (drag.justMovedOver != resting) drag.pendingReorder = resting
                }
            }
        }

        /** Makes the move the dragged tile was resting on (see [TileDragState.pendingReorder]). */
        fun commitReorder(pending: String) {
            val list = currentCells
            val dragged = list.firstOrNull { it.key == drag.draggedKey } ?: return
            drag.justMovedOver = pending
            drag.pendingReorder = null
            if (pending.startsWith("drop:")) {
                list.firstOrNull { it.key == pending.removePrefix("drop:") }?.let { currentActions.onMoveAfter(dragged.entryId, it.entryId) }
            } else {
                list.firstOrNull { it.key == pending }?.let { currentActions.onMove(dragged.entryId, it.entryId) }
            }
        }

        val onDragEnd: () -> Unit = {
            // Let go while resting on a tile, before the moment was up: the tile goes there, as the finger meant.
            drag.pendingReorder?.let(::commitReorder)
            val draggedKey = drag.draggedKey
            val mergeKey = drag.mergeTarget
            val cell = drag.freeCell
            drag.finish()
            if (draggedKey != null && mergeKey != null) {
                val list = currentCells
                val dragged = list.firstOrNull { it.key == draggedKey }
                val onto = list.firstOrNull { it.key == mergeKey }
                if (dragged != null && onto != null) currentActions.onMerge(dragged.entryId, onto.entryId)
            } else if (draggedKey != null && cell != null) {
                val list = currentCells
                val dragged = list.firstOrNull { it.key == draggedKey }
                if (dragged != null) {
                    val now = list.indices.filter { list[it].isTopLevel }.associate { list[it].entryId to (currentLayout.placements[it].col to currentLayout.placements[it].row) }
                    // The tiles under the one that lands slide to the nearest free cell (not back to the first free place of the grid), and glide there.
                    val hit = list.indices.filter { list[it].isTopLevel && list[it].entryId != dragged.entryId }.filter { j ->
                        val at = currentLayout.placements[j]
                        at.col < cell.first + dragged.cols && cell.first < at.col + at.cols && at.row < cell.second + dragged.rows && cell.second < at.row + at.rows
                    }
                    val taken = currentLayout.placements.filterIndexed { j, _ -> j != list.indexOf(dragged) && j !in hit }.toMutableList()
                    taken += Placement(cell.first, cell.second, dragged.cols, dragged.rows)
                    val pushed = hit.sortedWith(compareBy({ currentLayout.placements[it].row }, { currentLayout.placements[it].col })).associate { j ->
                        val at = currentLayout.placements[j]
                        val to = TileGrid.nearestFree(taken, list[j].cols, list[j].rows, at.col, at.row, columns)
                        taken += Placement(to.first, to.second, list[j].cols, list[j].rows)
                        list[j].entryId to to
                    }
                    // Places are kept without the rows of an open folder.
                    fun base(at: Pair<Int, Int>) = at.first to (currentBand?.baseRow(at.second) ?: at.second)
                    val kept = (now + pushed).mapValues { base(it.value) }
                    val to = base(cell)
                    placed = kept + (dragged.entryId to to)
                    currentActions.onPlace(dragged.entryId, to.first, to.second, kept)
                }
            }
        }

        // Resting on a tile (or a free place) for a moment moves the dragged tile there.
        LaunchedEffect(drag.pendingReorder) {
            val pending = drag.pendingReorder ?: return@LaunchedEffect
            delay(REORDER_DWELL_MS)
            commitReorder(pending)
        }

        // Holding a tile on the middle of another one arms the folder drop.
        LaunchedEffect(drag.pendingMerge) {
            val pending = drag.pendingMerge ?: return@LaunchedEffect
            delay(MERGE_HOVER_MS)
            drag.mergeTarget = pending
        }

        // Dragging near the top or bottom edge scrolls Start.
        LaunchedEffect(drag.draggedKey) {
            if (drag.draggedKey == null) return@LaunchedEffect
            val edge = with(density) { 96.dp.toPx() }
            val topInset = with(density) { 72.dp.toPx() }
            val maxStep = with(density) { 14.dp.toPx() }
            // The edit bar covers the bottom: the tile is at the edge when it reaches the bar, not the end of the screen.
            val bottom = screenHeightPx - with(density) { bottomRoom.toPx() }
            while (true) {
                withFrameNanos { }
                val key = drag.draggedKey ?: break
                val index = currentCells.indexOfFirst { it.key == key }
                if (index < 0) break
                val centerY = gridTop + drag.position.y + rectOf(index).height / 2
                // Slow at the start of the edge and faster towards the end of it, so a tile can be stopped where it is wanted.
                fun ramp(depth: Float) = depth.coerceIn(0f, 1f).let { it * it }
                val step = when {
                    centerY < topInset + edge -> -maxStep * ramp((topInset + edge - centerY) / edge)
                    centerY > bottom - edge -> maxStep * ramp((centerY - (bottom - edge)) / edge)
                    else -> 0f
                }
                if (step != 0f) {
                    val consumed = scrollState.scrollBy(step)
                    drag.position += Offset(0f, consumed)
                    // The grid moved under the finger: what it rests on is worked out again, though the finger did not move.
                    if (consumed != 0f) onDragBy(Offset.Zero)
                }
                // Groups side by side: near the left or right edge the other groups come in.
                val x = drag.position.x + rectOf(index).width / 2 - across.value
                val width = constraints.maxWidth.toFloat()
                val sideStep = when {
                    across.maxValue == 0 || across.maxValue == Int.MAX_VALUE -> 0f
                    x < edge -> -maxStep * ((edge - x) / edge).coerceIn(0f, 1f)
                    x > width - edge -> maxStep * ((x - width + edge) / edge).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (sideStep != 0f) {
                    val consumed = across.scrollBy(sideStep)
                    drag.position += Offset(consumed, 0f)
                    if (consumed != 0f) onDragBy(Offset.Zero)
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .then(
                    if (side == null) {
                        Modifier
                    } else {
                        Modifier.pinchOut { overview = true }.horizontalScroll(across).width(unit * gridCols + TileGap * (gridCols - 1))
                    },
                )
                .height(gridHeight)
                .onGloballyPositioned { gridTop = it.positionInRoot().y },
        ) {
            val topLevel = cells.filter { it.isTopLevel }.map { it.entryId }
            // While a tile is being dragged, the free places it can be dropped on show as empty outlines.
            val outline = LocalMetroColors.current.foreground.copy(alpha = 0.35f)
            val dropStyle = LocalStyle.current
            dropTargets.forEach { t ->
                val r = placementRect(Placement(t.col, t.row, t.cols, t.rows), unitPx, gapPx, shiftOf(t.row))
                Box(
                    Modifier
                        .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                        .testTag("drop:${t.col}:${t.row}")
                        // A dashed line and "Pin here" where the tile can land (the smallest places have room for the line only).
                        .drawBehind {
                            val shape = if (t.cols == 1) dropStyle.smallTileShape else dropStyle.tileShape
                            drawOutline(shape.createOutline(size, layoutDirection, this), outline, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (t.cols >= 2) MetroText(stringResource(R.string.edit_pin_here), size = MetroType.Note, color = outline, maxLines = 1)
                }
            }
            // Free mode: where the tile lands if it is let go now.
            val landing = drag.freeCell
            val draggedCell = cells.firstOrNull { it.key == drag.draggedKey }
            if (free && landing != null && draggedCell != null) {
                val r = placementRect(Placement(landing.first, landing.second, draggedCell.cols, draggedCell.rows), unitPx, gapPx)
                Box(
                    Modifier
                        .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                        .testTag("free:${landing.first}:${landing.second}")
                        .border(3.dp, if (drag.bump) LocalAccent.current else LocalMetroColors.current.foreground.copy(alpha = 0.7f), if (draggedCell.size == TileSize.Small) dropStyle.smallTileShape else dropStyle.tileShape),
                )
            }
            // Free sizes: the size the tile takes if the arrow is let go now.
            stretch?.let { (key, span) ->
                val at = cells.indexOfFirst { it.key == key }
                if (at < 0) return@let
                val p = layout.placements[at]
                val r = placementRect(Placement(minOf(p.col, gridCols - span.cols), p.row, span.cols, span.rows), unitPx, gapPx, shiftOf(p.row))
                Box(
                    Modifier
                        .zIndex(2f)
                        .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                        .testTag("stretch:${span.cols}:${span.rows}")
                        .border(3.dp, LocalAccent.current, dropStyle.tileShape),
                )
            }
            if (side != null) {
                SideTitles(cells, titles, side.starts, unitPx + gapPx, headerPx, gridCols, { overview = true }, actions.onMoveGroup.takeIf { !readOnly })
                if (overview) {
                    val scope = rememberCoroutineScope()
                    GroupOverview(cells, titles, side.starts.map { it.coerceAtMost(gridCols) }, { overview = false }) { col ->
                        overview = false
                        scope.launch { across.animateScrollTo((col * (unitPx + gapPx)).roundToInt()) }
                    }
                }
            } else titles.forEachIndexed { index, title ->
                if (title.isNotEmpty()) {
                    val row = layout.placements[index].row
                    val top = (unitPx + gapPx) * row + shiftOf(row) - headerPx
                    MetroText(
                        // Windows Phone writes the name of a group in lower case.
                        if (LocalStyle.current.isClassic) title.lowercase() else title, size = 18.sp, maxLines = 1, color = LocalMetroColors.current.foreground.copy(alpha = 0.9f),
                        modifier = Modifier
                            .offset { IntOffset(0, top.roundToInt()) }
                            .height(GROUP_HEADER)
                            .fillMaxWidth()
                            .wrapContentHeight(Alignment.Bottom)
                            .padding(start = 4.dp, bottom = 6.dp)
                            .semantics { heading() }
                            .testTag("group:$title"),
                    )
                }
            }
            val openFolder = cells.firstOrNull { it is FolderCell && it.expanded } as? FolderCell
            if (folderTitleRow != null && openFolder != null) {
                val top = (unitPx + gapPx) * folderTitleRow + shiftOf(folderTitleRow) - headerPx
                MetroText(
                    openFolder.folder.name.ifBlank { stringResource(R.string.folder_default_name) }, size = 18.sp, maxLines = 1,
                    color = LocalMetroColors.current.foreground.copy(alpha = 0.9f),
                    modifier = Modifier
                        // A touch target of 48 dp: it reaches 8 dp up into the gap above the title.
                        .offset { IntOffset(0, (top - 8.dp.toPx()).roundToInt()) }
                        .height(GROUP_HEADER + 8.dp)
                        .fillMaxWidth()
                        .then(if (readOnly) Modifier else Modifier.metroPress(onClick = { currentActions.onRename(openFolder) }))
                        .wrapContentHeight(Alignment.Bottom)
                        .padding(start = 4.dp, bottom = 6.dp)
                        .testTag("folder:title"),
                )
            }
            // The apps of a folder that was just closed fold back into it: a ghost of each, drawn until it has arrived.
            var ghosts by remember { mutableStateOf(emptyList<FolderGhost>()) }
            val folderAnimation = LocalTileFeatures.current.folderAnimation
            fun slotOf(p: Placement) = IntOffset(((unitPx + gapPx) * p.col).roundToInt(), ((unitPx + gapPx) * p.row + shiftOf(p.row)).roundToInt())
            cells.forEachIndexed { index, cell ->
                key(cell.key) {
                    val at = topLevel.indexOf(cell.entryId).takeIf { cell.isTopLevel } ?: -1
                    val folderIndex = (cell as? AppCell)?.folderId?.let { id -> cells.indexOfFirst { it is FolderCell && it.folder.id == id } } ?: -1
                    PositionedTile(
                        cell, index, layout.placements[index], unit, TileGap, live,
                        badge = when (cell) {
                            is AppCell -> NotificationHub.badgeOf(badges, cell.item.packageName, cell.item.id)
                            is FolderCell -> cell.items.sumOf { NotificationHub.badgeOf(badges, it.packageName, it.id) }
                        },
                        // The faces of a mini app (see MiniTiles) are under the id of its stock app: they come after what the notifications say.
                        cards = (cell as? AppCell)?.let { peeks[it.item.packageName].orEmpty().ifEmpty { peeks[it.item.id].orEmpty() } }.orEmpty(),
                        hasBackground = hasBackground,
                        enterToken, exitRequest, editingKey, drag, actions,
                        onDragStart, onDragBy, onDragEnd, readOnly, pickedKeys,
                        previousId = topLevel.getOrNull(at - 1).takeIf { at > 0 },
                        nextId = topLevel.getOrNull(at + 1).takeIf { at >= 0 },
                        extraY = shiftOf(layout.placements[index].row),
                        origin = folderIndex.takeIf { it >= 0 }?.let { slotOf(layout.placements[it]) },
                        childOrder = if (folderIndex >= 0) index - folderIndex else 0,
                        onChildGone = { ghost -> if (cell is AppCell) ghosts = ghosts + ghost.copy(folderId = cell.folderId.orEmpty()) },
                        topRow = { (scrollState.value / (unitPx + gapPx)).toInt() },
                        onStretch = { c, total, done -> currentStretch(c, total, done) },
                        press = press,
                        fresh = newTop in 1..2 && cell.isTopLevel && cell.key !in known,
                        freshScroll = scrollState,
                        onRemoved = { ghost -> ghosts = ghosts + ghost },
                    )
                }
            }
            ghosts.forEach { ghost ->
                key(ghost.id) {
                    val folder = cells.indexOfFirst { it is FolderCell && it.folder.id == ghost.folderId }
                    if (ghost.folderId.isEmpty()) {
                        // A removed tile: it shrinks away in place.
                        FolderGhostTile(ghost, ghost.from) { ghosts = ghosts - ghost }
                    } else if (folder < 0) {
                        SideEffect { ghosts = ghosts - ghost }
                    } else {
                        val to = when (folderAnimation) {
                            FolderAnimation.Slide -> ghost.from - IntOffset(0, ghost.size.height)
                            FolderAnimation.Fade -> ghost.from
                            else -> slotOf(layout.placements[folder])
                        }
                        FolderGhostTile(ghost, to, shrink = folderAnimation == FolderAnimation.Bloom) { ghosts = ghosts - ghost }
                    }
                }
            }
        }
    }
}

/** An app of a folder that just left, at [from] and of [size], on its way back into the folder [folderId]. */
@Immutable
data class FolderGhost(val id: String, val folderId: String, val from: IntOffset, val size: IntSize, val color: Color = Color.Unspecified, val shape: androidx.compose.ui.graphics.Shape = androidx.compose.ui.graphics.RectangleShape)

/** The square of an app folding back into its folder: it shrinks and fades as it slides to the place of the folder, then calls [onDone]. */
@Composable
private fun FolderGhostTile(ghost: FolderGhost, to: IntOffset, shrink: Boolean = true, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val currentDone by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        progress.animateTo(1f, metroTween(durationMillis = FOLD_MS, easing = Motion.Accelerate))
        currentDone()
    }
    val density = LocalDensity.current
    Box(
        Modifier
            // Under the tiles that slide up into its place, and gone before they have arrived.
            .zIndex(-1f)
            .offset { IntOffset(ghost.from.x + ((to.x - ghost.from.x) * progress.value).roundToInt(), ghost.from.y + ((to.y - ghost.from.y) * progress.value).roundToInt()) }
            .size(with(density) { ghost.size.width.toDp() }, with(density) { ghost.size.height.toDp() })
            .graphicsLayer {
                val scale = if (shrink) 1f - (1f - BLOOM_FROM) * progress.value else 1f
                scaleX = scale
                scaleY = scale
                alpha = (1f - 1.6f * progress.value).coerceAtLeast(0f)
            }
            .background(if (ghost.color.isSpecified) ghost.color.copy(alpha = ghost.color.alpha * 0.5f) else LocalMetroColors.current.tileColor(0, LocalAccent.current), ghost.shape),
    )
}

private const val BLOOM_FROM = 0.4f
private const val BLOOM_STEP_MS = 45L
private const val FOLD_MS = 220

/** What dropping the dragged tile right now would do, given where its centre is. */
internal sealed interface DragOutcome {
    data object Nothing : DragOutcome

    /** Over the edge of tile [target]: the dragged tile takes its place. */
    data class Reorder(val target: Int) : DragOutcome

    /** On the middle of tile [target]: held there for a moment, a drop makes a folder. */
    data class Hover(val target: Int) : DragOutcome

    /** In the free place [target] (an index into the places given): the tile goes there. */
    data class Drop(val target: Int) : DragOutcome
}

/**
 * [rects] are the tiles' rectangles, [topLevel] says which of them can be a target (the apps of an
 * open folder cannot), [dragged] is the index of the tile being dragged and [center] its centre.
 */
internal fun dragOutcome(
    rects: List<Rect>,
    topLevel: List<Boolean>,
    dragged: Int,
    center: Offset,
    canMerge: Boolean,
    /** The free places the tile can be dropped on, as rectangles. */
    drops: List<Rect> = emptyList(),
    /** Which tiles are small: their middle is a smaller target for a folder, so small tiles can be put side by side. */
    small: List<Boolean> = emptyList(),
): DragOutcome {
    val target = rects.indices.firstOrNull { it != dragged && topLevel[it] && rects[it].contains(center) }
        ?: return drops.indexOfFirst { it.contains(center) }.takeIf { it >= 0 }?.let { DragOutcome.Drop(it) } ?: DragOutcome.Nothing
    val rect = rects[target]
    val inset = if (small.getOrNull(target) == true) SMALL_CORE_INSET else MERGE_CORE_INSET
    val core = rect.deflate(min(rect.width, rect.height) * inset)
    return if (canMerge && core.contains(center)) DragOutcome.Hover(target) else DragOutcome.Reorder(target)
}

/** How much of each side of a tile is the edge, where a drag reorders, as opposed to the core, where it makes a folder. */
private const val MERGE_CORE_INSET = 0.22f

/** On a small tile the middle that makes a folder is smaller: the rest reorders, so small tiles go side by side without a folder. */
private const val SMALL_CORE_INSET = 0.32f
private const val MERGE_HOVER_MS = 320L

/** How long the dragged tile rests on another one, or on a free place, before it takes it. */
private const val REORDER_DWELL_MS = 140L

/** The space between tiles: Windows Phone's 6 px at 480 px wide, in proportion to the width in Classic; the other looks keep theirs. */
private fun gridGap(style: com.metrowin.launcher.ui.theme.MetroStyle, spacing: Float, width: Dp): Dp =
    (if (style.isClassic) width * 0.0125f else style.tileGap) * spacing

/** Slides to its place in the grid when tiles are resized, pinned, unpinned or moved around it. */
@Composable
private fun PositionedTile(
    cell: StartCell,
    index: Int,
    placement: Placement,
    unit: Dp,
    gap: Dp,
    live: LiveTileData,
    /** The notifications of this tile (of a folder, of its apps) and its cards: only what this tile shows, so the others do not recompose when one badge changes. */
    badge: Int,
    cards: List<LiveCard>,
    hasBackground: Boolean,
    enterToken: Int,
    exitRequest: ExitRequest?,
    editingKey: String?,
    drag: TileDragState,
    actions: StartActions,
    onDragStart: (StartCell, Offset) -> Unit,
    onDragBy: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    readOnly: Boolean,
    pickedKeys: Set<String>?,
    /** The tiles either side of this one, for the "move earlier" and "move later" actions of TalkBack. */
    previousId: String? = null,
    nextId: String? = null,
    /** How far down the row of this tile is pushed by the titles of the groups above it, in pixels. */
    extraY: Float = 0f,
    /** For an app of an open folder: where its folder is, which it comes out of; and its place among the apps, to come out one after the other. */
    origin: IntOffset? = null,
    childOrder: Int = 0,
    /** Called when an app of a folder goes away (the folder was closed), to fold it back into the folder. */
    onChildGone: (FolderGhost) -> Unit = {},
    /** The first row in view, so that coming back to a scrolled Start the tiles turn in from the top of the screen, not from the top of the page. */
    topRow: () -> Int = { 0 },
    /** The press shared by the small tiles of one block of four. */
    press: PressGroup? = null,
    /** The tile was just pinned: it drops in from above. */
    fresh: Boolean = false,
    freshScroll: ScrollState? = null,
    /** Called when the tile leaves because its remove button was pressed, to shrink it away where it stood. */
    onRemoved: (FolderGhost) -> Unit = {},
    /** Free sizes: how far the resize arrow has been dragged, and whether it was let go. */
    onStretch: (StartCell, Offset, Boolean) -> Unit = { _, _, _ -> },
) {
    val density = LocalDensity.current
    val reduced = LocalReduceMotion.current
    val highContrast = LocalHighContrast.current
    val style = LocalStyle.current
    val TileGap = gap
    val colors = LocalMetroColors.current
    val currentActions by rememberUpdatedState(actions)
    val currentCell by rememberUpdatedState(cell)
    // The tile lifts under the finger with a short tick.
    val dragFeedback by rememberUpdatedState(LocalTapFeedback.current)
    val step = unit + TileGap
    val slot = with(density) { IntOffset((step * placement.col).roundToPx(), (step * placement.row).roundToPx() + extraY.roundToInt()) }
    // Windows Phone never bounces: in Classic a tile changes size and place on the exponential curve.
    val resizing: androidx.compose.animation.core.AnimationSpec<Dp> = if (style.isClassic) metroTween(TILE_MOVE_MS, easing = Motion.ExpoOut) else spring(stiffness = Spring.StiffnessLow)
    val width by animateDpAsState(unit * placement.cols + TileGap * (placement.cols - 1), resizing, label = "tileWidth")
    val height by animateDpAsState(unit * placement.rows + TileGap * (placement.rows - 1), resizing, label = "tileHeight")

    val dragging = drag.draggedKey == cell.key
    // A tile more than a screenful away from the view does nothing by itself (no turning, no photo cycle) until it is near again.
    val rowsInView = ceil(LocalConfiguration.current.screenHeightDp / step.value).toInt() + 1
    val near by remember(placement, rowsInView) {
        derivedStateOf { val top = topRow(); placement.row + placement.rows > top - rowsInView && placement.row < top + 2 * rowsInView }
    }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val folderAnimation = LocalTileFeatures.current.folderAnimation
    val heightPx = with(density) { height.roundToPx() }
    val position = remember {
        val start = when (folderAnimation) {
            FolderAnimation.Bloom -> origin
            FolderAnimation.Slide -> origin?.let { slot - IntOffset(0, heightPx) }
            FolderAnimation.Fade, FolderAnimation.Instant -> null
        }
        Animatable(start ?: slot, IntOffset.VectorConverter)
    }
    // An app of a folder grows out of the folder, one after the other; the others have nothing of this.
    val bloom = remember { Animatable(if (origin != null && !reduced && folderAnimation != FolderAnimation.Instant) 0f else 1f) }
    LaunchedEffect(bloom) {
        if (bloom.value >= 1f) return@LaunchedEffect
        if (folderAnimation != FolderAnimation.Fade) delay(childOrder.coerceAtLeast(0) * BLOOM_STEP_MS)
        bloom.animateTo(1f, if (style.isClassic) metroTween(TILE_MOVE_MS, easing = Motion.ExpoOut) else spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
    }
    if (origin != null) {
        val currentGone by rememberUpdatedState(onChildGone)
        val key = cell.key
        DisposableEffect(Unit) {
            onDispose { if (!reduced && folderAnimation != FolderAnimation.Instant) currentGone(FolderGhost(key, "", position.value, with(density) { IntSize(width.roundToPx(), height.roundToPx()) })) }
        }
    }
    var wasDragging by remember { mutableStateOf(false) }
    LaunchedEffect(slot, dragging) {
        if (dragging) {
            wasDragging = true
        } else {
            // After a drop the tile glides from where it was let go to its place.
            if (wasDragging) {
                wasDragging = false
                position.snapTo(drag.position.round())
            }
            // While another tile is carried the ones that make room give way with a soft bounce.
            val aside = !reduced && drag.draggedKey != null
            position.animateTo(slot, if (style.isClassic) metroTween(TILE_MOVE_MS, easing = Motion.ExpoOut) else spring(dampingRatio = if (origin != null) 0.8f else if (aside) 0.6f else 0.85f, stiffness = if (origin != null || aside) Spring.StiffnessMediumLow else Spring.StiffnessLow))
        }
    }

    // 1 = turned away, 0 = facing the screen. A new token makes a new Animatable that starts turned away:
    // resetting an existing one from an effect would only happen after the frame that shows the tiles in place.
    val drop = remember { Animatable(if (fresh && !reduced && origin == null) 1f else 0f) }
    // A tile just pinned outside the view brings Start to itself.
    val pinned = remember { fresh }
    LaunchedEffect(Unit) {
        if (!pinned || freshScroll == null) return@LaunchedEffect
        val bottom = slot.y + with(density) { height.roundToPx() }
        if (slot.y < freshScroll.value || bottom > freshScroll.value + freshScroll.viewportSize) {
            freshScroll.animateScrollTo((slot.y - with(density) { (unit * 2).roundToPx() }).coerceAtLeast(0))
        }
    }
    LaunchedEffect(drop) {
        if (drop.value > 0f) drop.animateTo(0f, if (style.isClassic) metroTween(TILE_MOVE_MS, easing = Motion.ExpoOut) else spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
    }
    // A tile just pinned skips the turn-in: it drops in instead.
    val away = remember(enterToken) { Animatable(if (origin != null || drop.value > 0f) 0f else 1f) }
    val leaving by rememberUpdatedState(exitRequest != null)
    LaunchedEffect(away) {
        if (origin != null || away.value == 0f && drop.value > 0f) return@LaunchedEffect
        // Reduced motion: every tile fades in at once, quickly.
        val original = MotionStyle.original
        val inView = placement.copy(row = (placement.row - topRow()).coerceAtLeast(0))
        // In the original turnstile the wave runs across the grid on a slant; the tile just left comes first.
        if (!reduced && drag.launched != cell.key) delay(if (original) LaunchPlans.inDelay(inView.row / 2) + inView.col / 2 * SLANT_MS else entryDelay(inView, index))
        // An app was touched while this tile still waited for its turn to come in: the entrance must not start now and take the tile back from the exit.
        if (leaving) return@LaunchedEffect
        if (original) {
            away.animateTo(0f, metroTween(durationMillis = LaunchPlans.ORIGINAL_IN_MS, easing = Motion.ExpoOut))
        } else {
            away.animateTo(0f, metroTween(durationMillis = if (reduced) REDUCED_FADE_MS else 420, easing = Motion.Decelerate))
        }
    }
    LaunchedEffect(exitRequest, away) {
        if (exitRequest == null) return@LaunchedEffect
        if (exitRequest.key == cell.key) drag.launched = cell.key
        if (MotionStyle.original) {
            // The rows turn away from the top, the tapped tile last.
            delay(LaunchPlans.outDelay(placement.row / 2, exitRequest.key == cell.key))
            away.animateTo(1f, metroTween(durationMillis = LaunchPlans.ORIGINAL_OUT_MS, easing = Motion.ExpoIn))
            return@LaunchedEffect
        }
        if (!reduced) delay(if (exitRequest.key == cell.key) TAPPED_EXIT_DELAY_MS else exitDelay(placement))
        away.animateTo(1f, metroTween(durationMillis = if (reduced) REDUCED_FADE_MS else 240, easing = Motion.Accelerate))
    }

    val selected = editingKey == cell.key
    // While tiles are being picked for a folder, the ones not picked step back a little and the picked ones stay.
    val picking = pickedKeys != null && cell.isTopLevel
    val picked = picking && cell.entryId in pickedKeys!!
    val editScale by animateFloatAsState(
        targetValue = if ((editingKey != null && !selected) || (picking && !picked)) 0.88f else 1f,
        animationSpec = if (style.isClassic) metroTween(200, easing = Motion.ExpoOut) else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "editScale",
    )
    // The grid pulls the dragged tile towards the cell it would land on: it glides there instead of jumping when the cell changes.
    val pull by animateOffsetAsState(if (dragging) drag.pull else Offset.Zero, spring(stiffness = Spring.StiffnessMedium), label = "pull")
    val lift by animateFloatAsState(if (dragging) 1.07f else 1f, if (style.isClassic) metroTween(150, easing = Motion.ExpoOut) else spring(stiffness = Spring.StiffnessMedium), label = "lift")
    val armedForFolder = drag.mergeTarget == cell.key
    // Edit mode: the tiles that stepped back breathe, a little.
    val breath = remember { Animatable(0f) }
    val breathing = editingKey != null && !selected && !reduced
    LaunchedEffect(breathing) {
        if (!breathing) {
            breath.snapTo(0f)
            return@LaunchedEffect
        }
        delay(index * 90L % 700L)
        while (true) {
            breath.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
            breath.animateTo(0f, tween(1500, easing = FastOutSlowInEasing))
        }
    }
    // Small tiles of a block of four tilt together: which block, and which of the four this is.
    val grouped = press != null && cell.size == TileSize.Small && cell.isTopLevel
    val block = placement.row / 2 * 16 + placement.col / 2
    val scope = rememberCoroutineScope()
    val tiltMax = if (reduced || !style.isClassic) 0f else TILT_MAX * LocalTiltStrength.current

    // The built-in apps are transparent over a Start background photo, the others keep the accent.
    // A tile the user gave a color keeps it, with white ink, over the photo too.
    val ownColor = when (cell) {
        is AppCell -> cell.tile.color
        is FolderCell -> cell.folder.color
    }
    val glass = LocalTileFeatures.current.glassIcons && cell is AppCell && cell.item.glyph == null && cell.item.data == null
    val photoWindow = LocalPhotoWindow.current
    val inside = photoWindow != null
    val transparent = (glass || inside || hasBackground && cell is AppCell && cell.item.glyph != null) && !highContrast && ownColor == 0
    val iconColor = if (!glass && !inside && (LocalTileFeatures.current.iconColors || LocalTileFeatures.current.largeIcons) && cell is AppCell && ownColor == 0 && cell.item.glyph == null && cell.item.data == null) {
        rememberIconTileColor(cell.item)
    } else {
        null
    }
    // An info tile that follows what it says (a low battery, rain, the night) takes the colour of that, unless the user gave it one.
    val infoTint = if (ownColor == 0 && cell is AppCell && cell.item.data is TileData.Info) InfoTileState.tint(cell.item.id) else null
    val tileColor = when {
        ownColor != 0 -> Color(ownColor)
        infoTint != null -> Color(infoTint)
        iconColor != null -> iconColor
        // A window onto the photo: nothing of its own (the photo brings its own light shade).
        transparent -> if (inside) Color.Transparent else Color.Black.copy(alpha = 0.12f)
        else -> colors.tileColor(index, LocalAccent.current)
    }.let { if (hasBackground && !transparent) it.copy(alpha = it.alpha * LocalTileFeatures.current.tileOpacity / 100f) else it }
    val shape = style.tileShapeFor(cell.size)
    // Removed with its button: a ghost of it shrinks and fades where it stood while the others slide into the gap.
    val currentRemoved by rememberUpdatedState(onRemoved)
    val lastColor by rememberUpdatedState(tileColor)
    DisposableEffect(Unit) {
        onDispose {
            if (!reduced && origin == null && drag.removing == cell.key) {
                drag.removing = null
                currentRemoved(FolderGhost(cell.key, "", position.value, with(density) { IntSize(width.roundToPx(), height.roundToPx()) }, lastColor, shape))
            }
        }
    }

    Box(
        Modifier
            .zIndex(if (dragging) 1f else 0f)
            .offset { if (dragging) (drag.position + pull * MAGNET).round() else position.value }
            .size(width, height)
            // After the offset: the semantics (and so TalkBack and the tests) must be where the tile really is.
            .testTag("tile:${cell.key}")
            .tileSemantics(cell, badge, live, cards, actions, previousId, nextId, readOnly, if (picking) picked else null)
            .onGloballyPositioned { coordinates = it }
            .screenTurnstile(reduced) { away.value }
            .graphicsLayer {
                val grow = if (folderAnimation != FolderAnimation.Bloom) 1f else BLOOM_FROM + (1f - BLOOM_FROM) * bloom.value.coerceIn(0f, 1f)
                // Windows Phone's receded tiles drift slowly, each its own way; the other looks breathe.
                val scale = editScale * lift * grow * (if (armedForFolder) 1.06f else 1f) * (if (style.isClassic) 1f else 1f + 0.02f * breath.value)
                if (style.isClassic && breath.value != 0f) {
                    translationX = breath.value * kotlin.math.cos(index * 2.4f) * EDIT_DRIFT.toPx()
                    translationY = breath.value * kotlin.math.sin(index * 2.4f) * EDIT_DRIFT.toPx()
                }
                scaleX = scale
                scaleY = scale
                // A tile in the hand is a little see-through (it grows with [lift]).
                alpha *= bloom.value.coerceIn(0f, 1f) * (if (dragging) 0.85f else 1f)
                // The tiles that stepped back in edit mode are dimmer too.
                if (style.isClassic) alpha *= (1f - (1f - editScale) * 2.5f).coerceIn(0f, 1f)
                // A tile just pinned falls from above, fading in as it comes.
                if (drop.value != 0f) {
                    translationY = -drop.value * size.height * 2f
                    alpha *= (1f - 1.5f * drop.value).coerceIn(0f, 1f)
                }
            }
            .then(if (grouped) Modifier.groupTilt(press!!, block, placement.col % 2, placement.row % 2, with(density) { TileGap.toPx() }) else Modifier)
            .metroPress(
                onClick = {
                    coordinates?.takeIf { it.isAttached }?.let { currentActions.onTileBounds(it.boundsInWindow()) }
                    currentActions.onClick(currentCell)
                },
                onLongClick = if (readOnly) null else ({ currentActions.onLongClick(currentCell) }),
                enabled = exitRequest == null,
                grouped = grouped,
                onPressAt = if (grouped) { at, tileSize ->
                    if (at != null) {
                        // Where the finger is across the whole block of four: this tile is one of its quarters.
                        val gapPx = with(density) { TileGap.toPx() }
                        val blockW = tileSize.width * 2 + gapPx
                        val blockH = tileSize.height * 2 + gapPx
                        val dx = (((placement.col % 2) * (tileSize.width + gapPx) + at.x) / blockW * 2f - 1f).coerceIn(-1f, 1f)
                        val dy = (((placement.row % 2) * (tileSize.height + gapPx) + at.y) / blockH * 2f - 1f).coerceIn(-1f, 1f)
                        scope.launch { press!!.press(block, dx, dy, tiltMax, 0.95f) }
                    } else {
                        scope.launch { press!!.release() }
                    }
                } else null,
            )
            .then(
                if (cell.isTopLevel && !readOnly && pickedKeys == null) {
                    Modifier.pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragFeedback()
                                val at = position.value
                                onDragStart(currentCell, Offset(at.x.toFloat(), at.y.toFloat()))
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                onDragBy(amount)
                            },
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragEnd,
                        )
                    }
                } else {
                    Modifier
                },
            )
            .tileSurface(tileColor, shape, classicColor = tileColor)
            .then(if (armedForFolder) Modifier.border(3.dp, colors.tileContent, shape) else Modifier)
            .then(if (highContrast) Modifier.border(HIGH_CONTRAST_FRAME, TileWhite, shape) else Modifier)
            .clipToBounds(),
    ) {
        if (photoWindow != null && !highContrast && ownColor == 0) PhotoSlice(photoWindow) { coordinates }
        // In Modern Droid the tiles take the containers in turn, each with its own ink.
        CompositionLocalProvider(
            LocalTileNear provides near,
            LocalMetroColors provides colors.onTile(
                when {
                    // Modern Droid is a solid tile that can be pale (a color of the user, an icon color): its ink follows it.
                    ownColor != 0 || iconColor != null -> if (LocalStyle.current.kind == ThemeStyle.Droid) ColorMath.inkOn(tileColor.copy(alpha = 1f)) else TileWhite
                    transparent -> colors.tileContent
                    else -> colors.tileInk(index)
                },
            ),
        ) {
            when (cell) {
                is AppCell -> TileFace(
                    cell.item, cell.size, width, height, live,
                    seed = cell.key.hashCode(), notifications = badge,
                    style = cell.tile.style, cards = cards,
                    interactive = editingKey == null, onLongClick = { currentActions.onLongClick(currentCell) },
                    onCounterStep = { delta -> currentActions.onCounterStep(cell.item.id, delta) },
                )
                is FolderCell -> FolderFace(
                    cell.folder, cell.items, cell.expanded, cell.size, width, height,
                    notifications = badge,
                )
            }
        }
        if (picked) PickMark(Modifier.align(Alignment.TopEnd))
        if (selected) {
            // On a small tile the four buttons would overlap: they shrink, and on the smallest the color and rename ones
            // are left out (the size and the style are in the edit bar).
            val shortSide = minOf(width, height)
            val diameter = if (shortSide < COMPACT_TILE) 26.dp else 34.dp
            val edgePad = if (shortSide < COMPACT_TILE) 3.dp else 6.dp
            val corners = shortSide >= TINY_TILE
            EditButton(
                EditButtonKind.Remove, diameter,
                onClick = { drag.removing = cell.key; currentActions.onUnpin(currentCell) },
                modifier = Modifier.align(Alignment.TopEnd).padding(edgePad),
            )
            if (cell.isTopLevel) {
                EditButton(
                    EditButtonKind.Resize, diameter,
                    onClick = { currentActions.onResize(currentCell) },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(edgePad).then(
                        if (!ExtraOptions.freeSizes) Modifier else Modifier.pointerInput(Unit) {
                            var total = Offset.Zero
                            var from = currentCell
                            detectDragGestures(
                                onDragStart = { total = Offset.Zero; from = currentCell },
                                onDrag = { change, amount -> change.consume(); total += amount; onStretch(from, total, false) },
                                onDragEnd = { onStretch(from, total, true) },
                                onDragCancel = { onStretch(from, Offset.Zero, true) },
                            )
                        },
                    ),
                )
            }
            if (cell.isTopLevel && corners) {
                EditButton(
                    EditButtonKind.Color, diameter,
                    onClick = { currentActions.onColor(currentCell) },
                    modifier = Modifier.align(Alignment.BottomStart).padding(edgePad).testTag("tile:color"),
                )
            }
            if (corners && cell is FolderCell) {
                EditButton(
                    EditButtonKind.Rename, diameter,
                    onClick = { (currentCell as? FolderCell)?.let(currentActions.onRename) },
                    modifier = Modifier.align(Alignment.TopStart).padding(edgePad),
                )
            } else if (corners && cell is AppCell && !cell.hasContentToEdit && currentActions.onSideBySide != null && MultiWindow.component(cell.item) != null) {
                EditButton(
                    EditButtonKind.SideBySide, diameter,
                    onClick = { currentActions.onSideBySide?.invoke(currentCell) },
                    modifier = Modifier.align(Alignment.TopStart).padding(edgePad).testTag("tile:side"),
                )
            } else if (corners && cell is AppCell && cell.hasContentToEdit) {
                EditButton(
                    EditButtonKind.Rename, diameter,
                    onClick = { currentActions.onEditContent(currentCell) },
                    modifier = Modifier.align(Alignment.TopStart).padding(edgePad).testTag("tile:edit"),
                )
            }
        }
    }
}

/** The mark of a tile that is picked for a folder: a white frame and a check in a circle in the corner. */
@Composable
private fun PickMark(modifier: Modifier = Modifier) {
    val ink = LocalMetroColors.current.tileContent
    val check = if (ColorMath.luminance(ink.toArgbInt()) > 0.5f) Color(0xFF111111) else Color.White
    Box(Modifier.fillMaxSize().border(3.dp, ink).testTag("picked"))
    Box(
        modifier.padding(6.dp).size(30.dp).clip(CircleShape).background(ink),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val stroke = 3.dp.toPx()
            val tint = check
            drawLine(tint, Offset(size.width * 0.12f, size.height * 0.55f), Offset(size.width * 0.4f, size.height * 0.85f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(size.width * 0.4f, size.height * 0.85f), Offset(size.width * 0.9f, size.height * 0.2f), stroke, StrokeCap.Round)
        }
    }
}

/** Top rows come in first, left before right, with a little spread so it never looks mechanical. */
private fun entryDelay(placement: Placement, index: Int): Long {
    val ripple = (placement.row / 2) * 55L + (placement.col / 2) * 35L
    return (ripple + (index * 37 % 40)).coerceAtMost(MAX_ENTRY_DELAY_MS)
}

private fun exitDelay(placement: Placement): Long =
    ((placement.row / 2) * 18L + (placement.col / 2) * 10L).coerceAtMost(120L)

private const val MAX_ENTRY_DELAY_MS = 450L
/** Short sides under which the edit buttons shrink, and the smallest under which only remove and resize stay. */
private val COMPACT_TILE = 100.dp
private val TINY_TILE = 60.dp
private const val REDUCED_FADE_MS = 120
private const val TILE_MOVE_MS = 300
private const val SLANT_MS = 15L
private val HIGH_CONTRAST_FRAME = 2.dp

/**
 * What TalkBack knows about a tile besides its text: how many notifications it has (or, for a folder, how many apps),
 * and what can be done to it without a long press and a drag: unpin, change the size, move it earlier or later, and
 * for a folder rename it or take it apart.
 */
@Composable
private fun Modifier.tileSemantics(
    cell: StartCell,
    badge: Int,
    live: LiveTileData,
    cards: List<LiveCard>,
    actions: StartActions,
    previousId: String?,
    nextId: String?,
    readOnly: Boolean,
    /** While tiles are picked for a folder: whether this one is picked. Null when that is not going on. */
    picked: Boolean?,
): Modifier {
    val currentActions by rememberUpdatedState(actions)
    val currentCell by rememberUpdatedState(cell)
    val app = (cell as? AppCell)?.item
    val notifications = app?.let { tileCount(it, live, badge) } ?: 0
    // What the tile says beside the number: the next event, the first thing to do.
    val next = when (app?.live) {
        LiveKind.Calendar -> live.nextEvent?.title
        LiveKind.Todo -> live.todo?.first?.firstOrNull()
        else -> null
    }
    val nextState = next?.let { stringResource(R.string.a11y_tile_next, it) }
    // What the face of an app says (unread mail, the last note), in words, for the tiles that have no line of their own above.
    val faceText = if (next != null) null else cards.firstNotNullOfOrNull { card ->
        when (card) {
            is LiveCard.Digest -> listOf(card.title, card.text).filter { it.isNotBlank() }.joinToString(". ")
            is LiveCard.Playing -> listOf(card.title, card.artist).filter { it.isNotBlank() }.joinToString(" - ")
            is LiveCard.Count -> listOf(card.value.toString(), card.caption, card.detail).filter { it.isNotBlank() }.joinToString(" ")
            else -> null
        }?.ifEmpty { null }
    }
    // An info tile says what it holds in words, whichever of its faces is on show.
    val infoId = app?.takeIf { it.data is TileData.Info }?.id
    val infoSummary = infoId?.let { InfoTileState.summary(it) }
    val infoActions = com.metrowin.launcher.ui.start.LocalInfoActions.current
    val nextFace = stringResource(R.string.infot_a11y_next)
    val readAloud = stringResource(R.string.infot_a11y_read)
    val editTile = stringResource(R.string.infot_a11y_edit)
    val selectedState = picked?.let { stringResource(if (it) R.string.a11y_selected else R.string.a11y_not_selected) }
    val state = when {
        selectedState != null -> selectedState
        cell is FolderCell -> pluralStringResource(R.plurals.a11y_folder, cell.items.size, cell.folder.name, cell.items.size)
        else -> listOfNotNull(
            if (notifications > 0) pluralStringResource(R.plurals.a11y_tile_notifications, notifications, (cell as AppCell).item.label, notifications) else null,
            nextState,
            faceText,
            infoSummary,
        ).joinToString(". ").ifEmpty { null }
    }
    val unpin = stringResource(
        when {
            cell is FolderCell -> R.string.a11y_release
            cell is AppCell && cell.folderId != null -> R.string.a11y_remove_from_folder
            else -> R.string.a11y_unpin
        },
    )
    val resize = stringResource(R.string.a11y_resize)
    val stretches = if (!ExtraOptions.freeSizes) emptyList() else listOf(
        stringResource(R.string.a11y_wider) to (1 to 0),
        stringResource(R.string.a11y_narrower) to (-1 to 0),
        stringResource(R.string.a11y_taller) to (0 to 1),
        stringResource(R.string.a11y_shorter) to (0 to -1),
    )
    val earlier = stringResource(R.string.a11y_move_earlier)
    val later = stringResource(R.string.a11y_move_later)
    val rename = stringResource(R.string.a11y_rename)
    val infoList = if (infoId == null) emptyList() else listOf(
        CustomAccessibilityAction(nextFace) { com.metrowin.launcher.ui.start.InfoControls.of(infoId)?.next(); true },
        CustomAccessibilityAction(readAloud) { InfoTileState.summary(infoId)?.let(infoActions.speak); true },
    )
    return semantics {
        if (state != null) stateDescription = state
        if (infoId != null && readOnly) customActions = infoList
        if (!readOnly) {
            val list = mutableListOf<CustomAccessibilityAction>()
            list += CustomAccessibilityAction(unpin) { currentActions.onUnpin(currentCell); true }
            if (cell.isTopLevel) list += CustomAccessibilityAction(resize) { currentActions.onResize(currentCell); true }
            if (cell.isTopLevel) stretches.forEach { (name, by) ->
                list += CustomAccessibilityAction(name) { currentActions.onStretch(currentCell, currentCell.cols + by.first, currentCell.rows + by.second); true }
            }
            if (previousId != null) list += CustomAccessibilityAction(earlier) { currentActions.onMove(currentCell.entryId, previousId); true }
            if (nextId != null) list += CustomAccessibilityAction(later) { currentActions.onMove(currentCell.entryId, nextId); true }
            if (cell is FolderCell) list += CustomAccessibilityAction(rename) { (currentCell as? FolderCell)?.let(currentActions.onRename); true }
            if (cell is AppCell && cell.hasContentToEdit) list += CustomAccessibilityAction(editTile) { currentActions.onEditContent(currentCell); true }
            customActions = infoList + list
        }
    }
}
private const val TAPPED_EXIT_DELAY_MS = 140L

/** How far a receded tile drifts while Start is being edited. */
private val EDIT_DRIFT = 3.dp

private enum class EditButtonKind { Remove, Resize, Rename, Color, SideBySide }

/** The round buttons of a selected tile: remove on the top right, resize at the bottom right, rename (folders) on the top left. */
@Composable
private fun EditButton(kind: EditButtonKind, diameter: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val currentClick by rememberUpdatedState(onClick)
    val currentFeedback by rememberUpdatedState(LocalTapFeedback.current)
    Box(
        modifier
            .size(diameter)
            .clip(CircleShape)
            .background(Color.White)
            .pointerInput(Unit) {
                detectTapGestures {
                    currentFeedback()
                    currentClick()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val stroke = 2.2.dp.toPx()
            when (kind) {
                EditButtonKind.Remove -> {
                    line(0.1f, 0.1f, 0.9f, 0.9f, stroke)
                    line(0.9f, 0.1f, 0.1f, 0.9f, stroke)
                }
                EditButtonKind.Resize -> {
                    // Arrow towards the bottom right corner: the tile grows or wraps back to small.
                    line(0.1f, 0.1f, 0.9f, 0.9f, stroke)
                    line(0.9f, 0.4f, 0.9f, 0.9f, stroke)
                    line(0.4f, 0.9f, 0.9f, 0.9f, stroke)
                }
                EditButtonKind.Color -> {
                    // A ring with a dot in it: the color of the tile.
                    drawCircle(Color.Black, radius = size.minDimension * 0.46f, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    drawCircle(Color.Black, radius = size.minDimension * 0.22f)
                }
                EditButtonKind.SideBySide -> {
                    // Two windows next to each other.
                    drawRect(Color.Black, Offset(0f, size.height * 0.12f), androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.76f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    drawRect(Color.Black, Offset(size.width * 0.56f, size.height * 0.12f), androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.76f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                }
                EditButtonKind.Rename -> {
                    // A pencil: the body, its tip, and the end that sits in the hand.
                    line(0.3f, 0.7f, 0.78f, 0.22f, stroke * 1.6f)
                    line(0.12f, 0.88f, 0.3f, 0.7f, stroke)
                    line(0.12f, 0.88f, 0.4f, 0.88f, stroke)
                }
            }
        }
    }
}

private fun DrawScope.line(x0: Float, y0: Float, x1: Float, y1: Float, strokeWidth: Float) {
    drawLine(
        Color.Black,
        Offset(size.width * x0, size.height * y0),
        Offset(size.width * x1, size.height * y1),
        strokeWidth,
        StrokeCap.Round,
    )
}

/** Three plain dots after the last tile, in place of the arrow: they lead to the app list the same way. */
@Composable
private fun NextPageDots(onClick: () -> Unit) {
    val color = LocalMetroColors.current.foreground
    Row(
        Modifier.height(48.dp).metroPress(onClick = onClick).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { Box(Modifier.size(6.dp).background(color, CircleShape)) }
    }
}

/** The circled arrow after the last tile, which leads to the app list. */
@Composable
private fun NextPageArrow(onClick: () -> Unit) {
    val color = LocalMetroColors.current.foreground
    Box(
        Modifier
            .size(48.dp)
            .metroPress(onClick = onClick)
            .border(2.dp, color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val stroke = 2.4.dp.toPx()
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * 0.58f, size.height * 0.12f), Offset(size.width, size.height / 2), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * 0.58f, size.height * 0.88f), Offset(size.width, size.height / 2), stroke, StrokeCap.Round)
        }
    }
}
