package com.metrowin.launcher.fdroid

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The look at the catalog by itself (F3): once a day, only on a network that is not metered and while the phone charges, and only when the
 * user turned it on. The job asks the small signed entry first, so most days nothing big is fetched. One job of Android; it exists only
 * while the switch is on.
 */
object FdAuto {
    private const val JOB_ID = 7311
    private const val DAY_MS = 24 * 60 * 60_000L

    /** Plans the job when the switch is on and takes it away when it is off; asking again when it is planned already changes nothing. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!FdStore(context).on(FdOption.AutoUpdate)) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return
        runCatching {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, FdSyncJob::class.java))
                    .setPeriodic(DAY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setRequiresCharging(true)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}

class FdSyncJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] = scope.launch {
            try {
                // The switch may have been turned off since the job was planned.
                if (FdStore(applicationContext).on(FdOption.AutoUpdate)) FdSync.refreshAll(applicationContext)
            } catch (e: Exception) {
                // Tomorrow's turn tries again.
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
