package com.metrowin.launcher.maps

import android.annotation.SuppressLint

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrowin.launcher.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** An alert of a company as Transitous passes it on (GTFS-RT): the periods are (start, end) in ms, 0 when open. */
internal class NAlert(val header: String, val text: String, val url: String, val effect: String, val comm: List<Pair<Long, Long>>, val impact: List<Pair<Long, Long>>)

/** One departure of a stop with what the answer says of it: the alerts of the stop, the delay, whether it is cancelled. */
internal class NRow(
    val tripId: String, val stopId: String, val stop: String, val importance: Double, val line: String, val head: String, val mode: String, val color: Int,
    val agency: String, val agencyUrl: String, val at: Long, val sched: Long, val realTime: Boolean, val cancelled: Boolean, val alerts: List<NAlert>,
) {
    val delayMin get() = if (realTime && sched > 0) Math.round((at - sched) / 60_000.0).toInt() else 0
}

/** A thing to tell: an alert of a company, the runs cancelled on a line or the runs very late on it. */
internal class NewsItem(
    val kind: Int, val key: String, val title: String, val text: String, val url: String, val lines: List<String>, val color: Int, val agency: String, val agencyUrl: String,
    /** When it starts (ms, 0 when the feed does not say), how many runs, the most minutes late, the stop and the direction where it was seen. */
    val from: Long, val count: Int, val minutes: Int, val stop: String, val head: String, val score: Int,
    /** What the company says the alert does to the service (the GTFS word: NO_SERVICE, DETOUR...), empty for the other kinds. */
    val effect: String = "",
) {
    companion object {
        const val ALERT = 0
        const val CANCELLED = 1
        const val DELAYED = 2
    }
}

/** A line of the city with how it stands: [state] 0 nothing to say, 1 late, 2 alerts, 3 runs cancelled; [live] says the feed gives real times for it. */
internal class NewsLine(val name: String, val color: Int, val mode: String, val agency: String, val runs: Int, val live: Boolean, val cancelled: Int, val delayed: Int, val alerts: Int) {
    val state get() = when { cancelled > 0 -> 3; alerts > 0 -> 2; delayed > 0 -> 1; else -> 0 }
}

/** The sign of a notice (MG84): a strike, works or a detour, a breakdown, runs cancelled or late; the company's own word when it gives one, else the words of the text in the six languages. */
internal object NewsIcon {
    private val STRIKE = listOf("sciopero", "strike", "streik", "huelga", "grève", "greve")
    private val WORKS = listOf("lavori", "works", "bauarbeiten", "baustelle", "obras", "travaux", "deviazione", "detour", "umleitung", "desvío", "déviation", "desvio")
    private val BREAKDOWN = listOf("guasto", "breakdown", "störung", "avería", "panne", "avaria", "incidente", "incident", "unfall", "accident")

    fun of(i: NewsItem): String = when {
        i.kind == NewsItem.CANCELLED -> "cancel"
        i.kind == NewsItem.DELAYED -> "clock"
        else -> {
            val t = (i.title + " " + i.text).lowercase(Locale.ROOT)
            when {
                STRIKE.any { it in t } -> "strike"
                i.effect in setOf("DETOUR", "STOP_MOVED", "MODIFIED_SERVICE") || WORKS.any { it in t } -> "works"
                BREAKDOWN.any { it in t } -> "breakdown"
                i.effect == "NO_SERVICE" -> "cancel"
                i.effect == "SIGNIFICANT_DELAYS" -> "clock"
                else -> "alert"
            }
        }
    }
}

internal class NewsAgency(val name: String, val url: String, val lines: Int)

/** What the page shows: the notices by weight, the lines, the companies; [at] is when it was read, [runs] how many departures it is made of, [capped] that the day's requests ran out. */
internal class NewsDigest(val items: List<NewsItem>, val lines: List<NewsLine>, val agencies: List<NewsAgency>, val at: Long, val runs: Int, val capped: Boolean) {
    val alerts get() = items.count { it.kind == NewsItem.ALERT }
}

/**
 * The news of the lines of a city. Transitous has no news feed: it passes on the alerts the companies publish (only some do), the runs cancelled and the live delays,
 * all inside the answers for the stops. Nothing is made up: with no alert the page says so and points to the site of the company.
 */
internal object News {
    const val BIG_DELAY = 10
    const val SOME_DELAY = 5
    const val RADIUS = 1000
    const val HUBS = 2
    const val MAX_ITEMS = 40
    const val MAX_LINES = 40
    const val FRESH_MS = 5 * 60_000L

