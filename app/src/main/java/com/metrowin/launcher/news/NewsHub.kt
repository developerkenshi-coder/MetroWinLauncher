package com.metrowin.launcher.news

import com.metrowin.launcher.data.Prefs
import android.content.Context
import androidx.core.content.edit
import com.metrowin.launcher.data.NewsCodec
import com.metrowin.launcher.data.NewsData
import com.metrowin.launcher.data.NewsEdition
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.NewsSources
import com.metrowin.launcher.data.Feeds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * A place the news are read from: a [code] of [NewsSources] (Google News top stories or one of its topics) or a feed at [url]
 * (RSS or Atom). [name] is what the page is called.
 */
data class NewsSourceDef(val id: String, val name: String, val code: String, val url: String = "", /** The folder the source is in ("" for none): a folder is a page of the headlines of its sources. */ val folder: String = "")

/** Feeds that are offered to add with a touch. The address is the one the publisher gives for its own feed. */
object NewsPresets {
    val feeds: List<NewsSourceDef> = listOf(
        NewsSourceDef("preset:bbc", "BBC News", NewsSources.CUSTOM, "https://feeds.bbci.co.uk/news/world/rss.xml"),
        NewsSourceDef("preset:guardian", "The Guardian", NewsSources.CUSTOM, "https://www.theguardian.com/world/rss"),
        NewsSourceDef("preset:ansa", "ANSA", NewsSources.CUSTOM, "https://www.ansa.it/sito/ansait_rss.xml"),
        NewsSourceDef("preset:ilpost", "Il Post", NewsSources.CUSTOM, "https://www.ilpost.it/feed/"),
        NewsSourceDef("preset:lemonde", "Le Monde", NewsSources.CUSTOM, "https://www.lemonde.fr/rss/une.xml"),
        NewsSourceDef("preset:spiegel", "DER SPIEGEL", NewsSources.CUSTOM, "https://www.spiegel.de/schlagzeilen/index.rss"),
        NewsSourceDef("preset:elpais", "EL PAÍS", NewsSources.CUSTOM, "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada"),
        NewsSourceDef("preset:ars", "Ars Technica", NewsSources.CUSTOM, "https://feeds.arstechnica.com/arstechnica/index"),
        NewsSourceDef("preset:hn", "Hacker News", NewsSources.CUSTOM, "https://hnrss.org/frontpage"),
        NewsSourceDef("preset:npr", "NPR News", NewsSources.CUSTOM, "https://feeds.npr.org/1001/rss.xml"),
        NewsSourceDef("preset:tagesschau", "tagesschau", NewsSources.CUSTOM, "https://www.tagesschau.de/index~rss2.xml"),
        NewsSourceDef("preset:france24", "France 24", NewsSources.CUSTOM, "https://www.france24.com/fr/rss"),
        NewsSourceDef("preset:lefigaro", "Le Figaro", NewsSources.CUSTOM, "https://www.lefigaro.fr/rss/figaro_actualites.xml"),
        NewsSourceDef("preset:corriere", "Corriere della Sera", NewsSources.CUSTOM, "https://xml2.corriereobjects.it/rss/homepage.xml"),
        NewsSourceDef("preset:repubblica", "la Repubblica", NewsSources.CUSTOM, "https://www.repubblica.it/rss/homepage/rss2.0.xml"),
        NewsSourceDef("preset:publico", "Público", NewsSources.CUSTOM, "https://feeds.feedburner.com/PublicoRSS"),
        NewsSourceDef("preset:folha", "Folha de S.Paulo", NewsSources.CUSTOM, "https://feeds.folha.uol.com.br/emcimadahora/rss091.xml"),
        NewsSourceDef("preset:dw", "Deutsche Welle", NewsSources.CUSTOM, "https://rss.dw.com/rdf/rss-en-all"),
    )

    /** The countries a preset is from; a preset that is not here is for everyone. */
    private val regions = mapOf(
        "preset:bbc" to "GB", "preset:guardian" to "GB", "preset:ansa" to "IT", "preset:ilpost" to "IT", "preset:corriere" to "IT", "preset:repubblica" to "IT",
        "preset:lemonde" to "FR", "preset:france24" to "FR", "preset:lefigaro" to "FR", "preset:spiegel" to "DE", "preset:tagesschau" to "DE",
        "preset:elpais" to "ES", "preset:publico" to "PT", "preset:folha" to "BR", "preset:npr" to "US",
    )

