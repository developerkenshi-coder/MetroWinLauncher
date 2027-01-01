package com.metrowin.launcher.clock

import com.metrowin.launcher.ui.components.featherRow
import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.components.PivotPager
import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.metrowin.launcher.R
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogButtons
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.LoopingSelector
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroTimePicker
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class ClockPage(val title: Int) { Alarms(R.string.clk_alarms), Timers(R.string.clk_timers), Stopwatch(R.string.clk_stopwatch), World(R.string.clk_world) }

@Composable
fun ClockScreen() {
    val context = LocalContext.current
    val store = remember { ClockStore(context) }
    val is24 = DateFormat.is24HourFormat(context)
    var alarms by remember { mutableStateOf(store.alarms()) }
    var timers by remember { mutableStateOf(store.timers()) }
    var watch by remember { mutableStateOf(store.stopwatch().sane(SystemClock.elapsedRealtime())) }
    var zones by remember { mutableStateOf(store.zones()) }
    var wall by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var mono by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var editing by remember { mutableStateOf<ClockAlarm?>(null) }
    var addingTimer by remember { mutableStateOf(false) }
    var addingZone by remember { mutableStateOf(false) }
    val pager = rememberPagerState { ClockPage.entries.size }
    val page = ClockPage.entries[pager.currentPage]

    // An alarm that rings or a timer that ends while this screen is open changes what is kept: the lists follow it.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(store) {
        val prefs = Prefs.open(context, Prefs.CLOCK)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> alarms = store.alarms(); timers = store.timers() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    // The clock: a second at a time, and fast while the stopwatch runs in front.
    val fast = watch.running && page == ClockPage.Stopwatch
    LaunchedEffect(fast) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { wall = System.currentTimeMillis(); mono = SystemClock.elapsedRealtime(); delay(if (fast) 40L else 500L) }
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun putAlarm(a: ClockAlarm) {
        val armed = a.armed(ZonedDateTime.now())
        alarms = if (alarms.any { it.id == a.id }) alarms.map { if (it.id == a.id) armed else it } else alarms + armed
        store.saveAlarms(alarms)
        ClockAlerts.schedule(context, armed)
        if (armed.enabled) askNotifications()
    }
    fun putTimer(t: ClockTimer) {
        timers = if (timers.any { it.id == t.id }) timers.map { if (it.id == t.id) t else it } else timers + t
        store.saveTimers(timers)
        ClockAlerts.scheduleTimer(context, t)
        if (t.running) askNotifications()
    }
    fun putWatch(w: Stopwatch) { watch = w; store.saveStopwatch(w) }

    MiniFrame(panes = tabletWide(1000)) {
        val body: @Composable (ClockPage, Modifier) -> Unit = { which, modifier ->
            Column(modifier.padding(horizontal = 24.dp)) {
                when (which) {
                    ClockPage.Alarms -> AlarmsPage(alarms, is24, { putAlarm(it) }, { editing = it })
                    ClockPage.Timers -> TimersPage(
                        timers, wall,
                        onStart = { putTimer(it.start(wall)) }, onPause = { putTimer(it.pause(wall)) },
                        onReset = { putTimer(it.reset()); ClockAlerts.stopRinging(context, it.id, false) },
                        onDelete = { t -> timers = timers - t; store.saveTimers(timers); ClockAlerts.cancelTimer(context, t.id) },
                    )
                    ClockPage.Stopwatch -> StopwatchPage(watch, mono, { putWatch(if (watch.running) watch.stop(mono) else watch.start(mono)) }, { putWatch(watch.lap(mono)) }, { putWatch(watch.reset()) })
                    ClockPage.World -> WorldPage(zones, wall) { zones = zones - it; store.saveZones(zones) }
                }
            }
        }
        // A wide tablet is one board, two by two: four columns side by side cut the buttons of the stopwatch.
        val board = tabletWide(1000)
        if (board) Column(Modifier.weight(1f).fillMaxWidth().testTag("clk:board")) {
            ClockPage.entries.chunked(2).forEach { pair ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    pair.forEach { which ->
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            MetroText(stringResource(which.title), size = 24.sp, color = LocalAccent.current, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
                            body(which, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        } else {
            PivotHeader(ClockPage.entries.map { stringResource(it.title) }, pager, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
            PivotPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp) { index -> body(ClockPage.entries[index], Modifier.fillMaxSize()) }
        }
        val actions: @Composable (ClockPage) -> List<AppBarItem> = { which ->
            when (which) {
                ClockPage.Alarms -> listOf(AppBarItem(Mark.Add, stringResource(R.string.clk_new_alarm)) { editing = ClockAlarm(0L, LocalTime.now().hour, LocalTime.now().minute) })
                ClockPage.Timers -> listOf(AppBarItem(Mark.Add, stringResource(R.string.clk_new_timer)) { addingTimer = true })
                ClockPage.Stopwatch -> listOf(AppBarItem(Mark.Refresh, stringResource(R.string.clk_reset)) { putWatch(watch.reset()) })
                ClockPage.World -> listOf(AppBarItem(Mark.Add, stringResource(R.string.clk_add_city)) { addingZone = true })
            }
        }
        AppBar(if (board) ClockPage.entries.flatMap { actions(it) } else actions(page))
    }
    editing?.let { current ->
        AlarmDialog(
            current, is24,
            onSave = { putAlarm(if (it.id == 0L) it.copy(id = store.nextId()) else it); editing = null },
            onDelete = if (current.id == 0L) null else ({ alarms = alarms.filter { it.id != current.id }; store.saveAlarms(alarms); ClockAlerts.cancelAlarm(context, current.id); editing = null }),
            onCancel = { editing = null },
        )
    }
    if (addingTimer) TimerDialog({ length, label -> putTimer(ClockTimer(store.nextId(), label, length)); addingTimer = false }, { addingTimer = false })
    if (addingZone) ZoneDialog(zones, { zones = zones + it; store.saveZones(zones); addingZone = false }, { addingZone = false })
}

// --- alarms

@Composable
private fun AlarmsPage(alarms: List<ClockAlarm>, is24: Boolean, onChange: (ClockAlarm) -> Unit, onEdit: (ClockAlarm) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (alarms.isEmpty()) PageNote(stringResource(R.string.clk_no_alarms))
        alarms.sortedBy { it.hour * 60 + it.minute }.forEachIndexed { at, a ->
            Row(Modifier.featherRow(at).fillMaxWidth().testTag("clock:alarm:${a.id}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).metroPress(onClick = { onEdit(a) })) {
                    MetroText(timeText(a.hour, a.minute, is24), size = 40.sp, tabular = true, color = if (a.enabled) LocalMetroColors.current.foreground else LocalMetroColors.current.subtle)
                    PageNote(listOf(a.label, daysText(a)).filter { it.isNotBlank() }.joinToString(" - "))
                    a.nextRing(ZonedDateTime.now())?.let { PageNote(stringResource(R.string.clk_rings_in, BatteryInfo.duration(Duration.between(ZonedDateTime.now(), it).toMinutes().toInt() + 1))) }
                }
                MetroToggle("", a.enabled, { onChange(a.copy(enabled = it)) }, Modifier.width(120.dp))
            }
        }
    }
}

private fun timeText(hour: Int, minute: Int, is24: Boolean): String =
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()))

@Composable
private fun daysText(a: ClockAlarm): String = when (a.days) {
    0 -> stringResource(R.string.clk_once)
    127 -> stringResource(R.string.clk_every_day)
    else -> DayOfWeek.entries.filter { a.repeats(it) }.joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

@Composable
private fun AlarmDialog(initial: ClockAlarm, is24: Boolean, onSave: (ClockAlarm) -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit) {
    var time by remember { mutableStateOf(LocalTime.of(initial.hour, initial.minute)) }
    var days by remember { mutableStateOf(initial.days) }
    var label by remember { mutableStateOf(initial.label) }
    DialogFrame(onCancel = onCancel, fullPage = true) {
        MetroTimePicker(time, is24, { time = it }, tag = "clock:time")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DayOfWeek.entries.forEach { day ->
                val on = days and (1 shl (day.value - 1)) != 0
                MetroButton(day.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f).testTag("clock:day:${day.value}"), role = if (on) ButtonRole.Primary else ButtonRole.Normal) {
                    days = days xor (1 shl (day.value - 1))
                }
            }
        }
        MetroTextField(label, { label = it.take(40) }, stringResource(R.string.clk_label_hint), Modifier.testTag("clock:label"))
        DialogButtons({ onSave(initial.copy(hour = time.hour, minute = time.minute, days = days, label = label.trim(), enabled = true)) }, onCancel, "clock:ok", "clock:cancel", okText = stringResource(R.string.clk_save))
        onDelete?.let { MetroButton(stringResource(R.string.clk_delete), Modifier.fillMaxWidth().testTag("clock:delete"), role = ButtonRole.Danger, onClick = it) }
    }
}

