package com.metrowin.launcher.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * The choices of the small apps that live in their own preference files (which Shizuku buttons are on, the switches of the Shizuku watch and
 * of the battery history, the limit and billing day of Data Sense), so a backup brings them back. Only what the user chose: never the
 * saved terminal commands, the state of an alert or the history itself. The news source is a launcher setting, already in the backup.
 */
object BackupPrefs {
    private enum class Kind { Bool, Int, Long, Float, Set, Text }

    private class Key(val file: String, val name: String, val kind: Kind) {
        val id get() = "$file:$name"
    }

    /** The longest text of a choice that is read back from a file (the lists of F-Droid are the biggest). */
    private const val MAX_TEXT = 400_000

    /** The file of the map and the switch that lets its routes into the backup (off at the start: the places of a route are where you live and work). */
    private const val MAPS = "metrowin_maps"
    private const val MAPS_SWITCH = "opt_backup_maps"

    private val NAV_BOOLS = listOf(
        "pressFill", "holdRing", "swipeApps", "swipeUp", "doubleEmpty", "twoFingers", "deadZones", "debounce", "accentGlyphs", "imeChevron", "dim", "accentLine", "batteryDot",
        "notifDot", "callGreen", "recentsStrip", "sideBar", "gestureStrip", "kidsTwo", "holdEmpty", "carBig", "animate", "fingerprint", "swipeHide", "sunNight",
    )
    private val NAV_INTS = listOf("glyphScale", "stroke", "spacingLandscape", "veil", "blur", "nightFrom", "nightTo", "align")
    private val NAV_TEXTS = listOf("holdAction", "backHold", "searchHold", "doubleStart", "tripleStart", "fingerUp", "perApp")

    /** The switches and sizes of the Photo hub (not the hint that was shown): its options are part of how the user set the launcher up. */
    private val PHOTOS = com.metrowin.launcher.photos.PhotoOption.entries.map { Key(com.metrowin.launcher.photos.PhotoPrefs.FILE, it.key, Kind.Bool) } +
        listOf("cell", "gap", "max_items", "vault_grace").map { Key(com.metrowin.launcher.photos.PhotoPrefs.FILE, it, Kind.Int) } + listOf("granularity", "category", "album_sort", "share_quality").map { Key(com.metrowin.launcher.photos.PhotoPrefs.FILE, it, Kind.Text) }

    /**
     * What the user keeps in the People hub: the options, the order of its pages, the favourites and the people to call back, the labels, those put off and the
     * people kept out of the lists (their lookup addresses only). Not the private notes (encrypted with a key of this phone) and not the birthday notifications (they are off on a new phone until the user turns them on, with the right to post).
     */
    private val PEOPLE = listOf(
        "birthdays", "news_text", "history_notifications", "group_chips", "dividers", "plain_letters", "source_dots", "surname_first", "recent_order", "org_chips",
    ).map { Key(com.metrowin.launcher.people.PeoplePrefs.FILE, it, Kind.Bool) } +
        listOf("tile_size", "sources", "stale_days").map { Key(com.metrowin.launcher.people.PeoplePrefs.FILE, it, Kind.Int) } +
        Key(com.metrowin.launcher.people.PeoplePrefs.FILE, "order", Kind.Text) +
        listOf("favourites", "call_back", "labels", "later", "hidden").map { Key(com.metrowin.launcher.people.PeoplePrefs.FILE, it, Kind.Set) }

    /** The switches, hours, limit and texts of the Phone, and (only with its own switch) the numbers of the quick dial. */
    private val PHONE = com.metrowin.launcher.dialer.PhonePrefs.let { p ->
        p.BACKUP_FLAGS.map { Key(p.FILE, it, Kind.Bool) } + p.BACKUP_INTS.map { Key(p.FILE, it, Kind.Int) } + p.BACKUP_TEXTS.map { Key(p.FILE, it, Kind.Text) }
    }
    private const val QUICK_KEYS = "dialer_keys:quick"

    /** The choices of the video player (speed, picture format, equalizer, skip, subtitles look, switches). Not the places left, the history, the bookmarks or the volume boost. */
    private val PLAYER = com.metrowin.launcher.player.PlayerPrefs.let { p ->
        p.BACKUP_FLAGS.map { Key(p.FILE, it, Kind.Bool) } + p.BACKUP_INTS.map { Key(p.FILE, it, Kind.Int) } + p.BACKUP_TEXTS.map { Key(p.FILE, it, Kind.Text) } + Key(p.FILE, "speed", Kind.Float)
    }