    /** [feeds] with the ones of [country] (an ISO code such as "IT") first, the rest in their order. */
    fun ordered(country: String): List<NewsSourceDef> {
        val here = country.uppercase(Locale.ROOT)
        return feeds.sortedBy { if (regions[it.id] == here) 0 else 1 }
    }
}

/** The sources of the news app, and what is done with a list of them. Pure, so it is tested with words. */
object NewsSourceList {
    const val MAX = 40
    const val MAX_FOLDER = 30

    fun googleTop(): NewsSourceDef = NewsSourceDef("google", "Google News", NewsSources.GOOGLE_TOP)

    fun ansa(): NewsSourceDef = NewsPresets.feeds.first { it.id == "preset:ansa" }

    /** [list] with ANSA right after Google News, for the lists saved before ANSA was a default; unchanged when it is there or the list is full. */
    fun withAnsa(list: List<NewsSourceDef>): List<NewsSourceDef> {
        val ansa = ansa()
        if (list.size >= MAX || list.any { it.id == ansa.id || it.url == ansa.url }) return list
        val at = list.indexOfFirst { it.id == googleTop().id } + 1
        return list.take(at) + ansa + list.drop(at)
    }

    fun googleTopic(topic: String, name: String): NewsSourceDef = NewsSourceDef("google:$topic", name, NewsSources.topic(topic))

    /**
     * The list the app starts with: Google News, ANSA, and the source the News tile was set to in the settings before this app took the choice
     * ([legacyCode] and [legacyUrl]), so nothing the user chose is lost.
     */
    fun initial(legacyCode: String, legacyUrl: String, topicName: (String) -> String): List<NewsSourceDef> {
        val list = arrayListOf(googleTop(), ansa())
        val code = NewsSources.normalize(legacyCode)
        NewsSources.topicOf(code)?.let { list += googleTopic(it, topicName(it)) }
        if (code == NewsSources.CUSTOM) NewsSources.customUrl(legacyUrl)?.let { url -> list += NewsSourceDef("custom:" + url.hashCode(), java.net.URI(url).host.removePrefix("www."), NewsSources.CUSTOM, url) }
        return list
    }

    /** [list] with a feed of the user's, or null when [url] is not a good address (see [NewsSources.customUrl]), it is already there or the list is full. */
    fun addFeed(list: List<NewsSourceDef>, name: String, url: String): List<NewsSourceDef>? {
        val good = NewsSources.customUrl(url) ?: return null
        if (list.size >= MAX || list.any { it.url.equals(good, ignoreCase = true) }) return null
        val label = name.trim().take(40).ifEmpty { java.net.URI(good).host.removePrefix("www.") }
        return list + NewsSourceDef("custom:" + UUID.randomUUID(), label, NewsSources.CUSTOM, good)
    }

    fun add(list: List<NewsSourceDef>, source: NewsSourceDef): List<NewsSourceDef> =
        if (list.size >= MAX || list.any { it.id == source.id || (source.url.isNotEmpty() && it.url == source.url) }) list else list + source

    /** [list] with the source [id] in [folder] (blank: out of any folder). */
    fun inFolder(list: List<NewsSourceDef>, id: String, folder: String): List<NewsSourceDef> =
        list.map { if (it.id == id) it.copy(folder = folder.replace(Regex("\\s+"), " ").trim().take(MAX_FOLDER)) else it }

    /** The folders of [list] in the order of their first source. */
    fun folders(list: List<NewsSourceDef>): List<String> = list.map { it.folder }.filter { it.isNotEmpty() }.distinct()

    /** Without [id]; the list is never left empty (Google News stays when it would be). */
    fun remove(list: List<NewsSourceDef>, id: String): List<NewsSourceDef> = list.filter { it.id != id }.ifEmpty { listOf(googleTop()) }

    /** [list] with the source at [from] moved by [by] places (-1 up, 1 down); unchanged when it would leave the list. */
    fun move(list: List<NewsSourceDef>, from: Int, by: Int): List<NewsSourceDef> {
        val to = from + by
        if (from !in list.indices || to !in list.indices) return list
        return list.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    fun encode(list: List<NewsSourceDef>): String = JSONArray().also { array ->
        list.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("code", it.code).put("url", it.url).put("folder", it.folder)) }
    }.toString()

    fun decode(json: String?): List<NewsSourceDef> = runCatching {
        val array = JSONArray(json ?: return emptyList())
        (0 until minOf(array.length(), MAX)).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val code = NewsSources.normalize(o.optString("code"))
                val url = o.optString("url")
                if (code == NewsSources.CUSTOM && NewsSources.customUrl(url) == null) return@runCatching null
                NewsSourceDef(o.getString("id").take(80), o.getString("name").take(40), code, if (code == NewsSources.CUSTOM) url else "", o.optString("folder").take(MAX_FOLDER))
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}

