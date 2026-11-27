package com.metrowin.launcher.maps

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import com.metrowin.launcher.data.SafeHttp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/** The public services the map asks; [label] is the name of the service (a proper name, not translated) in the count of requests of the options. */
enum class NetService(val key: String, val label: String) {
    Search("search", "Nominatim"), Route("route", "OSRM"), Transit("transit", "Transitous"), Height("height", "Open-Meteo"), Overpass("overpass", "Overpass"),
}

/** Why a request was not made or did not give an answer worth reading, when the user should be told (a toast of the map says it). */
enum class NetProblem(@StringRes val message: Int) {
    Busy(R.string.mp13_net_busy), Portal(R.string.mp13_net_portal), Metered(R.string.mp13_net_metered), Format(R.string.mp13_net_format), Local(R.string.mt5_net_local),
}

/** The wait between tries (MT21): exponential with a jitter, the `Retry-After` of the server when it is longer. */
object Backoff {
    const val ATTEMPTS = 3
    const val BASE_MS = 600L
    const val CAP_MS = 6_000L

    /** The longest wait for a try again that is made now: a server that asks for more is left alone for that time instead (the pause of the service). */
    const val MAX_WAIT_MS = 10_000L
    const val BUDGET_MS = 15_000L
    const val DEFAULT_PAUSE_MS = 60_000L
    const val SHORT_PAUSE_MS = 20_000L

    /** The wait before the try number [attempt] + 1 (1 is the first try again): [random] (0 to 1) moves it between half and one and a half of the step. */
    fun delay(attempt: Int, retryAfterMs: Long, random: Double): Long =
        maxOf((minOf(CAP_MS, BASE_MS shl (attempt - 1).coerceIn(0, 10)) * (0.5 + random.coerceIn(0.0, 1.0))).toLong(), retryAfterMs)

    /** A try again may help: the server is busy or in trouble, or there was no connection (not a refusal of the address, not a call that was called off). */
    fun retryable(r: SafeHttp.Reply) = r.code == 429 || r.code == 502 || r.code == 503 || r.code == 504 || (r.code == 0 && !r.foreign)
}

/** The timeout of a request for the network in use (MT28): short on Wi-Fi, longer on mobile data, longest on a slow link. */
object Timeouts {
    fun adaptive(wifi: Boolean, downKbps: Int): Int = when {
        downKbps in 1..1999 -> 20_000
        wifi -> 8_000
        else -> 12_000
    }
}

/** The services that said "too many requests" or "come back later": nothing is asked of them until the time they asked (MT22). The clock is given, so a test can move it. */
class Pauses(private val clock: () -> Long = System::currentTimeMillis) {
    private val until = ConcurrentHashMap<String, Long>()

    /** A pause is of a service on a host: a "too many" of the public server must not stop the server of the user's own for the same service. */
    private fun key(service: NetService, host: String) = service.key + "|" + host

    fun left(service: NetService, host: String = ""): Long = ((until[key(service, host)] ?: 0L) - clock()).coerceAtLeast(0L)

    fun set(service: NetService, ms: Long, host: String = "") { until[key(service, host)] = clock() + ms }
}

/** Identical requests at the same time are one (MT24): the later ones wait for the first and take its answer. A call that gave nothing (failed, called off) is not left to the others: they ask for themselves. */
class SingleFlight {
    private val flights = ConcurrentHashMap<String, CompletableFuture<Any?>>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> run(key: String, work: () -> T?): T? {
        repeat(2) {
            val mine = CompletableFuture<Any?>()
            val first = flights.putIfAbsent(key, mine)
            if (first == null) {
                var result: T? = null
                try {
                    result = work()
                    return result
                } finally {
                    flights.remove(key, mine)
                    mine.complete(result)
                }
            }
            val got = try { first.get() } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return null } catch (_: Exception) { null }
            if (got != null) return got as T
        }
        return work()
    }
}

