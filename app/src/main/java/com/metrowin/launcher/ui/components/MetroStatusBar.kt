package com.metrowin.launcher.ui.components

import androidx.compose.foundation.layout.widthIn
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.data.TabletCenter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.theme.Danger
import androidx.compose.ui.res.pluralStringResource
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.Path
import com.metrowin.launcher.data.CellState
import com.metrowin.launcher.data.CellWatcher
import com.metrowin.launcher.data.Ringer
import com.metrowin.launcher.data.StatusIcons
import com.metrowin.launcher.data.StatusItem
import com.metrowin.launcher.data.StatusReading
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.app.AlarmManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.BatteryState
import com.metrowin.launcher.gestures.ChargeAnnounce
import kotlin.math.PI
import kotlin.math.sin
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.notifications.NotificationHub
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * The room the Windows Phone status bar takes at the top, 0 while it is not shown. [topBarsPadding] leaves this much room, so that
 * the pages start under the bar.
 */
val LocalMetroStatusBar = compositionLocalOf { 0.dp }

/** How high the bar is: as the status bar of Android would be, or the camera hole if that is lower. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun metroStatusBarHeight(): Dp {
    val density = LocalDensity.current
    val top = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).getTop(density)
    return with(density) { top.toDp() }.coerceAtLeast(MIN_BAR)
}

private val MIN_BAR = 24.dp

/** The background of a bar that covers the bar of Android (over other apps): the background of the theme in the dark, its surface in the light. */
fun com.metrowin.launcher.ui.theme.MetroColors.statusBarSolid(): Color = if (dark) background else surface

/** A soft veil behind a bar with no background of its own, of the opposite shade to the text: a light photo or page never swallows it. */
private fun scrim(text: Color): androidx.compose.ui.graphics.Brush {
    val veil = if (text.luminance() > 0.5f) Color.Black else Color.White
    return androidx.compose.ui.graphics.Brush.verticalGradient(0f to veil.copy(alpha = 0.55f), 0.7f to veil.copy(alpha = 0.35f), 1f to Color.Transparent)
}

/**
 * The last broadcast of any of [actions] (null before the first), received while this is composed: a change is on the bar as the phone says
 * it, not at the next poll. Each broadcast is a new value, so what is keyed on it starts again. A sticky one (the battery) answers at once.
 */