/** The options of the news app. Everything that reaches the network, costs data, or keeps a trace of what was read starts off, except the pictures (on, as a news page without them looks empty). */
data class NewsOpts(
    /** Fetch and show the pictures of the headlines (each one is a request to the site that has it). On unless the user turns it off. */
    val images: Boolean = true,
    /** Follow a redirect of a feed to another public site (a CDN), not only to the same host. */
    val anySite: Boolean = false,
    /** Read the feeds by themselves only on a connection that is not metered; the refresh button still reads. */
    val unmeteredOnly: Boolean = false,
    /** Keep up to [Feeds.MAX_ITEMS_MORE] headlines of a source instead of [Feeds.MAX_ITEMS]. */
    val moreHeadlines: Boolean = false,
    /** Let "find the feed" read a web page to look for the feed it offers. */
    val discover: Boolean = false,
    /** Remember which headlines were opened, and show them fainter. */
    val trackRead: Boolean = false,
    /** Mark the headlines that came with the last update. */
    val markNew: Boolean = true,
    /** A line with the day between headlines of different days. */
    val days: Boolean = true,
    /** Closer rows and no pictures. */
    val compact: Boolean = false,
    /** Pictures a little darker on a dark theme. */
    val dimImages: Boolean = false,
    /** A last page with the headlines of every source together. */
    val allPage: Boolean = false,
    /** A touch on a headline opens the article in a reading page of the app (text and main pictures, no ads) instead of the browser. */
    val readMode: Boolean = true,
    /** The size of the text of the reading page in percent; one of [READ_SIZES]. */
    val readPercent: Int = 100,
    /** The size of the text in percent of the usual one. */
    val textPercent: Int = 100,
    /** How long a source is considered up to date, in minutes. */
    val freshMinutes: Int = 15,
    /** Words whose headlines are hidden (one a line), in the lists and on the tile. */
    val muted: String = "",
    /** Only the headlines not read yet (needs [trackRead]). */
    val unreadOnly: Boolean = false,
    /** Keep the text and the main pictures of a saved headline, to read it with no network. Costs data when saving, so off. */
    val offlineSaved: Boolean = false,
    /** The pictures only on a connection that is not metered (the feeds follow [unmeteredOnly]). */
    val imagesUnmetered: Boolean = false,
    /** The face of the reading page: serif letters. */
    val readSerif: Boolean = false,
    /** The space between the lines of the reading page in percent; one of [LEADINGS]. */
    val readLeading: Int = 100,
    /** The paper of the reading page (see [NewsLook.PAPERS]). */
    val readPaper: Int = 0,
    /** The paper only in the evening (from 20 to 7 o'clock). */
    val readEvening: Boolean = false,
    /** Read the sources by themselves once a day at [bgHour], on a connection that is not metered and with the battery not low. Off. */
    val bgRefresh: Boolean = false,
    val bgHour: Int = 7,
    /** The number of new headlines on the tile. */
    val tileCount: Boolean = false,
    /** The page of all the sources: 0 newest first, 1 source after source. */
    val allOrder: Int = 0,
    /** At most this many headlines of each source in the page of all of them (0: no limit). */
    val allPerSource: Int = 0,
) {
    val max get() = if (moreHeadlines) Feeds.MAX_ITEMS_MORE else Feeds.MAX_ITEMS
    val freshMs get() = freshMinutes * 60_000L
    val scale get() = textPercent / 100f

    /** The reading size [by] steps further (negative: smaller) along [READ_SIZES], stopping at the ends. */
    fun readStep(by: Int): Int = READ_SIZES[(READ_SIZES.indexOf(readPercent).takeIf { it >= 0 } ?: READ_SIZES.indexOf(100)).plus(by).coerceIn(0, READ_SIZES.lastIndex)]

    companion object {
        val TEXT_SIZES = listOf(90, 100, 120, 140)
        val READ_SIZES = listOf(80, 90, 100, 110, 120, 140, 160, 180, 200)
        val FRESH_MINUTES = listOf(5, 15, 30, 60)
        val LEADINGS = listOf(100, 115, 130)
        val PER_SOURCE = listOf(0, 3, 5, 10)
    }
}

