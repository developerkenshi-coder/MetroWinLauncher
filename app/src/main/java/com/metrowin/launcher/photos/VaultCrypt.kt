package com.metrowin.launcher.photos

import com.metrowin.launcher.notes.NoteCrypt
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * What the vault of the hub does to a file, with any AES key (the vault gives its own; the tests give theirs). A video is a gigabyte, so the
 * file is not sealed in one piece (a GCM cipher keeps all of it in memory while it opens it): it is cut in blocks of [BLOCK] bytes, each sealed
 * on its own with a number that cannot be reused (the base number of the file with the place of the block mixed in), and the last one is marked,
 * so that a file cut short, a block moved or one changed is found out when it is read, not read as if it were whole.
 */
object VaultCrypt {
    const val BLOCK = 64 * 1024
    private const val TAG_BYTES = 16
    private const val NONCE_BYTES = 12
    private val MAGIC = byteArrayOf('M'.code.toByte(), 'W'.code.toByte(), 'V'.code.toByte(), 1)
    private val random = SecureRandom()

    private fun cipher(mode: Int, key: SecretKey, base: ByteArray, index: Long, last: Boolean): Cipher {
        val nonce = base.copyOf()
        val counter = ByteBuffer.allocate(8).putLong(index).array()
        for (i in 0 until 8) nonce[NONCE_BYTES - 8 + i] = (nonce[NONCE_BYTES - 8 + i].toInt() xor counter[i].toInt()).toByte()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BYTES * 8, nonce))
            updateAAD(byteArrayOf(if (last) 1 else 0))
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var n = 0
        while (n < buffer.size) {
            val r = input.read(buffer, n, buffer.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    /** Seals [input] into [output]; returns the bytes of the plain file. */
    fun encrypt(key: SecretKey, input: InputStream, output: OutputStream): Long {
        val base = ByteArray(NONCE_BYTES).also(random::nextBytes)
        output.write(MAGIC)
        output.write(base)
        val source = PushbackInputStream(input, 1)
        val buffer = ByteArray(BLOCK)
        var index = 0L
        var total = 0L
        while (true) {
            val n = readFully(source, buffer)
            val peek = if (n == BLOCK) source.read() else -1
            if (peek >= 0) source.unread(peek)
            val last = peek < 0
            output.write(cipher(Cipher.ENCRYPT_MODE, key, base, index, last).doFinal(buffer, 0, n))
            total += n
            index++
            if (last) return total
        }
    }

    /** Opens what [encrypt] made, block by block; reading ends with an [IOException] (a [GeneralSecurityException] inside) if the key is wrong or the file was cut or changed. */
    fun decrypt(key: SecretKey, input: InputStream): InputStream {
        val head = ByteArray(MAGIC.size + NONCE_BYTES)
        if (readFully(input, head) != head.size || !head.copyOf(MAGIC.size).contentEquals(MAGIC)) throw IOException("not a vault file")
        val base = head.copyOfRange(MAGIC.size, head.size)
        val source = PushbackInputStream(input, 1)
        return object : InputStream() {
            private val sealed = ByteArray(BLOCK + TAG_BYTES)
            private var plain = ByteArray(0)
            private var position = 0
            private var index = 0L
            private var done = false

            private fun next(): Boolean {
                if (done) return false
                val n = readFully(source, sealed)
                if (n < TAG_BYTES) throw EOFException("vault file cut short")
                val peek = if (n == sealed.size) source.read() else -1
                if (peek >= 0) source.unread(peek)
                val last = peek < 0
                plain = try {
                    cipher(Cipher.DECRYPT_MODE, key, base, index, last).doFinal(sealed, 0, n)
                } catch (e: GeneralSecurityException) {
                    throw IOException("vault file does not open", e)
                }
                position = 0
                index++
                if (last) done = true
                return true
            }

            override fun read(): Int {
                while (position >= plain.size) if (!next()) return -1
                return plain[position++].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (position >= plain.size) if (!next()) return -1
                val n = minOf(len, plain.size - position)
                System.arraycopy(plain, position, b, off, n)
                position += n
                return n
            }

            override fun close() = input.close()
        }
    }

    /** True when [input] opens whole with [key]: read to the end, nothing kept. */
    fun verify(key: SecretKey, input: InputStream): Boolean = runCatching {
        decrypt(key, input).use { s ->
            val sink = ByteArray(BLOCK)
            while (s.read(sink) >= 0) Unit
        }
        true
    }.getOrDefault(false)

    /** Text under [key] (the index of the vault), as base64 text that [open] reads back. */
    fun seal(key: SecretKey, plain: String): String {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, nonce)) }
        return Base64.getEncoder().encodeToString(nonce + cipher.doFinal(plain.toByteArray()))
    }

    fun open(key: SecretKey, text: String): String? = runCatching {
        val raw = Base64.getDecoder().decode(text.trim())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, raw.copyOf(NONCE_BYTES))) }
        String(cipher.doFinal(raw, NONCE_BYTES, raw.size - NONCE_BYTES))
    }.getOrNull()

    /** [NoteCrypt] that seals with [key], so the files of the notes and the register can keep the index of the vault the same atomic way. */
    class Text(private val key: SecretKey) : NoteCrypt {
        override fun encrypt(plain: String) = seal(key, plain)
        override fun decrypt(text: String) = open(key, text)
    }
}
