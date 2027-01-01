package com.metrowin.launcher.fdroid

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Prefs
import org.json.JSONArray
import org.json.JSONObject

/**
 * The switches of the F-Droid mini app. They live in the preferences of the app (`metrowin_fdroid`), not in `LauncherSettings`, which is
 * full. The ones that reach the network in a new way (F3, F12, F39) are off until the user turns them on.
 */
enum class FdOption(val key: String, @param:StringRes val label: Int, val default: Boolean) {
    AutoUpdate("auto_update", R.string.fd_opt_auto_update, false),
    MoreRepos("more_repos", R.string.fd_opt_more_repos, false),
    Proxy("proxy", R.string.fd_opt_proxy, false),
    ShowIncompat("show_incompat", R.string.fd_opt_show_incompat, false),
    AllLanguages("all_langs", R.string.fd_opt_all_langs, false),
    DeepSearch("deep_search", R.string.fd_opt_deep_search, true),
    IconOnly("icon_only", R.string.fd_opt_icon_only, false),
    AskMetered("ask_metered", R.string.fd_opt_ask_metered, true),
    Grid("grid", R.string.fd_opt_grid, false),
    RowSummary("row_summary", R.string.fd_opt_row_summary, true),
    RowVersion("row_version", R.string.fd_opt_row_version, false),
    RowSize("row_size", R.string.fd_opt_row_size, false),
    PullRefresh("pull_refresh", R.string.fd_opt_pull_refresh, true),
    SwipeRows("swipe_rows", R.string.fd_opt_swipe_rows, false),
    /** Pictures of the app (screenshots, cover) are fetched, but only when the user touches "show screenshots" (F131). */
    Screenshots("screenshots", R.string.fd_opt_screenshots, false),
    /** The description can be handed to a translator app of the user's choice, only on request (F168). */
    Translate("translate", R.string.fd_opt_translate, false),
    OpenAfter("open_after", R.string.fd_opt_open_after, false),
    /** A big APK waits for a network that does not cost; "download anyway" goes on (F190). */
    WifiBig("wifi_big", R.string.fd_opt_wifi_big, false),
    /** A checked APK stays on the phone so it can be put on again without network (F200). */
    KeepApk("keep_apk", R.string.fd_opt_keep_apk, false),
    /** Looks for updates by itself with a job of Android and says so with one notification a day (F231, F232). */
    BgUpdates("bg_updates", R.string.fd_opt_bg_updates, false),
    BgWifi("bg_wifi", R.string.fd_opt_bg_wifi, true),
    BgCharge("bg_charge", R.string.fd_opt_bg_charge, false),
    /** No work in the background under 20% of battery or with the battery saver of Android on (F264, F265). */
    BatteryGuard("battery_guard", R.string.fd_opt_battery_guard, true),
    /** Fetches the updates ahead of time, on a network that does not cost (F248). */
    Predownload("predownload", R.string.fd_opt_predownload, false),
    /** Fetches (and with Shizuku installs) the updates only inside the night window (F246, F247). */
    Night("night", R.string.fd_opt_night, false),
    /** Travel mode: no check and no update by itself (F261). */
    Travel("travel", R.string.fd_opt_travel, false),
    AutoRetry("auto_retry", R.string.fd_opt_auto_retry, true),
    DoneFeedback("done_feedback", R.string.fd_opt_done_feedback, true),
    /** Install, update and remove without the question of Android, through Shizuku (F216 to F218). */
    ShizukuInstall("shizuku_install", R.string.fd_opt_shizuku_install, false),
    /** The apps installed through Shizuku get their permissions granted at once (F285). */
    ShizukuGrant("shizuku_grant", R.string.fd_opt_shizuku_grant, false),
    /** The Shizuku tools in the page of an app: freeze, permissions, cache, force stop (F276 to F284). */
    ShizukuTools("shizuku_tools", R.string.fd_opt_shizuku_tools, false),
    /** Lists the apps from other stores that match the catalog, to take over (F226). */
    Adopt("adopt", R.string.fd_opt_adopt, false),
    /** A repository key that changed may be accepted after a look at both (F300). */
    KeyRotation("key_rotation", R.string.fd_opt_key_rotation, false),
    /** The first catalog is fetched when the user asks, not on the first opening (F326). */
    AskFirst("ask_first", R.string.fd_opt_ask_first, true),
    /** Private mode: searches, favourites, lists, notes and viewed apps are kept in memory only, until the app is closed (F311). */
    PrivateMode("private_mode", R.string.fd_opt_private_mode, false),
    /** The mini app asks for the fingerprint, the face or the screen lock of the phone to open (F314). */
    Lock("lock", R.string.fd_opt_lock, false),
    /** A link of a description opens only after the real address has been shown (F308). */
    ConfirmLinks("confirm_links", R.string.fd_opt_confirm_links, true),
    /** The search of the launcher looks in the catalog on the phone, and offers "search in F-Droid" when no app is found (F364, F368, F369). */
    SearchGlobal("search_global", R.string.fd_opt_search_global, false),
    /** Reads the keys of the installed apps and compares them with the catalog (F323). */
    VerifyInstalled("verify_installed", R.string.fd_opt_verify_installed, false),
    /** The live tile adds the newest app of the catalog and a favourite of the week (F361, F362). */
    TileExtra("tile_extra", R.string.fd_opt_tile_extra, true),
    /** The last apps looked at are offered as shortcuts on the long press of the icon (F366). */
    RecentShortcuts("recent_shortcuts", R.string.fd_opt_recent_shortcuts, false),
    /** The app list of the launcher gets lists by origin (F-Droid, Play, MetroWin, others) and one of the updates waiting in F-Droid (F375, F389, F390). */
    OriginLists("origin_lists", R.string.fd_opt_origin_lists, false),
    /** A notification when an app of "to try" has a new release (F359). */
    NotifyTry("notify_try", R.string.fd_opt_notify_try, false),
    /** The check in the background says what it found with a notification; off, it only counts, for the tile (F449). */
    NotifyUpdates("notify_updates", R.string.fd_opt_notify_updates, true),
    /** The anti-features of an app are told in its row, not only in its page (F451). */
    ShowAnti("show_anti", R.string.fd_opt_show_anti, false),
    /** The apps with the anti-features chosen in the options are left out of every list (F452). */
    HideAnti("hide_anti", R.string.fd_opt_hide_anti, false),
    /** The icons are fetched; off, every app is a coloured letter and nothing is asked of the network for a picture (F453). */
    Icons("icons", R.string.fd_opt_icons, true),
    /** A question with the weight of the download comes before every install (F458). */
    ConfirmInstall("confirm_install", R.string.fd_opt_confirm_install, false),
    /** The words searched for are remembered and offered again (F460). */
    SearchHistory("search_history", R.string.fd_opt_search_history, true),
    /** Fewer columns, bigger text and buttons, nothing but the name and the install button in a row (F419). */
    SimpleMode("simple_mode", R.string.fd_opt_simple_mode, false),
    /** Only to look: nothing can be downloaded or installed from here (F500). */
    CatalogOnly("catalog_only", R.string.fd_opt_catalog_only, false),
    /** A download waits while the screen is off and goes on when it is on (F443). */
    PauseScreenOff("pause_screen_off", R.string.fd_opt_pause_screen_off, false),
    /** A pull down on a list at its top opens the search, which is at the thumb, instead of reading the catalog again (FG98). */
    OneHand("one_hand", R.string.fd_opt_one_hand, false),
    /** An update waits until the app is not on screen: Android itself decides, from version 14 (FD2). */
    WhenIdle("when_idle", R.string.fd_opt_when_idle, false),
    /** The catalog is read again by itself when the language of the phone changed, on a network that does not cost (FD9). */
    LangRefresh("lang_refresh", R.string.fd_opt_lang_refresh, false),
    /** One notification after the phone restarted says how many downloads wait to be taken up; nothing starts by itself (FD14). */
    ResumeNotice("resume_notice", R.string.fd_opt_resume_notice, true),
}

