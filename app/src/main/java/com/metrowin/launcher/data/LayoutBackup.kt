package com.metrowin.launcher.data

import com.metrowin.launcher.model.Folder
import com.metrowin.launcher.model.StartEntry
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.todo.Todos
import com.metrowin.launcher.wallet.Card
import com.metrowin.launcher.wallet.Wallet
import org.json.JSONArray
import org.json.JSONObject

/** A copy of how the launcher is set up: what is on each Start screen, the shortcuts, and the settings. [extras] is null for a file of version 1. */
data class LayoutBackup(
    val pages: List<List<StartEntry>>,
    val shortcuts: List<ShortcutDef>,
    val settings: LauncherSettings,
    val extras: BackupExtras? = null,
    /** [pages] was made on a tablet. A file from before this was kept counts as a phone's. */
    val tablet: Boolean = false,
    /** The separate landscape layout of a tablet, when there is one. */
    val landscape: List<List<StartEntry>>? = null,
    /** The layout for the other kind of device, kept apart from [pages]. */
    val other: List<List<StartEntry>>? = null,
)

/**
 * The backup as this device restores it. A layout of its own kind that the file carries comes first; a phone layout restored on a tablet is
 * otherwise adapted when [adapt] (the places of free mode were for a narrow grid, and the phone's rotation lock would keep a tablet upright).
 * The layout it came with is always kept in [LayoutBackup.other].
 */
fun LayoutBackup.forDevice(onTablet: Boolean, adapt: Boolean = true): LayoutBackup {
    if (tablet == onTablet) return this
    val fit = onTablet && adapt
    val mine = other ?: if (!fit) pages else pages.map { page ->
        page.map { entry ->
            when (entry) {
                is Tile -> entry.copy(col = -1, row = -1)
                is Folder -> entry.copy(col = -1, row = -1)
            }
        }
    }
    return copy(tablet = onTablet, pages = mine, other = pages, landscape = null, settings = if (fit) TabletOptions.profile(settings) else settings)
}

/**
 * What the user keeps apart from the layout: things to do, reminders, named layouts, the place of the car and the choices of the small apps. (Timers, the extra tiles and
 * the Finance choices are shortcuts and settings, so the backup already holds them.) The [wallet] is null unless the file is encrypted
 * (the sync file): its codes are worth stealing, so a backup in the clear never carries them.
 */
data class BackupExtras(
    val todos: List<TodoItem>,
    val reminders: List<Reminder>,
    val layouts: List<SavedLayout>,
    val car: ParkedCar?,
    val wallet: List<Card>? = null,
    /** The choices of the small apps in their own preference files, see [BackupPrefs]; empty for a file from before they were kept. */
    val prefs: Map<String, Any> = emptyMap(),
    /** The albums and categories of the Photo hub and the folders it leaves out (see `HubCodec`); null for a file from before they were kept. Not the pictures: those are on the phone. */
    val photoHub: String? = null,
)

/**
 * The file of a layout backup: JSON, with a format name and a version so another file is never taken for one.
 * What belongs to this phone alone (backup folder, passphrase, a widget's id, the weather position) is left
 * out, so a backup can be copied to another phone or shared.
 */
object LayoutBackupCodec {
    const val FORMAT = "metrowin-layout"
    /** 2 added [BackupExtras]; a file of version 1 has none and is read as before. */
    const val VERSION = 2

    /** The wallet is written only with [secret], for a file that is encrypted afterwards. */
    fun encode(backup: LayoutBackup, exportedAt: Long, secret: Boolean = false): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("exportedAt", exportedAt)
        put("pages", JSONArray(TileCodec.encodePages(backup.pages)))
        put("device", if (backup.tablet) "tablet" else "phone")
        backup.landscape?.let { put("pagesLandscape", JSONArray(TileCodec.encodePages(it))) }
        backup.other?.let { put("pagesOther", JSONArray(TileCodec.encodePages(it))) }
        put("shortcuts", JSONArray(ShortcutCodec.encode(ShortcutCodec.portable(backup.shortcuts))))
        put("settings", JSONObject(SettingsCodec.encode(backup.settings, portable = true)))
        backup.extras?.let { put("extras", encodeExtras(it, secret)) }
    }.toString(2)

    private fun encodeExtras(e: BackupExtras, secret: Boolean) = JSONObject().apply {
        put("todos", JSONArray(Todos.encode(e.todos)))
        put("reminders", JSONArray(Reminders.encode(e.reminders)))
        put("layouts", JSONArray(Layouts.encode(e.layouts)))
        e.car?.let { put("car", JSONObject(ParkedCarStore.encode(it))) }
        if (e.prefs.isNotEmpty()) put("prefs", BackupPrefs.encode(e.prefs))
        e.photoHub?.let { runCatching { JSONObject(it) }.getOrNull()?.let { json -> put("photohub", json) } }
        if (secret) e.wallet?.let { put("wallet", JSONArray(Wallet.encode(it))) }
    }

    private fun decodeExtras(o: JSONObject) = BackupExtras(
        todos = Todos.decode(o.optJSONArray("todos")?.toString()),
        reminders = Reminders.decode(o.optJSONArray("reminders")?.toString()),
        layouts = Layouts.decode(o.optJSONArray("layouts")?.toString()),
        car = o.optJSONObject("car")?.let { ParkedCarStore.decode(it.toString()) },
        wallet = o.optJSONArray("wallet")?.let { Wallet.decode(it.toString()) },
        prefs = o.optJSONObject("prefs")?.let(BackupPrefs::decode).orEmpty(),
        photoHub = o.optJSONObject("photohub")?.toString(),
    )

    /**
     * Null when [json] is not a layout backup of a version this one can read. Settings the file lacks keep
     * the values of [current]; so do the ones that belong to this phone.
     */
    fun decode(json: String, current: LauncherSettings): LayoutBackup? = runCatching {
        val o = JSONObject(json)
        if (o.optString("format") != FORMAT || o.optInt("version", Int.MAX_VALUE) > VERSION) return null
        val pages = TileCodec.decodePages(o.getJSONArray("pages").toString()) ?: return null
        val shortcuts = ShortcutCodec.decode(o.optJSONArray("shortcuts")?.toString() ?: "[]") ?: emptyList()
        val settings = o.optJSONObject("settings")?.let { SettingsCodec.decode(it.toString(), base = current) } ?: current
        fun layout(key: String) = o.optJSONArray(key)?.let { TileCodec.decodePages(it.toString()) }
        LayoutBackup(
            pages, shortcuts, settings, o.optJSONObject("extras")?.let(::decodeExtras),
            tablet = o.optString("device") == "tablet", landscape = layout("pagesLandscape"), other = layout("pagesOther"),
        )
    }.getOrNull()
}
