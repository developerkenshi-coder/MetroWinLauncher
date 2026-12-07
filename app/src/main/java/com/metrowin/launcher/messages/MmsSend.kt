package com.metrowin.launcher.messages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.telephony.SmsManager
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** A file ready to go in a multimedia message: its name, its media type and its bytes (a picture already made small enough). */
class MmsAttachment(val name: String, val type: String, val data: ByteArray)

/**
 * What a multimedia message may carry, from what Android tells and what the networks are known to take. Pure, so it is tried without a phone.
 * Android gives no list of the media types an operator accepts: every file is sent as what it is, and the network may still refuse one (the
 * answer then says the message was not sent, see [MmsReceiver]); only the size is checked here, against the limit of the SIM.
 */
internal object MmsLimits {
    /** What networks take when the phone does not say: 300 KB. */
    const val DEFAULT_MAX = 300 * 1024

    /** The headers and the framing of the message, and the room the text takes, are not for the file. */
    private const val OVERHEAD = 4 * 1024

    /** The room for the file in a message of at most [max] bytes carrying [textBytes] of text (zero or less: nothing fits). */
    fun budget(max: Int, textBytes: Int): Int = max - textBytes - OVERHEAD

    enum class Verdict { Send, Shrink, TooBig, Empty }

    /** The pictures that every network takes as they are; any other picture type (HEIC, WebP) is made a JPEG first. */
    private val PLAIN_IMAGES = setOf("image/jpeg", "image/png", "image/gif")

    fun verdict(type: String, size: Long, budget: Int): Verdict = when {
        size <= 0 -> Verdict.Empty
        type.startsWith("image/") && (size > budget || type !in PLAIN_IMAGES) -> if (budget > 0) Verdict.Shrink else Verdict.TooBig
        size > budget -> Verdict.TooBig
        else -> Verdict.Send
    }

    /** The largest message the SIM's network takes (the phone's own value when it has one). */
    fun max(sub: Int): Int = runCatching {
        val manager = if (sub >= 0) SmsManager.getSmsManagerForSubscriptionId(sub) else SmsManager.getDefault()
        manager.carrierConfigValues.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, DEFAULT_MAX)
    }.getOrDefault(DEFAULT_MAX).takeIf { it > 0 } ?: DEFAULT_MAX
}

/** Reads a file the user picked and makes it fit a message (see [MmsLimits]). Blocking: call it off the main thread. */
internal object MmsPrepare {
    sealed interface Result {
        class Ready(val attachment: MmsAttachment) : Result
        data object TooBig : Result
        data object Unreadable : Result
    }

    /** A picture bigger than this is not read: it cannot be small enough anyway, and the phone would run out of memory trying. */
    private const val IMAGE_READ_MAX = 48 * 1024 * 1024

    // The longest side a picture is tried at, and the JPEG qualities, from the best to the smallest; the first that fits is sent.
    private val SIDES = intArrayOf(2048, 1600, 1280, 1024, 800, 640, 480)
    private val QUALITIES = intArrayOf(85, 70, 55, 40)

    fun read(context: Context, uri: Uri, budget: Int): Result = runCatching {
        val resolver = context.contentResolver
        val type = resolver.getType(uri)?.lowercase().orEmpty().ifEmpty { "application/octet-stream" }
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment.orEmpty().ifEmpty { "file" }
        val isImage = type.startsWith("image/")
        val bytes = resolver.openInputStream(uri)?.use { it.readUpTo(if (isImage) IMAGE_READ_MAX else budget + 1) } ?: return Result.Unreadable
        when (MmsLimits.verdict(type, bytes.size.toLong(), budget)) {
            MmsLimits.Verdict.Empty -> Result.Unreadable
            MmsLimits.Verdict.TooBig -> Result.TooBig
            MmsLimits.Verdict.Send -> Result.Ready(MmsAttachment(name, type, bytes))
            MmsLimits.Verdict.Shrink -> shrink(bytes, budget)?.let { Result.Ready(MmsAttachment(name.substringBeforeLast('.') + ".jpg", "image/jpeg", it)) } ?: Result.TooBig
        }
    }.getOrDefault(Result.Unreadable)

    /** The bytes of the stream, or what fits in [limit] plus one when it is longer (the caller sees it is too big without the rest being read). */
    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() <= limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit + 1 - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** A JPEG of the picture in [source] that is at most [budget] bytes, or null when even the smallest try is bigger. */
    private fun shrink(source: ByteArray, budget: Int): ByteArray? {
        for (side in SIDES) {
            val bitmap = decode(source, side) ?: continue
            try {
                for (quality in QUALITIES) {
                    val out = ByteArrayOutputStream()
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() <= budget) return out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
        return null
    }

    /** The picture upright and no bigger than [side] on its longer side. */
    private fun decode(source: ByteArray, side: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(source))) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > side) decoder.setTargetSize(info.size.width * side / longest, info.size.height * side / longest)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(source, 0, source.size, it) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
            val raw = BitmapFactory.decodeByteArray(source, 0, source.size, BitmapFactory.Options().apply { inSampleSize = sample })
            val turn = when (ExifInterface(source.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (raw == null || turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
        }
    }.getOrNull()
}
