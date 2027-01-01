package com.metrowin.launcher.photos

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf

/** The switches of the Photo hub (menu "⋯" → options), kept in a file of their own. Every one has a default; the ones that touch what leaves the phone are off. */
enum class PhotoOption(val key: String, val default: Boolean) {
    /** Select several pictures (long press, or drag over them), then share, delete, mark or compare them. */
    Select("select", true),
    /** The heart in the viewer writes the favourite mark of the picture (the system asks first). */
    FavoriteEdit("favorite_edit", true),
    /** The search box over the pages: by album, month, year or day. */
    Search("search", true),
    /** Pictures keep their own proportions in the grids instead of being cut square. */
    KeepRatio("keep_ratio", true),
    /** Headings stay at the top while the list scrolls, and a handle at the side jumps through the dates. */
    DateScrubber("date_scrubber", true),
    /** An album shows four of its pictures, not one. */
    Mosaic("mosaic", true),
    /** The camera folder comes first among the albums. */
    CameraFirst("camera_first", true),
    /** The page "memories": the pictures of this day in earlier years. */
    Memories("memories", true),
    /** The viewer: bar that fades, thumbnail that melts into the picture, page counter, bounce of the zoom. */
    ViewerFx("viewer_fx", true),
    /** The system bars go away with the bar of the viewer. */
    Immersive("immersive", true),
    /** A swipe down on a picture closes the viewer. */
    SwipeClose("swipe_close", true),
    /** The strip of small pictures over the bar of the viewer. */
    Filmstrip("filmstrip", false),
    /** The viewer takes the dark tone of the picture instead of plain black. */
    AdaptiveBackground("adaptive_background", false),
    /** Slideshow and "set as wallpaper" in the viewer. */
    Extras("extras", true),
    /** The slideshow plays the song that is lined up in the player (it starts it, and stops it when the slideshow ends). */
    SlideshowMusic("slideshow_music", false),
    /** A notice, three days before, of what the trash is about to delete for good. */
    TrashNotice("trash_notice", true),
    /** The hub opens on the page and the album where it was left. */
    RememberPlace("remember_place", true),
    /** A shared picture goes without its metadata (place, camera, date): a copy is made in the cache of the app. */
    StripMetadata("strip_metadata", false),
    /** Pictures of the same size and moment are listed together, to delete the extra ones. */
    Duplicates("duplicates", true),
    /** The page "bursts": pictures taken within a moment of each other (three or more), to look through and keep the best. */
    Bursts("bursts", true),
    /** The first-time hint on the gestures of the viewer. */
    Hints("hints", true),
    /** A small heart on the thumbnail of a favourite. */
    FavoriteMark("favorite_mark", true),
    /** On a wide screen (tablet, unfolded phone, landscape) the viewer takes the right part and the hub stays at its side. */
    SidePane("side_pane", true),
    /** Hearts and video marks sit on a dark plate, the bar of the viewer is solid and the counter is darker: for pictures that are bright or a screen in the sun. */
    HighContrast("high_contrast", false),
    /** The placeholder of a picture still being read is grey, not the colour of the accent. */
    NeutralPlaceholder("neutral_placeholder", true),
    /** A recent picture, dimmed, behind the title of the hub. */
    Backdrop("backdrop", true),
    /** "Memories" covers the week around today, not only the day. */
    WeekMemories("week_memories", false),
}

