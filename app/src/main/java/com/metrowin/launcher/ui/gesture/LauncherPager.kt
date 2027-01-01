package com.metrowin.launcher.ui.gesture

import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.theme.AccentScope
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlin.math.abs

const val PAGE_START = 0

/** Two pages in view: each takes half of the width. */
private val HALF = object : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int) = (availableSpace - pageSpacing) / 2
}

/** How far [page] is from the middle of the pager: 0 when it fills the screen, 1 when a whole page away. */
fun pageDistance(page: Int, currentPage: Int, currentPageOffsetFraction: Float): Float =
    abs(page - (currentPage + currentPageOffsetFraction)).coerceIn(0f, 1f)

fun PagerState.distanceTo(page: Int): Float = pageDistance(page, currentPage, currentPageOffsetFraction)

/** A page leaving or arriving swings a little around its left edge and fades, so the swipe has the Metro turnstile in it. */
private const val PAGE_SWING = 0.3f

/**
 * The page follows the finger one to one. On top of that it swings and fades with the distance from the
 * middle of the pager. The distance is only read while drawing, so a swipe never recomposes the pages.
 */
fun Modifier.pageTurnstile(state: PagerState, page: Int, reduced: Boolean = false): Modifier = graphicsLayer {
    val away = state.distanceTo(page)
    if (away > 0f) {
        transformOrigin = TransformOrigin(Motion.originX(0f), 0.5f)
        // Reduced motion: the page follows the finger and fades, without the swing.
        rotationY = if (reduced) 0f else Motion.turn(Motion.TURNSTILE_DEGREES * PAGE_SWING * away)
        cameraDistance = Motion.CAMERA * density
        alpha = 1f - away * away
        // Pages do not overlap their own content, so the alpha can be applied to each draw call
        // instead of drawing the whole page into an off-screen layer first.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/**
 * The Start screens and, after the last of them, the app list, side by side. The neighbours of the page in
 * view are kept ready (composed one page ahead), so the first swipe does not have to build the list while the
 * finger is already moving, and a lighter drag is enough to turn the page. [start] gets the index of the screen.
 */
@Composable
fun LauncherPager(
    state: PagerState,
    startPages: Int,
    userScrollEnabled: Boolean,
    start: @Composable (page: Int) -> Unit,
    apps: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the accent colour is used (see the settings): the tiles of Start, and the app list. */
    startAccent: Boolean = true,
    appsAccent: Boolean = true,
    /** The pages in the other order, from the right: the app list is then to the left of Start instead of to its right. */
    reverse: Boolean = false,
    /** Drawn under the pages, still while they turn (the Start photo): it shares the [modifier] with them. */
    behind: @Composable () -> Unit = {},
    /** Start and the app list both in view, half of the width each (a wide screen): nothing to turn, so no turnstile. */
    panels: Boolean = false,
    /** A tablet: the pager holds the Start screens only, and [apps] stands still beside it. */
    split: PagerSplit? = null,
) {
    val reduced = LocalReduceMotion.current
    Box(modifier.fillMaxSize()) {
        behind()
        val pager: @Composable (Modifier, PageSize) -> Unit = { size, pageSize ->
            HorizontalPager(
                state = state,
                modifier = size,
                userScrollEnabled = userScrollEnabled,
                reverseLayout = reverse,
                beyondViewportPageCount = 1,
                pageSize = pageSize,
                flingBehavior = PagerDefaults.flingBehavior(state, snapPositionalThreshold = 0.3f),
                key = { it },
            ) { page ->
                Box(Modifier.fillMaxSize().then(if (panels) Modifier else Modifier.pageTurnstile(state, page, reduced))) {
                    if (page < startPages) AccentScope(startAccent) { start(page) } else AccentScope(appsAccent) { apps() }
                }
            }
        }
        if (split == null) {
            pager(Modifier.fillMaxSize(), if (panels) HALF else PageSize.Fill)
        } else {
            val columns = remember(split.columns) { Columns(split.columns) }
            val startPane: @Composable RowScope.() -> Unit = { pager(Modifier.weight(split.fraction).fillMaxHeight(), columns) }
            val sidePane: @Composable RowScope.() -> Unit = {
                Box(Modifier.weight(1f - split.fraction).fillMaxHeight()) { AccentScope(appsAccent) { split.wrap(apps) } }
            }
            Row(Modifier.fillMaxSize()) {
                if (reverse) sidePane() else startPane()
                split.divider()
                if (reverse) startPane() else sidePane()
            }
        }
    }
}

/** How a tablet lays out its two panels: the share of Start, its columns of screens, what stands between and what goes beside. */
class PagerSplit(
    val fraction: Float,
    val columns: Int,
    val divider: @Composable () -> Unit,
    val wrap: @Composable (apps: @Composable () -> Unit) -> Unit,
)

private class Columns(private val count: Int) : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int) = (availableSpace - pageSpacing * (count - 1)) / count
}
