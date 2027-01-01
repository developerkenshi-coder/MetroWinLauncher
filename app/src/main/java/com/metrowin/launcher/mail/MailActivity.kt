package com.metrowin.launcher.mail

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/** The mail app: the shell of the mini apps (look, edge to edge, the page turn) with [MailScreen] in it. */
open class MailActivity : MiniActivity() {
    // What a notification asked for: the account, and the message when it was one (see [MailSync]); spent when the screen has shown it.
    private var link by mutableStateOf<MailLink?>(null)

    override fun lockWanted() = MailOptions.on(this, MailOption.Lock)

    @Composable
    override fun Content() = MailScreen(link = link, onLinkUsed = { link = null })

    override fun onCreate(savedInstanceState: Bundle?) {
        intent?.data?.let(MicrosoftOAuth::deliver)
        if (savedInstanceState == null) link = MailLink.of(intent)
        // The accounts are read and the login to the server is made while the screen is drawn, not after it.
        Thread { MailClients.warm(applicationContext) }.start()
        super.onCreate(savedInstanceState)
    }

    /** The browser comes back here with the answer of the sign in of Microsoft. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let(MicrosoftOAuth::deliver)
        MailLink.of(intent)?.let { link = it }
    }
}

/** The account and the message (its uid) that a mail notification opens, or the message to write that another app asks for; each can be missing. */
data class MailLink(val account: String?, val uid: String?, val draft: Draft? = null) {
    companion object {
        const val ACCOUNT = "account"
        const val UID = "uid"
        fun of(intent: Intent?): MailLink? {
            val account = intent?.getStringExtra(ACCOUNT)
            val draft = draftOf(intent)
            return if (account == null && draft == null) null else MailLink(account, intent?.getStringExtra(UID), draft)
        }

        /** The message another app asks to write: a `mailto:` link, or a text shared with addresses. */
        private fun draftOf(intent: Intent?): Draft? = when (intent?.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> Mailto.parse(intent.dataString)
            Intent.ACTION_SEND -> if (intent.type?.startsWith("text/") == true || intent.hasExtra(Intent.EXTRA_EMAIL)) Mailto.fromShare(
                intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList(), intent.getStringArrayExtra(Intent.EXTRA_CC)?.toList(), intent.getStringArrayExtra(Intent.EXTRA_BCC)?.toList(),
                intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
            ) else null
            else -> null
        }
    }
}

/** A second window of the same app (tablets): a screen of its own, so it can sit beside the first. */
class MailWindowActivity : MailActivity()
