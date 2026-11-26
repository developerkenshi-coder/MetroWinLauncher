package com.metrowin.launcher

import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.TItin
import com.metrowin.launcher.maps.TLeg
import com.metrowin.launcher.maps.TStop
import com.metrowin.launcher.maps.Transit
import com.metrowin.launcher.maps.TransitFilters
import com.metrowin.launcher.maps.TransitLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kinds of vehicle the filter asks for, and the company chosen among the trips found. */
class MapsTransitCompanyTest {
    private fun stop(n: String) = TStop(n, "id$n", 45.0, 9.0, 0, 0)
    private fun leg(mode: String, agency: String, line: String = "1") = TLeg(mode, stop("a"), stop("b"), 0, 1, 0, false, line, "", agency, 0, emptyList(), emptyList(), false)
    private fun itin(vararg legs: TLeg) = TItin(0, 1, 60, 0, legs.toList())

    private val metro = itin(leg("WALK", ""), leg("SUBWAY", "ATM", "3"))
    private val rail = itin(leg("SUBWAY", "ATM", "3"), leg("REGIONAL_RAIL", "Trenord", "S6"))
    private val fast = itin(leg("HIGHSPEED_RAIL", "TRENITALIA", "FR"))

    @Test
    fun theCompaniesAreThoseOfTheLinesEachOnceAndTheWalkHasNone() {
        assertEquals(listOf("ATM", "Trenord", "TRENITALIA"), TransitLogic.companies(listOf(metro, rail, fast)))
        assertEquals(emptyList<String>(), TransitLogic.companies(listOf(itin(leg("WALK", "")))))
    }

    @Test
    fun aCompanyKeepsTheTripsThatRideIt() {
        val all = listOf(metro, rail, fast)
        assertEquals(listOf(rail), TransitLogic.withCompany(all, "Trenord"))
        assertEquals(listOf(metro, rail), TransitLogic.withCompany(all, "ATM"))
        assertEquals(emptyList<TItin>(), TransitLogic.withCompany(all, "Autoguidovie"))
    }

    @Test
    fun theFilterOffersTheFerryTheCoachAndTheCableAndTrainTakesEveryRailKind() {
        assertEquals(8, TransitFilters.MODES.size)
        assertTrue("SUBURBAN" in TransitFilters.MODES[1] && "RAIL" in TransitFilters.MODES[1].split(','))
        assertEquals(listOf("FERRY", "COACH"), TransitFilters.MODES.subList(5, 7))
        assertTrue("CABLE_CAR" in TransitFilters.MODES[7])
        // A saved choice from before (an index of the old five) reads as it did, and a new one reads too.
        assertEquals(4, TransitFilters.decode("-1,0,4,0,0,0").modes)
        assertEquals(7, TransitFilters.decode("-1,0,7,0,0,0").modes)
        assertEquals(0, TransitFilters.decode("-1,0,9,0,0,0").modes)
    }

    @Test
    fun moreTripsAreAskedForWhenACompanyIsChosen() {
        val a = Place("a", 45.0, 9.0)
        val b = Place("b", 45.1, 9.1)
        val url = { n: Int -> Transit.planUrl(Transit.DEFAULT, a, b, null, false, TransitFilters(), 5, null, n) }
        assertTrue("numItineraries=5" in url(5))
        assertTrue("numItineraries=12" in url(12))
    }
}