@Composable
fun rememberBroadcast(vararg actions: String): Intent? {
    val context = LocalContext.current
    var last by remember { mutableStateOf<Intent?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                last = intent
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply { actions.forEach(::addAction) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return last
}

/** What changes the icons of the toggles and the Wi-Fi, so they follow the phone at once; the poll below stays as a net for what sends nothing. */
private val RADIO_ACTIONS = arrayOf(
    WifiManager.RSSI_CHANGED_ACTION, WifiManager.NETWORK_STATE_CHANGED_ACTION, WifiManager.WIFI_STATE_CHANGED_ACTION,
    Intent.ACTION_AIRPLANE_MODE_CHANGED, BluetoothAdapter.ACTION_STATE_CHANGED, AudioManager.RINGER_MODE_CHANGED_ACTION,
    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, LocationManager.MODE_CHANGED_ACTION,
    AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED, @Suppress("DEPRECATION") ConnectivityManager.CONNECTIVITY_ACTION,
)

/**
 * The status bar of Windows Phone: the notifications on the left, and on the right what the phone is doing (airplane mode, hotspot, VPN,
 * location, Bluetooth, alarm, silent, do not disturb, battery saver), the mobile signal with the kind of network (5G, 4G, 3G, E), the Wi-Fi,
 * the battery with its percentage and the time, thin and white over the page. [hidden] are the ids of [StatusItem] the user turned off.
 * What it shows is what the phone says now: the signal comes from the phone as it changes, the rest is read every few seconds.
 */
@Composable
fun MetroStatusBar(
    battery: BatteryInfo?,
    modifier: Modifier = Modifier,
    color: Color = com.metrowin.launcher.ui.theme.LocalMetroColors.current.foreground,
    /** Where the bar is the window of a service, over other apps, the launcher's insets say nothing: it is told how high it is, and it has a background to cover the bar of Android. */
    height: Dp = metroStatusBarHeight(),
    background: Color = Color.Transparent,
    hidden: Set<String> = emptySet(),
    /** What a screen reader's "activate" does on the bar: the pull down from the top edge has no other way for someone who cannot swipe. */
    onOpenActionCenter: (() -> Unit)? = null,
    /** The battery fills in sweeps and the bolt pulses while the phone charges (the setting "charging animation"). */
    chargeAnimation: Boolean = true,
    /** The SIM (1 or 2, its slot) that is the main one of the bar; 0 leaves it to the phone (see [CellState.shown]). */
    mainSim: Int = 0,
) {
    val context = LocalContext.current
    // The polls run only while the bar is on screen (started): with the screen off, as over the lock screen, they stop and the phone can sleep; back, they read at once.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val radioChange = rememberBroadcast(*RADIO_ACTIONS)
    val reading by produceState(StatusReading(), radioChange) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = withContext(Dispatchers.IO) { StatusIcons.read(context) }
                delay(RADIO_REFRESH_MS)
            }
        }
    }
    val cell by produceState(CellState()) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val watcher = CellWatcher(context) { value = it }
            watcher.start()
            try {
                while (true) {
                    watcher.poll()
                    delay(RADIO_REFRESH_MS)
                }
            } finally {
                watcher.stop()
            }
        }
    }
    // The minute is also told by the phone: a pause in the coroutine's clock (the phone asleep) or a change of the time or the zone does not leave it wrong.
    val clockChange = rememberBroadcast(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    val clock by produceState(LocalTime.now().truncatedTo(ChronoUnit.MINUTES), clockChange) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Every second, and the state only changes with the minute: a coroutine that wakes early or late, a clock that jumps (network time)
            // or a minute broadcast that is late never leave it wrong for more than a second.
            while (true) {
                value = LocalTime.now().truncatedTo(ChronoUnit.MINUTES)
                delay(1_000L - System.currentTimeMillis() % 1_000L)
            }
        }
    }
    val notifications by NotificationHub.entries.collectAsState()
    val is24 = DateFormat.is24HourFormat(context)
    // A tablet has the room for the date and the name of the network.
    val tablet = remember { TabletOptions.active(context) }
    val network = remember(tablet, reading, cell) { if (tablet) networkName(context) else null }
    fun on(item: StatusItem) = item.id !in hidden
    val holes = rememberTopCutouts(height)
    val notificationsPart: @Composable () -> Unit = {
        if (on(StatusItem.Notifications) && notifications.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.Bell, 14.dp, color = color)
                Spacer(Modifier.width(3.dp))
                val said = pluralStringResource(R.plurals.a11y_sb_notifications, notifications.size, notifications.size)
                MetroText(notifications.size.toString(), size = MetroType.Caption, color = color, maxLines = 1, modifier = Modifier.testTag("statusbar:notifications").semantics { contentDescription = said })
            }
        }
    }
    val togglesPart: @Composable () -> Unit = {
        if (on(StatusItem.Airplane) && reading.airplane) Said(R.string.a11y_sb_airplane) { GlyphIcon(Glyph.Airplane, 13.dp, color = color) }
        if (on(StatusItem.Hotspot) && reading.hotspot) Said(R.string.a11y_sb_hotspot) { GlyphIcon(Glyph.Hotspot, 13.dp, color = color) }
        if (on(StatusItem.Vpn) && reading.vpn) Said(R.string.a11y_sb_vpn) { GlyphIcon(Glyph.Vpn, 12.dp, color = color) }
        if (on(StatusItem.Location) && reading.location) Said(R.string.a11y_sb_location) { PinIcon(color) }
        if (on(StatusItem.Bluetooth) && reading.bluetooth) Said(R.string.a11y_sb_bluetooth) { GlyphIcon(Glyph.Bluetooth, 12.dp, color = color) }
        if (on(StatusItem.Alarm) && reading.alarm) Said(R.string.a11y_sb_alarm) { GlyphIcon(Glyph.Alarm, 13.dp, color = color) }
        if (on(StatusItem.Sound) && reading.ringer != Ringer.Normal) {
            Said(if (reading.ringer == Ringer.Vibrate) R.string.ringer_vibrate else R.string.ringer_silent) { SoundIcon(reading.ringer == Ringer.Vibrate, color) }
        }
        if (on(StatusItem.Dnd) && reading.dnd) Said(R.string.a11y_sb_dnd) { GlyphIcon(Glyph.Moon, 12.dp, color = color) }
    }
    val radiosPart: @Composable () -> Unit = {
        val sims = cell.shown(mainSim)
        val second = sims.second
        if (on(StatusItem.Signal) && !reading.airplane && sims.level >= 0) {
            // Two SIMs: under the bars of the main one, five thin lines say the other is there and how strong it is (no more room than before).
            if (second == null) Said(R.string.a11y_sb_signal, sims.level) { Bars(sims.level, 4, color) }
            else {
                val showData = on(StatusItem.DataSim) && (sims.data || second.data)
                val said = stringResource(R.string.a11y_sb_signal2, sims.level, second.level) +
                    if (showData) ", " + stringResource(R.string.a11y_sb_data_sim, (if (sims.data) sims.slot else second.slot) + 1) else ""
                Row(Modifier.semantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    // The SIM that carries the mobile data has a dot at the side of its signal: at the top for the main one, at the bottom for the other.
                    if (showData) Column(Modifier.height(16.dp).testTag("statusbar:data"), verticalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.size(3.dp).background(if (sims.data) color else Color.Transparent, CircleShape))
                        Box(Modifier.size(3.dp).background(if (second.data) color else Color.Transparent, CircleShape))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Bars(sims.level, 4, color)
                        SecondSimLines(second.level, color)
                    }
                }
            }
        }
        if (on(StatusItem.Network) && !reading.airplane && sims.level >= 0) {
            val other = second?.label
            if (other == null) sims.label?.let {
                MetroText(it, size = MetroType.Caption, color = color, maxLines = 1, modifier = Modifier.testTag("statusbar:network"))
            } else Column {
                // The kind of network of the other SIM under the main one, smaller.
                sims.label?.let { MetroText(it, size = MetroType.Caption, color = color, maxLines = 1, lineHeight = 12.sp, modifier = Modifier.testTag("statusbar:network")) }
                MetroText(other, size = 8.sp, color = color.copy(alpha = 0.8f), maxLines = 1, lineHeight = 9.sp, modifier = Modifier.testTag("statusbar:network2"))
            }
        }
        // A small R after the signal while the main SIM is on a foreign network.
        if (on(StatusItem.Roaming) && !reading.airplane && sims.level >= 0 && sims.roaming) {
            val said = stringResource(R.string.a11y_sb_roaming)
            MetroText("R", size = 9.sp, weight = FontWeight.Bold, color = color, maxLines = 1, modifier = Modifier.testTag("statusbar:roaming").semantics { contentDescription = said })
        }
        if (on(StatusItem.Wifi)) reading.wifi?.let { Said(R.string.a11y_sb_wifi) { WifiFan(it, color) } }
        if (on(StatusItem.Network) && !reading.airplane) network?.let {
            MetroText(it, size = MetroType.Caption, color = color, maxLines = 1, modifier = Modifier.widthIn(max = 160.dp).testTag("statusbar:networkname"))
        }
    }
    val batteryPart: @Composable () -> Unit = {
        if (on(StatusItem.Saver) && reading.saver) Said(R.string.a11y_sb_saver) { SaverPlus(color) }
        // As on Windows Phone 8.1 the clock is to the left of the battery.
        if (tablet && on(StatusItem.Time)) MetroText(
            remember(clock) {
                val locale = java.util.Locale.getDefault()
                java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale))
            },
            size = MetroType.Caption, color = color, maxLines = 1, modifier = Modifier.testTag("statusbar:date"),
        )
        if (on(StatusItem.Time)) MetroText(
            ClockFormat.time(clock, is24, java.util.Locale.getDefault()), size = MetroType.Caption, color = color, maxLines = 1,
            modifier = Modifier.testTag("statusbar:time"),
        )
        if (on(StatusItem.BatteryPercent)) battery?.let {
            val said = stringResource(R.string.a11y_sb_battery, it.percent)
            MetroText("${it.percent}%", size = MetroType.Caption, color = color, maxLines = 1, modifier = Modifier.testTag("statusbar:battery").semantics { contentDescription = said })
        }
        if (on(StatusItem.Battery)) battery?.let {
            val charging = it.state == BatteryState.Charging
            val sweep = rememberChargeSweep(charging && chargeAnimation, ChargeAnnounce.plugs.collectAsState().value)
            if (charging) Said(R.string.a11y_sb_charging) { Bolt(color, alpha = { 1f - 0.55f * sin(PI.toFloat() * sweep.value) }) }
            BatteryCell(it, color, sweep = { sweep.value })
        }
    }
    // Windows Phone: the icons of what the phone is doing go after a while and only the battery and the clock stay; a touch drops them back.
    // Never with TalkBack, which has to be able to find them.
    val seconds = com.metrowin.launcher.data.Extras.iconSeconds(context)
    val hides = seconds > 0 && com.metrowin.launcher.ui.theme.LocalStyle.current.isClassic && !com.metrowin.launcher.ui.start.rememberTouchExploration()
    var touched by remember { mutableStateOf(0) }
    var iconsOut by remember { mutableStateOf(true) }
    LaunchedEffect(hides, seconds, touched) {
        iconsOut = true
        if (hides) {
            delay(seconds * 1_000L)
            iconsOut = false
        }
    }
    val still = com.metrowin.launcher.ui.theme.LocalReduceMotion.current
    val dropping: @Composable (@Composable () -> Unit) -> Unit = { part ->
        AnimatedVisibility(
            iconsOut,
            enter = if (still) EnterTransition.None else slideInVertically(metroTween(250, easing = Motion.Decelerate)) { -it } + fadeIn(metroTween(250)),
            exit = if (still) ExitTransition.None else slideOutVertically(metroTween(200, easing = Motion.Accelerate)) { -it } + fadeOut(metroTween(200)),
        ) { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { part() } }
    }
    val gap = Arrangement.spacedBy(7.dp)
    val openLabel = stringResource(R.string.gact_action_center)
    Row(
        modifier.fillMaxWidth().background(background).then(if (background == Color.Transparent) Modifier.drawBehind { drawRect(scrim(color)) } else Modifier).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).height(height)
            .padding(start = 10.dp + holes.left, end = 10.dp + holes.right)
            .testTag("statusbar")
            .then(if (hides) Modifier.pointerInput(Unit) { detectTapGestures { touched++ } } else Modifier)
            .then(if (onOpenActionCenter == null) Modifier else Modifier.semantics { onClick(label = openLabel) { onOpenActionCenter(); true } }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (holes.hasCenter) {
            // A camera in the middle: what is on the left stays on its left, the rest on its right, and none of it is under the glass.
            val room = (holes.centerStart!! - 10.dp - holes.left).coerceAtLeast(0.dp)
            Row(Modifier.width(room), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                notificationsPart(); dropping { togglesPart(); radiosPart() }
            }
            Spacer(Modifier.width(holes.centerEnd!! - holes.centerStart))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.End)) {
                batteryPart()
            }
        } else {
            notificationsPart()
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                dropping { togglesPart(); radiosPart() }; batteryPart()
            }
        }
    }
}

