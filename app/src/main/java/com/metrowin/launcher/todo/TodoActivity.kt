package com.metrowin.launcher.todo

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/** The things to do of the launcher: lists, a date for each (it rings as a reminder), stars, and what is done. */
class TodoActivity : MiniActivity() {
    /** The list a tile of Start asked for, until another one is asked. */
    private var list by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) list = intent?.getStringExtra(EXTRA_LIST)
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_LIST)?.let { list = it }
    }

    @Composable
    override fun Content() = TodoScreen(openId = intent.getLongExtra(EXTRA_TODO, 0L), openList = list)

    companion object {
        /** The id of the thing to do to open at once, put by a result of the search. */
        const val EXTRA_TODO = "todo"

        /** The name of the list to show, put by the tile of a list on Start. */
        const val EXTRA_LIST = "todolist"
    }
}
