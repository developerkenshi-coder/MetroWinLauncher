package com.metrowin.launcher.systemsettings

import android.content.ContentResolver
import com.metrowin.launcher.ui.components.describe
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import kotlin.math.abs
import kotlin.math.roundToInt

/** The screen runs without Shizuku: only what the user let this app write (system settings) and what public APIs give. */
internal val LocalReduced = staticCompositionLocalOf { false }

@Composable
private fun <T> ChipRow(items: List<T>, label: @Composable (T) -> String, selected: (T) -> Boolean, tag: (T) -> String, onPick: (T) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items) { PageChip(label(it), selected(it), tag(it)) { onPick(it) } }
    }
}

@Composable
private fun Title(text: String) = MetroText(text, size = 22.sp, modifier = Modifier.padding(top = 10.dp))

private fun Context.systemFloat(key: String, default: Float) = Settings.System.getFloat(contentResolver, key, default)

private fun Context.globalFloat(key: String, default: Float) = Settings.Global.getFloat(contentResolver, key, default)

/** Data Saver: `cmd netpolicy` switches it, the connectivity service says whether it is on. */
@Composable
internal fun DataSaverToggle() {
    val context = LocalContext.current
    val cm = remember { context.getSystemService(ConnectivityManager::class.java) }
    val on = watched(actions = listOf(ConnectivityManager.ACTION_RESTRICT_BACKGROUND_CHANGED)) { cm.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED }
    ToggleSetting(
        label = stringResource(R.string.ssx_datasaver), checked = on, onChange = { exec(context, "cmd", "netpolicy", "set", "restrict-background", it.toString()) },
        hint = hint(R.string.ssx_datasaver_hint), tag = "ss:datasaver",
    )
}

/** The sounds and vibrations of the touch: plain keys of the system settings. */
@Composable
internal fun TouchBlock() {
    val context = LocalContext.current
    Title(stringResource(R.string.ssx_h_touch))
    listOf(
        Triple("sound_effects_enabled", R.string.ssx_touch_sounds, 1), Triple("haptic_feedback_enabled", R.string.ssx_touch_haptic, 1),
        Triple("lockscreen_sounds_enabled", R.string.ssx_lock_sounds, 1), Triple("vibrate_when_ringing", R.string.ssx_vibrate_ring, 0),
    ).forEach { (key, label, default) ->
        val on = watched(uris = listOf(systemUri(key))) { context.system(key, default) == 1 }
        ToggleSetting(label = stringResource(label), checked = on, onChange = { exec(context, "settings", "put", "system", key, flag(it)) }, tag = "ss:touch:$key")
    }
}

/** The size of the text (a sample line follows it) and, with Shizuku, bold text. */
@Composable
internal fun FontBlock() {
    val context = LocalContext.current
    val scale = watched(uris = listOf(systemUri("font_scale"))) { context.systemFloat("font_scale", 1f) }
    val bold = watched(uris = listOf(secureUri("font_weight_adjustment"))) { context.secure("font_weight_adjustment", 0) >= 300 }
    Title(stringResource(R.string.ssx_font))
    MetroText(stringResource(R.string.ssx_font_sample), size = (18 * scale.coerceIn(0.5f, 2f)).sp, maxLines = 2)
    ChipRow(SettingsExtras.FONT_SCALES, { "${(it * 100).roundToInt()}%" }, { abs(it - scale) < 0.01f }, { "ss:font:$it" }) { exec(context, *SettingsExtras.fontScaleCmd(it)) }
    MetroButton(stringResource(R.string.ssx_font_reset), Modifier.fillMaxWidth()) { exec(context, *SettingsExtras.fontScaleCmd(1f)) }
    if (!LocalReduced.current) ToggleSetting(label = stringResource(R.string.ssx_bold), checked = bold, onChange = { exec(context, *SettingsExtras.boldCmd(it)) }, tag = "ss:bold")
}

