package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.recents.RecentEntry
import com.metrowin.launcher.recents.RecentsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The recent apps at four sizes of text in the six languages: no text may be cut ("..."), broken in the middle of a word, or run off the side of the
 * screen. The mini apps are in the list with their real names (the stock apps of each language), as the apps of the phone are.
 */
abstract class RecentsFitBase(private val scale: Float, private val widthDp: Int) : ScreenshotBase() {
    private fun cards(): List<RecentEntry> = buildList {
        // The names a phone's apps may have are the user's own and may be cut; these are short.
        add(RecentEntry(RecentTasks.Card("org.a", null, 50), "Notes"))
        add(RecentEntry(RecentTasks.Card("org.b", null, 40), "Radio"))
    }

    @Composable
    private fun minis(): List<RecentEntry> = MetroCatalog.apps.filter { it.id in MiniApps.activities }
        .mapIndexed { i, stock -> RecentEntry(RecentTasks.Card(null, stock.id, 30L - i), stringResource(stock.label), stock.glyph) }

    private fun check(name: String, usage: Boolean, shizuku: Boolean, empty: Boolean = false, act: () -> Unit = {}) {
        show(size = DpSize(widthDp.dp, 900.dp), textScale = scale, reduceMotion = true) {
            Column(Modifier.fillMaxSize()) {
                RecentsContent(
                    if (empty) emptyList() else cards() + minis(), loaded = true, previews = emptyMap(), previewsOn = false, usageAllowed = usage, shizuku = shizuku,
                    onOpen = {}, onClose = {}, onCloseAll = {}, onPreviews = {}, onAndroid = {}, onUsage = {},
                )
            }
        }
        advance(1_000)
        act()
        advance(1_000)
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val bad = mutableListOf<String>()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" | ") { it.text }.orEmpty()
            if (text.isBlank()) return@forEach
            val layouts = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull()
            val why = buildList {
                if (layout != null && isCut(layout)) add("cut")
                if (layout != null && brokenWord(layout)) add("word broken")
                if (node.boundsInRoot.left < -1f || node.boundsInRoot.right > width + 1f) add("off the screen")
            }
            if (why.isNotEmpty()) bad += "  [${why.joinToString()}] \"$text\""
        }
        if (bad.isNotEmpty()) fail("${javaClass.simpleName}: $name\n" + bad.joinToString("\n"))
    }

    @Test fun withEverything() = check("usage and Shizuku", usage = true, shizuku = true)

    @Test fun withoutUsageAccess() = check("no usage access", usage = false, shizuku = true)

    @Test fun withoutShizuku() = check("no Shizuku", usage = true, shizuku = false)

    @Test fun withNeither() = check("no usage access, no Shizuku", usage = false, shizuku = false)

    @Test fun nothingOpen() = check("empty", usage = false, shizuku = false, empty = true)
}

private const val CFG = "-xxhdpi"

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class RecentsFitEn1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w320dp-h900dp$CFG") class RecentsFitEn13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class RecentsFitEn16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class RecentsFitEn2Test : RecentsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class RecentsFitIt1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w320dp-h900dp$CFG") class RecentsFitIt13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class RecentsFitIt16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class RecentsFitIt2Test : RecentsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class RecentsFitDe1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w320dp-h900dp$CFG") class RecentsFitDe13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class RecentsFitDe16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class RecentsFitDe2Test : RecentsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class RecentsFitEs1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w320dp-h900dp$CFG") class RecentsFitEs13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class RecentsFitEs16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class RecentsFitEs2Test : RecentsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class RecentsFitFr1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w320dp-h900dp$CFG") class RecentsFitFr13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class RecentsFitFr16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class RecentsFitFr2Test : RecentsFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class RecentsFitPt1Test : RecentsFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w320dp-h900dp$CFG") class RecentsFitPt13Test : RecentsFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class RecentsFitPt16Test : RecentsFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class RecentsFitPt2Test : RecentsFitBase(2f, 360)

/** The cards of the open mini apps behave as the cards of the apps: a touch opens, the cross closes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xxhdpi")
class RecentsCardsTest : ScreenshotBase() {
    @Test
    fun aMiniAppIsACardWithAnOpenAndACrossLikeAnApp() {
        val opened = mutableListOf<String>()
        val closed = mutableListOf<String>()
        val entries = listOf(
            RecentEntry(RecentTasks.Card("org.a", null, 3), "Radio"),
            RecentEntry(RecentTasks.Card(null, "notes", 2), "Notes", MetroCatalog.apps.first { it.id == "notes" }.glyph),
        )
        show(size = DpSize(360.dp, 900.dp), reduceMotion = true) {
            Column(Modifier.fillMaxSize()) {
                RecentsContent(entries, true, emptyMap(), false, true, true, { opened += it.key }, { closed += it.key }, {}, {}, {}, {})
            }
        }
        advance(500)
        compose.onNodeWithTag("recents:org.a").assertExists()
        compose.onNodeWithTag("recents:mini:notes").performClick()
        compose.onNodeWithTag("recents:close:mini:notes").performClick()
        compose.onNodeWithTag("recents:close:org.a").performClick()
        assertEquals(listOf("mini:notes"), opened)
        assertEquals(listOf("mini:notes", "org.a"), closed)
    }

    @Test
    fun aSwipeEndsACardAndALockedOneStaysAndSaysSo() {
        val closed = mutableListOf<String>()
        val locked = mutableListOf<String>()
        val entries = listOf(
            RecentEntry(RecentTasks.Card("org.a", null, 3), "Radio"),
            RecentEntry(RecentTasks.Card("org.b", null, 2), "Notes", locked = true),
        )
        show(size = DpSize(360.dp, 900.dp), reduceMotion = true) {
            Column(Modifier.fillMaxSize()) {
                RecentsContent(entries, true, emptyMap(), false, true, true, {}, { closed += it.key }, {}, {}, {}, {}, { locked += it.key })
            }
        }
        advance(500)
        compose.onNodeWithTag("recents:org.a").performTouchInput { swipeLeft() }
        advance(1_000)
        compose.onNodeWithTag("recents:org.b").performTouchInput { swipeRight() }
        advance(1_000)
        // Both are told; the locked one is still on screen (the screen answers with a note, and does not end it).
        assertEquals(listOf("org.a", "org.b"), closed)
        compose.onNodeWithTag("recents:org.b").assertExists()
        // (org.a slid out of the screen and the test's list does not drop it: the lock button of the one that stayed is touched.)
        compose.onNodeWithTag("recents:lock:org.b").performClick()
        assertEquals(listOf("org.b"), locked)
    }

    private fun draw(usage: Boolean, shizuku: Boolean) {
        show(size = DpSize(360.dp, 900.dp), reduceMotion = true) {
            Column(Modifier.fillMaxSize()) { RecentsContent(emptyList(), true, emptyMap(), false, usage, shizuku, {}, {}, {}, {}, {}, {}) }
        }
        advance(500)
    }

    @Test
    fun withBothThereIsNothingToExplain() {
        draw(usage = true, shizuku = true)
        compose.onNodeWithTag("recents:note:usage").assertDoesNotExist()
        compose.onNodeWithTag("recents:note:shizuku").assertDoesNotExist()
    }

    @Test
    fun withoutThemTheUserIsToldWhatIsMissing() {
        draw(usage = false, shizuku = false)
        compose.onNodeWithTag("recents:note:usage").assertExists()
        compose.onNodeWithTag("recents:note:shizuku").assertExists()
    }
}
