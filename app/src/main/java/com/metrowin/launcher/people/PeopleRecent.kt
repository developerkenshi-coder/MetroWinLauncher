package com.metrowin.launcher.people

import androidx.compose.runtime.Immutable
import com.metrowin.launcher.data.RecentCall

/** A text of the phone, as much of it as the list of the latest contacts needs: with whom, when, which way. */
@Immutable
data class RecentText(val number: String, val date: Long, val incoming: Boolean)

/**
 * The latest time that the user and one person met (a call or a text), for the "recent" page. [person] is null for a number that no
 * contact has. [missed] is how many calls of this person have gone unanswered since the user last spoke or wrote to them.
 */
@Immutable
data class Recent(val person: Person?, val name: String, val number: String, val date: Long, val kind: TouchKind, val missed: Int)

/** The pure part of the "recent" page: calls and texts folded into one line for each person, the latest first. */
object PeopleRecents {
    private class Touched(val date: Long, val kind: TouchKind, val number: String, val name: String)

    /**
     * [calls] and [texts] as one list with a line for each person (or for each number that no contact has), the person met last first.
     * [resolve] tells which contact has a number. A blocked call is left out: nobody wants it in the list.
     */
    fun merge(calls: List<RecentCall>, texts: List<RecentText>, resolve: (String) -> Person?, limit: Int = 40): List<Recent> {
        val all = ArrayList<Touched>(calls.size + texts.size)
        calls.forEach { c ->
            if (c.blocked) return@forEach
            all += Touched(c.date, if (c.missed) TouchKind.CallMissed else if (c.outgoing) TouchKind.CallOut else TouchKind.CallIn, c.number, c.name)
        }
        texts.forEach { all += Touched(it.date, if (it.incoming) TouchKind.TextIn else TouchKind.TextOut, it.number, it.number) }
        all.sortByDescending { it.date }
        val lines = LinkedHashMap<String, MutableList<Touched>>()
        val people = HashMap<String, Person?>()
        for (t in all) {
            val person = people.getOrPut(t.number) { resolve(t.number) }
            val id = person?.key ?: PeopleBook.tail(t.number).ifEmpty { t.number }
            if (id !in lines && lines.size >= limit) continue
            lines.getOrPut(id) { ArrayList() } += t
        }
        return lines.values.map { touches ->
            val first = touches.first()
            val person = people[first.number]
            // The name of the contact when there is one, else the one the log kept, else the number.
            val name = person?.name ?: first.name.ifBlank { first.number }
            Recent(person, name, first.number, first.date, first.kind, touches.takeWhile { it.kind == TouchKind.CallMissed }.size)
        }
    }

    /** The time of the last call or text of each person that has a contact (person key to time); a blocked call does not count. */
    fun lastTouch(calls: List<RecentCall>, texts: List<RecentText>, resolve: (String) -> Person?): Map<String, Long> {
        val out = HashMap<String, Long>()
        fun see(number: String, date: Long) { resolve(number)?.let { p -> if (date > (out[p.key] ?: 0L)) out[p.key] = date } }
        calls.forEach { if (!it.blocked) see(it.number, it.date) }
        texts.forEach { see(it.number, it.date) }
        return out
    }

    /** The order of the pages the user chose ("3012": the digits of the pages, each once), or the first order when [raw] is not a whole one. */
    fun pageOrder(raw: String, pages: Int = PAGES): List<Int> {
        val digits = raw.map { it.digitToIntOrNull() ?: -1 }
        return if (digits.size == pages && digits.toSet() == (0 until pages).toSet()) digits else FIRST_ORDER.take(pages)
    }

    /** The pages of the hub: all (0), what is new (1), favourites (2), recent (3). */
    const val PAGES = 4
    const val FIRST_ORDER_TEXT = "3012"
    private val FIRST_ORDER = FIRST_ORDER_TEXT.map { it.digitToInt() }
}
