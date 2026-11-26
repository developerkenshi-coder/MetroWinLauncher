package com.metrowin.launcher.maps

import androidx.compose.ui.res.pluralStringResource

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.roundToInt

/** The color of the alternatives: the one in use is the accent, the others are grey and dashed on the map (MG56). */
internal val ALT_COLORS = intArrayOf(MapsStyle.Steel)

/** Green, yellow and red for a line that climbs gently, steadily or steeply. */
internal val SLOPE_COLORS = intArrayOf(MapsStyle.Green, MapsStyle.Yellow, MapsStyle.Red)

internal fun altColor(index: Int, selected: Boolean, accent: Int) = if (selected) accent else ALT_COLORS[index % ALT_COLORS.size]

// --- the route sheet

/** One alternative as a row with a bar of its color: the time large, and under it the distance, the turns and the climb when it is known. */
@Composable
internal fun AlternativeRow(route: Route, index: Int, isSelected: Boolean, climb: Pair<Double, Double>?, miles: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val color = if (isSelected) LocalAccent.current else Color(ALT_COLORS[index % ALT_COLORS.size])
    val details = listOfNotNull(
        distanceText(route.meters, miles = miles), pluralStringResource(R.plurals.mp3_cmp_turns, Trip.turns(route), Trip.turns(route)),
        climb?.let { stringResource(R.string.mp3_cmp_up, distanceText(it.first, miles = miles)) },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().background(if (isSelected) color.copy(alpha = 0.16f) else Color.Transparent).metroPress(onClick = onClick).testTag("maps:alt:$index")
            .semantics { role = Role.RadioButton; this.selected = isSelected }.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 6.dp, height = 44.dp).background(color))
        Column(Modifier.weight(1f)) {
            MetroText(durationText(context, route.seconds), size = 22.sp, weight = if (isSelected) FontWeight.SemiBold else FontWeight.Light, maxLines = 1, tabular = true)
            PageNote(details)
        }
    }
}

/** The arrows that go from one turn to the next: the map follows, the turn is written between them. */
@Composable
internal fun StepPreview(steps: List<Step>, focus: Int, onStep: (Int) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().background(LocalMetroColors.current.subtle.copy(alpha = 0.12f)), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SquareButton(Mark.Back, stringResource(R.string.mp3_prev), "maps:step:prev") { onStep((focus - 1).coerceAtLeast(0)) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            if (focus in steps.indices) {
                MetroText(stepText(context, steps[focus]), size = 16.sp, maxLines = 3, modifier = Modifier.testTag("maps:step:now"))
                PageNote("${focus + 1} / ${steps.size}")
            } else PageNote(stringResource(R.string.mp3_step_hint))
        }
        SquareButton(Mark.Arrow, stringResource(R.string.mp3_next), "maps:step:next") { onStep((focus + 1).coerceAtMost(steps.lastIndex)) }
    }
}

/**
 * One line of the instructions (MG64, MG65): the sign of the turn large in a square of the accent, the words with the road in the accent, how far it is from the start; a touch takes the map there.
 * The line in use is lit, the ones already past (before [focus]) are grey.
 */
@Composable
internal fun StepRowView(row: Trip.Row, focus: Int, miles: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val s = row.step
    val last = row.index + (if (row.then != null) 1 else 0)
    val on = focus >= row.index && focus <= last
    val past = focus > last
    val accent = LocalAccent.current
    val ink = if (past) LocalMetroColors.current.subtle else LocalMetroColors.current.foreground
    Row(
        Modifier.fillMaxWidth().background(if (on) accent.copy(alpha = 0.16f) else Color.Transparent).metroPress(onClick = onClick).testTag("maps:step:${row.index}").padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(48.dp).background(if (past) LocalMetroColors.current.subtle.copy(alpha = 0.5f) else accent), contentAlignment = Alignment.Center) { ManeuverIcon(s, 40.dp, onAccent()) }
        Column(Modifier.weight(1f)) {
            MetroText(stepText(context, s), size = 18.sp, maxLines = 3, color = ink, highlight = if (past) "" else s.name.ifBlank { s.ref })
            row.then?.let { n -> MetroText(stringResource(R.string.mp3_then, distanceText(s.meters, miles = miles), stepText(context, n)), size = 16.sp, maxLines = 3, color = LocalMetroColors.current.subtle) }
            if (s.meters > 0 && row.then == null) PageNote(distanceText(s.meters, miles = miles))
        }
        MetroText(distanceText(row.at, miles = miles), size = 14.sp, maxLines = 1, color = LocalMetroColors.current.subtle)
    }
}

