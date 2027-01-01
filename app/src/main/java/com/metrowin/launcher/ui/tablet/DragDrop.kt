package com.metrowin.launcher.ui.tablet

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.ui.theme.LocalAccent

/** What a drag carries. [local] stays inside the launcher (the same process); the rest is what other apps see. */
class Dragged(val clip: ClipData, val local: Any? = null) {
    fun addresses(): List<Uri> = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }

    companion object {
        /** An app of the list, to be kept on Start. */
        class App(val id: String)

        fun text(text: String, local: Any? = null) = Dragged(ClipData.newPlainText("", text), local)

        /** Files by their `content:` addresses: the other app may read them while the drag lasts. */
        fun uris(type: String, uris: List<Uri>, local: Any? = null): Dragged {
            val clip = ClipData(ClipDescription("", arrayOf(type)), ClipData.Item(uris.first()))
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            return Dragged(clip, local)
        }
    }
}

private var carried: Set<Uri> = emptySet()

/**
 * On a tablet: held and then moved, the element is carried away (to another window too). A tap and a hold that does not move
 * stay what they were.
 */
fun Modifier.dragOut(data: () -> Dragged?): Modifier = composed {
    val view = LocalView.current
    val current by rememberUpdatedState(data)
    if (!TabletOptions.on || Build.VERSION.SDK_INT < 24) this else pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if ((change.position - down.position).getDistance() <= viewConfiguration.touchSlop) continue
                    // Moved before it was held: it is a scroll.
                    if (change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) break
                    val dragged = current() ?: break
                    change.consume()
                    // What the launcher itself is carrying: only these of its own addresses are taken back (see dropTarget).
                    carried = dragged.addresses().toSet()
                    // An address the system will not let be shared stays put.
                    runCatching {
                        view.startDragAndDrop(
                            dragged.clip, View.DragShadowBuilder(view), dragged.local,
                            View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ or View.DRAG_FLAG_OPAQUE,
                        )
                    }
                    break
                }
            }
        }
    }
}

/** What was let go on an element: files or pictures, text, or something of the launcher ([local]). */
class Dropped(val uris: List<Uri>, val text: String, val local: Any?)

private fun Context.activity(): ComponentActivity? = this as? ComponentActivity ?: (this as? ContextWrapper)?.baseContext?.activity()

/** On a tablet: the element takes what is let go on it, when [accepts] says so by its types; a frame shows where. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.dropTarget(accepts: (List<String>) -> Boolean, onDrop: (Dropped) -> Unit): Modifier = composed {
    val context = LocalContext.current
    val wanted by rememberUpdatedState(accepts)
    val take by rememberUpdatedState(onDrop)
    var over by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { over = true }
            override fun onExited(event: DragAndDropEvent) { over = false }
            override fun onEnded(event: DragAndDropEvent) { over = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                over = false
                val drag = event.toAndroidDragEvent()
                val clip = drag.clipData ?: return false
                // Another app's files are readable only after this; kept until the screen is closed.
                if (Build.VERSION.SDK_INT >= 24) context.activity()?.requestDragAndDropPermissions(drag)
                val items = (0 until clip.itemCount).map(clip::getItemAt)
                // Only content: addresses: a file: one could name a private file of the launcher.
                // Another app must not name a private file of the launcher through its own provider.
                val mine = context.packageName
                val addresses = items.mapNotNull { it.uri }.filter { it.scheme == "content" && (it.authority?.startsWith(mine) != true || it in carried) }
                take(Dropped(addresses, items.mapNotNull { it.text ?: it.uri?.takeIf { u -> u.scheme?.startsWith("http") == true }?.toString() }.joinToString("\n"), drag.localState))
                return true
            }
        }
    }
    if (!TabletOptions.on) this else dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            val description = event.toAndroidDragEvent().clipDescription
            description != null && wanted((0 until description.mimeTypeCount).map(description::getMimeType))
        },
        target = target,
    ).drawWithContent {
        drawContent()
        if (over) drawRect(accent, style = Stroke(6f))
    }
}