/** What a [NewsHub.article] came to: the text to show, a page with no article that can be shown (open it in the browser), or no answer ([Failed]: offline or an HTTP error, worth a retry). */
sealed interface ReadResult {
    class Ok(val blocks: List<ReadBlock>) : ReadResult

    data object Empty : ReadResult

    class Failed(val why: NewsFailure, val code: Int = 0) : ReadResult
}

/** When a source last worked ([okAt], 0 if never) and why its last try did not ([failure], null if it did). */
data class SourceHealth(val okAt: Long, val failure: NewsFailure?, val code: Int = 0)

/** What a [NewsHub.load] came to. */
sealed interface NewsResult {
    /** [data] is current; [changed] is false when the server said nothing is new. */
    class Ok(val data: NewsData, val changed: Boolean = true) : NewsResult

    class Failed(val why: NewsFailure, val code: Int = 0) : NewsResult
}

/**
 * What the news app keeps: its sources, the headlines of each (in a file apiece, so a page opens at once, offline too), what was read and
 * saved, its options, and the source of the News tile of Start, which the settings used to hold.
 */
class NewsHub(private val context: Context, private val open: (java.net.URL) -> java.net.HttpURLConnection = NewsHttp.default) {
    private val prefs = Prefs.open(context, Prefs.NEWS)
    private val dir = File(context.filesDir, "news")

    init { NewsUsage.attach(context) }

    fun sources(legacyCode: String, legacyUrl: String, topicName: (String) -> String): List<NewsSourceDef> {
        val saved = NewsSourceList.decode(prefs.getString(KEY_SOURCES, null))
        // ANSA is offered once to a list saved before it was a default; removing it later sticks.
        if (saved.isNotEmpty() && prefs.getBoolean(KEY_ANSA, false)) return saved.also { prune(it) }
        val list = if (saved.isEmpty()) NewsSourceList.initial(legacyCode, legacyUrl, topicName) else NewsSourceList.withAnsa(saved)
        prefs.edit { putBoolean(KEY_ANSA, true) }
        return list.also { saveSources(it); prune(it) }
    }

    fun saveSources(list: List<NewsSourceDef>) = prefs.edit { putString(KEY_SOURCES, NewsSourceList.encode(list)) }

    private fun file(id: String) = File(dir, "d-" + NewsImages.key(id) + ".json")

    /** The kept headlines of [id]: its file, or (for a copy kept before they had files) the old preference, which is moved to a file. */
    fun cached(id: String): NewsData? {
        val f = file(id)
        if (f.exists()) return NewsCodec.decode(runCatching { f.readText() }.getOrNull())
        val old = prefs.getString("data:$id", null) ?: return null
        return NewsCodec.decode(old)?.also { if (write(f, NewsCodec.encode(it))) prefs.edit { remove("data:$id") } }
    }

    /** Writes [text] to [target] whole or not at all. */
    private fun write(target: File, text: String): Boolean = runCatching {
        dir.mkdirs()
        val temporary = File(dir, target.name + ".part")
        temporary.writeText(text)
        temporary.renameTo(target)
    }.getOrDefault(false)

    /** Throws away the kept headlines of the sources that are no longer in [keep], and the preferences of the old format. */
    private fun prune(keep: List<NewsSourceDef>) {
        val names = keep.map { file(it.id).name }.toSet()
        dir.listFiles { f -> f.name.startsWith("d-") }.orEmpty().filter { it.name !in names }.forEach { it.delete() }
        val ids = keep.map { it.id }.toSet()
        val stale = prefs.all.keys.filter { k -> listOf("data:", "http:", "new:", "ok:", "err:", "seen:").any { k.startsWith(it) } && k.substringAfter(':') !in ids }
        if (stale.isNotEmpty()) prefs.edit { stale.forEach { remove(it) } }
    }

    /**
     * Blocking, call it off the main thread. The headlines of [source] brought up to date: the server is asked only whether they changed
     * when it said how to ask before. [force] is the user pressing refresh: it goes on even when only unmetered connections are allowed.
     */
    fun load(source: NewsSourceDef, now: Long = System.currentTimeMillis(), force: Boolean = false): NewsResult =
        read(source, now, force).also { result -> remember(source.id, result, now) }

