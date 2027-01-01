package com.metrowin.launcher.ui.actioncenter

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.ui.components.MetroTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.BluetoothPeer
import com.metrowin.launcher.data.ConnectionAccess
import com.metrowin.launcher.data.ConnectionPanel
import com.metrowin.launcher.data.QuickAction
import com.metrowin.launcher.data.WifiNetwork
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors

private const val MAX_ROWS = 8

/**
 * The networks around you, or the Bluetooth devices connected and paired, usable where they are: a network takes its password on its
 * line, a new device is searched and paired from the list. Nothing here switches the radio. [onOpenSettings] is for what Android
 * keeps to itself (joining a device already paired), [onLeave] puts the panel away when a window of Android has to show.
 */
@Composable
fun ConnectionList(
    action: QuickAction,
    panel: ConnectionPanel,
    on: Boolean?,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onLeave: () -> Unit = {},
) {
    val colors = LocalMetroColors.current
    val wifi = action == QuickAction.Wifi
    val access = if (wifi) panel.wifiAccess else panel.bluetoothAccess
    Column(modifier.fillMaxWidth().background(colors.surface).padding(vertical = 4.dp).testTag("connections:${action.id}")) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).metroPress(onClick = onClose).padding(vertical = 8.dp).testTag("connections:close"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphIcon(action.glyph, 22.dp, color = LocalAccent.current)
                Spacer(Modifier.width(10.dp))
                MetroText(stringResource(if (wifi) R.string.ac_wifi_networks else R.string.ac_bluetooth_devices), size = 20.sp)
            }
            LinkButton(onOpenSettings, "connections:settings") {
                MetroText(stringResource(R.string.ac_conn_settings), size = 15.sp, weight = FontWeight.Normal, color = LocalAccent.current)
            }
        }
        when {
            // Wi-Fi that is off has nothing to list; Bluetooth that is off still has the devices it is paired with.
            wifi && on == false -> Note(stringResource(R.string.ac_wifi_off))
            access != ConnectionAccess.Ok -> {
                Note(stringResource(accessNote(action, access)))
                MetroButton(
                    stringResource(if (access == ConnectionAccess.NeedsLocation) R.string.ac_conn_location else R.string.ac_conn_allow),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("connections:allow"),
                    onClick = onAllow,
                )
            }
            wifi -> {
                if (panel.networks.isEmpty()) Note(stringResource(R.string.ac_wifi_none))
                var asked by remember { mutableStateOf<String?>(null) }
                panel.networks.take(MAX_ROWS).forEach { network ->
                    NetworkRow(network) { if (network.connected) onOpenSettings() else asked = network.name.takeIf { it != asked } }
                    if (asked == network.name && !network.connected) Join(network, onLeave) { asked = null }
                }
            }
            else -> {
                if (on == false) Note(stringResource(R.string.ac_bluetooth_off))
                else if (panel.devices.isEmpty()) Note(stringResource(R.string.ac_bluetooth_none))
                panel.devices.take(MAX_ROWS).forEach { DeviceRow(it, onClick = onOpenSettings) }
                if (on != false) Nearby(panel.devices.map { it.address }.toSet(), onOpenSettings)
            }
        }
    }
}

/**
 * The password of [network] and the button that joins it: through Shizuku at once, else Android asks to save it (it needs a screen
 * of the launcher to answer to; over other apps the Wi-Fi panel of Android is opened).
 */
