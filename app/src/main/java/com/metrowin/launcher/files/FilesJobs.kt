package com.metrowin.launcher.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** What kind of work a [FileJob] is, for what is offered when it ends. */
enum class JobKind { Copy, Move, Delete, Other }

/** The work that is going on: its name, how far it is and whether the window that shows it is hidden. */
class FileJob(val title: String, val progress: Progress, val kind: JobKind, val conflict: Conflict?) {
    var hidden by mutableStateOf(false)
    var paused by mutableStateOf(false)
        private set
    val startedAt = System.currentTimeMillis()
    /** Runs the same work again on the files that failed; null when this work cannot be done again. */
    var retry: ((List<java.io.File>) -> Unit)? = null

    fun pause(on: Boolean) { paused = on; progress.paused = on }
}

/** A work that has ended; [id] changes with each, so the screen takes each once. */
class JobResult(val id: Int, val job: FileJob)

/**
 * The long work of the file manager (copying, moving, deleting, compressing, extracting) runs here, not in the screen: leaving the screen or
 * turning the phone does not stop it, and the screen that comes back finds it and its result. One work at a time, the others wait in line.
 * With a context the work also has a foreground service ([FilesWorkService]): a notification with the progress, and the processor awake.
 */
object FilesJobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var counter = 0
    private val waiting = ArrayDeque<() -> Unit>()

    var current by mutableStateOf<FileJob?>(null)
        private set

    /** The last work that ended and was not taken yet. */
    var result by mutableStateOf<JobResult?>(null)
        private set

    /** How many file manager screens are in front; with none, the end of a work is told by a notification. */
    @Volatile var screens = 0

    /** Starts [work], or puts it in line when another is going on; false when it was put in line. */
    @Synchronized
    fun start(title: String, total: Long, byCount: Boolean, kind: JobKind, conflict: Conflict?, context: android.content.Context? = null, retry: ((List<java.io.File>) -> Unit)? = null, work: (Progress) -> Unit): Boolean {
        if (current != null) {
            waiting.addLast { start(title, total, byCount, kind, conflict, context, retry, work) }
            return false
        }
        val progress = Progress().also { it.totalBytes = total; it.byCount = byCount }
        val job = FileJob(title, progress, kind, conflict).also { it.retry = retry }
        current = job
        // The service keeps the work alive with the screen off and shows how far it is.
        context?.let(FilesWorkService::begin)
        val app = context?.applicationContext
        scope.launch {
            runCatching { work(progress) }
            app?.let { a -> runCatching { announce(a, progress) } }
            finish(job)
        }
        return true
    }

    @Synchronized
    private fun finish(job: FileJob) {
        counter++
        result = JobResult(counter, job)
        current = null
        waiting.removeFirstOrNull()?.invoke()
    }

    /** Tells the gallery and the players of the phone what was made or taken away. */
    private fun announce(context: android.content.Context, progress: Progress) {
        val paths = progress.results.toList().flatMap { (from, to) ->
            listOf(from.path) + if (to.isDirectory) to.walkTopDown().filter { it.isFile }.take(500).map { it.path }.toList() else listOf(to.path)
        }
        if (paths.isNotEmpty()) android.media.MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
    }

    /** Says the screen has dealt with [r]. */
    fun taken(r: JobResult) { if (result?.id == r.id) result = null }
}
