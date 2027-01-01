package com.metrowin.launcher.ui.components

import com.metrowin.launcher.ui.anim.turnToPage
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.PagerState
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** The name of the app in small capitals above its pivot ("SETTINGS" over "system", as in Windows Phone); null for no line. */
val LocalAppTitle = staticCompositionLocalOf<String?> { null }

/**
 * The titles of a Windows Phone pivot: large, side by side, the current one in full colour and the next
 * one peeking in at the edge. They slide with the pages, so swiping the pages moves the titles.
 * As in the Windows Phone settings, a title is touched too: the pivot swings to its page.
 */
@Composable
fun PivotHeader(
    titles: List<String>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.TextUnit = if (LocalStyle.current.isClassic) MetroType.PivotClassic else MetroType.Pivot,
    /** A colour for the titles (the current one in full, the others fainter) instead of the foreground; null keeps the usual look. */
    color: androidx.compose.ui.graphics.Color? = null,
) {
    val colors = LocalMetroColors.current
    val classic = LocalStyle.current.isClassic
    val scope = rememberCoroutineScope()
    val widths = remember(titles) { mutableStateListOf<Int>().apply { repeat(titles.size) { add(0) } } }
    val spacing = with(LocalDensity.current) { Spacing.Page.roundToPx() }
    val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
    // A light tick each time the pivot passes to another page while it is moving (a swipe, its fling, a touch on a title); a jump made from outside is silent.
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    androidx.compose.runtime.LaunchedEffect(pagerState, haptic) {
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage }
            .drop(1)
            .filter { pagerState.isScrollInProgress }
            .collect { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
    }

    fun leftOf(index: Int): Float {
        var x = 0f
        for (k in 0 until index) x += widths[k] + spacing
        return x
    }

    val lower = floor(position).toInt().coerceIn(0, titles.lastIndex)
    val upper = (lower + 1).coerceAtMost(titles.lastIndex)
    val fraction = (position - lower).coerceIn(0f, 1f)
    val shift = leftOf(lower) + (leftOf(upper) - leftOf(lower)) * fraction

    // The wheel of a mouse over the titles turns the pages.
    val wheel = Modifier.pointerInput(pagerState) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val turn = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (event.type != androidx.compose.ui.input.pointer.PointerEventType.Scroll || turn == 0f) continue
                val to = (pagerState.currentPage + if (turn > 0) 1 else -1).coerceIn(0, titles.lastIndex)
                event.changes.forEach { it.consume() }
                scope.launch { pagerState.turnToPage(to) }
            }
        }
    }

    BoxWithConstraints(modifier.then(wheel)) {
        // A title longer than the page (German, French) is drawn smaller to fit it, not run off the edge.
        val room = maxWidth
        Column {
            AppTitleLine()
            // 44 sp at the biggest text of the phone is a title that leaves no room: the titles stop at a size that still fits.
            FontScaleAtMost(TextScaleCap.PIVOT) {
            Row(
                Modifier
                    .clipToBounds()
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .offset { IntOffset(-shift.roundToInt(), 0) },
                horizontalArrangement = Arrangement.spacedBy(Spacing.Page),
            ) {
                titles.forEachIndexed { index, title ->
                    MetroText(
                        text = if (classic) title.lowercase(Locale.getDefault()) else title,
                        size = size,
                        maxLines = 1,
                        color = if (color == null) {
                            val away = abs(position - index).coerceIn(0f, 1f)
                            // Classic: the same ink, fainter (as Windows Phone does); the other looks fade to the grey.
                            if (classic) colors.foreground.copy(alpha = 1f - (1f - MetroType.PivotIdleAlpha) * away) else lerp(colors.foreground, colors.subtle, away)
                        } else color.copy(alpha = 1f - 0.45f * abs(position - index).coerceIn(0f, 1f)),
                        modifier = Modifier
                            .widthIn(max = room)
                            .onSizeChanged { widths[index] = it.width }
                            // A title is a tab of the pivot (the outer role wins over the button one metroPress sets), and says which page it is on.
                            .semantics { heading(); role = Role.Tab; selected = index == pagerState.currentPage }
                            .metroPress(onClick = { scope.launch { pagerState.turnToPage(index) } }),
                    )
                }
                // Circular: the first title follows the last one. Silent for readers and tests, which have the real one.
                if (classic && titles.size > 1 && position > titles.lastIndex - 1) {
                    MetroText(
                        text = titles[0].lowercase(Locale.getDefault()),
                        size = size,
                        maxLines = 1,
                        color = (color ?: colors.foreground).copy(alpha = MetroType.PivotIdleAlpha),
                        modifier = Modifier.widthIn(max = room).clearAndSetSemantics {},
                    )
                }
            }
            }
        }
    }
}

