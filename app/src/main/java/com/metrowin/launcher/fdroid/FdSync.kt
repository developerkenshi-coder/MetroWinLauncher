package com.metrowin.launcher.fdroid

import android.content.Context
import android.os.Process
import org.json.JSONObject
import java.io.File
import java.io.InputStreamReader
import java.util.Locale

/** How a fetch of an index ended. */
class FdOutcome(val updated: Boolean, val apps: Int = 0, val error: FdError = FdError.None, val detail: String = "") {
    val ok get() = error == FdError.None
}

/**
 * Keeps the catalog up to date. The order is the one the F-Droid format is built for: a small signed file (`entry.jar`) says what the
 * current index is (its time, its hash, its size); when that is what is kept, nothing more is fetched (F4); else the index is fetched, carried on
 * from where a broken fetch stopped (F6), checked against the hash of the signed entry (F2) and only then read into the database, in a
 * transaction, so a bad file never touches the catalog (F30). Everything runs at the lowest priority (F7).
 */
object FdSync {
    private const val ENTRY = "entry.json"
    private const val MAX_INDEX = 400L * 1024 * 1024

    fun env(context: Context, store: FdStore = FdStore(context)): FdEnv = FdEnv(
        FdroidIndex.localesOf(Locale.getDefault()), android.os.Build.VERSION.SDK_INT, android.os.Build.SUPPORTED_ABIS.toSet(), store.on(FdOption.AllLanguages),
    )

    /** The catalog was read with another language of the phone, or another choice about languages, than the ones now (F35). */
    fun staleLanguage(context: Context, store: FdStore = FdStore(context)): Boolean {
        val kept = store.catalogLocale
        return kept.isNotEmpty() && kept != FdStore.signature(env(context, store).locales, store.on(FdOption.AllLanguages))
    }

    /** The user asked to stop the fetch of the catalog (F431): the copy ends at the next step and the part kept goes on later; a reading half done is rolled back. */
    @Volatile var stopRequested = false

    private fun dir(context: Context) = File(context.cacheDir, "fdroid").apply { mkdirs() }

    /** Blocking, off the main thread. Brings the catalog of [repo] up to date; with [force] also when the signed entry says nothing changed (F32). */
    fun refresh(context: Context, repo: FdRepo, force: Boolean = false, onProgress: (done: Long, total: Long) -> Unit = { _, _ -> }): FdOutcome {
        val db = FdDb.of(context)
        val store = FdStore(context)
        val before = Process.getThreadPriority(Process.myTid())
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        val began = System.currentTimeMillis()
        stopRequested = false
        return try {
            FdNet.retry { run(context, db, store, repo, force, onProgress) }.also { FdDiag.time("fetch", System.currentTimeMillis() - began) }
        } catch (e: Stopped) {
            FdOutcome(false, error = FdError.None, detail = "stopped")
        } catch (e: Exception) {
            val kind = FdNet.classify(e, context)
            val detail = if (e is FdFailure && e.message != kind.name) e.message.orEmpty() else ""
            db.setError(repo.id, if (detail.isEmpty()) kind.name else "${kind.name}:$detail")
            FdOutcome(false, error = kind, detail = detail)
        } finally {
            Process.setThreadPriority(before)
        }
    }

    /** Every enabled repository, one after the other; the first failure is the one returned, the others are still tried. */
    fun refreshAll(context: Context, force: Boolean = false, onProgress: (FdRepo, Long, Long) -> Unit = { _, _, _ -> }): List<Pair<FdRepo, FdOutcome>> =
        FdDb.of(context).repos().filter { it.enabled }.map { r -> r to refresh(context, r, force) { d, t -> onProgress(r, d, t) } }