/** The refresh rate, only on a screen that offers more than one. */
@Composable
internal fun RefreshBlock() {
    val context = LocalContext.current
    val rates = remember { runCatching { SettingsExtras.rates(context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).supportedModes.map { it.refreshRate }) }.getOrDefault(emptyList()) }
    if (rates.isEmpty()) return
    val peak = watched(uris = listOf(systemUri("peak_refresh_rate"))) { context.systemFloat("peak_refresh_rate", 0f) }
    val current = SettingsExtras.currentRate(peak, rates)
    Title(stringResource(R.string.ssx_refresh))
    ChipRow(rates, { stringResource(R.string.ssx_hz, it) }, { it == current }, { "ss:hz:$it" }) { rate -> SettingsExtras.refreshCmds(rate).forEach { exec(context, *it) } }
    PageNote(stringResource(R.string.ssx_refresh_hint))
}

/** Keeps the screen on while the phone is plugged in: never, charger, USB, wireless or all. */
@Composable
internal fun StayAwakeBlock() {
    val context = LocalContext.current
    val value = watched(uris = listOf(globalUri("stay_on_while_plugged_in"))) { context.global("stay_on_while_plugged_in", 0) }
    Title(stringResource(R.string.ssx_stay))
    val labels = mapOf(0 to R.string.ssx_stay_never, 1 to R.string.ssx_stay_ac, 2 to R.string.ssx_stay_usb, 4 to R.string.ssx_stay_wireless, 7 to R.string.ssx_stay_all)
    ChipRow(SettingsExtras.STAY_VALUES, { stringResource(labels.getValue(it)) }, { it == value }, { "ss:stay:$it" }) { exec(context, *SettingsExtras.stayCmd(it)) }
}

/** The three animation scales of Android: off, half, normal. */
@Composable
internal fun AnimationBlock() {
    val context = LocalContext.current
    val keys = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    val common = watched(uris = keys.map(::globalUri)) { SettingsExtras.commonScale(keys.map { context.globalFloat(it, 1f) }) }
    Title(stringResource(R.string.ssx_anim))
    val labels = mapOf(0f to R.string.ssx_anim_off, 0.5f to R.string.ssx_anim_half, 1f to R.string.ssx_anim_full)
    ChipRow(SettingsExtras.ANIM_SCALES, { stringResource(labels.getValue(it)) }, { common != null && abs(common - it) < 0.01f }, { "ss:anim:$it" }) { s -> SettingsExtras.animationCmds(s).forEach { exec(context, *it) } }
}

/** Night light, color inversion and removing the animations, the quick switches of the accessibility of Android. */
@Composable
internal fun AccessBlock() {
    val context = LocalContext.current
    val night = watched(uris = listOf(secureUri("night_display_activated"))) { context.secure("night_display_activated", 0) == 1 }
    val invert = watched(uris = listOf(secureUri("accessibility_display_inversion_enabled"))) { context.secure("accessibility_display_inversion_enabled", 0) == 1 }
    val keys = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    val still = watched(uris = keys.map(::globalUri)) { SettingsExtras.commonScale(keys.map { context.globalFloat(it, 1f) }) == 0f }
    Title(stringResource(R.string.ssx_h_access))
    ToggleSetting(label = stringResource(R.string.ssx_night_light), checked = night, onChange = { exec(context, "settings", "put", "secure", "night_display_activated", flag(it)) }, tag = "ss:night")
    ToggleSetting(label = stringResource(R.string.ssx_invert), checked = invert, onChange = { exec(context, "settings", "put", "secure", "accessibility_display_inversion_enabled", flag(it)) }, tag = "ss:invert")
    ToggleSetting(label = stringResource(R.string.ssx_remove_anim), checked = still, onChange = { on -> SettingsExtras.animationCmds(if (on) 0f else 1f).forEach { exec(context, *it) } }, tag = "ss:still")
}

