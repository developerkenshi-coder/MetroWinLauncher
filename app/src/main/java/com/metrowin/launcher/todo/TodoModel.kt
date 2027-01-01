package com.metrowin.launcher.todo

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How a thing to do comes back after it is done: its date moves on by a day, a week, a month or a year (every [TodoItem.every] of them). */
enum class Repeat { None, Daily, Weekly, Monthly, Yearly }

/** How much a thing to do matters: shown with a sign and placed before the others of its group. */
enum class Priority { High, Normal, Low }

/** A step of a thing to do. */
data class Sub(val text: String, val done: Boolean = false)

/**
 * A thing to do. [due] is when (epoch milliseconds, 0 for no date); [reminderId] is the reminder of the launcher that rings at that
 * time (0 for none, see [TodoReminders]); [list] is the name of the list it is in ("" is the main one).
 */
data class TodoItem(
    val id: Long,
    val text: String,
    val done: Boolean = false,
    val due: Long = 0L,
    val starred: Boolean = false,
    val list: String = "",
    val reminderId: Long = 0L,
    val created: Long = 0L,
    /** Where the user put it by dragging (1, 2, 3… among the items of its section); 0 while it was never moved, which puts it after the moved ones. */
    val order: Long = 0L,
    /** When it was ticked (0 for an item ticked before this was kept, or not done). */
    val completedAt: Long = 0L,
    val note: String = "",
    val repeat: Repeat = Repeat.None,
    val subs: List<Sub> = emptyList(),
    val priority: Priority = Priority.Normal,
    /** The repeat comes every this many days, weeks, months or years (1 to [Todos.MAX_EVERY]). */
    val every: Int = 1,
    /** The weekdays a weekly repeat falls on (bit 0 is Monday, bit 6 Sunday); 0 for the weekday of the date. */
    val days: Int = 0,
    /** The next one is counted from the day this one is done, not from its date. */
    val fromDone: Boolean = false,
    /** A second reminder this many minutes before the first (0 for none), and the reminder of the launcher that holds it. */
    val earlyMin: Int = 0,
    val earlyId: Long = 0L,
    /** The date is a day, with no hour: [due] is the start of that day, and it rings only when the user chose an hour for such things. */
    val allDay: Boolean = false,
    /** Seconds spent on it in Focus. */
    val spent: Long = 0L,
    /** The files and photos kept with it, by name in [TodoAttach] (at most [TodoAttach.MAX_FILES]). */
    val files: List<String> = emptyList(),
)

/** The things to do and what is done with them. Pure, so it is tested with words and dates. */
object Todos {
    const val MAX_ITEMS = 500
    const val MAX_TEXT = 200
    const val MAX_LIST = 40
    const val MAX_NOTE = 500
    const val MAX_SUBS = 30
    const val MAX_SUB_TEXT = 100
    const val MAX_EVERY = 99
    const val WEEKDAYS = 0b0011111
    const val ALL_DAYS = 0b1111111
    const val MAX_EARLY_MIN = 7 * 24 * 60

    /** The date of an item made for "in one hour" when none was set: the dialog starts there. */
    const val DEFAULT_DUE_OFFSET_MS = 3_600_000L

    /** Where an open item goes in the page: what is late, what is for today, what is for later, and what has no date. */
    enum class Section { Late, Today, Later, NoDate }

    /** How the open page groups what is open: by when (the sections above), by day, or by list. */
    enum class GroupBy { Section, Day, List }

    /** What the open page leaves out. */
    enum class Filter { All, Starred, Late, Dated }

    /** A run of rows under one heading; [key] is stable, so the list keeps its place when a group changes. */
    data class Group(val key: String, val section: Section?, val day: LocalDate?, val list: String?, val items: List<TodoItem>)

