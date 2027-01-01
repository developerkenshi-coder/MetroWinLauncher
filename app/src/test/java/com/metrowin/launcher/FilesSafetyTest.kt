package com.metrowin.launcher

import com.metrowin.launcher.files.Conflict
import com.metrowin.launcher.files.FileOps
import com.metrowin.launcher.files.FileTools
import com.metrowin.launcher.files.FileTrash
import com.metrowin.launcher.files.FileViews
import com.metrowin.launcher.files.FilesLock
import com.metrowin.launcher.files.Progress
import com.metrowin.launcher.files.TextFiles
import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What the file manager must never do: lose a file, or show what is guarded. */
class FilesSafetyTest {
    @get:Rule val temp = TemporaryFolder()

    private fun file(path: String, text: String = "x") = File(temp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun dir(path: String) = File(temp.root, path).apply { mkdirs() }

    @After fun unlock() { FilesLock.folder = null; FilesLock.open = false }

    @Test fun `replacing never turns a folder into a file`() {
        val source = file("a/n", "new")
        val kept = file("b/n/inside", "old")
        FileOps.copy(listOf(source), dir("b"), Conflict.Replace, Progress())
        assertEquals("old", kept.readText())
        FileOps.move(listOf(source), dir("b"), Conflict.Replace, Progress())
        assertEquals("old", kept.readText())
    }

    @Test fun `a replacing move merges folders and keeps what is only there`() {
        val source = file("a/d/same", "new").parentFile!!
        file("a/d/sub/one")
        val only = file("b/d/only", "stays")
        file("b/d/same", "old")
        val progress = Progress()
        FileOps.move(listOf(source), dir("b"), Conflict.Replace, progress)
        assertEquals("stays", only.readText())
        assertEquals("new", File(temp.root, "b/d/same").readText())
        assertTrue(File(temp.root, "b/d/sub/one").isFile)
        assertFalse(source.exists())
        assertTrue(progress.results.isEmpty())
    }

    @Test fun `nested files are asked about and their answer is kept`() {
        val source = file("a/d/sub/f", "new").parentFile!!.parentFile!!
        val old = file("b/d/sub/f", "old")
        val asked = FileOps.conflicts(listOf(source), dir("b"))
        assertEquals(listOf(source, File(source, "sub/f")), asked)
        FileOps.copy(listOf(source), dir("b"), Conflict.Replace, Progress(), mapOf(asked[1].path to Conflict.Skip))
        assertEquals("old", old.readText())
    }

    @Test fun `what was there before is not offered to undo`() {
        val source = file("a/d/f").parentFile!!
        dir("b/d")
        val progress = Progress()
        FileOps.copy(listOf(source), dir("b"), Conflict.Replace, progress)
        assertTrue(progress.results.isEmpty())
    }

    @Test fun `a missing piece gives no file`() {
        val first = file("f.001")
        file("f.003")
        assertNull(FileTools.join(first, Progress()))
        assertFalse(File(temp.root, "f").exists())
    }

    @Test fun `names that differ by capitals only are one name`() {
        val plan = FileViews.renamePlan(listOf(file("a"), file("b")), "{name}x")
        assertTrue(plan.all { it.ok })
        val clash = FileViews.renamePlan(listOf(file("1/n"), file("2/N")), "{name}")
        assertFalse(clash.any { it.ok })
    }

    @Test fun `walks stay out of the guarded folder until the lock is proved`() {
        file("open/a"); val secret = file("secret/b").parentFile!!
        fun names() = ArrayList<String>().also { out -> FileViews.walk(temp.root, false) { out += it.name } }.sorted()
        FilesLock.folder = secret.path
        assertEquals(listOf("a"), names())
        FilesLock.open = true
        assertEquals(listOf("a", "b"), names())
    }

    @Test fun `the guard follows its folder`() {
        assertEquals("/y/s", FilesLock.moved("/x/s", File("/x"), File("/y")))
        assertNull(FilesLock.moved("/x/s", File("/x/sa"), File("/y")))
    }

    @Test fun `a damaged trash index loses nothing`() {
        val bin = dir("bin")
        assertTrue(FileTrash(bin).put(file("gone", "keep")))
        File(bin, "index.json").writeText("[{")
        val found = FileTrash(bin).list().single()
        assertEquals("keep", FileTrash(bin).restore(found, dir("back"))!!.readText())
        assertTrue(File(bin, "index.json.bad").isFile)
    }

    @Test fun `mixed line ends are written back as they were`() {
        val bytes = "a\r\nb\nc\r\n".toByteArray()
        val doc = TextFiles.decode(bytes)
        assertArrayEquals(bytes, TextFiles.encode(doc.text, doc.charset, doc.crlf, doc.bom))
    }
}
