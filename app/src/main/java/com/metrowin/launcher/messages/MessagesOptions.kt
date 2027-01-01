package com.metrowin.launcher.messages

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.edit
import com.metrowin.launcher.data.SecureStore
import com.metrowin.launcher.people.PeopleBook

/**
 * The options of the messages app (the "⋯" menu of its application bar), kept in the app's own preferences. What touches privacy, the
 * network, the battery or a permission starts off; what is only looks starts on. Fixes (the privacy of the notification, drafts, the
 * conversation match by number...) are not options.
 */
class MessagesOptions(context: Context) {
    enum class Key(val id: String, val default: Boolean) {
        /** Day separators, bubbles grouped by sender, adaptive width, links, delivery icon, failed in red. */
        Bubbles("rich_bubbles", true),
        /** An initial or the photo of the contact in each conversation, and the photo in the title of a conversation. */
        Avatars("avatars", true),
        /** The list follows the messages of the phone as they change (an observer), instead of waiting for refresh. */
        Live("live_list", true),
        /** Two panes (list and conversation) when the screen is wide. */
        Panes("two_panes", true),
        /** Chips of quick replies over the box of a conversation. */
        Quick("quick_replies", false),
        /** Ask the network for the delivery report of each message sent (the SMS centre tells when it arrived). */
        Delivery("delivery_reports", false),
        /** Two SIMs: the SIM of the contact, the default for texts, or a question (asks once for the permission to read the SIM list). */
        Sims("sim_choice", true),
        /** A "copy code" button on the notification of a message with a one-time code. */
        Otp("otp_copy", false),
        /** Chips over the list to see only promotions or only banks (sorted on the phone by sender and words). */
        Categories("categories", false),
        /** Messages of blocked numbers are kept but not told; blocking from the long press menu. */
        Block("spam_block", false),
        /** The notification shows the text of the message on the lock screen too (off: "new message" only). */
        Lock("lock_text", false),
        /** After "send" the text waits a few seconds in a bar with a button to take it back. */
        Undo("undo_send", false),
        /** In the list, the one-time codes of a message are covered by dots. */
        HideCodes("hide_codes", false),
        /** No screenshots, and no picture of the messages in the list of recent apps. */
        Secure("secure_screen", false),
        /** The messages with a code are deleted after 24 hours (only when the launcher is the messaging app). */
        PurgeCodes("purge_codes", false),
        /** The app opens only after the fingerprint or the PIN of the phone (as the vault of the photos does). */
        AppLock("app_lock", false),
    }

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val state = mutableStateMapOf<String, Boolean>().apply { Key.entries.forEach { put(it.id, prefs.getBoolean(it.id, it.default)) } }

    fun on(key: Key): Boolean = state[key.id] ?: key.default

    fun set(key: Key, value: Boolean) {
        state[key.id] = value
        prefs.edit { putBoolean(key.id, value) }
    }

    // --- what the phone cannot keep when the launcher is not the messaging app

    /** The time up to which the conversation was read here, for when Android refuses to mark it read (the launcher is not the messaging app). */
    fun seenUpTo(thread: Long): Long = prefs.getLong("seen:$thread", 0)

    fun markSeen(thread: Long, now: Long = System.currentTimeMillis()) = prefs.edit { putLong("seen:$thread", now) }

    // --- blocked numbers and rules (kept encrypted: it says whom the user avoids). A line is a number, or a rule: "p:" prefix, "a:" sender name, "w:" word

    private fun lines(): List<String> = prefs.getString(BLOCKED, null)?.let(SecureStore::decrypt)?.split('\n')?.filter(String::isNotEmpty).orEmpty()

    fun blocked(): List<String> = lines().filterNot(MessagesLogic::isRule)

    fun rules(): List<String> = lines().filter(MessagesLogic::isRule)

    /** True when the option is on and [address] is a blocked number, or a rule stops it (the rules of a word look at [body]). */
    fun isBlocked(address: String, body: String = ""): Boolean =
        on(Key.Block) && lines().any { if (MessagesLogic.isRule(it)) MessagesLogic.ruleMatches(it, address, body) else PeopleBook.sameNumber(it, address) }

    fun block(address: String, on: Boolean) {
        val rest = lines().filterNot { !MessagesLogic.isRule(it) && PeopleBook.sameNumber(it, address) }
        SecureStore.putSecure(prefs, BLOCKED, (if (on) rest + address else rest).joinToString("\n"))
    }

    /** Adds ([on]) or takes away a rule: [kind] is p, a or w. */
    fun rule(kind: Char, value: String, on: Boolean) {
        val line = "$kind:" + value.replace('\n', ' ').trim()
        if (line.length <= 2) return
        val rest = lines().filterNot { it == line }
        SecureStore.putSecure(prefs, BLOCKED, (if (on) rest + line else rest).joinToString("\n"))
    }

    /** The messages sent while the launcher was not the messaging app (Android keeps none of them), newest last, as "millis TAB text". */
    fun sentLocal(address: String): List<Pair<Long, String>> =
        prefs.getString(sentKey(address), null)?.let(SecureStore::decrypt)?.lines()?.mapNotNull { line ->
            line.substringBefore('\t').toLongOrNull()?.let { it to line.substringAfter('\t').replace(" ", "\n") }
        }.orEmpty()

    fun addSentLocal(address: String, at: Long, body: String) {
        val all = (sentLocal(address) + (at to body)).takeLast(MAX_LOCAL)
        SecureStore.putSecure(prefs, sentKey(address), all.joinToString("\n") { "${it.first}\t${it.second.replace("\n", " ")}" })
    }

    private fun sentKey(address: String) = "sent:" + DraftKeys.of(address)

    private companion object {
        const val FILE = "metrowin_messages"
        const val BLOCKED = "blocked"
        const val MAX_LOCAL = 100
    }
}

/** The key of a draft or of a saved list for a conversation: a hash of the number (its last nine digits), so the file holds no number in the clear. */
internal object DraftKeys {
    fun of(address: String): String {
        val digits = address.filter { it.isDigit() }
        val basis = if (',' in address || digits.isEmpty()) address else digits.takeLast(9)
        return java.security.MessageDigest.getInstance("SHA-256").digest(basis.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }
}

/**
 * What the user sets on a conversation: pinned (kept on top), silenced (no notification) and archived (out of the list). Each is a set of
 * [DraftKeys], so the file holds no number in the clear.
 */
class MessagesLists(context: Context) {
    enum class Flag(val id: String) { Pinned("pinned"), Muted("muted"), Archived("archived") }

    private val prefs = context.applicationContext.getSharedPreferences("metrowin_messages", Context.MODE_PRIVATE)
    private val tick = androidx.compose.runtime.mutableIntStateOf(0)

    fun has(flag: Flag, address: String): Boolean {
        tick.intValue
        return DraftKeys.of(address) in (prefs.getStringSet(flag.id, null) ?: emptySet())
    }

    fun set(flag: Flag, address: String, on: Boolean) {
        val key = DraftKeys.of(address)
        val now = prefs.getStringSet(flag.id, null).orEmpty().toMutableSet()
        if (if (on) now.add(key) else now.remove(key)) prefs.edit { putStringSet(flag.id, now) }
        tick.intValue++
    }
}
