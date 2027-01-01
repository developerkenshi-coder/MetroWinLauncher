package com.metrowin.launcher.data

import org.json.JSONArray

/** The app chosen for what was typed in the search, newest first: the next time it comes first. Kept on the phone, apart from the settings. */
object SearchPicks {
    const val MAX = 100

    data class Pick(val typed: String, val id: String)

    private fun key(query: String) = SearchText.words(query).joinToString(" ")

    fun record(picks: List<Pick>, query: String, id: String): List<Pick> {
        val typed = key(query)
        if (typed.isEmpty()) return picks
        return (listOf(Pick(typed, id)) + picks.filter { it.typed != typed }).take(MAX)
    }

    /** [results] with the app picked for [query] first: the same letters win, else the newest pick that started with them. */
    fun <T> first(picks: List<Pick>, query: String, results: List<T>, id: (T) -> String): List<T> {
        val typed = key(query)
        if (typed.isEmpty()) return results
        val pick = picks.firstOrNull { it.typed == typed } ?: picks.firstOrNull { it.typed.startsWith(typed) } ?: return results
        val chosen = results.firstOrNull { id(it) == pick.id } ?: return results
        return listOf(chosen) + results.filter { it !== chosen }
    }

    fun encode(picks: List<Pick>): String = JSONArray(picks.map { JSONArray(listOf(it.typed, it.id)) }).toString()

    fun decode(json: String?): List<Pick> = runCatching {
        val array = JSONArray(json ?: return emptyList())
        List(array.length()) { array.getJSONArray(it).let { pair -> Pick(pair.getString(0), pair.getString(1)) } }
    }.getOrDefault(emptyList())
}
