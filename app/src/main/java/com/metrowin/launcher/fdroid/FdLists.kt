package com.metrowin.launcher.fdroid

import org.json.JSONArray
import org.json.JSONObject

/** A list the user made, with a name, and the apps in it in the order the user chose (F332, F333). */
class FdList(val name: String, val ids: List<String>)

/** What the user keeps, as a file: the lists, the favourites, the notes (F334, F335, F338, F340). */
class FdKept(
    val favorites: List<String> = emptyList(),
    val toTry: List<String> = emptyList(),
    val ignored: List<String> = emptyList(),
    val lists: List<FdList> = emptyList(),
    val labels: Map<String, List<String>> = emptyMap(),
    val ratings: Map<String, Pair<Int, String>> = emptyMap(),
    /** The apps that were installed on the phone that wrote the file (F338). */
    val installed: List<String> = emptyList(),
)

/**
 * The lists of the user, apart from the screens: how they are made, changed, written as a file or as a text and read back. Everything stays on the
 * phone; the limits (F360) keep a damaged or hostile file from filling it.
 */
object FdLists {
    const val MAX_LISTS = 30
    const val MAX_APPS = 500
    const val MAX_NAME = 30
    const val MAX_NOTE = 300
    const val MAX_LABELS = 8
    const val MAX_LABEL = 20

    /** The colours a label may have, as the accents of the Windows Phone: the first is none. */
    val COLORS = listOf(0xFF888888, 0xFFE51400, 0xFFF0A30A, 0xFF60A917, 0xFF1BA1E2, 0xFFAA00FF, 0xFFD80073, 0xFF00ABA9)

    fun clean(name: String): String? = name.trim().replace('\n', ' ').take(MAX_NAME).takeIf { it.isNotEmpty() }

    /** [lists] with a new empty list; the same lists when the name is empty, taken, or there are too many. */
    fun create(lists: List<FdList>, name: String): List<FdList> {
        val n = clean(name) ?: return lists
        return if (lists.size >= MAX_LISTS || lists.any { it.name.equals(n, true) }) lists else lists + FdList(n, emptyList())
    }

    fun delete(lists: List<FdList>, name: String): List<FdList> = lists.filterNot { it.name == name }

    fun rename(lists: List<FdList>, name: String, to: String): List<FdList> {
        val n = clean(to) ?: return lists
        return if (lists.any { it.name.equals(n, true) && it.name != name }) lists else lists.map { if (it.name == name) FdList(n, it.ids) else it }
    }

    /** The app goes to the end of the list, or comes out when it is in (F333: the same app may be in many lists). A full list takes no more. */
    fun toggle(lists: List<FdList>, name: String, id: String): List<FdList> =
        lists.map { l ->
            if (l.name != name) l
            else if (id in l.ids) FdList(l.name, l.ids - id)
            else if (l.ids.size >= MAX_APPS) l else FdList(l.name, l.ids + id)
        }

