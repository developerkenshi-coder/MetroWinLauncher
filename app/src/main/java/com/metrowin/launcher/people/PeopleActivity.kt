package com.metrowin.launcher.people

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/**
 * The People hub: the latest people, all the contacts, what is new, the favourites, and the card of each person with the history.
 * It opens on a card when it is started with [EXTRA_KEY] (a contact) or [EXTRA_NUMBER] (a number, known to the contacts or not): the
 * speed dial pages and the phone do, on a long touch.
 */
class PeopleActivity : MiniActivity() {
    /** The card asked for, until the screen has shown it. */
    private var wantedKey by mutableStateOf<String?>(null)
    private var wantedNumber by mutableStateOf<String?>(null)

    /** A vCard file another app opened here: shown first, imported only when the user says so. */
    private var wantedFile by mutableStateOf<Uri?>(null)

    private fun ask(intent: Intent) {
        wantedKey = intent.getStringExtra(EXTRA_KEY)
        wantedNumber = intent.getStringExtra(EXTRA_NUMBER)
        wantedFile = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && com.metrowin.launcher.files.FilePick.incoming(this, it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) ask(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ask(intent)
    }

    @Composable
    override fun Content() = PeopleScreen(wantedKey, wantedNumber, vcf = wantedFile) { wantedKey = null; wantedNumber = null; wantedFile = null }

    companion object {
        /** The lookup address of the contact to open (string). */
        const val EXTRA_KEY = "people_key"

        /** The number to open (string): its contact's card when the contacts know it, else a card of the number alone. */
        const val EXTRA_NUMBER = "people_number"
    }
}

/**
 * The contact picker of other apps (PICK and GET_CONTENT on contacts, numbers and mail addresses): the list of the hub, and a touch gives back the
 * address of the contact or of the one number or address chosen, with the right to read it. It runs in the task of the app that asked.
 */
class PeoplePickActivity : MiniActivity() {
    private val kind get() = PeoplePick.kind(intent.action, intent.resolveType(this))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (kind == null) finish()
    }

    @Composable
    override fun Content() {
        val k = kind ?: return
        PeopleScreen(pick = PeoplePicker(k) { uri ->
            setResult(RESULT_OK, Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            finish()
        })
    }
}

/** What the hub is asked to pick, and what it does with the answer. */
class PeoplePicker(val kind: PickKind, val done: (Uri) -> Unit)
