package com.metrowin.launcher.todo

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import com.metrowin.launcher.calendar.Ics
import java.time.format.DateTimeFormatter

/** The things to do as text for other apps: Markdown, todo.txt, CSV and iCalendar (VTODO) out and in. Pure, so it is tested. */
object TodoFormats {
    enum class Format(val extension: String, val mime: String) { Markdown("md", "text/markdown"), TodoTxt("txt", "text/plain"), Csv("csv", "text/csv"), Ics("ics", "text/calendar") }

    private val dateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val day = DateTimeFormatter.ISO_LOCAL_DATE

    fun export(items: List<TodoItem>, format: Format, zone: ZoneId = ZoneId.systemDefault()): String = when (format) {
        Format.Markdown -> markdown(items, zone)
        Format.TodoTxt -> todoTxt(items, zone)
        Format.Csv -> csv(items, zone)
        Format.Ics -> ics(items, zone)
    }

    private fun at(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    /** The date of [item] as written in a file: the day alone when it has no hour. */
    private fun dueText(item: TodoItem, zone: ZoneId) = if (item.allDay) day.format(at(item.due, zone)) else dateTime.format(at(item.due, zone))

    private fun markdown(items: List<TodoItem>, zone: ZoneId): String = buildString {
        // The main list first, with no heading; then every named list under its own.
        items.groupBy { it.list }.toList().sortedBy { it.first.isNotEmpty() }.forEach { (list, rows) ->
            if (list.isNotEmpty()) append("\n## ").append(list).append('\n')
            rows.forEach { item ->
                append("- [").append(if (item.done) 'x' else ' ').append("] ").append(item.text)
                if (item.due != 0L) append(" [due: ").append(dueText(item, zone)).append(']')
                if (item.starred) append(" [star]")
                if (item.repeat != Repeat.None) append(" [repeat: ").append(item.repeat.name.lowercase()).append(']')
                if (item.repeat != Repeat.None && item.every > 1) append(" [every: ").append(item.every).append(']')
                if (item.priority != Priority.Normal) append(" [priority: ").append(item.priority.name.lowercase()).append(']')
                append('\n')
                if (item.note.isNotEmpty()) item.note.lines().forEach { append("  > ").append(it).append('\n') }
                item.subs.forEach { append("  - [").append(if (it.done) 'x' else ' ').append("] ").append(it.text).append('\n') }
            }
        }
    }.trimStart('\n')

    /** todo.txt: "(A)" is a star, "x" a done one; the list is "+name" (spaces become "_") and the date "due:" with the hour as "at:". */
    private fun todoTxt(items: List<TodoItem>, zone: ZoneId): String = buildString {
        items.forEach { item ->
            if (item.done) append("x ")
            else if (item.starred) append("(A) ")
            (item.created.takeIf { it != 0L } ?: item.completedAt).takeIf { it != 0L }?.let { append(day.format(at(it, zone))).append(' ') }
            append(item.text)
            if (item.list.isNotEmpty()) append(" +").append(item.list.replace(' ', '_'))
            if (item.due != 0L) {
                val t = at(item.due, zone)
                append(" due:").append(day.format(t))
                if (!item.allDay) append(" at:").append(t.toLocalTime().toString())
            }
            append('\n')
        }
    }

    private fun csv(items: List<TodoItem>, zone: ZoneId): String = buildString {
        append("text,done,due,starred,list,note\n")
        fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
        items.forEach {
            append(cell(it.text)).append(',').append(it.done).append(',').append(if (it.due == 0L) "" else dueText(it, zone)).append(',')
                .append(it.starred).append(',').append(cell(it.list)).append(',').append(cell(it.note)).append('\n')
        }
    }

    // --- in

    private val mdLine = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s+(.*)$""")
    private val mdTag = Regex("""\s*\[(due|repeat|every|priority): ?([^\]]*)]|\s*\[star]""")

    /**
     * The things to do in [text], as items with id 0 (the caller gives them ids): Markdown check lists or todo.txt, whichever it is.
     * A line that is neither is skipped; the limits of text and list are the usual ones.
     */
    fun parse(text: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<TodoItem> {
        if (text.contains("BEGIN:VTODO", true)) return parseIcs(text, now, zone)
        val lines = text.lines()
        if (lines.firstOrNull { it.isNotBlank() }?.trim()?.lowercase()?.startsWith("text,done") == true) return parseCsv(text, now, zone)
        return if (lines.any { mdLine.matches(it) }) parseMarkdown(lines, now, zone) else parseTodoTxt(lines, now, zone)
    }

    private fun parseMarkdown(lines: List<String>, now: Long, zone: ZoneId): List<TodoItem> {
        val out = mutableListOf<TodoItem>()
        var list = ""
        for (line in lines) {
            if (line.startsWith("#")) { list = Todos.cleanList(line.trimStart('#')); continue }
            val m = mdLine.matchEntire(line)
            val trimmed = line.trim()
            if (m != null && m.groupValues[1].isEmpty()) {
                var body = m.groupValues[3]
                var due = 0L
                var star = false
                var repeat = Repeat.None
                var allDay = false
                var every = 1
                var priority = Priority.Normal
                mdTag.findAll(body).forEach { t ->
                    when {
                        t.value.trim() == "[star]" -> star = true
                        t.groupValues[1] == "due" -> parseDateTime(t.groupValues[2].trim(), zone).let { due = it.first; allDay = it.second }
                        t.groupValues[1] == "every" -> every = (t.groupValues[2].trim().toIntOrNull() ?: 1).coerceIn(1, Todos.MAX_EVERY)
                        t.groupValues[1] == "priority" -> priority = Priority.entries.firstOrNull { it.name.equals(t.groupValues[2].trim(), true) } ?: Priority.Normal
                        t.groupValues[1] == "repeat" -> repeat = Repeat.entries.firstOrNull { it.name.equals(t.groupValues[2].trim(), true) } ?: Repeat.None
                    }
                }
                body = mdTag.replace(body, "")
                val clean = Todos.clean(body) ?: continue
                out += TodoItem(0, clean, m.groupValues[2] != " ", due, star, list, created = now, completedAt = if (m.groupValues[2] != " ") now else 0L, repeat = repeat,
                    priority = priority, every = if (repeat == Repeat.None) 1 else every, allDay = allDay && due != 0L)
            } else if (m != null && out.isNotEmpty()) {
                val last = out.last()
                val sub = m.groupValues[3].trim().take(Todos.MAX_SUB_TEXT)
                if (sub.isNotEmpty() && last.subs.size < Todos.MAX_SUBS) out[out.lastIndex] = last.copy(subs = last.subs + Sub(sub, m.groupValues[2] != " "))
            } else if (trimmed.startsWith(">") && out.isNotEmpty()) {
                val last = out.last()
                out[out.lastIndex] = last.copy(note = Todos.cleanNote(if (last.note.isEmpty()) trimmed.removePrefix(">").trim() else last.note + "\n" + trimmed.removePrefix(">").trim()))
            }
        }
        return out
    }

    private val SPACES = Regex("\\s+")
    private val ISO_DAY = Regex("""\d{4}-\d{2}-\d{2}""")

    private fun parseTodoTxt(lines: List<String>, now: Long, zone: ZoneId): List<TodoItem> = lines.mapNotNull { raw ->
        var words = raw.trim().split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return@mapNotNull null
        val done = words.first() == "x"
        if (done) words = words.drop(1)
        val star = words.firstOrNull()?.let { it.length == 3 && it[0] == '(' && it[2] == ')' && it[1] in 'A'..'Z' } == true
        if (star) words = words.drop(1)
        // Up to two leading dates (completion, creation) are not part of the text.
        while (words.isNotEmpty() && ISO_DAY.matches(words.first())) words = words.drop(1)
        var list = ""
        var dueDay: LocalDate? = null
        var dueTime: LocalTime? = null
        val text = words.filter { w ->
            when {
                w.startsWith("+") && w.length > 1 -> { if (list.isEmpty()) list = Todos.cleanList(w.drop(1).replace('_', ' ')); false }
                w.startsWith("due:") -> { dueDay = runCatching { LocalDate.parse(w.drop(4)) }.getOrNull(); false }
                w.startsWith("at:") -> { dueTime = runCatching { LocalTime.parse(w.drop(3)) }.getOrNull(); false }
                else -> true
            }
        }.joinToString(" ")
        val clean = Todos.clean(text) ?: return@mapNotNull null
        val due = dueDay?.let { (if (dueTime == null) it.atStartOfDay() else it.atTime(dueTime)).atZone(zone).toInstant().toEpochMilli() } ?: 0L
        TodoItem(0, clean, done, due, star, list, created = now, completedAt = if (done) now else 0L, allDay = due != 0L && dueTime == null)
    }

    /** The moment in [text] and whether it is a day with no hour ("2026-11-03" alone). */
    private fun parseDateTime(text: String, zone: ZoneId): Pair<Long, Boolean> = runCatching {
        LocalDateTime.parse(text, dateTime).atZone(zone).toInstant().toEpochMilli() to false
    }.getOrElse {
        runCatching { LocalDate.parse(text).atStartOfDay(zone).toInstant().toEpochMilli() to true }.getOrDefault(0L to false)
    }

    // --- CSV

    /** The rows of [text] as CSV: a cell in quotes may hold commas, line breaks and doubled quotes. */
    fun csvRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row.add(cell.toString()); cell.setLength(0) }
        fun endRow() { endCell(); if (row.any { it.isNotEmpty() }) rows.add(row); row = ArrayList() }
        while (i < text.length && rows.size <= Todos.MAX_ITEMS) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                quoted -> cell.append(c)
                c == ',' -> endCell()
                c == '\n' -> endRow()
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** The things in a CSV like the one [export] writes: the columns are found by the names in the first row. */
    private fun parseCsv(text: String, now: Long, zone: ZoneId): List<TodoItem> {
        val rows = csvRows(text.removePrefix("\uFEFF"))
        val head = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return emptyList()
        fun col(name: String) = head.indexOf(name)
        val cText = col("text")
        val cDone = col("done")
        val cDue = col("due")
        val cStar = col("starred")
        val cList = col("list")
        val cNote = col("note")
        if (cText < 0) return emptyList()
        return rows.drop(1).mapNotNull { r ->
            fun get(c: Int) = if (c in r.indices) r[c].trim() else ""
            val clean = Todos.clean(get(cText)) ?: return@mapNotNull null
            val done = get(cDone).equals("true", true)
            val (due, allDay) = parseDateTime(get(cDue), zone)
            TodoItem(
                0, clean, done, due, get(cStar).equals("true", true), Todos.cleanList(get(cList)), created = now, completedAt = if (done) now else 0L,
                note = Todos.cleanNote(if (cNote in r.indices) r[cNote] else ""), allDay = allDay && due != 0L,
            )
        }
    }

    // --- iCalendar (VTODO)

    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private val dayCompact = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val byDay = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private val freq = mapOf(Repeat.Daily to "DAILY", Repeat.Weekly to "WEEKLY", Repeat.Monthly to "MONTHLY", Repeat.Yearly to "YEARLY")

    private fun ics(items: List<TodoItem>, zone: ZoneId): String {
        val out = StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//MetroWin Launcher//To do//EN\r\n")
        val made = stamp.format(Instant.now().atZone(ZoneOffset.UTC))
        items.forEach { it ->
            Ics.line(out, "BEGIN:VTODO")
            Ics.line(out, "UID:${it.id}-${it.created}@metrowin-todo")
            Ics.line(out, "DTSTAMP:$made")
            Ics.line(out, "SUMMARY:" + Ics.escape(it.text))
            if (it.due != 0L) {
                if (it.allDay) Ics.line(out, "DUE;VALUE=DATE:" + dayCompact.format(Instant.ofEpochMilli(it.due).atZone(zone)))
                else Ics.line(out, "DUE:" + stamp.format(Instant.ofEpochMilli(it.due).atZone(ZoneOffset.UTC)))
            }
            if (it.done) {
                Ics.line(out, "STATUS:COMPLETED")
                if (it.completedAt != 0L) Ics.line(out, "COMPLETED:" + stamp.format(Instant.ofEpochMilli(it.completedAt).atZone(ZoneOffset.UTC)))
            } else Ics.line(out, "STATUS:NEEDS-ACTION")
            when (it.priority) { Priority.High -> Ics.line(out, "PRIORITY:1"); Priority.Low -> Ics.line(out, "PRIORITY:9"); Priority.Normal -> Unit }
            if (it.starred) Ics.line(out, "X-METROWIN-STAR:1")
            if (it.list.isNotEmpty()) Ics.line(out, "CATEGORIES:" + Ics.escape(it.list))
            if (it.note.isNotEmpty()) Ics.line(out, "DESCRIPTION:" + Ics.escape(it.note))
            freq[it.repeat]?.let { f ->
                var rule = "FREQ=$f"
                if (it.every > 1) rule += ";INTERVAL=${it.every}"
                if (it.repeat == Repeat.Weekly && it.days != 0) rule += ";BYDAY=" + byDay.filterIndexed { i, _ -> it.days shr i and 1 == 1 }.joinToString(",")
                Ics.line(out, "RRULE:$rule")
            }
            Ics.line(out, "END:VTODO")
        }
        Ics.line(out, "END:VCALENDAR")
        return out.toString()
    }

    private fun parseIcs(text: String, now: Long, zone: ZoneId): List<TodoItem> {
        val lines = text.take(Ics.MAX_CHARS).replace("\r\n", "\n").replace("\r", "\n").replace(Regex("\n[ \t]"), "").split('\n')
        val out = ArrayList<TodoItem>()
        var props: HashMap<String, Pair<Map<String, String>, String>>? = null
        for (raw in lines) {
            val colon = raw.indexOf(':')
            if (colon <= 0) continue
            val head = raw.substring(0, colon).split(';')
            val name = head[0].uppercase()
            val params = head.drop(1).mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it).uppercase() to p.substring(it + 1).trim('"') } }.toMap()
            val value = raw.substring(colon + 1)
            when {
                name == "BEGIN" && value.equals("VTODO", true) -> props = HashMap()
                name == "END" && value.equals("VTODO", true) -> { props?.let { icsItem(it, now, zone) }?.let { if (out.size < Todos.MAX_ITEMS) out += it }; props = null }
                name == "BEGIN" || name == "END" -> Unit
                props != null && name !in props -> props[name] = params to value
            }
        }
        return out
    }

    private fun icsItem(p: Map<String, Pair<Map<String, String>, String>>, now: Long, zone: ZoneId): TodoItem? {
        val clean = Todos.clean(Ics.unescape(p["SUMMARY"]?.second.orEmpty())) ?: return null
        if (p["STATUS"]?.second.equals("CANCELLED", true)) return null
        val dueField = p["DUE"] ?: p["DTSTART"]
        val allDay = dueField != null && (dueField.first["VALUE"].equals("DATE", true) || dueField.second.length == 8)
        val due = dueField?.let { (params, value) ->
            if (allDay) runCatching { LocalDate.parse(value.take(8), dayCompact).atStartOfDay(zone).toInstant().toEpochMilli() }.getOrNull() else Ics.moment(value, params, zone)
        } ?: 0L
        val done = p["STATUS"]?.second.equals("COMPLETED", true) || p.containsKey("COMPLETED")
        val completed = p["COMPLETED"]?.let { (params, value) -> Ics.moment(value, params, zone) } ?: now
        val priority = when (p["PRIORITY"]?.second?.trim()?.toIntOrNull()) { in 1..4 -> Priority.High; in 6..9 -> Priority.Low; else -> Priority.Normal }
        val rule = p["RRULE"]?.second.orEmpty().uppercase().split(';').mapNotNull { part -> part.indexOf('=').takeIf { it > 0 }?.let { part.substring(0, it) to part.substring(it + 1) } }.toMap()
        val repeat = if (due == 0L) Repeat.None else freq.entries.firstOrNull { it.value == rule["FREQ"] }?.key ?: Repeat.None
        val mask = if (repeat == Repeat.Weekly) rule["BYDAY"].orEmpty().split(',').fold(0) { acc, d -> byDay.indexOf(d.takeLast(2)).let { i -> if (i >= 0) acc or (1 shl i) else acc } } else 0
        return TodoItem(
            0, clean, done, due, p["X-METROWIN-STAR"] != null, Todos.cleanList(Ics.unescape(p["CATEGORIES"]?.second.orEmpty()).substringBefore(',')),
            created = now, completedAt = if (done) completed ?: now else 0L, note = Todos.cleanNote(Ics.unescape(p["DESCRIPTION"]?.second.orEmpty())),
            repeat = repeat, priority = priority, every = if (repeat == Repeat.None) 1 else (rule["INTERVAL"]?.toIntOrNull() ?: 1).coerceIn(1, Todos.MAX_EVERY),
            days = mask, allDay = allDay && due != 0L,
        )
    }

    /** [items] with the ones in [drafts] added (ids given, the ones already there with the same text, list and state skipped, the limit kept). */
    fun merge(items: List<TodoItem>, drafts: List<TodoItem>, firstId: Long): List<TodoItem> {
        var id = maxOf(firstId, Todos.nextId(items))
        val known = items.map { Triple(it.text.lowercase(), it.list, it.done) }.toMutableSet()
        val added = mutableListOf<TodoItem>()
        for (d in drafts) {
            if (items.size + added.size >= Todos.MAX_ITEMS) break
            if (!known.add(Triple(d.text.lowercase(), d.list, d.done))) continue
            added += d.copy(id = id++)
        }
        return items + added
    }
}
