package com.metrowin.launcher.notes

import android.content.Context
import com.metrowin.launcher.data.Reminder
import com.metrowin.launcher.data.ReminderStore
import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.notifications.Alerts

/** The reminder of a note: one of the launcher (the same list, alarms and buttons as the things to do), whose notification opens the note. A note has at most one. */
object NoteReminder {
    private val lock = Any()

    /** The words of the notification: the title, else the first line; a locked note shows none of its text. */
    fun label(note: Note, fallback: String): String =
        if (note.locked) fallback else note.title.ifBlank { note.text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }.ifBlank { fallback }

    /** [list] with the reminder of [noteId] put at [at], the old one of that note gone. */
    fun replaced(list: List<Reminder>, noteId: String, text: String, at: Long): List<Reminder> =
        Reminders.add(list.filter { it.noteId != noteId }, text, at, noteId)

    /** When the note rings next (epoch milliseconds), or 0 for none. */
    fun at(context: Context, noteId: String): Long = Reminders.ofNote(ReminderStore(context).load(), noteId)?.at ?: 0L

    /** Rings for [note] at [at], which must be to come; false when it cannot. */
    fun set(context: Context, note: Note, at: Long, fallback: String, now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        if (at <= now) return false
        val store = ReminderStore(context)
        val before = store.load()
        val next = replaced(before, note.id, label(note, fallback), at)
        val added = next.firstOrNull { it.noteId == note.id } ?: return false
        before.filter { it.noteId == note.id }.forEach { Alerts.cancelReminder(context, it.id) }
        store.save(next)
        Alerts.scheduleReminder(context, added)
        true
    }

    /** The reminder of the note is taken away (a note deleted, or the reminder undone). */
    fun clear(context: Context, noteId: String) = synchronized(lock) {
        val store = ReminderStore(context)
        val before = store.load()
        val gone = before.filter { it.noteId == noteId }
        if (gone.isEmpty()) return@synchronized
        gone.forEach { Alerts.cancelReminder(context, it.id) }
        store.save(before - gone.toSet())
    }
}
