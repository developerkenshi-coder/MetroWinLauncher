package com.metrowin.launcher

import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.ParkedCar
import com.metrowin.launcher.maps.LayerCache
import com.metrowin.launcher.maps.LayerGroups
import com.metrowin.launcher.maps.MapStyle
import com.metrowin.launcher.maps.dot
import com.metrowin.launcher.maps.MarkerArt
import com.metrowin.launcher.maps.MyLine
import com.metrowin.launcher.maps.OverlayActions
import com.metrowin.launcher.maps.OverlayEnv
import com.metrowin.launcher.maps.OverlayInputs
import com.metrowin.launcher.maps.OverlayState
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.Plan
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.TItin
import com.metrowin.launcher.maps.TLeg
import com.metrowin.launcher.maps.TPlan
import com.metrowin.launcher.maps.TStop
import com.metrowin.launcher.maps.Travel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/**
 * The groups of overlays are kept between redraws and made again only when their keys change (MT5). The risk is a state that a group reads and its keys do not name: the group would stay
 * as it was when that state changes. Here every group is made against a spy of the state: what the builder reads must be in the keys, and a change of each key makes the group again, and a change
 * of anything else does not (so the cache really spares work).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsLayersTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val map = MapView(context)

    private fun stop(name: String) = TStop(name, "id$name", 45.46, 9.19, 1_000L, 1_000L)
    private fun leg(mode: String, line: String) = TLeg(
        mode, stop("a"), stop("b"), 1_000L, 2_000L, 1_000L, false, line, "", "", Color.RED, listOf(45.46 to 9.19, 45.47 to 9.2), emptyList(), false,
    )
    private fun route(n: Int) = Route(listOf(45.46 to 9.19, 45.46 + n * 0.01 to 9.2, 45.5 to 9.3), 1000.0 * n, 60.0 * n)
    private fun places(n: Int, kind: String = "") = (1..n).map { Place("P$it", 45.0 + it * 0.001, 9.0 + it * 0.001, kind = kind) }
    private fun art() = MarkerArt(dot(context, Color.RED, 30))

    private val noop = object : Overlay() {}

    private fun base(navOn: Boolean) = OverlayInputs(
        hiking = true, hikingLayer = noop, style = MapStyle.Standard, navOn = navOn, navPassed = 1, accent = Color.BLUE, contrast = false, darkTiles = false, zoomStep = 14, mine = true,
        myLines = listOf(MyLine(listOf(45.0 to 9.0, 45.1 to 9.1), 0)), plan = Plan(Place("S", 45.0, 9.0), places(2)), routes = listOf(route(1), route(2)), routeIndex = 0, travel = Travel.Foot,
        heights = listOf(100.0, 110.0, 105.0), tint = 0, transit = TItin(1_000L, 2_000L, 60, 0, listOf(leg("BUS", "85"))), transitPlan = TPlan(emptyList(), "", ""), carLeg = route(3),
        station = Place("Station", 45.0, 9.0), favorites = places(25), home = Place("Home", 45.0, 9.0), work = Place("Work", 45.1, 9.1), parked = ParkedCar(45.0, 9.0, null, 1L),
        results = places(3, "pharmacy"), selected = Place("Sel", 45.2, 9.2), selectedArt = art(), focus = 45.3 to 9.3,
    )

    /** For each state, a copy with that one state changed to something else. */
    private val changes: Map<String, (OverlayInputs) -> OverlayInputs> = mapOf(
        "getHiking" to { b -> b.copy(hiking = !b.hiking) },
        "getHikingLayer" to { b -> b.copy(hikingLayer = object : Overlay() {}) },
        "getStyle" to { b -> b.copy(style = MapStyle.Cycle) },
        "getNavOn" to { b -> b.copy(navOn = !b.navOn) },
        "getNavPassed" to { b -> b.copy(navPassed = b.navPassed + 1) },
        "getAccent" to { b -> b.copy(accent = Color.GREEN) },
        "getContrast" to { b -> b.copy(contrast = !b.contrast) },
        "getDarkTiles" to { b -> b.copy(darkTiles = !b.darkTiles) },
        "getZoomStep" to { b -> b.copy(zoomStep = b.zoomStep + 1) },
        "getMine" to { b -> b.copy(mine = !b.mine) },
        "getMyLines" to { b -> b.copy(myLines = listOf(MyLine(listOf(45.5 to 9.5, 45.6 to 9.6), 1))) },
        "getPlan" to { b -> b.copy(plan = Plan(Place("S2", 45.0, 9.0), places(3))) },
        "getRoutes" to { b -> b.copy(routes = listOf(route(5), route(6))) },
        "getRouteIndex" to { b -> b.copy(routeIndex = 1) },
        "getTravel" to { b -> b.copy(travel = Travel.Car) },
        "getHeights" to { b -> b.copy(heights = listOf(1.0, 2.0)) },
        "getTint" to { b -> b.copy(tint = 1) },
        "getTransit" to { b -> b.copy(transit = TItin(1_000L, 2_000L, 60, 0, listOf(leg("TRAM", "3")))) },
        "getTransitPlan" to { b -> b.copy(transitPlan = null) },
        "getCarLeg" to { b -> b.copy(carLeg = route(7)) },
        "getStation" to { b -> b.copy(station = Place("Other", 45.0, 9.0)) },
        "getFavorites" to { b -> b.copy(favorites = places(26)) },
        "getHome" to { b -> b.copy(home = null) },
        "getWork" to { b -> b.copy(work = Place("Work2", 45.1, 9.1)) },
        "getParked" to { b -> b.copy(parked = null) },
        "getResults" to { b -> b.copy(results = places(4, "fuel")) },
        "getSelected" to { b -> b.copy(selected = Place("Sel2", 45.2, 9.2)) },
        "getSelectedArt" to { b -> b.copy(selectedArt = art()) },
        "getFocus" to { b -> b.copy(focus = 45.4 to 9.4) },
    )

    /** A state may also be changed in a second way: a group keyed by a part of it (is the list empty) is made again only by that way. */
    private val change: Map<String, List<(OverlayInputs) -> OverlayInputs>> = changes.mapValues { (name, f) ->
        if (name == "getRoutes") listOf(f, { b: OverlayInputs -> b.copy(routes = emptyList()) }) else listOf(f)
    }

    /** What the code did with [state]: the names of the states it read. */
    private fun <T> reading(state: OverlayState, body: (OverlayState) -> T): Pair<T, Set<String>> {
        val seen = LinkedHashSet<String>()
        val spy = Proxy.newProxyInstance(OverlayState::class.java.classLoader, arrayOf(OverlayState::class.java)) { _, m, args ->
            seen += m.name
            m.invoke(state, *(args ?: emptyArray()))
        } as OverlayState
        return body(spy) to seen
    }

    private val actions = OverlayActions(emptyList(), { _, _ -> false }, {}, {}, {}, { _, _, _, _ -> }, {})

    @Test fun everyStateOfTheInterfaceHasAChange() {
        assertEquals("a new state needs its change in this test", OverlayState::class.java.methods.map { it.name }.toSet(), change.keys)
    }

    private fun check(base: OverlayInputs) {
        LayerGroups.all.forEach { g ->
            val (_, keyReads) = reading(base) { g.keys(it) }
            val (_, buildReads) = reading(base) { s -> g.build(s, OverlayEnv(map, context, 2f, s, 15.0), actions) }
            assertTrue("group ${g.name} reads $buildReads but is keyed only by $keyReads", keyReads.containsAll(buildReads))
            change.forEach { (name, makes) ->
                val again = makes.any { make ->
                    val cache = LayerCache<Overlay>()
                    cache.get(g.name, g.keys(base)) { emptyList() }
                    cache.get(g.name, g.keys(make(base))) { emptyList() }
                    cache.built == 2
                }
                assertEquals("group ${g.name}: a change of $name ${if (name in keyReads) "must" else "must not"} make it again", name in keyReads, again)
            }
        }
    }

    @Test fun noGroupReadsAStateItsKeysDoNotName() {
        check(base(navOn = false))
        check(base(navOn = true))
    }

    @Test fun theGroupsAreAssembledAndKeptWhenNothingChanged() {
        val cache = LayerCache<Overlay>()
        val s = base(navOn = false)
        val env = OverlayEnv(map, context, 2f, s, 15.0)
        val first = LayerGroups.assemble(cache, s, env, actions)
        assertTrue(first.isNotEmpty())
        val built = cache.built
        assertEquals(first, LayerGroups.assemble(cache, s.copy(), env, actions))
        assertEquals("nothing changed: nothing built", built, cache.built)
        // A step of the drive (the part passed) makes the line of the route and nothing else.
        LayerGroups.assemble(cache, s.copy(navPassed = 2, navOn = true), env, actions)
        assertTrue(cache.built - built <= 4)
    }

    @Test fun oneGroupForEachNameAndTheNamesDoNotRepeat() {
        assertEquals(LayerGroups.all.size, LayerGroups.all.map { it.name }.toSet().size)
    }
}
