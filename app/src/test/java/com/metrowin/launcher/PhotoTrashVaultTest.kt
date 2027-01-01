package com.metrowin.launcher

import com.metrowin.launcher.photos.TrashEntry
import com.metrowin.launcher.photos.TrashPolicy
import com.metrowin.launcher.photos.VaultCrypt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.crypto.spec.SecretKeySpec

/** The 30 days of the trash, the settling of a copy that was cut short, and the sealing of the files of the vault. */
class PhotoTrashVaultTest {
    private val day = 86_400_000L
    private fun entry(id: String, deletedAt: Long, pending: Boolean = false) = TrashEntry(id, "$id.jpg", "image/jpeg", "DCIM/Camera/", "external_primary", 5, deletedAt, 10, false, source = "content://x/$id", pending = pending)

    @Test
    fun anEntryIsGoneForGoodAfterThirtyDays() {
        val e = entry("a", 0)
        assertTrue(TrashPolicy.expired(listOf(e), 30 * day - 1).isEmpty())
        assertEquals(listOf(e), TrashPolicy.expired(listOf(e), 30 * day))
        assertEquals(30, TrashPolicy.daysLeft(e, 0)); assertEquals(1, TrashPolicy.daysLeft(e, 29 * day + 1)); assertEquals(0, TrashPolicy.daysLeft(e, 31 * day))
    }

    @Test
    fun aCopyStillWaitingForTheDeleteIsNeverPurged() {
        assertTrue(TrashPolicy.expired(listOf(entry("a", 0, pending = true)), 100 * day).isEmpty())
    }

    @Test
    fun afterACutShortStartTheCopyOfAPictureThatIsStillThereIsDroppedAndTheOtherKept() {
        val still = entry("still", 1, pending = true)
        val gone = entry("gone", 1, pending = true)
        val real = entry("real", 1)
        val settled = TrashPolicy.settle(listOf(still, gone, real)) { it.id == "still" }
        assertEquals(listOf(still), settled.dropped)
        assertEquals(listOf(gone.copy(pending = false), real), settled.kept)
    }

    @Test
    fun filesNoEntryOwnsAreStrayAndTheIndexIsNot() {
        val stray = TrashPolicy.stray(listOf("a.bin", "b.bin", "c.bin.tmp", "index.json"), listOf(entry("a", 0)), "index.json")
        assertEquals(listOf("b.bin", "c.bin.tmp"), stray)
    }

    @Test
    fun theTrashIsKeptInTextAndComesBackTheSame() {
        val list = listOf(entry("a", 1, pending = true), entry("b", 2).copy(video = true, width = 3, height = 4, durationMs = 9, name = "Quote \"x\".mp4"))
        assertEquals(list, TrashPolicy.decode(TrashPolicy.encode(list)))
        assertTrue(TrashPolicy.decode("broken").isEmpty())
    }

    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private fun seal(data: ByteArray): ByteArray = ByteArrayOutputStream().also { VaultCrypt.encrypt(key, ByteArrayInputStream(data), it) }.toByteArray()
    private fun open(sealed: ByteArray, k: SecretKeySpec = key): ByteArray = VaultCrypt.decrypt(k, ByteArrayInputStream(sealed)).use { it.readBytes() }

    @Test
    fun aFileOfSeveralBlocksComesBackWholeAndIsNotReadableAsSealed() {
        for (size in listOf(0, 1, VaultCrypt.BLOCK - 1, VaultCrypt.BLOCK, VaultCrypt.BLOCK + 1, 3 * VaultCrypt.BLOCK, 3 * VaultCrypt.BLOCK + 7)) {
            val data = ByteArray(size) { (it * 31).toByte() }
            val sealed = seal(data)
            assertArrayEquals("size $size", data, open(sealed))
            assertEquals(size.toLong(), VaultCrypt.encrypt(key, ByteArrayInputStream(data), ByteArrayOutputStream()))
        }
        val data = ByteArray(1000) { 7 }
        val sealed = seal(data)
        assertFalse("the bytes of the picture are not in the file", String(sealed, Charsets.ISO_8859_1).contains(String(data.copyOf(20), Charsets.ISO_8859_1)))
    }

    @Test
    fun theSameFileSealedTwiceGivesTwoDifferentFiles() {
        val data = ByteArray(500) { 1 }
        assertFalse(seal(data).contentEquals(seal(data)))
    }

    @Test
    fun aWrongKeyAChangedByteAndATruncatedFileAreAllRefused() {
        val data = ByteArray(3 * VaultCrypt.BLOCK + 5) { it.toByte() }
        val sealed = seal(data)
        val wrong = SecretKeySpec(ByteArray(32) { 9 }, "AES")
        assertFalse(VaultCrypt.verify(wrong, ByteArrayInputStream(sealed)))
        assertTrue(VaultCrypt.verify(key, ByteArrayInputStream(sealed)))
        val flipped = sealed.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertFalse(VaultCrypt.verify(key, ByteArrayInputStream(flipped)))
        // Cut at a block edge: every block that is left is whole, but the last one is not marked as the last.
        val blockEdge = 16 + 2 * (VaultCrypt.BLOCK + 16)
        assertFalse(VaultCrypt.verify(key, ByteArrayInputStream(sealed.copyOf(blockEdge))))
        assertFalse(VaultCrypt.verify(key, ByteArrayInputStream(sealed.copyOf(sealed.size - 1))))
        assertFalse(VaultCrypt.verify(key, ByteArrayInputStream(ByteArray(3))))
    }

    @Test
    fun twoBlocksSwappedAreNotAccepted() {
        val sealed = seal(ByteArray(4 * VaultCrypt.BLOCK) { it.toByte() })
        val size = VaultCrypt.BLOCK + 16
        val swapped = sealed.copyOf()
        System.arraycopy(sealed, 16 + size, swapped, 16, size)
        System.arraycopy(sealed, 16, swapped, 16 + size, size)
        assertFalse(VaultCrypt.verify(key, ByteArrayInputStream(swapped)))
    }

    @Test
    fun readingAWrongFileFailsWithAnIoExceptionNotWithGarbage() {
        val result = runCatching { open(seal(ByteArray(10)), SecretKeySpec(ByteArray(32) { 3 }, "AES")) }
        assertTrue(result.exceptionOrNull() is IOException)
    }

    @Test
    fun theIndexTextIsSealedAndOnlyTheSameKeyReadsIt() {
        val sealed = VaultCrypt.seal(key, "{\"files\":[\"holiday.jpg\"]}")
        assertFalse("holiday" in sealed)
        assertEquals("{\"files\":[\"holiday.jpg\"]}", VaultCrypt.open(key, sealed))
        assertNull(VaultCrypt.open(SecretKeySpec(ByteArray(32), "AES"), sealed))
        assertNull(VaultCrypt.open(key, "not base64 at all !!"))
    }
}
