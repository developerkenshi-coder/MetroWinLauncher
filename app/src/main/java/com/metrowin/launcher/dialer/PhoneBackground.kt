package com.metrowin.launcher.dialer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import androidx.core.app.NotificationCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.PeopleReader
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.datasense.DataPeriods
import com.metrowin.launcher.people.PeoplePrefs
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Rings without sound, or refuses, the calls the user chose (see [CallScreen]). Android hands every call coming in to the app that is the phone
 * app or has the call screening role; with both switches off this answers "let it ring" and does nothing else. A call is never refused for being
 * unknown: only a number with a blocked prefix is, and a contact or an emergency number always rings.
 */
class PhoneScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        val verdict = runCatching { decide(callDetails) }.getOrDefault(ScreenVerdict.Allow)
        val response = CallResponse.Builder().apply {
            when (verdict) {
                ScreenVerdict.Block -> setDisallowCall(true).setRejectCall(true)
                ScreenVerdict.Silence -> if (Build.VERSION.SDK_INT >= 29) setSilenceCall(true)
                ScreenVerdict.Allow -> Unit
            }
        }.build()
        respondToCall(callDetails, response)
    }

    private fun decide(details: Call.Details): ScreenVerdict {
        if (Build.VERSION.SDK_INT >= 29 && details.callDirection != Call.Details.DIRECTION_INCOMING) return ScreenVerdict.Allow
        val prefs = PhonePrefs(this)
        if (!prefs.silenceUnknown && prefs.blockPrefixes.isEmpty()) return ScreenVerdict.Allow
        val number = details.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() && details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED }
        return CallScreen.verdict(
            number, known = number != null && inContacts(number), emergency = number != null && PhoneNumberUtils.isEmergencyNumber(number),
            silenceUnknown = prefs.silenceUnknown, hour = LocalTime.now().hour, from = prefs.screenFrom, to = prefs.screenTo, prefixes = prefs.blockPrefixes,
        )
    }

    /** Without the right to read the contacts nobody can be told from a stranger: every number is then taken as known, and rings. */
    private fun inContacts(number: String): Boolean {
        if (!LivePermissions.isGranted(this, LivePermissions.contacts)) return true
        return CallbackReminder.lookup(this, number) != null
    }
}

/** The reminder "call back": the person goes on the list of the People hub, and a notification comes in 15 minutes or an hour. */
object CallbackReminder {
    val MINUTES = listOf(15, 60)
    private const val CHANNEL = "phone_callback"

    /** The lookup address of the contact of [number] (what the People hub keys on), or null when no contact has it. Blocking. */
    fun lookup(context: Context, number: String): String? {
        if (number.isBlank() || !LivePermissions.isGranted(context, LivePermissions.contacts)) return null
        return runCatching {
            context.contentResolver.query(
                android.net.Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null,
            )?.use { if (it.moveToFirst()) ContactsContract.Contacts.getLookupUri(it.getLong(0), it.getString(1)).toString() else null }
        }.getOrNull()
    }

