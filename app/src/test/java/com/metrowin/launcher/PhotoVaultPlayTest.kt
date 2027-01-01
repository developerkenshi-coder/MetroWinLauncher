package com.metrowin.launcher

import com.metrowin.launcher.photos.VaultCrypt
import com.metrowin.launcher.photos.Work
import com.metrowin.launcher.photos.WorkKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.spec.SecretKeySpec

/** A sealed video is read at any place, as a player does when it seeks; and what the bar of progress counts. */
class PhotoVaultPlayTest {
    private val key = SecretKeySpec(ByteArray(32) { (it * 3).toByte() }, "AES")
    private val block = VaultCrypt.BLOCK

    private fun sealedFile(data: ByteArray, edit: (ByteArray) -> ByteArray = { it }): File {
        val out = ByteArrayOutputStream().also { VaultCrypt.encrypt(key, ByteArrayInputStream(data), it) }.toByteArray()
        return File.createTempFile("vault", ".enc").also { it.deleteOnExit(); it.writeBytes(edit(out)) }
    }

    private fun read(sealed: VaultCrypt.Sealed, offset: Long, length: Int): ByteArray {
        val buffer = ByteArray(length)
        val n = sealed.read(offset, buffer, 0, length)
        return buffer.copyOf(maxOf(n, 0))
    }

    @Test
    fun anyPlaceOfASealedFileReadsLikeThePlainFile() {
        for (size in listOf(0, 1, block - 1, block, block + 1, 3 * block + 7)) {
            val data = ByteArray(size) { (it * 7 + it / 251).toByte() }
            VaultCrypt.Sealed(key, RandomAccessFile(sealedFile(data), "r")).use { sealed ->
                assertEquals("size $size", size.toLong(), sealed.size)
                for (offset in listOf(0, 1, block - 3, block, block + 5, 2 * block - 1, size - 2).filter { it in 0 until size }) {
                    val want = data.copyOfRange(offset, minOf(size, offset + 200_000))
                    assertArrayEquals("size $size at $offset", want, read(sealed, offset.toLong(), 200_000))
                }
                assertEquals("the end", -1, sealed.read(size.toLong(), ByteArray(4), 0, 4))
            }
        }
    }

    @Test
    fun aSeekBackAndForthKeepsReadingTheRightBytes() {
        val data = ByteArray(6 * block) { (it % 253).toByte() }
        VaultCrypt.Sealed(key, RandomAccessFile(sealedFile(data), "r")).use { sealed ->
            for (offset in listOf(5L * block, 10L, 3L * block + 9, 0L, 5L * block + 100, 2L * block)) assertArrayEquals(data.copyOfRange(offset.toInt(), offset.toInt() + 1000), read(sealed, offset, 1000))
        }
    }

    @Test
    fun aChangedBlockAFileCutAtABlockEdgeAndAWrongKeyAreRefusedWhenReadNotAsVideo() {
        val data = ByteArray(3 * block + 5) { it.toByte() }
        val flipped = sealedFile(data) { it.copyOf().also { b -> b[16 + block + 100] = (b[16 + block + 100] + 1).toByte() } }
        VaultCrypt.Sealed(key, RandomAccessFile(flipped, "r")).use { sealed ->
            assertArrayEquals("the first block is fine", data.copyOf(1000), read(sealed, 0, 1000))
            assertTrue(runCatching { read(sealed, block.toLong() + 10, 10) }.exceptionOrNull() is IOException)
        }
        val cut = sealedFile(data) { it.copyOf(16 + 2 * (block + 16)) }
        VaultCrypt.Sealed(key, RandomAccessFile(cut, "r")).use { sealed ->
            assertTrue("the last block that is left is not marked as the last", runCatching { read(sealed, block.toLong() + 10, 10) }.exceptionOrNull() is IOException)
        }
        val wrong = SecretKeySpec(ByteArray(32) { 1 }, "AES")
        VaultCrypt.Sealed(wrong, RandomAccessFile(sealedFile(data), "r")).use { sealed ->
            assertTrue(runCatching { read(sealed, 0, 10) }.exceptionOrNull() is IOException)
        }
        assertTrue(runCatching { VaultCrypt.Sealed(key, RandomAccessFile(sealedFile(ByteArray(0)) { it.copyOf(10) }, "r")) }.exceptionOrNull() is IOException)
    }

    @Test
    fun theBarFillsByBytesWhenTheyAreKnownAndByItemsWhenNot() {
        assertEquals(0.25f, Work(WorkKind.Vault, 0, 4, 250, 1000).fraction, 0.0001f)
        assertEquals(0.5f, Work(WorkKind.Forever, 2, 4, 0, 0).fraction, 0.0001f)
        assertEquals(1f, Work(WorkKind.Trash, 3, 3, 5000, 1000).fraction, 0.0001f)
        assertEquals(0f, Work(WorkKind.Copy, 0, 0, 0, 0).fraction, 0.0001f)
    }
}
