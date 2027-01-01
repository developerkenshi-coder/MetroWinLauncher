package com.metrowin.launcher.mail

import android.content.Context
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.SecureStore
import com.metrowin.launcher.notes.KeystoreCrypt
import com.metrowin.launcher.notes.NoteCrypt
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A message put to sleep: it leaves the inbox and comes back, unread and on top, at [at]. Only a local mark: the server is not touched until then. */
class Asleep(val account: String, val uid: String, val at: Long, val name: String, val address: String, val subject: String)

/** The messages asleep and the ones that woke (to be shown on top until read). Pure; [MailSnooze] keeps it. */
class SnoozeState(val asleep: List<Asleep> = emptyList(), val woken: Map<String, Long> = emptyMap()) {
    private fun key(account: String, uid: String) = "$account/$uid"

    fun add(a: Asleep) = SnoozeState(asleep.filterNot { it.account == a.account && it.uid == a.uid } + a, woken - key(a.account, a.uid))

    /** What is due at [now] for [account] is moved to the woken; the second is what moved. */
    fun takeDue(account: String, now: Long): Pair<SnoozeState, List<Asleep>> {
        val due = asleep.filter { it.account == account && it.at <= now }
        if (due.isEmpty()) return this to due
        return SnoozeState(asleep - due.toSet(), woken + due.associate { key(it.account, it.uid) to it.at }) to due
    }

    fun clearWoken(account: String, uid: String) = if (key(account, uid) in woken) SnoozeState(asleep, woken - key(account, uid)) else this

    fun prune(now: Long) = SnoozeState(asleep, woken.filterValues { now - it < 7 * 86_400_000L })

    /** The list as the user sees it: no message asleep, and the ones that woke (also those whose time has come and nobody has looked yet) unread and dated by their waking. */
    fun apply(list: List<MailMessage>, account: String, now: Long): List<MailMessage> {
        val hidden = asleep.filter { it.account == account && it.at > now }.map { it.uid }.toSet()
        val up = HashMap<String, Long>()
        woken.forEach { (k, at) -> if (k.startsWith("$account/")) up[k.removePrefix("$account/")] = at }
        asleep.filter { it.account == account && it.at <= now }.forEach { up[it.uid] = it.at }
        if (hidden.isEmpty() && up.isEmpty()) return list
        val shown = list.filter { it.id !in hidden }.map { m -> up[m.id]?.let { at -> m.copy(timestamp = maxOf(m.timestamp, at), isUnread = true) } ?: m }
        return if (up.isEmpty()) shown else shown.sortedByDescending { it.timestamp }
    }

    fun encode(): String = JSONObject()
        .put("asleep", JSONArray().also { a -> asleep.forEach { a.put(JSONObject().put("a", it.account).put("u", it.uid).put("t", it.at).put("n", it.name).put("m", it.address).put("s", it.subject)) } })
        .put("woken", JSONObject().also { o -> woken.forEach { (k, v) -> o.put(k, v) } }).toString()

    companion object {
        fun decode(json: String?): SnoozeState = runCatching {
            val o = JSONObject(json ?: return SnoozeState())
            val a = o.getJSONArray("asleep")
            val w = o.getJSONObject("woken")
            SnoozeState(
                (0 until a.length()).map { a.getJSONObject(it).let { x -> Asleep(x.getString("a"), x.getString("u"), x.getLong("t"), x.getString("n"), x.getString("m"), x.getString("s")) } },
                w.keys().asSequence().associateWith { w.getLong(it) },
            )
        }.getOrDefault(SnoozeState())
    }
}

/** [SnoozeState] kept encrypted (it holds who wrote and the subject). */
object MailSnooze {
    private const val KEY = "snooze"
    private val lock = Any()

    private fun prefs(context: Context) = Prefs.open(context.applicationContext, Prefs.MAIL_SECURE)

    fun load(context: Context): SnoozeState = synchronized(lock) { SnoozeState.decode(prefs(context).getString(KEY, null)?.let(SecureStore::decrypt)) }

    private fun update(context: Context, change: (SnoozeState) -> SnoozeState) = synchronized(lock) {
        val next = change(SnoozeState.decode(prefs(context).getString(KEY, null)?.let(SecureStore::decrypt)))
        SecureStore.putSecure(prefs(context), KEY, next.encode())
    }

