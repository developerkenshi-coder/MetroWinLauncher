package com.metrowin.launcher.news

import android.content.SharedPreferences
import androidx.core.content.edit
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.Prefs
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The address of a headline without what a site adds to follow the reader (`utm_*`, `fbclid`, `gclid`...). Pure. */
object NewsLinks {
    private val TRACKERS = setOf("fbclid", "gclid", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid", "yclid", "twclid", "_hsenc", "_hsmi", "ocid", "wt_mc")

    private fun tracker(name: String): Boolean = name.lowercase().let { it.startsWith("utm_") || it in TRACKERS }

    /** [link] without the tracking parameters; the links of Google News stay as they are (they are the address itself). */
    fun clean(link: String): String {
        val host = runCatching { java.net.URI(link).host }.getOrNull().orEmpty().lowercase()
        if (host == "google.com" || host.endsWith(".google.com")) return link
        val q = link.indexOf('?')
        if (q < 0) return link
        val hash = link.indexOf('#', q).let { if (it < 0) link.length else it }
        val kept = link.substring(q + 1, hash).split('&').filter { it.isNotEmpty() && !tracker(it.substringBefore('=')) }
        return link.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + link.substring(hash)
    }
}

/** The words that hide a headline, and the filter of what was read. Pure. */
object NewsFilter {
    const val MAX_WORDS = 50
    private const val MAX_WORD = 30

    /** The words kept in [raw] (one a line), without doubles. */
    fun words(raw: String): List<String> = raw.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_WORDS)

    /** [raw] with [word] added (a comma or a new line in it becomes a space); unchanged when it is empty, there already, or the list is full. */
    fun add(raw: String, word: String): String {
        val clean = word.replace(Regex("[,\n]"), " ").trim().take(MAX_WORD)
        val now = words(raw)
        if (clean.isEmpty() || now.size >= MAX_WORDS || now.any { it.equals(clean, ignoreCase = true) }) return raw
        return (now + clean).joinToString("\n")
    }

    fun remove(raw: String, word: String): String = words(raw).filterNot { it.equals(word, ignoreCase = true) }.joinToString("\n")

    /** [items] without the ones whose title has a word of [muted] as a whole word (a letter or digit next to it is another word), any case. */
    fun hide(items: List<NewsItem>, muted: List<String>): List<NewsItem> {
        if (muted.isEmpty()) return items
        val rules = muted.map { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(it) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) }
        return items.filterNot { item -> rules.any { it.containsMatchIn(item.title) } }
    }

    fun unread(items: List<NewsItem>, read: Set<String>): List<NewsItem> = items.filter { it.link !in read }
}

/** Headlines of several sources together. */
data class NewsMerged(val items: List<NewsItem>, /** By the link of a headline: the other sources that have the same story. */ val also: Map<String, List<String>> = emptyMap())

object NewsMerge {
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")

    /** The significant words of a title: four letters or more. */
    fun words(title: String): Set<String> = title.lowercase().split(SPLIT).filter { it.length >= 4 }.toSet()

    /** The same story by its words: at least three each and six in ten of all of them in common (a prudent threshold: a wrong join hides a headline). */
    fun similar(a: Set<String>, b: Set<String>): Boolean {
        if (a.size < 3 || b.size < 3) return false
        val common = a.count { it in b }
        return common.toFloat() / (a.size + b.size - common) >= 0.6f
    }

    /**
     * The headlines of [sources] (name and headlines) as one list of at most [limit]: newest first, or ([bySource]) source after source; at most
     * [perSource] from each (0: all). The same link or title once, and the same story of other sources joined to it ([NewsMerged.also]).
     */
    fun combine(sources: List<Pair<String, List<NewsItem>>>, limit: Int = 60, perSource: Int = 0, bySource: Boolean = false): NewsMerged {
        val flat = sources.flatMapIndexed { i, (name, items) ->
            val sorted = items.sortedByDescending { it.publishedAt }
            (if (perSource > 0) sorted.take(perSource) else sorted).map { i to (if (it.source.isEmpty()) it.copy(source = name) else it) }
        }
        val ordered = if (bySource) flat.sortedWith(compareBy<Pair<Int, NewsItem>> { it.first }.thenByDescending { it.second.publishedAt }) else flat.sortedByDescending { it.second.publishedAt }
        val kept = ArrayList<NewsItem>()
        val keptWords = ArrayList<Set<String>>()
        val keptKeys = ArrayList<String>()
        val also = LinkedHashMap<String, MutableList<String>>()
        val links = HashSet<String>()
        for ((_, item) in ordered) {
            if (!links.add(item.link)) continue
            val key = item.title.lowercase().filter(Char::isLetterOrDigit)
            val words = words(item.title)
            val at = kept.indices.firstOrNull { k -> keptKeys[k] == key || (kept[k].source != item.source && similar(words, keptWords[k])) }
            if (at != null) {
                if (kept[at].source != item.source && item.source.isNotEmpty()) also.getOrPut(kept[at].link) { ArrayList() }.let { if (item.source !in it) it += item.source }
            } else if (kept.size < limit) {
                kept += item; keptWords += words; keptKeys += key
            }
        }
        return NewsMerged(kept, also)
    }
}

/** How long an article takes to read. Pure. */
object ReadTime {
    private const val WORDS_PER_MINUTE = 200
    private const val MIN_WORDS = 50

    /** Whole minutes (rounded up) for [words]; 0 (not shown) for too little text to say. */
    fun minutes(words: Int): Int = if (words < MIN_WORDS) 0 else (words + WORDS_PER_MINUTE - 1) / WORDS_PER_MINUTE

    private fun count(text: String) = text.split(Regex("\\s+")).count { it.isNotEmpty() }

