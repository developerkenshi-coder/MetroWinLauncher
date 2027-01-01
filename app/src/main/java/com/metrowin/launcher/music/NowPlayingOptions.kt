package com.metrowin.launcher.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle

/** The options of Now Playing, by group. A switch that needs a permission asks for it when it is turned on, and stays off without. */
@Composable
internal fun OptionsPage(opts: NpOptions, onChange: (NpOptions) -> Unit, look: Look) {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<NpFlag?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val flag = waiting
        waiting = null
        if (granted && flag != null) onChange(opts.with(flag, true))
    }
    fun switch(flag: NpFlag, value: Boolean) {
        val permission = when {
            flag == NpFlag.Visualizer -> Manifest.permission.RECORD_AUDIO
            flag == NpFlag.Battery && Build.VERSION.SDK_INT >= 31 -> Manifest.permission.BLUETOOTH_CONNECT
            else -> null
        }
        if (value && permission != null && ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
            waiting = flag
            ask.launch(permission)
        } else {
            onChange(opts.with(flag, value))
        }
    }
    var devices by remember { mutableStateOf<List<String>?>(null) }
    val askDevices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { devices = NpSystem.bluetoothNames(context) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp).testTag("np:options")) {
        MetroText(stringResource(R.string.np_options), size = 34.sp, weight = FontWeight.Light, color = look.ink, maxLines = 2)
        NpGroup.entries.forEach { group ->
            MetroText(stringResource(group.title), size = 22.sp, color = look.accent, maxLines = 2, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            NpFlag.entries.filter { it.group == group }.forEach { flag ->
                MetroToggle(stringResource(flag.label), opts[flag], { switch(flag, it) }, Modifier.fillMaxWidth().testTag("np:opt:${flag.key}"))
            }
            if (group == NpGroup.Controls) {
                MetroButton(stringResource(R.string.np2_skip_step, opts.skipSeconds), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("np:opt:skip")) {
                    onChange(opts.copy(skipSeconds = following(SKIP_CHOICES, opts.skipSeconds)))
                }
            }
            if (group == NpGroup.Modes) {
                MetroButton(stringResource(R.string.np2_car_device, opts.carDevice.ifEmpty { stringResource(R.string.np2_none) }), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("np:opt:device")) {
                    if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                        askDevices.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        devices = NpSystem.bluetoothNames(context)
                    }
                }
            }
        }
    }
    devices?.let { names ->
        DialogFrame(onCancel = { devices = null }, title = stringResource(R.string.np2_car_pick)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("") + (names + opts.carDevice).filter { it.isNotEmpty() }.distinct()).forEach { name ->
                    MetroButton((if (name == opts.carDevice) "✓ " else "") + name.ifEmpty { stringResource(R.string.np2_none) }, Modifier.fillMaxWidth()) {
                        onChange(opts.copy(carDevice = name))
                        devices = null
                    }
                }
            }
        }
    }
}
