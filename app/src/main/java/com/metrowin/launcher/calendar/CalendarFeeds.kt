package com.metrowin.launcher.calendar

import android.content.Context
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.data.HttpReply
import com.metrowin.launcher.data.HttpRequest
import com.metrowin.launcher.news.NewsHttp
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

enum class FeedAdd { Added, Invalid, Full }

/**
 * Calendars the user subscribes to by address (an ICS file on the web, `webcal://` too). Off until the user types an address; each one is read again
 * when the calendar opens and its copy is older than [STALE_MS], and shown over the calendar, read only: nothing is written to the calendars of the phone.
 * shortcut: no alarm in the background (the overlay is seen only in this app, so opening it is the moment to refresh); upgrade if a tile or a reminder must use these events.
 */
object CalendarFeeds {
    const val MAX_FEEDS = 5
    const val MAX_BYTES = 2 * 1024 * 1024
    const val STALE_MS = 6 * 3_600_000L
    private const val ID_BASE = 7_000_000_000_000L
    private const val MAX_STEPS = 5_000
    private const val MAX_PER_EVENT = 500

    /** The https address of what was typed (`webcal://` and `http://` become `https://`), or null when it is not a public https address. */
    fun normalize(input: String): String? {
        val text = input.trim().replace(Regex("^(webcals?|http)://", RegexOption.IGNORE_CASE), "https://")
        if (!text.startsWith("https://", ignoreCase = true) || text.length > 500 || text.any { it.isWhitespace() }) return null
        val url = runCatching { URL(text) }.getOrNull() ?: return null
        return text.takeIf { url.userInfo == null && NewsHttp.isPublicHost(url.host) }
    }

    /** [list] with the address typed in [input] at the end (once), and what became of it. */
    fun add(list: List<String>, input: String): Pair<List<String>, FeedAdd> {
        val url = normalize(input) ?: return list to FeedAdd.Invalid
        if (url in list) return list to FeedAdd.Added
        return if (list.size >= MAX_FEEDS) list to FeedAdd.Full else (list + url) to FeedAdd.Added
    }

    /** The start and end (ms) of each time [event] happens that touches [from, to). A rule the calendar cannot read gives only the first time. */
    fun times(event: IcsEvent, from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Long, Long>> {
        val spec = Rrule.parse(event.rule)
        if (spec == null) return if (event.start < to && event.end > from) listOf(event.start to event.end) else emptyList()
        val z: ZoneId = if (event.allDay) ZoneOffset.UTC else zone
        val first = LocalDateTime.ofInstant(Instant.ofEpochMilli(event.start), z)
        val length = event.end - event.start
        val until = spec.until?.plusDays(1)?.atStartOfDay(z)?.toInstant()?.toEpochMilli() ?: Long.MAX_VALUE
        val out = ArrayList<Pair<Long, Long>>()
        var n = 0
        for (k in 0 until MAX_STEPS) {
            val step = k.toLong() * spec.interval
            val starts = when (spec.freq) {
                "DAILY" -> listOf(first.plusDays(step))
                "WEEKLY" -> first.plusWeeks(step).let { base ->
                    if (spec.days.isEmpty()) listOf(base) else spec.days.sortedBy { it.value }.map { base.minusDays((base.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong()).plusDays((it.value - 1).toLong()) }
                }
                "MONTHLY" -> listOf(first.plusMonths(step))
                else -> listOf(first.plusYears(step))
            }
            for (s in starts) {
                if (s < first) continue
                val ms = s.atZone(z).toInstant().toEpochMilli()
                if (ms >= to || ms >= until) return out
                n++
                if (spec.count > 0 && n > spec.count) return out
                if (ms + length > from) out += ms to ms + length
                if (out.size >= MAX_PER_EVENT) return out
            }
        }
        return out
    }

    /** The read-only entries of [feeds] (name of the calendar, its events) that touch [from, to). */
    fun entries(feeds: List<Pair<String, List<IcsEvent>>>, from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): List<CalEvent> {
        var id = ID_BASE
        return feeds.flatMap { (name, events) ->
            events.flatMap { e -> times(e, from, to, zone).map { (s, end) -> CalEvent(-(++id), 0, e.title, s, end, e.allDay, e.location, e.description, calendarName = name, readOnly = true) } }
        }
    }
}

/** The addresses kept on the phone and the last copy read from each (a file each, in the folder of the app). */
class FeedStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("calendar_feeds", Context.MODE_PRIVATE)
    private val dir = File(app.filesDir, "calendar_feeds")

    fun urls(): List<String> = prefs.getString("urls", "").orEmpty().split('\n').filter { it.isNotBlank() }

    private fun save(list: List<String>) { prefs.edit().putString("urls", list.joinToString("\n")).apply() }

    fun add(input: String): FeedAdd = CalendarFeeds.add(urls(), input).also { (list, _) -> save(list) }.second

    fun remove(url: String) { save(urls() - url); file(url).delete() }

    private fun file(url: String) = File(dir, MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8).joinToString("") { "%02x".format(it) } + ".ics")

    /** Blocking. Reads [url] again and keeps it when it is a calendar: the number of events in it, or null when it could not be read. */
    fun fetch(url: String): Int? {
        val reply = Http.fetch(HttpRequest(url, { NewsHttp.isPublicHost(it.host) }, maxBytes = CalendarFeeds.MAX_BYTES, retries = 1)) as? HttpReply.Body ?: return null
        if (!reply.text.contains("BEGIN:VCALENDAR", ignoreCase = true)) return null
        val events = Ics.parse(reply.text)
        runCatching { dir.mkdirs(); file(url).writeText(reply.text) }
        return events.size
    }

    /** Blocking. The feeds whose copy is missing or older than [CalendarFeeds.STALE_MS] (all with [force]) are read again. True when one changed. */
    fun refresh(force: Boolean = false, now: Long = System.currentTimeMillis()): Boolean =
        urls().filter { force || now - file(it).lastModified() > CalendarFeeds.STALE_MS }.count { fetch(it) != null } > 0

    /** The events of the copies on the phone, with the host as the name of each calendar. */
    fun events(): List<Pair<String, List<IcsEvent>>> = urls().mapNotNull { url ->
        val f = file(url).takeIf { it.isFile } ?: return@mapNotNull null
        runCatching { (URL(url).host to Ics.parse(f.readText())) }.getOrNull()
    }
}