    /** What the last reading of [id] came to: when it last worked, and why the last try did not (null when it did). */
    fun health(id: String): SourceHealth {
        val failure = prefs.getString("err:$id", null)?.let { it.substringBefore(':') to it.substringAfter(':', "0").toIntOrNull() }
            ?.let { (name, code) -> NewsFailure.entries.firstOrNull { it.name == name }?.let { it to (code ?: 0) } }
        return SourceHealth(prefs.getLong("ok:$id", 0L), failure?.first, failure?.second ?: 0)
    }

    // A choice of the user (reading on a metered line is off) is not a fault of the feed.
    private fun remember(id: String, result: NewsResult, now: Long) = prefs.edit {
        when {
            result is NewsResult.Ok -> { putLong("ok:$id", now); remove("err:$id") }
            result is NewsResult.Failed && result.why != NewsFailure.Metered -> putString("err:$id", "${result.why.name}:${result.code}")
        }
    }

    private fun read(source: NewsSourceDef, now: Long, force: Boolean): NewsResult {
        val opts = options
        if (opts.unmeteredOnly && !force && metered()) return NewsResult.Failed(NewsFailure.Metered)
        val edition = NewsEdition.of(Locale.getDefault())
        val url = NewsSources.url(source.code, source.url, edition) ?: return NewsResult.Failed(NewsFailure.Address)
        val key = NewsSources.key(source.code, source.url, edition)
        val kept = cached(source.id)?.takeIf { it.sourceKey == key }
        val (etag, modified) = if (kept == null) "" to "" else prefs.getString("http:${source.id}", "").orEmpty().let { it.substringBefore('\n') to it.substringAfter('\n', "") }
        return when (val reply = NewsHttp.get(url, NewsSources.hosts(url), opts.anySite, etag, modified, maxBytes = NewsHttp.FEED_BYTES, open = open, truncate = true)) {
            NewsReply.NotModified ->
                if (kept == null) NewsResult.Failed(NewsFailure.Http, 304)
                else kept.copy(fetchedAt = now).let { write(file(source.id), NewsCodec.encode(it)); NewsResult.Ok(it, changed = false) }
            NewsReply.Offline -> NewsResult.Failed(NewsFailure.Offline)
            NewsReply.Blocked -> NewsResult.Failed(NewsFailure.Blocked)
            NewsReply.TooBig -> NewsResult.Failed(NewsFailure.TooBig)
            is NewsReply.Http -> NewsResult.Failed(NewsFailure.Http, reply.code)
            is NewsReply.Body -> {
                // A feed cut at the limit is closed after its last whole item; one with no whole item in the first megabyte is too big.
                val text = if (reply.cut) Feeds.closeAtLastItem(reply.text) ?: return NewsResult.Failed(NewsFailure.TooBig) else reply.text
                val feed = Feeds.parse(text, opts.max, opts.readMode) ?: return NewsResult.Failed(NewsFailure.Parse)
                val data = NewsData(feed.title, feed.items, now, key)
                val before = kept?.items?.map { it.link }?.toSet()
                prefs.edit {
                    putString("http:${source.id}", reply.etag + "\n" + reply.modified)
                    // What the update brought that was not there before; on the very first read nothing is "new".
                    if (before != null) putStringSet("new:${source.id}", data.items.map { it.link }.filter { it !in before }.toSet())
                }
                write(file(source.id), NewsCodec.encode(data))
                NewsResult.Ok(data)
            }
        }
    }

    /**
     * Blocking, call it off the main thread. The article of [item] for the reading page: what the feed carried, else the page itself, read
     * once, only because the user chose this headline, over the same safe network as the feeds (https only, a small answer, redirects with rules).
     * Nothing in the page is run, and its pictures are not fetched here.
     */
    fun article(item: NewsItem): ReadResult {
        keptArticle(item.link)?.let { return ReadResult.Ok(it) }
        if (item.body.isNotEmpty()) ReadableText.decodeStored(item.body).takeIf { it.isNotEmpty() }?.let { return ReadResult.Ok(it) }
        val link = (if (item.link.startsWith("http://", true)) "https://" + item.link.substring(7) else item.link)
        // A feed decides this address, not the user: only a public host (never a number or a name of the local network).
        if (!NewsHttp.isPublicHost(runCatching { java.net.URI(link).host }.getOrNull().orEmpty())) return ReadResult.Empty
        val reply = NewsHttp.get(link, NewsSources.hosts(link), options.anySite, maxBytes = ARTICLE_BYTES, open = open)
        return when (reply) {
            is NewsReply.Body -> ReadableText.extract(reply.text, link)?.let { ReadResult.Ok(it) } ?: ReadResult.Empty
            NewsReply.Offline -> ReadResult.Failed(NewsFailure.Offline)
            // A redirect to somewhere else, or a page too big: not readable here, the browser can open it.
            NewsReply.Blocked, NewsReply.NotModified, NewsReply.TooBig -> ReadResult.Empty
            is NewsReply.Http -> ReadResult.Failed(NewsFailure.Http, reply.code)
        }
    }

