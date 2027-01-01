package com.metrowin.launcher

import android.content.Intent
import com.metrowin.launcher.notes.NotesActivity
import com.metrowin.launcher.todo.TodoActivity
import com.metrowin.launcher.ui.mini.PageTurn
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A page opened from a page that turned turns in too, and is not taken for one opened from Start. */
@RunWith(RobolectricTestRunner::class)
class PageTurnInsideTest {
    private fun opened(parent: Intent?): Intent {
        val activity = Robolectric.buildActivity(TodoActivity::class.java, parent).create().get()
        activity.startActivity(Intent(activity, NotesActivity::class.java))
        return shadowOf(activity).nextStartedActivity
    }

    @Test
    fun turnIsPassedOn() {
        val child = opened(Intent().putExtra(PageTurn.EXTRA, true))
        assertEquals(true, child.getBooleanExtra(PageTurn.INSIDE, false))
        assertEquals(false, child.hasExtra(PageTurn.EXTRA))
    }

    @Test
    fun noTurnNoExtra() = assertEquals(false, opened(null).hasExtra(PageTurn.INSIDE))
}
