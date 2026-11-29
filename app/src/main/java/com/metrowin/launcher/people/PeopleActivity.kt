package com.metrowin.launcher.people

import android.content.Intent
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

    private fun ask(intent: Intent) {
        wantedKey = intent.getStringExtra(EXTRA_KEY)
        wantedNumber = intent.getStringExtra(EXTRA_NUMBER)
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
    override fun Content() = PeopleScreen(wantedKey, wantedNumber) { wantedKey = null; wantedNumber = null }

    companion object {
        /** The lookup address of the contact to open (string). */
        const val EXTRA_KEY = "people_key"

        /** The number to open (string): its contact's card when the contacts know it, else a card of the number alone. */
        const val EXTRA_NUMBER = "people_number"
    }
}
