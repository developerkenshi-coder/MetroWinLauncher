package com.metrowin.launcher.maps

import org.json.JSONObject
import java.util.Calendar

/** What is read from the answers of the servers about a place, all pure: the kind, the address as the country writes it, the contacts, the opening hours. */
object PlaceText {
    /** The kind of a place: the sort of the thing (a pharmacy, a fuel station) when the server says it, else its category (amenity, shop...). */
    fun kind(category: String, type: String): String = when (type) {
        "pharmacy" -> "pharmacy"
        "fuel" -> "fuel"
        "cafe" -> "cafe"
        "charging_station" -> "charge"
        "supermarket" -> "supermarket"
        "post_office" -> "post"
        "hospital" -> "hospital"
        "hotel", "hostel", "guest_house", "motel" -> "hotel"
        "toilets" -> "toilets"
        "restaurant", "fast_food", "bar", "pub", "ice_cream", "food_court", "biergarten" -> "food"
        "atm", "bank" -> "atm"
        "parking", "parking_space", "parking_entrance" -> "parking"
        else -> category
    }

    /** The first of the [keys] that the tags have, cleaned of what a phone number, an address or a site cannot hold; empty when none. */
    fun tag(tags: JSONObject?, vararg keys: String, split: Boolean = true): String {
        tags ?: return ""
        val raw = keys.firstNotNullOfOrNull { k -> tags.optString(k).trim().takeIf { it.isNotEmpty() } } ?: return ""
        // Several values are separated by a semicolon: the first is the one to offer (not for the hours, where the semicolon separates the rules).
        return (if (split) raw.substringBefore(';') else raw).trim().filter { it >= ' ' }.take(200)
    }

    private val houseFirst = setOf("us", "ca", "au", "nz", "ie", "gb", "fr")

    /** "Via Roma 5, 20121 Milano" in Italy, "5 Main St, Springfield 62701" where the number comes first; null when there is no road and no town. */
    fun address(a: JSONObject?): String? {
        a ?: return null
        fun v(vararg keys: String) = keys.firstNotNullOfOrNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
        val road = v("road", "pedestrian", "path", "footway", "square", "residential")
        val house = v("house_number")
        val town = v("city", "town", "village", "municipality", "hamlet", "suburb")
        val post = v("postcode")
        if (road == null && town == null) return null
        val first = if (a.optString("country_code") in houseFirst) listOfNotNull(house, road).joinToString(" ") else listOfNotNull(road, house).joinToString(" ")
        val last = if (a.optString("country_code") in houseFirst) listOfNotNull(town, post) else listOfNotNull(post, town)
        return listOf(first, last.joinToString(" ")).filter { it.isNotBlank() }.joinToString(", ").take(90)
    }

