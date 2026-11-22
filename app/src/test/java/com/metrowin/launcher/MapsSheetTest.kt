package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.kindSymbol
import com.metrowin.launcher.maps.sheetLevelFor
import com.metrowin.launcher.maps.sheetTargets
import com.metrowin.launcher.maps.snapNorth
import com.metrowin.launcher.maps.padded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The sheet of the map (its three heights), the turn that snaps to north, the room left for the sheet, and what the store keeps for them. */
@RunWith(RobolectricTestRunner::class)
class MapsSheetTest {
    private val targets = sheetTargets(1000f, 2f)

    @Test
    fun threeHeightsGrowAndThePeekNeverTakesMoreThanFortyPercent() {
        assertTrue(targets[0] < targets[1] && targets[1] < targets[2])
        assertEquals(344f, targets[0], 0.01f)
        assertEquals(400f, sheetTargets(1000f, 3f)[0], 0.01f)
    }

    @Test
    fun aSheetLetGoSettlesOnTheNearestHeightOrClosesUnderTheLowest() {
        assertEquals(0, sheetLevelFor(targets[0] + 20, targets, 0f))
        assertEquals(1, sheetLevelFor(targets[1] - 30, targets, 0f))
        assertEquals(2, sheetLevelFor(targets[2] - 10, targets, 0f))
        assertEquals(-1, sheetLevelFor(targets[0] * 0.5f, targets, 0f))
    }

    @Test
    fun aFastFlickGoesPastTheNearestHeight() {
        // At the middle height a flick up (negative speed) goes to the tallest, a flick down to the peek.
        assertEquals(2, sheetLevelFor(targets[1], targets, -3000f))
        assertEquals(0, sheetLevelFor(targets[1], targets, 3000f))
    }

    @Test
    fun aTurnThatEndsNearNorthSnapsToIt() {
        assertEquals(0f, snapNorth(3f), 0f)
        assertEquals(0f, snapNorth(-4f), 0f)
        assertEquals(0f, snapNorth(357f), 0f)
        assertEquals(40f, snapNorth(40f), 0f)
        assertEquals(-40f, snapNorth(-40f), 0f)
    }

    @Test
    fun theBoxIsMovedOutSoItFitsBetweenTheSearchBoxAndTheSheet() {
        // 1 degree tall, a tenth of the screen covered above and a third under: the box takes 0.5667 of the screen.
        val (north, south) = padded(11.0, 10.0, 0.1, 1.0 / 3)
        val whole = 1.0 / (1 - 0.1 - 1.0 / 3)
        assertEquals(11.0 + whole * 0.1, north, 1e-9)
        assertEquals(10.0 - whole / 3, south, 1e-9)
        assertEquals(11.0 to 10.0, padded(11.0, 10.0, 0.0, 0.0))
    }

    @Test
    fun placesFoundNearMeHaveASignOfTheirKind() {
        assertEquals("+", kindSymbol("pharmacy"))
        assertEquals("ATM", kindSymbol("atm"))
        assertNull(kindSymbol("amenity"))
    }

    @Test
    fun theStoreKeepsTheHeightOfTheSheetAndWhatWasShown() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertEquals(0, store.sheetLevel)
        store.sheetLevel = 2
        assertEquals(2, store.sheetLevel)
        store.sheetLevel = 9
        assertEquals(2, store.sheetLevel)
        assertFalse(store.seen("guide"))
        store.setSeen("guide")
        assertTrue(store.seen("guide"))
    }

    @Test
    fun theZoomButtonsAreOnAndTheTintIsOffUntilTheUserChooses() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        assertTrue(store.on(MapsOption.ZoomButtons))
        assertFalse(store.on(MapsOption.AccentTint))
    }
}