/** The sign of a turn in thin lines with square ends: an arrow turned the way to go, a ring with the exit number, a dot for the start, a flag for the arrival. */
@Composable
internal fun ManeuverIcon(step: Step, size: Dp = 32.dp, ink: Color = LocalMetroColors.current.foreground) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 2.5.dp.toPx()
            val c = center
            val r = this.size.minDimension * 0.38f
            when {
                step.type == "depart" -> drawCircle(ink, r * 0.5f, c)
                step.type == "arrive" -> {
                    drawLine(ink, Offset(c.x - r * 0.6f, c.y - r), Offset(c.x - r * 0.6f, c.y + r), w, StrokeCap.Square)
                    drawRect(ink, Offset(c.x - r * 0.6f, c.y - r), Size(r * 1.5f, r), style = Stroke(w))
                }
                step.roundabout -> drawCircle(ink, r, c, style = Stroke(w))
                else -> rotate(Trip.angle(step) ?: 0f, c) {
                    drawLine(ink, Offset(c.x, c.y + r), Offset(c.x, c.y - r), w, StrokeCap.Square)
                    drawLine(ink, Offset(c.x, c.y - r), Offset(c.x - r * 0.6f, c.y - r * 0.35f), w, StrokeCap.Square)
                    drawLine(ink, Offset(c.x, c.y - r), Offset(c.x + r * 0.6f, c.y - r * 0.35f), w, StrokeCap.Square)
                }
            }
        }
        if (step.roundabout && step.exit > 0) MetroText(step.exit.toString(), size = (size.value * 0.4f).sp, maxLines = 1, color = ink)
    }
}

/**
 * The heights along a route as an area (the line colored green, yellow or red by the slope when [colored]); the finger on it tells [onProbe] where, as a
 * fraction of the route, and the height and the distance are written above.
 */
@Composable
internal fun ElevationProfile(heights: List<Double>, meters: Double, colored: Boolean, miles: Boolean, onProbe: (Double) -> Unit) {
    val accent = LocalAccent.current
    val fg = LocalMetroColors.current.foreground
    val low = heights.min()
    val high = heights.max()
    var probe by remember(heights) { mutableStateOf<Float?>(null) }
    val here = probe?.let { heights[(it * (heights.size - 1)).roundToInt().coerceIn(0, heights.lastIndex)] }
    PageNote(if (here != null) "${here.toInt()} m · ${distanceText(meters * probe!!, miles = miles)}" else "${low.toInt()} – ${high.toInt()} m")
    val classes = if (colored) Trip.slopeClasses(heights, meters) else emptyList()
    Canvas(
        Modifier.fillMaxWidth().height(90.dp).background(LocalMetroColors.current.subtle.copy(alpha = 0.15f)).testTag("maps:profile").pointerInput(heights) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                fun at(x: Float) { val f = (x / size.width).coerceIn(0f, 1f); probe = f; onProbe(f.toDouble()) }
                at(down.position.x)
                drag(down.id) { change -> at(change.position.x); change.consume() }
            }
        },
    ) {
        if (heights.size < 2) return@Canvas
        val span = (high - low).coerceAtLeast(1.0)
        fun x(i: Int) = size.width * i / (heights.size - 1)
        fun y(h: Double) = size.height - ((h - low) / span).toFloat() * size.height * 0.9f - size.height * 0.05f
        val line = Path()
        heights.forEachIndexed { i, h -> if (i == 0) line.moveTo(x(i), y(h)) else line.lineTo(x(i), y(h)) }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, accent.copy(alpha = 0.35f))
        if (classes.isEmpty()) drawPath(line, accent, style = Stroke(width = 3f))
        else classes.forEachIndexed { i, k -> drawLine(Color(SLOPE_COLORS[k]), Offset(x(i), y(heights[i])), Offset(x(i + 1), y(heights[i + 1])), 4f) }
        drawLine(accent, Offset(0f, size.height), Offset(size.width, size.height), 2f)
        probe?.let { f ->
            val px = size.width * f
            drawLine(fg, Offset(px, 0f), Offset(px, size.height), 2f)
            // A square on the line where the finger is (MG63).
            val py = y(heights[(f * (heights.size - 1)).roundToInt().coerceIn(0, heights.lastIndex)])
            drawRect(fg, Offset(px - 5.dp.toPx(), py - 5.dp.toPx()), Size(10.dp.toPx(), 10.dp.toPx()))
            drawRect(accent, Offset(px - 3.dp.toPx(), py - 3.dp.toPx()), Size(6.dp.toPx(), 6.dp.toPx()))
        }
    }
}

