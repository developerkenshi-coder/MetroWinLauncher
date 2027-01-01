package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.NewsData
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.NewsSources
import com.metrowin.launcher.news.NewsFailure
import com.metrowin.launcher.news.NewsFilter
import com.metrowin.launcher.news.NewsHub
import com.metrowin.launcher.news.NewsLinks
import com.metrowin.launcher.news.NewsLook
import com.metrowin.launcher.news.NewsMarkdown
import com.metrowin.launcher.news.NewsMerge
import com.metrowin.launcher.news.NewsOpts
import com.metrowin.launcher.news.NewsRefreshPlan
import com.metrowin.launcher.news.NewsResult
import com.metrowin.launcher.news.NewsSend
import com.metrowin.launcher.news.NewsSourceDef
import com.metrowin.launcher.news.NewsSourceList
import com.metrowin.launcher.news.NewsSpeech
import com.metrowin.launcher.news.NewsUsage
import com.metrowin.launcher.news.ReadBlock
import com.metrowin.launcher.news.ReadResult
import com.metrowin.launcher.news.ReadTime
import com.metrowin.launcher.news.ReadableText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

private fun news(title: String, source: String = "", at: Long = 0L, link: String = "https://e.com/${title.hashCode()}", body: String = "") = NewsItem(title, source, link, at, body = body)

/** What the pure parts of the news app do for the twenty improvements: no network, no screen. */
class NewsPureMoreTest {
    @Test
    fun trackingParametersGoAndTheRestStaysInItsOrder() {
        assertEquals("https://a.com/x?id=3&b=2#top", NewsLinks.clean("https://a.com/x?utm_source=t&id=3&fbclid=zz&b=2&gclid=1#top"))
        assertEquals("https://a.com/x", NewsLinks.clean("https://a.com/x?utm_medium=m&fbclid=1"))
        assertEquals("https://a.com/x#utm_x=1", NewsLinks.clean("https://a.com/x#utm_x=1"))
        val google = "https://news.google.com/rss/articles/CBM?oc=5&utm_source=x"
        assertEquals(google, NewsLinks.clean(google))
    }

    @Test
    fun aMutedWordHidesWholeWordsOnlyAndAnyCase() {
        val items = listOf(news("Calcio: derby tonight"), news("Public transport strike"), news("Sport and Transport"), news("Il Mappe libere update"))
        assertEquals(listOf("Public transport strike", "Il Mappe libere update"), NewsFilter.hide(items, listOf("calcio", "sport")).map { it.title })
        // "port" inside "Transport" is another word; a phrase works.
        assertEquals(4, NewsFilter.hide(items, listOf("port")).size)
        assertEquals(3, NewsFilter.hide(items, listOf("mappe libere")).size)
        var raw = ""
        raw = NewsFilter.add(raw, " Calcio, ")
        raw = NewsFilter.add(raw, "calcio")
        raw = NewsFilter.add(raw, "Meteo")
        assertEquals(listOf("Calcio", "Meteo"), NewsFilter.words(raw))
        assertEquals(listOf("Meteo"), NewsFilter.words(NewsFilter.remove(raw, "CALCIO")))
        assertEquals(listOf("a"), NewsFilter.unread(listOf(news("a", link = "a"), news("b", link = "b")), setOf("b")).map { it.link })
    }

    @Test
    fun theSameStoryOfThreeSourcesIsOneAndSaysWhereElse() {
        val t = 1_000L
        val sources = listOf(
            "BBC" to listOf(news("Government approves new budget after long night of talks", "BBC", t + 3, "b1")),
            "Il Post" to listOf(news("Government approves new budget after a long night of talks", "Il Post", t + 2, "p1"), news("Weather: rain all week", "Il Post", t + 1, "p2")),
            "ANSA" to listOf(news("Government approves budget after long night talks", "ANSA", t, "a1")),
        )
        val merged = NewsMerge.combine(sources)
        assertEquals(listOf("b1", "p2"), merged.items.map { it.link })
        assertEquals(listOf("Il Post", "ANSA"), merged.also["b1"])
        // Prudence: short titles and different stories are not joined.
        assertFalse(NewsMerge.similar(NewsMerge.words("Rain tomorrow"), NewsMerge.words("Rain tomorrow again")))
        assertFalse(NewsMerge.similar(NewsMerge.words("Council votes night service buses"), NewsMerge.words("Council opens library tonight festival")))
    }

    @Test
    fun theCapPerSourceAndTheOrderOfThePageOfAll() {
        val a = (1..6).map { news("Alpha story number $it unique$it", "A", 100L + it, "a$it") }
        val b = (1..2).map { news("Beta other tale about $it thing$it", "B", 50L + it, "b$it") }
        val capped = NewsMerge.combine(listOf("A" to a, "B" to b), perSource = 3)
        assertEquals(5, capped.items.size)
        assertEquals(listOf("a6", "a5", "a4", "b2", "b1"), capped.items.map { it.link })
        assertEquals(listOf("b2", "b1"), NewsMerge.combine(listOf("B" to b, "A" to a), bySource = true).items.take(2).map { it.link })
        assertEquals(60, NewsMerge.combine(listOf("A" to (1..100).map { news("Story x$it word$it more$it", "A", it.toLong(), "k$it") })).items.size)
    }