    fun add(context: Context, message: MailMessage, at: Long) =
        update(context) { it.add(Asleep(message.accountId, message.id, at, message.senderName, message.senderAddress, message.subject)) }

    fun clearWoken(context: Context, account: String, uid: String) = update(context) { it.clearWoken(account, uid) }

    /**
     * Blocking: what is due for [account] wakes: it is marked unread on the server (the list of the server then agrees with what is shown) and
     * handed back as messages. A message that cannot be marked is still shown as woken.
     */
    fun wake(context: Context, account: String, client: MailClient, now: Long = System.currentTimeMillis()): List<MailMessage> {
        var due = emptyList<Asleep>()
        // Nothing due and nothing to forget: no write (this runs at each look at the inbox).
        load(context).let { st -> if (st.woken.isEmpty() && st.asleep.none { it.account == account && it.at <= now }) return emptyList() }
        update(context) { state -> state.prune(now).takeDue(account, now).also { due = it.second }.first }
        due.forEach { runCatching { client.setFlag("INBOX", it.uid.toLong(), javax.mail.Flags.Flag.SEEN, false) } }
        return due.map { MailMessage(it.uid, it.account, it.name, it.address, it.subject, "", it.at, true, bodyText = "") }
    }
}

/** The blocked senders (see [MailBlocks]), kept encrypted. */
object MailBlockList {
    private const val KEY = "blocked"

    private fun prefs(context: Context) = Prefs.open(context.applicationContext, Prefs.MAIL_SECURE)

    fun list(context: Context): Set<String> =
        prefs(context).getString(KEY, null)?.let(SecureStore::decrypt)?.lines()?.filter { it.isNotBlank() }?.toSet().orEmpty()

    private fun write(context: Context, entries: Set<String>) { SecureStore.putSecure(prefs(context), KEY, entries.sorted().joinToString("\n")) }

    /** False when [input] is neither an address nor a domain. */
    fun add(context: Context, input: String): Boolean {
        val entry = MailBlocks.normalize(input) ?: return false
        write(context, list(context) + entry)
        return true
    }

    fun remove(context: Context, entry: String) = write(context, list(context) - entry)
}

/** Addresses kept encrypted under [key], in lower case: [MailImageSenders] and [MailAnswered]. */
class MailAddressSet(private val key: String) {
    private fun prefs(context: Context) = Prefs.open(context.applicationContext, Prefs.MAIL_SECURE)

    fun list(context: Context): Set<String> =
        prefs(context).getString(key, null)?.let(SecureStore::decrypt)?.lines()?.filter { it.isNotBlank() }?.toSet().orEmpty()

    private fun write(context: Context, entries: Set<String>) { SecureStore.putSecure(prefs(context), key, entries.sorted().joinToString("\n")) }

    fun add(context: Context, address: String) {
        val one = address.trim().lowercase().replace('\n', ' ')
        if (one.isNotEmpty()) write(context, (list(context) + one).toList().takeLast(MAX).toSet())
    }

    fun remove(context: Context, address: String) = write(context, list(context) - address)

    fun clear(context: Context) = write(context, emptySet())

    private companion object { const val MAX = 5000 }
}

/** The senders whose pictures from other servers load without a touch. */
val MailImageSenders = MailAddressSet("image_senders")

/** The senders the out-of-office answered already (once each). */
val MailAnswered = MailAddressSet("answered")

/**
 * The last messages opened, kept for reading without a network: the text (and the page, when it is not big) and the small files, in one file
 * encrypted as a whole. At most [MAX_MESSAGES] messages and [MAX_BYTES] bytes: the oldest go first. Off unless the user turns it on.
 */
class MailOffline(private val file: File, private val crypt: NoteCrypt = KeystoreCrypt) {
    companion object {
        const val MAX_MESSAGES = 20
        const val MAX_BYTES = 4_000_000
        const val MAX_FILE = 100_000
        const val MAX_HTML = 300_000

        @Volatile private var shared: MailOffline? = null

        /** One for the whole app: its lock is what keeps two writes from crossing. */
        fun of(context: Context): MailOffline = shared ?: synchronized(this) {
            shared ?: MailOffline(File(context.applicationContext.noBackupFilesDir, "mail_offline.dat")).also { shared = it }
        }

        fun key(account: String, folder: String, uid: String) = "$account/$folder/$uid"
    }

