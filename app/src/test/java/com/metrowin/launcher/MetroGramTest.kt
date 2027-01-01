package com.metrowin.launcher

import com.metrowin.launcher.data.METROGRAM_CERT_SHA256
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MetroGram
import com.metrowin.launcher.data.MetroGramApk
import com.metrowin.launcher.data.MetroGramInstalled
import com.metrowin.launcher.data.MetroGramJob
import com.metrowin.launcher.data.MetroGramLookup
import com.metrowin.launcher.data.MetroGramPage
import com.metrowin.launcher.data.MetroGramRelease
import com.metrowin.launcher.data.MetroGramWhy
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.data.ThirdPartyTiles
import com.metrowin.launcher.metrogram.MetroGramActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.metrowin.launcher.data.Http
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** An answer of GitHub made up: no network. */
private class Answer(url: URL, private val code: Int, private val headers: Map<String, String> = emptyMap(), private val body: ByteArray = ByteArray(0)) : HttpURLConnection(url) {
    override fun connect() {}
    override fun disconnect() {}
    override fun usingProxy() = false
    override fun getResponseCode() = code
    override fun getHeaderField(name: String?): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
    override fun getInputStream() = body.inputStream()
    override fun getErrorStream() = body.inputStream()
    override fun getContentLengthLong() = body.size.toLong()
}

private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

class MetroGramTest {
    @get:Rule val folder = TemporaryFolder()

    private val repo = "developerkenshi-coder/MetroGram-Project"
    private val apkUrl = "https://github.com/$repo/releases/download/v0.2.0/MetroGram-0.2.0.apk"
    private val sumUrl = "$apkUrl.sha256"
    private val apk = ByteArray(5000) { (it % 251).toByte() }
    private val release = MetroGramRelease("0.2.0", "MetroGram-0.2.0.apk", apkUrl, apk.size.toLong(), sumUrl)
    private val key = "ab".repeat(32)

    @Before fun still() { Http.pause = {}; Http.online = { true } }
    @After fun restore() { Http.pause = { Thread.sleep(it) }; Http.online = { true } }

    private fun asset(name: String, url: String, size: Long = 5000) = """{"name":"$name","browser_download_url":"$url","size":$size}"""
    private fun json(
        tag: String = "v0.2.0", extra: String = "", assets: List<String> = listOf(asset("MetroGram-0.2.0.apk", apkUrl), asset("MetroGram-0.2.0.apk.sha256", sumUrl, 90)),
    ) = """{"tag_name":"$tag"$extra,"assets":[${assets.joinToString(",")}]}"""

    // ---- the release ----

    @Test fun aReleaseWithTheApkAndItsChecksumIsRead() {
        assertEquals(release, MetroGram.parse(json()))
        assertEquals("0.2.0", MetroGram.parse(json(tag = "0.2.0"))!!.version)
    }

    @Test fun theApkForEveryPhoneIsTakenAlsoWhenTheOnesForOneProcessorComeFirst() {
        val arm = apkUrl.replace(".apk", "-arm64-v8a.apk")
        val files = listOf(asset("MetroGram-0.2.0-arm64-v8a.apk", arm), asset("MetroGram-0.2.0-arm64-v8a.apk.sha256", "$arm.sha256", 90))
        assertEquals(release, MetroGram.parse(json(assets = files + listOf(asset("MetroGram-0.2.0.apk", apkUrl), asset("MetroGram-0.2.0.apk.sha256", sumUrl, 90)))))
        assertNull("only the one for a processor", MetroGram.parse(json(assets = files)))
    }

    @Test fun theNotesAreReadInTheLanguageOfThePhoneWithoutTheMarks() {
        val body = "**First.**\r\n\r\n### Chats\r\n- Take `a.apk`\r\n\r\n<details>\r\n<summary><b>Italiano</b></summary>\r\n\r\n**Prima.**\r\n\r\n### Chat\r\n- Scarica `a.apk`\r\n\r\n</details>\r\n"
        assertEquals("First.\n\nChats\n• Take a.apk", MetroGram.notes(body, "de"))
        assertEquals("Prima.\n\nChat\n• Scarica a.apk", MetroGram.notes(body, "it"))
        assertEquals("no Italian part", "Only this", MetroGram.notes("Only this", "it"))
    }

