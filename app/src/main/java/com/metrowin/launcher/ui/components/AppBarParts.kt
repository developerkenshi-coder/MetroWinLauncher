package com.metrowin.launcher.ui.components

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.delay

/**
 * What a screen with an action bar shares with it: whether the bar (or its menu) is open, so that a touch on the page closes it, and whether
 * a list was scrolled down far enough to take the bar away. Made by [com.metrowin.launcher.ui.mini.MiniFrame]; a bar outside one has none.
 */
class BarHost {
    var open by mutableStateOf(false)
    var close: (() -> Unit)? = null
    var barTop by mutableFloatStateOf(0f)
    var hidden by mutableStateOf(false)

    /** A tablet on its side: the bar of the screen is not drawn at the bottom but given to the frame, which puts it at the left with its names. */
    var railOn = false
    var rail by mutableStateOf<BarRailContent?>(null)

    /** The letters (with Ctrl or Meta) the bar on screen answers, and what each does. */
    var shortcuts: Map<Char, () -> Unit> = emptyMap()

    /** A list scrolled down takes the bar away, scrolled up brings it back: the bar reads [hidden]. */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y < -SCROLL_SLOP) hidden = true else if (available.y > SCROLL_SLOP) hidden = false
            return Offset.Zero
        }
    }

    private companion object {
        const val SCROLL_SLOP = 8f
    }
}

/** What the bar of a screen holds, for the frame that draws it at the left. */
class BarRailContent(val items: List<AppBarItem>, val menu: List<AppBarItem>, val status: String?, val progress: Float?)

/** What one round button of a bar remembers while the bar is on screen: the finger on it, and the tick that follows a touch of an item that confirms. */
internal class BarPress {
    var item: AppBarItem = AppBarItem("", "") {}
    var pressed by mutableStateOf(false)
    var confirmed by mutableStateOf(false)
}

/** The touch of a round button: a click (not while it is off or busy), the long press, the press that fills it, the keys of a hardware keyboard. */
@Composable
internal fun Modifier.barPress(state: BarPress, labelHidden: Boolean, after: () -> Unit = {}): Modifier {
    val item = state.item
    val context = LocalContext.current
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    val click = {
        if (item.enabled && !item.busy) {
            item.onClick()
            if (item.confirms) state.confirmed = true
            after()
        }
    }
    // The name of a button whose name is not on screen, as a short note (the guidelines of Windows Phone give no other way to ask).
    val long = item.longClick?.action ?: if (labelHidden) ({ MetroToast.show(context, item.label) }) else null
    // Tablet with a mouse: the name of a button that shows none appears while the pointer stays on it.
    var hovered by remember { mutableStateOf(false) }
    if (hovered && labelHidden) {
        val above = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.roundToPx() }
        androidx.compose.ui.window.Popup(Alignment.TopCenter, androidx.compose.ui.unit.IntOffset(0, -above)) {
            MetroText(item.label, size = 13.sp, maxLines = 1, color = LocalMetroColors.current.foreground, modifier = Modifier.background(LocalMetroColors.current.surface).padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
    return this
        .pointerInput(labelHidden) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    when (event.type) {
                        androidx.compose.ui.input.pointer.PointerEventType.Enter -> hovered = event.changes.firstOrNull()?.type == androidx.compose.ui.input.pointer.PointerType.Mouse && com.metrowin.launcher.data.TabletOptions.on
                        androidx.compose.ui.input.pointer.PointerEventType.Exit, androidx.compose.ui.input.pointer.PointerEventType.Press -> hovered = false
                    }
                }
            }
        }
        .onFocusChanged { focused = it.isFocused }
        .focusable(item.enabled)
        .then(if (focused) Modifier.border(2.dp, accent) else Modifier)
        .onKeyEvent { event ->
            val enter = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
            if (enter && event.type == KeyEventType.KeyUp) { click(); true } else enter
        }
        .metroPress(onClick = click, onLongClick = long, enabled = item.enabled, longClickLabel = item.longClick?.label, onPressedChange = { state.pressed = it })
}

