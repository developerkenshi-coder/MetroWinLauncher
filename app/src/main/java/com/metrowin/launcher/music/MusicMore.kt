package com.metrowin.launcher.music

import android.net.Uri
import java.text.Normalizer
import java.util.Locale

private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

/** A song of a playlist file as an M3U line holds it: where the file is (relative to the storage) and what the title line said. */
class M3uLine(val path: String, val title: String = "", val artist: String = "")

/**
 * Playlists as M3U8 files, so that they leave the phone with names and relative paths (the ids of MediaStore mean nothing on another phone) and
 * come back by the name of the file. Pure, so it is tested.
 */
object M3u {
    /** The text of the playlist: one line of information and one of path for each song (UTF-8, as M3U8 says). */
    fun export(songs: List<M3uLine>, seconds: List<Int> = emptyList()): String = buildString {
        append("#EXTM3U\n")
        songs.forEachIndexed { i, s ->
            val label = if (s.artist.isBlank()) s.title else "${s.artist} - ${s.title}"
            append("#EXTINF:").append(seconds.getOrNull(i) ?: -1).append(',').append(label.replace('\n', ' ')).append('\n')
            append(s.path.replace('\\', '/').replace('\n', ' ')).append('\n')
        }
    }

    /** The path of a song of the phone for the file: its folder and name when MediaStore says them, else its name or title. */
    fun pathOf(track: Track): String = when {
        track.fileName.isNotBlank() -> track.folder.replace('\\', '/').trimStart('/').let { if (it.isEmpty() || it.endsWith('/')) it else "$it/" } + track.fileName
        else -> track.title
    }

    /** The songs a file lists, in order. The information line ("Artist - Title") is kept with the path under it; a path of a `file:` address is decoded. */
    fun parse(text: String): List<M3uLine> {
        val out = ArrayList<M3uLine>()
        var info = ""
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) -> info = line.substringAfter(',', "").trim()
                line.startsWith("#") -> Unit
                else -> { out += entry(line, info); info = "" }
            }
            if (out.size >= MAX_LINES) break
        }
        return out
    }

    private fun entry(raw: String, info: String): M3uLine {
        val path = (if (raw.startsWith("file:", ignoreCase = true)) Uri.decode(raw.removePrefix("file://").removePrefix("file:")) else raw).replace('\\', '/')
        val artist = info.substringBefore(" - ", "").trim()
        return M3uLine(path, if (artist.isEmpty()) info else info.substringAfter(" - ").trim(), artist)
    }

    private val PLS_KEY = Regex("^(File|Title)(\\d{1,5})\\s*=(.*)$", RegexOption.IGNORE_CASE)

    /** The songs of a PLS file (`[playlist]`, `File1=`, `Title1=`), in the order of their numbers. */
    fun parsePls(text: String): List<M3uLine> {
        val files = java.util.TreeMap<Int, String>()
        val titles = HashMap<Int, String>()
        for (raw in text.removePrefix("\uFEFF").lineSequence().take(MAX_LINES * 3)) {
            val m = PLS_KEY.find(raw.trim()) ?: continue
            val n = m.groupValues[2].toInt()
            val value = m.groupValues[3].trim()
            if (m.groupValues[1].equals("File", true)) { if (value.isNotEmpty()) files[n] = value } else titles[n] = value
        }
        return files.entries.take(MAX_LINES).map { (n, path) -> entry(path, titles[n].orEmpty()) }
    }

    /** The songs of a playlist file of either kind. */
    fun parseAny(text: String): List<M3uLine> = if (text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("[playlist]", ignoreCase = true)) parsePls(text) else parse(text)

    private val TYPES = setOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/mpegurl", "audio/x-scpls", "audio/scpls", "application/pls+xml")

    /** Whether a file another app opens is a playlist (M3U, M3U8 or PLS), from its type or, when that is only "audio" or generic, from its name. */
    fun isPlaylist(mime: String?, name: String?): Boolean =
        (mime ?: "").lowercase(Locale.ROOT) in TYPES || name?.lowercase(Locale.ROOT)?.let { it.endsWith(".m3u") || it.endsWith(".m3u8") || it.endsWith(".pls") } == true

    /** What an import found: the songs of [tracks] that go with the lines (in order, once each) and how many lines found nothing. */
    class Match(val found: List<Track>, val missing: Int)

    /**
     * Finds each line among [tracks]: by the name of the file (no case), the one whose folder ends the way the path does first; else by the title and artist of the
     * information line (no case, no accents).
     */
    fun match(lines: List<M3uLine>, tracks: List<Track>): Match {
        val byFile = tracks.filter { it.fileName.isNotBlank() }.groupBy { it.fileName.lowercase(Locale.ROOT) }
        val byTitle = tracks.filter { it.title.isNotBlank() }.groupBy { fold(it.title) }
        val found = LinkedHashSet<Track>()
        var missing = 0
        for (line in lines) {
            val path = line.path.lowercase(Locale.ROOT).trimStart('/', '.')
            val name = path.substringAfterLast('/')
            val hit = byFile[name]?.let { same -> same.firstOrNull { (it.folder.lowercase(Locale.ROOT).trim('/') + "/" + name).endsWith(path.trim('/')) } ?: same.first() }
                ?: line.title.takeIf { it.isNotBlank() }?.let { t -> byTitle[fold(t)]?.let { same -> same.firstOrNull { line.artist.isBlank() || fold(it.artist) == fold(line.artist) } } }
            if (hit == null) missing++ else found += hit
        }
        return Match(found.toList(), missing)
    }

    /** A name for the playlist of an imported file: the name of the file without its extension. */
    fun nameOf(fileName: String): String = fileName.substringBeforeLast('.').ifBlank { fileName }

    const val MAX_LINES = 20_000
    const val MIME = "audio/x-mpegurl"
}

/** What a playlist entry that is a file of a picked folder is called: the name in its address, without extension. */
fun entryName(key: String): String = Uri.decode(key).substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.')

/** How the numbers on the card of a song are written. */
object CardText {
    fun bitrate(bps: Long): String = if (bps <= 0) "" else "${(bps + 500) / 1000} kbps"

    fun rate(hz: Long): String = if (hz <= 0) "" else if (hz % 1000L == 0L) "${hz / 1000} kHz" else "%.1f kHz".format(Locale.ROOT, hz / 1000.0)

    /** The name of the format from its type ("audio/mpeg" is MP3), or the type after the slash in capitals. */
    fun format(mime: String): String = when (val m = mime.lowercase(Locale.ROOT).substringAfter('/')) {
        "mpeg", "mp3" -> "MP3"
        "mp4", "mp4a-latm", "x-m4a", "m4a" -> "AAC / M4A"
        "flac", "x-flac" -> "FLAC"
        "ogg", "vorbis" -> "OGG"
        "opus" -> "Opus"
        "x-wav", "wav", "wave" -> "WAV"
        "" -> ""
        else -> m.removePrefix("x-").uppercase(Locale.ROOT)
    }
}

/** The name of a band of the equalizer by its centre: "60 Hz", "3.6 kHz". */
fun bandName(hz: Int): String = if (hz >= 1000) "%.1f kHz".format(Locale.ROOT, hz / 1000.0).replace(".0 ", " ") else "$hz Hz"

/** A level in millibels as the decibels a person reads: "+3 dB", "-6 dB", "0 dB". */
fun levelName(millibels: Int): String = (millibels / 100).let { if (it > 0) "+$it dB" else "$it dB" }
