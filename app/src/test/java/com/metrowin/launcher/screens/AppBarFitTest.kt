package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.LocalActionBar
import com.metrowin.launcher.ui.components.Mark
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The action bar at four sizes of text in the six languages, with the names the launcher really gives its buttons: no name may be cut ("..."),
 * broken in the middle of a word, or run off the side of the screen, in the Super bar and in the Retro bar opened.
 */
abstract class AppBarFitBase(private val scale: Float, private val widthDp: Int) : ScreenshotBase() {
    @Composable
    private fun items(): List<AppBarItem> = listOf(
        AppBarItem(Mark.Add, stringResource(R.string.bar_pv_new)) {},
        AppBarItem(Mark.Search, stringResource(R.string.bar_search)) {},
        AppBarItem(Mark.Refresh, stringResource(R.string.bar_pv_refresh)) {},
        AppBarItem(Mark.Close, stringResource(R.string.rc_close_all)) {},
    )

    @Composable
    private fun menu(): List<AppBarItem> = listOf(
        AppBarItem(Mark.Gear, stringResource(R.string.bar_pv_settings)) {},
        AppBarItem(Mark.Close, stringResource(R.string.bar_clear)) {},
        AppBarItem(Mark.Check, stringResource(R.string.bar_ok)) {},
        AppBarItem(Mark.Close, stringResource(R.string.bar_cancel)) {},
    )

    private fun check(name: String, style: ActionBarStyle, act: () -> Unit = {}) {
        show(size = DpSize(widthDp.dp, 900.dp), textScale = scale, reduceMotion = true) {
            CompositionLocalProvider(LocalActionBar provides style) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { AppBar(items(), menu = menu(), status = stringResource(R.string.bar_selected, 3)) }
            }
        }
        advance(1_000)
        act()
        compose.waitForIdle()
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

    @Test fun superBar() = check("super", ActionBarStyle.Super)

    @Test fun superBarWithItsMenu() = check("super, menu", ActionBarStyle.Super) { compose.onNodeWithText(compose.activity.getString(R.string.mail_more), ignoreCase = true).performClick() }

    @Test fun retroBarOpen() = check("retro, open", ActionBarStyle.Retro) { compose.onNodeWithTag("retro:more").performClick() }
}

private const val CFG = "-xxhdpi"

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class AppBarFitEn1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w320dp-h900dp$CFG") class AppBarFitEn13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class AppBarFitEn16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class AppBarFitEn2Test : AppBarFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class AppBarFitIt1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w320dp-h900dp$CFG") class AppBarFitIt13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class AppBarFitIt16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class AppBarFitIt2Test : AppBarFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class AppBarFitDe1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w320dp-h900dp$CFG") class AppBarFitDe13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class AppBarFitDe16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class AppBarFitDe2Test : AppBarFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class AppBarFitEs1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w320dp-h900dp$CFG") class AppBarFitEs13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class AppBarFitEs16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class AppBarFitEs2Test : AppBarFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class AppBarFitFr1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w320dp-h900dp$CFG") class AppBarFitFr13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class AppBarFitFr16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class AppBarFitFr2Test : AppBarFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class AppBarFitPt1Test : AppBarFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w320dp-h900dp$CFG") class AppBarFitPt13Test : AppBarFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class AppBarFitPt16Test : AppBarFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class AppBarFitPt2Test : AppBarFitBase(2f, 360)
