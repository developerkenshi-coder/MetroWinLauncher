package com.metrowin.launcher.systemsettings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.scan.WifiCode
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.wallet.CodeFormat
import com.metrowin.launcher.wallet.CodeImage

// Not a constant of the public SDK, but the action Settings answers on every phone that has the screen.
private const val SYSTEM_UPDATE = "android.settings.SYSTEM_UPDATE_SETTINGS"

/** The buttons of the info page that open the screens of Android for the system update and for finding the phone (version and patch are the lines above them). */
@Composable
internal fun SystemLinksBlock() {
    val context = LocalContext.current
    MetroButton(stringResource(R.string.ssx_sys_update), Modifier.fillMaxWidth()) {
        runCatching { context.startActivity(Intent(SYSTEM_UPDATE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { MetroToast.show(context, R.string.ssx_sys_update_missing) }
    }
    // The find-my-device function belongs to the maker of the phone (and has no public screen of its own): the security screen is where it usually is.
    MetroButton(stringResource(R.string.ssx_find_device), Modifier.fillMaxWidth()) {
        runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    PageNote(stringResource(R.string.ssx_find_hint))
}

/** A Wi-Fi code for another phone to scan. The phone cannot read the password it saved, so it is typed here; it is drawn and kept nowhere. [ssid] is the network the phone is on now, if known. */
@Composable
internal fun WifiQrDialog(ssid: String, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(ssid) }
    var kind by remember { mutableStateOf(WifiCode.WPA) }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    DialogFrame(onCancel = onCancel) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(stringResource(R.string.ssx_wifiqr_open), size = 22.sp, maxLines = 2)
            MetroTextField(name, { name = it }, stringResource(R.string.ssx_ssid), Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.ss_open to WifiCode.OPEN, R.string.ssx_wpa2 to WifiCode.WPA, R.string.ssx_wpa3 to WifiCode.WPA3).forEach { (label, k) -> PageChip(stringResource(label), kind == k, "ss:qrkind:$k") { kind = k } }
            }
            if (kind != WifiCode.OPEN) PasswordField(password, { password = it }, show) { show = it }
            if (name.isNotBlank() && (kind == WifiCode.OPEN || password.isNotEmpty())) {
                CodeImage(WifiCode.format(name, password, kind), CodeFormat.Qr, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            PageNote(stringResource(R.string.ssx_wifiqr_hint))
        }
    }
}
