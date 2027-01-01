package com.metrowin.launcher.ui.actioncenter

import android.app.AlarmManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.StorageInfo
import com.metrowin.launcher.data.UsageAccess
import com.metrowin.launcher.data.WeatherRepository
import com.metrowin.launcher.datasense.UsageReader
import com.metrowin.launcher.datasense.bytes
import com.metrowin.launcher.notifications.MediaInfo
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.notifications.NotificationHub
import com.metrowin.launcher.todo.TodoQuick
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.onAccent
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A word to touch, in the accent colour. */
@Composable
internal fun AcLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.metroPress(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp)) {
        MetroText(text, size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, maxLines = 2)
    }
}

/** A grey button of the size of a word. */
@Composable
internal fun AcChip(text: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    Box(modifier.metroPress(onClick = onClick).litFill(on, LocalStyle.current.cardShape).padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        MetroText(text, size = 14.sp, weight = FontWeight.Normal, color = if (on) onAccent() else colors.foreground, maxLines = 1)
    }
}

internal fun Context.tryStart(intent: Intent): Boolean = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/** The clock app, or its alarms. */
internal fun openClock(context: Context) = context.tryStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))

internal fun openCalendar(context: Context) = context.tryStart(
    Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), System.currentTimeMillis())),
)

private fun nextEvent(context: Context): Pair<Long, String>? = runCatching {
    if (!LivePermissions.isGranted(context, android.Manifest.permission.READ_CALENDAR)) return null
    val now = System.currentTimeMillis()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, now); ContentUris.appendId(it, now + 2 * DateUtils.DAY_IN_MILLIS) }.build()
    context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.TITLE, CalendarContract.Instances.ALL_DAY), null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
        while (c.moveToNext()) if (c.getLong(0) >= now && c.getInt(2) == 0) return c.getLong(0) to c.getString(1).orEmpty()
        null
    }
}.getOrNull()

private class Head(val battery: String?, val alarm: Long?, val event: Pair<Long, String>?, val weather: String?, val low: Long?)

