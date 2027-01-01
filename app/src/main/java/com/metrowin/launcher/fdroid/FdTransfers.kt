package com.metrowin.launcher.fdroid

import androidx.core.content.pm.PackageInfoCompat

import android.content.Context
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.R
import com.metrowin.launcher.data.UpdateInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Where a download stands (F172). */
enum class FdPhase { WaitingWifi, Queued, Downloading, Paused, Verifying, Installing, Done, Failed, WaitingPermission, Retrying }

/** What the job is for: put the app on the phone, or only fetch the file to keep or to save where the user says (F222, F223). */
enum class FdMode { Install, Save }

/** One app being fetched: what the screens read, and what the worker writes. */
class FdJob(val app: FdApp, val version: FdVersion?, val allowDowngrade: Boolean, val open: Boolean) {
    var phase by mutableStateOf(FdPhase.Queued)
    var done by mutableLongStateOf(0L)
    var total by mutableLongStateOf(0L)
    /** Bytes a second, smoothed; 0 until known (F193). */
    var speed by mutableLongStateOf(0L)
    var error by mutableStateOf(FdError.None)
    /** A string resource that says why it failed, or 0 (F176, F195). */
    var reason by mutableStateOf(0)
    var detail by mutableStateOf("")
    var hash by mutableStateOf("")
    /** Android waits for the user to confirm (F207); the install waits for the turn of the one before (F203); Shizuku does it without a question (F217). */
    var confirming by mutableStateOf(false)
    var waitingTurn by mutableStateOf(false)
    var viaShizuku by mutableStateOf(false)
    /** A string resource that adds a word to the state, for instance why Shizuku was not used, or 0. */
    var note by mutableIntStateOf(0)
    /** The permissions of the downloaded APK that the catalog did not list, or "" (FD19). */
    var permWarn by mutableStateOf("")
    /** The waiting for Wi-Fi is because of the monthly limit on a network that costs, not of the size (F262). */
    var limited = false
    @Volatile var stop = 0 // 0 go on, 1 pause, 2 cancel
    @Volatile var anyNetwork = false
    var mode = FdMode.Install
    /** The user of the phone to install for, or -1 for the one of the app (F284). */
    var user = -1
    /** An APK the user picked: nothing is fetched, the same checks run (F225). */
    var local: File? = null
    var saveTo: Uri? = null
    var session = -1
    var file: File? = null
    var batch = false
    var retries = 0
    var retryAt = 0L
    /** What was on the phone when the job began (F220, F259, F269). */
    var haveCode = 0L
    var haveName = ""
    /** The place in the queue (FG67): the smaller goes first. Set when the job is made, changed by the user with [FdTransfers.move]. */
    var rank by mutableIntStateOf(0)

    val percent get() = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
    val active get() = phase == FdPhase.Queued || phase == FdPhase.Downloading || phase == FdPhase.Verifying || phase == FdPhase.Installing || phase == FdPhase.Retrying
    /** Seconds left at the speed so far, or -1 (F193). */
    val etaSeconds get() = if (speed > 0 && total > done) ((total - done) / speed).toInt() else -1
    val release get() = version?.name ?: app.versionName
    val code get() = version?.code ?: app.versionCode
    val kind get() = when { local != null -> "file"; haveCode > 0 -> "update"; else -> "install" }
}

/** How an update of many apps went: how many are done, which failed (F218). */
class FdBatch(val total: Int) {
    var ok by mutableIntStateOf(0)
    val failed = mutableStateListOf<String>()
    val done get() = ok + failed.size
}

/**
 * The apps being fetched, by package, held here and not by a screen, so a download goes on when the user goes back, and every page sees the same
 * thing (F88, F172). At most two run at once, the rest wait their turn (F186). A part left by a broken network is carried on (F187); a big file waits
 * for a network that does not cost when the user asked (F190). The foreground service [FdDownloadService] keeps the process alive and shows the
 * notification (F188, F189). The APK that arrived is checked against what was expected (F194 to F197), then handed to Shizuku when it can install
 * without a question, else to Android; only one confirmation screen is open at a time (F203), and the job ends when Android says how it went (F207, F208).
 */
