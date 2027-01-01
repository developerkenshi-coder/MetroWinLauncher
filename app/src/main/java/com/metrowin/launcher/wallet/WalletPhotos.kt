package com.metrowin.launcher.wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.metrowin.launcher.notes.KeystoreCrypt
import com.metrowin.launcher.notes.NoteCrypt
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID

/**
 * The front and the back of a card as pictures, for the shop whose reader cannot read the code. Each is a JPEG made small (at most [MAX_SIDE]
 * pixels), sealed with the same key as the cards ([NoteCrypt]) and kept in a file of its own. A backup does not carry them: it is the
 * cards that are worth a backup, and the pictures would make it many times bigger.
 */
class WalletPhotos(private val dir: File, private val crypt: NoteCrypt = KeystoreCrypt) {
    constructor(context: Context) : this(File(context.filesDir, "wallet_photos"))

    /** Seals [jpeg] under a new name; the name, or null when it is too big or cannot be written. */
    fun save(jpeg: ByteArray): String? {
        if (jpeg.isEmpty() || jpeg.size > MAX_BYTES) return null
        val sealed = crypt.encrypt(Base64.getEncoder().encodeToString(jpeg)).takeIf { it.isNotEmpty() } ?: return null
        val name = UUID.randomUUID().toString() + EXT
        dir.mkdirs()
        return runCatching { File(dir, name).writeText(sealed); name }.getOrNull()
    }

    fun load(name: String): ByteArray? = runCatching {
        if (!valid(name)) return null
        crypt.decrypt(File(dir, name).readText())?.let { Base64.getDecoder().decode(it) }
    }.getOrNull()

    fun delete(name: String) {
        if (valid(name)) File(dir, name).delete()
    }

    /** Takes away the files no card holds ([keep]): what a deleted card or a crash left. How many went. */
    fun prune(keep: Set<String>): Int = dir.listFiles()?.count { it.isFile && it.name !in keep && it.delete() } ?: 0

    companion object {
        const val MAX_SIDE = 1280
        const val MAX_BYTES = 1_500_000
        private const val EXT = ".wph"
        private val name = Regex("[0-9a-f-]{36}\\.wph")

        fun valid(candidate: String) = name.matches(candidate)

        /** The picture [bytes] (any format the phone reads) as a JPEG of at most [MAX_SIDE] pixels, or null when it is not a picture. */
        fun shrink(bytes: ByteArray): ByteArray? = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val scale = MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
            val fitted = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
            ByteArrayOutputStream().also { fitted.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        }.getOrNull()
    }
}
