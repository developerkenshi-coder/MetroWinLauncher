package com.metrowin.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A lint made as a test (MT94, MT95, MT18): the files of the map must not sleep, open a connection by themselves or ask the network on the main thread. No library, only text.
 * A new line that breaks a rule fails here with the file and the line.
 */
class MapsLintTest {
    private val dir = File("src/main/java/com/metrowin/launcher/maps")
    private val files = dir.listFiles { f -> f.extension == "kt" }!!.sortedBy { it.name }

    private fun lines(f: File) = f.readLines()

    /** The text of the nearest `fun` line above [index] (the one the line is in, as far as a reader can tell) and its index. */
    private fun enclosing(lines: List<String>, index: Int): Int = (index downTo 0).firstOrNull { Regex("""^\s*(private |internal |override |inline |suspend )*fun """).containsMatchIn(lines[it]) } ?: -1

    /** True when the function at [at] says in its comment (the few lines above) that it blocks, which means its callers are on a thread of their own. */
    private fun saysBlocking(lines: List<String>, at: Int): Boolean = at >= 0 && (maxOf(0, at - 6)..at).any { lines[it].contains("Blocking") }

    @Test fun nothingSleepsExceptTheOneWaitOfTheNetwork() {
        val found = files.flatMap { f -> lines(f).mapIndexedNotNull { i, l -> if (l.contains("Thread.sleep(") && !l.trim().startsWith("//")) Triple(f.name, i, enclosing(lines(f), i)) else null } }
        assertEquals("only the one wait of the network (backoff, rate gate) may sleep, and it can be called off: $found", listOf("MapsNetCore.kt"), found.map { it.first })
        val f = File(dir, "MapsNetCore.kt")
        assertTrue(lines(f)[found.single().third].contains("fun pause("))
        assertTrue("the wait must end when the thread is interrupted", f.readText().contains("catch (_: InterruptedException)"))
    }

    @Test fun noFileOpensAConnectionByItself() {
        val found = files.filter { f -> lines(f).any { it.contains("HttpURLConnection") || it.contains("URL(") && it.contains(".openConnection") } }.map { it.name }
        assertTrue("all the network goes through SafeHttp: $found", found.isEmpty())
    }

    @Test fun safeHttpIsCalledOnlyFromBlockingFunctions() {
        val bad = ArrayList<String>()
        files.forEach { f ->
            val l = lines(f)
            l.forEachIndexed { i, line ->
                if (!line.contains("SafeHttp.get(") && !line.contains("SafeHttp.fetch(")) return@forEachIndexed
                val fn = enclosing(l, i)
                val ok = f.name == "MapsNetCore.kt" && (l[fn].contains("private ") || saysBlocking(l, fn))
                if (!ok) bad.add("${f.name}:${i + 1}")
            }
        }
        assertTrue("SafeHttp outside a blocking function of NetCore: $bad", bad.isEmpty())
    }

    @Test fun theFunctionsThatAskTheNetworkAreCalledOffTheMainThread() {
        val call = Regex("""\b(MapsNet\.(search|address|nearby|inArea|tapPlace|routes|answer|route|elevations)|Transit\.(fetch|trips|plan|departures|near))\(""")
        val bad = ArrayList<String>()
        files.filter { it.name != "MapsData.kt" && it.name != "MapsTransit.kt" }.forEach { f ->
            val l = lines(f)
            l.forEachIndexed { i, line ->
                if (!call.containsMatchIn(line) || line.trim().startsWith("//") || line.trim().startsWith("*")) return@forEachIndexed
                // Walk up to the first thing that says where the line runs: a block on the thread of IO (or the local runner of the search window), or the function it is in.
                var ok = false
                for (k in i downTo 0) {
                    if (l[k].contains("Dispatchers.IO") || l[k].contains("netIo") || (f.name == "MapsDialogs.kt" && l[k].contains("run { MapsNet"))) { ok = true; break }
                    // A function inside another (indented deeper than a member) is part of the one that holds it: go on up to that one.
                    if (Regex("""^ {0,4}(private |internal |override |inline |suspend )*fun """).containsMatchIn(l[k])) { ok = saysBlocking(l, k); break }
                }
                if (!ok) bad.add("${f.name}:${i + 1}")
            }
        }
        assertTrue("a network call that may run on the main thread: $bad", bad.isEmpty())
    }

    @Test fun strictModeIsOnlyInDebugBuildsAndOnlyLogs() {
        val all = File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.readText().contains("StrictMode") }.toList()
        assertEquals(listOf("MapsActivity.kt"), all.map { it.name })
        val text = all.single().readText()
        assertTrue("it must start with the check of a debuggable build", text.indexOf("FLAG_DEBUGGABLE") in 0 until text.indexOf("StrictMode.setThreadPolicy"))
        assertTrue(text.contains("penaltyLog()"))
        assertFalse(text.contains("penaltyDeath"))
        assertFalse(text.contains("penaltyDialog"))
    }

    @Test fun theActivityOfTheMapHandlesTheTurningOfThePhoneItself() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val block = manifest.substring(manifest.indexOf(".maps.MapsActivity")).substringBefore(">")
        listOf("orientation", "screenSize", "smallestScreenSize", "screenLayout").forEach { assertTrue("configChanges lacks $it", block.contains(it)) }
    }
}
