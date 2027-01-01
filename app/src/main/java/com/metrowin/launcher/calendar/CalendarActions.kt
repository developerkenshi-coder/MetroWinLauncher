package com.metrowin.launcher.calendar

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.metrowin.launcher.data.ReminderStore
import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.notifications.Alerts
import com.metrowin.launcher.todo.TodoOptionStore
import com.metrowin.launcher.maps.MapsActivity
import java.io.File
import java.time.ZoneId

/** What the calendar hands to other screens and apps: the place to the maps, a number to the phone, an event to a message. Each does nothing if nobody answers. */
object CalendarActions {
    private fun start(context: Context, intent: Intent) { runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    /** The place on the Maps hub of the launcher (it looks the text up and offers the way there). */
    fun openMaps(context: Context, place: String) =
        start(context, Intent(context, MapsActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, place))

    fun dial(context: Context, number: String) = start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(CalendarLinks.dialable(number)))))

    fun mail(context: Context, address: String) = start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address))))

    fun shareText(context: Context, subject: String, text: String) =
        start(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text), null))

    /** A reminder of the launcher for [title], ringing after the "later" the user chose for reminders (its notification has Done and Later). False when the list is full. */
    fun remindLater(context: Context, title: String, now: Long = System.currentTimeMillis()): Boolean {
        val store = ReminderStore(context)
        val before = store.load()
        val list = Reminders.add(before, title, TodoOptionStore(context).load().snooze.until(now))
        val added = list.firstOrNull { it.id == Reminders.nextId(before) } ?: return false
        store.save(list)
        Alerts.scheduleReminder(context, added)
        return true
    }

    private fun shared(context: Context, name: String): File = File(File(context.cacheDir, "shared").also { it.mkdirs() }, name)

    private fun fileName(title: String, extension: String) = title.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().take(40).ifBlank { "event" }.replace(' ', '_') + "." + extension

    /** The event (one small file) as a calendar file other apps can import, handed on through the folder the launcher shares. */
    fun shareIcs(context: Context, event: CalEvent) {
        runCatching {
            val file = shared(context, fileName(event.title, "ics"))
            file.writeText(Ics.write(listOf(event)))
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            start(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        }
    }

    /** Blocking. A file called [name] written by [write], as a uri to hand on. */
    fun writeShared(context: Context, name: String, write: (java.io.OutputStream) -> Unit): Uri {
        val file = shared(context, name)
        file.outputStream().use(write)
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    fun sharePdf(context: Context, uri: Uri) =
        start(context, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))

    /** Asks the launcher to keep the days left to [event] on Start as a countdown tile. */
    fun pinCountdown(context: Context, event: CalEvent, label: String, zone: ZoneId) =
        start(context, StartPin.countdown(context, label, CalendarLogic.days(event, zone).start.toEpochDay()))
}
