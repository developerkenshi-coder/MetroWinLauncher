package com.metrowin.launcher.maps

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlin.math.roundToInt

/** The speed as the phone writes it: km/h, or mph with the miles option. */
internal fun speedText(kmh: Double, miles: Boolean) = if (miles) "${(kmh / 1.609344).roundToInt()} mph" else "${kmh.roundToInt()} km/h"

/**
 * The strip at the top of a drive: the sign of the next turn and the distance to it large, the road, the turn after it, the lanes when the server has them, and
 * what is happening (a new route, a pause, the speed over the limit). A touch says the instruction again. At [night] the color is dimmed to what the dark map allows (MG72);
 * while the route is [rerouting] a band runs under it, and when the new one is there the strip lights once (MG74).
 */
@Composable
internal fun NavStrip(step: Step?, then: Step?, meters: Double, miles: Boolean, status: String?, onRepeat: () -> Unit, rerouting: Boolean = false, night: Boolean = false) {
    val context = LocalContext.current
    val reduced = LocalReduceMotion.current
    val accent = LocalAccent.current
    val back = if (night) Color(androidx.core.graphics.ColorUtils.blendARGB(accent.toArgb(), android.graphics.Color.BLACK, 0.55f)) else accent
    val ink = Color(MapsStyle.ink(back.toArgb())).let { if (night) it.copy(alpha = 0.9f) else it }
    val flash = remember { Animatable(0f) }
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(rerouting) {
        if (was && !rerouting && !reduced) { flash.snapTo(0.55f); flash.animateTo(0f, MapsMotion.spec(false, MapsMotion.SLOW)) }
        was = rerouting
    }
    Column(Modifier.fillMaxWidth().drawWithContent { drawContent(); if (flash.value > 0f) drawRect(Color.White.copy(alpha = flash.value)) }.background(back).metroPress(onClick = onRepeat).testTag("maps:nav")) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ManeuverIcon(step ?: Step("arrive", "", "", 0.0, 0.0, 0.0), 64.dp, ink)
                Column(Modifier.weight(1f)) {
                    MetroText(distanceText(if (meters < 10) 0.0 else NavMath.spoken(meters), miles = miles), size = 44.sp, maxLines = 1, color = ink, modifier = Modifier.testTag("maps:nav:distance"))
                    MetroText(step?.let { stepText(context, it) } ?: stringResource(R.string.mp_step_arrive), size = 20.sp, maxLines = 4, color = ink, modifier = Modifier.testTag("maps:nav:text"))
                }
            }
            if (step != null && step.lanes.isNotEmpty()) LaneRow(NavMath.lanes(step.lanes), ink)
            if (then != null) MetroText(stringResource(R.string.mp4_nav_then, stepText(context, then)), size = 16.sp, maxLines = 4, color = ink, modifier = Modifier.padding(top = 4.dp).testTag("maps:nav:then"))
            if (status != null) MetroText(status, size = 16.sp, maxLines = 3, color = ink, modifier = Modifier.padding(top = 4.dp).testTag("maps:nav:status"))
        }
        if (rerouting) RerouteBand(ink)
    }
}

/** A thin band that runs along the foot of the strip while the new route is on its way: a block of the ink sliding across; still (half of it) with "reduce animations". */
@Composable
private fun RerouteBand(ink: Color) {
    val reduced = LocalReduceMotion.current
    val at = if (reduced) 0.25f else rememberInfiniteTransition(label = "reroute").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = MapsMotion.ease), RepeatMode.Restart), label = "reroute").value
    Canvas(Modifier.fillMaxWidth().height(4.dp).testTag("maps:nav:band")) {
        drawRect(ink.copy(alpha = 0.25f))
        val w = size.width * 0.3f
        drawRect(ink, Offset((size.width + w) * at - w, 0f), Size(w, size.height))
    }
}

/** The lanes of the road ahead: a box for each, the arrows of what it is for, bright for the lanes to take and dim for the others. */
@Composable
private fun LaneRow(lanes: List<NavMath.Lane>, ink: Color) {
    Row(Modifier.padding(top = 6.dp).testTag("maps:nav:lanes").semantics { contentDescription = lanes.joinToString { l -> l.indications.joinToString("+") } }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lanes.forEach { lane ->
            val color = if (lane.valid) ink else ink.copy(alpha = 0.35f)
            Canvas(Modifier.size(width = 30.dp, height = 34.dp).background(ink.copy(alpha = if (lane.valid) 0.18f else 0.06f))) {
                val w = 2.5.dp.toPx()
                val c = center
                val r = size.height * 0.36f
                lane.indications.ifEmpty { listOf("straight") }.forEach { ind ->
                    rotate(NavMath.laneAngle(ind), c) {
                        drawLine(color, Offset(c.x, c.y + r), Offset(c.x, c.y - r), w, StrokeCap.Square)
                        drawLine(color, Offset(c.x, c.y - r), Offset(c.x - r * 0.55f, c.y - r * 0.3f), w, StrokeCap.Square)
                        drawLine(color, Offset(c.x, c.y - r), Offset(c.x + r * 0.55f, c.y - r * 0.3f), w, StrokeCap.Square)
                    }
                }
            }
        }
    }
}

