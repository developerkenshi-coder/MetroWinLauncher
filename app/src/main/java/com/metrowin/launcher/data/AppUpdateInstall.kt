package com.metrowin.launcher.data

import com.metrowin.launcher.ui.actioncenter.MetroToast
import android.app.ActivityManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import java.io.File
import kotlin.concurrent.thread

/** What the last check found, kept between runs (the check also runs by itself, with the launcher closed). */
class UpdateStore(context: Context) {
    private val prefs = Prefs.open(context, Prefs.UPDATES)

    var lastCheck: Long
        get() = prefs.getLong("lastCheck", 0L)
        set(value) = prefs.edit { putLong("lastCheck", value) }

    /** The newest release found, or null when none was. */
    var release: UpdateRelease?
        get() {
            val version = prefs.getString("version", null) ?: return null
            val apk = prefs.getString("apk", null) ?: return null
            return UpdateRelease(version, apk, prefs.getLong("size", 0L), prefs.getString("sums", null), prefs.getString("notes", "").orEmpty())
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove("version"); remove("apk"); remove("size"); remove("sums"); remove("notes")
            } else {
                putString("version", value.version).putString("apk", value.apkUrl).putLong("size", value.apkSize).putString("sums", value.sumsUrl)
                putString("notes", value.notes)
            }
        }

    /** The version the user was told about with a notification: each is told once. */
    var notified: String?
        get() = prefs.getString("notified", null)
        set(value) = prefs.edit { putString("notified", value) }
}

/** Looks for a new release, keeps what it found, and says so with a notification the first time. */
object UpdateChecker {
    private const val CHANNEL = "update"
    private const val NOTIFICATION_ID = 7301

    /** The version of the installed app, read from the package only (it works from a service, which has no screen). */
    fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    /** Blocking, off the main thread. True when GitHub answered (whether or not there is something new). */
    fun check(context: Context, installedVersion: String): Boolean {
        val store = UpdateStore(context)
        // An answer of null is "could not reach GitHub": what was found before stays.
        val latest = AppUpdate.fetchLatest() ?: return false
        store.lastCheck = System.currentTimeMillis()
        store.release = latest.takeIf { AppUpdate.isNewer(it.version, installedVersion) }
        if (store.release != null && store.notified != latest.version) notify(context, latest.version)?.also { store.notified = latest.version }
        return true
    }

    private fun notify(context: Context, version: String): Unit? {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return null
        val manager = context.getSystemService(NotificationManager::class.java) ?: return null
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_update), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_metro)
                .setContentTitle(context.getString(R.string.update_notification_title))
                .setContentText(context.getString(R.string.update_notification_text, version))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        return Unit
    }

    fun clearNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }
}

/** The check every 12 hours, run by Android when there is a connection, even with the launcher closed. */
class UpdateCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "update-check") {
            val version = UpdateChecker.installedVersion(applicationContext)
            val answered = runCatching { UpdateChecker.check(applicationContext, version) }.getOrDefault(false)
            jobFinished(params, !answered)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val JOB_ID = 7302

        /** Plans the check every 12 hours, or takes it away. Asking again when it is planned already changes nothing. */
        fun schedule(context: Context, enabled: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!enabled) {
                scheduler.cancel(JOB_ID)
                return
            }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            // The launcher must start whatever happens to the schedule: a check that cannot be planned is only a check that does not run.
            runCatching { scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckJob::class.java))
                    .setPeriodic(AppUpdate.CHECK_EVERY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            ) }
        }
    }
}

/** Hands the APK to the installer of Android and goes on to the screen where the user confirms it. */
object UpdateInstaller {
    const val ACTION_RESULT = "com.metrowin.launcher.UPDATE_RESULT"

    /** Put on the result: true when the app installed is the launcher (its update), false for another app (the F-Droid mini app). */
    const val EXTRA_SELF = "self"

    /** Put on the result: the package the session was made for, so the F-Droid mini app can tell which of its installs the answer belongs to. */
    const val EXTRA_PACKAGE = "package"

    fun cacheFile(context: Context) = File(File(context.cacheDir, "updates"), "update.apk")

