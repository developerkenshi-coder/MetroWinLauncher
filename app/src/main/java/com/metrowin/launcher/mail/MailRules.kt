package com.metrowin.launcher.mail

import java.time.LocalDate
import java.time.ZoneId

/** What a newsletter offers to leave it: a `mailto:` address and/or a link (only http and https). */
data class Unsubscribe(val mailto: String?, val link: String?)

/** The `List-Unsubscribe` header of a message (RFC 2369). Pure, so it is tested. Nothing is ever fetched from here: the link is only handed to the browser by the user's touch. */
object MailUnsubscribe {
    private val entry = Regex("""<([^<>]*)>""")
    private val SPACE = Regex("\\s+")

    /** The first `mailto:` and the first web link of [header] (a list of `<...>` entries, perhaps folded over lines), or null when it has neither. */
    fun parse(header: String?): Unsubscribe? {
        val entries = entry.findAll(header.orEmpty().take(4000)).map { it.groupValues[1].replace(SPACE, "") }.toList()
        val mailto = entries.firstOrNull { Mailto.parse(it)?.to?.isNotBlank() == true }
        val link = entries.firstOrNull { it.startsWith("https://", true) || it.startsWith("http://", true) }
        return if (mailto == null && link == null) null else Unsubscribe(mailto, link)
    }
}

/**
 * The out-of-office answer, as pure rules: when it is on ([config]), and which message may get one. It answers a message once for each sender
 * and never one that a person did not write for the person (lists, bulk, no-reply, automatic answers), so two of these cannot answer each other.
 */
object AutoReply {
    /** [from] and [to] are moments (ms); 0 is "no limit" on that side. */
    data class Config(val from: Long, val to: Long, val text: String)

    private val noReply = Regex("""(?i)(^|[^a-z])(no[-_.]?reply|do[-_.]?not[-_.]?reply|mailer-daemon|postmaster|bounces?)([^a-z]|$)""")

    /** A day written `yyyy-mm-dd` (or empty) as the start of the day, or the end of it when [end]; null when it is not a day. Empty gives 0. */
    fun day(text: String, end: Boolean, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val t = text.trim()
        if (t.isEmpty()) return 0L
        val date = runCatching { LocalDate.parse(t) }.getOrNull() ?: return null
        return (if (end) date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1 else date.atStartOfDay(zone).toInstant().toEpochMilli())
    }

    /** The settings as typed: null (no answers at all) when the text is empty or a day is not one, so a typo never makes it answer for ever. */
    fun config(from: String, to: String, text: String, zone: ZoneId = ZoneId.systemDefault()): Config? {
        if (text.isBlank()) return null
        val a = day(from, false, zone) ?: return null
        val b = day(to, true, zone) ?: return null
        return if (b != 0L && a > b) null else Config(a, b, text.trim())
    }

    fun active(config: Config, now: Long) = (config.from == 0L || now >= config.from) && (config.to == 0L || now <= config.to)

    /** [headers] has lower case names. True when the message looks written by a machine or sent to many. */
    fun automatic(headers: Map<String, List<String>>): Boolean {
        fun first(name: String) = headers[name]?.firstOrNull()?.trim()?.lowercase()
        if (first("auto-submitted")?.let { it != "no" } == true) return true
        if (first("precedence")?.let { it in setOf("bulk", "list", "junk", "auto_reply") } == true) return true
        if (headers.keys.any { it.startsWith("list-") || it in setOf("x-auto-response-suppress", "x-autoreply", "x-autorespond", "x-mailer-daemon") }) return true
        if (first("x-spam-flag") == "yes") return true
        // A message with an empty return path is a bounce.
        return first("return-path")?.replace(" ", "") == "<>"
    }

    /** True when [sender] may get the answer: a real address, not [own], not a machine's, not answered before ([answered] holds lower case addresses). */
    fun shouldReply(config: Config, now: Long, headers: Map<String, List<String>>, sender: String, own: String, answered: Set<String>): Boolean {
        val who = sender.trim().lowercase()
        if (!active(config, now) || '@' !in who || who == own.trim().lowercase() || who in answered) return false
        return !noReply.containsMatchIn(who.substringBefore('@')) && !automatic(headers)
    }
}
