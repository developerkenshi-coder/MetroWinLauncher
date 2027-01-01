package com.metrowin.launcher.maps

import android.content.Context
import android.os.Build
import android.os.Debug
import com.metrowin.launcher.data.CrashLog
import java.io.File

/** One request of the map as the log keeps it: when, which service, which endpoint (no query, no numbers of a place), the code (0 no answer), the milliseconds and the bytes. */
internal class NetEntry(val at: Long, val service: NetService, val endpoint: String, val code: Int, val ms: Long, val bytes: Int) {
    val failed get() = code != 200

    fun line() = "$at|${service.key}|$endpoint|$code|$ms|$bytes"

    companion object {
        fun parse(line: String): NetEntry? = runCatching {
            val p = line.split('|')
            NetEntry(p[0].toLong(), NetService.entries.first { it.key == p[1] }, p[2], p[3].toInt(), p[4].toLong(), p[5].toInt())
        }.getOrNull()
    }
}

/** What a service did in the log: how many requests, how many failed, the time they took. */
internal class ServiceHealth(val service: NetService, val requests: Int, val failed: Int, val avgMs: Long, val maxMs: Long)

/**
 * The health of the map (MT80, MT97): the requests it made (service, endpoint, code, time, size; never an address, a query or a coordinate), the failures, the times and the memory.
 * All of it stays on the phone. The list of the session lives in memory; with the option [MapsOption.RequestLog] it is kept in a file as well, so it survives the process.
 */
internal object MapsHealth {
    const val MAX = 200
    private val ring = ArrayDeque<NetEntry>()

    @Volatile private var file: File? = null

    @Volatile private var keep = false

    private val VERSION = Regex("""v\d+""")

    /** The endpoint of an address as a person may read it: the path, where a part with a digit in it (a coordinate, an id) is a dot, and nothing after the "?". */
    fun endpoint(url: String): String {
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
        val parts = path.split('/').filter { it.isNotEmpty() }.map { if (it.any { c -> c.isDigit() } && !VERSION.matches(it)) "…" else it.take(24) }
        return "/" + parts.take(5).joinToString("/")
    }

    fun setup(context: Context, keepOnPhone: Boolean) {
        val f = File(mapsDir(context), "requests.log")
        synchronized(ring) {
            if (file == null || file != f) { file = f; ring.clear(); if (keepOnPhone) f.takeIf { it.isFile }?.readLines()?.mapNotNull(NetEntry::parse)?.takeLast(MAX)?.let { ring.addAll(it) } }
            keep = keepOnPhone
        }
    }

    /** The option changed: kept on the phone from now on (what the session has goes in), or the file taken away. */
    fun keepOnPhone(on: Boolean) = synchronized(ring) { keep = on; if (on) write() else file?.delete(); Unit }

    fun record(service: NetService, url: String, code: Int, ms: Long, bytes: Int, at: Long = System.currentTimeMillis()) = synchronized(ring) {
        ring.addLast(NetEntry(at, service, endpoint(url), code, ms, bytes))
        while (ring.size > MAX) ring.removeFirst()
        if (keep) write()
    }

    private fun write() { file?.let { AtomicText.write(it, ring.joinToString("\n") { e -> e.line() }) } }

    fun entries(): List<NetEntry> = synchronized(ring) { ring.toList() }

    fun clear() = synchronized(ring) { ring.clear(); file?.delete(); Unit }

    fun services(entries: List<NetEntry> = entries()): List<ServiceHealth> = NetService.entries.mapNotNull { s ->
        val l = entries.filter { it.service == s }
        if (l.isEmpty()) null else ServiceHealth(s, l.size, l.count { it.failed }, l.sumOf { it.ms } / l.size, l.maxOf { it.ms })
    }

    /** Megabytes in use by the app (heap and native), and the most the heap may grow to. */
    fun memoryMb(): Pair<Int, Int> {
        val rt = Runtime.getRuntime()
        return ((rt.totalMemory() - rt.freeMemory() + Debug.getNativeHeapAllocatedSize()) / MB).toInt() to (rt.maxMemory() / MB).toInt()
    }

    private const val MB = 1024L * 1024L

    /** A text without a number that could be a coordinate (three or more decimals): what a stack or a message may carry. */
    fun scrub(text: String) = text.replace(Regex("""-?\d{1,3}\.\d{3,}"""), "…")

    /** The text of the report of an error (MT98): the version, the phone, the counts, the times, the memory, the last requests and the last crash, with no place in it. Shared by the user, never sent. */
    fun report(context: Context, store: MapsStore, now: Long = System.currentTimeMillis()): String {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        val (used, max) = memoryMb()
        val all = entries()
        return buildString {
            appendLine("Mappe · MetroWin Launcher $version · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
            appendLine("memory $used/$max MB · ${java.util.Date(now)}")
            store.requestCounts().forEach { (s, today, total) -> appendLine("${s.label}: today $today, all $total") }
            services(all).forEach { appendLine("${it.service.label}: ${it.requests} requests, ${it.failed} failed, ${it.avgMs} ms (max ${it.maxMs})") }
            appendLine("last requests:")
            all.takeLast(30).forEach { appendLine("  " + it.line()) }
            CrashLog.read(context.filesDir)?.lineSequence()?.take(6)?.joinToString("\n")?.let { appendLine("last crash:"); appendLine(scrub(it)) }
        }
    }
}

/**
 * A crash during a drive (MT99): the drive is written again at that moment and a mark is left, so that the next start says what happened and picks the drive up. The crash itself goes on
 * to the handler that was there before (the log of the launcher and then the system), so nothing is hidden from the tools of the system.
 */
internal object NavCrash {
    private const val MARK = "nav_crash"
    @Volatile private var installed = false

    fun install(context: Context, again: Boolean = false) {
        if (installed && !again) return
        installed = true
        val dir = mapsDir(context.applicationContext)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(dir, NavSession.active) { NavSession.saveNow() }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Only while [driving]: the drive is written ([save], that may fail) and the mark is left. Never throws: it runs while the app is dying. */
    fun record(dir: File, driving: Boolean, save: () -> Unit) {
        if (!driving) return
        runCatching(save)
        runCatching { dir.mkdirs(); File(dir, MARK).writeText(System.currentTimeMillis().toString()) }
    }

    /** True once after a crash in a drive: the mark is taken away. */
    fun take(dir: File): Boolean {
        val f = File(dir, MARK)
        return f.isFile.also { if (it) f.delete() }
    }

    fun take(context: Context): Boolean = take(mapsDir(context))
}