private const val RADIO_REFRESH_MS = 4_000L

/** An icon with no text of its own, named for a screen reader. */
@Composable
private fun Said(@StringRes text: Int, vararg args: Any, content: @Composable () -> Unit) {
    val said = stringResource(text, *args)
    Box(Modifier.semantics { contentDescription = said }) { content() }
}

/** Rising bars, [level] of [count] of them filled and the rest faint, as the signal of Windows Phone. */
@Composable
private fun Bars(level: Int, count: Int, color: Color) {
    Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
        val bar = size.width / (count * 2 - 1)
        for (i in 0 until count) {
            val h = size.height * (i + 1) / count
            drawRect(
                color = if (i < level.coerceAtMost(count)) color else color.copy(alpha = 0.3f),
                topLeft = Offset(i * 2 * bar, size.height - h), size = Size(bar, h),
            )
        }
    }
}

/** How many of the five lines of the other SIM are lit for [level] (0 to 4): none, one, three, four, five. */
internal fun litLines(level: Int) = (level.coerceIn(0, 4) * 5 + 2) / 4

/** The signal of the other SIM: five thin lines side by side, as many lit as it has bars (0 to 4 of the phone, spread over the five). */
@Composable
private fun SecondSimLines(level: Int, color: Color) {
    val lit = litLines(level)
    Canvas(Modifier.size(width = 16.dp, height = 2.dp)) {
        val line = size.width / 9f
        for (i in 0 until 5) drawRect(if (i < lit) color else color.copy(alpha = 0.3f), Offset(i * 2 * line, 0f), Size(line, size.height))
    }
}

