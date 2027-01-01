package com.metrowin.launcher.mail

import com.metrowin.launcher.data.Prefs
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.metrowin.launcher.data.Diagnostics
import com.metrowin.launcher.notes.KeystoreCrypt
import com.metrowin.launcher.notes.NoteCrypt
import com.metrowin.launcher.R
import kotlin.concurrent.thread

/**
 * The look at the inbox of each account that runs by itself, every half hour, while there is a connection and the battery is not low:
 * a notification for what came in since the last look, and the unread count that the Mail tile shows. One job of Android, no service
 * that stays on. It exists only while there is an account (see [schedule]). With "Real-time mail" on, [MailIdleService] tells at once and
 * this job stays as the fallback.
 */
object MailSync {
    const val CHANNEL = "mail_new"
    private const val JOB_ID = 7303
    const val NOTIFICATION_ID = 0x4D41
    private const val EVERY_MS = 30 * 60_000L
    private const val INBOX = "INBOX"

    private val checkLock = Any()

    private fun prefs(context: Context) = Prefs.open(context, Prefs.MAIL_SYNC)

    /** The messages to tell the user about: none on the first look at an account ([known] is null), else the ones above the UID of the last look. */
    fun toNotify(known: Long?, fresh: List<MailMessage>): List<MailMessage> =
        if (known == null) emptyList() else fresh.filter { it.id.toLong() > known }

    private const val TOTAL = "unread_total"

    /** The sum of the counts of the accounts, from the counts in [all]; the key of the sum itself is not one of them. */
    internal fun sum(all: Map<String, *>): Int = all.entries.filter { it.key.startsWith("unread_") && it.key != TOTAL }.sumOf { (it.value as? Int) ?: 0 }

    /** The unread messages of all the accounts, as the last look found them: one number kept apart, so the tile does not add up the file at each draw. */
    fun unread(context: Context): Int {
        val p = prefs(context)
        return if (p.contains(TOTAL)) p.getInt(TOTAL, 0) else sum(p.all).also { p.edit { putInt(TOTAL, it) } }
    }

    /** The unread messages of one account, as the last look found them. */
    fun unreadOf(context: Context, accountId: String): Int = prefs(context).getInt("unread_$accountId", 0)

    private fun writeUnread(store: android.content.SharedPreferences, accountId: String, count: Int) {
        store.edit {
            putInt("unread_$accountId", count)
            putInt(TOTAL, sum(store.all.filterKeys { it != "unread_$accountId" }) + count)
        }
    }

    /** Keeps the unread count of an account (the Mail screen also does it, so the tile follows what the user reads). */
    fun setUnread(context: Context, accountId: String, count: Int) = writeUnread(prefs(context), accountId, count)

    private const val LAST = "last_arrival"

    /** Who wrote and the subject of the newest arrival, kept encrypted for the live tile of Mail (off by default there); null when none is kept. */
    fun last(context: Context, crypt: NoteCrypt = KeystoreCrypt): Pair<String, String>? =
        prefs(context).getString(LAST, null)?.let(crypt::decrypt)?.split('\n', limit = 2)?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    internal fun remember(context: Context, message: MailMessage, crypt: NoteCrypt = KeystoreCrypt) {
        val one = { text: String -> text.replace('\n', ' ').trim() }
        prefs(context).edit { putString(LAST, crypt.encrypt(one(message.senderName.ifBlank { message.senderAddress }) + "\n" + one(message.subject))) }
    }

    /** What is kept of an account that was removed. */
    fun forget(context: Context, accountId: String) {
        val p = prefs(context)
        p.edit { remove("unread_$accountId"); remove("uid_$accountId"); remove(LAST) }
        p.edit { putInt(TOTAL, sum(p.all)) }
    }

    /** Takes the notification of an account away: its mail is on screen. */
    fun dismiss(context: Context, accountId: String) =
        context.getSystemService(NotificationManager::class.java)?.cancel(accountId, NOTIFICATION_ID)

