package com.metrowin.launcher.data

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The one way the launcher reads from the network: a few named hosts, HTTPS only, short timeouts and a small answer. */
object SafeHttp {
    /** A request that can be called off from another thread: [cancel] closes the connection it holds, so a read that waits on a slow server ends at once (MT23). */
    class Cancel {
        @Volatile var cancelled = false
            private set
        @Volatile internal var connection: HttpURLConnection? = null

        fun cancel() { cancelled = true; connection?.disconnect() }
    }

    /** The token of the request the thread is running, set by the caller that may want to call it off; [fetch] and [get] join it. */
    val current = ThreadLocal<Cancel?>()

    /**
     * What a request got. [code] is the HTTP status, or 0 when there was no connection (or the address was not allowed); [body] only with 200 and when it fits;
     * [retryAfterMs] is what the server asked to wait (429, 503); [foreign] is a redirect to another host or to a plain address: a login page of a hotspot does that;
     * [type] is the content type.
     */
    class Reply(val code: Int, val body: String?, val retryAfterMs: Long = 0, val foreign: Boolean = false, val type: String = "")

    /** Hosts a plain `http` address may be on (a server of your own on the phone itself, MT36): the traffic never leaves the phone. */
    val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "[::1]")

    /**
     * Blocking, call it off the main thread. The body of [address] as text, or null when the address is not HTTPS on one of
     * [hosts], there is no connection, the server does not say 200, or the answer is longer than [maxBytes]. A redirect is
     * followed (at most [MAX_REDIRECTS] times) only to another HTTPS address on one of the same [hosts].
     */
    fun get(address: String, hosts: Set<String>, maxBytes: Int = MAX_BYTES, timeoutMs: Int = TIMEOUT_MS, userAgent: String = USER_AGENT, cached: Boolean = false): String? {
        // With [cached] the read goes through the one network client ([Http]): a disk copy of what carries an ETag, and the last good copy when there is no connection.
        if (cached) {
            val request = HttpRequest(address, { it.host in hosts }, maxBytes = maxBytes, connectMs = timeoutMs, readMs = timeoutMs, headers = mapOf("User-Agent" to userAgent))
            return (Http.fetchCached(request) as? HttpReply.Body)?.text
        }
        return fetch(address, hosts, maxBytes, timeoutMs, userAgent).body
    }

    /**
     * As [get], and says why when it fails ([Reply]). The answer is asked compressed (gzip) and read at most [maxBytes] after unpacking. With [localHttp] an address
     * on [LOCAL_HOSTS] may be plain `http`; every other address must be HTTPS on one of [hosts].
     */
    fun fetch(
        address: String, hosts: Set<String>, maxBytes: Int = MAX_BYTES, timeoutMs: Int = TIMEOUT_MS, userAgent: String = USER_AGENT, localHttp: Boolean = false,
        cancel: Cancel? = current.get(),
    ): Reply = try {
        var url = URL(address)
        var redirected = false
        var reply: Reply? = null
        for (hop in 0..MAX_REDIRECTS) {
            val allowed = url.protocol == "https" || (localHttp && url.protocol == "http" && url.host in LOCAL_HOSTS)
            if (!allowed || url.host !in hosts) { reply = Reply(0, null, foreign = redirected); break }
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "gzip")
            }
            cancel?.connection = connection
            // An answer read to its end leaves the connection to the pool of the system (the next request to the same server has no new handshake); any other end closes it.
            var reuse = false
            try {
                if (cancel?.cancelled == true) { reply = Reply(0, null); break }
                val code = connection.responseCode
                if (code in REDIRECTS) {
                    val location = connection.getHeaderField("Location")
                    if (location == null) { reply = Reply(code, null, foreign = true); break }
                    url = URL(url, location)
                    redirected = true
                } else if (code == HttpURLConnection.HTTP_OK) {
                    val body = read(connection, maxBytes)
                    reuse = body != null
                    reply = Reply(code, body, type = connection.contentType.orEmpty()); break
                } else {
                    reply = Reply(code, null, retryAfter(connection.getHeaderField("Retry-After"))); break
                }
            } finally {
                if (!reuse) connection.disconnect()
                cancel?.connection = null
            }
        }
        reply ?: Reply(0, null, foreign = true)
    } catch (_: Exception) {
        Reply(0, null)
    }

    /** The wait a `Retry-After` header asks for (seconds or a date), in ms, at most [MAX_RETRY_AFTER_MS]; 0 when it is missing or not understood. */
    fun retryAfter(value: String?, now: Long = System.currentTimeMillis()): Long {
        val v = value?.trim().orEmpty()
        v.toLongOrNull()?.let { return (it * 1000).coerceIn(0, MAX_RETRY_AFTER_MS) }
        return runCatching { java.time.ZonedDateTime.parse(v, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now }.getOrDefault(0L).coerceIn(0, MAX_RETRY_AFTER_MS)
    }

    private fun read(connection: HttpURLConnection, maxBytes: Int): String? = connection.inputStream.use { raw ->
        val stream = if ("gzip".equals(connection.contentEncoding, ignoreCase = true)) java.util.zip.GZIPInputStream(raw) else raw
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (out.size() + read > maxBytes) return null
            out.write(buffer, 0, read)
        }
        out.toString(Charsets.UTF_8.name())
    }

    /**
     * Blocking. Downloads [address] (HTTPS on one of [hosts], redirects only inside them) to [target] and keeps it only when it is at most
     * [maxBytes] long and its SHA-256 is [sha256]; [onProgress] is told 0 to 100 as it goes. False, and no file left, when anything is wrong.
     */
    fun download(address: String, hosts: Set<String>, target: File, sha256: String, maxBytes: Long, onProgress: (Int) -> Unit): Boolean {
        val ok = runCatching {
            target.parentFile?.mkdirs()
            var url = URL(address)
            repeat(MAX_REDIRECTS + 1) {
                require(url.protocol == "https" && url.host in hosts)
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                try {
                    val code = connection.responseCode
                    if (code in REDIRECTS) {
                        url = URL(url, connection.getHeaderField("Location") ?: return@runCatching false)
                        return@repeat
                    }
                    if (code != HttpURLConnection.HTTP_OK) return@runCatching false
                    val total = connection.contentLengthLong
                    if (total > maxBytes) return@runCatching false
                    val digest = MessageDigest.getInstance("SHA-256")
                    var done = 0L
                    var last = -1
                    connection.inputStream.use { input ->
                        target.outputStream().use { out ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                done += n
                                if (done > maxBytes) return@runCatching false
                                digest.update(buffer, 0, n)
                                out.write(buffer, 0, n)
                                val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                                if (percent != last) { last = percent; onProgress(percent) }
                            }
                        }
                    }
                    if (total > 0 && done != total) return@runCatching false
                    return@runCatching digest.digest().joinToString("") { "%02x".format(it) } == sha256.lowercase()
                } finally {
                    connection.disconnect()
                }
            }
            false
        }.getOrDefault(false)
        if (!ok) target.delete()
        return ok
    }

    /** The same plain name on every request the launcher makes, for everybody (F298). */
    const val USER_AGENT = "MetroWinLauncher"

    const val TIMEOUT_MS = 8_000
    const val MAX_BYTES = 256 * 1024
    const val MAX_REDIRECTS = 3
    const val MAX_RETRY_AFTER_MS = 10 * 60_000L
    private val REDIRECTS = setOf(301, 302, 303, 307, 308)
}
