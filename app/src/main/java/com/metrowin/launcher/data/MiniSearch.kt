package com.metrowin.launcher.data

import androidx.compose.runtime.Immutable
import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.todo.Todos

/** A note the search found: [snippet] is the first line of its text that is not the title. */
@Immutable
data class NoteMatch(val id: String, val title: String, val snippet: String)

/** A thing to do the search found, with the list it is in. */
@Immutable
data class TodoMatch(val id: Long, val text: String, val list: String)

/** What a row of the search opens inside a mini app of the launcher: a link in the form `metrowin://note/<id>` or `metrowin://todo/<id>`. */
object MiniLink {
    private const val SCHEME = "metrowin://"
    const val NOTE = "note"
    const val TODO = "todo"

    /** An app of the F-Droid catalog (its package), a list of the user (its name) and a search in the catalog (its words). */
    const val FDROID = "fdroid"
    const val FDROID_LIST = "fdroidlist"
    const val FDROID_SEARCH = "fdroidsearch"

    /** The map opened on a text: an address to look for, coordinates or a link of a map. */
    const val MAPS = "maps"

    /** The start of a link to the conversation with a number (see [sms]). */
    const val SMS = "${SCHEME}sms/"

    fun sms(address: String) = SMS + android.net.Uri.encode(address)

    fun note(id: String) = "$SCHEME$NOTE/$id"
    fun todo(id: Long) = "$SCHEME$TODO/$id"
    fun fdroid(packageName: String) = "$SCHEME$FDROID/$packageName"
    fun fdroidList(name: String) = "$SCHEME$FDROID_LIST/" + android.net.Uri.encode(name)
    fun fdroidSearch(words: String) = "$SCHEME$FDROID_SEARCH/" + android.net.Uri.encode(words)
    fun maps(text: String) = "$SCHEME$MAPS/" + android.net.Uri.encode(text)

    /**
     * The shortcuts out of the hubs, kept on Start as a [ShortcutKind.HubLink] tile: a list of the to do (its name), a card of the wallet (its id), a mail account (its id),
     * a scene of the system settings (its name), the data limit and the recent apps (these two have no id).
     */
    const val TODO_LIST = "todolist"
    const val WALLET = "wallet"
    const val MAIL = "mail"
    const val SCENE = "scene"
    const val DATA_LIMIT = "datalimit"
    const val RECENTS = "recents"
    /** Apps opened together (tablets): components, one per line. */
    const val APPS = "apps"

    fun apps(components: List<String>) = "$SCHEME$APPS/" + android.net.Uri.encode(components.joinToString("\n"))

    fun todoList(name: String) = "$SCHEME$TODO_LIST/" + android.net.Uri.encode(name)
    fun wallet(cardId: String) = "$SCHEME$WALLET/" + android.net.Uri.encode(cardId)
    fun mail(accountId: String) = "$SCHEME$MAIL/" + android.net.Uri.encode(accountId)
    fun scene(name: String) = "$SCHEME$SCENE/" + android.net.Uri.encode(name)
    fun dataLimit() = "$SCHEME$DATA_LIMIT/"
    fun recents() = "$SCHEME$RECENTS/"

    private val KINDS = setOf(NOTE, TODO, FDROID, FDROID_LIST, FDROID_SEARCH, MAPS, TODO_LIST, WALLET, MAIL, SCENE, DATA_LIMIT, RECENTS, APPS)
    private val ENCODED = setOf(FDROID_LIST, FDROID_SEARCH, MAPS, TODO_LIST, WALLET, MAIL, SCENE, APPS)
    private val NO_ID = setOf(DATA_LIMIT, RECENTS)

    /** The links a [ShortcutKind.HubLink] tile may hold: the ones above and the conversation with a number. */
    private val HUB = setOf(TODO_LIST, WALLET, MAIL, SCENE, DATA_LIMIT, RECENTS, APPS)

    fun isHub(uri: String): Boolean = uri.startsWith(SMS) || parse(uri)?.first in HUB

    /** The kind (`note` or `todo`) and the id of [uri], or null when it is not a link to a mini app. */
    fun parse(uri: String): Pair<String, String>? {
        if (!uri.startsWith(SCHEME)) return null
        val kind = uri.removePrefix(SCHEME).substringBefore('/')
        val id = uri.removePrefix(SCHEME).substringAfter('/', "")
        if (kind !in KINDS || (id.isEmpty() && kind !in NO_ID)) return null
        return kind to (if (kind in ENCODED) android.net.Uri.decode(id) else id)
    }
}

/** Looking inside the notes and the things to do of the launcher. Pure, so it is tested. */
object MiniSearch {
    /** Notes with every word of [query]: not the ones in the bin, and not the locked ones, which ask for the lock of the phone to be seen at all. */
    fun notes(all: List<Note>, query: String, limit: Int = LIMIT): List<NoteMatch> =
        NoteStore.search(all.filter { it.deleted == 0L && !it.locked }, query).take(limit).map(::note)

    /** Things still to do that have [query] in the text, the note, a step or the list. */
    fun todos(all: List<TodoItem>, query: String, limit: Int = LIMIT): List<TodoMatch> =
        Todos.search(all.filter { !it.done }, query).take(limit).map { TodoMatch(it.id, it.text, it.list) }

    /** The note changed last, if that was within [withinMillis] of [now]: not blank, not in the bin, not locked. */
    fun recentNote(all: List<Note>, now: Long, withinMillis: Long = RECENT_MILLIS): NoteMatch? =
        all.filter { it.deleted == 0L && !it.locked && !it.isBlank && now - it.updated in 0..withinMillis }
            .maxByOrNull { it.updated }?.let { note(it) }

    private fun note(note: Note): NoteMatch {
        val lines = note.text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        val title = note.title.ifBlank { lines.firstOrNull().orEmpty() }
        return NoteMatch(note.id, title, lines.firstOrNull { it != title }.orEmpty().take(SNIPPET))
    }

    private const val RECENT_MILLIS = 3 * 86_400_000L
    private const val LIMIT = 4
    private const val SNIPPET = 80
}
