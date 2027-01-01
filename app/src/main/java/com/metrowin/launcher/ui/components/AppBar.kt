package com.metrowin.launcher.ui.components

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.sheet

/** Which action bar the launcher draws (see [ActionBarStyle]); set once at the root, next to the theme. */
val LocalActionBar = staticCompositionLocalOf { ActionBarStyle.Super }

/** What a long press on a bar button does, and what TalkBack calls it. */
class LongClick(val label: String?, val action: () -> Unit)

/**
 * One round button of an [AppBar]: a [symbol] in a ring, with its [label] under it. In the Retro bar the first four are
 * buttons and the rest are text items; [marked] shows the item that is on (the size a tile has now).
 * The calls that follow the constructor all return the item, so they chain: `AppBarItem(Mark.Add, "new") {}.primary().badge("3")`.
 */
class AppBarItem(val symbol: String, val label: String, val onClick: () -> Unit) {
    /** An item with a drawn sign: no character that a font may not have. */
    constructor(mark: Mark, label: String, onClick: () -> Unit) : this("", label, onClick) {
        icon = mark
    }

    var marked = false
        private set

    fun marked(on: Boolean) = apply { marked = on }

    /** A drawn mark in place of the [symbol] text, for the signs the font of the launcher does not have. */
    var icon: Mark? = Mark.of(symbol)
        private set

    fun icon(mark: Mark) = apply { icon = mark }

    /** Off: grey, and a touch does nothing. */
    var enabled = true
        private set

    fun enabled(on: Boolean) = apply { enabled = on }

    /** A count (or, empty, a dot) on the corner of the button. */
    var badge: String? = null
        private set

    fun badge(text: String?) = apply { badge = text }

    /** The long press of the button; null: the name of the button in a short note, when the bar does not show it. */
    var longClick: LongClick? = null
        private set

    fun onLongClick(label: String?, action: () -> Unit) = apply { longClick = LongClick(label, action) }

    /** The action is under way: a ring turns round the button and a touch does nothing until it is done. */
    var busy = false
        private set

    fun busy(on: Boolean) = apply { busy = on }

    /** The main action of the screen: its circle is filled. */
    var primary = false
        private set

    fun primary(on: Boolean = true) = apply { primary = on }

    /** After a touch the sign is a tick for a moment: the user sees it was done (copy, save). */
    var confirms = false
        private set

    fun confirms(on: Boolean = true) = apply { confirms = on }

    /** The other sign of a button with two states (play and pause, favourite): [on] picks it, with a short fade between the two. */
    var iconOn: Mark? = null
        private set
    var on = false
        private set

    fun toggled(on: Boolean, iconOn: Mark) = apply { this.on = on; this.iconOn = iconOn }

    /** In the menu: a thin line before this entry, to group them. */
    var dividerBefore = false
        private set

    fun dividerBefore(on: Boolean = true) = apply { dividerBefore = on }

    /** The letter that, with Ctrl (or Meta) on a hardware keyboard, does this; null takes the usual one of its sign (see [defaultShortcut]). */
    var shortcut: Char? = null
        private set

    fun shortcut(letter: Char?) = apply { shortcut = letter }

    /** What the keys ask of this item: its own letter or, by its sign, the usual one. */
    val keyLetter: Char? get() = shortcut ?: defaultShortcut(icon)

    /** What names the item for the bar's saved choices: its sign (the drawn mark or the character). */
    val key: String get() = icon?.name ?: symbol

    companion object {
        /** New, Find, Refresh and Edit have a letter on a keyboard everywhere. Copy, paste and the others belong to the text fields. */
        fun defaultShortcut(mark: Mark?): Char? = when (mark) {
            Mark.Add -> 'N'
            Mark.Search -> 'F'
            Mark.Refresh -> 'R'
            Mark.Edit -> 'E'
            else -> null
        }
    }
}

/** The buttons the Super bar fits in a row without squeezing the names: about 64 dp each (less with a big text), 4 to 8 of them. */
internal fun superButtonsFit(widthDp: Int, fontScale: Float): Int = (widthDp / (64f * fontScale.coerceIn(1f, TextScaleCap.BAR))).toInt().coerceIn(4, 8)