/** One line of the download page: what was fetched, when, and how it ended (F88). */
class FdDownload(
    val id: String, val name: String, val version: String, val time: Long, val result: String, val hash: String = "",
    /** The version that was on the phone before and what it was (`install`, `update`, `file`, `remove`) (F220, F259, F269). */
    val from: String = "", val kind: String = "",
)

/** An install that was under way, kept so it can go on after the phone restarted (F230). */
class FdPending(val id: String, val code: Long, val downgrade: Boolean, val open: Boolean, val user: Int)

/** One command Shizuku ran for the mini app (F288). */
class FdCommandLog(val time: Long, val text: String, val ok: Boolean)

/** What the mini app keeps for the user: the switches, the favourites, the last searches, the saved filters, the downloads done. */
class FdStore(context: Context) {
    private val prefs = Prefs.open(context, PREFS)

    init { FdLedger.attach(context) }

    fun on(option: FdOption) = prefs.getBoolean("opt_" + option.key, option.default)

    fun set(option: FdOption, value: Boolean) {
        prefs.edit { putBoolean("opt_" + option.key, value) }
        if (option == FdOption.PrivateMode) session.clear()
    }

    /** Every switch back to what it is at the start; the lists, the notes and the downloads stay (F381). */
    fun resetOptions() = prefs.edit { FdOption.entries.forEach { remove("opt_" + it.key) } }

