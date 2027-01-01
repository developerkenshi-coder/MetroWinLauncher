package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoReader
import com.metrowin.launcher.photos.PhotoTrash
import com.metrowin.launcher.photos.PhotoVault
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

/** The files of the trash and the vault: a copy is made before anything is deleted, a copy that fails leaves nothing, a vault whose key is gone is left alone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoStoresTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val day = 86_400_000L
    private fun photo(id: Long, bytes: Long) = Photo(id, "Camera", 5, false, "external_primary", 10, 10, bytes, "image/jpeg", 0, false, 0, 1, "DCIM/Camera/", "p$id.jpg")
    private fun serve(photo: Photo, data: ByteArray) = shadowOf(context.contentResolver).registerInputStream(PhotoReader.uriOf(photo), ByteArrayInputStream(data))
    private val dir get() = File(context.filesDir, "photo_trash")

    @Test
    fun aPictureIsCopiedWholeIntoTheTrashAndWaitsForTheDeleteOfTheOriginal() {
        val data = ByteArray(5000) { it.toByte() }
        val p = photo(1, data.size.toLong()).also { serve(it, data) }
        val trash = PhotoTrash(context)
        val entry = trash.put(p, now = 1_000)
        assertNotNull(entry)
        assertTrue(entry!!.pending)
        assertArrayEquals(data, trash.file(entry).readBytes())
        assertEquals(listOf(entry), trash.list())
        assertEquals("DCIM/Camera/", entry.path)
        assertEquals("p1.jpg", entry.name)
    }

    @Test
    fun aPictureThatCannotBeReadOrIsShortLeavesNothingAndIsNotMarked() {
        val trash = PhotoTrash(context)
        assertNull("nothing to read", trash.put(photo(2, 10)))
        val short = photo(3, 100).also { serve(it, ByteArray(40)) }
        assertNull("the copy is shorter than the file", trash.put(short))
        assertTrue(trash.list().isEmpty())
        assertTrue("no half copy is left", dir.list().orEmpty().none { it.endsWith(".bin") || it.endsWith(".tmp") })
    }

    @Test
    fun aRefusedDeleteTakesTheCopyBackAndAConfirmedOneKeepsIt() {
        val trash = PhotoTrash(context)
        val a = photo(4, 3).also { serve(it, byteArrayOf(1, 2, 3)) }
        val b = photo(5, 3).also { serve(it, byteArrayOf(4, 5, 6)) }
        val ea = trash.put(a, 0)!!
        val eb = trash.put(b, 0)!!
        trash.cancel(listOf(ea))
        trash.commit(listOf(eb))
        assertFalse(trash.file(ea).exists())
        assertEquals(listOf(eb.copy(pending = false)), trash.list())
        assertTrue(trash.file(eb).exists())
    }

    @Test
    fun afterThirtyDaysThePictureIsDeletedForGoodAndNotBefore() {
        val trash = PhotoTrash(context)
        val p = photo(6, 2).also { serve(it, byteArrayOf(9, 9)) }
        val entry = trash.put(p, 0)!!
        trash.commit(listOf(entry))
        assertEquals(0, trash.purge(29 * day))
        assertTrue(trash.file(entry).exists())
        assertEquals(1, trash.purge(30 * day))
        assertFalse(trash.file(entry).exists())
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun theStartDropsACopyWhoseFileIsMissingAndKeepsTheOthers() {
        val trash = PhotoTrash(context)
        val p = photo(7, 2).also { serve(it, byteArrayOf(1, 1)) }
        val entry = trash.put(p, 0)!!
        trash.commit(listOf(entry))
        trash.file(entry).delete()
        trash.settle(now = 10 * day)
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun aVaultWhoseKeyIsGoneIsNeverStartedAnewOverItsFiles() {
        val vaultDir = File(context.filesDir, "photo_vault").apply { mkdirs() }
        val sealed = File(vaultDir, "abc.enc").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val state = PhotoVault(context).open()
        assertTrue(state === PhotoVault.State.Lost)
        assertTrue("the sealed file is still there, untouched", sealed.exists() && sealed.readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertFalse("no new key was made", File(vaultDir, "key.dat").exists())
    }

    @Test
    fun aKeyThatCannotBeWrittenLeavesNoVaultBehind() {
        // The Keystore does not exist under Robolectric: the vault says so and writes nothing.
        val state = PhotoVault(context).open()
        assertTrue(state === PhotoVault.State.Unavailable)
        assertFalse(File(context.filesDir, "photo_vault/key.dat").exists())
    }
}
