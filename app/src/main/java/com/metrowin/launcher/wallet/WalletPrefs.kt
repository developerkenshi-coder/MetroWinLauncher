package com.metrowin.launcher.wallet

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * The switches of the wallet, in a file of preferences of its own (the "options" of the menu). Each is a state of Compose, so the screen
 * follows a change at once. What touches privacy (the lock, the history) is off until the user turns it on.
 */
class WalletPrefs(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    inner class Flag(private val key: String, private val default: Boolean) {
        var on by mutableStateOf(prefs.getBoolean(key, default))
            private set

        fun set(value: Boolean) {
            on = value
            prefs.edit { putBoolean(key, value) }
        }
    }

    /** No screenshot and no picture in the list of recent apps while a card or its code is on the screen. */
    val secure = Flag("secure", true)
    val encryptedExport = Flag("encrypted_export", false)
    val lock = Flag("lock", false)
    val history = Flag("history", false)
    val motion = Flag("motion", true)
    val expiry = Flag("expiry", true)
    val preview = Flag("preview", true)
    val rich = Flag("rich", true)
    val grid = Flag("grid", false)
    val group = Flag("group", false)
    val scanExtras = Flag("scan_extras", true)

    /** Opening the wallet (the tile too) goes straight to the card used most, when the history says which. */
    val direct = Flag("direct", false)

    /** A button that copies the number; the copy is marked as sensitive and the clipboard is emptied after 30 seconds. Off: a number in the clipboard can be read by other apps. */
    val copy = Flag("copy", false)

    /** A reminder a week before a card ends; it says the name of the card, so it is off until asked. */
    val alert = Flag("alert", false)

    /** The number under the code in large type and in groups of four. */
    val bigNumber = Flag("big_number", false)

    /** The groups of the list are the user's labels, not the kinds. */
    val groupLabel = Flag("group_label", false)

    /** A reminder in the list that a backup is due (no notification). */
    val backupNudge = Flag("backup_nudge", true)

    /** After how many days an expired ticket is removed by itself: 0 (never), 7 or 30. */
    var purgeDays by mutableStateOf(prefs.getInt("purge_days", 0).takeIf { it in PURGE }  ?: 0)
        private set

    fun nextPurge() {
        purgeDays = PURGE[(PURGE.indexOf(purgeDays) + 1) % PURGE.size]
        prefs.edit { putInt("purge_days", purgeDays) }
    }

    /** How long a card that was opened stays open to the next one without asking for the lock again. */
    var relock by mutableStateOf(runCatching { Relock.valueOf(prefs.getString("relock", null) ?: "") }.getOrDefault(Relock.Minute))
        private set

    fun nextRelock() {
        relock = Relock.entries[(relock.ordinal + 1) % Relock.entries.size]
        prefs.edit { putString("relock", relock.name) }
    }

    /** The backup reminder: when the last backup was made, when the wallet was first seen with cards, and how many cards came since. */
    val lastExport get() = prefs.getLong("last_export", 0L)
    val backupBase get() = prefs.getLong("backup_base", 0L)
    var addedSince by mutableStateOf(prefs.getInt("added_since", 0))
        private set

    fun markExported(now: Long) {
        addedSince = 0
        prefs.edit { putLong("last_export", now); putInt("added_since", 0) }
    }

    /** "Later": the reminder waits for another 90 days. */
    fun snoozeBackup(now: Long) {
        addedSince = 0
        prefs.edit { putLong("backup_base", now); putInt("added_since", 0) }
    }

    fun noteBase(now: Long) {
        if (backupBase == 0L) prefs.edit { putLong("backup_base", now) }
    }

    fun noteAdded(count: Int) {
        if (count <= 0) return
        addedSince += count
        prefs.edit { putInt("added_since", addedSince) }
    }

    var sort by mutableStateOf(runCatching { SortMode.valueOf(prefs.getString("sort", null) ?: "") }.getOrDefault(SortMode.Name))
        private set

    fun nextSort() {
        sort = SortMode.entries[(sort.ordinal + 1) % SortMode.entries.size]
        prefs.edit { putString("sort", sort.name) }
    }

    companion object {
        private val PURGE = listOf(0, 7, 30)
        const val FILE = "metrowin_wallet"
    }
}

/** How long the lock of the phone is not asked again after a card was opened. */
enum class Relock(val millis: Long) {
    Always(0L), Minute(60_000L), FiveMinutes(300_000L), WhileOpen(Long.MAX_VALUE);

    /** Whether opening a card needs the lock now, [last] being when it was last given (0 for never). */
    fun needsToOpen(now: Long, last: Long): Boolean = last == 0L || (millis != Long.MAX_VALUE && now - last >= millis)

    /** Whether a card page brought back by the system (not opened by a touch) must give way: only when the lock was never given or has run out; "every time" counts the touch that opened it. */
    fun needsToStay(now: Long, last: Long): Boolean = last == 0L || (millis in 1 until Long.MAX_VALUE && now - last >= millis)
}
