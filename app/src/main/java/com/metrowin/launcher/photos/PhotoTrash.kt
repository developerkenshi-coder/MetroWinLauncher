package com.metrowin.launcher.photos

import org.json.JSONArray
import org.json.JSONObject

/**
 * One picture in the trash of the hub. The bytes are in a file of the app ([id].bin); the rest is what is needed to put it back where it was.
 * [pending] is true from the copy until the system has deleted the original: if the app dies in between, the next start asks if the original is
 * still there ([TrashPolicy.settle]) and keeps only the copies of pictures that are really gone.
 */
data class TrashEntry(
    val id: String,
    val name: String,
    val mime: String,
    val path: String,
    val volume: String,
    val takenAt: Long,
    val deletedAt: Long,
    val bytes: Long,
    val video: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    val source: String = "",
    val pending: Boolean = false,
)

/** The rules of the trash as plain functions. */
object TrashPolicy {
    const val DAYS = 30
    private const val DAY_MS = 86_400_000L

    fun expiresAt(entry: TrashEntry): Long = entry.deletedAt + DAYS * DAY_MS

    /** The entries whose month is over. A pending one is never expired: it is not in the trash yet. */
    fun expired(entries: List<TrashEntry>, now: Long): List<TrashEntry> = entries.filter { !it.pending && now >= expiresAt(it) }

    fun daysLeft(entry: TrashEntry, now: Long): Int = (((expiresAt(entry) - now) + DAY_MS - 1) / DAY_MS).toInt().coerceAtLeast(0)

    /** What was kept and what was dropped: [dropped] are the entries whose original was still there, so the copy has no use. */
    data class Settled(val kept: List<TrashEntry>, val dropped: List<TrashEntry>)

    /** The entries that will be deleted for good within [withinDays] days (and are not yet): what the notice speaks of. */
    fun expiring(entries: List<TrashEntry>, now: Long, withinDays: Int = 3): List<TrashEntry> =
        entries.filter { !it.pending && now < expiresAt(it) && expiresAt(it) - now <= withinDays * DAY_MS }

    /** After a start: entries that were [TrashEntry.pending] become real when [original] says the picture is gone, and are dropped when it is still there. */
    fun settle(entries: List<TrashEntry>, original: (TrashEntry) -> Boolean): Settled {
        val dropped = entries.filter { it.pending && original(it) }
        return Settled(entries.filter { it !in dropped }.map { if (it.pending) it.copy(pending = false) else it }, dropped)
    }

    /** The names in the folder of the trash that no entry owns (the half of a copy that was cut short). */
    fun stray(names: List<String>, entries: List<TrashEntry>, index: String): List<String> {
        val own = entries.map { "${it.id}.bin" }.toSet() + index
        return names.filter { it !in own }
    }

    fun encode(entries: List<TrashEntry>): String = JSONArray(
        entries.map {
            JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("path", it.path).put("volume", it.volume).put("taken", it.takenAt)
                .put("deleted", it.deletedAt).put("bytes", it.bytes).put("video", it.video).put("w", it.width).put("h", it.height).put("dur", it.durationMs)
                .put("src", it.source).put("pending", it.pending)
        },
    ).toString()

    fun decode(text: String): List<TrashEntry> = runCatching {
        val list = JSONArray(text)
        (0 until list.length()).mapNotNull { i ->
            runCatching {
                val o = list.getJSONObject(i)
                TrashEntry(
                    o.getString("id"), o.optString("name"), o.optString("mime"), o.optString("path"), o.optString("volume"), o.optLong("taken"), o.getLong("deleted"),
                    o.optLong("bytes"), o.optBoolean("video"), o.optInt("w"), o.optInt("h"), o.optLong("dur"), o.optString("src"), o.optBoolean("pending"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}
