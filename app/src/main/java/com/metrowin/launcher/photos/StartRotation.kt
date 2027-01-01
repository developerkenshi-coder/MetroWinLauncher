package com.metrowin.launcher.photos

import android.content.Context
import com.metrowin.launcher.data.StartBackgroundRequest
import java.time.LocalDate
import kotlin.random.Random

/**
 * A hub album chosen to give the Start background: once a day (the first time the launcher is in front on a new day) a picture of the album, never the one of the day before when
 * there is another, is handed to the launcher as its Start background. What the album holds is read when the day changes, so pictures added later are in the draw.
 */
object StartRotation {
    private const val FILE = "start_rotation"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The id of the album that gives the background, or "" when none does. */
    fun album(context: Context): String = prefs(context).getString("album", "").orEmpty()

    /** Chooses [albumId] (or no album, for ""); the next time the launcher is in front a picture is taken, whatever the day. */
    fun set(context: Context, albumId: String) {
        prefs(context).edit().putString("album", albumId).putLong("day", 0L).apply()
    }

    /** One of [ids], not [last] unless it is the only one; null when there are none. */
    fun choose(ids: List<Long>, last: Long, random: Random = Random.Default): Long? {
        if (ids.isEmpty()) return null
        val others = ids.filter { it != last }
        return (others.ifEmpty { ids }).random(random)
    }

    /** True when the picture of the day has not been taken yet today ([day] is the epoch day of the last time). */
    fun due(day: Long, today: LocalDate): Boolean = day != today.toEpochDay()

    /** If an album is chosen and today's picture is not taken yet, takes one and gives it to the launcher. Blocking: it reads the gallery. */
    fun pickIfDue(context: Context, today: LocalDate = LocalDate.now()) {
        val p = prefs(context)
        val id = p.getString("album", "").orEmpty()
        if (id.isEmpty() || !due(p.getLong("day", 0L), today)) return
        runCatching {
            val file = PhotoHubFile.of(context)
            val album = (if (file.exists()) file.read()?.let(HubCodec::decode)?.first else null)?.firstOrNull { it.id == id }
            if (album == null) { p.edit().putString("album", "").apply(); return }
            val all = PhotoReader.readPage(context, 0, 0, 10_000).photos.filter { !it.video }
            val nowMs = System.currentTimeMillis()
            val pictures = album.smart?.let { SmartRules.photos(it, all, nowMs, SmartRules.sourcesOf(all)) } ?: HubAlbums.photos(album, all)
            val pick = choose(pictures.filter { !it.video }.map { it.id }, p.getLong("last", 0L)) ?: return
            p.edit().putLong("day", today.toEpochDay()).putLong("last", pick).apply()
            StartBackgroundRequest.uri.value = PhotoReader.uriOf(pick)
        }
    }
}
