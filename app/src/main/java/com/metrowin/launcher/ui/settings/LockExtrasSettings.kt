package com.metrowin.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.lock.LockExtras
import kotlinx.coroutines.delay

/** The flashlight button and the emergency card of the lock screen: both off until the owner turns them on, kept in the file of [LockExtras]. */
@Composable
fun LockExtrasSettings() {
    val extras = LockExtras(LocalContext.current)
    var torch by remember { mutableStateOf(extras.torch) }
    var emergency by remember { mutableStateOf(extras.emergency) }
    var card by remember { mutableStateOf(extras.card) }
    // Written a moment after the last key: the card is encrypted, and it is not worth doing that at every letter.
    LaunchedEffect(card) { delay(600); if (card != extras.card) extras.card = card }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingHeading(stringResource(R.string.wxe_heading))
        ToggleSetting(
            stringResource(R.string.wxe_torch_opt), torch, onChange = { torch = it; extras.torch = it },
            hint = stringResource(R.string.wxe_torch_hint), tag = "lock:torchopt",
        )
        ToggleSetting(
            stringResource(R.string.wxe_emergency_opt), emergency, onChange = { emergency = it; extras.emergency = it },
            hint = stringResource(R.string.wxe_warning), tag = "lock:emergencyopt",
        )
        if (emergency) {
            val field = Modifier.fillMaxWidth()
            MetroTextField(card.name, { card = card.copy(name = it.take(80)) }, stringResource(R.string.wxe_name), field.testTag("lock:em:name"))
            MetroTextField(card.blood, { card = card.copy(blood = it.take(20)) }, stringResource(R.string.wxe_blood), field.testTag("lock:em:blood"))
            MetroTextField(card.allergies, { card = card.copy(allergies = it.take(300)) }, stringResource(R.string.wxe_allergies), field.testTag("lock:em:allergies"), singleLine = false)
            MetroTextField(card.contacts, { card = card.copy(contacts = it.take(400)) }, stringResource(R.string.wxe_contacts_hint), field.testTag("lock:em:contacts"), singleLine = false)
        }
    }
}