/**
 * The application bar at the bottom of a Windows Phone app. The Super bar is a few round buttons with a label each; in the Retro
 * bar (see [ActionBarStyle]) the same items are the bar of Windows Phone 8.1. [menu] holds the less common actions: the Super
 * bar shows them under a "…" button, the Retro one as the text items under its own "…".
 *
 * [status] is a line of small text (offline, 3 selected); [progress] a thin line above the bar (0 to 1, or -1 for "working, no end in sight");
 * [overlay] draws the bar see-through over a picture or a map. The bar closes with Back and with a touch on the page, goes down when the keyboard is up
 * (only the main action stays), and answers Ctrl and a letter on a hardware keyboard.
 */
@Composable
fun AppBar(
    items: List<AppBarItem>,
    modifier: Modifier = Modifier,
    menu: List<AppBarItem> = emptyList(),
    status: String? = null,
    progress: Float? = null,
    overlay: Boolean = false,
) {
    val host = LocalBarHost.current
    val choices = AppBarOptions.current()
    val reduced = LocalReduceMotion.current
    // With the keyboard up the bar is out of the way; the main action stays, as a thin strip, so a form can still be sent.
    // The room the keyboard takes (not its "visible" flag, which a test phone and some phones report true with no keyboard up).
    if (WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0) {
        val main = (items + menu).firstOrNull { it.primary }
        if (main != null) SuperBar(listOf(main), modifier, null, false)
        return
    }
    val entrance = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (entrance.value < 1f) entrance.animateTo(1f, metroTween(ENTRANCE_MS)) }
    // The shortcuts of the screen: the first item with a letter has it.
    DisposableEffect(items, menu, host) {
        host?.shortcuts = (items + menu).filter { it.enabled && !it.busy && it.keyLetter != null }.distinctBy { it.keyLetter!!.uppercaseChar() }.associate { it.keyLetter!!.uppercaseChar() to it.onClick }
        onDispose { host?.shortcuts = emptyMap() }
    }
    val bar = (items + menu).filter { it.enabled && it.keyLetter != null }.distinctBy { it.keyLetter!!.uppercaseChar() }
    com.metrowin.launcher.ui.tablet.ScreenKeys(
        bar.mapNotNull { item ->
            val key = android.view.KeyEvent.keyCodeFromString("KEYCODE_" + item.keyLetter!!.uppercaseChar())
            if (key == android.view.KeyEvent.KEYCODE_UNKNOWN) null else com.metrowin.launcher.ui.tablet.TabletKeys.Listed(item.label, key, android.view.KeyEvent.META_CTRL_ON)
        },
    ) { false }
    if (host?.railOn == true) {
        androidx.compose.runtime.SideEffect { host.rail = BarRailContent(items, menu, status, progress) }
        DisposableEffect(host) { onDispose { host.rail = null } }
        return
    }
    // The bar of the system under this one takes its colour (only where it is a flat one we know: Retro, or Super in the Classic look).
    val barArgb = barColorOrNull(overlay)
    DisposableEffect(barArgb) {
        if (barArgb != null) com.metrowin.launcher.gestures.NavBarColor.publishActionBar(barArgb)
        onDispose { if (barArgb != null) com.metrowin.launcher.gestures.NavBarColor.publishActionBar(0) }
    }
    val away = choices.hideOnScroll && host?.hidden == true
    AnimatedVisibility(!away, enter = if (reduced) androidx.compose.animation.EnterTransition.None else slideInVertically(metroTween(Motion.FADE_IN_MS)) { it }, exit = if (reduced) androidx.compose.animation.ExitTransition.None else slideOutVertically(metroTween(Motion.FADE_OUT_MS, easing = Motion.Accelerate)) { it }) {
        Column(
            modifier.onGloballyPositioned { host?.barTop = it.positionInWindow().y }
                .graphicsLayer { translationY = (1f - entrance.value) * ENTRANCE_DP.dp.toPx() },
        ) {
            progress?.let { BarProgress(it) }
            // The items change (another page of the pivot, a selection): the old bar fades into the new one, not a jump.
            val key = (items.map { it.label } + "\u0001" + menu.map { it.label }).joinToString("\u0000")
            val latest = remember { HashMap<String, Pair<List<AppBarItem>, List<AppBarItem>>>() }
            latest[key] = items to menu
            if (latest.size > 2) latest.keys.filter { it != key }.drop(1).forEach { latest.remove(it) }
            AnimatedContent(
                key, label = "barItems",
                transitionSpec = {
                    if (reduced) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    else (slideInVertically(metroTween(CROSSFADE_MS, delayMillis = CROSSFADE_MS)) { it } togetherWith slideOutVertically(metroTween(CROSSFADE_MS, easing = Motion.Accelerate)) { it })
                },
            ) { k ->
                val (shownItems, shownMenu) = latest[k] ?: (items to menu)
                BarBody(shownItems, shownMenu, status, overlay)
            }
        }
    }
}