    /** The look and the switches of the Now Playing page of the Music hub. Not the list of what was heard (it is only kept while its switch is on, and it is listening data). */
    private val NOW_PLAYING = com.metrowin.launcher.music.NpFlag.entries.map { Key("now_playing", it.key, Kind.Bool) } +
        listOf("skip_seconds", "lyrics_size").map { Key("now_playing", it, Kind.Int) } + Key("now_playing", "car_device", Kind.Text)

    /** The options of the system settings app and its saved scenes. Not the log of commands (it can hold the names of networks). */
    private val SYSTEM_SETTINGS = com.metrowin.launcher.systemsettings.settingsBackupOptions().map { Key(com.metrowin.launcher.systemsettings.SettingsPrefs.FILE, it, Kind.Bool) } +
        Key(com.metrowin.launcher.systemsettings.SettingsPrefs.FILE, com.metrowin.launcher.systemsettings.SettingsPrefs.SCENES, Kind.Text)

    /** The choices of the Action Center made in its own panel. Not the pinned notifications (their keys mean nothing on another phone). */
    private val ACTION_CENTER = com.metrowin.launcher.ui.actioncenter.AcOptions.NAME.let { f ->
        listOf("haptic", "head_battery", "head_alarm", "head_event", "head_weather", "compact", "undo", "ongoing", "sides").map { Key(f, it, Kind.Bool) } +
            listOf("columns", "opacity").map { Key(f, it, Kind.Int) } + listOf("slider_order", "swipe_left", "app_button").map { Key(f, it, Kind.Text) } +
            listOf("hidden_buttons", "hidden_sliders", "hidden_content").map { Key(f, it, Kind.Set) }
    }

    private val choices = listOf(
        Key(Prefs.SHIZUKU, "buttons", Kind.Set),
        Key(Prefs.SHIZUKU, "watch", Kind.Bool),
        Key(Prefs.SHIZUKU, "history", Kind.Bool),
        // The navigation bar over the apps: its colour, its order and every choice of it; the bar of the actions; the recent apps. Not the state of a first-run card or of a pause.
        Key(Prefs.MAIN, "nav_bar_style", Kind.Text), Key(Prefs.MAIN, "nav_bar_tint", Kind.Bool), Key(Prefs.MAIN, "nav_order", Kind.Text),
        Key(Prefs.MAIN, ExtraOptions.FREE_SIZES, Kind.Bool), Key(Prefs.MAIN, ExtraOptions.SPLASH_MS, Kind.Int),
        Key(Prefs.MAIN, TabletOptions.MODE, Kind.Text), Key(Prefs.MAIN, TabletOptions.SPLIT_LAYOUTS, Kind.Bool), Key(Prefs.MAIN, TabletOptions.GROUP_COLUMNS, Kind.Bool),
        Key(Prefs.MAIN, TabletPanels.SPLIT, Kind.Float), Key(Prefs.MAIN, TabletPanels.SIDE, Kind.Text),
        Key(Prefs.MAIN, Dock.ON, Kind.Bool), Key(Prefs.MAIN, Dock.ENTRIES, Kind.Text), Key(Prefs.MAIN, Dock.SIDE_PORTRAIT, Kind.Text),
        Key(Prefs.MAIN, Dock.SIDE_LANDSCAPE, Kind.Text), Key(Prefs.MAIN, Dock.RECENTS, Kind.Bool), Key(Prefs.MAIN, Dock.FLOATING, Kind.Bool),
        Key(Prefs.DATA_SENSE, "limit_mb", Kind.Long),
        Key(Prefs.DATA_SENSE, "bill_day", Kind.Int),
        // The routes kept in the map, their labels and the names of the tracks (the GPX files of the tracks are too big for the file).
        Key(MAPS, "routes", Kind.Text), Key(MAPS, "labels", Kind.Text), Key(MAPS, "track_names", Kind.Text),
    ) + NAV_BOOLS.map { Key(NavBarOptions.FILE, it, Kind.Bool) } + NAV_INTS.map { Key(NavBarOptions.FILE, it, Kind.Int) } + NAV_TEXTS.map { Key(NavBarOptions.FILE, it, Kind.Text) } +
        listOf("namesAlways", "compact", "retroAccent", "hideOnScroll").map { Key("metrowin_appbar", it, Kind.Bool) } + listOf("scale", "stroke").map { Key("metrowin_appbar", it, Kind.Int) } +
        // The recent apps: the switches, the question on leaving a mini app, the locked cards, the left-out apps and the choices of the cards (see RecentsOptions).
        listOf("replace", "previews", "miniAsk", "miniClose", "sortUse", "showAge", "showToday", "showMemory", "showBackground", "miniThumbs", "autoClose").map { Key("metrowin_recents_options", it, Kind.Bool) } +
        listOf("windowH", "maxCards", "autoHours").map { Key("metrowin_recents_options", it, Kind.Int) } +
        listOf("locked", "excluded", "noThumb", "miniNoThumb").map { Key("metrowin_recents_options", it, Kind.Set) } + Key("metrowin_recents_options", "names", Kind.Text) +
        listOf("vib", "watch").map { Key("metrowin_notif_alert", it, Kind.Bool) } + listOf("vibStrength", "vibLength").map { Key("metrowin_notif_alert", it, Kind.Int) } + listOf("sound", "apps").map { Key("metrowin_notif_alert", it, Kind.Text) } +
        com.metrowin.launcher.fdroid.FdOption.entries.map { Key(com.metrowin.launcher.fdroid.FdStore.PREFS, "opt_" + it.key, Kind.Bool) } +
        // What the user keeps in F-Droid: lists, favourites, labels, notes, saved filters (F340, F380). Not the searches, the viewed apps or the log of downloads.
        listOf("lists", "favorites", "to_try", "ignored", "ratings", "labels", "label_colors", "saved", "important", "beta").map { Key(com.metrowin.launcher.fdroid.FdStore.PREFS, it, Kind.Text) } + PHOTOS + PEOPLE + PHONE + PLAYER + NOW_PLAYING + SYSTEM_SETTINGS + ACTION_CENTER

