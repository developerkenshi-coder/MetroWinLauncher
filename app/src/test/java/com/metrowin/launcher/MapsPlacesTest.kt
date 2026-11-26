package com.metrowin.launcher

import com.metrowin.launcher.maps.BounceDrawable
import com.metrowin.launcher.maps.LocationDot
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.OpeningHours
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.PlaceText
import com.metrowin.launcher.maps.filterResults
import com.metrowin.launcher.maps.groupPlaces
import com.metrowin.launcher.maps.hasGlyph
import com.metrowin.launcher.maps.sheetSide
import com.metrowin.launcher.maps.sortPlaces
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.util.GeoPoint
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/** What Mappe reads of a place (details, address, hours), the list logic of the places and results, and the dot that is drawn only when it must. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsPlacesTest {
    private val answer = """[{"lat":"41.9","lon":"12.5","display_name":"Farmacia della Stazione, Piazza dei Cinquecento, Roma","category":"amenity","type":"pharmacy",
        "address":{"road":"Piazza dei Cinquecento","house_number":"51","postcode":"00185","city":"Roma","country_code":"it"},
        "extratags":{"phone":"+39 06 4880019; +39 06 1","website":"farmacia.example","email":"f@example.it","opening_hours":"Mo-Fr 08:00-19:30; Sa 09:00-13:00"}}]"""

    @Test fun anAnswerWithDetailsGivesKindAddressAndContacts() {
        val p = MapsNet.parsePlaces(answer)!!.single()
        assertEquals("pharmacy", p.kind)
        assertEquals("Piazza dei Cinquecento 51, 00185 Roma", p.detail)
        assertEquals("+39 06 4880019", p.phone)
        assertEquals("farmacia.example", p.web)
        assertEquals("f@example.it", p.mail)
        assertEquals("Mo-Fr 08:00-19:30; Sa 09:00-13:00", p.hours)
        assertTrue(hasGlyph(p.kind))
        // An answer with no details still reads, as before.
        val old = MapsNet.parsePlaces("""[{"lat":"1","lon":"2","display_name":"A, B, C","category":"shop"}]""")!!.single()
        assertEquals("shop", old.kind)
        assertEquals("B, C", old.detail)
        assertEquals("", old.phone)
    }

    @Test fun theUrlsAskForTheDetailsInTheSameRequest() {
        assertTrue(MapsNet.searchUrl("bar", "it").contains("&extratags=1&addressdetails=1"))
        assertTrue(MapsNet.reverseUrl(1.0, 2.0, "it").contains("&extratags=1&addressdetails=1"))
    }

    @Test fun addressesAreWrittenAsTheCountryDoes() {
        fun a(json: String) = PlaceText.address(JSONObject(json))
        assertEquals("Via Roma 5, 20121 Milano", a("""{"road":"Via Roma","house_number":"5","postcode":"20121","town":"Milano","country_code":"it"}"""))
        assertEquals("5 Main St, Springfield 62701", a("""{"road":"Main St","house_number":"5","postcode":"62701","city":"Springfield","country_code":"us"}"""))
        assertEquals("Via Roma", a("""{"road":"Via Roma","country_code":"it"}"""))
        assertNull(a("""{"country_code":"it","postcode":"1"}"""))
        assertNull(PlaceText.address(null))
    }

    @Test fun kindsAndTagsAreCleaned() {
        assertEquals("cafe", PlaceText.kind("amenity", "cafe"))
        assertEquals("charge", PlaceText.kind("amenity", "charging_station"))
        assertEquals("supermarket", PlaceText.kind("shop", "supermarket"))
        assertEquals("parking", PlaceText.kind("amenity", "parking"))
        assertEquals("shop", PlaceText.kind("shop", "bakery"))
        val tags = JSONObject("""{"contact:phone":" +39 1;2 ","website":""}""")
        assertEquals("+39 1", PlaceText.tag(tags, "phone", "contact:phone"))
        assertEquals("", PlaceText.tag(tags, "website"))
        assertEquals("https://a.example", PlaceText.webUrl("a.example"))
        assertEquals("http://a.example/x", PlaceText.webUrl("http://a.example/x"))
        assertNull(PlaceText.webUrl("javascript:alert(1)"))
        assertNull(PlaceText.webUrl("two words"))
        assertEquals("+390648", PlaceText.phoneDial("+39 (06) 48"))
        assertNull(PlaceText.phoneDial("12"))
        val names = "N,NE,E,SE,S,SW,W,NW".split(',')
        assertEquals("N", PlaceText.wind(359.0, names))
        assertEquals("SE", PlaceText.wind(135.0, names))
        assertEquals("W", PlaceText.wind(271.0, names))
    }

    private fun at(spec: String, day: Int, h: Int, m: Int = 0) = OpeningHours.isOpen(spec, day, h * 60 + m)

    @Test fun openingHoursAreReadInTheCommonCases() {
        val shop = "Mo-Fr 08:00-12:00,15:00-19:00; Sa 09:00-13:00; Su off"
        assertEquals(true, at(shop, 0, 9))
        assertEquals(false, at(shop, 0, 13))
        assertEquals(true, at(shop, 0, 16))
        assertEquals(true, at(shop, 5, 12, 59))
        assertEquals(false, at(shop, 5, 13))
        assertEquals(false, at(shop, 6, 10))
        assertEquals(true, at("24/7", 3, 3))
        // The last rule that names a day wins; a span past midnight holds the early hours of the next day.
        assertEquals(false, at("Mo-Su 08:00-20:00; We off", 2, 10))
        val bar = "Fr-Sa 20:00-02:00"
        assertEquals(true, at(bar, 4, 23))
        assertEquals(true, at(bar, 5, 1))
        assertEquals(false, at(bar, 5, 3))
        assertEquals(true, at(bar, 6, 1))
        assertEquals(false, at(bar, 0, 1))
        // What cannot be read is not guessed.
        assertNull(at("sunrise-sunset", 0, 9))
        assertNull(OpeningHours.openNow(""))
        val monday = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 16, 10, 0) }
        assertEquals(true, OpeningHours.openNow("Mo 09:00-11:00", monday))
        assertEquals(false, OpeningHours.openNow("Tu 09:00-11:00", monday))
    }

    @Test fun placesKeepTheirDetailsWhenSaved() {
        val p = MapsNet.parsePlaces(answer)!!.single()
        val back = MapsStore.decode(MapsStore.encode(listOf(p))).single()
        assertEquals("pharmacy", back.kind)
        assertEquals(p.phone, back.phone)
        assertEquals(p.hours, back.hours)
    }

    @Test fun resultsAreFilteredAndSavedPlacesSortedAndGrouped() {
        val here = 45.0 to 9.0
        val near = Place("Near", 45.001, 9.0, kind = "pharmacy", hours = "24/7")
        val far = Place("Far", 46.0, 9.0, kind = "fuel")
        val list = listOf(far, near)
        assertEquals(listOf(near), filterResults(list, here, true, false, null))
        assertEquals(listOf(near), filterResults(list, here, false, true, null))
        assertEquals(listOf(far), filterResults(list, here, false, false, "fuel"))
        assertEquals(2, filterResults(list, null, true, false, null).size)
        assertEquals(listOf("Near", "Far"), sortPlaces(list, 0, here).map { it.name })
        assertEquals(listOf("Far", "Near"), sortPlaces(list, 1, here).map { it.name })
        assertEquals(listOf("Near", "Far"), sortPlaces(list, 2, here).map { it.name })
        val g = groupPlaces(listOf(Place("a", 1.0, 1.0), Place("b", 2.0, 2.0, category = "Trip"), Place("c", 3.0, 3.0, category = "Abc")))
        assertEquals(listOf("Abc", "Trip", ""), g.map { it.first })
    }

    @Test fun theSheetIsAColumnInLandscapeAndOnWideScreens() {
        assertFalse(sheetSide(360, 760))
        assertTrue(sheetSide(760, 360))
        assertTrue(sheetSide(600, 900))
    }

    @Test fun theDotMovesTheMapOnlyWhenItShows() {
        val dot = LocationDot(0xFF1BA1E2.toInt(), 2f)
        val a = GeoPoint(45.0, 9.0)
        assertTrue(dot.moveTo(a, 0L))
        // A step of about one meter is not drawn; one of about thirty is.
        assertFalse(dot.moveTo(GeoPoint(45.00001, 9.0), 10_000L))
        assertTrue(dot.moveTo(GeoPoint(45.0003, 9.0), 10_000L))
        // Walking north at 2 m/s the drawn dot glides ahead of the last fix, never more than a second and a half's worth.
        val walker = LocationDot(0xFF1BA1E2.toInt(), 2f)
        walker.moveTo(GeoPoint(45.0, 9.0), 0L, 2f, 0f)
        assertTrue(walker.glide(1000L))
        assertTrue(walker.shown!!.latitude > 45.0)
        repeat(120) { walker.glide(1000L + it * 50L) }
        assertEquals(45.0 + 3.0 / 111_320.0, walker.shown!!.latitude, 0.000005)
        assertTrue(dot.turnTo(90f))
        assertFalse(dot.turnTo(93f))
        // The compass is followed a part of the way each time (a low-pass filter), so a turn takes a few readings.
        repeat(8) { dot.turnTo(100f) }
        assertEquals(100f, dot.heading!!, LocationDot.TURN_DEGREES)
        dot.declination = 3f
        assertFalse(dot.turnTo(97f))
        assertEquals(100f, dot.heading!!, LocationDot.TURN_DEGREES)
        assertEquals(10f, LocationDot.angleBetween(355f, 5f), 0f)
        assertEquals(180f, LocationDot.angleBetween(0f, 180f), 0f)
    }

    @Test fun theBounceStartsAndEndsAtFullSize() {
        assertEquals(1f, BounceDrawable.bounceScale(0f), 1e-4f)
        assertEquals(1f, BounceDrawable.bounceScale(1f), 1e-4f)
        assertTrue((1..9).any { BounceDrawable.bounceScale(it / 10f) > 1.1f })
    }

    /** The words on the buttons are short in every language, so that they fit a button at a large text size (G57). */
    @Test fun buttonWordsAreShortInEverySixLanguages() {
        val keys = listOf("mp2_directions", "mp2_save", "mp2_saved", "mp2_share_short", "mp2_call", "mp2_retry", "mp2_undo", "mp2_select", "mp2_remove", "mp2_next", "mp2_skip", "mp2_done", "mp2_view_list", "mp2_view_map", "mp2_f_near", "mp2_dictate")
        listOf("values", "values-it", "values-de", "values-es", "values-fr", "values-pt").forEach { dir ->
            val text = java.io.File("src/main/res/$dir/strings.xml").readText()
            keys.forEach { key ->
                val word = Regex("""<string name="$key">(.*?)</string>""").find(text)?.groupValues?.get(1) ?: return@forEach
                assertTrue("$dir/$key \"$word\" is longer than 14", word.length <= 14)
            }
        }
    }
}
