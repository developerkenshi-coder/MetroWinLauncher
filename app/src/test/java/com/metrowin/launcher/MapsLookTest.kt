package com.metrowin.launcher

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.ArtCache
import com.metrowin.launcher.maps.LocationDot
import com.metrowin.launcher.maps.MapFilters
import com.metrowin.launcher.maps.MapStyle
import com.metrowin.launcher.maps.MapsGroup
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStyle
import com.metrowin.launcher.maps.OpeningHours
import com.metrowin.launcher.maps.PinSize
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.SquarePulse
import com.metrowin.launcher.maps.pin
import com.metrowin.launcher.maps.placeColor
import com.metrowin.launcher.maps.tileOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar
import java.util.Locale

/** The look of the map and of the card of a place (G1 session, MG1 to MG45): the markers, the colors of the tiles, the pulse, the hours. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MapsLookTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun bitmap(art: com.metrowin.launcher.maps.MarkerArt): Bitmap = (art.drawable as BitmapDrawable).bitmap

    // --- MG1, MG2: the marker with a point, in three sizes, the color of its kind

    @Test fun theMarkerIsASquareWithAPointAndTheAnchorIsTheTip() {
        ArtCache.clear()
        val color = MapsStyle.kindColor("pharmacy")
        val art = pin(context, "7", color, null, false, PinSize.Large)
        assertEquals(0.5f, art.anchorX, 0f)
        assertEquals(1f, art.anchorY, 0f)
        val b = bitmap(art)
        val density = context.resources.displayMetrics.density
        val side = (PinSize.Large.dp * density).toInt()
        assertEquals(side, b.width)
        assertTrue("the point makes it taller than wide", b.height > b.width)
        // The square is the color, the corner is the white edge, the point under the middle is the color and beside it there is nothing.
        assertEquals(color, b.getPixel(side / 6, side / 2))
        assertEquals(0xFFFFFFFF.toInt(), b.getPixel(0, 0))
        assertEquals(color, b.getPixel(side / 2, side + (b.height - side) / 3))
        assertEquals(0, b.getPixel(2, b.height - 2))
    }

    @Test fun theThreeSizesGrowAndTheSameMarkerIsMadeOnce() {
        ArtCache.clear()
        val before = ArtCache.made
        val s = pin(context, "1", MapsStyle.Cobalt, null, false, PinSize.Small)
        val m = pin(context, "1", MapsStyle.Cobalt, null, false, PinSize.Medium)
        val l = pin(context, "1", MapsStyle.Cobalt, null, false, PinSize.Large)
        assertTrue(bitmap(s).width < bitmap(m).width && bitmap(m).width < bitmap(l).width)
        assertSame(m, pin(context, "1", MapsStyle.Cobalt, null, false, PinSize.Medium))
        assertEquals(before + 3, ArtCache.made)
        ArtCache.clear()
    }

    @Test fun theSizeFollowsTheZoom() {
        assertEquals(PinSize.Small, PinSize.of(10.0))
        assertEquals(PinSize.Small, PinSize.of(12.9))
        assertEquals(PinSize.Medium, PinSize.of(13.0))
        assertEquals(PinSize.Medium, PinSize.of(15.9))
        assertEquals(PinSize.Large, PinSize.of(16.0))
    }

    @Test fun aPlaceTakesItsOwnColorThenTheColorOfItsKind() {
        val accent = MapsStyle.Teal
        assertEquals(MapsStyle.kindColor("pharmacy"), placeColor(Place("A", 1.0, 1.0, "", "pharmacy"), accent))
        assertEquals(MapsStyle.Red, placeColor(Place("A", 1.0, 1.0, "", "pharmacy", color = 1), accent))
        assertEquals(accent, placeColor(Place("A", 1.0, 1.0, "", "amenity"), accent))
    }

    // --- MG4, MG5: the square pulse stops, the arrow shows on the move

    @Test fun theSquarePulseSwellsThreeTimesThenRests() {
        assertEquals(0f, SquarePulse.phase(0, true)!!, 0.001f)
        assertEquals(0.5f, SquarePulse.phase(SquarePulse.PERIOD_MS / 2, true)!!, 0.001f)
        assertEquals(0f, SquarePulse.phase(SquarePulse.PERIOD_MS, true)!!, 0.001f)
        assertNull("nothing is drawn and nothing asked for after the third", SquarePulse.phase(SquarePulse.PERIOD_MS * SquarePulse.REPEATS, true))
        assertNotNull("one still square with reduced motion", SquarePulse.phase(999_999, false))
    }

    @Test fun theArrowShowsOnTheMoveAndTheConeWhenStill() {
        assertTrue(LocationDot.moving(2f, false))
        assertFalse(LocationDot.moving(0.2f, false))
        assertFalse("a phone that rests for 20 s is still", LocationDot.moving(5f, true))
    }

    // --- MG14, MG15, MG16: the colors of the tiles, no new request

    private fun apply(m: FloatArray, r: Int, g: Int, b: Int) = IntArray(3) { i -> (m[i * 5] * r + m[i * 5 + 1] * g + m[i * 5 + 2] * b + m[i * 5 + 4]).toInt().coerceIn(0, 255) }

    @Test fun theDarkMapTurnsWhiteToBlackAndKeepsAGray() {
        val dark = MapFilters.dark()
        assertEquals(listOf(0, 0, 0), apply(dark, 255, 255, 255).toList())
        assertEquals(listOf(255, 255, 255), apply(dark, 0, 0, 0).toList())
        val gray = apply(dark, 100, 100, 100)
        assertTrue("a gray stays a gray", gray[0] == gray[1] && gray[1] == gray[2])
        // The land of the standard map (a light beige) becomes dark.
        assertTrue(apply(dark, 242, 239, 233).all { it < 40 })
        // The water (light blue) stays bluish: blue is above red.
        val water = apply(dark, 170, 211, 223)
        assertTrue(water[2] > water[0])
    }

    @Test fun contrastWidensTheDifferenceAroundTheMiddle() {
        val wide = MapFilters.contrast(1.4f)
        assertEquals(128, apply(wide, 128, 128, 128)[0])
        assertTrue(apply(wide, 200, 200, 200)[0] > 200)
        assertTrue(apply(wide, 60, 60, 60)[0] < 60)
    }

    @Test fun theFilterIsNullWhenTheTilesGoAsTheyAre() {
        assertNull(MapFilters.filter(MapStyle.Standard, false, false, MapsStyle.Cobalt))
        assertNull(MapFilters.filter(MapStyle.Topo, false, false, MapsStyle.Cobalt))
        assertNotNull(MapFilters.filter(MapStyle.Dark, false, false, MapsStyle.Cobalt))
        assertNotNull(MapFilters.filter(MapStyle.Metro, false, false, MapsStyle.Cobalt))
        assertNotNull(MapFilters.filter(MapStyle.Standard, true, false, MapsStyle.Cobalt))
        assertNotNull(MapFilters.filter(MapStyle.Standard, false, true, MapsStyle.Cobalt))
    }

    @Test fun theDarkAndTheMetroMapsAskTheServerOfTheStandardMapAndNoOtherOne() {
        assertEquals(MapStyle.Standard.source.name(), MapStyle.Dark.source.name())
        assertEquals(MapStyle.Standard.source.name(), MapStyle.Metro.source.name())
        MapStyle.entries.forEach { s ->
            assertFalse("${s.id} does not ask CARTO", (s.source as org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase).getTileURLString(0L).contains("carto", true))
            assertFalse(s.credit.contains("CARTO"))
        }
        // The choice of the user who had the dark style is kept: the id is the same.
        assertEquals(MapStyle.Dark, MapStyle.of("dark"))
    }

    @Test fun noTextNamesCartoAnyMore() {
        listOf("en", "it", "de", "es", "fr", "pt").forEach { tag ->
            val c = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
            listOf(R.string.mp_style_dark, R.string.mp_opt_dark_auto, R.string.mp_privacy_text, R.string.infom_maps_dark_auto).forEach { id ->
                assertFalse("$tag ${c.resources.getResourceEntryName(id)}", c.getString(id).contains("CARTO", true))
            }
        }
    }

    @Test fun theMissingTileIsSquaresOfTwoNearTones() {
        val d = MapFilters.missing(context, 0xFF101010.toInt(), 0xFFFFFFFF.toInt()) as BitmapDrawable
        val b = d.bitmap
        val step = b.width / 8
        assertTrue("two neighbours differ", b.getPixel(step / 2, step / 2) != b.getPixel(step + step / 2, step / 2))
        assertEquals(b.getPixel(step / 2, step / 2), b.getPixel(step + step / 2, step + step / 2))
    }

    // --- MG33, MG34: the week and the status of the hours

    private fun at(day: Int, hour: Int, minute: Int = 0) = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 16 + day, hour, minute, 0) }

    @Test fun theWeekHasTheSpansOfEachDay() {
        val week = OpeningHours.week("Mo-Fr 08:00-19:00; Sa 08:00-13:00")!!
        assertEquals(7, week.size)
        assertEquals(listOf(480..1140), week[0])
        assertEquals(listOf(480..780), week[5])
        assertEquals(emptyList<IntRange>(), week[6])
        assertNull(OpeningHours.week("by appointment, ask the owner"))
    }

    @Test fun aSpanPastMidnightStartsTheNextDay() {
        val week = OpeningHours.week("Fr 22:00-02:00")!!
        assertEquals(listOf(1320..1440), week[4])
        assertEquals(listOf(0..120), week[5])
    }

    @Test fun theStatusSaysWhenItChanges() {
        val spec = "Mo-Fr 08:00-19:00; Sa 08:00-13:00"
        // 2026-11-18 is a Wednesday.
        val open = OpeningHours.status(spec, at(2, 10))!!
        assertTrue(open.open); assertEquals(19 * 60, open.minute); assertEquals(0, open.daysAhead); assertFalse(open.soon)
        assertTrue(OpeningHours.status(spec, at(2, 18, 30))!!.soon)
        val closed = OpeningHours.status(spec, at(5, 14))!!
        assertFalse(closed.open); assertEquals(8 * 60, closed.minute); assertEquals(2, closed.daysAhead)
        val night = OpeningHours.status(spec, at(2, 22))!!
        assertFalse(night.open); assertEquals(8 * 60, night.minute); assertEquals(1, night.daysAhead)
    }

    @Test fun anAlwaysOpenPlaceHasNoClosingTimeAndAnUnknownTextNoStatus() {
        val always = OpeningHours.status("24/7", at(2, 10))!!
        assertTrue(always.open); assertEquals(-1, always.minute)
        assertNull(OpeningHours.status("ask at the desk", at(2, 10)))
    }

    // --- MG36: which tile holds the place

    @Test fun theTileOfAPlace() {
        val (cell, inside) = tileOf(45.4642, 9.19, 15)
        assertEquals(17220.0, cell[0], 0.0)
        assertEquals(11727.0, cell[1], 0.0)
        assertEquals(0.494, inside[0], 0.002)
        assertEquals(0.472, inside[1], 0.002)
        // Over the edge of the world the tile stays on the map.
        assertTrue(tileOf(89.9, 0.0, 3).first[1] >= 0.0)
    }

    // --- the options of this session

    @Test fun theNewOptionsAreInTheLookGroupAndTheCascadeStartsOn() {
        assertEquals(MapsGroup.Look, MapsOption.SearchShrink.group)
        assertEquals(MapsGroup.Look, MapsOption.Cascade.group)
        assertFalse(MapsOption.SearchShrink.default)
        assertTrue(MapsOption.Cascade.default)
    }
}
