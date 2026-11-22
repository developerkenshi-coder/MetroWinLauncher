package com.metrowin.launcher.data

import androidx.compose.runtime.Immutable
import com.metrowin.launcher.maps.Geo
import java.text.Normalizer
import java.util.Locale

/** The row of the search of Start that opens the map: [point] is a place already (coordinates or a link of a map: "Open in Maps"), else words to look for ("Search in Maps"). */
@Immutable
data class MapsMatch(val text: String, val point: Boolean)

/**
 * Whether what was typed in the search of Start is a place for the map. Nothing is sent from here: a touch opens Maps, which reads the text (a point at once, words
 * with its own search). Pure, so it is tested.
 */
object MapsSearch {
    private const val MAX = 100

    /** The words that name a road in the languages of the launcher (and a few more): "via roma", "5th avenue", "hauptstraße". */
    private val STREET = setOf(
        "via", "viale", "piazza", "piazzale", "corso", "vicolo", "largo", "strada", "lungomare", "lungotevere", "street", "st", "road", "rd", "avenue", "ave", "lane", "square", "drive",
        "boulevard", "platz", "strasse", "str", "allee", "gasse", "weg", "calle", "avenida", "plaza", "paseo", "rue", "place", "chemin", "rua", "praca", "travessa", "alameda",
    )

    private fun fold(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace("ß", "ss")

    /** Coordinates (decimal, degrees, a letter for the side), a Plus Code or a link of a map: two bare numbers are not, they are more likely a quantity. */
    fun isPoint(text: String): Boolean {
        val t = text.trim()
        if (Geo.parse(t) == null) return false
        return t.startsWith("geo:", true) || t.contains("://") || t.contains('+') || t.any { it == '.' || it == '°' || it == '′' || it == '\'' || it == '"' } || Regex("\\d\\s*[NSEWnsew]\\b|\\b[NSEWnsew]\\s*\\d").containsMatchIn(t)
    }

    /**
     * The row for [text], or null. A point is "Open in Maps". Words are "Search in Maps" when they have a number and a word ("via roma 12"), or a word for a road
     * ("viale dei mille"), or, when nothing else was found ([alone]), more than two words. A single word is never offered: it is far more often an app or a name.
     */
    fun match(text: String, alone: Boolean): MapsMatch? {
        val t = text.trim()
        if (t.length < 3 || t.length > MAX) return null
        if (isPoint(t)) return MapsMatch(t, true)
        if (t.contains("://")) return null
        val words = t.split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }
        if (words.size < 2) return null
        val hasDigit = words.any { w -> w.any { it.isDigit() } }
        val hasWord = words.any { w -> w.count { it.isLetter() } >= 2 }
        val street = words.any { fold(it.trim('.', ',')) in STREET }
        return if ((hasDigit && hasWord) || street || (alone && words.size > 2)) MapsMatch(t, false) else null
    }
}
