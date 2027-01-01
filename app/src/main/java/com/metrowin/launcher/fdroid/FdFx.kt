package com.metrowin.launcher.fdroid

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * A switch with its words on a line of their own and the control under them, so a long word of a label (anti-features, Shizuku tools) has the whole
 * width of the window and is never broken to fit beside the control. Only F-Droid draws it; the common switch is left as it is. A touch on the words
 * flips it too, and TalkBack reads one switch.
 */
@Composable
fun FdSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = label }) {
        MetroText(label, maxLines = Int.MAX_VALUE, modifier = Modifier.fillMaxWidth().metroPress(onClick = { onChange(!checked) }))
        MetroToggle("", checked, onChange)
    }
}

/**
 * A row of squares: the ones before [at] are full, the one at [at] is filled from the bottom as far as [frac], the ones after are only an outline (FG63, FG77, FG80).
 * Flat, with sharp corners; it draws nothing that moves.
 */
@Composable
fun FdSteps(count: Int, at: Int, modifier: Modifier = Modifier, side: Dp = 20.dp, frac: Float = 1f, color: Color = LocalAccent.current) {
    val edge = LocalMetroColors.current.subtle
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val part = when { i < at -> 1f; i == at -> frac.coerceIn(0f, 1f); else -> 0f }
            Canvas(Modifier.size(side)) {
                val w = 2.dp.toPx()
                drawRect(edge.copy(alpha = 0.7f), topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w))
                if (part > 0f) drawRect(color, topLeft = Offset(0f, size.height * (1f - part)), size = Size(size.width, size.height * part))
            }
        }
    }
}

/** A band cut in [count] flat segments, the first ones filled as far as [frac]; the segment on the edge of the progress is half lit (FG64). */
fun Modifier.segmented(frac: Float, color: Color, count: Int = 20): Modifier = drawBehind {
    val gap = 2.dp.toPx()
    val w = (size.width - gap * (count - 1)) / count
    repeat(count) { i ->
        val lit = (frac * count - i).coerceIn(0f, 1f)
        if (lit > 0f) drawRect(color.copy(alpha = if (lit >= 1f) 0.6f else 0.3f), topLeft = Offset(i * (w + gap), 0f), size = Size(w, size.height))
    }
}

/** A tick that draws itself in a short while (FG66); whole at once when the animations are off. */
@Composable
fun FdCheck(side: Dp, color: Color, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (progress.value < 1f) progress.animateTo(1f, metroTween(420)) }
    Canvas(modifier.size(side)) {
        val whole = Path().apply { moveTo(size.width * 0.10f, size.height * 0.54f); lineTo(size.width * 0.40f, size.height * 0.82f); lineTo(size.width * 0.90f, size.height * 0.20f) }
        val part = Path()
        PathMeasure().apply { setPath(whole, false); getSegment(0f, length * progress.value, part, true) }
        drawPath(part, color, style = Stroke(size.width * 0.12f, cap = StrokeCap.Butt, join = StrokeJoin.Miter))
    }
}

/** A circle struck through, the sign of "no connection" (FG99). */
@Composable
fun FdOfflineMark(side: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(side)) {
        val w = size.width * 0.10f
        drawCircle(color, radius = size.width / 2 - w, style = Stroke(w))
        drawLine(color, Offset(size.width * 0.22f, size.height * 0.78f), Offset(size.width * 0.78f, size.height * 0.22f), w)
    }
}

/** The apps come in one after the other, 50 ms apart, the first time a list is seen (FG89). Nothing moves when [play] is false or the animations are off. */
@Composable
fun Modifier.cascadeIn(play: Boolean, index: Int): Modifier {
    val reduce = LocalReduceMotion.current
    val t = remember { Animatable(if (play && !reduce) 0f else 1f) }
    LaunchedEffect(Unit) { if (t.value < 1f) { delay(index.coerceIn(0, 12) * 50L); t.animateTo(1f, metroTween(220)) } }
    return if (t.value >= 1f) this else this.graphicsLayer { alpha = t.value; translationX = (1f - t.value) * 40.dp.toPx() }
}

