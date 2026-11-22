package com.metrowin.launcher

import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdAge
import com.metrowin.launcher.fdroid.FdQuery
import com.metrowin.launcher.fdroid.FdRank
import com.metrowin.launcher.fdroid.FdSynonyms
import com.metrowin.launcher.fdroid.FdText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is typed into the search box: folding, the operators, the categories named in the words, ranking, mistakes, synonyms, marks. */
class FdSearchTest {
    @Test fun foldingTakesAccentsAndCapitalsAwayLetterByLetter() {
        assertEquals("cafe nino", FdText.fold("Café Niño"))
        assertEquals("Café Niño".length, FdText.fold("Café Niño").length)
        assertEquals(listOf("calendario", "da", "tavolo"), FdText.words("Calendario, da-Tavolo!"))
    }

    @Test fun wordsInAnyOrderAndOperators() {
        val q = FdQuery.parse("""retro -ads "exact phrase" pkg:org.x.y by:Ann""")
        assertEquals(listOf("retro"), q.terms)
        assertEquals(listOf("ads"), q.exclude)
        assertEquals(listOf("exact phrase"), q.phrases)
        assertEquals("org.x.y", q.pkg)
        assertEquals("ann", q.author)
    }

    @Test fun aCategoryNamedInTheTextIsAppliedAndNotLookedFor() {
        val cats = mapOf("Games" to "Giochi", "Action Game" to "Giochi d'azione")
        val q = FdQuery.parse("giochi retro", cats)
        assertEquals(setOf("Games"), q.categories)
        assertEquals(listOf("retro"), q.terms)
        assertEquals(setOf("Action Game"), FdQuery.parse("giochi d azione", cats).categories)
        assertTrue(FdQuery.parse("giochi", cats).let { it.categories == setOf("Games") && it.terms.isEmpty() })
        assertTrue(FdQuery.parse("x").terms == listOf("x"))
    }

    @Test fun theNameCountsMoreThanTheSummaryAndTheSummaryMoreThanNothing() {
        fun app(name: String, summary: String = "", id: String = "a.b") = FdApp(id, name, summary)
        val q = FdQuery.parse("maps")
        assertTrue(FdRank.score(app("Maps"), q) > FdRank.score(app("Offline Maps"), q))
        assertTrue(FdRank.score(app("Offline Maps"), q) > FdRank.score(app("Atlas", "good maps"), q))
        assertTrue(FdRank.score(app("Atlas", "good maps"), q) > FdRank.score(app("Atlas"), q))
    }

    @Test fun aMistakeOrTwoIsForgiven() {
        assertEquals(1, FdRank.distance("firefox", "firefx", 2))
        assertEquals(1, FdRank.distance("calendar", "calnedar", 2))
        assertEquals(3, FdRank.distance("abcdef", "uvwxyz", 2))
        val names = listOf("org.mozilla.firefox" to "firefox", "a.b" to "calculator")
        assertEquals(listOf("org.mozilla.firefox"), FdRank.fuzzy(listOf("firefx"), names))
        // Short words are exact.
        assertTrue(FdRank.fuzzy(listOf("fox"), listOf("a" to "fax")).isEmpty())
    }

    @Test fun wordsThatMeanTheSameInTheSixLanguages() {
        assertTrue("calendar" in FdSynonyms.expand("calendario"))
        assertTrue("kalender" in FdSynonyms.expand("calendar"))
        assertEquals(setOf("zzz"), FdSynonyms.expand("zzz"))
    }

    @Test fun theWordsFoundAreMarkedAndMerged() {
        assertEquals(listOf(0..2, 8..10), FdRank.marks("Foo bar Foo", listOf("foo")))
        assertEquals(listOf(0..7), FdRank.marks("Calendario", listOf("calend", "endar")))
        assertEquals(listOf(0..3), FdRank.marks("Café", listOf("cafe")))
    }

    @Test fun aFilterIsKeptAsTextAndKnowsWhetherItNarrows() {
        val f = FdFilter(categories = setOf("Games"), noAnti = setOf("Ads"), onlyFree = true, noInternet = true, maxSizeMb = 20, age = FdAge.Year, sdkFrom = 21)
        assertEquals(f, FdFilter.fromJson(f.toJson()))
        assertTrue(f.active)
        assertTrue(!FdFilter().active)
        assertEquals(FdFilter(), FdFilter.fromJson("not json"))
    }
}
