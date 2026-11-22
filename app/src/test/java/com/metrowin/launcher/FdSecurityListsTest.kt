package com.metrowin.launcher

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupExtrasStore
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import com.metrowin.launcher.data.AppOrigins
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdError
import com.metrowin.launcher.fdroid.FdFailure
import com.metrowin.launcher.fdroid.FdGuard
import com.metrowin.launcher.fdroid.FdKept
import com.metrowin.launcher.fdroid.FdList
import com.metrowin.launcher.fdroid.FdLists
import com.metrowin.launcher.fdroid.FdNet
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdroidIndex
import com.metrowin.launcher.fdroid.FdEnv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.StringReader
import java.net.URL

/** F301 to F330 (what comes from the network is checked, what is shown is safe) and F331 to F360 (the lists of the user). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdSecurityListsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val hosts = setOf("f-droid.org")

    // ---- security ----

    @Test fun anIndexFromTheFutureOrOlderThanTheOneSeenIsRefused() {
        val now = 1_800_000_000_000L
        assertEquals(FdError.None, FdGuard.checkStamp(now - 1000, now - 5000, now))
        assertEquals(FdError.None, FdGuard.checkStamp(now, now, now))
        assertEquals(FdError.Rollback, FdGuard.checkStamp(now - 10_000, now - 1000, now))
        assertEquals(FdError.Future, FdGuard.checkStamp(now + 3 * 86_400_000L, 0, now))
        assertEquals(FdError.None, FdGuard.checkStamp(now - 10_000, 0, now))
        // an old repository that says seconds is not read as the year 50000
        assertEquals(FdError.None, FdGuard.checkStamp(now / 1000 - 5, now - 10_000, now))
        assertEquals(FdError.Rollback, FdGuard.checkStamp(now / 1000 - 99_999, now - 10_000, now))
    }

    @Test fun aRedirectNeverLeavesTheAllowedHostsOrHttps() {
        val from = URL("https://f-droid.org/repo/a.apk")
        assertEquals("f-droid.org", FdNet.redirect(from, "/archive/a.apk", hosts).host)
        listOf("https://evil.example/a.apk", "http://f-droid.org/repo/a.apk", "https://f-droid.org.evil.example/x").forEach { to ->
            val e = runCatching { FdNet.redirect(from, to, hosts) }.exceptionOrNull()
            assertTrue(to, e is FdFailure && e.kind == FdError.Blocked)
        }
        val none = runCatching { FdNet.redirect(from, null, hosts) }.exceptionOrNull()
        assertTrue(none is FdFailure && none.kind == FdError.Http)
    }

    @Test fun aFileWithTheWrongHashOrSizeIsDeletedAndNamedCorrupt() {
        val file = File.createTempFile("apk", ".apk").also { it.writeBytes("hello".toByteArray()) }
        val sha = FdNet.sha256Of(file)
        FdNet.checkFile(file, sha, 5)
        assertTrue(file.exists())
        listOf("0".repeat(64) to 5L, sha to 6L).forEach { (hash, size) ->
            val f = File.createTempFile("apk", ".apk").also { it.writeBytes("hello".toByteArray()) }
            val e = runCatching { FdNet.checkFile(f, hash, size) }.exceptionOrNull()
            assertTrue(e is FdFailure && e.kind == FdError.Corrupt)
            assertFalse("a wrong file is not kept", f.exists())
        }
        file.delete()
    }

    @Test fun aWebPageIsNotAnApkAndAZipStartsWithPK() {
        assertTrue(FdGuard.badType("text/html; charset=utf-8"))
        assertTrue(FdGuard.badType("application/xhtml+xml"))
        assertFalse(FdGuard.badType("application/vnd.android.package-archive"))
        assertFalse(FdGuard.badType(null))
        assertTrue(FdGuard.isZip(byteArrayOf(0x50, 0x4B, 3, 4)))
        assertFalse(FdGuard.isZip("<html>".toByteArray()))
        assertTrue(FdGuard.isPicture(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertTrue(FdGuard.isPicture(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertFalse(FdGuard.isPicture("<svg onload=1>".toByteArray()))
    }

    @Test fun aHugeCanvasInASmallFileIsNotDecoded() {
        assertTrue(FdGuard.pictureSizeOk(512, 512))
        assertFalse(FdGuard.pictureSizeOk(0, 10))
        assertFalse(FdGuard.pictureSizeOk(40_000, 10))
        assertFalse(FdGuard.pictureSizeOk(8_000, 8_000))
    }

    @Test fun malformedIndexesAreRefusedWithoutAnyApp() {
        val env = FdEnv(listOf("en"), 34, setOf("arm64-v8a"), false)
        listOf("", "{", "[]", "null", "{\"packages\": 5}", "{\"repo\": {}, \"packages\": \"x\"}", "\u0000\u0001garbage", "{\"packages\": {\"a\": {\"metadata\": 3, \"versions\": []}}}").forEach { text ->
            var count = 0
            val ok = runCatching { FdroidIndex.parse(StringReader(text), env) { count++ } }
            assertEquals(text, 0, count)
            // either it throws (the sync turns that into "corrupt") or it reads nothing; it never gives an app
            assertTrue(ok.isSuccess || ok.exceptionOrNull() != null)
        }
    }

    @Test fun trackingPartsOfALinkAreTakenOutAndTheRestStays() {
        assertEquals("https://example.org/a?id=3&x=1#top", FdGuard.cleanUrl("https://example.org/a?utm_source=m&id=3&fbclid=zz&x=1#top"))
        assertEquals("https://example.org/a", FdGuard.cleanUrl("https://example.org/a?utm_medium=x&gclid=1"))
        assertEquals("https://example.org/a?b=1", FdGuard.cleanUrl("https://example.org/a?b=1"))
        assertEquals("example.org", FdGuard.hostOf("https://example.org/a?b=1"))
        assertFalse(FdGuard.openable("javascript:alert(1)"))
        assertFalse(FdGuard.openable("intent://x#Intent;end"))
        assertTrue(FdGuard.openable("https://a.b"))
    }

    @Test fun theMiniAppHasNoWebViewAndNoJavaScript() {
        val dir = File("src/main/java/com/metrowin/launcher/fdroid")
        assertTrue(dir.isDirectory)
        dir.listFiles { f -> f.extension == "kt" }!!.forEach { f ->
            val text = f.readText()
            assertFalse(f.name + " uses a WebView", Regex("WebView|javaScriptEnabled|evaluateJavascript").containsMatchIn(text.replace("no WebView", "")))
        }
    }

    @Test fun noBuildFileGainedADependency() {
        val text = File("build.gradle.kts").readText()
        assertFalse(text.contains("com.google.android.gms") || text.contains("firebase"))
    }

    @Test fun theGradeOfPrivacyGoesFromAToE() {
        assertEquals('A', FdGuard.privacyGrade(emptyList(), emptyList()))
        assertEquals('A', FdGuard.privacyGrade(listOf("INTERNET", "ACCESS_NETWORK_STATE"), emptyList()))
        assertEquals('B', FdGuard.privacyGrade(listOf("INTERNET", "CAMERA"), emptyList()))
        assertEquals('C', FdGuard.privacyGrade(listOf("INTERNET", "ACCESS_FINE_LOCATION", "READ_CONTACTS"), emptyList()))
        assertEquals('D', FdGuard.privacyGrade(listOf("INTERNET", "READ_SMS", "CAMERA"), listOf("Tracking")))
        assertEquals('E', FdGuard.privacyGrade(listOf("INTERNET", "READ_SMS", "READ_CONTACTS", "ACCESS_FINE_LOCATION", "RECORD_AUDIO"), listOf("Tracking", "Ads")))
    }

    @Test fun permissionsThatNeedAWordBeforeAnInstallAreFound() {
        assertEquals(listOf("READ_SMS", "BIND_ACCESSIBILITY_SERVICE"), FdGuard.grave(listOf("android.permission.READ_SMS", "INTERNET", "BIND_ACCESSIBILITY_SERVICE")))
        assertTrue(FdGuard.grave(listOf("INTERNET", "CAMERA")).isEmpty())
        assertEquals(listOf("QUERY_ALL_PACKAGES", "SYSTEM_ALERT_WINDOW"), FdGuard.wide(listOf("QUERY_ALL_PACKAGES", "INTERNET", "SYSTEM_ALERT_WINDOW")))
    }

    @Test fun theAppsWithManyPermissionsOrAnotherKeyAreFound() {
        fun app(id: String, perms: Int, anti: List<String> = emptyList()) = FdApp(id, id, categories = listOf("Tools"), permissions = List(perms) { "P$it" }, anti = anti)
        val catalog = (1..10).map { app("c$it", 2) } + app("big", 12) + app("fat", 3)
        assertEquals(listOf("big"), FdGuard.heavy(listOf(app("big", 12), app("fat", 3)), catalog).map { it.id })
        assertEquals(listOf("x"), FdGuard.withAnti(listOf(app("x", 1, listOf("Ads")), app("y", 1))).map { it.id })
        assertEquals(listOf("a"), FdGuard.otherKey(mapOf("a" to setOf("k1"), "b" to setOf("k2"), "c" to emptySet(), "d" to setOf("z")), mapOf("a" to "k9", "b" to "k2", "c" to "k3")))
        assertEquals(3, FdGuard.useBucket(0, 1000))
        assertEquals(0, FdGuard.useBucket(System.currentTimeMillis() - 1000, System.currentTimeMillis()))
        assertEquals(0, FdGuard.sizeBucket(200L shl 20))
        assertEquals(2, FdGuard.sizeBucket(1L shl 20))
    }

    // ---- the lists ----

    @Test fun listsAreMadeRenamedFilledOrderedAndLimited() {
        var lists = FdLists.create(emptyList(), "  Tools ")
        lists = FdLists.create(lists, "tools")
        assertEquals(1, lists.size)
        assertEquals(lists, FdLists.create(lists, "   "))
        lists = FdLists.toggle(lists, "Tools", "a.b")
        lists = FdLists.toggle(lists, "Tools", "c.d")
        assertEquals(listOf("a.b", "c.d"), lists.single().ids)
        // the same app can be in two lists
        lists = FdLists.toggle(FdLists.create(lists, "Games"), "Games", "a.b")
        assertEquals(listOf("Tools", "Games"), FdLists.inLists(lists, "a.b"))
        assertEquals(listOf("c.d", "a.b"), FdLists.move(listOf("a.b", "c.d"), "a.b", false))
        assertEquals(listOf("a.b", "c.d"), FdLists.move(listOf("a.b", "c.d"), "a.b", true))
        lists = FdLists.rename(lists, "Games", "Play")
        assertEquals(listOf("Tools", "Play"), lists.map { it.name })
        assertEquals(listOf("Tools"), FdLists.delete(lists, "Play").map { it.name })
        // limits
        var many = emptyList<FdList>()
        repeat(40) { many = FdLists.create(many, "l$it") }
        assertEquals(FdLists.MAX_LISTS, many.size)
        val full = FdLists.toggle(listOf(FdList("x", List(FdLists.MAX_APPS) { "p.a$it" })), "x", "p.new")
        assertEquals(FdLists.MAX_APPS, full.single().ids.size)
    }

    @Test fun labelsAreFreeShortAndFewPerApp() {
        var labels = FdLists.toggleLabel(emptyMap(), "a.b", " work ")
        labels = FdLists.toggleLabel(labels, "a.b", "Kids")
        labels = FdLists.toggleLabel(labels, "c.d", "work")
        assertEquals(listOf("work", "Kids"), labels["a.b"])
        assertEquals(listOf("work", "work").size, FdLists.labelCounts(labels).first().second)
        assertEquals(listOf("a.b", "c.d"), FdLists.withLabel(labels, "work"))
        assertEquals(mapOf("c.d" to listOf("work"), "a.b" to listOf("Kids")), FdLists.toggleLabel(labels, "a.b", "WORK"))
        repeat(20) { labels = FdLists.toggleLabel(labels, "z.z", "l$it") }
        assertEquals(FdLists.MAX_LABELS, labels["z.z"]!!.size)
        assertEquals(labels, FdLists.decodeLabels(FdLists.encodeLabels(labels)))
        assertEquals(FdLists.MAX_LABEL, FdLists.cleanLabel("x".repeat(80))!!.length)
    }

    @Test fun theFileOfListsRoundTripsMergesAndRefusesJunk() {
        val mine = FdKept(listOf("a.a"), listOf("t.t"), emptyList(), listOf(FdList("Tools", listOf("a.a"))), mapOf("a.a" to listOf("work")), mapOf("a.a" to (4 to "good")))
        val back = FdLists.fromJson(FdLists.toJson(FdKept(mine.favorites, mine.toTry, mine.ignored, mine.lists, mine.labels, mine.ratings, listOf("i.i", "j.j"))))!!
        assertEquals(listOf("a.a"), back.favorites)
        assertEquals(listOf("i.i", "j.j"), back.installed)
        assertEquals(4 to "good", back.ratings["a.a"])
        val other = FdKept(listOf("b.b", "a.a"), emptyList(), emptyList(), listOf(FdList("tools", listOf("x.x")), FdList("New", listOf("n.n"))), mapOf("a.a" to listOf("kids")), emptyMap())
        val merged = FdLists.merge(mine, other)
        assertEquals(listOf("a.a", "b.b"), merged.favorites)
        assertEquals(listOf("Tools", "New"), merged.lists.map { it.name })
        assertEquals(listOf("a.a", "x.x"), merged.lists.first().ids)
        assertEquals(listOf("work", "kids"), merged.labels["a.a"])
        assertEquals(4 to "good", merged.ratings["a.a"])
        listOf("", "x", "[]", "{\"format\":\"other\"}", "{\"format\":\"metrowin-fdroid-lists\",\"favorites\":5}").forEach { junk ->
            val read = FdLists.fromJson(junk)
            assertTrue(junk, read == null || read.favorites.isEmpty())
        }
        // only package names get in, however long the file is
        val hostile = "{\"format\":\"metrowin-fdroid-lists\",\"favorites\":[\"../../etc\",\"<b>x</b>\",\"ok.pkg\",\"" + "a".repeat(500) + "\"]}"
        assertEquals(listOf("ok.pkg"), FdLists.fromJson(hostile)!!.favorites)
    }

    @Test fun aPastedTextGivesItsPackagesInOrderOnce() {
        val text = "Fennec (org.mozilla.fennec_fdroid)\nhttps://f-droid.org/packages/org.fdroid.fdroid/\norg.fdroid.fdroid\ncom.example.tool, not a package\nhttps://example.com/x\nTools: https://f-droid.org/en/packages/net.osmand.plus/"
        assertEquals(listOf("org.mozilla.fennec_fdroid", "org.fdroid.fdroid", "com.example.tool", "net.osmand.plus"), FdLists.packagesIn(text))
        assertTrue(FdLists.packagesIn("nothing here").isEmpty())
        assertEquals("Tools\nA: https://f-droid.org/packages/a.b/", FdLists.shareText("Tools", listOf("A" to "a.b")))
    }

    @Test fun theFavoriteOfTheWeekStaysAllWeek() {
        val favs = listOf("a.a", "b.b", "c.c")
        assertEquals(FdLists.weekPick(favs, 70), FdLists.weekPick(favs, 76))
        assertTrue(FdLists.weekPick(favs, 70) != FdLists.weekPick(favs, 77))
        assertNull(FdLists.weekPick(emptyList(), 5))
    }

    @Test fun privateModeKeepsEverythingInMemoryAndTouchesNothingStored() {
        val store = FdStore(context)
        store.toggleFavorite("kept.app")
        store.setRating("kept.app", 3, "hello")
        store.set(FdOption.PrivateMode, true)
        store.toggleFavorite("secret.app")
        store.remember("secret search")
        store.setRating("secret.app", 5, "private note")
        store.saveLists(FdLists.create(emptyList(), "Hidden"))
        store.view("secret.app")
        // seen while the mode is on
        assertEquals(listOf("secret.app", "kept.app"), store.favorites())
        assertEquals(listOf("secret search"), store.history())
        assertEquals(5, store.rating("secret.app").first)
        assertEquals(listOf("secret.app"), store.viewed())
        // but not on the disk
        val raw = context.getSharedPreferences(FdStore.PREFS, Context.MODE_PRIVATE)
        assertFalse(raw.getString("favorites", "")!!.contains("secret"))
        assertFalse(raw.getString("history", "[]")!!.contains("secret"))
        assertFalse(raw.getString("ratings", "")!!.contains("private note"))
        assertFalse(raw.contains("lists"))
        // out of the mode, it is as it was
        store.set(FdOption.PrivateMode, false)
        assertEquals(listOf("kept.app"), store.favorites())
        assertTrue(store.history().isEmpty())
        assertEquals(3 to "hello", store.rating("kept.app"))
        assertTrue(store.lists().isEmpty())
    }

    @Test fun wipeEmptiesTheStoreAndResetGivesBackTheDefaults() {
        val store = FdStore(context)
        store.toggleFavorite("a.a"); store.set(FdOption.Lock, true); store.set(FdOption.ConfirmLinks, false)
        store.resetOptions()
        assertFalse(store.on(FdOption.Lock)); assertTrue(store.on(FdOption.ConfirmLinks))
        assertEquals(listOf("a.a"), store.favorites())
        store.wipe()
        assertTrue(store.favorites().isEmpty())
    }

    @Test fun theSwitchesOfSafetyStartWhereTheBriefSays() {
        val store = FdStore(context)
        assertFalse(store.on(FdOption.PrivateMode)); assertFalse(store.on(FdOption.Lock)); assertFalse(store.on(FdOption.SearchGlobal))
        assertFalse(store.on(FdOption.VerifyInstalled)); assertFalse(store.on(FdOption.OriginLists)); assertFalse(store.on(FdOption.NotifyTry))
        assertFalse(store.on(FdOption.RecentShortcuts)); assertFalse(store.on(FdOption.BgUpdates))
        assertTrue(store.on(FdOption.AskFirst)); assertTrue(store.on(FdOption.ConfirmLinks))
    }

    @Test fun theListsAndTheOptionsTravelWithTheBackupOfTheLauncher() {
        val store = FdStore(context)
        store.saveLists(FdLists.create(emptyList(), "Tools").let { FdLists.toggle(it, "Tools", "a.b") })
        store.toggleFavorite("f.f"); store.set(FdOption.PrivateMode, true); store.set(FdOption.PrivateMode, false); store.set(FdOption.Grid, true)
        store.remember("not in the backup"); store.view("v.v")
        val text = LayoutBackupCodec.encode(LayoutBackup(emptyList(), emptyList(), LauncherSettings(), BackupExtrasStore.read(context)), 1L)
        assertFalse(text.contains("not in the backup"))
        assertFalse(text.contains("v.v"))
        store.wipe()
        BackupExtrasStore.apply(context, LayoutBackupCodec.decode(text, LauncherSettings())!!.extras!!)
        val again = FdStore(context)
        assertEquals(listOf("f.f"), again.favorites())
        assertEquals(listOf("a.b"), again.lists().single().ids)
        assertTrue(again.on(FdOption.Grid))
        assertTrue(again.history().isEmpty())
    }

    // ---- the launcher side ----

    @Test fun theLinksOfTheMiniAppReadBack() {
        assertEquals(MiniLink.FDROID to "org.x.y", MiniLink.parse(MiniLink.fdroid("org.x.y")))
        assertEquals(MiniLink.FDROID_LIST to "Tools & more", MiniLink.parse(MiniLink.fdroidList("Tools & more")))
        assertEquals(MiniLink.FDROID_SEARCH to "calendar app", MiniLink.parse(MiniLink.fdroidSearch("calendar app")))
        assertNull(MiniLink.parse("metrowin://other/1"))
    }

    @Test fun theOriginOfAnAppFollowsWhoInstalledIt() {
        val own = "com.metrowin.launcher"
        assertEquals(setOf(AppOrigins.FDROID), AppOrigins.listsOf("org.fdroid.fdroid", own, false))
        assertEquals(setOf(AppOrigins.OWN), AppOrigins.listsOf(own, own, false))
        assertEquals(setOf(AppOrigins.OWN, AppOrigins.FDROID), AppOrigins.listsOf(own, own, true))
        assertEquals(setOf(AppOrigins.PLAY_ID), AppOrigins.listsOf("com.android.vending", own, false))
        assertEquals(setOf(AppOrigins.OTHER), AppOrigins.listsOf(null, own, false))
    }
}