/** Under the clock: the battery, the next alarm and event, the weather as last read, and the free space when it is running out. */
@Composable
internal fun HeadInfo(options: AcOptions, shown: Boolean, onLeave: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val on = options.battery
    val wantAlarm = options.alarm
    val wantEvent = options.event
    val wantWeather = options.weather
    val head by produceState<Head?>(null, shown, on, wantAlarm, wantEvent, wantWeather) {
        while (shown) {
            value = withContext(Dispatchers.IO) {
                val manager = context.getSystemService(BatteryManager::class.java)
                val battery = if (!on) null else manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).let { percent ->
                    val full = if (Build.VERSION.SDK_INT >= 28 && manager.isCharging) manager.computeChargeTimeRemaining().takeIf { it > 0 } else null
                    listOfNotNull(
                        // A device that does not say answers with a number out of range.
                        "$percent%".takeIf { percent in 1..100 },
                        if (manager.isCharging) context.getString(R.string.ac_charging) else null,
                        full?.let { context.getString(R.string.ac_full_in, BatteryInfo.duration((it / 60_000L).toInt())) },
                    ).joinToString(" · ").ifEmpty { null }
                }
                val weather = if (!wantWeather) null else WeatherRepository(context).cached()?.let { w ->
                    "${w.temperature}° " + context.getString(w.condition.label)
                }
                val storage = StorageInfo.read()
                Head(
                    battery, if (wantAlarm) context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime else null,
                    if (wantEvent) nextEvent(context) else null, weather,
                    storage?.freeBytes?.takeIf { it * 10 < storage.totalBytes },
                )
            }
            delay(30_000L)
        }
    }
    val h = head ?: return
    fun time(millis: Long) = DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME or if (DateUtils.isToday(millis)) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)
    Column(Modifier.padding(horizontal = 4.dp).testTag("ac:head")) {
        @Composable
        fun line(text: String, tag: String, open: () -> Unit) {
            Box(Modifier.testTag(tag).metroPress(onClick = { open(); onLeave() }).padding(vertical = 2.dp)) {
                MetroText(text, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            }
        }
        val first = listOfNotNull(h.battery, h.weather).joinToString("   ")
        if (first.isNotEmpty()) line(first, "ac:battery") { context.tryStart(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
        h.alarm?.let { line(context.getString(R.string.ac_next_alarm, time(it)), "ac:alarm") { openClock(context) } }
        h.event?.let { line("${time(it.first)}  ${it.second}", "ac:event") { openCalendar(context) } }
        h.low?.let { line(context.getString(R.string.ac_space_low, bytes(it)), "ac:space") { context.tryStart(Intent(context, com.metrowin.launcher.datasense.DataSenseActivity::class.java).putExtra(com.metrowin.launcher.datasense.DataSenseActivity.VIEW, "clean")) } }
    }
}

/** Today's mobile data and the data shared with the hotspot, as the captions of their buttons; empty without the usage access. */
@Composable
internal fun dataCaptions(shown: Boolean): Pair<String?, String?> {
    val context = LocalContext.current
    val value by produceState<Pair<String?, String?>>(null to null, shown) {
        if (shown) value = withContext(Dispatchers.IO) {
            if (!UsageAccess.granted(context)) return@withContext null to null
            val reader = UsageReader(context)
            val from = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val to = System.currentTimeMillis()
            val mobile = reader.device(from, to).second?.let { bytes(it) }
            val hotspot = reader.apps(from, to).firstOrNull { it.tethering }?.total?.takeIf { it > 0 }?.let { bytes(it) }
            mobile to hotspot
        }
    }
    return value
}

/** A slider with its picture, which a touch silences and puts back, and its percent while it moves. */
@Composable
internal fun SliderRow(value: Float, onChange: (Float) -> Unit, description: String, tag: String, icon: @Composable () -> Unit, tail: @Composable () -> Unit = {}) {
    var moved by remember { mutableStateOf(0L) }
    var before by remember { mutableFloatStateOf(0.5f) }
    var said by remember { mutableStateOf(false) }
    LaunchedEffect(moved) {
        if (moved == 0L) return@LaunchedEffect
        said = true
        delay(1_200)
        said = false
    }
    fun set(v: Float) { onChange(v); moved = System.nanoTime() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.testTag("$tag:icon").metroPress(onClick = { if (value > 0.001f) { before = value; set(0f) } else set(before) }).padding(vertical = 4.dp)) { icon() }
        Box(Modifier.weight(1f).padding(start = 12.dp).testTag(tag)) { MetroSlider(value, ::set, description) }
        if (said) MetroText("${(value * 100).toInt()}%", size = 14.sp, weight = FontWeight.Normal, modifier = Modifier.padding(start = 8.dp).testTag("$tag:percent"))
        tail()
    }
}

/** The place of a song with a bar that can be dragged, and where the sound comes out. */
@Composable
internal fun MediaExtras(media: MediaInfo, sessions: List<MediaInfo>, onPick: (String) -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val duration = remember(media.title) { runCatching { media.controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) }.getOrNull() ?: 0L }
    var position by remember(media.packageName, media.title) { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(0L) }
    LaunchedEffect(media.packageName, media.title, media.playing) {
        while (duration > 0) {
            val state = media.controller.playbackState
            // Not while the finger is on it (and for a moment after, until the app says the new place).
            if (state != null && System.currentTimeMillis() - held > 1_500) {
                val since = if (media.playing) android.os.SystemClock.elapsedRealtime() - state.lastPositionUpdateTime else 0L
                position = ((state.position + since * state.playbackSpeed).toFloat() / duration).coerceIn(0f, 1f)
            }
            delay(1_000)
        }
    }
    Column(Modifier.fillMaxWidth().testTag("ac:music:extras")) {
        if (duration > 0) MetroSlider(position, { v ->
            position = v
            held = System.currentTimeMillis()
            runCatching { media.controller.transportControls.seekTo((v * duration).toLong()) }
        }, stringResource(R.string.ac_song_place), Modifier.testTag("ac:music:seek"))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            AcLink(stringResource(R.string.ac_output), Modifier.testTag("ac:music:output")) {
                // Android 14 has the list of speakers and headphones as a panel; before, the Bluetooth page does.
                val shown = Build.VERSION.SDK_INT >= 34 && runCatching { android.media.MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)
                if (!shown) context.tryStart(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                onLeave()
            }
            AcLink(stringResource(R.string.ac_open_player)) {
                val open = media.controller.sessionActivity
                val sent = open != null && runCatching { open.send() }.isSuccess
                if (!sent) context.packageManager.getLaunchIntentForPackage(media.packageName)?.let { context.tryStart(it) }
                onLeave()
            }
            // The other apps that have something to play.
            sessions.filter { it.packageName != media.packageName }.forEach { other ->
                AcLink(appName(context, other.packageName), Modifier.testTag("ac:music:other:${other.packageName}")) { onPick(other.packageName) }
            }
        }
    }
}

