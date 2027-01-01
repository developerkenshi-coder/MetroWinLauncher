package com.metrowin.launcher.recents

import android.app.ActivityManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.notifications.NotificationHub

/**
 * Ends the apps that were left alone (off until the user turns it on): every 15 minutes a job of Android asks the usage events which apps came to
 * the front last, and ends the processes of those left for [RecentsOptions.autoCloseHours] or more, the way a swipe away does (never a force stop,
 * which would silence them). Spared: the locked cards, apps that play, apps with a notification up, system apps, the launcher, the app in front.
 */
internal object RecentsIdle {
    private const val JOB_ID = 7381
    private const val EVERY_MS = 15L * 60_000
    private const val LOOK_BACK_DAYS = 3

    /** Plans the job when the option is on, takes it away when it is off. A job already planned is left as it is. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!RecentsOptions.autoClose(context)) return scheduler.cancel(JOB_ID)
        if (scheduler.getPendingJob(JOB_ID) != null) return
        runCatching {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, RecentsIdleJob::class.java)).setPeriodic(EVERY_MS).setPersisted(true).build(),
            )
        }
    }

    /** Blocking, off the main thread. */
    fun run(context: Context) {
        if (!RecentsOptions.autoClose(context)) return
        val pm = context.packageManager
        val keep = HashSet<String>().apply {
            add(context.packageName)
            addAll(RecentsOptions.locked(context))
            addAll(MediaSessions.active(context).map { it.packageName })
            addAll(NotificationHub.entries.value.map { it.packageName })
            RecentTasks.foreground(context)?.let { add(it) }
        }
        val last = RecentTasks.lastUsed(context, LOOK_BACK_DAYS).filterKeys { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0).let { it.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 } }.getOrDefault(false)
        }
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        RecentsLogic.idle(last, System.currentTimeMillis(), RecentsOptions.autoCloseHours(context), keep).forEach { runCatching { manager.killBackgroundProcesses(it) } }
    }
}

/** Runs [RecentsIdle.run] when Android calls it. */
class RecentsIdleJob : JobService() {
    private var work: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = Thread {
            runCatching { RecentsIdle.run(applicationContext) }
            jobFinished(params, false)
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.interrupt()
        return false
    }
}
