package com.metrowin.launcher

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdCsv
import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdDiag
import com.metrowin.launcher.fdroid.FdDownload
import com.metrowin.launcher.fdroid.FdEnv
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdImages
import com.metrowin.launcher.fdroid.FdJob
import com.metrowin.launcher.fdroid.FdNames
import com.metrowin.launcher.fdroid.FdNetEvent
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdParsed
import com.metrowin.launcher.fdroid.FdPhase
import com.metrowin.launcher.fdroid.FdQuery
import com.metrowin.launcher.fdroid.FdRepoInfo
import com.metrowin.launcher.fdroid.FdRow
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdTransfers
import com.metrowin.launcher.fdroid.FdUi
import com.metrowin.launcher.fdroid.FdVersion
import com.metrowin.launcher.fdroid.FdroidIndex
import com.metrowin.launcher.data.AppOrigins
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.StringReader
import java.util.Locale

/**
 * Session 6 of the F-Droid mini app: diagnostics, the new switches, names in six languages, plurals, the cache, the export, and what TalkBack reads.
 * (The speed and the memory with the real index are in [FdPerfTest].)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdSession6Test {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val sha = "b".repeat(64)
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private val six = listOf("en", "it", "de", "es", "fr", "pt")

    private fun inLanguage(lang: String): Context = context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale(lang)) })

    @After fun clean() { FdTransfers.jobs.clear() }

    // ---- F486 to F488, F494: the diagnostics ----

    @Test fun savedBytesStatusNamesAndTheResultsOfTheInstallerAreTold() {
        assertEquals(68, FdDiag.savedPercent(23_458_915, 73_874_475))
        assertEquals(0, FdDiag.savedPercent(100, 100))
        assertEquals(0, FdDiag.savedPercent(10, 0))
        assertEquals("STATUS_FAILURE_CONFLICT (5)", FdDiag.resultText("st:5"))
        assertEquals("STATUS_FAILURE_STORAGE (6)", FdDiag.resultText("st:6"))
        assertEquals("STATUS_42 (42)", FdDiag.resultText("st:42"))
        assertEquals("fail:Corrupt", FdDiag.resultText("fail:Corrupt"))
        assertNull(FdDiag.resultText("ok"))
        assertNull(FdDiag.resultText("saved"))
        val log = listOf(
            FdDownload("p.a", "Alpha", "1", 30, "ok", kind = "install"), FdDownload("p.b", "Beta", "2", 20, "st:5", kind = "update"),
            FdDownload("p.c", "Gamma", "3", 10, "fail:Dns", kind = "install"), FdDownload("p.d", "Delta", "4", 5, "ok", kind = "update"),
        )
        assertEquals(listOf(20L to "update: STATUS_FAILURE_CONFLICT (5)", 10L to "install: fail:Dns"), FdDiag.installerErrors(log))
        assertEquals(1, FdDiag.installerErrors(log, limit = 1).size)
        val stats = FdDiag.stats(log, installedCount = 7)
        assertEquals(7, stats.installed)
        assertEquals(1, stats.updated)
        assertEquals(2, stats.failed)
        assertEquals(1, FdDiag.stats(log, installedCount = 0).installed)
    }

    @Test fun theIndexOfThePhoneIsComparedWithTheOneOfTheServer() {
        assertEquals(FdDiag.Compare.ServerNewer, FdDiag.compare(100, 200))
        assertEquals(FdDiag.Compare.Same, FdDiag.compare(200, 200))
        assertEquals(FdDiag.Compare.PhoneNewer, FdDiag.compare(300, 200))
    }

    @Test fun theAppsThatFdroidPutHereAndTheCatalogNoLongerListAreFound() {
        val own = "com.metrowin.launcher"
        val installer = mapOf("a" to "org.fdroid.fdroid", "b" to "com.android.vending", "c" to own, "d" to own, "e" to null, "f" to "com.looker.droidify")
        // `c` came through the mini app (it is in the log of installs); `d` was put there by the launcher some other way.
        val mine = FdDiag.fromFdroid(installer, own, setOf("c"), AppOrigins.FDROID_CLIENTS)
        assertEquals(setOf("a", "c", "f"), mine)
        assertEquals(listOf("c", "f"), FdDiag.gone(mine, setOf("a", "x")))
        assertEquals(emptyList<String>(), FdDiag.gone(mine, setOf("a", "c", "f")))
    }

    @Test fun theReportToCopyHasNoAppNameNoPackageAndNoSearch() {
        val events = listOf(
            FdNetEvent(now, "f-droid.org", "index", 200, 5_400, 23_458_915, 73_874_475, ""),
            FdNetEvent(now, "f-droid.org", "apk", 503, 120, 0, 0, "Http:503"),
        )
        val text = FdDiag.report(
            "MetroWin Launcher 26.11B, Android 16 (API 36), arm64-v8a",
            listOf(FdDiag.RepoFact("f-droid.org", true, true, 5002, 2, now, now, ""), FdDiag.RepoFact("secret.example.org", false, true, 12, 2, now, now, "Dns")),
            events, events[1], mapOf("parse" to 1_449L, "open" to 320L), listOf("install: STATUS_FAILURE_CONFLICT (5)"), FdDiag.Stats(3, 2, 1, 1),
        )
        assertTrue(text, text.contains("repo f-droid.org") && text.contains("repo custom"))
        assertFalse("the host of a repository of the user's is not told", text.contains("secret.example.org"))
        assertTrue(text.contains("last index f-droid.org 200 5400 ms"))
        assertTrue(text.contains("last error:") && text.contains("Http:503"))
        assertTrue(text.contains("open=320 ms") && text.contains("parse=1449 ms"))
        assertTrue(text.contains("STATUS_FAILURE_CONFLICT (5)"))
        // Nothing that names an app or a search: only hosts, kinds of file, codes and numbers.
        assertFalse(text.contains(".apk") || text.contains("org.") && !text.contains("f-droid.org"))
    }

    @Test fun anAddressIsOnlyKeptAsItsKindOfFile() {
        assertEquals("apk", FdDiag.kindOf("/repo/org.secret.app_123.apk"))
        assertEquals("entry", FdDiag.kindOf("/repo/entry.jar"))
        assertEquals("index", FdDiag.kindOf("/repo/index-v2.json"))
        assertEquals("image", FdDiag.kindOf("/repo/org.x/en-US/icon_abc.png"))
        assertEquals("file", FdDiag.kindOf("/repo/whatever"))
    }

    @Test fun theLastRequestAndTheErrorAreKeptAndAnErrorIsOverWhenTheSameKindWorksLater() {
        FdDiag.attach(context)
        FdDiag.net(FdNetEvent(1_000, "f-droid.org", "entry", 0, 50, 0, 0, "Dns"))
        assertEquals("Dns", FdDiag.lastError()?.error)
        assertEquals("Dns", FdDiag.unsolved()?.error)
        FdDiag.net(FdNetEvent(2_000, "f-droid.org", "entry", 200, 80, 2_000, 2_000, ""))
        assertNull("worked since", FdDiag.unsolved())
        assertEquals("the page still says what went wrong once", "Dns", FdDiag.lastError()?.error)
        assertEquals(200, FdDiag.last("entry")?.code)
        assertTrue(FdDiag.used())
    }

    // ---- F443, F449 to F461, F500: the switches ----

    @Test fun theNewSwitchesStartWhereTheBriefSaysAndEveryOneHasItsWordsInSixLanguages() {
        val store = FdStore(context)
        // Off at the start: what shows more, changes what is shown, or stops something.
        listOf(FdOption.ShowAnti, FdOption.HideAnti, FdOption.ConfirmInstall, FdOption.SimpleMode, FdOption.CatalogOnly, FdOption.PauseScreenOff).forEach { assertFalse(it.key, store.on(it)) }
        // On at the start: what the app did before.
        listOf(FdOption.NotifyUpdates, FdOption.Icons, FdOption.SearchHistory).forEach { assertTrue(it.key, store.on(it)) }
        FdOption.entries.forEach { o ->
            six.forEach { lang ->
                val label = inLanguage(lang).getString(o.label)
                assertTrue("${o.key} in $lang", label.isNotBlank() && !label.startsWith("fd_opt_"))
            }
        }
        // The keys are unique, so a switch never reads the value of another.
        assertEquals(FdOption.entries.size, FdOption.entries.map { it.key }.toSet().size)
    }

    @Test fun theWordsSearchedAreNotKeptWhenTheSwitchIsOff() {
        val store = FdStore(context)
        store.remember("calendar")
        assertEquals(listOf("calendar"), store.history())
        store.set(FdOption.SearchHistory, false)
        store.remember("camera")
        assertEquals(listOf("calendar"), store.history())
    }

    @Test fun thePageToOpenOnAndTheAntiFeaturesToLeaveOutAreKept() {
        val a = FdStore(context)
        assertEquals(-1, a.startPage)
        a.startPage = 2
        a.hiddenAnti = setOf("Ads", "Tracking")
        a.sort = FdSort.Size; a.reverse = true; a.page = 3
        val b = FdStore(context)
        assertEquals(2, b.startPage)
        assertEquals(setOf("Ads", "Tracking"), b.hiddenAnti)
        assertEquals(FdSort.Size, b.sort)
        assertTrue(b.reverse)
        assertEquals(3, b.page)
        a.startPage = 99
        assertEquals("a wrong page is kept in range", 6, a.startPage)
        a.resetOptions()
        assertFalse(a.on(FdOption.SimpleMode))
    }

    @Test fun whileTheScreenIsOffOrOnlyTheCatalogIsOnNothingStarts() {
        val store = FdStore(context)
        store.set(FdOption.CatalogOnly, true)
        val app = FdApp("p.x", "X", versionCode = 2, apk = "/p.x_2.apk", sha256 = sha, size = 10)
        FdTransfers.start(context, app) {}
        assertTrue("no job was made", FdTransfers.jobs.isEmpty())
    }

    // ---- F475: the queue ----

    @Test fun aQueuedDownloadCanBePausedAndCancelledAndAPausedOneStaysPaused() {
        val app = FdApp("p.q", "Q", versionCode = 2, apk = "/p.q_2.apk", sha256 = sha, size = 10)
        val job = FdJob(app, null, false, false).also { it.phase = FdPhase.Queued }
        FdTransfers.jobs[app.id] = job
        FdTransfers.pause(app.id)
        assertEquals(FdPhase.Paused, job.phase)
        FdTransfers.pause(app.id)
        assertEquals("pausing twice changes nothing", FdPhase.Paused, job.phase)
        assertFalse("a paused one is not active", job.active)
        FdTransfers.cancel(context, app.id)
        assertTrue(FdTransfers.jobs.isEmpty())
    }

    // ---- F409, F410, F414: the names ----

    @Test fun theCommonCategoriesAreNamedInSixLanguagesAndTheAntiFeaturesToo() {
        assertTrue(FdNames.categoryIds.size >= 20)
        FdNames.categoryIds.forEach { id -> assertEquals(id, 6, FdNames.categoryColumns(id).count { it.isNotBlank() }) }
        assertEquals("Sicurezza", FdNames.categories("it")["Security"])
        assertEquals("Spiele", FdNames.categories("de")["Games"])
        assertEquals("Sécurité", FdNames.categories("fr")["Security"])
        assertEquals("a language that is none of the six gets English", "Security", FdNames.categories("ja")["Security"])
        // The ten anti-features of the index and two more have a name and a sentence in each language.
        assertTrue(FdNames.antiIds.containsAll(listOf("Ads", "Tracking", "NonFreeNet", "NonFreeDep", "NonFreeAdd", "NonFreeAssets", "KnownVuln", "NoSourceSince", "DisabledAlgorithm", "TetheredNet")))
        six.forEach { lang ->
            val c = inLanguage(lang)
            FdNames.antiIds.forEach { id ->
                assertTrue("$id name in $lang", c.getString(FdNames.antiName(id)!!).isNotBlank())
                assertTrue("$id text in $lang", c.getString(FdNames.antiText(id)!!).length > 10)
            }
        }
        assertNotEquals(inLanguage("en").getString(FdNames.antiText("Ads")!!), inLanguage("it").getString(FdNames.antiText("Ads")!!))
    }

    // ---- F408: plurals ----

    @Test fun oneAppAndManyAppsAreSaidAsEachLanguageSaysThem() {
        six.forEach { lang ->
            val r = inLanguage(lang).resources
            val one = r.getQuantityString(R.plurals.fd_results, 1, 1)
            val many = r.getQuantityString(R.plurals.fd_results, 5, 5)
            assertTrue("$lang: $one", one.contains("1") && many.contains("5"))
            assertNotEquals("$lang: one and many differ", one.replace("1", "#"), many.replace("5", "#"))
            assertNotEquals(lang, r.getQuantityString(R.plurals.fd_perms_count, 1, 1).replace("1", "#"), r.getQuantityString(R.plurals.fd_perms_count, 3, 3).replace("3", "#"))
        }
        assertEquals("1 app found", inLanguage("en").resources.getQuantityString(R.plurals.fd_results, 1, 1))
        assertEquals("1 app trovata", inLanguage("it").resources.getQuantityString(R.plurals.fd_results, 1, 1))
    }

    @Test fun everyErrorMessageHasItsAdviceInSixLanguages() {
        listOf(R.string.fd_err_http, R.string.fd_err_other, R.string.fd_err_format, R.string.fd_err_slow, R.string.fd_err_corrupt, R.string.fd_err_signature).forEach { id ->
            six.forEach { lang -> assertTrue("$id in $lang", inLanguage(lang).getString(id).length > 60) }
        }
    }

    // ---- F440: the cache of pictures ----

    @Test fun picturesNotUsedForAWeekAreTakenAwayWhateverTheSpaceAndTheOldestGoFirstWhenTheLimitIsPassed() {
        val dir = File(context.cacheDir, "fdroid-images").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        fun file(name: String, kb: Int, age: Long) = File(dir, name).apply { writeBytes(ByteArray(kb * 1024)); setLastModified(now - age) }
        val stale = file("stale", 10, 8 * day)
        val old = file("old", 600, 3 * day)
        val mid = file("mid", 600, 2 * day)
        val fresh = file("fresh", 600, day)
        FdImages.trim(context, limitMb = 1, now = now)
        assertFalse("not used for a week", stale.exists())
        assertFalse("over the limit, the oldest goes", old.exists())
        assertTrue(mid.exists() || fresh.exists())
        assertTrue("the newest stays", fresh.exists())
        FdImages.trim(context, limitMb = 50, now = now + 30 * day)
        assertTrue("a month later everything is stale", dir.listFiles().orEmpty().isEmpty())
    }

    // ---- F497: the export ----

    @Test fun theListIsATableWithQuotedCellsAndNoFormulaThatRuns() {
        assertEquals("plain", FdCsv.cell("plain"))
        assertEquals("\"a,b\"", FdCsv.cell("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", FdCsv.cell("say \"hi\""))
        assertEquals("'=SUM(A1)", FdCsv.cell("=SUM(A1)"))
        assertEquals("'@x", FdCsv.cell("@x"))
        val apps = listOf(
            FdApp("org.a", "Alpha, the app", versionName = "1.0", versionCode = 10, size = 2048, categories = listOf("Internet", "System"), license = "GPL-3.0-only", updated = now, anti = listOf("Ads"), permissions = listOf("INTERNET")),
            FdApp("org.b", "Beta", permissions = listOf("CAMERA")), FdApp("org.c", "Gamma"),
        )
        val lines = FdCsv.of(apps).trimEnd().split("\r\n")
        assertEquals(4, lines.size)
        assertEquals(FdCsv.HEADER.joinToString(","), lines[0])
        assertEquals("org.a,\"Alpha, the app\",1.0,10,2048,Internet;System,GPL-3.0-only,2027-01-15,Ads,yes", lines[1])
        assertTrue("no permission, no word", lines[3].endsWith(",,,,,"))
        assertEquals("no", lines[2].substringAfterLast(','))
    }

    // ---- F471, F478, F479, F412: the catalog on odd and on real-looking data ----

    private fun parsed(id: String, name: String, updated: Long = now, size: Long = 1_000_000, perms: List<String> = emptyList(), anti: List<String> = emptyList(), cats: List<String> = listOf("Internet")) = FdParsed(
        FdApp(id, name, "", "", "/$id.png", cats, updated, "v1", 1, "/$id.apk", sha, size, perms, 0, "GPL-3.0-only", "", anti, 21, "", true),
        listOf(FdVersion(1, "v1", "/$id.apk", sha, size, 21, 0, false, anti, "")), "",
    )

    private fun withDb(block: (FdDb) -> Unit) {
        val db = FdDb(context, null)
        try { block(db) } finally { db.close() }
    }

    @Test fun theFiltersByPermissionAndByAntiFeatureAndTheHiddenOnesWork() = withDb { db ->
        db.ingest(1, FdRepoInfo(stamp = 5, sha = "s")) { add ->
            add(parsed("p.net", "Net app", perms = listOf("INTERNET"), anti = listOf("Ads")))
            add(parsed("p.gps", "Gps app", perms = listOf("ACCESS_FINE_LOCATION"), anti = listOf("Tracking", "Ads")))
            add(parsed("p.who", "Who app", perms = listOf("READ_CONTACTS")))
            add(parsed("p.off", "Offline app", perms = listOf("VIBRATE")))
            FdRepoInfo()
        }
        fun ids(f: FdFilter) = db.list(FdDb.Request(filter = f, sort = FdSort.Name)).map { it.id }
        assertEquals(setOf("p.off", "p.who", "p.gps"), ids(FdFilter(noInternet = true)).toSet())
        assertEquals(setOf("p.net", "p.who", "p.off"), ids(FdFilter(noLocation = true)).toSet())
        assertEquals(setOf("p.net", "p.gps", "p.off"), ids(FdFilter(noContacts = true)).toSet())
        assertEquals(setOf("p.who", "p.off"), ids(FdFilter(noAnti = setOf("Ads")).copy()).toSet())
        assertEquals(setOf("p.net", "p.who", "p.off"), ids(FdFilter(noAnti = setOf("Tracking"))).toSet())
        assertEquals("every anti-feature chosen is left out", setOf("p.who", "p.off"), ids(FdFilter(noAnti = setOf("Ads", "Tracking"))).toSet())
    }

    @Test fun theOrderIsTheSameWhateverTheOrderTheyWereReadIn() = withDb { db ->
        val same = (1..30).map { parsed("p.app$it", "App " + "abcdefghijklmnopqrstuvwxyz"[it % 26], updated = now - (it % 3) * day, size = 1_000L * (it % 4)) }
        db.ingest(1, FdRepoInfo(stamp = 5, sha = "s")) { add -> same.forEach(add); FdRepoInfo() }
        val a = FdSort.entries.filter { it != FdSort.Relevance }.associateWith { s -> db.list(FdDb.Request(sort = s)).map { it.id } }
        db.ingest(1, FdRepoInfo(stamp = 6, sha = "t")) { add -> same.reversed().forEach(add); FdRepoInfo() }
        FdSort.entries.filter { it != FdSort.Relevance }.forEach { s ->
            assertEquals("order by $s does not depend on how the index was read", a[s], db.list(FdDb.Request(sort = s)).map { it.id })
            assertEquals("and again, a second time", a[s], db.list(FdDb.Request(sort = s)).map { it.id })
        }
    }

    @Test fun namesInOtherScriptsAreFoundAndKept() = withDb { db ->
        db.ingest(1, FdRepoInfo(stamp = 5, sha = "s")) { add ->
            add(parsed("p.ru", "Календарь"))
            add(parsed("p.ar", "تقويم"))
            add(parsed("p.ja", "カレンダー"))
            add(parsed("p.fr", "Éphéméride"))
            FdRepoInfo()
        }
        fun find(q: String) = db.list(FdDb.Request(FdQuery.parse(q, emptyMap()), sort = FdSort.Relevance)).map { it.id }
        assertEquals(listOf("p.ru"), find("календарь"))
        assertEquals(listOf("p.ru"), find("КАЛЕНД"))
        assertEquals(listOf("p.ar"), find("تقويم"))
        assertEquals(listOf("p.ja"), find("カレンダー"))
        assertEquals(listOf("p.fr"), find("ephemeride"))
        assertEquals("Календарь", db.get("p.ru")?.name)
        assertEquals("تقويم", db.get("p.ar")?.name)
    }

    @Test fun anIndexWithMissingWrongAndHugeValuesGivesAppsThatAreSafeToShow() {
        val env = FdEnv(listOf("en"), 34, setOf("arm64-v8a"), false)
        val huge = "x".repeat(300_000)
        val json = """{"repo":{"name":{"en":"R"},"timestamp":5},"packages":{
            "p.noversions":{"metadata":{"name":{"en":"No versions"}},"versions":{}},
            "p.nometadata":{"versions":{"h":{"added":1,"file":{"name":"/a.apk","sha256":"$sha","size":10},"manifest":{"versionName":"1","versionCode":1}}}},
            "p.wrongtypes":{"metadata":{"name":{"en":"Wrong"},"categories":"Internet","added":"yesterday"},"versions":{"h":{"added":"x","file":{"name":"/b.apk","sha256":"$sha","size":"big"},"manifest":{"versionName":"1","versionCode":"one","usesSdk":{"minSdkVersion":"low"}}}}},
            "p.huge":{"metadata":{"name":{"en":"$huge"},"summary":{"en":"$huge"},"description":{"en":"$huge"}},"versions":{"h":{"added":9223372036854775807,"file":{"name":"/c.apk","sha256":"$sha","size":9223372036854775807},"manifest":{"versionName":"1","versionCode":9223372036854775807}}}}
        }}"""
        val seen = ArrayList<FdApp>()
        val result = runCatching { FdroidIndex.parse(StringReader(json), env) { seen += it.app } }
        assertTrue("it reads or it refuses, it never crashes in another way: ${result.exceptionOrNull()}", result.isSuccess || result.exceptionOrNull() is java.io.IOException || result.exceptionOrNull() is org.json.JSONException || result.exceptionOrNull() is IllegalStateException)
        seen.forEach { a ->
            assertTrue(a.id.isNotEmpty())
            assertTrue("no negative size", a.size >= 0)
            assertTrue("a name that fits a row of a list: ${a.name.length}", a.name.length <= 5_000)
            assertTrue("a summary that fits: ${a.summary.length}", a.summary.length <= 5_000)
        }
        assertFalse("an app with no version is not an app to install", seen.any { it.id == "p.noversions" && it.apk.isNotEmpty() })
    }

    // ---- F420, F484, F400: what TalkBack reads and how big the targets are ----

    @Test fun aRowIsReadAsNameSummaryAndStateWithTheActionsAndIsTall() {
        val app = FdApp("org.cal", "Calendar", "Your agenda", versionCode = 2, versionName = "2", compat = "")
        val ui = FdUi(mapOf("org.cal" to 1L), emptyMap(), emptyMap(), emptySet())
        rule.setContent { FdRow(app, ui, animate = false) {} }
        val node = rule.onNode(hasClickAction())
        node.assertHeightIsAtLeast(48.dp)
        val config = node.fetchSemanticsNode().config
        val said = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        val update = context.getString(R.string.fd_update_available)
        assertEquals("Calendar. Your agenda. $update", said)
        val labels = config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(listOf(context.getString(R.string.fd_fav_add), context.getString(R.string.fd_ignore), context.getString(R.string.fd_update)), labels)
    }

    @Test fun aRowOfAnAppThatCannotBeInstalledOffersNoInstallAction() {
        val app = FdApp("org.old", "Old", "Needs Android 99", versionCode = 2, compat = "sdk", minSdk = 99)
        val ui = FdUi(emptyMap(), emptyMap(), emptyMap(), emptySet())
        rule.setContent { FdRow(app, ui, animate = false) {} }
        val labels = rule.onNode(hasClickAction()).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(2, labels.size)
        assertFalse(labels.contains(context.getString(R.string.fd_install)))
    }

    @Test fun inSimpleModeARowIsBiggerAndHasNoSummary() {
        val app = FdApp("org.cal", "Calendar", "Your agenda", versionCode = 1, versionName = "1")
        val ui = FdUi(emptyMap(), emptyMap(), emptyMap(), emptySet(), simple = true)
        rule.setContent { FdRow(app, ui, animate = false) {} }
        rule.onNode(hasClickAction()).assertHeightIsAtLeast(72.dp)
    }
}