/** What the bar at the bottom of a drive shows and does. */
internal class NavBarState(
    val arrive: String, val remaining: String, val distance: String, val paused: Boolean, val recording: Boolean, val level: Int, val canSkip: Boolean, val simulating: Boolean, val simSpeed: String,
)

internal class NavBarActions(
    val onPause: () -> Unit, val onOverview: () -> Unit, val onVoice: () -> Unit, val onRecord: () -> Unit, val onShare: () -> Unit, val onSkip: () -> Unit,
    val onSimSpeed: () -> Unit, val onPrefs: () -> Unit, val onEnd: () -> Unit, val onClosed: () -> Unit = {},
)

/** The bar at the bottom of a drive: the arrival, the time and the distance left large, and the buttons that act on the drive. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NavBar(s: NavBarState, a: NavBarActions, modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    Column(modifier.fillMaxWidth().onMap().padding(horizontal = 12.dp, vertical = 8.dp).testTag("maps:navbar"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Three flat tiles (MG70): when you arrive, how long, how far.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(s.arrive to R.string.mp4_nav_arrival, s.remaining to R.string.mp4_nav_time, s.distance to R.string.mp4_nav_distance).forEachIndexed { i, (text, label) ->
                Column(Modifier.weight(1f).background(colors.subtle.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 4.dp)) {
                    MetroText(text, size = 26.sp, maxLines = 1, tabular = true, modifier = Modifier.testTag("maps:navbar:$i"))
                    MetroText(stringResource(label), size = 12.sp, maxLines = 1, color = colors.subtle)
                }
            }
        }
        // What you reach for while driving stays in view (Waze keeps few buttons on the road); the rest waits under "more".
        var more by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageChip(stringResource(if (s.paused) R.string.mp_track_resume else R.string.mp_track_pause), s.paused, "maps:nav:pause") { a.onPause() }
            PageChip(stringResource(R.string.mp4_nav_overview), false, "maps:nav:overview") { a.onOverview() }
            PageChip(stringResource(listOf(R.string.mp4_voice_0, R.string.mp4_voice_1, R.string.mp4_voice_2, R.string.mp4_voice_3)[s.level.coerceIn(0, 3)]), false, "maps:nav:voice") { a.onVoice() }
            if (s.simulating) PageChip(s.simSpeed, true, "maps:nav:simspeed") { a.onSimSpeed() }
            PageChip(stringResource(R.string.mail_more) + if (more) " \u25B2" else " \u25BC", more, "maps:nav:more") { more = !more }
            PageChip(stringResource(R.string.mp4_nav_end), true, "maps:nav:end") { a.onEnd() }
        }
        if (more) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageChip(stringResource(if (s.recording) R.string.mp4_nav_record_stop else R.string.mp4_nav_record), s.recording, "maps:nav:record") { a.onRecord() }
            PageChip(stringResource(R.string.mp4_nav_share), false, "maps:nav:share") { a.onShare() }
            if (!s.simulating) PageChip(stringResource(R.string.mt3_closed_chip), false, "maps:nav:closed") { a.onClosed() }
            if (s.canSkip) PageChip(stringResource(R.string.mp4_nav_skip), false, "maps:nav:skip") { a.onSkip() }
            PageChip(stringResource(R.string.mp4_nav_prefs), false, "maps:nav:prefs") { a.onPrefs() }
        }
    }
}

/**
 * The speed in a large square over the map (MG69): the square turns the red of Metro while it is over the limit the user chose, and that limit stands beside it on a round sign, white with a red ring (MG68).
 * There is no data of the limits of the roads: the sign shows only the limit that was set.
 */
@Composable
internal fun NavSpeed(kmh: Int, limit: Int, miles: Boolean, over: Boolean, modifier: Modifier = Modifier) {
    val shown = if (miles) Math.round(kmh / 1.609344f) else kmh
    val back = if (over) Color(MapsStyle.Red) else LocalMetroColors.current.background
    val ink = if (over) Color(MapsStyle.ink(MapsStyle.Red)) else LocalMetroColors.current.foreground
    Row(modifier.testTag("maps:nav:speed"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.size(72.dp).background(back).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            MetroText(shown.toString(), size = MapsStyle.T32.sp, color = ink, maxLines = 1, tabular = true)
            MetroText(if (miles) "mph" else "km/h", size = MapsStyle.T12.sp, color = ink, maxLines = 1)
        }
        if (limit > 0) Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(56.dp)) {
                drawCircle(Color.White)
                drawCircle(Color(MapsStyle.Red), size.minDimension / 2 - 3.dp.toPx(), style = Stroke(6.dp.toPx()))
            }
            // The limit is kept in km/h: beside a speed in miles it is shown in miles too.
            MetroText((if (miles) Math.round(limit / 1.609344f) else limit).toString(), size = MapsStyle.T20.sp, color = Color.Black, maxLines = 1, weight = FontWeight.SemiBold)
        }
    }
}

