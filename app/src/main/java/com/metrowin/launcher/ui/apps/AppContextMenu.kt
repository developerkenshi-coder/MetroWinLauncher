package com.metrowin.launcher.ui.apps

import com.metrowin.launcher.ui.components.Spacing
import androidx.compose.runtime.LaunchedEffect
import com.metrowin.launcher.ui.anim.LocalTapFeedback
import com.metrowin.launcher.ui.theme.panel
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.metrowin.launcher.data.AppShortcut
import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.MenuPanel
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalMetroColors

/** Where the long-pressed row was on screen (in pixels), so the menu can sit right next to it. */
@Immutable
data class MenuState(val item: AppItem, val top: Float, val height: Float)

/**
 * The menu that opens when an app is long pressed: pin to Start (or unpin) and uninstall. The list
 * dims behind it, the pressed row stays where it was, and the menu opens below it, or above it when
 * the row is in the lower part of the screen.
 */
@Composable
fun AppContextMenu(
    state: MenuState,
    pinned: Boolean,
    onPinToggle: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Null when the app cannot be hidden (the launcher's own settings). */
    onHide: (() -> Unit)? = null,
    /** Null when there is no folder on Start to put the app in. */
    onAddToFolder: (() -> Unit)? = null,
    /** What the app itself offers on a long press ("new message", "incognito tab"), and what to do with one. */
    shortcuts: List<AppShortcut> = emptyList(),
    onShortcut: (AppShortcut) -> Unit = {},
    /** Null when the app cannot be renamed. */
    onRename: (() -> Unit)? = null,
    /** Null when the app still has its own name. */
    onResetName: (() -> Unit)? = null,
    /** Null when the app has no icon to change (no icon pack is installed, or the entry is not an app). */
    onChangeIcon: (() -> Unit)? = null,
    /** A picture of the user's for the app; null when the entry takes none (a contact, a site). */
    onPicture: (() -> Unit)? = null,
    /** Null when the app has no picture of the user's. */
    onResetPicture: (() -> Unit)? = null,
    /** Null when the app has no "app info" screen (the launcher's own pages). */
    onInfo: (() -> Unit)? = null,
    /** Null when the app cannot be locked; otherwise whether it asks for the screen lock now. */
    locked: Boolean? = null,
    onToggleLock: () -> Unit = {},
    /** Puts an app's shortcut on Start as a tile; null when the menu cannot (the shortcut stays a plain entry). */
    onPinShortcut: ((AppShortcut) -> Unit)? = null,
    /** Null when the app has no page in the store (the launcher's own entries). */
    onStore: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    /** Null unless the F-Droid mini app is asked to take part: opens the catalog on the name of the app, to see others like it (F370). */
    onSimilar: (() -> Unit)? = null,
    /** The list the row comes from is the compact one. */
    compact: Boolean = false,
    /** Null when there is no list to put the app in. */
    onAddToList: (() -> Unit)? = null,
    /** Null when the app cannot be picked with others to pin (it is on Start already, or Start is locked). */
    onSelect: (() -> Unit)? = null,
    /** The pixels at the bottom the system covers (the navigation bar): the menu stays above them. */
    bottomInset: Int = WindowInsets.navigationBars.getBottom(LocalDensity.current),
    /** Large screens: the menu opens where the finger was (pixels from the left), and is no wider than a menu. */
    anchorX: Float? = null,
    /** Null unless there is a dock that does not hold the app yet. */
    onDock: (() -> Unit)? = null,
    /** More lines of the menu (name, what it does), for the windows of large screens. */
    extra: List<Pair<Int, () -> Unit>> = emptyList(),
) {
    val entries = MenuEntries(
        pinned, onPinToggle, onUninstall, onHide, onAddToFolder, shortcuts, onShortcut, onRename, onResetName, onInfo, locked, onToggleLock, onPinShortcut,
        onStore, onShare, onAddToList, onSelect, onChangeIcon, onSimilar, onPicture, onResetPicture, onDock, extra,
    )
    val currentDismiss by rememberUpdatedState(onDismiss)
    // A short tick as the menu opens, if the settings ask for touch feedback.
    val feedback = LocalTapFeedback.current
    LaunchedEffect(Unit) { feedback() }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(LocalMetroColors.current.background.copy(alpha = 0.78f))
            .pointerInput(Unit) { detectTapGestures { currentDismiss() } },
    ) {
        val rowBottom = state.top + state.height
        val openUp = rowBottom > constraints.maxHeight * OPEN_UP_BELOW

        // Row and menu form one block: it starts at the row when opening downwards, and ends at the
        // bottom of the row when opening upwards. It never reaches under the navigation bar: what does not fit
        // is cut from the menu, which scrolls, and not from the row.
        Column(
            Modifier.layout { measurable, c ->
                val limit = (c.maxHeight - bottomInset).coerceAtLeast(0)
                val width = if (anchorX == null) c.maxWidth else minOf(c.maxWidth, ANCHORED_WIDTH.roundToPx())
                val block = measurable.measure(c.copy(minWidth = minOf(c.minWidth, width), maxWidth = width, minHeight = 0, maxHeight = limit))
                val y = if (openUp) rowBottom - block.height else state.top
                val x = anchorX?.let { (it - block.width / 2).toInt().coerceIn(0, c.maxWidth - block.width) } ?: 0
                layout(c.maxWidth, c.maxHeight) {
                    block.place(x, y.toInt().coerceIn(0, (limit - block.height).coerceAtLeast(0)))
                }
            },
        ) {
            if (openUp) {
                Menu(state.item, entries, Modifier.weight(1f, fill = false))
                AppRowContent(state.item, compact = compact)
            } else {
                AppRowContent(state.item, compact = compact)
                Menu(state.item, entries, Modifier.weight(1f, fill = false))
            }
        }
    }
}

