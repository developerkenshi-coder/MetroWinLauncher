package com.metrowin.launcher

import com.metrowin.launcher.fdroid.FdG2
import com.metrowin.launcher.fdroid.FdG2Text
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind the second half of the drawing of F-Droid (FG51 to FG100). */
class FdG2Test {
    private val day = 86_400_000L

    @Test fun riskSegmentsGoFromOneToThree() {
        assertEquals(listOf(1, 2, 3), listOf(FdRisk.Low, FdRisk.Medium, FdRisk.High).map(FdG2::riskSegments))
    }

    @Test fun healthFromTheLastUpdate() {
        val now = 1_800_000_000_000L
        assertNull(FdG2.health(0, now))
        assertEquals(FdG2.Health.Active, FdG2.health(now - 100 * day, now))
        assertEquals(FdG2.Health.Slow, FdG2.health(now - 500 * day, now))
        assertEquals(FdG2.Health.Abandoned, FdG2.health(now - 800 * day, now))
    }

    @Test fun fractionsAreAPartOfTheBiggest() {
        val f = FdG2.fractions(mapOf("a" to 100L, "b" to 50L, "c" to 0L))
        assertEquals(1f, f["a"]!!, 0f); assertEquals(0.5f, f["b"]!!, 0f); assertTrue("c" !in f)
        assertTrue(FdG2.fractions(emptyMap()).isEmpty())
    }

    @Test fun newSinceTheLastVisit() {
        assertTrue(FdG2.isNewSince(added = 20, since = 10))
        assertTrue(!FdG2.isNewSince(added = 5, since = 10))
        assertTrue(!FdG2.isNewSince(added = 20, since = 0))
    }

    @Test fun aQrCodeOfARepository() {
        assertEquals("https://example.org/repo" to "ABCD1234", FdG2.parseRepoQr("https://example.org/repo?fingerprint=AB:CD:12:34"))
        assertEquals("https://example.org/fdroid/repo" to "", FdG2.parseRepoQr("fdroidrepos://example.org/fdroid/repo/"))
        assertNull(FdG2.parseRepoQr("http://example.org/repo"))
        assertNull(FdG2.parseRepoQr("hello"))
        assertNull(FdG2.parseRepoQr("https://"))
    }

    @Test fun spacePartsAddUpToOne() {
        val parts = FdG2.spaceParts(listOf(50, 30, 10, 5, 3, 1, 1))
        assertEquals(6, parts.size)
        assertEquals(1f, parts.sum(), 0.001f)
        assertTrue(FdG2.spaceParts(emptyList()).isEmpty())
    }

    @Test fun theQueueMovesOnePlace() {
        val o = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), FdG2.moved(o, "b", true))
        assertEquals(listOf("a", "c", "b"), FdG2.moved(o, "b", false))
        assertEquals(o, FdG2.moved(o, "a", true)); assertEquals(o, FdG2.moved(o, "c", false)); assertEquals(o, FdG2.moved(o, "x", true))
    }

    @Test fun everyOptionHasAGroupAndEveryGroupHasOptions() {
        FdOption.entries.forEach { FdG2.group(it) }
        FdG2.Group.entries.forEach { g -> assertTrue("$g", FdOption.entries.any { FdG2.group(it) == g }) }
    }

    @Test fun notesSplitAtTheFirstSentence() {
        assertEquals("Fixes the crash." to "Adds a theme.", FdG2Text.split("Fixes the crash. Adds a theme."))
        assertEquals("One line" to "More", FdG2Text.split("One line\nMore"))
        assertEquals("Only one" to "", FdG2Text.split("Only one"))
    }

    @Test fun hashInGroupsAndGiftsByService() {
        assertEquals("a1b2c3d4 e5f6", FdG2Text.groups("a1b2c3d4e5f6"))
        assertEquals("Liberapay", FdG2Text.service("https://liberapay.com/ada").name)
        assertEquals("Bitcoin", FdG2Text.service("bitcoin:bc1q").name)
        assertEquals("example.org", FdG2Text.service("https://www.example.org/give").name)
        assertEquals("example.org", FdG2Text.host("https://www.example.org/x"))
    }
}
