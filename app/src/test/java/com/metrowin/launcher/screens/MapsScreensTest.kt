package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.ThemeStyle
import com.metrowin.launcher.maps.ExploreTop
import com.metrowin.launcher.maps.GoActions
import com.metrowin.launcher.maps.GoContent
import com.metrowin.launcher.maps.GoState
import com.metrowin.launcher.maps.MapButtons
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.PlacesContent
import com.metrowin.launcher.maps.Plan
import com.metrowin.launcher.maps.RecentRoute
import com.metrowin.launcher.maps.RouteOptions
import com.metrowin.launcher.maps.RouteTuning
import com.metrowin.launcher.maps.SavedLists
import com.metrowin.launcher.maps.Travel
import com.metrowin.launcher.maps.TransitSession
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The three main screens of Maps (Explore, Go, Saved) in the three looks of the launcher (MT89) and the checks of accessibility that can be made without a phone (MT93).
 *
 * MT89 is a structural test, not a picture one: pictures of reference need a library for the comparison and break with every change of font or of renderer (they would fail on
 * another machine), and the rule is no new library. So each screen is drawn in each look and the test checks what a picture would show: the parts that must be there (by tag), that none
 * is empty or off the screen, that no text is cut or broken, MT93: each thing that can be touched
 * is at least 48 dp each way, says what it is (a text or a description), and the order in which TalkBack goes through them follows the reading order of the screen.
 */
abstract class MapsScreensBase(private val style: ThemeStyle, private val dark: Boolean) : ScreenshotBase() {
    private val here = Place("", 41.91, 12.5)
    private val saved = listOf(Place("Farmacia", 41.9, 12.5, "Via Roma 1", "pharmacy", category = "Trip"), Place("Casa mia", 41.8, 12.4), Place("Ufficio", 41.7, 12.3), Place("Bar", 41.6, 12.2))

    private fun inspect(name: String, mustHave: List<String>, content: @Composable ColumnScope.() -> Unit) {
        show(dark = dark, style = style, size = DpSize(360.dp, 900.dp), reduceMotion = true) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = content) }
        advance(1_000)
        val density = compose.density.density
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val bad = mutableListOf<String>()
        mustHave.forEach { tag ->
            val found = compose.onAllNodes(SemanticsMatcher("tag $tag") { it.config.getOrNull(SemanticsProperties.TestTag) == tag }, useUnmergedTree = true).fetchSemanticsNodes()
            if (found.isEmpty() || found.any { it.size.width <= 0 || it.size.height <= 0 }) bad += "  [missing or empty] $tag"
        }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            if (node.config.contains(SemanticsProperties.EditableText)) return@forEach
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" | ") { it.text }.orEmpty()
            if (text.isBlank()) return@forEach
            val layouts = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull()
            if (layout != null && isCut(layout)) bad += "  [cut] \"$text\""
            if (layout != null && brokenWord(layout)) bad += "  [word broken] \"$text\""
            if (node.boundsInRoot.left < -1f || node.boundsInRoot.right > width + 1f) bad += "  [off the screen] \"$text\""
        }
        // Touch targets, labels, order.
        val touch = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = false).fetchSemanticsNodes().filter { !it.config.contains(SemanticsProperties.EditableText) }
        assertTrue("$name: nothing to touch was found", touch.isNotEmpty())
        touch.forEach { n ->
            val w = n.size.width / density
            val h = n.size.height / density
            val label = labelOf(n)
            if (w < 47.5f || h < 47.5f) bad += "  [target ${w.toInt()}x${h.toInt()} dp] \"$label\""
            if (label.isBlank()) bad += "  [no label] at ${n.positionInRoot}"
        }
        // The place of each thing, not its clipped box (a chip scrolled out of the row has an empty one).
        val order = touch.map { it.positionInRoot.y to it.positionInRoot.y + it.size.height }
        for (i in order.indices) for (j in i + 1 until order.size) if (order[j].second <= order[i].first) bad += "  [focus order] \"${labelOf(touch[j])}\" comes after \"${labelOf(touch[i])}\" but is above it"
        if (bad.isNotEmpty()) fail("${javaClass.simpleName}: $name\n" + bad.distinct().joinToString("\n"))
    }

    private fun labelOf(n: SemanticsNode): String =
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty().ifBlank {
            n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        }.ifBlank {
            // A button with a text inside it (merged or not).
            n.children.joinToString(" ") { c -> labelOf(c) }
        }

    @Test fun explore() = inspect("explore", listOf("maps:chip:0", "maps:chip:edit", "maps:layers")) {
        ExploreTop(true, true, true, listOf("Casa", "Lavoro", "Benzina", "Farmacia", "Ristoranti").map { com.metrowin.launcher.maps.MapChip(it) {} }, onSearch = {}, onClear = {}, onDictate = {}, onDirections = {}, onLayers = {}, onChips = {})
        MapButtons(0f, com.metrowin.launcher.maps.MeState.On, true, false, onMe = {}, onNorth = {}, onZoomIn = {}, onZoomOut = {})
    }

    @Test fun go() = inspect("go", emptyList()) {
        val stops = listOf(Place("Via dei Fori Imperiali 1", 41.9, 12.5), saved[0], Place("Stazione Termini", 41.8, 12.4))
        GoContent(
            GoState(
                Plan(Place("Piazza Navona", 41.89, 12.47), stops), Travel.Foot, RouteOptions(), RouteTuning(), true, here, Place("Casa", 41.7, 12.3), null,
                listOf("Colosseo"), listOf(RecentRoute(Travel.Foot, null, stops)), mapOf(Travel.Car to "1 h 20 min", Travel.Bike to "42 min", Travel.Foot to "2 h 5 min"), false,
                TransitSession(MapsStore(context)),
            ),
            GoActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }

    @Test fun savedWithPlaces() = inspect("saved", listOf("maps:home")) {
        PlacesContent(saved, Place("Casa", 5.0, 5.0), null, null, here, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> }, SavedLists(icons = mapOf("Trip" to "hotel")))
    }

    @Test fun savedEmpty() = inspect("saved empty", listOf("maps:saved:empty", "maps:saved:add")) {
        PlacesContent(emptyList(), null, null, null, null, false, {}, {}, { _, _ -> }, {}, {}, {}, {}, { _, _ -> })
    }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp-xxhdpi") class MapsScreensClassicTest : MapsScreensBase(ThemeStyle.Classic, true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp-xxhdpi") class MapsScreensClassicLightTest : MapsScreensBase(ThemeStyle.Classic, false)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp-xxhdpi") class MapsScreensGlassTest : MapsScreensBase(ThemeStyle.Glass, true)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp-xxhdpi") class MapsScreensDroidTest : MapsScreensBase(ThemeStyle.Droid, true)
