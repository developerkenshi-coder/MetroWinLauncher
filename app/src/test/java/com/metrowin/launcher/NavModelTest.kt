package com.metrowin.launcher

import com.metrowin.launcher.data.NavBarFit
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.data.NavGlyphs
import com.metrowin.launcher.data.NavTouch
import com.metrowin.launcher.data.NavTouch.Out
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The buttons of the navigation bar, where they sit, what a finger on them means, and the signs they are drawn with. */
class NavModelTest {
    @Test
    fun anOrderIsTwoToFourKnownButtonsEachOnce() {
        for (ok in listOf("012", "01", "0123", "3210", "09", "4567")) assertTrue(ok, NavButtons.valid(ok))
        for (bad in listOf("", "0", "01234", "00", "0a", "011", null)) assertFalse(bad.toString(), NavButtons.valid(bad))
        assertEquals("012", NavButtons.orDefault("x"))
        assertEquals("01", NavButtons.withoutSearch("012"))
        assertEquals("30", NavButtons.withoutSearch("320"))
        assertEquals("01", NavButtons.withoutSearch("12"))
    }

    @Test
    fun theButtonsAreAnEvenShareOfTheWidthWhateverTheirNumber() {
        assertEquals(listOf(60f, 180f, 300f), NavButtons.centers(360f, 100).toList().map { Math.round(it).toFloat() })
        assertEquals(listOf(50f, 150f, 250f, 350f), NavButtons.centers(400f, 100, 4).toList())
        assertEquals(listOf(100f, 300f), NavButtons.centers(400f, 100, 2).toList())
        // Closer together: still around the middle.
        assertEquals(listOf(125f, 175f, 225f, 275f), NavButtons.centers(400f, 50, 4).toList())
    }

    @Test
    fun forOneHandTheButtonsGatherAtASideAndNeverLeaveTheBar() {
        val left = NavButtons.centers(360f, 70, 3, align = 1)
        val right = NavButtons.centers(360f, 70, 3, align = 2)
        assertTrue(left[1] < 180f && right[1] > 180f)
        assertTrue(left[0] >= 0f && right[2] <= 360f)
        assertEquals(left[1] + right[1], 360f, 0.01f)
        // Wide apart there is no room to gather: they stay where they fit.
        assertTrue(NavButtons.centers(360f, 110, 3, align = 1)[0] >= 0f)
        assertEquals(NavButtons.centers(360f, 100).toList(), NavButtons.centers(360f, 100, 3, 0).toList())
    }

    @Test
    fun aTouchBetweenTheButtonsHitsNoneWhenThereAreDeadZones() {
        assertEquals(0, NavButtons.nearestWithin(70f, 360f, 100, 3, 0, 40f))
        assertEquals(-1, NavButtons.nearestWithin(130f, 360f, 100, 3, 0, 40f))
        assertEquals(1, NavButtons.nearest(130f, 360f, 100))
        assertEquals(2, NavButtons.nearest(300f, 400f, 100, 4))
    }

    private fun touch(
        deadRadius: Float? = null, debounceMs: Long = 0, doubleOn: Set<Char> = emptySet(), swipeApps: Boolean = false, swipeUp: Boolean = false,
        doubleEmpty: Boolean = false, twoFingers: Boolean = false, emptyTap: Boolean = false, tripleOn: Set<Char> = emptySet(), swipeDown: Boolean = false,
    ) = NavTouch(NavTouch.Config(360f, 100, "012", 0, 16f, deadRadius, debounceMs, doubleOn, 300, swipeApps, swipeUp, doubleEmpty, twoFingers, emptyTap, tripleOn, swipeDown))

    private fun NavTouch.tap(x: Float, at: Long): Out? { down(x, 0f); return up(x, 0f, at) }

    @Test
    fun aTapIsAPressOfTheButtonUnderTheFinger() {
        val t = touch()
        assertEquals(Out.Press('0'), t.tap(40f, 0))
        assertEquals(Out.Press('1'), t.tap(180f, 100))
        assertEquals(Out.Press('2'), t.tap(350f, 200))
    }

