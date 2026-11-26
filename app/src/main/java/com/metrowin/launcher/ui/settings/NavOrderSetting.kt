package com.metrowin.launcher.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.NavBarOptions
import com.metrowin.launcher.data.NavBarOpts
import com.metrowin.launcher.data.NavBarStyle
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.data.NavGlyphs
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.ui.components.SettingLabel
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.frame

/** The name of a button (for the lists and for TalkBack), from the kinds the bar knows. */
@Composable
internal fun navKindName(kind: NavButtons.Kind): String = stringResource(com.metrowin.launcher.gestures.NavBarOverlay.NAMES.getValue(kind))

/**
 * The navigation bar in miniature, as the real one is drawn (the colour of its style, the distance, the size and line of the signs): a button dragged
 * onto another place swaps the two, and the real bar follows (see [NavButtons]). TalkBack gets "move left" and "move right" on each button instead of
 * the drag. Under it, how many buttons and which one sits in each place.
 */
@Composable
fun NavOrderSetting(env: SettingsEnv) {
    val colors = LocalMetroColors.current
    val label = stringResource(R.string.gest_navbar_order)
    val context = LocalContext.current
    val store = remember { SettingsStore.of(context) }
    val options = remember { NavBarOptions.of(context) }
    var order by remember { mutableStateOf(store.navOrder()) }
    val opts = options.load()
    val names = order.map { c -> NavButtons.Kind.of(c)?.let { navKindName(it) }.orEmpty() }
    val moveLeft = stringResource(R.string.nav_move_left)
    val moveRight = stringResource(R.string.nav_move_right)
    val change = { new: String ->
        if (NavButtons.valid(new) && new != order) {
            order = new
            store.setNavOrder(order)
            // The bar over the apps is drawn again with the new order.
            LockAccessibilityService.syncNavBar()
        }
    }
    val swap = { a: Int, b: Int ->
        if (a != b) change(String(order.toCharArray().also { val kept = it[a]; it[a] = it[b]; it[b] = kept }))
    }
    // The place being dragged from (-1: none) and where the finger is along the bar.
    var from by remember { mutableIntStateOf(-1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var barPx by remember { mutableFloatStateOf(1f) }
    val spacing = store.navSpacing()
    val n = order.length
    val (bg, ink) = previewColors(store.navBarStyle(), opts)
    val accent = LocalAccent.current
    WithInfo("gest.navorder", label, Modifier.settingAnchor("gest.navorder").testTag("gestures:navorder")) { Column {
        SettingLabel(label)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(64.dp)
                .background(bg)
                .frame(2.dp, colors.foreground)
                .onSizeChanged { barPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(order, spacing, opts.align) {
                    detectDragGestures(
                        onDragStart = { start -> from = NavButtons.nearest(start.x, barPx, spacing, order.length, opts.align); dragX = start.x },
                        onDrag = { change, amount -> change.consume(); dragX = (dragX + amount.x).coerceIn(0f, barPx) },
                        onDragEnd = { swap(from, NavButtons.nearest(dragX, barPx, spacing, order.length, opts.align)); from = -1 },
                        onDragCancel = { from = -1 },
                    )
                },
        ) {
            val centers = NavButtons.centers(barPx, spacing, n, opts.align)
            Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
                val s = size.height * 0.25f * opts.glyphScale / 100f
                val stroke = opts.stroke / 10f * density
                order.forEachIndexed { place, c ->
                    val kind = NavButtons.Kind.of(c) ?: return@forEachIndexed
                    // The dragged button follows the finger.
                    val cx = if (place == from) dragX else centers[place]
                    glyph(NavGlyphs.of(kind), Offset(cx, size.height / 2f), s, if (opts.accentGlyphs) accent else ink, stroke)
                }
            }
            // One node for each button, for TalkBack (the glyphs are drawn above, on one canvas).
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                for (place in 0 until n) {
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .semantics {
                                contentDescription = names[place]
                                customActions = buildList {
                                    if (place > 0) add(CustomAccessibilityAction(moveLeft) { swap(place, place - 1); true })
                                    if (place < n - 1) add(CustomAccessibilityAction(moveRight) { swap(place, place + 1); true })
                                }
                            }
                            .testTag("gestures:navorder:$place"),
                        contentAlignment = Alignment.Center,
                    ) {}
                }
            }
        }
        SettingHint(stringResource(R.string.gest_navbar_order_hint), Modifier.padding(top = 2.dp))
        // How many buttons, and which one sits in each place.
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            StepperSetting(
                label = stringResource(R.string.nav_count_t), value = "$n",
                onDecrement = { change(order.dropLast(1)) },
                onIncrement = { change(order + (NavButtons.Kind.entries.map { it.code }.firstOrNull { it !in order } ?: return@StepperSetting)) },
                canDecrement = n > NavButtons.MIN, canIncrement = n < NavButtons.MAX,
                hint = stringResource(R.string.nav_count_h), tag = "gestures:navcount", id = "nav.count",
            )
            val kinds = NavButtons.Kind.entries
            val kindNames = kinds.map { navKindName(it) }
            order.forEachIndexed { place, c ->
                DropdownSetting(
                    label = stringResource(R.string.nav_place_t, place + 1), options = kindNames, selected = kinds.indexOfFirst { it.code == c }.coerceAtLeast(0),
                    onSelect = { i ->
                        val picked = kinds[i].code
                        val at = order.indexOf(picked)
                        // A button that sits elsewhere changes places with this one; a new one takes the place.
                        if (at >= 0) swap(place, at) else change(order.replaceRange(place, place + 1, picked.toString()).toString())
                    },
                    tag = "gestures:navplace:$place", id = if (place == 0) "nav.place" else null,
                )
            }
            SettingHint(stringResource(R.string.nav_place_h))
        }
    } }
}

