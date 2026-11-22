package com.metrowin.launcher.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.fdroid.FdAge
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdAppOfTheDay
import com.metrowin.launcher.fdroid.FdBand
import com.metrowin.launcher.fdroid.FdCarousel
import com.metrowin.launcher.fdroid.FdCategoryTiles
import com.metrowin.launcher.fdroid.FdEmpty
import com.metrowin.launcher.fdroid.FdFactTiles
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdFilterPanel
import com.metrowin.launcher.fdroid.FdFilterSummary
import com.metrowin.launcher.fdroid.FdGrade
import com.metrowin.launcher.fdroid.FdJob
import com.metrowin.launcher.fdroid.FdNames
import com.metrowin.launcher.fdroid.FdOptionsSheet
import com.metrowin.launcher.fdroid.FdPhase
import com.metrowin.launcher.fdroid.FdPill
import com.metrowin.launcher.fdroid.FdQuickSheet
import com.metrowin.launcher.fdroid.FdRow
import com.metrowin.launcher.fdroid.FdSearchGroups
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdSortSheet
import com.metrowin.launcher.fdroid.FdState
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdTabs
import com.metrowin.launcher.fdroid.FdUi
import com.metrowin.launcher.fdroid.newestByCategory
import androidx.compose.ui.graphics.Color
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The screens and sheets of the first half of F-Droid (rows, cells, categories, new apps, filters, the page of an app) at four sizes of text in
 * the six languages: no text may be cut ("..."), broken in the middle of a word, or run off the side of the screen (FG1 to FG50). What the user or the
 * catalog writes (a name, a summary) may be cut in a list, so the apps here have short ones.
 */
abstract class FdFitBase(private val scale: Float, private val widthDp: Int) : ScreenshotBase() {
    private val now = 1_795_000_000_000L
    private val day = 86_400_000L

    private fun app(id: String, name: String, cats: List<String> = listOf("Games"), added: Long = now - 3 * day, updated: Long = now - 2 * day, anti: List<String> = emptyList(), perms: List<String> = emptyList(), code: Long = 2, compat: String = "") =
        FdApp(id, name, "Notes", categories = cats, versionName = "1.4.2", versionCode = code, size = 4_500_000, added = added, updated = updated, anti = anti, permissions = perms, license = "GPL-3.0-only", author = "Ada", compat = compat, minSdk = 40)

    private val apps = listOf(
        app("org.a", "Notes"),
        app("org.b", "Tracker", anti = listOf("Tracking", "NonFreeNet"), perms = listOf("android.permission.INTERNET", "android.permission.ACCESS_FINE_LOCATION", "android.permission.CAMERA")),
        app("org.c", "Radio", perms = listOf("android.permission.VIBRATE"), updated = now - 900 * day, code = 3),
        app("org.d", "Old", compat = "sdk", added = now - 100 * day),
        app("org.e", "Maps", cats = listOf("Navigation", "Time")),
    )
    private fun ui(density: Int = 1, simple: Boolean = false, grid: Boolean = false, why: Map<String, String> = emptyMap()) = FdUi(
        mapOf("org.a" to 1L, "org.c" to 3L), FdNames.categories(), mapOf("Tracking" to "Tracks you", "NonFreeNet" to "Non-free network"), setOf("org.e"), listOf("not"), now,
        ignored = setOf("org.e"), density = density, summary = true, version = true, size = true, grid = grid, swipe = true, simple = simple, showAnti = false, why = why,
    )

