package com.metrowin.launcher.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalReduceMotion

/** How far a list at its top is pulled down, 0..1 (1 is far enough to refresh), and when the finger lets go. Pure, so it is tested. */
internal object PullRefresh {
    const val THRESHOLD_DP = 96f

    /** The pull after the finger moved by [delta] (down is positive); it cannot go below 0 or past 1.5 times the threshold. */
    fun pull(current: Float, delta: Float, thresholdPx: Float): Float = (current + delta).coerceIn(0f, thresholdPx * 1.5f)

    fun reached(pull: Float, thresholdPx: Float): Boolean = pull >= thresholdPx
}

/**
 * Pull a list down from its top to read it again: a line in the accent colour grows across the top while the finger pulls, a tick tells it is far
 * enough, and letting go then calls [onRefresh]. Put on the box around the list; a list that is not at its top scrolls as it did.
 * With [orbit] an arrow grows instead of the line and, once the pull is far enough, turns into dots that go round (nothing moves with fewer animations).
 */
@Composable
fun Modifier.pullToRefresh(onRefresh: () -> Unit, orbit: Boolean = false): Modifier {
    val threshold = with(LocalDensity.current) { PullRefresh.THRESHOLD_DP.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val accent = LocalAccent.current
    val current by rememberUpdatedState(onRefresh)
    var pulled by remember { mutableFloatStateOf(0f) }
    val connection = remember(threshold) {
        object : NestedScrollConnection {
            // A pull that is already on is taken back before the list scrolls up.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pulled <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val before = pulled
                pulled = PullRefresh.pull(pulled, available.y, threshold)
                return Offset(0f, pulled - before)
            }

            // What the list did not use of a downward drag is the pull.
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val was = PullRefresh.reached(pulled, threshold)
                pulled = PullRefresh.pull(pulled, available.y * 0.6f, threshold)
                if (!was && PullRefresh.reached(pulled, threshold)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled <= 0f) return Velocity.Zero
                if (PullRefresh.reached(pulled, threshold)) current()
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    if (orbit) {
        val reached by remember { androidx.compose.runtime.derivedStateOf { PullRefresh.reached(pulled, threshold) } }
        // The turning is a loop that runs only while the pull is far enough, never at rest.
        val turn = if (reached && !LocalReduceMotion.current) androidx.compose.animation.core.rememberInfiniteTransition(label = "pullOrbit")
            .animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "pullTurn") else null
        return this.nestedScroll(connection).then(pullOrbit(accent, { (pulled / threshold).coerceIn(0f, 1f) }, { turn?.value }))
    }
    return this
        .nestedScroll(connection)
        .then(pullLine(accent) { (pulled / threshold).coerceIn(0f, 1f) })
}

/** The arrow and the dots over the top of the box: the arrow fades as the dots come, and the dots go round with the pull (or with time, once it is far enough). */
private fun pullOrbit(accent: Color, progress: () -> Float, spin: () -> Float?): Modifier = Modifier.drawWithContent {
    drawContent()
    val p = progress()
    if (p <= 0f) return@drawWithContent
    val center = Offset(size.width / 2f, 8.dp.toPx() + 24.dp.toPx() * p)
    val radius = 10.dp.toPx() * p
    val angle = spin() ?: (p * 720f)
    val arrow = (1f - p).coerceIn(0f, 1f)
    if (arrow > 0f) {
        val a = accent.copy(alpha = arrow)
        val w = 2.dp.toPx()
        drawLine(a, Offset(center.x, center.y - 8.dp.toPx()), Offset(center.x, center.y + 8.dp.toPx()), w)
        drawLine(a, Offset(center.x, center.y + 8.dp.toPx()), Offset(center.x - 5.dp.toPx(), center.y + 3.dp.toPx()), w)
        drawLine(a, Offset(center.x, center.y + 8.dp.toPx()), Offset(center.x + 5.dp.toPx(), center.y + 3.dp.toPx()), w)
    }
    repeat(5) { i ->
        val t = Math.toRadians((angle + i * 72f).toDouble())
        drawRect(accent.copy(alpha = p), Offset(center.x + (radius * kotlin.math.cos(t)).toFloat() - 2.dp.toPx(), center.y + (radius * kotlin.math.sin(t)).toFloat() - 2.dp.toPx()), Size(4.dp.toPx(), 4.dp.toPx()))
    }
}

/** The line over the top of the box; its width is read while drawing, so pulling does not compose again. */
private fun pullLine(accent: Color, progress: () -> Float): Modifier = Modifier.drawWithContent {
    drawContent()
    val p = progress()
    if (p > 0f) drawRect(accent, topLeft = Offset((size.width * (1f - p)) / 2f, 0f), size = Size(size.width * p, 3.dp.toPx()))
}