// --- the page Go

/** Six squares in two columns of three: the grip that a stop is dragged by (MG48). */
@Composable
internal fun DragHandle(modifier: Modifier = Modifier) {
    val ink = LocalMetroColors.current.subtle
    Canvas(modifier.size(width = 48.dp, height = 56.dp)) {
        val d = 4.dp.toPx()
        listOf(-7.dp, 0.dp, 7.dp).forEach { dy -> listOf(-5.dp, 5.dp).forEach { dx -> drawRect(ink, Offset(center.x + dx.toPx() - d / 2, center.y + dy.toPx() - d / 2), Size(d, d)) } }
    }
}

/** The row a stop that is dragged [dy] pixels lands on, in a list of [count] rows [rowPx] high. */
internal fun dragTarget(index: Int, dy: Float, rowPx: Float, count: Int): Int = (index + (dy / rowPx).roundToInt()).coerceIn(0, count - 1)

/** A number with a minus and a plus beside it: weight, speed, consumption. */
@Composable
internal fun Stepper(label: String, tag: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MetroText(label, size = 18.sp, maxLines = 3, modifier = Modifier.weight(1f))
        GlyphButton("minus", stringResource(R.string.mp3_less), "$tag:minus", onClick = onMinus)
        GlyphButton("plus", stringResource(R.string.mp3_more), "$tag:plus", onClick = onPlus)
    }
}

/** The numbers behind the times, the calories and the fuel, changed with a minus and a plus; each change is kept at once. */
@Composable
internal fun RoutePrefsDialog(current: RouteTuning, onChange: (RouteTuning) -> Unit, onClose: () -> Unit) {
    var t by remember { mutableStateOf(current) }
    fun set(next: RouteTuning) { t = next; onChange(next) }
    val locale = java.util.Locale.getDefault()
    Panel(onClose, stringResource(R.string.mp3_prefs)) {
        PageNote(stringResource(R.string.mp3_pref_note))
        Stepper(stringResource(R.string.mp3_pref_weight, t.weightKg), "maps:pref:weight", { set(t.copy(weightKg = (t.weightKg - 5).coerceAtLeast(30))) }, { set(t.copy(weightKg = (t.weightKg + 5).coerceAtMost(200))) })
        Stepper(stringResource(R.string.mp3_pref_walk, t.walkKmh), "maps:pref:walk", { set(t.copy(walkKmh = (t.walkKmh - 1).coerceAtLeast(4))) }, { set(t.copy(walkKmh = (t.walkKmh + 1).coerceAtMost(6))) })
        Stepper(stringResource(R.string.mp3_pref_bike, t.bikeKmh), "maps:pref:bike", { set(t.copy(bikeKmh = (t.bikeKmh - 1).coerceAtLeast(12))) }, { set(t.copy(bikeKmh = (t.bikeKmh + 1).coerceAtMost(25))) })
        MetroText(stringResource(R.string.mp3_pref_margin, t.marginPct), size = 18.sp, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 10, 20).forEach { m -> PageChip(if (m == 0) "0" else "+$m%", t.marginPct == m, "maps:pref:margin:$m") { set(t.copy(marginPct = m)) } }
        }
        Stepper(
            stringResource(R.string.mp3_pref_fuel, String.format(locale, "%.1f", t.litersPer100)), "maps:pref:fuel",
            { set(t.copy(litersPer100 = ((t.litersPer100 - 0.5).coerceAtLeast(0.0) * 10).roundToInt() / 10.0)) }, { set(t.copy(litersPer100 = ((t.litersPer100 + 0.5).coerceAtMost(20.0) * 10).roundToInt() / 10.0)) },
        )
        Stepper(
            stringResource(R.string.mp3_pref_price, String.format(locale, "%.2f", t.price)), "maps:pref:price",
            { set(t.copy(price = ((t.price - 0.05).coerceAtLeast(0.0) * 100).roundToInt() / 100.0)) }, { set(t.copy(price = ((t.price + 0.05).coerceAtMost(4.0) * 100).roundToInt() / 100.0)) },
        )
    }
}

