package com.metrowin.launcher

import android.app.Activity
import android.view.KeyEvent
import com.metrowin.launcher.ui.tablet.TabletKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TabletKeysTest {
    private fun key(code: Int, meta: Int = 0) = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, 0, meta)

    @Test
    fun ctrlTabTurnsTheNewestPagerAndTheNewestScreenAnswersFirst() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val turns = mutableListOf<Int>()
        val pager = TabletKeys.addPager { turns += it }
        val asked = mutableListOf<String>()
        val old = TabletKeys.add({ listOf(TabletKeys.Listed("x", KeyEvent.KEYCODE_R)) }) { asked += "old"; true }
        val new = TabletKeys.add({ emptyList() }) { asked += "new"; it.keyCode == KeyEvent.KEYCODE_J }
        try {
            assertTrue(TabletKeys.before(activity, key(KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON)))
            assertTrue(TabletKeys.before(activity, key(KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)))
            assertEquals(listOf(1, -1), turns)
            assertTrue(TabletKeys.after(key(KeyEvent.KEYCODE_J)))
            assertTrue(TabletKeys.after(key(KeyEvent.KEYCODE_R)))
            assertEquals(listOf("new", "new", "old"), asked)
            val names = TabletKeys.shortcutGroup(activity).items.map { it.label.toString() }
            assertEquals("x", names.first())
            assertEquals(4, names.size)
        } finally {
            pager(); old(); new()
        }
    }
}