    /** Requests of the page and of its check for one day: one visit is up to three, so it is about twenty visits. */
    const val DAY = 60

    private fun at(lat: Double, lon: Double) = String.format(Locale.ROOT, "%.5f,%.5f", lat, lon)

    /** The departures around the middle of the city, with the alerts (one request). */
    fun url(server: String, lat: Double, lon: Double) = "$server/api/v5/stoptimes?center=${at(lat, lon)}&radius=$RADIUS&n=100&withAlerts=true"

    /** The departures of one stop, with its alerts: one of the busiest stops of the first answer. */
    fun hubUrl(server: String, stopId: String) = "${Transit.departuresUrl(server, stopId, 60)}&withAlerts=true"

    private fun periods(a: JSONArray?): List<Pair<Long, Long>> = List(a?.length() ?: 0) { i -> a!!.getJSONObject(i).let { Transit.ms(it.optString("start")) to Transit.ms(it.optString("end")) } }

    private val BREAKS = Regex("(?i)<br\\s*/?>|</p>|</li>|</div>|</h\\d>")
    private val TAGS = Regex("<[^>]*>")
    private val NUMERIC = Regex("&#(\\d{1,5});")
    private val SPACES = Regex("[ \\t\\u00A0\\u2000-\\u200B\\u202F]+")

