package com.metrowin.launcher.mail

import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.ui.actioncenter.BANNER_MS
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Hold and schedule of outgoing messages (undo send, send later, snooze): the times, with no clock of their own, so they are tested. */
object MailSchedule {
    /** A message is held this long after "send", the time the banner with "undo" stays and a second more. */
    const val HOLD_MS = BANNER_MS + 1_000L

    /** What the user may ask for: later than this the phone would have to keep a message for a time nobody can promise. */
    const val MAX_AHEAD_MS = 14L * 24 * 3_600_000

    enum class Preset { Tonight, Tomorrow, Monday }

    fun due(at: Long, now: Long) = at <= now

    /** The wait until the first of [times] that is still ahead, or null when none is. */
    fun latency(times: List<Long>, now: Long): Long? = times.filter { it > now }.minOrNull()?.minus(now)

    /** Tonight at 18:00 (only when it is before 17:00), tomorrow at 8:00 and the next Monday at 8:00 (not twice when tomorrow is Monday). */
    fun presets(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Preset, Long>> {
        val at = Instant.ofEpochMilli(now).atZone(zone)
        val today = at.toLocalDate()
        fun ms(day: LocalDate, hour: Int) = day.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        val out = ArrayList<Pair<Preset, Long>>()
        if (at.toLocalTime().isBefore(LocalTime.of(17, 0))) out += Preset.Tonight to ms(today, 18)
        val tomorrow = today.plusDays(1)
        out += Preset.Tomorrow to ms(tomorrow, 8)
        var monday = tomorrow
        while (monday.dayOfWeek != DayOfWeek.MONDAY) monday = monday.plusDays(1)
        if (monday != tomorrow) out += Preset.Monday to ms(monday, 8)
        return out
    }

    /** A time asked for is accepted only if it is ahead and not further than [MAX_AHEAD_MS]. */
    fun valid(at: Long, now: Long) = at > now && at - now <= MAX_AHEAD_MS
}

/** The senders whose mail goes to the junk folder: an address ("a@b.com") or a whole domain ("b.com", with its subdomains). */
object MailBlocks {
    /** What the user typed, as it is kept; null when it is neither an address nor a domain. */
    fun normalize(input: String): String? {
        val s = input.trim().lowercase().removePrefix("mailto:").removePrefix("@")
        if (s.isEmpty() || s.any { it.isWhitespace() || it == ',' || it == ';' || it == '<' || it == '>' }) return null
        val domain = s.substringAfterLast('@')
        if (!domain.contains('.') || domain.startsWith('.') || domain.endsWith('.') || s.count { it == '@' } > 1) return null
        return s
    }

    fun matches(entries: Set<String>, address: String): Boolean {
        val a = address.trim().lowercase()
        if (a.isEmpty() || entries.isEmpty()) return false
        val domain = a.substringAfterLast('@', "")
        return a in entries || entries.any { e -> !e.contains('@') && domain.isNotEmpty() && (domain == e || domain.endsWith(".$e")) }
    }
}

/** The inbox of all the accounts in one list. */
object MailUnified {
    /** The newest [limit] of the messages of [lists] (by account), or only those of [only]; the key of a message is its account and its uid. */
    fun merge(lists: Map<String, List<MailMessage>>, only: String?, limit: Int = 60): List<MailMessage> =
        lists.filterKeys { only == null || it == only }.values.flatten().sortedByDescending { it.timestamp }.take(limit)

    private val palette = longArrayOf(0xFF1BA1E2, 0xFFE51400, 0xFF60A917, 0xFFF0A30A, 0xFFAA00FF, 0xFFD80073, 0xFF00ABA9, 0xFFFA6800)

    /** The colour (ARGB) of the [index]th account. */
    fun colorOf(index: Int): Long = palette[Math.floorMod(index, palette.size)]
}

/** A long answer with the quoted text folded away behind one line. */
object MailQuotes {
    class Piece(val text: String, val quoted: Boolean)

    private fun isQuote(line: String) = line.trimStart().startsWith(">")

    /** The text cut into runs of plain lines and of quoted lines; a run of quoted lines shorter than [minLines] stays plain. Joined by newlines the pieces give the text back. */
    fun split(text: String, minLines: Int = 2): List<Piece> {
        val lines = text.split("\n")
        val out = ArrayList<Piece>()
        var i = 0
        while (i < lines.size) {
            var j = i
            val q = isQuote(lines[i])
            while (j < lines.size && isQuote(lines[j]) == q) j++
            val run = lines.subList(i, j)
            val piece = Piece(run.joinToString("\n"), q && run.size >= minLines)
            if (out.isNotEmpty() && out.last().quoted == piece.quoted) out[out.size - 1] = Piece(out.last().text + "\n" + piece.text, piece.quoted) else out += piece
            i = j
        }
        return out
    }

