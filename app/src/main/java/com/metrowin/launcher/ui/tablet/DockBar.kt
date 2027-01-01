package com.metrowin.launcher.ui.tablet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.metrowin.launcher.R
import com.metrowin.launcher.data.DockEntry
import com.metrowin.launcher.data.DockRules
import com.metrowin.launcher.data.DockSide
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppSquare
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.MenuPanel
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors

/** The room the dock takes from the edge it is on. */
val DOCK_THICKNESS = 76.dp

/** What the next touch on an app of the dock does with the one that was picked: a pair or a folder. */
private data class Joining(val from: Int, val pair: Boolean)

/**
 * The dock of a tablet: the pinned apps, pairs and folders, then the last apps used. A long press on an entry opens its menu
 * next to it; "pair with" and "folder with" then wait for a touch on the other app.
 */
@Composable
fun DockBar(
    side: DockSide,
    entries: List<DockEntry>,
    recents: List<String>,
    app: (String) -> AppItem?,
    onOpen: (AppItem) -> Unit,
    onPair: (AppItem, AppItem) -> Unit,
    onChange: (List<DockEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf<Int?>(null) }
    var folder by remember { mutableStateOf<Int?>(null) }
    var joining by remember { mutableStateOf<Joining?>(null) }
    val vertical = side != DockSide.Bottom
    val colors = LocalMetroColors.current

    val content: @Composable () -> Unit = {
        entries.forEachIndexed { index, entry ->
            val apps = entry.ids.mapNotNull(app)
            if (apps.isEmpty()) return@forEachIndexed
            val description = apps.joinToString { it.label }
            Box(
                Modifier
                    .testTag("dock:$index")
                    .semantics { contentDescription = description }
                    .metroPress(
                        onClick = {
                            val join = joining
                            when {
                                join != null -> {
                                    onChange(if (join.pair) DockRules.pair(entries, join.from, index) else DockRules.group(entries, join.from, index))
                                    joining = null
                                }
                                entry is DockEntry.Group -> folder = index
                                entry is DockEntry.Pair && apps.size == 2 -> onPair(apps[0], apps[1])
                                else -> onOpen(apps[0])
                            }
                        },
                        onLongClick = { menu = index },
                    )
                    .padding(8.dp),
            ) {
                if (apps.size == 1) {
                    AppSquare(apps[0], ICON)
                } else {
                    // Two or four small squares: a pair side by side, a folder as a grid.
                    Box(Modifier.size(ICON).background(colors.subtle.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            apps.take(4).chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { row.forEach { AppSquare(it, 26.dp) } }
                            }
                        }
                    }
                }
                if (menu == index) {
                    Popup(onDismissRequest = { menu = null }) {
                        MenuPanel(Modifier.widthIn(max = 280.dp), tag = "dock:menu") {
                            if (entry is DockEntry.App) {
                                MenuItem(stringResource(R.string.tablet_dock_pair), { joining = Joining(index, true); menu = null })
                                MenuItem(stringResource(R.string.tablet_dock_folder), { joining = Joining(index, false); menu = null })
                            }
                            MenuItem(stringResource(R.string.tablet_dock_earlier), { onChange(DockRules.move(entries, index, -1)); menu = null }, enabled = index > 0)
                            MenuItem(stringResource(R.string.tablet_dock_later), { onChange(DockRules.move(entries, index, 1)); menu = null }, enabled = index < entries.lastIndex)
                            MenuItem(stringResource(R.string.tablet_dock_remove), { onChange(DockRules.remove(entries, index)); menu = null })
                        }
                    }
                }
                if (folder == index) {
                    Popup(onDismissRequest = { folder = null }) {
                        MenuPanel(Modifier.widthIn(max = 280.dp), tag = "dock:foldermenu") {
                            apps.forEach { item -> MenuItem(item.label, { folder = null; onOpen(item) }) }
                        }
                    }
                }
            }
        }
        if (joining != null) {
            MetroText(
                stringResource(R.string.tablet_dock_pick), size = 14.sp, color = LocalAccent.current, maxLines = 3,
                modifier = Modifier.widthIn(max = if (vertical) DOCK_THICKNESS else 200.dp).metroPress(onClick = { joining = null }).padding(6.dp),
            )
        }
        if (entries.isEmpty() && recents.isEmpty()) {
            MetroText(
                stringResource(R.string.tablet_dock_empty), size = 13.sp, color = colors.subtle, maxLines = 4,
                modifier = Modifier.widthIn(max = if (vertical) DOCK_THICKNESS else 400.dp).padding(6.dp),
            )
        }
        val recent = recents.mapNotNull(app)
        if (recent.isNotEmpty()) {
            Box((if (vertical) Modifier.size(36.dp, 2.dp) else Modifier.size(2.dp, 36.dp)).background(colors.subtle))
            recent.forEach { item ->
                Box(
                    Modifier.testTag("dock:recent:${item.id}").semantics { contentDescription = item.label }
                        .metroPress(onClick = { onOpen(item) }, onLongClick = { onChange(DockRules.add(entries, item.id)) })
                        .padding(8.dp),
                ) { AppSquare(item, ICON) }
            }
        }
    }
    val panel = modifier.background(colors.background.copy(alpha = 0.92f)).testTag("dock")
    if (vertical) {
        Column(
            panel.fillMaxHeight().width(DOCK_THICKNESS).navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) { content() }
    } else {
        Box(panel.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.height(DOCK_THICKNESS).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) { content() }
        }
    }
}

private val ICON = 56.dp