    @Test
    fun readingTimeIsRoundedUpAndHiddenForLittleText() {
        assertEquals(0, ReadTime.minutes(30))
        assertEquals(1, ReadTime.minutes(50))
        assertEquals(1, ReadTime.minutes(200))
        assertEquals(4, ReadTime.minutes(701))
        val body = ReadableText.encode(listOf(ReadBlock.Para("word ".repeat(450)), ReadBlock.Head("a heading here")))
        assertEquals(3, ReadTime.ofBody(body))
        assertEquals(0, ReadTime.ofBody(""))
    }

    @Test
    fun theMarkdownListsTitleSourceDateAndLink() {
        val at = ZonedDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val md = NewsMarkdown.of("Saved", listOf(news("A [big] story", "ANSA", at, "https://e.com/a(1)"), news("No date", "", 0L, "https://e.com/b")), ZoneOffset.UTC)
        assertEquals("# Saved\n\n- [A \\[big\\] story](https://e.com/a(1%29) · ANSA · 2026-12-03\n- [No date](https://e.com/b)\n", md)
    }

    @Test
    fun theUsageCountsSevenDaysAndOldDaysAreDropped() {
        val today = LocalDate.of(2026, 12, 13)
        val counts = mapOf("bytes:2026-12-13" to 100L, "bytes:2026-12-07" to 50L, "bytes:2026-12-06" to 999L, "bytes:2026-12-14" to 7L, "other" to 5L)
        assertEquals(150L, NewsUsage.sum(counts, today))
        assertEquals(listOf("bytes:2026-12-06"), NewsUsage.stale(counts.keys, today))
    }

    @Test
    fun theReadingPaperAppliesAllDayOrOnlyInTheEvening() {
        assertEquals(2, NewsLook.effective(2, false, 12))
        assertEquals(0, NewsLook.effective(2, true, 12))
        assertEquals(2, NewsLook.effective(2, true, 22))
        assertEquals(2, NewsLook.effective(2, true, 6))
        assertEquals(0, NewsLook.effective(0, true, 22))
        assertNull(NewsLook.colors(0))
        assertNotNull(NewsLook.colors(3))
    }

    @Test
    fun theVoiceGetsTheTitleThenParagraphsAndLongOnesAreCutAtASentence() {
        val sentence = "This is a sentence of the story. "
        val long = sentence.repeat(200)
        val lines = NewsSpeech.lines("Title", listOf(ReadBlock.Head("Heading"), ReadBlock.Para("• first point"), ReadBlock.Pic("https://e.com/p.jpg"), ReadBlock.Para(long)))
        assertEquals(listOf("Title", "Heading", "first point"), lines.take(3))
        assertEquals(5, lines.size)
        assertTrue(lines.all { it.length <= 3500 })
        assertTrue(lines.drop(3).all { it.endsWith(".") })
    }

    @Test
    fun theDailyReadWaitsForTheNextChosenHour() {
        val at = ZonedDateTime.of(2026, 12, 13, 6, 30, 0, 0, ZoneOffset.UTC)
        assertEquals(30 * 60_000L, NewsRefreshPlan.delayMs(at, 7))
        assertEquals((24 * 60 - 30) * 60_000L, NewsRefreshPlan.delayMs(at, 6))
    }

    @Test
    fun aFolderIsKeptWithTheSourceAndTheListCanHoldTheDefaultsAndMore() {
        val list = listOf(NewsSourceDef("a", "A", NewsSources.GOOGLE_TOP), NewsSourceDef("c", "Blog", NewsSources.CUSTOM, "https://b.example.com/f"))
        val sorted = NewsSourceList.inFolder(NewsSourceList.inFolder(list, "c", "  Local   news "), "a", "")
        assertEquals("Local news", sorted[1].folder)
        assertEquals(listOf("Local news"), NewsSourceList.folders(sorted))
        assertEquals(sorted, NewsSourceList.decode(NewsSourceList.encode(sorted)))
        assertTrue(NewsSourceList.MAX >= 17 + 9)
    }

    @Test
    fun theNoteHasTheSourceTheCleanLinkAndTheStartOfTheArticle() {
        val body = ReadableText.encode(listOf(ReadBlock.Para("The first paragraph. ".repeat(40))))
        val text = NewsSend.noteText(news("T", "ANSA", 1L, "https://e.com/a?utm_source=x", body))
        val parts = text.split("\n\n")
        assertEquals("ANSA", parts[0])
        assertEquals("https://e.com/a", parts[1])
        assertTrue(parts[2].startsWith("The first paragraph.") && parts[2].length <= 280)
        assertEquals("https://e.com/a", NewsSend.noteText(news("T", "", 1L, "https://e.com/a")))
    }
}

