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
 * It opens on the card of a person when it is started with [EXTRA_KEY] (the speed dial panels do, on a long touch).
 */
class PeopleActivity : MiniActivity() {
    /** The contact whose card is asked for, until the screen has shown it. */
    private var wanted by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) wanted = intent.getStringExtra(EXTRA_KEY)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        wanted = intent.getStringExtra(EXTRA_KEY)
    }

    @Composable
    override fun Content() = PeopleScreen(wanted) { wanted = null }

    companion object {
        /** The lookup address of the contact to open (string). */
        const val EXTRA_KEY = "people_key"
    }
}
