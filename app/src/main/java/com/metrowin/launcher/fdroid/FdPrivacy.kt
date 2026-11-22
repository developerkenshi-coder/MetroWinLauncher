package com.metrowin.launcher.fdroid

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the mini app reached out to and how much it fetched, kept on the phone and nowhere else: the page "what this app sends" reads it (F296) and the
 * monthly limit on a network that costs counts with it (F262, F263). Everything is added up in memory and written at most every 15 seconds.
 */
object FdLedger {
    @Volatile private var app: Context? = null
    private val contacts = HashMap<String, LongArray>()
    private var bytes = 0L
    private var lastFlush = 0L

    fun attach(context: Context) { if (app == null) app = context.applicationContext; FdDiag.attach(context) }

    fun contact(host: String) {
        synchronized(this) { contacts.getOrPut(host) { longArrayOf(0, 0) }.let { it[0] = System.currentTimeMillis(); it[1]++ } }
        tick()
    }

    fun bytes(n: Long) {
        synchronized(this) { bytes += n }
        tick()
    }

    private fun tick() { if (System.currentTimeMillis() - lastFlush > 15_000L) flush() }

    /** Writes what was added up since the last time. */
    fun flush() {
        val context = app ?: return
        val (c, b) = synchronized(this) {
            lastFlush = System.currentTimeMillis()
            if (contacts.isEmpty() && bytes == 0L) return
            val c = HashMap(contacts.mapValues { it.value.clone() })
            val b = bytes
            contacts.clear(); bytes = 0
            c to b
        }
        runCatching {
            val store = FdStore(context)
            if (c.isNotEmpty()) store.saveContacts(merge(store.contacts(), c.mapValues { it.value[0] to it.value[1] }))
            if (b > 0) store.addData(monthKey(System.currentTimeMillis()), b, if (FdNet.policy(context) != FdPolicy.Ok) b else 0L)
        }
    }

    /** The month as `yyyyMM`. */
    fun monthKey(ms: Long): String = SimpleDateFormat("yyyyMM", Locale.US).format(Date(ms))

    /** The old record and the new contacts together: the latest time, the sum of the counts. */
    fun merge(old: Map<String, Pair<Long, Long>>, new: Map<String, Pair<Long, Long>>): Map<String, Pair<Long, Long>> =
        (old.keys + new.keys).associateWith { h -> maxOf(old[h]?.first ?: 0L, new[h]?.first ?: 0L) to ((old[h]?.second ?: 0L) + (new[h]?.second ?: 0L)) }

    /** Whether [add] more bytes on a network that costs would pass the [limitMb] of the month, given [used] so far (F262); a limit of 0 is none. */
    fun overLimit(limitMb: Int, used: Long, add: Long): Boolean = limitMb > 0 && used + add > limitMb * 1024L * 1024L
}
