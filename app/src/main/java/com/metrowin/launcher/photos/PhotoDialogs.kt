package com.metrowin.launcher.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
    HubDialog(onCancel, "photos:target") {
        MetroText(stringResource(R.string.hf_add_to), size = 22.sp)
        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item(key = "new") {
                MetroText("+ " + stringResource(R.string.hf_new_album), size = 20.sp, color = LocalAccent.current, modifier = Modifier.fillMaxWidth().metroPress(onClick = { naming = AlbumKind.Album.name }).padding(vertical = 10.dp).testTag("photos:target:new"))
            }
            item(key = "new-category") {
                MetroText("+ " + stringResource(R.string.hf_new_category), size = 20.sp, color = LocalAccent.current, modifier = Modifier.fillMaxWidth().metroPress(onClick = { naming = AlbumKind.Category.name }).padding(vertical = 10.dp).testTag("photos:target:new-category"))
            }
            items(albums, key = { it.id }) { album ->
                val label = if (album.kind == AlbumKind.Category) "${album.name} · $category" else album.name
                MetroText(label, size = 20.sp, maxLines = 1, modifier = Modifier.fillMaxWidth().metroPress(onClick = { onChosen(album) }).padding(vertical = 10.dp).testTag("photos:target:${album.id}"))
            }
        }
        MetroButton(stringResource(R.string.ph_cancel), onClick = onCancel)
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
        Column(Modifier.fillMaxWidth().background(colors.surface).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 64.dp).testTag("photos:menu")) {
            items.forEachIndexed { index, item ->
                MetroText(
                    item.label, size = 22.sp, weight = FontWeight.Light, maxLines = 1,
                    modifier = Modifier.fillMaxWidth().featherIn(index, key = items.size).metroPress(onClick = { onDismiss(); item.onClick() }).padding(vertical = 10.dp).testTag(item.tag),
                )
            }
        }
    }
}
