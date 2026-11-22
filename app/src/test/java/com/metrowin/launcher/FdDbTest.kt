package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdAge
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdParsed
import com.metrowin.launcher.fdroid.FdQuery
import com.metrowin.launcher.fdroid.FdRepoInfo
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdVersion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The one store of the catalog: full-text search, filters, order, all-or-nothing writes, and which repository wins for an app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdDbTest {
    private lateinit var db: FdDb
    private val sha = "b".repeat(64)
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    @Before fun open() { db = FdDb(ApplicationProvider.getApplicationContext(), null) }

    @After fun close() { db.close() }

    private fun app(
        id: String, name: String, summary: String = "", description: String = "", cats: List<String> = listOf("Internet"), updated: Long = now, added: Long = 0,
        size: Long = 1_000_000, perms: List<String> = emptyList(), license: String = "GPL-3.0-or-later", anti: List<String> = emptyList(), minSdk: Int = 21,
        compat: String = "", author: String = "", localized: Boolean = true, code: Long = 1,
    ) = FdParsed(
        FdApp(id, name, summary, description, "/$id.png", cats, updated, "v$code", code, "/$id.apk", sha, size, perms, added, license, author, anti, minSdk, compat, localized),
        listOf(FdVersion(code, "v$code", "/$id.apk", sha, size, minSdk, added, false, anti, compat)), description,
    )

    private fun load(vararg apps: FdParsed, repo: Long = 1) = db.ingest(repo, FdRepoInfo(stamp = 5, sha = "s")) { add -> apps.forEach(add); FdRepoInfo() }

    private fun ids(q: String, filter: FdFilter = FdFilter(), sort: FdSort = FdSort.Relevance, deep: Boolean = true, cats: Map<String, String> = emptyMap()) =
        db.list(FdDb.Request(FdQuery.parse(q, cats), filter, sort, deep = deep, now = now)).map { it.id }

    private fun catalog() = load(
        app("org.mozilla.firefox", "Firefox", "Web browser", "A fast browser from Mozilla", listOf("Internet"), perms = listOf("INTERNET", "ACCESS_FINE_LOCATION"), license = "MPL-2.0", author = "Mozilla"),
        app("org.fossify.calendar", "Calendar", "Your agenda", "Events and reminders", listOf("Time"), perms = listOf("READ_CALENDAR"), size = 5_000_000, author = "Fossify"),
        app("com.example.retro", "Retro Snake", "A retro game", "Eat apples", listOf("Games"), anti = listOf("Ads"), license = "MIT", updated = now - 800 * day, size = 30_000_000, minSdk = 30),
        app("com.example.cafe", "Café Niño", "Coffee shop finder", "Find coffee with maps", listOf("Navigation"), perms = listOf("INTERNET", "READ_CONTACTS"), updated = now - 10 * day, localized = false),
        app("com.example.old", "Needs new Android", "x", cats = listOf("Games"), compat = "sdk", minSdk = 99),
    )

    @Test fun findsByNameSummaryPackageAuthorWithoutAccentsAndCapitals() {
        catalog()
        assertEquals(listOf("org.mozilla.firefox"), ids("FIREFOX"))
        assertEquals(listOf("org.mozilla.firefox"), ids("browser"))
        assertEquals(listOf("org.fossify.calendar"), ids("fossify"))
        assertEquals(listOf("com.example.cafe"), ids("cafe nino"))
        assertEquals(listOf("com.example.cafe"), ids("nino cafe"))
        assertEquals(listOf("com.example.cafe"), ids("café"))
    }

    @Test fun findsInTheLongTextUnlessAskedNotTo() {
        catalog()
        assertEquals(listOf("org.mozilla.firefox"), ids("mozilla fast"))
        assertEquals(listOf("com.example.retro"), ids("apples"))
        assertTrue(ids("apples", deep = false).isEmpty())
        // The summary is still searched.
        assertEquals(listOf("com.example.retro"), ids("retro game", deep = false))
    }

    @Test fun operators() {
        catalog()
        assertEquals(listOf("com.example.cafe"), ids("coffee -browser"))
        assertTrue("com.example.cafe" !in ids("example -coffee"))
        assertEquals(listOf("com.example.retro"), ids("\"retro game\""))
        assertEquals(listOf("com.example.retro"), ids("pkg:retro"))
        assertEquals(listOf("org.mozilla.firefox"), ids("by:mozilla"))
    }

    @Test fun aWordWithAMistakeStillFinds() {
        catalog()
        assertEquals(listOf("org.mozilla.firefox"), ids("firefx"))
        assertEquals(listOf("org.fossify.calendar"), ids("calnedar"))
    }

    @Test fun synonymsAcrossLanguages() {
        catalog()
        assertEquals(listOf("org.fossify.calendar"), ids("calendario"))
        assertEquals(listOf("org.mozilla.firefox"), ids("navigatore"))
    }

    @Test fun relevancePutsTheNameFirst() {
        load(app("a.one", "Maps for all", "x"), app("a.two", "Atlas", "offline maps"), app("a.three", "Maps"))
        assertEquals(listOf("a.three", "a.one", "a.two"), ids("maps"))
    }

    @Test fun aCategoryNamedInTheWordsFilters() {
        catalog()
        val cats = mapOf("Games" to "Giochi", "Time" to "Tempo")
        assertEquals(listOf("com.example.retro"), ids("giochi retro", cats = cats))
        assertEquals(listOf("com.example.retro"), ids("giochi", cats = cats))
    }

    @Test fun incompatibleAppsAreHiddenUnlessAsked() {
        catalog()
        assertEquals(4, db.list(FdDb.Request()).size)
        assertEquals(5, db.list(FdDb.Request(incompatible = true)).size)
        assertEquals("sdk", db.list(FdDb.Request(incompatible = true)).first { it.id == "com.example.old" }.compat)
    }

    @Test fun filters() {
        catalog()
        fun f(filter: FdFilter) = db.list(FdDb.Request(filter = filter, now = now)).map { it.id }.toSet()
        assertEquals(setOf("com.example.retro"), f(FdFilter(categories = setOf("Games"))))
        assertEquals(setOf("org.mozilla.firefox", "com.example.cafe"), f(FdFilter(categories = setOf("Internet", "Navigation"))))
        assertEquals(setOf("org.mozilla.firefox"), f(FdFilter(licenses = setOf("MPL"))))
        assertEquals(setOf("org.fossify.calendar", "com.example.cafe"), f(FdFilter(licenses = setOf("GPL"))))
        assertEquals(setOf("org.mozilla.firefox", "org.fossify.calendar", "com.example.cafe"), f(FdFilter(onlyFree = true)))
        assertEquals(setOf("org.mozilla.firefox", "org.fossify.calendar", "com.example.cafe"), f(FdFilter(noAnti = setOf("Ads"))))
        assertEquals(setOf("org.fossify.calendar", "com.example.retro"), f(FdFilter(noInternet = true)))
        assertEquals(setOf("org.fossify.calendar", "com.example.retro", "com.example.cafe"), f(FdFilter(noLocation = true)))
        assertEquals(setOf("org.mozilla.firefox", "org.fossify.calendar", "com.example.retro"), f(FdFilter(noContacts = true)))
        assertEquals(setOf("org.mozilla.firefox", "org.fossify.calendar", "com.example.cafe"), f(FdFilter(maxSizeMb = 10)))
        assertEquals(setOf("com.example.cafe"), f(FdFilter(age = FdAge.Month, localized = false).copy(age = FdAge.Month)).intersect(setOf("com.example.cafe")))
        assertEquals(setOf("com.example.retro"), f(FdFilter(age = FdAge.Stale)))
        assertEquals(setOf("com.example.retro"), f(FdFilter(sdkFrom = 30)))
        assertEquals(setOf("org.mozilla.firefox", "org.fossify.calendar", "com.example.retro"), f(FdFilter(localized = true)))
    }

    @Test fun sortsAndReverses() {
        catalog()
        fun order(sort: FdSort, reverse: Boolean = false) = db.list(FdDb.Request(sort = sort, reverse = reverse, now = now)).map { it.id }
        assertEquals("com.example.cafe", order(FdSort.Name).first())
        assertEquals("com.example.retro", order(FdSort.Size).first())
        assertEquals("com.example.retro", order(FdSort.Updated).last())
        assertEquals("com.example.retro", order(FdSort.Name, reverse = true).let { it[it.indexOf("com.example.retro")] })
        assertEquals(order(FdSort.Name).reversed(), order(FdSort.Name, reverse = true))
    }

    @Test fun aBrokenReadLeavesTheCatalogAsItWas() {
        load(app("a.keep", "Keep"))
        val failed = runCatching { db.ingest(1, FdRepoInfo()) { add -> add(app("a.new", "New")); error("broken") } }
        assertTrue(failed.isFailure)
        assertEquals(listOf("a.keep"), db.list(FdDb.Request()).map { it.id })
        assertEquals(listOf("a.keep"), ids("keep"))
    }

    @Test fun readingAgainReplacesWhatWasThere() {
        load(app("a.one", "One"), app("a.two", "Two"))
        load(app("a.two", "Two"), app("a.three", "Three"))
        assertEquals(setOf("a.two", "a.three"), db.list(FdDb.Request()).map { it.id }.toSet())
        assertTrue(ids("one").isEmpty())
        assertEquals(2, db.repo(1)!!.apps)
    }

    @Test fun ofAnAppInTwoRepositoriesTheFirstEnabledShows() {
        load(app("a.x", "From main"), repo = 1)
        load(app("a.x", "From archive"), repo = 2)
        assertEquals("From main", db.get("a.x")!!.name)
        db.setEnabled(2, true)
        db.move(2, up = true)
        assertEquals("From archive", db.get("a.x")!!.name)
        assertEquals(1, db.list(FdDb.Request()).size)
        db.setEnabled(1, false)
        assertEquals("From archive", db.get("a.x")!!.name)
        db.setEnabled(2, false)
        assertNull(db.get("a.x"))
    }

    @Test fun reposComeWithTheLauncherAndTheOwnOnesCanGo() {
        assertEquals(listOf(true, false, false, false), db.repos().map { it.enabled })
        assertEquals(FdDb.MAIN_KEY, db.repo(1)!!.fingerprint)
        val id = db.addRepo("Mine", "https://mine.example/repo/", "")
        assertEquals("https://mine.example/repo", db.repo(id)!!.url)
        db.removeRepo(id)
        assertNull(db.repo(id))
        db.removeRepo(1)
        assertNotNull(db.repo(1))
    }

    @Test fun anAppPageHasTheLongTextsAndTheReleases() {
        load(app("a.x", "X", description = "Long description", code = 3))
        val a = db.get("a.x")!!
        assertEquals("Long description", a.description)
        assertEquals(3L, db.versions("a.x").single().code)
        assertEquals("", db.list(FdDb.Request()).single().description)
    }

    @Test fun suggestionsBeginWithTheWordAndCountsAreOfTheShownApps() {
        catalog()
        assertEquals(listOf("Café Niño"), db.suggest("caf"))
        assertTrue(db.suggest("c").isEmpty())
        assertEquals(1, db.categoryCounts().toMap()["Games"])
        assertEquals("GPL", db.licenseFamilies().first().first)
    }

    @Test fun theCatalogCanBeEmptied() {
        catalog()
        assertTrue(db.hasCatalog())
        db.clear()
        assertFalse(db.hasCatalog())
        assertEquals(0, db.repo(1)!!.apps)
        assertEquals(4, db.repos().size)
    }

    @Test fun theFactsOfThePageAreKeptAndRead() {
        val a = FdApp("a.x", "X", shots = listOf("/s1.png", "/s2.png"), feature = "/f.png", translation = "https://t", langs = listOf("en", "it"), target = 34, signer = "ab", abis = listOf("arm64-v8a"),
            beta = true, antiText = mapOf("Ads" to "Shows ads"), donate = "https://a\nbitcoin:1X", whatsNew = "news", versionCode = 2, sha256 = sha, apk = "/a.apk")
        val v = FdVersion(2, "2", "/a.apk", sha, 5, 21, 1, false, emptyList(), "", "n2", 34, "ab", listOf("arm64-v8a"), listOf("CAMERA"))
        db.ingest(1, FdRepoInfo()) { add -> add(FdParsed(a, listOf(v), "")); FdRepoInfo() }
        val r = db.get("a.x")!!
        assertEquals(listOf("/s1.png", "/s2.png"), r.shots)
        assertEquals("/f.png", r.feature)
        assertEquals(listOf("en", "it"), r.langs)
        assertEquals(34, r.target)
        assertEquals("ab", r.signer)
        assertEquals(listOf("arm64-v8a"), r.abis)
        assertTrue(r.beta)
        assertEquals("Shows ads", r.antiText["Ads"])
        assertEquals("https://a\nbitcoin:1X", r.donate)
        val ver = db.versions("a.x").single()
        assertEquals(listOf("CAMERA"), ver.permissions)
        assertEquals("ab", ver.signer)
    }

    @Test fun aCatalogOfTheFirstLayoutIsKeptAndMarkedForAReadAgain() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = ctx.getDatabasePath("old-fdroid.db").apply { parentFile?.mkdirs(); delete() }
        val old = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null)
        old.execSQL("CREATE TABLE repo(id INTEGER PRIMARY KEY, name TEXT, url TEXT UNIQUE, fingerprint TEXT, enabled INTEGER, prio INTEGER, builtin INTEGER, stamp INTEGER DEFAULT 0, fetched INTEGER DEFAULT 0, error TEXT DEFAULT '', apps INTEGER DEFAULT 0, maxage INTEGER DEFAULT 14, mirrors TEXT DEFAULT '', sha TEXT DEFAULT '', format INTEGER DEFAULT 2)")
        old.execSQL("CREATE TABLE app(k INTEGER PRIMARY KEY, id TEXT, repo INTEGER, name TEXT, nname TEXT, nauth TEXT, summary TEXT, description TEXT, icon TEXT, cats TEXT, added INTEGER, updated INTEGER, license TEXT, author TEXT, web TEXT, source TEXT, issues TEXT, changelog TEXT, donate TEXT, vname TEXT, vcode INTEGER, apk TEXT, sha TEXT, size INTEGER, minsdk INTEGER, anti TEXT, perms TEXT, compat TEXT, localized INTEGER, whatsnew TEXT, top INTEGER DEFAULT 0)")
        old.execSQL("CREATE TABLE ver(repo INTEGER, id TEXT, code INTEGER, name TEXT, apk TEXT, sha TEXT, size INTEGER, minsdk INTEGER, added INTEGER, beta INTEGER, anti TEXT, compat TEXT, whatsnew TEXT, PRIMARY KEY(repo, id, code))")
        old.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
        old.execSQL("CREATE VIRTUAL TABLE fts USING fts4(name, summary, id, author, body, tokenize=unicode61)")
        old.execSQL("INSERT INTO repo(id, name, url, fingerprint, enabled, prio, builtin, apps, sha) VALUES(1, 'F-Droid', 'https://f-droid.org/repo', 'k', 1, 0, 1, 1, 'abc')")
        old.execSQL("INSERT INTO app(id, repo, name, nname, nauth, cats, top, compat, vcode) VALUES('o.d', 1, 'Old', 'old', '', '|', 1, '', 3)")
        old.version = 1
        old.close()
        val migrated = FdDb(ctx, file.path)
        try {
            assertEquals("the old catalog stays", 1, migrated.count())
            assertTrue(migrated.needsReread())
            assertNull(migrated.get("o.d")!!.signer.takeIf { it.isNotEmpty() })
            assertEquals(emptyList<String>(), migrated.get("o.d")!!.shots)
        } finally { migrated.close(); file.delete() }
    }
}
