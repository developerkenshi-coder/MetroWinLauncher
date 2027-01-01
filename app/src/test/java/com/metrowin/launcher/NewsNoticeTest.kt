package com.metrowin.launcher

import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.news.NewsFilter
import com.metrowin.launcher.news.NewsNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsNoticeTest {
    private fun item(n: Int, title: String = "Headline $n") = NewsItem(title, "Source", "https://example.com/$n", 0L)

    @Test
    fun theFirstCheckOnlyLearnsWhatIsThere() {
        assertTrue(NewsNotice.fresh((1..5).map { item(it) }, null).isEmpty())
    }

    @Test
    fun onlyTheLinksTheLastCheckDidNotSeeAreNew() {
        val seen = (1..3).map { "https://example.com/$it" }.toSet()
        assertEquals(listOf("Headline 4", "Headline 5"), NewsNotice.fresh((1..5).map { item(it) }, seen).map { it.title })
        assertTrue(NewsNotice.fresh((1..3).map { item(it) }, seen).isEmpty())
    }

    @Test
    fun aMutedWordSilencesTheNoticeOfThatHeadline() {
        val fresh = NewsNotice.fresh(listOf(item(1, "Football final tonight"), item(2, "Budget vote")), emptySet())
        assertEquals(listOf("Budget vote"), NewsFilter.hide(fresh, listOf("football")).map { it.title })
    }
}
