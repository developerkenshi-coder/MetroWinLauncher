package com.metrowin.launcher.fdroid

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Looking for updates when the app is closed (F231 to F234, F245 to F249, F256, F257, F261, F264 to F267). It is a job of Android that exists only
 * while the switch is on: it asks the small signed entry first (the look at the index and the look for updates are one job, one request when
 * nothing changed), counts the updates, may fetch them ahead (F248) or inside the night window (F246) and tells the user with one notification a
 * day (F234). It installs by itself only through Shizuku and only inside the night window; otherwise the user confirms (F247).
 */
object FdBackground {
    private const val JOB_ID = 7313
    const val CHANNEL = "fdroid_updates"
    const val CHANNEL_IMPORTANT = "fdroid_important"
    private const val NOTIFICATION = 7314
    private const val HOUR_MS = 3_600_000L

    /** Plans the job when the switch is on and takes it away when it is off; changing a choice plans it again. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val store = FdStore(context)
        if (!store.on(FdOption.BgUpdates)) { scheduler.cancel(JOB_ID); return }
        // With the night window the job wakes every hour and does nothing outside it: the clock decides, not Android.
        val every = if (store.on(FdOption.Night)) HOUR_MS else store.bgHours.coerceIn(1, 168) * HOUR_MS
        val wifi = store.on(FdOption.BgWifi)
        val charge = store.on(FdOption.BgCharge)
        val old = scheduler.getPendingJob(JOB_ID)
        if (old != null && old.intervalMillis == every && old.isRequireCharging == charge && (old.networkType == JobInfo.NETWORK_TYPE_UNMETERED) == wifi) return
        runCatching {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, FdUpdateJob::class.java))
                    .setPeriodic(every)
                    .setRequiredNetworkType(if (wifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                    .setRequiresCharging(charge)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    /** The charge in percent and whether the phone is plugged in. */
    fun battery(context: Context): Pair<Int, Boolean> {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        return (if (level < 0) 100 else level * 100 / scale) to plugged
    }

    fun allowed(context: Context, store: FdStore = FdStore(context)): Boolean {
        val (percent, charging) = battery(context)
        val saver = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        return FdUpdates.backgroundAllowed(store.on(FdOption.Travel), store.on(FdOption.BatteryGuard), percent, charging, saver)
    }

    /** The updates the user may be told of: for apps on the phone that are not from the system, not put away (F237 to F239). */
    fun pending(context: Context, db: FdDb = FdDb.of(context), store: FdStore = FdStore(context)): List<FdUpdate> {
        val installed = FdUpdates.installedMap(context)
        val system = systemApps(context)
        val catalog = db.list(FdDb.Request(sort = FdSort.Updated))
        return FdUpdates.analyze(context, db, store, updatable(catalog, installed).filter { it.id !in system }, installed).filter { it.hide == FdHide.None }
    }