/** What shows while a point is chosen on the map: a cross at the middle, and under it the hint with the buttons that set it or give up. */
@Composable
internal fun BoxScope.MapPick(hint: String, onSet: () -> Unit, onCancel: () -> Unit) {
    val accent = LocalAccent.current
    Canvas(Modifier.align(Alignment.Center).size(44.dp).testTag("maps:pick:cross")) {
        val w = 2.5.dp.toPx()
        drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height), w + 3.dp.toPx())
        drawLine(Color.White, Offset(0f, center.y), Offset(size.width, center.y), w + 3.dp.toPx())
        drawLine(accent, Offset(center.x, 0f), Offset(center.x, size.height), w)
        drawLine(accent, Offset(0f, center.y), Offset(size.width, center.y), w)
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(LocalMetroColors.current.background).padding(12.dp).testTag("maps:pick"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroText(hint, size = 18.sp, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.mp3_pick_set), Modifier.weight(1f).testTag("maps:pick:set"), ButtonRole.Primary) { onSet() }
            MetroButton(stringResource(R.string.mp3_cancel), Modifier.weight(1f).testTag("maps:pick:cancel")) { onCancel() }
        }
    }
}

// --- on the map

/**
 * Drag the route to pass somewhere else: a long press on the line picks it up, the finger carries a ring, and where it is let go [onDrop] hears the index of
 * the point of the line that was picked up and the place. Anything not near the line is left to the other overlays (a long press elsewhere puts a pin).
 */
internal class ViaDrag(private val line: List<Pair<Double, Double>>, private val density: Float, private val accent: Int, private val onDrop: (Int, GeoPoint) -> Unit) : Overlay() {
    private var grab = -1
    private var at: GeoPoint? = null
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val point = android.graphics.Point()

    override fun onLongPress(e: MotionEvent, map: MapView): Boolean {
        val pj = map.projection
        val g = pj.fromPixels(e.x.toInt(), e.y.toInt())
        val side = pj.fromPixels(e.x.toInt() + (28 * density).toInt(), e.y.toInt())
        val limit = Geo.distance(g.latitude, g.longitude, side.latitude, side.longitude)
        if (Geo.distanceToLine(g.latitude, g.longitude, line) > limit) return false
        grab = Trip.nearestIndex(line, g.latitude, g.longitude)
        at = GeoPoint(g.latitude, g.longitude)
        map.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        map.invalidate()
        return true
    }

    override fun onTouchEvent(e: MotionEvent, map: MapView): Boolean {
        if (grab < 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { map.projection.fromPixels(e.x.toInt(), e.y.toInt()).let { at = GeoPoint(it.latitude, it.longitude) }; map.invalidate() }
            MotionEvent.ACTION_UP -> { val to = at; val from = grab; grab = -1; at = null; map.invalidate(); if (to != null) onDrop(from, to) }
            MotionEvent.ACTION_CANCEL -> { grab = -1; at = null; map.invalidate() }
        }
        return true
    }

    override fun draw(canvas: android.graphics.Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val p = at ?: return
        map.projection.toPixels(p, point)
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = android.graphics.Color.WHITE
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 13 * density, paint)
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = 4 * density
        paint.color = accent
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 10 * density, paint)
    }
}

// --- print

// Held only from the call to the end of the load (cleared in both cases below): the page must not be taken away while it loads.
@android.annotation.SuppressLint("StaticFieldLeak")
private var printing: WebView? = null

/** The itinerary through the print service of Android (on paper or as a PDF): a page of text made here, with no script and no address to load. */
internal fun printItinerary(context: Context, name: String, html: String): Boolean {
    val activity = context.activity() ?: return false
    val manager = activity.getSystemService(PrintManager::class.java) ?: return false
    val web = WebView(activity)
    web.settings.javaScriptEnabled = false
    web.settings.blockNetworkLoads = true
    web.webViewClient = object : WebViewClient() {
        private var done = false

        // Once: the page may report that it finished more than once, and each time would open a print dialog.
        override fun onPageFinished(view: WebView, url: String?) {
            if (done) return
            done = true
            manager.print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
            printing = null
        }

        // A page that did not load: nothing to print, and the view is let go of (it held the activity).
        override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
            if (!request.isForMainFrame || done) return
            done = true
            printing = null
            view.destroy()
        }
    }
    printing = web
    web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    return true
}
