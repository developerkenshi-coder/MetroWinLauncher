package com.metrowin.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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

/** The bar while a list has a selection: how many, the cross that clears it first, then the actions on what is selected. */
@Composable
fun AppBarSelection(count: Int, items: List<AppBarItem>, onClear: () -> Unit, modifier: Modifier = Modifier, menu: List<AppBarItem> = emptyList()) {
    AppBar(
        listOf(AppBarItem(Mark.Close, stringResource(R.string.bar_clear), onClear)) + items, modifier, menu,
        status = stringResource(R.string.bar_selected, count),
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

/** The search of a list, in the place of its bar: a box to write in, the tick that searches and the cross that closes. */
@Composable
fun AppBarSearch(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, placeholder: String = stringResource(R.string.bar_search), onSubmit: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().background(retroBackground()).padding(Spacing.Medium).testTag("appbar:search")) {
        MetroTextField(query, onQuery, placeholder, onSearch = onSubmit ?: {})
        Row(Modifier.fillMaxWidth().padding(top = Spacing.Small), horizontalArrangement = Arrangement.End) {
            MetroText(
                stringResource(R.string.bar_cancel).lowercase(java.util.Locale.getDefault()), size = MetroType.Body,
                modifier = Modifier.testTag("appbar:search:close").semantics { contentDescription = "close" }.metroPress(onClick = onClose).padding(Spacing.Large),
            )
        }
    }
}

private const val UNDO_MS = 5_000L
