package com.metrowin.launcher.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the page of the release says before the download: the version, the file, its size and where its checksum is. */
data class MetroGramRelease(val version: String, val apkName: String, val apkUrl: String, val apkSize: Long, val sumUrl: String, val notes: String = "")

/** What the look at GitHub found. No release yet is an answer, not an error. */
sealed interface MetroGramLookup {
    data class Found(val release: MetroGramRelease) : MetroGramLookup
    data object NoRelease : MetroGramLookup
    data object Offline : MetroGramLookup
    data object RateLimited : MetroGramLookup
    data object Failed : MetroGramLookup
}

/** Why an install or a download stopped. Everything but [Offline] and [Failed] is a refusal: nothing was installed. */
enum class MetroGramWhy { Offline, Failed, NoKey, BadHash, NotMetroGram, WrongSigner, Older }

/** What the download is doing now. [Stopped] stays until the user tries again or goes back. */
sealed interface MetroGramJob {
    data object Idle : MetroGramJob
    data class Downloading(val percent: Int) : MetroGramJob
    data object Verifying : MetroGramJob
    data object Installing : MetroGramJob
    data class Stopped(val why: MetroGramWhy) : MetroGramJob
}

/** The MetroGram that is on the phone. */
data class MetroGramInstalled(val name: String, val code: Long)

/** What is read from an APK without installing it. [signers] are the SHA-256 of its certificates, in lower-case hex. */
class MetroGramApk(val packageName: String, val code: Long, val signers: List<String>)

/** What the page shows, decided from what is known (see [MetroGram.page]). */
sealed interface MetroGramPage {
    data object Checking : MetroGramPage
    data object NoRelease : MetroGramPage
    data object Offline : MetroGramPage
    data object RateLimited : MetroGramPage
    data object LookupFailed : MetroGramPage
    data class Ready(val release: MetroGramRelease) : MetroGramPage
    data class Busy(val job: MetroGramJob) : MetroGramPage
    data class Problem(val why: MetroGramWhy, val release: MetroGramRelease?) : MetroGramPage

    /** [update] is the newer release, when there is one. */
    data class Installed(val installed: MetroGramInstalled, val update: MetroGramRelease?) : MetroGramPage
}

/**
 * MetroGram, the Telegram client that is an app of its own, and how the launcher gets it: the latest release of its GitHub repository,
 * downloaded only when the user presses Download. HTTPS only, the one API address and the files of that repository (and the signed
 * address GitHub moves them to), a size limit, and before anything is installed: the SHA-256 of the file must be the one of the release,
 * the package must be [PACKAGE], the certificate must be the one pinned in [METROGRAM_CERT_SHA256], and the version must not go down.
 */
object MetroGram {
    const val ID = "metrogram"
    const val PACKAGE = "com.metrowin.metrogram"
    const val SOURCE = "github.com/developerkenshi-coder/MetroGram-Project"
    private const val REPO = "/developerkenshi-coder/MetroGram-Project"
    /** The page of the latest release, for the browser: changelog and files. */
    const val LATEST_PAGE = "https://$SOURCE/releases/latest"
    const val LATEST = "https://api.github.com/repos$REPO/releases/latest"
    private const val DOWNLOADS = "$REPO/releases/download/"
    private const val MAX_NOTES = 4000
    const val MAX_APK_BYTES = 150L * 1024 * 1024

    /** The only places a request may go (checked again after each redirect): the one release address, this repository's files, and the signed addresses GitHub moves a file to. */
    fun mayReach(url: URL): Boolean = url.userInfo == null && when (url.host) {
        "api.github.com" -> url.path == "/repos$REPO/releases/latest"
        "github.com" -> url.path.startsWith(DOWNLOADS)
        "objects.githubusercontent.com", "release-assets.githubusercontent.com" -> true
        else -> false
    }

