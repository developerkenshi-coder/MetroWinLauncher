package com.metrowin.launcher.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * The bug ticket: the mail the user sends to the author, with what they wrote and the last lines of the log of the app. Android
 * only lets an app read its own log, so the file holds nothing of other apps. The mail is only prepared; the user sends it.
 */
object BugReport {
    const val TO = "developerkenshi@gmail.com"
    const val SUBJECT = "TICKET BUG REPORT METROWIN LAUNCHER"
    const val LOG_LINES = 8000
    const val LOG_NAME = "metrowin-log.txt"

    /** What goes in the body of the mail: the words of the user, then the facts about the app and the phone. */
    fun body(description: String, about: AboutInfo, status: String = ""): String = buildString {
        appendLine(description.trim())
        appendLine()
        appendLine("---")
        appendLine("MetroWin Launcher ${about.versionName} (${about.versionCode})")
        appendLine("Android ${about.androidRelease} (API ${about.sdk})")
        appendLine(about.device)
        // The permissions and services the launcher works with, so the first question of a ticket is already answered.
        if (status.isNotBlank()) appendLine(status)
    }

    /** Blocking. Writes the last [LOG_LINES] lines of the log of the app (and the [crash] saved last, when there is one) in [dir] and returns the file, or null when it cannot be read. */
    fun writeLog(dir: File, about: AboutInfo, crash: String? = null, anr: String? = null): File? = runCatching {
        dir.mkdirs()
        val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", LOG_LINES.toString())
            .redirectErrorStream(true).start()
        // Reading to the end is the wait: logcat -d stops by itself. The lines are kept as they come, so only the last ones stay.
        val lines = ArrayDeque<String>()
        process.inputStream.bufferedReader().useLines { all ->
            all.forEach { line ->
                lines.addLast(line)
                if (lines.size > LOG_LINES) lines.removeFirst()
            }
        }
        process.destroy()
        File(dir, LOG_NAME).apply {
            writeText("MetroWin Launcher ${about.versionName} (${about.versionCode}), Android ${about.androidRelease}, ${about.device}\n")
            appendText(lines.joinToString("\n", postfix = "\n"))
            // The log of Android keeps minutes on a busy phone: what happened to notifications lately is kept apart (packages and reasons, never words).
            appendText("--- notification journal ---\n" + com.metrowin.launcher.notifications.NotificationHub.journal().joinToString("\n", postfix = "\n"))
            // How long the slow steps took (start, return to Start, the list of apps, the notifications): names and milliseconds only.
            appendText("--- timing journal ---\n" + PerfJournal.snapshot().joinToString("\n", postfix = "\n"))
            // The last crash, kept by [CrashLog] when it happened: the log of Android may have lost it by now.
            if (crash != null) appendText("--- last crash ---\n$crash\n")
            if (anr != null) appendText("--- last anr ---\n$anr\n")
        }
    }.getOrNull()

    /** Blocking. The last time Android ended the app because it did not answer (kept by Android since version 11): when, why, and where it was stuck. */
    fun lastAnr(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT < 30) return null
        val exit = context.getSystemService(ActivityManager::class.java)
            ?.getHistoricalProcessExitReasons(null, 0, 16)
            ?.firstOrNull { it.reason == ApplicationExitInfo.REASON_ANR } ?: return null
        val trace = exit.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        "${java.util.Date(exit.timestamp)} ${exit.description.orEmpty()}\n${stuckStacks(trace)}".take(ANR_CHARS)
    }.getOrNull()

    /** The stack of the main thread of an ANR [trace] and, when it waits for a lock, of the thread that holds it. */
    fun stuckStacks(trace: String): String {
        val threads = trace.split(Regex("\n\\s*\n")).map { it.trim() }
        val main = threads.firstOrNull { it.startsWith("\"main\" ") } ?: return ""
        val holder = Regex("held by thread (\\d+)").find(main)?.groupValues?.get(1)
        val other = holder?.let { id ->
            val tid = Regex("\\btid=$id\\b")
            threads.firstOrNull { it.startsWith("\"") && tid.containsMatchIn(it.substringBefore('\n')) }
        }
        return listOfNotNull(main, other).joinToString("\n\n")
    }

    private const val ANR_CHARS = 20_000
}