/** The hotspot, switched through Shizuku (see [TetherMain]); where it fails the page of Android opens instead. */
@Composable
internal fun HotspotToggle() {
    val context = LocalContext.current
    val wifi = remember { context.getSystemService(WifiManager::class.java) }
    // isWifiApEnabled is hidden: where the phone does not let it be read, the switch shows off.
    val on = watched(fallbackMs = 4_000) { runCatching { WifiManager::class.java.getMethod("isWifiApEnabled").invoke(wifi) as Boolean }.getOrDefault(false) }
    val settings = { runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
    ToggleSetting(
        label = stringResource(R.string.qa_hotspot), checked = on, hint = hint(R.string.ssx_hotspot_hint), tag = "ss:hotspot",
        onChange = { want ->
            if (Build.VERSION.SDK_INT < 30) settings()
            else execOr(context, settings, *com.metrowin.launcher.shizukuservice.TetherMain.command(context, want))
        },
    )
}

/** Automatic synchronization of the accounts (the master switch). */
@Composable
internal fun SyncToggle() {
    val context = LocalContext.current
    val on = watched { ContentResolver.getMasterSyncAutomatically() }
    ToggleSetting(
        label = stringResource(R.string.ssx_sync), checked = on, hint = hint(R.string.ssx_sync_hint), tag = "ss:sync",
        onChange = {
            SettingsPrefs.log(context, arrayOf("sync", "master", flag(it)))
            if (runCatching { ContentResolver.setMasterSyncAutomatically(it) }.isFailure) MetroToast.show(context, R.string.ssx_failed)
            Nudge.soon()
        },
    )
}

/** Private DNS: automatic, off, or the name of a server (checked before it is written). */
@Composable
internal fun DnsBlock() {
    val context = LocalContext.current
    val mode = watched(uris = listOf(globalUri("private_dns_mode"))) { Settings.Global.getString(context.contentResolver, "private_dns_mode") ?: "opportunistic" }
    val saved = watched(uris = listOf(globalUri("private_dns_specifier"))) { Settings.Global.getString(context.contentResolver, "private_dns_specifier").orEmpty() }
    var host by remember(saved) { mutableStateOf(saved) }
    var typing by remember { mutableStateOf(false) }
    var bad by remember { mutableStateOf(false) }
    Title(stringResource(R.string.ssx_dns))
    val modes = listOf("opportunistic" to R.string.ssx_dns_auto, "off" to R.string.ssx_dns_off, "hostname" to R.string.ssx_dns_host)
    ChipRow(modes, { stringResource(it.second) }, { it.first == mode || (it.first == "hostname" && typing) }, { "ss:dns:${it.first}" }) { (m, _) ->
        if (m == "hostname") typing = true else { typing = false; bad = false; SettingsExtras.dnsCmds(m).forEach { exec(context, *it) } }
    }
    if (typing || mode == "hostname") {
        MetroTextField(host, { host = it; bad = false }, stringResource(R.string.ssx_dns_host), Modifier.fillMaxWidth())
        if (bad) PageNote(stringResource(R.string.ssx_dns_bad))
        MetroButton(stringResource(R.string.ssx_dns_set), Modifier.fillMaxWidth()) {
            val h = host.trim()
            if (!SettingsExtras.dnsHostOk(h)) bad = true else { typing = false; SettingsExtras.dnsCmds("hostname", h).forEach { exec(context, *it) } }
        }
    }
    PageNote(stringResource(R.string.ssx_dns_hint))
}

/** The name of the phone (and its Bluetooth name). */
@Composable
internal fun NameBlock() {
    val context = LocalContext.current
    val current = watched(uris = listOf(globalUri("device_name"))) { Settings.Global.getString(context.contentResolver, "device_name") ?: Build.MODEL }
    var name by remember(current) { mutableStateOf(current) }
    Title(stringResource(R.string.ssx_name))
    MetroTextField(name, { name = it }, stringResource(R.string.ssx_name), Modifier.fillMaxWidth())
    MetroButton(stringResource(R.string.ssx_name_set), Modifier.fillMaxWidth()) {
        if (SettingsExtras.nameOk(name)) SettingsExtras.nameCmds(name).forEach { exec(context, *it) } else MetroToast.show(context, R.string.ssx_name_bad)
    }
}

/** Version, patch, build, kernel and time up: nothing that identifies the phone (no serial, no IMEI), so the copy can go in a report. */
internal fun deviceRows(context: Context): List<Pair<String, String>> {
    val (d, h, m) = SettingsExtras.uptime(SystemClock.elapsedRealtime())
    return listOf(
        context.getString(R.string.ssx_i_android) to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        context.getString(R.string.ssx_i_patch) to Build.VERSION.SECURITY_PATCH,
        context.getString(R.string.ssx_i_build) to Build.DISPLAY,
        context.getString(R.string.ssx_i_kernel) to System.getProperty("os.version").orEmpty(),
        context.getString(R.string.ssx_i_uptime) to context.getString(R.string.ssx_uptime, d, h, m),
    )
}

private fun sceneNow(context: Context, name: String): Scene {
    val audio = context.getSystemService(AudioManager::class.java)
    fun pct(stream: Int) = audio.getStreamVolume(stream)
    return Scene(
        name, context.system("screen_brightness", 128), context.system("accelerometer_rotation", 1) == 1, context.global("zen_mode", 0) != 0,
        context.getSystemService(WifiManager::class.java).isWifiEnabled, pct(AudioManager.STREAM_RING), pct(AudioManager.STREAM_MUSIC),
    )
}

/** Scenes: three to start from, and the ones the user saved from the state of the phone now. */
@Composable
internal fun ScenesPage() {
    val context = LocalContext.current
    var saved by remember { mutableStateOf(SettingsPrefs.scenes(context)) }
    var name by remember { mutableStateOf("") }
    val presets = listOf(
        R.string.ssx_scene_cinema to Scene("", 25, false, true, null, null, null),
        R.string.ssx_scene_night to Scene("", 10, null, true, null, null, null),
        R.string.ssx_scene_work to Scene("", 150, null, false, true, null, null),
    )
    fun apply(scene: Scene) {
        SettingsExtras.sceneCmds(scene).forEach { exec(context, *it) }
        MetroToast.show(context, R.string.ssx_scene_applied)
    }
    PageNote(stringResource(R.string.ssx_scene_hint))
    presets.forEach { (label, scene) -> MetroButton(stringResource(label), Modifier.fillMaxWidth()) { apply(scene) } }
    if (saved.isNotEmpty()) Title(stringResource(R.string.ssx_scene_mine))
    saved.forEach { scene ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(scene.name, Modifier.weight(1f)) { apply(scene) }
            PageChip(stringResource(R.string.pin_to_start), false, "ss:scene:pin:${scene.name}") {
                runCatching { context.startActivity(com.metrowin.launcher.data.StartPin.intent(context, com.metrowin.launcher.data.MiniLink.scene(scene.name), scene.name)) }
            }
            PageChip(stringResource(R.string.ssx_scene_delete), false, "ss:scene:del:${scene.name}", Modifier.describe(stringResource(R.string.a11y_delete_scene, scene.name))) { saved = saved - scene; SettingsPrefs.saveScenes(context, saved) }
        }
    }
    Title(stringResource(R.string.ssx_scene_save))
    MetroTextField(name, { name = it }, stringResource(R.string.ssx_scene_name), Modifier.fillMaxWidth())
    MetroButton(stringResource(R.string.ssx_scene_save), Modifier.fillMaxWidth()) {
        val n = name.trim()
        if (n.isEmpty()) return@MetroButton
        saved = saved.filter { it.name != n } + sceneNow(context, n)
        SettingsPrefs.saveScenes(context, saved)
        name = ""
    }
}

/** USB debugging, show touches, pointer location: behind its own option, with a plain warning. */
@Composable
internal fun DevPage() {
    val context = LocalContext.current
    val adb = watched(uris = listOf(globalUri("adb_enabled"))) { context.global("adb_enabled", 0) == 1 }
    val touches = watched(uris = listOf(systemUri("show_touches"))) { context.system("show_touches", 0) == 1 }
    val pointer = watched(uris = listOf(systemUri("pointer_location"))) { context.system("pointer_location", 0) == 1 }
    PageNote(stringResource(R.string.ssx_dev_warn))
    ToggleSetting(label = stringResource(R.string.ssx_dev_adb), checked = adb, onChange = { exec(context, "settings", "put", "global", "adb_enabled", flag(it)) }, tag = "ss:adb")
    ToggleSetting(label = stringResource(R.string.ssx_dev_touches), checked = touches, onChange = { exec(context, "settings", "put", "system", "show_touches", flag(it)) }, tag = "ss:touches")
    ToggleSetting(label = stringResource(R.string.ssx_dev_pointer), checked = pointer, onChange = { exec(context, "settings", "put", "system", "pointer_location", flag(it)) }, tag = "ss:pointer")
}