    /** The eight winds as the language writes them, from a bearing in degrees: [names] is the eight, north first, clockwise. */
    fun wind(bearing: Double, names: List<String>): String = names[(((bearing % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]

    /** A web address from the tag of a place: only http and https, with https when the tag has no scheme; null when it is something else. */
    fun webUrl(text: String): String? {
        val t = text.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val url = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(t)) t else "https://$t"
        return url.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
    }

    /** Only the signs of a telephone number: digits, plus, spaces, dashes, brackets. */
    fun phoneDial(text: String): String? = text.filter { it.isDigit() || it == '+' }.takeIf { it.count { c -> c.isDigit() } >= 3 }
}

/**
 * The opening hours as OpenStreetMap writes them, the common part: "24/7", "Mo-Fr 08:00-19:00; Sa 08:00-13:00", several spans a day, "off".
 * What it does not read (holidays, months, weeks, sun) is skipped; when nothing is left the answer is "not known" (null), never a guess.
 */
object OpeningHours {
    private val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

    private class Rule(val days: Set<Int>, val spans: List<IntRange>)

    private fun parse(spec: String): List<Rule> {
        if (spec.trim().equals("24/7", true)) return listOf(Rule((0..6).toSet(), listOf(0..1440)))
        return spec.split(';').mapNotNull { part ->
            val t = part.trim()
            if (t.isEmpty()) return@mapNotNull null
            val m = Regex("""^([A-Za-z]{2}(?:\s*[-,]\s*[A-Za-z]{2})*)?\s*(.*)$""").find(t) ?: return@mapNotNull null
            val dayText = m.groupValues[1]
            val set = if (dayText.isEmpty()) (0..6).toSet() else dayText.split(',').flatMap { chunk ->
                val ends = chunk.split('-').map { days.indexOf(it.trim().lowercase().replaceFirstChar { c -> c.uppercase() }) }
                when {
                    ends.any { it < 0 } -> return@mapNotNull null
                    ends.size == 1 -> ends
                    else -> if (ends[0] <= ends[1]) (ends[0]..ends[1]).toList() else (ends[0]..6).toList() + (0..ends[1]).toList()
                }
            }.toSet()
            val rest = m.groupValues[2].trim()
            when {
                rest.equals("off", true) || rest.equals("closed", true) -> Rule(set, emptyList())
                rest.equals("24/7", true) -> Rule(set, listOf(0..1440))
                else -> {
                    val spans = rest.split(',').map { it.trim() }.map { span ->
                        Regex("""^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})$""").find(span)?.let { g ->
                            val a = g.groupValues[1].toInt() * 60 + g.groupValues[2].toInt()
                            var b = g.groupValues[3].toInt() * 60 + g.groupValues[4].toInt()
                            if (b <= a) b += 1440
                            a..b
                        } ?: return@mapNotNull null
                    }
                    Rule(set, spans)
                }
            }
        }
    }

    /** The spans of the day [day] (0 is Monday): the last rule that names the day wins, as in the specification. */
    private fun spansOf(rules: List<Rule>, day: Int): List<IntRange>? = rules.lastOrNull { day in it.days }?.spans

    /** Open at [minute] of the day [day] (0 is Monday), or null when the text says nothing the reader understands. */
    fun isOpen(spec: String, day: Int, minute: Int): Boolean? = parse(spec).ifEmpty { return null }.let { open(it, day, minute) }

    private fun open(rules: List<Rule>, day: Int, minute: Int): Boolean {
        val today = spansOf(rules, day).orEmpty()
        val yesterday = spansOf(rules, (day + 6) % 7).orEmpty()
        // A span that ends after midnight also holds the first hours of the next day.
        return today.any { minute >= it.first && minute < minOf(it.last, 1440) } ||
            yesterday.any { it.last > 1440 && minute < it.last - 1440 }
    }

    /** The minutes of the day each day of the week is open (0 is Monday), for the bars of the week (MG33); null when the text says nothing the reader understands. */
    fun week(spec: String): List<List<IntRange>>? {
        val rules = parse(spec).ifEmpty { return null }
        return (0..6).map { d ->
            // The part of a span of the evening before that runs past midnight is the start of this day.
            spansOf(rules, d).orEmpty().map { it.first..minOf(it.last, 1440) } + spansOf(rules, (d + 6) % 7).orEmpty().filter { it.last > 1440 }.map { 0..(it.last - 1440) }
        }
    }

    /** What the clock says next (MG34): whether it is [open] now, and when that changes, [daysAhead] days from today at [minute] of the day; [minute] is -1 when it does not change within a week (24/7, or closed for good). */
    class Status(val open: Boolean, val minute: Int, val daysAhead: Int, val soon: Boolean = false)

    fun status(spec: String, now: Calendar = Calendar.getInstance()): Status? {
        val rules = parse(spec).ifEmpty { return null }
        val day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val open = open(rules, day, minute)
        for (step in 1..7 * 1440) {
            val t = minute + step
            // [soon]: it closes within the hour.
            if (open(rules, (day + t / 1440) % 7, t % 1440) != open) return Status(open, t % 1440, t / 1440, open && step <= 60)
        }
        return Status(open, -1, 0)
    }

    /** Open right now, by the clock of the phone. */
    fun openNow(spec: String, now: Calendar = Calendar.getInstance()): Boolean? {
        if (spec.isBlank()) return null
        val day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        return isOpen(spec, day, now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE))
    }
}