    @Test fun aReleaseThatIsNotUsableIsSkipped() {
        assertNull("draft", MetroGram.parse(json(extra = ""","draft":true""")))
        assertNull("test version", MetroGram.parse(json(extra = ""","prerelease":true""")))
        assertNull("no checksum", MetroGram.parse(json(assets = listOf(asset("MetroGram-0.2.0.apk", apkUrl)))))
        assertNull("checksum of another file", MetroGram.parse(json(assets = listOf(asset("MetroGram-0.2.0.apk", apkUrl), asset("MetroGram-0.1.0.apk.sha256", sumUrl)))))
        assertNull("another name", MetroGram.parse(json(assets = listOf(asset("evil.apk", apkUrl), asset("evil.apk.sha256", sumUrl)))))
        assertNull("another host", MetroGram.parse(json(assets = listOf(asset("MetroGram-0.2.0.apk", "https://evil.example/a.apk"), asset("MetroGram-0.2.0.apk.sha256", sumUrl)))))
        assertNull("another repository", MetroGram.parse(json(assets = listOf(asset("MetroGram-0.2.0.apk", apkUrl.replace("MetroGram-Project", "Other")), asset("MetroGram-0.2.0.apk.sha256", sumUrl)))))
        assertNull("too big", MetroGram.parse(json(assets = listOf(asset("MetroGram-0.2.0.apk", apkUrl, MetroGram.MAX_APK_BYTES + 1), asset("MetroGram-0.2.0.apk.sha256", sumUrl)))))
        assertNull("no number in the tag", MetroGram.parse(json(tag = "latest")))
        assertNull("not json", MetroGram.parse("<html>"))
    }

    @Test fun onlyTheReleaseAddressAndTheFilesOfTheRepositoryMayBeReached() {
        fun ok(u: String) = MetroGram.mayReach(URL(u))
        assertTrue(ok(MetroGram.LATEST))
        assertTrue(ok(apkUrl))
        assertTrue(ok("https://objects.githubusercontent.com/github-production-release-asset/1?X-Amz=1"))
        assertTrue(ok("https://release-assets.githubusercontent.com/x"))
        assertFalse(ok("https://api.github.com/repos/$repo/releases"))
        assertFalse(ok("https://api.github.com/repos/other/repo/releases/latest"))
        assertFalse(ok("https://github.com/other/repo/releases/download/v1/a.apk"))
        assertFalse(ok("https://github.com/$repo/archive/main.zip"))
        assertFalse(ok("https://raw.githubusercontent.com/$repo/main/a"))
        assertFalse(ok("https://github.com@evil.example/$repo/releases/download/v1/a"))
        assertFalse(ok("https://evil.example/$repo/releases/download/v1/a"))
    }

    // ---- the look at GitHub ----

    private fun look(code: Int = 200, body: String = json(), fail: Boolean = false) =
        MetroGram.lookup { url -> if (fail) throw IOException("down") else Answer(url, code, body = body.toByteArray()) }

    @Test fun theLookSaysWhatGitHubSaid() {
        assertEquals(MetroGramLookup.Found(release), look())
        assertEquals("no release is not an error", MetroGramLookup.NoRelease, look(404, """{"message":"Not Found"}"""))
        assertEquals("a release with no file yet", MetroGramLookup.NoRelease, look(200, json(assets = emptyList())))
        assertEquals(MetroGramLookup.RateLimited, look(403, """{"message":"API rate limit exceeded"}"""))
        assertEquals(MetroGramLookup.RateLimited, look(429))
        assertEquals(MetroGramLookup.Failed, look(500))
        assertEquals(MetroGramLookup.Offline, look(fail = true))
    }

    // ---- the download ----

    private fun serve(apkBytes: ByteArray = apk, sums: String = "${sha(apk)}  MetroGram-0.2.0.apk\n", cdn: Boolean = false, onApk: () -> Unit = {}): (URL) -> HttpURLConnection = { url ->
        when {
            url.toString() == sumUrl -> Answer(url, 200, body = sums.toByteArray())
            url.toString() == apkUrl && cdn -> Answer(url, 302, mapOf("Location" to "https://objects.githubusercontent.com/f/1"))
            url.toString() == apkUrl -> { onApk(); Answer(url, 200, body = apkBytes) }
            url.host == "objects.githubusercontent.com" -> { onApk(); Answer(url, 200, body = apkBytes) }
            else -> Answer(url, 404)
        }
    }

    private fun fetch(open: (URL) -> HttpURLConnection, cancelled: () -> Boolean = { false }, progress: MutableList<Int> = ArrayList()): Pair<MetroGram.Fetched, java.io.File> {
        val file = java.io.File(folder.root, "m.apk")
        return MetroGram.fetch(release, file, { progress += it }, cancelled, open) to file
    }

