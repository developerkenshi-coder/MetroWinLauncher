package com.metrowin.launcher.fdroid

import android.content.Context
import com.metrowin.launcher.data.Prefs
import org.json.JSONObject

/** One request to the network: when, to which host, what kind of file, the HTTP code, how long, bytes on the wire and bytes once unpacked, and what went wrong (F486). */
class FdNetEvent(val time: Long, val host: String, val kind: String, val code: Int, val ms: Long, val wire: Long, val unpacked: Long, val error: String) {
    fun toJson(): JSONObject = JSONObject().put("t", time).put("h", host).put("k", kind).put("c", code).put("m", ms).put("w", wire).put("u", unpacked).put("e", error)

    companion object {
        fun fromJson(o: JSONObject) = FdNetEvent(o.optLong("t"), o.optString("h"), o.optString("k"), o.optInt("c"), o.optLong("m"), o.optLong("w"), o.optLong("u"), o.optString("e"))
    }
}

/**
 * What the mini app knows about how it is doing, kept on the phone and nowhere else: the last request of each kind (the catalog, the file of the
 * index, an APK, a picture), the last that failed, and how long the main things took. It holds no app names, no search words and no addresses
 * beyond the host, so the text made from it can be copied for a bug report as it is (F444, F486, F487).
 */
object FdDiag {
    private const val KEY_LAST = "diag_last"
    private const val KEY_ERROR = "diag_error"
    private const val KEY_TIMES = "diag_times"

    @Volatile private var app: Context? = null
    private val last = HashMap<String, FdNetEvent>()
    private var error: FdNetEvent? = null
    private val times = HashMap<String, Long>()
    private var loaded = false

    fun attach(context: Context) { if (app == null) app = context.applicationContext }

    private fun prefs() = app?.let { Prefs.open(it, FdStore.PREFS) }

    @Synchronized private fun load() {
        if (loaded) return
        loaded = true
        val p = prefs() ?: return
        runCatching {
            JSONObject(p.getString(KEY_LAST, "{}")).let { o -> o.keys().forEach { k -> last.putIfAbsent(k, FdNetEvent.fromJson(o.getJSONObject(k))) } }
            p.getString(KEY_ERROR, null)?.let { if (error == null) error = FdNetEvent.fromJson(JSONObject(it)) }
            JSONObject(p.getString(KEY_TIMES, "{}")).let { o -> o.keys().forEach { k -> times.putIfAbsent(k, o.getLong(k)) } }
        }
    }

    @Volatile private var begun = 0L

    /** The mini app is being opened: the clock of the cold start (F430, F444). */
    fun begin() { begun = android.os.SystemClock.uptimeMillis() }

    /** The first list is on the screen: how long the opening took, once for each opening. */
    fun listReady() {
        val from = begun
        if (from == 0L) return
        begun = 0L
        time("open", android.os.SystemClock.uptimeMillis() - from)
    }

    /** The kind of file an address is, from its name only: the address itself is never kept, it holds the package of the app (F486). */
    fun kindOf(path: String): String = when {
        path.endsWith(".apk") -> "apk"
        path.endsWith(".jar") -> "entry"
        path.contains("index") && path.endsWith(".json") -> "index"
        path.endsWith(".png") || path.endsWith(".webp") || path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image"
        else -> "file"
    }

    fun net(e: FdNetEvent) {
        load()
        synchronized(this) {
            last[e.kind] = e
            if (e.error.isNotEmpty()) error = e
        }
        // The pictures are many: they stay in memory. The rest is written, so the page says something after the app was closed.
        if (e.kind != "image") save()
    }

    @Synchronized private fun save() {
        val p = prefs() ?: return
        runCatching {
            p.edit().putString(KEY_LAST, JSONObject().also { o -> last.filter { it.key != "image" }.forEach { (k, v) -> o.put(k, v.toJson()) } }.toString())
                .putString(KEY_ERROR, error?.toJson()?.toString()).putString(KEY_TIMES, JSONObject(times as Map<*, *>).toString()).apply()
        }
    }

    fun last(kind: String): FdNetEvent? { load(); return synchronized(this) { last[kind] } }

    fun lastError(): FdNetEvent? { load(); return synchronized(this) { error } }

