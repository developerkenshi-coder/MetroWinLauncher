package com.metrowin.launcher.ui.lock

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.notifications.OverlayTheme
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors

/**
 * The emergency card the owner wrote, shown over the lock screen (no unlocking). It opens only when the owner turned the option on, and
 * is empty-handed otherwise: the data is read the moment the screen opens.
 */
class EmergencyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val extras = LockExtras(this)
        if (!extras.emergency) { finish(); return }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) setShowWhenLocked(true)
        val card = extras.card
        setContent {
            OverlayTheme(SettingsStore.of(this).load(), remember { IconLoader(applicationContext) }) {
                val colors = LocalMetroColors.current
                Column(
                    Modifier.fillMaxSize().background(colors.background).verticalScroll(rememberScrollState()).padding(28.dp).testTag("emergency:card"),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MetroText(stringResource(R.string.wxe_title), size = 34.sp)
                    Field(R.string.wxe_name, card.name)
                    Field(R.string.wxe_blood, card.blood)
                    Field(R.string.wxe_allergies, card.allergies)
                    if (card.contacts.isNotBlank()) {
                        MetroText(stringResource(R.string.wxe_contacts), size = 16.sp, color = LocalAccent.current)
                        card.people().forEach { (line, number) ->
                            MetroText(
                                line, size = 22.sp, maxLines = 3,
                                modifier = if (number == null) Modifier else Modifier.metroPress(onClick = { runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) } }),
                            )
                        }
                    }
                    if (card.isEmpty) MetroText(stringResource(R.string.wxe_empty), size = 17.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 4)
                    MetroButton(stringResource(android.R.string.ok), Modifier.padding(top = 12.dp).testTag("emergency:close")) { finish() }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Field(label: Int, value: String) {
        if (value.isBlank()) return
        MetroText(stringResource(label), size = 16.sp, color = LocalAccent.current)
        MetroText(value, size = 22.sp, maxLines = 6)
    }
}
