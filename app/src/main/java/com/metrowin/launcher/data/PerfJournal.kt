package com.metrowin.launcher.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * How long the slow steps of the launcher took, for the bug ticket: the log of Android keeps minutes, and the lag of a phone is told
 * hours later (or after the process was killed), so the last [MAX_LINES] lines are kept in a file of their own and read back at the next start.
 * Only a name and a number of milliseconds per line, never what a person wrote (see LogPrivacyTest: this does not use the log of Android).
 */
object PerfJournal {
    const val MAX_LINES = 150

    /** A step shorter than this is not worth a line (see [time]). */
    const val SLOW_MS = 20L

    private val lines = ArrayDeque<String>()
    private var file: File? = null
    private val queued = AtomicBoolean(false)
    private val writer by lazy { Executors.newSingleThreadExecutor { Thread(it, "perf-journal").apply { isDaemon = true } } }

    /** Reads what the last run left; the lines of this run follow it. */
    @Synchronized
    fun init(target: File) {
        file = target
        lines.clear()
        runCatching { lines.addAll(target.readLines().takeLast(MAX_LINES)) }
    }

    /** One line: when, what, how long, and [extra] (a count, a phase) if there is one. */
    fun note(label: String, ms: Long, extra: String = "", now: Long = System.currentTimeMillis()) {
        val line = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(now) + " $label ${ms}ms" + if (extra.isEmpty()) "" else " $extra"
        synchronized(this) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        persist()
    }

    /** Runs [block] and writes a line when it took [minMs] or more. */
    inline fun <T> time(label: String, extra: String = "", minMs: Long = SLOW_MS, block: () -> T): T {
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            val ms = (System.nanoTime() - start) / 1_000_000
            if (ms >= minMs) note(label, ms, extra)
        }
    }

    @Synchronized
    fun snapshot(): List<String> = lines.toList()

    private fun persist() {
        if (file != null && queued.compareAndSet(false, true)) writer.execute { queued.set(false); write() }
    }

    private fun write() {
        val target = synchronized(this) { file } ?: return
        runCatching { target.writeText(snapshot().joinToString("\n", postfix = "\n")) }
    }
}
