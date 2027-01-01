package com.metrowin.launcher.data

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import com.metrowin.launcher.recents.OpenMiniApps
import com.metrowin.launcher.recents.RecentsActivity
import com.metrowin.launcher.recents.RecentsLogic
import com.metrowin.launcher.recents.RecentsOptions

/**
 * The apps used last, for the cards of the recent apps. Android hands a launcher no list of the tasks it keeps, but the usage access (which the
 * launcher asks for anyway) says which app came to the front and when. An app the user closed with its cross stays out of the list until it is
 * used again.
 */
object RecentTasks {
    // Six hours by default (the user may choose 1 or 24, see RecentsOptions): walking a day of events (thousands) made every open slow.
    private const val WINDOW_MS = 6L * 3_600_000
    private const val DAY_MS = 24L * 3_600_000
    private const val FOREGROUND_SERVICE_START = 19
    private const val FOREGROUND_SERVICE_STOP = 20
    private const val FILE = "metrowin_recents"
    private const val TASK_STEP_MS = 1_000L
    private const val KILL_AGAIN_MS = 700L

    /** One card of the recent apps: an app of the phone ([packageName]) or a mini app of the launcher ([miniId], see [OpenMiniApps]), and when it was last used. */
    class Card(val packageName: String?, val miniId: String?, val last: Long) {
        /** What names the card in a list: the same app is one card. */
        val key get() = packageName ?: "mini:$miniId"
    }

    /** The apps of [events] (package and time), the latest use of each, newest first, without [skip] and without those closed after their last use. */
    private fun latest(events: List<Pair<String, Long>>, dismissed: Map<String, Long>, skip: Set<String>): List<Pair<String, Long>> =
        events.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
            .filter { (pkg, last) -> pkg !in skip && last > (dismissed[pkg] ?: 0L) }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun order(events: List<Pair<String, Long>>, dismissed: Map<String, Long>, skip: Set<String>, limit: Int): List<String> =
        latest(events, dismissed, skip).map { it.first }.take(limit)

    /**
     * The cards: the apps of [events] (as [order] has them) and the open mini apps ([minis]: id and time) in one list, newest first. The mini apps are apps like the
     * others, so they are never left out for being the launcher's own package.
     */
    fun cards(events: List<Pair<String, Long>>, dismissed: Map<String, Long>, skip: Set<String>, minis: List<Pair<String, Long>>, limit: Int): List<Card> =
        (latest(events, dismissed, skip).map { Card(it.first, null, it.second) } + minis.map { Card(null, it.first, it.second) })
            .sortedByDescending { it.last }.take(limit)

    private fun prefs(context: Context) = Prefs.open(context, FILE)

    private fun dismissed(context: Context): Map<String, Long> = prefs(context).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    /** Blocking, off the main thread. Only apps that can be opened again are listed, with the open mini apps among them (without the usage access, only those). */
    fun read(context: Context, limit: Int = RecentsOptions.maxCards(context)): List<Card> {
        val last = HashMap<String, Long>()
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val window = RecentsOptions.windowHours(context) * 3_600_000L
        val cursor = if (usage != null && UsageAccess.granted(context)) runCatching { usage.queryEvents(System.currentTimeMillis() - window, System.currentTimeMillis()) }.getOrNull() else null
        if (cursor != null) {
            val event = UsageEvents.Event()
            while (cursor.hasNextEvent()) {
                cursor.getNextEvent(event)
                // ACTIVITY_RESUMED (29) is MOVE_TO_FOREGROUND (1) renamed: the same number.
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last[event.packageName] = maxOf(last[event.packageName] ?: 0L, event.timeStamp)
            }
        }
        // Without the usage access Shizuku can say which apps the phone keeps (newest first): the times are made up in that order, only to sort them with the mini apps.
        if (last.isEmpty() && !UsageAccess.granted(context) && ShizukuShell.ready()) {
            val now = System.currentTimeMillis()
            com.metrowin.launcher.shizukuservice.TaskThumbs.packages(context, limit * 2).forEachIndexed { i, pkg -> last[pkg] = now - i * TASK_STEP_MS }
        }
        OpenMiniApps.restore(context)
        val pm = context.packageManager
        // The apps the user left out of the list are not cards (and so have no picture either).
        val skip = setOf(context.packageName, "com.android.systemui") + RecentsOptions.excluded(context)
        val found = cards(last.toList(), dismissed(context), skip, OpenMiniApps.list(), limit * 2)
            .filter { it.miniId != null || pm.getLaunchIntentForPackage(it.packageName!!) != null }
        return (if (RecentsOptions.sortByUse(context)) RecentsLogic.byUse(found, weekUsage(context)) else found).take(limit)
    }

    /** Milliseconds of use of each app since [from] (the usage access; empty without it). Blocking. */
    private fun used(context: Context, from: Long): Map<String, Long> {
        val usage = context.getSystemService(UsageStatsManager::class.java)
        if (usage == null || !UsageAccess.granted(context)) return emptyMap()
        return runCatching { usage.queryAndAggregateUsageStats(from, System.currentTimeMillis()).mapValues { it.value.totalTimeInForeground } }.getOrDefault(emptyMap())
    }

    /** The use of each app today, from midnight. Blocking, off the main thread. */
    fun todayUsage(context: Context): Map<String, Long> {
        val midnight = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        return used(context, midnight)
    }

    /** The use of each app in the last seven days. Blocking, off the main thread. */
    fun weekUsage(context: Context): Map<String, Long> = used(context, System.currentTimeMillis() - 7 * DAY_MS)

