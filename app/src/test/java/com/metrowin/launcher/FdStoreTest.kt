package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdAge
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdDownload
import com.metrowin.launcher.fdroid.FdError
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdItem
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdState
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdroidActivity
import com.metrowin.launcher.fdroid.byState
import com.metrowin.launcher.fdroid.forYou
import com.metrowin.launcher.fdroid.parseError
import com.metrowin.launcher.fdroid.repoProblem
import com.metrowin.launcher.fdroid.sectioned
import com.metrowin.launcher.fdroid.updatable
import com.metrowin.launcher.fdroid.yearsSince
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the mini app keeps (switches, favourites, history, saved filters, downloads) and the small rules of its lists. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdStoreTest {
    private val store get() = FdStore(ApplicationProvider.getApplicationContext())

    private fun app(id: String, name: String = id, cats: List<String> = emptyList(), code: Long = 1, anti: List<String> = emptyList(), updated: Long = 0, compat: String = "") =
        FdApp(id, name, categories = cats, versionCode = code, anti = anti, updated = updated, compat = compat)

    @Test fun theSwitchesThatReachTheNetworkInANewWayAreOffByDefault() {
        listOf(FdOption.AutoUpdate, FdOption.MoreRepos, FdOption.Proxy, FdOption.AllLanguages, FdOption.ShowIncompat, FdOption.IconOnly).forEach { assertFalse(it.name, store.on(it)) }
        assertTrue(store.on(FdOption.DeepSearch))
        assertTrue(store.on(FdOption.AskMetered))
        store.set(FdOption.Proxy, true)
        assertTrue(store.on(FdOption.Proxy))
    }

    @Test fun favouritesHistoryAndSavedFiltersAreKept() {
        val s = store
        s.toggleFavorite("a"); s.toggleFavorite("b"); s.toggleFavorite("a")
        assertEquals(listOf("b"), s.favorites())
        s.remember("one"); s.remember("two"); s.remember("ONE"); s.remember("x")
        assertEquals(listOf("ONE", "two"), s.history())
        s.clearHistory()
        assertTrue(s.history().isEmpty())
        val f = FdFilter(noInternet = true, age = FdAge.Year)
        s.saveFilter("no net", f)
        assertEquals(f, s.savedFilters()["no net"])
        s.deleteFilter("no net")
        assertTrue(s.savedFilters().isEmpty())
        s.filter = f; s.sort = FdSort.Size; s.reverse = true
        assertEquals(f, store.filter); assertEquals(FdSort.Size, store.sort); assertTrue(store.reverse)
    }

    @Test fun downloadsAreLoggedNewestFirstAndCapped() {
        val s = store
        repeat(150) { s.logDownload(FdDownload("a$it", "A$it", "1", it.toLong(), "ok")) }
        assertEquals(FdStore.DOWNLOADS, s.downloads().size)
        assertEquals("a149", s.downloads().first().id)
        s.clearDownloads()
        assertTrue(s.downloads().isEmpty())
    }

    @Test fun anAppOnlyCountsAsUpdatableWhenItCanRun() {
        val a = app("a", code = 2); val b = app("b", code = 2, compat = "abi")
        assertEquals(listOf("a"), updatable(listOf(a, b), mapOf("a" to 1L, "b" to 1L)).map { it.id })
        assertEquals(listOf("b"), byState(listOf(a, b), FdState.NotInstalled, mapOf("a" to 2L)).map { it.id })
        assertEquals(listOf("a"), byState(listOf(a, b), FdState.Installed, mapOf("a" to 2L)).map { it.id })
    }

    @Test fun headingsByLetterAndSuggestionsFromTheInstalledCategories() {
        val items = sectioned(listOf(app("a", "Alpha"), app("b", "Àbc"), app("c", "Beta"), app("d", "9lives")), FdSort.Name) { "" }
        assertEquals(listOf("A", "B", "#"), items.filterIsInstance<FdItem.Head>().map { it.text }.let { listOf("A", "B", "#").filter { h -> h in it } })
        val all = listOf(app("mine", cats = listOf("Games")), app("g1", cats = listOf("Games"), updated = 5), app("g2", cats = listOf("Games"), updated = 9), app("t", cats = listOf("Time")), app("ads", cats = listOf("Games"), anti = listOf("Ads")))
        assertEquals(listOf("g2", "g1"), forYou(all, mapOf("mine" to 1L)).map { it.id })
        assertTrue(forYou(all, emptyMap()).isEmpty())
    }

    @Test fun anAppNotTouchedForYearsIsSaidSoOnlyFromTwo() {
        val year = 365.25 * 86_400_000
        assertEquals(0, yearsSince((10 * year).toLong() - year.toLong() / 2, (10 * year).toLong()))
        assertEquals(3, yearsSince(0L.coerceAtLeast(1), (3.2 * year).toLong()))
        assertEquals(0, yearsSince(0, 5))
    }

    @Test fun aRepositoryOfYourOwnIsCheckedBeforeItIsAdded() {
        assertNull(repoProblem("Mine", "https://repo.example.org/fdroid/repo", ""))
        assertNull(repoProblem("Mine", "https://repo.example.org/repo", "43:23:8D:51:2C:1E:5E:B2:D6:56:9F:4A:3A:FB:F5:52:34:18:B8:2E:0A:3E:D1:55:27:70:AB:B9:A9:C9:CC:AB"))
        assertNotNull(repoProblem("", "https://a.example/repo", ""))
        assertNotNull(repoProblem("x", "http://a.example/repo", ""))
        assertNotNull(repoProblem("x", "https://a.example/repo", "1234"))
    }

    @Test fun theErrorAKeptRepositoryShowsIsReadBack() {
        assertEquals(FdError.Dns to "", parseError("Dns"))
        assertEquals(FdError.Http to "503", parseError("Http:503"))
        assertEquals(FdError.Other to "", parseError("nonsense"))
        assertEquals(FdError.None to "", parseError(""))
    }

    @Test fun theSearchWordComesFromTheIntent() {
        assertEquals("maps", FdroidActivity.startQuery(android.content.Intent().putExtra(FdroidActivity.EXTRA_QUERY, "  maps ")))
        assertNull(FdroidActivity.startQuery(android.content.Intent()))
    }
}
