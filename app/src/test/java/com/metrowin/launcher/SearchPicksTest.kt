package com.metrowin.launcher

import com.metrowin.launcher.data.SearchPicks
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchPicksTest {
    private val apps = listOf("mail", "maps", "market")
    private fun first(picks: List<SearchPicks.Pick>, query: String) = SearchPicks.first(picks, query, apps) { it }

    @Test
    fun theSameLettersWinThenTheNewestThatStartsWithThem() {
        var picks = SearchPicks.record(emptyList(), "Ma", "market")
        picks = SearchPicks.record(picks, "map", "maps")
        assertEquals(listOf("market", "mail", "maps"), first(picks, "ma "))
        assertEquals(listOf("maps", "mail", "market"), first(picks, "m"))
        assertEquals(apps, first(picks, "mai"))
        assertEquals(apps, first(picks, ""))
    }

    @Test
    fun theLastChoiceWinsAndAGoneAppChangesNothing() {
        val picks = SearchPicks.record(SearchPicks.record(emptyList(), "ma", "maps"), "ma", "gone")
        assertEquals(1, picks.size)
        assertEquals(apps, first(picks, "ma"))
    }

    @Test
    fun limitAndStorage() {
        val picks = (0..SearchPicks.MAX).fold(emptyList<SearchPicks.Pick>()) { all, i -> SearchPicks.record(all, "q$i", "a") }
        assertEquals(SearchPicks.MAX, picks.size)
        assertEquals(picks, SearchPicks.decode(SearchPicks.encode(picks)))
        assertEquals(emptyList<SearchPicks.Pick>(), SearchPicks.decode("broken"))
    }
}
