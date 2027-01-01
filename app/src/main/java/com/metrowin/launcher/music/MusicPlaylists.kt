package com.metrowin.launcher.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The playlists of the Music hub: names and lists of songs in a file of the launcher (MediaStore's own playlists are closed to apps from
 * Android 11). A song is an entry: the id of MediaStore ("123"), or the address of a file of a picked folder; a song that is gone from the phone
 * is simply not shown. The old file held only ids, and is read as it is. The favourites are a list of their own that has no name in the list of
 * names. Nothing leaves the phone.
 */
class MusicPlaylists(private val read: () -> String?, private val write: (String) -> Unit) {
    constructor(context: Context) : this(
        { context.getSharedPreferences("metrowin_music", Context.MODE_PRIVATE).getString("playlists", null) },
        { context.getSharedPreferences("metrowin_music", Context.MODE_PRIVATE).edit().putString("playlists", it).apply() },
    )

    private fun load(): LinkedHashMap<String, List<String>> = decode(read())

    /** The names of the lists of the user, not the favourites. */
    fun names(): List<String> = load().keys.filter { it != FAVORITES }

    /** The songs of MediaStore in the list, by id (the files of folders are in [entriesOf]). */
    fun idsOf(name: String): List<Long> = entriesOf(name).mapNotNull { it.toLongOrNull() }

    fun entriesOf(name: String): List<String> = load()[name].orEmpty()

    /** False when [name] is empty or already used (no case): a playlist is told apart by its name. */
    fun create(name: String): Boolean {
        val clean = clean(name)
        val all = load()
        if (clean.isEmpty() || clean == FAVORITES || all.keys.any { it.equals(clean, ignoreCase = true) }) return false
        all[clean] = emptyList()
        write(encode(all))
        return true
    }

    fun delete(name: String) {
        val all = load()
        if (all.remove(name) != null) write(encode(all))
    }

    /** Gives the list another name; false when the new one is empty or used, or [name] is not a list. */
    fun rename(name: String, to: String): Boolean {
        val clean = clean(to)
        val all = load()
        if (name !in all) return false
        if (name == FAVORITES || clean == FAVORITES || clean.isEmpty() || all.keys.any { it != name && it.equals(clean, ignoreCase = true) }) return false
        write(encode(LinkedHashMap<String, List<String>>().also { out -> all.forEach { (k, v) -> out[if (k == name) clean else k] = v } }))
        return true
    }

    /** A copy of [name] under [copyName] (made unique with a number when it is used); the name it got, or null when there is no such list. */
    fun duplicate(name: String, copyName: String): String? {
        val all = load()
        val list = all[name] ?: return null
        val base = clean(copyName).ifEmpty { return null }.takeIf { it != FAVORITES } ?: return null
        var candidate = base
        var n = 2
        while (all.keys.any { it.equals(candidate, ignoreCase = true) }) candidate = clean("$base $n").also { n++ }
        all[candidate] = list
        write(encode(all))
        return candidate
    }

    /** Adds the song [id] of MediaStore at the end of [name], once; false when there is no such playlist. */
    fun add(name: String, id: Long): Boolean = addEntry(name, id.toString())

    fun addEntry(name: String, key: String): Boolean {
        val all = load()
        val list = all[name] ?: return false
        if (key !in list) all[name] = list + key
        write(encode(all))
        return true
    }

    fun remove(name: String, id: Long) = removeEntry(name, id.toString())

    fun removeEntry(name: String, key: String) {
        val all = load()
        val list = all[name] ?: return
        all[name] = list - key
        write(encode(all))
    }

    /** Takes the song at [from] and puts it at [to] (both places in the list); nothing when one is outside. */
    fun move(name: String, from: Int, to: Int) {
        val all = load()
        val list = all[name] ?: return
        if (from !in list.indices || to !in list.indices || from == to) return
        all[name] = list.toMutableList().also { it.add(to, it.removeAt(from)) }
        write(encode(all))
    }

    fun isFavorite(key: String): Boolean = key in entriesOf(FAVORITES)

    /** Puts the song in the favourites, or takes it out when it is there; the new state. */
    fun toggleFavorite(key: String): Boolean {
        val all = load()
        val list = all[FAVORITES].orEmpty()
        val now = key !in list
        all[FAVORITES] = if (now) list + key else list - key
        write(encode(all))
        return now
    }

    companion object {
        const val MAX_NAME = 60
        const val MAX_LISTS = 100

        /** The key of the favourites in the file: a name of the user is never this one (the heart is not a name the box lets through twice). */
        const val FAVORITES = "♥"

        fun clean(name: String) = name.replace(Regex("[\\p{Cntrl}\\s]+"), " ").trim().take(MAX_NAME)

        fun encode(lists: Map<String, List<String>>): String = JSONArray().apply {
            lists.entries.take(MAX_LISTS + 1).forEach { (name, keys) ->
                // An id of MediaStore is written as a number, as the first version of the file did; a file of a folder as its address.
                put(JSONObject().put("name", name).put("ids", JSONArray().also { a -> keys.forEach { k -> k.toLongOrNull()?.let(a::put) ?: a.put(k) } }))
            }
        }.toString()

        /** A damaged or empty text is no playlists, never a crash. The old file (numbers only) and the new one (numbers and addresses) are both read. */
        fun decode(text: String?): LinkedHashMap<String, List<String>> {
            val out = LinkedHashMap<String, List<String>>()
            runCatching {
                val array = JSONArray(text ?: return out)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val name = clean(item.getString("name"))
                    val ids = item.getJSONArray("ids").let { a -> (0 until a.length()).map { a.get(it).let { v -> if (v is Number) v.toLong().toString() else v.toString() } } }
                    if (name.isNotEmpty()) out[name] = ids.filter { it.isNotBlank() }.distinct()
                }
            }
            return out
        }
    }
}
