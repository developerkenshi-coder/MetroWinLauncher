package com.metrowin.launcher.fdroid

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/** What the mini app was asked to open on: a word in the search, the page of an app, or just the search box (F82, F121, F122, F128). */
class FdStart(val query: String?, val pkg: String?, val search: Boolean, val page: Int? = null, val updateAll: Boolean = false, val list: String? = null)

/**
 * The F-Droid store inside the launcher: the catalog of f-droid.org to browse, search, install and update from. It opens with a word already
 * in the search when told one (`query`, or the standard search extra), on the page of an app when told its package (`package`), from a link of
 * f-droid.org to an app or from a text shared that holds one.
 */
class FdroidActivity : MiniActivity() {
    private var start by mutableStateOf<FdStart?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        FdDiag.begin()
        if (savedInstanceState == null) start = startOf(intent)
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start = startOf(intent)
    }

    @Composable
    override fun Content() = FdroidScreen(start)

    companion object {
        const val EXTRA_QUERY = "query"
        const val EXTRA_PACKAGE = "package"

        /** Open with the search box ready, as the shortcut of the icon does (F128). */
        const val EXTRA_SEARCH = "search"

        /** The page of the pivot to open on (2 is the updates), and the wish to update everything (the notification of F232): the user is asked before anything starts. */
        const val EXTRA_PAGE = "page"
        const val EXTRA_UPDATE_ALL = "update_all"

        /** The name of a list of the user to open on (a list kept on Start, F358). */
        const val EXTRA_LIST = "list"

        fun startOf(intent: Intent?): FdStart? {
            val query = startQuery(intent)
            val pkg = startPackage(intent)
            val search = intent?.getBooleanExtra(EXTRA_SEARCH, false) == true
            val page = intent?.getIntExtra(EXTRA_PAGE, -1)?.takeIf { it in 0..6 }
            val all = intent?.getBooleanExtra(EXTRA_UPDATE_ALL, false) == true
            val list = intent?.getStringExtra(EXTRA_LIST)?.takeIf { it.isNotBlank() }
            return if (query == null && pkg == null && !search && page == null && !all && list == null) null else FdStart(query, pkg, search, page, all, list)
        }

        /** The word to put in the search, or null: the search box stays closed. */
        fun startQuery(intent: Intent?): String? =
            (intent?.getStringExtra(EXTRA_QUERY) ?: intent?.getStringExtra(SearchManager.QUERY))?.trim()?.take(60)?.takeIf { it.isNotEmpty() }

        /** The app to open on: told by `package`, by a link of f-droid.org, or by a text shared that holds one (F121, F122). */
        fun startPackage(intent: Intent?): String? =
            intent?.getStringExtra(EXTRA_PACKAGE)?.takeIf { it.isNotBlank() } ?: FdLinks.packageOf(intent?.dataString) ?: FdLinks.packageOf(intent?.getStringExtra(Intent.EXTRA_TEXT))
    }
}