/** The application bar of a tablet on its side: a column at the left, each button with its name beside it, and then what the "…" would hold. */
@Composable
fun BarRail(host: BarHost, modifier: Modifier = Modifier) {
    val rail = host.rail ?: return
    val colors = LocalMetroColors.current
    val stroke = (AppBarOptions.current().stroke / 10f).dp
    Column(
        modifier.width(RAIL_WIDTH).fillMaxHeight().sheet().topBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(Spacing.Medium).testTag("appbar:rail"),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.Medium),
    ) {
        rail.progress?.let { BarProgress(it) }
        rail.status?.let { MetroText(it, size = MetroType.Caption, color = colors.subtle, maxLines = 2, modifier = Modifier.testTag("appbar:status")) }
        FontScaleAtMost(TextScaleCap.BAR) {
            rail.items.forEachIndexed { index, item ->
                val state = remember { BarPress() }.also { it.item = item }
                Row(Modifier.fillMaxWidth().barEntrance(index).barPress(state, labelHidden = false).barSemantics(item), verticalAlignment = Alignment.CenterVertically) {
                    BarCircle(state, 40.dp, 20.dp, stroke, signOn = colors.background)
                    MetroText(item.label.sentenceCase(), size = MetroType.Caption, maxLines = 2, modifier = Modifier.padding(start = Spacing.Medium))
                }
            }
        }
        if (rail.menu.isNotEmpty()) BarMenuEntries(rail.menu, retro = false) {}
    }
}

/** The opaque colour the bar paints at its bottom edge, or null when it is see-through or has a surface that is not one colour. */
@Composable
private fun barColorOrNull(overlay: Boolean): Int? {
    if (overlay) return null
    val argb = { c: androidx.compose.ui.graphics.Color -> c.toArgb() or (0xFF shl 24) }
    return if (LocalActionBar.current.retro) argb(if (AppBarOptions.current().retroAccent) com.metrowin.launcher.ui.theme.LocalAccent.current else retroBackground())
    else if (com.metrowin.launcher.ui.theme.LocalStyle.current.isClassic) argb(LocalMetroColors.current.surface) else null
}

@Composable
private fun BarBody(items: List<AppBarItem>, menu: List<AppBarItem>, status: String?, overlay: Boolean) {
    if (LocalActionBar.current.retro) {
        RetroBar(items.take(RETRO_BUTTONS), items.drop(RETRO_BUTTONS) + menu, Modifier, status, overlay)
    } else {
        // More buttons than fit (a narrow screen, big text): the last ones go under the "…".
        val total = items.size + if (menu.isEmpty()) 0 else 1
        val fit = superButtonsFit(LocalConfiguration.current.screenWidthDp, LocalConfiguration.current.fontScale)
        val (shown, rest) = if (total > fit) items.take(fit - 1) to items.drop(fit - 1) + menu else items to menu
        if (rest.isEmpty()) SuperBar(shown, Modifier, status, overlay) else SuperBarWithMenu(shown, rest, status, overlay)
    }
}

@Composable
private fun SuperBarWithMenu(items: List<AppBarItem>, menu: List<AppBarItem>, status: String?, overlay: Boolean) {
    var more by rememberSaveable { mutableStateOf(false) }
    val host = LocalBarHost.current
    // The page touched, or Back: the menu closes.
    BarOpen(more, host) { more = false }
    // The "…" opens the common menu panel of the launcher above the bar, not a second bar. The bar dragged up opens it too.
    Column(
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures { change, amount -> if (amount < -DRAG_OPEN) { change.consume(); more = true } else if (amount > DRAG_OPEN) { change.consume(); more = false } }
        },
    ) {
        if (more) {
            MenuPanel(tag = "appbar:menu") { BarMenuEntries(menu, retro = false) { more = false } }
        }
        val cycle = rememberStyleCycle()
        SuperBar(items + AppBarItem("…", stringResource(R.string.mail_more)) { more = !more }.marked(more).also { if (cycle != null) it.onLongClick(null, cycle) }, Modifier, status, overlay, open = more)
    }
}