// --- timers

@Composable
private fun TimersPage(timers: List<ClockTimer>, now: Long, onStart: (ClockTimer) -> Unit, onPause: (ClockTimer) -> Unit, onReset: (ClockTimer) -> Unit, onDelete: (ClockTimer) -> Unit) {
    // A tablet in the kitchen: while a timer runs the screen stays on, and the time is read from across the room.
    val view = androidx.compose.ui.platform.LocalView.current
    val large = com.metrowin.launcher.data.TabletOptions.on
    val running = large && timers.any { it.running }
    androidx.compose.runtime.DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (timers.isEmpty()) PageNote(stringResource(R.string.clk_no_timers))
        timers.forEachIndexed { at, t ->
            Column(Modifier.featherRow(at).fillMaxWidth().testTag("clock:timer:${t.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroText(ClockMath.timer(t.remaining(now)), size = if (large) 96.sp else 48.sp, tabular = true, color = if (t.running) LocalMetroColors.current.foreground else LocalMetroColors.current.subtle)
                if (t.label.isNotBlank()) PageNote(t.label)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t.running) MetroButton(stringResource(R.string.clk_pause)) { onPause(t) } else MetroButton(stringResource(R.string.clk_start), role = ButtonRole.Primary) { onStart(t) }
                    MetroButton(stringResource(R.string.clk_reset)) { onReset(t) }
                    MetroButton(stringResource(R.string.clk_delete)) { onDelete(t) }
                }
            }
        }
    }
}