    private val lock = Any()

    private fun read(): JSONObject = runCatching {
        if (!file.exists()) return JSONObject()
        JSONObject(crypt.decrypt(file.readText()) ?: return JSONObject())
    }.getOrDefault(JSONObject())

    private fun write(all: JSONObject) {
        trim(all)
        val sealed = crypt.encrypt(all.toString())
        if (sealed.isEmpty()) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(sealed)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    /** The oldest go until there are at most [MAX_MESSAGES] and the whole is at most [MAX_BYTES]. */
    internal fun trim(all: JSONObject) {
        fun oldest() = all.keys().asSequence().minByOrNull { all.getJSONObject(it).optLong("at") }
        while (all.length() > MAX_MESSAGES) all.remove(oldest() ?: break)
        while (all.length() > 1 && all.toString().length > MAX_BYTES) all.remove(oldest() ?: break)
    }

    fun put(key: String, message: MailMessage, body: MailBody, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val all = read()
        val old = all.optJSONObject(key)
        all.put(
            key,
            JSONObject().put("at", now).put("files", old?.optJSONObject("files") ?: JSONObject())
                .put(
                    "m", JSONObject().put("n", message.senderName).put("a", message.senderAddress).put("s", message.subject).put("t", message.timestamp)
                        .put("f", message.isFlagged).put("mid", message.messageId).put("refs", message.refs),
                )
                .put(
                    "b", JSONObject().put("text", body.text).put("html", body.html?.takeIf { it.length <= MAX_HTML } ?: JSONObject.NULL)
                        .put("to", people(body.to)).put("cc", people(body.cc)).put("reply", body.replyTo ?: JSONObject.NULL).put("mid", body.messageId).put("refs", body.references)
                        .put("att", JSONArray().also { a -> body.attachments.forEach { a.put(JSONObject().put("n", it.name).put("s", it.size).put("m", it.mime).put("i", it.index)) } }),
                ),
        )
        write(all)
    }

    private fun people(list: List<MailAddress>) = JSONArray().also { a -> list.forEach { a.put(JSONObject().put("n", it.name).put("a", it.address)) } }

    private fun peopleOf(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it).let { o -> MailAddress(o.getString("n"), o.getString("a")) } }

    /** The body kept for [key], or null. */
    fun body(key: String): MailBody? = synchronized(lock) {
        val b = read().optJSONObject(key)?.optJSONObject("b") ?: return null
        val att = b.getJSONArray("att")
        MailBody(
            b.getString("text"), if (b.isNull("html")) null else b.getString("html"),
            (0 until att.length()).map { att.getJSONObject(it).let { o -> MailAttachment(o.getString("n"), o.getLong("s"), o.getString("m"), o.getInt("i")) } },
            peopleOf(b.getJSONArray("to")), peopleOf(b.getJSONArray("cc")), if (b.isNull("reply")) null else b.getString("reply"), b.optString("mid"), b.optString("refs"),
        )
    }

    fun has(key: String): Boolean = synchronized(lock) { read().has(key) }

    fun putFile(key: String, index: Int, file: Triple<String, String, ByteArray>) = synchronized(lock) {
        if (file.third.size > MAX_FILE) return@synchronized
        val all = read()
        val entry = all.optJSONObject(key) ?: return@synchronized
        entry.getJSONObject("files").put(index.toString(), JSONObject().put("n", file.first).put("m", file.second).put("d", java.util.Base64.getEncoder().encodeToString(file.third)))
        write(all)
    }

    fun file(key: String, index: Int): Triple<String, String, ByteArray>? = synchronized(lock) {
        val o = read().optJSONObject(key)?.optJSONObject("files")?.optJSONObject(index.toString()) ?: return null
        Triple(o.getString("n"), o.getString("m"), java.util.Base64.getDecoder().decode(o.getString("d")))
    }

    /** Everything kept for the messages of [account] (the account was removed). */
    fun forget(account: String) = synchronized(lock) {
        val all = read()
        all.keys().asSequence().filter { it.startsWith("$account/") }.toList().forEach { all.remove(it) }
        write(all)
    }

    fun clear() = synchronized(lock) { file.delete(); Unit }
}
