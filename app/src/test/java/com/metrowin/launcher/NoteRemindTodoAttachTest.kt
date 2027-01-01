package com.metrowin.launcher

import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteCodec
import com.metrowin.launcher.notes.NoteFiles
import com.metrowin.launcher.notes.NoteReminder
import com.metrowin.launcher.notes.NoteText
import com.metrowin.launcher.todo.TodoAttach
import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.todo.Todos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The reminder of a note, the words dictated into it, and the files kept with a thing to do. */
class NoteRemindTodoAttachTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `a note has one reminder, the new one replaces the old and others stay`() {
        val a = Reminders.add(emptyList(), "other", 10)
        val b = NoteReminder.replaced(a, "n1", "first", 100)
        val c = NoteReminder.replaced(b, "n1", "second", 200)
        assertEquals(listOf("other", "second"), c.map { it.text })
        assertEquals(200L, Reminders.ofNote(c, "n1")?.at)
        assertNull(Reminders.ofNote(c, "n2"))
    }

    @Test
    fun `the note id survives the encoding and a reminder that rang is not the next one`() {
        val list = Reminders.add(Reminders.add(emptyList(), "a", 1), "b", 2, noteId = "abc")
        assertEquals(list, Reminders.decode(Reminders.encode(list)))
        assertEquals("", Reminders.decode(Reminders.encode(list)).first().noteId)
        val rang = Reminders.markRang(list, list.last().id)
        assertNull(Reminders.ofNote(rang, "abc"))
    }

    @Test
    fun `the words of the notification are the title, else the first line, and none for a locked note`() {
        assertEquals("T", NoteReminder.label(Note("1", title = "T", text = "x"), "Note"))
        assertEquals("first", NoteReminder.label(Note("1", text = "\n first\nsecond"), "Note").trim())
        assertEquals("Note", NoteReminder.label(Note("1"), "Note"))
        assertEquals("Note", NoteReminder.label(Note("1", title = "secret", locked = true), "Note"))
    }

    @Test
    fun `dictated words go at the cursor or over the selection and never past the limit`() {
        assertEquals("hello world" to 11, NoteText.insertSpoken("hello", 5, 5, " world "))
        assertEquals("a b c" to 3, NoteText.insertSpoken("a  c", 1, 2, "b"))
        assertEquals("one two" to 7, NoteText.insertSpoken("one ", 4, 4, "two"))
        assertEquals("hi" to 2, NoteText.insertSpoken("", 0, 0, "hi"))
        assertNull(NoteText.insertSpoken("x", 0, 0, "   "))
        assertNull(NoteText.insertSpoken("x".repeat(NoteCodec.MAX_TEXT), 1, 1, "more"))
    }

    @Test
    fun `the files of a thing to do are kept in the json and a bad name is dropped`() {
        val good = "123e4567-e89b-12d3-a456-426614174000.jpg"
        val item = TodoItem(1, "t", files = listOf(good, "report.pdf"))
        assertEquals(item, Todos.decode(Todos.encode(listOf(item))).single())
        val hostile = """[{"id":1,"text":"t","fl":["../x.jpg","a/b.png","$good","$good",".jpg"]}]"""
        assertEquals(listOf(good), Todos.decode(hostile).single().files)
        assertEquals(TodoAttach.MAX_FILES, TodoAttach.clean(List(30) { "f$it.pdf" }).size)
    }

    @Test
    fun `a name whose file is gone is let go and the sweep keeps what an item holds`() {
        val dir = tmp.newFolder("files")
        val store = NoteFiles(dir)
        val kept = store.add("kept".byteInputStream(), "pdf")!!
        val orphan = store.add("orphan".byteInputStream(), "pdf")!!
        val fresh = store.add("fresh".byteInputStream(), "png")!!
        val old = System.currentTimeMillis() - 10 * 60_000L
        listOf(kept, orphan).forEach { File(dir, it).setLastModified(old) }
        val items = listOf(TodoItem(1, "a", files = listOf(kept, "gone.pdf")), TodoItem(2, "b"))
        assertEquals(listOf(kept), TodoAttach.reconcile(items) { store.file(it)?.isFile == true }[0].files)
        assertEquals(1, TodoAttach.sweep(store, items))
        assertTrue(File(dir, kept).exists())
        assertTrue(!File(dir, orphan).exists())
        // Just written: its item may not be saved yet.
        assertTrue(File(dir, fresh).exists())
        assertEquals(setOf(kept, "gone.pdf"), TodoAttach.held(items))
    }

    @Test
    fun `sizes read as kilobytes or megabytes`() {
        assertEquals("1 KB", TodoAttach.sizeText(0))
        assertEquals("120 KB", TodoAttach.sizeText(120_000))
        assertEquals("3.4 MB", TodoAttach.sizeText(3_400_000))
    }

    @Test
    fun `the new strings exist in the six languages with the same placeholders`() {
        val res = File("src/main/res")
        fun read(file: File): Map<String, String> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        }
        for (name in listOf("strings_note_remind.xml", "strings_todo_files.xml")) {
            val base = read(File(res, "values/$name"))
            for (language in listOf("it", "de", "es", "fr", "pt")) {
                val other = read(File(res, "values-$language/$name"))
                assertEquals("$language $name", base.keys, other.keys)
                base.forEach { (k, v) -> assertEquals("$language $k", v.contains("%s"), other[k]!!.contains("%s")) }
            }
        }
    }
}