/** A large check that draws itself in a square of the accent (MG71): once, 350 ms; whole at once with "reduce animations". */
@Composable
internal fun ArrivedCheck(modifier: Modifier = Modifier) {
    val reduced = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) progress.animateTo(1f, MapsMotion.spec(false, MapsMotion.SLOW)) }
    val accent = LocalAccent.current
    val ink = Color(MapsStyle.ink(accent.toArgb()))
    Canvas(modifier.size(96.dp).testTag("maps:arrived:check")) {
        drawRect(accent)
        val path = Path().apply { moveTo(size.width * 0.24f, size.height * 0.52f); lineTo(size.width * 0.43f, size.height * 0.70f); lineTo(size.width * 0.77f, size.height * 0.31f) }
        val part = Path()
        val measure = PathMeasure().apply { setPath(path, false) }
        measure.getSegment(0f, measure.length * progress.value, part, true)
        drawPath(part, ink, style = Stroke(8.dp.toPx(), cap = StrokeCap.Square))
    }
}

/** What the screen asks of the user who has arrived: park (by car), walk the last stretch (by car), or close. */
@Composable
internal fun ArrivedDialog(name: String, car: Boolean, canWalk: Boolean, onPark: () -> Unit, onWalk: () -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp4_arrived_title)) {
        ArrivedCheck(Modifier.align(Alignment.CenterHorizontally))
        if (name.isNotBlank()) MetroText(name, size = 18.sp, maxLines = 3)
        if (car) Wide(stringResource(R.string.mp4_park_save), ButtonRole.Primary, "maps:arrived:park") { onPark() }
        if (car && canWalk) Wide(stringResource(R.string.mp4_walk_last), tag = "maps:arrived:walk") { onWalk() }
    }
}

/** What the drive says and when it warns: the speed limit (the user's own, there is no data of limits), and how much the voice says. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NavPrefsDialog(limit: Int, level: Int, miles: Boolean, onLimit: (Int) -> Unit, onLevel: (Int) -> Unit, onClose: () -> Unit) {
    var l by remember { mutableIntStateOf(limit) }
    var v by remember { mutableIntStateOf(level) }
    Panel(onClose, stringResource(R.string.mp4_nav_prefs)) {
        PageNote(stringResource(R.string.mp4_pref_limit))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mp4_off), l == 0, "maps:navpref:limit:0") { l = 0; onLimit(0) }
            listOf(30, 50, 70, 90, 110, 130).forEach { k -> PageChip(speedText(k.toDouble(), miles), l == k, "maps:navpref:limit:$k") { l = k; onLimit(k) } }
        }
        PageNote(stringResource(R.string.mp4_pref_voice))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.mp4_voice_0, R.string.mp4_voice_1, R.string.mp4_voice_2, R.string.mp4_voice_3).forEachIndexed { i, id -> PageChip(stringResource(id), v == i, "maps:navpref:voice:$i") { v = i; onLevel(i) } }
        }
    }
}

/** The strip at the top of a trip by public transport: what to do now, how far, and a way to end. */
@Composable
internal fun GuideStrip(note: GuideNote, miles: Boolean, onEnd: () -> Unit, night: Boolean = false) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val back = if (night) Color(androidx.core.graphics.ColorUtils.blendARGB(accent.toArgb(), android.graphics.Color.BLACK, 0.55f)) else accent
    val ink = Color(MapsStyle.ink(back.toArgb()))
    val text = when (note.kind) {
        GuideNote.Kind.Walk -> stringResource(R.string.mp15_guide_walk, note.name)
        GuideNote.Kind.Board -> stringResource(R.string.mp15_guide_board, note.line, note.head, clock(context, note.at), note.name)
        GuideNote.Kind.Ride -> stringResource(R.string.mp15_guide_ride, note.line, note.name)
        GuideNote.Kind.Arrived -> stringResource(R.string.mp15_guide_arrived)
    }
    // A long press shares what the strip says (stop, line, time) with whoever is waiting too.
    val share = {
        runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Unit
    }
    Column(Modifier.fillMaxWidth().background(back).pointerInput(text) { detectTapGestures(onLongPress = { share() }) }.padding(horizontal = 14.dp, vertical = 10.dp).testTag("maps:guide")) {
        if (note.kind != GuideNote.Kind.Arrived) MetroText(distanceText(if (note.meters < 10) 0.0 else NavMath.spoken(note.meters), miles = miles), size = 44.sp, maxLines = 1, color = ink, modifier = Modifier.testTag("maps:guide:distance"))
        MetroText(text, size = 20.sp, maxLines = 4, color = ink, modifier = Modifier.testTag("maps:guide:text"))
        if (note.kind == GuideNote.Kind.Ride) MetroText(stringResource(R.string.mp15_guide_left, note.stopsLeft), size = 16.sp, maxLines = 1, color = ink)
        Row(Modifier.padding(top = 6.dp)) { PageChip(stringResource(R.string.mp15_guide_end), false, "maps:guide:end") { onEnd() } }
    }
}
