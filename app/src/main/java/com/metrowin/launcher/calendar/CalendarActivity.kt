package com.metrowin.launcher.calendar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/**
 * The calendar of the launcher: the events of the phone as an agenda, a month and a week, and a form to write, change and delete them.
 * Other apps open it with a calendar file (VIEW, to see and import it) or ask for a new event (INSERT, the form opens filled in).
 */
class CalendarActivity : MiniActivity() {
    private var file by mutableStateOf<Uri?>(null)
    private var insert by mutableStateOf<CalEvent?>(null)

    /** Grows with each new request from outside, so the screen is made again on it. */
    private var serial by mutableIntStateOf(0)

    private fun ask(intent: Intent) {
        file = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && com.metrowin.launcher.files.FilePick.incoming(this, it) }
        insert = intent.takeIf { it.action == Intent.ACTION_INSERT }?.let {
            fun text(vararg keys: String) = keys.firstNotNullOfOrNull { k -> it.getStringExtra(k) }
            fun time(k: String) = it.getLongExtra(k, 0L)
            CalendarInsert.event(
                text(CalendarContract.Events.TITLE), time(CalendarContract.EXTRA_EVENT_BEGIN_TIME), time(CalendarContract.EXTRA_EVENT_END_TIME),
                it.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false), text(CalendarContract.Events.EVENT_LOCATION, "location"),
                text(CalendarContract.Events.DESCRIPTION), CalendarLogic.nextHour(System.currentTimeMillis(), java.time.ZoneId.systemDefault()),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) ask(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ask(intent)
        serial++
    }

    @Composable
    override fun Content() = key(serial) {
        CalendarScreen(
            initialDay = intent.getLongExtra(EXTRA_DAY, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }?.let(java.time.LocalDate::ofEpochDay),
            draft = intent.getStringExtra(EXTRA_NEW_TITLE)?.let { it to intent.getStringExtra(EXTRA_NEW_NOTE).orEmpty() },
            insert = insert, icsFile = file,
        )
    }

    companion object {
        /** The day (an epoch day) the calendar opens on: what a touch on the event of an info tile asks for. */
        const val EXTRA_DAY = "day"

        /** The title and the notes of a new event the form opens on (a message that became an event). */
        const val EXTRA_NEW_TITLE = "new_title"
        const val EXTRA_NEW_NOTE = "new_note"
    }
}