    /** The release in the answer of GitHub: not a draft or a test version, with the APK for every phone, `MetroGram-<version>.apk` (the release also has one for each processor), and its `.sha256`, both of this repository. */
    fun parse(json: String): MetroGramRelease? = runCatching {
        val root = JSONObject(json)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) return@runCatching null
        val version = root.getString("tag_name").removePrefix("v")
        if (AppUpdate.numbers(version) == null) return@runCatching null
        val assets = root.getJSONArray("assets")
        val files = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.getString("browser_download_url").startsWith("https://github.com$DOWNLOADS") }
        val apk = files.firstOrNull { it.getString("name") == "MetroGram-$version.apk" } ?: return@runCatching null
        val sum = files.firstOrNull { it.getString("name") == apk.getString("name") + ".sha256" } ?: return@runCatching null
        val size = apk.getLong("size")
        if (size !in 1..MAX_APK_BYTES) return@runCatching null
        MetroGramRelease(version, apk.getString("name"), apk.getString("browser_download_url"), size, sum.getString("browser_download_url"), root.optString("body"))
    }.getOrNull()

    /** The notes of a release as plain text: English first, and the Italian ones, folded under "Italiano" in a details block, when [language] is "it". */
    fun notes(body: String, language: String): String {
        val text = body.replace("\r", "")
        val italian = if (language == "it") Regex("""<summary>[^\n]*Italiano[^\n]*</summary>(.*?)</details>""", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1) else null
        return (italian ?: text.substringBefore("<details>"))
            .replace(Regex("""(?m)^#+\s+"""), "").replace(Regex("""(?m)^[-*]\s+"""), "• ").replace("**", "").replace("`", "")
            .trim().take(MAX_NOTES)
    }

    /** Blocking. The latest release, asked of GitHub (nothing else is sent). */
    fun lookup(open: (URL) -> HttpURLConnection = Http.default): MetroGramLookup =
        when (val reply = Http.fetch(HttpRequest(LATEST, ::mayReach, headers = mapOf("Accept" to "application/vnd.github+json"), maxBytes = 512 * 1024, retries = 0), open)) {
            is HttpReply.Body -> parse(reply.text)?.let { MetroGramLookup.Found(it) } ?: MetroGramLookup.NoRelease
            HttpReply.Offline -> MetroGramLookup.Offline
            is HttpReply.Status -> when (reply.code) {
                404 -> MetroGramLookup.NoRelease
                403, 429 -> MetroGramLookup.RateLimited
                else -> MetroGramLookup.Failed
            }
            else -> MetroGramLookup.Failed
        }

    /** What the page shows. A running or stopped job comes first, then the app on the phone, then what GitHub said. */
    fun page(installed: MetroGramInstalled?, lookup: MetroGramLookup?, job: MetroGramJob): MetroGramPage {
        val release = (lookup as? MetroGramLookup.Found)?.release
        return when {
            job is MetroGramJob.Downloading || job == MetroGramJob.Verifying || job == MetroGramJob.Installing -> MetroGramPage.Busy(job)
            installed != null -> MetroGramPage.Installed(installed, release?.takeIf { AppUpdate.isNewer(it.version, installed.name) })
            job is MetroGramJob.Stopped -> MetroGramPage.Problem(job.why, release)
            lookup == null -> MetroGramPage.Checking
            release != null -> MetroGramPage.Ready(release)
            else -> when (lookup) {
                MetroGramLookup.Offline -> MetroGramPage.Offline
                MetroGramLookup.RateLimited -> MetroGramPage.RateLimited
                MetroGramLookup.Failed -> MetroGramPage.LookupFailed
                else -> MetroGramPage.NoRelease
            }
        }
    }

    /** The hex of a certificate pin as it is compared: no colons or spaces, lower case; null when it is not 64 hex digits (not set up). */
    fun pin(value: String): String? = value.filter { it != ':' && !it.isWhitespace() }.lowercase().takeIf { Regex("[0-9a-f]{64}").matches(it) }

    /**
     * The checks before an install, in this order: the checksum of the release, that it is MetroGram, that a key is pinned, that the file
     * is signed by that key alone, and that the version does not go down. Null when everything is right.
     */
    fun check(sha256: String, expected: String, apk: MetroGramApk?, pinned: String, installedCode: Long?): MetroGramWhy? {
        if (sha256 != expected.lowercase()) return MetroGramWhy.BadHash
        if (apk == null || apk.packageName != PACKAGE) return MetroGramWhy.NotMetroGram
        val key = pin(pinned) ?: return MetroGramWhy.NoKey
        if (apk.signers.size != 1 || apk.signers[0] != key) return MetroGramWhy.WrongSigner
        if (installedCode != null && apk.code < installedCode) return MetroGramWhy.Older
        return null
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** The MetroGram on the phone, or null. */
    fun installed(context: Context): MetroGramInstalled? = runCatching {
        context.packageManager.getPackageInfo(PACKAGE, 0).let { MetroGramInstalled(it.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(it)) }
    }.getOrNull()

    /** The package, version and certificates of an APK file, read by Android (which also checks the signature of the file); null when it cannot be read. */
    @Suppress("DEPRECATION")
    fun inspect(context: Context, file: File): MetroGramApk? = runCatching {
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info: PackageInfo = context.packageManager.getPackageArchiveInfo(file.path, flag) ?: return@runCatching null
        val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        MetroGramApk(info.packageName, PackageInfoCompat.getLongVersionCode(info), certs.orEmpty().map { sha(it.toByteArray()) })
    }.getOrNull()

    /** True when the MetroGram on the phone is signed with [METROGRAM_CERT_SHA256] and nothing else. */
    @Suppress("DEPRECATION")
    fun signedByUs(context: Context): Boolean = runCatching {
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = context.packageManager.getPackageInfo(PACKAGE, flag)
        val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        certs.orEmpty().map { sha(it.toByteArray()) } == listOf(pin(METROGRAM_CERT_SHA256))
    }.getOrDefault(false)

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** What the download of the file came to. */
    sealed interface Fetched {
        data class Done(val expected: String) : Fetched
        data class Stopped(val why: MetroGramWhy?) : Fetched
    }

    /**
     * Blocking. The checksum of the release (a few bytes) and then the APK into [target], saying through [onProgress] how far it is (0 to 100).
     * Calling [cancelled] true ends it. Done carries the checksum the file must have; the file is not checked here. [Fetched.Stopped] with a null reason is a cancel.
     */
    fun fetch(
        release: MetroGramRelease, target: File, onProgress: (Int) -> Unit, cancelled: () -> Boolean = { false }, open: (URL) -> HttpURLConnection = Http.default,
    ): Fetched {
        val sums = Http.fetch(HttpRequest(release.sumUrl, ::mayReach, maxBytes = 4 * 1024), open) as? HttpReply.Body ?: return Fetched.Stopped(MetroGramWhy.Failed)
        val expected = AppUpdate.checksumFor(sums.text, release.apkName) ?: return Fetched.Stopped(MetroGramWhy.BadHash)
        target.parentFile?.mkdirs()
        var last = -1
        val reply = try {
            Http.download(HttpRequest(release.apkUrl, ::mayReach, readMs = 20_000), target, release.apkSize.coerceAtMost(MAX_APK_BYTES), onProgress = { done, total ->
                if (cancelled()) throw CancellationException()
                val size = if (total > 0) total else release.apkSize
                val percent = (done * 100 / size).toInt().coerceIn(0, 100)
                if (percent != last) { last = percent; onProgress(percent) }
            }, open = open)
        } finally {
            File(target.parentFile, target.name + ".part").delete()
        }
        return when {
            cancelled() -> Fetched.Stopped(null)
            reply is HttpReply.Body && target.length() == release.apkSize -> Fetched.Done(expected)
            reply == HttpReply.Offline -> Fetched.Stopped(MetroGramWhy.Offline)
            else -> Fetched.Stopped(MetroGramWhy.Failed)
        }
    }
}

