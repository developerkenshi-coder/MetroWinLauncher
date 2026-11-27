package com.metrowin.launcher.maps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ParkedCar
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.floor

/**
 * The overlays of the map in groups: a group is made again only when what it shows changes ([keys] differ from the last time), not whenever any state of the screen
 * changes. A step of a drive redraws the line of the route and nothing else; a new favorite makes the favorites and nothing else.
 */
internal class LayerCache<T> {
    private val kept = HashMap<String, Pair<List<Any?>, List<T>>>()
    /** How many times a group was built (not found kept): the test counts them. */
    var built = 0
        private set

    fun get(name: String, keys: List<Any?>, build: () -> List<T>): List<T> {
        kept[name]?.let { if (it.first == keys) return it.second }
        built++
        return build().also { kept[name] = keys to it }
    }
}

/** Runs [body] while [active] is true: it is cancelled when [active] turns false (the screen off) and begun again when it turns true. */
internal suspend fun runWhileActive(active: StateFlow<Boolean>, body: suspend () -> Unit) = active.collectLatest { if (it) body() }

/** One place on the map with its picture, for [PinsLayer]. */
internal class Pin(val place: Place, val art: MarkerArt)

/** All the results of a search in one overlay (one pass of drawing and one of touch) instead of a Marker each; a touch on one calls [onTap]. */
internal class PinsLayer(private val pins: List<Pin>, private val onTap: (Place) -> Unit) : Overlay() {
    private val point = Point()

    private fun bounds(pin: Pin, map: MapView, out: IntArray) {
        map.projection.toPixels(GeoPoint(pin.place.lat, pin.place.lon), point)
        val w = pin.art.drawable.intrinsicWidth
        val h = pin.art.drawable.intrinsicHeight
        out[0] = point.x - (w * pin.art.anchorX).toInt(); out[1] = point.y - (h * pin.art.anchorY).toInt(); out[2] = out[0] + w; out[3] = out[1] + h
    }

    /** Whether the finger is on the pin or within the 48 dp a finger needs around it (a small pin is hard to hit). */
    private fun hit(r: IntArray, map: MapView, x: Float, y: Float): Boolean {
        val min = (MapsStyle.TOUCH_DP * map.context.resources.displayMetrics.density).toInt()
        val padX = maxOf(0, (min - (r[2] - r[0])) / 2)
        val padY = maxOf(0, (min - (r[3] - r[1])) / 2)
        return x >= r[0] - padX && x <= r[2] + padX && y >= r[1] - padY && y <= r[3] + padY
    }

    /** The pin under the finger: it shrinks towards its tip while it is held (MG93, the press of Metro), and comes back a moment after the finger goes. */
    private var pressed: Pin? = null

    override fun onTouchEvent(e: MotionEvent, map: MapView): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val r = IntArray(4)
                pressed = pins.asReversed().firstOrNull { bounds(it, map, r); hit(r, map, e.x, e.y) }
                if (pressed != null) map.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pressed != null) map.postDelayed({ pressed = null; map.invalidate() }, 140)
        }
        return false
    }

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val r = IntArray(4)
        pins.forEach { pin ->
            bounds(pin, map, r)
            if (r[2] < 0 || r[3] < 0 || r[0] > canvas.width || r[1] > canvas.height) return@forEach
            pin.art.drawable.setBounds(r[0], r[1], r[2], r[3])
            if (pin === pressed) { canvas.save(); canvas.scale(0.88f, 0.88f, (r[0] + r[2]) / 2f, r[3].toFloat()); pin.art.drawable.draw(canvas); canvas.restore() }
            else pin.art.drawable.draw(canvas)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, map: MapView): Boolean {
        val r = IntArray(4)
        // The last one drawn is on top: it hears the touch first.
        for (pin in pins.asReversed()) {
            bounds(pin, map, r)
            if (hit(r, map, e.x, e.y)) { onTap(pin.place); return true }
        }
        return false
    }
}