    /** The app may install apps: Android asks the user for that once, in its own screen ([openPermissionScreen]). */
    fun mayInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openPermissionScreen(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * Blocking. Writes [apk] into an install session and commits it; the result comes to [UpdateResultReceiver]. False when the session could not be made.
     * [packageName] is the app the APK must be (the session refuses another one): the launcher itself for its own update, an app of the F-Droid mini app otherwise.
     */
    fun install(context: Context, apk: File, packageName: String = context.packageName): Boolean = installSession(context, apk, packageName) >= 0

    /** The same, and the number of the session (it can be abandoned with `PackageInstaller.abandonSession`), or -1 when it could not be made. */
    fun installSession(context: Context, apk: File, packageName: String = context.packageName, asStore: Boolean = false, whenIdle: Boolean = false): Int = runCatching {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            // From Android 12 an update of an app by the one that installed it can go without the confirmation screen.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            // The F-Droid mini app is a store (FD1): Android says so, and from 14 another store cannot overwrite the app without asking.
            if (asStore && Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
            if (asStore && Build.VERSION.SDK_INT >= 34) setRequestUpdateOwnership(true)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input -> session.openWrite("update.apk", 0, apk.length()).use { out -> input.copyTo(out); session.fsync(out) } }
            val result = PendingIntent.getBroadcast(
                context, id, Intent(context, UpdateResultReceiver::class.java).setAction(ACTION_RESULT).putExtra(EXTRA_SELF, packageName == context.packageName).putExtra(EXTRA_PACKAGE, packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            // FD2: from Android 14 the system itself waits until the app is not on screen, and says so with a timeout if it never is.
            if (whenIdle && Build.VERSION.SDK_INT >= 34) {
                installer.commitSessionAfterInstallConstraintsAreMet(id, result.intentSender, PackageInstaller.InstallConstraints.Builder().setAppNotForegroundRequired().build(), 540_000L)
            } else session.commit(result.intentSender)
        }
        id
    }.getOrDefault(-1)
}

/** The answer of the installer: the confirmation screen to open, or why it did not work. */
class UpdateResultReceiver : BroadcastReceiver() {
    private companion object {
        const val CONFIRM_NOTIF = 7313
        const val CONFIRM_CHANNEL = "fdroid_confirm"
        /** A screen of the launcher is in front: only then can this receiver open the screen of Android itself. */
        fun inFront() = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        // An install of the F-Droid mini app: it knows its own and says how it ended; the launcher's own update stays as it was.
        val forApp = intent.getStringExtra(UpdateInstaller.EXTRA_PACKAGE)
        val handled = forApp != null &&
            com.metrowin.launcher.fdroid.FdTransfers.onInstallResult(context, forApp, status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        if (forApp == MetroGram.PACKAGE) MetroGramFlow.installEnded(status == PackageInstaller.STATUS_PENDING_USER_ACTION)
        if (forApp == MetroGram.PACKAGE && status == PackageInstaller.STATUS_SUCCESS) com.metrowin.launcher.ui.anim.PlaneLog.landing = true
        if (forApp != null && status != PackageInstaller.STATUS_PENDING_USER_ACTION) context.getSystemService(NotificationManager::class.java)?.cancel(forApp, CONFIRM_NOTIF)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                // With the launcher out of sight Android does not open that screen and says nothing (seen on a VIVO with Android 17): the install then waits for ever.
                // A notification brings the user to it; it goes away when the install ends.
                if (handled && confirm != null && forApp != null && !inFront()) runCatching {
                    val nm = context.getSystemService(NotificationManager::class.java)
                    nm.createNotificationChannel(NotificationChannel(CONFIRM_CHANNEL, context.getString(R.string.fd_notif_confirm_channel), NotificationManager.IMPORTANCE_HIGH))
                    val tap = PendingIntent.getActivity(context, forApp.hashCode(), confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    nm.notify(forApp, CONFIRM_NOTIF, NotificationCompat.Builder(context, CONFIRM_CHANNEL).setSmallIcon(R.drawable.ic_stat_fdroid)
                        .setContentTitle(context.getString(R.string.fd_ph_confirm)).setContentText(forApp).setContentIntent(tap).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_STATUS).build())
                }
            }
            PackageInstaller.STATUS_SUCCESS -> if (intent.getBooleanExtra(UpdateInstaller.EXTRA_SELF, true)) {
                UpdateInstaller.cacheFile(context).delete()
                UpdateChecker.clearNotification(context)
            }
            else -> if (!handled) {
                MetroToast.show(context, context.getString(if (intent.getBooleanExtra(UpdateInstaller.EXTRA_SELF, true)) R.string.update_install_failed else com.metrowin.launcher.fdroid.FdInstall.failureRes(status)))
            }
        }
    }
}
