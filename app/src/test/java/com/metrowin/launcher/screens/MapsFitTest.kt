package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.maps.Arrival
import com.metrowin.launcher.maps.GoRouteButton
import com.metrowin.launcher.maps.GuideDialog
import com.metrowin.launcher.maps.GuideNote
import com.metrowin.launcher.maps.GuideStrip
import com.metrowin.launcher.maps.LegendDialog
import com.metrowin.launcher.maps.MapPivot
import com.metrowin.launcher.maps.MapsPage
import com.metrowin.launcher.maps.NavSpeed
import com.metrowin.launcher.maps.TimeWheelDialog
import androidx.compose.ui.test.performTextInput
import com.metrowin.launcher.maps.Extra
import com.metrowin.launcher.maps.FavoritesDialog
import com.metrowin.launcher.maps.Here
import com.metrowin.launcher.maps.HereContent
import com.metrowin.launcher.maps.LayersDialog
import com.metrowin.launcher.maps.LiveBadge
import com.metrowin.launcher.maps.LiveState
import com.metrowin.launcher.maps.MapStyle
import com.metrowin.launcher.maps.MapsServers
import com.metrowin.launcher.maps.TransitFilters
import com.metrowin.launcher.maps.TransitSavedRow
import com.metrowin.launcher.maps.TripLast
import com.metrowin.launcher.maps.CostDialog
import com.metrowin.launcher.maps.JourneyAskDialog
import com.metrowin.launcher.maps.JourneyGoActions
import com.metrowin.launcher.maps.JourneyGoExtras
import com.metrowin.launcher.maps.JourneyRouteActions
import com.metrowin.launcher.maps.JourneyRouteExtras
import com.metrowin.launcher.maps.JourneyState
import com.metrowin.launcher.maps.JourneyTransitExtras
import com.metrowin.launcher.maps.Nearby
import com.metrowin.launcher.maps.PnrNote
import com.metrowin.launcher.maps.SaveTripDialog
import com.metrowin.launcher.maps.SavedTrip
import com.metrowin.launcher.maps.StopHit
import com.metrowin.launcher.maps.StopsDialog
import com.metrowin.launcher.maps.TripsSection
import com.metrowin.launcher.maps.AreaButton
import com.metrowin.launcher.maps.ArrivedDialog
import com.metrowin.launcher.maps.ChipsDialog
import com.metrowin.launcher.maps.NewList
import com.metrowin.launcher.maps.CityDialog
import com.metrowin.launcher.maps.HealthDialog
import com.metrowin.launcher.maps.MapsHealth
import com.metrowin.launcher.maps.NetService
import com.metrowin.launcher.maps.NewsAgency
import com.metrowin.launcher.maps.NewsCompanies
import com.metrowin.launcher.maps.NewsDigest
import com.metrowin.launcher.maps.NewsGoTile
import com.metrowin.launcher.maps.NewsItem
import com.metrowin.launcher.maps.NewsLine
import com.metrowin.launcher.maps.NewsLines
import com.metrowin.launcher.maps.NewsPage
import com.metrowin.launcher.maps.NewsSession
import com.metrowin.launcher.maps.NewsToday
import com.metrowin.launcher.maps.SavedLists
import com.metrowin.launcher.maps.TapCard
import com.metrowin.launcher.maps.SearchDialog
import com.metrowin.launcher.maps.ExploreTop
import com.metrowin.launcher.maps.GpsBanner
import com.metrowin.launcher.maps.GpsNote
import com.metrowin.launcher.maps.NavBar
import com.metrowin.launcher.maps.NavBarActions
import com.metrowin.launcher.maps.NavBarState
import com.metrowin.launcher.maps.NavPrefsDialog
import com.metrowin.launcher.maps.NavStrip
import com.metrowin.launcher.maps.RoutesActions
import com.metrowin.launcher.maps.RoutesContent
import com.metrowin.launcher.maps.RoutesState
import com.metrowin.launcher.maps.SavedRoute
import com.metrowin.launcher.maps.GoActions
import com.metrowin.launcher.maps.GoContent
import com.metrowin.launcher.maps.GoState
import com.metrowin.launcher.maps.Plan
import com.metrowin.launcher.maps.RecentRoute
import com.metrowin.launcher.maps.RouteInfo
import com.metrowin.launcher.maps.RoutePrefsDialog
import com.metrowin.launcher.maps.RouteOptions
import com.metrowin.launcher.maps.RouteTuning
import com.metrowin.launcher.maps.PlaceActions
import com.metrowin.launcher.maps.PlaceSheetContent
import com.metrowin.launcher.maps.PlacesContent
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.ResultsSheetContent
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.RouteActions
import com.metrowin.launcher.maps.RouteSheetContent
import com.metrowin.launcher.maps.Step
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.BoardDialog
import com.metrowin.launcher.maps.Board
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NearBoard
import com.metrowin.launcher.maps.NearDialog
import com.metrowin.launcher.maps.TDeparture
import com.metrowin.launcher.maps.TItin
import com.metrowin.launcher.maps.TLeg
import com.metrowin.launcher.maps.TNear
import com.metrowin.launcher.maps.TPlan
import com.metrowin.launcher.maps.TStop
import com.metrowin.launcher.maps.TransitActions
import com.metrowin.launcher.maps.TransitAskDialog
import com.metrowin.launcher.maps.TransitSession
import com.metrowin.launcher.maps.TransitSheetContent
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every sheet and page of Mappe, drawn at four sizes of text (1, 1.3, 1.6, and 2 which the theme caps at 1.6) in the six languages: no text may be
 * cut ("…"), broken in the middle of a word, or run off the side of the screen (G42, G100).
 */
abstract class MapsFitBase(private val scale: Float, private val widthDp: Int) : ScreenshotBase() {
    private val pharmacy = Place(
        "Farmacia della Stazione", 41.9, 12.5, "Piazza dei Cinquecento 51, 00185 Roma", "pharmacy",
        phone = "+39 06 4880019", web = "farmacia.example", mail = "f@example.it", hours = "Mo-Su 00:00-24:00",
    )
    private val here = Place("", 41.91, 12.5)
    private fun pharmacyWith(phone: String = "+39 06 4880019", web: String = "farmacia.example", hours: String = "Mo-Su 00:00-24:00") =
        Place("Farmacia della Stazione", 41.9, 12.5, "Piazza dei Cinquecento 51, 00185 Roma", "pharmacy", phone = phone, web = web, mail = "f@example.it", hours = hours)