/** A marker of the map that shrinks towards its position while the finger is on it (MG93, the press of Metro) and comes back a moment after the finger goes, like the pins of [PinsLayer]. */
internal class PressMarker(view: MapView) : Marker(view) {
    private var pressed = false

    override fun onTouchEvent(e: MotionEvent, map: MapView): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (hitTest(e, map)) { pressed = true; map.invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pressed) map.postDelayed({ pressed = false; map.invalidate() }, 140)
        }
        return super.onTouchEvent(e, map)
    }

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (!pressed || shadow) return super.draw(canvas, map, shadow)
        val at = map.projection.toPixels(position, null)
        canvas.save()
        canvas.scale(0.88f, 0.88f, at.x.toFloat(), at.y.toFloat())
        super.draw(canvas, map, shadow)
        canvas.restore()
    }
}

/** A line with its box, worked out once. */
internal class BoxedLine(val box: DoubleArray, val line: Polyline)

/** Many lines (the recorded tracks) in one overlay: only those whose box meets the view are drawn. */
internal class CulledLines(private val lines: List<BoxedLine>) : Overlay() {
    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val b = map.boundingBox
        val view = doubleArrayOf(b.latSouth, b.lonWest, b.latNorth, b.lonEast)
        lines.forEach { if (Geo.overlaps(it.box, view)) it.line.draw(canvas, map, false) }
    }
}

/**
 * What the builders of the overlays share: the map, the look and the way a marker or a line is made. The look (accent, contrast, dark tiles) is read from the [state] only when a builder
 * asks for it, so that the inputs a group really reads are known (and tested, see [LayerGroups]); [zoom] is that of the map when the group is made (the groups that depend on it are keyed by `zoomStep`).
 */
internal class OverlayEnv(val map: MapView, val context: Context, val density: Float, private val state: OverlayState, val zoom: Double, val animate: Boolean = true) {
    /** The size of the markers at this zoom (MG2): the groups that use it are keyed by [PinSize] (see [LayerGroups]). */
    val size: PinSize get() = PinSize.of(zoom)
    val accent: Int get() = state.accent
    val contrast: Boolean get() = state.contrast
    val darkTiles: Boolean get() = state.darkTiles

    /** The white (or black, or dark, by the tiles and the look) edge under a line, so that it reads on every map. */
    val casing: Int get() = if (contrast) (if (darkTiles) Color.WHITE else Color.BLACK) else if (darkTiles) 0xCC000000.toInt() else Color.WHITE

    fun marker(place: Place, art: MarkerArt, click: () -> Unit): Marker = PressMarker(map).apply {
        position = GeoPoint(place.lat, place.lon)
        icon = art.drawable
        setAnchor(art.anchorX, art.anchorY)
        title = place.name
        setInfoWindow(null)
        setOnMarkerClickListener { _, _ -> click(); true }
    }

    fun marker(place: Place, icon: Drawable, click: () -> Unit): Marker = marker(place, MarkerArt(icon), click)

    fun line(points: List<Pair<Double, Double>>, color: Int, width: Float, dash: Boolean = false, dotted: Boolean = false): Polyline = Polyline(map).apply {
        // A touch on a line opens no bubble: its default one has no text, and showed as an empty box on the line of a vehicle.
        setInfoWindow(null)
        setPoints(points.map { GeoPoint(it.first, it.second) })
        outlinePaint.color = color
        outlinePaint.strokeWidth = width
        outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
        outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
        if (dotted) { outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND; outlinePaint.pathEffect = dotPath(density, width) } else if (dash) outlinePaint.pathEffect = dashed(density)
    }

    /** The line with fewer points when it has very many (a pixel at the next zoom is the tolerance, so nothing shows): less to project and to draw. */
    fun thin(points: List<Pair<Double, Double>>): List<Pair<Double, Double>> =
        if (points.size <= 400) points else Geo.simplify(points, Geo.metersPerPixel(points[points.size / 2].first, floor(zoom) + 1) * 0.7)
}

