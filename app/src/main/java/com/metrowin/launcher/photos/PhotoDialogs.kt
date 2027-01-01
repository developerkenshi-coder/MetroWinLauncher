package com.metrowin.launcher.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.metrowin.launcher.ui.components.ChoiceRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors

/** A box over a dimmed screen; a touch outside it, or Back, closes it. */
@Composable
internal fun HubDialog(onDismiss: () -> Unit, tag: String, content: @Composable () -> Unit) {
    BackHandler(onBack = onDismiss)
    val colors = LocalMetroColors.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).metroPress(onClick = onDismiss), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp).fillMaxWidth().background(colors.surface).metroPress(onClick = {}).padding(20.dp).testTag(tag),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

/** A question with a yes and a no. */
@Composable
internal fun ConfirmBox(text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) {
    HubDialog(onNo, "photos:ask") {
        MetroText(text, size = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(yes, Modifier.testTag("photos:ask:yes"), onClick = onYes)
            MetroButton(stringResource(R.string.ph_cancel), onClick = onNo)
        }
    }
}

/** A name to type: for a new album or category, or to rename one. */
@Composable
internal fun NameBox(title: String, initial: String, onOk: (String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    HubDialog(onCancel, "photos:name") {
        MetroText(title, size = 22.sp)
        MetroTextField(name, { name = it.take(60) }, stringResource(R.string.hf_name_hint), Modifier.testTag("photos:name:field"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.hf_ok), Modifier.testTag("photos:name:ok")) { if (name.isNotBlank()) onOk(name.trim()) }
            MetroButton(stringResource(R.string.ph_cancel), onClick = onCancel)
        }
    }
}

/** A passphrase to type, not kept anywhere (it is not saved with the screen) and shown as dots. */
@Composable
internal fun PassBox(title: String, note: String, onOk: (String) -> Unit, onCancel: () -> Unit) {
    var pass by androidx.compose.runtime.remember { mutableStateOf("") }
    HubDialog(onCancel, "photos:pass") {
        MetroText(title, size = 22.sp)
        MetroText(note, size = 14.sp, color = LocalMetroColors.current.subtle)
        MetroTextField(pass, { pass = it }, stringResource(R.string.hf_pass_hint), Modifier.testTag("photos:pass:field"), password = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.hf_ok), Modifier.testTag("photos:pass:ok")) { if (pass.length >= 4) onOk(pass) }
            MetroButton(stringResource(R.string.ph_cancel), onClick = onCancel)
        }
    }
}

/** The albums and categories to put pictures in, and a way to make a new album on the spot. */
@Composable
internal fun TargetBox(albums: List<HubAlbum>, onChosen: (HubAlbum) -> Unit, onNew: (String, AlbumKind) -> Unit, onCancel: () -> Unit) {
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    naming?.let { kind ->
        val made = AlbumKind.valueOf(kind)
        return NameBox(stringResource(if (made == AlbumKind.Album) R.string.hf_new_album else R.string.hf_new_category), "", { onNew(it, made) }, { naming = null })
    }
    val category = stringResource(R.string.hf_category_tag)
    var find by rememberSaveable { mutableStateOf("") }
    HubDialog(onCancel, "photos:target") {
        MetroText(stringResource(R.string.hf_add_to), size = 22.sp)
        if (albums.size > 8) MetroTextField(find, { find = it }, stringResource(R.string.ph_search_hint), Modifier.testTag("photos:target:search"))
        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(key = "new") {
                MetroText("+ " + stringResource(R.string.hf_new_album), size = 20.sp, color = LocalAccent.current, modifier = Modifier.fillMaxWidth().metroPress(onClick = { naming = AlbumKind.Album.name }).padding(vertical = 10.dp).testTag("photos:target:new"))
            }
            item(key = "new-category") {
                MetroText("+ " + stringResource(R.string.hf_new_category), size = 20.sp, color = LocalAccent.current, modifier = Modifier.fillMaxWidth().metroPress(onClick = { naming = AlbumKind.Category.name }).padding(vertical = 10.dp).testTag("photos:target:new-category"))
            }
            items(albums.filter { it.name.contains(find.trim(), ignoreCase = true) }, key = { it.id }) { album ->
                val label = if (album.kind == AlbumKind.Category) "${album.name} · $category" else album.name
                MetroText(label, size = 20.sp, maxLines = 1, modifier = Modifier.fillMaxWidth().metroPress(onClick = { onChosen(album) }).padding(vertical = 10.dp).testTag("photos:target:${album.id}"))
            }
        }
        MetroButton(stringResource(R.string.ph_cancel), onClick = onCancel)
    }
}

