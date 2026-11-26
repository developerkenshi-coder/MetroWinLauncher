package com.metrowin.launcher.maps

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** What the stops of the map need: from this zoom they are asked for and drawn, the pause between two looks at the map, the reach of a touch (dp) on a stop. */
internal object Stops {
    const val MIN_ZOOM = 15.0
    const val LABEL_ZOOM = 17.0
    const val TICK_MS = 1500L
    const val TOUCH_DP = 26f
}

/** The stops on the map as small squares of the accent with the name beside them from a close zoom; a touch on one asks for its table of departures ([onStop]). */
internal class StopLayer(private val density: Float, private val onStop: (MapStop) -> Unit) : Overlay() {
    @Volatile var stops: List<MapStop> = emptyList()
    @Volatile var accent: Int = android.graphics.Color.BLUE
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * density; color = android.graphics.Color.WHITE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * density; color = android.graphics.Color.BLACK }
    private val halo = Paint(text).apply { style = Paint.Style.STROKE; strokeWidth = 3 * density; color = android.graphics.Color.WHITE }
    private val point = Point()

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow || map.zoomLevelDouble < Stops.MIN_ZOOM) return
        val pj = map.projection
        val h = 5 * density
        val labels = map.zoomLevelDouble >= Stops.LABEL_ZOOM
        stops.forEach { s ->
            pj.toPixels(GeoPoint(s.lat, s.lon), point)
            if (point.x < -80 || point.y < -20 || point.x > canvas.width + 80 || point.y > canvas.height + 20) return@forEach
            val cx = point.x.toFloat()
            val cy = point.y.toFloat()
            fill.color = when (s.kind) { 1 -> 0xFFD13438.toInt(); 2 -> 0xFF8E3A9E.toInt(); 3 -> 0xFF2E9B4A.toInt(); else -> accent }
            canvas.drawRect(RectF(cx - h, cy - h, cx + h, cy + h), fill)
            canvas.drawRect(RectF(cx - h, cy - h, cx + h, cy + h), edge)
            if (labels) {
                canvas.drawText(s.name, cx + h + 4 * density, cy + 4 * density, halo)
                canvas.drawText(s.name, cx + h + 4 * density, cy + 4 * density, text)
            }
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, map: MapView): Boolean {
        if (map.zoomLevelDouble < Stops.MIN_ZOOM) return false
        val pj = map.projection
        val reach = Stops.TOUCH_DP * density
        val hit = stops.minByOrNull { s -> pj.toPixels(GeoPoint(s.lat, s.lon), point); Math.hypot((point.x - e.x).toDouble(), (point.y - e.y).toDouble()) } ?: return false
        pj.toPixels(GeoPoint(hit.lat, hit.lon), point)
        if (Math.hypot((point.x - e.x).toDouble(), (point.y - e.y).toDouble()) > reach) return false
        onStop(hit)
        return true
    }
}

/** What the button of the stops says of itself: 0 shown, 1 zoom too low, 3 not reached. */
internal class StopsState {
    var status = androidx.compose.runtime.mutableIntStateOf(0)
    var shown = androidx.compose.runtime.mutableIntStateOf(0)
}

/**
 * The loop of the stops while the button is on, the map is in front and the screen is the map: when the map has moved or zoomed, the stops of its box are asked for
 * (one request, from zoom 15) and drawn; the pause between two looks keeps it from asking while the map is dragged.
 */
@Composable
internal fun ShownStops(map: MapView, layer: StopLayer, state: StopsState, enabled: Boolean, servers: MapsServers) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(enabled, servers.transit) {
        layer.stops = emptyList(); state.shown.intValue = 0; map.invalidate()
        if (!enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last: DoubleArray? = null
            while (true) {
                if (map.zoomLevelDouble < Stops.MIN_ZOOM || map.height == 0) { state.status.intValue = 1; layer.stops = emptyList(); state.shown.intValue = 0; last = null }
                else {
                    val b = map.boundingBox
                    val now = doubleArrayOf(b.latSouth, b.lonWest, b.latNorth, b.lonEast)
                    val inside = last?.let { now[0] >= it[0] && now[1] >= it[1] && now[2] <= it[2] && now[3] <= it[3] } == true
                    if (!inside) {
                        val dLat = (b.latNorth - b.latSouth) * 0.25
                        val dLon = (b.lonEast - b.lonWest) * 0.25
                        val box = doubleArrayOf(b.latSouth - dLat, b.lonWest - dLon, b.latNorth + dLat, b.lonEast + dLon)
                        val url = Transit.stopsUrl(servers.transit, box[0], box[1], box[2], box[3])
                        val found = netIo { Transit.parseStops(Transit.getRaw(url, servers.transit, Transit.userAgent(context)) ?: return@netIo null) }
                        if (found == null) { state.status.intValue = 3; delay(10_000) } else { layer.stops = found; state.shown.intValue = found.size; state.status.intValue = 0; last = box }
                    }
                }
                map.invalidate()
                delay(Stops.TICK_MS)
            }
        }
    }
}
