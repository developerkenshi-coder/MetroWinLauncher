package com.metrowin.launcher

import com.metrowin.launcher.datasense.Entry
import com.metrowin.launcher.datasense.FileKind
import com.metrowin.launcher.datasense.PictureMath
import com.metrowin.launcher.datasense.StorageEngine
import com.metrowin.launcher.datasense.StorageWatch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, bytes: ByteArray): File = File(tmp.root, path).apply { parentFile?.mkdirs(); writeBytes(bytes) }
    private fun block(size: Int, fill: Int) = ByteArray(size) { fill.toByte() }

    @Test fun walkCountsFoldersEmptiesAndKinds() {
        file("Download/a.pdf", block(10, 1))
        file("DCIM/x/b.jpg", block(30, 2))
        tmp.newFolder("empty")
        val scan = StorageEngine.walk(tmp.root, 5L)!!
        assertEquals(40L, scan.total)
        assertEquals(30L, scan.folders["${scan.root}/DCIM"])
        assertEquals(listOf("${scan.root}/empty"), scan.emptyFolders)
        assertEquals(10L, StorageEngine.bytesByKind(scan.files)[FileKind.Document])
        assertEquals("${scan.root}/DCIM", StorageEngine.subfolders(scan, scan.root).first().first)
        // DCIM is all its child x: only the child is named as heavy.
        assertTrue(StorageEngine.heaviest(scan).none { it.first == "${scan.root}/DCIM" })
    }

    @Test fun walkStopsWhenAsked() {
        file("a", block(1, 1))
        assertNull(StorageEngine.walk(tmp.root, 0L, active = { false }))
    }

    @Test fun duplicatesAreByContentAndCheckedWholeBeforeDeleting() {
        val same = block(300_000, 3)
        file("a.bin", same)
        file("other-name.bin", same)
        // The same size, start and end, but not the same middle.
        file("trick.bin", same.copyOf().also { it[150_000] = 9 })
        val scan = StorageEngine.walk(tmp.root, 0L)!!
        val groups = StorageEngine.duplicates(scan.files)
        assertEquals(1, groups.size)
        assertEquals(3, groups[0].size)
        val trick = "${scan.root}/trick.bin"
        val copy = "${scan.root}/a.bin"
        assertEquals(setOf(copy), StorageEngine.sameContent(groups, setOf(copy, trick)))
        // All marked: nothing stays to compare with, so nothing passes.
        assertTrue(StorageEngine.sameContent(groups, groups[0].mapTo(HashSet()) { it.path }).isEmpty())
    }

    @Test fun extraCopiesKeepOne() {
        val group = listOf(Entry("/a", 1, 10), Entry("/b", 1, 30), Entry("/c", 1, 20))
        assertEquals(listOf("/a", "/c"), StorageEngine.extraCopies(group, keepNewest = true).map { it.path })
        assertEquals(listOf("/b", "/c"), StorageEngine.extraCopies(group, keepNewest = false).map { it.path })
    }

    @Test fun forecastPlanAndExclusions() {
        assertEquals(8, StorageEngine.daysToFull(listOf(0L to 100L, 2L to 90L, 4L to 80L)).let { it?.div(2) })
        assertNull(StorageEngine.daysToFull(listOf(0L to 80L, 2L to 90L, 4L to 100L)))
        assertEquals(listOf(5L, 3L), StorageEngine.plan(listOf(listOf(1L, 5L), listOf(3L, 2L)), 7L) { it }.let { picked -> picked.sortedDescending().take(2) })
        assertTrue(StorageEngine.excluded("/a/b/c", setOf("/a/b")))
        assertTrue(!StorageEngine.excluded("/a/bc", setOf("/a/b")))
    }

    @Test fun leftoversAreFoldersOfAppsThatAreGone() {
        file("Android/media/com.gone.app/x", block(5, 1))
        file("Android/media/com.here.app/x", block(5, 1))
        val scan = StorageEngine.walk(tmp.root, 0L)!!
        assertEquals(listOf("${scan.root}/Android/media/com.gone.app"), StorageEngine.leftovers(scan, setOf("com.here.app")).map { it.first })
    }

    @Test fun pictureMathAndNoticeEdge() {
        assertEquals(0.0, PictureMath.sharpness(IntArray(25) { 100 }, 5, 5), 0.0)
        assertTrue(PictureMath.sharpness(IntArray(25) { (it % 2) * 255 }, 5, 5) > PictureMath.BLURRY)
        assertEquals(listOf(listOf("a", "b")), PictureMath.bursts(listOf(Triple(0L, 0L, "a"), Triple(1_000L, 1L, "b"), Triple(999_000L, 1L, "c"))))
        assertEquals(true to true, StorageWatch.edge(bad = true, told = false))
        assertEquals(false to true, StorageWatch.edge(bad = true, told = true))
        assertNotNull(StorageEngine.csv(listOf(Entry("/a\"b", 1, 1))).takeIf { "\"/a\"\"b\"" in it })
    }
}
