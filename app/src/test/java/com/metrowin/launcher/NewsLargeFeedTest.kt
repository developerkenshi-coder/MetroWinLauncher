package com.metrowin.launcher

import com.metrowin.launcher.data.Feeds
import com.metrowin.launcher.news.NewsHttp
import com.metrowin.launcher.news.NewsReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPOutputStream

/**
 * The blog feed of F-Droid: an Atom feed whose 20 entries carry each post whole (2.4 MB at the time of writing, 330 KB compressed), with its pictures as
 * `/assets/...` paths. The sample is its real start (header, three entries, their text cut short).
 */
class NewsLargeFeedTest {
    private val hosts = setOf("f-droid.org")
    private val address = "https://f-droid.org/feed.xml"
    private val sample = javaClass.getResourceAsStream("/feeds/fdroid-blog-sample.xml")!!.readBytes().toString(Charsets.UTF_8)

    private class Connection(url: URL, private val bytes: ByteArray, private val headers: Map<String, String> = emptyMap()) : HttpURLConnection(url) {
        val sent = HashMap<String, String>()
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getHeaderField(name: String?): String? = headers[name?.lowercase()]
        override fun getInputStream() = bytes.inputStream()
        override fun setRequestProperty(key: String?, value: String?) { sent[key.orEmpty()] = value.orEmpty() }
    }

    /** The sample made as long as the real feed: [count] entries, each padded to about [each] characters of text. */
    private fun big(count: Int, each: Int): String {
        val head = sample.substringBefore("<entry>")
        val entry = "<entry>" + sample.substringAfter("<entry>").substringBefore("</entry>") + "</entry>"
        val pad = "&lt;p&gt;" + "A long paragraph of a post of the blog. ".repeat(each / 40) + "&lt;/p&gt;\n"
        return head + (1..count).joinToString("\n") { n -> entry.replace("<title>F-Droid at Droidcon Uganda 2026</title>", "<title>Post $n</title>").replace("        </content>", pad + "        </content>") } + "\n</feed>\n"
    }

    @Test
    fun aPictureThatIsAPathOnTheSiteIsMadeWholeAgainstThePostThatCarriesIt() {
        val feed = Feeds.parse(sample)!!
        assertEquals(listOf("F-Droid at Droidcon Uganda 2026", "fdroid dot link", "Small batch cleanup"), feed.items.map { it.title })
        assertEquals("https://f-droid.org/assets/droidcon-voulnteers-who-helped-run-the-booth_AjCLNRxJGbtjgN_5x6YHpqO1teQfnOD9OIcCt9Ptlbk=.jpg", feed.items.first().image)
        // The paths a page can start a picture with; one in the clear is still refused.
        val page = "https://f-droid.org/en/2026/12/03/post.html"
        assertEquals("https://f-droid.org/a.jpg", Feeds.absoluteImage("/a.jpg", page))
        assertEquals("https://f-droid.org/en/2026/12/03/a.jpg", Feeds.absoluteImage("a.jpg", page))
        assertEquals("https://cdn.example.org/a.jpg", Feeds.absoluteImage("//cdn.example.org/a.jpg", page))
        assertEquals("https://cdn.example.org/a.jpg", Feeds.absoluteImage("https://cdn.example.org/a.jpg", null))
        assertNull(Feeds.absoluteImage("http://cdn.example.org/a.jpg", page))
        assertNull(Feeds.absoluteImage("/a.jpg", null))
        assertNull(Feeds.absoluteImage("data:image/png;base64,AAAA", page))
    }

    @Test
    fun aFeedLongerThanTheLimitIsCutAfterItsLastWholePostInsteadOfBeingRefused() {
        val xml = big(count = 20, each = 120_000)
        assertTrue("as long as the real feed", xml.length > 2_000_000)
        val reply = NewsHttp.get(address, hosts, maxBytes = NewsHttp.FEED_BYTES, truncate = true, open = { Connection(it, xml.toByteArray()) }) as NewsReply.Body
        assertTrue(reply.cut)
        assertTrue(reply.text.length <= NewsHttp.FEED_BYTES)
        val closed = Feeds.closeAtLastItem(reply.text)!!
        val feed = Feeds.parse(closed)!!
        assertTrue("the first posts are kept: ${feed.items.size}", feed.items.size in 5..19)
        assertEquals("Post 1", feed.items.first().title)
        assertEquals("https://f-droid.org/assets/droidcon-voulnteers-who-helped-run-the-booth_AjCLNRxJGbtjgN_5x6YHpqO1teQfnOD9OIcCt9Ptlbk=.jpg", feed.items.first().image)
        // Without the leave to cut it is still too big, as before.
        assertEquals(NewsReply.TooBig, NewsHttp.get(address, hosts, maxBytes = NewsHttp.FEED_BYTES, open = { Connection(it, xml.toByteArray()) }))
    }

    @Test
    fun aFeedThatFitsIsNotCutAndOneWithoutAWholePostIsNotGuessedAt() {
        val reply = NewsHttp.get(address, hosts, maxBytes = NewsHttp.FEED_BYTES, truncate = true, open = { Connection(it, sample.toByteArray()) }) as NewsReply.Body
        assertFalse(reply.cut)
        assertEquals(3, Feeds.parse(reply.text)!!.items.size)
        assertNull(Feeds.closeAtLastItem(sample.substringBefore("</entry>").take(900)))
        assertNull(Feeds.closeAtLastItem("""{"version":"https://jsonfeed.org/version/1.1","items":["""))
    }

    @Test
    fun theOtherKindsOfFeedAreClosedToo() {
        val rss = "<rss version=\"2.0\"><channel><title>T</title><item><title>A</title><link>https://e.com/a</link></item><item><title>B</title><link>https://e.com/b</link></ite"
        assertEquals(listOf("A"), Feeds.parse(Feeds.closeAtLastItem(rss)!!)!!.items.map { it.title })
        val rdf = "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\" xmlns=\"http://purl.org/rss/1.0/\"><channel><title>T</title></channel><item><title>A</title><link>https://e.com/a</link></item><item><title>B"
        assertEquals(listOf("A"), Feeds.parse(Feeds.closeAtLastItem(rdf)!!)!!.items.map { it.title })
    }

    @Test
    fun aCompressedAnswerIsUndoneAndCountedByWhatItHoldsNotByWhatItWeighs() {
        val xml = big(count = 20, each = 120_000)
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(xml.toByteArray()) } }.toByteArray()
        assertTrue("it travels small: ${packed.size}", packed.size < 400_000)
        var made: Connection? = null
        val reply = NewsHttp.get(address, hosts, maxBytes = NewsHttp.FEED_BYTES, truncate = true, open = { Connection(it, packed, mapOf("content-encoding" to "gzip")).also { c -> made = c } }) as NewsReply.Body
        assertEquals("gzip", made!!.sent["Accept-Encoding"])
        assertTrue(reply.cut)
        assertTrue(Feeds.parse(Feeds.closeAtLastItem(reply.text)!!)!!.items.size >= 5)
    }
}