    @Test
    fun aLongPressIsNoPressWhenTheFingerLifts() {
        val t = touch()
        t.down(180f, 0f)
        t.held()
        assertNull(t.up(180f, 0f, 600))
    }

    @Test
    fun aSecondPressWithinTheTimeIsADoublePressForTheButtonsThatHaveOne() {
        val t = touch(doubleOn = setOf('1'))
        assertEquals(Out.Press('1'), t.tap(180f, 0))
        assertEquals(Out.Double('1'), t.tap(180f, 200))
        // The third is a first again.
        assertEquals(Out.Press('1'), t.tap(180f, 300))
        // Too slow, or another button, or one that has no double: presses.
        assertEquals(Out.Press('1'), t.tap(180f, 900))
        assertEquals(Out.Press('0'), t.tap(40f, 1000))
        assertEquals(Out.Press('0'), t.tap(40f, 1100))
    }

    @Test
    fun threeQuickPressesAreATriplePressForTheButtonsThatHaveOne() {
        val t = touch(tripleOn = setOf('1'))
        assertEquals(Out.Press('1'), t.tap(180f, 0))
        assertEquals(Out.Press('1'), t.tap(180f, 200))
        assertEquals(Out.Triple('1'), t.tap(180f, 400))
        // The fourth begins again.
        assertEquals(Out.Press('1'), t.tap(180f, 500))
        // Too slow for the third, or another button in between: no triple.
        assertEquals(Out.Press('1'), t.tap(180f, 600))
        assertEquals(Out.Press('1'), t.tap(180f, 1200))
        assertEquals(Out.Press('0'), t.tap(40f, 1300))
        assertEquals(Out.Press('0'), t.tap(40f, 1400))
        assertEquals(Out.Press('1'), t.tap(180f, 1500))
    }

    @Test
    fun aDoubleAndATripleCanLiveOnTheSameButton() {
        val t = touch(doubleOn = setOf('1'), tripleOn = setOf('1'))
        assertEquals(Out.Press('1'), t.tap(180f, 0))
        assertEquals(Out.Double('1'), t.tap(180f, 200))
        assertEquals(Out.Triple('1'), t.tap(180f, 400))
    }

    @Test
    fun aSwipeDownOnTheBarPutsItAwayOnlyWhenAskedFor() {
        val t = touch(swipeDown = true)
        t.down(180f, 10f); t.move(180f, 70f)
        assertEquals(Out.SwipeDown, t.up(180f, 70f, 0))
        // Sideways wins over down, a short move is nothing, and with the switch off it is nothing.
        t.down(180f, 10f); t.move(260f, 40f)
        assertNull(t.up(260f, 40f, 10))
        assertNull(touch().run { down(180f, 10f); move(180f, 70f); up(180f, 70f, 20) })
    }

    @Test
    fun theWayToTheGesturesIsTheOverlayThenTheSetting() {
        val on = com.metrowin.launcher.data.ShizukuNavMode.commands(true)
        assertEquals(listOf("cmd", "overlay", "enable-exclusive", "--category", "com.android.internal.systemui.navbar.gestural"), on[0].toList())
        assertEquals(listOf("settings", "put", "secure", "navigation_mode", "2"), on[1].toList())
        val off = com.metrowin.launcher.data.ShizukuNavMode.commands(false)
        assertEquals("com.android.internal.systemui.navbar.threebutton", off[0].last())
        assertEquals("0", off[1].last())
    }

    @Test
    fun theActionCenterIsAButtonOfItsOwnThatCanBeInTheOrder() {
        assertTrue(NavButtons.valid("01c"))
        assertEquals(NavButtons.Kind.ActionCenter, NavButtons.Kind.of('c'))
        assertTrue(NavGlyphs.of(NavButtons.Kind.ActionCenter).isNotEmpty())
        assertTrue('c' in com.metrowin.launcher.data.NavBarOpts.ACTIONS)
    }

