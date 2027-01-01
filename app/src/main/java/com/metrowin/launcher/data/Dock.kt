package com.metrowin.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** One place of the dock: an app, two apps opened side by side, or a folder of apps. */
sealed interface DockEntry {
    val ids: List<String>

    data class App(val id: String) : DockEntry {
        override val ids get() = listOf(id)
    }

    data class Pair(val first: String, val second: String) : DockEntry {
        override val ids get() = listOf(first, second)
    }

    data class Group(override val ids: List<String>) : DockEntry
}

enum class DockSide { Bottom, Left, Right }

/** The dock of a tablet. Pure functions on the list, so they are tested. */
object DockRules {
    const val MAX = 12
    const val RECENT = 3

    /** One entry per line: kind, then the ids, tab separated. */
    fun encode(entries: List<DockEntry>): String = entries.joinToString("\n") { entry ->
        val kind = when (entry) {
            is DockEntry.App -> "a"
            is DockEntry.Pair -> "p"
            is DockEntry.Group -> "f"
        }
        (listOf(kind) + entry.ids).joinToString("\t")
    }

    fun decode(text: String?): List<DockEntry> = text.orEmpty().split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        val ids = parts.drop(1).filter { it.isNotEmpty() }
        when {
            parts[0] == "a" && ids.size == 1 -> DockEntry.App(ids[0])
            parts[0] == "p" && ids.size == 2 -> DockEntry.Pair(ids[0], ids[1])
            parts[0] == "f" && ids.size >= 2 -> DockEntry.Group(ids)
            else -> null
        }
    }.take(MAX)

    fun add(entries: List<DockEntry>, id: String): List<DockEntry> =
        if (entries.size >= MAX || entries.any { it == DockEntry.App(id) }) entries else entries + DockEntry.App(id)

    fun remove(entries: List<DockEntry>, index: Int): List<DockEntry> = entries.filterIndexed { i, _ -> i != index }

    fun move(entries: List<DockEntry>, index: Int, delta: Int): List<DockEntry> {
        val to = index + delta
        if (index !in entries.indices || to !in entries.indices) return entries
        return entries.toMutableList().also { it.add(to, it.removeAt(index)) }
    }

    /** The app at [from] and the one at [to] become a pair, at the place of [to]. Only two single apps can. */
    fun pair(entries: List<DockEntry>, from: Int, to: Int): List<DockEntry> {
        val a = entries.getOrNull(from) as? DockEntry.App ?: return entries
        val b = entries.getOrNull(to) as? DockEntry.App ?: return entries
        if (from == to) return entries
        return entries.mapIndexedNotNull { i, e -> if (i == from) null else if (i == to) DockEntry.Pair(b.id, a.id) else e }
    }

    /** The app at [from] goes into the folder at [to], or makes one with the app there. */
    fun group(entries: List<DockEntry>, from: Int, to: Int): List<DockEntry> {
        val a = entries.getOrNull(from) as? DockEntry.App ?: return entries
        val b = entries.getOrNull(to)
        if (from == to || b == null || b is DockEntry.Pair) return entries
        val made = DockEntry.Group((b.ids + a.id).distinct())
        return entries.mapIndexedNotNull { i, e -> if (i == from) null else if (i == to) made else e }
    }

    /** The last apps used that the dock does not hold already. */
    fun recent(recents: List<String>, entries: List<DockEntry>, known: (String) -> Boolean): List<String> {
        val held = entries.flatMapTo(HashSet()) { it.ids }
        return recents.asSequence().filter { it !in held && known(it) }.take(RECENT).toList()
    }
}

/** The dock as the user has it. Keys of its own ([LauncherSettings] is at the dex limit). */
object Dock {
    const val ON = "tablet_dock"
    const val ENTRIES = "tablet_dock_entries"
    const val SIDE_PORTRAIT = "tablet_dock_side_portrait"
    const val SIDE_LANDSCAPE = "tablet_dock_side_landscape"
    const val RECENTS = "tablet_dock_recents"
    const val FLOATING = "tablet_dock_floating"

    var on by mutableStateOf(false)
        private set
    var entries by mutableStateOf(emptyList<DockEntry>())
        private set
    var portrait by mutableStateOf(DockSide.Bottom)
        private set
    var landscape by mutableStateOf(DockSide.Bottom)
        private set
    var recents by mutableStateOf(true)
        private set
    /** Also over the other apps, drawn by the accessibility service. */
    var floating by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val prefs = Prefs.main(context)
        on = prefs.getBoolean(ON, false)
        entries = DockRules.decode(prefs.getString(ENTRIES, null))
        portrait = side(prefs.getString(SIDE_PORTRAIT, null))
        landscape = side(prefs.getString(SIDE_LANDSCAPE, null))
        recents = prefs.getBoolean(RECENTS, true)
        floating = prefs.getBoolean(FLOATING, false)
    }

    private fun side(name: String?) = DockSide.entries.firstOrNull { it.name == name } ?: DockSide.Bottom

    fun set(context: Context, value: List<DockEntry>) {
        entries = value
        Prefs.main(context).edit { putString(ENTRIES, DockRules.encode(value)) }
    }

    fun setOn(context: Context, value: Boolean) {
        on = value
        Prefs.main(context).edit { putBoolean(ON, value) }
    }

    fun setSide(context: Context, forLandscape: Boolean, value: DockSide) {
        if (forLandscape) landscape = value else portrait = value
        Prefs.main(context).edit { putString(if (forLandscape) SIDE_LANDSCAPE else SIDE_PORTRAIT, value.name) }
    }

    fun setRecents(context: Context, value: Boolean) {
        recents = value
        Prefs.main(context).edit { putBoolean(RECENTS, value) }
    }

    fun setFloating(context: Context, value: Boolean) {
        floating = value
        Prefs.main(context).edit { putBoolean(FLOATING, value) }
    }
}