/** The Wi-Fi: a fan of four solid sectors one inside the other, as many of them lit as the signal has bars (0 to 4, as the bar of Android counts them). */
@Composable
private fun WifiFan(level: Int, color: Color) {
    Canvas(Modifier.size(width = 15.dp, height = 12.dp)) {
        val base = Offset(size.width / 2, size.height)
        val pitch = size.height / 4f
        val thick = pitch - 1.dp.toPx()
        for (sector in 1..4) {
            val c = if (sector <= level) color else color.copy(alpha = 0.3f)
            if (sector == 1) {
                drawArc(c, 225f, 90f, true, Offset(base.x - pitch, base.y - pitch), Size(pitch * 2, pitch * 2))
            } else {
                val r = sector * pitch - thick / 2
                drawArc(c, 225f, 90f, false, Offset(base.x - r, base.y - r), Size(r * 2, r * 2), style = Stroke(thick, cap = StrokeCap.Butt))
            }
        }
    }
}

/** The place pin of the location: a drop in a thin line with a dot in it. */
@Composable
private fun PinIcon(color: Color) {
    Canvas(Modifier.size(width = 10.dp, height = 13.dp)) {
        val stroke = 1.3.dp.toPx()
        val r = size.width * 0.4f
        val centre = Offset(size.width / 2, r + stroke)
        val drop = Path().apply {
            moveTo(size.width / 2, size.height)
            lineTo(centre.x - r * 0.9f, centre.y + r * 0.55f)
            arcTo(androidx.compose.ui.geometry.Rect(centre.x - r, centre.y - r, centre.x + r, centre.y + r), 150f, 240f, false)
            lineTo(size.width / 2, size.height)
        }
        drawPath(drop, color, style = Stroke(stroke, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(color, radius = stroke, center = centre)
    }
}

/** Silent: a bell struck through; vibrate: a phone with a line on each side. */
@Composable
private fun SoundIcon(vibrate: Boolean, color: Color) {
    if (!vibrate) {
        Box(Modifier.size(13.dp), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Bell, 12.dp, color = color)
            Canvas(Modifier.fillMaxSize()) {
                drawLine(color, Offset(size.width * 0.1f, size.height * 0.9f), Offset(size.width * 0.9f, size.height * 0.1f), 1.4.dp.toPx())
            }
        }
    } else {
        Canvas(Modifier.size(width = 13.dp, height = 13.dp)) {
            val stroke = 1.2.dp.toPx()
            drawRoundRect(color, Offset(size.width * 0.3f, size.height * 0.08f), Size(size.width * 0.4f, size.height * 0.84f), CornerRadius(1.5.dp.toPx()), Stroke(stroke))
            drawLine(color, Offset(size.width * 0.12f, size.height * 0.3f), Offset(size.width * 0.12f, size.height * 0.7f), stroke)
            drawLine(color, Offset(size.width * 0.88f, size.height * 0.3f), Offset(size.width * 0.88f, size.height * 0.7f), stroke)
        }
    }
}

/** A plus: the battery saver is on. */
@Composable
private fun SaverPlus(color: Color) {
    Canvas(Modifier.size(9.dp)) {
        val stroke = 1.4.dp.toPx()
        drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), stroke)
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), stroke)
    }
}

