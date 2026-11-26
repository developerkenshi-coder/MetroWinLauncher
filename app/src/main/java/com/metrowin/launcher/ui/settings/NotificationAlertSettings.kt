package com.metrowin.launcher.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.notifications.NotifAlert
import com.metrowin.launcher.notifications.NotifAlertOptions

/** The name of a choice of sound: the Metro chime, silence, or the title the phone gives the sound. */
internal fun soundTitle(context: Context, value: String): String = when (value) {
    NotifAlertOptions.METRO -> context.getString(R.string.ac_sound_metro)
    NotifAlertOptions.SILENT -> context.getString(R.string.ac_sound_none)
    else -> runCatching { RingtoneManager.getRingtone(context, Uri.parse(value))?.getTitle(context) }.getOrNull() ?: context.getString(R.string.ac_sound_metro)
}

/**
 * The picker of notification sounds of the phone. Call the result with the choice now (it is marked in the list); [onPicked] gets the
 * address of the sound, or [NotifAlertOptions.SILENT] when "none" was chosen.
 */
@Composable
internal fun rememberSoundPicker(onPicked: (String) -> Unit): (String) -> Unit {
    val latest by rememberUpdatedState(onPicked)
    val title = stringResource(R.string.ac_sound_title)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        latest(uri?.toString() ?: NotifAlertOptions.SILENT)
    }
    return { current ->
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        if (current != NotifAlertOptions.METRO) {
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (current == NotifAlertOptions.SILENT) null else Uri.parse(current))
        }
        runCatching { launcher.launch(intent) }
    }
}

/** The vibration and the sound Metro plays for a notification, for all the apps (the sound of a single app is in the list of apps). They need the Metro sounds. */
@Composable
fun NotificationAlertSettings(env: SettingsEnv) {
    val context = LocalContext.current
    val metro = env.settings.metroSounds
    var vibrates by remember { mutableStateOf(NotifAlertOptions.vibrates(context)) }
    var strength by remember { mutableIntStateOf(NotifAlertOptions.strength(context)) }
    var length by remember { mutableIntStateOf(NotifAlertOptions.length(context)) }
    var sound by remember { mutableStateOf(NotifAlertOptions.sound(context)) }
    val pick = rememberSoundPicker { value ->
        NotifAlertOptions.setSound(context, value)
        sound = value
        NotifAlert.preview(context, null, env.settings)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ToggleSetting(
            label = stringResource(R.string.ac_vib), checked = vibrates,
            onChange = { value ->
                vibrates = value
                NotifAlertOptions.setVibrates(context, value)
                if (value) NotifAlert.preview(context, null, env.settings)
            },
            hint = stringResource(R.string.ac_vib_hint), enabled = metro, tag = "notifications:vib", id = "ac.vib",
        )
        if (vibrates) {
            DropdownSetting(
                label = stringResource(R.string.ac_vib_strength),
                options = listOf(R.string.ac_level_low, R.string.ac_level_medium, R.string.ac_level_high).map { stringResource(it) },
                selected = strength,
                onSelect = { strength = it; NotifAlertOptions.setStrength(context, it); NotifAlert.preview(context, null, env.settings) },
                tag = "notifications:vibstrength", id = "ac.vibstrength",
            )
            DropdownSetting(
                label = stringResource(R.string.ac_vib_length),
                options = listOf(R.string.ac_length_short, R.string.ac_level_medium, R.string.ac_length_long).map { stringResource(it) },
                selected = length,
                onSelect = { length = it; NotifAlertOptions.setLength(context, it); NotifAlert.preview(context, null, env.settings) },
                tag = "notifications:viblength", id = "ac.viblength",
            )
        }
        ActionSetting(
            text = stringResource(R.string.ac_sound_pick, soundTitle(context, sound)), onClick = { pick(sound) },
            hint = stringResource(R.string.ac_sound_hint), enabled = metro, tag = "notifications:sound", id = "ac.sound",
        )
        if (sound != NotifAlertOptions.METRO) {
            ActionSetting(
                text = stringResource(R.string.ac_sound_reset),
                onClick = { sound = NotifAlertOptions.METRO; NotifAlertOptions.setSound(context, NotifAlertOptions.METRO) },
                enabled = metro, tag = "notifications:soundreset",
            )
        }
    }
}
