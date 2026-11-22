package com.metrowin.launcher

import com.metrowin.launcher.data.MapsMatch
import com.metrowin.launcher.data.MapsSearch
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.SearchOperators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Function 50: the search of Start offers the map for an address, a place, coordinates or a link of a map. Nothing is sent from there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsSearchTest {
    private fun place(text: String, alone: Boolean = false) = MapsSearch.match(text, alone)

    @Test fun anAddressHasANumberAndAWord() {
        assertEquals(MapsMatch("via roma 12", false), place("via roma 12"))
        assertEquals(MapsMatch("Piazza Duomo 1, Milano", false), place("Piazza Duomo 1, Milano"))
        assertEquals(MapsMatch("221B Baker Street", false), place("221B Baker Street"))
        assertEquals(MapsMatch("Hauptstraße 5", false), place("Hauptstraße 5"))
    }

    @Test fun aWordForARoadIsEnough() {
        assertEquals(MapsMatch("viale dei mille", false), place("viale dei mille"))
        assertEquals(MapsMatch("Fifth Avenue", false), place("Fifth Avenue"))
        assertEquals(MapsMatch("calle mayor", false), place("calle mayor"))
        assertEquals(MapsMatch("rue de rivoli", false), place("rue de rivoli"))
        assertEquals(MapsMatch("Marienplatz", false).text, "Marienplatz")
        assertEquals(MapsMatch("Alexander Platz", false), place("Alexander Platz"))
    }

    @Test fun moreThanTwoWordsOnlyWhenNothingElseWasFound() {
        assertNull(place("buon ristorante romano economico"))
        assertEquals(MapsMatch("buon ristorante romano economico", false), place("buon ristorante romano economico", alone = true))
        assertNull(place("ristorante romano", alone = true))
    }

    @Test fun oneWordIsNeverOffered() {
        assertNull(place("roma", alone = true))
        assertNull(place("via"))
        assertNull(place("12"))
        assertNull(place("whatsapp"))
        assertNull(place(""))
        assertNull(place("ab"))
    }

    @Test fun coordinatesAndLinksOpenTheMap() {
        assertEquals(MapsMatch("45.4642, 9.1900", true), place("45.4642, 9.1900"))
        assertEquals(MapsMatch("45.4642 9.19", true), place("45.4642 9.19"))
        assertEquals(MapsMatch("45°27′51″N 9°11′24″E", true), place("45°27′51″N 9°11′24″E"))
        assertEquals(MapsMatch("N45.5 E12.3", true), place("N45.5 E12.3"))
        assertEquals(MapsMatch("geo:45.4642,9.19", true), place("geo:45.4642,9.19"))
        assertEquals(MapsMatch("https://www.openstreetmap.org/?mlat=45.46&mlon=9.19#map=17/45.46/9.19", true), place("https://www.openstreetmap.org/?mlat=45.46&mlon=9.19#map=17/45.46/9.19"))
        assertTrue(MapsSearch.isPoint("https://www.google.com/maps/@45.4642,9.1900,15z"))
        assertTrue(MapsSearch.isPoint("8FVC9G8F+6X"))
    }

    @Test fun twoBareNumbersAreNotAPlace() {
        assertFalse(MapsSearch.isPoint("45 9"))
        assertFalse(MapsSearch.isPoint("12 34"))
        assertNull(place("45 9"))
        assertNull(place("45,4642 9,19"))
    }

    @Test fun aLinkThatIsNotAMapIsLeftAlone() {
        assertNull(place("https://example.com/pizza nearby here"))
        assertNull(place("https://example.com/menu"))
    }

    @Test fun theTooLongIsLeftOut() {
        assertNull(place("via roma ".repeat(20) + "12"))
    }

    @Test fun theLinkToMapsKeepsItsText() {
        val link = MiniLink.maps("via roma 12, Milano")
        assertEquals(MiniLink.MAPS to "via roma 12, Milano", MiniLink.parse(link))
        assertEquals(MiniLink.MAPS to "45.46, 9.19", MiniLink.parse(MiniLink.maps("45.46, 9.19")))
    }

    @Test fun theOperatorNarrowsToTheMap() {
        val p = SearchOperators.parse("maps: via roma 12")
        assertEquals(SearchOperators.Scope.Maps, p.scope)
        assertEquals("via roma 12", p.text)
        assertTrue(p.allows(SearchOperators.Scope.Maps))
        assertFalse(p.allows(SearchOperators.Scope.Web))
        assertEquals(SearchOperators.Scope.Maps, SearchOperators.parse("mappe: duomo").scope)
    }
}