internal fun appName(context: Context, pkg: String): String =
    runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

/** What is in the sessions of the phone now, read again every other second. */
@Composable
internal fun mediaSessions(shown: Boolean): List<MediaInfo> {
    val context = LocalContext.current
    val list by produceState<List<MediaInfo>>(emptyList(), shown) {
        while (shown) {
            val active = MediaSessions.active(context)
            // One session needs no list: its card is up already.
            value = if (active.size < 2) emptyList() else withContext(Dispatchers.Default) { active.mapNotNull(MediaSessions::info).distinctBy { it.packageName } }
            delay(2_000)
        }
    }
    return list
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("notification", text))
    MetroToast.show(context, R.string.ac_copied)
}

/** The code, the link and the number in a notification, one touch each. */
@Composable
internal fun FoundChips(entry: NotificationEntry, modifier: Modifier, onLeave: () -> Unit) {
    val context = LocalContext.current
    val found = remember(entry.key, entry.postTime) {
        val words = listOf(entry.title, entry.longText ?: entry.text).joinToString("\n")
        Triple(AcText.code(words), AcText.link(words), AcText.phone(words))
    }
    val (code, link, phone) = found
    if (code == null && link == null && phone == null) return
    Row(modifier.horizontalScroll(rememberScrollState()).testTag("notification:found:${entry.key}"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (code != null) AcChip(stringResource(R.string.ac_copy_code, code), Modifier.testTag("notification:code:${entry.key}")) { copy(context, code) }
        if (link != null) AcChip(stringResource(R.string.ac_open_link)) { context.tryStart(Intent(Intent.ACTION_VIEW, Uri.parse(link))); onLeave() }
        if (phone != null) AcChip(stringResource(R.string.ac_call, phone)) { context.tryStart(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))); onLeave() }
    }
}