/** What the runner does and learns: the tries (a try is [send]), the waits ([sleep], false when it was called off) and a clock of chance. Pure, so a test gives it a script. */
internal class NetRunner(
    private val send: () -> SafeHttp.Reply,
    private val sleep: (Long) -> Boolean,
    private val random: () -> Double = Math::random,
    private val stop: () -> Boolean = { false },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** [pauseMs] above 0: leave the service alone for that long. */
    class Outcome(val reply: SafeHttp.Reply, val pauseMs: Long = 0L)

    fun run(): Outcome {
        var waited = 0L
        var attempt = 0
        val started = clock()
        while (true) {
            val r = send()
            if (r.code == 200 || stop() || !Backoff.retryable(r)) return Outcome(r)
            attempt++
            val busy = r.code == 429 || r.code == 503
            val ask = r.retryAfterMs
            if (busy && ask > Backoff.MAX_WAIT_MS) return Outcome(r, ask)
            if (r.code == 429 && ask == 0L) return Outcome(r, Backoff.DEFAULT_PAUSE_MS)
            val wait = Backoff.delay(attempt, ask, random())
            // The time the tries themselves took counts too (a slow link: three tries of 20 s are not "15 s of waiting").
            if (attempt >= Backoff.ATTEMPTS || maxOf(waited, clock() - started) + wait > Backoff.BUDGET_MS) return Outcome(r, if (busy) Backoff.SHORT_PAUSE_MS else 0L)
            if (!sleep(wait)) return Outcome(SafeHttp.Reply(0, null))
            waited += wait
        }
    }
}

/** Answers kept on the disk with an expiry (MT25), in the cache folder of the app (the system may empty it), at most [maxBytes]; the oldest go first. A file is a hash of the address: no address, no place in a name. */
class DiskCache(private val dir: File, private val maxBytes: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private fun file(key: String) = File(dir, MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(40))

    /** The answer kept for [key] when it is younger than [ttlMs]; an older one is removed. */
    fun get(key: String, ttlMs: Long): String? {
        val f = file(key)
        if (!f.isFile) return null
        if (clock() - f.lastModified() > ttlMs) { f.delete(); return null }
        return runCatching { f.readText() }.getOrNull()
    }

    fun put(key: String, text: String) {
        if (text.length > maxBytes / 4) return
        val f = file(key)
        if (AtomicText.write(f, text)) f.setLastModified(clock())
        trim()
    }

    fun bytes(): Long = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    /** To three quarters of the limit, the oldest first, when over it. */
    fun trim() {
        if (bytes() <= maxBytes) return
        var total = bytes()
        dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }?.forEach { if (total > maxBytes * 3 / 4) { total -= it.length(); it.delete() } }
    }

    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}

/** The network as the phone says it: connected or not, metered or not, and how fast. */
internal class NetState(private val manager: ConnectivityManager?) {
    fun online() = manager == null || manager.activeNetwork != null

    fun metered() = manager?.isActiveNetworkMetered == true

    fun timeoutMs(): Int {
        val c = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        val fast = c?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true || c?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        return Timeouts.adaptive(fast, c?.linkDownstreamBandwidthKbps ?: 0)
    }
}

/**
 * The one place a request of the map passes (MT21 to MT31): the pause after "too many", the stop on a metered network, the answers kept on the disk, identical requests that
 * are one, the tries again with backoff, the count of requests, the sign of a hotspot page in place of the answer. The rest of the launcher has [SafeHttp] and no more.
 */
internal object NetCore {
    private val pauses = Pauses()
    private val flights = SingleFlight()

    @Volatile private var store: MapsStore? = null

    @Volatile private var state: NetState? = null

    @Volatile private var cache: DiskCache? = null

    /**
     * The name sent to the public servers of the map (Nominatim, the routes, the tiles): the app, its version and where to write to, as their rules ask ("MetroWinLauncher/26.11.25B (+https://...)").
     * The rest of the launcher keeps the plain name of [SafeHttp]; before [setup] (and in a test) that is also the name here.
     */
    @Volatile private var agentValue = SafeHttp.USER_AGENT

    fun agent(): String = agentValue

    /** The problems to tell: the map shows a toast for each (not the same one twice within five seconds). */
    val problems = MutableSharedFlow<NetProblem>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile private var lastSaid = 0L

    @Volatile private var lastProblem: NetProblem? = null

    /** Gives the core what it needs from the phone; before this call (and in a test) there are no counts, no disk, no metered stop and the default timeout. */
    fun setup(context: Context) {
        val app = context.applicationContext
        store = MapsStore(app).also { MapsHealth.setup(app, it.on(MapsOption.RequestLog)) }
        state = NetState(app.getSystemService(ConnectivityManager::class.java))
        cache = DiskCache(File(app.cacheDir, "maps_net"), DISK_BYTES)
        agentValue = Transit.userAgent(app)
    }

