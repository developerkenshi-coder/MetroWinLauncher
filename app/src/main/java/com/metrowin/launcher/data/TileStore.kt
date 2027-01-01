package com.metrowin.launcher.data

import android.content.Context
import androidx.core.content.edit
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Folder
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.model.TileSpan
import com.metrowin.launcher.model.TileStyle
import org.json.JSONArray
import org.json.JSONObject

/** JSON form of what is pinned to Start. Kept apart from Android storage so it can be unit tested. */
object TileCodec {
    fun encode(entries: List<StartEntry>): String = JSONArray().apply {
        entries.forEach { entry ->
            put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("size", entry.size.code)
                    entry.span?.let {
                        put("w", it.cols)
                        put("h", it.rows)
                    }
                    if (entry is Tile && entry.style != TileStyle.Standard) put("style", entry.style.code)
                    if (entry.color != 0) put("color", entry.color)
                    if (entry.group.isNotEmpty()) put("group", entry.group)
                    if (entry.col >= 0 && entry.row >= 0) {
                        put("col", entry.col)
                        put("row", entry.row)
                    }
                    if (entry is Folder) {
                        put("type", "folder")
                        put("name", entry.name)
                        put("children", JSONArray(entry.children))
                    }
                },
            )
        }
    }.toString()

    /** Null when [json] is not something [encode] wrote. Entries without a type are tiles, as in version 1. */
    fun decode(json: String): List<StartEntry>? = runCatching {
        val array = JSONArray(json)
        val entries = List(array.length()) { i ->
            val obj = array.getJSONObject(i)
            // The photo hub was a tile of its own before it became the Photos app.
            if (obj.optString("id") == "stock:photohub") obj.put("id", "stock:photos")
            val size = TileSize.fromCode(obj.optString("size"))
            val span = if (obj.has("w") && obj.has("h")) TileSpan(obj.optInt("w").coerceIn(1, TileSpan.MAX_COLS), obj.optInt("h").coerceIn(1, TileSpan.MAX_ROWS)) else null
            if (obj.optString("type") == "folder") {
                val children = obj.getJSONArray("children")
                Folder(obj.getString("id"), obj.optString("name"), size, List(children.length()) { children.getString(it).let { id -> if (id == "stock:photohub") "stock:photos" else id } }, colorOf(obj), obj.optString("group"), obj.optInt("col", -1), obj.optInt("row", -1), span)
            } else {
                Tile(obj.getString("id"), size, TileStyle.fromCode(obj.optString("style")), colorOf(obj), obj.optString("group"), obj.optInt("col", -1), obj.optInt("row", -1), span)
            }
        }
        // Both tiles of the hub and of the Photos app, if the user had both on Start, are one now.
        var photos = false
        tidy(entries.filter { !(it is Tile && it.id == "stock:photos") || !photos.also { _ -> photos = true } })
    }.getOrNull()

    /**
     * A file edited by hand or written by a bug must not break Start: an app is kept once (a tile wins over a folder, the
     * first folder over the later ones, so a folder never holds a folder or a tile that is also on Start), and a folder with
     * fewer than two apps is gone or becomes its app's tile.
     */
    private fun tidy(entries: List<StartEntry>): List<StartEntry> {
        val seen = HashSet<String>()
        entries.forEach { seen += it.id }
        return entries.flatMap { entry ->
            if (entry !is Folder) return@flatMap listOf(entry)
            val children = entry.children.filter { seen.add(it) }
            when (children.size) {
                0 -> emptyList()
                1 -> listOf(Tile(children.single(), TileSize.Medium, color = entry.color, group = entry.group, col = entry.col, row = entry.row))
                else -> listOf(entry.copy(children = children))
            }
        }
    }

    /** The color kept for an entry, made opaque: a color saved with any transparency would show the page through the tile. */
    private fun colorOf(obj: JSONObject): Int = obj.optInt("color", 0).let { if (it == 0) 0 else it or (0xFF shl 24) }

    /** Several Start screens: an array with one array of entries per screen. */
    fun encodePages(pages: List<List<StartEntry>>): String = JSONArray().apply {
        pages.forEach { put(JSONArray(encode(it))) }
    }.toString()

    /** Reads [encodePages], or a single list of entries written by an older version as the first screen. */
    fun decodePages(json: String): List<List<StartEntry>>? = runCatching {
        val array = JSONArray(json)
        if (array.length() > 0 && array.get(0) is JSONObject) {
            listOf(decode(json) ?: return@runCatching null)
        } else {
            List(array.length()) { decode(array.getJSONArray(it).toString()) ?: return@runCatching null }
        }
    }.getOrNull()
}

