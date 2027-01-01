package com.metrowin.launcher.people

import java.time.LocalDate
import java.time.ZonedDateTime

/** What a check of the address book found; the book itself is never written. */
class Audit(val empty: List<Person>, val noPrefix: List<Person>, val shared: List<Pair<String, List<Person>>>) {
    val isClean get() = empty.isEmpty() && noPrefix.isEmpty() && shared.isEmpty()
}

/** Which contacts an export takes. */
sealed interface ExportScope {
    data object All : ExportScope
    data object Favourites : ExportScope
    data class Group(val id: Long) : ExportScope
    data class Search(val query: String) : ExportScope
}

/** A contact of a vCard file, as much as the preview needs. */
data class VcfEntry(val name: String, val numbers: List<String>)

/** A contact of the SIM: its name and its number. */
data class SimEntry(val name: String, val number: String)

/** How long ago, in the largest whole unit that fits. [value] is 0 for [AgoUnit.Today]. */
data class Ago(val unit: AgoUnit, val value: Int)

enum class AgoUnit { Today, Days, Weeks, Months, Years }

/** The pure rest of the People hub: checks, selections, reminders, labels, notes and the preview of a vCard. Nothing here touches Android. */
object PeopleTools {
    private const val DAY_MS = 86_400_000L
    private const val SEP = '\u001F'

