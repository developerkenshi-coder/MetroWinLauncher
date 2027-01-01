package com.metrowin.launcher.news

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * The sources read once a day at the hour the user chose, only when the option is on (or a source is set to notify of new articles), the connection is
 * not metered and the battery not low. One job of Android, planned for the next hour and planned again when it is done; with both off there is no job.
 */
object NewsRefresh {
    private const val JOB_ID = 7311

    /** Plans the job when the option is on, takes it away when it is off. Without [replace] a job that is planned already is left as it is. */
    fun schedule(context: Context, opts: NewsOpts, replace: Boolean = false) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!opts.bgRefresh && NewsHub(context).notifyIds().isEmpty()) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (!replace && scheduler.getPendingJob(JOB_ID) != null) return
        runCatching {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, NewsRefreshJob::class.java))
                    .setMinimumLatency(NewsRefreshPlan.delayMs(ZonedDateTime.now(), opts.bgHour))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    /**
     * Blocking, off the main thread. Reads every source when the daily reading is on, else only the ones whose new articles the user wants to be told
     * about (the files and the marks of what is new are what the app shows when it opens); those get a notification when something new came.
     */
    fun run(context: Context) {
        val hub = NewsHub(context)
        val all = hub.options.bgRefresh
        val notify = hub.notifyIds()
        if (!all && notify.isEmpty()) return
        val muted = NewsFilter.words(hub.options.muted)
        hub.keptSources().filter { all || it.id in notify }.forEach { source ->
            if (Thread.currentThread().isInterrupted) return@forEach
            val result = hub.load(source)
            if (source.id in notify && result is NewsResult.Ok) NewsNotice.after(context, hub, source, result.data, muted)
        }
    }
}

/** Runs [NewsRefresh.run] when Android calls it, then plans the next day's. */
class NewsRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: kotlinx.coroutines.Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            runCatching { NewsRefresh.run(applicationContext) }
            // After onStopJob the job is Android's again: it is not told twice.
            if (isActive) {
                jobFinished(params, false)
                NewsRefresh.schedule(applicationContext, NewsHub(applicationContext).options, replace = true)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        // The conditions are gone: the same day's reading is tried again when they are back.
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
