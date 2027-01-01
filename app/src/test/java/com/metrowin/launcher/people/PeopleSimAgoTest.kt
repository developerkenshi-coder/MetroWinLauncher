package com.metrowin.launcher.people

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The time ago of the last contact, the filter "not heard for a while" and the reading of the rows of the SIM. */
class PeopleSimAgoTest {
    private val day = 86_400_000L
    private val now = 1_000 * day

    @Test
    fun agoPicksTheLargestWholeUnit() {
        assertEquals(Ago(AgoUnit.Today, 0), PeopleTools.ago(now - day / 2, now))
        assertEquals(Ago(AgoUnit.Today, 0), PeopleTools.ago(now + day, now))
        assertEquals(Ago(AgoUnit.Days, 1), PeopleTools.ago(now - day, now))
        assertEquals(Ago(AgoUnit.Days, 13), PeopleTools.ago(now - 13 * day, now))
        assertEquals(Ago(AgoUnit.Weeks, 2), PeopleTools.ago(now - 14 * day, now))
        assertEquals(Ago(AgoUnit.Weeks, 8), PeopleTools.ago(now - 59 * day, now))
        assertEquals(Ago(AgoUnit.Months, 2), PeopleTools.ago(now - 60 * day, now))
        assertEquals(Ago(AgoUnit.Months, 12), PeopleTools.ago(now - 364 * day, now))
        assertEquals(Ago(AgoUnit.Years, 1), PeopleTools.ago(now - 365 * day, now))
        assertEquals(Ago(AgoUnit.Years, 3), PeopleTools.ago(now - 1_200 * day, now))
    }

    private fun person(name: String) = Person(name, name, false, null, listOf("333"), emptyList(), "", 1, emptySet(), null, name, "", emptyList())

    @Test
    fun theFilterKeepsTheQuietOnesOldestFirstAndNeverTheOnesJustHeard() {
        val people = listOf("New", "Old", "Older", "Never").map(::person)
        val last = mapOf("New" to now - 2 * day, "Old" to now - 40 * day, "Older" to now - 90 * day)
        // The log is read whole (coveredSince 0): "Never" counts as quiet, and comes first.
        assertEquals(listOf("Never", "Older", "Old"), PeopleTools.toRecontact(people, { true }, last, emptyMap(), now, 30, 0L).map { it.first.name })
        // The log reaches back only 10 days: nothing is known of "Never", so it is left out.
        assertEquals(listOf("Older", "Old"), PeopleTools.toRecontact(people, { true }, last, emptyMap(), now, 30, now - 10 * day).map { it.first.name })
    }

    @Test
    fun adnRowsBecomeCleanEntries() {
        val rows = listOf<Pair<String?, String?>>(
            "Mario Rossi\u0000￿ " to " +39 333-123 4567 ",
            "Mario Rossi" to "+393331234567",
            null to "112",
            "Nobody" to "",
            "Star" to "*#06#",
            "Lone plus" to "+",
            "Anna" to null,
            "Spazio" to "06 1234",
        )
        assertEquals(
            listOf(SimEntry("Mario Rossi", "+393331234567"), SimEntry("112", "112"), SimEntry("Star", "*#06#"), SimEntry("Spazio", "061234")),
            PeopleTools.parseAdn(rows),
        )
        assertTrue(PeopleTools.parseAdn(emptyList()).isEmpty())
    }
}
