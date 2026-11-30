package com.metrowin.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The bars of the mini apps, read from the source: a sign is drawn by the launcher (a [com.metrowin.launcher.ui.components.Mark]), not typed as a
 * character the font may not have; and the same name always has the same sign, whichever app it is in.
 */
class AppBarSourcesTest {
    private val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" && "ui/components" !in it.invariantSeparatorsPath }.toList()

    /** The characters that stay as text on purpose: letters and operators of the calculator, typography of the editors. */
    private val textSigns = setOf("#", "A+", "A-", "¶", "ƒ", "∑", "−", "≈", "≡", "⊕", "⊘", "⋯", "◎", "⧉")

    @Test
    fun aTypedSignIsOnlyOneOfTheFewThatStayText() {
        val typed = Regex("""AppBarItem\("([^"]+)",""")
        val bad = sources.flatMap { f -> typed.findAll(f.readText()).map { it.groupValues[1] to f.name }.toList() }.filter { it.first !in textSigns }
        // Every other sign is a Mark: the old way is only for what the Mark table does not have, and then it says so here.
        assertEquals("signs typed as characters (use Mark.X): $bad", emptyList<Pair<String, String>>(), bad)
    }

    @Test
    fun theSameNameHasTheSameSignInEveryApp() {
        val pair = Regex("""AppBarItem\(Mark\.(\w+),\s*stringResource\(R\.string\.(\w+)\)""")
        val byName = HashMap<String, MutableSet<String>>()
        sources.forEach { f -> pair.findAll(f.readText()).forEach { byName.getOrPut(it.groupValues[2]) { mutableSetOf() } += it.groupValues[1] } }
        val mixed = byName.filterValues { it.size > 1 }
        assertTrue("one name, two signs: $mixed", mixed.isEmpty())
        assertTrue("there are many bars", byName.size > 40)
    }
}
