package com.metrowin.launcher.player

import java.util.Locale

/**
 * Audiobooks of the own player (only while the option of the Music hub is on): what is a book, and the speed each book keeps. A book is the album (or
 * folder name) of the item, else the item itself. The user marks or unmarks it from Now Playing; without a choice a `.m4b` file or one of [LONG_MS] or more
 * counts as a book. A book goes on from where it was left whatever its length, with its own speed and bookmarks. Pure, so it is tested.
 */
object Audiobooks {
    const val LONG_MS = 2 * 3_600_000L
    const val MAX = 200

    /** The book an item belongs to. Two folders with the same name are one book (shortcut: no folder path in an item; upgrade with a path field in PlayItem). */
    fun keyOf(item: PlayItem): String =
        if (item.album.isNotBlank()) "a:" + item.album.trim().lowercase(Locale.ROOT).replace('\n', ' ').replace('\t', ' ').take(80) else "u:" + item.uri.replace('\n', ' ').replace('\t', ' ')

    private fun auto(item: PlayItem) = item.uri.substringBefore('?').endsWith(".m4b", ignoreCase = true) || item.durationMs >= LONG_MS

    /** [choices] holds the key of what the user marked, and "!key" of what was switched off although it looked like a book. */
    fun isBook(item: PlayItem, choices: Set<String>): Boolean {
        if (item.video) return false
        val key = keyOf(item)
        return when {
            key in choices -> true
            "!$key" in choices -> false
            else -> auto(item)
        }
    }

    /** The choices after the user touches the mark of [item]: a book stops being one, anything else becomes one. */
    fun toggled(item: PlayItem, choices: Set<String>): Set<String> {
        val key = keyOf(item)
        val rest = choices - key - "!$key"
        val next = when {
            !isBook(item, choices) -> rest + key
            auto(item) -> rest + "!$key"
            else -> rest
        }
        return next.toList().takeLast(MAX).toCollection(LinkedHashSet())
    }

    fun encodeSpeeds(map: Map<String, Float>): String = map.entries.joinToString("\n") { "${it.value}\t${it.key}" }

    /** A damaged text gives the lines that can be read; a speed that is not one of [SPEED_STEPS] is dropped. */
    fun decodeSpeeds(text: String?): LinkedHashMap<String, Float> {
        val map = LinkedHashMap<String, Float>()
        text.orEmpty().lines().forEach { line ->
            val p = line.split('\t', limit = 2)
            val speed = p.getOrNull(0)?.toFloatOrNull()
            if (p.size == 2 && p[1].isNotBlank() && speed != null && speed in SPEED_STEPS) map[p[1]] = speed
        }
        return map
    }

    /** [speed] kept for [key] (the oldest go past [MAX]). */
    fun withSpeed(map: LinkedHashMap<String, Float>, key: String, speed: Float): LinkedHashMap<String, Float> {
        map.remove(key)
        map[key] = speed
        while (map.size > MAX) map.remove(map.keys.first())
        return map
    }
}