/**
 * The button back to the top is shown after three screens of scrolling and goes away while the list is flung fast, to come back when it settles (FG91).
 * [visible] is how many rows a screen holds, read from the list.
 */
@Composable
fun showTop(first: () -> Int, visible: () -> Int, scrolling: () -> Boolean): Boolean {
    var fast by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = first(); var at = System.nanoTime()
        snapshotFlow { first() }.collect { i ->
            val now = System.nanoTime()
            val perSecond = abs(i - last) * 1_000_000_000L / (now - at).coerceAtLeast(1L)
            fast = perSecond > 30; last = i; at = now
        }
    }
    return first() > 3 * visible().coerceAtLeast(3) && !(fast && scrolling())
}

@Composable
fun LazyListState.showTop(): Boolean = showTop({ firstVisibleItemIndex }, { layoutInfo.visibleItemsInfo.size }, { isScrollInProgress })

/** One flat bar for each line: its words, its value, and a bar as long as its part of the longest (FG83, FG75). */
@Composable
fun FdBars(rows: List<Triple<String, Float, String>>, modifier: Modifier = Modifier, color: Color = LocalAccent.current) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (label, frac, value) ->
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroText(label, size = 14.sp, weight = FontWeight.Normal, maxLines = 2, modifier = Modifier.weight(1f))
                    MetroText(value, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(frac.coerceIn(0.01f, 1f)).height(8.dp).background(color))
                }
            }
        }
    }
}

/** A bar cut in parts that add up to 1, each in its own colour, with a gap of 2 dp between them (FG74). */
@Composable
fun FdSpaceBar(parts: List<Float>, modifier: Modifier = Modifier) {
    val colors = remember { listOf(com.metrowin.launcher.maps.MapsStyle.Cobalt, com.metrowin.launcher.maps.MapsStyle.Teal, com.metrowin.launcher.maps.MapsStyle.Lime, com.metrowin.launcher.maps.MapsStyle.Amber, com.metrowin.launcher.maps.MapsStyle.Orange, com.metrowin.launcher.maps.MapsStyle.Steel) }
    Row(modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEachIndexed { i, p -> Box(Modifier.weight(p.coerceAtLeast(0.01f)).height(14.dp).background(Color(colors[i % colors.size]))) }
    }
}

/**
 * The guard as a traffic light: a big square, green when no installed app stands out, amber for a few, red for many, and the names of the apps with a bad privacy
 * profile (D or E) under it, each a touch away from its page (FG82).
 */
@Composable
fun FdGuardLight(risky: List<FdApp>, onApp: (FdApp) -> Unit) {
    val fill = when { risky.isEmpty() -> FdColors.fresh; risky.size <= 3 -> FdColors.update; else -> FdColors.warn }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("fd:guard"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(fill), contentAlignment = Alignment.Center) { MetroText(if (risky.isEmpty()) "✓" else risky.size.toString(), size = 32.sp, color = FdStyle.ink(fill), maxLines = 1, minScale = 0.4f) }
            Column(Modifier.weight(1f)) {
                MetroText(androidx.compose.ui.res.stringResource(com.metrowin.launcher.R.string.fd_guard_title), size = 20.sp, maxLines = Int.MAX_VALUE)
                PageNote(if (risky.isEmpty()) androidx.compose.ui.res.stringResource(com.metrowin.launcher.R.string.fd_guard_ok) else androidx.compose.ui.res.pluralStringResource(com.metrowin.launcher.R.plurals.fd_guard_n, risky.size, risky.size))
            }
        }
        risky.take(6).forEach { a -> MetroText("• " + a.name, size = 16.sp, weight = FontWeight.Normal, color = accentText(), maxLines = 1, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = { onApp(a) }).padding(vertical = 12.dp)) }
    }
}
