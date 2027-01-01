package com.metrowin.launcher

import com.metrowin.launcher.datasense.StorageEngine
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageHiddenTest {
    @Test
    fun hiddenFilesAndFoldersAreNeverRead() {
        val root = Files.createTempDirectory("scan").toFile()
        listOf("DCIM/a.jpg", "DCIM/.thumb.jpg", ".private/secret.txt", "DCIM/.private/x/deep.mp4").forEach {
            File(root, it).apply { parentFile!!.mkdirs(); writeText("data") }
        }
        val scan = StorageEngine.walk(root, 0L)!!
        assertEquals(listOf("a.jpg"), scan.files.map { it.name })
        assertEquals(setOf(root.absolutePath, "${root.absolutePath}/DCIM"), scan.folders.keys)
        assertEquals(4L, scan.total)
        root.deleteRecursively()
    }
}