/** Tells the screen that the bar is open (so a touch on the page closes it) and takes Back while it is. */
@Composable
internal fun BarOpen(open: Boolean, host: BarHost?, close: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = open, onBack = close)
    DisposableEffect(open, host) {
        host?.open = open
        host?.close = close
        onDispose { if (open) { host?.open = false; host?.close = null } }
    }
}

/** The entries of a menu from the items of a bar, the way each look of the bar writes them. */
@Composable
internal fun BarMenuEntries(menu: List<AppBarItem>, retro: Boolean, done: () -> Unit) {
    val accent = com.metrowin.launcher.ui.theme.LocalAccent.current
    menu.forEachIndexed { i, item ->
        if (item.dividerBefore && i > 0 && !retro) MenuDivider()
        MenuItem(
            if (retro) item.label.lowercase(java.util.Locale.getDefault()) else item.label,
            { done(); item.onClick() },
            Modifier.testTag(if (retro) "retro:item:$i" else "appbar:menu:$i"),
            color = if (retro && item.marked) accent else null,
            checked = if (item.marked) true else null,
            enabled = item.enabled,
        )
    }
}

@Composable
private fun BarProgress(progress: Float) {
    val colors = LocalMetroColors.current
    val accent = com.metrowin.launcher.ui.theme.LocalAccent.current
    // A length not known: the dots of Windows Phone.
    if (progress < 0f) {
        MetroProgressBar(Modifier.testTag("appbar:progress"), patient = false)
        return
    }
    Box(Modifier.fillMaxWidth().background(colors.subtle.copy(alpha = 0.25f)).testTag("appbar:progress").heightLine()) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).heightLine().background(accent))
    }
}

private fun Modifier.heightLine() = this.height(2.dp)

@Composable
private fun SuperBar(items: List<AppBarItem>, modifier: Modifier, status: String?, overlay: Boolean, open: Boolean = false) {
    val colors = LocalMetroColors.current
    val choices = AppBarOptions.current().let {
        // A phone on its side has little height: the bar shows only its circles there.
        if (LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP && !it.compact) it.copy(compact = true) else it
    }
    val scale = choices.scale / 100f
    val stroke = (choices.stroke / 10f).dp
    Column(
        // The surface of the look, as the edit bar of Start has it: flat in Classic, glass in Glass, a rounded sheet in Droid; see-through when over a picture.
        modifier.fillMaxWidth().then(if (overlay) Modifier.background(colors.background.copy(alpha = OVERLAY_ALPHA)) else Modifier.sheet()).padding(vertical = Spacing.Medium, horizontal = Spacing.Medium),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        status?.let { MetroText(it, size = MetroType.Caption, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(bottom = Spacing.Small).testTag("appbar:status")) }
        Row(Modifier.widthIn(max = PageMaxWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FontScaleAtMost(TextScaleCap.BAR) {
                items.forEachIndexed { index, item ->
                    val state = remember { BarPress() }.also { it.item = item }
                    // Each button takes an equal share of the width, so a long label shrinks inside it instead of being cut.
                    Column(
                        Modifier.weight(1f).barEntrance(index).barPress(state, labelHidden = choices.compact && !open).barSemantics(item),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BarCircle(state, 40.dp * scale, 20.dp * scale, stroke, signOn = colors.background)
                        // With the menu open the labels show even on the compact bar, as in Windows Phone.
                        if (!choices.compact || open) MetroText(item.label.sentenceCase(), size = MetroType.Micro, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

/** The label of a bar button: 11 sp, with a capital on the first letter only, as under the icons of Windows Phone. */
internal fun String.sentenceCase() = replaceFirstChar { it.titlecase(java.util.Locale.getDefault()) }

private val RAIL_WIDTH = 220.dp
private const val ENTRANCE_MS = 220
private const val DRAG_OPEN = 6f
private const val CROSSFADE_MS = 150
private const val SHORT_SCREEN_DP = 480
private const val ENTRANCE_DP = 40
private const val OVERLAY_ALPHA = 0.55f