private class StubConn(url: URL, private val code: Int, private val body: String = "") : HttpURLConnection(url) {
    override fun connect() {}
    override fun disconnect() {}
    override fun usingProxy() = false
    override fun getResponseCode() = code
    override fun getInputStream() = body.toByteArray().inputStream()
}

private val FEED_XML = """<?xml version="1.0"?><rss version="2.0"><channel><title>F</title>
    <item><title>One</title><link>https://example.com/1</link></item></channel></rss>"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NewsHubMoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val source = NewsSourceDef("c1", "Feed", NewsSources.CUSTOM, "https://feed.example.com/rss.xml")
    private fun hub(code: Int = 200, body: String = FEED_XML) = NewsHub(context) { StubConn(it, code, body) }

    @Test
    fun theHealthOfASourceSaysWhenItWorkedAndWhyItFailed() {
        assertEquals(0L, hub().health("c1").okAt)
        hub().load(source, now = 5_000)
        assertEquals(5_000L, hub().health("c1").okAt)
        assertNull(hub().health("c1").failure)
        assertTrue(hub(code = 500).load(source, now = 9_000) is NewsResult.Failed)
        val h = hub().health("c1")
        assertEquals(5_000L, h.okAt)
        assertEquals(NewsFailure.Http, h.failure)
        assertEquals(500, h.code)
        hub().forget("c1")
        assertEquals(0L, hub().health("c1").okAt)
    }

    @Test
    fun newOptionsAreOffWhereTheyCostDataOrShowSomethingAndSurviveSaving() {
        val d = NewsOpts()
        assertFalse(d.offlineSaved || d.bgRefresh || d.imagesUnmetered || d.tileCount || d.unreadOnly || d.readSerif)
        assertEquals("", d.muted)
        val h = hub()
        h.options = d.copy(muted = "a\nb", offlineSaved = true, readPaper = 2, readLeading = 130, bgRefresh = true, bgHour = 22, allOrder = 1, allPerSource = 5, tileCount = true)
        val back = hub().options
        assertEquals(listOf("a", "b"), NewsFilter.words(back.muted))
        assertTrue(back.offlineSaved && back.bgRefresh && back.tileCount)
        assertEquals(listOf(2, 130, 22, 1, 5), listOf(back.readPaper, back.readLeading, back.bgHour, back.allOrder, back.allPerSource))
        h.options = d.copy(readPaper = 9)
        assertEquals(0, hub().options.readPaper)
    }

    @Test
    fun markAllReadAndSavedSearchesAreKept() {
        val h = hub()
        h.setRead("old", true)
        assertEquals(setOf("old", "x", "y"), h.setReadAll(listOf("x", "y", "old")))
        assertEquals(emptyList<String>(), h.topics())
        h.setTopics(listOf("Mappe libere", "F-Droid", "Mappe libere"))
        assertEquals(listOf("Mappe libere", "F-Droid"), hub().topics())
        h.setTopics((1..20).map { "t$it" })
        assertEquals(NewsHub.MAX_TOPICS, hub().topics().size)
    }

    @Test
    fun aSavedTextIsReadWithNoNetworkAndGoesWhenTheHeadlineIsUnsaved() {
        val story = "The council met on Tuesday evening and, after a long debate about the new bus lines, voted to keep the night service running until the end of the year. ".repeat(3)
        val page = "<html><body><article><p>$story</p><p>Second paragraph.</p></article></body></html>"
        val item = news("A story", "ANSA", 1L, "https://news.example.com/a")
        val h = hub(body = page)
        h.toggleSaved(item)
        assertNull(h.keptArticle(item.link))
        assertTrue(h.keepArticle(item))
        assertNotNull(h.keptArticle(item.link))
        // Offline: the network is gone, the kept text still opens.
        val offline = NewsHub(context) { throw java.io.IOException("down") }
        assertTrue(offline.article(item) is ReadResult.Ok)
        h.toggleSaved(item)
        assertNull(h.keptArticle(item.link))
        assertTrue(NewsHub(context) { throw java.io.IOException("down") }.article(item) is ReadResult.Failed)
    }

    @Test
    fun theTileGetsNoMutedHeadlinesAndTheNumberOfNewOnesOnlyWhenAsked() {
        val h = hub()
        h.load(source, now = 1)
        val more = FEED_XML.replace("</channel>", "<item><title>Two</title><link>https://example.com/2</link></item><item><title>Sport news</title><link>https://example.com/3</link></item></channel>")
        hub(body = more).load(source, now = 2)
        h.tileSource = "c1"
        val data = NewsData("F", listOf(news("One", link = "https://example.com/1"), news("Two", link = "https://example.com/2"), news("Sport news", link = "https://example.com/3")), 2, "k")
        assertEquals(3, NewsHub.tileLook(context, data).first.size)
        assertEquals(0, NewsHub.tileLook(context, data).second)
        h.options = h.options.copy(muted = "sport", tileCount = true)
        val (shown, fresh) = NewsHub.tileLook(context, data)
        assertEquals(listOf("One", "Two"), shown.map { it.title })
        assertEquals(1, fresh)
    }
}
