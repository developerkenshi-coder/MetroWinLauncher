package com.metrowin.launcher

import com.metrowin.launcher.data.PerfJournal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PerfJournalTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun fresh(): File = File(folder.root, "perf.log").also { PerfJournal.init(it) }

    @Test
    fun aLineHasTheNameTheMillisecondsAndTheExtra() {
        fresh()
        PerfJournal.note("apps.load", 123, "apps=230", now = 0L)
        val line = PerfJournal.snapshot().single()
        assertTrue(line, line.endsWith(" apps.load 123ms apps=230"))
    }

    @Test
    fun onlyTheLastLinesAreKept() {
        fresh()
        repeat(PerfJournal.MAX_LINES + 20) { PerfJournal.note("step$it", 1) }
        val lines = PerfJournal.snapshot()
        assertEquals(PerfJournal.MAX_LINES, lines.size)
        assertTrue(lines.last().contains("step${PerfJournal.MAX_LINES + 19} "))
        assertTrue(lines.first().contains("step20 "))
    }

    @Test
    fun aFastStepIsNotWrittenAndASlowOneIs() {
        fresh()
        PerfJournal.time("quick") { 1 + 1 }
        assertTrue(PerfJournal.snapshot().isEmpty())
        val result = PerfJournal.time("slow", minMs = 0) { 7 }
        assertEquals(7, result)
        assertTrue(PerfJournal.snapshot().single().contains(" slow "))
    }

    @Test
    fun theNextRunReadsWhatTheLastOneLeft() {
        val file = fresh()
        PerfJournal.note("before", 5)
        // The file is written on a thread of its own: waited for, not slept on.
        val deadline = System.currentTimeMillis() + 3_000
        while (!(file.exists() && file.readText().contains(" before 5ms")) && System.currentTimeMillis() < deadline) Thread.sleep(10)
        PerfJournal.init(file)
        assertTrue(PerfJournal.snapshot().single().contains(" before 5ms"))
    }
}