/** A small lightning bolt: the battery is charging. */
@Composable
internal fun Bolt(color: Color, modifier: Modifier = Modifier.size(width = 7.dp, height = 11.dp), alpha: () -> Float = { 1f }) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.65f, 0f)
            lineTo(w * 0.05f, h * 0.58f)
            lineTo(w * 0.45f, h * 0.58f)
            lineTo(w * 0.35f, h)
            lineTo(w * 0.95f, h * 0.38f)
            lineTo(w * 0.55f, h * 0.38f)
            close()
        }
        drawPath(bolt, color, alpha = alpha())
    }
}

/** The battery lying down with its nub; filled to the charge, red when it is low. */
@Composable
internal fun BatteryCell(
    battery: BatteryInfo,
    color: Color,
    modifier: Modifier = Modifier.size(width = 20.dp, height = 11.dp),
    /** 0 to 1: how far the faint fill has gone from the charge toward full, while charging (see [rememberChargeSweep]); read in the draw block. */
    sweep: () -> Float = { 0f },
) {
    Canvas(modifier) {
        val stroke = 1.2.dp.toPx()
        val nub = 2.dp.toPx()
        val body = size.width - nub
        drawRoundRect(color, size = Size(body, size.height), cornerRadius = CornerRadius(1.dp.toPx()), style = Stroke(stroke))
        drawRect(color, topLeft = Offset(body, size.height * 0.3f), size = Size(nub, size.height * 0.4f))
        val inner = body - stroke * 4
        // Five segments with a hair between them, as many lit as the charge fills (at least one while there is any charge).
        val segments = 5
        val gap = 0.8.dp.toPx()
        val width = (inner - gap * (segments - 1)) / segments
        val lit = if (battery.percent <= 0) 0 else ((battery.percent * segments + 50) / 100).coerceIn(1, segments)
        val low = battery.percent <= 15 && battery.state == BatteryState.Discharging
        val s = sweep()
        // While charging the segments above the charge fade in as the sweep goes by.
        val reach = (segments - lit) * s
        for (i in 0 until segments) {
            val shade = when {
                i < lit -> if (low) Danger else color
                s > 0f && i - lit < reach -> color.copy(alpha = 0.55f * (1f - s * s))
                else -> continue
            }
            drawRect(shade, topLeft = Offset(stroke * 2 + i * (width + gap), stroke * 2), size = Size(width, size.height - stroke * 4))
        }
    }
}

/** See [TabletCenter.networkName]. */
@Suppress("DEPRECATION") // connectionInfo is still what gives the name without a callback
private fun networkName(context: Context): String? = TabletCenter.networkName(
    runCatching { context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.connectionInfo?.ssid }.getOrNull(),
    runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java)?.networkOperatorName }.getOrNull(),
)
