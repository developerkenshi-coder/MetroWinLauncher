package com.metrowin.launcher.calendar

import androidx.annotation.StringRes
import com.metrowin.launcher.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** A repeat rule made by the user: every [interval] days, weeks, months or years, on some [days] of the week (weeks only), for [count] times or until [until]. */
data class RepeatSpec(val freq: String, val interval: Int = 1, val days: Set<DayOfWeek> = emptySet(), val count: Int = 0, val until: LocalDate? = null)

/** Writes and reads the RRULE of a repeating event. Pure, so it is tested. */
object Rrule {
    val FREQS = listOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")
    private val CODES = mapOf(DayOfWeek.MONDAY to "MO", DayOfWeek.TUESDAY to "TU", DayOfWeek.WEDNESDAY to "WE", DayOfWeek.THURSDAY to "TH", DayOfWeek.FRIDAY to "FR", DayOfWeek.SATURDAY to "SA", DayOfWeek.SUNDAY to "SU")
    private val UTC_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd")

    /** The rule of [spec]; a count wins over an end date. An all-day event ends on a date, a timed one at the end of that day in UTC. */
    fun build(spec: RepeatSpec, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
        val out = StringBuilder("FREQ=").append(spec.freq.takeIf { it in FREQS } ?: "DAILY")
        val interval = spec.interval.coerceIn(1, 99)
        if (interval > 1) out.append(";INTERVAL=").append(interval)
        if (spec.freq == "WEEKLY" && spec.days.isNotEmpty()) out.append(";BYDAY=").append(spec.days.sortedBy { it.value }.joinToString(",") { CODES.getValue(it) })
        if (spec.count > 0) out.append(";COUNT=").append(spec.count.coerceAtMost(999))
        else spec.until?.let { day ->
            out.append(";UNTIL=").append(
                if (allDay) DAY.format(day) else UTC_STAMP.format(day.plusDays(1).atStartOfDay(zone).minusSeconds(1).withZoneSameInstant(ZoneOffset.UTC)),
            )
        }
        return out.toString()
    }

    /** The spec of [rule], or null when it says something this form cannot say (months of the year, nth weekday...): such a rule is then left as it is. */
    fun parse(rule: String): RepeatSpec? {
        val parts = rule.trim().uppercase().split(';').filter { it.isNotEmpty() }.mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it) to p.substring(it + 1) } }.toMap()
        val freq = parts["FREQ"]?.takeIf { it in FREQS } ?: return null
        if (parts.keys.any { it !in setOf("FREQ", "INTERVAL", "BYDAY", "COUNT", "UNTIL", "WKST") }) return null
        val interval = parts["INTERVAL"]?.let { it.toIntOrNull() ?: return null } ?: 1
        val count = parts["COUNT"]?.let { it.toIntOrNull() ?: return null } ?: 0
        val days = parts["BYDAY"]?.split(',')?.map { c -> CODES.entries.firstOrNull { it.value == c }?.key ?: return null }?.toSet().orEmpty()
        if (days.isNotEmpty() && freq != "WEEKLY") return null
        val until = parts["UNTIL"]?.let { u -> runCatching { LocalDate.parse(u.take(8), DAY) }.getOrNull() ?: return null }
        return RepeatSpec(freq, interval.coerceAtLeast(1), days, count.coerceAtLeast(0), until)
    }
}

/** A few ready events: a name, a length, whether it lasts the whole day, and the reminder (minutes before) it brings. */
enum class EventTemplate(@param:StringRes val label: Int, val minutes: Int, val allDay: Boolean = false, val reminder: Int? = null) {
    Meeting(R.string.cal_tpl_meeting, 30, reminder = 10),
    Lunch(R.string.cal_tpl_lunch, 60, reminder = 30),
    Call(R.string.cal_tpl_call, 15, reminder = 10),
    Reminder(R.string.cal_tpl_day, 0, allDay = true);

    /** The end of an event of this kind that starts at [start] (a day-long one keeps the end of the form). */
    fun end(start: Long): Long = start + minutes * 60_000L
}

/** What the calendar does that is not about showing days: sharing, copying, conflicts, free time. Pure, so it is tested. */
object CalendarTools {
    /** The days of the agenda that can be chosen. */
    val AGENDA_CHOICES = listOf(30, 120, 365)

    /** The agenda length for a stored value: anything that is not one of the choices is the usual 120. */
    fun agendaDays(value: Int): Int = if (value in AGENDA_CHOICES) value else CalendarDefaults.AGENDA_DAYS

    /** The first day of the week: [pref] is "MONDAY" or "SUNDAY", anything else follows the phone ([system]). */
    fun firstDay(pref: String, system: DayOfWeek): DayOfWeek = when (pref) { "MONDAY" -> DayOfWeek.MONDAY; "SUNDAY" -> DayOfWeek.SUNDAY; else -> system }

