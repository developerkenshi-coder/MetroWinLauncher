package com.metrowin.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.delay

/** The bar of a form: the tick that saves (the main action, off while [okEnabled] is false) and the cross that gives it up. */
@Composable
fun ConfirmBar(onOk: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, okEnabled: Boolean = true) {
    AppBar(
        listOf(
            AppBarItem(Mark.Check, stringResource(R.string.bar_ok), onOk).enabled(okEnabled).primary(),
            AppBarItem(Mark.Close, stringResource(R.string.bar_cancel), onCancel),
        ),
        modifier,
    )
}

/** The note that follows a deletion or a move: [message] and "undo", for [UNDO_MS] ms, then [onDone]. Put it just above the bar; the caller keeps what was removed. */
@Composable
fun UndoBar(message: String, onUndo: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(message) {
        delay(UNDO_MS)
        done()
    }
    Row(
        modifier.fillMaxWidth().background(colors.surface).padding(horizontal = Spacing.Page, vertical = Spacing.Large).testTag("appbar:undo"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.Large),
    ) {
        MetroText(message, size = MetroType.Note, maxLines = 2, modifier = Modifier.weight(1f))
        MetroText(
            stringResource(R.string.bar_undo).lowercase(java.util.Locale.getDefault()), size = MetroType.Body, color = LocalAccent.current,
            modifier = Modifier.testTag("appbar:undo:button").metroPress(onClick = { onUndo(); onDone() }).padding(Spacing.Medium),
        )
    }
}

private const val UNDO_MS = 5_000L