/** The Start screen of a fresh install: modelled on the default Windows Phone 8.1 Start. */
object DefaultStart {
    private const val MIN_TILES = 6

    private val layout = listOf(
        "phone" to TileSize.Medium,
        "people" to TileSize.Medium,
        "messaging" to TileSize.Medium,
        "mail" to TileSize.Medium,
        "internetexplorer" to TileSize.Wide,
        "photos" to TileSize.Wide,
        "calendar" to TileSize.Medium,
        "camera" to TileSize.Medium,
        "store" to TileSize.Medium,
        "music" to TileSize.Medium,
        "maps" to TileSize.Medium,
        "settings" to TileSize.Medium,
        "alarms" to TileSize.Small,
        "calculator" to TileSize.Small,
        "files" to TileSize.Small,
        "wallet" to TileSize.Small,
    )

    fun build(items: List<AppItem>): List<Tile> {
        val available = items.mapTo(HashSet()) { it.id }
        val tiles = layout
            .map { (key, size) -> Tile("stock:$key", size) }
            .filter { it.id in available }
            .toMutableList()
        // A device with few recognisable stock apps still gets a usable Start screen.
        val pinned = tiles.mapTo(HashSet()) { it.id }
        items.filter { it.id !in pinned }.take((MIN_TILES - tiles.size).coerceAtLeast(0)).forEach {
            tiles += Tile(it.id, TileSize.Medium)
        }
        return tiles
    }
}

class TileStore(context: Context) {
    private val prefs = Prefs.main(context)

    /** The Start screens, or null on a fresh install. Reads what version 1 saved (one list) as the first screen. */
    fun loadPages(): List<List<StartEntry>>? = if (SafeStart.on) null else (if (landscapeActive) landscapePages else null) ?: portraitPages

    /** Whether Start is now the landscape layout of a tablet: it stays saved, so whoever else pins a tile writes to the right one. */
    var landscapeActive: Boolean
        get() = prefs.getBoolean(KEY_LANDSCAPE_ACTIVE, false)
        set(value) = prefs.edit { putBoolean(KEY_LANDSCAPE_ACTIVE, value) }

    val portraitPages: List<List<StartEntry>>?
        get() = prefs.getString(KEY_PAGES, null)?.let(TileCodec::decodePages)
            ?: prefs.getString(KEY_TILES, null)?.let(TileCodec::decode)?.let { listOf(it) }

    /** Null until a tablet with separate layouts was first turned on its side. */
    var landscapePages: List<List<StartEntry>>?
        get() = prefs.getString(KEY_PAGES_LANDSCAPE, null)?.let(TileCodec::decodePages)
        set(value) = keep(KEY_PAGES_LANDSCAPE, value)

    /** The layout for the other kind of device (the phone's on a tablet), as a restored backup had it: only the backups use it. */
    var otherPages: List<List<StartEntry>>?
        get() = prefs.getString(KEY_PAGES_OTHER, null)?.let(TileCodec::decodePages)
        set(value) = keep(KEY_PAGES_OTHER, value)

    private fun keep(key: String, pages: List<List<StartEntry>>?) =
        prefs.edit { if (pages == null) remove(key) else putString(key, TileCodec.encodePages(pages)) }

    /** Whether the layout of the orientation that is not on screen holds [id]. */
    fun pinnedElsewhere(id: String): Boolean =
        (if (landscapeActive) portraitPages else landscapePages)?.let { StartPages.isPinned(it, id) } == true