    /** The app one place up or down in the list (F331). */
    fun move(ids: List<String>, id: String, up: Boolean): List<String> {
        val i = ids.indexOf(id)
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in ids.indices) return ids
        return ids.toMutableList().also { it[i] = ids[j]; it[j] = ids[i] }
    }

    fun inLists(lists: List<FdList>, id: String): List<String> = lists.filter { id in it.ids }.map { it.name }

    // ---- labels (F344 to F346) ----

    fun cleanLabel(text: String): String? = text.trim().replace('\n', ' ').take(MAX_LABEL).takeIf { it.isNotEmpty() }

    /** The label added to the app, or taken away when it was there; no more than [MAX_LABELS] on one app. */
    fun toggleLabel(labels: Map<String, List<String>>, id: String, label: String): Map<String, List<String>> {
        val l = cleanLabel(label) ?: return labels
        val now = labels[id].orEmpty()
        val next = if (now.any { it.equals(l, true) }) now.filterNot { it.equals(l, true) } else if (now.size >= MAX_LABELS) now else now + l
        return if (next.isEmpty()) labels - id else labels + (id to next)
    }

    /** Every label in use, with how many apps wear it. */
    fun labelCounts(labels: Map<String, List<String>>): List<Pair<String, Int>> =
        labels.values.flatten().groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })

    fun withLabel(labels: Map<String, List<String>>, label: String): List<String> = labels.filter { (_, l) -> label in l }.keys.toList()

    fun encodeLabels(labels: Map<String, List<String>>): String = JSONObject().apply { labels.forEach { (k, v) -> put(k, JSONArray(v)) } }.toString()

    fun decodeLabels(text: String): Map<String, List<String>> = runCatching {
        JSONObject(text).let { o -> o.keys().asSequence().take(MAX_APPS * 4).associateWith { k -> o.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) }.mapNotNull(::cleanLabel).take(MAX_LABELS) } } }
    }.getOrDefault(emptyMap()).filterValues { it.isNotEmpty() }

    // ---- stored form ----

    fun encode(lists: List<FdList>): String = JSONArray().apply { lists.forEach { put(JSONObject().put("n", it.name).put("i", JSONArray(it.ids))) } }.toString()

    fun decode(text: String): List<FdList> = runCatching {
        val a = JSONArray(text)
        buildList<FdList> {
            for (k in 0 until a.length().coerceAtMost(MAX_LISTS)) {
                val o = a.optJSONObject(k) ?: continue
                val name = clean(o.optString("n")) ?: continue
                if (any { it.name.equals(name, true) }) continue
                val ids = o.optJSONArray("i")?.let { x -> List(x.length().coerceAtMost(MAX_APPS)) { x.optString(it) } }.orEmpty().filter { isPackage(it) }.distinct()
                add(FdList(name, ids))
            }
        }
    }.getOrDefault(emptyList())

    // ---- a file (F334, F335, F338, F340) ----

    fun toJson(kept: FdKept): String = JSONObject().apply {
        put("format", "metrowin-fdroid-lists")
        put("version", 1)
        put("favorites", JSONArray(kept.favorites)); put("to_try", JSONArray(kept.toTry)); put("ignored", JSONArray(kept.ignored))
        put("lists", JSONArray(encode(kept.lists)))
        put("labels", JSONObject(encodeLabels(kept.labels)))
        put("ratings", JSONObject().apply { kept.ratings.forEach { (k, v) -> put(k, JSONObject().put("s", v.first).put("n", v.second)) } })
        if (kept.installed.isNotEmpty()) put("installed", JSONArray(kept.installed))
    }.toString(2)

    /** The file read back, or null when it is not one of ours; everything is cut to the limits and only package names are kept (F360). */
    fun fromJson(text: String): FdKept? = runCatching {
        val o = JSONObject(text.take(4_000_000))
        if (o.optString("format") != "metrowin-fdroid-lists") return null
        fun ids(key: String) = o.optJSONArray(key)?.let { a -> List(a.length().coerceAtMost(MAX_APPS)) { a.optString(it) } }.orEmpty().filter { isPackage(it) }.distinct()
        FdKept(
            ids("favorites"), ids("to_try"), ids("ignored"), decode(o.optJSONArray("lists")?.toString() ?: "[]"), decodeLabels(o.optJSONObject("labels")?.toString() ?: "{}"),
            o.optJSONObject("ratings")?.let { r -> r.keys().asSequence().filter { isPackage(it) }.take(MAX_APPS * 4).associateWith { k -> r.getJSONObject(k).let { it.optInt("s").coerceIn(0, 5) to it.optString("n").take(MAX_NOTE) } } }.orEmpty(),
            ids("installed"),
        )
    }.getOrNull()

    /** [mine] with what [file] has added: the ones already there keep their place, the new ones come after; a list of the same name takes the new apps (F335). */
    fun merge(mine: FdKept, file: FdKept): FdKept {
        fun join(a: List<String>, b: List<String>) = (a + b).distinct().take(MAX_APPS)
        val names = mine.lists.map { it.name.lowercase() }.toMutableSet()
        val lists = mine.lists.map { l -> file.lists.firstOrNull { it.name.equals(l.name, true) }?.let { FdList(l.name, join(l.ids, it.ids)) } ?: l }.toMutableList()
        file.lists.forEach { if (lists.size < MAX_LISTS && names.add(it.name.lowercase())) lists += it }
        val labels = HashMap(mine.labels)
        file.labels.forEach { (id, l) -> labels[id] = (labels[id].orEmpty() + l).distinctBy { it.lowercase() }.take(MAX_LABELS) }
        return FdKept(join(mine.favorites, file.favorites), join(mine.toTry, file.toTry), join(mine.ignored, file.ignored), lists, labels, file.ratings + mine.ratings, mine.installed)
    }

    /** The favourite of the week: the same one all week, the next one the week after (F362). */
    fun weekPick(favorites: List<String>, epochDay: Long): String? = favorites.takeIf { it.isNotEmpty() }?.let { it[((epochDay / 7) % it.size).toInt()] }

    // ---- text (F336, F337) ----

    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+")

    fun isPackage(text: String) = text.length <= 200 && PACKAGE.matches(text)

    /** A list as a text to send to somebody: its name, then one app a line with the link of F-Droid (F336). */
    fun shareText(name: String, apps: List<Pair<String, String>>): String =
        name + "\n" + apps.joinToString("\n") { (appName, id) -> "$appName: https://f-droid.org/packages/$id/" }

    /** The packages a pasted text names, in order and once each: bare names, lines of "Name (package)", links of F-Droid, the text of [shareText] (F337). */
    fun packagesIn(text: String): List<String> {
        val out = LinkedHashSet<String>()
        text.take(200_000).lineSequence().forEach { line ->
            FdLinks.packageOf(line)?.let { out += it; return@forEach }
            PACKAGE.findAll(line.replace(Regex("https?://\\S+"), " ")).map { it.value.trimEnd('.') }.filter { isPackage(it) }.forEach { out += it }
        }
        return out.take(MAX_APPS)
    }
}