    private fun run(context: Context, db: FdDb, store: FdStore, repo: FdRepo, force: Boolean, onProgress: (Long, Long) -> Unit): FdOutcome {
        require(repo.url.startsWith("https://")) { "https only" }
        val proxy = FdNet.proxyOf(store)
        val hosts = FdNet.hostsOf(repo)
        val bases = listOf(repo.url) + repo.mirrors
        val env = env(context, store)
        val tmp = dir(context)

        // 1. The signed entry: what the current index is.
        val jar = File(tmp, "entry-${repo.id}.jar")
        val maxAge = try {
            FdNet.download(bases.map { "$it/entry.jar" }, hosts, proxy, jar, null, 0, 1L shl 20, resume = false)
        } catch (e: FdFailure) {
            if (e.kind == FdError.Http && e.message == "404") return runV1(context, db, store, repo, env, bases, hosts, proxy, onProgress)
            throw e
        }
        val signed = FdNet.verify(jar, setOf(ENTRY), 1L shl 20)
        jar.delete()
        trust(db, repo, signed.fingerprint)
        val entry = JSONObject(String(signed.files[ENTRY] ?: throw FdFailure(FdError.Format, "no entry"), Charsets.UTF_8))
        val index = entry.optJSONObject("index") ?: throw FdFailure(FdError.Format, "no index")
        val sha = index.optString("sha256").lowercase()
        val size = index.optLong("size")
        val stamp = entry.optLong("timestamp")
        val name = index.optString("name").takeIf { it.startsWith("/") && !it.contains("..") } ?: throw FdFailure(FdError.Format, "name")
        if (sha.length != 64) throw FdFailure(FdError.Format, "sha")
        if (maxAge > 0) store.nextCheck = System.currentTimeMillis() + maxAge * 1000

        // 2. Nothing new: the kept index is that one (F4). An index from the future, or older than the one already seen, is refused (F302, F303).
        val current = db.repo(repo.id) ?: repo
        FdGuard.checkStamp(stamp, current.stamp, System.currentTimeMillis()).let { if (it != FdError.None) throw FdFailure(it, stamp.toString()) }
        if (!force && current.sha == sha && current.apps > 0 && !staleLanguage(context, store)) {
            db.touch(repo.id, System.currentTimeMillis())
            return FdOutcome(false, current.apps)
        }

        // 3. The index, carried on after a break, and checked.
        tmp.listFiles { f -> f.name.startsWith("index-${repo.id}-") && !f.name.contains(sha.take(12)) }?.forEach { it.delete() }
        val part = File(tmp, "index-${repo.id}-${sha.take(12)}.json")
        FdNet.download(bases.map { it + name }, hosts, proxy, part, sha, size, MAX_INDEX, resume = true) { d, t -> if (stopRequested) throw Stopped(); onProgress(d, t) }

        // 4. Read into the database: all or nothing.
        val reading = System.currentTimeMillis()
        val info = try {
            var count = 0
            db.ingest(repo.id, FdRepoInfo(maxAgeDays = entry.optInt("maxAge", 14), sha = sha, stamp = stamp)) { add ->
                InputStreamReader(part.inputStream().buffered(64 * 1024), Charsets.UTF_8).use { r -> FdroidIndex.parse(r, env) { if (stopRequested) throw Stopped(); count++; add(it) } }
                    .also { if (count == 0) throw FdFailure(FdError.Format, "empty") }
            }
        } catch (e: FdFailure) {
            throw e
        } catch (e: org.json.JSONException) {
            part.delete(); throw FdFailure(FdError.Corrupt, "json")
        } catch (e: java.io.EOFException) {
            part.delete(); throw FdFailure(FdError.Corrupt, "eof")
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: IllegalStateException) {
            part.delete(); throw FdFailure(FdError.Corrupt, "json")
        }
        part.delete()
        FdDiag.time("parse", System.currentTimeMillis() - reading)
        saveLabels(db, repo.id, info)
        store.catalogLocale = FdStore.signature(env.locales, env.allLanguages)
        return FdOutcome(true, db.repo(repo.id)?.apps ?: 0)
    }