    /** The package of the browser links open in; empty for the one the phone uses (F310). */
    var browser: String
        get() = prefs.getString("browser", "") ?: ""
        set(value) = prefs.edit { putString("browser", value) }

    /** `host:port` of the proxy, and its kind (`http` or `socks`); used only while [FdOption.Proxy] is on (F39). */
    var proxy: String
        get() = prefs.getString("proxy_addr", "") ?: ""
        set(value) = prefs.edit { putString("proxy_addr", value.trim()) }

    var proxyKind: String
        get() = prefs.getString("proxy_kind", "http") ?: "http"
        set(value) = prefs.edit { putString("proxy_kind", if (value == "socks") "socks" else "http") }

    // ---- lists of text ----

    // In private mode what the user does goes to memory only (F311): reads see the stored data and what was added in this run, writes never reach the disk.
    private fun text(key: String, default: String): String = (if (key in PRIVATE && on(FdOption.PrivateMode)) session[key] else null) ?: prefs.getString(key, default) ?: default

    private fun putText(key: String, value: String) {
        if (key in PRIVATE && on(FdOption.PrivateMode)) session[key] = value else prefs.edit { putString(key, value) }
    }

    private fun list(key: String): List<String> = runCatching { JSONArray(text(key, "[]")).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())

    private fun save(key: String, values: List<String>) = putText(key, JSONArray(values).toString())

    /** The apps marked as favourite, the newest first (F87). */
    fun favorites(): List<String> = list("favorites")

    fun isFavorite(id: String) = id in favorites()

    fun setFavorites(ids: List<String>) = save("favorites", ids.distinct().take(FdLists.MAX_APPS))

    fun setToTry(ids: List<String>) = save("to_try", ids.distinct().take(FdLists.MAX_APPS))

    fun setIgnored(ids: List<String>) = save("ignored", ids.distinct().take(FdLists.MAX_APPS))

    fun toggleFavorite(id: String) = save("favorites", favorites().let { if (id in it) it - id else (listOf(id) + it).take(FdLists.MAX_APPS) })

    /** Apps asked to be tried on the beta channel (F28). */
    fun beta(): Set<String> = list("beta").toSet()

    fun setBeta(id: String, on: Boolean) = save("beta", (beta() - id).let { if (on) it + id else it }.toList())

    /** The last searches, the newest first, at most [HISTORY] (F47). */
    fun history(): List<String> = list("history")

    fun remember(text: String) {
        val t = text.trim()
        if (t.length >= FdQuery.MIN && on(FdOption.SearchHistory)) save("history", (listOf(t) + history().filterNot { it.equals(t, true) }).take(HISTORY))
    }

    fun clearHistory() { session.remove("history"); prefs.edit { remove("history") } }

    // ---- what the user keeps about an app: "to try", "ignored", stars and a note (F161, F162) ----

    fun toTry(): List<String> = list("to_try")

    fun toggleTry(id: String) = save("to_try", toTry().let { if (id in it) it - id else (listOf(id) + it).take(FdLists.MAX_APPS) })

    fun ignored(): Set<String> = list("ignored").toSet()

    fun toggleIgnored(id: String) = save("ignored", ignored().let { if (id in it) it - id else it + id }.toList())

    /** The stars (0 for none) and the private note of an app; they stay on the phone. */
    fun rating(id: String): Pair<Int, String> = runCatching { JSONObject(text("ratings", "{}")).optJSONObject(id)?.let { it.optInt("s") to it.optString("n") } }.getOrNull() ?: (0 to "")

