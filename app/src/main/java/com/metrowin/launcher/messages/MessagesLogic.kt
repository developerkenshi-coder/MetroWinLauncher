package com.metrowin.launcher.messages

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The small rules of the messages app that need no screen: codes, links, days, grouping, the size of a text in parts. */
internal object MessagesLogic {
    private val CODE = Regex("(?<![\\d+])\\d{4,8}(?![\\d])")
    private val WORDS = Regex("code|codice|otp|pin|passcode|password|verif|c[oó]digo|kod|chiave|token|sicurezza|security", RegexOption.IGNORE_CASE)

    /** The one-time code in [text] (4 to 8 digits next to a word that says what it is), or null. A long message is not a code message. */
    fun otpCode(text: String): String? =
        if (text.length > 240 || !WORDS.containsMatchIn(text)) null else CODE.findAll(text).map { it.value }.firstOrNull()

    class Link(val start: Int, val end: Int, val url: String)

    private val LINK = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"]+|[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+|(?<![\\w])\\+?\\d[\\d ().-]{5,}\\d")

    /** The web addresses, e-mail addresses and phone numbers of [text], with the address each opens (a dot or comma that ends a sentence is not part of it). */
    fun links(text: String): List<Link> = LINK.findAll(text).mapNotNull { m ->
        val value = m.value.trimEnd('.', ',', ')', ';', ':', '!', '?')
        if (value.length < 4) return@mapNotNull null
        val url = when {
            value.contains('@') && !value.contains("://") -> "mailto:$value"
            value.startsWith("http", ignoreCase = true) -> value
            value.startsWith("www.", ignoreCase = true) -> "https://$value"
            else -> "tel:" + value.filter { it.isDigit() || it == '+' }.also { if (it.count(Char::isDigit) < 6) return@mapNotNull null }
        }
        Link(m.range.first, m.range.first + value.length, url)
    }.toList()

    fun day(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** True when [message] continues the run of bubbles before it: the same side, within [GROUP_MS] (the sender is not repeated and the gap is small). */
    fun continues(previous: Sms?, message: Sms, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        previous != null && previous.outgoing == message.outgoing && message.date - previous.date in 0..GROUP_MS && day(previous.date, zone) == day(message.date, zone)

    /** How many SMS a text takes, and how many characters are left in the one it ends (7-bit text: 160 or 153 each; with any other character, 70 or 67). */
    fun parts(text: String): Pair<Int, Int> {
        val gsm = text.all { it.code < 0x80 || it in "£¥èéùìòÇØøÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ¤¡ÄÖÑÜ§¿äöñüà€" }
        val (single, multi) = if (gsm) 160 to 153 else 70 to 67
        if (text.length <= single) return 1 to single - text.length
        val count = (text.length + multi - 1) / multi
        return count to count * multi - text.length
    }

    /** [text] with the one-time code in it covered by dots (the same number of them), for a list that someone else may see; other text is left as it is. */
    fun maskCodes(text: String): String = if (otpCode(text) == null) text else CODE.replace(text) { "\u2022".repeat(it.value.length) }

    // --- the rules of blocking: a line of the blocked list that starts "p:" (prefix of a number), "a:" (alphanumeric sender) or "w:" (word in the text)

    fun isRule(line: String): Boolean = line.length > 2 && line[1] == ':' && line[0] in "paw"

    /** Whether the [rule] stops a message from [address] with [body]. */
    fun ruleMatches(rule: String, address: String, body: String): Boolean {
        val value = rule.drop(2).trim()
        if (value.isEmpty()) return false
        return when (rule[0]) {
            'p' -> value.filter { it.isDigit() || it == '+' }.let { want -> want.isNotEmpty() && address.filter { it.isDigit() || it == '+' }.startsWith(want) }
            'a' -> address.any(Char::isLetter) && address.trim().equals(value, ignoreCase = true)
            'w' -> body.contains(value, ignoreCase = true)
            else -> false
        }
    }

    /** Where [query] is in [text], ignoring case (empty for a blank query). */
    fun findRanges(text: String, query: String): List<IntRange> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var at = text.indexOf(q, 0, ignoreCase = true)
        while (at >= 0) { out += at until at + q.length; at = text.indexOf(q, at + q.length, ignoreCase = true) }
        return out
    }

    /** The positions in [messages] whose text holds [query]. */
    fun matches(messages: List<Sms>, query: String): List<Int> = if (query.isBlank()) emptyList() else messages.indices.filter { messages[it].body.contains(query.trim(), ignoreCase = true) }

    /** [list] with the pinned ones first, each group in its own order. */
    fun <T> pinnedFirst(list: List<T>, pinned: (T) -> Boolean): List<T> = list.filter(pinned) + list.filterNot(pinned)

    /** The messages as text, oldest first, one per line: "[time] who: text" (what is exported, shared or copied from a selection). */
    fun transcript(messages: List<Sms>, me: String, other: (Sms) -> String, stamp: (Long) -> String): String =
        messages.sortedBy { it.date }.joinToString("\n") { "[${stamp(it.date)}] ${if (it.outgoing) me else other(it)}: ${it.body.ifBlank { if (it.mms) "(MMS)" else "" }}".trimEnd() }

    enum class State { Failed, Pending, Delivered, Sent, Received }

    fun state(sms: Sms): State = when {
        sms.failed -> State.Failed
        sms.pending -> State.Pending
        !sms.outgoing -> State.Received
        sms.delivered -> State.Delivered
        else -> State.Sent
    }

    /** The text of a bubble as a screen reader says it: who, when, what, and how it went; a part that is empty is left out. */
    fun spoken(who: String, time: String, body: String, state: String?): String = listOfNotNull(who, time, body.ifBlank { null }, state?.ifBlank { null }).joinToString(", ")

    /** The seconds the text waits when the user asked to be able to take a send back. */
    const val UNDO_SECONDS = 5

    const val GROUP_MS = 5 * 60 * 1000L
}
