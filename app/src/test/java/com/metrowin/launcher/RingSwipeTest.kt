package com.metrowin.launcher

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.metrowin.launcher.clock.RingActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The alarm screen dragged up stops the alarm; a brush of the finger does not. */
@RunWith(RobolectricTestRunner::class)
class RingSwipeTest {
    @get:Rule val compose = createAndroidComposeRule<RingActivity>()

    @Test
    fun aDragUpStopsTheAlarm() {
        compose.onNodeWithTag("ring:screen").performTouchInput { swipeUp(startY = bottom * 0.5f, endY = bottom * 0.45f, durationMillis = 400) }
        compose.runOnIdle { assertFalse(compose.activity.isFinishing) }
        compose.onNodeWithTag("ring:screen").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue(compose.activityRule.scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED || compose.activity.isFinishing)
    }
}
