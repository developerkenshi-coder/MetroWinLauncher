package com.metrowin.launcher.news

import android.content.Context
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteCodec
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.todo.TodoReminders
import com.metrowin.launcher.todo.TodoStore
import com.metrowin.launcher.todo.Todos
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** A headline sent to the Notes or to the To do of the launcher (the two apps are in the same app: no permission, nothing leaves the phone). */
object NewsSend {
    private const val EXCERPT = 280

    /** The text of a note for [item]: who published it, the link, and the start of the article when the feed carried it. */
    fun noteText(item: NewsItem): String {
        val excerpt = ReadableText.decodeStored(item.body).firstNotNullOfOrNull { (it as? ReadBlock.Para)?.text }.orEmpty().take(EXCERPT)
        return listOf(item.source, NewsLinks.clean(item.link), excerpt).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    /** Blocking, off the main thread. False when the note could not be written. */
    fun toNote(context: Context, item: NewsItem, now: Long = System.currentTimeMillis()): Boolean {
        val store = NoteStore(context)
        val note = Note(UUID.randomUUID().toString(), item.title.trim().take(NoteCodec.MAX_TITLE), noteText(item).take(NoteCodec.MAX_TEXT), created = now, updated = now)
        if (note.isBlank) return false
        return store.save(store.load() + note)
    }

    /** The start of tomorrow in [zone]: the day a thing to read later is set for. */
    fun tomorrow(today: LocalDate, zone: ZoneId): Long = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Blocking, off the main thread. A thing to do "[prefix] title" for tomorrow (a day with no hour, so it only rings if the user chose an hour for such days), the link in its note. */
    fun readLater(context: Context, item: NewsItem, prefix: String, now: Long = System.currentTimeMillis()): Boolean {
        val store = TodoStore(context)
        val cur = store.load()
        val added = Todos.add(cur, "$prefix ${item.title}".take(Todos.MAX_TEXT), tomorrow(LocalDate.now(), ZoneId.systemDefault()), now = now, id = store.reserve(cur))
        if (added.size == cur.size) return false
        val todo = TodoReminders.sync(context, added.last().copy(allDay = true, note = NewsLinks.clean(item.link).take(Todos.MAX_NOTE)), null)
        store.save(cur + todo)
        return true
    }
}