    private fun check(name: String, edge: Boolean = true, act: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
        show(size = DpSize(widthDp.dp, 900.dp), textScale = scale, reduceMotion = true) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = content) }
        advance(1_000)
        act()
        advance(1_000)
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val bad = mutableListOf<String>()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            if (node.config.contains(SemanticsProperties.EditableText)) return@forEach
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" | ") { it.text }.orEmpty()
            if (text.isBlank()) return@forEach
            val layouts = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull()
            val why = buildList {
                if (layout != null && isCut(layout)) add("cut")
                if (layout != null && brokenWord(layout)) add("word broken")
                if (edge && (node.boundsInRoot.left < -1f || node.boundsInRoot.right > width + 1f)) add("off the screen")
            }
            if (why.isNotEmpty()) bad += "  [${why.joinToString()}] \"$text\""
        }
        if (bad.isNotEmpty()) fail("${javaClass.simpleName}: $name\n" + bad.joinToString("\n"))
    }

    @Test fun rowsOfTheList() = check("rows") { apps.forEach { FdRow(it, ui(), false) {} } }

    @Test fun rowsCompactAndRoomy() = check("rows, densities") { FdRow(apps[0], ui(0), false) {}; FdRow(apps[1], ui(2), false) {}; FdRow(apps[2], ui(2), false) {} }

    @Test fun rowsInSimpleMode() = check("rows, simple") { apps.take(3).forEach { FdRow(it, ui(simple = true), false) {} } }

    @Test fun rowsOfSuggestionsSayWhy() = check("rows, why") { FdRow(apps[4], ui(why = mapOf("org.e" to "Notes")), false) {} }

    @Test fun pillsAndTheGrade() = check("pills") {
        FdPill(stringResource(R.string.fd_update_available), com.metrowin.launcher.fdroid.FdStyle.update)
        FdPill(stringResource(R.string.fd_is_installed), com.metrowin.launcher.fdroid.FdStyle.fresh)
        "ABCDE".forEach { FdGrade(it) }
    }

    @Test fun categoryTiles() = check("category tiles") {
        val counts = FdNames.categoryIds.mapIndexed { i, id -> id to 12 + i * 37 }
        FdCategoryTiles(counts, 4321, newestByCategory(apps), ui()) {}
    }

    @Test fun theAppOfTheDayAndTheCarousels() = check("today, carousels") {
        FdAppOfTheDay(app("org.x", "Notes")) {}
        FdCarousel(stringResource(R.string.fd_car_added), apps, "t1") {}
        FdCarousel(stringResource(R.string.fd_car_updated), apps, "t2") {}
    }

    @Test fun emptyStates() = check("empty") {
        FdEmpty("♡", stringResource(R.string.fd_no_favorites))
        FdEmpty("↑", stringResource(R.string.fd_no_updates))
        FdEmpty("⌕", stringResource(R.string.fd_no_results))
    }

    @Test fun theFiltersThatAreOnAsChips() = check("filter chips") {
        FdFilterSummary(
            FdFilter(categories = setOf("Games", "Time"), onlyFree = true, noAnti = setOf("Tracking"), noInternet = true, maxSizeMb = 20, age = FdAge.Year, localized = true, state = FdState.Updatable),
            ui(), {}, onChange = {},
        )
    }

    @Test fun theFilterPanel() = check("filter panel") {
        FdFilterPanel(FdFilter(categories = setOf("Games")), {}, ui(), FdNames.categoryIds.map { it to 20 }, listOf("GPL-3.0-only" to 30, "MIT" to 10), mapOf("Offline" to FdFilter(noInternet = true)), {}, {}, {})
    }

    @Test fun searchGroups() = check("search groups") {
        FdSearchGroups(listOf("a"), ui(), apps, {}, {})
    }

    @Test fun sortSheet() = check("sort") { FdSortSheet(FdSort.Name, true, true, {}, {}, {}) }

    @Test fun quickSheet() = check("quick") { FdQuickSheet(apps[1], ui(), FdStore(context), {}, {}, {}, {}, {}) }

    @Test fun optionsSheet() = check("options") { FdOptionsSheet(FdStore(context), {}, {}, {}) }

    @Test fun tabsOfTheAppPage() = check("tabs", edge = false) {
        FdTabs(listOf(R.string.fd_t_info, R.string.fd_t_versions, R.string.fd_t_perms, R.string.fd_t_related, R.string.fd_t_tech).map { stringResource(it) }, 0) {}
    }

    @Test fun factTilesOfTheAppPage() = check("fact tiles") { FdFactTiles(apps[0], now) }

    // ---- the second half: the page of an app, the install, the updates, the repositories, the tour (FG51 to FG100) ----

    private val longAnti = listOf("Tracking", "NonFreeNet", "NonFreeAssets")

    @Test fun antiFeatureTiles() = check("anti tiles") {
        com.metrowin.launcher.fdroid.FdAntiTiles(longAnti, setOf("NonFreeAssets"), { ui().anti(it) }) { "It tells where you are to a server that is not yours, and it does so often." }
    }

    @Test fun riskBarAndPermissionHeads() = check("risk, permissions") {
        com.metrowin.launcher.fdroid.FdRisk.entries.forEach { com.metrowin.launcher.fdroid.FdRiskBar(it) }
        com.metrowin.launcher.fdroid.FdPermGroup.entries.forEach { com.metrowin.launcher.fdroid.FdPermHead(it, stringResource(R.string.fd_pg_sensors), 7) }
    }

    @Test fun timelineOfVersions() = check("timeline") {
        com.metrowin.launcher.fdroid.FdRail(true, false) {
            Column {
                com.metrowin.launcher.fdroid.FdVersionLabels(installed = true, recommended = true)
                com.metrowin.launcher.fdroid.FdNotes("Fixes the crash on start. Adds a dark theme and a new way to share the notes between the phones.", "t1")
            }
        }
        com.metrowin.launcher.fdroid.FdRail(false, true) { com.metrowin.launcher.fdroid.FdVersionLabels(installed = false, recommended = true) }
    }

    @Test fun hashBoxes() = check("hash") {
        val hex = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        com.metrowin.launcher.fdroid.FdHashBox(R.string.fd_t_hash, hex, "h1") {}
        com.metrowin.launcher.fdroid.FdHashBox(R.string.fd_t_signer, hex, "h2") {}
    }

    @Test fun relatedLinksAndGifts() = check("related, links, gifts") {
        com.metrowin.launcher.fdroid.FdAppGrid(apps, ui()) {}
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            com.metrowin.launcher.fdroid.FdLinkTile(stringResource(R.string.fd_link_source), "https://gitlab.com/example/notes", Modifier.weight(1f)) {}
            com.metrowin.launcher.fdroid.FdLinkTile(stringResource(R.string.fd_link_translation), "https://hosted.weblate.org/projects/notes", Modifier.weight(1f)) {}
        }
        listOf("https://liberapay.com/ada", "https://opencollective.com/notes", "bitcoin:bc1qexample").forEach { com.metrowin.launcher.fdroid.FdDonateTile(it, stringResource(R.string.fd_copy_address)) {} }
    }

    @Test fun topBarOfThePage() = check("top bar") { com.metrowin.launcher.fdroid.FdTopBar(apps[0], stringResource(R.string.fd_install)) {} }

    @Test fun stagesOfADownload() = check("stages") {
        listOf(FdPhase.Downloading, FdPhase.Verifying, FdPhase.Installing).forEach { p ->
            com.metrowin.launcher.fdroid.FdPhaseSquares(FdJob(apps[0], null, false, false).apply { phase = p; done = 12_000_000; total = 48_000_000 })
        }
        com.metrowin.launcher.fdroid.FdFailure(FdJob(apps[0], null, false, false).apply { phase = FdPhase.Failed; reason = R.string.fd_fail_conflict })
        com.metrowin.launcher.fdroid.FdDone(FdJob(apps[0], null, false, false).apply { phase = FdPhase.Done; hash = "a1b2c3d4e5f60718" })
    }

    @Test fun jobBlocks() = check("job blocks") {
        listOf(FdPhase.Downloading, FdPhase.Paused, FdPhase.Failed, FdPhase.Done, FdPhase.Installing).forEach { p ->
            com.metrowin.launcher.fdroid.FdJobBlock(FdJob(apps[0], null, false, false).apply { phase = p; done = 12_000_000; total = 48_000_000; speed = 2_100_000; reason = if (p == FdPhase.Failed) R.string.fd_fail_conflict else 0 })
        }
    }

    @Test fun barsAndTheLight() = check("bars, light") {
        com.metrowin.launcher.fdroid.FdBars(listOf(Triple("Opening: 120 ms", 0.2f, ""), Triple("Fetching: 3000 ms", 1f, "3 s")))
        com.metrowin.launcher.fdroid.FdSpaceBar(com.metrowin.launcher.fdroid.FdG2.spaceParts(listOf(50L, 30L, 20L, 5L, 1L, 1L, 1L)))
        com.metrowin.launcher.fdroid.FdGuardLight(emptyList()) {}
        com.metrowin.launcher.fdroid.FdGuardLight(apps.take(2)) {}
    }

    @Test fun switchesWithLongWords() = check("switches") {
        com.metrowin.launcher.fdroid.FdSwitch(stringResource(R.string.fd_opt_show_anti), true, {})
        com.metrowin.launcher.fdroid.FdSwitch(stringResource(R.string.fd_opt_shizuku_tools), false, {})
        com.metrowin.launcher.fdroid.FdSwitch(stringResource(R.string.fd_opt_hide_anti), false, {})
    }

    @Test fun tourAndWelcome() = check("tour") { com.metrowin.launcher.fdroid.FdTourSheet {} }

    @Test fun tourPages() = check("tour pages", act = { compose.onNodeWithTag("fd:tour:start").performClick() }) { com.metrowin.launcher.fdroid.FdTourSheet {} }

    @Test fun addRepository() = check("add repository") { com.metrowin.launcher.fdroid.FdAddRepoSheet({ _, _, _ -> null }) {} }

    @Test fun repositories() = check("repositories") {
        com.metrowin.launcher.fdroid.FdReposPage(
            listOf(
                com.metrowin.launcher.fdroid.FdRepo(1, "F-Droid", "https://f-droid.org/repo", "ABCDEF0123456789ABCDEF0123456789", true, 1, true, fetched = now - day, apps = 4000),
                com.metrowin.launcher.fdroid.FdRepo(2, "Guardian Project", "https://guardianproject.info/fdroid/repo", "", false, 2, false, fetched = now - 40 * day, error = "offline", apps = 30),
            ),
            {}, { _, _ -> }, {}, {},
        )
    }

    @Test fun theBandOfADownload() = check("band") {
        listOf(FdPhase.Queued, FdPhase.Downloading, FdPhase.Paused).forEach { p ->
            FdBand(FdJob(apps[0], null, false, false).apply { phase = p; done = 12_000_000; total = 48_000_000; speed = 2_100_000 })
        }
    }
}

