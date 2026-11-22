package com.metrowin.launcher.maps

/** The quick chips over the map, all pure: the list is kept as the ids "home", "work" and the [Nearby] kinds ("fuel", "charge"...), in order. */
object QuickChips {
    val DEFAULT = listOf("home", "work", "fuel", "pharmacy", "food", "atm")
    const val MAX = 14

    fun fixed(id: String) = id == "home" || id == "work"

    fun valid(id: String) = fixed(id) || Nearby.entries.any { it.kind == id }

    fun nearby(id: String): Nearby? = Nearby.entries.firstOrNull { it.kind == id }

    /** The list as it was kept: only known ids, no repeats, Home and Work always there (put back in front when missing); nothing kept means the default. */
    fun decode(text: String?): List<String> {
        if (text == null) return DEFAULT
        val ids = text.split(',').map { it.trim() }.filter { valid(it) }.distinct().take(MAX)
        return listOf("home", "work").filter { it !in ids } + ids
    }

    fun encode(list: List<String>) = list.joinToString(",")

    /** The chip at [index] one place toward the start (-1) or the end (+1). */
    fun move(list: List<String>, index: Int, delta: Int): List<String> {
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return list
        return list.toMutableList().also { val x = it[index]; it[index] = it[to]; it[to] = x }
    }

    /** Home and Work stay. */
    fun remove(list: List<String>, id: String) = if (fixed(id)) list else list - id

    fun add(list: List<String>, id: String) = if (!valid(id) || id in list || list.size >= MAX) list else list + id

    /** The kinds that are not on the list: what "add" offers. */
    fun missing(list: List<String>) = Nearby.entries.filter { it.kind !in list }
}

/** Places opened lately (the row "Seen lately" of Saved): the newest first, a place once. */
object Viewed {
    const val MAX = 15

    /** [list] with [place] in front; a long-press pin or a place with no name is not kept. */
    fun add(list: List<Place>, place: Place): List<Place> =
        if (place.kind == "pin" || place.name.isBlank()) list else (listOf(place) + list.filterNot { it.same(place) }).take(MAX)
}

/** What the "Search this area" button repeats: the words or the category that were on the screen, and where the map was when they were asked. */
class AreaSearch(val words: String?, val kind: Nearby?, val lat: Double, val lon: Double, val zoom: Double) {
    /** True when the map has moved far enough from where the search was made for a new one to make sense: over a quarter of the width in view, or a zoom of 1 or more. */
    fun moved(lat: Double, lon: Double, zoom: Double, widthMeters: Double) =
        Math.abs(zoom - this.zoom) >= 1.0 || Geo.distance(this.lat, this.lon, lat, lon) > widthMeters / 4
}

/** The saved places that are the same place twice, all pure: the same point, or the same name within [METERS]. */
object Duplicates {
    const val METERS = 60.0

    private fun twin(a: Place, b: Place) =
        a.same(b) || (a.name.trim().equals(b.name.trim(), true) && Geo.distance(a.lat, a.lon, b.lat, b.lon) <= METERS)

    /** The groups of two or more that are one place; each starts with the one that came first. */
    fun groups(list: List<Place>): List<List<Place>> {
        val taken = BooleanArray(list.size)
        val out = ArrayList<List<Place>>()
        for (i in list.indices) {
            if (taken[i]) continue
            val same = (i + 1 until list.size).filter { !taken[it] && twin(list[i], list[it]) }
            if (same.isEmpty()) continue
            same.forEach { taken[it] = true }
            out += listOf(list[i]) + same.map { list[it] }
        }
        return out
    }

    /** How many places a merge would take away. */
    fun count(list: List<Place>) = groups(list).sumOf { it.size - 1 }

    /** One place for each group, where the first was: what the others have and the first lacks (a note, a color, a list, the phone...) is kept. */
    fun merge(list: List<Place>): List<Place> {
        val groups = groups(list)
        val gone = groups.flatMap { it.drop(1) }
        return list.filter { p -> gone.none { it === p } }.map { p ->
            val g = groups.firstOrNull { it[0] === p } ?: return@map p
            fun first(f: (Place) -> String) = g.map(f).firstOrNull { it.isNotBlank() }.orEmpty()
            Place(
                p.name, p.lat, p.lon, p.detail, first { it.kind }, g.map { it.note }.filter { it.isNotBlank() }.distinct().joinToString("\n").take(300),
                g.map { it.color }.firstOrNull { it != 0 } ?: 0, first { it.category }, first { it.phone }, first { it.web }, first { it.mail }, first { it.hours },
            )
        }
    }
}

/** What a list of saved places is shared as: a text, one place a line with a link, or a file. */
object ListShare {
    fun text(name: String, places: List<Place>, round: Boolean = false): String =
        name + "\n" + places.joinToString("\n") { it.name + " " + Geo.osmLink(Geo.rounded(it.lat, round), Geo.rounded(it.lon, round)) }
}