    /** The end of the day of [start] in [zone], as the last minute of it (for "until the end of the day"); never before [start] plus a minute. */
    fun endOfDay(start: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val end = Instant.ofEpochMilli(start).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 60_000L
        return maxOf(end, start + CalendarDefaults.MIN_EVENT_MS)
    }

    /** The timed events of [events] that [event] overlaps (not itself, not all-day ones: those are not a clash). */
    fun conflicts(events: List<CalEvent>, event: CalEvent): List<CalEvent> {
        if (event.allDay) return emptyList()
        return events.filter { !it.allDay && !it.birthday && !it.holiday && !(it.id == event.id && event.id != 0L) && it.start < event.end && it.end > event.start }
    }

    /** [event] moved to start on [day] at the same time of the day (or, all-day, on that date) and as long as before, as a new event that does not repeat. */
    fun copyTo(event: CalEvent, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): CalEvent {
        val start = if (event.allDay) CalendarLogic.startOf(day, true)
        else ZonedDateTime.ofInstant(Instant.ofEpochMilli(event.start), zone).with(day).toInstant().toEpochMilli()
        return event.copy(id = 0L, start = start, end = start + (event.end - event.start), recurring = false, rule = "", readOnly = false, status = 1, selfStatus = 0)
    }

    /** The first stretch of at least [minLength] minutes free between the minutes [from] and [to] of a day, in the [days] days from [now]: as (start, end) moments. */
    fun nextFree(events: List<CalEvent>, now: Long, days: Int, zone: ZoneId, from: Int, to: Int, minLength: Int): Pair<Long, Long>? {
        val first = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        for (i in 0 until days) {
            val day = first.plusDays(i.toLong())
            for ((a, b) in CalendarLogic.freeSlots(events, day, zone, from, to, minLength)) {
                val s = CalendarLogic.timeAt(day, a, zone)
                val e = CalendarLogic.timeAt(day, b, zone)
                // Today a stretch already begun starts at the next five minutes.
                val begin = if (now > s) (now + 299_999L) / 300_000L * 300_000L else s
                if (e - begin >= minLength * 60_000L) return begin to e
            }
        }
        return null
    }

    /** The events of [month] that are on any of its days, to say how many a page has. */
    fun countIn(events: List<CalEvent>, month: java.time.YearMonth, zone: ZoneId = ZoneId.systemDefault()): Int =
        events.count { e -> CalendarLogic.days(e, zone).let { it.start <= month.atEndOfMonth() && it.endInclusive >= month.atDay(1) } }

    /** An event as a text to read in a message: title, when, place, notes. [day] and [time] write dates and hours. */
    fun shareText(e: CalEvent, zone: ZoneId, day: DateTimeFormatter, time: DateTimeFormatter): String {
        val span = CalendarLogic.days(e, zone)
        val whenText = if (e.allDay) day.format(span.start) + if (span.endInclusive != span.start) " – " + day.format(span.endInclusive) else ""
        else {
            val s = Instant.ofEpochMilli(e.start).atZone(zone)
            val en = Instant.ofEpochMilli(e.end).atZone(zone)
            day.format(s) + ", " + time.format(s) + " – " + (if (en.toLocalDate() == s.toLocalDate()) "" else day.format(en) + ", ") + time.format(en)
        }
        return listOf(e.title, whenText, e.location, "", e.description).joinToString("\n") { it }.replace(Regex("\n{3,}"), "\n\n").trim()
    }
}

/** A phone number, an e-mail address or a web page found in a text of an event. */
data class FoundLink(val kind: Kind, val value: String) {
    enum class Kind { Phone, Mail }
}

/** Finds what a text of an event can open in the Phone and the Mail. Pure, so it is tested. */
object CalendarLinks {
    private val MAIL = Regex("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,190}\\.[A-Za-z]{2,24}")
    private val PHONE = Regex("(?<![\\w@.])\\+?\\d[\\d ./()-]{5,18}\\d(?![\\w@])")

    /** The mail addresses and phone numbers of [texts], each once, at most [limit]. A date such as 2026-12-12 is not a number: 7 to 15 digits are needed. */
    fun find(vararg texts: String, limit: Int = 6): List<FoundLink> {
        val out = LinkedHashSet<FoundLink>()
        for (t in texts) {
            MAIL.findAll(t).forEach { out += FoundLink(FoundLink.Kind.Mail, it.value) }
            val noMail = MAIL.replace(t, " ")
            PHONE.findAll(noMail).forEach { m ->
                val digits = m.value.count { it.isDigit() }
                val isDate = Regex("\\d{4}[-./]\\d{1,2}[-./]\\d{1,2}|\\d{1,2}[-./]\\d{1,2}[-./]\\d{2,4}").matches(m.value.trim())
                if (digits in 7..15 && !isDate) out += FoundLink(FoundLink.Kind.Phone, m.value.trim())
            }
        }
        return out.take(limit)
    }

    /** The number as the dialer wants it: digits and a leading plus. */
    fun dialable(number: String): String = number.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '+') }
}