    fun setRating(id: String, stars: Int, note: String) {
        val all = runCatching { JSONObject(text("ratings", "{}")) }.getOrDefault(JSONObject())
        if (stars <= 0 && note.isBlank()) all.remove(id) else all.put(id, JSONObject().put("s", stars.coerceIn(0, 5)).put("n", note.take(FdLists.MAX_NOTE)))
        putText("ratings", all.toString())
    }

    fun ratings(): Map<String, Pair<Int, String>> = runCatching {
        JSONObject(text("ratings", "{}")).let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { it.optInt("s") to it.optString("n") } } }
    }.getOrDefault(emptyMap())

    // ---- lists with a name (F332, F333), labels (F344, F346), the apps looked at (F351) ----

    fun lists(): List<FdList> = FdLists.decode(text("lists", "[]"))

    fun saveLists(lists: List<FdList>) = putText("lists", FdLists.encode(lists))

    /** The labels of each app (F344), and the colour of each label as an index in [FdLists.COLORS] (F346). */
    fun labels(): Map<String, List<String>> = FdLists.decodeLabels(text("labels", "{}"))

    fun saveLabels(labels: Map<String, List<String>>) = putText("labels", FdLists.encodeLabels(labels))

    fun labelColors(): Map<String, Int> = runCatching { JSONObject(text("label_colors", "{}")).let { o -> o.keys().asSequence().associateWith { o.getInt(it) } } }.getOrDefault(emptyMap())

    fun setLabelColor(label: String, color: Int) = putText("label_colors", JSONObject(labelColors() + (label to color.coerceIn(0, FdLists.COLORS.lastIndex))).toString())

    /** The apps whose page was opened, the last first, at most [VIEWED] (F351, F352). */
    fun viewed(): List<String> = list("viewed")

    fun view(id: String) = save("viewed", (listOf(id) + viewed().filter { it != id }).take(VIEWED))

    fun clearViewed() { session.remove("viewed"); prefs.edit { remove("viewed") } }

    /** How many times its own size the apps from here took on this phone, the last [SPACE_KEEP] (FD12). */
    fun spaceRatios(): List<Double> = list("space_ratios").mapNotNull { it.toDoubleOrNull() }

    fun addSpaceRatio(ratio: Double) = prefs.edit { putString("space_ratios", JSONArray((spaceRatios() + ratio).takeLast(SPACE_KEEP)).toString()) }

    /** The apps that were on the phone through here and then taken off, so they are not offered again (F349). */
    fun tried(): List<String> = list("removed")

    fun markRemoved(id: String) = save("removed", (listOf(id) + tried().filter { it != id }).take(200))

    /** How many apps were installed from here (F350): kept as a count, since the log of downloads has a limit. */
    var installedCount: Int
        get() = prefs.getInt("installed_count", 0)
        set(value) = prefs.edit { putInt("installed_count", value) }

    /** The version code each app of "to try" had when the user last looked, so a new release can be told (F359). */
    fun trySeen(): Map<String, Long> = map("try_seen").mapValues { it.value.toLongOrNull() ?: 0L }

    fun setTrySeen(values: Map<String, Long>) = saveMap("try_seen", values.mapValues { it.value.toString() })

    /** Wipes everything the mini app keeps: switches, lists, notes, history, counters (F312). The catalog and the files are the caller's to throw away. */
    fun wipe() { session.clear(); prefs.edit { clear() } }

    /** The apps of the launcher that have an update waiting in the catalog, for the lists of the app list (F375). */
    var updateIds: List<String>
        get() = list("upd_ids")
        set(value) = save("upd_ids", value)

    /** Count, names and ids of the updates found, for the tile of Start and the app list (F256, F257, F375). */
    fun setUpdates(apps: List<FdApp>) {
        updateCount = apps.size
        updateNames = apps.map { it.name }.take(6)
        updateIds = apps.map { it.id }.take(200)
    }

    // ---- the view ----

    /** The apps found gone from the catalog at the last look, so the same news is told once (F493). */
    var goneSig: String
        get() = prefs.getString("gone_sig", "") ?: ""
        set(value) = prefs.edit { putString("gone_sig", value) }

    /** The page of the pivot to open on: the last one used (-1) or the number of a page (F463). */
    var startPage: Int
        get() = prefs.getInt("start_page", -1).coerceIn(-1, 6)
        set(value) = prefs.edit { putInt("start_page", value) }

    /** The anti-features whose apps [FdOption.HideAnti] leaves out (F452). */
    var hiddenAnti: Set<String>
        get() = runCatching { JSONArray(prefs.getString("hidden_anti", "[]")).let { a -> List(a.length()) { a.getString(it) }.toSet() } }.getOrDefault(emptySet())
        set(value) = prefs.edit { putString("hidden_anti", JSONArray(value.toList()).toString()) }

    /** How close the rows of a list are: 0 compact, 1 normal, 2 roomy (F102). */
    var density: Int
        get() = prefs.getInt("density", 1).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("density", value) }

    /** When the mini app was last left, ms (FG93): an app added after it carries the mark "New". 0 before the first visit. */
    var lastVisit: Long
        get() = prefs.getLong("last_visit", 0L)
        set(value) = prefs.edit { putLong("last_visit", value) }

    /** How many columns the grid of icons has, 2 to 4 (FG17). */
    var gridCols: Int
        get() = prefs.getInt("grid_cols", 3).coerceIn(2, 4)
        set(value) = prefs.edit { putInt("grid_cols", value.coerceIn(2, 4)) }

    /** A download from this size on (megabytes) is asked about on a network that costs (F191), or waits for Wi-Fi when [FdOption.WifiBig] is on (F190). */
    var bigMb: Int
        get() = prefs.getInt("big_mb", 20)
        set(value) = prefs.edit { putInt("big_mb", value) }

    /** The days a kept APK stays on the phone (F199). */
    var apkDays: Int
        get() = prefs.getInt("apk_days", 7)
        set(value) = prefs.edit { putInt("apk_days", value) }

    /** Things said once: the first-run tour (F126) and the hint on long press (F127). */
    fun seen(key: String) = prefs.getBoolean("seen_$key", false)

    fun markSeen(key: String) = prefs.edit { putBoolean("seen_$key", true) }

    // ---- the view ----

    var filter: FdFilter
        get() = FdFilter.fromJson(prefs.getString("filter", null))
        set(value) = prefs.edit { putString("filter", value.toJson()) }

    var sort: FdSort
        get() = FdSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: FdSort.Relevance
        set(value) = prefs.edit { putString("sort", value.name) }

    var reverse: Boolean
        get() = prefs.getBoolean("reverse", false)
        set(value) = prefs.edit { putBoolean("reverse", value) }

    /** Where a list was left, as the first item shown and how far it is scrolled (FD7). */
    fun scroll(key: String): Pair<Int, Int> = prefs.getString("scroll_$key", "0,0")!!.split(',').let { (it.getOrNull(0)?.toIntOrNull() ?: 0).coerceAtLeast(0) to (it.getOrNull(1)?.toIntOrNull() ?: 0).coerceAtLeast(0) }

    fun setScroll(key: String, index: Int, offset: Int) = prefs.edit { putString("scroll_$key", "$index,$offset") }

    /** The page of the pivot the app was left on (F70). */
    var page: Int
        get() = prefs.getInt("page", 0)
        set(value) = prefs.edit { putInt("page", value) }

    /** The filters kept under a name (F61), by name. */
    fun savedFilters(): Map<String, FdFilter> = runCatching {
        JSONObject(prefs.getString("saved", "{}")).let { o -> o.keys().asSequence().associateWith { FdFilter.fromJson(o.getString(it)) } }
    }.getOrDefault(emptyMap())

    fun saveFilter(name: String, f: FdFilter) = prefs.edit {
        putString("saved", JSONObject().apply { (savedFilters() + (name.trim().take(40) to f)).forEach { (k, v) -> put(k, v.toJson()) } }.toString())
    }

    fun deleteFilter(name: String) = prefs.edit { putString("saved", JSONObject().apply { (savedFilters() - name).forEach { (k, v) -> put(k, v.toJson()) } }.toString()) }

    // ---- updates: what the user told apart (F233, F237 to F239), what failed (F249, F250) ----

    private fun map(key: String): Map<String, String> = runCatching { JSONObject(text(key, "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())

    private fun saveMap(key: String, values: Map<String, String>) = prefs.edit { putString(key, JSONObject(values).toString()) }

    /** The version code skipped for each app: that release is not offered again, the next one is (F237). */
    fun skipped(): Map<String, Long> = map("skipped").mapValues { it.value.toLongOrNull() ?: 0L }

    fun skip(id: String, code: Long) = saveMap("skipped", map("skipped") + (id to code.toString()))

    fun unskip(id: String) = saveMap("skipped", map("skipped") - id)

    /** Until when (milliseconds) an update is put off, for each app (F239). */
    fun snoozed(): Map<String, Long> = map("snoozed").mapValues { it.value.toLongOrNull() ?: 0L }

    fun snooze(id: String, until: Long) = saveMap("snoozed", map("snoozed") + (id to until.toString()))

    fun unsnooze(id: String) = saveMap("snoozed", map("snoozed") - id)

    /** The apps whose updates are told apart from the rest (F233). */
    fun important(): Set<String> = list("important").toSet()

    fun toggleImportant(id: String) = save("important", important().let { if (id in it) it - id else it + id }.toList())

    /** Why the last install of an app failed, as the result code of the log (`st:5`, `fail:Corrupt`), until one works (F249, F250). */
    fun failed(): Map<String, String> = map("failed")

    fun setFailed(id: String, result: String) = saveMap("failed", map("failed") + (id to result))

    fun clearFailed(id: String) { if (id in map("failed")) saveMap("failed", map("failed") - id) }

    /** The day (days since 1970) of the last notification and the updates it told of, so one a day is the most and the same news is not told twice (F234). */
    var notifyDay: Long
        get() = prefs.getLong("notify_day", 0L)
        set(value) = prefs.edit { putLong("notify_day", value) }

    var notifySig: String
        get() = prefs.getString("notify_sig", "") ?: ""
        set(value) = prefs.edit { putString("notify_sig", value) }

    /** The important updates already told of (`package:code`) (F233). */
    fun toldImportant(): Set<String> = list("told_important").toSet()

    fun tellImportant(key: String) = save("told_important", (toldImportant() + key).toList().takeLast(200))

    /** The updates found at the last look, for the tile of Start: how many and the first names (F256, F257). */
    var updateCount: Int
        get() = prefs.getInt("upd_count", 0)
        set(value) = prefs.edit { putInt("upd_count", value) }

    var updateNames: List<String>
        get() = list("upd_names")
        set(value) = save("upd_names", value)

    /** The day (days since 1970) the night work was last done, so it runs once a night (F246). */
    var nightDay: Long
        get() = prefs.getLong("night_day", 0L)
        set(value) = prefs.edit { putLong("night_day", value) }

    /** When the last look for updates ended, by the job or by the screen. */
    var lastLook: Long
        get() = prefs.getLong("last_look", 0L)
        set(value) = prefs.edit { putLong("last_look", value) }

    // ---- limits and counters (F227, F246, F261 to F263) ----

    /** The most a download may take, in kilobytes a second; 0 for no limit (F227). */
    var speedKbps: Int
        get() = prefs.getInt("speed_kbps", 0)
        set(value) = prefs.edit { putInt("speed_kbps", value) }

    /** The most the downloads may take on a network that costs in a month, in megabytes; 0 for no limit (F262). */
    var dataLimitMb: Int
        get() = prefs.getInt("data_limit_mb", 0)
        set(value) = prefs.edit { putInt("data_limit_mb", value) }

    /** How often the job looks, in hours (F231). */
    var bgHours: Int
        get() = prefs.getInt("bg_hours", 24)
        set(value) = prefs.edit { putInt("bg_hours", value) }

    /** The hours of the night window (F246). */
    var nightStart: Int
        get() = prefs.getInt("night_start", 2)
        set(value) = prefs.edit { putInt("night_start", value.coerceIn(0, 23)) }

    var nightEnd: Int
        get() = prefs.getInt("night_end", 6)
        set(value) = prefs.edit { putInt("night_end", value.coerceIn(0, 23)) }

    /** Bytes fetched in a month `yyyyMM`: all of them and the ones on a network that costs (F262, F263). */
    fun dataUsed(month: String): Pair<Long, Long> = prefs.getString("data_$month", "0,0")!!.split(',').let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1)?.toLongOrNull() ?: 0L) }

    fun addData(month: String, all: Long, metered: Long) {
        val (a, m) = dataUsed(month)
        prefs.edit { putString("data_$month", "${a + all},${m + metered}") }
    }

    /** The addresses contacted: host to the time of the last contact and how many contacts (F296). */
    fun contacts(): Map<String, Pair<Long, Long>> = map("contacts").mapValues { v -> v.value.split(',').let { (it.getOrNull(0)?.toLongOrNull() ?: 0L) to (it.getOrNull(1)?.toLongOrNull() ?: 0L) } }

    fun saveContacts(values: Map<String, Pair<Long, Long>>) = saveMap("contacts", values.mapValues { "${it.value.first},${it.value.second}" })

    fun clearContacts() = prefs.edit { remove("contacts") }

    // ---- installs that were under way (F230) and the commands of Shizuku (F288) ----

    fun pending(): List<FdPending> = runCatching {
        JSONArray(prefs.getString("pending", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).let { o -> FdPending(o.getString("i"), o.getLong("c"), o.optBoolean("d"), o.optBoolean("o"), o.optInt("u", -1)) } } }
    }.getOrDefault(emptyList())

    private fun savePending(list: List<FdPending>) = prefs.edit {
        putString("pending", JSONArray().apply { list.forEach { put(JSONObject().put("i", it.id).put("c", it.code).put("d", it.downgrade).put("o", it.open).put("u", it.user)) } }.toString())
    }

    fun addPending(p: FdPending) = savePending(pending().filterNot { it.id == p.id } + p)

    fun removePending(id: String) { if (pending().any { it.id == id }) savePending(pending().filterNot { it.id == id }) }

    fun commands(): List<FdCommandLog> = runCatching {
        JSONArray(prefs.getString("commands", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).let { o -> FdCommandLog(o.getLong("t"), o.getString("x"), o.getBoolean("k")) } } }
    }.getOrDefault(emptyList())

    fun logCommand(c: FdCommandLog) = prefs.edit {
        putString("commands", JSONArray().apply { (listOf(c) + commands()).take(COMMANDS).forEach { put(JSONObject().put("t", it.time).put("x", it.text).put("k", it.ok)) } }.toString())
    }

    fun clearCommands() = prefs.edit { remove("commands") }

    // ---- downloads ----

    fun downloads(): List<FdDownload> = runCatching {
        JSONArray(prefs.getString("downloads", "[]")).let { a ->
            List(a.length()) { a.getJSONObject(it).let { o -> FdDownload(o.getString("i"), o.getString("n"), o.optString("v"), o.optLong("t"), o.optString("r"), o.optString("h"), o.optString("f"), o.optString("k")) } }
        }
    }.getOrDefault(emptyList())

    fun logDownload(d: FdDownload) = prefs.edit {
        putString("downloads", JSONArray().apply {
            (listOf(d) + downloads()).take(DOWNLOADS).forEach { put(JSONObject().put("i", it.id).put("n", it.name).put("v", it.version).put("t", it.time).put("r", it.result).put("h", it.hash).put("f", it.from).put("k", it.kind)) }
        }.toString())
    }

    fun clearDownloads() = prefs.edit { remove("downloads") }

    // ---- the catalog ----

    /** The most the pictures of the catalog may take on the disk, in megabytes (F34). */
    var imageMb: Int
        get() = prefs.getInt("image_mb", 50)
        set(value) = prefs.edit { putInt("image_mb", value) }

    /** The language and the setting the catalog was read with: when either changes, it is read again (F35). */
    var catalogLocale: String
        get() = prefs.getString("catalog_locale", "") ?: ""
        set(value) = prefs.edit { putString("catalog_locale", value) }

    /** Until when (ms) the answer of the server of a repository says not to ask again (F21, FD3). */
    fun nextCheck(repo: Long): Long = prefs.getLong("next_check_$repo", 0L)

    fun setNextCheck(repo: Long, value: Long) = prefs.edit { putLong("next_check_$repo", value) }

    companion object {
        const val PREFS = "metrowin_fdroid"
        const val HISTORY = 10
        const val VIEWED = 20
        const val SPACE_KEEP = 15

        /** What private mode keeps in memory (F311), and what it holds. */
        private val PRIVATE = setOf("favorites", "to_try", "ignored", "ratings", "history", "lists", "labels", "label_colors", "viewed")
        private val session = HashMap<String, String>()
        const val DOWNLOADS = 100
        const val COMMANDS = 100

        /** What the catalog was read with, as text: the languages and whether all of them are kept. */
        fun signature(locales: List<String>, all: Boolean) = locales.joinToString(",") + if (all) "+all" else ""
    }
}
