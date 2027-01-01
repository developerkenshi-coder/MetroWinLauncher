package com.metrowin.launcher.ui.tablet

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.launch

/**
 * The keyboard of a tablet, in one place: the activities pass their keys here, the screens on show say which ones they answer.
 * The newest screen is asked first.
 */
object TabletKeys {
    /** A key a screen answers, for the list of shortcuts of the system. */
    class Listed(val label: String, val key: Int, val meta: Int = 0)

    private class Screen(val listed: () -> List<Listed>, val handle: (KeyEvent) -> Boolean)
    private val screens = mutableListOf<Screen>()
    private val pagers = mutableListOf<(Int) -> Unit>()

    /** Held at the last touch or key: a click reads them (Ctrl and Shift select in lists). */
    var ctrl = false
        private set
    var shift = false
        private set

    fun note(metaState: Int) {
        ctrl = metaState and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON) != 0
        shift = metaState and KeyEvent.META_SHIFT_ON != 0
    }

    /** Before the screen sees the key: Ctrl+Tab turns the pivot, Ctrl+? asks Android for the list of shortcuts. */
    fun before(activity: Activity, event: KeyEvent): Boolean {
        note(event.metaState)
        if (!event.isCtrlPressed || event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode == KeyEvent.KEYCODE_TAB) {
            val turn = pagers.lastOrNull() ?: return false
            turn(if (event.isShiftPressed) -1 else 1)
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_SLASH && event.isShiftPressed && Build.VERSION.SDK_INT >= 24) {
            activity.requestShowKeyboardShortcuts()
            return true
        }
        return false
    }

    /** What nothing on screen used (a text field keeps its own letters and Delete). */
    fun after(event: KeyEvent): Boolean =
        event.action == KeyEvent.ACTION_DOWN && screens.asReversed().toList().any { it.handle(event) }

    fun shortcutGroup(context: Context): KeyboardShortcutGroup {
        fun info(label: String, key: Int, meta: Int) = KeyboardShortcutInfo(label, key, meta)
        val common = listOf(
            info(context.getString(R.string.keys_back), KeyEvent.KEYCODE_ESCAPE, 0),
            info(context.getString(R.string.keys_next_page), KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON),
            info(context.getString(R.string.keys_list), KeyEvent.KEYCODE_SLASH, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON),
        )
        val own = screens.flatMap { it.listed() }.distinctBy { it.key to it.meta }.map { info(it.label, it.key, it.meta) }
        return KeyboardShortcutGroup("MetroWin", own + common)
    }

    internal fun add(listed: () -> List<Listed>, handle: (KeyEvent) -> Boolean): () -> Unit {
        val screen = Screen(listed, handle)
        screens += screen
        return { screens -= screen }
    }

    internal fun addPager(turn: (Int) -> Unit): () -> Unit {
        pagers += turn
        return { pagers -= turn }
    }
}

/** While this is composed, [handle] is offered the keys nothing else used. */
@Composable
fun ScreenKeys(listed: List<TabletKeys.Listed> = emptyList(), handle: (KeyEvent) -> Boolean) {
    val current by rememberUpdatedState(handle)
    val names by rememberUpdatedState(listed)
    DisposableEffect(Unit) {
        val remove = TabletKeys.add({ names }) { current(it) }
        onDispose { remove() }
    }
}

/**
 * A box drawn with the mouse over a list or a grid selects what it touches: [hit] says what is under a box of this element.
 * A finger is left alone: it scrolls.
 */
fun <K> Modifier.mouseBand(hit: (box: Rect) -> Set<K>, onSelect: (Set<K>) -> Unit): Modifier = composed {
    val select by rememberUpdatedState(onSelect)
    val of by rememberUpdatedState(hit)
    val color = LocalAccent.current
    val band = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Rect?>(null) }
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                var start: Offset? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    if (change.type != PointerType.Mouse) continue
                    if (event.type == PointerEventType.Press && event.buttons.isPrimaryPressed) start = change.position
                    val from = start
                    if (event.type == PointerEventType.Release) {
                        // The release of a box is not a click on what is under it.
                        if (band.value != null) change.consume()
                        start = null
                        band.value = null
                    } else if (from != null && event.type == PointerEventType.Move && (band.value != null || (change.position - from).getDistance() > viewConfiguration.touchSlop)) {
                        change.consume()
                        val box = Rect(minOf(from.x, change.position.x), minOf(from.y, change.position.y), maxOf(from.x, change.position.x), maxOf(from.y, change.position.y))
                        band.value = box
                        select(of(box))
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            band.value?.let {
                drawRect(color.copy(alpha = 0.2f), it.topLeft, Size(it.width, it.height))
                drawRect(color, it.topLeft, Size(it.width, it.height), style = Stroke(2f))
            }
        }
}