    /** The packages that come with the phone and were not updated since (they are not installed from here, F179). */
    fun systemApps(context: Context): Set<String> = context.packageManager.getInstalledPackages(0).filter { p ->
        p.applicationInfo?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0 } == true
    }.map { it.packageName }.toSet()

    /** Counts the updates again for the tile of Start (F256, F257): how many, and the names. Nothing leaves the phone. */
    fun refreshFace(context: Context) {
        val list = pending(context).filter { !it.signature }
        val store = FdStore(context)
        store.setUpdates(list.map { it.app })
    }

    /** Blocking, off the main thread; the whole job. */
    fun run(context: Context, isStopped: () -> Boolean) {
        val store = FdStore(context)
        if (!store.on(FdOption.BgUpdates) || !allowed(context, store)) return
        val now = System.currentTimeMillis()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = store.on(FdOption.Night)
        val inWindow = night && FdUpdates.inWindow(hour, store.nightStart, store.nightEnd)
        val due = now - store.lastLook >= store.bgHours * HOUR_MS - 10 * 60_000L
        if (due) {
            val results = FdSync.refreshAll(context)
            if (results.none { !it.second.ok }) store.lastLook = now
        }
        val db = FdDb.of(context)
        val list = pending(context, db, store).filter { !it.signature }
        store.setUpdates(list.map { it.app })
        if (isStopped()) return
        val today = now / 86_400_000L
        val nightWork = inWindow && store.nightDay != today
        // Ahead of time: on a network that does not cost, the files wait on the phone until the user wants them (F248, F246).
        if ((store.on(FdOption.Predownload) || nightWork) && FdNet.policy(context) == FdPolicy.Ok) fetch(context, store, db, list, isStopped)
        if (nightWork) {
            store.nightDay = today
            if (FdShizuku.silent(context, store)) installAll(context, list, isStopped)
        }
        val fresh = pending(context, db, store).filter { !it.signature }
        store.setUpdates(fresh.map { it.app })
        notify(context, store, fresh)
        if (store.on(FdOption.NotifyTry)) notifyTry(context, store, db)
    }

    /** Fetches the files of the updates one after the other, as the guards allow (F248). */
    private fun fetch(context: Context, store: FdStore, db: FdDb, list: List<FdUpdate>, isStopped: () -> Boolean) {
        for (u in FdUpdates.toFetch(list)) {
            if (isStopped() || !allowed(context, store) || FdNet.policy(context) != FdPolicy.Ok) return
            val app = db.get(u.app.id) ?: continue
            val file = FdTransfers.cached(context, app.id, app.versionCode)
            val part = java.io.File(file.path + ".part")
            if (StatFs(context.cacheDir.path).availableBytes < app.size * 2 + 50L * 1024 * 1024) return
            val outcome = FdSync.downloadApk(context, app, part, 500L * 1024 * 1024, true, { isStopped() }, store.speedKbps * 1024L) { _, _ -> }
            if (outcome.ok) { if (!part.renameTo(file)) { part.copyTo(file, true); part.delete() } } else if (outcome.detail == "stopped") return
        }
    }

    /** Through Shizuku, inside the window: the jobs of the transfers do the work, this waits for them (F246, F218). */
    private fun installAll(context: Context, list: List<FdUpdate>, isStopped: () -> Boolean) {
        val ids = list.filter { it.cached }.map { it.app }
        if (ids.isEmpty()) return
        FdTransfers.batch = FdBatch(ids.size)
        ids.forEach { FdTransfers.start(context, it, batch = true, ended = {}) }
        val until = System.currentTimeMillis() + 8 * 60_000L
        while (!isStopped() && System.currentTimeMillis() < until && FdTransfers.jobs.values.any { it.active }) Thread.sleep(2_000)
    }

    // ---- the notifications (F232 to F234, F247) ----

    internal fun canNotify(context: Context) = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, updateAll: Boolean, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code, Intent(context, FdroidActivity::class.java).putExtra(FdroidActivity.EXTRA_PAGE, 2).putExtra(FdroidActivity.EXTRA_UPDATE_ALL, updateAll)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** At most one notification a day for the updates, and one for each important app (F233, F234). */
    private fun notify(context: Context, store: FdStore, list: List<FdUpdate>) {
        if (list.isEmpty() || !canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.fd_notif_updates_channel), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(CHANNEL_IMPORTANT, context.getString(R.string.fd_notif_important_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val important = store.important()
        val told = store.toldImportant()
        list.filter { it.app.id in important && "${it.app.id}:${it.app.versionCode}" !in told }.forEach { u ->
            manager.notify(
                NOTIFICATION + 1 + (u.app.id.hashCode() and 0xfff),
                NotificationCompat.Builder(context, CHANNEL_IMPORTANT).setSmallIcon(R.drawable.ic_stat_fdroid).setColor(FdDownloadService.accent(context))
                    .setContentTitle(context.getString(R.string.fd_notif_important_title, u.app.name))
                    .setContentText(FdUpdates.fromTo(u)).setContentIntent(open(context, false, 1)).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET).build(),
            )
            store.tellImportant("${u.app.id}:${u.app.versionCode}")
        }
        val rest = list.filter { it.app.id !in important }
        val today = System.currentTimeMillis() / 86_400_000L
        val sig = FdUpdates.signature(rest)
        if (!FdUpdates.shouldNotify(rest.size, today, store.notifyDay, sig, store.notifySig)) return
        val ready = rest.all { it.cached }
        val lines = rest.take(8).map { it.app.name + " · " + FdUpdates.fromTo(it) }
        val title = if (ready) context.resources.getQuantityString(R.plurals.fd_notif_ready, rest.size, rest.size) else context.resources.getQuantityString(R.plurals.fd_notif_updates, rest.size, rest.size)
        manager.notify(
            NOTIFICATION,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_fdroid).setColor(FdDownloadService.accent(context)).setContentTitle(title).setContentText(lines.first())
                .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach(s::addLine) })
                .setContentIntent(open(context, false, 2)).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .addAction(0, context.getString(if (ready) R.string.fd_notif_install_all else R.string.fd_notif_update_all), open(context, true, 3)).build(),
        )
        store.notifyDay = today
        store.notifySig = sig
    }

    /** One notification for the apps of "to try" that have a release the user has not seen (F359). The first look only notes the versions: nothing is told about what was there before. */
    private fun notifyTry(context: Context, store: FdStore, db: FdDb) {
        val seen = store.trySeen()
        val now = store.toTry().mapNotNull { id -> db.get(id)?.takeIf { it.compat.isEmpty() }?.let { id to it } }
        val news = now.filter { (id, a) -> seen[id]?.let { a.versionCode > it } == true }
        store.setTrySeen(now.associate { (id, a) -> id to a.versionCode })
        if (news.isEmpty() || !canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.fd_notif_updates_channel), NotificationManager.IMPORTANCE_LOW))
        manager.notify(
            NOTIFICATION + 2,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_fdroid).setColor(FdDownloadService.accent(context)).setContentTitle(context.getString(R.string.fd_notif_try_title))
                .setContentText(news.joinToString { (_, a) -> a.name + " " + a.versionName }).setContentIntent(open(context, false, 4)).setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET).build(),
        )
    }
}

/** The job of Android behind [FdBackground]: one run, off the main thread, ended when it is done or when Android takes it back. */
class FdUpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] = scope.launch {
            try {
                FdBackground.run(applicationContext) { !isActive }
            } catch (e: Exception) {
                // The next turn tries again.
            }
            running.remove(params.jobId)
            if (isActive) jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }
}