    /** The links of [id] that the last update brought. */
    fun fresh(id: String): Set<String> = prefs.getStringSet("new:$id", null).orEmpty()

    @Suppress("DEPRECATION")
    private fun metered(): Boolean = newsMetered(context)

    /** The sources as they are kept, without the first-run setup (for the work in the background). */
    fun keptSources(): List<NewsSourceDef> = NewsSourceList.decode(prefs.getString(KEY_SOURCES, null))

    fun forget(id: String) {
        file(id).delete()
        prefs.edit { remove("data:$id"); remove("http:$id"); remove("new:$id"); remove("ok:$id"); remove("err:$id"); remove("seen:$id"); putStringSet(KEY_NOTIFY, notifyIds() - id) }
    }

    // --- the sources whose new articles are notified

    /** The ids of the sources whose new articles the reading in the background tells about with a notification. None until the user picks one. */
    fun notifyIds(): Set<String> = prefs.getStringSet(KEY_NOTIFY, null).orEmpty()

    /** Starts or stops the notices for [id]. Starting marks what is kept now as already seen, so the first notice is about what comes after the touch. */
    fun setNotify(id: String, on: Boolean) {
        prefs.edit { putStringSet(KEY_NOTIFY, if (on) notifyIds() + id else notifyIds() - id) }
        if (on && noticed(id) == null) cached(id)?.let { setNoticed(id, it.items.map { item -> item.link }.toSet()) }
    }

    /** The links the last check of [id] saw; null when there was none. */
    fun noticed(id: String): Set<String>? = prefs.getStringSet("seen:$id", null)

    fun setNoticed(id: String, links: Set<String>) = prefs.edit { putStringSet("seen:$id", links) }

    // --- what was read and what is saved for later

    private val readFile get() = File(dir, "read.json")
    private val savedFile get() = File(dir, "saved.json")

    /** The links opened, newest last (at most [MAX_READ]). */
    @Synchronized
    fun readLinks(): Set<String> = runCatching { JSONArray(readFile.readText()).let { a -> LinkedHashSet<String>().also { s -> for (i in 0 until a.length()) s += a.getString(i) } } }.getOrDefault(linkedSetOf())

    @Synchronized
    fun setRead(link: String, read: Boolean): Set<String> {
        val next = LinkedHashSet(readLinks()).also { if (read) { it.remove(link); it.add(link) } else it.remove(link) }
        val kept = next.toList().takeLast(MAX_READ)
        write(readFile, JSONArray(kept).toString())
        return kept.toSet()
    }

    /** Marks every one of [links] as read; the set after. */
    @Synchronized
    fun setReadAll(links: Collection<String>): Set<String> {
        val kept = (LinkedHashSet(readLinks()).also { it.removeAll(links.toSet()); it.addAll(links) }).toList().takeLast(MAX_READ)
        write(readFile, JSONArray(kept).toString())
        return kept.toSet()
    }

    @Synchronized
    fun saved(): List<NewsItem> = NewsCodec.decode(runCatching { savedFile.readText() }.getOrNull())?.items.orEmpty()

    /** Saves [item] for later, or takes it off the saved ones when it is there; the list after (at most [Feeds.KEPT]). */
    @Synchronized
    fun toggleSaved(item: NewsItem): List<NewsItem> {
        val list = saved()
        val next = if (list.any { it.link == item.link }) list.filter { it.link != item.link } else (listOf(item) + list).take(Feeds.KEPT)
        write(savedFile, NewsCodec.encode(NewsData("saved", next, 0L, "saved")))
        dropArticles(next)
        return next
    }

    // --- the text of the saved headlines, kept to read with no network

    private val articleDir get() = File(dir, "saved-articles")
    private fun articleFile(link: String) = File(articleDir, NewsImages.key(link) + ".txt")