/** The route chosen, in the way that suits what is known of it, with the other routes under it and the arrowheads over it. */
internal fun routeLayers(
    env: OverlayEnv, routes: List<Route>, routeIndex: Int, travel: Travel, heights: List<Double>?, tint: Int, navOn: Boolean, navPassed: Int, onRoute: (Int) -> Unit,
): List<Overlay> {
    val out = ArrayList<Overlay>()
    val d = env.density
    val context = env.context
    // The other routes under the chosen one, each in a color of its own: a touch on the line or on its time chooses it.
    routes.forEachIndexed { i, r ->
        if (i == routeIndex) return@forEachIndexed
        out.add(env.line(env.thin(r.points), altColor(i, false, env.accent), 10f * d / 2, dash = true).apply { setOnClickListener { _, _, _ -> onRoute(i); true } })
    }
    routes.getOrNull(routeIndex)?.let { r ->
        val color = if (travel == Travel.Bike) MapsStyle.Green else env.accent
        val plain = env.thin(r.points)
        out.add(env.line(plain, env.casing, (if (env.contrast) 26f else 20f) * d / 2))
        val h = heights
        val w = r.walkFrom
        if (w > 0 && !navOn) {
            // By car to a car park (a marker there) and on foot from it, dashed.
            out.add(env.line(r.points.subList(0, w + 1), color, 12f * d / 2))
            out.add(env.line(r.points.subList(w, r.points.size), color, 12f * d / 2, dotted = true))
            r.points[w].let { out.add(env.marker(Place(context.getString(R.string.mp2_kind_parking), it.first, it.second), pin(context, "", MapsStyle.kindColor("parking"), "parking", env.contrast)) {}) }
        } else if (tint == 1 && h != null && h.size > 1 && !navOn) {
            // Only the steep stretches (more than 6%, up or down) take a color; the rest keeps the color of the way.
            out.add(env.line(plain, color, 12f * d / 2, travel == Travel.Foot, dotted = travel == Travel.Foot))
            val cut = Geo.resample(r.points, h.size)
            Journey.tilt(h, r.meters).forEachIndexed { k, c -> if (c != 0) out.add(env.line(listOf(cut[k], cut[k + 1]), TILT_COLORS[c + 1], 12f * d / 2)) }
        } else if (tint == 2 && !navOn) {
            // By kind of road, as far as the server says it: motorway, toll road, ferry (dashed).
            out.add(env.line(plain, color, 12f * d / 2, travel == Travel.Foot, dotted = travel == Travel.Foot))
            Journey.spans(r).forEach { sp -> Journey.roadKind(sp.flags).let { k -> if (k != 0) out.add(env.line(r.points.subList(sp.from, sp.to + 1), ROAD_COLORS[k], 12f * d / 2, dash = k == 3)) } }
        } else if (h != null && h.size > 1 && travel != Travel.Car && !navOn) {
            // With the heights known the line is green, yellow or red by the slope.
            val cut = Geo.resample(r.points, h.size)
            Trip.slopeClasses(h, r.meters).forEachIndexed { k, c -> out.add(env.line(listOf(cut[k], cut[k + 1]), SLOPE_COLORS[c], 12f * d / 2)) }
        } else if (navOn && navPassed in 1 until r.points.size) {
            // The part already driven is lighter.
            out.add(env.line(r.points.subList(0, navPassed + 1), Color.argb(110, Color.red(color), Color.green(color), Color.blue(color)), 12f * d / 2))
            out.add(env.line(r.points.subList(navPassed, r.points.size), color, 12f * d / 2, travel == Travel.Foot, dotted = travel == Travel.Foot))
        } else out.add(env.line(plain, color, 12f * d / 2, travel == Travel.Foot, dotted = travel == Travel.Foot))
        out.add(RouteArrows(r.points, d))
    }
    return out
}

