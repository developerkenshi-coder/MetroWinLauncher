package com.metrowin.launcher.ui.start

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.onAccent
import kotlin.math.roundToInt

/** Two fingers drawn together: read before the tiles and the scrolling take the touches. */
internal fun Modifier.pinchOut(onPinch: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        var done = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                if (!done && zoom < 0.8f) {
                    done = true
                    onPinch()
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** The big names over the groups side by side: a touch shows them all, a long press drags the whole group to another place. */
@Composable
internal fun SideTitles(
    cells: List<StartCell>, titles: List<String>, starts: List<Int>, stepPx: Float, headerPx: Float, columns: Int,
    onOverview: () -> Unit, onMove: ((String, String) -> Unit)?,
) {
    // The title of each group and the tile that carries it; the group before the first title has neither.
    val heads = titles.indices.filter { titles[it].isNotEmpty() }
    val skipped = starts.size - heads.size
    val move by rememberUpdatedState(onMove)
    val currentHeads by rememberUpdatedState(heads.map { cells[it].entryId })
    val currentStarts by rememberUpdatedState(starts.drop(skipped))
    val before = stringResource(R.string.tablet_group_before)
    val after = stringResource(R.string.tablet_group_after)
    heads.forEachIndexed { n, index ->
        val id = cells[index].entryId
        key(id) {
            val x = starts[n + skipped] * stepPx
            val end = starts.getOrNull(n + skipped + 1)?.minus(1) ?: columns
            var dragged by remember { mutableFloatStateOf(0f) }
            val width = with(LocalDensity.current) { ((end - starts[n + skipped]) * stepPx).toDp() }
            val currentX by rememberUpdatedState(x)
            MetroText(
                if (LocalStyle.current.isClassic) titles[index].lowercase() else titles[index], size = 26.sp, maxLines = 1,
                modifier = Modifier
                    .offset { IntOffset((x + dragged).roundToInt(), 0) }
                    .width(width)
                    .height(with(LocalDensity.current) { headerPx.toDp() })
                    .clickable(onClick = onOverview)
                    .then(
                        if (onMove == null) Modifier else Modifier.pointerInput(id) {
                            detectDragGesturesAfterLongPress(
                                onDrag = { change, amount -> change.consume(); dragged += amount.x },
                                onDragCancel = { dragged = 0f },
                                onDragEnd = {
                                    // The group whose column the middle of a title as wide as three tiles is over.
                                    val at = currentX + dragged + stepPx * 1.5f
                                    val target = currentStarts.indexOfLast { it * stepPx <= at }.coerceAtLeast(0)
                                    dragged = 0f
                                    currentHeads.getOrNull(target)?.takeIf { it != id }?.let { move?.invoke(id, it) }
                                },
                            )
                        },
                    )
                    .wrapContentHeight(Alignment.Bottom)
                    .padding(start = 4.dp, bottom = 4.dp)
                    .semantics {
                        heading()
                        val actions = buildList {
                            if (onMove != null && n > 0) add(CustomAccessibilityAction(before) { move?.invoke(id, currentHeads[n - 1]); true })
                            if (onMove != null && n < heads.lastIndex) add(CustomAccessibilityAction(after) { move?.invoke(id, currentHeads[n + 1]); true })
                        }
                        customActions = actions
                    }
                    .testTag("group:${titles[index]}"),
            )
        }
    }
}

/** All the groups at a glance (the semantic zoom of Windows 8): a touch on one goes there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupOverview(cells: List<StartCell>, titles: List<String>, starts: List<Int>, onClose: () -> Unit, onJump: (Int) -> Unit) {
    val heads = titles.indices.filter { titles[it].isNotEmpty() }
    // Where each group begins among the tiles: the unnamed one first, when there is one.
    val from = if (starts.size > heads.size) listOf(0) + heads else heads
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(LocalMetroColors.current.background.copy(alpha = 0.96f)).clickable(onClick = onClose).testTag("groups:overview")) {
            FlowRow(
                Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                from.forEachIndexed { n, index ->
                    val count = cells.subList(index, from.getOrElse(n + 1) { cells.size }).count { it.isTopLevel }
                    val name = titles[index].ifEmpty { stringResource(R.string.panorama_start) }
                    Box(
                        Modifier.size(200.dp, 140.dp).background(LocalAccent.current).clickable { onJump(starts[n]) }.padding(12.dp).testTag("overview:$n"),
                    ) {
                        MetroText(count.toString(), size = 40.sp, color = onAccent(), modifier = Modifier.align(Alignment.TopEnd))
                        MetroText(name, size = 22.sp, maxLines = 2, color = onAccent(), modifier = Modifier.align(Alignment.BottomStart))
                    }
                }
            }
        }
    }
}