    fun clean(text: String): String? = text.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }?.take(MAX_TEXT)

    fun cleanList(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(MAX_LIST)

    fun cleanNote(note: String): String = note.trim().take(MAX_NOTE)

    fun nextId(items: List<TodoItem>): Long = (items.maxOfOrNull { it.id } ?: 0L) + 1L

    fun isFull(items: List<TodoItem>): Boolean = items.size >= MAX_ITEMS

    /** [items] with a new one, or as they are when the text is empty or the list is full. [id] is the one to give it (the store never reuses one). */
    fun add(
        items: List<TodoItem>, text: String, due: Long = 0L, list: String = "", starred: Boolean = false, now: Long = 0L,
        id: Long = nextId(items),
    ): List<TodoItem> {
        val clean = clean(text) ?: return items
        if (isFull(items)) return items
        return items + TodoItem(id, clean, due = due, list = cleanList(list), starred = starred, created = now)
    }

    fun replace(items: List<TodoItem>, item: TodoItem): List<TodoItem> = items.map { if (it.id == item.id) item else it }

    fun remove(items: List<TodoItem>, id: Long): List<TodoItem> = items.filter { it.id != id }

    fun clearDone(items: List<TodoItem>): List<TodoItem> = items.filter { !it.done }

    /** What was taken away, put back (what the list can still hold; one whose id is back already is not doubled). */
    fun restore(items: List<TodoItem>, removed: List<TodoItem>): List<TodoItem> {
        val ids = items.map { it.id }.toSet()
        return items + removed.filter { it.id !in ids }.take((MAX_ITEMS - items.size).coerceAtLeast(0))
    }

    /** [item] ticked or unticked at [now]. */
    fun toggled(item: TodoItem, now: Long): TodoItem =
        if (item.done) item.copy(done = false, completedAt = 0L) else item.copy(done = true, completedAt = now)

    /**
     * The next time of a thing that repeats, the first after [now] (a day or two missed do not bring back the days between). It moves on [every] days,
     * weeks, months or years; a weekly one with [days] chosen falls on the next of them; [fromDone] counts from the day of [now] and not from [due].
     */
    fun nextDue(
        due: Long, repeat: Repeat, now: Long, zone: ZoneId = ZoneId.systemDefault(), every: Int = 1, days: Int = 0, fromDone: Boolean = false,
    ): Long {
        if (repeat == Repeat.None || due == 0L) return 0L
        val step = every.coerceIn(1, MAX_EVERY).toLong()
        val limit = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        var at = Instant.ofEpochMilli(due).atZone(zone).toLocalDateTime()
        if (fromDone) at = limit.toLocalDate().atTime(at.toLocalTime())
        var guard = 0
        do {
            at = when {
                repeat == Repeat.Daily -> at.plusDays(step)
                repeat == Repeat.Weekly && days and ALL_DAYS != 0 -> nextChosenDay(at, days)
                repeat == Repeat.Weekly -> at.plusWeeks(step)
                repeat == Repeat.Yearly -> at.plusYears(step)
                else -> at.plusMonths(step)
            }
        } while (!at.isAfter(limit) && ++guard < MAX_CATCH_UP)
        return at.atZone(zone).toInstant().toEpochMilli()
    }

    private fun nextChosenDay(from: java.time.LocalDateTime, days: Int): java.time.LocalDateTime {
        var at = from.plusDays(1)
        repeat(7) { if (days shr (at.dayOfWeek.value - 1) and 1 == 1) return at; at = at.plusDays(1) }
        return from.plusWeeks(1)
    }

    private const val MAX_CATCH_UP = 4_000

    /** The new open copy a ticked item that repeats leaves behind (null when it does not repeat, or has no date). */
    fun spawn(done: TodoItem, id: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): TodoItem? {
        if (!done.done || done.repeat == Repeat.None || done.due == 0L) return null
        return done.copy(
            id = id, done = false, due = nextDue(done.due, done.repeat, now, zone, done.every, done.days, done.fromDone), reminderId = 0L, earlyId = 0L,
            created = now, order = 0L, completedAt = 0L, spent = 0L, subs = done.subs.map { it.copy(done = false) },
        )
    }

    /** When the alarm of [item] rings: its date, or for a day with no hour the hour the user chose for those ([allDayHour], none when it is not 0 to 23); 0 for no alarm. */
    fun ringAt(item: TodoItem, allDayHour: Int, zone: ZoneId = ZoneId.systemDefault()): Long = when {
        item.due == 0L -> 0L
        !item.allDay -> item.due
        allDayHour !in 0..23 -> 0L
        else -> Instant.ofEpochMilli(item.due).atZone(zone).toLocalDate().atTime(allDayHour, 0).atZone(zone).toInstant().toEpochMilli()
    }

    /** The first moment of the day of [at] (what a date with no hour is kept as). */
    fun startOfDay(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /** The day of [at] at 9:00 (what a day with no hour becomes when an hour is wanted). */
    fun morningOf(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    /** Whether [item] is open and past its time (a day with no hour is late from the next day). */
    fun isLate(item: TodoItem, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = !item.done && section(item, now, zone) == Section.Late

    fun section(item: TodoItem, now: Long, zone: ZoneId = ZoneId.systemDefault()): Section {
        if (item.due == 0L) return Section.NoDate
        val day = Instant.ofEpochMilli(item.due).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            day.isBefore(today) -> Section.Late
            day == today -> if (!item.allDay && item.due < now) Section.Late else Section.Today
            else -> Section.Later
        }
    }

    private fun placing(): Comparator<TodoItem> =
        compareBy<TodoItem> { it.order == 0L }.thenBy { it.order }.thenBy { it.priority.ordinal }.thenByDescending { it.starred }.thenBy { if (it.due == 0L) Long.MAX_VALUE else it.due }.thenBy { it.created }

    /** The open items of [list] (all of them when it is null) as the page shows them: by section, then the ones the user placed, then starred first, then by date. */
    fun open(items: List<TodoItem>, list: String?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Map<Section, List<TodoItem>> =
        items.filter { !it.done && (list == null || it.list == list) }
            .sortedWith(placing())
            .groupBy { section(it, now, zone) }
            .toSortedMap()

    /** The open items as groups under headings: [by] says which; [filter] and [query] leave some out. */
    fun groups(
        items: List<TodoItem>, list: String?, by: GroupBy, now: Long, filter: Filter = Filter.All, query: String = "",
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Group> {
        val shown = search(applyFilter(items.filter { !it.done && (list == null || it.list == list) }, filter, now, zone), query, now, zone).sortedWith(placing())
        return when (by) {
            GroupBy.Section -> shown.groupBy { section(it, now, zone) }.toSortedMap().map { (s, rows) -> Group("s:$s", s, null, null, rows) }
            GroupBy.Day -> shown.groupBy { if (it.due == 0L) null else Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate() }
                .toList().sortedWith(compareBy(nullsLast()) { it.first }).map { (d, rows) -> Group("d:${d ?: "none"}", null, d, null, rows) }
            GroupBy.List -> shown.groupBy { it.list }.toList().sortedWith(compareBy<Pair<String, List<TodoItem>>> { it.first.isNotEmpty() }.thenBy { it.first.lowercase() })
                .map { (l, rows) -> Group("l:$l", null, null, l, rows) }
        }
    }

    fun applyFilter(items: List<TodoItem>, filter: Filter, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<TodoItem> = when (filter) {
        Filter.All -> items
        Filter.Starred -> items.filter { it.starred }
        Filter.Late -> items.filter { isLate(it, now, zone) }
        Filter.Dated -> items.filter { it.due != 0L }
    }

    /** What a search says: the words, and the operators among them (`@list`, `!` for the starred, `tardi` or `late` for the late ones). */
    class Query(val text: String, val list: String?, val starred: Boolean, val late: Boolean) {
        val empty get() = text.isEmpty() && list == null && !starred && !late
    }

    fun parseQuery(query: String): Query {
        var list: String? = null
        var starred = false
        var late = false
        val words = mutableListOf<String>()
        query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { w ->
            when {
                w == "!" -> starred = true
                w.length > 1 && w[0] == '@' -> list = w.drop(1)
                w.equals("tardi", true) || w.equals("late", true) -> late = true
                else -> words += w
            }
        }
        return Query(words.joinToString(" "), list, starred, late)
    }

    /** The items that have the words of [query] (any case) in the text, the note, a step or the list, and pass its operators. */
    fun search(items: List<TodoItem>, query: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<TodoItem> {
        val q = parseQuery(query)
        if (q.empty) return items
        return items.filter {
            (q.list == null || it.list.startsWith(q.list, true)) && (!q.starred || it.starred) && (!q.late || isLate(it, now, zone)) &&
                (q.text.isEmpty() || it.text.contains(q.text, true) || it.note.contains(q.text, true) || it.list.contains(q.text, true) || it.subs.any { s -> s.text.contains(q.text, true) })
        }
    }

    /** The done items of [list], the last one done first (a missing time of completion falls back to the id). */
    fun finished(items: List<TodoItem>, list: String?, query: String = ""): List<TodoItem> =
        search(items.filter { it.done && (list == null || it.list == list) }, query).sortedWith(compareByDescending<TodoItem> { it.completedAt }.thenByDescending { it.id })

    /** [items] with the ones in [ids] placed one after the other in that order, as the page shows them after a drag. */
    fun reorder(items: List<TodoItem>, ids: List<Long>): List<TodoItem> {
        val place = ids.withIndex().associate { (i, id) -> id to i + 1L }
        return items.map { item -> place[item.id]?.let { item.copy(order = it) } ?: item }
    }

    /** [ids] with [id] moved by [delta] places (the step of the actions for a screen reader): as they are when it is at the end already. */
    fun moved(ids: List<Long>, id: Long, delta: Int): List<Long> {
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** The open items with a date, by the day they fall on (for the calendar, which only reads them). */
    fun byDay(items: List<TodoItem>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<TodoItem>> =
        items.filter { !it.done && it.due != 0L }.sortedBy { it.due }.groupBy { Instant.ofEpochMilli(it.due).atZone(zone).toLocalDate() }

    fun lists(items: List<TodoItem>): List<String> = items.map { it.list }.filter { it.isNotEmpty() }.distinct().sorted()

    fun openCount(items: List<TodoItem>): Int = items.count { !it.done }

    fun openCount(items: List<TodoItem>, list: String?): Int = items.count { !it.done && (list == null || it.list == list) }

    /** The list called [from] renamed (merged into [to] when that is a list already); a blank name leaves things as they are. */
    fun renameList(items: List<TodoItem>, from: String, to: String): List<TodoItem> {
        val name = cleanList(to)
        if (name.isEmpty()) return items
        return items.map { if (it.list == from) it.copy(list = name) else it }
    }

    /** The list called [name] taken away: its items go to the main list, none is lost. */
    fun deleteList(items: List<TodoItem>, name: String): List<TodoItem> = items.map { if (it.list == name) it.copy(list = "") else it }

    /** The open item with a date that comes first among those late or due in the next [hours]: the reminder the lock screen tells. */
    fun nextForLock(items: List<TodoItem>, now: Long, hours: Int = 24): TodoItem? =
        items.filter { !it.done && it.due != 0L && it.due <= now + hours * 3_600_000L }.minByOrNull { it.due }

    // --- many at once

    /** [items] with the ones in [ids] changed by [change]. */
    fun each(items: List<TodoItem>, ids: Set<Long>, change: (TodoItem) -> TodoItem): List<TodoItem> = items.map { if (it.id in ids) change(it) else it }

    fun setList(items: List<TodoItem>, ids: Set<Long>, list: String): List<TodoItem> = cleanList(list).let { name -> each(items, ids) { it.copy(list = name) } }

    /** The ones in [ids] given a date ([allDay] when it has no hour); the repeat goes when the date does. */
    fun setDue(items: List<TodoItem>, ids: Set<Long>, due: Long, allDay: Boolean = false): List<TodoItem> =
        each(items, ids) { if (due == 0L) it.copy(due = 0L, allDay = false, repeat = Repeat.None) else it.copy(due = due, allDay = allDay) }

    fun setStar(items: List<TodoItem>, ids: Set<Long>, starred: Boolean): List<TodoItem> = each(items, ids) { it.copy(starred = starred) }

    fun removeAll(items: List<TodoItem>, ids: Set<Long>): List<TodoItem> = items.filter { it.id !in ids }

    /** The done items of [list] (all lists when it is null) open again, as they were before they were ticked. */
    fun uncheckAll(items: List<TodoItem>, list: String?): List<TodoItem> = items.map { if (it.done && (list == null || it.list == list)) toggled(it, 0L) else it }

    /** [items] without the done ones that were done more than [days] days before [now] (0 or less keeps all; one with no time of completion is kept). */
    fun purge(items: List<TodoItem>, now: Long, days: Int): List<TodoItem> =
        if (days <= 0) items else items.filter { !(it.done && it.completedAt != 0L && it.completedAt < now - days * DAY_MS) }

    private const val DAY_MS = 86_400_000L

    private val LIST_SIGN = Regex("""^\s*(?:(?:[-*+•]|\d{1,3}[.)])\s+)?(?:\[[ xX]]\s*)?""")

    /** The things a pasted text holds, one per line: empty lines and the signs of a list ("- ", "* ", "1. ", a check box) left off. */
    fun lines(text: String): List<String> = text.lines().mapNotNull { clean(it.replace(LIST_SIGN, "")) }

    class Added(val items: List<TodoItem>, val added: Int, val skipped: Int)

    /** [items] with one new item for each of [texts] (ids from [firstId]); the ones that do not fit in the limit are counted in [Added.skipped]. */
    fun addAll(items: List<TodoItem>, texts: List<String>, due: Long, list: String, now: Long, firstId: Long): Added {
        var out = items
        var added = 0
        texts.forEach { t ->
            val next = add(out, t, due, list, now = now, id = firstId + added)
            if (next.size > out.size) { out = next; added++ }
        }
        return Added(out, added, texts.count { clean(it) != null } - added)
    }

    /** [subs] with the step at [index] moved by [delta] places (as they are at the end already). */
    fun moveSub(subs: List<Sub>, index: Int, delta: Int): List<Sub> {
        val to = index + delta
        if (index !in subs.indices || to !in subs.indices) return subs
        return subs.toMutableList().apply { add(to, removeAt(index)) }
    }

    /** [item] with [seconds] more spent on it. */
    fun spend(item: TodoItem, seconds: Long): TodoItem = item.copy(spent = item.spent + seconds.coerceAtLeast(0L))

    // --- how it went

    class Stats(val open: Int, val done: Int, val late: Int, val doneWeek: Int, val perDay: List<Int>, val streak: Int = 0, val perList: List<Pair<String, Int>> = emptyList())

    /** How many were done on each of the last [days] days (the last number is today), the totals, the days in a row with something done and what was done in each list. */
    fun stats(items: List<TodoItem>, now: Long, days: Int = 7, zone: ZoneId = ZoneId.systemDefault()): Stats {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val per = IntArray(days)
        val byList = HashMap<String, Int>()
        items.filter { it.done && it.completedAt != 0L }.forEach {
            val ago = java.time.temporal.ChronoUnit.DAYS.between(Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate(), today).toInt()
            if (ago in 0 until days) { per[days - 1 - ago]++; byList.merge(it.list, 1, Int::plus) }
        }
        return Stats(
            items.count { !it.done }, items.count { it.done }, items.count { isLate(it, now, zone) }, per.sum(), per.toList(), streak(items, now, zone),
            byList.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() }),
        )
    }

    /** The days in a row, ending today (or yesterday while nothing is done yet today), with at least one thing done. */
    fun streak(items: List<TodoItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val doneDays = items.filter { it.done && it.completedAt != 0L }.map { Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() }.toSet()
        var day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (day !in doneDays) day = day.minusDays(1)
        var n = 0
        while (day in doneDays) { n++; day = day.minusDays(1) }
        return n
    }

    /** What the day holds: [open] is what is for today and not done, [late] what is overdue, [done] what was ticked today. */
    class Day(val open: Int, val late: Int, val done: Int) {
        val total get() = open + late + done
        val progress get() = if (total == 0) 0f else done.toFloat() / total
    }

    fun today(items: List<TodoItem>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Day {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val open = items.filter { !it.done }
        return Day(
            open.count { section(it, now, zone) == Section.Today },
            open.count { isLate(it, now, zone) },
            items.count { it.done && it.completedAt != 0L && Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() == day },
        )
    }

    // --- JSON

    fun encode(items: List<TodoItem>): String = JSONArray().also { array -> items.forEach { array.put(encodeItem(it)) } }.toString()

    private fun encodeItem(it: TodoItem): JSONObject = JSONObject().put("id", it.id).put("text", it.text).put("done", it.done).put("due", it.due).put("star", it.starred)
        .put("list", it.list).put("rid", it.reminderId).put("created", it.created).put("ord", it.order).also { o ->
            if (it.completedAt != 0L) o.put("doneAt", it.completedAt)
            if (it.note.isNotEmpty()) o.put("note", it.note)
            if (it.repeat != Repeat.None) o.put("rep", it.repeat.name)
            if (it.priority != Priority.Normal) o.put("pri", it.priority.name)
            if (it.every > 1) o.put("ev", it.every)
            if (it.days != 0) o.put("dm", it.days)
            if (it.fromDone) o.put("fd", true)
            if (it.earlyMin != 0) o.put("em", it.earlyMin)
            if (it.earlyId != 0L) o.put("eid", it.earlyId)
            if (it.allDay) o.put("ad", true)
            if (it.spent != 0L) o.put("sp", it.spent)
            if (it.files.isNotEmpty()) o.put("fl", JSONArray(it.files))
            if (it.subs.isNotEmpty()) o.put("subs", JSONArray().also { a -> it.subs.forEach { s -> a.put(JSONObject().put("t", s.text).put("d", s.done)) } })
        }

    private fun decodeItem(o: JSONObject): TodoItem? {
        val text = clean(o.getString("text")) ?: return null
        val subs = o.optJSONArray("subs")?.let { a ->
            (0 until minOf(a.length(), MAX_SUBS)).mapNotNull { i ->
                a.optJSONObject(i)?.let { s -> s.optString("t").trim().take(MAX_SUB_TEXT).takeIf { t -> t.isNotEmpty() }?.let { t -> Sub(t, s.optBoolean("d")) } }
            }
        }.orEmpty()
        return TodoItem(
            o.getLong("id"), text, o.optBoolean("done"), o.optLong("due"), o.optBoolean("star"),
            cleanList(o.optString("list")), o.optLong("rid"), o.optLong("created"), o.optLong("ord"),
            o.optLong("doneAt"), cleanNote(o.optString("note")), Repeat.entries.firstOrNull { r -> r.name == o.optString("rep") } ?: Repeat.None, subs,
            Priority.entries.firstOrNull { p -> p.name == o.optString("pri") } ?: Priority.Normal,
            o.optInt("ev", 1).coerceIn(1, MAX_EVERY), o.optInt("dm").and(ALL_DAYS), o.optBoolean("fd"),
            o.optInt("em").coerceIn(0, MAX_EARLY_MIN), o.optLong("eid"), o.optBoolean("ad"), o.optLong("sp").coerceAtLeast(0L),
            // A name from a backup is never trusted: it becomes a path.
            TodoAttach.clean(o.optJSONArray("fl")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()),
        )
    }

    fun decode(json: String?): List<TodoItem> = runCatching {
        val array = JSONArray(json ?: return emptyList())
        (0 until minOf(array.length(), MAX_ITEMS)).mapNotNull { i -> runCatching { decodeItem(array.getJSONObject(i)) }.getOrNull() }
    }.getOrDefault(emptyList())

    /** Whether [json] is a list that [decode] reads whole: nothing damaged, nothing past the limit. A blank or missing text is a valid empty list. */
    fun intact(json: String?): Boolean {
        if (json.isNullOrBlank()) return true
        return runCatching {
            val array = JSONArray(json)
            array.length() <= MAX_ITEMS && (0 until array.length()).all { decodeItem(array.getJSONObject(it)) != null }
        }.getOrDefault(false)
    }
}