    /** Puts the person on the list to call back and plans the notification [minutes] from now. Blocking. Inexact on purpose: a call back does not need the second. */
    fun set(context: Context, number: String, name: String, minutes: Int) {
        val clean = PhoneCalls.clean(number)
        if (clean.isEmpty()) return
        val people = PeoplePrefs(context)
        val key = lookup(context, clean) ?: clean
        if (key !in people.callBack) people.toggleCallBack(key)
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + minutes * 60_000L
        runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, clean, name)) }
        // Kept, so a restart of the phone does not lose it (see [restore]).
        val kept = parse(waiting(context)).filter { it.second != clean } + Triple(at, clean, name)
        store(context).edit().putStringSet(WAITING, kept.map { line(it) }.toSet()).apply()
    }

    private const val WAITING = "waiting"
    private fun store(context: Context) = context.getSharedPreferences("phone_callbacks", Context.MODE_PRIVATE)
    private fun waiting(context: Context): Set<String> = store(context).getStringSet(WAITING, emptySet()).orEmpty()
    private fun line(r: Triple<Long, String, String>) = "${r.first}\t${r.second}\t${r.third.replace('\t', ' ').replace('\n', ' ')}"

    /** The reminders written as [set] keeps them (time, number, name); a line that is not one is left out. */
    internal fun parse(lines: Set<String>): List<Triple<Long, String, String>> = lines.mapNotNull { text ->
        val part = text.split('\t', limit = 3)
        val at = part.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val number = part.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        Triple(at, number, part.getOrElse(2) { "" })
    }

    /** The reminder of [number] rang: it is not waiting any more. */
    internal fun fired(context: Context, number: String) {
        store(context).edit().putStringSet(WAITING, parse(waiting(context)).filter { it.second != number }.map { line(it) }.toSet()).apply()
    }

    /** After a restart or an update the alarms are gone: the reminders that wait are planned again, and one whose time passed rings now. */
    internal fun restore(context: Context, now: Long = System.currentTimeMillis()) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        for ((at, number, name) in parse(waiting(context))) {
            if (at <= now) { fired(context, number); notify(context, number, name) }
            else runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, number, name)) }
        }
    }

    private fun pending(context: Context, number: String, name: String): PendingIntent = PendingIntent.getBroadcast(
        context, number.hashCode(), Intent(context, CallbackReceiver::class.java).putExtra("number", number).putExtra("name", name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun notify(context: Context, number: String, name: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.dialer_callback_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val shown = name.ifBlank { number }
        val open = PendingIntent.getActivity(
            context, number.hashCode(), Intent(context, DialerActivity::class.java).setData(PhoneCalls.uri(number)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = context.getString(R.string.dialer_callback_title)
        val public = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).build()
        manager.notify(
            CHANNEL.hashCode() + number.hashCode(),
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).setContentText(shown).setContentIntent(open).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public).build(),
        )
    }
}

/** Rings the reminder of [CallbackReminder]. */
class CallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            CallbackReminder.restore(context.applicationContext)
            return
        }
        CallbackReminder.fired(context.applicationContext, intent.getStringExtra("number").orEmpty())
        CallbackReminder.notify(context.applicationContext, intent.getStringExtra("number").orEmpty(), intent.getStringExtra("name").orEmpty())
    }
}

/** The daily cleanup of the call log: with a number of days chosen, the older calls go. One job of Android, only while the option is on. */
object CallCleanupWork {
    private const val JOB_ID = 7371

    fun schedule(context: Context, days: Int) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (days <= 0) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return
        runCatching { scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, CallCleanupJob::class.java)).setPeriodic(24 * 3_600_000L).setPersisted(true).build()) }
    }

    /** Takes out the calls older than the days of the option; how many went. Blocking. Nothing happens without the right to write the log. */
    fun run(context: Context, now: Long = System.currentTimeMillis()): Int {
        val days = PhonePrefs(context).cleanupDays
        if (days <= 0 || !LivePermissions.isGranted(context, Manifest.permission.WRITE_CALL_LOG)) return 0
        return runCatching { context.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls.DATE} < ?", arrayOf(CallCleanup.cutoff(now, days).toString())) }.getOrDefault(0)
    }
}

/** Takes every call out of the call log, for good; how many went. Blocking. Nothing happens without the right to write the log. */
fun clearCallLog(context: Context): Int {
    if (!LivePermissions.isGranted(context, Manifest.permission.WRITE_CALL_LOG)) return 0
    return runCatching { context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null) }.getOrDefault(0)
}

class CallCleanupJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { CallCleanupWork.run(applicationContext) }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

/** The start of the billing period of the mobile plan (the day chosen in Data Sense), in epoch milliseconds. */
fun billingCycleStart(context: Context, now: ZonedDateTime = ZonedDateTime.now()): Long =
    DataPeriods.cycleStart(now, Prefs.open(context, Prefs.DATA_SENSE).getInt("bill_day", 1)).toInstant().toEpochMilli()

/** The minutes of talk of this billing period, read from the log. Blocking. */
fun billingMinutes(context: Context): Long = MinutesAlert.minutes(PeopleReader(context).recentCalls(5000), billingCycleStart(context))