    /** Plans the job when there is an account and takes it away when there is none. Asking again when it is planned already changes nothing. */
    fun schedule(context: Context) {
        val accounts = MailRepository(context).loadAccounts().size
        MailIdle.sync(context, accounts)
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (accounts == 0) {
            scheduler.cancel(JOB_ID)
            return
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return
        // A job that cannot be planned is only mail that is not looked at in the background: the launcher must start all the same.
        runCatching {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, MailSyncJob::class.java))
                    .setPeriodic(EVERY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    /** Blocking, off the main thread. True when every account answered. */
    fun run(context: Context): Boolean {
        val repository = MailRepository(context)
        var allAnswered = true
        repository.loadAccounts().forEach { account ->
            val client = repository.client(account) ?: return@forEach
            try {
                lookAt(context, account, client)
            } catch (e: Exception) {
                // Only the kind of error: what the server says may carry an address.
                Diagnostics.warn("mail.sync", e, withMessage = false)
                allAnswered = false
            } finally {
                client.close()
            }
        }
        return allAnswered
    }

    /**
     * One look at the inbox of [account]: the notification for what came in since the last look and the unread count. One at a time, so the
     * job and the live connection ([MailIdleService]) never tell about the same message twice. Throws when the server cannot be reached.
     */
    fun lookAt(context: Context, account: MailAccount, client: MailClient) = synchronized(checkLock) {
        val store = prefs(context)
        val known = store.getLong("uid_${account.id}", -1L).takeIf { it >= 0 }
        val found = client.arrivals(INBOX, known)
        // A blocked sender goes to the junk folder before anything is told; one that cannot be moved (no junk folder) is told as any other.
        val blocked = MailBlockList.list(context)
        val junked = if (blocked.isEmpty()) emptySet() else found.fresh.filter { MailBlocks.matches(blocked, it.senderAddress) && runCatching { client.move(INBOX, it.id.toLong(), null, "\\Junk") }.isSuccess }.toSet()
        // The rules of the user (none until one is made) on the messages that are new: the ones they dealt with are not told about.
        val ruled = MailFilters.run(MailRuleStore.list(context), toNotify(known, found.fresh.filterNot { it in junked })) { m, action -> MailFilters.apply(client, INBOX, m, action) }
        val news = toNotify(known, found.fresh.filterNot { it in junked || it in ruled })
        store.edit { putLong("uid_${account.id}", found.lastUid) }
        // Out of office (off by default): only the messages that are new since the last look, never the old ones.
        if (MailOptions.on(context, MailOption.AutoReply)) runCatching { MailAutoReply.run(context, account, client, news) }
        writeUnread(store, account.id, (found.unread - junked.size - ruled.size).coerceAtLeast(0))
        // The messages put to sleep that are due come back unread (and are told when nothing else is).
        val back = MailSnooze.wake(context, account.id, client)
        if (news.isEmpty() && back.isNotEmpty()) notify(context, account, back)
        if (news.isNotEmpty()) {
            // Only for the tile, and only when its switch is on: otherwise nothing of the mail is kept besides the count.
            if (com.metrowin.launcher.data.MiniTiles.on(context, "mail")) remember(context, news.first())
            notify(context, account, news)
        }
    }

    private fun canNotify(context: Context): NotificationManager? {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!allowed || manager == null) return null
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_mail), NotificationManager.IMPORTANCE_DEFAULT))
        return manager
    }

    /** A message that went out of the outbox for good: it is back in the draft, and the user is told why. */
    fun tellNotSent(context: Context, why: String) {
        val manager = canNotify(context) ?: return
        manager.notify(
            "outbox", NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.mail_not_sent)).setContentText(why)
                .setStyle(NotificationCompat.BigTextStyle().bigText(why)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 1, Intent(context, MailActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .build(),
        )
    }

    private fun action(context: Context, account: MailAccount, uid: String, what: String, title: Int): NotificationCompat.Action {
        val intent = Intent(context, MailActionReceiver::class.java).setAction(what).putExtra("account", account.id).putExtra("uid", uid)
        return NotificationCompat.Action(0, context.getString(title), PendingIntent.getBroadcast(context, (account.id + uid + what).hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    private fun notify(context: Context, account: MailAccount, news: List<MailMessage>) {
        val manager = canNotify(context) ?: return
        val first = news.first()
        // One new message opens that message; several open the inbox of the account.
        val target = Intent(context, MailActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MailLink.ACCOUNT, account.id)
        if (news.size == 1) target.putExtra(MailLink.UID, first.id)
        val open = PendingIntent.getActivity(context, account.id.hashCode(), target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val count = context.resources.getQuantityString(R.plurals.mail_new_count, news.size, news.size)
        val text = if (news.size == 1) "${first.senderName.ifBlank { first.senderAddress }}: ${first.subject}" else count
        // On the lock screen who wrote and what about stay hidden (unless the user chose to show everything): only that mail came.
        val publicBuilder = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.channel_mail)).setContentText(count)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(account.email).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_EMAIL).setAutoCancel(true).setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setGroup(GROUP)
        if (news.size == 1 && MailOptions.on(context, MailOption.NotifActions)) {
            builder.addAction(action(context, account, first.id, ACTION_READ, R.string.mail_mark_read))
            builder.addAction(action(context, account, first.id, ACTION_DELETE, R.string.mail_delete))
        }
        // A short answer from the notification: off by default; on the lock screen only when the user chose that too.
        if (news.size == 1 && MailOptions.on(context, MailOption.NotifReply)) {
            val reply = replyAction(context, account, first)
            builder.addAction(reply)
            if (MailOptions.on(context, MailOption.NotifReplyLocked)) publicBuilder.addAction(reply)
        }
        builder.setPublicVersion(publicBuilder.build())
        manager.notify(account.id, NOTIFICATION_ID, builder.build())
    }

    private fun replyAction(context: Context, account: MailAccount, message: MailMessage): NotificationCompat.Action {
        val input = androidx.core.app.RemoteInput.Builder(KEY_REPLY).setLabel(context.getString(R.string.mail_reply)).build()
        val intent = Intent(context, MailActionReceiver::class.java).setAction(ACTION_REPLY).putExtra("account", account.id).putExtra("uid", message.id)
            .putExtra("to", message.senderAddress).putExtra("subject", message.subject).putExtra("mid", message.messageId)
        // Mutable: the text written is put in this intent by the system.
        val pending = PendingIntent.getBroadcast(context, (account.id + message.id + ACTION_REPLY).hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        return NotificationCompat.Action.Builder(0, context.getString(R.string.mail_reply), pending).addRemoteInput(input).setShowsUserInterface(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build()
    }

    const val GROUP = "mail_group"
    const val ACTION_READ = "com.metrowin.launcher.mail.READ"
    const val ACTION_DELETE = "com.metrowin.launcher.mail.DELETE"
    const val ACTION_REPLY = "com.metrowin.launcher.mail.REPLY"
    const val KEY_REPLY = "reply_text"
}

/** The "mark as read" and "delete" buttons of a notification: done on the server, then the notification goes away. Delete goes to the trash, never for good. */
class MailActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val accountId = intent.getStringExtra("account") ?: return
        val uid = intent.getStringExtra("uid")?.toLongOrNull() ?: return
        val pending = goAsync()
        thread(name = "mail-action") {
            try {
                if (intent.action == MailSync.ACTION_REPLY) {
                    reply(context, accountId, intent)
                    return@thread
                }
                val repository = MailRepository(context)
                val account = repository.loadAccounts().firstOrNull { it.id == accountId }
                val client = account?.let { repository.client(it) }
                if (account != null && client != null) {
                    try {
                        if (intent.action == MailSync.ACTION_DELETE) client.delete("INBOX", uid) else client.setFlag("INBOX", uid, javax.mail.Flags.Flag.SEEN, true)
                        MailSync.dismiss(context, accountId)
                    } catch (e: Exception) {
                        Diagnostics.warn("mail.action", e, withMessage = false)
                    } finally {
                        client.close()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** The answer written in a notification goes through the outbox like any message (kept if there is no network), the notification goes away and the message is marked read. */
private fun reply(context: Context, accountId: String, intent: Intent) {
    val text = androidx.core.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MailSync.KEY_REPLY)
    val draft = MailShare.quickReply(text, intent.getStringExtra("to").orEmpty(), intent.getStringExtra("subject").orEmpty(), intent.getStringExtra("mid").orEmpty(), MailOptions.signature(context, accountId))
    if (draft == null) { MailSync.dismiss(context, accountId); return }
    val outcome = kotlinx.coroutines.runBlocking { MailOutbox.submit(context, accountId, draft, emptyList()) }
    if (outcome is SendOutcome.Refused) {
        MailSync.tellNotSent(context, MailErrors.text(context, outcome.error))
        return
    }
    MailSync.dismiss(context, accountId)
    val uid = intent.getStringExtra("uid")?.toLongOrNull() ?: return
    val repository = MailRepository(context)
    val client = repository.loadAccounts().firstOrNull { it.id == accountId }?.let { repository.client(it) } ?: return
    try {
        client.setFlag("INBOX", uid, javax.mail.Flags.Flag.SEEN, true)
    } catch (e: Exception) {
        Diagnostics.warn("mail.action", e, withMessage = false)
    } finally {
        client.close()
    }
}

/** Runs [MailSync.run] when Android calls it. */
class MailSyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "mail-sync") { jobFinished(params, !MailSync.run(applicationContext)) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
