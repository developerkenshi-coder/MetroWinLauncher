package com.metrowin.launcher.maps

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor

/**
 * The saved places, the signs of the lists, the searches and the places seen (MT40) in a SQLite file of the app, in place of text in the preferences: written in one
 * transaction (never half), and with a grid index of the places (MT41) so that "the saved places near here" does not read them all. No library: the one of Android.
 * A place is kept as the text [MapsStore.encode] makes of it, so the format of a place has one definition.
 */
internal class MapsDb private constructor(context: Context, name: String) :
    // The default handler of Android deletes a file that looks damaged: the places would be gone with it. This one leaves it where it is, and the store uses the preferences.
    SQLiteOpenHelper(context, name, null, VERSION, DatabaseErrorHandler { }) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fav (pos INTEGER PRIMARY KEY, json TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, cy INTEGER NOT NULL, cx INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX fav_cell ON fav (cy, cx)")
        db.execSQL("CREATE TABLE recent (pos INTEGER PRIMARY KEY, q TEXT NOT NULL)")
        db.execSQL("CREATE TABLE viewed (pos INTEGER PRIMARY KEY, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE list_icon (name TEXT PRIMARY KEY, icon TEXT NOT NULL)")
    }

    // The log of writes keeps a read from waiting for a write, and the file whole when the app dies in the middle of one.
    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }

    // A file of a newer version (the user went back to an older app): it is read as it is, not refused (a refusal sent the reads to the old preferences).
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // The next versions of the tables go here, one step each, as the schema of the preferences ([MapsMigrations]); version 1 is the first.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun places(table: String): List<Place> = readableDatabase.rawQuery("SELECT json FROM $table ORDER BY pos", null).use { c ->
        buildList { while (c.moveToNext()) addAll(MapsStore.decode(c.getString(0))) }
    }

    fun favorites(): List<Place> = places("fav")

    fun viewed(): List<Place> = places("viewed")

    fun recents(): List<String> = readableDatabase.rawQuery("SELECT q FROM recent ORDER BY pos", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    fun listIcons(): Map<String, String> = readableDatabase.rawQuery("SELECT name, icon FROM list_icon", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }

    /** Several writes in one: all or none. */
    fun <T> atomically(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    /**
     * The rows of [table] made to be [rows] (by position), writing only those that differ and dropping those beyond the end: a change of one place is one write, not a delete and
     * an insert of the whole table. [col] is the column that holds the text to compare.
     */
    private fun sync(db: SQLiteDatabase, table: String, col: String, rows: List<ContentValues>) {
        val old = HashMap<Int, String?>()
        db.rawQuery("SELECT pos, $col FROM $table", null).use { c -> while (c.moveToNext()) old[c.getInt(0)] = c.getString(1) }
        rows.forEachIndexed { i, v -> if (!old.containsKey(i) || old[i] != v.getAsString(col)) db.replaceOrThrow(table, null, v) }
        if (old.size > rows.size) db.delete(table, "pos >= ?", arrayOf("${rows.size}"))
    }

    fun setFavorites(list: List<Place>) = atomically { db -> sync(db, "fav", "json", list.mapIndexed { i, p -> favRow(i, p) }) }

    fun setViewed(list: List<Place>) = atomically { db -> sync(db, "viewed", "json", list.mapIndexed { i, p -> row("pos" to i, "json" to MapsStore.encode(listOf(p))) }) }

    fun setRecents(list: List<String>) = atomically { db -> sync(db, "recent", "q", list.mapIndexed { i, q -> row("pos" to i, "q" to q) }) }

    fun setListIcon(name: String, icon: String) = atomically { db -> if (icon.isBlank()) db.delete("list_icon", "name = ?", arrayOf(name)) else db.replaceOrThrow("list_icon", null, row("name" to name, "icon" to icon)) }

    /** What a migration puts in: the four things at once, replacing what is there. */
    fun replaceAll(favorites: List<Place>, viewed: List<Place>, recents: List<String>, icons: Map<String, String>) = atomically { db ->
        listOf("fav", "viewed", "recent", "list_icon").forEach { db.delete(it, null, null) }
        favorites.forEachIndexed { i, p -> db.insertOrThrow("fav", null, favRow(i, p)) }
        viewed.forEachIndexed { i, p -> db.insertOrThrow("viewed", null, row("pos" to i, "json" to MapsStore.encode(listOf(p)))) }
        recents.forEachIndexed { i, q -> db.insertOrThrow("recent", null, row("pos" to i, "q" to q)) }
        icons.forEach { (n, ic) -> db.insertOrThrow("list_icon", null, row("name" to n, "icon" to ic)) }
    }

    /**
     * The saved places within [meters] of a point, nearest first, at most [limit]: only the cells of the grid that the circle touches are read, then the distance decides.
     * shortcut: the grid does not wrap at the date line (±180°), so a circle across it misses the places on the other side; upgrade if saved places ever sit there.
     */
    fun near(lat: Double, lon: Double, meters: Double, limit: Int = 50): List<Place> {
        val dy = ceil(meters / (111_000.0 * CELL)).toInt()
        val dx = ceil(meters / (111_000.0 * CELL * maxOf(0.05, cos(Math.toRadians(lat))))).toInt()
        val cy = cell(lat)
        val cx = cell(lon)
        return readableDatabase.rawQuery("SELECT json FROM fav WHERE cy BETWEEN ? AND ? AND cx BETWEEN ? AND ?", arrayOf("${cy - dy}", "${cy + dy}", "${cx - dx}", "${cx + dx}")).use { c ->
            buildList { while (c.moveToNext()) addAll(MapsStore.decode(c.getString(0))) }
        }.map { it to Geo.distance(lat, lon, it.lat, it.lon) }.filter { it.second <= meters }.sortedBy { it.second }.take(limit).map { it.first }
    }

    /** Gives back the space of what was deleted (MT42). */
    fun compact() { writableDatabase.execSQL("VACUUM") }

    private fun favRow(pos: Int, p: Place) = row("pos" to pos, "json" to MapsStore.encode(listOf(p)), "lat" to p.lat, "lon" to p.lon, "cy" to cell(p.lat), "cx" to cell(p.lon))

    private fun row(vararg values: Pair<String, Any>) = ContentValues().apply {
        values.forEach { (k, v) -> when (v) { is Int -> put(k, v); is Double -> put(k, v); else -> put(k, v.toString()) } }
    }

    companion object {
        const val VERSION = 1
        const val NAME = "maps.db"

        /** The side of a cell of the grid, in degrees (about 1.1 km): near a place the circles are a few meters to some kilometers. */
        const val CELL = 0.01

        fun cell(degrees: Double) = floor(degrees / CELL).toInt()

        private var cached: Pair<String, MapsDb>? = null

        /** Lets go of the file opened (a test that starts from nothing, a restore of the files). */
        @Synchronized
        fun reset() { cached?.second?.close(); cached = null; failedAt = 0L }

        /** When the file last could not be opened: it is not tried again for a minute (every read tried, and threw, on a damaged file). */
        private var failedAt = 0L

        /** The file of the app, opened once for the whole process (the name of the path tells a new one, as in a test); null when it cannot be opened (a full disk, a damaged file). */
        @Synchronized
        fun of(context: Context): MapsDb? {
            val path = context.getDatabasePath(NAME).path
            cached?.takeIf { it.first == path }?.let { return it.second }
            if (failedAt != 0L && System.currentTimeMillis() - failedAt < 60_000L) return null
            return runCatching { MapsDb(context.applicationContext, NAME).also { it.writableDatabase } }.getOrNull()?.also { cached = path to it } ?: run { failedAt = System.currentTimeMillis(); null }
        }
    }
}

/**
 * The schema of what the map keeps (MT37): [steps]`[n]` brings it from n to n + 1, and the number reached is in the file of the map ([KEY]). A step returns false when it could not do its work and
 * then changes nothing that the code of the version before reads: the old data stay where they were and stay in use, and the step is tried again at the next start. A step must be safe to run twice.
 */
internal object MapsMigrations {
    const val KEY = "schema_version"

    /** Step 0 → 1: the saved places, the signs of the lists, the searches and the places seen go from the preferences to SQLite. */
    val steps: List<(Context, SharedPreferences) -> Boolean> = listOf(::toSqlite, ::dropHistory)

    private val tried: MutableSet<SharedPreferences> = Collections.newSetFromMap(WeakHashMap())

    /** Brings [prefs] to the schema of the code, once for each process (a step that failed is tried again at the next start, not at every use). */
    @SuppressLint("ApplySharedPref")
    @Synchronized
    fun run(context: Context, prefs: SharedPreferences, steps: List<(Context, SharedPreferences) -> Boolean> = this.steps) {
        if (prefs.getInt(KEY, 0) >= steps.size || !tried.add(prefs)) return
        var version = prefs.getInt(KEY, 0)
        while (version < steps.size) {
            if (!runCatching { steps[version](context, prefs) }.getOrDefault(false)) return
            version++
            // commit, not apply: the number must be on the disk before the next step runs.
            prefs.edit().putInt(KEY, version).commit()
        }
    }

    /** The text of a list as the code of before read it, or null when it is there and is not readable (it is then left alone: not copied, not counted as empty). */
    private fun readable(prefs: SharedPreferences, key: String, count: (String) -> Int): Pair<String?, Int>? {
        val raw = prefs.getString(key, null) ?: return null to 0
        return runCatching { raw to count(raw) }.getOrNull()
    }

    private fun toSqlite(context: Context, prefs: SharedPreferences): Boolean {
        val favRaw = readable(prefs, "favorites") { JSONArray(it).length() } ?: return false
        val viewRaw = readable(prefs, "viewed") { JSONArray(it).length() } ?: return false
        val recentRaw = readable(prefs, "recents") { JSONArray(it).length() } ?: return false
        val iconRaw = readable(prefs, "list_icons") { JSONObject(it).length() } ?: return false
        val favorites = MapsStore.decode(favRaw.first)
        val viewed = MapsStore.decode(viewRaw.first)
        // A place that did not decode is a place that would be lost: no step.
        if (favorites.size != favRaw.second || viewed.size != viewRaw.second) return false
        val recents = recentRaw.first?.let { raw -> JSONArray(raw).let { a -> List(a.length()) { a.getString(it) } } }.orEmpty()
        val icons = iconRaw.first?.let { raw -> JSONObject(raw).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.orEmpty()
        val db = MapsDb.of(context) ?: return false
        db.replaceAll(favorites, viewed, recents, icons)
        // The copy is read back and must be the same: only then is the step done. The preferences are not touched: the saved places and the signs of the lists stay there for a
        // version, so a phone that goes back to the version before still finds them.
        return MapsStore.encode(db.favorites()) == MapsStore.encode(favorites) && MapsStore.encode(db.viewed()) == MapsStore.encode(viewed) && db.recents() == recents && db.listIcons() == icons
    }

    /** Step 1 → 2: the searches and the places seen are a history that can be cleared, so no copy of them stays in the preferences once the number of the schema says SQLite has them. */
    private fun dropHistory(@Suppress("UNUSED_PARAMETER") context: Context, prefs: SharedPreferences): Boolean {
        prefs.edit().remove("recents").remove("viewed").apply()
        return true
    }
}