@Composable
private fun Join(network: WifiNetwork, onLeave: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember(network.name) { mutableStateOf("") }
    var failed by remember(network.name) { mutableStateOf(false) }
    val asker = if (LocalActivityResultRegistryOwner.current != null) rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onDone() } else null
    fun join() {
        // WPA asks for 8 characters at least: Android refuses less without saying why.
        if (network.secured && password.length < 8) { failed = true; return }
        if (ShizukuShell.ready()) {
            val secret = if (network.secured) arrayOf("wpa2", password) else arrayOf("open")
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ShizukuShell.run(arrayOf("cmd", "wifi", "connect-network", network.name, *secret)).code == 0 }
                if (ok) onDone() else failed = true
            }
        } else if (Build.VERSION.SDK_INT >= 30 && asker != null) {
            val suggestion = WifiNetworkSuggestion.Builder().setSsid(network.name).apply { if (network.secured) setWpa2Passphrase(password) }.build()
            runCatching { asker.launch(Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(suggestion))) }
                .onFailure { failed = true }
        } else {
            onLeave()
            runCatching { context.startActivity(Intent("android.settings.panel.action.WIFI").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (network.secured) MetroTextField(password, { password = it; failed = false }, stringResource(R.string.ac_wifi_password), password = true, onSearch = ::join)
        if (failed) Note(stringResource(R.string.ac_wifi_failed))
        MetroButton(stringResource(R.string.ac_wifi_connect), modifier = Modifier.testTag("connections:join"), onClick = ::join)
    }
}

/** The devices around that are not paired yet: a touch pairs one, and Android shows its pairing question over the panel. */
@SuppressLint("MissingPermission")
@Composable
private fun Nearby(known: Set<String>, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember { context.getSystemService(BluetoothManager::class.java)?.adapter } ?: return
    var searching by remember { mutableStateOf(false) }
    val found = remember { mutableStateMapOf<String, BluetoothDevice>() }
    val needed = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.ACCESS_FINE_LOCATION
    fun start() {
        found.clear()
        searching = runCatching { adapter.startDiscovery() }.getOrDefault(false)
    }
    val asker = if (LocalActivityResultRegistryOwner.current != null) rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() } else null
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == BluetoothAdapter.ACTION_DISCOVERY_FINISHED) searching = false
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.let { found[it.address] = it }
            }
        }
        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND).apply { addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { adapter.cancelDiscovery() }
        }
    }
    MetroButton(
        stringResource(if (searching) R.string.ac_bluetooth_searching else R.string.ac_bluetooth_search),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("connections:search"),
    ) {
        when {
            ContextCompat.checkSelfPermission(context, needed) == PackageManager.PERMISSION_GRANTED -> start()
            asker != null -> asker.launch(needed)
            else -> onOpenSettings()
        }
    }
    found.values.filter { it.address !in known && !it.name.isNullOrBlank() }.sortedBy { it.name.lowercase() }.take(MAX_ROWS).forEach { device ->
        DeviceRow(BluetoothPeer(device.name, device.address, connected = false), paired = false) {
            runCatching { adapter.cancelDiscovery(); device.createBond() }
        }
    }
}

private fun accessNote(action: QuickAction, access: ConnectionAccess): Int = when {
    access == ConnectionAccess.NeedsLocation -> R.string.ac_wifi_needs_location
    action == QuickAction.Wifi -> R.string.ac_wifi_needs_permission
    else -> R.string.ac_bluetooth_needs_permission
}

@Composable
private fun LinkButton(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.metroPress(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp).testTag(tag)) { content() }
}

@Composable
private fun Note(text: String) {
    MetroText(
        text, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, lineHeight = 21.sp,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun NetworkRow(network: WifiNetwork, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val subtitle = when {
        network.connected -> R.string.ac_conn_connected
        network.secured -> R.string.ac_wifi_secured
        else -> R.string.ac_wifi_open
    }
    Row(
        Modifier.fillMaxWidth().metroPress(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp).testTag("network:${network.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SignalBars(network.bars, if (network.connected) accent else colors.foreground, colors.inactive)
        Column(Modifier.weight(1f)) {
            MetroText(network.name, size = 17.sp, weight = FontWeight.Normal, color = if (network.connected) accent else colors.foreground, maxLines = 1)
            MetroText(stringResource(subtitle), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
        }
    }
}

@Composable
private fun DeviceRow(device: BluetoothPeer, paired: Boolean = true, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().metroPress(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp).testTag("device:${device.address}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlyphIcon(Glyph.Bluetooth, 22.dp, color = if (device.connected) accent else colors.subtle)
        Column(Modifier.weight(1f)) {
            MetroText(device.name, size = 17.sp, weight = FontWeight.Normal, color = if (device.connected) accent else colors.foreground, maxLines = 1)
            MetroText(
                stringResource(if (device.connected) R.string.ac_conn_connected else if (paired) R.string.ac_bluetooth_paired else R.string.ac_bluetooth_new),
                size = 13.sp, weight = FontWeight.Normal, color = colors.subtle,
            )
        }
    }
}

@Composable
private fun SignalBars(bars: Int, color: Color, dim: Color) {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.width / 7f
        repeat(4) { i ->
            val height = size.height * (i + 1) / 4f
            drawRect(
                color = if (i < bars) color else dim,
                topLeft = Offset(i * 2 * unit, size.height - height),
                size = Size(unit, height),
            )
        }
    }
}