    private val now = 1_795_000_000_000L
    private fun stop(name: String, at: Long) = TStop(name, "id$name", 41.9, 12.5, at, at - 120_000)
    private val walk = TLeg("WALK", stop("Piazza Navona", now), stop("Stazione Termini Metropolitana", now + 240_000), now, now + 240_000, now, false, "", "", "", 0xFF8A8A8A.toInt(), listOf(41.9 to 12.5, 41.8 to 12.4), emptyList(), false)
    private val metro = TLeg(
        "SUBWAY", stop("Stazione Termini Metropolitana", now + 300_000), stop("Colosseo Fori Imperiali", now + 600_000), now + 300_000, now + 600_000, now + 180_000, true, "MEB", "Laurentina (MB)", "Atac",
        0xFF0570B5.toInt(), listOf(41.9 to 12.5, 41.8 to 12.4), listOf(stop("Cavour", now + 450_000)), false,
    )
    private val bus = TLeg("BUS", stop("Colosseo", now + 700_000), stop("Piazza Venezia", now + 1_100_000), now + 700_000, now + 1_100_000, now + 700_000, false, "85", "Giardini di Villa Sciarra", "Atac", 0xFF0050EF.toInt(), listOf(41.9 to 12.5, 41.8 to 12.4), emptyList(), false)
    private val trip = TItin(now, now + 1_300_000, 1300, 1, listOf(walk, metro, bus, walk))
    private fun tr(selected: Boolean = false, shown: Boolean = false, detail: Boolean = false) = TransitSession(MapsStore(context)).apply {
        select(selected)
        if (shown) { plan = TPlan(listOf(trip, trip), "LATER|1", "EARLIER|1"); from = Place("Piazza Navona", 41.9, 12.5); to = Place("Stazione Termini", 41.8, 12.4); this.detail = detail }
    }

