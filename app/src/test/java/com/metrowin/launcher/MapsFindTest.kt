package com.metrowin.launcher

import com.metrowin.launcher.maps.AreaSearch
import com.metrowin.launcher.maps.Duplicates
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.ListShare
import com.metrowin.launcher.maps.MapsNet
import com.metrowin.launcher.maps.Nearby
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.PlaceMedia
import com.metrowin.launcher.maps.QuickChips
import com.metrowin.launcher.maps.Viewed
import com.metrowin.launcher.maps.LIST_ICONS
import com.metrowin.launcher.maps.nextIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mappe 3, finding and keeping places: the tap, the area, the chips, the categories, the lists, the doubles, the coordinates and links of the search. */
class MapsFindTest {
    private fun near(a: Pair<Double, Double>?, lat: Double, lon: Double) {
        assertNotNull(a)
        assertEquals(lat, a!!.first, 1e-4)
        assertEquals(lon, a.second, 1e-4)
    }

    // --- 1: the tap
    private val pharmacy = """{"lat":"45.4601","lon":"9.1901","name":"Farmacia Duomo","category":"amenity","type":"pharmacy","display_name":"Farmacia Duomo, Via Roma, Milano","extratags":{"opening_hours":"Mo-Fr 08:00-20:00"},"address":{"road":"Via Roma","city":"Milano","country_code":"it"}}"""

    @Test fun aTapFindsTheNamedPlaceWithItsKindAndHours() {
        val p = MapsNet.parseTap(pharmacy, 45.4602, 9.1902)!!
        assertEquals("Farmacia Duomo", p.name)
        assertEquals("pharmacy", p.kind)
        assertEquals("Mo-Fr 08:00-20:00", p.hours)
        assertEquals("Via Roma, Milano", p.detail)
    }

    @Test fun aTapOnARoadOrABareAddressOrFarFromThePlaceShowsNothing() {
        assertNull(MapsNet.parseTap(pharmacy.replace("\"category\":\"amenity\"", "\"category\":\"highway\""), 45.4602, 9.1902))
        assertNull(MapsNet.parseTap(pharmacy.replace("\"name\":\"Farmacia Duomo\",", ""), 45.4602, 9.1902))
        assertNull(MapsNet.parseTap(pharmacy, 45.47, 9.2))
        assertNull(MapsNet.parseTap("""{"error":"Unable to geocode"}""", 45.0, 9.0))
        assertNull(MapsNet.parseTap("not json", 45.0, 9.0))
    }

    // --- 2: the area
    @Test fun theAreaIsSearchedInsideTheBoxOnly() {
        val box = doubleArrayOf(9.0, 45.0, 9.5, 45.5)
        assertTrue(MapsNet.searchUrl("bar", "it", box, bounded = true).endsWith("&viewbox=9.00000,45.50000,9.50000,45.00000&bounded=1"))
        assertTrue(!MapsNet.searchUrl("bar", "it", box).contains("bounded"))
        assertTrue(!MapsNet.searchUrl("bar", "it", null, bounded = true).contains("bounded"))
    }

    @Test fun theButtonWaitsForARealMove() {
        val a = AreaSearch("bar", null, 45.0, 9.0, 15.0)
        assertTrue(!a.moved(45.0, 9.0, 15.0, 2000.0))
        assertTrue(!a.moved(45.0002, 9.0, 15.2, 2000.0))
        assertTrue(a.moved(45.0, 9.0, 16.0, 2000.0))
        assertTrue(a.moved(45.01, 9.0, 15.0, 2000.0))
    }

    // --- 3: the chips
    @Test fun chipsKeepHomeAndWorkAndOnlyKnownKinds() {
        assertEquals(QuickChips.DEFAULT, QuickChips.decode(null))
        assertEquals(listOf("home", "work", "fuel"), QuickChips.decode("fuel,nonsense,fuel"))
        assertEquals(listOf("work", "charge", "home"), QuickChips.decode("work,charge,home"))
        assertEquals(QuickChips.DEFAULT.toSet(), QuickChips.decode(QuickChips.encode(QuickChips.DEFAULT)).toSet())
        assertEquals(listOf("work", "home"), QuickChips.decode("work,home"))
    }

    @Test fun chipsMoveAddAndGo() {
        val list = listOf("home", "work", "fuel", "atm")
        assertEquals(listOf("home", "work", "atm", "fuel"), QuickChips.move(list, 2, 1))
        assertEquals(list, QuickChips.move(list, 3, 1))
        assertEquals(list, QuickChips.move(list, 0, -1))
        assertEquals(listOf("home", "work", "atm"), QuickChips.remove(list, "fuel"))
        assertEquals(list, QuickChips.remove(list, "home"))
        assertEquals(list + "charge", QuickChips.add(list, "charge"))
        assertEquals(list, QuickChips.add(list, "fuel"))
        assertEquals(list, QuickChips.add(list, "nope"))
        assertTrue("fuel" !in QuickChips.missing(list).map { it.kind } && "charge" in QuickChips.missing(list).map { it.kind })
        assertEquals(QuickChips.MAX, QuickChips.add(List(QuickChips.MAX) { "home" }, "charge").size)
    }