    /** The kept text of the saved headline at [link], or null. */
    fun keptArticle(link: String): List<ReadBlock>? =
        runCatching { articleFile(link).takeIf { it.exists() }?.readText() }.getOrNull()?.let(ReadableText::decodeStored)?.takeIf { it.isNotEmpty() }

    /**
     * Blocking, off the main thread. Keeps the text of [item] (read now, or what is in the feed) and, with [images], its main pictures (into
     * the cache of pictures, which can drop them later); the folder of kept texts holds at most [MAX_ARTICLES_BYTES], the oldest go first.
     * False when there was no text to keep.
     */
    fun keepArticle(item: NewsItem, images: NewsPictures? = null): Boolean {
        val blocks = (article(item) as? ReadResult.Ok)?.blocks ?: return false
        val text = ReadableText.encode(blocks, MAX_KEPT_TEXT).ifEmpty { return false }
        articleDir.mkdirs()
        val target = articleFile(item.link)
        val part = File(articleDir, target.name + ".part")
        if (!runCatching { part.writeText(text); part.renameTo(target) }.getOrDefault(false)) return false
        blocks.filterIsInstance<ReadBlock.Pic>().take(4).forEach { runCatching { images?.load(it.url, 1080) } }
        var bytes = 0L
        articleDir.listFiles { f -> f.name.endsWith(".txt") }.orEmpty().sortedByDescending { it.lastModified() }.forEach { f ->
            bytes += f.length()
            if (bytes > MAX_ARTICLES_BYTES && f != target) f.delete()
        }
        return true
    }

    /** Throws away the kept texts of what is no longer saved. */
    private fun dropArticles(keep: List<NewsItem>) {
        val names = keep.map { articleFile(it.link).name }.toSet()
        articleDir.listFiles { f -> f.name.endsWith(".txt") }.orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    // --- saved searches

    /** The searches fixed as pages (at most [MAX_TOPICS]). */
    fun topics(): List<String> = NewsFilter.words(prefs.getString("topics", "").orEmpty()).take(MAX_TOPICS)

    fun setTopics(list: List<String>) = prefs.edit { putString("topics", list.take(MAX_TOPICS).joinToString("\n")) }

    // --- options

    var options: NewsOpts
        get() = NewsOptionsStore.load(prefs)
        set(value) = NewsOptionsStore.save(prefs, value)

    /** Whether the pictures of the headlines are fetched and shown. */
    var showImages: Boolean
        get() = options.images
        set(value) { options = options.copy(images = value) }

    /** The id of the source that the News tile of Start shows ("" until the user chooses one). */
    var tileSource: String
        get() = prefs.getString(KEY_TILE, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_TILE, value) }
            NewsTile.set(value)
        }

    companion object {
        private const val KEY_SOURCES = "sources"
        private const val KEY_ANSA = "ansa_offered"
        private const val KEY_TILE = "tile_source"
        private const val KEY_NOTIFY = "notify_sources"
        private const val MAX_READ = 500
        private const val ARTICLE_BYTES = 2_000_000
        private const val MAX_KEPT_TEXT = 60_000
        const val MAX_ARTICLES_BYTES = 3L * 1024 * 1024
        const val MAX_TOPICS = 8

        /**
         * What the News tile of Start shows of [news]: its headlines without the ones with a muted word, and how many of them the last reading in
         * the app found new (0 while the count is off).
         */
        fun tileLook(context: Context, news: NewsData): Pair<List<NewsItem>, Int> {
            val hub = NewsHub(context)
            val opts = hub.options
            val items = NewsFilter.hide(news.items, NewsFilter.words(opts.muted))
            val fresh = if (opts.tileCount) hub.fresh(hub.tileSource) else emptySet()
            return items to items.count { it.link in fresh }
        }

        /** The code and address that the News tile reads, for the source the user chose in the app; null until they choose. */
        fun tileChoice(context: Context): Pair<String, String>? {
            val prefs = Prefs.open(context, Prefs.NEWS)
            val id = prefs.getString(KEY_TILE, "").orEmpty().ifEmpty { return null }
            return NewsSourceList.decode(prefs.getString(KEY_SOURCES, null)).firstOrNull { it.id == id }?.let { it.code to it.url }
        }
    }
}