    private val TAG = Regex("(?i)<(/?)blockquote\\b[^>]*>")

    /** Each top level `blockquote` of [html] in a `details` with [label] as its line (no script needed). The page is left as it is when its blockquotes do not pair up. */
    fun foldHtml(html: String, label: String): String {
        var depth = 0
        var ok = true
        val safe = label.replace("&", "&amp;").replace("<", "&lt;")
        val out = TAG.replace(html) { m ->
            val close = m.groupValues[1] == "/"
            if (!close) {
                depth++
                if (depth == 1) "<details><summary>$safe</summary>${m.value}" else m.value
            } else {
                depth--
                if (depth < 0) { ok = false; m.value } else if (depth == 0) "${m.value}</details>" else m.value
            }
        }
        return if (ok && depth == 0) out else html
    }
}

/** Links that say one site and go to another. */
object MailLinks {
    private val SHOWN = Regex("^(?:https?://)?((?:[a-z0-9-]+\\.)+[a-z]{2,})(?::\\d+)?(?:[/?#]\\S*)?$", RegexOption.IGNORE_CASE)
    private val ANCHOR = Regex("<a\\b[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private fun site(host: String) = host.lowercase().removePrefix("www.")

    fun hostOf(url: String): String? = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }?.let(::site)

    /** The site the visible [text] of a link names, when it looks like an address or a domain (no spaces); null for ordinary words. */
    fun shownSite(text: String): String? = SHOWN.matchEntire(text.trim())?.groupValues?.get(1)?.let(::site)

    /** The real site of [href] when [text] names another one, else null. "mail.example.com" shown for "example.com" is the same site. */
    fun mismatch(href: String, text: String): String? {
        val real = hostOf(href) ?: return null
        val shown = shownSite(text) ?: return null
        return if (shown == real || shown.endsWith(".$real") || real.endsWith(".$shown")) null else real
    }

    private fun plain(html: String) = MailParts.stripTags(html).trim()

    /** The links of a page by address, each with the texts it is shown under. */
    fun anchors(html: String): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        ANCHOR.findAll(html).forEach { m -> out.getOrPut(m.groupValues[1].replace("&amp;", "&").trim()) { ArrayList() } += plain(m.groupValues[2]) }
        return out
    }

    /** The real site to name before opening [url] from [page], or null when no link of the page that goes there says anything else. */
    fun warning(anchors: Map<String, List<String>>, url: String): String? {
        val key = anchors.keys.firstOrNull { it == url || it.trimEnd('/') == url.trimEnd('/') } ?: return null
        return anchors.getValue(key).firstNotNullOfOrNull { mismatch(url, it) }
    }
}

/** A message turned into something for the To do or the Notes, and a short answer from a notification. */
object MailShare {
    fun todo(id: Long, text: String, note: String, now: Long) = TodoItem(id = id, text = text.take(200), note = note, created = now)

    fun noteText(who: String, address: String, subject: String, whenText: String, text: String) =
        "$subject\n$who <$address> · $whenText\n\n${text.trim()}"

    /** The answer written in a notification: null when nothing was written. */
    fun quickReply(text: CharSequence?, to: String, subject: String, messageId: String, signature: String): Draft? {
        val t = text?.toString()?.trim().orEmpty()
        if (t.isEmpty() || to.isBlank()) return null
        return Draft(to = to, subject = MailThreads.reply(subject), text = t + if (signature.isBlank()) "" else "\n\n-- \n$signature", inReplyTo = messageId, references = messageId)
    }
}

/** What a screen reader says for a line of the list: the parts that are there, one after the other. */
object MailA11y {
    fun row(who: String, subject: String, whenText: String, unread: String?, attached: String?, flagged: String?): String =
        listOfNotNull(unread, who, subject.ifBlank { null }, whenText, attached, flagged).filter { it.isNotBlank() }.joinToString(", ")
}

/** How a draft is written down. */
object DraftCodec {
    fun encode(d: Draft, at: Long): String = JSONObject().put("to", d.to).put("cc", d.cc).put("bcc", d.bcc).put("subject", d.subject).put("text", d.text)
        .put("inReplyTo", d.inReplyTo).put("references", d.references).put("at", at).toString()

    fun decode(json: String): Pair<Draft, Long>? = runCatching {
        val o = JSONObject(json)
        Draft(o.getString("to"), o.getString("cc"), o.getString("bcc"), o.getString("subject"), o.getString("text"), o.optString("inReplyTo"), o.optString("references")) to o.optLong("at")
    }.getOrNull()
}