/** A trip by public transport: each stretch in the color of its line (on foot dashed), a marker where the vehicle is changed, a flag at the end. */
internal fun transitLayers(env: OverlayEnv, trip: TItin?, onPlace: (Place) -> Unit): List<Overlay> {
    val t = trip ?: return emptyList()
    val out = ArrayList<Overlay>()
    t.legs.forEach { leg ->
        if (leg.onLine) {
            out.add(env.line(leg.points, env.casing, 20f * env.density / 2))
            out.add(env.line(leg.points, leg.color, 12f * env.density / 2))
        } else {
            // On foot: dots that read on a dark and on a light map: light dots with a dark ring on the dark one, dark dots with a light ring on the other (grey on grey was lost).
            val dots = 12f * env.density / 2
            val dark = env.darkTiles
            out.add(env.line(leg.points, if (dark) Color.BLACK else Color.WHITE, 18f * env.density / 2, dotted = true).apply { outlinePaint.pathEffect = dotPath(env.density, dots) })
            out.add(env.line(leg.points, if (dark) Color.WHITE else 0xFF1B1B1B.toInt(), dots, dotted = true))
        }
    }
    t.legs.filter { it.onLine }.forEach { leg ->
        out.add(env.marker(Place(leg.from.name, leg.from.lat, leg.from.lon), bubble(env.context, leg.line.ifEmpty { "·" }, leg.color)) { })
    }
    t.legs.lastOrNull()?.let { val end = Place(it.to.name, it.to.lat, it.to.lon); out.add(env.marker(end, finishFlag(env.context, env.accent)) { onPlace(end) }) }
    return out
}

/** Park and Ride: the car stretch to the station, with the marker there. */
internal fun carLegLayers(env: OverlayEnv, car: Route?, station: String): List<Overlay> {
    val c = car ?: return emptyList()
    val out = ArrayList<Overlay>()
    out.add(env.line(c.points, env.casing, 20f * env.density / 2))
    out.add(env.line(c.points, env.accent, 12f * env.density / 2))
    c.points.last().let { out.add(env.marker(Place(station, it.first, it.second), pin(env.context, "", MapsStyle.kindColor("parking"), "parking", env.contrast)) {}) }
    return out
}

/** The time of each route on its line, when there is a choice. */
internal fun timeLayers(env: OverlayEnv, routes: List<Route>, routeIndex: Int, onRoute: (Int) -> Unit): List<Overlay> {
    if (routes.size < 2) return emptyList()
    return routes.mapIndexed { i, r ->
        val mid = r.points[r.points.size / 2]
        env.marker(Place("", mid.first, mid.second), bubble(env.context, durationText(env.context, r.seconds), altColor(i, i == routeIndex, env.accent))) { onRoute(i) }
    }
}

/** The favorites; with many, those that are close at this zoom become one marker with the count. */
internal fun favoriteLayers(env: OverlayEnv, favorites: List<Place>, onPlace: (Place) -> Unit): List<Overlay> {
    fun colorOf(p: Place) = if (p.color == 0) env.accent else MAP_COLORS[p.color.coerceIn(0, MAP_COLORS.lastIndex)]
    val groups = if (favorites.size > 20) Geo.cluster(favorites, env.zoom) else favorites.map { listOf(it) }
    return groups.map { g ->
        if (g.size == 1) env.marker(g[0], pin(env.context, if (hasGlyph(g[0].kind)) "" else g[0].name.ifBlank { "·" }.take(1), colorOf(g[0]), g[0].kind, env.contrast, env.size)) { onPlace(g[0]) }
        else env.marker(g[0], pin(env.context, g.size.toString(), env.accent, contrast = env.contrast, size = env.size)) {
            env.map.controller.animateTo(GeoPoint(g.map { it.lat }.average(), g.map { it.lon }.average()), env.map.zoomLevelDouble + 2, 400L)
        }
    }
}