    /** The text of an alert without its HTML (the companies send paragraphs and line breaks), in lines. */
    fun plain(html: String): String {
        var t = html.replace(BREAKS, "\n").replace(TAGS, "")
        t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
        t = NUMERIC.replace(t) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }
        return t.lines().map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(700)
    }

    private fun alert(o: JSONObject) = NAlert(
        plain(o.optString("headerText")).replace('\n', ' ').take(160), plain(o.optString("descriptionText")), Transit.web(o.optString("url")), o.optString("effect"),
        periods(o.optJSONArray("communicationPeriod")), periods(o.optJSONArray("impactPeriod")),
    )

    /** The departures of an answer of `stoptimes` (null when the text is not one). */
    fun parse(json: String): List<NRow>? = runCatching {
        val a = JSONObject(json).getJSONArray("stopTimes")
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val place = o.getJSONObject("place")
            val live = Transit.ms(place.optString("departure").ifEmpty { place.optString("arrival") })
            val sched = Transit.ms(place.optString("scheduledDeparture").ifEmpty { place.optString("scheduledArrival") })
            val mode = o.optString("mode")
            val al = place.optJSONArray("alerts")
            NRow(
                o.optString("tripId"), place.optString("stopId"), place.optString("name").take(80), place.optDouble("importance", 0.0),
                o.optString("routeShortName").ifBlank { o.optString("displayName") }.take(20), o.optString("headsign").take(60), mode, Transit.colorOf(mode, o.optString("routeColor")),
                o.optString("agencyName").take(60), Transit.web(o.optString("agencyUrl")), if (live > 0) live else sched, if (sched > 0) sched else live, o.optBoolean("realTime"),
                place.optBoolean("cancelled") || o.optBoolean("cancelled") || o.optBoolean("tripCancelled"),
                List(al?.length() ?: 0) { alert(al!!.getJSONObject(it)) }.filter { it.header.isNotBlank() || it.text.isNotBlank() },
            )
        }
    }.getOrNull()

    /** The busiest stops of the rows (by the importance the service gives them), one each, to ask for their departures too. */
    fun hubs(rows: List<NRow>, count: Int = HUBS): List<String> =
        rows.filter { it.stopId.isNotEmpty() }.distinctBy { it.stopId }.sortedByDescending { it.importance }.take(count).map { it.stopId }

    /** Whether the alert is to be shown at [now]: the period it is to be shown in has come and the disruption it tells of has not ended. */
    fun inForce(a: NAlert, now: Long): Boolean {
        fun covers(p: Pair<Long, Long>) = (p.first == 0L || p.first <= now) && (p.second == 0L || p.second >= now)
        if (a.comm.isNotEmpty() && a.comm.none(::covers)) return false
        if (a.impact.isNotEmpty() && a.impact.all { it.second != 0L && it.second < now }) return false
        return true
    }

    /** When the trouble starts: the period of the disruption that holds now, else the first one, else the one of the notice; 0 when the feed says nothing. */
    fun since(a: NAlert, now: Long): Long {
        val list = a.impact.ifEmpty { a.comm }
        return (list.firstOrNull { (it.first == 0L || it.first <= now) && (it.second == 0L || it.second >= now) } ?: list.minByOrNull { it.first })?.first ?: 0L
    }

    private fun effectRank(effect: String) = when (effect) {
        "NO_SERVICE" -> 50
        "SIGNIFICANT_DELAYS" -> 40
        "REDUCED_SERVICE" -> 35
        "DETOUR" -> 30
        "STOP_MOVED" -> 25
        "MODIFIED_SERVICE" -> 20
        "ADDITIONAL_SERVICE", "ACCESSIBILITY_ISSUE" -> 10
        else -> 15
    }

    private fun modeRank(mode: String) = when {
        mode == "SUBWAY" -> 0
        mode == "TRAM" -> 1
        mode.endsWith("RAIL") -> 2
        mode == "FERRY" -> 3
        mode == "BUS" || mode == "COACH" -> 4
        else -> 5
    }

    /** Whether [header] names the [line] as a word ("Bus 38 : ..." names 38, not 3). */
    fun names(header: String, line: String) = line.isNotBlank() && Regex("(?<![\\p{L}\\p{N}])${Regex.escape(line)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(header)

    /** What there is to tell from [rows] (the departures of the stops of the city) at [now]. */
    fun build(all: List<NRow>, now: Long, capped: Boolean = false): NewsDigest {
        val rows = all.distinctBy { listOf(it.tripId, it.stopId, it.sched) }
        val items = ArrayList<NewsItem>()

        // The alerts: one notice for each text, with the lines of the stops where it is attached (the ones its title names, when it names some).
        class Acc(val a: NAlert, val first: NRow, val by: LinkedHashMap<String, NRow>)
        val byText = LinkedHashMap<String, Acc>()
        for (r in rows) for (a in r.alerts) {
            if (!inForce(a, now)) continue
            val acc = byText.getOrPut(a.header + "\u0000" + a.text) { Acc(a, r, LinkedHashMap()) }
            if (r.line.isNotEmpty()) acc.by.putIfAbsent(r.line, r)
        }
        for (acc in byText.values) {
            val carried = acc.by.keys.toList()
            val shown = carried.filter { names(acc.a.header, it) }.ifEmpty { carried }
            // The company, the color and the stop are those of the first line shown (the stop that carries the alert when no line does).
            val lead = shown.firstOrNull()?.let { acc.by[it] } ?: acc.first
            items += NewsItem(
                NewsItem.ALERT, "a" + (acc.a.header + acc.a.text).hashCode(), acc.a.header.ifBlank { acc.a.text.lineSequence().first().take(120) }, acc.a.text.takeIf { it != acc.a.header }.orEmpty(), acc.a.url,
                shown, if (shown.isEmpty()) 0xFF8A8A8A.toInt() else lead.color, lead.agency, lead.agencyUrl, since(acc.a, now), 0, 0, lead.stop, "",
                effectRank(acc.a.effect) + minOf(shown.size, 10), acc.a.effect,
            )
        }

        // The runs cancelled and the ones very late, a notice for each line.
        // Two companies with a line of the same name are two lines (MT75): the notice of each has its own key, the company after the name (the key of a name that is only one's is as it was).
        val twice = rows.filter { it.line.isNotEmpty() }.groupBy { it.line }.filterValues { l -> l.map { it.agency }.distinct().size > 1 }.keys
        fun tail(line: String, agency: String) = if (line in twice) "|$agency" else ""
        rows.filter { it.cancelled && it.line.isNotEmpty() }.groupBy { it.line to it.agency }.forEach { (id, l) ->
            val line = id.first
            val first = l.minBy { it.at }
            items += NewsItem(NewsItem.CANCELLED, "c$line" + tail(line, id.second), "", "", "", listOf(line), first.color, first.agency, first.agencyUrl, first.at, l.size, 0, first.stop, first.head, 45 + minOf(l.size, 5))
        }
        rows.filter { !it.cancelled && it.line.isNotEmpty() && it.delayMin >= BIG_DELAY }.groupBy { it.line to it.agency }.forEach { (id, l) ->
            val line = id.first
            val worst = l.maxBy { it.delayMin }
            items += NewsItem(NewsItem.DELAYED, "d$line" + tail(line, id.second), "", "", "", listOf(line), worst.color, worst.agency, worst.agencyUrl, worst.at, l.size, worst.delayMin, worst.stop, worst.head, 28 + minOf(worst.delayMin / 5, 10))
        }
        val sorted = items.sortedWith(compareByDescending<NewsItem> { it.score }.thenBy { it.key }).take(MAX_ITEMS)

        val lines = rows.filter { it.line.isNotEmpty() }.groupBy { it.line to it.agency }.map { (key, l) ->
            val name = key.first
            NewsLine(
                name, l.first().color, l.first().mode, key.second, l.size, l.any { it.realTime }, l.count { it.cancelled }, l.count { !it.cancelled && it.delayMin >= SOME_DELAY },
                sorted.count { it.kind == NewsItem.ALERT && name in it.lines },
            )
        }.sortedWith(compareBy<NewsLine>({ modeRank(it.mode) }, { -it.runs }, { it.name.length }, { it.name })).take(MAX_LINES)

        val agencies = rows.filter { it.agency.isNotBlank() }.groupBy { it.agency }.map { (name, l) ->
            NewsAgency(name, l.firstOrNull { it.agencyUrl.isNotEmpty() }?.agencyUrl.orEmpty(), l.map { it.line }.filter { it.isNotEmpty() }.distinct().size)
        }.sortedByDescending { it.lines }
        return NewsDigest(sorted, lines, agencies, now, rows.size, capped)
    }

    /** The notices that are new since [seen] and worth a notification: alerts and runs cancelled (a delay of the minute is not). */
    fun fresh(digest: NewsDigest, seen: Set<String>) = digest.items.filter { it.kind != NewsItem.DELAYED && it.key !in seen }
}