/** The round button: the sign in a ring, filled while it is pressed or if it is the main action, in the accent when it is on, with a count, a tick or a turning ring when the item asks. */
@Composable
internal fun BarCircle(state: BarPress, size: androidx.compose.ui.unit.Dp, signSize: androidx.compose.ui.unit.Dp, stroke: androidx.compose.ui.unit.Dp, signOn: Color, ink: Color = LocalMetroColors.current.foreground, modifier: Modifier = Modifier) {
    val item = state.item
    val accent = LocalAccent.current
    val reduced = LocalReduceMotion.current
    val ring = if (item.marked) accent else ink
    val filled = (state.pressed && item.enabled) || item.primary
    val sign = if (filled) signOn else if (item.marked) accent else ink
    LaunchedEffect(state.confirmed) { if (state.confirmed) { delay(CONFIRM_MS); state.confirmed = false } }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).border(stroke, ring, CircleShape).clip(CircleShape).background(if (filled) ring else Color.Transparent), contentAlignment = Alignment.Center) {
            // The sign that is shown: the tick of a confirmation, the other sign of a button that is on, the sign of the item.
            val shown: Any = if (state.confirmed) Mark.Check else if (item.on && item.iconOn != null) item.iconOn!! else item.icon ?: item.symbol
            Crossfade(shown, animationSpec = if (reduced) snap() else metroTween(CROSSFADE_MS), label = "barSign") { s ->
                when (s) {
                    is Mark -> MarkIcon(s, signSize, color = sign)
                    else -> MetroText(s.toString(), size = MetroType.Lead, weight = FontWeight.Normal, color = sign)
                }
            }
        }
        if (item.busy) {
            val turn by rememberInfiniteTransition(label = "barBusy").animateFloat(0f, 360f, infiniteRepeatable(tween(BUSY_MS, easing = LinearEasing), RepeatMode.Restart), label = "turn")
            Canvas(Modifier.size(size + 8.dp)) {
                val w = 2.dp.toPx()
                drawArc(accent, if (reduced) -90f else turn, 270f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Butt))
            }
        }
        item.badge?.let { text ->
            Box(
                Modifier.align(Alignment.TopEnd).offset(6.dp, (-4).dp).background(accent).padding(horizontal = if (text.isEmpty()) 4.dp else 4.dp, vertical = if (text.isEmpty()) 4.dp else 1.dp),
            ) { if (text.isNotEmpty()) MetroText(text, size = 10.sp, color = onAccent(), maxLines = 1) }
        }
    }
}

/** The words TalkBack says for a button: its name and, if it is on or off, which; a button that is not available says so. */
@Composable
internal fun Modifier.barSemantics(item: AppBarItem, name: String = item.label): Modifier {
    val badge = item.badge?.takeIf { it.isNotEmpty() }
    val on = stringResource(R.string.bar_on)
    val unavailable = stringResource(R.string.bar_unavailable)
    return semantics(mergeDescendants = true) {
        contentDescription = if (badge != null) "$name, $badge" else name
        role = Role.Button
        if (item.marked) { selected = true; stateDescription = on }
        if (!item.enabled) { disabled(); stateDescription = unavailable }
    }
}

/** The buttons come up one after the other, a little each (as the entries of a menu do), the first time the bar is on screen. */
@Composable
internal fun Modifier.barEntrance(index: Int): Modifier {
    val reduced = LocalReduceMotion.current
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (shown.value < 1f) {
            delay(ENTRANCE_STEP_MS * index.coerceAtMost(ENTRANCE_MAX).toLong())
            shown.animateTo(1f, metroTween(ENTRANCE_MS))
        }
    }
    return graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 8.dp.toPx() }
}

private const val CONFIRM_MS = 800L
private const val CROSSFADE_MS = 150
private const val BUSY_MS = 900
private const val ENTRANCE_STEP_MS = 35
private const val ENTRANCE_MAX = 6
private const val ENTRANCE_MS = 160