/** The one download of MetroGram that can run, kept here so it goes on while the page is turned or left. The file lives in the private cache and is deleted at the end. */
object MetroGramFlow {
    private val _job = MutableStateFlow<MetroGramJob>(MetroGramJob.Idle)
    val job: StateFlow<MetroGramJob> = _job.asStateFlow()

    @Volatile private var cancel = false

    private fun busy() = _job.value.let { it is MetroGramJob.Downloading || it == MetroGramJob.Verifying }

    fun cancel() { cancel = true }

    /** Back to nothing: the page was left, or the app is on the phone now. */
    fun reset() { if (!busy()) _job.value = MetroGramJob.Idle }

    /** The answer of the installer of Android (see `UpdateResultReceiver`): the install ended, whether it worked or the user said no. Waiting for the confirmation is not the end. */
    fun installEnded(pending: Boolean) { if (!pending && _job.value == MetroGramJob.Installing) _job.value = MetroGramJob.Idle }

    /** Starts the download of [release]. Does nothing when one runs. */
    fun start(context: Context, release: MetroGramRelease, open: (URL) -> HttpURLConnection = Http.default) {
        if (busy()) return
        val app = context.applicationContext
        cancel = false
        _job.value = MetroGramJob.Downloading(0)
        thread(name = "metrogram-download") {
            val file = File(File(app.cacheDir, "metrogram"), "MetroGram.apk")
            _job.value = try {
                work(app, release, file, open)
            } catch (e: Exception) {
                MetroGramJob.Stopped(MetroGramWhy.Failed)
            } finally {
                file.delete()
            }
        }
    }

    private fun work(app: Context, release: MetroGramRelease, file: File, open: (URL) -> HttpURLConnection): MetroGramJob {
        file.delete()
        val fetched = MetroGram.fetch(release, file, { _job.value = MetroGramJob.Downloading(it) }, { cancel }, open)
        if (fetched !is MetroGram.Fetched.Done) return (fetched as MetroGram.Fetched.Stopped).why?.let { MetroGramJob.Stopped(it) } ?: MetroGramJob.Idle
        _job.value = MetroGramJob.Verifying
        val why = MetroGram.check(MetroGram.sha256(file), fetched.expected, MetroGram.inspect(app, file), METROGRAM_CERT_SHA256, MetroGram.installed(app)?.code)
        if (why != null) return MetroGramJob.Stopped(why)
        // The installer copies the file, so it can go as soon as the session is made.
        return if (UpdateInstaller.install(app, file, MetroGram.PACKAGE)) MetroGramJob.Installing else MetroGramJob.Stopped(MetroGramWhy.Failed)
    }
}