    @Test fun theFileIsDownloadedAndTheChecksumOfTheReleaseComesWithIt() {
        val progress = ArrayList<Int>()
        val (result, file) = fetch(serve(), progress = progress)
        assertEquals(MetroGram.Fetched.Done(sha(apk)), result)
        assertEquals(sha(apk), MetroGram.sha256(file))
        assertEquals(100, progress.last())
    }

    @Test fun theFileFollowsTheRedirectToTheSignedAddressOfGitHub() {
        assertTrue(fetch(serve(cdn = true)).first is MetroGram.Fetched.Done)
    }

    @Test fun aRedirectToAnotherHostIsNotFollowed() {
        val evil: (URL) -> HttpURLConnection = { url -> if (url.toString() == apkUrl) Answer(url, 302, mapOf("Location" to "https://evil.example/a.apk")) else serve()(url) }
        val (result, file) = fetch(evil)
        assertEquals(MetroGram.Fetched.Stopped(MetroGramWhy.Failed), result)
        assertFalse(file.exists())
    }

    @Test fun theStopsOfTheDownloadSayWhy() {
        assertEquals("no checksum line for the file", MetroGram.Fetched.Stopped(MetroGramWhy.BadHash), fetch(serve(sums = "${sha(apk)}  other.apk\n")).first)
        assertEquals("size is not the one of the release", MetroGram.Fetched.Stopped(MetroGramWhy.Failed), fetch(serve(apkBytes = apk.copyOf(10))).first)
        assertEquals("more than the release says", MetroGram.Fetched.Stopped(MetroGramWhy.Failed), fetch(serve(apkBytes = apk + ByteArray(50))).first)
        assertEquals(MetroGram.Fetched.Stopped(MetroGramWhy.Failed), fetch(open = { url -> Answer(url, 404) }).first)
        assertEquals("no network", MetroGram.Fetched.Stopped(MetroGramWhy.Failed), fetch(open = { throw IOException("down") }).first)
    }

    @Test fun theUserCanCancelAndNothingIsLeft() {
        val (result, file) = fetch(serve(), cancelled = { true })
        assertEquals(MetroGram.Fetched.Stopped(null), result)
        assertFalse(file.exists())
        assertFalse(java.io.File(folder.root, "m.apk.part").exists())
    }

    // ---- what is checked before the install ----

    private fun apkOf(pkg: String = MetroGram.PACKAGE, code: Long = 5, vararg signers: String = arrayOf(key)) = MetroGramApk(pkg, code, signers.toList())
    private fun check(sha: String = "aa", expected: String = "AA", apk: MetroGramApk? = apkOf(), pinned: String = key, installed: Long? = null) = MetroGram.check(sha, expected, apk, pinned, installed)

    @Test fun anApkThatIsRightIsAllowed() {
        assertNull(check())
        assertNull("the pin may have colons and capitals", check(pinned = key.uppercase().chunked(2).joinToString(":")))
        assertNull("a new version", check(installed = 4))
        assertNull("the same version", check(installed = 5))
    }

    @Test fun eachWrongThingRefusesTheInstall() {
        assertEquals(MetroGramWhy.BadHash, check(sha = "bb"))
        assertEquals(MetroGramWhy.NotMetroGram, check(apk = apkOf(pkg = "com.evil.app")))
        assertEquals("an APK Android cannot read", MetroGramWhy.NotMetroGram, check(apk = null))
        assertEquals(MetroGramWhy.WrongSigner, check(apk = apkOf(signers = arrayOf("cd".repeat(32)))))
        assertEquals("two signers", MetroGramWhy.WrongSigner, check(apk = apkOf(signers = arrayOf(key, key))))
        assertEquals("no certificate", MetroGramWhy.WrongSigner, check(apk = apkOf(signers = emptyArray())))
        assertEquals("the version goes down", MetroGramWhy.Older, check(installed = 6))
    }

    @Test fun withNoKeyPinnedTheInstallIsRefusedAndNoSignatureIsAccepted() {
        assertTrue("the pinned key is 64 hex digits", Regex("[0-9a-f]{64}").matches(METROGRAM_CERT_SHA256))
        assertEquals(MetroGramWhy.NoKey, check(pinned = ""))
        assertEquals(MetroGramWhy.NoKey, check(pinned = "   "))
        assertEquals("not 64 hex digits", MetroGramWhy.NoKey, check(pinned = "abc"))
        assertNull(MetroGram.pin("zz".repeat(32)))
        assertEquals(key, MetroGram.pin(key.chunked(2).joinToString(" ").uppercase()))
    }

    @Test fun theChecksumIsLookedAtBeforeAnythingElse() {
        assertEquals(MetroGramWhy.BadHash, check(sha = "bb", apk = null, pinned = ""))
        assertEquals(MetroGramWhy.NotMetroGram, check(apk = apkOf(pkg = "x"), pinned = ""))
    }