    // --- 4: the categories
    @Test fun everyNewKindHasAServerQuery() {
        listOf("charge", "parking", "supermarket", "post", "hospital", "cafe", "hotel", "toilets").forEach { k -> assertNotNull(k, QuickChips.nearby(k)) }
        val box = doubleArrayOf(9.0, 45.0, 9.5, 45.5)
        // An amenity has its own field in Nominatim; the others go in the words as [key=value].
        assertTrue(MapsNet.areaUrl(Nearby.Charge.tag, "it", box).contains("/search?amenity=charging_station&format=jsonv2&limit=40&bounded=1"))
        assertTrue(MapsNet.areaUrl(Nearby.Supermarket.tag, "it", box).contains("/search?q=%5Bshop%3Dsupermarket%5D&format=jsonv2"))
        assertTrue(MapsNet.areaUrl(Nearby.Hotel.tag, "it", box).contains("q=%5Btourism%3Dhotel%5D"))
        assertTrue(MapsNet.areaUrl(Nearby.Fuel.tag, "it", box).endsWith("&viewbox=9.00000,45.50000,9.50000,45.00000"))
        assertEquals(Nearby.entries.size, Nearby.entries.map { it.kind }.distinct().size)
    }

    @Test fun placesOfTheNewKindsKeepTheirKind() {
        val json = """[{"lat":"45.1","lon":"9.1","name":"Esselunga","display_name":"Esselunga, Milano","category":"shop","type":"supermarket"},{"lat":"45.1","lon":"9.1","name":"Bar","display_name":"Bar, Milano","category":"shop","type":"bakery"}]"""
        val list = MapsNet.parseNearby(json, "supermarket", "Supermarket", 45.1, 9.1)!!
        assertEquals(listOf("Esselunga"), list.map { it.name })
        assertEquals("supermarket", list[0].kind)
    }

