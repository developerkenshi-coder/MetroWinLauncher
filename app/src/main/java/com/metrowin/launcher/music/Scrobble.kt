package com.metrowin.launcher.music

import android.content.Context
import androidx.core.content.edit
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.data.HttpReply
import com.metrowin.launcher.data.HttpRequest
import com.metrowin.launcher.data.SecureStore
import com.metrowin.launcher.player.PlayItem
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.Executors

/** A song that was heard and waits to be sent: when it started (seconds since 1970), the artist, the title and the album ("" if none). */
class Listen(val at: Long, val artist: String, val title: String, val album: String = "")

/**
 * Scrobbling to ListenBrainz, only for the user who turned it on in the options of Music and typed a token. What is sent: the artist, the title, the
 * album and the time a song started, after half of it (or 30 seconds). Last.fm is not offered: it needs an API key and secret of the app. Pure parts
 * (the payload, the queue, the verdict on an answer, the sending loop) are tested; [Scrobbler] does the network.
 */
object Scrobble {
    const val HOST = "api.listenbrainz.org"
    const val ADDRESS = "https://$HOST/1/submit-listens"
    const val MAX_QUEUE = 500
    const val BATCH = 50
    private val TOKEN = Regex("[A-Za-z0-9-]{8,64}")

    /** The only host this feature may reach (the rule of the allowed hosts of [HttpRequest]). */
    fun allowed(url: URL): Boolean = url.host.equals(HOST, ignoreCase = true)

    /** A ListenBrainz user token is a UUID: letters, digits and dashes only, so it cannot carry anything into the header it is sent in. */
    fun validToken(text: String): Boolean = TOKEN.matches(text.trim())

    /** A song with an artist and a title and at least 30 seconds is sent; ListenBrainz takes no other. */
    fun eligible(title: String, artist: String, durationMs: Long): Boolean = title.isNotBlank() && artist.isNotBlank() && durationMs >= 30_000L

    fun payload(batch: List<Listen>): String = JSONObject().apply {
        put("listen_type", if (batch.size == 1) "single" else "import")
        put("payload", JSONArray().also { list ->
            batch.forEach { l ->
                list.put(JSONObject().put("listened_at", l.at).put("track_metadata", JSONObject().apply {
                    put("artist_name", l.artist)
                    put("track_name", l.title)
                    if (l.album.isNotBlank()) put("release_name", l.album)
                }))
            }
        })
    }.toString()

    fun encode(list: List<Listen>): String = list.joinToString("\n") { "${it.at}\t${it.artist.flat()}\t${it.title.flat()}\t${it.album.flat()}" }

    /** A damaged text gives the lines that can be read. */
    fun decode(text: String?): List<Listen> = text.orEmpty().lines().mapNotNull { line ->
        val p = line.split('\t')
        val at = p.getOrNull(0)?.toLongOrNull()
        if (p.size == 4 && at != null && at > 0 && p[1].isNotBlank() && p[2].isNotBlank()) Listen(at, p[1], p[2], p[3]) else null
    }

    fun queued(queue: List<Listen>, listen: Listen): List<Listen> = (queue + listen).takeLast(MAX_QUEUE)

    private fun String.flat() = replace('\t', ' ').replace('\n', ' ')

    enum class Verdict { Sent, Wait, Drop }

    /** Sent: done. Wait: no connection, a server fault, a limit or a token the server refuses (try again later). Drop: the server refuses these listens themselves. */
    fun verdict(reply: HttpReply): Verdict = when {
        reply is HttpReply.Body -> Verdict.Sent
        reply is HttpReply.Status && reply.code != 401 && reply.code != 429 && reply.code in 400..499 -> Verdict.Drop
        else -> Verdict.Wait
    }

    /**
     * Sends [queue] in batches of [BATCH] through [send]; what is left comes back. A batch the server refuses is tried one listen at a time, so one
     * bad listen does not take the others with it (one at a time to the end of the round); the first answer of "wait" ends the round.
     */
    fun flush(queue: List<Listen>, send: (List<Listen>) -> HttpReply): List<Listen> {
        var rest = queue
        var size = BATCH
        while (rest.isNotEmpty()) {
            val batch = rest.take(size)
            when (verdict(send(batch))) {
                Verdict.Sent -> rest = rest.drop(batch.size)
                Verdict.Drop -> if (batch.size > 1) size = 1 else rest = rest.drop(1)
                Verdict.Wait -> return rest
            }
        }
        return rest
    }
}

/** The choice, the token (encrypted, like the passwords of Mail) and the waiting listens, in preferences of this app only. */
class ScrobbleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("scrobble", Context.MODE_PRIVATE)

    /** Off until the user turns it on; turning it off forgets the listens that wait. */
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit { putBoolean("enabled", value); if (!value) remove("queue") }

    fun token(): String? = prefs.getString("token", null)?.let(SecureStore::decrypt)?.takeIf(Scrobble::validToken)

    val hasToken: Boolean get() = prefs.contains("token")

    /** False when the text is not a token or the Keystore fails (nothing is written then). */
    fun saveToken(text: String): Boolean = Scrobble.validToken(text) && SecureStore.putSecure(prefs, "token", text.trim())

    fun forgetToken() = prefs.edit { remove("token") }

    fun queue(): List<Listen> = Scrobble.decode(prefs.getString("queue", null))

    fun saveQueue(list: List<Listen>) = prefs.edit { if (list.isEmpty()) remove("queue") else putString("queue", Scrobble.encode(list)) }
}

/** The network side: one thread, so the queue is changed by one thing at a time. A round that found no connection waits a minute before the next. */
object Scrobbler {
    private val io = Executors.newSingleThreadExecutor()
    private var waitUntil = 0L

    /** A song was heard for long enough: it is queued and the queue is sent. Does nothing while the option is off. */
    fun heard(context: Context, item: PlayItem, durationMs: Long, startedAtMs: Long) {
        if (!Scrobble.eligible(item.title, item.artist, durationMs)) return
        val store = ScrobbleStore(context)
        if (!store.enabled) return
        io.execute { if (store.enabled) { store.saveQueue(Scrobble.queued(store.queue(), Listen(startedAtMs / 1000L, item.artist.trim(), item.title.trim(), item.album.trim()))); send(store) } }
    }

    /** Tries the waiting listens again (the Music hub calls it when it opens). */
    fun flush(context: Context) {
        val store = ScrobbleStore(context)
        if (store.enabled) io.execute { if (store.enabled) send(store) }
    }

    private fun send(store: ScrobbleStore) {
        val token = store.token() ?: return
        val now = System.currentTimeMillis()
        val queue = store.queue()
        if (queue.isEmpty() || now < waitUntil) return
        val rest = Scrobble.flush(queue) { batch ->
            Http.fetch(HttpRequest(Scrobble.ADDRESS, Scrobble::allowed, "POST", Scrobble.payload(batch).toByteArray(), mapOf("Authorization" to "Token $token", "Content-Type" to "application/json"), maxBytes = 16 * 1024, retries = 0))
        }
        store.saveQueue(rest)
        if (rest.isNotEmpty()) waitUntil = now + 60_000L
    }
}
