package com.metrowin.launcher.fdroid

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

/** What the parser hands over for one app: the line of the list, its releases and the words that are only searched. */
class FdParsed(val app: FdApp, val versions: List<FdVersion>, val body: String)

/**
 * The one store of the catalog (F8): a SQLite file with a table of apps, one of releases, one of repositories and a full-text index. The
 * lists, the filters, the search and the pages of the app all read from here; the index of a repository is written in one transaction,
 * so a fetch that breaks half way leaves the catalog as it was. Kept in `noBackupFilesDir`: it is a copy of the web and is fetched again.
 * [path] null is a database in memory, for the tests.
 */
class FdDb(context: Context, path: String? = File(context.noBackupFilesDir, "fdroid.db").path) : SQLiteOpenHelper(context, path, null, VERSION) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(false)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE repo(id INTEGER PRIMARY KEY, name TEXT, url TEXT UNIQUE, fingerprint TEXT, enabled INTEGER, prio INTEGER, builtin INTEGER, " +
                "stamp INTEGER DEFAULT 0, fetched INTEGER DEFAULT 0, error TEXT DEFAULT '', apps INTEGER DEFAULT 0, maxage INTEGER DEFAULT 14, " +
                "mirrors TEXT DEFAULT '', sha TEXT DEFAULT '', format INTEGER DEFAULT 2)",
        )
        createCatalog(db)
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        // The repositories that come with the launcher: only the main one is on; the keys are the ones their servers sign with.
        listOf(
            Triple("F-Droid", "https://f-droid.org/repo", MAIN_KEY) to true,
            Triple("F-Droid Archive", "https://f-droid.org/archive", MAIN_KEY) to false,
            Triple("IzzyOnDroid", "https://apt.izzysoft.de/fdroid/repo", "3bf0d6abfeae2f401707b6d966be743bf0eee49c2561b9ba39073711f628937a") to false,
            Triple("Guardian Project", "https://guardianproject.info/fdroid/repo", "b7c2eefd8dac7806af67dfcd92eb18126bc08312a7f2d6f3862e46013c7a6135") to false,
        ).forEachIndexed { i, (r, on) ->
            db.insert("repo", null, ContentValues().apply {
                put("id", i + 1); put("name", r.first); put("url", r.second); put("fingerprint", r.third); put("enabled", if (on) 1 else 0); put("prio", i); put("builtin", 1)
            })
        }
    }

    private fun createCatalog(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE app(k INTEGER PRIMARY KEY, id TEXT, repo INTEGER, name TEXT, nname TEXT, nauth TEXT, summary TEXT, description TEXT, icon TEXT, " +
                "cats TEXT, added INTEGER, updated INTEGER, license TEXT, author TEXT, web TEXT, source TEXT, issues TEXT, changelog TEXT, donate TEXT, " +
                "vname TEXT, vcode INTEGER, apk TEXT, sha TEXT, size INTEGER, minsdk INTEGER, anti TEXT, perms TEXT, compat TEXT, localized INTEGER, " +
                "whatsnew TEXT, top INTEGER DEFAULT 0$APP_V2)",
        )
        db.execSQL("CREATE INDEX app_id ON app(id)")
        db.execSQL("CREATE INDEX app_top ON app(top)")
        db.execSQL(
            "CREATE TABLE ver(repo INTEGER, id TEXT, code INTEGER, name TEXT, apk TEXT, sha TEXT, size INTEGER, minsdk INTEGER, added INTEGER, beta INTEGER, " +
                "anti TEXT, compat TEXT, whatsnew TEXT$VER_V2, PRIMARY KEY(repo, id, code))",
        )
        db.execSQL("CREATE VIRTUAL TABLE fts USING fts4(name, summary, id, author, body, tokenize=unicode61)")
    }

    // Version 2 only adds columns: the catalog kept is still good (the new facts are empty in it), and the indexes are marked as not read
    // with them, so the next update, which asks first on a network that costs, reads them again (see [needsReread]). Anything older is fetched again.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 1) {
            APP_V2_COLUMNS.forEach { (c, t) -> db.execSQL("ALTER TABLE app ADD COLUMN $c $t") }
            VER_V2_COLUMNS.forEach { (c, t) -> db.execSQL("ALTER TABLE ver ADD COLUMN $c $t") }
            db.execSQL("UPDATE repo SET sha='' WHERE apps>0")
            return
        }
        listOf("fts", "ver", "app").forEach { db.execSQL("DROP TABLE IF EXISTS $it") }
        createCatalog(db)
        db.execSQL("UPDATE repo SET stamp=0, sha='', apps=0")
    }

    /** The catalog kept was read before the page of an app had its facts (version 2): reading it again fills them in. */
    fun needsReread(): Boolean = readableDatabase.rawQuery("SELECT 1 FROM repo WHERE enabled=1 AND apps>0 AND sha='' LIMIT 1", null).use { it.moveToFirst() }

    // ---- repositories ----

    private fun repo(c: Cursor) = FdRepo(
        c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) == 1, c.getInt(5), c.getInt(6) == 1, c.getLong(7), c.getLong(8),
        c.getString(9).orEmpty(), c.getInt(10), c.getInt(11), c.getString(12).orEmpty().split(' ').filter { it.isNotEmpty() }, c.getString(13).orEmpty(), c.getInt(14),
    )

    private val repoCols = "id, name, url, fingerprint, enabled, prio, builtin, stamp, fetched, error, apps, maxage, mirrors, sha, format"

    fun repos(): List<FdRepo> = readableDatabase.rawQuery("SELECT $repoCols FROM repo ORDER BY prio, id", null).use { c -> List(c.count) { c.moveToPosition(it); repo(c) } }

    fun repo(id: Long): FdRepo? = repos().firstOrNull { it.id == id }

    /** A repository of the user's. Its key is [fingerprint] when given, else the one it shows the first time (see [pin]). */
    fun addRepo(name: String, url: String, fingerprint: String): Long = writableDatabase.insertOrThrow("repo", null, ContentValues().apply {
        put("name", name); put("url", url.trimEnd('/')); put("fingerprint", fingerprint.lowercase()); put("enabled", 1); put("builtin", 0)
        put("prio", (repos().maxOfOrNull { it.priority } ?: 0) + 1)
    })

    fun setEnabled(id: Long, on: Boolean) { writableDatabase.execSQL("UPDATE repo SET enabled=? WHERE id=?", arrayOf<Any?>(if (on) 1 else 0, id)); resolve() }

    /** Moves a repository one place up (towards the first) or down in the order that settles which one wins for an app in two of them (F14). */
    fun move(id: Long, up: Boolean) {
        val list = repos().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return
        list[i] = list[j].also { list[j] = list[i] }
        writableDatabase.inTransaction { list.forEachIndexed { p, r -> execSQL("UPDATE repo SET prio=? WHERE id=?", arrayOf<Any?>(p, r.id)) } }
        resolve()
    }

    fun removeRepo(id: Long) {
        val r = repo(id) ?: return
        if (r.builtin) return
        writableDatabase.inTransaction { wipe(this, id); execSQL("DELETE FROM repo WHERE id=?", arrayOf<Any?>(id)) }
        resolve()
    }

    fun pin(id: Long, fingerprint: String) = writableDatabase.execSQL("UPDATE repo SET fingerprint=? WHERE id=?", arrayOf<Any?>(fingerprint.lowercase(), id))

    fun setError(id: Long, text: String) = writableDatabase.execSQL("UPDATE repo SET error=? WHERE id=?", arrayOf<Any?>(text, id))

    fun touch(id: Long, now: Long) = writableDatabase.execSQL("UPDATE repo SET fetched=?, error='' WHERE id=?", arrayOf<Any?>(now, id))

    // ---- the catalog ----

    private fun wipe(db: SQLiteDatabase, repoId: Long) {
        db.execSQL("DELETE FROM fts WHERE docid IN (SELECT k FROM app WHERE repo=?)", arrayOf<Any?>(repoId))
        db.execSQL("DELETE FROM app WHERE repo=?", arrayOf<Any?>(repoId))
        db.execSQL("DELETE FROM ver WHERE repo=?", arrayOf<Any?>(repoId))
    }

    /**
     * Replaces what is kept of repository [repoId] by what [block] adds, all or nothing: when [block] throws, the catalog is as it was.
     * [info] says what the index itself says (its time, its hash, its mirrors).
     */
    fun ingest(repoId: Long, info: FdRepoInfo, block: (add: (FdParsed) -> Unit) -> FdRepoInfo): FdRepoInfo {
        val db = writableDatabase
        var count = 0
        var read = FdRepoInfo()
        db.beginTransaction()
        try {
            wipe(db, repoId)
            read = block { p ->
                val a = p.app
                val k = db.insert("app", null, ContentValues().apply {
                    put("id", a.id); put("repo", repoId); put("name", a.name); put("nname", FdText.fold(a.name)); put("nauth", FdText.fold(a.author))
                    put("summary", a.summary); put("description", a.description); put("icon", a.icon); put("cats", a.categories.joinToString("|", "|", "|"))
                    put("added", a.added); put("updated", a.updated); put("license", a.license); put("author", a.author); put("web", a.web)
                    put("source", a.source); put("issues", a.issues); put("changelog", a.changelog); put("donate", a.donate)
                    put("vname", a.versionName); put("vcode", a.versionCode); put("apk", a.apk); put("sha", a.sha256); put("size", a.size)
                    put("minsdk", a.minSdk); put("anti", pipes(a.anti)); put("perms", pipes(a.permissions)); put("compat", a.compat)
                    put("localized", if (a.localized) 1 else 0); put("whatsnew", a.whatsNew)
                    put("shots", a.shots.joinToString("\n")); put("feature", a.feature); put("translation", a.translation); put("langs", pipes(a.langs)); put("target", a.target)
                    put("signer", a.signer); put("abis", pipes(a.abis)); put("beta", if (a.beta) 1 else 0); put("antitxt", a.antiText.entries.joinToString("\n") { it.key + "\t" + it.value.replace('\n', ' ') })
                })
                db.insert("fts", null, ContentValues().apply {
                    put("docid", k); put("name", FdText.fold(a.name)); put("summary", FdText.fold(a.summary)); put("id", FdText.fold(a.id))
                    put("author", FdText.fold(a.author)); put("body", FdText.fold(p.body))
                })
                p.versions.forEach { v ->
                    db.insertWithOnConflict("ver", null, ContentValues().apply {
                        put("repo", repoId); put("id", a.id); put("code", v.code); put("name", v.name); put("apk", v.apk); put("sha", v.sha256); put("size", v.size)
                        put("minsdk", v.minSdk); put("added", v.added); put("beta", if (v.beta) 1 else 0); put("anti", pipes(v.anti)); put("compat", v.compat)
                        put("whatsnew", v.whatsNew); put("target", v.target); put("signer", v.signer); put("abis", pipes(v.abis)); put("perms", pipes(v.permissions))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                count++
            }
            db.execSQL(
                "UPDATE repo SET stamp=?, fetched=?, error='', apps=?, maxage=?, mirrors=?, sha=?, format=?, name=CASE WHEN builtin=1 OR ?='' THEN name ELSE ? END WHERE id=?",
                arrayOf<Any?>(info.stamp, System.currentTimeMillis(), count, info.maxAgeDays, read.mirrors.joinToString(" "), info.sha, maxOf(read.format, info.format), read.name, read.name, repoId),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        resolve()
        return FdRepoInfo(read.name, info.stamp, info.sha, info.maxAgeDays, read.mirrors, read.format, read.categories, read.antiFeatures, read.antiDescriptions)
    }

    private fun pipes(list: List<String>) = if (list.isEmpty()) "" else list.joinToString("|", "|", "|")

    /** Of an app in several repositories, the one of the first enabled repository is the one the lists show (F14, F15). */
    fun resolve() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE app SET top=0")
            db.execSQL(
                "UPDATE app SET top=1 WHERE k IN (SELECT a.k FROM app a JOIN repo r ON r.id=a.repo WHERE r.enabled=1 AND NOT EXISTS (" +
                    "SELECT 1 FROM app b JOIN repo s ON s.id=b.repo WHERE b.id=a.id AND s.enabled=1 AND (s.prio<r.prio OR (s.prio=r.prio AND s.id<r.id))))",
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Throws the whole catalog away (the repositories stay) (F33). */
    fun clear() {
        writableDatabase.inTransaction {
            execSQL("DELETE FROM fts"); execSQL("DELETE FROM app"); execSQL("DELETE FROM ver")
            execSQL("UPDATE repo SET stamp=0, sha='', apps=0, error=''")
        }
    }

    fun meta(key: String): String? = readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(key: String, value: String) { writableDatabase.execSQL("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", arrayOf<Any?>(key, value)) }

    /** The names of the categories (`cats`) or of the anti-features (`anti`) in the language the catalog was read in; the first repository's word wins. */
    fun labels(kind: String): Map<String, String> = repos().reversed().fold(emptyMap()) { acc, r ->
        acc + runCatching { org.json.JSONObject(meta("${kind}_${r.id}") ?: "{}").let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }.getOrDefault(emptyMap())
    }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM app WHERE top=1", null).use { it.moveToFirst(); it.getInt(0) }

    fun hasCatalog() = readableDatabase.rawQuery("SELECT 1 FROM app LIMIT 1", null).use { it.moveToFirst() }

    // ---- reading ----

    private val listCols = "a.id, a.repo, a.name, a.summary, a.icon, a.cats, a.updated, a.vname, a.vcode, a.apk, a.sha, a.size, a.perms, a.added, a.license, " +
        "a.author, a.anti, a.minsdk, a.compat, a.localized, r.name, r.url, substr(a.whatsnew, 1, 140)"

    private fun listRow(c: Cursor) = FdApp(
        id = c.getString(0), repo = c.getLong(1), name = c.getString(2), summary = c.getString(3).orEmpty(), icon = c.getString(4).orEmpty(),
        categories = split(c.getString(5)), updated = c.getLong(6), versionName = c.getString(7).orEmpty(), versionCode = c.getLong(8), apk = c.getString(9).orEmpty(),
        sha256 = c.getString(10).orEmpty(), size = c.getLong(11), permissions = split(c.getString(12)), added = c.getLong(13), license = c.getString(14).orEmpty(),
        author = c.getString(15).orEmpty(), anti = split(c.getString(16)), minSdk = c.getInt(17), compat = c.getString(18).orEmpty(), localized = c.getInt(19) == 1,
        repoName = c.getString(20).orEmpty(), base = c.getString(21).orEmpty(), whatsNew = c.getString(22).orEmpty(),
    )

    private fun split(text: String?) = text.orEmpty().split('|').filter { it.isNotEmpty() }

    /** What the lists may be narrowed by besides the filter: the typing, the phone (for the dates) and the options. */
    class Request(
        val query: FdQuery? = null,
        val filter: FdFilter = FdFilter(),
        val sort: FdSort = FdSort.Name,
        val reverse: Boolean = false,
        /** Look in the long texts too (F84). */
        val deep: Boolean = true,
        val incompatible: Boolean = false,
        val iconOnly: Boolean = false,
        val now: Long = System.currentTimeMillis(),
    )

    /** The apps of the catalog that fit [r], in order. Installed or not is not known here: that is the phone's, see [FdFilter.state]. */
    fun list(r: Request): List<FdApp> {
        val q = r.query?.takeUnless { it.empty && it.categories.isEmpty() }
        var out = select(r, q)
        // Nothing, or very little, for a word with a typing mistake: names a mistake or two away.
        if (q != null && q.terms.isNotEmpty() && out.size < FEW) {
            val ids = FdRank.fuzzy(q.terms, names())
            if (ids.isNotEmpty()) out = (out + select(r, FdQuery(emptyList(), q.exclude, q.phrases, q.pkg, q.author, q.categories), ids)).distinctBy { it.id }
        }
        if (q != null && r.sort == FdSort.Relevance) {
            val scored = out.map { it to FdRank.score(it, q) }
            out = scored.sortedWith(compareByDescending<Pair<FdApp, Int>> { it.second }.thenByDescending { it.first.updated }).map { it.first }
        }
        return if (r.reverse) out.reversed() else out
    }

    private fun select(r: Request, q: FdQuery?, only: List<String>? = null): List<FdApp> {
        val where = StringBuilder("a.top=1")
        val args = ArrayList<String>()
        if (!r.incompatible) where.append(" AND a.compat=''")
        if (r.iconOnly) where.append(" AND a.icon<>''")
        if (only != null) where.append(" AND a.id IN (").append(only.joinToString(",") { "'" + it.replace("'", "''") + "'" }).append(")")
        textWhere(q, r.deep, where, args)
        filterWhere(r.filter, q?.categories.orEmpty(), r.now, where, args)
        val order = when (r.sort) {
            FdSort.Name, FdSort.Relevance -> "a.nname"
            FdSort.Updated -> "a.updated DESC"
            FdSort.Added -> "a.added DESC"
            FdSort.Size -> "a.size DESC"
        }
        val sql = "SELECT $listCols FROM app a JOIN repo r ON r.id=a.repo WHERE $where ORDER BY $order, a.id"
        return readableDatabase.rawQuery(sql, args.toTypedArray()).use { c -> List(c.count) { c.moveToPosition(it); listRow(c) } }
    }

    private fun textWhere(q: FdQuery?, deep: Boolean, where: StringBuilder, args: MutableList<String>) {
        if (q == null) return
        for (term in q.terms) {
            val alts = FdSynonyms.expand(term).filter { it.isNotEmpty() }
            where.append(" AND (")
            alts.forEachIndexed { i, t ->
                if (i > 0) where.append(" OR ")
                where.append("instr(a.nname, ?)>0 OR instr(a.id, ?)>0 OR instr(a.nauth, ?)>0 OR a.k IN (SELECT docid FROM fts WHERE fts MATCH ?)")
                args += listOf(t, t, t, (if (deep) "" else "summary:") + ftsWord(t) + "*")
            }
            where.append(")")
        }
        for (phrase in q.phrases) {
            where.append(" AND (instr(a.nname, ?)>0 OR a.k IN (SELECT docid FROM fts WHERE fts MATCH ?))")
            args += listOf(phrase, "\"" + FdText.words(phrase).joinToString(" ") + "\"")
        }
        for (x in q.exclude) {
            where.append(" AND NOT (instr(a.nname, ?)>0 OR instr(a.id, ?)>0 OR a.k IN (SELECT docid FROM fts WHERE fts MATCH ?))")
            args += listOf(x, x, (if (deep) "" else "summary:") + ftsWord(x) + "*")
        }
        if (q.pkg.isNotEmpty()) { where.append(" AND instr(a.id, ?)>0"); args += q.pkg }
        if (q.author.isNotEmpty()) { where.append(" AND instr(a.nauth, ?)>0"); args += q.author }
    }

    /** A word as the full-text index writes it: letters and digits only, so nothing in it is syntax. */
    private fun ftsWord(t: String) = t.filter { it.isLetterOrDigit() }.ifEmpty { "_" }

    private fun filterWhere(f: FdFilter, extraCategories: Set<String>, now: Long, where: StringBuilder, args: MutableList<String>) {
        val cats = f.categories + extraCategories
        if (cats.isNotEmpty()) {
            where.append(" AND (").append(cats.joinToString(" OR ") { "instr(a.cats, ?)>0" }).append(")")
            cats.forEach { args += "|$it|" }
        }
        if (f.licenses.isNotEmpty()) {
            where.append(" AND (").append(f.licenses.joinToString(" OR ") { "a.license=? OR a.license LIKE ?" }).append(")")
            f.licenses.forEach { args += it; args += "$it-%" }
        }
        if (f.onlyFree) where.append(" AND a.anti=''")
        f.noAnti.forEach { where.append(" AND instr(a.anti, ?)=0"); args += "|$it|" }
        fun without(names: Set<String>) = names.forEach { where.append(" AND instr(a.perms, ?)=0"); args += "|$it|" }
        if (f.noInternet) without(FdPermissions.network)
        if (f.noLocation) without(FdPermissions.location)
        if (f.noContacts) without(FdPermissions.contacts)
        if (f.maxSizeMb > 0) where.append(" AND a.size<=").append(f.maxSizeMb.toLong() * 1024 * 1024)
        val day = 86_400_000L
        when (f.age) {
            FdAge.Any -> Unit
            FdAge.Stale -> where.append(" AND a.updated<").append(now - f.age.days * day)
            else -> where.append(" AND a.updated>=").append(now - f.age.days * day)
        }
        if (f.sdkUpTo > 0) where.append(" AND a.minsdk<=").append(f.sdkUpTo)
        if (f.sdkFrom > 0) where.append(" AND a.minsdk>=").append(f.sdkFrom)
        if (f.localized) where.append(" AND a.localized=1")
    }

    /** The name of the app added last to the catalog that this phone can run, or null (F361). */
    fun newest(): String? = readableDatabase.rawQuery("SELECT name FROM app WHERE top=1 AND compat='' ORDER BY added DESC LIMIT 1", null).use { if (it.moveToFirst()) it.getString(0) else null }

    /** The key the catalog gives for each of [ids], for the ones that have one (F323). */
    fun signers(ids: Collection<String>): Map<String, String> = buildMap {
        ids.chunked(400).forEach { part ->
            readableDatabase.rawQuery("SELECT id, signer FROM app WHERE top=1 AND signer<>'' AND id IN (${part.joinToString(",") { "?" }})", part.toTypedArray()).use { c -> while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }
    }

    /** The package of every app of the catalog (F491). */
    fun ids(): Set<String> = readableDatabase.rawQuery("SELECT DISTINCT id FROM app WHERE top=1", null).use { c -> HashSet<String>(c.count * 2).also { while (c.moveToNext()) it.add(c.getString(0)) } }

    /** The id and the folded name of every app, for the search that forgives a mistake. */
    fun names(): List<Pair<String, String>> = readableDatabase.rawQuery("SELECT id, nname FROM app WHERE top=1", null).use { c -> List(c.count) { c.moveToPosition(it); c.getString(0) to c.getString(1) } }

    /** Names that begin with [prefix] (folded), for the hints while typing (F46). */
    fun suggest(prefix: String, limit: Int = 6): List<String> {
        val p = FdText.fold(prefix.trim())
        if (p.length < FdQuery.MIN) return emptyList()
        return readableDatabase.rawQuery("SELECT name FROM app WHERE top=1 AND compat='' AND instr(nname, ?)=1 ORDER BY updated DESC LIMIT $limit", arrayOf(p))
            .use { c -> List(c.count) { c.moveToPosition(it); c.getString(0) } }
    }

    /** One app with all its texts, or null. */
    fun get(id: String): FdApp? = readableDatabase.rawQuery(
        "SELECT $listCols, a.description, a.web, a.source, a.issues, a.changelog, a.donate, a.whatsnew, a.shots, a.feature, a.translation, a.langs, a.target, a.signer, a.abis, a.beta, a.antitxt " +
            "FROM app a JOIN repo r ON r.id=a.repo WHERE a.top=1 AND a.id=?",
        arrayOf(id),
    ).use { c ->
        if (!c.moveToFirst()) return null
        val a = listRow(c)
        FdApp(
            a.id, a.name, a.summary, c.getString(23).orEmpty(), a.icon, a.categories, a.updated, a.versionName, a.versionCode, a.apk, a.sha256, a.size, a.permissions,
            a.added, a.license, a.author, a.anti, a.minSdk, a.compat, a.localized, a.repo, a.repoName, a.base,
            c.getString(24).orEmpty(), c.getString(25).orEmpty(), c.getString(26).orEmpty(), c.getString(27).orEmpty(), c.getString(28).orEmpty(), c.getString(29).orEmpty(),
            shots = c.getString(30).orEmpty().split('\n').filter { it.isNotEmpty() }, feature = c.getString(31).orEmpty(), translation = c.getString(32).orEmpty(),
            langs = split(c.getString(33)), target = c.getInt(34), signer = c.getString(35).orEmpty(), abis = split(c.getString(36)), beta = c.getInt(37) == 1,
            antiText = c.getString(38).orEmpty().split('\n').filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') },
        )
    }

    /** The releases kept of [id] in the repository the app is shown from, newest first (F29). */
    fun versions(id: String): List<FdVersion> = readableDatabase.rawQuery(
        "SELECT v.code, v.name, v.apk, v.sha, v.size, v.minsdk, v.added, v.beta, v.anti, v.compat, v.whatsnew, v.target, v.signer, v.abis, v.perms FROM ver v JOIN app a ON a.repo=v.repo AND a.id=v.id " +
            "WHERE a.top=1 AND v.id=? ORDER BY v.code DESC",
        arrayOf(id),
    ).use { c ->
        List(c.count) {
            c.moveToPosition(it)
            FdVersion(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getLong(4), c.getInt(5), c.getLong(6), c.getInt(7) == 1, split(c.getString(8)), c.getString(9).orEmpty(), c.getString(10).orEmpty(), c.getInt(11), c.getString(12).orEmpty(), split(c.getString(13)), split(c.getString(14)))
        }
    }

    /** A release this phone cannot run, newer than the one installed (F251). */
    class Blocked(val id: String, val name: String, val code: Long, val version: String, val minSdk: Int, val compat: String)

    /** For the installed packages [installed] (version code each): the newest stable release of each that is newer than the one on the phone and that the phone cannot run (F251, F268). */
    fun blocked(installed: Map<String, Long>): List<Blocked> {
        val out = HashMap<String, Blocked>()
        installed.keys.chunked(400).forEach { ids ->
            readableDatabase.rawQuery(
                "SELECT v.id, a.name, v.code, v.name, v.minsdk, v.compat FROM ver v JOIN app a ON a.repo=v.repo AND a.id=v.id WHERE a.top=1 AND v.beta=0 AND v.compat<>'' AND v.id IN (${ids.joinToString(",") { "?" }})",
                ids.toTypedArray(),
            ).use { c ->
                while (c.moveToNext()) {
                    val b = Blocked(c.getString(0), c.getString(1).orEmpty(), c.getLong(2), c.getString(3).orEmpty(), c.getInt(4), c.getString(5).orEmpty())
                    if (b.code > (installed[b.id] ?: Long.MAX_VALUE) && (out[b.id]?.code ?: 0L) < b.code) out[b.id] = b
                }
            }
        }
        return out.values.sortedBy { it.name.lowercase() }
    }

    /** The release in the catalog whose APK has this SHA-256: its package and version, or null (F224). */
    fun byHash(sha: String): Pair<FdApp, String>? = readableDatabase.rawQuery(
        "SELECT v.id, v.name, v.code FROM ver v WHERE v.sha=? LIMIT 1", arrayOf(sha.lowercase()),
    ).use { c -> if (c.moveToFirst()) get(c.getString(0))?.let { it to c.getString(1).orEmpty() } else null }

    /** More apps of the same author, then of the same categories, the freshest first (F142, F165). Not [app] itself. */
    fun related(app: FdApp, limit: Int = 12): Pair<List<FdApp>, List<FdApp>> {
        val own = if (app.author.isBlank()) emptyList() else list(Request(query = FdQuery(emptyList(), author = FdText.fold(app.author)), sort = FdSort.Updated)).filter { it.id != app.id && FdText.fold(it.author) == FdText.fold(app.author) }
        val same = if (app.categories.isEmpty()) emptyList() else list(Request(filter = FdFilter(categories = app.categories.take(2).toSet()), sort = FdSort.Updated)).filter { it.id != app.id && own.none { o -> o.id == it.id } }
        return own.take(limit) to FdSimilar.rank(app, same).take(limit)
    }

    /** The id of every category with how many apps are in it. */
    fun categoryCounts(r: Request = Request()): List<Pair<String, Int>> =
        list(Request(filter = r.filter.copy(categories = emptySet()), incompatible = r.incompatible, iconOnly = r.iconOnly, now = r.now)).flatMap { it.categories }
            .groupingBy { it }.eachCount().toList()

    /** The licences present, as families ("GPL", "MIT") with how many apps, most common first (F49). */
    fun licenseFamilies(): List<Pair<String, Int>> = readableDatabase.rawQuery("SELECT license, COUNT(*) FROM app WHERE top=1 AND license<>'' GROUP BY license", null).use { c ->
        List(c.count) { c.moveToPosition(it); c.getString(0).substringBefore('-') to c.getInt(1) }
    }.groupBy({ it.first }, { it.second }).map { it.key to it.value.sum() }.sortedByDescending { it.second }

    /** The size of the file on the disk, in bytes (F33). */
    fun fileSize(): Long = databaseName?.let { File(it).length() + File("$it-wal").length() } ?: 0L

    companion object {
        const val VERSION = 2
        private val APP_V2_COLUMNS = listOf("shots" to "TEXT", "feature" to "TEXT", "translation" to "TEXT", "langs" to "TEXT", "target" to "INTEGER", "signer" to "TEXT", "abis" to "TEXT", "beta" to "INTEGER", "antitxt" to "TEXT")
        private val VER_V2_COLUMNS = listOf("target" to "INTEGER", "signer" to "TEXT", "abis" to "TEXT", "perms" to "TEXT")
        private val APP_V2 = APP_V2_COLUMNS.joinToString("") { ", ${it.first} ${it.second}" }
        private val VER_V2 = VER_V2_COLUMNS.joinToString("") { ", ${it.first} ${it.second}" }
        const val FEW = 3
        const val MAIN_KEY = "43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab"

        @Volatile private var shared: FdDb? = null

        fun of(context: Context): FdDb = shared ?: synchronized(this) { shared ?: FdDb(context.applicationContext).also { shared = it } }
    }
}

/** What an index says about its repository. */
class FdRepoInfo(
    val name: String = "",
    val stamp: Long = 0,
    val sha: String = "",
    val maxAgeDays: Int = 14,
    val mirrors: List<String> = emptyList(),
    val format: Int = 2,
    /** The names of the categories and of the anti-features in the language of the phone, by id. */
    val categories: Map<String, String> = emptyMap(),
    val antiFeatures: Map<String, String> = emptyMap(),
    /** What the repository says of each anti-feature, by id, in the language of the phone (F140). */
    val antiDescriptions: Map<String, String> = emptyMap(),
)

private inline fun SQLiteDatabase.inTransaction(block: SQLiteDatabase.() -> Unit) {
    beginTransaction()
    try { block(); setTransactionSuccessful() } finally { endTransaction() }
}