    /** Contacts with no number and no mail; contacts with a number that has no country code; one number kept by two or more people. */
    fun audit(people: List<Person>): Audit {
        val empty = people.filter { it.numbers.isEmpty() && it.emails.isEmpty() }
        // A short service number (112, 4455) has no prefix to give: six digits is the least of a real line.
        val noPrefix = people.filter { p -> p.numbers.any { n -> n.trim().let { !it.startsWith("+") && !it.startsWith("00") } && n.count(Char::isDigit) >= 6 } }
        val shared = people.flatMap { p -> p.numbers.map { PeopleBook.tail(it) to p } }.filter { it.first.length >= 6 }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.distinctBy(Person::key) }.filterValues { it.size > 1 }
            .map { (tail, list) -> (list.first().numbers.firstOrNull { PeopleBook.tail(it) == tail } ?: tail) to list }
        return Audit(empty, noPrefix, shared)
    }

    /** The companies that are on at least one contact, the most common first, at most [max]. */
    fun orgs(people: List<Person>, max: Int = 12): List<String> =
        people.map { it.org.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { PeopleBook.fold(it.key) })).take(max).map { it.key }

    /** [people] with the ones met last first (by [last], person key to time), then the rest in their own order. */
    fun byLastTouch(people: List<Person>, last: Map<String, Long>): List<Person> =
        people.filter { it.key in last }.sortedByDescending { last.getValue(it.key) } + people.filter { it.key !in last }

    /**
     * The people of [chosen] that have not been heard for [days] days (the oldest first), each with the time of the last touch (null when the log
     * holds none). [later] holds the people put off, person key to the time until which they are left alone. A person with no touch in the log counts
     * only when the log reaches back [days] days ([coveredSince] is the time the oldest line of a full log goes back to, 0 for a log read whole).
     */
    fun toRecontact(
        people: List<Person>, chosen: (Person) -> Boolean, last: Map<String, Long>, later: Map<String, Long>, now: Long, days: Int, coveredSince: Long,
    ): List<Pair<Person, Long?>> {
        if (days <= 0) return emptyList()
        val limit = now - days * DAY_MS
        return people.filter(chosen).filter { (later[it.key] ?: 0L) <= now }
            .mapNotNull { p -> last[p.key].let { l -> if (l != null) (if (l <= limit) p to l else null) else if (coveredSince <= limit) p to null else null } }
            .sortedBy { it.second ?: Long.MIN_VALUE }
    }

    /** How far back the calls and texts read are all there is: a list that came back full may have more behind it, so its oldest time is the limit. */
    fun coveredSince(calls: List<Long>, callLimit: Int, texts: List<Long>, textLimit: Int): Long =
        maxOf(if (calls.size >= callLimit) calls.minOrNull() ?: 0L else 0L, if (texts.size >= textLimit) texts.minOrNull() ?: 0L else 0L)

    /** The name and the numbers as plain text for a chat. */
    fun plainText(name: String, numbers: List<String>): String = (listOf(name) + numbers).joinToString("\n")

    /** The people an export of [scope] takes. [favourites] are the lookup addresses the user made favourites here. */
    fun select(people: List<Person>, scope: ExportScope, favourites: Set<String>): List<Person> = when (scope) {
        ExportScope.All -> people
        ExportScope.Favourites -> people.filter { it.starred || it.key in favourites }
        is ExportScope.Group -> people.filter { scope.id in it.groups }
        is ExportScope.Search -> people.filter { PeopleBook.matches(it, scope.query) }
    }

    /** The birthdays to tell about at [today]: today's, and tomorrow's too when [eve]. (person, days to go). */
    fun reminders(people: List<Person>, today: LocalDate, eve: Boolean): List<Pair<Person, Int>> =
        PeopleBook.upcomingBirthdays(people, today, if (eve) 1 else 0)

    /** The next time a reminder is due after [now]: 8:00 for the birthdays of that day, and, when [eve], 20:00 for the ones of the next day. Returns the time and whether it is the evening one. */
    fun nextReminder(now: ZonedDateTime, eve: Boolean): Pair<ZonedDateTime, Boolean> {
        val morning = now.toLocalDate().atTime(8, 0).atZone(now.zone)
        val evening = now.toLocalDate().atTime(20, 0).atZone(now.zone)
        return when {
            now.isBefore(morning) -> morning to false
            eve && now.isBefore(evening) -> evening to true
            else -> now.toLocalDate().plusDays(1).atTime(8, 0).atZone(now.zone) to false
        }
    }

    /** How many texts a message of [text] makes: one text holds 160 characters (70 with any letter outside the basic set), a longer one is cut in parts of 153 (67). */
    fun smsParts(text: String): Int {
        if (text.isEmpty()) return 0
        val basic = text.all { it.code < 128 }
        val (one, part) = if (basic) 160 to 153 else 70 to 67
        return if (text.length <= one) 1 else (text.length + part - 1) / part
    }

    // ---- labels of the user, kept here and not in the contacts ("key<US>label") ----

    private fun cleanLabel(label: String) = label.filter { it != SEP }.trim().take(MAX_LABEL)

    fun labels(entries: Set<String>): List<String> = entries.map { it.substringAfter(SEP) }.distinct().sortedBy { PeopleBook.fold(it) }

    fun hasLabel(entries: Set<String>, key: String, label: String) = "$key$SEP${cleanLabel(label)}" in entries

    fun labelsOf(entries: Set<String>, key: String): List<String> = entries.filter { it.substringBefore(SEP) == key }.map { it.substringAfter(SEP) }.sorted()

    fun membersOf(entries: Set<String>, label: String): Set<String> = entries.filter { it.substringAfter(SEP) == label }.map { it.substringBefore(SEP) }.toSet()

    /** [entries] with [label] put on [key], or taken off when it is there. A blank label changes nothing. */
    fun toggleLabel(entries: Set<String>, key: String, label: String): Set<String> {
        val clean = cleanLabel(label)
        if (clean.isEmpty() || key.isEmpty()) return entries
        val entry = "$key$SEP$clean"
        return if (entry in entries) entries - entry else entries + entry
    }

    // ---- the private note of a person, kept encrypted by the store ----

    const val MAX_NOTES = 300
    const val MAX_NOTE = 500
    private const val MAX_LABEL = 24

    /** [notes] with the note of [key] set to [text] (cut to [MAX_NOTE]); a blank text takes it away; the oldest go past [MAX_NOTES]. */
    fun withNote(notes: Map<String, String>, key: String, text: String): Map<String, String> {
        val kept = notes - key
        val note = text.trim().take(MAX_NOTE)
        if (key.isEmpty() || note.isEmpty()) return kept
        return (kept + (key to note)).entries.toList().takeLast(MAX_NOTES).associate { it.key to it.value }
    }

    // ---- the preview of a vCard file ----

    /** The contacts of the vCard text [text] with their names and numbers; reads FN (else N) and TEL, after the folding of long lines. shortcut: a name in quoted-printable stays as written, upgrade if a file is met that has them. */
    fun parseVcf(text: String): List<VcfEntry> {
        val lines = ArrayList<String>()
        text.lineSequence().forEach { raw ->
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && lines.isNotEmpty()) lines[lines.lastIndex] = lines.last() + raw.drop(1) else lines += raw.trimEnd('\r')
        }
        val out = ArrayList<VcfEntry>()
        var name = ""
        var structured = ""
        var numbers = ArrayList<String>()
        var inside = false
        for (line in lines) {
            val head = line.substringBefore(':').uppercase()
            val value = line.substringAfter(':', "")
            val prop = head.substringBefore(';').substringAfterLast('.')
            when {
                head == "BEGIN" && value.equals("VCARD", true) -> { inside = true; name = ""; structured = ""; numbers = ArrayList() }
                head == "END" && value.equals("VCARD", true) && inside -> {
                    inside = false
                    val shown = name.ifBlank { structured }.ifBlank { numbers.firstOrNull().orEmpty() }
                    if (shown.isNotBlank() || numbers.isNotEmpty()) out += VcfEntry(shown, numbers)
                }
                !inside -> Unit
                prop == "FN" -> name = unescape(value).trim()
                prop == "N" -> structured = value.split(';').let { listOf(it.getOrNull(1).orEmpty(), it.getOrNull(0).orEmpty()) }.map(::unescape).filter { it.isNotBlank() }.joinToString(" ")
                prop == "TEL" -> value.trim().takeIf { it.isNotEmpty() }?.let(numbers::add)
            }
        }
        return out
    }

    private fun unescape(s: String) = s.replace("\\,", ",").replace("\\;", ";").replace("\\n", " ").replace("\\N", " ").replace("\\\\", "\\")

    /** True when the contact of the file has a number that [snapshot] has too. */
    fun inBook(entry: VcfEntry, snapshot: PeopleSnapshot): Boolean = entry.numbers.any { snapshot.personOf(it) != null }

    /** [then] as a time ago at [now]: under a day "today", under two weeks days, under two months weeks, under a year months, then years. A time in the future is "today". */
    fun ago(then: Long, now: Long): Ago {
        val days = ((now - then) / DAY_MS).toInt()
        return when {
            days < 1 -> Ago(AgoUnit.Today, 0)
            days < 14 -> Ago(AgoUnit.Days, days)
            days < 60 -> Ago(AgoUnit.Weeks, days / 7)
            days < 365 -> Ago(AgoUnit.Months, days / 30)
            else -> Ago(AgoUnit.Years, days / 365)
        }
    }

    /**
     * The contacts of the SIM from the (name, number) rows of its provider: the number keeps only digits, a leading plus, * and #; a row with no number goes; a
     * blank name becomes the number; the same name and number twice is one. SIM names come padded with control characters on some phones.
     */
    fun parseAdn(rows: List<Pair<String?, String?>>): List<SimEntry> = rows.mapNotNull { (rawName, rawNumber) ->
        val raw = rawNumber.orEmpty().trim()
        val digits = raw.filter { it.isDigit() || it == '*' || it == '#' }
        val number = if (raw.startsWith("+")) "+$digits" else digits
        if (digits.isEmpty()) null else SimEntry(rawName.orEmpty().filter { it >= ' ' && it != '\uFFFF' }.trim().ifEmpty { number }, number)
    }.distinct()
}
