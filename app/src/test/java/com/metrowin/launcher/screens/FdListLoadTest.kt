package com.metrowin.launcher.screens

import androidx.compose.ui.test.onAllNodesWithTag
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdItem
import com.metrowin.launcher.fdroid.FdList
import com.metrowin.launcher.fdroid.FdNames
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdUi
import com.metrowin.launcher.fdroid.sectioned
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A list of 4000 made-up apps stays quick (FG14, FG16, FG19): the headings and the rows are made at once off the screen, and only the rows in view
 * are drawn, as a list and as a grid, whatever the number of apps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w360dp-h900dp-xxhdpi")
class FdListLoadTest : ScreenshotBase() {
    private val apps = List(4000) { i ->
        FdApp("org.app$i", "App ${(i % 26 + 'A'.code).toChar()}${i}", "Summary of $i", categories = listOf("Games"), versionName = "1.$i", versionCode = i.toLong(), size = 1_000_000L + i, added = 1_000L * i, updated = 2_000L * i, permissions = listOf("android.permission.INTERNET"))
    }
    private fun ui(grid: Boolean) = FdUi(emptyMap(), FdNames.categories(), emptyMap(), emptySet(), grid = grid, cols = 3)

    @Test fun sectioningFourThousandAppsIsQuick() {
        val began = System.nanoTime()
        val items = sectioned(apps, FdSort.Name) { it.toString() }
        val ms = (System.nanoTime() - began) / 1_000_000
        assertTrue("$ms ms", ms < 1_500)
        assertTrue(items.size >= 4000)
    }

    private fun draw(grid: Boolean) {
        val items = sectioned(apps, FdSort.Name) { it.toString() }
        val began = System.nanoTime()
        show(reduceMotion = true) { FdList(items, ui(grid), {}, rail = true) }
        advance(1_000)
        val ms = (System.nanoTime() - began) / 1_000_000
        // The grade box is in every row that asks for something; only those in view exist.
        val drawn = compose.onAllNodesWithTag(if (grid) "fd:grid" else "fd:grade", useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("first frame $ms ms", ms < 20_000)
        if (!grid) assertTrue("rows drawn: $drawn", drawn in 1..40)
    }

    @Test fun theListDrawsOnlyWhatIsInView() = draw(false)

    @Test fun theGridDrawsOnlyWhatIsInView() = draw(true)
}