/** The colour of the bar in miniature and of its signs, as the style of the real one gives them. */
@Composable
internal fun previewColors(style: NavBarStyle, opts: NavBarOpts): Pair<Color, Color> {
    val dark = LocalMetroColors.current.dark
    return when (style) {
        NavBarStyle.Light -> Color(0xFFE6E6E6) to Color(0xFF202020)
        NavBarStyle.Dark -> Color.Black to Color.White
        NavBarStyle.Phone -> if (dark) Color(0xFF1F1F1F) to Color.White else Color(0xFFDDDDDD) to Color(0xFF202020)
        NavBarStyle.Transparent -> LocalMetroColors.current.surface to LocalMetroColors.current.foreground
        NavBarStyle.Auto -> if (dark) Color.Black to Color.White else Color(0xFFE6E6E6) to Color(0xFF202020)
    }
}

/** One sign of the bar, drawn from the shapes of [NavGlyphs] (the bar over the apps draws the same ones with its own canvas). */
internal fun DrawScope.glyph(prims: List<NavGlyphs.Prim>, center: Offset, s: Float, color: Color, strokeWidth: Float) {
    val line = Stroke(strokeWidth, cap = StrokeCap.Square)
    for (p in prims) when (p) {
        is NavGlyphs.Line -> drawLine(color, Offset(center.x + p.x1 * s, center.y + p.y1 * s), Offset(center.x + p.x2 * s, center.y + p.y2 * s), strokeWidth, StrokeCap.Square)
        is NavGlyphs.Box -> drawRect(color, Offset(center.x + p.left * s, center.y + p.top * s), Size((p.right - p.left) * s, (p.bottom - p.top) * s), style = if (p.filled) Fill else line)
        is NavGlyphs.Round -> drawCircle(color, p.radius * s, Offset(center.x + p.cx * s, center.y + p.cy * s), style = if (p.filled) Fill else line)
        is NavGlyphs.Path -> drawPath(Path().apply { p.points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(center.x + x * s, center.y + y * s) else lineTo(center.x + x * s, center.y + y * s) } }, color, style = line)
    }
}