/** Home, Work and the car. */
internal fun spotLayers(env: OverlayEnv, home: Place?, work: Place?, parked: ParkedCar?, onPlace: (Place) -> Unit): List<Overlay> = listOfNotNull(
    home?.let { env.marker(it, pin(env.context, "", env.accent, "home", env.contrast, env.size)) { onPlace(it) } },
    work?.let { env.marker(it, pin(env.context, "", env.accent, "work", env.contrast, env.size)) { onPlace(it) } },
    parked?.let { val car = Place(env.context.getString(R.string.mp_parked), it.latitude, it.longitude); env.marker(car, pin(env.context, "", MapsStyle.kindColor("parking"), "parking", env.contrast, env.size)) { onPlace(car) } },
)

/** The way: the start a full square, the stops numbered, the arrival a chequered square. */
internal fun wayLayers(env: OverlayEnv, plan: Plan, shown: Route?, onPlace: (Place) -> Unit): List<Overlay> {
    val out = ArrayList<Overlay>()
    // Before there is a route a dashed line goes from each place to the next (MG59).
    val chain = listOfNotNull(plan.start) + plan.stops
    if (shown == null && chain.size > 1) out.add(env.line(chain.map { it.lat to it.lon }, env.accent, 6f * env.density / 2, dash = true))
    plan.start?.let { out.add(env.marker(it, startRing(env.context, env.accent)) { onPlace(it) }) }
    if (shown != null) {
        if (plan.start == null) shown.points.first().let { out.add(env.marker(Place("", it.first, it.second), startRing(env.context, env.accent)) {}) }
        shown.points.last().let { out.add(env.marker(Place("", it.first, it.second), finishFlag(env.context, env.accent)) {}) }
    }
    plan.stops.forEachIndexed { i, p -> if (shown == null || i < plan.stops.lastIndex) out.add(env.marker(p, pin(env.context, "${i + 1}", env.accent, contrast = env.contrast, size = env.size)) { onPlace(p) }) }
    return out
}

/** The results of a search: numbered squares with the name, all in one overlay. */
internal fun resultLayers(env: OverlayEnv, results: List<Place>, onPlace: (Place) -> Unit): List<Overlay> {
    if (results.isEmpty()) return emptyList()
    // Each in the color of its kind, with its number (the number of its row in the list, MG38) and its name.
    return listOf(
        PinsLayer(
            results.mapIndexed { i, p ->
                val color = MapsStyle.kindColor(p.kind)
                Pin(p, labelled(env.context, pin(env.context, "${i + 1}", color, null, env.contrast, env.size).drawable, p.name, key = "r|${i + 1}|$color|${env.contrast}|${env.size.dp}", anchorY = 1f, dark = env.darkTiles))
            },
            onPlace,
        ),
    )
}

/** The chosen place; a pin put by hand can be dragged (a long press on it lifts it, and where it is let go is the new place). */
internal fun selectedLayers(env: OverlayEnv, sel: Place?, art: MarkerArt?, onPlace: (Place) -> Unit, onMoved: (Place) -> Unit): List<Overlay> {
    if (sel == null || art == null) return emptyList()
    return listOf(
        SquarePulse(GeoPoint(sel.lat, sel.lon), MapsStyle.kindColor(sel.kind, MapsStyle.Red), env.density, env.animate),
        env.marker(sel, art) { onPlace(sel) }.apply {
            if (sel.kind == "pin") {
                isDraggable = true
                setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                    override fun onMarkerDrag(marker: Marker?) = Unit
                    override fun onMarkerDragStart(marker: Marker?) = Unit
                    override fun onMarkerDragEnd(marker: Marker?) { marker?.position?.let { onMoved(sel.moved(it.latitude, it.longitude)) } }
                })
            }
        },
    )
}

