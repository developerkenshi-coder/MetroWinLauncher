package com.metrowin.launcher.ui.tablet

import android.content.Context
import com.metrowin.launcher.R
import com.metrowin.launcher.gestures.FloatingTools
import com.metrowin.launcher.gestures.MultiWindow
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.recents.OpenMiniApps

/**
 * What a tablet can do with an app besides opening it: side by side, a free window, a second window, a floating tool. [previous] is the
 * app used before, the one that goes beside it. A locked app gets none: every one of these would open it without the screen lock.
 */
fun windowActions(context: Context, item: AppItem, previous: AppItem?, locked: Set<String>): List<Pair<Int, () -> Unit>> = buildList {
    val component = MultiWindow.component(item)
    if (component == null || item.id in locked) return@buildList
    val other = MultiWindow.component(previous?.takeIf { it.id !in locked })
    add(R.string.tablet_side_by_side to { MultiWindow.adjacent(context, component, other); Unit })
    if (MultiWindow.freeform(context, component)) add(R.string.tablet_free_window to { MultiWindow.freeWindow(context, component); Unit })
    MultiWindow.second(component, context.packageName)?.let { second ->
        add(R.string.tablet_new_window to { MultiWindow.newWindow(context, second); Unit })
    }
    val mini = component.takeIf { it.packageName == context.packageName }?.let { OpenMiniApps.idOf(it.className) }
    FloatingTools.of(mini)?.let { tool -> add(R.string.tablet_floating to { FloatingTools.show(context, tool) }) }
}
