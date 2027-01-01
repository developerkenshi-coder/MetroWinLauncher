package com.metrowin.launcher.files

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FilesLockTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun theGuardedFolderAndWhatIsInsideAreGuardedAndOnlyTheContentsAreHidden() {
        val locked = tmp.newFolder("secret")
        val inside = File(locked, "a/b.txt")
        val outside = tmp.newFolder("other")
        val path = locked.absolutePath
        assertTrue(FilesLock.guards(path, locked))
        assertTrue(FilesLock.guards(path, inside))
        assertFalse(FilesLock.guards(path, outside))
        assertFalse(FilesLock.guards(path, tmp.root))
        assertFalse(FilesLock.hidden(path, locked))
        assertTrue(FilesLock.hidden(path, inside))
        assertFalse(FilesLock.hidden(path, File(tmp.root, "secret2")))
    }

    @Test
    fun withNoGuardedFolderNothingIsGuarded() {
        assertFalse(FilesLock.guards(null, tmp.root))
        assertFalse(FilesLock.hidden(null, tmp.root))
    }
}