/** The extra things a long press offers: keep on top, copy, share, remember, hide its words, put away for so many minutes, clear the app. */
@Composable
internal fun MoreChips(entry: NotificationEntry, options: AcOptions, appLabel: String, onClearApp: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val words = listOf(entry.title, entry.longText ?: entry.text).filter { it.isNotBlank() }.joinToString("\n")
    val pinned = entry.key in options.pinned
    val hidden = entry.packageName in options.hiddenContent
    var minutes by remember { mutableStateOf("") }
    Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AcChip(stringResource(if (pinned) R.string.ac_unpin else R.string.ac_pin), Modifier.testTag("notification:pin:${entry.key}"), pinned) {
            options.pinned = if (pinned) options.pinned - entry.key else options.pinned + entry.key
        }
        AcChip(stringResource(R.string.ac_copy_text), Modifier.testTag("notification:copy:${entry.key}")) { copy(context, words) }
        AcChip(stringResource(R.string.ac_share_text)) {
            context.tryStart(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null))
            onLeave()
        }
        AcChip(stringResource(R.string.ac_remind), Modifier.testTag("notification:remind:${entry.key}")) {
            val ok = TodoQuick.add(context, entry.title.ifBlank { entry.text }.take(200), note = words)
            MetroToast.show(context, if (ok) R.string.ac_reminded else R.string.launch_failed)
        }
    }
    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AcChip(stringResource(if (hidden) R.string.ac_show_content else R.string.ac_hide_content, appLabel), Modifier.testTag("notification:hide:${entry.key}"), hidden) {
            options.hiddenContent = if (hidden) options.hiddenContent - entry.packageName else options.hiddenContent + entry.packageName
        }
        AcChip(stringResource(R.string.ac_clear_app, appLabel), Modifier.testTag("notification:clearapp:${entry.key}"), onClick = onClearApp)
    }
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, stringResource(R.string.ac_snooze_minutes), Modifier.weight(1f).testTag("notification:minutes:${entry.key}"), keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
        AcChip(stringResource(R.string.notif_snooze)) {
            val n = minutes.toLongOrNull()
            if (n != null && n > 0 && !NotificationHub.snooze(entry.key, n * 60_000L)) MetroToast.show(context, R.string.launch_failed)
        }
    }
}

/** A picture of a notification over the whole panel; a touch puts it away. */
@Composable
internal fun PictureViewer(picture: android.graphics.Bitmap, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().testTag("ac:viewer").background(Color.Black).pointerInput(Unit) { detectTapGestures { onClose() } }, contentAlignment = Alignment.Center) {
        Image(picture.asImageBitmap(), contentDescription = stringResource(R.string.cd_notification_picture), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

/** A section that opens, with its count; [rows] is drawn only while open. */
@Composable
internal fun Section(title: String, count: Int, tag: String, startOpen: Boolean = false, rows: @Composable () -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    val colors = LocalMetroColors.current
    Column(Modifier.padding(top = 6.dp)) {
        Box(Modifier.fillMaxWidth().testTag(tag).metroPress(onClick = { open = !open }).padding(horizontal = 24.dp, vertical = 8.dp)) {
            MetroText("$title ($count)  ${if (open) "▴" else "▾"}", size = 17.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        }
        if (open) rows()
    }
}

/** One line of a section: an app, what it says, and one thing to do about it. */
@Composable
internal fun SectionRow(title: String, text: String, action: String?, progress: Float? = null, onOpen: () -> Unit, onAction: () -> Unit = {}) {
    val colors = LocalMetroColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).metroPress(onClick = onOpen)) {
            MetroText(title, size = 15.sp, weight = FontWeight.Normal, maxLines = 1)
            if (text.isNotBlank()) MetroText(text, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            progress?.let { ProgressLine(it) }
        }
        if (action != null) AcLink(action, onClick = onAction)
    }
}

/** The bar of a download or a copy; one that does not know how far it is moves. */
@Composable
internal fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    if (progress < 0f) {
        com.metrowin.launcher.ui.components.MetroProgressBar(modifier.fillMaxWidth().padding(vertical = 3.dp))
    } else {
        val colors = LocalMetroColors.current
        Box(modifier.fillMaxWidth().padding(vertical = 3.dp).height(3.dp).background(colors.surface)) {
            Box(Modifier.fillMaxWidth(progress).height(3.dp).background(LocalAccent.current))
        }
    }
}