    private fun check(name: String, act: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
        show(size = DpSize(widthDp.dp, 900.dp), textScale = scale, reduceMotion = true) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = content) }
        advance(1_000)
        act()
        advance(1_000)
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val bad = mutableListOf<String>()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            if (node.config.contains(SemanticsProperties.EditableText)) return@forEach
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" | ") { it.text }.orEmpty()
            if (text.isBlank()) return@forEach
            val layouts = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull()
            val why = buildList {
                if (layout != null && isCut(layout)) add("cut")
                if (layout != null && brokenWord(layout)) add("word broken")
                if (node.boundsInRoot.left < -1f || node.boundsInRoot.right > width + 1f) add("off the screen")
            }
            if (why.isNotEmpty()) bad += "  [${why.joinToString()}] \"$text\""
        }
        if (bad.isNotEmpty()) fail("${javaClass.simpleName}: $name\n" + bad.joinToString("\n"))
    }

    private val actions = PlaceActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Test fun placeSheet() = check("place") {
        PlaceSheetContent(pharmacy, null, false, false, false, false, here, false, Travel.Car, {}, actions, {}, {}, {})
    }

    @Test fun savedPlaceSheet() = check("saved place") {
        PlaceSheetContent(pharmacy.with(category = "Trip"), null, true, false, true, false, here, true, Travel.Foot, {}, actions, {}, {}, {})
    }

    @Test fun savedPlaceSheetWithListsPhotoAndVoice() = check("saved place, lists, media") {
        PlaceSheetContent(pharmacy.with(category = "Da provare"), null, true, false, false, false, here, false, Travel.Foot, {}, actions, {}, {}, {}, lists = listOf("Da provare", "Vacanza", "Colazioni a Roma"), voiceNotes = true)
    }

    @Test fun placeSheetAroundHere() = check("around here", act = { compose.onNodeWithTag("maps:around").performClick() }) {
        PlaceSheetContent(pharmacy, null, false, false, false, false, here, false, Travel.Car, {}, actions, {}, {}, {})
    }

    @Test fun tapCard() = check("tap card") { TapCard(pharmacy, {}, {}) }

    @Test fun tapCardWithLongName() = check("tap card, long") { TapCard(pharmacy.with(name = "Farmacia Comunale della Stazione Centrale di Milano"), {}, {}) }

    @Test fun areaButton() = check("area") { AreaButton({}) }

    @Test fun chipsEditor() = check("chips") { ChipsDialog(listOf("home", "work", "fuel", "charge", "supermarket"), {}, {}) }

    @Test fun searchWithAllTheCategories() = check("search categories") {
        SearchDialog(MapsStore(context), emptyList(), null, null, here, doubleArrayOf(12.0, 41.0, 13.0, 42.0), false, "", false, {}, {}, {}, { _, _ -> }, {})
    }

    @Test fun newListBox() = check("new list", act = { compose.onNodeWithTag("maps:list:new").performClick() }) { NewList({}) }

    @Test fun resultsSheet() = check("results") {
        ResultsSheetContent(listOf(pharmacy, Place("Q8", 41.8, 12.4, "Via Roma 1, Roma", "fuel"), Place("Bar", 41.8, 12.6, "", "food")), here.lat to here.lon, false, 1, {}, {}, {})
    }

    @Test fun routeSheet() = check("route") {
        val route = Route(listOf(41.9 to 12.5, 41.8 to 12.4), 5200.0, 840.0, listOf(Step("depart", "", "Via Roma", 120.0, 41.9, 12.5), Step("arrive", "", "", 0.0, 41.8, 12.4)))
        RouteSheetContent(listOf(route, route), 0, "18:40", null, false, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}))
    }

    @Test fun routeSheetWithEverything() = check("route in full") {
        val steps = listOf(
            Step("depart", "", "Via Aurelia", 40.0, 41.9, 12.5, ref = "SS1", flags = Step.MOTORWAY or Step.TOLL), Step("turn", "right", "Via Appia Antica", 300.0, 41.9, 12.5),
            Step("roundabout", "", "Raccordo Anulare", 900.0, 41.9, 12.5, 2, flags = Step.FERRY), Step("arrive", "", "", 0.0, 41.8, 12.4),
        )
        val route = Route(listOf(41.9 to 12.5, 41.8 to 12.4), 5200.0, 840.0, steps, listOf(3.0, 61.0, 2.0))
        val alt = Route(listOf(41.9 to 12.5, 41.8 to 12.4), 6100.0, 780.0, steps.take(2))
        RouteSheetContent(
            listOf(route, alt, alt), 0, "18:40", listOf(10.0, 30.0, 25.0, 60.0, 61.0), true, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}),
            RouteInfo(Travel.Foot, RouteTuning(), mapOf(1 to (80.0 to 70.0)), 1, false, true),
        )
    }

    @Test fun routeSheetByCarWithFuel() = check("route by car") {
        val route = Route(listOf(41.9 to 12.5, 41.8 to 12.4), 52000.0, 3400.0, listOf(Step("depart", "", "Via Roma", 120.0, 41.9, 12.5), Step("arrive", "", "", 0.0, 41.8, 12.4)))
        RouteSheetContent(listOf(route), 0, "18:40", null, false, true, {}, RouteActions({}, {}, {}, {}, {}, {}, {}), RouteInfo(Travel.Car, RouteTuning(marginPct = 20, litersPer100 = 6.5, price = 1.85), animating = true))
    }

    @Test fun goPage() = check("go") {
        val stops = listOf(Place("Via dei Fori Imperiali 1", 41.9, 12.5), pharmacy, Place("Stazione Termini", 41.8, 12.4))
        GoContent(
            GoState(
                Plan(Place("Piazza Navona", 41.89, 12.47), stops), Travel.Foot, RouteOptions(RouteOptions.FERRY or RouteOptions.STEP_FREE), RouteTuning(), true, here, Place("Casa", 41.7, 12.3), null,
                listOf("Colosseo"), listOf(RecentRoute(Travel.Foot, null, stops), RecentRoute(Travel.Car, Place("Casa", 1.0, 1.0), stops.take(1))),
                mapOf(Travel.Car to "1 h 20 min", Travel.Bike to "42 min", Travel.Foot to "2 h 5 min"), false, tr(),
            ),
            GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    @Test fun goPageEmptyByCar() = check("go empty") {
        GoContent(
            GoState(Plan(), Travel.Car, RouteOptions(), RouteTuning(), false, null, null, null, emptyList(), emptyList(), emptyMap(), true, tr()),
            GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    @Test fun goPageByPublicTransport() = check("go transit") {
        val stops = listOf(Place("Stazione Termini", 41.8, 12.4))
        GoContent(
            GoState(Plan(Place("Piazza Navona", 41.89, 12.47), stops), Travel.Foot, RouteOptions(), RouteTuning(), true, here, null, null, emptyList(), emptyList(), emptyMap(), false, tr(selected = true)),
            GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    private val transitActions = TransitActions({}, {}, {}, {}, {}, {}, {})

    @Test fun transitTrips() = check("transit trips") { TransitSheetContent(tr(shown = true), transitActions) }

    @Test fun transitDetail() = check("transit detail") { TransitSheetContent(tr(shown = true, detail = true), transitActions) }

    @Test fun transitGuideBoard() = check("guide board") { GuideStrip(GuideNote(GuideNote.Kind.Board, "Stazione Termini Metropolitana", 120.0, "MEB", "Laurentina (MB)", now), false, {}) }

    @Test fun transitGuideRide() = check("guide ride") { GuideStrip(GuideNote(GuideNote.Kind.Ride, "Piazza della Repubblica Teatro dell'Opera", 1800.0, "MEB", "Laurentina (MB)", now, 4), false, {}) }

    @Test fun transitGuideWalkAndArrived() = check("guide walk") {
        GuideStrip(GuideNote(GuideNote.Kind.Walk, "Stazione Termini Metropolitana", 340.0), true, {})
        GuideStrip(GuideNote(GuideNote.Kind.Arrived), false, {})
    }

    @Test fun theDetailOffersToStartTheTrip() {
        var started = 0
        show(size = DpSize(widthDp.dp, 900.dp), textScale = scale, reduceMotion = true) {
            Column(Modifier.fillMaxWidth()) { TransitSheetContent(tr(shown = true, detail = true), TransitActions({}, {}, {}, {}, {}, {}, {}, onStart = { started++ })) }
        }
        advance(1_000)
        compose.onNodeWithTag("maps:transit:start").performClick()
        if (started != 1) fail("the start button did not start the trip")
    }

    @Test fun transitDepartures() = check("transit departures") {
        BoardDialog(Board(stop("Stazione Termini Metropolitana", now), listOf(TDeparture("MEB", "Laurentina (MB)", "SUBWAY", 0xFF0570B5.toInt(), now, now - 180_000, true, false), TDeparture("910", "Piazza Mancini", "BUS", 0xFF0050EF.toInt(), now + 60_000, now + 60_000, false, true)), false), {})
    }

    @Test fun transitNear() = check("transit near") {
        NearDialog(NearBoard(listOf(TNear(stop("Termini", now), 120.0, listOf("16" to 0xFF0050EF.toInt(), "75" to 0xFFE51400.toInt(), "MEB" to 0xFF0570B5.toInt())), TNear(stop("Indipendenza", now), 340.0, listOf("310" to 0xFF0050EF.toInt()))), false), false, {}, {})
    }

    // The second round of public transport (the stop here, favorites, runs gone, last vehicle, tickets, wheelchair, moving vehicles).
    private val runA = TDeparture("14", "Cenisio M5", "TRAM", 0xFFE51400.toInt(), now + 120_000, now + 60_000, true, false, "ATM", "http://www.atm.it/", "https://atm.example/14.pdf", -1)
    private val runB = TDeparture("MEB", "Laurentina (MB)", "SUBWAY", 0xFF0570B5.toInt(), now + 300_000, now + 300_000, false, false, "Atac", "http://www.atac.roma.it/", "", 0)
    private val farStop = TNear(stop("Stazione Termini Metropolitana", now), 320.0, listOf("14" to 0xFFE51400.toInt()))

    @Test fun hereSheetFound() = check("stop here") { HereContent(TransitSession(MapsStore(context)).more.apply { here = Here(farStop, listOf(runA, runB, runA, runB), 1) }, false, {}, {}) }

    @Test fun hereSheetAsk() = check("stop here ask") { HereContent(TransitSession(MapsStore(context)).more, false, {}, {}) }

    @Test fun hereSheetNone() = check("stop here none") { HereContent(TransitSession(MapsStore(context)).more.apply { here = Here(null, null, 2) }, true, {}, {}) }

    @Test fun boardWithTools() = check("board tools") {
        val session = TransitSession(MapsStore(context))
        session.more.past = Extra(listOf(TDeparture("14", "Cenisio M5", "TRAM", 0xFFE51400.toInt(), 1L, 0L, true, false), TDeparture("MEB", "Laurentina", "SUBWAY", 0xFF0570B5.toInt(), 1L, 1L, false, false)), false)
        session.more.last = Extra(listOf(runA, runB), false)
        session.more.toggleStop(stop("Stazione Termini Metropolitana", now))
        BoardDialog(Board(stop("Stazione Termini Metropolitana", now), listOf(runA, runB), false), {}, session, MapsServers())
    }

    @Test fun boardWithToolsLoading() = check("board tools loading") {
        val session = TransitSession(MapsStore(context))
        session.more.past = Extra(null, false)
        session.more.last = Extra(emptyList(), false)
        BoardDialog(Board(stop("Termini", now), listOf(runA), false), {}, session, MapsServers())
    }

    @Test fun favoritesPage() = check("favorites") {
        val session = TransitSession(MapsStore(context))
        session.more.toggleStop(stop("Stazione Termini Metropolitana", now))
        session.more.toggleLine(stop("Duomo M1 M3", now), "14")
        session.more.favRows = mapOf("idStazione Termini Metropolitana" to listOf(runA, runB), "idDuomo M1 M3" to null)
        FavoritesDialog(session, MapsServers(), {}, {})
    }

    @Test fun favoritesEmpty() = check("favorites empty") { FavoritesDialog(TransitSession(MapsStore(context)), MapsServers(), {}, {}) }

    @Test fun savedTransitRow() = check("saved transit row") { TransitSavedRow(3) {} }

    @Test fun tripDetailExtras() = check("transit detail extras") {
        val session = tr(shown = true, detail = true)
        session.filter(TransitFilters(access = 1))
        session.more.tripLast = TripLast(trip, 1)
        session.more.accessNote = 1
        TransitSheetContent(session, transitActions)
    }

    @Test fun tripDetailNoneAccessible() = check("transit detail none accessible") {
        val session = tr(shown = true, detail = true)
        session.filter(TransitFilters(access = 1))
        session.more.tripLast = TripLast(null, 2)
        session.more.accessNote = -1
        TransitSheetContent(session, transitActions)
    }

    @Test fun transitGoWheelchair() = check("transit go wheelchair") {
        val session = tr(selected = true)
        session.filter(TransitFilters(access = 1))
        GoContent(
            GoState(Plan(Place("Piazza Navona", 41.89, 12.47), emptyList()), Travel.Foot, RouteOptions(), RouteTuning(), true, here, null, null, emptyList(), emptyList(), emptyMap(), false, session),
            GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    @Test fun liveBadge() = check("live badge") {
        listOf(0 to 42, 0 to 0, 1 to 0, 2 to 0, 3 to 0).forEach { (status, shown) -> LiveBadge(LiveState().apply { this.status = status; this.shown = shown }, {}) }
    }

    @Test fun layersWithLive() = check("layers live") { LayersDialog(MapStyle.Standard, false, false, true, {}, {}, {}, {}) }

    @Test fun transitAsk() = check("transit ask") { TransitAskDialog({}, {}) }

    @Test fun routePrefs() = check("route prefs") {
        RoutePrefsDialog(RouteTuning(80, 5, 18, 10, 6.5, 1.85), {}, {})
    }

    @Test fun savedPage() = check("saved") {
        PlacesContent(listOf(pharmacy.with(category = "Trip"), Place("Casa mia", 1.0, 1.0), Place("Ufficio", 2.0, 2.0), Place("Bar", 3.0, 3.0)), Place("Casa", 5.0, 5.0), null, null, here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> })
    }

    @Test fun savedPageWithListsDoublesAndSeenLately() = check("saved, lists") {
        val a = pharmacy.with(category = "Da provare")
        PlacesContent(
            listOf(a, Place("Hotel Roma", 3.0, 3.0, category = "Vacanza"), Place("Hotel Roma", 3.0001, 3.0, category = "Vacanza"), Place("Bar", 4.0, 4.0)),
            Place("Casa", 5.0, 5.0), null, null, here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> },
            SavedLists(icons = mapOf("Vacanza" to "hotel", "Da provare" to "food", "Vuota" to "·"), viewed = listOf(Place("Colosseo", 41.89, 12.49, kind = "tourism"), Place("Pam", 41.9, 12.5, kind = "supermarket"))),
        )
    }

    @Test fun emptySavedPage() = check("empty saved") {
        PlacesContent(emptyList(), null, null, null, null, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> })
    }

    // --- the second round of the graphic work (G2 session, MG46 to MG100)

    private fun goState(selected: Boolean = false) = GoState(
        Plan(Place("Piazza Navona", 41.89, 12.47), listOf(Place("Via dei Fori Imperiali 1", 41.9, 12.5), Place("Stazione Termini", 41.8, 12.4))), Travel.Foot, RouteOptions(), RouteTuning(), true, here,
        Place("Casa", 41.7, 12.3), Place("Ufficio", 41.95, 12.55), listOf("Colosseo"), emptyList(), mapOf(Travel.Car to "1 h 20 min", Travel.Bike to "42 min", Travel.Foot to "2 h 5 min"), false, tr(selected = selected),
    )
    private val goActions = GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Test fun theTwoPagesAsAPivotWithTheRouteButtonAtTheFoot() = check("pivot") {
        MapPivot(MapsPage.Go, {}, { GoRouteButton(goState(), goActions) }, go = { GoContent(goState(), goActions) }, saved = {})
    }

    @Test fun theRouteButtonByPublicTransport() = check("route button, transit") { GoRouteButton(goState(selected = true), goActions) }

    @Test fun theOptionsOfTheRouteOpenWithAHeightAnimation() = check("go, options", act = { compose.onNodeWithTag("maps:go:options").performClick() }) { GoContent(goState(), goActions) }

    @Test fun savedWithHomeWorkTilesListTilesAndLetters() = check("saved, tiles and letters") {
        val names = listOf("Alba", "Bar", "Cafe", "Dolce", "Edicola", "Farmacia", "Giardino", "Hotel", "Isola", "Lago", "Museo", "Negozio", "Osteria")
        PlacesContent(
            names.map { Place(it, 1.0 + names.indexOf(it), 1.0) } + listOf(pharmacy.with(category = "Da provare"), Place("Hotel Roma", 3.0, 3.0, category = "Vacanza")),
            Place("Via dei Fori Imperiali 1", 41.7, 12.3), Place("Ufficio", 41.95, 12.55), Place("Auto", 41.9, 12.5), here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> },
            SavedLists(icons = mapOf("Vacanza" to "hotel", "Da provare" to "food"), viewed = listOf(Place("Colosseo", 41.89, 12.49, kind = "tourism")), travel = Travel.Car),
        )
    }

    @Test fun aListOpenedFromItsTile() = check("saved, a list open", act = { compose.onAllNodesWithTag("maps:saved:tile")[0].performClick() }) {
        PlacesContent(
            listOf(pharmacy.with(category = "Da provare"), Place("Hotel Roma", 3.0, 3.0, category = "Vacanza")), null, null, null, here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> },
            SavedLists(icons = mapOf("Vacanza" to "hotel", "Da provare" to "food")),
        )
    }

    @Test fun theDriveStripWhileTheRouteIsMadeAgainAtNight() = check("drive strip, reroute, night") {
        val turn = Step("turn", "left", "Via Roma", 300.0, 41.9, 12.5, lanes = "+left|straight")
        NavStrip(turn, null, 400.0, false, "Recalculating…", {}, rerouting = true, night = true)
    }

    @Test fun theSpeedSquareAndTheLimitSign() = check("speed") {
        NavSpeed(87, 90, false, false)
        NavSpeed(135, 130, true, true)
        NavSpeed(0, 0, false, false)
    }

    @Test fun theWheelsForTheTimeOfTheTrip() = check("time wheel") { TimeWheelDialog("Partenza alle…", { _, _ -> }, {}) }

    @Test fun liveAndTimetableMarks() = check("live marks") {
        com.metrowin.launcher.maps.LiveMark(true)
        com.metrowin.launcher.maps.LiveMark(false)
    }

    @Test fun theTripOpenedWithItsLineOfStops() = check("transit detail, stops line") { TransitSheetContent(tr(shown = true, detail = true), transitActions) }

    @Test fun theNewsInAGridWhenTheWordsAreShort() = check("news grid") {
        val short = listOf(
            NewsItem(NewsItem.ALERT, "g1", "Sciopero venerdì", "", "", listOf("MA"), 0xFFE51400.toInt(), "Atac", "", now, 0, 0, "", "", 40),
            NewsItem(NewsItem.ALERT, "g2", "Lavori in via Roma", "", "", listOf("3"), 0xFF0050EF.toInt(), "Atac", "", now, 0, 0, "", "", 30),
            NewsItem(NewsItem.ALERT, "g3", "Guasto alla linea", "", "", listOf("8"), 0xFF60A917.toInt(), "Atac", "", now, 0, 0, "", "", 20),
        )
        NewsToday(newsOf(NewsDigest(short, noticeLines, noticeAgencies, now, 110, false))) {}
    }

    @Test fun theGuideCards() = check("guide", act = { compose.onNodeWithTag("maps:guide:next").performClick() }) { GuideDialog({}) }

    @Test fun theLegendWithTheRealSigns() = check("legend") { LegendDialog({}) }

    @Test fun searchingTheOptions() = check("options, search", act = { compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("a") }) {
        com.metrowin.launcher.maps.OptionsDialog(MapsStore(context), {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun navStrip() = check("drive strip") {
        NavStrip(
            Step("turn", "slight right", "Via Appia Antica", 300.0, 41.9, 12.5, ref = "SS1", lanes = "-left|+straight|+straight,slight right"),
            Step("roundabout", "", "Raccordo Anulare", 900.0, 41.9, 12.5, 2), 1250.0, false, "Recalculating…", {},
        )
    }

    @Test fun navBar() = check("drive bar") {
        NavBar(NavBarState("18:40", "1 h 20 min", "132.4 km", paused = true, recording = true, level = 1, canSkip = true, simulating = true, simSpeed = "120 km/h"), NavBarActions({}, {}, {}, {}, {}, {}, {}, {}, {}))
    }

    @Test fun navBarWithTheClosedRoadButton() = check("drive bar, a real drive") {
        NavBar(NavBarState("18:40", "1 h 20 min", "132.4 km", paused = false, recording = false, level = 0, canSkip = true, simulating = false, simSpeed = ""), NavBarActions({}, {}, {}, {}, {}, {}, {}, {}, {}))
    }

    @Test fun navStripWithTheLongestPositionLine() = check("drive strip, position") {
        val turn = Step("turn", "left", "Via Roma", 300.0, 41.9, 12.5)
        for (note in listOf(GpsNote.Estimated, GpsNote.Off, GpsNote.Weak)) NavStrip(turn, null, 400.0, false, androidx.compose.ui.res.stringResource(note.text), {})
    }

    @Test fun positionLines() = check("position lines") {
        for (note in GpsNote.entries.filter { it != GpsNote.None }) GpsBanner(note, onApprox = {})
    }

    @Test fun navPrefs() = check("drive prefs") { NavPrefsDialog(90, 1, false, {}, {}, {}) }

    @Test fun arrived() = check("arrived") { ArrivedDialog("Farmacia della Stazione", true, true, {}, {}, {}) }

    @Test fun routesPage() = check("routes and tracks") {
        val route = Route(listOf(41.9 to 12.5, 41.8 to 12.4, 41.85 to 12.3), 5200.0, 840.0)
        RoutesContent(
            RoutesState(
                listOf(SavedRoute("Casa → Lavoro", Travel.Car, route, 1_700_000_000_000L)), listOf(java.io.File("20261101-123456.gpx")), emptyMap(), emptyMap(), mapOf("r:1700000000000" to "Lavoro"), "",
                recording = false, paused = false, meters = 0.0, miles = false, removed = true,
            ),
            RoutesActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    private fun jr() = JourneyState(MapsStore(context), context)

    @Test fun goPageExtras() = check("go extras", act = { compose.onNodeWithTag("maps:go:options").performClick() }) {
        val state = jr().apply {
            arrivals = listOf(Arrival("Transit", now + 1_500_000L, 1500.0), Arrival("Car", now + 1_800_000L, 1800.0), Arrival("Bike", now + 2_700_000L, 2700.0), Arrival("Foot", now + 7_200_000L, 7200.0))
            delayMin = 15
        }
        val stops = listOf(Place("Via dei Fori Imperiali 1", 41.9, 12.5), pharmacy, Place("Stazione Termini", 41.8, 12.4))
        GoContent(
            GoState(Plan(Place("Piazza Navona", 41.89, 12.47), stops), Travel.Car, RouteOptions(), RouteTuning(), true, here, Place("Casa", 41.7, 12.3), null, emptyList(), emptyList(), emptyMap(), false, tr()),
            GoActions(
                {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onBackHome = {},
                extra = { JourneyGoExtras(state, stops.size, JourneyGoActions({}, {}, {}, {}, {})) },
            ),
        )
    }

    private val tripRoute = Route(
        listOf(41.9 to 12.5, 41.85 to 12.45, 41.8 to 12.4), 52000.0, 3400.0,
        listOf(Step("depart", "", "Via Roma", 120.0, 41.9, 12.5), Step("turn", "", "A1", 40000.0, 41.85, 12.45, flags = Step.MOTORWAY or Step.TOLL), Step("park", "", "Parcheggio", 300.0, 41.8, 12.4), Step("arrive", "", "", 0.0, 41.8, 12.4)),
        walkFrom = 2,
    )

    @Test fun routeSheetWithExtras() = check("route extras") {
        RouteSheetContent(
            listOf(tripRoute), 0, "18:40", null, false, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}), RouteInfo(Travel.Car, RouteTuning(litersPer100 = 6.5, price = 1.85)),
            extra = { JourneyRouteExtras(jr().apply { note = "Portare la crema solare e i documenti" }, tripRoute, Travel.Car, null, RouteTuning(litersPer100 = 6.5, price = 1.85), false, true, JourneyRouteActions({}, {}, {}, {})) },
        )
    }

    @Test fun routeSheetColoredByRoad() = check("route by road") {
        RouteSheetContent(
            listOf(tripRoute), 0, "18:40", null, false, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}), RouteInfo(Travel.Car),
            extra = { JourneyRouteExtras(jr().apply { tint = 2 }, tripRoute, Travel.Car, null, RouteTuning(), false, false, JourneyRouteActions({}, {}, {}, {})) },
        )
    }

    @Test fun routeSheetColoredBySlope() = check("route by slope") {
        RouteSheetContent(
            listOf(tripRoute), 0, "18:40", listOf(10.0, 30.0, 25.0, 60.0), true, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}), RouteInfo(Travel.Foot),
            extra = { JourneyRouteExtras(jr().apply { tint = 1 }, tripRoute, Travel.Foot, listOf(10.0, 30.0, 25.0, 60.0), RouteTuning(), false, true, JourneyRouteActions({}, {}, {}, {})) },
        )
    }

    @Test fun routeSheetColoredBySlopeWithoutHeights() = check("route by slope, no heights") {
        RouteSheetContent(
            listOf(tripRoute), 0, "18:40", null, true, false, {}, RouteActions({}, {}, {}, {}, {}, {}, {}), RouteInfo(Travel.Foot),
            extra = { JourneyRouteExtras(jr().apply { tint = 1 }, tripRoute, Travel.Foot, null, RouteTuning(), false, false, JourneyRouteActions({}, {}, {}, {})) },
        )
    }

    @Test fun transitExtrasAndParkAndRide() = check("transit extras") {
        val state = jr().apply { setFare("Atac", "1,50") }
        TransitSheetContent(tr(shown = true), transitActions, lead = { PnrNote(tripRoute, Place("Stazione di Cesano", 41.9, 12.5), false) })
        JourneyTransitExtras(state, trip) {}
    }

    @Test fun costByCar() = check("cost car") { CostDialog(jr().apply { toll = "12,40" }, tripRoute, RouteTuning(litersPer100 = 6.5, price = 1.85), emptyList()) {} }

    @Test fun costByCarWithoutFuelNumbers() = check("cost car, no fuel") { CostDialog(jr(), tripRoute, RouteTuning(), emptyList()) {} }

    @Test fun costByPublicTransport() = check("cost transit") { CostDialog(jr().apply { setFare("Atac", "1,50") }, null, RouteTuning(), listOf("Atac", "Trenitalia", "Atac")) {} }

    @Test fun stopsOnTheWay() = check("stops") {
        val state = jr().apply {
            stopKind = Nearby.Cafe
            stops = listOf(StopHit(100_000, Place("Autogrill Salaria Ovest", 41.9, 12.5), 850.0), StopHit(200_000, null, 0.0), StopHit(300_000, Place("Bar", 41.8, 12.4), 1400.0))
        }
        StopsDialog(state, false, { _, _ -> }, {}, {})
    }

    @Test fun stopsInMiles() = check("stops, miles") { StopsDialog(jr(), true, { _, _ -> }, {}, {}) }

    @Test fun saveATrip() = check("save trip") { SaveTripDialog("Casa → Lavoro · 52 km", { _, _ -> }, {}) }

    @Test fun askForTheExtras() = check("extras ask") { JourneyAskDialog({}, {}) }

    @Test fun tripsInSaved() = check("trips") {
        val state = jr().apply {
            deleted = SavedTrip("Casa → Mare", "", 1_700_000_000_000L, Travel.Car, null, emptyList(), null, 0.0, 0.0, 5.0)
            trips = listOf(
                SavedTrip("Casa → Mare con una sosta a Orvieto per il pranzo", "Portare la crema solare\ne i documenti", 1_700_000_000_000L, Travel.Car, null, emptyList(), null, 0.0, 0.0, 5.0),
                SavedTrip("Giro in bici", "", 1_690_000_000_000L, Travel.Bike, null, emptyList(), null, 0.0, 0.0, 5.0),
            )
        }
        TripsSection(state) {}
    }

    @Test fun exploreTop() = check("explore") {
        ExploreTop(true, true, true, listOf("Casa", "Lavoro").map { com.metrowin.launcher.maps.MapChip(it) {} }, onSearch = {}, onClear = {}, onDictate = {}, onDirections = {}, onLayers = {}, onChips = {})
    }

    // The chips with the square sign, the one in use filled with a tick and the number of results (MG19, MG20), the swatch of the style (MG22) and the box reduced to the lens (MG21).
    @Test fun exploreTopWithChipsInUse() = check("explore, chips") {
        val chips = listOf(
            com.metrowin.launcher.maps.MapChip("Casa", "home") {}, com.metrowin.launcher.maps.MapChip("Farmacia", "pharmacy", true, 12) {},
            com.metrowin.launcher.maps.MapChip("Supermercato", "supermarket", false, null) {}, com.metrowin.launcher.maps.MapChip("Ristoranti", "food") {},
        )
        listOf(MapStyle.Standard, MapStyle.Metro, MapStyle.Dark).forEach { ExploreTop(true, true, true, chips, onSearch = {}, onClear = {}, onDictate = {}, onDirections = {}, onLayers = {}, onChips = {}, style = it) }
    }

    @Test fun exploreTopShrunk() = check("explore, shrunk") {
        ExploreTop(false, true, true, emptyList(), shrunk = true, onSearch = {}, onClear = {}, onDictate = {}, onDirections = {}, onLayers = {})
    }

    // The buttons over the map in the three states of "me", with the compass turned and the zoom (MG8, MG9, MG23).
    @Test fun mapButtonsInAllTheStates() = check("map buttons") {
        listOf(com.metrowin.launcher.maps.MeState.Off, com.metrowin.launcher.maps.MeState.On, com.metrowin.launcher.maps.MeState.Following).forEach {
            com.metrowin.launcher.maps.MapButtons(35f, it, true, false, onMe = {}, onNorth = {}, onZoomIn = {}, onZoomOut = {})
        }
    }

    // --- the news of the city (function 24)
    private fun newsOf(digest: NewsDigest?, state: Int = 2) = NewsSession(MapsStore(context)).apply { this.digest = digest; this.state = state }

    private val noticeItems = listOf(
        NewsItem(NewsItem.ALERT, "a1", "Metro C chiusa tra San Giovanni e Colosseo", "Per lavori la linea è sospesa dalle 21 alle 23. Usa i bus sostitutivi alla fermata davanti alla stazione.", "https://atac.example/avvisi", listOf("MC", "MB", "A", "B", "C", "D"), 0xFF0570B5.toInt(), "Atac", "https://www.atac.example/", now, 0, 0, "Colosseo", "", 55),
        NewsItem(NewsItem.CANCELLED, "c3", "", "", "", listOf("3"), 0xFFE51400.toInt(), "Atac", "https://www.atac.example/", now, 4, 0, "Piazza Venezia", "Gratosoglio", 49),
        NewsItem(NewsItem.DELAYED, "d85", "", "", "", listOf("85"), 0xFF0050EF.toInt(), "Atac", "", now, 3, 18, "Colosseo", "Villa Sciarra", 31),
        NewsItem(NewsItem.ALERT, "a2", "Piazza Venezia: modifica percorso", "", "", listOf("n11", "n5"), 0xFF60A917.toInt(), "Atac", "https://www.atac.example/", now - 90 * 86_400_000L, 0, 0, "Piazza Venezia", "", 33),
    )
    private val noticeLines = listOf(
        NewsLine("MA", 0xFFE51400.toInt(), "SUBWAY", "Atac", 40, true, 0, 0, 0), NewsLine("MC", 0xFF60A917.toInt(), "SUBWAY", "Atac", 30, true, 0, 2, 1),
        NewsLine("3", 0xFFE51400.toInt(), "TRAM", "Atac", 20, true, 4, 0, 0), NewsLine("85", 0xFF0050EF.toInt(), "BUS", "Atac", 12, false, 0, 0, 0), NewsLine("N11", 0xFF0050EF.toInt(), "BUS", "Roma Tpl", 8, true, 0, 3, 0),
    )
    private val noticeAgencies = listOf(NewsAgency("Atac", "https://www.atac.example/", 5), NewsAgency("Roma Tpl", "https://www.romatpl.example/", 1))
    private val noticeDigest = NewsDigest(noticeItems, noticeLines, noticeAgencies, now, 110, false)

    @Test fun newsToday() = check("news today") { NewsToday(newsOf(noticeDigest)) {} }

    @Test fun newsTodayExpanded() = check("news today, open", act = { compose.onNodeWithTag("maps:news:tile:1").performClick(); compose.onNodeWithTag("maps:news:tile:0").performClick() }) { NewsToday(newsOf(noticeDigest)) {} }

    @Test fun newsTodayWithNoAlerts() = check("news none") { NewsToday(newsOf(NewsDigest(emptyList(), noticeLines, noticeAgencies, now, 110, false))) {} }

    @Test fun newsTodayCapped() = check("news capped") { NewsToday(newsOf(NewsDigest(noticeItems.take(1), noticeLines, noticeAgencies, now, 110, true), 4)) {} }

    @Test fun newsWithNoTransitData() = check("news no data") { NewsToday(newsOf(NewsDigest(emptyList(), emptyList(), emptyList(), now, 0, false))) {} }

    @Test fun newsLoading() = check("news loading") { NewsToday(newsOf(null, 1)) {} }

    @Test fun newsNotRead() = check("news idle") { NewsToday(newsOf(null, 0)) {} }

    @Test fun newsFailed() = check("news failed") { NewsToday(newsOf(null, 3)) {} }

    @Test fun newsLines() = check("news lines") { NewsLines(newsOf(noticeDigest)) {} }

    @Test fun newsCompanies() = check("news companies") { NewsCompanies(newsOf(noticeDigest)) {} }

    @Test fun newsPageWithoutACity() = check("news pick") { NewsPage(newsOf(null, 0), {}, {}) }

    @Test fun newsTileOnGo() = check("go news tile") { NewsGoTile("Milano", 4) {}; NewsGoTile(null, null) {}; NewsGoTile("Città di Castello in provincia di Perugia", 12) {} }

    @Test fun cityDialog() = check("city") { CityDialog(MapsStore(context), {}, {}) }

    // --- the dialogs of the safety and health session (MT91)
    private fun someRequests() {
        MapsHealth.setup(context, false)
        MapsHealth.clear()
        MapsHealth.record(NetService.Transit, "https://api.transitous.org/api/v5/plan?x=1", 200, 340, 52_000)
        MapsHealth.record(NetService.Search, "https://nominatim.openstreetmap.org/search?q=Duomo", 503, 8_000, 0)
        MapsHealth.record(NetService.Route, "https://routing.openstreetmap.de/routed-car/route/v1/driving/9.1,45.4;9.2,45.5", 0, 12_000, 0)
    }

    @Test fun healthOfMaps() = check("health") { someRequests(); HealthDialog(MapsStore(context)) {} }

    @Test fun healthOfMapsWithTheLog() = check("health, log", act = { compose.onNodeWithTag("maps:health:log").performClick() }) { someRequests(); HealthDialog(MapsStore(context)) {} }

    @Test fun healthOfMapsWithNothingYet() = check("health, empty") { MapsHealth.setup(context, false); MapsHealth.clear(); HealthDialog(MapsStore(context)) {} }

    // The switches of the safety session as the options dialog shows them (the dialog as a whole has older labels that break a word at 1.3 and more on a narrow screen: they use the shared switch).
    @Test fun optionsWithTheNewSwitches() = check("options, new") {
        listOf(com.metrowin.launcher.maps.MapsOption.RequestLog, com.metrowin.launcher.maps.MapsOption.RoundPosition, com.metrowin.launcher.maps.MapsOption.SecureScreen).forEach {
            com.metrowin.launcher.ui.components.MetroToggle(androidx.compose.ui.res.stringResource(it.label), false, {})
        }
    }

    // --- the card of a place and the pieces of the G1 session (MG27 to MG45)

    @Test fun placeSheetWithHoursAddressAndBanner() = check("place, hours") {
        PlaceSheetContent(
            pharmacyWith(hours = "Mo-Fr 08:30-19:30; Sa 08:30-13:00; Su off", web = "https://www.farmaciadellastazione.example/orari-e-servizi"), "Piazza dei Cinquecento 51, 00185 Roma", false, false, false, false, here, false, Travel.Car,
            {}, actions, {}, {}, {},
        )
    }

    @Test fun placeSheetAlwaysOpenAndClosedAndSavedWithAPhoneAndNoHours() {
        check("place, 24h") { PlaceSheetContent(pharmacyWith(hours = "24/7"), null, true, false, false, false, here, true, Travel.Foot, {}, actions, {}, {}, {}) }
    }

    @Test fun placeSheetWhileTheAddressComes() = check("place, loading") {
        PlaceSheetContent(Place("", 41.9, 12.5, kind = "pin"), null, false, false, false, false, here, false, Travel.Car, {}, actions, {}, {}, {}, loading = true)
    }

    @Test fun placeSheetWithoutAPhoneHasThreeSquares() = check("place, no phone") {
        PlaceSheetContent(pharmacyWith(phone = ""), null, false, false, false, false, here, false, Travel.Car, {}, actions, {}, {}, {})
    }

    @Test fun resultsInTwoGroupsNearAndFarWithTheNumbersOfTheMarkers() = check("results, groups") {
        val far = Place("Farmacia Comunale della Stazione Centrale", 41.99, 12.5, "Viale Lontano 1, Roma", "pharmacy")
        ResultsSheetContent(listOf(pharmacy, far, Place("Parafarmacia", 41.9005, 12.5, "", "pharmacy")), here.lat to here.lon, false, 1, {}, {}, {})
    }

    @Test fun resultsWhenTheFiltersLeaveNothingShowAnEmptyStateWithTheWayBack() = check("results, empty", act = { compose.onNodeWithTag("maps:results:open").performClick() }) {
        ResultsSheetContent(listOf(pharmacyWith(hours = "Mo-Su off"), Place("Q8", 41.8, 12.4, "", "fuel", hours = "Mo-Su off")), here.lat to here.lon, false, 1, {}, {}, {})
    }

    @Test fun emptyState() = check("empty") {
        com.metrowin.launcher.maps.EmptyState("locate", "Nessun luogo salvato in questa lista, ancora", "Cerca un luogo") {}
        com.metrowin.launcher.maps.EmptyState("pharmacy", "No results", null)
    }

    @Test fun theBarUnderTheMap() = check("bar") {
        com.metrowin.launcher.maps.MapsBar(
            listOf(
                com.metrowin.launcher.ui.components.AppBarItem("◎", "Esplora") {}.icon(com.metrowin.launcher.ui.components.Mark.Pin).marked(true),
                com.metrowin.launcher.ui.components.AppBarItem("➜", "Vai") {}, com.metrowin.launcher.ui.components.AppBarItem("★", "Salvati") {}, com.metrowin.launcher.ui.components.AppBarItem("☰", "Altro") {},
            ),
        )
    }

    @Test fun theNumberOfTheZoom() = check("zoom number") {
        com.metrowin.launcher.maps.ZoomBadge(androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Double?>(14.5) })
    }

    // The whole window of the options (G1 session): every switch of every group, at the four sizes of text in the six languages.
    @Test fun optionsDialog() = check("options dialog") {
        com.metrowin.launcher.maps.OptionsDialog(MapsStore(context), {}, {}, {}, {}, {}, {}, {})
    }

    // --- the open items closed (session P1)

    @Test fun renameAList() = check("rename list", act = { compose.onNodeWithTag("maps:list:rename").performClick() }) { com.metrowin.launcher.maps.RenameList("Colazioni a Roma con gli amici") { true } }

    @Test fun renameAListNameTaken() = check(
        "rename list, taken",
        act = { compose.onNodeWithTag("maps:list:rename").performClick(); advance(500); compose.onNodeWithTag("maps:list:rename:apply").performClick() },
    ) { com.metrowin.launcher.maps.RenameList("Vacanza") { false } }

    @Test fun placeSheetWithTheSavedPlacesNear() = check("around, saved near", act = { compose.onNodeWithTag("maps:around").performClick() }) {
        PlaceSheetContent(
            pharmacy, null, false, false, false, false, here, false, Travel.Car, {}, actions, {}, {}, {},
            nearSaved = listOf(Place("Casa di Anna con un nome molto lungo per provare il taglio del testo", 41.9005, 12.5), Place("Bar", 41.901, 12.5)),
        )
    }

    @Test fun costByTheLineWithTheCurrency() = check("cost transit, lines, currency") {
        CostDialog(jr().apply { setFare("Atac", "1,50"); setFare("Atac|MEB", "2"); changeCurrency("CHF") }, null, RouteTuning(), listOf("Atac", "Trenitalia"), listOf("Atac" to "MEB", "Atac" to "85", "Trenitalia" to "Regionale Veloce")) {}
    }

    @Test fun costByCarWithTheCurrency() = check("cost car, currency") { CostDialog(jr().apply { toll = "12,40"; changeCurrency("€") }, tripRoute, RouteTuning(litersPer100 = 6.5, price = 1.85), emptyList()) {} }

    @Test fun parkAndRideWithTheDriveButton() = check("transit extras, drive") {
        TransitSheetContent(tr(shown = true), transitActions, lead = { PnrNote(tripRoute, Place("Stazione di Cesano Boscone Trenord", 41.9, 12.5), false) {} })
    }

    @Test fun theLocationOffDialog() = check("location off") { com.metrowin.launcher.maps.LocationOffDialog({}, {}) }

    @Test fun theEditPlaceDialog() = check("edit place") { com.metrowin.launcher.maps.EditPlaceDialog(pharmacy, {}, {}) }

    @Test fun theServersDialog() = check("servers") { com.metrowin.launcher.maps.ServersDialog(MapsServers(), {}, {}) }

    @Test fun savedWithTheRealTimeOfHomeAndWork() = check("saved, real times") {
        PlacesContent(
            listOf(pharmacy), Place("Casa", 45.5, 9.2), Place("Ufficio", 45.6, 9.3), null, here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> },
            SavedLists(travel = Travel.Car, realTimes = mapOf("home" to 3900.0, "work" to 780.0)),
        )
    }

    @Test fun departureAtAStopInAnotherZoneAndAfterMidnight() = check("departures, zone") {
        val far = TDeparture("1", "Times Square", "SUBWAY", 0xFFE51400.toInt(), System.currentTimeMillis() + 90_000_000L, System.currentTimeMillis() + 90_000_000L, false, false, "MTA New York City Transit", tz = "America/New_York")
        val late = TDeparture("N94", "Capolinea Notturno", "BUS", 0xFF0050EF.toInt(), now + 86_400_000L, now + 86_400_000L, true, false, "Atac")
        BoardDialog(Board(stop("Times Square", now), listOf(far, late), false), {})
    }
}