    /** The last error when nothing of the same kind has worked since; null when there is none or it is over (F489). */
    fun unsolved(): FdNetEvent? {
        load()
        return synchronized(this) { error?.takeUnless { e -> last[e.kind]?.let { it.time > e.time && it.error.isEmpty() } == true } }
    }

    /** The mini app has made a request at least once: only then does the launcher's status page say anything about it. */
    fun used(): Boolean { load(); return synchronized(this) { last.isNotEmpty() || error != null } }

    /** How long [name] took, in milliseconds (`parse` the reading of the index, `fetch` the whole fetch, `open` the opening of the catalog, `search` the last search). */
    fun time(name: String, ms: Long, keep: Boolean = true) {
        load()
        synchronized(this) { times[name] = ms }
        if (keep) save()
    }

    fun time(name: String): Long? { load(); return synchronized(this) { times[name] } }

    /** What a failure was, as the short word the page shows: the kind of [FdError] and the detail (a code of HTTP) apart. */
    fun errorName(e: Throwable): String = if (e is FdFailure) e.kind.name + (e.message?.takeIf { it != e.kind.name }?.let { ":$it" } ?: "") else e.javaClass.simpleName

    // ---- text and numbers, pure so they are tested ----

    /** How much of the bytes of a gzip answer was saved, in percent (F434): 0 when nothing came in or it was not smaller. */
    fun savedPercent(wire: Long, unpacked: Long): Int = if (unpacked <= 0 || wire >= unpacked) 0 else ((unpacked - wire) * 100 / unpacked).toInt()

    /** The name of what Android said when an install failed (F488): the constant of `PackageInstaller` or the number when it is a new one. */
    fun statusName(code: Int): String = when (code) {
        -1 -> "STATUS_PENDING_USER_ACTION"
        0 -> "STATUS_SUCCESS"
        1 -> "STATUS_FAILURE"
        2 -> "STATUS_FAILURE_BLOCKED"
        3 -> "STATUS_FAILURE_ABORTED"
        4 -> "STATUS_FAILURE_INVALID"
        5 -> "STATUS_FAILURE_CONFLICT"
        6 -> "STATUS_FAILURE_STORAGE"
        7 -> "STATUS_FAILURE_INCOMPATIBLE"
        8 -> "STATUS_FAILURE_TIMEOUT"
        else -> "STATUS_$code"
    }

    /** `st:5` of the log of downloads as `STATUS_FAILURE_CONFLICT (5)`; the others (`fail:Corrupt`) as they are; null for what went well. */
    fun resultText(result: String): String? = when {
        result == "ok" || result == "saved" || result.isEmpty() -> null
        result.startsWith("st:") -> result.removePrefix("st:").toIntOrNull()?.let { "${statusName(it)} ($it)" } ?: result
        else -> result
    }

    /** The installs that failed, the newest first, as `kind: result` with the code of Android, at most [limit]; no app is named (F488). */
    fun installerErrors(log: List<FdDownload>, limit: Int = 5): List<Pair<Long, String>> =
        log.mapNotNull { d -> resultText(d.result)?.let { d.time to (d.kind.ifEmpty { "install" } + ": " + it) } }.take(limit)

    /** What was done from here, counted from the log of downloads and the counter: installs, updates, apps taken off, failures (F494). Never sent anywhere. */
    class Stats(val installed: Int, val updated: Int, val removed: Int, val failed: Int)

    fun stats(log: List<FdDownload>, installedCount: Int): Stats = Stats(
        maxOf(installedCount, log.count { it.kind == "install" && it.result == "ok" }), log.count { it.kind == "update" && it.result == "ok" },
        log.count { it.kind == "remove" && it.result == "ok" }, log.count { resultText(it.result) != null },
    )

    /** The line for a request: `entry f-droid.org 200 340 ms 2.1 kB (unpacked 5 kB)` or the error in place of the code. */
    fun eventText(e: FdNetEvent): String = buildString {
        append(e.kind).append(' ').append(e.host).append(' ').append(if (e.error.isNotEmpty()) e.error else e.code.toString())
        append(' ').append(e.ms).append(" ms ").append(bytes(e.wire))
        if (e.unpacked > 0 && e.unpacked != e.wire) append(" (").append(bytes(e.unpacked)).append(')')
    }