    @Test
    fun aQuickSecondPressOfTheSameButtonIsLostWhenTheUserAsksForThat() {
        val t = touch(debounceMs = 250)
        assertEquals(Out.Press('0'), t.tap(40f, 0))
        assertNull(t.tap(40f, 100))
        assertEquals(Out.Press('0'), t.tap(40f, 400))
        assertEquals(Out.Press('1'), t.tap(180f, 450))
    }

    @Test
    fun aSwipeAlongTheBarChangesAppAndAnUpwardOneFromTheLogoOpensTheRecents() {
        val t = touch(swipeApps = true, swipeUp = true)
        t.down(180f, 10f); t.move(100f, 10f)
        assertEquals(Out.NextApp, t.up(100f, 10f, 0))
        t.down(180f, 10f); t.move(260f, 10f)
        assertEquals(Out.PreviousApp, t.up(260f, 10f, 10))
        t.down(180f, 40f); t.move(180f, -20f)
        assertEquals(Out.SwipeUp('1'), t.up(180f, -20f, 20))
        // A small move is still a tap; a swipe when the gesture is off is nothing.
        t.down(180f, 10f); t.move(185f, 10f)
        assertEquals(Out.Press('1'), t.up(185f, 10f, 1000))
        val off = touch()
        off.down(180f, 10f); off.move(100f, 10f)
        assertNull(off.up(100f, 10f, 0))
    }

    @Test
    fun duringACallATouchBetweenTheButtonsIsTheWayBackToTheCall() {
        val t = touch(deadRadius = 40f, emptyTap = true)
        assertEquals(Out.EmptyTap, t.tap(130f, 0))
        assertEquals(Out.Press('0'), t.tap(40f, 100))
        assertEquals(Out.Press('1'), t.tap(180f, 200))
    }

    @Test
    fun theSpaceBetweenTheButtonsOnlyTakesADoublePress() {
        val t = touch(deadRadius = 40f, doubleEmpty = true)
        assertNull(t.tap(130f, 0))
        assertEquals(Out.EmptyDouble, t.tap(130f, 200))
        assertNull(t.tap(130f, 250))
        val none = touch(deadRadius = 40f)
        assertNull(none.tap(130f, 0))
        assertNull(none.tap(130f, 100))
        assertNull(none.buttonAt(130f))
        assertEquals('1', touch().buttonAt(130f))
    }

    @Test
    fun twoFingersAreOnceAndTakeTheTouchAway() {
        val t = touch(twoFingers = true)
        t.down(180f, 0f)
        assertEquals(Out.TwoFingers, t.secondFinger())
        assertNull(t.secondFinger())
        assertNull(t.up(180f, 0f, 0))
        assertNull(touch().also { it.down(1f, 1f) }.secondFinger())
    }

    @Test
    fun everyButtonHasASignInsideItsSquare() {
        for (kind in NavButtons.Kind.entries) {
            val prims = NavGlyphs.of(kind)
            assertTrue("$kind has a sign", prims.isNotEmpty())
            val xs = prims.flatMap {
                when (it) {
                    is NavGlyphs.Line -> listOf(it.x1, it.x2, it.y1, it.y2)
                    is NavGlyphs.Box -> listOf(it.left, it.right, it.top, it.bottom)
                    is NavGlyphs.Round -> listOf(it.cx - it.radius, it.cx + it.radius, it.cy - it.radius, it.cy + it.radius)
                    is NavGlyphs.Path -> it.points.flatMap { p -> listOf(p.first, p.second) }
                }
            }
            // The lens of search reaches a little beyond (as it always did): 1.06.
            assertTrue("$kind stays in the square", xs.all { it in -1.06f..1.06f })
        }
        assertEquals(11, NavButtons.Kind.entries.size)
        assertEquals(4, NavGlyphs.of(NavButtons.Kind.Start).size)
    }

    @Test
    fun theWindowOfTheBarNeverSticksOutAboveTheBarOfAndroid() {
        assertEquals(0, NavBarFit.excess(windowTop = 2184, barTop = 2184))
        assertEquals(0, NavBarFit.excess(windowTop = 2190, barTop = 2184))
        assertEquals(24, NavBarFit.excess(windowTop = 2160, barTop = 2184))
    }
}