/** The options as they are kept in the preferences of the app; a value that is not one of the known ones falls back to the usual one. */
object NewsOptionsStore {
    fun load(prefs: android.content.SharedPreferences): NewsOpts {
        val d = NewsOpts()
        return NewsOpts(
            images = prefs.getBoolean("images", d.images),
            anySite = prefs.getBoolean("any_site", d.anySite),
            unmeteredOnly = prefs.getBoolean("unmetered_only", d.unmeteredOnly),
            moreHeadlines = prefs.getBoolean("more_headlines", d.moreHeadlines),
            discover = prefs.getBoolean("discover", d.discover),
            trackRead = prefs.getBoolean("track_read", d.trackRead),
            markNew = prefs.getBoolean("mark_new", d.markNew),
            days = prefs.getBoolean("days", d.days),
            compact = prefs.getBoolean("compact", d.compact),
            dimImages = prefs.getBoolean("dim_images", d.dimImages),
            allPage = prefs.getBoolean("all_page", d.allPage),
            readMode = prefs.getBoolean("read_mode", d.readMode),
            readPercent = prefs.getInt("read_percent", d.readPercent).takeIf { it in NewsOpts.READ_SIZES } ?: d.readPercent,
            textPercent = prefs.getInt("text_percent", d.textPercent).takeIf { it in NewsOpts.TEXT_SIZES } ?: d.textPercent,
            freshMinutes = prefs.getInt("fresh_minutes", d.freshMinutes).takeIf { it in NewsOpts.FRESH_MINUTES } ?: d.freshMinutes,
            muted = prefs.getString("muted", d.muted).orEmpty(),
            unreadOnly = prefs.getBoolean("unread_only", d.unreadOnly),
            offlineSaved = prefs.getBoolean("offline_saved", d.offlineSaved),
            imagesUnmetered = prefs.getBoolean("images_unmetered", d.imagesUnmetered),
            readSerif = prefs.getBoolean("read_serif", d.readSerif),
            readLeading = prefs.getInt("read_leading", d.readLeading).takeIf { it in NewsOpts.LEADINGS } ?: d.readLeading,
            readPaper = prefs.getInt("read_paper", d.readPaper).takeIf { it in NewsLook.PAPERS } ?: d.readPaper,
            readEvening = prefs.getBoolean("read_evening", d.readEvening),
            bgRefresh = prefs.getBoolean("bg_refresh", d.bgRefresh),
            bgHour = prefs.getInt("bg_hour", d.bgHour).takeIf { it in NewsRefreshPlan.HOURS } ?: d.bgHour,
            tileCount = prefs.getBoolean("tile_count", d.tileCount),
            allOrder = prefs.getInt("all_order", d.allOrder).takeIf { it in 0..1 } ?: d.allOrder,
            allPerSource = prefs.getInt("all_per_source", d.allPerSource).takeIf { it in NewsOpts.PER_SOURCE } ?: d.allPerSource,
        )
    }

    fun save(prefs: android.content.SharedPreferences, o: NewsOpts) = prefs.edit {
        putBoolean("images", o.images).putBoolean("any_site", o.anySite).putBoolean("unmetered_only", o.unmeteredOnly)
        putBoolean("more_headlines", o.moreHeadlines).putBoolean("discover", o.discover).putBoolean("track_read", o.trackRead)
        putBoolean("mark_new", o.markNew).putBoolean("days", o.days).putBoolean("compact", o.compact)
        putBoolean("dim_images", o.dimImages).putBoolean("all_page", o.allPage).putBoolean("read_mode", o.readMode).putInt("read_percent", o.readPercent)
        putInt("text_percent", o.textPercent).putInt("fresh_minutes", o.freshMinutes)
        putString("muted", o.muted).putBoolean("unread_only", o.unreadOnly).putBoolean("offline_saved", o.offlineSaved)
        putBoolean("images_unmetered", o.imagesUnmetered).putBoolean("read_serif", o.readSerif).putInt("read_leading", o.readLeading)
        putInt("read_paper", o.readPaper).putBoolean("read_evening", o.readEvening).putBoolean("bg_refresh", o.bgRefresh).putInt("bg_hour", o.bgHour)
        putBoolean("tile_count", o.tileCount).putInt("all_order", o.allOrder).putInt("all_per_source", o.allPerSource)
    }
}

/** A change of the source of the News tile, for the launcher to read the headlines again at once. */
object NewsTile {
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun set(@Suppress("UNUSED_PARAMETER") id: String) { _changes.value += 1 }
}
