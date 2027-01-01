package com.metrowin.launcher.music

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.data.HttpReply
import com.metrowin.launcher.data.HttpRequest
import com.metrowin.launcher.player.Lrc
import com.metrowin.launcher.player.LrcLine
import com.metrowin.launcher.player.PlayerEngine
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** The words of a song: timed lines when some place has them, else the plain text. */
class Words(val lines: List<LrcLine> = emptyList(), val plain: String = "") {
    val isEmpty get() = lines.isEmpty() && plain.isBlank()
}

/** The text of the `USLT` frame of an ID3v2 tag, or of the `LYRICS=` comment of a FLAC or Ogg file, from the start of the file. Pure, so it is tested. */
fun tagLyrics(bytes: ByteArray): String {
    if (bytes.size > 10 && bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return id3Lyrics(bytes)
    val text = String(bytes, Charsets.ISO_8859_1)
    val at = text.indexOf("LYRICS=", ignoreCase = true)
    if (at < 4) return ""
    // A Vorbis comment has its length in the four bytes before it.
    val length = (0..3).sumOf { (bytes[at - 4 + it].toInt() and 0xFF) shl (8 * it) }
    if (length <= 7 || at + length > bytes.size) return ""
    return String(bytes, at + 7, length - 7, Charsets.UTF_8).trim()
}

private fun id3Lyrics(b: ByteArray): String {
    val version = b[3].toInt()
    fun size(at: Int, safe: Boolean) = (0..3).fold(0) { n, i -> (n shl if (safe) 7 else 8) or (b[at + i].toInt() and if (safe) 0x7F else 0xFF) }
    val end = minOf(b.size, 10 + size(6, true))
    var at = 10
    while (version >= 3 && at + 10 <= end) {
        val id = String(b, at, 4, Charsets.ISO_8859_1)
        val length = size(at + 4, version == 4)
        if (length <= 0 || at + 10 + length > end) break
        if (id == "USLT" && length > 4) {
            val encoding = b[at + 10].toInt()
            val charset = when (encoding) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
            // Encoding, three letters of the language, a description ended by zero (two for UTF-16), then the words.
            var p = at + 14
            val last = at + 10 + length
            val wide = encoding == 1 || encoding == 2
            while (p < last && !(b[p].toInt() == 0 && (!wide || (p + 1 < last && b[p + 1].toInt() == 0)))) p += if (wide) 2 else 1
            p += if (wide) 2 else 1
            return if (p < last) String(b, p, last - p, charset).trim('\u0000', ' ', '\n', '\r') else ""
        }
        at += 10 + length
    }
    return ""
}

object NpWords {
    private const val HOST = "lrclib.net"
    private const val TAG_BYTES = 1024 * 1024

    fun songKey(title: String, artist: String) = "${artist.trim().lowercase()}|${title.trim().lowercase()}".hashCode().toUInt().toString(16)

    private fun folder(context: Context) = File(context.filesDir, "lyrics").apply { mkdirs() }

    private fun kept(context: Context, key: String) = File(folder(context), "$key.lrc")

    /** The file the user picked for this song is kept for the next times. */
    fun keep(context: Context, key: String, from: Uri): Boolean = runCatching {
        val bytes = context.contentResolver.openInputStream(from)?.use { it.readNBytesCompat(Lrc.MAX_BYTES) } ?: return false
        kept(context, key).writeBytes(bytes)
        true
    }.getOrDefault(false)

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val buffer = ByteArray(max)
        var n = 0
        while (n < max) { val r = read(buffer, n, max - n); if (r <= 0) break; n += r }
        return buffer.copyOf(n)
    }

    private fun of(text: String): Words = Lrc.parse(text).let { if (it.isEmpty()) Words(plain = text.trim()) else Words(it) }

    /**
     * Blocking. In order: the file kept for the song, the one next to it (the player of the launcher already read it), a `.lrc`
     * on the phone named like the song, the tags of the file, and — only with [online] — LRCLIB.
     */
    fun find(context: Context, title: String, artist: String, own: Boolean, online: Boolean): Words {
        if (title.isBlank()) return Words()
        val key = songKey(title, artist)
        kept(context, key).takeIf { it.isFile }?.let { return of(it.readText()) }
        val state = PlayerEngine.state
        if (own && state.lyrics.isNotEmpty()) return Words(state.lyrics)
        named(context, title)?.let { return of(it) }
        if (own) state.item?.let { item ->
            val tags = runCatching { context.contentResolver.openInputStream(Uri.parse(item.uri))?.use { tagLyrics(it.readNBytesCompat(TAG_BYTES)) } }.getOrNull().orEmpty()
            if (tags.isNotBlank()) return of(tags)
        }
        if (!online || artist.isBlank()) return Words()
        val found = fetch(title, artist) ?: return Words()
        runCatching { kept(context, key).writeText(found) }
        return of(found)
    }

    /** A `.lrc` file with the name of the song; only a phone that lets the launcher read all files shows it. */
    private fun named(context: Context, title: String): String? = runCatching {
        val files = MediaStore.Files.getContentUri("external")
        context.contentResolver.query(files, arrayOf(MediaStore.Files.FileColumns._ID), "${MediaStore.Files.FileColumns.DISPLAY_NAME} = ?", arrayOf("$title.lrc"), null)?.use { c ->
            if (!c.moveToFirst()) return null
            context.contentResolver.openInputStream(android.content.ContentUris.withAppendedId(files, c.getLong(0)))?.use { String(it.readNBytesCompat(Lrc.MAX_BYTES), Charsets.UTF_8) }
        }
    }.getOrNull()

    private fun fetch(title: String, artist: String): String? {
        val address = "https://$HOST/api/get?artist_name=${URLEncoder.encode(artist, "UTF-8")}&track_name=${URLEncoder.encode(title, "UTF-8")}"
        val reply = Http.fetch(HttpRequest(address, { it.host.equals(HOST, ignoreCase = true) })) as? HttpReply.Body ?: return null
        return runCatching {
            val o = JSONObject(reply.text)
            listOf("syncedLyrics", "plainLyrics").firstNotNullOfOrNull { k -> o.optString(k).takeIf { !o.isNull(k) && it.isNotBlank() } }
        }.getOrNull()
    }
}
