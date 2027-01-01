package com.metrowin.launcher.ui.apps

import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.anim.MotionSpeed
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.core.Animatable
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.components.GlyphIcon
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.delay

/** Squares per row of the grid: more when the screen is wide, so the rows still fit without a scroll. */
fun jumpColumns(landscape: Boolean): Int = if (landscape) 7 else 4

/** The cell that is not a letter: the last app opened. */
const val RECENT_KEY = "recent"

/**
 * The jump list: every letter in a grid, the ones that have apps in the accent colour. It opens
 * when a letter header of the app list is tapped, and the squares flip in one after the other.
 */
@Composable
fun JumpList(
    keys: List<String>,
    available: Set<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** The star, first in the grid, takes you to the app opened last. It is off when there is none. */
    hasRecent: Boolean = false,
    onPickRecent: () -> Unit = {},
    /** False for a list that has no "last opened" (the contacts): the grid starts with the first letter. */
    showRecent: Boolean = true,
    /** Large screens: a small panel at this point of the window (the header that was touched) instead of the whole screen. */
    anchor: androidx.compose.ui.geometry.Offset? = null,
) {
    val currentDismiss by rememberUpdatedState(onDismiss)
    // As on the phone the squares flip away before the list comes back, the one chosen last of all.
    val reduced = LocalReduceMotion.current
    var leaving by remember { mutableStateOf<Pair<String?, () -> Unit>?>(null) }
    fun leave(chosen: String?, then: () -> Unit) {
        if (reduced) then() else if (leaving == null) leaving = chosen to then
    }
    LaunchedEffect(leaving) {
        val out = leaving ?: return@LaunchedEffect
        delay(((JUMP_LAST_MS + JUMP_OUT_MS) / MotionSpeed.factor).toLong())
        out.second()
        // Still here (the caller kept the list): the squares come back.
        leaving = null
    }
    val columns = if (anchor != null) ANCHORED_COLUMNS else jumpColumns(LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE)
    Box(
        modifier
            .fillMaxSize()
            .background(LocalMetroColors.current.background.copy(alpha = 0.8f))
            .pointerInput(Unit) { detectTapGestures { leave(null) { currentDismiss() } } },
    ) {
        Column(
            Modifier
                .then(
                    if (anchor == null) Modifier.fillMaxSize() else Modifier.layout { measurable, c ->
                        val width = minOf(c.maxWidth, ANCHORED_WIDTH.roundToPx())
                        val panel = measurable.measure(c.copy(minWidth = width, maxWidth = width, minHeight = 0))
                        layout(c.maxWidth, c.maxHeight) {
                            panel.place(anchor.x.toInt().coerceIn(0, c.maxWidth - width), anchor.y.toInt().coerceIn(0, (c.maxHeight - panel.height).coerceAtLeast(0)))
                        }
                    }.background(LocalMetroColors.current.background).testTag("jump:anchored"),
                )
                .verticalScroll(rememberScrollState())
                .topBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            ((if (showRecent) listOf(RECENT_KEY) else emptyList()) + keys).chunked(columns).forEachIndexed { rowIndex, rowKeys ->
                Row(Modifier.fillMaxWidth()) {
                    rowKeys.forEachIndexed { colIndex, key ->
                        JumpCell(
                            key = key,
                            enabled = if (key == RECENT_KEY) hasRecent else key in available,
                            order = rowIndex * columns + colIndex,
                            onPick = { leave(key) { if (key == RECENT_KEY) onPickRecent() else onPick(key) } },
                            leaving = leaving != null,
                            chosen = leaving?.first == key,
                            modifier = Modifier.weight(1f).padding(3.dp),
                        )
                    }
                    repeat(columns - rowKeys.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun JumpCell(key: String, enabled: Boolean, order: Int, onPick: (String) -> Unit, leaving: Boolean, chosen: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    val away = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        delay(order * 16L)
        away.animateTo(0f, metroTween(durationMillis = 300, easing = Motion.Decelerate))
    }
    val left = remember { booleanArrayOf(false) }
    LaunchedEffect(leaving) {
        if (!leaving) {
            if (left[0]) away.animateTo(0f, metroTween(durationMillis = 300, easing = Motion.Decelerate))
            return@LaunchedEffect
        }
        left[0] = true
        delay(((if (chosen) JUMP_LAST_MS else (order * 8L).coerceAtMost(JUMP_LAST_MS)) / MotionSpeed.factor).toLong())
        away.animateTo(1f, metroTween(durationMillis = JUMP_OUT_MS, easing = Motion.ExpoIn))
    }
    Box(
        modifier
            .aspectRatio(1f)
            .testTag("jump:$key")
            .graphicsLayer {
                // Each square flips up around its top edge.
                transformOrigin = TransformOrigin(0.5f, 0f)
                rotationX = 90f * away.value
                cameraDistance = Motion.CAMERA * density
                alpha = 1f - away.value
            }
            .then(if (enabled) Modifier.metroPress(onClick = { onPick(key) }) else Modifier)
            .litFill(enabled),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (enabled) onAccent() else colors.subtle.copy(alpha = 0.5f)
        if (key == RECENT_KEY) GlyphIcon(Glyph.Star, 30.dp, color = tint) else MetroText(key.lowercase(), size = 30.sp, color = tint)
    }
}

private const val ANCHORED_COLUMNS = 5
private val ANCHORED_WIDTH = 360.dp
private const val JUMP_LAST_MS = 200L
private const val JUMP_OUT_MS = 150
