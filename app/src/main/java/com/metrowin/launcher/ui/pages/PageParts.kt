package com.metrowin.launcher.ui.pages

import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import com.metrowin.launcher.ui.components.Spacing
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.components.topBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.pageBackground

/**
 * A page of the launcher that fills the screen, the way the Forecast page does: a small heading, the title in large light type
 * and the content below, on the page background of the look in use. It swallows the touches, so nothing underneath reacts.
 */
@Composable
fun PageFrame(header: String, title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .pageBackground()
            .pointerInput(Unit) { detectTapGestures { } }
            .topBarsPadding()
            .navigationBarsPadding()
            .cutoutSidesPadding()
            .centeredContent()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = pageSide(24.dp)),
    ) {
        MetroText(header, size = MetroType.Note, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 28.dp))
        MetroText(title, size = MetroType.Title, maxLines = 2, lineHeight = 40.sp, modifier = Modifier.padding(top = 2.dp, bottom = Spacing.Large).testTag("page:title"))
        content()
    }
}

/** A small choice among several, lit when it is the one in use: a length, a time, a source. */
@Composable
fun PageChip(text: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.testTag(tag).semantics { if (selected) this.selected = true }.metroPress(onClick = onClick).litFill(selected).padding(horizontal = 14.dp, vertical = Spacing.Medium),
        contentAlignment = Alignment.Center,
    ) {
        MetroText(text, size = MetroType.Body, weight = FontWeight.Normal, color = if (selected) onAccent() else LocalMetroColors.current.foreground)
    }
}

/** "A permission is missing", said the same way everywhere: why, and the button that asks for it. */
@Composable
fun PermissionAsk(text: String, tag: String, onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MetroText(text, size = 18.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
        MetroButton(stringResource(R.string.page_allow), Modifier.fillMaxWidth().testTag(tag), onClick = onAllow)
    }
}

/** A line of small subdued text under something. */
@Composable
fun PageNote(text: String, modifier: Modifier = Modifier) {
    MetroText(text, size = MetroType.Note, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE, lineHeight = 19.sp, modifier = modifier)
}
