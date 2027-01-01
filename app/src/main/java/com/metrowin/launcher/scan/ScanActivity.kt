package com.metrowin.launcher.scan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniActivity
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.wallet.CodeScanDialog

/**
 * "Scan code": the camera of the wallet, outside the wallet (the search and a tile of the Quick Settings open it). The code is read on the phone and
 * goes nowhere: a web address asks before it is opened, a Wi-Fi code shows the network (it does not join it), any other text can be copied.
 */
class ScanActivity : MiniActivity() {
    @Composable
    override fun Content() {
        var found by remember { mutableStateOf<ScanResult?>(null) }
        val result = found
        if (result == null) CodeScanDialog(onUse = { text, _ -> found = ScanLogic.classify(text) }, onCancel = { finish() })
        else ScanResultDialog(result, onAgain = { found = null }, onClose = { finish() })
    }

    companion object {
        /** The action of the search entry; the manifest answers it. */
        const val ACTION = "com.metrowin.launcher.action.SCAN_CODE"
    }
}

private fun copy(context: Context, text: String) {
    runCatching { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text)) }
    MetroToast.show(context, R.string.ssx_copied)
}

@Composable
private fun ScanResultDialog(result: ScanResult, onAgain: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onCancel = onClose) {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (result) {
                is ScanResult.Url -> {
                    MetroText(stringResource(R.string.scan_url_ask), size = 22.sp)
                    MetroText(result.url, size = 16.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE)
                    MetroButton(stringResource(R.string.scan_open), Modifier.fillMaxWidth()) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(result.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure { MetroToast.show(context, R.string.scan_cannot_open) }
                    }
                    MetroButton(stringResource(R.string.scan_copy), Modifier.fillMaxWidth()) { copy(context, result.url) }
                }
                is ScanResult.Wifi -> {
                    MetroText(stringResource(R.string.scan_wifi), size = 22.sp)
                    MetroText(result.ssid, size = 20.sp, maxLines = Int.MAX_VALUE)
                    MetroText(if (result.security == WifiCode.OPEN) stringResource(R.string.ss_open) else result.security, size = 16.sp, weight = FontWeight.Normal)
                    if (result.password.isNotEmpty()) MetroText(result.password, size = 16.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE)
                    PageNote(stringResource(R.string.scan_wifi_note))
                    MetroButton(stringResource(R.string.scan_wifi_settings), Modifier.fillMaxWidth()) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    if (result.password.isNotEmpty()) MetroButton(stringResource(R.string.scan_copy_password), Modifier.fillMaxWidth()) { copy(context, result.password) }
                }
                is ScanResult.Text -> {
                    MetroText(stringResource(R.string.scan_text), size = 22.sp)
                    MetroText(result.text, size = 16.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE)
                    MetroButton(stringResource(R.string.scan_copy), Modifier.fillMaxWidth()) { copy(context, result.text) }
                }
            }
            MetroButton(stringResource(R.string.wal_scan_again), Modifier.fillMaxWidth()) { onAgain() }
        }
    }
}
