package com.metrowin.launcher.notes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/**
 * The notes of the launcher: text with titles, lists and boxes to tick, sketches for diagrams, a backup to keep and to restore. It also opens a text file
 * (.txt, .md) that another app hands over, as a new note, and starts a new note when it is asked to ([EXTRA_NEW], the shortcut of the icon).
 */
open class NotesActivity : MiniActivity() {
    /** A text file from another app, until the screen has made a note of it. */
    private var file by mutableStateOf<Uri?>(null)
    private var fresh by mutableStateOf(false)

    private fun read(intent: Intent) {
        file = intent.data?.takeIf { (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_EDIT) && it.scheme == "content" && it.authority?.startsWith(packageName) != true }
        fresh = intent.getBooleanExtra(EXTRA_NEW, false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) read(intent)
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    @Composable
    override fun Content() = NotesScreen(openId = intent.getStringExtra(EXTRA_NOTE), file = file, fresh = fresh) { file = null; fresh = false }

    companion object {
        /** The id of the note to open at once, put by a result of the search. */
        const val EXTRA_NOTE = "note"

        /** True in the intent that asks for a new, empty note. */
        const val EXTRA_NEW = "note_new"
    }
}

/** A second window of the same app (tablets): a screen of its own, so it can sit beside the first. */
class NotesWindowActivity : NotesActivity()
