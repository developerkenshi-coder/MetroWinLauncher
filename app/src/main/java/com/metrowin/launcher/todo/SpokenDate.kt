package com.metrowin.launcher.todo

import com.metrowin.launcher.data.WhenParser
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The time and the day a phrase says: "buy milk tomorrow at 6 pm" is "buy milk" for tomorrow 18:00. The words of the six languages of the
 * launcher: today, tomorrow and the day after; a weekday ("friday", "next friday"); a length of time ("in 2 hours", "in 3 days"); a day and a month
 * ("15 March", "March 15"); an hour. A number is read as an hour only after "at" (or its word) or with a colon, so "2 apples" stays whole.
 */
object SpokenDate {
    /** [allDay]: a day was said and no hour, and the caller asked for such a date to be kept as a day. */
    class Result(val text: String, val due: Long, val allDay: Boolean = false)

    private val dayWords = mapOf(
        0 to listOf("today", "oggi", "heute", "hoy", "hoje", "aujourd'hui", "aujourd’hui"),
        1 to listOf("tomorrow", "domani", "morgen", "mañana", "manana", "amanhã", "amanha", "demain"),
        2 to listOf("day after tomorrow", "dopodomani", "übermorgen", "pasado mañana", "depois de amanhã", "après-demain", "apres-demain"),
    )
    private val clock = Regex(
        """(?:(?<![\p{L}])(?:at|alle|ore|à|um|a las|a la|às|as)\s+)(\d{1,2})(?:\s*[:.h]\s*(\d{2}))?(?:\s*(am|pm))?\b|\b(\d{1,2})\s*[:.h]\s*(\d{2})(?:\s*(am|pm))?\b|\b(\d{1,2})\s*(am|pm)\b""",
        RegexOption.IGNORE_CASE,
    )
    private const val MORNING = 9

    // The words below are matched on the text with the accents taken off and in lower case (the same length as the text, see WhenParser.fold).
    private val weekdays = listOf(
        DayOfWeek.MONDAY to "lunedi|monday|montag|lunes|lundi|segunda(?:-feira)?",
        DayOfWeek.TUESDAY to "martedi|tuesday|dienstag|martes|mardi|terca(?:-feira)?",
        DayOfWeek.WEDNESDAY to "mercoledi|wednesday|mittwoch|miercoles|mercredi|quarta(?:-feira)?",
        DayOfWeek.THURSDAY to "giovedi|thursday|donnerstag|jueves|jeudi|quinta(?:-feira)?",
        DayOfWeek.FRIDAY to "venerdi|friday|freitag|viernes|vendredi|sexta(?:-feira)?",
        DayOfWeek.SATURDAY to "sabato|saturday|samstag|sonnabend|sabado|samedi",
        DayOfWeek.SUNDAY to "domenica|sunday|sonntag|domingo|dimanche",
    )
    private const val ARTICLE = """(?:(?:on|il|am|el|le|no|na|em|den|the)\s+)?"""
    private const val NEXT_WORD = """next|prossim[oa]|nachste[nms]?|proxim[oa]|prochain[e]?"""
    private val weekday = Regex(
        """(?<![a-z])$ARTICLE(?:($NEXT_WORD)\s+)?(${weekdays.joinToString("|") { it.second }})(?:\s+($NEXT_WORD))?(?![a-z-])""",
    )

    private val months = listOf(
        1 to "january|gennaio|januar|enero|janvier|janeiro",
        2 to "february|febbraio|februar|febrero|fevrier|fevereiro",
        3 to "march|marzo|marz|mars|marco",
        4 to "april|aprile|abril|avril",
        5 to "may|maggio|mai|mayo|maio",
        6 to "june|giugno|juni|junio|juin|junho",
        7 to "july|luglio|juli|julio|juillet|julho",
        8 to "august|agosto|aout",
        9 to "september|settembre|septiembre|setiembre|septembre|setembro",
        10 to "october|ottobre|oktober|octubre|octobre|outubro",
        11 to "november|novembre|noviembre|novembro",
        12 to "december|dicembre|dezember|diciembre|decembre|dezembro",
    )
    private val monthNames = months.flatMap { (n, names) -> names.split('|').map { it to n } }.toMap()
    private val monthAlt = monthNames.keys.sortedByDescending { it.length }.joinToString("|")
    private val dayMonth = Regex("""(?<![\d:.])$ARTICLE(\d{1,2})(?:st|nd|rd|th|er|[°º])?\.?\s+(?:(?:de|di|of|d)\s+)?($monthAlt)(?![a-z])(?:\s+(?:de\s+)?(\d{4}))?""")
    private val monthDay = Regex("""(?<![a-z])($monthAlt)\s+(\d{1,2})(?:st|nd|rd|th)?(?![\d:])(?:,?\s+(\d{4}))?""")

    private const val UNITS = """(min\w*)|(or[ae]|hours?|hrs?|h|stunden?|std|horas?|heures?)|(giorn[oi]|days?|tage?n?|dias?|jours?)|(settiman[ae]|weeks?|wochen?|semanas?|semaines?)|(mes(?:e|i|es)?|months?|monat(?:e|en)?|mois)"""
    private val duration = Regex("""(?<![a-z])(?:tra|fra|in|dans|en|em|dentro de|daqui a|binnen)\s+(\d{1,3}|an?|one|un|una|uno|um|uma|ein|eine|einer|einem|einen)\s*(?:$UNITS)(?![a-z])""")
    private const val MAX_MINUTES = 7 * 24 * 60L