    /** The repositories that have no v2 index: the signed `index-v1.jar` (F17). */
    private fun runV1(
        context: Context, db: FdDb, store: FdStore, repo: FdRepo, env: FdEnv, bases: List<String>, hosts: Set<String>, proxy: java.net.Proxy?, onProgress: (Long, Long) -> Unit,
    ): FdOutcome {
        val jar = File(dir(context), "index-v1-${repo.id}.jar")
        FdNet.download(bases.map { "$it/index-v1.jar" }, hosts, proxy, jar, null, 0, FdroidIndex.V1_MAX, resume = false, onProgress = onProgress)
        val signed = FdNet.verify(jar, setOf("index-v1.json"), FdroidIndex.V1_MAX)
        jar.delete()
        trust(db, repo, signed.fingerprint)
        val text = String(signed.files["index-v1.json"] ?: throw FdFailure(FdError.Format, "no index"), Charsets.UTF_8)
        var count = 0
        val info = try {
            db.ingest(repo.id, FdRepoInfo(sha = FdNet.hex(java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray())), format = 1)) { add ->
                FdroidIndex.parseV1(text, env) { count++; add(it) }.also { if (count == 0) throw FdFailure(FdError.Format, "empty") }
            }
        } catch (e: org.json.JSONException) {
            throw FdFailure(FdError.Corrupt, "json")
        }
        saveLabels(db, repo.id, info)
        store.catalogLocale = FdStore.signature(env.locales, env.allLanguages)
        return FdOutcome(true, count)
    }

    /** The key that signed the index must be the one trusted for this repository; a repository with none yet is pinned to the first it shows (F2). */
    private fun trust(db: FdDb, repo: FdRepo, fingerprint: String) {
        if (repo.fingerprint.isEmpty()) db.pin(repo.id, fingerprint)
        else if (!repo.fingerprint.equals(fingerprint, true)) throw FdFailure(FdError.Fingerprint, fingerprint)
    }

    private fun saveLabels(db: FdDb, id: Long, info: FdRepoInfo) {
        db.setMeta("cats_$id", JSONObject(info.categories as Map<*, *>).toString())
        db.setMeta("anti_$id", JSONObject(info.antiFeatures as Map<*, *>).toString())
        db.setMeta("antid_$id", JSONObject(info.antiDescriptions as Map<*, *>).toString())
    }

    /** What the signed entry of the server says now: the time of the index and how many packages it has (F490). Nothing is kept; the catalog is not touched. */
    class Peek(val stamp: Long, val apps: Int)

    fun peek(context: Context, repo: FdRepo): Peek {
        val store = FdStore(context)
        val jar = File(dir(context), "peek-${repo.id}.jar")
        try {
            FdNet.download((listOf(repo.url) + repo.mirrors).map { "$it/entry.jar" }, FdNet.hostsOf(repo), FdNet.proxyOf(store), jar, null, 0, 1L shl 20, resume = false)
            val signed = FdNet.verify(jar, setOf(ENTRY), 1L shl 20)
            if (repo.fingerprint.isNotEmpty() && !repo.fingerprint.equals(signed.fingerprint, true)) throw FdFailure(FdError.Fingerprint, signed.fingerprint)
            val entry = JSONObject(String(signed.files[ENTRY] ?: throw FdFailure(FdError.Format, "no entry"), Charsets.UTF_8))
            return Peek(entry.optLong("timestamp"), entry.optJSONObject("index")?.optInt("numPackages") ?: 0)
        } finally {
            jar.delete()
        }
    }

    /** A download that the user stopped: raised from the progress callback so the blocking copy ends at once. */
    class Stopped : RuntimeException()

    /**
     * Downloads the APK of [app] to [target], checking its hash; returns how it ended. [onProgress] gets the bytes done and the bytes in all. With
     * [resume] a part that is there is carried on; it is kept when the network broke it (F187) and thrown away when it was wrong. [stopped] is asked
     * on every step: true ends the copy without deleting the part (a pause) — the caller deletes it for a cancel.
     */
    fun downloadApk(context: Context, app: FdApp, target: File, maxBytes: Long, resume: Boolean = true, stopped: () -> Boolean = { false }, limitBps: Long = 0, onProgress: (Long, Long) -> Unit): FdOutcome {
        val db = FdDb.of(context)
        val repo = db.repo(app.repo) ?: return FdOutcome(false, error = FdError.Other)
        val urls = (listOf(repo.url) + repo.mirrors).map { it + app.apk }
        return try {
            FdNet.retry { FdNet.download(urls, FdNet.hostsOf(repo), FdNet.proxyOf(FdStore(context)), target, app.sha256, app.size, maxBytes, resume = resume, limitBps = limitBps) { d, t -> if (stopped()) throw Stopped(); onProgress(d, t) } }
            // An APK is a zip (F305): anything else, even with a hash the index gave, is not put on the phone.
            if (!FdGuard.isZip(target.inputStream().use { i -> ByteArray(4).also { i.read(it) } })) { target.delete(); return FdOutcome(false, error = FdError.Corrupt, detail = "type") }
            FdOutcome(true)
        } catch (e: Stopped) {
            FdOutcome(false, error = FdError.Other, detail = "stopped")
        } catch (e: Exception) {
            val kind = FdNet.classify(e, context)
            // What the network broke can be carried on; a file that is wrong, or that may not be had, is not kept.
            if (kind != FdError.Offline && kind != FdError.Slow && kind != FdError.Dns && kind != FdError.Other && kind != FdError.Http) target.delete()
            FdOutcome(false, error = kind, detail = e.message.orEmpty())
        }
    }
}