    /** The choices that are set on this phone, by `file:name`. */
    fun read(context: Context): Map<String, Any> = buildMap {
        // The numbers on the keys 2 to 9 are phone numbers of people: they go in only when the user turned that on (the notes of the numbers never do).
        if (Prefs.open(context, com.metrowin.launcher.dialer.PhonePrefs.FILE).getBoolean("backup_keys", false)) {
            com.metrowin.launcher.dialer.NumberBookStore(context).keys().takeIf { it.isNotEmpty() }?.let { put(QUICK_KEYS, it.map { (k, v) -> "$k=$v" }) }
        }
        choices.forEach { key ->
            val prefs = Prefs.open(context, key.file)
            if (!prefs.contains(key.name)) return@forEach
            if (key.file == MAPS && !prefs.getBoolean(MAPS_SWITCH, false)) return@forEach
            // A text that would be cut is left out whole: half a list of routes is not one.
            if (key.kind == Kind.Text && prefs.getString(key.name, "").orEmpty().length > MAX_TEXT) return@forEach
            when (key.kind) {
                Kind.Bool -> put(key.id, prefs.getBoolean(key.name, false))
                Kind.Int -> put(key.id, prefs.getInt(key.name, 0))
                Kind.Long -> put(key.id, prefs.getLong(key.name, 0L))
                Kind.Float -> put(key.id, prefs.getFloat(key.name, 0f))
                Kind.Set -> put(key.id, prefs.getStringSet(key.name, null).orEmpty().sorted())
                Kind.Text -> put(key.id, prefs.getString(key.name, "").orEmpty())
            }
        }
    }

    /** Writes the choices of [values] that this version knows, each only if it has the right type; the rest is left alone. */
    fun apply(context: Context, values: Map<String, Any>) {
        (values[QUICK_KEYS] as? List<*>)?.filterIsInstance<String>()?.mapNotNull { e -> e.substringBefore('=').singleOrNull()?.let { it to e.substringAfter('=') } }?.toMap()
            ?.takeIf { it.isNotEmpty() }?.let { com.metrowin.launcher.dialer.NumberBookStore(context).saveKeys(it) }
        choices.forEach { key ->
            val value = values[key.id] ?: return@forEach
            Prefs.open(context, key.file).edit {
                when {
                    key.kind == Kind.Bool && value is Boolean -> putBoolean(key.name, value)
                    key.kind == Kind.Int && value is Number -> putInt(key.name, value.toInt())
                    key.kind == Kind.Long && value is Number -> putLong(key.name, value.toLong())
                    key.kind == Kind.Float && value is Number -> putFloat(key.name, value.toFloat())
                    key.kind == Kind.Set && value is List<*> -> putStringSet(key.name, value.filterIsInstance<String>().toSet())
                    key.kind == Kind.Text && value is String -> putString(key.name, value.take(MAX_TEXT))
                }
            }
        }
    }

    fun encode(values: Map<String, Any>): JSONObject = JSONObject().also { o -> values.forEach { (k, v) -> o.put(k, if (v is List<*>) JSONArray(v) else v) } }

    fun decode(o: JSONObject): Map<String, Any> = buildMap {
        o.keys().forEach { k ->
            when (val v = o.get(k)) {
                is JSONArray -> put(k, (0 until v.length()).mapNotNull { v.optString(it, null) })
                is Boolean, is Number -> put(k, v)
                is String -> put(k, v)
            }
        }
    }
}