    /** Bytes as a short, language-free number (the page uses the phone's own formatter; this one is for the text that is copied). */
    fun bytes(n: Long): String = when {
        n >= 1_048_576 -> "%.1f MB".format(java.util.Locale.US, n / 1_048_576.0)
        n >= 1024 -> "%.1f kB".format(java.util.Locale.US, n / 1024.0)
        else -> "$n B"
    }

    /** How the index on the phone stands against the one of the server (F490). */
    enum class Compare { Same, ServerNewer, PhoneNewer }

    fun compare(phoneStamp: Long, serverStamp: Long): Compare = when {
        serverStamp > phoneStamp -> Compare.ServerNewer
        serverStamp < phoneStamp -> Compare.PhoneNewer
        else -> Compare.Same
    }

    /**
     * The apps on the phone that came from F-Droid, by who installed them: an F-Droid client, or this launcher for the ones in [here] (the log of installs
     * of the mini app). [installerOf] is the package of the installer of each app, null when not known (F491, F492).
     */
    fun fromFdroid(installerOf: Map<String, String?>, own: String, here: Set<String>, clients: Set<String>): Set<String> =
        installerOf.filter { (id, from) -> from in clients || (from == own && id in here) }.keys

    /** The ones of [mine] that the [catalog] does not list, in order (F491, F492, F493). */
    fun gone(mine: Set<String>, catalog: Set<String>): List<String> = (mine - catalog).sorted()

    /** The facts one repository shows in the report: the host of a built-in one, a word for the user's own (the name may say too much). */
    class RepoFact(val host: String, val builtin: Boolean, val enabled: Boolean, val apps: Int, val format: Int, val stamp: Long, val fetched: Long, val error: String)

    /**
     * The text to copy for a bug report (F487): the version of the app and of Android, the processor, the catalog, the last requests and the times, the
     * errors of the installer. [header] is made by the caller from the launcher's own facts. No package, no search word, no list, no note.
     */
    fun report(header: String, repos: List<RepoFact>, events: List<FdNetEvent>, error: FdNetEvent?, times: Map<String, Long>, installer: List<String>, stats: Stats): String = buildString {
        appendLine(header)
        repos.forEach { r ->
            appendLine("repo ${if (r.builtin) r.host else "custom"} on=${r.enabled} apps=${r.apps} v${r.format} index=${day(r.stamp)} read=${day(r.fetched)}" + if (r.error.isNotEmpty()) " error=${r.error}" else "")
        }
        events.forEach { appendLine("last " + eventText(it)) }
        appendLine("last error: " + (error?.let { day(it.time) + " " + eventText(it) } ?: "-"))
        if (times.isNotEmpty()) appendLine("times: " + times.entries.sortedBy { it.key }.joinToString(", ") { "${it.key}=${it.value} ms" })
        appendLine("installer errors: " + if (installer.isEmpty()) "-" else installer.joinToString("; "))
        append("done here: installed=${stats.installed} updated=${stats.updated} removed=${stats.removed} failed=${stats.failed}")
    }

    private fun day(ms: Long): String = if (ms <= 0) "-" else java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(ms))
}

/** The apps on the phone that F-Droid put there and that its catalog no longer lists (F491 to F493). Blocking: asks Android for the installer of each app. */
object FdGone {
    /** The package and the label of each; the catalog must be there, or every app would look gone. */
    fun find(context: Context, db: FdDb, store: FdStore = FdStore(context)): List<Pair<String, String>> {
        val catalog = db.ids()
        if (catalog.isEmpty()) return emptyList()
        val pm = context.packageManager
        val system = FdBackground.systemApps(context)
        val installerOf = pm.getInstalledPackages(0).map { it.packageName }.filter { it !in system && it != context.packageName }.associateWith { FdInstall.source(context, it)?.first }
        val here = store.downloads().filter { it.result == "ok" && (it.kind == "install" || it.kind == "update") }.map { it.id }.toSet()
        val mine = FdDiag.fromFdroid(installerOf, context.packageName, here, com.metrowin.launcher.data.AppOrigins.FDROID_CLIENTS)
        return FdDiag.gone(mine, catalog).map { id -> id to runCatching { pm.getApplicationInfo(id, 0).loadLabel(pm).toString() }.getOrDefault(id) }
    }
}
