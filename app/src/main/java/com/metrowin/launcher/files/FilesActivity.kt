package com.metrowin.launcher.files

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity
import java.io.File

/** The file manager of the launcher: two panels, copy and move between them, a trash, archives, bookmarks and a text editor. */
open class FilesActivity : MiniActivity() {
    /** The folder (or file) a tile of Start asks for. */
    private var start by mutableStateOf<File?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) start = intent.getStringExtra(PATH)?.let(::File)
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(PATH)?.let { start = File(it) }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = FilesKeys.handler?.invoke(event) == true || super.onKeyDown(keyCode, event)

    @Composable
    override fun Content() = FilesScreen(start = start)

    companion object {
        const val PATH = "com.metrowin.launcher.files.PATH"
    }
}

/** A second window of the same app (tablets): a screen of its own, so it can sit beside the first. */
class FilesWindowActivity : FilesActivity()
