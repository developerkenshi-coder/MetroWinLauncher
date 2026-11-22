package com.metrowin.launcher.maps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import java.util.Locale

/** The signs a list may have; the first (a dot) means none: the first letter of its name is shown instead. */
internal val LIST_ICONS = listOf("·", "food", "cafe", "hotel", "supermarket", "home", "work", "car", "bike", "foot", "transit", "camera")

/** The sign after [icon] in [LIST_ICONS], the first again after the last; an unknown one goes back to the dot. */
internal fun nextIcon(icon: String?) = LIST_ICONS[(LIST_ICONS.indexOf(icon ?: "·") + 1) % LIST_ICONS.size]

/** The title of a named list: its sign in a square of its color (a touch changes the sign), its name, and the button that shares it (or takes an empty one away). */
@Composable
internal fun ListHeader(name: String, tint: Color, icon: String?, empty: Boolean, onIcon: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val change = stringResource(R.string.mp9_list_icon)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(TOUCH).background(tint).metroPress(onClick = onIcon).testTag("maps:list:icon").semantics(mergeDescendants = true) { contentDescription = change; role = Role.Button },
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null && hasGlyph(icon)) Glyph(icon, 26.dp, Color.White) else MetroText(name.take(1).uppercase(Locale.getDefault()), size = 20.sp, color = Color.White)
        }
        PageNote(name.uppercase(Locale.getDefault()), Modifier.weight(1f).testTag("maps:saved:list"))
        if (empty) PageChip(stringResource(R.string.mp9_list_delete), false, "maps:list:delete") { onDelete() }
        else PageChip(stringResource(R.string.mp9_list_share), false, "maps:list:share") { onShare() }
    }
}

/** A chip that opens a name field for the list [name]; false from [onRename] says the name is taken. */
@Composable
internal fun RenameList(name: String, onRename: (String) -> Boolean) {
    var open by remember { mutableStateOf(false) }
    var text by remember(name) { mutableStateOf(name) }
    var taken by remember { mutableStateOf(false) }
    PageChip(stringResource(R.string.mp9_list_rename), open, "maps:list:rename") { open = !open }
    if (open) {
        MetroTextField(text, { text = it.take(30); taken = false }, stringResource(R.string.mp2_list_name), Modifier.fillMaxWidth().testTag("maps:list:rename:name"))
        if (taken) PageNote(stringResource(R.string.mp9_list_rename_taken))
        Wide(stringResource(R.string.mp9_list_rename_apply), ButtonRole.Primary, "maps:list:rename:apply") { if (text.isNotBlank()) { taken = !onRename(text.trim()); open = taken } }
    }
}

/** The formats a list is shared as: a text, or a file in the formats of the favorites. */
@Composable
internal fun ShareFormats(onPick: (PlaceFormat?) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip("TXT", false, "maps:list:share:txt") { onPick(null) }
        PlaceFormat.entries.forEach { f -> PageChip(f.extension.uppercase(), false, "maps:list:share:${f.extension}") { onPick(f) } }
    }
}

/** A button that opens a name field for a new list, with two names to start from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewList(onCreate: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Wide(stringResource(R.string.mp9_list_new), tag = "maps:list:new") { open = !open }
    if (open) {
        MetroTextField(name, { name = it.take(30) }, stringResource(R.string.mp2_list_name), Modifier.fillMaxWidth().testTag("maps:list:name"))
        val ideas = listOf(stringResource(R.string.mp9_list_s1), stringResource(R.string.mp9_list_s2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ideas.forEachIndexed { i, idea -> PageChip(idea, false, "maps:list:idea:$i") { name = idea } }
        }
        Wide(stringResource(R.string.mp9_list_create), ButtonRole.Primary, "maps:list:create") { if (name.isNotBlank()) { onCreate(name.trim()); name = ""; open = false } }
    }
}
