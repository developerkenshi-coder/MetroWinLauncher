package com.metrowin.launcher.maps

import android.content.Context
import com.metrowin.launcher.data.SecureStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Text sealed so that it can be read back only by this app on this phone (MT45); a test gives its own. Null when it cannot be done: nothing is then written in a sealed form. */
interface Sealer {
    fun seal(plain: String): String?

    fun open(sealed: String): String?
}

/** The key of the Keystore of the phone, the one that seals the passwords of the mail accounts ([SecureStore]). */
object KeystoreSealer : Sealer {
    override fun seal(plain: String): String? = SecureStore.encrypt(plain).ifEmpty { null }

    override fun open(sealed: String): String? = SecureStore.decrypt(sealed)
}

/**
 * The tracks and the trips sealed like Home and Work (MT45): a file is plain or "enc1:" and the sealed text, and every reader takes both, so a change that stops halfway never hides a file.
 * A change is checked first (each file made and read back before any is written) and then done file by file, each in one atomic step.
 */
internal object SealedFiles {
    const val MARK = "enc1:"

    /** True when the switch of the sealing is on (read from the file of the options, so the service of the recording needs no store). */
    fun wanted(context: Context) = com.metrowin.launcher.data.Prefs.open(context, "metrowin_maps").getBoolean("opt_" + MapsOption.EncryptSpecial.key, false)

    fun isSealed(file: File): Boolean = runCatching { file.inputStream().use { s -> ByteArray(MARK.length).let { b -> s.read(b) == b.size && String(b, Charsets.US_ASCII) == MARK } } }.getOrDefault(false)

    /** The text of the file, opened when it is sealed; null when it cannot be read or the key does not open it. */
    fun read(file: File, sealer: Sealer = KeystoreSealer): String? = runCatching { file.readText().let { if (it.startsWith(MARK)) sealer.open(it.removePrefix(MARK)) else it } }.getOrNull()

    /** [text] written whole; sealed when [seal] (and when the Keystore fails the text is kept plain rather than lost). */
    fun write(file: File, text: String, seal: Boolean, sealer: Sealer = KeystoreSealer): Boolean =
        AtomicText.write(file, if (seal) sealer.seal(text)?.let { MARK + it } ?: text else text)

    /** The text [file] must have in the form [seal] asks for, read back to be the same; null when that cannot be done. */
    private fun next(file: File, seal: Boolean, sealer: Sealer): String? {
        val plain = read(file, sealer) ?: return null
        if (!seal) return plain
        val text = sealer.seal(plain)?.let { MARK + it } ?: return null
        return text.takeIf { sealer.open(it.removePrefix(MARK)) == plain }
    }

    /** The files to the form [seal] says, true when all are; false when one cannot (a lost key, a failing Keystore): then none is touched, or only the first ones of a write that failed, all still readable. */
    fun change(files: List<File>, seal: Boolean, sealer: Sealer = KeystoreSealer): Boolean {
        val todo = files.filter { it.isFile && isSealed(it) != seal }
        // Each text is made and read back once; none is written unless all are ready.
        val ready = todo.map { it to (next(it, seal, sealer) ?: return false) }
        return ready.all { (f, text) -> AtomicText.write(f, text) }
    }
}

/**
 * A copy of the saved places, the lists, the saved routes and Home and Work in one file (MT39), with a sum to know that the file is whole, and a preview before it is applied.
 * Restoring adds to what is there: a place that is already saved (same point), a route with the same time, a sign of a list or a name that exists, is not touched, and Home and Work are
 * taken only when they are not set. Nothing the user has is removed or replaced.
 */
internal object MapsBackup {
    const val FORMAT = "metrowin-maps"

    /** What is in a copy (the counts of what a restore would add, when it is the preview of a restore). */
    class Preview(val at: Long, val places: Int, val lists: Int, val routes: Int, val homeWork: Int)

    private class Data(val places: List<Place>, val icons: Map<String, String>, val routes: List<SavedRoute>, val labels: Map<String, String>, val special: Map<String, Place>)

