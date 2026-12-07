package com.metrowin.launcher.maps

import org.json.JSONArray
import org.json.JSONObject

/**
 * The trip by public transport that is being followed, kept so that it goes on if the system closes the launcher or the phone restarts in the middle of it: the trip and the stretch
 * it is on, as text. It is erased when the trip ends or is dropped, and is not taken back an hour after the trip should have ended.
 */
internal object TransitResume {
    private const val STALE_MS = 3_600_000L

    private fun stop(s: TStop) = JSONObject().put("n", s.name).put("i", s.id).put("a", s.lat).put("o", s.lon).put("t", s.at).put("s", s.sched).put("z", s.tz)

    private fun stop(o: JSONObject) = TStop(o.optString("n"), o.optString("i"), o.getDouble("a"), o.getDouble("o"), o.optLong("t"), o.optLong("s"), o.optString("z"))

    fun encode(t: TItin, leg: Int): String = JSONObject().put("l", leg).put("s", t.start).put("e", t.end).put("d", t.seconds).put("x", t.transfers).put(
        "g",
        JSONArray(t.legs.map { l ->
            JSONObject().put("m", l.mode).put("f", stop(l.from)).put("t", stop(l.to)).put("s", l.start).put("e", l.end).put("c", l.schedStart).put("r", l.realTime)
                .put("n", l.line).put("h", l.head).put("a", l.agency).put("k", l.color).put("x", l.cancelled).put("w", l.access)
                .put("v", JSONArray(l.via.map(::stop)))
                .put("p", JSONArray(l.points.flatMap { listOf(it.first, it.second) }))
        }),
    ).toString()

    /** The trip and the stretch it was on, or null when the text is not one or the trip is long over ([now] in ms). */
    fun decode(text: String?, now: Long): Pair<TItin, Int>? = runCatching {
        val o = JSONObject(text ?: return null)
        val legs = o.getJSONArray("g").let { a -> List(a.length()) { i -> a.getJSONObject(i) } }.map { l ->
            val p = l.getJSONArray("p")
            TLeg(
                l.getString("m"), stop(l.getJSONObject("f")), stop(l.getJSONObject("t")), l.optLong("s"), l.optLong("e"), l.optLong("c"), l.optBoolean("r"), l.optString("n"), l.optString("h"),
                l.optString("a"), l.optInt("k"), List(p.length() / 2) { p.getDouble(2 * it) to p.getDouble(2 * it + 1) },
                l.getJSONArray("v").let { v -> List(v.length()) { stop(v.getJSONObject(it)) } }, l.optBoolean("x"), access = l.optInt("w"),
            )
        }
        val trip = TItin(o.optLong("s"), o.optLong("e"), o.optInt("d"), o.optInt("x"), legs)
        if (legs.isEmpty() || now > trip.end + STALE_MS) null else trip to o.optInt("l").coerceIn(0, legs.size)
    }.getOrNull()
}
