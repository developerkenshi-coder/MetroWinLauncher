package com.metrowin.launcher

import com.metrowin.launcher.notes.Note
import com.metrowin.launcher.notes.NoteCodec
import com.metrowin.launcher.notes.NoteOps
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.notes.NoteText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesHubTest {
    @Test
    fun `find gives every start, case aside, without overlap`() {
        assertEquals(listOf(0, 3, 6), NoteText.find("Ab ab AB", "ab"))
        assertEquals(listOf(0, 2), NoteText.find("aaaa", "aa"))
        assertTrue(NoteText.find("abc", "").isEmpty())
        assertTrue(NoteText.find("abc", "x").isEmpty())
    }

    @Test
    fun `the numbers of a note leave the markers out`() {
        val s = NoteText.stats("# Title here\n**one** two\n☐ three\n")
        assertEquals(5, s.words)
        assertEquals("Title here".length + "one two".length + "three".length + 0, s.chars)
        assertEquals(1, s.minutes)
        assertEquals(0, NoteText.stats("").minutes)
        assertEquals(3, NoteText.stats("w ".repeat(450)).minutes)
    }

    @Test
    fun `boxes are counted and the ticked ones go to the bottom of their run`() {
        val text = "list\n☑ a\n☐ b\n☑ c\n☐ d\nend\n☑ x\n☐ y"
        assertEquals(3 to 6, NoteText.boxes(text))
        assertEquals("list\n☐ b\n☐ d\n☑ a\n☑ c\nend\n☐ y\n☑ x", NoteText.checkedLast(text))
        assertEquals("plain", NoteText.checkedLast("plain"))
        assertEquals(0 to 0, NoteText.boxes("no boxes"))
    }

    @Test
    fun `a link is a title between double brackets, once each`() {
        assertEquals(listOf("Plan", "Trip"), NoteText.links("see [[Plan]] and [[ plan ]] then [[Trip]] [[]] [[a\nb]]"))
        assertEquals("milk", NoteText.boxBody("☐ **milk**", 0))
        assertNull(NoteText.boxBody("- milk", 0))
        assertNull(NoteText.boxBody("☐ ", 0))
    }

    @Test
    fun `labels are cleaned and kept in the JSON, the backdrop only when it is a valid name`() {
        assertEquals(listOf("a", "B"), NoteCodec.cleanTags(" a, A ,B,, "))
        assertEquals(NoteCodec.MAX_TAGS, NoteCodec.cleanTags((1..20).joinToString(",")).size)
        val note = Note("n", "t", tags = listOf("x", "y"), files = listOf("p.jpg"), backdrop = "p.jpg")
        val back = NoteCodec.decode(NoteCodec.encode(listOf(note))).single()
        assertEquals(note, back)
        assertEquals("", NoteCodec.decode("""{"notes":[{"id":"a","backdrop":"../x"}]}""").single().backdrop)
        assertTrue(NoteCodec.decode("""{"notes":[{"id":"a"}]}""").single().tags.isEmpty())
    }

    @Test
    fun `search finds a note by its label`() {
        val notes = listOf(Note("1", "one", tags = listOf("garden")), Note("2", "two"))
        assertEquals(listOf("1"), NoteStore.search(notes, "gard").map { it.id })
    }

    @Test
    fun `the bin days are chosen and zero days empties it`() {
        val now = 100L * 86_400_000L
        val notes = listOf(Note("a", deleted = now - 10 * 86_400_000L), Note("b", deleted = now - 40 * 86_400_000L), Note("c", deleted = now - 100 * 86_400_000L / 100), Note("d"))
        assertEquals(listOf("b"), NoteStore.expired(notes, now).map { it.id })
        assertEquals(listOf("a", "b"), NoteStore.expired(notes, now, NoteOps.binDays(0)).map { it.id })
        assertEquals(listOf("a", "b", "c"), NoteStore.expired(notes, now, 0).map { it.id })
        assertEquals(30, NoteOps.binDays(99))
        assertEquals(90, NoteOps.binDays(2))
    }

    @Test
    fun `a copy has its own files and is not pinned`() {
        val n = Note("a", "Plan", "x", pinned = true, files = listOf("1.jpg", "2.m4a"), backdrop = "1.jpg", deleted = 5)
        val c = NoteOps.duplicate(n, "b", 9L, " (copy)", mapOf("1.jpg" to "3.jpg"))
        assertEquals("Plan (copy)", c.title)
        assertEquals(listOf("3.jpg"), c.files)
        assertEquals("3.jpg", c.backdrop)
        assertEquals(0L, c.deleted)
        assertTrue(!c.pinned)
        assertEquals("", NoteOps.duplicate(Note("a"), "b", 1L, " (copy)", emptyMap()).title)
        assertEquals(NoteCodec.MAX_TITLE, NoteOps.duplicate(Note("a", "x".repeat(NoteCodec.MAX_TITLE)), "b", 1L, " (copy)", emptyMap()).title.length)
    }

    @Test
    fun `notes are merged in sequence and refused when something would be lost`() {
        val a = Note("a", "One", "first", files = listOf("1.jpg"), tags = listOf("x"))
        val b = Note("b", "Two", "second", files = listOf("1.jpg", "2.jpg"), tags = listOf("X", "y"), pinned = true)
        val m = NoteOps.merge(listOf(a, b), 7L)!!
        assertEquals("a", m.id)
        assertEquals("first\n\n## Two\nsecond", m.text)
        assertEquals(listOf("1.jpg", "2.jpg"), m.files)
        assertEquals(listOf("x", "y"), m.tags)
        assertTrue(m.pinned)
        assertNull(NoteOps.merge(listOf(a), 1L))
        assertNull(NoteOps.merge(listOf(a, b.copy(locked = true)), 1L))
        assertNull(NoteOps.merge(listOf(a, b.copy(strokes = listOf(com.metrowin.launcher.notes.Stroke(com.metrowin.launcher.notes.Tool.Pen, 0, 1f, emptyList())))), 1L))
        assertNull(NoteOps.merge(listOf(a, b.copy(text = "x".repeat(NoteCodec.MAX_TEXT))), 1L))
        val many = (1..NoteCodec.MAX_FILES).map { "$it.jpg" }
        assertNull(NoteOps.merge(listOf(a.copy(files = many), b.copy(files = listOf("z.jpg"))), 1L))
    }

    @Test
    fun `a link goes to the note changed last with that title and the backlinks follow`() {
        val old = Note("1", "Plan", updated = 1)
        val new = Note("2", "plan", updated = 5)
        val from = Note("3", "Diary", "see [[PLAN]]", updated = 2)
        val locked = Note("4", "Secret", "[[plan]]", locked = true)
        val binned = Note("5", "Old", "[[plan]]", deleted = 9)
        val all = listOf(old, new, from, locked, binned)
        assertEquals("2", NoteOps.resolve(all, " PLAN ")?.id)
        assertNull(NoteOps.resolve(all, "none"))
        assertEquals(listOf("3"), NoteOps.backlinks(all, new).map { it.id })
        assertTrue(NoteOps.backlinks(all, old).isEmpty())
        assertTrue(NoteOps.backlinks(all, Note("9")).isEmpty())
        assertEquals(listOf("x", "y"), NoteOps.tagsOf(listOf(Note("1", tags = listOf("y", "x")), Note("2", tags = listOf("X")))))
    }

    @Test
    fun `a text file becomes a note named after the file`() {
        val n = NoteOps.fromText("Shopping.md", "a\r\nb", "id", 4L)!!
        assertEquals("Shopping", n.title)
        assertEquals("a\nb", n.text)
        assertNull(NoteOps.fromText("empty.txt", "  \n", "id", 4L))
        assertNotNull(NoteOps.fromText("noext", "x", "id", 4L))
    }

    @Test
    fun `keyboard shortcuts need Ctrl`() {
        assertNull(NoteOps.shortcut(false, false, 'b'))
        assertEquals(NoteOps.Shortcut.Bold, NoteOps.shortcut(true, false, 'B'))
        assertEquals(NoteOps.Shortcut.Undo, NoteOps.shortcut(true, false, 'z'))
        assertEquals(NoteOps.Shortcut.Redo, NoteOps.shortcut(true, true, 'z'))
        assertEquals(NoteOps.Shortcut.Redo, NoteOps.shortcut(true, false, 'y'))
        assertEquals(NoteOps.Shortcut.Find, NoteOps.shortcut(true, false, 'f'))
        assertEquals(NoteOps.Shortcut.Save, NoteOps.shortcut(true, false, 's'))
        assertNull(NoteOps.shortcut(true, false, 'q'))
    }

    @Test
    fun `a locked note asks again only after the time chosen`() {
        val t = 1_000_000L
        assertTrue(!NoteOps.relockNeeded(t, t + 10 * 60_000L, NoteOps.relockMinutes(0)))
        assertTrue(!NoteOps.relockNeeded(t, t + 4 * 60_000L, NoteOps.relockMinutes(2)))
        assertTrue(NoteOps.relockNeeded(t, t + 5 * 60_000L, NoteOps.relockMinutes(2)))
        assertTrue(!NoteOps.relockNeeded(0L, t, 5))
        assertEquals(19, NoteOps.textSize(1))
        assertEquals(19, NoteOps.textSize(9))
    }
}