/** What loading the news of a city gave: the digest, or null with [capped] (the day's requests are used) or [failed] (the server could not be reached). */
internal class NewsResult(val digest: NewsDigest?, val capped: Boolean, val failed: Boolean)

internal object NewsLoader {
    /**
     * Blocking, off the main thread. One request for the stops around the middle of the city and one more for each of the two busiest stops, so at most three, and
     * every request that is not already kept (answers are kept five minutes) is counted in the day's share.
     */
    fun load(context: Context, store: MapsStore, servers: MapsServers, city: Place, now: Long = System.currentTimeMillis()): NewsResult {
        val server = servers.transit
        val agent = Transit.userAgent(context)
        var capped = false
        fun fetch(url: String): String? {
            if (!Transit.cached(url) && !store.useNews()) { capped = true; return null }
            return Transit.fetch(url, server, agent)
        }
        val first = fetch(News.url(server, city.lat, city.lon))?.let(News::parse)
        if (first == null) return NewsResult(null, capped, !capped)
        val rows = ArrayList(first)
        for (id in News.hubs(first)) {
            if (capped) break
            fetch(News.hubUrl(server, id))?.let(News::parse)?.let { rows += it }
        }
        return NewsResult(News.build(rows, now, capped), capped, false)
    }
}

/** The notification "Alerts of my city": checked when the map opens (nothing runs in the background), at most one a day and only when the phone lets the launcher notify. */
internal object NewsNotice {
    private const val CHANNEL = "maps_news"
    private const val CHECK_EVERY = 6 * 3_600_000L

    /** Blocking. Looks at the news and notifies of what is new; the digest it read, or null when nothing was asked (today's notification done, checked lately, no permission). */
    fun check(context: Context, store: MapsStore, servers: MapsServers, city: Place, now: Long = System.currentTimeMillis()): NewsDigest? {
        val today = now / 86_400_000L
        if (store.newsNoteDay == today || now - store.newsCheckedAt < CHECK_EVERY) return null
        // Without the permission of notifications nothing is asked of the server: there would be no way to tell the user.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return null
        store.newsCheckedAt = now
        val digest = NewsLoader.load(context, store, servers, city, now).digest ?: return null
        val fresh = News.fresh(digest, store.newsSeen)
        store.markNewsSeen(digest.items.map { it.key })
        if (fresh.isNotEmpty()) {
            store.newsNoteDay = today
            show(context, city, fresh)
        }
        return digest
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, city: Place, fresh: List<NewsItem>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.mp12_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 12, Intent(context, MapsActivity::class.java).putExtra(MapsActivity.EXTRA_NEWS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val first = fresh.first().let { it.title.ifBlank { context.getString(R.string.mp12_n_cancelled_short, it.lines.firstOrNull().orEmpty()) } }
        val text = if (fresh.size == 1) first else context.getString(R.string.mp12_note_text, fresh.size, first)
        val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.mp12_note_title, city.name))
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_STATUS).build()
        runCatching { NotificationManagerCompat.from(context).notify(CHANNEL.hashCode(), notification) }
    }
}
