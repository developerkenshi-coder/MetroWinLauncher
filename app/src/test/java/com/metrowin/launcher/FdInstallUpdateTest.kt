package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.SafeHttp
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdCommandLog
import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdDownload
import com.metrowin.launcher.fdroid.FdError
import com.metrowin.launcher.fdroid.FdFailure
import com.metrowin.launcher.fdroid.FdGate
import com.metrowin.launcher.fdroid.FdHide
import com.metrowin.launcher.fdroid.FdLedger
import com.metrowin.launcher.fdroid.FdNet
import com.metrowin.launcher.fdroid.FdOp
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdParsed
import com.metrowin.launcher.fdroid.FdPending
import com.metrowin.launcher.fdroid.FdRate
import com.metrowin.launcher.fdroid.FdRepoInfo
import com.metrowin.launcher.fdroid.FdShizukuRules
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdTransfers
import com.metrowin.launcher.fdroid.FdUpSort
import com.metrowin.launcher.fdroid.FdUpdate
import com.metrowin.launcher.fdroid.FdUpdates
import com.metrowin.launcher.fdroid.FdVersion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The install and update side of the F-Droid mini app: the rules of the update list, the Shizuku commands and their gates, the limits, the log, the privacy ledger. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdInstallUpdateTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun up(id: String, name: String = id, size: Long = 1000, security: Boolean = false, hide: FdHide = FdHide.None, perms: List<String> = emptyList(), sig: Boolean = false) =
        FdUpdate(FdApp(id, name, size = size, versionName = "2", versionCode = 2), 1, "1", newPerms = perms, security = security, hide = hide, signature = sig)

    // ---- the update list ----

    @Test fun securityIsFoundInTheNotesInSixLanguages() {
        assertTrue(FdUpdates.security("Fixes a security issue"))
        assertTrue(FdUpdates.security("Corretto CVE-2024-1234"))
        assertTrue(FdUpdates.security("Behebt eine Sicherheitslücke"))
        assertTrue(FdUpdates.security("Corrige una vulnerabilidad"))
        assertFalse(FdUpdates.security("Nicer icons"))
    }

    @Test fun anUpdateCanBeIgnoredSkippedOrPutOff() {
        val now = 1_000L
        assertEquals(FdHide.Ignored, FdUpdates.hide("a", 5, setOf("a"), emptyMap(), emptyMap(), now))
        assertEquals(FdHide.Skipped, FdUpdates.hide("a", 5, emptySet(), mapOf("a" to 5L), emptyMap(), now))
        // The next release after the skipped one is offered again.
        assertEquals(FdHide.None, FdUpdates.hide("a", 6, emptySet(), mapOf("a" to 5L), emptyMap(), now))
        assertEquals(FdHide.Snoozed, FdUpdates.hide("a", 5, emptySet(), emptyMap(), mapOf("a" to now + 1), now))
        assertEquals(FdHide.None, FdUpdates.hide("a", 5, emptySet(), emptyMap(), mapOf("a" to now), now))
    }

    @Test fun whatTheNewReleaseAddsIsTheDifferenceAndUnknownIsNothing() {
        assertEquals(listOf("CAMERA"), FdUpdates.added(listOf("INTERNET"), listOf("INTERNET", "CAMERA")))
        assertTrue(FdUpdates.added(null, listOf("CAMERA")).isEmpty())
        assertTrue(FdUpdates.added(emptyList(), listOf("CAMERA")).isEmpty())
    }

    @Test fun updatesAreOrderedBySecurityNameOrSizeAndSummed() {
        val list = listOf(up("b", "Bravo", 300), up("a", "Alpha", 100, security = true), up("c", "Charlie", 900, security = true))
        assertEquals(listOf("a", "c", "b"), FdUpdates.sorted(list, FdUpUpSortSecurity).map { it.app.id })
        assertEquals(listOf("a", "b", "c"), FdUpdates.sorted(list, FdUpSort.Name).map { it.app.id })
        assertEquals(listOf("c", "b", "a"), FdUpdates.sorted(list, FdUpSort.Size).map { it.app.id })
        assertEquals(1300L, FdUpdates.totalSize(list))
    }

    private val FdUpUpSortSecurity = FdUpSort.Security

    @Test fun theListIsTextWithFromToAndWeight() {
        val text = FdUpdates.exportText(listOf(up("a", "Alpha", 2048))) { "$it B" }
        assertEquals("Alpha (a): 1 → 2 · 2048 B", text)
        assertEquals("1 → 2", FdUpdates.fromTo(up("a")))
    }

    @Test fun oneNotificationADayAndNotTheSameListTwice() {
        assertTrue(FdUpdates.shouldNotify(2, 10, 9, "a", "b"))
        assertFalse(FdUpdates.shouldNotify(2, 10, 10, "a", "b"))
        assertFalse(FdUpdates.shouldNotify(2, 10, 9, "a", "a"))
        assertFalse(FdUpdates.shouldNotify(0, 10, 9, "a", "b"))
    }

    @Test fun theNightWindowMayCrossMidnight() {
        assertTrue(FdUpdates.inWindow(3, 2, 6))
        assertFalse(FdUpdates.inWindow(6, 2, 6))
        assertTrue(FdUpdates.inWindow(23, 22, 6))
        assertTrue(FdUpdates.inWindow(1, 22, 6))
        assertFalse(FdUpdates.inWindow(12, 22, 6))
        assertFalse(FdUpdates.inWindow(3, 3, 3))
    }

    @Test fun theBackgroundStopsInTravelModeOnLowBatteryAndInBatterySaver() {
        assertFalse(FdUpdates.backgroundAllowed(true, true, 100, true, false))
        assertFalse(FdUpdates.backgroundAllowed(false, true, 19, false, false))
        assertTrue(FdUpdates.backgroundAllowed(false, true, 19, true, false))
        assertFalse(FdUpdates.backgroundAllowed(false, true, 80, false, true))
        assertTrue(FdUpdates.backgroundAllowed(false, false, 5, false, true))
    }

    @Test fun onlyUpdatesNotPutAwayAndWithTheRightKeyAreFetchedAhead() {
        val list = listOf(up("a"), up("b", hide = FdHide.Ignored), up("c", sig = true))
        assertEquals(listOf("a"), FdUpdates.toFetch(list).map { it.app.id })
    }

    @Test fun whyThereIsNoUpdateIsAnsweredInOrder() {
        fun v(code: Long, compat: String = "", beta: Boolean = false, min: Int = 21) = FdVersion(code, "$code", "/a", "s", 1, min, 0, beta, emptyList(), compat)
        val app = FdApp("a", "A", versionCode = 5, versionName = "5")
        assertEquals(FdUpdates.Why.NotInstalled, FdUpdates.diagnose(app, null, emptyList(), false, false, FdHide.None, false, false, 0, 14)[0].why)
        assertEquals(FdUpdates.Why.NotInCatalog, FdUpdates.diagnose(null, 3, emptyList(), false, false, FdHide.None, false, false, 0, 14)[0].why)
        val avail = FdUpdates.diagnose(app, 3, emptyList(), false, true, FdHide.Skipped, false, true, 20, 14).map { it.why }
        assertTrue(FdUpdates.Why.Skipped in avail && FdUpdates.Why.Signature in avail && FdUpdates.Why.Travel in avail && FdUpdates.Why.CatalogOld in avail && FdUpdates.Why.Available in avail)
        val blocked = FdUpdates.diagnose(FdApp("a", "A", versionCode = 3), 3, listOf(v(9, "sdk", min = 99)), false, false, FdHide.None, false, false, 0, 14).map { it.why }
        assertTrue(FdUpdates.Why.NeedsAndroid in blocked)
        val beta = FdUpdates.diagnose(FdApp("a", "A", versionCode = 3), 3, listOf(v(9, beta = true)), false, false, FdHide.None, false, false, 0, 14).map { it.why }
        assertTrue(FdUpdates.Why.BetaOnly in beta)
        assertTrue(FdUpdates.Why.UpToDate in FdUpdates.diagnose(FdApp("a", "A", versionCode = 3), 3, emptyList(), false, false, FdHide.None, false, false, 0, 14).map { it.why })
    }

    // ---- Shizuku ----

    @Test fun shizukuRulesRefuseReadOnlyProtectedAndOwn() {
        val protectedSet = setOf("com.android.systemui", "com.metrowin.launcher")
        fun gate(op: FdOp, pkg: String, ro: Boolean = false) = FdShizukuRules.gate(op, pkg, ro, protectedSet, "com.metrowin.launcher")
        assertEquals(FdGate.Ok, gate(FdOp.Uninstall, "org.example.app"))
        assertEquals(FdGate.ReadOnly, gate(FdOp.Install, "org.example.app", ro = true))
        assertEquals(FdGate.Protected, gate(FdOp.Freeze, "com.android.systemui"))
        assertEquals(FdGate.Ok, gate(FdOp.ForceStop, "com.android.systemui"))
        assertEquals(FdGate.Own, gate(FdOp.Uninstall, "com.metrowin.launcher"))
        assertEquals(FdGate.Ok, gate(FdOp.Install, "com.metrowin.launcher"))
        assertEquals(FdGate.BadName, gate(FdOp.Install, "bad name; rm -rf /"))
    }

    @Test fun shizukuCommandsAreArgumentListsNeverAShellLine() {
        assertArrayEquals(arrayOf("pm", "install", "-r", "-i", "me", "-g", "-d", "--user", "10", "-S", "99"), FdShizukuRules.install(99, "me", 10, grant = true, downgrade = true))
        assertArrayEquals(arrayOf("pm", "install", "-r", "-i", "me", "--user", "0", "-S", "5"), FdShizukuRules.install(5, "me", 0, grant = false, downgrade = false))
        assertArrayEquals(arrayOf("pm", "uninstall", "-k", "--user", "0", "a.b"), FdShizukuRules.uninstall("a.b", true, 0))
        assertArrayEquals(arrayOf("pm", "uninstall", "--user", "0", "a.b"), FdShizukuRules.uninstall("a.b", false, 0))
        assertArrayEquals(arrayOf("pm", "disable-user", "--user", "0", "a.b"), FdShizukuRules.freeze("a.b", 0))
        assertArrayEquals(arrayOf("pm", "grant", "--user", "0", "a.b", "android.permission.CAMERA"), FdShizukuRules.permission("a.b", "android.permission.CAMERA", true, 0))
        assertNull(FdShizukuRules.permission("a.b", "x; reboot", true, 0))
        assertArrayEquals(arrayOf("pm", "set-installer", "a.b", "me"), FdShizukuRules.setInstaller("a.b", "me"))
        assertArrayEquals(arrayOf("cmd", "deviceidle", "whitelist", "+a.b"), FdShizukuRules.whitelist("a.b"))
        assertArrayEquals(arrayOf("pm", "clear", "--cache-only", "--user", "0", "a.b"), FdShizukuRules.clearCache("a.b", 0))
        assertArrayEquals(arrayOf("am", "force-stop", "a.b"), FdShizukuRules.forceStop("a.b"))
        assertArrayEquals(arrayOf("cmd", "package", "install-existing", "--user", "0", "a.b"), FdShizukuRules.restore("a.b", 0))
        assertEquals("pm uninstall a.b", FdShizukuRules.describe(arrayOf("pm", "uninstall", "a.b")))
    }

    @Test fun usersAreReadFromTheListAndTheOutputOfAnInstallIsJudgedBySuccess() {
        val users = FdShizukuRules.parseUsers("Users:\n\tUserInfo{0:Owner:c13} running\n\tUserInfo{10:Work profile:1030} running")
        assertEquals(listOf(0 to "Owner", 10 to "Work profile"), users.map { it.id to it.name })
        assertTrue(FdShizukuRules.installed("Success\n"))
        assertFalse(FdShizukuRules.installed("Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"))
        assertFalse(FdShizukuRules.supported(10))
        assertTrue(FdShizukuRules.supported(FdShizukuRules.MIN_VERSION))
        assertEquals(listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO"), FdShizukuRules.grantable(listOf("android.permission.RECORD_AUDIO", "android.permission.CAMERA", "x", "android.permission.CAMERA")))
    }

    // ---- limits, retries, privacy ----

    @Test fun theSpeedLimitWaitsOnlyWhenAheadOfIt() {
        assertEquals(0L, FdRate.sleepNanos(1_000_000, 1_000_000_000, 0))
        // 1 MB in 0.5 s at a limit of 1 MB/s: wait half a second.
        assertEquals(500_000_000L, FdRate.sleepNanos(1_000_000, 500_000_000, 1_000_000))
        assertEquals(0L, FdRate.sleepNanos(1_000_000, 2_000_000_000, 1_000_000))
    }

    @Test fun onlyNetworkFailuresAreTriedAgainWithLongerWaits() {
        assertTrue(FdTransfers.retryable(FdError.Offline))
        assertTrue(FdTransfers.retryable(FdError.Slow))
        assertFalse(FdTransfers.retryable(FdError.Corrupt))
        assertFalse(FdTransfers.retryable(FdError.Disk))
        assertEquals(listOf(30L, 120L, 600L), listOf(0, 1, 2).map(FdTransfers::retryWait))
    }

    @Test fun theMonthlyLimitCountsBytesOnANetworkThatCosts() {
        assertFalse(FdLedger.overLimit(0, 10_000_000_000, 1))
        assertFalse(FdLedger.overLimit(100, 50L * 1024 * 1024, 40L * 1024 * 1024))
        assertTrue(FdLedger.overLimit(100, 50L * 1024 * 1024, 60L * 1024 * 1024))
        assertEquals("202611", FdLedger.monthKey(1_795_000_000_000L))
        assertEquals(mapOf("h" to (9L to 3L), "k" to (1L to 1L)), FdLedger.merge(mapOf("h" to (5L to 1L)), mapOf("h" to (9L to 2L), "k" to (1L to 1L))))
    }

    @Test fun everyRequestCarriesTheSamePlainName() {
        assertEquals(SafeHttp.USER_AGENT, FdNet.USER_AGENT)
        assertTrue(FdNet.USER_AGENT.matches(Regex("[A-Za-z]+")))
    }

    @Test fun neitherHttpNorAnotherHostIsOpenedNotEvenForAPicture() {
        val hosts = setOf("f-droid.org")
        listOf("http://f-droid.org/repo/icons/a.png", "https://evil.example/a.png", "https://f-droid.org.evil.example/a.png").forEach { url ->
            val e = runCatching { FdNet.open(url, hosts, null) }.exceptionOrNull()
            assertTrue(url, e is FdFailure && e.kind == FdError.Blocked)
        }
    }

    // ---- what is kept ----

    @Test fun theNewSwitchesStartWhereTheBriefSays() {
        val store = FdStore(context)
        listOf(FdOption.BgUpdates, FdOption.Predownload, FdOption.Night, FdOption.Travel, FdOption.ShizukuInstall, FdOption.ShizukuGrant, FdOption.ShizukuTools, FdOption.Adopt, FdOption.KeyRotation, FdOption.BgCharge)
            .forEach { assertFalse(it.name, store.on(it)) }
        listOf(FdOption.BgWifi, FdOption.BatteryGuard, FdOption.AutoRetry, FdOption.DoneFeedback).forEach { assertTrue(it.name, store.on(it)) }
    }

    @Test fun skippedSnoozedImportantFailedAndPendingAreKept() {
        val s = FdStore(context)
        s.skip("a", 5); s.snooze("b", 99); s.toggleImportant("c"); s.setFailed("d", "st:5")
        assertEquals(5L, s.skipped()["a"]); assertEquals(99L, s.snoozed()["b"]); assertTrue("c" in s.important()); assertEquals("st:5", s.failed()["d"])
        s.unskip("a"); s.unsnooze("b"); s.toggleImportant("c"); s.clearFailed("d")
        assertTrue(s.skipped().isEmpty() && s.snoozed().isEmpty() && s.important().isEmpty() && s.failed().isEmpty())
        s.addPending(FdPending("a", 7, false, true, -1)); s.addPending(FdPending("a", 8, true, false, 10))
        assertEquals(listOf(8L), s.pending().map { it.code })
        s.removePending("a")
        assertTrue(s.pending().isEmpty())
    }

    @Test fun theLogKeepsTheVersionBeforeAndTheKind() {
        val s = FdStore(context)
        s.logDownload(FdDownload("a", "A", "2", 5, "ok", "h", "1", "update"))
        val d = s.downloads().first()
        assertEquals("1", d.from); assertEquals("update", d.kind)
        s.logCommand(FdCommandLog(1, "pm uninstall a", true))
        assertEquals("pm uninstall a", s.commands().first().text)
        s.clearCommands()
        assertTrue(s.commands().isEmpty())
    }

    @Test fun contactsAndDataAreCountedByMonth() {
        val s = FdStore(context)
        s.saveContacts(mapOf("f-droid.org" to (5L to 2L)))
        assertEquals(5L to 2L, s.contacts()["f-droid.org"])
        s.addData("202611", 100, 40); s.addData("202611", 50, 0)
        assertEquals(150L to 40L, s.dataUsed("202611"))
        assertEquals(0L to 0L, s.dataUsed("202612"))
    }

    // ---- the catalog ----

    @Test fun theCatalogFindsAReleaseByItsHashAndTheUpdatesThisPhoneCannotRun() {
        val db = FdDb(context, null)
        fun v(code: Long, sha: String, compat: String = "", min: Int = 21) = FdVersion(code, "v$code", "/a$code.apk", sha, 10, min, 0, false, emptyList(), compat)
        db.ingest(1, FdRepoInfo(stamp = 5, sha = "s")) { add ->
            add(FdParsed(FdApp("a.b", "A", versionCode = 1, versionName = "v1", apk = "/a1.apk", sha256 = "1".repeat(64), size = 10), listOf(v(1, "1".repeat(64)), v(2, "2".repeat(64), "sdk", 99)), ""))
            FdRepoInfo()
        }
        val found = db.byHash("1".repeat(64).uppercase())
        assertNotNull(found); assertEquals("a.b", found!!.first.id); assertEquals("v1", found.second)
        assertNull(db.byHash("f".repeat(64)))
        val blocked = db.blocked(mapOf("a.b" to 1L))
        assertEquals(listOf(2L), blocked.map { it.code }); assertEquals(99, blocked[0].minSdk)
        assertTrue(db.blocked(mapOf("a.b" to 2L)).isEmpty())
        db.close()
    }

    @Test fun theMainRepositoryComesWithItsKeyPinned() {
        val db = FdDb(context, null)
        val main = db.repos().first()
        assertEquals("https://f-droid.org/repo", main.url)
        assertEquals(64, main.fingerprint.length)
        assertTrue(db.repos().all { it.fingerprint.length == 64 })
        db.close()
    }
}