    private fun sum(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    fun write(store: MapsStore, now: Long = System.currentTimeMillis()): String {
        val data = JSONObject()
            .put("fav", JSONArray(MapsStore.encode(store.favorites())))
            .put("icons", JSONObject(store.listIcons()))
            .put("routes", JSONArray(MapsStore.encodeRoutes(store.savedRoutes())))
            .put("labels", JSONObject(store.labels().filterKeys { it.startsWith("r:") }))
            .put("special", JSONObject().apply { listOf("home", "work").forEach { k -> store.special(k)?.let { put(k, JSONArray(MapsStore.encode(listOf(it)))) } } })
            .toString()
        // The data are a text inside the file, and the sum is of that text as it is: no question of the order in which a library writes the keys.
        return JSONObject().put("app", FORMAT).put("v", 1).put("at", now).put("sum", sum(data)).put("data", data).toString()
    }

    /** The data of a copy, or null when the text is not a copy of this map, the sum does not fit, or the data cannot be read. */
    private fun read(text: String): Pair<Long, Data>? = runCatching {
        val o = JSONObject(text)
        if (o.getString("app") != FORMAT || o.getInt("v") != 1) return null
        val raw = o.getString("data")
        if (sum(raw) != o.getString("sum")) return null
        val d = JSONObject(raw)
        val favRaw = d.getJSONArray("fav")
        val places = MapsStore.decode(favRaw.toString())
        if (places.size != favRaw.length()) return null
        val routeRaw = d.getJSONArray("routes")
        val routes = MapsStore.decodeRoutes(routeRaw.toString())
        if (routes.size != routeRaw.length()) return null
        fun words(k: String) = d.optJSONObject(k)?.let { w -> w.keys().asSequence().associateWith { w.getString(it) } }.orEmpty()
        val special = d.optJSONObject("special")?.let { s -> s.keys().asSequence().mapNotNull { k -> MapsStore.decode(s.getJSONArray(k).toString()).firstOrNull()?.let { k to it } }.toMap() }.orEmpty()
        o.getLong("at") to Data(places, words("icons"), routes, words("labels"), special)
    }.getOrNull()

    /** What a restore of [text] would add to [store], or null when the text is not a whole copy. */
    fun preview(store: MapsStore, text: String): Preview? {
        val (at, d) = read(text) ?: return null
        val have = store.favorites()
        val icons = store.listIcons()
        val newIcons = d.icons.keys.filterNot { it in icons }
        val newPlaces = d.places.filterNot { p -> have.any { it.same(p) } }
        val lists = (newIcons + newPlaces.map { it.category }.filter { it.isNotBlank() && it !in icons }).toSet().size
        val atsHave = store.savedRoutes().map { it.at }.toSet()
        return Preview(at, newPlaces.size, lists, d.routes.count { it.at !in atsHave }, d.special.keys.count { store.special(it) == null })
    }

    /** Adds what [text] holds to [store]; the preview of what was added, or null (and nothing done) when the text is not a whole copy. */
    fun restore(store: MapsStore, text: String): Preview? {
        val shown = preview(store, text) ?: return null
        val (_, d) = read(text) ?: return null
        val have = store.favorites()
        store.setFavorites(have + d.places.filterNot { p -> have.any { it.same(p) } })
        val icons = store.listIcons()
        d.icons.filterKeys { it !in icons }.forEach { (n, i) -> store.setListIcon(n, i) }
        val ats = store.savedRoutes().map { it.at }.toSet()
        store.setSavedRoutes(store.savedRoutes() + d.routes.filter { it.at !in ats })
        val labels = store.labels()
        d.labels.filterKeys { it !in labels }.forEach { (k, v) -> store.setLabel(k, v) }
        d.special.forEach { (k, p) -> if (store.special(k) == null) store.setSpecial(k, p) }
        return shown
    }
}

/** The room the map's own files take, and the tidying (MT42, MT43, MT47, MT48). The tiles have a limit of their own (the cache in the offline window); photos and notes have [QUOTA_BYTES] together. */
internal object MapsSpace {
    const val QUOTA_BYTES = 200L * 1024 * 1024

    class Sizes(val tiles: Long, val photos: Long, val voice: Long, val net: Long)

    private fun media(context: Context): List<File> = PlaceMedia.root(context).walkTopDown().filter { it.isFile }.toList()

    fun sizes(context: Context, tiles: Long): Sizes {
        val files = media(context)
        return Sizes(tiles, files.filter { it.name == "photo.jpg" }.sumOf { it.length() }, files.filter { it.name == "note.m4a" }.sumOf { it.length() }, NetCore.diskBytes())
    }

    /** True when photos and notes together have used the room they may (a new one is refused, with a word to clean up). */
    fun full(context: Context, quota: Long = QUOTA_BYTES): Boolean = media(context).sumOf { it.length() } >= quota

    /** The oldest photos and notes taken away until what is left fits in [quota]; how many files went. A place keeps its note if its photo was the oldest, and the other way. */
    fun trim(context: Context, quota: Long = QUOTA_BYTES): Int {
        val files = media(context).sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        var gone = 0
        for (f in files) {
            if (total <= quota) break
            total -= f.length()
            if (f.delete()) gone++
        }
        return gone
    }

    fun deleteKind(context: Context, name: String): Int = media(context).filter { it.name == name }.count { it.delete() }
}

/** The leftovers taken away (MT42, MT48): a file that was being written when the process died ends in `.tmp` or `.part`, and stays when nothing finishes it. */
internal object MapsClean {
    private const val STALE_MS = 60 * 60 * 1000L
    private const val COMPACT_EVERY_MS = 7 * 24 * 60 * 60 * 1000L

    /** Blocking. Removes the half-written files older than an hour in the folders of the map; how many went. The SQLite file is compacted at most once a week. */
    fun run(context: Context, now: Long = System.currentTimeMillis()): Int {
        val roots = listOf(mapsDir(context), PlaceMedia.root(context), File(context.cacheDir, "maps_net"))
        val gone = roots.sumOf { r ->
            r.walkTopDown().filter { it.isFile && (it.name.endsWith(".tmp") || it.name.endsWith(".part")) && now - it.lastModified() > STALE_MS }.count { it.delete() }
        }
        // What was shared (a track, a picture) stays in the cache for the other app to read; after an hour nobody is reading it, and a track says where you were.
        File(context.cacheDir, "shared").listFiles()?.forEach { if (it.isFile && now - it.lastModified() > STALE_MS) it.delete() }
        val prefs = com.metrowin.launcher.data.Prefs.open(context, "metrowin_maps")
        if (now - prefs.getLong("compact_at", 0L) > COMPACT_EVERY_MS) {
            if (runCatching { MapsDb.of(context)?.compact() }.isSuccess) prefs.edit().putLong("compact_at", now).apply()
        }
        return gone
    }
}