    // ---- the page ----

    private val installed = MetroGramInstalled("0.1.0", 1)

    @Test fun thePageFollowsWhatIsKnown() {
        fun page(i: MetroGramInstalled? = null, l: MetroGramLookup? = null, j: MetroGramJob = MetroGramJob.Idle) = MetroGram.page(i, l, j)
        assertEquals(MetroGramPage.Checking, page())
        assertEquals("today: nothing published, said kindly and not as an error", MetroGramPage.NoRelease, page(l = MetroGramLookup.NoRelease))
        assertEquals(MetroGramPage.Offline, page(l = MetroGramLookup.Offline))
        assertEquals(MetroGramPage.RateLimited, page(l = MetroGramLookup.RateLimited))
        assertEquals(MetroGramPage.LookupFailed, page(l = MetroGramLookup.Failed))
        assertEquals(MetroGramPage.Ready(release), page(l = MetroGramLookup.Found(release)))
        assertEquals(MetroGramPage.Busy(MetroGramJob.Downloading(40)), page(l = MetroGramLookup.Found(release), j = MetroGramJob.Downloading(40)))
        assertEquals(MetroGramPage.Busy(MetroGramJob.Installing), page(j = MetroGramJob.Installing))
        assertEquals(MetroGramPage.Problem(MetroGramWhy.NoKey, release), page(l = MetroGramLookup.Found(release), j = MetroGramJob.Stopped(MetroGramWhy.NoKey)))
        assertEquals(MetroGramPage.Problem(MetroGramWhy.Offline, null), page(j = MetroGramJob.Stopped(MetroGramWhy.Offline)))
    }

    @Test fun anInstalledMetroGramOffersOpenAndAnUpdateOnlyForANewerRelease() {
        assertEquals(MetroGramPage.Installed(installed, null), MetroGram.page(installed, null, MetroGramJob.Idle))
        assertEquals(MetroGramPage.Installed(installed, release), MetroGram.page(installed, MetroGramLookup.Found(release), MetroGramJob.Idle))
        assertEquals("the same version: no update", MetroGramPage.Installed(MetroGramInstalled("0.2.0", 2), null), MetroGram.page(MetroGramInstalled("0.2.0", 2), MetroGramLookup.Found(release), MetroGramJob.Idle))
        assertEquals("an older release: no update", MetroGramPage.Installed(MetroGramInstalled("0.3.0", 3), null), MetroGram.page(MetroGramInstalled("0.3.0", 3), MetroGramLookup.Found(release), MetroGramJob.Idle))
        assertEquals("an update that runs", MetroGramPage.Busy(MetroGramJob.Verifying), MetroGram.page(installed, MetroGramLookup.Found(release), MetroGramJob.Verifying))
    }

    // ---- the tile ----

    @Test fun theStockAppIsAMiniAppThatLooksForMetroGramAndHasAGlyphOfItsOwn() {
        val stock = MetroCatalog.apps.single { it.id == MetroGram.ID }
        assertEquals(listOf<Any>(com.metrowin.launcher.data.Target.Pkg("com.metrowin.metrogram")), stock.targets)
        assertEquals(MetroGramActivity::class.java, MiniApps.activities[MetroGram.ID])
        assertEquals("com.metrowin.metrogram", MetroGram.PACKAGE)
    }

    @Test fun metroGramPublishesOnlyANumberAndWordsFromItAreNotKept() {
        val tiles = ThirdPartyTiles.publish(emptyMap(), MetroGram.PACKAGE, "Anna", "see you at 8", 7, 1L)
        val tile = tiles.getValue(MetroGram.PACKAGE)
        assertEquals(listOf("", "", 7), listOf(tile.title, tile.text, tile.count))
        assertEquals(mapOf(MetroGram.PACKAGE to 7), ThirdPartyTiles.counts(tiles))
        assertTrue(ThirdPartyTiles.peeks(tiles).isEmpty())
        // The same call from another app keeps its words, as the contract says.
        assertEquals("Hi", ThirdPartyTiles.publish(emptyMap(), "com.other", "Hi", "x", 1, 1L).getValue("com.other").title)
    }

    @Test fun theManifestKeepsThePageApartFromOtherApps() {
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        val activity = Regex("<activity[^>]*MetroGramActivity[^>]*/>", RegexOption.DOT_MATCHES_ALL).find(manifest)?.value
        assertTrue("activity declared", activity != null)
        assertTrue(activity!!, "android:exported=\"false\"" in activity)
    }
}
