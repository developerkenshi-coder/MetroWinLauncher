package com.metrowin.launcher.ui

import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.R
import com.metrowin.launcher.data.FirstLook
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.settings.SettingHint

/** The first run: three looks to start from, each with a line about it. Touching one sets it; "keep as it is" leaves everything. */
@Composable
fun FirstLookDialog(onPick: (FirstLook?) -> Unit) {
    DialogFrame({ onPick(null) }, title = stringResource(R.string.first_look_title)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHint(stringResource(R.string.first_look_text))
            Look(R.string.first_look_wp, R.string.first_look_wp_hint, "firstlook:wp") { onPick(FirstLook.Wp) }
            Look(R.string.first_look_glass, R.string.first_look_glass_hint, "firstlook:glass") { onPick(FirstLook.Glass) }
            Look(R.string.first_look_droid, R.string.first_look_droid_hint, "firstlook:droid") { onPick(FirstLook.Droid) }
            SettingHint(stringResource(R.string.first_look_later))
            MetroButton(stringResource(R.string.first_look_keep), Modifier.fillMaxWidth().testTag("firstlook:keep"), onClick = { onPick(null) })
        }
    }
}

@Composable
private fun Look(label: Int, hint: Int, tag: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetroButton(stringResource(label), Modifier.fillMaxWidth().testTag(tag), onClick = onClick)
        SettingHint(stringResource(hint))
    }
}

/** What is new in this version, in the language of the phone (the text is a string of the launcher, written again for each version). */
@Composable
fun WhatsNewDialog(versionName: String, onClose: () -> Unit) {
    DialogFrame(onClose, title = stringResource(R.string.whatsnew_title, versionName)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The dialog scrolls by itself. Each bullet is a paragraph of its own, in the body size and the main colour (a hint is small and dim).
            Column(Modifier.testTag("whatsnew:text"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                stringResource(R.string.whatsnew_body).split('\n').filter { it.isNotBlank() }.forEach {
                    MetroText(it, size = MetroType.Body, weight = FontWeight.Normal, lineHeight = 22.sp)
                }
            }
            MetroButton(stringResource(R.string.whatsnew_close), Modifier.fillMaxWidth().testTag("whatsnew:close"), onClick = onClose)
        }
    }
}

/** The first run on a tablet: the profile to start with, each with a small picture of the screen. */
@Composable
fun TabletDialog(onPick: (tablet: Boolean?) -> Unit) {
    DialogFrame({ onPick(null) }, title = stringResource(R.string.tablet_first_title)) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHint(stringResource(R.string.tablet_first_text))
            ScreenPicture(panels = true)
            MetroButton(stringResource(R.string.tablet_first_tablet), Modifier.fillMaxWidth().testTag("firsttablet:tablet")) { onPick(true) }
            SettingHint(stringResource(R.string.tablet_first_tablet_hint))
            ScreenPicture(panels = false)
            MetroButton(stringResource(R.string.tablet_first_phone), Modifier.fillMaxWidth().testTag("firsttablet:phone")) { onPick(false) }
            SettingHint(stringResource(R.string.tablet_first_phone_hint))
        }
    }
}

/** A drawing of the screen: tiles, and the app list beside them when [panels]. */
@Composable
private fun ScreenPicture(panels: Boolean) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) { Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(if (panels) 6 else 4) { Box(Modifier.weight(1f).height(22.dp).background(accent)) } } }
        }
        if (panels) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(4) { Box(Modifier.fillMaxWidth().height(12.dp).background(accent.copy(alpha = 0.4f))) }
        }
    }
}
