package com.metrowin.launcher.mail

import android.content.Context

/** Runs the out-of-office on the new messages that a look at the inbox found ([MailSync.lookAt]). It runs only while the app looks at the mail: a closed phone answers nothing. */
object MailAutoReply {
    /** Blocking, off the main thread. A message whose headers or answer fail is skipped; it is not answered later (no second try that could answer twice). */
    fun run(context: Context, account: MailAccount, client: MailClient, news: List<MailMessage>) {
        val config = MailOptions.autoReply(context) ?: return
        val now = System.currentTimeMillis()
        if (!AutoReply.active(config, now)) return
        val answered = MailAnswered.list(context).toMutableSet()
        news.forEach { m ->
            val who = m.senderAddress.trim().lowercase()
            val headers = runCatching { client.headers("INBOX", m.id.toLong()) }.getOrNull() ?: return@forEach
            if (!AutoReply.shouldReply(config, now, headers, who, account.email, answered)) return@forEach
            // Marked before it is sent: a failure never leads to a second answer.
            MailAnswered.add(context, who)
            answered += who
            runCatching { client.send(m.senderAddress, "", MailThreads.reply(m.subject), config.text, inReplyTo = m.messageId, references = m.refs, auto = true) }
        }
    }
}