object FdTransfers {
    val jobs = mutableStateMapOf<String, FdJob>()
    /** The update of many apps under way or just done, for the summary (F218). */
    var batch by mutableStateOf<FdBatch?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val MAX_APK = 500L * 1024 * 1024
    private const val PARALLEL = 2
    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())

    /** The install that waits for a decision of the user, and the ones that wait for its end (F203, F211). */
    private var installing: FdJob? = null
    private val installQueue = ArrayDeque<FdJob>()

    /** The switch "only the catalog" as the screen last read it, for the places that draw a button and have no store at hand (F500). */
    @Volatile var catalogOnly = false

    /** What to do when the permission to install apps is given (F209, F210). */
    @Volatile var afterPermission: (() -> Unit)? = null

    /** Percent of each package being downloaded, for the screens that only draw a bar. */
    val active: Map<String, Int> get() = jobs.filterValues { it.phase == FdPhase.Downloading || it.phase == FdPhase.Queued }.mapValues { it.value.percent }

    fun apkDir(context: Context) = File(context.cacheDir, "fdroid-apk").apply { mkdirs() }

    /** Where the files that were only downloaded are kept for the user (F222, F201). */
    fun savedDir(context: Context) = File(context.filesDir, "fdroid-saved").apply { mkdirs() }

    /** Where an APK taken off the phone waits to be shared (F202). */
    fun exportDir(context: Context) = File(context.cacheDir, "fdroid-export").apply { mkdirs() }

    /** The file an app's APK is kept in once it is whole and checked (F200). */
    fun cached(context: Context, id: String, code: Long) = File(apkDir(context), "$id-$code.apk")

    /** What was said at the end, shown as a message on the main thread. */
    fun interface Ended { fun done(job: FdJob) }

    /** Asks for [app] (or its release [version]) to be fetched, checked and handed to the installer. Nothing happens when it is on its way. */
    fun start(
        context: Context, app: FdApp, version: FdVersion? = null, allowDowngrade: Boolean = false, open: Boolean = false, mode: FdMode = FdMode.Install, user: Int = -1,
        local: File? = null, saveTo: Uri? = null, batch: Boolean = false, ended: Ended,
    ) {
        val ctx = context.applicationContext
        // A phone set to look and not to install (F500).
        if (FdStore(ctx).on(FdOption.CatalogOnly)) return
        synchronized(lock) {
            if (jobs[app.id]?.let { it.active || it.phase == FdPhase.Paused || it.phase == FdPhase.WaitingWifi || it.phase == FdPhase.WaitingPermission } == true) return
            val store = FdStore(ctx)
            val job = FdJob(app, version, allowDowngrade, open || store.on(FdOption.OpenAfter))
            job.mode = mode; job.user = user; job.local = local; job.saveTo = saveTo; job.batch = batch
            FdInstall.installed(ctx, app.id)?.let { job.haveCode = PackageInfoCompat.getLongVersionCode(it); job.haveName = it.versionName.orEmpty() }
            job.rank = ++rankCounter
            jobs[app.id] = job
            val size = version?.size ?: app.size
            if (mode == FdMode.Install && local == null) store.addPending(FdPending(app.id, job.code, allowDowngrade, job.open, user))
            if (local == null && !cached(ctx, app.id, job.code).exists()) {
                FdLedger.flush()
                val metered = FdNet.policy(ctx) != FdPolicy.Ok
                val over = metered && FdLedger.overLimit(store.dataLimitMb, store.dataUsed(FdLedger.monthKey(System.currentTimeMillis())).second, size)
                if (over || (store.on(FdOption.WifiBig) && size >= store.bigMb * 1024L * 1024L && metered)) {
                    job.phase = FdPhase.WaitingWifi
                    job.limited = over
                    job.total = size
                    waitForWifi(ctx)
                }
            }
            endedBy[app.id] = ended
        }
        FdDownloadService.ensure(ctx)
        pump(ctx)
    }

    private val endedBy = HashMap<String, Ended>()
    private var rankCounter = 0

    /** Moves a download that waits one place up or down the queue (FG67); the ones that are going are not moved. */
    fun move(id: String, up: Boolean) = synchronized(lock) {
        val waiting = jobs.values.filter { it.phase == FdPhase.Queued || it.phase == FdPhase.Paused }.sortedBy { it.rank }
        val ranks = waiting.map { it.rank }
        FdG2.moved(waiting.map { it.app.id }, id, up).forEachIndexed { k, who -> jobs[who]?.rank = ranks[k] }
    }

    /** Starts what waits, as long as fewer than two are on their way. */
    private fun pump(ctx: Context) {
        synchronized(lock) {
            while (jobs.values.count { it.phase == FdPhase.Downloading || it.phase == FdPhase.Verifying } < PARALLEL) {
                val next = jobs.values.filter { it.phase == FdPhase.Queued && it.stop == 0 }.minByOrNull { it.rank } ?: break
                next.phase = FdPhase.Downloading
                scope.launch { run(ctx, next) }
            }
        }
    }

    fun pause(id: String) { jobs[id]?.let { if (it.phase == FdPhase.Downloading || it.phase == FdPhase.Queued) { it.stop = 1; if (it.phase == FdPhase.Queued) it.phase = FdPhase.Paused } } }

    fun pauseAll() = jobs.keys.toList().forEach(::pause)

    fun cancel(context: Context, id: String) {
        val job = jobs[id] ?: return
        job.stop = 2
        if (job.phase != FdPhase.Downloading && job.phase != FdPhase.Verifying) { jobs.remove(id); partOf(context, job).delete(); FdStore(context).removePending(id) }
    }

    fun cancelAll(context: Context) = jobs.keys.toList().forEach { cancel(context, it) }

    /** An install that was handed to Android and is not wanted any more: the session is given up and the job ends (F214). */
    fun cancelInstall(context: Context, id: String) {
        val job = jobs[id] ?: return
        if (job.phase != FdPhase.Installing) return
        queueOut(job)
        if (job.session >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(job.session) }
        job.reason = R.string.fd_fail_aborted
        end(context.applicationContext, job, "st:" + PackageInstaller.STATUS_FAILURE_ABORTED, FdPhase.Failed)
    }

    /** Takes a paused or failed download up again from where it stopped (F112, F187). */
    fun resume(context: Context, id: String) {
        val job = jobs[id] ?: return
        if (job.phase != FdPhase.Paused && job.phase != FdPhase.Failed && job.phase != FdPhase.WaitingPermission && job.phase != FdPhase.Retrying) return
        job.stop = 0; job.error = FdError.None; job.reason = 0; job.detail = ""; job.note = 0; job.confirming = false; job.phase = FdPhase.Queued
        FdStore(context).addPending(FdPending(id, job.code, job.allowDowngrade, job.open, job.user))
        FdDownloadService.ensure(context.applicationContext)
        pump(context.applicationContext)
    }

    /** "Download anyway": a download that waits for Wi-Fi goes on over the network there is (F190). */
    fun force(context: Context, id: String) {
        val job = jobs[id] ?: return
        job.anyNetwork = true
        if (job.phase == FdPhase.WaitingWifi) { job.phase = FdPhase.Queued; pump(context.applicationContext) }
    }

    fun dismiss(id: String) { jobs[id]?.let { if (it.phase == FdPhase.Done || it.phase == FdPhase.Failed) jobs.remove(id) } }

    private fun partOf(context: Context, job: FdJob) = File(apkDir(context), "${job.app.id}-${job.code}.apk.part")

    private fun finish(job: FdJob, phase: FdPhase) { job.phase = phase; jobs[job.app.id] = job }

    /** The end of a job: the state, the line of the log (F220), what the batch counts (F218), a touch and a chime (F229), and the word to the screen. */
    private fun end(ctx: Context, job: FdJob, result: String, phase: FdPhase) {
        val store = FdStore(ctx)
        val id = job.app.id
        finish(job, phase)
        store.removePending(id)
        val ok = result == "ok" || result == "saved"
        if (job.mode == FdMode.Install) { if (ok) store.clearFailed(id) else store.setFailed(id, result) }
        store.logDownload(FdDownload(id, job.app.name, job.release, System.currentTimeMillis(), result, if (ok) job.hash else "", job.haveName, if (job.mode == FdMode.Save) "save" else job.kind))
        if (job.batch) batch?.let { b -> if (ok) b.ok++ else b.failed.add(job.app.name) }
        if (ok && store.on(FdOption.DoneFeedback) && job.mode == FdMode.Install) feedback(ctx)
        if (ok && job.mode == FdMode.Install) {
            if (job.kind == "install") store.installedCount++
            // The banner of the launcher says it is done and, for a new app, offers to put it on Start (F373, F387).
            if (store.on(FdOption.DoneFeedback)) handler.post {
                val pin = ctx.getString(R.string.fd_banner_pin)
                if (job.kind == "install") com.metrowin.launcher.ui.actioncenter.MetroToast.show(ctx, ctx.getString(R.string.fd_banner_done, job.app.name), pin) { runCatching { ctx.startActivity(com.metrowin.launcher.data.StartPin.pinPackage(ctx, id)) } }
                else com.metrowin.launcher.ui.actioncenter.MetroToast.show(ctx, ctx.getString(R.string.fd_banner_done, job.app.name))
            }
        }
        handler.post { endedBy[id]?.done(job) }
        if (ok && job.mode == FdMode.Install) scope.launch { runCatching { FdBackground.refreshFace(ctx) } }
        pump(ctx)
    }

    /** A short tap of the motor and the little chime of the launcher, unless the phone is silent (F229). */
    private fun feedback(ctx: Context) {
        runCatching {
            val audio = ctx.getSystemService(android.media.AudioManager::class.java)
            val motor = ctx.getSystemService(android.os.Vibrator::class.java)
            if (audio?.ringerMode != android.media.AudioManager.RINGER_MODE_SILENT && motor?.hasVibrator() == true) {
                // The system click on Android 10 and later, a short tick before.
                motor.vibrate(if (android.os.Build.VERSION.SDK_INT >= 29) android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_CLICK) else android.os.VibrationEffect.createOneShot(20, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            }
            if (audio?.ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL) {
                val player = com.metrowin.launcher.ui.anim.MetroSoundPlayer(ctx)
                player.prepare()
                player.play(com.metrowin.launcher.data.MetroSound.Notify, 0.6f)
                handler.postDelayed({ player.release() }, 1500)
            }
        }
    }

    /** What a failed download can be tried again for by itself: the network, not a file that is wrong or a disk that is full (F228). */
    fun retryable(error: FdError) = error == FdError.Offline || error == FdError.Dns || error == FdError.Slow || error == FdError.Http || error == FdError.Other

    /** The seconds to wait before the next try: 30, 120, 600 (F228). */
    fun retryWait(retries: Int): Long = when (retries) { 0 -> 30L; 1 -> 120L; else -> 600L }

    private fun run(ctx: Context, job: FdJob) {
        val store = FdStore(ctx)
        val id = job.app.id
        val v = job.version
        val chosen = if (v == null) job.app else FdApp(id, job.app.name, apk = v.apk, sha256 = v.sha256, size = v.size, versionName = v.name, versionCode = v.code, repo = job.app.repo, base = job.app.base, signer = v.signer)
        val file = job.local ?: cached(ctx, id, chosen.versionCode)
        val part = partOf(ctx, job)
        try {
            clean(ctx, store)
            if (job.local == null) {
                // A whole, checked file from before is used as it is (F200).
                val kept = file.exists() && FdNet.sha256Of(file) == chosen.sha256
                if (!kept) {
                    file.delete()
                    val need = chosen.size - (if (part.exists()) part.length() else 0L)
                    if (StatFs(ctx.cacheDir.path).availableBytes < need + chosen.size + 20L * 1024 * 1024) {
                        job.reason = 0; job.error = FdError.Disk; job.detail = (need + chosen.size).toString(); end(ctx, job, "fail:Disk", FdPhase.Failed); return
                    }
                    var last = System.nanoTime()
                    var lastBytes = part.takeIf { it.exists() }?.length() ?: 0L
                    val screen = ctx.getSystemService(android.os.PowerManager::class.java)
                    val holdOff = store.on(FdOption.PauseScreenOff)
                    val outcome = FdSync.downloadApk(ctx, chosen, part, MAX_APK, true, { job.stop != 0 }, store.speedKbps * 1024L) { d, t ->
                        // With the screen off the copy waits, if the user chose so; a pause or a cancel still ends it (F443).
                        while (holdOff && screen?.isInteractive == false && job.stop == 0) Thread.sleep(1_000)
                        job.done = d; job.total = t
                        val now = System.nanoTime()
                        if (now - last >= 500_000_000L) {
                            val rate = ((d - lastBytes) * 1_000_000_000L / (now - last)).coerceAtLeast(0)
                            job.speed = if (job.speed == 0L) rate else (job.speed * 7 + rate * 3) / 10
                            last = now; lastBytes = d
                        }
                    }
                    if (job.stop == 2) { part.delete(); jobs.remove(id); store.removePending(id); return }
                    if (job.stop == 1) { job.stop = 0; finish(job, FdPhase.Paused); return }
                    if (!outcome.ok) { fail(ctx, store, job, outcome.error, outcome.detail); return }
                    if (!part.renameTo(file)) { part.copyTo(file, true); part.delete() }
                }
            }
            job.speed = 0; job.done = file.length().takeIf { job.local != null } ?: chosen.size; job.total = job.done
            job.hash = if (job.local != null) FdNet.sha256Of(file) else chosen.sha256
            if (job.mode == FdMode.Save) { saveOnly(ctx, store, job, file); return }
            job.phase = FdPhase.Verifying
            val installed = FdInstall.installed(ctx, id)
            val expectedCode = if (job.local != null) FdInstall.archive(ctx, file)?.versionCode ?: chosen.versionCode else chosen.versionCode
            val expectedSigner = if (job.local != null) FdDb.of(ctx).get(id)?.signer.orEmpty() else chosen.signer
            val archive = FdInstall.archive(ctx, file)
            val verdict = FdInstallCheck.decide(
                archive, id, expectedCode, expectedSigner, installed?.let { PackageInfoCompat.getLongVersionCode(it) }, FdInstall.signersOf(installed), job.allowDowngrade,
            )
            if (verdict != FdVerdict.Ok) { file.delete(); job.reason = FdInstall.verdictRes(verdict); end(ctx, job, "fail:" + verdict.name, FdPhase.Failed); return }
            // FD19: what the APK asks for beyond what the catalog told; said in the line of the install, which goes on.
            job.permWarn = if (job.local != null) "" else FdInstallCheck.extraPermissions(archive?.permissions.orEmpty(), (v?.permissions.orEmpty()).ifEmpty { job.app.permissions }).take(6).joinToString(", ")
            job.file = file
            job.phase = FdPhase.Installing
            // Shizuku installs without the question; when it cannot, Android asks, with the same file (F217, F291).
            if (FdShizuku.silent(ctx, store)) {
                job.viaShizuku = true
                val r = FdShizuku.install(ctx, file, id, job.user, job.allowDowngrade, store)
                job.viaShizuku = false
                if (r.ok) { installDone(ctx, store, job, file); return }
                job.note = R.string.fd_sz_failed_fallback
                job.detail = r.text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            }
            if (!UpdateInstaller.mayInstall(ctx)) { finish(job, FdPhase.WaitingPermission); return }
            enqueueInstall(ctx, job)
        } catch (e: Exception) {
            fail(ctx, store, job, FdNet.classify(e, ctx), e.message.orEmpty())
        } finally {
            pump(ctx)
        }
    }

    /** A download that did not work: tried again after a wait when it was the network and the switch is on (F228), else shown as failed. */
    private fun fail(ctx: Context, store: FdStore, job: FdJob, error: FdError, detail: String) {
        job.error = error; job.detail = detail
        if (store.on(FdOption.AutoRetry) && retryable(error) && job.retries < 3 && job.stop == 0) {
            val wait = retryWait(job.retries++)
            job.retryAt = System.currentTimeMillis() + wait * 1000
            finish(job, FdPhase.Retrying)
            handler.postDelayed({ if (job.phase == FdPhase.Retrying) { job.error = FdError.None; job.phase = FdPhase.Queued; pump(ctx) } }, wait * 1000)
            return
        }
        end(ctx, job, "fail:" + error.name, FdPhase.Failed)
    }

    /** The file stays for the user: in the saved folder, or where the user said (F222, F223). */
    private fun saveOnly(ctx: Context, store: FdStore, job: FdJob, file: File) {
        val target = job.saveTo
        val ok = runCatching {
            if (target != null) ctx.contentResolver.openOutputStream(target)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
            else { file.copyTo(File(savedDir(ctx), file.name), true); true }
        }.getOrDefault(false)
        if (!store.on(FdOption.KeepApk)) file.delete()
        if (ok) end(ctx, job, "saved", FdPhase.Done) else { job.error = FdError.Disk; end(ctx, job, "fail:Disk", FdPhase.Failed) }
    }

    // ---- the install through Android ----

    private fun enqueueInstall(ctx: Context, job: FdJob) {
        synchronized(lock) { job.waitingTurn = true; installQueue.addLast(job) }
        pumpInstall(ctx)
    }

    /** One confirmation screen at a time: the next install starts when the one before has an answer (F203). */
    private fun pumpInstall(ctx: Context) {
        val job = synchronized(lock) {
            if (installing != null) return
            installQueue.removeFirstOrNull()?.also { installing = it } ?: return
        }
        job.waitingTurn = false
        val file = job.file ?: return
        val store = FdStore(ctx)
        job.session = UpdateInstaller.installSession(ctx, file, job.app.id, asStore = true, whenIdle = store.on(FdOption.WhenIdle) && FdInstall.installed(ctx, job.app.id) != null)
        if (job.session < 0) {
            job.reason = R.string.fd_install_failed
            queueOut(job)
            end(ctx, job, "install", FdPhase.Failed)
            return
        }
        // If no answer ever comes the next install is not kept waiting for ever, and this one ends as failed. One that waits for the user (confirming) stays: a
        // notification brings the user back to it (see UpdateResultReceiver).
        handler.postDelayed({
            synchronized(lock) { if (installing === job) installing = null }
            if (job.phase == FdPhase.Installing && !job.confirming) {
                if (job.session >= 0) runCatching { ctx.packageManager.packageInstaller.abandonSession(job.session) }
                job.reason = R.string.fd_fail_aborted
                end(ctx, job, "st:" + PackageInstaller.STATUS_FAILURE_ABORTED, FdPhase.Failed)
            }
            pumpInstall(ctx)
        }, 600_000L)
    }

    private fun queueOut(job: FdJob) = synchronized(lock) { if (installing === job) installing = null; installQueue.remove(job) }

    /** The answer of Android for the install of [pkg] (F207, F208); true when it was one of ours. */
    fun onInstallResult(context: Context, pkg: String, status: Int, message: String?): Boolean {
        val ctx = context.applicationContext
        val job = jobs[pkg]?.takeIf { it.phase == FdPhase.Installing } ?: return false
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> job.confirming = true
            PackageInstaller.STATUS_SUCCESS -> {
                queueOut(job)
                val have = FdInstall.installed(ctx, pkg)?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
                if (have > 0) installDone(ctx, FdStore(ctx), job, job.file) else { job.reason = R.string.fd_install_failed; end(ctx, job, "install", FdPhase.Failed) }
            }
            else -> {
                queueOut(job)
                job.reason = FdInstall.failureRes(status)
                job.detail = message.orEmpty()
                end(ctx, job, "st:$status", FdPhase.Failed)
            }
        }
        pumpInstall(ctx)
        return true
    }

    private fun installDone(ctx: Context, store: FdStore, job: FdJob, file: File?) {
        // FD12: what the app takes now, against the size of its APK, so the estimate of the page fits this phone.
        if (file != null && file.length() > 0) runCatching { FdInstall.appBytes(ctx, job.app.id)?.takeIf { it > 0 }?.let { store.addSpaceRatio(it.toDouble() / file.length()) } }
        if (file != null && !store.on(FdOption.KeepApk)) file.delete()
        end(ctx, job, "ok", FdPhase.Done)
        if (job.open) runCatching { ctx.packageManager.getLaunchIntentForPackage(job.app.id)?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)?.let(ctx::startActivity) }
    }

    /** Installs that waited for the permission to install apps go on when it is given (F210). */
    fun permissionGiven(context: Context) {
        val ctx = context.applicationContext
        if (!UpdateInstaller.mayInstall(ctx)) return
        val action = afterPermission
        afterPermission = null
        jobs.values.filter { it.phase == FdPhase.WaitingPermission }.forEach { job -> job.phase = FdPhase.Installing; enqueueInstall(ctx, job) }
        action?.invoke()
    }

    /** Installs of an APK the user picked, with the checks of any other (F225). */
    fun installFile(context: Context, file: File, ended: Ended) {
        val ctx = context.applicationContext
        val archive = FdInstall.archive(ctx, file)
        if (archive == null) { file.delete(); handler.post { com.metrowin.launcher.ui.actioncenter.MetroToast.show(ctx, R.string.fd_v_unreadable) }; return }
        val label = runCatching { ctx.packageManager.getPackageArchiveInfo(file.path, 0)?.applicationInfo?.also { it.sourceDir = file.path; it.publicSourceDir = file.path }?.loadLabel(ctx.packageManager)?.toString() }.getOrNull() ?: archive.packageName
        val app = FdDb.of(ctx).get(archive.packageName) ?: FdApp(archive.packageName, label, versionCode = archive.versionCode)
        start(ctx, FdApp(app.id, label, versionName = "", versionCode = archive.versionCode, repo = app.repo, base = app.base, signer = app.signer), local = file, ended = ended)
    }

    // ---- after the phone restarted (F230) ----

    /** Brings back as paused the installs that were under way when the process ended, to be taken up with one touch. */
    fun restore(context: Context) {
        val ctx = context.applicationContext
        val store = FdStore(ctx)
        val db = FdDb.of(ctx)
        // A session Android still holds for an app with no job behind it (the process ended while it waited for the user) is never closed by anyone: it goes.
        // The launcher's own update is another session and stays.
        val own = jobs.values.map { it.session }.toSet()
        runCatching { ctx.packageManager.packageInstaller.mySessions.filter { it.sessionId !in own && it.appPackageName != ctx.packageName }.forEach { ctx.packageManager.packageInstaller.abandonSession(it.sessionId) } }
        for (p in store.pending()) {
            if (jobs.containsKey(p.id)) continue
            val have = FdInstall.installed(ctx, p.id)?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
            val app = db.get(p.id)
            val v = db.versions(p.id).firstOrNull { it.code == p.code }
            if (app == null || (have >= p.code && !p.downgrade) || (v == null && app.versionCode != p.code)) { store.removePending(p.id); continue }
            val job = FdJob(app, v, p.downgrade, p.open)
            job.user = p.user; job.phase = FdPhase.Paused; job.total = v?.size ?: app.size
            job.haveCode = have
            job.rank = ++rankCounter
            jobs[p.id] = job
        }
    }

    // ---- what stays on the phone ----

    /** Takes away the kept APKs that are older than the days chosen, and every part that has no download behind it (F199). */
    fun clean(context: Context, store: FdStore = FdStore(context)) {
        val limit = System.currentTimeMillis() - store.apkDays * 86_400_000L
        apkDir(context).listFiles().orEmpty().forEach { f ->
            val parted = f.name.endsWith(".part")
            val waiting = jobs.values.any { it.file == f || partOf(context, it) == f }
            if (f.lastModified() < limit && !waiting && (!parted || jobs.values.none { partOf(context, it) == f })) f.delete()
        }
        exportDir(context).listFiles().orEmpty().forEach { if (it.lastModified() < System.currentTimeMillis() - 86_400_000L) it.delete() }
    }

    fun keptSize(context: Context): Long = apkDir(context).listFiles().orEmpty().sumOf { it.length() }

    fun clearKept(context: Context) = apkDir(context).listFiles().orEmpty().forEach { f -> if (jobs.values.none { partOf(context, it) == f || it.file == f }) f.delete() }

    // ---- the network ----

    private var callback: ConnectivityManager.NetworkCallback? = null

    /** When a network that does not cost comes up, the downloads that waited for one go on (F190). */
    private fun waitForWifi(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return
                jobs.values.filter { it.phase == FdPhase.WaitingWifi }.forEach { it.phase = FdPhase.Queued }
                pump(ctx)
                if (jobs.values.none { it.phase == FdPhase.WaitingWifi }) { runCatching { cm.unregisterNetworkCallback(this) }; callback = null }
            }
        }
        callback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }.onFailure { callback = null }
    }
}
