package com.metrowin.launcher.notes

/** What is done with whole notes: copy, join, link, import, and the small rules of the options. Pure, so it is tested with notes and numbers. */
object NoteOps {
    /** Days a note can stay in the bin (the choices of the option), and the index of the one used when nothing was chosen. */
    val BIN_CHOICES = listOf(7, 30, 90)
    const val BIN_DEFAULT = 1

    /** The days for choice [index] of the option (a bad index gives the usual 30). */
    fun binDays(index: Int): Int = BIN_CHOICES.getOrElse(index) { NoteStore.BIN_DAYS }

    /** The minutes in the background after which a note that was opened asks for the lock again; 0 is never. */
    val RELOCK_CHOICES = listOf(0, 1, 5, 15)

    fun relockMinutes(index: Int): Int = RELOCK_CHOICES.getOrElse(index) { 0 }

    /** True when the app went to the background at [stoppedAt] and [minutes] have passed at [now]. */
    fun relockNeeded(stoppedAt: Long, now: Long, minutes: Int): Boolean = minutes > 0 && stoppedAt > 0 && now - stoppedAt >= minutes * 60_000L

    /** The sizes of the text of a note (sp): small, medium (the usual), large. */
    val TEXT_SIZES = listOf(16, 19, 23)

    fun textSize(index: Int): Int = TEXT_SIZES.getOrElse(index) { 19 }

    /** A copy of [note] under [id]: [copies] says the name of the copy of each of its files (a file that was not copied is left out), it is not pinned and not in the bin. */
    fun duplicate(note: Note, id: String, now: Long, suffix: String, copies: Map<String, String>): Note = note.copy(
        id = id, title = if (note.title.isBlank()) "" else (note.title.take(NoteCodec.MAX_TITLE - suffix.length) + suffix),
        pinned = false, deleted = 0L, created = now, updated = now, files = note.files.mapNotNull { copies[it] }, backdrop = copies[note.backdrop].orEmpty(),
    )

    /**
     * [notes] (at least two, in the order they are to be read) as the first of them: the texts in sequence (the title of each of the others as a
     * subtitle), the files and the labels added up. Null when it cannot be done without losing something: a locked note, the sketch of a note
     * that is not the first, more than [NoteCodec.MAX_FILES] files, or a text over [NoteCodec.MAX_TEXT].
     */
    fun merge(notes: List<Note>, now: Long): Note? {
        if (notes.size < 2 || notes.any { it.locked } || notes.drop(1).any { it.strokes.isNotEmpty() }) return null
        val text = notes.mapIndexed { i, n -> (if (i > 0 && n.title.isNotBlank()) "## ${n.title}\n" else "") + n.text }.filter { it.isNotBlank() }.joinToString("\n\n")
        val files = notes.flatMap { it.files }.distinct()
        if (text.length > NoteCodec.MAX_TEXT || files.size > NoteCodec.MAX_FILES) return null
        val first = notes[0]
        val tags = NoteCodec.cleanTags(notes.flatMap { it.tags }.joinToString(","))
        return first.copy(text = text, files = files, tags = tags, pinned = notes.any { it.pinned }, updated = now)
    }

    /** The note a `[[title]]` is about: among the notes that are not in the bin, the one with that title (case aside) changed last. */
    fun resolve(notes: List<Note>, title: String): Note? =
        notes.filter { it.deleted == 0L && it.title.isNotBlank() && it.title.trim().equals(title.trim(), ignoreCase = true) }.maxByOrNull { it.updated }

    /** The notes whose text has a `[[link]]` to [target] (the ones that are locked or in the bin are not read). */
    fun backlinks(notes: List<Note>, target: Note): List<Note> {
        if (target.title.isBlank()) return emptyList()
        return notes.filter { it.id != target.id && it.deleted == 0L && !it.locked && NoteText.links(it.text).any { link -> resolve(notes, link)?.id == target.id } }
    }

    /** The labels in use in [notes], sorted. */
    fun tagsOf(notes: List<Note>): List<String> = notes.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    /** A note from the text of a file called [name]: the title is the name without its extension. Null when there is nothing in it. */
    fun fromText(name: String, text: String, id: String, now: Long): Note? {
        if (text.isBlank()) return null
        return Note(id, title = name.substringBeforeLast('.').trim().take(NoteCodec.MAX_TITLE), text = text.replace("\r\n", "\n").take(NoteCodec.MAX_TEXT), created = now, updated = now)
    }

    enum class Shortcut { Bold, Undo, Redo, Find, Save }

    /** What a key pressed with Ctrl means in the editor (a hardware keyboard): B bold, Z undo (Shift: redo), Y redo, F find, S save. */
    fun shortcut(ctrl: Boolean, shift: Boolean, letter: Char): Shortcut? {
        if (!ctrl) return null
        return when (letter.lowercaseChar()) {
            'b' -> Shortcut.Bold
            'z' -> if (shift) Shortcut.Redo else Shortcut.Undo
            'y' -> Shortcut.Redo
            'f' -> Shortcut.Find
            's' -> Shortcut.Save
            else -> null
        }
    }
}