    // --- 5: the lists
    @Test fun aListIsSharedAsATextWithOneLinePerPlace() {
        val t = ListShare.text("Vacanza", listOf(Place("Hotel Roma", 41.9, 12.5), Place("Bar", 41.8, 12.4)))
        val lines = t.lines()
        assertEquals("Vacanza", lines[0])
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("Hotel Roma https://www.openstreetmap.org/"))
    }

    @Test fun theSignOfAListGoesRound() {
        assertEquals(LIST_ICONS[1], nextIcon("·"))
        assertEquals(LIST_ICONS[0], nextIcon(LIST_ICONS.last()))
        assertEquals(LIST_ICONS[1], nextIcon(null))
        assertEquals(LIST_ICONS[0], nextIcon("unknown"))
    }

    // --- 6: the photo
    @Test fun aPhotoIsDecodedSmallAndThenScaled() {
        assertEquals(1, PlaceMedia.sampleSize(1000, 800, 1280))
        assertEquals(2, PlaceMedia.sampleSize(4000, 3000, 1280))
        assertEquals(4, PlaceMedia.sampleSize(8000, 6000, 1280))
        assertEquals(1000 to 800, PlaceMedia.scaled(1000, 800, 1280))
        assertEquals(1280 to 960, PlaceMedia.scaled(2000, 1500, 1280))
        assertEquals(960 to 1280, PlaceMedia.scaled(1500, 2000, 1280))
        assertEquals("45.46420_9.19000", PlaceMedia.key(Place("x", 45.4642, 9.19)))
    }

    // --- 7: seen lately
    @Test fun seenLatelyIsNewestFirstWithoutRepeatsOrPins() {
        var list = emptyList<Place>()
        list = Viewed.add(list, Place("A", 1.0, 1.0))
        list = Viewed.add(list, Place("B", 2.0, 2.0))
        list = Viewed.add(list, Place("A again", 1.0, 1.0))
        assertEquals(listOf("A again", "B"), list.map { it.name })
        assertEquals(list, Viewed.add(list, Place("Pin", 3.0, 3.0, kind = "pin")))
        assertEquals(list, Viewed.add(list, Place("", 3.0, 3.0)))
        repeat(30) { list = Viewed.add(list, Place("P$it", 10.0 + it, 10.0)) }
        assertEquals(Viewed.MAX, list.size)
        assertEquals("P29", list[0].name)
    }

    // --- 8: around a place
    @Test fun aroundAPlaceUsesThePlaceNotTheUser() {
        val url = MapsNet.nearbyUrl(45.0, 9.0, Nearby.Pharmacy.tag, "it")
        assertTrue(url.contains("viewbox=8.9"))
        assertTrue(url.contains("amenity=pharmacy"))
    }

    // --- 9: doubles
    @Test fun doublesAreTheSameNameCloseByOrTheSamePoint() {
        val a = Place("Bar Roma", 41.9, 12.5, note = "buono")
        val twin = Place("bar roma ", 41.9003, 12.5, color = 2, category = "Da provare")
        val far = Place("Bar Roma", 42.5, 12.5)
        val same = Place("Altro nome", 41.9, 12.5, phone = "+39 1")
        val other = Place("Hotel", 41.9, 12.5001)
        val list = listOf(a, far, twin, other, same)
        assertEquals(listOf(listOf(a, twin, same)), Duplicates.groups(list))
        assertEquals(2, Duplicates.count(list))
        val merged = Duplicates.merge(list)
        assertEquals(listOf("Bar Roma", "Bar Roma", "Hotel"), merged.map { it.name })
        val m = merged[0]
        assertEquals("buono", m.note)
        assertEquals(2, m.color)
        assertEquals("Da provare", m.category)
        assertEquals("+39 1", m.phone)
        assertEquals(0, Duplicates.count(Duplicates.merge(list)))
    }

    @Test fun nothingToMergeChangesNothing() {
        val list = listOf(Place("A", 1.0, 1.0), Place("B", 2.0, 2.0))
        assertEquals(emptyList<List<Place>>(), Duplicates.groups(list))
        assertEquals(list, Duplicates.merge(list))
    }

    // --- 10: coordinates and links
    @Test fun linksOfGoogleMapsGiveThePlaceNotTheView() {
        near(Geo.parse("https://www.google.com/maps/place/Colosseo/@41.9,12.5,15z/data=!4m5!3m4!1s0x0:0x1!8m2!3d41.8902!4d12.4924"), 41.8902, 12.4924)
        near(Geo.parse("https://www.google.com/maps/place/Colosseo/@41.8902,12.4922,17z"), 41.8902, 12.4922)
        near(Geo.parse("https://www.google.com/maps?q=45.4642,9.19"), 45.4642, 9.19)
        near(Geo.parse("https://maps.google.com/?q=loc:45.1,9.2"), 45.1, 9.2)
        near(Geo.parse("https://www.google.com/maps/search/?api=1&query=45.46%2C9.19"), 45.46, 9.19)
        near(Geo.parse("https://www.google.com/maps/dir/?api=1&destination=45.46,9.19"), 45.46, 9.19)
        near(Geo.parse("https://www.google.it/maps/search/45.4642,+9.19/"), 45.4642, 9.19)
    }

    @Test fun linksOfAppleMapsAndGeoAreRead() {
        near(Geo.parse("https://maps.apple.com/?ll=45.46,9.19&q=Duomo"), 45.46, 9.19)
        near(Geo.parse("https://maps.apple.com/?q=Duomo&sll=45.46,9.19"), 45.46, 9.19)
        near(Geo.parse("geo:0,0?q=45.1,9.2(Label)"), 45.1, 9.2)
        near(Geo.parse("geo:45.5,9.25?z=15"), 45.5, 9.25)
        near(Geo.parse("https://www.openstreetmap.org/?lat=41.89&lon=12.49&zoom=15"), 41.89, 12.49)
    }

    @Test fun shortLinksAndWordsAreNotPlaces() {
        assertNull(Geo.parse("https://maps.app.goo.gl/abc123"))
        assertNull(Geo.parse("https://goo.gl/maps/xyz"))
        assertNull(Geo.parse("https://www.google.com/maps/place/Duomo"))
        assertNull(Geo.parse("https://maps.apple.com/?q=Duomo"))
    }

    @Test fun theLetterMayComeFirst() {
        near(Geo.parse("N45.5 E12.25"), 45.5, 12.25)
        near(Geo.parse("N 45°30′ E 12°15′"), 45.5, 12.25)
        near(Geo.parse("S 33.9, W 151.2"), -33.9, -151.2)
        near(Geo.parse("E12.25 N45.5"), 45.5, 12.25)
        assertNull(Geo.parse("N45 N46"))
        assertNull(Geo.parse("Via Est 12"))
    }

    @Test fun aShortPlusCodeIsReadNearTheMiddleOfTheMap() {
        val full = Geo.plusCode(45.4642, 9.19)
        val want = Geo.decodePlusCode(full)!!
        near(Geo.parse(full.substring(4), 45.5, 9.2), want.first, want.second)
        // The map is over the next degree: the place is the one nearest to it, in the other cell.
        val south = Geo.plusCode(45.9, 9.19)
        val w2 = Geo.decodePlusCode(south)!!
        near(Geo.parse(south.substring(4), 46.1, 9.2), w2.first, w2.second)
        // Without a reference a short code is not read, and words after it are not a code.
        assertNull(Geo.parse(full.substring(4)))
        assertNull(Geo.parse(full.substring(4) + " Milano", 45.5, 9.2))
        // Six digits cut.
        near(Geo.parse(full.substring(6), 45.4642, 9.19), want.first, want.second)
    }
}