private const val CFG = "-xxhdpi"

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class FdFitEn1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w320dp-h900dp$CFG") class FdFitEn13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class FdFitEn16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "en-w360dp-h900dp$CFG") class FdFitEn2Test : FdFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class FdFitIt1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w320dp-h900dp$CFG") class FdFitIt13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class FdFitIt16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "it-w360dp-h900dp$CFG") class FdFitIt2Test : FdFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class FdFitDe1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w320dp-h900dp$CFG") class FdFitDe13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class FdFitDe16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "de-w360dp-h900dp$CFG") class FdFitDe2Test : FdFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class FdFitEs1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w320dp-h900dp$CFG") class FdFitEs13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class FdFitEs16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "es-w360dp-h900dp$CFG") class FdFitEs2Test : FdFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class FdFitFr1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w320dp-h900dp$CFG") class FdFitFr13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class FdFitFr16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "fr-w360dp-h900dp$CFG") class FdFitFr2Test : FdFitBase(2f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class FdFitPt1Test : FdFitBase(1f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w320dp-h900dp$CFG") class FdFitPt13Test : FdFitBase(1.3f, 320)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class FdFitPt16Test : FdFitBase(1.6f, 360)
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "pt-w360dp-h900dp$CFG") class FdFitPt2Test : FdFitBase(2f, 360)