    fun savePages(pages: List<List<StartEntry>>) {
        if (SafeStart.on) return
        keep(if (landscapeActive) KEY_PAGES_LANDSCAPE else KEY_PAGES, pages)
    }

    /** The apps opened last, most recent first, for the star of the jump list. */
    var recentApps: List<String>
        get() = RecentApps.decode(prefs.getString(KEY_RECENT, null))
        set(value) = prefs.edit { putString(KEY_RECENT, RecentApps.encode(value)) }

    /** How many times each app was opened from the launcher (see [AppUsage]); kept apart from the settings. */
    var appUsage: Map<String, Int>
        get() = AppUsage.decode(prefs.getString(KEY_USAGE, null))
        set(value) = prefs.edit { putString(KEY_USAGE, AppUsage.encode(value)) }

    /** The app chosen for what was typed (see [SearchPicks]). */
    var searchPicks: List<SearchPicks.Pick>
        get() = SearchPicks.decode(prefs.getString("search_picks", null))
        set(value) = prefs.edit { putString("search_picks", SearchPicks.encode(value)) }

    /** What was searched for last (see [RecentSearches]), most recent first. */
    var recentSearches: List<String>
        get() = RecentSearches.decode(prefs.getString(KEY_SEARCHES, null))
        set(value) = prefs.edit { putString(KEY_SEARCHES, RecentSearches.encode(value)) }

    var tutorialDone: Boolean
        get() = prefs.getBoolean(KEY_TUTORIAL_DONE, false)
        set(value) = prefs.edit { putBoolean(KEY_TUTORIAL_DONE, value) }

    /** Whether the first run already offered the three looks. */
    var lookChosen: Boolean
        get() = prefs.getBoolean(KEY_LOOK_CHOSEN, false)
        set(value) = prefs.edit { putBoolean(KEY_LOOK_CHOSEN, value) }

    /** The version code whose news the user has seen (0: none yet); see [LauncherViewModel.whatsNewDue]. */
    var whatsNewSeen: Long
        get() = prefs.getLong(KEY_WHATS_NEW, 0L)
        set(value) = prefs.edit { putLong(KEY_WHATS_NEW, value) }

    /** Whether the Ko-fi banner was already asked for (it is shown once, see [com.metrowin.launcher.ui.KofiBanner]). */
    var kofiSeen: Boolean
        get() = prefs.getBoolean(KEY_KOFI_SEEN, false)
        set(value) = prefs.edit { putBoolean(KEY_KOFI_SEEN, value) }

    /** Whether the pinned phone, contacts, messages and mail apps already became the mini apps (see [MiniAppMigration]). */
    var miniAppsMigrated: Boolean
        get() = prefs.getBoolean(KEY_MINI_APPS_MIGRATED, false)
        set(value) = prefs.edit { putBoolean(KEY_MINI_APPS_MIGRATED, value) }

    /** Whether the tile of MetroGram was already put on Start: once only, so a removed one stays removed. */
    var metroGramPinned: Boolean
        get() = prefs.getBoolean("metrogram_pinned", false)
        set(value) = prefs.edit { putBoolean("metrogram_pinned", value) }

    private companion object {
        const val KEY_KOFI_SEEN = "kofi_shown_v2"
        const val KEY_MINI_APPS_MIGRATED = "mini_apps_migrated"
        const val KEY_TILES = "tiles"
        const val KEY_PAGES = "pages"
        const val KEY_PAGES_LANDSCAPE = "pages_landscape"
        const val KEY_PAGES_OTHER = "pages_other"
        const val KEY_LANDSCAPE_ACTIVE = "pages_landscape_active"
        const val KEY_RECENT = "recent_apps"
        const val KEY_USAGE = "app_usage"
        const val KEY_SEARCHES = "recent_searches"
        const val KEY_TUTORIAL_DONE = "permissions_handled"
        const val KEY_LOOK_CHOSEN = "look_chosen"
        const val KEY_WHATS_NEW = "whats_new_seen"
    }
}
