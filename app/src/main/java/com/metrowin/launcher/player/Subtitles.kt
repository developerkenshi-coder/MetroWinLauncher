package com.metrowin.launcher.player

class Cue(val startMs: Long, val endMs: Long, val text: String)

/** Subtitle files: SubRip (.srt) and WebVTT (.vtt) are read, as plain lines of text with the markup taken off. Pure, so it is tested. */
object Subtitles {
    private val time = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")
    private val arrow = Regex("""\s*-->\s*""")
    // The closing brace is escaped: the regex of Android (ICU) refuses a bare one, which the JVM accepts.
    private val tags = Regex("""<[^>]*>|\{\\[^}]*\}""")

    private fun millis(m: MatchResult): Long {
        val (h, min, s, f) = m.destructured
        return (h.ifEmpty { "0" }.toLong() * 3600 + min.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong()
    }

    /** The cues of a file in time order; a block that cannot be read is left out (a damaged file gives what can be read). */
    fun parse(text: String): List<Cue> {
        val cues = ArrayList<Cue>()
        val blocks = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n{2,}"))
        for (block in blocks) {
            val lines = block.lines().filter { it.isNotBlank() }
            val at = lines.indexOfFirst { arrow.containsMatchIn(it) }
            if (at < 0) continue
            val (from, to) = lines[at].split(arrow, limit = 2)
            val start = time.find(from)?.let(::millis) ?: continue
            val end = time.find(to)?.let(::millis) ?: continue
            val body = lines.drop(at + 1).joinToString("\n") { tags.replace(it, "").trim() }.trim()
            if (body.isNotEmpty() && end >= start) cues += Cue(start, end, body)
        }
        return cues.sortedBy { it.startMs }
    }

    /** The cue shown at [position], or null. */
    fun at(cues: List<Cue>, position: Long): Cue? {
        var low = 0
        var high = cues.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val cue = cues[mid]
            when {
                position < cue.startMs -> high = mid - 1
                position > cue.endMs -> low = mid + 1
                else -> return cue
            }
        }
        // Cues may overlap: one just before the place found can still be on.
        return cues.subList(0, low.coerceAtMost(cues.size)).takeLast(3).lastOrNull { position in it.startMs..it.endMs }
    }

    /** Among the names of the files next to a video, the subtitle files that go with it (same name, a language after it is fine), the exact name first. */
    fun matching(video: String, siblings: List<String>): List<String> {
        val base = video.substringBeforeLast('.').lowercase()
        return siblings.filter { name ->
            val lower = name.lowercase()
            (lower.endsWith(".srt") || lower.endsWith(".vtt")) && lower.substringBeforeLast('.').let { it == base || it.startsWith("$base.") }
        }.sortedBy { it.length }
    }
}
