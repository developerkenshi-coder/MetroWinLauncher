package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdEnv
import com.metrowin.launcher.fdroid.FdFilter
import com.metrowin.launcher.fdroid.FdQuery
import com.metrowin.launcher.fdroid.FdRepoInfo
import com.metrowin.launcher.fdroid.FdSort
import com.metrowin.launcher.fdroid.FdState
import com.metrowin.launcher.fdroid.FdroidIndex
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Speed and memory with the real index of f-droid.org (about 5000 apps, 74 MB): reading, the full-text search, the filters (F425, F436, F437).
 * The file is not in the project: set `FDROID_INDEX_V2` to a copy of `https://f-droid.org/repo/index-v2.json`; without it the tests are skipped (F472).
 * The budgets are for a laptop; a phone is a few times slower, so they only catch a method that stopped being linear.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdPerfTest {
    private val file: File? = System.getenv("FDROID_INDEX_V2")?.let(::File)?.takeIf { it.isFile }
    private val env = FdEnv(listOf("en-US", "en"), 36, setOf("arm64-v8a"))

    private fun used(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

    @Test fun readingTheRealIndexKeepsTheMemoryFlatAndTakesSeconds() {
        val index = file ?: return assumeTrue("no FDROID_INDEX_V2", false)
        System.gc()
        val base = used()
        var peak = 0L
        var apps = 0
        val began = System.nanoTime()
        index.reader(Charsets.UTF_8).buffered(64 * 1024).use { r -> FdroidIndex.parse(r, env) { apps++; if (apps % 1000 == 0) { System.gc(); peak = maxOf(peak, used() - base) } } }
        val ms = (System.nanoTime() - began) / 1_000_000
        println("F425 parse: $apps apps in $ms ms, memory above the start (after a collection) at most ${peak / 1_048_576} MB (file ${index.length() / 1_048_576} MB)")
        assertTrue("apps: $apps", apps in 3_000..20_000)
        // The file is read as a stream: what is held stays far under the size of the file (the apps seen are let go at once).
        assertTrue("peak ${peak / 1_048_576} MB", peak < 40L * 1_048_576)
        assertTrue("parse $ms ms", ms < 60_000)
    }

    @Test fun theCatalogOfTheRealIndexSearchesAndFiltersFast() {
        val index = file ?: return assumeTrue("no FDROID_INDEX_V2", false)
        val db = FdDb(ApplicationProvider.getApplicationContext(), null)
        try {
            val began = System.nanoTime()
            var count = 0
            db.ingest(1, FdRepoInfo(stamp = 5, sha = "s")) { add ->
                index.reader(Charsets.UTF_8).buffered(64 * 1024).use { r -> FdroidIndex.parse(r, env) { count++; add(it) } }
                FdRepoInfo()
            }
            println("F436 ingest: $count apps in ${(System.nanoTime() - began) / 1_000_000} ms")
            fun time(label: String, budgetMs: Long, block: () -> Int) {
                block() // the first run opens the pages of the database
                val t = System.nanoTime()
                val n = block()
                val ms = (System.nanoTime() - t) / 1_000_000
                println("F436 $label: $n rows in $ms ms")
                assertTrue("$label took $ms ms", ms < budgetMs)
            }
            val cats = emptyMap<String, String>()
            // F437: what the whole list of the catalog weighs in memory (the long texts stay in the database, F438, F439), and a budget for it.
            System.gc(); val before = used()
            val kept = db.list(FdDb.Request(sort = FdSort.Name))
            System.gc(); val weight = used() - before
            println("F437 list of ${kept.size} apps: ${weight / 1_048_576} MB")
            assertTrue("the list weighs ${weight / 1_048_576} MB", weight < 24L * 1_048_576)
            assertTrue("the list holds no long text", kept.all { it.description.isEmpty() })
            time("all by name", 1_500) { db.list(FdDb.Request(sort = FdSort.Name)).size }
            time("all by updated", 1_500) { db.list(FdDb.Request(sort = FdSort.Updated)).size }
            time("search calendar", 800) { db.list(FdDb.Request(FdQuery.parse("calendar", cats), sort = FdSort.Relevance, deep = true)).size }
            time("search two words", 800) { db.list(FdDb.Request(FdQuery.parse("open source map", cats), sort = FdSort.Relevance, deep = true)).size }
            time("search with a typo", 1_500) { db.list(FdDb.Request(FdQuery.parse("calender", cats), sort = FdSort.Relevance, deep = true)).size }
            time("filter no internet", 1_500) { db.list(FdDb.Request(filter = FdFilter(noInternet = true), sort = FdSort.Name)).size }
            time("filter category and size", 1_500) { db.list(FdDb.Request(filter = FdFilter(categories = setOf("Puzzle Game"), maxSizeMb = 20), sort = FdSort.Name)).size }
            time("category counts", 1_500) { db.categoryCounts(FdDb.Request(filter = FdFilter(state = FdState.Any), sort = FdSort.Name)).size }
        } finally {
            db.close()
        }
    }
}
