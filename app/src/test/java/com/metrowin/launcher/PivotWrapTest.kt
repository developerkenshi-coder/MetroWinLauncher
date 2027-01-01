package com.metrowin.launcher

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.CompositionLocalProvider
import com.metrowin.launcher.ui.anim.CompressionFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.metrowin.launcher.ui.components.PivotPager
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PivotWrapTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun goesRoundAtBothEnds() {
        lateinit var pager: PagerState
        compose.setContent {
            pager = rememberPagerState { 3 }
            // With the squash of the app: a wrap must not leave it stuck, or the next swipe is spent taking it back.
            CompositionLocalProvider(LocalOverscrollFactory provides CompressionFactory) {
                PivotPager(pager, Modifier.testTag("p").fillMaxSize()) { Box(Modifier.fillMaxSize()) }
            }
        }
        fun swipe(left: Boolean): Int {
            compose.onNodeWithTag("p").performTouchInput { if (left) swipeLeft() else swipeRight() }
            compose.waitForIdle()
            return pager.currentPage
        }
        assertEquals(2, swipe(left = false))
        assertEquals(0, swipe(left = true))
        assertEquals(1, swipe(left = true))
    }
}