@Composable
private fun TimerDialog(onSave: (Long, String) -> Unit, onCancel: () -> Unit) {
    var h by remember { mutableStateOf(0) }
    var m by remember { mutableStateOf(5) }
    var s by remember { mutableStateOf(0) }
    var label by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel, title = stringResource(R.string.clk_new_timer)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Triple(R.string.clk_hours, 24, h), Triple(R.string.clk_minutes, 60, m), Triple(R.string.clk_seconds, 60, s)).forEachIndexed { i, (name, size, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    PageNote(stringResource(name))
                    LoopingSelector((0 until size).map { "%02d".format(it) }, value, { v -> when (i) { 0 -> h = v; 1 -> m = v; else -> s = v } }, Modifier.fillMaxWidth(), "clock:timer:$i")
                }
            }
        }
        MetroTextField(label, { label = it.take(40) }, stringResource(R.string.clk_label_hint), Modifier.testTag("clock:timer:label"))
        // A timer of no time at all is not made.
        DialogButtons({ if (h + m + s > 0) onSave((h * 3600L + m * 60L + s) * 1000L, label.trim()) }, onCancel, "clock:timer:ok", "clock:timer:cancel", okText = stringResource(R.string.clk_save))
    }
}

// --- stopwatch

@Composable
private fun StopwatchPage(watch: Stopwatch, mono: Long, onStartStop: () -> Unit, onLap: () -> Unit, onReset: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MetroText(ClockMath.stopwatch(watch.elapsed(mono)), size = 56.sp, tabular = true, modifier = Modifier.testTag("clock:watch"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(if (watch.running) R.string.clk_stop else R.string.clk_start), Modifier.testTag("clock:watch:go"), role = ButtonRole.Primary, onClick = onStartStop)
            MetroButton(stringResource(R.string.clk_lap), Modifier.testTag("clock:watch:lap"), onClick = onLap)
            MetroButton(stringResource(R.string.clk_reset), onClick = onReset)
        }
        val splits = watch.splits()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            splits.indices.reversed().forEach { i ->
                Row(Modifier.fillMaxWidth()) {
                    MetroText(stringResource(R.string.clk_lap_n, i + 1), Modifier.weight(1f), color = LocalMetroColors.current.subtle)
                    MetroText(ClockMath.stopwatch(splits[i]), Modifier.weight(1f), tabular = true)
                    MetroText(ClockMath.stopwatch(watch.laps[i]), tabular = true, color = LocalMetroColors.current.subtle)
                }
            }
        }
    }
}

