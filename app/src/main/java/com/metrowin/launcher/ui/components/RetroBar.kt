package com.metrowin.launcher.ui.components

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import com.metrowin.launcher.ui.theme.onAccent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroCollapse
import com.metrowin.launcher.ui.anim.metroExpand
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.util.Locale

/** Windows Phone shows at most four icon buttons; whatever else the bar has goes to its text items. */
internal const val RETRO_BUTTONS = 4

/**
 * The application bar of Windows Phone, as the guidelines draw it: a row of round icon buttons without names and a "…" at the
 * right end. The "…" opens the bar: the names appear under the buttons and the text items (all lowercase) slide up from under
 * them. Touching it again, or scrolling the bar up and down with a finger, opens and closes it; Back and a touch on the page close it.
 * With the minimized look ([ActionBarStyle.RetroMin]) the bar rests as a thin strip with only the "…".
 */
@Composable
internal fun RetroBar(buttons: List<AppBarItem>, items: List<AppBarItem>, modifier: Modifier = Modifier, status: String? = null, overlay: Boolean = false) {
    if (buttons.isEmpty() && items.isEmpty()) return
    val choices = AppBarOptions.current()
    val accentBar = choices.retroAccent && !overlay
    val base = LocalMetroColors.current
    val ink = if (accentBar) onAccent() else base.foreground
    // On the accent the page's colours would not read: the bar and its menu have their own ink.
    CompositionLocalProvider(LocalMetroColors provides if (accentBar) base.copy(foreground = ink, subtle = ink.copy(alpha = 0.7f)) else base) {
        RetroBarBody(buttons, items, modifier, status, overlay, accentBar, ink, choices)
    }
}

@Composable
private fun RetroBarBody(buttons: List<AppBarItem>, items: List<AppBarItem>, modifier: Modifier, status: String?, overlay: Boolean, accentBar: Boolean, ink: Color, choices: AppBarChoices) {
    val colors = LocalMetroColors.current
    var open by rememberSaveable { mutableStateOf(choices.namesAlways) }
    val reduced = LocalReduceMotion.current
    val host = LocalBarHost.current
    BarOpen(open && !choices.namesAlways, host) { open = false }
    // Minimized: at rest only a thin strip with the "…"; open, the bar is the full one.
    val minimized = LocalActionBar.current == ActionBarStyle.RetroMin
    val collapsed = minimized && !open
    val scale = choices.scale / 100f
    val stroke = (choices.stroke / 10f).dp
    val barColor = if (accentBar) LocalAccent.current else if (overlay) colors.background.copy(alpha = OVERLAY_ALPHA) else retroBackground()
    // A finger dragged up opens the bar, down closes it.
    var drag by remember { mutableFloatStateOf(0f) }
    Column(
        modifier.fillMaxWidth().background(barColor).animateContentSize()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -SWIPE_PX) open = true else if (drag > SWIPE_PX && !choices.namesAlways) open = false },
                    onVerticalDrag = { _, amount -> drag += amount },
                )
            },
    ) {
        AnimatedVisibility(open && items.isNotEmpty(), enter = metroExpand, exit = metroCollapse) {
            // Five items fit without scrolling, as the guidelines ask; more of them scroll inside this height.
            Column(Modifier.heightIn(max = minOf(MENU_ITEM * 5, menuMaxHeight())).verticalScroll(rememberScrollState()).testTag("retro:menu")) {
                // The entry of the common menu panel, lowercase as the bar of Windows Phone has it.
                BarMenuEntries(items, retro = true) { if (!choices.namesAlways) open = false }
            }
        }
        // The line of status (offline, 3 selected) is above the buttons, where it has the whole width.
        status?.let { MetroText(it, size = MetroType.Caption, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(start = Spacing.Large, top = Spacing.Medium).testTag("appbar:status")) }
        Row(Modifier.fillMaxWidth().padding(start = Spacing.Medium), verticalAlignment = Alignment.Top) {
            if (!collapsed) Row(Modifier.weight(1f).widthIn(max = PageMaxWidth), horizontalArrangement = Arrangement.SpaceEvenly) {
                buttons.forEachIndexed { index, item ->
                    val state = remember { BarPress() }.also { it.item = item }
                    // Pressed, the circle fills with the colour of the text and the sign takes the colour of the bar, as on Windows Phone.
                    Column(
                        Modifier.weight(1f).testTag("retro:button:$index").barEntrance(index)
                            .barPress(state, labelHidden = !open, after = { if (minimized && !choices.namesAlways) open = false })
                            .padding(horizontal = Spacing.Small).barSemantics(item),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BarCircle(state, BUTTON * scale, 18.dp * scale, stroke, signOn = barColor, ink = ink, modifier = Modifier.padding(top = (BAR_HEIGHT - BUTTON * scale) / 2))
                        // The names are under the buttons only while the bar is open.
                        // They slide down from under the buttons as the bar rises.
                        AnimatedVisibility(
                            open,
                            enter = if (reduced) EnterTransition.None else slideInVertically(metroTween(260)) { -it } + expandVertically(metroTween(260)) + fadeIn(metroTween(260)),
                            exit = if (reduced) ExitTransition.None else slideOutVertically(metroTween(180, easing = Motion.Accelerate)) { -it } + shrinkVertically(metroTween(180, easing = Motion.Accelerate)) + fadeOut(metroTween(180)),
                        ) { FontScaleAtMost(TextScaleCap.BAR) { MetroText(item.label.sentenceCase(), size = MetroType.Micro, weight = FontWeight.Normal, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = ink, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)) } }
                        Box(Modifier.padding(bottom = if (open) 0.dp else (BAR_HEIGHT - BUTTON * scale) / 2))
                    }
                }
            }
            val description = stringResource(if (open) R.string.edit_more_hide else R.string.edit_more_show)
            val state = stringResource(if (open) R.string.bar_opened else R.string.bar_closed)
            Box(
                // Collapsed, the whole strip is the touch target, the dots at its end.
                (if (collapsed) Modifier.weight(1f).height(MIN_HEIGHT) else Modifier.size(width = 48.dp, height = BAR_HEIGHT))
                    .testTag("retro:more").semantics { contentDescription = description; stateDescription = state; liveRegion = LiveRegionMode.Polite }
                    .metroPress(onClick = { open = !open }, onLongClick = rememberStyleCycle()),
                contentAlignment = if (collapsed) Alignment.CenterEnd else Alignment.Center,
            ) {
                // Three dots drawn, not typed: they do not depend on the font.
                val dots = ink
                Canvas(Modifier.padding(end = if (collapsed) 12.dp else 0.dp).size(width = 24.dp, height = 6.dp)) {
                    val radius = 2.dp.toPx()
                    repeat(3) { i -> drawCircle(dots, radius, Offset(radius + i * (size.width - 2 * radius) / 2f, size.height / 2f)) }
                }
            }
        }
    }
}

/** The grey of the bar in the theme of the phone (Windows Phone's own, not the accent). */
@Composable
internal fun retroBackground(): Color = if (LocalMetroColors.current.dark) Color(0xFF1F1F1F) else Color(0xFFDDDDDD)

// 72 pixels on a screen 480 wide, as in the guidelines, on the width of a phone of today.
private val BAR_HEIGHT = 56.dp
private val MIN_HEIGHT = 32.dp
private val BUTTON = 38.dp
private val MENU_ITEM = 48.dp
private const val SWIPE_PX = 40f
private const val OVERLAY_ALPHA = 0.55f