/** How far past an end a finger has to pull for a pivot to go round. */
private val WRAP_PULL = 56.dp

/**
 * The pages under a [PivotHeader]. In Windows Phone a pivot is circular: past the last page comes the first, and back.
 * The pager stays finite; a pull that nothing inside could use, at an end, goes to the other end.
 */
@Composable
fun PivotPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    beyondViewportPageCount: Int = 0,
    pageSpacing: androidx.compose.ui.unit.Dp = 0.dp,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    key: ((Int) -> Any)? = null,
    pageContent: @Composable PagerScope.(Int) -> Unit,
) {
    val classic = LocalStyle.current.isClassic
    val reduced = LocalReduceMotion.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pull = with(LocalDensity.current) { WRAP_PULL.toPx() }
    val scope = rememberCoroutineScope()
    // Where the new page still is, in widths of the pager, while it comes in.
    val slide = remember { Animatable(0f) }
    val wrap = remember(state, classic, reduced, rtl, pull) {
        object : NestedScrollConnection {
            var over = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    // A finger that goes back into the pages starts over.
                    if (consumed.x != 0f) over = 0f
                    over += available.x
                }
                return Offset.Zero
            }

            // After the fling, not before it: a scroll started under it would cancel it, and the squash of the end would stay.
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // Positive: towards the next page.
                val past = if (rtl) over else -over
                over = 0f
                val last = state.pageCount - 1
                val to = when {
                    !classic || last < 1 -> return Velocity.Zero
                    past > pull && state.currentPage == last -> 0
                    past < -pull && state.currentPage == 0 -> last
                    else -> return Velocity.Zero
                }
                scope.launch {
                    if (!reduced) slide.snapTo(if ((to == 0) != rtl) 1f else -1f)
                    state.scrollToPage(to)
                    if (!reduced) slide.animateTo(0f, metroTween(durationMillis = 300, easing = Motion.ExpoOut))
                }
                return Velocity.Zero
            }
        }
    }
    // Ctrl+Tab turns to the next page, round at the ends.
    androidx.compose.runtime.DisposableEffect(state) {
        val remove = com.metrowin.launcher.ui.tablet.TabletKeys.addPager { by ->
            val count = state.pageCount
            if (count > 1) scope.launch { state.scrollToPage((state.currentPage + by + count) % count) }
        }
        onDispose { remove() }
    }
    HorizontalPager(
        state,
        modifier.nestedScroll(wrap).graphicsLayer { translationX = slide.value * size.width },
        contentPadding = contentPadding,
        beyondViewportPageCount = beyondViewportPageCount,
        pageSpacing = pageSpacing,
        verticalAlignment = verticalAlignment,
        userScrollEnabled = userScrollEnabled,
        key = key,
        pageContent = pageContent,
    )
}

/** The name of the app in small capitals over a page title ([LocalAppTitle]); nothing when the app has none. */
@Composable
fun AppTitleLine() {
    LocalAppTitle.current?.let { MetroText(it.uppercase(Locale.getDefault()), size = if (LocalStyle.current.isClassic) MetroType.AppTitleClassic else MetroType.Note, weight = FontWeight.SemiBold, maxLines = 1, letterSpacing = if (LocalStyle.current.isClassic) 1.sp else androidx.compose.ui.unit.TextUnit.Unspecified, modifier = Modifier.padding(bottom = 2.dp)) }
}