/** The values of [PhotoOption] and the other small choices, readable in composition: they change on the spot. */
class PhotoPrefs(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val options = mutableStateMapOf<PhotoOption, Boolean>().apply { PhotoOption.entries.forEach { put(it, prefs.getBoolean(it.key, it.default)) } }

    operator fun get(option: PhotoOption): Boolean = options[option] ?: option.default

    fun set(option: PhotoOption, on: Boolean) {
        options[option] = on
        prefs.edit().putBoolean(option.key, on).apply()
    }

    /** The wanted height of a row of the grids, dp; the pinch changes it between [MIN_CELL] and [MAX_CELL]. */
    var cell: Int
        get() = cellState
        set(v) { cellState = v.coerceIn(MIN_CELL, MAX_CELL); prefs.edit().putInt("cell", cellState).apply() }
    private var cellState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("cell", 96))

    /** The space between pictures, dp. */
    var gap: Int
        get() = gapState
        set(v) { gapState = v; prefs.edit().putInt("gap", v).apply() }
    private var gapState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("gap", 2))

    /** What a heading of the date page covers. */
    var granularity: Granularity
        get() = granularityState
        set(v) { granularityState = v; prefs.edit().putString("granularity", v.name).apply() }
    private var granularityState by androidx.compose.runtime.mutableStateOf(runCatching { Granularity.valueOf(prefs.getString("granularity", null).orEmpty()) }.getOrDefault(Granularity.Day))

    /** How close in time (ms) pictures are to make a burst. */
    var burstGap: Int
        get() = burstGapState
        set(v) { burstGapState = v; prefs.edit().putInt("burst_gap", v).apply() }
    private var burstGapState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("burst_gap", 1500))

    /** How long a picture stays in the slideshow, seconds. */
    var slideSeconds: Int
        get() = slideState
        set(v) { slideState = v; prefs.edit().putInt("slide_seconds", v).apply() }
    private var slideState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("slide_seconds", 5))

    /** The album or category pictures were last put in: first in the list of where to put them. */
    var lastTarget: String?
        get() = prefs.getString("last_target", null)
        set(v) { prefs.edit().putString("last_target", v).apply() }

    /** The last searches, newest first. */
    var recentSearches: List<String>
        get() = recentState
        set(v) { recentState = v; prefs.edit().putString("recent_searches", v.joinToString("\n")).apply() }
    private var recentState by androidx.compose.runtime.mutableStateOf(prefs.getString("recent_searches", null)?.split("\n").orEmpty().filter { it.isNotBlank() })

    fun searched(query: String) {
        val q = query.trim()
        if (q.isNotEmpty()) recentSearches = (listOf(q) + recentSearches.filter { !it.equals(q, ignoreCase = true) }).take(5)
    }

    /** The order of the albums. */
    var albumSort: AlbumSort
        get() = albumSortState
        set(v) { albumSortState = v; prefs.edit().putString("album_sort", v.name).apply() }
    private var albumSortState by androidx.compose.runtime.mutableStateOf(runCatching { AlbumSort.valueOf(prefs.getString("album_sort", null).orEmpty()) }.getOrDefault(AlbumSort.Name))

    /** The size of the pictures that are shared. */
    var shareQuality: ShareQuality
        get() = shareQualityState
        set(v) { shareQualityState = v; prefs.edit().putString("share_quality", v.name).apply() }
    private var shareQualityState by androidx.compose.runtime.mutableStateOf(runCatching { ShareQuality.valueOf(prefs.getString("share_quality", null).orEmpty()) }.getOrDefault(ShareQuality.Original))

    /** How long the vault stays open after the hub is left, in seconds: 0 shuts it at once, a negative number keeps it open until the screen turns off. */
    var vaultGrace: Int
        get() = vaultGraceState
        set(v) { vaultGraceState = v; prefs.edit().putInt("vault_grace", v).apply() }
    private var vaultGraceState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("vault_grace", 0))

    /** Where the hub was left: the page of the pivot and the album (see [PhotoOption.RememberPlace]). */
    var lastPage: Int
        get() = prefs.getInt("last_page", 0)
        set(v) { prefs.edit().putInt("last_page", v).apply() }
    var lastAlbum: String?
        get() = prefs.getString("last_album", null)
        set(v) { prefs.edit().putString("last_album", v).apply() }

    /** The most pictures the hub holds (one of [PhotoPaging.CHOICES]); 0 leaves it to the memory of the phone. */
    var maxItems: Int
        get() = maxItemsState
        set(v) { maxItemsState = v; prefs.edit().putInt("max_items", v).apply() }
    private var maxItemsState by androidx.compose.runtime.mutableIntStateOf(prefs.getInt("max_items", 0).takeIf { it in PhotoPaging.CHOICES } ?: 0)

    /** What the hub shows: everything, or only pictures, only videos, only GIFs. */
    var category: PhotoCategory
        get() = categoryState
        set(v) { categoryState = v; prefs.edit().putString("category", v.name).apply() }
    private var categoryState by androidx.compose.runtime.mutableStateOf(runCatching { PhotoCategory.valueOf(prefs.getString("category", null).orEmpty()) }.getOrDefault(PhotoCategory.All))

    /** True once the hint on the gestures was shown. */
    var hintSeen: Boolean
        get() = prefs.getBoolean("hint_seen", false)
        set(v) { prefs.edit().putBoolean("hint_seen", v).apply() }

    companion object {
        const val FILE = "photos_prefs"
        const val MIN_CELL = 64
        const val MAX_CELL = 200
        val GAPS = listOf(0, 2, 4, 8)
    }
}
