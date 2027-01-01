package com.metrowin.launcher

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.dialer.CallbackReminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The "call back" reminders come back after the phone restarts (the alarms of Android do not). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallbackRestoreTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val waiting get() = app.getSharedPreferences("phone_callbacks", Context.MODE_PRIVATE)

    @Test
    fun theWaitingRemindersAreReadAndALineThatIsNotOneIsLeftOut() {
        val read = CallbackReminder.parse(setOf("1700000000000\t+39333\tAnna", "abc\t+39333\tx", "5\t\tx", "7\t0212\tname\twith tab"))
        assertEquals(listOf(Triple(1_700_000_000_000L, "+39333", "Anna"), Triple(7L, "0212", "name\twith tab")), read.sortedByDescending { it.first })
    }

    @Test
    fun aReminderThatWaitsIsPlannedAgainAfterARestart() {
        val at = System.currentTimeMillis() + 3_600_000L
        waiting.edit().putStringSet("waiting", setOf("$at\t+39333\tAnna")).commit()
        CallbackReminder.restore(app)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals(1, alarms.size)
        assertEquals(at, alarms.single().triggerAtMs)
    }

    @Test
    fun aReminderWhoseTimePassedRingsNowAndIsNotKept() {
        waiting.edit().putStringSet("waiting", setOf("1000\t+39333\tAnna")).commit()
        CallbackReminder.restore(app)
        assertTrue(waiting.getStringSet("waiting", null).orEmpty().isEmpty())
        assertTrue(shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
    }
}