/** What the menu offers and does, gathered so the menu itself stays short. */
private class MenuEntries(
    val pinned: Boolean,
    val onPinToggle: () -> Unit,
    val onUninstall: () -> Unit,
    val onHide: (() -> Unit)?,
    val onAddToFolder: (() -> Unit)?,
    val shortcuts: List<AppShortcut>,
    val onShortcut: (AppShortcut) -> Unit,
    val onRename: (() -> Unit)?,
    val onResetName: (() -> Unit)?,
    val onInfo: (() -> Unit)?,
    val locked: Boolean?,
    val onToggleLock: () -> Unit,
    val onPinShortcut: ((AppShortcut) -> Unit)?,
    val onStore: (() -> Unit)?,
    val onShare: (() -> Unit)?,
    val onAddToList: (() -> Unit)?,
    val onSelect: (() -> Unit)?,
    val onChangeIcon: (() -> Unit)?,
    val onSimilar: (() -> Unit)?,
    val onPicture: (() -> Unit)?,
    val onResetPicture: (() -> Unit)?,
    val onDock: (() -> Unit)?,
    val extra: List<Pair<Int, () -> Unit>>,
)

@Composable
private fun Menu(item: AppItem, e: MenuEntries, modifier: Modifier) {
    // Long menus scroll: ten entries and the pressed row do not always fit on a small screen.
    MenuPanel(modifier, tag = "menu:panel") {
        e.shortcuts.forEach { shortcut ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // The small picture the app gave the shortcut, flat and square (FG95).
                shortcut.icon?.let { d -> val bitmap = remember(d) { runCatching { d.toBitmap(96, 96).asImageBitmap() }.getOrNull() }; if (bitmap != null) androidx.compose.foundation.Image(bitmap, null, Modifier.padding(start = Spacing.Page).size(24.dp)) }
                MenuItem(shortcut.label, { e.onShortcut(shortcut) }, Modifier.weight(1f).testTag("menu:shortcut:${shortcut.id}"), color = LocalAccent.current)
                if (e.onPinShortcut != null) {
                    val description = stringResource(R.string.menu_pin_shortcut)
                    Box(
                        Modifier
                            .testTag("menu:shortcutpin:${shortcut.id}")
                            .semantics { contentDescription = description }
                            .metroPress(onClick = { e.onPinShortcut.invoke(shortcut) })
                            .padding(horizontal = Spacing.Page, vertical = Spacing.Large),
                    ) { MetroText("+", size = 21.sp, color = LocalAccent.current) }
                }
            }
        }
        MenuItem(stringResource(if (e.pinned) R.string.menu_unpin else R.string.menu_pin), e.onPinToggle)
        if (e.onDock != null) MenuItem(stringResource(R.string.tablet_dock_add), e.onDock, Modifier.testTag("menu:dock"))
        e.extra.forEach { (title, action) -> MenuItem(stringResource(title), action, Modifier.testTag("menu:extra:$title")) }
        if (e.onSelect != null) MenuItem(stringResource(R.string.menu_select), e.onSelect, Modifier.testTag("menu:select"))
        if (e.onAddToFolder != null) MenuItem(stringResource(R.string.menu_add_to_folder), e.onAddToFolder, Modifier.testTag("menu:folder"))
        if (e.onAddToList != null) MenuItem(stringResource(R.string.menu_add_to_list), e.onAddToList, Modifier.testTag("menu:list"))
        if (e.onRename != null) MenuItem(stringResource(R.string.menu_rename), e.onRename, Modifier.testTag("menu:rename"))
        if (e.onResetName != null) MenuItem(stringResource(R.string.menu_reset_name), e.onResetName, Modifier.testTag("menu:resetname"))
        if (e.onChangeIcon != null) MenuItem(stringResource(R.string.menu_icon), e.onChangeIcon, Modifier.testTag("menu:icon"))
        if (e.onPicture != null) MenuItem(stringResource(R.string.menu_picture), e.onPicture, Modifier.testTag("menu:picture"))
        if (e.onResetPicture != null) MenuItem(stringResource(R.string.menu_picture_reset), e.onResetPicture, Modifier.testTag("menu:picturereset"))
        if (e.locked != null) {
            MenuItem(stringResource(if (e.locked) R.string.menu_unlock else R.string.menu_lock), e.onToggleLock, Modifier.testTag("menu:lock"))
        }
        if (e.onInfo != null) MenuItem(stringResource(R.string.menu_info), e.onInfo, Modifier.testTag("menu:info"))
        if (e.onStore != null) MenuItem(stringResource(R.string.menu_store), e.onStore, Modifier.testTag("menu:store"))
        if (e.onShare != null) MenuItem(stringResource(R.string.menu_share), e.onShare, Modifier.testTag("menu:share"))
        if (e.onSimilar != null) MenuItem(stringResource(R.string.menu_similar), e.onSimilar, Modifier.testTag("menu:similar"))
        if (e.onHide != null) MenuItem(stringResource(R.string.menu_hide), e.onHide, Modifier.testTag("menu:hide"))
        if (item.removable) MenuItem(stringResource(R.string.menu_uninstall), e.onUninstall)
    }
}

/** A row whose bottom edge is below this fraction of the screen gets its menu above it. */
private const val OPEN_UP_BELOW = 0.6f

private val ANCHORED_WIDTH = 320.dp