/** The options of the panel, opened inside it (the panel over other apps cannot raise a dialog). */
@Composable
internal fun OptionsBlock(options: AcOptions) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    @Composable
    fun title(id: Int) = MetroText(stringResource(id), size = 14.sp, weight = FontWeight.SemiBold, color = colors.subtle, modifier = Modifier.padding(top = 10.dp))
    Column(Modifier.fillMaxWidth().testTag("ac:options")) {
        title(R.string.ac_opt_columns)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(4, 5, 6).forEach { n -> AcChip("$n", Modifier.testTag("ac:columns:$n"), options.columns == n) { options.columns = n } }
        }
        listOf(
            Triple(R.string.ac_opt_haptic, options.haptic) { v: Boolean -> options.haptic = v },
            Triple(R.string.ac_opt_battery, options.battery) { v: Boolean -> options.battery = v },
            Triple(R.string.ac_opt_alarm, options.alarm) { v: Boolean -> options.alarm = v },
            Triple(R.string.ac_opt_event, options.event) { v: Boolean -> options.event = v },
            Triple(R.string.ac_opt_weather, options.weather) { v: Boolean -> options.weather = v },
            Triple(R.string.ac_opt_compact, options.compact) { v: Boolean -> options.compact = v },
            Triple(R.string.ac_opt_undo, options.undo) { v: Boolean -> options.undo = v },
            Triple(R.string.ac_opt_ongoing, options.ongoing) { v: Boolean -> options.ongoing = v },
            Triple(R.string.ac_opt_sides, options.sides) { v: Boolean -> options.sides = v },
        ).forEach { (label, on, set) -> MetroToggle(stringResource(label), on, set, Modifier.testTag("ac:opt:$label")) }
        title(R.string.ac_opt_swipe_left)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SwipeLeft.entries.forEach { s ->
                val label = stringResource(when (s) { SwipeLeft.Off -> R.string.ac_off; SwipeLeft.Snooze -> R.string.notif_snooze; SwipeLeft.Mute -> R.string.notif_mute })
                AcChip(label, Modifier.testTag("ac:swipe:${s.name}"), options.swipeLeft == s.name) { options.swipeLeft = s.name }
            }
        }
        title(R.string.ac_opt_opacity)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(100, 90, 75, 60).forEach { n -> AcChip("$n%", Modifier.testTag("ac:opacity:$n"), options.opacity == n) { options.opacity = n } }
        }
        title(R.string.ac_opt_sliders)
        val order = options.sliders()
        order.forEachIndexed { i, slider ->
            val label = stringResource(sliderLabel(slider))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MetroToggle(label, slider.name !in options.hiddenSliders, { on ->
                    options.hiddenSliders = if (on) options.hiddenSliders - slider.name else options.hiddenSliders + slider.name
                }, Modifier.weight(1f))
                AcLink("↑", Modifier.testTag("ac:up:${slider.name}")) {
                    if (i > 0) options.sliderOrder = order.toMutableList().also { it.add(i - 1, it.removeAt(i)) }.joinToString(",") { it.name }
                }
            }
        }
        title(R.string.ac_opt_buttons)
        val hidden = options.hiddenButtons
        com.metrowin.launcher.data.QuickAction.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                row.forEach { action ->
                    AcChip(stringResource(action.label), Modifier.weight(1f).testTag("ac:hide:${action.id}"), action.id !in hidden) {
                        options.hiddenButtons = if (action.id in hidden) hidden - action.id else hidden + action.id
                    }
                }
            }
        }
        title(R.string.ac_opt_app_button)
        var picking by remember { mutableStateOf(false) }
        AcLink(options.appButton.takeIf { it.isNotEmpty() }?.let { appName(context, it) } ?: stringResource(R.string.ac_app_choose), Modifier.testTag("ac:appbutton")) { picking = !picking }
        if (picking) {
            val apps by produceState<List<Pair<String, String>>>(emptyList()) {
                value = withContext(Dispatchers.IO) {
                    val pm = context.packageManager
                    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                        .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
                }
            }
            apps.forEach { (pkg, label) -> AcLink(label) { options.appButton = pkg; picking = false } }
        }
    }
}

internal fun sliderLabel(slider: AcSlider) = when (slider) {
    AcSlider.Volume -> R.string.ac_volume
    AcSlider.Ring -> R.string.ac_ring_volume
    AcSlider.Alarm -> R.string.ac_alarm_volume
    AcSlider.Brightness -> R.string.ac_brightness
    AcSlider.Torch -> R.string.ac_torch
}
