package com.metrowin.launcher.fdroid

import android.content.Context
import android.net.ConnectivityManager
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.jar.JarFile
import javax.net.ssl.SSLException

/** The pause that keeps a download at or under a speed (F227). */
object FdRate {
    /** Nanoseconds to wait after [bytes] arrived in [elapsedNanos] so the average stays at [limitBps] bytes a second; 0 for no limit or when behind. */
    fun sleepNanos(bytes: Long, elapsedNanos: Long, limitBps: Long): Long =
        if (limitBps <= 0) 0 else (bytes * 1_000_000_000L / limitBps - elapsedNanos).coerceIn(0, 1_000_000_000L)
}

/** A failure the user can be told about in words (F18). */
class FdFailure(val kind: FdError, detail: String = "") : IOException(detail.ifEmpty { kind.name })

/** Whether the connection is one to be careful with (F36, F37). */
enum class FdPolicy { Ok, Metered, DataSaver }

/**
 * The network of the F-Droid mini app. Everything goes through here: HTTPS only, only hosts the repository (or its mirrors, which its own
 * signed index named) uses (F40), a proxy of the user's when they set one (F39), and every file that matters is checked (a hash, or a signature)
 * before anything reads it.
 */
object FdNet {
    private const val TIMEOUT_MS = 20_000
    private const val REDIRECTS = 4

    /** The one name every request carries, the same for everybody: no version, no device, no identifier (F298). */
    const val USER_AGENT = com.metrowin.launcher.data.SafeHttp.USER_AGENT

    /** What no retry will change. */
    private val FATAL = setOf(FdError.Signature, FdError.Fingerprint, FdError.Format, FdError.Blocked, FdError.Disk, FdError.Rollback, FdError.Future)

    /** The proxy the user set, when the switch is on and the address is a good `host:port`. */
    fun proxyOf(store: FdStore): Proxy? {
        if (!store.on(FdOption.Proxy)) return null
        val host = store.proxy.substringBeforeLast(':', "")
        val port = store.proxy.substringAfterLast(':', "").toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        return Proxy(if (store.proxyKind == "socks") Proxy.Type.SOCKS else Proxy.Type.HTTP, InetSocketAddress.createUnresolved(host, port))
    }

    /** The hosts a repository may be read from: its own and the ones of its mirrors. */
    fun hostsOf(repo: FdRepo): Set<String> = (listOf(repo.url) + repo.mirrors).mapNotNull { runCatching { URL(it).host }.getOrNull() }.toSet()

    fun policy(context: Context): FdPolicy {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return FdPolicy.Ok
        if (!cm.isActiveNetworkMetered) return FdPolicy.Ok
        return if (cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) FdPolicy.DataSaver else FdPolicy.Metered
    }

