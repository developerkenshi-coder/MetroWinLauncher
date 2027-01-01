package com.metrowin.launcher.ui.start

import com.metrowin.launcher.ui.theme.sheet
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors

/**
 * The bar at the bottom of Start while several tiles are being picked for a folder: what to do, how many are picked, the
 * button that makes the folder (once there are enough), and the one that gives up. [joining] is true when one of the
 * picked entries is already a folder, and the others will be added to it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderPickBar(
    picked: Int,
    canCreate: Boolean,
    joining: Boolean,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** Other texts for the same bar (the apps picked to pin to Start); null keeps the folder ones. */
    hint: String? = null,
    createLabel: String? = null,
    /** More things to do with what was picked (tablets). */
    extra: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val colors = LocalMetroColors.current
    Column(
        modifier
            .fillMaxWidth()
            .sheet()
            // Swallow touches so the tiles behind the bar do not react.
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MetroText(
            hint ?: stringResource(if (joining) R.string.folder_pick_hint_folder else R.string.folder_pick_hint),
            size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2,
            modifier = Modifier.testTag("folderpick:hint"),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            MetroText(
                pluralStringResource(R.plurals.folder_pick_count, picked, picked), size = 20.sp, color = LocalAccent.current,
                modifier = Modifier.weight(1f).testTag("folderpick:count"),
            )
            Box(Modifier.metroPress(onClick = onCancel).padding(horizontal = 10.dp, vertical = 10.dp).testTag("folderpick:cancel")) {
                MetroText(stringResource(R.string.folder_pick_cancel), size = 18.sp, weight = FontWeight.Normal, color = colors.subtle)
            }
            extra.forEach { (name, action) -> MetroButton(name, Modifier.alpha(if (picked > 0) 1f else 0.4f)) { if (picked > 0) action() } }
            MetroButton(
                createLabel ?: stringResource(R.string.folder_pick_create),
                Modifier.alpha(if (canCreate) 1f else 0.4f).semantics { if (!canCreate) disabled() }.testTag("folderpick:create"),
            ) { if (canCreate) onCreate() }
        }
    }
}

/**
 * The bar while tiles are picked to be moved to another Start screen: what to do, how many are picked, and one button for each of the other
 * screens (Start 1, Start 2...). A long press on a tile picks the whole group it is in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovePickBar(
    picked: Int,
    screens: Int,
    current: Int,
    onMove: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** Large screens: the picked tiles to the beginning (false) or the end (true) of the screen in view. */
    onEdge: ((Boolean) -> Unit)? = null,
) {
    val colors = LocalMetroColors.current
    Column(
        modifier
            .fillMaxWidth()
            .sheet()
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MetroText(
            stringResource(R.string.move_pick_hint),
            size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3,
            modifier = Modifier.testTag("movepick:hint"),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            MetroText(
                pluralStringResource(R.plurals.folder_pick_count, picked, picked), size = 20.sp, color = LocalAccent.current,
                modifier = Modifier.testTag("movepick:count"),
            )
            Box(Modifier.metroPress(onClick = onCancel).padding(horizontal = 10.dp, vertical = 10.dp).testTag("movepick:cancel")) {
                MetroText(stringResource(R.string.folder_pick_cancel), size = 18.sp, weight = FontWeight.Normal, color = colors.subtle)
            }
            (0 until screens).filter { it != current }.forEach { screen ->
                MetroButton(
                    stringResource(R.string.move_pick_to, screen + 1),
                    Modifier.alpha(if (picked > 0) 1f else 0.4f).semantics { if (picked == 0) disabled() }.testTag("movepick:to:$screen"),
                ) { if (picked > 0) onMove(screen) }
            }
            onEdge?.let { edge ->
                listOf(false to R.string.tablet_move_start, true to R.string.tablet_move_end).forEach { (toEnd, label) ->
                    MetroButton(
                        stringResource(label),
                        Modifier.alpha(if (picked > 0) 1f else 0.4f).semantics { if (picked == 0) disabled() }.testTag("movepick:edge:$toEnd"),
                    ) { if (picked > 0) edge(toEnd) }
                }
            }
        }
    }
}