private const val CFG = "-xxhdpi"

// Sideways: the fields of the page Go on one line and a bar of one finger high (MG98).
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w1000dp-h900dp-land$CFG") class MapsFitEnLandTest : MapsFitBase(1f, 640)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w1000dp-h900dp-land$CFG") class MapsFitDeLand13Test : MapsFitBase(1.3f, 640)

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class MapsFitEn1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w320dp-h900dp$CFG") class MapsFitEn13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class MapsFitEn16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class MapsFitEn2Test : MapsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class MapsFitIt1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w320dp-h900dp$CFG") class MapsFitIt13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class MapsFitIt16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class MapsFitIt2Test : MapsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class MapsFitDe1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w320dp-h900dp$CFG") class MapsFitDe13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class MapsFitDe16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class MapsFitDe2Test : MapsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class MapsFitEs1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w320dp-h900dp$CFG") class MapsFitEs13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class MapsFitEs16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class MapsFitEs2Test : MapsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class MapsFitFr1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w320dp-h900dp$CFG") class MapsFitFr13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class MapsFitFr16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class MapsFitFr2Test : MapsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class MapsFitPt1Test : MapsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w320dp-h900dp$CFG") class MapsFitPt13Test : MapsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class MapsFitPt16Test : MapsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class MapsFitPt2Test : MapsFitBase(2f, 360)