    fun words(blocks: List<ReadBlock>): Int = blocks.sumOf { (it as? ReadBlock.Para)?.text?.let(::count) ?: (it as? ReadBlock.Head)?.text?.let(::count) ?: 0 }

    /** The minutes for the text a feed carried ([NewsItem.body]); 0 when it carried none. */
    fun ofBody(body: String): Int = if (body.isEmpty()) 0 else minutes(words(ReadableText.decodeStored(body)))
}

/** The saved headlines as a Markdown file. Pure. */
object NewsMarkdown {
    private fun clean(text: String) = text.replace("[", "\\[").replace("]", "\\]").replace(Regex("\\s+"), " ")

    fun of(title: String, items: List<NewsItem>, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
        append("# ").append(clean(title)).append("\n\n")
        items.forEach { item ->
            val date = item.publishedAt.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() }
            append("- [").append(clean(item.title)).append("](").append(item.link.replace(")", "%29").replace(" ", "%20")).append(")")
            listOfNotNull(item.source.takeIf { it.isNotBlank() }?.let(::clean), date).forEach { append(" · ").append(it) }
            append('\n')
        }
    }
}

/** The bytes the news app has read in the last seven days, kept on the phone as numbers and nothing else (one total a day). */
object NewsUsage {
    const val DAYS = 7
    private const val KEY = "bytes:"
    private var prefs: SharedPreferences? = null

    fun attach(context: android.content.Context) {
        if (prefs == null) prefs = Prefs.open(context.applicationContext, Prefs.NEWS)
    }

    /** Counts [bytes] for today. Nothing when the app did not [attach] (a test) or [bytes] is not positive. */
    @Synchronized
    fun record(bytes: Long, today: LocalDate = LocalDate.now()) {
        val p = prefs ?: return
        if (bytes <= 0L) return
        val key = KEY + today
        val old = stale(p.all.keys, today)
        p.edit {
            putLong(key, p.getLong(key, 0L) + bytes)
            old.forEach { remove(it) }
        }
    }

    fun total(today: LocalDate = LocalDate.now()): Long = prefs?.let { sum(it.all.mapNotNull { (k, v) -> (v as? Long)?.let { n -> k to n } }.toMap(), today) } ?: 0L

    private fun day(key: String): LocalDate? = if (key.startsWith(KEY)) runCatching { LocalDate.parse(key.removePrefix(KEY)) }.getOrNull() else null

    /** The total of the days in the last [DAYS] days up to [today] of [counts] (keys "bytes:2026-12-13"). */
    fun sum(counts: Map<String, Long>, today: LocalDate): Long = counts.entries.sumOf { (k, v) -> day(k)?.takeIf { !it.isAfter(today) && it.isAfter(today.minusDays(DAYS.toLong())) }?.let { v } ?: 0L }

    /** The keys of [keys] that are of days older than [DAYS] days. */
    fun stale(keys: Collection<String>, today: LocalDate): List<String> = keys.filter { k -> day(k)?.let { !it.isAfter(today.minusDays(DAYS.toLong())) } == true }
}

/** The look of the reading page: paper, sepia or dark, and when it applies. Pure. */
object NewsLook {
    /** 0 the theme of the app; 1 paper; 2 sepia; 3 dark. */
    val PAPERS = listOf(0, 1, 2, 3)

    /** The paper to use at [hour]: the chosen one, or (when [evening] is on) only from 20 to 7 o'clock, else the theme of the app. */
    fun effective(paper: Int, evening: Boolean, hour: Int): Int = if (paper == 0 || (evening && hour in 7..19)) 0 else paper

    /** Background, text and the lighter text of a [paper] as ARGB; null for the theme of the app. */
    fun colors(paper: Int): Triple<Long, Long, Long>? = when (paper) {
        1 -> Triple(0xFFF7F3EAL, 0xFF222222L, 0xFF6B6B6BL)
        2 -> Triple(0xFFF1E4C8L, 0xFF4B3621L, 0xFF7C6650L)
        3 -> Triple(0xFF000000L, 0xFFD8D8D8L, 0xFF8A8A8AL)
        else -> null
    }
}

/** What is read aloud, and when the background refresh runs. Pure. */
object NewsSpeech {
    /** The speech engine of Android refuses a text over 4000 characters. */
    private const val MAX = 3500

    /** The title and the text of the article in pieces for the voice, one a paragraph (a long one is cut at a sentence); a list bullet is not read. */
    fun lines(title: String, blocks: List<ReadBlock>): List<String> =
        (listOf(title) + blocks.mapNotNull { (it as? ReadBlock.Para)?.text ?: (it as? ReadBlock.Head)?.text }).map { it.removePrefix("• ").trim() }
            .filter { it.isNotEmpty() }.flatMap(::cut)

    private fun cut(text: String): List<String> {
        if (text.length <= MAX) return listOf(text)
        val out = ArrayList<String>()
        var rest = text
        while (rest.length > MAX) {
            val at = rest.lastIndexOf(". ", MAX).takeIf { it > 0 } ?: rest.lastIndexOf(' ', MAX).takeIf { it > 0 } ?: MAX
            out += rest.substring(0, at + 1).trim()
            rest = rest.substring(at + 1).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }
}

object NewsRefreshPlan {
    val HOURS = listOf(6, 7, 8, 12, 18, 22)

    /** Milliseconds from [now] to the next [hour] o'clock (today if it is still to come, else tomorrow). */
    fun delayMs(now: ZonedDateTime, hour: Int): Long {
        val today = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
        val next = if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(hour, 0).atZone(now.zone)
        return Duration.between(now, next).toMillis()
    }
}
