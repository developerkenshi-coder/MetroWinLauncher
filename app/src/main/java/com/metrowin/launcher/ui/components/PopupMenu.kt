package com.metrowin.launcher.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.MotionTable
import com.metrowin.launcher.ui.anim.Surface
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.panel

/**
 * The panel of every pop-up menu of the launcher (the menu of an app, the menu of a row in a mini app, and the next ones): the surface and
 * the frame of the look in use, a fade and a small growth when it opens, and a scroll when the entries do not fit. Fill it with [MenuItem].
 */
@Composable
fun MenuPanel(modifier: Modifier = Modifier, tag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val reduce = LocalReduceMotion.current
    val edge = LocalMetroColors.current.subtle.copy(alpha = 0.7f)
    val shown = remember { Animatable(if (reduce) 1f else 0f) }
    val timing = MotionTable.timing(Surface.Menu, LocalStyle.current.kind, reduce)
    LaunchedEffect(Unit) { if (!reduce) shown.animateTo(1f, metroTween(durationMillis = timing.inMs, easing = Motion.Decelerate)) }
    val order = remember { IntArray(1) }
    val page = LocalMetroColors.current
    val classic = LocalStyle.current.isClassic
    // A dark theme stays dark everywhere; only the light one turns its menu over.
    val inks = if (!classic || page.dark) page else page.copy(
        dark = true, background = page.foreground, foreground = page.background, surface = page.foreground,
        subtle = Color(0xFF999999),
    )
    CompositionLocalProvider(LocalMenuOrder provides order, LocalMetroColors provides inks) {
    Column(
        modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .fillMaxWidth()
            .graphicsLayer {
                // Windows Phone unrolls its menu downwards; the other looks grow a little.
                if (classic) {
                    scaleY = OPEN_FROM + (1f - OPEN_FROM) * shown.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                } else {
                    val grow = POP_FROM + (1f - POP_FROM) * shown.value
                    scaleX = grow
                    scaleY = grow
                }
                alpha = shown.value
            }
            .panel()
            // A thin line along the top edge, as the menu of an application bar of Windows Phone has it.
            .drawBehind { drawLine(edge, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .heightIn(max = menuMaxHeight())
            .verticalScroll(rememberScrollState())
            .padding(vertical = Spacing.Medium),
        content = content,
    )
    }
}

/** Counts the entries of the [MenuPanel] as they are first composed, so that each one knows its place in the cascade. Null outside a panel. */
private val LocalMenuOrder = staticCompositionLocalOf<IntArray?> { null }

/**
 * An entry of a [MenuPanel]: at least 48 dp high, so that a finger finds it, and growing with the text when this is made bigger. [checked] true
 * puts a tick at its end (a choice that is on); a [enabled] false entry is grey and cannot be touched.
 */
@Composable
fun MenuItem(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null, checked: Boolean? = null, enabled: Boolean = true) {
    // Windows Phone: the entry that is touched fills with the accent.
    var pressed by remember { mutableStateOf(false) }
    val lit = pressed && enabled && LocalStyle.current.isClassic
    // In a panel the entries come in one after the other, not all together.
    val order = LocalMenuOrder.current
    val reduce = LocalReduceMotion.current
    val cascade = remember { Animatable(if (order == null || reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (cascade.value < 1f) {
            kotlinx.coroutines.delay(CASCADE_STEP_MS * (order!![0]++).coerceAtMost(CASCADE_MAX).toLong())
            cascade.animateTo(1f, metroTween(durationMillis = CASCADE_MS, easing = Motion.Decelerate))
        }
    }
    Box(
        modifier.graphicsLayer { alpha = cascade.value * (if (enabled) 1f else DISABLED_ALPHA); translationY = (1f - cascade.value) * 10.dp.toPx() }.fillMaxWidth().heightIn(min = 48.dp).then(if (lit) Modifier.background(LocalAccent.current) else Modifier)
            .metroPress(onClick = onClick, enabled = enabled, onPressedChange = { pressed = it }).padding(horizontal = Spacing.Page, vertical = Spacing.Large),
        contentAlignment = Alignment.CenterStart,
    ) {
        val ink = if (lit) onAccent() else color ?: LocalMetroColors.current.foreground
        MetroText(text, size = MENU_TEXT, color = ink)
        if (checked == true) Box(Modifier.align(Alignment.CenterEnd)) { MarkIcon(Mark.Check, 20.dp, color = ink) }
    }
}

/** A thin line between two groups of entries. */
@Composable
fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.Page, vertical = Spacing.Small).height(1.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.4f)))
}

/** A menu is as tall as 440 dp, and never more than 60 % of the screen: on a phone on its side it would cover the bar and the page. */
@Composable
internal fun menuMaxHeight(): androidx.compose.ui.unit.Dp = minOf(MENU_MAX_HEIGHT, (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * MENU_MAX_SHARE).dp)

private const val DISABLED_ALPHA = 0.4f
private const val MENU_MAX_SHARE = 0.6f
/** The entries of a menu are 21 sp. */
private val MENU_TEXT = 21.sp
private const val POP_FROM = 0.94f
private const val OPEN_FROM = 0.4f
private const val CASCADE_STEP_MS = 35
private const val CASCADE_MAX = 8
private const val CASCADE_MS = 180
private val MENU_MAX_HEIGHT = 440.dp