    fun parse(phrase: String, now: Long, zone: ZoneId = ZoneId.systemDefault(), allDayWhenNoTime: Boolean = false): Result {
        var text = phrase.trim()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var plus: Int? = null
        var weekdayToday = false
        fun take(m: MatchResult) { text = text.removeRange(m.range) }

        duration.find(WhenParser.fold(text))?.let { m ->
            val g = m.groupValues
            val n = g[1].toIntOrNull() ?: 1
            val minutes = when { g[2].isNotEmpty() -> n.toLong(); g[3].isNotEmpty() -> n * 60L; else -> 0L }
            if (minutes > 0) {
                if (minutes <= MAX_MINUTES) {
                    take(m)
                    val rest = Todos.clean(text.replace(Regex("\\s+(?=[,.;])"), "")) ?: return Result(Todos.clean(phrase).orEmpty(), 0L)
                    val at = Instant.ofEpochMilli(now).atZone(zone).plusMinutes(minutes).withSecond(0).withNano(0).toInstant().toEpochMilli()
                    return Result(rest, at)
                }
            } else {
                val days = when { g[4].isNotEmpty() -> n; g[5].isNotEmpty() -> n * 7; else -> n * 30 }
                plus = days.coerceIn(1, 366)
                take(m)
            }
        }
        if (plus == null) {
            val folded = WhenParser.fold(text)
            val hit = dayMonth.find(folded)?.let { m -> Triple(m, m.groupValues[1], m.groupValues[2]) to m.groupValues[3] }
                ?: monthDay.find(folded)?.let { m -> Triple(m, m.groupValues[2], m.groupValues[1]) to m.groupValues[3] }
            if (hit != null) {
                val (found, yearText) = hit
                val (m, dayText, monthText) = found
                val month = monthNames[monthText]
                val date = month?.let { dateOf(today, dayText.toInt(), it, yearText) }
                if (date != null) { plus = ChronoUnit.DAYS.between(today, date).toInt(); take(m) }
            }
        }
        if (plus == null) {
            weekday.find(WhenParser.fold(text))?.let { m ->
                val target = weekdays.first { (_, names) -> Regex("^(?:$names)$").matches(m.groupValues[2]) }.first
                val next = m.groupValues[1].isNotEmpty() || m.groupValues[3].isNotEmpty()
                var delta = (target.value - today.dayOfWeek.value + 7) % 7
                if (delta == 0) { if (next) delta = 7 else weekdayToday = true }
                plus = delta
                take(m)
            }
        }
        // The longest words first, so "day after tomorrow" is not read as "tomorrow".
        dayWords.entries.sortedByDescending { it.key }.forEach { (n, words) ->
            if (plus != null) return@forEach
            words.sortedByDescending { it.length }.forEach { w ->
                if (plus == null) Regex("(?<![\\p{L}])" + Regex.escape(w) + "(?![\\p{L}])", RegexOption.IGNORE_CASE).find(text)?.let { text = text.removeRange(it.range); plus = n }
            }
        }
        var time: LocalTime? = null
        clock.find(text)?.let { m ->
            val g = m.groupValues
            val hour = (g[1].ifEmpty { g[4].ifEmpty { g[7] } }).toInt()
            val minute = (g[2].ifEmpty { g[5] }).ifEmpty { "0" }.toInt()
            val meridiem = g[3].ifEmpty { g[6].ifEmpty { g[8] } }.lowercase()
            val h = when { meridiem == "pm" && hour < 12 -> hour + 12; meridiem == "am" && hour == 12 -> 0; else -> hour }
            if (h in 0..23 && minute in 0..59) { time = LocalTime.of(h, minute); text = text.removeRange(m.range) }
        }
        val cleaned = Todos.clean(text.replace(Regex("\\s+(?=[,.;])"), "")) ?: return Result(Todos.clean(phrase).orEmpty(), 0L)
        if (plus == null && time == null) return Result(cleaned, 0L)
        val date = today.plusDays((plus ?: 0).toLong())
        if (allDayWhenNoTime && time == null && plus != null) return Result(cleaned, date.atStartOfDay(zone).toInstant().toEpochMilli(), allDay = true)
        fun moment(day: LocalDate) = day.atTime(time ?: LocalTime.of(MORNING, 0)).atZone(zone).toInstant().toEpochMilli()
        var at = moment(date)
        // An hour alone that has gone by today is meant for tomorrow; a weekday said for today with its time gone is meant for next week.
        if (plus == null && at <= now) at = moment(date.plusDays(1))
        if (weekdayToday && at <= now) at = moment(date.plusDays(7))
        return Result(cleaned, at)
    }

    /** A day and a month with the year when one was said; otherwise this year, or the next when it is already past. Null for a day that does not exist. */
    private fun dateOf(today: LocalDate, day: Int, month: Int, yearText: String): LocalDate? {
        fun safe(y: Int) = runCatching { LocalDate.of(y, month, day) }.getOrNull()
        if (yearText.isNotEmpty()) return safe(yearText.toInt())
        val thisYear = safe(today.year) ?: return null
        return if (thisYear < today) safe(today.year + 1) else thisYear
    }
}
