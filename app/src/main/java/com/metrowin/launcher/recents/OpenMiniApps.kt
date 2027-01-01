package com.metrowin.launcher.recents

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.ui.mini.MiniActivity
import java.lang.ref.WeakReference

/**
 * The mini apps that are open now, for the recent apps. They are activities of the launcher's own package (all in the task of the launcher), so
 * Android lists them as one app and the usage events say nothing apart. Each one reports here when it comes to the front and when it ends, and
 * the recent apps list it as an app of its own: its name, its icon, when it was last used, a cross that closes it.
 *
 * Kept in memory only: when Android ends the process of the launcher the list starts empty and fills as the apps are used again.
 * Used from the main thread (the activities) and read from another (the list is loaded off the main thread), so each access is locked.
 */
object OpenMiniApps {
    private class Open(val activity: WeakReference<Activity>, var last: Long, var taskId: Int = NO_TASK)

    private val open = LinkedHashMap<String, Open>()

    // Closed by the cross and not in front since: [restore] does not bring them back from a task Android has not dropped yet.
    private val closed = HashSet<String>()
    private const val LEFT_MS = 2_000L
    private const val NO_TASK = -1

    /** The id (see [MiniApps.activities]) of the mini app that is [activity], or null for any other screen (the recent apps themselves, the call). */
    fun idOf(activity: Class<*>): String? = SCREENS[activity] ?: MiniApps.activities.entries.firstOrNull { it.value == activity }?.key

    /** The same by the class name, for a task that Android keeps without a live activity. */
    fun idOf(className: String): String? = SCREENS.entries.firstOrNull { it.key.name == className }?.value ?: MiniApps.activities.entries.firstOrNull { it.value.name == className }?.key

    // The People stock app opens a hand-over screen (see MiniApps) that starts the real one: the real one is the screen that is in front.
    private val SCREENS: Map<Class<*>, String> = mapOf(com.metrowin.launcher.people.PeopleActivity::class.java to "people")

    /** [activity] is in front: it is the newest of the list. */
    fun resumed(activity: Activity, now: Long = System.currentTimeMillis()) {
        val id = idOf(activity.javaClass) ?: return
        synchronized(open) { closed.remove(id); open[id] = Open(WeakReference(activity), now, activity.taskId) }
    }

    /** [activity] has ended for good (not turned or recreated): it leaves the list. A newer screen of the same app stays. */
    fun gone(activity: Activity) {
        val id = idOf(activity.javaClass) ?: return
        synchronized(open) { if (open[id]?.activity?.get().let { it == null || it === activity }) open.remove(id) }
    }

    /** The Android task of each open mini app (id to task), for the pictures. */
    fun tasks(): Map<String, Int> = synchronized(open) { open.filterValues { it.taskId != NO_TASK }.mapValues { it.value.taskId } }

    /** The open mini apps with the time each was last in front, newest first. */
    fun list(): List<Pair<String, Long>> = synchronized(open) { open.entries.map { it.key to it.value.last }.sortedByDescending { it.second } }

    private fun taskIdOf(info: ActivityManager.RecentTaskInfo): Int = if (Build.VERSION.SDK_INT >= 29) info.taskId else @Suppress("DEPRECATION") info.id

    /**
     * Android keeps the task of each mini app (each has its own) when it ends the process of the launcher: the open apps are read from those tasks, so
     * the recent apps are not empty after it. Only what is not listed yet is added (a live one knows more). Blocking, off the main thread.
     */
    fun restore(context: Context) {
        val tasks = runCatching { context.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty().map { it.taskInfo } }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        // Android lists the tasks newest first and says no time (the field is hidden): the times are made up in that order.
        for ((i, info) in tasks.withIndex()) {
            val id = info.baseIntent?.component?.className?.let(::idOf) ?: continue
            if (synchronized(open) { id in closed }) continue
            val last = now - i * 1_000L
            synchronized(open) {
                val known = open[id]
                if (known == null) open[id] = Open(WeakReference<Activity>(null), last, taskIdOf(info)) else if (known.taskId == NO_TASK) known.taskId = taskIdOf(info)
            }
        }
    }

    /** Ends the task [taskId] of this app for good (it leaves the recent apps of Android too). */
    private fun endTask(context: Context, taskId: Int) {
        runCatching { context.getSystemService(ActivityManager::class.java)?.appTasks.orEmpty().firstOrNull { taskIdOf(it.taskInfo) == taskId }?.finishAndRemoveTask() }
    }

    private var left: Pair<String, Long>? = null

    /** The user left [id] by Home or to another app (not by Back): Start asks about it if it is Home that comes next. */
    fun leftNow(id: String, now: Long = System.currentTimeMillis()) = synchronized(open) { left = id to now }

    /** The mini app just left (at most [LEFT_MS] ago) and still open, once; null for none. */
    fun takeLeft(now: Long = System.currentTimeMillis()): String? = synchronized(open) {
        val (id, at) = left ?: return null
        left = null
        id.takeIf { now - at <= LEFT_MS && id in open }
    }

    /** The cross of a card: the app ends and leaves the list at once. False when it was not open. */
    fun close(id: String, context: Context? = null, end: (Activity) -> Unit = { (it as? MiniActivity)?.endQuietly() ?: it.finish() }): Boolean {
        val entry = synchronized(open) { open.remove(id)?.also { closed += id } } ?: return false
        MiniThumbs.drop(id)
        val live = entry.activity.get()
        if (live != null) end(live)
        // The task goes too, with every screen the app opened in it: the one screen that ended left the others (and the task) up, and the card came back.
        if (context != null && entry.taskId != NO_TASK) endTask(context, entry.taskId)
        return true
    }

    /** For a test: nothing is open. */
    internal fun reset() = synchronized(open) { open.clear(); closed.clear(); left = null }
}