// --- world clock

@Composable
private fun WorldPage(zones: List<String>, now: Long, onRemove: (String) -> Unit) {
    val here = ZoneId.systemDefault()
    val instant = Instant.ofEpochMilli(now)
    val format = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a", Locale.getDefault())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MetroText(stringResource(R.string.clk_here), size = 24.sp, weight = FontWeight.Normal)
                PageNote(ClockMath.city(here.id))
            }
            MetroText(instant.atZone(here).format(format), size = 36.sp, tabular = true)
        }
        if (zones.isEmpty()) PageNote(stringResource(R.string.clk_no_cities))
        zones.forEachIndexed { at, zone ->
            val day = ClockMath.dayShift(instant, zone, here)
            Row(Modifier.featherRow(at).fillMaxWidth().testTag("clock:zone:$zone"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).metroPress(onClick = { onRemove(zone) })) {
                    MetroText(ClockMath.city(zone), size = 24.sp, weight = FontWeight.Normal)
                    PageNote(listOf(stringResource(when { day < 0 -> R.string.clk_yesterday; day > 0 -> R.string.clk_tomorrow; else -> R.string.clk_today }), ClockMath.offset(instant, zone, here) + " h", stringResource(R.string.clk_tap_remove)).joinToString(" - "))
                }
                MetroText(instant.atZone(ZoneId.of(zone)).format(format), size = 36.sp, tabular = true)
            }
        }
    }
}

@Composable
private fun ZoneDialog(chosen: List<String>, onPick: (String) -> Unit, onCancel: () -> Unit) {
    val all = remember { ClockMath.pickableZones() }
    var query by remember { mutableStateOf("") }
    val found = remember(query, chosen) {
        val words = query.trim().lowercase(Locale.getDefault()).replace(' ', '_')
        all.filter { it !in chosen && (words.isEmpty() || it.lowercase(Locale.ROOT).contains(words)) }.take(30)
    }
    DialogFrame(onCancel = onCancel, title = stringResource(R.string.clk_add_city)) {
        MetroTextField(query, { query = it.take(30) }, stringResource(R.string.clk_search_city), Modifier.testTag("clock:zone:search"))
        found.forEach { zone ->
            Column(Modifier.fillMaxWidth().metroPress(onClick = { onPick(zone) }).testTag("clock:pick:$zone")) {
                MetroText(ClockMath.city(zone), size = 20.sp, weight = FontWeight.Normal)
                PageNote(zone.substringBefore('/'))
            }
        }
    }
}
