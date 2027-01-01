package com.metrowin.launcher.messages

import com.metrowin.launcher.data.logged
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.metrowin.launcher.R
import com.metrowin.launcher.data.SecureStore

/** A text that waits for its time: [at] is the moment it should go, [sub] the SIM (-1 for the default one). */
data class Scheduled(val id: Long, val at: Long, val sub: Int, val address: String, val body: String)

/** The list of waiting texts as one text: a line each, the fields apart by tabs, with the tab, the line break and the backslash escaped in the words. */
internal object ScheduleCodec {
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) { out.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2 } else out.append(s[i++])
        }
        return out.toString()
    }

    fun encode(list: List<Scheduled>): String = list.joinToString("\n") { "${it.id}\t${it.at}\t${it.sub}\t${esc(it.address)}\t${esc(it.body)}" }

    fun decode(text: String): List<Scheduled> = text.split('\n').mapNotNull { line ->
        val f = line.split('\t')
        if (f.size != 5) return@mapNotNull null
        Scheduled(f[0].toLongOrNull() ?: return@mapNotNull null, f[1].toLongOrNull() ?: return@mapNotNull null, f[2].toIntOrNull() ?: return@mapNotNull null, unesc(f[3]), unesc(f[4]))
    }
}

/**
 * Texts sent at a chosen time. Each waits in an encrypted list and has an alarm of Android that is not exact (it needs no permission, and
 * Android may be a few minutes late); [SmsScheduleReceiver] sends the text at the alarm and sets the alarms again after a reboot.
 */
class SmsSchedule(context: Context) {
    private val context = context.applicationContext
    private val prefs = this.context.getSharedPreferences("metrowin_messages", Context.MODE_PRIVATE)

    fun list(): List<Scheduled> = prefs.getString(KEY, null)?.let(SecureStore::decrypt)?.let(ScheduleCodec::decode).orEmpty().sortedBy { it.at }

    private fun save(list: List<Scheduled>) {
        if (list.isEmpty()) prefs.edit().remove(KEY).apply() else SecureStore.putSecure(prefs, KEY, ScheduleCodec.encode(list))
    }

    fun add(address: String, body: String, sub: Int, at: Long): Scheduled {
        val item = Scheduled(System.currentTimeMillis(), at, sub, address, body)
        save(list() + item)
        arm(item)
        return item
    }

    fun get(id: Long): Scheduled? = list().firstOrNull { it.id == id }

    fun remove(id: Long) {
        save(list().filterNot { it.id == id })
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(id))
    }

    fun armAll() = list().forEach(::arm)

    private fun arm(item: Scheduled) {
        runCatching { context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, pending(item.id)) }.logged("sms.schedule", withMessage = false)
    }

    private fun pending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, SmsScheduleReceiver::class.java).setAction(SEND).setData("metrowin-sms:$id".toUri()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val SEND = "com.metrowin.launcher.SMS_SCHEDULED_SEND"
        private const val KEY = "scheduled"
    }
}

/** The moment of a waiting text: it goes; and after a reboot or an update of the launcher (Android forgets the alarms) they are set again. */
class SmsScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                val schedule = SmsSchedule(context)
                if (intent.action != SmsSchedule.SEND) { schedule.armAll(); return@Thread }
                val id = intent.data?.schemeSpecificPart?.toLongOrNull() ?: return@Thread
                val item = schedule.get(id) ?: return@Thread
                schedule.remove(id)
                val repository = SmsRepository(context)
                if (!repository.send(item.address, item.body, item.sub, MessagesOptions(context).on(MessagesOptions.Key.Delivery))) {
                    SmsReceiver.notify(context, repository, item.address, context.getString(R.string.messages_failed))
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