/** My recorded tracks drawn thin, in a color by their age; only those in view are drawn. */
internal fun trackLayers(env: OverlayEnv, lines: List<MyLine>): List<Overlay> =
    if (lines.isEmpty()) emptyList() else listOf(CulledLines(lines.map { BoxedLine(it.box, env.line(it.points, MapsTracks.AGE_COLORS[it.age], 8f * env.density / 2)) }))

/** A recorded track as the map keeps it: the thin line, its age class, and its box (worked out once, off the main thread). */
internal class MyLine(val points: List<Pair<Double, Double>>, val age: Int) {
    val box: DoubleArray = Geo.boxOf(points)
}

/**
 * Everything the groups of overlays can read: the states of the screen that decide what is on the map. A group is made again when the part of this it reads changes ([LayerGroup.keys]);
 * the test `MapsLayersTest` runs every group against a spy of this interface and checks that whatever a group reads is in its keys, and that a change of each key makes the group again.
 */
internal interface OverlayState {
    val hiking: Boolean
    val hikingLayer: Overlay
    val style: MapStyle
    val navOn: Boolean
    val navPassed: Int
    val accent: Int
    val contrast: Boolean
    val darkTiles: Boolean
    val zoomStep: Int
    val mine: Boolean
    val myLines: List<MyLine>
    val plan: Plan
    val routes: List<Route>
    val routeIndex: Int
    val travel: Travel
    val heights: List<Double>?
    val tint: Int
    val transit: TItin?
    val transitPlan: TPlan?
    val carLeg: Route?
    val station: Place?
    val favorites: List<Place>
    val home: Place?
    val work: Place?
    val parked: ParkedCar?
    val results: List<Place>
    val selected: Place?
    val selectedArt: MarkerArt?
    val focus: Pair<Double, Double>?
}

/** The states of [OverlayState] as they are at one moment; two equal ones make the same overlays, so the screen redraws when this one is not equal to the last. */
internal data class OverlayInputs(
    override val hiking: Boolean, override val hikingLayer: Overlay, override val style: MapStyle, override val navOn: Boolean, override val navPassed: Int, override val accent: Int,
    override val contrast: Boolean, override val darkTiles: Boolean, override val zoomStep: Int, override val mine: Boolean, override val myLines: List<MyLine>, override val plan: Plan,
    override val routes: List<Route>, override val routeIndex: Int, override val travel: Travel, override val heights: List<Double>?, override val tint: Int, override val transit: TItin?,
    override val transitPlan: TPlan?, override val carLeg: Route?, override val station: Place?, override val favorites: List<Place>, override val home: Place?, override val work: Place?,
    override val parked: ParkedCar?, override val results: List<Place>, override val selected: Place?, override val selectedArt: MarkerArt?, override val focus: Pair<Double, Double>?,
) : OverlayState

/** What the overlays do when they are touched, and the ones that never change; the screen gives them (they act on the states of the screen). */
internal class OverlayActions(
    val fixed: List<Overlay>, val tap: (GeoPoint, MapStyle) -> Boolean, val longPress: (GeoPoint) -> Unit, val pick: (Place) -> Unit, val chosen: (Int) -> Unit,
    val via: (Plan, Route, Int, GeoPoint) -> Unit, val moved: (Place) -> Unit,
)

/** A group of overlays: its [keys] (what it reads of the state) and how it is [build]t. */
internal class LayerGroup(val name: String, val keys: (OverlayState) -> List<Any?>, val build: (OverlayState, OverlayEnv, OverlayActions) -> List<Overlay>)

internal object LayerGroups {
    private fun shown(s: OverlayState) = s.routes.getOrNull(s.routeIndex)