/** A list of words one of which is chosen, one under the other (for choices whose words are too long to sit side by side). */
@Composable
internal fun ChoiceList(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val accent = LocalAccent.current
    val colors = LocalMetroColors.current
    Column(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, label ->
            Row(Modifier.fillMaxWidth().metroPress(onClick = { onSelect(index) }).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).border(2.dp, colors.foreground).background(if (index == selected) accent else Color.Transparent))
                MetroText(label, size = 18.sp, maxLines = 1)
            }
        }
    }
}

/** The rules of a new smart album: a name, the kind of picture, where it comes from, how recent and how big. */
@Composable
internal fun SmartBox(onOk: (String, SmartRule) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(0) }
    var source by rememberSaveable { mutableStateOf(0) }
    var days by rememberSaveable { mutableStateOf(0) }
    var size by rememberSaveable { mutableStateOf(0) }
    val sources = listOf("", SmartRules.CAMERA, SmartRules.SCREENSHOTS, SmartRules.DOWNLOADS, SmartRules.APPS)
    val dayChoices = listOf(0, 7, 30, 365)
    val sizeChoices = listOf(0, 10, 100)
    HubDialog(onCancel, "photos:smart") {
        androidx.compose.foundation.layout.Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(stringResource(R.string.hf_smart_title), size = 22.sp)
            MetroText(stringResource(R.string.hf_smart_note), size = 14.sp, color = LocalMetroColors.current.subtle)
            MetroTextField(name, { name = it.take(60) }, stringResource(R.string.hf_name_hint), Modifier.testTag("photos:smart:name"))
            MetroText(stringResource(R.string.hf_rule_kind), size = 16.sp, color = LocalMetroColors.current.subtle)
            ChoiceRow(listOf(R.string.hf_cat_all, R.string.hf_cat_photos, R.string.hf_cat_videos, R.string.hf_cat_gifs).map { stringResource(it) }, category, { category = it })
            MetroText(stringResource(R.string.hf_rule_source), size = 16.sp, color = LocalMetroColors.current.subtle)
            ChoiceList(listOf(R.string.hf_rule_any, R.string.hf_src_camera, R.string.hf_src_screenshots, R.string.hf_src_downloads, R.string.hf_src_apps).map { stringResource(it) }, source) { source = it }
            MetroText(stringResource(R.string.hf_rule_days), size = 16.sp, color = LocalMetroColors.current.subtle)
            ChoiceRow(listOf(R.string.hf_rule_any_time, R.string.hf_days_7, R.string.hf_days_30, R.string.hf_days_365).map { stringResource(it) }, days, { days = it })
            MetroText(stringResource(R.string.hf_rule_size), size = 16.sp, color = LocalMetroColors.current.subtle)
            ChoiceRow(listOf(R.string.hf_rule_any, R.string.hf_mb_10, R.string.hf_mb_100).map { stringResource(it) }, size, { size = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.hf_ok), Modifier.testTag("photos:smart:ok")) {
                if (name.isNotBlank()) onOk(name.trim(), SmartRule(PhotoCategory.entries[category], sources[source], dayChoices[days], sizeChoices[size]))
            }
            MetroButton(stringResource(R.string.ph_cancel), onClick = onCancel)
        }
    }
}

/** One command of the menu of the hub. */
internal class MenuItem(val label: String, val tag: String, val onClick: () -> Unit)

/** The "…" menu: a list of words at the foot of the screen, that come in one after the other, as the menu of an app of Windows Phone. */
@Composable
internal fun HubMenu(items: List<MenuItem>, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val colors = LocalMetroColors.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).metroPress(onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
        // The menu has grown past a small screen: it scrolls.
        Column(Modifier.fillMaxWidth().background(colors.surface).navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 64.dp).testTag("photos:menu")) {
            items.forEachIndexed { index, item ->
                MetroText(
                    item.label, size = 22.sp, weight = FontWeight.Light, maxLines = 1,
                    modifier = Modifier.fillMaxWidth().featherIn(index, key = items.size).metroPress(onClick = { onDismiss(); item.onClick() }).padding(vertical = 10.dp).testTag(item.tag),
                )
            }
        }
    }
}
