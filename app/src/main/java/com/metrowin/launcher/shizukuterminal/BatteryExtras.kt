package com.metrowin.launcher.shizukuterminal

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.metrowin.launcher.R
import com.metrowin.launcher.data.BatteryAlerts
import com.metrowin.launcher.data.BatteryHistory
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.BatteryInsights
import com.metrowin.launcher.data.BatteryNotes
import com.metrowin.launcher.data.BatteryOptions
import com.metrowin.launcher.data.BatterySample
import com.metrowin.launcher.data.ChargerGrade
import com.metrowin.launcher.datasense.DataLimitWatch
import com.metrowin.launcher.power.PowerSchedule
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.settings.ToggleSetting
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId

private const val WEEK = 7L * 86_400_000L

/** What the readings say beyond the three charts: the charges, the night, the screen, the health, the notes, the export, and every switch of the hub. */
@Composable
internal fun BatteryExtras(refresh: Int, beat: Int, onNotes: () -> Unit) {
    val context = LocalContext.current
    val week by produceState(emptyList<BatterySample>(), refresh, beat / 6) { value = withContext(Dispatchers.IO) { BatteryHistory.read(context, System.currentTimeMillis() - WEEK) } }
    val health by produceState<Int?>(null, refresh, beat / 6) { value = withContext(Dispatchers.IO) { BatteryAlerts.health(context) } }
    var notesTick by remember { mutableIntStateOf(0) }
    val notes = remember(notesTick, refresh) { BatteryNotes.all(context).takeLast(3).reversed() }
    var draft by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // An alert that cannot be shown without the permission asks for it when it is turned on.
    val needNotify = { if (!DataLimitWatch.canNotify(context)) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroText(stringResource(R.string.bx_title), size = 24.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 10.dp))
        health?.let { KeyValueRow(stringResource(R.string.bx_health), "$it %" + if (it < BatteryInsights.HEALTH_LOW) " · " + stringResource(R.string.bx_health_worn) else "") }
        val drain = BatteryInsights.drain(week.filter { it.time >= System.currentTimeMillis() - 3 * 86_400_000L })
        val level = remember(beat) { BatteryInfo.read(context)?.percent }
        BatteryInsights.minutesLeft(level ?: 0, drain)?.takeIf { level != null }?.let { KeyValueRow(stringResource(R.string.bx_autonomy_own), "~ " + BatteryInfo.duration(it)) }
        BatteryInsights.drain(week, screen = false)?.let { KeyValueRow(stringResource(R.string.bx_drain_off), "${one(it)} %/h") }
        BatteryInsights.drain(week, screen = true)?.let { KeyValueRow(stringResource(R.string.bx_drain_on), "${one(it)} %/h") }
        val (from, to) = BatteryInsights.lastNight(System.currentTimeMillis(), ZoneId.systemDefault())
        BatteryInsights.night(week, from, to, drain)?.let { n ->
            KeyValueRow(stringResource(R.string.bx_night), stringResource(R.string.bx_night_value, n.lossPercent, one(n.perHour)))
            if (n.anomalous) PageNote(stringResource(R.string.bx_night_anomaly, one(n.averagePerHour ?: 0f)))
        }
        val sessions = BatteryInsights.sessions(week).takeLast(5).reversed()
        if (sessions.isNotEmpty()) {
            MetroText(stringResource(R.string.bx_charges_title), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 6.dp))
            sessions.forEach { s ->
                val when_ = android.text.format.DateFormat.format("d/M HH:mm", s.start).toString()
                val power = s.avgWatts?.let { " · ${one(it)} W" + (s.peakWatts?.let { p -> " (${one(p)})" } ?: "") }.orEmpty()
                val tag = when (s.grade) {
                    ChargerGrade.Slow -> " · " + stringResource(R.string.bx_charger_slow)
                    ChargerGrade.Fast -> " · " + stringResource(R.string.bx_charger_fast)
                    else -> ""
                }
                KeyValueRow(when_, "${s.fromLevel}→${s.toLevel} % · ${s.minutes} min$power$tag")
            }
        }
        MetroText(stringResource(R.string.bx_notes_title), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 6.dp))
        MetroTextField(draft, { draft = it.take(60) }, stringResource(R.string.bx_note_hint), Modifier.testTag("bx:note"))
        MetroButton(stringResource(R.string.bx_note_add), Modifier.testTag("bx:note:add")) {
            if (BatteryNotes.add(context, draft)) { draft = ""; notesTick++; onNotes() }
        }
        notes.forEach { KeyValueRow(android.text.format.DateFormat.format("d/M HH:mm", it.time).toString(), it.text) }
        MetroButton(stringResource(R.string.bx_export), Modifier.testTag("bx:export")) { scope.launch { exportCsv(context) } }

        MetroText(stringResource(R.string.bx_options_title), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 10.dp))
        var chargeAlert by remember { mutableIntStateOf(BatteryOptions.chargeAlert(context)) }
        Choice(stringResource(R.string.bx_charge_alert), listOf(stringResource(R.string.bx_off) to 0, "80 %" to 80, "100 %" to 100), chargeAlert, "bx:charge") {
            chargeAlert = it; BatteryOptions.setChargeAlert(context, it); if (it > 0) needNotify()
        }
        PageNote(stringResource(R.string.bx_charge_alert_hint))
        var low by remember { mutableStateOf(BatteryOptions.lowAlerts(context)) }
        ToggleSetting(stringResource(R.string.bx_low), low, { low = it; BatteryOptions.setLowAlerts(context, it); if (it) needNotify() }, hint = stringResource(R.string.bx_low_hint), tag = "bx:low")
        var heat by remember { mutableStateOf(BatteryOptions.heatAlert(context)) }
        ToggleSetting(stringResource(R.string.bx_heat), heat, { heat = it; BatteryOptions.setHeatAlert(context, it); if (it) needNotify() }, hint = stringResource(R.string.bx_heat_hint), tag = "bx:heat")
        var worn by remember { mutableStateOf(BatteryOptions.healthAlert(context)) }
        ToggleSetting(stringResource(R.string.bx_health_alert), worn, { worn = it; BatteryOptions.setHealthAlert(context, it); if (it) needNotify() }, hint = stringResource(R.string.bx_health_alert_hint), tag = "bx:worn")
        var faces by remember { mutableStateOf(BatteryOptions.faces(context)) }
        ToggleSetting(stringResource(R.string.bx_faces), faces, { faces = it; BatteryOptions.setFaces(context, it) }, hint = stringResource(R.string.bx_faces_hint), tag = "bx:faces")
        var banner by remember { mutableStateOf(BatteryOptions.bannerWatts(context)) }
        ToggleSetting(stringResource(R.string.bx_banner_watts), banner, { banner = it; BatteryOptions.setBannerWatts(context, it) }, hint = stringResource(R.string.bx_banner_watts_hint), tag = "bx:banner")
        var dense by remember { mutableStateOf(BatteryOptions.dense(context)) }
        ToggleSetting(stringResource(R.string.bx_dense), dense, { dense = it; BatteryOptions.setDense(context, it); BatteryHistory.chain(context) }, hint = stringResource(R.string.bx_dense_hint), tag = "bx:dense")
        var keep by remember { mutableIntStateOf(BatteryOptions.keepDays(context)) }
        Choice(stringResource(R.string.bx_keep), listOf(stringResource(R.string.bx_days, 30) to 30, stringResource(R.string.bx_days, 90) to 90), keep, "bx:keep") { keep = it; BatteryOptions.setKeepDays(context, it) }

        var trigger by remember { mutableIntStateOf(Settings.Global.getInt(context.contentResolver, "low_power_trigger_level", 0)) }
        Choice(stringResource(R.string.bx_trigger), listOf(stringResource(R.string.bx_off) to 0) + listOf(5, 10, 15, 20, 30, 50).map { "$it %" to it }, trigger, "bx:trigger") {
            trigger = it
            com.metrowin.launcher.systemsettings.exec(context, "settings", "put", "global", "low_power_trigger_level", it.toString())
        }
        PageNote(stringResource(R.string.bx_trigger_hint))

        var advanced by remember { mutableStateOf(BatteryOptions.advancedReboot(context)) }
        ToggleSetting(stringResource(R.string.bx_adv_reboot), advanced, { advanced = it; BatteryOptions.setAdvancedReboot(context, it) }, hint = stringResource(R.string.bx_adv_reboot_hint), tag = "bx:adv")

        var on by remember { mutableStateOf(PowerSchedule.on(context)) }
        var hour by remember { mutableIntStateOf(PowerSchedule.hour(context)) }
        var minute by remember { mutableIntStateOf(PowerSchedule.minute(context)) }
        var off by remember { mutableStateOf(PowerSchedule.shutdown(context)) }
        ToggleSetting(stringResource(R.string.bx_ps), on, { on = it; PowerSchedule.set(context, on = it); if (it) needNotify() }, hint = stringResource(R.string.bx_ps_hint), tag = "bx:ps")
        if (on) {
            Choice(stringResource(R.string.bx_ps_what), listOf(stringResource(R.string.pw_restart) to 0, stringResource(R.string.bx_pw_shutdown) to 1), if (off) 1 else 0, "bx:ps:what") { off = it == 1; PowerSchedule.set(context, shutdown = off) }
            Choice(stringResource(R.string.bx_ps_hour), (0..23).map { "%02d".format(it) to it }, hour, "bx:ps:hour") { hour = it; PowerSchedule.set(context, hour = it) }
            Choice(stringResource(R.string.bx_ps_minute), listOf(0, 15, 30, 45).map { "%02d".format(it) to it }, minute, "bx:ps:minute") { minute = it; PowerSchedule.set(context, minute = it) }
        }
    }
}

@Composable
private fun Choice(label: String, options: List<Pair<String, Int>>, selected: Int, tag: String, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MetroText(label, size = 16.sp, color = LocalMetroColors.current.subtle)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options) { (text, value) -> PageChip(text, value == selected, "$tag:$value") { onPick(value) } }
        }
    }
}

/** The history as a file of lines (one reading each, with a header), offered to the apps that take files: the user picks where it goes. */
private suspend fun exportCsv(context: Context) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        File(dir, "battery-history.csv").also { f ->
            f.writeText("time,level,tenths_celsius,millivolts,microamps,microamp_hours,charging,cycles,screen_on\n" + BatteryHistory.readAll(context).joinToString("") { it.line() + "\n" })
        }
    }
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