    /** The answers kept on the disk are only there with the history on: they hold what was searched. */
    fun disk(): DiskCache? = cache?.takeIf { store?.on(MapsOption.History) == true }

    fun diskBytes(): Long = cache?.bytes() ?: 0L

    fun clearDisk() { cache?.clear() }

    private fun say(problem: NetProblem) {
        val now = System.currentTimeMillis()
        if (problem == lastProblem && now - lastSaid < 5_000) return
        lastProblem = problem
        lastSaid = now
        problems.tryEmit(problem)
    }

    /** A hotspot answers with a page of its own (HTML) or sends the request to its own address: a JSON that was expected is not there. */
    fun portal(r: SafeHttp.Reply): Boolean = r.foreign || (r.code == 200 && (r.type.contains("html", true) || r.body?.trimStart()?.startsWith("<") == true))

    /** Blocking. The text of the answer, or null (the reason, when the user should know, is in [problems]). [gate] books the slot of a service that wants one request a second. */
    fun call(
        service: NetService, url: String, hosts: Set<String>, maxBytes: Int, agent: String = "", diskTtlMs: Long = 0L, gate: RateGate? = null,
    ): String? {
        val disk = if (diskTtlMs > 0) disk() else null
        disk?.get(url, diskTtlMs)?.let { return it }
        // Only an answer that reads as JSON is kept: a page of error or a cut body would otherwise come back from the disk for a day.
        return flights.run(url) { ask(service, url, hosts, maxBytes, agent, gate)?.also { if (looksJson(it)) disk?.put(url, it) } }
    }

    /** The services of the map all answer in JSON. */
    fun looksJson(text: String): Boolean = text.trimStart().let { it.startsWith("{") || it.startsWith("[") }

    private fun ask(service: NetService, url: String, hosts: Set<String>, maxBytes: Int, agent: String, gate: RateGate?): String? {
        val host = hosts.singleOrNull().orEmpty()
        if (pauses.left(service, host) > 0) { say(NetProblem.Busy); return null }
        val s = state
        if (s != null && !s.online()) return null
        if (store?.on(MapsOption.LocalOnly) == true) { say(NetProblem.Local); return null }
        if (s?.metered() == true && store?.on(MapsOption.MeteredStop) == true) { say(NetProblem.Metered); return null }
        val timeout = s?.timeoutMs() ?: SafeHttp.TIMEOUT_MS
        val token = SafeHttp.current.get()
        val outcome = NetRunner(
            send = {
                val wait = gate?.book() ?: 0L
                if (wait > 0 && !pause(wait)) { gate?.release(); SafeHttp.Reply(0, null) }
                else {
                    store?.countRequest(service)
                    val t0 = System.nanoTime()
                    SafeHttp.fetch(url, hosts, maxBytes, timeout, agent.ifEmpty { agentValue }, localHttp = true).also { MapsHealth.record(service, url, it.code, (System.nanoTime() - t0) / 1_000_000, it.body?.length ?: 0) }
                }
            },
            sleep = ::pause, stop = { token?.cancelled == true },
        ).run()
        val reply = outcome.reply
        if (outcome.pauseMs > 0) { pauses.set(service, outcome.pauseMs, host); say(NetProblem.Busy) }
        if (portal(reply)) { say(NetProblem.Portal); return null }
        return reply.body.takeIf { reply.code == 200 }
    }

    /** The one wait of the map: a short sleep of a thread that is off the main one and may be called off (the thread is interrupted), so it ends at once when the user asks for something else. */
    fun pause(ms: Long): Boolean = try {
        Thread.sleep(ms)
        true
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }

    /** The answer was there but not in the shape the map reads: the server may have changed (MT32). */
    fun badFormat() = say(NetProblem.Format)

    const val DISK_BYTES = 6L * 1024 * 1024
}

/**
 * The network work of the map off the main thread, and called off with the coroutine (MT23): when the coroutine is cancelled (the user asked for something else, the screen
 * went) the connection it holds is closed and a wait ends, so the answer that nobody wants stops using the network.
 */
internal suspend fun <T> netIo(block: () -> T): T = coroutineScope {
    val token = SafeHttp.Cancel()
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { token.cancel() } }
    try {
        runInterruptible(Dispatchers.IO) {
            SafeHttp.current.set(token)
            try { block() } finally { SafeHttp.current.remove() }
        }
    } finally {
        watcher.cancel()
    }
}