    val all: List<LayerGroup> = listOf(
        LayerGroup("base", { listOf(it.hiking, it.hikingLayer, it.navOn, it.style) }) { s, _, act ->
            val navOn = s.navOn
            val style = s.style
            listOfNotNull(
                s.hikingLayer.takeIf { s.hiking },
                MapEventsOverlay(object : MapEventsReceiver {
                    // A touch on the map: the screen decides what it asks for (the stops there in the style of public transport, or what is there) and whether the touch goes on.
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = p != null && !navOn && act.tap(p, style)

                    override fun longPressHelper(p: GeoPoint?): Boolean { if (p == null) return false; act.longPress(p); return true }
                }),
            ) + act.fixed
        },
        // The line of a route made from a plan can be dragged to pass somewhere else: a long press on it, then the finger.
        LayerGroup("via", { listOf(it.navOn, it.plan, shown(it), it.accent) }) { s, env, act ->
            val plan = s.plan
            val route = shown(s)
            if (!s.navOn && plan.stops.isNotEmpty() && route != null) listOf(ViaDrag(route.points, env.density, s.accent) { grab, to -> act.via(plan, route, grab, to) }) else emptyList()
        },
        LayerGroup("tracks", { listOf(it.mine, it.myLines) }) { s, env, _ -> if (s.mine) trackLayers(env, s.myLines) else emptyList() },
        LayerGroup("route", { listOf(it.routes, it.routeIndex, it.travel, it.heights, it.tint, it.navOn, it.navPassed, it.accent, it.contrast, it.darkTiles, it.zoomStep) }) { s, env, act ->
            routeLayers(env, s.routes, s.routeIndex, s.travel, s.heights, s.tint, s.navOn, s.navPassed, act.chosen)
        },
        LayerGroup("transit", { listOf(it.transit, it.accent, it.contrast, it.darkTiles) }) { s, env, act -> transitLayers(env, s.transit, act.pick) },
        LayerGroup("carleg", { listOf(it.carLeg, it.station, it.transitPlan, it.routes.isEmpty(), it.accent, it.contrast, it.darkTiles) }) { s, env, _ ->
            carLegLayers(env, s.carLeg?.takeIf { s.transitPlan != null && s.routes.isEmpty() }, s.station?.name.orEmpty())
        },
        LayerGroup("times", { listOf(it.routes, it.routeIndex, it.accent) }) { s, env, act -> timeLayers(env, s.routes, s.routeIndex, act.chosen) },
        LayerGroup("favorites", { listOf(it.favorites, it.zoomStep, it.accent, it.contrast) }) { s, env, act -> favoriteLayers(env, s.favorites, act.pick) },
        LayerGroup("spots", { listOf(it.home, it.work, it.parked, it.zoomStep, it.accent, it.contrast) }) { s, env, act -> spotLayers(env, s.home, s.work, s.parked, act.pick) },
        LayerGroup("way", { listOf(it.plan, shown(it), it.zoomStep, it.accent, it.contrast) }) { s, env, act -> wayLayers(env, s.plan, shown(s), act.pick) },
        LayerGroup("results", { listOf(it.results, it.zoomStep, it.contrast, it.darkTiles) }) { s, env, act -> resultLayers(env, s.results, act.pick) },
        LayerGroup("selected", { listOf(it.selected, it.selectedArt) }) { s, env, act -> selectedLayers(env, s.selected, s.selectedArt, act.pick, act.moved) },
        // The place the preview or the finger on the profile looks at.
        LayerGroup("focus", { listOf(it.focus, it.accent) }) { s, env, _ -> s.focus?.let { f -> listOf(env.marker(Place("", f.first, f.second), dot(env.context, env.accent, 20)) {}) } ?: emptyList() },
    )

    /** The overlays of all the groups in order: each group is made again only when its keys are not those of the last time. */
    fun assemble(cache: LayerCache<Overlay>, s: OverlayState, env: OverlayEnv, act: OverlayActions): List<Overlay> = all.flatMap { g -> cache.get(g.name, g.keys(s)) { g.build(s, env, act) } }
}
