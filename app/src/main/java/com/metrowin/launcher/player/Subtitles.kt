package com.metrowin.launcher.player

class Cue(val startMs: Long, val endMs: Long, val text: String)

/**
 * Subtitle files: SubRip (.srt), WebVTT (.vtt) and Advanced SubStation (.ass, .ssa) are read, as plain lines of text with the markup taken off
 * (of an ASS file only the text stays: its styles, colours and positions are not drawn). Pure, so it is tested.
 */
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
        if (text.contains("[Events]", ignoreCase = true)) return parseAss(text)
        val cues = ArrayList<Cue>()
        val blocks = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n{2,}"))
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

    private val assTime = Regex("""(\d+):(\d{1,2}):(\d{1,2})[.:](\d{1,3})""")
    // Drawing commands ({\p1}) are shapes, not words.
    private val assDrawing = Regex("""\{[^}]*\\p[1-9][^}]*\}""")

    private fun assMillis(text: String): Long? = assTime.find(text.trim())?.destructured?.let { (h, m, s, f) ->
        (h.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(2, '0').let { if (it.length == 2) it.toLong() * 10 else it.toLong() }
    }

    /** The `Dialogue:` lines of an ASS/SSA file, read by the order that its `Format:` line gives; the text has no tags and `\N` is a new line. */
    private fun parseAss(text: String): List<Cue> {
        var startAt = 1
        var endAt = 2
        var textAt = 9
        var inEvents = false
        val cues = ArrayList<Cue>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[")) { inEvents = line.equals("[Events]", ignoreCase = true); continue }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                val names = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                names.indexOf("start").takeIf { it >= 0 }?.let { startAt = it }
                names.indexOf("end").takeIf { it >= 0 }?.let { endAt = it }
                names.indexOf("text").takeIf { it >= 0 }?.let { textAt = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val parts = line.substringAfter(':').split(',', limit = textAt + 1)
                if (parts.size <= textAt) continue
                val start = assMillis(parts[startAt]) ?: continue
                val end = assMillis(parts[endAt]) ?: continue
                if (assDrawing.containsMatchIn(parts[textAt])) continue
                val body = tags.replace(parts[textAt], "").replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ").lines().joinToString("\n") { it.trim() }.trim()
                if (body.isNotEmpty() && end >= start) cues += Cue(start, end, body)
            }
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
            (lower.endsWith(".srt") || lower.endsWith(".vtt") || lower.endsWith(".ass") || lower.endsWith(".ssa")) && lower.substringBeforeLast('.').let { it == base || it.startsWith("$base.") }
        }.sortedBy { it.length }
    }
}
