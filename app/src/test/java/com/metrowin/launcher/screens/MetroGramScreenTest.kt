package com.metrowin.launcher.screens

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.metrowin.launcher.data.AppRepository
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.data.MetroGram
import com.metrowin.launcher.data.MetroGramFlow
import com.metrowin.launcher.data.MetroGramJob
import com.metrowin.launcher.data.MetroGramRelease
import com.metrowin.launcher.data.MetroGramWhy
import com.metrowin.launcher.data.ThirdPartyTiles
import com.metrowin.launcher.data.TileFeed
import com.metrowin.launcher.metrogram.MetroGramActivity
import com.metrowin.launcher.metrogram.MetroGramScreen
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private class Reply(url: URL, private val code: Int, private val body: ByteArray = ByteArray(0)) : HttpURLConnection(url) {
    override fun connect() {}
    override fun disconnect() {}
    override fun usingProxy() = false
    override fun getResponseCode() = code
    override fun getHeaderField(name: String?): String? = null
    override fun getInputStream() = body.inputStream()
    override fun getErrorStream() = body.inputStream()
    override fun getContentLengthLong() = body.size.toLong()
}

/** The page of MetroGram on a phone, the tile in the app list, the number on it, and the download as a whole: GitHub is made up, no network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xhdpi")
class MetroGramScreenTest : ScreenshotBase() {
    private val repo = "developerkenshi-coder/MetroGram-Project"
    private val apkUrl = "https://github.com/$repo/releases/download/v0.2.0/MetroGram-0.2.0.apk"
    private val apk = ByteArray(4000) { it.toByte() }
    private val release = MetroGramRelease("0.2.0", "MetroGram-0.2.0.apk", apkUrl, apk.size.toLong(), "$apkUrl.sha256")
    private var requests = ArrayList<String>()
    private val oldDefault = Http.default

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val latest = """{"tag_name":"v0.2.0","assets":[{"name":"MetroGram-0.2.0.apk","browser_download_url":"$apkUrl","size":${apk.size}},{"name":"MetroGram-0.2.0.apk.sha256","browser_download_url":"$apkUrl.sha256","size":90}]}"""

    /** GitHub as the test wants it: [none] means no release yet (404), [offline] no network; the file says [sum] for its checksum. */
    private fun github(none: Boolean = false, offline: Boolean = false, sum: String = sha(apk)) {
        Http.default = { url ->
            requests += url.toString()
            when {
                offline -> throw IOException("down")
                url.path.endsWith("/releases/latest") -> if (none) Reply(url, 404, """{"message":"Not Found"}""".toByteArray()) else Reply(url, 200, latest.toByteArray())
                url.toString().endsWith(".sha256") -> Reply(url, 200, "$sum  MetroGram-0.2.0.apk\n".toByteArray())
                else -> Reply(url, 200, apk)
            }
        }
    }

    @Before fun still() { Http.pause = {}; Http.online = { true }; MetroGramFlow.reset() }
    @After fun restore() { Http.default = oldDefault; Http.pause = { Thread.sleep(it) }; MetroGramFlow.reset() }

    private fun open(onBack: () -> Unit = {}) {
        show { MetroGramScreen(onBack) }
        compose.mainClock.autoAdvance = true
    }

    private fun waitFor(tag: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun install(version: String = "0.1.0") {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = MetroGram.PACKAGE; versionName = version; longVersionCode = 1
            applicationInfo = ApplicationInfo().apply { packageName = MetroGram.PACKAGE }
        })
    }

    // ---- the page ----

    @Test fun withNoReleaseThePageSaysSoKindlyAndGoBackCloses() {
        github(none = true)
        var closed = false
        open { closed = true }
        waitFor("mg:status")
        compose.onNodeWithTag("mg:status").assertTextContains("No release of MetroGram is published yet", substring = true)
        compose.onNodeWithTag("mg:title").assertTextContains("metrogram")
        compose.onNodeWithTag("mg:source").assertTextContains("github.com/developerkenshi-coder/MetroGram-Project", substring = true)
        compose.onNodeWithTag("mg:action").assertTextContains("Try again")
        compose.onNodeWithTag("mg:link").performClick()
        assertEquals("https://github.com/$repo/releases/latest", shadowOf(context as android.app.Application).nextStartedActivity.dataString)
        compose.onNodeWithTag("mg:back").assertTextContains("Go back")
        compose.onNodeWithTag("mg:back").performClick()
        assertTrue(closed)
        assertEquals("only the look at the release went out, no file", 1, requests.size)
    }

    @Test fun withNoConnectionThePageSaysSo() {
        github(offline = true)
        open()
        waitFor("mg:status")
        compose.onNodeWithTag("mg:status").assertTextContains("No connection", substring = true)
    }

    @Test fun aReleaseShowsTheSourceTheFileItsSizeAndTheVersionBeforeAnythingIsDownloaded() {
        github()
        open()
        waitFor("mg:file")
        compose.onNodeWithTag("mg:file").assertTextContains("MetroGram-0.2.0.apk", substring = true)
        compose.onNodeWithTag("mg:source").assertIsDisplayed()
        compose.onNodeWithTag("mg:action").assertTextContains("Download")
        assertEquals("nothing but the look went out", listOf("https://api.github.com/repos/$repo/releases/latest"), requests)
    }

    @Test fun downloadWithoutTheRightToInstallExplainsAndDownloadsNothing() {
        github()
        open()
        waitFor("mg:file")
        compose.onNodeWithTag("mg:action").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("mg:status").assertTextContains("Android must first allow the launcher to install apps", substring = true)
        compose.onNodeWithTag("mg:action").assertTextContains("Open settings")
        assertEquals(MetroGramJob.Idle, MetroGramFlow.job.value)
        assertEquals(1, requests.size)
    }

    @Test fun anInstalledMetroGramOffersOpenAndUpdateWhenTheReleaseIsNewer() {
        github()
        install("0.1.0")
        open()
        waitFor("mg:update")
        compose.onNodeWithTag("mg:status").assertTextContains("MetroGram 0.1.0 is on this phone", substring = true)
        compose.onNodeWithTag("mg:action").assertTextContains("Open")
        compose.onNodeWithTag("mg:update").assertTextContains("Update")
    }

    // ---- the download as a whole ----

    private fun runDownload(): MetroGramJob {
        MetroGramFlow.start(context, release, Http.default)
        val end = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end && MetroGramFlow.job.value.let { it is MetroGramJob.Downloading || it == MetroGramJob.Verifying }) Thread.sleep(20)
        return MetroGramFlow.job.value
    }

    @Test fun aFileThatDoesNotMatchItsChecksumIsRefusedAndDeleted() {
        github(sum = "0".repeat(64))
        assertEquals(MetroGramJob.Stopped(MetroGramWhy.BadHash), runDownload())
        assertFalse(File(File(context.cacheDir, "metrogram"), "MetroGram.apk").exists())
    }

    @Test fun aFileThatIsNotAnApkOfMetroGramIsRefusedAndDeleted() {
        github()
        assertEquals(MetroGramJob.Stopped(MetroGramWhy.NotMetroGram), runDownload())
        assertFalse(File(File(context.cacheDir, "metrogram"), "MetroGram.apk").exists())
    }

    @Test fun noConnectionStopsTheDownloadWithoutAnInstall() {
        github(offline = true)
        assertTrue(runDownload() is MetroGramJob.Stopped)
    }

    // ---- the tile ----

    // With MetroGram installed the entry is the app itself (its package, its launcher activity): proved on the emulator, Robolectric cannot make a LauncherActivityInfo.
    @Test fun withoutMetroGramTheTileOpensThePage() {
        val without = AppRepository(context).load().single { it.id == "stock:metrogram" }
        val page = without.launch as Launch.Activity
        assertEquals(ComponentName(context, MetroGramActivity::class.java), page.component)
        assertEquals("MetroGram", without.label)

    }

    // ---- the number on the tile ----

    private fun publish(count: Int, text: String = "see you at 8", enabled: Boolean = true, caller: String = MetroGram.PACKAGE): Bundle =
        TileFeed.handle(context, enabled, caller, ThirdPartyTiles.METHOD_PUBLISH, Bundle().apply { putString("title", "Anna"); putString("text", text); putInt("count", count) }, now = 1_000L)

    @Test fun theNumberPublishedByMetroGramBecomesTheBadgeAndNeverItsWords() {
        TileFeed.clearAll(context)
        assertTrue(publish(7).getBoolean(ThirdPartyTiles.KEY_ACCEPTED))
        val tile = TileFeed.tiles.value.getValue(MetroGram.PACKAGE)
        assertEquals(listOf("", "", 7), listOf(tile.title, tile.text, tile.count))
        assertEquals(mapOf(MetroGram.PACKAGE to 7), ThirdPartyTiles.counts(TileFeed.tiles.value))
        assertTrue("no text to flip to", ThirdPartyTiles.peeks(TileFeed.tiles.value).isEmpty())
        TileFeed.handle(context, true, MetroGram.PACKAGE, ThirdPartyTiles.METHOD_CLEAR, null)
        assertTrue(ThirdPartyTiles.counts(TileFeed.tiles.value).isEmpty())
    }

    @Test fun withTheSwitchOffTheNumberIsRefusedAndTold() {
        TileFeed.clearAll(context)
        val answer = publish(3, enabled = false)
        assertFalse(answer.getBoolean(ThirdPartyTiles.KEY_ACCEPTED))
        assertEquals("turned off by the user", answer.getString(ThirdPartyTiles.KEY_REASON))
    }

    @Test fun aNumberLeftBehindByAnUninstalledMetroGramIsClearedWhenTheListIsBuilt() {
        TileFeed.clearAll(context)
        publish(4)
        assertNotNull(TileFeed.tiles.value[MetroGram.PACKAGE])
        AppRepository(context).load()
        assertNull(TileFeed.tiles.value[MetroGram.PACKAGE])
    }
}
