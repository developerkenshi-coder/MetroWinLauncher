package com.metrowin.launcher.messages

import org.json.JSONArray
import org.json.JSONObject

/** The text messages saved to a file and put back: the file is JSON of this app, and putting back skips what the phone already has. */
object SmsBackup {
    const val FORMAT = "metrowin-sms"

    data class Item(val address: String, val body: String, val date: Long, val outgoing: Boolean) {
        /** What makes two messages the same one: the number (its last nine digits), the minute and the text. */
        val identity: String get() = DraftKeys.of(address) + ":" + date / 60_000 + ":" + body
    }

    fun encode(items: List<Item>): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", 1)
        put("messages", JSONArray().also { array -> items.forEach { array.put(JSONObject().put("a", it.address).put("b", it.body).put("d", it.date).put("o", it.outgoing)) } })
    }.toString()

    /** The messages of a file made by [encode], or null for anything else. */
    fun decode(text: String): List<Item>? = runCatching {
        val root = JSONObject(text)
        if (root.optString("format") != FORMAT) return null
        val array = root.getJSONArray("messages")
        List(array.length()) { i -> array.getJSONObject(i).let { Item(it.getString("a"), it.getString("b"), it.getLong("d"), it.optBoolean("o")) } }
    }.getOrNull()

    /** The [incoming] messages the phone does not hold yet ([existing] is what it holds); the same message twice in the file is taken once. */
    fun fresh(existing: Collection<Item>, incoming: List<Item>): List<Item> {
        val seen = existing.mapTo(HashSet()) { it.identity }
        return incoming.filter { seen.add(it.identity) }
    }
}