    private fun online(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    /** What a failure says to the user. */
    fun classify(e: Throwable, context: Context): FdError = when {
        e is FdFailure -> e.kind
        e is UnknownHostException -> if (online(context)) FdError.Dns else FdError.Offline
        e is SSLException -> FdError.Certificate
        e is SocketTimeoutException -> FdError.Slow
        e is IOException && (e.message.orEmpty().contains("ENOSPC") || e.message.orEmpty().contains("No space")) -> FdError.Disk
        e is IOException && !online(context) -> FdError.Offline
        else -> FdError.Other
    }

    /** Only HTTPS, and only a host the repository named (F40, F299). */
    fun check(target: URL, hosts: Set<String>) {
        if (target.protocol != "https" || target.host !in hosts) throw FdFailure(FdError.Blocked, target.host)
    }

    /** Where a redirect of [from] to [location] leads, when that is still a place allowed: a redirect is never a way out of the list (F299, F330). */
    fun redirect(from: URL, location: String?, hosts: Set<String>): URL {
        val next = URL(from, location ?: throw FdFailure(FdError.Http, "redirect"))
        check(next, hosts)
        return next
    }

    /** Throws [FdError.Corrupt] when the file is not the [size] bytes or the [sha256] the signed index gave; a wrong file is deleted (F330). */
    fun checkFile(target: File, sha256: String?, size: Long) {
        if (size > 0 && target.length() != size) { target.delete(); throw FdFailure(FdError.Corrupt, "size") }
        if (sha256 != null && sha256Of(target) != sha256.lowercase()) { target.delete(); throw FdFailure(FdError.Corrupt, "hash") }
    }

    /**
     * Opens [url] (HTTPS on one of [hosts]; a redirect only to another of them), asking from byte [from] on. The status is checked by the caller:
     * 200 and 206 are an answer, 404 is told as such so a repository without the newer index can fall back to the older one.
     */
    fun open(url: String, hosts: Set<String>, proxy: Proxy?, from: Long = 0, gzip: Boolean = false): HttpURLConnection {
        var target = URL(url)
        for (i in 0..REDIRECTS) {
            check(target, hosts)
            val c = (if (proxy != null) target.openConnection(proxy) else target.openConnection()) as HttpURLConnection
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", USER_AGENT)
            if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
            // Asked for by hand, so the bytes on the wire can be counted and told apart from the ones unpacked (F434); a carried-on fetch asks for the plain file, as a range of the packed one means nothing.
            else if (gzip) c.setRequestProperty("Accept-Encoding", "gzip")
            val code = c.responseCode
            FdLedger.contact(target.host)
            if (code in 300..399) {
                val next = c.getHeaderField("Location")
                c.disconnect()
                target = redirect(target, next, hosts)
                continue
            }
            return c
        }
        throw FdFailure(FdError.Http, "redirects")
    }

    /**
     * Fetches the first of [urls] that answers into [target] and keeps it only when it is [size] bytes (when known) and its SHA-256 is [sha256]
     * (when known); with [resume] a part that is there is carried on (F6). [onProgress] is told how many bytes of how many (0 when unknown).
     * Returns the `max-age` of the answer in seconds, 0 when it says none. A wrong file is deleted and told as [FdError.Corrupt].
     */
    fun download(
        urls: List<String>, hosts: Set<String>, proxy: Proxy?, target: File, sha256: String?, size: Long, maxBytes: Long, resume: Boolean, limitBps: Long = 0,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Long {
        var failure: IOException = FdFailure(FdError.Other)
        for (url in urls) {
            try {
                return one(url, hosts, proxy, target, sha256, size, maxBytes, resume, limitBps, onProgress)
            } catch (e: FdFailure) {
                if (e.kind in FATAL || e.kind == FdError.Corrupt) throw e
                failure = e
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure
    }

    private fun one(
        url: String, hosts: Set<String>, proxy: Proxy?, target: File, sha256: String?, size: Long, maxBytes: Long, resume: Boolean, limitBps: Long,
        onProgress: (Long, Long) -> Unit,
    ): Long {
        // [stats]: the HTTP code, the bytes on the wire and the bytes unpacked, for the page of diagnostics (F486).
        val stats = LongArray(3)
        val began = System.currentTimeMillis()
        val host = runCatching { URL(url).host }.getOrDefault("")
        val kind = FdDiag.kindOf(runCatching { URL(url).path }.getOrDefault(""))
        try {
            return fetchOne(url, hosts, proxy, target, sha256, size, maxBytes, resume, limitBps, onProgress, stats)
                .also { FdDiag.net(FdNetEvent(System.currentTimeMillis(), host, kind, stats[0].toInt(), System.currentTimeMillis() - began, stats[1], stats[2], "")) }
        } catch (e: Exception) {
            // A stop the user asked for is not an error.
            if (e !is FdSync.Stopped) FdDiag.net(FdNetEvent(System.currentTimeMillis(), host, kind, stats[0].toInt(), System.currentTimeMillis() - began, stats[1], stats[2], FdDiag.errorName(e)))
            throw e
        }
    }

    private fun fetchOne(
        url: String, hosts: Set<String>, proxy: Proxy?, target: File, sha256: String?, size: Long, maxBytes: Long, resume: Boolean, limitBps: Long,
        onProgress: (Long, Long) -> Unit, stats: LongArray,
    ): Long {
        target.parentFile?.mkdirs()
        var have = if (resume && target.exists()) target.length() else 0L
        if (have == 0L) target.delete()
        if (size > 0 && have > size) { target.delete(); have = 0 }
        var maxAge = 0L
        if (size <= 0 || have < size) {
            val c = open(url, hosts, proxy, have, gzip = true)
            try {
                val code = c.responseCode
                stats[0] = code.toLong()
                if (code == 416) { target.delete(); throw IOException("range") }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) throw FdFailure(FdError.Http, code.toString())
                if (code == HttpURLConnection.HTTP_OK) have = 0
                // A web page in place of the file (a portal, an error page) is never what was asked for (F305).
                if (FdGuard.badType(c.contentType)) throw FdFailure(FdError.Format, "html")
                maxAge = Regex("max-age=(\\d+)").find(c.getHeaderField("Cache-Control").orEmpty())?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val packed = c.contentEncoding.equals("gzip", true)
                // The length of a packed answer is the packed one: the progress counts what is unpacked, so it is the size the index gave that stands for the whole.
                val total = if (packed) size else c.contentLengthLong.takeIf { it > 0 }?.let { it + have } ?: size
                if (maxOf(total, size) > maxBytes) throw FdFailure(FdError.Format, "too long")
                var done = have
                var last = 0L
                val began = System.nanoTime()
                val from = done
                val wire = CountingInput(c.inputStream)
                java.io.FileOutputStream(target, have > 0).use { out ->
                    (if (packed) java.util.zip.GZIPInputStream(wire, 64 * 1024) else wire).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var counted = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            done += n
                            if (done > maxBytes) throw FdFailure(FdError.Format, "too long")
                            out.write(buffer, 0, n)
                            // The month's figure of data is what came over the network, not what the packed file became.
                            FdLedger.bytes(wire.count - counted); counted = wire.count
                            stats[1] = wire.count; stats[2] = done - from
                            val now = System.nanoTime()
                            if (now - last > 100_000_000L) { last = now; onProgress(done, total) }
                            // The speed the user asked not to pass (F227).
                            val wait = FdRate.sleepNanos(done - from, now - began, limitBps)
                            if (wait > 0) Thread.sleep(wait / 1_000_000L, (wait % 1_000_000L).toInt())
                        }
                    }
                }
                stats[1] = wire.count
                onProgress(done, total)
            } finally {
                c.disconnect()
            }
        }
        checkFile(target, sha256, size)
        return maxAge
    }

    /** An input that counts the bytes that pass through it. */
    private class CountingInput(private val inner: java.io.InputStream) : java.io.InputStream() {
        var count = 0L
        override fun read(): Int = inner.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) count += it }
        override fun close() = inner.close()
    }

    fun sha256Of(file: File): String = MessageDigest.getInstance("SHA-256").let { md ->
        file.inputStream().use { input -> val b = ByteArray(64 * 1024); while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
        hex(md.digest())
    }

    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    /**
     * Runs [block] up to [times] times, waiting longer each time (2 s, 4 s, ...), unless the failure is one no retry will change (F19).
     * [pause] is how it waits: the tests do not.
     */
    fun <T> retry(times: Int = 3, pause: (Long) -> Unit = { Thread.sleep(it) }, block: () -> T): T {
        var wait = 2_000L
        var n = 0
        while (true) {
            try {
                return block()
            } catch (e: FdFailure) {
                if (e.kind in FATAL || ++n >= times) throw e
            } catch (e: IOException) {
                if (++n >= times) throw e
            }
            pause(wait)
            wait *= 2
        }
    }

    // ---- signatures ----

    /** The files of a signed jar that were asked for, and the SHA-256 (hex) of the certificate that signed all of them. */
    class Signed(val files: Map<String, ByteArray>, val fingerprint: String)

    /**
     * Opens [jar] (`entry.jar`, `index-v1.jar`) checking its signature: every file in it is signed, by one certificate. Returns the contents of
     * [wanted] and the fingerprint of that certificate; the caller compares it with the one it trusts (F2).
     */
    fun verify(jar: File, wanted: Set<String>, maxBytes: Long): Signed {
        try {
            JarFile(jar, true).use { zip ->
                var fingerprint: String? = null
                val files = HashMap<String, ByteArray>()
                for (e in zip.entries()) {
                    if (e.isDirectory || e.name.startsWith("META-INF/")) continue
                    if (e.size > maxBytes) throw FdFailure(FdError.Format, e.name)
                    val data = zip.getInputStream(e).use { it.readBytes() }
                    val cert = e.certificates?.firstOrNull() ?: throw FdFailure(FdError.Signature, "unsigned " + e.name)
                    val print = hex(MessageDigest.getInstance("SHA-256").digest(cert.encoded))
                    if (fingerprint != null && fingerprint != print) throw FdFailure(FdError.Signature, "two keys")
                    fingerprint = print
                    if (e.name in wanted) files[e.name] = data
                }
                return Signed(files, fingerprint ?: throw FdFailure(FdError.Signature, "empty"))
            }
        } catch (e: SecurityException) {
            throw FdFailure(FdError.Signature, e.message.orEmpty())
        } catch (e: java.util.zip.ZipException) {
            throw FdFailure(FdError.Format, e.message.orEmpty())
        }
    }
}