    /** The cards [keys] come back to the list (the "undo" of a cross): their mark of "closed" is taken away. */
    fun undismiss(context: Context, keys: Collection<String>) = prefs(context).edit { keys.forEach { remove(it) } }

    /**
     * The apps that have a service in front now, read from the usage events of the last day (Android 10 and later; none before). A service that
     * started more than a day ago is not seen. Blocking, off the main thread.
     */
    fun foregroundServices(context: Context): List<String> {
        if (android.os.Build.VERSION.SDK_INT < 29 || !UsageAccess.granted(context)) return emptyList()
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val now = System.currentTimeMillis()
        val cursor = runCatching { usage.queryEvents(now - DAY_MS, now) }.getOrNull() ?: return emptyList()
        val events = ArrayList<Triple<String, String, Boolean>>()
        val event = UsageEvents.Event()
        while (cursor.hasNextEvent()) {
            cursor.getNextEvent(event)
            when (event.eventType) {
                FOREGROUND_SERVICE_START -> events += Triple(event.packageName, event.className.orEmpty(), true)
                FOREGROUND_SERVICE_STOP -> events += Triple(event.packageName, event.className.orEmpty(), false)
            }
        }
        return RecentsLogic.runningServices(events).filter { it != context.packageName }
    }

    /** The last time each app came to the front in the last [days] days (the usage events). Blocking, off the main thread. */
    fun lastUsed(context: Context, days: Int): Map<String, Long> {
        val usage = context.getSystemService(UsageStatsManager::class.java)
        if (usage == null || !UsageAccess.granted(context)) return emptyMap()
        val now = System.currentTimeMillis()
        val cursor = runCatching { usage.queryEvents(now - days * DAY_MS, now) }.getOrNull() ?: return emptyMap()
        val last = HashMap<String, Long>()
        val event = UsageEvents.Event()
        while (cursor.hasNextEvent()) {
            cursor.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED || event.eventType == UsageEvents.Event.ACTIVITY_PAUSED) last[event.packageName] = maxOf(last[event.packageName] ?: 0L, event.timeStamp)
        }
        return last
    }

    /** The app on screen at the end of [events] (package, resumed or paused, oldest first): the last one resumed that was not paused since, or null. */
    fun top(events: List<Pair<String, Boolean>>): String? {
        var top: String? = null
        for ((pkg, resumed) in events) if (resumed) top = pkg else if (pkg == top) top = null
        return top
    }

    /** Blocking, off the main thread: the app in front now by the usage events, or null (no usage access, or none known). */
    fun foreground(context: Context): String? {
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val cursor = runCatching { usage.queryEvents(now - WINDOW_MS, now) }.getOrNull() ?: return null
        val events = ArrayList<Pair<String, Boolean>>()
        val event = UsageEvents.Event()
        while (cursor.hasNextEvent()) {
            cursor.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> events += event.packageName to true
                UsageEvents.Event.ACTIVITY_PAUSED -> events += event.packageName to false
            }
        }
        return top(events)
    }

    /** Brings the app of [card] to the front: a mini app is an activity of the launcher (the open one comes up as it was), any other is launched. */
    fun launch(context: Context, card: Card): Boolean {
        val mini = card.miniId?.let { MiniApps.activities[it] }
        val intent = if (mini != null) Intent(context, mini).putExtra(com.metrowin.launcher.ui.mini.PageTurn.EXTRA, false)
        else card.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
        return intent != null && runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** The cross of a card: an app is taken off the list and its process ended like a swipe away does (with Shizuku its tasks are removed too), never force-stopped, so it still gets its notifications; a mini app ends. */
    fun close(context: Context, card: Card, done: (Boolean) -> Unit = {}) {
        // A locked card is never ended, whoever asks (the cross, a swipe, "close all").
        if (card.key in RecentsOptions.locked(context)) return done(false)
        if (card.miniId != null) {
            OpenMiniApps.close(card.miniId, context = context)
            return done(true)
        }
        val packageName = card.packageName ?: return done(false)
        prefs(context).edit { putLong(packageName, System.currentTimeMillis()) }
        if (ShizukuShell.ready()) {
            // With Shizuku: its tasks leave the recent apps of Android and its screens end, as a swipe away does. Never `am force-stop`: it marks the
            // app "stopped", and Android sends a stopped app nothing (no push, no notification: WhatsApp was silent until opened) until the user opens it.
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            Thread {
                runCatching { com.metrowin.launcher.shizukuservice.TaskThumbs.removeTasks(context, packageName) }
                context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(packageName)
                main.post { done(true) }
                killAgain(context, packageName)
            }.start()
        } else {
            context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(packageName)
            Thread { killAgain(context, packageName) }.start()
            // Android lets a launcher end only what runs in the background: an app that is on screen or serving something stays.
            done(false)
        }
    }

    /**
     * Its screens end a moment after the task is removed, and until then the process still counts as in front: a kill asked at once leaves it
     * running (the card was gone, the app not). Asked again when they have ended. Blocking: off the main thread.
     */
    private fun killAgain(context: Context, packageName: String) {
        Thread.sleep(KILL_AGAIN_MS)
        context.applicationContext.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(packageName)
    }

    /**
     * Opens the cards: when the usage access is given, Shizuku is ready (it lists the apps instead), or a mini app is open (the cards then say what the access would add). False (and nothing
     * opened) when there is nothing to show, so the caller opens the recent apps of Android.
     */
    fun open(context: Context): Boolean {
        OpenMiniApps.restore(context)
        if (!UsageAccess.granted(context) && !ShizukuShell.ready() && OpenMiniApps.list().isEmpty()) return false
        return runCatching { context.startActivity(Intent(context, RecentsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
